package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.common.text.UiText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AO3 联想推荐黑盒引擎 (Ao3AutocompleteEngine)
 * <p>
 * 职责：
 * 1. 将“输入内容 -> 输出联想”完全从 UI 与网络细节中解耦，全链路围绕唯一的 {@link Ao3FilterCondition} 模型流转；
 * 2. 支持空输入焦点快捷推荐（S_match = 0）、>= 1 字符本地即时响应与防抖远程请求（由 API 层统一持久化缓存）；
 * 3. “包含”与“排除”条件完全独立计分、独立具备推荐资格，冲突单值条件小幅降权并可替换。
 */
public class Ao3AutocompleteEngine {

    public enum Scope {
        ALL("all", null),
        FANDOM("fandom", Ao3FilterCondition.Type.FANDOM),
        CHARACTER("character", Ao3FilterCondition.Type.CHARACTER),
        RELATIONSHIP("relationship", Ao3FilterCondition.Type.RELATIONSHIP),
        ADDITIONAL_TAGS("freeform", Ao3FilterCondition.Type.ADDITIONAL_TAGS);

        private final String key;
        @Nullable
        private final Ao3FilterCondition.Type filterType;

        Scope(@NonNull String key, @Nullable Ao3FilterCondition.Type filterType) {
            this.key = key;
            this.filterType = filterType;
        }

        @NonNull
        public String getKey() {
            return key;
        }

        @Nullable
        public Ao3FilterCondition.Type getFilterType() {
            return filterType;
        }

        @NonNull
        public static Scope fromCategory(@Nullable String category) {
            if (category == null) return ALL;
            switch (category.trim().toLowerCase(Locale.ROOT)) {
                case "fandom":
                    return FANDOM;
                case "character":
                    return CHARACTER;
                case "relationship":
                    return RELATIONSHIP;
                case "freeform":
                case "additional_tags":
                    return ADDITIONAL_TAGS;
                default:
                    return ALL;
            }
        }
    }

    public enum Source {
        MERGED_FAVORITE(5),
        LOCAL_FAVORITE(4),
        MERGED_HISTORY(3),
        LOCAL_HISTORY(2),
        REMOTE(1);

        private final int priority;

        Source(int priority) {
            this.priority = priority;
        }

        public int getPriority() {
            return priority;
        }
    }

    public static final class SuggestionItem {
        @NonNull private final Ao3FilterCondition condition;
        @NonNull private final Source source;
        private final double score;
        private final int localFrequency;
        private final boolean conflictsWithActive;

        public SuggestionItem(@NonNull Ao3FilterCondition condition,
                              @NonNull Source source,
                              double score,
                              int localFrequency,
                              boolean conflictsWithActive) {
            this.condition = condition;
            this.source = source;
            this.score = score;
            this.localFrequency = localFrequency;
            this.conflictsWithActive = conflictsWithActive;
        }

        @NonNull
        public Ao3FilterCondition getCondition() {
            return condition;
        }

        @NonNull
        public Source getSource() {
            return source;
        }

        public double getScore() {
            return score;
        }

        public int getLocalFrequency() {
            return localFrequency;
        }

        public boolean isConflictsWithActive() {
            return conflictsWithActive;
        }

        public boolean isFromFavorite() {
            return source == Source.LOCAL_FAVORITE || source == Source.MERGED_FAVORITE;
        }

        public boolean isFromHistory() {
            return source == Source.LOCAL_HISTORY || source == Source.MERGED_HISTORY;
        }

        @NonNull
        public UiText buildSourceHint() {
            if (isFromFavorite()) {
                return UiText.res(R.string.ao3_suggest_source_favorite);
            }
            if (isFromHistory()) {
                return localFrequency > 1
                        ? UiText.res(R.string.ao3_suggest_source_history_count, localFrequency)
                        : UiText.res(R.string.ao3_suggest_source_history);
            }
            if (conflictsWithActive) {
                return UiText.res(R.string.ao3_suggest_replace_hint);
            }
            return UiText.empty();
        }
    }

    public static final class Request {
        @NonNull public final String query;
        @NonNull public final Scope scope;
        @Nullable public final Boolean excludedBias;
        @Nullable public final Ao3FilterParams activeParams;
        public final int maxResults;

        public Request(@NonNull String query,
                       @NonNull Scope scope,
                       @Nullable Boolean excludedBias,
                       @Nullable Ao3FilterParams activeParams,
                       int maxResults) {
            this.query = query;
            this.scope = scope;
            this.excludedBias = excludedBias;
            this.activeParams = activeParams;
            this.maxResults = Math.max(1, maxResults);
        }
    }

    public interface Callback {
        void onResult(@NonNull String query, @NonNull List<SuggestionItem> items, boolean isFinal);
    }

    public interface DebounceScheduler {
        void schedule(@NonNull Runnable task, long delayMs);
        void cancel(@NonNull Runnable task);
        void postResult(@NonNull Runnable task);
    }

    private static final class MainHandlerScheduler implements DebounceScheduler {
        @Nullable
        private final Handler handler;

        MainHandlerScheduler() {
            Handler h = null;
            try {
                if (Looper.getMainLooper() != null) {
                    h = new Handler(Looper.getMainLooper());
                }
            } catch (Throwable ignored) {
            }
            this.handler = h;
        }

        @Override
        public void schedule(@NonNull Runnable task, long delayMs) {
            if (handler != null) {
                handler.postDelayed(task, Math.max(0L, delayMs));
            } else {
                task.run();
            }
        }

        @Override
        public void cancel(@NonNull Runnable task) {
            if (handler != null) {
                handler.removeCallbacks(task);
            }
        }

        @Override
        public void postResult(@NonNull Runnable task) {
            if (handler == null || Looper.myLooper() == Looper.getMainLooper()) {
                task.run();
            } else {
                handler.post(task);
            }
        }
    }

    private static final class ScoredCandidate {
        @NonNull Ao3FilterCondition condition;
        @NonNull Source source;
        double matchScore;
        double sourceScore;
        double usageScore;
        double mergeScore;
        double conflictPenalty;
        double polarityBonus;
        int localFrequency;
        boolean conflictsWithActive;

        ScoredCandidate(@NonNull Ao3FilterCondition condition, @NonNull Source source) {
            this.condition = condition;
            this.source = source;
        }

        double totalScore() {
            return matchScore + sourceScore + usageScore + mergeScore + polarityBonus - conflictPenalty;
        }
    }

    public static final int DEFAULT_MAX_RESULTS = 12;
    public static final int DEFAULT_QUICK_MAX_RESULTS = 8;

    private static final double WEIGHT_EXACT_MATCH = 100.0;
    private static final double WEIGHT_PREFIX_MATCH = 75.0;
    private static final double WEIGHT_WORD_BOUNDARY_MATCH = 55.0;
    private static final double WEIGHT_SUBSTRING_MATCH = 30.0;
    private static final double WEIGHT_REMOTE_FALLBACK_MATCH = 15.0;
    private static final double ALIAS_MATCH_FACTOR = 0.85;

    private static final double WEIGHT_FAVORITE_BASE = 38.0;
    private static final double WEIGHT_FAVORITE_ORDER_MAX = 8.0;
    private static final double WEIGHT_FAVORITE_ORDER_STEP = 0.4;
    private static final double WEIGHT_HISTORY_BASE = 20.0;
    private static final double WEIGHT_REMOTE_RANK_BASE = 28.0;
    private static final double WEIGHT_REMOTE_RANK_STEP = 1.8;
    private static final double WEIGHT_REMOTE_RANK_MIN = 4.0;

    private static final double WEIGHT_FREQ_SCALE = 5.0;
    private static final double WEIGHT_FREQ_MAX = 20.0;
    private static final double WEIGHT_RECENCY_MAX = 16.0;
    private static final double WEIGHT_RECENCY_STEP = 0.8;

    private static final double WEIGHT_MERGE_BASE = 10.0;
    private static final double WEIGHT_MERGE_REMOTE_FACTOR = 0.35;
    private static final double PENALTY_SINGLETON_CONFLICT = 12.0;
    private static final double BONUS_SAME_POLARITY_IN_DIALOG = 6.0;
    private static final double WEIGHT_RANGE_EXACT_MATCH = 85.0;
    private static final double WEIGHT_RANGE_PREFIX_MATCH = 78.0;
    private static final double WEIGHT_EXCLUDE_TRIGGER_MATCH = 65.0;

    @Nullable
    private Ao3ApiService apiService;
    private final Ao3LocalConditionIndex localIndex;
    private final DebounceScheduler scheduler;

    public Ao3AutocompleteEngine(@Nullable Context context,
                                 @Nullable Ao3ApiService apiService,
                                 @Nullable Ao3FilterHistoryQueue historyQueue,
                                 @Nullable Ao3FilterFavoriteStore favoriteStore) {
        this(apiService,
                new Ao3LocalConditionIndex(context, historyQueue, favoriteStore),
                new MainHandlerScheduler());
    }

    public Ao3AutocompleteEngine(@Nullable Ao3ApiService apiService,
                                 @NonNull Ao3LocalConditionIndex localIndex,
                                 @NonNull DebounceScheduler scheduler) {
        this.apiService = apiService;
        this.localIndex = localIndex;
        this.scheduler = scheduler;
    }

    public void setApiService(@Nullable Ao3ApiService apiService) {
        this.apiService = apiService;
    }

    @NonNull
    public Ao3LocalConditionIndex getLocalIndex() {
        return localIndex;
    }

    @NonNull
    public Session createSession(long debounceMs) {
        return new Session(debounceMs);
    }

    /**
     * 独立的联想输入会话，隔离不同输入控件的防抖定时器与并发序号。
     */
    public final class Session {
        private final long debounceMs;
        private final AtomicLong sequence = new AtomicLong(0L);
        @Nullable
        private Runnable pendingTask;

        Session(long debounceMs) {
            this.debounceMs = Math.max(0L, debounceMs);
        }

        public void cancel() {
            sequence.incrementAndGet();
            if (pendingTask != null) {
                scheduler.cancel(pendingTask);
                pendingTask = null;
            }
        }

        public void submit(@NonNull Request request, @NonNull Callback callback) {
            final long seq = sequence.incrementAndGet();
            if (pendingTask != null) {
                scheduler.cancel(pendingTask);
                pendingTask = null;
            }

            final String trimmedQuery = request.query.trim();
            final String normQuery = trimmedQuery.toLowerCase(Locale.ROOT);
            final Ao3FilterParams activeSnapshot = request.activeParams != null
                    ? request.activeParams.normalizedCopy()
                    : null;

            // 1. 空输入或纯排除触发词（- / 排除 / exclude）：不发网络请求，仅计算本地候选
            final ParsedQuery parsed = parseQuery(request.scope, normQuery);
            if (normQuery.isEmpty() || parsed.excludeMode || apiService == null) {
                List<SuggestionItem> localSuggestions = computeSuggestions(
                        request.scope, request.excludedBias, normQuery, activeSnapshot, Collections.emptyMap(), request.maxResults);
                scheduler.postResult(() -> {
                    if (sequence.get() == seq) {
                        callback.onResult(trimmedQuery, localSuggestions, true);
                    }
                });
                return;
            }

            // 2. 非空输入 (>= 1 字符)：立即回调纯本地结果，再经防抖向 API 服务请求联想（命中统一永久缓存时自动免联网）
            final List<SuggestionItem> localOnly = computeSuggestions(
                    request.scope, request.excludedBias, normQuery, activeSnapshot, Collections.emptyMap(), request.maxResults);
            scheduler.postResult(() -> {
                if (sequence.get() == seq) {
                    callback.onResult(trimmedQuery, localOnly, false);
                }
            });

            final Runnable task = () -> {
                if (sequence.get() != seq) {
                    return;
                }
                final String fetchCategory = request.scope.getKey();
                Ao3ApiService service = apiService;
                if (service == null) {
                    scheduler.postResult(() -> {
                        if (sequence.get() == seq) {
                            callback.onResult(trimmedQuery, localOnly, true);
                        }
                    });
                    return;
                }

                service.getSuggestions(trimmedQuery, fetchCategory, new Ao3ApiService.Callback<List<Ao3FilterCondition>>() {
                    @Override
                    public void onSuccess(List<Ao3FilterCondition> result) {
                        if (sequence.get() != seq) {
                            return;
                        }
                        Map<String, List<Ao3FilterCondition>> allRemotes =
                                groupRemoteResultsByCategory(fetchCategory, result);
                        List<SuggestionItem> merged = computeSuggestions(
                                request.scope, request.excludedBias, normQuery, activeSnapshot, allRemotes, request.maxResults);
                        scheduler.postResult(() -> {
                            if (sequence.get() == seq) {
                                callback.onResult(trimmedQuery, merged, true);
                            }
                        });
                    }

                    @Override
                    public void onError(Throwable error) {
                        if (sequence.get() != seq) {
                            return;
                        }
                        scheduler.postResult(() -> {
                            if (sequence.get() == seq) {
                                callback.onResult(trimmedQuery, localOnly, true);
                            }
                        });
                    }
                });
            };
            pendingTask = task;
            scheduler.schedule(task, debounceMs);
        }
    }

    @NonNull
    private static Map<String, List<Ao3FilterCondition>> groupRemoteResultsByCategory(
            @NonNull String fetchCategory,
            @Nullable List<Ao3FilterCondition> result) {
        List<Ao3FilterCondition> safeList = result != null ? result : Collections.emptyList();
        Map<String, List<Ao3FilterCondition>> grouped = new HashMap<>();
        if ("all".equalsIgnoreCase(fetchCategory)) {
            List<Ao3FilterCondition> chars = new ArrayList<>();
            List<Ao3FilterCondition> rels = new ArrayList<>();
            for (Ao3FilterCondition c : safeList) {
                if (c == null) continue;
                if (c.getType() == Ao3FilterCondition.Type.RELATIONSHIP) {
                    rels.add(c);
                } else if (c.getType() == Ao3FilterCondition.Type.CHARACTER) {
                    chars.add(c);
                }
            }
            grouped.put("character", chars);
            grouped.put("relationship", rels);
        } else {
            grouped.put(Scope.fromCategory(fetchCategory).getKey(), safeList);
        }
        return grouped;
    }

    private static final class ParsedQuery {
        final boolean excludeMode;
        @NonNull final String effectiveQuery;
        final boolean excludeTriggerOnly;

        ParsedQuery(boolean excludeMode, @NonNull String effectiveQuery, boolean excludeTriggerOnly) {
            this.excludeMode = excludeMode;
            this.effectiveQuery = effectiveQuery;
            this.excludeTriggerOnly = excludeTriggerOnly;
        }
    }

    /**
     * 若查询带有主栏排除触发前缀（- / 排除 / exclude），剥离前缀返回核心关键词，否则返回原去首尾空白文本。
     */
    @NonNull
    public static String stripExcludePrefix(@Nullable String query) {
        if (query == null) {
            return "";
        }
        String trimmed = query.trim();
        ParsedQuery parsed = parseQuery(Scope.ALL, trimmed.toLowerCase(Locale.ROOT));
        if (!parsed.excludeMode) {
            return trimmed;
        }
        return parsed.effectiveQuery;
    }

    @NonNull
    private static ParsedQuery parseQuery(@NonNull Scope scope, @NonNull String normQuery) {
        if (scope != Scope.ALL || normQuery.isEmpty()) {
            return new ParsedQuery(false, normQuery, false);
        }
        if (normQuery.startsWith("-")) {
            String rest = normQuery.substring(1).trim();
            return new ParsedQuery(true, rest, rest.isEmpty());
        }
        if (normQuery.startsWith("排除")) {
            String rest = normQuery.substring("排除".length()).trim();
            return new ParsedQuery(true, rest, rest.isEmpty());
        }
        if ("exclude".startsWith(normQuery) && normQuery.length() >= 3) {
            return new ParsedQuery(true, "", true);
        }
        if (normQuery.startsWith("exclude ")) {
            String rest = normQuery.substring("exclude ".length()).trim();
            return new ParsedQuery(true, rest, rest.isEmpty());
        }
        return new ParsedQuery(false, normQuery, false);
    }

    @NonNull
    private List<SuggestionItem> computeSuggestions(@NonNull Scope scope,
                                                    @Nullable Boolean excludedBias,
                                                    @NonNull String normQuery,
                                                    @Nullable Ao3FilterParams activeParams,
                                                    @NonNull Map<String, List<Ao3FilterCondition>> remoteByCategory,
                                                    int maxResults) {
        List<Ao3FilterCondition> activeConditions = activeParams != null
                ? activeParams.buildConditions()
                : Collections.emptyList();
        ParsedQuery parsed = parseQuery(scope, normQuery);

        // Key 为候选语义身份：主搜索栏严格区分包含与排除；单向抽屉框内按同维度标签名去重
        Map<String, ScoredCandidate> candidates = new LinkedHashMap<>();

        // 1. 检索并打分本地条件池
        for (Ao3LocalConditionIndex.LocalEntry entry : localIndex.getEntries()) {
            Ao3FilterCondition original = entry.getCondition();
            if (scope.getFilterType() != null && original.getType() != scope.getFilterType()) {
                continue;
            }

            double matchScore = computeLocalCandidateScore(scope, entry, normQuery, parsed);
            if (matchScore < 0.0) {
                continue;
            }

            Ao3FilterCondition effectiveCondition = (excludedBias != null)
                    ? original.withExcluded(excludedBias)
                    : original;

            if (isExactMatchInActive(effectiveCondition, activeConditions)) {
                continue;
            }

            String candidateKey = effectiveCondition.getCanonicalIdentityKey();
            Source source = entry.isInFavorites() ? Source.LOCAL_FAVORITE : Source.LOCAL_HISTORY;
            double sourceScore = computeLocalSourceScore(entry);
            double usageScore = computeLocalUsageScore(entry);
            boolean conflict = hasSingletonConflictInActive(effectiveCondition, activeConditions);
            double conflictPenalty = conflict ? PENALTY_SINGLETON_CONFLICT : 0.0;
            double polarityBonus = (excludedBias != null && original.isExcluded() == excludedBias)
                    ? BONUS_SAME_POLARITY_IN_DIALOG
                    : 0.0;

            ScoredCandidate existing = candidates.get(candidateKey);
            if (existing != null) {
                // 仅可能在单向抽屉框内出现同标签不同原极性的聚合，保留高分并累加频次
                existing.localFrequency += entry.getOccurrenceCount();
                existing.sourceScore = Math.max(existing.sourceScore, sourceScore);
                existing.usageScore = Math.max(existing.usageScore, usageScore);
                existing.polarityBonus = Math.max(existing.polarityBonus, polarityBonus);
                if (source.getPriority() > existing.source.getPriority()) {
                    existing.source = source;
                }
                continue;
            }

            ScoredCandidate cand = new ScoredCandidate(effectiveCondition, source);
            cand.matchScore = matchScore;
            cand.sourceScore = sourceScore;
            cand.usageScore = usageScore;
            cand.conflictPenalty = conflictPenalty;
            cand.polarityBonus = polarityBonus;
            cand.localFrequency = entry.getOccurrenceCount();
            cand.conflictsWithActive = conflict;
            candidates.put(candidateKey, cand);
        }

        // 2. 融合远程联想结果（排除模式下跳过远端包含态标签；非排除模式下若在排除抽屉框则转为排除态展示）
        if (!normQuery.isEmpty() && !parsed.excludeMode && !remoteByCategory.isEmpty()) {
            for (List<Ao3FilterCondition> remoteList : remoteByCategory.values()) {
                if (remoteList == null) continue;
                for (int rank = 0; rank < remoteList.size(); rank++) {
                    Ao3FilterCondition rawRemote = remoteList.get(rank);
                    if (rawRemote == null) continue;
                    Ao3FilterCondition effectiveRemote = (excludedBias != null)
                            ? rawRemote.withExcluded(excludedBias)
                            : rawRemote;

                    if (isExactMatchInActive(effectiveRemote, activeConditions)) {
                        continue;
                    }

                    double remoteRankScore = Math.max(WEIGHT_REMOTE_RANK_MIN,
                            WEIGHT_REMOTE_RANK_BASE - rank * WEIGHT_REMOTE_RANK_STEP);
                    String key = effectiveRemote.getCanonicalIdentityKey();
                    ScoredCandidate existing = candidates.get(key);
                    if (existing != null) {
                        // 仅当同一极性（包含态在主栏，或同极性在抽屉）才合并加权；主栏的排除态 key 不同，天然互不干扰
                        if (existing.source == Source.LOCAL_FAVORITE) {
                            existing.source = Source.MERGED_FAVORITE;
                        } else if (existing.source == Source.LOCAL_HISTORY) {
                            existing.source = Source.MERGED_HISTORY;
                        }
                        double remoteMerge = WEIGHT_MERGE_BASE + WEIGHT_MERGE_REMOTE_FACTOR * remoteRankScore;
                        existing.mergeScore = Math.max(existing.mergeScore, remoteMerge);
                        continue;
                    }

                    String textLower = effectiveRemote.getTextValue() != null
                            ? effectiveRemote.getTextValue().trim().toLowerCase(Locale.ROOT)
                            : "";
                    double matchScore = Math.max(WEIGHT_REMOTE_FALLBACK_MATCH,
                            computeTextMatchScore(textLower, normQuery));

                    ScoredCandidate remoteCand = new ScoredCandidate(effectiveRemote, Source.REMOTE);
                    remoteCand.matchScore = matchScore;
                    remoteCand.sourceScore = remoteRankScore;
                    candidates.put(key, remoteCand);
                }
            }
        }

        // 3. 排序与截断
        List<ScoredCandidate> sorted = new ArrayList<>(candidates.values());
        sorted.sort((a, b) -> {
            int scoreCmp = Double.compare(b.totalScore(), a.totalScore());
            if (scoreCmp != 0) return scoreCmp;
            int srcCmp = Integer.compare(b.source.getPriority(), a.source.getPriority());
            if (srcCmp != 0) return srcCmp;
            String aVal = a.condition.getTextValue() != null ? a.condition.getTextValue() : "";
            String bVal = b.condition.getTextValue() != null ? b.condition.getTextValue() : "";
            int lenCmp = Integer.compare(aVal.length(), bVal.length());
            if (lenCmp != 0) return lenCmp;
            return aVal.compareToIgnoreCase(bVal);
        });

        int limit = Math.min(maxResults, sorted.size());
        List<ScoredCandidate> topCandidates = new ArrayList<>(sorted.subList(0, limit));

        // 4. 主搜索框键入内容时（多类型混合推荐），对按分数筛选出的前 N 条再按类别做无视分数的稳定二次分组排序：
        //    角色 > 配对 > 同人圈 > 其它（组内仍保留分数降序）
        if (scope == Scope.ALL && !normQuery.isEmpty() && topCandidates.size() > 1) {
            topCandidates.sort((a, b) -> Integer.compare(
                    categoryDisplayRank(a.condition.getType()),
                    categoryDisplayRank(b.condition.getType())
            ));
        }

        List<SuggestionItem> finalItems = new ArrayList<>(limit);
        for (ScoredCandidate sc : topCandidates) {
            finalItems.add(new SuggestionItem(
                    sc.condition,
                    sc.source,
                    sc.totalScore(),
                    sc.localFrequency,
                    sc.conflictsWithActive
            ));
        }
        return Collections.unmodifiableList(finalItems);
    }

    private static int categoryDisplayRank(@NonNull Ao3FilterCondition.Type type) {
        switch (type) {
            case CHARACTER:
                return 0;
            case RELATIONSHIP:
                return 1;
            case FANDOM:
                return 2;
            default:
                return 3;
        }
    }

    private static boolean isExactMatchInActive(@NonNull Ao3FilterCondition candidate,
                                                @NonNull List<Ao3FilterCondition> activeConditions) {
        for (Ao3FilterCondition active : activeConditions) {
            if (active.sameConditionValue(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSingletonConflictInActive(@NonNull Ao3FilterCondition candidate,
                                                        @NonNull List<Ao3FilterCondition> activeConditions) {
        if (!candidate.isSingletonDimension()) {
            return false;
        }
        for (Ao3FilterCondition active : activeConditions) {
            if (active.sameTarget(candidate) && !active.sameConditionValue(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static double computeLocalSourceScore(@NonNull Ao3LocalConditionIndex.LocalEntry entry) {
        if (entry.isInFavorites()) {
            double favBonus = Math.max(0.0, WEIGHT_FAVORITE_ORDER_MAX - entry.getBestFavoriteIndex() * WEIGHT_FAVORITE_ORDER_STEP);
            return WEIGHT_FAVORITE_BASE + favBonus;
        }
        if (entry.isInHistory()) {
            return WEIGHT_HISTORY_BASE;
        }
        return 0.0;
    }

    private static double computeLocalUsageScore(@NonNull Ao3LocalConditionIndex.LocalEntry entry) {
        double freqScore = 0.0;
        if (entry.getOccurrenceCount() > 0) {
            double log2 = Math.log(1.0 + entry.getOccurrenceCount()) / Math.log(2.0);
            freqScore = Math.min(WEIGHT_FREQ_MAX, WEIGHT_FREQ_SCALE * log2);
        }
        double recencyScore = 0.0;
        if (entry.isInHistory() && entry.getMostRecentHistoryIndex() != Integer.MAX_VALUE) {
            recencyScore = Math.max(0.0,
                    WEIGHT_RECENCY_MAX - entry.getMostRecentHistoryIndex() * WEIGHT_RECENCY_STEP);
        }
        return freqScore + recencyScore;
    }

    /**
     * 计算本地条件在当前作用域与查询下的准入与匹配分；返回 < 0 表示被门控过滤。
     */
    private static double computeLocalCandidateScore(@NonNull Scope scope,
                                                     @NonNull Ao3LocalConditionIndex.LocalEntry entry,
                                                     @NonNull String normQuery,
                                                     @NonNull ParsedQuery parsed) {
        Ao3FilterCondition.Type type = entry.getCondition().getType();
        if (normQuery.isEmpty()) {
            if (scope == Scope.ALL
                    && type != Ao3FilterCondition.Type.CHARACTER
                    && type != Ao3FilterCondition.Type.RELATIONSHIP) {
                return -1.0;
            }
            return 0.0;
        }
        if (scope != Scope.ALL) {
            double score = computeTextMatchScore(entry.getPrimaryTextLower(), normQuery);
            return score > 0.0 ? score : -1.0;
        }
        if (parsed.excludeMode) {
            if (!entry.getCondition().isExcluded()) {
                return -1.0;
            }
            if (parsed.excludeTriggerOnly) {
                return WEIGHT_EXCLUDE_TRIGGER_MATCH;
            }
            double score = computeTypedLocalMatchScore(entry, parsed.effectiveQuery);
            return score > 0.0 ? score : -1.0;
        }
        double score = computeTypedLocalMatchScore(entry, normQuery);
        return score > 0.0 ? score : -1.0;
    }

    private static double computeTypedLocalMatchScore(@NonNull Ao3LocalConditionIndex.LocalEntry entry,
                                                      @NonNull String query) {
        Ao3FilterCondition.Type type = entry.getCondition().getType();
        if (isRangeType(type)) {
            return computeRangeMatchScore(entry, query);
        }
        if (isStructuredEnumType(type)) {
            if (isPureAscii(query) && query.length() < 2) {
                return 0.0;
            }
            double best = computeTextMatchScore(entry.getPrimaryTextLower(), query);
            best = Math.max(best, bestAliasTextScore(entry.getValueAliasesLower(), query));
            best = Math.max(best, bestTypeKeywordPrefixScore(entry.getTypeKeywordsLower(), query, WEIGHT_PREFIX_MATCH * ALIAS_MATCH_FACTOR));
            return best;
        }
        // Tier 1: 标签与文本条件
        double best = computeTextMatchScore(entry.getPrimaryTextLower(), query);
        best = Math.max(best, bestAliasTextScore(entry.getValueAliasesLower(), query));
        best = Math.max(best, exactTypeKeywordScore(entry.getTypeKeywordsLower(), query));
        return best;
    }

    private static double computeRangeMatchScore(@NonNull Ao3LocalConditionIndex.LocalEntry entry,
                                                 @NonNull String query) {
        double best = bestTypeKeywordPrefixScore(entry.getTypeKeywordsLower(), query, WEIGHT_RANGE_PREFIX_MATCH);
        String compactQuery = Ao3LocalConditionIndex.compactRangeText(query);
        String compactValue = entry.getCompactRangeValue();
        if (isExplicitRangeQuery(compactQuery) && !compactValue.isEmpty()) {
            if (compactValue.equals(compactQuery)) {
                best = Math.max(best, WEIGHT_RANGE_EXACT_MATCH);
            } else if (compactValue.startsWith(compactQuery)) {
                best = Math.max(best, WEIGHT_RANGE_PREFIX_MATCH);
            }
        }
        return best;
    }

    private static double bestAliasTextScore(@NonNull List<String> aliases, @NonNull String query) {
        double best = 0.0;
        for (String alias : aliases) {
            double score = computeTextMatchScore(alias, query) * ALIAS_MATCH_FACTOR;
            if (score > best) {
                best = score;
            }
        }
        return best;
    }

    private static double bestTypeKeywordPrefixScore(@NonNull List<String> keywords,
                                                     @NonNull String query,
                                                     double prefixScore) {
        if (query.isEmpty()) {
            return 0.0;
        }
        double best = 0.0;
        for (String kw : keywords) {
            if (kw.equals(query)) {
                best = Math.max(best, WEIGHT_RANGE_EXACT_MATCH);
            } else if (kw.startsWith(query)) {
                best = Math.max(best, prefixScore);
            }
        }
        return best;
    }

    private static double exactTypeKeywordScore(@NonNull List<String> keywords, @NonNull String query) {
        if (query.isEmpty()) {
            return 0.0;
        }
        boolean nonAsciiQuery = !isPureAscii(query);
        double best = 0.0;
        for (String kw : keywords) {
            if (kw.equals(query)) {
                best = Math.max(best, WEIGHT_EXACT_MATCH * ALIAS_MATCH_FACTOR);
            } else if (nonAsciiQuery && query.length() >= 2 && kw.startsWith(query)) {
                best = Math.max(best, WEIGHT_PREFIX_MATCH * ALIAS_MATCH_FACTOR);
            }
        }
        return best;
    }

    private static boolean isRangeType(@NonNull Ao3FilterCondition.Type type) {
        switch (type) {
            case WORDS:
            case HITS:
            case KUDOS:
            case COMMENTS:
            case BOOKMARKS:
            case DATE:
                return true;
            default:
                return false;
        }
    }

    private static boolean isStructuredEnumType(@NonNull Ao3FilterCondition.Type type) {
        switch (type) {
            case RATING:
            case WARNING:
            case CATEGORY:
            case LANGUAGE:
            case COMPLETION:
            case CROSSOVER:
            case SINGLE_CHAPTER:
            case SORT:
            case SORT_DIRECTION:
                return true;
            default:
                return false;
        }
    }

    private static boolean isExplicitRangeQuery(@NonNull String compactQuery) {
        if (compactQuery.length() < 2) {
            return false;
        }
        char first = compactQuery.charAt(0);
        if (first == '>' || first == '<') {
            int digitPos = (compactQuery.length() > 2 && compactQuery.charAt(1) == '=') ? 2 : 1;
            return digitPos < compactQuery.length() && Character.isDigit(compactQuery.charAt(digitPos));
        }
        int dashIdx = compactQuery.indexOf('-');
        if (dashIdx > 0) {
            for (int i = 0; i < dashIdx; i++) {
                if (!Character.isDigit(compactQuery.charAt(i))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static boolean isPureAscii(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 0x80) {
                return false;
            }
        }
        return true;
    }

    static double computeTextMatchScore(@NonNull String candidateLower, @NonNull String normQuery) {
        if (candidateLower.isEmpty() || normQuery.isEmpty()) {
            return 0.0;
        }
        if (candidateLower.equals(normQuery)) {
            return WEIGHT_EXACT_MATCH;
        }
        if (candidateLower.startsWith(normQuery)) {
            return WEIGHT_PREFIX_MATCH;
        }
        int idx = candidateLower.indexOf(normQuery);
        while (idx >= 0) {
            if (idx == 0 || isWordBoundaryChar(candidateLower.charAt(idx - 1))) {
                return WEIGHT_WORD_BOUNDARY_MATCH;
            }
            idx = candidateLower.indexOf(normQuery, idx + 1);
        }
        if (candidateLower.contains(normQuery)) {
            return WEIGHT_SUBSTRING_MATCH;
        }
        return 0.0;
    }

    private static boolean isWordBoundaryChar(char ch) {
        return ch == ' ' || ch == '/' || ch == '&' || ch == '(' || ch == ':' || ch == '-' || ch == '|' || ch == ',' || ch == '>' || ch == '<';
    }
}
