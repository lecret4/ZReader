package io.github.lecret4.zreader.translation.protocol;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 远程机器翻译定界槽位聚合与拆分协议 (MachineTranslationSlotProtocol)
 * <p>
 * 专为传统机器翻译引擎（Google GTX / Bing Web）设计：
 * 1. 采用高隔离定界槽位标记 {@code "\n<<<#>>>\n"}，翻译引擎在预训练中将其视为无需翻译的代码/排版标记，原样保留；
 * 2. 对原文中的换行符、空段落、诗歌排版完全免疫，不会因为段落内自带多重换行而导致分段错乱；
 * 3. 采用宽松正则表达式匹配切分，容忍翻译引擎在符号间可能意外插入的空格。
 */
public final class MachineTranslationSlotProtocol {

    private MachineTranslationSlotProtocol() {}

    public static final String DELIMITER = "\n---#---\n";

    // 仅允许行内水平空白（避免跨换行吞掉相邻正文行首尾的破折号），且绝不包含汉字 '一'
    private static final Pattern SPLIT_PATTERN = Pattern.compile(
            "(?:\\r?\\n)*[ \\t\\u00A0\\u3000]*(?:[-－—–_~～][ \\t\\u00A0\\u3000]*)+[#＃](?:[ \\t\\u00A0\\u3000]*[-－—–_~～])+[ \\t\\u00A0\\u3000]*(?:\\r?\\n)*"
    );

    public static class SlotMismatchException extends RuntimeException {
        public final int expectedCount;
        public final int actualCount;
        @NonNull
        private final io.github.lecret4.zreader.common.text.UiText uiText;

        public SlotMismatchException(int expectedCount, int actualCount, String message) {
            this(expectedCount, actualCount, message, io.github.lecret4.zreader.common.text.UiText.raw(message));
        }

        public SlotMismatchException(int expectedCount,
                                     int actualCount,
                                     String message,
                                     @NonNull io.github.lecret4.zreader.common.text.UiText uiText) {
            super(message);
            this.expectedCount = expectedCount;
            this.actualCount = actualCount;
            this.uiText = uiText;
        }

        @NonNull
        public io.github.lecret4.zreader.common.text.UiText getUiText() {
            return uiText;
        }
    }

    private static String resolveStr(@androidx.annotation.StringRes int resId, Object... args) {
        return io.github.lecret4.zreader.common.text.UiText.res(resId, args)
                .resolveOrNullContext(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext());
    }

    /**
     * 将待翻译文本列表以定界槽位连接打包
     *
     * @param items 待翻译文本列表
     * @return 格式化后的聚合文本
     */
    @NonNull
    public static String buildPrompt(@NonNull List<String> items) {
        if (items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(DELIMITER);
            }
            String text = items.get(i);
            if (text != null) {
                // 安全转义：若单条条目内部含有定界标记，规整转义避免虚假分段
                String safe = text.replace("---#---", "--- # ---");
                sb.append(safe);
            }
        }
        return sb.toString();
    }

    /**
     * 解析翻译引擎返回的文本，按定界标记拆分还原各条目
     *
     * @param response      翻译引擎原始响应文本
     * @param expectedCount 期望提取的条目总数（必须匹配输入数量）
     * @return 按输入顺序排列的译文列表
     * @throws SlotMismatchException 当解析条目数不符时抛出
     */
    @NonNull
    public static List<String> parseResponse(@Nullable String response, int expectedCount) throws SlotMismatchException {
        if (expectedCount <= 0) {
            return Collections.emptyList();
        }
        if (response == null) {
            throw new SlotMismatchException(expectedCount, 0,
                    resolveStr(io.github.lecret4.zreader.R.string.trans_err_machine_null, expectedCount),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_err_machine_null, expectedCount));
        }

        // 仅有 1 个条目时无需正则拆分
        if (expectedCount == 1) {
            return Collections.singletonList(response.trim());
        }

        String trimmedResponse = response.trim();
        if (trimmedResponse.isEmpty()) {
            throw new SlotMismatchException(expectedCount, 0,
                    resolveStr(io.github.lecret4.zreader.R.string.trans_err_machine_empty, expectedCount),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_err_machine_empty, expectedCount));
        }

        String[] rawSegments = SPLIT_PATTERN.split(trimmedResponse, -1);

        List<String> results = new ArrayList<>(rawSegments.length);
        for (String segment : rawSegments) {
            results.add(segment != null ? segment.trim() : "");
        }

        // 容错处理：翻译引擎可能在输出开头或末尾意外插入了定界标记，产生多余的空段
        if (results.size() == expectedCount + 1) {
            if (results.get(0).isEmpty()) {
                results.remove(0);
            } else if (results.get(results.size() - 1).isEmpty()) {
                results.remove(results.size() - 1);
            }
        } else if (results.size() == expectedCount + 2) {
            if (results.get(0).isEmpty() && results.get(results.size() - 1).isEmpty()) {
                results.remove(results.size() - 1);
                results.remove(0);
            }
        }

        if (results.size() != expectedCount) {
            io.github.lecret4.zreader.common.text.UiText uiText = io.github.lecret4.zreader.common.text.UiText.res(
                    io.github.lecret4.zreader.R.string.trans_err_machine_count_mismatch, expectedCount, results.size());
            throw new SlotMismatchException(
                    expectedCount, results.size(),
                    uiText.resolveOrNullContext(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext()),
                    uiText
            );
        }

        // 校验各个槽位内容非空：若某条目为空，说明分段错乱或条目被吞
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).isEmpty()) {
                io.github.lecret4.zreader.common.text.UiText uiText = io.github.lecret4.zreader.common.text.UiText.res(
                        io.github.lecret4.zreader.R.string.trans_err_machine_empty_item, i + 1, expectedCount);
                throw new SlotMismatchException(
                        expectedCount, results.size(),
                        uiText.resolveOrNullContext(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext()),
                        uiText
                );
            }
        }

        return results;
    }
}
