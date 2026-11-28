package io.github.lecret4.zreader.reader.ao3.node;

import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;

import java.util.Collections;
import java.util.List;

/**
 * 场景分割线节点 (Ao3DividerNode)
 * 渲染文章内的 hr 场景分割，以对称短线与中央星芒装饰呈现。
 * 点击支持唤出菜单控制栏。
 */
public class Ao3DividerNode extends Ao3Node {

    private final Ao3DividerNode.Data data = new Ao3DividerNode.Data(Language.AUTO.getCode());

    public Ao3DividerNode(long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.DIVIDER, startOffset, endOffset, chapterIndex, nodeIndex);
    }

    @NonNull
    @Override
    public Ao3DividerNode.Data getOriginalData() {
        return data;
    }

    @Nullable
    @Override
    public Ao3DividerNode.Data getTranslationData() {
        return data;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
    }

    @Override
    public CharSequence getText() {
        return "——— ✦ ———";
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder, SettingManager settings,
                                 @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3DividerViewHolder)) return;
        Ao3DividerViewHolder holder = (Ao3DividerViewHolder) rawHolder;

        Ao3TypographyStyler styler = Ao3TypographyStyler.from(holder.itemView, settings, settingCtx);

        if (holder.dividerLineLeft != null) {
            holder.dividerLineLeft.setBackgroundColor(styler.palette.carveDivider);
        }
        if (holder.dividerLineRight != null) {
            holder.dividerLineRight.setBackgroundColor(styler.palette.carveDivider);
        }
        if (holder.tvOrnament != null) {
            holder.tvOrnament.setTextColor(styler.palette.textLight);
            holder.tvOrnament.setLetterSpacing(styler.letterSpacing);
        }

        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
    }

    public static class Ao3DividerViewHolder extends Ao3ViewHolder {
        public final View dividerLineLeft;
        public final View dividerLineRight;
        public final TextView tvOrnament;

        public Ao3DividerViewHolder(@NonNull View itemView) {
            super(itemView);
            dividerLineLeft = itemView.findViewById(R.id.divider_line_left);
            dividerLineRight = itemView.findViewById(R.id.divider_line_right);
            tvOrnament = itemView.findViewById(R.id.tv_divider_ornament);
        }
    }

    public static class Data extends Ao3Node.Data {
        public Data(@NonNull String language) {
            super(language);
        }

        @NonNull
        @Override
        public Ao3Node.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            return new Ao3DividerNode.Data(targetLanguage);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return Collections.emptyList();
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
        }

        @Override
        public boolean isFullyTranslated() {
            return true;
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return true;
        }
    }
}
