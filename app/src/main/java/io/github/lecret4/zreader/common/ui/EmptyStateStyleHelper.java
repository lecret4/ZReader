package io.github.lecret4.zreader.common.ui;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 通用空状态按钮样式与交互辅助工具 (EmptyStateStyleHelper)
 * 职责：
 * 1. 参照作品卡片底部「立即阅读 / 加入书架」的分级轻强调体系，区分主/次操作按钮的视觉权重；
 *    - 主按钮：微透强调底座 + 强调描边 + palette.accent 粗体图文
 *    - 次按钮：微沉中性底座 + 分割线描边 + palette.textSecondary 常规字重图文
 * 2. 严格基于 ThemePalette 语义色块动态渲染，接入 TouchEffectHelper 物理微缩放反馈。
 */
public final class EmptyStateStyleHelper {

    private EmptyStateStyleHelper() {
    }

    public static void bindPrimaryButton(@Nullable View button,
                                         @Nullable ImageView iconView,
                                         @Nullable TextView textView,
                                         @NonNull ThemePalette palette,
                                         @DrawableRes int iconRes,
                                         @NonNull CharSequence label,
                                         @Nullable View.OnClickListener onClick) {
        if (button == null) return;
        button.setVisibility(View.VISIBLE);
        float density = button.getResources().getDisplayMetrics().density;
        float cornerPx = 12f * density;
        int fillColor = ColorUtils.compositeColors(palette.accentSecondary, palette.cardBg);
        int pressedFillColor = ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(palette.accent, palette.isDark ? 56 : 36),
                palette.cardBg
        );
        int normalStrokePx = Math.max(1, Math.round(1.0f * density));
        int pressedStrokePx = Math.max(2, Math.round(1.8f * density));
        int normalStrokeColor = ColorUtils.setAlphaComponent(palette.accent, palette.isDark ? 110 : 88);
        int fgColor = palette.accent;

        if (iconView != null) {
            if (iconRes != 0) {
                iconView.setVisibility(View.VISIBLE);
                iconView.setImageResource(iconRes);
                iconView.setImageTintList(ColorStateList.valueOf(fgColor));
            } else {
                iconView.setVisibility(View.GONE);
            }
        }
        if (textView != null) {
            textView.setText(label);
            textView.setTextColor(fgColor);
            textView.setTypeface(null, Typeface.BOLD);
        }

        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setShape(GradientDrawable.RECTANGLE);
        normalBg.setCornerRadius(cornerPx);
        normalBg.setColor(fillColor);
        normalBg.setStroke(normalStrokePx, normalStrokeColor);
        button.setBackground(normalBg);

        TouchEffectHelper.attachTile(button, (v, isPressed) -> {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(cornerPx);
            bg.setColor(isPressed ? pressedFillColor : fillColor);
            bg.setStroke(isPressed ? pressedStrokePx : normalStrokePx,
                    isPressed ? palette.accent : normalStrokeColor);
            v.setBackground(bg);
        }, onClick);
    }

    public static void bindSecondaryButton(@Nullable View button,
                                           @Nullable ImageView iconView,
                                           @Nullable TextView textView,
                                           @NonNull ThemePalette palette,
                                           @DrawableRes int iconRes,
                                           @NonNull CharSequence label,
                                           @Nullable View.OnClickListener onClick) {
        if (button == null) return;
        button.setVisibility(View.VISIBLE);
        float density = button.getResources().getDisplayMetrics().density;
        float cornerPx = 12f * density;
        int fillColor = palette.surfaceBg;
        int pressedFillColor = ThemePalette.blendColors(palette.surfaceBg, palette.cardBg, 0.4f);
        int normalStrokePx = Math.max(1, Math.round(1.0f * density));
        int pressedStrokePx = Math.max(1, Math.round(1.5f * density));
        int pressedStrokeColor = ColorUtils.setAlphaComponent(palette.textSecondary, 140);
        int fgColor = palette.textSecondary;

        if (iconView != null) {
            if (iconRes != 0) {
                iconView.setVisibility(View.VISIBLE);
                iconView.setImageResource(iconRes);
                iconView.setImageTintList(ColorStateList.valueOf(fgColor));
            } else {
                iconView.setVisibility(View.GONE);
            }
        }
        if (textView != null) {
            textView.setText(label);
            textView.setTextColor(fgColor);
            textView.setTypeface(null, Typeface.NORMAL);
        }

        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setShape(GradientDrawable.RECTANGLE);
        normalBg.setCornerRadius(cornerPx);
        normalBg.setColor(fillColor);
        normalBg.setStroke(normalStrokePx, palette.divider);
        button.setBackground(normalBg);

        TouchEffectHelper.attachTile(button, (v, isPressed) -> {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(cornerPx);
            bg.setColor(isPressed ? pressedFillColor : fillColor);
            bg.setStroke(isPressed ? pressedStrokePx : normalStrokePx,
                    isPressed ? pressedStrokeColor : palette.divider);
            v.setBackground(bg);
            int tint = isPressed ? palette.primaryText : fgColor;
            if (iconView != null && iconRes != 0) {
                iconView.setImageTintList(ColorStateList.valueOf(tint));
            }
            if (textView != null) {
                textView.setTextColor(tint);
            }
        }, onClick);
    }
}
