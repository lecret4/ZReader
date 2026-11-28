package io.github.lecret4.zreader.ao3.network;

import java.net.InetAddress;
import java.net.Inet4Address;
import okhttp3.Call;
import okhttp3.Dns;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3CommentDraft;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3CommentResult;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesDetails;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesResult;
import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.shelf.ShelfActionHelper;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.ShelfBook;

import okhttp3.FormBody;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.util.AppServices;

import okhttp3.ResponseBody;

/**
 * AO3 纯真实网络数据服务实现 (Ao3RealApiService)
 * 特性：
 * 1. 彻底移除所有本地静态 Mock 假数据，100% 直连 AO3 线上平台；
 * 2. 采用 OkHttp 注入真实桌面端 Chrome 请求头与持久化 CookieJar；
 * 3. 严格受控的速率限制（默认每秒最多 1 次请求）与 HTTP 429 全局熔断保护，杜绝请求轰炸；
 * 4. 优化国内网络连接（宽松的 10 秒连接超时，精确的异常分诊与友好指引）；
 * 5. 遇到 Cloudflare 盾时调起系统原生 WebView 执行穿盾交互，获取 cf_clearance；
 * 6. Jsoup 结构化解析真实 AO3 网页节点；
 * 7. 所有的网络交互严格由用户的明确操作触发，禁止后台隐式自发联网。
 */
public class Ao3RealApiService implements Ao3ApiService {

    private static final Pattern UNINFORMATIVE_SUGGESTION_PATTERN = Pattern.compile(
            "(?i)(?:['’`]s\\s*(?:mother|father|parents?|mom|dad|mum)|\\b(?:mother|father|parents?)\\s+of\\b)"
    );

    /**
     * 本地过滤 AO3 固定推荐的无营养占位推荐值
     */
    public static boolean isUninformativeSuggestion(String text) {
        if (text == null || text.trim().isEmpty()) return true;
        return UNINFORMATIVE_SUGGESTION_PATTERN.matcher(text).find();
    }

    public interface OnClearanceRefreshedListener {
        void onClearanceRefreshed();
    }

    private static volatile OnClearanceRefreshedListener sClearanceListener;

    public static void setOnClearanceRefreshedListener(OnClearanceRefreshedListener listener) {
        sClearanceListener = listener;
    }

    public static void notifyClearanceRefreshed() {
        if (sClearanceListener != null) {
            try {
                sClearanceListener.onClearanceRefreshed();
            } catch (Exception ignored) {}
        }
    }

    private static final String TAG = "Ao3RealApiService";
    private static final String BASE_URL = "https://archiveofourown.org";
    private static volatile String sUserAgent;

    private static volatile Ao3RealApiService sInstance;

    private final Context context;
    private final Handler mainHandler;

    private static Handler createSafeMainHandler() {
        try {
            if (Looper.getMainLooper() != null) {
                return new Handler(Looper.getMainLooper());
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void runOnMainThread(Runnable action) {
        if (mainHandler != null) {
            mainHandler.post(action);
        } else {
            action.run();
        }
    }

    public static class CloudflareChallengeException extends Exception {
        private final int code;
        private final String url;

        public CloudflareChallengeException(int code, String url) {
            super("Cloudflare challenge encountered on " + url + " (HTTP " + code + ")");
            this.code = code;
            this.url = url;
        }

        public int getCode() {
            return code;
        }

        public String getUrl() {
            return url;
        }
    }
    private static final long CSRF_CACHE_TTL_MS = 30L * 60L * 1000L;

    private static final class CachedCsrfToken {
        final String token;
        final String sessionKey;
        final long cachedAtMs;

        CachedCsrfToken(@NonNull String token, @NonNull String sessionKey, long cachedAtMs) {
            this.token = token;
            this.sessionKey = sessionKey;
            this.cachedAtMs = cachedAtMs;
        }
    }

    private static final class WorkPageFetchResult {
        final boolean validWorkPage;
        @Nullable
        final String csrfToken;
        @Nullable
        final String downloadHtmlUrl;
        final boolean requiresLogin;

        WorkPageFetchResult(boolean validWorkPage,
                            @Nullable String csrfToken,
                            @Nullable String downloadHtmlUrl,
                            boolean requiresLogin) {
            this.validWorkPage = validWorkPage;
            this.csrfToken = csrfToken;
            this.downloadHtmlUrl = downloadHtmlUrl;
            this.requiresLogin = requiresLogin;
        }
    }

    private static final class CsrfTokenResolution {
        final String token;
        final boolean fromCache;

        CsrfTokenResolution(@NonNull String token, boolean fromCache) {
            this.token = token;
            this.fromCache = fromCache;
        }
    }

    private final OkHttpClient httpClient;
    private final Ao3CookieManager cookieManager;
    private final AtomicReference<Call> activeSuggestionCall = new AtomicReference<>(null);
    private final Map<String, List<Ao3ChapterEntry>> chapterCache = new ConcurrentHashMap<>();
    private final Map<String, CachedCsrfToken> csrfTokenCache = new ConcurrentHashMap<>();
    private final Map<String, String> downloadUrlCache = new ConcurrentHashMap<>();
    private final Object kudosInFlightLock = new Object();
    @Nullable
    private String inFlightKudosWorkId = null;

    public boolean isKudosInProgress(@NonNull String workId) {
        synchronized (kudosInFlightLock) {
            return workId.equals(inFlightKudosWorkId);
        }
    }

    public boolean isAnyKudosInProgress() {
        synchronized (kudosInFlightLock) {
            return inFlightKudosWorkId != null;
        }
    }

    @Nullable
    public List<Ao3ChapterEntry> getCachedChapterList(@NonNull String workId) {
        return chapterCache.get(workId);
    }

    public static String getUserAgent(Context context) {
        if (sUserAgent == null) {
            try {
                sUserAgent = android.webkit.WebSettings.getDefaultUserAgent(context);
            } catch (Exception e) {
                sUserAgent = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36";
            }
        }
        return sUserAgent;
    }

    public static Ao3RealApiService getInstance(Context context) {
        if (sInstance == null) {
            synchronized (Ao3RealApiService.class) {
                if (sInstance == null) {
                    sInstance = (context != null)
                            ? new Ao3RealApiService(context.getApplicationContext())
                            : new Ao3RealApiService();
                }
            }
        }
        Activity act = Ao3CloudflareSolver.findActivity(context);
        if (act != null) {
            Ao3CloudflareSolver.setActivity(act);
        }
        return sInstance;
    }

    public Ao3RealApiService() {
        this.context = null;
        this.cookieManager = null;
        this.httpClient = null;
        this.mainHandler = createSafeMainHandler();
    }

    private Ao3RealApiService(Context context) {
        this.context = context;
        this.mainHandler = createSafeMainHandler();
        this.cookieManager = context != null ? Ao3CookieManager.getInstance(context) : null;

        this.httpClient = new OkHttpClient.Builder()
                .cookieJar(cookieManager)
                .connectTimeout(10, TimeUnit.SECONDS) // 设为 10 秒宽松超时，容忍弱代理
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .dns(hostname -> {
                    try {
                        List<InetAddress> list = Dns.SYSTEM.lookup(hostname);
                        List<InetAddress> v4 = new ArrayList<>();
                        List<InetAddress> v6 = new ArrayList<>();
                        for (InetAddress a : list) {
                            if (a instanceof Inet4Address) {
                                v4.add(a);
                            } else {
                                v6.add(a);
                            }
                        }
                        List<InetAddress> sorted = new ArrayList<>(v4);
                        sorted.addAll(v6);
                        return sorted.isEmpty() ? list : sorted;
                    } catch (Exception e) {
                        return Dns.SYSTEM.lookup(hostname);
                    }
                })
                .followRedirects(true)
                .followSslRedirects(true)
                .build();
    }

    @NonNull
    private static String resolveRes(@Nullable Context ctx, @StringRes int resId, @NonNull String fallback, Object... args) {
        Context effective = ctx;
        if (effective == null) {
            try {
                effective = AppServices.getAppContext();
            } catch (Throwable ignored) {}
        }
        if (effective != null) {
            return args.length == 0 ? effective.getString(resId) : effective.getString(resId, args);
        }
        return args.length == 0 ? fallback : String.format(Locale.ROOT, fallback, args);
    }

    @NonNull
    private String str(@StringRes int resId, @NonNull String fallback, Object... args) {
        return resolveRes(this.context, resId, fallback, args);
    }

    private Request.Builder newBaseRequestBuilder(String url) {
        return new Request.Builder()
                .url(url)
                .header("User-Agent", getUserAgent(context))
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "same-origin")
                .header("Referer", BASE_URL + "/");
    }

    @Nullable
    private Set<String> getInShelfWorkIds() {
        if (context == null) return null;
        try {
            return ShelfManager.getInstance(context).getInShelfAo3WorkIds();
        } catch (Exception e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_ao3_shelf_sync),
                    UiText.res(R.string.error_msg_ao3_shelf_sync_failed),
                    e);
            Log.e(TAG, "Error querying shelf books", e);
            return null;
        }
    }

    /**
     * 取消当前可能正在执行或等待的实时联想网络请求
     */
    public void cancelActiveSuggestion() {
        Call call = activeSuggestionCall.getAndSet(null);
        if (call != null && !call.isCanceled()) {
            try {
                call.cancel();
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void getSuggestions(@NonNull String query, @NonNull String category, @NonNull Callback<List<Ao3Suggestion>> callback) {
        String trimmed = query.trim();
        if (trimmed.length() < 2) {
            postSuccess(callback, Collections.emptyList());
            return;
        }

        // 每次发起新联想前，立即废弃上一条旧联想网络请求，避免无效并发与资源浪费
        cancelActiveSuggestion();

        new Thread(() -> {
            try {
                // 速率限制门禁：严格保证相邻请求间隔与熔断拦截
                Ao3RateLimiter.acquirePermit();

                if ("all".equalsIgnoreCase(category) || category.isEmpty()) {
                    List<Ao3Suggestion> charList = fetchTypeSuggestions("character", trimmed, 12);
                    List<Ao3Suggestion> relList = fetchTypeSuggestions("relationship", trimmed, 12);

                    List<Ao3Suggestion> resultList = new ArrayList<>();
                    for (int i = 0; i < charList.size() && resultList.size() < 6; i++) {
                        resultList.add(charList.get(i));
                    }
                    int relStartCount = resultList.size();
                    for (int i = 0; i < relList.size() && (resultList.size() - relStartCount) < 6; i++) {
                        resultList.add(relList.get(i));
                    }
                    postSuccess(callback, resultList);
                    return;
                }

                String targetType;
                if ("relationship".equalsIgnoreCase(category)) {
                    targetType = "relationship";
                } else if ("character".equalsIgnoreCase(category)) {
                    targetType = "character";
                } else if ("fandom".equalsIgnoreCase(category)) {
                    targetType = "fandom";
                } else {
                    targetType = "freeform";
                }
                List<Ao3Suggestion> singleList = fetchTypeSuggestions(targetType, trimmed, 12);
                postSuccess(callback, singleList);
            } catch (Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordNetworkError(
                        UiText.res(R.string.error_src_ao3_autocomplete),
                        UiText.raw(e.getMessage()),
                        e);
                Log.e(TAG, "Fatal getSuggestions error", e);
                postSuccess(callback, Collections.emptyList());
            }
        }).start();
    }

    private List<Ao3Suggestion> fetchTypeSuggestions(String t, String term, int maxLimit) {
        List<Ao3Suggestion> list = new ArrayList<>();
        if (httpClient == null) return list;

        Call call = null;
        try {
            HttpUrl parsedUrl = HttpUrl.parse(BASE_URL + "/autocomplete/" + t);
            if (parsedUrl == null) return list;
            String url = parsedUrl.newBuilder().addQueryParameter("term", term).build().toString();

            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", getUserAgent(context))
                    .header("Accept", "application/json, text/javascript, */*; q=0.01")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Sec-Fetch-Dest", "empty")
                    .header("Sec-Fetch-Mode", "cors")
                    .header("Sec-Fetch-Site", "same-origin")
                    .header("Referer", BASE_URL + "/")
                    .build();

            call = httpClient.newCall(req);
            activeSuggestionCall.set(call);

            try (Response resp = call.execute()) {
                int code = resp.code();
                ResponseBody body = resp.body();
                String jsonStr = body != null ? body.string() : "";

                if (code == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    return list;
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(code, jsonStr)) {
                    Log.w(TAG, "Autocomplete hit Cloudflare challenge (" + code + ")");
                    if (!Ao3CloudflareSolver.getInstance().isSolving()) {
                        runOnMainThread(() -> {
                            Ao3CloudflareSolver.getInstance().solve(context, BASE_URL + "/works/search", new Ao3CloudflareSolver.Callback() {
                                @Override
                                public void onSuccess() {
                                    Log.d(TAG, "Cloudflare clearance refreshed via autocomplete trigger");
                                    try {
                                        httpClient.connectionPool().evictAll();
                                    } catch (Exception ignored) {}
                                    notifyClearanceRefreshed();
                                }

                                @Override
                                public void onFailure(String reason) {
                                    Log.w(TAG, "Cloudflare clearance failed via autocomplete trigger: " + reason);
                                }
                            });
                        });
                    }
                    return list;
                }

                if (resp.isSuccessful() && !jsonStr.isEmpty()) {
                    JSONArray arr = new JSONArray(jsonStr);
                    for (int i = 0; i < arr.length() && list.size() < maxLimit; i++) {
                        JSONObject obj = arr.getJSONObject(i);
                        String name = obj.optString("name", obj.optString("id", ""));
                        if (!name.isEmpty()) {
                            if (isUninformativeSuggestion(name)) {
                                continue;
                            }
                            UiText label = mapTypeLabel(t);
                            list.add(new Ao3Suggestion(name, t, label, ""));
                        }
                    }
                }
            } finally {
                activeSuggestionCall.compareAndSet(call, null);
            }
        } catch (Exception ex) {
            if (call == null || !call.isCanceled()) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordNetworkError(
                        UiText.res(R.string.error_src_ao3_autocomplete_type, t),
                        UiText.raw(ex.getMessage()),
                        ex);
            }
            Log.w(TAG, "Error fetching suggestions for type: " + t, ex);
        }
        return list;
    }

    private static long parseRetryAfter(@Nullable Response resp) {
        if (resp == null) return 30;
        String retryAfter = resp.header("Retry-After");
        if (retryAfter != null) {
            try {
                return Math.max(5, Long.parseLong(retryAfter.trim()));
            } catch (Exception ignored) {}
        }
        return 30;
    }

    private UiText mapTypeLabel(String type) {
        switch (type.toLowerCase(Locale.ROOT)) {
            case "relationship": return UiText.res(R.string.ao3_suggest_type_relationship);
            case "character": return UiText.res(R.string.ao3_suggest_type_character);
            case "fandom": return UiText.res(R.string.ao3_suggest_type_fandom);
            case "freeform": return UiText.res(R.string.ao3_suggest_type_freeform);
            default: return UiText.res(R.string.ao3_suggest_type_default);
        }
    }

    @Override
    public void searchWorks(@NonNull Ao3FilterParams params, int page, int pageSize, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3SearchResult> callback) {
        new Thread(() -> executeSearchWorksWithRetry(params, page, pageSize, mission, callback, true)).start();
    }

    private void executeSearchWorksWithRetry(Ao3FilterParams params, int page, int pageSize, @Nullable ProgressVisualMission mission, Callback<Ao3SearchResult> callback, boolean allowSolver) {
        try {
            if (params.isDefault()) {
                postSuccess(callback, new Ao3SearchResult(Collections.emptyList(), 0, 1, 1, pageSize));
                return;
            }

            HttpUrl httpUrl = buildSearchUrl(params, page);
            String requestUrl = httpUrl.toString();
            Log.d(TAG, "Executing AO3 real search: " + requestUrl);

            int from = (page - 1) * 20;
            int to = page * 20;

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_request_sent));
                mission.stepTimed(UiText.res(R.string.ao3_api_step_waiting_response));
            }

            // 速率限制与熔断保护
            try {
                Ao3RateLimiter.acquirePermit();
            } catch (Ao3RateLimiter.Ao3RateLimitException rle) {
                if (mission != null) {
                    mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page), UiText.raw(rle.getMessage()));
                }
                postError(callback, rle);
                return;
            }

            Request request = newBaseRequestBuilder(requestUrl).build();

            try (Response response = httpClient.newCall(request).execute()) {
                int code = response.code();
                ResponseBody body = response.body();
                String html = body != null ? body.string() : "";

                // 检查 429 频率限制
                if (code == 429) {
                    long cooldown = parseRetryAfter(response);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    String errMsg = str(R.string.ao3_err_http_429_cooldown,
                            "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown);
                    if (mission != null) {
                        mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page), UiText.raw(errMsg));
                    }
                    postError(callback, new IOException(errMsg));
                    return;
                }

                // 检查是否遭遇 Cloudflare 拦截
                if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                    Log.w(TAG, "Search works hit Cloudflare challenge (Code " + code + ")");
                    if (mission != null) {
                        mission.step(UiText.res(R.string.ao3_api_step_cf_intercepted), false, ProgressVisualMission.StepState.WARNING);
                    }
                    if (allowSolver) {
                        runOnMainThread(() -> {
                            Ao3CloudflareSolver.getInstance().solve(context, requestUrl, new Ao3CloudflareSolver.Callback() {
                                @Override
                                public void onSuccess() {
                                    if (mission != null) {
                                        mission.step(UiText.res(R.string.ao3_api_step_cf_passed));
                                    }
                                    try {
                                        httpClient.connectionPool().evictAll();
                                    } catch (Exception ignored) {}
                                    notifyClearanceRefreshed();
                                    new Thread(() -> executeSearchWorksWithRetry(params, page, pageSize, mission, callback, false)).start();
                                }

                                @Override
                                public void onFailure(String reason) {
                                    if (Ao3CloudflareSolver.REASON_MAINTENANCE.equals(reason)) {
                                        if (mission != null) {
                                            mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page),
                                                    UiText.res(R.string.ao3_err_maintenance_short));
                                        }
                                        postError(callback, new IOException(str(R.string.ao3_err_maintenance,
                                                "AO3 is currently down for maintenance. Please try again later.")));
                                    } else {
                                        if (mission != null) {
                                            mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page),
                                                    UiText.res(R.string.ao3_api_err_cf_cancelled, reason));
                                        }
                                        postError(callback, new IOException(str(R.string.ao3_api_err_cf_cancelled,
                                                "Cloudflare verification failed or cancelled: %s", reason)));
                                    }
                                }
                            });
                        });
                        return;
                    } else {
                        String errMsg = str(R.string.ao3_api_err_cf_http,
                                "Failed to pass AO3 Cloudflare security check (HTTP %d)", code);
                        if (mission != null) {
                            mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page), UiText.raw(errMsg));
                        }
                        postError(callback, new IOException(errMsg));
                        return;
                    }
                }

                if (!response.isSuccessful() || html.isEmpty()) {
                    Log.w(TAG, "AO3 search unsuccessful response: code=" + code);
                    String classifiedMsg = Ao3NetworkErrorClassifier.classifyHttpStatus(code, html);
                    if (mission != null) {
                        mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page), UiText.raw(classifiedMsg));
                    }
                    postError(callback, new IOException(classifiedMsg));
                    return;
                }

                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_response_ok, code));
                }

                Ao3SearchResult result = parseWorksHtml(html, page, pageSize);
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_parsed_works, from, to));
                }
                postSuccess(callback, result);
            }
        } catch (Exception e) {
            Log.e(TAG, "Search works network error", e);
            String classifiedMsg = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_progress_page_load_failed, page), UiText.raw(classifiedMsg));
            }
            postError(callback, new IOException(classifiedMsg, e));
        }
    }

    private static void safeLogD(String tag, String msg) {
        try {
            Log.d(tag, msg);
        } catch (Throwable ignored) {}
    }

    public Ao3SearchResult parseWorksHtml(String html, int requestedPage, int requestedPageSize) {
        return parseWorksHtml(html, requestedPage, requestedPageSize, getInShelfWorkIds());
    }

    @NonNull
    public static List<Ao3WorkItem> parseWorkBlurbList(@Nullable Elements blurbs, @Nullable Set<String> inShelfIds) {
        List<Ao3WorkItem> works = new ArrayList<>();
        if (blurbs == null) return works;
        for (Element blurb : blurbs) {
            try {
                String rawId = blurb.id().replace("work_", "").trim();
                if (rawId.isEmpty()) {
                    Matcher m = Pattern.compile("work-(\\d+)").matcher(blurb.className());
                    if (m.find()) rawId = m.group(1);
                }
                final String workId = rawId.isEmpty() ? "work_" + System.currentTimeMillis() : rawId;

                Element heading = blurb.selectFirst("h4.heading");
                Element titleA = heading != null ? heading.selectFirst("a[href*=/works/]") : null;
                String title = titleA != null ? titleA.text() : resolveRes(null, R.string.ao3_api_unknown_title, "Unknown Title");

                Element authorA = heading != null ? heading.selectFirst("a[rel=author]") : null;
                String author = authorA != null ? authorA.text() : resolveRes(null, R.string.ao3_comment_anonymous_author, "Anonymous");
                boolean isRestricted = hasRestrictedMarker(heading)
                        || hasRestrictedMarker(blurb.selectFirst(".header.module, div.header"));

                List<String> fandoms = new ArrayList<>();
                Elements fandomLinks = blurb.select("h5.fandoms.heading a");
                for (Element fa : fandomLinks) {
                    fandoms.add(fa.text());
                }

                Ao3Rating rating = Ao3Rating.NOT_RATED;
                Element ratingSpan = blurb.selectFirst("ul.required-tags span[class*=rating-]");
                if (ratingSpan != null) {
                    String rTitle = ratingSpan.attr("title").toLowerCase(Locale.ROOT);
                    String cls = ratingSpan.className();
                    if (rTitle.contains("general") || cls.contains("rating-general")) rating = Ao3Rating.GENERAL;
                    else if (rTitle.contains("teen") || cls.contains("rating-teen")) rating = Ao3Rating.TEEN;
                    else if (rTitle.contains("mature") || cls.contains("rating-mature")) rating = Ao3Rating.MATURE;
                    else if (rTitle.contains("explicit") || cls.contains("rating-explicit")) rating = Ao3Rating.EXPLICIT;
                    else if (rTitle.contains("not rated") || cls.contains("rating-notrated")) rating = Ao3Rating.NOT_RATED;
                }

                Ao3WorkItem.WarningType warning = Ao3WorkItem.WarningType.NONE;
                Element warningSpan = blurb.selectFirst("ul.required-tags span[class*=warnings-]");
                if (warningSpan != null) {
                    String cls = warningSpan.className();
                    String wTitle = warningSpan.attr("title").toLowerCase(Locale.US);
                    if (cls.contains("warnings-yes") || (wTitle.contains("warning") && !wTitle.contains("no archive") && !wTitle.contains("chose not"))) {
                        warning = Ao3WorkItem.WarningType.APPLIED;
                    } else if (cls.contains("warnings-choosenot") || cls.contains("choosenot") || wTitle.contains("chose not")) {
                        warning = Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE;
                    } else {
                        warning = Ao3WorkItem.WarningType.NONE;
                    }
                }

                String category = "Gen";
                Element categorySpan = blurb.selectFirst("ul.required-tags span[class*=category]");
                if (categorySpan != null) {
                    String cTitle = categorySpan.attr("title").trim();
                    if (cTitle.contains("M/M")) category = "M/M";
                    else if (cTitle.contains("F/M")) category = "F/M";
                    else if (cTitle.contains("F/F")) category = "F/F";
                    else if (cTitle.contains("Multi")) category = "Multi";
                    else if (cTitle.contains("Other")) category = "Other";
                    else if (cTitle.contains("Gen")) category = "Gen";
                    else {
                        String cls = categorySpan.className();
                        if (cls.contains("category-slash") || cls.contains("category-m-m")) category = "M/M";
                        else if (cls.contains("category-het") || cls.contains("category-f-m")) category = "F/M";
                        else if (cls.contains("category-femslash") || cls.contains("category-f-f")) category = "F/F";
                        else if (cls.contains("category-multi")) category = "Multi";
                        else if (cls.contains("category-other")) category = "Other";
                        else if (cls.contains("category-gen")) category = "Gen";
                        else if (!cTitle.isEmpty()) category = cTitle;
                    }
                }

                boolean isCompleted = false;
                Element completeSpan = blurb.selectFirst("ul.required-tags span[class*=complete-]");
                if (completeSpan != null) {
                    isCompleted = completeSpan.className().contains("complete-yes");
                }

                Element dateElem = blurb.selectFirst("p.datetime");
                String updatedDate = dateElem != null ? dateElem.text().trim() : "";

                List<Ao3Tag> tags = new ArrayList<>();
                for (Element warn : blurb.select("ul.tags.commas li.warnings a")) {
                    tags.add(new Ao3Tag(warn.text(), Ao3Tag.Type.WARNING));
                }
                for (Element rel : blurb.select("ul.tags.commas li.relationships a")) {
                    tags.add(new Ao3Tag(rel.text(), Ao3Tag.Type.RELATIONSHIP));
                }
                for (Element cha : blurb.select("ul.tags.commas li.characters a")) {
                    tags.add(new Ao3Tag(cha.text(), Ao3Tag.Type.CHARACTER));
                }
                for (Element ff : blurb.select("ul.tags.commas li.freeforms a")) {
                    tags.add(new Ao3Tag(ff.text(), Ao3Tag.Type.FREEFORM));
                }

                if (warning == Ao3WorkItem.WarningType.NONE) {
                    for (Ao3Tag tag : tags) {
                        if (tag.getType() == Ao3Tag.Type.WARNING) {
                            String name = tag.getName();
                            if (name != null) {
                                String lower = name.toLowerCase(Locale.US);
                                if (lower.contains("chose not to use") || lower.contains("choose not to use")) {
                                    warning = Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE;
                                    break;
                                } else if (!lower.contains("no archive warnings apply")) {
                                    warning = Ao3WorkItem.WarningType.APPLIED;
                                }
                            }
                        }
                    }
                }

                Element summaryElem = blurb.selectFirst("blockquote.userstuff.summary, blockquote.summary, div.userstuff.summary, div.summary, blockquote.userstuff, .summary");
                String summary = parseSummaryElement(summaryElem);

                Element langElem = blurb.selectFirst("dd.language");
                String language = langElem != null ? langElem.text().trim() : "English";
                if (language.isEmpty()) language = "English";

                long words = 0;
                Element wordsElem = blurb.selectFirst("dd.words");
                if (wordsElem != null) {
                    try {
                        words = Long.parseLong(wordsElem.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }

                long comments = 0;
                Element commentsElem = blurb.selectFirst("dd.comments");
                if (commentsElem != null) {
                    try {
                        comments = Long.parseLong(commentsElem.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }

                long kudos = 0;
                Element kudosElem = blurb.selectFirst("dd.kudos");
                if (kudosElem != null) {
                    try {
                        kudos = Long.parseLong(kudosElem.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }

                long bookmarks = 0;
                Element bookmarksElem = blurb.selectFirst("dd.bookmarks");
                if (bookmarksElem != null) {
                    try {
                        bookmarks = Long.parseLong(bookmarksElem.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }

                long hits = 0;
                Element hitsElem = blurb.selectFirst("dd.hits");
                if (hitsElem != null) {
                    try {
                        hits = Long.parseLong(hitsElem.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }

                String chapterProgress = isCompleted ? "1/1" : "1/?";
                Element chaptersElem = blurb.selectFirst("dd.chapters");
                if (chaptersElem != null) {
                    chapterProgress = chaptersElem.text().trim();
                }
                String progressBadge = isCompleted ? "✔" : "...";

                List<Ao3SeriesInfo> seriesList = new ArrayList<>();
                Elements seriesLis = blurb.select("ul.series li");
                for (Element sli : seriesLis) {
                    Element a = sli.selectFirst("a[href*=/series/]");
                    if (a != null) {
                        String sTitle = a.text().trim();
                        String href = a.attr("href");
                        String sId = "";
                        Matcher sm = Pattern.compile("/series/(\\d+)").matcher(href);
                        if (sm.find()) {
                            sId = sm.group(1);
                        }
                        int part = 1;
                        Element strong = sli.selectFirst("strong");
                        if (strong != null) {
                            try {
                                part = Integer.parseInt(strong.text().trim());
                            } catch (Exception ignored) {}
                        } else {
                            Matcher partMatcher = Pattern.compile("Part\\s+(\\d+)\\s+of", Pattern.CASE_INSENSITIVE).matcher(sli.text());
                            if (partMatcher.find()) {
                                try {
                                    part = Integer.parseInt(partMatcher.group(1));
                                } catch (Exception ignored) {}
                            }
                        }
                        if (!sId.isEmpty() && !sTitle.isEmpty()) {
                            seriesList.add(new Ao3SeriesInfo(sId, sTitle, part));
                        }
                    }
                }

                boolean inShelf = false;
                if (inShelfIds != null) {
                    synchronized (inShelfIds) {
                        inShelf = inShelfIds.contains(workId);
                    }
                }

                Ao3WorkItem item = new Ao3WorkItem(
                        workId,
                        title,
                        author,
                        updatedDate,
                        fandoms,
                        tags,
                        summary,
                        language,
                        words,
                        chapterProgress,
                        comments,
                        kudos,
                        bookmarks,
                        hits,
                        isCompleted,
                        rating,
                        warning,
                        category,
                        progressBadge,
                        seriesList,
                        isRestricted
                );
                item.setInShelf(inShelf);
                works.add(item);
            } catch (Exception ex) {
                Log.w(TAG, "Error parsing work blurb", ex);
            }
        }
        return works;
    }

    private static boolean hasRestrictedMarker(@Nullable Element container) {
        if (container == null) {
            return false;
        }
        for (Element img : container.select("img")) {
            String src = img.attr("src").toLowerCase(Locale.ROOT);
            String title = img.attr("title").toLowerCase(Locale.ROOT);
            String alt = img.attr("alt").toLowerCase(Locale.ROOT);
            if (src.contains("lockblue") || title.contains("restricted") || alt.contains("restricted")) {
                return true;
            }
        }
        return false;
    }

    public static Ao3SearchResult parseWorksHtml(String html, int requestedPage, int requestedPageSize, @Nullable Set<String> inShelfIds) {
        Document doc = Jsoup.parse(html, BASE_URL);
        Elements blurbs = doc.select("li.work.blurb");

        safeLogD(TAG, "-------------------- [AO3 PARSE START] --------------------");
        safeLogD(TAG, "[AO3_PARSE] Parsing requestedPage=" + requestedPage + ", requestedPageSize=" + requestedPageSize);
        safeLogD(TAG, "[AO3_PARSE] Found blurbs count: " + blurbs.size());

        List<Ao3WorkItem> works = parseWorkBlurbList(blurbs, inShelfIds);

        int currentPage = requestedPage;
        int totalPages = 1;
        int totalCount = works.size();

        Element paginationOl = doc.selectFirst("ol.pagination");
        if (paginationOl != null) {
            safeLogD(TAG, "[AO3_PARSE] Pagination outerHtml: " + paginationOl.outerHtml());
            Element currentSpan = paginationOl.selectFirst("li span.current");
            if (currentSpan != null) {
                try {
                    currentPage = Integer.parseInt(currentSpan.text().trim());
                    safeLogD(TAG, "[AO3_PARSE] Pagination currentSpan parsed currentPage=" + currentPage);
                } catch (Exception ignored) {}
            }

            for (Element a : paginationOl.select("li a")) {
                String href = a.attr("href");
                safeLogD(TAG, "[AO3_PARSE] Pagination link: text=\"" + a.text() + "\" href=\"" + href + "\"");
                Matcher m = Pattern.compile("[?&]page=(\\d+)").matcher(href);
                if (m.find()) {
                    try {
                        int p = Integer.parseInt(m.group(1));
                        if (p > totalPages) totalPages = p;
                    } catch (Exception ignored) {}
                }
            }
            if (currentPage > totalPages) {
                totalPages = currentPage;
            }
        } else {
            safeLogD(TAG, "[AO3_PARSE] No ol.pagination found in HTML");
        }

        boolean foundTotalCount = false;
        Elements countCandidates = doc.select("#main h3.heading, #main h2.heading, #main h2, #main h3, #main p, h2, h3, p.count, .heading");
        safeLogD(TAG, "[AO3_PARSE] Found " + countCandidates.size() + " heading/count candidate elements");
        for (int i = 0; i < countCandidates.size(); i++) {
            Element elem = countCandidates.get(i);
            String text = elem.text();
            safeLogD(TAG, "[AO3_PARSE] Candidate [" + i + "] <" + elem.tagName() + " class=\"" + elem.className() + "\">: text=\"" + text + "\"");
            if (text == null || text.isEmpty()) continue;

            Matcher m0 = Pattern.compile("([0-9,]+)\\s+Found\\b", Pattern.CASE_INSENSITIVE).matcher(text);
            if (m0.find()) {
                try {
                    totalCount = Integer.parseInt(m0.group(1).replace(",", "").trim());
                    foundTotalCount = true;
                    safeLogD(TAG, "[AO3_PARSE] Total count matched rule 0 (... Found): " + totalCount);
                    break;
                } catch (Exception ignored) {}
            }

            Matcher m1 = Pattern.compile("of\\s+([0-9,]+)\\s+Works", Pattern.CASE_INSENSITIVE).matcher(text);
            if (m1.find()) {
                try {
                    totalCount = Integer.parseInt(m1.group(1).replace(",", "").trim());
                    foundTotalCount = true;
                    safeLogD(TAG, "[AO3_PARSE] Total count matched rule 1 (of ... Works): " + totalCount);
                    break;
                } catch (Exception ignored) {}
            }

            Matcher m2 = Pattern.compile("([0-9,]+)\\s+Works\\s+found", Pattern.CASE_INSENSITIVE).matcher(text);
            if (m2.find()) {
                try {
                    totalCount = Integer.parseInt(m2.group(1).replace(",", "").trim());
                    foundTotalCount = true;
                    safeLogD(TAG, "[AO3_PARSE] Total count matched rule 2 (... Works found): " + totalCount);
                    break;
                } catch (Exception ignored) {}
            }

            Matcher m3 = Pattern.compile("found\\s+([0-9,]+)\\s+works", Pattern.CASE_INSENSITIVE).matcher(text);
            if (m3.find()) {
                try {
                    totalCount = Integer.parseInt(m3.group(1).replace(",", "").trim());
                    foundTotalCount = true;
                    safeLogD(TAG, "[AO3_PARSE] Total count matched rule 3 (found ... works): " + totalCount);
                    break;
                } catch (Exception ignored) {}
            }

            Matcher m4 = Pattern.compile("^\\s*([0-9,]+)\\s+Works\\b", Pattern.CASE_INSENSITIVE).matcher(text);
            if (m4.find()) {
                try {
                    totalCount = Integer.parseInt(m4.group(1).replace(",", "").trim());
                    foundTotalCount = true;
                    safeLogD(TAG, "[AO3_PARSE] Total count matched rule 4 (^... Works): " + totalCount);
                    break;
                } catch (Exception ignored) {}
            }
        }

        if (!foundTotalCount && totalPages > 1) {
            totalCount = totalPages * 20;
            safeLogD(TAG, "[AO3_PARSE] Total count NOT found in text, fell back to totalPages * 20 = " + totalCount);
        }

        if (totalCount > 0) {
            int calcPages = (int) Math.ceil((double) totalCount / 20.0);
            if (calcPages > totalPages || totalPages <= 1) {
                totalPages = calcPages;
                safeLogD(TAG, "[AO3_PARSE] Calibrated totalPages to " + totalPages + " based on totalCount " + totalCount);
            }
        }

        safeLogD(TAG, "[AO3_PARSE] Parse Summary: foundTotalCount=" + foundTotalCount
                + ", totalCount=" + totalCount
                + ", currentPage=" + currentPage
                + ", totalPages=" + totalPages
                + ", parsedWorks=" + works.size());
        safeLogD(TAG, "-------------------- [AO3 PARSE END] --------------------");

        return new Ao3SearchResult(works, totalCount, currentPage, Math.max(1, totalPages), requestedPageSize);
    }

    public Ao3SeriesResult parseSeriesHtml(String html, String seriesId, int requestedPage) {
        return parseSeriesHtml(html, seriesId, requestedPage, getInShelfWorkIds());
    }

    public static Ao3SeriesResult parseSeriesHtml(String html, String seriesId, int requestedPage, @Nullable Set<String> inShelfIds) {
        Document doc = Jsoup.parse(html, BASE_URL);

        // Title
        String title = "";
        Element titleElem = doc.selectFirst(".series-header h2.heading, .series-header h2, #main h2.heading, h2.heading");
        if (titleElem != null) {
            title = titleElem.text().trim();
        }

        // Author
        String author = "";
        Element authorElem = doc.selectFirst(".series-header .byline a[rel=author], .series-header a[rel=author], #main .byline a[rel=author], a[rel=author]");
        if (authorElem != null) {
            author = authorElem.text().trim();
        } else {
            Element bylineElem = doc.selectFirst(".series-header .byline, #main .byline");
            if (bylineElem != null) {
                author = bylineElem.text().replace("by", "").replace("By", "").trim();
            }
        }
        if (author.isEmpty()) {
            author = resolveRes(null, R.string.ao3_comment_anonymous_author, "Anonymous");
        }

        String begunDate = "";
        String updatedDate = "";
        String description = "";
        String notes = "";
        long wordsCount = 0;
        int worksCount = 0;
        boolean isCompleted = false;
        long bookmarksCount = 0;

        Element metaDl = doc.selectFirst("dl.series.meta, dl.meta, .series-header dl");
        if (metaDl != null) {
            Elements dts = metaDl.select("dt");
            for (Element dt : dts) {
                String dtText = dt.text().trim().toLowerCase(Locale.ROOT);
                Element dd = dt.nextElementSibling();
                if (dd == null || !dd.tagName().equalsIgnoreCase("dd")) continue;

                if (dtText.contains("begun")) {
                    begunDate = dd.text().trim();
                } else if (dtText.contains("updated")) {
                    updatedDate = dd.text().trim();
                } else if (dtText.contains("description")) {
                    description = parseSummaryElement(dd);
                } else if (dtText.contains("notes")) {
                    notes = parseSummaryElement(dd);
                } else if (dtText.contains("words")) {
                    try {
                        wordsCount = Long.parseLong(dd.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                } else if (dtText.contains("works")) {
                    try {
                        worksCount = Integer.parseInt(dd.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                } else if (dtText.contains("complete")) {
                    String val = dd.text().trim().toLowerCase(Locale.ROOT);
                    isCompleted = "yes".equalsIgnoreCase(val) || val.contains("yes");
                } else if (dtText.contains("bookmarks")) {
                    try {
                        bookmarksCount = Long.parseLong(dd.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }
            }

            Element statsDl = metaDl.selectFirst("dl.stats");
            if (statsDl != null) {
                for (Element dt : statsDl.select("dt")) {
                    String dtText = dt.text().trim().toLowerCase(Locale.ROOT);
                    Element dd = dt.nextElementSibling();
                    if (dd == null || !dd.tagName().equalsIgnoreCase("dd")) continue;
                    if (dtText.contains("words") && wordsCount == 0) {
                        try { wordsCount = Long.parseLong(dd.text().replace(",", "").trim()); } catch (Exception ignored) {}
                    } else if (dtText.contains("works") && worksCount == 0) {
                        try { worksCount = Integer.parseInt(dd.text().replace(",", "").trim()); } catch (Exception ignored) {}
                    } else if (dtText.contains("complete")) {
                        String val = dd.text().trim().toLowerCase(Locale.ROOT);
                        isCompleted = "yes".equalsIgnoreCase(val) || val.contains("yes");
                    } else if (dtText.contains("bookmarks") && bookmarksCount == 0) {
                        try { bookmarksCount = Long.parseLong(dd.text().replace(",", "").trim()); } catch (Exception ignored) {}
                    }
                }
            }
        }

        if (updatedDate.isEmpty() && !begunDate.isEmpty()) {
            updatedDate = begunDate;
        }

        Elements blurbs = doc.select("li.work.blurb");
        List<Ao3WorkItem> works = parseWorkBlurbList(blurbs, inShelfIds);
        if (worksCount == 0) {
            worksCount = works.size();
        }

        int currentPage = requestedPage;
        int totalPages = 1;
        Element paginationOl = doc.selectFirst("ol.pagination");
        if (paginationOl != null) {
            Element currentSpan = paginationOl.selectFirst("li span.current");
            if (currentSpan != null) {
                try { currentPage = Integer.parseInt(currentSpan.text().trim()); } catch (Exception ignored) {}
            }
            for (Element a : paginationOl.select("li a")) {
                String href = a.attr("href");
                Matcher m = Pattern.compile("[?&]page=(\\d+)").matcher(href);
                if (m.find()) {
                    try {
                        int p = Integer.parseInt(m.group(1));
                        if (p > totalPages) totalPages = p;
                    } catch (Exception ignored) {}
                }
            }
            if (currentPage > totalPages) {
                totalPages = currentPage;
            }
        } else if (worksCount > 20) {
            totalPages = (int) Math.ceil((double) worksCount / 20.0);
        }

        Ao3SeriesDetails details = new Ao3SeriesDetails(
                seriesId,
                title,
                author,
                description,
                notes,
                begunDate,
                updatedDate,
                wordsCount,
                worksCount,
                isCompleted,
                bookmarksCount
        );

        return new Ao3SeriesResult(details, works, Math.max(1, currentPage), Math.max(1, totalPages), worksCount);
    }

    @NonNull
    public static HttpUrl buildSearchUrl(@NonNull Ao3FilterParams params, int page) {
        HttpUrl.Builder urlBuilder = HttpUrl.parse(BASE_URL + "/works/search").newBuilder();

        // 1. any field
        if (!params.getKeyword().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[query]", params.getKeyword());
        }

        // 2. title
        if (!params.getTitle().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[title]", params.getTitle());
        }

        // 3. creator
        if (!params.getCreator().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[creators]", params.getCreator());
        }

        // 4. date
        if (!params.getDate().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[revised_at]", params.getDate());
        }

        // 5. completion status
        if (params.getCompletion() == Ao3FilterParams.CompletionFilter.COMPLETED_ONLY) {
            urlBuilder.addQueryParameter("work_search[complete]", "T");
        } else if (params.getCompletion() == Ao3FilterParams.CompletionFilter.IN_PROGRESS) {
            urlBuilder.addQueryParameter("work_search[complete]", "F");
        }

        // 6. crossovers
        if (params.getCrossover() == Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS) {
            urlBuilder.addQueryParameter("work_search[crossover]", "F");
        } else if (params.getCrossover() == Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS) {
            urlBuilder.addQueryParameter("work_search[crossover]", "T");
        }

        // 7. single chapter
        if (params.getSingleChapter() == Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY) {
            urlBuilder.addQueryParameter("work_search[single_chapter]", "1");
        }

        // 8. word count
        String wordRule = buildWordParam(params);
        if (!wordRule.isEmpty()) {
            urlBuilder.addQueryParameter("work_search[word_count]", wordRule);
        }

        // 9. language
        if (!params.getLanguage().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[language_id]", params.getLanguage());
        }

        // 10. fandoms
        if (!params.getFandom().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[fandom_names]", params.getFandom());
        }

        // 11. rating
        if (!params.getRatings().isEmpty()) {
            List<String> rIds = new ArrayList<>();
            for (Ao3Rating rating : params.getRatings()) {
                String ratingId = mapRatingToId(rating);
                if (ratingId != null) {
                    rIds.add(ratingId);
                }
            }
            if (!rIds.isEmpty()) {
                if (rIds.size() == 1) {
                    urlBuilder.addQueryParameter("work_search[rating_ids]", rIds.get(0));
                } else {
                    for (String rId : rIds) {
                        urlBuilder.addQueryParameter("work_search[rating_ids][]", rId);
                    }
                }
            }
        }

        // 12. warnings
        if (!params.getWarnings().isEmpty()) {
            List<String> wIds = new ArrayList<>();
            for (Ao3Warning warning : params.getWarnings()) {
                wIds.add(warning.getId());
            }
            if (!wIds.isEmpty()) {
                if (wIds.size() == 1) {
                    urlBuilder.addQueryParameter("work_search[archive_warning_ids]", wIds.get(0));
                } else {
                    for (String wId : wIds) {
                        urlBuilder.addQueryParameter("work_search[archive_warning_ids][]", wId);
                    }
                }
            }
        }

        // 13. categories
        if (!params.getCategories().isEmpty()) {
            for (String cat : params.getCategories()) {
                String catId = mapCategoryToId(cat);
                if (catId != null) {
                    urlBuilder.addQueryParameter("work_search[category_ids][]", catId);
                }
            }
        }

        // 14. characters
        if (!params.getCharacter().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[character_names]", params.getCharacter());
        }

        // 15. relationships
        if (!params.getRelationship().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[relationship_names]", params.getRelationship());
        }

        // 16. additional tags
        if (!params.getAdditionalTags().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[freeform_names]", params.getAdditionalTags());
        }

        // 17. hits
        if (!params.getHits().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[hits]", params.getHits());
        }

        // 18. kudos
        if (!params.getKudos().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[kudos_count]", params.getKudos());
        }

        // 19. comments
        if (!params.getComments().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[comments_count]", params.getComments());
        }

        // 20. bookmarks
        if (!params.getBookmarks().isEmpty()) {
            urlBuilder.addQueryParameter("work_search[bookmarks_count]", params.getBookmarks());
        }

        // 21. sort by
        urlBuilder.addQueryParameter("work_search[sort_column]", mapSortColumn(params.getSortOrder()));

        // 22. sort direction
        urlBuilder.addQueryParameter("work_search[sort_direction]", params.getSortDirection().getCode());

        urlBuilder.addQueryParameter("page", String.valueOf(page));
        urlBuilder.addQueryParameter("view_adult", "true");
        urlBuilder.addQueryParameter("commit", "Search");

        return urlBuilder.build();
    }

    public static String mapRatingToId(Ao3Rating rating) {
        switch (rating) {
            case GENERAL: return "10";
            case TEEN: return "11";
            case MATURE: return "12";
            case EXPLICIT: return "13";
            case NOT_RATED: return "9";
            default: return null;
        }
    }

    public static String mapCategoryToId(String category) {
        switch (category.toUpperCase(Locale.ROOT)) {
            case "GEN": return "21";
            case "F/M": return "22";
            case "M/M": return "23";
            case "OTHER": return "24";
            case "F/F": return "116";
            case "MULTI": return "2246";
            default: return null;
        }
    }

    public static String mapSortColumn(Ao3FilterParams.SortOrder order) {
        if (order != null && order.getColumn() != null) {
            return order.getColumn();
        }
        return "revised_at";
    }

    public static String buildWordParam(Ao3FilterParams params) {
        switch (params.getWordMode()) {
            case GT_1000: return ">1000";
            case GT_5000: return ">5000";
            case GT_10000: return ">10000";
            case GT_20000: return ">20000";
            case GT_50000: return ">50000";
            case CUSTOM: return params.getCustomWordRule().trim();
            case ALL:
            default:
                return "";
        }
    }

    @Override
    public void downloadWork(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Callback<File> callback) {
        new Thread(() -> executeDownloadWithRetry(work, false, null, null, mission, callback, true)).start();
    }

    @Override
    public void downloadWorkUpdate(@NonNull Ao3WorkItem work,
                                   @Nullable File targetFile,
                                   @Nullable String preferredDownloadUrl,
                                   @Nullable ProgressVisualMission mission,
                                   @NonNull Callback<File> callback) {
        new Thread(() -> executeDownloadWithRetry(work, true, targetFile, preferredDownloadUrl, mission, callback, true)).start();
    }

    @Override
    public void checkWorkUpdate(@NonNull String workId, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3WorkRemoteSnapshot> callback) {
        String cleanId = workId != null ? workId.trim() : "";
        if (cleanId.isEmpty()) {
            postError(callback, new IllegalArgumentException(str(R.string.ao3_api_err_invalid_work_id, "Invalid work ID")));
            return;
        }
        new Thread(() -> executeCheckWorkUpdateWithRetry(cleanId, mission, callback, true), "Ao3UpdateCheck-" + cleanId).start();
    }

    private void executeCheckWorkUpdateWithRetry(@NonNull String workId,
                                                  @Nullable ProgressVisualMission mission,
                                                  @NonNull Callback<Ao3WorkRemoteSnapshot> callback,
                                                  boolean allowSolver) {
        try {
            if (httpClient == null) {
                throw new IllegalStateException("HttpClient is null");
            }
            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_checking_work), true);
            }
            Ao3RateLimiter.acquirePermit();

            String url = BASE_URL + "/works/" + workId + "?view_adult=true";
            Request req = newBaseRequestBuilder(url).build();

            try (Response resp = httpClient.newCall(req).execute()) {
                int code = resp.code();
                String html = resp.body() != null ? resp.body().string() : "";
                String finalPath = resp.request().url().encodedPath();

                if (code == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    throw new Ao3RateLimiter.Ao3RateLimitException(
                            str(R.string.ao3_err_http_429_cooldown,
                                    "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown),
                            cooldown);
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                    if (allowSolver) {
                        if (mission != null) {
                            mission.step(UiText.res(R.string.ao3_api_step_cf_intercepted), false, ProgressVisualMission.StepState.WARNING);
                        }
                        runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, url, new Ao3CloudflareSolver.Callback() {
                            @Override
                            public void onSuccess() {
                                try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                new Thread(() -> executeCheckWorkUpdateWithRetry(workId, mission, callback, false), "Ao3UpdateCheckRetry-" + workId).start();
                            }

                            @Override
                            public void onFailure(String reason) {
                                IOException ex = Ao3CloudflareSolver.REASON_MAINTENANCE.equals(reason)
                                        ? new IOException(str(R.string.ao3_api_err_maintenance_check,
                                                "AO3 is currently down for maintenance and cannot check for updates"))
                                        : new IOException(str(R.string.ao3_api_err_verify_failed_reason,
                                                "Security verification failed: %s", reason));
                                if (mission != null) {
                                    mission.error(UiText.res(R.string.ao3_update_check_failed_title), UiText.raw(ex.getMessage()));
                                }
                                postError(callback, ex);
                            }
                        }));
                        return;
                    }
                    throw new IOException(str(R.string.ao3_api_err_cf_http,
                            "Failed to pass AO3 Cloudflare security check (HTTP %d)", code));
                }

                if (finalPath != null && finalPath.contains("/users/login")) {
                    throw new IOException(str(R.string.ao3_parse_err_login_required_update,
                            "Login required on AO3 to check updates for this work"));
                }

                if (!resp.isSuccessful()) {
                    if (!html.isEmpty()) {
                        Document errDoc = Jsoup.parse(html, BASE_URL);
                        Ao3WorkPageParser.parseWorkPage(errDoc, html, finalPath, workId);
                    }
                    throw new IOException(Ao3NetworkErrorClassifier.classifyHttpStatus(code, html));
                }

                if (html.isEmpty()) {
                    throw new IOException(str(R.string.ao3_api_err_empty_page, "AO3 returned an empty page. Please try again later."));
                }

                Document doc = Jsoup.parse(html, BASE_URL);
                if (context != null) {
                    Ao3SessionManager.getInstance(context).updateUserFromHtml(doc);
                }
                String csrfToken = extractCsrfToken(doc);
                if (isValidWorkPageDocument(doc) && csrfToken != null) {
                    cacheCsrfToken(workId, csrfToken);
                }

                Ao3WorkRemoteSnapshot snapshot = Ao3WorkPageParser.parseWorkPage(doc, html, finalPath, workId);
                if (!snapshot.getDownloadHtmlUrl().isEmpty()) {
                    downloadUrlCache.put(workId, snapshot.getDownloadHtmlUrl());
                }
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_work_info_parsed), false);
                }
                postSuccess(callback, snapshot);
            }
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_update_check_failed_title), UiText.raw(classified));
            }
            Log.e(TAG, "Error checking work update for " + workId, e);
            postError(callback, new IOException(classified, e));
        }
    }

    @Override
    public void downloadWorkToShelf(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Callback<Boolean> callback) {
        downloadWorkToShelf(work, null, mission, callback);
    }

    @Override
    public void downloadWorkToShelf(@NonNull Ao3WorkItem work,
                                    @Nullable String targetShelfId,
                                    @Nullable ProgressVisualMission mission,
                                    @NonNull Callback<Boolean> callback) {
        ShelfManager shelfManager = ShelfManager.getInstance(context);
        if (shelfManager.isAo3WorkInShelf(work.getId())) {
            work.setInShelf(true);
            if (mission != null) {
                mission.end(UiText.res(R.string.ao3_action_in_shelf));
            }
            postSuccess(callback, true);
            return;
        }

        final String resolvedRequestedShelfId = (targetShelfId != null && !targetShelfId.trim().isEmpty())
                ? targetShelfId.trim()
                : null;
        if (resolvedRequestedShelfId != null && shelfManager.getShelfById(resolvedRequestedShelfId) == null) {
            postError(callback, new IllegalStateException(str(R.string.shelf_target_not_found_toast, "Target shelf does not exist")));
            return;
        }

        downloadWork(work, mission, new Callback<File>() {
            @Override
            public void onSuccess(File targetFile) {
                try {
                    ShelfBook shelfBook = ShelfActionHelper.buildAo3ShelfBook(context, targetFile, work);

                    String finalShelfId = (resolvedRequestedShelfId != null)
                            ? resolvedRequestedShelfId
                            : shelfManager.resolveDefaultTargetShelfId();
                    if (finalShelfId == null) {
                        throw new IllegalStateException(str(R.string.ao3_api_err_no_available_shelf, "No available shelf found"));
                    }
                    if (shelfManager.getShelfById(finalShelfId) == null) {
                        throw new IllegalStateException(str(R.string.shelf_target_not_found_toast, "Target shelf does not exist"));
                    }
                    boolean added = shelfManager.addBookToShelf(finalShelfId, shelfBook);
                    if (!added && !shelfManager.isAo3WorkInShelf(work.getId()) && !shelfManager.isBookInAnyShelf(targetFile.getAbsolutePath())) {
                        throw new IllegalStateException(str(R.string.book_add_failed_toast, "Failed to add to shelf"));
                    }

                    work.setInShelf(true);
                    postSuccess(callback, true);
                } catch (Exception e) {
                    Log.e(TAG, "Error adding downloaded work to shelf", e);
                    postError(callback, e);
                }
            }

            @Override
            public void onError(Throwable error) {
                postError(callback, error);
            }
        });
    }

    @Nullable
    private static String normalizeDownloadUrl(@Nullable String rawUrl) {
        if (rawUrl == null) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty() || !trimmed.contains("/downloads/")) {
            return null;
        }
        if (trimmed.startsWith("/")) {
            return BASE_URL + trimmed;
        }
        return trimmed;
    }

    private void executeDownloadWithRetry(@NonNull Ao3WorkItem work,
                                          boolean forceRefresh,
                                          @Nullable File explicitTargetFile,
                                          @Nullable String preferredDownloadUrl,
                                          @Nullable ProgressVisualMission mission,
                                          @NonNull Callback<File> callback,
                                          boolean allowSolver) {
        try {
            io.github.lecret4.zreader.storage.IStorageService storage = io.github.lecret4.zreader.storage.StorageManager.getInstance(context);
            if (!forceRefresh) {
                File existingFile = storage.findDownloadedWorkFile(work.getId(), work.getTitle());
                if (existingFile != null && existingFile.exists() && existingFile.length() > 0) {
                    if (mission != null) {
                        mission.step(UiText.res(R.string.ao3_api_step_local_file_ready), false);
                    }
                    postSuccess(callback, existingFile);
                    return;
                }
            }

            String downloadUrl = normalizeDownloadUrl(preferredDownloadUrl);
            if (downloadUrl == null && !forceRefresh) {
                downloadUrl = normalizeDownloadUrl(downloadUrlCache.get(work.getId()));
            }
            if (downloadUrl == null) {
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_fetching_download_url), true);
                }
                Ao3RateLimiter.acquirePermit();
                WorkPageFetchResult workPage = fetchWorkPageAndCacheCsrf(work.getId(), true);
                if (workPage.requiresLogin) {
                    throw new IOException(str(R.string.ao3_api_err_login_required_download,
                            "Login required on AO3 to download this work"));
                }
                downloadUrl = normalizeDownloadUrl(workPage.downloadHtmlUrl);
            }
            if (downloadUrl == null) {
                long ts = System.currentTimeMillis() / 1000L;
                downloadUrl = BASE_URL + "/downloads/" + work.getId() + "/work.html?view_adult=true&updated_at=" + ts;
            }
            Log.d(TAG, "Downloading real AO3 work: " + downloadUrl + " (forceRefresh=" + forceRefresh + ")");

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_connecting_resource), true);
            }

            // 速率限制与熔断保护
            Ao3RateLimiter.acquirePermit();

            Request req = newBaseRequestBuilder(downloadUrl).build();

            File targetFile = null;
            int responseCode = 0;

            try (Response resp = httpClient.newCall(req).execute()) {
                responseCode = resp.code();

                if (responseCode == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    throw new IOException(str(R.string.ao3_err_http_429_cooldown,
                            "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown));
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(responseCode, null)) {
                    Log.w(TAG, "Download hit Cloudflare challenge (Code " + responseCode + ")");
                    if (allowSolver) {
                        if (mission != null) {
                            mission.step(UiText.res(R.string.ao3_api_step_cf_intercepted), false, ProgressVisualMission.StepState.WARNING);
                        }
                        final String finalChallengeUrl = downloadUrl;
                        runOnMainThread(() -> {
                            Ao3CloudflareSolver.getInstance().solve(context, finalChallengeUrl, new Ao3CloudflareSolver.Callback() {
                                @Override
                                public void onSuccess() {
                                    try {
                                        httpClient.connectionPool().evictAll();
                                    } catch (Exception ignored) {}
                                    new Thread(() -> executeDownloadWithRetry(work, forceRefresh, explicitTargetFile, preferredDownloadUrl, mission, callback, false)).start();
                                }

                                @Override
                                public void onFailure(String reason) {
                                    IOException ex;
                                    if (Ao3CloudflareSolver.REASON_MAINTENANCE.equals(reason)) {
                                        ex = new IOException(str(R.string.ao3_api_err_maintenance_download,
                                                "AO3 is currently down for maintenance and cannot download"));
                                    } else {
                                        ex = new IOException(str(R.string.ao3_api_err_download_verify_failed,
                                                "Download security verification failed: %s", reason));
                                    }
                                    if (mission != null) {
                                        mission.error(UiText.res(R.string.ao3_api_err_download_failed_title), UiText.raw(ex.getMessage()));
                                    }
                                    postError(callback, ex);
                                }
                            });
                        });
                        return;
                    }
                }

                if (responseCode == 200 && resp.body() != null) {
                    if (mission != null) {
                        mission.step(UiText.res(R.string.ao3_api_step_receiving_work));
                    }
                    try (InputStream is = resp.body().byteStream()) {
                        if (explicitTargetFile != null) {
                            targetFile = storage.writeWorkStreamToFileAtomically(explicitTargetFile, work.getId(), is);
                        } else {
                            targetFile = storage.writeWorkStreamAtomically(work.getId(), work.getTitle(), is);
                        }
                    }
                }
            }

            if (targetFile == null || !targetFile.exists() || targetFile.length() == 0) {
                String classified = Ao3NetworkErrorClassifier.classifyHttpStatus(responseCode, null);
                throw new IOException(str(R.string.ao3_api_err_download_incomplete,
                        "Unable to download complete work from AO3: %s", classified));
            }

            Ao3Utils.invalidateCacheForFile(targetFile);
            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_download_complete), false);
            }

            postSuccess(callback, targetFile);
        } catch (CloudflareChallengeException cfEx) {
            if (allowSolver) {
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_cf_intercepted), false, ProgressVisualMission.StepState.WARNING);
                }
                runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, cfEx.url, new Ao3CloudflareSolver.Callback() {
                    @Override
                    public void onSuccess() {
                        try {
                            httpClient.connectionPool().evictAll();
                        } catch (Exception ignored) {}
                        new Thread(() -> executeDownloadWithRetry(work, forceRefresh, explicitTargetFile, preferredDownloadUrl, mission, callback, false)).start();
                    }

                    @Override
                    public void onFailure(String reason) {
                        IOException ex = Ao3CloudflareSolver.REASON_MAINTENANCE.equals(reason)
                                ? new IOException(str(R.string.ao3_api_err_maintenance_download,
                                        "AO3 is currently down for maintenance and cannot download"))
                                : new IOException(str(R.string.ao3_api_err_download_verify_failed,
                                        "Download security verification failed: %s", reason));
                        if (mission != null) {
                            mission.error(UiText.res(R.string.ao3_api_err_download_failed_title), UiText.raw(ex.getMessage()));
                        }
                        postError(callback, ex);
                    }
                }));
                return;
            }
            IOException ex = new IOException(str(R.string.ao3_api_err_cf_failed,
                    "Failed to pass Cloudflare security check"), cfEx);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_download_failed_title), UiText.raw(ex.getMessage()));
            }
            postError(callback, ex);
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_download_failed_title), UiText.raw(classified));
            }
            Log.e(TAG, "Error downloading work", e);
            postError(callback, new IOException(classified, e));
        }
    }

    @NonNull
    private String buildSessionKey() {
        if (cookieManager == null) {
            return "";
        }
        boolean guestMode = cookieManager.isTemporaryGuestMode();
        String sessionCookie = cookieManager.getCookieValue("_otwarchive_session");
        return guestMode + "|" + (sessionCookie != null ? sessionCookie : "");
    }

    private void cacheCsrfToken(@Nullable String workId, @Nullable String token) {
        if (workId == null || workId.trim().isEmpty() || token == null || token.trim().isEmpty()) {
            return;
        }
        csrfTokenCache.put(workId.trim(), new CachedCsrfToken(
                token.trim(),
                buildSessionKey(),
                System.currentTimeMillis()
        ));
    }

    @Nullable
    private String getCachedCsrfToken(@Nullable String workId) {
        if (workId == null || workId.trim().isEmpty()) {
            return null;
        }
        String cleanId = workId.trim();
        CachedCsrfToken entry = csrfTokenCache.get(cleanId);
        if (entry == null) {
            return null;
        }
        long ageMs = System.currentTimeMillis() - entry.cachedAtMs;
        if (ageMs < 0L || ageMs > CSRF_CACHE_TTL_MS || !entry.sessionKey.equals(buildSessionKey())) {
            csrfTokenCache.remove(cleanId, entry);
            return null;
        }
        return entry.token;
    }

    private void invalidateCachedCsrfToken(@Nullable String workId) {
        if (workId != null && !workId.trim().isEmpty()) {
            csrfTokenCache.remove(workId.trim());
        }
    }

    @Nullable
    public static String extractCsrfToken(@Nullable Document doc) {
        if (doc == null) {
            return null;
        }
        Element meta = doc.selectFirst("meta[name=csrf-token]");
        if (meta != null && !meta.attr("content").trim().isEmpty()) {
            return meta.attr("content").trim();
        }
        Element input = doc.selectFirst("input[name=authenticity_token]");
        if (input != null && !input.attr("value").trim().isEmpty()) {
            return input.attr("value").trim();
        }
        return null;
    }

    /**
     * 校验响应 HTML 是否为真实有效的 AO3 作品正文页面（排除登录页、成人警告拦截页与错误页）。
     */
    public static boolean isValidWorkPageDocument(@Nullable Document doc) {
        if (doc == null) {
            return false;
        }
        if (doc.selectFirst("#workskin") != null) {
            return true;
        }
        return doc.selectFirst("#chapters") != null && doc.selectFirst("#feedback") != null;
    }

    private static boolean isCsrfInvalidResponse(int code, @Nullable String body) {
        if (code == 422) {
            return true;
        }
        if (body == null || body.isEmpty()) {
            return false;
        }
        String lower = body.toLowerCase(Locale.ROOT);
        return lower.contains("authenticity token")
                || lower.contains("authenticity_token")
                || lower.contains("csrf token");
    }

    @NonNull
    private WorkPageFetchResult fetchWorkPageAndCacheCsrf(@NonNull String workId, boolean throwOnErrors) throws Exception {
        String url = BASE_URL + "/works/" + workId + "?view_adult=true";
        Request req = newBaseRequestBuilder(url).build();
        try (Response resp = httpClient.newCall(req).execute()) {
            int code = resp.code();
            String html = resp.body() != null ? resp.body().string() : "";

            if (code == 429) {
                if (throwOnErrors) {
                    Ao3RateLimiter.recordKudosCommunication(context);
                }
                long cooldown = parseRetryAfter(resp);
                Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                if (throwOnErrors) {
                    throw new Ao3RateLimiter.Ao3RateLimitException(
                            str(R.string.ao3_err_http_429_cooldown,
                                    "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown),
                            cooldown);
                }
                return new WorkPageFetchResult(false, null, null, false);
            }

            if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                if (throwOnErrors) {
                    throw new CloudflareChallengeException(code, url);
                }
                return new WorkPageFetchResult(false, null, null, false);
            }

            if (!resp.isSuccessful() || html.isEmpty()) {
                if (throwOnErrors) {
                    Ao3RateLimiter.recordKudosCommunication(context);
                    throw new IOException(Ao3NetworkErrorClassifier.classifyHttpStatus(code, html));
                }
                return new WorkPageFetchResult(false, null, null, false);
            }

            String finalPath = resp.request().url().encodedPath();
            if (finalPath != null && finalPath.contains("/users/login")) {
                return new WorkPageFetchResult(false, null, null, true);
            }

            Document doc = Jsoup.parse(html, BASE_URL);
            if (context != null) {
                Ao3SessionManager.getInstance(context).updateUserFromHtml(doc);
            }

            boolean validWorkPage = isValidWorkPageDocument(doc);
            String token = extractCsrfToken(doc);
            if (validWorkPage && token != null) {
                cacheCsrfToken(workId, token);
            }
            String downloadHtmlUrl = validWorkPage ? Ao3WorkPageParser.extractDownloadHtmlUrl(doc, workId) : "";
            if (!downloadHtmlUrl.isEmpty()) {
                downloadUrlCache.put(workId, downloadHtmlUrl);
            }
            return new WorkPageFetchResult(validWorkPage, token, downloadHtmlUrl.isEmpty() ? null : downloadHtmlUrl, false);
        }
    }

    /**
     * 轻量拉取作品主页并提取页面的 CSRF Token
     */
    @Nullable
    private String fetchWorkCsrfToken(@NonNull String workId) throws Exception {
        return fetchWorkPageAndCacheCsrf(workId, true).csrfToken;
    }

    @Nullable
    private CsrfTokenResolution resolveCsrfToken(@NonNull String workId,
                                                   @Nullable String explicitToken,
                                                   boolean forceRefresh) throws Exception {
        if (explicitToken != null && !explicitToken.trim().isEmpty()) {
            return new CsrfTokenResolution(explicitToken.trim(), false);
        }
        if (!forceRefresh) {
            String cached = getCachedCsrfToken(workId);
            if (cached != null && !cached.trim().isEmpty()) {
                return new CsrfTokenResolution(cached, true);
            }
        }
        Ao3RateLimiter.acquirePermit();
        String fetched = fetchWorkCsrfToken(workId);
        if (fetched == null || fetched.trim().isEmpty()) {
            return null;
        }
        return new CsrfTokenResolution(fetched, false);
    }

    @Override
    public void recordWorkHit(@NonNull String workId, @NonNull Callback<Boolean> callback) {
        String cleanId = workId.trim();
        if (cleanId.isEmpty() || httpClient == null) {
            postSuccess(callback, false);
            return;
        }
        new Thread(() -> executeRecordWorkHit(cleanId, callback), "Ao3WorkHit-" + cleanId).start();
    }

    private void executeRecordWorkHit(@NonNull String workId, @NonNull Callback<Boolean> callback) {
        try {
            if (Ao3RateLimiter.getRemainingCircuitBreakerMs() > 0L) {
                postSuccess(callback, false);
                return;
            }
            Ao3RateLimiter.acquirePermit();
            WorkPageFetchResult result = fetchWorkPageAndCacheCsrf(workId, false);
            postSuccess(callback, result.validWorkPage);
        } catch (Throwable t) {
            try {
                Log.d(TAG, "Silent skip recording work hit for " + workId + ": " + t.getMessage());
            } catch (Throwable ignored) {}
            postError(callback, (t instanceof Exception) ? (Exception) t : new IOException("Hit request failed", t));
        }
    }

    @Override
    public void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3KudosResult> callback) {
        postKudos(workId, csrfToken, mission, true, callback);
    }

    @Override
    public void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, boolean allowInteractiveSolver, @NonNull Callback<Ao3KudosResult> callback) {
        synchronized (kudosInFlightLock) {
            if (inFlightKudosWorkId != null) {
                if (inFlightKudosWorkId.equals(workId)) {
                    if (mission != null) {
                        mission.error(UiText.res(R.string.ao3_api_kudos_in_progress_title),
                                UiText.res(R.string.ao3_api_kudos_in_progress_msg));
                    }
                    postSuccess(callback, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                            UiText.res(R.string.ao3_api_kudos_duplicate_send)));
                    return;
                }
                if (mission != null) {
                    mission.error(UiText.res(R.string.ao3_api_kudos_queue_limited_title),
                            UiText.res(R.string.ao3_api_kudos_other_in_progress));
                }
                postSuccess(callback, new Ao3KudosResult(Ao3KudosResult.Status.RATE_LIMITED,
                        UiText.res(R.string.ao3_api_kudos_other_in_progress)));
                return;
            }
            inFlightKudosWorkId = workId;
        }
        try {
            new Thread(() -> executePostKudosWithRetry(workId, csrfToken, mission, callback, allowInteractiveSolver)).start();
        } catch (Throwable t) {
            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                    UiText.res(R.string.ao3_api_kudos_start_failed)), mission, callback);
        }
    }

    private void finishPostKudos(@NonNull String workId, @NonNull Ao3KudosResult result, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3KudosResult> callback) {
        synchronized (kudosInFlightLock) {
            if (workId.equals(inFlightKudosWorkId)) {
                inFlightKudosWorkId = null;
            }
        }
        if (mission != null) {
            if (result.getStatus() == Ao3KudosResult.Status.SUCCESS || result.getStatus() == Ao3KudosResult.Status.ALREADY_GIVEN) {
                mission.end(result.getMessage());
            } else {
                mission.error(UiText.res(R.string.ao3_api_kudos_not_completed_title), result.getMessage());
            }
        }
        if (result.getStatus() == Ao3KudosResult.Status.ERROR || result.getStatus() == Ao3KudosResult.Status.RATE_LIMITED) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordNetworkError(
                    UiText.res(R.string.error_src_ao3_kudos),
                    result.getMessage());
        }
        postSuccess(callback, result);
    }

    private void executePostKudosWithRetry(String workId, String csrfToken, ProgressVisualMission mission, Callback<Ao3KudosResult> callback, boolean allowSolver) {
        try {
            // 点赞速率限制硬性门禁（手动与后台队列均不可绕过）
            Ao3RateLimiter.checkKudosCooldown(context);

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_kudos_preparing));
            }

            String explicitToken = (csrfToken != null && !csrfToken.trim().isEmpty()) ? csrfToken.trim() : null;
            boolean forceRefreshToken = false;

            for (int attempt = 0; attempt < 2; attempt++) {
                CsrfTokenResolution tokenResolution;
                try {
                    tokenResolution = resolveCsrfToken(workId, explicitToken, forceRefreshToken);
                } catch (CloudflareChallengeException cfEx) {
                    if (allowSolver) {
                        launchCloudflareSolverForKudos(workId, mission, callback);
                        return;
                    } else {
                        finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                                UiText.res(R.string.ao3_api_err_cf_human_check)), mission, callback);
                        return;
                    }
                }
                if (tokenResolution == null) {
                    Ao3KudosResult res = new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                            UiText.res(R.string.ao3_api_err_csrf_kudos));
                    finishPostKudos(workId, res, mission, callback);
                    return;
                }

                String token = tokenResolution.token;
                boolean usedCachedToken = tokenResolution.fromCache;

                // 再次检查点赞冷却（防止获取 Token 期间已有另一请求完成了点赞通信）
                Ao3RateLimiter.checkKudosCooldown(context);
                Ao3RateLimiter.acquirePermit();

                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_kudos_submitting));
                }

                String postUrl = BASE_URL + "/kudos.js";
                FormBody formBody = new FormBody.Builder()
                        .add("authenticity_token", token)
                        .add("kudo[commentable_id]", workId)
                        .add("kudo[commentable_type]", "Work")
                        .build();

                Request request = newBaseRequestBuilder(postUrl)
                        .header("X-CSRF-Token", token)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Accept", "*/*;q=0.5, text/javascript, application/javascript, application/ecmascript, application/x-ecmascript")
                        .post(formBody)
                        .build();

                try (Response response = httpClient.newCall(request).execute()) {
                    int code = response.code();
                    String body = response.body() != null ? response.body().string() : "";

                    if (code == 429) {
                        Ao3RateLimiter.recordKudosCommunication(context);
                        long cooldown = parseRetryAfter(response);
                        Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                        Ao3KudosResult r = new Ao3KudosResult(Ao3KudosResult.Status.RATE_LIMITED,
                                UiText.res(R.string.ao3_err_kudos_too_fast, cooldown));
                        finishPostKudos(workId, r, mission, callback);
                        return;
                    }

                    if (Ao3CloudflareSolver.isCloudflareChallenge(code, body)) {
                        if (allowSolver) {
                            launchCloudflareSolverForKudos(workId, mission, callback);
                            return;
                        }
                        finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                                UiText.res(R.string.ao3_err_cloudflare_http, code)), mission, callback);
                        return;
                    }

                    Ao3KudosResult result = parseKudosResponse(code, body);
                    if (usedCachedToken && attempt == 0 && result.getStatus() == Ao3KudosResult.Status.ERROR && isCsrfInvalidResponse(code, body)) {
                        invalidateCachedCsrfToken(workId);
                        forceRefreshToken = true;
                        continue;
                    }

                    // 服务端确实收到了点赞请求并给出了响应（无论接受还是拒绝），开始计算冷却
                    Ao3RateLimiter.recordKudosCommunication(context);
                    finishPostKudos(workId, result, mission, callback);
                    return;
                }
            }
        } catch (Ao3RateLimiter.Ao3RateLimitException rateEx) {
            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.RATE_LIMITED,
                    UiText.res(R.string.ao3_err_kudos_too_fast, rateEx.getRemainingSeconds())), mission, callback);
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR, UiText.raw(classified)), mission, callback);
        } catch (Throwable t) {
            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                    UiText.res(R.string.ao3_api_kudos_error_handling)), mission, callback);
        }
    }

    private void launchCloudflareSolverForKudos(@NonNull String workId,
                                                @Nullable ProgressVisualMission mission,
                                                @NonNull Callback<Ao3KudosResult> callback) {
        try {
            runOnMainThread(() -> {
                try {
                    Ao3CloudflareSolver.getInstance().solve(context, BASE_URL + "/works/" + workId, new Ao3CloudflareSolver.Callback() {
                        @Override
                        public void onSuccess() {
                            try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                            try {
                                new Thread(() -> executePostKudosWithRetry(workId, null, mission, callback, false)).start();
                            } catch (Throwable t) {
                                finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                                        UiText.res(R.string.ao3_api_kudos_retry_start_failed)), mission, callback);
                            }
                        }

                        @Override
                        public void onFailure(String reason) {
                            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                                    UiText.res(R.string.ao3_api_err_verify_failed_reason, reason)), mission, callback);
                        }
                    });
                } catch (Throwable t) {
                    finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                            UiText.res(R.string.ao3_api_err_cf_start_failed)), mission, callback);
                }
            });
        } catch (Throwable t) {
            finishPostKudos(workId, new Ao3KudosResult(Ao3KudosResult.Status.ERROR,
                    UiText.res(R.string.ao3_api_err_cf_schedule_failed)), mission, callback);
        }
    }

    public static Ao3KudosResult parseKudosResponse(int code, @NonNull String body) {
        if (body.contains("You have already left kudos here")) {
            return new Ao3KudosResult(Ao3KudosResult.Status.ALREADY_GIVEN, UiText.res(R.string.ao3_api_kudos_res_already));
        }
        if (body.contains("You cannot leave kudos on your own work")) {
            return new Ao3KudosResult(Ao3KudosResult.Status.OWN_WORK, UiText.res(R.string.ao3_api_kudos_res_own_work));
        }
        if (code == 401 || code == 403 || body.contains("Only registered users") || body.contains("Log in to leave kudos")) {
            return new Ao3KudosResult(Ao3KudosResult.Status.NEED_LOGIN, UiText.res(R.string.ao3_api_kudos_res_need_login));
        }
        if (body.contains("Thank you for leaving kudos") || body.contains("kudos.kudos") || body.contains("kudos-message") || code == 200 || code == 201) {
            return new Ao3KudosResult(Ao3KudosResult.Status.SUCCESS, UiText.res(R.string.ao3_api_kudos_res_success));
        }
        if (code == 429) {
            return new Ao3KudosResult(Ao3KudosResult.Status.RATE_LIMITED, UiText.res(R.string.ao3_api_res_rate_limited));
        }
        return new Ao3KudosResult(Ao3KudosResult.Status.ERROR, UiText.res(R.string.ao3_api_kudos_res_http_err, code));
    }

    @Override
    public void getChapterList(@NonNull String workId, @Nullable ProgressVisualMission mission, @NonNull Callback<List<Ao3ChapterEntry>> callback) {
        List<Ao3ChapterEntry> cached = chapterCache.get(workId);
        if (cached != null && !cached.isEmpty()) {
            postSuccess(callback, cached);
            return;
        }
        new Thread(() -> executeGetChapterListWithRetry(workId, mission, callback, true)).start();
    }

    private void executeGetChapterListWithRetry(String workId, ProgressVisualMission mission, Callback<List<Ao3ChapterEntry>> callback, boolean allowSolver) {
        try {
            Ao3RateLimiter.acquirePermit();

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_fetching_chapters));
            }

            String url = BASE_URL + "/works/" + workId + "/navigate";
            Log.d(TAG, "Fetching AO3 chapter index: " + url);
            Request req = newBaseRequestBuilder(url).build();

            try (Response resp = httpClient.newCall(req).execute()) {
                int code = resp.code();
                String html = resp.body() != null ? resp.body().string() : "";

                if (code == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    throw new IOException(str(R.string.ao3_err_http_429_cooldown,
                            "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown));
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                    if (allowSolver) {
                        runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, url, new Ao3CloudflareSolver.Callback() {
                            @Override
                            public void onSuccess() {
                                try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                new Thread(() -> executeGetChapterListWithRetry(workId, mission, callback, false)).start();
                            }
                            @Override
                            public void onFailure(String reason) {
                                postError(callback, new IOException(str(R.string.ao3_api_err_cf_failed_reason,
                                        "Cloudflare verification failed: %s", reason)));
                            }
                        }));
                        return;
                    }
                }

                if (!resp.isSuccessful() || html.isEmpty()) {
                    String classified = Ao3NetworkErrorClassifier.classifyHttpStatus(code, html);
                    throw new IOException(classified);
                }

                Document doc = Jsoup.parse(html, BASE_URL);
                if (context != null) {
                    Ao3SessionManager.getInstance(context).updateUserFromHtml(doc);
                }

                List<Ao3ChapterEntry> chapters = Ao3ChapterParser.parseNavigatePage(doc, workId);
                chapterCache.put(workId, chapters);
                Log.d(TAG, "AO3 chapter index parsed: count=" + chapters.size());
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_chapters_loaded, chapters.size()), false);
                }
                postSuccess(callback, chapters);
            }
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_chapters_title), UiText.raw(classified));
            }
            postError(callback, new IOException(classified, e));
        }
    }

    @Override
    public void getComments(@NonNull String workId, @Nullable String chapterId, int page, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3CommentPageResult> callback) {
        new Thread(() -> executeGetCommentsWithRetry(workId, chapterId, page, mission, callback, true)).start();
    }

    private void executeGetCommentsWithRetry(String workId, @Nullable String chapterId, int page, ProgressVisualMission mission, Callback<Ao3CommentPageResult> callback, boolean allowSolver) {
        try {
            Ao3RateLimiter.acquirePermit();

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_fetching_comments, page));
            }

            String url;
            if (chapterId != null && !chapterId.isEmpty()) {
                url = BASE_URL + "/works/" + workId + "/chapters/" + chapterId + "?show_comments=true&view_adult=true"
                        + (page > 1 ? "&page=" + page : "") + "#comments";
            } else {
                url = BASE_URL + "/works/" + workId + "?show_comments=true&view_adult=true"
                        + (page > 1 ? "&page=" + page : "") + "#comments";
            }

            Log.d(TAG, "Fetching AO3 comments: " + url);
            Request req = newBaseRequestBuilder(url).build();

            try (Response resp = httpClient.newCall(req).execute()) {
                int code = resp.code();
                String html = resp.body() != null ? resp.body().string() : "";
                Log.d(TAG, "AO3 comments response: code=" + code + ", htmlLen=" + html.length()
                        + ", hasFeedback=" + html.contains("id=\"feedback\"")
                        + ", hasComments=" + html.contains("id=\"comments\"")
                        + ", hasThread=" + (html.contains("class=\"thread\"") || html.contains("class='thread'"))
                        + ", hasCommentClass=" + (html.contains("class=\"comment") || html.contains("class='comment")));

                if (code == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    throw new IOException(str(R.string.ao3_err_http_429_cooldown,
                            "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown));
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                    if (allowSolver) {
                        runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, url, new Ao3CloudflareSolver.Callback() {
                            @Override
                            public void onSuccess() {
                                try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                new Thread(() -> executeGetCommentsWithRetry(workId, chapterId, page, mission, callback, false)).start();
                            }
                            @Override
                            public void onFailure(String reason) {
                                postError(callback, new IOException(str(R.string.ao3_api_err_cf_failed_reason,
                                        "Cloudflare verification failed: %s", reason)));
                            }
                        }));
                        return;
                    }
                }

                if (!resp.isSuccessful() || html.isEmpty()) {
                    String classified = Ao3NetworkErrorClassifier.classifyHttpStatus(code, html);
                    throw new IOException(classified);
                }

                Document doc = Jsoup.parse(html, BASE_URL);
                if (context != null) {
                    Ao3SessionManager.getInstance(context).updateUserFromHtml(doc);
                }

                boolean isChapterScoped = (chapterId != null && !chapterId.isEmpty());
                Ao3CommentPageResult result = Ao3CommentParser.parseCommentPage(doc, page, isChapterScoped);
                cacheCsrfToken(workId, result.getCsrfToken());
                Log.d(TAG, "AO3 comments parsed: roots=" + result.getRootComments().size()
                        + ", total=" + result.getTotalCommentsCount()
                        + ", pages=" + result.getTotalPages());
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_comments_loaded, result.getFlattenedList().size()), false);
                }
                postSuccess(callback, result);
            }
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_comments_title), UiText.raw(classified));
            }
            postError(callback, new IOException(classified, e));
        }
    }

    @Override
    public void getSeries(@NonNull String seriesId, int page, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3SeriesResult> callback) {
        new Thread(() -> executeGetSeriesWithRetry(seriesId, page, mission, callback, true)).start();
    }

    private void executeGetSeriesWithRetry(@NonNull String seriesId, int page, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3SeriesResult> callback, boolean allowSolver) {
        try {
            Ao3RateLimiter.acquirePermit();

            int p = Math.max(1, page);
            String url = BASE_URL + "/series/" + seriesId + (p > 1 ? "?page=" + p : "");
            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_step_fetching_series, p));
            }

            Log.d(TAG, "Fetching AO3 series: " + url);
            Request req = newBaseRequestBuilder(url).build();

            try (Response resp = httpClient.newCall(req).execute()) {
                int code = resp.code();
                String html = resp.body() != null ? resp.body().string() : "";

                if (code == 429) {
                    long cooldown = parseRetryAfter(resp);
                    Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                    throw new IOException(str(R.string.ao3_err_http_429_cooldown,
                            "AO3 rate limit exceeded (HTTP 429). Please retry in %d seconds.", cooldown));
                }

                if (Ao3CloudflareSolver.isCloudflareChallenge(code, html)) {
                    if (allowSolver) {
                        mainHandler.post(() -> Ao3CloudflareSolver.getInstance().solve(context, url, new Ao3CloudflareSolver.Callback() {
                            @Override
                            public void onSuccess() {
                                try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                new Thread(() -> executeGetSeriesWithRetry(seriesId, page, mission, callback, false)).start();
                            }
                            @Override
                            public void onFailure(String reason) {
                                postError(callback, new IOException(str(R.string.ao3_api_err_cf_failed_reason,
                                        "Cloudflare verification failed: %s", reason)));
                            }
                        }));
                        return;
                    }
                }

                if (!resp.isSuccessful() || html.isEmpty()) {
                    String classified = Ao3NetworkErrorClassifier.classifyHttpStatus(code, html);
                    throw new IOException(classified);
                }

                Document doc = Jsoup.parse(html, BASE_URL);
                if (context != null) {
                    Ao3SessionManager.getInstance(context).updateUserFromHtml(doc);
                }

                Ao3SeriesResult result = parseSeriesHtml(html, seriesId, p);
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_step_series_loaded, result.getWorks().size()), false);
                }
                postSuccess(callback, result);
            }
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_series_title), UiText.raw(classified));
            }
            postError(callback, new IOException(classified, e));
        }
    }

    @Override
    public void postComment(@NonNull Ao3CommentDraft draft, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3CommentResult> callback) {
        new Thread(() -> executePostCommentWithRetry(draft, mission, callback, true)).start();
    }

    private void executePostCommentWithRetry(Ao3CommentDraft draft, ProgressVisualMission mission, Callback<Ao3CommentResult> callback, boolean allowSolver) {
        try {
            if (draft.getContent().trim().isEmpty()) {
                postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.VALIDATION_ERROR,
                        UiText.res(R.string.ao3_api_comment_empty)));
                return;
            }

            boolean loggedIn = context != null && Ao3SessionManager.getInstance(context).isLoggedIn();
            if (!loggedIn) {
                if (draft.getGuestName().trim().isEmpty() || draft.getGuestEmail().trim().isEmpty()) {
                    postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.VALIDATION_ERROR,
                            UiText.res(R.string.ao3_api_comment_guest_fields)));
                    return;
                }
            }

            if (mission != null) {
                mission.step(UiText.res(R.string.ao3_api_comment_preparing));
            }

            String explicitToken = !draft.getCsrfToken().trim().isEmpty() ? draft.getCsrfToken().trim() : null;
            boolean forceRefreshToken = false;

            for (int attempt = 0; attempt < 2; attempt++) {
                CsrfTokenResolution tokenResolution;
                try {
                    tokenResolution = resolveCsrfToken(draft.getWorkId(), explicitToken, forceRefreshToken);
                } catch (CloudflareChallengeException cfEx) {
                    if (allowSolver) {
                        runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, BASE_URL + "/works/" + draft.getWorkId(), new Ao3CloudflareSolver.Callback() {
                            @Override
                            public void onSuccess() {
                                try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                new Thread(() -> executePostCommentWithRetry(draft, mission, callback, false)).start();
                            }
                            @Override
                            public void onFailure(String reason) {
                                postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.ERROR,
                                        UiText.res(R.string.ao3_api_err_verify_failed_reason, reason)));
                            }
                        }));
                        return;
                    } else {
                        postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.ERROR,
                                UiText.res(R.string.ao3_api_err_cf_human_check)));
                        return;
                    }
                }
                if (tokenResolution == null) {
                    postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.ERROR,
                            UiText.res(R.string.ao3_api_err_csrf_comment)));
                    return;
                }

                String token = tokenResolution.token;
                boolean usedCachedToken = tokenResolution.fromCache;

                Ao3RateLimiter.acquirePermit();

                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_api_comment_submitting));
                }

                String commentableId = (draft.getChapterId() != null && !draft.getChapterId().isEmpty())
                        ? draft.getChapterId()
                        : draft.getWorkId();
                String commentableType = (draft.getChapterId() != null && !draft.getChapterId().isEmpty())
                        ? "Chapter"
                        : "Work";

                FormBody.Builder formBuilder = new FormBody.Builder()
                        .add("authenticity_token", token)
                        .add("comment[comment_content]", draft.getContent())
                        .add("comment[commentable_id]", commentableId)
                        .add("comment[commentable_type]", commentableType);

                if (draft.isReply()) {
                    formBuilder.add("comment[parent_id]", draft.getParentCommentId());
                }

                if (!loggedIn) {
                    formBuilder.add("comment[name]", draft.getGuestName());
                    formBuilder.add("comment[email]", draft.getGuestEmail());
                    if (context != null) {
                        Ao3SessionManager.getInstance(context).saveGuestInfo(draft.getGuestName(), draft.getGuestEmail());
                    }
                }

                String postUrl = BASE_URL + "/comments";
                Request request = newBaseRequestBuilder(postUrl)
                        .header("X-CSRF-Token", token)
                        .post(formBuilder.build())
                        .build();

                try (Response response = httpClient.newCall(request).execute()) {
                    int code = response.code();
                    String body = response.body() != null ? response.body().string() : "";

                    if (code == 429) {
                        long cooldown = parseRetryAfter(response);
                        Ao3RateLimiter.tripCircuitBreaker(cooldown * 1000L, UiText.res(R.string.ao3_err_http_429_reason));
                        Ao3CommentResult r = new Ao3CommentResult(Ao3CommentResult.Status.RATE_LIMITED,
                                UiText.res(R.string.ao3_api_comment_rate_limit_cooldown, cooldown));
                        postSuccess(callback, r);
                        return;
                    }

                    if (Ao3CloudflareSolver.isCloudflareChallenge(code, body)) {
                        if (allowSolver) {
                            runOnMainThread(() -> Ao3CloudflareSolver.getInstance().solve(context, BASE_URL + "/works/" + draft.getWorkId(), new Ao3CloudflareSolver.Callback() {
                                @Override
                                public void onSuccess() {
                                    try { httpClient.connectionPool().evictAll(); } catch (Exception ignored) {}
                                    new Thread(() -> executePostCommentWithRetry(draft, mission, callback, false)).start();
                                }
                                @Override
                                public void onFailure(String reason) {
                                    postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.ERROR,
                                            UiText.res(R.string.ao3_api_err_verify_failed_reason, reason)));
                                }
                            }));
                            return;
                        }
                    }

                    Ao3CommentResult result = parseCommentResponse(code, body);
                    if (usedCachedToken && attempt == 0 && result.getStatus() == Ao3CommentResult.Status.ERROR && isCsrfInvalidResponse(code, body)) {
                        invalidateCachedCsrfToken(draft.getWorkId());
                        forceRefreshToken = true;
                        continue;
                    }

                    if (mission != null) {
                        mission.step(result.getMessage(), false);
                    }
                    postSuccess(callback, result);
                    return;
                }
            }
        } catch (Exception e) {
            String classified = Ao3NetworkErrorClassifier.classify(e);
            if (mission != null) {
                mission.error(UiText.res(R.string.ao3_api_err_comment_failed_title), UiText.raw(classified));
            }
            postSuccess(callback, new Ao3CommentResult(Ao3CommentResult.Status.ERROR, UiText.raw(classified)));
        }
    }

    public static Ao3CommentResult parseCommentResponse(int code, @NonNull String body) {
        if (body.contains("Your comment will appear after approval")
                || body.contains("comment will appear after approval")
                || body.contains("Comments on this work are moderated")) {
            return new Ao3CommentResult(Ao3CommentResult.Status.MODERATED,
                    UiText.res(R.string.ao3_api_comment_res_moderated));
        }
        if (body.contains("Only registered users can comment") || body.contains("Only registered users")) {
            return new Ao3CommentResult(Ao3CommentResult.Status.GUEST_NOT_ALLOWED,
                    UiText.res(R.string.ao3_api_comment_res_guest_not_allowed));
        }
        if (body.contains("Comments on this work are turned off") || body.contains("Comments have been turned off")) {
            return new Ao3CommentResult(Ao3CommentResult.Status.COMMENTS_DISABLED,
                    UiText.res(R.string.ao3_api_comment_res_disabled));
        }
        if (body.contains("Comment created") || body.contains("comment-") || code == 200 || code == 201 || code == 302) {
            String commentId = null;
            Matcher m = Pattern.compile("id=[\"']comment_(\\d+)[\"']").matcher(body);
            if (m.find()) {
                commentId = m.group(1);
            }
            return new Ao3CommentResult(Ao3CommentResult.Status.SUCCESS,
                    UiText.res(R.string.ao3_api_comment_res_success), commentId);
        }
        if (code == 429) {
            return new Ao3CommentResult(Ao3CommentResult.Status.RATE_LIMITED,
                    UiText.res(R.string.ao3_api_res_rate_limited));
        }
        return new Ao3CommentResult(Ao3CommentResult.Status.ERROR,
                UiText.res(R.string.ao3_api_comment_res_http_err, code));
    }

    @NonNull
    public static String parseSummaryElement(@Nullable Element elem) {
        if (elem == null) return "";
        Element copy = elem.clone();
        copy.select(".landmark, h6.heading, .heading.landmark, h6").remove();

        StringBuilder sb = new StringBuilder();
        buildSummaryText(copy, sb, new int[4]);
        return SimpleStyleCodec.normalizeParagraphLines(sb.toString());
    }

    private static void buildSummaryText(@NonNull Node node, @NonNull StringBuilder sb, @NonNull int[] styleDepth) {
        if (node instanceof TextNode) {
            String text = ((TextNode) node).text();
            if (!text.isEmpty()) {
                sb.append(text);
            }
        } else if (node instanceof Element) {
            Element el = (Element) node;
            String tag = el.tagName().toLowerCase(Locale.ROOT);
            if ("br".equals(tag)) {
                sb.append("\n");
            } else if (isBlockTag(tag)) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append("\n\n");
                }
                for (Node child : el.childNodes()) {
                    buildSummaryText(child, sb, styleDepth);
                }
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append("\n\n");
                }
            } else {
                int idx = SimpleStyleCodec.bitToIndex(SimpleStyleCodec.htmlTagToBit(tag));
                if (idx >= 0) {
                    styleDepth[idx]++;
                    String openTag = SimpleStyleCodec.openTagByIndex(idx);
                    if (styleDepth[idx] == 1) {
                        sb.append(openTag);
                    }
                    for (Node child : el.childNodes()) {
                        buildSummaryText(child, sb, styleDepth);
                    }
                    styleDepth[idx]--;
                    if (styleDepth[idx] == 0) {
                        if (sb.length() >= openTag.length()
                                && sb.substring(sb.length() - openTag.length()).equals(openTag)) {
                            sb.setLength(sb.length() - openTag.length());
                        } else {
                            sb.append(SimpleStyleCodec.closeTagByIndex(idx));
                        }
                    }
                } else {
                    for (Node child : el.childNodes()) {
                        buildSummaryText(child, sb, styleDepth);
                    }
                }
            }
        }
    }

    private static boolean isBlockTag(@NonNull String tag) {
        switch (tag) {
            case "p":
            case "div":
            case "blockquote":
            case "li":
            case "tr":
            case "dt":
            case "dd":
            case "h1":
            case "h2":
            case "h3":
            case "h4":
            case "h5":
            case "h6":
            case "hr":
            case "pre":
            case "section":
            case "article":
                return true;
            default:
                return false;
        }
    }

    @NonNull
    public static String trimWhitespace(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        int start = 0;
        int end = s.length();
        while (start < end && isWhitespaceChar(s.charAt(start))) {
            start++;
        }
        while (end > start && isWhitespaceChar(s.charAt(end - 1))) {
            end--;
        }
        return (start >= end) ? "" : s.substring(start, end);
    }

    private static boolean isWhitespaceChar(char c) {
        return Character.isWhitespace(c) || c == '\u00A0' || c == '\u3000' || c == '\u200B' || c == '\uFEFF';
    }

    private <T> void postSuccess(Callback<T> callback, T result) {
        if (mainHandler != null) {
            mainHandler.post(() -> callback.onSuccess(result));
        } else {
            callback.onSuccess(result);
        }
    }

    private void postError(Callback<?> callback, Throwable error) {
        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordNetworkError(
                UiText.res(R.string.error_src_ao3_network),
                (error != null && error.getMessage() != null)
                        ? UiText.raw(error.getMessage())
                        : UiText.res(R.string.common_network_request_failed),
                error
        );
        if (mainHandler != null) {
            mainHandler.post(() -> callback.onError(error));
        } else {
            callback.onError(error);
        }
    }
}
