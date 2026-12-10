package io.github.lecret4.zreader.settings.definition;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewGroup;

import java.io.Serializable;
import java.util.Arrays;
import java.util.List;

/**
 * 设置中心二级分类枚举 (SettingsCategory)
 * <p>
 * 遵循高内聚 Schema 架构：
 * 每一个分类定义明确的标题、视觉图标与所承载的 Group 分组列表。
 * 前端依托 GenericSettingsSubPage 实现单页面驱动任意数量二级页面。
 */
public enum SettingsCategory implements Serializable {

    TEXT_DISPLAY(
            R.string.settings_cat_text_display_title,
            R.string.settings_cat_text_display_desc,
            R.drawable.ic_menu_book,
            Arrays.asList(ViewGroup.EFFECT_PREVIEW, ViewGroup.APPEARANCE_STYLE, ViewGroup.READER_BACKGROUND, ViewGroup.READER_INTERACTION)
    ),

    TRANS_DISPLAY_STYLE(
            R.string.settings_cat_trans_display_title,
            R.string.settings_cat_trans_display_desc,
            R.drawable.ic_translate,
            Arrays.asList(ViewGroup.AO3_WORK_NOTICE, ViewGroup.AO3_WORK)
    ),

    AI_CONFIG(
            R.string.settings_cat_ai_config_title,
            R.string.settings_cat_ai_config_desc,
            R.drawable.ic_tune,
            Arrays.asList(
                    ViewGroup.TRANSLATION_LANGUAGE,
                    ViewGroup.TRANSLATION_METHOD,
                    ViewGroup.AI_TRANSLATION_NOTICE,
                    ViewGroup.AI_TRANSLATION_PROVIDER,
                    ViewGroup.TRANSLATION_QUALITY,
                    ViewGroup.TRANSLATION_PROMPTS,
                    ViewGroup.LOCAL_TRANSLATION_PROVIDER,
                    ViewGroup.MACHINE_TRANSLATION_SERVICE,
                    ViewGroup.OTHER_TRANSLATION
            )
    ),

    SEARCH(
            R.string.settings_cat_search_title,
            R.string.settings_cat_search_desc,
            R.drawable.ic_nav_ao3,
            Arrays.asList(ViewGroup.AO3_CARD_PREVIEW, ViewGroup.AO3_CARD_STYLE)
    ),

    APP_CACHE(
            R.string.settings_cat_app_cache_title,
            R.string.settings_cat_app_cache_desc,
            R.drawable.ic_delete,
            Arrays.asList(
                    ViewGroup.APP_CACHE_OVERVIEW,
                    ViewGroup.TRANSLATION_CACHE,
                    ViewGroup.NETWORK_RESPONSE_CACHE,
                    ViewGroup.DOWNLOADED_WORKS,
                    ViewGroup.ORPHAN_WORKS
            )
    ),

    SYSTEM(
            R.string.settings_cat_system_title,
            R.string.settings_cat_system_desc,
            R.drawable.ic_settings,
            Arrays.asList(ViewGroup.SYSTEM, ViewGroup.APP_THEME, ViewGroup.KUDOS_SETTINGS, ViewGroup.AO3_SEARCH_SETTINGS, ViewGroup.NETWORK_CACHE_SETTINGS)
    );

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final int iconResId;
    private final List<ViewGroup> viewGroups;

    SettingsCategory(@StringRes int titleRes,
                     @StringRes int subtitleRes,
                     int iconResId,
                     List<ViewGroup> viewGroups) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.iconResId = iconResId;
        this.viewGroups = viewGroups;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    public String getTitle(@NonNull Context context) {
        return context.getString(titleRes);
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getSubtitle(@NonNull Context context) {
        return context.getString(subtitleRes);
    }

    public int getIconResId() {
        return iconResId;
    }

    public List<ViewGroup> getGroups() {
        return viewGroups;
    }
}
