package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 统一附注节点 (Ao3NotesNode)
 * 统合全书前言附注 (PREFACE_NOTES)、章前附注 (CHAPTER_NOTES) 与章尾附注 (ENDNOTES)。
 * 支持多段落展示、notice提示语渲染、行间距与段间距排版、双语对照、加载Spinner、
 * 以及根据设置项彻底过滤无意义备注或隐藏标题。
 */
public class Ao3NotesNode extends Ao3Node {

    private final Ao3NotesNode.Data originalData;
    private Ao3NotesNode.Data translationData;

    public Ao3NotesNode(@NonNull Ao3NodeType nodeType,
                        @NonNull String quoteTitle,
                        @Nullable List<CharSequence> paragraphs,
                        @Nullable String notice,
                        @Nullable String endnotesId,
                        long startOffset, long endOffset,
                        int chapterIndex, int nodeIndex) {
        super(nodeType, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3NotesNode.Data(Language.AUTO.getCode(), quoteTitle, paragraphs, notice, endnotesId, nodeType);
    }

    public static Ao3NotesNode createPrefaceNotes(@Nullable List<CharSequence> paragraphs,
                                                  long startOffset, long endOffset,
                                                  int chapterIndex, int nodeIndex) {
        return new Ao3NotesNode(Ao3NodeType.PREFACE_NOTES, "Notes", paragraphs, null, null,
                startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public static Ao3NotesNode createPrefaceNotes(@Nullable CharSequence notesText,
                                                  long startOffset, long endOffset,
                                                  int chapterIndex, int nodeIndex) {
        List<CharSequence> list = new ArrayList<>();
        if (notesText != null && notesText.length() > 0) {
            list.add(notesText);
        }
        return createPrefaceNotes(list, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public static Ao3NotesNode createChapterNotes(@Nullable List<CharSequence> paragraphs,
                                                  @Nullable String notice,
                                                  long startOffset, long endOffset,
                                                  int chapterIndex, int nodeIndex) {
        return new Ao3NotesNode(Ao3NodeType.CHAPTER_NOTES, "Chapter Notes", paragraphs, notice, null,
                startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public static Ao3NotesNode createChapterNotes(@Nullable CharSequence notesText,
                                                  @Nullable String notice,
                                                  long startOffset, long endOffset,
                                                  int chapterIndex, int nodeIndex) {
        List<CharSequence> list = new ArrayList<>();
        if (notesText != null && notesText.length() > 0) {
            list.add(notesText);
        }
        return createChapterNotes(list, notice, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public static Ao3NotesNode createEndnotes(@Nullable List<CharSequence> paragraphs,
                                              @Nullable String endnotesId,
                                              long startOffset, long endOffset,
                                              int chapterIndex, int nodeIndex) {
        return new Ao3NotesNode(Ao3NodeType.ENDNOTES, "End Notes", paragraphs, null, endnotesId,
                startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public static Ao3NotesNode createEndnotes(@Nullable CharSequence endnotesText,
                                              @Nullable String endnotesId,
                                              long startOffset, long endOffset,
                                              int chapterIndex, int nodeIndex) {
        List<CharSequence> list = new ArrayList<>();
        if (endnotesText != null && endnotesText.length() > 0) {
            list.add(endnotesText);
        }
        return createEndnotes(list, endnotesId, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    @NonNull
    @Override
    public Ao3NotesNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3NotesNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3NotesNode.Data) {
            this.translationData = (Ao3NotesNode.Data) data;
        }
    }

    public List<CharSequence> getParagraphs() {
        return originalData.getParagraphs();
    }

    @NonNull
    public String getNotice() {
        return originalData.getNotice();
    }

    @Nullable
    public String getEndnotesId() {
        return originalData.getEndnotesId();
    }

    public CharSequence getEndnotesText() {
        return getText();
    }

    @Override
    public boolean isBodyNode() {
        return getNodeType() != Ao3NodeType.PREFACE_NOTES;
    }

    @Override
    public CharSequence getText() {
        StringBuilder sb = new StringBuilder();
        for (CharSequence p : originalData.getParagraphs()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(p);
        }
        String notice = originalData.getNotice();
        if (!notice.isEmpty()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(notice);
        }
        String s = sb.toString();
        return s.indexOf('<') >= 0 ? SimpleStyleCodec.stripAllStyleTags(s) : s;
    }

    @Override
    public String getSettingPartKey() {
        return "author_notes";
    }

    @NonNull
    @Override
    public String getSourceTextForTranslation() {
        return getText().toString();
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3QuoteViewHolder)) return;
        Ao3QuoteViewHolder holder = (Ao3QuoteViewHolder) rawHolder;

        Context context = holder.itemView.getContext();
        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);

        // 1. 无意义内容过滤判断
        boolean filterMeaningless = (settings != null) && Boolean.TRUE.equals(
                settings.get(SettingKey.AO3_NOTES_FILTER_MEANINGLESS, Boolean.class, settingCtx, false));
        if (filterMeaningless && isMeaninglessNote(getText())) {
            // 启用过滤且无意义：整个节点完全隐藏且尺寸为 0，不占任何空间
            holder.clearSpinners();
            if (holder.layoutQuoteParagraphs != null) {
                holder.layoutQuoteParagraphs.removeAllViews();
            }
            holder.itemView.setVisibility(View.GONE);
            RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) holder.itemView.getLayoutParams();
            if (lp == null) {
                lp = new RecyclerView.LayoutParams(0, 0);
            } else {
                lp.width = 0;
                lp.height = 0;
            }
            holder.itemView.setLayoutParams(lp);
            return;
        }

        // 未过滤：正常可见并恢复正常尺寸
        holder.itemView.setVisibility(View.VISIBLE);
        RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) holder.itemView.getLayoutParams();
        if (lp == null) {
            lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        holder.itemView.setLayoutParams(lp);

        // 2. 根据节点类型应用不同的内边距
        if (getNodeType() == Ao3NodeType.PREFACE_NOTES) {
            styler.setPaddingDp(holder.itemView, 12, 16);
        } else {
            int padBottom = hasNextBodyNode ? styler.paraGapPx : styler.dpToPx(14);
            styler.setPaddingPx(holder.itemView, styler.dpToPx(10), padBottom);
        }

        // 3. 标题显隐（仅控制未过滤节点之标题）与样式
        boolean hideHeader = (settings != null) && Boolean.TRUE.equals(
                settings.get(SettingKey.AO3_NOTES_HIDE_HEADER, Boolean.class, settingCtx, false));
        boolean notesEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "author_notes");
        String quoteTitle = (translationData != null && notesEnabled) ? translationData.getQuoteTitle() : originalData.getQuoteTitle();

        if (holder.tvQuoteTitle != null) {
            if (hideHeader) {
                holder.tvQuoteTitle.setVisibility(View.GONE);
            } else {
                holder.tvQuoteTitle.setVisibility(View.VISIBLE);
                styler.applyQuoteTitleTypography(holder.tvQuoteTitle, styler.palette.accentPrimary, quoteTitle, listener);
            }
        }

        if (holder.viewQuoteBar != null) {
            holder.viewQuoteBar.setBackgroundColor(styler.palette.accentPrimary);
        }

        // 4. 正文段落及 notice 渲染
        if (holder.layoutQuoteParagraphs != null) {
            holder.clearSpinners();
            holder.layoutQuoteParagraphs.removeAllViews();

            boolean bilingual = (settings != null) && Boolean.TRUE.equals(
                    settings.get(SettingKey.AO3_NOTES_PRESENTATION, Boolean.class, settingCtx, false));
            boolean byParagraph = true;
            boolean isTranslating = notesEnabled && isTranslationActive && isTranslating();
            boolean isError = notesEnabled && isTranslationActive && isError();

            List<CharSequence> origParas = originalData.getAllParagraphs();
            List<CharSequence> transParas = (translationData != null) ? translationData.getAllParagraphs() : Collections.emptyList();
            boolean hasTrans = notesEnabled && translationData != null && !translationData.isEmpty();
            int retainedMask = SimpleStyleCodec.resolveReaderRetainedMask(settings, settingCtx);

            int spinnerSizePx = (int) (13f * styler.density + 0.5f);
            int spinnerTopGap = (int) (styler.paraGapPx * 0.4f);

            if (isTranslating) {
                if (bilingual) {
                    for (int i = 0; i < origParas.size(); i++) {
                        TextView tvOrig = styler.createQuoteParagraphTextView(context, styler.renderOriginalText(origParas.get(i)), false, listener);
                        LinearLayout.LayoutParams lpOrig = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lpOrig.bottomMargin = spinnerTopGap;
                        tvOrig.setLayoutParams(lpOrig);
                        holder.layoutQuoteParagraphs.addView(tvOrig);

                        CharSequence tText = i < transParas.size() ? transParas.get(i) : null;
                        if (Ao3Node.Data.hasValidTranslation(tText)) {
                            TextView tvTrans = styler.createQuoteParagraphTextView(context, styler.renderTranslatedText(tText, retainedMask), true, listener);
                            LinearLayout.LayoutParams lpTrans = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (i < origParas.size() - 1) lpTrans.bottomMargin = styler.paraGapPx;
                            tvTrans.setLayoutParams(lpTrans);
                            holder.layoutQuoteParagraphs.addView(tvTrans);
                        } else {
                            Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, styler.palette.accentPrimary, spinnerSizePx);
                            LinearLayout.LayoutParams lpSpin = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (i < origParas.size() - 1) lpSpin.bottomMargin = styler.paraGapPx;
                            spinnerView.setLayoutParams(lpSpin);
                            holder.layoutQuoteParagraphs.addView(spinnerView);
                            holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                        }
                    }
                } else {
                    for (int i = 0; i < origParas.size(); i++) {
                        TextView tv = styler.createQuoteParagraphTextView(context, styler.renderOriginalText(origParas.get(i)), false, listener);
                        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (i < origParas.size() - 1) {
                            itemLp.bottomMargin = styler.paraGapPx;
                        } else {
                            itemLp.bottomMargin = spinnerTopGap;
                        }
                        tv.setLayoutParams(itemLp);
                        holder.layoutQuoteParagraphs.addView(tv);
                    }
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, styler.palette.accentPrimary, spinnerSizePx);
                    LinearLayout.LayoutParams lpSpin = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    spinnerView.setLayoutParams(lpSpin);
                    holder.layoutQuoteParagraphs.addView(spinnerView);
                    holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                }
            } else if (isError) {
                // 翻译失败：展示完整原文，文末换行呈现精简错误描述与重试图标
                for (int i = 0; i < origParas.size(); i++) {
                    TextView tv = styler.createQuoteParagraphTextView(context, styler.renderOriginalText(origParas.get(i)), false, listener);
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i < origParas.size() - 1) {
                        itemLp.bottomMargin = styler.paraGapPx;
                    } else {
                        itemLp.bottomMargin = spinnerTopGap;
                    }
                    tv.setLayoutParams(itemLp);
                    holder.layoutQuoteParagraphs.addView(tv);
                }
                TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, this, listener);
                LinearLayout.LayoutParams lpErr = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                errorTv.setLayoutParams(lpErr);
                holder.layoutQuoteParagraphs.addView(errorTv);
            } else if (hasTrans) {
                if (!bilingual) {
                    for (int i = 0; i < transParas.size(); i++) {
                        CharSequence tText = transParas.get(i);
                        CharSequence displayText = Ao3Node.Data.hasValidTranslation(tText)
                                ? styler.renderTranslatedText(tText, retainedMask)
                                : (i < origParas.size() ? styler.renderOriginalText(origParas.get(i)) : "");
                        TextView tv = styler.createQuoteParagraphTextView(context, displayText, false, listener);
                        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (i < transParas.size() - 1) itemLp.bottomMargin = styler.paraGapPx;
                        tv.setLayoutParams(itemLp);
                        holder.layoutQuoteParagraphs.addView(tv);
                    }
                } else if (byParagraph) {
                    int maxCount = Math.max(origParas.size(), transParas.size());
                    for (int i = 0; i < maxCount; i++) {
                        CharSequence oText = i < origParas.size() ? styler.renderOriginalText(origParas.get(i)) : "";
                        CharSequence tText = i < transParas.size() ? transParas.get(i) : null;

                        TextView tvOrig = styler.createQuoteParagraphTextView(context, oText, false, listener);
                        LinearLayout.LayoutParams lpOrig = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lpOrig.bottomMargin = (int) (styler.paraGapPx * 0.4f);
                        tvOrig.setLayoutParams(lpOrig);
                        holder.layoutQuoteParagraphs.addView(tvOrig);

                        if (Ao3Node.Data.hasValidTranslation(tText)) {
                            TextView tvTrans = styler.createQuoteParagraphTextView(context, styler.renderTranslatedText(tText, retainedMask), true, listener);
                            LinearLayout.LayoutParams lpTrans = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (i < maxCount - 1) lpTrans.bottomMargin = styler.paraGapPx;
                            tvTrans.setLayoutParams(lpTrans);
                            holder.layoutQuoteParagraphs.addView(tvTrans);
                        }
                    }
                } else {
                    for (int i = 0; i < origParas.size(); i++) {
                        TextView tv = styler.createQuoteParagraphTextView(context, styler.renderOriginalText(origParas.get(i)), false, listener);
                        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        itemLp.bottomMargin = styler.paraGapPx;
                        tv.setLayoutParams(itemLp);
                        holder.layoutQuoteParagraphs.addView(tv);
                    }
                    for (int i = 0; i < transParas.size(); i++) {
                        CharSequence tText = transParas.get(i);
                        if (Ao3Node.Data.hasValidTranslation(tText)) {
                            TextView tv = styler.createQuoteParagraphTextView(context, styler.renderTranslatedText(tText, retainedMask), true, listener);
                            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (i < transParas.size() - 1) itemLp.bottomMargin = styler.paraGapPx;
                            tv.setLayoutParams(itemLp);
                            holder.layoutQuoteParagraphs.addView(tv);
                        }
                    }
                }
            } else {
                for (int i = 0; i < origParas.size(); i++) {
                    TextView tv = styler.createQuoteParagraphTextView(context, styler.renderOriginalText(origParas.get(i)), false, listener);
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i < origParas.size() - 1) itemLp.bottomMargin = styler.paraGapPx;
                    tv.setLayoutParams(itemLp);
                    holder.layoutQuoteParagraphs.addView(tv);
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

    /**
     * 判断内容是否属于无意义备注：
     * 1. 为空或纯空白；
     * 2. 纯标点符号/符号占位符（如 "---", "***", "...", "~", "###" 等）；
     * 3. AO3系统级自动生成的占位语（如 "See the end of the chapter for notes"、"See the end of the work for notes" 等）；
     * 4. 常见无意义占位单词（如 "none", "n/a", "no notes", "无" 等）。
     */
    public static boolean isMeaninglessNote(@Nullable CharSequence cs) {
        if (cs == null) return true;
        String raw = SimpleStyleCodec.stripAllStyleTags(cs.toString()).trim();
        if (raw.isEmpty()) return true;

        if (raw.matches("^[\\s_~\\-*#=.,:;!?^/\\\\|~`'\"“”‘’（）()\\[\\]{}<>《》]+$")) {
            return true;
        }

        String normalized = raw.replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return true;

        switch (normalized) {
            case "see the end of the chapter for notes":
            case "see the end of the work for notes":
            case "see end of chapter for notes":
            case "see the chapter end for notes":
            case "see notes at end":
            case "see notes at the end":
            case "n a":
            case "na":
            case "none":
            case "nil":
            case "null":
            case "no notes":
            case "无":
            case "暂无":
            case "无备注":
                return true;
            default:
                break;
        }

        if (normalized.startsWith("see the end of the chapter for notes")
                || normalized.startsWith("see the end of the work for notes")) {
            return true;
        }

        return false;
    }

    // =========================================================================
    // Ao3NotesNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @NonNull
        private String quoteTitle;
        @NonNull
        private final List<CharSequence> paragraphs = new ArrayList<>();
        @Nullable
        private CharSequence notice;
        private final boolean hasNotice;
        @Nullable
        private final String endnotesId;
        @NonNull
        private final Ao3NodeType nodeType;

        public Data(@NonNull String language,
                    @NonNull String quoteTitle,
                    @Nullable List<CharSequence> paragraphs,
                    @Nullable CharSequence notice,
                    @Nullable String endnotesId,
                    @NonNull Ao3NodeType nodeType) {
            this(language, quoteTitle, paragraphs, notice, endnotesId, nodeType, notice != null && notice.length() > 0);
        }

        private Data(@NonNull String language,
                     @NonNull String quoteTitle,
                     @Nullable List<CharSequence> paragraphs,
                     @Nullable CharSequence notice,
                     @Nullable String endnotesId,
                     @NonNull Ao3NodeType nodeType,
                     boolean hasNotice) {
            super(language);
            this.quoteTitle = quoteTitle;
            if (paragraphs != null) {
                this.paragraphs.addAll(paragraphs);
            }
            this.notice = notice;
            this.hasNotice = hasNotice;
            this.endnotesId = endnotesId;
            this.nodeType = nodeType;
        }

        @NonNull
        public String getQuoteTitle() {
            return quoteTitle;
        }

        @NonNull
        public List<CharSequence> getParagraphs() {
            return paragraphs;
        }

        @NonNull
        public String getNotice() {
            return notice != null ? notice.toString() : "";
        }

        @Nullable
        public String getEndnotesId() {
            return endnotesId;
        }

        @NonNull
        public Ao3NodeType getNodeType() {
            return nodeType;
        }

        @NonNull
        public List<CharSequence> getAllParagraphs() {
            List<CharSequence> all = new ArrayList<>(paragraphs);
            if (hasNotice) {
                all.add(notice);
            }
            return all;
        }

        @NonNull
        @Override
        public Ao3NotesNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            String transTitle;
            if (nodeType == Ao3NodeType.PREFACE_NOTES) {
                transTitle = StaticDictionary.translateWorkNotesTitle(targetLanguage, null);
            } else if (nodeType == Ao3NodeType.ENDNOTES) {
                transTitle = StaticDictionary.translateEndnotesTitle(targetLanguage, null);
            } else {
                transTitle = StaticDictionary.translateChapterNotesTitle(targetLanguage, null);
            }
            List<CharSequence> nullParas = new ArrayList<>(Collections.nCopies(paragraphs.size(), null));
            return new Ao3NotesNode.Data(targetLanguage, transTitle, nullParas, null, endnotesId, nodeType, hasNotice);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3NotesNode.Data) {
                Ao3NotesNode.Data o = (Ao3NotesNode.Data) other;
                if (o.quoteTitle != null && !o.quoteTitle.isEmpty()) {
                    this.quoteTitle = o.quoteTitle;
                }
                int count = Math.min(paragraphs.size(), o.paragraphs.size());
                for (int i = 0; i < count; i++) {
                    CharSequence val = o.paragraphs.get(i);
                    if (val != null) {
                        paragraphs.set(i, val);
                    }
                }
                if (o.notice != null) {
                    this.notice = o.notice;
                }
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other, null, SettingContext.global());
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other,
                                                 @Nullable Language targetLang,
                                                 @Nullable SettingContext settingCtx) {
            int allowedMask = SimpleStyleCodec.resolveReaderRetainedMask(
                    AppServices.getSettingManager(), settingCtx);
            List<String> list = new ArrayList<>();
            Ao3NotesNode.Data o = (other instanceof Ao3NotesNode.Data) ? (Ao3NotesNode.Data) other : null;
            List<CharSequence> all = getAllParagraphs();
            List<CharSequence> otherAll = (o != null) ? o.getAllParagraphs() : Collections.emptyList();
            for (int i = 0; i < all.size(); i++) {
                CharSequence cs = all.get(i);
                if (o != null && i < otherAll.size() && isResolved(otherAll.get(i))) {
                    list.add(null);
                } else {
                    list.add(cs != null ? SimpleStyleCodec.filterAllowedStyles(cs.toString(), allowedMask) : "");
                }
            }
            return list;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            int paraCount = paragraphs.size();
            int count = Math.min(getAllParagraphs().size(), results.size());
            for (int i = 0; i < count; i++) {
                String val = results.get(i);
                if (val != null) {
                    if (i < paraCount) {
                        paragraphs.set(i, val);
                    } else if (hasNotice) {
                        notice = val;
                    }
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            int paraCount = paragraphs.size();
            if (globalIndex >= 0 && globalIndex < paraCount) {
                paragraphs.set(globalIndex, text);
            } else if (globalIndex == paraCount && hasNotice) {
                this.notice = text;
            }
        }

        @Override
        public boolean isFullyTranslated() {
            for (CharSequence cs : getAllParagraphs()) {
                if (!isResolved(cs)) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (CharSequence cs : getAllParagraphs()) {
                if (cs != null && cs.length() > 0) return false;
            }
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return quoteTitle != null;
        }

        @Override
        public boolean isPayloadEmpty() {
            return isEmpty();
        }
    }
}
