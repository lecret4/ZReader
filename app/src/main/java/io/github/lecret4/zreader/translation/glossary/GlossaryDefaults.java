package io.github.lecret4.zreader.translation.glossary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 新增术语时的上次偏好记忆 (GlossaryDefaults)
 * 自动记录上次新增术语时使用的 作用范围（全局 / 书架 / 单本）与 忽略大小写 开关，
 * 以便再次新增时开箱即用，减少重复点击。
 */
public final class GlossaryDefaults {

    @NonNull
    private final GlossaryEntry.ScopeType scopeType;
    @Nullable
    private final String scopeId;
    private final boolean ignoreCase;

    public GlossaryDefaults(@NonNull GlossaryEntry.ScopeType scopeType,
                            @Nullable String scopeId,
                            boolean ignoreCase) {
        if (scopeType == GlossaryEntry.ScopeType.GLOBAL) {
            this.scopeType = GlossaryEntry.ScopeType.GLOBAL;
            this.scopeId = null;
        } else {
            String clean = scopeId != null ? scopeId.trim() : "";
            if (clean.isEmpty()) {
                this.scopeType = GlossaryEntry.ScopeType.GLOBAL;
                this.scopeId = null;
            } else {
                this.scopeType = scopeType;
                this.scopeId = clean;
            }
        }
        this.ignoreCase = ignoreCase;
    }

    @NonNull
    public static GlossaryDefaults createInitial() {
        return new GlossaryDefaults(GlossaryEntry.ScopeType.GLOBAL, null, false);
    }

    @NonNull
    public GlossaryEntry.ScopeType getScopeType() {
        return scopeType;
    }

    @Nullable
    public String getScopeId() {
        return scopeId;
    }

    public boolean isGlobal() {
        return scopeType == GlossaryEntry.ScopeType.GLOBAL;
    }

    public boolean isIgnoreCase() {
        return ignoreCase;
    }

    @NonNull
    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("scopeType", scopeType.name());
            if (scopeId != null) {
                obj.put("scopeId", scopeId);
            }
            obj.put("ignoreCase", ignoreCase);
        } catch (JSONException ignored) {
        }
        return obj;
    }

    @NonNull
    public static GlossaryDefaults fromJson(@Nullable JSONObject obj) {
        if (obj == null) {
            return createInitial();
        }
        GlossaryEntry.ScopeType type = GlossaryEntry.parseScopeType(obj.optString("scopeType", "GLOBAL"));
        String rawId = obj.optString("scopeId", "");
        String scopeId = rawId.trim().isEmpty() ? null : rawId.trim();
        boolean ignoreCase = obj.optBoolean("ignoreCase", false);
        return new GlossaryDefaults(type, scopeId, ignoreCase);
    }
}
