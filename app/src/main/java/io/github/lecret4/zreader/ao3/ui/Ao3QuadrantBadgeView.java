package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.Objects;

/**
 * AO3 四象限微徽章单 View 高性能渲染组件 (Ao3QuadrantBadgeView)
 * 采用单一 View + 纯 Canvas onDraw 绘制 4 个象限（分级、取向、预警、完结）：
 * 1. 彻底移除原本包含 4 个 TextView + 3 个嵌套 LinearLayout 的繁重层次结构（减少 6 个子 View 实例）；
 * 2. 避免滑动时频繁 new GradientDrawable 产生的严重 GC 压力与内存抖动；
 * 3. 规避在 onBindViewHolder 中调用 setTextSize / setPadding 导致的 requestLayout 重排。
 */
public class Ao3QuadrantBadgeView extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF quadrantRect = new RectF();

    private Ao3Rating rating = Ao3Rating.NOT_RATED;
    private String categorySymbol = "";
    private Ao3WorkItem.WarningType warning = Ao3WorkItem.WarningType.NONE;
    private boolean isCompleted = false;
    private ThemePalette palette;

    // 预计算的像素尺寸 (dp -> px)
    private float density;
    private float cornerRadiusPx;
    private float size10_5Sp;
    private float size11Sp;
    private float size12Sp;

    public Ao3QuadrantBadgeView(Context context) {
        super(context);
        init();
    }

    public Ao3QuadrantBadgeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public Ao3QuadrantBadgeView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        cornerRadiusPx = 4f * density;

        size10_5Sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, getResources().getDisplayMetrics());
        size11Sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.0f, getResources().getDisplayMetrics());
        size12Sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.0f, getResources().getDisplayMetrics());

        bgPaint.setStyle(Paint.Style.FILL);

        textPaint.setStyle(Paint.Style.FILL);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    }

    /**
     * 设置象限元数据并更新绘制（值未变化时不重复绘制）
     */
    public void setMetadata(
            @Nullable Ao3Rating rating,
            @Nullable String category,
            @Nullable Ao3WorkItem.WarningType warning,
            boolean isCompleted,
            @NonNull ThemePalette palette
    ) {
        Ao3Rating newRating = (rating != null) ? rating : Ao3Rating.NOT_RATED;
        String newCatSymbol = Ao3WorkItem.getCategorySymbol(category);
        Ao3WorkItem.WarningType newWarning = (warning != null) ? warning : Ao3WorkItem.WarningType.NONE;

        boolean changed = (this.rating != newRating)
                || !Objects.equals(this.categorySymbol, newCatSymbol)
                || (this.warning != newWarning)
                || (this.isCompleted != isCompleted)
                || (this.palette != palette);

        if (changed) {
            this.rating = newRating;
            this.categorySymbol = (newCatSymbol != null) ? newCatSymbol : "";
            this.warning = newWarning;
            this.isCompleted = isCompleted;
            this.palette = palette;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = Math.round(44f * density);
        int w = resolveSize(defaultSize, widthMeasureSpec);
        int h = resolveSize(defaultSize, heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        ThemePalette p = palette;
        if (p == null) return;

        float boxSize = 20f * density;
        float gap = 2f * density;
        float offset = 1f * density;

        // 象限 1 (左上): 分级 (G/T/M/E/?)
        float q1Left = offset;
        float q1Top = offset;
        drawQuadrant(
                canvas,
                q1Left, q1Top, boxSize,
                rating.getBadgeBgColor(p),
                rating.getBadgeTextColor(p),
                rating.getCode(),
                size10_5Sp,
                0f
        );

        // 象限 2 (右上): 配对取向 (♂♂, ♀♀, ⚥, ∅, ✦, ~)
        float q2Left = offset + boxSize + gap;
        float q2Top = offset;
        float catTextSize = (categorySymbol.length() > 1) ? size10_5Sp : size12Sp;
        drawQuadrant(
                canvas,
                q2Left, q2Top, boxSize,
                p.surfaceBg,
                p.textSecondary,
                categorySymbol,
                catTextSize,
                0f
        );

        // 象限 3 (左下): 预警 (– / ! / ?)
        float q3Left = offset;
        float q3Top = offset + boxSize + gap;
        int warningBg;
        int warningTextColor;
        if (warning == Ao3WorkItem.WarningType.APPLIED) {
            warningBg = p.isDark ? 0x33EF4444 : 0xFFFEE2E2;
            warningTextColor = p.isDark ? 0xFFF87171 : 0xFFDC2626;
        } else if (warning == Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE) {
            warningBg = p.isDark ? 0x33F59E0B : 0xFFFEF3C7;
            warningTextColor = p.isDark ? 0xFFFCD34D : 0xFFB45309;
        } else {
            warningBg = p.surfaceBg;
            warningTextColor = p.textSecondary;
        }
        drawQuadrant(
                canvas,
                q3Left, q3Top, boxSize,
                warningBg,
                warningTextColor,
                warning.getSymbol(),
                size10_5Sp,
                0f
        );

        // 象限 4 (右下): 完结状态 (✔ / ...)
        float q4Left = offset + boxSize + gap;
        float q4Top = offset + boxSize + gap;
        int completeBg;
        int completeTextColor;
        String completeText;
        float completeTextSize;
        float yLift;

        if (isCompleted) {
            completeBg = p.isDark ? 0x3322C55E : 0xFFDCFCE7;
            completeTextColor = p.isDark ? 0xFF4ADE80 : 0xFF166534;
            completeText = "✔";
            completeTextSize = size10_5Sp;
            yLift = 0f;
        } else {
            completeBg = p.surfaceBg;
            completeTextColor = p.textSecondary;
            completeText = "...";
            completeTextSize = size11Sp;
            yLift = -1.75f * density; // 抵消省略号默认下沉基线
        }
        drawQuadrant(
                canvas,
                q4Left, q4Top, boxSize,
                completeBg,
                completeTextColor,
                completeText,
                completeTextSize,
                yLift
        );
    }

    private void drawQuadrant(
            Canvas canvas,
            float left, float top, float size,
            int bgColor, int textColor,
            @Nullable String text,
            float textSize,
            float yOffset
    ) {
        quadrantRect.set(left, top, left + size, top + size);
        bgPaint.setColor(bgColor);
        canvas.drawRoundRect(quadrantRect, cornerRadiusPx, cornerRadiusPx, bgPaint);

        if (text != null && !text.isEmpty()) {
            textPaint.setColor(textColor);
            textPaint.setTextSize(textSize);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float cx = left + size / 2f;
            float cy = top + size / 2f + yOffset;
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(text, cx, baseline, textPaint);
        }
    }
}
