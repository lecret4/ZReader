package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;

/**
 * AO3 评论草稿模型 (Ao3CommentDraft)
 * 支持新主楼评论与针对已有评论的层级回复
 */
public class Ao3CommentDraft implements Serializable {

    private final String workId;
    private final String chapterId;
    private final String parentCommentId;
    private final String content;
    private final String guestName;
    private final String guestEmail;
    private final String csrfToken;

    public Ao3CommentDraft(
            @NonNull String workId,
            @Nullable String chapterId,
            @Nullable String parentCommentId,
            @NonNull String content,
            @Nullable String guestName,
            @Nullable String guestEmail,
            @Nullable String csrfToken
    ) {
        this.workId = workId;
        this.chapterId = chapterId;
        this.parentCommentId = parentCommentId;
        this.content = content != null ? content.trim() : "";
        this.guestName = guestName != null ? guestName.trim() : "";
        this.guestEmail = guestEmail != null ? guestEmail.trim() : "";
        this.csrfToken = csrfToken != null ? csrfToken.trim() : "";
    }

    @NonNull
    public String getWorkId() {
        return workId;
    }

    @Nullable
    public String getChapterId() {
        return chapterId;
    }

    @Nullable
    public String getParentCommentId() {
        return parentCommentId;
    }

    public boolean isReply() {
        return parentCommentId != null && !parentCommentId.isEmpty();
    }

    @NonNull
    public String getContent() {
        return content;
    }

    @NonNull
    public String getGuestName() {
        return guestName;
    }

    @NonNull
    public String getGuestEmail() {
        return guestEmail;
    }

    @NonNull
    public String getCsrfToken() {
        return csrfToken;
    }

    public static class Builder {
        private final String workId;
        private String chapterId;
        private String parentCommentId;
        private String content = "";
        private String guestName = "";
        private String guestEmail = "";
        private String csrfToken = "";

        public Builder(@NonNull String workId) {
            this.workId = workId;
        }

        public Builder setChapterId(@Nullable String chapterId) {
            this.chapterId = chapterId;
            return this;
        }

        public Builder setParentCommentId(@Nullable String parentCommentId) {
            this.parentCommentId = parentCommentId;
            return this;
        }

        public Builder setContent(@NonNull String content) {
            this.content = content;
            return this;
        }

        public Builder setGuestInfo(@Nullable String guestName, @Nullable String guestEmail) {
            this.guestName = guestName != null ? guestName : "";
            this.guestEmail = guestEmail != null ? guestEmail : "";
            return this;
        }

        public Builder setCsrfToken(@Nullable String csrfToken) {
            this.csrfToken = csrfToken != null ? csrfToken : "";
            return this;
        }

        public Ao3CommentDraft build() {
            return new Ao3CommentDraft(workId, chapterId, parentCommentId, content, guestName, guestEmail, csrfToken);
        }
    }
}
