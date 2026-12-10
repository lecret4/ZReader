package io.github.lecret4.zreader.reader.paged;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.viewpager2.widget.ViewPager2;

/**
 * Cover page-turn transformer: the incoming page slides smoothly over the underlying page,
 * with subtle elevation and background dimming for tactile depth.
 */
public final class CoverPageTransformer implements ViewPager2.PageTransformer {

    private final float elevationPx;

    public CoverPageTransformer(float density) {
        this.elevationPx = 10f * density;
    }

    /**
     * Pure transform computation: writes {@code [alpha, translationX, translationZ]} into {@code out}.
     * Pages at {@code position <= -1f} or {@code position >= 1f} stay completely offscreen and hidden
     * so adjacent offscreen pages kept by ViewPager2 never shift back onto screen X=0.
     */
    static void computeTransform(float position, int width, float elevationPx, @NonNull float[] out) {
        if (position <= -1f || position >= 1f) {
            out[0] = 0f;
            out[1] = 0f;
            out[2] = 0f;
        } else if (position <= 0f) {
            // Outgoing / underlying left page stays pinned underneath while gently dimming
            out[0] = 1f + 0.16f * position;
            out[1] = -position * width;
            out[2] = 0f;
        } else {
            // Incoming / covering right page (0 < position < 1) slides cleanly over the top
            out[0] = 1f;
            out[1] = 0f;
            out[2] = elevationPx;
        }
    }

    @Override
    public void transformPage(@NonNull View page, float position) {
        int width = page.getWidth();
        if (width <= 0) return;

        float[] state = new float[3];
        computeTransform(position, width, elevationPx, state);
        page.setAlpha(state[0]);
        page.setTranslationX(state[1]);
        page.setTranslationZ(state[2]);
    }
}
