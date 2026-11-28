package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.text.UiText;

import java.io.Serializable;

/**
 * AO3 评论发表/回复操作结果模型 (Ao3CommentResult)
 */
public class Ao3CommentResult implements Serializable {

    public enum Status {
        SUCCESS,              // 发送成功，已直接展示在页面上
        MODERATED,            // 发送成功，需原作者审核通过后展示 (Your comment will appear after approval)
        GUEST_NOT_ALLOWED,    // 该作品不允许游客评论，需登录后发表
        COMMENTS_DISABLED,    // 作品已关闭评论
        VALIDATION_ERROR,     // 输入校验失败 (正文为空或游客未填完整邮箱等)
        RATE_LIMITED,         // 触发频率限制
        ERROR                 // 网络或未知错误
    }

    private final Status status;
    private final UiText message;
    private final String createdCommentId;

    public Ao3CommentResult(@NonNull Status status, @NonNull UiText message) {
        this(status, message, null);
    }

    public Ao3CommentResult(@NonNull Status status, @NonNull UiText message, @Nullable String createdCommentId) {
        this.status = status;
        this.message = message;
        this.createdCommentId = createdCommentId;
    }

    @NonNull
    public Status getStatus() {
        return status;
    }

    @NonNull
    public UiText getMessage() {
        return message;
    }

    @Nullable
    public String getCreatedCommentId() {
        return createdCommentId;
    }

    public boolean isSuccessOrModerated() {
        return status == Status.SUCCESS || status == Status.MODERATED;
    }
}
