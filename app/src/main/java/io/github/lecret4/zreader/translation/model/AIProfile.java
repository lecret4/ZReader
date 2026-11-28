package io.github.lecret4.zreader.translation.model;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Objects;
import java.util.UUID;

/**
 * AI 接口配置实体 (AIProfile - v2.4)
 * 包含：配置唯一标识、配置名称、API 请求地址、API Key、模型名称
 */
public class AIProfile {


    private String id;
    private String name;
    private String endpoint;
    private String apiKey;
    private String model;

    public AIProfile() {
        this.id = UUID.randomUUID().toString();
        this.name = "";
        this.endpoint = "";
        this.apiKey = "";
        this.model = "";
    }

    public AIProfile(String id, String name, String endpoint, String apiKey, String model) {
        this.id = (id != null && !id.trim().isEmpty()) ? id : UUID.randomUUID().toString();
        this.name = (name != null) ? name.trim() : "";
        this.endpoint = (endpoint != null) ? endpoint.trim() : "";
        this.apiKey = (apiKey != null) ? apiKey.trim() : "";
        this.model = (model != null) ? model.trim() : "";
    }

    public AIProfile(AIProfile other) {
        if (other != null) {
            this.id = other.id;
            this.name = other.name;
            this.endpoint = other.endpoint;
            this.apiKey = other.apiKey;
            this.model = other.model;
        }
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name != null ? name : "";
    }

    public void setName(String name) {
        this.name = (name != null) ? name.trim() : "";
    }

    public String getEndpoint() {
        return endpoint != null ? endpoint : "";
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = (endpoint != null) ? endpoint.trim() : "";
    }

    public String getApiKey() {
        return apiKey != null ? apiKey : "";
    }

    public void setApiKey(String apiKey) {
        this.apiKey = (apiKey != null) ? apiKey.trim() : "";
    }

    public String getModel() {
        return model != null ? model : "";
    }

    public void setModel(String model) {
        this.model = (model != null) ? model.trim() : "";
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id);
            json.put("name", name);
            json.put("endpoint", endpoint);
            json.put("apiKey", apiKey);
            json.put("model", model);
        } catch (JSONException ignored) {
        }
        return json;
    }

    public static AIProfile fromJson(JSONObject json) {
        if (json == null) return null;
        String id = json.optString("id", UUID.randomUUID().toString());
        String name = json.optString("name", "");
        String endpoint = json.optString("endpoint", "");
        String apiKey = json.optString("apiKey", "");
        String model = json.optString("model", "");
        return new AIProfile(id, name, endpoint, apiKey, model);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AIProfile aiProfile = (AIProfile) o;
        return Objects.equals(id, aiProfile.id) &&
                Objects.equals(name, aiProfile.name) &&
                Objects.equals(endpoint, aiProfile.endpoint) &&
                Objects.equals(apiKey, aiProfile.apiKey) &&
                Objects.equals(model, aiProfile.model);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, endpoint, apiKey, model);
    }

    @Override
    public String toString() {
        return "AIProfile{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", endpoint='" + endpoint + '\'' +
                ", model='" + model + '\'' +
                '}';
    }
}
