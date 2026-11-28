package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * AO3 搜索与筛选全维度参数 (Ao3FilterParams)
 * 1:1 对齐 AO3 官方高级搜索体系 (Works Search)，包含 22 个细分筛选项与排版逻辑。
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

    // 4. 字数范围模式
    public enum WordFilterMode {
        ALL(UiText.res(R.string.ao3_filter_all)),
        GT_1000(UiText.raw("> 1,000")),
        GT_5000(UiText.raw("> 5,000")),
        GT_10000(UiText.raw("> 10,000")),
        GT_20000(UiText.raw("> 20,000")),
        GT_50000(UiText.raw("> 50,000")),
        CUSTOM(UiText.res(R.string.ao3_filter_custom));

        private final UiText label;

        WordFilterMode(@NonNull UiText label) {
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

    // ==================== 22 个核心筛选字段 (严格对齐官方顺序) ====================
    // Work Info 体系
    private String keyword = ""; // 1. any field (全字段 / 关键词)
    private String title = "";   // 2. title (作品标题)
    private String creator = ""; // 3. creator (作者 / 创作者)
    private String date = "";    // 4. date (发布 / 更新日期，如 5 days ago, > 1 year ago)
    private CompletionFilter completion = CompletionFilter.ALL; // 5. completion status (完结状态)
    private CrossoverFilter crossover = CrossoverFilter.ALL;    // 6. crossovers (跨圈作品)
    private SingleChapterFilter singleChapter = SingleChapterFilter.ALL; // 7. single chapter (单章作品)
    private WordFilterMode wordMode = WordFilterMode.ALL; // 8. word count (字数模式)
    private String customWordRule = ""; // 8. word count 自定义规则
    private LanguageFilterMode languageMode = LanguageFilterMode.ALL; // 9. language 语言模式
    private String customLanguage = ""; // 9. language 自定义语言代码

    // Work Tags 体系
    private final Set<String> fandoms = new LinkedHashSet<>();  // 10. fandoms (同人圈 / 原典)
    private Set<Ao3Rating> ratings = new HashSet<>(); // 11. rating (分级多选)
    private Set<Ao3Warning> warnings = new HashSet<>(); // 12. warnings (警告多选)
    private Set<String> categories = new HashSet<>(); // 13. categories (取向多选)
    private final Set<String> characters = new LinkedHashSet<>();    // 14. characters (出场角色)
    private final Set<String> relationships = new LinkedHashSet<>(); // 15. relationships (关系配对 / CP)
    private final Set<String> additionalTags = new LinkedHashSet<>(); // 16. additional tags (其他标签 / 自由标签)

    // Work Stats 体系
    private String hits = "";       // 17. hits (点击量)
    private String kudos = "";      // 18. kudos (点赞数)
    private String comments = "";   // 19. comments (评论数)
    private String bookmarks = "";  // 20. bookmarks (收藏数)

    // Search 体系
    private SortOrder sortOrder = SortOrder.DATE_UPDATED; // 21. sort by (排序依据)
    private SortDirection sortDirection = SortDirection.DESC; // 22. sort direction (排序方向)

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
        this.wordMode = WordFilterMode.ALL;
        this.customWordRule = "";
        this.languageMode = LanguageFilterMode.ALL;
        this.customLanguage = "";
        this.fandoms.clear();
        this.ratings.clear();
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
    }

    public boolean isDefault() {
        return (keyword == null || keyword.trim().isEmpty())
                && (title == null || title.trim().isEmpty())
                && (creator == null || creator.trim().isEmpty())
                && (date == null || date.trim().isEmpty())
                && completion == CompletionFilter.ALL
                && crossover == CrossoverFilter.ALL
                && singleChapter == SingleChapterFilter.ALL
                && wordMode == WordFilterMode.ALL
                && (customWordRule == null || customWordRule.trim().isEmpty())
                && getLanguage().isEmpty()
                && fandoms.isEmpty()
                && ratings.isEmpty()
                && warnings.isEmpty()
                && categories.isEmpty()
                && characters.isEmpty()
                && relationships.isEmpty()
                && additionalTags.isEmpty()
                && (hits == null || hits.trim().isEmpty())
                && (kudos == null || kudos.trim().isEmpty())
                && (comments == null || comments.trim().isEmpty())
                && (bookmarks == null || bookmarks.trim().isEmpty())
                && sortOrder == SortOrder.DATE_UPDATED
                && sortDirection == SortDirection.DESC;
    }

    // ==================== Getters & Setters ====================

    @NonNull
    public String getKeyword() {
        return keyword != null ? keyword : "";
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword != null ? keyword.trim() : "";
    }

    @NonNull
    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title != null ? title.trim() : "";
    }

    @NonNull
    public String getCreator() {
        return creator != null ? creator : "";
    }

    public void setCreator(String creator) {
        this.creator = creator != null ? creator.trim() : "";
    }

    @NonNull
    public String getDate() {
        return date != null ? date : "";
    }

    public void setDate(String date) {
        this.date = date != null ? date.trim() : "";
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
    public WordFilterMode getWordMode() {
        return wordMode != null ? wordMode : WordFilterMode.ALL;
    }

    public void setWordMode(WordFilterMode wordMode) {
        this.wordMode = wordMode != null ? wordMode : WordFilterMode.ALL;
    }

    @NonNull
    public String getCustomWordRule() {
        return customWordRule != null ? customWordRule : "";
    }

    public void setCustomWordRule(String customWordRule) {
        this.customWordRule = customWordRule != null ? customWordRule.trim() : "";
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
        return customLanguage != null ? customLanguage : "";
    }

    public void setCustomLanguage(String customLanguage) {
        this.customLanguage = customLanguage != null ? customLanguage.trim() : "";
    }

    @NonNull
    public String getLanguage() {
        if (languageMode == LanguageFilterMode.CUSTOM) {
            return customLanguage != null ? customLanguage.trim() : "";
        }
        return (languageMode != null && languageMode.getCode() != null) ? languageMode.getCode() : "";
    }

    @NonNull
    public Set<String> getFandoms() {
        return fandoms;
    }

    public void setFandoms(@Nullable Collection<String> items) {
        this.fandoms.clear();
        if (items != null) {
            for (String s : items) {
                if (s != null && !s.trim().isEmpty()) {
                    this.fandoms.add(s.trim());
                }
            }
        }
    }

    public void addFandom(@Nullable String item) {
        if (item != null && !item.trim().isEmpty()) {
            this.fandoms.add(item.trim());
        }
    }

    public void removeFandom(@Nullable String item) {
        if (item != null) {
            this.fandoms.remove(item.trim());
        }
    }

    private static String joinTags(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        return String.join(", ", set);
    }

    public void clearFandoms() {
        this.fandoms.clear();
    }

    @NonNull
    public String getFandom() {
        return joinTags(fandoms);
    }

    public void setFandom(@Nullable String fandom) {
        this.fandoms.clear();
        if (fandom != null && !fandom.trim().isEmpty()) {
            String[] parts = fandom.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    this.fandoms.add(p.trim());
                }
            }
        }
    }

    @NonNull
    public Set<Ao3Rating> getRatings() {
        return ratings;
    }

    public void setRatings(@Nullable Set<Ao3Rating> newRatings) {
        if (newRatings == this.ratings) return;
        this.ratings.clear();
        if (newRatings != null) {
            this.ratings.addAll(newRatings);
        }
    }

    @NonNull
    public Set<Ao3Warning> getWarnings() {
        return warnings;
    }

    public void setWarnings(@Nullable Set<Ao3Warning> newWarnings) {
        if (newWarnings == this.warnings) return;
        this.warnings.clear();
        if (newWarnings != null) {
            this.warnings.addAll(newWarnings);
        }
    }

    @NonNull
    public Set<String> getCategories() {
        return categories;
    }

    public void setCategories(@Nullable Set<String> newCategories) {
        if (newCategories == this.categories) return;
        this.categories.clear();
        if (newCategories != null) {
            this.categories.addAll(newCategories);
        }
    }

    @NonNull
    public Set<String> getCharacters() {
        return characters;
    }

    public void setCharacters(@Nullable Collection<String> items) {
        this.characters.clear();
        if (items != null) {
            for (String s : items) {
                if (s != null && !s.trim().isEmpty()) {
                    this.characters.add(s.trim());
                }
            }
        }
    }

    public void addCharacter(@Nullable String item) {
        if (item != null && !item.trim().isEmpty()) {
            this.characters.add(item.trim());
        }
    }

    public void removeCharacter(@Nullable String item) {
        if (item != null) {
            this.characters.remove(item.trim());
        }
    }

    public void clearCharacters() {
        this.characters.clear();
    }

    @NonNull
    public String getCharacter() {
        return joinTags(characters);
    }

    public void setCharacter(@Nullable String character) {
        this.characters.clear();
        if (character != null && !character.trim().isEmpty()) {
            String[] parts = character.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    this.characters.add(p.trim());
                }
            }
        }
    }

    @NonNull
    public Set<String> getRelationships() {
        return relationships;
    }

    public void setRelationships(@Nullable Collection<String> items) {
        this.relationships.clear();
        if (items != null) {
            for (String s : items) {
                if (s != null && !s.trim().isEmpty()) {
                    this.relationships.add(s.trim());
                }
            }
        }
    }

    public void addRelationship(@Nullable String item) {
        if (item != null && !item.trim().isEmpty()) {
            this.relationships.add(item.trim());
        }
    }

    public void removeRelationship(@Nullable String item) {
        if (item != null) {
            this.relationships.remove(item.trim());
        }
    }

    public void clearRelationships() {
        this.relationships.clear();
    }

    @NonNull
    public String getRelationship() {
        return joinTags(relationships);
    }

    public void setRelationship(@Nullable String relationship) {
        this.relationships.clear();
        if (relationship != null && !relationship.trim().isEmpty()) {
            String[] parts = relationship.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    this.relationships.add(p.trim());
                }
            }
        }
    }

    @NonNull
    public Set<String> getAdditionalTagsSet() {
        return additionalTags;
    }

    public void setAdditionalTagsSet(@Nullable Collection<String> items) {
        this.additionalTags.clear();
        if (items != null) {
            for (String s : items) {
                if (s != null && !s.trim().isEmpty()) {
                    this.additionalTags.add(s.trim());
                }
            }
        }
    }

    public void addAdditionalTag(@Nullable String item) {
        if (item != null && !item.trim().isEmpty()) {
            this.additionalTags.add(item.trim());
        }
    }

    public void removeAdditionalTag(@Nullable String item) {
        if (item != null) {
            this.additionalTags.remove(item.trim());
        }
    }

    public void clearAdditionalTags() {
        this.additionalTags.clear();
    }

    @NonNull
    public String getAdditionalTags() {
        return joinTags(additionalTags);
    }

    public void setAdditionalTags(@Nullable String additionalTags) {
        this.additionalTags.clear();
        if (additionalTags != null && !additionalTags.trim().isEmpty()) {
            String[] parts = additionalTags.split(",");
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    this.additionalTags.add(p.trim());
                }
            }
        }
    }

    @NonNull
    public String getHits() {
        return hits != null ? hits : "";
    }

    public void setHits(String hits) {
        this.hits = hits != null ? hits.trim() : "";
    }

    @NonNull
    public String getKudos() {
        return kudos != null ? kudos : "";
    }

    public void setKudos(String kudos) {
        this.kudos = kudos != null ? kudos.trim() : "";
    }

    @NonNull
    public String getComments() {
        return comments != null ? comments : "";
    }

    public void setComments(String comments) {
        this.comments = comments != null ? comments.trim() : "";
    }

    @NonNull
    public String getBookmarks() {
        return bookmarks != null ? bookmarks : "";
    }

    public void setBookmarks(String bookmarks) {
        this.bookmarks = bookmarks != null ? bookmarks.trim() : "";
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

    /**
     * 生成当前生效条件胶囊列表（如 "搜索: Example", "标题: xxx", "作者: xxx"）
     */
    public List<ActivePill> buildActivePills() {
        List<ActivePill> pills = new ArrayList<>();
        if (!getKeyword().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.KEYWORD, UiText.res(R.string.ao3_pill_keyword, getKeyword())));
        }
        if (!getTitle().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.TITLE, UiText.res(R.string.ao3_pill_title, getTitle())));
        }
        if (!getCreator().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.CREATOR, UiText.res(R.string.ao3_pill_creator, getCreator())));
        }
        if (!getDate().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.DATE, UiText.res(R.string.ao3_pill_date, getDate())));
        }
        if (completion != CompletionFilter.ALL) {
            pills.add(new ActivePill(ActivePill.Type.COMPLETION, UiText.res(R.string.ao3_pill_status, completion.getLabel())));
        }
        if (crossover != CrossoverFilter.ALL) {
            pills.add(new ActivePill(ActivePill.Type.CROSSOVER, UiText.res(R.string.ao3_pill_crossover, crossover.getLabel())));
        }
        if (singleChapter != SingleChapterFilter.ALL) {
            pills.add(new ActivePill(ActivePill.Type.SINGLE_CHAPTER, UiText.res(R.string.ao3_pill_single_chapter, singleChapter.getLabel())));
        }
        if (wordMode == WordFilterMode.CUSTOM && !getCustomWordRule().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.WORDS, UiText.res(R.string.ao3_pill_words, getCustomWordRule())));
        } else if (wordMode != WordFilterMode.ALL && wordMode != WordFilterMode.CUSTOM) {
            pills.add(new ActivePill(ActivePill.Type.WORDS, UiText.res(R.string.ao3_pill_words, wordMode.getLabel())));
        }
        if (!getLanguage().isEmpty()) {
            UiText langText = (languageMode == LanguageFilterMode.CUSTOM)
                    ? UiText.raw(getLanguage())
                    : languageMode.getLabel();
            pills.add(new ActivePill(ActivePill.Type.LANGUAGE, UiText.res(R.string.ao3_pill_language, langText)));
        }
        for (String f : fandoms) {
            pills.add(new ActivePill(ActivePill.Type.FANDOM, UiText.res(R.string.ao3_pill_fandom, f), f));
        }
        if (!ratings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int idx = 0;
            for (Ao3Rating r : ratings) {
                if (idx > 0) sb.append(" & ");
                sb.append(r.getCode());
                idx++;
            }
            pills.add(new ActivePill(ActivePill.Type.RATING, UiText.res(R.string.ao3_pill_rating, sb.toString())));
        }
        if (!warnings.isEmpty()) {
            List<UiText> warningLabels = new ArrayList<>(warnings.size());
            for (Ao3Warning w : warnings) {
                warningLabels.add(UiText.res(w.getShortLabelRes()));
            }
            pills.add(new ActivePill(ActivePill.Type.WARNING,
                    UiText.res(R.string.ao3_pill_warning, UiText.joined(" & ", warningLabels))));
        }
        if (!categories.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int idx = 0;
            for (String cat : categories) {
                if (idx > 0) sb.append(", ");
                sb.append(cat);
                idx++;
            }
            pills.add(new ActivePill(ActivePill.Type.CATEGORY, UiText.res(R.string.ao3_pill_category, sb.toString())));
        }
        for (String c : characters) {
            pills.add(new ActivePill(ActivePill.Type.CHARACTER, UiText.res(R.string.ao3_pill_character, c), c));
        }
        for (String r : relationships) {
            pills.add(new ActivePill(ActivePill.Type.RELATIONSHIP, UiText.res(R.string.ao3_pill_relationship, r), r));
        }
        for (String tag : additionalTags) {
            pills.add(new ActivePill(ActivePill.Type.ADDITIONAL_TAGS, UiText.res(R.string.ao3_pill_additional_tags, tag), tag));
        }
        if (!getHits().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.HITS, UiText.res(R.string.ao3_pill_hits, getHits())));
        }
        if (!getKudos().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.KUDOS, UiText.res(R.string.ao3_pill_kudos, getKudos())));
        }
        if (!getComments().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.COMMENTS, UiText.res(R.string.ao3_pill_comments, getComments())));
        }
        if (!getBookmarks().isEmpty()) {
            pills.add(new ActivePill(ActivePill.Type.BOOKMARKS, UiText.res(R.string.ao3_pill_bookmarks, getBookmarks())));
        }
        if (sortOrder != SortOrder.DATE_UPDATED) {
            pills.add(new ActivePill(ActivePill.Type.SORT, UiText.res(R.string.ao3_pill_sort, sortOrder.getLabel())));
        }
        if (sortDirection != SortDirection.DESC) {
            pills.add(new ActivePill(ActivePill.Type.SORT_DIRECTION, UiText.res(R.string.ao3_pill_sort_direction, sortDirection.getLabel())));
        }
        return pills;
    }

    public static class ActivePill {
        public enum Type {
            KEYWORD, TITLE, CREATOR, DATE, COMPLETION, CROSSOVER, SINGLE_CHAPTER, WORDS, LANGUAGE,
            FANDOM, RATING, WARNING, CATEGORY, CHARACTER, RELATIONSHIP, ADDITIONAL_TAGS,
            HITS, KUDOS, COMMENTS, BOOKMARKS, SORT, SORT_DIRECTION
        }

        private final Type type;
        private final UiText displayText;
        @Nullable private final String tagValue;

        public ActivePill(Type type, @NonNull UiText displayText) {
            this(type, displayText, null);
        }

        public ActivePill(Type type, @NonNull UiText displayText, @Nullable String tagValue) {
            this.type = type;
            this.displayText = displayText;
            this.tagValue = tagValue;
        }

        public Type getType() {
            return type;
        }

        @NonNull
        public UiText getDisplayText() {
            return displayText;
        }

        @Nullable
        public String getTagValue() {
            return tagValue;
        }

        public boolean isMultiTagType() {
            return type == Type.FANDOM
                    || type == Type.CHARACTER
                    || type == Type.RELATIONSHIP
                    || type == Type.ADDITIONAL_TAGS;
        }

        public boolean sameTarget(@Nullable ActivePill other) {
            if (other == null || this.type != other.type) {
                return false;
            }
            if (isMultiTagType() && this.tagValue != null && other.tagValue != null) {
                return this.tagValue.equals(other.tagValue);
            }
            return true;
        }
    }

    /**
     * 筛选胶囊快照：在胶囊被暂时禁用（从当前条件移除）时保存原始配置，以便用户再次点击快速恢复。
     */
    public static final class PillSnapshot {
        private final ActivePill pill;
        @Nullable private final String textValue;
        @Nullable private final CompletionFilter completion;
        @Nullable private final CrossoverFilter crossover;
        @Nullable private final SingleChapterFilter singleChapter;
        @Nullable private final WordFilterMode wordMode;
        @Nullable private final LanguageFilterMode languageMode;
        @Nullable private final SortOrder sortOrder;
        @Nullable private final SortDirection sortDirection;
        @Nullable private final Set<Ao3Rating> ratings;
        @Nullable private final Set<Ao3Warning> warnings;
        @Nullable private final Set<String> categories;
        @Nullable private final Set<String> fallbackTags;

        private PillSnapshot(@NonNull ActivePill pill,
                             @Nullable String textValue,
                             @Nullable CompletionFilter completion,
                             @Nullable CrossoverFilter crossover,
                             @Nullable SingleChapterFilter singleChapter,
                             @Nullable WordFilterMode wordMode,
                             @Nullable LanguageFilterMode languageMode,
                             @Nullable SortOrder sortOrder,
                             @Nullable SortDirection sortDirection,
                             @Nullable Set<Ao3Rating> ratings,
                             @Nullable Set<Ao3Warning> warnings,
                             @Nullable Set<String> categories,
                             @Nullable Set<String> fallbackTags) {
            this.pill = pill;
            this.textValue = textValue;
            this.completion = completion;
            this.crossover = crossover;
            this.singleChapter = singleChapter;
            this.wordMode = wordMode;
            this.languageMode = languageMode;
            this.sortOrder = sortOrder;
            this.sortDirection = sortDirection;
            this.ratings = ratings;
            this.warnings = warnings;
            this.categories = categories;
            this.fallbackTags = fallbackTags;
        }

        @NonNull
        public ActivePill getPill() {
            return pill;
        }
    }

    public boolean hasPillTarget(@NonNull ActivePill target) {
        for (ActivePill pill : buildActivePills()) {
            if (pill.sameTarget(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 移除指定筛选胶囊对应的筛选条件，并返回可用于重新启用的快照。
     */
    @NonNull
    public PillSnapshot removePill(@NonNull ActivePill pill) {
        String textValue = null;
        CompletionFilter capturedCompletion = null;
        CrossoverFilter capturedCrossover = null;
        SingleChapterFilter capturedSingleChapter = null;
        WordFilterMode capturedWordMode = null;
        LanguageFilterMode capturedLanguageMode = null;
        SortOrder capturedSortOrder = null;
        SortDirection capturedSortDirection = null;
        Set<Ao3Rating> capturedRatings = null;
        Set<Ao3Warning> capturedWarnings = null;
        Set<String> capturedCategories = null;
        Set<String> capturedFallbackTags = null;

        switch (pill.getType()) {
            case KEYWORD:
                textValue = getKeyword();
                setKeyword("");
                break;
            case TITLE:
                textValue = getTitle();
                setTitle("");
                break;
            case CREATOR:
                textValue = getCreator();
                setCreator("");
                break;
            case DATE:
                textValue = getDate();
                setDate("");
                break;
            case COMPLETION:
                capturedCompletion = getCompletion();
                setCompletion(CompletionFilter.ALL);
                break;
            case CROSSOVER:
                capturedCrossover = getCrossover();
                setCrossover(CrossoverFilter.ALL);
                break;
            case SINGLE_CHAPTER:
                capturedSingleChapter = getSingleChapter();
                setSingleChapter(SingleChapterFilter.ALL);
                break;
            case WORDS:
                capturedWordMode = getWordMode();
                textValue = getCustomWordRule();
                setWordMode(WordFilterMode.ALL);
                setCustomWordRule("");
                break;
            case LANGUAGE:
                capturedLanguageMode = getLanguageMode();
                textValue = getCustomLanguage();
                setLanguageMode(LanguageFilterMode.ALL);
                setCustomLanguage("");
                break;
            case FANDOM:
                if (pill.getTagValue() != null) {
                    textValue = pill.getTagValue();
                    removeFandom(textValue);
                } else {
                    capturedFallbackTags = new LinkedHashSet<>(fandoms);
                    clearFandoms();
                }
                break;
            case RATING:
                capturedRatings = new HashSet<>(ratings);
                ratings.clear();
                break;
            case WARNING:
                capturedWarnings = new HashSet<>(warnings);
                warnings.clear();
                break;
            case CATEGORY:
                capturedCategories = new HashSet<>(categories);
                categories.clear();
                break;
            case CHARACTER:
                if (pill.getTagValue() != null) {
                    textValue = pill.getTagValue();
                    removeCharacter(textValue);
                } else {
                    capturedFallbackTags = new LinkedHashSet<>(characters);
                    clearCharacters();
                }
                break;
            case RELATIONSHIP:
                if (pill.getTagValue() != null) {
                    textValue = pill.getTagValue();
                    removeRelationship(textValue);
                } else {
                    capturedFallbackTags = new LinkedHashSet<>(relationships);
                    clearRelationships();
                }
                break;
            case ADDITIONAL_TAGS:
                if (pill.getTagValue() != null) {
                    textValue = pill.getTagValue();
                    removeAdditionalTag(textValue);
                } else {
                    capturedFallbackTags = new LinkedHashSet<>(additionalTags);
                    clearAdditionalTags();
                }
                break;
            case HITS:
                textValue = getHits();
                setHits("");
                break;
            case KUDOS:
                textValue = getKudos();
                setKudos("");
                break;
            case COMMENTS:
                textValue = getComments();
                setComments("");
                break;
            case BOOKMARKS:
                textValue = getBookmarks();
                setBookmarks("");
                break;
            case SORT:
                capturedSortOrder = getSortOrder();
                setSortOrder(SortOrder.DATE_UPDATED);
                break;
            case SORT_DIRECTION:
                capturedSortDirection = getSortDirection();
                setSortDirection(SortDirection.DESC);
                break;
        }

        return new PillSnapshot(
                pill, textValue, capturedCompletion, capturedCrossover, capturedSingleChapter,
                capturedWordMode, capturedLanguageMode, capturedSortOrder, capturedSortDirection,
                capturedRatings, capturedWarnings, capturedCategories, capturedFallbackTags
        );
    }

    /**
     * 将先前禁用的筛选胶囊快照恢复到当前筛选参数中。
     */
    public void restorePill(@NonNull PillSnapshot snapshot) {
        ActivePill pill = snapshot.getPill();
        switch (pill.getType()) {
            case KEYWORD:
                setKeyword(snapshot.textValue);
                break;
            case TITLE:
                setTitle(snapshot.textValue);
                break;
            case CREATOR:
                setCreator(snapshot.textValue);
                break;
            case DATE:
                setDate(snapshot.textValue);
                break;
            case COMPLETION:
                setCompletion(snapshot.completion);
                break;
            case CROSSOVER:
                setCrossover(snapshot.crossover);
                break;
            case SINGLE_CHAPTER:
                setSingleChapter(snapshot.singleChapter);
                break;
            case WORDS:
                setWordMode(snapshot.wordMode);
                setCustomWordRule(snapshot.textValue);
                break;
            case LANGUAGE:
                setLanguageMode(snapshot.languageMode);
                setCustomLanguage(snapshot.textValue);
                break;
            case FANDOM:
                if (snapshot.textValue != null) {
                    addFandom(snapshot.textValue);
                } else if (snapshot.fallbackTags != null) {
                    this.fandoms.addAll(snapshot.fallbackTags);
                }
                break;
            case RATING:
                setRatings(snapshot.ratings);
                break;
            case WARNING:
                setWarnings(snapshot.warnings);
                break;
            case CATEGORY:
                setCategories(snapshot.categories);
                break;
            case CHARACTER:
                if (snapshot.textValue != null) {
                    addCharacter(snapshot.textValue);
                } else if (snapshot.fallbackTags != null) {
                    this.characters.addAll(snapshot.fallbackTags);
                }
                break;
            case RELATIONSHIP:
                if (snapshot.textValue != null) {
                    addRelationship(snapshot.textValue);
                } else if (snapshot.fallbackTags != null) {
                    this.relationships.addAll(snapshot.fallbackTags);
                }
                break;
            case ADDITIONAL_TAGS:
                if (snapshot.textValue != null) {
                    addAdditionalTag(snapshot.textValue);
                } else if (snapshot.fallbackTags != null) {
                    this.additionalTags.addAll(snapshot.fallbackTags);
                }
                break;
            case HITS:
                setHits(snapshot.textValue);
                break;
            case KUDOS:
                setKudos(snapshot.textValue);
                break;
            case COMMENTS:
                setComments(snapshot.textValue);
                break;
            case BOOKMARKS:
                setBookmarks(snapshot.textValue);
                break;
            case SORT:
                setSortOrder(snapshot.sortOrder);
                break;
            case SORT_DIRECTION:
                setSortDirection(snapshot.sortDirection);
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
        this.wordMode = other.wordMode;
        this.customWordRule = other.customWordRule;
        this.languageMode = other.languageMode;
        this.customLanguage = other.customLanguage;
        this.fandoms.clear();
        this.fandoms.addAll(other.fandoms);
        this.ratings.clear();
        this.ratings.addAll(other.ratings);
        this.warnings.clear();
        this.warnings.addAll(other.warnings);
        this.categories.clear();
        this.categories.addAll(other.categories);
        this.characters.clear();
        this.characters.addAll(other.characters);
        this.relationships.clear();
        this.relationships.addAll(other.relationships);
        this.additionalTags.clear();
        this.additionalTags.addAll(other.additionalTags);
        this.hits = other.hits;
        this.kudos = other.kudos;
        this.comments = other.comments;
        this.bookmarks = other.bookmarks;
        this.sortOrder = other.sortOrder;
        this.sortDirection = other.sortDirection;
    }

    @NonNull
    @Override
    public Ao3FilterParams clone() {
        Ao3FilterParams copy = new Ao3FilterParams();
        copy.setKeyword(this.keyword);
        copy.setTitle(this.title);
        copy.setCreator(this.creator);
        copy.setDate(this.date);
        copy.setCompletion(this.completion);
        copy.setCrossover(this.crossover);
        copy.setSingleChapter(this.singleChapter);
        copy.setWordMode(this.wordMode);
        copy.setCustomWordRule(this.customWordRule);
        copy.setLanguageMode(this.languageMode);
        copy.setCustomLanguage(this.customLanguage);
        copy.setFandoms(this.fandoms);
        copy.setRatings(new HashSet<>(this.ratings));
        copy.setWarnings(new HashSet<>(this.warnings));
        copy.setCategories(new HashSet<>(this.categories));
        copy.setCharacters(this.characters);
        copy.setRelationships(this.relationships);
        copy.setAdditionalTagsSet(this.additionalTags);
        copy.setHits(this.hits);
        copy.setKudos(this.kudos);
        copy.setComments(this.comments);
        copy.setBookmarks(this.bookmarks);
        copy.setSortOrder(this.sortOrder);
        copy.setSortDirection(this.sortDirection);
        return copy;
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
                wordMode == that.wordMode &&
                Objects.equals(customWordRule, that.customWordRule) &&
                languageMode == that.languageMode &&
                Objects.equals(customLanguage, that.customLanguage) &&
                Objects.equals(fandoms, that.fandoms) &&
                Objects.equals(ratings, that.ratings) &&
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
                sortDirection == that.sortDirection;
    }

    @Override
    public int hashCode() {
        return Objects.hash(keyword, title, creator, date, completion, crossover, singleChapter,
                wordMode, customWordRule, languageMode, customLanguage, fandoms, ratings, warnings,
                categories, characters, relationships, additionalTags, hits, kudos, comments,
                bookmarks, sortOrder, sortDirection);
    }
}
