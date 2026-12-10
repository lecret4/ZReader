package io.github.lecret4.zreader.translation.protocol;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * XML 语义槽位聚合与拆分协议 (XmlSlotProtocol)
 * <p>
 * 采用无属性标点的编号标签格式（{@code <item0>...</item0>}），避免模型在属性等号或引号上产生标点变形；
 * 解析端通过零正则单遍字符扫描实现标签变体容错、全角/弯引号与隐形字符过滤、缺失闭合标签截断保护，
 * 并输出完整的结构审计结果，以支持安全的局部补孔与保守的二分拆半降级策略。
 */
public final class XmlSlotProtocol {

    private XmlSlotProtocol() {}

    private static final int TAG_OPEN = 1;
    private static final int TAG_CLOSE = 2;
    private static final int TAG_SELF_CLOSE = 3;

    private static final class ParsedTag {
        int kind;
        int id;
        int start;
        int end;
    }

    public static class SlotMismatchException extends RuntimeException {
        public final int expectedCount;
        public final int actualCount;

        public SlotMismatchException(int expectedCount, int actualCount, String message) {
            super(message);
            this.expectedCount = expectedCount;
            this.actualCount = actualCount;
        }
    }

    /**
     * 结构化解析审计结果：除提供已解析条目映射外，还记录缺失、重复、越界、乱序、
     * 缺闭合标签及标签间隙游离文本信号，供上层决策“局部补孔”或“二分拆半”。
     */
    public static final class ParseResult {
        private final int expectedCount;
        @NonNull
        private final String rawResponse;
        @NonNull
        private final Map<Integer, String> items;
        @NonNull
        private final List<Integer> missingIds;
        @NonNull
        private final List<Integer> duplicateIds;
        @NonNull
        private final List<Integer> outOfRangeIds;
        private final boolean orderViolated;
        private final boolean hasUnclosedTruncation;
        @NonNull
        private final int[] openStart;
        @NonNull
        private final int[] closeEnd;
        @NonNull
        private final boolean[] explicitlyClosed;

        private ParseResult(int expectedCount,
                            @NonNull String rawResponse,
                            @NonNull Map<Integer, String> items,
                            @NonNull List<Integer> missingIds,
                            @NonNull List<Integer> duplicateIds,
                            @NonNull List<Integer> outOfRangeIds,
                            boolean orderViolated,
                            boolean hasUnclosedTruncation,
                            @NonNull int[] openStart,
                            @NonNull int[] closeEnd,
                            @NonNull boolean[] explicitlyClosed) {
            this.expectedCount = expectedCount;
            this.rawResponse = rawResponse;
            this.items = Collections.unmodifiableMap(items);
            this.missingIds = Collections.unmodifiableList(missingIds);
            this.duplicateIds = Collections.unmodifiableList(duplicateIds);
            this.outOfRangeIds = Collections.unmodifiableList(outOfRangeIds);
            this.orderViolated = orderViolated;
            this.hasUnclosedTruncation = hasUnclosedTruncation;
            this.openStart = openStart;
            this.closeEnd = closeEnd;
            this.explicitlyClosed = explicitlyClosed;
        }

        public int getExpectedCount() {
            return expectedCount;
        }

        @NonNull
        public Map<Integer, String> getItems() {
            return items;
        }

        @NonNull
        public List<Integer> getMissingIds() {
            return missingIds;
        }

        @NonNull
        public List<Integer> getDuplicateIds() {
            return duplicateIds;
        }

        @NonNull
        public List<Integer> getOutOfRangeIds() {
            return outOfRangeIds;
        }

        public boolean isOrderViolated() {
            return orderViolated;
        }

        public boolean hasUnclosedTruncation() {
            return hasUnclosedTruncation;
        }

        /**
         * 严格完全匹配成功：0 ~ expectedCount-1 全部无异常解析且无重复/越界/乱序。
         */
        public boolean isExactSuccess() {
            return missingIds.isEmpty()
                    && duplicateIds.isEmpty()
                    && outOfRangeIds.isEmpty()
                    && !orderViolated
                    && items.size() == expectedCount;
        }

        /**
         * 将严格校验通过的结果按 0 ~ expectedCount-1 顺序导出；若未严格通过则抛出携带诊断细节的异常。
         */
        @NonNull
        public List<String> toOrderedListOrThrow() throws SlotMismatchException {
            if (!isExactSuccess()) {
                throw new SlotMismatchException(expectedCount, items.size(), buildDiagnosticMessage(null));
            }
            List<String> ordered = new ArrayList<>(expectedCount);
            for (int i = 0; i < expectedCount; i++) {
                ordered.add(items.get(i));
            }
            return ordered;
        }

        /**
         * 保守判断是否满足“安全局部补孔”准入条件：
         * 1. 批次大小 >= 4，缺失 1~2 条且命中率 >= 2/3；
         * 2. 无重复 ID、无越界 ID、无乱序、无缺闭合截断；
         * 3. 非空原文未出现空译文槽位（防模型敷衍跳译或内容合并）；
         * 4. 每个缺失 ID 互相不相邻，且在其本应出现的标签间隙内确认存在未归属的游离文本/标签残片，
         *    确保缺失条目只是标签写坏掉在标签外，而非被相邻段落吞并。
         */
        public boolean canSafelyRecoverPartial(@NonNull List<String> sourceTexts) {
            if (expectedCount < 4 || missingIds.isEmpty() || missingIds.size() > 2) {
                return false;
            }
            int minParsedRequired = (expectedCount * 2 + 2) / 3;
            if (items.size() < minParsedRequired) {
                return false;
            }
            if (!duplicateIds.isEmpty() || !outOfRangeIds.isEmpty() || orderViolated || hasUnclosedTruncation) {
                return false;
            }
            for (Map.Entry<Integer, String> entry : items.entrySet()) {
                int idx = entry.getKey();
                String val = entry.getValue();
                if (idx >= 0 && idx < sourceTexts.size()) {
                    String src = sourceTexts.get(idx);
                    if (src != null && !src.trim().isEmpty() && (val == null || val.trim().isEmpty())) {
                        return false;
                    }
                }
            }

            Set<Integer> missingSet = new HashSet<>(missingIds);
            for (int k : missingIds) {
                if (missingSet.contains(k - 1) || missingSet.contains(k + 1)) {
                    return false;
                }
                if (k == 0) {
                    if (expectedCount < 2 || openStart[1] < 0) {
                        return false;
                    }
                    if (!containsItemTagResidue(rawResponse, 0, openStart[1])) {
                        return false;
                    }
                } else if (k == expectedCount - 1) {
                    if (!explicitlyClosed[k - 1] || closeEnd[k - 1] < 0) {
                        return false;
                    }
                    if (!containsItemTagResidue(rawResponse, closeEnd[k - 1], rawResponse.length())) {
                        return false;
                    }
                } else {
                    if (!explicitlyClosed[k - 1] || closeEnd[k - 1] < 0 || openStart[k + 1] < closeEnd[k - 1]) {
                        return false;
                    }
                    if (!containsNonBlankContent(rawResponse, closeEnd[k - 1], openStart[k + 1])) {
                        return false;
                    }
                }
            }
            return true;
        }

        @NonNull
        public io.github.lecret4.zreader.common.text.UiText buildDiagnosticUiText() {
            if (rawResponse.trim().isEmpty()) {
                return io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_err_xml_empty, expectedCount);
            }
            return io.github.lecret4.zreader.common.text.UiText.raw(buildDiagnosticMessage(null));
        }

        @NonNull
        public String buildDiagnosticMessage() {
            return buildDiagnosticMessage(null);
        }

        @NonNull
        public String buildDiagnosticMessage(@Nullable android.content.Context context) {
            android.content.Context ctx = (context != null)
                    ? context
                    : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            if (rawResponse.trim().isEmpty()) {
                return ctx != null
                        ? ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_empty, expectedCount)
                        : ("Empty AI response (expected: " + expectedCount + ")");
            }
            StringBuilder sb = new StringBuilder();
            if (ctx != null) {
                sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_agg_header, expectedCount, items.size()));
                if (!missingIds.isEmpty()) {
                    sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_missing_slots, String.valueOf(missingIds)));
                }
                if (!duplicateIds.isEmpty()) {
                    sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_duplicate_slots, String.valueOf(duplicateIds)));
                }
                if (!outOfRangeIds.isEmpty()) {
                    sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_out_of_range_slots, String.valueOf(outOfRangeIds)));
                }
                if (orderViolated) {
                    sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_order_violated));
                }
                if (hasUnclosedTruncation) {
                    sb.append(ctx.getString(io.github.lecret4.zreader.R.string.trans_err_xml_unclosed_tag));
                }
            } else {
                sb.append("AI batch mismatch: expected=").append(expectedCount)
                  .append(", actual=").append(items.size());
                if (!missingIds.isEmpty()) {
                    sb.append("; missing=").append(missingIds);
                }
                if (!duplicateIds.isEmpty()) {
                    sb.append("; duplicate=").append(duplicateIds);
                }
                if (!outOfRangeIds.isEmpty()) {
                    sb.append("; outOfRange=").append(outOfRangeIds);
                }
                if (orderViolated) {
                    sb.append("; orderViolated");
                }
                if (hasUnclosedTruncation) {
                    sb.append("; unclosedTag");
                }
            }
            return sb.toString();
        }
    }

    /**
     * 将待翻译文本列表打包为无属性标点的编号 XML 槽位文本（{@code <item0>...</item0>}）
     *
     * @param items 待翻译文本列表
     * @return 格式化后的 XML 文本
     */
    @NonNull
    public static String buildPrompt(@NonNull List<String> items) {
        if (items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            String text = items.get(i);
            sb.append("<item").append(i).append(">")
              .append(text != null ? text : "")
              .append("</item").append(i).append(">\n");
        }
        return sb.toString().trim();
    }

    /**
     * 严格解析模型返回的复合文本；若不完整或存在结构异常，抛出携带详细诊断信息的 {@link SlotMismatchException}。
     */
    @NonNull
    public static List<String> parseResponse(@Nullable String response, int expectedCount) throws SlotMismatchException {
        if (expectedCount <= 0) {
            return Collections.emptyList();
        }
        return parseWithAudit(response, expectedCount).toOrderedListOrThrow();
    }

    /**
     * 执行带结构审计的单遍扫描解析，供聚合容错层判断“安全局部补孔”或“二分拆半降级”。
     */
    @NonNull
    public static ParseResult parseWithAudit(@Nullable String response, int expectedCount) {
        if (expectedCount <= 0) {
            return new ParseResult(
                    0, "", Collections.emptyMap(), Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList(),
                    false, false, new int[0], new int[0], new boolean[0]
            );
        }

        String safeResponse = response != null ? response : "";
        int[] openStart = new int[expectedCount];
        int[] closeEnd = new int[expectedCount];
        Arrays.fill(openStart, -1);
        Arrays.fill(closeEnd, -1);
        boolean[] explicitlyClosed = new boolean[expectedCount];
        boolean[] seenTag = new boolean[expectedCount];

        Map<Integer, String> items = new HashMap<>();
        List<Integer> duplicateIds = new ArrayList<>();
        List<Integer> outOfRangeIds = new ArrayList<>();
        boolean orderViolated = false;
        boolean hasUnclosedTruncation = false;

        if (!safeResponse.trim().isEmpty()) {
            ParsedTag tag = new ParsedTag();
            int len = safeResponse.length();
            int currentId = -1;
            int contentStart = -1;
            int lastInRangeId = -1;
            int i = 0;

            while (i < len) {
                if (isLeftAngle(safeResponse.charAt(i)) && parseTagAt(safeResponse, i, len, tag)) {
                    if (tag.kind == TAG_OPEN) {
                        if (currentId != -1) {
                            // 上一条缺少闭合标签，以当前起始标签作为边界截断收尾，避免跨条目吞并
                            if (currentId >= 0 && currentId < expectedCount) {
                                items.put(currentId, trimRange(safeResponse, contentStart, tag.start));
                                hasUnclosedTruncation = true;
                            }
                        }
                        if (tag.id < 0 || tag.id >= expectedCount) {
                            outOfRangeIds.add(tag.id);
                        } else {
                            if (seenTag[tag.id]) {
                                duplicateIds.add(tag.id);
                            }
                            seenTag[tag.id] = true;
                            if (tag.id <= lastInRangeId) {
                                orderViolated = true;
                            }
                            lastInRangeId = tag.id;
                            openStart[tag.id] = tag.start;
                        }
                        currentId = tag.id;
                        contentStart = tag.end;
                    } else if (tag.kind == TAG_CLOSE) {
                        if (currentId != -1) {
                            if (currentId >= 0 && currentId < expectedCount) {
                                items.put(currentId, trimRange(safeResponse, contentStart, tag.start));
                                explicitlyClosed[currentId] = true;
                                closeEnd[currentId] = tag.end;
                            }
                            currentId = -1;
                            contentStart = -1;
                        }
                    } else if (tag.kind == TAG_SELF_CLOSE) {
                        if (currentId != -1) {
                            if (currentId >= 0 && currentId < expectedCount) {
                                items.put(currentId, trimRange(safeResponse, contentStart, tag.start));
                                hasUnclosedTruncation = true;
                            }
                            currentId = -1;
                            contentStart = -1;
                        }
                        if (tag.id < 0 || tag.id >= expectedCount) {
                            outOfRangeIds.add(tag.id);
                        } else {
                            if (seenTag[tag.id]) {
                                duplicateIds.add(tag.id);
                            }
                            seenTag[tag.id] = true;
                            if (tag.id <= lastInRangeId) {
                                orderViolated = true;
                            }
                            lastInRangeId = tag.id;
                            openStart[tag.id] = tag.start;
                            closeEnd[tag.id] = tag.end;
                            explicitlyClosed[tag.id] = true;
                            if (!items.containsKey(tag.id)) {
                                items.put(tag.id, "");
                            }
                        }
                    }
                    i = tag.end;
                    continue;
                }
                i++;
            }

            if (currentId != -1 && currentId >= 0 && currentId < expectedCount) {
                items.put(currentId, trimRange(safeResponse, contentStart, len));
                hasUnclosedTruncation = true;
            }
        }

        List<Integer> missingIds = new ArrayList<>();
        for (int idx = 0; idx < expectedCount; idx++) {
            if (!items.containsKey(idx)) {
                missingIds.add(idx);
            }
        }

        return new ParseResult(
                expectedCount,
                safeResponse,
                items,
                missingIds,
                duplicateIds,
                outOfRangeIds,
                orderViolated,
                hasUnclosedTruncation,
                openStart,
                closeEnd,
                explicitlyClosed
        );
    }

    private static boolean parseTagAt(@NonNull String s, int ltPos, int len, @NonNull ParsedTag out) {
        int p = skipTagSpaces(s, ltPos + 1, len);
        if (p >= len) {
            return false;
        }

        // 闭合标签: </item0>、</item>、</ item 0 > 等变体
        if (isSlash(s.charAt(p))) {
            p = skipTagSpaces(s, p + 1, len);
            int afterItem = matchWordIgnoreCase(s, p, len, "item");
            if (afterItem < 0) {
                return false;
            }
            p = afterItem;
            p = skipCloseTagOptionalSuffix(s, p, len);
            if (p < 0 || p >= len || !isRightAngle(s.charAt(p))) {
                return false;
            }
            out.kind = TAG_CLOSE;
            out.id = -1;
            out.start = ltPos;
            out.end = p + 1;
            return true;
        }

        // 起始标签 / 自闭合标签: <item0>、<item 0>、<item_0>、<item:0>、<item id="0">、<item id:0>、<item0/> 等
        int afterItem = matchWordIgnoreCase(s, p, len, "item");
        if (afterItem < 0) {
            return false;
        }
        p = afterItem;

        boolean hadSeparator = false;
        int afterSpaces = skipTagSpaces(s, p, len);
        if (afterSpaces > p) {
            hadSeparator = true;
            p = afterSpaces;
        }
        if (p < len && isNameSeparator(s.charAt(p))) {
            hadSeparator = true;
            p = skipTagSpaces(s, p + 1, len);
        }

        // 容错：若模型沿用习惯输出了 id 属性形式（如 <item id="0"> 或 <item id:0>）
        if (hadSeparator) {
            int afterId = matchWordIgnoreCase(s, p, len, "id");
            if (afterId >= 0) {
                int nextPos = skipTagSpaces(s, afterId, len);
                boolean validAfterId = (nextPos > afterId);
                if (nextPos < len && (isNameSeparator(s.charAt(nextPos)) || isQuote(s.charAt(nextPos)) || digitValue(s.charAt(nextPos)) >= 0)) {
                    validAfterId = true;
                }
                if (!validAfterId) {
                    return false;
                }
                p = nextPos;
                if (p < len && isNameSeparator(s.charAt(p))) {
                    p = skipTagSpaces(s, p + 1, len);
                }
            }
        }

        if (p < len && isQuote(s.charAt(p))) {
            p++;
        }
        p = skipTagSpaces(s, p, len);

        int digitStart = p;
        long idVal = 0;
        while (p < len) {
            char ch = s.charAt(p);
            if (isZeroWidthChar(ch)) {
                p++;
                continue;
            }
            int digit = digitValue(ch);
            if (digit < 0) {
                break;
            }
            if (idVal <= Integer.MAX_VALUE) {
                idVal = idVal * 10L + digit;
            }
            p++;
        }
        if (p == digitStart || idVal > Integer.MAX_VALUE) {
            return false;
        }

        p = skipTagSpaces(s, p, len);
        if (p < len && isQuote(s.charAt(p))) {
            p++;
        }
        p = skipTagSpaces(s, p, len);

        if (p < len && isSlash(s.charAt(p))) {
            p = skipTagSpaces(s, p + 1, len);
            if (p >= len || !isRightAngle(s.charAt(p))) {
                return false;
            }
            out.kind = TAG_SELF_CLOSE;
            out.id = (int) idVal;
            out.start = ltPos;
            out.end = p + 1;
            return true;
        }

        if (p >= len || !isRightAngle(s.charAt(p))) {
            return false;
        }
        out.kind = TAG_OPEN;
        out.id = (int) idVal;
        out.start = ltPos;
        out.end = p + 1;
        return true;
    }

    /**
     * 跳过闭合标签名称后可能附带的可选编号或属性尾巴（如 0、 0、 id="0"），直到右尖括号前。
     * 若紧随不合法字母（如 &lt;/items&gt;），返回 -1。
     */
    private static int skipCloseTagOptionalSuffix(@NonNull String s, int p, int len) {
        int afterSpaces = skipTagSpaces(s, p, len);
        boolean hadSeparator = (afterSpaces > p);
        p = afterSpaces;
        if (p < len && isRightAngle(s.charAt(p))) {
            return p;
        }
        if (p < len && isNameSeparator(s.charAt(p))) {
            hadSeparator = true;
            p = skipTagSpaces(s, p + 1, len);
        }
        if (hadSeparator) {
            int afterId = matchWordIgnoreCase(s, p, len, "id");
            if (afterId >= 0) {
                p = skipTagSpaces(s, afterId, len);
                if (p < len && isNameSeparator(s.charAt(p))) {
                    p = skipTagSpaces(s, p + 1, len);
                }
            }
        }
        if (p < len && isQuote(s.charAt(p))) {
            p++;
            p = skipTagSpaces(s, p, len);
        }
        boolean consumedDigit = false;
        while (p < len) {
            char ch = s.charAt(p);
            if (isZeroWidthChar(ch)) {
                p++;
                continue;
            }
            if (digitValue(ch) >= 0) {
                consumedDigit = true;
                p++;
            } else {
                break;
            }
        }
        if (!consumedDigit) {
            return -1;
        }
        p = skipTagSpaces(s, p, len);
        if (p < len && isQuote(s.charAt(p))) {
            p++;
        }
        return skipTagSpaces(s, p, len);
    }

    private static boolean containsNonBlankContent(@NonNull String s, int start, int end) {
        int safeStart = Math.max(0, start);
        int safeEnd = Math.min(s.length(), end);
        for (int i = safeStart; i < safeEnd; i++) {
            char c = s.charAt(i);
            if (!isTagSpacesChar(c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsItemTagResidue(@NonNull String s, int start, int end) {
        int safeStart = Math.max(0, start);
        int safeEnd = Math.min(s.length(), end);
        for (int i = safeStart; i < safeEnd; i++) {
            if (!isLeftAngle(s.charAt(i))) {
                continue;
            }
            int p = skipTagSpaces(s, i + 1, safeEnd);
            if (p < safeEnd && isSlash(s.charAt(p))) {
                p = skipTagSpaces(s, p + 1, safeEnd);
            }
            if (matchWordIgnoreCase(s, p, safeEnd, "item") >= 0) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String trimRange(@NonNull String s, int start, int end) {
        int left = start;
        int right = end;
        while (left < right && s.charAt(left) <= ' ') {
            left++;
        }
        while (right > left && s.charAt(right - 1) <= ' ') {
            right--;
        }
        return left >= right ? "" : s.substring(left, right);
    }

    private static int skipTagSpaces(@NonNull String s, int pos, int len) {
        while (pos < len && isTagSpacesChar(s.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    /**
     * 匹配 ASCII 关键词（忽略大小写），并自动忽略字母中间可能误混入的零宽不可见字符。
     *
     * @return 匹配成功时返回词尾后的下一个索引，失败返回 -1
     */
    private static int matchWordIgnoreCase(@NonNull String s, int pos, int len, @NonNull String asciiLowerWord) {
        int p = pos;
        int matched = 0;
        int wordLen = asciiLowerWord.length();
        while (p < len && matched < wordLen) {
            char c = s.charAt(p);
            if (isZeroWidthChar(c)) {
                p++;
                continue;
            }
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + 32);
            }
            if (c != asciiLowerWord.charAt(matched)) {
                return -1;
            }
            matched++;
            p++;
        }
        return matched == wordLen ? p : -1;
    }

    private static boolean isTagSpacesChar(char c) {
        return Character.isWhitespace(c)
                || c == '\u00A0'
                || c == '\u2007'
                || c == '\u202F'
                || isZeroWidthChar(c);
    }

    private static boolean isZeroWidthChar(char c) {
        return c == '\u200B'
                || c == '\u200C'
                || c == '\u200D'
                || c == '\u200E'
                || c == '\u200F'
                || c == '\u2060'
                || c == '\uFEFF'
                || c == '\u00AD';
    }

    private static boolean isNameSeparator(char c) {
        return c == '_' || c == '-' || c == ':' || c == '：' || c == '=' || c == '＝';
    }

    private static boolean isLeftAngle(char c) {
        return c == '<' || c == '＜';
    }

    private static boolean isRightAngle(char c) {
        return c == '>' || c == '＞';
    }

    private static boolean isSlash(char c) {
        return c == '/' || c == '／';
    }

    private static boolean isQuote(char c) {
        return c == '"' || c == '\''
                || c == '“' || c == '”'
                || c == '‘' || c == '’'
                || c == '＂' || c == '＇';
    }

    private static int digitValue(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= '０' && c <= '９') {
            return c - '０';
        }
        return -1;
    }

    @androidx.annotation.StringRes
    public static final int DEFAULT_SYSTEM_PROMPT_EXTENSION_RES = io.github.lecret4.zreader.R.string.prompt_default_batch_append;

    /**
     * 系统提示词扩展指令，告知模型遵守 XML 槽位协议
     */
    @NonNull
    public static String getSystemPromptExtension(@Nullable android.content.Context context) {
        android.content.Context ctx = (context != null)
                ? context
                : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(DEFAULT_SYSTEM_PROMPT_EXTENSION_RES) : "";
    }
}
