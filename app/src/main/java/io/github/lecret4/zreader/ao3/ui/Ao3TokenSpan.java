package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.style.ReplacementSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * AO3 搜索栏一键填入结构化整体值 (Token / Chip Span)
 * 职责：
 * 1. 对应用户需求：一键填入的值被视为一个整体，在搜索栏中具有特殊的胶囊徽章视觉效果；
 * 2. 携带实体的类别信息 (relationship / character / fandom)，支持分类同步至筛选器对应的维度；
 * 3. 完美兼容 ThemePalette 浅色与深色主题。
 */
public class Ao3TokenSpan extends ReplacementSpan {

    private final String text;
    private final String type;
    private final String label;
    private ThemePalette currentPalette;
    private final float density;

    private final int paddingH;
    private final int marginH;
    private final float cornerRadius;

    public Ao3TokenSpan(@NonNull Context context, @NonNull Ao3Suggestion suggestion, @Nullable ThemePalette palette) {
        this(context, suggestion.getText(), suggestion.getType(), suggestion.getLabel().resolve(context), palette);
    }

    public Ao3TokenSpan(@NonNull Context context, @NonNull String text, @NonNull String type, @NonNull String label, @Nullable ThemePalette palette) {
        this(text, type, label, palette, context.getResources().getDisplayMetrics().density);
    }

    public Ao3TokenSpan(@NonNull String text, @NonNull String type, @NonNull String label, @Nullable ThemePalette palette) {
        this(text, type, label, palette, 1.0f);
    }

    public Ao3TokenSpan(@NonNull String text, @NonNull String type, @NonNull String label, @Nullable ThemePalette palette, float density) {
        this.text = text;
        this.type = type;
        this.label = label;
        this.currentPalette = palette;
        this.density = density > 0 ? density : 1.0f;

        this.paddingH = (int) (7 * this.density);
        this.marginH = (int) (2 * this.density);
        this.cornerRadius = 5 * this.density;
    }

    @NonNull
    public String getText() {
        return text;
    }

    @NonNull
    public String getType() {
        return type;
    }

    @NonNull
    public String getLabel() {
        return label;
    }

    public void setPalette(@Nullable ThemePalette palette) {
        this.currentPalette = palette;
    }

    @Override
    public int getSize(@NonNull Paint paint, CharSequence textSeq, int start, int end, @Nullable Paint.FontMetricsInt fm) {
        float textWidth = paint.measureText(textSeq, start, end);
        return (int) (textWidth + 2 * paddingH + 2 * marginH);
    }

    @Override
    public void draw(@NonNull Canvas canvas, CharSequence textSeq, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
        float textWidth = paint.measureText(textSeq, start, end);
        float left = x + marginH;
        float right = left + textWidth + 2 * paddingH;

        // 根据字形指标计算胶囊上下边界，保证垂直居中
        Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
        float centerY = y + (metrics.ascent + metrics.descent) / 2f;
        float capsuleHeight = (metrics.descent - metrics.ascent) + 4 * density;
        float capTop = centerY - capsuleHeight / 2f;
        float capBottom = centerY + capsuleHeight / 2f;

        RectF rect = new RectF(left, capTop, right, capBottom);

        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        int bgColor = palette.surfaceBg;
        int strokeColor = palette.divider;
        int textColor = "relationship".equalsIgnoreCase(type) ? palette.primaryText : palette.textSecondary;

        int origColor = paint.getColor();
        Paint.Style origStyle = paint.getStyle();

        // 1. 绘制背景圆角矩形
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(bgColor);
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint);

        // 2. 绘制细边框
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1 * density);
        paint.setColor(strokeColor);
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint);

        // 3. 绘制文字
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(textColor);
        paint.setFakeBoldText(true);
        canvas.drawText(textSeq, start, end, left + paddingH, y, paint);

        // 恢复原有 paint 状态
        paint.setColor(origColor);
        paint.setStyle(origStyle);
        paint.setFakeBoldText(false);
    }
}
