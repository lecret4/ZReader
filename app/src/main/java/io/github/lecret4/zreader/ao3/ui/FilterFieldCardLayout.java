package io.github.lecret4.zreader.ao3.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 编辑模式下的筛选条件容器：
 * 1. 非编辑模式完全透传触控，零干扰；
 * 2. 编辑模式下仅拦截长按手势（弹出操作浮窗与拖拽排序），短按点击与动效完全交由子控件独立处理，互不冲突。
 */
public class FilterFieldCardLayout extends LinearLayout {

    public interface OnEditGestureListener {
        void onLongPressMenuRequested(@NonNull FilterFieldCardLayout card);
        void onDragRequested(@NonNull FilterFieldCardLayout card);
    }

    private final int touchSlop;
    private final int longPressTimeout;

    private boolean editMode = false;
    @Nullable
    private OnEditGestureListener gestureListener;

    private boolean isDown = false;
    private boolean isLongPressed = false;
    private boolean isDragging = false;
    private float downRawX = 0f;
    private float downRawY = 0f;

    private final Runnable longPressRunnable = () -> {
        if (!editMode || !isDown || gestureListener == null) {
            return;
        }
        isLongPressed = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(true);
        }
        gestureListener.onLongPressMenuRequested(this);
    };

    public FilterFieldCardLayout(@NonNull Context context) {
        this(context, null);
    }

    public FilterFieldCardLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public FilterFieldCardLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(VERTICAL);
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.longPressTimeout = ViewConfiguration.getLongPressTimeout();
    }

    public void setEditMode(boolean editMode) {
        if (this.editMode != editMode) {
            cancelPendingGestures();
            this.editMode = editMode;
        }
    }

    public void setOnEditGestureListener(@Nullable OnEditGestureListener listener) {
        this.gestureListener = listener;
    }

    public void cancelPendingGestures() {
        removeCallbacks(longPressRunnable);
        isDown = false;
        isLongPressed = false;
        isDragging = false;
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(false);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!editMode || gestureListener == null) {
            return false;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(longPressRunnable);
                isDown = true;
                isLongPressed = false;
                isDragging = false;
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                postDelayed(longPressRunnable, longPressTimeout);
                return false;

            case MotionEvent.ACTION_MOVE:
                if (isLongPressed) {
                    return true;
                }
                if (isDown) {
                    float dx = Math.abs(ev.getRawX() - downRawX);
                    float dy = Math.abs(ev.getRawY() - downRawY);
                    if (dx > touchSlop || dy > touchSlop) {
                        isDown = false;
                        removeCallbacks(longPressRunnable);
                    }
                }
                return false;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPressRunnable);
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                isDown = false;
                if (isLongPressed) {
                    isLongPressed = false;
                    isDragging = false;
                    return true;
                }
                return false;

            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!editMode || gestureListener == null) {
            return super.onTouchEvent(ev);
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(ev.getRawX() - downRawX);
                float dy = Math.abs(ev.getRawY() - downRawY);
                if (!isLongPressed) {
                    if (!isDown) {
                        return false;
                    }
                    if (dx > touchSlop || dy > touchSlop) {
                        isDown = false;
                        removeCallbacks(longPressRunnable);
                        return false;
                    }
                    return true;
                }
                if (!isDragging && (dx > touchSlop || dy > touchSlop)) {
                    isDragging = true;
                    isDown = false;
                    ViewParent parent = getParent();
                    if (parent != null) {
                        parent.requestDisallowInterceptTouchEvent(false);
                    }
                    gestureListener.onDragRequested(this);
                    return false;
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPressRunnable);
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                isDown = false;
                isLongPressed = false;
                isDragging = false;
                return true;

            default:
                return super.onTouchEvent(ev);
        }
    }
}
