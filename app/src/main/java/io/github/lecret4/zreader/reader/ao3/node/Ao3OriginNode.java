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
 * 序幕第 1 节点：作品出处横幅 (Ao3OriginNode)
 * 展示作品标题与原始出处链接提示。文本支持长按划选，点击响应菜单控制栏。
 * 标题接入真实翻译服务（支持机翻/AI翻译与双语/点按切换）。出处说明由本地静态词典统一收敛。
 * 保持独立固定布局，不受行间距与段落间距影响。
 */
public class Ao3OriginNode extends Ao3Node {

    private final Ao3OriginNode.Data originalData;
    private Ao3OriginNode.Data translationData;
    private boolean isShowingOriginalTitle = false;

    public Ao3OriginNode(String title, String originalUrl, String messageText,
                         long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.ORIGIN, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3OriginNode.Data(Language.AUTO.getCode(), title != null ? title.trim() : "",
                originalUrl != null ? originalUrl.trim() : "", messageText != null ? messageText.trim() : "");
    }

    @NonNull
    @Override
    public Ao3OriginNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3OriginNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3OriginNode.Data) {
            this.translationData = (Ao3OriginNode.Data) data;
        }
    }

    @NonNull
    public String getTitle() {
        String t = originalData.getTitle();
        return t != null ? t : "";
    }

    @NonNull
    public String getOriginalUrl() {
        return originalData.getOriginalUrl();
    }

    @NonNull
    public String getMessageText() {
        return originalData.getMessageText();
    }

    @Override
    public void resetShowingOriginal() {
        super.resetShowingOriginal();
        isShowingOriginalTitle = false;
    }

    @Override
    public String getSettingPartKey() {
        return "title";
    }

    @NonNull
    @Override
    public String getSourceTextForTranslation() {
        return getTitle();
    }

    @Override
    public CharSequence getText() {
        String title = originalData.getTitle();
        String messageText = originalData.getMessageText();
        if (title == null || title.isEmpty()) return messageText;
        if (messageText == null || messageText.isEmpty()) return title;
        return title + "\n" + messageText;
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3OriginViewHolder)) return;
        Ao3OriginViewHolder holder = (Ao3OriginViewHolder) rawHolder;
        holder.clearSpinners();

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);
        styler.setPaddingDp(holder.itemView, 28, 16);

        String origTitle = originalData.getTitle();
        String transTitle = (translationData != null) ? translationData.getTitle() : null;
        boolean hasTrans = Ao3Node.Data.hasValidTranslation(transTitle);
        boolean isSkipped = Ao3Node.Data.isSkipped(transTitle);

        if (holder.tvTitle != null) {
            boolean titleEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "title");
            boolean isError = titleEnabled && isTranslationActive && isError();
            boolean isTranslating = titleEnabled && isTranslationActive && isTranslating() && (transTitle == null);
            boolean bilingual = (settings != null) && Boolean.TRUE.equals(settings.get(SettingKey.AO3_TITLE_PRESENTATION, Boolean.class, settingCtx, true));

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
            } else if (isTranslating) {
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
            holder.tvTitle.setTextColor(styler.palette.textHeavy);
            holder.tvTitle.setTypeface(styler.tf, Typeface.BOLD);
            holder.tvTitle.setLetterSpacing(styler.letterSpacing);
            if (!isTranslating && !isError) {
                holder.tvTitle.setTextIsSelectable(true);
            }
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
                        listener.onRetryTranslation(Ao3OriginNode.this);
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

        boolean sourceDeclEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "source_declaration");
        boolean copyLink = (settings != null) && Boolean.TRUE.equals(settings.get(SettingKey.AO3_SOURCE_COPY_LINK, Boolean.class, settingCtx, false));

        String displayMsg = (translationData != null && sourceDeclEnabled)
                ? translationData.getMessageText()
                : (sourceDeclEnabled ? StaticDictionary.formatOriginMessage(originalData.getOriginalUrl(), null, holder.itemView.getContext()) : originalData.getMessageText());

        if (holder.tvText != null) {
            if (displayMsg == null || displayMsg.isEmpty()) {
                holder.tvText.setVisibility(View.GONE);
            } else {
                holder.tvText.setVisibility(View.VISIBLE);
                holder.tvText.setText(displayMsg);
                holder.tvText.setTextColor(styler.palette.textSub);
                holder.tvText.setTypeface(styler.tf);
                holder.tvText.setLetterSpacing(styler.letterSpacing);
                holder.tvText.setTextIsSelectable(true);
                Ao3ViewHolder.setupTapAndSelection(holder.tvText, listener);
            }
        }

        String origUrl = originalData.getOriginalUrl();
        if (copyLink && !origUrl.isEmpty()) {
            holder.itemView.setOnClickListener(v -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) holder.itemView.getContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("AO3 Work URL", origUrl));
                    android.widget.Toast.makeText(
                            holder.itemView.getContext(),
                            io.github.lecret4.zreader.R.string.ao3_origin_link_copied,
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
        }
    }

    public static class Ao3OriginViewHolder extends Ao3ViewHolder {
        public final TextView tvTitle;
        public final TextView tvError;
        public final TextView tvText;

        public Ao3OriginViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tv_ao3_origin_title);
            tvError = itemView.findViewById(R.id.tv_ao3_origin_error);
            tvText = itemView.findViewById(R.id.tv_ao3_origin_text);
        }
    }

    public static class Data extends Ao3Node.Data {
        @Nullable
        private String title;
        @NonNull
        private final String originalUrl;
        @NonNull
        private String messageText;

        public Data(@NonNull String language, @Nullable String title, @NonNull String originalUrl, @NonNull String messageText) {
            super(language);
            this.title = title;
            this.originalUrl = originalUrl;
            this.messageText = messageText;
        }

        @Nullable
        public String getTitle() {
            return title;
        }

        public void setTitle(@Nullable String title) {
            this.title = title;
        }

        @NonNull
        public String getOriginalUrl() {
            return originalUrl;
        }

        @NonNull
        public String getMessageText() {
            return messageText;
        }

        public void setMessageText(@NonNull String messageText) {
            this.messageText = messageText;
        }

        @NonNull
        @Override
        public Ao3Node.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            String transMsg = StaticDictionary.formatOriginMessage(originalUrl, targetLanguage, null);
            return new Ao3OriginNode.Data(targetLanguage, null, originalUrl, transMsg);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3OriginNode.Data) {
                Ao3OriginNode.Data o = (Ao3OriginNode.Data) other;
                if (o.title != null) this.title = o.title;
                if (o.messageText != null && !o.messageText.isEmpty()) {
                    this.messageText = o.messageText;
                }
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            if (title == null || title.trim().isEmpty()) return Collections.emptyList();
            if (other instanceof Ao3OriginNode.Data) {
                Ao3OriginNode.Data o = (Ao3OriginNode.Data) other;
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
            return title == null && (messageText == null || messageText.isEmpty());
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return messageText != null && !messageText.isEmpty();
        }

        @Override
        public boolean isPayloadEmpty() {
            return title == null;
        }
    }
}
