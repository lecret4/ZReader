package io.github.lecret4.zreader.reader.ao3.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.List;

/**
 * AO3 官网写评论引导与声明页面 (Ao3CommentGuideActivity)
 * 职责：
 * 1. 向用户说明当前暂以全屏内置官网 WebView 替代未测试的后台写评论接口；
 * 2. 展示即将打开的作品与对应章节位置；
 * 3. 提供“打开作品官网评论区”按键，拉起无拦截全屏 WebView 页面定向至目标章节评论区。
 */
public class Ao3CommentGuideActivity extends BaseActivity implements Themable {

    public static final String EXTRA_WORK_ID = "extra_work_id";
    public static final String EXTRA_CHAPTER_ID = "extra_chapter_id";
    public static final String EXTRA_CHAPTER_INDEX = "extra_chapter_index";
    public static final String EXTRA_TOTAL_CHAPTER_COUNT = "extra_total_chapter_count";
    public static final String EXTRA_WORK_TITLE = "extra_work_title";
    public static final String EXTRA_CHAPTER_TITLE = "extra_chapter_title";
    public static final String EXTRA_SHELF_ID = "extra_shelf_id";
    public static final String EXTRA_BOOK_URI = "extra_book_uri";

    private String workId;
    @Nullable
    private String chapterId;
    private int chapterIndex;
    private int totalChapterCount;
    @Nullable
    private String workTitle;
    @Nullable
    private String chapterTitle;
    @Nullable
    private String shelfId;
    @Nullable
    private String bookUri;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private View dividerToolbar;

    private MaterialCardView cardTarget;
    private View boxTargetIcon;
    private ImageView ivTargetIcon;
    private TextView tvWorkTitle;
    private TextView tvChapterInfo;
    private View dividerTarget;
    private TextView tvUrlPreview;

    private MaterialCardView cardDisclaimer;
    private View boxDisclaimerIcon;
    private ImageView ivDisclaimerIcon;
    private TextView tvDisclaimerTitle;
    private LinearLayout layoutDisclaimerBody;
    private TextView tvDisclaimerP1;

    private View layoutFooter;
    private View dividerFooter;
    private MaterialButton btnOpenOfficialComments;

    @NonNull
    public static Intent createIntent(@NonNull Context context,
                                      @NonNull String workId,
                                      @Nullable String chapterId,
                                      int chapterIndex,
                                      int totalChapterCount,
                                      @Nullable String workTitle,
                                      @Nullable String chapterTitle,
                                      @Nullable String shelfId,
                                      @Nullable String bookUri) {
        Intent intent = new Intent(context, Ao3CommentGuideActivity.class);
        intent.putExtra(EXTRA_WORK_ID, workId);
        intent.putExtra(EXTRA_CHAPTER_ID, chapterId);
        intent.putExtra(EXTRA_CHAPTER_INDEX, chapterIndex);
        intent.putExtra(EXTRA_TOTAL_CHAPTER_COUNT, totalChapterCount);
        intent.putExtra(EXTRA_WORK_TITLE, workTitle);
        intent.putExtra(EXTRA_CHAPTER_TITLE, chapterTitle);
        intent.putExtra(EXTRA_SHELF_ID, shelfId);
        intent.putExtra(EXTRA_BOOK_URI, bookUri);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_comment_guide);

        readIntentExtras();
        if (workId == null) {
            Toast.makeText(this, R.string.ao3_comment_guide_no_work_id_toast, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        bindData();
        setupListeners();
        ThemeManager.getInstance(this).register(this);
    }

    @Override
    protected void onDestroy() {
        ThemeManager.getInstance(this).unregister(this);
        super.onDestroy();
    }

    private void readIntentExtras() {
        Intent intent = getIntent();
        if (intent == null) return;
        workId = Ao3CommentUrlHelper.normalizeId(intent.getStringExtra(EXTRA_WORK_ID));
        chapterId = Ao3CommentUrlHelper.normalizeId(intent.getStringExtra(EXTRA_CHAPTER_ID));
        chapterIndex = Math.max(0, intent.getIntExtra(EXTRA_CHAPTER_INDEX, 0));
        totalChapterCount = Math.max(1, intent.getIntExtra(EXTRA_TOTAL_CHAPTER_COUNT, 1));
        workTitle = intent.getStringExtra(EXTRA_WORK_TITLE);
        chapterTitle = intent.getStringExtra(EXTRA_CHAPTER_TITLE);
        shelfId = intent.getStringExtra(EXTRA_SHELF_ID);
        bookUri = intent.getStringExtra(EXTRA_BOOK_URI);
    }

    private void initViews() {
        rootView = findViewById(R.id.page_comment_guide_root);
        toolbarContainer = findViewById(R.id.toolbar_comment_guide_container);
        btnBack = findViewById(R.id.btn_comment_guide_back);
        tvPageTitle = findViewById(R.id.tv_comment_guide_page_title);
        dividerToolbar = findViewById(R.id.divider_comment_guide_toolbar);

        cardTarget = findViewById(R.id.card_comment_guide_target);
        boxTargetIcon = findViewById(R.id.box_guide_target_icon);
        ivTargetIcon = findViewById(R.id.iv_guide_target_icon);
        tvWorkTitle = findViewById(R.id.tv_guide_work_title);
        tvChapterInfo = findViewById(R.id.tv_guide_chapter_info);
        dividerTarget = findViewById(R.id.divider_guide_target);
        tvUrlPreview = findViewById(R.id.tv_guide_url_preview);

        cardDisclaimer = findViewById(R.id.card_comment_guide_disclaimer);
        boxDisclaimerIcon = findViewById(R.id.box_guide_disclaimer_icon);
        ivDisclaimerIcon = findViewById(R.id.iv_guide_disclaimer_icon);
        tvDisclaimerTitle = findViewById(R.id.tv_guide_disclaimer_title);
        layoutDisclaimerBody = findViewById(R.id.layout_guide_disclaimer_body);
        tvDisclaimerP1 = findViewById(R.id.tv_guide_disclaimer_p1);

        layoutFooter = findViewById(R.id.layout_comment_guide_footer);
        dividerFooter = findViewById(R.id.divider_comment_guide_footer);
        btnOpenOfficialComments = findViewById(R.id.btn_open_official_comments);
    }

    private void bindData() {
        String displayTitle = (workTitle != null && !workTitle.trim().isEmpty())
                ? workTitle.trim()
                : getString(R.string.ao3_work_id_title_fallback, workId);
        tvWorkTitle.setText(displayTitle);

        if (totalChapterCount <= 1) {
            tvChapterInfo.setText(R.string.ao3_comment_guide_target_single);
        } else {
            String cleanChapterTitle = (chapterTitle != null) ? chapterTitle.trim() : "";
            String suffix = cleanChapterTitle.isEmpty() ? "" : (" · " + cleanChapterTitle);
            tvChapterInfo.setText(getString(R.string.ao3_comment_guide_target_chapter, chapterIndex + 1, suffix));
        }

        if (chapterId != null || totalChapterCount <= 1) {
            String previewUrl = Ao3CommentUrlHelper.buildCommentSectionUrl(workId, chapterId);
            tvUrlPreview.setText(previewUrl != null ? previewUrl : "");
        } else {
            tvUrlPreview.setText(Ao3CommentUrlHelper.AO3_BASE_URL + "/works/" + workId);
            Ao3DataManager.getInstance(this).getChapterList(workId, new Ao3ApiService.Callback<List<Ao3ChapterEntry>>() {
                @Override
                public void onSuccess(List<Ao3ChapterEntry> entries) {
                    if (isFinishing() || isDestroyed()) return;
                    String resolved = Ao3CommentUrlHelper.resolveChapterIdFromEntries(entries, chapterIndex);
                    if (resolved != null) {
                        chapterId = resolved;
                        String previewUrl = Ao3CommentUrlHelper.buildCommentSectionUrl(workId, resolved);
                        if (previewUrl != null) {
                            tvUrlPreview.setText(previewUrl);
                        }
                    }
                }

                @Override
                public void onError(Throwable error) {
                }
            });
        }
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
        if (btnOpenOfficialComments != null) {
            btnOpenOfficialComments.setOnClickListener(v -> openOfficialCommentWebPage());
        }
    }

    private void openOfficialCommentWebPage() {
        if (workId == null) return;
        if (chapterId != null || totalChapterCount <= 1) {
            launchOfficialCommentWebPage(chapterId);
            return;
        }
        Ao3DataManager.getInstance(this).getChapterList(workId, new Ao3ApiService.Callback<List<Ao3ChapterEntry>>() {
            @Override
            public void onSuccess(List<Ao3ChapterEntry> entries) {
                if (isFinishing() || isDestroyed()) return;
                String resolvedChapterId = Ao3CommentUrlHelper.resolveChapterIdFromEntries(entries, chapterIndex);
                launchOfficialCommentWebPage(resolvedChapterId);
            }

            @Override
            public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                launchOfficialCommentWebPage(null);
            }
        });
    }

    private void launchOfficialCommentWebPage(@Nullable String resolvedChapterId) {
        if (workId == null) return;
        Intent intent = Ao3CommentWebActivity.createIntent(
                this,
                workId,
                resolvedChapterId,
                chapterIndex,
                totalChapterCount,
                shelfId,
                bookUri
        );
        startActivity(intent);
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
        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnBack);
        ThemeBinder.bindTextColor(palette.primaryText, tvPageTitle);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar, dividerTarget, dividerFooter);

        ThemeBinder.bindCard(cardTarget, palette.cardBg, palette.divider);
        ThemeBinder.bindCard(cardDisclaimer, palette.cardBg, palette.divider);

        float density = getResources().getDisplayMetrics().density;
        applyIconBoxStyle(boxTargetIcon, ivTargetIcon, palette, density);
        applyIconBoxStyle(boxDisclaimerIcon, ivDisclaimerIcon, palette, density);

        ThemeBinder.bindTextColor(palette.primaryText, tvWorkTitle, tvDisclaimerTitle);
        ThemeBinder.bindTextColor(palette.textSecondary, tvChapterInfo, tvDisclaimerP1);
        ThemeBinder.bindTextColor(palette.textMuted, tvUrlPreview);

        if (layoutDisclaimerBody != null) {
            GradientDrawable bodyBg = new GradientDrawable();
            bodyBg.setCornerRadius(12 * density);
            bodyBg.setColor(palette.surfaceBg);
            layoutDisclaimerBody.setBackground(bodyBg);
        }

        if (layoutFooter != null) {
            layoutFooter.setBackgroundColor(palette.barBg);
        }

        if (btnOpenOfficialComments != null) {
            int contrastText = ThemePalette.getContrastTextColor(palette.accent);
            btnOpenOfficialComments.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
            btnOpenOfficialComments.setTextColor(contrastText);
            btnOpenOfficialComments.setIconTint(ColorStateList.valueOf(contrastText));
        }
    }

    private void applyIconBoxStyle(@Nullable View box,
                                   @Nullable ImageView icon,
                                   @NonNull ThemePalette palette,
                                   float density) {
        if (box != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(palette.accentSecondary);
            box.setBackground(bg);
        }
        if (icon != null) {
            icon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
    }
}
