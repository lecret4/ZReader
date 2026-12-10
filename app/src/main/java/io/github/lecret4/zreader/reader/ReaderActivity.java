package io.github.lecret4.zreader.reader;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3WorkUpdateReport;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.ao3.ui.Ao3AdultWarningHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkUpdateHelper;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.controller.ReaderBottomConsoleController;
import io.github.lecret4.zreader.reader.controller.ReaderContentController;
import io.github.lecret4.zreader.reader.controller.ReaderKudosController;
import io.github.lecret4.zreader.reader.controller.ReaderTopBarController;
import io.github.lecret4.zreader.reader.helper.ReaderSelectionTracker;
import io.github.lecret4.zreader.reader.data.FileRandomAccessSource;
import io.github.lecret4.zreader.reader.dialog.SelectionTranslationDialog;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.reader.helper.ReaderAnchorModel;
import io.github.lecret4.zreader.reader.data.ByteArrayRandomAccessSource;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.theme.ReaderThemeHelper;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkDetector;
import io.github.lecret4.zreader.reader.ao3.ReaderAo3HitTracker;
import io.github.lecret4.zreader.reader.engine.Ao3RenderEngine;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.reader.helper.ReaderGlossaryInvalidator;
import io.github.lecret4.zreader.reader.parser.ChapterParser;
import io.github.lecret4.zreader.settings.SettingsActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfActionHelper;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.glossary.GlossaryEntry;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;
import io.github.lecret4.zreader.util.TranslationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 解耦重构后的核心阅读器界面 (ReaderActivity)
 * 架构职责：作为总调度枢纽，解耦各个视图子系统：
 * 1. ReaderTopBarController: 顶部控制栏与菜单；
 * 2. ReaderBottomConsoleController: 底部控制台与一体化优雅抽屉 (对标 reader_drawer_v4.html)；
 * 3. ReaderContentController: 纵向连续正文列表与滑动调度；
 * 4. TranslationCoordinator: 统一翻译调度与划选翻译；
 * 5. ReaderThemePalette: 沉浸式与多主题动态调色盘；
 * 6. Themable: 统一接入主题解耦架构。
 */
public class ReaderActivity extends BaseActivity implements Themable {

    public static final String EXTRA_FILE_URI = "extra_file_uri";
    public static final String EXTRA_FILE_TITLE = "extra_file_title";
    public static final String EXTRA_SHELF_ID = "extra_shelf_id";
    public static final String EXTRA_BOOK_ITEM = "extra_book_item";
    public static final String EXTRA_ADULT_WARNING_CONFIRMED = "extra_adult_warning_confirmed";
    public static final String EXTRA_FROM_AUTO_RESUME = "extra_from_auto_resume";
    public static final String EXTRA_SHELF_ID_RESOLVED = "extra_shelf_id_resolved";

    // 视图控制器
    private ReaderTopBarController topBarController;
    private ReaderBottomConsoleController bottomConsoleController;
    private ReaderKudosController kudosController;
    private ReaderAo3HitTracker ao3HitTracker;
    private ReaderContentController contentController;
    private TranslationCoordinator translationCoordinator;

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final ExecutorService glossaryExecutor = Executors.newSingleThreadExecutor();

    private Document document;
    private IBookItem currentBookItem;
    private int loadGeneration = 0;
    private int currentChapterIndex = 0;
    private Uri currentUri;
    private String currentTitle;
    private String currentShelfId;
    private String sampleTextContent;

    private SettingManager settingsManager;
    private ReaderThemePalette currentPalette;
    private SettingManager.OnSettingsChangeListener settingsChangeListener;
    private long lastListenerAppliedRevision = -1L;
    private SettingContext lastListenerAppliedContext = null;

    private boolean isOverlayVisible = false;
    private ImageView ivReaderBgImage;
    private View viewReaderBgOverlay;
    private View viewReaderStatusBarBg;
    private String activeBgImageKey = "";
    @Nullable
    private Boolean activeContentLightStatusBar = null;
    private boolean currentIntentAdultWarningConfirmed = false;
    private boolean isFromAutoResume = false;
    private boolean skipNextResumeShelfLookup = false;
    private boolean isActivityResumed = false;
    private boolean pendingTranslationReloadAfterClear = false;
    private boolean isAo3UpdateChecking = false;
    private boolean isAo3UpdateApplying = false;
    private final TranslationRepository.CacheClearListener translationCacheClearListener = this::handleTranslationCacheCleared;
    private String lastReaderGlossaryStateKey = null;
    private final GlossaryManager.OnGlossaryChangeListener glossaryChangeListener = event -> runOnUiThread(() -> {
        if (!isDestroyed() && !isFinishing()) {
            handleGlossaryChanged(event);
        }
    });
    private AlertDialog adultWarningDialog;
    private ActivityResultLauncher<Intent> persistDocumentPickerLauncher;
    private ActivityResultLauncher<String[]> displayFontPickerLauncher;
    private ActivityResultLauncher<Intent> displayBgGalleryLauncher;
    private Ao3Utils.Ao3WorkMetadata currentParsedAo3Metadata;
    private int lastStatusBarHeight = 0;
    private int lastNavBarHeight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 全面启用 Edge-to-Edge 沉浸延伸布局
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

        setContentView(R.layout.activity_reader);
        ivReaderBgImage = findViewById(R.id.iv_reader_bg_image);
        viewReaderBgOverlay = findViewById(R.id.view_reader_bg_overlay);
        viewReaderStatusBarBg = findViewById(R.id.view_reader_status_bar_bg);

        AppServices.init(this);

        if (getIntent() != null) {
            currentShelfId = getIntent().getStringExtra(EXTRA_SHELF_ID);
        }

        settingsManager = AppServices.getSettingManager();
        setupSettingsListener();
        persistDocumentPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri pickedUri = result.getData().getData();
                        if (pickedUri != null) {
                            handlePersistableDocumentPickedForShelf(pickedUri);
                        }
                    }
                }
        );
        displayFontPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) {
                        CustomFontManager.getInstance(this).importFontAsync(this, uri, result -> {
                            if (result.success && result.font != null) {
                                String msg = getString(
                                        result.duplicate ? R.string.settings_font_import_duplicate : R.string.settings_font_import_success,
                                        result.font.getDisplayName(this)
                                );
                                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                                applyQuickSettingChange(SettingKey.FONT_FAMILY, result.font.getId());
                            } else {
                                String err = result.errorMessage != null ? result.errorMessage : getString(R.string.settings_font_import_failed);
                                Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
        );
        displayBgGalleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                        Uri uri = result.getData().getData();
                        ReaderBackgroundManager bgMgr = ReaderBackgroundManager.getInstance(this);
                        bgMgr.importImageAsync(this, uri, importResult -> {
                            if (importResult.success && importResult.fileName != null) {
                                Toast.makeText(this, R.string.settings_bg_import_success, Toast.LENGTH_SHORT).show();
                                applyQuickSettingChange(SettingKey.READER_BG_IMAGE, importResult.fileName);
                                bgMgr.pruneUnusedFilesAsync(settingsManager);
                            } else {
                                String err = importResult.errorMessage != null ? importResult.errorMessage : getString(R.string.settings_bg_import_failed);
                                Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
        );

        initControllers();
        setupInsets();

        // 默认全屏纯净阅读
        topBarController.hideImmediate();
        bottomConsoleController.hideImmediate();
        if (kudosController != null && kudosController.getView() != null) {
            kudosController.getView().setVisibility(View.GONE);
        }
        isOverlayVisible = false;

        resolveIntentAndLoadContent();
        ThemeManager.getInstance(this).register(this);
        TranslationRepository translationRepo = AppServices.getTranslationRepository();
        if (translationRepo != null) {
            translationRepo.addCacheClearListener(translationCacheClearListener);
        }
        GlossaryManager.getInstance(this).addListener(glossaryChangeListener);
        ReaderSelectionTracker.getInstance().reset();
        ReaderSelectionTracker.getInstance().setOnSelectionChangeListener(new ReaderSelectionTracker.OnSelectionChangeListener() {
            @Override
            public void onSelectionStarted(@NonNull String selectedText) {
                if (isOverlayVisible && bottomConsoleController != null && !bottomConsoleController.isDrawerOpen()) {
                    bottomConsoleController.openGlossaryDrawer(selectedText);
                } else if (bottomConsoleController != null && bottomConsoleController.isGlossaryDrawerVisible()) {
                    bottomConsoleController.updateGlossarySourceText(selectedText);
                }
            }

            @Override
            public void onSelectionUpdated(@NonNull String selectedText) {
                if (bottomConsoleController != null && bottomConsoleController.isGlossaryDrawerVisible()) {
                    bottomConsoleController.updateGlossarySourceText(selectedText);
                }
            }

            @Override
            public void onSelectionEnded() {
            }
        });
        skipNextResumeShelfLookup = true;
    }

    private void initControllers() {
        View root = findViewById(R.id.reader_root_layout);

        // 1. 顶部控制栏控制器
        topBarController = new ReaderTopBarController(root, new ReaderTopBarController.OnTopBarActionListener() {
            @Override
            public void onBackClicked() {
                finish();
            }

            @Override
            public void onAddToShelfClicked() {
                showAddToShelfDialog();
            }

            @Override
            public void onParseChaptersClicked() {
                triggerManualParseChapters();
            }

            @Override
            public void onSettingsClicked() {
                openSettingsActivity();
            }
        });
        topBarController.setOptionsClickListener(v -> topBarController.showOptionsMenu(ReaderActivity.this));

        // 2. 统一翻译协调器（每个阅读页持有独立实例，避免污染全局 AO3 列表作用域）
        translationCoordinator = new TranslationCoordinator();
        translationCoordinator.setSettingsManager(settingsManager);
        translationCoordinator.setStateListener(new TranslationCoordinator.TranslationStateListener() {
            @Override
            public void onNodeStatusChanged(Ao3Node node) {
                if (contentController != null) {
                    contentController.notifyNodeChanged(node);
                }
            }

            @Override
            public void onTranslationStateChanged(boolean isActive) {
                if (bottomConsoleController != null) {
                    bottomConsoleController.setTranslationActive(isActive);
                }
            }

            @Override
            public void onClearAllErrors() {
                if (contentController != null) {
                    contentController.clearAllErrors();
                }
            }

            @Override
            public void onTriggerVisibleEnqueue() {
                scheduleVisibleTranslation();
            }
        });

        // 3. 正文视图控制器
        contentController = new ReaderContentController(root, new ReaderContentController.OnContentActionListener() {
            @Override
            public void onReadingAreaClicked() {
                if (bottomConsoleController != null && bottomConsoleController.isDrawerOpen()) {
                    bottomConsoleController.closeDrawer();
                } else {
                    if (!isOverlayVisible) {
                        String selectedText = ReaderSelectionTracker.getInstance().getActiveSelectedText();
                        showOverlays();
                        if (selectedText != null && !selectedText.trim().isEmpty() && bottomConsoleController != null) {
                            bottomConsoleController.openGlossaryDrawer(selectedText);
                        }
                    } else {
                        hideOverlays();
                    }
                }
            }

            @Override
            public void onScrollProgressChanged(int percent, int chapterIndex, String chapterTitle) {
                currentChapterIndex = chapterIndex;
                if (bottomConsoleController != null) {
                    bottomConsoleController.setProgress(percent);
                    int totalChapters = (document != null) ? document.getChapterCount() : 0;
                    bottomConsoleController.updateChapter(chapterIndex, totalChapters, chapterTitle);
                }
                if (topBarController != null && chapterTitle != null) {
                    topBarController.setTitle(chapterTitle);
                }
            }

            @Override
            public void onUserScrolled() {
                if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                    scheduleVisibleTranslation();
                }
            }

            @Override
            public void onScrollIdle() {
                saveCurrentReadingProgress();
                if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                    scheduleVisibleTranslation();
                }
            }

            @Override
            public void onTranslateSelection(int blockIndex, String selectedSnippet) {
                if (selectedSnippet == null || selectedSnippet.trim().isEmpty()) {
                    Toast.makeText(ReaderActivity.this, R.string.reader_toast_selection_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                String uriStr = (currentUri != null) ? currentUri.toString() : "mock://" + currentTitle;
                SelectionTranslationDialog.show(ReaderActivity.this, selectedSnippet, SettingContext.forReader(currentShelfId, uriStr));
            }

            @Override
            public void onRetryTranslation(@NonNull Ao3Node node) {
                if (translationCoordinator != null) {
                    translationCoordinator.retryFromNode(node);
                }
            }

            @Override
            public void onCheckAo3WorkUpdateRequested(@NonNull Ao3WorkModel workModel, @NonNull Ao3AfterwordNode node) {
                handleCheckAo3WorkUpdateRequested(workModel, node);
            }

            @Override
            public void onContentLayoutCompleted() {
                enqueueVisibleTranslationNow();
            }

            @Override
            public boolean isOverlayOrDrawerOpen() {
                return isOverlayVisible || (bottomConsoleController != null && bottomConsoleController.isDrawerOpen());
            }
        });

        // 4. 底部控制台与一体化抽屉控制器 (复刻 reader_drawer_v4.html)
        bottomConsoleController = new ReaderBottomConsoleController(root, new ReaderBottomConsoleController.OnBottomConsoleActionListener() {
            @Override
            public void onStepChapter(int delta) {
                if (document == null || document.getChapterCount() == 0) return;
                int target = currentChapterIndex + delta;
                if (target >= 0 && target < document.getChapterCount()) {
                    currentChapterIndex = target;
                    contentController.scrollToChapter(target, 0);
                    Chapter ch = document.getChapter(target);
                    if (ch != null) {
                        topBarController.setTitle(ch.getTitle());
                    }
                    if (bottomConsoleController != null) {
                        bottomConsoleController.setProgress(0);
                        bottomConsoleController.updateChapter(target, document.getChapterCount(), ch != null ? ch.getTitle() : "");
                    }
                }
            }

            @Override
            public void onSeekProgress(int progress, boolean fromUser) {
                if (fromUser && contentController != null) {
                    View topBarView = (topBarController != null) ? topBarController.getView() : null;
                    int topOffset = (topBarController != null && topBarController.isVisible() && topBarView != null)
                            ? topBarView.getHeight() : 0;
                    contentController.seekToChapterProgress(progress, topOffset);
                }
            }

            @Override
            public void onProgressDragStarted() {
                if (contentController != null) {
                    contentController.onProgressDragStarted();
                }
            }

            @Override
            public void onProgressDragStopped() {
                if (contentController != null) {
                    contentController.onProgressDragStopped();
                }
                saveCurrentReadingProgress();
            }

            @Override
            public void onChapterSelected(int index, Chapter chapter) {
                currentChapterIndex = index;
                contentController.scrollToChapter(index, 0);
                if (chapter != null) {
                    topBarController.setTitle(chapter.getTitle());
                }
                if (bottomConsoleController != null) {
                    bottomConsoleController.setProgress(0);
                    int totalChapters = (document != null) ? document.getChapterCount() : 0;
                    bottomConsoleController.updateChapter(index, totalChapters, chapter != null ? chapter.getTitle() : "");
                }
            }

            @Override
            public void onParseChaptersRequested() {
                triggerManualParseChapters();
            }

            @Override
            public void onChangeParseRulesRequested() {
                openSettingsActivity();
            }

            @Override
            public void onBrightnessChanged(float brightnessPercent) {
                if (settingsManager == null) settingsManager = AppServices.getSettingManager();
                if (settingsManager != null) {
                    settingsManager.set(SettingKey.APP_BRIGHTNESS, brightnessPercent, SettingContext.global());
                }
                io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToActivity(ReaderActivity.this);
            }

            @Override
            public void onFontSizeChanged(float fontSize) {
                applyQuickSettingChange(SettingKey.FONT_SIZE, fontSize);
            }

            @Override
            public void onLineSpacingChanged(float lineSpacing) {
                applyQuickSettingChange(SettingKey.LINE_SPACING, lineSpacing);
            }

            @Override
            public void onParagraphSpacingChanged(int paragraphSpacing) {
                applyQuickSettingChange(SettingKey.PARAGRAPH_SPACING, Integer.valueOf(paragraphSpacing));
            }

            @Override
            public void onOrigTransSpacingChanged(float origTransSpacing) {
                applyQuickSettingChange(SettingKey.ORIG_TRANS_SPACING, origTransSpacing);
            }

            @Override
            public void onScreenHorizontalMarginChanged(int marginDp) {
                applyQuickSettingChange(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.valueOf(marginDp));
            }

            @Override
            public void onParagraphIndentChanged(int indentSpaces) {
                applyQuickSettingChange(SettingKey.PARAGRAPH_INDENT, Integer.valueOf(indentSpaces));
            }

            @Override
            public void onFontFamilyChanged(@NonNull String fontId) {
                applyQuickSettingChange(SettingKey.FONT_FAMILY, fontId);
            }

            @Override
            public void onFontWeightChanged(float fontWeight) {
                applyQuickSettingChange(SettingKey.FONT_WEIGHT, fontWeight);
            }

            @Override
            public void onLetterSpacingChanged(float letterSpacing) {
                applyQuickSettingChange(SettingKey.LETTER_SPACING, letterSpacing);
            }

            @Override
            public void onImportFontRequested() {
                if (displayFontPickerLauncher != null) {
                    displayFontPickerLauncher.launch(CustomFontManager.FONT_PICKER_MIME_TYPES);
                }
            }

            @Override
            public void onCustomFontsMutated(@Nullable String fallbackFontId) {
                if (fallbackFontId != null) {
                    applyQuickSettingChange(SettingKey.FONT_FAMILY, fallbackFontId);
                } else {
                    applyEffectiveSettings();
                }
            }

            @Override
            public void onThemeChanged(ThemeType themeType) {
                if (settingsManager == null) settingsManager = AppServices.getSettingManager();
                ThemeSetting current = (settingsManager != null)
                        ? settingsManager.get(SettingKey.READER_THEME, ThemeSetting.class, getReaderSettingContext(), ThemeSetting.createDefaultReaderTheme())
                        : ThemeSetting.createDefaultReaderTheme();
                ThemeSetting updated = current.withThemeType(themeType);
                applyQuickSettingChange(SettingKey.READER_THEME, updated);
            }

            @Override
            public void onThemeSettingChanged(@NonNull ThemeSetting themeSetting) {
                applyQuickSettingChange(SettingKey.READER_THEME, themeSetting);
            }

            @Override
            public void onImportBgImageRequested() {
                if (displayBgGalleryLauncher != null) {
                    try {
                        displayBgGalleryLauncher.launch(ReaderBackgroundManager.createGalleryPickerIntent());
                    } catch (ActivityNotFoundException e) {
                        displayBgGalleryLauncher.launch(ReaderBackgroundManager.createFallbackImageGetContentIntent());
                    }
                }
            }

            @Override
            public void onRemoveBgImageRequested() {
                applyQuickSettingChange(SettingKey.READER_BG_IMAGE, "");
                if (settingsManager != null) {
                    ReaderBackgroundManager.getInstance(ReaderActivity.this).pruneUnusedFilesAsync(settingsManager);
                }
            }

            @Override
            public void onBgOverlayAlphaChanged(int alphaPercent) {
                applyQuickSettingChange(SettingKey.READER_BG_OVERLAY_ALPHA, Integer.valueOf(alphaPercent));
            }

            @Override
            public void onKeepScreenOnChanged(boolean enabled) {
                applyGlobalSettingChange(SettingKey.KEEP_SCREEN_ON, enabled);
            }

            @Override
            public void onHideStatusBarChanged(boolean enabled) {
                applyGlobalSettingChange(SettingKey.HIDE_STATUS_BAR, enabled);
            }

            @Override
            public void onHideNavBarChanged(boolean enabled) {
                applyGlobalSettingChange(SettingKey.HIDE_NAVIGATION_BAR, enabled);
            }

            @Override
            public void onVolumeKeyTurnChanged(boolean enabled) {
                applyGlobalSettingChange(SettingKey.VOLUME_KEY_TURN, enabled);
            }

            @Override
            public void onPageAnimationChanged(@NonNull PageAnimation pageAnimation) {
                applyQuickSettingChange(SettingKey.PAGE_ANIMATION, pageAnimation);
            }

            @Override
            public void onCommentPreviewMaxCharsChanged(int maxChars) {
                applyQuickSettingChange(SettingKey.COMMENT_PREVIEW_MAX_CHARS, Integer.valueOf(maxChars));
            }

            @Override
            public void onOpenSettingsRequested() {
                openSettingsActivity();
            }

            @Override
            public void onRuleUpdated() {
                applyEffectiveSettings();
            }

            @Override
            public void onToggleTranslationRequested() {
                String uriStr = (currentUri != null) ? currentUri.toString() : null;
                boolean wasActive = translationCoordinator.isTranslationActive();
                final ReaderAnchorModel anchor = (contentController != null) ? contentController.captureAnchor() : null;
                boolean nowActive = translationCoordinator.toggleTranslation(SettingContext.forReader(currentShelfId, uriStr), () -> {
                    if (contentController != null) {
                        contentController.notifyDataSetChanged();
                        contentController.restoreAnchor(anchor, () -> scheduleVisibleTranslation());
                    }
                });
                if (settingsManager != null) {
                    settingsManager.set(SettingKey.READER_TRANSLATION_ENABLED, nowActive);
                }
                if (wasActive && !nowActive) {
                    if (contentController != null) {
                        androidx.recyclerview.widget.RecyclerView.Adapter adapter = contentController.getAdapter();
                        if (adapter instanceof io.github.lecret4.zreader.reader.engine.Ao3RenderEngine) {
                            ((io.github.lecret4.zreader.reader.engine.Ao3RenderEngine) adapter).resetShowingOriginal();
                        }
                        contentController.notifyDataSetChanged();
                        contentController.restoreAnchor(anchor, null);
                    }
                }
            }

            @Override
            public void onTranslateEntireBookRequested() {
                Toast.makeText(ReaderActivity.this, R.string.reader_toast_feature_wip, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onClearTranslationCacheRequested() {
                triggerClearTranslationCache();
            }

            @Override
            public void onConfigureTranslationRequested() {
                openSettingsCategory(SettingsCategory.TRANS_DISPLAY_STYLE);
            }

            @Override
            public void onOpenTranslationSettingsRequested() {
                openSettingsCategory(SettingsCategory.AI_CONFIG);
            }

            @Override
            public void onSourceLanguageChanged(@NonNull String sourceLangCode) {
                handleDrawerSourceLanguageChanged(sourceLangCode);
            }

            @Override
            public void onTargetLanguageChanged(@NonNull String targetLangCode) {
                handleDrawerTargetLanguageChanged(targetLangCode);
            }

            @Override
            public void onDrawerStateChanged(boolean isOpen, String activeTab) {
                if (kudosController != null) {
                    kudosController.onDrawerStateChanged(isOpen);
                }
            }
        });

        // 5. 点赞悬浮按钮控制器与 AO3 Hit 防误触追踪器
        kudosController = new ReaderKudosController(root);
        if (currentPalette != null) {
            kudosController.applyTheme(currentPalette);
        }
        ao3HitTracker = ReaderAo3HitTracker.create(this);

        String initBookId = (currentUri != null) ? currentUri.toString() : (currentTitle != null ? currentTitle : null);
        bottomConsoleController.setScopeContext(settingsManager, SettingContext.forReader(currentShelfId, initBookId));

        // 监听系统返回键：当抽屉处于展开状态时，优先收起抽屉（若处于更改规则子页则先返回目录），而不是直接退出阅读页
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (bottomConsoleController != null && bottomConsoleController.onBackPressed()) {
                    return;
                }
                if (bottomConsoleController != null && bottomConsoleController.isDrawerOpen()) {
                    bottomConsoleController.closeDrawer();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (bottomConsoleController != null && bottomConsoleController.onBackPressed()) {
            return;
        }
        if (bottomConsoleController != null && bottomConsoleController.isDrawerOpen()) {
            bottomConsoleController.closeDrawer();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isActivityResumed = true;
        if (ao3HitTracker != null) {
            ao3HitTracker.onResumed();
        }
        if (pendingTranslationReloadAfterClear) {
            pendingTranslationReloadAfterClear = false;
            if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                scheduleVisibleTranslation();
            }
        }
        if (skipNextResumeShelfLookup) {
            skipNextResumeShelfLookup = false;
            return;
        }
        if (settingsManager != null) {
            String bookId = (currentUri != null) ? currentUri.toString() : null;
            if (bookId != null) {
                Shelf shelf = AppServices.getShelfManager().getShelfForBook(bookId);
                currentShelfId = (shelf != null) ? shelf.getId() : null;
            }
            applyEffectiveSettings();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        resolveIntentAndLoadContent();
    }

    private boolean isCurrentDocumentHtml() {
        if (document != null && document.isHtml()) {
            return true;
        }
        String path = (currentUri != null) ? currentUri.getPath() : null;
        if (path == null && currentTitle != null) {
            path = currentTitle;
        }
        if (path != null) {
            String lower = path.toLowerCase(Locale.ROOT);
            return lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml");
        }
        return false;
    }

    private void showAddToShelfDialog() {
        String uriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : "mock://" + currentTitle);
        if (!isBookAlreadyInAnyShelf(uriStr)
                && currentUri != null
                && ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(currentUri.getScheme())) {
            boolean persisted = StorageManager.getInstance(this)
                    .takePersistableUriPermission(currentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!persisted) {
                promptPersistDocumentPermissionForShelf();
                return;
            }
        }
        openAddToShelfDialogNow();
    }

    private boolean isBookAlreadyInAnyShelf(@Nullable String uriStr) {
        io.github.lecret4.zreader.shelf.ShelfManager sm = AppServices.getShelfManager();
        if (uriStr != null && !uriStr.trim().isEmpty() && sm.getShelfForBook(uriStr) != null) {
            return true;
        }
        String workId = null;
        if (currentBookItem instanceof ShelfBook) {
            io.github.lecret4.zreader.shelf.model.AO3BindInfo info = ((ShelfBook) currentBookItem).getAo3BindInfo();
            if (info != null && info.isValid()) {
                workId = info.getWorkId();
            }
        } else if (currentBookItem instanceof FootprintBook) {
            workId = ((FootprintBook) currentBookItem).peekAo3WorkId();
        }
        if ((workId == null || workId.trim().isEmpty()) && currentParsedAo3Metadata != null && !currentParsedAo3Metadata.workId.isEmpty()) {
            workId = currentParsedAo3Metadata.workId;
        }
        return workId != null && !workId.trim().isEmpty() && sm.getShelfByAo3WorkId(workId.trim()) != null;
    }

    private void promptPersistDocumentPermissionForShelf() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new ZReaderConfirmDialog.Builder(this)
                .setTitle(getString(R.string.reader_persist_uri_title))
                .setMessage(getString(R.string.reader_persist_uri_message))
                .setNegativeButton(getString(R.string.common_cancel), null)
                .setPositiveButton(getString(R.string.reader_persist_uri_confirm), dialog -> {
                    try {
                        persistDocumentPickerLauncher.launch(FileUtils.createOpenDocumentIntent());
                    } catch (Exception e) {
                        Toast.makeText(this, getString(R.string.reader_persist_uri_picker_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void handlePersistableDocumentPickedForShelf(@NonNull Uri pickedUri) {
        final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if (!StorageManager.getInstance(this).takePersistableUriPermission(pickedUri, takeFlags)) {
            Toast.makeText(this, R.string.reader_persist_uri_failed, Toast.LENGTH_LONG).show();
            return;
        }
        String oldUriStr = (currentUri != null) ? currentUri.toString() : null;
        String newUriStr = pickedUri.toString();
        if (oldUriStr != null && !oldUriStr.equals(newUriStr)) {
            migrateReaderUriToPersisted(oldUriStr, pickedUri, newUriStr);
        } else {
            this.currentUri = pickedUri;
        }
        openAddToShelfDialogNow();
    }

    private void migrateReaderUriToPersisted(@NonNull String oldUriStr, @NonNull Uri pickedUri, @NonNull String newUriStr) {
        String pickedFileName = FileUtils.getFileName(this, pickedUri);
        if (this.currentTitle == null || this.currentTitle.trim().isEmpty()) {
            this.currentTitle = FileUtils.cleanDisplayTitle(pickedFileName);
        }

        ReadingProgressManager rpm = ReadingProgressManager.getInstance(this);
        ReadingProgress oldProgress = rpm.getProgress(oldUriStr);
        if (oldProgress != null) {
            rpm.removeProgress(oldUriStr);
            oldProgress.setUri(newUriStr);
            rpm.saveProgress(oldProgress);
        }

        StorageManager sm = StorageManager.getInstance(this);
        sm.migrateBookSettings(oldUriStr, newUriStr);
        sm.clearChapterCacheForFileSync(oldUriStr);
        GlossaryManager.getInstance(this).migrateBookUri(oldUriStr, newUriStr);

        FootprintManager fm = AppServices.getFootprintManager();
        fm.migrateFootprintUri(oldUriStr, newUriStr, pickedFileName, null);
        if (currentParsedAo3Metadata != null && currentParsedAo3Metadata.isValid()) {
            Ao3Utils.cacheMetadata(newUriStr, currentParsedAo3Metadata);
            fm.updateAo3Metadata(newUriStr, currentParsedAo3Metadata, currentParsedAo3Metadata.workId);
        }

        this.currentUri = pickedUri;
        Intent intent = getIntent();
        if (intent != null) {
            intent.putExtra(EXTRA_FILE_URI, newUriStr);
        }
        FootprintBook migratedFootprint = fm.findFootprint(newUriStr);
        if (migratedFootprint != null) {
            this.currentBookItem = migratedFootprint;
        } else if (this.currentBookItem != null && oldUriStr.equals(this.currentBookItem.getUri())) {
            this.currentBookItem = null;
        }

        if (StorageUriNormalizer.isValidTrackableUri(newUriStr)) {
            String sessionTitle = (currentTitle != null && !currentTitle.isEmpty())
                    ? currentTitle
                    : (document != null ? document.getTitle() : FileUtils.cleanDisplayTitle(pickedFileName));
            sm.saveActiveReadingSession(
                    newUriStr,
                    sessionTitle,
                    currentShelfId,
                    currentIntentAdultWarningConfirmed || Ao3AdultWarningHelper.isSessionAdultWarningConfirmed()
            );
        }
        applyEffectiveSettings();
    }

    private void openAddToShelfDialogNow() {
        String uriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : "mock://" + currentTitle);
        Runnable onShelfUpdated = () -> {
            String checkUri = (currentUri != null) ? currentUri.toString() : uriStr;
            if (checkUri != null) {
                Shelf shelf = AppServices.getShelfManager().getShelfForBook(checkUri);
                currentShelfId = (shelf != null) ? shelf.getId() : null;
                applyEffectiveSettings();
            }
        };
        if (currentBookItem != null && uriStr != null && uriStr.equals(currentBookItem.getUri())) {
            ShelfActionHelper.showAddToShelfDialog(this, currentBookItem, onShelfUpdated);
            return;
        }
        String fileName = (currentUri != null) ? FileUtils.getFileName(this, currentUri) : null;
        String title = (fileName != null && !fileName.trim().isEmpty())
                ? fileName
                : ((currentTitle != null) ? currentTitle : getString(R.string.common_current_book));
        String format;
        if (document != null && document.getFileType() != null && !document.getFileType().trim().isEmpty()) {
            format = document.getFileType().replace(".", "").toUpperCase(Locale.ROOT);
        } else if (fileName != null && !fileName.trim().isEmpty()) {
            format = FileUtils.getFileFormat(fileName);
        } else {
            format = "TXT";
        }
        int progress = 0;
        ReadingProgress p = ReadingProgressManager.getInstance(this).getProgress(uriStr);
        if (p != null) {
            progress = p.getProgressPercent();
        }
        ShelfActionHelper.showAddToShelfDialog(this, uriStr, title, format, progress, onShelfUpdated);
    }

    private void resolveIntentAndLoadContent() {
        final int gen = ++this.loadGeneration;
        dismissAdultWarningDialog();
        if (ao3HitTracker != null) {
            ao3HitTracker.onWorkCleared();
        }
        this.document = null;
        this.currentBookItem = null;
        this.currentUri = null;
        this.currentTitle = null;
        this.currentParsedAo3Metadata = null;
        this.lastReaderGlossaryStateKey = null;

        Intent intent = getIntent();
        this.currentShelfId = (intent != null) ? intent.getStringExtra(EXTRA_SHELF_ID) : null;
        this.currentIntentAdultWarningConfirmed = (intent != null)
                && intent.getBooleanExtra(EXTRA_ADULT_WARNING_CONFIRMED, false);
        this.isFromAutoResume = (intent != null)
                && intent.getBooleanExtra(EXTRA_FROM_AUTO_RESUME, false);
        boolean shelfResolvedFromIntent = (intent != null)
                && intent.getBooleanExtra(EXTRA_SHELF_ID_RESOLVED, false);

        Uri targetUri = null;
        String title = null;
        IBookItem bookItem = null;
        if (intent != null) {
            if (intent.hasExtra(EXTRA_BOOK_ITEM)) {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        bookItem = intent.getSerializableExtra(EXTRA_BOOK_ITEM, IBookItem.class);
                    } else {
                        bookItem = (IBookItem) intent.getSerializableExtra(EXTRA_BOOK_ITEM);
                    }
                } catch (Exception ignored) {}
            }
            if (bookItem != null) {
                this.currentBookItem = bookItem;
                if (bookItem.getUri() != null) {
                    targetUri = Uri.parse(bookItem.getUri());
                }
                title = bookItem.getDisplayName();
            } else if (intent.hasExtra(EXTRA_FILE_URI)) {
                String uriStr = intent.getStringExtra(EXTRA_FILE_URI);
                if (uriStr != null) {
                    targetUri = Uri.parse(uriStr);
                }
                title = intent.getStringExtra(EXTRA_FILE_TITLE);
            } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
                targetUri = intent.getData();
                title = FileUtils.getFileName(this, targetUri);
            }
        }

        String bookIdentifier = (targetUri != null) ? targetUri.toString() : (intent != null ? intent.getStringExtra(EXTRA_FILE_URI) : null);
        if (targetUri == null && bookIdentifier != null) {
            targetUri = Uri.parse(bookIdentifier);
        }

        String pendingFormat = null;
        if (bookItem != null) {
            pendingFormat = bookItem.getFormat();
        } else if (targetUri != null) {
            String fileNameFromUri = FileUtils.getFileName(this, targetUri);
            pendingFormat = FileUtils.getFileFormat((fileNameFromUri != null && fileNameFromUri.contains("."))
                    ? fileNameFromUri
                    : ((title != null && title.contains(".")) ? title : targetUri.toString()));
        }

        if (bookItem != null) {
            this.currentUri = targetUri;
            this.currentTitle = title;
            loadBookItem(bookItem, gen);
        } else if (targetUri != null) {
            this.currentUri = targetUri;
            this.currentTitle = title;
            loadFileFromUri(targetUri, title, pendingFormat, gen);
        } else {
            this.currentUri = null;
            this.currentTitle = (title != null && !title.isEmpty()) ? title : getString(R.string.reader_sample_doc_title);
            loadSampleReadingText();
        }

        if (!shelfResolvedFromIntent && currentShelfId == null && this.currentUri != null) {
            Shelf shelf = AppServices.getShelfManager().getShelfForBook(this.currentUri.toString());
            if (shelf != null) {
                currentShelfId = shelf.getId();
            }
        }

        String bookId = (this.currentUri != null) ? this.currentUri.toString() : (this.currentTitle != null ? this.currentTitle : null);
        applyEffectiveSettings();
        if (bottomConsoleController != null) {
            bottomConsoleController.setScopeContext(settingsManager, SettingContext.forReader(currentShelfId, bookId));
        }
    }

    private void loadBookItem(final IBookItem bookItem, final int gen) {
        final String prettyTitle = FileUtils.cleanDisplayTitle(bookItem.getDisplayName());
        this.currentTitle = prettyTitle;
        topBarController.setTitle(prettyTitle);
        contentController.setLoading(true);

        final boolean autoResume = this.isFromAutoResume;
        executorService.execute(() -> {
            try {
                final Document doc = Document.fromBookItem(ReaderActivity.this, bookItem);
                final boolean isAo3Work = Ao3WorkDetector.isAo3Work(doc);
                final List<ReaderBlock> prebuiltBlocks = isAo3Work
                        ? Collections.emptyList()
                        : doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
                final String preResolvedWorkId = Ao3WorkDetector.resolveWorkId(bookItem, doc, currentUri, ReaderActivity.this);
                runOnUiThread(() -> onDocumentParsedForLoad(
                        doc, bookItem.getReadingProgress(), bookItem.getFormat(), prebuiltBlocks, preResolvedWorkId, gen));
            } catch (final Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        UiText.res(R.string.error_src_reader_load_book), UiText.raw(e.getMessage()), e);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                        return;
                    }
                    contentController.setLoading(false);
                    if (autoResume) {
                        StorageManager.getInstance(ReaderActivity.this).clearActiveReadingSession();
                        Toast.makeText(ReaderActivity.this, R.string.reader_toast_last_work_unavailable, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    Toast.makeText(ReaderActivity.this, getString(R.string.reader_toast_open_file_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void loadFileFromUri(final Uri uri, final String displayTitle, final String pendingFormat, final int gen) {
        final String prettyTitle = FileUtils.cleanDisplayTitle(displayTitle != null ? displayTitle : FileUtils.getFileName(this, uri));
        this.currentTitle = prettyTitle;
        topBarController.setTitle(prettyTitle);
        contentController.setLoading(true);
        final boolean autoResume = this.isFromAutoResume;

        executorService.execute(() -> {
            try {
                IBookItem resolvedBook = null;
                String resolvedShelfId = null;
                if (autoResume && uri != null) {
                    // 后台按 URI 补查书架/足迹元数据，避免启动阶段在主线程同步反序列化 Shelf JSON
                    ShelfBook shelfBook = AppServices.getShelfManager().findBook(uri.toString());
                    if (shelfBook != null) {
                        resolvedBook = shelfBook;
                        Shelf shelf = AppServices.getShelfManager().getShelfForBook(uri.toString());
                        if (shelf != null) {
                            resolvedShelfId = shelf.getId();
                        }
                    } else {
                        FootprintBook fp = AppServices.getFootprintManager().findFootprint(uri.toString());
                        if (fp != null) {
                            resolvedBook = fp;
                        }
                    }
                }
                final Document doc = (resolvedBook != null)
                        ? Document.fromBookItem(ReaderActivity.this, resolvedBook)
                        : FileUtils.parseDocument(ReaderActivity.this, uri, prettyTitle);
                final boolean isAo3Work = Ao3WorkDetector.isAo3Work(doc);
                final List<ReaderBlock> prebuiltBlocks = isAo3Work
                        ? Collections.emptyList()
                        : doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
                final String preResolvedWorkId = Ao3WorkDetector.resolveWorkId(resolvedBook, doc, uri, ReaderActivity.this);
                final IBookItem finalBook = resolvedBook;
                final String finalShelfId = resolvedShelfId;
                final String finalFormat = (resolvedBook != null && resolvedBook.getFormat() != null)
                        ? resolvedBook.getFormat() : pendingFormat;
                final ReadingProgress directProgress = (resolvedBook != null) ? resolvedBook.getReadingProgress() : null;
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                        return;
                    }
                    if (finalBook != null) {
                        this.currentBookItem = finalBook;
                    }
                    if (finalShelfId != null && !finalShelfId.equals(this.currentShelfId)) {
                        this.currentShelfId = finalShelfId;
                        applyEffectiveSettings();
                    }
                    onDocumentParsedForLoad(doc, directProgress, finalFormat, prebuiltBlocks, preResolvedWorkId, gen);
                });
            } catch (final Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        UiText.res(R.string.error_src_reader_parse_file), UiText.raw(e.getMessage()), e);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                        return;
                    }
                    contentController.setLoading(false);
                    if (autoResume) {
                        StorageManager.getInstance(ReaderActivity.this).clearActiveReadingSession();
                        Toast.makeText(ReaderActivity.this, R.string.reader_toast_last_work_unavailable, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    Toast.makeText(ReaderActivity.this, getString(R.string.reader_toast_open_file_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void onDocumentParsedForLoad(
            final Document doc,
            final ReadingProgress directProgress,
            final String formatHint,
            @Nullable final List<ReaderBlock> prebuiltBlocks,
            @Nullable final String preResolvedWorkId,
            final int gen
    ) {
        if (isDestroyed() || isFinishing() || gen != loadGeneration) {
            return;
        }
        contentController.setLoading(false);
        if (!currentIntentAdultWarningConfirmed
                && Ao3AdultWarningHelper.shouldWarnForDocument(ReaderActivity.this, currentBookItem, doc)) {
            dismissAdultWarningDialog();
            adultWarningDialog = Ao3AdultWarningHelper.showWarningDialog(
                    ReaderActivity.this,
                    getThemeScope(),
                    () -> {
                        if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                            return;
                        }
                        currentIntentAdultWarningConfirmed = true;
                        adultWarningDialog = null;
                        bindDocumentToReader(doc, directProgress, formatHint, prebuiltBlocks, preResolvedWorkId);
                    },
                    () -> {
                        if (gen != loadGeneration) {
                            return;
                        }
                        adultWarningDialog = null;
                        if (!isFinishing() && !isDestroyed()) {
                            finish();
                        }
                    }
            );
            return;
        }
        bindDocumentToReader(doc, directProgress, formatHint, prebuiltBlocks, preResolvedWorkId);
    }

    private void dismissAdultWarningDialog() {
        if (adultWarningDialog != null && adultWarningDialog.isShowing()) {
            adultWarningDialog.dismiss();
        }
        adultWarningDialog = null;
    }

    private void bindDocumentToReader(Document doc) {
        bindDocumentToReader(doc, null, null, null, null);
    }

    private void bindDocumentToReader(Document doc,
                                      @Nullable ReadingProgress directProgress,
                                      @Nullable String formatHint,
                                      @Nullable List<ReaderBlock> prebuiltBlocks,
                                      @Nullable String preResolvedWorkId) {
        if (isDestroyed() || isFinishing()) return;
        this.document = doc;
        topBarController.setTitle(doc.getTitle());

        String bookIdentifier = (currentUri != null) ? currentUri.toString() : (currentTitle != null ? currentTitle : (doc != null ? doc.getTitle() : ""));
        SettingContext readerCtx = SettingContext.forReader(currentShelfId, bookIdentifier);
        List<ReaderBlock> blocks = (prebuiltBlocks != null)
                ? prebuiltBlocks
                : (Ao3WorkDetector.isAo3Work(doc) ? Collections.emptyList() : doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE));

        boolean savedTransEnabled = isReaderTranslationEnabledSetting();
        if (translationCoordinator != null) {
            translationCoordinator.setSettingsManager(settingsManager);
            translationCoordinator.setSettingContext(readerCtx);
            if (savedTransEnabled) {
                translationCoordinator.startTranslation();
            } else {
                translationCoordinator.stopTranslation();
            }
        }
        contentController.setContext(settingsManager, readerCtx);
        contentController.bindDocument(doc, isCurrentDocumentHtml(), translationCoordinator, bookIdentifier, blocks);

        String initShelfName = null;
        if (currentShelfId != null) {
            io.github.lecret4.zreader.shelf.model.Shelf s = AppServices.getShelfManager().getShelfById(currentShelfId);
            if (s != null) initShelfName = s.getName();
        }
        String initUriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : null);
        bottomConsoleController.setBookContext(bookIdentifier != null ? bookIdentifier : initUriStr, initUriStr, currentShelfId, initShelfName);
        bottomConsoleController.setDocument(doc, 0);
        bottomConsoleController.setScopeContext(settingsManager, readerCtx);
        bottomConsoleController.refreshSettings();
        bottomConsoleController.setTranslationActive(savedTransEnabled);

        String resolvedWorkId = (preResolvedWorkId != null)
                ? preResolvedWorkId
                : Ao3WorkDetector.resolveWorkId(currentBookItem, doc, currentUri, this);
        contentController.setAo3WorkId(resolvedWorkId);
        if (ao3HitTracker != null) {
            ao3HitTracker.onWorkOpened(resolvedWorkId);
        }
        if (kudosController != null) {
            String wTitle = (currentTitle != null && !currentTitle.isEmpty()) ? currentTitle : (doc != null ? doc.getTitle() : "");
            kudosController.setWorkInfo(resolvedWorkId, wTitle);
            if (currentPalette != null) {
                kudosController.applyTheme(currentPalette);
            }
        }

        String uriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : null);
        if (uriStr == null && currentTitle != null) {
            uriStr = "mock://" + currentTitle;
        }
        ReadingProgress progress = null;
        if (uriStr != null) {
            ReadingProgressManager rpm = ReadingProgressManager.getInstance(this);
            progress = rpm.getProgress(uriStr);
            if (progress == null) {
                String normKey = FootprintManager.normalizeUriKey(uriStr);
                if (!normKey.isEmpty() && !normKey.equals(uriStr)) {
                    progress = rpm.getProgress(normKey);
                }
            }
        }
        if (progress == null) {
            progress = directProgress;
        }

        if (progress != null && (progress.getChapterIndex() > 0 || progress.getNodeIndex() > 0 || progress.getOffsetY() != 0 || progress.getProgressPercent() > 0)) {
            contentController.restoreProgress(progress, blocks);
            int chIdx = contentController.getCurrentChapterIndex();
            Chapter ch = doc.getChapter(chIdx);
            bottomConsoleController.setProgress(progress.getProgressPercent());
            bottomConsoleController.updateChapter(chIdx, doc.getChapterCount(), ch != null ? ch.getTitle() : "");
        } else {
            currentChapterIndex = 0;
            bottomConsoleController.setProgress(0);
            bottomConsoleController.updateChapter(0, doc.getChapterCount(), doc.getChapter(0) != null ? doc.getChapter(0).getTitle() : "");
        }

        if (savedTransEnabled) {
            scheduleVisibleTranslation();
        }

        if (uriStr != null && !uriStr.startsWith("mock://")) {
            final String finalUriStr = uriStr;
            final String finalFormatHint = formatHint;
            final ReadingProgress finalProgress = progress;
            final String finalResolvedWorkId = resolvedWorkId;
            final IBookItem finalBookItem = currentBookItem;
            final String finalShelfId = currentShelfId;
            final String finalTitle = currentTitle;
            final boolean finalAdultConfirmed = currentIntentAdultWarningConfirmed || Ao3AdultWarningHelper.isSessionAdultWarningConfirmed();
            android.os.Looper.myQueue().addIdleHandler(() -> {
                if (isDestroyed() || isFinishing() || document != doc) {
                    return false;
                }
                persistOpenedBookStateAfterFirstFrame(
                        doc, finalUriStr, finalTitle, finalBookItem, finalShelfId,
                        finalFormatHint, finalProgress, finalResolvedWorkId, finalAdultConfirmed);
                return false;
            });
        }

        checkAndTriggerAsyncChapterParsing(doc);
    }

    private void persistOpenedBookStateAfterFirstFrame(@NonNull Document doc,
                                                       @NonNull String uriStr,
                                                       @Nullable String titleSnapshot,
                                                       @Nullable IBookItem bookItemSnapshot,
                                                       @Nullable String shelfIdSnapshot,
                                                       @Nullable String formatHint,
                                                       @Nullable ReadingProgress progress,
                                                       @Nullable String resolvedWorkId,
                                                       boolean adultConfirmed) {
        if (StorageUriNormalizer.isValidTrackableUri(uriStr)
                && (!uriStr.startsWith("content://")
                || StorageManager.getInstance(this).hasPersistedReadUriPermission(Uri.parse(uriStr)))) {
            String sessionTitle = (titleSnapshot != null && !titleSnapshot.isEmpty()) ? titleSnapshot : doc.getTitle();
            StorageManager.getInstance(this).saveActiveReadingSession(
                    uriStr,
                    sessionTitle,
                    shelfIdSnapshot,
                    adultConfirmed
            );
        }
        io.github.lecret4.zreader.shelf.ShelfManager sm = AppServices.getShelfManager();
        sm.updateBookAccessTime(uriStr);
        Shelf shelf = sm.getShelfForBook(uriStr);
        String shelfName = (shelf != null) ? shelf.getName() : null;

        FootprintManager fm = AppServices.getFootprintManager();
        if (bookItemSnapshot != null) {
            fm.recordOrUpdateAccess(bookItemSnapshot, shelfName);
        } else {
            String resolvedFmt = formatHint;
            if ((resolvedFmt == null || resolvedFmt.trim().isEmpty())
                    && doc.getFileType() != null && !doc.getFileType().trim().isEmpty()) {
                resolvedFmt = doc.getFileType().replace(".", "").toUpperCase(Locale.ROOT);
            }
            if (resolvedFmt == null || resolvedFmt.trim().isEmpty()) {
                resolvedFmt = "TXT";
            }
            int initPercent = (progress != null) ? progress.getProgressPercent() : -1;
            String recTitle = (titleSnapshot != null && !titleSnapshot.isEmpty()) ? titleSnapshot : doc.getTitle();
            fm.recordOrUpdateAccess(uriStr, recTitle, resolvedFmt, initPercent, shelfName);
        }
        if (shelfName == null) {
            fm.syncBookShelfName(uriStr, null);
        }

        int activeChIdx = (progress != null) ? progress.getChapterIndex() : 0;
        Chapter activeCh = doc.getChapter(activeChIdx);
        String activeChTitle = (activeCh != null) ? activeCh.getTitle() : null;
        fm.updateChapterInfo(uriStr, activeChIdx, doc.getChapterCount(), activeChTitle);
        if ((resolvedWorkId != null && !resolvedWorkId.isEmpty()) || Ao3WorkDetector.isAo3Work(doc)) {
            executorService.execute(() -> {
                try {
                    Ao3Utils.Ao3WorkMetadata meta = null;
                    java.io.File localFile = ShelfBook.resolveLocalFile(uriStr);
                    if (localFile != null && localFile.exists()) {
                        meta = Ao3Utils.extractMetadata(localFile);
                    } else if (doc.getSourceLength() > 0) {
                        meta = Ao3Utils.extractMetadata(doc);
                    }
                    if (meta != null && meta.isValid()) {
                        Ao3Utils.cacheMetadata(uriStr, meta);
                        final Ao3Utils.Ao3WorkMetadata parsedMeta = meta;
                        runOnUiThread(() -> {
                            if (!isDestroyed() && !isFinishing() && document == doc) {
                                this.currentParsedAo3Metadata = parsedMeta;
                            }
                        });
                    }
                    AppServices.getFootprintManager().updateAo3Metadata(uriStr, meta, resolvedWorkId);
                    AppServices.getShelfManager().updateBookAo3Metadata(uriStr, meta, resolvedWorkId);
                } catch (Exception ignored) {
                }
            });
        }
    }
    private void checkAndTriggerAsyncChapterParsing(final Document doc) {
        if (doc == null || doc.getSourceLength() <= 0) return;
        // 如果是 AO3 作品，章节已由 Ao3WorkModel 直接解析，跳过正则解析
        if (Ao3WorkDetector.isAo3Work(doc)) {
            return;
        }
        // 如果已经有由数据库缓存加载出的多个章节，无需重复解析
        if (doc.getChapters() != null && doc.getChapters().size() > 1) {
            return;
        }

        final String bookIdentifier = (currentUri != null) ? currentUri.toString() : (currentTitle != null ? currentTitle : "sample");
        final SettingContext readerCtx = SettingContext.forReader(currentShelfId, bookIdentifier);

        String r = (settingsManager != null) ? settingsManager.get(SettingKey.CHAPTER_REGEX, String.class, readerCtx) : null;
        if (r == null || r.trim().isEmpty()) {
            r = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }
        try {
            java.util.regex.Pattern.compile(r);
        } catch (Exception e) {
            r = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }
        final String regex = r;
        final int cacheSizeMb = io.github.lecret4.zreader.storage.db.ChapterCacheDbHelper.DEFAULT_MAX_CACHE_MB;

        executorService.execute(() -> {
            try {
                final List<Chapter> parsed = ChapterParser.parseChapters(doc, regex);
                if (parsed != null && !parsed.isEmpty()) {
                    doc.setChapters(parsed);
                    StorageManager.getInstance(ReaderActivity.this)
                            .putCachedChaptersSync(bookIdentifier, doc.getSourceLength(), regex, parsed, cacheSizeMb);

                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing() || document != doc) return;

                        // 平滑重排块（使块边界与各章节对齐，同时呈现章节首标题）
                        List<ReaderBlock> newBlocks = doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
                        if (contentController != null) {
                            ReaderAnchorModel anchor = contentController.captureAnchor();
                            contentController.setBlocks(newBlocks);
                            contentController.restoreAnchor(anchor, null);
                            if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                                scheduleVisibleTranslation();
                            }
                        }

                        // 静默刷新底部栏与目录抽屉
                        if (bottomConsoleController != null) {
                            long curOffset = (contentController != null) ? contentController.getCurrentReadingOffset() : 0L;
                            Chapter currentCh = doc.findChapterByOffset(curOffset);
                            if (currentCh != null) {
                                currentChapterIndex = currentCh.getIndex();
                            }
                            bottomConsoleController.setDocument(doc, currentChapterIndex);
                            if (currentCh != null) {
                                bottomConsoleController.updateChapter(currentChapterIndex, doc.getChapterCount(), currentCh.getTitle());
                                if (currentCh.getContentLength() > 0) {
                                    int pct = (int) Math.max(0, Math.min(100, ((curOffset - currentCh.getStartIndexOnContent()) * 100.0) / currentCh.getContentLength()));
                                    bottomConsoleController.setProgress(pct);
                                }
                                if (bookIdentifier != null && !bookIdentifier.startsWith("mock://")) {
                                    AppServices.getFootprintManager().updateChapterInfo(
                                            bookIdentifier, currentChapterIndex, doc.getChapterCount(), currentCh.getTitle());
                                }
                            }
                        }
                    });
                }
            } catch (Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        UiText.res(R.string.error_src_reader_async_chapters),
                        UiText.res(R.string.error_msg_reader_async_chapters_failed),
                        e);
                android.util.Log.w("ReaderActivity", "Async chapter parsing error", e);
            }
        });
    }

    private void loadSampleReadingText() {
        sampleTextContent = getString(R.string.reader_sample_body);
        try {
            ByteArrayRandomAccessSource src = new ByteArrayRandomAccessSource(sampleTextContent, StandardCharsets.UTF_8);
            byte[] bytes = sampleTextContent.getBytes(StandardCharsets.UTF_8);
            long totalLen = bytes.length;
            List<Chapter> chapters = new ArrayList<>();
            int numCh = 16;
            for (int i = 0; i < numCh; i++) {
                long st = (totalLen * i) / numCh;
                long en = (totalLen * (i + 1)) / numCh;
                chapters.add(new Chapter(i, getString(R.string.reader_sample_chapter_title_format, i + 1, i + 1), st, en));
            }
            Document sampleDoc = new Document(src, getString(R.string.reader_sample_doc_title), StandardCharsets.UTF_8, null, chapters);
            this.currentBookItem = null;
            bindDocumentToReader(sampleDoc);
        } catch (Exception e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_reader_sample_text),
                    UiText.res(R.string.error_msg_reader_sample_load_failed),
                    e);
            android.util.Log.e("ReaderActivity", "Failed to load sample text", e);
        }
    }

    private void setupInsets() {
        final View rootLayout = findViewById(R.id.reader_root_layout);
        if (rootLayout == null) return;

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, insets) -> {
            androidx.core.graphics.Insets systemBarInsets = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );

            int top = systemBarInsets.top;
            int bottom = systemBarInsets.bottom;
            if (top > 0) {
                lastStatusBarHeight = top;
            }
            if (bottom > 0) {
                lastNavBarHeight = bottom;
            }

            if (topBarController != null) {
                topBarController.setStatusBarHeight(top);
            }

            if (bottomConsoleController != null) {
                bottomConsoleController.setNavBarHeight(bottom);
            }

            if (kudosController != null) {
                kudosController.setNavBarHeight(bottom);
            }

            updateReaderContentPadding();

            return insets;
        });
    }

    private boolean isHideStatusBar(@NonNull SettingContext readerCtx) {
        return settingsManager == null || settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, true);
    }

    private boolean isTransparentStatusBar(@NonNull SettingContext readerCtx) {
        return settingsManager == null || settingsManager.get(SettingKey.TRANSPARENT_STATUS_BAR, Boolean.class, readerCtx, true);
    }

    private boolean isHideNavBar(@NonNull SettingContext readerCtx) {
        return settingsManager == null || settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, true);
    }

    private int resolveStatusBarHeightPx() {
        float density = getResources().getDisplayMetrics().density;
        return lastStatusBarHeight > 0 ? lastStatusBarHeight : (int) (24 * density);
    }

    private void updateStatusBarBgStrip(@NonNull SettingContext readerCtx, @Nullable ReaderThemePalette palette) {
        if (viewReaderStatusBarBg == null) return;
        boolean hideStatusBar = isHideStatusBar(readerCtx);
        boolean transparentStatusBar = isTransparentStatusBar(readerCtx);
        if (!hideStatusBar && !transparentStatusBar && palette != null) {
            int sbHeight = resolveStatusBarHeightPx();
            android.view.ViewGroup.LayoutParams lp = viewReaderStatusBarBg.getLayoutParams();
            if (lp != null && lp.height != sbHeight) {
                lp.height = sbHeight;
                viewReaderStatusBarBg.setLayoutParams(lp);
            }
            viewReaderStatusBarBg.setBackgroundColor(palette.barBg);
            viewReaderStatusBarBg.setVisibility(View.VISIBLE);
        } else {
            viewReaderStatusBarBg.setVisibility(View.GONE);
        }
    }

    private void updateReaderContentPadding() {
        float density = getResources().getDisplayMetrics().density;
        SettingContext readerCtx = getReaderSettingContext();
        boolean hideStatusBar = isHideStatusBar(readerCtx);
        boolean hideNavBar = isHideNavBar(readerCtx);

        int padTop;
        if (hideStatusBar) {
            padTop = (int) (12 * density);
        } else {
            padTop = resolveStatusBarHeightPx() + (int) (8 * density);
        }

        int padBottom;
        if (hideNavBar) {
            padBottom = (int) (16 * density);
        } else {
            int nbHeight = lastNavBarHeight > 0 ? lastNavBarHeight : (int) (24 * density);
            padBottom = nbHeight + (int) (16 * density);
        }

        if (contentController != null) {
            contentController.setContentVerticalPadding(padTop, padBottom);
        } else {
            RecyclerView rv = findViewById(R.id.reader_recycler_view);
            if (rv != null) {
                rv.setPadding(rv.getPaddingLeft(), padTop, rv.getPaddingRight(), padBottom);
            }
        }
        updateStatusBarBgStrip(readerCtx, currentPalette);
    }

    private void openSettingsActivity() {
        openSettingsCategory(null);
    }

    private void openSettingsCategory(SettingsCategory category) {
        Intent intent = new Intent(ReaderActivity.this, SettingsActivity.class);
        if (category != null) {
            intent.putExtra(SettingsActivity.EXTRA_TARGET_PAGE, category.name());
        }
        if (currentUri != null) {
            intent.putExtra(SettingsActivity.EXTRA_FILE_URI, currentUri.toString());
        }
        String title = currentTitle != null ? currentTitle : (document != null ? document.getTitle() : "");
        intent.putExtra(SettingsActivity.EXTRA_FILE_TITLE, title);
        if (currentShelfId != null) {
            intent.putExtra(SettingsActivity.EXTRA_SHELF_ID, currentShelfId);
            Shelf s = AppServices.getShelfManager().getShelfById(currentShelfId);
            if (s != null) {
                intent.putExtra(SettingsActivity.EXTRA_SHELF_NAME, s.getName());
            }
        }
        startActivity(intent);
    }

    private static boolean hasRelevantReaderKey(@Nullable Set<SettingKey> changedKeys) {
        if (changedKeys == null || changedKeys.isEmpty()) return true;
        for (SettingKey key : changedKeys) {
            if (!isIgnoredReaderKey(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isIgnoredReaderKey(@NonNull SettingKey key) {
        switch (key) {
            case APP_THEME:
            case APP_BRIGHTNESS:
            case AO3_TRANSLATION_ENABLED:
            case AO3_FILTER_HISTORY_LIMIT:
            case AO3_FILTER_HISTORY_SEARCH_IMMEDIATELY:
            case AO3_FILTER_HISTORY_ACTIVE_TAB:
            case KUDOS_RETRY_INTERVAL_SECONDS:
            case SKIP_ADULT_CONTENT_WARNING:
            case RESUME_LAST_READING:
            case APP_CACHE_OVERVIEW:
            case APP_CACHE_TRANSLATION:
            case TRANS_CACHE_SIZE_MB:
            case APP_CACHE_DOWNLOADED_WORKS:
            case APP_CACHE_NETWORK_RESPONSE:
            case AO3_NETWORK_CACHE_SIZE_MB:
            case AO3_CACHE_SHORT_TTL_MINUTES:
            case AO3_CACHE_LONG_TTL_MINUTES:
            case APP_CACHE_ORPHAN_WORKS:
            case TRANS_AO3_OFFSCREEN:
            case TRANS_AO3_WORK_BATCH_SIZE:
                return true;
            default:
                String name = key.name();
                return name.startsWith("AO3_CARD_") || name.startsWith("AO3_SERIES_");
        }
    }

    private void setupSettingsListener() {
        settingsChangeListener = (changedCtx, changedKeys) -> {
            if (changedCtx != null
                    && !changedCtx.isGlobal()
                    && !(changedCtx.isShelf() && currentShelfId != null && Objects.equals(currentShelfId, changedCtx.getShelfId()))
                    && !(changedCtx.isSingleBook() && currentUri != null && Objects.equals(currentUri.toString(), changedCtx.getBookUri()))) {
                return;
            }
            if (!hasRelevantReaderKey(changedKeys)) {
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                SettingContext readerCtx = getReaderSettingContext();
                long currentRev = settingsManager != null ? settingsManager.getRevision(readerCtx) : -1L;
                if (currentRev != -1L
                        && currentRev == lastListenerAppliedRevision
                        && Objects.equals(readerCtx, lastListenerAppliedContext)) {
                    return;
                }
                applyEffectiveSettings();
            });
        };
        settingsManager.registerListener(settingsChangeListener);
    }

    @NonNull
    private SettingContext getReaderSettingContext() {
        String bookId = (currentUri != null)
                ? currentUri.toString()
                : (currentTitle != null ? currentTitle : (document != null ? document.getTitle() : null));
        return SettingContext.forReader(currentShelfId, bookId);
    }

    @NonNull
    private String buildReaderGlossaryStateKey(@NonNull SettingContext readerCtx) {
        boolean placeholderMode = settingsManager == null || Boolean.TRUE.equals(
                settingsManager.get(SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE, Boolean.class, readerCtx, true));
        boolean injectPrompt = settingsManager == null || Boolean.TRUE.equals(
                settingsManager.get(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT, Boolean.class, readerCtx, true));
        return placeholderMode + "|" + injectPrompt + "|" + (currentShelfId != null ? currentShelfId : "");
    }

    private void handleGlossaryChanged(@NonNull GlossaryManager.GlossaryChangeEvent event) {
        SettingContext readerCtx = getReaderSettingContext();
        if (document == null || contentController == null) {
            lastReaderGlossaryStateKey = buildReaderGlossaryStateKey(readerCtx);
            return;
        }
        List<GlossaryEntry> targetEntries = ReaderGlossaryInvalidator.collectRelevantEntries(event, readerCtx);
        if (targetEntries == null) {
            resetTranslationsForGlossaryContextChange(readerCtx);
            return;
        }
        if (targetEntries.isEmpty()) {
            return;
        }

        List<Ao3Node> candidates = collectGlossaryCandidateNodes();
        if (candidates.isEmpty() || glossaryExecutor.isShutdown()) {
            return;
        }

        final Document docSnapshot = this.document;
        SettingManager sm = (settingsManager != null) ? settingsManager : AppServices.getSettingManager();
        String targetLangStr = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, readerCtx, this);
        final Language targetLang = Language.from(targetLangStr);
        final Object translationMethod = (sm != null)
                ? sm.get(SettingKey.TRANSLATION_METHOD, readerCtx)
                : 0;

        glossaryExecutor.execute(() -> {
            List<ReaderGlossaryInvalidator.NodeSlotInvalidation> hits =
                    ReaderGlossaryInvalidator.scanMatchingSlots(
                            candidates, targetEntries, targetLang, readerCtx, translationMethod);
            if (hits.isEmpty()) {
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || document != docSnapshot || contentController == null) {
                    return;
                }
                Set<Ao3Node> invalidatedNodes = ReaderGlossaryInvalidator.applySlotInvalidations(
                        hits, translationCoordinator, getReaderSettingContext());
                if (invalidatedNodes.isEmpty()) {
                    return;
                }
                refreshVisibleInvalidatedNodes(invalidatedNodes);
                triggerActiveTranslationReload();
            });
        });
    }

    private void resetTranslationsForGlossaryContextChange(@NonNull SettingContext readerCtx) {
        if (translationCoordinator != null) {
            translationCoordinator.stopScopeTasks(readerCtx);
        }
        clearReaderLoadedTranslations();
        triggerActiveTranslationReload();
    }

    private void triggerActiveTranslationReload() {
        if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
            if (isActivityResumed) {
                scheduleVisibleTranslation();
            } else {
                pendingTranslationReloadAfterClear = true;
            }
        }
    }

    @NonNull
    private List<Ao3Node> collectGlossaryCandidateNodes() {
        if (contentController == null) {
            return Collections.emptyList();
        }
        RecyclerView.Adapter<?> adapter = contentController.getAdapter();
        if (adapter instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) adapter;
            List<Ao3Node> result = new ArrayList<>();
            List<Ao3Node> displayNodes = ao3Engine.getDisplayNodes();
            if (displayNodes != null) {
                for (int i = 0; i < displayNodes.size(); i++) {
                    Ao3Node node = displayNodes.get(i);
                    if (node != null && node.hasActiveOrCompletedTranslation()) {
                        result.add(node);
                    }
                }
            }
            Ao3WorkModel model = ao3Engine.getAo3WorkModel();
            if (model != null) {
                result.addAll(model.snapshotActiveTranslatedNodes());
            }
            return result;
        }
        if (translationCoordinator != null) {
            return translationCoordinator.snapshotActiveChapterParagraphNodes();
        }
        return Collections.emptyList();
    }

    private void refreshVisibleInvalidatedNodes(@NonNull Set<Ao3Node> invalidatedNodes) {
        if (contentController == null || invalidatedNodes.isEmpty()) {
            return;
        }
        contentController.refreshNodesIfVisible(invalidatedNodes);
    }

    private void applyEffectiveSettings() {
        if (settingsManager == null) {
            settingsManager = AppServices.getSettingManager();
        }
        SettingContext readerCtx = getReaderSettingContext();
        if (settingsManager != null) {
            lastListenerAppliedRevision = settingsManager.getRevision(readerCtx);
            lastListenerAppliedContext = readerCtx;
        }
        String newGlossaryStateKey = buildReaderGlossaryStateKey(readerCtx);
        if (lastReaderGlossaryStateKey == null) {
            lastReaderGlossaryStateKey = newGlossaryStateKey;
        } else if (!newGlossaryStateKey.equals(lastReaderGlossaryStateKey)) {
            lastReaderGlossaryStateKey = newGlossaryStateKey;
            resetTranslationsForGlossaryContextChange(readerCtx);
        }
        this.currentPalette = ReaderThemePalette.get(settingsManager, readerCtx);

        if (translationCoordinator != null) {
            translationCoordinator.setSettingsManager(settingsManager);
            translationCoordinator.setSettingContext(readerCtx);
            if (document != null) {
                boolean savedEnabled = isReaderTranslationEnabledSetting();
                if (savedEnabled != translationCoordinator.isTranslationActive()) {
                    if (savedEnabled) {
                        translationCoordinator.startTranslation();
                    } else {
                        translationCoordinator.stopTranslation();
                    }
                    if (contentController != null) {
                        contentController.notifyDataSetChanged();
                    }
                    if (savedEnabled) {
                        scheduleVisibleTranslation();
                    }
                }
            }
        }

        if (contentController != null) {
            contentController.setContext(settingsManager, readerCtx);
            contentController.applySettings();
            contentController.ensureBlocksIfMissing(document);
        }

        boolean keepScreenOn = (settingsManager != null) && settingsManager.get(SettingKey.KEEP_SCREEN_ON, Boolean.class, readerCtx, false);
        if (document != null && keepScreenOn) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        ReaderThemeHelper.updateSystemBars(this, isHideStatusBar(readerCtx), isHideNavBar(readerCtx), isOverlayVisible);
        applyReaderBackgroundAndTheme(readerCtx, currentPalette);
        updateReaderContentPadding();

        if (topBarController != null) {
            topBarController.applyTheme(currentPalette);
        }

        if (bottomConsoleController != null) {
            String sName = null;
            if (currentShelfId != null) {
                io.github.lecret4.zreader.shelf.model.Shelf s = AppServices.getShelfManager().getShelfById(currentShelfId);
                if (s != null) sName = s.getName();
            }
            String uStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : null);
            String bookId = readerCtx.getBookUri();
            bottomConsoleController.setBookContext(bookId != null ? bookId : uStr, uStr, currentShelfId, sName);
            bottomConsoleController.setScopeContext(settingsManager, readerCtx);
            bottomConsoleController.refreshSettings();
            bottomConsoleController.applyTheme(currentPalette);
            if (translationCoordinator != null) {
                bottomConsoleController.setTranslationActive(translationCoordinator.isTranslationActive());
            }
        }

        if (kudosController != null && currentPalette != null) {
            kudosController.applyTheme(currentPalette);
        }
    }

    private void applyGlobalSettingChange(SettingKey propertyKey, Object value) {
        if (settingsManager == null) settingsManager = AppServices.getSettingManager();
        if (settingsManager == null) return;
        settingsManager.set(propertyKey, value, SettingContext.global());
        applyEffectiveSettings();
    }

    private void applyQuickSettingChange(SettingKey propertyKey, Object value) {
        if (settingsManager == null) return;
        settingsManager.batchUpdate(editor -> {
            editor.set(propertyKey, value, SettingContext.global());
            if (currentShelfId != null) {
                editor.reset(propertyKey, SettingContext.shelf(currentShelfId));
            }
            if (currentUri != null) {
                editor.reset(propertyKey, SettingContext.forReader(currentShelfId, currentUri.toString()));
            }
        });
        applyEffectiveSettings();
    }

    private boolean isReaderTranslationEnabledSetting() {
        return settingsManager != null
                && Boolean.TRUE.equals(settingsManager.get(SettingKey.READER_TRANSLATION_ENABLED, Boolean.class, SettingContext.global(), false));
    }

    private final Runnable visibleTranslationRunnable = this::enqueueVisibleTranslationNow;

    private void enqueueVisibleTranslationNow() {
        if (isDestroyed() || isFinishing() || contentController == null || translationCoordinator == null) {
            return;
        }
        contentController.removeFromContent(visibleTranslationRunnable);
        if (!translationCoordinator.isTranslationActive()) {
            return;
        }
        contentController.enqueueVisibleTranslation(translationCoordinator);
    }

    private void scheduleVisibleTranslation() {
        if (contentController != null && translationCoordinator != null) {
            contentController.postToContent(visibleTranslationRunnable);
        }
    }

    private void applyScopedLanguageSettingChange(@NonNull SettingKey key, @NonNull String value) {
        if (settingsManager == null) return;
        SettingContext ctx = getReaderSettingContext();
        SettingManager.LayerSource layer = settingsManager.resolveLayerSource(key, ctx);
        if (layer == SettingManager.LayerSource.BOOK && ctx.getBookUri() != null) {
            settingsManager.set(key, value, ctx);
        } else if (layer == SettingManager.LayerSource.SHELF && ctx.getShelfId() != null) {
            settingsManager.set(key, value, SettingContext.shelf(ctx.getShelfId()));
        } else {
            settingsManager.set(key, value, SettingContext.global());
        }
    }

    private void handleDrawerSourceLanguageChanged(@NonNull String sourceLangCode) {
        if (settingsManager == null) settingsManager = AppServices.getSettingManager();
        Language prevSource = TranslationUtils.resolveEffectiveSourceLanguage(settingsManager, getReaderSettingContext());
        Language nextSource = Language.from(sourceLangCode);
        if (nextSource == Language.UNKNOWN) {
            nextSource = Language.AUTO;
        }
        applyScopedLanguageSettingChange(SettingKey.TRANS_SOURCE_LANG, sourceLangCode);
        applyEffectiveSettings();
        if (prevSource != nextSource && translationCoordinator != null && translationCoordinator.isTranslationActive()) {
            translationCoordinator.clearAllErrors();
            scheduleVisibleTranslation();
        }
    }

    private void handleDrawerTargetLanguageChanged(@NonNull String targetLangCode) {
        if (settingsManager == null) settingsManager = AppServices.getSettingManager();
        Language prevTarget = TranslationUtils.resolveEffectiveTargetLanguage(settingsManager, getReaderSettingContext());
        Language nextTarget = Language.from(targetLangCode);
        applyScopedLanguageSettingChange(SettingKey.TRANS_TARGET_LANG, targetLangCode);
        applyEffectiveSettings();
        if (prevTarget != nextTarget) {
            if (translationCoordinator != null) {
                translationCoordinator.clearCache();
            }
            if (contentController != null) {
                contentController.resetTranslationsForLanguageChange();
            }
            if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                scheduleVisibleTranslation();
            }
        }
    }

    private void triggerClearTranslationCache() {
        new ZReaderConfirmDialog.Builder(this)
                .setTitle(getString(R.string.reader_clear_cache_dialog_title))
                .setMessage(getString(R.string.reader_clear_cache_dialog_msg))
                .setDangerous(true)
                .setPositiveButton(getString(R.string.common_clear), dialog -> {
                    performClearTranslationCache();
                })
                .setNegativeButton(getString(R.string.common_cancel), null)
                .show();
    }

    private void performClearTranslationCache() {
        if (executorService == null || executorService.isShutdown()) {
            return;
        }
        if (contentController != null) {
            contentController.setLoading(true);
        }

        final Document docSnapshot = this.document;
        final PlainTextRenderEngine adapterSnapshot = (contentController != null) ? contentController.getAdapter() : null;
        final Ao3WorkModel ao3ModelSnapshot = (adapterSnapshot instanceof Ao3RenderEngine)
                ? ((Ao3RenderEngine) adapterSnapshot).getAo3WorkModel()
                : null;
        final SettingContext readerCtxSnapshot = getReaderSettingContext();
        final IBookItem bookItemSnapshot = this.currentBookItem;
        final Uri uriSnapshot = this.currentUri;
        final String titleSnapshot = this.currentTitle;
        final Ao3Utils.Ao3WorkMetadata parsedMetaSnapshot = this.currentParsedAo3Metadata;
        final int expectedLoadGen = this.loadGeneration;

        executorService.execute(() -> {
            int deletedCount = 0;
            try {
                if (translationCoordinator != null) {
                    translationCoordinator.stopScopeTasks(readerCtxSnapshot);
                    translationCoordinator.clearCommentDrawerTasks();
                }
                TranslationRepository instanceRepo = TranslationRepository.getInstance();
                TranslationRepository serviceRepo = AppServices.getTranslationRepository();
                if (instanceRepo != null) {
                    instanceRepo.clearMemoryCache();
                }
                if (serviceRepo != null && serviceRepo != instanceRepo) {
                    serviceRepo.clearMemoryCache();
                }

                Set<String> targetWorkIds = collectCurrentWorkTranslationIds(
                        docSnapshot, ao3ModelSnapshot, readerCtxSnapshot,
                        bookItemSnapshot, uriSnapshot, titleSnapshot, parsedMetaSnapshot);
                Set<String> globalSourceTexts = collectCurrentWorkGlobalSourceTexts(
                        docSnapshot, adapterSnapshot, ao3ModelSnapshot);

                deletedCount = StorageManager.getInstance(ReaderActivity.this)
                        .clearTranslationsForWorkIdsAndGlobalTextsSync(targetWorkIds, globalSourceTexts);
            } catch (Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        UiText.res(R.string.error_src_reader_clear_cache),
                        UiText.res(R.string.error_msg_reader_clear_cache_failed),
                        e);
                android.util.Log.e("ReaderActivity", "Clear translation cache failed", e);
            }

            final int finalCount = deletedCount;
            runOnUiThread(() -> {
                if (contentController != null) {
                    contentController.setLoading(false);
                }
                if (isDestroyed() || isFinishing() || expectedLoadGen != loadGeneration) return;

                handleTranslationCacheCleared();

                String msg = (finalCount > 0)
                        ? getResources().getQuantityString(R.plurals.reader_toast_cleared_cache_count, finalCount, finalCount)
                        : getString(R.string.reader_toast_cleared_cache_empty);
                Toast.makeText(ReaderActivity.this, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }

    @NonNull
    private Set<String> collectCurrentWorkTranslationIds(@Nullable Document docSnapshot,
                                                         @Nullable Ao3WorkModel ao3ModelSnapshot,
                                                         @NonNull SettingContext readerCtxSnapshot,
                                                         @Nullable IBookItem bookItemSnapshot,
                                                         @Nullable Uri uriSnapshot,
                                                         @Nullable String titleSnapshot,
                                                         @Nullable Ao3Utils.Ao3WorkMetadata parsedMetaSnapshot) {
        Set<String> workIds = new LinkedHashSet<>();
        String uriStr = (uriSnapshot != null) ? uriSnapshot.toString() : null;
        if (uriStr != null && !uriStr.trim().isEmpty()) {
            workIds.addAll(StorageUriNormalizer.collectUriVariants(uriStr));
        }

        String resolvedWorkId = Ao3WorkDetector.resolveWorkId(bookItemSnapshot, docSnapshot, uriSnapshot, ReaderActivity.this);
        addNonBlankWorkId(workIds, resolvedWorkId);

        if (bookItemSnapshot instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) bookItemSnapshot;
            if (sb.getUri() != null && !sb.getUri().trim().isEmpty()) {
                workIds.addAll(StorageUriNormalizer.collectUriVariants(sb.getUri()));
            }
            if (sb.getAo3BindInfo() != null && sb.getAo3BindInfo().isValid()) {
                addNonBlankWorkId(workIds, sb.getAo3BindInfo().getWorkId());
            }
            addNonBlankWorkId(workIds, sb.getFileName());
        } else if (bookItemSnapshot instanceof FootprintBook) {
            FootprintBook fb = (FootprintBook) bookItemSnapshot;
            if (fb.getUri() != null && !fb.getUri().trim().isEmpty()) {
                workIds.addAll(StorageUriNormalizer.collectUriVariants(fb.getUri()));
            }
            addNonBlankWorkId(workIds, fb.getAo3WorkId());
            addNonBlankWorkId(workIds, fb.getFileName());
        }

        if (parsedMetaSnapshot != null) {
            addNonBlankWorkId(workIds, parsedMetaSnapshot.workId);
        }
        if (ao3ModelSnapshot != null) {
            addNonBlankWorkId(workIds, ao3ModelSnapshot.getWorkId());
            addNonBlankWorkId(workIds, ao3ModelSnapshot.getAo3WorkId());
        }

        addNonBlankWorkId(workIds, readerCtxSnapshot.getBookUri());
        if (uriStr == null || uriStr.trim().isEmpty()) {
            addNonBlankWorkId(workIds, titleSnapshot);
            if (docSnapshot != null) {
                addNonBlankWorkId(workIds, docSnapshot.getTitle());
            }
        }
        return workIds;
    }

    private static void addNonBlankWorkId(@NonNull Set<String> out, @Nullable String candidate) {
        if (candidate == null) return;
        String trimmed = candidate.trim();
        if (!trimmed.isEmpty()) {
            out.add(trimmed);
        }
    }

    @NonNull
    private Set<String> collectCurrentWorkGlobalSourceTexts(@Nullable Document docSnapshot,
                                                            @Nullable PlainTextRenderEngine adapterSnapshot,
                                                            @Nullable Ao3WorkModel ao3ModelSnapshot) {
        Set<String> globalTexts = new LinkedHashSet<>();
        Ao3WorkModel modelToInspect = ao3ModelSnapshot;
        if (modelToInspect == null && docSnapshot != null && Ao3WorkDetector.isAo3Work(docSnapshot)) {
            modelToInspect = Ao3WorkModel.fromDocument(docSnapshot);
        }
        if (modelToInspect != null && modelToInspect.getChapterCount() > 0) {
            collectGlobalSourceTextsFromNodes(modelToInspect.getChapterNodes(0), globalTexts);
        }
        if (adapterSnapshot instanceof Ao3RenderEngine) {
            collectGlobalSourceTextsFromNodes(((Ao3RenderEngine) adapterSnapshot).getDisplayNodes(), globalTexts);
        }
        return globalTexts;
    }

    private static void collectGlobalSourceTextsFromNodes(@Nullable List<Ao3Node> nodes, @NonNull Set<String> out) {
        if (nodes == null || nodes.isEmpty()) return;
        for (Ao3Node node : nodes) {
            if (node == null || !node.hasCrossWorkSlots()) continue;
            Ao3Node.Data orig = node.getOriginalData();
            if (orig == null) continue;
            List<String> texts = orig.getTranslatableTexts(null);
            if (texts == null || texts.isEmpty()) continue;
            for (int i = 0; i < texts.size(); i++) {
                if (!node.isCrossWorkSlot(i)) continue;
                String t = texts.get(i);
                if (t != null) {
                    String trimmed = t.trim();
                    if (!trimmed.isEmpty()) {
                        out.add(trimmed);
                    }
                }
            }
        }
    }

    private void handleTranslationCacheCleared() {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            clearReaderLoadedTranslations();
            if (isActivityResumed) {
                if (translationCoordinator != null && translationCoordinator.isTranslationActive()) {
                    scheduleVisibleTranslation();
                }
            } else {
                pendingTranslationReloadAfterClear = true;
            }
        });
    }

    private void clearReaderLoadedTranslations() {
        if (translationCoordinator != null) {
            translationCoordinator.clearCache();
        }
        if (contentController != null) {
            contentController.clearTranslations();
        }
    }

    private void triggerManualParseChapters() {
        if (document == null) {
            Toast.makeText(this, R.string.reader_toast_no_document, Toast.LENGTH_SHORT).show();
            return;
        }

        if (Ao3WorkDetector.isAo3Work(document)) {
            Toast.makeText(this, R.string.reader_toast_ao3_chapter_model, Toast.LENGTH_SHORT).show();
            return;
        }

        final String bookIdentifier = (currentUri != null) ? currentUri.toString() : (currentTitle != null ? currentTitle : "sample");
        final SettingContext readerCtx = SettingContext.forReader(currentShelfId, bookIdentifier);
        String r = (settingsManager != null) ? settingsManager.get(SettingKey.CHAPTER_REGEX, String.class, readerCtx) : null;
        if (r == null || r.trim().isEmpty()) {
            r = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }
        try {
            java.util.regex.Pattern.compile(r);
        } catch (Exception e) {
            r = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }
        final String regex = r;
        final int cacheSizeMb = io.github.lecret4.zreader.storage.db.ChapterCacheDbHelper.DEFAULT_MAX_CACHE_MB;

        Toast.makeText(this, R.string.reader_toast_reparsing_chapters, Toast.LENGTH_SHORT).show();

        executorService.execute(() -> {
            try {
                final List<Chapter> parsed = ChapterParser.parseChapters(document, regex);
                if (parsed != null && !parsed.isEmpty()) {
                    StorageManager.getInstance(ReaderActivity.this)
                            .putCachedChaptersSync(bookIdentifier, document.getSourceLength(), regex, parsed, cacheSizeMb);
                }
                runOnUiThread(() -> {
                    contentController.setLoading(false);
                    if (isDestroyed() || isFinishing()) return;

                    if (parsed != null && !parsed.isEmpty()) {
                        document.setChapters(parsed);

                        List<ReaderBlock> newBlocks = document.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
                        if (contentController != null) {
                            contentController.setBlocks(newBlocks);
                        }

                        if (bottomConsoleController != null) {
                            bottomConsoleController.setDocument(document, currentChapterIndex);
                        }

                        Toast.makeText(ReaderActivity.this,
                                getResources().getQuantityString(R.plurals.reader_toast_chapters_parsed, parsed.size(), parsed.size()),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(ReaderActivity.this, R.string.reader_toast_chapters_fallback_single, Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (final Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        UiText.res(R.string.error_src_reader_chapter_parse),
                        UiText.res(R.string.error_msg_reader_manual_parse_failed),
                        e);
                runOnUiThread(() -> {
                    contentController.setLoading(false);
                    Toast.makeText(ReaderActivity.this,
                            getString(R.string.reader_toast_chapter_parse_error, e.getMessage()),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void toggleOverlays() {
        if (isOverlayVisible) {
            hideOverlays();
        } else {
            showOverlays();
        }
    }

    private void showOverlays() {
        isOverlayVisible = true;
        SettingContext readerCtx = getReaderSettingContext();
        ReaderThemeHelper.updateSystemBars(this, isHideStatusBar(readerCtx), isHideNavBar(readerCtx), true);
        ReaderThemeHelper.applySystemBarColors(this, currentPalette, false, resolveEffectiveLightStatusBar());
        if (topBarController != null) topBarController.show();
        if (bottomConsoleController != null) bottomConsoleController.show();
        if (kudosController != null) kudosController.show();
    }

    private void hideOverlays() {
        isOverlayVisible = false;
        SettingContext readerCtx = getReaderSettingContext();
        ReaderThemeHelper.updateSystemBars(this, isHideStatusBar(readerCtx), isHideNavBar(readerCtx), false);
        ReaderThemeHelper.applySystemBarColors(this, currentPalette, isTransparentStatusBar(readerCtx), resolveEffectiveLightStatusBar());
        if (topBarController != null) topBarController.hide();
        if (bottomConsoleController != null) bottomConsoleController.hide();
        if (kudosController != null) kudosController.hide();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && currentPalette != null) {
            SettingContext readerCtx = getReaderSettingContext();
            ReaderThemeHelper.updateSystemBars(this, isHideStatusBar(readerCtx), isHideNavBar(readerCtx), isOverlayVisible);
            ReaderThemeHelper.applySystemBarColors(this, currentPalette, !isOverlayVisible && isTransparentStatusBar(readerCtx), resolveEffectiveLightStatusBar());
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (settingsManager != null && settingsManager.get(SettingKey.VOLUME_KEY_TURN, Boolean.class, getReaderSettingContext(), false)) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (contentController != null) contentController.scrollPageDown();
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                if (contentController != null) contentController.scrollPageUp();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isActivityResumed = false;
        if (ao3HitTracker != null) {
            ao3HitTracker.onPaused();
        }
        // 离开阅读正文页时立即清除常亮标记，避免影响其它界面或导致系统无法休眠
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saveCurrentReadingProgress();
        ReadingProgressManager.getInstance(this).saveSync();
        AppServices.getFootprintManager().saveSync();
    }

    private void saveCurrentReadingProgress() {
        String uriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : null);
        if (!StorageUriNormalizer.isValidTrackableUri(uriStr) || document == null || contentController == null) {
            return;
        }

        String title = currentTitle != null ? currentTitle : document.getTitle();

        ReadingProgress progress = contentController.computeReadingProgress(uriStr, title);
        if (progress != null) {
            ReadingProgressManager.getInstance(this).saveProgress(progress);
            AppServices.getShelfManager().updateBookProgress(uriStr, progress);
            Chapter ch = document.getChapter(progress.getChapterIndex());
            String chTitle = (ch != null) ? ch.getTitle() : null;
            AppServices.getFootprintManager().updateReadingState(
                    uriStr,
                    progress,
                    document.getChapterCount(),
                    chTitle
            );
        }
    }

    private void handleCheckAo3WorkUpdateRequested(@NonNull Ao3WorkModel workModel,
                                                   @NonNull Ao3AfterwordNode node) {
        if (isDestroyed() || isFinishing()) {
            return;
        }
        if (isAo3UpdateChecking || isAo3UpdateApplying) {
            Toast.makeText(this, R.string.reader_toast_updating_work, Toast.LENGTH_SHORT).show();
            return;
        }

        String resolvedWorkId = node.getAo3WorkId();
        if (resolvedWorkId == null || resolvedWorkId.trim().isEmpty()) {
            resolvedWorkId = workModel.getAo3WorkId();
        }
        if (resolvedWorkId == null || resolvedWorkId.trim().isEmpty()) {
            resolvedWorkId = Ao3WorkDetector.resolveWorkId(currentBookItem, document, currentUri, this);
        }
        if (resolvedWorkId == null || resolvedWorkId.trim().isEmpty()) {
            Toast.makeText(this, R.string.reader_toast_no_ao3_id_update, Toast.LENGTH_SHORT).show();
            return;
        }

        final String finalWorkId = resolvedWorkId.trim();
        final String bookUriStr = (currentUri != null)
                ? currentUri.toString()
                : (currentBookItem != null ? currentBookItem.getUri() : null);
        final int gen = loadGeneration;

        isAo3UpdateChecking = true;
        node.setUpdateCheckState(Ao3AfterwordNode.UpdateCheckState.CHECKING, null);
        contentController.notifyNodeChanged(node);
        Ao3CloudflareSolver.setActivity(this);

        Ao3WorkUpdateHelper.checkWorkUpdate(this, finalWorkId, bookUriStr, currentBookItem, workModel, null,
                new Ao3WorkUpdateHelper.CheckCallback() {
                    @Override
                    public void onResult(@NonNull Ao3WorkUpdateHelper.CheckOutcome outcome) {
                        isAo3UpdateChecking = false;
                        if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                            return;
                        }
                        Ao3WorkUpdateReport report = outcome.report;
                        if (!report.hasUpdate()) {
                            String chapInfo = report.getRemote().getChaptersProgress();
                            node.setUpdateCheckState(
                                    Ao3AfterwordNode.UpdateCheckState.UP_TO_DATE,
                                    getString(R.string.reader_update_badge_up_to_date, chapInfo)
                            );
                            contentController.notifyNodeChanged(node);
                            Toast.makeText(ReaderActivity.this,
                                    getString(R.string.reader_toast_up_to_date, chapInfo),
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }

                        int addedCount = report.getAddedChaptersCount();
                        String badgeText = addedCount > 0
                                ? getResources().getQuantityString(R.plurals.reader_update_badge_new_chapters, addedCount, addedCount)
                                : getString(R.string.reader_update_badge_content_updated);
                        node.setUpdateCheckState(Ao3AfterwordNode.UpdateCheckState.UPDATE_AVAILABLE, badgeText);
                        contentController.notifyNodeChanged(node);

                        String displayTitle = !outcome.report.getRemote().getTitle().isEmpty()
                                ? outcome.report.getRemote().getTitle()
                                : (currentTitle != null ? currentTitle : getString(R.string.common_work_fallback));
                        if (currentBookItem != null && !currentBookItem.getDisplayTitle().isEmpty()) {
                            displayTitle = currentBookItem.getDisplayTitle();
                        }

                        Ao3WorkUpdateHelper.showUpdateConfirmDialog(
                                ReaderActivity.this,
                                getThemeScope(),
                                displayTitle,
                                outcome,
                                () -> performReaderWorkUpdate(finalWorkId, bookUriStr, outcome, node, gen)
                        );
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        isAo3UpdateChecking = false;
                        if (isDestroyed() || isFinishing() || gen != loadGeneration) {
                            return;
                        }
                        node.setUpdateCheckState(Ao3AfterwordNode.UpdateCheckState.ERROR, message);
                        contentController.notifyNodeChanged(node);
                        Toast.makeText(ReaderActivity.this,
                                getString(R.string.reader_toast_check_update_failed, message),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void performReaderWorkUpdate(@NonNull String workId,
                                         @androidx.annotation.Nullable String bookUriStr,
                                         @NonNull Ao3WorkUpdateHelper.CheckOutcome outcome,
                                         @NonNull Ao3AfterwordNode node,
                                         int checkGen) {
        if (isDestroyed() || isFinishing() || checkGen != loadGeneration || isAo3UpdateApplying) {
            return;
        }
        isAo3UpdateApplying = true;
        saveCurrentReadingProgress();

        Ao3WorkUpdateHelper.applyWorkUpdate(this, workId, bookUriStr, currentBookItem, outcome,
                new Ao3WorkUpdateHelper.ApplyCallback() {
                    @Override
                    public void onSuccess(@NonNull Ao3WorkUpdateHelper.ApplyResult result) {
                        isAo3UpdateApplying = false;
                        if (isDestroyed() || isFinishing()) {
                            return;
                        }
                        reloadReaderAfterUpdate(result);
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        isAo3UpdateApplying = false;
                        if (isDestroyed() || isFinishing()) {
                            return;
                        }
                        node.setUpdateCheckState(Ao3AfterwordNode.UpdateCheckState.ERROR, message);
                        contentController.notifyNodeChanged(node);
                        Toast.makeText(ReaderActivity.this,
                                getString(R.string.reader_toast_update_failed, message),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void reloadReaderAfterUpdate(@NonNull Ao3WorkUpdateHelper.ApplyResult result) {
        final int reloadGen = ++loadGeneration;
        this.currentUri = Uri.parse(result.newUri);

        Intent intent = getIntent();
        if (intent != null) {
            intent.putExtra(EXTRA_FILE_URI, result.newUri);
        }
        if (result.uriMigrated) {
            if (this.currentShelfId == null) {
                Shelf shelf = AppServices.getShelfManager().getShelfForBook(result.newUri);
                if (shelf != null) {
                    this.currentShelfId = shelf.getId();
                    if (intent != null) {
                        intent.putExtra(EXTRA_SHELF_ID, this.currentShelfId);
                    }
                }
            }
            applyEffectiveSettings();
        }

        contentController.setLoading(true);
        executorService.execute(() -> {
            try {
                ShelfBook shelfBook = AppServices.getShelfManager().findBook(result.newUri);
                IBookItem refreshedItem = shelfBook;
                if (refreshedItem == null) {
                    refreshedItem = AppServices.getFootprintManager().findFootprint(result.newUri);
                }
                final Document newDoc = (refreshedItem != null)
                        ? Document.fromBookItem(ReaderActivity.this, refreshedItem)
                        : new Document(new FileRandomAccessSource(result.downloadedFile), result.downloadedFile.getName());
                final boolean isAo3Work = Ao3WorkDetector.isAo3Work(newDoc);
                final List<ReaderBlock> prebuiltBlocks = isAo3Work
                        ? Collections.emptyList()
                        : newDoc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
                final String preResolvedWorkId = Ao3WorkDetector.resolveWorkId(refreshedItem, newDoc, currentUri, ReaderActivity.this);
                final IBookItem finalRefreshedItem = refreshedItem;

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || reloadGen != loadGeneration) {
                        return;
                    }
                    contentController.setLoading(false);
                    if (finalRefreshedItem != null) {
                        this.currentBookItem = finalRefreshedItem;
                        this.currentTitle = FileUtils.cleanDisplayTitle(finalRefreshedItem.getDisplayName());
                        if (intent != null) {
                            intent.putExtra(EXTRA_BOOK_ITEM, finalRefreshedItem);
                            intent.putExtra(EXTRA_FILE_TITLE, this.currentTitle);
                        }
                    } else if (result.newMetadata.title != null && !result.newMetadata.title.isEmpty()) {
                        this.currentTitle = result.newMetadata.title;
                    }

                    bindDocumentToReader(newDoc, result.recalculatedProgress, "HTML", prebuiltBlocks, preResolvedWorkId);
                    Toast.makeText(ReaderActivity.this,
                            result.uriMigrated
                                    ? R.string.reader_toast_updated_migrated
                                    : R.string.reader_toast_updated_in_place,
                            Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || reloadGen != loadGeneration) {
                        return;
                    }
                    contentController.setLoading(false);
                    Toast.makeText(ReaderActivity.this,
                            getString(R.string.reader_toast_reload_updated_failed, e.getMessage()),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    public void finish() {
        StorageManager.getInstance(this).clearActiveReadingSession();
        super.finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dismissAdultWarningDialog();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (contentController != null) {
            contentController.clearPendingCallbacks();
            contentController.removeFromContent(visibleTranslationRunnable);
        }
        if (translationCoordinator != null) {
            translationCoordinator.stopTranslation();
        }
        if (settingsChangeListener != null && settingsManager != null) {
            settingsManager.unregisterListener(settingsChangeListener);
        }
        if (kudosController != null) {
            kudosController.release();
        }
        if (ao3HitTracker != null) {
            ao3HitTracker.release();
        }
        ThemeManager.getInstance(this).unregister(this);
        GlossaryManager.getInstance(this).removeListener(glossaryChangeListener);
        ReaderSelectionTracker.getInstance().setOnSelectionChangeListener(null);
        ReaderSelectionTracker.getInstance().reset();
        TranslationRepository translationRepo = AppServices.getTranslationRepository();
        if (translationRepo != null) {
            translationRepo.removeCacheClearListener(translationCacheClearListener);
        }
        executorService.shutdown();
        glossaryExecutor.shutdown();
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        String uriStr = (currentUri != null) ? currentUri.toString() : (getIntent() != null ? getIntent().getStringExtra(EXTRA_FILE_URI) : null);
        String shelf = (currentShelfId != null) ? currentShelfId : (getIntent() != null ? getIntent().getStringExtra(EXTRA_SHELF_ID) : null);
        if (uriStr != null) {
            return ThemeScope.readerBook(uriStr, shelf);
        } else if (shelf != null) {
            return ThemeScope.readerShelf(shelf);
        }
        return ThemeScope.readerGlobal();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = ReaderThemePalette.fromThemePalette(palette);
        SettingContext readerCtx = getReaderSettingContext();

        ReaderThemeHelper.updateSystemBars(this, isHideStatusBar(readerCtx), isHideNavBar(readerCtx), isOverlayVisible);
        applyReaderBackgroundAndTheme(readerCtx, this.currentPalette);
        updateReaderContentPadding();

        if (topBarController != null) {
            topBarController.applyTheme(this.currentPalette);
        }

        if (bottomConsoleController != null) {
            bottomConsoleController.applyTheme(this.currentPalette);
        }

        if (kudosController != null && this.currentPalette != null) {
            kudosController.applyTheme(this.currentPalette);
        }
    }

    @Nullable
    private Boolean resolveEffectiveLightStatusBar() {
        if (isOverlayVisible && currentPalette != null) {
            return !ThemePalette.calculateIsDark(currentPalette.barBg);
        }
        return activeContentLightStatusBar;
    }

    private void applyReaderBackgroundAndTheme(@NonNull SettingContext readerCtx,
                                               @Nullable ReaderThemePalette palette) {
        if (palette == null) return;
        View rootLayout = findViewById(R.id.reader_root_layout);
        String rawBg = (settingsManager != null)
                ? settingsManager.get(SettingKey.READER_BG_IMAGE, String.class, readerCtx, "")
                : "";
        String bgFile = rawBg != null ? rawBg.trim() : "";
        int overlayAlpha = (settingsManager != null)
                ? Math.max(0, Math.min(90, settingsManager.get(SettingKey.READER_BG_OVERLAY_ALPHA, Integer.class, readerCtx, 0)))
                : 0;
        boolean transparentStatusBar = !isOverlayVisible && isTransparentStatusBar(readerCtx);
        updateStatusBarBgStrip(readerCtx, palette);

        boolean hasBg = ReaderBackgroundManager.hasBackground(bgFile);
        activeBgImageKey = bgFile;

        if (!hasBg) {
            activeContentLightStatusBar = null;
            if (ivReaderBgImage != null) {
                ivReaderBgImage.setImageDrawable(null);
                ivReaderBgImage.setVisibility(View.GONE);
            }
            if (viewReaderBgOverlay != null) {
                viewReaderBgOverlay.setVisibility(View.GONE);
            }
            if (contentController != null) {
                contentController.applyTheme(palette, false, null, 0);
            }
            ReaderThemeHelper.applyThemeStyling(this, settingsManager, rootLayout, palette, transparentStatusBar, resolveEffectiveLightStatusBar());
            return;
        }

        int alphaByte = Math.round(overlayAlpha * 255.0f / 100.0f);
        int bgOverlayColor = ColorUtils.setAlphaComponent(palette.paperBase, alphaByte);
        if (viewReaderBgOverlay != null) {
            viewReaderBgOverlay.setBackgroundColor(bgOverlayColor);
            viewReaderBgOverlay.setVisibility(alphaByte > 0 ? View.VISIBLE : View.GONE);
        }

        int screenW = Math.max(720, getResources().getDisplayMetrics().widthPixels);
        int screenH = Math.max(1280, getResources().getDisplayMetrics().heightPixels);
        ReaderBackgroundManager bgManager = ReaderBackgroundManager.getInstance(this);
        ReaderBackgroundManager.LoadedBackground cached = bgManager.getCachedBackground(bgFile, screenW, screenH);
        if (cached != null) {
            applyLoadedReaderBackground(cached, palette, overlayAlpha, rootLayout, transparentStatusBar);
            return;
        }

        activeContentLightStatusBar = null;
        if (contentController != null) {
            contentController.applyTheme(palette, true, null, bgOverlayColor);
        }
        ReaderThemeHelper.applyThemeStyling(this, settingsManager, rootLayout, palette, transparentStatusBar, resolveEffectiveLightStatusBar());

        bgManager.loadBackgroundAsync(bgFile, screenW, screenH, loaded -> {
            if (isDestroyed() || isFinishing() || !bgFile.equals(activeBgImageKey)) {
                return;
            }
            ReaderThemePalette latestPalette = this.currentPalette != null ? this.currentPalette : palette;
            boolean latestTransparent = !isOverlayVisible && isTransparentStatusBar(getReaderSettingContext());
            if (loaded != null) {
                applyLoadedReaderBackground(loaded, latestPalette, overlayAlpha, rootLayout, latestTransparent);
            } else {
                activeContentLightStatusBar = null;
                if (ivReaderBgImage != null) {
                    ivReaderBgImage.setImageDrawable(null);
                    ivReaderBgImage.setVisibility(View.GONE);
                }
                if (viewReaderBgOverlay != null) {
                    viewReaderBgOverlay.setVisibility(View.GONE);
                }
                if (contentController != null) {
                    contentController.applyTheme(latestPalette, false, null, 0);
                }
                ReaderThemeHelper.applyThemeStyling(this, settingsManager, rootLayout, latestPalette, latestTransparent, resolveEffectiveLightStatusBar());
            }
        });
    }

    private void applyLoadedReaderBackground(@NonNull ReaderBackgroundManager.LoadedBackground loaded,
                                             @NonNull ReaderThemePalette palette,
                                             int overlayAlphaPercent,
                                             @Nullable View rootLayout,
                                             boolean transparentStatusBar) {
        if (ivReaderBgImage != null) {
            ivReaderBgImage.setImageBitmap(loaded.bitmap);
            ivReaderBgImage.setVisibility(View.VISIBLE);
        }
        int blendedTop = ColorUtils.blendARGB(loaded.topAvgColor, palette.paperBase, overlayAlphaPercent / 100.0f);
        activeContentLightStatusBar = !ThemePalette.calculateIsDark(blendedTop);
        int overlayAlphaByte = Math.round(overlayAlphaPercent * 255.0f / 100.0f);
        int bgOverlayColor = ColorUtils.setAlphaComponent(palette.paperBase, overlayAlphaByte);
        if (contentController != null) {
            contentController.applyTheme(palette, true, loaded.bitmap, bgOverlayColor);
        }
        ReaderThemeHelper.applyThemeStyling(this, settingsManager, rootLayout, palette, transparentStatusBar, resolveEffectiveLightStatusBar());
    }

    public ReaderKudosController getKudosController() {
        return kudosController;
    }
}
