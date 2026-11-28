package io.github.lecret4.zreader.settings.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 设置中心书籍选择器条目模型
 */
public class ShelfBookPickerItem {
    public final String uri;
    public final String title;
    public final String format;
    public final int progressPercent;
    public final long lastAccessTime;
    public final Set<String> shelfIds = new HashSet<>();
    public final List<String> shelfNames = new ArrayList<>();
    public boolean inFootprint = false;

    public ShelfBookPickerItem(String uri, String title, String format, int progressPercent, long lastAccessTime) {
        this.uri = uri;
        this.title = title;
        this.format = format;
        this.progressPercent = progressPercent;
        this.lastAccessTime = lastAccessTime;
    }
}
