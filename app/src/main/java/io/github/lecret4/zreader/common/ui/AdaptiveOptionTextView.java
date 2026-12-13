package io.github.lecret4.zreader.common.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.widget.TextViewCompat;

/**
 * 自适应选项按钮文本视图：
 * 1. 默认保留单行并在 [minTextSizeSp, maxTextSizeSp] 之间启用 AutoSize 缩字；
 * 2. 若包含空格的多词文案在最小字号下仍超出可用宽度，则自动切换为最多 2 行并允许随 minHeight 撑高，避免截断或单词被腰斩。
 */
public class AdaptiveOptionTextView extends AppCompatTextView {

    private static final int MODE_UNSET = 0;
    private static final int MODE_SINGLE_LINE_AUTOSIZE = 1;
    private static final int MODE_TWO_LINES = 2;

    private float minTextSizePx;
    private float maxTextSizePx;
    private int autoSizeStepPx = 1;
    private boolean adaptiveConfigured = false;
    private int currentMode = MODE_UNSET;
    private int lastEvaluatedAvailWidth = -1;

    public AdaptiveOptionTextView(@NonNull Context context) {
        super(context);
    }

    public AdaptiveOptionTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public AdaptiveOptionTextView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /**
     * 配置统一内边距、最小高度与弹性字号区间。
     */
    public void configureAdaptive(float minTextSizeSp,
                                  float maxTextSizeSp,
                                  int padHPx,
                                  int padVPx,
                                  int minHeightPx) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        this.minTextSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, minTextSizeSp, dm);
        this.maxTextSizePx = Math.max(this.minTextSizePx,
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, maxTextSizeSp, dm));
        this.autoSizeStepPx = Math.max(1, Math.round(0.5f * dm.scaledDensity));
        this.adaptiveConfigured = true;
        this.currentMode = MODE_UNSET;
        this.lastEvaluatedAvailWidth = -1;

        setGravity(Gravity.CENTER);
        setPadding(padHPx, padVPx, padHPx, padVPx);
        setMinHeight(minHeightPx);
        setMinimumHeight(minHeightPx);
        setSingleLine(false);
        setEllipsize(TextUtils.TruncateAt.END);
        setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);

        applySingleLineAutoSizeMode();
    }

    /**
     * 为任意支持 AutoSizeableTextView 的按钮/文本控件（如 MaterialButton）统一启用单行 AutoSize 缩字。
     */
    public static void applySingleLineAutoSize(@NonNull TextView tv, float minTextSizeSp, float maxTextSizeSp) {
        DisplayMetrics dm = tv.getResources().getDisplayMetrics();
        int minPx = Math.max(1, Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, minTextSizeSp, dm)));
        int maxPx = Math.max(minPx, Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, maxTextSizeSp, dm)));
        int stepPx = Math.max(1, Math.round(0.5f * dm.scaledDensity));

        tv.setSingleLine(false);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tv, minPx, maxPx, stepPx, TypedValue.COMPLEX_UNIT_PX);
    }

    private void applySingleLineAutoSizeMode() {
        if (currentMode == MODE_SINGLE_LINE_AUTOSIZE) {
            return;
        }
        currentMode = MODE_SINGLE_LINE_AUTOSIZE;
        setMaxLines(1);
        int minPx = Math.max(1, Math.round(minTextSizePx));
        int maxPx = Math.max(minPx, Math.round(maxTextSizePx));
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, minPx, maxPx, autoSizeStepPx, TypedValue.COMPLEX_UNIT_PX);
    }

    private void applyTwoLineFallbackMode() {
        if (currentMode == MODE_TWO_LINES) {
            return;
        }
        currentMode = MODE_TWO_LINES;
        TextViewCompat.setAutoSizeTextTypeWithDefaults(this, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
        setMaxLines(2);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, minTextSizePx);
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        lastEvaluatedAvailWidth = -1;
        super.setText(text, type);
    }

    @Override
    public void setTypeface(@Nullable Typeface tf, int style) {
        super.setTypeface(tf, style);
        if (adaptiveConfigured && lastEvaluatedAvailWidth >= 0) {
            lastEvaluatedAvailWidth = -1;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (adaptiveConfigured && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            int availWidth = MeasureSpec.getSize(widthMeasureSpec) - getCompoundPaddingLeft() - getCompoundPaddingRight();
            if (availWidth > 0 && availWidth != lastEvaluatedAvailWidth) {
                lastEvaluatedAvailWidth = availWidth;
                CharSequence text = getText();
                boolean shouldUseTwoLines = false;
                if (text != null && text.length() > 0 && containsWhitespace(text)) {
                    TextPaint tp = new TextPaint(getPaint());
                    tp.setTextSize(minTextSizePx);
                    float widthAtMin = tp.measureText(text, 0, text.length());
                    if (widthAtMin > availWidth - 0.5f) {
                        shouldUseTwoLines = true;
                    }
                }
                if (shouldUseTwoLines) {
                    applyTwoLineFallbackMode();
                } else {
                    applySingleLineAutoSizeMode();
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private static boolean containsWhitespace(@NonNull CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
