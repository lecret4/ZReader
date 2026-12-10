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
 * 可交互下划线 Span 基类 (InteractiveUnderlineSpan)
 * 职责：
 * 1. 统一负责逐行精准绘制按压高亮圆角底色与底部下划线（实线 / 点状虚线）；
 * 2. 全局共享 Paint 缓存，避免为海量标签重复创建 Paint / PathEffect；
 * 3. 轻量承载点击、长按能力标志与可选 payload，供 {@link LinkTouchListener} 统一派发。
 */
public abstract class InteractiveUnderlineSpan implements LineBackgroundSpan {

    public interface OnSpanActionListener {
        void onSpanAction(@NonNull View widget, @NonNull InteractiveUnderlineSpan span);
    }

    public interface OnSpanClickListener {
        void onSpanClick(@NonNull View widget);
    }

    protected static final Map<String, Paint> sPaintCache = new HashMap<>();

    private final WeakReference<TextView> textViewRef;
    private final float underlineOffset;
    private final Paint linePaint;
    private final int highlightColor;

    private boolean clickable;
    private boolean longClickable;
    private boolean pressed = false;
    private int pressedBgColor = 0;
    @Nullable private Object payload;
    @Nullable private OnSpanClickListener simpleClickListener;
    @Nullable private OnSpanActionListener actionClickListener;
    @Nullable private OnSpanActionListener actionLongClickListener;

    protected InteractiveUnderlineSpan(@Nullable TextView textView,
                                       int highlightColor,
                                       @NonNull Paint linePaint,
                                       float underlineOffset,
                                       boolean defaultClickable,
                                       boolean defaultLongClickable) {
        this.textViewRef = new WeakReference<>(textView);
        this.highlightColor = highlightColor;
        this.linePaint = linePaint;
        this.underlineOffset = underlineOffset;
        this.clickable = defaultClickable;
        this.longClickable = defaultLongClickable;
    }

    @NonNull
    protected static Paint getOrCreateBgPaint(int color) {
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

    public boolean isClickable() {
        return clickable;
    }

    public void setClickable(boolean clickable) {
        this.clickable = clickable;
    }

    public boolean isLongClickable() {
        return longClickable;
    }

    public void setLongClickable(boolean longClickable) {
        this.longClickable = longClickable;
    }

    public boolean isInteractive() {
        return clickable || longClickable;
    }

    public boolean isPressed() {
        return pressed;
    }

    public void setPressed(boolean pressed) {
        this.pressed = pressed;
    }

    public void setPressedBgColor(int color) {
        this.pressedBgColor = color;
    }

    @Nullable
    public Object getPayload() {
        return payload;
    }

    public void setPayload(@Nullable Object payload) {
        this.payload = payload;
    }

    public void setClickListener(@Nullable OnSpanClickListener listener) {
        this.simpleClickListener = listener;
    }

    public void setOnClickActionListener(@Nullable OnSpanActionListener listener) {
        this.actionClickListener = listener;
    }

    public void setOnLongClickActionListener(@Nullable OnSpanActionListener listener) {
        this.actionLongClickListener = listener;
    }

    public void performClick(@NonNull View widget) {
        if (!clickable) return;
        if (actionClickListener != null) {
            actionClickListener.onSpanAction(widget, this);
        } else if (simpleClickListener != null) {
            simpleClickListener.onSpanClick(widget);
        }
    }

    public boolean performLongClick(@NonNull View widget) {
        if (!longClickable) return false;
        if (actionLongClickListener != null) {
            actionLongClickListener.onSpanAction(widget, this);
            return true;
        }
        return false;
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

        if (pressed && isInteractive()) {
            int bgColor = (pressedBgColor != 0)
                    ? pressedBgColor
                    : ColorUtils.setAlphaComponent(highlightColor, 0x2E);
            Paint bgPaint = getOrCreateBgPaint(bgColor);
            float topY = baseline + fm.ascent - 1.0f * density;
            float botY = baseline + fm.descent + underlineOffset + linePaint.getStrokeWidth();
            RectF bgRect = new RectF(x1 - 2.5f * density, topY, x2 + 2.5f * density, botY);
            canvas.drawRoundRect(bgRect, 3.0f * density, 3.0f * density, bgPaint);
        }

        float y = baseline + fm.descent + underlineOffset;
        canvas.drawLine(x1, y, x2, y, linePaint);
    }
}
