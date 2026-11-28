package io.github.lecret4.zreader.reader.helper;

/**
 * 阅读器视口行级锚点数据模型 (ReaderAnchorModel)
 * 封装屏幕最上方有效段落的具象可视行信息，精确到单行文本与像素偏移，
 * 彻底避免段落整体“归正”引起的视口轻微跳动。
 */
public class ReaderAnchorModel {

    private final int chapterIndex;
    private final int paragraphIndex;
    private final int lineIndexInParagraph;
    private final int charOffsetInChapter;
    private final int lineOffsetY; // 该文本行顶部距离 RecyclerView 视口顶部的物理像素偏移 (lineTopOnScreen - rvTop)
    private final boolean isValid;
    private final int nodeType; // Ao3NodeType.ordinal() or -1 for standard
    private final int itemOffsetY; // 锚点 View 顶端距离 RecyclerView 视口顶部的物理像素偏移 (itemView.getTop() - rvTop)

    public ReaderAnchorModel(int chapterIndex, int paragraphIndex, int lineIndexInParagraph,
                             int charOffsetInChapter, int lineOffsetY, boolean isValid) {
        this(chapterIndex, paragraphIndex, lineIndexInParagraph, charOffsetInChapter, lineOffsetY, isValid, -1, lineOffsetY);
    }

    public ReaderAnchorModel(int chapterIndex, int paragraphIndex, int lineIndexInParagraph,
                             int charOffsetInChapter, int lineOffsetY, boolean isValid, int nodeType) {
        this(chapterIndex, paragraphIndex, lineIndexInParagraph, charOffsetInChapter, lineOffsetY, isValid, nodeType, lineOffsetY);
    }

    public ReaderAnchorModel(int chapterIndex, int paragraphIndex, int lineIndexInParagraph,
                             int charOffsetInChapter, int lineOffsetY, boolean isValid, int nodeType, int itemOffsetY) {
        this.chapterIndex = chapterIndex;
        this.paragraphIndex = paragraphIndex;
        this.lineIndexInParagraph = lineIndexInParagraph;
        this.charOffsetInChapter = charOffsetInChapter;
        this.lineOffsetY = lineOffsetY;
        this.isValid = isValid;
        this.nodeType = nodeType;
        this.itemOffsetY = itemOffsetY;
    }

    public static ReaderAnchorModel invalid() {
        return new ReaderAnchorModel(-1, -1, -1, 0, 0, false, -1, 0);
    }

    public int getChapterIndex() {
        return chapterIndex;
    }

    public int getParagraphIndex() {
        return paragraphIndex;
    }

    public int getLineIndexInParagraph() {
        return lineIndexInParagraph;
    }

    public int getCharOffsetInChapter() {
        return charOffsetInChapter;
    }

    public int getAnchorOffsetY() {
        return lineOffsetY;
    }

    public int getLineOffsetY() {
        return lineOffsetY;
    }

    public int getItemOffsetY() {
        return itemOffsetY;
    }

    public boolean isValid() {
        return isValid;
    }

    public int getNodeType() {
        return nodeType;
    }

    @Override
    public String toString() {
        return "ReaderAnchorModel{" +
                "chapterIndex=" + chapterIndex +
                ", paragraphIndex=" + paragraphIndex +
                ", lineIndexInParagraph=" + lineIndexInParagraph +
                ", charOffsetInChapter=" + charOffsetInChapter +
                ", lineOffsetY=" + lineOffsetY +
                ", isValid=" + isValid +
                ", nodeType=" + nodeType +
                '}';
    }
}
