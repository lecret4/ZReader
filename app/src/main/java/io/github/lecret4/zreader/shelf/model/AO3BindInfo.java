package io.github.lecret4.zreader.shelf.model;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * AO3 远端作品绑定信息 (AO3BindInfo)
 * 封装用于定位远端 AO3 作品的标识凭据（当前为 workId，未来可扩展其他定位方式）。
 */
public class AO3BindInfo implements Serializable {

    private String workId;

    public AO3BindInfo() {
    }

    public AO3BindInfo(String workId) {
        this.workId = (workId != null) ? workId.trim() : "";
    }

    public String getWorkId() {
        return workId;
    }

    public void setWorkId(String workId) {
        this.workId = (workId != null) ? workId.trim() : "";
    }

    public boolean isValid() {
        return workId != null && !workId.trim().isEmpty();
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("workId", workId != null ? workId : "");
        } catch (JSONException ignored) {
        }
        return obj;
    }

    public static AO3BindInfo fromJson(JSONObject obj) {
        if (obj == null) return null;
        String wId = obj.optString("workId", "").trim();
        if (wId.isEmpty()) return null;
        return new AO3BindInfo(wId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AO3BindInfo that = (AO3BindInfo) o;
        return Objects.equals(workId, that.workId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workId);
    }

    @Override
    public String toString() {
        return "AO3BindInfo{" +
                "workId='" + workId + '\'' +
                '}';
    }
}
