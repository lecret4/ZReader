package io.github.lecret4.zreader.reader.paged;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterHeaderNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3DividerNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ErrorWidget;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NodeType;
import io.github.lecret4.zreader.reader.ao3.node.Ao3OriginNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3QuoteHelper;
import io.github.lecret4.zreader.reader.ao3.node.Ao3QuoteViewHolder;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Spinner;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SpinnerView;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TitleBylineNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ViewHolder;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;

import java.util.ArrayList;
import java.util.List;

/**
 * ViewPager2 adapter rendering pre-paginated {@link ReaderPage}s using the existing AO3 and PlainText view components.
 */
public final class ReaderPagedAdapter extends RecyclerView.Adapter<ReaderPagedAdapter.PageViewHolder> {

    public interface OnInlineRelayoutListener {
        void onInlineRelayoutRequested();
    }

    private final List<ReaderPage> pages = new ArrayList<>();
    private Ao3TypographyStyler styler;
    @Nullable
    private PlainTextRenderEngine.OnChapterActionListener actionListener;
    @Nullable
    private OnInlineRelayoutListener inlineRelayoutListener;
    private boolean isTranslationActive;
    private int padTopPx = 0;
    private int padBottomPx = 0;
    private boolean opaquePageSurface = false;
    private int pagePaperColor = Color.TRANSPARENT;
    @Nullable
    private Bitmap pageBackgroundBitmap = null;
    private int pageBackgroundOverlayColor = Color.TRANSPARENT;

    public ReaderPagedAdapter(@NonNull Ao3TypographyStyler styler,
                              @Nullable PlainTextRenderEngine.OnChapterActionListener actionListener,
                              boolean isTranslationActive) {
        this.styler = styler;
        this.actionListener = actionListener;
        this.isTranslationActive = isTranslationActive;
    }

    public void updateConfig(@NonNull Ao3TypographyStyler styler,
                             @Nullable PlainTextRenderEngine.OnChapterActionListener actionListener,
                             boolean isTranslationActive,
                             int padTopPx,
                             int padBottomPx) {
        this.styler = styler;
        this.actionListener = actionListener;
        this.isTranslationActive = isTranslationActive;
        this.padTopPx = padTopPx;
        this.padBottomPx = padBottomPx;
    }

    public void updatePageSurface(boolean opaquePageSurface,
                                  int paperColor,
                                  @Nullable Bitmap backgroundBitmap,
                                  int backgroundOverlayColor) {
        this.opaquePageSurface = opaquePageSurface;
        this.pagePaperColor = paperColor;
        this.pageBackgroundBitmap = backgroundBitmap;
        this.pageBackgroundOverlayColor = backgroundOverlayColor;
    }

    public void applyPageSurfaceToView(@NonNull View pageRoot) {
        if (!opaquePageSurface) {
            pageRoot.setBackground(null);
            return;
        }
        int opaquePaper = pagePaperColor | 0xFF000000;
        if (pageBackgroundBitmap != null && !pageBackgroundBitmap.isRecycled()) {
            Drawable existing = pageRoot.getBackground();
            if (existing instanceof CoverPageBackgroundDrawable) {
                ((CoverPageBackgroundDrawable) existing).update(opaquePaper, pageBackgroundBitmap, pageBackgroundOverlayColor);
                pageRoot.invalidate();
            } else {
                pageRoot.setBackground(new CoverPageBackgroundDrawable(opaquePaper, pageBackgroundBitmap, pageBackgroundOverlayColor));
            }
        } else {
            pageRoot.setBackgroundColor(opaquePaper);
        }
    }

    public void setInlineRelayoutListener(@Nullable OnInlineRelayoutListener listener) {
        this.inlineRelayoutListener = listener;
    }

    public void setPages(@NonNull List<ReaderPage> newPages) {
        pages.clear();
        pages.addAll(newPages);
        notifyDataSetChanged();
    }

    public void replaceAllQuietly(@NonNull List<ReaderPage> newPages) {
        pages.clear();
        pages.addAll(newPages);
    }

    public void prependPages(@NonNull List<ReaderPage> prepended) {
        if (prepended.isEmpty()) return;
        pages.addAll(0, prepended);
        notifyItemRangeInserted(0, prepended.size());
    }

    public void appendPages(@NonNull List<ReaderPage> appended) {
        if (appended.isEmpty()) return;
        int start = pages.size();
        pages.addAll(appended);
        notifyItemRangeInserted(start, appended.size());
    }

    @NonNull
    public List<ReaderPage> getPages() {
        return pages;
    }

    @Nullable
    public ReaderPage getPage(int position) {
        if (position >= 0 && position < pages.size()) {
            return pages.get(position);
        }
        return null;
    }

    @Override
    public int getItemCount() {
        return pages.size();
    }

    @NonNull
    @Override
    public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        FrameLayout root = new FrameLayout(context);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setOutlineProvider(ViewOutlineProvider.BOUNDS);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        column.setClipChildren(false);
        column.setClipToPadding(false);
        root.addView(column);

        return new PageViewHolder(root, column);
    }

    @Override
    public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
        // Clear any leftover PageTransformer state from Cover mode
        holder.itemView.setAlpha(1f);
        holder.itemView.setTranslationX(0f);
        holder.itemView.setTranslationZ(0f);

        holder.clearHolders();
        holder.pageRoot.setPadding(0, padTopPx, 0, padBottomPx);
        applyPageSurfaceToView(holder.pageRoot);

        ReaderPage page = getPage(position);
        if (page == null) {
            holder.column.removeAllViews();
            return;
        }

        holder.setScrollFallbackEnabled(page.requiresScrollFallback);
        holder.column.removeAllViews();

        Ao3ViewHolder.setupTapAndSelection(holder.pageRoot, actionListener);
        Ao3ViewHolder.setupTapAndSelection(holder.column, actionListener);

        LayoutInflater inflater = LayoutInflater.from(holder.itemView.getContext());
        for (PageSlice slice : page.slices) {
            View sliceView = renderSlice(inflater, holder, slice);
            if (sliceView != null) {
                holder.column.addView(sliceView);
            }
        }
    }

    @Override
    public void onViewRecycled(@NonNull PageViewHolder holder) {
        super.onViewRecycled(holder);
        holder.stopSpinners();
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull PageViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        holder.stopSpinners();
    }

    @Override
    public void onViewAttachedToWindow(@NonNull PageViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        holder.startSpinners();
    }

    @Nullable
    private View renderSlice(@NonNull LayoutInflater inflater,
                             @NonNull PageViewHolder pageHolder,
                             @NonNull PageSlice slice) {
        if (slice instanceof PageSlice.PlainTextHeaderSlice) {
            return renderPlainTextHeader(inflater, pageHolder, (PageSlice.PlainTextHeaderSlice) slice);
        } else if (slice instanceof PageSlice.PlainTextBodySlice) {
            return renderPlainTextBody(inflater, pageHolder, (PageSlice.PlainTextBodySlice) slice);
        } else if (slice instanceof PageSlice.PlainTextDividerSlice) {
            return renderPlainTextDivider(inflater, pageHolder, (PageSlice.PlainTextDividerSlice) slice);
        } else if (slice instanceof PageSlice.Ao3AtomicSlice) {
            return renderAo3Atomic(inflater, pageHolder, (PageSlice.Ao3AtomicSlice) slice);
        } else if (slice instanceof PageSlice.Ao3ParagraphTextSlice) {
            return renderAo3ParagraphText(inflater, pageHolder, (PageSlice.Ao3ParagraphTextSlice) slice);
        } else if (slice instanceof PageSlice.Ao3ParagraphStatusSlice) {
            return renderAo3ParagraphStatus(inflater, pageHolder, (PageSlice.Ao3ParagraphStatusSlice) slice);
        } else if (slice instanceof PageSlice.Ao3QuoteSlice) {
            return renderAo3Quote(inflater, pageHolder, (PageSlice.Ao3QuoteSlice) slice);
        } else if (slice instanceof PageSlice.Ao3TagsSlice) {
            return renderAo3Tags(inflater, pageHolder, (PageSlice.Ao3TagsSlice) slice);
        } else if (slice instanceof PageSlice.Ao3FeedbackActionSlice) {
            return renderAo3FeedbackAction(inflater, pageHolder, (PageSlice.Ao3FeedbackActionSlice) slice);
        } else if (slice instanceof PageSlice.Ao3FeedbackStreamHeaderSlice) {
            return renderAo3FeedbackHeader(inflater, pageHolder, (PageSlice.Ao3FeedbackStreamHeaderSlice) slice);
        } else if (slice instanceof PageSlice.Ao3FeedbackCommentSlice) {
            return renderAo3FeedbackComment(inflater, pageHolder, (PageSlice.Ao3FeedbackCommentSlice) slice);
        } else if (slice instanceof PageSlice.Ao3FeedbackFooterSlice) {
            return renderAo3FeedbackFooter(inflater, pageHolder, (PageSlice.Ao3FeedbackFooterSlice) slice);
        }
        return null;
    }

    @NonNull
    private View renderPlainTextHeader(@NonNull LayoutInflater inflater,
                                       @NonNull PageViewHolder pageHolder,
                                       @NonNull PageSlice.PlainTextHeaderSlice slice) {
        View v = inflater.inflate(R.layout.item_reader_chapter, pageHolder.column, false);
        v.setPadding(styler.padH, slice.padTopPx, styler.padH, 0);
        TextView tvTitle = v.findViewById(R.id.tv_item_chapter_title);
        if (tvTitle != null) {
            tvTitle.setVisibility(View.VISIBLE);
            tvTitle.setText(slice.title);
            if (styler.hasSettings) {
                tvTitle.setTypeface(styler.tf);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(28f, styler.baseFontSize + 4f));
                tvTitle.setTextColor(styler.palette.textBody);
            }
            Ao3ViewHolder.setupTapAndSelection(tvTitle, actionListener, slice.adapterPosition);
        }
        View tvContent = v.findViewById(R.id.tv_item_chapter_content);
        if (tvContent != null) tvContent.setVisibility(View.GONE);
        View paras = v.findViewById(R.id.layout_chapter_paragraphs);
        if (paras != null) paras.setVisibility(View.GONE);
        View div = v.findViewById(R.id.layout_chapter_divider);
        if (div != null) div.setVisibility(View.GONE);
        Ao3ViewHolder.setupTapAndSelection(v, actionListener, slice.adapterPosition);
        return v;
    }

    @NonNull
    private View renderPlainTextBody(@NonNull LayoutInflater inflater,
                                     @NonNull PageViewHolder pageHolder,
                                     @NonNull PageSlice.PlainTextBodySlice slice) {
        View v = inflater.inflate(R.layout.item_reader_chapter, pageHolder.column, false);
        v.setPadding(styler.padH, 0, styler.padH, 0);
        View tvTitle = v.findViewById(R.id.tv_item_chapter_title);
        if (tvTitle != null) tvTitle.setVisibility(View.GONE);
        View paras = v.findViewById(R.id.layout_chapter_paragraphs);
        if (paras != null) paras.setVisibility(View.GONE);
        View div = v.findViewById(R.id.layout_chapter_divider);
        if (div != null) div.setVisibility(View.GONE);

        TextView tvContent = v.findViewById(R.id.tv_item_chapter_content);
        if (tvContent != null) {
            tvContent.setVisibility(View.VISIBLE);
            if (styler.hasSettings) {
                tvContent.setIncludeFontPadding(false);
                tvContent.setTypeface(styler.tf);
                tvContent.setTextSize(TypedValue.COMPLEX_UNIT_SP, styler.baseFontSize);
                tvContent.setLineSpacing(0f, styler.lineSpacing);
                tvContent.setLetterSpacing(styler.letterSpacing);
                tvContent.setTextColor(styler.palette.textBody);
                Ao3ViewHolder.applyCleanTypography(tvContent);
            }
            int s = Math.max(0, Math.min(slice.charStart, slice.displayContent.length()));
            int e = Math.max(s, Math.min(slice.charEnd, slice.displayContent.length()));
            CharSequence sub = slice.displayContent.subSequence(s, e);
            if (slice.applyParagraphSpacing && styler.paraSpacing > 0 && sub.length() > 0) {
                int spacingPx = styler.dpToPx(styler.paraSpacing);
                SpannableString sp = new SpannableString(sub);
                sp.setSpan(new ReaderPagePaginator.NewlineOnlyParagraphSpacingSpan(spacingPx), 0, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tvContent.setTextIsSelectable(false);
                tvContent.setText(sp);
            } else {
                tvContent.setTextIsSelectable(false);
                tvContent.setText(sub);
            }
            tvContent.post(() -> tvContent.setTextIsSelectable(true));
            Ao3ViewHolder.setupTapAndSelection(tvContent, actionListener, slice.adapterPosition);
        }
        Ao3ViewHolder.setupTapAndSelection(v, actionListener, slice.adapterPosition);
        return v;
    }

    @NonNull
    private View renderPlainTextDivider(@NonNull LayoutInflater inflater,
                                        @NonNull PageViewHolder pageHolder,
                                        @NonNull PageSlice.PlainTextDividerSlice slice) {
        View v = inflater.inflate(R.layout.item_reader_chapter, pageHolder.column, false);
        v.setPadding(styler.padH, 0, styler.padH, slice.padBottomPx);
        View tvTitle = v.findViewById(R.id.tv_item_chapter_title);
        if (tvTitle != null) tvTitle.setVisibility(View.GONE);
        View tvContent = v.findViewById(R.id.tv_item_chapter_content);
        if (tvContent != null) tvContent.setVisibility(View.GONE);
        View paras = v.findViewById(R.id.layout_chapter_paragraphs);
        if (paras != null) paras.setVisibility(View.GONE);
        View div = v.findViewById(R.id.layout_chapter_divider);
        if (div != null) div.setVisibility(View.VISIBLE);
        View divLine = v.findViewById(R.id.view_chapter_divider_line);
        if (divLine != null && styler.hasSettings) {
            divLine.setBackgroundColor(styler.palette.carveDivider);
        }
        Ao3ViewHolder.setupTapAndSelection(v, actionListener, slice.adapterPosition);
        return v;
    }

    @NonNull
    private View renderAo3Atomic(@NonNull LayoutInflater inflater,
                                 @NonNull PageViewHolder pageHolder,
                                 @NonNull PageSlice.Ao3AtomicSlice slice) {
        Ao3Node node = slice.node;
        Ao3NodeType type = node.getNodeType();
        Ao3ViewHolder holder;
        switch (type) {
            case ORIGIN:
                holder = new Ao3OriginNode.Ao3OriginViewHolder(inflater.inflate(R.layout.item_ao3_origin, pageHolder.column, false));
                break;
            case TITLE_BYLINE:
                holder = new Ao3TitleBylineNode.Ao3TitleBylineViewHolder(inflater.inflate(R.layout.item_ao3_title_byline, pageHolder.column, false));
                break;
            case CHAPTER_HEADER:
                holder = new Ao3ChapterHeaderNode.Ao3ChapterHeaderViewHolder(inflater.inflate(R.layout.item_ao3_chapter_header, pageHolder.column, false));
                break;
            case DIVIDER:
                holder = new Ao3DividerNode.Ao3DividerViewHolder(inflater.inflate(R.layout.item_ao3_divider, pageHolder.column, false));
                break;
            case AFTERWORD:
            default:
                holder = new Ao3AfterwordNode.Ao3AfterwordViewHolder(inflater.inflate(R.layout.item_ao3_afterword, pageHolder.column, false));
                break;
        }
        node.onBindViewHolder(holder, styler, actionListener, slice.hasNextBodyNode, isTranslationActive);
        pageHolder.registerAo3Holder(holder);
        return holder.itemView;
    }

    @NonNull
    private View renderAo3ParagraphText(@NonNull LayoutInflater inflater,
                                        @NonNull PageViewHolder pageHolder,
                                        @NonNull PageSlice.Ao3ParagraphTextSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_paragraph, pageHolder.column, false);
        styler.setPaddingPx(v, 0, slice.bottomGapPx);
        TextView tvSource = v.findViewById(R.id.tv_paragraph_source);
        View layoutLoading = v.findViewById(R.id.layout_paragraph_loading);
        TextView tvTarget = v.findViewById(R.id.tv_paragraph_target);
        if (layoutLoading != null) layoutLoading.setVisibility(View.GONE);

        int s = Math.max(0, Math.min(slice.charStart, slice.fullStyledText.length()));
        int e = Math.max(s, Math.min(slice.charEnd, slice.fullStyledText.length()));
        CharSequence sub = (s == 0 && e == slice.fullStyledText.length())
                ? slice.fullStyledText
                : slice.fullStyledText.subSequence(s, e);

        TextView activeTv = slice.isSource ? tvSource : tvTarget;
        TextView inactiveTv = slice.isSource ? tvTarget : tvSource;
        if (inactiveTv != null) inactiveTv.setVisibility(View.GONE);
        if (activeTv != null) {
            activeTv.setVisibility(View.VISIBLE);
            styler.applyBodyTypography(activeTv);
            activeTv.setTextIsSelectable(false);
            activeTv.setText(sub);
            activeTv.post(() -> activeTv.setTextIsSelectable(true));
            Ao3ViewHolder.setupTapAndSelection(activeTv, actionListener, slice.isAo3Doc ? slice.chapterIndex : slice.adapterPosition);
        }
        Ao3ViewHolder.setupTapAndSelection(v, actionListener, slice.isAo3Doc ? slice.chapterIndex : slice.adapterPosition);
        return v;
    }

    @NonNull
    private View renderAo3ParagraphStatus(@NonNull LayoutInflater inflater,
                                          @NonNull PageViewHolder pageHolder,
                                          @NonNull PageSlice.Ao3ParagraphStatusSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_paragraph, pageHolder.column, false);
        styler.setPaddingPx(v, slice.topGapPx, slice.bottomGapPx);
        TextView tvSource = v.findViewById(R.id.tv_paragraph_source);
        FrameLayout layoutLoading = v.findViewById(R.id.layout_paragraph_loading);
        TextView tvTarget = v.findViewById(R.id.tv_paragraph_target);
        if (tvTarget != null) tvTarget.setVisibility(View.GONE);

        if (slice.kind == PageSlice.Ao3ParagraphStatusSlice.Kind.BLANK_LINE) {
            if (layoutLoading != null) layoutLoading.setVisibility(View.GONE);
            if (tvSource != null) {
                tvSource.setVisibility(View.VISIBLE);
                styler.applyBodyTypography(tvSource);
                Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();
                int fontLineHeight = Math.max(1, fm.bottom - fm.top);
                tvSource.setText("");
                tvSource.setMinHeight(Math.round(fontLineHeight * styler.lineSpacing));
                tvSource.setTextIsSelectable(false);
                Ao3ViewHolder.setupTapAndSelection(tvSource, actionListener, slice.adapterPosition);
            }
        } else if (slice.kind == PageSlice.Ao3ParagraphStatusSlice.Kind.LOADING) {
            if (tvSource != null) tvSource.setVisibility(View.GONE);
            if (layoutLoading != null) {
                layoutLoading.setVisibility(View.VISIBLE);
                layoutLoading.removeAllViews();
                if (slice.isAo3Doc) {
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(v.getContext());
                    int spinnerSizePx = (int) (13f * styler.density + 0.5f);
                    spinnerView.setSpinnerDrawable(new Ao3Spinner.Drawable(styler.palette.accentPrimary, spinnerSizePx));
                    layoutLoading.addView(spinnerView);
                    Ao3ViewHolder holder = new Ao3ViewHolder(v) {};
                    holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                    holder.startSpinners();
                    pageHolder.registerAo3Holder(holder);
                } else {
                    ProgressBar pb = new ProgressBar(v.getContext(), null, android.R.attr.progressBarStyleSmall);
                    pb.setIndeterminateTintList(ColorStateList.valueOf(styler.palette.textBody));
                    layoutLoading.addView(pb);
                }
            }
        } else {
            if (tvSource != null) tvSource.setVisibility(View.GONE);
            if (layoutLoading != null) {
                Ao3ErrorWidget.bindParagraphError(layoutLoading, styler, slice.node, actionListener);
            }
        }
        Ao3ViewHolder.setupTapAndSelection(v, actionListener, slice.isAo3Doc ? slice.chapterIndex : slice.adapterPosition);
        return v;
    }

    @NonNull
    private View renderAo3Quote(@NonNull LayoutInflater inflater,
                                @NonNull PageViewHolder pageHolder,
                                @NonNull PageSlice.Ao3QuoteSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_quote, pageHolder.column, false);
        Ao3QuoteViewHolder holder = new Ao3QuoteViewHolder(v);
        Ao3QuoteHelper.bindQuoteHolder(
                holder,
                slice.node,
                styler,
                actionListener,
                slice.quoteTitle,
                slice.showTitle,
                slice.padTopPx,
                slice.padBottomPx,
                slice.items
        );
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    @NonNull
    private View renderAo3Tags(@NonNull LayoutInflater inflater,
                               @NonNull PageViewHolder pageHolder,
                               @NonNull PageSlice.Ao3TagsSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_tags, pageHolder.column, false);
        Ao3TagsNode.Ao3TagsViewHolder holder = new Ao3TagsNode.Ao3TagsViewHolder(v);
        slice.node.bindRowSlices(
                holder,
                styler,
                actionListener,
                isTranslationActive,
                slice.rowSlices,
                slice.isFirstSlice,
                slice.isLastSlice,
                slice.showErrorBanner,
                () -> {
                    if (inlineRelayoutListener != null) {
                        inlineRelayoutListener.onInlineRelayoutRequested();
                    }
                }
        );
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    @NonNull
    private View renderAo3FeedbackAction(@NonNull LayoutInflater inflater,
                                         @NonNull PageViewHolder pageHolder,
                                         @NonNull PageSlice.Ao3FeedbackActionSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, pageHolder.column, false);
        Ao3ChapterFeedbackNode.FeedbackViewHolder holder = new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
        slice.node.bindActionBarSlice(holder, styler, actionListener, isTranslationActive, slice.compactTopOnly);
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    @NonNull
    private View renderAo3FeedbackHeader(@NonNull LayoutInflater inflater,
                                         @NonNull PageViewHolder pageHolder,
                                         @NonNull PageSlice.Ao3FeedbackStreamHeaderSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, pageHolder.column, false);
        Ao3ChapterFeedbackNode.FeedbackViewHolder holder = new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
        slice.node.bindStreamHeaderSlice(holder, styler, actionListener);
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    @NonNull
    private View renderAo3FeedbackComment(@NonNull LayoutInflater inflater,
                                          @NonNull PageViewHolder pageHolder,
                                          @NonNull PageSlice.Ao3FeedbackCommentSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, pageHolder.column, false);
        Ao3ChapterFeedbackNode.FeedbackViewHolder holder = new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
        slice.node.bindSingleCommentSlice(holder, styler, slice.commentInfo, actionListener, isTranslationActive);
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    @NonNull
    private View renderAo3FeedbackFooter(@NonNull LayoutInflater inflater,
                                         @NonNull PageViewHolder pageHolder,
                                         @NonNull PageSlice.Ao3FeedbackFooterSlice slice) {
        View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, pageHolder.column, false);
        Ao3ChapterFeedbackNode.FeedbackViewHolder holder = new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
        slice.node.bindFooterSlice(holder, styler, actionListener, slice.showErrorBanner, slice.plan);
        pageHolder.registerAo3Holder(holder);
        return v;
    }

    public static final class PageViewHolder extends RecyclerView.ViewHolder {
        final FrameLayout pageRoot;
        final LinearLayout column;
        @Nullable
        NestedScrollView fallbackScrollView;
        final List<Ao3ViewHolder> activeHolders = new ArrayList<>();

        PageViewHolder(@NonNull FrameLayout pageRoot, @NonNull LinearLayout column) {
            super(pageRoot);
            this.pageRoot = pageRoot;
            this.column = column;
        }

        void setScrollFallbackEnabled(boolean enabled) {
            if (enabled) {
                if (fallbackScrollView == null) {
                    fallbackScrollView = new NestedScrollView(pageRoot.getContext());
                    fallbackScrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
                    fallbackScrollView.setVerticalScrollBarEnabled(false);
                    fallbackScrollView.setLayoutParams(new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                }
                if (column.getParent() != fallbackScrollView) {
                    if (column.getParent() instanceof ViewGroup) {
                        ((ViewGroup) column.getParent()).removeView(column);
                    }
                    fallbackScrollView.removeAllViews();
                    fallbackScrollView.addView(column);
                }
                if (fallbackScrollView.getParent() != pageRoot) {
                    pageRoot.removeAllViews();
                    pageRoot.addView(fallbackScrollView);
                }
            } else {
                if (column.getParent() != pageRoot) {
                    if (column.getParent() instanceof ViewGroup) {
                        ((ViewGroup) column.getParent()).removeView(column);
                    }
                    pageRoot.removeAllViews();
                    pageRoot.addView(column);
                }
            }
        }

        void registerAo3Holder(@NonNull Ao3ViewHolder holder) {
            activeHolders.add(holder);
        }

        void clearHolders() {
            stopSpinners();
            activeHolders.clear();
        }

        void startSpinners() {
            for (Ao3ViewHolder h : activeHolders) {
                h.startSpinners();
            }
        }

        void stopSpinners() {
            for (Ao3ViewHolder h : activeHolders) {
                h.stopSpinners();
            }
        }
    }

    /**
     * Lightweight opaque Drawable that mirrors {@code iv_reader_bg_image} (CENTER_CROP)
     * plus {@code view_reader_bg_overlay} scrim directly onto a page root so overlapping
     * pages in COVER transition mode completely occlude underlying pages without allocating
     * extra bitmaps.
     */
    private static final class CoverPageBackgroundDrawable extends Drawable {

        private int baseColor;
        @Nullable
        private Bitmap bitmap;
        private int overlayColor;
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix drawMatrix = new Matrix();

        CoverPageBackgroundDrawable(int baseColor, @Nullable Bitmap bitmap, int overlayColor) {
            this.baseColor = baseColor | 0xFF000000;
            this.bitmap = bitmap;
            this.overlayColor = overlayColor;
        }

        void update(int baseColor, @Nullable Bitmap bitmap, int overlayColor) {
            this.baseColor = baseColor | 0xFF000000;
            this.bitmap = bitmap;
            this.overlayColor = overlayColor;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            int vw = bounds.width();
            int vh = bounds.height();
            if (vw <= 0 || vh <= 0) return;

            canvas.save();
            canvas.clipRect(bounds);
            canvas.drawColor(baseColor);

            if (bitmap != null && !bitmap.isRecycled()) {
                int bw = bitmap.getWidth();
                int bh = bitmap.getHeight();
                if (bw > 0 && bh > 0) {
                    float scale = Math.max((float) vw / bw, (float) vh / bh);
                    float dx = bounds.left + (vw - bw * scale) * 0.5f;
                    float dy = bounds.top + (vh - bh * scale) * 0.5f;
                    drawMatrix.reset();
                    drawMatrix.setScale(scale, scale);
                    drawMatrix.postTranslate(dx, dy);
                    canvas.drawBitmap(bitmap, drawMatrix, bitmapPaint);
                }
            }

            if (Color.alpha(overlayColor) > 0) {
                canvas.drawColor(overlayColor);
            }
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            // Opacity is controlled at View level by PageTransformer; page surface stays opaque.
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            bitmapPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
