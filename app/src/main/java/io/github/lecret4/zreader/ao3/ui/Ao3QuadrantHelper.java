package io.github.lecret4.zreader.ao3.ui;

import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * AO3 四象限状态微徽章 (Rating, Category, Warning, Complete) 统一渲染辅助器
 */
public final class Ao3QuadrantHelper {

    private Ao3QuadrantHelper() {}

    /**
     * 高性能单 View 徽章绑定方式 (推荐书架等需要高频滑动的列表使用，零 GC 抖动、零布局重排)
     */
    public static void bind(
            @Nullable Ao3QuadrantBadgeView badgeView,
            @Nullable Ao3Rating rating,
            @Nullable String category,
            @Nullable Ao3WorkItem.WarningType warning,
            boolean isCompleted,
            @NonNull ThemePalette palette
    ) {
        if (badgeView != null) {
            badgeView.setMetadata(rating, category, warning, isCompleted, palette);
        }
    }

    public static void bind(
            @Nullable TextView tvRating,
            @Nullable TextView tvCategory,
            @Nullable TextView tvWarning,
            @Nullable TextView tvComplete,
            @Nullable Ao3Rating rating,
            @Nullable String category,
            @Nullable Ao3WorkItem.WarningType warning,
            boolean isCompleted,
            @NonNull ThemePalette palette,
            float density
    ) {
        int radiusPx = Math.round(4f * density);

        // 象限 1 (左上): 分级 (G/T/M/E/?)
        if (tvRating != null) {
            Ao3Rating r = (rating != null) ? rating : Ao3Rating.NOT_RATED;
            tvRating.setText(r.getCode());
            tvRating.setTextColor(r.getBadgeTextColor(palette));
            GradientDrawable bgRating = new GradientDrawable();
            bgRating.setColor(r.getBadgeBgColor(palette));
            bgRating.setCornerRadius(radiusPx);
            tvRating.setBackground(bgRating);
        }

        // 象限 2 (右上): 配对取向 (♂♂, ♀♀, ⚥, ∅, ✦, ~)
        if (tvCategory != null) {
            String catSymbol = Ao3WorkItem.getCategorySymbol(category);
            tvCategory.setText(catSymbol);
            tvCategory.setTextColor(palette.textSecondary);
            tvCategory.getPaint().setFakeBoldText(true);
            if (catSymbol != null && catSymbol.length() > 1) {
                tvCategory.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            } else {
                tvCategory.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
            }
            GradientDrawable bgCategory = new GradientDrawable();
            bgCategory.setColor(palette.surfaceBg);
            bgCategory.setCornerRadius(radiusPx);
            tvCategory.setBackground(bgCategory);
        }

        // 象限 3 (左下): 预警 (– / ! / ?)
        if (tvWarning != null) {
            Ao3WorkItem.WarningType w = (warning != null) ? warning : Ao3WorkItem.WarningType.NONE;
            tvWarning.setText(w.getSymbol());
            tvWarning.getPaint().setFakeBoldText(true);
            GradientDrawable bgWarning = new GradientDrawable();
            bgWarning.setCornerRadius(radiusPx);
            if (w == Ao3WorkItem.WarningType.APPLIED) {
                bgWarning.setColor(palette.isDark ? 0x33EF4444 : 0xFFFEE2E2);
                tvWarning.setTextColor(palette.isDark ? 0xFFF87171 : 0xFFDC2626);
            } else if (w == Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE) {
                bgWarning.setColor(palette.isDark ? 0x33F59E0B : 0xFFFEF3C7);
                tvWarning.setTextColor(palette.isDark ? 0xFFFCD34D : 0xFFB45309);
            } else {
                bgWarning.setColor(palette.surfaceBg);
                tvWarning.setTextColor(palette.textSecondary);
            }
            tvWarning.setBackground(bgWarning);
        }

        // 象限 4 (右下): 完结状态 (✔ / ...)
        if (tvComplete != null) {
            tvComplete.setText(isCompleted ? "✔" : "...");
            tvComplete.getPaint().setFakeBoldText(true);
            GradientDrawable bgComplete = new GradientDrawable();
            bgComplete.setCornerRadius(radiusPx);
            if (isCompleted) {
                tvComplete.setPadding(0, 0, 0, 0);
                tvComplete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                bgComplete.setColor(palette.isDark ? 0x3322C55E : 0xFFDCFCE7);
                tvComplete.setTextColor(palette.isDark ? 0xFF4ADE80 : 0xFF166534);
            } else {
                int pb = Math.round(3.5f * density);
                tvComplete.setPadding(0, 0, 0, pb);
                tvComplete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                bgComplete.setColor(palette.surfaceBg);
                tvComplete.setTextColor(palette.textSecondary);
            }
            tvComplete.setBackground(bgComplete);
        }
    }
}
