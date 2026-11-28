package io.github.lecret4.zreader.settings.view.colorpicker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * 1D 全彩渐变色带选择器 (赤橙黄绿青蓝紫全色谱)
 */
public class ColorHueBarView extends View {

    public interface OnHueChangeListener {
        void onHueChanged(float hue);
    }

    private Paint paint;
    private Paint thumbPaintFill;
    private Paint thumbPaintOuter;
    private Paint thumbPaintInner;
    private RectF rect = new RectF();
    private float cornerRadius = 0;

    private float hue = 0f; // 0..360
    private Shader hueShader;
    private OnHueChangeListener listener;

    private static final int[] RAINBOW_COLORS = new int[]{
            0xFFFF0000, // Red
            0xFFFFFF00, // Yellow
            0xFF00FF00, // Green
            0xFF00FFFF, // Cyan
            0xFF0000FF, // Blue
            0xFFFF00FF, // Magenta
            0xFFFF0000  // Red
    };

    public ColorHueBarView(Context context) {
        super(context);
        init();
    }

    public ColorHueBarView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ColorHueBarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        thumbPaintFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumbPaintFill.setStyle(Paint.Style.FILL);

        thumbPaintOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumbPaintOuter.setStyle(Paint.Style.STROKE);
        thumbPaintOuter.setStrokeWidth(dpToPx(2.5f));
        thumbPaintOuter.setColor(Color.WHITE);

        thumbPaintInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumbPaintInner.setStyle(Paint.Style.STROKE);
        thumbPaintInner.setStrokeWidth(dpToPx(1f));
        thumbPaintInner.setColor(0x88000000);

        cornerRadius = dpToPx(8f);
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    public void setHue(float hue) {
        this.hue = Math.max(0f, Math.min(360f, hue));
        invalidate();
    }

    public float getHue() {
        return hue;
    }

    public void setOnHueChangeListener(OnHueChangeListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rect.set(0, 0, w, h);
        hueShader = new LinearGradient(0, 0, w, 0, RAINBOW_COLORS, null, Shader.TileMode.CLAMP);
        paint.setShader(hueShader);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 1. 绘制全彩渐变底色
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint);

        // 2. 绘制色相定位滑块
        float thumbX = (hue / 360f) * w;
        thumbX = Math.max(dpToPx(8f), Math.min(w - dpToPx(8f), thumbX));
        float centerY = h / 2f;
        float radius = h / 2f + dpToPx(1f);

        int currentHueColor = Color.HSVToColor(new float[]{hue, 1f, 1f});
        thumbPaintFill.setColor(currentHueColor);

        canvas.drawCircle(thumbX, centerY, radius, thumbPaintFill);
        canvas.drawCircle(thumbX, centerY, radius, thumbPaintOuter);
        canvas.drawCircle(thumbX, centerY, radius - dpToPx(1f), thumbPaintInner);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromTouch(event.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                updateFromTouch(event.getX());
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouch(float x) {
        float w = getWidth();
        if (w <= 0) return;

        hue = Math.max(0f, Math.min(360f, (x / w) * 360f));
        if (listener != null) {
            listener.onHueChanged(hue);
        }
        invalidate();
    }
}
