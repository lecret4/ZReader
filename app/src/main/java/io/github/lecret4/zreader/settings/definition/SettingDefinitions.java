package io.github.lecret4.zreader.settings.definition;

import io.github.lecret4.zreader.settings.definition.template.AiConfigViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.Ao3WorkCardPreviewViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.Ao3WorkTranslationViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.AppCacheCardViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.AppCacheOverviewViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.DialogSelectViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.EffectPreviewViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.InputNumberViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.InputTextViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.LanguagePackViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.NoticeBoardViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.OptionGroupViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.OrphanWorksViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.PromptViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.SliderViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.SwitchViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.ThemePaletteViewTemplate;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.definition.template.ToggleGroupViewTemplate;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.settings.model.FontFamily;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.translation.protocol.XmlSlotProtocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 设置项元数据注册中心 (SettingDefinitions)
 * 集中管理所有设置项定义，支持按 Group 分类获取、按 key 凭据检索及动态注册拓展。
 */
public final class SettingDefinitions {

    private static final Map<SettingKey, SettingDefinition<?>> REGISTRY_BY_KEY = new EnumMap<>(SettingKey.class);
    private static final Map<ViewGroup, List<SettingDefinition<?>>> REGISTRY_BY_GROUP = new EnumMap<>(ViewGroup.class);

    // ==========================================
    // 1. 显示设置 (Group: EFFECT_PREVIEW & APPEARANCE_STYLE)
    // ==========================================

    public static final SettingDefinition<Void> PREVIEW_BOX = SettingDefinition.<Void>builder(SettingKey.PREVIEW_BOX)
            .group(ViewGroup.EFFECT_PREVIEW)
            .viewTemplate(new EffectPreviewViewTemplate())
            .valueType(Void.class)
            .defaultValue(null)
            .readerScopes()
            .build();

    public static final SettingDefinition<Float> FONT_SIZE = SettingDefinition.<Float>builder(SettingKey.FONT_SIZE)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_font_size_title, 12.0f, 32.0f, 1.0f, "A-", "A+", "sp"))
            .defaultValue(14.0f)
            .readerScopes()
            .build();

    public static final SettingDefinition<Float> LETTER_SPACING = SettingDefinition.<Float>builder(SettingKey.LETTER_SPACING)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_letter_spacing_title, 0.0f, 0.5f, 0.05f, "-", "+", "em"))
            .defaultValue(0.0f)
            .readerScopes()
            .build();

    public static final SettingDefinition<Float> LINE_SPACING = SettingDefinition.<Float>builder(SettingKey.LINE_SPACING)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_line_spacing_title, 1.0f, 3.5f, 0.1f, "-", "+", "x"))
            .defaultValue(1.5f)
            .readerScopes()
            .build();

    public static final SettingDefinition<Integer> PARAGRAPH_SPACING = SettingDefinition.<Integer>builder(SettingKey.PARAGRAPH_SPACING)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_paragraph_spacing_title, 0.0f, 60.0f, 4.0f, "-", "+", "dp"))
            .defaultValue(16)
            .readerScopes()
            .build();

    public static final SettingDefinition<Integer> SCREEN_HORIZONTAL_MARGIN = SettingDefinition.<Integer>builder(SettingKey.SCREEN_HORIZONTAL_MARGIN)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_screen_h_margin_title, 0.0f, 50.0f, 2.0f, "-", "+", "dp"))
            .defaultValue(22)
            .readerScopes()
            .build();

    public static final SettingDefinition<ThemeSetting> READER_THEME = SettingDefinition.<ThemeSetting>builder(SettingKey.READER_THEME)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new ThemePaletteViewTemplate(R.string.settings_reader_theme_title, R.string.settings_reader_theme_subtitle, false))
            .defaultValue(ThemeSetting.createDefaultReaderTheme())
            .readerScopes()
            .build();


    public static final SettingDefinition<FontFamily> FONT_FAMILY = SettingDefinition.<FontFamily>builder(SettingKey.FONT_FAMILY)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_font_family_title, Arrays.asList(R.string.font_family_system, R.string.font_family_sans, R.string.font_family_serif, R.string.font_family_kaiti), Arrays.asList(FontFamily.SYSTEM, FontFamily.SANS, FontFamily.SERIF, FontFamily.KAITI)))
            .defaultValue(FontFamily.SYSTEM)
            .readerScopes()
            .build();

    public static final SettingDefinition<PageAnimation> PAGE_ANIMATION = SettingDefinition.<PageAnimation>builder(SettingKey.PAGE_ANIMATION)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_page_animation_title, Arrays.asList(R.string.page_anim_scroll), Arrays.asList(PageAnimation.SCROLL), 3))
            .defaultValue(PageAnimation.SCROLL)
            .readerScopes()
            .build();

    public static final SettingDefinition<Integer> PARAGRAPH_INDENT = SettingDefinition.<Integer>builder(SettingKey.PARAGRAPH_INDENT)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_paragraph_indent_title, R.string.settings_paragraph_indent_subtitle, "0", R.string.settings_unit_spaces, 0, 100, InputNumberViewTemplate.UnderlinePosition.TOP))
            .defaultValue(0)
            .readerScopes()
            .build();

    public static final SettingDefinition<Integer> COMMENT_PREVIEW_MAX_CHARS = SettingDefinition.<Integer>builder(SettingKey.COMMENT_PREVIEW_MAX_CHARS)
            .group(ViewGroup.APPEARANCE_STYLE)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_comment_preview_max_chars_title, R.string.settings_comment_preview_max_chars_subtitle, "600", R.string.settings_unit_chars, 0, 5000, InputNumberViewTemplate.UnderlinePosition.TOP))
            .defaultValue(600)
            .readerScopes()
            .build();

    // ==========================================
    // 2. 翻译显示 (Group: AO3_WORK_NOTICE, AO3_WORK 及各部分专属子 Group)
    // ==========================================

    public static final SettingDefinition<Void> AO3_WORK_TRANSLATION_NOTICE = SettingDefinition.<Void>builder(SettingKey.AO3_WORK_TRANSLATION_NOTICE)
            .group(ViewGroup.AO3_WORK_NOTICE)
            .viewTemplate(NoticeBoardViewTemplate.infoCard(R.string.settings_ao3_work_notice))
            .valueType(Void.class)
            .defaultValue(null)
            .readerScopes()
            .build();

    public static final SettingDefinition<Void> AO3_WORK_TRANSLATION = SettingDefinition.<Void>builder(SettingKey.AO3_WORK_TRANSLATION)
            .group(ViewGroup.AO3_WORK)
            .viewTemplate(new Ao3WorkTranslationViewTemplate())
            .valueType(Void.class)
            .defaultValue(null)
            .readerScopes()
            .build();

    // 各部分翻译启用开关（由 Ao3WorkTranslationViewTemplate 左侧竖栏渲染并按作用域独立覆盖/重置）
    public static final SettingDefinition<Boolean> AO3_TITLE_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_TITLE_ENABLED)
            .group(ViewGroup.AO3_TITLE).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_SUMMARY_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_SUMMARY_ENABLED)
            .group(ViewGroup.AO3_SUMMARY).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_CHAPTER_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_CHAPTER_ENABLED)
            .group(ViewGroup.AO3_CHAPTER_NAME).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_BODY_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_BODY_ENABLED)
            .group(ViewGroup.AO3_BODY).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_COMMENTS_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_COMMENTS_ENABLED)
            .group(ViewGroup.AO3_COMMENTS).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_NOTES_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_NOTES_ENABLED)
            .group(ViewGroup.AO3_AUTHOR_NOTES).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_FREEFORM_TAGS_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_FREEFORM_TAGS_ENABLED)
            .group(ViewGroup.AO3_FREEFORM_TAGS).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_CHARACTER_TAGS_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_CHARACTER_TAGS_ENABLED)
            .group(ViewGroup.AO3_CHARACTER_TAGS).defaultValue(false).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_RELATIONSHIP_TAGS_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_RELATIONSHIP_TAGS_ENABLED)
            .group(ViewGroup.AO3_RELATIONSHIP_TAGS).defaultValue(false).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_FANDOM_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_FANDOM_ENABLED)
            .group(ViewGroup.AO3_FANDOM).defaultValue(false).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_RATING_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_RATING_ENABLED)
            .group(ViewGroup.AO3_RATING).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_WARNINGS_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_WARNINGS_ENABLED)
            .group(ViewGroup.AO3_WARNINGS).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_CATEGORY_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_CATEGORY_ENABLED)
            .group(ViewGroup.AO3_CATEGORY).defaultValue(true).readerScopes().build();
    public static final SettingDefinition<Boolean> AO3_SOURCE_DECLARATION_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_SOURCE_DECLARATION_ENABLED)
            .group(ViewGroup.AO3_SOURCE_DECLARATION).defaultValue(true).readerScopes().build();

    // 1. 书名
    public static final SettingDefinition<Boolean> AO3_TITLE_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_TITLE_PRESENTATION)
            .group(ViewGroup.AO3_TITLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(true)
            .readerScopes()
            .build();

    // 2. 简介
    public static final SettingDefinition<Boolean> AO3_SUMMARY_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_SUMMARY_PRESENTATION)
            .group(ViewGroup.AO3_SUMMARY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(true)
            .readerScopes()
            .build();

    public static final SettingDefinition<Boolean> AO3_SUMMARY_BY_PARAGRAPH = SettingDefinition.<Boolean>builder(SettingKey.AO3_SUMMARY_BY_PARAGRAPH)
            .group(ViewGroup.AO3_SUMMARY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual_per_para, 0, false))
            .defaultValue(true)
            .readerScopes()
            .addDependency(AO3_SUMMARY_PRESENTATION, pres -> Boolean.TRUE.equals(pres) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 3. 章节名
    public static final SettingDefinition<Boolean> AO3_CHAPTER_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_CHAPTER_PRESENTATION)
            .group(ViewGroup.AO3_CHAPTER_NAME)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(true)
            .readerScopes()
            .build();

    // 4. 正文
    public static final SettingDefinition<Boolean> AO3_BODY_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_BODY_PRESENTATION)
            .group(ViewGroup.AO3_BODY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(true)
            .readerScopes()
            .build();

    @SuppressWarnings("unchecked")
    public static final SettingDefinition<List<String>> AO3_BODY_RETAIN_STYLES = SettingDefinition.<List<String>>builder(SettingKey.AO3_BODY_RETAIN_STYLES)
            .group(ViewGroup.AO3_BODY)
            .viewTemplate(ToggleGroupViewTemplate.forRetainedStyles())
            .valueType((Class<List<String>>) (Class<?>) List.class)
            .defaultValue(Arrays.asList("italic", "bold", "underline", "strikethrough"))
            .readerScopes()
            .build();

    // 评论
    public static final SettingDefinition<Boolean> AO3_COMMENTS_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_COMMENTS_PRESENTATION)
            .group(ViewGroup.AO3_COMMENTS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 5. 作者备注
    public static final SettingDefinition<Boolean> AO3_NOTES_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_NOTES_PRESENTATION)
            .group(ViewGroup.AO3_AUTHOR_NOTES)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(true)
            .readerScopes()
            .build();

    public static final SettingDefinition<Boolean> AO3_NOTES_HIDE_HEADER = SettingDefinition.<Boolean>builder(SettingKey.AO3_NOTES_HIDE_HEADER)
            .group(ViewGroup.AO3_AUTHOR_NOTES)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_notes_hide_header_title, R.string.settings_ao3_notes_hide_header_subtitle, false) {
                @Override
                public void updateAvailableState(android.view.View view, boolean isAvailable) {
                    super.updateAvailableState(view, true);
                }
            })
            .defaultValue(false)
            .readerScopes()
            .build();

    public static final SettingDefinition<Boolean> AO3_NOTES_FILTER_MEANINGLESS = SettingDefinition.<Boolean>builder(SettingKey.AO3_NOTES_FILTER_MEANINGLESS)
            .group(ViewGroup.AO3_AUTHOR_NOTES)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_notes_filter_meaningless_title, R.string.settings_ao3_notes_filter_meaningless_subtitle, false) {
                @Override
                public void updateAvailableState(android.view.View view, boolean isAvailable) {
                    super.updateAvailableState(view, true);
                }
            })
            .defaultValue(false)
            .readerScopes()
            .build();

    // 6. 自由标签
    public static final SettingDefinition<Boolean> AO3_FREEFORM_TAGS_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_FREEFORM_TAGS_PRESENTATION)
            .group(ViewGroup.AO3_FREEFORM_TAGS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 7. 角色标签
    public static final SettingDefinition<Boolean> AO3_CHARACTER_TAGS_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_CHARACTER_TAGS_PRESENTATION)
            .group(ViewGroup.AO3_CHARACTER_TAGS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 8. 配对标签
    public static final SettingDefinition<Boolean> AO3_RELATIONSHIP_TAGS_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_RELATIONSHIP_TAGS_PRESENTATION)
            .group(ViewGroup.AO3_RELATIONSHIP_TAGS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 9. 同人圈
    public static final SettingDefinition<Boolean> AO3_FANDOM_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_FANDOM_PRESENTATION)
            .group(ViewGroup.AO3_FANDOM)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 10. 分级
    public static final SettingDefinition<Boolean> AO3_RATING_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_RATING_PRESENTATION)
            .group(ViewGroup.AO3_RATING)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 11. 警告
    public static final SettingDefinition<Boolean> AO3_WARNINGS_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_WARNINGS_PRESENTATION)
            .group(ViewGroup.AO3_WARNINGS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 12. 取向分类
    public static final SettingDefinition<Boolean> AO3_CATEGORY_PRESENTATION = SettingDefinition.<Boolean>builder(SettingKey.AO3_CATEGORY_PRESENTATION)
            .group(ViewGroup.AO3_CATEGORY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_opt_bilingual, 0, false))
            .defaultValue(false)
            .readerScopes()
            .build();

    // 13. 来源声明
    public static final SettingDefinition<Boolean> AO3_SOURCE_COPY_LINK = SettingDefinition.<Boolean>builder(SettingKey.AO3_SOURCE_COPY_LINK)
            .group(ViewGroup.AO3_SOURCE_DECLARATION)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_source_copy_link_title, R.string.settings_ao3_source_copy_link_subtitle, false) {
                @Override
                public void updateAvailableState(android.view.View view, boolean isAvailable) {
                    super.updateAvailableState(view, true);
                }
            })
            .defaultValue(false)
            .readerScopes()
            .build();

    // ==========================================
    // 3. 翻译设置
    // ==========================================

    public static final String MACHINE_SERVICE_GOOGLE = "google";
    public static final String MACHINE_SERVICE_BING = "bing";

    public static boolean isAiTranslation(Object method) {
        if (method == null) return false;
        if (method instanceof Number) {
            return ((Number) method).intValue() == 1;
        }
        return false;
    }

    public static boolean isMachineTranslation(Object method) {
        if (method == null) return true;
        if (method instanceof Number) {
            return ((Number) method).intValue() == 0;
        }
        return false;
    }

    public static boolean isLocalTranslation(Object method) {
        if (method instanceof Number) {
            return ((Number) method).intValue() == 2;
        }
        return false;
    }

    // 卡片1：翻译语言 (Group: TRANSLATION_LANGUAGE)
    public static final SettingDefinition<String> TRANS_SOURCE_LANG = SettingDefinition.<String>builder(SettingKey.TRANS_SOURCE_LANG)
            .group(ViewGroup.TRANSLATION_LANGUAGE)
            .viewTemplate(new DialogSelectViewTemplate(
                    R.string.settings_trans_source_lang_title,
                    0,
                    Arrays.asList(
                            UiText.res(R.string.lang_auto_detect),
                            UiText.res(R.string.lang_zh_cn),
                            UiText.res(R.string.lang_zh_tw),
                            UiText.raw("English"),
                            UiText.raw("日本語"),
                            UiText.raw("한국어"),
                            UiText.raw("Français"),
                            UiText.raw("Español"),
                            UiText.raw("Deutsch"),
                            UiText.raw("Русский")
                    ),
                    Arrays.asList("auto", "zh-CN", "zh-TW", "en", "ja", "ko", "fr", "es", "de", "ru")
            ))
            .defaultValue("auto")
            .allScopes()
            .build();

    public static final SettingDefinition<String> TRANS_TARGET_LANG = SettingDefinition.<String>builder(SettingKey.TRANS_TARGET_LANG)
            .group(ViewGroup.TRANSLATION_LANGUAGE)
            .viewTemplate(new DialogSelectViewTemplate(
                    R.string.settings_trans_target_lang_title,
                    0,
                    Arrays.asList(
                            UiText.res(R.string.lang_zh_cn),
                            UiText.res(R.string.lang_zh_tw),
                            UiText.raw("English"),
                            UiText.raw("日本語"),
                            UiText.raw("한국어"),
                            UiText.raw("Français"),
                            UiText.raw("Español"),
                            UiText.raw("Deutsch"),
                            UiText.raw("Русский")
                    ),
                    Arrays.asList("zh-CN", "zh-TW", "en", "ja", "ko", "fr", "es", "de", "ru")
            ))
            .defaultValue("zh-CN")
            .allScopes()
            .build();

    // 卡片2：翻译方式选择 (Group: TRANSLATION_METHOD)
    public static final SettingDefinition<Integer> TRANSLATION_METHOD = SettingDefinition.<Integer>builder(SettingKey.TRANSLATION_METHOD)
            .group(ViewGroup.TRANSLATION_METHOD)
            .viewTemplate(new ToggleGroupViewTemplate.Builder()
                    .title(R.string.settings_trans_method_title)
                    .subtitle(0)
                    .options(Arrays.asList(
                            R.string.settings_trans_method_machine,
                            R.string.settings_trans_method_ai,
                            R.string.settings_trans_method_local
                    ))
                    .singleSelection(true)
                    .build())
            .defaultValue(0)
            .allScopes()
            .build();

    // 卡片2.5：AI翻译提示告示板 (Group: AI_TRANSLATION_NOTICE)
    public static final SettingDefinition<Void> AI_TRANSLATION_NOTICE = SettingDefinition.<Void>builder(SettingKey.AI_TRANSLATION_NOTICE)
            .group(ViewGroup.AI_TRANSLATION_NOTICE)
            .viewTemplate(NoticeBoardViewTemplate.warnCard(R.string.settings_ai_translation_notice))
            .valueType(Void.class)
            .defaultValue(null)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method ->
                    isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片3：AI接口配置 (Group: AI_TRANSLATION_PROVIDER)
    public static final SettingDefinition<AiConfig> AI_CONFIG = SettingDefinition.<AiConfig>builder(SettingKey.AI_CONFIG)
            .group(ViewGroup.AI_TRANSLATION_PROVIDER)
            .viewTemplate(new AiConfigViewTemplate())
            .valueType(AiConfig.class)
            .defaultValue(new AiConfig())
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片4：翻译质量 (Group: TRANSLATION_QUALITY)
    public static final SettingDefinition<Integer> TRANS_PARA_QUALITY_TIER = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_QUALITY_TIER)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(ToggleGroupViewTemplate.forQualityTier())
            .defaultValue(1)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_CONTEXT_WINDOW = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_CONTEXT_WINDOW)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_context_window_title, 0, "2", R.string.settings_unit_paragraphs, 0, Integer.MAX_VALUE))
            .defaultValue(2)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, (method, tier) ->
                    (isAiTranslation(method) && tier != null && tier == 1) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_CONTEXT_AFTER_WINDOW = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_CONTEXT_AFTER_WINDOW)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_context_after_window_title, 0, "2", R.string.settings_unit_paragraphs, 0, Integer.MAX_VALUE))
            .defaultValue(2)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, (method, tier) ->
                    (isAiTranslation(method) && tier != null && tier == 1) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_CACHE_SCOPE = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_CACHE_SCOPE)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new DialogSelectViewTemplate(
                    R.string.settings_trans_cache_scope_title,
                    0,
                    Arrays.asList(UiText.res(R.string.settings_trans_cache_scope_chapter), UiText.res(R.string.settings_trans_cache_scope_book)),
                    Arrays.asList(TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER, TranslationConstants.CACHE_SCOPE_FULL_BOOK)
            ))
            .defaultValue(TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, (method, tier) ->
                    (isAiTranslation(method) && tier != null && tier == 2) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_POST_CONTEXT_SCOPE = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_POST_CONTEXT_SCOPE)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new DialogSelectViewTemplate(
                    R.string.settings_trans_post_scope_title,
                    0,
                    Arrays.asList(
                            UiText.res(R.string.settings_trans_post_scope_none),
                            UiText.res(R.string.settings_trans_post_scope_chapter),
                            UiText.res(R.string.settings_trans_post_scope_book)
                    ),
                    true
            ))
            .defaultValue(0)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, (method, tier) ->
                    (isAiTranslation(method) && tier != null && tier == 2) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Boolean> TRANS_PARA_INCLUDE_PREV = SettingDefinition.<Boolean>builder(SettingKey.TRANS_PARA_INCLUDE_PREV)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_trans_include_prev_title, R.string.settings_trans_include_prev_subtitle))
            .defaultValue(true)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, (method, tier) ->
                    (isAiTranslation(method) && tier != null && (tier == 1 || tier == 2)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_PREV_LIMIT = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_PREV_LIMIT)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_prev_limit_title, R.string.settings_trans_prev_limit_subtitle, "50", R.string.settings_unit_paragraphs))
            .defaultValue(50)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, TRANS_PARA_QUALITY_TIER, TRANS_PARA_INCLUDE_PREV, (method, tier, include) ->
                    (isAiTranslation(method) && tier != null && tier == 2 && Boolean.TRUE.equals(include)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Boolean> TRANS_PARA_CONCURRENT = SettingDefinition.<Boolean>builder(SettingKey.TRANS_PARA_CONCURRENT)
            .group(ViewGroup.TRANSLATION_QUALITY)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_trans_concurrent_title, R.string.settings_trans_concurrent_subtitle))
            .defaultValue(false)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片5：翻译提示词 (Group: TRANSLATION_PROMPTS)
    public static final int DEFAULT_BASE_PROMPT_RES = R.string.prompt_default_base;
    public static final int DEFAULT_BATCH_PROMPT_RES = R.string.prompt_default_batch_append;
    public static final int DEFAULT_RETAIN_STYLES_PROMPT_RES = R.string.prompt_default_retain_styles_append;

    public static final SettingDefinition<String> TRANS_PROMPT = SettingDefinition.<String>builder(SettingKey.TRANS_PROMPT)
            .group(ViewGroup.TRANSLATION_PROMPTS)
            .viewTemplate(new PromptViewTemplate(R.string.settings_trans_prompt_title, R.string.settings_trans_prompt_subtitle, DEFAULT_BASE_PROMPT_RES))
            .defaultValue(null)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<String> TRANS_PROMPT_BATCH_APPEND = SettingDefinition.<String>builder(SettingKey.TRANS_PROMPT_BATCH_APPEND)
            .group(ViewGroup.TRANSLATION_PROMPTS)
            .defaultValue(null)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<String> TRANS_PROMPT_RETAIN_STYLES_APPEND = SettingDefinition.<String>builder(SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND)
            .group(ViewGroup.TRANSLATION_PROMPTS)
            .defaultValue(null)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Boolean> TRANS_GLOSSARY_INJECT_PROMPT = SettingDefinition.<Boolean>builder(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT)
            .group(ViewGroup.TRANSLATION_PROMPTS)
            .viewTemplate(new SwitchViewTemplate(
                    R.string.settings_trans_glossary_inject_title,
                    R.string.settings_trans_glossary_inject_subtitle,
                    false
            ))
            .defaultValue(true)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片7：本地翻译服务 (Group: LOCAL_TRANSLATION_PROVIDER)
    @SuppressWarnings("unchecked")
    public static final SettingDefinition<Set<String>> TRANS_GOOGLE_MODEL_PACK = (SettingDefinition<Set<String>>) (SettingDefinition<?>) SettingDefinition.<Set>builder(SettingKey.TRANS_GOOGLE_MODEL_PACK)
            .group(ViewGroup.LOCAL_TRANSLATION_PROVIDER)
            .viewTemplate(new LanguagePackViewTemplate())
            .defaultValue(new HashSet<String>())
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isLocalTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片8：翻译服务选择 (Group: MACHINE_TRANSLATION_SERVICE)
    public static final SettingDefinition<String> MACHINE_TRANSLATION_SERVICE = SettingDefinition.<String>builder(SettingKey.MACHINE_TRANSLATION_SERVICE)
            .group(ViewGroup.MACHINE_TRANSLATION_SERVICE)
            .viewTemplate(new DialogSelectViewTemplate(
                    R.string.settings_machine_service_title,
                    0,
                    Arrays.asList(UiText.res(R.string.settings_machine_service_google), UiText.res(R.string.settings_machine_service_bing)),
                    Arrays.asList(MACHINE_SERVICE_GOOGLE, MACHINE_SERVICE_BING)
            ))
            .defaultValue(MACHINE_SERVICE_BING)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isMachineTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Void> BING_TRANSLATION_NOTICE = SettingDefinition.<Void>builder(SettingKey.BING_TRANSLATION_NOTICE)
            .group(ViewGroup.MACHINE_TRANSLATION_SERVICE)
            .viewTemplate(NoticeBoardViewTemplate.warn(R.string.settings_bing_translation_notice))
            .valueType(Void.class)
            .defaultValue(null)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, MACHINE_TRANSLATION_SERVICE, (method, service) ->
                    (isMachineTranslation(method) && MACHINE_SERVICE_BING.equals(service)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Boolean> TRANS_GLOSSARY_PLACEHOLDER_MODE = SettingDefinition.<Boolean>builder(SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new SwitchViewTemplate(
                    R.string.settings_trans_glossary_placeholder_title,
                    R.string.settings_trans_glossary_placeholder_subtitle,
                    false
            ))
            .defaultValue(true)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> isMachineTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    // 卡片9：其它翻译设置 (Group: OTHER_TRANSLATION)
    public static final SettingDefinition<Integer> TRANS_RATE_LIMIT = SettingDefinition.<Integer>builder(SettingKey.TRANS_RATE_LIMIT)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_rate_limit_title, R.string.settings_trans_rate_limit_subtitle, "2", R.string.settings_unit_per_sec))
            .defaultValue(2)
            .allScopes()
            .addDependency(TRANSLATION_METHOD, method -> (isAiTranslation(method) || isMachineTranslation(method)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<String> TRANS_AO3_OFFSCREEN = SettingDefinition.<String>builder(SettingKey.TRANS_AO3_OFFSCREEN)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputTextViewTemplate(R.string.settings_trans_ao3_offscreen_title, R.string.settings_trans_ao3_offscreen_subtitle, "1,2", R.string.settings_unit_works, InputTextViewTemplate.InputMode.OFFSCREEN))
            .defaultValue("1,2")
            .workInfoScopes()
            .addDependency(TRANSLATION_METHOD, method -> (isAiTranslation(method) || isMachineTranslation(method)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_AO3_WORK_BATCH_SIZE = SettingDefinition.<Integer>builder(SettingKey.TRANS_AO3_WORK_BATCH_SIZE)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_ao3_work_batch_title, R.string.settings_trans_ao3_work_batch_subtitle, "1", R.string.settings_unit_works))
            .defaultValue(1)
            .workInfoScopes()
            .addDependency(TRANSLATION_METHOD, method -> isAiTranslation(method) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<String> TRANS_PARA_OFFSCREEN_COUNT = SettingDefinition.<String>builder(SettingKey.TRANS_PARA_OFFSCREEN_COUNT)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputTextViewTemplate(R.string.settings_trans_para_offscreen_title, R.string.settings_trans_para_offscreen_subtitle, "2,3", R.string.settings_unit_paragraphs, InputTextViewTemplate.InputMode.OFFSCREEN))
            .defaultValue("1,2")
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, method -> (isAiTranslation(method) || isMachineTranslation(method)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_PARA_BATCH_CHARS = SettingDefinition.<Integer>builder(SettingKey.TRANS_PARA_BATCH_CHARS)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_para_batch_chars_title, R.string.settings_trans_para_batch_chars_subtitle, "1000", R.string.settings_unit_chars))
            .defaultValue(1000)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, method -> (isAiTranslation(method) || isMachineTranslation(method)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<Integer> TRANS_SELECT_LIMIT = SettingDefinition.<Integer>builder(SettingKey.TRANS_SELECT_LIMIT)
            .group(ViewGroup.OTHER_TRANSLATION)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_trans_select_limit_title, R.string.settings_trans_select_limit_subtitle, "200", R.string.settings_unit_chars))
            .defaultValue(500)
            .readerScopes()
            .addDependency(TRANSLATION_METHOD, method -> (isAiTranslation(method) || isMachineTranslation(method)) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .build();

    public static final SettingDefinition<ThemeSetting> APP_THEME = SettingDefinition.<ThemeSetting>builder(SettingKey.APP_THEME)
            .group(ViewGroup.APP_THEME)
            .viewTemplate(new ThemePaletteViewTemplate(R.string.settings_app_theme_title, R.string.settings_app_theme_subtitle, true))
            .defaultValue(ThemeSetting.createDefaultAppTheme())
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> KEEP_SCREEN_ON = SettingDefinition.<Boolean>builder(SettingKey.KEEP_SCREEN_ON)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_keep_screen_on_title, R.string.settings_keep_screen_on_subtitle))
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> HIDE_STATUS_BAR = SettingDefinition.<Boolean>builder(SettingKey.HIDE_STATUS_BAR)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_hide_status_bar_title, R.string.settings_hide_status_bar_subtitle))
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> HIDE_NAVIGATION_BAR = SettingDefinition.<Boolean>builder(SettingKey.HIDE_NAVIGATION_BAR)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_hide_nav_bar_title, R.string.settings_hide_nav_bar_subtitle))
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> VOLUME_KEY_TURN = SettingDefinition.<Boolean>builder(SettingKey.VOLUME_KEY_TURN)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_volume_key_turn_title, R.string.settings_volume_key_turn_subtitle))
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> RESUME_LAST_READING = SettingDefinition.<Boolean>builder(SettingKey.RESUME_LAST_READING)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_resume_last_reading_title, R.string.settings_resume_last_reading_subtitle))
            .defaultValue(true)
            .globalOnly()
            .build();

    public static final SettingDefinition<Integer> VIEW_BLOCK_SIZE = SettingDefinition.<Integer>builder(SettingKey.VIEW_BLOCK_SIZE)
            .group(ViewGroup.READING_PREFERENCE)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_view_block_size_title, R.string.settings_view_block_size_subtitle, "10000", R.string.settings_unit_chars))
            .defaultValue(10000)
            .globalOnly()
            .build();

    public static final SettingDefinition<Integer> KUDOS_RETRY_INTERVAL_SECONDS = SettingDefinition.<Integer>builder(SettingKey.KUDOS_RETRY_INTERVAL_SECONDS)
            .group(ViewGroup.KUDOS_SETTINGS)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_kudos_interval_title, R.string.settings_kudos_interval_subtitle, "60", R.string.settings_unit_seconds, true, 30, Integer.MAX_VALUE))
            .defaultValue(60)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> SKIP_ADULT_CONTENT_WARNING = SettingDefinition.<Boolean>builder(SettingKey.SKIP_ADULT_CONTENT_WARNING)
            .group(ViewGroup.KUDOS_SETTINGS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_skip_adult_warning_title, R.string.settings_skip_adult_warning_subtitle, false))
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AUTO_PARSE_CHAPTERS = SettingDefinition.<Boolean>builder(SettingKey.AUTO_PARSE_CHAPTERS)
            .group(ViewGroup.CHAPTER_ANALYSIS)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_auto_parse_chapters_title, R.string.settings_auto_parse_chapters_subtitle))
            .defaultValue(true)
            .readerScopes()
            .build();

    public static final SettingDefinition<String> CHAPTER_REGEX = SettingDefinition.<String>builder(SettingKey.CHAPTER_REGEX)
            .group(ViewGroup.CHAPTER_ANALYSIS)
            .viewTemplate(new InputTextViewTemplate(R.string.settings_chapter_regex_title, R.string.settings_chapter_regex_subtitle, "^[ \\t]*(?:正文[ \\t]+)?(?:第[0-9一二三四五六七八九十百千万零]+[章回节卷集部篇幕]|Chapter[ \\t]+[0-9IVXLCDM]+|Episode[ \\t]+[0-9]+|Part[ \\t]+[0-9IVXLCDM]+|Act[ \\t]+[0-9IVXLCDM]+|Book[ \\t]+[0-9IVXLCDM]+|序[章言]|前言|后记|尾声|番外|Preface|Prologue|Epilogue|Afterword).*", InputTextViewTemplate.InputMode.REGEX))
            .defaultValue("^[ \\t]*(?:正文[ \\t]+)?(?:第[0-9一二三四五六七八九十百千万零]+[章回节卷集部篇幕]|Chapter[ \\t]+[0-9IVXLCDM]+|Episode[ \\t]+[0-9]+|Part[ \\t]+[0-9IVXLCDM]+|Act[ \\t]+[0-9IVXLCDM]+|Book[ \\t]+[0-9IVXLCDM]+|序[章言]|前言|后记|尾声|番外|Preface|Prologue|Epilogue|Afterword).*")
            .readerScopes()
            .build();

    public static final SettingDefinition<Void> APP_CACHE_OVERVIEW = SettingDefinition.<Void>builder(SettingKey.APP_CACHE_OVERVIEW)
            .group(ViewGroup.APP_CACHE_OVERVIEW)
            .viewTemplate(new AppCacheOverviewViewTemplate())
            .valueType(Void.class)
            .defaultValue(null)
            .globalOnly()
            .build();

    public static final SettingDefinition<Void> APP_CACHE_TRANSLATION = SettingDefinition.<Void>builder(SettingKey.APP_CACHE_TRANSLATION)
            .group(ViewGroup.TRANSLATION_CACHE)
            .viewTemplate(new AppCacheCardViewTemplate(AppCacheCardViewTemplate.CardType.TRANSLATION, false, true))
            .valueType(Void.class)
            .defaultValue(null)
            .globalOnly()
            .build();

    public static final SettingDefinition<Integer> TRANS_CACHE_SIZE_MB = SettingDefinition.<Integer>builder(SettingKey.TRANS_CACHE_SIZE_MB)
            .group(ViewGroup.TRANSLATION_CACHE)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_cache_limit_title, R.string.settings_cache_limit_subtitle, "100", R.string.settings_unit_mb, 20, 1000, InputNumberViewTemplate.UnderlinePosition.TOP))
            .defaultValue(100)
            .globalOnly()
            .build();

    public static final SettingDefinition<Void> APP_CACHE_DOWNLOADED_WORKS = SettingDefinition.<Void>builder(SettingKey.APP_CACHE_DOWNLOADED_WORKS)
            .group(ViewGroup.DOWNLOADED_WORKS)
            .viewTemplate(new AppCacheCardViewTemplate(AppCacheCardViewTemplate.CardType.DOWNLOADED_WORKS, true, false))
            .valueType(Void.class)
            .defaultValue(null)
            .globalOnly()
            .build();

    public static final SettingDefinition<Void> APP_CACHE_CHAPTER_CATALOG = SettingDefinition.<Void>builder(SettingKey.APP_CACHE_CHAPTER_CATALOG)
            .group(ViewGroup.CHAPTER_CATALOG_CACHE)
            .viewTemplate(new AppCacheCardViewTemplate(AppCacheCardViewTemplate.CardType.CHAPTER_CATALOG, false, true))
            .valueType(Void.class)
            .defaultValue(null)
            .globalOnly()
            .build();

    public static final SettingDefinition<Integer> CHAPTER_CACHE_SIZE_MB = SettingDefinition.<Integer>builder(SettingKey.CHAPTER_CACHE_SIZE_MB)
            .group(ViewGroup.CHAPTER_CATALOG_CACHE)
            .viewTemplate(new InputNumberViewTemplate(R.string.settings_cache_limit_title, R.string.settings_cache_limit_subtitle, "20", R.string.settings_unit_mb, 20, 1000, InputNumberViewTemplate.UnderlinePosition.TOP))
            .defaultValue(20)
            .globalOnly()
            .build();

    public static final SettingDefinition<Void> APP_CACHE_ORPHAN_WORKS = SettingDefinition.<Void>builder(SettingKey.APP_CACHE_ORPHAN_WORKS)
            .group(ViewGroup.ORPHAN_WORKS)
            .viewTemplate(new OrphanWorksViewTemplate())
            .valueType(Void.class)
            .defaultValue(null)
            .globalOnly()
            .build();

    // ==========================================
    // 12. 搜索相关与 AO3 作品卡片样式 (Group: AO3_CARD_PREVIEW & AO3_CARD_STYLE)
    // ==========================================

    public static final SettingDefinition<String> AO3_CARD_SELECTED_PART = SettingDefinition.<String>builder(SettingKey.AO3_CARD_SELECTED_PART)
            .group(ViewGroup.AO3_CARD_PREVIEW)
            .viewTemplate(new Ao3WorkCardPreviewViewTemplate())
            .defaultValue(Ao3WorkCardPreviewViewTemplate.PART_TITLE)
            .globalOnly()
            .build();

    public static final SettingDefinition<Integer> AO3_CARD_TAGS_SUB_TYPE = SettingDefinition.<Integer>builder(SettingKey.AO3_CARD_TAGS_SUB_TYPE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new ToggleGroupViewTemplate.Builder()
                    .title(R.string.settings_ao3_card_tags_sub_type_title)
                    .subtitle(R.string.settings_ao3_card_tags_sub_type_subtitle)
                    .options(Arrays.asList(
                            R.string.settings_ao3_tag_type_warning,
                            R.string.settings_ao3_tag_type_relationship,
                            R.string.settings_ao3_tag_type_character,
                            R.string.settings_ao3_tag_type_freeform
                    ))
                    .singleSelection(true)
                    .build())
            .defaultValue(0)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 1. 左上角方格组 (PART_QUADRANT)
    public static final SettingDefinition<Boolean> AO3_CARD_QUADRANT_CENTER = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_QUADRANT_CENTER)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_quadrant_center_title, R.string.settings_ao3_card_quadrant_center_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_QUADRANT.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_QUADRANT_HIDE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_QUADRANT_HIDE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_hide_section_title, R.string.settings_ao3_card_quadrant_hide_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_QUADRANT.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 2. 作品名称 (PART_TITLE)
    public static final SettingDefinition<String> AO3_CARD_TITLE_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_TITLE_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("BILINGUAL")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_TITLE.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_TITLE_CLICK_TO_ORIGINAL = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_TITLE_CLICK_TO_ORIGINAL)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_click_to_original_title, R.string.settings_ao3_card_title_click_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TITLE_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TITLE.equals(part) && "TRANSLATION".equals(pres)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_TITLE_SIZE = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_TITLE_SIZE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_size_title, 12.0f, 24.0f, 0.5f, "A-", "A+", "sp"))
            .defaultValue(15.5f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_TITLE.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 3. 作者名称 (PART_AUTHOR)
    public static final SettingDefinition<Float> AO3_CARD_AUTHOR_SIZE = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_AUTHOR_SIZE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_size_title, 10.0f, 20.0f, 0.5f, "A-", "A+", "sp"))
            .defaultValue(12.5f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_AUTHOR.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_AUTHOR_HIDE_BY = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_AUTHOR_HIDE_BY)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_author_hide_by_title, R.string.settings_ao3_card_author_hide_by_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_AUTHOR.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_AUTHOR_SHOW_RESTRICTED = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_AUTHOR_SHOW_RESTRICTED)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_author_restricted_title, R.string.settings_ao3_card_author_restricted_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_AUTHOR.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 4. 右上角日期 (PART_DATE)
    public static final SettingDefinition<String> AO3_CARD_DATE_FORMAT = SettingDefinition.<String>builder(SettingKey.AO3_CARD_DATE_FORMAT)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_date_format_title, Arrays.asList(R.string.settings_ao3_card_date_fmt_default, R.string.settings_ao3_card_date_fmt_dot, R.string.settings_ao3_card_date_fmt_space), Arrays.asList("DEFAULT", "DOT", "SPACE")))
            .defaultValue("DEFAULT")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_DATE.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_DATE_HIDE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_DATE_HIDE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_hide_section_title, R.string.settings_ao3_card_date_hide_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_DATE.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 5. 同人圈标签组 (PART_FANDOM)
    public static final SettingDefinition<String> AO3_CARD_FANDOM_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_FANDOM_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_FANDOM.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_FANDOM_CLICK_TO_ORIGINAL = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_FANDOM_CLICK_TO_ORIGINAL)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_click_to_original_title, R.string.settings_ao3_card_fandom_click_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_FANDOM_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_FANDOM.equals(part) && "TRANSLATION".equals(pres)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_FANDOM_SIZE = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_FANDOM_SIZE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_size_title, 10.0f, 20.0f, 0.5f, "A-", "A+", "sp"))
            .defaultValue(12.5f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_FANDOM.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 6. 标签组 (PART_TAGS)
    public static final SettingDefinition<Float> AO3_CARD_TAGS_SIZE = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_TAGS_SIZE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_size_title, 10.0f, 20.0f, 0.5f, "A-", "A+", "sp"))
            .defaultValue(12.5f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_CARD_TAGS_WARNING_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(0).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_TAGS_WARNING_BOLD = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_TAGS_WARNING_BOLD)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_tags_warning_bold_title, R.string.settings_ao3_card_tags_warning_bold_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(0).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_TAGS_WARNING_HIDE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_TAGS_WARNING_HIDE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_hide_section_title, R.string.settings_ao3_card_tags_warning_hide_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(0).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(1).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_CARD_TAGS_CHARACTER_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(2).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_CARD_TAGS_FREEFORM_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_TAGS_SUB_TYPE, (part, subType) ->
                    Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part) && Integer.valueOf(3).equals(subType)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_TAGS_CLICK_TO_ORIGINAL = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_TAGS_CLICK_TO_ORIGINAL)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_click_to_original_title, R.string.settings_ao3_card_tags_click_subtitle))
            .defaultValue(true)
            .addDependency(
                    AO3_CARD_SELECTED_PART,
                    AO3_CARD_TAGS_WARNING_PRESENTATION,
                    AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION,
                    AO3_CARD_TAGS_CHARACTER_PRESENTATION,
                    AO3_CARD_TAGS_FREEFORM_PRESENTATION,
                    (part, warn, rel, ch, free) -> {
                        if (!Ao3WorkCardPreviewViewTemplate.PART_TAGS.equals(part)) {
                            return ViewStatus.HIDDEN;
                        }
                        boolean hasOnlyTrans = "TRANSLATION".equals(warn)
                                || "TRANSLATION".equals(rel)
                                || "TRANSLATION".equals(ch)
                                || "TRANSLATION".equals(free);
                        return hasOnlyTrans ? ViewStatus.NORMAL : ViewStatus.HIDDEN;
                    }
            )
            .globalOnly()
            .build();

    // 7. 简介 (PART_SUMMARY)
    public static final SettingDefinition<String> AO3_CARD_SUMMARY_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_SUMMARY_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual_per_para, R.string.settings_opt_bilingual_full), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL_PER_PARA", "BILINGUAL_FULL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_SUMMARY_CLICK_TO_ORIGINAL = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_SUMMARY_CLICK_TO_ORIGINAL)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_click_to_original_title, R.string.settings_ao3_card_summary_click_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_SUMMARY_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) && "TRANSLATION".equals(pres)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    @SuppressWarnings("unchecked")
    public static final SettingDefinition<List<String>> AO3_CARD_SUMMARY_RETAIN_STYLES = SettingDefinition.<List<String>>builder(SettingKey.AO3_CARD_SUMMARY_RETAIN_STYLES)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(ToggleGroupViewTemplate.forRetainedStyles())
            .valueType((Class<List<String>>) (Class<?>) List.class)
            .defaultValue(Arrays.asList("italic", "bold", "underline", "strikethrough"))
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_SUMMARY_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) && !"ORIGINAL".equals(pres)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_SUMMARY_SIZE = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_SUMMARY_SIZE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_size_title, 11.0f, 22.0f, 0.5f, "A-", "A+", "sp"))
            .defaultValue(13.0f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_SUMMARY_LETTER_SPACING = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_SUMMARY_LETTER_SPACING)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_letter_spacing_title, 0.0f, 0.5f, 0.01f, "-", "+", "em"))
            .defaultValue(0.0f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_SUMMARY_LINE_SPACING = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_SUMMARY_LINE_SPACING)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_line_spacing_title, 0.0f, 20.0f, 1.0f, "-", "+", "dp"))
            .defaultValue(3.0f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_SUMMARY_PARAGRAPH_SPACING = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_SUMMARY_PARAGRAPH_SPACING)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_paragraph_spacing_title, 0.0f, 30.0f, 1.0f, "-", "+", "dp"))
            .defaultValue(6.0f)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Float> AO3_CARD_SUMMARY_ORIG_TRANS_SPACING = SettingDefinition.<Float>builder(SettingKey.AO3_CARD_SUMMARY_ORIG_TRANS_SPACING)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SliderViewTemplate(R.string.settings_ao3_card_summary_orig_trans_spacing_title, 0.0f, 30.0f, 1.0f, "-", "+", "dp"))
            .defaultValue(4.0f)
            .addDependency(AO3_CARD_SELECTED_PART, AO3_CARD_SUMMARY_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part)
                            && ("BILINGUAL_PER_PARA".equals(pres) || "BILINGUAL_FULL".equals(pres) || "BILINGUAL".equals(pres))
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<FontFamily> AO3_CARD_SUMMARY_FONT_FAMILY = SettingDefinition.<FontFamily>builder(SettingKey.AO3_CARD_SUMMARY_FONT_FAMILY)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_font_title, 0, Arrays.asList(R.string.font_family_system, R.string.font_family_sans, R.string.font_family_serif, R.string.font_family_kaiti), Arrays.asList(FontFamily.SYSTEM, FontFamily.SANS, FontFamily.SERIF, FontFamily.KAITI)))
            .defaultValue(FontFamily.SYSTEM)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SUMMARY.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 8. 元信息组 (PART_STATS)
    public static final SettingDefinition<String> AO3_CARD_STATS_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_STATS_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only), Arrays.asList("ORIGINAL", "TRANSLATION")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_STATS.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_STATS_HIDE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_STATS_HIDE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_hide_section_title, R.string.settings_ao3_card_stats_hide_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_STATS.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    // 9. 系列信息 (PART_SERIES)
    public static final SettingDefinition<String> AO3_CARD_SERIES_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_CARD_SERIES_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_card_display_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_title_translation_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TITLE_TRANSLATION", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_SERIES_CLICKABLE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_SERIES_CLICKABLE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_series_clickable_title, R.string.settings_ao3_card_series_clickable_subtitle))
            .defaultValue(true)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_CARD_SERIES_HIDE = SettingDefinition.<Boolean>builder(SettingKey.AO3_CARD_SERIES_HIDE)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new SwitchViewTemplate(R.string.settings_ao3_card_hide_section_title, R.string.settings_ao3_card_series_hide_subtitle))
            .defaultValue(false)
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_SERIES_TITLE_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_SERIES_TITLE_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_series_title_pres_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_SERIES_DESC_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_SERIES_DESC_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_series_desc_pres_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only, R.string.settings_opt_bilingual_per_para, R.string.settings_opt_bilingual_full), Arrays.asList("ORIGINAL", "TRANSLATION", "BILINGUAL_PER_PARA", "BILINGUAL_FULL")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    @SuppressWarnings("unchecked")
    public static final SettingDefinition<List<String>> AO3_SERIES_DESC_RETAIN_STYLES = SettingDefinition.<List<String>>builder(SettingKey.AO3_SERIES_DESC_RETAIN_STYLES)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(ToggleGroupViewTemplate.forRetainedStyles(R.string.settings_ao3_series_desc_retain_styles_title, R.string.settings_retain_styles_subtitle))
            .valueType((Class<List<String>>) (Class<?>) List.class)
            .defaultValue(Arrays.asList("italic", "bold", "underline", "strikethrough"))
            .addDependency(AO3_CARD_SELECTED_PART, AO3_SERIES_DESC_PRESENTATION, (part, pres) ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) && !"ORIGINAL".equals(pres)
                            ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<String> AO3_SERIES_META_PRESENTATION = SettingDefinition.<String>builder(SettingKey.AO3_SERIES_META_PRESENTATION)
            .group(ViewGroup.AO3_CARD_STYLE)
            .viewTemplate(new OptionGroupViewTemplate(R.string.settings_ao3_series_meta_pres_title, Arrays.asList(R.string.settings_opt_original_only, R.string.settings_opt_translation_only), Arrays.asList("ORIGINAL", "TRANSLATION")))
            .defaultValue("TRANSLATION")
            .addDependency(AO3_CARD_SELECTED_PART, part ->
                    Ao3WorkCardPreviewViewTemplate.PART_SERIES.equals(part) ? ViewStatus.NORMAL : ViewStatus.HIDDEN)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> AO3_TRANSLATION_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.AO3_TRANSLATION_ENABLED)
            .group(ViewGroup.AO3_CARD_STYLE)
            .defaultValue(false)
            .globalOnly()
            .build();

    public static final SettingDefinition<Boolean> READER_TRANSLATION_ENABLED = SettingDefinition.<Boolean>builder(SettingKey.READER_TRANSLATION_ENABLED)
            .group(ViewGroup.OTHER_TRANSLATION)
            .defaultValue(false)
            .globalOnly()
            .build();

    // ==========================================
    // 静态初始化与重置方法
    // ==========================================

    static {
        initDefaults();
    }

    private static synchronized void initDefaults() {
        REGISTRY_BY_KEY.clear();
        REGISTRY_BY_GROUP.clear();

        // 1. 正文显示
        // Group: EFFECT_PREVIEW
        register(PREVIEW_BOX);

        // Group: APPEARANCE_STYLE
        register(FONT_SIZE);
        register(LETTER_SPACING);
        register(LINE_SPACING);
        register(PARAGRAPH_SPACING);
        register(SCREEN_HORIZONTAL_MARGIN);
        register(READER_THEME);
        register(FONT_FAMILY);
        register(PAGE_ANIMATION);
        register(PARAGRAPH_INDENT);
        register(COMMENT_PREVIEW_MAX_CHARS);

        // 2. 翻译显示 (AO3作品及各部分专属设置)
        register(AO3_WORK_TRANSLATION_NOTICE);
        register(AO3_WORK_TRANSLATION);
        register(AO3_TITLE_ENABLED);
        register(AO3_SUMMARY_ENABLED);
        register(AO3_CHAPTER_ENABLED);
        register(AO3_BODY_ENABLED);
        register(AO3_COMMENTS_ENABLED);
        register(AO3_NOTES_ENABLED);
        register(AO3_FREEFORM_TAGS_ENABLED);
        register(AO3_CHARACTER_TAGS_ENABLED);
        register(AO3_RELATIONSHIP_TAGS_ENABLED);
        register(AO3_FANDOM_ENABLED);
        register(AO3_RATING_ENABLED);
        register(AO3_WARNINGS_ENABLED);
        register(AO3_CATEGORY_ENABLED);
        register(AO3_SOURCE_DECLARATION_ENABLED);
        register(AO3_TITLE_PRESENTATION);
        register(AO3_SUMMARY_PRESENTATION);
        register(AO3_SUMMARY_BY_PARAGRAPH);
        register(AO3_CHAPTER_PRESENTATION);
        register(AO3_BODY_PRESENTATION);
        register(AO3_BODY_RETAIN_STYLES);
        register(AO3_COMMENTS_PRESENTATION);
        register(AO3_NOTES_PRESENTATION);
        register(AO3_NOTES_HIDE_HEADER);
        register(AO3_NOTES_FILTER_MEANINGLESS);
        register(AO3_FREEFORM_TAGS_PRESENTATION);
        register(AO3_CHARACTER_TAGS_PRESENTATION);
        register(AO3_RELATIONSHIP_TAGS_PRESENTATION);
        register(AO3_FANDOM_PRESENTATION);
        register(AO3_RATING_PRESENTATION);
        register(AO3_WARNINGS_PRESENTATION);
        register(AO3_CATEGORY_PRESENTATION);
        register(AO3_SOURCE_COPY_LINK);

        // 3. 翻译设置
        register(TRANS_SOURCE_LANG);
        register(TRANS_TARGET_LANG);
        register(TRANSLATION_METHOD);
        register(AI_TRANSLATION_NOTICE);
        register(AI_CONFIG);
        register(TRANS_PARA_QUALITY_TIER);
        register(TRANS_PARA_CONTEXT_WINDOW);
        register(TRANS_PARA_CONTEXT_AFTER_WINDOW);
        register(TRANS_PARA_CACHE_SCOPE);
        register(TRANS_PARA_POST_CONTEXT_SCOPE);
        register(TRANS_PARA_INCLUDE_PREV);
        register(TRANS_PARA_PREV_LIMIT);
        register(TRANS_PARA_CONCURRENT);
        register(TRANS_PROMPT);
        register(TRANS_PROMPT_BATCH_APPEND);
        register(TRANS_PROMPT_RETAIN_STYLES_APPEND);
        register(TRANS_GLOSSARY_INJECT_PROMPT);
        register(TRANS_GOOGLE_MODEL_PACK);
        register(MACHINE_TRANSLATION_SERVICE);
        register(BING_TRANSLATION_NOTICE);
        register(TRANS_GLOSSARY_PLACEHOLDER_MODE);
        register(TRANS_RATE_LIMIT);
        register(TRANS_AO3_OFFSCREEN);
        register(TRANS_AO3_WORK_BATCH_SIZE);
        register(TRANS_PARA_OFFSCREEN_COUNT);
        register(TRANS_PARA_BATCH_CHARS);
        register(TRANS_SELECT_LIMIT);

        // 8. App主题配色 (Group: APP_THEME)
        register(APP_THEME);

        // 9. 章节解析 (Group: CHAPTER_ANALYSIS)
        register(AUTO_PARSE_CHAPTERS);
        register(CHAPTER_REGEX);

        // 10. 应用缓存 (Group: APP_CACHE_OVERVIEW, TRANSLATION_CACHE, DOWNLOADED_WORKS, CHAPTER_CATALOG_CACHE)
        register(APP_CACHE_OVERVIEW);
        register(APP_CACHE_TRANSLATION);
        register(TRANS_CACHE_SIZE_MB);
        register(APP_CACHE_DOWNLOADED_WORKS);
        register(APP_CACHE_CHAPTER_CATALOG);
        register(CHAPTER_CACHE_SIZE_MB);
        register(APP_CACHE_ORPHAN_WORKS);

        // 11. 系统 (Group: SYSTEM)
        register(KEEP_SCREEN_ON);
        register(HIDE_STATUS_BAR);
        register(HIDE_NAVIGATION_BAR);
        register(VOLUME_KEY_TURN);
        register(RESUME_LAST_READING);
        register(VIEW_BLOCK_SIZE);

        // 11.1 点赞间隔设置 (Group: KUDOS_SETTINGS)
        register(KUDOS_RETRY_INTERVAL_SECONDS);
        register(SKIP_ADULT_CONTENT_WARNING);

        // 12. 搜索相关与作品卡片自定义 (Group: AO3_CARD_PREVIEW & AO3_CARD_STYLE)
        register(AO3_CARD_SELECTED_PART);

        // 1. 左上角方格组 (PART_QUADRANT)
        register(AO3_CARD_QUADRANT_CENTER);
        register(AO3_CARD_QUADRANT_HIDE);

        // 2. 作品名称 (PART_TITLE)
        register(AO3_CARD_TITLE_PRESENTATION);
        register(AO3_CARD_TITLE_CLICK_TO_ORIGINAL);
        register(AO3_CARD_TITLE_SIZE);

        // 3. 作者名称 (PART_AUTHOR)
        register(AO3_CARD_AUTHOR_SIZE);
        register(AO3_CARD_AUTHOR_HIDE_BY);
        register(AO3_CARD_AUTHOR_SHOW_RESTRICTED);

        // 4. 右上角日期 (PART_DATE)
        register(AO3_CARD_DATE_FORMAT);
        register(AO3_CARD_DATE_HIDE);

        // 5. 同人圈标签组 (PART_FANDOM)
        register(AO3_CARD_FANDOM_PRESENTATION);
        register(AO3_CARD_FANDOM_CLICK_TO_ORIGINAL);
        register(AO3_CARD_FANDOM_SIZE);

        // 6. 标签组 (PART_TAGS)
        register(AO3_CARD_TAGS_SIZE);
        register(AO3_CARD_TAGS_CLICK_TO_ORIGINAL);
        register(AO3_CARD_TAGS_SUB_TYPE);
        register(AO3_CARD_TAGS_WARNING_PRESENTATION);
        register(AO3_CARD_TAGS_WARNING_BOLD);
        register(AO3_CARD_TAGS_WARNING_HIDE);
        register(AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION);
        register(AO3_CARD_TAGS_CHARACTER_PRESENTATION);
        register(AO3_CARD_TAGS_FREEFORM_PRESENTATION);

        // 7. 简介 (PART_SUMMARY)
        register(AO3_CARD_SUMMARY_PRESENTATION);
        register(AO3_CARD_SUMMARY_CLICK_TO_ORIGINAL);
        register(AO3_CARD_SUMMARY_RETAIN_STYLES);
        register(AO3_CARD_SUMMARY_SIZE);
        register(AO3_CARD_SUMMARY_LETTER_SPACING);
        register(AO3_CARD_SUMMARY_LINE_SPACING);
        register(AO3_CARD_SUMMARY_PARAGRAPH_SPACING);
        register(AO3_CARD_SUMMARY_ORIG_TRANS_SPACING);
        register(AO3_CARD_SUMMARY_FONT_FAMILY);

        // 8. 元信息组 (PART_STATS)
        register(AO3_CARD_STATS_PRESENTATION);
        register(AO3_CARD_STATS_HIDE);

        // 9. 系列信息 (PART_SERIES)
        register(AO3_CARD_SERIES_PRESENTATION);
        register(AO3_CARD_SERIES_CLICKABLE);
        register(AO3_CARD_SERIES_HIDE);
        register(AO3_SERIES_TITLE_PRESENTATION);
        register(AO3_SERIES_DESC_PRESENTATION);
        register(AO3_SERIES_DESC_RETAIN_STYLES);
        register(AO3_SERIES_META_PRESENTATION);

        // AO3 列表与系列全局翻译总开关
        register(AO3_TRANSLATION_ENABLED);
        // 阅读器全局翻译开关状态记忆
        register(READER_TRANSLATION_ENABLED);
    }

    /**
     * 重置注册表到预设默认状态（供测试或重新初始化使用）
     */
    public static synchronized void resetToDefaults() {
        initDefaults();
    }

    private SettingDefinitions() {
    }

    /**
     * 注册设置项元数据
     *
     * @param definition 设置项定义
     */
    public static synchronized void register(SettingDefinition<?> definition) {
        register(definition, true);
    }

    public static synchronized void register(SettingDefinition<?> definition, boolean addToGroup) {
        if (definition == null) return;
        REGISTRY_BY_KEY.put(definition.getKey(), definition);

        if (addToGroup && definition.getGroup() != null) {
            ViewGroup viewGroup = definition.getGroup();
            List<SettingDefinition<?>> list = REGISTRY_BY_GROUP.computeIfAbsent(viewGroup, k -> new ArrayList<>());
            if (!list.contains(definition)) {
                list.add(definition);
            }
        }
    }

    /**
     * 根据 Group 小分类获取该分类下所有设置项元数据列表
     * 前端设置页面通过此方法获取当前分类需要显示的全部设置项
     *
     * @param viewGroup Group 小分类枚举
     * @return 属于该 Group 的设置项元数据不可变列表
     */
    public static List<SettingDefinition<?>> getByGroup(ViewGroup viewGroup) {
        List<SettingDefinition<?>> list = REGISTRY_BY_GROUP.get(viewGroup);
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<>(list));
    }

    /**
     * 根据 Group 小分类获取该分类下所有声明了依赖关系的设置项元数据列表
     *
     * @param viewGroup Group 小分类枚举
     * @return 存在依赖关系的设置项元数据不可变列表
     */
    public static List<SettingDefinition<?>> getByGroupAndHasDependencies(ViewGroup viewGroup) {
        List<SettingDefinition<?>> list = getByGroup(viewGroup);
        if (list.isEmpty()) {
            return Collections.emptyList();
        }
        List<SettingDefinition<?>> filtered = new ArrayList<>();
        for (SettingDefinition<?> def : list) {
            if (def.hasDependencies()) {
                filtered.add(def);
            }
        }
        return Collections.unmodifiableList(filtered);
    }

    /**
     * getByGroupAndHasDependencies 的别名方法，便于语义化调用
     */
    public static List<SettingDefinition<?>> getByGroupWithDependencies(ViewGroup viewGroup) {
        return getByGroupAndHasDependencies(viewGroup);
    }

    /**
     * 根据设置项独一无二的 SettingKey 枚举检索设置项定义
     *
     * @param key 设置项 SettingKey
     * @return 对应的 SettingDefinition 实例，未找到返回 null
     */
    public static SettingDefinition<?> getByKey(SettingKey key) {
        if (key == null) return null;
        return REGISTRY_BY_KEY.get(key);
    }

    /**
     * 读取布尔类型设置项的 Schema 默认值；若未找到或非布尔类型则回退到 fallback。
     */
    public static boolean getBooleanDefault(SettingKey key, boolean fallback) {
        SettingDefinition<?> def = getByKey(key);
        if (def != null && def.getDefaultValue() instanceof Boolean) {
            return (Boolean) def.getDefaultValue();
        }
        return fallback;
    }

    /**
     * 根据设置项字符串凭据检索设置项定义
     *
     * @param key 设置项 key 字符串
     * @return 对应的 SettingDefinition 实例，未找到返回 null
     */
    public static SettingDefinition<?> getByKey(String key) {
        return getByKey(SettingKey.fromKey(key));
    }

    /**
     * 根据 SettingKey 凭据及类型进行类型安全检索
     *
     * @param key   设置项 SettingKey
     * @param clazz 值类型 Class
     * @param <T>   值类型
     * @return 强类型 SettingDefinition 实例
     */
    @SuppressWarnings("unchecked")
    public static <T> SettingDefinition<T> getByKey(SettingKey key, Class<T> clazz) {
        SettingDefinition<?> definition = getByKey(key);
        if (definition == null) {
            return null;
        }
        if (definition.getDefaultValue() == null || clazz.isInstance(definition.getDefaultValue())
                || (clazz == ThemeType.class && definition.getDefaultValue() instanceof ThemeSetting)) {
            return (SettingDefinition<T>) definition;
        }
        throw new ClassCastException("SettingDefinition for key '" + key + "' has default value of type "
                + definition.getDefaultValue().getClass().getName() + ", expected " + clazz.getName());
    }

    /**
     * 根据字符串 key 凭据及类型进行类型安全检索
     *
     * @param key   设置项 key 字符串
     * @param clazz 值类型 Class
     * @param <T>   值类型
     * @return 强类型 SettingDefinition 实例
     */
    public static <T> SettingDefinition<T> getByKey(String key, Class<T> clazz) {
        return getByKey(SettingKey.fromKey(key), clazz);
    }

    /**
     * 获取所有已注册的设置项元数据列表
     */
    public static List<SettingDefinition<?>> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(REGISTRY_BY_KEY.values()));
    }
}
