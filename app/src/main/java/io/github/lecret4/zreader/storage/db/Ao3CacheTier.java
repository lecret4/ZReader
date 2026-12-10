package io.github.lecret4.zreader.storage.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * AO3 统一网络响应缓存时效分级：
 * - SHORT：短时效（默认 10 分钟，可在系统设置中修改），用于搜索列表、评论、作品更新检查等变化较快的响应。
 * - LONG：长时效（默认 60 分钟，可在系统设置中修改），用于系列页、作者主页/作品/系列列表、章节目录、标签联想等较稳定的响应。
 */
public enum Ao3CacheTier {
    SHORT("SHORT"),
    LONG("LONG");

    public static final int DEFAULT_SHORT_TTL_MINUTES = 10;
    public static final int DEFAULT_LONG_TTL_MINUTES = 60;
    public static final int DEFAULT_CACHE_SIZE_MB = 100;
    public static final int MIN_CACHE_SIZE_MB = 20;

    private final String storageValue;

    Ao3CacheTier(@NonNull String storageValue) {
        this.storageValue = storageValue;
    }

    @NonNull
    public String getStorageValue() {
        return storageValue;
    }

    @NonNull
    public static Ao3CacheTier fromStorageValue(@Nullable String value) {
        if (value != null) {
            for (Ao3CacheTier tier : values()) {
                if (tier.storageValue.equalsIgnoreCase(value.trim())) {
                    return tier;
                }
            }
        }
        return SHORT;
    }

    /**
     * 判断该分级下创建于 {@code createdTimeMs} 的缓存条目在 {@code nowMs} 时是否已失效。
     * <p>
     * SHORT / LONG 若配置分钟数 <= 0 则视为立即失效。
     */
    public boolean isExpired(long createdTimeMs, long nowMs, int shortTtlMinutes, int longTtlMinutes) {
        int ttlMinutes = (this == SHORT) ? shortTtlMinutes : longTtlMinutes;
        if (ttlMinutes <= 0) {
            return true;
        }
        long ttlMs = ttlMinutes * 60_000L;
        long ageMs = nowMs - createdTimeMs;
        if (ageMs < 0L) {
            return false;
        }
        return ageMs >= ttlMs;
    }
}
