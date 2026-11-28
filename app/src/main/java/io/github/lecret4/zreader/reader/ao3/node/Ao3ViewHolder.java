package io.github.lecret4.zreader.reader.ao3.node;

import android.graphics.Paint;
import android.os.Build;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.Spanned;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.reader.helper.ReaderSelectionActionModeCallback;
import io.github.lecret4.zreader.reader.helper.ReaderSelectionTracker;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AO3 节点视图持有者抽象基类 (Ao3ViewHolder)
 * 供各 Ao3Node 子类的专属 ViewHolder 继承。
 * 集成通用点击穿透与长按文本划词手势绑定工具，以及出版级排版换行策略。
 */
public abstract class Ao3ViewHolder extends RecyclerView.ViewHolder {

    private static long lastTapTime = 0;
    private static final int JUSTIFICATION_MODE_INTER_WORD = 1;

    // =========================================================================
    // 统一转圈微图标调度与生命周期引擎 (Choreographer 480°/s)
    // =========================================================================
    private boolean isSpinning = false;
    private long lastFrameTimeNanos = 0;
    private float currentAngle = 0f;
    private final List<Ao3Spinner.Drawable> activeSpinners = new ArrayList<>();
    private final Set<View> animatedViews = new HashSet<>();

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!isSpinning || activeSpinners.isEmpty()) {
                isSpinning = false;
                return;
            }
            if (lastFrameTimeNanos > 0) {
                long dtNanos = frameTimeNanos - lastFrameTimeNanos;
                float dtSeconds = dtNanos / 1_000_000_000f;
                if (dtSeconds > 0.1f) {
                    dtSeconds = 0.016f;
                }
                currentAngle = (currentAngle + dtSeconds * 480f) % 360f;
            }
            lastFrameTimeNanos = frameTimeNanos;

            for (Ao3Spinner.Drawable spinner : activeSpinners) {
                spinner.setRotationAngle(currentAngle);
            }
            for (View v : animatedViews) {
                if (v != null) {
                    v.invalidate();
                }
            }

            if (isSpinning && !activeSpinners.isEmpty()) {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    public void registerSpinner(Ao3Spinner.Drawable spinner, View targetView) {
        if (spinner != null) {
            activeSpinners.add(spinner);
        }
        if (targetView != null) {
            animatedViews.add(targetView);
            if (targetView instanceof TextView) {
                ((TextView) targetView).setTextIsSelectable(false);
            }
        }
    }

    public boolean hasActiveSpinners() {
        return !activeSpinners.isEmpty();
    }

    public void clearSpinners() {
        stopSpinners();
        activeSpinners.clear();
        animatedViews.clear();
    }

    public void stopSpinners() {
        isSpinning = false;
        lastFrameTimeNanos = 0;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        for (View v : animatedViews) {
            if (v instanceof TextView) {
                ((TextView) v).setTextIsSelectable(true);
            }
        }
    }

    public void startSpinners() {
        if (activeSpinners.isEmpty()) {
            stopSpinners();
            return;
        }
        for (View v : animatedViews) {
            if (v instanceof TextView) {
                ((TextView) v).setTextIsSelectable(false);
            }
        }
        if (isSpinning) {
            return;
        }
        isSpinning = true;
        lastFrameTimeNanos = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    public Ao3ViewHolder(@NonNull View itemView) {
        super(itemView);
    }

    /**
     * 为文本视图应用贪婪折行与两端齐头尾排版策略：
     * 1. breakStrategy = SIMPLE (严格遵循“当前行不够容纳下一个单词才换行”的贪婪换行规则，杜绝 high_quality 算法跨行权衡造成的提前空断折行)；
     * 2. hyphenationFrequency = NONE (关闭断字连字符切分)；
     */
    public static void applyCleanTypography(TextView tv) {
        if (tv == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            tv.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
            tv.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
    }

    /**
     * 带防抖的菜单呼出触发（防止子视图与外层容器重复触发）
     */
    public static void safeOnItemClick(PlainTextRenderEngine.OnChapterActionListener listener) {
        if (listener == null) return;
        long now = System.currentTimeMillis();
        if (now - lastTapTime > 250) {
            lastTapTime = now;
            listener.onItemClick();
        }
    }

    /**
     * 为视图配置安全的手势监听器：
     * 1. 单击（Short Tap，持续时间 < longPressTimeout 且移动距离 <= touchSlop）触发 safeOnItemClick 呼出/隐藏菜单控制栏；
     * 2. 长按（Long Press，持续时间 >= longPressTimeout）绝对不呼出菜单控制栏，保障长按文本划词操作；
     * 3. 若当前文本处于已划选状态 (hasSelection)，点击仅用于取消选区，不呼出菜单控制栏；
     * 4. 禁用双击选中功能：在未选中文本的轻触点击松手时，向 TextView 发送 ACTION_CANCEL 重置内部双击检测器，
     *    使得双击不再触发划词选择，仅长按才允许选取文本；同时保持原生事件链对长按划词与手柄的完整支持。
     */
    public static void setupTapAndSelection(View view, PlainTextRenderEngine.OnChapterActionListener listener) {
        setupTapAndSelection(view, listener, 0);
    }

    public static void setupTapAndSelection(View view, PlainTextRenderEngine.OnChapterActionListener listener, int chapterIndex) {
        if (view == null) return;

        // 保证容器/ItemView 能接收触摸序列，但绝不使用 setOnClickListener（防止长按松手误触发点击）
        view.setClickable(true);

        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            tv.setCustomSelectionActionModeCallback(
                    new ReaderSelectionActionModeCallback(tv, ReaderSelectionTracker.getInstance(), listener, chapterIndex)
            );
        }

        view.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private long downTime;
            private boolean movedOrLongPressed = false;
            private boolean hadSelectionOnDown = false;
            private final int touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
            private final int longPressTimeout = ViewConfiguration.getLongPressTimeout();

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        downTime = System.currentTimeMillis();
                        movedOrLongPressed = false;
                        hadSelectionOnDown = (v instanceof TextView) && ((TextView) v).hasSelection();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx = Math.abs(event.getX() - downX);
                        float dy = Math.abs(event.getY() - downY);
                        if (dx > touchSlop || dy > touchSlop) {
                            movedOrLongPressed = true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        long duration = System.currentTimeMillis() - downTime;
                        float upDx = Math.abs(event.getX() - downX);
                        float upDy = Math.abs(event.getY() - downY);
                        boolean isTap = !movedOrLongPressed && (duration < longPressTimeout) && (upDx <= touchSlop) && (upDy <= touchSlop);

                        boolean hasSelection = (v instanceof TextView) && ((TextView) v).hasSelection();
                        boolean hadOrHasSelection = hadSelectionOnDown || hasSelection;

                        if (isTap) {
                            if (hadOrHasSelection) {
                                // 若当前 TextView 已处于选区状态，轻触同段文本仅取消选中，不呼出菜单控制栏
                                clearTextSelectionAndCancelTouch(v, event);
                                return true;
                            } else {
                                safeOnItemClick(listener);
                                if (v instanceof TextView) {
                                    MotionEvent cancelEvent = MotionEvent.obtain(event);
                                    cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                                    v.onTouchEvent(cancelEvent);
                                    cancelEvent.recycle();
                                    return true;
                                }
                            }
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        movedOrLongPressed = true;
                        break;
                }
                return false;
            }
        });
    }

    /**
     * 为“纯译文替换”模式下的视图配置轻触切原文手势：
     * 点击时平滑切换译文与原文，不呼出控制栏；若无切换行为则回退为默认呼出控制栏。
     */
    public static void setupTapToToggleOriginal(View view, PlainTextRenderEngine.OnChapterActionListener listener, Runnable onToggle) {
        setupTapToToggleOriginalInternal(view, listener, onToggle, false);
    }

    /**
     * 为“纯译文替换”模式下的 TextView 配置严格命中文本字形的轻触切原文手势：
     * 仅当按压与抬起均落在可见字符实际绘制矩形范围内（严格排除行间距、段间距与行尾空白）才触发切换；
     * 命中文本外区域时按常规空白点击处理，绝不误触发切原文。
     */
    public static void setupStrictTextTapToToggleOriginal(TextView tv, PlainTextRenderEngine.OnChapterActionListener listener, Runnable onToggle) {
        setupTapToToggleOriginalInternal(tv, listener, onToggle, true);
    }

    public static boolean isPointInsideRenderedText(@NonNull TextView tv, float touchX, float touchY) {
        Layout layout = tv.getLayout();
        CharSequence text = tv.getText();
        if (layout == null || text == null || text.length() == 0) {
            return false;
        }
        float x = touchX - tv.getTotalPaddingLeft() + tv.getScrollX();
        float y = touchY - tv.getTotalPaddingTop() + tv.getScrollY();
        if (x < 0f || y < 0f || y >= layout.getHeight()) {
            return false;
        }
        int line = layout.getLineForVertical((int) y);
        if (line < 0 || line >= layout.getLineCount()) {
            return false;
        }
        int lineStart = layout.getLineStart(line);
        int lineVisibleEnd = layout.getLineVisibleEnd(line);
        if (lineVisibleEnd <= lineStart) {
            return false;
        }
        // 垂直范围：扩大到包含行间距，但排除段间距 (ParagraphSpacingSpan)
        int effectiveTop = layout.getLineTop(line);
        int effectiveBottom = layout.getLineBottom(line);
        if (text instanceof Spanned) {
            Spanned spanned = (Spanned) text;
            int lineEnd = layout.getLineEnd(line);
            PlainTextRenderEngine.ParagraphSpacingSpan[] spans =
                    spanned.getSpans(lineStart, lineEnd, PlainTextRenderEngine.ParagraphSpacingSpan.class);
            if (spans != null && spans.length > 0) {
                int extra = spans[0].getExtraSpacingPx();
                effectiveBottom = Math.max(effectiveTop, effectiveBottom - extra);
            }
        }
        if (y < effectiveTop || y >= effectiveBottom) {
            return false;
        }
        float lineLeft = layout.getLineLeft(line);
        float lineRight = Math.max(lineLeft, lineLeft + layout.getLineMax(line));
        if (lineRight <= lineLeft) {
            lineRight = layout.getLineRight(line);
        }
        return x >= lineLeft && x <= lineRight;
    }

    private static void setupTapToToggleOriginalInternal(View view,
                                                         PlainTextRenderEngine.OnChapterActionListener listener,
                                                         Runnable onToggle,
                                                         boolean strictTextHitTest) {
        if (view == null) return;
        view.setClickable(true);
        view.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private long downTime;
            private boolean movedOrLongPressed = false;
            private boolean hadSelectionOnDown = false;
            private boolean downInsideText = false;
            private final int touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
            private final int longPressTimeout = ViewConfiguration.getLongPressTimeout();

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        downTime = System.currentTimeMillis();
                        movedOrLongPressed = false;
                        hadSelectionOnDown = (v instanceof TextView) && ((TextView) v).hasSelection();
                        downInsideText = !strictTextHitTest
                                || ((v instanceof TextView) && isPointInsideRenderedText((TextView) v, downX, downY));
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx = Math.abs(event.getX() - downX);
                        float dy = Math.abs(event.getY() - downY);
                        if (dx > touchSlop || dy > touchSlop) {
                            movedOrLongPressed = true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        long duration = System.currentTimeMillis() - downTime;
                        float upDx = Math.abs(event.getX() - downX);
                        float upDy = Math.abs(event.getY() - downY);
                        boolean isTap = !movedOrLongPressed && (duration < longPressTimeout) && (upDx <= touchSlop) && (upDy <= touchSlop);

                        boolean hasSelection = (v instanceof TextView) && ((TextView) v).hasSelection();
                        boolean hadOrHasSelection = hadSelectionOnDown || hasSelection;

                        if (isTap) {
                            if (hadOrHasSelection) {
                                // 若当前 TextView 已处于选区状态，轻触同段文本仅取消选中，不切换原文或呼出控制栏
                                clearTextSelectionAndCancelTouch(v, event);
                                return true;
                            }
                            boolean allowToggle = !strictTextHitTest
                                    || (downInsideText && (v instanceof TextView) && isPointInsideRenderedText((TextView) v, event.getX(), event.getY()));
                            if (allowToggle && onToggle != null) {
                                onToggle.run();
                            } else {
                                safeOnItemClick(listener);
                            }
                            if (v instanceof TextView) {
                                MotionEvent cancelEvent = MotionEvent.obtain(event);
                                cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                                v.onTouchEvent(cancelEvent);
                                cancelEvent.recycle();
                                return true;
                            }
                            return true;
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        movedOrLongPressed = true;
                        break;
                }
                return false;
            }
        });
    }

    private static void clearTextSelectionAndCancelTouch(@NonNull View v, @NonNull MotionEvent upEvent) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            CharSequence text = tv.getText();
            if (text instanceof Spannable) {
                Selection.removeSelection((Spannable) text);
            }
            tv.clearFocus();
            MotionEvent cancelEvent = MotionEvent.obtain(upEvent);
            cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
            tv.onTouchEvent(cancelEvent);
            cancelEvent.recycle();
            // 兜底：若系统 Editor 在 ACTION_DOWN 时刚生成选区，再次确保清除高亮
            if (text instanceof Spannable) {
                Selection.removeSelection((Spannable) text);
            }
        }
        ReaderSelectionTracker.getInstance().clearImmediately(v);
    }

    /**
     * 执行丝滑、无闪烁的过渡动画
     */
    public static void performSmoothTransition(View view) {
        if (view == null) return;
        android.view.ViewParent parent = view.getParent();
        if (parent instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) parent;
            androidx.transition.TransitionManager.endTransitions(vg);
            androidx.transition.TransitionSet transition = new androidx.transition.TransitionSet()
                    .addTransition(new androidx.transition.ChangeBounds().setDuration(200).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator()))
                    .addTransition(new androidx.transition.Fade().setDuration(160));
            transition.setOrdering(androidx.transition.TransitionSet.ORDERING_TOGETHER);
            androidx.transition.TransitionManager.beginDelayedTransition(vg, transition);
        }
    }
}
