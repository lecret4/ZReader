package io.github.lecret4.zreader.translation.service;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 基于微软必应网页翻译接口的远程机器翻译实现 (BingWebTranslationService)
 * <p>
 * 机制：
 * 1. 动态嗅探：先 GET https://www.bing.com/translator (或 https://cn.bing.com/translator)
 *    通过 CookieJar 捕获完整 Session Cookies、IG、IID 及 params_AbusePreventionHelper 凭据；
 * 2. 翻译请求：使用对应的 BaseHost 与 Cookies 向 /ttranslatev3 发起 POST 请求；
 * 3. 自动续期：凭据在内存中缓存（约 1 小时），失效时自动刷新重试。
 */
public class BingWebTranslationService implements ITranslationService {

    private static final String TAG = "BingWebTranslation";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    private static final Pattern IG_PATTERN = Pattern.compile("(?:IG:\"|\\b_G\\.IG=\")([A-Za-z0-9]+)\"");
    private static final Pattern IID_PATTERN = Pattern.compile("data-iid=\"([^\"]+)\"");
    private static final Pattern ABUSE_PATTERN = Pattern.compile(
            "params_AbusePreventionHelper\\s*=\\s*\\[\\s*(\\d+)\\s*,\\s*\"([^\"]+)\"(?:\\s*,\\s*(\\d+))?"
    );

    private static volatile BingWebTranslationService instance;

    private OkHttpClient httpClient;
    private final ExecutorService executorService;
    private final Handler mainHandler;
    private volatile BingAuthSession cachedSession;

    private final Map<String, Cookie> cookieStore = new ConcurrentHashMap<>();

    private final CookieJar cookieJar = new CookieJar() {
        @Override
        public void saveFromResponse(@NonNull HttpUrl url, @NonNull List<Cookie> cookies) {
            for (Cookie cookie : cookies) {
                cookieStore.put(cookie.name(), cookie);
            }
        }

        @NonNull
        @Override
        public List<Cookie> loadForRequest(@NonNull HttpUrl url) {
            List<Cookie> valid = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (Cookie cookie : cookieStore.values()) {
                if (cookie.expiresAt() >= now) {
                    valid.add(cookie);
                }
            }
            return valid;
        }
    };

    public static class BingAuthSession {
        public final String baseHost;
        public final String ig;
        public final String iid;
        public final String key;
        public final String token;
        public final long expiresAt;

        public BingAuthSession(String baseHost, String ig, String iid, String key, String token, long expiresAt) {
            this.baseHost = baseHost;
            this.ig = ig;
            this.iid = iid;
            this.key = key;
            this.token = token;
            this.expiresAt = expiresAt;
        }

        public boolean isValid() {
            return System.currentTimeMillis() < (expiresAt - 60_000);
        }
    }

    public BingWebTranslationService() {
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

        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .cookieJar(cookieJar)
                .build();
    }

    public BingWebTranslationService(@NonNull OkHttpClient client) {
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

    public static BingWebTranslationService getInstance() {
        if (instance == null) {
            synchronized (BingWebTranslationService.class) {
                if (instance == null) {
                    instance = new BingWebTranslationService();
                }
            }
        }
        return instance;
    }

    public static void setInstance(BingWebTranslationService customInstance) {
        instance = customInstance;
    }

    public void setHttpClient(@NonNull OkHttpClient client) {
        this.httpClient = client;
    }

    public static String mapToBingLanguage(@Nullable String code) {
        return Language.from(code).getBingCode();
    }

    private boolean isSimplifiedChineseTarget(@Nullable SettingContext settingCtx) {
        SettingManager sm = AppServices.getSettingManager();
        String lang = (sm != null) ? sm.get(SettingKey.TRANS_TARGET_LANG, String.class, settingCtx, "zh-CN") : "zh-CN";
        if (lang == null || lang.trim().isEmpty()) return true;
        return Language.from(lang.trim()) == Language.ZH_CN;
    }

    public synchronized BingAuthSession getOrRefreshSession(boolean forceRefresh) throws IOException {
        return getOrRefreshSession(forceRefresh, SettingContext.global());
    }

    public synchronized BingAuthSession getOrRefreshSession(boolean forceRefresh,
                                                            @Nullable SettingContext settingCtx) throws IOException {
        if (!forceRefresh && cachedSession != null && cachedSession.isValid()) {
            return cachedSession;
        }

        String[] candidateHosts;
        if (isSimplifiedChineseTarget(settingCtx)) {
            candidateHosts = new String[] { "https://cn.bing.com", "https://www.bing.com" };
        } else {
            candidateHosts = new String[] { "https://www.bing.com", "https://cn.bing.com" };
        }
        IOException lastError = null;

        for (String host : candidateHosts) {
            try {
                BingAuthSession session = tryFetchSessionFromHost(host);
                if (session != null) {
                    cachedSession = session;
                    return session;
                }
            } catch (IOException e) {
                lastError = e;
                Log.w(TAG, "从 " + host + " 获取凭据失败，尝试备选 host: " + e.getMessage());
            }
        }

        if (lastError != null) {
            throw lastError;
        }
        throw new IOException(resolveStr(io.github.lecret4.zreader.R.string.bing_err_connect));
    }

    private BingAuthSession tryFetchSessionFromHost(String host) throws IOException {
        String homeUrl = host + "/translator";
        Request homeRequest = new Request.Builder()
                .url(homeUrl)
                .get()
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .build();

        try (Response response = httpClient.newCall(homeRequest).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException(resolveStr(io.github.lecret4.zreader.R.string.bing_err_home_http, homeUrl, response.code()));
            }

            ResponseBody body = response.body();
            String html = (body != null) ? body.string() : "";

            // 解析最终跳转后的 BaseHost (如从 www.bing.com 重定向至 cn.bing.com)
            HttpUrl finalUrl = response.request().url();
            String baseHost = finalUrl.scheme() + "://" + finalUrl.host();

            // 解析 IG
            Matcher igMatcher = IG_PATTERN.matcher(html);
            String ig = igMatcher.find() ? igMatcher.group(1) : "";

            // 解析 IID
            Matcher iidMatcher = IID_PATTERN.matcher(html);
            String iid = iidMatcher.find() ? iidMatcher.group(1) : "translator.5023";

            // 解析 key 与 token
            Matcher abuseMatcher = ABUSE_PATTERN.matcher(html);
            if (!abuseMatcher.find()) {
                throw new IOException(resolveStr(io.github.lecret4.zreader.R.string.bing_err_parse_helper));
            }
            String key = abuseMatcher.group(1);
            String token = abuseMatcher.group(2);
            long duration = 3600_000L;
            if (abuseMatcher.group(3) != null) {
                try {
                    duration = Long.parseLong(abuseMatcher.group(3));
                } catch (NumberFormatException ignored) {}
            }
            long expiresAt = System.currentTimeMillis() + duration;

            Log.i(TAG, "成功获取必应凭据: host=" + baseHost + ", key=" + key + ", token.len=" + token.length() + ", cookieCount=" + cookieStore.size());
            return new BingAuthSession(baseHost, ig, iid, key, token, expiresAt);
        }
    }

    @Override
    public String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return null;
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        postSuccess(callback, Collections.singletonList("Bing Translator"));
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
                        resolveStr(io.github.lecret4.zreader.R.string.bing_test_ok, result)));
            }

            @Override
            public void onError(String error, Throwable throwable) {
                long latency = System.currentTimeMillis() - startTime;
                postSuccess(callback, new TestResult(false, latency,
                        resolveStr(io.github.lecret4.zreader.R.string.bing_test_fail, error)));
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

        executorService.execute(() -> {
            try {
                if (sourceText.length() > 800) {
                    translateLongText(settingCtx, sourceLang, targetLang, sourceText, callback);
                } else {
                    executeTranslationWithRetry(settingCtx, sourceLang, targetLang, sourceText, callback, false);
                }
            } catch (Throwable t) {
                Log.e(TAG, "必应翻译发起异常: " + t.getMessage(), t);
                postError(callback, resolveStr(io.github.lecret4.zreader.R.string.bing_err_start, t.getMessage()), t);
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

    private void translateLongText(@Nullable SettingContext settingCtx,
                                   @Nullable Language sourceLang,
                                   @NonNull Language targetLang,
                                   String sourceText,
                                   TranslationCallback<String> callback) {
        List<String> segments = splitLongText(sourceText, 650);
        Log.d(TAG, "translateLongText: len=" + sourceText.length() + ", segments=" + segments.size());
        translateSegmentsSequentially(settingCtx, sourceLang, targetLang, segments, 0, new ArrayList<>(segments.size()), callback);
    }

    private void translateSegmentsSequentially(@Nullable SettingContext settingCtx,
                                               @Nullable Language sourceLang,
                                               @NonNull Language targetLang,
                                               List<String> segments,
                                               int index,
                                               List<String> results,
                                               TranslationCallback<String> callback) {
        if (index >= segments.size()) {
            StringBuilder sb = new StringBuilder();
            for (String r : results) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(r);
            }
            postSuccess(callback, sb.toString());
            return;
        }

        String seg = segments.get(index);
        executeTranslationWithRetry(settingCtx, sourceLang, targetLang, seg, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                results.add(result != null ? result : "");
                translateSegmentsSequentially(settingCtx, sourceLang, targetLang, segments, index + 1, results, callback);
            }

            @Override
            public void onError(String error, Throwable throwable) {
                postError(callback, error, throwable);
            }
        }, false);
    }

    private static List<String> splitLongText(String text, int maxLen) {
        List<String> segments = new ArrayList<>();
        int start = 0;
        int len = text.length();
        while (start < len) {
            if (len - start <= maxLen) {
                segments.add(text.substring(start));
                break;
            }
            int end = start + maxLen;
            int splitPoint = -1;
            for (int i = end; i > start + maxLen / 2; i--) {
                char c = text.charAt(i);
                if (c == '\n') {
                    splitPoint = i + 1;
                    break;
                }
            }
            if (splitPoint == -1) {
                for (int i = end; i > start + maxLen / 2; i--) {
                    char c = text.charAt(i);
                    if (c == '.' || c == '。' || c == '!' || c == '！' || c == '?' || c == '？' || c == ';') {
                        splitPoint = i + 1;
                        break;
                    }
                }
            }
            if (splitPoint == -1) {
                splitPoint = end;
            }
            segments.add(text.substring(start, splitPoint).trim());
            start = splitPoint;
            while (start < len && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
        }
        return segments;
    }

    private void executeTranslationWithRetry(@Nullable SettingContext settingCtx,
                                             @Nullable Language sourceLang,
                                             @NonNull Language targetLang,
                                             String sourceText,
                                             TranslationCallback<String> callback,
                                             boolean isRetry) {
        BingAuthSession session;
        try {
            session = getOrRefreshSession(isRetry, settingCtx);
        } catch (Throwable e) {
            postError(callback, resolveStr(io.github.lecret4.zreader.R.string.bing_err_auth, e.getMessage()), e);
            return;
        }

        String url = session.baseHost + "/ttranslatev3?isVertical=1&IG=" + session.ig + "&IID=" + session.iid;

        String from = (sourceLang != null && sourceLang != Language.UNKNOWN) ? sourceLang.getBingCode() : "auto-detect";
        String to = targetLang.getBingCode();

        Log.d(TAG, "发起必应请求: host=" + session.baseHost + ", len=" + sourceText.length()
                + ", isRetry=" + isRetry
                + ", preview=" + (sourceText.length() > 50 ? sourceText.substring(0, 50).replace('\n', ' ') : sourceText.replace('\n', ' ')));

        FormBody formBody = new FormBody.Builder()
                .add("fromLang", from)
                .add("text", sourceText)
                .add("to", to)
                .add("token", session.token)
                .add("key", session.key)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .post(formBody)
                .header("User-Agent", USER_AGENT)
                .header("Referer", session.baseHost + "/translator")
                .header("Accept", "*/*")
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                String errorMsg = mapIoException(e);
                Log.e(TAG, "必应网络请求失败: " + errorMsg, e);
                postError(callback, errorMsg, e);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                try (ResponseBody responseBody = response.body()) {
                    if (!response.isSuccessful()) {
                        Log.w(TAG, "必应响应 HTTP " + response.code());
                        // 若遇到 400 或 401/403 可能是 Token 过期或被服务端重置，自动刷新重试一次
                        if (!isRetry && (response.code() == 400 || response.code() == 401 || response.code() == 403)) {
                            Log.w(TAG, "必应返回 HTTP " + response.code() + "，刷新凭据并重试");
                            cachedSession = null;
                            executeTranslationWithRetry(settingCtx, sourceLang, targetLang, sourceText, callback, true);
                            return;
                        }

                        postError(callback, resolveStr(io.github.lecret4.zreader.R.string.bing_err_http, response.code()), null);
                        return;
                    }

                    if (responseBody == null) {
                        postError(callback, resolveStr(io.github.lecret4.zreader.R.string.bing_err_empty), null);
                        return;
                    }

                    String rawJson = responseBody.string();
                    Log.d(TAG, "必应返回: len=" + rawJson.length()
                            + ", preview=" + (rawJson.length() > 80 ? rawJson.substring(0, 80) : rawJson));
                    try {
                        String translated = parseBingResponse(rawJson);
                        postSuccess(callback, translated);
                    } catch (JSONException e) {
                        Log.e(TAG, "必应解析异常: " + e.getMessage() + ", rawJson=" + rawJson);
                        if (!isRetry) {
                            Log.w(TAG, "必应响应解析非预期，刷新凭据并重试");
                            cachedSession = null;
                            executeTranslationWithRetry(settingCtx, sourceLang, targetLang, sourceText, callback, true);
                        } else {
                            postError(callback, resolveStr(io.github.lecret4.zreader.R.string.bing_err_parse, e.getMessage()), e);
                        }
                    }
                }
            }
        });
    }

    public static String parseBingResponse(String rawJson) throws JSONException {
        if (rawJson == null || rawJson.trim().isEmpty()) return "";
        String trimmed = rawJson.trim();
        if (trimmed.startsWith("{")) {
            JSONObject errObj = new JSONObject(trimmed);
            int code = errObj.optInt("statusCode", 0);
            String msg = errObj.optString("errorMessage", "");
            if (code != 0 || !msg.isEmpty()) {
                String suffix = msg.isEmpty() ? "" : ", " + msg;
                throw new JSONException(resolveStr(io.github.lecret4.zreader.R.string.bing_err_status, code, suffix));
            }
        }
        JSONArray root = new JSONArray(trimmed);
        if (root.length() > 0 && !root.isNull(0)) {
            JSONObject item = root.getJSONObject(0);
            JSONArray translations = item.optJSONArray("translations");
            if (translations != null && translations.length() > 0) {
                return translations.getJSONObject(0).optString("text", "");
            }
        }
        return "";
    }

    private String mapIoException(IOException e) {
        if (e instanceof UnknownHostException) {
            return resolveStr(io.github.lecret4.zreader.R.string.bing_err_dns);
        } else if (e instanceof SocketTimeoutException) {
            return resolveStr(io.github.lecret4.zreader.R.string.bing_err_timeout);
        }
        return resolveStr(io.github.lecret4.zreader.R.string.bing_err_network, e.getMessage());
    }

    private static String resolveStr(@androidx.annotation.StringRes int resId, Object... args) {
        return io.github.lecret4.zreader.common.text.UiText.res(resId, args).resolveOrNullContext(AppServices.getAppContext());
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
                io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_bing_translation),
                io.github.lecret4.zreader.common.text.UiText.raw(msg), error);
        if (callback == null) return;
        if (mainHandler == null || Looper.myLooper() == Looper.getMainLooper()) {
            callback.onError(msg, error);
        } else {
            mainHandler.post(() -> callback.onError(msg, error));
        }
    }
}
