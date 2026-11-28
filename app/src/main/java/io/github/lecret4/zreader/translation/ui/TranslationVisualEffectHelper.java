package io.github.lecret4.zreader.translation.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.View;

import io.github.lecret4.zreader.R;

/**
 * 翻译中视觉效果辅助类 (TranslationVisualEffectHelper)
 * 为任何正在进行网络/AI/机翻翻译的视图提供统一、轻量且优雅的呼吸微动效果。
 */
public class TranslationVisualEffectHelper {

    private static final int ANIMATOR_TAG_KEY = R.id.tag_translating_animator;

    /**
     * 开启或停止视图的翻译中视觉动画效果
     *
     * @param view          目标视图 (TextView / ViewGroup 等)
     * @param isTranslating 是否处于翻译中状态
     */
    public static void setTranslatingEffect(View view, boolean isTranslating) {
        if (view == null) return;
        ObjectAnimator runningAnim = (ObjectAnimator) view.getTag(ANIMATOR_TAG_KEY);
        if (isTranslating) {
            if (runningAnim == null || !runningAnim.isRunning()) {
                if (runningAnim != null) {
                    runningAnim.cancel();
                }
                ObjectAnimator anim = ObjectAnimator.ofFloat(view, "alpha", 0.45f, 1.0f);
                anim.setDuration(850);
                anim.setRepeatMode(ValueAnimator.REVERSE);
                anim.setRepeatCount(ValueAnimator.INFINITE);
                view.setTag(ANIMATOR_TAG_KEY, anim);
                anim.start();
            }
        } else {
            if (runningAnim != null) {
                runningAnim.cancel();
                view.setTag(ANIMATOR_TAG_KEY, null);
            }
            view.setAlpha(1.0f);
        }
    }
}
