package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 可移除筛选胶囊视图 (Ao3RemovablePillView)
 * 保证右侧关闭符号「×」始终保持单行、垂直居中并与文本维持固定间距；
 * 当内容接近容器宽度上限时，由左侧文本自动换行而不是挤压或裁切「×」。
 */
public class Ao3RemovablePillView extends ViewGroup {

    private final TextView tvLabel;
    private final TextView tvRemove;
    private int gapPx;

    public Ao3RemovablePillView(@NonNull Context context) {
        this(context, null);
    }

    public Ao3RemovablePillView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Ao3RemovablePillView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = context.getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (4 * density);
        setPadding(padH, padV, padH, padV);
        gapPx = Math.round(6 * density);

        tvLabel = new TextView(context);
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvLabel.setSingleLine(false);
        tvLabel.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        addView(tvLabel);

        tvRemove = new TextView(context);
        tvRemove.setText("×");
        tvRemove.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvRemove.setTypeface(null, Typeface.BOLD);
        tvRemove.setSingleLine(true);
        tvRemove.setMaxLines(1);
        tvRemove.setGravity(Gravity.CENTER);
        addView(tvRemove);
    }

    /**
     * 配置胶囊展示文案与主题样式
     */
    public void configure(@NonNull CharSequence text,
                          @NonNull ThemePalette palette,
                          boolean isEnabled,
                          boolean isExcluded) {
        float density = getResources().getDisplayMetrics().density;

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12 * density);
        int strokeWidth = Math.max(1, Math.round((isExcluded ? 1.2f : 1.0f) * density));
        int strokeColor = isExcluded ? palette.errorInfo : palette.divider;
        if (isEnabled) {
            bg.setColor(palette.surfaceBg);
            bg.setStroke(strokeWidth, strokeColor);
            setAlpha(1.0f);
        } else {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(strokeWidth, strokeColor, 4.0f * density, 3.0f * density);
            setAlpha(0.38f);
        }
        setBackground(bg);

        tvLabel.setText(text);
        tvLabel.setTextColor(isEnabled ? palette.primaryText : palette.textSecondary);
        tvRemove.setTextColor(isEnabled ? palette.textSecondary : palette.textMuted);
    }

    /**
     * 控制胶囊标签是否强制单行展示（用于横向滚动两行胶囊栏，严格约束单行高度上限）。
     */
    public void setSingleLineLabel(boolean singleLine) {
        tvLabel.setSingleLine(singleLine);
        tvLabel.setMaxLines(singleLine ? 1 : Integer.MAX_VALUE);
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        int padLeft = getPaddingLeft();
        int padRight = getPaddingRight();
        int padTop = getPaddingTop();
        int padBottom = getPaddingBottom();

        int unspecifiedSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        tvRemove.measure(unspecifiedSpec, unspecifiedSpec);
        int removeW = tvRemove.getMeasuredWidth();
        int removeH = tvRemove.getMeasuredHeight();

        int reservedWidth = padLeft + padRight + gapPx + removeW;
        int labelHeightSpec = (heightMode == MeasureSpec.UNSPECIFIED)
                ? unspecifiedSpec
                : MeasureSpec.makeMeasureSpec(Math.max(0, heightSize - padTop - padBottom), MeasureSpec.AT_MOST);

        int labelWidthSpec;
        if (widthMode == MeasureSpec.UNSPECIFIED) {
            labelWidthSpec = unspecifiedSpec;
        } else {
            int maxLabelWidth = Math.max(0, widthSize - reservedWidth);
            labelWidthSpec = MeasureSpec.makeMeasureSpec(maxLabelWidth, MeasureSpec.AT_MOST);
        }
        tvLabel.measure(labelWidthSpec, labelHeightSpec);

        int labelW = tvLabel.getMeasuredWidth();
        int labelH = tvLabel.getMeasuredHeight();
        Layout textLayout = tvLabel.getLayout();
        if (textLayout != null && textLayout.getLineCount() > 1) {
            float maxLineWidth = 0f;
            int oldLines = textLayout.getLineCount();
            for (int i = 0; i < oldLines; i++) {
                maxLineWidth = Math.max(maxLineWidth, textLayout.getLineMax(i));
            }
            int tightLabelW = (int) Math.ceil(maxLineWidth)
                    + tvLabel.getCompoundPaddingLeft()
                    + tvLabel.getCompoundPaddingRight();
            if (tightLabelW < labelW) {
                tvLabel.measure(
                        MeasureSpec.makeMeasureSpec(tightLabelW, MeasureSpec.EXACTLY),
                        labelHeightSpec
                );
                Layout newLayout = tvLabel.getLayout();
                if (newLayout != null && newLayout.getLineCount() > oldLines) {
                    tvLabel.measure(labelWidthSpec, labelHeightSpec);
                }
                labelW = tvLabel.getMeasuredWidth();
                labelH = tvLabel.getMeasuredHeight();
            }
        }

        int desiredWidth = padLeft + labelW + gapPx + removeW + padRight;
        int desiredHeight = padTop + Math.max(labelH, removeH) + padBottom;

        setMeasuredDimension(
                resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec)
        );
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int padLeft = getPaddingLeft();
        int padTop = getPaddingTop();
        int padBottom = getPaddingBottom();
        int contentHeight = Math.max(0, (b - t) - padTop - padBottom);

        int labelW = tvLabel.getMeasuredWidth();
        int labelH = tvLabel.getMeasuredHeight();
        int removeW = tvRemove.getMeasuredWidth();
        int removeH = tvRemove.getMeasuredHeight();

        int labelTop = padTop + (contentHeight - labelH) / 2;
        int removeTop = padTop + (contentHeight - removeH) / 2;

        boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int labelLeft;
        int removeLeft;
        if (isRtl) {
            removeLeft = padLeft;
            labelLeft = removeLeft + removeW + gapPx;
        } else {
            labelLeft = padLeft;
            removeLeft = labelLeft + labelW + gapPx;
        }

        tvLabel.layout(labelLeft, labelTop, labelLeft + labelW, labelTop + labelH);
        tvRemove.layout(removeLeft, removeTop, removeLeft + removeW, removeTop + removeH);
    }
}
