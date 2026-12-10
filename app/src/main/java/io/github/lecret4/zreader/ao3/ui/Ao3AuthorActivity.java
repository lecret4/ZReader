package io.github.lecret4.zreader.ao3.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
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
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorDetails;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorFandom;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorProfile;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorResult;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.ui.BaseActivity;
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
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Collections;
import java.util.List;

/**
 * AO3 作者作品二级详情页 Activity (Ao3AuthorActivity)
 * 顶部依次展示作者信息卡、作者 Fandoms / Series 索引卡片（沿用作品卡片视觉样式），
 * 支持点击单个 Fandom 在当前页内筛选该作者的作品，或点击 Series 查看该作者的系列列表卡片。
 */
public class Ao3AuthorActivity extends BaseActivity
        implements Themable, Ao3WorkAdapter.OnWorkItemActionListener {

    public static final String EXTRA_AUTHOR_NAME = "extra_author_name";
    public static final String EXTRA_AUTHOR_PATH = "extra_author_path";

    private String authorName;
    private String authorPath;
    private int currentPage = 1;
    private int totalPages = 1;
    private int totalItemsCount = 0;

    private boolean isSeriesMode = false;
    @Nullable
    private Ao3AuthorFandom activeFandom = null;
    private boolean isProfileExpanded = false;
    private boolean isProfileLoading = false;
    @Nullable
    private String profileLoadError = null;
    @Nullable
    private Ao3AuthorProfile cachedProfile = null;

    private Ao3DataManager dataManager;
    private Ao3WorkAdapter workAdapter;
    private Ao3WorkTranslationController translationController;
    private boolean isTranslationEnabled = false;
    private Ao3AuthorDetails baseAuthorDetails;
    private Ao3AuthorDetails authorDetails;
    private SettingManager settingManager;
    private boolean isAuthorResumed = false;
    private String lastWorkInfoTransFingerprint = "";
    private long lastWorkInfoTransRevision = -1L;
    private Ao3CardRenderConfig cachedCardConfig;

    private final TranslationRepository.CacheClearListener cacheClearListener = this::handleTranslationCacheCleared;
    private final GlossaryManager.OnGlossaryChangeListener glossaryChangeListener = event -> handleGlossaryChanged();
    private final ShelfManager.OnShelfChangeListener shelfChangeListener = shelves -> runOnUiThread(this::syncInShelfStatus);
    private final SettingManager.OnSettingsChangeListener settingsChangeListener = (changedCtx, changedKeys) -> {
        if (settingManager == null || (!changedCtx.isGlobal() && !changedCtx.isWorkInfo())) return;
        boolean checkTransConfig = Ao3CardRenderConfig.hasTranslationSwitchOrWorkInfoConfigChange(changedKeys);
        boolean checkDisplay = Ao3CardRenderConfig.hasSeriesOrCardDisplayChange(changedKeys);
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
                    resetAuthorDetailsTranslation();
                    if (translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                }
                applyTranslationEnabledState(enabled);
                return;
            }
            if (finalConfigChanged) {
                resetAuthorDetailsTranslation();
                if (authorDetails != null) {
                    bindAuthorDetails(authorDetails);
                }
                if (translationController != null) {
                    translationController.resetLoadedWorkTranslations(isAuthorResumed && isTranslationEnabled);
                }
                if (isAuthorResumed && isTranslationEnabled) {
                    enqueueAuthorFandomsIfNeeded();
                }
                return;
            }
            if (workAdapter != null) {
                workAdapter.notifyDataSetChanged();
            }
            if (authorDetails != null) {
                bindAuthorDetails(authorDetails);
            }
            if (isAuthorResumed && isTranslationEnabled) {
                enqueueAuthorFandomsIfNeeded();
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

    // Header Card 1: Author Info
    private View cardAuthorInfo;
    private View layoutAuthorCardInner;
    private View layoutAuthorCardContent;
    private TextView tvAuthorName;
    private ImageView ivAuthorExpandArrow;
    private View layoutAuthorProfileSection;
    private View layoutAuthorProfileLoading;
    private ProgressBar pbAuthorProfileLoading;
    private TextView tvAuthorProfileStatus;
    private TextView tvAuthorProfilePseuds;
    private TextView tvAuthorProfileJoined;
    private TextView tvAuthorProfileUserId;
    private View layoutAuthorProfileBio;
    private TextView tvAuthorProfileBioLabel;
    private TextView tvAuthorProfileBio;

    // Header Card 2: Fandoms & Series
    private View cardAuthorTags;
    private View layoutAuthorTagsInner;
    private View layoutAuthorTagsContent;
    private LinearLayout layoutAuthorTagsContainer;

    // Section Bar
    private TextView tvWorksTitle;
    private TextView tvWorksAction;
    private TextView tvWorksCount;

    // Footer views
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
        setContentView(R.layout.activity_ao3_author);

        dataManager = Ao3DataManager.getInstance(this);

        String rawName = getIntent().getStringExtra(EXTRA_AUTHOR_NAME);
        String rawPath = getIntent().getStringExtra(EXTRA_AUTHOR_PATH);
        authorName = rawName != null ? rawName.trim() : "";
        authorPath = rawPath != null ? rawPath.trim() : "";

        if (authorName.isEmpty() && authorPath.isEmpty()) {
            Toast.makeText(this, R.string.ao3_author_invalid_toast, Toast.LENGTH_SHORT).show();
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
            if (unit instanceof Ao3AuthorDetails && authorDetails != null && unit.getUnitId().equals(authorDetails.getUnitId())) {
                runOnUiThread(() -> bindAuthorDetails(authorDetails));
            } else if (unit instanceof Ao3AuthorProfile && cachedProfile != null && unit.getUnitId().equals(cachedProfile.getUnitId())) {
                runOnUiThread(this::bindAuthorProfileStateOnly);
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
        loadAuthorData(1);
    }

    private void initViews() {
        appBar = findViewById(R.id.appbar_author);
        toolbar = findViewById(R.id.toolbar_author);
        btnTranslate = findViewById(R.id.btn_author_translate);
        ivTranslateIcon = findViewById(R.id.iv_author_translate_icon);
        ivBgImage = findViewById(R.id.iv_author_bg_image);
        rvWorks = findViewById(R.id.rv_author_works);
        layoutLoading = findViewById(R.id.layout_author_loading);
        pbLoading = findViewById(R.id.pb_author_loading);
        tvLoading = findViewById(R.id.tv_author_loading);
        layoutError = findViewById(R.id.layout_author_error);
        tvError = findViewById(R.id.tv_author_error);
        btnRetry = findViewById(R.id.btn_author_retry);

        btnRetry.setOnClickListener(v -> loadAuthorData(currentPage));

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
            getSupportActionBar().setTitle(R.string.ao3_author_toolbar_title);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupHeader() {
        headerView = LayoutInflater.from(this).inflate(R.layout.layout_ao3_author_header, rvWorks, false);
        cardAuthorInfo = headerView.findViewById(R.id.card_author_info);
        layoutAuthorCardInner = headerView.findViewById(R.id.layout_author_card_inner);
        layoutAuthorCardContent = headerView.findViewById(R.id.layout_author_card_content);
        tvAuthorName = headerView.findViewById(R.id.tv_author_name);
        ivAuthorExpandArrow = headerView.findViewById(R.id.iv_author_expand_arrow);
        layoutAuthorProfileSection = headerView.findViewById(R.id.layout_author_profile_section);
        layoutAuthorProfileLoading = headerView.findViewById(R.id.layout_author_profile_loading);
        pbAuthorProfileLoading = headerView.findViewById(R.id.pb_author_profile_loading);
        tvAuthorProfileStatus = headerView.findViewById(R.id.tv_author_profile_status);
        tvAuthorProfilePseuds = headerView.findViewById(R.id.tv_author_profile_pseuds);
        tvAuthorProfileJoined = headerView.findViewById(R.id.tv_author_profile_joined);
        tvAuthorProfileUserId = headerView.findViewById(R.id.tv_author_profile_user_id);
        layoutAuthorProfileBio = headerView.findViewById(R.id.layout_author_profile_bio);
        tvAuthorProfileBioLabel = headerView.findViewById(R.id.tv_author_profile_bio_label);
        tvAuthorProfileBio = headerView.findViewById(R.id.tv_author_profile_bio);

        if (layoutAuthorCardContent != null) {
            layoutAuthorCardContent.setOnClickListener(v -> toggleAuthorProfile());
        }

        cardAuthorTags = headerView.findViewById(R.id.card_author_tags);
        layoutAuthorTagsInner = headerView.findViewById(R.id.layout_author_tags_inner);
        layoutAuthorTagsContent = headerView.findViewById(R.id.layout_author_tags_content);
        layoutAuthorTagsContainer = headerView.findViewById(R.id.layout_author_tags_container);

        tvWorksTitle = headerView.findViewById(R.id.tv_author_works_title);
        tvWorksAction = headerView.findViewById(R.id.tv_author_works_action);
        tvWorksCount = headerView.findViewById(R.id.tv_author_works_count);

        if (tvWorksAction != null) {
            tvWorksAction.setOnClickListener(v -> resetToAllWorks());
        }
        if (!authorName.isEmpty() && tvAuthorName != null) {
            tvAuthorName.setText(authorName);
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
                loadAuthorData(currentPage - 1);
            }
        });
        btnPageNext.setOnClickListener(v -> {
            if (currentPage < totalPages) {
                loadAuthorData(currentPage + 1);
            }
        });
        if (btnJumpAction != null) {
            btnJumpAction.setOnClickListener(v -> {
                String input = etJumpPage != null ? etJumpPage.getText().toString().trim() : "";
                if (!input.isEmpty()) {
                    try {
                        int target = Integer.parseInt(input);
                        if (target >= 1 && target <= totalPages) {
                            loadAuthorData(target);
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
        if (enabled && authorDetails != null && !authorDetails.isTranslated()) {
            TranslationCoordinator.getInstance().hydrateCachedUnits(
                    Collections.singletonList(authorDetails), SettingContext.workInfo());
        }
        if (authorDetails != null) {
            bindAuthorDetails(authorDetails);
        }
        if (enabled && isAuthorResumed) {
            enqueueAuthorFandomsIfNeeded();
            enqueueAuthorProfileBioIfNeeded();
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

    private void selectAuthorFandom(@NonNull Ao3AuthorFandom fandom) {
        this.activeFandom = fandom;
        this.isSeriesMode = false;
        loadAuthorData(1);
    }

    private void openAuthorSeriesList() {
        this.activeFandom = null;
        this.isSeriesMode = true;
        loadAuthorData(1);
    }

    private void resetToAllWorks() {
        if (!isSeriesMode && activeFandom == null) return;
        this.activeFandom = null;
        this.isSeriesMode = false;
        loadAuthorData(1);
    }

    private void loadAuthorData(int page) {
        if (tvLoading != null) {
            tvLoading.setText(isSeriesMode ? R.string.ao3_author_series_loading : R.string.ao3_author_loading);
        }
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        rvWorks.setVisibility(View.GONE);

        Ao3ApiService.Callback<Ao3AuthorResult> callback = new Ao3ApiService.Callback<Ao3AuthorResult>() {
            @Override
            public void onSuccess(Ao3AuthorResult result) {
                if (isFinishing() || isDestroyed()) return;
                currentPage = result.getCurrentPage();
                totalPages = result.getTotalPages();
                totalItemsCount = result.getTotalWorksCount();

                Ao3AuthorDetails mergedDetails = mergeAuthorDetails(result.getDetails());
                bindAuthorDetails(mergedDetails);
                bindItems(result.getWorks());
                bindPagination();

                if (isTranslationEnabled) {
                    if (translationController != null) {
                        translationController.checkAndEnqueueVisibleWorks();
                    }
                    enqueueAuthorFandomsIfNeeded();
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
                tvError.setText(getString(R.string.ao3_author_load_failed, msg));
            }
        };

        if (isSeriesMode) {
            dataManager.getAuthorSeries(authorName, authorPath, page, null, callback);
        } else {
            String fandomId = activeFandom != null ? activeFandom.getFandomId() : null;
            String fandomName = activeFandom != null ? activeFandom.getName() : null;
            dataManager.getAuthorWorks(authorName, authorPath, fandomId, fandomName, page, null, callback);
        }
    }

    @Nullable
    private Ao3AuthorDetails mergeAuthorDetails(@Nullable Ao3AuthorDetails incoming) {
        if (incoming == null) return baseAuthorDetails;
        if (!isSeriesMode && activeFandom == null) {
            baseAuthorDetails = incoming;
            return incoming;
        }
        if (baseAuthorDetails == null) {
            return incoming;
        }
        if (!baseAuthorDetails.getFandoms().isEmpty()) {
            return baseAuthorDetails;
        }
        baseAuthorDetails = incoming;
        return incoming;
    }

    private void toggleAuthorProfile() {
        isProfileExpanded = !isProfileExpanded;
        if (ivAuthorExpandArrow != null) {
            ivAuthorExpandArrow.animate().rotation(isProfileExpanded ? 180f : 0f).setDuration(180L).start();
        }
        bindAuthorProfileStateOnly();
        if (isProfileExpanded && !isProfileLoading) {
            loadAuthorProfile();
        }
    }

    private void loadAuthorProfile() {
        isProfileLoading = (cachedProfile == null);
        profileLoadError = null;
        if (isProfileLoading) {
            bindAuthorProfileStateOnly();
        }
        dataManager.getAuthorProfile(authorName, authorPath, new Ao3ApiService.Callback<Ao3AuthorProfile>() {
            @Override
            public void onSuccess(Ao3AuthorProfile profile) {
                if (isFinishing() || isDestroyed()) return;
                isProfileLoading = false;
                if (cachedProfile == null || !cachedProfile.getUnitId().equals(profile.getUnitId())) {
                    cachedProfile = profile;
                }
                profileLoadError = null;
                bindAuthorProfileStateOnly();
                enqueueAuthorProfileBioIfNeeded();
            }

            @Override
            public void onError(Throwable error) {
                if (isFinishing() || isDestroyed()) return;
                isProfileLoading = false;
                String msg = error != null && error.getMessage() != null
                        ? error.getMessage()
                        : getString(R.string.common_network_request_failed);
                profileLoadError = getString(R.string.ao3_author_profile_load_failed, msg);
                bindAuthorProfileStateOnly();
            }
        });
    }

    private void bindAuthorProfileStateOnly() {
        Ao3CardRenderConfig cardConfig = Ao3CardRenderConfig.get(settingManager);
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(this, cardConfig.cardFontId, cardConfig.cardFontWeight);
        bindAuthorProfileSection(palette, cardConfig, resolvedFont);
    }

    private void bindAuthorDetails(@Nullable Ao3AuthorDetails details) {
        if (details == null) return;
        this.authorDetails = details;

        Ao3CardRenderConfig cardConfig = Ao3CardRenderConfig.get(settingManager);
        this.cachedCardConfig = cardConfig;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAo3BrowsePalette();
        applyHeaderCardSurfaces(palette, cardConfig);

        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(this, cardConfig.cardFontId, cardConfig.cardFontWeight);
        Ao3WorkAdapter.applyCardTextStyle(tvAuthorName, cardConfig.titleSize, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
        if (tvAuthorName != null) {
            tvAuthorName.setText(details.getDisplayName());
            tvAuthorName.setTextColor(palette.primaryText);
        }
        if (ivAuthorExpandArrow != null) {
            ivAuthorExpandArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
            ivAuthorExpandArrow.setRotation(isProfileExpanded ? 180f : 0f);
        }
        bindAuthorProfileSection(palette, cardConfig, resolvedFont);

        renderAuthorTagsCard(details, palette, cardConfig, resolvedFont);
        bindSectionBar(details, palette, cardConfig);
    }

    private void bindAuthorProfileSection(@NonNull ThemePalette palette,
                                          @NonNull Ao3CardRenderConfig cardConfig,
                                          @NonNull CustomFontManager.ResolvedFont resolvedFont) {
        if (layoutAuthorProfileSection == null) return;
        if (!isProfileExpanded) {
            layoutAuthorProfileSection.setVisibility(View.GONE);
            return;
        }
        layoutAuthorProfileSection.setVisibility(View.VISIBLE);
        if (isProfileLoading || profileLoadError != null) {
            if (layoutAuthorProfileLoading != null) layoutAuthorProfileLoading.setVisibility(View.VISIBLE);
            if (pbAuthorProfileLoading != null) {
                pbAuthorProfileLoading.setVisibility(isProfileLoading ? View.VISIBLE : View.GONE);
                pbAuthorProfileLoading.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
            }
            if (tvAuthorProfileStatus != null) {
                Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfileStatus, cardConfig.authorSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
                tvAuthorProfileStatus.setTextColor(palette.textSecondary);
                tvAuthorProfileStatus.setText(isProfileLoading
                        ? getString(R.string.ao3_author_profile_loading)
                        : profileLoadError);
            }
            if (tvAuthorProfilePseuds != null) tvAuthorProfilePseuds.setVisibility(View.GONE);
            if (tvAuthorProfileJoined != null) tvAuthorProfileJoined.setVisibility(View.GONE);
            if (tvAuthorProfileUserId != null) tvAuthorProfileUserId.setVisibility(View.GONE);
            if (layoutAuthorProfileBio != null) layoutAuthorProfileBio.setVisibility(View.GONE);
            return;
        }

        if (layoutAuthorProfileLoading != null) layoutAuthorProfileLoading.setVisibility(View.GONE);
        if (cachedProfile == null) return;

        if (tvAuthorProfilePseuds != null) {
            tvAuthorProfilePseuds.setVisibility(View.VISIBLE);
            Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfilePseuds, cardConfig.authorSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
            tvAuthorProfilePseuds.setText(formatProfileLine(R.string.ao3_author_profile_pseuds_label, cachedProfile.getPseuds(), palette));
        }
        if (tvAuthorProfileJoined != null) {
            tvAuthorProfileJoined.setVisibility(View.VISIBLE);
            Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfileJoined, cardConfig.authorSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
            tvAuthorProfileJoined.setText(formatProfileLine(R.string.ao3_author_profile_joined_label, cachedProfile.getJoinedDate(), palette));
        }
        if (tvAuthorProfileUserId != null) {
            tvAuthorProfileUserId.setVisibility(View.VISIBLE);
            Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfileUserId, cardConfig.authorSize, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
            tvAuthorProfileUserId.setText(formatProfileLine(R.string.ao3_author_profile_user_id_label, cachedProfile.getUserId(), palette));
        }

        if (layoutAuthorProfileBio != null && tvAuthorProfileBio != null) {
            SimpleStyleCodec.SegmentedLines origBioSeg = cachedProfile.getOriginalData().getBioSegments();
            if (!origBioSeg.isEmpty()) {
                layoutAuthorProfileBio.setVisibility(View.VISIBLE);
                if (tvAuthorProfileBioLabel != null) {
                    Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfileBioLabel, cardConfig.authorSize, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
                    tvAuthorProfileBioLabel.setTextColor(palette.textSecondary);
                }
                Ao3WorkAdapter.applyCardTextStyle(tvAuthorProfileBio, cardConfig.summarySize, Typeface.NORMAL, cardConfig, resolvedFont, cardConfig.summaryLetterSpacing);
                tvAuthorProfileBio.setTextColor(palette.primaryText);

                List<String> transBioLines = (cachedProfile.getTranslationData() != null)
                        ? cachedProfile.getTranslationData().getBioLines()
                        : null;
                boolean hasTransBio = isTranslationEnabled && Ao3AuthorProfile.Data.hasValidTranslations(transBioLines);
                String effectivePres = (!hasTransBio || !isTranslationEnabled) ? "ORIGINAL" : cardConfig.seriesDescPresentation;
                float density = getResources().getDisplayMetrics().density;
                CharSequence bioSpannable = TranslationUtils.buildSummarySpannable(
                        origBioSeg,
                        transBioLines,
                        effectivePres,
                        false,
                        cardConfig.summaryParaSpacingDp,
                        cardConfig.summaryOrigTransSpacingDp,
                        density,
                        cardConfig.seriesDescRetainedMask
                );
                tvAuthorProfileBio.setText(bioSpannable);
            } else {
                layoutAuthorProfileBio.setVisibility(View.GONE);
            }
        }
    }

    private CharSequence formatProfileLine(int labelResId,
                                           @Nullable String rawValue,
                                           @NonNull ThemePalette palette) {
        String label = getString(labelResId);
        String val = (rawValue != null && !rawValue.trim().isEmpty()) ? rawValue.trim() : "-";
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(label).append(" ");
        int labelEnd = sb.length();
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, labelEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(palette.textSecondary), 0, labelEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int valStart = sb.length();
        sb.append(val);
        sb.setSpan(new ForegroundColorSpan(palette.primaryText), valStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private void renderAuthorTagsCard(@NonNull Ao3AuthorDetails details,
                                      @NonNull ThemePalette palette,
                                      @NonNull Ao3CardRenderConfig cardConfig,
                                      @NonNull CustomFontManager.ResolvedFont resolvedFont) {
        if (layoutAuthorTagsContainer == null) return;
        layoutAuthorTagsContainer.removeAllViews();

        float density = getResources().getDisplayMetrics().density;
        float tagSizeSp = Math.max(1.0f, cardConfig.tagsSize);
        float tagSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, tagSizeSp, getResources().getDisplayMetrics());
        int indentPx = (int) (1.15f * tagSizePx);
        int padBottomPx = Math.max(1, (int) Math.ceil(4.0f * density));
        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

        String fandomPresentation = cardConfig.fandomPresentation;
        boolean isOnlyOriginal = !isTranslationEnabled || "ORIGINAL".equalsIgnoreCase(fandomPresentation);
        boolean isBilingual = isTranslationEnabled && "BILINGUAL".equalsIgnoreCase(fandomPresentation);
        TranslationRepository repo = !isOnlyOriginal ? AppServices.getTranslationRepository() : null;
        GlossaryManager gm = (repo != null) ? GlossaryManager.getInstance() : null;
        List<GlossaryManager.ApplicableTerm> applicableTerms =
                (gm != null) ? gm.resolveApplicableTerms(SettingContext.workInfo()) : Collections.emptyList();
        List<String> transFandoms = (details.getTranslationData() != null)
                ? details.getTranslationData().getFandomNames()
                : Collections.emptyList();

        List<Ao3AuthorFandom> fandoms = details.getFandoms();
        if (!fandoms.isEmpty()) {
            TextView tvFandomHeader = new TextView(this);
            Ao3WorkAdapter.applyCardTextStyle(tvFandomHeader, tagSizeSp, Typeface.BOLD, cardConfig, resolvedFont, 0.0f);
            tvFandomHeader.setText(R.string.ao3_author_fandoms_label);
            tvFandomHeader.setTextColor(palette.primaryText);
            LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            headerLp.bottomMargin = (int) (0.12f * tagSizePx);
            layoutAuthorTagsContainer.addView(tvFandomHeader, headerLp);

            for (int i = 0; i < fandoms.size(); i++) {
                Ao3AuthorFandom fandom = fandoms.get(i);
                String origName = fandom.getName();
                String transFandom = null;
                if (!isOnlyOriginal) {
                    if (i < transFandoms.size()) {
                        transFandom = transFandoms.get(i);
                    }
                    if (!Ao3AuthorDetails.Data.hasValidTranslation(transFandom) && repo != null) {
                        String prompt = cardConfig.resolveWorkInfoCachePrompt(applicableTerms, origName);
                        transFandom = repo.getTranslation(origName, TranslationConstants.GLOBAL_WORK_ID, cardConfig.targetLang, prompt);
                    }
                }
                boolean hasTrans = !isOnlyOriginal && Ao3AuthorDetails.Data.hasValidTranslation(transFandom);
                String displayName = !hasTrans
                        ? origName
                        : (isBilingual ? (origName + " " + transFandom) : transFandom);

                TextView tvFandom = new TextView(this);
                Ao3WorkAdapter.applyCardTextStyle(tvFandom, tagSizeSp, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
                tvFandom.setIncludeFontPadding(false);
                tvFandom.setLineSpacing(0f, 1.44f);
                tvFandom.setPadding(0, 0, 0, padBottomPx);
                tvFandom.setMovementMethod(null);
                tvFandom.setClickable(false);
                tvFandom.setLongClickable(false);
                tvFandom.setFocusable(false);

                boolean isSelected = !isSeriesMode && activeFandom != null
                        && activeFandom.getName().equalsIgnoreCase(origName);
                int nameColor = isSelected ? palette.accent : palette.primaryText;
                int lineUnderlineColor = isSelected ? palette.accent : underlineColor;

                SpannableStringBuilder ssb = new SpannableStringBuilder();
                int nameStart = 0;
                ssb.append(displayName);
                int nameEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(nameColor), nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                DottedUnderlineSpan dottedSpan = new DottedUnderlineSpan(
                        tvFandom, lineUnderlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx);
                dottedSpan.setClickable(true);
                dottedSpan.setLongClickable(false);
                dottedSpan.setOnClickActionListener((widget, span) -> selectAuthorFandom(fandom));
                ssb.setSpan(dottedSpan, nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int countStart = ssb.length();
                ssb.append(" (").append(String.valueOf(fandom.getCount())).append(")");
                ssb.setSpan(new ForegroundColorSpan(palette.textSecondary), countStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                tvFandom.setText(ssb);
                tvFandom.setOnTouchListener(LinkTouchListener.getInstance());

                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.leftMargin = indentPx;
                rowLp.bottomMargin = Math.round(2.0f * density);
                layoutAuthorTagsContainer.addView(tvFandom, rowLp);
            }
        }

        // Series 行（在 Fandoms 下方间隔一定距离后显示）
        TextView tvSeriesRow = new TextView(this);
        Ao3WorkAdapter.applyCardTextStyle(tvSeriesRow, tagSizeSp, Typeface.NORMAL, cardConfig, resolvedFont, 0.0f);
        tvSeriesRow.setIncludeFontPadding(false);
        tvSeriesRow.setLineSpacing(0f, 1.44f);
        tvSeriesRow.setPadding(0, 0, 0, padBottomPx);
        tvSeriesRow.setMovementMethod(null);
        tvSeriesRow.setClickable(false);
        tvSeriesRow.setLongClickable(false);
        tvSeriesRow.setFocusable(false);

        SpannableStringBuilder seriesSb = new SpannableStringBuilder();
        seriesSb.append(getString(R.string.ao3_author_series_label)).append(" ");
        int labelEnd = seriesSb.length();
        seriesSb.setSpan(new StyleSpan(Typeface.BOLD), 0, labelEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        seriesSb.setSpan(new ForegroundColorSpan(palette.primaryText), 0, labelEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        int seriesCount = details.getSeriesCount();
        if (seriesCount > 0) {
            int linkStart = seriesSb.length();
            seriesSb.append(getString(R.string.ao3_author_series_count_clickable, seriesCount));
            int linkEnd = seriesSb.length();
            seriesSb.setSpan(new ForegroundColorSpan(palette.accent), linkStart, linkEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            SolidUnderlineSpan solidSpan = new SolidUnderlineSpan(tvSeriesRow, palette.accent, strokeWidthPx, underlineOffsetPx);
            solidSpan.setClickable(true);
            solidSpan.setLongClickable(false);
            solidSpan.setOnClickActionListener((widget, span) -> openAuthorSeriesList());
            seriesSb.setSpan(solidSpan, linkStart, linkEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvSeriesRow.setOnTouchListener(LinkTouchListener.getInstance());
        } else {
            int zeroStart = seriesSb.length();
            seriesSb.append(getString(R.string.ao3_author_series_count_zero));
            seriesSb.setSpan(new ForegroundColorSpan(palette.textSecondary), zeroStart, seriesSb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvSeriesRow.setOnTouchListener(null);
        }
        tvSeriesRow.setText(seriesSb);

        LinearLayout.LayoutParams seriesLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (!fandoms.isEmpty()) {
            seriesLp.topMargin = (int) (0.75f * tagSizePx);
        }
        layoutAuthorTagsContainer.addView(tvSeriesRow, seriesLp);
    }

    private void bindSectionBar(@NonNull Ao3AuthorDetails details,
                                @NonNull ThemePalette palette,
                                @NonNull Ao3CardRenderConfig cardConfig) {
        boolean translateMeta = isTranslationEnabled && "TRANSLATION".equalsIgnoreCase(cardConfig.seriesMetaPresentation);
        if (tvWorksTitle != null) {
            if (isSeriesMode) {
                tvWorksTitle.setText(translateMeta ? getString(R.string.ao3_author_header_series) : "Series");
            } else if (activeFandom != null) {
                tvWorksTitle.setText(activeFandom.getName());
            } else {
                tvWorksTitle.setText(translateMeta ? getString(R.string.ao3_author_header_works) : "Works");
            }
            tvWorksTitle.setTextColor(palette.textSecondary);
        }
        if (tvWorksAction != null) {
            if (isSeriesMode || activeFandom != null) {
                float density = getResources().getDisplayMetrics().density;
                tvWorksAction.setVisibility(View.VISIBLE);
                tvWorksAction.setTextColor(palette.accent);
                GradientDrawable actionBg = new GradientDrawable();
                actionBg.setColor(ColorUtils.setAlphaComponent(palette.accent, 0x1A));
                actionBg.setCornerRadius(10 * density);
                tvWorksAction.setBackground(actionBg);
            } else {
                tvWorksAction.setVisibility(View.GONE);
            }
        }
        if (tvWorksCount != null) {
            int count = totalItemsCount > 0 ? totalItemsCount
                    : (isSeriesMode ? details.getSeriesCount() : details.getWorksCount());
            if (isSeriesMode) {
                tvWorksCount.setText(getString(R.string.ao3_author_series_list_count, count));
            } else if (translateMeta) {
                tvWorksCount.setText(getResources().getQuantityString(R.plurals.ao3_series_works_count, count, count));
            } else {
                tvWorksCount.setText(count + (count == 1 ? " work" : " works"));
            }
            tvWorksCount.setTextColor(palette.accent);
        }
    }

    private void applyHeaderCardSurfaces(@NonNull ThemePalette palette,
                                         @NonNull Ao3CardRenderConfig cardConfig) {
        float density = getResources().getDisplayMetrics().density;
        if (cardAuthorInfo != null) {
            Ao3WorkAdapter.applyCardSurface(cardAuthorInfo, layoutAuthorCardInner, layoutAuthorCardContent, palette, density, cardConfig);
        }
        if (cardAuthorTags != null) {
            Ao3WorkAdapter.applyCardSurface(cardAuthorTags, layoutAuthorTagsInner, layoutAuthorTagsContent, palette, density, cardConfig);
        }
    }

    private void bindItems(@NonNull List<Ao3WorkItem> items) {
        if (!isSeriesMode) {
            ShelfManager.getInstance(this).syncWorksInShelfStatus(items);
        }
        workAdapter.setHeaderView(headerView);
        workAdapter.setWorks(items);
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
                currentPage, totalPages, totalItemsCount
        );
        tvPaginationSummary.setText(summaryText);

        btnPagePrev.setEnabled(currentPage > 1);
        btnPageNext.setEnabled(currentPage < totalPages);

        stylePageButton(btnPagePrev, false, palette, density);
        stylePageButton(btnPageNext, false, palette, density);

        layoutPageNumbers.removeAllViews();
        int startPage = Math.max(1, currentPage - 2);
        int endPage = Math.min(totalPages, startPage + 3);
        if (endPage - startPage < 3 && startPage > 1) {
            startPage = Math.max(1, endPage - 3);
        }

        for (int p = startPage; p <= endPage; p++) {
            TextView btnNum = createPageNumberButton(p, p == currentPage, palette, density);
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
        btn.setOnClickListener(v -> loadAuthorData(pageNum));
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
        if (settingManager == null || isDestroyed() || isFinishing()) return;
        settingsChangeListener.onSettingsChanged(
                SettingContext.workInfo(),
                Collections.singleton(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT)
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        isAuthorResumed = true;
        syncInShelfStatus();
        if (settingManager != null) {
            boolean storedTrans = Boolean.TRUE.equals(settingManager.get(SettingKey.AO3_TRANSLATION_ENABLED));
            long currentRev = settingManager.getRevision(SettingContext.workInfo());
            if (currentRev != lastWorkInfoTransRevision) {
                lastWorkInfoTransRevision = currentRev;
                String currentFp = TranslationUtils.buildWorkInfoTranslationFingerprint(settingManager);
                if (!currentFp.equals(lastWorkInfoTransFingerprint)) {
                    lastWorkInfoTransFingerprint = currentFp;
                    TranslationCoordinator.getInstance().stopScopeTasks(SettingContext.workInfo());
                    if (translationController != null) {
                        translationController.resetLoadedWorkTranslations(false);
                    }
                }
            }
            if (storedTrans != isTranslationEnabled) {
                applyTranslationEnabledState(storedTrans);
            } else {
                enqueueAuthorFandomsIfNeeded();
                enqueueAuthorProfileBioIfNeeded();
                if (authorDetails != null) {
                    bindAuthorDetails(authorDetails);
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
        isAuthorResumed = false;
    }

    private void enqueueAuthorFandomsIfNeeded() {
        if (!isAuthorResumed || !isTranslationEnabled || authorDetails == null || authorDetails.getFandoms().isEmpty()) {
            return;
        }
        Ao3CardRenderConfig cardConfig = Ao3CardRenderConfig.get(settingManager);
        if (!cardConfig.fandomTranslationEnabled) {
            return;
        }
        if (authorDetails.isFullyTranslated(SettingContext.workInfo()) || authorDetails.isTranslating()) {
            return;
        }
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.setSettingContext(SettingContext.workInfo());
        coordinator.enqueue(authorDetails);
    }

    private void enqueueAuthorProfileBioIfNeeded() {
        if (!isAuthorResumed || !isTranslationEnabled || !isProfileExpanded || cachedProfile == null) {
            return;
        }
        if (cachedProfile.getOriginalData().getBioSegments().isEmpty()) {
            return;
        }
        Ao3CardRenderConfig cardConfig = Ao3CardRenderConfig.get(settingManager);
        if (!cardConfig.seriesDescTranslationEnabled) {
            return;
        }
        if (cachedProfile.isFullyTranslated(SettingContext.workInfo()) || cachedProfile.isTranslating()) {
            return;
        }
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.setSettingContext(SettingContext.workInfo());
        coordinator.enqueue(cachedProfile);
    }

    private void resetAuthorDetailsTranslation() {
        if (baseAuthorDetails != null) {
            baseAuthorDetails.clearTranslation();
        }
        if (authorDetails != null && authorDetails != baseAuthorDetails) {
            authorDetails.clearTranslation();
        }
        if (cachedProfile != null) {
            cachedProfile.clearTranslation();
        }
    }

    private void handleTranslationCacheCleared() {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            resetAuthorDetailsTranslation();
            if (authorDetails != null) {
                bindAuthorDetails(authorDetails);
                enqueueAuthorFandomsIfNeeded();
            }
            if (cachedProfile != null) {
                bindAuthorProfileStateOnly();
                enqueueAuthorProfileBioIfNeeded();
            }
        });
    }

    private void syncInShelfStatus() {
        if (workAdapter == null || isSeriesMode) return;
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
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);

        View rootView = findViewById(R.id.layout_author_root);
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

        Ao3CardRenderConfig cardConfig = Ao3CardRenderConfig.get(settingManager);
        this.cachedCardConfig = cardConfig;
        applyHeaderCardSurfaces(palette, cardConfig);
        if (authorDetails != null) {
            bindAuthorDetails(authorDetails);
        } else {
            if (tvAuthorName != null) tvAuthorName.setTextColor(palette.primaryText);
            if (tvWorksTitle != null) tvWorksTitle.setTextColor(palette.textSecondary);
            if (tvWorksCount != null) tvWorksCount.setTextColor(palette.accent);
        }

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

    @Override
    public void onAddShelfClick(Ao3WorkItem work, int position) {
        if (work == null || work.isSeriesCard()) return;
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
        if (work.isSeriesCard()) {
            onSeriesClick(new Ao3SeriesInfo(work.getId(), work.getTitle(), 1));
            return;
        }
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
        if (work.isSeriesCard()) {
            onSeriesClick(new Ao3SeriesInfo(work.getId(), work.getTitle(), 1));
            return;
        }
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
        String clickedPath = work.getAuthorPath() != null ? work.getAuthorPath().trim() : "";
        String clickedAuthor = work.getAuthor() != null ? work.getAuthor().trim() : "";
        if ((!authorPath.isEmpty() && authorPath.equals(clickedPath))
                || (authorPath.isEmpty() && !authorName.isEmpty() && authorName.equalsIgnoreCase(clickedAuthor))) {
            rvWorks.smoothScrollToPosition(0);
            return;
        }
        Ao3CardActionHelper.openAuthorWorks(this, work);
    }

    @Override
    public void onSeriesClick(@NonNull Ao3SeriesInfo seriesInfo) {
        if (seriesInfo.getSeriesId() == null || seriesInfo.getSeriesId().trim().isEmpty()) return;
        Intent intent = new Intent(this, Ao3SeriesActivity.class);
        intent.putExtra(Ao3SeriesActivity.EXTRA_SERIES_ID, seriesInfo.getSeriesId().trim());
        intent.putExtra(Ao3SeriesActivity.EXTRA_SERIES_TITLE, seriesInfo.getSeriesTitle());
        startActivity(intent);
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
        if (translationController != null) {
            translationController.checkAndEnqueueVisibleWorks();
        }
    }
}
