package io.github.lecret4.zreader.profile.dialog;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3CookieManager;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.ao3.network.Ao3SessionManager;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * AO3 内置 WebView 登录对话框 (Ao3LoginDialog)
 * 职责：
 * 1. 弹出拟真 WebView 容器直接加载 AO3 官方登录页 (https://archiveofourown.org/users/login)；
 * 2. 监听页面重定向与 Cookie 变化，登录成功后自动捕获 _otwarchive_session 等核心凭据；
 * 3. 验证登录态 Cookie 已落入 Ao3CookieManager 后，提取当前登录用户名并同步至 Ao3SessionManager；
 * 4. 支持手动完成确认与取消。
 */
public class Ao3LoginDialog {

    private static final String TAG = "Ao3LoginDialog";
    private static final String LOGIN_URL = "https://archiveofourown.org/users/login";
    private static final long POLL_INTERVAL_MS = 1000L;

    private static final String LOGIN_STATE_CHECK_JS =
            "(function() {" +
            "  var title = document.title || '';" +
            "  var bodyText = document.body ? (document.body.innerText || '') : '';" +
            "  var isChallenge = typeof window._cf_chl_opt !== 'undefined' ||" +
            "      typeof window.turnstile !== 'undefined' ||" +
            "      !!document.querySelector('script[src*=\"cdn-cgi/challenge-platform\"], script[src*=\"challenges.cloudflare.com\"], iframe[src*=\"challenges.cloudflare.com\"], iframe[src*=\"challenge-platform\"], #challenge-stage, #challenge-form, #challenge-running, #challenge-spinner, #turnstile-wrapper, .cf-turnstile') ||" +
            "      title.indexOf('Just a moment') !== -1 ||" +
            "      title.indexOf('Shields are up') !== -1 ||" +
            "      title.indexOf('Attention Required') !== -1 ||" +
            "      (bodyText && (bodyText.indexOf('Verifying you are human') !== -1 || bodyText.indexOf('Verify you are human') !== -1));" +
            "  var greeting = document.querySelector('#greeting, li.user.dropdown');" +
            "  var logoutLink = document.querySelector('#greeting a[href*=\"/users/logout\"], #greeting form[action*=\"/users/logout\"], #header a[href*=\"/users/logout\"], #header form[action*=\"/users/logout\"], a[href*=\"/users/logout\"], form[action*=\"/users/logout\"]');" +
            "  if (!logoutLink && greeting) {" +
            "    var gBtns = greeting.querySelectorAll('a, button, input[type=\"submit\"]');" +
            "    for (var k = 0; k < gBtns.length; k++) {" +
            "      var lbl = (gBtns[k].innerText || gBtns[k].textContent || gBtns[k].value || '').trim().toLowerCase();" +
            "      if (lbl === 'log out' || lbl === 'sign out') {" +
            "        logoutLink = gBtns[k];" +
            "        break;" +
            "      }" +
            "    }" +
            "  }" +
            "  var hasLogout = !!logoutLink;" +
            "  var user = '';" +
            "  var blacklist = ['password', 'login', 'logout', 'new', 'edit', 'sign_in', 'sign_up', 'users', 'sessions', 'confirm_logout'];" +
            "  function isAllowedUser(u) {" +
            "    if (!u) return false;" +
            "    var clean = u.trim();" +
            "    if (!clean) return false;" +
            "    return blacklist.indexOf(clean.toLowerCase()) === -1;" +
            "  }" +
            "  var meta = document.querySelector('meta[name=\"current-user\"]');" +
            "  if (meta && meta.getAttribute('content') && isAllowedUser(meta.getAttribute('content'))) {" +
            "    user = meta.getAttribute('content').trim();" +
            "  }" +
            "  function extractFromAnchors(root) {" +
            "    if (!root) return '';" +
            "    var anchors = root.querySelectorAll('a[href*=\"/users/\"]');" +
            "    for (var i = 0; i < anchors.length; i++) {" +
            "      var a = anchors[i];" +
            "      if (a.closest && a.closest('#login, #small_login')) continue;" +
            "      var href = a.getAttribute('href') || '';" +
            "      var mHref = href.match(/\\/users\\/([^/?#]+)/);" +
            "      if (mHref) {" +
            "        var candidate = '';" +
            "        try { candidate = decodeURIComponent(mHref[1]).trim(); } catch (e) { candidate = mHref[1].trim(); }" +
            "        if (isAllowedUser(candidate)) return candidate;" +
            "      }" +
            "      var rawText = (a.innerText || a.textContent || '').trim();" +
            "      var mGreet = rawText.match(/\\bHi,\\s*([^!\\r\\n]+?)(?:!|\\r|\\n|$)/i);" +
            "      if (mGreet && isAllowedUser(mGreet[1])) return mGreet[1].trim();" +
            "    }" +
            "    return '';" +
            "  }" +
            "  if (!user && greeting) user = extractFromAnchors(greeting);" +
            "  if (!user && greeting) {" +
            "    var gText = (greeting.innerText || greeting.textContent || '').trim();" +
            "    var mText = gText.match(/\\bHi,\\s*([^!\\r\\n]+?)(?:!|\\r|\\n|$)/i);" +
            "    if (mText && isAllowedUser(mText[1])) user = mText[1].trim();" +
            "  }" +
            "  if (!user && hasLogout) {" +
            "    user = extractFromAnchors(document.querySelector('#header'));" +
            "  }" +
            "  var pathname = (window.location.pathname || '').replace(/\\/+$/, '');" +
            "  if (!user && hasLogout) {" +
            "    var mPath = pathname.match(/^\\/users\\/([^/?#]+)/);" +
            "    if (mPath) {" +
            "      var pUser = '';" +
            "      try { pUser = decodeURIComponent(mPath[1]).trim(); } catch (e) { pUser = mPath[1].trim(); }" +
            "      if (isAllowedUser(pUser)) user = pUser;" +
            "    }" +
            "  }" +
            "  var isLoginPath = /^\\/users\\/(?:login|sign_in)$/i.test(pathname) || /^\\/login$/i.test(pathname);" +
            "  var hasMainLoginForm = !!document.querySelector('#main form[action*=\"/users/login\"], #login form[action*=\"/users/login\"], form#new_user[action*=\"/users/login\"]');" +
            "  var hasHeaderLoginBox = !!document.querySelector('#header #login, #header #small_login');" +
            "  var authenticated = !isChallenge && (!isLoginPath || (hasLogout && !hasMainLoginForm)) && (hasLogout || (!!greeting && !hasHeaderLoginBox)) && !!user;" +
            "  return JSON.stringify({ authenticated: authenticated, user: user, hasLogout: hasLogout, isLogin: isLoginPath && !hasLogout, isChallenge: isChallenge });" +
            "})();";

    public static final class LoginEvalState {
        public final boolean authenticated;
        @NonNull
        public final String username;
        public final boolean isLogin;
        public final boolean isChallenge;

        public LoginEvalState(boolean authenticated, @NonNull String username, boolean isLogin, boolean isChallenge) {
            this.authenticated = authenticated;
            this.username = username;
            this.isLogin = isLogin;
            this.isChallenge = isChallenge;
        }
    }

    @NonNull
    public static LoginEvalState parseLoginEvalResult(@Nullable String jsonResult) {
        if (jsonResult == null || jsonResult.isEmpty() || "null".equals(jsonResult)) {
            return new LoginEvalState(false, "", false, false);
        }
        try {
            Object parsed = new JSONTokener(jsonResult).nextValue();
            JSONObject obj = (parsed instanceof JSONObject)
                    ? (JSONObject) parsed
                    : new JSONObject(String.valueOf(parsed));
            boolean authenticated = obj.optBoolean("authenticated", false);
            String cleanUser = obj.optString("user", "").trim();
            boolean isLogin = obj.optBoolean("isLogin", false);
            boolean isChallenge = obj.optBoolean("isChallenge", false);
            if (!Ao3SessionManager.isValidUsername(cleanUser)) {
                cleanUser = "";
                authenticated = false;
            }
            return new LoginEvalState(authenticated, cleanUser, isLogin, isChallenge);
        } catch (Exception e) {
            try {
                Log.w(TAG, "Failed parsing login evaluation result: " + jsonResult, e);
            } catch (Throwable ignored) {}
            return new LoginEvalState(false, "", false, false);
        }
    }

    @NonNull
    static Set<String> collectSyncCandidateUrls(@Nullable String currentUrl) {
        Set<String> urls = new LinkedHashSet<>();
        urls.add("https://archiveofourown.org");
        if (currentUrl != null && !currentUrl.trim().isEmpty()) {
            try {
                Uri uri = Uri.parse(currentUrl.trim());
                String scheme = uri.getScheme();
                String host = uri.getHost();
                if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                        && host != null
                        && (host.endsWith("archiveofourown.org") || host.endsWith("transformativeworks.org"))) {
                    urls.add(currentUrl.trim());
                    urls.add("https://" + host);
                }
            } catch (Throwable ignored) {}
        }
        return urls;
    }

    public interface LoginCallback {
        void onSuccess(@NonNull String username);
        void onCancelled();
        void onFailure(@NonNull String error);
    }

    @SuppressLint("SetJavaScriptEnabled")
    public static void show(@NonNull Activity activity, @NonNull LoginCallback callback) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(false);

        float density = activity.getResources().getDisplayMetrics().density;
        ThemePalette palette = ThemeManager.getInstance(activity).resolveAppPalette();

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(palette.cardBg);
        rootBg.setCornerRadius(16 * density);
        rootBg.setStroke((int) Math.max(1f, density), palette.divider);
        root.setBackground(rootBg);
        root.setClipToOutline(true);

        // 顶栏标题
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding((int) (18 * density), (int) (14 * density), (int) (18 * density), (int) (12 * density));
        header.setBackgroundColor(palette.surfaceBg);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(R.string.ao3_login_title);
        tvTitle.setTextSize(15.5f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(palette.primaryText);
        header.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(R.string.ao3_login_subtitle);
        tvSub.setTextSize(12f);
        tvSub.setTextColor(palette.textSecondary);
        tvSub.setPadding(0, (int) (4 * density), 0, 0);
        header.addView(tvSub);

        View headerDivider = new View(activity);
        headerDivider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) Math.max(1f, density)));
        headerDivider.setBackgroundColor(palette.divider);

        ProgressBar progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (3 * density)));
        progressBar.setProgressTintList(ColorStateList.valueOf(palette.accent));
        progressBar.setMax(100);

        root.addView(header);
        root.addView(headerDivider);
        root.addView(progressBar);

        // WebView 容器
        FrameLayout webContainer = new FrameLayout(activity);
        int dialogHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.68);
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max((int) (440 * density), dialogHeight)
        );
        webContainer.setLayoutParams(webLp);

        WebView webView = new WebView(activity);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webContainer.addView(webView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(webContainer);

        View footerDivider = new View(activity);
        footerDivider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) Math.max(1f, density)));
        footerDivider.setBackgroundColor(palette.divider);
        root.addView(footerDivider);

        // 底栏操作按钮行
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(palette.cardBg);
        footer.setPadding((int) (14 * density), (int) (6 * density), (int) (14 * density), (int) (6 * density));

        MaterialButton btnCancel = new MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle);
        btnCancel.setText(R.string.common_cancel);
        btnCancel.setAllCaps(false);
        btnCancel.setTextSize(13f);
        btnCancel.setTextColor(palette.textSecondary);

        MaterialButton btnManualSync = new MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle);
        btnManualSync.setText(R.string.ao3_login_manual_sync);
        btnManualSync.setAllCaps(false);
        btnManualSync.setTextSize(13f);
        btnManualSync.setTypeface(null, Typeface.BOLD);
        btnManualSync.setTextColor(palette.accent);

        footer.addView(btnCancel);
        footer.addView(btnManualSync);
        root.addView(footer);

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.95), ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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

        // 打开登录页前仅保留防盾等非会话 Cookie，清理旧 guest/过期会话 Cookie 以防与新登录 Cookie 冲突
        Ao3CookieManager.getInstance(activity).prepareWebKitForLogin();

        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final boolean[] isCompleted = {false};
        final boolean[] isAutoEvalInFlight = {false};
        final boolean[] hasRetriedCookieSync = {false};

        Runnable[] syncActionHolder = new Runnable[1];
        java.util.function.Consumer<Boolean> performSync = (isManualClick) -> {
            if (isCompleted[0] || !dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            final boolean manual = Boolean.TRUE.equals(isManualClick);
            if (!manual) {
                if (isAutoEvalInFlight[0]) {
                    return;
                }
                isAutoEvalInFlight[0] = true;
            }

            webView.evaluateJavascript(
                    LOGIN_STATE_CHECK_JS,
                    jsonResult -> {
                        if (!manual) {
                            isAutoEvalInFlight[0] = false;
                        }
                        if (isCompleted[0] || !dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }

                        LoginEvalState state = parseLoginEvalResult(jsonResult);
                        if (!state.isChallenge && !state.isLogin && state.authenticated && !state.username.isEmpty()) {
                            storage.flushWebKitCookies();
                            Ao3CookieManager ao3CookieManager = Ao3CookieManager.getInstance(activity);
                            String currentUrl = webView.getUrl();
                            boolean hasSessionCookie = ao3CookieManager.commitLoginCookiesFromWebKit(
                                    collectSyncCandidateUrls(currentUrl));

                            if (hasSessionCookie) {
                                isCompleted[0] = true;
                                mainHandler.removeCallbacksAndMessages(null);
                                Ao3SessionManager.getInstance(activity).updateUsername(state.username);
                                try {
                                    if (dialog.isShowing()) dialog.dismiss();
                                } catch (Exception ignored) {}
                                callback.onSuccess(state.username);
                            } else if (manual) {
                                Toast.makeText(activity, R.string.ao3_login_cookie_missing_toast, Toast.LENGTH_SHORT).show();
                            } else if (!hasRetriedCookieSync[0] && syncActionHolder[0] != null) {
                                hasRetriedCookieSync[0] = true;
                                mainHandler.postDelayed(syncActionHolder[0], 350L);
                            }
                        } else if (manual) {
                            Toast.makeText(activity, R.string.ao3_login_not_logged_in_toast, Toast.LENGTH_SHORT).show();
                        } else {
                            Log.d(TAG, "Waiting for user to submit login on AO3...");
                        }
                    }
            );
        };
        syncActionHolder[0] = () -> performSync.accept(false);

        Runnable pollRunnable = new Runnable() {
            @Override
            public void run() {
                if (isCompleted[0] || !dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                performSync.accept(false);
                if (!isCompleted[0] && dialog.isShowing()) {
                    mainHandler.postDelayed(this, POLL_INTERVAL_MS);
                }
            }
        };

        btnManualSync.setOnClickListener(v -> performSync.accept(true));
        btnCancel.setOnClickListener(v -> dialog.dismiss());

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
                String url = view != null ? view.getUrl() : null;
                if (url != null && !url.startsWith("about:")) {
                    performSync.accept(false);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                return !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                Log.d(TAG, "Login WebView onPageFinished: " + url);
                if (url != null && !url.startsWith("about:")) {
                    performSync.accept(false);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request == null || request.isForMainFrame()) {
                    CharSequence desc = (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && error != null)
                            ? error.getDescription() : null;
                    io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordNetworkError(
                            UiText.res(R.string.error_src_ao3_login_page),
                            desc != null ? UiText.raw(desc.toString()) : UiText.res(R.string.error_msg_ao3_login_load_failed)
                    );
                }
            }
        });

        dialog.setOnDismissListener(d -> {
            mainHandler.removeCallbacksAndMessages(null);
            try {
                webView.stopLoading();
                webView.destroy();
            } catch (Exception ignored) {}
            if (!isCompleted[0]) {
                callback.onCancelled();
            }
        });

        try {
            dialog.show();
            webView.requestFocus(View.FOCUS_DOWN);
            webView.loadUrl(LOGIN_URL);
            mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS);
        } catch (Throwable e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_ao3_login_dialog),
                    UiText.res(R.string.error_msg_ao3_login_open_failed),
                    e);
            Log.e(TAG, "Error showing AO3 login dialog", e);
            callback.onFailure(activity.getString(R.string.ao3_login_open_failed_callback, e.getMessage()));
        }
    }
}
