package io.github.lecret4.zreader.reader.helper;

import android.text.Layout;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.adapter.ReaderChapterAdapter;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NodeType;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.engine.Ao3RenderEngine;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.translation.model.ParagraphSplitter;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;

import java.util.List;

/**
 * 阅读器视口排版防抖与行级锚点稳定器 (ReaderScrollAnchorStabilizer)
 *
 * 核心设计：
 * 1. 行级（Line-level）精确定位：捕捉屏幕顶端截断的文本行及其字符偏移与物理像素偏差，杜绝段落整体“归正”引起的视口跳动；
 * 2. 严格原文判定准则：
 *    - 算：只要段落原文在视口内有至少一行显示（哪怕是最后一行仅露出下半截）即作为锚点；
 *    - 不算：若该段落仅译文在视口内、原文已完全滚出屏幕，严禁计入，必须向下寻找第一个有原文可见的段落；
 *    - 严格排除空白段落、段落间距 (bottomMargin)、行间距留白；
 * 3. 闭环物理对齐与 0 像素漂移：
 *    - 在模式切换（开启双语 / 关闭显示原文）后，通过 ViewTreeObserver.OnPreDrawListener
 *      实时探测实际文本行屏幕绝对坐标，与目标坐标进行物理差值对齐 (scrollBy)，杜绝一切因 padding 或异步测量产生的微移；
 * 4. 异步译文插入反向补偿：
 *    - 当锚点上方的预翻译/常规译文插入导致页面高度膨胀向下挤压时，实时计算位移并反向 scrollBy 补偿，实现视口绝对静止。
 */
public class ReaderScrollAnchorStabilizer {

    private ReaderAnchorModel pendingCompensationAnchor = null;
    private int baselineCompensationAnchorY = 0;
    private boolean isCompensationPending = false;

    /**
     * 捕获当前视口最上方的精准行级锚点信息
     */
    @NonNull
    public ReaderAnchorModel captureAnchor(@Nullable RecyclerView recyclerView,
                                          @Nullable PlainTextRenderEngine adapter,
                                          @Nullable LinearLayoutManager layoutManager) {
        if (recyclerView == null || layoutManager == null || adapter == null) {
            return ReaderAnchorModel.invalid();
        }

        int[] rvLoc = new int[2];
        recyclerView.getLocationOnScreen(rvLoc);
        int rvTop = rvLoc[1];
        int rvBottom = rvTop + recyclerView.getHeight();

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
            return ReaderAnchorModel.invalid();
        }

        // =========================================================================
        // 分支 1：AO3 异构节点渲染流 (Ao3RenderEngine)
        // =========================================================================
        if (adapter instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) adapter;
            for (int pos = firstPos; pos <= lastPos; pos++) {
                RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(pos);
                if (vh == null) continue;
                View itemView = vh.itemView;
                if (itemView == null || itemView.getVisibility() != View.VISIBLE) continue;

                int[] itemLoc = new int[2];
                itemView.getLocationOnScreen(itemLoc);
                int itemTop = itemLoc[1];
                int itemBottom = itemTop + itemView.getHeight();

                if (itemBottom <= rvTop || itemTop >= rvBottom) {
                    continue;
                }

                Ao3Node node = ao3Engine.getNode(pos);
                if (node == null) continue;

                int itemOffsetY = (itemTop - rvTop) - recyclerView.getPaddingTop();

                // 1.1 Ao3TagsNode 标签卡片锚点：以卡片顶部为精准物理基准
                if (vh instanceof Ao3TagsNode.Ao3TagsViewHolder) {
                    Ao3TagsNode.Ao3TagsViewHolder tvh = (Ao3TagsNode.Ao3TagsViewHolder) vh;
                    View cardView = tvh.layoutCardInner != null ? tvh.layoutCardInner : itemView;
                    int[] cardLoc = new int[2];
                    cardView.getLocationOnScreen(cardLoc);
                    int cardTop = cardLoc[1];
                    int cardBottom = cardTop + cardView.getHeight();

                    if (cardBottom > rvTop && cardTop < rvBottom) {
                        int offsetY = cardTop - rvTop;
                        return new ReaderAnchorModel(pos, -1, -1, 0, offsetY, true, Ao3NodeType.TAGS.ordinal(), itemOffsetY);
                    }
                }

                // 1.2 Ao3ParagraphNode 正文段落锚点：严格遵循行级字形与原文准则
                if (vh instanceof Ao3ParagraphNode.Ao3ParagraphViewHolder) {
                    Ao3ParagraphNode.Ao3ParagraphViewHolder pvh = (Ao3ParagraphNode.Ao3ParagraphViewHolder) vh;
                    TextView tvSource = pvh.tvSource;
                    TextView tvTarget = pvh.tvTarget;

                    if (tvSource != null && tvSource.getVisibility() == View.VISIBLE && tvSource.getLayout() != null) {
                        Layout layout = tvSource.getLayout();
                        int[] sLoc = new int[2];
                        tvSource.getLocationOnScreen(sLoc);
                        int sTop = sLoc[1] + tvSource.getPaddingTop();
                        int lineCount = layout.getLineCount();
                        android.graphics.Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();

                        for (int l = 0; l < lineCount; l++) {
                            int lineBaseline = sTop + layout.getLineBaseline(l);
                            int lineTextTop = lineBaseline + fm.ascent;
                            int lineTextBottom = lineBaseline + fm.descent;
                            int lineTop = sTop + layout.getLineTop(l);

                            if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                                int lineStartChar = layout.getLineStart(l);
                                int lineOffsetY = lineTop - rvTop;
                                return new ReaderAnchorModel(pos, node.getNodeIndex(), l, lineStartChar, lineOffsetY, true, Ao3NodeType.PARAGRAPH.ordinal(), itemOffsetY);
                            }
                        }
                        // 准则2：若原文全部行均已滑出视口顶部，即使下方 tvTarget 在视口内，也严禁计入，继续向下寻找
                        continue;
                    } else if (tvTarget != null && tvTarget.getVisibility() == View.VISIBLE && tvTarget.getLayout() != null) {
                        Layout layout = tvTarget.getLayout();
                        int[] tLoc = new int[2];
                        tvTarget.getLocationOnScreen(tLoc);
                        int tTop = tLoc[1] + tvTarget.getPaddingTop();
                        int lineCount = layout.getLineCount();
                        android.graphics.Paint.FontMetricsInt fm = tvTarget.getPaint().getFontMetricsInt();

                        for (int l = 0; l < lineCount; l++) {
                            int lineBaseline = tTop + layout.getLineBaseline(l);
                            int lineTextTop = lineBaseline + fm.ascent;
                            int lineTextBottom = lineBaseline + fm.descent;
                            int lineTop = tTop + layout.getLineTop(l);

                            if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                                int lineStartChar = layout.getLineStart(l);
                                int lineOffsetY = lineTop - rvTop;
                                return new ReaderAnchorModel(pos, node.getNodeIndex(), l, lineStartChar, lineOffsetY, true, Ao3NodeType.PARAGRAPH.ordinal(), itemOffsetY);
                            }
                        }
                    }
                }

                // 1.3 其它 AO3 节点
                int offsetY = itemTop - rvTop;
                return new ReaderAnchorModel(pos, node.getNodeIndex(), -1, 0, offsetY, true, node.getNodeType().ordinal(), itemOffsetY);
            }
            return ReaderAnchorModel.invalid();
        }

        // =========================================================================
        // 分支 2：普通文本章节分块渲染流 (ReaderChapterAdapter)
        // =========================================================================
        ReaderChapterAdapter chapterAdapter = (adapter instanceof ReaderChapterAdapter) ? (ReaderChapterAdapter) adapter : null;
        if (chapterAdapter == null) {
            return ReaderAnchorModel.invalid();
        }

        for (int ch = firstPos; ch <= lastPos; ch++) {
            RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(ch);
            if (!(vh instanceof ReaderChapterAdapter.ChapterViewHolder)) {
                continue;
            }
            ReaderChapterAdapter.ChapterViewHolder cvh = (ReaderChapterAdapter.ChapterViewHolder) vh;

            int[] itemLoc = new int[2];
            cvh.itemView.getLocationOnScreen(itemLoc);
            int itemOffsetY = (itemLoc[1] - rvTop) - recyclerView.getPaddingTop();

            // 1. 双语段落模式
            if (cvh.layoutParagraphs != null && cvh.layoutParagraphs.getVisibility() == View.VISIBLE) {
                int count = cvh.layoutParagraphs.getChildCount();
                for (int p = 0; p < count; p++) {
                    View pView = cvh.layoutParagraphs.getChildAt(p);
                    if (pView == null || pView.getVisibility() != View.VISIBLE) continue;

                    TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
                    if (tvSource == null) continue;

                    CharSequence text = tvSource.getText();
                    if (ParagraphSplitter.isBlank(text)) {
                        continue; // 彻底跳过空白段
                    }

                    Layout layout = tvSource.getLayout();
                    if (layout == null) continue;

                    int[] sLoc = new int[2];
                    tvSource.getLocationOnScreen(sLoc);
                    int sTop = sLoc[1] + tvSource.getPaddingTop();
                    int lineCount = layout.getLineCount();
                    android.graphics.Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();

                    // 遍历段落原文内部的每一行文字
                    for (int l = 0; l < lineCount; l++) {
                        int lineBaseline = sTop + layout.getLineBaseline(l);
                        int lineTextTop = lineBaseline + fm.ascent;
                        int lineTextBottom = lineBaseline + fm.descent;
                        int lineTop = sTop + layout.getLineTop(l);

                        // 准则1：该行真实字形至少露出一部分（哪怕只露出最后一行下半截）：lineTextBottom > rvTop
                        // 严格排除段落间距、行间距留白（以真实字形边界为准）
                        // 准则2：若原文全部行均已滑出视口顶部，则此处所有 lineTextBottom <= rvTop，
                        //        此段落自动被排除（无论下方 tvTarget 是否在视口内）！
                        if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                            int paraStartOffset = getParagraphCharOffset(chapterAdapter, ch, p);
                            int lineStartChar = layout.getLineStart(l);
                            int charOffsetInChapter = paraStartOffset + lineStartChar;
                            int lineOffsetY = lineTop - rvTop; // 记录真实行顶部与视口顶部的相对偏移（没入时为负值）
                            return new ReaderAnchorModel(ch, p, l, charOffsetInChapter, lineOffsetY, true, -1, itemOffsetY);
                        }
                    }
                }
            } else if (cvh.tvContent != null && cvh.tvContent.getVisibility() == View.VISIBLE) {
                // 2. 普通单 TextView 模式
                TextView tvContent = cvh.tvContent;
                Layout layout = tvContent.getLayout();
                if (layout == null) continue;

                int[] cLoc = new int[2];
                tvContent.getLocationOnScreen(cLoc);
                int cTop = cLoc[1] + tvContent.getPaddingTop();
                int lineCount = layout.getLineCount();
                android.graphics.Paint.FontMetricsInt fm = tvContent.getPaint().getFontMetricsInt();

                for (int l = 0; l < lineCount; l++) {
                    int lineBaseline = cTop + layout.getLineBaseline(l);
                    int lineTextTop = lineBaseline + fm.ascent;
                    int lineTextBottom = lineBaseline + fm.descent;
                    int lineTop = cTop + layout.getLineTop(l);

                    // 纯文本字形边界检测：严格排除 ParagraphSpacingSpan 与行距空白干扰
                    if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                        int start = layout.getLineStart(l);
                        int end = layout.getLineEnd(l);
                        if (end > start) {
                            CharSequence sub = layout.getText().subSequence(start, end);
                            if (ParagraphSplitter.isBlank(sub)) {
                                continue; // 排除空白行
                            }
                        }
                        int charOffsetInChapter = start;
                        int pIndex = computeParagraphIndexForCharOffset(chapterAdapter, ch, charOffsetInChapter);
                        int lineOffsetY = lineTop - rvTop;
                        return new ReaderAnchorModel(ch, pIndex, l, charOffsetInChapter, lineOffsetY, true, -1, itemOffsetY);
                    }
                }
            }
        }

        return ReaderAnchorModel.invalid();
    }

    /**
     * 在单段落更新前调用：判断该段落是否处于视口锚点上方；若是，则注册 PreDraw 差值反向补偿
     */
    public void prepareParagraphCompensation(@Nullable RecyclerView recyclerView, @Nullable Ao3ParagraphNode updatedItem) {
        if (recyclerView == null || updatedItem == null) return;
        if (recyclerView.getScrollState() == RecyclerView.SCROLL_STATE_DRAGGING) {
            return;
        }

        ReaderAnchorModel anchor = findTopmostBilingualAnchor(recyclerView);
        if (anchor == null || !anchor.isValid()) {
            return;
        }

        RecyclerView.Adapter adapter = recyclerView.getAdapter();
        if (adapter instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) adapter;
            int updatedPos = -1;
            List<Ao3Node> nodes = ao3Engine.getDisplayNodes();
            for (int i = 0; i < nodes.size(); i++) {
                Ao3Node n = nodes.get(i);
                if (n == updatedItem) {
                    updatedPos = i;
                    break;
                }
            }
            if (updatedPos == -1 || updatedPos >= anchor.getChapterIndex()) {
                return; // 自身或下方段落，不影响锚点
            }
        } else {
            int uChap = updatedItem.getChapterIndex();
            int uPara = updatedItem.getNodeIndex();
            int aChap = anchor.getChapterIndex();
            int aPara = anchor.getParagraphIndex();

            if (uChap > aChap) {
                return; // 下方章节，不影响锚点
            }
            if (uChap == aChap && uPara >= aPara) {
                return; // 锚点自身或下方段落，自身原文在其译文上方，不受推移
            }
        }

        int currentAnchorY = getBilingualAnchorLineTopOnScreen(recyclerView, anchor);
        if (currentAnchorY == Integer.MIN_VALUE) {
            return;
        }

        if (!isCompensationPending) {
            isCompensationPending = true;
            baselineCompensationAnchorY = currentAnchorY;
            pendingCompensationAnchor = anchor;

            recyclerView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                    isCompensationPending = false;

                    if (pendingCompensationAnchor != null && pendingCompensationAnchor.isValid()) {
                        int newAnchorY = getBilingualAnchorLineTopOnScreen(recyclerView, pendingCompensationAnchor);
                        if (newAnchorY != Integer.MIN_VALUE) {
                            int deltaY = newAnchorY - baselineCompensationAnchorY;
                            if (deltaY != 0) {
                                recyclerView.scrollBy(0, deltaY);
                            }
                        }
                    }
                    pendingCompensationAnchor = null;
                    return true;
                }
            });
        }
    }

    /**
     * 在模式切换后根据此前捕获的行级锚点精确重置视口位置，实现单行原文像素级绝对不移动（0 像素漂移）
     */
    public void restoreAnchorAfterModeToggle(@Nullable RecyclerView recyclerView,
                                            @Nullable PlainTextRenderEngine adapter,
                                            @Nullable LinearLayoutManager layoutManager,
                                            @Nullable ReaderAnchorModel anchor,
                                            @Nullable Runnable onComplete) {
        if (recyclerView == null || adapter == null || layoutManager == null || anchor == null || !anchor.isValid()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        // =========================================================================
        // 分支 1：AO3 渲染流恢复
        // =========================================================================
        if (adapter instanceof Ao3RenderEngine) {
            View currentView = layoutManager.findViewByPosition(anchor.getChapterIndex());
            if (currentView == null) {
                layoutManager.scrollToPositionWithOffset(anchor.getChapterIndex(), anchor.getLineOffsetY());
            }

            recyclerView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                private int attempt = 0;

                @Override
                public boolean onPreDraw() {
                    attempt++;
                    View itemView = layoutManager.findViewByPosition(anchor.getChapterIndex());
                    if (itemView == null) {
                        if (attempt <= 3) {
                            layoutManager.scrollToPositionWithOffset(anchor.getChapterIndex(), anchor.getLineOffsetY());
                            return true;
                        }
                        recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (onComplete != null) onComplete.run();
                        return true;
                    }

                    int actualLineTop = Integer.MIN_VALUE;
                    int nodeType = anchor.getNodeType();

                    if (nodeType == Ao3NodeType.TAGS.ordinal()) {
                        View cardView = itemView.findViewById(R.id.layout_tags_card_inner);
                        if (cardView == null) cardView = itemView;
                        int[] cardLoc = new int[2];
                        cardView.getLocationOnScreen(cardLoc);
                        actualLineTop = cardLoc[1];
                    } else if (nodeType == Ao3NodeType.PARAGRAPH.ordinal()) {
                        TextView tvSource = itemView.findViewById(R.id.tv_paragraph_source);
                        TextView tvTarget = itemView.findViewById(R.id.tv_paragraph_target);
                        TextView tv = (tvSource != null && tvSource.getVisibility() == View.VISIBLE) ? tvSource : tvTarget;
                        if (tv != null && tv.getLayout() != null && tv.getWidth() > 0) {
                            Layout layout = tv.getLayout();
                            int charOffset = Math.max(0, Math.min(anchor.getCharOffsetInChapter(), tv.getText().length()));
                            int targetLine = layout.getLineForOffset(charOffset);
                            int[] sLoc = new int[2];
                            tv.getLocationOnScreen(sLoc);
                            actualLineTop = sLoc[1] + tv.getPaddingTop() + layout.getLineTop(targetLine);
                        }
                    } else {
                        int[] loc = new int[2];
                        itemView.getLocationOnScreen(loc);
                        actualLineTop = loc[1];
                    }

                    if (actualLineTop == Integer.MIN_VALUE) {
                        if (attempt >= 10) {
                            recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                            if (onComplete != null) onComplete.run();
                        } else {
                            recyclerView.post(recyclerView::invalidate);
                        }
                        return true;
                    }

                    int[] rvLoc = new int[2];
                    recyclerView.getLocationOnScreen(rvLoc);
                    int desiredLineTop = rvLoc[1] + anchor.getLineOffsetY();
                    int deltaY = actualLineTop - desiredLineTop;

                    if (deltaY != 0) {
                        recyclerView.scrollBy(0, deltaY);
                        return false;
                    }

                    recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (onComplete != null) onComplete.run();
                    return true;
                }
            });
            recyclerView.invalidate();
            return;
        }

        // =========================================================================
        // 分支 2：普通文本章节分块恢复 (ReaderChapterAdapter)
        // =========================================================================
        final ReaderChapterAdapter chapterAdapter = (adapter instanceof ReaderChapterAdapter) ? (ReaderChapterAdapter) adapter : null;
        if (chapterAdapter == null) {
            if (onComplete != null) onComplete.run();
            return;
        }

        View currentView = layoutManager.findViewByPosition(anchor.getChapterIndex());
        if (currentView == null) {
            layoutManager.scrollToPositionWithOffset(anchor.getChapterIndex(), 0);
        }

        recyclerView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private int attempt = 0;

            @Override
            public boolean onPreDraw() {
                attempt++;
                View itemView = layoutManager.findViewByPosition(anchor.getChapterIndex());
                if (itemView == null) {
                    if (attempt <= 3) {
                        layoutManager.scrollToPositionWithOffset(anchor.getChapterIndex(), 0);
                        return true;
                    }
                    recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (onComplete != null) onComplete.run();
                    return true;
                }

                TextView tvContent = itemView.findViewById(R.id.tv_item_chapter_content);
                LinearLayout layoutParagraphs = itemView.findViewById(R.id.layout_chapter_paragraphs);

                int actualLineTop = Integer.MIN_VALUE;

                boolean isBilingual = layoutParagraphs != null && layoutParagraphs.getVisibility() == View.VISIBLE;
                boolean isNormal = tvContent != null && tvContent.getVisibility() == View.VISIBLE;
                android.util.Log.i("ANCHOR_DEBUG", "attempt=" + attempt + " isBilingual=" + isBilingual + " isNormal=" + isNormal);

                if (isBilingual) {
                    int pIndex = anchor.getParagraphIndex();
                    int childCount = layoutParagraphs.getChildCount();
                    android.util.Log.i("ANCHOR_DEBUG", "childCount=" + childCount + " pIndex=" + pIndex);
                    if (pIndex >= 0 && pIndex < childCount) {
                        View pView = layoutParagraphs.getChildAt(pIndex);
                        if (pView != null) {
                            TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
                            android.util.Log.i("ANCHOR_DEBUG", "tvSource=" + (tvSource != null)
                                    + " layout=" + (tvSource != null && tvSource.getLayout() != null)
                                    + " w=" + (tvSource != null ? tvSource.getWidth() : -1));
                            if (tvSource != null && tvSource.getLayout() != null && tvSource.getWidth() > 0) {
                                Layout layout = tvSource.getLayout();
                                int paraStartOffset = getParagraphCharOffset(chapterAdapter, anchor.getChapterIndex(), pIndex);
                                int offsetInSource = Math.max(0, Math.min(anchor.getCharOffsetInChapter() - paraStartOffset, tvSource.getText().length()));
                                int targetLine = layout.getLineForOffset(offsetInSource);
                                int[] sLoc = new int[2];
                                tvSource.getLocationOnScreen(sLoc);
                                actualLineTop = sLoc[1] + tvSource.getPaddingTop() + layout.getLineTop(targetLine);
                            }
                        }
                    }
                } else if (isNormal) {
                    android.util.Log.i("ANCHOR_DEBUG", "tvContent layout=" + (tvContent.getLayout() != null)
                            + " w=" + tvContent.getWidth());
                    if (tvContent.getLayout() != null && tvContent.getWidth() > 0) {
                        Layout layout = tvContent.getLayout();
                        int offsetInContent = Math.max(0, Math.min(anchor.getCharOffsetInChapter(), tvContent.getText().length()));
                        int targetLine = layout.getLineForOffset(offsetInContent);
                        int[] cLoc = new int[2];
                        tvContent.getLocationOnScreen(cLoc);
                        actualLineTop = cLoc[1] + tvContent.getPaddingTop() + layout.getLineTop(targetLine);
                    }
                }

                if (actualLineTop == Integer.MIN_VALUE) {
                    android.util.Log.i("ANCHOR_DEBUG", "actualLineTop is MIN_VALUE, attempt=" + attempt);
                    if (attempt >= 10) {
                        recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (onComplete != null) onComplete.run();
                    } else {
                        recyclerView.post(recyclerView::invalidate);
                    }
                    return true;
                }

                int[] rvLoc = new int[2];
                recyclerView.getLocationOnScreen(rvLoc);
                int desiredLineTop = rvLoc[1] + anchor.getLineOffsetY();
                int deltaY = actualLineTop - desiredLineTop;

                if (deltaY != 0) {
                    recyclerView.scrollBy(0, deltaY);
                    return false; // 取消当前未校准的绘制，重新执行 PreDraw
                }

                // deltaY == 0: 视口物理坐标精准一致，0 像素微移
                recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
                if (onComplete != null) onComplete.run();
                return true;
            }
        });
        recyclerView.invalidate();
    }

    private ReaderAnchorModel findTopmostBilingualAnchor(RecyclerView recyclerView) {
        if (recyclerView == null) return ReaderAnchorModel.invalid();

        int[] rvLoc = new int[2];
        recyclerView.getLocationOnScreen(rvLoc);
        int rvTop = rvLoc[1];
        int rvBottom = rvTop + recyclerView.getHeight();

        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) return ReaderAnchorModel.invalid();
        LinearLayoutManager layoutManager = (LinearLayoutManager) lm;

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
            return ReaderAnchorModel.invalid();
        }

        RecyclerView.Adapter adapter = recyclerView.getAdapter();
        if (adapter instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) adapter;
            for (int pos = firstPos; pos <= lastPos; pos++) {
                RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(pos);
                if (vh instanceof Ao3ParagraphNode.Ao3ParagraphViewHolder) {
                    Ao3ParagraphNode.Ao3ParagraphViewHolder pvh = (Ao3ParagraphNode.Ao3ParagraphViewHolder) vh;
                    TextView tvSource = pvh.tvSource;
                    if (tvSource != null && tvSource.getVisibility() == View.VISIBLE && tvSource.getLayout() != null) {
                        Layout layout = tvSource.getLayout();
                        int[] sLoc = new int[2];
                        tvSource.getLocationOnScreen(sLoc);
                        int sTop = sLoc[1] + tvSource.getPaddingTop();
                        int lineCount = layout.getLineCount();
                        android.graphics.Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();

                        for (int l = 0; l < lineCount; l++) {
                            int lineBaseline = sTop + layout.getLineBaseline(l);
                            int lineTextTop = lineBaseline + fm.ascent;
                            int lineTextBottom = lineBaseline + fm.descent;
                            int lineTop = sTop + layout.getLineTop(l);

                            if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                                int lineStartChar = layout.getLineStart(l);
                                int lineOffsetY = lineTop - rvTop;
                                return new ReaderAnchorModel(pos, 0, l, lineStartChar, lineOffsetY, true, Ao3NodeType.PARAGRAPH.ordinal());
                            }
                        }
                    }
                }
            }
            return ReaderAnchorModel.invalid();
        }

        for (int ch = firstPos; ch <= lastPos; ch++) {
            RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(ch);
            if (!(vh instanceof ReaderChapterAdapter.ChapterViewHolder)) continue;
            ReaderChapterAdapter.ChapterViewHolder cvh = (ReaderChapterAdapter.ChapterViewHolder) vh;

            if (cvh.layoutParagraphs != null && cvh.layoutParagraphs.getVisibility() == View.VISIBLE) {
                int count = cvh.layoutParagraphs.getChildCount();
                for (int p = 0; p < count; p++) {
                    View pView = cvh.layoutParagraphs.getChildAt(p);
                    if (pView == null || pView.getVisibility() != View.VISIBLE) continue;

                    TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
                    if (tvSource == null) continue;

                    CharSequence text = tvSource.getText();
                    if (ParagraphSplitter.isBlank(text)) continue;

                    Layout layout = tvSource.getLayout();
                    if (layout == null) continue;

                    int[] sLoc = new int[2];
                    tvSource.getLocationOnScreen(sLoc);
                    int sTop = sLoc[1] + tvSource.getPaddingTop();
                    int lineCount = layout.getLineCount();
                    android.graphics.Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();

                    for (int l = 0; l < lineCount; l++) {
                        int lineBaseline = sTop + layout.getLineBaseline(l);
                        int lineTextTop = lineBaseline + fm.ascent;
                        int lineTextBottom = lineBaseline + fm.descent;
                        int lineTop = sTop + layout.getLineTop(l);
                        if (lineTextBottom > rvTop && lineTextTop < rvBottom) {
                            return new ReaderAnchorModel(ch, p, l, 0, lineTop - rvTop, true);
                        }
                    }
                }
            }
        }
        return ReaderAnchorModel.invalid();
    }

    private int getBilingualAnchorLineTopOnScreen(RecyclerView recyclerView, ReaderAnchorModel anchor) {
        if (recyclerView == null || anchor == null || !anchor.isValid()) {
            return Integer.MIN_VALUE;
        }

        RecyclerView.Adapter adapter = recyclerView.getAdapter();
        if (adapter instanceof Ao3RenderEngine) {
            RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(anchor.getChapterIndex());
            if (vh instanceof Ao3ParagraphNode.Ao3ParagraphViewHolder) {
                Ao3ParagraphNode.Ao3ParagraphViewHolder pvh = (Ao3ParagraphNode.Ao3ParagraphViewHolder) vh;
                TextView tvSource = pvh.tvSource;
                if (tvSource != null && tvSource.getLayout() != null) {
                    Layout layout = tvSource.getLayout();
                    int lineIndex = Math.min(anchor.getLineIndexInParagraph(), layout.getLineCount() - 1);
                    if (lineIndex < 0) lineIndex = 0;
                    int[] sLoc = new int[2];
                    tvSource.getLocationOnScreen(sLoc);
                    return sLoc[1] + tvSource.getPaddingTop() + layout.getLineTop(lineIndex);
                }
            }
            return Integer.MIN_VALUE;
        }

        RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(anchor.getChapterIndex());
        if (!(vh instanceof ReaderChapterAdapter.ChapterViewHolder)) {
            return Integer.MIN_VALUE;
        }
        ReaderChapterAdapter.ChapterViewHolder cvh = (ReaderChapterAdapter.ChapterViewHolder) vh;
        if (cvh.layoutParagraphs == null || anchor.getParagraphIndex() >= cvh.layoutParagraphs.getChildCount()) {
            return Integer.MIN_VALUE;
        }
        View pView = cvh.layoutParagraphs.getChildAt(anchor.getParagraphIndex());
        if (pView == null) return Integer.MIN_VALUE;

        TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
        if (tvSource == null || tvSource.getLayout() == null) return Integer.MIN_VALUE;

        Layout layout = tvSource.getLayout();
        int lineIndex = Math.min(anchor.getLineIndexInParagraph(), layout.getLineCount() - 1);
        if (lineIndex < 0) lineIndex = 0;

        int[] sLoc = new int[2];
        tvSource.getLocationOnScreen(sLoc);
        return sLoc[1] + tvSource.getPaddingTop() + layout.getLineTop(lineIndex);
    }

    public int getParagraphCharOffset(ReaderChapterAdapter adapter, int chapterIndex, int paragraphIndex) {
        if (adapter == null) return 0;
        TranslationCoordinator ptm = adapter.getTranslationCoordinator();
        List<Ao3ParagraphNode> list = ptm != null ? ptm.getChapterParagraphs(chapterIndex) : null;
        if (list != null && paragraphIndex >= 0 && paragraphIndex < list.size()) {
            return list.get(paragraphIndex).getCharOffset();
        }

        List<ReaderBlock> blocks = adapter.getBlocks();
        if (blocks != null && chapterIndex >= 0 && chapterIndex < blocks.size()) {
            ReaderBlock block = blocks.get(chapterIndex);
            CharSequence displayContent = ReaderChapterAdapter.stripLeadingChapterTitle(block.getContent(), block.getHeaderTitle());
            if (displayContent != null) {
                List<Ao3ParagraphNode> splitList = ParagraphSplitter.split(chapterIndex, displayContent.toString());
                if (paragraphIndex >= 0 && paragraphIndex < splitList.size()) {
                    return splitList.get(paragraphIndex).getCharOffset();
                }
            }
        }
        return 0;
    }

    private int computeParagraphIndexForCharOffset(ReaderChapterAdapter adapter, int chapterIndex, int charOffset) {
        if (adapter == null) return 0;
        TranslationCoordinator ptm = adapter.getTranslationCoordinator();
        List<Ao3ParagraphNode> list = ptm != null ? ptm.getChapterParagraphs(chapterIndex) : null;
        if (list == null || list.isEmpty()) {
            List<ReaderBlock> blocks = adapter.getBlocks();
            if (blocks != null && chapterIndex >= 0 && chapterIndex < blocks.size()) {
                ReaderBlock block = blocks.get(chapterIndex);
                CharSequence displayContent = ReaderChapterAdapter.stripLeadingChapterTitle(block.getContent(), block.getHeaderTitle());
                if (displayContent != null) {
                    list = ParagraphSplitter.split(chapterIndex, displayContent.toString());
                }
            }
        }

        if (list == null || list.isEmpty()) return 0;

        for (int i = list.size() - 1; i >= 0; i--) {
            Ao3ParagraphNode item = list.get(i);
            if (charOffset >= item.getCharOffset()) {
                return i;
            }
        }
        return 0;
    }
}
