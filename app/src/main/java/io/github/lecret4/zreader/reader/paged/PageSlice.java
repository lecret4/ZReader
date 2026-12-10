package io.github.lecret4.zreader.reader.paged;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3QuoteHelper;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.data.ReaderBlock;

import java.util.List;

/**
 * Atomic or sub-divided slice placed vertically inside a {@link ReaderPage}.
 */
public abstract class PageSlice {

    public final int chapterIndex;
    public final int adapterPosition;
    public final int paraIndex;
    public final long startGlobalOffset;
    public final long endGlobalOffset;
    @NonNull
    public final ReaderPageAnchor startAnchor;
    public final int measuredHeightPx;

    protected PageSlice(int chapterIndex,
                        int adapterPosition,
                        int paraIndex,
                        long startGlobalOffset,
                        long endGlobalOffset,
                        @NonNull ReaderPageAnchor startAnchor,
                        int measuredHeightPx) {
        this.chapterIndex = Math.max(0, chapterIndex);
        this.adapterPosition = adapterPosition;
        this.paraIndex = paraIndex;
        this.startGlobalOffset = Math.max(0L, startGlobalOffset);
        this.endGlobalOffset = Math.max(this.startGlobalOffset, endGlobalOffset);
        this.startAnchor = startAnchor;
        this.measuredHeightPx = Math.max(0, measuredHeightPx);
    }

    public static final class PlainTextHeaderSlice extends PageSlice {
        @NonNull
        public final ReaderBlock block;
        @NonNull
        public final String title;
        public final int padTopPx;

        public PlainTextHeaderSlice(int chapterIndex, int blockIndex, @NonNull ReaderBlock block,
                                    @NonNull String title, int padTopPx, int measuredHeightPx) {
            super(chapterIndex, blockIndex, -1, block.getStartOffset(), block.getStartOffset(),
                    ReaderPageAnchor.forPlainText(blockIndex, 0, ReaderPageAnchor.PART_PLAIN_HEADER, 0, block.getStartOffset()),
                    measuredHeightPx);
            this.block = block;
            this.title = title;
            this.padTopPx = padTopPx;
        }
    }

    public static final class PlainTextBodySlice extends PageSlice {
        @NonNull
        public final ReaderBlock block;
        @NonNull
        public final CharSequence displayContent;
        public final int charStart;
        public final int charEnd;
        public final boolean trailingContinuation;
        public final boolean applyParagraphSpacing;

        public PlainTextBodySlice(int chapterIndex, int blockIndex, @NonNull ReaderBlock block,
                                  @NonNull CharSequence displayContent, int charStart, int charEnd,
                                  boolean trailingContinuation, boolean applyParagraphSpacing,
                                  long startGlobalOffset, long endGlobalOffset, int measuredHeightPx) {
            super(chapterIndex, blockIndex, -1, startGlobalOffset, endGlobalOffset,
                    ReaderPageAnchor.forPlainText(blockIndex, 0, ReaderPageAnchor.PART_PLAIN_BODY, charStart, startGlobalOffset),
                    measuredHeightPx);
            this.block = block;
            this.displayContent = displayContent;
            this.charStart = charStart;
            this.charEnd = charEnd;
            this.trailingContinuation = trailingContinuation;
            this.applyParagraphSpacing = applyParagraphSpacing;
        }
    }

    public static final class PlainTextDividerSlice extends PageSlice {
        public final int padBottomPx;

        public PlainTextDividerSlice(int chapterIndex, int blockIndex, long offset, int padBottomPx, int measuredHeightPx) {
            super(chapterIndex, blockIndex, -1, offset, offset,
                    ReaderPageAnchor.forPlainText(blockIndex, 0, ReaderPageAnchor.PART_PLAIN_DIVIDER, 0, offset),
                    measuredHeightPx);
            this.padBottomPx = padBottomPx;
        }
    }

    public static final class Ao3AtomicSlice extends PageSlice {
        @NonNull
        public final Ao3Node node;
        public final boolean hasNextBodyNode;

        public Ao3AtomicSlice(@NonNull Ao3Node node, int adapterPos, boolean hasNextBodyNode, int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(), ReaderPageAnchor.PART_DEFAULT, 0, 0, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.hasNextBodyNode = hasNextBodyNode;
        }
    }

    public static final class Ao3ParagraphTextSlice extends PageSlice {
        @NonNull
        public final Ao3ParagraphNode node;
        public final boolean isAo3Doc;
        public final boolean isSource;
        @NonNull
        public final CharSequence fullStyledText;
        public final int charStart;
        public final int charEnd;
        public final int bottomGapPx;
        public final boolean isLastSliceOfNode;

        public Ao3ParagraphTextSlice(@NonNull Ao3ParagraphNode node,
                                     boolean isAo3Doc,
                                     int chapterIndex,
                                     int adapterPos,
                                     int paraIndex,
                                     boolean isSource,
                                     @NonNull CharSequence fullStyledText,
                                     int charStart,
                                     int charEnd,
                                     int bottomGapPx,
                                     boolean isLastSliceOfNode,
                                     long startGlobalOffset,
                                     long endGlobalOffset,
                                     int measuredHeightPx) {
            super(chapterIndex, adapterPos, paraIndex, startGlobalOffset, endGlobalOffset,
                    isAo3Doc
                            ? ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            isSource ? ReaderPageAnchor.PART_SOURCE : ReaderPageAnchor.PART_TARGET, 0, charStart, startGlobalOffset)
                            : ReaderPageAnchor.forPlainText(adapterPos, paraIndex,
                            isSource ? ReaderPageAnchor.PART_SOURCE : ReaderPageAnchor.PART_TARGET, charStart, startGlobalOffset),
                    measuredHeightPx);
            this.node = node;
            this.isAo3Doc = isAo3Doc;
            this.isSource = isSource;
            this.fullStyledText = fullStyledText;
            this.charStart = charStart;
            this.charEnd = charEnd;
            this.bottomGapPx = bottomGapPx;
            this.isLastSliceOfNode = isLastSliceOfNode;
        }
    }

    public static final class Ao3ParagraphStatusSlice extends PageSlice {
        public enum Kind {
            BLANK_LINE,
            LOADING,
            ERROR
        }

        @NonNull
        public final Ao3ParagraphNode node;
        public final boolean isAo3Doc;
        @NonNull
        public final Kind kind;
        public final int topGapPx;
        public final int bottomGapPx;

        public Ao3ParagraphStatusSlice(@NonNull Ao3ParagraphNode node,
                                       boolean isAo3Doc,
                                       int chapterIndex,
                                       int adapterPos,
                                       int paraIndex,
                                       @NonNull Kind kind,
                                       int topGapPx,
                                       int bottomGapPx,
                                       long globalOffset,
                                       int measuredHeightPx) {
            super(chapterIndex, adapterPos, paraIndex, globalOffset, globalOffset,
                    isAo3Doc
                            ? ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(), ReaderPageAnchor.PART_LOADING, 0, 0, globalOffset)
                            : ReaderPageAnchor.forPlainText(adapterPos, paraIndex, ReaderPageAnchor.PART_LOADING, 0, globalOffset),
                    measuredHeightPx);
            this.node = node;
            this.isAo3Doc = isAo3Doc;
            this.kind = kind;
            this.topGapPx = topGapPx;
            this.bottomGapPx = bottomGapPx;
        }
    }

    public static final class Ao3QuoteSlice extends PageSlice {
        @NonNull
        public final Ao3Node node;
        @Nullable
        public final CharSequence quoteTitle;
        public final boolean showTitle;
        @NonNull
        public final List<Ao3QuoteHelper.QuoteSliceItem> items;
        public final int padTopPx;
        public final int padBottomPx;

        public Ao3QuoteSlice(@NonNull Ao3Node node,
                             int adapterPos,
                             @Nullable CharSequence quoteTitle,
                             boolean showTitle,
                             @NonNull List<Ao3QuoteHelper.QuoteSliceItem> items,
                             int padTopPx,
                             int padBottomPx,
                             int firstItemIndex,
                             int firstCharOffset,
                             int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_QUOTE_ITEM, firstItemIndex, firstCharOffset, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.quoteTitle = quoteTitle;
            this.showTitle = showTitle;
            this.items = items;
            this.padTopPx = padTopPx;
            this.padBottomPx = padBottomPx;
        }
    }

    public static final class Ao3TagsSlice extends PageSlice {
        @NonNull
        public final Ao3TagsNode node;
        @NonNull
        public final List<Ao3TagsNode.TagRowSliceSpec> rowSlices;
        public final boolean isFirstSlice;
        public final boolean isLastSlice;
        public final boolean showErrorBanner;

        public Ao3TagsSlice(@NonNull Ao3TagsNode node,
                            int adapterPos,
                            @NonNull List<Ao3TagsNode.TagRowSliceSpec> rowSlices,
                            boolean isFirstSlice,
                            boolean isLastSlice,
                            boolean showErrorBanner,
                            int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_TAGS_ROW,
                            rowSlices.isEmpty() ? 0 : rowSlices.get(0).rowIndex,
                            rowSlices.isEmpty() ? 0 : Math.max(0, rowSlices.get(0).ddCharStart),
                            node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.rowSlices = rowSlices;
            this.isFirstSlice = isFirstSlice;
            this.isLastSlice = isLastSlice;
            this.showErrorBanner = showErrorBanner;
        }
    }

    public static final class Ao3FeedbackActionSlice extends PageSlice {
        @NonNull
        public final Ao3ChapterFeedbackNode node;
        public final boolean compactTopOnly;

        public Ao3FeedbackActionSlice(@NonNull Ao3ChapterFeedbackNode node, int adapterPos,
                                      boolean compactTopOnly, int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_FEEDBACK_ACTION, 0, 0, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.compactTopOnly = compactTopOnly;
        }
    }

    public static final class Ao3FeedbackStreamHeaderSlice extends PageSlice {
        @NonNull
        public final Ao3ChapterFeedbackNode node;

        public Ao3FeedbackStreamHeaderSlice(@NonNull Ao3ChapterFeedbackNode node, int adapterPos, int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_FEEDBACK_STREAM_HEADER, 0, 0, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
        }
    }

    public static final class Ao3FeedbackCommentSlice extends PageSlice {
        @NonNull
        public final Ao3ChapterFeedbackNode node;
        @NonNull
        public final Ao3ChapterFeedbackNode.CommentSliceInfo commentInfo;
        public final int commentIndex;

        public Ao3FeedbackCommentSlice(@NonNull Ao3ChapterFeedbackNode node, int adapterPos,
                                       @NonNull Ao3ChapterFeedbackNode.CommentSliceInfo commentInfo,
                                       int commentIndex, int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_FEEDBACK_COMMENT, commentIndex, 0, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.commentInfo = commentInfo;
            this.commentIndex = commentIndex;
        }
    }

    public static final class Ao3FeedbackFooterSlice extends PageSlice {
        @NonNull
        public final Ao3ChapterFeedbackNode node;
        public final boolean showErrorBanner;
        @NonNull
        public final Ao3ChapterFeedbackNode.FeedbackExpandedPlan plan;

        public Ao3FeedbackFooterSlice(@NonNull Ao3ChapterFeedbackNode node, int adapterPos,
                                      boolean showErrorBanner,
                                      @NonNull Ao3ChapterFeedbackNode.FeedbackExpandedPlan plan,
                                      int measuredHeightPx) {
            super(node.getChapterIndex(), adapterPos, -1, node.getStartOffset(), node.getEndOffset(),
                    ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(),
                            ReaderPageAnchor.PART_FEEDBACK_FOOTER, 0, 0, node.getStartOffset()),
                    measuredHeightPx);
            this.node = node;
            this.showErrorBanner = showErrorBanner;
            this.plan = plan;
        }
    }
}
