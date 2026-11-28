package io.github.lecret4.zreader.ao3.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.LineBackgroundSpan;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/**
 * 实线下划线 Span (基于 Paint 绘制，精准支撑跨行平滑延伸)
 * 特性：
 * 1. 采用全局共享 Paint 缓存，避免频繁创建独立的 Paint 对象；
 * 2. 精准匹配文字起止点与换行，使用硬件加速友好的 drawLine 绘制下划线；
 * 3. 模拟浏览器网页超链接触摸反馈（按下时局部绘制半透明微底色，移出或抬起取消）。
 */
public class SolidUnderlineSpan implements LineBackgroundSpan {

    public interface OnSpanClickListener {
        void onSpanClick(@NonNull View widget);
    }

    private static final Map<String, Paint> sPaintCache = new HashMap<>();

    private final WeakReference<TextView> textViewRef;
    private final float underlineOffset;
    private final Paint linePaint;
    private final int underlineColor;

    private boolean isClickable = true;
    private boolean isPressed = false;
    private int pressedBgColor = 0;
    private OnSpanClickListener clickListener;

    public SolidUnderlineSpan(TextView textView, int color, float strokeWidth, float underlineOffset) {
        this.textViewRef = new WeakReference<>(textView);
        this.underlineOffset = underlineOffset;
        this.underlineColor = color;
        this.linePaint = getOrCreatePaint(color, strokeWidth);
    }

    public boolean isClickable() {
        return isClickable;
    }

    public void setClickable(boolean clickable) {
        this.isClickable = clickable;
    }

    public boolean isPressed() {
        return isPressed;
    }

    public void setPressed(boolean pressed) {
        this.isPressed = pressed;
    }

    public void setPressedBgColor(int color) {
        this.pressedBgColor = color;
    }

    public void setClickListener(@Nullable OnSpanClickListener listener) {
        this.clickListener = listener;
    }

    public void performClick(@NonNull View widget) {
        if (isClickable && clickListener != null) {
            clickListener.onSpanClick(widget);
        }
    }

    private static Paint getOrCreatePaint(int color, float strokeWidth) {
        String key = "line_" + color + "_" + strokeWidth;
        synchronized (sPaintCache) {
            Paint p = sPaintCache.get(key);
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(color);
                p.setStrokeWidth(strokeWidth);
                p.setStrokeCap(Paint.Cap.ROUND);
                sPaintCache.put(key, p);
            }
            return p;
        }
    }

    private static Paint getOrCreatePressedBgPaint(int color) {
        String key = "bg_" + color;
        synchronized (sPaintCache) {
            Paint p = sPaintCache.get(key);
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.FILL);
                p.setColor(color);
                sPaintCache.put(key, p);
            }
            return p;
        }
    }

    @Override
    public void drawBackground(Canvas canvas, Paint paint, int left, int right, int top, int baseline, int bottom,
                               CharSequence text, int start, int end, int lnum) {
        if (!(text instanceof Spanned)) return;
        Spanned spanned = (Spanned) text;
        int spanStart = spanned.getSpanStart(this);
        int spanEnd = spanned.getSpanEnd(this);
        if (spanStart < 0 || spanEnd < 0) return;

        int lineSpanStart = Math.max(start, spanStart);
        int lineSpanEnd = Math.min(end, spanEnd);
        if (lineSpanStart >= lineSpanEnd) return;

        int effectiveEnd = lineSpanEnd;
        while (effectiveEnd > lineSpanStart && Character.isWhitespace(text.charAt(effectiveEnd - 1))) {
            effectiveEnd--;
        }
        if (effectiveEnd <= lineSpanStart) return;

        TextView tv = textViewRef.get();
        if (tv == null) return;
        Layout layout = tv.getLayout();
        if (layout == null) return;

        float startX = layout.getPrimaryHorizontal(lineSpanStart);
        float endX;

        if (effectiveEnd < layout.getLineEnd(lnum)) {
            endX = layout.getPrimaryHorizontal(effectiveEnd);
        } else {
            float lastCharLeft = layout.getPrimaryHorizontal(effectiveEnd - 1);
            float lastCharWidth;
            ReplacementSpan[] replacements = spanned.getSpans(effectiveEnd - 1, effectiveEnd, ReplacementSpan.class);
            if (replacements != null && replacements.length > 0) {
                lastCharWidth = replacements[0].getSize(paint, text, effectiveEnd - 1, effectiveEnd, null);
            } else {
                lastCharWidth = paint.measureText(text, effectiveEnd - 1, effectiveEnd);
            }
            endX = lastCharLeft + lastCharWidth;
        }

        float x1 = Math.min(startX, endX);
        float x2 = Math.max(startX, endX);
        if (x2 - x1 < 1.0f) return;

        Paint.FontMetrics fm = paint.getFontMetrics();
        float density = tv.getResources().getDisplayMetrics().density;

        // 1. 模拟浏览器网页超链接触摸高亮微底色效果
        if (isPressed && isClickable) {
            int bgColor = (pressedBgColor != 0)
                    ? pressedBgColor
                    : ColorUtils.setAlphaComponent(underlineColor, 0x2E);
            Paint bgPaint = getOrCreatePressedBgPaint(bgColor);
            float topY = baseline + fm.ascent - 1.0f * density;
            float botY = baseline + fm.descent + underlineOffset + linePaint.getStrokeWidth();
            RectF bgRect = new RectF(x1 - 2.5f * density, topY, x2 + 2.5f * density, botY);
            canvas.drawRoundRect(bgRect, 3.0f * density, 3.0f * density, bgPaint);
        }

        // 2. 绘制实线下划线
        float y = baseline + fm.descent + underlineOffset;
        canvas.drawLine(x1, y, x2, y, linePaint);
    }
}
