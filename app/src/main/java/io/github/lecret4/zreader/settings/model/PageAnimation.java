package io.github.lecret4.zreader.settings.model;

/**
 * 翻页动画效果枚举
 */
public enum PageAnimation {
    SCROLL("scroll", io.github.lecret4.zreader.R.string.page_anim_scroll),
    SLIDE("slide", io.github.lecret4.zreader.R.string.page_anim_slide),
    COVER("cover", io.github.lecret4.zreader.R.string.page_anim_cover);

    private final String key;
    @androidx.annotation.StringRes
    private final int displayNameRes;

    PageAnimation(String key, @androidx.annotation.StringRes int displayNameRes) {
        this.key = key;
        this.displayNameRes = displayNameRes;
    }

    public boolean isHorizontalPaged() {
        return this != SCROLL;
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

    public static PageAnimation fromKey(String key, PageAnimation fallback) {
        if (key == null) return fallback;
        for (PageAnimation a : values()) {
            if (a.key.equalsIgnoreCase(key)) {
                return a;
            }
        }
        return fallback;
    }
}
