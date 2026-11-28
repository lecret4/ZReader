package io.github.lecret4.zreader.shelf.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

/**
 * 极简实线阅读进度条 (ShelfProgressLineView)
 * 单 View 纯 Canvas 极速绘制：
 * 1. 彻底避免 weightSum=100 与嵌套 LinearLayout 带来的多次测量 (Multi-measure pass)；
 * 2. 避免在 onBindViewHolder 中调用 setLayoutParams 导致的布局抖动 (RequestLayout)；
 * 3. 进度为 0% 时自动 GONE，进度 > 0% 时依比例绘制圆角实线，零对象分配。
 */
public class ShelfProgressLineView extends View {

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF lineRect = new RectF();

    private int progressPercent = 0;
    private int lineColor = 0xFF8C5D3D;

    public ShelfProgressLineView(Context context) {
        super(context);
        init();
    }

    public ShelfProgressLineView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ShelfProgressLineView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        linePaint.setStyle(Paint.Style.FILL);
        linePaint.setColor(lineColor);
    }

    /**
     * 设置阅读百分比 (0~100)
     * 保持视图占位 (layout_weight=1) 将右侧书架标签推至最右边缘；
     * 当 percent <= 0 时内部不绘制任何像素 (完全隐形)；当 percent > 0 时依比例绘制实线。
     * 全程仅调用 invalidate() 重绘，杜绝任何 GONE/VISIBLE 切换带来的 requestLayout 布局颠簸。
     */
    public void setProgress(int percent) {
        int target = Math.max(0, Math.min(100, percent));
        if (this.progressPercent != target) {
            this.progressPercent = target;
            invalidate();
        }
    }

    /**
     * 设置进度条主题高亮强调色
     */
    public void setLineColor(@ColorInt int color) {
        if (this.lineColor != color) {
            this.lineColor = color;
            linePaint.setColor(color);
            invalidate();
        }
    }

    public int getProgressPercent() {
        return progressPercent;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultHeight = (int) (2.5f * getResources().getDisplayMetrics().density + 0.5f);
        int h = resolveSize(defaultHeight, heightMeasureSpec);
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (progressPercent <= 0) return;

        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) return;

        float progressWidth = width * (progressPercent / 100f);
        if (progressWidth <= 0) return;

        float radius = height / 2f;
        lineRect.set(0, 0, progressWidth, height);
        canvas.drawRoundRect(lineRect, radius, radius, linePaint);
    }
}
