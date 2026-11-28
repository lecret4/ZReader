package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.Objects;

/**
 * 告示板样式模板 (对应 ViewType.NOTICE_BOARD)
 * <p>
 * 用于纯粹的信息展示与风险提示，不具备设置值、交互变更或作用域覆盖状态。
 * 支持 {@link Style#INFO} 与 {@link Style#WARN} 两种样式方案，全部颜色严格从 {@link ThemePalette} 动态解析。
 */
public class NoticeBoardViewTemplate extends ViewTemplate {

    /**
     * 告示板视觉样式方案
     */
    public enum Style {
        INFO,
        WARN
    }

    /**
     * 基于主题调色盘解析出的告示板配色集合
     */
    public static final class StyleColors {
        public final int backgroundColor;
        public final int strokeColor;
        public final int iconColor;
        public final int textColor;

        public StyleColors(int backgroundColor, int strokeColor, int iconColor, int textColor) {
            this.backgroundColor = backgroundColor;
            this.strokeColor = strokeColor;
            this.iconColor = iconColor;
            this.textColor = textColor;
        }
    }

    private final Style style;
    @StringRes
    private final int messageRes;
    private final boolean standaloneCard;

    public NoticeBoardViewTemplate(@NonNull Style style, @StringRes int messageRes, boolean standaloneCard) {
        this.style = Objects.requireNonNull(style, "style must not be null");
        this.messageRes = messageRes;
        this.standaloneCard = standaloneCard;
    }

    public NoticeBoardViewTemplate(@NonNull Style style, @StringRes int messageRes) {
        this(style, messageRes, false);
    }

    public static NoticeBoardViewTemplate info(@StringRes int messageRes) {
        return new NoticeBoardViewTemplate(Style.INFO, messageRes, false);
    }

    public static NoticeBoardViewTemplate infoCard(@StringRes int messageRes) {
        return new NoticeBoardViewTemplate(Style.INFO, messageRes, true);
    }

    public static NoticeBoardViewTemplate warn(@StringRes int messageRes) {
        return new NoticeBoardViewTemplate(Style.WARN, messageRes, false);
    }

    public static NoticeBoardViewTemplate warnCard(@StringRes int messageRes) {
        return new NoticeBoardViewTemplate(Style.WARN, messageRes, true);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.NOTICE_BOARD;
    }

    @Override
    public boolean providesOwnCard() {
        return standaloneCard;
    }

    @NonNull
    public Style getStyle() {
        return style;
    }

    @StringRes
    public int getMessageRes() {
        return messageRes;
    }

    @NonNull
    public String getMessage(@Nullable Context context) {
        return context != null && messageRes != 0 ? context.getString(messageRes) : "";
    }

    public boolean isStandaloneCard() {
        return standaloneCard;
    }

    /**
     * 从主题调色盘推导当前样式对应的背景、描边、图标与正文颜色
     */
    @NonNull
    public StyleColors resolveStyleColors(@NonNull ThemePalette palette) {
        int semanticColor = (style == Style.WARN) ? palette.errorInfo : palette.accent;
        float bgRatio = palette.isDark ? 0.14f : 0.08f;
        float strokeRatio = palette.isDark ? 0.36f : 0.28f;

        int bgColor = ThemePalette.blendColors(palette.cardBg, semanticColor, bgRatio);
        int strokeColor = ThemePalette.blendColors(palette.cardBg, semanticColor, strokeRatio);
        return new StyleColors(bgColor, strokeColor, semanticColor, palette.primaryText);
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(false);
        row.setFocusable(false);
        row.setHapticFeedbackEnabled(false);

        int iconSize = (int) ((standaloneCard ? 20 : 18) * density);
        ImageView ivIcon = new ImageView(context);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd((int) (10 * density));
        ivIcon.setLayoutParams(iconParams);
        ivIcon.setImageResource(resolveIconResId());
        ivIcon.setTag("notice_icon");
        row.addView(ivIcon);

        TextView tvMessage = new TextView(context);
        tvMessage.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        if (messageRes != 0) tvMessage.setText(messageRes);
        tvMessage.setTextSize(12.5f);
        tvMessage.setLineSpacing(2.5f * density, 1.0f);
        tvMessage.setTag("notice_message");
        row.addView(tvMessage);

        View root;
        if (standaloneCard) {
            MaterialCardView card = new MaterialCardView(context);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            cardParams.topMargin = (int) (12 * density);
            card.setLayoutParams(cardParams);
            card.setRadius(16 * density);
            card.setCardElevation(1 * density);
            card.setStrokeWidth(Math.max(1, (int) (1 * density)));
            card.setClickable(false);
            card.setFocusable(false);
            card.setTag("notice_board_card");

            int padH = (int) (14 * density);
            int padV = (int) (12 * density);
            row.setLayoutParams(new MaterialCardView.LayoutParams(
                    MaterialCardView.LayoutParams.MATCH_PARENT,
                    MaterialCardView.LayoutParams.WRAP_CONTENT
            ));
            row.setPadding(padH, padV, padH, padV);
            card.addView(row);
            root = card;
        } else {
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rowParams.topMargin = (int) (8 * density);
            row.setLayoutParams(rowParams);
            int padH = (int) (12 * density);
            int padV = (int) (10 * density);
            row.setPadding(padH, padV, padH, padV);
            row.setTag("notice_board_inline");
            root = row;
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);
        return root;
    }

    private int resolveIconResId() {
        return (style == Style.WARN) ? R.drawable.ic_warning : R.drawable.ic_info;
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        ImageView ivIcon = targetView.findViewWithTag("notice_icon");
        if (ivIcon != null) {
            ivIcon.setImageResource(resolveIconResId());
        }
        TextView tvMessage = targetView.findViewWithTag("notice_message");
        if (tvMessage != null && messageRes != 0) {
            tvMessage.setText(messageRes);
        }
    }

    @Override
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        StyleColors colors = resolveStyleColors(palette);

        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            card.setCardBackgroundColor(colors.backgroundColor);
            card.setStrokeColor(colors.strokeColor);
        } else {
            float density = view.getContext().getResources().getDisplayMetrics().density;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(10 * density);
            bg.setColor(colors.backgroundColor);
            bg.setStroke(Math.max(1, (int) (1 * density)), colors.strokeColor);
            view.setBackground(bg);
        }

        ImageView ivIcon = view.findViewWithTag("notice_icon");
        if (ivIcon != null) {
            ivIcon.setImageTintList(ColorStateList.valueOf(colors.iconColor));
        }

        TextView tvMessage = view.findViewWithTag("notice_message");
        if (tvMessage != null) {
            tvMessage.setTextColor(colors.textColor);
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        view.setClickable(false);
        view.setFocusable(false);
    }

    @Override
    public void updateCustomizedState(View view, boolean isCustomized, SettingScope scope, Runnable onResetClicked) {
        // 告示板不是可配置设置项，不存在作用域覆盖高亮与重置按钮
    }
}
