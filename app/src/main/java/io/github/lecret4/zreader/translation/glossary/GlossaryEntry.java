package io.github.lecret4.zreader.translation.glossary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.StorageUriNormalizer;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * 术语对照库单条术语实体 (GlossaryEntry)
 * <p>
 * 组成：
 * 1. 原文 (source) 与 译文 (target)
 * 2. 单一作用范围 (scopeType + scopeId)：全局 (GLOBAL)、单个书架 (SHELF)、单本书籍 (BOOK) 三选一互斥
 * 3. 忽略大小写标记 (ignoreCase)
 * 4. 独立启用开关 (enabled)
 */
public final class GlossaryEntry implements Serializable {

    private static final long serialVersionUID = 2L;

    public enum ScopeType {
        GLOBAL,
        SHELF,
        BOOK
    }

    public static final int TIER_NONE = 0;
    public static final int TIER_GLOBAL = 1;
    public static final int TIER_SHELF = 2;
    public static final int TIER_SINGLE_BOOK = 3;

    @NonNull
    private final String id;
    @NonNull
    private final String source;
    @NonNull
    private final String target;
    @NonNull
    private final ScopeType scopeType;
    @Nullable
    private final String scopeId;
    private final boolean ignoreCase;
    private final boolean enabled;
    private final long createdTime;
    private final long updatedTime;

    public GlossaryEntry(@NonNull String id,
                         @NonNull String source,
                         @NonNull String target,
                         @NonNull ScopeType scopeType,
                         @Nullable String scopeId,
                         boolean ignoreCase,
                         boolean enabled,
                         long createdTime,
                         long updatedTime) {
        this.id = Objects.requireNonNull(id, "id must not be null").trim();
        this.source = Objects.requireNonNull(source, "source must not be null").trim();
        this.target = Objects.requireNonNull(target, "target must not be null").trim();
        this.scopeType = Objects.requireNonNull(scopeType, "scopeType must not be null");
        if (this.scopeType == ScopeType.GLOBAL) {
            this.scopeId = null;
        } else {
            String clean = scopeId != null ? scopeId.trim() : "";
            this.scopeId = clean.isEmpty() ? null : clean;
        }
        this.ignoreCase = ignoreCase;
        this.enabled = enabled;
        this.createdTime = createdTime > 0 ? createdTime : System.currentTimeMillis();
        this.updatedTime = updatedTime > 0 ? updatedTime : this.createdTime;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @NonNull
    public String getSource() {
        return source;
    }

    @NonNull
    public String getTarget() {
        return target;
    }

    @NonNull
    public ScopeType getScopeType() {
        return scopeType;
    }

    @Nullable
    public String getScopeId() {
        return scopeId;
    }

    public boolean isGlobal() {
        return scopeType == ScopeType.GLOBAL;
    }

    public boolean isShelfScope() {
        return scopeType == ScopeType.SHELF && scopeId != null;
    }

    public boolean isBookScope() {
        return scopeType == ScopeType.BOOK && scopeId != null;
    }

    @Nullable
    public String getShelfId() {
        return scopeType == ScopeType.SHELF ? scopeId : null;
    }

    @Nullable
    public String getBookUri() {
        return scopeType == ScopeType.BOOK ? scopeId : null;
    }

    public boolean isIgnoreCase() {
        return ignoreCase;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public long getCreatedTime() {
        return createdTime;
    }

    public long getUpdatedTime() {
        return updatedTime;
    }

    public boolean isValidRule() {
        if (source.isEmpty() || target.isEmpty()) {
            return false;
        }
        if (scopeType == ScopeType.GLOBAL) {
            return true;
        }
        return scopeId != null && !scopeId.isEmpty();
    }

    public boolean matchesShelf(@Nullable String shelfId) {
        if (scopeType != ScopeType.SHELF || scopeId == null || shelfId == null) {
            return false;
        }
        String clean = shelfId.trim();
        return !clean.isEmpty() && scopeId.equals(clean);
    }

    public boolean matchesBook(@Nullable String bookUri) {
        if (scopeType != ScopeType.BOOK || scopeId == null || bookUri == null) {
            return false;
        }
        String cleanRaw = bookUri.trim();
        if (cleanRaw.isEmpty()) {
            return false;
        }
        if (cleanRaw.equals(scopeId)) {
            return true;
        }
        String targetNorm = StorageUriNormalizer.normalizeUriKey(cleanRaw);
        return !targetNorm.isEmpty() && targetNorm.equals(StorageUriNormalizer.normalizeUriKey(scopeId));
    }

    /**
     * 解析本术语在当前 (shelfId, bookUri) 上下文中的生效优先级层级。
     * 单本 (3) > 书架 (2) > 全局 (1) > 不匹配 (0)。
     */
    public int resolveMatchTier(@Nullable String shelfId, @Nullable String bookUri) {
        if (!enabled || !isValidRule()) {
            return TIER_NONE;
        }
        switch (scopeType) {
            case GLOBAL:
                return TIER_GLOBAL;
            case BOOK:
                return matchesBook(bookUri) ? TIER_SINGLE_BOOK : TIER_NONE;
            case SHELF:
                return matchesShelf(shelfId) ? TIER_SHELF : TIER_NONE;
            default:
                return TIER_NONE;
        }
    }

    @NonNull
    public GlossaryEntry withEnabled(boolean newEnabled) {
        return new GlossaryEntry(
                id, source, target, scopeType, scopeId,
                ignoreCase, newEnabled, createdTime, System.currentTimeMillis()
        );
    }

    @NonNull
    public GlossaryEntry withUpdatedContent(@NonNull String newSource,
                                            @NonNull String newTarget,
                                            @NonNull ScopeType newScopeType,
                                            @Nullable String newScopeId,
                                            boolean newIgnoreCase,
                                            boolean newEnabled) {
        return new GlossaryEntry(
                id, newSource, newTarget, newScopeType, newScopeId,
                newIgnoreCase, newEnabled, createdTime, System.currentTimeMillis()
        );
    }

    @NonNull
    public GlossaryEntry withMigratedBookUri(@NonNull String oldUri, @NonNull String newUri) {
        if (scopeType != ScopeType.BOOK || scopeId == null) {
            return this;
        }
        if (matchesBook(oldUri)) {
            return new GlossaryEntry(
                    id, source, target, ScopeType.BOOK, newUri.trim(),
                    ignoreCase, enabled, createdTime, updatedTime
            );
        }
        return this;
    }

    @NonNull
    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("source", source);
            obj.put("target", target);
            obj.put("scopeType", scopeType.name());
            if (scopeId != null) {
                obj.put("scopeId", scopeId);
            }
            obj.put("ignoreCase", ignoreCase);
            obj.put("enabled", enabled);
            obj.put("createdTime", createdTime);
            obj.put("updatedTime", updatedTime);
        } catch (JSONException ignored) {
        }
        return obj;
    }

    @Nullable
    public static GlossaryEntry fromJson(@Nullable JSONObject obj) {
        if (obj == null) {
            return null;
        }
        String id = obj.optString("id", "").trim();
        String source = obj.optString("source", "").trim();
        String target = obj.optString("target", "").trim();
        if (id.isEmpty() || source.isEmpty() || target.isEmpty()) {
            return null;
        }
        ScopeType scopeType = parseScopeType(obj.optString("scopeType", ScopeType.GLOBAL.name()));
        String rawScopeId = obj.optString("scopeId", "");
        String scopeId = rawScopeId.trim().isEmpty() ? null : rawScopeId.trim();
        boolean ignoreCase = obj.optBoolean("ignoreCase", false);
        boolean enabled = obj.optBoolean("enabled", true);
        long created = obj.optLong("createdTime", System.currentTimeMillis());
        long updated = obj.optLong("updatedTime", created);
        GlossaryEntry entry = new GlossaryEntry(
                id, source, target, scopeType, scopeId, ignoreCase, enabled, created, updated
        );
        return entry.isValidRule() ? entry : null;
    }

    @NonNull
    static ScopeType parseScopeType(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return ScopeType.GLOBAL;
        }
        try {
            return ScopeType.valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return ScopeType.GLOBAL;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GlossaryEntry)) return false;
        GlossaryEntry that = (GlossaryEntry) o;
        return scopeType == that.scopeType
                && ignoreCase == that.ignoreCase
                && enabled == that.enabled
                && createdTime == that.createdTime
                && updatedTime == that.updatedTime
                && id.equals(that.id)
                && source.equals(that.source)
                && target.equals(that.target)
                && Objects.equals(scopeId, that.scopeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, source, target, scopeType, scopeId, ignoreCase, enabled, createdTime, updatedTime);
    }
}
