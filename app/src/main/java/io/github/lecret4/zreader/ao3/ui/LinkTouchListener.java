package io.github.lecret4.zreader.ao3.ui;

import android.text.Layout;
import android.text.Spanned;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 文本内超链接专属触摸交互监听器 (LinkTouchListener)
 * 职责：
 * 1. 精准判定点击是否落在 SolidUnderlineSpan 字符范围内；
 * 2. 模拟浏览器网页超链接触摸反馈（按下呈现局部高亮微底色，移出或滑动取消，抬手触发跳转）；
 * 3. 严格隔离非链接文本区域（点击其他空白或前缀文本返回 false，不抢占父级容器滑动与手势）。
 */
public class LinkTouchListener implements View.OnTouchListener {

    private static final LinkTouchListener sInstance = new LinkTouchListener();

    public static LinkTouchListener getInstance() {
        return sInstance;
    }

    private SolidUnderlineSpan pressedSpan = null;
    private float downX;
    private float downY;
    private int touchSlop = -1;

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
                downX = event.getX();
                downY = event.getY();
                pressedSpan = findSpanAtPoint(tv, spanned, downX, downY);
                if (pressedSpan != null && pressedSpan.isClickable()) {
                    pressedSpan.setPressed(true);
                    tv.invalidate();
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pressedSpan != null) {
                    float dx = Math.abs(event.getX() - downX);
                    float dy = Math.abs(event.getY() - downY);
                    if (dx > touchSlop || dy > touchSlop) {
                        pressedSpan.setPressed(false);
                        pressedSpan = null;
                        tv.invalidate();
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                if (pressedSpan != null) {
                    SolidUnderlineSpan span = pressedSpan;
                    pressedSpan.setPressed(false);
                    pressedSpan = null;
                    tv.invalidate();

                    // 检查松手点是否仍在链接有效区域内
                    SolidUnderlineSpan upSpan = findSpanAtPoint(tv, spanned, event.getX(), event.getY());
                    if (upSpan == span && span.isClickable()) {
                        span.performClick(tv);
                        return true;
                    }
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                if (pressedSpan != null) {
                    pressedSpan.setPressed(false);
                    pressedSpan = null;
                    tv.invalidate();
                }
                break;
            }
        }
        return pressedSpan != null;
    }

    @Nullable
    private SolidUnderlineSpan findSpanAtPoint(TextView tv, Spanned spanned, float x, float y) {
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
        if (xInt < lineLeft || xInt > lineRight) {
            return null;
        }

        int off = layout.getOffsetForHorizontal(line, xInt);
        SolidUnderlineSpan[] spans = spanned.getSpans(off, off, SolidUnderlineSpan.class);
        if (spans != null && spans.length > 0) {
            float density = tv.getResources().getDisplayMetrics().density;
            for (SolidUnderlineSpan span : spans) {
                int start = spanned.getSpanStart(span);
                int end = spanned.getSpanEnd(span);
                if (off >= start && off <= end) {
                    int lineStart = Math.max(layout.getLineStart(line), start);
                    int lineEnd = Math.min(layout.getLineEnd(line), end);
                    float startX = layout.getPrimaryHorizontal(lineStart);
                    float endX;
                    if (lineEnd < layout.getLineEnd(line)) {
                        endX = layout.getPrimaryHorizontal(lineEnd);
                    } else {
                        endX = lineRight;
                    }
                    float minX = Math.min(startX, endX);
                    float maxX = Math.max(startX, endX);
                    if (xInt >= minX - 4 * density && xInt <= maxX + 4 * density) {
                        return span;
                    }
                }
            }
        }
        return null;
    }
}
