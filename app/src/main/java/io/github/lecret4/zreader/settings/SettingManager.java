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
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 设置管理中心 (SettingManager)
 * 职责：
 * 1. 集中管理全局、书架、单本以及作品信息卡片（WORK_INFO）四级 LevelSettings 配置；
 * 2. 对外提供基于 SettingContext 的统一取值与存值接口；
 * 3. 严格遵循 Schema-Driven 规则，无任何特定业务设置项的硬编码分支；
 * 4. 读写内存双向直通 (Write-through)，取值始终保证最新。
 *
 * 【架构红线约束 WARNING】：
 * SettingManager 负责管理所有的 LevelSettings，绝不将 LevelSettings 暴露给 setting 包外的任何模块。
 * 外部模块严禁感知或引用 LevelSettings，所有对设置项的读取与定制均必须唯一经由 SettingManager 进行！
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
        void onSettingsChanged(@NonNull SettingContext context);
    }

    private static volatile SettingManager instance;

    @Nullable
    protected final IStorageService storage;
    protected final LevelSettings globalSettings = new LevelSettings();
    protected final LevelSettings workInfoSettings = new LevelSettings();
    protected final Map<String, LevelSettings> shelfSettingsMap = new ConcurrentHashMap<>();
    protected final Map<String, LevelSettings> bookSettingsMap = new ConcurrentHashMap<>();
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
                    shelfSettingsMap.remove(shelfId);
                    notifyListeners(SettingContext.shelf(shelfId));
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
            loadGlobalSettings();
            loadAllPersistedOverrides();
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
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);

        Object val = null;
        if (ctx.isWorkInfo()) {
            boolean allowWorkInfo = (def == null || def.supportsScope(SettingScope.WORK_INFO));
            if (allowWorkInfo && workInfoSettings.get(key) != null) {
                val = workInfoSettings.get(key);
            } else if (globalSettings.get(key) != null) {
                val = globalSettings.get(key);
            }
        } else {
            boolean allowBook = ctx.isSingleBook() && (def == null || def.supportsScope(SettingScope.SINGLE_BOOK));
            boolean allowShelf = (ctx.isSingleBook() || ctx.isShelf()) && (def == null || def.supportsScope(SettingScope.SHELF));

            String bookUri = ctx.getBookUri();
            String shelfId = ctx.getShelfId();

            LevelSettings bookSettings = (allowBook && bookUri != null) ? bookSettingsMap.get(bookUri) : null;
            LevelSettings shelfSettings = (allowShelf && shelfId != null) ? shelfSettingsMap.get(shelfId) : null;

            if (bookSettings != null && bookSettings.get(key) != null) {
                val = bookSettings.get(key);
            } else if (shelfSettings != null && shelfSettings.get(key) != null) {
                val = shelfSettings.get(key);
            } else if (globalSettings.get(key) != null) {
                val = globalSettings.get(key);
            }
        }

        if (val == null) {
            return def != null ? (T) def.getDefaultValue() : null;
        }

        if (def != null) {
            Class<?> expectedType = def.getValueType();
            if (expectedType != null && expectedType != Void.class && !expectedType.isInstance(val)) {
                return coerceOrDefault(val, expectedType, (T) def.getDefaultValue());
            }
        }
        return (T) val;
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
        Object val = get(key, context);
        if (val == null) return fallback;
        if (clazz != null) {
            if (clazz.isInstance(val)) {
                return (T) val;
            }
            return coerceOrDefault(val, clazz, fallback);
        }
        return (T) val;
    }

    @SuppressWarnings("unchecked")
    private <T> T coerceOrDefault(Object val, Class<?> targetType, T fallback) {
        if (Number.class.isAssignableFrom(targetType) && val instanceof Number) {
            return (T) coerceNumber((Number) val, targetType);
        }
        if (java.util.Set.class.isAssignableFrom(targetType) && val instanceof java.util.Collection) {
            return (T) new java.util.HashSet<>((java.util.Collection<?>) val);
        }
        if (java.util.List.class.isAssignableFrom(targetType) && val instanceof java.util.Collection) {
            return (T) new java.util.ArrayList<>((java.util.Collection<?>) val);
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
    // 极简存值与重置接口 (Setters & Reset)
    // =========================================================================

    public <T> void set(SettingKey key, T value) {
        set(key, value, SettingContext.global());
    }

    @SuppressWarnings("unchecked")
    public <T> void set(SettingKey key, T value, @Nullable SettingContext context) {
        if (key == null) return;
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);
        if (value instanceof Number && def != null && def.getValueType() != null) {
            if (def.getValueType() == Float.class) {
                value = (T) Float.valueOf(((Number) value).floatValue());
            } else if (def.getValueType() == Integer.class) {
                value = (T) Integer.valueOf(((Number) value).intValue());
            } else if (def.getValueType() == Double.class) {
                value = (T) Double.valueOf(((Number) value).doubleValue());
            } else if (def.getValueType() == Long.class) {
                value = (T) Long.valueOf(((Number) value).longValue());
            }
        }

        if (ctx.isWorkInfo()) {
            boolean allowWorkInfo = (def == null || def.supportsScope(SettingScope.WORK_INFO));
            if (allowWorkInfo) {
                if (value == null) {
                    reset(key, ctx);
                    return;
                }
                workInfoSettings.set(key, value);
                persistWorkInfoSettings();
                notifyListeners(SettingContext.workInfo());
                return;
            }
        } else if (ctx.isSingleBook()) {
            boolean allowBook = (def == null || def.supportsScope(SettingScope.SINGLE_BOOK));
            String bookUri = ctx.getBookUri();
            if (bookUri != null && allowBook) {
                if (value == null) {
                    reset(key, ctx);
                    return;
                }
                LevelSettings b = bookSettingsMap.get(bookUri);
                if (b == null) {
                    b = new LevelSettings();
                    bookSettingsMap.put(bookUri, b);
                }
                b.set(key, value);
                persistBookSettings(bookUri);
                notifyListeners(ctx);
                return;
            }
            boolean allowShelf = (def == null || def.supportsScope(SettingScope.SHELF));
            String shelfId = ctx.getShelfId();
            if (shelfId != null && allowShelf) {
                saveToShelf(key, value, shelfId);
                return;
            }
        } else if (ctx.isShelf()) {
            boolean allowShelf = (def == null || def.supportsScope(SettingScope.SHELF));
            String shelfId = ctx.getShelfId();
            if (shelfId != null && allowShelf) {
                saveToShelf(key, value, shelfId);
                return;
            }
        }

        if (!ctx.isGlobal() && def != null && !def.isGlobalOnly()) {
            // 非 globalOnly 设置项在不受支持的非全局作用域下写入时直接忽略，避免误改全局默认值
            return;
        }

        // 全局设置（以及在非全局作用域修改 globalOnly 项时回落到全局层）
        if (value == null) {
            globalSettings.remove(key);
        } else {
            globalSettings.set(key, value);
        }
        persistGlobalSettings();
        notifyListeners(SettingContext.global());
    }

    private <T> void saveToShelf(SettingKey key, T value, String shelfId) {
        SettingContext shelfCtx = SettingContext.shelf(shelfId);
        if (value == null) {
            reset(key, shelfCtx);
            return;
        }
        LevelSettings s = shelfSettingsMap.get(shelfId);
        if (s == null) {
            s = new LevelSettings();
            shelfSettingsMap.put(shelfId, s);
        }
        s.set(key, value);
        persistShelfSettings(shelfId);
        notifyListeners(shelfCtx);
    }

    public void set(String keyStr, Object value, @Nullable SettingContext context) {
        SettingKey key = SettingKey.fromKey(keyStr);
        if (key != null) {
            set(key, value, context);
        }
    }

    public void reset(SettingKey key, @Nullable SettingContext context) {
        if (key == null || context == null || context.isGlobal()) return;

        if (context.isWorkInfo()) {
            if (workInfoSettings.has(key)) {
                workInfoSettings.remove(key);
                persistWorkInfoSettings();
                notifyListeners(SettingContext.workInfo());
            }
            return;
        }

        if (context.isSingleBook()) {
            String bookUri = context.getBookUri();
            if (bookUri != null) {
                LevelSettings b = bookSettingsMap.get(bookUri);
                if (b != null) {
                    b.remove(key);
                    if (b.isEmpty()) {
                        bookSettingsMap.remove(bookUri);
                    }
                    persistBookSettings(bookUri);
                    notifyListeners(context);
                }
            }
            return;
        }

        if (context.isShelf()) {
            String shelfId = context.getShelfId();
            if (shelfId != null) {
                LevelSettings s = shelfSettingsMap.get(shelfId);
                if (s != null) {
                    s.remove(key);
                    if (s.isEmpty()) {
                        shelfSettingsMap.remove(shelfId);
                    }
                    persistShelfSettings(shelfId);
                    notifyListeners(SettingContext.shelf(shelfId));
                }
            }
        }
    }

    public void reset(String keyStr, @Nullable SettingContext context) {
        SettingKey key = SettingKey.fromKey(keyStr);
        if (key != null) {
            reset(key, context);
        }
    }

    public void resetGlobalSetting(SettingKey key) {
        if (key == null) return;
        globalSettings.remove(key);
        persistGlobalSettings();
        notifyListeners(SettingContext.global());
    }

    public void resetSearchSettings() {
        List<SettingDefinition<?>> list = new ArrayList<>();
        list.addAll(SettingDefinitions.getByGroup(io.github.lecret4.zreader.settings.definition.ViewGroup.AO3_CARD_PREVIEW));
        list.addAll(SettingDefinitions.getByGroup(io.github.lecret4.zreader.settings.definition.ViewGroup.AO3_CARD_STYLE));
        for (SettingDefinition<?> def : list) {
            globalSettings.remove(def.getKey());
        }
        persistGlobalSettings();
        notifyListeners(SettingContext.global());
    }

    public boolean isCustomized(SettingKey key, @Nullable SettingContext context) {
        if (key == null || context == null || context.isGlobal()) return false;
        SettingDefinition<?> def = SettingDefinitions.getByKey(key);
        if (def != null && !def.supportsScope(context.getScope())) {
            return false;
        }
        if (context.isWorkInfo()) {
            return workInfoSettings.has(key);
        }
        if (context.isSingleBook()) {
            String bookUri = context.getBookUri();
            if (bookUri == null) return false;
            LevelSettings b = bookSettingsMap.get(bookUri);
            return b != null && b.has(key);
        }
        if (context.isShelf()) {
            String shelfId = context.getShelfId();
            if (shelfId == null) return false;
            LevelSettings s = shelfSettingsMap.get(shelfId);
            return s != null && s.has(key);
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
            LevelSettings b = bookSettingsMap.get(context.getBookUri());
            if (b != null && b.has(key)) return LayerSource.BOOK;
        }
        if (allowShelf && context.getShelfId() != null) {
            LevelSettings s = shelfSettingsMap.get(context.getShelfId());
            if (s != null && s.has(key)) return LayerSource.SHELF;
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
        globalSettings.clear();
        globalSettings.putAll(settings.getAll());
        persistGlobalSettings();
        notifyListeners(SettingContext.global());
    }

    public void saveWorkInfoSettings(LevelSettings settings) {
        workInfoSettings.clear();
        if (settings != null && !settings.isEmpty()) {
            workInfoSettings.putAll(settings.getAll());
        }
        persistWorkInfoSettings();
        notifyListeners(SettingContext.workInfo());
    }

    public void clearWorkInfoSettings() {
        workInfoSettings.clear();
        persistWorkInfoSettings();
        notifyListeners(SettingContext.workInfo());
    }

    public boolean hasWorkInfoOverrides() {
        return !workInfoSettings.isEmpty();
    }

    public void saveBookSettings(String bookUri, LevelSettings settings) {
        if (bookUri == null || bookUri.trim().isEmpty()) return;
        if (settings == null || settings.isEmpty()) {
            bookSettingsMap.remove(bookUri);
        } else {
            bookSettingsMap.put(bookUri, new LevelSettings(settings));
        }
        persistBookSettings(bookUri);
        notifyListeners(SettingContext.forReader(null, bookUri));
    }

    public void clearBookSettings(String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) return;
        bookSettingsMap.remove(bookUri);
        persistBookSettings(bookUri);
        notifyListeners(SettingContext.forReader(null, bookUri));
    }

    public void saveShelfSettings(String shelfId, LevelSettings settings) {
        if (shelfId == null || shelfId.trim().isEmpty()) return;
        if (settings == null || settings.isEmpty()) {
            shelfSettingsMap.remove(shelfId);
        } else {
            shelfSettingsMap.put(shelfId, new LevelSettings(settings));
        }
        persistShelfSettings(shelfId);
        notifyListeners(SettingContext.shelf(shelfId));
    }

    public void clearShelfSettings(String shelfId) {
        if (shelfId == null || shelfId.trim().isEmpty()) return;
        shelfSettingsMap.remove(shelfId);
        persistShelfSettings(shelfId);
        notifyListeners(SettingContext.shelf(shelfId));
    }

    public boolean hasShelfOverrides(String shelfId) {
        if (shelfId == null || shelfId.trim().isEmpty()) return false;
        LevelSettings s = shelfSettingsMap.get(shelfId);
        return s != null && !s.isEmpty();
    }

    public boolean hasBookOverrides(String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) return false;
        LevelSettings b = bookSettingsMap.get(bookUri);
        return b != null && !b.isEmpty();
    }

    public void clearShelfOverrides(String shelfId) {
        clearShelfSettings(shelfId);
    }

    public void clearBookOverrides(String bookUri) {
        clearBookSettings(bookUri);
    }

    // =========================================================================
    // LevelSettings 持久化存储
    // =========================================================================

    private void loadGlobalSettings() {
        if (storage == null) return;
        Map<String, Object> entries = storage.loadGlobalSettings();
        if (entries.isEmpty()) return;
        for (SettingDefinition<?> def : SettingDefinitions.getAll()) {
            String prefKey = def.getKey().getKey();
            Object val = SettingValueSerializer.readFromEntries(entries, prefKey, def);
            if (val != null) {
                globalSettings.set(def.getKey(), val);
            }
        }
    }

    private void loadAllPersistedOverrides() {
        if (storage == null) return;
        try {
            for (String shelfId : storage.listShelfOverrideIds()) {
                LevelSettings s = loadShelfSettings(shelfId);
                if (s != null && !s.isEmpty()) {
                    shelfSettingsMap.put(shelfId, s);
                }
            }
        } catch (Exception ignored) {
        }
        try {
            LevelSettings w = entriesToLevelSettings(storage.loadWorkInfoSettings());
            if (w != null && !w.isEmpty()) {
                workInfoSettings.putAll(w.getAll());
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
        for (SettingDefinition<?> def : SettingDefinitions.getAll()) {
            String prefKey = def.getKey().getKey();
            Object val = SettingValueSerializer.readFromEntries(entries, prefKey, def);
            if (val != null) {
                if (settings == null) settings = new LevelSettings();
                settings.set(def.getKey(), val);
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

    private void persistGlobalSettings() {
        if (storage == null) return;
        storage.saveGlobalSettings(levelSettingsToEntries(globalSettings), false);
    }

    private void persistWorkInfoSettings() {
        if (storage == null) return;
        if (workInfoSettings.isEmpty()) {
            storage.deleteWorkInfoSettingsFile();
        } else {
            storage.saveWorkInfoSettings(levelSettingsToEntries(workInfoSettings), false);
        }
    }

    private void persistShelfSettings(String shelfId) {
        if (storage == null || shelfId == null) return;
        LevelSettings s = shelfSettingsMap.get(shelfId);
        if (s == null || s.isEmpty()) {
            storage.deleteShelfSettingsFile(shelfId);
        } else {
            storage.saveShelfSettings(shelfId, levelSettingsToEntries(s), false);
        }
    }

    private void persistBookSettings(String bookUri) {
        if (storage == null || bookUri == null) return;
        LevelSettings b = bookSettingsMap.get(bookUri);
        if (b == null || b.isEmpty()) {
            storage.deleteBookSettingsFile(bookUri);
        } else {
            storage.saveBookSettings(bookUri, levelSettingsToEntries(b), false);
        }
    }

    private void evictBookSettingsFromMemory(@NonNull Collection<String> uriVariants) {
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
    }

    private void migrateBookSettingsInMemory(@NonNull String oldUri, @NonNull String newUri) {
        if (oldUri.equals(newUri)) return;
        LevelSettings moved = bookSettingsMap.remove(oldUri);
        if (moved == null) {
            String oldNorm = StorageUriNormalizer.normalizeUriKey(oldUri);
            if (!oldNorm.isEmpty()) {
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
        }
        if (moved != null && !moved.isEmpty()) {
            bookSettingsMap.put(newUri, moved);
        }
    }

    private void pruneOrphanSettingsFromMemory(@NonNull Set<String> activeShelfIds,
                                               @NonNull Set<String> activeNormalizedBookUris) {
        shelfSettingsMap.keySet().removeIf(id -> !activeShelfIds.contains(id));
        bookSettingsMap.keySet().removeIf(uri -> {
            String norm = StorageUriNormalizer.normalizeUriKey(uri);
            return norm.isEmpty() || !activeNormalizedBookUris.contains(norm);
        });
    }

    // =========================================================================
    // 监听器机制
    // =========================================================================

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

    protected void notifyListeners(@NonNull SettingContext context) {
        for (OnSettingsChangeListener listener : listeners) {
            try {
                listener.onSettingsChanged(context);
            } catch (Exception ignored) {
            }
        }
    }

    // =========================================================================
    // 快照获取方法
    // =========================================================================

    public LevelSettings getGlobalSettings() {
        return new LevelSettings(globalSettings);
    }

    public LevelSettings getWorkInfoSettings() {
        return new LevelSettings(workInfoSettings);
    }

    public LevelSettings getEffectiveSettings(@Nullable SettingContext context) {
        SettingContext ctx = (context != null) ? context : SettingContext.global();
        LevelSettings snapshot = new LevelSettings();
        for (SettingDefinition<?> def : SettingDefinitions.getAll()) {
            Object val = get(def.getKey(), ctx);
            if (val != null) {
                snapshot.set(def.getKey(), val);
            }
        }
        populateExtraKeys(snapshot, globalSettings, ctx);
        if (ctx.isWorkInfo()) {
            populateExtraKeys(snapshot, workInfoSettings, ctx);
        } else {
            String shelfId = ctx.getShelfId();
            if ((ctx.isShelf() || ctx.isSingleBook()) && shelfId != null && shelfSettingsMap.containsKey(shelfId)) {
                populateExtraKeys(snapshot, shelfSettingsMap.get(shelfId), ctx);
            }
            String bookUri = ctx.getBookUri();
            if (ctx.isSingleBook() && bookUri != null && bookSettingsMap.containsKey(bookUri)) {
                populateExtraKeys(snapshot, bookSettingsMap.get(bookUri), ctx);
            }
        }
        return snapshot;
    }

    private void populateExtraKeys(LevelSettings snapshot, LevelSettings source, SettingContext ctx) {
        if (source == null) return;
        for (SettingKey k : source.getAll().keySet()) {
            if (!snapshot.has(k)) {
                Object val = get(k, ctx);
                if (val != null) {
                    snapshot.set(k, val);
                }
            }
        }
    }

    public LevelSettings getBookSettings(String bookUri) {
        LevelSettings b = bookSettingsMap.get(bookUri);
        if (b == null) {
            b = loadBookSettings(bookUri);
            if (b != null) {
                bookSettingsMap.put(bookUri, b);
            }
        }
        return b != null ? new LevelSettings(b) : new LevelSettings();
    }

    public LevelSettings getShelfSettings(String shelfId) {
        LevelSettings s = shelfSettingsMap.get(shelfId);
        if (s == null) {
            s = loadShelfSettings(shelfId);
            if (s != null) {
                shelfSettingsMap.put(shelfId, s);
            }
        }
        return s != null ? new LevelSettings(s) : new LevelSettings();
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
