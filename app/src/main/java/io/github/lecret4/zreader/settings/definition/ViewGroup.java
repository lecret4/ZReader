package io.github.lecret4.zreader.settings.definition;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

/**
 * 设置项所属的小分类 Group
 * 统一对应设置架构下的各个小分组与卡片分区
 */
public enum ViewGroup {

    // 1. 正文显示
    EFFECT_PREVIEW(R.string.settings_group_effect_preview),
    APPEARANCE_STYLE(R.string.settings_group_appearance_style),
    READER_BACKGROUND(R.string.settings_group_reader_background),
    READER_INTERACTION(R.string.settings_group_reader_interaction),

    // 2. 翻译显示 (AO3作品及其各部分专属ViewGroup)
    AO3_WORK_NOTICE(R.string.settings_group_ao3_work_notice),
    AO3_WORK(R.string.settings_group_ao3_work),
    AO3_TITLE(R.string.settings_group_ao3_title),
    AO3_SUMMARY(R.string.settings_group_ao3_summary),
    AO3_CHAPTER_NAME(R.string.settings_group_ao3_chapter_name),
    AO3_BODY(R.string.settings_group_ao3_body),
    AO3_COMMENTS(R.string.settings_group_ao3_comments),
    AO3_AUTHOR_NOTES(R.string.settings_group_ao3_author_notes),
    AO3_FREEFORM_TAGS(R.string.settings_group_ao3_freeform_tags),
    AO3_CHARACTER_TAGS(R.string.settings_group_ao3_character_tags),
    AO3_RELATIONSHIP_TAGS(R.string.settings_group_ao3_relationship_tags),
    AO3_FANDOM(R.string.settings_group_ao3_fandom),
    AO3_RATING(R.string.settings_group_ao3_rating),
    AO3_WARNINGS(R.string.settings_group_ao3_warnings),
    AO3_CATEGORY(R.string.settings_group_ao3_category),
    AO3_SOURCE_DECLARATION(R.string.settings_group_ao3_source_declaration),

    // 3. 翻译设置
    TRANSLATION_METHOD(R.string.settings_group_translation_method),
    AI_TRANSLATION_NOTICE(R.string.settings_group_ai_translation_notice),
    AI_TRANSLATION_PROVIDER(R.string.settings_group_ai_translation_provider),
    LOCAL_TRANSLATION_PROVIDER(R.string.settings_group_local_translation_provider),
    MACHINE_TRANSLATION_SERVICE(R.string.settings_group_machine_translation_service),

    // 4. 翻译语言
    TRANSLATION_LANGUAGE(R.string.settings_group_translation_language),

    // 5. 翻译质量
    TRANSLATION_QUALITY(R.string.settings_group_translation_quality),

    // 6. 翻译提示词
    TRANSLATION_PROMPTS(R.string.settings_group_translation_prompts),

    // 7. 其它翻译设置
    OTHER_TRANSLATION(R.string.settings_group_other_translation),

    // 8. App主题配色
    APP_THEME(R.string.settings_group_app_theme),

    // 10. 应用缓存
    APP_CACHE_OVERVIEW(R.string.settings_group_app_cache_overview),
    TRANSLATION_CACHE(R.string.settings_group_translation_cache),
    DOWNLOADED_WORKS(R.string.settings_group_downloaded_works),
    NETWORK_RESPONSE_CACHE(R.string.settings_group_network_response_cache),
    ORPHAN_WORKS(R.string.settings_group_orphan_works),

    // 11. 系统
    SYSTEM(R.string.settings_group_system),
    KUDOS_SETTINGS(R.string.settings_group_kudos_settings),
    AO3_SEARCH_SETTINGS(R.string.settings_group_search_settings),
    NETWORK_CACHE_SETTINGS(R.string.settings_group_network_cache_settings),

    // 12. 搜索相关与作品卡片自定义
    AO3_CARD_PREVIEW(R.string.settings_group_ao3_card_preview),
    AO3_CARD_STYLE(R.string.settings_group_ao3_card_style);

    public static final ViewGroup TEXT_DISPLAY = APPEARANCE_STYLE;
    public static final ViewGroup ADVANCED_TRANSLATION = OTHER_TRANSLATION;
    public static final ViewGroup PARAGRAPH_TRANSLATION = TRANSLATION_QUALITY;
    public static final ViewGroup SELECTION_TRANSLATION = OTHER_TRANSLATION;
    public static final ViewGroup READING_PREFERENCE = SYSTEM;
    public static final ViewGroup AI_CONFIG = AI_TRANSLATION_PROVIDER;

    @StringRes
    private final int displayNameRes;

    ViewGroup(@StringRes int displayNameRes) {
        this.displayNameRes = displayNameRes;
    }

    @StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    public String getDisplayName(@NonNull Context context) {
        return context.getString(displayNameRes);
    }

    @Override
    public String toString() {
        return name();
    }
}
