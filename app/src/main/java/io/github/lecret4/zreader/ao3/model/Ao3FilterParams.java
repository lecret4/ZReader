package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * AO3 搜索与筛选全维度参数 (Ao3FilterParams)
 * 涵盖包含页 22 项（其中分级为单选）及排除页 11 项筛选条件，支持序列化与状态胶囊双向同步。
 */
public class Ao3FilterParams implements Serializable, Cloneable {

    // 1. 完结状态
    public enum CompletionFilter {
        ALL(UiText.res(R.string.ao3_filter_all)),
        COMPLETED_ONLY(UiText.res(R.string.ao3_filter_completed_only)),
        IN_PROGRESS(UiText.res(R.string.ao3_filter_in_progress));

        private final UiText label;

        CompletionFilter(@NonNull UiText label) {
            this.label = label;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }
    }

    // 2. 跨圈作品
    public enum CrossoverFilter {
        ALL(UiText.res(R.string.ao3_filter_all)),
        EXCLUDE_CROSSOVERS(UiText.res(R.string.ao3_filter_exclude_crossovers)),
        ONLY_CROSSOVERS(UiText.res(R.string.ao3_filter_only_crossovers));

        private final UiText label;

        CrossoverFilter(@NonNull UiText label) {
            this.label = label;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }
    }

    // 3. 单章作品
    public enum SingleChapterFilter {
        ALL(UiText.res(R.string.ao3_filter_all)),
        SINGLE_CHAPTER_ONLY(UiText.res(R.string.ao3_filter_single_chapter_short));

        private final UiText label;

        SingleChapterFilter(@NonNull UiText label) {
            this.label = label;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }
    }

    // 5. 语言选择模式
    public enum LanguageFilterMode {
        ALL(UiText.res(R.string.ao3_filter_all), ""),
        ZH(UiText.res(R.string.ao3_filter_lang_zh), "zh"),
        EN(UiText.raw("English (en)"), "en"),
        JA(UiText.raw("日本語 (ja)"), "ja"),
        CUSTOM(UiText.res(R.string.ao3_filter_custom_code), "");

        private final UiText label;
        private final String code;

        LanguageFilterMode(@NonNull UiText label, String code) {
            this.label = label;
            this.code = code;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }

        public String getCode() {
            return code;
        }
    }

    // 6. 排序字段 (AO3 官方 10 维排序指标)
    public enum SortOrder {
        DATE_UPDATED(UiText.res(R.string.ao3_sort_date_updated), "revised_at"),
        BEST_MATCH(UiText.res(R.string.ao3_sort_best_match), "_score"),
        KUDOS(UiText.res(R.string.ao3_sort_kudos), "kudos_count"),
        WORDS(UiText.res(R.string.ao3_sort_words), "word_count"),
        DATE_POSTED(UiText.res(R.string.ao3_sort_date_posted), "created_at"),
        HITS(UiText.res(R.string.ao3_sort_hits), "hits"),
        COMMENTS(UiText.res(R.string.ao3_sort_comments), "comments_count"),
        BOOKMARKS(UiText.res(R.string.ao3_sort_bookmarks), "bookmarks_count"),
        AUTHOR(UiText.res(R.string.ao3_sort_author), "authors_to_sort_on"),
        TITLE(UiText.res(R.string.ao3_sort_title), "title_to_sort_on");

        private final UiText label;
        private final String column;

        SortOrder(@NonNull UiText label, String column) {
            this.label = label;
            this.column = column;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }

        public String getColumn() {
            return column;
        }
    }

    // 7. 排序方向
    public enum SortDirection {
        DESC(UiText.res(R.string.ao3_sort_dir_desc), "desc"),
        ASC(UiText.res(R.string.ao3_sort_dir_asc), "asc");

        private final UiText label;
        private final String code;

        SortDirection(@NonNull UiText label, String code) {
            this.label = label;
            this.code = code;
        }

        @NonNull
        public UiText getLabel() {
            return label;
        }

        public String getCode() {
            return code;
        }
    }

    // ==================== 包含页 22 个核心筛选字段 ====================
    // Work Info 体系
    private String keyword = ""; // 1. any field
    private String title = "";   // 2. title
    private String creator = ""; // 3. creator
    private String date = "";    // 4. date
    private CompletionFilter completion = CompletionFilter.ALL; // 5. completion status
    private CrossoverFilter crossover = CrossoverFilter.ALL;    // 6. crossovers
    private SingleChapterFilter singleChapter = SingleChapterFilter.ALL; // 7. single chapter
    private String wordRule = ""; // 8. word count 区间规则串（"0 ~ 不限" 归一化为 ""）
    private LanguageFilterMode languageMode = LanguageFilterMode.ALL; // 9. language
    private String customLanguage = ""; // 9. language 自定义语言代码

    // Work Tags 体系
    private final Set<String> fandoms = new LinkedHashSet<>();  // 10. fandoms
    @Nullable
    private Ao3Rating rating = null;                            // 11. rating (单选)
    private final Set<Ao3Warning> warnings = new HashSet<>();   // 12. warnings
    private final Set<String> categories = new HashSet<>();     // 13. categories
    private final Set<String> characters = new LinkedHashSet<>();    // 14. characters
    private final Set<String> relationships = new LinkedHashSet<>(); // 15. relationships
    private final Set<String> additionalTags = new LinkedHashSet<>(); // 16. additional tags

    // Work Stats 体系
    private String hits = "";       // 17. hits
    private String kudos = "";      // 18. kudos
    private String comments = "";   // 19. comments
    private String bookmarks = "";  // 20. bookmarks

    // Search 体系
    private SortOrder sortOrder = SortOrder.DATE_UPDATED; // 21. sort by
    private SortDirection sortDirection = SortDirection.DESC; // 22. sort direction

    // ==================== 排除页 11 个核心筛选字段 ====================
    private String excludedKeyword = "";
    private String excludedTitle = "";
    private String excludedCreator = "";
    private LanguageFilterMode excludedLanguageMode = LanguageFilterMode.ALL;
    private String excludedCustomLanguage = "";
    private final Set<String> excludedFandoms = new LinkedHashSet<>();
    private final Set<Ao3Rating> excludedRatings = new HashSet<>(); // 排除分级支持多选
    private final Set<Ao3Warning> excludedWarnings = new HashSet<>();
    private final Set<String> excludedCategories = new HashSet<>();
    private final Set<String> excludedCharacters = new LinkedHashSet<>();
    private final Set<String> excludedRelationships = new LinkedHashSet<>();
    private final Set<String> excludedAdditionalTags = new LinkedHashSet<>();

    public Ao3FilterParams() {
    }

    public void reset() {
        this.keyword = "";
        this.title = "";
        this.creator = "";
        this.date = "";
        this.completion = CompletionFilter.ALL;
        this.crossover = CrossoverFilter.ALL;
        this.singleChapter = SingleChapterFilter.ALL;
        this.wordRule = "";
        this.languageMode = LanguageFilterMode.ALL;
        this.customLanguage = "";
        this.fandoms.clear();
        this.rating = null;
        this.warnings.clear();
        this.categories.clear();
        this.characters.clear();
        this.relationships.clear();
        this.additionalTags.clear();
        this.hits = "";
        this.kudos = "";
        this.comments = "";
        this.bookmarks = "";
        this.sortOrder = SortOrder.DATE_UPDATED;
        this.sortDirection = SortDirection.DESC;

        this.excludedKeyword = "";
        this.excludedTitle = "";
        this.excludedCreator = "";
        this.excludedLanguageMode = LanguageFilterMode.ALL;
        this.excludedCustomLanguage = "";
        this.excludedFandoms.clear();
        this.excludedRatings.clear();
        this.excludedWarnings.clear();
        this.excludedCategories.clear();
        this.excludedCharacters.clear();
        this.excludedRelationships.clear();
        this.excludedAdditionalTags.clear();
    }

    public boolean isDefault() {
        return getKeyword().isEmpty()
                && getTitle().isEmpty()
                && getCreator().isEmpty()
                && getDate().isEmpty()
                && completion == CompletionFilter.ALL
                && crossover == CrossoverFilter.ALL
                && singleChapter == SingleChapterFilter.ALL
                && getWordRule().isEmpty()
                && getLanguage().isEmpty()
                && fandoms.isEmpty()
                && rating == null
                && warnings.isEmpty()
                && categories.isEmpty()
                && characters.isEmpty()
                && relationships.isEmpty()
                && additionalTags.isEmpty()
                && getHits().isEmpty()
                && getKudos().isEmpty()
                && getComments().isEmpty()
                && getBookmarks().isEmpty()
                && sortOrder == SortOrder.DATE_UPDATED
                && sortDirection == SortDirection.DESC
                && getExcludedKeyword().isEmpty()
                && getExcludedTitle().isEmpty()
                && getExcludedCreator().isEmpty()
                && getExcludedLanguage().isEmpty()
                && excludedFandoms.isEmpty()
                && excludedRatings.isEmpty()
                && excludedWarnings.isEmpty()
                && excludedCategories.isEmpty()
                && excludedCharacters.isEmpty()
                && excludedRelationships.isEmpty()
                && excludedAdditionalTags.isEmpty();
    }

    // ==================== 通用集合辅助方法 ====================

    private static String trimOrEmpty(@Nullable String s) {
        return s != null ? s.trim() : "";
    }

    private static String joinTags(@Nullable Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        return String.join(", ", set);
    }

    private static void replaceStringSet(@NonNull Set<String> target, @Nullable Collection<String> items) {
        target.clear();
        if (items == null) return;
        for (String s : items) {
            if (s != null && !s.trim().isEmpty()) {
                target.add(s.trim());
            }
        }
    }

    private static void addTrimmed(@NonNull Set<String> target, @Nullable String item) {
        if (item != null && !item.trim().isEmpty()) {
            target.add(item.trim());
        }
    }

    private static void removeTrimmed(@NonNull Set<String> target, @Nullable String item) {
        if (item != null) {
            target.remove(item.trim());
        }
    }

    private static void setCommaTags(@NonNull Set<String> target, @Nullable String commaSeparated) {
        target.clear();
        if (commaSeparated != null && !commaSeparated.trim().isEmpty()) {
            String[] parts = commaSeparated.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    target.add(p.trim());
                }
            }
        }
    }

    private static <E> void replaceEnumOrStringSet(@NonNull Set<E> target, @Nullable Set<E> source) {
        if (source == target) return;
        target.clear();
        if (source != null) {
            target.addAll(source);
        }
    }

    // ==================== 包含页 Getters & Setters ====================

    @NonNull
    public String getKeyword() {
        return trimOrEmpty(keyword);
    }

    public void setKeyword(String keyword) {
        this.keyword = trimOrEmpty(keyword);
    }

    @NonNull
    public String getTitle() {
        return trimOrEmpty(title);
    }

    public void setTitle(String title) {
        this.title = trimOrEmpty(title);
    }

    @NonNull
    public String getCreator() {
        return trimOrEmpty(creator);
    }

    public void setCreator(String creator) {
        this.creator = trimOrEmpty(creator);
    }

    @NonNull
    public String getDate() {
        return trimOrEmpty(date);
    }

    public void setDate(String date) {
        this.date = Ao3FilterRangeHelper.normalizeDateRule(date);
    }

    @NonNull
    public CompletionFilter getCompletion() {
        return completion != null ? completion : CompletionFilter.ALL;
    }

    public void setCompletion(CompletionFilter completion) {
        this.completion = completion != null ? completion : CompletionFilter.ALL;
    }

    @NonNull
    public CrossoverFilter getCrossover() {
        return crossover != null ? crossover : CrossoverFilter.ALL;
    }

    public void setCrossover(CrossoverFilter crossover) {
        this.crossover = crossover != null ? crossover : CrossoverFilter.ALL;
    }

    @NonNull
    public SingleChapterFilter getSingleChapter() {
        return singleChapter != null ? singleChapter : SingleChapterFilter.ALL;
    }

    public void setSingleChapter(SingleChapterFilter singleChapter) {
        this.singleChapter = singleChapter != null ? singleChapter : SingleChapterFilter.ALL;
    }

    @NonNull
    public String getWordRule() {
        return trimOrEmpty(wordRule);
    }

    public void setWordRule(String wordRule) {
        this.wordRule = Ao3FilterRangeHelper.normalizeNumericRule(wordRule);
    }

    @NonNull
    public LanguageFilterMode getLanguageMode() {
        return languageMode != null ? languageMode : LanguageFilterMode.ALL;
    }

    public void setLanguageMode(LanguageFilterMode languageMode) {
        this.languageMode = languageMode != null ? languageMode : LanguageFilterMode.ALL;
    }

    @NonNull
    public String getCustomLanguage() {
        return trimOrEmpty(customLanguage);
    }

    public void setCustomLanguage(String customLanguage) {
        this.customLanguage = trimOrEmpty(customLanguage);
    }

    @NonNull
    public String getLanguage() {
        if (languageMode == LanguageFilterMode.CUSTOM) {
            return trimOrEmpty(customLanguage);
        }
        return (languageMode != null && languageMode.getCode() != null) ? languageMode.getCode() : "";
    }

    @NonNull
    public Set<String> getFandoms() {
        return fandoms;
    }

    public void setFandoms(@Nullable Collection<String> items) {
        replaceStringSet(this.fandoms, items);
    }

    public void addFandom(@Nullable String item) {
        addTrimmed(this.fandoms, item);
    }

    public void removeFandom(@Nullable String item) {
        removeTrimmed(this.fandoms, item);
    }

    public void clearFandoms() {
        this.fandoms.clear();
    }

    @NonNull
    public String getFandom() {
        return joinTags(fandoms);
    }

    public void setFandom(@Nullable String fandom) {
        setCommaTags(this.fandoms, fandom);
    }

    @Nullable
    public Ao3Rating getRating() {
        return rating;
    }

    public void setRating(@Nullable Ao3Rating rating) {
        this.rating = rating;
    }

    @NonNull
    public Set<Ao3Warning> getWarnings() {
        return warnings;
    }

    public void setWarnings(@Nullable Set<Ao3Warning> newWarnings) {
        replaceEnumOrStringSet(this.warnings, newWarnings);
    }

    @NonNull
    public Set<String> getCategories() {
        return categories;
    }

    public void setCategories(@Nullable Set<String> newCategories) {
        replaceEnumOrStringSet(this.categories, newCategories);
    }

    @NonNull
    public Set<String> getCharacters() {
        return characters;
    }

    public void setCharacters(@Nullable Collection<String> items) {
        replaceStringSet(this.characters, items);
    }

    public void addCharacter(@Nullable String item) {
        addTrimmed(this.characters, item);
    }

    public void removeCharacter(@Nullable String item) {
        removeTrimmed(this.characters, item);
    }

    public void clearCharacters() {
        this.characters.clear();
    }

    @NonNull
    public String getCharacter() {
        return joinTags(characters);
    }

    public void setCharacter(@Nullable String character) {
        setCommaTags(this.characters, character);
    }

    @NonNull
    public Set<String> getRelationships() {
        return relationships;
    }

    public void setRelationships(@Nullable Collection<String> items) {
        replaceStringSet(this.relationships, items);
    }

    public void addRelationship(@Nullable String item) {
        addTrimmed(this.relationships, item);
    }

    public void removeRelationship(@Nullable String item) {
        removeTrimmed(this.relationships, item);
    }

    public void clearRelationships() {
        this.relationships.clear();
    }

    @NonNull
    public String getRelationship() {
        return joinTags(relationships);
    }

    public void setRelationship(@Nullable String relationship) {
        setCommaTags(this.relationships, relationship);
    }

    @NonNull
    public Set<String> getAdditionalTagsSet() {
        return additionalTags;
    }

    public void setAdditionalTagsSet(@Nullable Collection<String> items) {
        replaceStringSet(this.additionalTags, items);
    }

    public void addAdditionalTag(@Nullable String item) {
        addTrimmed(this.additionalTags, item);
    }

    public void removeAdditionalTag(@Nullable String item) {
        removeTrimmed(this.additionalTags, item);
    }

    public void clearAdditionalTags() {
        this.additionalTags.clear();
    }

    @NonNull
    public String getAdditionalTags() {
        return joinTags(additionalTags);
    }

    public void setAdditionalTags(@Nullable String additionalTags) {
        setCommaTags(this.additionalTags, additionalTags);
    }

    @NonNull
    public String getHits() {
        return trimOrEmpty(hits);
    }

    public void setHits(String hits) {
        this.hits = Ao3FilterRangeHelper.normalizeNumericRule(hits);
    }

    @NonNull
    public String getKudos() {
        return trimOrEmpty(kudos);
    }

    public void setKudos(String kudos) {
        this.kudos = Ao3FilterRangeHelper.normalizeNumericRule(kudos);
    }

    @NonNull
    public String getComments() {
        return trimOrEmpty(comments);
    }

    public void setComments(String comments) {
        this.comments = Ao3FilterRangeHelper.normalizeNumericRule(comments);
    }

    @NonNull
    public String getBookmarks() {
        return trimOrEmpty(bookmarks);
    }

    public void setBookmarks(String bookmarks) {
        this.bookmarks = Ao3FilterRangeHelper.normalizeNumericRule(bookmarks);
    }

    @NonNull
    public SortOrder getSortOrder() {
        return sortOrder != null ? sortOrder : SortOrder.DATE_UPDATED;
    }

    public void setSortOrder(SortOrder sortOrder) {
        this.sortOrder = sortOrder != null ? sortOrder : SortOrder.DATE_UPDATED;
    }

    @NonNull
    public SortDirection getSortDirection() {
        return sortDirection != null ? sortDirection : SortDirection.DESC;
    }

    public void setSortDirection(SortDirection sortDirection) {
        this.sortDirection = sortDirection != null ? sortDirection : SortDirection.DESC;
    }

    // ==================== 排除页 Getters & Setters ====================

    @NonNull
    public String getExcludedKeyword() {
        return trimOrEmpty(excludedKeyword);
    }

    public void setExcludedKeyword(String excludedKeyword) {
        this.excludedKeyword = trimOrEmpty(excludedKeyword);
    }

    @NonNull
    public String getExcludedTitle() {
        return trimOrEmpty(excludedTitle);
    }

    public void setExcludedTitle(String excludedTitle) {
        this.excludedTitle = trimOrEmpty(excludedTitle);
    }

    @NonNull
    public String getExcludedCreator() {
        return trimOrEmpty(excludedCreator);
    }

    public void setExcludedCreator(String excludedCreator) {
        this.excludedCreator = trimOrEmpty(excludedCreator);
    }

    @NonNull
    public LanguageFilterMode getExcludedLanguageMode() {
        return excludedLanguageMode != null ? excludedLanguageMode : LanguageFilterMode.ALL;
    }

    public void setExcludedLanguageMode(LanguageFilterMode excludedLanguageMode) {
        this.excludedLanguageMode = excludedLanguageMode != null ? excludedLanguageMode : LanguageFilterMode.ALL;
    }

    @NonNull
    public String getExcludedCustomLanguage() {
        return trimOrEmpty(excludedCustomLanguage);
    }

    public void setExcludedCustomLanguage(String excludedCustomLanguage) {
        this.excludedCustomLanguage = trimOrEmpty(excludedCustomLanguage);
    }

    @NonNull
    public String getExcludedLanguage() {
        if (excludedLanguageMode == LanguageFilterMode.CUSTOM) {
            return trimOrEmpty(excludedCustomLanguage);
        }
        return (excludedLanguageMode != null && excludedLanguageMode.getCode() != null) ? excludedLanguageMode.getCode() : "";
    }

    @NonNull
    public Set<String> getExcludedFandoms() {
        return excludedFandoms;
    }

    public void setExcludedFandoms(@Nullable Collection<String> items) {
        replaceStringSet(this.excludedFandoms, items);
    }

    public void addExcludedFandom(@Nullable String item) {
        addTrimmed(this.excludedFandoms, item);
    }

    public void removeExcludedFandom(@Nullable String item) {
        removeTrimmed(this.excludedFandoms, item);
    }

    public void clearExcludedFandoms() {
        this.excludedFandoms.clear();
    }

    @NonNull
    public String getExcludedFandom() {
        return joinTags(excludedFandoms);
    }

    public void setExcludedFandom(@Nullable String fandom) {
        setCommaTags(this.excludedFandoms, fandom);
    }

    @NonNull
    public Set<Ao3Rating> getExcludedRatings() {
        return excludedRatings;
    }

    public void setExcludedRatings(@Nullable Set<Ao3Rating> newRatings) {
        replaceEnumOrStringSet(this.excludedRatings, newRatings);
    }

    @NonNull
    public Set<Ao3Warning> getExcludedWarnings() {
        return excludedWarnings;
    }

    public void setExcludedWarnings(@Nullable Set<Ao3Warning> newWarnings) {
        replaceEnumOrStringSet(this.excludedWarnings, newWarnings);
    }

    @NonNull
    public Set<String> getExcludedCategories() {
        return excludedCategories;
    }

    public void setExcludedCategories(@Nullable Set<String> newCategories) {
        replaceEnumOrStringSet(this.excludedCategories, newCategories);
    }

    @NonNull
    public Set<String> getExcludedCharacters() {
        return excludedCharacters;
    }

    public void setExcludedCharacters(@Nullable Collection<String> items) {
        replaceStringSet(this.excludedCharacters, items);
    }

    public void addExcludedCharacter(@Nullable String item) {
        addTrimmed(this.excludedCharacters, item);
    }

    public void removeExcludedCharacter(@Nullable String item) {
        removeTrimmed(this.excludedCharacters, item);
    }

    public void clearExcludedCharacters() {
        this.excludedCharacters.clear();
    }

    @NonNull
    public String getExcludedCharacter() {
        return joinTags(excludedCharacters);
    }

    public void setExcludedCharacter(@Nullable String character) {
        setCommaTags(this.excludedCharacters, character);
    }

    @NonNull
    public Set<String> getExcludedRelationships() {
        return excludedRelationships;
    }

    public void setExcludedRelationships(@Nullable Collection<String> items) {
        replaceStringSet(this.excludedRelationships, items);
    }

    public void addExcludedRelationship(@Nullable String item) {
        addTrimmed(this.excludedRelationships, item);
    }

    public void removeExcludedRelationship(@Nullable String item) {
        removeTrimmed(this.excludedRelationships, item);
    }

    public void clearExcludedRelationships() {
        this.excludedRelationships.clear();
    }

    @NonNull
    public String getExcludedRelationship() {
        return joinTags(excludedRelationships);
    }

    public void setExcludedRelationship(@Nullable String relationship) {
        setCommaTags(this.excludedRelationships, relationship);
    }

    @NonNull
    public Set<String> getExcludedAdditionalTagsSet() {
        return excludedAdditionalTags;
    }

    public void setExcludedAdditionalTagsSet(@Nullable Collection<String> items) {
        replaceStringSet(this.excludedAdditionalTags, items);
    }

    public void addExcludedAdditionalTag(@Nullable String item) {
        addTrimmed(this.excludedAdditionalTags, item);
    }

    public void removeExcludedAdditionalTag(@Nullable String item) {
        removeTrimmed(this.excludedAdditionalTags, item);
    }

    public void clearExcludedAdditionalTags() {
        this.excludedAdditionalTags.clear();
    }

    @NonNull
    public String getExcludedAdditionalTags() {
        return joinTags(excludedAdditionalTags);
    }

    public void setExcludedAdditionalTags(@Nullable String additionalTags) {
        setCommaTags(this.excludedAdditionalTags, additionalTags);
    }

    // ==================== 胶囊条件生成与条件应用 ====================

    /**
     * 生成当前生效筛选条件列表（先包含条件，后排除条件；文案不加额外前缀，依靠 excluded 状态驱动描边样式）。
     */
    public List<Ao3FilterCondition> buildConditions() {
        List<Ao3FilterCondition> conditions = new ArrayList<>();

        // 包含条件
        if (!getKeyword().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.KEYWORD, R.string.ao3_pill_keyword, getKeyword(), false));
        }
        if (!getTitle().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.TITLE, R.string.ao3_pill_title, getTitle(), false));
        }
        if (!getCreator().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.CREATOR, R.string.ao3_pill_creator, getCreator(), false));
        }
        if (!getDate().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.DATE, R.string.ao3_pill_date, getDate(), false));
        }
        if (completion != CompletionFilter.ALL) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.COMPLETION, UiText.res(R.string.ao3_pill_status, completion.getLabel()))
                    .valueDisplayText(completion.getLabel())
                    .completion(completion)
                    .build());
        }
        if (crossover != CrossoverFilter.ALL) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.CROSSOVER, UiText.res(R.string.ao3_pill_crossover, crossover.getLabel()))
                    .valueDisplayText(crossover.getLabel())
                    .crossover(crossover)
                    .build());
        }
        if (singleChapter != SingleChapterFilter.ALL) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.SINGLE_CHAPTER, UiText.res(R.string.ao3_pill_single_chapter, singleChapter.getLabel()))
                    .valueDisplayText(singleChapter.getLabel())
                    .singleChapter(singleChapter)
                    .build());
        }
        if (!getWordRule().isEmpty()) {
            String display = Ao3FilterRangeHelper.formatNumericRuleDisplay(getWordRule());
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.WORDS, UiText.res(R.string.ao3_pill_words, display))
                    .valueDisplayText(UiText.raw(display))
                    .textValue(getWordRule())
                    .build());
        }
        if (!getLanguage().isEmpty()) {
            UiText langText = (languageMode == LanguageFilterMode.CUSTOM)
                    ? UiText.raw(getLanguage())
                    : languageMode.getLabel();
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.LANGUAGE, UiText.res(R.string.ao3_pill_language, langText))
                    .valueDisplayText(langText)
                    .languageMode(languageMode)
                    .textValue(languageMode == LanguageFilterMode.CUSTOM ? getCustomLanguage() : null)
                    .build());
        }
        for (String f : fandoms) {
            conditions.add(textCondition(Ao3FilterCondition.Type.FANDOM, R.string.ao3_pill_fandom, f, false));
        }
        if (rating != null) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.RATING, UiText.res(R.string.ao3_pill_rating, rating.getCode()))
                    .valueDisplayText(UiText.raw(rating.getCode()))
                    .singleRating(rating)
                    .build());
        }
        appendWarningCondition(conditions, warnings, false);
        appendCategoryCondition(conditions, categories, false);
        for (String c : characters) {
            conditions.add(textCondition(Ao3FilterCondition.Type.CHARACTER, R.string.ao3_pill_character, c, false));
        }
        for (String r : relationships) {
            conditions.add(textCondition(Ao3FilterCondition.Type.RELATIONSHIP, R.string.ao3_pill_relationship, r, false));
        }
        for (String tag : additionalTags) {
            conditions.add(textCondition(Ao3FilterCondition.Type.ADDITIONAL_TAGS, R.string.ao3_pill_additional_tags, tag, false));
        }
        if (!getHits().isEmpty()) {
            String display = Ao3FilterRangeHelper.formatNumericRuleDisplay(getHits());
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.HITS, UiText.res(R.string.ao3_pill_hits, display))
                    .valueDisplayText(UiText.raw(display))
                    .textValue(getHits())
                    .build());
        }
        if (!getKudos().isEmpty()) {
            String display = Ao3FilterRangeHelper.formatNumericRuleDisplay(getKudos());
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.KUDOS, UiText.res(R.string.ao3_pill_kudos, display))
                    .valueDisplayText(UiText.raw(display))
                    .textValue(getKudos())
                    .build());
        }
        if (!getComments().isEmpty()) {
            String display = Ao3FilterRangeHelper.formatNumericRuleDisplay(getComments());
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.COMMENTS, UiText.res(R.string.ao3_pill_comments, display))
                    .valueDisplayText(UiText.raw(display))
                    .textValue(getComments())
                    .build());
        }
        if (!getBookmarks().isEmpty()) {
            String display = Ao3FilterRangeHelper.formatNumericRuleDisplay(getBookmarks());
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.BOOKMARKS, UiText.res(R.string.ao3_pill_bookmarks, display))
                    .valueDisplayText(UiText.raw(display))
                    .textValue(getBookmarks())
                    .build());
        }
        if (sortOrder != SortOrder.DATE_UPDATED) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.SORT, UiText.res(R.string.ao3_pill_sort, sortOrder.getLabel()))
                    .valueDisplayText(sortOrder.getLabel())
                    .sortOrder(sortOrder)
                    .build());
        }
        if (sortDirection != SortDirection.DESC) {
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.SORT_DIRECTION, UiText.res(R.string.ao3_pill_sort_direction, sortDirection.getLabel()))
                    .valueDisplayText(sortDirection.getLabel())
                    .sortDirection(sortDirection)
                    .build());
        }

        // 排除条件
        if (!getExcludedKeyword().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.KEYWORD, R.string.ao3_pill_keyword, getExcludedKeyword(), true));
        }
        if (!getExcludedTitle().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.TITLE, R.string.ao3_pill_title, getExcludedTitle(), true));
        }
        if (!getExcludedCreator().isEmpty()) {
            conditions.add(textCondition(Ao3FilterCondition.Type.CREATOR, R.string.ao3_pill_creator, getExcludedCreator(), true));
        }
        if (!getExcludedLanguage().isEmpty()) {
            UiText langText = (excludedLanguageMode == LanguageFilterMode.CUSTOM)
                    ? UiText.raw(getExcludedLanguage())
                    : excludedLanguageMode.getLabel();
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.LANGUAGE, UiText.res(R.string.ao3_pill_language, langText))
                    .valueDisplayText(langText)
                    .excluded(true)
                    .languageMode(excludedLanguageMode)
                    .textValue(excludedLanguageMode == LanguageFilterMode.CUSTOM ? getExcludedCustomLanguage() : null)
                    .build());
        }
        for (String f : excludedFandoms) {
            conditions.add(textCondition(Ao3FilterCondition.Type.FANDOM, R.string.ao3_pill_fandom, f, true));
        }
        if (!excludedRatings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int idx = 0;
            for (Ao3Rating r : excludedRatings) {
                if (idx > 0) sb.append(" & ");
                sb.append(r.getCode());
                idx++;
            }
            String ratingCodes = sb.toString();
            conditions.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.RATING, UiText.res(R.string.ao3_pill_rating, ratingCodes))
                    .valueDisplayText(UiText.raw(ratingCodes))
                    .excluded(true)
                    .excludedRatings(excludedRatings)
                    .build());
        }
        appendWarningCondition(conditions, excludedWarnings, true);
        appendCategoryCondition(conditions, excludedCategories, true);
        for (String c : excludedCharacters) {
            conditions.add(textCondition(Ao3FilterCondition.Type.CHARACTER, R.string.ao3_pill_character, c, true));
        }
        for (String r : excludedRelationships) {
            conditions.add(textCondition(Ao3FilterCondition.Type.RELATIONSHIP, R.string.ao3_pill_relationship, r, true));
        }
        for (String tag : excludedAdditionalTags) {
            conditions.add(textCondition(Ao3FilterCondition.Type.ADDITIONAL_TAGS, R.string.ao3_pill_additional_tags, tag, true));
        }

        conditions.sort(Ao3FilterCondition.DISPLAY_PRIORITY_COMPARATOR);
        return conditions;
    }

    @NonNull
    private static Ao3FilterCondition textCondition(@NonNull Ao3FilterCondition.Type type,
                                                    int pillRes,
                                                    @NonNull String value,
                                                    boolean excluded) {
        return new Ao3FilterCondition.Builder(type, UiText.res(pillRes, value))
                .valueDisplayText(UiText.raw(value))
                .textValue(value)
                .excluded(excluded)
                .build();
    }

    private static void appendWarningCondition(@NonNull List<Ao3FilterCondition> out,
                                               @NonNull Set<Ao3Warning> warningSet,
                                               boolean excluded) {
        if (warningSet.isEmpty()) return;
        List<UiText> warningLabels = new ArrayList<>(warningSet.size());
        for (Ao3Warning w : warningSet) {
            warningLabels.add(UiText.res(w.getShortLabelRes()));
        }
        UiText joined = UiText.joined(" & ", warningLabels);
        out.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.WARNING, UiText.res(R.string.ao3_pill_warning, joined))
                .valueDisplayText(joined)
                .excluded(excluded)
                .warnings(warningSet)
                .build());
    }

    private static void appendCategoryCondition(@NonNull List<Ao3FilterCondition> out,
                                                @NonNull Set<String> categorySet,
                                                boolean excluded) {
        if (categorySet.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        int idx = 0;
        for (String cat : categorySet) {
            if (idx > 0) sb.append(", ");
            sb.append(cat);
            idx++;
        }
        String joined = sb.toString();
        out.add(new Ao3FilterCondition.Builder(Ao3FilterCondition.Type.CATEGORY, UiText.res(R.string.ao3_pill_category, joined))
                .valueDisplayText(UiText.raw(joined))
                .excluded(excluded)
                .categories(categorySet)
                .build());
    }

    public boolean hasConditionTarget(@NonNull Ao3FilterCondition target) {
        for (Ao3FilterCondition condition : buildConditions()) {
            if (condition.sameTarget(target)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasExactCondition(@NonNull Ao3FilterCondition candidate) {
        for (Ao3FilterCondition condition : buildConditions()) {
            if (condition.sameConditionValue(candidate)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasConflictingSingleton(@NonNull Ao3FilterCondition candidate) {
        if (!candidate.isSingletonDimension()) {
            return false;
        }
        for (Ao3FilterCondition condition : buildConditions()) {
            if (condition.sameTarget(candidate) && !condition.sameConditionValue(candidate)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 移除指定筛选条件。
     */
    public void removeCondition(@NonNull Ao3FilterCondition condition) {
        if (condition.isExcluded()) {
            switch (condition.getType()) {
                case KEYWORD:
                    setExcludedKeyword("");
                    break;
                case TITLE:
                    setExcludedTitle("");
                    break;
                case CREATOR:
                    setExcludedCreator("");
                    break;
                case LANGUAGE:
                    setExcludedLanguageMode(LanguageFilterMode.ALL);
                    setExcludedCustomLanguage("");
                    break;
                case FANDOM:
                    if (condition.getTextValue() != null) {
                        removeExcludedFandom(condition.getTextValue());
                    } else {
                        clearExcludedFandoms();
                    }
                    break;
                case RATING:
                    excludedRatings.clear();
                    break;
                case WARNING:
                    excludedWarnings.clear();
                    break;
                case CATEGORY:
                    excludedCategories.clear();
                    break;
                case CHARACTER:
                    if (condition.getTextValue() != null) {
                        removeExcludedCharacter(condition.getTextValue());
                    } else {
                        clearExcludedCharacters();
                    }
                    break;
                case RELATIONSHIP:
                    if (condition.getTextValue() != null) {
                        removeExcludedRelationship(condition.getTextValue());
                    } else {
                        clearExcludedRelationships();
                    }
                    break;
                case ADDITIONAL_TAGS:
                    if (condition.getTextValue() != null) {
                        removeExcludedAdditionalTag(condition.getTextValue());
                    } else {
                        clearExcludedAdditionalTags();
                    }
                    break;
                default:
                    break;
            }
            return;
        }

        switch (condition.getType()) {
            case KEYWORD:
                setKeyword("");
                break;
            case TITLE:
                setTitle("");
                break;
            case CREATOR:
                setCreator("");
                break;
            case DATE:
                setDate("");
                break;
            case COMPLETION:
                setCompletion(CompletionFilter.ALL);
                break;
            case CROSSOVER:
                setCrossover(CrossoverFilter.ALL);
                break;
            case SINGLE_CHAPTER:
                setSingleChapter(SingleChapterFilter.ALL);
                break;
            case WORDS:
                setWordRule("");
                break;
            case LANGUAGE:
                setLanguageMode(LanguageFilterMode.ALL);
                setCustomLanguage("");
                break;
            case FANDOM:
                if (condition.getTextValue() != null) {
                    removeFandom(condition.getTextValue());
                } else {
                    clearFandoms();
                }
                break;
            case RATING:
                rating = null;
                break;
            case WARNING:
                warnings.clear();
                break;
            case CATEGORY:
                categories.clear();
                break;
            case CHARACTER:
                if (condition.getTextValue() != null) {
                    removeCharacter(condition.getTextValue());
                } else {
                    clearCharacters();
                }
                break;
            case RELATIONSHIP:
                if (condition.getTextValue() != null) {
                    removeRelationship(condition.getTextValue());
                } else {
                    clearRelationships();
                }
                break;
            case ADDITIONAL_TAGS:
                if (condition.getTextValue() != null) {
                    removeAdditionalTag(condition.getTextValue());
                } else {
                    clearAdditionalTags();
                }
                break;
            case HITS:
                setHits("");
                break;
            case KUDOS:
                setKudos("");
                break;
            case COMMENTS:
                setComments("");
                break;
            case BOOKMARKS:
                setBookmarks("");
                break;
            case SORT:
                setSortOrder(SortOrder.DATE_UPDATED);
                break;
            case SORT_DIRECTION:
                setSortDirection(SortDirection.DESC);
                break;
        }
    }

    /**
     * 将单条筛选条件直接应用到当前参数（多标签维度执行追加，单值维度执行设置/替换）。
     */
    public void applyCondition(@NonNull Ao3FilterCondition condition) {
        if (condition.isExcluded()) {
            switch (condition.getType()) {
                case KEYWORD:
                    setExcludedKeyword(condition.getTextValue());
                    break;
                case TITLE:
                    setExcludedTitle(condition.getTextValue());
                    break;
                case CREATOR:
                    setExcludedCreator(condition.getTextValue());
                    break;
                case LANGUAGE:
                    setExcludedLanguageMode(condition.getLanguageMode());
                    setExcludedCustomLanguage(condition.getLanguageMode() == LanguageFilterMode.CUSTOM
                            ? condition.getTextValue() : "");
                    break;
                case FANDOM:
                    addExcludedFandom(condition.getTextValue());
                    break;
                case RATING:
                    setExcludedRatings(condition.getExcludedRatings());
                    break;
                case WARNING:
                    setExcludedWarnings(condition.getWarnings());
                    break;
                case CATEGORY:
                    setExcludedCategories(condition.getCategories());
                    break;
                case CHARACTER:
                    addExcludedCharacter(condition.getTextValue());
                    break;
                case RELATIONSHIP:
                    addExcludedRelationship(condition.getTextValue());
                    break;
                case ADDITIONAL_TAGS:
                    addExcludedAdditionalTag(condition.getTextValue());
                    break;
                default:
                    break;
            }
            return;
        }

        switch (condition.getType()) {
            case KEYWORD:
                setKeyword(condition.getTextValue());
                break;
            case TITLE:
                setTitle(condition.getTextValue());
                break;
            case CREATOR:
                setCreator(condition.getTextValue());
                break;
            case DATE:
                setDate(condition.getTextValue());
                break;
            case COMPLETION:
                setCompletion(condition.getCompletion());
                break;
            case CROSSOVER:
                setCrossover(condition.getCrossover());
                break;
            case SINGLE_CHAPTER:
                setSingleChapter(condition.getSingleChapter());
                break;
            case WORDS:
                setWordRule(condition.getTextValue());
                break;
            case LANGUAGE:
                setLanguageMode(condition.getLanguageMode());
                setCustomLanguage(condition.getLanguageMode() == LanguageFilterMode.CUSTOM
                        ? condition.getTextValue() : "");
                break;
            case FANDOM:
                addFandom(condition.getTextValue());
                break;
            case RATING:
                setRating(condition.getSingleRating());
                break;
            case WARNING:
                setWarnings(condition.getWarnings());
                break;
            case CATEGORY:
                setCategories(condition.getCategories());
                break;
            case CHARACTER:
                addCharacter(condition.getTextValue());
                break;
            case RELATIONSHIP:
                addRelationship(condition.getTextValue());
                break;
            case ADDITIONAL_TAGS:
                addAdditionalTag(condition.getTextValue());
                break;
            case HITS:
                setHits(condition.getTextValue());
                break;
            case KUDOS:
                setKudos(condition.getTextValue());
                break;
            case COMMENTS:
                setComments(condition.getTextValue());
                break;
            case BOOKMARKS:
                setBookmarks(condition.getTextValue());
                break;
            case SORT:
                setSortOrder(condition.getSortOrder());
                break;
            case SORT_DIRECTION:
                setSortDirection(condition.getSortDirection());
                break;
        }
    }

    public void copyFrom(@NonNull Ao3FilterParams other) {
        this.keyword = other.keyword;
        this.title = other.title;
        this.creator = other.creator;
        this.date = other.date;
        this.completion = other.completion;
        this.crossover = other.crossover;
        this.singleChapter = other.singleChapter;
        this.wordRule = other.wordRule;
        this.languageMode = other.languageMode;
        this.customLanguage = other.customLanguage;
        replaceStringSet(this.fandoms, other.fandoms);
        this.rating = other.rating;
        replaceEnumOrStringSet(this.warnings, other.warnings);
        replaceEnumOrStringSet(this.categories, other.categories);
        replaceStringSet(this.characters, other.characters);
        replaceStringSet(this.relationships, other.relationships);
        replaceStringSet(this.additionalTags, other.additionalTags);
        this.hits = other.hits;
        this.kudos = other.kudos;
        this.comments = other.comments;
        this.bookmarks = other.bookmarks;
        this.sortOrder = other.sortOrder;
        this.sortDirection = other.sortDirection;

        this.excludedKeyword = other.excludedKeyword;
        this.excludedTitle = other.excludedTitle;
        this.excludedCreator = other.excludedCreator;
        this.excludedLanguageMode = other.excludedLanguageMode;
        this.excludedCustomLanguage = other.excludedCustomLanguage;
        replaceStringSet(this.excludedFandoms, other.excludedFandoms);
        replaceEnumOrStringSet(this.excludedRatings, other.excludedRatings);
        replaceEnumOrStringSet(this.excludedWarnings, other.excludedWarnings);
        replaceEnumOrStringSet(this.excludedCategories, other.excludedCategories);
        replaceStringSet(this.excludedCharacters, other.excludedCharacters);
        replaceStringSet(this.excludedRelationships, other.excludedRelationships);
        replaceStringSet(this.excludedAdditionalTags, other.excludedAdditionalTags);
    }

    @NonNull
    @Override
    public Ao3FilterParams clone() {
        Ao3FilterParams copy = new Ao3FilterParams();
        copy.copyFrom(this);
        return copy;
    }

    @NonNull
    public Ao3FilterParams normalizedCopy() {
        Ao3FilterParams copy = clone();
        copy.setDate(copy.getDate());
        copy.setWordRule(copy.getWordRule());
        copy.setHits(copy.getHits());
        copy.setKudos(copy.getKudos());
        copy.setComments(copy.getComments());
        copy.setBookmarks(copy.getBookmarks());
        if (copy.getLanguageMode() != LanguageFilterMode.CUSTOM) {
            copy.setCustomLanguage("");
        } else if (copy.getCustomLanguage().isEmpty()) {
            copy.setLanguageMode(LanguageFilterMode.ALL);
        }
        if (copy.getExcludedLanguageMode() != LanguageFilterMode.CUSTOM) {
            copy.setExcludedCustomLanguage("");
        } else if (copy.getExcludedCustomLanguage().isEmpty()) {
            copy.setExcludedLanguageMode(LanguageFilterMode.ALL);
        }
        return copy;
    }

    // ==================== JSON 序列化与反序列化 ====================

    private static JSONArray toStringArray(@NonNull Collection<String> items) {
        JSONArray arr = new JSONArray();
        for (String item : items) {
            arr.put(item);
        }
        return arr;
    }

    private static <E extends Enum<E>> JSONArray toEnumArray(@NonNull Collection<E> items) {
        JSONArray arr = new JSONArray();
        for (E item : items) {
            arr.put(item.name());
        }
        return arr;
    }

    private static List<String> readStringList(@Nullable JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            String item = arr.optString(i, null);
            if (item != null) list.add(item);
        }
        return list;
    }

    private static <E extends Enum<E>> Set<E> readEnumSet(@Nullable JSONArray arr, @NonNull Class<E> enumClass) {
        Set<E> set = new HashSet<>();
        if (arr == null) return set;
        for (int i = 0; i < arr.length(); i++) {
            try {
                set.add(Enum.valueOf(enumClass, arr.getString(i)));
            } catch (Exception ignored) {}
        }
        return set;
    }

    private static <E extends Enum<E>> E parseEnum(@Nullable String value, @NonNull Class<E> enumClass, @Nullable E fallback) {
        if (value == null || value.isEmpty()) return fallback;
        try {
            return Enum.valueOf(enumClass, value);
        } catch (Exception e) {
            return fallback;
        }
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        // 包含条件
        obj.put("keyword", getKeyword());
        obj.put("title", getTitle());
        obj.put("creator", getCreator());
        obj.put("date", getDate());
        obj.put("completion", getCompletion().name());
        obj.put("crossover", getCrossover().name());
        obj.put("singleChapter", getSingleChapter().name());
        obj.put("wordRule", getWordRule());
        obj.put("languageMode", getLanguageMode().name());
        obj.put("customLanguage", getCustomLanguage());
        obj.put("fandoms", toStringArray(fandoms));
        obj.put("rating", rating != null ? rating.name() : "");
        obj.put("warnings", toEnumArray(warnings));
        obj.put("categories", toStringArray(categories));
        obj.put("characters", toStringArray(characters));
        obj.put("relationships", toStringArray(relationships));
        obj.put("additionalTagsList", toStringArray(additionalTags));
        obj.put("hits", getHits());
        obj.put("kudos", getKudos());
        obj.put("comments", getComments());
        obj.put("bookmarks", getBookmarks());
        obj.put("sortOrder", getSortOrder().name());
        obj.put("sortDirection", getSortDirection().name());

        // 排除条件
        obj.put("excludedKeyword", getExcludedKeyword());
        obj.put("excludedTitle", getExcludedTitle());
        obj.put("excludedCreator", getExcludedCreator());
        obj.put("excludedLanguageMode", getExcludedLanguageMode().name());
        obj.put("excludedCustomLanguage", getExcludedCustomLanguage());
        obj.put("excludedFandoms", toStringArray(excludedFandoms));
        obj.put("excludedRatings", toEnumArray(excludedRatings));
        obj.put("excludedWarnings", toEnumArray(excludedWarnings));
        obj.put("excludedCategories", toStringArray(excludedCategories));
        obj.put("excludedCharacters", toStringArray(excludedCharacters));
        obj.put("excludedRelationships", toStringArray(excludedRelationships));
        obj.put("excludedAdditionalTagsList", toStringArray(excludedAdditionalTags));
        return obj;
    }

    @NonNull
    public static Ao3FilterParams fromJson(@Nullable JSONObject obj) {
        Ao3FilterParams params = new Ao3FilterParams();
        if (obj == null) {
            return params;
        }
        // 包含条件
        params.setKeyword(obj.optString("keyword", ""));
        params.setTitle(obj.optString("title", ""));
        params.setCreator(obj.optString("creator", ""));
        params.setDate(obj.optString("date", ""));
        params.setCompletion(parseEnum(obj.optString("completion", ""), CompletionFilter.class, CompletionFilter.ALL));
        params.setCrossover(parseEnum(obj.optString("crossover", ""), CrossoverFilter.class, CrossoverFilter.ALL));
        params.setSingleChapter(parseEnum(obj.optString("singleChapter", ""), SingleChapterFilter.class, SingleChapterFilter.ALL));
        params.setWordRule(obj.optString("wordRule", ""));
        params.setLanguageMode(parseEnum(obj.optString("languageMode", ""), LanguageFilterMode.class, LanguageFilterMode.ALL));
        params.setCustomLanguage(obj.optString("customLanguage", ""));

        params.setFandoms(readStringList(obj.optJSONArray("fandoms")));
        params.setRating(parseEnum(obj.optString("rating", ""), Ao3Rating.class, null));
        params.setWarnings(readEnumSet(obj.optJSONArray("warnings"), Ao3Warning.class));
        params.setCategories(new HashSet<>(readStringList(obj.optJSONArray("categories"))));
        params.setCharacters(readStringList(obj.optJSONArray("characters")));
        params.setRelationships(readStringList(obj.optJSONArray("relationships")));
        params.setAdditionalTagsSet(readStringList(obj.optJSONArray("additionalTagsList")));

        params.setHits(obj.optString("hits", ""));
        params.setKudos(obj.optString("kudos", ""));
        params.setComments(obj.optString("comments", ""));
        params.setBookmarks(obj.optString("bookmarks", ""));
        params.setSortOrder(parseEnum(obj.optString("sortOrder", ""), SortOrder.class, SortOrder.DATE_UPDATED));
        params.setSortDirection(parseEnum(obj.optString("sortDirection", ""), SortDirection.class, SortDirection.DESC));

        // 排除条件
        params.setExcludedKeyword(obj.optString("excludedKeyword", ""));
        params.setExcludedTitle(obj.optString("excludedTitle", ""));
        params.setExcludedCreator(obj.optString("excludedCreator", ""));
        params.setExcludedLanguageMode(parseEnum(obj.optString("excludedLanguageMode", ""), LanguageFilterMode.class, LanguageFilterMode.ALL));
        params.setExcludedCustomLanguage(obj.optString("excludedCustomLanguage", ""));
        params.setExcludedFandoms(readStringList(obj.optJSONArray("excludedFandoms")));
        params.setExcludedRatings(readEnumSet(obj.optJSONArray("excludedRatings"), Ao3Rating.class));
        params.setExcludedWarnings(readEnumSet(obj.optJSONArray("excludedWarnings"), Ao3Warning.class));
        params.setExcludedCategories(new HashSet<>(readStringList(obj.optJSONArray("excludedCategories"))));
        params.setExcludedCharacters(readStringList(obj.optJSONArray("excludedCharacters")));
        params.setExcludedRelationships(readStringList(obj.optJSONArray("excludedRelationships")));
        params.setExcludedAdditionalTagsSet(readStringList(obj.optJSONArray("excludedAdditionalTagsList")));
        return params;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3FilterParams that = (Ao3FilterParams) o;
        return Objects.equals(keyword, that.keyword) &&
                Objects.equals(title, that.title) &&
                Objects.equals(creator, that.creator) &&
                Objects.equals(date, that.date) &&
                completion == that.completion &&
                crossover == that.crossover &&
                singleChapter == that.singleChapter &&
                Objects.equals(wordRule, that.wordRule) &&
                languageMode == that.languageMode &&
                Objects.equals(customLanguage, that.customLanguage) &&
                Objects.equals(fandoms, that.fandoms) &&
                rating == that.rating &&
                Objects.equals(warnings, that.warnings) &&
                Objects.equals(categories, that.categories) &&
                Objects.equals(characters, that.characters) &&
                Objects.equals(relationships, that.relationships) &&
                Objects.equals(additionalTags, that.additionalTags) &&
                Objects.equals(hits, that.hits) &&
                Objects.equals(kudos, that.kudos) &&
                Objects.equals(comments, that.comments) &&
                Objects.equals(bookmarks, that.bookmarks) &&
                sortOrder == that.sortOrder &&
                sortDirection == that.sortDirection &&
                Objects.equals(excludedKeyword, that.excludedKeyword) &&
                Objects.equals(excludedTitle, that.excludedTitle) &&
                Objects.equals(excludedCreator, that.excludedCreator) &&
                excludedLanguageMode == that.excludedLanguageMode &&
                Objects.equals(excludedCustomLanguage, that.excludedCustomLanguage) &&
                Objects.equals(excludedFandoms, that.excludedFandoms) &&
                Objects.equals(excludedRatings, that.excludedRatings) &&
                Objects.equals(excludedWarnings, that.excludedWarnings) &&
                Objects.equals(excludedCategories, that.excludedCategories) &&
                Objects.equals(excludedCharacters, that.excludedCharacters) &&
                Objects.equals(excludedRelationships, that.excludedRelationships) &&
                Objects.equals(excludedAdditionalTags, that.excludedAdditionalTags);
    }

    @Override
    public int hashCode() {
        return Objects.hash(keyword, title, creator, date, completion, crossover, singleChapter,
                wordRule, languageMode, customLanguage, fandoms, rating, warnings,
                categories, characters, relationships, additionalTags, hits, kudos, comments,
                bookmarks, sortOrder, sortDirection, excludedKeyword, excludedTitle, excludedCreator,
                excludedLanguageMode, excludedCustomLanguage, excludedFandoms, excludedRatings,
                excludedWarnings, excludedCategories, excludedCharacters, excludedRelationships,
                excludedAdditionalTags);
    }
}
