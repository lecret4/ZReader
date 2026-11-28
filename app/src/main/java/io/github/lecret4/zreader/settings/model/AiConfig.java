package io.github.lecret4.zreader.settings.model;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * AI 接口配置聚合模型
 * 包含 Profile 标识、API 端点、API Key 与模型名称，作为整体统一管理与持久化。
 */
public class AiConfig implements Serializable {

    private String profileId = "";
    private String endpoint = "";
    private String apiKey = "";
    private String model = "";

    public AiConfig() {
    }

    public AiConfig(String profileId, String endpoint, String apiKey, String model) {
        this.profileId = profileId != null ? profileId : "";
        this.endpoint = endpoint != null ? endpoint : "";
        this.apiKey = apiKey != null ? apiKey : "";
        this.model = model != null ? model : "";
    }

    public AiConfig(AiConfig other) {
        if (other != null) {
            this.profileId = other.profileId;
            this.endpoint = other.endpoint;
            this.apiKey = other.apiKey;
            this.model = other.model;
        }
    }

    public String getProfileId() {
        return profileId != null ? profileId : "";
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId != null ? profileId : "";
    }

    public String getEndpoint() {
        return endpoint != null ? endpoint : "";
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint != null ? endpoint : "";
    }

    public String getApiKey() {
        return apiKey != null ? apiKey : "";
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey != null ? apiKey : "";
    }

    public String getModel() {
        return model != null ? model : "";
    }

    public void setModel(String model) {
        this.model = model != null ? model : "";
    }

    public boolean isConfigured() {
        return !getEndpoint().trim().isEmpty() && !getApiKey().trim().isEmpty();
    }

    public String toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("profileId", getProfileId());
            obj.put("endpoint", getEndpoint());
            obj.put("apiKey", getApiKey());
            obj.put("model", getModel());
        } catch (JSONException ignored) {
        }
        return obj.toString();
    }

    public static AiConfig fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new AiConfig();
        }
        try {
            JSONObject obj = new JSONObject(json);
            return new AiConfig(
                    obj.optString("profileId", ""),
                    obj.optString("endpoint", ""),
                    obj.optString("apiKey", ""),
                    obj.optString("model", "")
            );
        } catch (JSONException e) {
            return new AiConfig();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AiConfig aiConfig = (AiConfig) o;
        return Objects.equals(getProfileId(), aiConfig.getProfileId()) &&
                Objects.equals(getEndpoint(), aiConfig.getEndpoint()) &&
                Objects.equals(getApiKey(), aiConfig.getApiKey()) &&
                Objects.equals(getModel(), aiConfig.getModel());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getProfileId(), getEndpoint(), getApiKey(), getModel());
    }

    @Override
    public String toString() {
        return "AiConfig{" +
                "profileId='" + profileId + '\'' +
                ", endpoint='" + endpoint + '\'' +
                ", apiKey='" + (apiKey.isEmpty() ? "" : "******") + '\'' +
                ", model='" + model + '\'' +
                '}';
    }
}
