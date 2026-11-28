package io.github.lecret4.zreader.translation.glossary;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.util.AppServices;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 术语对照库管理中心 (GlossaryManager)
 * 职责：
 * 1. 集中管理全部术语条目与新增默认偏好，持久化全部经由 IStorageService；
 * 2. 维护单调递增版本号 (revision)，供翻译缓存与 AO3 作品指纹联动失效；
 * 3. 根据 SettingContext 解析当前上下文生效的术语集合，并按匹配规则与优先级排序。
 */
public class GlossaryManager {

    private static final String TAG = "GlossaryManager";

    public static final class GlossaryChangeEvent {
        public enum Action {
            ADDED,
            UPDATED,
            DELETED,
            TOGGLED,
            BULK_CHANGED
        }

        @NonNull
        public final Action action;
        @Nullable
        public final GlossaryEntry previousEntry;
        @Nullable
        public final GlossaryEntry currentEntry;
        public final long revision;

        private GlossaryChangeEvent(@NonNull Action action,
                                    @Nullable GlossaryEntry previousEntry,
                                    @Nullable GlossaryEntry currentEntry,
                                    long revision) {
            this.action = action;
            this.previousEntry = previousEntry;
            this.currentEntry = currentEntry;
            this.revision = revision;
        }

        @NonNull
        public static GlossaryChangeEvent added(@NonNull GlossaryEntry entry, long revision) {
            return new GlossaryChangeEvent(Action.ADDED, null, entry, revision);
        }

        @NonNull
        public static GlossaryChangeEvent updated(@NonNull GlossaryEntry previousEntry,
                                                  @NonNull GlossaryEntry currentEntry,
                                                  long revision) {
            return new GlossaryChangeEvent(Action.UPDATED, previousEntry, currentEntry, revision);
        }

        @NonNull
        public static GlossaryChangeEvent deleted(@NonNull GlossaryEntry previousEntry, long revision) {
            return new GlossaryChangeEvent(Action.DELETED, previousEntry, null, revision);
        }

        @NonNull
        public static GlossaryChangeEvent toggled(@NonNull GlossaryEntry previousEntry,
                                                  @NonNull GlossaryEntry currentEntry,
                                                  long revision) {
            return new GlossaryChangeEvent(Action.TOGGLED, previousEntry, currentEntry, revision);
        }

        @NonNull
        public static GlossaryChangeEvent bulkChanged(long revision) {
            return new GlossaryChangeEvent(Action.BULK_CHANGED, null, null, revision);
        }
    }

    public interface OnGlossaryChangeListener {
        void onGlossaryChanged(@NonNull GlossaryChangeEvent event);
    }

    public static final class ApplicableTerm {
        @NonNull
        public final GlossaryEntry entry;
        public final int tier;

        public ApplicableTerm(@NonNull GlossaryEntry entry, int tier) {
            this.entry = entry;
            this.tier = tier;
        }
    }

    private static volatile GlossaryManager sInstance;

    @Nullable
    private final Context appContext;
    @Nullable
    private final IStorageService storage;
    @Nullable
    private final ShelfManager customShelfManager;

    private final Object lock = new Object();
    private final List<GlossaryEntry> entries = new ArrayList<>();
    @NonNull
    private GlossaryDefaults lastAddDefaults = GlossaryDefaults.createInitial();
    private final AtomicLong revision = new AtomicLong(1L);
    private final List<OnGlossaryChangeListener> listeners = new CopyOnWriteArrayList<>();

    public static GlossaryManager getInstance(@Nullable Context context) {
        if (sInstance == null) {
            synchronized (GlossaryManager.class) {
                if (sInstance == null) {
                    Context ctx = context != null ? context.getApplicationContext() : AppServices.getAppContext();
                    sInstance = new GlossaryManager(ctx);
                }
            }
        }
        return sInstance;
    }

    @NonNull
    public static GlossaryManager getInstance() {
        return getInstance(AppServices.getAppContext());
    }

    public static void setInstance(@Nullable GlossaryManager custom) {
        synchronized (GlossaryManager.class) {
            sInstance = custom;
        }
    }

    @NonNull
    public static GlossaryManager createForTesting(@Nullable IStorageService storage) {
        return new GlossaryManager(null, storage, null);
    }

    @NonNull
    public static GlossaryManager createForTesting(@Nullable IStorageService storage,
                                                   @Nullable ShelfManager shelfManager) {
        return new GlossaryManager(null, storage, shelfManager);
    }

    private GlossaryManager(@Nullable Context context) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.storage = (this.appContext != null) ? StorageManager.getInstance(this.appContext) : null;
        this.customShelfManager = null;
        loadFromStorage();
    }

    private GlossaryManager(@Nullable Context appContext,
                            @Nullable IStorageService storage,
                            @Nullable ShelfManager shelfManager) {
        this.appContext = appContext;
        this.storage = storage;
        this.customShelfManager = shelfManager;
        loadFromStorage();
    }

    public void addListener(@Nullable OnGlossaryChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnGlossaryChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyChanged(@NonNull GlossaryChangeEvent event) {
        for (OnGlossaryChangeListener listener : listeners) {
            try {
                listener.onGlossaryChanged(event);
            } catch (Throwable ignored) {
            }
        }
    }

    public long getRevision() {
        return revision.get();
    }

    @NonNull
    public List<GlossaryEntry> getAllEntries() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    public int getEntryCount() {
        synchronized (lock) {
            return entries.size();
        }
    }

    public int getEnabledCount() {
        synchronized (lock) {
            int count = 0;
            for (GlossaryEntry entry : entries) {
                if (entry.isEnabled()) {
                    count++;
                }
            }
            return count;
        }
    }

    @Nullable
    public GlossaryEntry getEntryById(@Nullable String id) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        String clean = id.trim();
        synchronized (lock) {
            for (GlossaryEntry entry : entries) {
                if (clean.equals(entry.getId())) {
                    return entry;
                }
            }
        }
        return null;
    }

    @NonNull
    public GlossaryDefaults getLastAddDefaults() {
        synchronized (lock) {
            return lastAddDefaults;
        }
    }

    @Nullable
    public GlossaryEntry addEntry(@Nullable String source,
                                  @Nullable String target,
                                  @NonNull GlossaryEntry.ScopeType scopeType,
                                  @Nullable String scopeId,
                                  boolean ignoreCase,
                                  boolean enabled) {
        String cleanSource = source != null ? source.trim() : "";
        String cleanTarget = target != null ? target.trim() : "";
        if (cleanSource.isEmpty() || cleanTarget.isEmpty()) {
            return null;
        }
        long now = System.currentTimeMillis();
        String id = "term_" + now + "_" + UUID.randomUUID().toString().substring(0, 8);
        GlossaryEntry entry = new GlossaryEntry(
                id, cleanSource, cleanTarget, scopeType, scopeId,
                ignoreCase, enabled, now, now
        );
        if (!entry.isValidRule()) {
            return null;
        }

        long newRevision;
        synchronized (lock) {
            entries.add(0, entry);
            lastAddDefaults = new GlossaryDefaults(entry.getScopeType(), entry.getScopeId(), ignoreCase);
            newRevision = revision.incrementAndGet();
            saveToStorageSyncLocked();
        }
        notifyChanged(GlossaryChangeEvent.added(entry, newRevision));
        return entry;
    }

    @Nullable
    public GlossaryEntry updateEntry(@Nullable String id,
                                     @Nullable String source,
                                     @Nullable String target,
                                     @NonNull GlossaryEntry.ScopeType scopeType,
                                     @Nullable String scopeId,
                                     boolean ignoreCase,
                                     boolean enabled) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        String cleanId = id.trim();
        String cleanSource = source != null ? source.trim() : "";
        String cleanTarget = target != null ? target.trim() : "";
        if (cleanSource.isEmpty() || cleanTarget.isEmpty()) {
            return null;
        }

        GlossaryEntry previousEntry = null;
        GlossaryEntry updated = null;
        long newRevision = 0;
        synchronized (lock) {
            for (int i = 0; i < entries.size(); i++) {
                GlossaryEntry existing = entries.get(i);
                if (cleanId.equals(existing.getId())) {
                    GlossaryEntry candidate = existing.withUpdatedContent(
                            cleanSource, cleanTarget, scopeType, scopeId, ignoreCase, enabled
                    );
                    if (!candidate.isValidRule()) {
                        return null;
                    }
                    previousEntry = existing;
                    entries.set(i, candidate);
                    updated = candidate;
                    newRevision = revision.incrementAndGet();
                    saveToStorageSyncLocked();
                    break;
                }
            }
        }
        if (updated != null) {
            notifyChanged(GlossaryChangeEvent.updated(previousEntry, updated, newRevision));
        }
        return updated;
    }

    public boolean setEntryEnabled(@Nullable String id, boolean enabled) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String cleanId = id.trim();
        GlossaryEntry previousEntry = null;
        GlossaryEntry toggled = null;
        long newRevision = 0;
        synchronized (lock) {
            for (int i = 0; i < entries.size(); i++) {
                GlossaryEntry existing = entries.get(i);
                if (cleanId.equals(existing.getId())) {
                    if (existing.isEnabled() == enabled) {
                        return true;
                    }
                    previousEntry = existing;
                    toggled = existing.withEnabled(enabled);
                    entries.set(i, toggled);
                    newRevision = revision.incrementAndGet();
                    saveToStorageAsyncLocked();
                    break;
                }
            }
        }
        if (toggled != null) {
            notifyChanged(GlossaryChangeEvent.toggled(previousEntry, toggled, newRevision));
            return true;
        }
        return false;
    }

    public boolean deleteEntry(@Nullable String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String cleanId = id.trim();
        GlossaryEntry removed = null;
        long newRevision = 0;
        synchronized (lock) {
            for (int i = 0; i < entries.size(); i++) {
                if (cleanId.equals(entries.get(i).getId())) {
                    removed = entries.remove(i);
                    newRevision = revision.incrementAndGet();
                    saveToStorageSyncLocked();
                    break;
                }
            }
        }
        if (removed != null) {
            notifyChanged(GlossaryChangeEvent.deleted(removed, newRevision));
            return true;
        }
        return false;
    }

    /**
     * 批量删除指定 ID 的术语条目，原子持久化并仅派发一次批量变更事件。
     */
    public int deleteEntries(@Nullable Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        Set<String> targetIds = new HashSet<>();
        for (String id : ids) {
            if (id != null && !id.trim().isEmpty()) {
                targetIds.add(id.trim());
            }
        }
        if (targetIds.isEmpty()) {
            return 0;
        }

        int removedCount = 0;
        long newRevision = 0;
        synchronized (lock) {
            Iterator<GlossaryEntry> it = entries.iterator();
            while (it.hasNext()) {
                if (targetIds.contains(it.next().getId())) {
                    it.remove();
                    removedCount++;
                }
            }
            if (removedCount > 0) {
                newRevision = revision.incrementAndGet();
                saveToStorageSyncLocked();
            }
        }
        if (removedCount > 0) {
            notifyChanged(GlossaryChangeEvent.bulkChanged(newRevision));
        }
        return removedCount;
    }

    /**
     * 识别并计算当前术语库中被同范围重复规则取代的“已失效”条目，返回「已失效条目 ID -> 实际胜出条目」映射。
     * <p>
     * 重复判定标准（必须同时满足）：
     * 1. 作用范围完全一致（同为全局 / 同书架 / 同规范化书本 URI）；
     * 2. 大小写敏感模式相同（区分大小写与忽略大小写属不同匹配层级，互不冲突）；
     * 3. 原文匹配等价（区分大小写时精确相等，忽略大小写时按 Root Locale 忽略大小写相等）。
     * <p>
     * 胜出规则（与实际翻译选用规则保持一致）：
     * 1. 已启用条目优先于已禁用条目；
     * 2. 同启停状态下，术语对照库中位置越靠前越优先（新创建默认插在顶部，编辑不改位置，支持手动拖拽调整）。
     */
    @NonNull
    public Map<String, GlossaryEntry> findSupersededEntries() {
        List<GlossaryEntry> snapshot;
        synchronized (lock) {
            if (entries.size() < 2) {
                return Collections.emptyMap();
            }
            snapshot = new ArrayList<>(entries);
        }

        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < snapshot.size(); i++) {
            GlossaryEntry entry = snapshot.get(i);
            String key = buildDuplicateGroupKey(entry);
            List<Integer> group = groups.get(key);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(key, group);
            }
            group.add(i);
        }

        Map<String, GlossaryEntry> superseded = new LinkedHashMap<>();
        for (List<Integer> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            int winnerIdx = group.get(0);
            GlossaryEntry winner = snapshot.get(winnerIdx);
            for (int j = 1; j < group.size(); j++) {
                int candidateIdx = group.get(j);
                GlossaryEntry candidate = snapshot.get(candidateIdx);
                if (beatsWinner(candidate, candidateIdx, winner, winnerIdx)) {
                    winner = candidate;
                    winnerIdx = candidateIdx;
                }
            }
            for (int idx : group) {
                if (idx != winnerIdx) {
                    GlossaryEntry loser = snapshot.get(idx);
                    superseded.put(loser.getId(), winner);
                }
            }
        }
        return superseded.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(superseded);
    }

    /**
     * 按抽屉/编辑器的「原文 + 作用范围 + 忽略大小写」查询库中当前胜出的同配置重复术语。
     * <p>
     * 胜出顺位与 {@link #findSupersededEntries()} 完全一致：已启用优先于已禁用，同启停状态下列表靠前优先。
     */
    @Nullable
    public GlossaryEntry findEffectiveDuplicate(@Nullable String source,
                                                @NonNull GlossaryEntry.ScopeType scopeType,
                                                @Nullable String scopeId,
                                                boolean ignoreCase) {
        String cleanSource = source != null ? source.trim() : "";
        if (cleanSource.isEmpty()) {
            return null;
        }
        String cleanScopeId = scopeId != null ? scopeId.trim() : "";
        if ((scopeType == GlossaryEntry.ScopeType.SHELF || scopeType == GlossaryEntry.ScopeType.BOOK)
                && cleanScopeId.isEmpty()) {
            return null;
        }
        String targetKey = buildDuplicateGroupKey(cleanSource, scopeType, cleanScopeId, ignoreCase);

        synchronized (lock) {
            GlossaryEntry winner = null;
            int winnerIdx = -1;
            for (int i = 0; i < entries.size(); i++) {
                GlossaryEntry candidate = entries.get(i);
                if (targetKey.equals(buildDuplicateGroupKey(candidate))) {
                    if (winner == null || beatsWinner(candidate, i, winner, winnerIdx)) {
                        winner = candidate;
                        winnerIdx = i;
                    }
                }
            }
            return winner;
        }
    }

    /**
     * 按页面手动拖拽后的可见 ID 顺序重排对应槽位的术语位置（未参与本次筛选的隐藏条目原槽位保持不动）。
     *
     * @return 若实际顺序发生改变并已持久化返回 true；若无需调整或参数无效返回 false。
     */
    public boolean reorderSubset(@Nullable List<String> orderedIds) {
        if (orderedIds == null || orderedIds.size() < 2) {
            return false;
        }
        List<String> normalizedIds = new ArrayList<>(orderedIds.size());
        Set<String> idSet = new HashSet<>();
        for (String id : orderedIds) {
            if (id != null && !id.trim().isEmpty()) {
                String clean = id.trim();
                if (idSet.add(clean)) {
                    normalizedIds.add(clean);
                }
            }
        }
        if (normalizedIds.size() < 2) {
            return false;
        }

        boolean changed = false;
        long newRevision = 0;
        synchronized (lock) {
            List<Integer> targetSlots = new ArrayList<>(normalizedIds.size());
            Map<String, GlossaryEntry> byId = new LinkedHashMap<>();
            for (int i = 0; i < entries.size(); i++) {
                GlossaryEntry e = entries.get(i);
                if (idSet.contains(e.getId())) {
                    targetSlots.add(i);
                    byId.put(e.getId(), e);
                }
            }
            if (targetSlots.size() < 2 || byId.size() != normalizedIds.size()) {
                return false;
            }
            for (int k = 0; k < targetSlots.size(); k++) {
                int slot = targetSlots.get(k);
                GlossaryEntry desired = byId.get(normalizedIds.get(k));
                if (desired == null) {
                    return false;
                }
                if (!entries.get(slot).getId().equals(desired.getId())) {
                    changed = true;
                }
            }
            if (!changed) {
                return false;
            }
            for (int k = 0; k < targetSlots.size(); k++) {
                int slot = targetSlots.get(k);
                entries.set(slot, byId.get(normalizedIds.get(k)));
            }
            newRevision = revision.incrementAndGet();
            saveToStorageSyncLocked();
        }
        notifyChanged(GlossaryChangeEvent.bulkChanged(newRevision));
        return true;
    }

    private static boolean beatsWinner(@NonNull GlossaryEntry candidate,
                                       int candidateIdx,
                                       @NonNull GlossaryEntry currentWinner,
                                       int winnerIdx) {
        if (candidate.isEnabled() != currentWinner.isEnabled()) {
            return candidate.isEnabled();
        }
        return candidateIdx < winnerIdx;
    }

    @NonNull
    private static String buildDuplicateGroupKey(@NonNull GlossaryEntry entry) {
        return buildDuplicateGroupKey(
                entry.getSource(),
                entry.getScopeType(),
                entry.getScopeId(),
                entry.isIgnoreCase()
        );
    }

    @NonNull
    private static String buildDuplicateGroupKey(@NonNull String source,
                                                 @NonNull GlossaryEntry.ScopeType scopeType,
                                                 @Nullable String scopeId,
                                                 boolean ignoreCase) {
        StringBuilder sb = new StringBuilder();
        switch (scopeType) {
            case GLOBAL:
                sb.append("G");
                break;
            case SHELF:
                sb.append("S:");
                sb.append(scopeId != null ? scopeId : "");
                break;
            case BOOK:
                sb.append("B:");
                String rawUri = scopeId != null ? scopeId : "";
                String norm = StorageUriNormalizer.normalizeUriKey(rawUri);
                sb.append(!norm.isEmpty() ? norm : rawUri);
                break;
        }
        sb.append('|').append(ignoreCase ? '1' : '0').append('|');
        sb.append(ignoreCase ? source.toLowerCase(Locale.ROOT) : source);
        return sb.toString();
    }

    public void migrateBookUri(@Nullable String oldUri, @Nullable String newUri) {
        if (oldUri == null || newUri == null || oldUri.trim().isEmpty() || newUri.trim().isEmpty()) {
            return;
        }
        String cleanOld = oldUri.trim();
        String cleanNew = newUri.trim();
        if (cleanOld.equals(cleanNew)) {
            return;
        }
        boolean changed = false;
        long newRevision = 0;
        synchronized (lock) {
            for (int i = 0; i < entries.size(); i++) {
                GlossaryEntry current = entries.get(i);
                GlossaryEntry migrated = current.withMigratedBookUri(cleanOld, cleanNew);
                if (migrated != current) {
                    entries.set(i, migrated);
                    changed = true;
                }
            }
            if (lastAddDefaults.getScopeType() == GlossaryEntry.ScopeType.BOOK
                    && lastAddDefaults.getScopeId() != null) {
                String defUri = lastAddDefaults.getScopeId();
                String oldNorm = StorageUriNormalizer.normalizeUriKey(cleanOld);
                boolean matchedDefault = cleanOld.equals(defUri)
                        || (!oldNorm.isEmpty() && oldNorm.equals(StorageUriNormalizer.normalizeUriKey(defUri)));
                if (matchedDefault) {
                    lastAddDefaults = new GlossaryDefaults(
                            GlossaryEntry.ScopeType.BOOK, cleanNew, lastAddDefaults.isIgnoreCase());
                    changed = true;
                }
            }
            if (changed) {
                newRevision = revision.incrementAndGet();
                saveToStorageAsyncLocked();
            }
        }
        if (changed) {
            notifyChanged(GlossaryChangeEvent.bulkChanged(newRevision));
        }
    }

    /**
     * 解析当前 SettingContext 下所有已启用且适用的术语列表，
     * 排序优先级：原文长度降序 -> 作用域优先级降序 (单本 > 书架 > 全局) -> 精确大小写优先 -> 列表排序靠前优先。
     */
    @NonNull
    public List<ApplicableTerm> resolveApplicableTerms(@Nullable SettingContext settingCtx) {
        SettingContext ctx = settingCtx != null ? settingCtx : SettingContext.global();
        String effectiveShelfId = null;
        String effectiveBookUri = null;

        if (ctx.isWorkInfo()) {
            // WORK_INFO 场景仅生效全局术语
            effectiveShelfId = null;
            effectiveBookUri = null;
        } else {
            effectiveBookUri = ctx.getBookUri();
            effectiveShelfId = ctx.getShelfId();
            if (effectiveShelfId == null && effectiveBookUri != null) {
                ShelfManager sm = resolveShelfManager();
                if (sm != null) {
                    Shelf shelf = sm.getShelfForBook(effectiveBookUri);
                    if (shelf != null) {
                        effectiveShelfId = shelf.getId();
                    }
                }
            }
        }

        List<ApplicableTerm> result = new ArrayList<>();
        synchronized (lock) {
            for (GlossaryEntry entry : entries) {
                int tier = entry.resolveMatchTier(effectiveShelfId, effectiveBookUri);
                if (tier > GlossaryEntry.TIER_NONE) {
                    result.add(new ApplicableTerm(entry, tier));
                }
            }
        }

        result.sort((a, b) -> {
            int lenCmp = Integer.compare(b.entry.getSource().length(), a.entry.getSource().length());
            if (lenCmp != 0) return lenCmp;
            int tierCmp = Integer.compare(b.tier, a.tier);
            if (tierCmp != 0) return tierCmp;
            int caseCmp = Boolean.compare(a.entry.isIgnoreCase(), b.entry.isIgnoreCase());
            if (caseCmp != 0) return caseCmp;
            // 同长度、同作用域层级、同大小写模式下，保留 entries 自上而下的列表顺序（Java List.sort 稳定排序）
            return 0;
        });
        return result;
    }

    public void clearAllForTesting() {
        long newRevision;
        synchronized (lock) {
            entries.clear();
            lastAddDefaults = GlossaryDefaults.createInitial();
            newRevision = revision.incrementAndGet();
            saveToStorageSyncLocked();
        }
        notifyChanged(GlossaryChangeEvent.bulkChanged(newRevision));
    }

    @Nullable
    private ShelfManager resolveShelfManager() {
        if (customShelfManager != null) {
            return customShelfManager;
        }
        if (appContext != null) {
            try {
                return ShelfManager.getInstance(appContext);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void loadFromStorage() {
        if (storage == null) {
            return;
        }
        String raw = storage.loadGlossaryJson();
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        synchronized (lock) {
            entries.clear();
            try {
                JSONObject root = new JSONObject(raw.trim());
                lastAddDefaults = GlossaryDefaults.fromJson(root.optJSONObject("defaults"));
                JSONArray arr = root.optJSONArray("entries");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        GlossaryEntry entry = GlossaryEntry.fromJson(arr.optJSONObject(i));
                        if (entry != null && entry.isValidRule()) {
                            entries.add(entry);
                        }
                    }
                }
            } catch (Exception e) {
                safeLogE("Failed to load glossary from storage", e);
            }
        }
    }

    private void saveToStorageSyncLocked() {
        if (storage == null) return;
        String json = serializeLocked();
        if (json != null) {
            storage.saveGlossaryJsonSync(json);
        }
    }

    private void saveToStorageAsyncLocked() {
        if (storage == null) return;
        String json = serializeLocked();
        if (json != null) {
            storage.saveGlossaryJsonAsync(json);
        }
    }

    @Nullable
    private String serializeLocked() {
        try {
            JSONObject root = new JSONObject();
            root.put("defaults", lastAddDefaults.toJson());
            JSONArray arr = new JSONArray();
            for (GlossaryEntry entry : entries) {
                arr.put(entry.toJson());
            }
            root.put("entries", arr);
            return root.toString();
        } catch (Exception e) {
            safeLogE("Failed to serialize glossary", e);
            return null;
        }
    }

    private static void safeLogE(@NonNull String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_glossary_storage), UiText.raw(msg), e);
        } catch (Throwable ignored) {
        }
        try {
            if (e != null) {
                Log.e(TAG, msg, e);
            } else {
                Log.e(TAG, msg);
            }
        } catch (Throwable ignored) {
        }
    }
}
