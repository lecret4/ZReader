package io.github.lecret4.zreader.theme;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

/**
 * 主题配色枚举 (ThemeType)
 * 隶属于 io.github.lecret4.zreader.theme 包。
 */
public enum ThemeType {
    PARCHMENT("parchment", R.string.theme_parchment, 0xFFF4ECD8, 0xFF2D241E, 0xFFE8DCBE),
    WHITE("white", R.string.theme_white, 0xFFF8FAFC, 0xFF0F172A, 0xFFFFFFFF),
    NIGHT("night", R.string.theme_night, 0xFF0F1115, 0xFFE6EDF3, 0xFF14171C),
    GREEN("green", R.string.theme_green, 0xFFEBF3EB, 0xFF1A3D2B, 0xFFDCEADC),
    CUSTOM("custom", R.string.theme_custom, 0xFFD1C09E, 0xFF342503, 0xFFCBB991);

    private final String key;
    @StringRes
    private final int displayNameRes;
    private final int backgroundColor;
    private final int defaultTextColor;
    private final int barBackgroundColor;

    ThemeType(String key, @StringRes int displayNameRes, int backgroundColor, int defaultTextColor, int barBackgroundColor) {
        this.key = key;
        this.displayNameRes = displayNameRes;
        this.backgroundColor = backgroundColor;
        this.defaultTextColor = defaultTextColor;
        this.barBackgroundColor = barBackgroundColor;
    }

    public String getKey() {
        return key;
    }

    @StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    public String getDisplayName(@NonNull Context context) {
        return context.getString(displayNameRes);
    }

    public int getBackgroundColor() {
        return backgroundColor;
    }

    public int getDefaultTextColor() {
        return defaultTextColor;
    }

    public int getBarBackgroundColor() {
        return barBackgroundColor;
    }

    public static ThemeType fromKey(String key, ThemeType fallback) {
        if (key == null) return fallback;
        if ("ink".equalsIgnoreCase(key)) {
            return CUSTOM;
        }
        for (ThemeType type : values()) {
            if (type.key.equalsIgnoreCase(key)) {
                return type;
            }
        }
        return fallback;
    }
}
