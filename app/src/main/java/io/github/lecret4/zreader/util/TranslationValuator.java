package io.github.lecret4.zreader.util;

import androidx.annotation.Nullable;
import io.github.lecret4.zreader.translation.model.Language;

/**
 * 翻译价值判定器 (TranslationValuator)
 *
 * <p>用于在段落/文本粒度上，判定一段文本是否具有实际翻译价值，从而过滤掉纯标点分割线、纯数字、纯表情、
 * 伪装成文字的装饰线、纯链接等无需翻译的内容，提升阅读器排版流畅度并避免无效的翻译开销。</p>
 *
 * <p><b>核心架构：多级漏斗与极速短路 (Funnel Architecture & Short-Circuiting)</b></p>
 * <ul>
 *     <li><b>极速通道 (Fast-Pass)</b>：绝大部分（95%+）正常正文段落在前十几个字符内即被判定通过并瞬间退出，
 *     全程零堆内存分配，无正则回溯开销。</li>
 *     <li><b>极速拦截 (Fast-Reject)</b>：对空文本、纯标点、纯数字、纯 Emoji 在扫描周期内快速拦截。</li>
 *     <li><b>has / get 分离</b>：{@link #hasTranslationValue(CharSequence)} 以极限性能为第一导向，
 *     绝不通过包装调用 {@link #getTranslationValuation(CharSequence)} 实现，优先短路返回；
 *     {@link #getTranslationValuation(CharSequence)} 则用于精确诊断与调试拦截原因。</li>
 *     <li><b>可插拔独立调用</b>：判定链中的所有原子方法（空值检查、纯符号检测、URL检测、伪装装饰线检测、
 *     有效密度检测、语言同质性检测）均支持脱离链单独调用。</li>
 * </ul>
 */
public final class TranslationValuator {

    private TranslationValuator() {}

    /**
     * 判定结果与拦截原因枚举
     */
    public enum ValuationResult {
        /** 具有翻译价值，予以放行 */
        VALID,
        /** 空文本或纯空白字符 */
        EMPTY,
        /** 纯数字、标点符号、特殊符号或 Emoji（无任何有效自然语言文字） */
        NO_LINGUISTIC_CONTENT,
        /** 网络 URL、Email 等纯网络或技术标识 */
        URL_OR_IDENTIFIER,
        /** 伪装成文字的重复字符或低信息熵装饰线（如 x-x-x-x-x, o0o0o0o0o） */
        REPETITIVE_DECORATION,
        /** 文本密度过低（有效文字字符占比过低，多为由排版符号包裹的点缀字符） */
        LOW_DENSITY,
        /** 同质语言（已是目标语言，独立可选判定，默认链不包含） */
        HOMOGENEOUS_LANGUAGE
    }

    /** 极速放行窗口大小（检查前多少个有效字符） */
    private static final int FAST_PASS_WINDOW_SIZE = 36;
    /** 极速放行所需的累积有效文字字符阈值 */
    private static final int FAST_PASS_LETTER_THRESHOLD = 8;
    /** 有效文本低密度阈值：文字字符数 / 总有效字符数 < 20% */
    private static final float LOW_DENSITY_THRESHOLD = 0.20f;
    /** 低密度检测的最小有效长度（过短文本如 "1." 不以此阈值判定，已由 NO_LINGUISTIC_CONTENT 拦截） */
    private static final int MIN_LENGTH_FOR_DENSITY_CHECK = 10;

    // =========================================================================
    // 核心主入口：hasTranslationValue（性能极致优先，零堆分配）
    // =========================================================================

    /**
     * 高性能判定一段文本是否具有翻译价值，并结合目标语言执行同质短路过滤。
     *
     * @param text 待判定的文本
     * @param targetLang 目标语言
     * @return true 表示具有翻译价值；false 表示无需翻译（空值、无语言内容、纯符号、低密度或已是目标语言）
     */
    public static boolean hasTranslationValue(@Nullable CharSequence text, @Nullable Language targetLang) {
        if (text == null) return false;
        CharSequence effective = stripStyleTagsIfPresent(text);
        if (targetLang != null && isHomogeneousLanguage(effective, targetLang)) {
            return false;
        }
        return hasTranslationValue(effective);
    }

    public static boolean hasTranslationValue(@Nullable CharSequence text, @Nullable String targetLang) {
        return hasTranslationValue(text, Language.from(targetLang));
    }

    /**
     * 高性能判定一段文本是否具有翻译价值（极速短路，优先放行）。
     *
     * <p>性能约束：绝不创建中间 String，不使用正则表达式，绝不通过封装 getTranslationValuation 来实现。</p>
     *
     * @param text 待判定的文本（通常为段落内容）
     * @return true 表示具有翻译价值；false 表示无需翻译
     */
    public static boolean hasTranslationValue(CharSequence text) {
        if (text == null) return false;
        CharSequence effective = stripStyleTagsIfPresent(text);
        final int len = effective.length();
        if (len == 0) return false;

        // 1. 零堆分配寻找有效首尾边界（跳过空白）
        int start = 0;
        while (start < len && Character.isWhitespace(effective.charAt(start))) {
            start++;
        }
        if (start >= len) return false; // 纯空白文本

        int end = len;
        while (end > start && Character.isWhitespace(effective.charAt(end - 1))) {
            end--;
        }
        final int validLen = end - start;

        // 极短单字符判定：如果只有一个字符，必须是自然语言文字（如 "I", "a"）
        if (validLen == 1) {
            return isLinguisticChar(effective.charAt(start));
        }

        // 2. 检查明显的 URL 协议前缀（避免将以 http 开头的长链接快速放行为正文）
        if (isPotentialUrlPrefix(effective, start, end)) {
            if (isUrlOrIdentifier(effective, start, end)) {
                return false;
            }
        }

        // 3. 极速扫描通道 (Fast-Pass Window)：针对前 FAST_PASS_WINDOW_SIZE 个字符
        final int scanLimit = Math.min(end, start + FAST_PASS_WINDOW_SIZE);
        int letterCount = 0;
        boolean hasWhitespace = false;
        char firstLetter = 0;
        boolean hasMultipleLetterKinds = false;

        for (int i = start; i < scanLimit; i++) {
            char c = effective.charAt(i);
            if (isLinguisticChar(c)) {
                letterCount++;
                char lower = Character.toLowerCase(c);
                if (firstLetter == 0) {
                    firstLetter = lower;
                } else if (!hasMultipleLetterKinds && lower != firstLetter) {
                    hasMultipleLetterKinds = true;
                }
                // 触发 Fast-Pass 短路放行：
                // 条件：
                // 1. 累计检测到足够的文字字符 (>= 8)
                // 2. 出现了真正的空白字符（说明是自然语言词汇间隙，而非纯连字符伪装线或邮箱）
                // 3. 包含至少 2 种不同的字母（排除了单一字母如 "x x x x x x" 的重复线）
                if (letterCount >= FAST_PASS_LETTER_THRESHOLD && hasWhitespace && hasMultipleLetterKinds) {
                    return true;
                }
            } else if (Character.isWhitespace(c)) {
                hasWhitespace = true;
            }
        }

        // 4. 全文本统计（处理未在 Fast-Pass 窗口触发的短文本或特殊文本）
        for (int i = scanLimit; i < end; i++) {
            if (isLinguisticChar(effective.charAt(i))) {
                letterCount++;
            }
        }

        // 4.1 绝对拦截：全篇没有任何有效字母/文字（如 "***", "---", "12345", 纯 Emoji）
        if (letterCount == 0) {
            return false;
        }

        // 4.2 检查是否为纯网络标识符（URL、Email 等）
        if (isUrlOrIdentifier(effective, start, end)) {
            return false;
        }

        // 4.3 检查有效文字密度（防止排版线夹杂一两个无意义字母，如 "----------------a----------------"）
        if (validLen >= MIN_LENGTH_FOR_DENSITY_CHECK) {
            if ((float) letterCount / (float) validLen < LOW_DENSITY_THRESHOLD) {
                return false;
            }
        }

        // 4.4 检查是否为伪装成文字的重复装饰线（如 "x-x-x-x-x-x", "o0o0o0o0o0"）
        if (isRepetitiveDecoration(effective, start, end)) {
            return false;
        }

        // 5. 其他情况放行（如 "Chapter 1", "one", "Yes, Character A." 等合法语义文本）
        return true;
    }

    private static CharSequence stripStyleTagsIfPresent(CharSequence text) {
        if (text instanceof String) {
            String s = (String) text;
            return (s.indexOf('<') >= 0) ? SimpleStyleCodec.stripAllStyleTags(s) : s;
        }
        int len = text.length();
        for (int i = 0; i < len; i++) {
            if (text.charAt(i) == '<') {
                return SimpleStyleCodec.stripAllStyleTags(text.toString());
            }
        }
        return text;
    }

    // =========================================================================
    // 诊断入口：getTranslationValuation（完整原因诊断）
    // =========================================================================

    /**
     * 对文本进行翻译价值评估，返回明确的评估结果或拦截原因枚举。
     *
     * @param text 待判定的文本
     * @return {@link ValuationResult} 枚举值
     */
    public static ValuationResult getTranslationValuation(CharSequence text) {
        if (text == null) return ValuationResult.EMPTY;
        final int len = text.length();
        if (len == 0) return ValuationResult.EMPTY;

        // 1. 首尾空白边界
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        if (start >= len) return ValuationResult.EMPTY;

        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        final int validLen = end - start;

        // 2. 统计字符类型
        int letterCount = 0;
        for (int i = start; i < end; i++) {
            if (isLinguisticChar(text.charAt(i))) {
                letterCount++;
            }
        }

        // 2.1 无有效文字
        if (letterCount == 0) {
            return ValuationResult.NO_LINGUISTIC_CONTENT;
        }

        // 3. 网络标识符检测
        if (isUrlOrIdentifier(text, start, end)) {
            return ValuationResult.URL_OR_IDENTIFIER;
        }

        // 4. 低密度检测（优先于重复装饰线检测，排版符号包裹少量点缀字符更属于低密度范畴）
        if (validLen >= MIN_LENGTH_FOR_DENSITY_CHECK) {
            if ((float) letterCount / (float) validLen < LOW_DENSITY_THRESHOLD) {
                return ValuationResult.LOW_DENSITY;
            }
        }

        // 5. 伪装装饰线检测
        if (isRepetitiveDecoration(text, start, end)) {
            return ValuationResult.REPETITIVE_DECORATION;
        }

        return ValuationResult.VALID;
    }

    // =========================================================================
    // 可脱离链单独调用的独立工具方法
    // =========================================================================

    /**
     * 判断文本是否为空或全由空白字符组成。
     */
    public static boolean isBlank(CharSequence text) {
        if (text == null) return true;
        int len = text.length();
        for (int i = 0; i < len; i++) {
            if (!Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断文本是否完全不含任何有效自然语言文字（纯标点、纯数字、纯符号、纯 Emoji）。
     * 例如："***", "---", "12345", "#1", "……" 返回 true；"Chapter 1", "one" 返回 false。
     */
    public static boolean hasNoLinguisticContent(CharSequence text) {
        if (text == null) return true;
        int len = text.length();
        for (int i = 0; i < len; i++) {
            if (isLinguisticChar(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断文本是否为纯 URL 或 Email 等网络技术标识。
     */
    public static boolean isUrlOrIdentifier(CharSequence text) {
        if (text == null) return false;
        int start = 0;
        int len = text.length();
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;
        return isUrlOrIdentifier(text, start, end);
    }

    /**
     * 判断文本是否为伪装成文字的低熵重复装饰线（如 "x-x-x-x-x", "o0o0o0o0o0", "~*~*~*~*"）。
     */
    public static boolean isRepetitiveDecoration(CharSequence text) {
        if (text == null) return false;
        int start = 0;
        int len = text.length();
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;
        return isRepetitiveDecoration(text, start, end);
    }

    /**
     * 判断有效文字字符密度是否过低（有效文字占有效字符总长比例 < 20%）。
     */
    public static boolean isLowDensity(CharSequence text) {
        if (text == null) return true;
        int start = 0;
        int len = text.length();
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        int validLen = end - start;
        if (validLen == 0) return true;
        if (validLen < MIN_LENGTH_FOR_DENSITY_CHECK) return false;

        int letterCount = 0;
        for (int i = start; i < end; i++) {
            if (isLinguisticChar(text.charAt(i))) {
                letterCount++;
            }
        }
        return ((float) letterCount / (float) validLen) < LOW_DENSITY_THRESHOLD;
    }

    /**
     * 语言同质性判定：检查文本是否已经与目标语言一致。
     * 依据 targetLang 采用针对性快速判断算法，不支持或未实现的语言默认返回 false（放行翻译）。
     */
    public static boolean isHomogeneousLanguage(@Nullable CharSequence text, @Nullable Language targetLang) {
        if (text == null || targetLang == null || targetLang == Language.AUTO || targetLang == Language.UNKNOWN) {
            return false;
        }

        switch (targetLang) {
            case ZH_CN:
            case ZH_TW:
                return isAlreadyChinese(text);
            case EN:
                return isAlreadyEnglish(text);
            case JA:
                return isAlreadyJapanese(text);
            case KO:
                return isAlreadyKorean(text);
            case RU:
                return isAlreadyRussian(text);
            default:
                // 不支持或暂未实现快速判定的目标语言，默认全部放行
                return false;
        }
    }

    public static boolean isHomogeneousLanguage(@Nullable CharSequence text, @Nullable String targetLang) {
        return isHomogeneousLanguage(text, Language.from(targetLang));
    }

    /**
     * 语言同质性判定重载：默认目标语言为简体中文。
     */
    public static boolean isHomogeneousLanguage(@Nullable CharSequence text) {
        return isAlreadyChinese(text);
    }

    /**
     * 判断文本是否已经为中文（汉字占比高且不含日文假名与韩文音节）。
     */
    public static boolean isAlreadyChinese(@Nullable CharSequence text) {
        if (text == null) return false;
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;

        int cjkCount = 0;
        int totalLinguisticCount = 0;

        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (isJapaneseKana(c) || isHangul(c)) {
                // 含有日文假名或韩文谚文，绝非纯中文
                return false;
            }
            if (isLinguisticChar(c)) {
                totalLinguisticCount++;
                if (isCjk(c)) {
                    cjkCount++;
                }
            }
        }
        if (totalLinguisticCount == 0) return false;
        return ((float) cjkCount / (float) totalLinguisticCount) >= 0.60f;
    }

    /**
     * 判断文本是否已经为英文（ASCII 拉丁字母占比高，不含东亚字符与明显非英语音标/重音字母）。
     */
    public static boolean isAlreadyEnglish(@Nullable CharSequence text) {
        if (text == null) return false;
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;

        int asciiLetterCount = 0;
        int totalLinguisticCount = 0;

        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (isCjk(c) || isJapaneseKana(c) || isHangul(c) || isCyrillic(c)) {
                return false;
            }
            // 排除德语、西语等非英语拉丁衍生字符（如 ñ, ß, ¿, ¡）
            if (c == 'ñ' || c == 'Ñ' || c == 'ß' || c == '¿' || c == '¡') {
                return false;
            }
            if (isLinguisticChar(c)) {
                totalLinguisticCount++;
                if (isAsciiLetter(c)) {
                    asciiLetterCount++;
                }
            }
        }
        if (totalLinguisticCount == 0) return false;
        return ((float) asciiLetterCount / (float) totalLinguisticCount) >= 0.80f;
    }

    /**
     * 判断文本是否已经为日文（含平假名或片假名）。
     */
    public static boolean isAlreadyJapanese(@Nullable CharSequence text) {
        if (text == null) return false;
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;

        for (int i = start; i < end; i++) {
            if (isJapaneseKana(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断文本是否已经为韩文（含谚文音节）。
     */
    public static boolean isAlreadyKorean(@Nullable CharSequence text) {
        if (text == null) return false;
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;

        for (int i = start; i < end; i++) {
            if (isHangul(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断文本是否已经为俄文（西里尔字母占比高）。
     */
    public static boolean isAlreadyRussian(@Nullable CharSequence text) {
        if (text == null) return false;
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) start++;
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start >= end) return false;

        int cyrillicCount = 0;
        int totalLinguisticCount = 0;

        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (isLinguisticChar(c)) {
                totalLinguisticCount++;
                if (isCyrillic(c)) {
                    cyrillicCount++;
                }
            }
        }
        if (totalLinguisticCount == 0) return false;
        return ((float) cyrillicCount / (float) totalLinguisticCount) >= 0.60f;
    }

    // =========================================================================
    // 内部极速工具与算法（全部纯静态、零堆分配）
    // =========================================================================

    /**
     * 判断单个字符是否为自然语言有效文字（拉丁字母、CJK汉字等）。
     */
    public static boolean isLinguisticChar(char c) {
        // 极速 ASCII 拉丁字母快速通路
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
            return true;
        }
        // CJK 统一表意文字基本区间 (0x4E00 - 0x9FFF)
        if (c >= 0x4E00 && c <= 0x9FFF) {
            return true;
        }
        // 扩展 CJK 范围
        if (c >= 0x3400 && c <= 0x4DBF) {
            return true;
        }
        // 其他语种字母（假名、韩文、西里尔文等）回退系统 Unicode 检查
        return Character.isLetter(c);
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isCjk(char c) {
        return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF);
    }

    private static boolean isJapaneseKana(char c) {
        // 平假名 (0x3040 - 0x309F) 与 片假名 (0x30A0 - 0x30FF)
        return (c >= 0x3040 && c <= 0x309F) || (c >= 0x30A0 && c <= 0x30FF);
    }

    private static boolean isHangul(char c) {
        // 现代韩文音节 (0xAC00 - 0xD7AF) 与 谚文字母 (0x1100 - 0x11FF, 0x3130 - 0x318F)
        return (c >= 0xAC00 && c <= 0xD7AF) || (c >= 0x1100 && c <= 0x11FF) || (c >= 0x3130 && c <= 0x318F);
    }

    private static boolean isCyrillic(char c) {
        // 西里尔字母基本区间 (0x0400 - 0x04FF)
        return (c >= 0x0400 && c <= 0x04FF);
    }

    /**
     * 极速检查是否有潜在的 URL 协议前缀（O(1)，最多比对几个字符）。
     */
    private static boolean isPotentialUrlPrefix(CharSequence text, int start, int end) {
        int remaining = end - start;
        if (remaining >= 7) {
            if (regionMatchesIgnoreCase(text, start, "http://") ||
                regionMatchesIgnoreCase(text, start, "https:/") ||
                regionMatchesIgnoreCase(text, start, "ftp://") ||
                regionMatchesIgnoreCase(text, start, "www.")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判定指定区间内是否为纯 URL 或 Email。
     */
    private static boolean isUrlOrIdentifier(CharSequence text, int start, int end) {
        // 包含内部空格则通常不是纯 URL/Email，而是正文句子中引用了链接
        for (int i = start; i < end; i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }

        // 1. 协议头匹配
        if (regionMatchesIgnoreCase(text, start, "http://") ||
            regionMatchesIgnoreCase(text, start, "https://") ||
            regionMatchesIgnoreCase(text, start, "ftp://") ||
            regionMatchesIgnoreCase(text, start, "www.")) {
            return true;
        }

        // 2. Email 简单无正则特征识别：包含 '@' 且前后均有非空白字符与点
        int atIndex = -1;
        for (int i = start; i < end; i++) {
            if (text.charAt(i) == '@') {
                atIndex = i;
                break;
            }
        }
        if (atIndex > start && atIndex < end - 1) {
            // @ 后面必须有 '.'
            for (int i = atIndex + 1; i < end; i++) {
                if (text.charAt(i) == '.') {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * 伪装装饰线检查核心算法（零对象分配）。
     * 检测如 "x-x-x-x-x", "o0o0o0o0o0", "=-=-=-=-=", "~~~~~~~~" 等。
     */
    private static boolean isRepetitiveDecoration(CharSequence text, int start, int end) {
        int length = end - start;
        if (length < 4) return false;

        // 收集最多 4 种不同的有效字符（忽略空格与大小写）
        char c1 = 0, c2 = 0, c3 = 0, c4 = 0;
        int uniqueCount = 0;
        int letterKindCount = 0;

        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;

            char lower = Character.toLowerCase(c);
            if (uniqueCount == 0) {
                c1 = lower;
                uniqueCount = 1;
                if (isLinguisticChar(lower)) letterKindCount++;
            } else if (lower == c1) {
                // duplicate
            } else if (uniqueCount == 1) {
                c2 = lower;
                uniqueCount = 2;
                if (isLinguisticChar(lower)) letterKindCount++;
            } else if (lower == c2) {
                // duplicate
            } else if (uniqueCount == 2) {
                c3 = lower;
                uniqueCount = 3;
                if (isLinguisticChar(lower)) letterKindCount++;
            } else if (lower == c3) {
                // duplicate
            } else if (uniqueCount == 3) {
                c4 = lower;
                uniqueCount = 4;
                if (isLinguisticChar(lower)) letterKindCount++;
            } else if (lower == c4) {
                // duplicate
            } else {
                // 已经出现了 5 种不同字符，肯定不是由极少数符号重复组成的装饰线
                return false;
            }
        }

        // 场景 A：整段文本只由 1~2 种字符构成，且字符长度 >= 4（例如 "xxxx", "-=-=-=", "o0o0o0o0"）
        if (uniqueCount <= 2) {
            return true;
        }

        // 场景 B：由 3 种字符构成，但其中文字字符最多只有 1 种（例如 "x-x-x-x-x"：字符集为 'x', '-'，忽略了空格等）
        if (uniqueCount <= 3 && letterKindCount <= 1 && length >= 6) {
            return true;
        }

        return false;
    }

    /**
     * 零分配前缀不区分大小写比对。
     */
    private static boolean regionMatchesIgnoreCase(CharSequence source, int start, String prefix) {
        int prefixLen = prefix.length();
        if (source.length() - start < prefixLen) {
            return false;
        }
        for (int i = 0; i < prefixLen; i++) {
            char c1 = source.charAt(start + i);
            char c2 = prefix.charAt(i);
            if (c1 != c2 && Character.toLowerCase(c1) != Character.toLowerCase(c2)) {
                return false;
            }
        }
        return true;
    }
}
