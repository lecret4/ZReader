package io.github.lecret4.zreader.reader.ao3.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.model.Ao3Comment;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3CommentUnit;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.common.dialog.ZReaderBottomSheetDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Spinner;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SpinnerView;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;

import java.util.ArrayList;
import java.util.List;

/**
 * 伴生评论抽屉控制器 (Ao3CommentsDrawerDialog)
 * 1. 采用 BottomSheet 规范，背景色严格跟随阅读主题“背景颜色” (paperBase)；
 * 2. 抽屉高度提升（最小 60% 屏幕，最高延伸至 92% 屏幕）；
 * 3. 翻页按键组仅在滑动到最底端时呈现（作为 RecyclerView Footer）；
 * 4. 彻底禁用 RecyclerView 默认动画器 (itemAnimator = null)，消除译文刷新重影与闪烁。
 */
public class Ao3CommentsDrawerDialog extends ZReaderBottomSheetDialog implements Ao3CommentsDrawerAdapter.OnCommentItemActionListener {

    @NonNull
    private final String workId;
    @Nullable
    private final String chapterId;
    private final int chapterIndex;
    @NonNull
    private Ao3TypographyStyler styler;
    @Nullable
    private final SettingManager settings;
    @NonNull
    private final SettingContext settingCtx;
    @Nullable
    private final TranslationCoordinator translationCoordinator;

    @Nullable
    private Ao3CommentPageResult initialResult;
    private int currentPage = 1;
    private int totalPages = 1;
    private int totalCommentsCount = 0;
    private long activeRequestToken = 0;

    private View rootLayout;
    private View vDragHandle;
    private TextView tvTitle;
    private TextView tvPageTag;
    private View vHeaderDivider;

    private FrameLayout flBody;
    private RecyclerView rvComments;
    private Ao3CommentsDrawerAdapter adapter;
    private LinearLayoutManager layoutManager;

    private LinearLayout layoutLoading;
    private Ao3SpinnerView svLoading;
    private TextView tvLoadingHint;
    private View vSkeleton1;
    private View vSkeleton2;
    private View vSkeleton3;

    private LinearLayout layoutError;
    private ImageView ivErrorIcon;
    private TextView tvErrorTitle;
    private TextView tvErrorMsg;
    private TextView btnErrorRetry;

    private LinearLayout layoutEmpty;
    private ImageView ivEmptyIcon;
    private TextView tvEmptyMsg;
    private TextView tvEmptyDesc;

    @Nullable
    private TranslationCoordinator.UnitStatusListener unitStatusListener;
    @Nullable
    private TranslationRepository.CacheClearListener cacheClearListener;

    public static void show(
            @NonNull Context context,
            @NonNull String workId,
            @Nullable String chapterId,
            int chapterIndex,
            @Nullable Ao3CommentPageResult initialResult,
            @NonNull Ao3TypographyStyler styler,
            @Nullable SettingManager settings,
            @Nullable SettingContext settingCtx,
            @Nullable TranslationCoordinator translationCoordinator
    ) {
        Ao3CommentsDrawerDialog dialog = new Ao3CommentsDrawerDialog(
                context, workId, chapterId, chapterIndex, initialResult,
                styler, settings, settingCtx, translationCoordinator
        );
        dialog.show();
    }

    public Ao3CommentsDrawerDialog(
            @NonNull Context context,
            @NonNull String workId,
            @Nullable String chapterId,
            int chapterIndex,
            @Nullable Ao3CommentPageResult initialResult,
            @NonNull Ao3TypographyStyler styler,
            @Nullable SettingManager settings,
            @Nullable SettingContext settingCtx,
            @Nullable TranslationCoordinator translationCoordinator
    ) {
        super(context);
        this.workId = workId;
        this.chapterId = chapterId;
        this.chapterIndex = chapterIndex;
        this.initialResult = initialResult;
        this.styler = styler;
        this.settings = settings;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        this.translationCoordinator = translationCoordinator;
        String bookUri = this.settingCtx.getBookUri();
        String shelfId = this.settingCtx.getShelfId();
        if (bookUri != null && !bookUri.isEmpty()) {
            setThemeScope(ThemeScope.readerBook(bookUri, shelfId));
        } else if (shelfId != null && !shelfId.isEmpty()) {
            setThemeScope(ThemeScope.readerShelf(shelfId));
        } else {
            setThemeScope(ThemeScope.readerGlobal());
        }
        setShowHandle(false); // 自定义带间距的拖拽手柄条
        setMaxHeightRatio(0.96f); // 进一步增加抽屉最大高度，最高可达 96% 屏幕
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        rootLayout = getLayoutInflater().inflate(R.layout.dialog_ao3_comments_drawer, null);
        setCustomView(rootLayout);

        // 抽屉高度支持内容感知与高度提升（最小 60% 屏幕，最高延伸至 92% 屏幕）
        adjustDrawerHeight(initialResult != null && !initialResult.getFlattenedList().isEmpty());

        bindViews();
        setupRecyclerView();
        setupListeners();
        applyCustomTheme(styler.palette);

        if (translationCoordinator != null) {
            unitStatusListener = unit -> {
                if (rvComments != null) {
                    rvComments.post(() -> adapter.updateUnitStatus(unit));
                }
            };
            translationCoordinator.addUnitStatusListener(unitStatusListener);
        }

        cacheClearListener = this::handleTranslationCacheCleared;
        AppServices.getTranslationRepository().addCacheClearListener(cacheClearListener);

        if (initialResult != null) {
            applyPageResult(initialResult);
        } else {
            loadPage(1);
        }
    }

    private void bindViews() {
        vDragHandle = rootLayout.findViewById(R.id.v_drawer_drag_handle);
        tvTitle = rootLayout.findViewById(R.id.tv_comments_drawer_title);
        tvPageTag = rootLayout.findViewById(R.id.tv_comments_drawer_page_tag);
        vHeaderDivider = rootLayout.findViewById(R.id.v_comments_drawer_header_divider);

        flBody = rootLayout.findViewById(R.id.fl_comments_drawer_body);
        rvComments = rootLayout.findViewById(R.id.rv_comments_drawer);

        layoutLoading = rootLayout.findViewById(R.id.layout_drawer_loading);
        svLoading = rootLayout.findViewById(R.id.sv_drawer_comments_loading);
        tvLoadingHint = rootLayout.findViewById(R.id.tv_drawer_loading_hint);
        vSkeleton1 = rootLayout.findViewById(R.id.v_drawer_skeleton_1);
        vSkeleton2 = rootLayout.findViewById(R.id.v_drawer_skeleton_2);
        vSkeleton3 = rootLayout.findViewById(R.id.v_drawer_skeleton_3);

        layoutError = rootLayout.findViewById(R.id.layout_drawer_error);
        ivErrorIcon = rootLayout.findViewById(R.id.iv_drawer_error_icon);
        tvErrorTitle = rootLayout.findViewById(R.id.tv_drawer_error_title);
        tvErrorMsg = rootLayout.findViewById(R.id.tv_drawer_error_msg);
        btnErrorRetry = rootLayout.findViewById(R.id.btn_drawer_error_retry);

        layoutEmpty = rootLayout.findViewById(R.id.layout_drawer_empty);
        ivEmptyIcon = rootLayout.findViewById(R.id.iv_drawer_empty_icon);
        tvEmptyMsg = rootLayout.findViewById(R.id.tv_drawer_empty_msg);
        tvEmptyDesc = rootLayout.findViewById(R.id.tv_drawer_empty_desc);
    }

    private void setupRecyclerView() {
        layoutManager = new LinearLayoutManager(getContext()) {
            private final Runnable postLayoutTrigger = () -> {
                if (isShowing() && rvComments != null && findFirstVisibleItemPosition() != RecyclerView.NO_POSITION) {
                    triggerViewportTranslation();
                }
            };

            @Override
            public void onLayoutCompleted(RecyclerView.State state) {
                super.onLayoutCompleted(state);
                if (state != null && !state.isPreLayout() && getChildCount() > 0 && rvComments != null) {
                    rvComments.removeCallbacks(postLayoutTrigger);
                    rvComments.post(postLayoutTrigger);
                }
            }

            @Override
            public int computeVerticalScrollRange(@NonNull RecyclerView.State state) {
                int count = getItemCount();
                if (count == 0) return 0;
                return count * 1000;
            }

            @Override
            public int computeVerticalScrollOffset(@NonNull RecyclerView.State state) {
                int count = getItemCount();
                if (count == 0 || getChildCount() == 0) return 0;

                int firstPos = findFirstVisibleItemPosition();
                if (firstPos == RecyclerView.NO_POSITION) return 0;

                View firstView = findViewByPosition(firstPos);
                if (firstView == null) return firstPos * 1000;

                int viewHeight = firstView.getHeight();
                if (viewHeight <= 0) return firstPos * 1000;

                float topFraction = Math.max(0f, -firstView.getTop()) / (float) viewHeight;
                topFraction = Math.min(1.0f, Math.max(0f, topFraction));

                return Math.round((firstPos + topFraction) * 1000f);
            }

            @Override
            public int computeVerticalScrollExtent(@NonNull RecyclerView.State state) {
                int count = getItemCount();
                if (count == 0 || getChildCount() == 0) return 0;

                int firstPos = findFirstVisibleItemPosition();
                int lastPos = findLastVisibleItemPosition();
                if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
                    return 1000;
                }

                View firstView = findViewByPosition(firstPos);
                View lastView = findViewByPosition(lastPos);
                if (firstView == null || lastView == null) {
                    return Math.max(1000, (lastPos - firstPos + 1) * 1000);
                }

                int rvHeight = getHeight();
                if (rvHeight <= 0) return 1000;

                // 首个 View 在视口内的可见比例
                int firstHeight = Math.max(1, firstView.getHeight());
                int firstTopCut = Math.max(0, -firstView.getTop());
                float firstVisibleFraction = Math.max(0f, Math.min(1f, (float) (firstHeight - firstTopCut) / firstHeight));

                // 末尾 View 在视口内的可见比例
                int lastHeight = Math.max(1, lastView.getHeight());
                int lastBottomCut = Math.max(0, lastView.getBottom() - rvHeight);
                float lastVisibleFraction = Math.max(0f, Math.min(1f, (float) (lastHeight - lastBottomCut) / lastHeight));

                float visibleSpan;
                if (firstPos == lastPos) {
                    visibleSpan = Math.min(firstVisibleFraction, lastVisibleFraction);
                } else {
                    visibleSpan = (lastPos - firstPos - 1) + firstVisibleFraction + lastVisibleFraction;
                }

                visibleSpan = Math.max(1.0f, Math.min((float) count, visibleSpan));
                return Math.round(visibleSpan * 1000f);
            }
        };
        rvComments.setLayoutManager(layoutManager);
        // 关键：彻底禁用默认动画器，杜绝 notifyItemChanged 引起的 250ms crossfade 叠影重影与闪烁
        rvComments.setItemAnimator(null);
        rvComments.setClipToPadding(false);
        rvComments.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        rvComments.setPadding(0, styler.dpToPx(8), 0, styler.dpToPx(16));

        adapter = new Ao3CommentsDrawerAdapter(styler);
        adapter.setActionListener(this);
        boolean isTransActive = translationCoordinator != null && translationCoordinator.isTranslationActive();
        adapter.setContextInfo(settings, settingCtx, isTransActive, chapterIndex);
        rvComments.setAdapter(adapter);

        rvComments.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    triggerViewportTranslation();
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (Math.abs(dy) > 4) {
                    recyclerView.post(() -> {
                        if (isShowing()) {
                            triggerViewportTranslation();
                        }
                    });
                }
            }
        });
    }

    private void setupListeners() {
        btnErrorRetry.setOnClickListener(v -> loadPage(currentPage));
    }

    public void loadPage(int page) {
        this.currentPage = Math.max(1, page);
        final long token = ++activeRequestToken;
        clearPendingCommentTranslations();

        showLoading();
        Ao3DataManager dataManager = Ao3DataManager.getInstance(getContext());
        dataManager.getComments(workId, chapterId, currentPage, new Ao3ApiService.Callback<Ao3CommentPageResult>() {
            @Override
            public void onSuccess(Ao3CommentPageResult result) {
                if (token != activeRequestToken) return;
                if (result == null) {
                    showError(getContext().getString(R.string.ao3_comments_parse_empty_error));
                    return;
                }
                applyPageResult(result);
            }

            @Override
            public void onError(Throwable error) {
                if (token != activeRequestToken) return;
                String msg = (error != null && error.getMessage() != null && !error.getMessage().isEmpty())
                        ? error.getMessage()
                        : getContext().getString(R.string.ao3_comments_error_desc);
                showError(msg);
            }
        });
    }

    private void applyPageResult(@NonNull Ao3CommentPageResult result) {
        this.currentPage = Math.max(1, result.getCurrentPage());
        this.totalPages = Math.max(1, result.getTotalPages());
        this.totalCommentsCount = result.getTotalCommentsCount();

        hideAllStates();

        if (result.isCommentsDisabled()) {
            showEmpty(getContext().getString(R.string.ao3_comments_disabled_title),
                    getContext().getString(R.string.ao3_comments_disabled_desc));
            return;
        }

        List<Ao3CommentUnit> units = convertToCommentUnits(result, workId);
        if (units.isEmpty()) {
            showEmpty(getContext().getString(R.string.ao3_comments_empty_title),
                    getContext().getString(R.string.ao3_comments_empty_desc));
            return;
        }

        rvComments.setVisibility(View.VISIBLE);
        adapter.setPagination(currentPage, totalPages, totalCommentsCount, targetPage -> loadPage(targetPage));
        adapter.setItems(units);
        rvComments.scrollToPosition(0);

        adjustDrawerHeight(true);
        updateHeaderTitle();
        rvComments.post(this::triggerViewportTranslation);
    }

    private void adjustDrawerHeight(boolean hasComments) {
        if (rootLayout == null) return;
        int screenHeight = getContext().getResources().getDisplayMetrics().heightPixels;
        int minH = (int) (screenHeight * 0.60f);
        int maxH = (int) (screenHeight * 0.96f);

        int targetH = (hasComments && (totalCommentsCount > 1 || totalPages > 1 || (adapter != null && adapter.getItemCount() > 2)))
                ? maxH : minH;

        ViewGroup.LayoutParams lp = rootLayout.getLayoutParams();
        if (lp != null) {
            lp.height = targetH;
            rootLayout.setLayoutParams(lp);
        }
        rootLayout.setMinimumHeight(minH);

        View bottomSheetInternal = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (bottomSheetInternal != null) {
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheetInternal);
            behavior.setPeekHeight(minH);
            behavior.setMaxHeight(maxH);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    private void triggerViewportTranslation() {
        if (translationCoordinator == null || !translationCoordinator.isTranslationActive()) {
            return;
        }
        translationCoordinator.checkAndEnqueueVisibleCommentUnits(layoutManager, adapter.getItems());
    }

    private void updateHeaderTitle() {
        int displayTotal = Math.max(totalCommentsCount, adapter.getItems().size());
        tvTitle.setText(getContext().getString(R.string.ao3_comments_drawer_title_format, displayTotal));
        if (totalPages > 1) {
            tvPageTag.setVisibility(View.VISIBLE);
            tvPageTag.setText(getContext().getString(R.string.ao3_comments_drawer_page_tag_format, currentPage, totalPages));
        } else {
            tvPageTag.setVisibility(View.GONE);
        }
    }

    private void showLoading() {
        hideAllStates();
        adjustDrawerHeight(false);
        layoutLoading.setVisibility(View.VISIBLE);
        int spinPx = styler.dpToPx(14);
        svLoading.setSpinnerDrawable(new Ao3Spinner.Drawable(styler.palette.accentWarm, spinPx));
        svLoading.start();
    }

    private void showError(@NonNull String msg) {
        hideAllStates();
        adjustDrawerHeight(false);
        layoutError.setVisibility(View.VISIBLE);
        tvErrorMsg.setText(msg);
    }

    private void showEmpty(@NonNull String title, @NonNull String desc) {
        hideAllStates();
        adjustDrawerHeight(false);
        layoutEmpty.setVisibility(View.VISIBLE);
        tvEmptyMsg.setText(title);
        tvEmptyDesc.setText(desc);
    }

    private void hideAllStates() {
        if (layoutLoading != null) layoutLoading.setVisibility(View.GONE);
        if (layoutError != null) layoutError.setVisibility(View.GONE);
        if (layoutEmpty != null) layoutEmpty.setVisibility(View.GONE);
        if (rvComments != null) rvComments.setVisibility(View.GONE);
    }

    @NonNull
    public static List<Ao3CommentUnit> convertToCommentUnits(
            @NonNull Ao3CommentPageResult pageResult,
            @NonNull String workId) {
        List<Ao3CommentUnit> units = new ArrayList<>();
        List<Ao3Comment> roots = pageResult.getRootComments();
        List<Ao3Comment> flattened = pageResult.getFlattenedList();
        if (flattened.isEmpty()) return units;

        if (!roots.isEmpty()) {
            int[] flatCursor = {0};
            for (Ao3Comment root : roots) {
                collectUnitsDfs(root, 0, null, workId, flatCursor, units);
            }
        } else {
            for (int i = 0; i < flattened.size(); i++) {
                Ao3Comment c = flattened.get(i);
                units.add(new Ao3CommentUnit(c, workId, c.getDepth(), null, c.isAuthorOfWork(), null, i));
            }
        }
        return units;
    }

    private static void collectUnitsDfs(
            @NonNull Ao3Comment node,
            int depth,
            @Nullable String parentAuthor,
            @NonNull String workId,
            @NonNull int[] flatCursor,
            @NonNull List<Ao3CommentUnit> out) {
        int myIndex = flatCursor[0]++;
        boolean isWorkAuthor = node.isAuthorOfWork() && depth > 0;
        out.add(new Ao3CommentUnit(node, workId, depth, parentAuthor, isWorkAuthor, null, myIndex));
        String authorName = (node.getAuthor() != null && !node.getAuthor().isEmpty())
                ? node.getAuthor() : "Anonymous";
        for (Ao3Comment reply : node.getReplies()) {
            collectUnitsDfs(reply, depth + 1, authorName, workId, flatCursor, out);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        io.github.lecret4.zreader.theme.ThemeBinder.applyDialogSystemBars(getWindow(), resolvePaperBase());
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        io.github.lecret4.zreader.theme.ThemeBinder.applyDialogSystemBars(getWindow(), resolvePaperBase());
    }

    private int resolvePaperBase() {
        ThemePalette p = io.github.lecret4.zreader.theme.ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
        return ReaderThemePalette.fromThemePalette(p).paperBase;
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        super.applyTheme(palette);
        applyCustomTheme(ReaderThemePalette.fromThemePalette(palette));
    }

    public void applyCustomTheme(@NonNull ReaderThemePalette palette) {
        io.github.lecret4.zreader.theme.ThemeBinder.applyDialogSystemBars(getWindow(), palette.paperBase);
        if (rootLayout == null) return;

        // 抽屉背景色严格与阅读主题的“背景颜色” (paperBase) 保持一致（顶部直角）
        GradientDrawable drawerBg = new GradientDrawable();
        drawerBg.setColor(palette.paperBase);
        rootLayout.setBackground(drawerBg);

        View parentRoot = findViewById(R.id.ll_bottom_sheet_root);
        if (parentRoot != null) {
            parentRoot.setBackground(drawerBg);
        }
        View designBottomSheet = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (designBottomSheet != null) {
            designBottomSheet.setBackground(drawerBg);
        }

        View layoutHeader = rootLayout.findViewById(R.id.layout_comments_drawer_header);
        if (layoutHeader != null) {
            layoutHeader.setPadding(styler.padH, 0, styler.padH, 0);
        }

        if (rvComments != null) {
            rvComments.setBackgroundColor(palette.paperBase);
            rvComments.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            rvComments.setPadding(0, styler.dpToPx(8), 0, styler.dpToPx(16));
        }

        if (vDragHandle != null) {
            vDragHandle.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(palette.divider, 0, 999, 0, styler.density));
        }
        if (tvTitle != null) {
            tvTitle.setTypeface(styler.tf, Typeface.BOLD);
            tvTitle.setLetterSpacing(styler.letterSpacing);
            tvTitle.setTextColor(palette.textHeavy);
        }
        if (tvPageTag != null) {
            tvPageTag.setTypeface(styler.tf, Typeface.NORMAL);
            tvPageTag.setLetterSpacing(styler.letterSpacing);
            tvPageTag.setTextColor(palette.textLight);
        }
        if (vHeaderDivider != null) {
            vHeaderDivider.setBackgroundColor(palette.divider);
        }

        int skelColor = (palette.surfaceBg & 0x00FFFFFF) | 0xB3000000;
        if (vSkeleton1 != null) vSkeleton1.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (vSkeleton2 != null) vSkeleton2.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (vSkeleton3 != null) vSkeleton3.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));

        if (layoutLoading != null) {
            layoutLoading.setPadding(styler.padH, styler.dpToPx(16), styler.padH, styler.dpToPx(16));
        }
        if (tvLoadingHint != null) {
            tvLoadingHint.setTypeface(styler.tf, Typeface.NORMAL);
            tvLoadingHint.setLetterSpacing(styler.letterSpacing);
            tvLoadingHint.setTextColor(palette.textSub);
        }

        if (layoutError != null) {
            layoutError.setPadding(styler.padH, styler.dpToPx(24), styler.padH, styler.dpToPx(24));
        }
        if (ivErrorIcon != null) ivErrorIcon.setColorFilter(palette.errorInfo);
        if (tvErrorTitle != null) {
            tvErrorTitle.setTypeface(styler.tf, Typeface.BOLD);
            tvErrorTitle.setLetterSpacing(styler.letterSpacing);
            tvErrorTitle.setTextColor(palette.textHeavy);
        }
        if (tvErrorMsg != null) {
            tvErrorMsg.setTypeface(styler.tf, Typeface.NORMAL);
            tvErrorMsg.setLetterSpacing(styler.letterSpacing);
            tvErrorMsg.setTextColor(palette.textSub);
        }
        if (btnErrorRetry != null) {
            btnErrorRetry.setTypeface(styler.tf, Typeface.NORMAL);
            btnErrorRetry.setLetterSpacing(styler.letterSpacing);
            btnErrorRetry.setTextColor(palette.textHeavy);
            btnErrorRetry.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(Color.TRANSPARENT, palette.divider, 999, 1, styler.density));
            TouchEffectHelper.attach(btnErrorRetry, TouchEffectHelper.SCALE_BUTTON, v -> loadPage(currentPage));
        }

        if (layoutEmpty != null) {
            layoutEmpty.setPadding(styler.padH, styler.dpToPx(24), styler.padH, styler.dpToPx(24));
        }
        if (ivEmptyIcon != null) ivEmptyIcon.setColorFilter(palette.textLight);
        if (tvEmptyMsg != null) {
            tvEmptyMsg.setTypeface(styler.tf, Typeface.BOLD);
            tvEmptyMsg.setLetterSpacing(styler.letterSpacing);
            tvEmptyMsg.setTextColor(palette.textHeavy);
        }
        if (tvEmptyDesc != null) {
            tvEmptyDesc.setTypeface(styler.tf, Typeface.NORMAL);
            tvEmptyDesc.setLetterSpacing(styler.letterSpacing);
            tvEmptyDesc.setTextColor(palette.textLight);
        }

        if (adapter != null) {
            adapter.setStyler(styler);
        }
    }

    @Override
    public void onRetryUnitTranslation(@NonNull Ao3CommentUnit unit) {
        if (translationCoordinator != null) {
            unit.setTranslationStatus(io.github.lecret4.zreader.translation.model.TranslationStatus.IDLE);
            adapter.updateUnitStatus(unit);
            translationCoordinator.enqueueUnit(unit);
        }
    }

    @Override
    public void onTranslateSelection(int chapterIndex, @NonNull String text) {
        // 划词翻译处理
    }

    @Override
    public void onToggleCommentOriginal(int position, @NonNull Ao3CommentUnit unit) {
        if (position < 0 || position >= adapter.getItemCount()) return;
        View tappedView = layoutManager != null ? layoutManager.findViewByPosition(position) : null;
        final int initialTop = tappedView != null ? tappedView.getTop() : 0;

        unit.toggleShowingOriginal();
        adapter.notifyItemChanged(position);

        if (rvComments != null && layoutManager != null && tappedView != null) {
            rvComments.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    rvComments.getViewTreeObserver().removeOnPreDrawListener(this);
                    View newView = layoutManager.findViewByPosition(position);
                    if (newView != null) {
                        int newTop = newView.getTop();
                        int newHeight = newView.getHeight();
                        int targetTop = initialTop;
                        if (targetTop < 0 && newHeight <= -targetTop) {
                            targetTop = 0;
                        }
                        int deltaY = newTop - targetTop;
                        if (deltaY != 0) {
                            rvComments.scrollBy(0, deltaY);
                        }
                    }
                    return true;
                }
            });
        }
    }

    private void handleTranslationCacheCleared() {
        if (rvComments == null || adapter == null) return;
        rvComments.post(() -> {
            if (adapter == null) return;
            for (Ao3CommentUnit unit : adapter.getItems()) {
                if (unit != null) {
                    unit.clearTranslation();
                }
            }
            adapter.notifyDataSetChanged();
            triggerViewportTranslation();
        });
    }

    private void clearPendingCommentTranslations() {
        if (translationCoordinator != null) {
            translationCoordinator.clearCommentDrawerTasks();
        }
    }

    @Override
    public void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        clearPendingCommentTranslations();
        if (translationCoordinator != null && unitStatusListener != null) {
            translationCoordinator.removeUnitStatusListener(unitStatusListener);
        }
        if (cacheClearListener != null) {
            AppServices.getTranslationRepository().removeCacheClearListener(cacheClearListener);
        }
    }
}
