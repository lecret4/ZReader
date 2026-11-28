package io.github.lecret4.zreader.settings.model;

import android.graphics.Typeface;

/**
 * 字体系列枚举
 */
public enum FontFamily {
    SYSTEM("system", io.github.lecret4.zreader.R.string.font_family_system),
    SANS("sans", io.github.lecret4.zreader.R.string.font_family_sans),
    SERIF("serif", io.github.lecret4.zreader.R.string.font_family_serif),
    KAITI("kaiti", io.github.lecret4.zreader.R.string.font_family_kaiti);

    private final String key;
    @androidx.annotation.StringRes
    private final int displayNameRes;

    FontFamily(String key, @androidx.annotation.StringRes int displayNameRes) {
        this.key = key;
        this.displayNameRes = displayNameRes;
    }

    public String getKey() {
        return key;
    }

    @androidx.annotation.StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    public String getDisplayName(@androidx.annotation.NonNull android.content.Context context) {
        return context.getString(displayNameRes);
    }

    public Typeface getTypeface() {
        switch (this) {
            case SANS:
                return Typeface.SANS_SERIF;
            case SERIF:
                return Typeface.SERIF;
            case KAITI:
                return Typeface.MONOSPACE;
            case SYSTEM:
            default:
                return Typeface.DEFAULT;
        }
    }

    public static FontFamily fromKey(String key, FontFamily fallback) {
        if (key == null) return fallback;
        for (FontFamily f : values()) {
            if (f.key.equalsIgnoreCase(key)) {
                return f;
            }
        }
        return fallback;
    }
}
