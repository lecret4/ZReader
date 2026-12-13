package io.github.lecret4.zreader;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.ReaderActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.ui.SettingsTabController;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.ui.ShelfPageController;
import io.github.lecret4.zreader.storage.Ao3CacheData;
import io.github.lecret4.zreader.storage.Ao3ScrollPosition;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;
import io.github.lecret4.zreader.theme.ReaderThemeHelper;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;

import java.util.List;

import androidx.annotation.NonNull;

/**
 * ZReader 主界面 Activity (MainActivity)
 * 职责：
 * 1. 托管应用底部四大导航 Tab (书架、AO3、设置、我的)；
 * 2. 调度 ShelfPageController 与 SettingsTabController 等子页面控制器；
 * 3. 承接系统文件选取器 (Document Picker) 授权并安全委托给书架控制器；
 * 4. 接入 Themable 架构，支持 App 主题全局响应与系统栏变色。
 */
public class MainActivity extends BaseActivity implements ShelfPageController.FilePickerRequester, Themable {

    public static final int TAB_SHELF = 0;
    public static final int TAB_AO3 = 1;
    public static final int TAB_SETTINGS = 2;
    public static final int TAB_PROFILE = 3;

    public static final String EXTRA_SKIP_RESUME_READING = "extra_skip_resume_reading";
    public static final String ACTION_APPLY_AO3_FILTER = "action_apply_ao3_filter";
    public static final String EXTRA_AO3_FILTER_TARGET_TYPE = "extra_ao3_filter_target_type";
    public static final String EXTRA_AO3_FILTER_TARGET_VALUE = "extra_ao3_filter_target_value";
    public static final String EXTRA_AO3_FILTER_OVERRIDE = "extra_ao3_filter_override";
    public static final String EXTRA_AO3_FILTER_SEARCH_IMMEDIATELY = "extra_ao3_filter_search_immediately";
    private static final String STATE_CURRENT_TAB = "state_current_tab";
    private static final String STATE_SETTINGS_CATEGORY = "state_settings_category";

    private int currentTab = TAB_SHELF;

    // 底部导航栏与全屏控制视图
    private View mainRootContainer;
    private View phoneAppViewport;
    private View bottomNavClipContainer;
    private View bottomNavContainer;
    private View viewMainStatusBarBg;
    private View viewMainNavBarBg;
    private LinearLayout btnNavShelf;
    private LinearLayout btnNavAo3;
    private LinearLayout btnNavSettings;
    private LinearLayout btnNavProfile;

    // 边到边边距与浏览页全屏状态
    private int lastStatusBarInset = 0;
    private int lastNavBarInset = 0;
    private int lastImeBottom = 0;
    private boolean isAo3Fullscreen = false;
    private boolean isAo3StickyHeaderVisible = false;
    private boolean ao3FullscreenHideStatusBar = true;
    private boolean ao3FullscreenTransparentStatusBar = true;
    private boolean ao3FullscreenHideNavBar = true;
    private float fullscreenProgress = 0f;
    private ValueAnimator fullscreenAnimator;
    private boolean fullscreenAnimatorCancelled = false;
    private ImageView ivNavShelf;
    private ImageView ivNavAo3;
    private ImageView ivNavSettings;
    private ImageView ivNavProfile;
    private TextView tvNavShelf;
    private TextView tvNavAo3;
    private TextView tvNavSettings;
    private TextView tvNavProfile;

    // 四大页面容器
    private View pageShelf;
    private View pageAo3;
    private View pageSettings;
    private View pageProfile;

    // 子页面控制器
    private ShelfPageController shelfPageController;
    private SettingsTabController settingsTabController;
    private long lastBackPressTime = 0L;
    private io.github.lecret4.zreader.ao3.ui.Ao3PageController ao3PageController;
    private io.github.lecret4.zreader.profile.ui.ProfilePageController profilePageController;
    private ThemePalette currentPalette;
    private final Themable browseThemeObserver = new Themable() {
        @NonNull
        @Override
        public ThemeScope getThemeScope() {
            return ThemeScope.ao3Browse();
        }

        @Override
        public void applyTheme(@NonNull ThemePalette palette) {
            if (currentTab == TAB_AO3) {
                applyChromePalette(palette);
            }
        }
    };

    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<Intent> settingsPageLauncher;
    private ActivityResultLauncher<Intent> promptLauncher;
    private ActivityResultLauncher<String[]> fontPickerLauncher;
    private ActivityResultLauncher<Intent> backgroundGalleryLauncher;
    private String pendingAddShelfId = null;
    private boolean mainUiInitialized = false;
    private boolean waitingForResumeAfterAutoLaunch = false;
    private boolean readyToInitUiOnReturn = false;
    private boolean skipNextResumeShelfReload = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // ActivityResultLauncher 必须在 CREATED 阶段注册，避免延迟初始化主界面后触发状态异常
        initLaunchers();
        setupBackNavigation();

        Intent launchIntent = getIntent();
        if (savedInstanceState == null && tryResumeLastReading(launchIntent)) {
            return;
        }

        initMainUi(launchIntent, savedInstanceState);
    }

    private boolean tryResumeLastReading(@Nullable Intent launchIntent) {
        if (launchIntent != null) {
            if ("switch_tab".equals(launchIntent.getAction())
                    || ACTION_APPLY_AO3_FILTER.equals(launchIntent.getAction())) {
                return false;
            }
            if (launchIntent.getBooleanExtra(EXTRA_SKIP_RESUME_READING, false)) {
                return false;
            }
            String action = launchIntent.getAction();
            if (action != null && !Intent.ACTION_MAIN.equals(action)) {
                return false;
            }
        }

        PreferencesStore.ActiveReadingSession session = PreferencesStore.loadAutoResumeSessionFast(this);
        if (session == null) {
            return false;
        }

        Intent readerIntent = new Intent(this, ReaderActivity.class);
        readerIntent.putExtra(ReaderActivity.EXTRA_FILE_URI, session.fileUri);
        if (session.fileTitle != null) {
            readerIntent.putExtra(ReaderActivity.EXTRA_FILE_TITLE, session.fileTitle);
        }
        if (session.shelfId != null && !session.shelfId.trim().isEmpty()) {
            readerIntent.putExtra(ReaderActivity.EXTRA_SHELF_ID, session.shelfId);
        }
        readerIntent.putExtra(ReaderActivity.EXTRA_SHELF_ID_RESOLVED, true);
        readerIntent.putExtra(ReaderActivity.EXTRA_ADULT_WARNING_CONFIRMED, session.adultConfirmed);
        readerIntent.putExtra(ReaderActivity.EXTRA_FROM_AUTO_RESUME, true);

        waitingForResumeAfterAutoLaunch = true;
        readyToInitUiOnReturn = false;
        startActivity(readerIntent);
        overridePendingTransition(0, 0);
        return true;
    }

    private void initMainUi(@Nullable Intent intent) {
        initMainUi(intent, null);
    }

    private void initMainUi(@Nullable Intent intent, @Nullable Bundle savedInstanceState) {
        if (mainUiInitialized) {
            return;
        }
        mainUiInitialized = true;
        waitingForResumeAfterAutoLaunch = false;
        readyToInitUiOnReturn = false;

        AppServices.init(this);
        // 进入主界面后即离开直接恢复阅读态，清除遗留会话避免日后重开设置时误触发旧记录
        StorageManager.getInstance(this).clearActiveReadingSession();

        setContentView(R.layout.activity_main);

        initSystemUi();
        initViews();
        initPageControllers();
        setupNavigationListeners();

        int initialTab = (savedInstanceState != null)
                ? savedInstanceState.getInt(STATE_CURRENT_TAB, TAB_SHELF)
                : TAB_SHELF;
        switchTab(initialTab);
        if (savedInstanceState != null && initialTab == TAB_SETTINGS && settingsTabController != null) {
            String catName = savedInstanceState.getString(STATE_SETTINGS_CATEGORY);
            if (catName != null && !catName.isEmpty()) {
                try {
                    io.github.lecret4.zreader.settings.definition.SettingsCategory cat =
                            io.github.lecret4.zreader.settings.definition.SettingsCategory.valueOf(catName);
                    settingsTabController.navigateToCategory(cat, false);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        skipNextResumeShelfReload = true;

        handleIntent(intent);
        ThemeManager.getInstance(this).register(this);
        ThemeManager.getInstance(this).register(browseThemeObserver);

        android.os.Looper.myQueue().addIdleHandler(() -> {
            if (!isFinishing() && !isDestroyed()) {
                ensureSettingsTabInitialized();
                warmupAo3FirstScreenCacheAsync();
            }
            return false;
        });
    }

    private void warmupAo3FirstScreenCacheAsync() {
        if (ao3PageController != null) {
            return;
        }
        final Context appCtx = getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                Ao3CacheData cache = StorageManager.getInstance(appCtx).loadAo3Cache();
                if (cache.isEmpty()) {
                    return;
                }
                SettingManager sm = AppServices.getSettingManager();
                if (sm == null) {
                    sm = SettingManager.getInstance(appCtx);
                }
                if (sm == null || !Boolean.TRUE.equals(sm.get(SettingKey.AO3_TRANSLATION_ENABLED))) {
                    return;
                }
                Ao3ScrollPosition pos = cache.getScrollPosition();
                int anchorStart = (pos != null && pos.getFirstVisibleItemPosition() >= 0)
                        ? pos.getFirstVisibleItemPosition()
                        : 0;
                List<Ao3WorkItem> firstScreenWorks = Ao3DataManager.selectFirstScreenWorks(cache.getWorks(), anchorStart);
                TranslationCoordinator.getInstance().warmCacheForUnits(firstScreenWorks, SettingContext.workInfo());
            } catch (Throwable ignored) {
            }
        }, "Ao3CacheWarmup");
        t.setDaemon(true);
        t.start();
    }

    private void initSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                getWindow().setAttributes(lp);
            }
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    private void initViews() {
        mainRootContainer = findViewById(R.id.main_root_container);
        phoneAppViewport = findViewById(R.id.phone_app_viewport);
        bottomNavClipContainer = findViewById(R.id.bottom_nav_clip_container);
        bottomNavContainer = findViewById(R.id.bottom_nav_container);
        if (bottomNavClipContainer != null) {
            bottomNavClipContainer.setClipToOutline(true);
        }
        viewMainStatusBarBg = findViewById(R.id.view_main_status_bar_bg);
        viewMainNavBarBg = findViewById(R.id.view_main_nav_bar_bg);

        btnNavShelf = findViewById(R.id.btn_nav_shelf);
        btnNavAo3 = findViewById(R.id.btn_nav_ao3);
        btnNavSettings = findViewById(R.id.btn_nav_settings);
        btnNavProfile = findViewById(R.id.btn_nav_profile);

        ivNavShelf = findViewById(R.id.iv_nav_shelf);
        ivNavAo3 = findViewById(R.id.iv_nav_ao3);
        ivNavSettings = findViewById(R.id.iv_nav_settings);
        ivNavProfile = findViewById(R.id.iv_nav_profile);

        tvNavShelf = findViewById(R.id.tv_nav_shelf);
        tvNavAo3 = findViewById(R.id.tv_nav_ao3);
        tvNavSettings = findViewById(R.id.tv_nav_settings);
        tvNavProfile = findViewById(R.id.tv_nav_profile);

        pageShelf = findViewById(R.id.page_shelf);

        setupWindowInsetsListener();
    }

    private void setupWindowInsetsListener() {
        if (mainRootContainer == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(mainRootContainer, (v, insets) -> {
            Insets sysBars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets stableBars = insets.getInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());

            int effectiveTop = Math.max(sysBars.top, stableBars.top);
            if (effectiveTop > 0) {
                lastStatusBarInset = effectiveTop;
            }
            int effectiveBottom = Math.max(sysBars.bottom, stableBars.bottom);
            boolean expectHiddenNav = currentTab == TAB_AO3
                    && ao3FullscreenHideNavBar
                    && (isAo3Fullscreen || (fullscreenAnimator != null && fullscreenAnimator.isRunning()));
            if (effectiveBottom > 0 || !expectHiddenNav) {
                lastNavBarInset = effectiveBottom;
            }
            lastImeBottom = ime.bottom;

            applyMainChromeLayout();
            return insets;
        });
        ViewCompat.requestApplyInsets(mainRootContainer);
        mainRootContainer.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int newHeight = bottom - top;
            if (newHeight > 0 && ao3PageController != null) {
                ao3PageController.setFullViewportHeight(newHeight);
            }
            if (newHeight != (oldBottom - oldTop)) {
                syncAo3BackToTopPosition();
            }
        });
        if (phoneAppViewport != null) {
            phoneAppViewport.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (bottom != oldBottom) {
                    syncAo3BackToTopPosition();
                }
            });
        }
    }

    private void initLaunchers() {
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null && shelfPageController != null) {
                            shelfPageController.onFilePicked(uri, pendingAddShelfId);
                        }
                    }
                    pendingAddShelfId = null;
                }
        );

        settingsPageLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        if (settingsTabController != null) {
                            settingsTabController.handleSettingsResult(result.getData());
                        }
                    }
                }
        );

        promptLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        if (settingsTabController != null) {
                            settingsTabController.handlePromptResult(result.getData());
                        }
                    }
                }
        );

        fontPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null && settingsTabController != null) {
                        settingsTabController.handleFontPicked(uri);
                    }
                }
        );

        backgroundGalleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                        if (settingsTabController != null) {
                            settingsTabController.handleBackgroundImagePicked(result.getData().getData());
                        }
                    }
                }
        );
    }

    private void initPageControllers() {
        shelfPageController = new ShelfPageController(this, pageShelf, this);
    }

    private void ensureAo3PageInitialized() {
        if (ao3PageController != null) return;
        if (pageAo3 == null) {
            ViewStub stub = findViewById(R.id.stub_page_ao3);
            if (stub != null) {
                pageAo3 = stub.inflate();
            } else {
                pageAo3 = findViewById(R.id.page_ao3);
            }
        }
        if (pageAo3 != null) {
            pageAo3.setBackgroundColor(ThemeManager.getInstance(this).resolveAo3BrowsePalette().primaryBg);
            ao3PageController = new io.github.lecret4.zreader.ao3.ui.Ao3PageController(this, pageAo3);
            ao3PageController.setStatusBarInset(lastStatusBarInset);
            if (mainRootContainer != null && mainRootContainer.getHeight() > 0) {
                ao3PageController.setFullViewportHeight(mainRootContainer.getHeight());
            }
            ao3PageController.setFullscreenHost(new io.github.lecret4.zreader.ao3.ui.Ao3PageController.FullscreenHost() {
                @Override
                public void onAo3FullscreenStateChanged(boolean fullscreen,
                                                        boolean hideStatusBar,
                                                        boolean transparentStatusBar,
                                                        boolean hideNavBar,
                                                        boolean animate) {
                    applyAo3FullscreenState(fullscreen, hideStatusBar, transparentStatusBar, hideNavBar, animate);
                }

                @Override
                public void onAo3StickyFilterBarVisibilityChanged(boolean visible) {
                    applyAo3StickyHeaderVisibility(visible);
                }
            });
            if (currentTab != TAB_AO3) {
                pageAo3.setVisibility(View.GONE);
            }
        }
    }

    private void ensureSettingsTabInitialized() {
        if (settingsTabController != null) return;
        if (pageSettings == null) {
            ViewStub stub = findViewById(R.id.stub_page_settings);
            if (stub != null) {
                pageSettings = stub.inflate();
            } else {
                pageSettings = findViewById(R.id.page_settings);
            }
        }
        if (pageSettings != null) {
            settingsTabController = new SettingsTabController(this, pageSettings, promptLauncher, settingsPageLauncher, fontPickerLauncher, backgroundGalleryLauncher);
            if (currentTab != TAB_SETTINGS) {
                pageSettings.setVisibility(View.GONE);
            }
        }
    }

    private void ensureProfilePageInitialized() {
        if (profilePageController != null) return;
        if (pageProfile == null) {
            ViewStub stub = findViewById(R.id.stub_page_profile);
            if (stub != null) {
                pageProfile = stub.inflate();
            } else {
                pageProfile = findViewById(R.id.page_profile);
            }
        }
        if (pageProfile != null) {
            if (currentPalette != null) {
                pageProfile.setBackgroundColor(currentPalette.primaryBg);
            }
            profilePageController = new io.github.lecret4.zreader.profile.ui.ProfilePageController(this, pageProfile);
            if (currentTab != TAB_PROFILE) {
                pageProfile.setVisibility(View.GONE);
            }
        }
    }

    private void setupNavigationListeners() {
        btnNavShelf.setOnClickListener(v -> switchTab(TAB_SHELF));
        btnNavAo3.setOnClickListener(v -> {
            if (currentTab == TAB_AO3) {
                if (ao3PageController != null) {
                    ao3PageController.onBrowseTabReclicked();
                }
            } else {
                switchTab(TAB_AO3);
            }
        });
        btnNavSettings.setOnClickListener(v -> {
            if (currentTab == TAB_SETTINGS && settingsTabController != null && settingsTabController.isInSubPage()) {
                settingsTabController.handleBackPress();
            } else {
                switchTab(TAB_SETTINGS);
            }
        });
        btnNavProfile.setOnClickListener(v -> switchTab(TAB_PROFILE));
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentTab == TAB_SHELF && shelfPageController != null && shelfPageController.handleBackPressed()) {
                    return;
                }
                if (currentTab == TAB_AO3 && ao3PageController != null && ao3PageController.handleBackPressed()) {
                    return;
                }
                if (currentTab == TAB_SETTINGS && settingsTabController != null && settingsTabController.handleBackPress()) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastBackPressTime <= 3000) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                } else {
                    lastBackPressTime = now;
                    Toast.makeText(MainActivity.this, R.string.exit_press_again_toast, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @Nullable
    public SettingsTabController getSettingsTabController() {
        ensureSettingsTabInitialized();
        return settingsTabController;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!mainUiInitialized) {
            initMainUi(intent);
            return;
        }
        handleIntent(intent);
    }

    private void handleIntent(@Nullable Intent intent) {
        if (intent == null) return;
        if ("switch_tab".equals(intent.getAction())) {
            int targetTab = intent.getIntExtra("tab", TAB_SHELF);
            if (targetTab == TAB_SHELF && settingsTabController != null && settingsTabController.isInSubPage()) {
                settingsTabController.handleBackPress();
            }
            switchTab(targetTab);
        } else if (ACTION_APPLY_AO3_FILTER.equals(intent.getAction())) {
            String targetType = intent.getStringExtra(EXTRA_AO3_FILTER_TARGET_TYPE);
            String targetValue = intent.getStringExtra(EXTRA_AO3_FILTER_TARGET_VALUE);
            boolean isOverride = intent.getBooleanExtra(EXTRA_AO3_FILTER_OVERRIDE, false);
            boolean searchImmediately = intent.getBooleanExtra(EXTRA_AO3_FILTER_SEARCH_IMMEDIATELY, false);
            switchTab(TAB_AO3);
            if (ao3PageController != null && targetType != null && targetValue != null) {
                ao3PageController.applyExternalFilterAction(targetType, targetValue, isOverride, searchImmediately);
            }
        }
    }

    public void switchTab(int tabIndex) {
        if (currentTab == TAB_AO3 && tabIndex != TAB_AO3) {
            if (ao3PageController != null) {
                ao3PageController.exitFullscreen(false);
                ao3PageController.onTabUnselected();
            }
            resetAo3FullscreenImmediate();
        }
        currentTab = tabIndex;
        lastBackPressTime = 0L;

        boolean settingsWasUninitialized = (settingsTabController == null);
        if (tabIndex == TAB_AO3) {
            ensureAo3PageInitialized();
        } else if (tabIndex == TAB_SETTINGS) {
            ensureSettingsTabInitialized();
        } else if (tabIndex == TAB_PROFILE) {
            ensureProfilePageInitialized();
        }

        if (pageShelf != null) pageShelf.setVisibility(tabIndex == TAB_SHELF ? View.VISIBLE : View.GONE);
        if (pageAo3 != null) pageAo3.setVisibility(tabIndex == TAB_AO3 ? View.VISIBLE : View.GONE);
        if (pageSettings != null) pageSettings.setVisibility(tabIndex == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        if (pageProfile != null) pageProfile.setVisibility(tabIndex == TAB_PROFILE ? View.VISIBLE : View.GONE);

        applyMainChromeLayout();
        applyChromePalette(resolveActiveChromePalette());

        if (tabIndex == TAB_SHELF && shelfPageController != null) {
            shelfPageController.loadBooksForCurrentCategory();
        } else if (tabIndex == TAB_AO3 && ao3PageController != null) {
            ao3PageController.onTabSelected();
        } else if (tabIndex == TAB_SETTINGS && !settingsWasUninitialized && settingsTabController != null) {
            settingsTabController.onTabSelected();
        } else if (tabIndex == TAB_PROFILE && profilePageController != null) {
            profilePageController.onTabSelected();
        }
    }

    private void updateNavItem(ImageView iv, TextView tv, boolean isActive, int activeColor, int inactiveColor) {
        if (iv != null) iv.setColorFilter(isActive ? activeColor : inactiveColor);
        if (tv != null) {
            tv.setTextColor(isActive ? activeColor : inactiveColor);
            tv.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    @Override
    public void requestPickDocument(String targetShelfId) {
        this.pendingAddShelfId = targetShelfId;
        try {
            filePickerLauncher.launch(FileUtils.createOpenDocumentIntent());
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.main_file_picker_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onNavigateToBrowse() {
        switchTab(TAB_AO3);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!mainUiInitialized && readyToInitUiOnReturn) {
            initMainUi(null);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mainUiInitialized && readyToInitUiOnReturn) {
            initMainUi(null);
        }
        if (!mainUiInitialized) {
            return;
        }
        if (skipNextResumeShelfReload) {
            skipNextResumeShelfReload = false;
        } else if (shelfPageController != null) {
            shelfPageController.loadBooksForCurrentCategory();
        }
        if (settingsTabController != null) {
            if (currentTab == TAB_SETTINGS) {
                settingsTabController.onResume();
            } else {
                settingsTabController.updateSettingsTabScopeUi();
            }
        }
        if (ao3PageController != null) {
            ao3PageController.syncInShelfStatus();
            ao3PageController.syncTranslationEnabled();
        }
        if (profilePageController != null) {
            profilePageController.onResume();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_TAB, currentTab);
        if (settingsTabController != null && settingsTabController.getCurrentCategory() != null) {
            outState.putString(STATE_SETTINGS_CATEGORY, settingsTabController.getCurrentCategory().name());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (waitingForResumeAfterAutoLaunch && !mainUiInitialized) {
            readyToInitUiOnReturn = true;
        }
        if (mainUiInitialized && currentTab == TAB_AO3 && ao3PageController != null) {
            ao3PageController.onPause();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mainUiInitialized && currentTab == TAB_AO3 && ao3PageController != null) {
            ao3PageController.onPause();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && mainUiInitialized) {
            syncSystemBarsVisibility();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (fullscreenAnimator != null) {
            fullscreenAnimator.cancel();
            fullscreenAnimator = null;
        }
        if (shelfPageController != null) {
            shelfPageController.onDestroy();
        }
        if (ao3PageController != null) {
            ao3PageController.onDestroy();
        }
        if (profilePageController != null) {
            profilePageController.onDestroy();
        }
        if (mainUiInitialized) {
            ThemeManager.getInstance(this).unregister(browseThemeObserver);
            ThemeManager.getInstance(this).unregister(this);
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;

        if (pageProfile != null) pageProfile.setBackgroundColor(palette.primaryBg);
        applyChromePalette(resolveActiveChromePalette());
        // 各子页面控制器 (Shelf/Settings/Ao3/Profile) 均独立向 ThemeManager 注册监听，无需在此重复驱动 applyTheme
    }

    @NonNull
    private ThemePalette resolveActiveChromePalette() {
        if (currentTab == TAB_AO3) {
            return ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        }
        return currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAppPalette();
    }

    private void applyChromePalette(@NonNull ThemePalette palette) {
        getWindow().getDecorView().setBackgroundColor(palette.primaryBg);
        if (mainRootContainer != null) {
            mainRootContainer.setBackgroundColor(palette.primaryBg);
        }
        ThemeBinder.bindSystemBars(this, palette);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        if (viewMainStatusBarBg != null) {
            viewMainStatusBarBg.setBackgroundColor(palette.barBg);
        }
        if (viewMainNavBarBg != null) {
            viewMainNavBarBg.setBackgroundColor(palette.navBarBg);
        }
        if (bottomNavContainer != null) {
            bottomNavContainer.setBackgroundColor(palette.navBarBg);
        }
        View dividerBottomNav = findViewById(R.id.divider_bottom_nav);
        if (dividerBottomNav != null) {
            dividerBottomNav.setBackgroundColor(palette.divider);
        }
        View bottomBar = findViewById(R.id.bottom_nav_bar);
        if (bottomBar != null) {
            bottomBar.setBackgroundColor(palette.navBarBg);
        }

        int activeColor = palette.accent;
        int inactiveColor = palette.textSecondary;
        updateNavItem(ivNavShelf, tvNavShelf, currentTab == TAB_SHELF, activeColor, inactiveColor);
        updateNavItem(ivNavAo3, tvNavAo3, currentTab == TAB_AO3, activeColor, inactiveColor);
        updateNavItem(ivNavSettings, tvNavSettings, currentTab == TAB_SETTINGS, activeColor, inactiveColor);
        updateNavItem(ivNavProfile, tvNavProfile, currentTab == TAB_PROFILE, activeColor, inactiveColor);
    }

    private void applyAo3FullscreenState(boolean fullscreen,
                                         boolean hideStatusBar,
                                         boolean transparentStatusBar,
                                         boolean hideNavBar,
                                         boolean animate) {
        boolean targetFullscreen = fullscreen && currentTab == TAB_AO3;
        boolean stateChanged = (this.isAo3Fullscreen != targetFullscreen)
                || (this.ao3FullscreenHideStatusBar != hideStatusBar)
                || (this.ao3FullscreenTransparentStatusBar != transparentStatusBar)
                || (this.ao3FullscreenHideNavBar != hideNavBar);

        this.isAo3Fullscreen = targetFullscreen;
        this.ao3FullscreenHideStatusBar = hideStatusBar;
        this.ao3FullscreenTransparentStatusBar = transparentStatusBar;
        this.ao3FullscreenHideNavBar = hideNavBar;
        syncSystemBarsVisibility();

        float targetProgress = targetFullscreen ? 1f : 0f;
        if (fullscreenAnimator != null) {
            fullscreenAnimatorCancelled = true;
            fullscreenAnimator.cancel();
            fullscreenAnimator = null;
        }

        if (!animate || (!stateChanged && Math.abs(fullscreenProgress - targetProgress) < 0.001f)) {
            fullscreenProgress = targetProgress;
            applyMainChromeLayout(true);
            return;
        }

        // 进入全屏时立即放开底层视口边距，退出全屏时在动画结束后再恢复底栏占位，避免动画期间高频 requestLayout 产生缝隙与闪烁
        if (targetFullscreen) {
            updatePhoneViewportLayout(true);
        }
        applyMainChromeLayout(false);

        fullscreenAnimatorCancelled = false;
        fullscreenAnimator = ValueAnimator.ofFloat(fullscreenProgress, targetProgress);
        fullscreenAnimator.setDuration(220L);
        fullscreenAnimator.setInterpolator(new DecelerateInterpolator());
        fullscreenAnimator.addUpdateListener(anim -> {
            fullscreenProgress = (float) anim.getAnimatedValue();
            applyMainChromeLayout(false);
        });
        fullscreenAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!fullscreenAnimatorCancelled) {
                    fullscreenProgress = targetProgress;
                    applyMainChromeLayout(true);
                }
            }
        });
        fullscreenAnimator.start();
    }

    private void resetAo3FullscreenImmediate() {
        if (fullscreenAnimator != null) {
            fullscreenAnimatorCancelled = true;
            fullscreenAnimator.cancel();
            fullscreenAnimator = null;
        }
        isAo3Fullscreen = false;
        fullscreenProgress = 0f;
        syncSystemBarsVisibility();
    }

    private void applyAo3StickyHeaderVisibility(boolean visible) {
        if (this.isAo3StickyHeaderVisible == visible) {
            return;
        }
        this.isAo3StickyHeaderVisible = visible;
        if (currentTab == TAB_AO3 && isAo3Fullscreen) {
            syncSystemBarsVisibility();
        }
    }

    private void syncSystemBarsVisibility() {
        boolean hideStatus = currentTab == TAB_AO3
                && isAo3Fullscreen
                && ao3FullscreenHideStatusBar
                && !isAo3StickyHeaderVisible;
        boolean hideNav = currentTab == TAB_AO3 && isAo3Fullscreen && ao3FullscreenHideNavBar;
        ReaderThemeHelper.updateSystemBars(this, hideStatus, hideNav, false);
    }

    private int resolveBottomNavContentHeight() {
        if (bottomNavContainer != null && bottomNavContainer.getHeight() > 0) {
            return bottomNavContainer.getHeight();
        }
        float density = getResources().getDisplayMetrics().density;
        return Math.round(57f * density);
    }

    private void applyMainChromeLayout() {
        applyMainChromeLayout(fullscreenAnimator == null || !fullscreenAnimator.isRunning());
    }

    private void applyMainChromeLayout(boolean syncViewportMargins) {
        int navContentHeight = resolveBottomNavContentHeight();
        boolean hideNav = (currentTab == TAB_AO3 && ao3FullscreenHideNavBar);

        if (bottomNavClipContainer != null && bottomNavClipContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams clipLp = (ViewGroup.MarginLayoutParams) bottomNavClipContainer.getLayoutParams();
            if (clipLp.bottomMargin != lastNavBarInset) {
                clipLp.bottomMargin = lastNavBarInset;
                bottomNavClipContainer.setLayoutParams(clipLp);
            }
            bottomNavClipContainer.setTranslationY(hideNav ? (lastNavBarInset * fullscreenProgress) : 0f);
            bottomNavClipContainer.setVisibility(fullscreenProgress >= 0.999f ? View.INVISIBLE : View.VISIBLE);
        }

        if (bottomNavContainer != null) {
            bottomNavContainer.setTranslationY(navContentHeight * fullscreenProgress);
        }

        if (viewMainStatusBarBg != null) {
            ViewGroup.LayoutParams sbLp = viewMainStatusBarBg.getLayoutParams();
            if (sbLp != null && sbLp.height != lastStatusBarInset) {
                sbLp.height = lastStatusBarInset;
                viewMainStatusBarBg.setLayoutParams(sbLp);
            }
            boolean fadeOutStatusBarBg = currentTab == TAB_AO3
                    && (ao3FullscreenHideStatusBar || ao3FullscreenTransparentStatusBar);
            float sbAlpha = fadeOutStatusBarBg ? (1f - fullscreenProgress) : 1f;
            viewMainStatusBarBg.setAlpha(sbAlpha);
            viewMainStatusBarBg.setVisibility((lastStatusBarInset > 0 && sbAlpha > 0.01f) ? View.VISIBLE : View.GONE);
        }

        if (viewMainNavBarBg != null) {
            ViewGroup.LayoutParams nbLp = viewMainNavBarBg.getLayoutParams();
            if (nbLp != null && nbLp.height != lastNavBarInset) {
                nbLp.height = lastNavBarInset;
                viewMainNavBarBg.setLayoutParams(nbLp);
            }
            viewMainNavBarBg.setTranslationY(hideNav ? (lastNavBarInset * fullscreenProgress) : 0f);
            viewMainNavBarBg.setAlpha(1f);
            viewMainNavBarBg.setVisibility((lastNavBarInset > 0 && (!hideNav || fullscreenProgress < 0.999f))
                    ? View.VISIBLE : View.GONE);
        }

        if (syncViewportMargins) {
            updatePhoneViewportLayout(currentTab == TAB_AO3 && isAo3Fullscreen);
        }

        if (ao3PageController != null) {
            ao3PageController.setStatusBarInset(lastStatusBarInset);
            if (mainRootContainer != null && mainRootContainer.getHeight() > 0) {
                ao3PageController.setFullViewportHeight(mainRootContainer.getHeight());
            }
            syncAo3BackToTopPosition();
        }
    }

    private void syncAo3BackToTopPosition() {
        if (ao3PageController == null) {
            return;
        }
        if (currentTab != TAB_AO3 || mainRootContainer == null || phoneAppViewport == null) {
            ao3PageController.setBackToTopTranslationY(0f);
            return;
        }
        int rootHeight = mainRootContainer.getHeight();
        int viewportBottom = phoneAppViewport.getBottom();
        if (rootHeight <= 0 || phoneAppViewport.getHeight() <= 0) {
            return;
        }
        int navContentHeight = resolveBottomNavContentHeight();
        float chromeBottomOffset = navContentHeight * (1f - fullscreenProgress)
                + (ao3FullscreenHideNavBar ? (lastNavBarInset * (1f - fullscreenProgress)) : lastNavBarInset);
        float desiredBottomOffset = Math.max(chromeBottomOffset, (float) lastImeBottom);
        float desiredViewportBottom = rootHeight - desiredBottomOffset;
        ao3PageController.setBackToTopTranslationY(desiredViewportBottom - viewportBottom);
    }

    private void updatePhoneViewportLayout(boolean fullscreenActive) {
        if (phoneAppViewport == null || !(phoneAppViewport.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        int navContentHeight = resolveBottomNavContentHeight();
        ViewGroup.MarginLayoutParams vpLp = (ViewGroup.MarginLayoutParams) phoneAppViewport.getLayoutParams();
        int targetTop = (currentTab == TAB_AO3) ? 0 : lastStatusBarInset;
        int baseBottom = fullscreenActive
                ? (ao3FullscreenHideNavBar ? 0 : lastNavBarInset)
                : (navContentHeight + lastNavBarInset);
        int targetBottom = Math.max(baseBottom, lastImeBottom);
        if (vpLp.topMargin != targetTop || vpLp.bottomMargin != targetBottom) {
            vpLp.topMargin = targetTop;
            vpLp.bottomMargin = targetBottom;
            phoneAppViewport.setLayoutParams(vpLp);
        }
    }
}
