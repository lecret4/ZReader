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

        // 先将底层已有默认或防盾 Cookie 同步到 WebKit
        Ao3CookieManager.getInstance(activity).syncToWebKit();

        final boolean[] isCompleted = {false};
        final boolean[] hasRetriedCookieSync = {false};

        Runnable[] syncActionHolder = new Runnable[1];
        java.util.function.Consumer<Boolean> performSync = (isManualClick) -> {
            if (isCompleted[0] || !dialog.isShowing()) return;

            storage.flushWebKitCookies();

            Ao3CookieManager ao3CookieManager = Ao3CookieManager.getInstance(activity);
            ao3CookieManager.syncFromWebKit("https://archiveofourown.org");
            String currentUrl = webView.getUrl();
            if (currentUrl != null && currentUrl.contains("archiveofourown.org")) {
                ao3CookieManager.syncFromWebKit(currentUrl);
            }

            // 提取用户名与登录特征（优先 meta -> /users/<name> 链接 -> 问候语文本）
            webView.evaluateJavascript(
                    "(function() {" +
                    "  var greeting = document.querySelector('#greeting, li.user.dropdown');" +
                    "  var logoutLink = document.querySelector('a[href*=\"/users/logout\"], form[action*=\"/users/logout\"]');" +
                    "  var hasLogout = !!logoutLink;" +
                    "  var user = '';" +
                    "  var blacklist = ['password', 'login', 'logout', 'new', 'edit', 'sign_in', 'sign_up', 'users'];" +
                    "  var meta = document.querySelector('meta[name=\"current-user\"]');" +
                    "  if (meta && meta.getAttribute('content')) {" +
                    "    var mVal = meta.getAttribute('content').trim();" +
                    "    if (mVal && blacklist.indexOf(mVal.toLowerCase()) === -1) user = mVal;" +
                    "  }" +
                    "  if (!user && greeting) {" +
                    "    var anchors = greeting.querySelectorAll('a[href*=\"/users/\"]');" +
                    "    for (var i = 0; i < anchors.length; i++) {" +
                    "      var a = anchors[i];" +
                    "      var href = a.getAttribute('href') || '';" +
                    "      var mHref = href.match(/\\/users\\/([^/?#]+)/);" +
                    "      var candidate = '';" +
                    "      if (mHref) {" +
                    "        try { candidate = decodeURIComponent(mHref[1]).trim(); } catch (e) { candidate = mHref[1].trim(); }" +
                    "      }" +
                    "      if (candidate && blacklist.indexOf(candidate.toLowerCase()) === -1) {" +
                    "        user = candidate;" +
                    "        break;" +
                    "      }" +
                    "      var rawText = (a.innerText || a.textContent || '').trim();" +
                    "      var mGreet = rawText.match(/Hi,\\s*([^\\s!]+)/i);" +
                    "      if (mGreet) {" +
                    "        var gVal = mGreet[1].trim();" +
                    "        if (gVal && blacklist.indexOf(gVal.toLowerCase()) === -1) {" +
                    "          user = gVal;" +
                    "          break;" +
                    "        }" +
                    "      }" +
                    "    }" +
                    "  }" +
                    "  var isLogin = window.location.pathname.indexOf('/users/login') !== -1 || window.location.pathname.indexOf('/users/sign_in') !== -1;" +
                    "  var hasLoginLink = !!document.querySelector('#login a[href*=\"/users/login\"], #header a[href*=\"/users/login\"]');" +
                    "  var authenticated = (hasLogout || (!!greeting && !hasLoginLink)) && !!user;" +
                    "  return JSON.stringify({ authenticated: authenticated, user: user, hasLogout: hasLogout, isLogin: isLogin });" +
                    "})();",
                    jsonResult -> {
                        if (isCompleted[0] || !dialog.isShowing()) return;

                        boolean authenticated = false;
                        String cleanUser = "";
                        boolean isLogin = false;
                        if (jsonResult != null && !jsonResult.equals("null") && !jsonResult.isEmpty()) {
                            try {
                                String unescaped = jsonResult.startsWith("\"") && jsonResult.endsWith("\"")
                                        ? new JSONTokener(jsonResult).nextValue().toString()
                                        : jsonResult;
                                JSONObject obj = new JSONObject(unescaped);
                                authenticated = obj.optBoolean("authenticated", false);
                                cleanUser = obj.optString("user", "").trim();
                                isLogin = obj.optBoolean("isLogin", false);
                            } catch (Exception ignored) {}
                        }

                        if (!Ao3SessionManager.isValidUsername(cleanUser)) {
                            cleanUser = "";
                            authenticated = false;
                        }

                        // 再次确认 WebKit 已经写入核心登录态 Cookie (_otwarchive_session)
                        storage.flushWebKitCookies();
                        ao3CookieManager.syncFromWebKit("https://archiveofourown.org");
                        boolean hasSessionCookie = ao3CookieManager.hasSessionCookie();

                        if (!isLogin && authenticated && !cleanUser.isEmpty() && hasSessionCookie) {
                            isCompleted[0] = true;
                            Ao3SessionManager.getInstance(activity).updateUsername(cleanUser);
                            try {
                                if (dialog.isShowing()) dialog.dismiss();
                            } catch (Exception ignored) {}
                            callback.onSuccess(cleanUser);
                        } else if (!isLogin && authenticated && !cleanUser.isEmpty() && !hasSessionCookie) {
                            if (Boolean.TRUE.equals(isManualClick)) {
                                Toast.makeText(activity, R.string.ao3_login_cookie_missing_toast, Toast.LENGTH_SHORT).show();
                            } else if (!hasRetriedCookieSync[0] && syncActionHolder[0] != null) {
                                hasRetriedCookieSync[0] = true;
                                webView.postDelayed(syncActionHolder[0], 350L);
                            }
                        } else if (Boolean.TRUE.equals(isManualClick)) {
                            Toast.makeText(activity, R.string.ao3_login_not_logged_in_toast, Toast.LENGTH_SHORT).show();
                        } else {
                            Log.d(TAG, "Waiting for user to submit login on AO3...");
                        }
                    }
            );
        };
        syncActionHolder[0] = () -> performSync.accept(false);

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
                Ao3CookieManager.getInstance(activity).syncFromWebKit("https://archiveofourown.org");

                if (url != null && !url.contains("/users/login") && !url.contains("/users/sign_in") && !url.startsWith("about:")) {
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
