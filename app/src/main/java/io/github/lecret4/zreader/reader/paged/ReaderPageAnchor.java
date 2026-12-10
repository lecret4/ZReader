package io.github.lecret4.zreader.reader.paged;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * Unambiguous logical reading anchor within either PlainText or AO3 content.
 * Survives font size, margin, theme, translation toggle, and reflow changes.
 */
public final class ReaderPageAnchor implements Comparable<ReaderPageAnchor> {

    public static final int PART_DEFAULT = 0;
    public static final int PART_PLAIN_HEADER = 1;
    public static final int PART_PLAIN_BODY = 2;
    public static final int PART_PLAIN_DIVIDER = 3;
    public static final int PART_SOURCE = 4;
    public static final int PART_LOADING = 5;
    public static final int PART_TARGET = 6;
    public static final int PART_QUOTE_ITEM = 7;
    public static final int PART_TAGS_ROW = 8;
    public static final int PART_FEEDBACK_ACTION = 9;
    public static final int PART_FEEDBACK_STREAM_HEADER = 10;
    public static final int PART_FEEDBACK_COMMENT = 11;
    public static final int PART_FEEDBACK_FOOTER = 12;

    public final boolean isAo3;
    /** For AO3: chapterIndex; for PlainText: blockIndex. */
    public final int primaryIndex;
    /** For AO3: nodeIndex inside chapter; for PlainText: paragraphIndex in bilingual mode or 0. */
    public final int secondaryIndex;
    public final int subPart;
    /** For multi-item nodes (quote item idx, tag row idx, feedback comment slice idx). */
    public final int subItemIndex;
    public final int charOffset;
    public final long globalCharOffset;

    public ReaderPageAnchor(boolean isAo3,
                            int primaryIndex,
                            int secondaryIndex,
                            int subPart,
                            int subItemIndex,
                            int charOffset,
                            long globalCharOffset) {
        this.isAo3 = isAo3;
        this.primaryIndex = Math.max(0, primaryIndex);
        this.secondaryIndex = Math.max(0, secondaryIndex);
        this.subPart = subPart;
        this.subItemIndex = Math.max(0, subItemIndex);
        this.charOffset = Math.max(0, charOffset);
        this.globalCharOffset = Math.max(0L, globalCharOffset);
    }

    public static ReaderPageAnchor forAo3Node(int chapterIndex, int nodeIndex, int subPart,
                                            int subItemIndex, int charOffset, long globalCharOffset) {
        return new ReaderPageAnchor(true, chapterIndex, nodeIndex, subPart, subItemIndex, charOffset, globalCharOffset);
    }

    public static ReaderPageAnchor forPlainText(int blockIndex, int paraIndex, int subPart,
                                              int charOffset, long globalCharOffset) {
        return new ReaderPageAnchor(false, blockIndex, paraIndex, subPart, 0, charOffset, globalCharOffset);
    }

    @Override
    public int compareTo(@Nullable ReaderPageAnchor other) {
        if (other == null) return 1;
        int c = Integer.compare(this.primaryIndex, other.primaryIndex);
        if (c != 0) return c;
        c = Integer.compare(this.secondaryIndex, other.secondaryIndex);
        if (c != 0) return c;
        c = Integer.compare(this.subPart, other.subPart);
        if (c != 0) return c;
        c = Integer.compare(this.subItemIndex, other.subItemIndex);
        if (c != 0) return c;
        return Integer.compare(this.charOffset, other.charOffset);
    }

    public boolean isSameNodeOrBlock(@Nullable ReaderPageAnchor other) {
        if (other == null) return false;
        return this.isAo3 == other.isAo3
                && this.primaryIndex == other.primaryIndex
                && (!this.isAo3 || this.secondaryIndex == other.secondaryIndex);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReaderPageAnchor)) return false;
        ReaderPageAnchor that = (ReaderPageAnchor) o;
        return isAo3 == that.isAo3
                && primaryIndex == that.primaryIndex
                && secondaryIndex == that.secondaryIndex
                && subPart == that.subPart
                && subItemIndex == that.subItemIndex
                && charOffset == that.charOffset;
    }

    @Override
    public int hashCode() {
        return Objects.hash(isAo3, primaryIndex, secondaryIndex, subPart, subItemIndex, charOffset);
    }

    @NonNull
    @Override
    public String toString() {
        return "ReaderPageAnchor{" +
                "ao3=" + isAo3 +
                ", p=" + primaryIndex +
                ", s=" + secondaryIndex +
                ", part=" + subPart +
                ", item=" + subItemIndex +
                ", ch=" + charOffset +
                ", g=" + globalCharOffset +
                '}';
    }
}
