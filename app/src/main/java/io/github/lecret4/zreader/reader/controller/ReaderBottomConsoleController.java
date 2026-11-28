package io.github.lecret4.zreader.reader.controller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.drawer.ReaderDrawerCatalogView;
import io.github.lecret4.zreader.reader.drawer.ReaderDrawerDisplayView;
import io.github.lecret4.zreader.reader.drawer.ReaderDrawerGlossaryView;
import io.github.lecret4.zreader.reader.drawer.ReaderDrawerTranslateView;
import io.github.lecret4.zreader.reader.helper.ReaderSelectionTracker;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ThemeType;


/**
 * 底部控制台与一体化抽屉控制器 (ReaderBottomConsoleController)
 * 严格复刻 plan/reader_drawer_v4.html:
 * 1. 顶部 20dp 圆角一体化底座卡片；
 * 2. 阅读进度条区（上一章、进度条、百分比、下一章），在呼出抽屉时平滑向上顶出并折叠隐藏；
 * 3. 抽屉视口解耦托管给三大独立抽屉视图类：
 *    - 目录抽屉 (ReaderDrawerCatalogView): 限高 ≤228dp，01/02暗淡序号严格垂直居中，在读自适应居中算法，微型滑动轨；
 *    - 显示抽屉 (ReaderDrawerDisplayView): 舒展松散 172dp，字号步进滑动，行距段距胶囊，5大主题药丸；
 *    - 翻译抽屉 (ReaderDrawerTranslateView): 紧凑 138dp，语言对/模型条，翻译整本/清除缓存，50px 黄金比例 Hero 按键；
 * 4. 底部 4 个主入口（目录、显示、翻译、设置），带有黛蓝 16x2.5dp 药丸指示条；
 * 5. 全面消费抽屉与底座空白区域触控，阻止误触收起。
 */
public class ReaderBottomConsoleController {

    public interface OnBottomConsoleActionListener {
        void onStepChapter(int delta);
        void onSeekProgress(int progress, boolean fromUser);
        void onProgressDragStarted();
        void onProgressDragStopped();
        void onChapterSelected(int index, Chapter chapter);
        void onParseChaptersRequested();
        void onChangeParseRulesRequested();
        void onFontSizeChanged(int fontSize);
        void onLineSpacingChanged(float lineSpacing);
        void onParagraphSpacingChanged(int paragraphSpacing);
        void onThemeChanged(ThemeType themeType);
        void onOpenSettingsRequested();
        void onOpenReadingSettingsRequested();
        void onRuleUpdated();
        void onToggleTranslationRequested();
        void onTranslateEntireBookRequested();
        void onClearTranslationCacheRequested();
        void onConfigureTranslationRequested();
        void onOpenTranslationSettingsRequested();
        void onSourceLanguageChanged(@NonNull String sourceLangCode);
        void onTargetLanguageChanged(@NonNull String targetLangCode);
        void onDrawerStateChanged(boolean isOpen, String activeTab);
    }

    private final Context context;
    private final View bottomConsoleDock;
    private final View drawerBackdrop;
    private final OnBottomConsoleActionListener listener;

    // 进度条区
    private final LinearLayout progressSection;
    private final View btnPrevChapter;
    private final ImageView ivPrevCh;
    private final TextView tvPrevCh;
    private final SeekBar seekBarProgress;
    private final TextView tvBottomProgressVal;
    private final View btnNextChapter;
    private final TextView tvNextCh;
    private final ImageView ivNextCh;
    private final View progressSectionDivider;

    // 抽屉视口
    private final FrameLayout drawerViewport;

    // 解耦的三大抽屉独立视图类
    private final ReaderDrawerCatalogView catalogView;
    private final ReaderDrawerDisplayView displayView;
    private final View sheetTranslate;
    private final ViewPager2 vpTranslateDrawer;
    private final ReaderDrawerTranslateView translateView;
    private final ReaderDrawerGlossaryView glossaryView;

    // 底部 4 键
    private final View actionRowTopDivider;
    private final View tabBtnCatalog;
    private final ImageView ivActionCatalog;
    private final TextView tvActionCatalog;
    private final View indicatorTabCatalog;

    private final View tabBtnDisplay;
    private final ImageView ivActionDisplay;
    private final TextView tvActionDisplay;
    private final View indicatorTabDisplay;

    private final View tabBtnTranslate;
    private final ImageView ivActionTranslate;
    private final TextView tvActionTranslate;
    private final View indicatorTabTranslate;

    private final View tabBtnSettings;
    private final ImageView ivActionSettings;
    private final TextView tvActionSettings;
    private final View indicatorTabSettings;

    private final View navBarSpacer;

    // 状态
    private boolean isDockVisible = false;
    private String currentActiveTab = null;
    private boolean suppressNextGlossaryPageInit = false;
    private boolean isTranslationActive = false;
    private boolean isUserDraggingProgress = false;
    private int currentChapterIndex = 0;
    private Document currentDocument = null;
    private ReaderThemePalette currentPalette;

    private ValueAnimator viewportAnimator = null;

    public ReaderBottomConsoleController(@NonNull View root, @NonNull OnBottomConsoleActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        this.bottomConsoleDock = root.findViewById(R.id.bottom_console_dock);
        this.drawerBackdrop = root.findViewById(R.id.drawer_scrim_backdrop);

        // 消费底座与抽屉空白点击，阻止误触收起抽屉
        if (bottomConsoleDock != null) {
            bottomConsoleDock.setClickable(true);
            bottomConsoleDock.setFocusable(true);
            bottomConsoleDock.setOnClickListener(v -> {});
        }

        // 进度区
        this.progressSection = root.findViewById(R.id.reader_progress_section);
        this.btnPrevChapter = root.findViewById(R.id.btn_step_prev_chapter);
        this.ivPrevCh = root.findViewById(R.id.iv_prev_ch);
        this.tvPrevCh = root.findViewById(R.id.tv_prev_ch);
        this.seekBarProgress = root.findViewById(R.id.reader_progress_bar);
        this.tvBottomProgressVal = root.findViewById(R.id.tv_bottom_progress_val);
        this.btnNextChapter = root.findViewById(R.id.btn_step_next_chapter);
        this.tvNextCh = root.findViewById(R.id.tv_next_ch);
        this.ivNextCh = root.findViewById(R.id.iv_next_ch);
        this.progressSectionDivider = root.findViewById(R.id.progress_section_divider);

        // 抽屉视口
        this.drawerViewport = root.findViewById(R.id.drawer_viewport);
        if (drawerViewport != null) {
            drawerViewport.setClickable(true);
            drawerViewport.setFocusable(true);
            drawerViewport.setOnClickListener(v -> {});
        }

        // 实例化解耦的三大独立抽屉类
        this.catalogView = new ReaderDrawerCatalogView(root, new ReaderDrawerCatalogView.OnCatalogActionListener() {
            @Override
            public void onChapterSelected(int index, Chapter chapter) {
                currentChapterIndex = index;
                closeDrawer();
                if (listener != null) {
                    listener.onChapterSelected(index, chapter);
                }
            }

            @Override
            public void onParseChaptersRequested() {
                if (listener != null) {
                    listener.onParseChaptersRequested();
                }
            }

            @Override
            public void onChangeParseRulesRequested() {
                if (listener != null) {
                    listener.onChangeParseRulesRequested();
                }
            }

            @Override
            public void onRuleUpdated() {
                if (listener != null) {
                    listener.onRuleUpdated();
                }
            }
        });

        this.displayView = new ReaderDrawerDisplayView(root, new ReaderDrawerDisplayView.OnDisplayActionListener() {
            @Override
            public void onFontSizeChanged(int fontSize) {
                if (listener != null) listener.onFontSizeChanged(fontSize);
            }

            @Override
            public void onLineSpacingChanged(float lineSpacing) {
                if (listener != null) listener.onLineSpacingChanged(lineSpacing);
            }

            @Override
            public void onParagraphSpacingChanged(int paragraphSpacing) {
                if (listener != null) listener.onParagraphSpacingChanged(paragraphSpacing);
            }

            @Override
            public void onThemeChanged(ThemeType themeType) {
                if (listener != null) listener.onThemeChanged(themeType);
            }

            @Override
            public void onOpenSettingsRequested() {
                closeDrawer();
                if (listener != null) listener.onOpenReadingSettingsRequested();
            }
        });

        this.sheetTranslate = root.findViewById(R.id.sheet_translate);
        this.vpTranslateDrawer = root.findViewById(R.id.vp_translate_drawer);

        LayoutInflater inflater = LayoutInflater.from(context);
        View translatePageView = inflater.inflate(R.layout.layout_reader_drawer_translate_page, vpTranslateDrawer, false);
        View glossaryPageView = inflater.inflate(R.layout.layout_reader_drawer_glossary_page, vpTranslateDrawer, false);

        this.translateView = new ReaderDrawerTranslateView(translatePageView, new ReaderDrawerTranslateView.OnTranslateActionListener() {
            @Override
            public void onToggleTranslationRequested() {
                if (listener != null) listener.onToggleTranslationRequested();
            }

            @Override
            public void onTranslateEntireBookRequested() {
                if (listener != null) listener.onTranslateEntireBookRequested();
            }

            @Override
            public void onClearTranslationCacheRequested() {
                if (listener != null) listener.onClearTranslationCacheRequested();
            }

            @Override
            public void onConfigureTranslationRequested() {
                if (listener != null) listener.onConfigureTranslationRequested();
            }

            @Override
            public void onOpenTranslationSettingsRequested() {
                if (listener != null) listener.onOpenTranslationSettingsRequested();
            }

            @Override
            public void onSourceLanguageChanged(@NonNull String sourceLangCode) {
                if (listener != null) listener.onSourceLanguageChanged(sourceLangCode);
            }

            @Override
            public void onTargetLanguageChanged(@NonNull String targetLangCode) {
                if (listener != null) listener.onTargetLanguageChanged(targetLangCode);
            }
        });

        this.glossaryView = new ReaderDrawerGlossaryView(glossaryPageView);

        if (vpTranslateDrawer != null) {
            vpTranslateDrawer.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                @Override
                public int getItemCount() {
                    return 2;
                }

                @Override
                public int getItemViewType(int position) {
                    return position;
                }

                @NonNull
                @Override
                public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    View page = (viewType == 0) ? translatePageView : glossaryPageView;
                    if (page.getParent() != null) {
                        ((ViewGroup) page.getParent()).removeView(page);
                    }
                    page.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    return new RecyclerView.ViewHolder(page) {};
                }

                @Override
                public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {}
            });
            vpTranslateDrawer.setOffscreenPageLimit(1);
            vpTranslateDrawer.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    super.onPageSelected(position);
                    if (position == 0) {
                        suppressNextGlossaryPageInit = false;
                        hideSoftKeyboard();
                    } else if (position == 1 && glossaryView != null) {
                        if (suppressNextGlossaryPageInit) {
                            suppressNextGlossaryPageInit = false;
                            return;
                        }
                        String sel = ReaderSelectionTracker.getInstance().getActiveSelectedText();
                        if (sel != null && !sel.trim().isEmpty()) {
                            glossaryView.onOpenedWithSelection(sel);
                        } else {
                            glossaryView.onOpenedWithoutSelection();
                        }
                    }
                }
            });
        }

        // 底部 4 键
        this.actionRowTopDivider = root.findViewById(R.id.action_row_top_divider);
        this.tabBtnCatalog = root.findViewById(R.id.tab_btn_catalog);
        this.ivActionCatalog = root.findViewById(R.id.iv_action_catalog);
        this.tvActionCatalog = root.findViewById(R.id.tv_action_catalog);
        this.indicatorTabCatalog = root.findViewById(R.id.indicator_tab_catalog);

        this.tabBtnDisplay = root.findViewById(R.id.tab_btn_display);
        this.ivActionDisplay = root.findViewById(R.id.iv_action_display);
        this.tvActionDisplay = root.findViewById(R.id.tv_action_display);
        this.indicatorTabDisplay = root.findViewById(R.id.indicator_tab_display);

        this.tabBtnTranslate = root.findViewById(R.id.tab_btn_translate);
        this.ivActionTranslate = root.findViewById(R.id.iv_action_translate);
        this.tvActionTranslate = root.findViewById(R.id.tv_action_translate);
        this.indicatorTabTranslate = root.findViewById(R.id.indicator_tab_translate);

        this.tabBtnSettings = root.findViewById(R.id.tab_btn_settings);
        this.ivActionSettings = root.findViewById(R.id.iv_action_settings);
        this.tvActionSettings = root.findViewById(R.id.tv_action_settings);
        this.indicatorTabSettings = root.findViewById(R.id.indicator_tab_settings);

        this.navBarSpacer = root.findViewById(R.id.nav_bar_spacer);

        initListeners();
    }

    private void initListeners() {
        // 进度区
        if (btnPrevChapter != null) {
            btnPrevChapter.setOnClickListener(v -> {
                if (listener != null) listener.onStepChapter(-1);
            });
        }
        if (btnNextChapter != null) {
            btnNextChapter.setOnClickListener(v -> {
                if (listener != null) listener.onStepChapter(1);
            });
        }
        if (seekBarProgress != null) {
            seekBarProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (tvBottomProgressVal != null) {
                        tvBottomProgressVal.setText(progress + "%");
                    }
                    if (fromUser && listener != null) {
                        listener.onSeekProgress(progress, true);
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    isUserDraggingProgress = true;
                    if (listener != null) {
                        listener.onProgressDragStarted();
                    }
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    isUserDraggingProgress = false;
                    if (listener != null) {
                        listener.onProgressDragStopped();
                    }
                }
            });
        }

        // 遮罩点击收起
        if (drawerBackdrop != null) {
            drawerBackdrop.setOnClickListener(v -> closeDrawer());
        }

        // 底部 4 键
        if (tabBtnCatalog != null) {
            tabBtnCatalog.setOnClickListener(v -> onTabClicked("catalog"));
        }
        if (tabBtnDisplay != null) {
            tabBtnDisplay.setOnClickListener(v -> onTabClicked("display"));
        }
        if (tabBtnTranslate != null) {
            tabBtnTranslate.setOnClickListener(v -> onTabClicked("translate"));
        }
        if (tabBtnSettings != null) {
            tabBtnSettings.setOnClickListener(v -> {
                closeDrawer();
                if (listener != null) listener.onOpenSettingsRequested();
            });
        }
    }

    public void onTabClicked(String tabKey) {
        if (tabKey == null) return;
        if (tabKey.equals(currentActiveTab)) {
            closeDrawer();
        } else {
            openDrawer(tabKey);
        }
    }

    public void openDrawer(String tabKey) {
        openDrawer(tabKey, 0);
    }

    private void openDrawer(String tabKey, int translatePageIndex) {
        if (tabKey == null) return;
        currentActiveTab = tabKey;

        if ("catalog".equals(tabKey) && catalogView != null) {
            catalogView.resetToCatalogListMode();
        }
        if ("translate".equals(tabKey) && vpTranslateDrawer != null && vpTranslateDrawer.getCurrentItem() != translatePageIndex) {
            vpTranslateDrawer.setCurrentItem(translatePageIndex, false);
        }

        // 顶出折叠进度条
        ejectProgressSection(true);

        // 显示遮罩
        if (drawerBackdrop != null) {
            drawerBackdrop.setVisibility(View.VISIBLE);
            drawerBackdrop.animate().alpha(1f).setDuration(220).start();
        }

        updateTabButtonsUi(tabKey);
        switchSheetContent(tabKey);

        int targetHeight = getDrawerTargetHeight(tabKey);
        animateViewportHeight(targetHeight);

        if (listener != null) {
            listener.onDrawerStateChanged(true, tabKey);
        }
    }

    public void openGlossaryDrawer(@Nullable String selectedSnippet) {
        suppressNextGlossaryPageInit = vpTranslateDrawer != null && vpTranslateDrawer.getCurrentItem() != 1;
        if (glossaryView != null) {
            if (selectedSnippet != null && !selectedSnippet.trim().isEmpty()) {
                glossaryView.onOpenedWithSelection(selectedSnippet);
            } else {
                glossaryView.onOpenedWithoutSelection();
            }
        }
        openDrawer("translate", 1);
    }

    public boolean isGlossaryDrawerVisible() {
        return "translate".equals(currentActiveTab)
                && vpTranslateDrawer != null
                && vpTranslateDrawer.getCurrentItem() == 1;
    }

    public void updateGlossarySourceText(@Nullable String selectedSnippet) {
        if (glossaryView != null) {
            glossaryView.updateSelectedSourceText(selectedSnippet);
        }
    }

    public void setBookContext(@Nullable String bookKey,
                               @Nullable String bookUri,
                               @Nullable String shelfId,
                               @Nullable String shelfName) {
        if (glossaryView != null) {
            glossaryView.setBookContext(bookKey, bookUri, shelfId, shelfName);
        }
    }

    public void closeDrawer() {
        if (currentActiveTab == null) return;
        currentActiveTab = null;
        suppressNextGlossaryPageInit = false;

        hideSoftKeyboard();

        if (catalogView != null) {
            catalogView.resetToCatalogListMode();
        }

        // 进度条归位
        ejectProgressSection(false);

        // 遮罩渐隐
        if (drawerBackdrop != null) {
            drawerBackdrop.animate().alpha(0f).setDuration(220).withEndAction(() -> {
                drawerBackdrop.setVisibility(View.GONE);
            }).start();
        }

        animateViewportHeight(0);
        updateTabButtonsUi(null);

        if (listener != null) {
            listener.onDrawerStateChanged(false, null);
        }
    }

    public boolean onBackPressed() {
        if (isDrawerOpen() && "catalog".equals(currentActiveTab)) {
            if (catalogView != null && catalogView.isInChangeRulesMode()) {
                return catalogView.handleBackPress();
            }
        }
        return false;
    }

    public void setScopeContext(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        if (catalogView != null) {
            catalogView.setScopeContext(settingsManager, settingCtx);
        }
        if (displayView != null) {
            displayView.setScopeContext(settingsManager, settingCtx);
        }
        if (translateView != null) {
            translateView.setScopeContext(settingsManager, settingCtx);
        }
    }

    public void refreshSettings() {
        if (displayView != null) {
            displayView.refreshSettings();
        }
        if (translateView != null) {
            translateView.refreshTranslationSettings();
        }
    }

    private void ejectProgressSection(boolean eject) {
        if (progressSection == null) return;
        int targetH = eject ? 0 : (int) dpToPx(44);
        float targetAlpha = eject ? 0f : 1f;

        ValueAnimator anim = ValueAnimator.ofInt(progressSection.getHeight(), targetH);
        anim.setDuration(240);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(animation -> {
            ViewGroup.LayoutParams lp = progressSection.getLayoutParams();
            if (lp != null) {
                lp.height = (int) animation.getAnimatedValue();
                progressSection.setLayoutParams(lp);
            }
        });
        progressSection.animate().alpha(targetAlpha).setDuration(200).start();
        anim.start();

        if (progressSectionDivider != null) {
            progressSectionDivider.setVisibility(eject ? View.GONE : View.VISIBLE);
        }
    }

    private void animateViewportHeight(int targetHeight) {
        if (drawerViewport == null) return;
        if (viewportAnimator != null && viewportAnimator.isRunning()) {
            viewportAnimator.cancel();
        }

        int currentHeight = drawerViewport.getHeight();
        viewportAnimator = ValueAnimator.ofInt(currentHeight, targetHeight);
        viewportAnimator.setDuration(260);
        viewportAnimator.setInterpolator(new DecelerateInterpolator());
        viewportAnimator.addUpdateListener(animation -> {
            ViewGroup.LayoutParams lp = drawerViewport.getLayoutParams();
            if (lp != null) {
                lp.height = (int) animation.getAnimatedValue();
                drawerViewport.setLayoutParams(lp);
            }
        });
        viewportAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (targetHeight == 0) {
                    if (catalogView != null) catalogView.setVisibility(View.GONE);
                    if (displayView != null) displayView.setVisibility(View.GONE);
                    if (sheetTranslate != null) sheetTranslate.setVisibility(View.GONE);
                }
            }
        });
        viewportAnimator.start();
    }

    private void switchSheetContent(String tabKey) {
        boolean isCat = "catalog".equals(tabKey);
        boolean isDisp = "display".equals(tabKey);
        boolean isTrans = "translate".equals(tabKey);

        if (catalogView != null) {
            catalogView.setVisibility(isCat ? View.VISIBLE : View.GONE);
            if (isCat) {
                catalogView.centerCurrentChapter();
            }
        }
        if (displayView != null) {
            displayView.setVisibility(isDisp ? View.VISIBLE : View.GONE);
        }
        if (sheetTranslate != null) {
            sheetTranslate.setVisibility(isTrans ? View.VISIBLE : View.GONE);
        }
    }

    private void updateTabButtonsUi(String activeKey) {
        setTabState("catalog".equals(activeKey), tabBtnCatalog, ivActionCatalog, tvActionCatalog, indicatorTabCatalog);
        setTabState("display".equals(activeKey), tabBtnDisplay, ivActionDisplay, tvActionDisplay, indicatorTabDisplay);
        setTabState("translate".equals(activeKey), tabBtnTranslate, ivActionTranslate, tvActionTranslate, indicatorTabTranslate);
        setTabState("settings".equals(activeKey), tabBtnSettings, ivActionSettings, tvActionSettings, indicatorTabSettings);
    }

    private void setTabState(boolean isActive, View tabRoot, ImageView icon, TextView text, View indicator) {
        if (tabRoot == null) return;
        int activeColor = (currentPalette != null) ? currentPalette.accentPrimary : 0xFF3E5F75;
        int inactiveColor = (currentPalette != null) ? currentPalette.textSub : 0xFF7A7266;

        if (icon != null) {
            icon.setColorFilter(isActive ? activeColor : inactiveColor);
            icon.setTranslationY(isActive ? -dpToPx(2) : 0f);
        }
        if (text != null) {
            text.setTextColor(isActive ? activeColor : inactiveColor);
        }
        if (indicator != null) {
            indicator.setVisibility(isActive ? View.VISIBLE : View.GONE);
            if (isActive && currentPalette != null) {
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(dpToPx(999));
                pill.setColor(currentPalette.accentPrimary);
                indicator.setBackground(pill);
            }
        }
    }

    private int getDrawerTargetHeight(String tabKey) {
        if ("display".equals(tabKey)) {
            return (int) dpToPx(172); // 显示抽屉松散舒展高度
        }
        if ("translate".equals(tabKey)) {
            return (int) dpToPx(138); // 翻译抽屉黄金比例紧凑高度 (严格遵循设计稿 138dp)
        }
        if ("catalog".equals(tabKey)) {
            int headerH = 40;
            int listPadding = 14;
            int itemH = 35;
            int chCount = (currentDocument != null) ? currentDocument.getChapterCount() : 0;
            int naturalH = headerH + listPadding + (chCount * itemH);
            int maxCatalogH = 228; // 限高约 38% 屏高上限
            return (int) dpToPx(Math.min(naturalH, maxCatalogH));
        }
        return (int) dpToPx(170);
    }

    public void setProgress(int percent) {
        if (!isUserDraggingProgress && seekBarProgress != null) {
            seekBarProgress.setProgress(percent);
            if (tvBottomProgressVal != null) {
                tvBottomProgressVal.setText(percent + "%");
            }
        }
    }

    public void updateChapter(int index, int totalChapters, String title) {
        this.currentChapterIndex = index;
        if (catalogView != null) {
            catalogView.updateChapter(index, totalChapters, title);
        }
        boolean hasPrev = index > 0;
        boolean hasNext = totalChapters > 0 && index < totalChapters - 1;
        if (btnPrevChapter != null) {
            btnPrevChapter.setEnabled(hasPrev);
            btnPrevChapter.setAlpha(hasPrev ? 1.0f : 0.35f);
        }
        if (btnNextChapter != null) {
            btnNextChapter.setEnabled(hasNext);
            btnNextChapter.setAlpha(hasNext ? 1.0f : 0.35f);
        }
    }

    public void setDocument(Document doc, int currentChapterIndex) {
        this.currentDocument = doc;
        this.currentChapterIndex = currentChapterIndex;
        if (catalogView != null) {
            catalogView.setChapters(doc != null ? doc.getChapters() : null, currentChapterIndex);
        }
        int totalChapters = (doc != null) ? doc.getChapterCount() : 0;
        Chapter ch = (doc != null) ? doc.getChapter(currentChapterIndex) : null;
        updateChapter(currentChapterIndex, totalChapters, ch != null ? ch.getTitle() : "");
    }



    public void setTranslationActive(boolean isActive) {
        this.isTranslationActive = isActive;
        if (translateView != null) {
            translateView.setTranslationActive(isActive);
        }
    }

    public void show() {
        if (bottomConsoleDock == null) return;
        isDockVisible = true;
        bottomConsoleDock.setVisibility(View.VISIBLE);
        bottomConsoleDock.setAlpha(0f);
        bottomConsoleDock.setTranslationY(bottomConsoleDock.getHeight() > 0 ? bottomConsoleDock.getHeight() : dpToPx(120));
        bottomConsoleDock.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200)
                .setListener(null)
                .start();
    }

    public void hide() {
        if (bottomConsoleDock == null) return;
        isDockVisible = false;
        closeDrawer();

        bottomConsoleDock.animate()
                .alpha(0f)
                .translationY(bottomConsoleDock.getHeight() > 0 ? bottomConsoleDock.getHeight() : dpToPx(120))
                .setDuration(200)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        bottomConsoleDock.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    public boolean isVisible() {
        return isDockVisible;
    }

    public boolean isDrawerOpen() {
        return currentActiveTab != null;
    }

    private void hideSoftKeyboard() {
        if (context != null && bottomConsoleDock != null) {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(bottomConsoleDock.getWindowToken(), 0);
            }
        }
    }

    public void setNavBarHeight(int height) {
        if (navBarSpacer != null) {
            if (height > 0) {
                navBarSpacer.setVisibility(View.VISIBLE);
                if (navBarSpacer.getLayoutParams().height != height) {
                    navBarSpacer.getLayoutParams().height = height;
                    navBarSpacer.requestLayout();
                }
            } else {
                navBarSpacer.setVisibility(View.GONE);
                if (navBarSpacer.getLayoutParams().height != 0) {
                    navBarSpacer.getLayoutParams().height = 0;
                    navBarSpacer.requestLayout();
                }
            }
        }
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        this.currentPalette = palette;

        // 底座大卡片圆角背景
        if (bottomConsoleDock != null) {
            GradientDrawable dockBg = new GradientDrawable();
            float r = dpToPx(20);
            dockBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            dockBg.setColor(palette.dockBg);
            bottomConsoleDock.setBackground(dockBg);
        }

        // 视口背景
        if (drawerViewport != null) {
            drawerViewport.setBackgroundColor(palette.drawerSurface);
        }

        // 分割线
        if (progressSectionDivider != null) progressSectionDivider.setBackgroundColor(palette.carveDivider);
        if (actionRowTopDivider != null) actionRowTopDivider.setBackgroundColor(palette.carveDivider);
        if (navBarSpacer != null) navBarSpacer.setBackgroundColor(palette.dockBg);

        // 进度区
        if (progressSection != null) progressSection.setBackgroundColor(palette.dockBg);
        if (tvPrevCh != null) tvPrevCh.setTextColor(palette.textSub);
        if (ivPrevCh != null) ivPrevCh.setColorFilter(palette.textSub);
        if (tvNextCh != null) tvNextCh.setTextColor(palette.textSub);
        if (ivNextCh != null) ivNextCh.setColorFilter(palette.textSub);
        if (tvBottomProgressVal != null) tvBottomProgressVal.setTextColor(palette.textHeavy);
        if (seekBarProgress != null) {
            seekBarProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(palette.accentPrimary));
            seekBarProgress.setThumbTintList(android.content.res.ColorStateList.valueOf(palette.accentPrimary));
        }

        // 委托独立抽屉视图应用主题
        if (catalogView != null) catalogView.applyTheme(palette);
        if (displayView != null) displayView.applyTheme(palette);
        if (translateView != null) translateView.applyTheme(palette);
        if (glossaryView != null) glossaryView.applyTheme(palette);

        // 底部 4 键更新当前指示条与着色
        updateTabButtonsUi(currentActiveTab);
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    public View getView() {
        return bottomConsoleDock;
    }

    public ReaderDrawerCatalogView getCatalogView() {
        return catalogView;
    }

    public ReaderDrawerDisplayView getDisplayView() {
        return displayView;
    }

    public ReaderDrawerTranslateView getTranslateView() {
        return translateView;
    }

    public ReaderDrawerGlossaryView getGlossaryView() {
        return glossaryView;
    }
}
