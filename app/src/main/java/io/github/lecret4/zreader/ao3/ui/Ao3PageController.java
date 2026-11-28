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
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkUpdatePayload;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3FilterPillState;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.settings.SettingManager;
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
import java.util.Collections;
import java.util.HashMap;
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

    private static final String TAG = "Ao3PageController";

    private final Context context;
    private final View rootView;
    private final Ao3DataManager dataManager;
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
    private final SettingManager.OnSettingsChangeListener settingsChangeListener;
    private ThemePalette currentPalette;

    // 联想控制：点击选择后不再显示，直到用户在键盘上真正新增或删除字符
    private String lastAppliedSuggestionText = "";
    // 搜索联想输入防抖控制 (350ms，避免高频打字触发 Cloudflare 防刷机制)
    private final Handler searchDebounceHandler = new Handler(Looper.getMainLooper());
    private Runnable searchDebounceRunnable;
    private static final long SEARCH_DEBOUNCE_MS = 350L;

    // UI 组件
    private View headerView;
    private View footerView;
    private View topSearchArea;
    private LinearLayout searchCapsuleBox;
    private ImageView ivSearchIcon;
    private Ao3SearchEditText etSearch;
    private ImageView ivSearchClear;
    private View btnFilter;
    private ImageView ivFilterIcon;
    private View btnTranslate;
    private ImageView ivTranslateIcon;
    private View layoutSearchMetaBar;
    private TextView tvMetaPageSummary;
    private TextView tvMetaTotalCount;
    private TagFlowLayout flowActivePills;
    private TextView btnApplyNewFilter;
    private View dividerActiveFilters;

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
    private boolean isSyncingKeyword = false;

    // 标记当前是否正在从缓存恢复数据中，避免恢复过程触发的初始布局或 scrollTo 覆盖缓存的滚动位置
    private boolean isRestoringCache = false;
    private Ao3ScrollPosition pendingRestorePosition = null;
    private final GlossaryManager.OnGlossaryChangeListener glossaryChangeListener;
    private final ShelfManager.OnShelfChangeListener shelfChangeListener;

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
        AppServices.init(context);
        this.storageService = io.github.lecret4.zreader.storage.StorageManager.getInstance(context);
        this.settingManager = SettingManager.getInstance(context);
        this.isTranslationEnabled = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
        this.lastWorkInfoTransFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
        this.settingsChangeListener = changedCtx -> {
            if (this.settingManager == null || (!changedCtx.isGlobal() && !changedCtx.isWorkInfo())) return;
            boolean enabled = Boolean.TRUE.equals(this.settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
            String newFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(this.settingManager);
            boolean configChanged = !newFingerprint.equals(this.lastWorkInfoTransFingerprint);
            if (configChanged) {
                this.lastWorkInfoTransFingerprint = newFingerprint;
                TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
            }
            Runnable applyUiUpdate = () -> {
                if (this.isTranslationEnabled != enabled) {
                    if (configChanged && translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                    applyTranslationEnabledState(enabled);
                } else if (configChanged && translationController != null) {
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
        lastAppliedSuggestionText = "";

        initViews();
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
        rvWorks = rootView.findViewById(R.id.rv_ao3_works);
        rvWorks.setLayoutManager(new LinearLayoutManager(context));
        headerView = LayoutInflater.from(context).inflate(R.layout.layout_ao3_header, rvWorks, false);
        footerView = LayoutInflater.from(context).inflate(R.layout.layout_ao3_footer, rvWorks, false);

        topSearchArea = headerView.findViewById(R.id.top_scroll_header_area);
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
        btnApplyNewFilter = headerView.findViewById(R.id.btn_ao3_apply_new_filter);
        if (btnApplyNewFilter != null) {
            TouchEffectHelper.attach(btnApplyNewFilter, TouchEffectHelper.SCALE_TILE, 1.0f,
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
                    v -> {
                        hideKeyboard();
                        hideAutocomplete();
                        String input = etSearch != null && etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                        if (!input.isEmpty()) {
                            filterParams.setKeyword(input);
                            etSearch.setText("");
                            updateMetaAndActivePills();
                        }
                        performNewSearch(1, UiText.res(R.string.ao3_progress_applying_filters));
                    });
        }
        dividerActiveFilters = headerView.findViewById(R.id.divider_active_filters);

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

    private void setupSearchInput() {
        Ao3RealApiService.setOnClearanceRefreshedListener(() -> {
            searchDebounceHandler.post(() -> {
                String term = etSearch != null ? etSearch.getText().toString().trim() : "";
                if (term.length() >= 2) {
                    triggerAutocomplete(term);
                }
            });
        });
        if (etSearch != null) {
            etSearch.setText("");
        }
        ivSearchClear.setVisibility((etSearch != null && etSearch.getText().length() > 0) ? View.VISIBLE : View.GONE);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                ivSearchClear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);

                if (searchDebounceRunnable != null) {
                    searchDebounceHandler.removeCallbacks(searchDebounceRunnable);
                }

                String term = s.toString().trim();
                if (term.length() >= 2 && !term.equals(lastAppliedSuggestionText)) {
                    searchDebounceRunnable = () -> triggerAutocomplete(term);
                    searchDebounceHandler.postDelayed(searchDebounceRunnable, SEARCH_DEBOUNCE_MS);
                } else {
                    hideAutocomplete();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        ivSearchClear.setOnClickListener(v -> {
            if (searchDebounceRunnable != null) {
                searchDebounceHandler.removeCallbacks(searchDebounceRunnable);
            }
            lastAppliedSuggestionText = "";
            etSearch.setText("");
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
                etSearch.setText("");
                updateMetaAndActivePills();
                performNewSearch(1, UiText.res(R.string.ao3_progress_loading_page, 1));
                return true;
            }
            return false;
        });

        // 联想浮层配置：点击联想直接置入“当前已生效筛选: ”中，删除搜索栏内部整体效果并清空搜索栏
        autocompleteAdapter = new Ao3AutocompleteAdapter(context);
        rvAutocompleteList.setLayoutManager(new LinearLayoutManager(context));
        rvAutocompleteList.setAdapter(autocompleteAdapter);
        autocompleteAdapter.setClickListener(suggestion -> {
            lastAppliedSuggestionText = "";
            String type = suggestion.getType();
            String text = suggestion.getText();
            if ("relationship".equalsIgnoreCase(type)) {
                filterParams.addRelationship(text);
                if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
                    activeFilterDialog.setRelationship(text);
                }
            } else if ("fandom".equalsIgnoreCase(type)) {
                filterParams.addFandom(text);
            } else if ("freeform".equalsIgnoreCase(type)) {
                filterParams.addAdditionalTag(text);
            } else {
                // 角色或默认类别
                filterParams.addCharacter(text);
                if (activeFilterDialog != null && activeFilterDialog.isShowing()) {
                    activeFilterDialog.setCharacter(text);
                }
            }

            etSearch.setText("");
            hideAutocomplete();
            hideKeyboard();
            updateMetaAndActivePills();
            showToast(context.getString(R.string.ao3_toast_filter_added, text));
        });

        btnCloseAutocomplete.setOnClickListener(v -> hideAutocomplete());
    }

    private void setupWorksRecycler() {
        workAdapter = new Ao3WorkAdapter(context);
        workAdapter.setHeaderView(headerView);
        workAdapter.setFooterView(footerView);
        workAdapter.setActionListener(this);
        workAdapter.setTranslationEnabled(isTranslationEnabled);
        rvWorks.setLayoutManager(new LinearLayoutManager(context));
        rvWorks.setItemAnimator(null);
        rvWorks.setAdapter(workAdapter);

        translationController = new Ao3WorkTranslationController(context, rvWorks, workAdapter);
        translationController.attach();
        translationController.setTranslationEnabled(isTranslationEnabled);

        // 监听视图高度变化（立即无延迟修正滚动锚点）
        rvWorks.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top != oldBottom - oldTop) {
                updateScrollPosition();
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
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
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
                int topOffset = (firstChild != null) ? firstChild.getTop() : 0;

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

                long now = android.os.SystemClock.uptimeMillis();

                // 2. 滑动时引入 100ms 节流更新屏幕记忆位置，消除频繁测量开销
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
        int previousPage = this.currentPage;
        this.currentPage = page;
        final Ao3FilterParams requestSnapshot = queryParams.clone();

        // 在没有应用任何筛选时，不再显示任何作品 (空页面)
        if (requestSnapshot.isDefault()) {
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
            if (btnBackToTop != null) {
                isBackToTopVisible = false;
                btnBackToTop.setVisibility(View.GONE);
            }
            if (storageService != null) {
                storageService.clearAo3Cache();
            }
            return;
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

                rvWorks.post(() -> {
                    rvWorks.scrollToPosition(0);
                    if (isTranslationEnabled) {
                        checkAndEnqueueVisibleWorks();
                    }
                });

                // 成功检索或翻页后，本地缓存该组筛选器与当前一页作品，初始位置置顶
                saveCurrentCache(result.getWorks(), Ao3ScrollPosition.top());

                pageMission.end(
                        UiText.res(R.string.ao3_progress_page_loaded, page),
                        UiText.res(R.string.ao3_progress_page_loaded_badge)
                );
            }

            @Override
            public void onError(Throwable error) {
                if (!pageMission.isError()) {
                    pageMission.error(
                            UiText.res(R.string.ao3_progress_page_load_failed, page),
                            (error != null && error.getMessage() != null)
                                    ? UiText.raw(error.getMessage())
                                    : UiText.res(R.string.ao3_err_load_failed)
                    );
                }
                updateFilterSyncStatus();
            }
        });
    }

    private void updateMetaAndActivePills() {
        pillState.syncWithParams(filterParams);
        List<Ao3FilterPillState.Entry> entries = pillState.getEntries();
        flowActivePills.removeAllViews();
        if (entries.isEmpty()) {
            if (layoutSearchMetaBar != null) layoutSearchMetaBar.setVisibility(View.GONE);
            flowActivePills.setVisibility(View.GONE);
            updateFilterSyncStatus();
            return;
        }

        if (layoutSearchMetaBar != null) layoutSearchMetaBar.setVisibility(View.VISIBLE);
        tvMetaPageSummary.setText(R.string.ao3_active_filters_label);
        if (tvMetaTotalCount != null) tvMetaTotalCount.setVisibility(View.GONE);
        flowActivePills.setVisibility(View.VISIBLE);

        float density = context.getResources().getDisplayMetrics().density;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();

        for (Ao3FilterPillState.Entry entry : entries) {
            flowActivePills.addView(createFilterPillView(entry, palette, density));
        }
        updateFilterSyncStatus();
    }

    private View createFilterPillView(@NonNull Ao3FilterPillState.Entry entry,
                                      @NonNull ThemePalette palette,
                                      float density) {
        Ao3FilterParams.ActivePill pill = entry.getPill();
        boolean isEnabled = entry.isEnabled();

        LinearLayout pillLayout = new LinearLayout(context);
        pillLayout.setOrientation(LinearLayout.HORIZONTAL);
        pillLayout.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int padH = (int) (10 * density);
        int padV = (int) (4 * density);
        pillLayout.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12 * density);
        int strokeWidth = Math.max(1, Math.round(1.0f * density));
        if (isEnabled) {
            bg.setColor(palette.surfaceBg);
            bg.setStroke(strokeWidth, palette.divider);
            pillLayout.setAlpha(1.0f);
        } else {
            // 与“搜索相关”隐藏部件保持一致：半透明置灰 + 虚线占位，保持点击可达性以快速恢复
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(strokeWidth, palette.divider, 4.0f * density, 3.0f * density);
            pillLayout.setAlpha(0.38f);
        }
        pillLayout.setBackground(bg);

        TextView tv = new TextView(context);
        tv.setText(pill.getDisplayText().resolve(context));
        tv.setTextSize(11.5f);
        tv.setTextColor(isEnabled ? palette.primaryText : palette.textSecondary);
        pillLayout.addView(tv);

        TextView tvRemove = new TextView(context);
        tvRemove.setText("  ×");
        tvRemove.setTextSize(12f);
        tvRemove.setTypeface(null, Typeface.BOLD);
        tvRemove.setTextColor(isEnabled ? palette.textSecondary : palette.textMuted);
        pillLayout.addView(tvRemove);

        pillLayout.setOnClickListener(v -> toggleActivePill(entry));
        return pillLayout;
    }

    private void updateFilterSyncStatus() {
        boolean outOfSync = !filterParams.equals(appliedFilterParams);
        if (btnApplyNewFilter != null) {
            btnApplyNewFilter.setVisibility(outOfSync ? View.VISIBLE : View.GONE);
        }
        if (dividerActiveFilters != null) {
            boolean hasPills = flowActivePills != null && flowActivePills.getVisibility() == View.VISIBLE && flowActivePills.getChildCount() > 0;
            dividerActiveFilters.setVisibility((outOfSync || hasPills) ? View.VISIBLE : View.GONE);
        }
    }

    private void toggleActivePill(@NonNull Ao3FilterPillState.Entry entry) {
        boolean nowEnabled = pillState.toggle(entry, filterParams);
        if (!nowEnabled && entry.getPill().getType() == Ao3FilterParams.ActivePill.Type.KEYWORD) {
            lastAppliedSuggestionText = "";
        }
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
        TextView btn = new TextView(context);
        btn.setText(String.valueOf(pageNum));
        btn.setTextSize(12f);
        btn.setGravity(android.view.Gravity.CENTER);
        int sizePx = (int) (32 * density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
        lp.setMargins((int) (2 * density), 0, (int) (2 * density), 0);
        btn.setLayoutParams(lp);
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
        TextView ellipsis = new TextView(context);
        ellipsis.setText("…");
        ellipsis.setTextSize(12f);
        ellipsis.setTextColor(palette.textMuted);
        ellipsis.setPadding((int) (4 * density), 0, (int) (4 * density), 0);
        return ellipsis;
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

    private void triggerAutocomplete(String query) {
        if (query.trim().isEmpty()) {
            hideAutocomplete();
            return;
        }
        dataManager.getSuggestions(query, "all", new Ao3ApiService.Callback<List<Ao3Suggestion>>() {
            @Override
            public void onSuccess(List<Ao3Suggestion> result) {
                // 校验返回时当前输入框手打词是否仍与发起时一致，防止异步乱序
                String currentTerm = etSearch != null ? etSearch.getText().toString().trim() : "";
                if (!query.equalsIgnoreCase(currentTerm)) {
                    return;
                }
                if (result == null || result.isEmpty()) {
                    hideAutocomplete();
                    return;
                }

                List<Ao3Suggestion> filtered = new java.util.ArrayList<>();
                for (Ao3Suggestion s : result) {
                    if (s != null && s.getText() != null) {
                        String text = s.getText().trim();
                        if (!filterParams.getCharacters().contains(text)
                                && !filterParams.getRelationships().contains(text)
                                && !filterParams.getFandoms().contains(text)
                                && !filterParams.getAdditionalTagsSet().contains(text)) {
                            filtered.add(s);
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    hideAutocomplete();
                } else {
                    autocompleteAdapter.setSuggestions(filtered, query);
                    cardAutocomplete.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onError(Throwable error) {
                hideAutocomplete();
            }
        });
    }

    private void hideAutocomplete() {
        if (cardAutocomplete != null) {
            cardAutocomplete.setVisibility(View.GONE);
        }
    }

    private void openFilterDrawer() {
        hideAutocomplete();
        hideKeyboard();
        syncSearchTokensToFilters();
        if (etSearch != null) {
            etSearch.setText("");
        }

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
                filterParams.copyFrom(newParams);
                lastAppliedSuggestionText = "";
                if (etSearch != null) {
                    etSearch.setText("");
                }
                updateMetaAndActivePills();
                performNewSearch(1);
                showToast(context.getString(R.string.ao3_toast_filters_applied));
            }
        });
        dialog.show();
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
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

        // 5.1 应用新的筛选按钮换色
        if (btnApplyNewFilter != null) {
            GradientDrawable newFilterBtnBg = new GradientDrawable();
            newFilterBtnBg.setColor(palette.accent);
            newFilterBtnBg.setCornerRadius(8 * density);
            btnApplyNewFilter.setBackground(newFilterBtnBg);
            btnApplyNewFilter.setTextColor(Color.WHITE);
        }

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

        // 10. 回到顶部悬浮快捷按键换色
        if (btnBackToTop != null) {
            btnBackToTop.setCardBackgroundColor(palette.cardBg);
            btnBackToTop.setStrokeColor(palette.divider);
        }
        if (ivBackToTop != null) {
            ivBackToTop.setColorFilter(palette.accent);
        }

        if (etSearch != null) {
            etSearch.applyTheme(palette);
        }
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
        String currentFp = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
        if (!currentFp.equals(lastWorkInfoTransFingerprint)) {
            lastWorkInfoTransFingerprint = currentFp;
            TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
            if (translationController != null) {
                boolean canEnqueue = enabled && rootView != null && rootView.getVisibility() == View.VISIBLE;
                translationController.resetLoadedWorkTranslations(canEnqueue);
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
        try {
            if (dataManager != null) {
                dataManager.initFromColdCache(cache);
            }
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
            lastAppliedSuggestionText = "";
            if (etSearch != null) {
                etSearch.setText("");
            }
            hideAutocomplete();
            if (ivSearchClear != null) {
                ivSearchClear.setVisibility(View.GONE);
            }
            updateMetaAndActivePills();
            updatePaginationViews();

            // 5. 渲染缓存的作品列表 (严禁试图发起网络请求，但需实时对齐当前书架在架状态)
            List<Ao3WorkItem> cachedWorks = cache.getWorks();
            syncInShelfStatus(cachedWorks);
            workAdapter.setSearchKeyword(filterParams.getKeyword());
            workAdapter.setWorks(cachedWorks);

            // 6. 恢复屏幕滑动位置 (预先同步注入 LayoutManager 的 mPendingScrollPosition，确保首帧直达锚点零闪烁)
            pendingRestorePosition = cache.getScrollPosition();
            applyPendingScrollRestore();
            if (isTranslationEnabled && rvWorks != null) {
                rvWorks.post(this::checkAndEnqueueVisibleWorks);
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
        int childTop = (child != null) ? child.getTop() : 0;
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

    public void onTabSelected() {
        if (pendingRestorePosition != null) {
            applyPendingScrollRestore();
        }
        syncInShelfStatusInternal(false);
        if (workAdapter != null) {
            workAdapter.notifyDataSetChanged();
        }
        triggerVisibleTranslationCheck();
    }

    public void onTabUnselected() {
        if (pendingRestorePosition == null && !filterParams.isDefault() && workAdapter != null && workAdapter.getItemCount() > 0) {
            Ao3ScrollPosition pos = captureCurrentScrollPosition();
            if (storageService != null) {
                storageService.updateAo3ScrollPosition(pos);
                storageService.flushAo3Cache();
            }
        }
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

        // 首帧排版完成后解除恢复期防抖保护
        rvWorks.post(() -> {
            pendingRestorePosition = null;
            isRestoringCache = false;
        });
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
        if (workAdapter == null || workAdapter.getItemCount() == 0 || filterParams.isDefault()) {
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
        if (translationController != null) {
            translationController.detach();
        }
        if (pendingRestorePosition != null) {
            return;
        }
        if (rootView != null && rootView.getVisibility() == View.VISIBLE) {
            if (!filterParams.isDefault() && workAdapter != null && workAdapter.getItemCount() > 0) {
                Ao3ScrollPosition pos = captureCurrentScrollPosition();
                if (storageService != null) {
                    storageService.updateAo3ScrollPosition(pos);
                    if (storageService instanceof io.github.lecret4.zreader.storage.StorageManager) {
                        ((io.github.lecret4.zreader.storage.StorageManager) storageService).flushAo3Cache();
                    }
                }
            }
        }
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
