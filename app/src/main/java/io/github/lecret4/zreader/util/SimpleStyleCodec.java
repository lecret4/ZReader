package io.github.lecret4.zreader.util;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 翻译与渲染简单样式编解码器 (SimpleStyleCodec)
 * <p>
 * 全 App 内部统一使用且仅使用四种单字符小写 HTML 标签表达简单富文本样式：
 * <ul>
 *     <li>{@code <i>...</i>} - 斜体 (key: "italic")</li>
 *     <li>{@code <b>...</b>} - 加粗 (key: "bold")</li>
 *     <li>{@code <u>...</u>} - 下划线 (key: "underline")</li>
 *     <li>{@code <s>...</s>} - 删除线 (key: "strikethrough")</li>
 * </ul>
 * 本工具类以无正则的单遍快速扫描实现规范化、按设置掩码过滤、整段外层样式剥离/恢复以及 Spanned 渲染转换，
 * 避免性能损耗并保留普通字符（如数学符号 {@code <}、换行符 {@code \n}）。
 */
public final class SimpleStyleCodec {

    public static final int STYLE_NONE = 0;
    public static final int STYLE_ITALIC = 1;
    public static final int STYLE_BOLD = 1 << 1;
    public static final int STYLE_UNDERLINE = 1 << 2;
    public static final int STYLE_STRIKETHROUGH = 1 << 3;
    public static final int ALL_STYLE_MASK = STYLE_ITALIC | STYLE_BOLD | STYLE_UNDERLINE | STYLE_STRIKETHROUGH;

    private static final int IDX_ITALIC = 0;
    private static final int IDX_BOLD = 1;
    private static final int IDX_UNDERLINE = 2;
    private static final int IDX_STRIKETHROUGH = 3;
    private static final int TAG_COUNT = 4;

    private static final char[] TAG_CHARS = {'i', 'b', 'u', 's'};
    private static final int[] TAG_BITS = {STYLE_ITALIC, STYLE_BOLD, STYLE_UNDERLINE, STYLE_STRIKETHROUGH};

    private static final Map<String, String> NAMED_ENTITIES = new HashMap<>();
    static {
        NAMED_ENTITIES.put("quot", "\"");
        NAMED_ENTITIES.put("amp", "&");
        NAMED_ENTITIES.put("apos", "'");
        NAMED_ENTITIES.put("lt", "<");
        NAMED_ENTITIES.put("gt", ">");
        NAMED_ENTITIES.put("nbsp", " ");
        NAMED_ENTITIES.put("ensp", " ");
        NAMED_ENTITIES.put("emsp", " ");
        NAMED_ENTITIES.put("thinsp", " ");
        NAMED_ENTITIES.put("mdash", "—");
        NAMED_ENTITIES.put("ndash", "–");
        NAMED_ENTITIES.put("hellip", "…");
        NAMED_ENTITIES.put("lsquo", "‘");
        NAMED_ENTITIES.put("rsquo", "’");
        NAMED_ENTITIES.put("ldquo", "“");
        NAMED_ENTITIES.put("rdquo", "”");
        NAMED_ENTITIES.put("sbquo", "‚");
        NAMED_ENTITIES.put("bdquo", "„");
        NAMED_ENTITIES.put("laquo", "«");
        NAMED_ENTITIES.put("raquo", "»");
        NAMED_ENTITIES.put("bull", "•");
        NAMED_ENTITIES.put("middot", "·");
        NAMED_ENTITIES.put("copy", "©");
        NAMED_ENTITIES.put("reg", "®");
        NAMED_ENTITIES.put("trade", "™");
        NAMED_ENTITIES.put("deg", "°");
        NAMED_ENTITIES.put("plusmn", "±");
        NAMED_ENTITIES.put("times", "×");
        NAMED_ENTITIES.put("divide", "÷");
    }

    private SimpleStyleCodec() {
    }

    @NonNull
    public static String openTagByIndex(int idx) {
        return "<" + TAG_CHARS[idx] + ">";
    }

    @NonNull
    public static String closeTagByIndex(int idx) {
        return "</" + TAG_CHARS[idx] + ">";
    }

    /**
     * 整段样式剥离结果
     */
    public static final class WholeStyleExtraction {
        @NonNull
        public final String strippedText;
        public final int wholeStyleMask;

        public WholeStyleExtraction(@NonNull String strippedText, int wholeStyleMask) {
            this.strippedText = strippedText;
            this.wholeStyleMask = wholeStyleMask;
        }
    }

    /**
     * 纯 JVM 可测试的样式区间描述
     */
    public static final class StyleSpanRange {
        public final int start;
        public final int end;
        public final int styleBit;

        public StyleSpanRange(int start, int end, int styleBit) {
            this.start = start;
            this.end = end;
            this.styleBit = styleBit;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof StyleSpanRange)) return false;
            StyleSpanRange that = (StyleSpanRange) o;
            return start == that.start && end == that.end && styleBit == that.styleBit;
        }

        @Override
        public int hashCode() {
            int result = start;
            result = 31 * result + end;
            result = 31 * result + styleBit;
            return result;
        }

        @NonNull
        @Override
        public String toString() {
            return "StyleSpanRange{" + start + ".." + end + ", bit=" + styleBit + '}';
        }
    }

    /**
     * 按文本行拆分的分段结构（供作品卡片简介、系列简介与说明等按段落/行拆分为独立 SLOT）
     */
    public static final class SegmentedLines implements Serializable {
        @NonNull
        public final List<String> lines;
        @NonNull
        public final List<String> separators;

        public SegmentedLines(@NonNull List<String> lines, @NonNull List<String> separators) {
            this.lines = Collections.unmodifiableList(new ArrayList<>(lines));
            this.separators = Collections.unmodifiableList(new ArrayList<>(separators));
        }

        public boolean isEmpty() {
            return lines.isEmpty();
        }
    }

    /**
     * 将多段落/多行文本拆分为逐行列表与对应原始分隔符（{@code "\n"} 或 {@code "\n\n"}）。
     */
    @NonNull
    public static SegmentedLines splitLinesForSlots(@Nullable String text) {
        if (text == null || "\0".equals(text) || isVisiblyBlank(text)) {
            return new SegmentedLines(Collections.emptyList(), Collections.emptyList());
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] rawLines = normalized.split("\n", -1);
        List<String> lines = new ArrayList<>();
        List<String> separators = new ArrayList<>();
        boolean hadEmptyGap = false;

        for (String rawLine : rawLines) {
            String trimmed = trimUnicodeWhitespace(rawLine);
            if (isVisiblyBlank(trimmed)) {
                hadEmptyGap = true;
            } else {
                if (!lines.isEmpty()) {
                    separators.add(hadEmptyGap ? "\n\n" : "\n");
                }
                lines.add(trimmed);
                hadEmptyGap = false;
            }
        }
        return new SegmentedLines(lines, separators);
    }

    /**
     * 按原始分隔符重建多行文本（过滤为 null 或 SKIPPED 的条目时保持相邻有效间隔正确）。
     */
    @Nullable
    public static String joinLinesWithSeparators(@NonNull List<String> lines, @NonNull List<String> separators) {
        if (lines.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isEmpty() || "\0".equals(line)) {
                continue;
            }
            if (sb.length() > 0) {
                String sep = (i - 1 >= 0 && i - 1 < separators.size()) ? separators.get(i - 1) : "\n\n";
                sb.append(sep);
            }
            sb.append(line);
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    // =========================================================================
    // 设置项读取与掩码映射
    // =========================================================================

    public static int keysToMask(@Nullable Collection<?> keys) {
        if (keys == null || keys.isEmpty()) {
            return STYLE_NONE;
        }
        int mask = STYLE_NONE;
        for (Object item : keys) {
            if (item == null) continue;
            String key = item.toString();
            if ("italic".equals(key)) {
                mask |= STYLE_ITALIC;
            } else if ("bold".equals(key)) {
                mask |= STYLE_BOLD;
            } else if ("underline".equals(key)) {
                mask |= STYLE_UNDERLINE;
            } else if ("strikethrough".equals(key)) {
                mask |= STYLE_STRIKETHROUGH;
            }
        }
        return mask;
    }

    public static int resolveRetainedMask(@Nullable SettingManager settings,
                                          @NonNull SettingKey key,
                                          @Nullable SettingContext settingCtx) {
        if (settings == null) {
            return ALL_STYLE_MASK;
        }
        List<?> selected = settings.get(key, List.class, settingCtx);
        if (selected == null) {
            Object defVal = SettingDefinitions.getByKey(key) != null
                    ? SettingDefinitions.getByKey(key).getDefaultValue()
                    : null;
            if (defVal instanceof Collection<?>) {
                return keysToMask((Collection<?>) defVal);
            }
            return ALL_STYLE_MASK;
        }
        return keysToMask(selected);
    }

    public static int resolveReaderRetainedMask(@Nullable SettingManager settings,
                                                @Nullable SettingContext settingCtx) {
        return resolveRetainedMask(settings, SettingKey.AO3_BODY_RETAIN_STYLES, settingCtx);
    }

    public static int resolveCardSummaryRetainedMask(@Nullable SettingManager settings) {
        return resolveRetainedMask(settings, SettingKey.AO3_CARD_SUMMARY_RETAIN_STYLES, SettingContext.global());
    }

    public static int resolveSeriesDescRetainedMask(@Nullable SettingManager settings) {
        return resolveRetainedMask(settings, SettingKey.AO3_SERIES_DESC_RETAIN_STYLES, SettingContext.global());
    }

    /**
     * 将 HTML 标签名（如 em/strong/strike/del）映射到 4 种规范标签位；不支持则返回 0。
     */
    public static int htmlTagToBit(@Nullable String tagName) {
        if (tagName == null || tagName.isEmpty()) {
            return STYLE_NONE;
        }
        String lower = tagName.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "i":
            case "em":
                return STYLE_ITALIC;
            case "b":
            case "strong":
                return STYLE_BOLD;
            case "u":
                return STYLE_UNDERLINE;
            case "s":
            case "strike":
            case "del":
                return STYLE_STRIKETHROUGH;
            default:
                return STYLE_NONE;
        }
    }

    public static int bitToIndex(int bit) {
        switch (bit) {
            case STYLE_ITALIC:
                return IDX_ITALIC;
            case STYLE_BOLD:
                return IDX_BOLD;
            case STYLE_UNDERLINE:
                return IDX_UNDERLINE;
            case STYLE_STRIKETHROUGH:
                return IDX_STRIKETHROUGH;
            default:
                return -1;
        }
    }

    /**
     * 若字符是单字符风格字面（'i','b','u','s'）则返回下标 0..3，否则 -1。
     */
    private static int canonicalCharToIndex(char ch) {
        switch (ch) {
            case 'i':
                return IDX_ITALIC;
            case 'b':
                return IDX_BOLD;
            case 'u':
                return IDX_UNDERLINE;
            case 's':
                return IDX_STRIKETHROUGH;
            default:
                return -1;
        }
    }

    /**
     * 若位置 i 处恰好是一个规范开标签 {@code <i>/<b>/<u>/<s>}，返回标签下标 0..3，否则 -1。
     */
    private static int matchCanonicalOpenTag(@NonNull String s, int i, int len) {
        if (i + 2 >= len || s.charAt(i) != '<' || s.charAt(i + 2) != '>') {
            return -1;
        }
        return canonicalCharToIndex(s.charAt(i + 1));
    }

    /**
     * 若位置 i 处恰好是一个规范闭标签 {@code </i>/</b>/</u>/</s>}，返回标签下标 0..3，否则 -1。
     */
    private static int matchCanonicalCloseTag(@NonNull String s, int i, int len) {
        if (i + 3 >= len || s.charAt(i) != '<' || s.charAt(i + 1) != '/' || s.charAt(i + 3) != '>') {
            return -1;
        }
        return canonicalCharToIndex(s.charAt(i + 2));
    }

    // =========================================================================
    // HTML 清洗与规范化 (任意原始 HTML -> 规范单字符标签文本 原文A)
    // =========================================================================

    /**
     * 将单段 HTML 片段清洗规范化为仅包含 {@code <i>/<b>/<u>/<s>} 的标准字符串。
     * 其他标签及其属性全部剥除（保留内部文本），{@code <br>} 转为 {@code \n}，
     * HTML 实体解码为纯字符，同时消除空标签与重复嵌套。
     */
    @NonNull
    public static String normalizeHtmlFragment(@Nullable String rawHtml) {
        if (rawHtml == null || rawHtml.isEmpty()) {
            return "";
        }
        if (rawHtml.indexOf('<') < 0 && rawHtml.indexOf('&') < 0) {
            return rawHtml;
        }

        int len = rawHtml.length();
        StringBuilder out = new StringBuilder(len);
        int[] depth = new int[TAG_COUNT];
        // 保存每次实际输出开标签后（用于按相反顺序合法闭合与空标签折叠）的标签索引栈
        int[] emittedStack = new int[32];
        int emittedStackSize = 0;

        int i = 0;
        while (i < len) {
            char c = rawHtml.charAt(i);
            if (c == '<') {
                // 处理 HTML 注释 <!-- ... -->
                if (i + 3 < len && rawHtml.charAt(i + 1) == '!' && rawHtml.charAt(i + 2) == '-' && rawHtml.charAt(i + 3) == '-') {
                    int endComment = rawHtml.indexOf("-->", i + 4);
                    i = (endComment >= 0) ? (endComment + 3) : len;
                    continue;
                }
                // 识别合法起始字符：<tag 或 </tag 或 <!DOCTYPE
                if (i + 1 < len) {
                    char next = rawHtml.charAt(i + 1);
                    boolean isClose = (next == '/');
                    int nameStart = isClose ? (i + 2) : (i + 1);
                    if (nameStart < len && (isAsciiLetter(rawHtml.charAt(nameStart)) || (!isClose && next == '!'))) {
                        int gt = rawHtml.indexOf('>', i + 1);
                        if (gt > i + 1) {
                            int nameEnd = nameStart;
                            while (nameEnd < gt) {
                                char nc = rawHtml.charAt(nameEnd);
                                if (nc == ' ' || nc == '\t' || nc == '\n' || nc == '\r' || nc == '/') {
                                    break;
                                }
                                nameEnd++;
                            }
                            String tagName = rawHtml.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
                            if (!isClose && "br".equals(tagName)) {
                                out.append('\n');
                                i = gt + 1;
                                continue;
                            }
                            int bit = htmlTagToBit(tagName);
                            int idx = bitToIndex(bit);
                            if (idx >= 0) {
                                if (!isClose) {
                                    depth[idx]++;
                                    if (depth[idx] == 1) {
                                        if (emittedStackSize < emittedStack.length) {
                                            emittedStack[emittedStackSize++] = idx;
                                            out.append('<').append(TAG_CHARS[idx]).append('>');
                                        } else {
                                            depth[idx]--;
                                        }
                                    }
                                } else if (depth[idx] > 0) {
                                    depth[idx]--;
                                    if (depth[idx] == 0) {
                                        emittedStackSize = closeEmittedTagCleanly(out, emittedStack, emittedStackSize, idx);
                                    }
                                }
                            }
                            // 其余 HTML 标签静默剥离，仅消费标签头/尾
                            i = gt + 1;
                            continue;
                        }
                    }
                }
                out.append('<');
                i++;
            } else if (c == '&') {
                int consumed = appendDecodedEntity(rawHtml, i, len, out);
                i += consumed;
            } else {
                out.append(c);
                i++;
            }
        }

        // 自动闭合末尾尚未关闭的栈中标签
        while (emittedStackSize > 0) {
            int topIdx = emittedStack[--emittedStackSize];
            removeTrailingEmptyOpenOrClose(out, topIdx);
        }
        return out.toString();
    }

    /**
     * 将按 {@code \n} 分割的多行规范标签文本执行 Unicode 空白清理、空行压缩（双换行分段落 / 单换行软换行），
     * 并确保跨 {@code \n} 延续的样式标签（如 {@code <i>Line 1\nLine 2</i>}）在每一行独立闭合与重开，
     * 使得后续按段落或按行切分翻译时每段都具备自包含的合法成对标签。
     */
    @NonNull
    public static String normalizeParagraphLines(@Nullable String rawWithNewlines) {
        if (rawWithNewlines == null || rawWithNewlines.isEmpty()) {
            return "";
        }
        String[] lines = rawWithNewlines.split("\n", -1);
        StringBuilder result = new StringBuilder(rawWithNewlines.length());
        int emptyLineCount = 0;
        int[] openStack = new int[32];
        int stackSize = 0;

        for (String line : lines) {
            String trimmed = trimUnicodeWhitespace(line);
            if (isVisiblyBlank(trimmed)) {
                emptyLineCount++;
                // 即便当前行实质为空，也需同步更新跨行开闭标签栈（如 <i><br>next</i>）
                stackSize = advanceTagStack(trimmed, openStack, stackSize);
                continue;
            }

            if (result.length() > 0) {
                result.append(emptyLineCount > 0 ? "\n\n" : "\n");
            }

            StringBuilder balancedLine = new StringBuilder(trimmed.length() + stackSize * 7);
            for (int k = 0; k < stackSize; k++) {
                balancedLine.append('<').append(TAG_CHARS[openStack[k]]).append('>');
            }

            // 将 line 内容复制并清理空标签，同时推进 openStack
            int i = 0;
            int len = trimmed.length();
            while (i < len) {
                if (trimmed.charAt(i) == '<') {
                    int openIdx = matchCanonicalOpenTag(trimmed, i, len);
                    if (openIdx >= 0) {
                        if (!containsTagInStack(openStack, stackSize, openIdx) && stackSize < openStack.length) {
                            openStack[stackSize++] = openIdx;
                            balancedLine.append('<').append(TAG_CHARS[openIdx]).append('>');
                        }
                        i += 3;
                        continue;
                    }
                    int closeIdx = matchCanonicalCloseTag(trimmed, i, len);
                    if (closeIdx >= 0) {
                        if (containsTagInStack(openStack, stackSize, closeIdx)) {
                            stackSize = closeEmittedTagCleanly(balancedLine, openStack, stackSize, closeIdx);
                        }
                        i += 4;
                        continue;
                    }
                }
                balancedLine.append(trimmed.charAt(i));
                i++;
            }

            // 行末为所有仍未闭合的延续标签补全闭标签，下一行开头仍从 openStack 自动重开
            for (int k = stackSize - 1; k >= 0; k--) {
                removeTrailingEmptyOpenOrClose(balancedLine, openStack[k]);
            }

            String finalLine = trimEdgesAroundTags(balancedLine.toString());
            if (!isVisiblyBlank(finalLine)) {
                result.append(finalLine);
                emptyLineCount = 0;
            } else {
                // 若剔除空标签后变成空行（如仅包含 "<i>"），回滚刚才追加的分隔符
                int sepLen = (result.length() > 0 && result.charAt(result.length() - 1) == '\n')
                        ? (result.length() >= 2 && result.charAt(result.length() - 2) == '\n' ? 2 : 1)
                        : 0;
                if (sepLen > 0) {
                    result.setLength(result.length() - sepLen);
                }
                emptyLineCount++;
            }
        }
        return result.toString();
    }

    private static int advanceTagStack(@NonNull String s, @NonNull int[] openStack, int stackSize) {
        int len = s.length();
        for (int i = 0; i < len; ) {
            if (s.charAt(i) == '<') {
                int openIdx = matchCanonicalOpenTag(s, i, len);
                if (openIdx >= 0) {
                    if (!containsTagInStack(openStack, stackSize, openIdx) && stackSize < openStack.length) {
                        openStack[stackSize++] = openIdx;
                    }
                    i += 3;
                    continue;
                }
                int closeIdx = matchCanonicalCloseTag(s, i, len);
                if (closeIdx >= 0) {
                    for (int k = stackSize - 1; k >= 0; k--) {
                        if (openStack[k] == closeIdx) {
                            System.arraycopy(openStack, k + 1, openStack, k, stackSize - 1 - k);
                            stackSize--;
                            break;
                        }
                    }
                    i += 4;
                    continue;
                }
            }
            i++;
        }
        return stackSize;
    }

    private static boolean containsTagInStack(@NonNull int[] stack, int size, int tagIdx) {
        for (int i = 0; i < size; i++) {
            if (stack[i] == tagIdx) return true;
        }
        return false;
    }

    @NonNull
    public static String trimUnicodeWhitespace(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        int start = 0;
        int end = s.length();
        while (start < end && isUnicodeBlankChar(s.charAt(start))) {
            start++;
        }
        while (end > start && isUnicodeBlankChar(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(start, end);
    }

    /**
     * 清理行首开标签之后与行末闭标签之前的纯空白（例如 {@code <i> hello </i>} -> {@code <i>hello</i>}）。
     */
    @NonNull
    private static String trimEdgesAroundTags(@NonNull String s) {
        if (s.isEmpty()) return "";
        int len = s.length();
        int prefixEnd = 0;
        while (prefixEnd < len) {
            if (isUnicodeBlankChar(s.charAt(prefixEnd))) {
                prefixEnd++;
            } else if (matchCanonicalOpenTag(s, prefixEnd, len) >= 0) {
                prefixEnd += 3;
            } else {
                break;
            }
        }
        int suffixStart = len;
        while (suffixStart > prefixEnd) {
            if (isUnicodeBlankChar(s.charAt(suffixStart - 1))) {
                suffixStart--;
            } else if (suffixStart - 4 >= prefixEnd && matchCanonicalCloseTag(s, suffixStart - 4, suffixStart) >= 0) {
                suffixStart -= 4;
            } else {
                break;
            }
        }
        StringBuilder out = new StringBuilder(len);
        for (int i = 0; i < prefixEnd; ) {
            if (matchCanonicalOpenTag(s, i, prefixEnd) >= 0) {
                out.append(s, i, i + 3);
                i += 3;
            } else {
                i++;
            }
        }
        out.append(s, prefixEnd, suffixStart);
        for (int i = suffixStart; i < len; ) {
            if (matchCanonicalCloseTag(s, i, len) >= 0) {
                out.append(s, i, i + 4);
                i += 4;
            } else {
                i++;
            }
        }
        return out.toString();
    }

    private static boolean isUnicodeBlankChar(char c) {
        return Character.isWhitespace(c) || c == '\u00A0' || c == '\u200B' || c == '\u3000';
    }

    /**
     * 闭合指定标签 idx；若遇到交叉嵌套则临时先闭合内层标签，并在目标标签外侧不重开（严格良构）；
     * 若开标签后紧跟即闭合且中间无内容（如 {@code <i></i>}），直接抹去开标签以消除空标签。
     */
    private static int closeEmittedTagCleanly(@NonNull StringBuilder out,
                                              @NonNull int[] emittedStack,
                                              int stackSize,
                                              int targetIdx) {
        int foundPos = -1;
        for (int k = stackSize - 1; k >= 0; k--) {
            if (emittedStack[k] == targetIdx) {
                foundPos = k;
                break;
            }
        }
        if (foundPos < 0) {
            return stackSize;
        }
        // 将 targetIdx 之上的标签临时闭合再重新在后面打开（处理 <b><i>hi</b></i> -> <b><i>hi</i></b><i></i> 等场景）
        int aboveCount = stackSize - 1 - foundPos;
        int[] reopen = null;
        if (aboveCount > 0) {
            reopen = new int[aboveCount];
            for (int k = stackSize - 1; k > foundPos; k--) {
                int aboveIdx = emittedStack[k];
                reopen[stackSize - 1 - k] = aboveIdx;
                removeTrailingEmptyOpenOrClose(out, aboveIdx);
            }
        }
        removeTrailingEmptyOpenOrClose(out, targetIdx);
        int newSize = foundPos;
        if (reopen != null) {
            for (int k = reopen.length - 1; k >= 0; k--) {
                int rIdx = reopen[k];
                emittedStack[newSize++] = rIdx;
                out.append('<').append(TAG_CHARS[rIdx]).append('>');
            }
        }
        return newSize;
    }

    private static void removeTrailingEmptyOpenOrClose(@NonNull StringBuilder out, int idx) {
        char ch = TAG_CHARS[idx];
        int len = out.length();
        if (len >= 3
                && out.charAt(len - 3) == '<'
                && out.charAt(len - 2) == ch
                && out.charAt(len - 1) == '>') {
            out.setLength(len - 3);
        } else {
            out.append("</").append(ch).append('>');
        }
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static int appendDecodedEntity(@NonNull String s, int ampPos, int len, @NonNull StringBuilder out) {
        int semi = -1;
        int searchLimit = Math.min(len, ampPos + 12);
        for (int j = ampPos + 1; j < searchLimit; j++) {
            char ch = s.charAt(j);
            if (ch == ';') {
                semi = j;
                break;
            }
            if (ch == '&' || ch == '<' || ch == ' ') {
                break;
            }
        }
        if (semi < 0) {
            out.append('&');
            return 1;
        }
        String entity = s.substring(ampPos + 1, semi);
        String named = NAMED_ENTITIES.get(entity);
        if (named != null) {
            out.append(named);
        } else if (entity.startsWith("#x") || entity.startsWith("#X")) {
            try {
                int code = Integer.parseInt(entity.substring(2), 16);
                if (code > 0 && code <= Character.MAX_VALUE) {
                    out.append((char) code);
                } else if (Character.isValidCodePoint(code)) {
                    out.appendCodePoint(code);
                } else {
                    out.append(s, ampPos, semi + 1);
                }
            } catch (NumberFormatException ignored) {
                out.append(s, ampPos, semi + 1);
            }
        } else if (entity.startsWith("#") && entity.length() > 1) {
            try {
                int code = Integer.parseInt(entity.substring(1), 10);
                if (code > 0 && code <= Character.MAX_VALUE) {
                    out.append((char) code);
                } else if (Character.isValidCodePoint(code)) {
                    out.appendCodePoint(code);
                } else {
                    out.append(s, ampPos, semi + 1);
                }
            } catch (NumberFormatException ignored) {
                out.append(s, ampPos, semi + 1);
            }
        } else {
            out.append(s, ampPos, semi + 1);
        }
        return semi - ampPos + 1;
    }

    // =========================================================================
    // 样式探测、过滤、剥除与可见性判断
    // =========================================================================

    /**
     * 快速判断是否包含任何规范单字符样式标签（{@code <i>/<b>/<u>/<s>} 或其闭标签）。
     */
    public static boolean hasAnyStyleTag(@Nullable String text) {
        if (text == null || text.isEmpty() || text.indexOf('<') < 0) {
            return false;
        }
        int len = text.length();
        for (int i = 0; i < len; i++) {
            if (text.charAt(i) != '<') continue;
            if (matchCanonicalOpenTag(text, i, len) >= 0 || matchCanonicalCloseTag(text, i, len) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * 将文本中不在 allowedMask 内的规范单字符标签剥离（保留文字与允许的标签以及普通 {@code <} 符号）。
     */
    @NonNull
    public static String filterAllowedStyles(@Nullable String text, int allowedMask) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if ((allowedMask & ALL_STYLE_MASK) == ALL_STYLE_MASK || text.indexOf('<') < 0) {
            return text;
        }
        int len = text.length();
        StringBuilder sb = null;
        int lastCopy = 0;
        for (int i = 0; i < len; ) {
            if (text.charAt(i) == '<') {
                int openIdx = matchCanonicalOpenTag(text, i, len);
                if (openIdx >= 0) {
                    if ((TAG_BITS[openIdx] & allowedMask) == 0) {
                        if (sb == null) sb = new StringBuilder(len);
                        sb.append(text, lastCopy, i);
                        i += 3;
                        lastCopy = i;
                        continue;
                    }
                    i += 3;
                    continue;
                }
                int closeIdx = matchCanonicalCloseTag(text, i, len);
                if (closeIdx >= 0) {
                    if ((TAG_BITS[closeIdx] & allowedMask) == 0) {
                        if (sb == null) sb = new StringBuilder(len);
                        sb.append(text, lastCopy, i);
                        i += 4;
                        lastCopy = i;
                        continue;
                    }
                    i += 4;
                    continue;
                }
            }
            i++;
        }
        if (sb == null) {
            return text;
        }
        if (lastCopy < len) {
            sb.append(text, lastCopy, len);
        }
        return sb.toString();
    }

    /**
     * 清空文本中的所有规范单字符样式标签（{@code <i>/<b>/<u>/<s>} 及其闭标签），保留纯文本与普通符号。
     */
    @NonNull
    public static String stripAllStyleTags(@Nullable String text) {
        return filterAllowedStyles(text, STYLE_NONE);
    }

    /**
     * 判断剥离样式标签后是否实质为空白文本（用于过滤空白段落或“无意义备注”判断）。
     */
    public static boolean isVisiblyBlank(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        if (text.indexOf('<') < 0) {
            return text.trim().isEmpty();
        }
        int len = text.length();
        for (int i = 0; i < len; ) {
            char c = text.charAt(i);
            if (c == '<') {
                if (matchCanonicalOpenTag(text, i, len) >= 0) {
                    i += 3;
                    continue;
                }
                if (matchCanonicalCloseTag(text, i, len) >= 0) {
                    i += 4;
                    continue;
                }
            }
            if (!Character.isWhitespace(c)) {
                return false;
            }
            i++;
        }
        return true;
    }

    // =========================================================================
    // 整段外层样式剥离与恢复 (用于翻译服务“偷懒工作”)
    // =========================================================================

    /**
     * 从段落文本中持续剥离覆盖整段内容的最外层单字符标签（如 {@code <i><b>整段</b></i>}），
     * 同时正确保留非整段包裹的内联标签（如 {@code <i>前</i> 中 <i>后</i>} 不会被误剥）。
     */
    @NonNull
    public static WholeStyleExtraction extractWholeParagraphStyles(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return new WholeStyleExtraction("", STYLE_NONE);
        }
        if (text.indexOf('<') < 0) {
            return new WholeStyleExtraction(text, STYLE_NONE);
        }

        String current = text;
        int wholeMask = STYLE_NONE;

        while (true) {
            int len = current.length();
            int start = 0;
            while (start < len && Character.isWhitespace(current.charAt(start))) {
                start++;
            }
            int end = len;
            while (end > start && Character.isWhitespace(current.charAt(end - 1))) {
                end--;
            }
            if (end - start < 7) { // 至少需要 "<x></x>" 7 字符
                break;
            }

            int openIdx = matchCanonicalOpenTag(current, start, end);
            int closeIdx = matchCanonicalCloseTag(current, end - 4, end);
            if (openIdx < 0 || openIdx != closeIdx) {
                break;
            }

            // 验证 start 处的 <x> 是否一路配对到 end - 4 处的 </x> 才闭合
            int innerStart = start + 3;
            int innerEnd = end - 4;
            if (!wrapsEntireRange(current, openIdx, innerStart, innerEnd)) {
                break;
            }

            // 提取剥掉当前外层标签后的文本（若首尾有空白，保留并收敛）
            String candidate = current.substring(0, start)
                    + current.substring(innerStart, innerEnd)
                    + current.substring(end);
            // 防止将 "<i></i>" 或仅剩空白的文本继续剥出整段掩码
            if (isVisiblyBlank(candidate)) {
                break;
            }
            wholeMask |= TAG_BITS[openIdx];
            current = candidate;
        }

        return new WholeStyleExtraction(current, wholeMask);
    }

    /**
     * 检查从 {@code innerStart} 到 {@code innerEnd} 之间，{@code targetIdx} 标签是否始终保持 depth >= 1（未提前闭合）。
     */
    private static boolean wrapsEntireRange(@NonNull String s, int targetIdx, int innerStart, int innerEnd) {
        int depth = 1;
        for (int i = innerStart; i < innerEnd; ) {
            if (s.charAt(i) == '<') {
                int openIdx = matchCanonicalOpenTag(s, i, innerEnd);
                if (openIdx >= 0) {
                    if (openIdx == targetIdx) {
                        depth++;
                    }
                    i += 3;
                    continue;
                }
                int closeIdx = matchCanonicalCloseTag(s, i, innerEnd);
                if (closeIdx >= 0) {
                    if (closeIdx == targetIdx) {
                        depth--;
                        if (depth == 0) {
                            // 说明外层标签在到达 innerEnd 之前已经提前闭合！
                            return false;
                        }
                    }
                    i += 4;
                    continue;
                }
            }
            i++;
        }
        return depth == 1;
    }

    /**
     * 将剥离出的整段样式掩码重新包裹回译文外侧（按固定确定性顺序 {@code <b><i><u><s>...</s></u></i></b>}）。
     * 若文本为空或为 SKIPPED 标记，直接原样返回。
     */
    @NonNull
    public static String wrapWholeStyles(@Nullable String text, int wholeStyleMask) {
        if (text == null || text.isEmpty() || "\0".equals(text)) {
            return text != null ? text : "";
        }
        int masked = wholeStyleMask & ALL_STYLE_MASK;
        if (masked == STYLE_NONE) {
            return text;
        }
        // 若传入译文已全空或仅空白，不包空标签
        if (isVisiblyBlank(text)) {
            return text;
        }
        StringBuilder prefix = new StringBuilder(12);
        StringBuilder suffix = new StringBuilder(16);
        int[] order = {IDX_BOLD, IDX_ITALIC, IDX_UNDERLINE, IDX_STRIKETHROUGH};
        for (int idx : order) {
            if ((masked & TAG_BITS[idx]) != 0) {
                prefix.append('<').append(TAG_CHARS[idx]).append('>');
            }
        }
        for (int j = order.length - 1; j >= 0; j--) {
            int idx = order[j];
            if ((masked & TAG_BITS[idx]) != 0) {
                suffix.append("</").append(TAG_CHARS[idx]).append('>');
            }
        }
        return prefix.toString() + text + suffix.toString();
    }

    // =========================================================================
    // AI 译文样式与冗余标签单遍纠错 (SimpleStyleCodec)
    // =========================================================================

    private static final int AI_TAG_SCAN_LIMIT = 96;

    private static final class ParsedXmlLikeTag {
        boolean isClose;
        boolean isSelfClose;
        int end;
        String tagName;
    }

    /**
     * 在单遍扫描中同时完成 AI 译文的两项本地纠错（不抛弃译文）：
     * <ol>
     *     <li><b>简单样式标签纠偏</b>：统计原文内联样式位掩码：
     *         <ul>
     *             <li>若原文仅使用 1 种样式（如 {@code <i>}），而译文出现其它样式标签（如 {@code <s>}、{@code <em>}），统一修正为原文对应的规范标签；</li>
     *             <li>若原文不含任何内联样式标签，则剥离译文中模型凭空捏造的样式标签；</li>
     *             <li>若原文混用 ≥ 2 种样式标签，保持保守不跨类型盲改（仅将同义/大写标签规范为已在原文出现的规范标签）。</li>
     *         </ul>
     *     </li>
     *     <li><b>AI 冗余/幻觉聚合标签清洗</b>：若原文中不存在非样式类 {@code <...>} / {@code </...>} 标签，
     *         将译文中模型擅自重复或拼错的包裹标签（如 {@code </btem3>}、{@code <item0>}、{@code <p>} 等）就地清洗，避免作为可见文本展示。</li>
     * </ol>
     */
    @NonNull
    public static String repairAiTranslationTags(@Nullable String sourceText, @Nullable String translatedText) {
        if (translatedText == null || translatedText.isEmpty() || "\0".equals(translatedText)) {
            return translatedText != null ? translatedText : "";
        }
        if (translatedText.indexOf('<') < 0 && translatedText.indexOf('\uFF1C') < 0) {
            return translatedText;
        }

        // 1. 最多单遍扫描原文，收集内联样式掩码与合法的非样式标签名集合
        int srcStyleMask = STYLE_NONE;
        Set<String> srcOtherTags = null;
        if (sourceText != null && (sourceText.indexOf('<') >= 0 || sourceText.indexOf('\uFF1C') >= 0)) {
            int srcLen = sourceText.length();
            ParsedXmlLikeTag srcTag = null;
            for (int i = 0; i < srcLen; ) {
                char c = sourceText.charAt(i);
                if (c == '<' || c == '\uFF1C') {
                    if (c == '<') {
                        int openIdx = matchCanonicalOpenTag(sourceText, i, srcLen);
                        if (openIdx >= 0) {
                            srcStyleMask |= TAG_BITS[openIdx];
                            i += 3;
                            continue;
                        }
                        int closeIdx = matchCanonicalCloseTag(sourceText, i, srcLen);
                        if (closeIdx >= 0) {
                            srcStyleMask |= TAG_BITS[closeIdx];
                            i += 4;
                            continue;
                        }
                    }
                    if (srcTag == null) {
                        srcTag = new ParsedXmlLikeTag();
                    }
                    if (tryParseXmlLikeTag(sourceText, i, srcLen, srcTag)) {
                        int styleBit = htmlTagToBit(srcTag.tagName);
                        if (styleBit != STYLE_NONE) {
                            srcStyleMask |= styleBit;
                        } else {
                            if (srcOtherTags == null) {
                                srcOtherTags = new HashSet<>(4);
                            }
                            srcOtherTags.add(srcTag.tagName);
                        }
                        i = srcTag.end;
                        continue;
                    }
                }
                i++;
            }
        }

        int srcStyleCount = Integer.bitCount(srcStyleMask);
        int singleSrcStyleIdx = (srcStyleCount == 1) ? bitToIndex(srcStyleMask) : -1;

        // 2. 单遍扫描译文，同时执行样式标签替换/剥离与冗余聚合标签清洗
        int transLen = translatedText.length();
        StringBuilder out = null;
        int lastCopy = 0;
        boolean strippedNonStyleTag = false;
        ParsedXmlLikeTag transTag = null;

        for (int i = 0; i < transLen; ) {
            char c = translatedText.charAt(i);
            if (c != '<' && c != '\uFF1C') {
                i++;
                continue;
            }

            if (c == '<') {
                int canonOpen = matchCanonicalOpenTag(translatedText, i, transLen);
                if (canonOpen >= 0) {
                    if (srcStyleCount == 0) {
                        if (out == null) out = new StringBuilder(transLen);
                        out.append(translatedText, lastCopy, i);
                        i += 3;
                        lastCopy = i;
                    } else if (singleSrcStyleIdx >= 0 && canonOpen != singleSrcStyleIdx) {
                        if (out == null) out = new StringBuilder(transLen);
                        out.append(translatedText, lastCopy, i);
                        out.append(openTagByIndex(singleSrcStyleIdx));
                        i += 3;
                        lastCopy = i;
                    } else {
                        i += 3;
                    }
                    continue;
                }

                int canonClose = matchCanonicalCloseTag(translatedText, i, transLen);
                if (canonClose >= 0) {
                    if (srcStyleCount == 0) {
                        if (out == null) out = new StringBuilder(transLen);
                        out.append(translatedText, lastCopy, i);
                        i += 4;
                        lastCopy = i;
                    } else if (singleSrcStyleIdx >= 0 && canonClose != singleSrcStyleIdx) {
                        if (out == null) out = new StringBuilder(transLen);
                        out.append(translatedText, lastCopy, i);
                        out.append(closeTagByIndex(singleSrcStyleIdx));
                        i += 4;
                        lastCopy = i;
                    } else {
                        i += 4;
                    }
                    continue;
                }
            }

            if (transTag == null) {
                transTag = new ParsedXmlLikeTag();
            }
            if (!tryParseXmlLikeTag(translatedText, i, transLen, transTag)) {
                i++;
                continue;
            }

            int styleBit = htmlTagToBit(transTag.tagName);
            if (styleBit != STYLE_NONE) {
                int styleIdx = bitToIndex(styleBit);
                if (transTag.isSelfClose || srcStyleCount == 0) {
                    if (out == null) out = new StringBuilder(transLen);
                    out.append(translatedText, lastCopy, i);
                    i = transTag.end;
                    lastCopy = i;
                } else if (singleSrcStyleIdx >= 0) {
                    if (out == null) out = new StringBuilder(transLen);
                    out.append(translatedText, lastCopy, i);
                    out.append(transTag.isClose ? closeTagByIndex(singleSrcStyleIdx) : openTagByIndex(singleSrcStyleIdx));
                    i = transTag.end;
                    lastCopy = i;
                } else if ((styleBit & srcStyleMask) != 0) {
                    if (out == null) out = new StringBuilder(transLen);
                    out.append(translatedText, lastCopy, i);
                    out.append(transTag.isClose ? closeTagByIndex(styleIdx) : openTagByIndex(styleIdx));
                    i = transTag.end;
                    lastCopy = i;
                } else {
                    i = transTag.end;
                }
                continue;
            }

            // 非简单样式标签（如 </btem3>、<item0>、<p> 等）
            if (srcOtherTags != null && srcOtherTags.contains(transTag.tagName)) {
                i = transTag.end;
                continue;
            }

            if (out == null) out = new StringBuilder(transLen);
            out.append(translatedText, lastCopy, i);
            strippedNonStyleTag = true;
            int nextPos = transTag.end;
            if (nextPos < transLen) {
                char nextChar = translatedText.charAt(nextPos);
                if (nextChar == '\n') {
                    if (out.length() == 0 || out.charAt(out.length() - 1) == '\n') {
                        nextPos++;
                    }
                } else if ((nextChar == ' ' || nextChar == '\t') && out.length() > 0) {
                    char prevChar = out.charAt(out.length() - 1);
                    if (prevChar == ' ' || prevChar == '\t') {
                        nextPos++;
                    }
                }
            }
            i = nextPos;
            lastCopy = i;
        }

        if (out == null) {
            return translatedText;
        }
        if (lastCopy < transLen) {
            out.append(translatedText, lastCopy, transLen);
        }
        String result = out.toString();
        return strippedNonStyleTag ? trimUnicodeWhitespace(result) : result;
    }

    /**
     * 识别形如 {@code <tag>}、{@code </tag>}、{@code <tag attr="v">}、{@code <item 0>} 或全角尖括号变体的标签片段；
     * 对数学比较符号（如 {@code a < b > c}）与非 ASCII 标签名（如 {@code <系统>}）保守返回 false。
     */
    private static boolean tryParseXmlLikeTag(@NonNull String s,
                                              int ltPos,
                                              int len,
                                              @NonNull ParsedXmlLikeTag out) {
        int limit = Math.min(len, ltPos + AI_TAG_SCAN_LIMIT);
        int p = skipTagInlineSpaces(s, ltPos + 1, limit);
        boolean hadLeadingSpace = (p > ltPos + 1);
        if (p >= limit) {
            return false;
        }

        boolean isClose = false;
        char first = s.charAt(p);
        if (first == '/' || first == '\uFF0F') {
            isClose = true;
            p = skipTagInlineSpaces(s, p + 1, limit);
            if (p >= limit) {
                return false;
            }
        }

        int nameStart = p;
        if (!isAsciiLetter(s.charAt(p))) {
            return false;
        }
        p++;
        while (p < limit && isTagNameChar(s.charAt(p))) {
            p++;
        }
        int nameEnd = p;
        String tagName = s.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
        if (hadLeadingSpace && !isClose && !"item".equals(tagName)) {
            return false;
        }

        int suffixStart = skipTagInlineSpaces(s, nameEnd, limit);
        if (suffixStart >= limit) {
            return false;
        }
        char ch = s.charAt(suffixStart);
        if (ch == '>' || ch == '\uFF1E') {
            out.isClose = isClose;
            out.isSelfClose = false;
            out.end = suffixStart + 1;
            out.tagName = tagName;
            return true;
        }
        if (!isClose && (ch == '/' || ch == '\uFF0F')) {
            int afterSlash = skipTagInlineSpaces(s, suffixStart + 1, limit);
            if (afterSlash < limit && isTagRightAngle(s.charAt(afterSlash))) {
                out.isClose = false;
                out.isSelfClose = true;
                out.end = afterSlash + 1;
                out.tagName = tagName;
                return true;
            }
            return false;
        }

        // 查找闭合右尖括号并校验中间后缀（拒绝普通自然语言句段）
        int gtPos = -1;
        for (int q = suffixStart; q < limit; q++) {
            char qc = s.charAt(q);
            if (qc == '\n' || qc == '\r' || qc == '<' || qc == '\uFF1C') {
                return false;
            }
            if (isTagRightAngle(qc)) {
                gtPos = q;
                break;
            }
        }
        if (gtPos < 0) {
            return false;
        }

        int suffixEnd = gtPos;
        boolean isSelfClose = false;
        if (!isClose) {
            int trimEnd = suffixEnd;
            while (trimEnd > suffixStart && isTagInlineSpaceChar(s.charAt(trimEnd - 1))) {
                trimEnd--;
            }
            if (trimEnd > suffixStart) {
                char last = s.charAt(trimEnd - 1);
                if (last == '/' || last == '\uFF0F') {
                    isSelfClose = true;
                    suffixEnd = trimEnd - 1;
                }
            }
        }

        if (!isValidTagSuffix(s, suffixStart, suffixEnd, isClose)) {
            return false;
        }

        out.isClose = isClose;
        out.isSelfClose = isSelfClose;
        out.end = gtPos + 1;
        out.tagName = tagName;
        return true;
    }

    private static boolean isValidTagSuffix(@NonNull String s, int start, int end, boolean isClose) {
        if (start >= end) {
            return true;
        }
        if (isClose) {
            // 闭合标签后缀只允许数字/分隔符/引号/空白/可选 id（如 </btem 3>、</item id="0">）
            int p = start;
            while (p < end) {
                char c = s.charAt(p);
                if (isTagInlineSpaceChar(c) || isTagPunctOrDigit(c)) {
                    p++;
                    continue;
                }
                if ((c == 'i' || c == 'I') && p + 1 < end && (s.charAt(p + 1) == 'd' || s.charAt(p + 1) == 'D')) {
                    boolean prevOk = (p == start) || !isAsciiLetter(s.charAt(p - 1));
                    boolean nextOk = (p + 2 == end) || !isAsciiLetter(s.charAt(p + 2));
                    if (prevOk && nextOk) {
                        p += 2;
                        continue;
                    }
                }
                return false;
            }
            return true;
        }

        // 开标签后缀：包含 '='（属性形式）或仅由数字/分隔符/引号/空白构成（如 <item 0>）
        boolean hasEquals = false;
        boolean allDigitsOrPunct = true;
        for (int p = start; p < end; p++) {
            char c = s.charAt(p);
            if (c == '=' || c == '\uFF1D') {
                hasEquals = true;
                break;
            }
            if (!isTagInlineSpaceChar(c) && !isTagPunctOrDigit(c)) {
                allDigitsOrPunct = false;
            }
        }
        return hasEquals || allDigitsOrPunct;
    }

    private static int skipTagInlineSpaces(@NonNull String s, int pos, int limit) {
        while (pos < limit && isTagInlineSpaceChar(s.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    private static boolean isTagInlineSpaceChar(char c) {
        return c == ' ' || c == '\t'
                || c == '\u00A0' || c == '\u200B' || c == '\u200C'
                || c == '\u200D' || c == '\uFEFF' || c == '\u3000';
    }

    private static boolean isTagRightAngle(char c) {
        return c == '>' || c == '\uFF1E';
    }

    private static boolean isTagNameChar(char c) {
        return isAsciiLetter(c) || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == ':';
    }

    private static boolean isTagPunctOrDigit(char c) {
        return (c >= '0' && c <= '9')
                || (c >= '\uFF10' && c <= '\uFF19')
                || c == '_' || c == '-' || c == ':' || c == '\uFF1A'
                || c == '=' || c == '\uFF1D'
                || c == '"' || c == '\'' || c == '\u201C' || c == '\u201D'
                || c == '\u2018' || c == '\u2019' || c == '\uFF02' || c == '\uFF07';
    }

    // =========================================================================
    // 单遍高性能解析与 Spanned 渲染
    // =========================================================================

    /**
     * 纯 JVM 单遍解析规范单字符样式标签为纯文本 + 样式区间列表。
     * 无风格标签字符（{@code indexOf('<') < 0}）可直接由调用方走零分配短路路径。
     */
    @NonNull
    public static List<StyleSpanRange> parseStyleSpans(@NonNull String text, @NonNull StringBuilder plainOut) {
        int len = text.length();
        List<StyleSpanRange> ranges = new ArrayList<>();
        int[] openPos = new int[TAG_COUNT];
        int[] depth = new int[TAG_COUNT];

        for (int i = 0; i < len; ) {
            char c = text.charAt(i);
            if (c == '<') {
                int openIdx = matchCanonicalOpenTag(text, i, len);
                if (openIdx >= 0) {
                    if (depth[openIdx] == 0) {
                        openPos[openIdx] = plainOut.length();
                    }
                    depth[openIdx]++;
                    i += 3;
                    continue;
                }
                int closeIdx = matchCanonicalCloseTag(text, i, len);
                if (closeIdx >= 0) {
                    if (depth[closeIdx] > 0) {
                        depth[closeIdx]--;
                        if (depth[closeIdx] == 0) {
                            int end = plainOut.length();
                            if (openPos[closeIdx] < end) {
                                ranges.add(new StyleSpanRange(openPos[closeIdx], end, TAG_BITS[closeIdx]));
                            }
                        }
                    }
                    i += 4;
                    continue;
                }
            }
            plainOut.append(c);
            i++;
        }

        int finalLen = plainOut.length();
        for (int t = 0; t < TAG_COUNT; t++) {
            if (depth[t] > 0 && openPos[t] < finalLen) {
                ranges.add(new StyleSpanRange(openPos[t], finalLen, TAG_BITS[t]));
            }
        }
        return ranges;
    }

    /**
     * 按配置将文本转为可渲染的 {@link CharSequence}（快速路径下零 Spanned 分配）。
     * <ul>
     *     <li>若 {@code enableStyles} 为 false：若有残留单字符标签则剥离后返回纯文本，否则原样返回。</li>
     *     <li>若 {@code enableStyles} 为 true：不含 {@code '<'} 时直接原样返回；否则单遍解析 4 种规范标签为 {@link Spanned}。</li>
     * </ul>
     */
    @NonNull
    public static CharSequence resolveSpanned(@Nullable String text, boolean enableStyles) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (!enableStyles) {
            return stripAllStyleTags(text);
        }
        return toSpanned(text);
    }

    /**
     * 根据当前生效的保留样式位掩码直接渲染文本：掩码为 0 时剥离标签，否则先按掩码过滤并转为 Spanned。
     * 注意：通常译文本身已在提取/缓存阶段遵守过掩码；此方法同样保证即时切换“保留样式”复选框时 UI 立即可见效果。
     */
    @NonNull
    public static CharSequence resolveSpanned(@Nullable String text, int allowedMask) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int masked = allowedMask & ALL_STYLE_MASK;
        if (masked == STYLE_NONE) {
            return stripAllStyleTags(text);
        }
        if (text.indexOf('<') < 0) {
            return text;
        }
        String filtered = (masked == ALL_STYLE_MASK) ? text : filterAllowedStyles(text, masked);
        return toSpanned(filtered);
    }

    /**
     * 将包含 {@code <i>/<b>/<u>/<s>} 标签的规范字符串转换为 Android {@link Spanned}。
     * 保留 {@code \n} 换行及普通 {@code <} 符号，不做耗时的正则匹配或 HTML 降级重试。
     */
    @NonNull
    public static CharSequence toSpanned(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (text.indexOf('<') < 0) {
            return text;
        }
        StringBuilder plainOut = new StringBuilder(text.length());
        List<StyleSpanRange> ranges = parseStyleSpans(text, plainOut);
        if (ranges.isEmpty()) {
            return plainOut.toString();
        }
        SpannableStringBuilder ssb = new SpannableStringBuilder(plainOut);
        for (StyleSpanRange r : ranges) {
            Object span = createSpanForBit(r.styleBit);
            if (span != null) {
                ssb.setSpan(span, r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ssb;
    }

    @Nullable
    private static Object createSpanForBit(int styleBit) {
        switch (styleBit) {
            case STYLE_ITALIC:
                return new StyleSpan(Typeface.ITALIC);
            case STYLE_BOLD:
                return new StyleSpan(Typeface.BOLD);
            case STYLE_UNDERLINE:
                return new UnderlineSpan();
            case STYLE_STRIKETHROUGH:
                return new StrikethroughSpan();
            default:
                return null;
        }
    }
}
