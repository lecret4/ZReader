package io.github.lecret4.zreader.translation.service;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.errors.BadRequestException;
import com.openai.errors.InternalServerException;
import com.openai.errors.NotFoundException;
import com.openai.errors.OpenAIException;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import com.openai.errors.PermissionDeniedException;
import com.openai.errors.RateLimitException;
import com.openai.errors.UnauthorizedException;
import com.openai.models.ChatCompletion;
import com.openai.models.ChatCompletionCreateParams;
import com.openai.models.Model;
import com.openai.models.ModelListParams;
import com.openai.models.ModelListPage;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.AIProfile;
import io.github.lecret4.zreader.translation.model.AIProfileManager;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.translation.model.TranslationConstants;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 基于官方 openai-java SDK 的高层次翻译服务实现
 */
public class OpenAITranslationService implements ITranslationService {

    public static AiConfig resolveAiConfig(@Nullable SettingContext settingCtx) {
        SettingManager settings = AppServices.getSettingManager();
        if (settings == null) return new AiConfig();
        SettingContext ctx = settingCtx != null ? settingCtx : SettingContext.global();
        AiConfig cfg = settings.get(SettingKey.AI_CONFIG, AiConfig.class, ctx);
        String profileId = (cfg != null) ? cfg.getProfileId() : "";
        Context appCtx = AppServices.getAppContext();
        if (appCtx != null) {
            AIProfile profile = AIProfileManager.getInstance(appCtx).getProfile(profileId);
            if (profile != null) {
                return new AiConfig(profile.getId(), profile.getEndpoint(), profile.getApiKey(), profile.getModel());
            }
        }
        return cfg != null ? cfg : new AiConfig();
    }

    private static String getModelName(@Nullable SettingContext settingCtx) {
        AiConfig cfg = resolveAiConfig(settingCtx);
        return cfg.getModel() != null ? cfg.getModel().trim() : "";
    }

    private static boolean hasModelName(@Nullable SettingContext settingCtx) {
        return !getModelName(settingCtx).isEmpty();
    }

    private static volatile OpenAITranslationService instance;
    private final ExecutorService executorService;
    private final Handler mainHandler;

    private OpenAITranslationService() {
        this.executorService = Executors.newCachedThreadPool();
        Handler h = null;
        try {
            if (Looper.getMainLooper() != null) {
                h = new Handler(Looper.getMainLooper());
            }
        } catch (Throwable ignored) {
            h = null;
        }
        this.mainHandler = h;
    }

    public static OpenAITranslationService getInstance() {
        if (instance == null) {
            synchronized (OpenAITranslationService.class) {
                if (instance == null) {
                    instance = new OpenAITranslationService();
                }
            }
        }
        return instance;
    }

    /**
     * 验证前提条件（必须有 API Key 与 API 地址）
     */
    public static String validateBasicPrerequisites(AiConfig aiConfig) {
        io.github.lecret4.zreader.common.text.UiText err = validateBasicPrerequisitesUiText(aiConfig);
        if (err == null) {
            return null;
        }
        String resolved = err.resolveOrNullContext(AppServices.getAppContext());
        return !resolved.isEmpty() ? resolved : ("res:" + err.getResId());
    }

    @Nullable
    public static io.github.lecret4.zreader.common.text.UiText validateBasicPrerequisitesUiText(AiConfig aiConfig) {
        if (aiConfig == null) {
            return io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ai_err_missing_key_and_url);
        }
        String apiKey = aiConfig.getApiKey() != null ? aiConfig.getApiKey().trim() : "";
        String endpoint = aiConfig.getEndpoint() != null ? aiConfig.getEndpoint().trim() : "";
        boolean hasKey = !apiKey.isEmpty();
        boolean hasUrl = !endpoint.isEmpty();
        if (!hasKey && !hasUrl) {
            return io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ai_err_missing_key_and_url);
        } else if (!hasKey) {
            return io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ai_err_missing_key);
        } else if (!hasUrl) {
            return io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ai_err_missing_url);
        }
        return null;
    }

    public static String validatePrerequisitesWithModel(AiConfig aiConfig) {
        String basic = validateBasicPrerequisites(aiConfig);
        if (basic != null) return basic;
        String model = aiConfig.getModel() != null ? aiConfig.getModel().trim() : "";
        if (model.isEmpty()) {
            return resolveStr(io.github.lecret4.zreader.R.string.ai_err_missing_model);
        }
        return null;
    }

    @Override
    public String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return validatePrerequisitesWithModel(resolveAiConfig(settingCtx));
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        fetchModels(resolveAiConfig(settingCtx), callback);
    }

    public Future<?> fetchModels(AiConfig aiConfig, TranslationCallback<List<String>> callback) {
        String errorMsg = validateBasicPrerequisites(aiConfig);
        if (errorMsg != null) {
            postError(callback, errorMsg, null);
            return null;
        }

        return executorService.submit(() -> {
            try {
                if (Thread.currentThread().isInterrupted()) return;
                OpenAIClient client = getOrCreateClient(aiConfig, Duration.ofSeconds(20));
                ModelListPage page = client.models().list(ModelListParams.builder().build());

                List<String> modelIds = new ArrayList<>();
                if (page != null && page.data() != null) {
                    for (Model m : page.data()) {
                        if (m != null && m.id() != null && !m.id().trim().isEmpty()) {
                            String id = m.id().trim();
                            if (id.toLowerCase(java.util.Locale.ROOT).startsWith("models/")) {
                                id = id.substring("models/".length()).trim();
                            }
                            if (!id.isEmpty() && !modelIds.contains(id)) {
                                modelIds.add(id);
                            }
                        }
                    }
                }
                Collections.sort(modelIds, String.CASE_INSENSITIVE_ORDER);
                if (Thread.currentThread().isInterrupted()) return;
                postSuccess(callback, modelIds);
            } catch (Throwable t) {
                if (Thread.currentThread().isInterrupted()) return;
                String friendlyMessage = resolveErrorMessage(resolveStr(io.github.lecret4.zreader.R.string.ai_err_fetch_models_failed), t);
                android.util.Log.e("OpenAITranslation", friendlyMessage, t);
                postError(callback, friendlyMessage, t);
            }
        });
    }

    @Override
    public void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {
        testAvailability(resolveAiConfig(settingCtx), callback);
    }

    public Future<?> testAvailability(AiConfig aiConfig, TranslationCallback<TestResult> callback) {
        String errorMsg = validateBasicPrerequisites(aiConfig);
        if (errorMsg != null) {
            postError(callback, errorMsg, null);
            return null;
        }

        long startTime = System.currentTimeMillis();
        return executorService.submit(() -> {
            try {
                if (Thread.currentThread().isInterrupted()) return;
                OpenAIClient client = getOrCreateClient(aiConfig, Duration.ofSeconds(15));
                String modelName = (aiConfig != null && aiConfig.getModel() != null) ? aiConfig.getModel().trim() : "";
                if (!modelName.isEmpty()) {
                    ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                            .model(modelName)
                            .addUserMessage("ping")
                            .maxTokens(1L)
                            .build();

                    client.chat().completions().create(params);
                    if (Thread.currentThread().isInterrupted()) return;
                    long latency = System.currentTimeMillis() - startTime;
                    postSuccess(callback, new TestResult(true, latency,
                            resolveStr(io.github.lecret4.zreader.R.string.ai_test_ok_with_model, latency, modelName)));
                } else {
                    client.models().list(ModelListParams.builder().build());
                    if (Thread.currentThread().isInterrupted()) return;
                    long latency = System.currentTimeMillis() - startTime;
                    postSuccess(callback, new TestResult(true, latency,
                            resolveStr(io.github.lecret4.zreader.R.string.ai_test_ok_no_model, latency)));
                }
            } catch (Throwable t) {
                if (Thread.currentThread().isInterrupted()) return;
                String friendlyMessage = resolveErrorMessage(resolveStr(io.github.lecret4.zreader.R.string.ai_err_test_failed), t);
                android.util.Log.e("OpenAITranslation", friendlyMessage, t);
                postError(callback, friendlyMessage, t);
            }
        });
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          @Nullable Language sourceLang,
                          @NonNull Language targetLang,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        if (sourceText == null || sourceText.trim().isEmpty()) {
            postSuccess(callback, "");
            return;
        }

        String errorMsg = validateBasicPrerequisites(resolveAiConfig(settingCtx));
        if (errorMsg != null) {
            postError(callback, errorMsg, null);
            return;
        }

        if (!hasModelName(settingCtx)) {
            postError(callback, resolveStr(io.github.lecret4.zreader.R.string.ai_err_missing_model), null);
            return;
        }

        executorService.execute(() -> {
            try {
                SettingManager settings = AppServices.getSettingManager();
                OpenAIClient client = getOrCreateClient(resolveAiConfig(settingCtx), Duration.ofSeconds(60));
                String[] messages = buildRequestMessages(settings, settingCtx, targetLang, sourceText, contextText, systemPrompt);
                String finalSystemPrompt = messages[0];
                String userContent = messages[1];

                ChatCompletionCreateParams.Builder builder = ChatCompletionCreateParams.builder()
                        .model(getModelName(settingCtx));

                if (!finalSystemPrompt.isEmpty()) {
                    builder.addSystemMessage(finalSystemPrompt);
                }
                builder.addUserMessage(userContent);

                ChatCompletion completion = client.chat().completions().create(builder.build());
                String translation = "";
                if (completion != null && !completion.choices().isEmpty()) {
                    translation = completion.choices().get(0).message().content().orElse("");
                }

                if (translation.trim().isEmpty()) {
                    postError(callback, resolveStr(io.github.lecret4.zreader.R.string.ai_err_empty_response), null);
                } else {
                    postSuccess(callback, translation.trim());
                }
            } catch (Throwable t) {
                String friendlyMessage = resolveErrorMessage(resolveStr(io.github.lecret4.zreader.R.string.ai_err_translate_failed), t);
                android.util.Log.e("OpenAITranslation", friendlyMessage, t);
                postError(callback, friendlyMessage, t);
            }
        });
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        SettingManager sm = AppServices.getSettingManager();
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(sm, settingCtx);
        translate(settingCtx, source, target, sourceText, contextText, systemPrompt, callback);
    }

    private final java.util.Map<String, OpenAIClient> clientCache = new java.util.concurrent.ConcurrentHashMap<>();

    private OpenAIClient getOrCreateClient(AiConfig aiConfig, Duration timeout) {
        if (aiConfig == null) aiConfig = new AiConfig();
        String baseUrl = TranslationUtils.getNormalizedEndpoint(aiConfig.getEndpoint());
        String apiKey = aiConfig.getApiKey();
        long timeoutMs = timeout != null ? timeout.toMillis() : 60000;
        String cacheKey = baseUrl + "||" + apiKey + "||" + timeoutMs;
        OpenAIClient client = clientCache.get(cacheKey);
        if (client == null) {
            synchronized (clientCache) {
                client = clientCache.get(cacheKey);
                if (client == null) {
                    if (clientCache.size() > 20) {
                        clientCache.clear();
                    }
                    client = OpenAIOkHttpClient.builder()
                            .baseUrl(baseUrl)
                            .apiKey(apiKey)
                            .timeout(timeout)
                            .build();
                    clientCache.put(cacheKey, client);
                }
            }
        }
        return client;
    }

    /**
     * 将底层异常转换为用户易于理解的中文诊断信息
     */
    public static String resolveErrorMessage(String prefix, Throwable throwable) {
        if (throwable == null) {
            return prefix;
        }

        // 递归查找根异常
        Throwable rootCause = throwable;
        while (rootCause.getCause() != null && rootCause.getCause() != rootCause) {
            rootCause = rootCause.getCause();
        }

        String detail;
        if (throwable instanceof UnauthorizedException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_401);
        } else if (throwable instanceof PermissionDeniedException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_403);
        } else if (throwable instanceof NotFoundException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_404);
        } else if (throwable instanceof RateLimitException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_429);
        } else if (throwable instanceof BadRequestException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_400, extractMessage(throwable));
        } else if (throwable instanceof InternalServerException) {
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_5xx);
        } else if (throwable instanceof OpenAIServiceException) {
            OpenAIServiceException se = (OpenAIServiceException) throwable;
            detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_http_other, se.statusCode(), extractMessage(se));
        } else if (throwable instanceof OpenAIIoException || rootCause instanceof IOException) {
            if (rootCause instanceof UnknownHostException) {
                detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_unknown_host, rootCause.getMessage());
            } else if (rootCause instanceof SocketTimeoutException) {
                detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_timeout);
            } else if (rootCause instanceof ConnectException) {
                detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_connect);
            } else {
                detail = resolveStr(io.github.lecret4.zreader.R.string.ai_err_network, rootCause.getMessage());
            }
        } else if (throwable instanceof OpenAIException) {
            detail = throwable.getMessage();
        } else {
            detail = rootCause.getMessage() != null ? rootCause.getMessage() : rootCause.getClass().getSimpleName();
        }

        if (isContentSafetyFilterError(throwable, rootCause, detail)) {
            return resolveStr(io.github.lecret4.zreader.R.string.trans_concise_content_filter);
        }

        return prefix + "：" + detail;
    }

    private static String resolveStr(@androidx.annotation.StringRes int resId, Object... args) {
        String s = io.github.lecret4.zreader.common.text.UiText.res(resId, args).resolveOrNullContext(AppServices.getAppContext());
        return !s.isEmpty() ? s : ("res:" + resId);
    }

    /**
     * 按翻译质量档位与结构化上下文标记组装发送给大模型的 [systemPrompt, userContent]。
     */
    @NonNull
    public static String[] buildRequestMessages(@Nullable SettingManager settings,
                                                @Nullable SettingContext settingCtx,
                                                @NonNull Language targetLang,
                                                @NonNull String sourceText,
                                                @Nullable String contextText,
                                                @Nullable String systemPrompt) {
        String prompt = (systemPrompt != null && !systemPrompt.trim().isEmpty())
                ? systemPrompt
                : TranslationUtils.resolvePrompt(settings, settingCtx, targetLang);
        if (prompt == null) {
            prompt = "";
        }

        String userContent = sourceText != null ? sourceText.trim() : "";
        if (contextText != null && !contextText.trim().isEmpty()) {
            int tier = settings != null
                    ? settings.get(SettingKey.TRANS_PARA_QUALITY_TIER, Integer.class, settingCtx, TranslationConstants.QUALITY_MEDIUM)
                    : TranslationConstants.QUALITY_MEDIUM;
            String trimmedCtx = contextText.trim();
            String preHeader = resolvePromptHeader(io.github.lecret4.zreader.R.string.prompt_context_pre_header, "[前文]:");
            String postHeader = resolvePromptHeader(io.github.lecret4.zreader.R.string.prompt_context_post_header, "[后文]:");
            String mergedHeader = resolvePromptHeader(io.github.lecret4.zreader.R.string.prompt_context_merged_header, "[上下文]:");
            String fallbackCtxHeader = resolvePromptHeader(io.github.lecret4.zreader.R.string.prompt_context_reference_header, "[Context Reference]");
            String targetHeader = resolvePromptHeader(io.github.lecret4.zreader.R.string.prompt_target_text_header, "[Target Text to Translate]:");

            boolean hasStructuredHeader = trimmedCtx.startsWith(preHeader)
                    || trimmedCtx.startsWith(postHeader)
                    || trimmedCtx.startsWith(mergedHeader)
                    || trimmedCtx.startsWith(fallbackCtxHeader);
            String formattedContext = hasStructuredHeader ? trimmedCtx : (fallbackCtxHeader + "\n" + trimmedCtx);

            if (tier == TranslationConstants.QUALITY_HIGH) {
                prompt = (!prompt.trim().isEmpty() ? (prompt.trim() + "\n\n") : "") + formattedContext;
                userContent = targetHeader + "\n" + userContent;
            } else if (tier == TranslationConstants.QUALITY_MEDIUM) {
                userContent = formattedContext + "\n\n" + targetHeader + "\n" + userContent;
            }
        }

        return new String[]{prompt.trim(), userContent};
    }

    private static String resolvePromptHeader(@androidx.annotation.StringRes int resId, String fallback) {
        android.content.Context ctx = AppServices.getAppContext();
        if (ctx != null) {
            try {
                String value = ctx.getString(resId);
                if (value != null && !value.trim().isEmpty()) {
                    return value;
                }
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    private static boolean isContentSafetyFilterError(@Nullable Throwable throwable,
                                                      @Nullable Throwable rootCause,
                                                      @Nullable String detail) {
        return containsContentFilterHint(detail)
                || (throwable != null && containsContentFilterHint(throwable.getMessage()))
                || (rootCause != null && containsContentFilterHint(rootCause.getMessage()));
    }

    private static boolean containsContentFilterHint(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("'message' is not set")
                || lower.contains("content_filter")
                || lower.contains("content management policy");
    }

    private static String extractMessage(Throwable throwable) {
        String msg = throwable.getMessage();
        if (msg == null || msg.trim().isEmpty()) {
            return throwable.getClass().getSimpleName();
        }
        return msg;
    }

    private <T> void postSuccess(TranslationCallback<T> callback, T result) {
        if (callback != null) {
            if (mainHandler == null) {
                callback.onSuccess(result);
            } else {
                mainHandler.post(() -> callback.onSuccess(result));
            }
        }
    }

    private <T> void postError(TranslationCallback<T> callback, String userFriendlyMessage, Throwable error) {
        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_ai_translation),
                io.github.lecret4.zreader.common.text.UiText.raw(userFriendlyMessage), error);
        if (callback != null) {
            if (mainHandler == null) {
                callback.onError(userFriendlyMessage, error);
            } else {
                mainHandler.post(() -> callback.onError(userFriendlyMessage, error));
            }
        }
    }
}
