package io.github.lecret4.zreader.reader.ao3.node;

import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;

import java.util.Collections;
import java.util.List;

/**
 * 全书后记节点 (Ao3AfterwordNode)
 * 渲染全书结尾的 afterword 区域与读者互动提示。
 * 文本支持长按选取，点击响应菜单控制栏。
 */
public class Ao3AfterwordNode extends Ao3Node {

    public interface AfterwordHost {
        void onRequestCheckWorkUpdate(@NonNull Ao3AfterwordNode node);
    }

    public enum UpdateCheckState {
        IDLE,
        CHECKING,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        ERROR
    }

    private final Ao3AfterwordNode.Data originalData;
    private Ao3AfterwordNode.Data translationData;
    @Nullable
    private String ao3WorkId;
    @Nullable
    private transient AfterwordHost afterwordHost;
    @NonNull
    private transient UpdateCheckState updateCheckState = UpdateCheckState.IDLE;
    @Nullable
    private transient String updateStatusMessage;

    public Ao3AfterwordNode(String message, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.AFTERWORD, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3AfterwordNode.Data(Language.AUTO.getCode(), "— END OF WORK —", message != null ? message.trim() : "");
    }

    @Nullable
    public String getAo3WorkId() {
        return ao3WorkId;
    }

    public void setAo3WorkId(@Nullable String ao3WorkId) {
        this.ao3WorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
    }

    public void setAfterwordHost(@Nullable AfterwordHost afterwordHost) {
        this.afterwordHost = afterwordHost;
    }

    @NonNull
    public UpdateCheckState getUpdateCheckState() {
        return updateCheckState;
    }

    @Nullable
    public String getUpdateStatusMessage() {
        return updateStatusMessage;
    }

    public void setUpdateCheckState(@NonNull UpdateCheckState state, @Nullable String statusMessage) {
        this.updateCheckState = state;
        this.updateStatusMessage = (statusMessage != null && !statusMessage.trim().isEmpty())
                ? statusMessage.trim()
                : null;
    }

    @NonNull
    @Override
    public Ao3AfterwordNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3AfterwordNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3AfterwordNode.Data) {
            this.translationData = (Ao3AfterwordNode.Data) data;
        }
    }

    public String getMessage() {
        return originalData.getMessage();
    }

    @Override
    public CharSequence getText() {
        return originalData.getHeader() + "\n" + originalData.getMessage();
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3AfterwordViewHolder)) return;
        Ao3AfterwordViewHolder holder = (Ao3AfterwordViewHolder) rawHolder;
        holder.clearSpinners();

        if (holder.itemView instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) holder.itemView).setClipChildren(false);
            ((android.view.ViewGroup) holder.itemView).setClipToPadding(false);
        }

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);
        styler.setPaddingDp(holder.itemView, 32, 52);

        String header = (translationData != null && isTranslationActive) ? translationData.getHeader() : originalData.getHeader();
        String message = (translationData != null && isTranslationActive && Ao3Node.Data.hasValidTranslation(translationData.getMessage()))
                ? translationData.getMessage() : originalData.getMessage();
        boolean hasMessage = message != null && !message.trim().isEmpty();

        if (holder.tvHeader != null) {
            holder.tvHeader.setText(header);
            styler.applyHeadingTypography(holder.tvHeader, 0.95f, styler.palette.textSub, Typeface.BOLD);
            holder.tvHeader.setTextIsSelectable(true);
            Ao3ViewHolder.setupTapAndSelection(holder.tvHeader, listener);
            if (holder.tvHeader.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) holder.tvHeader.getLayoutParams();
                lp.bottomMargin = styler.dpToPx(hasMessage ? 14 : 4);
                holder.tvHeader.setLayoutParams(lp);
            }
        }

        if (holder.tvMessage != null) {
            if (hasMessage) {
                holder.tvMessage.setVisibility(View.VISIBLE);
                holder.tvMessage.setText(message);
                styler.applySubTypography(holder.tvMessage, 0.85f, styler.palette.textLight, Typeface.ITALIC);
                holder.tvMessage.setLineSpacing(0f, 1.4f);
                holder.tvMessage.setTextIsSelectable(true);
                Ao3ViewHolder.setupTapAndSelection(holder.tvMessage, listener);
            } else {
                holder.tvMessage.setVisibility(View.GONE);
            }
        }

        bindUpdateSection(holder, styler, hasMessage);
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        }
    }

    private void bindUpdateSection(@NonNull Ao3AfterwordViewHolder holder,
                                   @NonNull Ao3TypographyStyler styler,
                                   boolean hasMessage) {
        if (holder.layoutUpdateSection == null) return;
        String effectiveWorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
        if (effectiveWorkId == null) {
            holder.layoutUpdateSection.setVisibility(View.GONE);
            return;
        }
        holder.layoutUpdateSection.setVisibility(View.VISIBLE);
        if (holder.layoutUpdateSection.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) holder.layoutUpdateSection.getLayoutParams();
            lp.topMargin = styler.dpToPx(hasMessage ? 20 : 12);
            holder.layoutUpdateSection.setLayoutParams(lp);
        }

        if (holder.btnCheckUpdate == null) return;
        Ao3ChapterFeedbackNode.resetPressState(holder.btnCheckUpdate);

        io.github.lecret4.zreader.theme.ReaderThemePalette palette = styler.palette;
        boolean isChecking = (updateCheckState == UpdateCheckState.CHECKING);
        boolean isUpdateAvailable = (updateCheckState == UpdateCheckState.UPDATE_AVAILABLE);

        int bgColor = isUpdateAvailable ? palette.accentSubtle : palette.surfaceBg;
        int strokeColor = isUpdateAvailable ? palette.accentPrimary : palette.divider;
        int fgColor = isUpdateAvailable
                ? palette.accentPrimary
                : (isChecking ? palette.textSub : palette.textHeavy);

        holder.btnCheckUpdate.setBackground(
                Ao3ChapterFeedbackNode.buildRoundedRectBg(bgColor, strokeColor, 6, 1, styler.density));
        holder.btnCheckUpdate.setEnabled(!isChecking);

        if (holder.tvUpdateLabel != null) {
            holder.tvUpdateLabel.setTypeface(styler.tf, isUpdateAvailable ? Typeface.BOLD : Typeface.NORMAL);
            holder.tvUpdateLabel.setLetterSpacing(styler.letterSpacing);
            holder.tvUpdateLabel.setTextColor(fgColor);
            switch (updateCheckState) {
                case CHECKING:
                    holder.tvUpdateLabel.setText(R.string.ao3_afterword_checking);
                    break;
                case UPDATE_AVAILABLE:
                    holder.tvUpdateLabel.setText(R.string.ao3_afterword_view_update);
                    break;
                case ERROR:
                    holder.tvUpdateLabel.setText(R.string.ao3_afterword_recheck);
                    break;
                case UP_TO_DATE:
                case IDLE:
                default:
                    holder.tvUpdateLabel.setText(R.string.action_check_update);
                    break;
            }
        }

        if (isChecking) {
            if (holder.ivUpdateIcon != null) {
                holder.ivUpdateIcon.setVisibility(View.GONE);
            }
            if (holder.svUpdateLoading != null) {
                holder.svUpdateLoading.setVisibility(View.VISIBLE);
                int spinPx = styler.dpToPx(14);
                holder.svUpdateLoading.setSpinnerDrawable(new Ao3Spinner.Drawable(palette.accentWarm, spinPx));
                holder.registerSpinner(holder.svUpdateLoading.getSpinnerDrawable(), holder.svUpdateLoading);
            }
        } else {
            if (holder.svUpdateLoading != null) {
                holder.svUpdateLoading.setVisibility(View.GONE);
            }
            if (holder.ivUpdateIcon != null) {
                holder.ivUpdateIcon.setVisibility(View.VISIBLE);
                holder.ivUpdateIcon.setColorFilter(fgColor);
            }
        }

        if (holder.tvUpdateStatus != null) {
            if (!isChecking && updateStatusMessage != null && !updateStatusMessage.isEmpty()) {
                holder.tvUpdateStatus.setVisibility(View.VISIBLE);
                holder.tvUpdateStatus.setText(updateStatusMessage);
                int statusColor;
                if (updateCheckState == UpdateCheckState.UPDATE_AVAILABLE) {
                    statusColor = palette.accentPrimary;
                } else if (updateCheckState == UpdateCheckState.ERROR) {
                    statusColor = palette.accentWarm;
                } else {
                    statusColor = palette.textLight;
                }
                styler.applySubTypography(holder.tvUpdateStatus, 0.78f, statusColor, Typeface.NORMAL);
            } else {
                holder.tvUpdateStatus.setVisibility(View.GONE);
            }
        }

        if (!isChecking) {
            Ao3ChapterFeedbackNode.attachBounceStrokeEffect(
                    holder.btnCheckUpdate,
                    bgColor,
                    strokeColor,
                    palette.accentPrimary,
                    6,
                    styler.density,
                    v -> {
                        if (afterwordHost != null && updateCheckState != UpdateCheckState.CHECKING) {
                            afterwordHost.onRequestCheckWorkUpdate(this);
                        }
                    }
            );
        } else {
            holder.btnCheckUpdate.setOnTouchListener(null);
            holder.btnCheckUpdate.setOnClickListener(v -> {});
        }
    }

    public static class Ao3AfterwordViewHolder extends Ao3ViewHolder {
        public final TextView tvHeader;
        public final TextView tvMessage;
        public final View layoutUpdateSection;
        public final View btnCheckUpdate;
        public final android.widget.ImageView ivUpdateIcon;
        public final Ao3SpinnerView svUpdateLoading;
        public final TextView tvUpdateLabel;
        public final TextView tvUpdateStatus;

        public Ao3AfterwordViewHolder(@NonNull View itemView) {
            super(itemView);
            tvHeader = itemView.findViewById(R.id.tv_afterword_badge);
            tvMessage = itemView.findViewById(R.id.tv_afterword_message);
            layoutUpdateSection = itemView.findViewById(R.id.layout_afterword_update_section);
            btnCheckUpdate = itemView.findViewById(R.id.btn_afterword_check_update);
            ivUpdateIcon = itemView.findViewById(R.id.iv_afterword_update_icon);
            svUpdateLoading = itemView.findViewById(R.id.sv_afterword_update_loading);
            tvUpdateLabel = itemView.findViewById(R.id.tv_afterword_update_label);
            tvUpdateStatus = itemView.findViewById(R.id.tv_afterword_update_status);
        }
    }

    // =========================================================================
    // Ao3AfterwordNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        @NonNull
        private String header;
        @NonNull
        private String message;

        public Data(@NonNull String language, @NonNull String header, @NonNull String message) {
            super(language);
            this.header = header;
            this.message = message;
        }

        @NonNull
        public String getHeader() {
            return header;
        }

        @NonNull
        public String getMessage() {
            return message;
        }

        @NonNull
        @Override
        public Ao3AfterwordNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            String transHeader = StaticDictionary.translateAfterwordHeader(targetLanguage, null);
            String transMessage = StaticDictionary.translateAfterwordMessage(targetLanguage, message, null);
            return new Ao3AfterwordNode.Data(targetLanguage, transHeader, transMessage);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3AfterwordNode.Data) {
                Ao3AfterwordNode.Data o = (Ao3AfterwordNode.Data) other;
                this.header = o.header;
                if (!o.message.isEmpty()) this.message = o.message;
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return Collections.emptyList(); // 后记固定文案通过骨架静态翻译
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex == 0 && text != null) {
                this.message = text;
            }
        }

        @Override
        public boolean isFullyTranslated() {
            return true;
        }

        @Override
        public boolean isEmpty() {
            return message.isEmpty();
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return message.isEmpty();
        }
    }
}
