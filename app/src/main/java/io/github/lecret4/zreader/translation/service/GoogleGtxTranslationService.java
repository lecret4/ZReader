package io.github.lecret4.zreader.translation.service;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 基于 Google GTX 网页端接口的远程机器翻译实现 (GoogleGtxTranslationService)
 * <p>
 * 端点: https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl={tl}&dt=t
 * 使用 POST FormBody 规避 URL 长度限制，开箱即用无需凭据。
 */
public class GoogleGtxTranslationService implements ITranslationService {

    private static final String BASE_URL = "https://translate.googleapis.com/translate_a/single";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static volatile GoogleGtxTranslationService instance;

    private OkHttpClient httpClient;
    private final ExecutorService executorService;
    private final Handler mainHandler;

    public GoogleGtxTranslationService() {
        this(new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .build());
    }

    public GoogleGtxTranslationService(@NonNull OkHttpClient client) {
        this.httpClient = client;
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

    public static GoogleGtxTranslationService getInstance() {
        if (instance == null) {
            synchronized (GoogleGtxTranslationService.class) {
                if (instance == null) {
                    instance = new GoogleGtxTranslationService();
                }
            }
        }
        return instance;
    }

    public static void setInstance(GoogleGtxTranslationService customInstance) {
        instance = customInstance;
    }

    public void setHttpClient(@NonNull OkHttpClient client) {
        this.httpClient = client;
    }

    public static String mapToGoogleLanguage(@Nullable String code) {
        return Language.from(code).getGoogleGtxCode();
    }

    @Override
    public String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return null;
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        postSuccess(callback, Collections.singletonList("Google GTX"));
    }

    @Override
    public void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {
        long startTime = System.currentTimeMillis();
        Language tl = TranslationUtils.resolveEffectiveTargetLanguage(AppServices.getSettingManager(), settingCtx);
        translate(settingCtx, Language.AUTO, tl, "Hello", null, null, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                long latency = System.currentTimeMillis() - startTime;
                postSuccess(callback, new TestResult(true, latency,
                        resolveStr(R.string.google_gtx_test_ok, result)));
            }

            @Override
            public void onError(String error, Throwable throwable) {
                long latency = System.currentTimeMillis() - startTime;
                postSuccess(callback, new TestResult(false, latency,
                        resolveStr(R.string.google_gtx_test_fail, error)));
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
        if (sourceText == null || sourceText.isEmpty()) {
            postSuccess(callback, "");
            return;
        }

        String sl = (sourceLang != null && sourceLang != Language.UNKNOWN) ? sourceLang.getGoogleGtxCode() : "auto";
        String tl = targetLang.getGoogleGtxCode();
        String url = BASE_URL + "?client=gtx&sl=" + sl + "&tl=" + tl + "&dt=t";

        FormBody body = new FormBody.Builder()
                .add("q", sourceText)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .post(body)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                String errorMsg = mapIoException(e);
                postError(callback, errorMsg, e);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                try (ResponseBody responseBody = response.body()) {
                    if (!response.isSuccessful()) {
                        if (response.code() == 429) {
                            postError(callback, resolveStr(R.string.google_gtx_err_429), null);
                        } else {
                            postError(callback, resolveStr(R.string.google_gtx_err_http, response.code()), null);
                        }
                        return;
                    }

                    if (responseBody == null) {
                        postError(callback, resolveStr(R.string.google_gtx_err_empty), null);
                        return;
                    }

                    String rawJson = responseBody.string();
                    String translated = parseGoogleGtxResponse(rawJson);
                    postSuccess(callback, translated);
                } catch (JSONException e) {
                    postError(callback, resolveStr(R.string.google_gtx_err_parse, e.getMessage()), e);
                }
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
        Language sl = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
        Language tl = TranslationUtils.resolveEffectiveTargetLanguage(sm, settingCtx);
        translate(settingCtx, sl, tl, sourceText, contextText, systemPrompt, callback);
    }

    public static String parseGoogleGtxResponse(String rawJson) throws JSONException {
        if (rawJson == null || rawJson.trim().isEmpty()) return "";
        JSONArray root = new JSONArray(rawJson);
        if (root.length() > 0 && !root.isNull(0)) {
            JSONArray sentences = root.getJSONArray(0);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < sentences.length(); i++) {
                JSONArray item = sentences.optJSONArray(i);
                if (item != null && !item.isNull(0)) {
                    sb.append(item.optString(0));
                }
            }
            return sb.toString();
        }
        return "";
    }

    private String mapIoException(IOException e) {
        if (e instanceof UnknownHostException) {
            return resolveStr(R.string.google_gtx_err_dns);
        } else if (e instanceof SocketTimeoutException) {
            return resolveStr(R.string.google_gtx_err_timeout);
        }
        return resolveStr(R.string.google_gtx_err_network, e.getMessage());
    }

    private static String resolveStr(@StringRes int resId, Object... args) {
        return UiText.res(resId, args).resolveOrNullContext(AppServices.getLocalizedAppContext());
    }

    private <T> void postSuccess(TranslationCallback<T> callback, T result) {
        if (callback == null) return;
        if (mainHandler == null || Looper.myLooper() == Looper.getMainLooper()) {
            callback.onSuccess(result);
        } else {
            mainHandler.post(() -> callback.onSuccess(result));
        }
    }

    private <T> void postError(TranslationCallback<T> callback, String msg, Throwable error) {
        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                UiText.res(R.string.error_src_google_translation), UiText.raw(msg), error);
        if (callback == null) return;
        if (mainHandler == null || Looper.myLooper() == Looper.getMainLooper()) {
            callback.onError(msg, error);
        } else {
            mainHandler.post(() -> callback.onError(msg, error));
        }
    }
}
