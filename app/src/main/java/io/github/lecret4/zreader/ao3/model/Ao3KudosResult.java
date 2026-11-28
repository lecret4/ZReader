package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;

import io.github.lecret4.zreader.common.text.UiText;

import java.io.Serializable;

/**
 * AO3 点赞操作结果模型 (Ao3KudosResult)
 */
public class Ao3KudosResult implements Serializable {

    public enum Status {
        SUCCESS,                   // 点赞成功
        ALREADY_GIVEN,             // 已经点赞过 (You have already left kudos here. :))
        OWN_WORK,                  // 无法给自己的作品点赞 (You cannot leave kudos on your own work.)
        NEED_LOGIN,                // 锁定作品，游客无法点赞，需登录
        RATE_LIMITED,              // 触发频率限制
        ERROR                      // 网络或未知错误
    }

    private final Status status;
    private final UiText message;
    private final int updatedKudosCount;

    public Ao3KudosResult(@NonNull Status status, @NonNull UiText message) {
        this(status, message, -1);
    }

    public Ao3KudosResult(@NonNull Status status, @NonNull UiText message, int updatedKudosCount) {
        this.status = status;
        this.message = message;
        this.updatedKudosCount = updatedKudosCount;
    }

    @NonNull
    public Status getStatus() {
        return status;
    }

    @NonNull
    public UiText getMessage() {
        return message;
    }

    public int getUpdatedKudosCount() {
        return updatedKudosCount;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }
}
