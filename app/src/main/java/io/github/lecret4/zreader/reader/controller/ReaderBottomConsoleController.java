package io.github.lecret4.zreader.reader.controller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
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
import io.github.lecret4.zreader.reader.ao3.Ao3WorkDetector;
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
        void onBrightnessChanged(float brightnessPercent);
        void onFontSizeChanged(float fontSize);
        void onLineSpacingChanged(float lineSpacing);
        void onParagraphSpacingChanged(int paragraphSpacing);
        void onOrigTransSpacingChanged(float origTransSpacing);
        void onScreenHorizontalMarginChanged(int marginDp);
        void onParagraphIndentChanged(int indentSpaces);
        void onFontFamilyChanged(@NonNull String fontId);
        void onFontWeightChanged(float fontWeight);
        void onLetterSpacingChanged(float letterSpacing);
        void onImportFontRequested();
        void onCustomFontsMutated(@Nullable String fallbackFontId);
        void onThemeChanged(ThemeType themeType);
        void onThemeSettingChanged(@NonNull io.github.lecret4.zreader.settings.model.ThemeSetting themeSetting);
        void onImportBgImageRequested();
        void onRemoveBgImageRequested();
        void onBgOverlayAlphaChanged(int alphaPercent);
        void onKeepScreenOnChanged(boolean enabled);
        void onHideStatusBarChanged(boolean enabled);
        void onHideNavBarChanged(boolean enabled);
        void onVolumeKeyTurnChanged(boolean enabled);
        void onPageAnimationChanged(@NonNull io.github.lecret4.zreader.settings.model.PageAnimation pageAnimation);
        void onCommentPreviewMaxCharsChanged(int maxChars);
        void onOpenSettingsRequested();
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
    @Nullable
    private ViewStub stubBottomConsole;
    @Nullable
    private View bottomConsoleDock;
    private final View drawerBackdrop;
    private final OnBottomConsoleActionListener listener;

    // 进度条区
    @Nullable private LinearLayout progressSection;
    @Nullable private View btnPrevChapter;
    @Nullable private ImageView ivPrevCh;
    @Nullable private TextView tvPrevCh;
    @Nullable private SeekBar seekBarProgress;
    @Nullable private TextView tvBottomProgressVal;
    @Nullable private View btnNextChapter;
    @Nullable private TextView tvNextCh;
    @Nullable private ImageView ivNextCh;
    @Nullable private View progressSectionDivider;

    // 抽屉视口与懒加载占位 Stub
    @Nullable private FrameLayout drawerViewport;
    @Nullable private ViewStub stubSheetCatalog;
    @Nullable private ViewStub stubSheetDisplay;
    @Nullable private ViewStub stubSheetTranslate;

    // 解耦的三大抽屉独立视图类（按需懒加载实例化）
    @Nullable private ReaderDrawerCatalogView catalogView;
    @Nullable private ReaderDrawerDisplayView displayView;
    @Nullable private View sheetTranslate;
    @Nullable private ViewPager2 vpTranslateDrawer;
    @Nullable private ReaderDrawerTranslateView translateView;
    @Nullable private ReaderDrawerGlossaryView glossaryView;

    // 底部 4 键
    @Nullable private View actionRowTopDivider;
    @Nullable private View tabBtnCatalog;
    @Nullable private ImageView ivActionCatalog;
    @Nullable private TextView tvActionCatalog;
    @Nullable private View indicatorTabCatalog;

    @Nullable private View tabBtnDisplay;
    @Nullable private ImageView ivActionDisplay;
    @Nullable private TextView tvActionDisplay;
    @Nullable private View indicatorTabDisplay;

    @Nullable private View tabBtnTranslate;
    @Nullable private ImageView ivActionTranslate;
    @Nullable private TextView tvActionTranslate;
    @Nullable private View indicatorTabTranslate;

    @Nullable private View tabBtnSettings;
    @Nullable private ImageView ivActionSettings;
    @Nullable private TextView tvActionSettings;
    @Nullable private View indicatorTabSettings;

    @Nullable private View navBarSpacer;

    // 状态与延迟绑定的数据缓存
    private boolean isDockVisible = false;
    private String currentActiveTab = null;
    private boolean suppressNextGlossaryPageInit = false;
    private boolean isTranslationActive = false;
    private boolean isUserDraggingProgress = false;
    private int currentChapterIndex = 0;
    private int cachedTotalChapters = 0;
    private String cachedChapterTitle = "";
    private int cachedProgressPercent = 0;
    private int cachedNavBarHeight = 0;
    private Document currentDocument = null;
    private ReaderThemePalette currentPalette;
    @Nullable private SettingManager cachedSettingsManager;
    @Nullable private SettingContext cachedSettingCtx;
    @Nullable private String cachedBookKey;
    @Nullable private String cachedBookUri;
    @Nullable private String cachedBookShelfId;
    @Nullable private String cachedBookShelfName;

    private ValueAnimator viewportAnimator = null;

    public ReaderBottomConsoleController(@NonNull View root, @NonNull OnBottomConsoleActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;
        this.drawerBackdrop = root.findViewById(R.id.drawer_scrim_backdrop);
        if (drawerBackdrop != null) {
            drawerBackdrop.setOnClickListener(v -> closeDrawer());
        }

        this.stubBottomConsole = root.findViewById(R.id.stub_reader_bottom_console);
        View existingDock = root.findViewById(R.id.bottom_console_dock);
        if (existingDock != null) {
            bindDockViews(existingDock);
        }
    }

    private void ensureDockInflated() {
        if (bottomConsoleDock != null || stubBottomConsole == null) {
            return;
        }
        View inflated = stubBottomConsole.inflate();
        stubBottomConsole = null;
        if (inflated != null) {
            bindDockViews(inflated);
            applyCachedDockState();
        }
    }

    private void bindDockViews(@NonNull View dock) {
        this.bottomConsoleDock = dock;

        // 消费底座空白点击，阻止误触收起抽屉
        dock.setClickable(true);
        dock.setFocusable(true);
        dock.setOnClickListener(v -> {});

        // 进度区
        this.progressSection = dock.findViewById(R.id.reader_progress_section);
        this.btnPrevChapter = dock.findViewById(R.id.btn_step_prev_chapter);
        this.ivPrevCh = dock.findViewById(R.id.iv_prev_ch);
        this.tvPrevCh = dock.findViewById(R.id.tv_prev_ch);
        this.seekBarProgress = dock.findViewById(R.id.reader_progress_bar);
        this.tvBottomProgressVal = dock.findViewById(R.id.tv_bottom_progress_val);
        this.btnNextChapter = dock.findViewById(R.id.btn_step_next_chapter);
        this.tvNextCh = dock.findViewById(R.id.tv_next_ch);
        this.ivNextCh = dock.findViewById(R.id.iv_next_ch);
        this.progressSectionDivider = dock.findViewById(R.id.progress_section_divider);

        // 抽屉视口与懒加载 Stub
        this.drawerViewport = dock.findViewById(R.id.drawer_viewport);
        if (drawerViewport != null) {
            drawerViewport.setClickable(true);
            drawerViewport.setFocusable(true);
            drawerViewport.setOnClickListener(v -> {});
        }
        this.stubSheetCatalog = dock.findViewById(R.id.stub_sheet_catalog);
        this.stubSheetDisplay = dock.findViewById(R.id.stub_sheet_display);
        this.stubSheetTranslate = dock.findViewById(R.id.stub_sheet_translate);

        // 底部 4 键
        this.actionRowTopDivider = dock.findViewById(R.id.action_row_top_divider);
        this.tabBtnCatalog = dock.findViewById(R.id.tab_btn_catalog);
        this.ivActionCatalog = dock.findViewById(R.id.iv_action_catalog);
        this.tvActionCatalog = dock.findViewById(R.id.tv_action_catalog);
        this.indicatorTabCatalog = dock.findViewById(R.id.indicator_tab_catalog);

        this.tabBtnDisplay = dock.findViewById(R.id.tab_btn_display);
        this.ivActionDisplay = dock.findViewById(R.id.iv_action_display);
        this.tvActionDisplay = dock.findViewById(R.id.tv_action_display);
        this.indicatorTabDisplay = dock.findViewById(R.id.indicator_tab_display);

        this.tabBtnTranslate = dock.findViewById(R.id.tab_btn_translate);
        this.ivActionTranslate = dock.findViewById(R.id.iv_action_translate);
        this.tvActionTranslate = dock.findViewById(R.id.tv_action_translate);
        this.indicatorTabTranslate = dock.findViewById(R.id.indicator_tab_translate);

        this.tabBtnSettings = dock.findViewById(R.id.tab_btn_settings);
        this.ivActionSettings = dock.findViewById(R.id.iv_action_settings);
        this.tvActionSettings = dock.findViewById(R.id.tv_action_settings);
        this.indicatorTabSettings = dock.findViewById(R.id.indicator_tab_settings);

        this.navBarSpacer = dock.findViewById(R.id.nav_bar_spacer);

        initListeners();
    }

    private void applyCachedDockState() {
        setNavBarHeight(cachedNavBarHeight);
        setProgress(cachedProgressPercent);
        updateChapter(currentChapterIndex, cachedTotalChapters, cachedChapterTitle);
        if (currentPalette != null) {
            applyTheme(currentPalette);
        }
    }

    private void ensureCatalogView() {
        ensureDockInflated();
        if (catalogView != null || bottomConsoleDock == null) {
            return;
        }
        if (stubSheetCatalog != null) {
            stubSheetCatalog.inflate();
            stubSheetCatalog = null;
        }
        if (bottomConsoleDock.findViewById(R.id.sheet_catalog) == null) {
            return;
        }
        this.catalogView = new ReaderDrawerCatalogView(bottomConsoleDock, new ReaderDrawerCatalogView.OnCatalogActionListener() {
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
        if (currentDocument != null) {
            catalogView.setAo3Work(Ao3WorkDetector.isAo3Work(currentDocument));
            catalogView.setChapters(currentDocument.getChapters(), currentChapterIndex);
        } else {
            catalogView.setAo3Work(false);
        }
        catalogView.updateChapter(currentChapterIndex, cachedTotalChapters, cachedChapterTitle);
        if (cachedSettingsManager != null || cachedSettingCtx != null) {
            catalogView.setScopeContext(cachedSettingsManager, cachedSettingCtx);
        }
        if (currentPalette != null) {
            catalogView.applyTheme(currentPalette);
        }
    }

    private void ensureDisplayView() {
        ensureDockInflated();
        if (displayView != null || bottomConsoleDock == null) {
            return;
        }
        if (stubSheetDisplay != null) {
            stubSheetDisplay.inflate();
            stubSheetDisplay = null;
        }
        if (bottomConsoleDock.findViewById(R.id.sheet_display) == null) {
            return;
        }
        this.displayView = new ReaderDrawerDisplayView(bottomConsoleDock, new ReaderDrawerDisplayView.OnDisplayActionListener() {
            @Override
            public void onBrightnessChanged(float brightnessPercent) {
                if (listener != null) listener.onBrightnessChanged(brightnessPercent);
            }

            @Override
            public void onFontSizeChanged(float fontSize) {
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
            public void onOrigTransSpacingChanged(float origTransSpacing) {
                if (listener != null) listener.onOrigTransSpacingChanged(origTransSpacing);
            }

            @Override
            public void onScreenHorizontalMarginChanged(int marginDp) {
                if (listener != null) listener.onScreenHorizontalMarginChanged(marginDp);
            }

            @Override
            public void onParagraphIndentChanged(int indentSpaces) {
                if (listener != null) listener.onParagraphIndentChanged(indentSpaces);
            }

            @Override
            public void onFontFamilyChanged(@NonNull String fontId) {
                if (listener != null) listener.onFontFamilyChanged(fontId);
            }

            @Override
            public void onFontWeightChanged(float fontWeight) {
                if (listener != null) listener.onFontWeightChanged(fontWeight);
            }

            @Override
            public void onLetterSpacingChanged(float letterSpacing) {
                if (listener != null) listener.onLetterSpacingChanged(letterSpacing);
            }

            @Override
            public void onImportFontRequested() {
                if (listener != null) listener.onImportFontRequested();
            }

            @Override
            public void onCustomFontsMutated(@Nullable String fallbackFontId) {
                if (listener != null) listener.onCustomFontsMutated(fallbackFontId);
            }

            @Override
            public void onThemeChanged(ThemeType themeType) {
                if (listener != null) listener.onThemeChanged(themeType);
            }

            @Override
            public void onThemeSettingChanged(@NonNull io.github.lecret4.zreader.settings.model.ThemeSetting themeSetting) {
                if (listener != null) listener.onThemeSettingChanged(themeSetting);
            }

            @Override
            public void onImportBgImageRequested() {
                if (listener != null) listener.onImportBgImageRequested();
            }

            @Override
            public void onRemoveBgImageRequested() {
                if (listener != null) listener.onRemoveBgImageRequested();
            }

            @Override
            public void onBgOverlayAlphaChanged(int alphaPercent) {
                if (listener != null) listener.onBgOverlayAlphaChanged(alphaPercent);
            }

            @Override
            public void onKeepScreenOnChanged(boolean enabled) {
                if (listener != null) listener.onKeepScreenOnChanged(enabled);
            }

            @Override
            public void onHideStatusBarChanged(boolean enabled) {
                if (listener != null) listener.onHideStatusBarChanged(enabled);
            }

            @Override
            public void onHideNavBarChanged(boolean enabled) {
                if (listener != null) listener.onHideNavBarChanged(enabled);
            }

            @Override
            public void onVolumeKeyTurnChanged(boolean enabled) {
                if (listener != null) listener.onVolumeKeyTurnChanged(enabled);
            }

            @Override
            public void onPageAnimationChanged(@NonNull io.github.lecret4.zreader.settings.model.PageAnimation pageAnimation) {
                if (listener != null) listener.onPageAnimationChanged(pageAnimation);
            }

            @Override
            public void onCommentPreviewMaxCharsChanged(int maxChars) {
                if (listener != null) listener.onCommentPreviewMaxCharsChanged(maxChars);
            }

            @Override
            public void onDrawerContentHeightChanged(int targetHeightPx) {
                if ("display".equals(currentActiveTab)) {
                    animateViewportHeight(targetHeightPx);
                }
            }
        });
        if (cachedSettingsManager != null || cachedSettingCtx != null) {
            displayView.setScopeContext(cachedSettingsManager, cachedSettingCtx);
        } else {
            displayView.refreshSettings();
        }
        if (currentPalette != null) {
            displayView.applyTheme(currentPalette);
        }
    }

    private void ensureTranslateDrawer() {
        ensureDockInflated();
        if (translateView != null || bottomConsoleDock == null) {
            return;
        }
        if (stubSheetTranslate != null) {
            stubSheetTranslate.inflate();
            stubSheetTranslate = null;
        }
        this.sheetTranslate = bottomConsoleDock.findViewById(R.id.sheet_translate);
        this.vpTranslateDrawer = bottomConsoleDock.findViewById(R.id.vp_translate_drawer);
        if (sheetTranslate == null) {
            return;
        }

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

        if (cachedBookKey != null || cachedBookUri != null || cachedBookShelfId != null || cachedBookShelfName != null) {
            glossaryView.setBookContext(cachedBookKey, cachedBookUri, cachedBookShelfId, cachedBookShelfName);
        }
        if (cachedSettingsManager != null || cachedSettingCtx != null) {
            translateView.setScopeContext(cachedSettingsManager, cachedSettingCtx);
        }
        translateView.setTranslationActive(isTranslationActive);
        if (currentPalette != null) {
            translateView.applyTheme(currentPalette);
            glossaryView.applyTheme(currentPalette);
        }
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

        // 遮罩点击收起已在构造阶段绑定，此处不重复绑定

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
        ensureDockInflated();
        if ("catalog".equals(tabKey)) {
            ensureCatalogView();
        } else if ("display".equals(tabKey)) {
            ensureDisplayView();
        } else if ("translate".equals(tabKey)) {
            ensureTranslateDrawer();
        }
        currentActiveTab = tabKey;

        if ("catalog".equals(tabKey) && catalogView != null) {
            catalogView.resetToCatalogListMode();
        }
        if ("display".equals(tabKey) && displayView != null) {
            displayView.resetToDefaultTab();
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
        ensureTranslateDrawer();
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
        this.cachedBookKey = bookKey;
        this.cachedBookUri = bookUri;
        this.cachedBookShelfId = shelfId;
        this.cachedBookShelfName = shelfName;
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
        if (displayView != null) {
            displayView.clearInputFocusAndCommit();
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
        this.cachedSettingsManager = settingsManager;
        this.cachedSettingCtx = settingCtx;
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
            return displayView != null
                    ? displayView.computeDesiredHeightPx()
                    : (int) dpToPx(ReaderDrawerDisplayView.MAX_DRAWER_HEIGHT_DP);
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
        this.cachedProgressPercent = percent;
        if (!isUserDraggingProgress && seekBarProgress != null) {
            seekBarProgress.setProgress(percent);
            if (tvBottomProgressVal != null) {
                tvBottomProgressVal.setText(percent + "%");
            }
        }
    }

    public void updateChapter(int index, int totalChapters, String title) {
        this.currentChapterIndex = index;
        this.cachedTotalChapters = totalChapters;
        this.cachedChapterTitle = title != null ? title : "";
        if (catalogView != null) {
            catalogView.updateChapter(index, totalChapters, this.cachedChapterTitle);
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
            catalogView.setAo3Work(doc != null && Ao3WorkDetector.isAo3Work(doc));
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

    public void hideImmediate() {
        isDockVisible = false;
        currentActiveTab = null;
        if (drawerBackdrop != null) {
            drawerBackdrop.animate().cancel();
            drawerBackdrop.setVisibility(View.GONE);
        }
        if (bottomConsoleDock != null) {
            bottomConsoleDock.animate().cancel();
            bottomConsoleDock.setVisibility(View.GONE);
        }
    }

    public void show() {
        ensureDockInflated();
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
        isDockVisible = false;
        if (bottomConsoleDock == null) return;
        closeDrawer();

        bottomConsoleDock.animate()
                .alpha(0f)
                .translationY(bottomConsoleDock.getHeight() > 0 ? bottomConsoleDock.getHeight() : dpToPx(120))
                .setDuration(200)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (bottomConsoleDock != null) {
                            bottomConsoleDock.setVisibility(View.GONE);
                        }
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
        this.cachedNavBarHeight = height;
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
