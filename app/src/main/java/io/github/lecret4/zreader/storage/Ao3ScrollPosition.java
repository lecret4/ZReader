package io.github.lecret4.zreader.storage;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * AO3 列表视口滚动定位模型 (Ao3ScrollPosition)
 * 职责：
 * 记录屏幕浏览位置，支持基于最上方可见作品卡片锚点 (firstVisibleItemPosition + firstVisibleItemTopOffset) 与全局像素 (scrollY) 的双重定位机制，
 * 在列表视图高度发生变化（例如未来引入的译文插入/隐藏）时，依然能实现零偏差精准恢复。
 */
public class Ao3ScrollPosition implements Serializable {

    private final int scrollY;
    private final int firstVisibleItemPosition;
    private final int firstVisibleItemTopOffset;

    /**
     * @param scrollY 全局垂直滑动像素偏移 (>= 0)
     * @param firstVisibleItemPosition 当前处于屏幕顶部的作品卡片索引 (-1 表示处于作品列表上方的头部搜索/胶囊区)
     * @param firstVisibleItemTopOffset 该卡片顶部距离屏幕顶部的相对位移 (>= 0 表示卡片顶部已被滑出屏幕顶部的像素数)
     */
    public Ao3ScrollPosition(int scrollY, int firstVisibleItemPosition, int firstVisibleItemTopOffset) {
        this.scrollY = Math.max(0, scrollY);
        this.firstVisibleItemPosition = firstVisibleItemPosition;
        this.firstVisibleItemTopOffset = Math.max(0, firstVisibleItemTopOffset);
    }

    public static Ao3ScrollPosition top() {
        return new Ao3ScrollPosition(0, -1, 0);
    }

    public int getScrollY() {
        return scrollY;
    }

    public int getFirstVisibleItemPosition() {
        return firstVisibleItemPosition;
    }

    public int getFirstVisibleItemTopOffset() {
        return firstVisibleItemTopOffset;
    }

    public boolean isTop() {
        return scrollY == 0 && firstVisibleItemPosition <= 0 && firstVisibleItemTopOffset == 0;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("scrollY", scrollY);
            obj.put("firstVisibleItemPosition", firstVisibleItemPosition);
            obj.put("firstVisibleItemTopOffset", firstVisibleItemTopOffset);
        } catch (JSONException ignored) {}
        return obj;
    }

    public static Ao3ScrollPosition fromJson(@Nullable JSONObject obj) {
        if (obj == null) return top();
        int scrollY = obj.optInt("scrollY", 0);
        int pos = obj.optInt("firstVisibleItemPosition", -1);
        int offset = obj.optInt("firstVisibleItemTopOffset", 0);
        return new Ao3ScrollPosition(scrollY, pos, offset);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3ScrollPosition that = (Ao3ScrollPosition) o;
        return scrollY == that.scrollY &&
                firstVisibleItemPosition == that.firstVisibleItemPosition &&
                firstVisibleItemTopOffset == that.firstVisibleItemTopOffset;
    }

    @Override
    public int hashCode() {
        return Objects.hash(scrollY, firstVisibleItemPosition, firstVisibleItemTopOffset);
    }

    @Override
    public String toString() {
        return "Ao3ScrollPosition{" +
                "scrollY=" + scrollY +
                ", firstVisibleItemPosition=" + firstVisibleItemPosition +
                ", firstVisibleItemTopOffset=" + firstVisibleItemTopOffset +
                '}';
    }
}
