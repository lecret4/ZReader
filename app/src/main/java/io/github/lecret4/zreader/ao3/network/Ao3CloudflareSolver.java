package io.github.lecret4.zreader.ao3.network;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AO3 Cloudflare 安全校验调度器 (Ao3CloudflareSolver)
 * 职责：
 * 1. 识别 HTTP 响应是否命中 Cloudflare 五秒盾/人机拦截 (Shields are up! / Turnstile)；
 * 2. 调起拟真系统 WebView 执行真实 JS 环境并处理 Turnstile 校验；
 * 3. 校验通过后自动提取持久化 cf_clearance Cookie，并通知业务层重试请求；
 * 4. 严密的状态机判定与防抖冷却机制，坚决杜绝未完成验证时的误判闪退与死循环呼出；
 * 5. 采用全局生命周期栈动态感知顶层 Activity，根除弹窗被二级页面或阅读器遮挡问题。
 */
public class Ao3CloudflareSolver {

    private static final String TAG = "Ao3CloudflareSolver";
    public static final String REASON_MAINTENANCE = "ao3_maintenance";
    private static volatile Ao3CloudflareSolver sInstance;

    private static final List<WeakReference<Activity>> sActivityStack = new ArrayList<>();
    private static volatile WeakReference<Activity> sCurrentResumedActivity = null;
    private static final AtomicBoolean sLifecycleRegistered = new AtomicBoolean(false);

    private static long sLastSolveFinishTime = 0;
    private static final long SOLVE_COOLDOWN_MS = 2500;

    private final Handler mainHandler = createSafeMainHandler();
    private boolean isSolving = false;
    private final List<Callback> pendingCallbacks = new ArrayList<>();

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

    public synchronized boolean isSolving() {
        return isSolving;
    }

    public interface Callback {
        void onSuccess();
        void onFailure(String reason);
    }

    public static Ao3CloudflareSolver getInstance() {
        if (sInstance == null) {
            synchronized (Ao3CloudflareSolver.class) {
                if (sInstance == null) {
                    sInstance = new Ao3CloudflareSolver();
                }
            }
        }
        return sInstance;
    }

    /**
     * 全局注册 ActivityLifecycleCallbacks，保证无论在任何页面（主界面、阅读器、系列/作品详情等任意二级页），
     * 均能精准捕获当前正在交互的顶层 Activity，彻底杜绝弹窗被二级页面遮挡。
     */
    public static void init(@Nullable Context context) {
        if (context == null) return;
        if (sLifecycleRegistered.compareAndSet(false, true)) {
            Context app = context.getApplicationContext();
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override
                    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
                        pushActivity(activity);
                    }

                    @Override
                    public void onActivityStarted(@NonNull Activity activity) {
                        pushActivity(activity);
                    }

                    @Override
                    public void onActivityResumed(@NonNull Activity activity) {
                        sCurrentResumedActivity = new WeakReference<>(activity);
                        pushActivity(activity);
                    }

                    @Override
                    public void onActivityPaused(@NonNull Activity activity) {
                        if (sCurrentResumedActivity != null && sCurrentResumedActivity.get() == activity) {
                            sCurrentResumedActivity = null;
                        }
                    }

                    @Override
                    public void onActivityStopped(@NonNull Activity activity) {}

                    @Override
                    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}

                    @Override
                    public void onActivityDestroyed(@NonNull Activity activity) {
                        removeActivity(activity);
                        if (sCurrentResumedActivity != null && sCurrentResumedActivity.get() == activity) {
                            sCurrentResumedActivity = null;
                        }
                    }
                });
            }
        }
    }

    private static void pushActivity(Activity activity) {
        if (activity == null) return;
        synchronized (sActivityStack) {
            removeActivityInternal(activity);
            sActivityStack.add(new WeakReference<>(activity));
        }
    }

    private static void removeActivity(Activity activity) {
        if (activity == null) return;
        synchronized (sActivityStack) {
            removeActivityInternal(activity);
        }
    }

    private static void removeActivityInternal(Activity activity) {
        for (int i = sActivityStack.size() - 1; i >= 0; i--) {
            Activity a = sActivityStack.get(i).get();
            if (a == null || a == activity) {
                sActivityStack.remove(i);
            }
        }
    }

    public static void setActivity(@Nullable Activity activity) {
        if (activity != null) {
            sCurrentResumedActivity = new WeakReference<>(activity);
            pushActivity(activity);
        }
    }

    public static boolean isActivityAlive(@Nullable Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    @Nullable
    private static Activity unwrapActivity(@Nullable Context context) {
        if (context == null) return null;
        if (context instanceof Activity) {
            return (Activity) context;
        }
        if (context instanceof ContextWrapper) {
            return unwrapActivity(((ContextWrapper) context).getBaseContext());
        }
        return null;
    }

    @Nullable
    public static Activity findActivity(@Nullable Context context) {
        if (context != null) {
            init(context);
        }

        // 1. 若传入的 Context 明确就是处于活跃状态的 Activity，优先使用
        Activity direct = unwrapActivity(context);
        if (isActivityAlive(direct)) {
            return direct;
        }

        // 2. 核心：从实时生命周期跟踪器获取当前在前台处于 RESUMED 状态的顶层 Activity
        if (sCurrentResumedActivity != null) {
            Activity resumed = sCurrentResumedActivity.get();
            if (isActivityAlive(resumed)) {
                return resumed;
            }
        }

        // 3. 从活跃栈逆序（从最新入栈的顶层开始）查找处于活跃可见状态的 Activity
        synchronized (sActivityStack) {
            for (int i = sActivityStack.size() - 1; i >= 0; i--) {
                Activity candidate = sActivityStack.get(i).get();
                if (isActivityAlive(candidate)) {
                    return candidate;
                }
            }
        }

        // 4. 回退：借助全局进度宿主获取当前活跃 Activity
        try {
            Activity a = io.github.lecret4.zreader.common.progress.GlobalProgressVisualHost.getInstance().getCurrentActivity();
            if (isActivityAlive(a)) {
                return a;
            }
        } catch (Throwable ignored) {}

        return null;
    }

    private Ao3CloudflareSolver() {}

    /**
     * 判断响应是否为 Cloudflare 拦截
     */
    public static boolean isCloudflareChallenge(int statusCode, String responseBody) {
        if (statusCode == 403 || statusCode == 503 || statusCode == 520 || statusCode == 522 || statusCode == 525 || statusCode == 418) {
            return true;
        }
        if (responseBody != null) {
            return responseBody.contains("_cf_chl_opt")
                    || responseBody.contains("Shields are up!")
                    || responseBody.contains("<title>Just a moment...</title>")
                    || responseBody.contains("challenges.cloudflare.com");
        }
        return false;
    }

    /**
     * 从 Cookie 头部字符串提取指定的 Cookie 值 (如 cf_clearance)
     */
    @Nullable
    public static String extractClearanceValue(@Nullable String cookieHeader) {
        if (cookieHeader == null || cookieHeader.isEmpty()) return null;
        String[] pairs = cookieHeader.split(";");
        for (String pair : pairs) {
            String[] kv = pair.trim().split("=", 2);
            if (kv.length == 2 && "cf_clearance".equalsIgnoreCase(kv[0].trim())) {
                String val = kv[1].trim();
                return val.isEmpty() ? null : val;
            }
        }
        return null;
    }

    /**
     * 在 UI 线程启动安全穿盾交互对话框
     */
    public void solve(@NonNull Context context, @NonNull String targetUrl, @NonNull Callback callback) {
        init(context);
        runOnMainThread(() -> {
            long now = System.currentTimeMillis();
            if (now - sLastSolveFinishTime < SOLVE_COOLDOWN_MS) {
                Log.d(TAG, "距离上次 Cloudflare 校验完成不足 " + SOLVE_COOLDOWN_MS + "ms (冷却期)，直接重试");
                callback.onSuccess();
                return;
            }

            synchronized (pendingCallbacks) {
                if (isSolving) {
                    Log.d(TAG, "已有正在执行的 Cloudflare 校验任务，加入等待回调队列");
                    pendingCallbacks.add(callback);
                    return;
                }
                isSolving = true;
                pendingCallbacks.add(callback);
            }

            Activity activity = findActivity(context);
            if (!isActivityAlive(activity)) {
                Log.e(TAG, "未找到可用前台 Activity，无法弹出安全验证对话框");
                notifyAllFailure(resolveStr(io.github.lecret4.zreader.R.string.ao3_cf_no_activity));
                return;
            }

            // 规范化目标 URL：若是下载接口或 API，在 WebView 内统一重定向至搜文页，避免触发文件下载器且保证顺利获得全域 cf_clearance
            String safeTargetUrl = targetUrl;
            if (safeTargetUrl.contains("/downloads/") || safeTargetUrl.contains("/autocomplete/")) {
                safeTargetUrl = "https://archiveofourown.org/works/search";
            }

            showChallengeDialog(activity, safeTargetUrl, new Callback() {
                @Override
                public void onSuccess() {
                    notifyAllSuccess();
                }

                @Override
                public void onFailure(String reason) {
                    notifyAllFailure(reason);
                }
            });
        });
    }

    private void notifyAllSuccess() {
        isSolving = false;
        sLastSolveFinishTime = System.currentTimeMillis();
        List<Callback> list;
        synchronized (pendingCallbacks) {
            list = new ArrayList<>(pendingCallbacks);
            pendingCallbacks.clear();
        }
        for (Callback cb : list) {
            try { cb.onSuccess(); } catch (Throwable ignored) {}
        }
    }

    private void notifyAllFailure(String reason) {
        isSolving = false;
        sLastSolveFinishTime = System.currentTimeMillis();
        List<Callback> list;
        synchronized (pendingCallbacks) {
            list = new ArrayList<>(pendingCallbacks);
            pendingCallbacks.clear();
        }
        for (Callback cb : list) {
            try { cb.onFailure(reason); } catch (Throwable ignored) {}
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void showChallengeDialog(Activity activity, String targetUrl, Callback callback) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        float density = activity.getResources().getDisplayMetrics().density;
        ThemePalette palette = ThemeManager.getInstance(activity).resolveAppPalette();

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(palette.cardBg);
        rootBg.setCornerRadius(16 * density);
        root.setBackground(rootBg);
        root.setClipToOutline(true);
        root.setPadding(0, 0, 0, (int) (12 * density));

        // 顶栏提示
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding((int) (18 * density), (int) (14 * density), (int) (18 * density), (int) (10 * density));
        header.setBackgroundColor(palette.surfaceBg);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(io.github.lecret4.zreader.R.string.ao3_cf_dialog_title);
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setTextColor(palette.primaryText);
        header.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(io.github.lecret4.zreader.R.string.ao3_cf_dialog_subtitle);
        tvSub.setTextSize(12f);
        tvSub.setTextColor(palette.textSecondary);
        tvSub.setPadding(0, (int) (4 * density), 0, 0);
        header.addView(tvSub);

        ProgressBar progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (3 * density)));
        progressBar.setProgressTintList(ColorStateList.valueOf(palette.accent));
        progressBar.setMax(100);

        root.addView(header);
        root.addView(progressBar);

        // WebView 容器
        FrameLayout webContainer = new FrameLayout(activity);
        int dialogHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.65);
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max((int) (480 * density), dialogHeight)
        );
        webContainer.setLayoutParams(webLp);

        WebView webView = new WebView(activity);
        webContainer.addView(webView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(webContainer);

        // 底栏操作（取消按钮）
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding((int) (16 * density), (int) (10 * density), (int) (16 * density), 0);

        Button btnCancel = new Button(activity);
        btnCancel.setText(io.github.lecret4.zreader.R.string.ao3_cf_btn_cancel);
        btnCancel.setTextSize(12f);
        btnCancel.setTextColor(palette.textSecondary);
        btnCancel.setBackgroundColor(Color.TRANSPARENT);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        footer.addView(btnCancel);

        root.addView(footer);

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.95), ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
            io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(activity, window);
        }

        // 配置 WebSettings
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(Ao3RealApiService.getUserAgent(activity));

        IStorageService storage = StorageManager.getInstance(activity);
        storage.prepareWebViewCookies(webView);

        // 关键防护 1：记录启动挑战前既有的旧凭据，并从应用内及 WebKit 中清除已失效的旧 cf_clearance
        // 彻底杜绝旧 Cookie 残留导致开局即被误判为“已拥有 clearance”而瞬间闪退
        String cookiesBefore = storage.getCookieHeaderFromWebKit("https://archiveofourown.org");
        final String initialClearance = extractClearanceValue(cookiesBefore);
        Log.d(TAG, "Starting CF challenge dialog. Initial clearance: " + (initialClearance != null ? (initialClearance.substring(0, Math.min(10, initialClearance.length())) + "...") : "null"));

        Ao3CookieManager.getInstance(activity).clearCfClearance();
        Ao3CookieManager.getInstance(activity).syncToWebKit();
        storage.expireWebKitCookie(Ao3CookieManager.AO3_DOMAIN, "cf_clearance");

        final boolean[] finishedSuccess = {false};
        final boolean[] isMaintenanceState = {false};
        final long dialogShowTime = System.currentTimeMillis();

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                super.onReceivedTitle(view, title);
                checkChallengeFinished(dialog, webView, storage, activity, finishedSuccess, isMaintenanceState, callback, initialClearance, dialogShowTime, tvTitle, tvSub, btnCancel);
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                checkChallengeFinished(dialog, webView, storage, activity, finishedSuccess, isMaintenanceState, callback, initialClearance, dialogShowTime, tvTitle, tvSub, btnCancel);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, android.webkit.WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                if (request != null && request.isForMainFrame()) {
                    checkChallengeFinished(dialog, webView, storage, activity, finishedSuccess, isMaintenanceState, callback, initialClearance, dialogShowTime, tvTitle, tvSub, btnCancel);
                }
            }
        });

        dialog.setOnDismissListener(d -> {
            try {
                webView.stopLoading();
                webView.destroy();
            } catch (Exception ignored) {}
            if (!finishedSuccess[0]) {
                if (isMaintenanceState[0]) {
                    callback.onFailure(REASON_MAINTENANCE);
                } else {
                    callback.onFailure(activity.getString(io.github.lecret4.zreader.R.string.ao3_cf_cancelled));
                }
            }
        });

        try {
            if (isActivityAlive(activity)) {
                dialog.show();
                webView.loadUrl(targetUrl);
                // 开启定时轮询检测（每 1200ms 检测一次 Cookie 与页面状态）
                startClearancePoller(dialog, webView, storage, activity, finishedSuccess, isMaintenanceState, callback, initialClearance, dialogShowTime, tvTitle, tvSub, btnCancel);
            } else {
                callback.onFailure(activity.getString(io.github.lecret4.zreader.R.string.ao3_cf_activity_closed));
            }
        } catch (Throwable e) {
            Log.e(TAG, "调起 Cloudflare 对话框异常", e);
            callback.onFailure(activity.getString(io.github.lecret4.zreader.R.string.ao3_cf_show_failed, e.getMessage()));
        }
    }

    private void startClearancePoller(Dialog dialog, WebView webView, IStorageService storage, Activity activity, boolean[] finishedSuccess, boolean[] isMaintenanceState, Callback callback, String initialClearance, long dialogShowTime, TextView tvTitle, TextView tvSub, Button btnCancel) {
        if (mainHandler == null) return;
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing() || finishedSuccess[0]) {
                    return;
                }
                checkChallengeFinished(dialog, webView, storage, activity, finishedSuccess, isMaintenanceState, callback, initialClearance, dialogShowTime, tvTitle, tvSub, btnCancel);
                if (dialog.isShowing() && !finishedSuccess[0] && mainHandler != null) {
                    mainHandler.postDelayed(this, 1200);
                }
            }
        }, 1200);
    }

    private void checkChallengeFinished(Dialog dialog, WebView webView, IStorageService storage, Activity activity, boolean[] finishedSuccess, boolean[] isMaintenanceState, Callback callback, String initialClearance, long dialogShowTime, TextView tvTitle, TextView tvSub, Button btnCancel) {
        if (finishedSuccess[0] || !dialog.isShowing()) return;

        String currentUrl = webView.getUrl();
        if (currentUrl == null || currentUrl.startsWith("about:")) {
            return;
        }

        // 1. 检查 Cookie 中是否已经产生与初始值不同的全新有效 cf_clearance
        String cookies = storage.getCookieHeaderFromWebKit("https://archiveofourown.org");
        String currentClearance = extractClearanceValue(cookies);
        boolean hasNewClearance = currentClearance != null
                && !currentClearance.trim().isEmpty()
                && !currentClearance.equals(initialClearance);

        // 2. 注入 JS 深度检查页面：优先检测 AO3 官网闭站维护，其次检测 Cloudflare 安全挑战
        webView.evaluateJavascript(
                "(function() {" +
                "  var title = document.title || '';" +
                "  var body = document.body ? (document.body.innerText || '') : '';" +
                "  var h2 = document.querySelector('h2') ? document.querySelector('h2').innerText : '';" +
                "  var isMaintenance = title.indexOf('Maintenance') !== -1 || " +
                "                      title.indexOf('down for maintenance') !== -1 || " +
                "                      body.indexOf('down for maintenance') !== -1 || " +
                "                      body.indexOf('Down for Maintenance') !== -1 || " +
                "                      body.indexOf('The archive is down') !== -1 || " +
                "                      body.indexOf('otwstatus.org') !== -1 || " +
                "                      body.indexOf('status.archiveofourown.org') !== -1 || " +
                "                      h2.indexOf('down for maintenance') !== -1;" +
                "  if (isMaintenance) return 'MAINTENANCE';" +
                "  var isChl = typeof window._cf_chl_opt !== 'undefined' || " +
                "              typeof window.turnstile !== 'undefined' || " +
                "              !!document.querySelector('script[src*=\"cdn-cgi/challenge-platform\"]') || " +
                "              !!document.querySelector('script[src*=\"challenges.cloudflare.com\"]') || " +
                "              !!document.querySelector('iframe[src*=\"challenges.cloudflare.com\"]') || " +
                "              !!document.querySelector('iframe[src*=\"challenge-platform\"]') || " +
                "              !!document.querySelector('#challenge-stage, #challenge-form, #challenge-running, #challenge-spinner, #turnstile-wrapper, .cf-turnstile') || " +
                "              title.indexOf('Shields are up') !== -1 || " +
                "              title.indexOf('Just a moment') !== -1 || " +
                "              title.indexOf('Attention Required') !== -1 || " +
                "              title.indexOf('Security Check') !== -1 || " +
                "              (title.indexOf('Cloudflare') !== -1 && title.indexOf('Archive of Our Own') === -1) || " +
                "              (body && (body.indexOf('Verifying you are human') !== -1 || " +
                "                        body.indexOf('Verify you are human') !== -1 || " +
                "                        body.indexOf('Cloudflare Ray ID') !== -1));" +
                "  var hasAo3Content = !isChl && !isMaintenance && !!document.querySelector('#main, #header, #footer, li.work, div.flash, form#work-filters, #outer, #inner, #works-index');" +
                "  if (isChl) return 'CHALLENGE';" +
                "  if (hasAo3Content) return 'AO3_LOADED';" +
                "  return 'WAITING';" +
                "})();",
                result -> {
                    if (finishedSuccess[0] || !dialog.isShowing()) return;
                    String status = result != null ? result.replace("\"", "") : "";
                    Log.d(TAG, "CF check status: " + status + ", hasNewClearance=" + hasNewClearance + ", url=" + currentUrl);

                    if ("MAINTENANCE".equals(status)) {
                        Log.w(TAG, "AO3 is down for maintenance, cannot treat as challenge passed");
                        if (!isMaintenanceState[0]) {
                            isMaintenanceState[0] = true;
                            activity.runOnUiThread(() -> {
                                tvTitle.setText(io.github.lecret4.zreader.R.string.ao3_cf_maintenance_title);
                                tvSub.setText(io.github.lecret4.zreader.R.string.ao3_cf_maintenance_subtitle);
                                btnCancel.setText(io.github.lecret4.zreader.R.string.ao3_cf_maintenance_ack);
                            });
                        }
                        return;
                    }

                    // 关键防护 2：最少展示时间门槛 (必须大于 1200ms)，绝不允许刚呼出就零延时闪退
                    long elapsed = System.currentTimeMillis() - dialogShowTime;
                    if (elapsed < 1200) {
                        return;
                    }

                    // 关键防护 3：严密判定通过条件
                    // 核心原则：严禁在 WAITING 或 CHALLENGE 状态下误判完成！
                    boolean isVerified = false;
                    if ("AO3_LOADED".equals(status)) {
                        // 真实 AO3 核心骨架已正常呈现
                        if (hasNewClearance || (currentClearance != null && !currentClearance.trim().isEmpty())) {
                            isVerified = true;
                        }
                    } else if (hasNewClearance && !"CHALLENGE".equals(status) && !"WAITING".equals(status)) {
                        isVerified = true;
                    }

                    if (isVerified) {
                        notifySuccess(dialog, activity, finishedSuccess, callback);
                    }
                }
        );
    }

    private static String resolveStr(@androidx.annotation.StringRes int resId, Object... args) {
        return io.github.lecret4.zreader.common.text.UiText.res(resId, args)
                .resolveOrNullContext(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext());
    }

    private void notifySuccess(Dialog dialog, Activity activity, boolean[] finishedSuccess, Callback callback) {
        if (finishedSuccess[0]) return;
        finishedSuccess[0] = true;
        Log.d(TAG, "Cloudflare challenge passed successfully!");

        // 同步并持久化最新 Cookie 到应用底层存储
        Ao3CookieManager.getInstance(activity).syncFromWebKit("https://archiveofourown.org");

        boolean hasClearanceNow = Ao3CookieManager.getInstance(activity).hasCfClearance();
        Log.d(TAG, "Clearance synced to Ao3CookieManager, hasCfClearance=" + hasClearanceNow);

        if (mainHandler != null) {
            mainHandler.postDelayed(() -> {
                try {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                } catch (Exception ignored) {}
                callback.onSuccess();
            }, 400);
        } else {
            callback.onSuccess();
        }
    }
}
