package io.github.lecret4.zreader.ao3.ui;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.EmptyStateStyleHelper;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkUpdatePayload;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.data.Ao3AutocompleteEngine;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3FilterFavoriteStore;
import io.github.lecret4.zreader.ao3.data.Ao3FilterHistoryQueue;
import io.github.lecret4.zreader.ao3.data.Ao3FilterLayoutStore;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterConditionGroup;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3FilterPillState;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.shelf.ShelfActionHelper;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.storage.Ao3CacheData;
import io.github.lecret4.zreader.storage.Ao3ScrollPosition;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.translation.coordinator.BatchUpdateBuffer;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.coordinator.ViewportScheduler;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.lecret4.zreader.common.text.UiText;

/**
 * AO3 模块前端交互控制器 (Ao3PageController)
 * 职责：
 * 1. 驱动普通流式搜文视口、20篇分页组件与智能联想浮层；
 * 2. 调度 AO3 全能筛选抽屉并同步活跃胶囊；
 * 3. 严格实现标签内匹配字符精准高亮；
 * 4. 接入 Themable 架构，响应 App 主题换色分发。
 */
public class Ao3PageController implements Themable, Ao3WorkAdapter.OnWorkItemActionListener {

    public interface FullscreenHost {
        void onAo3FullscreenStateChanged(boolean fullscreen,
                                         boolean hideStatusBar,
                                         boolean transparentStatusBar,
                                         boolean hideNavBar,
                                         boolean animate);

        default void onAo3StickyFilterBarVisibilityChanged(boolean visible) {}
    }

    private static final String TAG = "Ao3PageController";

    private final Context context;
    private final View rootView;
    private final Ao3DataManager dataManager;
    private final Ao3FilterHistoryQueue filterHistoryQueue;
    private final Ao3FilterFavoriteStore filterFavoriteStore;
    private final Ao3FilterLayoutStore filterLayoutStore;
    private final Ao3FilterParams filterParams = new Ao3FilterParams();
    private final Ao3FilterParams appliedFilterParams = new Ao3FilterParams();
    private final Ao3FilterPillState pillState = new Ao3FilterPillState();
    private final IStorageService storageService;

    /**
     * 单页作品显示数量基准
     * 与 AO3 官网原生 20 篇/页 1:1 对齐，保证翻页仅向官网申请单页数据
     */
    public static final int DEFAULT_PAGE_SIZE = 20;

    // 状态
    private int currentPage = 1;
    private int totalPages = 1;
    private int totalCount = 0;
    private int pageSize = DEFAULT_PAGE_SIZE; // UI 分页作品数 (默认为 20 篇/页)
    private boolean isTranslationEnabled = false; // AO3 全局翻译总开关
    private final SettingManager settingManager;
    private String lastWorkInfoTransFingerprint = "";
    private long lastWorkInfoTransRevision = -1L;
    private final SettingManager.OnSettingsChangeListener settingsChangeListener;
    private ThemePalette currentPalette;

    // 联想控制：统一委托 Ao3AutocompleteEngine.Session 处理防抖与缓存
    private static final long SEARCH_DEBOUNCE_MS = 350L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Ao3AutocompleteEngine.Session autocompleteSession;
    private boolean suppressNextEmptyAutocomplete = false;

    // UI 组件
    private View headerView;
    private View footerView;
    private View emptyView;
    private TextView tvAo3EmptyTitle;
    private TextView tvAo3EmptyDesc;
    private View btnAo3EmptyPrimary;
    private ImageView ivAo3EmptyPrimaryIcon;
    private TextView tvAo3EmptyPrimaryText;
    private View btnAo3EmptySecondary;
    private ImageView ivAo3EmptySecondaryIcon;
    private TextView tvAo3EmptySecondaryText;
    @Nullable
    private String lastLoadErrorMessage = null;
    private View topSearchArea;
    private LinearLayout searchCapsuleBox;
    private ImageView ivSearchIcon;
    private EditText etSearch;
    private ImageView ivSearchClear;
    private View btnFilter;
    private ImageView ivFilterIcon;
    private View btnTranslate;
    private ImageView ivTranslateIcon;
    private View layoutSearchMetaBar;
    private TextView tvMetaPageSummary;
    private TextView tvMetaTotalCount;
    private TagFlowLayout flowActivePills;
    private View dividerActiveFiltersVertical;
    private View btnHistory;
    private ImageView ivHistoryIcon;
    private View layoutApplyBar;
    private boolean isApplyBarVisible = false;
    private TextView btnApplyNewFilter;
    private View btnResetFilter;
    private ImageView ivResetFilterIcon;
    private View dividerActiveFilters;

    // 顶部固定悬浮待应用筛选条
    private View layoutStickyFilterBar;
    private TwoRowTagScrollView hsvStickyPills;
    private TwoRowHorizontalTagLayout flowStickyPills;
    private View dividerStickyFiltersVertical;
    private View btnStickyOpenFilter;
    private ImageView ivStickyOpenFilterIcon;
    private View dividerStickyFilters;
    private View dividerStickyBottomEdge;
    private TextView btnStickyApplyNewFilter;
    private View btnStickyResetFilter;
    private ImageView ivStickyResetFilterIcon;
    private boolean isStickyFilterBarVisible = false;
    @Nullable
    private Ao3FilterParams suppressedStickyFilterSnapshot = null;
    private boolean suppressStickyForNextSearch = false;
    private long activeSearchRequestToken = 0L;

    // 顶部分页组件与顶部总数标题
    private TextView tvTopWorksCountTitle;
    private View layoutTopPagination;
    private TextView btnTopPagePrev;
    private TextView btnTopPageNext;
    private LinearLayout layoutTopPageNumbers;
    private EditText etTopJumpPage;
    private TextView btnTopJumpAction;
    private TextView tvTopJumpPrefix;
    private TextView tvTopJumpSuffix;

    private RecyclerView rvWorks;
    private ImageView ivBgImage;
    private Ao3WorkAdapter workAdapter;
    private Ao3WorkTranslationController translationController;
    private long lastScrollPosUpdateUptime = 0L;

    // 底部分页组件
    private View layoutPagination;
    private TextView tvPaginationSummary;
    private TextView btnPagePrev;
    private TextView btnPageNext;
    private LinearLayout layoutPageNumbers;
    private EditText etJumpPage;
    private TextView btnJumpAction;
    private TextView tvJumpPrefix;
    private TextView tvJumpSuffix;

    // 联想浮层
    private MaterialCardView cardAutocomplete;
    private TextView tvAutocompleteTitle;
    private View btnCloseAutocomplete;
    private View dividerAutocomplete;
    private RecyclerView rvAutocompleteList;
    private Ao3AutocompleteAdapter autocompleteAdapter;

    // 浮动回到顶部按键 (FAB)
    private MaterialCardView btnBackToTop;
    private ImageView ivBackToTop;
    private boolean isBackToTopVisible = false;

    // 筛选器弹窗与搜索栏双向绑定
    private Ao3FilterBottomSheetDialog activeFilterDialog;
    private Ao3FilterHistoryDialog activeHistoryDialog;
    private boolean isSyncingKeyword = false;

    // 标记当前是否正在从缓存恢复数据中，避免恢复过程触发的初始布局或 scrollTo 覆盖缓存的滚动位置
    private boolean isRestoringCache = false;
    private Ao3ScrollPosition pendingRestorePosition = null;
    private final GlossaryManager.OnGlossaryChangeListener glossaryChangeListener;
    private final ShelfManager.OnShelfChangeListener shelfChangeListener;
    private final Ao3FilterLayoutStore.OnLayoutChangeListener filterLayoutChangeListener;

    // 沉浸式全屏状态与手势配置
    @Nullable
    private FullscreenHost fullscreenHost;
    private boolean isFullscreen = false;
    private int statusBarInsetPx = 0;
    private int topSearchBasePaddingTop = 0;
    private boolean enterSwipeDown = false;
    private boolean enterReclickTab = true;
    private boolean enterPinchOut = false;
    private boolean exitSwipeUp = false;
    private boolean exitBackKey = true;
    private boolean exitPinchIn = false;
    private boolean fullscreenHideStatusBar = true;
    private boolean fullscreenTransparentStatusBar = true;
    private boolean fullscreenHideNavBar = true;
    private boolean keepBgScaled = false;
    private int fullViewportHeightPx = 0;
    private boolean userScrollInitiated = false;
    private float downScrollAccumPx = 0f;
    private float upScrollAccumPx = 0f;
    private float swipeFullscreenThresholdPx = 0f;

    public Ao3PageController(@NonNull Context context, @NonNull View rootView) {
        this.context = context;
        this.rootView = rootView;
        this.glossaryChangeListener = event -> {
            if (this.rootView != null) {
                this.rootView.post(this::syncTranslationEnabled);
            }
        };
        this.shelfChangeListener = shelves -> {
            if (this.rootView != null) {
                this.rootView.post(this::syncInShelfStatus);
            } else {
                syncInShelfStatus();
            }
        };
        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        this.dataManager = Ao3DataManager.getInstance(context);
        this.filterHistoryQueue = Ao3FilterHistoryQueue.getInstance(context);
        this.filterFavoriteStore = Ao3FilterFavoriteStore.getInstance(context);
        this.filterLayoutStore = Ao3FilterLayoutStore.getInstance(context);
        this.filterLayoutChangeListener = newConfig -> {
            Runnable applyOrderUpdate = this::updateMetaAndActivePills;
            if (this.rootView != null) {
                this.rootView.post(applyOrderUpdate);
            } else {
                applyOrderUpdate.run();
            }
        };
        this.filterLayoutStore.addListener(filterLayoutChangeListener);
        AppServices.init(context);
        this.storageService = io.github.lecret4.zreader.storage.StorageManager.getInstance(context);
        this.settingManager = SettingManager.getInstance(context);
        this.isTranslationEnabled = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
        this.lastWorkInfoTransFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
        this.lastWorkInfoTransRevision = settingManager.getRevision(SettingContext.workInfo());
        this.settingsChangeListener = (changedCtx, changedKeys) -> {
            if (this.settingManager == null || (!changedCtx.isGlobal() && !changedCtx.isWorkInfo())) return;
            boolean fullscreenConfigChanged = hasFullscreenSettingChange(changedKeys);
            boolean checkTransConfig = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.hasTranslationSwitchOrWorkInfoConfigChange(changedKeys);
            boolean checkCardDisplay = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.hasCardDisplayChange(changedKeys);
            if (!fullscreenConfigChanged && !checkTransConfig && !checkCardDisplay) return;
            boolean enabled = Boolean.TRUE.equals(this.settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
            boolean configChanged = false;
            if (checkTransConfig) {
                this.lastWorkInfoTransRevision = this.settingManager.getRevision(SettingContext.workInfo());
                String newFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(this.settingManager);
                configChanged = !newFingerprint.equals(this.lastWorkInfoTransFingerprint);
                if (configChanged) {
                    this.lastWorkInfoTransFingerprint = newFingerprint;
                    TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
                }
            }
            final boolean finalConfigChanged = configChanged;
            final boolean bgChanged = changedKeys != null && changedKeys.contains(SettingKey.AO3_CARD_BG_IMAGE);
            Runnable applyUiUpdate = () -> {
                if (fullscreenConfigChanged) {
                    reloadFullscreenConfig();
                }
                if (!checkTransConfig && !checkCardDisplay) {
                    return;
                }
                if (bgChanged) {
                    applyBackgroundImage(currentPalette);
                }
                if (this.isTranslationEnabled != enabled) {
                    if (finalConfigChanged && translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                    applyTranslationEnabledState(enabled);
                } else if (finalConfigChanged && translationController != null) {
                    boolean canEnqueue = rootView != null && rootView.getVisibility() == View.VISIBLE;
                    translationController.resetLoadedWorkTranslations(canEnqueue);
                } else if (workAdapter != null) {
                    workAdapter.notifyDataSetChanged();
                }
            };
            if (this.rootView != null) {
                this.rootView.post(applyUiUpdate);
            } else {
                applyUiUpdate.run();
            }
        };
        this.settingManager.registerListener(settingsChangeListener);
        GlossaryManager.getInstance(context).addListener(glossaryChangeListener);
        ShelfManager.getInstance(context).addListener(shelfChangeListener);

        // 初始不设置预填关键词，纯净进入
        filterParams.setKeyword("");

        initViews();
        reloadFullscreenConfig();
        setupSearchInput();
        setupWorksRecycler();
        setupPaginationActions();

        // 优先尝试从本地缓存接续恢复上次浏览状态 (无网络请求)；若无缓存则初始进入纯净空页面
        if (!restoreFromLocalCache()) {
            loadWorks(1);
        }

        ThemeManager.getInstance(context).register(this);
    }

    private void initViews() {
        ivBgImage = rootView.findViewById(R.id.iv_ao3_bg_image);
        rvWorks = rootView.findViewById(R.id.rv_ao3_works);
        rvWorks.setLayoutManager(new LinearLayoutManager(context));
        headerView = LayoutInflater.from(context).inflate(R.layout.layout_ao3_header, rvWorks, false);
        footerView = LayoutInflater.from(context).inflate(R.layout.layout_ao3_footer, rvWorks, false);
        emptyView = LayoutInflater.from(context).inflate(R.layout.layout_ao3_empty, rvWorks, false);
        tvAo3EmptyTitle = emptyView.findViewById(R.id.tv_ao3_empty_title);
        tvAo3EmptyDesc = emptyView.findViewById(R.id.tv_ao3_empty_desc);
        btnAo3EmptyPrimary = emptyView.findViewById(R.id.btn_ao3_empty_primary);
        ivAo3EmptyPrimaryIcon = emptyView.findViewById(R.id.iv_ao3_empty_primary_icon);
        tvAo3EmptyPrimaryText = emptyView.findViewById(R.id.tv_ao3_empty_primary_text);
        btnAo3EmptySecondary = emptyView.findViewById(R.id.btn_ao3_empty_secondary);
        ivAo3EmptySecondaryIcon = emptyView.findViewById(R.id.iv_ao3_empty_secondary_icon);
        tvAo3EmptySecondaryText = emptyView.findViewById(R.id.tv_ao3_empty_secondary_text);

        topSearchArea = headerView.findViewById(R.id.top_scroll_header_area);
        if (topSearchArea != null) {
            topSearchBasePaddingTop = topSearchArea.getPaddingTop();
        }
        searchCapsuleBox = headerView.findViewById(R.id.search_capsule_box);
        ivSearchIcon = headerView.findViewById(R.id.iv_search_icon);
        etSearch = headerView.findViewById(R.id.et_ao3_search);
        ivSearchClear = headerView.findViewById(R.id.iv_search_clear);
        btnFilter = headerView.findViewById(R.id.btn_ao3_filter);
        ivFilterIcon = headerView.findViewById(R.id.iv_filter_icon);
        btnTranslate = headerView.findViewById(R.id.btn_ao3_translate);
        ivTranslateIcon = headerView.findViewById(R.id.iv_translate_icon);
        layoutSearchMetaBar = headerView.findViewById(R.id.layout_search_meta_bar);
        tvMetaPageSummary = headerView.findViewById(R.id.tv_meta_page_summary);
        tvMetaTotalCount = headerView.findViewById(R.id.tv_meta_total_count);
        flowActivePills = headerView.findViewById(R.id.flow_active_pills);
        dividerActiveFiltersVertical = headerView.findViewById(R.id.divider_active_filters_vertical);
        btnHistory = headerView.findViewById(R.id.btn_ao3_history);
        ivHistoryIcon = headerView.findViewById(R.id.iv_ao3_history_icon);
        if (btnHistory != null) {
            attachBorderlessIconTouchEffect(btnHistory, ivHistoryIcon, v -> showFilterHistoryDialog());
        }
        layoutApplyBar = headerView.findViewById(R.id.layout_ao3_apply_bar);
        btnApplyNewFilter = headerView.findViewById(R.id.btn_ao3_apply_new_filter);
        if (btnApplyNewFilter != null) {
            attachApplyFilterButtonEffect(btnApplyNewFilter);
        }
        btnResetFilter = headerView.findViewById(R.id.btn_ao3_reset_filter);
        ivResetFilterIcon = headerView.findViewById(R.id.iv_ao3_reset_filter_icon);
        if (btnResetFilter != null) {
            attachResetIconTouchEffect(btnResetFilter, ivResetFilterIcon, v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                resetPendingFilters(ivResetFilterIcon);
            });
        }
        dividerActiveFilters = headerView.findViewById(R.id.divider_active_filters);
        headerView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            updateStickyFilterBarVisibility();
            if ((bottom - top) != (oldBottom - oldTop) && rvWorks != null) {
                rvWorks.post(this::updateEmptyViewVerticalBounds);
            }
        });

        // 顶部固定悬浮待应用筛选条
        layoutStickyFilterBar = rootView.findViewById(R.id.layout_ao3_sticky_filter_bar);
        hsvStickyPills = rootView.findViewById(R.id.hsv_sticky_pills);
        flowStickyPills = rootView.findViewById(R.id.flow_sticky_pills);
        dividerStickyFiltersVertical = rootView.findViewById(R.id.divider_sticky_filters_vertical);
        btnStickyOpenFilter = rootView.findViewById(R.id.btn_sticky_open_filter);
        ivStickyOpenFilterIcon = rootView.findViewById(R.id.iv_sticky_open_filter_icon);
        dividerStickyFilters = rootView.findViewById(R.id.divider_sticky_filters);
        dividerStickyBottomEdge = rootView.findViewById(R.id.divider_sticky_bottom_edge);
        btnStickyApplyNewFilter = rootView.findViewById(R.id.btn_sticky_apply_new_filter);
        btnStickyResetFilter = rootView.findViewById(R.id.btn_sticky_reset_filter);
        ivStickyResetFilterIcon = rootView.findViewById(R.id.iv_sticky_reset_filter_icon);
        if (btnStickyOpenFilter != null) {
            attachBorderlessIconTouchEffect(btnStickyOpenFilter, ivStickyOpenFilterIcon, v -> openFilterDrawer());
        }
        if (btnStickyApplyNewFilter != null) {
            attachApplyFilterButtonEffect(btnStickyApplyNewFilter);
        }
        if (btnStickyResetFilter != null) {
            attachResetIconTouchEffect(btnStickyResetFilter, ivStickyResetFilterIcon, v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                resetPendingFilters(ivStickyResetFilterIcon);
            });
        }

        tvTopWorksCountTitle = headerView.findViewById(R.id.tv_top_works_count_title);
        layoutTopPagination = headerView.findViewById(R.id.layout_top_pagination_container);
        btnTopPagePrev = headerView.findViewById(R.id.btn_top_page_prev);
        btnTopPageNext = headerView.findViewById(R.id.btn_top_page_next);
        layoutTopPageNumbers = headerView.findViewById(R.id.layout_top_page_numbers);
        etTopJumpPage = headerView.findViewById(R.id.et_top_jump_page);
        btnTopJumpAction = headerView.findViewById(R.id.btn_top_jump_action);
        tvTopJumpPrefix = headerView.findViewById(R.id.tv_top_jump_prefix);
        tvTopJumpSuffix = headerView.findViewById(R.id.tv_top_jump_suffix);

        layoutPagination = footerView.findViewById(R.id.layout_pagination_container);
        if (layoutPagination == null) {
            layoutPagination = footerView;
        }
        tvPaginationSummary = footerView.findViewById(R.id.tv_pagination_summary);
        btnPagePrev = footerView.findViewById(R.id.btn_page_prev);
        btnPageNext = footerView.findViewById(R.id.btn_page_next);
        layoutPageNumbers = footerView.findViewById(R.id.layout_page_numbers);
        etJumpPage = footerView.findViewById(R.id.et_jump_page);
        btnJumpAction = footerView.findViewById(R.id.btn_jump_action);
        tvJumpPrefix = footerView.findViewById(R.id.tv_jump_prefix);
        tvJumpSuffix = footerView.findViewById(R.id.tv_jump_suffix);

        cardAutocomplete = rootView.findViewById(R.id.card_search_autocomplete);
        tvAutocompleteTitle = rootView.findViewById(R.id.tv_autocomplete_title);
        btnCloseAutocomplete = rootView.findViewById(R.id.btn_close_autocomplete);
        dividerAutocomplete = rootView.findViewById(R.id.divider_autocomplete);
        rvAutocompleteList = rootView.findViewById(R.id.rv_search_autocomplete_list);

        rvWorks.setOnTouchListener((v, event) -> {
            hideAutocomplete();
            return false;
        });

        btnFilter.setOnClickListener(v -> openFilterDrawer());
        if (btnTranslate != null) {
            btnTranslate.setOnClickListener(v -> setTranslationEnabled(!isTranslationEnabled()));
            btnTranslate.setOnLongClickListener(v -> {
                Ao3WorkTranslationController.openWorkInfoTranslationSettings(context);
                return true;
            });
        }

        btnBackToTop = rootView.findViewById(R.id.btn_ao3_back_to_top);
        ivBackToTop = rootView.findViewById(R.id.iv_ao3_back_to_top);
        setupBackToTopButton();
        setupFullscreenGestures();
        applyStatusBarInsets();
        applyBackgroundScaleMode();

        rootView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (v.getVisibility() == View.VISIBLE && pendingRestorePosition != null && right > left && bottom > top) {
                applyPendingScrollRestore();
            }
        });
    }

    private void syncSearchTokensToFilters() {
        if (etSearch == null) return;
        String text = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        if (!text.isEmpty()) {
            filterParams.setKeyword(text);
            if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
                activeFilterDialog.setKeyword(text);
            }
        }
    }

    private void clearSearchInputSilently() {
        if (etSearch == null) return;
        if (etSearch.getText() != null && etSearch.getText().length() > 0) {
            suppressNextEmptyAutocomplete = true;
            etSearch.setText("");
        }
    }

    private void clearSearchFocus() {
        if (rootView != null) {
            rootView.requestFocus();
        }
        if (etSearch != null) {
            etSearch.clearFocus();
        }
    }

    private void setupSearchInput() {
        autocompleteSession = dataManager.getAutocompleteEngine().createSession(SEARCH_DEBOUNCE_MS);
        Ao3RealApiService.setOnClearanceRefreshedListener(() -> {
            mainHandler.post(() -> {
                if (etSearch != null && etSearch.hasFocus()) {
                    String term = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                    if (!term.isEmpty()) {
                        triggerAutocomplete(term);
                    }
                }
            });
        });
        clearSearchInputSilently();
        ivSearchClear.setVisibility((etSearch != null && etSearch.getText().length() > 0) ? View.VISIBLE : View.GONE);

        etSearch.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                suppressNextEmptyAutocomplete = false;
                String term = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                triggerAutocomplete(term);
            } else {
                hideAutocomplete();
            }
        });

        etSearch.setOnClickListener(v -> {
            if (etSearch.hasFocus() && cardAutocomplete.getVisibility() != View.VISIBLE) {
                suppressNextEmptyAutocomplete = false;
                String term = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                triggerAutocomplete(term);
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                ivSearchClear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);

                String term = s.toString().trim();
                if (term.isEmpty() && suppressNextEmptyAutocomplete) {
                    suppressNextEmptyAutocomplete = false;
                    return;
                }
                suppressNextEmptyAutocomplete = false;
                if (etSearch.hasFocus()) {
                    triggerAutocomplete(term);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        ivSearchClear.setOnClickListener(v -> {
            clearSearchInputSilently();
            hideAutocomplete();
        });

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                hideKeyboard();
                hideAutocomplete();
                String input = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                if (!input.isEmpty()) {
                    filterParams.setKeyword(input);
                    if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
                        activeFilterDialog.setKeyword(input);
                    }
                }
                clearSearchInputSilently();
                clearSearchFocus();
                updateMetaAndActivePills();
                performNewSearch(1, UiText.res(R.string.ao3_progress_loading_page, 1));
                return true;
            }
            return false;
        });

        // 联想浮层配置：统一使用 Ao3FilterCondition 直接应用至当前生效筛选（支持包含、排除及单值替换）
        autocompleteAdapter = new Ao3AutocompleteAdapter(context);
        rvAutocompleteList.setLayoutManager(new LinearLayoutManager(context));
        rvAutocompleteList.setAdapter(autocompleteAdapter);
        autocompleteAdapter.setClickListener(item -> {
            Ao3FilterCondition condition = item.getCondition();
            filterParams.applyCondition(condition);
            if (activeFilterDialog != null && activeFilterDialog.isShowing() && condition.getTextValue() != null) {
                if (condition.getType() == Ao3FilterCondition.Type.RELATIONSHIP && !condition.isExcluded()) {
                    activeFilterDialog.setRelationship(condition.getTextValue());
                } else if (condition.getType() == Ao3FilterCondition.Type.CHARACTER && !condition.isExcluded()) {
                    activeFilterDialog.setCharacter(condition.getTextValue());
                }
            }

            clearSearchInputSilently();
            clearSearchFocus();
            hideAutocomplete();
            hideKeyboard();
            updateMetaAndActivePills();
            showToast(context.getString(R.string.ao3_toast_filter_added,
                    condition.getValueDisplayText().resolve(context)));
        });

        btnCloseAutocomplete.setOnClickListener(v -> {
            hideAutocomplete();
            clearSearchFocus();
            hideKeyboard();
        });
    }

    private void setupWorksRecycler() {
        workAdapter = new Ao3WorkAdapter(context);
        workAdapter.setHeaderView(headerView);
        workAdapter.setFooterView(footerView);
        workAdapter.setEmptyView(emptyView);
        workAdapter.setActionListener(this);
        workAdapter.setTranslationEnabled(isTranslationEnabled);
        rvWorks.setLayoutManager(new LinearLayoutManager(context));
        rvWorks.setItemAnimator(null);
        rvWorks.setAdapter(workAdapter);

        translationController = new Ao3WorkTranslationController(context, rvWorks, workAdapter);
        translationController.attach();
        translationController.setTranslationEnabled(isTranslationEnabled);

        // 监听视图高度变化（立即无延迟修正滚动锚点，并同步空状态垂直居中高度）
        rvWorks.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top != oldBottom - oldTop) {
                updateScrollPosition();
                rvWorks.post(this::updateEmptyViewVerticalBounds);
            }
        });
    }

    private void applyPageButtonStroke(TextView btn, boolean isPressed) {
        if (btn == null) return;
        ThemePalette palette = (currentPalette != null) ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        float radius = (btn == btnJumpAction || btn == btnTopJumpAction) ? 4 * density : 6 * density;
        bg.setCornerRadius(radius);
        bg.setColor(palette.surfaceBg);
        bg.setStroke((int) ((isPressed ? 2.0f : 1.0f) * density),
                isPressed ? palette.accent : palette.divider);
        btn.setBackground(bg);
    }

    private void setupPaginationActions() {
        // 底部分页操作 (赋予磁贴级 0.965x 弹性缩放 + 描边点亮高亮)
        TouchEffectHelper.attachTile(btnPagePrev, (v, isPressed) -> applyPageButtonStroke(btnPagePrev, isPressed), v -> {
            if (currentPage > 1) {
                loadWorks(currentPage - 1, UiText.res(R.string.ao3_progress_loading_page, currentPage - 1));
            }
        });

        TouchEffectHelper.attachTile(btnPageNext, (v, isPressed) -> applyPageButtonStroke(btnPageNext, isPressed), v -> {
            if (currentPage < totalPages) {
                loadWorks(currentPage + 1, UiText.res(R.string.ao3_progress_loading_page, currentPage + 1));
            }
        });

        TouchEffectHelper.attachTile(btnJumpAction, (v, isPressed) -> applyPageButtonStroke(btnJumpAction, isPressed), v -> handleJumpAction(etJumpPage));

        // 顶部分页操作 (与底部分页保持同步)
        TouchEffectHelper.attachTile(btnTopPagePrev, (v, isPressed) -> applyPageButtonStroke(btnTopPagePrev, isPressed), v -> {
            if (currentPage > 1) {
                loadWorks(currentPage - 1, UiText.res(R.string.ao3_progress_loading_page, currentPage - 1));
            }
        });

        TouchEffectHelper.attachTile(btnTopPageNext, (v, isPressed) -> applyPageButtonStroke(btnTopPageNext, isPressed), v -> {
            if (currentPage < totalPages) {
                loadWorks(currentPage + 1, UiText.res(R.string.ao3_progress_loading_page, currentPage + 1));
            }
        });

        TouchEffectHelper.attachTile(btnTopJumpAction, (v, isPressed) -> applyPageButtonStroke(btnTopJumpAction, isPressed), v -> handleJumpAction(etTopJumpPage));
    }

    private void setupBackToTopButton() {
        if (btnBackToTop == null || rvWorks == null) return;

        float density = context.getResources().getDisplayMetrics().density;
        final int scrollThreshold = (int) (240 * density); // 顶部余量阈值 (约 240dp)
        final int minScrollDelta = (int) (4 * density);     // 过滤微小滑动抖动

        rvWorks.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideAutocomplete();
                    userScrollInitiated = true;
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    userScrollInitiated = false;
                    downScrollAccumPx = 0f;
                    upScrollAccumPx = 0f;
                    // 滑动完全停止，立即进行一次位置持久化同步
                    if (!isRestoringCache) {
                        updateScrollPosition();
                    }
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm == null) return;

                int firstPos = lm.findFirstVisibleItemPosition();
                View firstChild = lm.findViewByPosition(firstPos);
                int topOffset = (firstChild != null) ? (firstChild.getTop() - recyclerView.getPaddingTop()) : 0;

                // 1. 若视窗在顶部余量范围内，始终隐藏按键
                if (firstPos == 0 && topOffset >= -scrollThreshold) {
                    hideBackToTopButton();
                } else if (dy > minScrollDelta) {
                    // 向下滑动屏幕 -> 隐藏按键，防止遮挡阅读
                    hideBackToTopButton();
                } else if (dy < -minScrollDelta) {
                    // 向上滑动屏幕 -> 显现快捷返回顶部按键
                    showBackToTopButton();
                }

                // 2. 全屏手势触发：下滑进入全屏 / 上滑退出全屏
                if (!isRestoringCache && userScrollInitiated) {
                    if (dy > 0) {
                        upScrollAccumPx = 0f;
                        if (!isFullscreen && enterSwipeDown) {
                            downScrollAccumPx += dy;
                            if (downScrollAccumPx >= swipeFullscreenThresholdPx) {
                                downScrollAccumPx = 0f;
                                enterFullscreen(true);
                            }
                        }
                    } else if (dy < 0) {
                        downScrollAccumPx = 0f;
                        if (isFullscreen && exitSwipeUp) {
                            upScrollAccumPx += -dy;
                            if (upScrollAccumPx >= swipeFullscreenThresholdPx) {
                                upScrollAccumPx = 0f;
                                exitFullscreen(true);
                            }
                        }
                    }
                }

                long now = android.os.SystemClock.uptimeMillis();

                // 3. 同步顶部固定悬浮待应用筛选条显隐
                updateStickyFilterBarVisibility();

                // 4. 滑动时引入 100ms 节流更新屏幕记忆位置，消除频繁测量开销
                if (!isRestoringCache && (now - lastScrollPosUpdateUptime >= 100)) {
                    lastScrollPosUpdateUptime = now;
                    updateScrollPosition();
                }
            }
        });

        TouchEffectHelper.attachTile(btnBackToTop,
                (v, isPressed) -> {
                    ThemePalette p = (currentPalette != null) ? currentPalette : ThemePalette.getDefault();
                    btnBackToTop.setStrokeColor(isPressed ? p.accent : p.divider);
                    float d = context.getResources().getDisplayMetrics().density;
                    btnBackToTop.setStrokeWidth((int) ((isPressed ? 2.2f : 1.0f) * d));
                    btnBackToTop.invalidate();
                },
                v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                    hideBackToTopButton();
                    LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
                    if (lm != null && lm.findFirstVisibleItemPosition() > 8) {
                        rvWorks.scrollToPosition(8);
                    }
                    rvWorks.smoothScrollToPosition(0);
                });
    }

    private void showBackToTopButton() {
        if (isBackToTopVisible || btnBackToTop == null) return;
        isBackToTopVisible = true;
        btnBackToTop.setVisibility(View.VISIBLE);
        btnBackToTop.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(null)
                .start();
    }

    private void hideBackToTopButton() {
        if (!isBackToTopVisible || btnBackToTop == null) return;
        isBackToTopVisible = false;
        btnBackToTop.animate()
                .alpha(0f)
                .scaleX(0.7f)
                .scaleY(0.7f)
                .setDuration(180)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!isBackToTopVisible && btnBackToTop != null) {
                            btnBackToTop.setVisibility(View.GONE);
                        }
                    }
                })
                .start();
    }

    private void handleJumpAction(EditText etInput) {
        String input = etInput.getText().toString().trim();
        if (input.isEmpty()) {
            showToast(context.getString(R.string.ao3_toast_jump_empty));
            return;
        }
        try {
            int target = Integer.parseInt(input);
            if (target >= 1 && target <= totalPages) {
                loadWorks(target, UiText.res(R.string.ao3_progress_loading_page, target));
                hideKeyboard();
            } else {
                showToast(context.getString(R.string.ao3_toast_jump_range, totalPages));
            }
        } catch (Exception e) {
            showToast(context.getString(R.string.ao3_toast_jump_invalid));
        }
    }

    private void performNewSearch(int page) {
        performNewSearch(page, null);
    }

    private void performNewSearch(int page, @Nullable UiText actionTitle) {
        hideAutocomplete();
        clearSearchFocus();
        if (dataManager != null) {
            dataManager.resetSession();
        }
        loadWorksInternal(filterParams, page,
                actionTitle != null ? actionTitle : UiText.res(R.string.ao3_progress_loading_page, page),
                true);
    }

    private void loadWorks(int page) {
        loadWorks(page, null);
    }

    private void loadWorks(int page, @Nullable UiText actionTitle) {
        Ao3FilterParams queryParams = (!appliedFilterParams.isDefault()) ? appliedFilterParams : filterParams;
        boolean applyingFilterParams = (queryParams == filterParams);
        loadWorksInternal(queryParams, page,
                actionTitle != null ? actionTitle : UiText.res(R.string.ao3_progress_loading_page, page),
                applyingFilterParams);
    }

    private void loadWorksInternal(Ao3FilterParams queryParams, int page, @Nullable UiText actionTitle, boolean isApplyingNewFilter) {
        final long requestToken = ++activeSearchRequestToken;
        final boolean keepStickySuppressed = suppressStickyForNextSearch;
        suppressStickyForNextSearch = false;
        if (!keepStickySuppressed) {
            suppressedStickyFilterSnapshot = null;
        }

        int previousPage = this.currentPage;
        this.currentPage = page;
        this.lastLoadErrorMessage = null;
        final Ao3FilterParams requestSnapshot = queryParams.normalizedCopy();

        // 在没有应用任何筛选时，不再显示任何作品 (空页面)
        if (requestSnapshot.isDefault()) {
            suppressedStickyFilterSnapshot = null;
            this.totalPages = 1;
            this.totalCount = 0;
            this.currentPage = 1;
            workAdapter.setWorks(Collections.emptyList());
            appliedFilterParams.copyFrom(requestSnapshot);
            if (isApplyingNewFilter) {
                pillState.onSearchApplied(requestSnapshot, filterParams);
            }
            updateMetaAndActivePills();
            updatePaginationViews();
            updateFilterSyncStatus();
            updateEmptyView();
            if (btnBackToTop != null) {
                isBackToTopVisible = false;
                btnBackToTop.setVisibility(View.GONE);
            }
            if (storageService != null) {
                storageService.clearAo3Cache();
            }
            if (rvWorks != null) {
                rvWorks.scrollToPosition(0);
                rvWorks.post(this::exitFullscreenIfAtTop);
            }
            return;
        }

        // 在向 AO3 发送筛选请求前，将该组筛选条件入队至先入先出筛选记录队列
        if (isApplyingNewFilter && filterHistoryQueue != null) {
            filterHistoryQueue.enqueue(requestSnapshot);
        }

        UiText taskTitle = (actionTitle != null && !actionTitle.isEmpty())
                ? actionTitle
                : UiText.res(R.string.ao3_progress_loading_page, page);

        int startWork = (page - 1) * pageSize;
        int endWork = page * pageSize;
        ProgressVisualMission pageMission = AppServices.getProgressVisualManager().startGlobal(taskTitle);
        pageMission.step(UiText.res(R.string.ao3_progress_fetching_works_range, startWork, endWork));

        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        dataManager.getWorks(requestSnapshot, page, pageSize, pageMission, new Ao3ApiService.Callback<Ao3SearchResult>() {
            @Override
            public void onSuccess(Ao3SearchResult result) {
                if (requestToken == activeSearchRequestToken) {
                    suppressedStickyFilterSnapshot = null;
                }
                lastLoadErrorMessage = null;
                totalPages = result.getTotalPages();
                totalCount = result.getTotalCount();
                currentPage = result.getCurrentPage();

                List<Ao3WorkItem> loadedWorks = result.getWorks();
                syncInShelfStatus(loadedWorks);
                workAdapter.setSearchKeyword(requestSnapshot.getKeyword());
                workAdapter.setWorks(loadedWorks);

                appliedFilterParams.copyFrom(requestSnapshot);
                if (isApplyingNewFilter) {
                    pillState.onSearchApplied(requestSnapshot, filterParams);
                }
                updateMetaAndActivePills();
                updatePaginationViews();
                updateFilterSyncStatus();
                updateEmptyView();

                rvWorks.scrollToPosition(0);
                rvWorks.post(() -> {
                    if (isTranslationEnabled && translationController != null) {
                        translationController.checkAndEnqueueVisibleWorks();
                    }
                    exitFullscreenIfAtTop();
                });

                // 成功检索或翻页后，永久化缓存该组筛选器与当前一页作品，初始位置置顶
                saveCurrentCache(result.getWorks(), Ao3ScrollPosition.top());

                pageMission.end(
                        UiText.res(R.string.ao3_progress_page_loaded, page),
                        UiText.res(R.string.ao3_progress_page_loaded_badge)
                );
            }

            @Override
            public void onError(Throwable error) {
                isRestoringCache = false;
                pendingRestorePosition = null;
                if (requestToken == activeSearchRequestToken) {
                    suppressedStickyFilterSnapshot = null;
                }
                if (!pageMission.isError()) {
                    pageMission.error(
                            UiText.res(R.string.ao3_progress_page_load_failed, page),
                            (error != null && error.getMessage() != null)
                                    ? UiText.raw(error.getMessage())
                                    : UiText.res(R.string.ao3_err_load_failed)
                    );
                }
                if (workAdapter != null && workAdapter.getWorksCount() == 0) {
                    String errMsg = (error != null && error.getMessage() != null) ? error.getMessage().trim() : "";
                    lastLoadErrorMessage = !errMsg.isEmpty()
                            ? errMsg
                            : context.getString(R.string.ao3_browse_empty_error_desc_fallback);
                }
                updateFilterSyncStatus();
                updateEmptyView();
            }
        });
    }

    private void updateMetaAndActivePills() {
        pillState.syncWithParams(filterParams);
        List<Ao3FilterPillState.Entry> entries = pillState.getEntries();
        flowActivePills.removeAllViews();
        if (flowStickyPills != null) {
            flowStickyPills.removeAllViews();
        }

        if (layoutSearchMetaBar != null) layoutSearchMetaBar.setVisibility(View.VISIBLE);
        tvMetaPageSummary.setText(R.string.ao3_active_filters_label);
        if (tvMetaTotalCount != null) tvMetaTotalCount.setVisibility(View.GONE);
        flowActivePills.setVisibility(View.VISIBLE);

        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();

        for (Ao3FilterPillState.Entry entry : entries) {
            flowActivePills.addView(createFilterPillView(entry, palette, false));
            if (flowStickyPills != null) {
                flowStickyPills.addView(createFilterPillView(entry, palette, true));
            }
        }
        updateFilterSyncStatus();
    }

    private View createFilterPillView(@NonNull Ao3FilterPillState.Entry entry,
                                      @NonNull ThemePalette palette,
                                      boolean singleLineLabel) {
        Ao3FilterCondition condition = entry.getCondition();
        Ao3RemovablePillView pillView = new Ao3RemovablePillView(context);
        pillView.setSingleLineLabel(singleLineLabel);
        pillView.configure(
                condition.getDisplayText().resolve(context),
                palette,
                entry.isEnabled(),
                condition.isExcluded()
        );
        pillView.setOnClickListener(v -> toggleActivePill(entry));
        return pillView;
    }

    private void updateFilterSyncStatus() {
        boolean outOfSync = !filterParams.equals(appliedFilterParams);
        if (outOfSync) {
            showApplyBar();
        } else {
            hideApplyBarAnimated();
        }
        if (dividerActiveFilters != null) {
            dividerActiveFilters.setVisibility(View.VISIBLE);
        }
        updateStickyFilterBarVisibility();
        if (outOfSync && rvWorks != null) {
            rvWorks.post(this::updateStickyFilterBarVisibility);
        }
        if (workAdapter != null && workAdapter.getWorksCount() == 0) {
            updateEmptyView();
        }
    }

    private void showApplyBar() {
        if (layoutApplyBar == null) return;
        isApplyBarVisible = true;
        layoutApplyBar.animate().cancel();
        layoutApplyBar.setAlpha(1f);
        layoutApplyBar.setVisibility(View.VISIBLE);
        if (ivResetFilterIcon != null) {
            ivResetFilterIcon.animate().cancel();
            ivResetFilterIcon.setRotation(0f);
        }
    }

    private void hideApplyBarAnimated() {
        if (layoutApplyBar == null) return;
        if (!isApplyBarVisible) {
            if (layoutApplyBar.getVisibility() != View.GONE) {
                layoutApplyBar.setVisibility(View.GONE);
                layoutApplyBar.setAlpha(1f);
            }
            return;
        }
        isApplyBarVisible = false;
        layoutApplyBar.animate().cancel();
        layoutApplyBar.animate()
                .alpha(0f)
                .setDuration(160L)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!isApplyBarVisible && layoutApplyBar != null) {
                            layoutApplyBar.setVisibility(View.GONE);
                            layoutApplyBar.setAlpha(1f);
                        }
                    }
                })
                .start();
    }

    private void attachBorderlessIconTouchEffect(@NonNull View container,
                                                 @Nullable ImageView icon,
                                                 @NonNull View.OnClickListener onClick) {
        TouchEffectHelper.attach(container, 0.94f, 1.0f,
                (v, isPressed) -> {
                    ThemePalette p = currentPalette != null ? currentPalette : ThemePalette.getDefault();
                    if (isPressed) {
                        float density = v.getResources().getDisplayMetrics().density;
                        GradientDrawable square = new GradientDrawable();
                        square.setShape(GradientDrawable.RECTANGLE);
                        square.setCornerRadius(8 * density);
                        square.setColor(p.surfaceBg);
                        v.setBackground(square);
                        if (icon != null) {
                            icon.setColorFilter(p.primaryText);
                        }
                    } else {
                        v.setBackground(null);
                        if (icon != null) {
                            icon.setColorFilter(p.textSecondary);
                        }
                    }
                },
                onClick);
    }

    private void attachResetIconTouchEffect(@NonNull View container,
                                            @Nullable ImageView icon,
                                            @NonNull View.OnClickListener onClick) {
        TouchEffectHelper.attach(container, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                (v, isPressed) -> {
                    ThemePalette p = currentPalette != null ? currentPalette : ThemePalette.getDefault();
                    if (isPressed) {
                        float density = v.getResources().getDisplayMetrics().density;
                        GradientDrawable bg = new GradientDrawable();
                        bg.setShape(GradientDrawable.RECTANGLE);
                        bg.setCornerRadius(10 * density);
                        bg.setColor(ColorUtils.compositeColors(p.accentSecondary, p.surfaceBg));
                        bg.setStroke(Math.max(1, Math.round(1.0f * density)),
                                ColorUtils.setAlphaComponent(p.accent, 140));
                        v.setBackground(bg);
                        if (icon != null) {
                            icon.setColorFilter(p.accent);
                        }
                    } else {
                        v.setBackground(null);
                        if (icon != null) {
                            icon.setColorFilter(p.textSecondary);
                        }
                    }
                },
                onClick);
    }

    private void attachApplyFilterButtonEffect(@NonNull TextView button) {
        TouchEffectHelper.attach(button, TouchEffectHelper.SCALE_TILE, 1.0f,
                (v, isPressed) -> {
                    ThemePalette p = currentPalette != null ? currentPalette : ThemePalette.getDefault();
                    float density = v.getResources().getDisplayMetrics().density;
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(p.accent);
                    bg.setCornerRadius(8 * density);
                    if (isPressed) {
                        bg.setStroke((int) (2.0f * density), p.surfaceBg);
                    } else {
                        bg.setStroke(0, Color.TRANSPARENT);
                    }
                    v.setBackground(bg);
                },
                v -> applyPendingFiltersFromBar());
    }

    private void applyPendingFiltersFromBar() {
        hideKeyboard();
        hideAutocomplete();
        String input = etSearch != null && etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        if (!input.isEmpty()) {
            filterParams.setKeyword(input);
            clearSearchInputSilently();
            updateMetaAndActivePills();
        }
        if (etSearch != null) etSearch.clearFocus();
        performNewSearch(1, UiText.res(R.string.ao3_progress_applying_filters));
    }

    private void resetPendingFilters(@Nullable ImageView clickedIcon) {
        if (clickedIcon != null) {
            clickedIcon.animate().cancel();
            clickedIcon.animate()
                    .rotationBy(-180f)
                    .setDuration(180L)
                    .setInterpolator(TouchEffectHelper.INTERPOLATOR)
                    .start();
        }
        hideKeyboard();
        hideAutocomplete();
        clearSearchInputSilently();
        clearSearchFocus();
        if (ivSearchClear != null) {
            ivSearchClear.setVisibility(View.GONE);
        }
        if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
            activeFilterDialog.dismiss();
        }
        filterParams.copyFrom(appliedFilterParams);
        suppressedStickyFilterSnapshot = null;
        suppressStickyForNextSearch = false;
        pillState.clearAllDisabled(filterParams);
        if (hsvStickyPills != null) {
            hsvStickyPills.scrollTo(0, 0);
        }
        updateMetaAndActivePills();
    }

    private void updateStickyFilterBarVisibility() {
        if (layoutStickyFilterBar == null) return;
        if (shouldShowStickyFilterBar()) {
            showStickyFilterBar();
        } else {
            hideStickyFilterBar();
        }
    }

    private boolean shouldShowStickyFilterBar() {
        if (rvWorks == null || filterParams.equals(appliedFilterParams)) {
            return false;
        }
        if (suppressedStickyFilterSnapshot != null
                && suppressedStickyFilterSnapshot.equals(filterParams.normalizedCopy())) {
            return false;
        }
        LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
        if (lm == null) {
            return false;
        }
        int firstPos = lm.findFirstVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION) {
            return false;
        }
        if (firstPos > 0) {
            return true;
        }
        if (headerView == null || headerView.getParent() != rvWorks) {
            return true;
        }
        int visibleTop = (isFullscreen && fullscreenHideStatusBar && !isStickyFilterBarVisible)
                ? 0
                : statusBarInsetPx;
        if (layoutApplyBar != null && layoutApplyBar.getVisibility() == View.VISIBLE && layoutApplyBar.getHeight() > 0) {
            int applyBarBottomInRv = headerView.getTop() + layoutApplyBar.getBottom();
            return applyBarBottomInRv <= visibleTop;
        }
        if (dividerActiveFilters != null && dividerActiveFilters.getHeight() > 0) {
            int dividerBottomInRv = headerView.getTop() + dividerActiveFilters.getBottom();
            return dividerBottomInRv <= visibleTop;
        }
        return headerView.getBottom() <= visibleTop;
    }

    private void showStickyFilterBar() {
        if (isStickyFilterBarVisible || layoutStickyFilterBar == null) return;
        isStickyFilterBarVisible = true;
        if (ivStickyResetFilterIcon != null) {
            ivStickyResetFilterIcon.animate().cancel();
            ivStickyResetFilterIcon.setRotation(0f);
        }
        if (fullscreenHost != null) {
            fullscreenHost.onAo3StickyFilterBarVisibilityChanged(true);
        }
        layoutStickyFilterBar.animate().cancel();
        layoutStickyFilterBar.setVisibility(View.VISIBLE);
        layoutStickyFilterBar.setAlpha(0f);
        layoutStickyFilterBar.animate()
                .alpha(1f)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(null)
                .start();
    }

    private void hideStickyFilterBar() {
        if (!isStickyFilterBarVisible || layoutStickyFilterBar == null) return;
        isStickyFilterBarVisible = false;
        layoutStickyFilterBar.animate().cancel();
        layoutStickyFilterBar.animate()
                .alpha(0f)
                .setDuration(140)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!isStickyFilterBarVisible && layoutStickyFilterBar != null) {
                            layoutStickyFilterBar.setVisibility(View.GONE);
                            if (fullscreenHost != null) {
                                fullscreenHost.onAo3StickyFilterBarVisibilityChanged(false);
                            }
                        }
                    }
                })
                .start();
    }

    private void toggleActivePill(@NonNull Ao3FilterPillState.Entry entry) {
        pillState.toggle(entry, filterParams);
        updateMetaAndActivePills();
    }

    /**
     * 分页算法：
     * 显示 2 个前页，当前页，后页。
     * 例如当前页为第 4 页时显示：2、3、4、5...29
     * 同步更新顶部和底部的两套分页控件；跳转输入框保持为空，不自动填值。
     */
    private void updatePaginationViews() {
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();

        // 顶部作品匹配数居中强调标题 (例如：共找到 514 篇作品，数量采用主题高亮强调色，比其余文本稍微大一点)
        if (tvTopWorksCountTitle != null) {
            if (appliedFilterParams.isDefault() || totalCount <= 0) {
                tvTopWorksCountTitle.setVisibility(View.GONE);
            } else {
                tvTopWorksCountTitle.setVisibility(View.VISIBLE);
                String numStr = String.format(Locale.getDefault(), "%,d", totalCount);
                String fullText = context.getString(R.string.ao3_total_works_count_format, numStr);
                SpannableStringBuilder ssb = new SpannableStringBuilder(fullText);
                int numStart = fullText.indexOf(numStr);

                tvTopWorksCountTitle.setTextColor(palette.primaryText);
                tvTopWorksCountTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvTopWorksCountTitle.setTypeface(null, Typeface.BOLD);

                if (numStart >= 0) {
                    int numEnd = numStart + numStr.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), numStart, numEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new RelativeSizeSpan(1.22f), numStart, numEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new StyleSpan(Typeface.BOLD), numStart, numEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }

                tvTopWorksCountTitle.setText(ssb);
            }
        }

        if (appliedFilterParams.isDefault() || totalCount <= 0 || totalPages <= 1) {
            layoutTopPagination.setVisibility(View.GONE);
            layoutPagination.setVisibility(View.GONE);
            if (appliedFilterParams.isDefault() || totalCount <= 0) {
                return;
            }
        } else {
            layoutTopPagination.setVisibility(View.VISIBLE);
            layoutPagination.setVisibility(View.VISIBLE);
        }

        String summaryText = context.getString(
                R.string.ao3_pagination_summary_format,
                currentPage, totalPages, pageSize, totalCount
        );
        tvPaginationSummary.setText(summaryText);

        boolean canPrev = currentPage > 1;
        boolean canNext = currentPage < totalPages;

        btnPagePrev.setEnabled(canPrev);
        btnPageNext.setEnabled(canNext);
        btnTopPagePrev.setEnabled(canPrev);
        btnTopPageNext.setEnabled(canNext);

        float density = context.getResources().getDisplayMetrics().density;

        stylePageButton(btnPagePrev, false, palette, density);
        stylePageButton(btnPageNext, false, palette, density);
        stylePageButton(btnTopPagePrev, false, palette, density);
        stylePageButton(btnTopPageNext, false, palette, density);

        layoutPageNumbers.removeAllViews();
        layoutTopPageNumbers.removeAllViews();

        // 保证当前页前面显示 2 个前页（如 currentPage=4 时显示 2, 3, 4, 5...29）
        int startPage = Math.max(1, currentPage - 2);
        int endPage = Math.min(totalPages, startPage + 3);
        if (endPage - startPage < 3 && startPage > 1) {
            startPage = Math.max(1, endPage - 3);
        }

        for (int p = startPage; p <= endPage; p++) {
            final int pageNum = p;
            boolean isActive = (pageNum == currentPage);

            // 底部数字按钮
            TextView btnBottomNum = createPageNumberButton(pageNum, isActive, palette, density);
            layoutPageNumbers.addView(btnBottomNum);

            // 顶部数字按钮
            TextView btnTopNum = createPageNumberButton(pageNum, isActive, palette, density);
            layoutTopPageNumbers.addView(btnTopNum);
        }

        if (endPage < totalPages) {
            TextView ellipsisBottom = createEllipsis(palette, density);
            layoutPageNumbers.addView(ellipsisBottom);

            TextView btnLastBottom = createPageNumberButton(totalPages, false, palette, density);
            layoutPageNumbers.addView(btnLastBottom);

            TextView ellipsisTop = createEllipsis(palette, density);
            layoutTopPageNumbers.addView(ellipsisTop);

            TextView btnLastTop = createPageNumberButton(totalPages, false, palette, density);
            layoutTopPageNumbers.addView(btnLastTop);
        }

        // 不再自动填入当前页码数值，默认保持为空
    }

    private TextView createPageNumberButton(int pageNum, boolean isActive, ThemePalette palette, float density) {
        TextView btn = Ao3PaginationHelper.createBasePageNumberButton(context, pageNum, density);
        stylePageButton(btn, isActive, palette, density);

        TouchEffectHelper.attachTile(btn, (v, isPressed) -> {
            if (isActive) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(6 * density);
                bg.setColor(palette.accent);
                if (isPressed) {
                    bg.setStroke((int) (2.0f * density), palette.surfaceBg);
                } else {
                    bg.setStroke(0, Color.TRANSPARENT);
                }
                btn.setBackground(bg);
            } else {
                applyPageButtonStroke(btn, isPressed);
            }
        }, v -> loadWorks(pageNum, UiText.res(R.string.ao3_progress_loading_page, pageNum)));
        return btn;
    }

    private TextView createEllipsis(ThemePalette palette, float density) {
        return Ao3PaginationHelper.createBaseEllipsisView(context, palette.textMuted, density);
    }

    private void stylePageButton(TextView btn, boolean isActive, ThemePalette palette, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(6 * density);
        if (isActive) {
            btn.setTextColor(Color.WHITE);
            btn.setTypeface(null, Typeface.BOLD);
            bg.setColor(palette.accent);
            bg.setStroke(0, 0);
        } else {
            btn.setTextColor(palette.primaryText);
            btn.setTypeface(null, Typeface.NORMAL);
            bg.setColor(palette.surfaceBg);
            bg.setStroke((int) (1 * density), palette.divider);
        }
        btn.setBackground(bg);
    }

    private void triggerAutocomplete(@NonNull String query) {
        if (autocompleteSession == null) {
            return;
        }
        if ((activeFilterDialog != null && activeFilterDialog.isShowing())
                || (activeHistoryDialog != null && activeHistoryDialog.isShowing())) {
            hideAutocomplete();
            return;
        }
        String trimmed = query.trim();
        int maxResults = trimmed.isEmpty()
                ? Ao3AutocompleteEngine.DEFAULT_QUICK_MAX_RESULTS
                : Ao3AutocompleteEngine.DEFAULT_MAX_RESULTS;
        Ao3AutocompleteEngine.Request request = new Ao3AutocompleteEngine.Request(
                trimmed,
                Ao3AutocompleteEngine.Scope.ALL,
                null,
                filterParams,
                maxResults
        );
        autocompleteSession.submit(request, (resolvedQuery, items, isFinal) -> {
            if (etSearch == null || !etSearch.hasFocus()
                    || (activeFilterDialog != null && activeFilterDialog.isShowing())
                    || (activeHistoryDialog != null && activeHistoryDialog.isShowing())) {
                return;
            }
            String currentTerm = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
            if (!resolvedQuery.equalsIgnoreCase(currentTerm)) {
                return;
            }
            if (items.isEmpty()) {
                hideAutocompleteCardOnly();
                return;
            }
            if (tvAutocompleteTitle != null) {
                tvAutocompleteTitle.setText(resolvedQuery.isEmpty()
                        ? R.string.ao3_suggest_header_quick
                        : R.string.ao3_suggest_header);
            }
            if (rvAutocompleteList != null) {
                float density = context.getResources().getDisplayMetrics().density;
                int maxListH = (int) (310 * density);
                ViewGroup.LayoutParams lp = rvAutocompleteList.getLayoutParams();
                int targetH = items.size() > 7 ? maxListH : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (lp.height != targetH) {
                    lp.height = targetH;
                    rvAutocompleteList.setLayoutParams(lp);
                }
            }
            autocompleteAdapter.setSuggestions(items, resolvedQuery);
            cardAutocomplete.setVisibility(View.VISIBLE);
        });
    }

    private void hideAutocomplete() {
        if (autocompleteSession != null) {
            autocompleteSession.cancel();
        }
        hideAutocompleteCardOnly();
    }

    private void hideAutocompleteCardOnly() {
        if (cardAutocomplete != null) {
            cardAutocomplete.setVisibility(View.GONE);
        }
    }

    private void openFilterDrawer() {
        hideAutocomplete();
        hideKeyboard();
        syncSearchTokensToFilters();
        clearSearchInputSilently();
        clearSearchFocus();

        Ao3FilterBottomSheetDialog dialog = new Ao3FilterBottomSheetDialog(context, filterParams, currentPalette);
        this.activeFilterDialog = dialog;

        // 抽屉退出时同步解除持有
        dialog.setOnDismissListener(d -> {
            if (activeFilterDialog == dialog) {
                activeFilterDialog = null;
            }
        });

        dialog.setOnFilterApplyListener(new Ao3FilterBottomSheetDialog.OnFilterApplyListener() {
            @Override
            public void onApply(Ao3FilterParams newParams) {
                filterParams.copyFrom(newParams.normalizedCopy());
                clearSearchInputSilently();
                updateMetaAndActivePills();
                performNewSearch(1);
                showToast(context.getString(R.string.ao3_toast_filters_applied));
            }
        });
        dialog.show();
    }

    private void showFilterHistoryDialog() {
        hideKeyboard();
        hideAutocomplete();
        clearSearchFocus();
        if (activeHistoryDialog != null && activeHistoryDialog.isShowing()) {
            return;
        }

        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        int initialTab = settingManager != null
                ? settingManager.get(SettingKey.AO3_FILTER_HISTORY_ACTIVE_TAB, Integer.class, Ao3FilterHistoryDialog.TAB_HISTORY)
                : Ao3FilterHistoryDialog.TAB_HISTORY;
        Ao3FilterHistoryDialog dialog = new Ao3FilterHistoryDialog(
                context,
                filterHistoryQueue,
                filterFavoriteStore,
                filterParams,
                initialTab,
                palette
        );
        this.activeHistoryDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeHistoryDialog == dialog) {
                activeHistoryDialog = null;
            }
        });
        dialog.setOnTabChangeListener(tab -> {
            if (settingManager != null) {
                settingManager.set(SettingKey.AO3_FILTER_HISTORY_ACTIVE_TAB, tab);
            }
        });
        dialog.setOnGroupSelectListener(this::applyHistoryGroup);
        dialog.show();
    }

    private void applyHistoryGroup(@NonNull Ao3FilterConditionGroup group) {
        hideKeyboard();
        hideAutocomplete();

        filterParams.copyFrom(group.getParamsCopy());
        clearSearchInputSilently();
        clearSearchFocus();
        if (ivSearchClear != null) {
            ivSearchClear.setVisibility(View.GONE);
        }
        if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
            activeFilterDialog.dismiss();
        }

        pillState.clearAllDisabled(filterParams);
        updateMetaAndActivePills();

        boolean searchImmediately = settingManager != null && Boolean.TRUE.equals(
                settingManager.get(SettingKey.AO3_FILTER_HISTORY_SEARCH_IMMEDIATELY, Boolean.class, false));
        if (searchImmediately) {
            performNewSearch(1, UiText.res(R.string.ao3_progress_applying_filters));
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        float density = context.getResources().getDisplayMetrics().density;

        // 1. 页面整体背景
        rootView.setBackgroundColor(palette.primaryBg);

        // 2. 状态栏与顶栏搜索工具区底色
        topSearchArea.setBackgroundColor(palette.barBg);

        // 3. 搜索胶囊框
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(palette.surfaceBg);
        searchBg.setCornerRadius(19 * density);
        searchBg.setStroke((int) (1 * density), palette.divider);
        searchCapsuleBox.setBackground(searchBg);

        ivSearchIcon.setColorFilter(palette.textSecondary);
        etSearch.setTextColor(palette.primaryText);
        etSearch.setHintTextColor(palette.textMuted);
        ivSearchClear.setColorFilter(palette.textSecondary);

        // 4. 漏斗按钮 (38dp 圆形，无红点)
        GradientDrawable filterBtnBg = new GradientDrawable();
        filterBtnBg.setColor(palette.surfaceBg);
        filterBtnBg.setCornerRadius(19 * density);
        filterBtnBg.setStroke((int) (1 * density), palette.divider);
        btnFilter.setBackground(filterBtnBg);
        ivFilterIcon.setColorFilter(palette.primaryText);

        // 4.1 翻译按钮 (38dp 圆形)
        updateTranslateButtonAppearance();

        // 5. 搜索元数据栏与筛选分割线
        tvMetaPageSummary.setTextColor(palette.textSecondary);
        tvMetaTotalCount.setTextColor(palette.accent);
        if (dividerActiveFilters != null) {
            dividerActiveFilters.setBackgroundColor(palette.divider);
        }
        if (dividerActiveFiltersVertical != null) {
            dividerActiveFiltersVertical.setBackgroundColor(palette.divider);
        }
        styleBorderlessIcon(btnHistory, ivHistoryIcon, palette);
        styleBorderlessIcon(btnResetFilter, ivResetFilterIcon, palette);

        // 5.1 应用新的筛选按钮换色
        styleApplyButton(btnApplyNewFilter, palette, density);

        // 5.2 顶部固定悬浮待应用筛选条换色
        if (layoutStickyFilterBar != null) {
            layoutStickyFilterBar.setBackgroundColor(palette.barBg);
        }
        if (dividerStickyFiltersVertical != null) {
            dividerStickyFiltersVertical.setBackgroundColor(palette.divider);
        }
        if (dividerStickyFilters != null) {
            dividerStickyFilters.setBackgroundColor(palette.divider);
        }
        if (dividerStickyBottomEdge != null) {
            dividerStickyBottomEdge.setBackgroundColor(palette.divider);
        }
        styleBorderlessIcon(btnStickyOpenFilter, ivStickyOpenFilterIcon, palette);
        styleBorderlessIcon(btnStickyResetFilter, ivStickyResetFilterIcon, palette);
        styleApplyButton(btnStickyApplyNewFilter, palette, density);

        // 6. 作品卡片适配器换色
        if (workAdapter != null) {
            workAdapter.applyTheme(palette);
        }

        // 7. 分页组件换色 (顶部与底部)
        layoutPagination.setBackgroundColor(palette.primaryBg);
        tvPaginationSummary.setTextColor(palette.textSecondary);
        tvJumpPrefix.setTextColor(palette.textSecondary);
        tvJumpSuffix.setTextColor(palette.textSecondary);

        layoutTopPagination.setBackgroundColor(palette.primaryBg);
        tvTopJumpPrefix.setTextColor(palette.textSecondary);
        tvTopJumpSuffix.setTextColor(palette.textSecondary);

        GradientDrawable jumpInputBg = new GradientDrawable();
        jumpInputBg.setColor(palette.surfaceBg);
        jumpInputBg.setCornerRadius(4 * density);
        jumpInputBg.setStroke((int) (1 * density), palette.divider);
        etJumpPage.setBackground(jumpInputBg);
        etJumpPage.setTextColor(palette.primaryText);

        GradientDrawable topJumpInputBg = new GradientDrawable();
        topJumpInputBg.setColor(palette.surfaceBg);
        topJumpInputBg.setCornerRadius(4 * density);
        topJumpInputBg.setStroke((int) (1 * density), palette.divider);
        etTopJumpPage.setBackground(topJumpInputBg);
        etTopJumpPage.setTextColor(palette.primaryText);

        GradientDrawable jumpBtnBg = new GradientDrawable();
        jumpBtnBg.setColor(palette.surfaceBg);
        jumpBtnBg.setCornerRadius(4 * density);
        jumpBtnBg.setStroke((int) (1 * density), palette.divider);
        btnJumpAction.setBackground(jumpBtnBg);
        btnJumpAction.setTextColor(palette.primaryText);

        GradientDrawable topJumpBtnBg = new GradientDrawable();
        topJumpBtnBg.setColor(palette.surfaceBg);
        topJumpBtnBg.setCornerRadius(4 * density);
        topJumpBtnBg.setStroke((int) (1 * density), palette.divider);
        btnTopJumpAction.setBackground(topJumpBtnBg);
        btnTopJumpAction.setTextColor(palette.primaryText);

        updatePaginationViews();

        // 8. 联想浮层换色
        cardAutocomplete.setCardBackgroundColor(palette.cardBg);
        cardAutocomplete.setStrokeColor(palette.divider);
        tvAutocompleteTitle.setTextColor(palette.textMuted);
        dividerAutocomplete.setBackgroundColor(palette.divider);
        if (autocompleteAdapter != null) {
            autocompleteAdapter.applyTheme(palette);
        }

        // 9. 活跃胶囊重绘
        updateMetaAndActivePills();

        // 9.5 空状态视图换色
        updateEmptyView();

        // 10. 回到顶部悬浮快捷按键换色
        if (btnBackToTop != null) {
            btnBackToTop.setCardBackgroundColor(palette.cardBg);
            btnBackToTop.setStrokeColor(palette.divider);
        }
        if (ivBackToTop != null) {
            ivBackToTop.setColorFilter(palette.accent);
        }

        // 11. 作品卡片页面自定义背景图片
        applyBackgroundImage(palette);
    }

    private void updateEmptyView() {
        if (emptyView == null || (workAdapter != null && workAdapter.getWorksCount() > 0)) {
            return;
        }
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();

        final int titleColor;
        final int titleRes;
        final String descText;
        final int primaryIconRes;
        final int primaryLabelRes;
        final View.OnClickListener primaryClick;
        final int secondaryIconRes;
        final int secondaryLabelRes;
        final View.OnClickListener secondaryClick;

        if (lastLoadErrorMessage != null) {
            titleColor = palette.errorInfo;
            titleRes = R.string.ao3_browse_empty_error_title;
            descText = lastLoadErrorMessage;
            primaryIconRes = R.drawable.ic_refresh;
            primaryLabelRes = R.string.ao3_browse_empty_action_retry;
            primaryClick = v -> {
                if (appliedFilterParams.isDefault()) {
                    performNewSearch(1);
                } else {
                    loadWorks(currentPage);
                }
            };
            secondaryIconRes = R.drawable.ic_filter;
            secondaryLabelRes = R.string.ao3_browse_empty_action_adjust_filter;
            secondaryClick = v -> openFilterDrawer();
        } else if (!appliedFilterParams.isDefault()) {
            titleColor = palette.primaryText;
            titleRes = R.string.ao3_browse_empty_no_result_title;
            descText = context.getString(R.string.ao3_browse_empty_no_result_desc);
            primaryIconRes = R.drawable.ic_filter;
            primaryLabelRes = R.string.ao3_browse_empty_action_adjust_filter;
            primaryClick = v -> openFilterDrawer();
            secondaryIconRes = R.drawable.ic_ao3_reset;
            secondaryLabelRes = R.string.ao3_browse_empty_action_reset_filter;
            secondaryClick = v -> resetAllFiltersToCleanState();
        } else if (!filterParams.equals(appliedFilterParams)) {
            titleColor = palette.primaryText;
            titleRes = R.string.ao3_browse_empty_pending_title;
            descText = context.getString(R.string.ao3_browse_empty_pending_desc);
            primaryIconRes = R.drawable.ic_search;
            primaryLabelRes = R.string.ao3_apply_new_filters;
            primaryClick = v -> applyPendingFiltersFromBar();
            secondaryIconRes = R.drawable.ic_filter;
            secondaryLabelRes = R.string.ao3_browse_empty_action_adjust_filter;
            secondaryClick = v -> openFilterDrawer();
        } else {
            titleColor = palette.primaryText;
            titleRes = R.string.ao3_browse_empty_init_title;
            descText = context.getString(R.string.ao3_browse_empty_init_desc);
            primaryIconRes = R.drawable.ic_filter;
            primaryLabelRes = R.string.ao3_browse_empty_action_filter;
            primaryClick = v -> openFilterDrawer();
            secondaryIconRes = 0;
            secondaryLabelRes = 0;
            secondaryClick = null;
        }

        if (tvAo3EmptyTitle != null) {
            tvAo3EmptyTitle.setTextColor(titleColor);
            tvAo3EmptyTitle.setText(titleRes);
        }
        if (tvAo3EmptyDesc != null) {
            tvAo3EmptyDesc.setTextColor(palette.textSecondary);
            tvAo3EmptyDesc.setText(descText);
        }
        EmptyStateStyleHelper.bindPrimaryButton(
                btnAo3EmptyPrimary, ivAo3EmptyPrimaryIcon, tvAo3EmptyPrimaryText,
                palette, primaryIconRes, context.getString(primaryLabelRes), primaryClick);
        if (secondaryLabelRes != 0) {
            EmptyStateStyleHelper.bindSecondaryButton(
                    btnAo3EmptySecondary, ivAo3EmptySecondaryIcon, tvAo3EmptySecondaryText,
                    palette, secondaryIconRes, context.getString(secondaryLabelRes), secondaryClick);
        } else if (btnAo3EmptySecondary != null) {
            btnAo3EmptySecondary.setVisibility(View.GONE);
        }
        updateEmptyViewVerticalBounds();
    }

    private void updateEmptyViewVerticalBounds() {
        if (emptyView == null || rvWorks == null || headerView == null) {
            return;
        }
        if (workAdapter != null && workAdapter.getWorksCount() > 0) {
            return;
        }
        int rvHeight = rvWorks.getHeight() - rvWorks.getPaddingTop() - rvWorks.getPaddingBottom();
        int headerHeight = headerView.getHeight();
        if (rvHeight <= 0 || headerHeight <= 0) {
            return;
        }
        int availableHeight = Math.max(0, rvHeight - headerHeight);
        if (emptyView.getMinimumHeight() != availableHeight) {
            emptyView.setMinimumHeight(availableHeight);
            if (rvWorks.isInLayout() || rvWorks.isComputingLayout()) {
                emptyView.post(emptyView::requestLayout);
            } else {
                emptyView.requestLayout();
            }
        }
    }

    private void resetAllFiltersToCleanState() {
        hideKeyboard();
        hideAutocomplete();
        clearSearchInputSilently();
        clearSearchFocus();
        if (ivSearchClear != null) {
            ivSearchClear.setVisibility(View.GONE);
        }
        if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
            activeFilterDialog.dismiss();
        }
        lastLoadErrorMessage = null;
        filterParams.reset();
        suppressedStickyFilterSnapshot = null;
        suppressStickyForNextSearch = false;
        pillState.clearAllDisabled(filterParams);
        if (hsvStickyPills != null) {
            hsvStickyPills.scrollTo(0, 0);
        }
        performNewSearch(1);
    }

    private void styleBorderlessIcon(@Nullable View container,
                                     @Nullable ImageView icon,
                                     @NonNull ThemePalette palette) {
        if (container != null) {
            container.setBackground(null);
        }
        if (icon != null) {
            icon.setColorFilter(palette.textSecondary);
        }
    }

    private void styleApplyButton(@Nullable TextView button,
                                  @NonNull ThemePalette palette,
                                  float density) {
        if (button == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(palette.accent);
        bg.setCornerRadius(8 * density);
        button.setBackground(bg);
        button.setTextColor(Color.WHITE);
    }

    private void applyBackgroundImage(@Nullable ThemePalette palette) {
        applyBackgroundScaleMode();
        ThemePalette p = palette != null ? palette : (currentPalette != null ? currentPalette : ThemePalette.getDefault());
        String bgFile = settingManager != null
                ? settingManager.get(SettingKey.AO3_CARD_BG_IMAGE, String.class, "")
                : "";
        ReaderBackgroundManager.bindPageBackgroundImageView(context, ivBgImage, bgFile, hasBg -> {
            ThemePalette latest = currentPalette != null ? currentPalette : p;
            if (topSearchArea != null) {
                topSearchArea.setBackgroundColor(hasBg ? Color.TRANSPARENT : latest.barBg);
            }
            if (layoutPagination != null) {
                layoutPagination.setBackgroundColor(hasBg ? Color.TRANSPARENT : latest.primaryBg);
            }
            if (layoutTopPagination != null) {
                layoutTopPagination.setBackgroundColor(hasBg ? Color.TRANSPARENT : latest.primaryBg);
            }
        });
    }

    // WorkAdapter 动作回调
    @Override
    public void onAddShelfClick(Ao3WorkItem work, int position) {
        if (work == null) return;
        ShelfActionHelper.addAo3WorkToShelf(
                context,
                work,
                () -> {
                    if (workAdapter != null) {
                        workAdapter.notifyWorkChanged(work.getId());
                    }
                }
        );
    }

    @Override
    public void onReadNowClick(Ao3WorkItem work, int position) {
        if (work == null) return;
        ShelfActionHelper.downloadAndOpenAo3Work(
                context,
                work,
                true,
                null,
                () -> workAdapter.notifyWorkChanged(work.getId())
        );
    }

    @Override
    public void onReadAndAddShelfClick(@NonNull Ao3WorkItem work, int position) {
        ShelfActionHelper.downloadAndAddToShelfAndOpenAo3Work(
                context,
                work,
                () -> {
                    if (workAdapter != null) {
                        workAdapter.notifyWorkChanged(work.getId());
                    }
                }
        );
    }

    @Override
    public void onAuthorClick(@NonNull Ao3WorkItem work) {
        if (context == null) return;
        Ao3CardActionHelper.openAuthorWorks(context, work);
    }

    @Override
    public void onFilterAction(@NonNull String targetType,
                               @NonNull String targetValue,
                               boolean isOverride,
                               boolean searchImmediately) {
        applyExternalFilterAction(targetType, targetValue, isOverride, searchImmediately);
    }

    public void applyExternalFilterAction(@NonNull String targetType,
                                          @NonNull String targetValue,
                                          boolean isOverride,
                                          boolean searchImmediately) {
        String cleanValue = targetValue.trim();
        if (cleanValue.isEmpty()) return;

        hideKeyboard();
        hideAutocomplete();
        clearSearchFocus();

        if (isOverride) {
            clearSearchInputSilently();
            if (ivSearchClear != null) {
                ivSearchClear.setVisibility(View.GONE);
            }
            if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
                activeFilterDialog.dismiss();
            }
            Ao3CardActionHelper.applyFilterToParams(filterParams, targetType, cleanValue, true);
            pillState.clearAllDisabled(filterParams);
        } else {
            Ao3CardActionHelper.applyFilterToParams(filterParams, targetType, cleanValue, false);
            pillState.syncWithParams(filterParams);
        }

        if (searchImmediately) {
            suppressedStickyFilterSnapshot = filterParams.normalizedCopy();
            suppressStickyForNextSearch = true;
        } else {
            suppressedStickyFilterSnapshot = null;
            suppressStickyForNextSearch = false;
        }

        updateMetaAndActivePills();

        if (searchImmediately) {
            performNewSearch(1, UiText.res(R.string.ao3_progress_applying_filters));
        }
    }

    /**
     * 同步当前可见作品的在架状态（从 ReaderActivity 返回或从书架变更后调用）
     */
    public void syncInShelfStatus() {
        syncInShelfStatusInternal(true);
    }

    private void syncInShelfStatus(@Nullable List<Ao3WorkItem> works) {
        if (context == null || works == null || works.isEmpty()) return;
        ShelfManager.getInstance(context).syncWorksInShelfStatus(works);
    }

    private void syncInShelfStatusInternal(boolean notifyAdapter) {
        if (workAdapter == null || context == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;
        List<String> changedIds = ShelfManager.getInstance(context).syncWorksInShelfStatus(works);
        if (notifyAdapter && !changedIds.isEmpty()) {
            workAdapter.notifyShelfStatusChanged(changedIds);
        }
    }

    @Override
    public void onRetryTranslation(@NonNull Ao3WorkItem targetWork) {
        if (workAdapter == null || !isTranslationEnabled) return;
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works != null) {
            for (Ao3WorkItem item : works) {
                if (item != null && item.isError()) {
                    item.setTranslationStatus(TranslationStatus.IDLE);
                    item.setErrorInfo(null);
                    if (pvm != null) {
                        pvm.clearTargetMission(item.getId());
                    }
                    workAdapter.notifyWorkChanged(item.getId(), null);
                }
            }
        }
        if (pvm != null) {
            pvm.clearTargetMission(targetWork.getId());
        }
        targetWork.setErrorInfo(null);
        targetWork.setTranslationStatus(TranslationStatus.IDLE);
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.enqueue(targetWork);
        workAdapter.notifyWorkChanged(targetWork.getId(), null);
        checkAndEnqueueVisibleWorks();
    }

    @Override
    public void onSeriesClick(@NonNull Ao3SeriesInfo seriesInfo) {
        if (context == null || seriesInfo.getSeriesId() == null || seriesInfo.getSeriesId().trim().isEmpty()) return;
        Intent intent = new Intent(context, Ao3SeriesActivity.class);
        intent.putExtra(Ao3SeriesActivity.EXTRA_SERIES_ID, seriesInfo.getSeriesId().trim());
        intent.putExtra(Ao3SeriesActivity.EXTRA_SERIES_TITLE, seriesInfo.getSeriesTitle());
        context.startActivity(intent);
    }

    // =========================================================================
    // 本地缓存接续与精准滚动位置管理 (v4.1 核心特性)
    // =========================================================================

    public boolean isTranslationEnabled() {
        return isTranslationEnabled;
    }

    public void setTranslationEnabled(boolean enabled) {
        if (settingManager != null) {
            settingManager.set(SettingKey.AO3_TRANSLATION_ENABLED, enabled);
        }
        applyTranslationEnabledState(enabled);
    }

    private void applyTranslationEnabledState(boolean enabled) {
        this.isTranslationEnabled = enabled;
        if (translationController != null) {
            translationController.setTranslationEnabled(enabled);
        } else if (workAdapter != null) {
            workAdapter.setTranslationEnabled(enabled);
        }
        updateTranslateButtonAppearance();
    }

    public void syncTranslationEnabled() {
        if (settingManager == null) return;
        boolean enabled = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
        long currentWorkInfoRev = settingManager.getRevision(SettingContext.workInfo());
        if (currentWorkInfoRev != lastWorkInfoTransRevision) {
            lastWorkInfoTransRevision = currentWorkInfoRev;
            String currentFp = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
            if (!currentFp.equals(lastWorkInfoTransFingerprint)) {
                lastWorkInfoTransFingerprint = currentFp;
                TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
                if (translationController != null) {
                    boolean canEnqueue = enabled && rootView != null && rootView.getVisibility() == View.VISIBLE;
                    translationController.resetLoadedWorkTranslations(canEnqueue);
                }
            }
        }
        if (this.isTranslationEnabled != enabled) {
            applyTranslationEnabledState(enabled);
        } else if (enabled && rootView != null && rootView.getVisibility() == View.VISIBLE) {
            triggerVisibleTranslationCheck();
        }
    }

    private void triggerVisibleTranslationCheck() {
        if (!isTranslationEnabled || translationController == null) return;
        if (rvWorks != null) {
            rvWorks.post(() -> {
                if (isTranslationEnabled && translationController != null && rootView != null && rootView.getVisibility() == View.VISIBLE) {
                    translationController.checkAndEnqueueVisibleWorks();
                }
            });
        } else {
            translationController.checkAndEnqueueVisibleWorks();
        }
    }

    public void retriggerFirstCardTranslationForTest() {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;
        setTranslationEnabled(true);

        int workIndex = 0;
        int targetAdapterPos = workAdapter.getHeaderView() != null ? 1 : 0;
        if (rvWorks != null && rvWorks.getLayoutManager() instanceof LinearLayoutManager) {
            LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
            int visiblePos = lm.findFirstVisibleItemPosition();
            int headerOffset = (workAdapter.getHeaderView() != null) ? 1 : 0;
            if (visiblePos >= headerOffset && (visiblePos - headerOffset) < works.size()) {
                workIndex = visiblePos - headerOffset;
                targetAdapterPos = visiblePos;
            }
        }

        Ao3WorkItem targetWork = works.get(workIndex);
        targetWork.setTranslationStatus(io.github.lecret4.zreader.translation.model.TranslationStatus.TRANSLATING);
        String targetId = targetWork.getId();
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission mission = pvm.startForTarget(targetId, UiText.res(R.string.trans_status_translating));
        mission.onRetry(this::retriggerFirstCardTranslationForTest);
        mission.step(UiText.res(R.string.ao3_progress_waiting_translation));
        workAdapter.notifyItemChanged(targetAdapterPos);
    }

    public void testCardProgressStep(String step) {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;
        int workIndex = 0;
        if (rvWorks != null && rvWorks.getLayoutManager() instanceof LinearLayoutManager) {
            LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
            int visiblePos = lm.findFirstVisibleItemPosition();
            int headerOffset = (workAdapter.getHeaderView() != null) ? 1 : 0;
            if (visiblePos >= headerOffset && (visiblePos - headerOffset) < works.size()) {
                workIndex = visiblePos - headerOffset;
            }
        }
        Ao3WorkItem targetWork = works.get(workIndex);
        ProgressVisualMission mission = AppServices.getProgressVisualManager().getTargetMission(targetWork.getId());
        if (mission != null) {
            mission.stepTimed(UiText.raw(step));
        }
    }

    public void testCardProgressEnd(boolean success, String title, String info) {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;
        int workIndex = 0;
        if (rvWorks != null && rvWorks.getLayoutManager() instanceof LinearLayoutManager) {
            LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
            int visiblePos = lm.findFirstVisibleItemPosition();
            int headerOffset = (workAdapter.getHeaderView() != null) ? 1 : 0;
            if (visiblePos >= headerOffset && (visiblePos - headerOffset) < works.size()) {
                workIndex = visiblePos - headerOffset;
            }
        }
        Ao3WorkItem targetWork = works.get(workIndex);
        ProgressVisualMission mission = AppServices.getProgressVisualManager().getTargetMission(targetWork.getId());
        if (mission != null) {
            if (success) {
                targetWork.setTranslationStatus(io.github.lecret4.zreader.translation.model.TranslationStatus.TRANSLATED);
                mission.end(
                        title != null ? UiText.raw(title) : UiText.res(R.string.trans_status_translated),
                        info != null ? UiText.raw(info) : null
                );
            } else {
                targetWork.setTranslationStatus(io.github.lecret4.zreader.translation.model.TranslationStatus.ERROR);
                String errorInfo = (info != null && !info.trim().isEmpty()) ? info.trim() : "HTTP 429: Too Many Requests";
                targetWork.setErrorInfo(errorInfo);
                mission.error(UiText.res(R.string.trans_status_failed), UiText.raw(errorInfo));
            }
        }
    }

    private void updateTranslateButtonAppearance() {
        if (btnTranslate == null || ivTranslateIcon == null) return;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(19 * density);
        if (isTranslationEnabled) {
            bg.setColor(palette.surfaceBg);
            bg.setStroke((int) (1.5f * density), palette.accent);
            ivTranslateIcon.setColorFilter(palette.accent);
        } else {
            bg.setColor(palette.surfaceBg);
            bg.setStroke((int) (1 * density), palette.divider);
            ivTranslateIcon.setColorFilter(palette.textSecondary);
        }
        btnTranslate.setBackground(bg);
    }

    private void checkAndEnqueueVisibleWorks() {
        if (translationController != null) {
            translationController.checkAndEnqueueVisibleWorks();
        }
    }

    private void saveCurrentCache(List<Ao3WorkItem> worksToCache, Ao3ScrollPosition scrollPos) {
        if (storageService == null) return;
        Ao3FilterParams paramsToCache = (!appliedFilterParams.isDefault()) ? appliedFilterParams : filterParams;
        if (paramsToCache.isDefault()) {
            storageService.clearAo3Cache();
            return;
        }
        Ao3CacheData cacheData = new Ao3CacheData(
                paramsToCache,
                worksToCache,
                currentPage,
                totalPages,
                totalCount,
                scrollPos,
                System.currentTimeMillis()
        );
        storageService.saveAo3Cache(cacheData);
    }

    private boolean restoreFromLocalCache() {
        if (storageService == null) return false;
        Ao3CacheData cache = storageService.loadAo3Cache();
        if (cache == null || cache.isEmpty()) {
            return false;
        }

        isRestoringCache = true;
        lastLoadErrorMessage = null;
        try {
            // 1. 恢复筛选条件 (仅一组)
            if (cache.getFilterParams() != null) {
                this.filterParams.copyFrom(cache.getFilterParams());
            }
            this.appliedFilterParams.copyFrom(this.filterParams);
            this.pillState.clearAllDisabled(this.filterParams);

            // 2. 恢复分页与统计元数据
            this.currentPage = cache.getCurrentPage();
            this.totalPages = cache.getTotalPages();
            this.totalCount = cache.getTotalCount();

            // 3. 恢复翻译设置表现
            if (workAdapter != null) {
                workAdapter.setTranslationEnabled(isTranslationEnabled);
            }
            updateTranslateButtonAppearance();

            // 4. 同步搜索栏输入框与筛选胶囊组件
            clearSearchInputSilently();
            if (etSearch != null) {
                etSearch.clearFocus();
            }
            hideAutocomplete();
            if (ivSearchClear != null) {
                ivSearchClear.setVisibility(View.GONE);
            }
            updateMetaAndActivePills();
            updatePaginationViews();

            // 5. 首帧同步渲染本地永久快照的作品列表 (不发网络请求、不弹右上角加载提示，仅实时对齐在架状态与首屏译文缓存)
            List<Ao3WorkItem> cachedWorks = cache.getWorks();
            Ao3ScrollPosition restorePos = cache.getScrollPosition();
            if (isTranslationEnabled && cachedWorks != null && !cachedWorks.isEmpty()) {
                int anchorStart = (restorePos != null && restorePos.getFirstVisibleItemPosition() >= 0)
                        ? restorePos.getFirstVisibleItemPosition()
                        : 0;
                List<Ao3WorkItem> firstScreenWorks = Ao3DataManager.selectFirstScreenWorks(cachedWorks, anchorStart);
                TranslationCoordinator.getInstance().hydrateCachedUnits(firstScreenWorks, SettingContext.workInfo());
            }
            syncInShelfStatus(cachedWorks);
            workAdapter.setSearchKeyword(filterParams.getKeyword());
            workAdapter.setWorks(cachedWorks);

            // 6. 恢复屏幕滑动位置 (预先同步注入 LayoutManager 锚点，确保首帧直达)
            pendingRestorePosition = restorePos;
            applyPendingScrollRestore();
            if (isTranslationEnabled && rvWorks != null && translationController != null) {
                rvWorks.post(() -> {
                    if (translationController != null) {
                        translationController.checkAndEnqueueVisibleWorks();
                    }
                });
            }
        } catch (Exception e) {
            isRestoringCache = false;
            pendingRestorePosition = null;
        }

        return true;
    }

    /**
     * 捕获当前视口屏幕锚点位置
     * 支持作品列表最上方可见卡片 (firstVisibleItemPosition + topOffset) 与 scrollY 的双层映射
     */
    public Ao3ScrollPosition captureCurrentScrollPosition() {
        if (rvWorks == null || rvWorks.getLayoutManager() == null) {
            return Ao3ScrollPosition.top();
        }
        LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
        int firstPos = lm.findFirstVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION) {
            return Ao3ScrollPosition.top();
        }
        View child = lm.findViewByPosition(firstPos);
        int childTop = (child != null) ? (child.getTop() - rvWorks.getPaddingTop()) : 0;
        int topOffset = Math.max(0, -childTop);

        int headerOffset = (workAdapter != null && workAdapter.getHeaderView() != null) ? 1 : 0;

        if (firstPos < headerOffset) {
            // 处于顶部头部搜索区域
            return new Ao3ScrollPosition(topOffset, -1, 0);
        }

        // 处于作品卡片列表
        int workIndex = firstPos - headerOffset;
        return new Ao3ScrollPosition(topOffset, workIndex, topOffset);
    }

    public void setFullscreenHost(@Nullable FullscreenHost host) {
        this.fullscreenHost = host;
    }

    public void setStatusBarInset(int insetPx) {
        int clamped = Math.max(0, insetPx);
        if (this.statusBarInsetPx == clamped) {
            return;
        }
        this.statusBarInsetPx = clamped;
        applyStatusBarInsets();
    }

    public void setFullViewportHeight(int heightPx) {
        int clamped = Math.max(0, heightPx);
        if (this.fullViewportHeightPx == clamped) {
            return;
        }
        this.fullViewportHeightPx = clamped;
        applyBackgroundScaleMode();
    }

    /**
     * 同步“返回顶部”按钮的垂直偏移，使其在进入/退出全屏过渡期间与底栏动画保持一致。
     */
    public void setBackToTopTranslationY(float translationY) {
        if (btnBackToTop != null && Float.compare(btnBackToTop.getTranslationY(), translationY) != 0) {
            btnBackToTop.setTranslationY(translationY);
        }
    }

    private void applyBackgroundScaleMode() {
        if (ivBgImage == null) {
            return;
        }
        ViewGroup.LayoutParams lp = ivBgImage.getLayoutParams();
        if (lp == null) {
            return;
        }
        int targetHeight = (keepBgScaled && fullViewportHeightPx > 0)
                ? fullViewportHeightPx
                : ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp.height != targetHeight) {
            lp.height = targetHeight;
            ivBgImage.setLayoutParams(lp);
        }
    }

    private void applyStatusBarInsets() {
        if (rvWorks != null && rvWorks.getPaddingTop() != 0) {
            rvWorks.setPadding(
                    rvWorks.getPaddingLeft(),
                    0,
                    rvWorks.getPaddingRight(),
                    rvWorks.getPaddingBottom()
            );
        }
        if (topSearchArea != null) {
            int targetTopPadding = topSearchBasePaddingTop + statusBarInsetPx;
            if (topSearchArea.getPaddingTop() != targetTopPadding) {
                topSearchArea.setPadding(
                        topSearchArea.getPaddingLeft(),
                        targetTopPadding,
                        topSearchArea.getPaddingRight(),
                        topSearchArea.getPaddingBottom()
                );
            }
        }
        if (layoutStickyFilterBar != null && layoutStickyFilterBar.getPaddingTop() != statusBarInsetPx) {
            layoutStickyFilterBar.setPadding(
                    layoutStickyFilterBar.getPaddingLeft(),
                    statusBarInsetPx,
                    layoutStickyFilterBar.getPaddingRight(),
                    layoutStickyFilterBar.getPaddingBottom()
            );
            updateStickyFilterBarVisibility();
        }
        if (cardAutocomplete != null && cardAutocomplete.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            float density = context.getResources().getDisplayMetrics().density;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) cardAutocomplete.getLayoutParams();
            int targetTop = Math.round(54f * density) + statusBarInsetPx;
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop;
                cardAutocomplete.setLayoutParams(lp);
            }
        }
    }

    private boolean isWorksListAtTop() {
        if (rvWorks == null) {
            return false;
        }
        if (!rvWorks.canScrollVertically(-1)) {
            return true;
        }
        LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
        if (lm == null) {
            return false;
        }
        int firstPos = lm.findFirstVisibleItemPosition();
        if (firstPos != 0) {
            return false;
        }
        View firstChild = lm.findViewByPosition(0);
        return firstChild != null && firstChild.getTop() >= rvWorks.getPaddingTop();
    }

    private void exitFullscreenIfAtTop() {
        if (isFullscreen && isWorksListAtTop()) {
            exitFullscreen(true);
        }
    }

    public void onBrowseTabReclicked() {
        if (!isFullscreen && enterReclickTab) {
            enterFullscreen(true);
        }
    }

    public boolean handleBackPressed() {
        if (isFullscreen && exitBackKey) {
            exitFullscreen(true);
            return true;
        }
        return false;
    }

    public void exitFullscreen(boolean animate) {
        if (!isFullscreen) {
            return;
        }
        isFullscreen = false;
        downScrollAccumPx = 0f;
        upScrollAccumPx = 0f;
        if (fullscreenHost != null) {
            fullscreenHost.onAo3FullscreenStateChanged(
                    false, fullscreenHideStatusBar, fullscreenTransparentStatusBar, fullscreenHideNavBar, animate);
        }
    }

    private void enterFullscreen(boolean animate) {
        if (isFullscreen || (!enterSwipeDown && !enterReclickTab && !enterPinchOut)) {
            return;
        }
        isFullscreen = true;
        downScrollAccumPx = 0f;
        upScrollAccumPx = 0f;
        hideAutocomplete();
        hideKeyboard();
        clearSearchFocus();
        if (fullscreenHost != null) {
            fullscreenHost.onAo3FullscreenStateChanged(
                    true, fullscreenHideStatusBar, fullscreenTransparentStatusBar, fullscreenHideNavBar, animate);
        }
    }

    private static boolean hasFullscreenSettingChange(@Nullable Set<SettingKey> changedKeys) {
        if (changedKeys == null || changedKeys.isEmpty()) {
            return false;
        }
        return changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_ENTER_MODES)
                || changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_EXIT_MODES)
                || changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_HIDE_STATUS_BAR)
                || changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_TRANSPARENT_STATUS_BAR)
                || changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_HIDE_NAV_BAR)
                || changedKeys.contains(SettingKey.AO3_BROWSE_FULLSCREEN_KEEP_BG_SCALED);
    }

    private void reloadFullscreenConfig() {
        if (settingManager == null) {
            return;
        }
        Object rawEnter = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_ENTER_MODES);
        Object rawExit = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_EXIT_MODES);
        Set<String> enterSet = extractStringSet(rawEnter);
        Set<String> exitSet = extractStringSet(rawExit);
        if (exitSet.isEmpty()) {
            exitSet.add(SettingDefinitions.AO3_FULLSCREEN_EXIT_SWIPE_UP);
            exitSet.add(SettingDefinitions.AO3_FULLSCREEN_EXIT_BACK_KEY);
            exitSet.add(SettingDefinitions.AO3_FULLSCREEN_EXIT_PINCH_IN);
        }

        enterSwipeDown = enterSet.contains(SettingDefinitions.AO3_FULLSCREEN_ENTER_SWIPE_DOWN);
        enterReclickTab = enterSet.contains(SettingDefinitions.AO3_FULLSCREEN_ENTER_RECLICK_TAB);
        enterPinchOut = enterSet.contains(SettingDefinitions.AO3_FULLSCREEN_ENTER_PINCH_OUT);

        exitSwipeUp = exitSet.contains(SettingDefinitions.AO3_FULLSCREEN_EXIT_SWIPE_UP);
        exitBackKey = exitSet.contains(SettingDefinitions.AO3_FULLSCREEN_EXIT_BACK_KEY);
        exitPinchIn = exitSet.contains(SettingDefinitions.AO3_FULLSCREEN_EXIT_PINCH_IN);

        Boolean hideSb = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_HIDE_STATUS_BAR, Boolean.class, true);
        Boolean transSb = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_TRANSPARENT_STATUS_BAR, Boolean.class, true);
        Boolean hideNb = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_HIDE_NAV_BAR, Boolean.class, true);
        fullscreenHideStatusBar = !Boolean.FALSE.equals(hideSb);
        fullscreenTransparentStatusBar = !Boolean.FALSE.equals(transSb);
        fullscreenHideNavBar = !Boolean.FALSE.equals(hideNb);

        boolean hasEnterMode = enterSwipeDown || enterReclickTab || enterPinchOut;
        Boolean keepBg = settingManager.get(SettingKey.AO3_BROWSE_FULLSCREEN_KEEP_BG_SCALED, Boolean.class, true);
        keepBgScaled = hasEnterMode && !Boolean.FALSE.equals(keepBg);
        applyBackgroundScaleMode();

        if (isFullscreen) {
            if (!hasEnterMode) {
                exitFullscreen(false);
            } else if (fullscreenHost != null) {
                fullscreenHost.onAo3FullscreenStateChanged(
                        true, fullscreenHideStatusBar, fullscreenTransparentStatusBar, fullscreenHideNavBar, false);
            }
        }
    }

    @NonNull
    private static Set<String> extractStringSet(@Nullable Object raw) {
        Set<String> result = new HashSet<>();
        if (raw instanceof Collection<?>) {
            for (Object item : (Collection<?>) raw) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        } else if (raw instanceof String && !((String) raw).trim().isEmpty()) {
            for (String part : ((String) raw).split(",")) {
                if (!part.trim().isEmpty()) {
                    result.add(part.trim());
                }
            }
        }
        return result;
    }

    private void setupFullscreenGestures() {
        float density = context.getResources().getDisplayMetrics().density;
        swipeFullscreenThresholdPx = Math.round(20f * density);

        if (!(rootView instanceof BrowseRootLayout)) {
            return;
        }
        final float pinchMinDeltaPx = Math.round(42f * density);
        ((BrowseRootLayout) rootView).setGestureDelegate(new BrowseRootLayout.GestureDelegate() {
            private boolean pinchActive = false;
            private boolean pinchTriggered = false;
            private float pinchStartSpan = 0f;

            private float downX = 0f;
            private float downY = 0f;
            private float lastY = 0f;
            private float topPullAccumPx = 0f;

            @Override
            public boolean onInterceptTouch(@NonNull MotionEvent ev) {
                int action = ev.getActionMasked();
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        pinchActive = false;
                        pinchTriggered = false;
                        downX = ev.getX();
                        downY = ev.getY();
                        lastY = downY;
                        topPullAccumPx = 0f;
                        break;

                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (ev.getPointerCount() >= 2 && isPinchEnabledForCurrentState()) {
                            pinchActive = true;
                            pinchTriggered = false;
                            pinchStartSpan = computeTwoFingerSpan(ev);
                            topPullAccumPx = 0f;
                            return true;
                        }
                        break;

                    case MotionEvent.ACTION_MOVE:
                        if (pinchActive && ev.getPointerCount() >= 2) {
                            return true;
                        }
                        if (ev.getPointerCount() == 1 && isFullscreen && exitSwipeUp
                                && rvWorks != null && !rvWorks.canScrollVertically(-1)) {
                            float dyFinger = ev.getY() - lastY;
                            float totalDy = ev.getY() - downY;
                            float totalDx = ev.getX() - downX;
                            lastY = ev.getY();
                            if (dyFinger > 0f && Math.abs(totalDy) > Math.abs(totalDx)) {
                                topPullAccumPx += dyFinger;
                                if (topPullAccumPx >= swipeFullscreenThresholdPx) {
                                    topPullAccumPx = 0f;
                                    exitFullscreen(true);
                                }
                            } else if (dyFinger < -4f) {
                                topPullAccumPx = 0f;
                            }
                        } else {
                            lastY = ev.getY();
                        }
                        break;

                    case MotionEvent.ACTION_POINTER_UP:
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || ev.getPointerCount() <= 2) {
                            pinchActive = false;
                            pinchTriggered = false;
                            topPullAccumPx = 0f;
                        }
                        break;
                }
                return false;
            }

            @Override
            public boolean onTouch(@NonNull MotionEvent ev) {
                int action = ev.getActionMasked();
                if (!pinchActive) {
                    return false;
                }
                switch (action) {
                    case MotionEvent.ACTION_MOVE:
                        if (ev.getPointerCount() >= 2 && !pinchTriggered) {
                            float currentSpan = computeTwoFingerSpan(ev);
                            if (!isFullscreen && enterPinchOut
                                    && (currentSpan - pinchStartSpan) >= pinchMinDeltaPx
                                    && (currentSpan / Math.max(1f, pinchStartSpan)) >= 1.18f) {
                                pinchTriggered = true;
                                enterFullscreen(true);
                            } else if (isFullscreen && exitPinchIn
                                    && (pinchStartSpan - currentSpan) >= pinchMinDeltaPx
                                    && (currentSpan / Math.max(1f, pinchStartSpan)) <= 0.85f) {
                                pinchTriggered = true;
                                exitFullscreen(true);
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_POINTER_UP:
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || ev.getPointerCount() <= 2) {
                            pinchActive = false;
                            pinchTriggered = false;
                        }
                        return true;

                    default:
                        return true;
                }
            }

            private boolean isPinchEnabledForCurrentState() {
                return (!isFullscreen && enterPinchOut) || (isFullscreen && exitPinchIn);
            }

            private float computeTwoFingerSpan(@NonNull MotionEvent ev) {
                float dx = ev.getX(0) - ev.getX(1);
                float dy = ev.getY(0) - ev.getY(1);
                return (float) Math.hypot(dx, dy);
            }
        });
    }

    public static class BrowseRootLayout extends FrameLayout {

        interface GestureDelegate {
            boolean onInterceptTouch(@NonNull MotionEvent ev);

            boolean onTouch(@NonNull MotionEvent ev);
        }

        @Nullable
        private GestureDelegate gestureDelegate;

        public BrowseRootLayout(@NonNull Context context) {
            super(context);
        }

        public BrowseRootLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
            super(context, attrs);
        }

        public BrowseRootLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
            super(context, attrs, defStyleAttr);
        }

        void setGestureDelegate(@Nullable GestureDelegate delegate) {
            this.gestureDelegate = delegate;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (gestureDelegate != null && gestureDelegate.onInterceptTouch(ev)) {
                return true;
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (gestureDelegate != null && gestureDelegate.onTouch(event)) {
                return true;
            }
            return super.onTouchEvent(event);
        }
    }

    public void onTabSelected() {
        if (pendingRestorePosition != null) {
            applyPendingScrollRestore();
        }
        syncInShelfStatusInternal(true);
        triggerVisibleTranslationCheck();
    }

    public void onTabUnselected() {
        flushBrowseCacheState();
    }

    public void onPause() {
        flushBrowseCacheState();
    }

    private void flushBrowseCacheState() {
        if (storageService == null) {
            return;
        }
        if (pendingRestorePosition == null
                && rootView != null
                && rootView.getVisibility() == View.VISIBLE
                && !filterParams.isDefault()
                && workAdapter != null
                && workAdapter.getWorksCount() > 0) {
            Ao3ScrollPosition pos = captureCurrentScrollPosition();
            storageService.updateAo3ScrollPosition(pos);
        }
        storageService.flushAo3Cache();
    }

    private void applyPendingScrollRestore() {
        if (pendingRestorePosition == null || rvWorks == null) return;
        LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
        if (lm == null) return;

        final Ao3ScrollPosition pos = pendingRestorePosition;
        int anchorPos = pos.getFirstVisibleItemPosition();
        int anchorOffset = pos.getFirstVisibleItemTopOffset();
        int headerOffset = (workAdapter != null && workAdapter.getHeaderView() != null) ? 1 : 0;

        if (anchorPos < 0) {
            lm.scrollToPositionWithOffset(0, -pos.getScrollY());
        } else {
            int targetAdapterPos = anchorPos + headerOffset;
            lm.scrollToPositionWithOffset(targetAdapterPos, -anchorOffset);
        }

        // 仅在视图已完成实际布局排版后解除恢复期防抖保护，避免首帧尚未 layout 就提前清空锚点
        if (rvWorks.isLaidOut() && rvWorks.getWidth() > 0 && rvWorks.getHeight() > 0) {
            rvWorks.post(() -> {
                pendingRestorePosition = null;
                isRestoringCache = false;
            });
        }
    }

    /**
     * 根据给定的锚点位置精准恢复屏幕滚动
     * 优先根据首个可见卡片定位，即使译文被插入/隐藏导致列表项高度发生变化，也能零偏差恢复
     */
    public void restoreScrollPosition(@Nullable Ao3ScrollPosition position) {
        if (position == null || rvWorks == null) {
            isRestoringCache = false;
            return;
        }
        rvWorks.post(() -> {
            if (rvWorks == null) {
                isRestoringCache = false;
                return;
            }
            LinearLayoutManager lm = (LinearLayoutManager) rvWorks.getLayoutManager();
            if (lm == null) {
                isRestoringCache = false;
                return;
            }

            int anchorPos = position.getFirstVisibleItemPosition();
            int anchorOffset = position.getFirstVisibleItemTopOffset();
            int headerOffset = (workAdapter != null && workAdapter.getHeaderView() != null) ? 1 : 0;

            if (anchorPos < 0) {
                lm.scrollToPositionWithOffset(0, -position.getScrollY());
            } else {
                int targetAdapterPos = anchorPos + headerOffset;
                lm.scrollToPositionWithOffset(targetAdapterPos, -anchorOffset);
            }

            rvWorks.post(() -> isRestoringCache = false);
        });
    }

    /**
     * 当列表视图高度变化（如开关翻译插入/隐藏译文、卡片展开）或页面滑动时，
     * 及时同步更新当前记住的屏幕位置。支持高频调用，采用高效微秒级整数运算与防抖写入。
     */
    public void updateScrollPosition() {
        if (isRestoringCache || pendingRestorePosition != null) {
            return;
        }
        if (rootView == null || rootView.getVisibility() != View.VISIBLE) {
            return;
        }
        if (workAdapter == null || workAdapter.getWorksCount() == 0 || filterParams.isDefault()) {
            return;
        }
        Ao3ScrollPosition position = captureCurrentScrollPosition();
        if (storageService != null) {
            storageService.updateAo3ScrollPosition(position);
        }
    }

    /**
     * 提供给外部在视图高度变化（例如译文插入/隐藏）时调用的高频更新入口
     */
    public void onWorkViewHeightChanged() {
        updateScrollPosition();
    }

    /**
     * 捕获锚点模型，用于在可能改变视图高度的操作前记录基准
     */
    public Ao3ScrollPosition captureAnchor() {
        return captureCurrentScrollPosition();
    }

    /**
     * 配合 captureAnchor()，在卡片高度变化后维持当前视口位置静止，并更新记忆位置
     */
    public void restoreAnchorAndSync(@Nullable Ao3ScrollPosition anchor) {
        if (anchor != null) {
            restoreScrollPosition(anchor);
            if (rvWorks != null) {
                rvWorks.post(this::updateScrollPosition);
            }
        }
    }

    public void onDestroy() {
        if (context != null) {
            GlossaryManager.getInstance(context).removeListener(glossaryChangeListener);
            ShelfManager.getInstance(context).removeListener(shelfChangeListener);
        }
        if (settingManager != null && settingsChangeListener != null) {
            settingManager.unregisterListener(settingsChangeListener);
        }
        if (filterLayoutStore != null && filterLayoutChangeListener != null) {
            filterLayoutStore.removeListener(filterLayoutChangeListener);
        }
        if (translationController != null) {
            translationController.detach();
        }
        if (activeHistoryDialog != null && activeHistoryDialog.isShowing()) {
            activeHistoryDialog.dismiss();
        }
        if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
            activeFilterDialog.dismiss();
        }
        if (filterHistoryQueue != null) {
            filterHistoryQueue.flushSaveToDisk();
        }
        if (filterFavoriteStore != null) {
            filterFavoriteStore.flushSaveToDisk();
        }
        flushBrowseCacheState();
    }

    private void hideKeyboard() {
        if (context instanceof Activity) {
            Activity act = (Activity) context;
            View view = act.getCurrentFocus();
            if (view != null) {
                InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }

    private void showToast(String msg) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
    }
}
