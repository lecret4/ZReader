package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * AO3 统一转圈微图标组件 (Ao3Spinner)
 * 将所有转圈相关的绘制、Span 居中、独立视图及装配逻辑完整内聚于本类中。
 * 遵循与 Ao3TagsNode 100% 像素级一致的高精度双层圆弧轨迹（25% 弱底环 + 92% 旋转扇弧）。
 */
public final class Ao3Spinner {

    private Ao3Spinner() {}

    /**
     * 1. 旋转微图标 Drawable (可用于内联 Span 或独立 View)
     */
    public static class Drawable extends android.graphics.drawable.Drawable {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();
        private final int sizePx;
        private float currentAngle = 0f;

        public Drawable(int color, int sizePx) {
            this.sizePx = sizePx;
            float strokeWidth = Math.max(1.8f, sizePx * (2.2f / 16f));

            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setColor(color);
            trackPaint.setAlpha((int) (255 * 0.25f));
            trackPaint.setStrokeWidth(strokeWidth);

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setColor(color);
            arcPaint.setAlpha((int) (255 * 0.92f));
            arcPaint.setStrokeWidth(strokeWidth);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);

            setBounds(0, 0, sizePx, sizePx);
        }

        public void setRotationAngle(float angle) {
            this.currentAngle = angle;
            invalidateSelf();
        }

        public float getRotationAngle() {
            return currentAngle;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float stroke = trackPaint.getStrokeWidth();
            float halfStroke = stroke / 2f;
            arcRect.set(bounds.left + halfStroke, bounds.top + halfStroke,
                    bounds.right - halfStroke, bounds.bottom - halfStroke);

            // 1. 底层微弱圆环
            canvas.drawOval(arcRect, trackPaint);

            // 2. 顶层旋转圆弧 (90度扇弧)
            canvas.save();
            canvas.rotate(currentAngle, bounds.centerX(), bounds.centerY());
            canvas.drawArc(arcRect, -90f, 90f, false, arcPaint);
            canvas.restore();
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void setAlpha(int alpha) {
            trackPaint.setAlpha((int) (alpha * 0.25f));
            arcPaint.setAlpha((int) (alpha * 0.92f));
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            trackPaint.setColorFilter(colorFilter);
            arcPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * 2. 内联转圈微字符 Span (采用原生居中算法，消除垂直下坠感)
     */
    public static class Span extends ReplacementSpan {
        private final Drawable drawable;
        private final int leftMargin;
        private final int rightMargin;
        private final int totalWidth;

        public Span(Drawable drawable, int leftMargin, int rightMargin) {
            this.drawable = drawable;
            this.leftMargin = leftMargin;
            this.rightMargin = rightMargin;
            this.totalWidth = leftMargin + drawable.getIntrinsicWidth() + rightMargin;
        }

        public Drawable getDrawable() {
            return drawable;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
            return totalWidth;
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            Paint.FontMetrics fm = paint.getFontMetrics();
            float textCenterY = y + (fm.ascent + fm.descent) / 2f;
            float drawableTop = textCenterY - drawable.getIntrinsicHeight() / 2f;

            canvas.save();
            canvas.translate(x + leftMargin, drawableTop);
            drawable.draw(canvas);
            canvas.restore();
        }
    }

    /**
     * 便捷方法：向 SpannableStringBuilder 行末内联追加转圈微图标（防孤立折行）并向 ViewHolder 注册
     *
     * @param ssb         目标 SpannableStringBuilder
     * @param holder      当前持有该视图的 Ao3ViewHolder
     * @param targetView  承载文字的 TextView
     * @param color       转圈主题色
     * @param sizePx      转圈像素尺寸
     * @param leftMargin  转圈左侧留白
     * @param rightMargin 转圈右侧留白
     * @return 构建的 Drawable 实例
     */
    public static Drawable appendInline(@NonNull SpannableStringBuilder ssb,
                                        @NonNull Ao3ViewHolder holder,
                                        @NonNull TextView targetView,
                                        int color,
                                        int sizePx,
                                        int leftMargin,
                                        int rightMargin) {
        ssb.append("\u2060"); // 零宽不换行连接符 (Word Joiner)，彻底杜绝转圈孤立折行到行首
        int spinnerStart = ssb.length();
        ssb.append("\uFFFC"); // 嵌入转圈 Inline 占位符
        int spinnerEnd = ssb.length();

        Drawable spinnerDrawable = new Drawable(color, sizePx);
        spinnerDrawable.setCallback(new android.graphics.drawable.Drawable.Callback() {
            @Override
            public void invalidateDrawable(@NonNull android.graphics.drawable.Drawable who) {
                targetView.invalidate();
            }

            @Override
            public void scheduleDrawable(@NonNull android.graphics.drawable.Drawable who, @NonNull Runnable what, long when) {
                targetView.postDelayed(what, when);
            }

            @Override
            public void unscheduleDrawable(@NonNull android.graphics.drawable.Drawable who, @NonNull Runnable what) {
                targetView.removeCallbacks(what);
            }
        });

        holder.registerSpinner(spinnerDrawable, targetView);
        ssb.setSpan(new Span(spinnerDrawable, leftMargin, rightMargin), spinnerStart, spinnerEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return spinnerDrawable;
    }

    /**
     * 便捷方法：创建预先绑好 Drawable 的转圈 View
     */
    public static Ao3SpinnerView createView(@NonNull Context context, int color, int sizePx) {
        return new Ao3SpinnerView(context, color, sizePx);
    }
}
