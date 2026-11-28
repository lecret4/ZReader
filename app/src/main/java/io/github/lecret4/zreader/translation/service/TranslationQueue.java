package io.github.lecret4.zreader.translation.service;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 全局统一翻译请求缓冲队列 (Rate-limited Priority Queue)
 * 全 App 共用此队列，统一应用请求速率限制 (Rate Limit)、动态优先级排序与并发调度。
 */
public class TranslationQueue {

    public interface TaskDispatcher {
        void post(Runnable r);
        void postDelayed(Runnable r, long delayMs);
        void removeCallbacks(Runnable r);
    }

    public static class HandlerDispatcher implements TaskDispatcher {
        private final Handler handler;

        public HandlerDispatcher(Handler handler) {
            this.handler = handler != null ? handler : new Handler(Looper.getMainLooper());
        }

        @Override
        public void post(Runnable r) {
            handler.post(r);
        }

        @Override
        public void postDelayed(Runnable r, long delayMs) {
            handler.postDelayed(r, delayMs);
        }

        @Override
        public void removeCallbacks(Runnable r) {
            handler.removeCallbacks(r);
        }
    }

    public interface TranslationTask {
        String getKey();
        void execute();
        default void onCancelled() {}
        default long getPriority() { return 0L; }
        default void setPriority(long priority) {}
        @Nullable
        default String getScopeKey() { return null; }
        @Nullable
        default String getParentTaskKey() { return null; }
        default int getMinPosition() { return -1; }
        default int getMaxPosition() { return -1; }
    }

    public interface TaskFilter {
        boolean matches(TranslationTask task);
    }

    public interface TaskPruner {
        boolean shouldPrune(@NonNull TranslationTask task);
    }

    public interface PriorityUpdater {
        long updatePriority(@NonNull TranslationTask task);
    }

    private static class TaskEntry {
        final TranslationTask task;
        final long sequence;

        TaskEntry(TranslationTask task, long sequence) {
            this.task = task;
            this.sequence = sequence;
        }
    }

    private static final Comparator<TaskEntry> TASK_COMPARATOR = (a, b) -> {
        int cmp = Long.compare(b.task.getPriority(), a.task.getPriority());
        if (cmp != 0) {
            return cmp;
        }
        return Long.compare(a.sequence, b.sequence);
    };

    private static volatile TranslationQueue sInstance;

    public static TranslationQueue getInstance() {
        if (sInstance == null) {
            synchronized (TranslationQueue.class) {
                if (sInstance == null) {
                    sInstance = new TranslationQueue();
                }
            }
        }
        return sInstance;
    }

    public static void setInstance(TranslationQueue instance) {
        sInstance = instance;
    }

    private TaskDispatcher dispatcher;
    private int rateLimit = 2; // 默认 2 req/s
    private boolean isConcurrent = true;
    private boolean isPaused = false;

    private final LinkedList<TaskEntry> waitingQueue = new LinkedList<>();
    private final Set<String> inQueueKeys = new HashSet<>();
    private final Map<String, TaskEntry> inFlightEntries = new LinkedHashMap<>();

    private long sequenceCounter = 0;
    private long lastDispatchTimeMs = 0;
    private boolean isDispatchScheduled = false;
    private final ThreadLocal<String> dispatchingTaskKey = new ThreadLocal<>();

    private final Runnable dispatchRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (TranslationQueue.this) {
                isDispatchScheduled = false;
                dispatchNext();
            }
        }
    };

    public TranslationQueue() {
        TaskDispatcher d = null;
        try {
            if (Looper.getMainLooper() != null) {
                d = new HandlerDispatcher(new Handler(Looper.getMainLooper()));
            }
        } catch (Throwable ignored) {
        }
        if (d == null) {
            d = new TaskDispatcher() {
                @Override public void post(Runnable r) { r.run(); }
                @Override public void postDelayed(Runnable r, long delayMillis) { r.run(); }
                @Override public void removeCallbacks(Runnable r) {}
            };
        }
        this.dispatcher = d;
    }

    public TranslationQueue(TaskDispatcher dispatcher) {
        this.dispatcher = dispatcher != null ? dispatcher : new HandlerDispatcher(new Handler(Looper.getMainLooper()));
    }

    public synchronized void setDispatcher(TaskDispatcher dispatcher) {
        if (this.dispatcher != null) {
            this.dispatcher.removeCallbacks(dispatchRunnable);
        }
        this.dispatcher = dispatcher != null ? dispatcher : new HandlerDispatcher(new Handler(Looper.getMainLooper()));
        this.isDispatchScheduled = false;
        checkScheduleDispatch();
    }

    public synchronized void setRateLimit(int rateLimit) {
        this.rateLimit = Math.max(1, rateLimit);
        checkScheduleDispatch();
    }

    public synchronized int getRateLimit() {
        return rateLimit;
    }

    public synchronized void setConcurrent(boolean concurrent) {
        this.isConcurrent = concurrent;
        checkScheduleDispatch();
    }

    public synchronized boolean isConcurrent() {
        return isConcurrent;
    }

    public synchronized void setPaused(boolean paused) {
        this.isPaused = paused;
        if (!paused) {
            checkScheduleDispatch();
        }
    }

    public synchronized boolean isPaused() {
        return isPaused;
    }

    public synchronized int getWaitingSize() {
        return waitingQueue.size();
    }

    public synchronized int getInFlightSize() {
        return inFlightEntries.size();
    }

    public synchronized boolean isInQueue(String key) {
        return inQueueKeys.contains(key);
    }

    public synchronized boolean isInFlight(String key) {
        return inFlightEntries.containsKey(key);
    }

    public synchronized boolean enqueue(TranslationTask task) {
        if (task == null || task.getKey() == null) {
            return false;
        }
        String key = task.getKey();
        if (inQueueKeys.contains(key) || inFlightEntries.containsKey(key)) {
            return false;
        }

        inQueueKeys.add(key);
        TaskEntry entry = new TaskEntry(task, ++sequenceCounter);

        // 按 TASK_COMPARATOR 降序插入
        int insertIndex = 0;
        for (int i = 0; i < waitingQueue.size(); i++) {
            if (TASK_COMPARATOR.compare(entry, waitingQueue.get(i)) < 0) {
                insertIndex = i;
                break;
            }
            insertIndex = i + 1;
        }
        waitingQueue.add(insertIndex, entry);

        checkScheduleDispatch();
        return true;
    }

    /**
     * 对排队中的任务根据最新视口进行清洗（Pruning）与权重重排（Reordering）
     *
     * @param scopeKey        作用域标识 (例如 bookId)，若指定则仅对该作用域内的任务执行
     * @param pruner          清洗判定器，返回 true 的任务将被移出队列并触发 onCancelled 回滚状态
     * @param priorityUpdater 权重更新器，更新任务的最新优先级得分
     */
    public synchronized void reorderAndPrune(@Nullable String scopeKey,
                                             @Nullable TaskPruner pruner,
                                             @Nullable PriorityUpdater priorityUpdater) {
        if (waitingQueue.isEmpty()) {
            return;
        }

        List<TaskEntry> toRemove = new ArrayList<>();
        boolean hasPriorityChanged = false;

        for (TaskEntry entry : waitingQueue) {
            TranslationTask task = entry.task;
            if (task == null) continue;

            // 作用域隔离：如果指定了 scopeKey，只针对该 scopeKey 下的任务操作
            if (scopeKey != null && task.getScopeKey() != null && !scopeKey.equals(task.getScopeKey())) {
                continue;
            }

            if (pruner != null && pruner.shouldPrune(task)) {
                toRemove.add(entry);
            } else if (priorityUpdater != null) {
                long newPriority = priorityUpdater.updatePriority(task);
                if (newPriority != task.getPriority()) {
                    task.setPriority(newPriority);
                    hasPriorityChanged = true;
                }
            }
        }

        for (TaskEntry entry : toRemove) {
            waitingQueue.remove(entry);
            inQueueKeys.remove(entry.task.getKey());
            try {
                entry.task.onCancelled();
            } catch (Throwable ignored) {
            }
        }

        if (hasPriorityChanged || !toRemove.isEmpty()) {
            Collections.sort(waitingQueue, TASK_COMPARATOR);
            checkScheduleDispatch();
        }
    }

    @Nullable
    public String getCurrentDispatchingTaskKey() {
        return dispatchingTaskKey.get();
    }

    private boolean isBlockedByConcurrency(@NonNull TranslationTask task) {
        if (isConcurrent || inFlightEntries.isEmpty()) {
            return false;
        }
        String parentKey = task.getParentTaskKey();
        if (parentKey == null) {
            return true;
        }
        for (String inFlight : inFlightEntries.keySet()) {
            if (!parentKey.equals(inFlight)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private TaskEntry peekDispatchableEntry() {
        for (TaskEntry entry : waitingQueue) {
            if (entry != null && entry.task != null && !isBlockedByConcurrency(entry.task)) {
                return entry;
            }
        }
        return null;
    }

    public synchronized void checkScheduleDispatch() {
        if (isPaused || waitingQueue.isEmpty() || isDispatchScheduled) {
            return;
        }

        if (peekDispatchableEntry() == null) {
            return;
        }

        long intervalMs = 1000L / Math.max(1, rateLimit);
        long now = System.currentTimeMillis();
        long elapsed = now - lastDispatchTimeMs;
        long delay = (lastDispatchTimeMs == 0) ? 0 : Math.max(0, intervalMs - elapsed);

        scheduleNextDispatch(delay);
    }

    private void scheduleNextDispatch(long delayMs) {
        if (dispatcher == null) return;
        if (isDispatchScheduled) {
            dispatcher.removeCallbacks(dispatchRunnable);
        }
        isDispatchScheduled = true;
        if (delayMs <= 0) {
            dispatcher.post(dispatchRunnable);
        } else {
            dispatcher.postDelayed(dispatchRunnable, delayMs);
        }
    }

    private synchronized void dispatchNext() {
        if (isPaused || waitingQueue.isEmpty()) {
            return;
        }

        TaskEntry entry = peekDispatchableEntry();
        if (entry == null) {
            return;
        }
        waitingQueue.remove(entry);
        TranslationTask task = entry.task;

        String key = task.getKey();
        inQueueKeys.remove(key);
        inFlightEntries.put(key, entry);
        lastDispatchTimeMs = System.currentTimeMillis();

        String prevDispatchKey = dispatchingTaskKey.get();
        dispatchingTaskKey.set(key);
        try {
            task.execute();
        } catch (Throwable t) {
            inFlightEntries.remove(key);
        } finally {
            if (prevDispatchKey != null) {
                dispatchingTaskKey.set(prevDispatchKey);
            } else {
                dispatchingTaskKey.remove();
            }
        }

        checkScheduleDispatch();
    }

    public synchronized void notifyTaskFinished(String key) {
        if (key != null) {
            inFlightEntries.remove(key);
        }
        checkScheduleDispatch();
    }

    public synchronized void cancelTask(String key) {
        if (key == null) return;
        inQueueKeys.remove(key);
        TaskEntry found = null;
        for (TaskEntry entry : waitingQueue) {
            if (key.equals(entry.task.getKey())) {
                found = entry;
                break;
            }
        }
        if (found != null) {
            waitingQueue.remove(found);
            found.task.onCancelled();
        }
    }

    public synchronized void clearTasks(TaskFilter filter) {
        List<TaskEntry> waitingSnapshot = new ArrayList<>(waitingQueue);
        List<TaskEntry> toRemove = new ArrayList<>();
        for (TaskEntry entry : waitingSnapshot) {
            if (filter == null || filter.matches(entry.task)) {
                toRemove.add(entry);
            }
        }
        for (TaskEntry entry : toRemove) {
            waitingQueue.remove(entry);
            inQueueKeys.remove(entry.task.getKey());
        }

        List<TaskEntry> inFlightSnapshot = new ArrayList<>(inFlightEntries.values());
        List<TaskEntry> toCancelInFlight = new ArrayList<>();
        for (TaskEntry entry : inFlightSnapshot) {
            if (filter == null || filter.matches(entry.task)) {
                toCancelInFlight.add(entry);
            }
        }
        for (TaskEntry entry : toCancelInFlight) {
            inFlightEntries.remove(entry.task.getKey());
        }

        for (TaskEntry entry : toRemove) {
            try {
                entry.task.onCancelled();
            } catch (Throwable ignored) {}
        }
        for (TaskEntry entry : toCancelInFlight) {
            try {
                entry.task.onCancelled();
            } catch (Throwable ignored) {}
        }
        checkScheduleDispatch();
    }

    public synchronized void clearTasks() {
        clearAll();
    }

    public synchronized int getPendingCount() {
        return waitingQueue.size();
    }

    public synchronized void clearAll() {
        if (dispatcher != null) {
            dispatcher.removeCallbacks(dispatchRunnable);
        }
        isDispatchScheduled = false;
        List<TaskEntry> cleared = new ArrayList<>(waitingQueue);
        waitingQueue.clear();
        inQueueKeys.clear();
        List<TaskEntry> cancelledInFlight = new ArrayList<>(inFlightEntries.values());
        inFlightEntries.clear();
        for (TaskEntry entry : cleared) {
            try {
                entry.task.onCancelled();
            } catch (Throwable ignored) {}
        }
        for (TaskEntry entry : cancelledInFlight) {
            try {
                entry.task.onCancelled();
            } catch (Throwable ignored) {}
        }
    }

    public synchronized boolean isTaskPendingOrRunning(String key) {
        if (key == null) return false;
        return inQueueKeys.contains(key) || inFlightEntries.containsKey(key);
    }
}
