package io.github.lecret4.zreader.translation.service;

/**
 * 翻译异步回调接口
 */
public interface TranslationCallback<T> {
    /**
     * 成功回调（保证在 Android 主线程执行）
     */
    void onSuccess(T result);

    /**
     * 失败回调（保证在 Android 主线程执行）
     *
     * @param userFriendlyMessage 用户可直接理解的错误描述信息
     * @param error 底层抛出的原始异常（可为 null）
     */
    default void onError(String userFriendlyMessage, Throwable error) {
        onFailure(userFriendlyMessage);
    }

    /**
     * 兼容快捷失败回调
     */
    default void onFailure(String userFriendlyMessage) {}
}
