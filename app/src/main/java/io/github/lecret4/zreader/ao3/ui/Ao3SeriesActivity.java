package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesDetails;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesResult;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.common.progress.CardProgressVisualView;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.shelf.ShelfActionHelper;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;
import java.util.Locale;

import io.github.lecret4.zreader.common.text.UiText;

/**
 * AO3 系列二级详情页 Activity (Ao3SeriesActivity)
 * 职责：
 * 1. 呈现系列元数据（标题、作者、起止时间、字数、篇数、完结状态、书签、简介、Notes）
 * 2. 将系列信息卡片作为 TranslatableUnit 接入统一翻译协调器，支持进度可视化展示与翻译
 * 3. 罗列该系列所收录的所有作品（采用与主搜索一致的 Ao3WorkItem 作品卡片与 Ao3WorkAdapter）
 * 4. 复用 Ao3WorkTranslationController 实现作品卡片视口调度与翻译进度统一表现
 * 5. 标题栏右侧提供与主搜索页面样式及数据互通的翻译开关按钮
 * 6. 接入 Themable 响应全局动态换色
 */
public class Ao3SeriesActivity extends BaseActivity
        implements Themable, Ao3WorkAdapter.OnWorkItemActionListener {

    public static final String EXTRA_SERIES_ID = "extra_series_id";
    public static final String EXTRA_SERIES_TITLE = "extra_series_title";

    private String seriesId;
    private String initialTitle;
    private int currentPage = 1;
    private int totalPages = 1;
    private int totalWorksCount = 0;

    private Ao3DataManager dataManager;
    private Ao3WorkAdapter workAdapter;
    private Ao3WorkTranslationController translationController;
    private boolean isTranslationEnabled = false;
    private Ao3SeriesDetails seriesDetails;
    private SettingManager settingManager;
    private boolean isSeriesResumed = false;
    private String lastWorkInfoTransFingerprint = "";
    private long lastWorkInfoTransRevision = -1L;
    private io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig cachedCardConfig;
    private final TranslationRepository.CacheClearListener cacheClearListener = this::handleTranslationCacheCleared;
    private final GlossaryManager.OnGlossaryChangeListener glossaryChangeListener = event -> handleGlossaryChanged();
    private final ShelfManager.OnShelfChangeListener shelfChangeListener = shelves -> runOnUiThread(this::syncInShelfStatus);
    private final SettingManager.OnSettingsChangeListener settingsChangeListener = (changedCtx, changedKeys) -> {
        if (settingManager == null || (!changedCtx.isGlobal() && !changedCtx.isWorkInfo())) return;
        boolean checkTransConfig = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.hasTranslationSwitchOrWorkInfoConfigChange(changedKeys);
        boolean checkDisplay = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.hasSeriesOrCardDisplayChange(changedKeys);
        if (!checkTransConfig && !checkDisplay) return;
        boolean enabled = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
        boolean configChanged = false;
        if (checkTransConfig) {
            lastWorkInfoTransRevision = settingManager.getRevision(SettingContext.workInfo());
            String newFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
            configChanged = !newFingerprint.equals(lastWorkInfoTransFingerprint);
            if (configChanged) {
                lastWorkInfoTransFingerprint = newFingerprint;
                TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
            }
        }
        final boolean finalConfigChanged = configChanged;
        final boolean bgChanged = changedKeys != null && changedKeys.contains(SettingKey.AO3_CARD_BG_IMAGE);
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            if (bgChanged) {
                applyBackgroundImage(null);
            }
            if (this.isTranslationEnabled != enabled) {
                if (finalConfigChanged) {
                    resetSeriesDetailsTranslation();
                    if (translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                }
                applyTranslationEnabledState(enabled);
                return;
            }
            if (finalConfigChanged) {
                resetSeriesDetailsTranslation();
                if (seriesDetails != null) {
                    bindSeriesDetails(seriesDetails);
                }
                if (translationController != null) {
                    translationController.resetLoadedWorkTranslations(isSeriesResumed && isTranslationEnabled);
                }
                if (isSeriesResumed && isTranslationEnabled) {
                    enqueueSeriesDetailsIfNeeded();
                }
                return;
            }
            if (workAdapter != null) {
                workAdapter.notifyDataSetChanged();
            }
            if (seriesDetails != null) {
                bindSeriesDetails(seriesDetails);
            }
        });
    };

    private View appBar;
    private Toolbar toolbar;
    private View btnTranslate;
    private ImageView ivTranslateIcon;
    private ImageView ivBgImage;
    private RecyclerView rvWorks;
    private View headerView;
    private View footerView;
    private View layoutLoading;
    private ProgressBar pbLoading;
    private TextView tvLoading;
    private View layoutError;
    private TextView tvError;
    private Button btnRetry;

    // Header views
    private View cardSeriesInfo;
    private View layoutSeriesCardInner;
    private View layoutSeriesCardContent;
    private CardProgressVisualView viewSeriesProgress;
    private TextView tvSeriesTitle;
    private TextView tvSeriesAuthor;
    private TextView tvSeriesDates;
    private TextView tvSeriesStats;
    private View layoutDescription;
    private TextView tvDescLabel;
    private TextView tvDescription;
    private View layoutNotes;
    private TextView tvNotesLabel;
    private TextView tvNotes;
    private TextView tvWorksTitle;
    private TextView tvWorksCount;

    // Footer views (Pagination)
    private TextView btnPagePrev;
    private TextView btnPageNext;
    private LinearLayout layoutPageNumbers;
    private TextView tvPaginationSummary;
    private EditText etJumpPage;
    private TextView btnJumpAction;
    private TextView tvJumpPrefix;
    private TextView tvJumpSuffix;

    private ThemePalette currentPalette;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_series);

        dataManager = Ao3DataManager.getInstance(this);

        seriesId = getIntent().getStringExtra(EXTRA_SERIES_ID);
        initialTitle = getIntent().getStringExtra(EXTRA_SERIES_TITLE);

        if (seriesId == null || seriesId.trim().isEmpty()) {
            Toast.makeText(this, R.string.ao3_series_invalid_id, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        settingManager = SettingManager.getInstance(this);
        isTranslationEnabled = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
        lastWorkInfoTransFingerprint = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
        lastWorkInfoTransRevision = settingManager.getRevision(SettingContext.workInfo());
        settingManager.registerListener(settingsChangeListener);
        GlossaryManager.getInstance(this).addListener(glossaryChangeListener);
        ShelfManager.getInstance(this).addListener(shelfChangeListener);

        initViews();
        setupToolbar();
        setupRecycler();
        setupHeader();
        setupFooter();

        translationController = new Ao3WorkTranslationController(this, rvWorks, workAdapter);
        translationController.setOnUnitStatusChangeListener(unit -> {
            if (unit instanceof Ao3SeriesDetails && seriesDetails != null && unit.getUnitId().equals(seriesDetails.getUnitId())) {
                runOnUiThread(() -> bindSeriesDetails(seriesDetails));
            }
        });
        translationController.attach();
        translationController.setTranslationEnabled(isTranslationEnabled);
        TranslationRepository repo = AppServices.getTranslationRepository();
        if (repo != null) {
            repo.addCacheClearListener(cacheClearListener);
        }
        updateTranslateButtonAppearance();

        ThemeManager.getInstance(this).register(this);
        loadSeriesData(1);
    }

    private void initViews() {
        appBar = findViewById(R.id.appbar_series);
        toolbar = findViewById(R.id.toolbar_series);
        btnTranslate = findViewById(R.id.btn_series_translate);
        ivTranslateIcon = findViewById(R.id.iv_series_translate_icon);
        ivBgImage = findViewById(R.id.iv_series_bg_image);
        rvWorks = findViewById(R.id.rv_series_works);
        layoutLoading = findViewById(R.id.layout_series_loading);
        pbLoading = findViewById(R.id.pb_series_loading);
        tvLoading = findViewById(R.id.tv_series_loading);
        layoutError = findViewById(R.id.layout_series_error);
        tvError = findViewById(R.id.tv_series_error);
        btnRetry = findViewById(R.id.btn_series_retry);

        btnRetry.setOnClickListener(v -> loadSeriesData(currentPage));

        if (btnTranslate != null) {
            btnTranslate.setOnClickListener(v -> setTranslationEnabled(!isTranslationEnabled));
            btnTranslate.setOnLongClickListener(v -> {
                Ao3WorkTranslationController.openWorkInfoTranslationSettings(this);
                return true;
            });
        }
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
            getSupportActionBar().setTitle(R.string.ao3_series_toolbar_title);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupHeader() {
        headerView = LayoutInflater.from(this).inflate(R.layout.layout_ao3_series_header, rvWorks, false);
        cardSeriesInfo = headerView.findViewById(R.id.card_series_info);
        layoutSeriesCardInner = headerView.findViewById(R.id.layout_series_card_inner);
        layoutSeriesCardContent = headerView.findViewById(R.id.layout_series_card_content);
        viewSeriesProgress = headerView.findViewById(R.id.view_series_trans_progress);
        tvSeriesTitle = headerView.findViewById(R.id.tv_series_title);
        tvSeriesAuthor = headerView.findViewById(R.id.tv_series_author);
        tvSeriesDates = headerView.findViewById(R.id.tv_series_dates);
        tvSeriesStats = headerView.findViewById(R.id.tv_series_stats);
        layoutDescription = headerView.findViewById(R.id.layout_series_description);
        tvDescLabel = headerView.findViewById(R.id.tv_series_desc_label);
        tvDescription = headerView.findViewById(R.id.tv_series_description);
        layoutNotes = headerView.findViewById(R.id.layout_series_notes);
        tvNotesLabel = headerView.findViewById(R.id.tv_series_notes_label);
        tvNotes = headerView.findViewById(R.id.tv_series_notes);
        tvWorksTitle = headerView.findViewById(R.id.tv_series_works_title);
        tvWorksCount = headerView.findViewById(R.id.tv_series_works_count);

        if (initialTitle != null && !initialTitle.trim().isEmpty()) {
            tvSeriesTitle.setText(initialTitle.trim());
        }
    }

    private void setupFooter() {
        footerView = LayoutInflater.from(this).inflate(R.layout.layout_ao3_footer, rvWorks, false);
        btnPagePrev = footerView.findViewById(R.id.btn_page_prev);
        btnPageNext = footerView.findViewById(R.id.btn_page_next);
        layoutPageNumbers = footerView.findViewById(R.id.layout_page_numbers);
        tvPaginationSummary = footerView.findViewById(R.id.tv_pagination_summary);
        etJumpPage = footerView.findViewById(R.id.et_jump_page);
        btnJumpAction = footerView.findViewById(R.id.btn_jump_action);
        tvJumpPrefix = footerView.findViewById(R.id.tv_jump_prefix);
        tvJumpSuffix = footerView.findViewById(R.id.tv_jump_suffix);

        btnPagePrev.setOnClickListener(v -> {
            if (currentPage > 1) {
                loadSeriesData(currentPage - 1);
            }
        });
        btnPageNext.setOnClickListener(v -> {
            if (currentPage < totalPages) {
                loadSeriesData(currentPage + 1);
            }
        });
        if (btnJumpAction != null) {
            btnJumpAction.setOnClickListener(v -> {
                String input = etJumpPage != null ? etJumpPage.getText().toString().trim() : "";
                if (!input.isEmpty()) {
                    try {
                        int target = Integer.parseInt(input);
                        if (target >= 1 && target <= totalPages) {
                            loadSeriesData(target);
                        } else {
                            Toast.makeText(this, getString(R.string.ao3_toast_jump_range, totalPages), Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private void setupRecycler() {
        workAdapter = new Ao3WorkAdapter(this);
        workAdapter.setActionListener(this);
        workAdapter.setTranslationEnabled(isTranslationEnabled);
        rvWorks.setLayoutManager(new LinearLayoutManager(this));
        rvWorks.setItemAnimator(null);
        rvWorks.setAdapter(workAdapter);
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
        if (seriesDetails != null) {
            if (enabled) {
                enqueueSeriesDetailsIfNeeded();
            } else {
                TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
            }
            bindSeriesDetails(seriesDetails);
        } else if (!enabled) {
            TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
        }
    }

    private void enqueueSeriesDetailsIfNeeded() {
        if (isTranslationEnabled && seriesDetails != null
                && !seriesDetails.isTranslated() && !seriesDetails.isTranslating()
                && !seriesDetails.isError() && seriesDetails.isTranslationEnabled(settingManager, SettingContext.workInfo())) {
            TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
            coordinator.setSettingContext(SettingContext.workInfo());
            coordinator.enqueue(seriesDetails);
        }
    }

    private void resetSeriesDetailsTranslation() {
        if (seriesDetails == null) return;
        seriesDetails.clearTranslation();
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (pvm != null && seriesDetails.getSeriesId() != null) {
            pvm.clearTargetMission(seriesDetails.getSeriesId());
        }
    }

    private void updateTranslateButtonAppearance() {
        if (btnTranslate == null || ivTranslateIcon == null) return;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        float density = getResources().getDisplayMetrics().density;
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

    private void loadSeriesData(int page) {
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        rvWorks.setVisibility(View.GONE);

        dataManager.getSeries(seriesId, page, null, new Ao3ApiService.Callback<Ao3SeriesResult>() {
            @Override
            public void onSuccess(Ao3SeriesResult result) {
                if (isFinishing() || isDestroyed()) return;
                currentPage = result.getCurrentPage();
                totalPages = result.getTotalPages();
                totalWorksCount = result.getTotalWorksCount();

                bindSeriesDetails(result.getDetails());
                bindWorks(result.getWorks());
                bindPagination();

                if (isTranslationEnabled) {
                    if (translationController != null) {
                        translationController.checkAndEnqueueVisibleWorks();
                    }
                    enqueueSeriesDetailsIfNeeded();
                }

                layoutLoading.setVisibility(View.GONE);
                layoutError.setVisibility(View.GONE);
                rvWorks.setVisibility(View.VISIBLE);
                rvWorks.scrollToPosition(0);
            }

            @Override
            public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                layoutLoading.setVisibility(View.GONE);
                layoutError.setVisibility(View.VISIBLE);
                rvWorks.setVisibility(View.GONE);
                String msg = error != null && error.getMessage() != null
                        ? error.getMessage()
                        : getString(R.string.common_network_request_failed);
                tvError.setText(getString(R.string.ao3_series_load_failed, msg));
            }
        });
    }

    private void bindSeriesDetails(@Nullable Ao3SeriesDetails details) {
        if (details == null) return;
        this.seriesDetails = details;

        if (viewSeriesProgress != null) {
            if (currentPalette != null) {
                viewSeriesProgress.applyTheme(currentPalette);
            }
            ProgressVisualManager pvm = AppServices.getProgressVisualManager();
            if (pvm != null) {
                pvm.bindTarget(details.getSeriesId(), viewSeriesProgress);
            }

            ProgressVisualMission mission = (pvm != null) ? pvm.getTargetMission(details.getSeriesId()) : null;
            if (mission != null && mission.isRunning()) {
                if (isTranslationEnabled && details.isTranslated()) {
                    if (details.getTranslationData() != null && !details.getTranslationData().isEmpty()) {
                        mission.end(UiText.res(R.string.trans_status_translated));
                        if (pvm != null) {
                            pvm.clearTargetMission(details.getSeriesId());
                        }
                        viewSeriesProgress.setVisibility(View.GONE);
                        viewSeriesProgress.unbind();
                    } else {
                        details.setTranslationStatus(TranslationStatus.ERROR);
                        details.setErrorInfo(getString(R.string.trans_err_no_valid_translation));
                        mission.error(UiText.res(R.string.trans_status_failed),
                                UiText.res(R.string.trans_err_empty_translation_detail));
                        viewSeriesProgress.setVisibility(View.VISIBLE);
                        viewSeriesProgress.bindMission(mission);
                        viewSeriesProgress.setOnRetryClickListener(() -> {
                            if (mission.canRetry()) {
                                mission.retry();
                            } else {
                                retrySeriesTranslation();
                            }
                        });
                    }
                } else {
                    viewSeriesProgress.setVisibility(View.VISIBLE);
                    viewSeriesProgress.bindMission(mission);
                }
            } else if (mission != null && mission.isError()) {
                viewSeriesProgress.setVisibility(View.VISIBLE);
                viewSeriesProgress.bindMission(mission);
                viewSeriesProgress.setOnRetryClickListener(() -> {
                    if (mission.canRetry()) {
                        mission.retry();
                    } else {
                        retrySeriesTranslation();
                    }
                });
            } else {
                viewSeriesProgress.setVisibility(View.GONE);
                viewSeriesProgress.unbind();
            }
        }

        io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig cardConfig =
                io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(settingManager);
        this.cachedCardConfig = cardConfig;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        applySeriesCardSurface(palette, cardConfig);
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(this, cardConfig.cardFontId, cardConfig.cardFontWeight);

        Ao3WorkAdapter.applyCardTextStyle(tvSeriesTitle, cardConfig.titleSize, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvSeriesAuthor, cardConfig.authorSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvSeriesDates, cardConfig.dateSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvSeriesStats, cardConfig.statsSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvDescLabel, cardConfig.summarySize, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvDescription, cardConfig.summarySize, Typeface.NORMAL, cardConfig, resolvedFont, cardConfig.summaryLetterSpacing);
        Ao3WorkAdapter.applyCardTextStyle(tvNotesLabel, cardConfig.summarySize, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
        Ao3WorkAdapter.applyCardTextStyle(tvNotes, cardConfig.summarySize, Typeface.NORMAL, cardConfig, resolvedFont, cardConfig.summaryLetterSpacing);

        String titlePres = cardConfig.seriesTitlePresentation;
        String descPres = cardConfig.seriesDescPresentation;
        String metaPres = cardConfig.seriesMetaPresentation;

        // 1. 系列名称
        if (!isTranslationEnabled || "ORIGINAL".equalsIgnoreCase(titlePres)) {
            tvSeriesTitle.setText(details.getTitle());
        } else if ("BILINGUAL".equalsIgnoreCase(titlePres)) {
            String transTitle = (details.getTranslationData() != null) ? details.getTranslationData().getTitle() : null;
            if (Ao3SeriesDetails.Data.hasValidTranslation(transTitle)) {
                tvSeriesTitle.setText(details.getTitle() + "\n" + transTitle);
            } else {
                tvSeriesTitle.setText(details.getTitle());
            }
        } else { // "TRANSLATION"
            tvSeriesTitle.setText(details.getDisplayTitle(true));
        }

        // 2. 作者
        tvSeriesAuthor.setText("by " + details.getAuthor());

        // 3. 系列元信息
        boolean translateMeta = isTranslationEnabled && "TRANSLATION".equalsIgnoreCase(metaPres);

        StringBuilder dates = new StringBuilder();
        if (details.getBegunDate() != null && !details.getBegunDate().isEmpty()) {
            if (translateMeta) {
                dates.append(getString(R.string.ao3_series_meta_begun_format, details.getBegunDate()));
            } else {
                dates.append("Begun: ").append(details.getBegunDate());
            }
        }
        if (details.getUpdatedDate() != null && !details.getUpdatedDate().isEmpty()) {
            if (dates.length() > 0) dates.append(" · ");
            if (translateMeta) {
                dates.append(getString(R.string.ao3_series_meta_updated_format, details.getUpdatedDate()));
            } else {
                dates.append("Updated: ").append(details.getUpdatedDate());
            }
        }
        tvSeriesDates.setText(dates.toString());

        StringBuilder stats = new StringBuilder();
        if (translateMeta) {
            stats.append(getString(R.string.ao3_series_meta_words_format, details.getWordsCount()));
            stats.append(getString(R.string.ao3_series_meta_works_format, details.getWorksCount()));
            stats.append(getString(R.string.ao3_series_meta_complete_format,
                    getString(details.isCompleted() ? R.string.common_yes : R.string.common_no)));
            if (details.getBookmarksCount() > 0) {
                stats.append(getString(R.string.ao3_series_meta_bookmarks_format, details.getBookmarksCount()));
            }
        } else {
            stats.append(String.format(Locale.getDefault(), "Words: %,d", details.getWordsCount()));
            stats.append(" · Works: ").append(details.getWorksCount());
            stats.append(" · Complete: ").append(details.isCompleted() ? "Yes" : "No");
            if (details.getBookmarksCount() > 0) {
                stats.append(String.format(Locale.getDefault(), " · Bookmarks: %,d", details.getBookmarksCount()));
            }
        }
        tvSeriesStats.setText(stats.toString());

        if (tvDescLabel != null) {
            tvDescLabel.setText(translateMeta ? getString(R.string.ao3_series_header_desc) : "Description");
        }
        if (tvNotesLabel != null) {
            tvNotesLabel.setText(translateMeta ? getString(R.string.ao3_series_header_notes) : "Notes");
        }
        if (tvWorksTitle != null) {
            tvWorksTitle.setText(translateMeta ? getString(R.string.ao3_series_header_works) : "Works in this series");
        }
        if (tvWorksCount != null) {
            int count = details.getWorksCount() > 0 ? details.getWorksCount() : totalWorksCount;
            if (translateMeta) {
                tvWorksCount.setText(getResources().getQuantityString(R.plurals.ao3_series_works_count, count, count));
            } else {
                tvWorksCount.setText(count + (count == 1 ? " work" : " works"));
            }
        }

        // 4. 系列介绍信息 (简介与说明)
        float density = getResources().getDisplayMetrics().density;
        float paraSpacingDp = cardConfig.summaryParaSpacingDp;
        float origTransSpacingDp = cardConfig.summaryOrigTransSpacingDp;

        SimpleStyleCodec.SegmentedLines origDescSeg = details.getOriginalData().getDescriptionSegments();
        List<String> transDescLines = (details.getTranslationData() != null) ? details.getTranslationData().getDescriptionLines() : null;
        boolean hasTransDesc = isTranslationEnabled && Ao3SeriesDetails.Data.hasValidTranslations(transDescLines);
        String effectiveDescPres = (!hasTransDesc || !isTranslationEnabled) ? "ORIGINAL" : descPres;

        int seriesRetainedMask = cardConfig.seriesDescRetainedMask;
        if (!origDescSeg.isEmpty()) {
            CharSequence descSpannable = TranslationUtils.buildSummarySpannable(
                    origDescSeg,
                    transDescLines,
                    effectiveDescPres,
                    false,
                    paraSpacingDp,
                    origTransSpacingDp,
                    density,
                    seriesRetainedMask
            );
            layoutDescription.setVisibility(View.VISIBLE);
            tvDescription.setText(descSpannable);
        } else {
            layoutDescription.setVisibility(View.GONE);
        }

        SimpleStyleCodec.SegmentedLines origNotesSeg = details.getOriginalData().getNotesSegments();
        List<String> transNotesLines = (details.getTranslationData() != null) ? details.getTranslationData().getNotesLines() : null;
        boolean hasTransNotes = isTranslationEnabled && Ao3SeriesDetails.Data.hasValidTranslations(transNotesLines);
        String effectiveNotesPres = (!hasTransNotes || !isTranslationEnabled) ? "ORIGINAL" : descPres;

        if (!origNotesSeg.isEmpty()) {
            CharSequence notesSpannable = TranslationUtils.buildSummarySpannable(
                    origNotesSeg,
                    transNotesLines,
                    effectiveNotesPres,
                    false,
                    paraSpacingDp,
                    origTransSpacingDp,
                    density,
                    seriesRetainedMask
            );
            layoutNotes.setVisibility(View.VISIBLE);
            tvNotes.setText(notesSpannable);
        } else {
            layoutNotes.setVisibility(View.GONE);
        }
    }

    private void applySeriesCardSurface(@NonNull ThemePalette palette,
                                        @NonNull io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig cardConfig) {
        if (cardSeriesInfo == null) return;
        float density = getResources().getDisplayMetrics().density;
        Ao3WorkAdapter.applyCardSurface(cardSeriesInfo, layoutSeriesCardInner, layoutSeriesCardContent, palette, density, cardConfig);
    }

    private void retrySeriesTranslation() {
        if (seriesDetails == null || !isTranslationEnabled || !seriesDetails.isTranslationEnabled(settingManager, SettingContext.workInfo())) return;
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (pvm != null) {
            pvm.startForTarget(seriesDetails.getSeriesId(), UiText.res(R.string.trans_status_translating));
        }
        seriesDetails.setErrorInfo(null);
        seriesDetails.setTranslationStatus(TranslationStatus.IDLE);
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.setSettingContext(SettingContext.workInfo());
        coordinator.enqueue(seriesDetails);
        bindSeriesDetails(seriesDetails);
    }

    private void bindWorks(@NonNull List<Ao3WorkItem> works) {
        // 同步在架状态
        ShelfManager.getInstance(this).syncWorksInShelfStatus(works);
        workAdapter.setHeaderView(headerView);
        workAdapter.setWorks(works);
        if (currentPalette != null) {
            workAdapter.applyTheme(currentPalette);
        }
    }

    private void bindPagination() {
        if (totalPages > 1) {
            workAdapter.setFooterView(footerView);
            updatePaginationViews();
        } else {
            workAdapter.setFooterView(null);
        }
    }

    private void updatePaginationViews() {
        if (footerView == null) return;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        float density = getResources().getDisplayMetrics().density;

        String summaryText = getString(
                R.string.ao3_series_pagination_summary,
                currentPage, totalPages, totalWorksCount
        );
        tvPaginationSummary.setText(summaryText);

        boolean canPrev = currentPage > 1;
        boolean canNext = currentPage < totalPages;

        btnPagePrev.setEnabled(canPrev);
        btnPageNext.setEnabled(canNext);

        stylePageButton(btnPagePrev, false, palette, density);
        stylePageButton(btnPageNext, false, palette, density);

        layoutPageNumbers.removeAllViews();
        int startPage = Math.max(1, currentPage - 2);
        int endPage = Math.min(totalPages, startPage + 3);
        if (endPage - startPage < 3 && startPage > 1) {
            startPage = Math.max(1, endPage - 3);
        }

        for (int p = startPage; p <= endPage; p++) {
            final int pageNum = p;
            boolean isActive = (pageNum == currentPage);
            TextView btnNum = createPageNumberButton(pageNum, isActive, palette, density);
            layoutPageNumbers.addView(btnNum);
        }

        if (endPage < totalPages) {
            layoutPageNumbers.addView(Ao3PaginationHelper.createBaseEllipsisView(this, palette.textMuted, density));

            TextView btnLast = createPageNumberButton(totalPages, false, palette, density);
            layoutPageNumbers.addView(btnLast);
        }
    }

    private TextView createPageNumberButton(int pageNum, boolean isActive, ThemePalette palette, float density) {
        TextView btn = Ao3PaginationHelper.createBasePageNumberButton(this, pageNum, density);
        stylePageButton(btn, isActive, palette, density);
        btn.setOnClickListener(v -> loadSeriesData(pageNum));
        return btn;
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

    private void handleGlossaryChanged() {
        if (settingManager == null || isDestroyed() || isFinishing()) {
            return;
        }
        settingsChangeListener.onSettingsChanged(
                SettingContext.workInfo(),
                java.util.Collections.singleton(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT)
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        isSeriesResumed = true;
        syncInShelfStatus();
        if (settingManager != null) {
            boolean storedTrans = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
            long currentRev = settingManager.getRevision(SettingContext.workInfo());
            if (currentRev != lastWorkInfoTransRevision) {
                lastWorkInfoTransRevision = currentRev;
                String currentFp = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
                boolean configChanged = !currentFp.equals(lastWorkInfoTransFingerprint);
                if (configChanged) {
                    lastWorkInfoTransFingerprint = currentFp;
                    TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
                    resetSeriesDetailsTranslation();
                    if (translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                }
            }
            if (storedTrans != isTranslationEnabled) {
                applyTranslationEnabledState(storedTrans);
            } else {
                enqueueSeriesDetailsIfNeeded();
                if (seriesDetails != null) {
                    bindSeriesDetails(seriesDetails);
                }
                if (isTranslationEnabled && translationController != null && rvWorks != null) {
                    rvWorks.post(() -> {
                        if (isTranslationEnabled && translationController != null) {
                            translationController.checkAndEnqueueVisibleWorks();
                        }
                    });
                }
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isSeriesResumed = false;
    }

    private void handleTranslationCacheCleared() {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            if (seriesDetails != null) {
                resetSeriesDetailsTranslation();
                bindSeriesDetails(seriesDetails);
                if (isSeriesResumed) {
                    enqueueSeriesDetailsIfNeeded();
                }
            }
        });
    }

    private void syncInShelfStatus() {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;
        List<String> changedIds = ShelfManager.getInstance(this).syncWorksInShelfStatus(works);
        if (!changedIds.isEmpty()) {
            workAdapter.notifyShelfStatusChanged(changedIds);
        }
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ThemeManager.getInstance(this).unregister(this);
        GlossaryManager.getInstance(this).removeListener(glossaryChangeListener);
        ShelfManager.getInstance(this).removeListener(shelfChangeListener);
        if (settingManager != null && settingsChangeListener != null) {
            settingManager.unregisterListener(settingsChangeListener);
        }
        if (translationController != null) {
            translationController.detach();
        }
        TranslationRepository repo = AppServices.getTranslationRepository();
        if (repo != null) {
            repo.removeCacheClearListener(cacheClearListener);
        }
        if (viewSeriesProgress != null) {
            viewSeriesProgress.unbind();
        }
    }

    // =========================================================================
    // Themable 接口实现
    // =========================================================================

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);

        View rootView = findViewById(R.id.layout_series_root);
        if (rootView != null) {
            rootView.setBackgroundColor(palette.primaryBg);
        }
        if (appBar != null) {
            appBar.setBackgroundColor(palette.barBg);
        }
        if (toolbar != null) {
            toolbar.setBackgroundColor(palette.barBg);
            toolbar.setTitleTextColor(palette.primaryText);
            Drawable navIcon = toolbar.getNavigationIcon();
            if (navIcon != null) {
                navIcon.mutate().setTint(palette.primaryText);
            }
        }
        if (pbLoading != null) {
            pbLoading.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvLoading != null) {
            tvLoading.setTextColor(palette.textSecondary);
        }
        if (tvError != null) {
            tvError.setTextColor(palette.textSecondary);
        }
        if (btnRetry != null) {
            btnRetry.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
            btnRetry.setTextColor(ThemePalette.getContrastTextColor(palette.accent));
        }

        updateTranslateButtonAppearance();

        io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig cardConfig =
                io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(settingManager);
        this.cachedCardConfig = cardConfig;
        applySeriesCardSurface(palette, cardConfig);
        if (viewSeriesProgress != null) {
            viewSeriesProgress.applyTheme(palette);
        }
        if (tvSeriesTitle != null) tvSeriesTitle.setTextColor(palette.primaryText);
        if (tvSeriesAuthor != null) tvSeriesAuthor.setTextColor(palette.accent);
        if (tvSeriesDates != null) tvSeriesDates.setTextColor(palette.textMuted);
        if (tvSeriesStats != null) tvSeriesStats.setTextColor(palette.textSecondary);
        if (tvDescLabel != null) tvDescLabel.setTextColor(palette.textSecondary);
        if (tvDescription != null) tvDescription.setTextColor(palette.primaryText);
        if (tvNotesLabel != null) tvNotesLabel.setTextColor(palette.textSecondary);
        if (tvNotes != null) tvNotes.setTextColor(palette.textSecondary);
        if (tvWorksTitle != null) tvWorksTitle.setTextColor(palette.textSecondary);
        if (tvWorksCount != null) tvWorksCount.setTextColor(palette.accent);

        if (footerView != null) {
            float density = getResources().getDisplayMetrics().density;
            footerView.setBackgroundColor(palette.primaryBg);
            if (tvPaginationSummary != null) tvPaginationSummary.setTextColor(palette.textSecondary);
            if (tvJumpPrefix != null) tvJumpPrefix.setTextColor(palette.textSecondary);
            if (tvJumpSuffix != null) tvJumpSuffix.setTextColor(palette.textSecondary);
            if (etJumpPage != null) {
                GradientDrawable jumpInputBg = new GradientDrawable();
                jumpInputBg.setColor(palette.surfaceBg);
                jumpInputBg.setCornerRadius(4 * density);
                jumpInputBg.setStroke((int) (1 * density), palette.divider);
                etJumpPage.setBackground(jumpInputBg);
                etJumpPage.setTextColor(palette.primaryText);
            }
            if (btnJumpAction != null) {
                GradientDrawable jumpBtnBg = new GradientDrawable();
                jumpBtnBg.setColor(palette.surfaceBg);
                jumpBtnBg.setCornerRadius(4 * density);
                jumpBtnBg.setStroke((int) (1 * density), palette.divider);
                btnJumpAction.setBackground(jumpBtnBg);
                btnJumpAction.setTextColor(palette.primaryText);
            }
            updatePaginationViews();
        }

        if (workAdapter != null) {
            workAdapter.applyTheme(palette);
        }

        applyBackgroundImage(palette);
    }

    private void applyBackgroundImage(@Nullable ThemePalette palette) {
        ThemePalette p = palette != null ? palette : (currentPalette != null ? currentPalette : ThemePalette.getDefault());
        String bgFile = settingManager != null
                ? settingManager.get(SettingKey.AO3_CARD_BG_IMAGE, String.class, "")
                : "";
        ReaderBackgroundManager.bindPageBackgroundImageView(this, ivBgImage, bgFile, hasBg -> {
            if (isDestroyed() || isFinishing()) return;
            ThemePalette latest = currentPalette != null ? currentPalette : p;
            if (footerView != null) {
                footerView.setBackgroundColor(hasBg ? Color.TRANSPARENT : latest.primaryBg);
            }
        });
    }

    // =========================================================================
    // Ao3WorkAdapter.OnWorkItemActionListener 动作回调
    // =========================================================================

    @Override
    public void onAddShelfClick(Ao3WorkItem work, int position) {
        if (work == null) return;
        ShelfActionHelper.addAo3WorkToShelf(
                this,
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
                this,
                work,
                true,
                null,
                () -> workAdapter.notifyWorkChanged(work.getId())
        );
    }

    @Override
    public void onReadAndAddShelfClick(@NonNull Ao3WorkItem work, int position) {
        ShelfActionHelper.downloadAndAddToShelfAndOpenAo3Work(
                this,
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
        Ao3CardActionHelper.openAuthorWorks(this, work);
    }

    @Override
    public void onFilterAction(@NonNull String targetType,
                               @NonNull String targetValue,
                               boolean isOverride,
                               boolean searchImmediately) {
        Ao3CardActionHelper.routeFilterFromSecondaryActivity(
                this, targetType, targetValue, isOverride, searchImmediately
        );
    }

    @Override
    public void onRetryTranslation(@NonNull Ao3WorkItem work) {
        if (translationController != null) {
            translationController.onRetryTranslation(work);
        }
    }

    @Override
    public void onSeriesClick(@NonNull Ao3SeriesInfo seriesInfo) {
        if (seriesInfo.getSeriesId() == null || seriesInfo.getSeriesId().trim().isEmpty()) return;
        if (seriesId != null && seriesId.equals(seriesInfo.getSeriesId())) {
            rvWorks.smoothScrollToPosition(0);
            return;
        }
        Intent intent = new Intent(this, Ao3SeriesActivity.class);
        intent.putExtra(EXTRA_SERIES_ID, seriesInfo.getSeriesId().trim());
        intent.putExtra(EXTRA_SERIES_TITLE, seriesInfo.getSeriesTitle());
        startActivity(intent);
    }
}
