package io.github.lecret4.zreader.translation.scheduler;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.service.TranslationQueue;

/**
 * 翻译任务调度器 (TranslationScheduler)
 * 职责：
 * 1. 独立负责翻译任务的排队缓冲、QPS 速率限制、并发窗口管理；
 * 2. 提供细粒度的任务生命周期回调（onExecuting, onCancelled）与取消/清空能力；
 * 3. 彻底从原本假装的 ITranslationService 装饰器链中解耦，成为纯粹的任务调度器。
 */
public class TranslationScheduler {

    public interface TaskExecutionCallback {
        void onExecuting();
        default void onCancelled() {}
    }

    private static volatile TranslationScheduler sInstance;

    public static TranslationScheduler getInstance() {
        if (sInstance == null) {
            synchronized (TranslationScheduler.class) {
                if (sInstance == null) {
                    sInstance = new TranslationScheduler();
                }
            }
        }
        return sInstance;
    }

    public static void setInstance(@Nullable TranslationScheduler instance) {
        sInstance = instance;
    }

    private final TranslationQueue queue;

    public TranslationScheduler() {
        this(TranslationQueue.getInstance());
    }

    public TranslationScheduler(@Nullable TranslationQueue queue) {
        this.queue = queue != null ? queue : TranslationQueue.getInstance();
    }

    @NonNull
    public TranslationQueue getQueue() {
        return queue;
    }

    public static void applyRateLimit(@Nullable TranslationQueue targetQueue,
                                      @Nullable SettingManager settings,
                                      @Nullable SettingContext settingCtx) {
        if (settings != null && targetQueue != null) {
            int rate = settings.get(SettingKey.TRANS_RATE_LIMIT, Integer.class, settingCtx, 2);
            targetQueue.setRateLimit(rate);
        }
    }

    public void updateRateLimit(SettingManager settings, @Nullable SettingContext settingCtx) {
        if (settings != null && queue != null) {
            SettingContext safeCtx = settingCtx != null ? settingCtx : SettingContext.global();
            applyRateLimit(queue, settings, safeCtx);
            Object method = settings.get(SettingKey.TRANSLATION_METHOD, safeCtx);
            boolean concurrent = true;
            if (!safeCtx.isWorkInfo() && SettingDefinitions.isAiTranslation(method)) {
                concurrent = Boolean.TRUE.equals(settings.get(SettingKey.TRANS_PARA_CONCURRENT, Boolean.class, safeCtx, false));
            }
            queue.setConcurrent(concurrent);
        }
    }

    public void schedule(@NonNull String taskKey,
                         long priority,
                         @Nullable String scopeKey,
                         int minPos,
                         int maxPos,
                         @Nullable TaskExecutionCallback callback,
                         @NonNull Runnable action) {
        if (queue != null) {
            queue.enqueue(new TranslationQueue.TranslationTask() {
                private long currentPriority = priority;

                @Override
                public String getKey() {
                    return taskKey;
                }

                @Override
                public long getPriority() {
                    return currentPriority;
                }

                @Override
                public void setPriority(long p) {
                    this.currentPriority = p;
                }

                @Nullable
                @Override
                public String getScopeKey() {
                    return scopeKey;
                }

                @Override
                public int getMinPosition() {
                    return minPos;
                }

                @Override
                public int getMaxPosition() {
                    return maxPos;
                }

                @Override
                public void execute() {
                    if (callback != null) {
                        callback.onExecuting();
                    }
                    action.run();
                }

                @Override
                public void onCancelled() {
                    if (callback != null) {
                        callback.onCancelled();
                    }
                }
            });
        } else {
            if (callback != null) {
                callback.onExecuting();
            }
            action.run();
        }
    }

    public void schedule(@NonNull String taskKey,
                         long priority,
                         @Nullable TaskExecutionCallback callback,
                         @NonNull Runnable action) {
        schedule(taskKey, priority, null, -1, -1, callback, action);
    }

    public void reorderAndPrune(@Nullable String scopeKey,
                                @Nullable TranslationQueue.TaskPruner pruner,
                                @Nullable TranslationQueue.PriorityUpdater priorityUpdater) {
        if (queue != null) {
            queue.reorderAndPrune(scopeKey, pruner, priorityUpdater);
        }
    }

    public void cancelTask(@Nullable String key) {
        if (queue != null && key != null) {
            queue.cancelTask(key);
        }
    }

    public void clearTasks(@Nullable TranslationQueue.TaskFilter filter) {
        if (queue != null && filter != null) {
            queue.clearTasks(filter);
        }
    }

    public void cancelAllTasks() {
        if (queue != null) {
            queue.clearAll();
        }
    }

    public boolean isTaskPendingOrRunning(@Nullable String key) {
        return queue != null && key != null && queue.isTaskPendingOrRunning(key);
    }

    public void notifyTaskFinished(@Nullable String key) {
        if (queue != null && key != null) {
            queue.notifyTaskFinished(key);
        }
    }
}
