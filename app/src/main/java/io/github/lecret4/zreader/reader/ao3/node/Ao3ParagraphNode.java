package io.github.lecret4.zreader.reader.ao3.node;

import android.graphics.Paint;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Collections;
import java.util.List;

/**
 * AO3 正文段落节点 (Ao3ParagraphNode)
 * 标记为正文节点 (isBodyNode == true)。
 * 仅在相邻下一个节点同样为正文节点时，于底部施加段落间距（作为 paddingBottom）。
 * 原生支持文本长按选取划词、划词翻译与单指短按呼出菜单控制栏（不对点按切换原文进行拦截）。
 */
public class Ao3ParagraphNode extends Ao3Node {

    private final Ao3ParagraphNode.Data originalData;
    private Ao3ParagraphNode.Data translationData;
    private final String rawHtml;

    @Override
    public String getSettingPartKey() {
        return "body";
    }

    @NonNull
    @Override
    public Ao3ParagraphNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3ParagraphNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3ParagraphNode.Data) {
            this.translationData = (Ao3ParagraphNode.Data) data;
        }
    }

    public Ao3ParagraphNode(CharSequence text, String rawHtml, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.PARAGRAPH, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3ParagraphNode.Data(Language.AUTO.getCode(), text != null ? text : "");
        this.rawHtml = rawHtml != null ? rawHtml : "";
    }

    public Ao3ParagraphNode(CharSequence text, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        this(text, "", startOffset, endOffset, chapterIndex, nodeIndex);
    }

    @Override
    public boolean isBodyNode() {
        return true;
    }

    public String getRawHtml() {
        return rawHtml;
    }

    @Override
    public CharSequence getText() {
        CharSequence raw = originalData != null ? originalData.getText() : "";
        if (raw == null) return "";
        String s = raw.toString();
        return s.indexOf('<') >= 0 ? SimpleStyleCodec.stripAllStyleTags(s) : raw;
    }

    public CharSequence getOriginalText() {
        return getText();
    }

    @Nullable
    public CharSequence getTranslationText() {
        return translationData != null ? translationData.getText() : null;
    }

    public boolean isBlankLine() {
        return io.github.lecret4.zreader.translation.model.ParagraphSplitter.isBlank(getText());
    }

    public int getCharOffset() {
        return (int) getStartOffset();
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3ParagraphViewHolder)) return;
        Ao3ParagraphViewHolder holder = (Ao3ParagraphViewHolder) rawHolder;
        holder.clearSpinners();

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);

        Paint.FontMetricsInt fm = holder.tvSource != null ? holder.tvSource.getPaint().getFontMetricsInt() : null;
        int paraGapPx = styler.calculateParagraphGapPx(fm);
        int padBottom = hasNextBodyNode ? paraGapPx : 0;
        styler.setPaddingPx(holder.itemView, 0, padBottom);

        ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.bottomMargin != 0) {
                mlp.bottomMargin = 0;
                holder.itemView.setLayoutParams(mlp);
            }
        }

        CharSequence sourceText = styler.renderOriginalText(originalData.getText());
        if (holder.tvSource != null) {
            styler.applyBodyTypography(holder.tvSource);

            holder.tvSource.setTextIsSelectable(false);
            holder.tvSource.setText(sourceText);
            holder.tvSource.post(() -> holder.tvSource.setTextIsSelectable(true));

            Ao3ViewHolder.setupTapAndSelection(holder.tvSource, listener, getChapterIndex());
        }

        boolean bodyEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "body");
        CharSequence transRaw = (bodyEnabled && translationData != null) ? translationData.getText() : null;
        boolean hasTrans = Ao3Node.Data.hasValidTranslation(transRaw);
        int retainedMask = SimpleStyleCodec.resolveReaderRetainedMask(settings, settingCtx);
        CharSequence trans = (hasTrans && transRaw != null)
                ? styler.renderTranslatedText(transRaw, retainedMask) : null;
        boolean bilingual = (settings != null) && Boolean.TRUE.equals(settings.get(SettingKey.AO3_BODY_PRESENTATION, Boolean.class, settingCtx, true));
        boolean isTranslating = bodyEnabled && isTranslationActive && isTranslating() && !hasTrans;
        boolean isError = bodyEnabled && isTranslationActive && isError();

        // 1. 正在翻译中转圈微图标调度 或 翻译失败错误信息与重试图标调度 (文末下一行呈现)
        if (holder.layoutLoading != null) {
            if (isTranslating) {
                if (holder.spinnerView != null && holder.spinnerView.getParent() == null) {
                    holder.layoutLoading.removeAllViews();
                    holder.layoutLoading.addView(holder.spinnerView);
                }
                holder.layoutLoading.setVisibility(View.VISIBLE);
                if (holder.spinnerView != null) {
                    int spinnerSizePx = (int) (13f * styler.density + 0.5f);
                    holder.spinnerView.setSpinnerDrawable(new Ao3Spinner.Drawable(styler.palette.accentPrimary, spinnerSizePx));
                    holder.registerSpinner(holder.spinnerView.getSpinnerDrawable(), holder.spinnerView);
                }
            } else if (isError) {
                Ao3ErrorWidget.bindParagraphError(holder.layoutLoading, styler, this, listener);
            } else {
                holder.layoutLoading.setVisibility(View.GONE);
                if (holder.spinnerView != null && holder.spinnerView.getParent() == null) {
                    holder.layoutLoading.removeAllViews();
                    holder.layoutLoading.addView(holder.spinnerView);
                }
            }
        }

        // 2. 原文与译文展示 (双语对照保留原文，非双语单语模式将原文替换为译文；报错时始终保留原文且不显示译文)
        if (holder.tvTarget != null) {
            if (hasTrans && !isError) {
                holder.tvTarget.setVisibility(View.VISIBLE);
                styler.applyBodyTypography(holder.tvTarget);

                holder.tvTarget.setTextIsSelectable(false);
                holder.tvTarget.setText(trans);
                holder.tvTarget.post(() -> holder.tvTarget.setTextIsSelectable(true));

                Ao3ViewHolder.setupTapAndSelection(holder.tvTarget, listener, getChapterIndex());

                if (holder.tvSource != null) {
                    holder.tvSource.setVisibility(bilingual ? View.VISIBLE : View.GONE);
                }
            } else {
                holder.tvTarget.setVisibility(View.GONE);
                if (holder.tvSource != null) {
                    holder.tvSource.setVisibility(View.VISIBLE);
                }
            }
        }

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        } else {
            holder.stopSpinners();
        }

        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
        if (holder.tvSource != null) {
            ViewGroup.LayoutParams sLp = holder.tvSource.getLayoutParams();
            if (sLp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams smlp = (ViewGroup.MarginLayoutParams) sLp;
                int betweenGap = 0;
                if (isTranslating || isError || (bilingual && hasTrans)) {
                    betweenGap = (int) (paraGapPx * 0.4f);
                }
                if (smlp.bottomMargin != betweenGap) {
                    smlp.bottomMargin = betweenGap;
                    holder.tvSource.setLayoutParams(smlp);
                }
            }
        }
    }



    public static class Ao3ParagraphViewHolder extends Ao3ViewHolder {
        public final TextView tvSource;
        public final FrameLayout layoutLoading;
        public final Ao3SpinnerView spinnerView;
        public final TextView tvTarget;

        public Ao3ParagraphViewHolder(@NonNull View itemView, final PlainTextRenderEngine.OnChapterActionListener listener) {
            super(itemView);
            tvSource = itemView.findViewById(R.id.tv_paragraph_source);
            layoutLoading = itemView.findViewById(R.id.layout_paragraph_loading);
            tvTarget = itemView.findViewById(R.id.tv_paragraph_target);
            if (layoutLoading != null) {
                spinnerView = new Ao3SpinnerView(itemView.getContext());
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                spinnerView.setLayoutParams(flp);
                layoutLoading.addView(spinnerView);
            } else {
                spinnerView = null;
            }
            setupTapAndSelection(itemView, listener);
            setupTapAndSelection(tvSource, listener);
            setupTapAndSelection(tvTarget, listener);
        }
    }

    // =========================================================================
    // Ao3ParagraphNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @Nullable
        private CharSequence text;

        public Data(@NonNull String language, @Nullable CharSequence text) {
            super(language);
            this.text = text;
        }

        @Nullable
        public CharSequence getText() {
            return text;
        }

        public void setText(@Nullable CharSequence text) {
            this.text = text;
        }

        @NonNull
        @Override
        public Ao3Node.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            return new Ao3ParagraphNode.Data(targetLanguage, null);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3ParagraphNode.Data) {
                Ao3ParagraphNode.Data o = (Ao3ParagraphNode.Data) other;
                if (o.text != null) {
                    this.text = o.text;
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
            if (text == null || SimpleStyleCodec.isVisiblyBlank(text.toString())) {
                return Collections.emptyList();
            }
            if (other instanceof Ao3ParagraphNode.Data) {
                Ao3ParagraphNode.Data o = (Ao3ParagraphNode.Data) other;
                if (isResolved(o.text)) {
                    return Collections.singletonList(null);
                }
            }
            int allowedMask = SimpleStyleCodec.resolveReaderRetainedMask(
                    AppServices.getSettingManager(), settingCtx);
            String filtered = SimpleStyleCodec.filterAllowedStyles(text.toString(), allowedMask);
            if (SimpleStyleCodec.isVisiblyBlank(filtered)) {
                return Collections.emptyList();
            }
            return Collections.singletonList(filtered);
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            if (!results.isEmpty() && results.get(0) != null) {
                this.text = results.get(0);
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex == 0) {
                this.text = text;
            }
        }

        @Override
        public boolean isFullyTranslated() {
            return isResolved(text);
        }

        @Override
        public boolean isEmpty() {
            return text == null;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true; // 正文段落无固定信息
        }

        @Override
        public boolean isPayloadEmpty() {
            return text == null;
        }
    }
}
