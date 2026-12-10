package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shared layout and view-binding helper for AO3 quote cards (Summary, Preface Notes, Chapter Notes, End Notes).
 * Used by both vertical scroll mode and horizontal paged slicing so typography, margins, spinners, and errors match 1:1.
 */
public final class Ao3QuoteHelper {

    private Ao3QuoteHelper() {}

    public static final class QuoteItem {
        public enum Type {
            TEXT,
            SPINNER,
            ERROR
        }

        public final Type type;
        @NonNull
        public final CharSequence text;
        public final boolean isTranslation;
        public final int bottomMarginPx;

        public QuoteItem(@NonNull Type type, @NonNull CharSequence text, boolean isTranslation, int bottomMarginPx) {
            this.type = type;
            this.text = text;
            this.isTranslation = isTranslation;
            this.bottomMarginPx = Math.max(0, bottomMarginPx);
        }
    }

    public static final class QuoteSliceItem {
        @NonNull
        public final QuoteItem item;
        public final int charStart;
        public final int charEnd;
        public final int bottomMarginPx;

        public QuoteSliceItem(@NonNull QuoteItem item, int charStart, int charEnd, int bottomMarginPx) {
            this.item = item;
            this.charStart = charStart;
            this.charEnd = charEnd;
            this.bottomMarginPx = Math.max(0, bottomMarginPx);
        }

        public static QuoteSliceItem full(@NonNull QuoteItem item) {
            return new QuoteSliceItem(item, 0, item.text.length(), item.bottomMarginPx);
        }
    }

    @NonNull
    public static List<QuoteItem> buildItems(@NonNull Ao3Node node,
                                             @NonNull List<CharSequence> origParas,
                                             @NonNull List<CharSequence> transParas,
                                             boolean partEnabled,
                                             boolean isTranslationActive,
                                             boolean bilingual,
                                             boolean byParagraph,
                                             @NonNull Ao3TypographyStyler styler) {
        List<QuoteItem> items = new ArrayList<>();
        boolean activeEnabled = isTranslationActive && partEnabled;
        boolean isTranslating = activeEnabled && node.isTranslating();
        boolean isError = activeEnabled && node.isError();
        boolean hasTrans = activeEnabled && !transParas.isEmpty() && hasAnyValidTranslation(transParas, origParas, node);
        int retainedMask = styler.retainedStyleMask;
        int spinnerTopGap = Math.max(styler.dpToPx(4), styler.origTransGapPx);

        if (isTranslating) {
            if (bilingual && byParagraph) {
                for (int i = 0; i < origParas.size(); i++) {
                    CharSequence origStyled = styler.renderOriginalText(origParas.get(i));
                    items.add(new QuoteItem(QuoteItem.Type.TEXT, origStyled, false, styler.origTransGapPx));

                    CharSequence tText = i < transParas.size() ? transParas.get(i) : null;
                    int nextGap = (i < origParas.size() - 1) ? styler.paraGapPx : 0;
                    if (Ao3Node.Data.hasValidTranslation(tText)) {
                        items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderTranslatedText(tText, retainedMask), true, nextGap));
                    } else {
                        items.add(new QuoteItem(QuoteItem.Type.SPINNER, "", false, nextGap));
                    }
                }
            } else {
                for (int i = 0; i < origParas.size(); i++) {
                    int gap = (i < origParas.size() - 1) ? styler.paraGapPx : spinnerTopGap;
                    items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderOriginalText(origParas.get(i)), false, gap));
                }
                items.add(new QuoteItem(QuoteItem.Type.SPINNER, "", false, 0));
            }
            return items;
        }

        if (isError) {
            for (int i = 0; i < origParas.size(); i++) {
                int gap = (i < origParas.size() - 1) ? styler.paraGapPx : spinnerTopGap;
                items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderOriginalText(origParas.get(i)), false, gap));
            }
            items.add(new QuoteItem(QuoteItem.Type.ERROR, "", false, 0));
            return items;
        }

        if (hasTrans) {
            if (!bilingual) {
                for (int i = 0; i < transParas.size(); i++) {
                    CharSequence tText = transParas.get(i);
                    CharSequence displayText = Ao3Node.Data.hasValidTranslation(tText)
                            ? styler.renderTranslatedText(tText, retainedMask)
                            : (i < origParas.size() ? styler.renderOriginalText(origParas.get(i)) : "");
                    int gap = (i < transParas.size() - 1) ? styler.paraGapPx : 0;
                    items.add(new QuoteItem(QuoteItem.Type.TEXT, displayText, false, gap));
                }
            } else if (byParagraph) {
                int maxCount = Math.max(origParas.size(), transParas.size());
                for (int i = 0; i < maxCount; i++) {
                    CharSequence oText = i < origParas.size() ? styler.renderOriginalText(origParas.get(i)) : "";
                    CharSequence tText = i < transParas.size() ? transParas.get(i) : null;
                    boolean hasValidTrans = Ao3Node.Data.hasValidTranslation(tText);
                    int origGap = hasValidTrans ? styler.origTransGapPx : ((i < maxCount - 1) ? styler.paraGapPx : 0);
                    items.add(new QuoteItem(QuoteItem.Type.TEXT, oText, false, origGap));
                    if (hasValidTrans) {
                        int transGap = (i < maxCount - 1) ? styler.paraGapPx : 0;
                        items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderTranslatedText(tText, retainedMask), true, transGap));
                    }
                }
            } else {
                boolean hasAnyValidTrans = false;
                for (CharSequence t : transParas) {
                    if (Ao3Node.Data.hasValidTranslation(t)) {
                        hasAnyValidTrans = true;
                        break;
                    }
                }
                for (int i = 0; i < origParas.size(); i++) {
                    int gap = (i < origParas.size() - 1) ? styler.paraGapPx : (hasAnyValidTrans ? styler.origTransGapPx : 0);
                    items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderOriginalText(origParas.get(i)), false, gap));
                }
                int lastValidIdx = -1;
                for (int i = transParas.size() - 1; i >= 0; i--) {
                    if (Ao3Node.Data.hasValidTranslation(transParas.get(i))) {
                        lastValidIdx = i;
                        break;
                    }
                }
                for (int i = 0; i < transParas.size(); i++) {
                    CharSequence tText = transParas.get(i);
                    if (Ao3Node.Data.hasValidTranslation(tText)) {
                        int gap = (i < lastValidIdx) ? styler.paraGapPx : 0;
                        items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderTranslatedText(tText, retainedMask), true, gap));
                    }
                }
            }
            return items;
        }

        for (int i = 0; i < origParas.size(); i++) {
            int gap = (i < origParas.size() - 1) ? styler.paraGapPx : 0;
            items.add(new QuoteItem(QuoteItem.Type.TEXT, styler.renderOriginalText(origParas.get(i)), false, gap));
        }
        return items;
    }

    private static boolean hasAnyValidTranslation(@NonNull List<CharSequence> transParas,
                                                  @NonNull List<CharSequence> origParas,
                                                  @NonNull Ao3Node node) {
        Ao3Node.Data data = node.getTranslationData();
        return data != null && !data.isEmpty();
    }

    @NonNull
    public static List<QuoteSliceItem> asFullSliceItems(@NonNull List<QuoteItem> items) {
        if (items.isEmpty()) return Collections.emptyList();
        List<QuoteSliceItem> result = new ArrayList<>(items.size());
        for (QuoteItem item : items) {
            result.add(QuoteSliceItem.full(item));
        }
        return result;
    }

    public static void bindQuoteHolder(@NonNull Ao3QuoteViewHolder holder,
                                       @NonNull Ao3Node node,
                                       @NonNull Ao3TypographyStyler styler,
                                       @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                       @Nullable CharSequence quoteTitle,
                                       boolean showTitle,
                                       int padTopPx,
                                       int padBottomPx,
                                       @NonNull List<QuoteSliceItem> sliceItems) {
        Context context = holder.itemView.getContext();
        styler.setPaddingPx(holder.itemView, padTopPx, padBottomPx);

        if (holder.tvQuoteTitle != null) {
            if (showTitle) {
                holder.tvQuoteTitle.setVisibility(View.VISIBLE);
                styler.applyQuoteTitleTypography(holder.tvQuoteTitle, styler.palette.accentPrimary, quoteTitle, listener);
            } else {
                holder.tvQuoteTitle.setVisibility(View.GONE);
            }
        }

        if (holder.viewQuoteBar != null) {
            holder.viewQuoteBar.setBackgroundColor(styler.palette.accentPrimary);
        }

        if (holder.layoutQuoteParagraphs != null) {
            holder.clearSpinners();
            holder.layoutQuoteParagraphs.removeAllViews();
            int spinnerSizePx = (int) (13f * styler.density + 0.5f);

            for (QuoteSliceItem slice : sliceItems) {
                QuoteItem item = slice.item;
                if (item.type == QuoteItem.Type.TEXT) {
                    int s = Math.max(0, Math.min(slice.charStart, item.text.length()));
                    int e = Math.max(s, Math.min(slice.charEnd, item.text.length()));
                    CharSequence sub = (s == 0 && e == item.text.length())
                            ? item.text
                            : item.text.subSequence(s, e);
                    TextView tv = styler.createQuoteParagraphTextView(context, sub, item.isTranslation, listener);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = slice.bottomMarginPx;
                    tv.setLayoutParams(lp);
                    holder.layoutQuoteParagraphs.addView(tv);
                } else if (item.type == QuoteItem.Type.SPINNER) {
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, styler.palette.accentPrimary, spinnerSizePx);
                    LinearLayout.LayoutParams lpSpin = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lpSpin.bottomMargin = slice.bottomMarginPx;
                    spinnerView.setLayoutParams(lpSpin);
                    holder.layoutQuoteParagraphs.addView(spinnerView);
                    holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                } else if (item.type == QuoteItem.Type.ERROR) {
                    TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, node, listener);
                    LinearLayout.LayoutParams lpErr = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lpErr.bottomMargin = slice.bottomMarginPx;
                    errorTv.setLayoutParams(lpErr);
                    holder.layoutQuoteParagraphs.addView(errorTv);
                }
            }
        }

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        } else {
            holder.stopSpinners();
        }

        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
    }

    @NonNull
    private static CharSequence trimTrailingLineBreak(@NonNull CharSequence cs) {
        int end = cs.length();
        while (end > 0 && (cs.charAt(end - 1) == '\n' || cs.charAt(end - 1) == '\r')) {
            end--;
        }
        return (end == cs.length()) ? cs : cs.subSequence(0, end);
    }
}
