package io.github.lecret4.zreader.reader.ao3.node;

import android.text.SpannableStringBuilder;
import android.view.View;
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
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Collections;
import java.util.List;

/**
 * 章节标题节点 (Ao3ChapterHeaderNode)
 * 渲染 h2.heading 标题，带有底部优雅装饰短横线。
 * 标题文本支持长按划选，点击响应菜单控制栏。
 * 非双语模式下，标题支持点按在原文与译文之间切换。
 */
public class Ao3ChapterHeaderNode extends Ao3Node {

    private final Ao3ChapterHeaderNode.Data originalData;
    private Ao3ChapterHeaderNode.Data translationData;
    private boolean isShowingOriginalHeader = false;

    public Ao3ChapterHeaderNode(String chapterTitle, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.CHAPTER_HEADER, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3ChapterHeaderNode.Data(Language.AUTO.getCode(), chapterTitle != null ? chapterTitle.trim() : "");
    }

    @NonNull
    @Override
    public Ao3ChapterHeaderNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3ChapterHeaderNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3ChapterHeaderNode.Data) {
            this.translationData = (Ao3ChapterHeaderNode.Data) data;
        }
    }

    public String getChapterTitle() {
        return originalData.getChapterTitle();
    }

    @Override
    public CharSequence getText() {
        return originalData.getChapterTitle();
    }

    @Override
    public void resetShowingOriginal() {
        isShowingOriginalHeader = false;
    }

    @Override
    public String getSettingPartKey() {
        return "chapter_name";
    }

    @NonNull
    @Override
    public String getSourceTextForTranslation() {
        return originalData.getChapterTitle();
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3ChapterHeaderViewHolder)) return;
        Ao3ChapterHeaderViewHolder holder = (Ao3ChapterHeaderViewHolder) rawHolder;
        holder.clearSpinners();

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);
        styler.setPaddingDp(holder.itemView, 62, 22);

        String origTitle = originalData.getChapterTitle();
        String transTitle = (translationData != null) ? translationData.getChapterTitle() : null;
        boolean hasTrans = Ao3Node.Data.hasValidTranslation(transTitle);
        boolean isSkipped = Ao3Node.Data.isSkipped(transTitle);

        if (holder.tvTitle != null) {
            boolean chapterEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "chapter_name");
            boolean isError = chapterEnabled && isTranslationActive && isError();
            boolean translatingNow = chapterEnabled && isTranslationActive && isTranslating() && (transTitle == null);
            boolean bilingual = (settings != null) && Boolean.TRUE.equals(settings.get(SettingKey.AO3_CHAPTER_PRESENTATION, Boolean.class, settingCtx, true));

            holder.tvTitle.setTextIsSelectable(!translatingNow && !isError);
            holder.tvTitle.scrollTo(0, 0);
            Ao3ViewHolder.applyCleanTypography(holder.tvTitle);

            if (isError) {
                holder.tvTitle.setText(origTitle);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            } else if (chapterEnabled && hasTrans && !isSkipped) {
                if (bilingual) {
                    holder.tvTitle.setText(origTitle + "\n" + transTitle);
                    Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
                } else {
                    holder.tvTitle.setText(isShowingOriginalHeader ? origTitle : transTitle);
                    Ao3ViewHolder.setupTapToToggleOriginal(holder.tvTitle, listener, () -> {
                        Ao3ViewHolder.performSmoothTransition(holder.tvTitle);
                        isShowingOriginalHeader = !isShowingOriginalHeader;
                        holder.tvTitle.setText(isShowingOriginalHeader ? origTitle : transTitle);
                    });
                }
            } else if (translatingNow) {
                SpannableStringBuilder ssb = new SpannableStringBuilder(origTitle);
                int spinnerSizePx = (int) (13f * styler.density + 0.5f);
                int marginPx = (int) (4f * styler.density + 0.5f);
                Ao3Spinner.appendInline(ssb, holder, holder.tvTitle, styler.palette.accentPrimary, spinnerSizePx, marginPx, marginPx);
                holder.tvTitle.setText(ssb);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            } else {
                holder.tvTitle.setText(origTitle);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            }
            styler.applyHeadingTypography(holder.tvTitle, 1.25f);
        }

        if (holder.tvError != null) {
            boolean chapterEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "chapter_name");
            boolean isError = chapterEnabled && isTranslationActive && isError();
            if (isError) {
                holder.tvError.setVisibility(View.VISIBLE);
                holder.tvError.setText(Ao3ErrorWidget.formatConciseError(getErrorInfo()) + "   " + Ao3ErrorWidget.RETRY_ICON);
                holder.tvError.setTextColor(styler.palette.errorInfo);
                holder.tvError.setClickable(true);
                holder.tvError.setFocusable(true);
                holder.tvError.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onRetryTranslation(Ao3ChapterHeaderNode.this);
                    }
                });
            } else {
                holder.tvError.setVisibility(View.GONE);
            }
        }

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        } else {
            holder.stopSpinners();
        }

        if (holder.viewUnderline != null) {
            holder.viewUnderline.setBackgroundColor(styler.palette.accentBorder);
        }

        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
    }

    public static class Ao3ChapterHeaderViewHolder extends Ao3ViewHolder {
        public final TextView tvTitle;
        public final TextView tvError;
        public final View viewUnderline;

        public Ao3ChapterHeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tv_chapter_title);
            tvError = itemView.findViewById(R.id.tv_chapter_error);
            viewUnderline = itemView.findViewById(R.id.view_chapter_underline);
        }
    }

    // =========================================================================
    // Ao3ChapterHeaderNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @Nullable
        private String chapterTitle;

        public Data(@NonNull String language, @Nullable String chapterTitle) {
            super(language);
            this.chapterTitle = chapterTitle;
        }

        @Nullable
        public String getChapterTitle() {
            return chapterTitle;
        }

        public void setChapterTitle(@Nullable String chapterTitle) {
            this.chapterTitle = chapterTitle;
        }

        @NonNull
        @Override
        public Ao3ChapterHeaderNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            return new Ao3ChapterHeaderNode.Data(targetLanguage, null);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3ChapterHeaderNode.Data) {
                Ao3ChapterHeaderNode.Data o = (Ao3ChapterHeaderNode.Data) other;
                if (o.chapterTitle != null) this.chapterTitle = o.chapterTitle;
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            if (chapterTitle == null || chapterTitle.trim().isEmpty()) return Collections.emptyList();
            if (other instanceof Ao3ChapterHeaderNode.Data) {
                Ao3ChapterHeaderNode.Data o = (Ao3ChapterHeaderNode.Data) other;
                if (isResolved(o.chapterTitle)) return Collections.singletonList(null);
            }
            return Collections.singletonList(chapterTitle);
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            if (!results.isEmpty() && results.get(0) != null) {
                this.chapterTitle = results.get(0);
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex == 0) {
                this.chapterTitle = text;
            }
        }

        @Override
        public boolean isFullyTranslated() {
            return isResolved(chapterTitle);
        }

        @Override
        public boolean isEmpty() {
            return chapterTitle == null;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return chapterTitle == null;
        }
    }
}
