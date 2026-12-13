package io.github.lecret4.zreader.settings;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewStub;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.appcompat.widget.Toolbar;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.PromptViewTemplate;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;
import io.github.lecret4.zreader.settings.page.GenericSettingsSubPage;
import io.github.lecret4.zreader.settings.page.MainSettingsPage;
import io.github.lecret4.zreader.settings.page.SplitSettingsSubPage;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;

/**
 * 璁剧疆涓績瀹夸富 Activity (SettingsActivity)
 * 鑱岃矗锛?
 * 1. 鎵樼涓€绾т富璁剧疆椤?(MainSettingsPage) 涓庣粺涓€閫氱敤浜岀骇椤?(GenericSettingsSubPage)锛?
 * 2. 鍗忚皟椤堕儴鏍忓彸涓婅閰嶇疆鐢熸晥鑼冨洿涓嬫媺鑿滃崟 (SettingScopeCoordinator)锛?
 * 3. 鍔ㄦ€佽皟搴?11 澶х簿缁嗗寲璁剧疆鍒嗙被鍙婇〉闈㈤棿娴佽浆涓庤繑鍥炴爤绠＄悊锛?
 * 4. 鎺ユ敹澶栭儴 Intent 鍙傛暟 (涔︽湰 URI銆佷功鏋?ID銆佺洰鏍囪烦杞〉闈㈢瓑)銆?
 */
public class SettingsActivity extends BaseActivity
        implements MainSettingsPage.NavigationListener,
                   SettingScopeCoordinator.ScopeListener,
                   Themable {

    public static final String EXTRA_FILE_URI = "extra_file_uri";
    public static final String EXTRA_FILE_TITLE = "extra_file_title";
    public static final String EXTRA_INITIAL_SCOPE = "extra_initial_scope";
    public static final String EXTRA_SHELF_ID = "extra_shelf_id";
    public static final String EXTRA_SHELF_NAME = "extra_shelf_name";
    public static final String EXTRA_SCROLL_TO_SECTION = "extra_scroll_to_section";
    public static final String EXTRA_TARGET_PAGE = "extra_target_page";
    public static final String SECTION_HOME = "home";
    private static final String STATE_CURRENT_CATEGORY = "state_current_category";
    private static final String STATE_SCOPE = "state_scope";
    private static final String STATE_SHELF_ID = "state_shelf_id";
    private static final String STATE_SHELF_NAME = "state_shelf_name";
    private static final String STATE_FILE_URI = "state_file_uri";
    private static final String STATE_FILE_TITLE = "state_file_title";
    private static final String STATE_PENDING_IMPORT_KEY = "state_pending_import_key";

    private Toolbar toolbar;
    private SettingScopeCoordinator scopeCoordinator;
    private SettingManager settingsManager;

    private MainSettingsPage mainPage;
    private GenericSettingsSubPage genericSubPage;
    private SplitSettingsSubPage splitSubPage;
    private View btnScopeDropdown;
    private TextView btnSettingsReset;
    private ImageButton btnSettingsCacheRefresh;

    // 椤甸潰鐘舵€?

    private SettingsCategory currentCategory = null;
    private boolean isDirectSubPageMode = false;
    private boolean hasPaused = false;
    private SettingKey pendingImportKey = null;

    private final ActivityResultLauncher<Intent> subPageLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    if (scopeCoordinator != null) {
                        String scopeStr = data.getStringExtra(EXTRA_INITIAL_SCOPE);
                        if (scopeStr != null) {
                            try {
                                SettingScope returnedScope = SettingScope.valueOf(scopeStr);
                                if (returnedScope == SettingScope.WORK_INFO && currentCategory != SettingsCategory.AI_CONFIG) {
                                    returnedScope = SettingScope.GLOBAL;
                                }
                                scopeCoordinator.setScope(returnedScope);
                            } catch (Exception ignored) {}
                        }
                        String shelfId = data.getStringExtra(EXTRA_SHELF_ID);
                        String shelfName = data.getStringExtra(EXTRA_SHELF_NAME);
                        if (shelfId != null) {
                            scopeCoordinator.setShelfTarget(shelfId, shelfName);
                        }
                        String uriStr = data.getStringExtra(EXTRA_FILE_URI);
                        String title = data.getStringExtra(EXTRA_FILE_TITLE);
                        if (uriStr != null) {
                            scopeCoordinator.setBookTarget(Uri.parse(uriStr), title);
                        }
                    }
                    refreshCurrentPage();
                }
            }
    );

    private final ActivityResultLauncher<Intent> promptLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    boolean updated = PromptViewTemplate.applyPromptResult(settingsManager, scopeCoordinator, data, this);
                    updated |= io.github.lecret4.zreader.settings.ui.Ao3OfficialLinkTemplateActivity.applyTemplateResult(
                            settingsManager, scopeCoordinator, data);
                    if (updated) {
                        refreshCurrentPage();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> fontPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                SettingKey key = pendingImportKey != null ? pendingImportKey : SettingKey.FONT_FAMILY;
                pendingImportKey = null;
                if (uri != null) {
                    SettingContext ctx = (scopeCoordinator != null)
                            ? scopeCoordinator.getCurrentSettingContext()
                            : SettingContext.global();
                    CustomFontManager.importAndApplyAsync(this, uri, settingsManager, key, ctx, this::refreshCurrentPage);
                }
            }
    );

    private final ActivityResultLauncher<Intent> backgroundGalleryLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                SettingKey key = pendingImportKey != null ? pendingImportKey : SettingKey.READER_BG_IMAGE;
                pendingImportKey = null;
                if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                    Uri uri = result.getData().getData();
                    SettingContext ctx = (scopeCoordinator != null)
                            ? scopeCoordinator.getCurrentSettingContext()
                            : SettingContext.global();
                    ReaderBackgroundManager.importAndApplyAsync(this, uri, settingsManager, key, ctx, this::refreshCurrentPage);
                }
            }
    );

    private void requestImportFile(@NonNull SettingKey targetKey, @NonNull SettingContext targetContext) {
        pendingImportKey = targetKey;
        if (targetKey == SettingKey.READER_BG_IMAGE || targetKey == SettingKey.AO3_CARD_BG_IMAGE) {
            try {
                backgroundGalleryLauncher.launch(ReaderBackgroundManager.createGalleryPickerIntent());
            } catch (ActivityNotFoundException e) {
                backgroundGalleryLauncher.launch(ReaderBackgroundManager.createFallbackImageGetContentIntent());
            }
        } else {
            fontPickerLauncher.launch(CustomFontManager.FONT_PICKER_MIME_TYPES);
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        io.github.lecret4.zreader.translation.model.AIProfileManager.getInstance(this).warmUpAsync();
        setContentView(R.layout.activity_settings);

        settingsManager = SettingManager.getInstance(this);

        initViews();
        initScopeCoordinator();
        setupBackNavigation();
        resolveIncomingIntent();
        restoreSavedState(savedInstanceState);
        ThemeManager.getInstance(this).register(this);

        if (!isDirectSubPageMode) {
            android.os.Looper.myQueue().addIdleHandler(new android.os.MessageQueue.IdleHandler() {
                @Override
                public boolean queueIdle() {
                    if (isFinishing() || isDestroyed() || currentCategory != null) {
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
                    return false;
                }
            });
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (currentCategory != null) {
            outState.putString(STATE_CURRENT_CATEGORY, currentCategory.name());
        }
        if (scopeCoordinator != null) {
            outState.putString(STATE_SCOPE, scopeCoordinator.getCurrentScope().name());
            if (scopeCoordinator.getCurrentShelfId() != null) {
                outState.putString(STATE_SHELF_ID, scopeCoordinator.getCurrentShelfId());
                outState.putString(STATE_SHELF_NAME, scopeCoordinator.getCurrentShelfName());
            }
            if (scopeCoordinator.getCurrentBookUri() != null) {
                outState.putString(STATE_FILE_URI, scopeCoordinator.getCurrentBookUri().toString());
                outState.putString(STATE_FILE_TITLE, scopeCoordinator.getCurrentBookTitle());
            }
        }
        if (pendingImportKey != null) {
            outState.putString(STATE_PENDING_IMPORT_KEY, pendingImportKey.name());
        }
    }

    private void restoreSavedState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        if (scopeCoordinator != null) {
            String shelfId = savedInstanceState.getString(STATE_SHELF_ID);
            String shelfName = savedInstanceState.getString(STATE_SHELF_NAME);
            if (shelfId != null) {
                scopeCoordinator.setShelfTarget(shelfId, shelfName);
            }
            String uriStr = savedInstanceState.getString(STATE_FILE_URI);
            String title = savedInstanceState.getString(STATE_FILE_TITLE);
            if (uriStr != null) {
                scopeCoordinator.setBookTarget(Uri.parse(uriStr), title);
            }
            String scopeStr = savedInstanceState.getString(STATE_SCOPE);
            if (scopeStr != null) {
                try {
                    scopeCoordinator.setScope(SettingScope.valueOf(scopeStr));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        String pendingImportKeyName = savedInstanceState.getString(STATE_PENDING_IMPORT_KEY);
        if (pendingImportKeyName != null) {
            try {
                pendingImportKey = SettingKey.valueOf(pendingImportKeyName);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String catName = savedInstanceState.getString(STATE_CURRENT_CATEGORY);
        if (catName != null && !catName.isEmpty()) {
            try {
                navigateToCategory(SettingsCategory.valueOf(catName), false);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        hasPaused = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasPaused) {
            hasPaused = false;
            if (currentCategory == SettingsCategory.APP_CACHE) {
                refreshCurrentPage();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ThemeManager.getInstance(this).unregister(this);
        if (splitSubPage != null) {
            ThemeManager.getInstance(this).unregister(splitSubPage);
        }
    }

    private void initViews() {
        toolbar = findViewById(R.id.toolbar_settings);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
            toolbar.setNavigationOnClickListener(v -> handleBackPress());
        }

        View appBarSettings = findViewById(R.id.app_bar_settings);
        float density = getResources().getDisplayMetrics().density;
        if (appBarSettings != null) {
            appBarSettings.setElevation(4f * density);
            appBarSettings.setZ(100f);
        }
    }

    private void initScopeCoordinator() {
        Intent intent = getIntent();
        String shelfId = null;
        String shelfName = null;
        Uri bookUri = null;
        String bookTitle = null;

        if (intent != null) {
            String uriStr = intent.getStringExtra(EXTRA_FILE_URI);
            if (uriStr != null) {
                bookUri = Uri.parse(uriStr);
            }
            bookTitle = intent.getStringExtra(EXTRA_FILE_TITLE);
            if (bookTitle != null) {
                bookTitle = FileUtils.cleanDisplayTitle(bookTitle);
            }
            shelfId = intent.getStringExtra(EXTRA_SHELF_ID);
            shelfName = intent.getStringExtra(EXTRA_SHELF_NAME);
        }

        scopeCoordinator = new SettingScopeCoordinator(
                this,
                settingsManager,
                shelfId,
                shelfName,
                bookUri,
                bookTitle,
                this
        );

        // 绑定 Toolbar 右上角下拉菜单与重置按钮
        btnScopeDropdown = findViewById(R.id.btn_scope_dropdown);
        View dropdownView = btnScopeDropdown;
        TextView tvScopeName = findViewById(R.id.tv_toolbar_scope_name);
        ImageView ivArrow = findViewById(R.id.iv_toolbar_scope_arrow);
        scopeCoordinator.registerScopeDropdown(dropdownView, tvScopeName, ivArrow);

        btnSettingsReset = findViewById(R.id.btn_settings_reset);
        if (btnSettingsReset != null) {
            btnSettingsReset.setOnClickListener(v -> showResetSearchConfirmDialog());
        }
        btnSettingsCacheRefresh = findViewById(R.id.btn_settings_cache_refresh);
        if (btnSettingsCacheRefresh != null) {
            btnSettingsCacheRefresh.setHapticFeedbackEnabled(false);
            btnSettingsCacheRefresh.setOnClickListener(v -> {
                v.animate().cancel();
                v.setRotation(0f);
                v.animate().rotation(360f).setDuration(350L).start();
                refreshCurrentPage();
            });
        }

        if (intent != null) {
            String initialScope = intent.getStringExtra(EXTRA_INITIAL_SCOPE);
            if ("SHELF".equalsIgnoreCase(initialScope)) {
                scopeCoordinator.setScope(SettingScope.SHELF);
            } else if ("SINGLE_BOOK".equalsIgnoreCase(initialScope)) {
                scopeCoordinator.setScope(SettingScope.SINGLE_BOOK);
            } else if ("WORK_INFO".equalsIgnoreCase(initialScope)) {
                scopeCoordinator.setScope(SettingScope.WORK_INFO);
            } else if ("GLOBAL".equalsIgnoreCase(initialScope)) {
                scopeCoordinator.setScope(SettingScope.GLOBAL);
            }
        }
    }

    private void ensureMainPageInitialized() {
        if (mainPage == null) {
            View mainView = findViewById(R.id.scroll_settings_main);
            if (mainView == null) {
                ViewStub stub = findViewById(R.id.stub_settings_main);
                if (stub != null) {
                    mainView = stub.inflate();
                }
            }
            if (mainView != null) {
                mainPage = new MainSettingsPage(mainView, scopeCoordinator, this);
                ThemeManager.getInstance(this).register(mainPage);
            }
        }
    }

    private void ensureGenericSubPageInitialized() {
        if (genericSubPage == null) {
            View genericView = findViewById(R.id.scroll_settings_generic);
            if (genericView == null) {
                ViewStub stub = findViewById(R.id.stub_settings_generic);
                if (stub != null) {
                    genericView = stub.inflate();
                }
            }
            View previewBox = findViewById(R.id.card_preview_box);
            if (genericView != null) {
                genericSubPage = new GenericSettingsSubPage(
                        this,
                        genericView,
                        previewBox,
                        scopeCoordinator,
                        settingsManager,
                        promptLauncher,
                        this::requestImportFile,
                        this::refreshCurrentPage
                );
                ThemeManager.getInstance(this).register(genericSubPage);
            }
        }
    }

    private void ensureSplitSubPageInitialized() {
        if (splitSubPage == null) {
            View splitView = findViewById(R.id.split_layout_root);
            if (splitView == null) {
                ViewStub stub = findViewById(R.id.stub_settings_split);
                if (stub != null) {
                    splitView = stub.inflate();
                }
            }
            if (splitView != null) {
                splitSubPage = new SplitSettingsSubPage(
                        this,
                        splitView,
                        scopeCoordinator,
                        settingsManager,
                        promptLauncher,
                        this::requestImportFile,
                        this::refreshCurrentPage
                );
                ThemeManager.getInstance(this).register(splitSubPage);
            }
        }
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackPress();
            }
        });
    }

    private void resolveIncomingIntent() {
        Intent intent = getIntent();
        if (intent == null) {
            navigateToCategory(null, false);
            return;
        }

        String targetPage = intent.getStringExtra(EXTRA_TARGET_PAGE);
        String scrollToSection = intent.getStringExtra(EXTRA_SCROLL_TO_SECTION);

        if (intent.hasExtra("extra_set_theme")) {
            String themeKey = intent.getStringExtra("extra_set_theme");
            ThemeType tt = ThemeType.fromKey(themeKey, ThemeType.WHITE);
            ThemeSetting current = settingsManager.get(SettingKey.APP_THEME, ThemeSetting.class, ThemeSetting.createDefaultAppTheme());
            settingsManager.set(SettingKey.APP_THEME, current.withThemeType(tt));
            ThemeManager.getInstance(this).notifyThemeChanged(ThemeScope.app());
        }
        if (intent.hasExtra("extra_set_quality_tier")) {
            int qTier = intent.getIntExtra("extra_set_quality_tier", 1);
            settingsManager.set(SettingKey.TRANS_PARA_QUALITY_TIER, qTier);
        }

        if (SECTION_HOME.equals(scrollToSection) || "HOME".equalsIgnoreCase(targetPage)) {
            isDirectSubPageMode = true;
            scopeCoordinator.setScope(SettingScope.GLOBAL);
        } else if ("READING".equalsIgnoreCase(targetPage)) {
            isDirectSubPageMode = true;
            navigateToCategory(SettingsCategory.TEXT_DISPLAY, false);
        } else if ("TRANSLATION".equalsIgnoreCase(targetPage)) {
            isDirectSubPageMode = true;
            navigateToCategory(SettingsCategory.TRANS_DISPLAY_STYLE, false);
        } else if ("OTHER".equalsIgnoreCase(targetPage)) {
            isDirectSubPageMode = true;
            navigateToCategory(SettingsCategory.SYSTEM, false);
        } else if (targetPage != null) {
            SettingsCategory matched = null;
            for (SettingsCategory sc : SettingsCategory.values()) {
                if (sc.name().equalsIgnoreCase(targetPage) || sc.getTitle(this).equalsIgnoreCase(targetPage)) {
                    matched = sc;
                    break;
                }
            }
            if (matched != null) {
                isDirectSubPageMode = true;
                navigateToCategory(matched, false);
            } else {
                isDirectSubPageMode = false;
                navigateToCategory(null, false);
            }
        } else {
            isDirectSubPageMode = false;
            navigateToCategory(null, false);
        }
    }

    private void openSubPageActivity(@NonNull SettingsCategory category) {
        Intent intent = new Intent(this, SettingsActivity.class);
        intent.putExtra(EXTRA_TARGET_PAGE, category.name());
        if (scopeCoordinator != null) {
            intent.putExtra(EXTRA_INITIAL_SCOPE, scopeCoordinator.getCurrentScope().name());
            if (scopeCoordinator.getCurrentShelfId() != null) {
                intent.putExtra(EXTRA_SHELF_ID, scopeCoordinator.getCurrentShelfId());
                intent.putExtra(EXTRA_SHELF_NAME, scopeCoordinator.getCurrentShelfName());
            }
            if (scopeCoordinator.getCurrentBookUri() != null) {
                intent.putExtra(EXTRA_FILE_URI, scopeCoordinator.getCurrentBookUri().toString());
                intent.putExtra(EXTRA_FILE_TITLE, scopeCoordinator.getCurrentBookTitle());
            }
        }
        subPageLauncher.launch(intent);
    }

    public void navigateToCategory(@Nullable SettingsCategory category) {
        navigateToCategory(category, true);
    }

    public void navigateToCategory(@Nullable SettingsCategory category, boolean animate) {
        currentCategory = category;
        if (scopeCoordinator != null) {
            boolean allowWorkInfo = (category == SettingsCategory.AI_CONFIG);
            scopeCoordinator.setWorkInfoOptionVisible(allowWorkInfo);
            if (!allowWorkInfo && scopeCoordinator.getCurrentScope() == SettingScope.WORK_INFO) {
                scopeCoordinator.setScope(SettingScope.GLOBAL);
            }
        }

        if (category == null) {
            ensureMainPageInitialized();
            if (mainPage != null) mainPage.setVisible(true);
            if (genericSubPage != null) genericSubPage.setVisible(false);
            if (splitSubPage != null) splitSubPage.setVisible(false);
            if (toolbar != null) toolbar.setTitle(R.string.settings_title);
            if (btnScopeDropdown != null) btnScopeDropdown.setVisibility(View.VISIBLE);
            if (btnSettingsReset != null) btnSettingsReset.setVisibility(View.GONE);
            if (btnSettingsCacheRefresh != null) btnSettingsCacheRefresh.setVisibility(View.GONE);
        } else {
            if (isDirectSubPageMode) {
                if (mainPage != null) mainPage.setVisible(false);
                if (category == SettingsCategory.SEARCH) {
                    if (genericSubPage != null) genericSubPage.setVisible(false);
                    ensureSplitSubPageInitialized();
                    if (splitSubPage != null) {
                        splitSubPage.setVisible(true);
                    }
                    if (toolbar != null) toolbar.setTitle(category.getTitleRes());
                    if (btnScopeDropdown != null) btnScopeDropdown.setVisibility(View.GONE);
                    if (btnSettingsReset != null) btnSettingsReset.setVisibility(View.VISIBLE);
                    if (btnSettingsCacheRefresh != null) btnSettingsCacheRefresh.setVisibility(View.GONE);
                } else {
                    if (splitSubPage != null) splitSubPage.setVisible(false);
                    ensureGenericSubPageInitialized();
                    if (genericSubPage != null) {
                        genericSubPage.setCategory(category);
                        genericSubPage.setVisible(true);
                    }
                    if (toolbar != null) toolbar.setTitle(category.getTitleRes());
                    if (btnScopeDropdown != null) {
                        btnScopeDropdown.setVisibility(category == SettingsCategory.APP_CACHE ? View.GONE : View.VISIBLE);
                    }
                    if (btnSettingsReset != null) btnSettingsReset.setVisibility(View.GONE);
                    if (btnSettingsCacheRefresh != null) {
                        btnSettingsCacheRefresh.setVisibility(category == SettingsCategory.APP_CACHE ? View.VISIBLE : View.GONE);
                    }
                }
            } else {
                openSubPageActivity(category);
            }
        }
    }

    private void showResetSearchConfirmDialog() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_reset_search_dialog_title)
                .setMessage(R.string.settings_reset_search_dialog_msg)
                .setPositiveButton(R.string.common_ok, (dialog, which) -> {
                    settingsManager.resetSearchSettings();
                    ReaderBackgroundManager.getInstance(this).pruneUnusedFilesAsync(settingsManager);
                    if (splitSubPage != null) {
                        splitSubPage.refreshUi();
                    }
                    android.widget.Toast.makeText(this, R.string.settings_reset_search_done_toast, android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }


    private void handleBackPress() {
        if (!isDirectSubPageMode && currentCategory != null) {
            navigateToCategory(null, true);
            return;
        }
        finish();
    }

    @Override
    public void finish() {
        Intent data = new Intent();
        if (scopeCoordinator != null) {
            SettingScope closingScope = scopeCoordinator.getCurrentScope();
            if (closingScope == SettingScope.WORK_INFO) {
                closingScope = SettingScope.GLOBAL;
            }
            data.putExtra(EXTRA_INITIAL_SCOPE, closingScope.name());
            if (scopeCoordinator.getCurrentShelfId() != null) {
                data.putExtra(EXTRA_SHELF_ID, scopeCoordinator.getCurrentShelfId());
                data.putExtra(EXTRA_SHELF_NAME, scopeCoordinator.getCurrentShelfName());
            }
            if (scopeCoordinator.getCurrentBookUri() != null) {
                data.putExtra(EXTRA_FILE_URI, scopeCoordinator.getCurrentBookUri().toString());
                data.putExtra(EXTRA_FILE_TITLE, scopeCoordinator.getCurrentBookTitle());
            }
        }
        setResult(RESULT_OK, data);
        super.finish();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            handleBackPress();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onNavigateToCategory(SettingsCategory category) {
        navigateToCategory(category);
    }

    @Override
    public void onScopeChanged(SettingScope newScope) {
        refreshCurrentPage();
    }

    @Override
    public void onScopeTargetChanged() {
        refreshCurrentPage();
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
        View coordinator = findViewById(R.id.coordinator_settings);
        if (coordinator != null) {
            coordinator.setBackgroundColor(palette.primaryBg);
        }

        View container = findViewById(R.id.layout_settings_container);
        if (container != null) {
            container.setBackgroundColor(palette.primaryBg);
        }

        View appBar = findViewById(R.id.app_bar_settings);
        if (appBar != null) {
            appBar.setBackgroundColor(palette.barBg);
        }

        if (toolbar != null) {
            toolbar.setBackgroundColor(palette.barBg);
            toolbar.setTitleTextColor(palette.primaryText);
            if (toolbar.getNavigationIcon() != null) {
                toolbar.getNavigationIcon().setTint(palette.primaryText);
            }
        }

        if (scopeCoordinator != null) {
            scopeCoordinator.applyTheme(palette);
        }

        if (btnSettingsReset != null) {
            btnSettingsReset.setTextColor(palette.accent);
        }
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnSettingsCacheRefresh);

        ThemeBinder.bindSystemBars(this, palette);

        if (mainPage != null) mainPage.applyTheme(palette);
        if (genericSubPage != null) genericSubPage.applyTheme(palette);
    }
}
