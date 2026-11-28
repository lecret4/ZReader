package io.github.lecret4.zreader.translation.dictionary;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.translation.model.Language;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 静态本地翻译字典 (StaticDictionary)
 * 负责将 AO3 英文固定枚举/元数据/Preview 标签查表映射至 {@code strings*.xml} 字符串资源引用，
 * 再按目标译文语言（targetLanguage）解析为最终译文；当不需要翻译或目标语为英语时保留英文原文。
 */
public final class StaticDictionary {

    private static final Map<String, Integer> RATING_RES = new HashMap<>();
    private static final Map<String, Integer> WARNING_RES = new HashMap<>();
    private static final Map<String, Integer> CATEGORY_RES = new HashMap<>();
    private static final Map<String, Integer> LANGUAGE_RES = new HashMap<>();
    private static final Map<String, Integer> DT_LABEL_RES = new HashMap<>();
    private static final Map<String, Integer> STATS_KEY_RES = new HashMap<>();
    private static final Map<String, Integer> MOCK_PREVIEW_RES = new HashMap<>();

    static {
        // 1. Rating (分级)
        RATING_RES.put("explicit", R.string.ao3_dict_rating_explicit);
        RATING_RES.put("mature", R.string.ao3_dict_rating_mature);
        RATING_RES.put("teen and up audiences", R.string.ao3_dict_rating_teen);
        RATING_RES.put("general audiences", R.string.ao3_dict_rating_general);
        RATING_RES.put("not rated", R.string.ao3_dict_rating_not_rated);
        RATING_RES.put("e", R.string.ao3_dict_rating_explicit);
        RATING_RES.put("m", R.string.ao3_dict_rating_mature);
        RATING_RES.put("t", R.string.ao3_dict_rating_teen);
        RATING_RES.put("g", R.string.ao3_dict_rating_general);

        // 2. Archive Warnings (官方警告)
        WARNING_RES.put("choose not to use archive warnings", R.string.ao3_dict_warning_chose_not_to_warn);
        WARNING_RES.put("creator chose not to use archive warnings", R.string.ao3_dict_warning_chose_not_to_warn);
        WARNING_RES.put("graphic depictions of violence", R.string.ao3_dict_warning_graphic_violence);
        WARNING_RES.put("major character death", R.string.ao3_dict_warning_major_death);
        WARNING_RES.put("no archive warnings apply", R.string.ao3_dict_warning_no_warnings_apply);
        WARNING_RES.put("rape/non-con", R.string.ao3_dict_warning_rape_non_con);
        WARNING_RES.put("underage", R.string.ao3_dict_warning_underage);

        // 3. Category (取向分类)
        CATEGORY_RES.put("f/f", R.string.ao3_dict_cat_ff);
        CATEGORY_RES.put("f/m", R.string.ao3_dict_cat_fm);
        CATEGORY_RES.put("m/m", R.string.ao3_dict_cat_mm);
        CATEGORY_RES.put("multi", R.string.ao3_dict_cat_multi);
        CATEGORY_RES.put("other", R.string.ao3_dict_cat_other);
        CATEGORY_RES.put("gen", R.string.ao3_dict_cat_gen);

        // 4. Common Languages (常用语言)
        LANGUAGE_RES.put("english", R.string.ao3_dict_lang_english);
        LANGUAGE_RES.put("chinese", R.string.ao3_dict_lang_chinese);
        LANGUAGE_RES.put("chinese - simplified", R.string.ao3_dict_lang_zh_cn);
        LANGUAGE_RES.put("chinese - traditional", R.string.ao3_dict_lang_zh_tw);
        LANGUAGE_RES.put("japanese", R.string.ao3_dict_lang_japanese);
        LANGUAGE_RES.put("korean", R.string.ao3_dict_lang_korean);
        LANGUAGE_RES.put("french", R.string.ao3_dict_lang_french);
        LANGUAGE_RES.put("german", R.string.ao3_dict_lang_german);
        LANGUAGE_RES.put("spanish", R.string.ao3_dict_lang_spanish);
        LANGUAGE_RES.put("russian", R.string.ao3_dict_lang_russian);
        LANGUAGE_RES.put("italian", R.string.ao3_dict_lang_italian);

        // 5. Stats Keys (作品统计子项)
        STATS_KEY_RES.put("published", R.string.ao3_dict_stats_published);
        STATS_KEY_RES.put("updated", R.string.ao3_dict_stats_updated);
        STATS_KEY_RES.put("words", R.string.ao3_dict_stats_words);
        STATS_KEY_RES.put("chapters", R.string.ao3_dict_stats_chapters);
        STATS_KEY_RES.put("comments", R.string.ao3_dict_stats_comments);
        STATS_KEY_RES.put("kudos", R.string.ao3_dict_stats_kudos);
        STATS_KEY_RES.put("bookmarks", R.string.ao3_dict_stats_bookmarks);
        STATS_KEY_RES.put("hits", R.string.ao3_dict_stats_hits);

        // 6. Mock Preview (设置中心预览专用)
        MOCK_PREVIEW_RES.put("Sample Work Title", R.string.ao3_mock_preview_work_title);
        MOCK_PREVIEW_RES.put("Sample Series Title", R.string.ao3_mock_preview_series_title);
        MOCK_PREVIEW_RES.put("Fandom A", R.string.ao3_mock_preview_fandom_a);
        MOCK_PREVIEW_RES.put("Fandom B", R.string.ao3_mock_preview_fandom_b);
        MOCK_PREVIEW_RES.put("No Archive Warnings Apply", R.string.ao3_dict_warning_no_warnings_apply);
        MOCK_PREVIEW_RES.put("Character A/Character B", R.string.ao3_mock_preview_char_rel);
        MOCK_PREVIEW_RES.put("Character A", R.string.ao3_mock_preview_char_a);
        MOCK_PREVIEW_RES.put("Character B", R.string.ao3_mock_preview_char_b);
        MOCK_PREVIEW_RES.put("Alternate Universe", R.string.ao3_mock_preview_tag_au);
        MOCK_PREVIEW_RES.put("Fluff", R.string.ao3_mock_preview_tag_fluff);
        MOCK_PREVIEW_RES.put("Happy Ending", R.string.ao3_mock_preview_tag_happy_ending);
        MOCK_PREVIEW_RES.put(
                "This is a sample summary for previewing the work card style. The story explores various themes and interactions between characters.\n\nHere is a second paragraph demonstrating typography spacing and layout effects.",
                R.string.ao3_mock_preview_summary_long
        );
        MOCK_PREVIEW_RES.put(
                "This is a sample summary for previewing the work card style. The story explores various themes and interactions between characters.",
                R.string.ao3_mock_preview_summary_short
        );
    }

    private StaticDictionary() {
    }

    public static boolean isEnglishPassthrough(@Nullable String targetLanguage) {
        if (targetLanguage == null || targetLanguage.trim().isEmpty()) {
            return false;
        }
        return Language.from(targetLanguage) == Language.EN;
    }

    @StringRes
    public static int lookupRatingRes(@Nullable String rawRating) {
        if (rawRating == null) return 0;
        Integer resId = RATING_RES.get(rawRating.trim().toLowerCase(Locale.ROOT));
        return resId != null ? resId : 0;
    }

    @StringRes
    public static int lookupWarningRes(@Nullable String rawWarning) {
        if (rawWarning == null) return 0;
        Integer resId = WARNING_RES.get(rawWarning.trim().toLowerCase(Locale.ROOT));
        return resId != null ? resId : 0;
    }

    @StringRes
    public static int lookupCategoryRes(@Nullable String rawCategory) {
        if (rawCategory == null) return 0;
        Integer resId = CATEGORY_RES.get(rawCategory.trim().toLowerCase(Locale.ROOT));
        return resId != null ? resId : 0;
    }

    @StringRes
    public static int lookupLanguageRes(@Nullable String rawLanguage) {
        if (rawLanguage == null) return 0;
        Integer resId = LANGUAGE_RES.get(rawLanguage.trim().toLowerCase(Locale.ROOT));
        return resId != null ? resId : 0;
    }

    @StringRes
    public static int lookupDtLabelRes(@Nullable String key) {
        if (key == null) return 0;
        String k = key.trim().toLowerCase(Locale.ROOT);
        if (k.startsWith("rating")) return R.string.ao3_dict_dt_rating;
        if (k.startsWith("archive warning")) return R.string.ao3_dict_dt_archive_warning;
        if (k.startsWith("category") || k.startsWith("categories")) return R.string.ao3_dict_dt_category;
        if (k.startsWith("fandom")) return R.string.ao3_dict_dt_fandom;
        if (k.startsWith("relationship")) return R.string.ao3_dict_dt_relationship;
        if (k.startsWith("character")) return R.string.ao3_dict_dt_character;
        if (k.startsWith("additional tag") || k.startsWith("freeform")) return R.string.ao3_dict_dt_freeform;
        if (k.startsWith("language")) return R.string.ao3_dict_dt_language;
        if (k.startsWith("stats")) return R.string.ao3_dict_dt_stats;
        if (k.startsWith("series")) return R.string.ao3_dict_dt_series;
        return 0;
    }

    @StringRes
    public static int lookupStatsKeyRes(@Nullable String key) {
        if (key == null) return 0;
        Integer resId = STATS_KEY_RES.get(key.trim().toLowerCase(Locale.ROOT));
        return resId != null ? resId : 0;
    }

    @NonNull
    private static String resolveMapped(@Nullable Context context,
                                        @StringRes int resId,
                                        @Nullable String targetLanguage,
                                        @NonNull String fallback,
                                        Object... args) {
        if (resId == 0 || isEnglishPassthrough(targetLanguage)) {
            return fallback;
        }
        String resolved = UiText.res(resId, args).resolveForLanguage(context, targetLanguage);
        return !resolved.isEmpty() ? resolved : fallback;
    }

    // =========================================================================
    // 分级、警告、取向分类、语言
    // =========================================================================

    @Nullable
    public static String translateRating(@Nullable String rawRating,
                                         @Nullable String targetLanguage,
                                         @Nullable Context context) {
        if (rawRating == null) return null;
        return resolveMapped(context, lookupRatingRes(rawRating), targetLanguage, rawRating);
    }

    @Nullable
    public static String translateWarning(@Nullable String rawWarning,
                                          @Nullable String targetLanguage,
                                          @Nullable Context context) {
        if (rawWarning == null) return null;
        return resolveMapped(context, lookupWarningRes(rawWarning), targetLanguage, rawWarning);
    }

    @Nullable
    public static String translateCategory(@Nullable String rawCategory,
                                           @Nullable String targetLanguage,
                                           @Nullable Context context) {
        if (rawCategory == null) return null;
        return resolveMapped(context, lookupCategoryRes(rawCategory), targetLanguage, rawCategory);
    }

    @Nullable
    public static String translateLanguage(@Nullable String rawLanguage,
                                           @Nullable String targetLanguage,
                                           @Nullable Context context) {
        if (rawLanguage == null) return null;
        return resolveMapped(context, lookupLanguageRes(rawLanguage), targetLanguage, rawLanguage);
    }

    // =========================================================================
    // 标签卡片固定信息 (Tag Rows)
    // =========================================================================

    public static boolean isFixedInfoRow(@Nullable String rawKey) {
        if (rawKey == null) return false;
        String k = rawKey.trim().toLowerCase(Locale.ROOT);
        return k.startsWith("rating")
                || k.startsWith("archive warning")
                || k.startsWith("category") || k.startsWith("categories")
                || k.startsWith("stats")
                || k.startsWith("language");
    }

    @NonNull
    public static String translateTagItem(@NonNull String rowKey,
                                          @NonNull String item,
                                          @Nullable String targetLanguage,
                                          @Nullable Context context) {
        String k = rowKey.trim().toLowerCase(Locale.ROOT);
        if (k.startsWith("rating")) {
            String res = translateRating(item, targetLanguage, context);
            return res != null ? res : item;
        } else if (k.startsWith("archive warning")) {
            String res = translateWarning(item, targetLanguage, context);
            return res != null ? res : item;
        } else if (k.startsWith("category") || k.startsWith("categories")) {
            String res = translateCategory(item, targetLanguage, context);
            return res != null ? res : item;
        } else if (k.startsWith("language")) {
            String res = translateLanguage(item, targetLanguage, context);
            return res != null ? res : item;
        }
        return item;
    }

    @NonNull
    public static String formatDtLabel(@NonNull String key,
                                       @Nullable String targetLanguage,
                                       @Nullable Context context) {
        String defaultColon = key.endsWith(":") ? key : key + ":";
        return resolveMapped(context, lookupDtLabelRes(key), targetLanguage, defaultColon);
    }

    @NonNull
    public static String translateStatsKey(@NonNull String key,
                                           @Nullable String targetLanguage,
                                           @Nullable Context context) {
        String defaultColon = key.endsWith(":") ? key : key + ":";
        return resolveMapped(context, lookupStatsKeyRes(key), targetLanguage, defaultColon);
    }

    // =========================================================================
    // 来源横幅与引用块标题等固定信息
    // =========================================================================

    @NonNull
    public static String formatOriginMessage(@Nullable String originalUrl,
                                             @Nullable String targetLanguage,
                                             @Nullable Context context) {
        String url = (originalUrl != null && !originalUrl.trim().isEmpty()) ? originalUrl.trim() : "";
        String englishFallback = !url.isEmpty()
                ? "This work was originally published at Archive of Our Own (AO3)\nOriginal work URL: " + url
                : "This work was originally published at Archive of Our Own (AO3)";
        int resId = !url.isEmpty() ? R.string.ao3_dict_origin_with_url : R.string.ao3_dict_origin_no_url;
        return !url.isEmpty()
                ? resolveMapped(context, resId, targetLanguage, englishFallback, url)
                : resolveMapped(context, resId, targetLanguage, englishFallback);
    }

    @NonNull
    public static String translateSummaryTitle(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_summary_title, targetLanguage, "Summary");
    }

    @NonNull
    public static String translateChapterNotesTitle(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_chapter_notes_title, targetLanguage, "Chapter Notes");
    }

    @NonNull
    public static String translateWorkNotesTitle(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_notes_title, targetLanguage, "Notes");
    }

    @NonNull
    public static String translateEndnotesTitle(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_endnotes_title, targetLanguage, "End Notes");
    }

    @NonNull
    public static String translateByPrefix(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_by_prefix, targetLanguage, "by ");
    }

    @NonNull
    public static String translateAfterwordHeader(@Nullable String targetLanguage, @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_afterword_header, targetLanguage, "— END OF WORK —");
    }

    @NonNull
    public static String translateAfterwordMessage(@Nullable String targetLanguage,
                                                   @NonNull String defaultMessage,
                                                   @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_afterword_message, targetLanguage, defaultMessage);
    }

    @NonNull
    public static String translateSeriesPartPrefix(int part,
                                                   @Nullable String targetLanguage,
                                                   @Nullable Context context) {
        return resolveMapped(context, R.string.ao3_dict_series_part_prefix, targetLanguage, "Part " + part + " of ", part);
    }

    // =========================================================================
    // 作品卡片效果实时预览专属本地固定译文 (Mock Preview Dictionary)
    // =========================================================================

    @Nullable
    public static String translateMockPreview(@Nullable String text,
                                              @Nullable String targetLanguage,
                                              @Nullable Context context) {
        if (text == null) return null;
        String trimmed = text.trim();
        Integer resId = MOCK_PREVIEW_RES.get(trimmed);
        if (resId == null) {
            String lower = trimmed.toLowerCase(Locale.ROOT);
            int r = lookupRatingRes(lower);
            if (r == 0) r = lookupWarningRes(lower);
            if (r == 0) r = lookupCategoryRes(lower);
            if (r == 0) r = lookupLanguageRes(lower);
            if (r == 0) return null;
            resId = r;
        }
        String resolved = UiText.res(resId).resolveForLanguage(context, targetLanguage);
        return !resolved.isEmpty() ? resolved : null;
    }
}
