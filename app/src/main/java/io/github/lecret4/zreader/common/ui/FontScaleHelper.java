package io.github.lecret4.zreader.common.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.DisplayMetrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 固定应用全局字体缩放倍率（110%），屏蔽系统文字大小设置对排版与阅读体验的影响。
 */
public final class FontScaleHelper {

    /**
     * 固定全局字体缩放倍率（对应系统 110% 文字大小设置）。
     */
    public static final float FIXED_FONT_SCALE = 1.1f;

    private static final float SCALE_EPSILON = 1e-4f;
    private static final float DENSITY_EPSILON = 1e-3f;

    private FontScaleHelper() {
    }

    /**
     * 为 Context 包装仅覆盖 fontScale 的 Configuration（不影响语言、夜间模式、屏幕尺寸等其它配置）。
     */
    @NonNull
    public static Context wrapContext(@NonNull Context base) {
        Configuration overrideConfig = new Configuration();
        overrideConfig.fontScale = FIXED_FONT_SCALE;
        return base.createConfigurationContext(overrideConfig);
    }

    /**
     * 在给定 Configuration 上强制写入固定 fontScale。
     */
    public static void applyToConfiguration(@Nullable Configuration config) {
        if (config != null) {
            config.fontScale = FIXED_FONT_SCALE;
        }
    }

    /**
     * 检查并原地修正 Resources 的 fontScale 与 scaledDensity，确保始终锁定为 110%。
     */
    @SuppressWarnings("deprecation")
    public static void applyToResources(@Nullable Resources resources) {
        if (resources == null) {
            return;
        }
        Configuration currentConfig = resources.getConfiguration();
        DisplayMetrics currentDm = resources.getDisplayMetrics();
        if (currentConfig == null || currentDm == null) {
            return;
        }
        float expectedScaledDensity = currentDm.density * FIXED_FONT_SCALE;
        boolean fontScaleMismatch = Math.abs(currentConfig.fontScale - FIXED_FONT_SCALE) > SCALE_EPSILON;
        boolean scaledDensityMismatch = Math.abs(currentDm.scaledDensity - expectedScaledDensity) > DENSITY_EPSILON;
        if (!fontScaleMismatch && !scaledDensityMismatch) {
            return;
        }
        Configuration updatedConfig = new Configuration(currentConfig);
        updatedConfig.fontScale = FIXED_FONT_SCALE;
        DisplayMetrics updatedDm = new DisplayMetrics();
        updatedDm.setTo(currentDm);
        updatedDm.scaledDensity = expectedScaledDensity;
        resources.updateConfiguration(updatedConfig, updatedDm);
    }
}
