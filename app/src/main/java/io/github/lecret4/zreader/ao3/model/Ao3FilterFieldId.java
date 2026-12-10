package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

import java.util.ArrayList;
import java.util.List;

/**
 * AO3 筛选器抽屉 22 项筛选条件的稳定标识与元信息定义。
 */
public enum Ao3FilterFieldId {
    ANY_FIELD("any_field", FieldKind.TEXT, true, R.string.ao3_filter_field_any),
    TITLE("title", FieldKind.TEXT, true, R.string.ao3_filter_field_title),
    CREATOR("creator", FieldKind.TEXT, true, R.string.ao3_filter_field_creator),
    DATE("date", FieldKind.DATE, false, R.string.ao3_filter_field_date),
    COMPLETION("completion", FieldKind.FIXED_ENUM, false, R.string.ao3_filter_field_completion),
    CROSSOVER("crossover", FieldKind.FIXED_ENUM, false, R.string.ao3_filter_field_crossover),
    SINGLE_CHAPTER("single_chapter", FieldKind.FIXED_ENUM, false, R.string.ao3_filter_field_single_chapter),
    WORDS("words", FieldKind.NUMERIC_RANGE, false, R.string.ao3_filter_field_words),
    LANGUAGE("language", FieldKind.LANGUAGE, true, R.string.ao3_filter_field_language),
    FANDOMS("fandoms", FieldKind.TAG_LIST, true, R.string.ao3_filter_field_fandoms),
    RATING("rating", FieldKind.FIXED_ENUM, true, R.string.ao3_filter_field_rating),
    WARNINGS("warnings", FieldKind.FIXED_ENUM, true, R.string.ao3_filter_field_warnings),
    CATEGORIES("categories", FieldKind.FIXED_ENUM, true, R.string.ao3_filter_field_categories),
    CHARACTERS("characters", FieldKind.TAG_LIST, true, R.string.ao3_filter_field_characters),
    RELATIONSHIPS("relationships", FieldKind.TAG_LIST, true, R.string.ao3_filter_field_relationships),
    ADDITIONAL_TAGS("additional_tags", FieldKind.TAG_LIST, true, R.string.ao3_filter_field_additional_tags),
    HITS("hits", FieldKind.NUMERIC_RANGE, false, R.string.ao3_filter_field_hits),
    KUDOS("kudos", FieldKind.NUMERIC_RANGE, false, R.string.ao3_filter_field_kudos),
    COMMENTS("comments", FieldKind.NUMERIC_RANGE, false, R.string.ao3_filter_field_comments),
    BOOKMARKS("bookmarks", FieldKind.NUMERIC_RANGE, false, R.string.ao3_filter_field_bookmarks),
    SORT_BY("sort_by", FieldKind.FIXED_ENUM, false, R.string.ao3_filter_field_sort_by),
    SORT_DIRECTION("sort_direction", FieldKind.FIXED_ENUM, false, R.string.ao3_filter_field_sort_dir);

    public enum FieldKind {
        FIXED_ENUM,
        TEXT,
        TAG_LIST,
        NUMERIC_RANGE,
        DATE,
        LANGUAGE
    }

    private final String key;
    private final FieldKind kind;
    private final boolean supportedOnExclude;
    @StringRes
    private final int labelRes;

    Ao3FilterFieldId(@NonNull String key,
                     @NonNull FieldKind kind,
                     boolean supportedOnExclude,
                     @StringRes int labelRes) {
        this.key = key;
        this.kind = kind;
        this.supportedOnExclude = supportedOnExclude;
        this.labelRes = labelRes;
    }

    @NonNull
    public String getKey() {
        return key;
    }

    @NonNull
    public FieldKind getKind() {
        return kind;
    }

    public boolean isCustomizable() {
        return kind != FieldKind.FIXED_ENUM;
    }

    public boolean isSupportedOnExclude() {
        return supportedOnExclude;
    }

    public boolean isSupportedOnPage(boolean excludePage) {
        return !excludePage || supportedOnExclude;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @Nullable
    public static Ao3FilterFieldId fromKey(@Nullable String rawKey) {
        if (rawKey == null || rawKey.trim().isEmpty()) {
            return null;
        }
        String trimmed = rawKey.trim();
        for (Ao3FilterFieldId id : values()) {
            if (id.key.equals(trimmed)) {
                return id;
            }
        }
        return null;
    }

    @NonNull
    public static List<Ao3FilterFieldId> defaultOrder(boolean excludePage) {
        List<Ao3FilterFieldId> list = new ArrayList<>();
        for (Ao3FilterFieldId id : values()) {
            if (id.isSupportedOnPage(excludePage)) {
                list.add(id);
            }
        }
        return list;
    }
}
