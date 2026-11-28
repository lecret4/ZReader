package io.github.lecret4.zreader.translation.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;

/**
 * 翻译统一接口 (ITranslationService)
 * 将底层 SDK / HTTP 实现完全解耦，为 UI 和业务逻辑提供统一的翻译能力契约。
 * 提供通用底层文本翻译契约以及连通性、模型检测接口。
 */
public interface ITranslationService {

    /**
     * 校验当前配置是否满足翻译前置条件
     *
     * @return 错误信息字符串，若校验通过则返回 null
     */
    default String validatePrerequisites() {
        return validatePrerequisites(SettingContext.global());
    }

    default String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return null;
    }

    /**
     * 获取远端支持的模型列表
     *
     * @param callback 异步回调返回可用模型列表
     */
    default void fetchModels(TranslationCallback<List<String>> callback) {
        fetchModels(SettingContext.global(), callback);
    }

    default void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {}

    /**
     * 测试 API 连通性
     *
     * @param callback 异步回调返回测试结果
     */
    default void testAvailability(TranslationCallback<TestResult> callback) {
        testAvailability(SettingContext.global(), callback);
    }

    default void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {}

    /**
     * 通用底层单文本翻译契约 (显式指定源语言与目标语言)
     *
     * @param settingCtx   设置上下文作用域（可为 null，等效 GLOBAL）
     * @param sourceLang   源语言（可为 null 或 AUTO）
     * @param targetLang   目标语言（非 null）
     * @param sourceText   待翻译原文文本
     * @param contextText  上下文背景（可选，供理解语境）
     * @param systemPrompt 系统提示词（可选）
     * @param callback     异步回调返回翻译结果
     */
    default void translate(@Nullable SettingContext settingCtx,
                           @Nullable Language sourceLang,
                           @NonNull Language targetLang,
                           String sourceText,
                           @Nullable String contextText,
                           @Nullable String systemPrompt,
                           TranslationCallback<String> callback) {
        if (callback != null) callback.onSuccess("");
    }

    default void translate(@Nullable SettingContext settingCtx,
                           String sourceText,
                           @Nullable String contextText,
                           @Nullable String systemPrompt,
                           TranslationCallback<String> callback) {
        SettingManager sm = AppServices.getSettingManager();
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(sm, settingCtx);
        translate(settingCtx, source, target, sourceText, contextText, systemPrompt, callback);
    }

    default void translate(String sourceText,
                           @Nullable String contextText,
                           @Nullable String systemPrompt,
                           TranslationCallback<String> callback) {
        translate(SettingContext.global(), sourceText, contextText, systemPrompt, callback);
    }

    default void translate(String sourceText,
                           TranslationCallback<String> callback) {
        translate(SettingContext.global(), sourceText, null, null, callback);
    }

    /**
     * 通用批量文本翻译契约（翻译链一等公民接口，显式指定源语言与目标语言）
     * 保证输入与输出条目数量和顺序严格对应。
     *
     * @param settingCtx   设置上下文作用域（可为 null，等效 GLOBAL）
     * @param sourceLang   源语言（可为 null 或 AUTO）
     * @param targetLang   目标语言（非 null）
     * @param sourceTexts  待翻译原文文本列表
     * @param contextText  上下文背景（可选，供理解语境）
     * @param systemPrompt 系统提示词（可选）
     * @param callback     异步回调返回按顺序排列的译文列表
     */
    default void translateBatch(@Nullable SettingContext settingCtx,
                                @Nullable Language sourceLang,
                                @NonNull Language targetLang,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        if (sourceTexts.isEmpty()) {
            callback.onSuccess(java.util.Collections.emptyList());
            return;
        }
        int total = sourceTexts.size();
        java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger(total);
        java.util.concurrent.atomic.AtomicBoolean hasError = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicReference<String> firstError = new java.util.concurrent.atomic.AtomicReference<>(null);
        java.util.concurrent.atomic.AtomicReference<Throwable> firstThrowable = new java.util.concurrent.atomic.AtomicReference<>(null);
        List<String> results = new java.util.ArrayList<>(java.util.Collections.nCopies(total, ""));

        for (int i = 0; i < total; i++) {
            final int idx = i;
            String text = sourceTexts.get(i);
            translate(settingCtx, sourceLang, targetLang, text, contextText, systemPrompt, new TranslationCallback<String>() {
                @Override
                public void onSuccess(String result) {
                    results.set(idx, result != null ? result : "");
                    if (pending.decrementAndGet() == 0) {
                        if (hasError.get()) {
                            callback.onError(firstError.get(), firstThrowable.get());
                        } else {
                            callback.onSuccess(results);
                        }
                    }
                }

                @Override
                public void onError(String error, Throwable throwable) {
                    hasError.set(true);
                    firstError.compareAndSet(null, error);
                    firstThrowable.compareAndSet(null, throwable);
                    if (pending.decrementAndGet() == 0) {
                        callback.onError(firstError.get(), firstThrowable.get());
                    }
                }
            });
        }
    }

    default void translateBatch(@Nullable SettingContext settingCtx,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        SettingManager sm = AppServices.getSettingManager();
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(sm, settingCtx);
        translateBatch(settingCtx, source, target, sourceTexts, contextText, systemPrompt, callback);
    }

    default void translateBatch(@NonNull List<String> sourceTexts,
                                @NonNull TranslationCallback<List<String>> callback) {
        translateBatch(SettingContext.global(), sourceTexts, null, null, callback);
    }
}
