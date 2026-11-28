package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * AO3 独立转圈视图 (Ao3SpinnerView)
 * 可在 XML 布局中通过 <io.github.lecret4.zreader.reader.ao3.node.Ao3SpinnerView> 引用，
 * 也可在代码中动态创建。
 */
public class Ao3SpinnerView extends View {
    private Ao3Spinner.Drawable spinnerDrawable;
    private boolean isSpinning = false;
    private long lastFrameTimeNanos = 0;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!isSpinning || spinnerDrawable == null) return;
            if (lastFrameTimeNanos > 0) {
                float dt = (frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f;
                float newAngle = (spinnerDrawable.getRotationAngle() + dt * 360f) % 360f;
                spinnerDrawable.setRotationAngle(newAngle);
            }
            lastFrameTimeNanos = frameTimeNanos;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public Ao3SpinnerView(Context context) {
        super(context);
    }

    public Ao3SpinnerView(Context context, int color, int sizePx) {
        super(context);
        setSpinnerDrawable(new Ao3Spinner.Drawable(color, sizePx));
    }

    public Ao3SpinnerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public Ao3SpinnerView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void start() {
        if (isSpinning) return;
        isSpinning = true;
        lastFrameTimeNanos = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    public void stop() {
        isSpinning = false;
        lastFrameTimeNanos = 0;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE && spinnerDrawable != null) {
            start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow() && spinnerDrawable != null) {
            start();
        } else {
            stop();
        }
    }

    public void setSpinnerDrawable(Ao3Spinner.Drawable drawable) {
        this.spinnerDrawable = drawable;
        if (drawable != null) {
            drawable.setCallback(new android.graphics.drawable.Drawable.Callback() {
                @Override
                public void invalidateDrawable(@NonNull android.graphics.drawable.Drawable who) {
                    invalidate();
                }

                @Override
                public void scheduleDrawable(@NonNull android.graphics.drawable.Drawable who, @NonNull Runnable what, long when) {
                    postDelayed(what, when);
                }

                @Override
                public void unscheduleDrawable(@NonNull android.graphics.drawable.Drawable who, @NonNull Runnable what) {
                    removeCallbacks(what);
                }
            });
        }
        requestLayout();
        invalidate();
    }

    public Ao3Spinner.Drawable getSpinnerDrawable() {
        return spinnerDrawable;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = spinnerDrawable != null ? spinnerDrawable.getIntrinsicWidth() : 0;
        int h = spinnerDrawable != null ? spinnerDrawable.getIntrinsicHeight() : 0;
        int desiredW = Math.max(w + getPaddingLeft() + getPaddingRight(), getSuggestedMinimumWidth());
        int desiredH = Math.max(h + getPaddingTop() + getPaddingBottom(), getSuggestedMinimumHeight());
        setMeasuredDimension(
                resolveSizeAndState(desiredW, widthMeasureSpec, 0),
                resolveSizeAndState(desiredH, heightMeasureSpec, 0)
        );
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (spinnerDrawable != null) {
            int w = right - left - getPaddingLeft() - getPaddingRight();
            int h = bottom - top - getPaddingTop() - getPaddingBottom();
            int size = Math.min(w, h);
            if (size > 0) {
                spinnerDrawable.setBounds(0, 0, size, size);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (spinnerDrawable != null) {
            int saveCount = canvas.save();
            canvas.translate(getPaddingLeft(), getPaddingTop());
            spinnerDrawable.draw(canvas);
            canvas.restoreToCount(saveCount);
        }
    }
}
