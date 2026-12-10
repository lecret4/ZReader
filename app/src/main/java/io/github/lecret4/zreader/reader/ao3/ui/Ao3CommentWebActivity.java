package io.github.lecret4.zreader.reader.ao3.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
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
import androidx.appcompat.app.AlertDialog;
import io.github.lecret4.zreader.common.ui.BaseActivity;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3CookieManager;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;

/**
 * AO3 官网评论区全屏 WebView 页面 (Ao3CommentWebActivity)
 * 职责：
 * 1. 以全屏 Activity 形式承载完整 WebView，不再使用弹出小窗；
 * 2. 直接定向至指定作品与章节的评论区（多章作品在缺少 chapterId 时先经官方 /navigate 自动定位对应章节）；
 * 3. 不对页面内容、登录、人机验证或链接跳转做任何检测与限制，允许用户自由访问官网；
 * 4. 退出此页面（点击关闭按键或系统返回键/侧滑手势）时，统一弹出 ZReaderConfirmDialog 二次确认，防止误触丢失已键入评论。
 */
public class Ao3CommentWebActivity extends BaseActivity implements Themable {

    public static final String EXTRA_WORK_ID = "extra_work_id";
    public static final String EXTRA_CHAPTER_ID = "extra_chapter_id";
    public static final String EXTRA_CHAPTER_INDEX = "extra_chapter_index";
    public static final String EXTRA_TOTAL_CHAPTER_COUNT = "extra_total_chapter_count";
    public static final String EXTRA_SHELF_ID = "extra_shelf_id";
    public static final String EXTRA_BOOK_URI = "extra_book_uri";

    private String workId;
    @Nullable
    private String resolvedChapterId;
    private int chapterIndex;
    private int totalChapterCount;
    @Nullable
    private String shelfId;
    @Nullable
    private String bookUri;

    private boolean pendingChapterResolve = false;
    private boolean hasScrolledToCommentSection = false;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnClose;
    private TextView tvTitle;
    private TextView tvUrl;
    private ImageButton btnWebBack;
    private ImageButton btnRefresh;
    private View dividerToolbar;
    private ProgressBar progressBar;
    private WebView webView;

    @Nullable
    private ThemePalette currentPalette;
    @Nullable
    private AlertDialog exitConfirmDialog;

    @NonNull
    public static Intent createIntent(@NonNull Context context,
                                      @NonNull String workId,
                                      @Nullable String chapterId,
                                      int chapterIndex,
                                      int totalChapterCount,
                                      @Nullable String shelfId,
                                      @Nullable String bookUri) {
        Intent intent = new Intent(context, Ao3CommentWebActivity.class);
        intent.putExtra(EXTRA_WORK_ID, workId);
        intent.putExtra(EXTRA_CHAPTER_ID, chapterId);
        intent.putExtra(EXTRA_CHAPTER_INDEX, chapterIndex);
        intent.putExtra(EXTRA_TOTAL_CHAPTER_COUNT, totalChapterCount);
        intent.putExtra(EXTRA_SHELF_ID, shelfId);
        intent.putExtra(EXTRA_BOOK_URI, bookUri);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_comment_web);

        readIntentExtras();
        if (workId == null) {
            Toast.makeText(this, R.string.ao3_comment_guide_no_work_id_toast, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        setupListeners();
        setupWebView();
        ThemeManager.getInstance(this).register(this);

        String initialUrl = Ao3CommentUrlHelper.resolveInitialUrl(workId, resolvedChapterId, totalChapterCount);
        pendingChapterResolve = (resolvedChapterId == null && totalChapterCount > 1);
        if (initialUrl != null) {
            tvUrl.setText(initialUrl);
            webView.loadUrl(initialUrl);
        }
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
        if (exitConfirmDialog != null && exitConfirmDialog.isShowing()) {
            exitConfirmDialog.dismiss();
        }
        exitConfirmDialog = null;
        ThemeManager.getInstance(this).unregister(this);

        if (webView != null) {
            try {
                webView.stopLoading();
                webView.setWebChromeClient(null);
                webView.setWebViewClient(new WebViewClient());
                ViewParent parent = webView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(webView);
                }
                webView.destroy();
            } catch (Throwable ignored) {}
            webView = null;
        }
        super.onDestroy();
    }

    private void readIntentExtras() {
        Intent intent = getIntent();
        if (intent == null) return;
        workId = Ao3CommentUrlHelper.normalizeId(intent.getStringExtra(EXTRA_WORK_ID));
        resolvedChapterId = Ao3CommentUrlHelper.normalizeId(intent.getStringExtra(EXTRA_CHAPTER_ID));
        chapterIndex = Math.max(0, intent.getIntExtra(EXTRA_CHAPTER_INDEX, 0));
        totalChapterCount = Math.max(1, intent.getIntExtra(EXTRA_TOTAL_CHAPTER_COUNT, 1));
        shelfId = intent.getStringExtra(EXTRA_SHELF_ID);
        bookUri = intent.getStringExtra(EXTRA_BOOK_URI);
    }

    private void initViews() {
        rootView = findViewById(R.id.page_comment_web_root);
        toolbarContainer = findViewById(R.id.toolbar_comment_web_container);
        btnClose = findViewById(R.id.btn_comment_web_close);
        tvTitle = findViewById(R.id.tv_comment_web_title);
        tvUrl = findViewById(R.id.tv_comment_web_url);
        btnWebBack = findViewById(R.id.btn_comment_web_back);
        btnRefresh = findViewById(R.id.btn_comment_web_refresh);
        dividerToolbar = findViewById(R.id.divider_comment_web_toolbar);
        progressBar = findViewById(R.id.pb_comment_web_loading);
        webView = findViewById(R.id.webview_official_comments);
        updateWebBackButtonState();
    }

    private void setupListeners() {
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> showExitConfirmDialog());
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

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                showExitConfirmDialog();
            }
        });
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

        io.github.lecret4.zreader.storage.StorageManager.getInstance(this).prepareWebViewCookies(webView);
        Ao3CookieManager.getInstance(this).syncToWebKit();

        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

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
                } catch (Throwable ignored) {}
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

                if (isFinishing() || isDestroyed() || view == null) return;

                if (pendingChapterResolve && Ao3CommentUrlHelper.isNavigatePageUrl(url, workId)) {
                    resolveChapterFromNavigatePage(view);
                } else if (!hasScrolledToCommentSection
                        && Ao3CommentUrlHelper.isTargetCommentPageUrl(url, workId, resolvedChapterId)) {
                    scrollToCommentSectionOnce(view);
                }
            }
        });
    }

    private void resolveChapterFromNavigatePage(@NonNull WebView view) {
        String safeWorkPathToken = JSONObject.quote("/works/" + workId + "/chapters/");
        String js = "(function() {"
                + "  var isAo3 = !!document.querySelector('#outer #header, #main .chapters-index, ol.chapter.index');"
                + "  if (!isAo3) return JSON.stringify({ ready: false, ids: [] });"
                + "  var links = document.querySelectorAll(\"ol.chapter.index li a[href*='/chapters/'], ol.index li a[href*='/chapters/'], .chapters-index li a[href*='/chapters/']\");"
                + "  if (!links || links.length === 0) {"
                + "    links = document.querySelectorAll('a[href*=' + " + safeWorkPathToken + " + ']');"
                + "  }"
                + "  var ids = [];"
                + "  for (var i = 0; i < links.length; i++) {"
                + "    var href = links[i].getAttribute('href') || '';"
                + "    var m = href.match(/\\/chapters\\/(\\d+)/);"
                + "    if (m && ids.indexOf(m[1]) === -1) ids.push(m[1]);"
                + "  }"
                + "  return JSON.stringify({ ready: true, ids: ids });"
                + "})();";

        view.evaluateJavascript(js, jsonResult -> {
            if (isFinishing() || isDestroyed() || !pendingChapterResolve || webView == null) return;
            if (jsonResult == null || jsonResult.isEmpty() || "null".equals(jsonResult)) return;

            try {
                Object parsedVal = jsonResult.startsWith("\"") && jsonResult.endsWith("\"")
                        ? new JSONTokener(jsonResult).nextValue()
                        : jsonResult;
                JSONObject obj = new JSONObject(String.valueOf(parsedVal));
                if (!obj.optBoolean("ready", false)) {
                    return;
                }
                pendingChapterResolve = false;

                JSONArray arr = obj.optJSONArray("ids");
                List<String> ids = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        String id = Ao3CommentUrlHelper.normalizeId(arr.optString(i, null));
                        if (id != null) {
                            ids.add(id);
                        }
                    }
                }
                resolvedChapterId = Ao3CommentUrlHelper.pickChapterIdForIndex(ids, chapterIndex);
                String targetUrl = Ao3CommentUrlHelper.buildCommentSectionUrl(workId, resolvedChapterId);
                if (targetUrl != null) {
                    webView.evaluateJavascript("window.location.replace(" + JSONObject.quote(targetUrl) + ");", null);
                }
            } catch (Exception ignored) {
                pendingChapterResolve = false;
            }
        });
    }

    private void scrollToCommentSectionOnce(@NonNull WebView view) {
        String js = "(function() {"
                + "  if (window.__zreaderCommentScrolled) return false;"
                + "  var target = document.getElementById('add_comment')"
                + "            || document.getElementById('comments')"
                + "            || document.querySelector('a[name=\"comments\"]')"
                + "            || document.getElementById('feedback');"
                + "  if (!target) return false;"
                + "  window.__zreaderCommentScrolled = true;"
                + "  target.scrollIntoView({ behavior: 'auto', block: 'start' });"
                + "  return true;"
                + "})();";

        view.evaluateJavascript(js, result -> {
            if ("true".equals(result)) {
                hasScrolledToCommentSection = true;
            }
        });
    }

    private void updateWebBackButtonState() {
        if (btnWebBack == null) return;
        boolean canGoBack = webView != null && webView.canGoBack();
        btnWebBack.setEnabled(canGoBack);
        btnWebBack.setAlpha(canGoBack ? 1.0f : 0.32f);
    }

    private void showExitConfirmDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (exitConfirmDialog != null && exitConfirmDialog.isShowing()) {
            return;
        }
        exitConfirmDialog = new ZReaderConfirmDialog.Builder(this)
                .setThemePalette(currentPalette)
                .setTitle(getString(R.string.ao3_comment_web_exit_title))
                .setMessage(getString(R.string.ao3_comment_web_exit_msg))
                .setDangerous(true)
                .setPositiveButton(getString(R.string.ao3_comment_web_exit_confirm), dialog -> finish())
                .setNegativeButton(getString(R.string.ao3_comment_web_exit_stay), null)
                .setOnDismissListener(dialog -> exitConfirmDialog = null)
                .show();
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        if (bookUri != null && !bookUri.trim().isEmpty()) {
            return ThemeScope.readerBook(bookUri.trim(), shelfId);
        }
        if (shelfId != null && !shelfId.trim().isEmpty()) {
            return ThemeScope.readerShelf(shelfId.trim());
        }
        return ThemeScope.readerGlobal();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnClose, btnWebBack, btnRefresh);
        ThemeBinder.bindTextColor(palette.primaryText, tvTitle);
        ThemeBinder.bindTextColor(palette.textMuted, tvUrl);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar);

        if (progressBar != null) {
            progressBar.setProgressTintList(ColorStateList.valueOf(palette.accent));
            progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.divider));
        }
    }
}
