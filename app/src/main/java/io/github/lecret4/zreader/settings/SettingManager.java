package io.github.lecret4.zreader.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.settings.serializer.SettingValueSerializer;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.theme.ThemeType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 设置管理中心 (SettingManager)
 * 职责：
 * 1. 集中管理全局、书架、单本以及作品信息卡片（WORK_INFO）四级 LevelSettings 配置；
 * 2. 对外提供基于 SettingContext 的统一取值与存值接口；
 * 3. 内部按 SettingContext 维护线程安全的不可变扁平合并快照（O(1) 数组索引读取 + 版本号 revision）；
 * 4. 单书/书架配置按需懒加载并带已探测缓存，单键/批量写采用增量持久化与精确变更键通知；
 * 5. 严格遵循架构红线：绝不将 LevelSettings 暴露给 settings 包外的任何模块。
 */
public class SettingManager {

    public enum LayerSource {
        GLOBAL(io.github.lecret4.zreader.R.string.settings_layer_global),
        SHELF(io.github.lecret4.zreader.R.string.settings_layer_shelf),
        BOOK(io.github.lecret4.zreader.R.string.settings_layer_book),
        WORK_INFO(io.github.lecret4.zreader.R.string.settings_layer_work_info);

        @androidx.annotation.StringRes
        private final int displayNameRes;

        LayerSource(@androidx.annotation.StringRes int displayNameRes) {
            this.displayNameRes = displayNameRes;
        }

        @androidx.annotation.StringRes
        public int getDisplayNameRes() {
            return displayNameRes;
        }

        public String getDisplayName(@NonNull Context context) {
            return context.getString(displayNameRes);
        }
    }

    public interface OnSettingsChangeListener {
        void onSettingsChanged(@NonNull SettingContext context, @NonNull Set<SettingKey> changedKeys);
    }

    public interface BatchEditor {
        @NonNull
        <T> BatchEditor set(SettingKey key, T value);

        @NonNull
        <T> BatchEditor set(SettingKey key, T value, @Nullable SettingContext context);

        @NonNull
        BatchEditor reset(SettingKey key, @Nullable SettingContext context);
    }

    @FunctionalInterface
    public interface BatchTask {
        void apply(@NonNull BatchEditor editor);
    }

    private static final class ResolvedSnapshot {
        final Object[] values;
        final long revision;

        ResolvedSnapshot(@NonNull Object[] values, long revision) {
            this.values = values;
            this.revision = revision;
        }
    }

    private static final class PendingLayerPatch {
        final SettingContext targetCtx;
        final EnumSet<SettingKey> changedKeys = EnumSet.noneOf(SettingKey.class);
        final Map<String, Object> toPut = new LinkedHashMap<>();
        final Set<String> toRemove = new HashSet<>();
        boolean deleteFile = false;

        PendingLayerPatch(@NonNull SettingContext targetCtx) {
            this.targetCtx = targetCtx;
        }
    }

    private static final SettingKey[] ALL_KEYS = SettingKey.values();
    private static final int MAX_SCOPED_SNAPSHOT_CACHE = 64;

    private static volatile SettingManager instance;

    @Nullable
    protected final IStorageService storage;
    private final Object writeLock = new Object();

    protected final LevelSettings globalSettings = new LevelSettings();
    protected final LevelSettings workInfoSettings = new LevelSettings();
    protected final Map<String, LevelSettings> shelfSettingsMap = new ConcurrentHashMap<>();
    protected final Map<String, LevelSettings> bookSettingsMap = new ConcurrentHashMap<>();

    private final Set<String> loadedShelfIds = new HashSet<>();
    private final Set<String> loadedBookUris = new HashSet<>();

    private volatile ResolvedSnapshot globalSnapshot;
    private volatile ResolvedSnapshot workInfoSnapshot;
    private final ConcurrentHashMap<SettingContext, ResolvedSnapshot> scopedSnapshots = new ConcurrentHashMap<>();
    private final AtomicLong nextRevision = new AtomicLong(1L);

    protected final List<OnSettingsChangeListener> listeners = new CopyOnWriteArrayList<>();

    public static SettingManager getInstance(Context context) {
        if (instance == null) {
            synchronized (SettingManager.class) {
                if (instance == null) {
                    Context appCtx = context != null ? context.getApplicationContext() : null;
                    instance = new SettingManager(appCtx);
                }
            }
        }
        return instance;
    }

    public SettingManager(Context context) {
        this(context != null ? StorageManager.getInstance(context) : null, true);
    }

    @NonNull
    public static SettingManager createForTesting(@Nullable IStorageService storage) {
        return new SettingManager(storage, true);
    }

    private SettingManager(@Nullable IStorageService storage, boolean init) {
        this.storage = storage;
        if (this.storage != null) {
            this.storage.registerSettingsResidualCleaner(new IStorageService.SettingsResidualCleaner() {
                @Override
                public void evictBookSettings(@NonNull Collection<String> uriVariants) {
                    evictBookSettingsFromMemory(uriVariants);
                }

                @Override
                public void evictShelfSettings(@NonNull String shelfId) {
                    evictShelfSettingsFromMemory(shelfId);
                }

                @Override
                public void migrateBookSettingsMemory(@NonNull String oldUri, @NonNull String newUri) {
                    migrateBookSettingsInMemory(oldUri, newUri);
                }

                @Override
                public void pruneOrphanSettings(@NonNull Set<String> activeShelfIds,
                                                @NonNull Set<String> activeNormalizedBookUris) {
                    pruneOrphanSettingsFromMemory(activeShelfIds, activeNormalizedBookUris);
                }
            });
            synchronized (writeLock) {
                loadGlobalSettingsLocked();
                loadWorkInfoSettingsLocked();
            }
        }
    }

    // =========================================================================
    // 快照与版本号管理 (O(1) 无锁读)
    // =========================================================================

    public long getRevision(@Nullable SettingContext context) {
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        return getSnapshot(ctx).revision;
    }

    @NonNull
    private ResolvedSnapshot getSnapshot(@NonNull SettingContext ctx) {
        if (ctx.isGlobal()) {
            ResolvedSnapshot snap = globalSnapshot;
            if (snap != null) return snap;
        } else if (ctx.isWorkInfo()) {
            ResolvedSnapshot snap = workInfoSnapshot;
            if (snap != null) return snap;
        } else {
            ResolvedSnapshot snap = scopedSnapshots.get(ctx);
            if (snap != null) return snap;
        }

        synchronized (writeLock) {
            if (ctx.isGlobal()) {
                ResolvedSnapshot snap = globalSnapshot;
                if (snap != null) return snap;
                snap = buildSnapshotLocked(SettingContext.global());
                globalSnapshot = snap;
                return snap;
            }
            if (ctx.isWorkInfo()) {
                ResolvedSnapshot snap = workInfoSnapshot;
                if (snap != null) return snap;
                snap = buildSnapshotLocked(SettingContext.workInfo());
                workInfoSnapshot = snap;
                return snap;
            }
            ResolvedSnapshot snap = scopedSnapshots.get(ctx);
            if (snap != null) return snap;

            if (ctx.getShelfId() != null) {
                ensureShelfLoadedLocked(ctx.getShelfId());
            }
            if (ctx.isSingleBook() && ctx.getBookUri() != null) {
                ensureBookLoadedLocked(ctx.getBookUri());
            }

            snap = buildSnapshotLocked(ctx);
            if (scopedSnapshots.size() >= MAX_SCOPED_SNAPSHOT_CACHE) {
                scopedSnapshots.clear();
            }
            scopedSnapshots.put(ctx, snap);
            return snap;
        }
    }

    @NonNull
    private ResolvedSnapshot buildSnapshotLocked(@NonNull SettingContext ctx) {
        Object[] values = new Object[ALL_KEYS.length];
        LevelSettings bookSettings = null;
        LevelSettings shelfSettings = null;
        boolean isWorkInfo = ctx.isWorkInfo();
        if (!isWorkInfo) {
            if (ctx.isSingleBook() && ctx.getBookUri() != null) {
                bookSettings = bookSettingsMap.get(ctx.getBookUri());
            }
            if ((ctx.isSingleBook() || ctx.isShelf()) && ctx.getShelfId() != null) {
                shelfSettings = shelfSettingsMap.get(ctx.getShelfId());
            }
        }

        for (int i = 0; i < ALL_KEYS.length; i++) {
            SettingKey key = ALL_KEYS[i];
            SettingDefinition<?> def = SettingDefinitions.getByKey(key);
            Object val = null;

            if (isWorkInfo) {
                boolean allowWorkInfo = (def == null || def.supportsScope(SettingScope.WORK_INFO));
                if (allowWorkInfo) {
                    val = workInfoSettings.get(key);
                }
                if (val == null) {
                    val = globalSettings.get(key);
                }
            } else {
                boolean allowBook = ctx.isSingleBook() && (def == null || def.supportsScope(SettingScope.SINGLE_BOOK));
                boolean allowShelf = (ctx.isSingleBook() || ctx.isShelf()) && (def == null || def.supportsScope(SettingScope.SHELF));

                if (allowBook && bookSettings != null) {
                    val = bookSettings.get(key);
                }
                if (val == null && allowShelf && shelfSettings != null) {
                    val = shelfSettings.get(key);
                }
                if (val == null) {
                    val = globalSettings.get(key);
                }
            }

            if (val == null && def != null) {
                val = def.getDefaultValue();
            }

            if (val != null && def != null) {
                Class<?> expectedType = def.getValueType();
                if (expectedType != null && expectedType != Void.class && !expectedType.isInstance(val)) {
                    val = coerceOrDefault(val, expectedType, def.getDefaultValue());
                }
            }

            values[i] = freezeCollectionIfNeeded(val);
        }

        return new ResolvedSnapshot(values, nextRevision.incrementAndGet());
    }

    @Nullable
    private static Object freezeCollectionIfNeeded(@Nullable Object val) {
        if (val instanceof Set<?>) {
            return Collections.unmodifiableSet(new HashSet<>((Set<?>) val));
        }
        if (val instanceof List<?>) {
            return Collections.unmodifiableList(new ArrayList<>((List<?>) val));
        }
        return val;
    }

    private void invalidateSnapshotsLocked(@NonNull SettingContext ctx) {
        if (ctx.isGlobal()) {
            globalSnapshot = null;
            workInfoSnapshot = null;
            scopedSnapshots.clear();
        } else if (ctx.isWorkInfo()) {
            workInfoSnapshot = null;
        } else if (ctx.isShelf()) {
            String shelfId = ctx.getShelfId();
            if (shelfId != null) {
                scopedSnapshots.keySet().removeIf(k -> Objects.equals(shelfId, k.getShelfId()));
            }
        } else if (ctx.isSingleBook()) {
            String bookUri = ctx.getBookUri();
            if (bookUri != null) {
                scopedSnapshots.keySet().removeIf(k -> k.isSingleBook() && Objects.equals(bookUri, k.getBookUri()));
            }
        }
    }

    /**
     * 当应用界面语言变更时，作废所有已缓存的配置快照以便动态默认值（如默认目标语言）重新求值。
     */
    public void invalidateSnapshotsForLocaleChange() {
        synchronized (writeLock) {
            invalidateSnapshotsLocked(SettingContext.global());
        }
    }

    private void invalidateBookSnapshotsByVariantsLocked(@NonNull Collection<String> rawOrNormalizedTargets,
                                                         @NonNull Set<String> normTargets) {
        if (scopedSnapshots.isEmpty()) return;
        scopedSnapshots.keySet().removeIf(k -> {
            if (!k.isSingleBook() || k.getBookUri() == null) return false;
            String uri = k.getBookUri();
            if (rawOrNormalizedTargets.contains(uri)) return true;
            String norm = StorageUriNormalizer.normalizeUriKey(uri);
            return !norm.isEmpty() && normTargets.contains(norm);
        });
    }

    private void ensureShelfLoadedLocked(@Nullable String shelfId) {
        if (storage == null || shelfId == null || shelfId.trim().isEmpty()) return;
        if (!loadedShelfIds.add(shelfId)) return;
        try {
            LevelSettings loaded = loadShelfSettings(shelfId);
            if (loaded != null && !loaded.isEmpty()) {
                shelfSettingsMap.put(shelfId, loaded);
            }
        } catch (Exception ignored) {
        }
    }

    private void ensureBookLoadedLocked(@Nullable String bookUri) {
        if (storage == null || bookUri == null || bookUri.trim().isEmpty()) return;
        if (!loadedBookUris.add(bookUri)) return;
        try {
            LevelSettings loaded = loadBookSettings(bookUri);
            if (loaded != null && !loaded.isEmpty()) {
                bookSettingsMap.put(bookUri, loaded);
            }
        } catch (Exception ignored) {
        }
    }

    // =========================================================================
    // 极简取值接口 (Getters)
    // =========================================================================

    public <T> T get(SettingKey key) {
        return get(key, SettingContext.global());
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey key, @Nullable SettingContext context) {
        if (key == null) return null;
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        return (T) getSnapshot(ctx).values[key.ordinal()];
    }

    public <T> T get(SettingDefinition<T> def) {
        return def != null ? get(def.getKey(), SettingContext.global()) : null;
    }

    public <T> T get(SettingDefinition<T> def, @Nullable SettingContext context) {
        return def != null ? get(def.getKey(), context) : null;
    }

    public <T> T get(SettingKey key, Class<T> clazz) {
        return get(key, clazz, SettingContext.global(), null);
    }

    public <T> T get(SettingKey key, Class<T> clazz, T fallback) {
        return get(key, clazz, SettingContext.global(), fallback);
    }

    public <T> T getOrDefault(SettingKey key, Class<T> clazz, T fallback) {
        return get(key, clazz, SettingContext.global(), fallback);
    }

    public <T> T get(SettingKey key, Class<T> clazz, @Nullable SettingContext context) {
        return get(key, clazz, context, null);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey key, Class<T> clazz, @Nullable SettingContext context, T fallback) {
        if (key == null) return fallback;
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        Object val = getSnapshot(ctx).values[key.ordinal()];
        if (val == null) return fallback;
        if (clazz == null || clazz.isInstance(val)) {
            return (T) val;
        }
        return coerceOrDefault(val, clazz, fallback);
    }

    @SuppressWarnings("unchecked")
    private <T> T coerceOrDefault(Object val, Class<?> targetType, T fallback) {
        if (Number.class.isAssignableFrom(targetType) && val instanceof Number) {
            return (T) coerceNumber((Number) val, targetType);
        }
        if (Set.class.isAssignableFrom(targetType) && val instanceof Collection) {
            return (T) Collections.unmodifiableSet(new HashSet<>((Collection<?>) val));
        }
        if (List.class.isAssignableFrom(targetType) && val instanceof Collection) {
            return (T) Collections.unmodifiableList(new ArrayList<>((Collection<?>) val));
        }
        if (targetType == ThemeType.class && val instanceof ThemeSetting) {
            return (T) ((ThemeSetting) val).getThemeType();
        }
        if (targetType == ThemeSetting.class && val instanceof ThemeType) {
            return (T) ThemeSetting.createDefaultReaderTheme().withThemeType((ThemeType) val);
        }
        return fallback;
    }

    private Object coerceNumber(Number num, Class<?> targetType) {
        if (targetType == Float.class) return num.floatValue();
        if (targetType == Integer.class) return num.intValue();
        if (targetType == Double.class) return num.doubleValue();
        if (targetType == Long.class) return num.longValue();
        return num;
    }

    // =========================================================================
    // 存值、批量事务与重置接口 (Setters, Batch & Reset)
    // =========================================================================

    public <T> void set(SettingKey key, T value) {
        set(key, value, SettingContext.global());
    }

    public <T> void set(SettingKey key, T value, @Nullable SettingContext context) {
        if (key == null) return;
        List<NotificationEvent> events;
        synchronized (writeLock) {
            Map<SettingContext, PendingLayerPatch> patches = new LinkedHashMap<>();
            applySetLocked(key, value, context, patches);
            events = commitPatchesLocked(patches);
        }
        dispatchNotifications(events);
    }

    public void set(String keyStr, Object value, @Nullable SettingContext context) {
        SettingKey key = SettingKey.fromKey(keyStr);
        if (key != null) {
            set(key, value, context);
        }
    }

    public void reset(SettingKey key, @Nullable SettingContext context) {
        if (key == null || context == null || context.isGlobal()) return;
        List<NotificationEvent> events;
        synchronized (writeLock) {
            Map<SettingContext, PendingLayerPatch> patches = new LinkedHashMap<>();
            applyResetLocked(key, context, patches);
            events = commitPatchesLocked(patches);
        }
        dispatchNotifications(events);
    }

    public void reset(String keyStr, @Nullable SettingContext context) {
        SettingKey key = SettingKey.fromKey(keyStr);
        if (key != null) {
            reset(key, context);
        }
    }

    public void batchUpdate(@NonNull BatchTask task) {
        List<NotificationEvent> events;
        synchronized (writeLock) {
            Map<SettingContext, PendingLayerPatch> patches = new LinkedHashMap<>();
            BatchEditor editor = new BatchEditor() {
                @NonNull
                @Override
                public <T> BatchEditor set(SettingKey key, T value) {
                    if (key != null) {
                        applySetLocked(key, value, SettingContext.global(), patches);
                    }
                    return this;
                }

                @NonNull
                @Override
                public <T> BatchEditor set(SettingKey key, T value, @Nullable SettingContext context) {
                    if (key != null) {
                        applySetLocked(key, value, context, patches);
                    }
                    return this;
                }

                @NonNull
                @Override
                public BatchEditor reset(SettingKey key, @Nullable SettingContext context) {
                    if (key != null && context != null && !context.isGlobal()) {
                        applyResetLocked(key, context, patches);
                    }
                    return this;
                }
            };
            task.apply(editor);
            events = commitPatchesLocked(patches);
        }
        dispatchNotifications(events);
    }

    public void resetGlobalSetting(SettingKey key) {
        if (key == null) return;
        List<NotificationEvent> events;
        synchronized (writeLock) {
            if (!globalSettings.has(key)) {
                return;
            }
            Map<SettingContext, PendingLayerPatch> patches = new LinkedHashMap<>();
            applySetLocked(key, null, SettingContext.global(), patches);
            events = commitPatchesLocked(patches);
        }
        dispatchNotifications(events);
    }

    public void resetSearchSettings() {
        List<SettingDefinition<?>> list = new ArrayList<>();
        list.addAll(SettingDefinitions.getByGroup(io.github.lecret4.zreader.settings.definition.ViewGroup.AO3_CARD_PREVIEW));
        list.addAll(SettingDefinitions.getByGroup(io.github.lecret4.zreader.settings.definition.ViewGroup.AO3_CARD_STYLE));
        batchUpdate(editor -> {
            for (SettingDefinition<?> def : list) {
                editor.set(def.getKey(), null, SettingContext.global());
            }
        });
    }

    /**
     * 清空全部层级（全局、作品列表、书架覆盖、单本覆盖）的持久化设置，使所有设置项恢复为默认值。
     */
    public void resetAllSettings() {
        List<NotificationEvent> events = new ArrayList<>();
        Set<SettingKey> allKeys = Collections.unmodifiableSet(EnumSet.allOf(SettingKey.class));
        synchronized (writeLock) {
            Set<String> allShelfIds = new HashSet<>(shelfSettingsMap.keySet());
            Set<String> allBookUris = new HashSet<>(bookSettingsMap.keySet());
            if (storage != null) {
                allShelfIds.addAll(storage.listShelfOverrideIds());
                storage.clearAllSettingsStorage();
            }

            globalSettings.clear();
            workInfoSettings.clear();
            shelfSettingsMap.clear();
            bookSettingsMap.clear();
            loadedShelfIds.clear();
            loadedBookUris.clear();

            globalSnapshot = null;
            workInfoSnapshot = null;
            scopedSnapshots.clear();

            events.add(new NotificationEvent(SettingContext.global(), allKeys));
            events.add(new NotificationEvent(SettingContext.workInfo(), allKeys));
            for (String shelfId : allShelfIds) {
                if (shelfId != null && !shelfId.isEmpty()) {
                    events.add(new NotificationEvent(SettingContext.shelf(shelfId), allKeys));
                }
            }
            for (String bookUri : allBookUris) {
                if (bookUri != null && !bookUri.isEmpty()) {
                    events.add(new NotificationEvent(SettingContext.forReader(null, bookUri), allKeys));
                }
            }
        }
        dispatchNotifications(events);
    }

    private void applySetLocked(@NonNull SettingKey key,
                                @Nullable Object value,
                                @Nullable SettingContext context,
                                @NonNull Map<SettingContext, PendingLayerPatch> patches) {
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);
        Object normalizedValue = normalizeWriteValue(value, def);

        if (ctx.isWorkInfo()) {
            boolean allowWorkInfo = (def == null || def.supportsScope(SettingScope.WORK_INFO));
            if (allowWorkInfo) {
                if (normalizedValue == null) {
                    applyResetLocked(key, SettingContext.workInfo(), patches);
                } else {
                    mutateLayerValueLocked(SettingContext.workInfo(), workInfoSettings, key, normalizedValue, false, patches);
                }
                return;
            }
        } else if (ctx.isSingleBook()) {
            boolean allowBook = (def == null || def.supportsScope(SettingScope.SINGLE_BOOK));
            String bookUri = ctx.getBookUri();
            if (bookUri != null && allowBook) {
                if (normalizedValue == null) {
                    applyResetLocked(key, ctx, patches);
                } else {
                    ensureBookLoadedLocked(bookUri);
                    LevelSettings b = bookSettingsMap.get(bookUri);
                    if (b == null) {
                        b = new LevelSettings();
                        bookSettingsMap.put(bookUri, b);
                    }
                    mutateLayerValueLocked(ctx, b, key, normalizedValue, false, patches);
                }
                return;
            }
            boolean allowShelf = (def == null || def.supportsScope(SettingScope.SHELF));
            String shelfId = ctx.getShelfId();
            if (shelfId != null && allowShelf) {
                saveToShelfLocked(key, normalizedValue, shelfId, patches);
                return;
            }
        } else if (ctx.isShelf()) {
            boolean allowShelf = (def == null || def.supportsScope(SettingScope.SHELF));
            String shelfId = ctx.getShelfId();
            if (shelfId != null && allowShelf) {
                saveToShelfLocked(key, normalizedValue, shelfId, patches);
                return;
            }
        }

        if (!ctx.isGlobal() && def != null && !def.isGlobalOnly()) {
            // 非 globalOnly 设置项在不受支持的非全局作用域下写入时直接忽略，避免误改全局默认值
            return;
        }

        mutateLayerValueLocked(SettingContext.global(), globalSettings, key, normalizedValue, true, patches);
    }

    private void saveToShelfLocked(@NonNull SettingKey key,
                                   @Nullable Object value,
                                   @NonNull String shelfId,
                                   @NonNull Map<SettingContext, PendingLayerPatch> patches) {
        SettingContext shelfCtx = SettingContext.shelf(shelfId);
        if (value == null) {
            applyResetLocked(key, shelfCtx, patches);
            return;
        }
        ensureShelfLoadedLocked(shelfId);
        LevelSettings s = shelfSettingsMap.get(shelfId);
        if (s == null) {
            s = new LevelSettings();
            shelfSettingsMap.put(shelfId, s);
        }
        mutateLayerValueLocked(shelfCtx, s, key, value, false, patches);
    }

    private void applyResetLocked(@NonNull SettingKey key,
                                  @NonNull SettingContext context,
                                  @NonNull Map<SettingContext, PendingLayerPatch> patches) {
        if (context.isWorkInfo()) {
            if (workInfoSettings.has(key)) {
                mutateLayerValueLocked(SettingContext.workInfo(), workInfoSettings, key, null, false, patches);
            }
            return;
        }
        if (context.isSingleBook()) {
            String bookUri = context.getBookUri();
            if (bookUri != null) {
                ensureBookLoadedLocked(bookUri);
                LevelSettings b = bookSettingsMap.get(bookUri);
                if (b != null && b.has(key)) {
                    mutateLayerValueLocked(context, b, key, null, false, patches);
                    if (b.isEmpty()) {
                        bookSettingsMap.remove(bookUri);
                    }
                }
            }
            return;
        }
        if (context.isShelf()) {
            String shelfId = context.getShelfId();
            if (shelfId != null) {
                ensureShelfLoadedLocked(shelfId);
                LevelSettings s = shelfSettingsMap.get(shelfId);
                if (s != null && s.has(key)) {
                    SettingContext shelfCtx = SettingContext.shelf(shelfId);
                    mutateLayerValueLocked(shelfCtx, s, key, null, false, patches);
                    if (s.isEmpty()) {
                        shelfSettingsMap.remove(shelfId);
                    }
                }
            }
        }
    }

    @Nullable
    private static Object normalizeWriteValue(@Nullable Object value, @Nullable SettingDefinition<?> def) {
        if (value == null) return null;
        if (value instanceof Number && def != null && def.getValueType() != null) {
            Class<?> targetType = def.getValueType();
            if (targetType == Float.class) {
                return ((Number) value).floatValue();
            } else if (targetType == Integer.class) {
                return ((Number) value).intValue();
            } else if (targetType == Double.class) {
                return ((Number) value).doubleValue();
            } else if (targetType == Long.class) {
                return ((Number) value).longValue();
            }
        }
        return freezeCollectionIfNeeded(value);
    }

    private void mutateLayerValueLocked(@NonNull SettingContext layerKeyCtx,
                                          @NonNull LevelSettings targetBag,
                                          @NonNull SettingKey key,
                                          @Nullable Object newValue,
                                          boolean isGlobalLayer,
                                          @NonNull Map<SettingContext, PendingLayerPatch> patches) {
        Object oldValue = targetBag.get(key);
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        if (newValue == null) {
            targetBag.remove(key);
        } else {
            targetBag.set(key, newValue);
        }

        PendingLayerPatch patch = patches.computeIfAbsent(layerKeyCtx, PendingLayerPatch::new);
        patch.changedKeys.add(key);

        String prefKey = key.getKey();
        if (newValue == null) {
            patch.toPut.remove(prefKey);
            patch.toRemove.add(prefKey);
            if (!isGlobalLayer && targetBag.isEmpty()) {
                patch.deleteFile = true;
            }
        } else {
            Object raw = SettingValueSerializer.toStorageValue(newValue);
            if (raw != null) {
                patch.toRemove.remove(prefKey);
                patch.toPut.put(prefKey, raw);
                patch.deleteFile = false;
            } else {
                patch.toPut.remove(prefKey);
                patch.toRemove.add(prefKey);
                if (!isGlobalLayer && targetBag.isEmpty()) {
                    patch.deleteFile = true;
                }
            }
        }
    }

    @NonNull
    private List<NotificationEvent> commitPatchesLocked(@NonNull Map<SettingContext, PendingLayerPatch> patches) {
        if (patches.isEmpty()) {
            return Collections.emptyList();
        }
        List<NotificationEvent> events = new ArrayList<>(patches.size());
        for (PendingLayerPatch patch : patches.values()) {
            if (patch.changedKeys.isEmpty()) continue;

            SettingContext ctx = patch.targetCtx;
            if (storage != null) {
                if (ctx.isGlobal()) {
                    storage.patchGlobalSettings(patch.toPut, patch.toRemove, false);
                } else if (ctx.isWorkInfo()) {
                    if (patch.deleteFile || workInfoSettings.isEmpty()) {
                        storage.deleteWorkInfoSettingsFile();
                    } else {
                        storage.patchWorkInfoSettings(patch.toPut, patch.toRemove, false);
                    }
                } else if (ctx.isShelf() && ctx.getShelfId() != null) {
                    String shelfId = ctx.getShelfId();
                    LevelSettings s = shelfSettingsMap.get(shelfId);
                    if (patch.deleteFile || s == null || s.isEmpty()) {
                        storage.deleteShelfSettingsFile(shelfId);
                    } else {
                        storage.patchShelfSettings(shelfId, patch.toPut, patch.toRemove, false);
                    }
                } else if (ctx.isSingleBook() && ctx.getBookUri() != null) {
                    String bookUri = ctx.getBookUri();
                    LevelSettings b = bookSettingsMap.get(bookUri);
                    if (patch.deleteFile || b == null || b.isEmpty()) {
                        storage.deleteBookSettingsFile(bookUri);
                    } else {
                        storage.patchBookSettings(bookUri, patch.toPut, patch.toRemove, false);
                    }
                }
            }

            invalidateSnapshotsLocked(ctx);
            events.add(new NotificationEvent(ctx, Collections.unmodifiableSet(EnumSet.copyOf(patch.changedKeys))));
        }
        return events;
    }

    public boolean isCustomized(SettingKey key, @Nullable SettingContext context) {
        if (key == null || context == null || context.isGlobal()) return false;
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);
        if (def != null && !def.supportsScope(context.getScope())) {
            return false;
        }
        synchronized (writeLock) {
            if (context.isWorkInfo()) {
                return workInfoSettings.has(key);
            }
            if (context.isSingleBook()) {
                String bookUri = context.getBookUri();
                if (bookUri == null) return false;
                ensureBookLoadedLocked(bookUri);
                LevelSettings b = bookSettingsMap.get(bookUri);
                return b != null && b.has(key);
            }
            if (context.isShelf()) {
                String shelfId = context.getShelfId();
                if (shelfId == null) return false;
                ensureShelfLoadedLocked(shelfId);
                LevelSettings s = shelfSettingsMap.get(shelfId);
                return s != null && s.has(key);
            }
        }
        return false;
    }

    public boolean isCustomized(String keyStr, @Nullable SettingContext context) {
        SettingKey key = SettingKey.fromKey(keyStr);
        return key != null && isCustomized(key, context);
    }

    public LayerSource resolveLayerSource(SettingKey key, @Nullable SettingContext context) {
        if (key == null || context == null || context.isGlobal()) return LayerSource.GLOBAL;
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);

        synchronized (writeLock) {
            if (context.isWorkInfo()) {
                boolean allowWorkInfo = (def == null || def.supportsScope(SettingScope.WORK_INFO));
                if (allowWorkInfo && workInfoSettings.has(key)) {
                    return LayerSource.WORK_INFO;
                }
                return LayerSource.GLOBAL;
            }

            boolean allowBook = context.isSingleBook() && (def == null || def.supportsScope(SettingScope.SINGLE_BOOK));
            boolean allowShelf = (context.isSingleBook() || context.isShelf()) && (def == null || def.supportsScope(SettingScope.SHELF));

            if (allowBook && context.getBookUri() != null) {
                ensureBookLoadedLocked(context.getBookUri());
                LevelSettings b = bookSettingsMap.get(context.getBookUri());
                if (b != null && b.has(key)) return LayerSource.BOOK;
            }
            if (allowShelf && context.getShelfId() != null) {
                ensureShelfLoadedLocked(context.getShelfId());
                LevelSettings s = shelfSettingsMap.get(context.getShelfId());
                if (s != null && s.has(key)) return LayerSource.SHELF;
            }
        }
        return LayerSource.GLOBAL;
    }

    public LayerSource resolveLayerSource(String keyStr, @Nullable SettingContext context) {
        return resolveLayerSource(SettingKey.fromKey(keyStr), context);
    }

    // =========================================================================
    // 层级整体存取与清理方法
    // =========================================================================

    public void saveGlobalSettings(LevelSettings settings) {
        if (settings == null) return;
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            changedKeys = computeDiffKeys(globalSettings, settings);
            if (changedKeys.isEmpty()) return;
            globalSettings.clear();
            for (Map.Entry<SettingKey, Object> e : settings.getAll().entrySet()) {
                Object normalized = normalizeWriteValue(e.getValue(), SettingDefinitions.getByKey(e.getKey()));
                if (normalized != null) {
                    globalSettings.set(e.getKey(), normalized);
                }
            }
            persistGlobalSettingsLocked();
            invalidateSnapshotsLocked(SettingContext.global());
        }
        notifyListeners(SettingContext.global(), changedKeys);
    }

    public void saveWorkInfoSettings(LevelSettings settings) {
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            changedKeys = computeDiffKeys(workInfoSettings, settings);
            if (changedKeys.isEmpty()) return;
            workInfoSettings.clear();
            if (settings != null && !settings.isEmpty()) {
                for (Map.Entry<SettingKey, Object> e : settings.getAll().entrySet()) {
                    Object normalized = normalizeWriteValue(e.getValue(), SettingDefinitions.getByKey(e.getKey()));
                    if (normalized != null) {
                        workInfoSettings.set(e.getKey(), normalized);
                    }
                }
            }
            persistWorkInfoSettingsLocked();
            invalidateSnapshotsLocked(SettingContext.workInfo());
        }
        notifyListeners(SettingContext.workInfo(), changedKeys);
    }

    public void clearWorkInfoSettings() {
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            if (workInfoSettings.isEmpty()) return;
            changedKeys = Collections.unmodifiableSet(EnumSet.copyOf(workInfoSettings.getAll().keySet()));
            workInfoSettings.clear();
            persistWorkInfoSettingsLocked();
            invalidateSnapshotsLocked(SettingContext.workInfo());
        }
        notifyListeners(SettingContext.workInfo(), changedKeys);
    }

    public boolean hasWorkInfoOverrides() {
        synchronized (writeLock) {
            return !workInfoSettings.isEmpty();
        }
    }

    public void saveBookSettings(String bookUri, LevelSettings settings) {
        if (bookUri == null || bookUri.trim().isEmpty()) return;
        SettingContext ctx = SettingContext.forReader(null, bookUri);
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            ensureBookLoadedLocked(bookUri);
            LevelSettings prev = bookSettingsMap.get(bookUri);
            changedKeys = computeDiffKeys(prev, settings);
            if (changedKeys.isEmpty()) return;
            if (settings == null || settings.isEmpty()) {
                bookSettingsMap.remove(bookUri);
            } else {
                LevelSettings copy = new LevelSettings();
                for (Map.Entry<SettingKey, Object> e : settings.getAll().entrySet()) {
                    Object normalized = normalizeWriteValue(e.getValue(), SettingDefinitions.getByKey(e.getKey()));
                    if (normalized != null) {
                        copy.set(e.getKey(), normalized);
                    }
                }
                if (copy.isEmpty()) {
                    bookSettingsMap.remove(bookUri);
                } else {
                    bookSettingsMap.put(bookUri, copy);
                }
            }
            loadedBookUris.add(bookUri);
            persistBookSettingsLocked(bookUri);
            invalidateSnapshotsLocked(ctx);
        }
        notifyListeners(ctx, changedKeys);
    }

    public void clearBookSettings(String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) return;
        SettingContext ctx = SettingContext.forReader(null, bookUri);
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            ensureBookLoadedLocked(bookUri);
            LevelSettings prev = bookSettingsMap.remove(bookUri);
            loadedBookUris.add(bookUri);
            if (prev == null || prev.isEmpty()) {
                if (storage != null) {
                    storage.deleteBookSettingsFile(bookUri);
                }
                return;
            }
            changedKeys = Collections.unmodifiableSet(EnumSet.copyOf(prev.getAll().keySet()));
            persistBookSettingsLocked(bookUri);
            invalidateSnapshotsLocked(ctx);
        }
        notifyListeners(ctx, changedKeys);
    }

    public void saveShelfSettings(String shelfId, LevelSettings settings) {
        if (shelfId == null || shelfId.trim().isEmpty()) return;
        SettingContext ctx = SettingContext.shelf(shelfId);
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            ensureShelfLoadedLocked(shelfId);
            LevelSettings prev = shelfSettingsMap.get(shelfId);
            changedKeys = computeDiffKeys(prev, settings);
            if (changedKeys.isEmpty()) return;
            if (settings == null || settings.isEmpty()) {
                shelfSettingsMap.remove(shelfId);
            } else {
                LevelSettings copy = new LevelSettings();
                for (Map.Entry<SettingKey, Object> e : settings.getAll().entrySet()) {
                    Object normalized = normalizeWriteValue(e.getValue(), SettingDefinitions.getByKey(e.getKey()));
                    if (normalized != null) {
                        copy.set(e.getKey(), normalized);
                    }
                }
                if (copy.isEmpty()) {
                    shelfSettingsMap.remove(shelfId);
                } else {
                    shelfSettingsMap.put(shelfId, copy);
                }
            }
            loadedShelfIds.add(shelfId);
            persistShelfSettingsLocked(shelfId);
            invalidateSnapshotsLocked(ctx);
        }
        notifyListeners(ctx, changedKeys);
    }

    public void clearShelfSettings(String shelfId) {
        if (shelfId == null || shelfId.trim().isEmpty()) return;
        SettingContext ctx = SettingContext.shelf(shelfId);
        Set<SettingKey> changedKeys;
        synchronized (writeLock) {
            ensureShelfLoadedLocked(shelfId);
            LevelSettings prev = shelfSettingsMap.remove(shelfId);
            loadedShelfIds.add(shelfId);
            if (prev == null || prev.isEmpty()) {
                if (storage != null) {
                    storage.deleteShelfSettingsFile(shelfId);
                }
                return;
            }
            changedKeys = Collections.unmodifiableSet(EnumSet.copyOf(prev.getAll().keySet()));
            persistShelfSettingsLocked(shelfId);
            invalidateSnapshotsLocked(ctx);
        }
        notifyListeners(ctx, changedKeys);
    }

    public boolean hasShelfOverrides(String shelfId) {
        if (shelfId == null || shelfId.trim().isEmpty()) return false;
        synchronized (writeLock) {
            ensureShelfLoadedLocked(shelfId);
            LevelSettings s = shelfSettingsMap.get(shelfId);
            return s != null && !s.isEmpty();
        }
    }

    public boolean hasBookOverrides(String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) return false;
        synchronized (writeLock) {
            ensureBookLoadedLocked(bookUri);
            LevelSettings b = bookSettingsMap.get(bookUri);
            return b != null && !b.isEmpty();
        }
    }

    public void clearShelfOverrides(String shelfId) {
        clearShelfSettings(shelfId);
    }

    public void clearBookOverrides(String bookUri) {
        clearBookSettings(bookUri);
    }

    public void clearFontReferences(@NonNull String deletedFontId) {
        if (deletedFontId.trim().isEmpty()) {
            return;
        }
        SettingKey[] fontKeys = {SettingKey.FONT_FAMILY, SettingKey.AO3_CARD_FONT_FAMILY};
        List<NotificationEvent> events;
        synchronized (writeLock) {
            Map<SettingContext, PendingLayerPatch> patches = new LinkedHashMap<>();

            for (SettingKey k : fontKeys) {
                if (Objects.equals(deletedFontId, globalSettings.get(k))) {
                    mutateLayerValueLocked(SettingContext.global(), globalSettings, k, null, true, patches);
                }
                if (Objects.equals(deletedFontId, workInfoSettings.get(k))) {
                    mutateLayerValueLocked(SettingContext.workInfo(), workInfoSettings, k, null, false, patches);
                }
            }

            for (Map.Entry<String, LevelSettings> entry : new ArrayList<>(shelfSettingsMap.entrySet())) {
                String shelfId = entry.getKey();
                LevelSettings s = entry.getValue();
                if (s == null) continue;
                SettingContext shelfCtx = SettingContext.shelf(shelfId);
                for (SettingKey k : fontKeys) {
                    if (Objects.equals(deletedFontId, s.get(k))) {
                        mutateLayerValueLocked(shelfCtx, s, k, null, false, patches);
                    }
                }
                if (s.isEmpty()) {
                    shelfSettingsMap.remove(shelfId);
                }
            }

            for (Map.Entry<String, LevelSettings> entry : new ArrayList<>(bookSettingsMap.entrySet())) {
                String bookUri = entry.getKey();
                LevelSettings b = entry.getValue();
                if (b == null) continue;
                SettingContext bookCtx = SettingContext.forReader(null, bookUri);
                for (SettingKey k : fontKeys) {
                    if (Objects.equals(deletedFontId, b.get(k))) {
                        mutateLayerValueLocked(bookCtx, b, k, null, false, patches);
                    }
                }
                if (b.isEmpty()) {
                    bookSettingsMap.remove(bookUri);
                }
            }

            events = commitPatchesLocked(patches);
            if (storage != null) {
                storage.clearSettingValueAcrossOverrides(
                        java.util.Arrays.asList(SettingKey.FONT_FAMILY.getKey(), SettingKey.AO3_CARD_FONT_FAMILY.getKey()),
                        deletedFontId
                );
            }
            invalidateSnapshotsLocked(SettingContext.global());
        }
        dispatchNotifications(events);
    }

    @NonNull
    public Set<String> collectReferencedBackgroundImages() {
        Set<String> refs = new HashSet<>();
        synchronized (writeLock) {
            addNonEmptyString(refs, globalSettings.get(SettingKey.READER_BG_IMAGE));
            addNonEmptyString(refs, globalSettings.get(SettingKey.AO3_CARD_BG_IMAGE));
            for (LevelSettings s : shelfSettingsMap.values()) {
                if (s != null) {
                    addNonEmptyString(refs, s.get(SettingKey.READER_BG_IMAGE));
                }
            }
            for (LevelSettings b : bookSettingsMap.values()) {
                if (b != null) {
                    addNonEmptyString(refs, b.get(SettingKey.READER_BG_IMAGE));
                }
            }
            if (storage != null) {
                refs.addAll(storage.collectSettingValuesAcrossOverrides(SettingKey.READER_BG_IMAGE.getKey()));
            }
        }
        return refs;
    }

    private static void addNonEmptyString(@NonNull Set<String> out, @Nullable Object val) {
        if (val instanceof String) {
            String trimmed = ((String) val).trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
    }

    @NonNull
    private static Set<SettingKey> computeDiffKeys(@Nullable LevelSettings before, @Nullable LevelSettings after) {
        EnumSet<SettingKey> diff = EnumSet.noneOf(SettingKey.class);
        Map<SettingKey, Object> beforeMap = (before != null) ? before.getAll() : Collections.emptyMap();
        Map<SettingKey, Object> afterMap = (after != null) ? after.getAll() : Collections.emptyMap();
        for (Map.Entry<SettingKey, Object> e : beforeMap.entrySet()) {
            if (!Objects.equals(e.getValue(), afterMap.get(e.getKey()))) {
                diff.add(e.getKey());
            }
        }
        for (Map.Entry<SettingKey, Object> e : afterMap.entrySet()) {
            if (!beforeMap.containsKey(e.getKey()) && e.getValue() != null) {
                diff.add(e.getKey());
            }
        }
        return diff.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(diff);
    }

    // =========================================================================
    // LevelSettings 持久化存储
    // =========================================================================

    private void loadGlobalSettingsLocked() {
        if (storage == null) return;
        LevelSettings loaded = entriesToLevelSettings(storage.loadGlobalSettings());
        if (loaded != null && !loaded.isEmpty()) {
            globalSettings.putAll(loaded.getAll());
        }
    }

    private void loadWorkInfoSettingsLocked() {
        if (storage == null) return;
        try {
            LevelSettings loaded = entriesToLevelSettings(storage.loadWorkInfoSettings());
            if (loaded != null && !loaded.isEmpty()) {
                workInfoSettings.putAll(loaded.getAll());
            }
        } catch (Exception ignored) {
        }
    }

    protected LevelSettings loadShelfSettings(String shelfId) {
        if (storage == null || shelfId == null) return null;
        return entriesToLevelSettings(storage.loadShelfSettings(shelfId));
    }

    protected LevelSettings loadBookSettings(String bookUri) {
        if (storage == null || bookUri == null) return null;
        return entriesToLevelSettings(storage.loadBookSettings(bookUri));
    }

    @Nullable
    private static LevelSettings entriesToLevelSettings(@Nullable Map<String, Object> entries) {
        if (entries == null || entries.isEmpty()) return null;
        LevelSettings settings = null;
        for (Map.Entry<String, Object> entry : entries.entrySet()) {
            String rawKey = entry.getKey();
            SettingKey key = SettingKey.fromKey(rawKey);
            if (key == null) continue;
            SettingDefinition<?> def = SettingDefinitions.getByKey(key);
            if (def == null) continue;
            if (rawKey.startsWith("pref_") && settings != null && settings.has(key)) {
                continue;
            }
            Object val = SettingValueSerializer.readFromEntries(entries, rawKey, def);
            if (val != null) {
                if (settings == null) settings = new LevelSettings();
                settings.set(key, freezeCollectionIfNeeded(val));
            }
        }
        return settings;
    }

    @NonNull
    private static Map<String, Object> levelSettingsToEntries(@Nullable LevelSettings settings) {
        Map<String, Object> entries = new LinkedHashMap<>();
        if (settings == null || settings.isEmpty()) {
            return entries;
        }
        for (Map.Entry<SettingKey, Object> entry : settings.getAll().entrySet()) {
            Object raw = SettingValueSerializer.toStorageValue(entry.getValue());
            if (raw != null) {
                entries.put(entry.getKey().getKey(), raw);
            }
        }
        return entries;
    }

    private void persistGlobalSettingsLocked() {
        if (storage == null) return;
        storage.saveGlobalSettings(levelSettingsToEntries(globalSettings), false);
    }

    private void persistWorkInfoSettingsLocked() {
        if (storage == null) return;
        if (workInfoSettings.isEmpty()) {
            storage.deleteWorkInfoSettingsFile();
        } else {
            storage.saveWorkInfoSettings(levelSettingsToEntries(workInfoSettings), false);
        }
    }

    private void persistShelfSettingsLocked(String shelfId) {
        if (storage == null || shelfId == null) return;
        LevelSettings s = shelfSettingsMap.get(shelfId);
        if (s == null || s.isEmpty()) {
            storage.deleteShelfSettingsFile(shelfId);
        } else {
            storage.saveShelfSettings(shelfId, levelSettingsToEntries(s), false);
        }
    }

    private void persistBookSettingsLocked(String bookUri) {
        if (storage == null || bookUri == null) return;
        LevelSettings b = bookSettingsMap.get(bookUri);
        if (b == null || b.isEmpty()) {
            storage.deleteBookSettingsFile(bookUri);
        } else {
            storage.saveBookSettings(bookUri, levelSettingsToEntries(b), false);
        }
    }

    private void evictShelfSettingsFromMemory(@NonNull String shelfId) {
        Set<SettingKey> affected;
        synchronized (writeLock) {
            LevelSettings removed = shelfSettingsMap.remove(shelfId);
            loadedShelfIds.remove(shelfId);
            invalidateSnapshotsLocked(SettingContext.shelf(shelfId));
            affected = (removed != null && !removed.isEmpty())
                    ? Collections.unmodifiableSet(EnumSet.copyOf(removed.getAll().keySet()))
                    : Collections.emptySet();
        }
        if (!affected.isEmpty()) {
            notifyListeners(SettingContext.shelf(shelfId), affected);
        }
    }

    private void evictBookSettingsFromMemory(@NonNull Collection<String> uriVariants) {
        synchronized (writeLock) {
            Set<String> rawTargets = new HashSet<>();
            Set<String> normTargets = new HashSet<>();
            for (String v : uriVariants) {
                if (v != null && !v.trim().isEmpty()) {
                    rawTargets.add(v.trim());
                    String norm = StorageUriNormalizer.normalizeUriKey(v);
                    if (!norm.isEmpty()) normTargets.add(norm);
                }
            }
            Iterator<String> it = bookSettingsMap.keySet().iterator();
            while (it.hasNext()) {
                String key = it.next();
                String norm = StorageUriNormalizer.normalizeUriKey(key);
                if (rawTargets.contains(key.trim()) || (!norm.isEmpty() && normTargets.contains(norm))) {
                    it.remove();
                }
            }
            Iterator<String> loadedIt = loadedBookUris.iterator();
            while (loadedIt.hasNext()) {
                String key = loadedIt.next();
                String norm = StorageUriNormalizer.normalizeUriKey(key);
                if (rawTargets.contains(key.trim()) || (!norm.isEmpty() && normTargets.contains(norm))) {
                    loadedIt.remove();
                }
            }
            invalidateBookSnapshotsByVariantsLocked(rawTargets, normTargets);
        }
    }

    private void migrateBookSettingsInMemory(@NonNull String oldUri, @NonNull String newUri) {
        if (oldUri.equals(newUri)) return;
        synchronized (writeLock) {
            LevelSettings moved = bookSettingsMap.remove(oldUri);
            String oldNorm = StorageUriNormalizer.normalizeUriKey(oldUri);
            if (moved == null && !oldNorm.isEmpty()) {
                Iterator<Map.Entry<String, LevelSettings>> it = bookSettingsMap.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<String, LevelSettings> entry = it.next();
                    if (oldNorm.equals(StorageUriNormalizer.normalizeUriKey(entry.getKey()))) {
                        moved = entry.getValue();
                        it.remove();
                        break;
                    }
                }
            }
            loadedBookUris.remove(oldUri);
            loadedBookUris.remove(newUri);
            if (moved != null && !moved.isEmpty()) {
                bookSettingsMap.put(newUri, moved);
                loadedBookUris.add(newUri);
            }
            Set<String> rawTargets = new HashSet<>();
            rawTargets.add(oldUri);
            rawTargets.add(newUri);
            Set<String> normTargets = new HashSet<>();
            if (!oldNorm.isEmpty()) normTargets.add(oldNorm);
            String newNorm = StorageUriNormalizer.normalizeUriKey(newUri);
            if (!newNorm.isEmpty()) normTargets.add(newNorm);
            invalidateBookSnapshotsByVariantsLocked(rawTargets, normTargets);
        }
    }

    private void pruneOrphanSettingsFromMemory(@NonNull Set<String> activeShelfIds,
                                               @NonNull Set<String> activeNormalizedBookUris) {
        synchronized (writeLock) {
            shelfSettingsMap.keySet().removeIf(id -> !activeShelfIds.contains(id));
            loadedShelfIds.removeIf(id -> !activeShelfIds.contains(id));
            bookSettingsMap.keySet().removeIf(uri -> {
                String norm = StorageUriNormalizer.normalizeUriKey(uri);
                return norm.isEmpty() || !activeNormalizedBookUris.contains(norm);
            });
            loadedBookUris.removeIf(uri -> {
                String norm = StorageUriNormalizer.normalizeUriKey(uri);
                return norm.isEmpty() || !activeNormalizedBookUris.contains(norm);
            });
            scopedSnapshots.keySet().removeIf(ctx -> {
                if (ctx.getShelfId() != null && !activeShelfIds.contains(ctx.getShelfId())) {
                    return true;
                }
                if (ctx.isSingleBook() && ctx.getBookUri() != null) {
                    String norm = StorageUriNormalizer.normalizeUriKey(ctx.getBookUri());
                    return norm.isEmpty() || !activeNormalizedBookUris.contains(norm);
                }
                return false;
            });
        }
    }

    // =========================================================================
    // 监听器机制
    // =========================================================================

    private static final class NotificationEvent {
        final SettingContext context;
        final Set<SettingKey> changedKeys;

        NotificationEvent(@NonNull SettingContext context, @NonNull Set<SettingKey> changedKeys) {
            this.context = context;
            this.changedKeys = changedKeys;
        }
    }

    public void registerListener(OnSettingsChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void unregisterListener(OnSettingsChangeListener listener) {
        listeners.remove(listener);
    }

    public void addListener(OnSettingsChangeListener listener) {
        registerListener(listener);
    }

    public void removeListener(OnSettingsChangeListener listener) {
        unregisterListener(listener);
    }

    private void dispatchNotifications(@NonNull List<NotificationEvent> events) {
        for (NotificationEvent event : events) {
            notifyListeners(event.context, event.changedKeys);
        }
    }

    protected void notifyListeners(@NonNull SettingContext context, @NonNull Set<SettingKey> changedKeys) {
        for (OnSettingsChangeListener listener : listeners) {
            try {
                listener.onSettingsChanged(context, changedKeys);
            } catch (Exception ignored) {
            }
        }
    }

    // =========================================================================
    // 快照获取方法 (仅限 settings 包内部页面使用)
    // =========================================================================

    public LevelSettings getGlobalSettings() {
        synchronized (writeLock) {
            return new LevelSettings(globalSettings);
        }
    }

    public LevelSettings getWorkInfoSettings() {
        synchronized (writeLock) {
            return new LevelSettings(workInfoSettings);
        }
    }

    public LevelSettings getEffectiveSettings(@Nullable SettingContext context) {
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        ResolvedSnapshot snap = getSnapshot(ctx);
        LevelSettings snapshot = new LevelSettings();
        Object[] vals = snap.values;
        for (int i = 0; i < ALL_KEYS.length; i++) {
            Object val = vals[i];
            if (val != null) {
                snapshot.set(ALL_KEYS[i], val);
            }
        }
        return snapshot;
    }

    public LevelSettings getBookSettings(String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) {
            return new LevelSettings();
        }
        synchronized (writeLock) {
            ensureBookLoadedLocked(bookUri);
            LevelSettings b = bookSettingsMap.get(bookUri);
            return b != null ? new LevelSettings(b) : new LevelSettings();
        }
    }

    public LevelSettings getShelfSettings(String shelfId) {
        if (shelfId == null || shelfId.trim().isEmpty()) {
            return new LevelSettings();
        }
        synchronized (writeLock) {
            ensureShelfLoadedLocked(shelfId);
            LevelSettings s = shelfSettingsMap.get(shelfId);
            return s != null ? new LevelSettings(s) : new LevelSettings();
        }
    }

    // =========================================================================
    // Theme 便捷辅助方法
    // =========================================================================

    public ThemeType getHomeThemeType() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getThemeType() : ThemeSetting.createDefaultAppTheme().getThemeType();
    }

    public void setHomeThemeType(ThemeType type) {
        ThemeSetting s = get(SettingKey.APP_THEME);
        if (s == null) s = ThemeSetting.createDefaultAppTheme();
        set(SettingKey.APP_THEME, s.withThemeType(type));
    }

    public int getEffectiveHomeBgColor() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.toThemePalette().primaryBg : io.github.lecret4.zreader.theme.ThemePalette.getDefaultApp().primaryBg;
    }

    public int getEffectiveHomeBarColor() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.toThemePalette().barBg : io.github.lecret4.zreader.theme.ThemePalette.getDefaultApp().barBg;
    }

    public int getEffectiveHomeTextColor() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.toThemePalette().primaryText : io.github.lecret4.zreader.theme.ThemePalette.getDefaultApp().primaryText;
    }

    public int getHomeCustomCardColor() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.toThemePalette().cardBg : io.github.lecret4.zreader.theme.ThemePalette.getDefaultApp().cardBg;
    }

    public Integer getHomeCustomTextSub() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getCustomTextSub() : null;
    }

    public Integer getHomeCustomDivider() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getCustomDivider() : null;
    }

    public Integer getHomeCustomAccent() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getCustomAccent() : null;
    }

    public Integer getHomeCustomSurfaceBg() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getCustomSurfaceBg() : null;
    }

    public Integer getHomeCustomNavBarBg() {
        ThemeSetting s = get(SettingKey.APP_THEME);
        return s != null ? s.getCustomNavBarBg() : null;
    }
}
