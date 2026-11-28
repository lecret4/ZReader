package io.github.lecret4.zreader.ao3.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 作品级别 24 小时持久化时间戳去重存储核心 (Ao3TimedWorkRecordStore)
 * <p>
 * 供 {@link Ao3WorkHitManager} 与 {@link Ao3WorkKudosManager} 复用，
 * 统一提供标准化 workId、24 小时窗口过期判定、系统时钟回拨保护、
 * 启动加载清理与增量持久化更新（严禁对底层 SharedPreferences 调用 clear()）。
 */
final class Ao3TimedWorkRecordStore {

    static final long DEFAULT_TTL_MS = 24L * 60L * 60L * 1000L;

    interface StorageAdapter {
        @NonNull
        Map<String, Long> loadTimestamps();

        void applyUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove);
    }

    interface TimeProvider {
        long nowMs();
    }

    interface PersistErrorHandler {
        void onPersistError(@NonNull String workId, @NonNull Throwable error);
    }

    private final Object lock;
    private final TimeProvider timeProvider;
    private final long ttlMs;
    @Nullable
    private final PersistErrorHandler errorHandler;

    @Nullable
    private StorageAdapter storageAdapter;
    private final Map<String, Long> timestamps = new HashMap<>();

    Ao3TimedWorkRecordStore(@NonNull Object lock,
                            @Nullable StorageAdapter storageAdapter,
                            @NonNull TimeProvider timeProvider,
                            long ttlMs,
                            @Nullable PersistErrorHandler errorHandler) {
        this.lock = lock;
        this.storageAdapter = storageAdapter;
        this.timeProvider = timeProvider;
        this.ttlMs = ttlMs;
        this.errorHandler = errorHandler;
        syncFromStorageIfPresent();
    }

    void attachStorageIfAbsent(@NonNull StorageAdapter adapter) {
        synchronized (lock) {
            if (this.storageAdapter != null) {
                return;
            }
            this.storageAdapter = adapter;
            syncFromStorageLocked();
        }
    }

    boolean hasActiveRecord(@Nullable String workId) {
        return getRemainingTtlMs(workId) > 0L;
    }

    long getRemainingTtlMs(@Nullable String workId) {
        String cleanId = normalizeWorkId(workId);
        if (cleanId == null) {
            return 0L;
        }
        long now = timeProvider.nowMs();
        synchronized (lock) {
            Long recordedAt = timestamps.get(cleanId);
            if (recordedAt == null || recordedAt <= 0L) {
                return 0L;
            }
            if (isExpiredOrClockRollback(recordedAt, now)) {
                removeLocked(cleanId);
                return 0L;
            }
            return ttlMs - (now - recordedAt);
        }
    }

    void record(@Nullable String workId) {
        String cleanId = normalizeWorkId(workId);
        if (cleanId == null) {
            return;
        }
        synchronized (lock) {
            long now = timeProvider.nowMs();
            timestamps.put(cleanId, now);
            List<String> expiredKeys = collectExpiredKeysLocked(now);
            List<String> keysToRemove = new ArrayList<>();
            for (String key : expiredKeys) {
                if (!cleanId.equals(key)) {
                    timestamps.remove(key);
                    keysToRemove.add(key);
                }
            }
            if (storageAdapter != null) {
                try {
                    storageAdapter.applyUpdates(Collections.singletonMap(cleanId, now), keysToRemove);
                } catch (Throwable t) {
                    if (errorHandler != null) {
                        errorHandler.onPersistError(cleanId, t);
                    }
                }
            }
        }
    }

    void remove(@Nullable String workId) {
        String cleanId = normalizeWorkId(workId);
        if (cleanId == null) {
            return;
        }
        synchronized (lock) {
            removeLocked(cleanId);
        }
    }

    void clear() {
        synchronized (lock) {
            Set<String> keysToRemove = new LinkedHashSet<>(timestamps.keySet());
            timestamps.clear();
            if (storageAdapter != null) {
                try {
                    Map<String, Long> persisted = storageAdapter.loadTimestamps();
                    if (!persisted.isEmpty()) {
                        keysToRemove.addAll(persisted.keySet());
                    }
                    if (!keysToRemove.isEmpty()) {
                        storageAdapter.applyUpdates(Collections.emptyMap(), keysToRemove);
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    @Nullable
    static String normalizeWorkId(@Nullable String workId) {
        if (workId == null) {
            return null;
        }
        String trimmed = workId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void syncFromStorageIfPresent() {
        synchronized (lock) {
            syncFromStorageLocked();
        }
    }

    private void syncFromStorageLocked() {
        if (storageAdapter == null) {
            return;
        }
        long now = timeProvider.nowMs();
        try {
            // 先淘汰未挂载存储前已在内存中的过期记录
            for (String expiredMemKey : collectExpiredKeysLocked(now)) {
                timestamps.remove(expiredMemKey);
            }

            Map<String, Long> persisted = storageAdapter.loadTimestamps();
            Map<String, Long> toPut = new HashMap<>();
            List<String> keysToRemove = new ArrayList<>();

            for (Map.Entry<String, Long> entry : persisted.entrySet()) {
                String cleanKey = normalizeWorkId(entry.getKey());
                Long ts = entry.getValue();
                if (cleanKey == null || ts == null || ts <= 0L || isExpiredOrClockRollback(ts, now)) {
                    keysToRemove.add(entry.getKey());
                    continue;
                }
                Long memTs = timestamps.get(cleanKey);
                long effectiveTs = (memTs != null && memTs > ts) ? memTs : ts;
                timestamps.put(cleanKey, effectiveTs);
                if (!cleanKey.equals(entry.getKey())) {
                    keysToRemove.add(entry.getKey());
                    toPut.put(cleanKey, effectiveTs);
                } else if (effectiveTs > ts) {
                    toPut.put(cleanKey, effectiveTs);
                }
            }

            for (Map.Entry<String, Long> memEntry : timestamps.entrySet()) {
                String key = memEntry.getKey();
                Long memTs = memEntry.getValue();
                Long diskTs = persisted.get(key);
                if (memTs != null && memTs > 0L && (diskTs == null || memTs > diskTs)) {
                    toPut.put(key, memTs);
                }
            }

            if (!toPut.isEmpty() || !keysToRemove.isEmpty()) {
                storageAdapter.applyUpdates(toPut, keysToRemove);
            }
        } catch (Throwable ignored) {}
    }

    private void removeLocked(@NonNull String cleanId) {
        timestamps.remove(cleanId);
        if (storageAdapter != null) {
            try {
                storageAdapter.applyUpdates(Collections.emptyMap(), Collections.singletonList(cleanId));
            } catch (Throwable ignored) {}
        }
    }

    @NonNull
    private List<String> collectExpiredKeysLocked(long now) {
        List<String> expired = new ArrayList<>();
        for (Map.Entry<String, Long> entry : timestamps.entrySet()) {
            Long ts = entry.getValue();
            if (ts == null || ts <= 0L || isExpiredOrClockRollback(ts, now)) {
                expired.add(entry.getKey());
            }
        }
        return expired;
    }

    private boolean isExpiredOrClockRollback(long recordedAtMs, long nowMs) {
        return nowMs < recordedAtMs || (nowMs - recordedAtMs) >= ttlMs;
    }
}
