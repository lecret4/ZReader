package io.github.lecret4.zreader.reader.paged;

import android.content.Context;
import android.graphics.Paint;
import android.os.Build;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterHeaderNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3DividerNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NodeType;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NotesNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3OriginNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3QuoteHelper;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SummaryNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TitleBylineNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ViewHolder;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Horizontal page layout & measurement engine.
 * Breaks PlainText blocks and heterogeneous AO3 nodes (including Ao3TagsNode, Ao3ChapterFeedbackNode,
 * Ao3SummaryNode, Ao3NotesNode, and Ao3ParagraphNode) into exact screen-sized {@link ReaderPage}s.
 */
public final class ReaderPagePaginator {

    private final Context context;
    private final LayoutInflater inflater;
    private final int viewportWidth;
    private final int pageContentHeight;
    private final Ao3TypographyStyler styler;
    @Nullable
    private final PlainTextRenderEngine.OnChapterActionListener actionListener;
    private final boolean isTranslationActive;

    private final TextView scratchBodyTv;
    private final TextView scratchQuoteOrigTv;
    private final TextView scratchQuoteTransTv;
    private final TextView scratchTagNormalTv;
    private final TextView scratchTagBoldTv;

    private final Map<Ao3NodeType, Ao3ViewHolder> scratchHolders = new EnumMap<>(Ao3NodeType.class);
    private Ao3ChapterFeedbackNode.FeedbackViewHolder scratchFeedbackHolder;
    private View scratchPlainHeaderView;
    private TextView scratchPlainHeaderTv;
    private View scratchPlainDividerView;

    public ReaderPagePaginator(@NonNull Context context,
                               int viewportWidth,
                               int pageContentHeight,
                               @NonNull Ao3TypographyStyler styler,
                               @Nullable PlainTextRenderEngine.OnChapterActionListener actionListener,
                               boolean isTranslationActive) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.viewportWidth = Math.max(1, viewportWidth);
        int safetyPx = Math.max(2, Math.round(2f * styler.density));
        this.pageContentHeight = Math.max(1, pageContentHeight - safetyPx);
        this.styler = styler;
        this.actionListener = actionListener;
        this.isTranslationActive = isTranslationActive;

        this.scratchBodyTv = new TextView(context);
        styler.applyBodyTypography(this.scratchBodyTv);

        this.scratchQuoteOrigTv = styler.createQuoteParagraphTextView(context, "", false, null);
        this.scratchQuoteTransTv = styler.createQuoteParagraphTextView(context, "", true, null);

        float tagSp = Math.max(13.0f, styler.baseFontSize * 0.81f);
        this.scratchTagNormalTv = new TextView(context);
        configureScratchTagTv(this.scratchTagNormalTv, tagSp, android.graphics.Typeface.NORMAL);
        this.scratchTagBoldTv = new TextView(context);
        configureScratchTagTv(this.scratchTagBoldTv, tagSp, android.graphics.Typeface.BOLD);
    }

    private void configureScratchTagTv(@NonNull TextView tv, float tagSp, int style) {
        tv.setIncludeFontPadding(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, tagSp);
        tv.setLineSpacing(0f, 1.44f);
        tv.setLetterSpacing(styler.letterSpacing);
        styler.applyTypeface(tv, style);
        Ao3ViewHolder.applyCleanTypography(tv);
    }

    public int getViewportWidth() {
        return viewportWidth;
    }

    public int getPageContentHeight() {
        return pageContentHeight;
    }

    // =========================================================================
    // Pure line-fitting math (package-private for direct unit testing)
    // =========================================================================

    /**
     * Given a StaticLayout's line tops and bottoms, returns the exclusive end line index
     * fitting inside {@code maxHeightPx} starting from {@code startLine}.
     * Always advances by at least 1 line if {@code guaranteeProgress} is true.
     */
    static int fitLinesInHeight(@NonNull int[] lineTops,
                                @NonNull int[] lineBottoms,
                                int startLine,
                                int maxHeightPx,
                                boolean guaranteeProgress) {
        int lineCount = Math.min(lineTops.length, lineBottoms.length);
        if (startLine < 0 || startLine >= lineCount) {
            return startLine;
        }
        int originTop = lineTops[startLine];
        int endLine = startLine;
        for (int l = startLine; l < lineCount; l++) {
            int used = lineBottoms[l] - originTop;
            if (used <= maxHeightPx) {
                endLine = l + 1;
            } else {
                break;
            }
        }
        if (endLine == startLine && guaranteeProgress) {
            endLine = startLine + 1;
        }
        return endLine;
    }

    @NonNull
    private static StaticLayout buildStaticLayout(@NonNull CharSequence text,
                                                  @NonNull TextPaint paint,
                                                  int widthPx,
                                                  float lineSpacingMultiplier) {
        StaticLayout.Builder builder = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, Math.max(1, widthPx))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, lineSpacingMultiplier)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUseLineSpacingFromFallbacks(true);
        }
        return builder.build();
    }

    @NonNull
    private static int[] extractLineTops(@NonNull Layout layout) {
        int count = layout.getLineCount();
        int[] tops = new int[count];
        for (int i = 0; i < count; i++) {
            tops[i] = layout.getLineTop(i);
        }
        return tops;
    }

    @NonNull
    private static int[] extractLineBottoms(@NonNull Layout layout) {
        int count = layout.getLineCount();
        int[] bottoms = new int[count];
        for (int i = 0; i < count; i++) {
            bottoms[i] = layout.getLineBottom(i);
        }
        return bottoms;
    }

    // =========================================================================
    // Page Builder Accumulator
    // =========================================================================

    private final class PageAccumulator {
        final List<ReaderPage> pages = new ArrayList<>();
        final List<PageSlice> currentSlices = new ArrayList<>();
        int usedHeight = 0;

        int remainingHeight() {
            return Math.max(0, pageContentHeight - usedHeight);
        }

        boolean isCurrentPageEmpty() {
            return currentSlices.isEmpty();
        }

        void addSlice(@NonNull PageSlice slice) {
            currentSlices.add(slice);
            usedHeight += slice.measuredHeightPx;
        }

        void flushPage() {
            if (currentSlices.isEmpty()) return;
            PageSlice first = currentSlices.get(0);
            PageSlice last = currentSlices.get(currentSlices.size() - 1);
            int firstPos = first.adapterPosition;
            int lastPos = last.adapterPosition;
            int firstPara = Integer.MAX_VALUE;
            int lastPara = -1;
            boolean scrollFallback = false;
            int totalH = 0;
            for (PageSlice s : currentSlices) {
                firstPos = Math.min(firstPos, s.adapterPosition);
                lastPos = Math.max(lastPos, s.adapterPosition);
                if (s.paraIndex >= 0) {
                    firstPara = Math.min(firstPara, s.paraIndex);
                    lastPara = Math.max(lastPara, s.paraIndex);
                }
                totalH += s.measuredHeightPx;
            }
            if (firstPara == Integer.MAX_VALUE) {
                firstPara = -1;
            }
            if (currentSlices.size() == 1 && totalH > pageContentHeight) {
                scrollFallback = true;
            }
            pages.add(new ReaderPage(
                    new ArrayList<>(currentSlices),
                    first.chapterIndex,
                    first.startGlobalOffset,
                    last.endGlobalOffset,
                    first.startAnchor,
                    firstPos,
                    lastPos,
                    firstPara,
                    lastPara,
                    scrollFallback
            ));
            currentSlices.clear();
            usedHeight = 0;
        }
    }

    // =========================================================================
    // PlainText Pagination
    // =========================================================================

    @NonNull
    public List<ReaderPage> paginatePlainText(@Nullable Document doc,
                                              @NonNull List<ReaderBlock> blocks,
                                              int startBlockIdx,
                                              int endBlockIdx,
                                              @Nullable TranslationCoordinator coordinator,
                                              @Nullable ReaderPageAnchor startFromAnchor,
                                              @Nullable ReaderPageAnchor stopBeforeAnchor) {
        PageAccumulator acc = new PageAccumulator();
        if (blocks.isEmpty()) {
            return acc.pages;
        }

        int safeStart = Math.max(0, startBlockIdx);
        int safeEnd = Math.min(blocks.size() - 1, endBlockIdx);
        if (startFromAnchor != null && !startFromAnchor.isAo3) {
            safeStart = Math.max(safeStart, startFromAnchor.primaryIndex);
        }

        int bodyWidth = Math.max(1, viewportWidth - 2 * styler.padH);
        boolean bilingual = isTranslationActive && coordinator != null && coordinator.isTranslationActive();

        for (int bIdx = safeStart; bIdx <= safeEnd; bIdx++) {
            ReaderBlock block = blocks.get(bIdx);
            if (block == null) continue;
            if (stopBeforeAnchor != null && !stopBeforeAnchor.isAo3 && bIdx > stopBeforeAnchor.primaryIndex) {
                break;
            }

            boolean isStartBlockForAnchor = (startFromAnchor != null && !startFromAnchor.isAo3 && bIdx == startFromAnchor.primaryIndex);
            boolean isStopBlockForAnchor = (stopBeforeAnchor != null && !stopBeforeAnchor.isAo3 && bIdx == stopBeforeAnchor.primaryIndex);

            int chapterIndex = (doc != null) ? doc.findChapterIndexByOffset(block.getStartOffset()) : 0;
            String title = block.getHeaderTitle();
            boolean hasHeader = title != null && !title.trim().isEmpty();

            // Page break before new chapter block (chapter > 0) when current page already has content
            if (hasHeader && bIdx > safeStart && !acc.isCurrentPageEmpty() && !isStartBlockForAnchor) {
                acc.flushPage();
            }

            // 1. Optional Chapter Header
            if (hasHeader) {
                boolean skipHeader = isStartBlockForAnchor && startFromAnchor.subPart > ReaderPageAnchor.PART_PLAIN_HEADER;
                boolean stopAtHeader = isStopBlockForAnchor && stopBeforeAnchor.subPart <= ReaderPageAnchor.PART_PLAIN_HEADER;
                if (stopAtHeader) {
                    break;
                }
                if (!skipHeader) {
                    int padTop = styler.dpToPx(28);
                    int headerH = measurePlainHeader(title, padTop);
                    if (!acc.isCurrentPageEmpty() && headerH > acc.remainingHeight()) {
                        acc.flushPage();
                    }
                    acc.addSlice(new PageSlice.PlainTextHeaderSlice(chapterIndex, bIdx, block, title, padTop, headerH));
                }
            }

            CharSequence rawContent = block.getContent();
            int titlePrefixLen = hasHeader ? PlainTextRenderEngine.getLeadingChapterTitleLength(rawContent, title) : 0;
            CharSequence displayContent = hasHeader
                    ? PlainTextRenderEngine.stripLeadingChapterTitle(rawContent, title)
                    : rawContent;
            if (displayContent == null) displayContent = "";

            if (bilingual) {
                String contentStr = displayContent.toString();
                List<Ao3ParagraphNode> paras = coordinator.getOrInitChapterParagraphs(bIdx, contentStr);
                if (paras != null && !paras.isEmpty()) {
                    int startPara = (isStartBlockForAnchor && startFromAnchor.subPart >= ReaderPageAnchor.PART_SOURCE)
                            ? Math.max(0, startFromAnchor.secondaryIndex)
                            : 0;
                    for (int pIdx = startPara; pIdx < paras.size(); pIdx++) {
                        Ao3ParagraphNode para = paras.get(pIdx);
                        if (isStopBlockForAnchor && stopBeforeAnchor.subPart >= ReaderPageAnchor.PART_SOURCE) {
                            if (pIdx > stopBeforeAnchor.secondaryIndex) {
                                acc.flushPage();
                                return acc.pages;
                            }
                        }
                        boolean reachedStop = layoutParagraphNode(
                                acc,
                                para,
                                false,
                                chapterIndex,
                                bIdx,
                                pIdx,
                                block.getStartOffset() + titlePrefixLen + para.getStartOffset(),
                                (pIdx < paras.size() - 1),
                                bodyWidth,
                                (isStartBlockForAnchor && pIdx == startPara) ? startFromAnchor : null,
                                (isStopBlockForAnchor && pIdx == stopBeforeAnchor.secondaryIndex) ? stopBeforeAnchor : null
                        );
                        if (reachedStop) {
                            acc.flushPage();
                            return acc.pages;
                        }
                    }
                }
            } else {
                boolean skipBody = isStartBlockForAnchor && startFromAnchor.subPart > ReaderPageAnchor.PART_PLAIN_BODY;
                boolean stopAtBody = isStopBlockForAnchor && stopBeforeAnchor.subPart < ReaderPageAnchor.PART_PLAIN_BODY;
                if (stopAtBody) {
                    break;
                }
                if (!skipBody && displayContent.length() > 0) {
                    int startChar = (isStartBlockForAnchor && startFromAnchor.subPart == ReaderPageAnchor.PART_PLAIN_BODY)
                            ? startFromAnchor.charOffset
                            : 0;
                    int stopChar = (isStopBlockForAnchor && stopBeforeAnchor.subPart == ReaderPageAnchor.PART_PLAIN_BODY)
                            ? stopBeforeAnchor.charOffset
                            : displayContent.length();

                    boolean reachedStop = layoutPlainTextBody(
                            acc,
                            doc,
                            bIdx,
                            block,
                            titlePrefixLen,
                            displayContent,
                            bodyWidth,
                            startChar,
                            stopChar
                    );
                    if (reachedStop) {
                        acc.flushPage();
                        return acc.pages;
                    }
                }
            }

            // 3. Optional Chapter End Divider
            if (block.isChapterEnd() && bIdx < blocks.size() - 1) {
                boolean stopAtDiv = isStopBlockForAnchor && stopBeforeAnchor.subPart <= ReaderPageAnchor.PART_PLAIN_DIVIDER;
                if (stopAtDiv) {
                    break;
                }
                boolean skipDiv = isStartBlockForAnchor && startFromAnchor.subPart > ReaderPageAnchor.PART_PLAIN_DIVIDER;
                if (!skipDiv) {
                    int padBottom = styler.dpToPx(32);
                    int divH = measurePlainDivider(padBottom);
                    if (!acc.isCurrentPageEmpty() && divH > acc.remainingHeight()) {
                        acc.flushPage();
                    }
                    acc.addSlice(new PageSlice.PlainTextDividerSlice(
                            chapterIndex, bIdx, block.getEndOffset(), padBottom, divH));
                }
            }
        }

        acc.flushPage();
        return acc.pages;
    }

    private boolean layoutPlainTextBody(@NonNull PageAccumulator acc,
                                        @Nullable Document doc,
                                        int blockIndex,
                                        @NonNull ReaderBlock block,
                                        int titlePrefixLen,
                                        @NonNull CharSequence displayContent,
                                        int bodyWidth,
                                        int startChar,
                                        int stopCharLimit) {
        if (startChar >= stopCharLimit || startChar >= displayContent.length()) {
            return stopCharLimit < displayContent.length();
        }
        int spacingPx = (styler.hasSettings && styler.paraSpacing > 0) ? styler.dpToPx(styler.paraSpacing) : 0;
        CharSequence layoutText = displayContent;
        if (spacingPx > 0) {
            SpannableString sp = new SpannableString(displayContent);
            sp.setSpan(new NewlineOnlyParagraphSpacingSpan(spacingPx), 0, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            layoutText = sp;
        }

        StaticLayout layout = buildStaticLayout(layoutText, scratchBodyTv.getPaint(), bodyWidth, styler.lineSpacing);
        int lineCount = layout.getLineCount();
        if (lineCount == 0) return false;

        int[] lineTops = extractLineTops(layout);
        int[] lineBottoms = extractLineBottoms(layout);

        int startLine = layout.getLineForOffset(Math.max(0, Math.min(startChar, displayContent.length())));
        int stopLineLimit = (stopCharLimit < displayContent.length())
                ? layout.getLineForOffset(Math.max(0, stopCharLimit))
                : lineCount;

        int curLine = startLine;
        while (curLine < stopLineLimit) {
            int remH = acc.remainingHeight();
            int endLine = fitLinesInHeight(lineTops, lineBottoms, curLine, remH, acc.isCurrentPageEmpty());
            endLine = Math.min(endLine, stopLineLimit);
            if (endLine <= curLine) {
                acc.flushPage();
                continue;
            }
            int sliceCharStart = layout.getLineStart(curLine);
            int sliceCharEnd = layout.getLineEnd(endLine - 1);
            int sliceHeight = Math.max(1, lineBottoms[endLine - 1] - lineTops[curLine]);
            boolean trailingCont = (sliceCharEnd < displayContent.length())
                    && (sliceCharEnd > 0 && displayContent.charAt(sliceCharEnd - 1) != '\n');

            long startG = block.getStartOffset() + titlePrefixLen + sliceCharStart;
            long endG = block.getStartOffset() + titlePrefixLen + sliceCharEnd;
            int chapIdx = (doc != null) ? doc.findChapterIndexByOffset(startG) : 0;

            acc.addSlice(new PageSlice.PlainTextBodySlice(
                    chapIdx,
                    blockIndex,
                    block,
                    displayContent,
                    sliceCharStart,
                    sliceCharEnd,
                    trailingCont,
                    spacingPx > 0,
                    startG,
                    endG,
                    sliceHeight
            ));

            curLine = endLine;
            if (curLine < stopLineLimit) {
                acc.flushPage();
            }
        }
        return stopCharLimit < displayContent.length();
    }

    // =========================================================================
    // AO3 Heterogeneous Node Pagination
    // =========================================================================

    @NonNull
    public List<ReaderPage> paginateAo3Nodes(@NonNull List<Ao3Node> nodes,
                                             int startPos,
                                             int endPos,
                                             @Nullable ReaderPageAnchor startFromAnchor,
                                             @Nullable ReaderPageAnchor stopBeforeAnchor) {
        PageAccumulator acc = new PageAccumulator();
        if (nodes.isEmpty()) {
            return acc.pages;
        }

        int safeStart = Math.max(0, startPos);
        int safeEnd = Math.min(nodes.size() - 1, endPos);
        int bodyWidth = Math.max(1, viewportWidth - 2 * styler.padH);

        for (int pos = safeStart; pos <= safeEnd; pos++) {
            Ao3Node node = nodes.get(pos);
            if (node == null) continue;

            if (startFromAnchor != null && startFromAnchor.isAo3) {
                int cmp = compareNodeToAnchor(node, startFromAnchor);
                if (cmp < 0) continue;
            }
            if (stopBeforeAnchor != null && stopBeforeAnchor.isAo3) {
                int cmp = compareNodeToAnchor(node, stopBeforeAnchor);
                if (cmp > 0) {
                    break;
                }
            }

            boolean isStartNode = (startFromAnchor != null && startFromAnchor.isAo3
                    && node.getChapterIndex() == startFromAnchor.primaryIndex
                    && node.getNodeIndex() == startFromAnchor.secondaryIndex);
            boolean isStopNode = (stopBeforeAnchor != null && stopBeforeAnchor.isAo3
                    && node.getChapterIndex() == stopBeforeAnchor.primaryIndex
                    && node.getNodeIndex() == stopBeforeAnchor.secondaryIndex);

            if (isStopNode && stopBeforeAnchor.subPart == ReaderPageAnchor.PART_DEFAULT
                    && stopBeforeAnchor.subItemIndex == 0 && stopBeforeAnchor.charOffset == 0) {
                break;
            }

            boolean hasNextBodyNode = node.isBodyNode()
                    && (pos + 1 < nodes.size())
                    && nodes.get(pos + 1).isBodyNode();

            Ao3NodeType type = node.getNodeType();

            // Clean page break at chapter header (chapter > 0 or when page already has content)
            if (type == Ao3NodeType.CHAPTER_HEADER && node.getChapterIndex() > 0 && !acc.isCurrentPageEmpty() && !isStartNode) {
                acc.flushPage();
            }

            switch (type) {
                case PARAGRAPH: {
                    Ao3ParagraphNode pNode = (Ao3ParagraphNode) node;
                    boolean reachedStop = layoutParagraphNode(
                            acc,
                            pNode,
                            true,
                            pNode.getChapterIndex(),
                            pos,
                            pNode.getNodeIndex(),
                            pNode.getStartOffset(),
                            hasNextBodyNode,
                            bodyWidth,
                            isStartNode ? startFromAnchor : null,
                            isStopNode ? stopBeforeAnchor : null
                    );
                    if (reachedStop) {
                        acc.flushPage();
                        return acc.pages;
                    }
                    break;
                }
                case TAGS: {
                    Ao3TagsNode tagsNode = (Ao3TagsNode) node;
                    boolean reachedStop = layoutTagsNode(
                            acc,
                            tagsNode,
                            pos,
                            isStartNode ? startFromAnchor : null,
                            isStopNode ? stopBeforeAnchor : null
                    );
                    if (reachedStop) {
                        acc.flushPage();
                        return acc.pages;
                    }
                    break;
                }
                case SUMMARY:
                case PREFACE_NOTES:
                case CHAPTER_NOTES:
                case ENDNOTES: {
                    boolean reachedStop = layoutQuoteNode(
                            acc,
                            node,
                            pos,
                            hasNextBodyNode,
                            isStartNode ? startFromAnchor : null,
                            isStopNode ? stopBeforeAnchor : null
                    );
                    if (reachedStop) {
                        acc.flushPage();
                        return acc.pages;
                    }
                    break;
                }
                case CHAPTER_FEEDBACK: {
                    Ao3ChapterFeedbackNode fbNode = (Ao3ChapterFeedbackNode) node;
                    boolean reachedStop = layoutFeedbackNode(
                            acc,
                            fbNode,
                            pos,
                            isStartNode ? startFromAnchor : null,
                            isStopNode ? stopBeforeAnchor : null
                    );
                    if (reachedStop) {
                        acc.flushPage();
                        return acc.pages;
                    }
                    break;
                }
                default: {
                    // ORIGIN, TITLE_BYLINE, CHAPTER_HEADER, DIVIDER, AFTERWORD
                    if (isStopNode) {
                        acc.flushPage();
                        return acc.pages;
                    }
                    int measuredH = measureAtomicAo3Node(node, hasNextBodyNode);
                    if (!acc.isCurrentPageEmpty() && measuredH > acc.remainingHeight()) {
                        acc.flushPage();
                    }
                    acc.addSlice(new PageSlice.Ao3AtomicSlice(node, pos, hasNextBodyNode, measuredH));
                    break;
                }
            }
        }

        acc.flushPage();
        return acc.pages;
    }

    private static int compareNodeToAnchor(@NonNull Ao3Node node, @NonNull ReaderPageAnchor anchor) {
        int c = Integer.compare(node.getChapterIndex(), anchor.primaryIndex);
        if (c != 0) return c;
        return Integer.compare(node.getNodeIndex(), anchor.secondaryIndex);
    }

    // =========================================================================
    // 1. Ao3ParagraphNode Layout (shared by AO3 & PlainText Bilingual)
    // =========================================================================

    private boolean layoutParagraphNode(@NonNull PageAccumulator acc,
                                        @NonNull Ao3ParagraphNode node,
                                        boolean isAo3Doc,
                                        int chapterIndex,
                                        int adapterPos,
                                        int paraIndex,
                                        long baseGlobalOffset,
                                        boolean hasNextBodyNode,
                                        int bodyWidth,
                                        @Nullable ReaderPageAnchor startAnchor,
                                        @Nullable ReaderPageAnchor stopAnchor) {
        if (!isAo3Doc && node.isBlankLine()) {
            if (stopAnchor != null) return true;
            Paint.FontMetricsInt fm = scratchBodyTv.getPaint().getFontMetricsInt();
            int fontLineHeight = Math.max(1, fm.bottom - fm.top);
            int blankH = Math.round(fontLineHeight * styler.lineSpacing);
            if (!acc.isCurrentPageEmpty() && blankH > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3ParagraphStatusSlice(
                    node, false, chapterIndex, adapterPos, paraIndex,
                    PageSlice.Ao3ParagraphStatusSlice.Kind.BLANK_LINE, 0, 0, baseGlobalOffset, blankH));
            return false;
        }

        boolean bodyEnabled = isTranslationActive && (!isAo3Doc || styler.bodyEnabled);
        CharSequence transRaw = (bodyEnabled && node.getTranslationData() != null)
                ? node.getTranslationData().getText() : null;
        boolean hasTrans = Ao3Node.Data.hasValidTranslation(transRaw);
        boolean bilingual = !isAo3Doc || styler.bodyBilingual;
        boolean isTranslating = bodyEnabled && node.isTranslating() && !hasTrans;
        boolean isError = bodyEnabled && node.isError();

        boolean showSource = !hasTrans || isError || bilingual;
        boolean showLoading = isTranslating;
        boolean showError = isError;
        boolean showTarget = hasTrans && !isError;

        Paint.FontMetricsInt fm = scratchBodyTv.getPaint().getFontMetricsInt();
        int paraGapPx = isAo3Doc
                ? (hasNextBodyNode ? styler.calculateParagraphGapPx(fm) : 0)
                : (Math.max(0, Math.round(Math.max(1, fm.bottom - fm.top) * (styler.lineSpacing - 1.0f))) + styler.dpToPx(styler.paraSpacing));

        int startPart = (startAnchor != null) ? startAnchor.subPart : ReaderPageAnchor.PART_SOURCE;

        // A. Source Text
        if (showSource && startPart <= ReaderPageAnchor.PART_SOURCE) {
            if (stopAnchor != null && stopAnchor.subPart < ReaderPageAnchor.PART_SOURCE) {
                return true;
            }
            CharSequence sourceStyled = isAo3Doc
                    ? styler.renderOriginalText(node.getOriginalData().getText())
                    : node.getOriginalText();
            int betweenGap = 0;
            if (bilingual && showTarget) {
                betweenGap = styler.origTransGapPx;
            } else if (showLoading) {
                betweenGap = bilingual ? styler.origTransGapPx : Math.max(styler.dpToPx(4), styler.origTransGapPx);
            } else if (showError) {
                betweenGap = Math.max(styler.dpToPx(4), styler.origTransGapPx);
            } else {
                betweenGap = paraGapPx;
            }
            int sChar = (startAnchor != null && startAnchor.subPart == ReaderPageAnchor.PART_SOURCE) ? startAnchor.charOffset : 0;
            int eCharLimit = (stopAnchor != null && stopAnchor.subPart == ReaderPageAnchor.PART_SOURCE) ? stopAnchor.charOffset : sourceStyled.length();

            boolean stopped = layoutParagraphText(
                    acc, node, isAo3Doc, chapterIndex, adapterPos, paraIndex, true,
                    sourceStyled, bodyWidth, betweenGap, !showLoading && !showError && !showTarget,
                    baseGlobalOffset, sChar, eCharLimit
            );
            if (stopped) return true;
        }

        // B. Loading / Error Indicator
        if ((showLoading || showError) && startPart <= ReaderPageAnchor.PART_LOADING) {
            if (stopAnchor != null && stopAnchor.subPart <= ReaderPageAnchor.PART_LOADING) {
                return true;
            }
            int topGap = showSource ? 0 : Math.max(styler.dpToPx(4), styler.origTransGapPx);
            int statusBottomGap = showTarget ? 0 : paraGapPx;
            int widgetH = showLoading ? styler.dpToPx(18) : styler.dpToPx(24);
            int totalH = topGap + widgetH + statusBottomGap;
            if (!acc.isCurrentPageEmpty() && totalH > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3ParagraphStatusSlice(
                    node, isAo3Doc, chapterIndex, adapterPos, paraIndex,
                    showLoading ? PageSlice.Ao3ParagraphStatusSlice.Kind.LOADING : PageSlice.Ao3ParagraphStatusSlice.Kind.ERROR,
                    topGap, statusBottomGap, baseGlobalOffset, totalH));
        }

        // C. Target Text
        if (showTarget && startPart <= ReaderPageAnchor.PART_TARGET) {
            if (stopAnchor != null && stopAnchor.subPart < ReaderPageAnchor.PART_TARGET) {
                return true;
            }
            CharSequence targetStyled = isAo3Doc
                    ? styler.renderTranslatedText(transRaw, styler.retainedStyleMask)
                    : transRaw;
            if (targetStyled == null) targetStyled = "";
            int sChar = (startAnchor != null && startAnchor.subPart == ReaderPageAnchor.PART_TARGET) ? startAnchor.charOffset : 0;
            int eCharLimit = (stopAnchor != null && stopAnchor.subPart == ReaderPageAnchor.PART_TARGET) ? stopAnchor.charOffset : targetStyled.length();

            boolean stopped = layoutParagraphText(
                    acc, node, isAo3Doc, chapterIndex, adapterPos, paraIndex, false,
                    targetStyled, bodyWidth, paraGapPx, true,
                    baseGlobalOffset, sChar, eCharLimit
            );
            if (stopped) return true;
        }

        return false;
    }

    private boolean layoutParagraphText(@NonNull PageAccumulator acc,
                                        @NonNull Ao3ParagraphNode node,
                                        boolean isAo3Doc,
                                        int chapterIndex,
                                        int adapterPos,
                                        int paraIndex,
                                        boolean isSource,
                                        @NonNull CharSequence text,
                                        int bodyWidth,
                                        int finalBottomGapPx,
                                        boolean isEndOfNode,
                                        long baseGlobalOffset,
                                        int startChar,
                                        int stopCharLimit) {
        if (text.length() == 0) {
            return stopCharLimit < 0;
        }
        if (startChar >= stopCharLimit) {
            return stopCharLimit < text.length();
        }
        StaticLayout layout = buildStaticLayout(text, scratchBodyTv.getPaint(), bodyWidth, styler.lineSpacing);
        int lineCount = layout.getLineCount();
        if (lineCount == 0) return false;

        int[] lineTops = extractLineTops(layout);
        int[] lineBottoms = extractLineBottoms(layout);
        int startLine = layout.getLineForOffset(Math.max(0, Math.min(startChar, text.length())));
        int stopLineLimit = (stopCharLimit < text.length())
                ? layout.getLineForOffset(Math.max(0, stopCharLimit))
                : lineCount;

        int curLine = startLine;
        while (curLine < stopLineLimit) {
            int remH = acc.remainingHeight();
            int endLine = fitLinesInHeight(lineTops, lineBottoms, curLine, remH, acc.isCurrentPageEmpty());
            endLine = Math.min(endLine, stopLineLimit);
            if (endLine <= curLine) {
                acc.flushPage();
                continue;
            }
            boolean isNodeTextTail = (endLine == lineCount);
            int textH = Math.max(1, lineBottoms[endLine - 1] - lineTops[curLine]);
            int gap = isNodeTextTail ? finalBottomGapPx : 0;

            // If adding the bottom gap makes it exceed remH and we have more content, trim gap on page break
            if (!isNodeTextTail) {
                gap = 0;
            } else if (textH + gap > remH && !acc.isCurrentPageEmpty()) {
                // Text fits, gap doesn't quite fit cleanly — keep gap=0 at page bottom, page breaks after
                gap = Math.max(0, remH - textH);
            }

            int sliceCharStart = layout.getLineStart(curLine);
            int sliceCharEnd = layout.getLineEnd(endLine - 1);
            long nodeLen = Math.max(0L, node.getEndOffset() - node.getStartOffset());
            long startG = isAo3Doc
                    ? (node.getStartOffset() + (text.length() > 0 ? (nodeLen * sliceCharStart / text.length()) : 0L))
                    : (baseGlobalOffset + sliceCharStart);
            long endG = isAo3Doc
                    ? (node.getStartOffset() + (text.length() > 0 ? (nodeLen * sliceCharEnd / text.length()) : 0L))
                    : (baseGlobalOffset + sliceCharEnd);

            acc.addSlice(new PageSlice.Ao3ParagraphTextSlice(
                    node, isAo3Doc, chapterIndex, adapterPos, paraIndex, isSource,
                    text, sliceCharStart, sliceCharEnd, gap, isNodeTextTail && isEndOfNode,
                    startG, endG, textH + gap
            ));

            curLine = endLine;
            if (curLine < stopLineLimit) {
                acc.flushPage();
            }
        }
        return stopCharLimit < text.length();
    }

    // =========================================================================
    // 2. Ao3TagsNode Layout (Row-level & Line-level Slicing)
    // =========================================================================

    private boolean layoutTagsNode(@NonNull PageAccumulator acc,
                                   @NonNull Ao3TagsNode node,
                                   int adapterPos,
                                   @Nullable ReaderPageAnchor startAnchor,
                                   @Nullable ReaderPageAnchor stopAnchor) {
        int rowCount = node.getRowCount();
        if (rowCount == 0) return false;

        float density = styler.density;
        float tagTextSizeSp = Math.max(13.0f, styler.baseFontSize * 0.81f);
        float tagTextSizePx = styler.spToPx(tagTextSizeSp);

        int shadowTop = Math.round(3.0f * density);
        int shadowBottom = Math.round(8.0f * density);
        int shadowLeft = Math.round(3.0f * density);
        int shadowRight = Math.round(8.0f * density);

        int cardPadH = styler.dpToPx(14) * 2 + shadowLeft + shadowRight;
        int cardPadTop = styler.dpToPx(12) + shadowTop;
        int cardPadBottom = styler.dpToPx(15) + shadowBottom;

        int outerLeftRight = styler.padH * 2;
        int innerWidth = Math.max(1, viewportWidth - outerLeftRight - cardPadH);
        int ddLeftMargin = (int) (1.15f * tagTextSizePx);
        int ddWidth = Math.max(1, innerWidth - ddLeftMargin);
        int ddPadBottomPx = (int) Math.ceil(4.0f * density);
        int baseBottomMargin = (int) (0.32f * tagTextSizePx);
        int fullRowGap = Math.max(0, baseBottomMargin - ddPadBottomPx);

        int startRow = (startAnchor != null) ? Math.max(0, startAnchor.subItemIndex) : 0;
        int startCharInRow = (startAnchor != null) ? Math.max(0, startAnchor.charOffset) : 0;

        int r = startRow;
        int curChar = startCharInRow;
        boolean isFirstSliceOfNode = (startRow == 0 && startCharInRow == 0);

        while (r < rowCount) {
            if (stopAnchor != null && r > stopAnchor.subItemIndex) {
                return true;
            }
            boolean isFirstPageCard = isFirstSliceOfNode;
            int outerTopPad = isFirstPageCard ? styler.dpToPx(6) : styler.dpToPx(4);
            int outerBottomPad = styler.dpToPx(24);
            int cardVerticalOverhead = outerTopPad + cardPadTop + cardPadBottom + outerBottomPad;

            // Check if current page has enough room to even start a card slice (chrome + 1 header + 1 line)
            int minNeeded = cardVerticalOverhead + styler.dpToPx(44);
            if (!acc.isCurrentPageEmpty() && acc.remainingHeight() < minNeeded) {
                acc.flushPage();
                continue;
            }

            int availInnerH = Math.max(styler.dpToPx(32), acc.remainingHeight() - cardVerticalOverhead);
            int usedInnerH = 0;
            List<Ao3TagsNode.TagRowSliceSpec> pageRowSpecs = new ArrayList<>();

            while (r < rowCount) {
                if (stopAnchor != null && r > stopAnchor.subItemIndex) {
                    break;
                }
                Ao3TagsNode.TagRow origRow = node.getRow(r);
                if (origRow == null) {
                    r++;
                    curChar = 0;
                    continue;
                }
                Ao3TagsNode.TagRow transRow = node.getTranslationRow(r);
                String rawKey = origRow.rowKey;
                boolean isWarning = rawKey.trim().toLowerCase().startsWith("archive warning");
                boolean isStats = "stats".equalsIgnoreCase(rawKey.trim());
                boolean fieldEnabled = styler.isTagRowEnabled(rawKey);
                boolean bilingual = styler.isTagRowBilingual(rawKey);
                boolean rowTransActive = isTranslationActive && fieldEnabled;

                TextView tvMeasure = isWarning ? scratchTagBoldTv : scratchTagNormalTv;

                boolean showDt = (curChar == 0);
                int dtTotalH = 0;
                if (showDt) {
                    String dtLabel = (rowTransActive && transRow != null) ? transRow.dtTitle : origRow.dtTitle;
                    StaticLayout dtLayout = buildStaticLayout(dtLabel != null ? dtLabel : "", tvMeasure.getPaint(), innerWidth, 1.0f);
                    int dtTopMargin = pageRowSpecs.isEmpty() ? 0 : (int) (0.55f * tagTextSizePx);
                    int dtBottomMargin = (int) (0.12f * tagTextSizePx);
                    dtTotalH = dtTopMargin + dtLayout.getHeight() + dtBottomMargin;
                }

                CharSequence ddText;
                if (isStats) {
                    String rawStats = origRow.items.isEmpty() ? "" : origRow.items.get(0);
                    ddText = node.formatStats(context, rawStats, isTranslationActive, density);
                } else {
                    ddText = node.buildTagListSpannable(
                            origRow, transRow, node.getRowGlobalSlotStart(r),
                            isTranslationActive, fieldEnabled, bilingual,
                            styler.palette.accentPrimary, styler.palette.accentPrimary, styler.palette.errorInfo,
                            density, null, null, 0, Integer.MAX_VALUE
                    );
                }

                StaticLayout ddLayout = buildStaticLayout(ddText, tvMeasure.getPaint(), ddWidth, 1.44f);
                int[] lineTops = extractLineTops(ddLayout);
                int[] lineBottoms = extractLineBottoms(ddLayout);
                int lineCount = ddLayout.getLineCount();
                int startLine = (lineCount > 0) ? ddLayout.getLineForOffset(Math.min(curChar, ddText.length())) : 0;
                int stopLine = (stopAnchor != null && r == stopAnchor.subItemIndex && stopAnchor.charOffset < ddText.length())
                        ? ddLayout.getLineForOffset(Math.max(0, stopAnchor.charOffset))
                        : lineCount;

                if (startLine >= stopLine) {
                    if (stopAnchor != null && r == stopAnchor.subItemIndex) {
                        break;
                    }
                    r++;
                    curChar = 0;
                    continue;
                }

                int firstLineH = (lineCount > 0) ? (lineBottoms[startLine] - lineTops[startLine]) : styler.dpToPx(18);
                // Do not orphan <dt> without at least 1 line of <dd>
                int minRowH = dtTotalH + firstLineH + ddPadBottomPx;
                if (usedInnerH + minRowH > availInnerH && (!pageRowSpecs.isEmpty() || !acc.isCurrentPageEmpty())) {
                    break;
                }

                int remForDd = Math.max(firstLineH, availInnerH - usedInnerH - dtTotalH - ddPadBottomPx);
                int endLine = fitLinesInHeight(lineTops, lineBottoms, startLine, remForDd, pageRowSpecs.isEmpty() && acc.isCurrentPageEmpty());
                endLine = Math.min(endLine, stopLine);
                int sliceDdHeight = (lineCount > 0 && endLine > startLine)
                        ? (lineBottoms[endLine - 1] - lineTops[startLine])
                        : styler.dpToPx(18);

                boolean completedRow = (endLine >= lineCount);
                int ddCharStart = (lineCount > 0) ? ddLayout.getLineStart(startLine) : 0;
                int ddCharEnd = completedRow ? Integer.MAX_VALUE : ddLayout.getLineEnd(endLine - 1);

                pageRowSpecs.add(new Ao3TagsNode.TagRowSliceSpec(r, showDt, ddCharStart, ddCharEnd));

                int rowGap = (completedRow && r < rowCount - 1) ? fullRowGap : 0;
                usedInnerH += dtTotalH + sliceDdHeight + ddPadBottomPx + rowGap;

                if (completedRow) {
                    r++;
                    curChar = 0;
                } else {
                    curChar = ddLayout.getLineEnd(endLine - 1);
                    break;
                }
            }

            if (pageRowSpecs.isEmpty()) {
                if (!acc.isCurrentPageEmpty()) {
                    acc.flushPage();
                    continue;
                }
                break;
            }

            boolean isLastSlice = (r >= rowCount);
            boolean showError = isLastSlice && isTranslationActive && node.isError();
            int errH = showError ? styler.dpToPx(24) : 0;
            int totalH = outerTopPad + cardPadTop + usedInnerH + errH + cardPadBottom
                    + (isLastSlice ? styler.dpToPx(24) : styler.dpToPx(4));

            acc.addSlice(new PageSlice.Ao3TagsSlice(
                    node, adapterPos, pageRowSpecs, isFirstPageCard, isLastSlice, showError, totalH));
            isFirstSliceOfNode = false;

            if (stopAnchor != null && (r > stopAnchor.subItemIndex || (r == stopAnchor.subItemIndex && curChar >= stopAnchor.charOffset))) {
                return true;
            }
            if (!isLastSlice) {
                acc.flushPage();
            }
        }
        return false;
    }

    // =========================================================================
    // 3. Ao3SummaryNode & Ao3NotesNode Layout (Quote Header + Bar + Paragraphs)
    // =========================================================================

    private boolean layoutQuoteNode(@NonNull PageAccumulator acc,
                                    @NonNull Ao3Node node,
                                    int adapterPos,
                                    boolean hasNextBodyNode,
                                    @Nullable ReaderPageAnchor startAnchor,
                                    @Nullable ReaderPageAnchor stopAnchor) {
        if (node instanceof Ao3NotesNode && ((Ao3NotesNode) node).isFilteredOut(styler)) {
            return false;
        }

        CharSequence quoteTitle;
        boolean showTitleSetting;
        List<Ao3QuoteHelper.QuoteItem> items;
        int padTop;
        int padBottom;

        if (node instanceof Ao3SummaryNode) {
            Ao3SummaryNode sNode = (Ao3SummaryNode) node;
            quoteTitle = sNode.getEffectiveQuoteTitle(styler, isTranslationActive);
            showTitleSetting = true;
            items = sNode.buildQuoteItems(styler, isTranslationActive);
            padTop = styler.dpToPx(12);
            padBottom = styler.dpToPx(12);
        } else if (node instanceof Ao3NotesNode) {
            Ao3NotesNode nNode = (Ao3NotesNode) node;
            quoteTitle = nNode.getEffectiveQuoteTitle(styler, isTranslationActive);
            showTitleSetting = !styler.notesHideHeader;
            items = nNode.buildQuoteItems(styler, isTranslationActive);
            padTop = (node.getNodeType() == Ao3NodeType.PREFACE_NOTES) ? styler.dpToPx(12) : styler.dpToPx(10);
            padBottom = (node.getNodeType() == Ao3NodeType.PREFACE_NOTES)
                    ? styler.dpToPx(16)
                    : (hasNextBodyNode ? styler.paraGapPx : styler.dpToPx(14));
        } else {
            return false;
        }

        if (items.isEmpty()) return false;

        int bodyWidth = Math.max(1, viewportWidth - 2 * styler.padH);
        int quoteWidth = Math.max(1, bodyWidth - styler.dpToPx(3 + 12));
        int titleH = 0;
        if (showTitleSetting) {
            TextView titleScratch = new TextView(context);
            styler.applyQuoteTitleTypography(titleScratch, styler.palette.accentPrimary, quoteTitle, null);
            StaticLayout tLayout = buildStaticLayout(quoteTitle != null ? quoteTitle : "", titleScratch.getPaint(), bodyWidth, 1.0f);
            titleH = tLayout.getHeight() + styler.dpToPx(8);
        }

        int iIdx = (startAnchor != null) ? Math.max(0, startAnchor.subItemIndex) : 0;
        int curChar = (startAnchor != null) ? Math.max(0, startAnchor.charOffset) : 0;
        boolean isFirstSlice = (iIdx == 0 && curChar == 0);

        while (iIdx < items.size()) {
            if (stopAnchor != null && iIdx > stopAnchor.subItemIndex) {
                return true;
            }
            boolean showTitle = isFirstSlice && showTitleSetting;
            int headerOverhead = (isFirstSlice ? padTop : styler.dpToPx(6)) + (showTitle ? titleH : 0);

            int minNeeded = headerOverhead + styler.dpToPx(24);
            if (!acc.isCurrentPageEmpty() && acc.remainingHeight() < minNeeded) {
                acc.flushPage();
                continue;
            }

            int availParaH = Math.max(styler.dpToPx(20), acc.remainingHeight() - headerOverhead - styler.dpToPx(6));
            int usedParaH = 0;
            int firstItemInSlice = iIdx;
            int firstCharInSlice = curChar;
            List<Ao3QuoteHelper.QuoteSliceItem> sliceItems = new ArrayList<>();

            while (iIdx < items.size()) {
                if (stopAnchor != null && iIdx > stopAnchor.subItemIndex) {
                    break;
                }
                Ao3QuoteHelper.QuoteItem item = items.get(iIdx);
                if (item.type != Ao3QuoteHelper.QuoteItem.Type.TEXT) {
                    int widgetH = (item.type == Ao3QuoteHelper.QuoteItem.Type.SPINNER) ? styler.dpToPx(18) : styler.dpToPx(24);
                    int totalItemH = widgetH + item.bottomMarginPx;
                    if (usedParaH + widgetH > availParaH && (!sliceItems.isEmpty() || !acc.isCurrentPageEmpty())) {
                        break;
                    }
                    sliceItems.add(Ao3QuoteHelper.QuoteSliceItem.full(item));
                    usedParaH += totalItemH;
                    iIdx++;
                    curChar = 0;
                    continue;
                }

                TextView tvMeasure = item.isTranslation ? scratchQuoteTransTv : scratchQuoteOrigTv;
                StaticLayout layout = buildStaticLayout(item.text, tvMeasure.getPaint(), quoteWidth, styler.lineSpacing);
                int[] lineTops = extractLineTops(layout);
                int[] lineBottoms = extractLineBottoms(layout);
                int lineCount = layout.getLineCount();
                int startLine = (lineCount > 0) ? layout.getLineForOffset(Math.min(curChar, item.text.length())) : 0;
                int stopLine = (stopAnchor != null && iIdx == stopAnchor.subItemIndex && stopAnchor.charOffset < item.text.length())
                        ? layout.getLineForOffset(Math.max(0, stopAnchor.charOffset))
                        : lineCount;

                if (startLine >= stopLine) {
                    if (stopAnchor != null && iIdx == stopAnchor.subItemIndex) break;
                    iIdx++;
                    curChar = 0;
                    continue;
                }

                int firstLineH = (lineCount > 0) ? (lineBottoms[startLine] - lineTops[startLine]) : styler.dpToPx(18);
                if (usedParaH + firstLineH > availParaH && (!sliceItems.isEmpty() || !acc.isCurrentPageEmpty())) {
                    break;
                }

                int endLine = fitLinesInHeight(lineTops, lineBottoms, startLine, Math.max(firstLineH, availParaH - usedParaH), sliceItems.isEmpty() && acc.isCurrentPageEmpty());
                endLine = Math.min(endLine, stopLine);
                boolean completedItem = (endLine >= lineCount);
                int textH = (lineCount > 0 && endLine > startLine) ? (lineBottoms[endLine - 1] - lineTops[startLine]) : styler.dpToPx(18);
                int gap = completedItem ? item.bottomMarginPx : 0;

                int cStart = (lineCount > 0) ? layout.getLineStart(startLine) : 0;
                int cEnd = completedItem ? item.text.length() : layout.getLineEnd(endLine - 1);
                sliceItems.add(new Ao3QuoteHelper.QuoteSliceItem(item, cStart, cEnd, gap));
                usedParaH += textH + gap;

                if (completedItem) {
                    iIdx++;
                    curChar = 0;
                } else {
                    curChar = layout.getLineEnd(endLine - 1);
                    break;
                }
            }

            if (sliceItems.isEmpty()) {
                if (!acc.isCurrentPageEmpty()) {
                    acc.flushPage();
                    continue;
                }
                break;
            }

            boolean isLastSlice = (iIdx >= items.size());
            int slicePadTop = isFirstSlice ? padTop : styler.dpToPx(6);
            int slicePadBottom = isLastSlice ? padBottom : styler.dpToPx(6);
            int totalH = headerOverhead + usedParaH + slicePadBottom;

            acc.addSlice(new PageSlice.Ao3QuoteSlice(
                    node, adapterPos, quoteTitle, showTitle, sliceItems,
                    slicePadTop, slicePadBottom, firstItemInSlice, firstCharInSlice, totalH
            ));
            isFirstSlice = false;

            if (stopAnchor != null && (iIdx > stopAnchor.subItemIndex || (iIdx == stopAnchor.subItemIndex && curChar >= stopAnchor.charOffset))) {
                return true;
            }
            if (!isLastSlice) {
                acc.flushPage();
            }
        }
        return false;
    }

    // =========================================================================
    // 4. Ao3ChapterFeedbackNode Layout (Action Row + Stream Header + Comments + Footer)
    // =========================================================================

    private boolean layoutFeedbackNode(@NonNull PageAccumulator acc,
                                       @NonNull Ao3ChapterFeedbackNode node,
                                       int adapterPos,
                                       @Nullable ReaderPageAnchor startAnchor,
                                       @Nullable ReaderPageAnchor stopAnchor) {
        if (!node.isStreamSplitEligible()) {
            if (stopAnchor != null) return true;
            Ao3ChapterFeedbackNode.FeedbackViewHolder vh = getScratchFeedbackHolder();
            node.bindActionBarSlice(vh, styler, null, isTranslationActive, false);
            int h = measureHolder(vh);
            if (!acc.isCurrentPageEmpty() && h > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3FeedbackActionSlice(node, adapterPos, false, h));
            return false;
        }

        Ao3ChapterFeedbackNode.FeedbackExpandedPlan plan = node.buildExpandedPlan(styler, isTranslationActive);
        if (plan == null) return false;

        int startPart = (startAnchor != null) ? startAnchor.subPart : ReaderPageAnchor.PART_FEEDBACK_ACTION;

        // 1. Action Row
        if (startPart <= ReaderPageAnchor.PART_FEEDBACK_ACTION) {
            if (stopAnchor != null && stopAnchor.subPart <= ReaderPageAnchor.PART_FEEDBACK_ACTION) {
                return true;
            }
            Ao3ChapterFeedbackNode.FeedbackViewHolder vh = getScratchFeedbackHolder();
            node.bindActionBarSlice(vh, styler, null, isTranslationActive, true);
            int h = measureHolder(vh);
            if (!acc.isCurrentPageEmpty() && h > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3FeedbackActionSlice(node, adapterPos, true, h));
        }

        // 2. Stream Header
        if (startPart <= ReaderPageAnchor.PART_FEEDBACK_STREAM_HEADER) {
            if (stopAnchor != null && stopAnchor.subPart <= ReaderPageAnchor.PART_FEEDBACK_STREAM_HEADER) {
                return true;
            }
            Ao3ChapterFeedbackNode.FeedbackViewHolder vh = getScratchFeedbackHolder();
            node.bindStreamHeaderSlice(vh, styler, null);
            int h = measureHolder(vh);
            if (!acc.isCurrentPageEmpty() && h > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3FeedbackStreamHeaderSlice(node, adapterPos, h));
        }

        // 3. Individual Comment Entries
        int startCommentIdx = (startPart == ReaderPageAnchor.PART_FEEDBACK_COMMENT)
                ? Math.max(0, startAnchor.subItemIndex)
                : (startPart > ReaderPageAnchor.PART_FEEDBACK_COMMENT ? plan.commentSlices.size() : 0);

        for (int cIdx = startCommentIdx; cIdx < plan.commentSlices.size(); cIdx++) {
            if (stopAnchor != null && stopAnchor.subPart == ReaderPageAnchor.PART_FEEDBACK_COMMENT && cIdx >= stopAnchor.subItemIndex) {
                return true;
            }
            if (stopAnchor != null && stopAnchor.subPart < ReaderPageAnchor.PART_FEEDBACK_COMMENT) {
                return true;
            }
            Ao3ChapterFeedbackNode.CommentSliceInfo info = plan.commentSlices.get(cIdx);
            Ao3ChapterFeedbackNode.FeedbackViewHolder vh = getScratchFeedbackHolder();
            node.bindSingleCommentSlice(vh, styler, info, null, isTranslationActive);
            int h = measureHolder(vh);
            if (!acc.isCurrentPageEmpty() && h > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3FeedbackCommentSlice(node, adapterPos, info, cIdx, h));
        }

        // 4. Error Banner / View More Footer
        if ((plan.hasAnyErrorBanner || plan.showViewMore) && startPart <= ReaderPageAnchor.PART_FEEDBACK_FOOTER) {
            if (stopAnchor != null && stopAnchor.subPart <= ReaderPageAnchor.PART_FEEDBACK_FOOTER) {
                return true;
            }
            Ao3ChapterFeedbackNode.FeedbackViewHolder vh = getScratchFeedbackHolder();
            node.bindFooterSlice(vh, styler, null, plan.hasAnyErrorBanner, plan);
            int h = measureHolder(vh);
            if (!acc.isCurrentPageEmpty() && h > acc.remainingHeight()) {
                acc.flushPage();
            }
            acc.addSlice(new PageSlice.Ao3FeedbackFooterSlice(node, adapterPos, plan.hasAnyErrorBanner, plan, h));
        }

        return false;
    }

    // =========================================================================
    // Offscreen Scratch View Measurement Helpers
    // =========================================================================

    private int measurePlainHeader(@NonNull String title, int padTopPx) {
        if (scratchPlainHeaderView == null) {
            scratchPlainHeaderView = inflater.inflate(R.layout.item_reader_chapter, null, false);
            scratchPlainHeaderTv = scratchPlainHeaderView.findViewById(R.id.tv_item_chapter_title);
            View content = scratchPlainHeaderView.findViewById(R.id.tv_item_chapter_content);
            if (content != null) content.setVisibility(View.GONE);
            View paras = scratchPlainHeaderView.findViewById(R.id.layout_chapter_paragraphs);
            if (paras != null) paras.setVisibility(View.GONE);
            View div = scratchPlainHeaderView.findViewById(R.id.layout_chapter_divider);
            if (div != null) div.setVisibility(View.GONE);
        }
        scratchPlainHeaderView.setPadding(styler.padH, padTopPx, styler.padH, 0);
        if (scratchPlainHeaderTv != null) {
            scratchPlainHeaderTv.setVisibility(View.VISIBLE);
            scratchPlainHeaderTv.setText(title);
            if (styler.hasSettings) {
                scratchPlainHeaderTv.setTypeface(styler.tf);
                scratchPlainHeaderTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(28f, styler.baseFontSize + 4f));
            }
        }
        return measureView(scratchPlainHeaderView);
    }

    private int measurePlainDivider(int padBottomPx) {
        if (scratchPlainDividerView == null) {
            scratchPlainDividerView = inflater.inflate(R.layout.item_reader_chapter, null, false);
            View tvTitle = scratchPlainDividerView.findViewById(R.id.tv_item_chapter_title);
            if (tvTitle != null) tvTitle.setVisibility(View.GONE);
            View content = scratchPlainDividerView.findViewById(R.id.tv_item_chapter_content);
            if (content != null) content.setVisibility(View.GONE);
            View paras = scratchPlainDividerView.findViewById(R.id.layout_chapter_paragraphs);
            if (paras != null) paras.setVisibility(View.GONE);
            View div = scratchPlainDividerView.findViewById(R.id.layout_chapter_divider);
            if (div != null) div.setVisibility(View.VISIBLE);
        }
        scratchPlainDividerView.setPadding(styler.padH, 0, styler.padH, padBottomPx);
        return measureView(scratchPlainDividerView);
    }

    private int measureAtomicAo3Node(@NonNull Ao3Node node, boolean hasNextBodyNode) {
        Ao3NodeType type = node.getNodeType();
        Ao3ViewHolder holder = scratchHolders.get(type);
        if (holder == null) {
            switch (type) {
                case ORIGIN:
                    holder = new Ao3OriginNode.Ao3OriginViewHolder(inflater.inflate(R.layout.item_ao3_origin, null, false));
                    break;
                case TITLE_BYLINE:
                    holder = new Ao3TitleBylineNode.Ao3TitleBylineViewHolder(inflater.inflate(R.layout.item_ao3_title_byline, null, false));
                    break;
                case CHAPTER_HEADER:
                    holder = new Ao3ChapterHeaderNode.Ao3ChapterHeaderViewHolder(inflater.inflate(R.layout.item_ao3_chapter_header, null, false));
                    break;
                case DIVIDER:
                    holder = new Ao3DividerNode.Ao3DividerViewHolder(inflater.inflate(R.layout.item_ao3_divider, null, false));
                    break;
                case AFTERWORD:
                default:
                    holder = new Ao3AfterwordNode.Ao3AfterwordViewHolder(inflater.inflate(R.layout.item_ao3_afterword, null, false));
                    break;
            }
            scratchHolders.put(type, holder);
        }
        node.onBindViewHolder(holder, styler, null, hasNextBodyNode, isTranslationActive);
        return measureHolder(holder);
    }

    @NonNull
    private Ao3ChapterFeedbackNode.FeedbackViewHolder getScratchFeedbackHolder() {
        if (scratchFeedbackHolder == null) {
            View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, null, false);
            scratchFeedbackHolder = new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
        }
        return scratchFeedbackHolder;
    }

    private int measureHolder(@NonNull Ao3ViewHolder holder) {
        int h = measureView(holder.itemView);
        holder.clearSpinners();
        return h;
    }

    private int measureView(@NonNull View view) {
        view.measure(
                View.MeasureSpec.makeMeasureSpec(viewportWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        return Math.max(0, view.getMeasuredHeight());
    }

    /**
     * ParagraphSpacingSpan variant that only applies bottom spacing on actual paragraph breaks (\n),
     * preventing phantom extra space at the end of a mid-paragraph page break.
     */
    public static final class NewlineOnlyParagraphSpacingSpan extends PlainTextRenderEngine.ParagraphSpacingSpan {
        public NewlineOnlyParagraphSpacingSpan(int extraSpacingPx) {
            super(extraSpacingPx);
        }

        @Override
        public void chooseHeight(CharSequence text, int start, int end, int spanstartv, int v, Paint.FontMetricsInt fm) {
            if (end > 0 && end <= text.length() && text.charAt(end - 1) == '\n') {
                fm.bottom += getExtraSpacingPx();
                fm.descent += getExtraSpacingPx();
            }
        }
    }
}
