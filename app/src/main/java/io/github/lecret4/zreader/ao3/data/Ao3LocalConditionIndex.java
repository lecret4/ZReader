package io.github.lecret4.zreader.ao3.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterConditionGroup;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 本地筛选条件索引 (Ao3LocalConditionIndex)
 * <p>
 * 职责：
 * 1. 从 {@link Ao3FilterHistoryQueue} 与 {@link Ao3FilterFavoriteStore} 拆解单条 {@link Ao3FilterCondition}；
 * 2. 以“(维度, 包含/排除极性, 规范化取值)”为独立身份聚合跨条件组的出现频次、历史新鲜度与收藏顺位；
 * 3. 分离存储主值、类型关键词（如 words/字数、kudos/点赞）、结构化取值别名及紧凑范围值，
 *    支撑主搜索栏对范围类与枚举类条件的显式关键词门控。
 */
public class Ao3LocalConditionIndex {

    public static final class LocalEntry {
        @NonNull private final Ao3FilterCondition condition;
        @NonNull private final String identityKey;
        private final boolean inFavorites;
        private final int bestFavoriteIndex;
        private final boolean inHistory;
        private final int occurrenceCount;
        private final int mostRecentHistoryIndex;
        @NonNull private final String primaryTextLower;
        @NonNull private final List<String> typeKeywordsLower;
        @NonNull private final List<String> valueAliasesLower;
        @NonNull private final String compactRangeValue;

        LocalEntry(@NonNull Ao3FilterCondition condition,
                   @NonNull String identityKey,
                   boolean inFavorites,
                   int bestFavoriteIndex,
                   boolean inHistory,
                   int occurrenceCount,
                   int mostRecentHistoryIndex,
                   @NonNull String primaryTextLower,
                   @NonNull List<String> typeKeywordsLower,
                   @NonNull List<String> valueAliasesLower,
                   @NonNull String compactRangeValue) {
            this.condition = condition;
            this.identityKey = identityKey;
            this.inFavorites = inFavorites;
            this.bestFavoriteIndex = bestFavoriteIndex;
            this.inHistory = inHistory;
            this.occurrenceCount = occurrenceCount;
            this.mostRecentHistoryIndex = mostRecentHistoryIndex;
            this.primaryTextLower = primaryTextLower;
            this.typeKeywordsLower = Collections.unmodifiableList(typeKeywordsLower);
            this.valueAliasesLower = Collections.unmodifiableList(valueAliasesLower);
            this.compactRangeValue = compactRangeValue;
        }

        @NonNull
        public Ao3FilterCondition getCondition() {
            return condition;
        }

        @NonNull
        public String getIdentityKey() {
            return identityKey;
        }

        public boolean isInFavorites() {
            return inFavorites;
        }

        public int getBestFavoriteIndex() {
            return bestFavoriteIndex;
        }

        public boolean isInHistory() {
            return inHistory;
        }

        public int getOccurrenceCount() {
            return occurrenceCount;
        }

        public int getMostRecentHistoryIndex() {
            return mostRecentHistoryIndex;
        }

        @NonNull
        public String getPrimaryTextLower() {
            return primaryTextLower;
        }

        @NonNull
        public List<String> getTypeKeywordsLower() {
            return typeKeywordsLower;
        }

        @NonNull
        public List<String> getValueAliasesLower() {
            return valueAliasesLower;
        }

        @NonNull
        public String getCompactRangeValue() {
            return compactRangeValue;
        }
    }

    private static final class MutableAggregate {
        Ao3FilterCondition representative;
        final String identityKey;
        boolean inFavorites = false;
        int bestFavoriteIndex = Integer.MAX_VALUE;
        boolean inHistory = false;
        int occurrenceCount = 0;
        int mostRecentHistoryIndex = Integer.MAX_VALUE;

        MutableAggregate(@NonNull Ao3FilterCondition representative, @NonNull String identityKey) {
            this.representative = representative;
            this.identityKey = identityKey;
        }
    }

    @Nullable
    private final Context appContext;
    @Nullable
    private final Ao3FilterHistoryQueue historyQueue;
    @Nullable
    private final Ao3FilterFavoriteStore favoriteStore;

    private final Object lock = new Object();
    private final AtomicLong version = new AtomicLong(1L);
    private boolean dirty = true;
    private List<LocalEntry> cachedEntries = Collections.emptyList();

    private final Ao3FilterHistoryQueue.OnHistoryChangeListener historyListener = this::invalidate;
    private final Ao3FilterFavoriteStore.OnFavoritesChangeListener favoriteListener = this::invalidate;

    public Ao3LocalConditionIndex(@Nullable Context context,
                                  @Nullable Ao3FilterHistoryQueue historyQueue,
                                  @Nullable Ao3FilterFavoriteStore favoriteStore) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.historyQueue = historyQueue;
        this.favoriteStore = favoriteStore;
        if (this.historyQueue != null) {
            this.historyQueue.addListener(historyListener);
        }
        if (this.favoriteStore != null) {
            this.favoriteStore.addListener(favoriteListener);
        }
    }

    public void invalidate() {
        synchronized (lock) {
            dirty = true;
            version.incrementAndGet();
        }
    }

    public long getVersion() {
        return version.get();
    }

    @NonNull
    public List<LocalEntry> getEntries() {
        synchronized (lock) {
            if (!dirty) {
                return cachedEntries;
            }
            cachedEntries = rebuildLocked();
            dirty = false;
            return cachedEntries;
        }
    }

    @NonNull
    private List<LocalEntry> rebuildLocked() {
        Map<String, MutableAggregate> map = new LinkedHashMap<>();

        if (favoriteStore != null) {
            List<Ao3FilterConditionGroup> favGroups = favoriteStore.getEntries();
            for (int favIdx = 0; favIdx < favGroups.size(); favIdx++) {
                Ao3FilterConditionGroup group = favGroups.get(favIdx);
                if (group == null) continue;
                for (Ao3FilterCondition condition : group.getConditions()) {
                    String key = condition.getCanonicalIdentityKey();
                    MutableAggregate agg = map.get(key);
                    if (agg == null) {
                        agg = new MutableAggregate(condition, key);
                        map.put(key, agg);
                    }
                    agg.inFavorites = true;
                    if (favIdx < agg.bestFavoriteIndex) {
                        agg.bestFavoriteIndex = favIdx;
                    }
                    agg.occurrenceCount++;
                }
            }
        }

        if (historyQueue != null) {
            List<Ao3FilterConditionGroup> histGroups = historyQueue.getEntries();
            for (int histIdx = 0; histIdx < histGroups.size(); histIdx++) {
                Ao3FilterConditionGroup group = histGroups.get(histIdx);
                if (group == null) continue;
                for (Ao3FilterCondition condition : group.getConditions()) {
                    String key = condition.getCanonicalIdentityKey();
                    MutableAggregate agg = map.get(key);
                    if (agg == null) {
                        agg = new MutableAggregate(condition, key);
                        map.put(key, agg);
                    }
                    agg.inHistory = true;
                    if (histIdx < agg.mostRecentHistoryIndex) {
                        agg.mostRecentHistoryIndex = histIdx;
                    }
                    agg.occurrenceCount++;
                }
            }
        }

        List<LocalEntry> result = new ArrayList<>(map.size());
        for (MutableAggregate agg : map.values()) {
            Ao3FilterCondition c = agg.representative;
            String primaryLower = resolvePrimaryLower(c);
            List<String> typeKeywords = buildTypeKeywordsLower(c);
            List<String> valueAliases = buildValueAliasesLower(c);
            String compactRange = buildCompactRangeValue(c, primaryLower);
            result.add(new LocalEntry(
                    c,
                    agg.identityKey,
                    agg.inFavorites,
                    agg.bestFavoriteIndex,
                    agg.inHistory,
                    agg.occurrenceCount,
                    agg.mostRecentHistoryIndex,
                    primaryLower,
                    typeKeywords,
                    valueAliases,
                    compactRange
            ));
        }
        return Collections.unmodifiableList(result);
    }

    @NonNull
    private String resolvePrimaryLower(@NonNull Ao3FilterCondition condition) {
        String resolved = condition.getValueDisplayText().resolveOrNullContext(appContext).trim();
        if (!resolved.isEmpty()) {
            return resolved.toLowerCase(Locale.ROOT);
        }
        if (condition.getTextValue() != null && !condition.getTextValue().trim().isEmpty()) {
            return condition.getTextValue().trim().toLowerCase(Locale.ROOT);
        }
        return fallbackStructuredValueLower(condition);
    }

    @NonNull
    private List<String> buildTypeKeywordsLower(@NonNull Ao3FilterCondition c) {
        Set<String> keywords = new LinkedHashSet<>();
        String typeLabel = c.getTypeLabel().resolveOrNullContext(appContext).trim().toLowerCase(Locale.ROOT);
        if (!typeLabel.isEmpty()) {
            keywords.add(typeLabel);
        }
        switch (c.getType()) {
            case WORDS:
                keywords.add("words");
                keywords.add("word count");
                keywords.add("字数");
                keywords.add("字");
                break;
            case HITS:
                keywords.add("hits");
                keywords.add("点击");
                keywords.add("点");
                break;
            case KUDOS:
                keywords.add("kudos");
                keywords.add("点赞");
                keywords.add("赞");
                keywords.add("点");
                break;
            case COMMENTS:
                keywords.add("comments");
                keywords.add("评论");
                keywords.add("评");
                break;
            case BOOKMARKS:
                keywords.add("bookmarks");
                keywords.add("收藏数");
                keywords.add("收藏");
                keywords.add("收");
                break;
            case DATE:
                keywords.add("date");
                keywords.add("日期");
                keywords.add("日");
                break;
            case LANGUAGE:
                keywords.add("language");
                keywords.add("lang");
                keywords.add("语言");
                break;
            case COMPLETION:
                keywords.add("status");
                keywords.add("completion");
                keywords.add("状态");
                keywords.add("完结状态");
                break;
            case CROSSOVER:
                keywords.add("crossover");
                keywords.add("crossovers");
                keywords.add("跨圈");
                break;
            case SINGLE_CHAPTER:
                keywords.add("single chapter");
                keywords.add("oneshot");
                keywords.add("篇幅");
                keywords.add("单章");
                break;
            case RATING:
                keywords.add("rating");
                keywords.add("分级");
                break;
            case WARNING:
                keywords.add("warning");
                keywords.add("warnings");
                keywords.add("警告");
                break;
            case CATEGORY:
                keywords.add("category");
                keywords.add("categories");
                keywords.add("取向");
                keywords.add("分类");
                break;
            case SORT:
                keywords.add("sort");
                keywords.add("排序");
                break;
            case SORT_DIRECTION:
                keywords.add("order");
                keywords.add("direction");
                keywords.add("顺序");
                break;
            case CREATOR:
                keywords.add("author");
                keywords.add("creator");
                keywords.add("作者");
                break;
            case TITLE:
                keywords.add("title");
                keywords.add("标题");
                break;
            case KEYWORD:
                keywords.add("keyword");
                keywords.add("关键词");
                break;
            default:
                break;
        }
        return new ArrayList<>(keywords);
    }

    @NonNull
    private List<String> buildValueAliasesLower(@NonNull Ao3FilterCondition c) {
        Set<String> aliases = new LinkedHashSet<>();

        switch (c.getType()) {
            case LANGUAGE:
                if (c.getLanguageMode() != null) {
                    String code = c.getLanguageMode().getCode();
                    if (code != null && !code.isEmpty()) {
                        aliases.add(code.toLowerCase(Locale.ROOT));
                    }
                    switch (c.getLanguageMode()) {
                        case ZH:
                            aliases.add("中文");
                            aliases.add("chinese");
                            break;
                        case EN:
                            aliases.add("english");
                            aliases.add("英文");
                            aliases.add("英语");
                            break;
                        case JA:
                            aliases.add("日本語");
                            aliases.add("japanese");
                            aliases.add("日文");
                            aliases.add("日语");
                            break;
                        case CUSTOM:
                            if (c.getTextValue() != null) {
                                aliases.add(c.getTextValue().trim().toLowerCase(Locale.ROOT));
                            }
                            break;
                        default:
                            break;
                    }
                }
                break;

            case COMPLETION:
                if (c.getCompletion() == Ao3FilterParams.CompletionFilter.COMPLETED_ONLY) {
                    aliases.add("complete");
                    aliases.add("completed");
                    aliases.add("完结");
                    aliases.add("已完结");
                    aliases.add("仅完结");
                } else if (c.getCompletion() == Ao3FilterParams.CompletionFilter.IN_PROGRESS) {
                    aliases.add("in progress");
                    aliases.add("wip");
                    aliases.add("连载");
                    aliases.add("连载中");
                    aliases.add("未完结");
                }
                break;

            case CROSSOVER:
                if (c.getCrossover() == Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS) {
                    aliases.add("exclude crossovers");
                    aliases.add("no crossovers");
                    aliases.add("排除跨圈");
                } else if (c.getCrossover() == Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS) {
                    aliases.add("only crossovers");
                    aliases.add("仅限跨圈");
                }
                break;

            case SINGLE_CHAPTER:
                if (c.getSingleChapter() == Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY) {
                    aliases.add("single chapter");
                    aliases.add("oneshot");
                    aliases.add("仅单章");
                    aliases.add("单章");
                }
                break;

            case RATING:
                if (c.getSingleRating() != null) {
                    addRatingAliases(aliases, c.getSingleRating());
                }
                if (c.getExcludedRatings() != null) {
                    for (Ao3Rating r : c.getExcludedRatings()) {
                        addRatingAliases(aliases, r);
                    }
                }
                break;

            case WARNING:
                if (c.getWarnings() != null) {
                    for (Ao3Warning w : c.getWarnings()) {
                        addWarningAliases(aliases, w);
                    }
                }
                break;

            case CATEGORY:
                if (c.getCategories() != null) {
                    for (String cat : c.getCategories()) {
                        if (cat == null) continue;
                        String low = cat.trim().toLowerCase(Locale.ROOT);
                        aliases.add(low);
                        if ("m/m".equals(low)) aliases.add("男男");
                        else if ("f/m".equals(low)) aliases.add("异性");
                        else if ("f/f".equals(low)) aliases.add("女女");
                        else if ("gen".equals(low)) aliases.add("无恋爱");
                        else if ("multi".equals(low)) aliases.add("多角");
                    }
                }
                break;

            case SORT:
                if (c.getSortOrder() != null) {
                    aliases.add(c.getSortOrder().getColumn().toLowerCase(Locale.ROOT));
                    aliases.add(c.getSortOrder().name().toLowerCase(Locale.ROOT));
                    addSortOrderAliases(aliases, c.getSortOrder());
                }
                break;

            case SORT_DIRECTION:
                if (c.getSortDirection() != null) {
                    aliases.add(c.getSortDirection().getCode().toLowerCase(Locale.ROOT));
                    if (c.getSortDirection() == Ao3FilterParams.SortDirection.ASC) {
                        aliases.add("ascending");
                        aliases.add("升序");
                    } else {
                        aliases.add("descending");
                        aliases.add("降序");
                    }
                }
                break;

            default:
                break;
        }
        return new ArrayList<>(aliases);
    }

    @NonNull
    private static String buildCompactRangeValue(@NonNull Ao3FilterCondition c, @NonNull String primaryLower) {
        switch (c.getType()) {
            case WORDS:
            case HITS:
            case KUDOS:
            case COMMENTS:
            case BOOKMARKS:
            case DATE:
                return compactRangeText(c.getTextValue() != null ? c.getTextValue() : primaryLower);
            default:
                return "";
        }
    }

    @NonNull
    public static String compactRangeText(@Nullable String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace(",", "");
    }

    private void addRatingAliases(@NonNull Set<String> aliases, @NonNull Ao3Rating rating) {
        aliases.add(rating.getCode().toLowerCase(Locale.ROOT));
        aliases.add(rating.getOfficialName().toLowerCase(Locale.ROOT));
        aliases.add(rating.name().toLowerCase(Locale.ROOT));
        if (appContext != null) {
            aliases.add(rating.getDisplayName(appContext).toLowerCase(Locale.ROOT));
        }
        switch (rating) {
            case GENERAL:
                aliases.add("全年龄");
                break;
            case TEEN:
                aliases.add("青少年");
                break;
            case MATURE:
                aliases.add("成熟级");
                break;
            case EXPLICIT:
                aliases.add("限制级");
                break;
            case NOT_RATED:
                aliases.add("未评级");
                break;
        }
    }

    private void addWarningAliases(@NonNull Set<String> aliases, @NonNull Ao3Warning warning) {
        aliases.add(warning.getOfficialName().toLowerCase(Locale.ROOT));
        aliases.add(warning.name().toLowerCase(Locale.ROOT));
        if (appContext != null) {
            aliases.add(warning.getShortLabel(appContext).toLowerCase(Locale.ROOT));
        }
        switch (warning) {
            case CHOSE_NOT_TO_WARN:
                aliases.add("未选择警告");
                aliases.add("作者选择不使用警告");
                break;
            case NO_WARNINGS_APPLY:
                aliases.add("无警告");
                aliases.add("无警告适用");
                break;
            case VIOLENCE:
                aliases.add("暴力描写");
                aliases.add("暴力");
                break;
            case MAJOR_DEATH:
                aliases.add("主要角色死亡");
                aliases.add("角色死亡");
                break;
            case RAPE_NON_CON:
                aliases.add("非自愿");
                aliases.add("non-con");
                break;
            case UNDERAGE:
                aliases.add("未成年");
                aliases.add("underage");
                break;
        }
    }

    private static void addSortOrderAliases(@NonNull Set<String> aliases, @NonNull Ao3FilterParams.SortOrder order) {
        switch (order) {
            case DATE_UPDATED:
                aliases.add("updated");
                aliases.add("更新日期");
                break;
            case BEST_MATCH:
                aliases.add("best match");
                aliases.add("最佳匹配");
                break;
            case KUDOS:
                aliases.add("kudos");
                aliases.add("点赞");
                aliases.add("点赞数");
                break;
            case WORDS:
                aliases.add("words");
                aliases.add("字数");
                break;
            case DATE_POSTED:
                aliases.add("posted");
                aliases.add("发布日期");
                break;
            case HITS:
                aliases.add("hits");
                aliases.add("点击");
                aliases.add("点击数");
                break;
            case COMMENTS:
                aliases.add("comments");
                aliases.add("评论");
                aliases.add("评论数");
                break;
            case BOOKMARKS:
                aliases.add("bookmarks");
                aliases.add("收藏数");
                break;
            case AUTHOR:
                aliases.add("author");
                aliases.add("作者");
                break;
            case TITLE:
                aliases.add("title");
                aliases.add("标题");
                break;
        }
    }

    @NonNull
    private static String fallbackStructuredValueLower(@NonNull Ao3FilterCondition c) {
        switch (c.getType()) {
            case WORDS:
                return c.getTextValue() != null ? c.getTextValue().toLowerCase(Locale.ROOT) : "";
            case LANGUAGE:
                if (c.getLanguageMode() == Ao3FilterParams.LanguageFilterMode.CUSTOM) {
                    return c.getTextValue() != null ? c.getTextValue().toLowerCase(Locale.ROOT) : "";
                }
                return c.getLanguageMode() != null ? c.getLanguageMode().getCode().toLowerCase(Locale.ROOT) : "";
            case COMPLETION:
                return c.getCompletion() != null ? c.getCompletion().name().toLowerCase(Locale.ROOT) : "";
            case CROSSOVER:
                return c.getCrossover() != null ? c.getCrossover().name().toLowerCase(Locale.ROOT) : "";
            case SINGLE_CHAPTER:
                return c.getSingleChapter() != null ? c.getSingleChapter().name().toLowerCase(Locale.ROOT) : "";
            case RATING:
                if (c.getSingleRating() != null) {
                    return c.getSingleRating().getCode().toLowerCase(Locale.ROOT);
                }
                return "rating";
            case SORT:
                return c.getSortOrder() != null ? c.getSortOrder().getColumn().toLowerCase(Locale.ROOT) : "";
            case SORT_DIRECTION:
                return c.getSortDirection() != null ? c.getSortDirection().getCode().toLowerCase(Locale.ROOT) : "";
            default:
                return c.getType().name().toLowerCase(Locale.ROOT);
        }
    }
}
