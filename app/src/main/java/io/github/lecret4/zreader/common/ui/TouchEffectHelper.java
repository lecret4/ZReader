package io.github.lecret4.zreader.common.ui;

import android.animation.TimeInterpolator;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.animation.PathInterpolatorCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

/**
 * 通用触控物理微交互助手 (TouchEffectHelper)
 *
 * 【设计哲学】：
 * 1. 全面取代 Android 原生系统默认的生硬水波纹 (Ripple)；
 * 2. 完美复刻现代化 Web/移动端方案中的“物理下沉微缩放”与“动态视觉强化”（悬停/激活态合一）；
 * 3. 支持将方案二原型中的 Hover 高亮效果（如描边点亮、背景变色、箭头位移）累加至触控按压过程中；
 * 4. 原生兼容点击 (Click) 与长按 (LongClick) 事件派发；
 * 5. 具备高度的通用性，可无缝套用于任意 View（CardView、Layout、Button、ImageView 等）。
 */
public final class TouchEffectHelper {

    /**
     * 默认按压缩放比例（适用于各类按钮、高频磁贴、卡片、操作项等）
     */
    public static final float SCALE_TILE = 0.965f;

    /**
     * 宽大卡片按压缩放比例（适用于大卡片、Hero 卡片等）
     */
    public static final float SCALE_CARD = 0.985f;

    /**
     * 微卡片/内部作品条目按压缩放比例
     */
    public static final float SCALE_ENTRY = 0.99f;

    /**
     * 轻量操作图标按钮缩放比例
     */
    public static final float SCALE_BUTTON = 0.88f;

    private static final long DURATION_PRESS = 110L;
    private static final long DURATION_RELEASE = 180L;

    // 严格遵循方案二 cubic-bezier(0.16, 1, 0.3, 1) 物理缓动曲线
    public static final TimeInterpolator INTERPOLATOR =
            PathInterpolatorCompat.create(0.16f, 1.0f, 0.3f, 1.0f);

    /**
     * 按压状态变化回调，用于在按压时同步执行描边点亮、图标位移、背景过渡等丰富微交互
     */
    public interface OnPressStateChangeListener {
        void onStateChanged(@NonNull View view, boolean isPressed);
    }

    /**
     * 调色板描边色彩动态提供者
     */
    public interface StrokePaletteSupplier {
        int getNormalStrokeColor();
        int getPressedStrokeColor();
    }

    private TouchEffectHelper() {}

    /**
     * 为 MaterialCardView 挂载磁贴风格触控动效（0.965x 物理下沉 + 描边点亮至 accent 高亮）
     */
    public static void attachTileStroke(@NonNull MaterialCardView card,
                                        @NonNull StrokePaletteSupplier supplier,
                                        @Nullable View.OnClickListener onClickListener) {
        attachTileStroke(card, supplier, onClickListener, null);
    }

    /**
     * 为 MaterialCardView 挂载磁贴风格触控动效，支持长按
     */
    public static void attachTileStroke(@NonNull MaterialCardView card,
                                        @NonNull StrokePaletteSupplier supplier,
                                        @Nullable View.OnClickListener onClickListener,
                                        @Nullable View.OnLongClickListener onLongClickListener) {
        attach(card, SCALE_TILE, 1.0f, (v, isPressed) -> {
            card.setStrokeColor(isPressed ? supplier.getPressedStrokeColor() : supplier.getNormalStrokeColor());
            float density = card.getResources().getDisplayMetrics().density;
            card.setStrokeWidth((int) ((isPressed ? 2.0f : 1.0f) * density));
            card.invalidate();
        }, onClickListener, onLongClickListener);
    }

    /**
     * 为 MaterialButton 挂载磁贴风格触控动效（0.965x 缩小回弹 + 按压时 2dp 描边高亮）
     */
    public static void attachTileStroke(@NonNull MaterialButton button,
                                        @NonNull StrokePaletteSupplier supplier,
                                        float normalStrokeDp,
                                        @Nullable View.OnClickListener onClickListener) {
        attach(button, SCALE_TILE, 1.0f, (v, isPressed) -> {
            float density = button.getResources().getDisplayMetrics().density;
            if (isPressed) {
                button.setStrokeColor(ColorStateList.valueOf(supplier.getPressedStrokeColor()));
                button.setStrokeWidth(Math.max(1, Math.round(2.0f * density)));
            } else {
                int normalWidthPx = (normalStrokeDp > 0f) ? Math.max(1, Math.round(normalStrokeDp * density)) : 0;
                button.setStrokeColor(ColorStateList.valueOf(supplier.getNormalStrokeColor()));
                button.setStrokeWidth(normalWidthPx);
            }
        }, onClickListener, null);
    }

    /**
     * 挂载标准磁贴按压反馈 (0.965x)
     */
    public static void attachTile(@NonNull View view, @Nullable View.OnClickListener onClickListener) {
        attach(view, SCALE_TILE, 1.0f, null, onClickListener, null);
    }

    /**
     * 挂载带自定义视觉状态监听的磁贴按压反馈 (0.965x)
     */
    public static void attachTile(@NonNull View view,
                                  @Nullable OnPressStateChangeListener listener,
                                  @Nullable View.OnClickListener onClickListener) {
        attach(view, SCALE_TILE, 1.0f, listener, onClickListener, null);
    }

    /**
     * 挂载带自定义视觉状态监听与长按的磁贴按压反馈 (0.965x)
     */
    public static void attachTile(@NonNull View view,
                                  @Nullable OnPressStateChangeListener listener,
                                  @Nullable View.OnClickListener onClickListener,
                                  @Nullable View.OnLongClickListener onLongClickListener) {
        attach(view, SCALE_TILE, 1.0f, listener, onClickListener, onLongClickListener);
    }

    /**
     * 为轻量 View 容器绑定圆角描边卡片背景与按压描边点亮效果 (0.965x 微缩放)，替代重量级 MaterialCardView
     */
    public static void bindRoundedCardTile(@NonNull View view,
                                           int bgColor,
                                           int normalStrokeColor,
                                           int pressedStrokeColor,
                                           float cornerDp,
                                           @Nullable View.OnClickListener onClickListener,
                                           @Nullable View.OnLongClickListener onLongClickListener) {
        Drawable existingBg = view.getBackground();
        final GradientDrawable cardDrawable = (existingBg instanceof GradientDrawable)
                ? (GradientDrawable) existingBg
                : new GradientDrawable();
        float density = view.getResources().getDisplayMetrics().density;
        cardDrawable.setShape(GradientDrawable.RECTANGLE);
        cardDrawable.setCornerRadius(cornerDp * density);
        cardDrawable.setColor(bgColor);
        final int normalStrokePx = Math.max(1, Math.round(1.0f * density));
        final int pressedStrokePx = Math.max(2, Math.round(2.0f * density));
        cardDrawable.setStroke(normalStrokePx, normalStrokeColor);
        if (existingBg != cardDrawable) {
            view.setBackground(cardDrawable);
        }

        attachTile(view,
                (v, isPressed) -> cardDrawable.setStroke(
                        isPressed ? pressedStrokePx : normalStrokePx,
                        isPressed ? pressedStrokeColor : normalStrokeColor
                ),
                onClickListener,
                onLongClickListener);
    }

    /**
     * 挂载大卡片按压反馈 (0.985x)
     */
    public static void attachCard(@NonNull View view, @Nullable View.OnClickListener onClickListener) {
        attach(view, SCALE_CARD, 1.0f, null, onClickListener, null);
    }

    /**
     * 挂载带自定义视觉状态监听的大卡片按压反馈 (0.985x)
     */
    public static void attachCard(@NonNull View view,
                                  @Nullable OnPressStateChangeListener listener,
                                  @Nullable View.OnClickListener onClickListener) {
        attach(view, SCALE_CARD, 1.0f, listener, onClickListener, null);
    }

    /**
     * 挂载内容条目微缩放反馈 (0.99x)
     */
    public static void attachEntry(@NonNull View view,
                                   @Nullable OnPressStateChangeListener listener,
                                   @Nullable View.OnClickListener onClickListener) {
        attach(view, SCALE_ENTRY, 0.96f, listener, onClickListener, null);
    }

    /**
     * 基础挂载方法
     */
    public static void attach(@NonNull View view, float pressScale, @Nullable View.OnClickListener onClickListener) {
        attach(view, pressScale, 1.0f, null, onClickListener, null);
    }

    /**
     * 基础挂载方法 (支持长按)
     */
    public static void attach(@NonNull View view,
                              float pressScale,
                              @Nullable View.OnClickListener onClickListener,
                              @Nullable View.OnLongClickListener onLongClickListener) {
        attach(view, pressScale, 1.0f, null, onClickListener, onLongClickListener);
    }

    /**
     * 完整配置挂载方法 (单击)
     */
    public static void attach(@NonNull View view,
                              float pressScale,
                              float pressAlpha,
                              @Nullable OnPressStateChangeListener stateListener,
                              @Nullable View.OnClickListener onClickListener) {
        attach(view, pressScale, pressAlpha, stateListener, onClickListener, null);
    }

    /**
     * 完整配置挂载方法 (兼容单击与长按)
     *
     * @param view 目标视图
     * @param pressScale 按下时的缩放比例 (如 0.965f)
     * @param pressAlpha 按下时的透明度 (如 0.96f，1.0f 为不改变)
     * @param stateListener 按压状态改变监听器 (支持描边/背景/子视图动画)
     * @param onClickListener 点击事件回调
     * @param onLongClickListener 长按事件回调
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attach(@NonNull View view,
                              float pressScale,
                              float pressAlpha,
                              @Nullable OnPressStateChangeListener stateListener,
                              @Nullable View.OnClickListener onClickListener,
                              @Nullable View.OnLongClickListener onLongClickListener) {
        // 1. 彻底清除系统自带默认水波纹与前景色
        clearDefaultRipple(view);

        // 2. 配置点击回调与焦点属性
        if (onClickListener != null) {
            view.setOnClickListener(onClickListener);
        }
        if (onLongClickListener != null) {
            view.setOnLongClickListener(onLongClickListener);
            view.setLongClickable(true);
        }
        view.setClickable(true);
        view.setFocusable(true);

        // 3. 注册触控监听
        final int touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        final int longPressTimeout = ViewConfiguration.getLongPressTimeout();

        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean isDown = false;
            private float downRawX = 0f;
            private float downRawY = 0f;
            private Runnable longPressRunnable = null;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (!v.isEnabled()) {
                            return false;
                        }
                        isDown = true;
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();

                        // 物理形变动效
                        animateScaleAndAlpha(v, pressScale, pressAlpha, DURATION_PRESS);

                        // 状态累加视觉效果 (如描边点亮、箭头右移等)
                        if (stateListener != null) {
                            stateListener.onStateChanged(v, true);
                        }

                        // 如果注册了长按监听，启动长按超时检测
                        if (onLongClickListener != null) {
                            longPressRunnable = () -> {
                                if (isDown) {
                                    isDown = false;
                                    animateScaleAndAlpha(v, 1.0f, 1.0f, DURATION_RELEASE);
                                    if (stateListener != null) {
                                        stateListener.onStateChanged(v, false);
                                    }
                                    v.performLongClick();
                                }
                            };
                            v.postDelayed(longPressRunnable, longPressTimeout);
                        }
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (!isDown) return false;

                        float dx = Math.abs(event.getRawX() - downRawX);
                        float dy = Math.abs(event.getRawY() - downRawY);

                        // 一旦手势位移超出 touchSlop，判定为用户意图滚动或滑离，立即优雅取消并恢复
                        if (dx > touchSlop || dy > touchSlop) {
                            isDown = false;
                            if (longPressRunnable != null) {
                                v.removeCallbacks(longPressRunnable);
                                longPressRunnable = null;
                            }
                            animateScaleAndAlpha(v, 1.0f, 1.0f, DURATION_RELEASE);
                            if (stateListener != null) {
                                stateListener.onStateChanged(v, false);
                            }
                            return false;
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        if (longPressRunnable != null) {
                            v.removeCallbacks(longPressRunnable);
                            longPressRunnable = null;
                        }
                        if (isDown) {
                            isDown = false;
                            animateScaleAndAlpha(v, 1.0f, 1.0f, DURATION_RELEASE);
                            if (stateListener != null) {
                                stateListener.onStateChanged(v, false);
                            }
                            if (v.isEnabled()) {
                                v.performClick();
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        if (longPressRunnable != null) {
                            v.removeCallbacks(longPressRunnable);
                            longPressRunnable = null;
                        }
                        if (isDown) {
                            isDown = false;
                            animateScaleAndAlpha(v, 1.0f, 1.0f, DURATION_RELEASE);
                            if (stateListener != null) {
                                stateListener.onStateChanged(v, false);
                            }
                        }
                        return true;

                    default:
                        return false;
                }
            }
        });
    }

    /**
     * 执行平滑物理缩放与透明度变化
     */
    private static void animateScaleAndAlpha(@NonNull View view, float targetScale, float targetAlpha, long duration) {
        view.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .alpha(targetAlpha)
                .setDuration(duration)
                .setInterpolator(INTERPOLATOR)
                .start();
    }

    /**
     * 移除视图上绑定的系统原生默认水波纹/前景色
     * 注意：MaterialCardView 依赖其内部的 ForegroundShapeDrawable 绘制边框描边 (Stroke)，绝不能调用 setForeground(null)！
     * 对 MaterialCardView 仅需将其 setRippleColor(TRANSPARENT) 即可消除点击波纹并完整保留描边。
     */
    public static void clearDefaultRipple(@NonNull View view) {
        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            card.setRippleColor(ColorStateList.valueOf(Color.TRANSPARENT));
        } else if (view instanceof MaterialButton) {
            ((MaterialButton) view).setRippleColor(ColorStateList.valueOf(Color.TRANSPARENT));
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                view.setForeground(null);
            }
        }
    }
}
