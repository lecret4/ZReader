package io.github.lecret4.zreader.reader.data;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 包装原始 Document 的翻译语境包装器 (TranslatedDocumentWrapper)
 *
 * 职责：
 * 1. 代理 Document 的底层文本读取，根据“附带先前译文”开关状态，将历史译文与会话新产出译文动态混入上下文；
 * 2. 内部通过基于全局字符偏移量 (charOffset) 的 TreeMap 管理译文条目，实现 O(K) 极低开销的区间切片混入算法；
 * 3. 避免暴力切分全书几万段落和频繁查询 SQLite，即使面对 500 万字小说也能毫秒级完成前文装配。
 */
public class TranslatedDocumentWrapper {

    public static class HistoricalTranslation {
        public long charOffset;
        public int charLength;
        public String translatedText;

        public HistoricalTranslation(long charOffset, int charLength, String translatedText) {
            this.charOffset = charOffset;
            this.charLength = charLength;
            this.translatedText = translatedText;
        }
    }

    public static class TranslationEntry {
        public final long offset;
        public final int length;
        public final String translation;
        public final boolean isSessionNew;

        public TranslationEntry(long offset, int length, String translation, boolean isSessionNew) {
            this.offset = offset;
            this.length = length;
            this.translation = translation;
            this.isSessionNew = isSessionNew;
        }
    }

    private final Document originDoc;
    private final TreeMap<Long, TranslationEntry> entries = new TreeMap<>();
    private boolean includePrevTranslation = true;
    private int historyLimit = 100;
    private boolean historyLoaded = false;
    private long lastLoadedOffset = -1;

    public TranslatedDocumentWrapper(Document originDoc) {
        this.originDoc = originDoc;
    }

    public Document getOriginDoc() {
        return originDoc;
    }

    public void setIncludePrevTranslation(boolean include) {
        this.includePrevTranslation = include;
    }

    public boolean isIncludePrevTranslation() {
        return includePrevTranslation;
    }

    public void setHistoryLimit(int limit) {
        this.historyLimit = Math.max(1, limit);
    }

    public int getHistoryLimit() {
        return historyLimit;
    }

    /**
     * 记录本次会话新产出的翻译结果（实时追加，不占用历史参考上限）
     */
    public synchronized void addSessionTranslation(long offset, int length, String translation) {
        if (offset < 0 || translation == null || translation.trim().isEmpty()) return;
        entries.put(offset, new TranslationEntry(offset, length, translation, true));
    }

    /**
     * 记录单条从本地缓存/数据库恢复的历史译文（受 historyLimit 上限约束，不会覆盖本会话已产出的译文）
     */
    public synchronized void addHistoricalTranslation(long offset, int length, @Nullable String translation) {
        if (offset < 0 || translation == null || translation.trim().isEmpty() || entries.containsKey(offset)) {
            return;
        }
        entries.put(offset, new TranslationEntry(offset, length, translation, false));
    }

    /**
     * 将从底层 TranslationRepository 查到的历史译文集合装填进当前文档视图中
     */
    public synchronized void populateHistoricalTranslations(@Nullable List<HistoricalTranslation> dbList, long currentOffset) {
        if (!includePrevTranslation || dbList == null || dbList.isEmpty()) {
            return;
        }
        if (historyLoaded && currentOffset <= lastLoadedOffset) {
            return;
        }

        for (HistoricalTranslation ht : dbList) {
            if (entries.containsKey(ht.charOffset)) {
                continue;
            }
            entries.put(ht.charOffset, new TranslationEntry(ht.charOffset, ht.charLength, ht.translatedText, false));
        }
        historyLoaded = true;
        lastLoadedOffset = currentOffset;
    }

    /**
     * 获取 [startOffset, endOffset) 范围内的正文。
     * 若开启了“附带先前译文”，则将该范围内的先前译文按原段落位置高效插入返回；
     * 若未开启或无译文，则直接返回原始纯文本。
     */
    public synchronized String getText(long startOffset, long endOffset) {
        return getText(startOffset, endOffset, endOffset);
    }

    /**
     * 获取 [startOffset, endOffset) 范围内的正文，且仅对偏移量小于 {@code maxTransOffset} 的前文条目注入“先前译文参考”
     * （高档模式同时附带目标正文及后文原文时，可确保目标段落与后文保持纯原文不被历史译文打断）。
     */
    public synchronized String getText(long startOffset, long endOffset, long maxTransOffset) {
        if (originDoc == null) return null;
        String fullText = originDoc.getFullDocumentText();
        if (fullText == null || fullText.isEmpty()) return null;

        int s = (int) Math.max(0, Math.min(fullText.length(), startOffset));
        int e = (int) Math.max(s, Math.min(fullText.length(), endOffset));
        if (s >= e) return "";

        int transCutoff = (int) Math.max(s, Math.min(e, maxTransOffset));
        if (!includePrevTranslation || entries.isEmpty() || transCutoff <= s) {
            return fullText.substring(s, e);
        }

        Map<Long, TranslationEntry> subMap = entries.subMap((long) s, true, (long) transCutoff, false);
        if (subMap.isEmpty()) {
            return fullText.substring(s, e);
        }

        // 若历史 DB 译文条目数超过 historyLimit，仅保留距离当前待译位置最近的 historyLimit 条历史译文（实时会话译文不受上限裁剪）
        java.util.Set<Long> allowedHistoricalKeys = new java.util.HashSet<>();
        List<Long> historicalKeys = new java.util.ArrayList<>();
        for (Map.Entry<Long, TranslationEntry> entry : subMap.entrySet()) {
            TranslationEntry te = entry.getValue();
            if (!te.isSessionNew && te.translation != null && !te.translation.trim().isEmpty()) {
                historicalKeys.add(entry.getKey());
            }
        }
        int histStart = Math.max(0, historicalKeys.size() - historyLimit);
        for (int i = histStart; i < historicalKeys.size(); i++) {
            allowedHistoricalKeys.add(historicalKeys.get(i));
        }

        StringBuilder sb = new StringBuilder(e - s + subMap.size() * 128);
        int cursor = s;

        for (Map.Entry<Long, TranslationEntry> entry : subMap.entrySet()) {
            int pStart = entry.getKey().intValue();
            TranslationEntry te = entry.getValue();
            boolean shouldInjectTrans = (te.isSessionNew || allowedHistoricalKeys.contains(entry.getKey()))
                    && te.translation != null && !te.translation.trim().isEmpty();
            if (!shouldInjectTrans) {
                continue;
            }
            int len = te.length;
            int pEnd = Math.min(e, pStart + len);

            if (pStart > cursor) {
                sb.append(fullText, cursor, pStart);
            }
            if (pEnd > pStart) {
                sb.append(fullText, pStart, pEnd);
            }
            android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            String prevHeader = (ctx != null)
                    ? ctx.getString(io.github.lecret4.zreader.R.string.prompt_context_prev_translation_header)
                    : "[Previous Translation Reference]";
            sb.append("\n").append(prevHeader).append("\n").append(te.translation.trim()).append("\n\n");
            cursor = Math.max(cursor, pEnd);
        }

        if (cursor < e) {
            sb.append(fullText, cursor, e);
        }

        return sb.toString();
    }
}
