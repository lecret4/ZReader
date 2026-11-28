package io.github.lecret4.zreader.reader.helper;

import io.github.lecret4.zreader.theme.ReaderThemePalette;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * 阅读器按键触控反馈辅助类 (ReaderTouchFeedbackHelper)
 * 提供两套质感完全不同的触控动效设计：
 * 1. 凹刻微键触控反馈 (Carved Inset Sink):
 *    应用于 "重新解析"、"更改规则"、"翻译整本"、"清除缓存"。
 *    按下时产生微沉下陷 (1.5dp)、微调透明度并点亮主题细框与深邃色调，松开时平滑归位；
 * 2. 核心 Hero 按键弹力挤压反馈 (Hero Elastic Spring Press):
 *    应用于 "开始翻译 / 显示原文"。
 *    按下时呈现 3D 挤压缩放 (0.94x)、阴影降压 (3dp -> 0.8dp)，松开时带有 Overshoot 弹力回弹与轻快触感。
 */
public class ReaderTouchFeedbackHelper {

    /**
     * 为凹刻功能按键 ("重新解析"、"更改规则"、"翻译整本"、"清除缓存") 配置下凹触控动效
     */
    public static void attachCarvedTouchEffect(View btn, ReaderThemePalette palette, Runnable onClick) {
        if (btn == null) return;
        btn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        v.animate().translationY(dpToPx(v.getContext(), 1.5f)).alpha(0.82f).setDuration(60).start();
                        applyCarvedState(v, palette, true);
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.animate().translationY(0f).alpha(1.0f).setDuration(100).start();
                        applyCarvedState(v, palette, false);
                        if (isInside(v, event)) {
                            v.performClick();
                            if (onClick != null) onClick.run();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().translationY(0f).alpha(1.0f).setDuration(100).start();
                        applyCarvedState(v, palette, false);
                        return true;
                }
                return false;
            }
        });
    }

    /**
     * 更新凹刻按键在普通态与按下态的背景视觉
     */
    public static void applyCarvedState(View btn, ReaderThemePalette palette, boolean isPressed) {
        if (btn == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(btn.getContext(), 6));
        if (isPressed) {
            gd.setColor(palette.accentSubtle);
            gd.setStroke((int) dpToPx(btn.getContext(), 1), palette.accentPrimary);
        } else {
            gd.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
            gd.setStroke((int) dpToPx(btn.getContext(), 1), palette.carveBorder);
        }
        btn.setBackground(gd);
    }

    /**
     * 为 Hero 主动操作按键 ("开始翻译 / 显示原文") 配置 3D 弹力挤压触控动效
     */
    public static void attachHeroTouchEffect(View heroBtn, Runnable onClick) {
        if (heroBtn == null) return;
        heroBtn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        v.animate()
                                .scaleX(0.94f)
                                .scaleY(0.94f)
                                .translationY(dpToPx(v.getContext(), 1.5f))
                                .alpha(0.92f)
                                .setDuration(80)
                                .setInterpolator(new DecelerateInterpolator())
                                .start();
                        v.setElevation(dpToPx(v.getContext(), 0.8f));
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .translationY(0f)
                                .alpha(1.0f)
                                .setDuration(160)
                                .setInterpolator(new OvershootInterpolator(1.4f))
                                .start();
                        v.setElevation(dpToPx(v.getContext(), 3f));
                        if (isInside(v, event)) {
                            v.performClick();
                            if (onClick != null) onClick.run();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .translationY(0f)
                                .alpha(1.0f)
                                .setDuration(120)
                                .start();
                        v.setElevation(dpToPx(v.getContext(), 3f));
                        return true;
                }
                return false;
            }
        });
    }

    private static boolean isInside(View v, MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        return x >= -20 && x <= v.getWidth() + 20 &&
               y >= -20 && y <= v.getHeight() + 20;
    }

    public static float dpToPx(Context context, float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }
}
