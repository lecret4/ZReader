package io.github.lecret4.zreader.storage.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 纯 JVM 内存版网络响应缓存后端，供单元测试及无 Android Context 的环境使用。
 * 与 {@link Ao3NetworkCacheDbHelper} 保持一致的 TTL 失效判定、端点失效及按最近访问时间 LRU 淘汰语义。
 */
public class InMemoryAo3NetworkCacheBackend implements Ao3NetworkCacheBackend {

    public interface Clock {
        long nowMs();
    }

    private static final class Entry {
        final String cacheKey;
        final String sessionScope;
        final String endpointGroup;
        final String workId;
        final String requestUrl;
        final Ao3CacheTier tier;
        final String responseBody;
        final long byteSize;
        final long createdTime;
        long lastAccessTime;

        Entry(String cacheKey,
              String sessionScope,
              String endpointGroup,
              String workId,
              String requestUrl,
              Ao3CacheTier tier,
              String responseBody,
              long byteSize,
              long createdTime,
              long lastAccessTime) {
            this.cacheKey = cacheKey;
            this.sessionScope = sessionScope;
            this.endpointGroup = endpointGroup;
            this.workId = workId;
            this.requestUrl = requestUrl;
            this.tier = tier;
            this.responseBody = responseBody;
            this.byteSize = byteSize;
            this.createdTime = createdTime;
            this.lastAccessTime = lastAccessTime;
        }
    }

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;
    private long totalBytes = 0L;

    public InMemoryAo3NetworkCacheBackend() {
        this(System::currentTimeMillis);
    }

    public InMemoryAo3NetworkCacheBackend(@NonNull Clock clock) {
        this.clock = clock;
    }

    @Nullable
    @Override
    public synchronized String getCachedResponse(@NonNull String cacheKey, int shortTtlMinutes, int longTtlMinutes) {
        Entry entry = entries.get(cacheKey);
        if (entry == null) {
            return null;
        }
        long now = clock.nowMs();
        if (entry.tier.isExpired(entry.createdTime, now, shortTtlMinutes, longTtlMinutes)) {
            removeEntryLocked(cacheKey);
            return null;
        }
        entry.lastAccessTime = now;
        return entry.responseBody;
    }

    @Override
    public synchronized void putCachedResponse(@NonNull String cacheKey,
                                               @NonNull String sessionScope,
                                               @NonNull String endpointGroup,
                                               @Nullable String workId,
                                               @NonNull String requestUrl,
                                               @NonNull Ao3CacheTier tier,
                                               @NonNull String responseBody,
                                               int maxCacheSizeMb) {
        long now = clock.nowMs();
        long byteSize = responseBody.getBytes(StandardCharsets.UTF_8).length;
        Entry old = entries.remove(cacheKey);
        if (old != null) {
            totalBytes = Math.max(0L, totalBytes - old.byteSize);
        }
        Entry inserted = new Entry(
                cacheKey,
                sessionScope,
                endpointGroup,
                workId,
                requestUrl,
                tier,
                responseBody,
                byteSize,
                now,
                now
        );
        entries.put(cacheKey, inserted);
        totalBytes += byteSize;
        trimToLimitLocked(Ao3NetworkCacheDbHelper.resolveLimitBytes(maxCacheSizeMb));
    }

    @Override
    public synchronized void invalidateWorkEndpoint(@NonNull String workId, @NonNull String endpointGroup) {
        Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            if (workId.equals(e.workId) && endpointGroup.equals(e.endpointGroup)) {
                totalBytes = Math.max(0L, totalBytes - e.byteSize);
                it.remove();
            }
        }
    }

    @Override
    public synchronized void clearSessionScope(@NonNull String sessionScope) {
        Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            if (sessionScope.equals(e.sessionScope)) {
                totalBytes = Math.max(0L, totalBytes - e.byteSize);
                it.remove();
            }
        }
    }

    @Override
    public synchronized void checkAndTrimCache(int maxCacheSizeMb) {
        trimToLimitLocked(Ao3NetworkCacheDbHelper.resolveLimitBytes(maxCacheSizeMb));
    }

    @Override
    public synchronized int clearAllSync() {
        int count = entries.size();
        entries.clear();
        totalBytes = 0L;
        return count;
    }

    @Override
    public synchronized long getCacheCount() {
        return entries.size();
    }

    @Override
    public synchronized long getDatabaseSizeBytes() {
        return totalBytes;
    }

    private void removeEntryLocked(@NonNull String cacheKey) {
        Entry removed = entries.remove(cacheKey);
        if (removed != null) {
            totalBytes = Math.max(0L, totalBytes - removed.byteSize);
        }
    }

    private void trimToLimitLocked(long maxBytes) {
        if (totalBytes <= maxBytes || entries.isEmpty()) {
            return;
        }
        long targetBytes = (long) (maxBytes * 0.85);
        List<Entry> ordered = new ArrayList<>(entries.values());
        ordered.sort(Comparator.comparingLong(e -> e.lastAccessTime));
        for (Entry e : ordered) {
            if (totalBytes <= targetBytes) {
                break;
            }
            removeEntryLocked(e.cacheKey);
        }
    }
}
