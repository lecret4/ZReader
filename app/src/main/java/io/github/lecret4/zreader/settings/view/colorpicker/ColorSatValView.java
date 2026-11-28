package io.github.lecret4.zreader.settings.view.colorpicker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * 2D 饱和度与明度双向坐标渐变调色板
 * 横轴为饱和度 (0% 纯白 ~ 100% 纯色相)，纵轴为明度 (100% 亮 ~ 0% 纯黑)
 */
public class ColorSatValView extends View {

    public interface OnSatValChangeListener {
        void onSatValChanged(float saturation, float value);
    }

    private Paint paint;
    private Paint reticlePaintOuter;
    private Paint reticlePaintInner;
    private RectF rect = new RectF();
    private float cornerRadius = 0;

    private float hue = 0f;  // 0..360
    private float sat = 1f;  // 0..1
    private float val = 1f;  // 0..1

    private Shader valShader;
    private OnSatValChangeListener listener;

    public ColorSatValView(Context context) {
        super(context);
        init();
    }

    public ColorSatValView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ColorSatValView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        reticlePaintOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        reticlePaintOuter.setStyle(Paint.Style.STROKE);
        reticlePaintOuter.setStrokeWidth(dpToPx(3f));
        reticlePaintOuter.setColor(Color.WHITE);

        reticlePaintInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        reticlePaintInner.setStyle(Paint.Style.STROKE);
        reticlePaintInner.setStrokeWidth(dpToPx(1.5f));
        reticlePaintInner.setColor(0xCC000000);

        cornerRadius = dpToPx(12f);
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    public void setHue(float hue) {
        this.hue = Math.max(0f, Math.min(360f, hue));
        invalidate();
    }

    public void setSatVal(float sat, float val) {
        this.sat = Math.max(0f, Math.min(1f, sat));
        this.val = Math.max(0f, Math.min(1f, val));
        invalidate();
    }

    public float getSaturation() {
        return sat;
    }

    public float getValue() {
        return val;
    }

    public void setOnSatValChangeListener(OnSatValChangeListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rect.set(0, 0, w, h);
        valShader = new LinearGradient(0, 0, 0, h, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        int rgb = Color.HSVToColor(new float[]{hue, 1f, 1f});
        Shader satShader = new LinearGradient(0, 0, w, 0, 0xFFFFFFFF, rgb, Shader.TileMode.CLAMP);

        if (valShader == null) {
            valShader = new LinearGradient(0, 0, 0, h, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
        }
        ComposeShader composeShader = new ComposeShader(satShader, valShader, PorterDuff.Mode.DARKEN);

        paint.setShader(composeShader);
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint);
        paint.setShader(null);

        float x = sat * w;
        float y = (1f - val) * h;
        float outerRadius = dpToPx(9f);
        float innerRadius = dpToPx(7.5f);

        canvas.drawCircle(x, y, outerRadius, reticlePaintOuter);
        canvas.drawCircle(x, y, innerRadius, reticlePaintInner);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromTouch(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                updateFromTouch(event.getX(), event.getY());
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouch(float x, float y) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        sat = Math.max(0f, Math.min(1f, x / w));
        val = Math.max(0f, Math.min(1f, 1f - (y / h)));

        if (listener != null) {
            listener.onSatValChanged(sat, val);
        }
        invalidate();
    }
}
