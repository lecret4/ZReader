package io.github.lecret4.zreader.ao3.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * 稍后再赞队列条目模型 (LaterKudosItem)
 */
public class LaterKudosItem implements Serializable {

    private final String workId;
    private final String workTitle;
    @Nullable
    private final String author;
    @Nullable
    private final String lastErrorMessage;
    private final long enqueuedAt;
    private final long updatedAt;

    public LaterKudosItem(@NonNull String workId,
                          @NonNull String workTitle,
                          @Nullable String author,
                          @Nullable String lastErrorMessage,
                          long enqueuedAt,
                          long updatedAt) {
        this.workId = workId.trim();
        String trimmedTitle = workTitle.trim();
        this.workTitle = trimmedTitle.isEmpty() ? ("AO3 Work #" + this.workId) : trimmedTitle;
        this.author = (author != null && !author.trim().isEmpty()) ? author.trim() : null;
        this.lastErrorMessage = (lastErrorMessage != null && !lastErrorMessage.trim().isEmpty())
                ? lastErrorMessage.trim() : null;
        this.enqueuedAt = enqueuedAt;
        this.updatedAt = updatedAt;
    }

    @NonNull
    public String getWorkId() {
        return workId;
    }

    @NonNull
    public String getWorkTitle() {
        return workTitle;
    }

    @Nullable
    public String getAuthor() {
        return author;
    }

    @Nullable
    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    public long getEnqueuedAt() {
        return enqueuedAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    @NonNull
    public LaterKudosItem withUpdatedError(@Nullable String errorMessage, long updatedAt) {
        return new LaterKudosItem(workId, workTitle, author, errorMessage, enqueuedAt, updatedAt);
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("workId", workId);
        obj.put("workTitle", workTitle);
        if (author != null) obj.put("author", author);
        if (lastErrorMessage != null) obj.put("lastErrorMessage", lastErrorMessage);
        obj.put("enqueuedAt", enqueuedAt);
        obj.put("updatedAt", updatedAt);
        return obj;
    }

    @Nullable
    public static LaterKudosItem fromJson(@Nullable JSONObject obj) {
        if (obj == null) return null;
        String id = obj.optString("workId", "").trim();
        if (id.isEmpty()) return null;
        String title = obj.optString("workTitle", "").trim();
        String author = obj.has("author") ? obj.optString("author", null) : null;
        String error = obj.has("lastErrorMessage") ? obj.optString("lastErrorMessage", null) : null;
        long enqueued = obj.optLong("enqueuedAt", System.currentTimeMillis());
        long updated = obj.optLong("updatedAt", enqueued);
        return new LaterKudosItem(id, title.isEmpty() ? ("AO3 Work #" + id) : title, author, error, enqueued, updated);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        LaterKudosItem that = (LaterKudosItem) o;
        return Objects.equals(workId, that.workId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workId);
    }
}
