package io.github.lecret4.zreader.settings.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 上下分屏拖动把手分割线 (SplitterHandleView)
 * 物理高度 28dp (提供宽松易触控热区)，视觉中央绘制 1dp 分割线与 36dp 椭圆药丸指示把手。
 * 支持按下高亮、微触感反馈及全量主题自适应。
 */
public class SplitterHandleView extends View {

    public interface OnSplitterDragListener {
        void onDragStart();
        void onDrag(float dy);
        void onDragEnd();
    }

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF handleRect = new RectF();

    private int dividerColor = Color.parseColor("#E5E7EB");
    private int handleColor = Color.parseColor("#9CA3AF");
    private int accentColor = Color.parseColor("#2563EB");

    private float lastRawY = 0f;
    private boolean isDragging = false;
    private OnSplitterDragListener dragListener;

    public SplitterHandleView(Context context) {
        super(context);
        init();
    }

    public SplitterHandleView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SplitterHandleView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setClickable(true);
        setFocusable(true);
        setHapticFeedbackEnabled(false);

        ThemePalette palette = ThemeManager.getInstance(getContext()).getAppPalette();
        if (palette != null) {
            applyTheme(palette);
        }
    }

    public void setOnSplitterDragListener(OnSplitterDragListener listener) {
        this.dragListener = listener;
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.dividerColor = palette.divider;
        this.handleColor = palette.isDark ? Color.parseColor("#64748B") : Color.parseColor("#9CA3AF");
        this.accentColor = palette.accent;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                isDragging = true;
                lastRawY = event.getRawY();
                setPressed(true);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragListener != null) {
                    dragListener.onDragStart();
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (isDragging) {
                    float currentRawY = event.getRawY();
                    float dy = currentRawY - lastRawY;
                    lastRawY = currentRawY;
                    if (dragListener != null) {
                        dragListener.onDrag(dy);
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (isDragging) {
                    isDragging = false;
                    setPressed(false);
                    if (dragListener != null) {
                        dragListener.onDragEnd();
                    }
                    invalidate();
                }
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        int w = getWidth();
        int h = getHeight();
        float centerY = h / 2.0f;

        // 1. 细贯穿分割线
        linePaint.setColor(dividerColor);
        linePaint.setStrokeWidth(1.0f * density);
        canvas.drawLine(0, centerY, w, centerY, linePaint);

        // 2. 居中椭圆药丸指示把手
        float pillWidth = 36.0f * density;
        float pillHeight = 4.0f * density;
        float pillRadius = pillHeight / 2.0f;

        float pillLeft = (w - pillWidth) / 2.0f;
        float pillTop = centerY - (pillHeight / 2.0f);
        handleRect.set(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight);

        handlePaint.setColor(isPressed() ? accentColor : handleColor);
        canvas.drawRoundRect(handleRect, pillRadius, pillRadius, handlePaint);
    }
}
