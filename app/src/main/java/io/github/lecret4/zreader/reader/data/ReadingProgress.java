package io.github.lecret4.zreader.reader.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;

/**
 * 极简阅读进度模型 (ReadingProgress) - 方案 A
 * 1. 唯一书籍标识: uri
 * 2. 章节逻辑坐标: chapterIndex (全书第几章, 0-based)
 * 3. 节点逻辑坐标: nodeIndex (当前章节内第几个 Node, 0-based)
 * 4. 物理微调偏移: offsetY (itemView.getTop() 相对 paddingTop 的偏移, 彻底消除 padding 偏差)
 * 5. 阅读进度百分比: progressPercent (0 ~ 100, 基于字符偏移量 O(1) 计算)
 * 6. 作品总字符长度: totalLength (用于校验作品是否变更)
 * 7. 上次访问时间戳: updateTime
 */
public class ReadingProgress implements Serializable {

    private static final long serialVersionUID = 1L;

    private String uri;
    private int chapterIndex;
    private int nodeIndex;
    private int offsetY;
    private int progressPercent;
    private long totalLength;
    private long charOffset;
    private long updateTime;

    public ReadingProgress() {
        this.updateTime = System.currentTimeMillis();
    }

    public ReadingProgress(String uri, int chapterIndex, int nodeIndex, int offsetY, int progressPercent, long totalLength, long updateTime) {
        this(uri, chapterIndex, nodeIndex, offsetY, progressPercent, totalLength, 0L, updateTime);
    }

    public ReadingProgress(String uri, int chapterIndex, int nodeIndex, int offsetY, int progressPercent, long totalLength, long charOffset, long updateTime) {
        this.uri = uri != null ? uri : "";
        this.chapterIndex = Math.max(0, chapterIndex);
        this.nodeIndex = Math.max(0, nodeIndex);
        this.offsetY = offsetY;
        this.progressPercent = Math.max(0, Math.min(100, progressPercent));
        this.totalLength = Math.max(0L, totalLength);
        this.charOffset = Math.max(0L, charOffset);
        this.updateTime = updateTime > 0 ? updateTime : System.currentTimeMillis();
    }

    public ReadingProgress(String uri, int chapterIndex, int nodeIndex, int offsetY, int progressPercent, long totalLength) {
        this(uri, chapterIndex, nodeIndex, offsetY, progressPercent, totalLength, System.currentTimeMillis());
    }

    public static ReadingProgress fromPercent(String uri, int percent) {
        int p = Math.max(0, Math.min(100, percent));
        return new ReadingProgress(uri, 0, 0, 0, p, 0L, System.currentTimeMillis());
    }

    public String getUri() {
        return uri;
    }

    public void setUri(String uri) {
        this.uri = uri != null ? uri : "";
    }

    public int getChapterIndex() {
        return chapterIndex;
    }

    public void setChapterIndex(int chapterIndex) {
        this.chapterIndex = Math.max(0, chapterIndex);
    }

    public int getNodeIndex() {
        return nodeIndex;
    }

    public void setNodeIndex(int nodeIndex) {
        this.nodeIndex = Math.max(0, nodeIndex);
    }

    public int getOffsetY() {
        return offsetY;
    }

    public void setOffsetY(int offsetY) {
        this.offsetY = offsetY;
    }

    public int getProgressPercent() {
        return progressPercent;
    }

    public void setProgressPercent(int progressPercent) {
        this.progressPercent = Math.max(0, Math.min(100, progressPercent));
    }

    public float getProgressRatio() {
        return progressPercent / 100.0f;
    }

    public long getTotalLength() {
        return totalLength;
    }

    public void setTotalLength(long totalLength) {
        this.totalLength = Math.max(0L, totalLength);
    }

    public long getCharOffset() {
        return charOffset;
    }

    public void setCharOffset(long charOffset) {
        this.charOffset = Math.max(0L, charOffset);
    }

    public long getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(long updateTime) {
        this.updateTime = updateTime;
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("uri", uri);
            json.put("chapterIndex", chapterIndex);
            json.put("nodeIndex", nodeIndex);
            json.put("offsetY", offsetY);
            json.put("progressPercent", progressPercent);
            json.put("totalLength", totalLength);
            json.put("charOffset", charOffset);
            json.put("updateTime", updateTime);
        } catch (JSONException e) {
            android.util.Log.e("ReadingProgress", "Failed to serialize ReadingProgress to JSON", e);
        }
        return json;
    }

    public static ReadingProgress fromJson(JSONObject json) {
        if (json == null) return null;
        String uri = json.optString("uri", "");
        int chapterIndex = json.optInt("chapterIndex", 0);
        int nodeIndex = json.optInt("nodeIndex", 0);
        int offsetY = json.optInt("offsetY", 0);
        int progressPercent = json.optInt("progressPercent", 0);
        long totalLength = json.optLong("totalLength", 0L);
        long charOffset = json.optLong("charOffset", 0L);
        long updateTime = json.optLong("updateTime", System.currentTimeMillis());

        return new ReadingProgress(uri, chapterIndex, nodeIndex, offsetY, progressPercent, totalLength, charOffset, updateTime);
    }
}
