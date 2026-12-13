package io.github.lecret4.zreader.settings.definition;

/**
 * 设置项唯一凭据枚举 (SettingKey)
 * 统一管理所有设置 Key 凭据，彻底杜绝分散的静态字符串常量定义。
 */
public enum SettingKey {

    // 效果实时预览 (Group: EFFECT_PREVIEW)
    PREVIEW_BOX("preview_box"),

    // 外观与排版样式 (Group: APPEARANCE_STYLE)
    FONT_SIZE("font_size"),
    FONT_WEIGHT("font_weight"),
    LETTER_SPACING("letter_spacing"),
    LINE_SPACING("line_spacing"),
    PARAGRAPH_SPACING("paragraph_spacing"),
    ORIG_TRANS_SPACING("orig_trans_spacing"),
    SCREEN_HORIZONTAL_MARGIN("screen_horizontal_margin"),
    READER_THEME("reader_theme"),
    READER_BG_IMAGE("reader_bg_image"),
    READER_BG_OVERLAY_ALPHA("reader_bg_overlay_alpha"),
    FONT_FAMILY("font_family"),
    PAGE_ANIMATION("page_animation"),
    PARAGRAPH_INDENT("paragraph_indent"),
    COMMENT_PREVIEW_MAX_CHARS("comment_preview_max_chars"),

    // 翻译服务提供商 (Group: AI_CONFIG)
    TRANS_GOOGLE_MODEL_PACK("trans_google_model_pack"),
    AI_CONFIG("ai_config"),
    TRANSLATION_METHOD("translation_method"),
    AI_TRANSLATION_NOTICE("ai_translation_notice"),
    MACHINE_TRANSLATION_SERVICE("machine_translation_service"),
    BING_TRANSLATION_NOTICE("bing_translation_notice"),
    TRANS_GLOSSARY_PLACEHOLDER_MODE("trans_glossary_placeholder_mode"),

    // 翻译语言设置 (Group: TRANSLATION_LANGUAGE)
    TRANS_SOURCE_LANG("trans_source_lang"),
    TRANS_TARGET_LANG("trans_target_lang"),
    TRANS_RATE_LIMIT("trans_rate_limit"),
    TRANS_AO3_OFFSCREEN("trans_ao3_offscreen"),
    TRANS_AO3_WORK_BATCH_SIZE("trans_ao3_work_batch_size"),

    // AO3 作品翻译 (Group: AO3_WORK 及各部分子 Group)
    AO3_WORK_TRANSLATION_NOTICE("ao3_work_translation_notice"),
    AO3_WORK_TRANSLATION("ao3_work_translation"),
    AO3_TITLE_ENABLED("ao3_title_enabled"),
    AO3_SUMMARY_ENABLED("ao3_summary_enabled"),
    AO3_CHAPTER_ENABLED("ao3_chapter_enabled"),
    AO3_BODY_ENABLED("ao3_body_enabled"),
    AO3_COMMENTS_ENABLED("ao3_comments_enabled"),
    AO3_NOTES_ENABLED("ao3_notes_enabled"),
    AO3_FREEFORM_TAGS_ENABLED("ao3_freeform_tags_enabled"),
    AO3_CHARACTER_TAGS_ENABLED("ao3_character_tags_enabled"),
    AO3_RELATIONSHIP_TAGS_ENABLED("ao3_relationship_tags_enabled"),
    AO3_FANDOM_ENABLED("ao3_fandom_enabled"),
    AO3_RATING_ENABLED("ao3_rating_enabled"),
    AO3_WARNINGS_ENABLED("ao3_warnings_enabled"),
    AO3_CATEGORY_ENABLED("ao3_category_enabled"),
    AO3_SOURCE_DECLARATION_ENABLED("ao3_source_declaration_enabled"),
    AO3_TITLE_PRESENTATION("ao3_title_presentation"),
    AO3_SUMMARY_PRESENTATION("ao3_summary_presentation"),
    AO3_SUMMARY_BY_PARAGRAPH("ao3_summary_by_paragraph"),
    AO3_CHAPTER_PRESENTATION("ao3_chapter_presentation"),
    AO3_BODY_PRESENTATION("ao3_body_presentation"),
    AO3_BODY_RETAIN_STYLES("ao3_body_retain_styles"),
    AO3_COMMENTS_PRESENTATION("ao3_comments_presentation"),
    AO3_NOTES_PRESENTATION("ao3_notes_presentation"),
    AO3_NOTES_HIDE_HEADER("ao3_notes_hide_header"),
    AO3_NOTES_FILTER_MEANINGLESS("ao3_notes_filter_meaningless"),
    AO3_FREEFORM_TAGS_PRESENTATION("ao3_freeform_tags_presentation"),
    AO3_CHARACTER_TAGS_PRESENTATION("ao3_character_tags_presentation"),
    AO3_RELATIONSHIP_TAGS_PRESENTATION("ao3_relationship_tags_presentation"),
    AO3_FANDOM_PRESENTATION("ao3_fandom_presentation"),
    AO3_RATING_PRESENTATION("ao3_rating_presentation"),
    AO3_WARNINGS_PRESENTATION("ao3_warnings_presentation"),
    AO3_CATEGORY_PRESENTATION("ao3_category_presentation"),
    AO3_SOURCE_COPY_LINK("ao3_source_copy_link"),

    // 段落翻译 (Group: PARAGRAPH_TRANSLATION)
    TRANS_PARA_QUALITY_TIER("trans_para_quality_tier"),
    TRANS_PARA_CONTEXT_WINDOW("trans_para_context_window"),
    TRANS_PARA_CONTEXT_AFTER_WINDOW("trans_para_context_after_window"),
    TRANS_PARA_CACHE_SCOPE("trans_para_cache_scope"),
    TRANS_PARA_POST_CONTEXT_SCOPE("trans_para_post_context_scope"),
    TRANS_PARA_INCLUDE_PREV("trans_para_include_prev"),
    TRANS_PARA_PREV_LIMIT("trans_para_prev_limit"),
    TRANS_PARA_CONCURRENT("trans_para_concurrent"),
    TRANS_PROMPT("trans_prompt"),
    TRANS_PROMPT_BATCH_APPEND("trans_prompt_batch_append"),
    TRANS_PROMPT_RETAIN_STYLES_APPEND("trans_prompt_retain_styles_append"),
    TRANS_GLOSSARY_INJECT_PROMPT("trans_glossary_inject_prompt"),
    TRANS_PARA_OFFSCREEN_COUNT("trans_para_offscreen_count"),
    TRANS_PARA_BATCH_CHARS("trans_para_batch_chars"),

    // 划词翻译 (Group: SELECTION_TRANSLATION)
    TRANS_SELECT_LIMIT("trans_select_limit"),

    // APP 主题配色 (Group: APP_THEME)
    APP_THEME("app_theme"),

    // 阅读偏好与交互 (Group: READING_PREFERENCE)
    APP_LANGUAGE("app_language"),
    APP_BRIGHTNESS("app_brightness"),
    KEEP_SCREEN_ON("keep_screen_on"),
    HIDE_STATUS_BAR("hide_status_bar"),
    TRANSPARENT_STATUS_BAR("transparent_status_bar"),
    HIDE_NAVIGATION_BAR("hide_navigation_bar"),
    VOLUME_KEY_TURN("volume_key_turn"),
    RESUME_LAST_READING("resume_last_reading"),

    // 点赞间隔设置 (Group: KUDOS_SETTINGS)
    KUDOS_RETRY_INTERVAL_SECONDS("kudos_retry_interval_seconds"),
    SKIP_ADULT_CONTENT_WARNING("skip_adult_content_warning"),

    // 搜索设置 (Group: AO3_SEARCH_SETTINGS)
    AO3_FILTER_HISTORY_LIMIT("ao3_filter_history_limit"),
    AO3_FILTER_HISTORY_SEARCH_IMMEDIATELY("ao3_filter_history_search_immediately"),
    AO3_FILTER_HISTORY_ACTIVE_TAB("ao3_filter_history_active_tab"),

    // 阅读器章节正则规则（仅阅读器目录抽屉内使用）
    CHAPTER_REGEX("chapter_regex"),

    // 应用缓存专属卡片设置项
    APP_CACHE_OVERVIEW("app_cache_overview"),
    APP_CACHE_TRANSLATION("app_cache_translation"),
    TRANS_CACHE_SIZE_MB("trans_cache_size_mb"),
    APP_CACHE_DOWNLOADED_WORKS("app_cache_downloaded_works"),
    APP_CACHE_NETWORK_RESPONSE("app_cache_network_response"),
    AO3_NETWORK_CACHE_SIZE_MB("ao3_network_cache_size_mb"),
    APP_CACHE_ORPHAN_WORKS("app_cache_orphan_works"),

    // AO3 网络缓存时效设置 (Group: NETWORK_CACHE_SETTINGS)
    AO3_CACHE_SHORT_TTL_MINUTES("ao3_cache_short_ttl_minutes"),
    AO3_CACHE_LONG_TTL_MINUTES("ao3_cache_long_ttl_minutes"),

    // AO3 作品卡片样式自定义与预览联动 (Group: AO3_CARD_PREVIEW / AO3_CARD_STYLE)
    AO3_CARD_SELECTED_PART("ao3_card_selected_part"),
    AO3_CARD_SUB_TYPE("ao3_card_sub_type"),
    AO3_CARD_FOLLOW_APP_THEME("ao3_card_follow_app_theme"),
    AO3_BROWSE_THEME("ao3_browse_theme"),
    AO3_CARD_BG_IMAGE("ao3_card_bg_image"),
    AO3_CARD_OPACITY("ao3_card_opacity"),
    AO3_CARD_HIDE_BORDER("ao3_card_hide_border"),
    AO3_CARD_BORDER_OPACITY("ao3_card_border_opacity"),
    AO3_CARD_FONT_FAMILY("ao3_card_font_family"),
    AO3_CARD_FONT_SIZE("ao3_card_font_size"),
    AO3_CARD_FONT_WEIGHT("ao3_card_font_weight"),
    AO3_CARD_LETTER_SPACING("ao3_card_letter_spacing"),
    AO3_CARD_HORIZONTAL_MARGIN("ao3_card_horizontal_margin"),
    AO3_CARD_VERTICAL_SPACING("ao3_card_vertical_spacing"),
    AO3_BROWSE_FULLSCREEN_ENTER_MODES("ao3_browse_fullscreen_enter_modes"),
    AO3_BROWSE_FULLSCREEN_EXIT_MODES("ao3_browse_fullscreen_exit_modes"),
    AO3_BROWSE_FULLSCREEN_HIDE_STATUS_BAR("ao3_browse_fullscreen_hide_status_bar"),
    AO3_BROWSE_FULLSCREEN_TRANSPARENT_STATUS_BAR("ao3_browse_fullscreen_transparent_status_bar"),
    AO3_BROWSE_FULLSCREEN_HIDE_NAV_BAR("ao3_browse_fullscreen_hide_nav_bar"),
    AO3_BROWSE_FULLSCREEN_KEEP_BG_SCALED("ao3_browse_fullscreen_keep_bg_scaled"),
    AO3_CARD_ACTIONS_SIZE_OFFSET("ao3_card_actions_size_offset"),
    AO3_CARD_ACTIONS_OPACITY("ao3_card_actions_opacity"),
    AO3_CARD_ACTIONS_LEFT_CLICK_ACTION("ao3_card_actions_left_click_action"),
    AO3_CARD_ACTIONS_LEFT_LONG_PRESS_ACTION("ao3_card_actions_left_long_press_action"),
    AO3_CARD_ACTIONS_RIGHT_CLICK_ACTION("ao3_card_actions_right_click_action"),
    AO3_CARD_ACTIONS_RIGHT_LONG_PRESS_ACTION("ao3_card_actions_right_long_press_action"),
    AO3_CARD_ACTIONS_LINK_TARGET("ao3_card_actions_link_target"),
    AO3_CARD_ACTIONS_BROWSER_PACKAGE("ao3_card_actions_browser_package"),
    AO3_CARD_OFFICIAL_LINK_TEMPLATE("ao3_card_official_link_template"),
    AO3_CARD_TAGS_SUB_TYPE("ao3_card_tags_sub_type"),

    // 1. 左上角方格组 (PART_QUADRANT)
    AO3_CARD_QUADRANT_CENTER("ao3_card_quadrant_center"),
    AO3_CARD_QUADRANT_HIDE("ao3_card_quadrant_hide"),

    // 2. 作品名称 (PART_TITLE)
    AO3_CARD_TITLE_PRESENTATION("ao3_card_title_presentation"),
    AO3_CARD_TITLE_CLICK_ACTION("ao3_card_title_click_action"),
    AO3_CARD_TITLE_LONG_PRESS_ACTION("ao3_card_title_long_press_action"),
    AO3_CARD_TITLE_SIZE_OFFSET("ao3_card_title_size_offset"),

    // 3. 作者名称 (PART_AUTHOR)
    AO3_CARD_AUTHOR_SIZE_OFFSET("ao3_card_author_size_offset"),
    AO3_CARD_AUTHOR_HIDE_BY("ao3_card_author_hide_by"),
    AO3_CARD_AUTHOR_SHOW_RESTRICTED("ao3_card_author_show_restricted"),
    AO3_CARD_AUTHOR_CLICK_ACTION("ao3_card_author_click_action"),
    AO3_CARD_AUTHOR_LONG_PRESS_ACTION("ao3_card_author_long_press_action"),

    // 4. 右上角日期 (PART_DATE)
    AO3_CARD_DATE_FORMAT("ao3_card_date_format"),
    AO3_CARD_DATE_SIZE_OFFSET("ao3_card_date_size_offset"),
    AO3_CARD_DATE_HIDE("ao3_card_date_hide"),

    // 5. 同人圈标签组 (PART_FANDOM)
    AO3_CARD_FANDOM_PRESENTATION("ao3_card_fandom_presentation"),
    AO3_CARD_FANDOM_CLICK_ACTION("ao3_card_fandom_click_action"),
    AO3_CARD_FANDOM_LONG_PRESS_ACTION("ao3_card_fandom_long_press_action"),
    AO3_CARD_FANDOM_SIZE_OFFSET("ao3_card_fandom_size_offset"),

    // 6. 标签组 (PART_TAGS)
    AO3_CARD_TAGS_SIZE_OFFSET("ao3_card_tags_size_offset"),
    AO3_CARD_TAGS_CLICK_ACTION("ao3_card_tags_click_action"),
    AO3_CARD_TAGS_LONG_PRESS_ACTION("ao3_card_tags_long_press_action"),
    AO3_CARD_TAGS_WARNING_PRESENTATION("ao3_card_tags_warning_presentation"),
    AO3_CARD_TAGS_WARNING_BOLD("ao3_card_tags_warning_bold"),
    AO3_CARD_TAGS_WARNING_HIDE("ao3_card_tags_warning_hide"),
    AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION("ao3_card_tags_relationship_presentation"),
    AO3_CARD_TAGS_CHARACTER_PRESENTATION("ao3_card_tags_character_presentation"),
    AO3_CARD_TAGS_FREEFORM_PRESENTATION("ao3_card_tags_freeform_presentation"),

    // 7. 简介 (PART_SUMMARY)
    AO3_CARD_SUMMARY_PRESENTATION("ao3_card_summary_presentation"),
    AO3_CARD_SUMMARY_CLICK_ACTION("ao3_card_summary_click_action"),
    AO3_CARD_SUMMARY_LONG_PRESS_ACTION("ao3_card_summary_long_press_action"),
    AO3_CARD_SUMMARY_RETAIN_STYLES("ao3_card_summary_retain_styles"),
    AO3_CARD_SUMMARY_SIZE_OFFSET("ao3_card_summary_size_offset"),
    AO3_CARD_SUMMARY_LETTER_SPACING("ao3_card_summary_letter_spacing"),
    AO3_CARD_SUMMARY_LINE_SPACING("ao3_card_summary_line_spacing"),
    AO3_CARD_SUMMARY_PARAGRAPH_SPACING("ao3_card_summary_paragraph_spacing"),
    AO3_CARD_SUMMARY_ORIG_TRANS_SPACING("ao3_card_summary_orig_trans_spacing"),

    // 8. 元信息组 (PART_STATS)
    AO3_CARD_STATS_PRESENTATION("ao3_card_stats_presentation"),
    AO3_CARD_STATS_SIZE_OFFSET("ao3_card_stats_size_offset"),
    AO3_CARD_STATS_HIDE("ao3_card_stats_hide"),

    // 9. 系列信息 (PART_SERIES)
    AO3_CARD_SERIES_PRESENTATION("ao3_card_series_presentation"),
    AO3_CARD_SERIES_CLICK_ACTION("ao3_card_series_click_action"),
    AO3_CARD_SERIES_LONG_PRESS_ACTION("ao3_card_series_long_press_action"),
    AO3_CARD_SERIES_SIZE_OFFSET("ao3_card_series_size_offset"),
    AO3_CARD_SERIES_HIDE("ao3_card_series_hide"),
    AO3_SERIES_TITLE_PRESENTATION("ao3_series_title_presentation"),
    AO3_SERIES_DESC_PRESENTATION("ao3_series_desc_presentation"),
    AO3_SERIES_DESC_RETAIN_STYLES("ao3_series_desc_retain_styles"),
    AO3_SERIES_META_PRESENTATION("ao3_series_meta_presentation"),

    // AO3 列表与系列全局翻译总开关
    AO3_TRANSLATION_ENABLED("ao3_translation_enabled"),

    // 阅读器全局翻译开关状态记忆
    READER_TRANSLATION_ENABLED("reader_translation_enabled");

    private static final SettingKey[] ALL_VALUES = values();
    private static final java.util.Map<String, SettingKey> LOOKUP_MAP;

    static {
        java.util.Map<String, SettingKey> map = new java.util.HashMap<>(ALL_VALUES.length * 4);
        for (SettingKey k : ALL_VALUES) {
            map.put(k.key.toLowerCase(java.util.Locale.ROOT), k);
            map.put(k.name().toLowerCase(java.util.Locale.ROOT), k);
        }
        LOOKUP_MAP = java.util.Collections.unmodifiableMap(map);
    }

    public static final int COUNT = ALL_VALUES.length;

    private final String key;

    SettingKey(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }

    public String getKeyName() {
        return key;
    }

    public String getPrefKey() {
        return "pref_" + key;
    }

    public static SettingKey fromKey(String key) {
        if (key == null) return null;
        if (key.startsWith("pref_")) {
            key = key.substring(5);
        }
        return LOOKUP_MAP.get(key.toLowerCase(java.util.Locale.ROOT));
    }
}
