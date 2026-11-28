package io.github.lecret4.zreader.translation.model;

/**
 * 文档上下文提供者契约 (DocumentContextProvider)
 * 由阅读器向翻译协调器提供当前阅读位置的章节正文、全局前文字符串与全局偏移量。
 */
public interface DocumentContextProvider {

    /**
     * 获取指定范围的全局纯文本前文
     *
     * @param blockIndex 当前段落所在的 ReaderBlock 索引
     * @param charOffsetInBlock 当前段落相对于该 ReaderBlock 的字符偏移
     * @param scope 缓存范围 (CACHE_SCOPE_FULL_BOOK 或 CACHE_SCOPE_CURRENT_CHAPTER)
     * @return 前文字符串，若无则返回 null
     */
    String getPrecedingText(int blockIndex, int charOffsetInBlock, int scope);

    /**
     * 获取指定 block 的正文字符串（用于跨 block 懒加载段落）
     *
     * @param blockIndex ReaderBlock 索引
     * @return 块正文，若无则返回 null
     */
    String getBlockContent(int blockIndex);

    /**
     * 计算当前段落相对于整本书的全局字符偏移量
     */
    default long getGlobalOffset(int blockIndex, int charOffsetInBlock) {
        return -1;
    }

    /**
     * 获取当前书籍的标识符（URI 或标题）
     */
    default String getBookId() {
        return null;
    }

    /**
     * 当前阅读文档是否为结构化分节点文档（如 AO3 HTML 作品）。
     * 若返回 true，TranslationCoordinator 将优先通过 {@link #getChapterParagraphs(int)}
     * 提取纯文本段落上下文，避免直接截取原始 HTML。
     */
    default boolean isStructuredDocument() {
        return false;
    }

    /**
     * 获取当前阅读文档的总章节/文本块数量（未知返回 -1）。
     */
    default int getChapterCount() {
        return -1;
    }

    /**
     * 获取指定章节/块下的纯文本可译段落节点列表（用于中/高档精确上下文提取）。
     */
    @androidx.annotation.Nullable
    default java.util.List<io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode> getChapterParagraphs(int chapterOrBlockIndex) {
        return null;
    }

    /**
     * 高档模式下按前文与后文范围提取上下文区间（当 postScope != POST_CONTEXT_NONE 时自动涵盖目标区间及后文）。
     */
    @androidx.annotation.Nullable
    default String getHighTierContextRange(int startBlockIdx,
                                           int startCharOffsetInBlock,
                                           int endBlockIdx,
                                           int endCharOffsetInBlock,
                                           int preScope,
                                           int postScope) {
        return getPrecedingText(startBlockIdx, startCharOffsetInBlock, preScope);
    }

    /**
     * 同步上下文附带先前译文的配置参数。
     */
    default void syncTranslationContextSettings(boolean includePrev, int historyLimit) {
    }

    /**
     * 记录从本地缓存/数据库恢复的历史译文（受 historyLimit 上限约束）。
     */
    default void recordHistoricalTranslation(long globalOffset, int length, @androidx.annotation.Nullable String translation) {
    }

    /**
     * 记录本次会话新产出的译文
     */
    default void recordTranslation(long globalOffset, int length, String translation) {}
}
