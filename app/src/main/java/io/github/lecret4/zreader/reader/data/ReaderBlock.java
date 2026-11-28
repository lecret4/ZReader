package io.github.lecret4.zreader.reader.data;

/**
 * 连续纵向拼接阅读模式下的视图切分块实体 (ReaderBlock)
 * 支持正文延迟加载与内存按需释放，避免大文件一次性在内存中创建所有块的正文字符串。
 */
public class ReaderBlock {

    private final int blockIndex;
    private final long startOffset;
    private final long endOffset;
    private CharSequence content;
    private final String headerTitle;
    private boolean isChapterEnd = false;
    private Document document;

    public ReaderBlock(int blockIndex, long startOffset, long endOffset, CharSequence content, String headerTitle) {
        this(blockIndex, startOffset, endOffset, content, headerTitle, false);
    }

    public ReaderBlock(int blockIndex, long startOffset, long endOffset, CharSequence content, String headerTitle, boolean isChapterEnd) {
        this.blockIndex = blockIndex;
        this.startOffset = startOffset;
        this.endOffset = endOffset;
        this.content = content;
        this.headerTitle = headerTitle;
        this.isChapterEnd = isChapterEnd;
    }

    public void setDocument(Document document) {
        this.document = document;
    }

    public Document getDocument() {
        return document;
    }

    public int getIndex() {
        return blockIndex;
    }

    public int getBlockIndex() {
        return blockIndex;
    }

    public long getStartOffset() {
        return startOffset;
    }

    public long getEndOffset() {
        return endOffset;
    }

    public long getLength() {
        return Math.max(0, endOffset - startOffset);
    }

    public boolean isContentLoaded() {
        return content != null;
    }

    public CharSequence getContent() {
        if (content == null && document != null && endOffset > startOffset) {
            try {
                content = document.getText(startOffset, endOffset);
            } catch (Exception e) {
                content = "";
            }
        }
        return content != null ? content : "";
    }

    public void setContent(CharSequence content) {
        this.content = content != null ? content : "";
    }

    /**
     * 释放块的正文缓存以节约内存，下次需要时将再次通过 Document 按需读取
     */
    public void releaseContent() {
        if (document != null) {
            this.content = null;
        }
    }

    public String getHeaderTitle() {
        return headerTitle;
    }

    public boolean isChapterEnd() {
        return isChapterEnd;
    }

    public void setChapterEnd(boolean chapterEnd) {
        isChapterEnd = chapterEnd;
    }
}
