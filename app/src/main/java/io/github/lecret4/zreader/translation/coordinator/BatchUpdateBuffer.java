package io.github.lecret4.zreader.translation.coordinator;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 译文批量交付缓冲池 (BatchUpdateBuffer)
 * 职责：
 * 拦截各异步翻译返回，按时间防抖 (150ms) 或条数阈值 (15 条) 在主线程批量向视图交付，
 * 避免过于频繁的小刷新造成 UI 卡顿与闪烁。
 */
public class BatchUpdateBuffer {

    public static class DeliveredItem {
        public enum PartType {
            NODE,
            WORK_ITEM,
            COMMENT_UNIT
        }

        private final String key;
        private final PartType type;
        private final String workId;
        private final TranslatableUnit unit;
        private final String translatedText;

        public DeliveredItem(@NonNull String key, @NonNull PartType type, @Nullable String workId,
                             @Nullable TranslatableUnit unit, @Nullable String translatedText) {
            this.key = key;
            this.type = type;
            this.workId = workId;
            this.unit = unit;
            this.translatedText = translatedText;
        }

        public static DeliveredItem forUnit(@NonNull TranslatableUnit unit, @Nullable String workId) {
            PartType t;
            if (unit instanceof Ao3Node) {
                t = PartType.NODE;
            } else if (unit instanceof io.github.lecret4.zreader.ao3.model.Ao3CommentUnit) {
                t = PartType.COMMENT_UNIT;
            } else {
                t = PartType.WORK_ITEM;
            }
            return new DeliveredItem(unit.getUnitId(), t, workId, unit, null);
        }

        public static DeliveredItem forNode(@NonNull Ao3Node node, @Nullable String workId) {
            return forUnit(node, workId);
        }

        @NonNull
        public String getKey() { return key; }
        @NonNull
        public PartType getType() { return type; }
        @Nullable
        public String getWorkId() { return workId; }
        @Nullable
        public TranslatableUnit getUnit() { return unit; }
        @Nullable
        public Ao3Node getNode() { return (unit instanceof Ao3Node) ? (Ao3Node) unit : null; }
        @Nullable
        public String getTranslatedText() { return translatedText; }
    }

    public interface OnBatchDeliveredListener {
        void onBatchDelivered(@NonNull List<DeliveredItem> batch);
    }

    public static final long DEFAULT_MAX_DELAY_MS = 300L;
    public static final int DEFAULT_BATCH_LIMIT = 15;
    public static final long DEFAULT_IDLE_DEBOUNCE_MS = 150L;

    private final Handler mainHandler;
    private final List<OnBatchDeliveredListener> listeners = new CopyOnWriteArrayList<>();
    private final List<DeliveredItem> pendingItems = new ArrayList<>();

    private long maxDelayMs = DEFAULT_MAX_DELAY_MS;
    private int batchLimit = DEFAULT_BATCH_LIMIT;
    private long idleDebounceMs = DEFAULT_IDLE_DEBOUNCE_MS;

    private long earliestItemTime = 0L;
    private boolean isMaxDelayScheduled = false;

    private final Runnable maxDelayRunnable = this::flushNow;
    private final Runnable idleRunnable = this::flushNow;

    public BatchUpdateBuffer() {
        Handler h = null;
        try {
            if (Looper.getMainLooper() != null) {
                h = new Handler(Looper.getMainLooper());
            }
        } catch (Throwable ignored) {
        }
        this.mainHandler = h;
    }

    public void addListener(@NonNull OnBatchDeliveredListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnBatchDeliveredListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void clearListeners() {
        listeners.clear();
    }

    public synchronized void enqueue(@NonNull DeliveredItem item) {
        // 避免重复入队相同 key 的节点
        for (int i = 0; i < pendingItems.size(); i++) {
            if (pendingItems.get(i).getKey().equals(item.getKey())) {
                pendingItems.set(i, item); // 覆盖最新状态
                triggerSchedules();
                return;
            }
        }
        pendingItems.add(item);
        triggerSchedules();
    }

    private void triggerSchedules() {
        if (mainHandler == null) {
            flushNow();
            return;
        }

        long now = System.currentTimeMillis();
        if (pendingItems.size() >= batchLimit) {
            flushNow();
            return;
        }

        if (earliestItemTime == 0L) {
            earliestItemTime = now;
        }

        if (!isMaxDelayScheduled) {
            isMaxDelayScheduled = true;
            mainHandler.postDelayed(maxDelayRunnable, maxDelayMs);
        }

        mainHandler.removeCallbacks(idleRunnable);
        mainHandler.postDelayed(idleRunnable, idleDebounceMs);
    }

    public synchronized void flushNow() {
        if (mainHandler != null) {
            mainHandler.removeCallbacks(maxDelayRunnable);
            mainHandler.removeCallbacks(idleRunnable);
        }
        isMaxDelayScheduled = false;
        earliestItemTime = 0L;

        if (pendingItems.isEmpty()) return;

        List<DeliveredItem> batch = new ArrayList<>(pendingItems);
        pendingItems.clear();

        if (mainHandler != null && Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> dispatchBatch(batch));
        } else {
            dispatchBatch(batch);
        }
    }

    private void dispatchBatch(List<DeliveredItem> batch) {
        for (OnBatchDeliveredListener listener : listeners) {
            try {
                listener.onBatchDelivered(batch);
            } catch (Throwable ignored) {
            }
        }
    }
}
