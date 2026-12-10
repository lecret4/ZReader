package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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

/**
 * 序幕第 4 节点：作品简介 (Ao3SummaryNode)
 * 采用典雅的左侧竖线强调框展示作品简介正文。
 * 支持多段落展示，行间距与段落间距在此类卡片内部多段间完全生效。
 * 各段落均支持长按划选文本，点击响应菜单控制栏（不对点按切换原文进行拦截）。
 */
public class Ao3SummaryNode extends Ao3Node {

    private final Ao3SummaryNode.Data originalData;
    private Ao3SummaryNode.Data translationData;

    public Ao3SummaryNode(@NonNull String language, List<CharSequence> paragraphs, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.SUMMARY, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3SummaryNode.Data(language, "Summary", paragraphs);
    }

    public Ao3SummaryNode(List<CharSequence> paragraphs, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        this(Language.AUTO.getCode(), paragraphs, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    public Ao3SummaryNode(@NonNull String language, CharSequence summaryText, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.SUMMARY, startOffset, endOffset, chapterIndex, nodeIndex);
        List<CharSequence> list = new ArrayList<>();
        if (summaryText != null && summaryText.length() > 0) {
            list.add(summaryText);
        }
        this.originalData = new Ao3SummaryNode.Data(language, "Summary", list);
    }

    public Ao3SummaryNode(CharSequence summaryText, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        this(Language.AUTO.getCode(), summaryText, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    @NonNull
    @Override
    public Ao3SummaryNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3SummaryNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3SummaryNode.Data) {
            this.translationData = (Ao3SummaryNode.Data) data;
        }
    }

    public List<CharSequence> getParagraphs() {
        return originalData.getParagraphs();
    }

    @Override
    public CharSequence getText() {
        StringBuilder sb = new StringBuilder();
        for (CharSequence p : originalData.getParagraphs()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(p);
        }
        String s = sb.toString();
        return s.indexOf('<') >= 0 ? SimpleStyleCodec.stripAllStyleTags(s) : s;
    }

    @Override
    public String getSettingPartKey() {
        return "summary";
    }

    @NonNull
    @Override
    public String getSourceTextForTranslation() {
        return getText().toString();
    }

    @NonNull
    public String getEffectiveQuoteTitle(@NonNull Ao3TypographyStyler styler, boolean isTranslationActive) {
        boolean summaryEnabled = isTranslationActive && styler.summaryEnabled;
        return (translationData != null && summaryEnabled) ? translationData.getQuoteTitle() : originalData.getQuoteTitle();
    }

    @NonNull
    public List<Ao3QuoteHelper.QuoteItem> buildQuoteItems(@NonNull Ao3TypographyStyler styler, boolean isTranslationActive) {
        List<CharSequence> origParas = originalData.getParagraphs();
        List<CharSequence> transParas = (translationData != null) ? translationData.getParagraphs() : Collections.emptyList();
        return Ao3QuoteHelper.buildItems(
                this,
                origParas,
                transParas,
                styler.summaryEnabled,
                isTranslationActive,
                styler.summaryBilingual,
                styler.summaryByParagraph,
                styler
        );
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder,
                                 @NonNull Ao3TypographyStyler styler,
                                 @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3QuoteViewHolder)) return;
        Ao3QuoteViewHolder holder = (Ao3QuoteViewHolder) rawHolder;
        int pad = styler.dpToPx(12);
        List<Ao3QuoteHelper.QuoteItem> items = buildQuoteItems(styler, isTranslationActive);
        Ao3QuoteHelper.bindQuoteHolder(
                holder,
                this,
                styler,
                listener,
                getEffectiveQuoteTitle(styler, isTranslationActive),
                true,
                pad,
                pad,
                Ao3QuoteHelper.asFullSliceItems(items)
        );
    }

    // =========================================================================
    // Ao3SummaryNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @NonNull
        private String quoteTitle;
        @NonNull
        private final List<CharSequence> paragraphs = new ArrayList<>();

        public Data(@NonNull String language, @NonNull String quoteTitle, @Nullable List<CharSequence> paragraphs) {
            super(language);
            this.quoteTitle = quoteTitle;
            if (paragraphs != null) {
                this.paragraphs.addAll(paragraphs);
            }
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
        @Override
        public Ao3SummaryNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            String transTitle = StaticDictionary.translateSummaryTitle(targetLanguage, null);
            boolean isSameLang = Language.from(this.language).isSame(Language.from(targetLanguage));
            List<CharSequence> paras = new ArrayList<>();
            for (int i = 0; i < paragraphs.size(); i++) {
                paras.add(isSameLang ? Translatable.SKIPPED : null);
            }
            return new Ao3SummaryNode.Data(targetLanguage, transTitle, paras);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3SummaryNode.Data) {
                Ao3SummaryNode.Data o = (Ao3SummaryNode.Data) other;
                this.quoteTitle = o.quoteTitle;
                int count = Math.min(paragraphs.size(), o.paragraphs.size());
                for (int i = 0; i < count; i++) {
                    CharSequence val = o.paragraphs.get(i);
                    if (val != null) {
                        paragraphs.set(i, val);
                    }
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
        public List<String> getTranslatableTexts(@Nullable Translatable other, @Nullable Language targetLang) {
            return getTranslatableTexts(other, targetLang, SettingContext.global());
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other,
                                                 @Nullable Language targetLang,
                                                 @Nullable SettingContext settingCtx) {
            int allowedMask = SimpleStyleCodec.resolveReaderRetainedMask(
                    AppServices.getSettingManager(), settingCtx);
            List<String> list = new ArrayList<>();
            Ao3SummaryNode.Data o = (other instanceof Ao3SummaryNode.Data) ? (Ao3SummaryNode.Data) other : null;
            boolean isSameLang = targetLang != null && Language.from(this.language).isSame(targetLang);

            for (int i = 0; i < paragraphs.size(); i++) {
                CharSequence cs = paragraphs.get(i);
                if (isSameLang) {
                    list.add(null);
                } else if (o != null && i < o.paragraphs.size() && isResolved(o.paragraphs.get(i))) {
                    list.add(null);
                } else {
                    list.add(cs != null ? SimpleStyleCodec.filterAllowedStyles(cs.toString(), allowedMask) : "");
                }
            }
            return list;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            int count = Math.min(paragraphs.size(), results.size());
            for (int i = 0; i < count; i++) {
                String val = results.get(i);
                if (val != null) {
                    paragraphs.set(i, val);
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex >= 0 && globalIndex < paragraphs.size()) {
                paragraphs.set(globalIndex, text);
            }
        }

        @Override
        public boolean isFullyTranslated() {
            for (CharSequence cs : paragraphs) {
                if (!isResolved(cs)) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (CharSequence cs : paragraphs) {
                if (cs != null) return false;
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
