package io.github.lecret4.zreader.settings.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.view.View;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import android.view.ViewStub;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.settings.SettingsActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.PromptViewTemplate;
import io.github.lecret4.zreader.settings.dialog.ShelfBookPickerDialog;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;
import io.github.lecret4.zreader.settings.model.ShelfBookPickerItem;
import io.github.lecret4.zreader.settings.page.GenericSettingsSubPage;
import io.github.lecret4.zreader.settings.page.MainSettingsPage;
import io.github.lecret4.zreader.settings.page.SplitSettingsSubPage;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.List;

/**
 * 主界面设置 Tab 页面控制器 (SettingsTabController)
 * 职责：
 * 1. 托管底栏“设置”Tab 页面内的全部交互，支持非全屏二级页面内联流转；
 * 2. 调度顶部栏右上角配置生效范围下拉菜单 (Toolbar Scope Dropdown)；
 * 3. 驱动 11 大二级设置分类流转，并依托 GenericSettingsSubPage 实现单页面动态渲染；
 * 4. 接入 Themable 架构，支持全方位换色与深色模式响应。
 */
public class SettingsTabController implements
        SettingScopeCoordinator.ScopeListener,
        Themable {

    private final Activity activity;
    private final View pageSettings;
    private final ActivityResultLauncher<Intent> promptLauncher;
    private final ShelfManager shelfManager;
    private final SettingManager settingsManager;

    // 作用域状态与反射兼容字段
    private SettingScope currentSettingsScope = SettingScope.GLOBAL;
    private String currentSettingsShelfId;
    private String currentSettingsShelfName;
    private Uri currentSettingsBookUri;
    private String currentSettingsBookTitle;

    // 历史兼容字段 (保留以兼容反射测试用例)
    private MaterialButtonToggleGroup toggleScopeGroupSettings;
    private MaterialButton btnScopeGlobalSettings;
    private MaterialButton btnScopeShelfSettings;
    private MaterialButton btnScopeSingleSettings;
    private View tvGlobalDescSettings;
    private View layoutShelfBannerSettings;
    private TextView tvShelfNameSettings;
    private MaterialButton btnChangeShelfSettings;
    private MaterialButton btnRestoreShelfToGlobalSettings;
    private View layoutSingleBookBannerSettings;
    private TextView tvSingleBookNameSettings;
    private MaterialButton btnChangeBookSettings;
    private MaterialButton btnRestoreAllToGlobalSettings;

    private View cardCategoryReading;
    private View cardCategoryTranslation;
    private View cardCategoryOther;

    // 顶部工具栏下拉菜单与重置/刷新按钮
    private View btnScopeDropdownTab;
    private TextView tvTabScopeName;
    private ImageView ivTabScopeArrow;
    private TextView btnSettingsResetTab;
    private ImageButton btnSettingsCacheRefreshTab;

    // 二级页面控制器与导航状态
    private View layoutHeaderTitleContainer;
    private View layoutHeaderSub;
    private TextView tvSettingsSubTitle;
    private ImageView btnSettingsTabBack;
    private TextView tvSettingsTabTitle;
    private View layoutMainSettings;
    private View layoutTabContainer;

    private SettingScopeCoordinator scopeCoordinator;
    private MainSettingsPage mainPage;
    private GenericSettingsSubPage genericSubPage;
    private SplitSettingsSubPage splitSubPage;



    private SettingsCategory currentCategory = null;
    private boolean isTransitioning = false;
    private boolean prewarmIdleScheduled = false;
    private boolean prewarmCompleted = false;

    private ActivityResultLauncher<Intent> settingsPageLauncher;
    @Nullable
    private final ActivityResultLauncher<String[]> fontPickerLauncher;
    @Nullable
    private final ActivityResultLauncher<Intent> backgroundGalleryLauncher;
    @Nullable
    private SettingKey pendingImportKey;

    public SettingsTabController(Activity activity,
                                 View pageSettings,
                                 ActivityResultLauncher<Intent> promptLauncher,
                                 ActivityResultLauncher<Intent> settingsPageLauncher,
                                 @Nullable ActivityResultLauncher<String[]> fontPickerLauncher,
                                 @Nullable ActivityResultLauncher<Intent> backgroundGalleryLauncher) {
        this.activity = activity;
        this.pageSettings = pageSettings;
        this.promptLauncher = promptLauncher;
        this.settingsPageLauncher = settingsPageLauncher;
        this.fontPickerLauncher = fontPickerLauncher;
        this.backgroundGalleryLauncher = backgroundGalleryLauncher;
        this.shelfManager = ShelfManager.getInstance(activity);
        this.settingsManager = SettingManager.getInstance(activity);

        io.github.lecret4.zreader.translation.model.AIProfileManager.getInstance(activity).warmUpAsync();
        initViews();
        initScopeCoordinator();
        setupListeners();
        updateSettingsTabScopeUi();
        ThemeManager.getInstance(activity).register(this);

        scheduleProgressivePrewarm();
    }

    private void scheduleProgressivePrewarm() {
        if (prewarmCompleted || prewarmIdleScheduled) {
            return;
        }
        prewarmIdleScheduled = true;
        android.os.Looper.myQueue().addIdleHandler(() -> {
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                prewarmIdleScheduled = false;
                return false;
            }
            if (isTransitioning || currentCategory != null) {
                prewarmIdleScheduled = false;
                return false;
            }
            if (genericSubPage == null) {
                ensureGenericSubPageInitialized();
                return true;
            }
            if (genericSubPage.prewarmNextStep()) {
                return true;
            }
            if (splitSubPage == null) {
                ensureSplitSubPageInitialized();
                if (splitSubPage != null) {
                    splitSubPage.refreshUi();
                }
            }
            prewarmCompleted = true;
            prewarmIdleScheduled = false;
            return false;
        });
    }

    public void setSettingsPageLauncher(ActivityResultLauncher<Intent> launcher) {
        this.settingsPageLauncher = launcher;
    }

    private void initViews() {
        if (pageSettings == null) return;

        layoutHeaderTitleContainer = pageSettings.findViewById(R.id.layout_header_title_container);
        layoutHeaderSub = pageSettings.findViewById(R.id.layout_header_sub);
        tvSettingsSubTitle = pageSettings.findViewById(R.id.tv_settings_sub_title);
        btnSettingsTabBack = pageSettings.findViewById(R.id.btn_settings_tab_back);
        tvSettingsTabTitle = pageSettings.findViewById(R.id.tv_settings_tab_title);
        layoutMainSettings = pageSettings.findViewById(R.id.scroll_settings_main);
        layoutTabContainer = pageSettings.findViewById(R.id.layout_tab_settings_container);

        View appBar = pageSettings.findViewById(R.id.app_bar_settings_tab);
        if (appBar != null) {
            float density = activity.getResources().getDisplayMetrics().density;
            appBar.setElevation(4f * density);
            appBar.setZ(100f);
        }

        // 顶部工具栏生效范围下拉按钮与重置按钮
        btnScopeDropdownTab = pageSettings.findViewById(R.id.btn_scope_dropdown_tab);
        tvTabScopeName = pageSettings.findViewById(R.id.tv_tab_scope_name);
        ivTabScopeArrow = pageSettings.findViewById(R.id.iv_tab_scope_arrow);
        btnSettingsResetTab = pageSettings.findViewById(R.id.btn_settings_reset_tab);
        if (btnSettingsResetTab != null) {
            btnSettingsResetTab.setHapticFeedbackEnabled(false);
            btnSettingsResetTab.setOnClickListener(v -> showResetSearchConfirmDialog());
        }
        btnSettingsCacheRefreshTab = pageSettings.findViewById(R.id.btn_settings_cache_refresh_tab);
        if (btnSettingsCacheRefreshTab != null) {
            btnSettingsCacheRefreshTab.setHapticFeedbackEnabled(false);
            btnSettingsCacheRefreshTab.setOnClickListener(v -> {
                v.animate().cancel();
                v.setRotation(0f);
                v.animate().rotation(360f).setDuration(350L).start();
                refreshAppCachePage();
            });
        }

        // 历史兼容字段引用
        toggleScopeGroupSettings = pageSettings.findViewById(R.id.toggle_scope_group);
        btnScopeGlobalSettings = pageSettings.findViewById(R.id.btn_scope_global);
        btnScopeShelfSettings = pageSettings.findViewById(R.id.btn_scope_shelf);
        btnScopeSingleSettings = pageSettings.findViewById(R.id.btn_scope_single);
        tvGlobalDescSettings = pageSettings.findViewById(R.id.tv_global_desc);

        layoutShelfBannerSettings = pageSettings.findViewById(R.id.layout_shelf_banner);
        tvShelfNameSettings = pageSettings.findViewById(R.id.tv_shelf_name);
        btnChangeShelfSettings = pageSettings.findViewById(R.id.btn_change_shelf);
        btnRestoreShelfToGlobalSettings = pageSettings.findViewById(R.id.btn_restore_shelf_to_global);

        layoutSingleBookBannerSettings = pageSettings.findViewById(R.id.layout_single_book_banner);
        tvSingleBookNameSettings = pageSettings.findViewById(R.id.tv_single_book_name);
        btnChangeBookSettings = pageSettings.findViewById(R.id.btn_change_book);
        btnRestoreAllToGlobalSettings = pageSettings.findViewById(R.id.btn_restore_all_to_global);

        cardCategoryReading = pageSettings.findViewById(R.id.card_category_reading);
        cardCategoryTranslation = pageSettings.findViewById(R.id.card_category_translation);
        cardCategoryOther = pageSettings.findViewById(R.id.card_category_other);
    }

    private void initScopeCoordinator() {
        scopeCoordinator = new SettingScopeCoordinator(
                activity,
                settingsManager,
                currentSettingsShelfId,
                currentSettingsShelfName,
                currentSettingsBookUri,
                currentSettingsBookTitle,
                this
        );

        // 注册顶部栏下拉切换按钮
        scopeCoordinator.registerScopeDropdown(btnScopeDropdownTab, tvTabScopeName, ivTabScopeArrow);

        // 历史兼容绑定
        scopeCoordinator.registerScopeToggleGroup(
                toggleScopeGroupSettings,
                R.id.btn_scope_global,
                R.id.btn_scope_shelf,
                R.id.btn_scope_single
        );
        scopeCoordinator.registerGlobalDesc(tvGlobalDescSettings);
        scopeCoordinator.registerShelfBanner(
                layoutShelfBannerSettings,
                tvShelfNameSettings,
                btnChangeShelfSettings,
                btnRestoreShelfToGlobalSettings
        );
        scopeCoordinator.registerSingleBookBanner(
                layoutSingleBookBannerSettings,
                tvSingleBookNameSettings,
                btnChangeBookSettings,
                btnRestoreAllToGlobalSettings
        );
    }

    private void setupListeners() {
        if (btnSettingsTabBack != null) {
            btnSettingsTabBack.setOnClickListener(v -> handleBackPress());
        }

        if (layoutMainSettings != null) {
            mainPage = new MainSettingsPage(layoutMainSettings, scopeCoordinator, new MainSettingsPage.NavigationListener() {

                @Override
                public void onNavigateToCategory(SettingsCategory category) {
                    navigateToCategory(category);
                }
            });
        }

        bindCategory(R.id.card_category_reading, SettingsCategory.TEXT_DISPLAY);
        bindCategory(R.id.card_category_translation, SettingsCategory.TRANS_DISPLAY_STYLE);
        bindCategory(R.id.card_category_ai_config, SettingsCategory.AI_CONFIG);
        bindCategory(R.id.card_category_search, SettingsCategory.SEARCH);
        bindCategory(R.id.card_category_app_cache, SettingsCategory.APP_CACHE);
        bindCategory(R.id.card_category_other, SettingsCategory.SYSTEM);
    }

    private void bindCategory(int cardId, SettingsCategory category) {
        if (pageSettings == null) return;
        View card = pageSettings.findViewById(cardId);
        if (card != null) {
            card.setOnClickListener(v -> navigateToCategory(category));
        }
    }

    private void ensureGenericSubPageInitialized() {
        if (genericSubPage == null && pageSettings != null) {
            View genericView = pageSettings.findViewById(R.id.scroll_tab_settings_generic);
            if (genericView == null) {
                ViewStub stub = pageSettings.findViewById(R.id.stub_tab_settings_generic);
                if (stub != null) {
                    genericView = stub.inflate();
                }
            }
            View previewBox = pageSettings.findViewById(R.id.card_preview_box);
            if (genericView != null) {
                genericSubPage = new GenericSettingsSubPage(
                        activity,
                        genericView,
                        previewBox,
                        scopeCoordinator,
                        settingsManager,
                        promptLauncher,
                        this::requestImportFile,
                        this::refreshCurrentPage
                );
                ThemeManager.getInstance(activity).register(genericSubPage);
            }
        }
    }

    private void ensureSplitSubPageInitialized() {
        if (splitSubPage == null && pageSettings != null) {
            View splitView = pageSettings.findViewById(R.id.split_layout_tab_root);
            if (splitView == null) {
                splitView = pageSettings.findViewById(R.id.split_layout_root);
            }
            if (splitView == null) {
                ViewStub stub = pageSettings.findViewById(R.id.stub_tab_settings_split);
                if (stub != null) {
                    splitView = stub.inflate();
                }
            }
            if (splitView != null) {
                splitSubPage = new SplitSettingsSubPage(
                        activity,
                        splitView,
                        scopeCoordinator,
                        settingsManager,
                        promptLauncher,
                        this::requestImportFile,
                        this::refreshCurrentPage
                );
                ThemeManager.getInstance(activity).register(splitSubPage);
            }
        }
    }

    private void showResetSearchConfirmDialog() {
        ThemePalette palette = ThemeManager.getInstance(activity).getAppPalette();
        new ZReaderConfirmDialog.Builder(activity)
                .setTitle(R.string.settings_reset_search_dialog_title)
                .setMessage(R.string.settings_reset_search_dialog_msg)
                .setThemePalette(palette)
                .setDangerous(true)
                .setPositiveButton(R.string.common_ok, dialog -> {
                    dialog.dismiss();
                    settingsManager.resetSearchSettings();
                    ReaderBackgroundManager.getInstance(activity).pruneUnusedFilesAsync(settingsManager);
                    if (splitSubPage != null) {
                        splitSubPage.refreshUi();
                    }
                    android.widget.Toast.makeText(activity, R.string.settings_reset_search_done_toast, android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }



    public void navigateToCategory(SettingsCategory category) {
        navigateToCategory(category, true);
    }

    public void navigateToCategory(SettingsCategory category, boolean animate) {
        if (category == null) {
            navigateBackToMain(animate);
            return;
        }

        if (category == currentCategory && currentCategory != null) {
            return;
        }

        if (isTransitioning) {
            return;
        }

        final long tStart = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "[Nav] Starting navigateToCategory: " + category.name() + " (animate=" + animate + ")");

        currentCategory = category;
        if (scopeCoordinator != null) {
            boolean allowWorkInfo = (category == SettingsCategory.AI_CONFIG);
            scopeCoordinator.setWorkInfoOptionVisible(allowWorkInfo);
            if (!allowWorkInfo && scopeCoordinator.getCurrentScope() == SettingScope.WORK_INFO) {
                scopeCoordinator.setScope(SettingScope.GLOBAL);
            }
        }

        final boolean isSearch = (category == SettingsCategory.SEARCH);
        if (isSearch) {
            ensureSplitSubPageInitialized();
        } else {
            ensureGenericSubPageInitialized();
        }
        final long tAfterStub = android.os.SystemClock.elapsedRealtime();

        final View mainView = (layoutMainSettings != null) ? layoutMainSettings : (mainPage != null ? mainPage.getRootView() : null);
        final View subView = isSearch
                ? (splitSubPage != null ? splitSubPage.getRootView() : null)
                : (genericSubPage != null ? genericSubPage.getRootView() : null);
        final View otherSubView = isSearch
                ? (genericSubPage != null ? genericSubPage.getRootView() : null)
                : (splitSubPage != null ? splitSubPage.getRootView() : null);
        final View previewBox = (genericSubPage != null) ? genericSubPage.getCardPreviewBox() : (pageSettings != null ? pageSettings.findViewById(R.id.card_preview_box) : null);
        final boolean isTextDisplay = (category == SettingsCategory.TEXT_DISPLAY);

        if (subView == null || mainView == null || !animate) {
            cancelActiveAnimations();
            if (mainView != null) {
                mainView.setVisibility(View.GONE);
                mainView.setTranslationX(0f);
                mainView.setAlpha(1.0f);
            }
            if (otherSubView != null) {
                otherSubView.setVisibility(View.GONE);
            }
            if (subView != null) {
                subView.setVisibility(View.VISIBLE);
                subView.setTranslationX(0f);
                subView.setAlpha(1.0f);
            }
            if (isSearch) {
                if (splitSubPage != null) {
                    splitSubPage.setVisible(true);
                }
                if (genericSubPage != null) {
                    genericSubPage.setVisible(false);
                }
            } else {
                if (splitSubPage != null) {
                    splitSubPage.setVisible(false);
                }
                if (genericSubPage != null) {
                    genericSubPage.setVisible(true);
                    genericSubPage.setCategory(category);
                }
            }
            if (previewBox != null) {
                previewBox.setVisibility(isTextDisplay ? View.VISIBLE : View.GONE);
                previewBox.setTranslationX(0f);
            }
            updateHeaderUi(false);
            if (btnScopeDropdownTab != null) {
                btnScopeDropdownTab.setVisibility((category == SettingsCategory.APP_CACHE || category == SettingsCategory.SEARCH) ? View.GONE : View.VISIBLE);
                btnScopeDropdownTab.setAlpha(1.0f);
            }
            if (btnSettingsResetTab != null) {
                btnSettingsResetTab.setVisibility(category == SettingsCategory.SEARCH ? View.VISIBLE : View.GONE);
                btnSettingsResetTab.setAlpha(1.0f);
            }
            if (btnSettingsCacheRefreshTab != null) {
                btnSettingsCacheRefreshTab.setVisibility(category == SettingsCategory.APP_CACHE ? View.VISIBLE : View.GONE);
                btnSettingsCacheRefreshTab.setAlpha(1.0f);
            }
            return;
        }

        cancelActiveAnimations();
        isTransitioning = true;

        int width = layoutTabContainer != null && layoutTabContainer.getWidth() > 0
                ? layoutTabContainer.getWidth()
                : activity.getResources().getDisplayMetrics().widthPixels;

        float density = activity.getResources().getDisplayMetrics().density;
        float headerShift = 32f * density;

        if (otherSubView != null) {
            otherSubView.setVisibility(View.GONE);
        }

        final long tBeforeSetCat = android.os.SystemClock.elapsedRealtime();
        if (isSearch) {
            if (genericSubPage != null) {
                genericSubPage.setVisible(false);
            }
            if (splitSubPage != null) {
                splitSubPage.refreshUi();
            }
        } else {
            if (splitSubPage != null) {
                splitSubPage.setVisible(false);
            }
            if (genericSubPage != null) {
                genericSubPage.setCategory(category);
            }
        }
        final long tAfterSetCat = android.os.SystemClock.elapsedRealtime();

        // 1. 内容装配完毕后再置为 VISIBLE，避免旧分类残留视图触发无效 dispatchVisibilityAggregated
        subView.setVisibility(View.VISIBLE);
        subView.setTranslationX((float) width);
        subView.setAlpha(1.0f);
        subView.bringToFront();

        if (previewBox != null && isTextDisplay) {
            previewBox.setVisibility(View.VISIBLE);
            previewBox.setTranslationX((float) width);
            previewBox.bringToFront();
        }

        // 2. 设置顶栏标题初始状态 (准备滑入与滑出，杜绝空白闪烁和瞬时位移)
        if (tvSettingsSubTitle != null) {
            tvSettingsSubTitle.setText(category.getTitleRes());
        }
        if (layoutHeaderSub != null) {
            layoutHeaderSub.setVisibility(View.VISIBLE);
            layoutHeaderSub.setTranslationX(headerShift);
            layoutHeaderSub.setAlpha(0f);
        }
        if (tvSettingsTabTitle != null) {
            tvSettingsTabTitle.setVisibility(View.VISIBLE);
            tvSettingsTabTitle.setTranslationX(0f);
            tvSettingsTabTitle.setAlpha(1.0f);
        }

        final long tPrePost = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "[Nav] Pre-animation sync setup complete. Total pre-animation block: "
                + (tPrePost - tStart) + "ms (stub: " + (tAfterStub - tStart)
                + "ms, setCategory: " + (tAfterSetCat - tBeforeSetCat) + "ms)");

        final long tPosted = tPrePost;
        subView.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                subView.getViewTreeObserver().removeOnPreDrawListener(this);
                long tDraw = android.os.SystemClock.elapsedRealtime();
                android.util.Log.i("SettingsPerf", "[Nav] SubView onPreDraw (first frame ready to draw). Total time since click: "
                        + (tDraw - tStart) + "ms");
                return true;
            }
        });

        // 3. post 到下一帧开始执行硬件加速动画，确保页面子视图构建与测量完毕，与顶栏完全同步
        final int containerWidth = width;
        subView.post(() -> {
            long tPostRun = android.os.SystemClock.elapsedRealtime();
            android.util.Log.i("SettingsPerf", "[Nav] subView.post executed (animation starting). Delay before post ran: "
                    + (tPostRun - tPosted) + "ms. Total time since click: " + (tPostRun - tStart) + "ms");
            FastOutSlowInInterpolator interpolator = new FastOutSlowInInterpolator();
            long duration = 280L;

            subView.animate()
                    .translationX(0f)
                    .setDuration(duration)
                    .setInterpolator(interpolator)
                    .withEndAction(() -> {
                        isTransitioning = false;
                        subView.setTranslationX(0f);
                        long tAnimEnd = android.os.SystemClock.elapsedRealtime();
                        android.util.Log.i("SettingsPerf", "[Nav] Subpage transition animation finished. Total time since click: "
                                + (tAnimEnd - tStart) + "ms");
                    })
                    .start();

            mainView.animate()
                    .translationX(-containerWidth * 0.25f)
                    .alpha(0.85f)
                    .setDuration(duration)
                    .setInterpolator(interpolator)
                    .withLayer()
                    .withEndAction(() -> {
                        mainView.setVisibility(View.GONE);
                        mainView.setTranslationX(0f);
                        mainView.setAlpha(1.0f);
                    })
                    .start();

            if (previewBox != null && isTextDisplay) {
                previewBox.animate()
                        .translationX(0f)
                        .setDuration(duration)
                        .setInterpolator(interpolator)
                        .start();
            }

            // 同步顶栏平移动效
            if (layoutHeaderSub != null) {
                layoutHeaderSub.animate()
                        .translationX(0f)
                        .alpha(1.0f)
                        .setDuration(duration)
                        .setInterpolator(interpolator)
                        .withLayer()
                        .start();
            }
            if (tvSettingsTabTitle != null) {
                tvSettingsTabTitle.animate()
                        .translationX(-headerShift * 0.75f)
                        .alpha(0f)
                        .setDuration(220L)
                        .setInterpolator(interpolator)
                        .withLayer()
                        .withEndAction(() -> {
                            tvSettingsTabTitle.setVisibility(View.GONE);
                            tvSettingsTabTitle.setTranslationX(0f);
                        })
                        .start();
            }

            if (btnScopeDropdownTab != null) {
                if (category == SettingsCategory.APP_CACHE || category == SettingsCategory.SEARCH) {
                    btnScopeDropdownTab.animate().alpha(0f).setDuration(180L).withEndAction(() -> {
                        btnScopeDropdownTab.setVisibility(View.GONE);
                        btnScopeDropdownTab.setAlpha(1.0f);
                    }).start();
                } else {
                    btnScopeDropdownTab.setVisibility(View.VISIBLE);
                    btnScopeDropdownTab.setAlpha(1.0f);
                }
            }
            if (btnSettingsResetTab != null) {
                if (category == SettingsCategory.SEARCH) {
                    btnSettingsResetTab.setVisibility(View.VISIBLE);
                    btnSettingsResetTab.setAlpha(0f);
                    btnSettingsResetTab.animate().alpha(1.0f).setDuration(260L).start();
                } else {
                    btnSettingsResetTab.setVisibility(View.GONE);
                }
            }
            if (btnSettingsCacheRefreshTab != null) {
                if (category == SettingsCategory.APP_CACHE) {
                    btnSettingsCacheRefreshTab.setVisibility(View.VISIBLE);
                    btnSettingsCacheRefreshTab.setAlpha(0f);
                    btnSettingsCacheRefreshTab.animate().alpha(1.0f).setDuration(260L).start();
                } else {
                    btnSettingsCacheRefreshTab.setVisibility(View.GONE);
                }
            }
        });
    }

    private void navigateBackToMain(boolean animate) {
        final View mainView = (layoutMainSettings != null) ? layoutMainSettings : (mainPage != null ? mainPage.getRootView() : null);
        final View subView = (currentCategory == SettingsCategory.SEARCH && splitSubPage != null)
                ? splitSubPage.getRootView()
                : (genericSubPage != null ? genericSubPage.getRootView() : null);
        final View otherSubView = (currentCategory == SettingsCategory.SEARCH)
                ? (genericSubPage != null ? genericSubPage.getRootView() : null)
                : (splitSubPage != null ? splitSubPage.getRootView() : null);
        final View previewBox = (genericSubPage != null) ? genericSubPage.getCardPreviewBox() : (pageSettings != null ? pageSettings.findViewById(R.id.card_preview_box) : null);
        final boolean hasVisiblePreview = (previewBox != null && previewBox.getVisibility() == View.VISIBLE);

        if (mainView == null || subView == null || !animate) {
            cancelActiveAnimations();
            currentCategory = null;
            if (scopeCoordinator != null) {
                scopeCoordinator.setWorkInfoOptionVisible(false);
                if (scopeCoordinator.getCurrentScope() == SettingScope.WORK_INFO) {
                    scopeCoordinator.setScope(SettingScope.GLOBAL);
                    currentSettingsScope = SettingScope.GLOBAL;
                }
            }
            if (mainView != null) {
                mainView.setVisibility(View.VISIBLE);
                mainView.setTranslationX(0f);
                mainView.setAlpha(1.0f);
            }
            if (subView != null) {
                subView.setVisibility(View.GONE);
                subView.setTranslationX(0f);
            }
            if (otherSubView != null) {
                otherSubView.setVisibility(View.GONE);
            }
            if (splitSubPage != null) {
                splitSubPage.setVisible(false);
            }
            if (genericSubPage != null) {
                genericSubPage.setVisible(false);
            }
            if (previewBox != null) {
                previewBox.setVisibility(View.GONE);
                previewBox.setTranslationX(0f);
            }
            updateHeaderUi(false);
            if (btnScopeDropdownTab != null) {
                btnScopeDropdownTab.setVisibility(View.VISIBLE);
                btnScopeDropdownTab.setAlpha(1.0f);
            }
            if (btnSettingsResetTab != null) {
                btnSettingsResetTab.setVisibility(View.GONE);
            }
            if (btnSettingsCacheRefreshTab != null) {
                btnSettingsCacheRefreshTab.setVisibility(View.GONE);
            }
            return;
        }

        cancelActiveAnimations();
        isTransitioning = true;

        int width = layoutTabContainer != null && layoutTabContainer.getWidth() > 0
                ? layoutTabContainer.getWidth()
                : activity.getResources().getDisplayMetrics().widthPixels;

        float density = activity.getResources().getDisplayMetrics().density;
        float headerShift = 32f * density;

        if (otherSubView != null) {
            otherSubView.setVisibility(View.GONE);
        }

        // 1. 设置退出初始状态
        mainView.setVisibility(View.VISIBLE);
        mainView.setTranslationX(-width * 0.25f);
        mainView.setAlpha(0.85f);

        subView.setVisibility(View.VISIBLE);
        subView.setTranslationX(0f);
        subView.bringToFront();

        if (hasVisiblePreview) {
            previewBox.bringToFront();
        }

        // 顶栏退出初始状态：准备切回一级标题，杜绝提前突变与布局跳闪
        if (tvSettingsTabTitle != null) {
            tvSettingsTabTitle.setText(R.string.settings_title);
            tvSettingsTabTitle.setVisibility(View.VISIBLE);
            tvSettingsTabTitle.setTranslationX(-headerShift * 0.75f);
            tvSettingsTabTitle.setAlpha(0f);
        }
        if (layoutHeaderSub != null) {
            layoutHeaderSub.setVisibility(View.VISIBLE);
            layoutHeaderSub.setTranslationX(0f);
            layoutHeaderSub.setAlpha(1.0f);
        }

        if (btnScopeDropdownTab != null) {
            btnScopeDropdownTab.setVisibility(View.VISIBLE);
            if (btnScopeDropdownTab.getAlpha() < 1.0f) {
                btnScopeDropdownTab.animate().alpha(1.0f).setDuration(260L).start();
            }
        }
        if (scopeCoordinator != null) {
            scopeCoordinator.setWorkInfoOptionVisible(false);
            if (scopeCoordinator.getCurrentScope() == SettingScope.WORK_INFO) {
                scopeCoordinator.setScope(SettingScope.GLOBAL);
                currentSettingsScope = SettingScope.GLOBAL;
            }
        }
        if (btnSettingsResetTab != null) {
            btnSettingsResetTab.setVisibility(View.GONE);
        }
        if (btnSettingsCacheRefreshTab != null) {
            btnSettingsCacheRefreshTab.setVisibility(View.GONE);
        }

        FastOutSlowInInterpolator interpolator = new FastOutSlowInInterpolator();
        long duration = 260L;

        subView.animate()
                .translationX((float) width)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withEndAction(() -> {
                    isTransitioning = false;
                    currentCategory = null;
                    subView.setVisibility(View.GONE);
                    subView.setTranslationX(0f);
                    if (splitSubPage != null) {
                        splitSubPage.setVisible(false);
                    }
                    if (genericSubPage != null) {
                        genericSubPage.setVisible(false);
                    }
                    scheduleProgressivePrewarm();
                })
                .start();

        mainView.animate()
                .translationX(0f)
                .alpha(1.0f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withLayer()
                .start();

        if (hasVisiblePreview) {
            previewBox.animate()
                    .translationX((float) width)
                    .setDuration(duration)
                    .setInterpolator(interpolator)
                    .withEndAction(() -> {
                        previewBox.setVisibility(View.GONE);
                        previewBox.setTranslationX(0f);
                    })
                    .start();
        }

        // 同步顶栏返回动画
        if (layoutHeaderSub != null) {
            layoutHeaderSub.animate()
                    .translationX(headerShift)
                    .alpha(0f)
                    .setDuration(220L)
                    .setInterpolator(interpolator)
                    .withLayer()
                    .withEndAction(() -> {
                        layoutHeaderSub.setVisibility(View.GONE);
                        layoutHeaderSub.setTranslationX(0f);
                        layoutHeaderSub.setAlpha(1.0f);
                    })
                    .start();
        }
        if (tvSettingsTabTitle != null) {
            tvSettingsTabTitle.animate()
                    .translationX(0f)
                    .alpha(1.0f)
                    .setDuration(duration)
                    .setInterpolator(interpolator)
                    .withLayer()
                    .start();
        }
    }

    private void cancelActiveAnimations() {
        final View mainView = (layoutMainSettings != null) ? layoutMainSettings : (mainPage != null ? mainPage.getRootView() : null);
        final View subView = (genericSubPage != null) ? genericSubPage.getRootView() : null;
        final View previewBox = (genericSubPage != null) ? genericSubPage.getCardPreviewBox() : (pageSettings != null ? pageSettings.findViewById(R.id.card_preview_box) : null);

        if (mainView != null) mainView.animate().cancel();
        if (subView != null) subView.animate().cancel();
        if (previewBox != null) previewBox.animate().cancel();
        if (layoutHeaderSub != null) layoutHeaderSub.animate().cancel();
        if (tvSettingsTabTitle != null) tvSettingsTabTitle.animate().cancel();
        if (btnScopeDropdownTab != null) btnScopeDropdownTab.animate().cancel();
        if (btnSettingsResetTab != null) btnSettingsResetTab.animate().cancel();
        if (btnSettingsCacheRefreshTab != null) btnSettingsCacheRefreshTab.animate().cancel();
        isTransitioning = false;
    }


    public void updateHeaderUi() {
        updateHeaderUi(false);
    }

    public void updateHeaderUi(boolean animate) {
        boolean inSub = isInSubPage();
        cancelHeaderAnimations();

        if (layoutHeaderSub != null && tvSettingsTabTitle != null) {
            float density = activity.getResources().getDisplayMetrics().density;
            float headerShift = 32f * density;
            FastOutSlowInInterpolator interpolator = new FastOutSlowInInterpolator();

            if (!animate) {
                if (inSub) {
                    if (currentCategory != null && tvSettingsSubTitle != null) {
                        tvSettingsSubTitle.setText(currentCategory.getTitleRes());
                    }
                    tvSettingsTabTitle.setVisibility(View.GONE);
                    tvSettingsTabTitle.setTranslationX(0f);
                    tvSettingsTabTitle.setAlpha(1.0f);

                    layoutHeaderSub.setVisibility(View.VISIBLE);
                    layoutHeaderSub.setTranslationX(0f);
                    layoutHeaderSub.setAlpha(1.0f);
                } else {
                    tvSettingsTabTitle.setVisibility(View.VISIBLE);
                    tvSettingsTabTitle.setTranslationX(0f);
                    tvSettingsTabTitle.setAlpha(1.0f);
                    tvSettingsTabTitle.setText(R.string.settings_title);

                    layoutHeaderSub.setVisibility(View.GONE);
                    layoutHeaderSub.setTranslationX(0f);
                    layoutHeaderSub.setAlpha(1.0f);
                }
            } else {
                if (inSub) {
                    if (currentCategory != null && tvSettingsSubTitle != null) {
                        tvSettingsSubTitle.setText(currentCategory.getTitleRes());
                    }
                    layoutHeaderSub.setVisibility(View.VISIBLE);
                    layoutHeaderSub.setTranslationX(headerShift);
                    layoutHeaderSub.setAlpha(0f);
                    layoutHeaderSub.animate()
                            .translationX(0f)
                            .alpha(1.0f)
                            .setDuration(280L)
                            .setInterpolator(interpolator)
                            .withLayer()
                            .start();

                    tvSettingsTabTitle.setVisibility(View.VISIBLE);
                    tvSettingsTabTitle.animate()
                            .translationX(-headerShift * 0.75f)
                            .alpha(0f)
                            .setDuration(220L)
                            .setInterpolator(interpolator)
                            .withLayer()
                            .withEndAction(() -> {
                                tvSettingsTabTitle.setVisibility(View.GONE);
                                tvSettingsTabTitle.setTranslationX(0f);
                            })
                            .start();
                } else {
                    tvSettingsTabTitle.setVisibility(View.VISIBLE);
                    tvSettingsTabTitle.setText(R.string.settings_title);
                    tvSettingsTabTitle.setTranslationX(-headerShift * 0.75f);
                    tvSettingsTabTitle.setAlpha(0f);
                    tvSettingsTabTitle.animate()
                            .translationX(0f)
                            .alpha(1.0f)
                            .setDuration(260L)
                            .setInterpolator(interpolator)
                            .withLayer()
                            .start();

                    layoutHeaderSub.setVisibility(View.VISIBLE);
                    layoutHeaderSub.animate()
                            .translationX(headerShift)
                            .alpha(0f)
                            .setDuration(220L)
                            .setInterpolator(interpolator)
                            .withLayer()
                            .withEndAction(() -> {
                                layoutHeaderSub.setVisibility(View.GONE);
                                layoutHeaderSub.setTranslationX(0f);
                                layoutHeaderSub.setAlpha(1.0f);
                            })
                            .start();
                }
            }
        } else {
            // 兼容旧布局或模拟测试的 Fallback 处理
            if (btnSettingsTabBack != null) {
                btnSettingsTabBack.setVisibility(inSub ? View.VISIBLE : View.GONE);
                btnSettingsTabBack.setAlpha(1.0f);
            }
            if (tvSettingsTabTitle != null) {
                String targetTitle = (currentCategory != null) ? currentCategory.getTitle(activity) : activity.getString(R.string.settings_title);
                tvSettingsTabTitle.setText(targetTitle);
                tvSettingsTabTitle.setAlpha(1.0f);
            }
        }
    }

    private void cancelHeaderAnimations() {
        if (layoutHeaderSub != null) layoutHeaderSub.animate().cancel();
        if (tvSettingsTabTitle != null) tvSettingsTabTitle.animate().cancel();
        if (btnSettingsTabBack != null) btnSettingsTabBack.animate().cancel();
    }

    public boolean handleBackPress() {
        if (isTransitioning) {
            cancelActiveAnimations();
            navigateBackToMain(false);
            return true;
        }
        if (isInSubPage()) {
            navigateBackToMain(true);
            return true;
        }
        return false;
    }

    public boolean isInSubPage() {
        return currentCategory != null;
    }

    @Nullable
    public SettingsCategory getCurrentCategory() {
        return currentCategory;
    }

    public void startSettingsPage(String targetPage) {
        if (targetPage == null) return;
        for (SettingsCategory sc : SettingsCategory.values()) {
            if (sc.name().equalsIgnoreCase(targetPage) || sc.getTitle(activity).equalsIgnoreCase(targetPage)) {
                navigateToCategory(sc);
                return;
            }
        }
        if ("READING".equalsIgnoreCase(targetPage)) {
            navigateToCategory(SettingsCategory.TEXT_DISPLAY);
        } else if ("TRANSLATION".equalsIgnoreCase(targetPage)) {
            navigateToCategory(SettingsCategory.TRANS_DISPLAY_STYLE);
        } else if ("OTHER".equalsIgnoreCase(targetPage)) {
            navigateToCategory(SettingsCategory.SYSTEM);
        }
    }

    public void setSettingsScope(SettingScope newScope) {
        if (scopeCoordinator != null) {
            scopeCoordinator.setScope(newScope);
            currentSettingsScope = scopeCoordinator.getCurrentScope();
        }
    }

    public void updateSettingsTabScopeUi() {
        if (scopeCoordinator != null) {
            boolean allowWorkInfo = (currentCategory == SettingsCategory.AI_CONFIG);
            scopeCoordinator.setWorkInfoOptionVisible(allowWorkInfo);
            if (!allowWorkInfo && scopeCoordinator.getCurrentScope() == SettingScope.WORK_INFO) {
                scopeCoordinator.setScope(SettingScope.GLOBAL);
                currentSettingsScope = SettingScope.GLOBAL;
            } else {
                scopeCoordinator.syncDropdownUi();
                scopeCoordinator.syncToggles();
                scopeCoordinator.updateBanners();
            }
        }
        if (cardCategoryOther != null) {
            cardCategoryOther.setVisibility(View.VISIBLE);
        }
        if (btnScopeDropdownTab != null) {
            if (currentCategory == SettingsCategory.APP_CACHE || currentCategory == SettingsCategory.SEARCH) {
                btnScopeDropdownTab.setVisibility(View.GONE);
            }
        }
    }

    public void showSelectSettingsShelfDialog() {
        if (scopeCoordinator != null) {
            scopeCoordinator.showShelfSelectorDialog();
        }
    }

    public void showSelectSettingsBookDialog() {
        if (scopeCoordinator != null) {
            scopeCoordinator.showBookPickerDialog();
        }
    }

    public void selectScope(String scopeStr) {
        if ("GLOBAL".equalsIgnoreCase(scopeStr)) {
            setSettingsScope(SettingScope.GLOBAL);
        } else if ("SHELF".equalsIgnoreCase(scopeStr)) {
            setSettingsScope(SettingScope.SHELF);
        } else if ("SINGLE_BOOK".equalsIgnoreCase(scopeStr)) {
            setSettingsScope(SettingScope.SINGLE_BOOK);
        } else if ("WORK_INFO".equalsIgnoreCase(scopeStr)) {
            setSettingsScope(currentCategory == SettingsCategory.AI_CONFIG
                    ? SettingScope.WORK_INFO
                    : SettingScope.GLOBAL);
        }
    }

    public void pickBookIndex(int idx) {
        List<ShelfBookPickerItem> all = ShelfBookPickerDialog.loadAllLibraryBooks(activity);
        if (idx >= 0 && idx < all.size()) {
            ShelfBookPickerItem item = all.get(idx);
            currentSettingsBookUri = Uri.parse(item.uri);
            currentSettingsBookTitle = item.title;
            Shelf realShelf = shelfManager.getShelfForBook(item.uri);
            if (realShelf != null) {
                currentSettingsShelfId = realShelf.getId();
                currentSettingsShelfName = realShelf.getName();
            }
            if (scopeCoordinator != null) {
                scopeCoordinator.setBookTarget(currentSettingsBookUri, currentSettingsBookTitle);
                if (currentSettingsShelfId != null) {
                    scopeCoordinator.setShelfTarget(currentSettingsShelfId, currentSettingsShelfName);
                }
                scopeCoordinator.setScope(SettingScope.SINGLE_BOOK);
            }
        }
    }

    public void handleSettingsResult(Intent data) {
        if (data != null && scopeCoordinator != null) {
            String scopeStr = data.getStringExtra(SettingsActivity.EXTRA_INITIAL_SCOPE);
            if (scopeStr != null) {
                try {
                    SettingScope incomingScope = SettingScope.valueOf(scopeStr);
                    if (incomingScope == SettingScope.WORK_INFO && currentCategory != SettingsCategory.AI_CONFIG) {
                        incomingScope = SettingScope.GLOBAL;
                    }
                    scopeCoordinator.setScope(incomingScope);
                } catch (Exception ignored) {}
            }
            String shelfId = data.getStringExtra(SettingsActivity.EXTRA_SHELF_ID);
            String shelfName = data.getStringExtra(SettingsActivity.EXTRA_SHELF_NAME);
            if (shelfId != null) {
                scopeCoordinator.setShelfTarget(shelfId, shelfName);
            }
            String uriStr = data.getStringExtra(SettingsActivity.EXTRA_FILE_URI);
            String title = data.getStringExtra(SettingsActivity.EXTRA_FILE_TITLE);
            if (uriStr != null) {
                scopeCoordinator.setBookTarget(Uri.parse(uriStr), title);
            }
        }
        updateSettingsTabScopeUi();
    }

    public void handlePromptResult(Intent data) {
        boolean updated = PromptViewTemplate.applyPromptResult(settingsManager, scopeCoordinator, data, activity);
        updated |= Ao3OfficialLinkTemplateActivity.applyTemplateResult(settingsManager, scopeCoordinator, data);
        if (updated) {
            refreshCurrentPage();
        }
    }

    private void requestImportFile(@NonNull SettingKey targetKey, @NonNull SettingContext targetContext) {
        pendingImportKey = targetKey;
        if (targetKey == SettingKey.READER_BG_IMAGE || targetKey == SettingKey.AO3_CARD_BG_IMAGE) {
            if (backgroundGalleryLauncher != null) {
                try {
                    backgroundGalleryLauncher.launch(ReaderBackgroundManager.createGalleryPickerIntent());
                } catch (ActivityNotFoundException e) {
                    backgroundGalleryLauncher.launch(ReaderBackgroundManager.createFallbackImageGetContentIntent());
                }
            }
        } else if (fontPickerLauncher != null) {
            fontPickerLauncher.launch(CustomFontManager.FONT_PICKER_MIME_TYPES);
        }
    }

    public void handleFontPicked(@Nullable Uri uri) {
        SettingKey key = pendingImportKey != null ? pendingImportKey : SettingKey.FONT_FAMILY;
        pendingImportKey = null;
        if (uri == null) return;
        SettingContext ctx = (scopeCoordinator != null)
                ? scopeCoordinator.getCurrentSettingContext()
                : SettingContext.global();
        CustomFontManager.importAndApplyAsync(activity, uri, settingsManager, key, ctx, this::refreshCurrentPage);
    }

    public void handleBackgroundImagePicked(@Nullable Uri uri) {
        SettingKey key = pendingImportKey != null ? pendingImportKey : SettingKey.READER_BG_IMAGE;
        pendingImportKey = null;
        if (uri == null) return;
        SettingContext ctx = (scopeCoordinator != null)
                ? scopeCoordinator.getCurrentSettingContext()
                : SettingContext.global();
        ReaderBackgroundManager.importAndApplyAsync(activity, uri, settingsManager, key, ctx, this::refreshCurrentPage);
    }

    @Override
    public void onScopeChanged(SettingScope newScope) {
        currentSettingsScope = newScope;
        refreshCurrentPage();
    }

    @Override
    public void onScopeTargetChanged() {
        if (scopeCoordinator != null) {
            currentSettingsShelfId = scopeCoordinator.getCurrentShelfId();
            currentSettingsShelfName = scopeCoordinator.getCurrentShelfName();
            currentSettingsBookUri = scopeCoordinator.getCurrentBookUri();
            currentSettingsBookTitle = scopeCoordinator.getCurrentBookTitle();
        }
        refreshCurrentPage();
    }



    public void onTabSelected() {
        updateSettingsTabScopeUi();
        refreshAppCachePage();
    }

    public void onResume() {
        updateSettingsTabScopeUi();
        refreshAppCachePage();
        if (currentCategory == SettingsCategory.TEXT_DISPLAY || currentCategory == SettingsCategory.SEARCH) {
            refreshCurrentPage();
        }
    }

    private void refreshAppCachePage() {
        if (currentCategory == SettingsCategory.APP_CACHE && genericSubPage != null) {
            genericSubPage.refreshUi();
        }
    }

    private void refreshCurrentPage() {
        if (currentCategory == SettingsCategory.SEARCH && splitSubPage != null) {
            splitSubPage.refreshUi();
        } else if (currentCategory != null && genericSubPage != null) {
            genericSubPage.refreshUi();
        } else if (mainPage != null && scopeCoordinator != null) {
            mainPage.updateCategoryVisibility(scopeCoordinator.getCurrentScope());
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        if (pageSettings == null) return;

        pageSettings.setBackgroundColor(palette.primaryBg);

        if (layoutTabContainer != null) {
            layoutTabContainer.setBackgroundColor(palette.primaryBg);
        }
        if (layoutMainSettings != null) {
            layoutMainSettings.setBackgroundColor(palette.primaryBg);
        }

        View appBar = pageSettings.findViewById(R.id.app_bar_settings_tab);
        if (appBar != null) {
            appBar.setBackgroundColor(palette.barBg);
        }

        View divider = pageSettings.findViewById(R.id.divider_settings_tab);
        if (divider != null) {
            divider.setBackgroundColor(palette.divider);
        }

        if (tvSettingsTabTitle != null) {
            tvSettingsTabTitle.setTextColor(palette.primaryText);
        }

        if (tvSettingsSubTitle != null) {
            tvSettingsSubTitle.setTextColor(palette.primaryText);
        }

        if (btnSettingsTabBack != null) {
            btnSettingsTabBack.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }

        if (btnSettingsResetTab != null) {
            btnSettingsResetTab.setTextColor(palette.accent);
        }

        if (btnSettingsCacheRefreshTab != null) {
            btnSettingsCacheRefreshTab.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }

        if (scopeCoordinator != null) {
            scopeCoordinator.applyTheme(palette);
        }

        if (mainPage != null) mainPage.applyTheme(palette);
        if (genericSubPage != null) genericSubPage.applyTheme(palette);
        if (splitSubPage != null) splitSubPage.applyTheme(palette);
    }
}
