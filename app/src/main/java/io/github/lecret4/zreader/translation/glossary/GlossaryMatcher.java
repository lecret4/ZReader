package io.github.lecret4.zreader.translation.glossary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 术语库文本匹配、占位符置换与还原引擎 (GlossaryMatcher)
 * <p>
 * 特性：
 * 1. 自动跳过 XML 聚合标签（{@code <item0>} / {@code </item0>}）、极简样式标签（{@code <i>/<b>/<u>/<s>}）
 *    及机器翻译槽位分隔符（{@code ---#---}），确保不会破坏任何协议结构；
 * 2. 最长原文优先，同长度按 作用域优先级 (单本 > 书架 > 全局) -> 精确大小写 -> 列表位置靠前 排序；
 * 3. 纯英文/拉丁词语按整词边界匹配（防子串误伤，如 art 不误伤 heart），含中文或特殊符号按字面子串匹配；
 * 4. 支持机器翻译占位符模式 ({@code [[T0]], [[T1]]}) 的生成与宽容正则还原。
 */
public final class GlossaryMatcher {

    private static final Pattern PROTECTED_TOKEN_PATTERN = Pattern.compile(
            "</?item\\d+>|</?[ibus]>|" + Pattern.quote("---#---"),
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern EXISTING_PLACEHOLDER_PATTERN = Pattern.compile(
            "\\[\\[T(\\d+)\\]\\]",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern TOLERANT_DOUBLE_BRACKET_PATTERN = Pattern.compile(
            "(?:\\[|【|［)\\s*(?:\\[|【|［)\\s*[Tt]\\s*([0-9０-９]+)\\s*(?:\\]|】|］)\\s*(?:\\]|】|］)"
    );

    private static final Pattern TOLERANT_SINGLE_BRACKET_PATTERN = Pattern.compile(
            "(?:\\[|【|［)\\s*[Tt]\\s*([0-9０-９]+)\\s*(?:\\]|】|］)"
    );

    private GlossaryMatcher() {
    }

    public static final class MatchHit {
        public final int start;
        public final int end;
        @NonNull
        public final String matchedText;
        @NonNull
        public final GlossaryEntry entry;
        public final int tier;

        MatchHit(int start, int end, @NonNull String matchedText, @NonNull GlossaryEntry entry, int tier) {
            this.start = start;
            this.end = end;
            this.matchedText = matchedText;
            this.entry = entry;
            this.tier = tier;
        }
    }

    public static final class MatchResult {
        @NonNull
        private final String sourceText;
        @NonNull
        private final List<MatchHit> hits;
        @NonNull
        private final List<GlossaryEntry> uniqueRules;

        MatchResult(@NonNull String sourceText,
                    @NonNull List<MatchHit> hits,
                    @NonNull List<GlossaryEntry> uniqueRules) {
            this.sourceText = sourceText;
            this.hits = Collections.unmodifiableList(hits);
            this.uniqueRules = Collections.unmodifiableList(uniqueRules);
        }

        public boolean hasMatches() {
            return !hits.isEmpty();
        }

        @NonNull
        public String getSourceText() {
            return sourceText;
        }

        @NonNull
        public List<MatchHit> getHits() {
            return hits;
        }

        @NonNull
        public List<GlossaryEntry> getUniqueRules() {
            return uniqueRules;
        }

        @NonNull
        public String replaceDirectly() {
            if (hits.isEmpty()) {
                return sourceText;
            }
            StringBuilder sb = new StringBuilder(sourceText.length());
            int cursor = 0;
            for (MatchHit hit : hits) {
                if (hit.start > cursor) {
                    sb.append(sourceText, cursor, hit.start);
                }
                sb.append(hit.entry.getTarget());
                cursor = hit.end;
            }
            if (cursor < sourceText.length()) {
                sb.append(sourceText, cursor, sourceText.length());
            }
            return sb.toString();
        }

        @NonNull
        public PlaceholderReplacement replaceWithPlaceholders() {
            if (hits.isEmpty()) {
                return new PlaceholderReplacement(sourceText, Collections.emptyMap());
            }
            int nextIndex = findNextAvailablePlaceholderIndex(sourceText);
            Map<String, Integer> targetToId = new LinkedHashMap<>();
            Map<Integer, String> idToTarget = new LinkedHashMap<>();
            StringBuilder sb = new StringBuilder(sourceText.length());
            int cursor = 0;

            for (MatchHit hit : hits) {
                if (hit.start > cursor) {
                    sb.append(sourceText, cursor, hit.start);
                }
                String targetVal = hit.entry.getTarget();
                Integer id = targetToId.get(targetVal);
                if (id == null) {
                    id = nextIndex++;
                    targetToId.put(targetVal, id);
                    idToTarget.put(id, targetVal);
                }
                sb.append("[[T").append(id).append("]]");
                cursor = hit.end;
            }
            if (cursor < sourceText.length()) {
                sb.append(sourceText, cursor, sourceText.length());
            }
            return new PlaceholderReplacement(sb.toString(), idToTarget);
        }
    }

    public static final class PlaceholderReplacement {
        @NonNull
        public final String replacedText;
        @NonNull
        public final Map<Integer, String> idToTarget;

        PlaceholderReplacement(@NonNull String replacedText,
                               @NonNull Map<Integer, String> idToTarget) {
            this.replacedText = replacedText;
            this.idToTarget = Collections.unmodifiableMap(idToTarget);
        }
    }

    public static final class RestoreResult {
        @NonNull
        public final String text;
        public final boolean allRestored;

        RestoreResult(@NonNull String text, boolean allRestored) {
            this.text = text;
            this.allRestored = allRestored;
        }
    }

    @NonNull
    public static MatchResult match(@Nullable String sourceText,
                                    @Nullable List<GlossaryManager.ApplicableTerm> applicableTerms) {
        if (sourceText == null || sourceText.isEmpty() || applicableTerms == null || applicableTerms.isEmpty()) {
            return new MatchResult(sourceText != null ? sourceText : "", Collections.emptyList(), Collections.emptyList());
        }

        // 预先过滤与提取边界属性，保持 applicableTerms 原有的优先级排序
        int termCount = applicableTerms.size();
        GlossaryManager.ApplicableTerm[] terms = applicableTerms.toArray(new GlossaryManager.ApplicableTerm[0]);
        boolean[] needBoundary = new boolean[termCount];
        for (int i = 0; i < termCount; i++) {
            needBoundary[i] = requiresWordBoundary(terms[i].entry.getSource());
        }

        List<MatchHit> hits = new ArrayList<>();
        Map<String, GlossaryEntry> uniqueById = new LinkedHashMap<>();

        Matcher tokenMatcher = PROTECTED_TOKEN_PATTERN.matcher(sourceText);
        int segStart = 0;
        while (tokenMatcher.find()) {
            int tokenStart = tokenMatcher.start();
            if (tokenStart > segStart) {
                scanSegment(sourceText, segStart, tokenStart, terms, needBoundary, hits, uniqueById);
            }
            segStart = tokenMatcher.end();
        }
        if (segStart < sourceText.length()) {
            scanSegment(sourceText, segStart, sourceText.length(), terms, needBoundary, hits, uniqueById);
        }

        return new MatchResult(sourceText, hits, new ArrayList<>(uniqueById.values()));
    }

    /**
     * 轻量零分配判断给定文本是否命中列表中的任意术语规则（遵守保护标签跳过与整词边界）。
     */
    public static boolean matchesAnyEntry(@Nullable String sourceText,
                                          @Nullable List<GlossaryEntry> entries) {
        if (sourceText == null || sourceText.isEmpty() || entries == null || entries.isEmpty()) {
            return false;
        }
        int entryCount = entries.size();
        boolean hasProtection = sourceText.indexOf('<') >= 0 || sourceText.contains("---#---");
        for (int i = 0; i < entryCount; i++) {
            GlossaryEntry entry = entries.get(i);
            if (entry == null) {
                continue;
            }
            String src = entry.getSource();
            int len = src.length();
            if (len == 0 || len > sourceText.length()) {
                continue;
            }
            boolean needBoundary = requiresWordBoundary(src);
            if (!hasProtection) {
                if (containsInSegment(sourceText, 0, sourceText.length(), src, entry.isIgnoreCase(), needBoundary)) {
                    return true;
                }
            } else {
                Matcher tokenMatcher = PROTECTED_TOKEN_PATTERN.matcher(sourceText);
                int segStart = 0;
                while (tokenMatcher.find()) {
                    int tokenStart = tokenMatcher.start();
                    if (tokenStart > segStart
                            && containsInSegment(sourceText, segStart, tokenStart, src, entry.isIgnoreCase(), needBoundary)) {
                        return true;
                    }
                    segStart = tokenMatcher.end();
                }
                if (segStart < sourceText.length()
                        && containsInSegment(sourceText, segStart, sourceText.length(), src, entry.isIgnoreCase(), needBoundary)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsInSegment(@NonNull String fullText,
                                             int segStart,
                                             int segEnd,
                                             @NonNull String src,
                                             boolean ignoreCase,
                                             boolean needBoundary) {
        int len = src.length();
        int maxStart = segEnd - len;
        if (maxStart < segStart) {
            return false;
        }
        char first = src.charAt(0);
        char firstLower = ignoreCase ? Character.toLowerCase(first) : first;
        char firstUpper = ignoreCase ? Character.toUpperCase(first) : first;
        for (int pos = segStart; pos <= maxStart; pos++) {
            char ch = fullText.charAt(pos);
            if ((ch | first) < 128) {
                if (ignoreCase) {
                    if (ch != firstLower && ch != firstUpper) {
                        continue;
                    }
                } else if (ch != first) {
                    continue;
                }
            }
            if (isMatchAt(fullText, pos, segStart, segEnd, src, len, ignoreCase, needBoundary)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMatchAt(@NonNull String fullText,
                                     int pos,
                                     int segStart,
                                     int segEnd,
                                     @NonNull String src,
                                     int len,
                                     boolean ignoreCase,
                                     boolean needBoundary) {
        if (!fullText.regionMatches(ignoreCase, pos, src, 0, len)) {
            return false;
        }
        if (needBoundary) {
            if (pos > segStart && isLatinWordChar(fullText.charAt(pos - 1))) {
                return false;
            }
            int after = pos + len;
            if (after < segEnd && isLatinWordChar(fullText.charAt(after))) {
                return false;
            }
        }
        return true;
    }

    private static void scanSegment(@NonNull String fullText,
                                    int segStart,
                                    int segEnd,
                                    @NonNull GlossaryManager.ApplicableTerm[] terms,
                                    @NonNull boolean[] needBoundary,
                                    @NonNull List<MatchHit> outHits,
                                    @NonNull Map<String, GlossaryEntry> uniqueById) {
        int pos = segStart;
        while (pos < segEnd) {
            GlossaryManager.ApplicableTerm matchedTerm = null;
            int matchedLen = 0;

            for (int t = 0; t < terms.length; t++) {
                GlossaryManager.ApplicableTerm candidate = terms[t];
                String src = candidate.entry.getSource();
                int len = src.length();
                if (len == 0 || pos + len > segEnd) {
                    continue;
                }
                if (isMatchAt(fullText, pos, segStart, segEnd, src, len, candidate.entry.isIgnoreCase(), needBoundary[t])) {
                    matchedTerm = candidate;
                    matchedLen = len;
                    break;
                }
            }

            if (matchedTerm != null) {
                String slice = fullText.substring(pos, pos + matchedLen);
                outHits.add(new MatchHit(pos, pos + matchedLen, slice, matchedTerm.entry, matchedTerm.tier));
                uniqueById.putIfAbsent(matchedTerm.entry.getId(), matchedTerm.entry);
                pos += matchedLen;
            } else {
                pos++;
            }
        }
    }

    /**
     * 判断原文是否属于纯英文/拉丁词语（可包含内部空格），仅由拉丁字母、ASCII 数字和空白构成。
     * 含中文、日韩字符或标点/特殊符号时返回 false，走子串字面匹配。
     */
    public static boolean requiresWordBoundary(@Nullable String source) {
        if (source == null || source.isEmpty()) {
            return false;
        }
        boolean hasWordChar = false;
        int len = source.length();
        for (int i = 0; i < len; i++) {
            char c = source.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            if (isLatinWordChar(c)) {
                hasWordChar = true;
            } else {
                return false;
            }
        }
        return hasWordChar;
    }

    private static boolean isLatinWordChar(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || (c >= 0x00C0 && c <= 0x024F)
                || c == '_';
    }

    private static int findNextAvailablePlaceholderIndex(@NonNull String text) {
        int max = -1;
        Matcher m = EXISTING_PLACEHOLDER_PATTERN.matcher(text);
        while (m.find()) {
            try {
                int val = Integer.parseInt(m.group(1));
                if (val > max) {
                    max = val;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return max + 1;
    }

    @NonNull
    public static RestoreResult restorePlaceholders(@Nullable String translatedText,
                                                    @Nullable Map<Integer, String> idToTarget) {
        String safeText = translatedText != null ? translatedText : "";
        if (idToTarget == null || idToTarget.isEmpty()) {
            return new RestoreResult(safeText, true);
        }

        java.util.Set<Integer> restoredIds = new java.util.HashSet<>();
        String pass1 = applyPatternReplacement(safeText, TOLERANT_DOUBLE_BRACKET_PATTERN, idToTarget, restoredIds, false);

        if (restoredIds.size() < idToTarget.size()) {
            String pass2 = applyPatternReplacement(pass1, TOLERANT_SINGLE_BRACKET_PATTERN, idToTarget, restoredIds, true);
            return new RestoreResult(pass2, restoredIds.size() == idToTarget.size());
        }
        return new RestoreResult(pass1, true);
    }

    @NonNull
    private static String applyPatternReplacement(@NonNull String input,
                                                  @NonNull Pattern pattern,
                                                  @NonNull Map<Integer, String> idToTarget,
                                                  @NonNull java.util.Set<Integer> restoredIds,
                                                  boolean onlyMissingIds) {
        Matcher matcher = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        boolean anyChanged = false;
        while (matcher.find()) {
            int id = parseDigits(matcher.group(1));
            String replacement = idToTarget.get(id);
            if (replacement != null && (!onlyMissingIds || !restoredIds.contains(id))) {
                restoredIds.add(id);
                matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
                anyChanged = true;
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        if (!anyChanged) {
            return input;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static int parseDigits(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1;
        }
        int val = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            int d;
            if (c >= '0' && c <= '9') {
                d = c - '0';
            } else if (c >= '０' && c <= '９') {
                d = c - '０';
            } else {
                return -1;
            }
            if (val > 1_000_000) {
                return -1;
            }
            val = val * 10 + d;
        }
        return val;
    }

    @NonNull
    public static String buildAiPromptSection(@NonNull List<GlossaryEntry> matchedRules) {
        if (matchedRules.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        if (ctx != null) {
            sb.append(ctx.getString(io.github.lecret4.zreader.R.string.prompt_glossary_header)).append('\n');
            sb.append(ctx.getString(io.github.lecret4.zreader.R.string.prompt_glossary_instruction));
        } else {
            sb.append("[Glossary]\n");
            sb.append("Use the specified translations for the following terms naturally and accurately:");
        }
        for (GlossaryEntry entry : matchedRules) {
            sb.append("\n- ").append(entry.getSource()).append(" -> ").append(entry.getTarget());
        }
        return sb.toString();
    }
}
