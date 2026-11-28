package io.github.lecret4.zreader.reader.helper;

import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 阅读器文本选取状态集中追踪器 (ReaderSelectionTracker)
 * 职责：
 * 1. 集中记录阅读器正文当前选取的文本内容与关联的 TextView；
 * 2. 实时向监听器派发选取开始、选区变化与选区结束通知；
 * 3. 记录最近一次选取文本及时间戳，以便轻触操作时可靠提取划选内容。
 */
public class ReaderSelectionTracker {

    public interface OnSelectionChangeListener {
        void onSelectionStarted(@NonNull String selectedText);
        void onSelectionUpdated(@NonNull String selectedText);
        void onSelectionEnded();
    }

    private static volatile ReaderSelectionTracker sInstance;

    public static ReaderSelectionTracker getInstance() {
        if (sInstance == null) {
            synchronized (ReaderSelectionTracker.class) {
                if (sInstance == null) {
                    sInstance = new ReaderSelectionTracker();
                }
            }
        }
        return sInstance;
    }

    @Nullable
    private String activeSelectedText = null;
    @Nullable
    private Object activeSource = null;

    @Nullable
    private String lastSelectedText = null;
    private long lastSelectedTimestamp = 0;

    @Nullable
    private OnSelectionChangeListener listener = null;

    private ReaderSelectionTracker() {}

    public void setOnSelectionChangeListener(@Nullable OnSelectionChangeListener listener) {
        this.listener = listener;
    }

    public synchronized void onSelectionCreated(@Nullable Object source, @NonNull String text) {
        String clean = text.trim();
        this.activeSource = source;
        this.activeSelectedText = clean;
        this.lastSelectedText = clean;
        this.lastSelectedTimestamp = System.currentTimeMillis();

        if (listener != null && !clean.isEmpty()) {
            listener.onSelectionStarted(clean);
        }
    }

    public synchronized void onSelectionChanged(@Nullable Object source, @NonNull String text) {
        String clean = text.trim();
        boolean changed = (activeSelectedText == null) || !activeSelectedText.equals(clean);
        this.activeSource = source;
        this.activeSelectedText = clean;
        this.lastSelectedText = clean;
        this.lastSelectedTimestamp = System.currentTimeMillis();

        if (changed && listener != null && !clean.isEmpty()) {
            listener.onSelectionUpdated(clean);
        }
    }

    public synchronized void onSelectionDestroyed(@Nullable Object source) {
        if (this.activeSource == source || source == null) {
            this.activeSource = null;
            this.activeSelectedText = null;
            this.lastSelectedTimestamp = System.currentTimeMillis();

            if (listener != null) {
                listener.onSelectionEnded();
            }
        }
    }

    /**
     * 用户轻触同段落显式取消选区时立即彻底清空选区状态与防抖残留缓存。
     */
    public synchronized void clearImmediately(@Nullable Object source) {
        boolean notifyEnded = (this.activeSource == source || source == null) && this.activeSelectedText != null;
        if (this.activeSource == source || source == null) {
            this.activeSource = null;
            this.activeSelectedText = null;
        }
        this.lastSelectedText = null;
        this.lastSelectedTimestamp = 0;

        if (notifyEnded && listener != null) {
            listener.onSelectionEnded();
        }
    }

    @Nullable
    public synchronized String getActiveSelectedText() {
        if (activeSelectedText != null && !activeSelectedText.trim().isEmpty()) {
            return activeSelectedText.trim();
        }
        // 若刚在 400ms 内因轻触取消选区，仍返回最新划选文本，保障点击时精准提取
        if (lastSelectedText != null && !lastSelectedText.trim().isEmpty() && (System.currentTimeMillis() - lastSelectedTimestamp < 400)) {
            return lastSelectedText.trim();
        }
        return null;
    }

    public synchronized boolean hasSelection() {
        return getActiveSelectedText() != null;
    }

    public synchronized void reset() {
        activeSelectedText = null;
        activeSource = null;
        lastSelectedText = null;
        lastSelectedTimestamp = 0;
    }
}
