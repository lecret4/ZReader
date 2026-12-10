package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.animation.PathInterpolatorCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3AutocompleteEngine;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3FilterLayoutStore;
import io.github.lecret4.zreader.ao3.model.Ao3FilterFieldId;
import io.github.lecret4.zreader.ao3.model.Ao3FilterLayoutConfig;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3FilterRangeHelper;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AO3 全能筛选器抽屉 (Ao3FilterBottomSheetDialog)
 * 支持左右滑动或顶栏「包含 | 排除」滑块切换页面，并支持抽屉布局与预设编辑模式：
 * - 正常模式：按自定义顺序展示常用条件与底部可折叠「不常用筛选条件组」，隐藏已隐藏的条件；
 * - 编辑模式：支持长按弹窗隐藏/移入不常用组、拖拽重排与跨区拖入、自由输入框显隐切换、以及新增/修改/删除快捷预设。
 */
public class Ao3FilterBottomSheetDialog extends BottomSheetDialog implements Themable {

    public interface OnFilterApplyListener {
        void onApply(Ao3FilterParams params);
    }

    public interface OnKeywordChangeListener {
        void onKeywordChanged(String keyword);
    }

    private static final int TAB_INCLUDE = 0;
    private static final int TAB_EXCLUDE = 1;
    private static final long DEBOUNCE_MS = 300L;

    private final Ao3FilterParams params;
    private final Ao3AutocompleteEngine.Session autocompleteSession;
    private final Ao3FilterLayoutStore layoutStore;

    private OnFilterApplyListener applyListener;
    private OnKeywordChangeListener keywordChangeListener;
    private boolean isSyncingKeyword = false;
    private ThemePalette currentPalette;
    private int activeTab = TAB_INCLUDE;

    // 布局与编辑状态
    @NonNull
    private Ao3FilterLayoutConfig activeLayoutConfig;
    @Nullable
    private Ao3FilterLayoutConfig editDraftConfig;
    private boolean isEditMode = false;

    // Header, Pager & Footer Views
    private View drawerRoot;
    private View bottomSheetInternal;
    @Nullable
    private BottomSheetBehavior<?> bottomSheetBehavior;
    private View drawerHeaderContainer;
    private View drawerHandleBar;
    private View layoutTabToggle;
    private View viewTabThumb;
    private TextView btnTabInclude;
    private TextView btnTabExclude;
    private int tabToggleWidthPx = 0;
    private TextView btnDrawerResetLayout;
    private TextView btnDrawerEdit;
    private TextView btnDrawerReset;
    private View dividerHeader;
    private ViewPager2 vpFilterPages;
    private View drawerFooter;
    private TextView btnApplyFilter;
    private TextView tvEditModeHint;

    private RecyclerView rvIncludePage;
    private RecyclerView rvExcludePage;
    private Ao3FilterPageAdapter includePageAdapter;
    private Ao3FilterPageAdapter excludePageAdapter;

    // 长按操作浮窗
    @Nullable
    private PopupWindow floatingActionPopup;
    @Nullable
    private Ao3FilterPageAdapter activeFloatingAdapter;
    @Nullable
    private Ao3FilterPageAdapter.FieldViewHolder activeFloatingHolder;
    private boolean consumeOutsidePopupTouch = false;

    private final OnBackPressedCallback editBackCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            if (!isEditMode) {
                return;
            }
            if (floatingActionPopup != null && floatingActionPopup.isShowing()) {
                dismissFloatingActions();
                return;
            }
            attemptExitEditMode();
        }
    };

    // ==================== 包含页工作状态 ====================
    private String includeKeyword = "";
    private String includeTitle = "";
    private String includeCreator = "";
    private String includeDateRule = "";
    private boolean includeCustomDateExpanded = false;
    private Ao3FilterRangeHelper.DateUnit includeDateUnit = Ao3FilterRangeHelper.DateUnit.DAYS;
    private Ao3FilterParams.CompletionFilter selectedCompletion = Ao3FilterParams.CompletionFilter.ALL;
    private Ao3FilterParams.CrossoverFilter selectedCrossover = Ao3FilterParams.CrossoverFilter.ALL;
    private Ao3FilterParams.SingleChapterFilter selectedSingleChapter = Ao3FilterParams.SingleChapterFilter.ALL;
    private String includeWordsRule = "";
    private String includeHitsRule = "";
    private String includeKudosRule = "";
    private String includeCommentsRule = "";
    private String includeBookmarksRule = "";
    private Ao3FilterParams.LanguageFilterMode selectedLanguageMode = Ao3FilterParams.LanguageFilterMode.ALL;
    private String includeCustomLanguage = "";
    private boolean includeCustomLanguageBoxOpen = false;
    private final Set<String> selectedFandoms = new LinkedHashSet<>();
    @Nullable
    private Ao3Rating selectedRating = null;
    private final Set<Ao3Warning> selectedWarnings = new HashSet<>();
    private final Set<String> selectedCategories = new HashSet<>();
    private final Set<String> selectedCharacters = new LinkedHashSet<>();
    private final Set<String> selectedRelationships = new LinkedHashSet<>();
    private final Set<String> selectedAdditionalTags = new LinkedHashSet<>();
    private Ao3FilterParams.SortOrder selectedSort = Ao3FilterParams.SortOrder.DATE_UPDATED;
    private Ao3FilterParams.SortDirection selectedSortDirection = Ao3FilterParams.SortDirection.DESC;

    // ==================== 排除页工作状态 ====================
    private String excludeKeyword = "";
    private String excludeTitle = "";
    private String excludeCreator = "";
    private Ao3FilterParams.LanguageFilterMode excludedLanguageMode = Ao3FilterParams.LanguageFilterMode.ALL;
    private String excludeCustomLanguage = "";
    private boolean excludeCustomLanguageBoxOpen = false;
    private final Set<String> excludedFandoms = new LinkedHashSet<>();
    private final Set<Ao3Rating> excludedRatings = new HashSet<>();
    private final Set<Ao3Warning> excludedWarnings = new HashSet<>();
    private final Set<String> excludedCategories = new HashSet<>();
    private final Set<String> excludedCharacters = new LinkedHashSet<>();
    private final Set<String> excludedRelationships = new LinkedHashSet<>();
    private final Set<String> excludedAdditionalTags = new LinkedHashSet<>();

    public Ao3FilterBottomSheetDialog(@NonNull Context context,
                                      @NonNull Ao3FilterParams initialParams,
                                      ThemePalette palette) {
        super(context);
        this.params = initialParams.clone();
        this.currentPalette = palette;
        this.autocompleteSession = Ao3DataManager.getInstance(context)
                .getAutocompleteEngine()
                .createSession(DEBOUNCE_MS);
        this.layoutStore = Ao3FilterLayoutStore.getInstance(context);
        this.activeLayoutConfig = layoutStore.getConfig();

        syncWorkingStateFromParams();
    }

    private void syncWorkingStateFromParams() {
        this.includeKeyword = params.getKeyword();
        this.includeTitle = params.getTitle();
        this.includeCreator = params.getCreator();
        this.includeDateRule = params.getDate();
        this.includeCustomDateExpanded = shouldOpenCustomDateOnBind(this.includeDateRule);
        this.includeDateUnit = this.includeCustomDateExpanded
                ? Ao3FilterRangeHelper.parseDateRule(this.includeDateRule).unit
                : Ao3FilterRangeHelper.DateUnit.DAYS;

        this.selectedCompletion = params.getCompletion();
        this.selectedCrossover = params.getCrossover();
        this.selectedSingleChapter = params.getSingleChapter();
        this.includeWordsRule = params.getWordRule();
        this.includeHitsRule = params.getHits();
        this.includeKudosRule = params.getKudos();
        this.includeCommentsRule = params.getComments();
        this.includeBookmarksRule = params.getBookmarks();

        this.selectedLanguageMode = params.getLanguageMode();
        this.includeCustomLanguage = params.getCustomLanguage();
        this.includeCustomLanguageBoxOpen = shouldOpenCustomLanguageOnBind(
                false, this.selectedLanguageMode, this.includeCustomLanguage);

        this.selectedFandoms.clear();
        this.selectedFandoms.addAll(params.getFandoms());
        this.selectedRating = params.getRating();
        this.selectedWarnings.clear();
        this.selectedWarnings.addAll(params.getWarnings());
        this.selectedCategories.clear();
        this.selectedCategories.addAll(params.getCategories());
        this.selectedCharacters.clear();
        this.selectedCharacters.addAll(params.getCharacters());
        this.selectedRelationships.clear();
        this.selectedRelationships.addAll(params.getRelationships());
        this.selectedAdditionalTags.clear();
        this.selectedAdditionalTags.addAll(params.getAdditionalTagsSet());
        this.selectedSort = params.getSortOrder();
        this.selectedSortDirection = params.getSortDirection();

        this.excludeKeyword = params.getExcludedKeyword();
        this.excludeTitle = params.getExcludedTitle();
        this.excludeCreator = params.getExcludedCreator();
        this.excludedLanguageMode = params.getExcludedLanguageMode();
        this.excludeCustomLanguage = params.getExcludedCustomLanguage();
        this.excludeCustomLanguageBoxOpen = shouldOpenCustomLanguageOnBind(
                true, this.excludedLanguageMode, this.excludeCustomLanguage);

        this.excludedFandoms.clear();
        this.excludedFandoms.addAll(params.getExcludedFandoms());
        this.excludedRatings.clear();
        this.excludedRatings.addAll(params.getExcludedRatings());
        this.excludedWarnings.clear();
        this.excludedWarnings.addAll(params.getExcludedWarnings());
        this.excludedCategories.clear();
        this.excludedCategories.addAll(params.getExcludedCategories());
        this.excludedCharacters.clear();
        this.excludedCharacters.addAll(params.getExcludedCharacters());
        this.excludedRelationships.clear();
        this.excludedRelationships.addAll(params.getExcludedRelationships());
        this.excludedAdditionalTags.clear();
        this.excludedAdditionalTags.addAll(params.getExcludedAdditionalTagsSet());
    }

    private boolean shouldOpenCustomDateOnBind(@NonNull String dateRule) {
        Ao3FilterLayoutConfig.FieldConfig fc = activeLayoutConfig.getIncludePage().getFieldConfig(Ao3FilterFieldId.DATE);
        if (fc != null && fc.getPresets().isEmpty()) {
            return true;
        }
        String normalized = Ao3FilterRangeHelper.normalizeDateRule(dateRule);
        if (normalized.isEmpty()) {
            return false;
        }
        if (fc != null) {
            for (Ao3FilterLayoutConfig.PresetOption opt : fc.getPresets()) {
                String optNorm = Ao3FilterRangeHelper.normalizeDateRule(opt.getPrimaryValue());
                if (!optNorm.isEmpty() && optNorm.equalsIgnoreCase(normalized)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean shouldOpenCustomLanguageOnBind(boolean excludePage,
                                                   @NonNull Ao3FilterParams.LanguageFilterMode mode,
                                                   @NonNull String customCode) {
        Ao3FilterLayoutConfig.FieldConfig fc = activeLayoutConfig.getPage(excludePage)
                .getFieldConfig(Ao3FilterFieldId.LANGUAGE);
        if (fc != null && fc.getPresets().isEmpty()) {
            return true;
        }
        if (mode != Ao3FilterParams.LanguageFilterMode.CUSTOM) {
            return false;
        }
        String trimmed = customCode.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        if (fc != null) {
            for (Ao3FilterLayoutConfig.PresetOption opt : fc.getPresets()) {
                if (trimmed.equalsIgnoreCase(opt.getPrimaryValue().trim())) {
                    return false;
                }
            }
        }
        return true;
    }

    public void setOnFilterApplyListener(OnFilterApplyListener listener) {
        this.applyListener = listener;
    }

    public void setOnKeywordChangeListener(OnKeywordChangeListener listener) {
        this.keywordChangeListener = listener;
    }

    public void setKeyword(String keyword) {
        String safe = keyword != null ? keyword : "";
        isSyncingKeyword = true;
        try {
            this.includeKeyword = safe.trim();
            params.setKeyword(safe);
            if (includePageAdapter != null) {
                includePageAdapter.syncKeywordFieldIfBound(safe);
            }
        } finally {
            isSyncingKeyword = false;
        }
    }

    public String getKeyword() {
        return includeKeyword;
    }

    public void setCharacter(String character) {
        selectedCharacters.clear();
        if (character != null && !character.trim().isEmpty()) {
            selectedCharacters.add(character.trim());
        }
        params.setCharacter(character);
        if (includePageAdapter != null && !isEditMode) {
            includePageAdapter.notifyDataSetChanged();
        }
    }

    public void setRelationship(String relationship) {
        selectedRelationships.clear();
        if (relationship != null && !relationship.trim().isEmpty()) {
            selectedRelationships.add(relationship.trim());
        }
        params.setRelationship(relationship);
        if (includePageAdapter != null && !isEditMode) {
            includePageAdapter.notifyDataSetChanged();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_ao3_filter);
        getOnBackPressedDispatcher().addCallback(this, editBackCallback);

        initViews();
        applyTheme(resolveActivePalette());
        clearEditTextFocus();

        bottomSheetInternal = (View) drawerRoot.getParent();
        if (bottomSheetInternal != null) {
            bottomSheetInternal.setBackgroundColor(Color.TRANSPARENT);
            bottomSheetBehavior = BottomSheetBehavior.from(bottomSheetInternal);
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            bottomSheetBehavior.setSkipCollapsed(true);
            int screenHeight = getContext().getResources().getDisplayMetrics().heightPixels;
            int maxAllowedHeight = (int) (screenHeight * 0.90f);
            ViewGroup.LayoutParams lp = bottomSheetInternal.getLayoutParams();
            try {
                if (lp != null) {
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    bottomSheetInternal.setLayoutParams(lp);
                }
                bottomSheetBehavior.setMaxHeight(maxAllowedHeight);
            } catch (Throwable t) {
                if (lp != null) {
                    lp.height = maxAllowedHeight;
                    bottomSheetInternal.setLayoutParams(lp);
                }
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        applyDialogNavigationBar(resolveActivePalette());
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(getContext(), getWindow());
    }

    @Override
    protected void onStop() {
        dismissFloatingActions();
        autocompleteSession.cancel();
        super.onStop();
    }

    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent ev) {
        if (floatingActionPopup != null && floatingActionPopup.isShowing()) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                boolean hitHeader = isPointInsideView(drawerHeaderContainer, ev.getRawX(), ev.getRawY());
                dismissFloatingActions();
                if (!hitHeader) {
                    consumeOutsidePopupTouch = true;
                    return true;
                }
            }
        }
        if (consumeOutsidePopupTouch) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                consumeOutsidePopupTouch = false;
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private static boolean isPointInsideView(@Nullable View view, float rawX, float rawY) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + view.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + view.getHeight();
    }

    @NonNull
    private ThemePalette resolveActivePalette() {
        if (currentPalette != null) return currentPalette;
        return ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
    }

    private void applyDialogNavigationBar(@NonNull ThemePalette palette) {
        ThemeBinder.applyDialogSystemBars(getWindow(), palette.navBarBg);
    }

    private void initViews() {
        drawerRoot = findViewById(R.id.drawer_root);
        drawerHeaderContainer = findViewById(R.id.drawer_header_container);
        drawerHandleBar = findViewById(R.id.drawer_handle_bar);
        layoutTabToggle = findViewById(R.id.layout_filter_tab_toggle);
        viewTabThumb = findViewById(R.id.view_filter_tab_thumb);
        btnTabInclude = findViewById(R.id.btn_filter_tab_include);
        btnTabExclude = findViewById(R.id.btn_filter_tab_exclude);
        applyDynamicTabToggleWidths();

        btnDrawerResetLayout = findViewById(R.id.btn_drawer_reset_layout);
        btnDrawerEdit = findViewById(R.id.btn_drawer_edit);
        btnDrawerReset = findViewById(R.id.btn_drawer_reset);
        dividerHeader = findViewById(R.id.divider_drawer_header);
        vpFilterPages = findViewById(R.id.vp_filter_pages);
        drawerFooter = findViewById(R.id.drawer_footer);
        btnApplyFilter = findViewById(R.id.btn_apply_filter);
        tvEditModeHint = findViewById(R.id.tv_edit_mode_hint);

        LayoutInflater inflater = LayoutInflater.from(getContext());
        rvIncludePage = (RecyclerView) inflater.inflate(R.layout.page_ao3_filter_list, vpFilterPages, false);
        rvExcludePage = (RecyclerView) inflater.inflate(R.layout.page_ao3_filter_list, vpFilterPages, false);
        rvIncludePage.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rvExcludePage.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        PageHostImpl pageHost = new PageHostImpl();
        includePageAdapter = new Ao3FilterPageAdapter(getContext(), false, pageHost);
        excludePageAdapter = new Ao3FilterPageAdapter(getContext(), true, pageHost);
        includePageAdapter.attachToRecyclerView(rvIncludePage);
        excludePageAdapter.attachToRecyclerView(rvExcludePage);
        includePageAdapter.rebuild();
        excludePageAdapter.rebuild();

        vpFilterPages.setAdapter(new FilterPagerAdapter());
        vpFilterPages.setOffscreenPageLimit(1);
        View vpInternalRv = vpFilterPages.getChildAt(0);
        if (vpInternalRv != null) {
            vpInternalRv.setNestedScrollingEnabled(false);
        }
        updateActivePageNestedScrolling(TAB_INCLUDE);

        vpFilterPages.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                updateTabSliderOffset(position + positionOffset);
            }

            @Override
            public void onPageSelected(int position) {
                dismissFloatingActions();
                activeTab = position == TAB_EXCLUDE ? TAB_EXCLUDE : TAB_INCLUDE;
                clearEditTextFocus();
                styleTabToggle(resolveActivePalette());
                updateActivePageNestedScrolling(activeTab);
                if (bottomSheetInternal != null) {
                    bottomSheetInternal.requestLayout();
                }
            }
        });

        btnTabInclude.setOnClickListener(v -> {
            dismissFloatingActions();
            clearEditTextFocus();
            vpFilterPages.setCurrentItem(TAB_INCLUDE, true);
        });
        btnTabExclude.setOnClickListener(v -> {
            dismissFloatingActions();
            clearEditTextFocus();
            vpFilterPages.setCurrentItem(TAB_EXCLUDE, true);
        });

        // 编辑模式重置按钮（位于 取消 左侧，间距加宽以防误触）
        if (btnDrawerResetLayout != null) {
            TouchEffectHelper.attach(btnDrawerResetLayout, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> styleHeaderResetLayoutButton(resolveActivePalette(), isPressed),
                    v -> {
                        dismissFloatingActions();
                        clearEditTextFocus();
                        showResetLayoutConfirmDialog();
                    });
        }

        // 右上角左侧按键（正常模式：编辑；编辑模式：取消）
        TouchEffectHelper.attach(btnDrawerEdit, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                (v, isPressed) -> styleHeaderLeftButton(resolveActivePalette(), isPressed),
                v -> {
                    dismissFloatingActions();
                    clearEditTextFocus();
                    if (isEditMode) {
                        attemptExitEditMode();
                    } else {
                        enterEditMode();
                    }
                });

        // 右上角右侧按键（正常模式：清空；编辑模式：保存）
        TouchEffectHelper.attach(btnDrawerReset, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                (v, isPressed) -> styleHeaderRightButton(resolveActivePalette(), isPressed),
                v -> {
                    dismissFloatingActions();
                    clearEditTextFocus();
                    if (isEditMode) {
                        saveEditModeChanges();
                    } else {
                        clearAllInputs();
                    }
                });

        TouchEffectHelper.attach(btnApplyFilter, TouchEffectHelper.SCALE_TILE, 1.0f,
                (v, isPressed) -> {
                    ThemePalette p = resolveActivePalette();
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
                    includePageAdapter.flushAllPendingInputs();
                    excludePageAdapter.flushAllPendingInputs();
                    saveCurrentStateToParams();
                    if (applyListener != null) {
                        applyListener.onApply(params);
                    }
                    dismiss();
                });

        syncEditModeChrome();
    }

    private void enterEditMode() {
        includePageAdapter.flushAllPendingInputs();
        excludePageAdapter.flushAllPendingInputs();
        editDraftConfig = activeLayoutConfig.copy();
        isEditMode = true;
        editBackCallback.setEnabled(true);
        setCanceledOnTouchOutside(false);
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            bottomSheetBehavior.setHideable(false);
            bottomSheetBehavior.setDraggable(false);
        }
        if (drawerHandleBar != null) {
            drawerHandleBar.setAlpha(0.22f);
        }
        syncEditModeChrome();
        includePageAdapter.rebuild();
        excludePageAdapter.rebuild();
    }

    private void saveEditModeChanges() {
        if (editDraftConfig != null) {
            layoutStore.saveConfig(editDraftConfig);
            activeLayoutConfig = editDraftConfig.copy();
        }
        exitEditModeInternal();
    }

    private boolean hasUnsavedEditChanges() {
        return isEditMode && editDraftConfig != null && !editDraftConfig.equals(activeLayoutConfig);
    }

    private void attemptExitEditMode() {
        if (!hasUnsavedEditChanges()) {
            exitEditModeInternal();
            return;
        }
        ThemePalette palette = resolveActivePalette();
        new ZReaderConfirmDialog.Builder(getContext())
                .setTitle(R.string.ao3_filter_edit_discard_title)
                .setMessage(R.string.ao3_filter_edit_discard_message)
                .setDangerous(true)
                .setThemePalette(palette)
                .setThemeScope(getThemeScope())
                .setPositiveButton(R.string.ao3_filter_edit_discard_confirm, dialog -> exitEditModeInternal())
                .setNegativeButton(R.string.ao3_filter_edit_continue, null)
                .show();
    }

    private void exitEditModeInternal() {
        dismissFloatingActions();
        editDraftConfig = null;
        isEditMode = false;
        editBackCallback.setEnabled(false);
        setCanceledOnTouchOutside(true);
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setHideable(true);
            bottomSheetBehavior.setDraggable(true);
        }
        if (drawerHandleBar != null) {
            drawerHandleBar.setAlpha(1.0f);
        }
        includePageAdapter.resetUncommonExpandedState();
        excludePageAdapter.resetUncommonExpandedState();
        syncEditModeChrome();
        includePageAdapter.rebuild();
        excludePageAdapter.rebuild();
    }

    private void showResetLayoutConfirmDialog() {
        if (!isEditMode || editDraftConfig == null) {
            return;
        }
        ThemePalette palette = resolveActivePalette();
        new ZReaderConfirmDialog.Builder(getContext())
                .setTitle(R.string.ao3_filter_reset_layout_title)
                .setMessage(R.string.ao3_filter_reset_layout_message)
                .setDangerous(true)
                .setThemePalette(palette)
                .setThemeScope(getThemeScope())
                .setPositiveButton(R.string.ao3_filter_reset_layout_confirm, dialog -> {
                    editDraftConfig = Ao3FilterLayoutConfig.createDefault();
                    includePageAdapter.rebuild();
                    excludePageAdapter.rebuild();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void syncEditModeChrome() {
        if (btnDrawerEdit == null || btnDrawerReset == null) {
            return;
        }
        if (btnDrawerResetLayout != null) {
            btnDrawerResetLayout.setVisibility(isEditMode ? View.VISIBLE : View.GONE);
        }
        if (isEditMode) {
            btnDrawerEdit.setText(R.string.common_cancel);
            btnDrawerReset.setText(R.string.common_save);
            btnApplyFilter.setVisibility(View.GONE);
            tvEditModeHint.setVisibility(View.VISIBLE);
        } else {
            btnDrawerEdit.setText(R.string.ao3_filter_btn_edit);
            btnDrawerReset.setText(R.string.common_clear);
            btnApplyFilter.setVisibility(View.VISIBLE);
            tvEditModeHint.setVisibility(View.GONE);
        }
        ThemePalette palette = resolveActivePalette();
        styleHeaderResetLayoutButton(palette, false);
        styleHeaderLeftButton(palette, false);
        styleHeaderRightButton(palette, false);
    }

    private void updateActivePageNestedScrolling(int tab) {
        if (rvIncludePage != null) {
            rvIncludePage.setNestedScrollingEnabled(tab == TAB_INCLUDE);
        }
        if (rvExcludePage != null) {
            rvExcludePage.setNestedScrollingEnabled(tab == TAB_EXCLUDE);
        }
    }

    private void applyDynamicTabToggleWidths() {
        float density = getContext().getResources().getDisplayMetrics().density;
        int minWidthPx = Math.round(56f * density);
        int targetWidth = minWidthPx;
        if (btnTabInclude != null && btnTabExclude != null) {
            android.text.TextPaint tp = new android.text.TextPaint(btnTabInclude.getPaint());
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            CharSequence incText = btnTabInclude.getText();
            CharSequence excText = btnTabExclude.getText();
            float wInc = incText != null ? tp.measureText(incText, 0, incText.length()) : 0f;
            float wExc = excText != null ? tp.measureText(excText, 0, excText.length()) : 0f;
            int padHPx = Math.round(12f * density);
            targetWidth = Math.max(minWidthPx, Math.round(Math.max(wInc, wExc)) + padHPx * 2);
        }
        tabToggleWidthPx = targetWidth;
        setViewWidth(viewTabThumb, targetWidth);
        setViewWidth(btnTabInclude, targetWidth);
        setViewWidth(btnTabExclude, targetWidth);
    }

    private static void setViewWidth(@Nullable View view, int widthPx) {
        if (view == null) return;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null && lp.width != widthPx) {
            lp.width = widthPx;
            view.setLayoutParams(lp);
        }
    }

    private void updateTabSliderOffset(float pageFraction) {
        if (viewTabThumb == null || btnTabInclude == null) return;
        int width = btnTabInclude.getWidth();
        if (width <= 0) {
            width = tabToggleWidthPx > 0
                    ? tabToggleWidthPx
                    : Math.round(56f * getContext().getResources().getDisplayMetrics().density);
        }
        float clamped = Math.max(0f, Math.min(1f, pageFraction));
        viewTabThumb.setTranslationX(clamped * width);
    }

    private void clearAllInputs() {
        params.reset();
        syncWorkingStateFromParams();
        if (includePageAdapter != null) {
            includePageAdapter.rebuild();
        }
        if (excludePageAdapter != null) {
            excludePageAdapter.rebuild();
        }
    }

    private void clearEditTextFocus() {
        autocompleteSession.cancel();
        if (includePageAdapter != null) {
            includePageAdapter.hideAllSuggestions();
        }
        if (excludePageAdapter != null) {
            excludePageAdapter.hideAllSuggestions();
        }
        if (drawerRoot != null && !drawerRoot.isFocused()) {
            drawerRoot.requestFocus();
        }
    }

    private void saveCurrentStateToParams() {
        params.setKeyword(includeKeyword.trim());
        params.setTitle(includeTitle.trim());
        params.setCreator(includeCreator.trim());
        params.setDate(includeDateRule);
        params.setCompletion(selectedCompletion);
        params.setCrossover(selectedCrossover);
        params.setSingleChapter(selectedSingleChapter);
        params.setWordRule(includeWordsRule);
        params.setLanguageMode(selectedLanguageMode);
        params.setCustomLanguage(includeCustomLanguage.trim());
        params.setFandoms(selectedFandoms);
        params.setRating(selectedRating);
        params.setWarnings(selectedWarnings);
        params.setCategories(selectedCategories);
        params.setCharacters(selectedCharacters);
        params.setRelationships(selectedRelationships);
        params.setAdditionalTagsSet(selectedAdditionalTags);
        params.setHits(includeHitsRule);
        params.setKudos(includeKudosRule);
        params.setComments(includeCommentsRule);
        params.setBookmarks(includeBookmarksRule);
        params.setSortOrder(selectedSort);
        params.setSortDirection(selectedSortDirection);

        params.setExcludedKeyword(excludeKeyword.trim());
        params.setExcludedTitle(excludeTitle.trim());
        params.setExcludedCreator(excludeCreator.trim());
        params.setExcludedLanguageMode(excludedLanguageMode);
        params.setExcludedCustomLanguage(excludeCustomLanguage.trim());
        params.setExcludedFandoms(excludedFandoms);
        params.setExcludedRatings(excludedRatings);
        params.setExcludedWarnings(excludedWarnings);
        params.setExcludedCategories(excludedCategories);
        params.setExcludedCharacters(excludedCharacters);
        params.setExcludedRelationships(excludedRelationships);
        params.setExcludedAdditionalTagsSet(excludedAdditionalTags);
    }

    // =========================================================================
    // 长按编辑浮动操作栏（移入/移出不常用组 · 隐藏/取消隐藏）
    // =========================================================================

    private void showFloatingActionsForField(@NonNull Ao3FilterPageAdapter adapter,
                                             @NonNull Ao3FilterPageAdapter.FieldViewHolder holder,
                                             @NonNull Ao3FilterLayoutConfig.FieldConfig config) {
        if (!isEditMode || editDraftConfig == null || !isShowing()) {
            return;
        }
        dismissFloatingActions();

        Context ctx = getContext();
        ThemePalette palette = resolveActivePalette();
        float density = ctx.getResources().getDisplayMetrics().density;
        boolean excludePage = (adapter == excludePageAdapter);
        Ao3FilterLayoutConfig.PageConfig pageDraft = editDraftConfig.getPage(excludePage);
        Ao3FilterFieldId fieldId = config.getFieldId();
        Ao3FilterLayoutConfig.Section section = config.getSection();

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(palette.cardBg);
        barBg.setCornerRadius(8 * density);
        barBg.setStroke(Math.max(1, Math.round(1.0f * density)), palette.divider);
        bar.setBackground(barBg);
        bar.setElevation(8f * density);

        TextView leftAction;
        TextView rightAction;
        if (section == Ao3FilterLayoutConfig.Section.HIDDEN) {
            leftAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_unhide),
                    palette.accent,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.NORMAL);
                        adapter.rebuild();
                    }
            );
            rightAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_move_to_uncommon),
                    palette.primaryText,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.UNCOMMON);
                        adapter.rebuild();
                    }
            );
        } else if (section == Ao3FilterLayoutConfig.Section.UNCOMMON) {
            leftAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_move_out_uncommon),
                    palette.primaryText,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.NORMAL);
                        adapter.rebuild();
                    }
            );
            rightAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_hide),
                    palette.errorInfo,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.HIDDEN);
                        adapter.rebuild();
                    }
            );
        } else {
            leftAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_move_to_uncommon),
                    palette.primaryText,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.UNCOMMON);
                        adapter.rebuild();
                    }
            );
            rightAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_filter_action_hide),
                    palette.errorInfo,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        pageDraft.moveFieldToSection(fieldId, Ao3FilterLayoutConfig.Section.HIDDEN);
                        adapter.rebuild();
                    }
            );
        }

        View sep = new View(ctx);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                Math.max(1, Math.round(0.8f * density)),
                Math.round(18 * density)
        );
        sep.setLayoutParams(sepLp);
        sep.setBackgroundColor(palette.divider);

        bar.addView(leftAction);
        bar.addView(sep);
        bar.addView(rightAction);

        bar.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int popW = bar.getMeasuredWidth();
        int popH = bar.getMeasuredHeight();

        PopupWindow popup = new PopupWindow(bar, popW, popH, false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(false);
        popup.setClippingEnabled(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(8f * density);

        RecyclerView rvPage = excludePage ? rvExcludePage : rvIncludePage;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int[] itemScreenLoc = new int[2];
        holder.itemView.getLocationOnScreen(itemScreenLoc);
        int[] rvScreenLoc = new int[2];
        rvPage.getLocationOnScreen(rvScreenLoc);

        int marginScreen = Math.round(12f * density);
        int desiredScreenX = itemScreenLoc[0] + (holder.itemView.getWidth() - popW) / 2;
        int clampedScreenX = Math.max(marginScreen, Math.min(dm.widthPixels - popW - marginScreen, desiredScreenX));
        int xoff = clampedScreenX - itemScreenLoc[0];

        int overlapPad = Math.round(2f * density);
        int rvTop = rvScreenLoc[1];
        int rvBottom = rvTop + rvPage.getHeight();
        int safeTop = Math.max(Math.round(52f * density), rvTop - Math.round(6f * density));
        int safeBottom = Math.min(dm.heightPixels - Math.round(48f * density), rvBottom + Math.round(6f * density));

        int yAbove = itemScreenLoc[1] - popH + overlapPad;
        int yBelow = itemScreenLoc[1] + holder.itemView.getHeight() - overlapPad;
        int yoff;
        if (yAbove >= safeTop) {
            yoff = -(holder.itemView.getHeight() + popH - overlapPad);
        } else if (yBelow + popH <= safeBottom) {
            yoff = -overlapPad;
        } else {
            int clampedScreenY = Math.max(rvTop + Math.round(8f * density),
                    Math.min(rvBottom - popH - Math.round(8f * density),
                            itemScreenLoc[1] + Math.round(24f * density)));
            yoff = (clampedScreenY - itemScreenLoc[1]) - holder.itemView.getHeight();
        }

        bar.setAlpha(0f);
        bar.setScaleX(0.92f);
        bar.setScaleY(0.92f);
        popup.showAsDropDown(holder.itemView, xoff, yoff, Gravity.START | Gravity.TOP);
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToRootView(ctx, bar);
        bar.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(130L)
                .setInterpolator(PathInterpolatorCompat.create(0.16f, 1.0f, 0.3f, 1.0f))
                .start();

        this.floatingActionPopup = popup;
        this.activeFloatingAdapter = adapter;
        this.activeFloatingHolder = holder;
        adapter.setFloatingHighlightFieldId(fieldId);
        holder.refreshCardChrome(palette);
    }

    @NonNull
    private TextView createFloatingActionButton(@NonNull CharSequence label,
                                                int textColor,
                                                @NonNull ThemePalette palette,
                                                float density,
                                                @NonNull View.OnClickListener listener) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Math.round(16 * density), Math.round(8 * density),
                Math.round(16 * density), Math.round(8 * density));
        tv.setMinHeight(Math.round(36 * density));
        TouchEffectHelper.attach(tv, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                (v, isPressed) -> {
                    if (isPressed) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setColor(palette.surfaceBg);
                        bg.setCornerRadius(6 * density);
                        v.setBackground(bg);
                    } else {
                        v.setBackground(null);
                    }
                },
                listener);
        return tv;
    }

    private void dismissFloatingActions() {
        consumeOutsidePopupTouch = false;
        if (activeFloatingAdapter != null) {
            activeFloatingAdapter.setFloatingHighlightFieldId(null);
            activeFloatingAdapter = null;
        }
        if (activeFloatingHolder != null) {
            activeFloatingHolder.refreshCardChrome(resolveActivePalette());
            activeFloatingHolder = null;
        }
        if (floatingActionPopup != null) {
            try {
                if (floatingActionPopup.isShowing()) {
                    floatingActionPopup.dismiss();
                }
            } catch (Throwable ignored) {
            }
            floatingActionPopup = null;
        }
    }

    // =========================================================================
    // 主题与顶部按钮样式
    // =========================================================================

    private void styleTabToggle(@NonNull ThemePalette palette) {
        if (layoutTabToggle == null || viewTabThumb == null) return;
        float density = getContext().getResources().getDisplayMetrics().density;
        int trackColor = palette.isDark
                ? palette.primaryBg
                : ColorUtils.compositeColors(ColorUtils.setAlphaComponent(palette.primaryText, 16), palette.barBg);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(trackColor);
        trackBg.setCornerRadius(6 * density);
        trackBg.setStroke(Math.max(1, Math.round(0.8f * density)), palette.divider);
        layoutTabToggle.setBackground(trackBg);

        GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setColor(palette.isDark ? palette.surfaceBg : palette.cardBg);
        thumbBg.setCornerRadius(4.5f * density);
        thumbBg.setStroke(Math.max(1, Math.round(0.8f * density)), palette.divider);
        viewTabThumb.setBackground(thumbBg);

        boolean includeActive = (activeTab == TAB_INCLUDE);
        int inactiveIncludeColor = ColorUtils.setAlphaComponent(palette.textSecondary, 200);
        btnTabInclude.setTextColor(includeActive ? palette.primaryText : inactiveIncludeColor);
        btnTabInclude.setTypeface(null, includeActive ? Typeface.BOLD : Typeface.NORMAL);

        btnTabExclude.setTextColor(palette.errorInfo);
        btnTabExclude.setTypeface(null, !includeActive ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void styleHeaderResetLayoutButton(@NonNull ThemePalette palette, boolean isPressed) {
        if (btnDrawerResetLayout == null) return;
        stylePressTextButton(btnDrawerResetLayout, palette.textSecondary, palette.errorInfo,
                palette.surfaceBg, false, isPressed);
    }

    private void styleHeaderLeftButton(@NonNull ThemePalette palette, boolean isPressed) {
        if (btnDrawerEdit == null) return;
        stylePressTextButton(btnDrawerEdit, palette.textSecondary, palette.primaryText,
                palette.surfaceBg, false, isPressed);
    }

    private void styleHeaderRightButton(@NonNull ThemePalette palette, boolean isPressed) {
        if (btnDrawerReset == null) return;
        int normalColor = palette.accent;
        int pressedColor = isEditMode ? palette.accent : palette.errorInfo;
        stylePressTextButton(btnDrawerReset, normalColor, pressedColor,
                palette.surfaceBg, isEditMode, isPressed);
    }

    private void stylePressTextButton(@NonNull TextView button,
                                      int normalColor,
                                      int pressedColor,
                                      int pressedBgColor,
                                      boolean bold,
                                      boolean isPressed) {
        float density = getContext().getResources().getDisplayMetrics().density;
        button.setTextColor(isPressed ? pressedColor : normalColor);
        button.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
        if (isPressed) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(pressedBgColor);
            bg.setCornerRadius(4 * density);
            button.setBackground(bg);
        } else {
            button.setBackground(null);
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
        applyDialogNavigationBar(palette);
        if (drawerRoot == null) return;

        float density = getContext().getResources().getDisplayMetrics().density;

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(palette.primaryBg);
        drawerRoot.setBackground(rootBg);

        if (drawerHeaderContainer != null) {
            drawerHeaderContainer.setBackgroundColor(palette.barBg);
        }
        if (drawerFooter != null) {
            drawerFooter.setBackgroundColor(palette.navBarBg);
        }

        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(palette.divider);
        handleBg.setCornerRadius(2 * density);
        drawerHandleBar.setBackground(handleBg);

        styleTabToggle(palette);
        styleHeaderResetLayoutButton(palette, false);
        styleHeaderLeftButton(palette, false);
        styleHeaderRightButton(palette, false);
        dividerHeader.setBackgroundColor(palette.divider);

        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(palette.accent);
        btnBg.setCornerRadius(8 * density);
        btnApplyFilter.setBackground(btnBg);
        btnApplyFilter.setTextColor(Color.WHITE);

        if (tvEditModeHint != null) {
            tvEditModeHint.setTextColor(palette.textSecondary);
        }

        if (includePageAdapter != null) {
            includePageAdapter.notifyThemeChanged(palette);
        }
        if (excludePageAdapter != null) {
            excludePageAdapter.notifyThemeChanged(palette);
        }
    }

    // =========================================================================
    // ViewPager2 双页适配器
    // =========================================================================

    private final class FilterPagerAdapter extends RecyclerView.Adapter<FilterPagerAdapter.PageHolder> {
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
        public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View pageView = (viewType == TAB_EXCLUDE) ? rvExcludePage : rvIncludePage;
            return new PageHolder(pageView);
        }

        @Override
        public void onBindViewHolder(@NonNull PageHolder holder, int position) {
        }

        final class PageHolder extends RecyclerView.ViewHolder {
            PageHolder(@NonNull View itemView) {
                super(itemView);
            }
        }
    }

    // =========================================================================
    // PageHostImpl：连接页面适配器与抽屉状态 / 编辑草稿 / 联想引擎
    // =========================================================================

    private final class PageHostImpl implements Ao3FilterPageAdapter.Host {

        @NonNull
        @Override
        public ThemePalette resolvePalette() {
            return resolveActivePalette();
        }

        @NonNull
        @Override
        public Ao3FilterLayoutConfig.PageConfig getActivePageConfig(boolean excludePage) {
            Ao3FilterLayoutConfig cfg = (isEditMode && editDraftConfig != null)
                    ? editDraftConfig
                    : activeLayoutConfig;
            return cfg.getPage(excludePage);
        }

        @Override
        public boolean isEditMode() {
            return isEditMode;
        }

        @Override
        public void clearFocusAndSuggest() {
            clearEditTextFocus();
        }

        @Override
        public void onSuggestQuery(@NonNull String rawQuery,
                                   @NonNull Ao3AutocompleteEngine.Scope scope,
                                   boolean excluded,
                                   @NonNull RecyclerView rv,
                                   @NonNull Ao3AutocompleteAdapter adapter) {
            saveCurrentStateToParams();
            int limit = rawQuery.trim().isEmpty()
                    ? Ao3AutocompleteEngine.DEFAULT_QUICK_MAX_RESULTS
                    : Ao3AutocompleteEngine.DEFAULT_MAX_RESULTS;
            Ao3AutocompleteEngine.Request request = new Ao3AutocompleteEngine.Request(
                    rawQuery, scope, excluded, params, limit);
            autocompleteSession.submit(request, (resolvedQuery, items, isFinal) -> {
                if (items.isEmpty()) {
                    rv.setVisibility(View.GONE);
                } else {
                    adapter.setSuggestions(items, resolvedQuery);
                    rv.setVisibility(View.VISIBLE);
                }
            });
        }

        @NonNull
        @Override
        public String getTextValue(@NonNull Ao3FilterFieldId fieldId, boolean excludePage) {
            switch (fieldId) {
                case TITLE:
                    return excludePage ? excludeTitle : includeTitle;
                case CREATOR:
                    return excludePage ? excludeCreator : includeCreator;
                case ANY_FIELD:
                default:
                    return excludePage ? excludeKeyword : includeKeyword;
            }
        }

        @Override
        public void setTextValue(@NonNull Ao3FilterFieldId fieldId, boolean excludePage, @NonNull String value) {
            switch (fieldId) {
                case TITLE:
                    if (excludePage) excludeTitle = value;
                    else includeTitle = value;
                    break;
                case CREATOR:
                    if (excludePage) excludeCreator = value;
                    else includeCreator = value;
                    break;
                case ANY_FIELD:
                default:
                    if (excludePage) {
                        excludeKeyword = value;
                    } else {
                        includeKeyword = value;
                        if (!isSyncingKeyword) {
                            params.setKeyword(value);
                            if (keywordChangeListener != null) {
                                keywordChangeListener.onKeywordChanged(value);
                            }
                        }
                    }
                    break;
            }
        }

        @NonNull
        @Override
        public Set<String> getTagSet(@NonNull Ao3FilterFieldId fieldId, boolean excludePage) {
            switch (fieldId) {
                case FANDOMS:
                    return excludePage ? excludedFandoms : selectedFandoms;
                case CHARACTERS:
                    return excludePage ? excludedCharacters : selectedCharacters;
                case RELATIONSHIPS:
                    return excludePage ? excludedRelationships : selectedRelationships;
                case ADDITIONAL_TAGS:
                default:
                    return excludePage ? excludedAdditionalTags : selectedAdditionalTags;
            }
        }

        @NonNull
        @Override
        public String getNumericRule(@NonNull Ao3FilterFieldId fieldId) {
            switch (fieldId) {
                case WORDS:
                    return includeWordsRule;
                case HITS:
                    return includeHitsRule;
                case KUDOS:
                    return includeKudosRule;
                case COMMENTS:
                    return includeCommentsRule;
                case BOOKMARKS:
                default:
                    return includeBookmarksRule;
            }
        }

        @Override
        public void setNumericRule(@NonNull Ao3FilterFieldId fieldId, @NonNull String rule) {
            String normalized = Ao3FilterRangeHelper.normalizeNumericRule(rule);
            switch (fieldId) {
                case WORDS:
                    includeWordsRule = normalized;
                    break;
                case HITS:
                    includeHitsRule = normalized;
                    break;
                case KUDOS:
                    includeKudosRule = normalized;
                    break;
                case COMMENTS:
                    includeCommentsRule = normalized;
                    break;
                case BOOKMARKS:
                default:
                    includeBookmarksRule = normalized;
                    break;
            }
        }

        @NonNull
        @Override
        public String getDateRule() {
            return includeDateRule;
        }

        @Override
        public void setDateRule(@NonNull String rule) {
            includeDateRule = Ao3FilterRangeHelper.normalizeDateRule(rule);
        }

        @Override
        public boolean isCustomDateExpanded() {
            return includeCustomDateExpanded;
        }

        @Override
        public void setCustomDateExpanded(boolean expanded) {
            includeCustomDateExpanded = expanded;
        }

        @NonNull
        @Override
        public Ao3FilterRangeHelper.DateUnit getSelectedDateUnit() {
            return includeDateUnit;
        }

        @Override
        public void setSelectedDateUnit(@NonNull Ao3FilterRangeHelper.DateUnit unit) {
            includeDateUnit = unit;
        }

        @NonNull
        @Override
        public Ao3FilterParams.LanguageFilterMode getLanguageMode(boolean excludePage) {
            return excludePage ? excludedLanguageMode : selectedLanguageMode;
        }

        @Override
        public void setLanguageMode(boolean excludePage, @NonNull Ao3FilterParams.LanguageFilterMode mode) {
            if (excludePage) excludedLanguageMode = mode;
            else selectedLanguageMode = mode;
        }

        @NonNull
        @Override
        public String getCustomLanguageCode(boolean excludePage) {
            return excludePage ? excludeCustomLanguage : includeCustomLanguage;
        }

        @Override
        public void setCustomLanguageCode(boolean excludePage, @NonNull String code) {
            if (excludePage) excludeCustomLanguage = code;
            else includeCustomLanguage = code;
        }

        @Override
        public boolean isCustomLanguageBoxOpen(boolean excludePage) {
            return excludePage ? excludeCustomLanguageBoxOpen : includeCustomLanguageBoxOpen;
        }

        @Override
        public void setCustomLanguageBoxOpen(boolean excludePage, boolean open) {
            if (excludePage) excludeCustomLanguageBoxOpen = open;
            else includeCustomLanguageBoxOpen = open;
        }

        @NonNull
        @Override
        public Ao3FilterParams.CompletionFilter getCompletion() {
            return selectedCompletion;
        }

        @Override
        public void setCompletion(@NonNull Ao3FilterParams.CompletionFilter value) {
            selectedCompletion = value;
        }

        @NonNull
        @Override
        public Ao3FilterParams.CrossoverFilter getCrossover() {
            return selectedCrossover;
        }

        @Override
        public void setCrossover(@NonNull Ao3FilterParams.CrossoverFilter value) {
            selectedCrossover = value;
        }

        @NonNull
        @Override
        public Ao3FilterParams.SingleChapterFilter getSingleChapter() {
            return selectedSingleChapter;
        }

        @Override
        public void setSingleChapter(@NonNull Ao3FilterParams.SingleChapterFilter value) {
            selectedSingleChapter = value;
        }

        @Nullable
        @Override
        public Ao3Rating getIncludeRating() {
            return selectedRating;
        }

        @Override
        public void setIncludeRating(@Nullable Ao3Rating value) {
            selectedRating = value;
        }

        @NonNull
        @Override
        public Set<Ao3Rating> getExcludeRatings() {
            return excludedRatings;
        }

        @NonNull
        @Override
        public Set<Ao3Warning> getWarnings(boolean excludePage) {
            return excludePage ? excludedWarnings : selectedWarnings;
        }

        @NonNull
        @Override
        public Set<String> getCategories(boolean excludePage) {
            return excludePage ? excludedCategories : selectedCategories;
        }

        @NonNull
        @Override
        public Ao3FilterParams.SortOrder getSortOrder() {
            return selectedSort;
        }

        @Override
        public void setSortOrder(@NonNull Ao3FilterParams.SortOrder value) {
            selectedSort = value;
        }

        @NonNull
        @Override
        public Ao3FilterParams.SortDirection getSortDirection() {
            return selectedSortDirection;
        }

        @Override
        public void setSortDirection(@NonNull Ao3FilterParams.SortDirection value) {
            selectedSortDirection = value;
        }

        @Override
        public void onFieldLongPressMenu(@NonNull Ao3FilterPageAdapter adapter,
                                         @NonNull Ao3FilterPageAdapter.FieldViewHolder holder,
                                         @NonNull Ao3FilterLayoutConfig.FieldConfig config) {
            showFloatingActionsForField(adapter, holder, config);
        }

        @Override
        public void onFieldDragStart(@NonNull Ao3FilterPageAdapter adapter,
                                     @NonNull Ao3FilterPageAdapter.FieldViewHolder holder) {
            dismissFloatingActions();
        }

        @Override
        public void onFieldDragStateChanged(boolean dragging) {
            if (vpFilterPages != null) {
                vpFilterPages.setUserInputEnabled(!dragging);
            }
        }

        @Override
        public void onFieldOrderCommitted(@NonNull Ao3FilterPageAdapter adapter,
                                          boolean excludePage,
                                          @NonNull List<Ao3FilterFieldId> normalOrder,
                                          @NonNull List<Ao3FilterFieldId> uncommonOrder,
                                          @NonNull List<Ao3FilterFieldId> hiddenOrder) {
            if (editDraftConfig == null) return;
            editDraftConfig.getPage(excludePage).commitSectionOrders(normalOrder, uncommonOrder, hiddenOrder);
        }

        @Override
        public void onPresetAddClicked(boolean excludePage, @NonNull Ao3FilterFieldId fieldId) {
            if (!isEditMode || editDraftConfig == null) return;
            Ao3FilterPresetEditDialog.show(
                    getContext(),
                    fieldId,
                    excludePage,
                    null,
                    resolveActivePalette(),
                    option -> {
                        if (editDraftConfig == null) return;
                        editDraftConfig.getPage(excludePage).addPreset(fieldId, option);
                        (excludePage ? excludePageAdapter : includePageAdapter).rebuild();
                    },
                    null
            );
        }

        @Override
        public void onPresetEditClicked(boolean excludePage,
                                        @NonNull Ao3FilterFieldId fieldId,
                                        @NonNull Ao3FilterLayoutConfig.PresetOption option) {
            if (!isEditMode || editDraftConfig == null) return;
            Ao3FilterPresetEditDialog.show(
                    getContext(),
                    fieldId,
                    excludePage,
                    option,
                    resolveActivePalette(),
                    updated -> {
                        if (editDraftConfig == null) return;
                        editDraftConfig.getPage(excludePage).updatePreset(fieldId, updated);
                        (excludePage ? excludePageAdapter : includePageAdapter).rebuild();
                    },
                    presetId -> {
                        if (editDraftConfig == null) return;
                        editDraftConfig.getPage(excludePage).removePreset(fieldId, presetId);
                        (excludePage ? excludePageAdapter : includePageAdapter).rebuild();
                    }
            );
        }

        @Override
        public void onFixedOptionRenameClicked(boolean excludePage,
                                               @NonNull Ao3FilterFieldId fieldId,
                                               @NonNull String optionKey,
                                               @NonNull String defaultDisplayLabel,
                                               @NonNull String currentCustomLabel) {
            if (!isEditMode || editDraftConfig == null) return;
            Ao3FilterPresetEditDialog.showForFixedOption(
                    getContext(),
                    fieldId,
                    defaultDisplayLabel,
                    currentCustomLabel,
                    resolveActivePalette(),
                    customLabel -> {
                        if (editDraftConfig == null) return;
                        editDraftConfig.getPage(excludePage).setFixedOptionLabel(fieldId, optionKey, customLabel);
                        (excludePage ? excludePageAdapter : includePageAdapter).rebuild();
                    }
            );
        }

        @Override
        public void onFreeInputToggleClicked(boolean excludePage, @NonNull Ao3FilterFieldId fieldId) {
            if (!isEditMode || editDraftConfig == null) return;
            if (editDraftConfig.getPage(excludePage).toggleHideFreeInput(fieldId)) {
                (excludePage ? excludePageAdapter : includePageAdapter).rebuild();
            }
        }

        @Override
        public void dismissFloatingActions() {
            Ao3FilterBottomSheetDialog.this.dismissFloatingActions();
        }
    }
}
