package io.github.lecret4.zreader.ao3.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.EnumSet;
import java.util.Set;

import io.github.lecret4.zreader.ao3.ui.Ao3CardShadowDrawable;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.font.FontOption;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.translation.glossary.GlossaryCacheHelper;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;

/**
 * AO3 卡片与系列页渲染所需的派生配置快照。
 * <p>
 * 基于 {@link SettingContext#workInfo()} 的 {@code revision} 按需构建并缓存，
 * 避免 RecyclerView 每次 {@code onBindViewHolder} 时对 {@link SettingManager} 发起几十次重复读取。
 */
public final class Ao3CardRenderConfig {

    private static final EnumSet<SettingKey> WORK_INFO_TRANSLATION_KEYS = EnumSet.of(
            SettingKey.TRANSLATION_METHOD,
            SettingKey.MACHINE_TRANSLATION_SERVICE,
            SettingKey.AI_CONFIG,
            SettingKey.TRANS_SOURCE_LANG,
            SettingKey.TRANS_TARGET_LANG,
            SettingKey.TRANS_PROMPT,
            SettingKey.TRANS_PROMPT_BATCH_APPEND,
            SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND,
            SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE,
            SettingKey.TRANS_GLOSSARY_INJECT_PROMPT,
            SettingKey.TRANS_RATE_LIMIT,
            SettingKey.TRANS_AO3_OFFSCREEN,
            SettingKey.TRANS_AO3_WORK_BATCH_SIZE,
            SettingKey.TRANS_GOOGLE_MODEL_PACK,
            SettingKey.AO3_CARD_TITLE_PRESENTATION,
            SettingKey.AO3_CARD_FANDOM_PRESENTATION,
            SettingKey.AO3_CARD_SUMMARY_PRESENTATION,
            SettingKey.AO3_CARD_SUMMARY_RETAIN_STYLES,
            SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION,
            SettingKey.AO3_CARD_STATS_PRESENTATION,
            SettingKey.AO3_CARD_SERIES_PRESENTATION,
            SettingKey.AO3_SERIES_TITLE_PRESENTATION,
            SettingKey.AO3_SERIES_DESC_PRESENTATION,
            SettingKey.AO3_SERIES_DESC_RETAIN_STYLES,
            SettingKey.AO3_SERIES_META_PRESENTATION
    );

    private static final EnumSet<SettingKey> CARD_DISPLAY_KEYS = EnumSet.of(
            SettingKey.AO3_TRANSLATION_ENABLED,
            SettingKey.TRANS_TARGET_LANG,
            SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE,
            SettingKey.TRANS_GLOSSARY_INJECT_PROMPT,
            SettingKey.AO3_CARD_QUADRANT_CENTER,
            SettingKey.AO3_CARD_QUADRANT_HIDE,
            SettingKey.AO3_CARD_TITLE_PRESENTATION,
            SettingKey.AO3_CARD_TITLE_CLICK_ACTION,
            SettingKey.AO3_CARD_TITLE_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_TITLE_SIZE_OFFSET,
            SettingKey.AO3_CARD_AUTHOR_SIZE_OFFSET,
            SettingKey.AO3_CARD_AUTHOR_HIDE_BY,
            SettingKey.AO3_CARD_AUTHOR_SHOW_RESTRICTED,
            SettingKey.AO3_CARD_AUTHOR_CLICK_ACTION,
            SettingKey.AO3_CARD_AUTHOR_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_DATE_FORMAT,
            SettingKey.AO3_CARD_DATE_SIZE_OFFSET,
            SettingKey.AO3_CARD_DATE_HIDE,
            SettingKey.AO3_CARD_FANDOM_PRESENTATION,
            SettingKey.AO3_CARD_FANDOM_CLICK_ACTION,
            SettingKey.AO3_CARD_FANDOM_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_FANDOM_SIZE_OFFSET,
            SettingKey.AO3_CARD_TAGS_SIZE_OFFSET,
            SettingKey.AO3_CARD_TAGS_CLICK_ACTION,
            SettingKey.AO3_CARD_TAGS_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_WARNING_BOLD,
            SettingKey.AO3_CARD_TAGS_WARNING_HIDE,
            SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION,
            SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION,
            SettingKey.AO3_CARD_SUMMARY_PRESENTATION,
            SettingKey.AO3_CARD_SUMMARY_CLICK_ACTION,
            SettingKey.AO3_CARD_SUMMARY_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_SUMMARY_RETAIN_STYLES,
            SettingKey.AO3_CARD_SUMMARY_SIZE_OFFSET,
            SettingKey.AO3_CARD_SUMMARY_LETTER_SPACING,
            SettingKey.AO3_CARD_SUMMARY_LINE_SPACING,
            SettingKey.AO3_CARD_SUMMARY_PARAGRAPH_SPACING,
            SettingKey.AO3_CARD_SUMMARY_ORIG_TRANS_SPACING,
            SettingKey.AO3_CARD_FONT_FAMILY,
            SettingKey.AO3_CARD_FONT_SIZE,
            SettingKey.AO3_CARD_FONT_WEIGHT,
            SettingKey.AO3_CARD_LETTER_SPACING,
            SettingKey.AO3_CARD_BG_IMAGE,
            SettingKey.AO3_CARD_OPACITY,
            SettingKey.AO3_CARD_HIDE_BORDER,
            SettingKey.AO3_CARD_BORDER_OPACITY,
            SettingKey.AO3_CARD_HORIZONTAL_MARGIN,
            SettingKey.AO3_CARD_VERTICAL_SPACING,
            SettingKey.AO3_CARD_ACTIONS_SIZE_OFFSET,
            SettingKey.AO3_CARD_ACTIONS_OPACITY,
            SettingKey.AO3_CARD_ACTIONS_LEFT_CLICK_ACTION,
            SettingKey.AO3_CARD_ACTIONS_LEFT_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_ACTIONS_RIGHT_CLICK_ACTION,
            SettingKey.AO3_CARD_ACTIONS_RIGHT_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_ACTIONS_LINK_TARGET,
            SettingKey.AO3_CARD_ACTIONS_BROWSER_PACKAGE,
            SettingKey.AO3_CARD_OFFICIAL_LINK_TEMPLATE,
            SettingKey.AO3_CARD_STATS_PRESENTATION,
            SettingKey.AO3_CARD_STATS_SIZE_OFFSET,
            SettingKey.AO3_CARD_STATS_HIDE,
            SettingKey.AO3_CARD_SERIES_PRESENTATION,
            SettingKey.AO3_CARD_SERIES_CLICK_ACTION,
            SettingKey.AO3_CARD_SERIES_LONG_PRESS_ACTION,
            SettingKey.AO3_CARD_SERIES_SIZE_OFFSET,
            SettingKey.AO3_CARD_SERIES_HIDE
    );

    private static final EnumSet<SettingKey> SERIES_ONLY_DISPLAY_KEYS = EnumSet.of(
            SettingKey.AO3_SERIES_TITLE_PRESENTATION,
            SettingKey.AO3_SERIES_DESC_PRESENTATION,
            SettingKey.AO3_SERIES_DESC_RETAIN_STYLES,
            SettingKey.AO3_SERIES_META_PRESENTATION
    );

    public final long workInfoRevision;
    public final boolean translationEnabled;
    @NonNull public final String targetLang;

    // 卡片通用文字样式
    @NonNull public final String cardFontId;
    public final float cardFontSize;
    public final float cardFontWeight;
    public final float cardLetterSpacing;

    // 卡片日期与统计栏
    public final boolean hideDate;
    @NonNull public final String dateFormat;
    public final float dateSizeOffset;
    public final float dateSize;
    public final boolean hideStats;
    @NonNull public final String statsPresentation;
    public final float statsSizeOffset;
    public final float statsSize;

    // 卡片标题
    public final float titleSizeOffset;
    public final float titleSize;
    @NonNull public final String titlePresentation;
    @NonNull public final String titleClickAction;
    @NonNull public final String titleLongPressAction;
    public final boolean titleTranslationEnabled;

    // 卡片作者
    public final float authorSizeOffset;
    public final float authorSize;
    public final boolean authorHideBy;
    public final boolean authorShowRestricted;
    @NonNull public final String authorClickAction;
    @NonNull public final String authorLongPressAction;

    // 卡片四象限
    public final boolean hideQuadrant;
    public final boolean centerQuadrant;

    // 卡片同人圈
    public final float fandomSizeOffset;
    public final float fandomSize;
    @NonNull public final String fandomPresentation;
    @NonNull public final String fandomClickAction;
    @NonNull public final String fandomLongPressAction;
    public final boolean fandomTranslationEnabled;

    // 卡片标签流
    public final float tagsSizeOffset;
    public final float tagsSize;
    @NonNull public final String tagsClickAction;
    @NonNull public final String tagsLongPressAction;
    public final boolean warningHide;
    public final boolean warningBold;
    @NonNull public final String warningPresentation;
    @NonNull public final String relationshipPresentation;
    @NonNull public final String characterPresentation;
    @NonNull public final String freeformPresentation;
    public final boolean warningTranslationEnabled;
    public final boolean relationshipTranslationEnabled;
    public final boolean characterTranslationEnabled;
    public final boolean freeformTranslationEnabled;

    // 卡片简介
    public final float summarySizeOffset;
    public final float summarySize;
    public final float summaryLetterSpacing;
    public final float summaryLineSpacingDp;
    public final float summaryParaSpacingDp;
    public final float summaryOrigTransSpacingDp;
    @NonNull public final String cardBgImage;
    public final int cardBgOpacity;
    public final boolean hideBorder;
    public final int borderOpacity;
    public final int horizontalMarginDp;
    public final int verticalSpacingDp;
    public final float actionsSizeOffset;
    public final float actionsSize;
    public final int actionsBgOpacity;
    @NonNull public final String actionsLeftClickAction;
    @NonNull public final String actionsLeftLongPressAction;
    @NonNull public final String actionsRightClickAction;
    @NonNull public final String actionsRightLongPressAction;
    @NonNull public final String actionsLinkTarget;
    @NonNull public final String actionsBrowserPackage;
    @NonNull public final String summaryPresentation;
    @NonNull public final String summaryClickAction;
    @NonNull public final String summaryLongPressAction;
    public final int summaryRetainedMask;
    public final boolean summaryTranslationEnabled;

    // 卡片所属系列
    public final boolean hideSeries;
    @NonNull public final String seriesPresentation;
    @NonNull public final String seriesClickAction;
    @NonNull public final String seriesLongPressAction;
    public final float seriesSizeOffset;
    public final float seriesSize;
    public final boolean seriesTranslationEnabled;

    // 系列详情页
    @NonNull public final String seriesTitlePresentation;
    @NonNull public final String seriesDescPresentation;
    @NonNull public final String seriesMetaPresentation;
    public final int seriesDescRetainedMask;
    public final boolean seriesTitleTranslationEnabled;
    public final boolean seriesDescTranslationEnabled;

    // 聚合判断
    public final boolean anyWorkPartTranslationEnabled;

    // 作品信息缓存提示词参数（循环外一次性预解析）
    @Nullable public final Object workInfoTranslationMethod;
    @Nullable public final String workInfoBasePrompt;
    @NonNull public final String workInfoGlossaryModeTag;

    private static volatile Ao3CardRenderConfig cachedConfig;
    private static volatile SettingManager cachedSettingsManager;

    private Ao3CardRenderConfig(@Nullable SettingManager sm, long revision) {
        this.workInfoRevision = revision;
        SettingContext workInfoCtx = SettingContext.workInfo();

        this.translationEnabled = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_TRANSLATION_ENABLED));
        this.targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, workInfoCtx);

        String cf = sm != null ? sm.get(SettingKey.AO3_CARD_FONT_FAMILY, String.class, FontOption.ID_SYSTEM) : FontOption.ID_SYSTEM;
        this.cardFontId = (cf != null && !cf.trim().isEmpty()) ? cf : FontOption.ID_SYSTEM;
        Float rawFontSize = sm != null ? sm.get(SettingKey.AO3_CARD_FONT_SIZE, Float.class, 12.5f) : 12.5f;
        this.cardFontSize = (rawFontSize != null && Float.isFinite(rawFontSize)) ? Math.max(1.0f, rawFontSize) : 12.5f;
        Float rawFontWeight = sm != null ? sm.get(SettingKey.AO3_CARD_FONT_WEIGHT, Float.class, CustomFontManager.FONT_WEIGHT_DEFAULT) : CustomFontManager.FONT_WEIGHT_DEFAULT;
        this.cardFontWeight = rawFontWeight != null
                ? CustomFontManager.clampFontWeight(rawFontWeight)
                : CustomFontManager.FONT_WEIGHT_DEFAULT;
        Float rawLetterSpacing = sm != null ? sm.get(SettingKey.AO3_CARD_LETTER_SPACING, Float.class, 0.0f) : 0.0f;
        this.cardLetterSpacing = (rawLetterSpacing != null && Float.isFinite(rawLetterSpacing)) ? Math.max(0.0f, rawLetterSpacing) : 0.0f;

        this.hideDate = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_DATE_HIDE, Boolean.class, false));
        String df = sm != null ? sm.get(SettingKey.AO3_CARD_DATE_FORMAT, String.class, "DEFAULT") : "DEFAULT";
        this.dateFormat = df != null ? df : "DEFAULT";
        this.dateSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_DATE_SIZE_OFFSET, -0.5f);
        this.dateSize = Math.max(1.0f, this.cardFontSize + this.dateSizeOffset);

        this.hideStats = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_STATS_HIDE, Boolean.class, false));
        String sp = sm != null ? sm.get(SettingKey.AO3_CARD_STATS_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.statsPresentation = sp != null ? sp : "ORIGINAL";
        this.statsSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_STATS_SIZE_OFFSET, 0.0f);
        this.statsSize = Math.max(1.0f, this.cardFontSize + this.statsSizeOffset);

        this.titleSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_TITLE_SIZE_OFFSET, 3.0f);
        this.titleSize = Math.max(1.0f, this.cardFontSize + this.titleSizeOffset);
        String tp = sm != null ? sm.get(SettingKey.AO3_CARD_TITLE_PRESENTATION, String.class, "BILINGUAL") : "BILINGUAL";
        this.titlePresentation = tp != null ? tp : "BILINGUAL";
        this.titleClickAction = resolveAction(sm, SettingKey.AO3_CARD_TITLE_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.titleLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_TITLE_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.titleTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.titlePresentation);

        this.authorSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_AUTHOR_SIZE_OFFSET, 0.0f);
        this.authorSize = Math.max(1.0f, this.cardFontSize + this.authorSizeOffset);
        this.authorHideBy = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_AUTHOR_HIDE_BY, Boolean.class, false));
        this.authorShowRestricted = sm == null || !Boolean.FALSE.equals(sm.get(SettingKey.AO3_CARD_AUTHOR_SHOW_RESTRICTED, Boolean.class, true));
        this.authorClickAction = resolveAction(sm, SettingKey.AO3_CARD_AUTHOR_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_VIEW_AUTHOR_WORKS);
        this.authorLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_AUTHOR_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);

        this.hideQuadrant = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_QUADRANT_HIDE, Boolean.class, false));
        this.centerQuadrant = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_QUADRANT_CENTER, Boolean.class, false));

        this.fandomSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_FANDOM_SIZE_OFFSET, 0.0f);
        this.fandomSize = Math.max(1.0f, this.cardFontSize + this.fandomSizeOffset);
        String fp = sm != null ? sm.get(SettingKey.AO3_CARD_FANDOM_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.fandomPresentation = fp != null ? fp : "ORIGINAL";
        this.fandomClickAction = resolveAction(sm, SettingKey.AO3_CARD_FANDOM_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_FILTER_OVERRIDE_SEARCH);
        this.fandomLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_FANDOM_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.fandomTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.fandomPresentation);

        this.tagsSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_TAGS_SIZE_OFFSET, 0.0f);
        this.tagsSize = Math.max(1.0f, this.cardFontSize + this.tagsSizeOffset);
        this.tagsClickAction = resolveAction(sm, SettingKey.AO3_CARD_TAGS_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_FILTER_OVERRIDE_SEARCH);
        this.tagsLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_TAGS_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.warningHide = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_TAGS_WARNING_HIDE, Boolean.class, false));
        this.warningBold = sm == null || Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_TAGS_WARNING_BOLD, Boolean.class, true));

        String wp = sm != null ? sm.get(SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.warningPresentation = wp != null ? wp : "ORIGINAL";
        String rp = sm != null ? sm.get(SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.relationshipPresentation = rp != null ? rp : "ORIGINAL";
        String cp = sm != null ? sm.get(SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.characterPresentation = cp != null ? cp : "ORIGINAL";
        String frp = sm != null ? sm.get(SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.freeformPresentation = frp != null ? frp : "ORIGINAL";

        this.warningTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.warningPresentation);
        this.relationshipTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.relationshipPresentation);
        this.characterTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.characterPresentation);
        this.freeformTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.freeformPresentation);

        this.summarySizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_SUMMARY_SIZE_OFFSET, 0.5f);
        this.summarySize = Math.max(1.0f, this.cardFontSize + this.summarySizeOffset);
        this.summaryLetterSpacing = sm != null ? sm.get(SettingKey.AO3_CARD_SUMMARY_LETTER_SPACING, Float.class, 0.0f) : 0.0f;
        this.summaryLineSpacingDp = sm != null ? sm.get(SettingKey.AO3_CARD_SUMMARY_LINE_SPACING, Float.class, 3.0f) : 3.0f;
        this.summaryParaSpacingDp = sm != null ? sm.get(SettingKey.AO3_CARD_SUMMARY_PARAGRAPH_SPACING, Float.class, 6.0f) : 6.0f;
        this.summaryOrigTransSpacingDp = sm != null ? sm.get(SettingKey.AO3_CARD_SUMMARY_ORIG_TRANS_SPACING, Float.class, 4.0f) : 4.0f;
        String bgImg = sm != null ? sm.get(SettingKey.AO3_CARD_BG_IMAGE, String.class, "") : "";
        this.cardBgImage = bgImg != null ? bgImg.trim() : "";
        Integer op = sm != null ? sm.get(SettingKey.AO3_CARD_OPACITY, Integer.class, 100) : 100;
        this.cardBgOpacity = op != null ? Math.max(0, Math.min(100, op)) : 100;
        this.hideBorder = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_HIDE_BORDER, Boolean.class, false));
        Integer bOp = sm != null ? sm.get(SettingKey.AO3_CARD_BORDER_OPACITY, Integer.class, 100) : 100;
        this.borderOpacity = bOp != null ? Math.max(0, Math.min(100, bOp)) : 100;
        Integer hMargin = sm != null ? sm.get(SettingKey.AO3_CARD_HORIZONTAL_MARGIN, Integer.class, 14) : 14;
        this.horizontalMarginDp = hMargin != null ? Math.max(0, Math.min(100000, hMargin)) : 14;
        Integer vSpace = sm != null ? sm.get(SettingKey.AO3_CARD_VERTICAL_SPACING, Integer.class, 12) : 12;
        this.verticalSpacingDp = vSpace != null ? Math.max(0, Math.min(100000, vSpace)) : 12;
        this.actionsSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_ACTIONS_SIZE_OFFSET, 1.0f);
        this.actionsSize = Math.max(1.0f, this.cardFontSize + this.actionsSizeOffset);
        Integer actOp = sm != null ? sm.get(SettingKey.AO3_CARD_ACTIONS_OPACITY, Integer.class, 100) : 100;
        this.actionsBgOpacity = actOp != null ? Math.max(0, Math.min(100, actOp)) : 100;
        this.actionsLeftClickAction = resolveAction(sm, SettingKey.AO3_CARD_ACTIONS_LEFT_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_ADD_TO_SHELF);
        this.actionsLeftLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_ACTIONS_LEFT_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.actionsRightClickAction = resolveAction(sm, SettingKey.AO3_CARD_ACTIONS_RIGHT_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_READ_NOW);
        this.actionsRightLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_ACTIONS_RIGHT_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.actionsLinkTarget = resolveAction(sm, SettingKey.AO3_CARD_ACTIONS_LINK_TARGET, SettingDefinitions.AO3_LINK_TARGET_INTERNAL_WEBVIEW);
        String rawBrowserPkg = sm != null ? sm.get(SettingKey.AO3_CARD_ACTIONS_BROWSER_PACKAGE, String.class, "") : "";
        this.actionsBrowserPackage = rawBrowserPkg != null ? rawBrowserPkg.trim() : "";
        String sump = sm != null ? sm.get(SettingKey.AO3_CARD_SUMMARY_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        this.summaryPresentation = sump != null ? sump : "ORIGINAL";
        this.summaryClickAction = resolveAction(sm, SettingKey.AO3_CARD_SUMMARY_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.summaryLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_SUMMARY_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.summaryRetainedMask = SimpleStyleCodec.resolveCardSummaryRetainedMask(sm);
        this.summaryTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.summaryPresentation);

        this.hideSeries = sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_SERIES_HIDE, Boolean.class, false));
        String serp = sm != null ? sm.get(SettingKey.AO3_CARD_SERIES_PRESENTATION, String.class, "TRANSLATION") : "TRANSLATION";
        this.seriesPresentation = serp != null ? serp : "TRANSLATION";
        this.seriesClickAction = resolveAction(sm, SettingKey.AO3_CARD_SERIES_CLICK_ACTION, SettingDefinitions.AO3_CARD_ACTION_VIEW_SERIES);
        this.seriesLongPressAction = resolveAction(sm, SettingKey.AO3_CARD_SERIES_LONG_PRESS_ACTION, SettingDefinitions.AO3_CARD_ACTION_NONE);
        this.seriesSizeOffset = resolveOffset(sm, SettingKey.AO3_CARD_SERIES_SIZE_OFFSET, 0.0f);
        this.seriesSize = Math.max(1.0f, this.cardFontSize + this.seriesSizeOffset);
        this.seriesTranslationEnabled = "TRANSLATION".equalsIgnoreCase(this.seriesPresentation)
                || "BILINGUAL".equalsIgnoreCase(this.seriesPresentation);

        String stp = sm != null ? sm.get(SettingKey.AO3_SERIES_TITLE_PRESENTATION, String.class, "TRANSLATION") : "TRANSLATION";
        this.seriesTitlePresentation = stp != null ? stp : "TRANSLATION";
        String sdp = sm != null ? sm.get(SettingKey.AO3_SERIES_DESC_PRESENTATION, String.class, "TRANSLATION") : "TRANSLATION";
        this.seriesDescPresentation = sdp != null ? sdp : "TRANSLATION";
        String smp = sm != null ? sm.get(SettingKey.AO3_SERIES_META_PRESENTATION, String.class, "TRANSLATION") : "TRANSLATION";
        this.seriesMetaPresentation = smp != null ? smp : "TRANSLATION";
        this.seriesDescRetainedMask = SimpleStyleCodec.resolveSeriesDescRetainedMask(sm);
        this.seriesTitleTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.seriesTitlePresentation);
        this.seriesDescTranslationEnabled = sm == null || !"ORIGINAL".equalsIgnoreCase(this.seriesDescPresentation);

        this.anyWorkPartTranslationEnabled = this.titleTranslationEnabled
                || this.fandomTranslationEnabled
                || this.summaryTranslationEnabled
                || this.warningTranslationEnabled
                || this.relationshipTranslationEnabled
                || this.characterTranslationEnabled
                || this.freeformTranslationEnabled;

        this.workInfoTranslationMethod = (sm != null) ? sm.get(SettingKey.TRANSLATION_METHOD, workInfoCtx) : 0;
        Language langEnum = Language.from(this.targetLang);
        this.workInfoBasePrompt = (sm != null && SettingDefinitions.isAiTranslation(this.workInfoTranslationMethod))
                ? TranslationUtils.resolvePrompt(sm, workInfoCtx, langEnum)
                : null;
        this.workInfoGlossaryModeTag = GlossaryCacheHelper.resolveModeTag(sm, workInfoCtx, this.workInfoTranslationMethod);
    }

    private static float resolveOffset(@Nullable SettingManager sm, @NonNull SettingKey key, float defaultOffset) {
        if (sm == null) return defaultOffset;
        Float val = sm.get(key, Float.class, defaultOffset);
        return (val != null && Float.isFinite(val)) ? val : defaultOffset;
    }

    @NonNull
    private static String resolveAction(@Nullable SettingManager sm, @NonNull SettingKey key, @NonNull String defaultAction) {
        if (sm == null) return defaultAction;
        String val = sm.get(key, String.class, defaultAction);
        return (val != null && !val.trim().isEmpty()) ? val : defaultAction;
    }

    public static boolean isActionActive(@Nullable String action) {
        return action != null && !SettingDefinitions.AO3_CARD_ACTION_NONE.equalsIgnoreCase(action);
    }

    @NonNull
    public static String resolveActionsDisplayAction(@Nullable String clickAction, @Nullable String longPressAction) {
        if (isActionActive(clickAction)) {
            return clickAction;
        }
        if (isActionActive(longPressAction)) {
            return longPressAction;
        }
        return SettingDefinitions.AO3_CARD_ACTION_NONE;
    }

    public boolean hasLeftActionButton() {
        return isActionActive(actionsLeftClickAction) || isActionActive(actionsLeftLongPressAction);
    }

    public boolean hasRightActionButton() {
        return isActionActive(actionsRightClickAction) || isActionActive(actionsRightLongPressAction);
    }

    public boolean hasAnyActionButton() {
        return hasLeftActionButton() || hasRightActionButton();
    }

    public int getCardBgAlphaByte() {
        return Math.round(cardBgOpacity * 255.0f / 100.0f);
    }

    public int getActionsBgAlphaByte() {
        return Math.round(actionsBgOpacity * 255.0f / 100.0f);
    }

    public int resolveBorderColor(@NonNull ThemePalette palette) {
        int baseColor = palette.themeType == ThemeType.CUSTOM
                ? palette.divider
                : Ao3CardShadowDrawable.getCardStrokeColor(palette.primaryBg, palette.isDark);
        if (borderOpacity >= 100) {
            return baseColor;
        }
        if (borderOpacity <= 0) {
            return baseColor & 0x00FFFFFF;
        }
        int baseAlpha = (baseColor >>> 24) & 0xFF;
        int finalAlpha = Math.round(baseAlpha * borderOpacity / 100.0f);
        return (finalAlpha << 24) | (baseColor & 0x00FFFFFF);
    }

    @Nullable
    public String resolveWorkInfoCachePrompt(@Nullable List<GlossaryManager.ApplicableTerm> applicableTerms,
                                             @Nullable String sourceText) {
        return TranslationUtils.resolveEffectivePromptForCache(
                workInfoBasePrompt,
                applicableTerms,
                workInfoTranslationMethod,
                workInfoGlossaryModeTag,
                sourceText
        );
    }

    @NonNull
    public static Ao3CardRenderConfig get(@Nullable SettingManager sm) {
        if (sm == null) {
            return new Ao3CardRenderConfig(null, -1L);
        }
        long rev = sm.getRevision(SettingContext.workInfo());
        Ao3CardRenderConfig current = cachedConfig;
        if (current != null && cachedSettingsManager == sm && current.workInfoRevision == rev) {
            return current;
        }
        Ao3CardRenderConfig fresh = new Ao3CardRenderConfig(sm, rev);
        cachedSettingsManager = sm;
        cachedConfig = fresh;
        return fresh;
    }

    @NonNull
    public static Ao3CardRenderConfig from(@Nullable SettingManager sm) {
        long rev = sm != null ? sm.getRevision(SettingContext.workInfo()) : -1L;
        return new Ao3CardRenderConfig(sm, rev);
    }

    public boolean isValidFor(@Nullable SettingManager sm) {
        if (sm == null) {
            return workInfoRevision == -1L;
        }
        return workInfoRevision == sm.getRevision(SettingContext.workInfo());
    }

    @NonNull
    public static Ao3CardRenderConfig getOrRefresh(@Nullable SettingManager sm, @Nullable Ao3CardRenderConfig current) {
        if (current != null && current.isValidFor(sm)) {
            return current;
        }
        return from(sm);
    }

    public static boolean isWorkInfoTranslationKey(@Nullable SettingKey key) {
        return key != null && WORK_INFO_TRANSLATION_KEYS.contains(key);
    }

    public static boolean isCardDisplayKey(@Nullable SettingKey key) {
        return key != null && CARD_DISPLAY_KEYS.contains(key);
    }

    public static boolean hasTranslationSwitchOrWorkInfoConfigChange(@Nullable Set<SettingKey> changedKeys) {
        if (changedKeys == null || changedKeys.isEmpty()) return false;
        for (SettingKey key : changedKeys) {
            if (key == SettingKey.AO3_TRANSLATION_ENABLED || WORK_INFO_TRANSLATION_KEYS.contains(key)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasCardDisplayChange(@Nullable Set<SettingKey> changedKeys) {
        if (changedKeys == null || changedKeys.isEmpty()) return false;
        for (SettingKey key : changedKeys) {
            if (CARD_DISPLAY_KEYS.contains(key)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasSeriesOrCardDisplayChange(@Nullable Set<SettingKey> changedKeys) {
        if (changedKeys == null || changedKeys.isEmpty()) return false;
        for (SettingKey key : changedKeys) {
            if (CARD_DISPLAY_KEYS.contains(key) || SERIES_ONLY_DISPLAY_KEYS.contains(key)) {
                return true;
            }
        }
        return false;
    }
}
