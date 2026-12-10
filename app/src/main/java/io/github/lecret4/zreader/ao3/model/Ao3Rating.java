package io.github.lecret4.zreader.ao3.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * AO3 分级枚举 (Ao3Rating)
 */
public enum Ao3Rating {
    GENERAL("G", R.string.ao3_rating_general_label, "General Audiences"),
    TEEN("T", R.string.ao3_rating_teen_label, "Teen And Up Audiences"),
    MATURE("M", R.string.ao3_rating_mature_label, "Mature"),
    EXPLICIT("E", R.string.ao3_rating_explicit_label, "Explicit"),
    NOT_RATED("?", R.string.ao3_rating_not_rated_label, "Not Rated");

    private final String code;
    @StringRes
    private final int displayNameRes;
    private final String officialName;

    Ao3Rating(String code, @StringRes int displayNameRes, String officialName) {
        this.code = code;
        this.displayNameRes = displayNameRes;
        this.officialName = officialName;
    }

    public String getCode() {
        return code;
    }

    @NonNull
    public String getOfficialName() {
        return officialName;
    }

    @StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    @NonNull
    public String getDisplayName(@NonNull Context context) {
        return context.getString(displayNameRes);
    }

    /**
     * 获取对应调色盘下的背景色彩
     */
    public int getBadgeBgColor(@NonNull ThemePalette palette) {
        return getBadgeBgColor(palette.isDark);
    }

    /**
     * 根据背景深浅获取对应分级徽章背景色彩
     */
    public int getBadgeBgColor(boolean isDark) {
        if (isDark) {
            switch (this) {
                case GENERAL: return 0x3322C55E; // 20% green
                case TEEN: return 0x33F59E0B;    // 20% yellow
                case MATURE: return 0x33F97316;  // 20% orange
                case EXPLICIT: return 0x38EF4444;// 22% red
                case NOT_RATED:
                default: return 0x2A545D68;
            }
        } else {
            switch (this) {
                case GENERAL: return 0xFFDCFCE7;
                case TEEN: return 0xFFFEF3C7;
                case MATURE: return 0xFFFFEDD5;
                case EXPLICIT: return 0xFFFEE2E2;
                case NOT_RATED:
                default: return 0xFFE2E8F0;
            }
        }
    }

    /**
     * 获取对应调色盘下的文字色彩
     */
    public int getBadgeTextColor(@NonNull ThemePalette palette) {
        return getBadgeTextColor(palette.isDark);
    }

    /**
     * 根据背景深浅获取对应分级徽章文字色彩
     */
    public int getBadgeTextColor(boolean isDark) {
        if (isDark) {
            switch (this) {
                case GENERAL: return 0xFF4ADE80;
                case TEEN: return 0xFFFCD34D;
                case MATURE: return 0xFFFB923C;
                case EXPLICIT: return 0xFFF87171;
                case NOT_RATED:
                default: return 0xFF94A3B8;
            }
        } else {
            switch (this) {
                case GENERAL: return 0xFF166534;
                case TEEN: return 0xFF92400E;
                case MATURE: return 0xFF9A3412;
                case EXPLICIT: return 0xFF991B1B;
                case NOT_RATED:
                default: return 0xFF475569;
            }
        }
    }
}
