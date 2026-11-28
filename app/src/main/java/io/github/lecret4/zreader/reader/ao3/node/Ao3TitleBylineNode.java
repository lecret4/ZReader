package io.github.lecret4.zreader.reader.ao3.node;

import android.graphics.Typeface;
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
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Collections;
import java.util.List;

/**
 * 序幕第 3 节点：作品标题与作者署名 (Ao3TitleBylineNode)
 * 居中大气展示作品主标题与作者署名。文本支持长按划选，点击响应菜单控制栏。
 * 非双语模式下，标题支持点按在原文与译文之间切换。
 */
public class Ao3TitleBylineNode extends Ao3Node {

    private final Ao3TitleBylineNode.Data originalData;
    private Ao3TitleBylineNode.Data translationData;
    private boolean isShowingOriginalTitle = false;

    public Ao3TitleBylineNode(String title, String author,
                              long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.TITLE_BYLINE, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3TitleBylineNode.Data(Language.AUTO.getCode(), title, author, "by ");
    }

    @NonNull
    @Override
    public Ao3TitleBylineNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3TitleBylineNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3TitleBylineNode.Data) {
            this.translationData = (Ao3TitleBylineNode.Data) data;
        }
    }

    public String getTitle() {
        return originalData.getTitle();
    }

    public String getAuthor() {
        return originalData.getAuthor();
    }

    @Override
    public CharSequence getText() {
        return originalData.getTitle() + "\n" + originalData.getByPrefix() + originalData.getAuthor();
    }

    @Override
    public void resetShowingOriginal() {
        isShowingOriginalTitle = false;
    }

    @Override
    public String getSettingPartKey() {
        return "title";
    }

    @NonNull
    @Override
    public String getSourceTextForTranslation() {
        return originalData.getTitle();
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3TitleBylineViewHolder)) return;
        Ao3TitleBylineViewHolder holder = (Ao3TitleBylineViewHolder) rawHolder;
        holder.clearSpinners();

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);
        styler.setPaddingDp(holder.itemView, 24, 24);

        String origTitle = originalData.getTitle();
        String transTitle = (translationData != null) ? translationData.getTitle() : null;
        boolean hasTrans = Ao3Node.Data.hasValidTranslation(transTitle);
        boolean isSkipped = Ao3Node.Data.isSkipped(transTitle);

        if (holder.tvTitle != null) {
            boolean titleEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "title");
            boolean isError = titleEnabled && isTranslationActive && isError();
            boolean translatingNow = titleEnabled && isTranslationActive && isTranslating() && (transTitle == null);
            boolean bilingual = (settings != null) && Boolean.TRUE.equals(settings.get(SettingKey.AO3_TITLE_PRESENTATION, Boolean.class, settingCtx, true));

            holder.tvTitle.setTextIsSelectable(!translatingNow && !isError);
            holder.tvTitle.scrollTo(0, 0);
            Ao3ViewHolder.applyCleanTypography(holder.tvTitle);

            if (isError) {
                holder.tvTitle.setText(origTitle);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            } else if (titleEnabled && hasTrans && !isSkipped) {
                if (bilingual) {
                    holder.tvTitle.setText(origTitle + "\n" + transTitle);
                    Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
                } else {
                    holder.tvTitle.setText(isShowingOriginalTitle ? origTitle : transTitle);
                    Ao3ViewHolder.setupTapToToggleOriginal(holder.tvTitle, listener, () -> {
                        Ao3ViewHolder.performSmoothTransition(holder.tvTitle);
                        isShowingOriginalTitle = !isShowingOriginalTitle;
                        holder.tvTitle.setText(isShowingOriginalTitle ? origTitle : transTitle);
                    });
                }
            } else if (translatingNow) {
                SpannableStringBuilder ssb = new SpannableStringBuilder(origTitle);
                int spinnerSizePx = (int) (14f * styler.density + 0.5f);
                int marginPx = (int) (4f * styler.density + 0.5f);
                Ao3Spinner.appendInline(ssb, holder, holder.tvTitle, styler.palette.accentPrimary, spinnerSizePx, marginPx, marginPx);
                holder.tvTitle.setText(ssb);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            } else {
                holder.tvTitle.setText(origTitle);
                Ao3ViewHolder.setupTapAndSelection(holder.tvTitle, listener);
            }
            styler.applyHeadingTypography(holder.tvTitle, 1.35f);
        }

        if (holder.tvError != null) {
            boolean titleEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "title");
            boolean isError = titleEnabled && isTranslationActive && isError();
            if (isError) {
                holder.tvError.setVisibility(View.VISIBLE);
                holder.tvError.setText(Ao3ErrorWidget.formatConciseError(getErrorInfo()) + "   " + Ao3ErrorWidget.RETRY_ICON);
                holder.tvError.setTextColor(styler.palette.errorInfo);
                holder.tvError.setClickable(true);
                holder.tvError.setFocusable(true);
                holder.tvError.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onRetryTranslation(Ao3TitleBylineNode.this);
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

        if (holder.tvByline != null) {
            String byPrefix = (translationData != null && isTranslationActive) ? translationData.getByPrefix() : originalData.getByPrefix();
            String author = originalData.getAuthor();
            String bylineText = author.toLowerCase().startsWith("by ") ? author : byPrefix + author;
            holder.tvByline.setText(bylineText);
            styler.applySubTypography(holder.tvByline, 0.95f, styler.palette.textSub, Typeface.ITALIC);
            holder.tvByline.setTextIsSelectable(true);
            Ao3ViewHolder.setupTapAndSelection(holder.tvByline, listener);
        }

        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
    }

    public static class Ao3TitleBylineViewHolder extends Ao3ViewHolder {
        public final TextView tvTitle;
        public final TextView tvError;
        public final TextView tvByline;

        public Ao3TitleBylineViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tv_ao3_title);
            tvError = itemView.findViewById(R.id.tv_ao3_title_error);
            tvByline = itemView.findViewById(R.id.tv_ao3_byline);
        }
    }

    // =========================================================================
    // Ao3TitleBylineNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @Nullable
        private String title;
        @NonNull
        private final String author;
        @NonNull
        private String byPrefix;

        public Data(@NonNull String language, @Nullable String title, @NonNull String author, @NonNull String byPrefix) {
            super(language);
            this.title = title;
            this.author = author;
            this.byPrefix = byPrefix;
        }

        @Nullable
        public String getTitle() {
            return title;
        }

        public void setTitle(@Nullable String title) {
            this.title = title;
        }

        @NonNull
        public String getAuthor() {
            return author;
        }

        @NonNull
        public String getByPrefix() {
            return byPrefix;
        }

        public void setByPrefix(@NonNull String byPrefix) {
            this.byPrefix = byPrefix;
        }

        @NonNull
        @Override
        public Ao3TitleBylineNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            String transPrefix = StaticDictionary.translateByPrefix(targetLanguage, null);
            return new Ao3TitleBylineNode.Data(targetLanguage, null, author, transPrefix);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3TitleBylineNode.Data) {
                Ao3TitleBylineNode.Data o = (Ao3TitleBylineNode.Data) other;
                if (o.title != null) this.title = o.title;
                if (o.byPrefix != null) this.byPrefix = o.byPrefix;
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            if (title == null || title.trim().isEmpty()) return Collections.emptyList();
            if (other instanceof Ao3TitleBylineNode.Data) {
                Ao3TitleBylineNode.Data o = (Ao3TitleBylineNode.Data) other;
                if (isResolved(o.title)) return Collections.singletonList(null);
            }
            return Collections.singletonList(title);
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            if (!results.isEmpty() && results.get(0) != null) {
                this.title = results.get(0);
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex == 0) {
                this.title = text;
            }
        }

        @Override
        public boolean isFullyTranslated() {
            return isResolved(title);
        }

        @Override
        public boolean isEmpty() {
            return title == null;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return byPrefix != null;
        }

        @Override
        public boolean isPayloadEmpty() {
            return title == null;
        }
    }
}
