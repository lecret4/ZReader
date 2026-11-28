package io.github.lecret4.zreader.translation.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.translation.scheduler.TranslationScheduler;
import io.github.lecret4.zreader.util.AppServices;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 批量翻译派生子请求的队列限流分发辅助类。
 * <p>
 * 供远程机器翻译聚合与 AI 结构化聚合共用：确保聚合降级、补孔或二分拆半派生的所有子请求
 * 均通过 {@link TranslationQueue} 受控排队、遵守速率限制与串行/并发策略，并支持作用域取消。
 */
final class RateLimitedBatchDispatcher {

    private static final AtomicLong SUB_TASK_SEQ = new AtomicLong(0);

    private RateLimitedBatchDispatcher() {}

    static final class Context {
        final TranslationQueue queue;
        @Nullable
        final String parentTaskKey;
        @Nullable
        final TranslationRepository repository;
        final long startClearGeneration;
        final AtomicBoolean initialTokenAvailable;
        final AtomicBoolean aborted = new AtomicBoolean(false);

        Context(@NonNull TranslationQueue queue,
                @Nullable String parentTaskKey,
                @Nullable TranslationRepository repository,
                long startClearGeneration) {
            this.queue = queue;
            this.parentTaskKey = parentTaskKey;
            this.repository = repository;
            this.startClearGeneration = startClearGeneration;
            this.initialTokenAvailable = new AtomicBoolean(parentTaskKey != null);
        }

        boolean consumeInitialToken() {
            return initialTokenAvailable.compareAndSet(true, false);
        }

        void abort() {
            aborted.set(true);
        }

        boolean isAborted() {
            if (aborted.get()) {
                return true;
            }
            return repository != null && repository.getClearGeneration() != startClearGeneration;
        }
    }

    @NonNull
    static Context createContext(@Nullable TranslationQueue customQueue,
                                 @Nullable SettingContext settingCtx) {
        TranslationQueue queue = customQueue != null ? customQueue : TranslationQueue.getInstance();
        if (customQueue == null) {
            TranslationScheduler.applyRateLimit(queue, AppServices.getSettingManager(), settingCtx);
        }
        TranslationRepository repo = AppServices.getTranslationRepository();
        long clearGen = (repo != null) ? repo.getClearGeneration() : 0L;
        return new Context(queue, queue.getCurrentDispatchingTaskKey(), repo, clearGen);
    }

    private static String cancelledMsg() {
        return UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
    }

    private static String enqueueFailedMsg() {
        return UiText.res(R.string.trans_err_enqueue_failed).resolveOrNullContext(null);
    }

    static void dispatchTranslate(@NonNull Context ctx,
                                  @NonNull ITranslationService delegate,
                                  @NonNull String subTaskPrefix,
                                  @Nullable SettingContext settingCtx,
                                  @Nullable Language sourceLang,
                                  @NonNull Language targetLang,
                                  @NonNull String text,
                                  @Nullable String contextText,
                                  @Nullable String systemPrompt,
                                  @NonNull TranslationCallback<String> callback) {
        if (ctx.isAborted()) {
            String msg = cancelledMsg();
            callback.onError(msg, new CancellationException(msg));
            return;
        }
        if (ctx.consumeInitialToken()) {
            delegate.translate(settingCtx, sourceLang, targetLang, text, contextText, systemPrompt,
                    new TranslationCallback<String>() {
                        @Override
                        public void onSuccess(String result) {
                            if (ctx.isAborted()) {
                                String msg = cancelledMsg();
                                callback.onError(msg, new CancellationException(msg));
                            } else {
                                callback.onSuccess(result);
                            }
                        }

                        @Override
                        public void onError(String error, Throwable throwable) {
                            callback.onError(error, throwable);
                        }
                    });
            return;
        }

        String subTaskKey = subTaskPrefix + SUB_TASK_SEQ.incrementAndGet();
        String scopeKey = (settingCtx != null) ? settingCtx.getQueueScopeKey() : "";
        AtomicBoolean completed = new AtomicBoolean(false);

        TranslationQueue.TranslationTask task = new TranslationQueue.TranslationTask() {
            private long priority = TranslationCoordinator.PRIORITY_IMMEDIATE;

            @Override
            public String getKey() {
                return subTaskKey;
            }

            @Override
            public long getPriority() {
                return priority;
            }

            @Override
            public void setPriority(long priority) {
                this.priority = priority;
            }

            @Nullable
            @Override
            public String getScopeKey() {
                return scopeKey;
            }

            @Nullable
            @Override
            public String getParentTaskKey() {
                return ctx.parentTaskKey;
            }

            @Override
            public void execute() {
                if (ctx.isAborted()) {
                    if (completed.compareAndSet(false, true)) {
                        ctx.queue.notifyTaskFinished(subTaskKey);
                        String msg = cancelledMsg();
                        callback.onError(msg, new CancellationException(msg));
                    }
                    return;
                }
                delegate.translate(settingCtx, sourceLang, targetLang, text, contextText, systemPrompt,
                        new TranslationCallback<String>() {
                            @Override
                            public void onSuccess(String result) {
                                if (completed.compareAndSet(false, true)) {
                                    ctx.queue.notifyTaskFinished(subTaskKey);
                                    if (ctx.isAborted()) {
                                        String msg = cancelledMsg();
                                        callback.onError(msg, new CancellationException(msg));
                                    } else {
                                        callback.onSuccess(result);
                                    }
                                }
                            }

                            @Override
                            public void onError(String error, Throwable throwable) {
                                if (completed.compareAndSet(false, true)) {
                                    ctx.queue.notifyTaskFinished(subTaskKey);
                                    callback.onError(error, throwable);
                                }
                            }
                        });
            }

            @Override
            public void onCancelled() {
                ctx.abort();
                if (completed.compareAndSet(false, true)) {
                    ctx.queue.notifyTaskFinished(subTaskKey);
                    String msg = cancelledMsg();
                    callback.onError(msg, new CancellationException(msg));
                }
            }
        };

        if (!ctx.queue.enqueue(task)) {
            if (completed.compareAndSet(false, true)) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                        UiText.res(R.string.error_src_batch_dispatch),
                        UiText.res(R.string.trans_err_enqueue_failed));
                callback.onError(enqueueFailedMsg(), null);
            }
        }
    }
}
