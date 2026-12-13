package io.github.lecret4.zreader.ao3.ui;

import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.ui.BaseActivity;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3CookieManager;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

/**
 * AO3 官网作品轻量全屏 WebView 页面 (Ao3OfficialWebActivity)
 * 职责：
 * 1. 供用户在内置浏览器中直接浏览作品官网页面与使用官网下载按钮；
 * 2. 同步当前已登录的 AO3 Cookie，避免官网登录态丢失；
 * 3. 无退出拦截弹窗，支持返回栈回退、复制当前链接、以及切换外部默认浏览器打开；
 * 4. 支持通过系统 DownloadManager 接管官网下载链接（如 EPUB/PDF 等）。
 */
public class Ao3OfficialWebActivity extends BaseActivity implements Themable {

    public static final String EXTRA_URL = "extra_url";
    public static final String EXTRA_TITLE = "extra_title";

    private String initialUrl;
    private String initialTitle;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnClose;
    private TextView tvTitle;
    private TextView tvUrl;
    private ImageButton btnWebBack;
    private ImageButton btnRefresh;
    private ImageButton btnCopyLink;
    private ImageButton btnOpenExternal;
    private View dividerToolbar;
    private ProgressBar progressBar;
    private WebView webView;

    @NonNull
    public static Intent createIntent(@NonNull Context context,
                                      @NonNull String url,
                                      @Nullable String title) {
        Intent intent = new Intent(context, Ao3OfficialWebActivity.class);
        intent.putExtra(EXTRA_URL, url);
        intent.putExtra(EXTRA_TITLE, title);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_official_web);

        readIntentExtras();
        if (initialUrl == null) {
            Toast.makeText(this, R.string.ao3_official_web_invalid_url, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        setupListeners();
        setupWebView();
        ThemeManager.getInstance(this).register(this);

        if (initialTitle != null && !initialTitle.isEmpty() && tvTitle != null) {
            tvTitle.setText(initialTitle);
        }
        if (tvUrl != null) {
            tvUrl.setText(initialUrl);
        }
        webView.loadUrl(initialUrl);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ThemeManager.getInstance(this).unregister(this);
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.setDownloadListener(null);
                webView.setWebChromeClient(null);
                webView.setWebViewClient(new WebViewClient());
                ViewParent parent = webView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(webView);
                }
                webView.destroy();
            } catch (Throwable ignored) {
            }
            webView = null;
        }
        super.onDestroy();
    }

    private void readIntentExtras() {
        Intent intent = getIntent();
        if (intent == null) return;
        String rawUrl = intent.getStringExtra(EXTRA_URL);
        if (rawUrl != null && !rawUrl.trim().isEmpty()) {
            initialUrl = rawUrl.trim();
        }
        String rawTitle = intent.getStringExtra(EXTRA_TITLE);
        if (rawTitle != null && !rawTitle.trim().isEmpty()) {
            initialTitle = rawTitle.trim();
        }
    }

    private void initViews() {
        rootView = findViewById(R.id.page_official_web_root);
        toolbarContainer = findViewById(R.id.toolbar_official_web_container);
        btnClose = findViewById(R.id.btn_official_web_close);
        tvTitle = findViewById(R.id.tv_official_web_title);
        tvUrl = findViewById(R.id.tv_official_web_url);
        btnWebBack = findViewById(R.id.btn_official_web_back);
        btnRefresh = findViewById(R.id.btn_official_web_refresh);
        btnCopyLink = findViewById(R.id.btn_official_web_copy);
        btnOpenExternal = findViewById(R.id.btn_official_web_open_external);
        dividerToolbar = findViewById(R.id.divider_official_web_toolbar);
        progressBar = findViewById(R.id.pb_official_web_loading);
        webView = findViewById(R.id.webview_official_work);
        updateWebBackButtonState();
    }

    private void setupListeners() {
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> finish());
        }
        if (btnWebBack != null) {
            btnWebBack.setOnClickListener(v -> {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                }
            });
        }
        if (btnRefresh != null) {
            btnRefresh.setOnClickListener(v -> {
                if (webView != null) {
                    webView.reload();
                }
            });
        }
        if (btnCopyLink != null) {
            btnCopyLink.setOnClickListener(v -> Ao3WorkLinkHelper.copyUrl(this, getCurrentDisplayUrl()));
        }
        if (btnOpenExternal != null) {
            btnOpenExternal.setOnClickListener(v -> Ao3WorkLinkHelper.openInDefaultBrowser(this, getCurrentDisplayUrl()));
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });
    }

    @NonNull
    private String getCurrentDisplayUrl() {
        String webUrl = webView != null ? webView.getUrl() : null;
        if (webUrl != null && !webUrl.trim().isEmpty()) {
            return webUrl.trim();
        }
        return initialUrl != null ? initialUrl : "";
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(Ao3RealApiService.getUserAgent(this));

        StorageManager.getInstance(this).prepareWebViewCookies(webView);
        Ao3CookieManager.getInstance(this).syncToWebKit();

        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            handleWebDownload(url, userAgent, contentDisposition, mimetype);
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar == null) return;
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                super.onReceivedTitle(view, title);
                if (tvTitle != null && title != null && !title.trim().isEmpty() && !"about:blank".equals(title.trim())) {
                    tvTitle.setText(title.trim());
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Throwable ignored) {
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (tvUrl != null && url != null) {
                    tvUrl.setText(url);
                }
                updateWebBackButtonState();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (tvUrl != null && url != null) {
                    tvUrl.setText(url);
                }
                updateWebBackButtonState();
            }
        });
    }

    private void handleWebDownload(@Nullable String url,
                                     @Nullable String userAgent,
                                     @Nullable String contentDisposition,
                                     @Nullable String mimetype) {
        if (url == null || url.trim().isEmpty()) return;
        String cleanUrl = url.trim();
        try {
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(cleanUrl));
            String fileName = URLUtil.guessFileName(cleanUrl, contentDisposition, mimetype);
            if (mimetype != null && !mimetype.trim().isEmpty()) {
                request.setMimeType(mimetype);
            }
            String cookie = CookieManager.getInstance().getCookie(cleanUrl);
            if (cookie != null && !cookie.isEmpty()) {
                request.addRequestHeader("Cookie", cookie);
            }
            if (userAgent != null && !userAgent.isEmpty()) {
                request.addRequestHeader("User-Agent", userAgent);
            }
            request.setTitle(fileName);
            request.setDescription(cleanUrl);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);

            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null) {
                dm.enqueue(request);
                Toast.makeText(this, getString(R.string.ao3_official_web_download_started, fileName), Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (Throwable ignored) {
        }
        Ao3WorkLinkHelper.openInDefaultBrowser(this, cleanUrl);
    }

    private void updateWebBackButtonState() {
        if (btnWebBack == null) return;
        boolean canGoBack = webView != null && webView.canGoBack();
        btnWebBack.setEnabled(canGoBack);
        btnWebBack.setAlpha(canGoBack ? 1.0f : 0.32f);
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnClose, btnWebBack, btnRefresh, btnCopyLink, btnOpenExternal);
        ThemeBinder.bindTextColor(palette.primaryText, tvTitle);
        ThemeBinder.bindTextColor(palette.textMuted, tvUrl);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar);

        if (progressBar != null) {
            progressBar.setProgressTintList(ColorStateList.valueOf(palette.accent));
            progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.divider));
        }
    }
}
