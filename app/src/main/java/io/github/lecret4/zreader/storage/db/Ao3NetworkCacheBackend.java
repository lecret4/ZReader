package io.github.lecret4.zreader.storage.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * AO3 统一网络响应缓存后端契约，隔离 Android SQLite 持久化实现与纯 JVM 测试实现。
 */
public interface Ao3NetworkCacheBackend {

    @Nullable
    String getCachedResponse(@NonNull String cacheKey, int shortTtlMinutes, int longTtlMinutes);

    void putCachedResponse(@NonNull String cacheKey,
                           @NonNull String sessionScope,
                           @NonNull String endpointGroup,
                           @Nullable String workId,
                           @NonNull String requestUrl,
                           @NonNull Ao3CacheTier tier,
                           @NonNull String responseBody,
                           int maxCacheSizeMb);

    void invalidateWorkEndpoint(@NonNull String workId, @NonNull String endpointGroup);

    void clearSessionScope(@NonNull String sessionScope);

    void checkAndTrimCache(int maxCacheSizeMb);

    int clearAllSync();

    long getCacheCount();

    long getDatabaseSizeBytes();
}
