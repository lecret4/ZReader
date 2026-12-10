package io.github.lecret4.zreader.ao3.ui;

import android.text.Layout;
import android.text.Spanned;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/**
 * 文本内可交互 Span 专属触摸监听器 (LinkTouchListener)
 * 职责：
 * 1. 精准判定触摸点是否落在 {@link InteractiveUnderlineSpan} 字符矩形内；
 * 2. 呈现局部圆角微底色按压反馈，支持点击与长按，移出或滚动取消；
 * 3. 非可交互区域或未开启点击/长按事件时返回 false，不抢占父容器滚动或外层手势。
 */
public class LinkTouchListener implements View.OnTouchListener {

    private static final LinkTouchListener sInstance = new LinkTouchListener();

    public static LinkTouchListener getInstance() {
        return sInstance;
    }

    @Nullable private WeakReference<TextView> pressedViewRef;
    @Nullable private InteractiveUnderlineSpan pressedSpan;
    private float downX;
    private float downY;
    private int touchSlop = -1;
    private boolean longPressTriggered = false;

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            TextView tv = pressedViewRef != null ? pressedViewRef.get() : null;
            InteractiveUnderlineSpan span = pressedSpan;
            if (tv == null || span == null || !tv.isAttachedToWindow()) {
                clearPressedState();
                return;
            }
            if (span.isLongClickable()) {
                longPressTriggered = true;
                tv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                span.performLongClick(tv);
            }
            clearPressedState();
        }
    };

    private void clearPressedState() {
        TextView prevView = pressedViewRef != null ? pressedViewRef.get() : null;
        if (prevView != null) {
            prevView.removeCallbacks(longPressRunnable);
        }
        if (pressedSpan != null) {
            pressedSpan.setPressed(false);
            pressedSpan = null;
        }
        pressedViewRef = null;
        if (prevView != null) {
            prevView.invalidate();
        }
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!(v instanceof TextView)) return false;
        TextView tv = (TextView) v;
        CharSequence text = tv.getText();
        if (!(text instanceof Spanned)) return false;
        Spanned spanned = (Spanned) text;

        if (touchSlop < 0) {
            touchSlop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        }

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                clearPressedState();
                longPressTriggered = false;
                downX = event.getX();
                downY = event.getY();
                InteractiveUnderlineSpan hit = findSpanAtPoint(tv, spanned, downX, downY);
                if (hit != null && hit.isInteractive()) {
                    pressedSpan = hit;
                    pressedViewRef = new WeakReference<>(tv);
                    hit.setPressed(true);
                    tv.invalidate();
                    if (hit.isLongClickable()) {
                        tv.postDelayed(longPressRunnable,
                                io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter.getCardLongPressTimeoutMs());
                    }
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pressedSpan != null) {
                    float dx = Math.abs(event.getX() - downX);
                    float dy = Math.abs(event.getY() - downY);
                    if (dx > touchSlop || dy > touchSlop) {
                        clearPressedState();
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                InteractiveUnderlineSpan span = pressedSpan;
                boolean wasLongPressed = longPressTriggered;
                longPressTriggered = false;
                clearPressedState();
                if (!wasLongPressed && span != null && span.isClickable()) {
                    InteractiveUnderlineSpan upSpan = findSpanAtPoint(tv, spanned, event.getX(), event.getY());
                    if (upSpan == span) {
                        span.performClick(tv);
                    }
                }
                return span != null || wasLongPressed;
            }
            case MotionEvent.ACTION_CANCEL: {
                longPressTriggered = false;
                clearPressedState();
                return false;
            }
        }
        return pressedSpan != null;
    }

    @Nullable
    private InteractiveUnderlineSpan findSpanAtPoint(@NonNull TextView tv, @NonNull Spanned spanned, float x, float y) {
        int xInt = (int) x - tv.getTotalPaddingLeft() + tv.getScrollX();
        int yInt = (int) y - tv.getTotalPaddingTop() + tv.getScrollY();

        Layout layout = tv.getLayout();
        if (layout == null) return null;

        int line = layout.getLineForVertical(yInt);
        if (yInt < layout.getLineTop(line) || yInt > layout.getLineBottom(line)) {
            return null;
        }

        float lineLeft = layout.getLineLeft(line);
        float lineRight = layout.getLineRight(line);
        float density = tv.getResources().getDisplayMetrics().density;
        float edgeTolerance = 2.0f * density;
        if (xInt < lineLeft - edgeTolerance || xInt > lineRight + edgeTolerance) {
            return null;
        }

        int off = layout.getOffsetForHorizontal(line, xInt);
        int queryStart = Math.max(0, off - 1);
        int queryEnd = Math.min(spanned.length(), off + 1);
        InteractiveUnderlineSpan[] spans = spanned.getSpans(queryStart, queryEnd, InteractiveUnderlineSpan.class);
        if (spans == null || spans.length == 0) {
            return null;
        }

        InteractiveUnderlineSpan fuzzyMatch = null;
        for (InteractiveUnderlineSpan span : spans) {
            if (!span.isInteractive()) continue;
            int start = spanned.getSpanStart(span);
            int end = spanned.getSpanEnd(span);
            int lineStart = Math.max(layout.getLineStart(line), start);
            int lineEnd = Math.min(layout.getLineEnd(line), end);
            while (lineEnd > lineStart && Character.isWhitespace(spanned.charAt(lineEnd - 1))) {
                lineEnd--;
            }
            if (lineStart >= lineEnd) continue;

            float startX = layout.getPrimaryHorizontal(lineStart);
            float endX = (lineEnd < layout.getLineEnd(line))
                    ? layout.getPrimaryHorizontal(lineEnd)
                    : lineRight;
            float minX = Math.min(startX, endX);
            float maxX = Math.max(startX, endX);

            if (xInt >= minX && xInt <= maxX) {
                return span;
            }
            if (fuzzyMatch == null && xInt >= minX - edgeTolerance && xInt <= maxX + edgeTolerance) {
                fuzzyMatch = span;
            }
        }
        return fuzzyMatch;
    }
}
