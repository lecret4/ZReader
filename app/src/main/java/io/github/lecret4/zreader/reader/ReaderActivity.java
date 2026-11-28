package io.github.lecret4.zreader.reader;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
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
import io.github.lecret4.zreader.translation.scheduler.TranslationScheduler;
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
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.settings.model.FontFamily;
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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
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
public class ReaderActivity extends AppCompatActivity implements Themable {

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
    private int lastAppliedBlockSize = -1;
    private int currentChapterIndex = 0;
    private Uri currentUri;
    private String currentTitle;
    private String currentShelfId;
    private String sampleTextContent;

    private SettingManager settingsManager;
    private ReaderThemePalette currentPalette;
    private SettingManager.OnSettingsChangeListener settingsChangeListener;

    private boolean isOverlayVisible = false;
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

        AppServices.init(this);

        if (getIntent() != null) {
            currentShelfId = getIntent().getStringExtra(EXTRA_SHELF_ID);
        }

        settingsManager = AppServices.getSettingManager();
        setupSettingsListener();

        initControllers();
        setupInsets();

        // 默认全屏纯净阅读
        topBarController.getView().setVisibility(View.GONE);
        bottomConsoleController.getView().setVisibility(View.GONE);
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
                    int topOffset = (topBarController != null && topBarController.isVisible()) ? topBarController.getView().getHeight() : 0;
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
            public void onFontSizeChanged(int fontSize) {
                applyQuickSettingChange(SettingKey.FONT_SIZE, (float) fontSize);
            }

            @Override
            public void onLineSpacingChanged(float lineSpacing) {
                applyQuickSettingChange(SettingKey.LINE_SPACING, lineSpacing);
            }

            @Override
            public void onParagraphSpacingChanged(int paragraphSpacing) {
                applyQuickSettingChange(SettingKey.PARAGRAPH_SPACING, (float) paragraphSpacing);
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
            public void onOpenSettingsRequested() {
                openSettingsActivity();
            }

            @Override
            public void onOpenReadingSettingsRequested() {
                openSettingsCategory(SettingsCategory.TEXT_DISPLAY);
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
        String format = null;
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
                runOnUiThread(() -> onDocumentParsedForLoad(doc, bookItem.getReadingProgress(), bookItem.getFormat(), gen));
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
                    onDocumentParsedForLoad(doc, directProgress, finalFormat, gen);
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
                        bindDocumentToReader(doc, directProgress, formatHint);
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
        bindDocumentToReader(doc, directProgress, formatHint);
    }

    private void dismissAdultWarningDialog() {
        if (adultWarningDialog != null && adultWarningDialog.isShowing()) {
            adultWarningDialog.dismiss();
        }
        adultWarningDialog = null;
    }

    private void bindDocumentToReader(Document doc) {
        bindDocumentToReader(doc, null, null);
    }

    private void bindDocumentToReader(Document doc, ReadingProgress directProgress, String formatHint) {
        if (isDestroyed() || isFinishing()) return;
        this.document = doc;
        topBarController.setTitle(doc.getTitle());

        String bookIdentifier = (currentUri != null) ? currentUri.toString() : (currentTitle != null ? currentTitle : (doc != null ? doc.getTitle() : ""));
        SettingContext readerCtx = SettingContext.forReader(currentShelfId, bookIdentifier);
        int blockSize = (settingsManager != null) ? settingsManager.get(SettingKey.VIEW_BLOCK_SIZE, Integer.class, readerCtx, 10000) : 10000;
        this.lastAppliedBlockSize = blockSize;
        List<ReaderBlock> blocks = doc.generateBlocks(blockSize);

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

        String resolvedWorkId = Ao3WorkDetector.resolveWorkId(currentBookItem, doc, currentUri, this);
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
            if (StorageUriNormalizer.isValidTrackableUri(uriStr)) {
                String sessionTitle = (currentTitle != null && !currentTitle.isEmpty()) ? currentTitle : doc.getTitle();
                StorageManager.getInstance(this).saveActiveReadingSession(
                        uriStr,
                        sessionTitle,
                        currentShelfId,
                        currentIntentAdultWarningConfirmed
                );
            }
            io.github.lecret4.zreader.shelf.ShelfManager sm = AppServices.getShelfManager();
            sm.updateBookAccessTime(uriStr);
            Shelf shelf = sm.getShelfForBook(uriStr);
            String shelfName = (shelf != null) ? shelf.getName() : null;

            FootprintManager fm = AppServices.getFootprintManager();
            if (currentBookItem != null) {
                fm.recordOrUpdateAccess(currentBookItem, shelfName);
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
                String recTitle = (currentTitle != null && !currentTitle.isEmpty()) ? currentTitle : doc.getTitle();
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
                final String finalUriStr = uriStr;
                final String finalWorkId = resolvedWorkId;
                executorService.execute(() -> {
                    try {
                        Ao3Utils.Ao3WorkMetadata meta = null;
                        java.io.File localFile = ShelfBook.resolveLocalFile(finalUriStr);
                        if (localFile != null && localFile.exists()) {
                            meta = Ao3Utils.extractMetadata(localFile);
                        } else if (doc.getSourceLength() > 0) {
                            long sampleLen = Math.min(49152, doc.getSourceLength());
                            CharSequence sample = doc.getText(0, sampleLen);
                            if (sample != null && sample.length() > 0) {
                                meta = Ao3Utils.extractMetadata(sample.toString());
                            }
                        }
                        AppServices.getFootprintManager().updateAo3Metadata(finalUriStr, meta, finalWorkId);
                    } catch (Exception ignored) {
                    }
                });
            }
        }

        checkAndTriggerAsyncChapterParsing(doc);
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
        boolean autoParse = (settingsManager != null) ? settingsManager.get(SettingKey.AUTO_PARSE_CHAPTERS, Boolean.class, readerCtx, true) : true;
        if (!autoParse) return;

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
        final int cacheSizeMb = (settingsManager != null)
                ? settingsManager.get(SettingKey.CHAPTER_CACHE_SIZE_MB, Integer.class, 20)
                : 20;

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
                        int blockSize = (settingsManager != null) ? settingsManager.get(SettingKey.VIEW_BLOCK_SIZE, Integer.class, readerCtx, 10000) : 10000;
                        List<ReaderBlock> newBlocks = doc.generateBlocks(blockSize);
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
                            long curOffset = 0;
                            if (contentController != null && contentController.getLayoutManager() != null && contentController.getAdapter() != null) {
                                int firstVis = contentController.getLayoutManager().findFirstVisibleItemPosition();
                                if (firstVis >= 0 && firstVis < contentController.getAdapter().getItemCount()) {
                                    ReaderBlock b = contentController.getAdapter().getBlock(firstVis);
                                    if (b != null) curOffset = b.getStartOffset();
                                }
                            }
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

    private void updateReaderContentPadding() {
        RecyclerView rv = findViewById(R.id.reader_recycler_view);
        if (rv == null) return;
        float density = getResources().getDisplayMetrics().density;
        SettingContext readerCtx = getReaderSettingContext();
        boolean hideStatusBar = (settingsManager != null) ? settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false) : false;
        boolean hideNavBar = (settingsManager != null) ? settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false) : false;

        int padTop;
        if (hideStatusBar) {
            padTop = (int) (12 * density);
        } else {
            int sbHeight = lastStatusBarHeight > 0 ? lastStatusBarHeight : (int) (24 * density);
            padTop = sbHeight + (int) (8 * density);
        }

        int padBottom;
        if (hideNavBar) {
            padBottom = (int) (16 * density);
        } else {
            int nbHeight = lastNavBarHeight > 0 ? lastNavBarHeight : (int) (24 * density);
            padBottom = nbHeight + (int) (16 * density);
        }

        rv.setPadding(rv.getPaddingLeft(), padTop, rv.getPaddingRight(), padBottom);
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

    private void setupSettingsListener() {
        settingsChangeListener = changedCtx -> runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            if (changedCtx == null
                    || changedCtx.isGlobal()
                    || (changedCtx.isShelf() && currentShelfId != null && Objects.equals(currentShelfId, changedCtx.getShelfId()))
                    || (changedCtx.isSingleBook() && currentUri != null && Objects.equals(currentUri.toString(), changedCtx.getBookUri()))) {
                applyEffectiveSettings();
            }
        });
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
        String targetLangStr = (sm != null)
                ? sm.get(SettingKey.TRANS_TARGET_LANG, String.class, readerCtx, "zh-CN")
                : "zh-CN";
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
        RecyclerView.Adapter<?> adapter = contentController.getAdapter();
        LinearLayoutManager lm = contentController.getLayoutManager();
        if (lm == null || lm.getChildCount() == 0) {
            return;
        }
        int firstVis = lm.findFirstVisibleItemPosition();
        int lastVis = lm.findLastVisibleItemPosition();
        if (firstVis == RecyclerView.NO_POSITION || lastVis == RecyclerView.NO_POSITION) {
            return;
        }
        if (adapter instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) adapter;
            int count = ao3Engine.getItemCount();
            if (count <= 0) {
                return;
            }
            int visStart = Math.max(0, firstVis - 4);
            int visEnd = Math.min(count - 1, lastVis + 4);
            for (int pos = visStart; pos <= visEnd; pos++) {
                Ao3Node node = ao3Engine.getNode(pos);
                if (node != null && invalidatedNodes.contains(node)) {
                    ao3Engine.safeNotifyItemChanged(pos);
                }
            }
        } else if (adapter instanceof PlainTextRenderEngine) {
            PlainTextRenderEngine plainEngine = (PlainTextRenderEngine) adapter;
            int count = plainEngine.getItemCount();
            if (count <= 0) {
                return;
            }
            int visStart = Math.max(0, firstVis - 2);
            int visEnd = Math.min(count - 1, lastVis + 2);
            for (Ao3Node node : invalidatedNodes) {
                int chapIdx = node.getChapterIndex();
                if (chapIdx >= visStart && chapIdx <= visEnd) {
                    plainEngine.notifyNodeChanged(node);
                }
            }
        }
    }

    private void applyEffectiveSettings() {
        if (settingsManager == null) {
            settingsManager = AppServices.getSettingManager();
        }
        SettingContext readerCtx = getReaderSettingContext();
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
            boolean isAo3 = Ao3WorkDetector.isAo3Work(document) || (contentController.getAdapter() instanceof Ao3RenderEngine);
            if (!isAo3) {
                int blockSize = (settingsManager != null) ? settingsManager.get(SettingKey.VIEW_BLOCK_SIZE, Integer.class, readerCtx, 10000) : 10000;
                if (document != null && (lastAppliedBlockSize != blockSize || (contentController.getAdapter() != null && contentController.getAdapter().getBlocks().isEmpty()))) {
                    lastAppliedBlockSize = blockSize;
                    long curOffset = 0;
                    int firstVis = contentController.getLayoutManager().findFirstVisibleItemPosition();
                    if (firstVis != -1 && contentController.getAdapter() != null && firstVis < contentController.getAdapter().getBlocks().size()) {
                        curOffset = contentController.getAdapter().getBlocks().get(firstVis).getStartOffset();
                    }
                    List<ReaderBlock> newBlocks = document.generateBlocks(blockSize);
                    contentController.setBlocks(newBlocks);
                    int newBlockIdx = Document.findBlockIndexByOffset(newBlocks, curOffset);
                    contentController.getLayoutManager().scrollToPositionWithOffset(newBlockIdx, 0);
                }
            }
            contentController.applyTheme(currentPalette);
        }

        boolean keepScreenOn = (settingsManager != null) && settingsManager.get(SettingKey.KEEP_SCREEN_ON, Boolean.class, readerCtx, false);
        if (document != null && keepScreenOn) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        boolean hideStatusBar = (settingsManager != null) ? settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false) : false;
        boolean hideNavBar = (settingsManager != null) ? settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false) : false;
        ReaderThemeHelper.updateSystemBars(this, hideStatusBar, hideNavBar, isOverlayVisible);
        ReaderThemeHelper.applyThemeStyling(this, settingsManager, findViewById(R.id.reader_root_layout), currentPalette);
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

    private void applyQuickSettingChange(SettingKey propertyKey, Object value) {
        if (settingsManager == null) return;
        settingsManager.set(propertyKey, value, SettingContext.global());
        if (currentShelfId != null) {
            settingsManager.reset(propertyKey, SettingContext.shelf(currentShelfId));
        }
        if (currentUri != null) {
            settingsManager.reset(propertyKey, SettingContext.forReader(currentShelfId, currentUri.toString()));
        }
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
        RecyclerView rv = contentController.getRecyclerView();
        LinearLayoutManager lm = contentController.getLayoutManager();
        if (rv == null || lm == null) {
            return;
        }
        rv.removeCallbacks(visibleTranslationRunnable);
        if (!translationCoordinator.isTranslationActive()) {
            return;
        }
        if (lm.getChildCount() == 0 || lm.findFirstVisibleItemPosition() == RecyclerView.NO_POSITION) {
            return;
        }
        translationCoordinator.checkAndEnqueueVisibleReader(
                rv,
                lm,
                contentController.getAdapter() != null ? contentController.getAdapter().getItemCount() : 0
        );
    }

    private void scheduleVisibleTranslation() {
        if (contentController != null && translationCoordinator != null && contentController.getRecyclerView() != null) {
            RecyclerView rv = contentController.getRecyclerView();
            rv.removeCallbacks(visibleTranslationRunnable);
            rv.post(visibleTranslationRunnable);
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
        if (contentController != null) {
            contentController.setLoading(true);
        }
        Toast.makeText(this, R.string.reader_toast_clearing_cache, Toast.LENGTH_SHORT).show();

        executorService.execute(() -> {
            int deletedCount = 0;
            try {
                TranslationScheduler coordSched = translationCoordinator != null ? translationCoordinator.getScheduler() : null;
                AppServices.cancelScheduledTranslations(coordSched);
                TranslationRepository repo = AppServices.getTranslationRepository();
                if (repo != null) {
                    repo.clearMemoryCache();
                }
                deletedCount = StorageManager.getInstance(ReaderActivity.this).clearAllTranslationsSync();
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
                if (isDestroyed() || isFinishing()) return;

                AppServices.onTranslationCacheCleared(translationCoordinator != null ? translationCoordinator.getScheduler() : null);

                String msg = (finalCount > 0)
                        ? getString(R.string.reader_toast_cleared_cache_count, finalCount)
                        : getString(R.string.reader_toast_cleared_cache_empty);
                Toast.makeText(ReaderActivity.this, msg, Toast.LENGTH_SHORT).show();
            });
        });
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
        final int cacheSizeMb = (settingsManager != null)
                ? settingsManager.get(SettingKey.CHAPTER_CACHE_SIZE_MB, Integer.class, 20)
                : 20;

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

                        int blockSize = (settingsManager != null) ? settingsManager.get(SettingKey.VIEW_BLOCK_SIZE, Integer.class, readerCtx, 10000) : 10000;
                        List<ReaderBlock> newBlocks = document.generateBlocks(blockSize);
                        if (contentController != null) {
                            contentController.setBlocks(newBlocks);
                        }

                        if (bottomConsoleController != null) {
                            bottomConsoleController.setDocument(document, currentChapterIndex);
                        }

                        Toast.makeText(ReaderActivity.this,
                                getString(R.string.reader_toast_chapters_parsed, parsed.size()),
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
        if (settingsManager != null) {
            boolean hideStatusBar = settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false);
            boolean hideNavBar = settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false);
            ReaderThemeHelper.updateSystemBars(this, hideStatusBar, hideNavBar, true);
        }
        ReaderThemeHelper.applySystemBarColors(this, currentPalette);
        if (topBarController != null) topBarController.show();
        if (bottomConsoleController != null) bottomConsoleController.show();
        if (kudosController != null) kudosController.show();
    }

    private void hideOverlays() {
        isOverlayVisible = false;
        SettingContext readerCtx = getReaderSettingContext();
        if (settingsManager != null) {
            boolean hideStatusBar = settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false);
            boolean hideNavBar = settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false);
            ReaderThemeHelper.updateSystemBars(this, hideStatusBar, hideNavBar, false);
        }
        ReaderThemeHelper.applySystemBarColors(this, currentPalette);
        if (topBarController != null) topBarController.hide();
        if (bottomConsoleController != null) bottomConsoleController.hide();
        if (kudosController != null) kudosController.hide();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && currentPalette != null) {
            SettingContext readerCtx = getReaderSettingContext();
            if (settingsManager != null) {
                boolean hideStatusBar = settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false);
                boolean hideNavBar = settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false);
                ReaderThemeHelper.updateSystemBars(this, hideStatusBar, hideNavBar, isOverlayVisible);
            }
            ReaderThemeHelper.applySystemBarColors(this, currentPalette);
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

                        String badgeText = report.getAddedChaptersCount() > 0
                                ? getString(R.string.reader_update_badge_new_chapters, report.getAddedChaptersCount())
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

                    bindDocumentToReader(newDoc, result.recalculatedProgress, "HTML");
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
            if (contentController.getRecyclerView() != null) {
                contentController.getRecyclerView().removeCallbacks(visibleTranslationRunnable);
            }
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

        if (contentController != null) {
            contentController.applyTheme(this.currentPalette);
        }

        boolean hideStatusBar = settingsManager != null && settingsManager.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, readerCtx, false);
        boolean hideNavBar = settingsManager != null && settingsManager.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, readerCtx, false);
        ReaderThemeHelper.updateSystemBars(this, hideStatusBar, hideNavBar, isOverlayVisible);
        ReaderThemeHelper.applyThemeStyling(this, settingsManager, findViewById(R.id.reader_root_layout), this.currentPalette);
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

    public ReaderKudosController getKudosController() {
        return kudosController;
    }
}
