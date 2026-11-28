package io.github.lecret4.zreader.ao3.ui;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.LineBackgroundSpan;
import android.text.style.ReplacementSpan;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/**
 * 点状虚线 Span (基于 Paint 与 DashPathEffect 绘制，精准支撑跨行平滑延伸)
 * 优化说明：
 * 1. 采用全局共享 Paint 缓存，避免每篇作品数十个标签频繁创建独立的 Paint 和 DashPathEffect 对象；
 * 2. 移除 Path 对象分配与 reset/moveTo/lineTo 路径调用，直接使用硬件加速友好的 drawLine，大幅减轻 GPU 光栅化压力。
 */
public class DottedUnderlineSpan implements LineBackgroundSpan {

    private static final Map<String, Paint> sPaintCache = new HashMap<>();

    private final WeakReference<TextView> textViewRef;
    private final float underlineOffset;
    private final Paint linePaint;

    public DottedUnderlineSpan(TextView textView, int color, float strokeWidth, float dotSpacing, float underlineOffset) {
        this.textViewRef = new WeakReference<>(textView);
        this.underlineOffset = underlineOffset;
        this.linePaint = getOrCreatePaint(color, strokeWidth, dotSpacing);
    }

    private static Paint getOrCreatePaint(int color, float strokeWidth, float dotSpacing) {
        String key = color + "_" + strokeWidth + "_" + dotSpacing;
        synchronized (sPaintCache) {
            Paint p = sPaintCache.get(key);
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(color);
                p.setStrokeWidth(strokeWidth);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setPathEffect(new DashPathEffect(new float[]{0.01f, dotSpacing}, 0));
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
        float y = baseline + fm.descent + underlineOffset;

        canvas.drawLine(x1, y, x2, y, linePaint);
    }
}
