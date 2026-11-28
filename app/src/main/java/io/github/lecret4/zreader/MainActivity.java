package io.github.lecret4.zreader;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewStub;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.ReaderActivity;
import io.github.lecret4.zreader.settings.ui.SettingsTabController;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.ui.ShelfPageController;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import androidx.annotation.NonNull;

import java.io.File;

/**
 * ZReader 主界面 Activity (MainActivity)
 * 职责：
 * 1. 托管应用底部四大导航 Tab (书架、AO3、设置、我的)；
 * 2. 调度 ShelfPageController 与 SettingsTabController 等子页面控制器；
 * 3. 承接系统文件选取器 (Document Picker) 授权并安全委托给书架控制器；
 * 4. 接入 Themable 架构，支持 App 主题全局响应与系统栏变色。
 */
public class MainActivity extends AppCompatActivity implements ShelfPageController.FilePickerRequester, Themable {

    public static final int TAB_SHELF = 0;
    public static final int TAB_AO3 = 1;
    public static final int TAB_SETTINGS = 2;
    public static final int TAB_PROFILE = 3;

    public static final String EXTRA_SKIP_RESUME_READING = "extra_skip_resume_reading";

    private int currentTab = TAB_SHELF;

    // 底部导航栏控件
    private LinearLayout btnNavShelf;
    private LinearLayout btnNavAo3;
    private LinearLayout btnNavSettings;
    private LinearLayout btnNavProfile;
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

    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<Intent> settingsPageLauncher;
    private ActivityResultLauncher<Intent> promptLauncher;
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

        initMainUi(launchIntent);
    }

    private boolean tryResumeLastReading(@Nullable Intent launchIntent) {
        if (launchIntent != null) {
            if ("switch_tab".equals(launchIntent.getAction())) {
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

        StorageManager storage = StorageManager.getInstance(this);
        PreferencesStore.ActiveReadingSession session = storage.loadActiveReadingSession();
        if (session == null || !storage.isResumeLastReadingEnabled()) {
            return false;
        }
        File localFile = ShelfBook.resolveLocalFile(session.fileUri);
        if (localFile != null && !localFile.exists()) {
            storage.clearActiveReadingSession();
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
        if (session.fileUri.startsWith("content://") || session.fileUri.startsWith("file://")) {
            readerIntent.setData(Uri.parse(session.fileUri));
            readerIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        }

        waitingForResumeAfterAutoLaunch = true;
        readyToInitUiOnReturn = false;
        startActivity(readerIntent);
        overridePendingTransition(0, 0);
        return true;
    }

    private void initMainUi(@Nullable Intent intent) {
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

        switchTab(TAB_SHELF);
        skipNextResumeShelfReload = true;

        handleIntent(intent);
        ThemeManager.getInstance(this).register(this);

        android.os.Looper.myQueue().addIdleHandler(() -> {
            if (!isFinishing() && !isDestroyed()) {
                ensureSettingsTabInitialized();
            }
            return false;
        });
    }

    private void initSystemUi() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            getWindow().setStatusBarColor(Color.WHITE);
        }
    }

    private void initViews() {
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
            if (currentPalette != null) {
                pageAo3.setBackgroundColor(currentPalette.primaryBg);
            }
            ao3PageController = new io.github.lecret4.zreader.ao3.ui.Ao3PageController(this, pageAo3);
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
            settingsTabController = new SettingsTabController(this, pageSettings, promptLauncher, settingsPageLauncher);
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
        btnNavAo3.setOnClickListener(v -> switchTab(TAB_AO3));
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
        if (intent != null && "switch_tab".equals(intent.getAction())) {
            int targetTab = intent.getIntExtra("tab", TAB_SHELF);
            if (targetTab == TAB_SHELF && settingsTabController != null && settingsTabController.isInSubPage()) {
                settingsTabController.handleBackPress();
            }
            switchTab(targetTab);
        }
    }

    public void switchTab(int tabIndex) {
        if (currentTab == TAB_AO3 && tabIndex != TAB_AO3 && ao3PageController != null) {
            ao3PageController.onTabUnselected();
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

        int activeColor = (currentPalette != null) ? currentPalette.accent : ContextCompat.getColor(this, R.color.v3_nav_active);
        int inactiveColor = (currentPalette != null) ? currentPalette.textSecondary : ContextCompat.getColor(this, R.color.v3_nav_inactive);

        updateNavItem(ivNavShelf, tvNavShelf, tabIndex == TAB_SHELF, activeColor, inactiveColor);
        updateNavItem(ivNavAo3, tvNavAo3, tabIndex == TAB_AO3, activeColor, inactiveColor);
        updateNavItem(ivNavSettings, tvNavSettings, tabIndex == TAB_SETTINGS, activeColor, inactiveColor);
        updateNavItem(ivNavProfile, tvNavProfile, tabIndex == TAB_PROFILE, activeColor, inactiveColor);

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
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            String[] extraMimeTypes = new String[]{
                    "text/plain",
                    "text/markdown",
                    "text/html",
                    "application/octet-stream",
                    "text/*"
            };
            intent.putExtra(Intent.EXTRA_MIME_TYPES, extraMimeTypes);
            filePickerLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.main_file_picker_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
        }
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
    protected void onPause() {
        super.onPause();
        if (waitingForResumeAfterAutoLaunch && !mainUiInitialized) {
            readyToInitUiOnReturn = true;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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
        getWindow().getDecorView().setBackgroundColor(palette.primaryBg);
        ThemeBinder.bindSystemBars(this, palette);

        View rootContainer = findViewById(R.id.main_root_container);
        if (rootContainer != null) {
            rootContainer.setBackgroundColor(palette.primaryBg);
        }
        if (pageAo3 != null) pageAo3.setBackgroundColor(palette.primaryBg);
        if (pageProfile != null) pageProfile.setBackgroundColor(palette.primaryBg);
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
        // 各子页面控制器 (Shelf/Settings/Ao3/Profile) 均独立向 ThemeManager 注册监听，无需在此重复驱动 applyTheme
    }
}
