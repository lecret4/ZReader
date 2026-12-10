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

import io.github.lecret4.zreader.util.TranslationUtils;

import java.lang.ref.WeakReference;

/**
 * 作品简介专属无视觉反馈触摸监听器 (SummaryTouchListener)
 * 职责：
 * 1. 不绘制任何按压高亮或水波纹，满足 PART_SUMMARY 无触摸视觉效果要求；
 * 2. 支持单击与长按手势识别，并在触发时基于 TextView Layout 解析被点中的段落索引。
 */
public class SummaryTouchListener implements View.OnTouchListener {

    public interface OnSummaryActionListener {
        void onSummaryAction(boolean isLongPress, int paragraphIndex);
    }

    private final boolean hasClick;
    private final boolean hasLongPress;
    private final OnSummaryActionListener listener;

    @Nullable private WeakReference<TextView> activeViewRef;
    private float downX;
    private float downY;
    private int touchSlop = -1;
    private boolean longPressTriggered = false;
    private boolean tracking = false;

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            TextView tv = activeViewRef != null ? activeViewRef.get() : null;
            if (!tracking || tv == null || !tv.isAttachedToWindow()) {
                tracking = false;
                return;
            }
            if (hasLongPress) {
                longPressTriggered = true;
                tracking = false;
                tv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                int paraIndex = resolveParagraphIndex(tv, downX, downY);
                listener.onSummaryAction(true, paraIndex);
            }
        }
    };

    public SummaryTouchListener(boolean hasClick,
                                boolean hasLongPress,
                                @NonNull OnSummaryActionListener listener) {
        this.hasClick = hasClick;
        this.hasLongPress = hasLongPress;
        this.listener = listener;
    }

    private void cancelLongPress(@Nullable TextView tv) {
        if (tv != null) {
            tv.removeCallbacks(longPressRunnable);
        }
        tracking = false;
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!(v instanceof TextView) || (!hasClick && !hasLongPress)) {
            return false;
        }
        TextView tv = (TextView) v;
        if (touchSlop < 0) {
            touchSlop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        }

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                cancelLongPress(tv);
                longPressTriggered = false;
                downX = event.getX();
                downY = event.getY();
                activeViewRef = new WeakReference<>(tv);
                tracking = true;
                if (hasLongPress) {
                    tv.postDelayed(longPressRunnable,
                            io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter.getCardLongPressTimeoutMs());
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (tracking) {
                    float dx = Math.abs(event.getX() - downX);
                    float dy = Math.abs(event.getY() - downY);
                    if (dx > touchSlop || dy > touchSlop) {
                        cancelLongPress(tv);
                        return false;
                    }
                }
                return tracking;
            }
            case MotionEvent.ACTION_UP: {
                boolean wasTracking = tracking;
                boolean wasLongPressed = longPressTriggered;
                cancelLongPress(tv);
                longPressTriggered = false;
                if (wasTracking && !wasLongPressed && hasClick) {
                    int paraIndex = resolveParagraphIndex(tv, event.getX(), event.getY());
                    listener.onSummaryAction(false, paraIndex);
                }
                return wasTracking || wasLongPressed;
            }
            case MotionEvent.ACTION_CANCEL: {
                longPressTriggered = false;
                cancelLongPress(tv);
                return false;
            }
        }
        return tracking;
    }

    public static int resolveParagraphIndex(@NonNull TextView tv, float x, float y) {
        CharSequence text = tv.getText();
        if (!(text instanceof Spanned)) return 0;
        Spanned spanned = (Spanned) text;
        Layout layout = tv.getLayout();
        if (layout == null) return 0;

        int yInt = Math.max(0, (int) y - tv.getTotalPaddingTop() + tv.getScrollY());
        int xInt = Math.max(0, (int) x - tv.getTotalPaddingLeft() + tv.getScrollX());
        int line = layout.getLineForVertical(yInt);
        int off = layout.getOffsetForHorizontal(line, xInt);

        int qStart = Math.max(0, off - 1);
        int qEnd = Math.min(spanned.length(), off + 1);
        TranslationUtils.SummaryParagraphSpan[] spans =
                spanned.getSpans(qStart, qEnd, TranslationUtils.SummaryParagraphSpan.class);
        if (spans != null && spans.length > 0) {
            return spans[0].paragraphIndex;
        }

        int lineStart = layout.getLineStart(line);
        int lineEnd = layout.getLineEnd(line);
        spans = spanned.getSpans(lineStart, lineEnd, TranslationUtils.SummaryParagraphSpan.class);
        if (spans != null && spans.length > 0) {
            return spans[0].paragraphIndex;
        }
        return 0;
    }
}
