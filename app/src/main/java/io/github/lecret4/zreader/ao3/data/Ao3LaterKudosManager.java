package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3RateLimiter;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * AO3 稍后再赞队列与后台静默重试中枢 (Ao3LaterKudosManager)
 * <p>
 * 职责：
 * 1. 管理所有失败的点赞请求队列，严格按 workId 去重，持久化全部委托 IStorageService；
 * 2. 队列排序规范（LIFO）：空闲时新失败或重复入队项插入队列最前方（index 0）；
 *    若后台「全部重试」任务正在运行，则新失败或重复入队项直接插进当前执行/刚处理项的下一位；
 * 3. 后台静默「全部重试」循环任务：严格遵守后端点赞冷却速率限制，支持多轮循环直到队列清空、
 *    用户手动停止或连续失败满 5 次自动终止并 Toast 提示；
 *    - 点赞成功：出队 + Toast 提示成功点赞了某篇作品；
 *    - 已经点过赞：静默出队（不弹 Toast）；
 *    - 点赞失败：保留在队列并静默跳过执行下一篇；
 * 4. 支持单条取消、单条立即重试、全部清空与状态变更实时广播。
 */
public class Ao3LaterKudosManager {

    private static final String TAG = "Ao3LaterKudosManager";
    public static final int MAX_CONSECUTIVE_FAILURES = 5;
    private static final long DEFAULT_NO_COOLDOWN_YIELD_MS = 1000L;

    public interface OnLaterKudosChangeListener {
        void onLaterKudosChanged();
    }

    public interface SingleRetryCallback {
        void onCompleted(@NonNull Ao3KudosResult result);
    }

    interface KudosApiDelegate {
        void postKudos(@NonNull String workId, boolean allowInteractiveSolver, @NonNull Ao3ApiService.Callback<Ao3KudosResult> callback);
    }

    interface CooldownPolicy {
        long getRemainingCooldownMs();
        long getNoCooldownFailureYieldMs();
        boolean isExternalKudosInFlight();
    }

    interface UiNotifier {
        void showToast(@NonNull UiText message);
        void markKudoed(@NonNull String workId);
    }

    private static volatile Ao3LaterKudosManager sInstance;

    private static final ExecutorService BATCH_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "LaterKudos-BatchWorker");
        t.setDaemon(true);
        return t;
    });

    @Nullable
    private final Context appContext;
    @Nullable
    private final IStorageService storage;
    private final KudosApiDelegate apiDelegate;
    private final CooldownPolicy cooldownPolicy;
    private final UiNotifier notifier;

    private final Object lock = new Object();
    private final ReentrantLock batchWaitLock = new ReentrantLock();
    private final Condition batchWaitCondition = batchWaitLock.newCondition();

    private final List<LaterKudosItem> queue = new ArrayList<>();
    private final Set<String> singleRetryingWorkIds = new HashSet<>();
    private final Set<String> attemptedInCurrentRound = new HashSet<>();
    private final List<OnLaterKudosChangeListener> listeners = new CopyOnWriteArrayList<>();

    private final AtomicLong batchGeneration = new AtomicLong(0L);

    private volatile boolean isBatchRetrying = false;
    @Nullable
    private volatile String currentBatchWorkId = null;
    @Nullable
    private volatile String lastBatchProcessedWorkId = null;
    private int consecutiveFailures = 0;

    public static Ao3LaterKudosManager getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (Ao3LaterKudosManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3LaterKudosManager(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3LaterKudosManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.storage = StorageManager.getInstance(this.appContext);
        this.apiDelegate = (workId, allowInteractiveSolver, callback) ->
                Ao3DataManager.getInstance(appContext).postKudos(workId, null, null, allowInteractiveSolver, callback);
        this.cooldownPolicy = new CooldownPolicy() {
            @Override
            public long getRemainingCooldownMs() {
                return Math.max(
                        Ao3RateLimiter.getRemainingKudosCooldownMs(appContext),
                        Ao3RateLimiter.getRemainingCircuitBreakerMs()
                );
            }

            @Override
            public long getNoCooldownFailureYieldMs() {
                return DEFAULT_NO_COOLDOWN_YIELD_MS;
            }

            @Override
            public boolean isExternalKudosInFlight() {
                return appContext != null && Ao3RealApiService.getInstance(appContext).isAnyKudosInProgress();
            }
        };
        this.notifier = new UiNotifier() {
            @Override
            public void showToast(@NonNull UiText message) {
                postToast(message.resolve(appContext));
            }

            @Override
            public void markKudoed(@NonNull String workId) {
                Ao3WorkKudosManager.getInstance(appContext).markKudoed(workId);
            }
        };
        loadFromStorage();
    }

    Ao3LaterKudosManager(@Nullable IStorageService storage,
                         @NonNull KudosApiDelegate apiDelegate,
                         @NonNull CooldownPolicy cooldownPolicy,
                         @NonNull UiNotifier notifier) {
        this.appContext = null;
        this.storage = storage;
        this.apiDelegate = apiDelegate;
        this.cooldownPolicy = cooldownPolicy;
        this.notifier = notifier;
        loadFromStorage();
    }

    @NonNull
    static Ao3LaterKudosManager createForTesting(@Nullable IStorageService storage,
                                                 @NonNull KudosApiDelegate apiDelegate,
                                                 @NonNull CooldownPolicy cooldownPolicy,
                                                 @NonNull UiNotifier notifier) {
        return new Ao3LaterKudosManager(storage, apiDelegate, cooldownPolicy, notifier);
    }

    public void addListener(@Nullable OnLaterKudosChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnLaterKudosChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyChanged() {
        for (OnLaterKudosChangeListener listener : listeners) {
            try {
                listener.onLaterKudosChanged();
            } catch (Throwable ignored) {}
        }
    }

    /**
     * 解析手动点赞失败时的用户 Toast 提示：冷却限流提示剩余秒数，其它失败统一提示移至稍后再赞。
     */
    @NonNull
    public static UiText resolveManualFailureToast(@Nullable Ao3KudosResult result) {
        if (result != null && result.getStatus() == Ao3KudosResult.Status.RATE_LIMITED
                && !result.getMessage().isEmpty()) {
            return result.getMessage();
        }
        return UiText.res(R.string.ao3_kudos_failed_moved_later_toast);
    }

    /**
     * 将失败的点赞请求入队（自动去重 + 提前位置 / 运行中插队至下一位）。
     */
    public void enqueueFailed(@Nullable String workId,
                              @Nullable String workTitle,
                              @Nullable String author,
                              @Nullable String errorMessage) {
        String cleanId = normalizeId(workId);
        if (cleanId == null) return;
        if (Ao3WorkKudosManager.getInstance(appContext).isKudoed(cleanId)) {
            return;
        }

        MetadataHint hint = resolveMetadataHint(cleanId, workTitle, author);
        long now = System.currentTimeMillis();
        String fallbackErr = (appContext != null)
                ? appContext.getString(R.string.later_kudos_err_not_delivered)
                : "Kudos request not delivered";
        String cleanError = (errorMessage != null && !errorMessage.trim().isEmpty())
                ? errorMessage.trim()
                : fallbackErr;

        synchronized (lock) {
            LaterKudosItem existing = removeLocked(cleanId);
            long enqueuedAt = (existing != null) ? existing.getEnqueuedAt() : now;
            String finalTitle = choosePreferredTitle(cleanId, hint.title, existing, appContext);
            String finalAuthor = choosePreferredAuthor(hint.author, existing);
            LaterKudosItem updated = new LaterKudosItem(cleanId, finalTitle, finalAuthor, cleanError, enqueuedAt, now);

            int insertIdx = 0;
            if (isBatchRetrying) {
                String anchorId = (currentBatchWorkId != null) ? currentBatchWorkId : lastBatchProcessedWorkId;
                if (anchorId != null) {
                    int anchorIdx = indexOfLocked(anchorId);
                    if (anchorIdx >= 0) {
                        insertIdx = anchorIdx + 1;
                    }
                }
                if (!cleanId.equals(currentBatchWorkId)) {
                    attemptedInCurrentRound.remove(cleanId);
                }
            }
            queue.add(Math.min(insertIdx, queue.size()), updated);
            scheduleSaveLocked();
        }
        notifyChanged();
    }

    /**
     * 从“稍后再赞”中移除指定作品。
     */
    public boolean removeByWorkId(@Nullable String workId) {
        String cleanId = normalizeId(workId);
        if (cleanId == null) return false;

        boolean removed;
        synchronized (lock) {
            removed = (removeLocked(cleanId) != null);
            attemptedInCurrentRound.remove(cleanId);
            if (removed) {
                if (queue.isEmpty() && isBatchRetrying) {
                    isBatchRetrying = false;
                    currentBatchWorkId = null;
                    batchGeneration.incrementAndGet();
                    signalBatchWait();
                }
                scheduleSaveLocked();
            }
        }
        if (removed) {
            notifyChanged();
        }
        return removed;
    }

    /**
     * 清空全部“稍后再赞”队列（若后台任务正在执行，同时停止后台任务）。
     */
    public void clearAll() {
        boolean hadItemsOrRunning;
        synchronized (lock) {
            hadItemsOrRunning = !queue.isEmpty() || isBatchRetrying;
            queue.clear();
            attemptedInCurrentRound.clear();
            isBatchRetrying = false;
            currentBatchWorkId = null;
            lastBatchProcessedWorkId = null;
            consecutiveFailures = 0;
            batchGeneration.incrementAndGet();
            scheduleSaveLocked();
        }
        signalBatchWait();
        if (hadItemsOrRunning) {
            notifyChanged();
        }
    }

    @NonNull
    public List<LaterKudosItem> getQueueSnapshot() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(queue));
        }
    }

    public int getCount() {
        synchronized (lock) {
            return queue.size();
        }
    }

    public boolean isEmpty() {
        synchronized (lock) {
            return queue.isEmpty();
        }
    }

    public boolean isBatchRetrying() {
        return isBatchRetrying;
    }

    public boolean isItemRetrying(@Nullable String workId) {
        String cleanId = normalizeId(workId);
        if (cleanId == null) return false;
        if (cleanId.equals(currentBatchWorkId)) {
            return true;
        }
        synchronized (lock) {
            return singleRetryingWorkIds.contains(cleanId);
        }
    }

    /**
     * 单条手动重试。遵守后端统一速率限制，处于冷却期时直接提示并保留在队列中。
     */
    public void retrySingle(@Nullable String workId, @Nullable SingleRetryCallback callback) {
        String cleanId = normalizeId(workId);
        if (cleanId == null) return;

        final String targetTitle;
        synchronized (lock) {
            LaterKudosItem item = findLocked(cleanId);
            if (item == null) return;
            if (cleanId.equals(currentBatchWorkId) || singleRetryingWorkIds.contains(cleanId)) {
                return;
            }
            singleRetryingWorkIds.add(cleanId);
            targetTitle = item.getWorkTitle();
        }
        notifyChanged();

        apiDelegate.postKudos(cleanId, true, new Ao3ApiService.Callback<Ao3KudosResult>() {
            @Override
            public void onSuccess(Ao3KudosResult result) {
                handleSingleResult(cleanId, targetTitle, result, null, callback);
            }

            @Override
            public void onError(Throwable error) {
                handleSingleResult(cleanId, targetTitle, null, error, callback);
            }
        });
    }

    private void handleSingleResult(@NonNull String workId,
                                    @NonNull String fallbackTitle,
                                    @Nullable Ao3KudosResult rawResult,
                                    @Nullable Throwable error,
                                    @Nullable SingleRetryCallback callback) {
        Ao3KudosResult result = rawResult;
        if (result == null) {
            UiText msg = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                    ? UiText.raw(error.getMessage().trim())
                    : UiText.res(R.string.ao3_err_network_connect_failed);
            result = new Ao3KudosResult(Ao3KudosResult.Status.ERROR, msg);
        }

        String displayTitle = fallbackTitle;
        synchronized (lock) {
            singleRetryingWorkIds.remove(workId);
            LaterKudosItem existing = findLocked(workId);
            if (existing != null) {
                displayTitle = existing.getWorkTitle();
            }

            if (result.getStatus() == Ao3KudosResult.Status.SUCCESS
                    || result.getStatus() == Ao3KudosResult.Status.ALREADY_GIVEN) {
                removeLocked(workId);
                attemptedInCurrentRound.remove(workId);
                if (queue.isEmpty() && isBatchRetrying) {
                    isBatchRetrying = false;
                    currentBatchWorkId = null;
                    batchGeneration.incrementAndGet();
                    signalBatchWait();
                }
                scheduleSaveLocked();
            } else {
                updateErrorLocked(workId, result.getMessage().resolveOrNullContext(appContext));
                scheduleSaveLocked();
            }
        }

        if (result.getStatus() == Ao3KudosResult.Status.SUCCESS) {
            notifier.markKudoed(workId);
            notifier.showToast(UiText.res(R.string.later_kudos_toast_success_work, displayTitle));
        } else if (result.getStatus() == Ao3KudosResult.Status.ALREADY_GIVEN) {
            notifier.markKudoed(workId);
            notifier.showToast(UiText.res(R.string.ao3_kudos_already_given_toast));
        } else {
            notifier.showToast(result.getMessage());
        }

        notifyChanged();
        if (callback != null) {
            callback.onCompleted(result);
        }
    }

    /**
     * 启动后台静默「全部重试」循环任务。
     *
     * @return true 表示成功启动；false 表示队列为空或已在运行中
     */
    public boolean startBatchRetry() {
        final long gen;
        synchronized (lock) {
            if (queue.isEmpty() || isBatchRetrying) {
                return false;
            }
            isBatchRetrying = true;
            currentBatchWorkId = null;
            lastBatchProcessedWorkId = null;
            consecutiveFailures = 0;
            attemptedInCurrentRound.clear();
            gen = batchGeneration.incrementAndGet();
        }
        notifyChanged();
        BATCH_EXECUTOR.execute(() -> runBatchRetryLoop(gen));
        return true;
    }

    /**
     * 立即停止后台「全部重试」循环任务。
     */
    public void stopBatchRetry() {
        boolean wasRunning;
        synchronized (lock) {
            wasRunning = isBatchRetrying;
            isBatchRetrying = false;
            currentBatchWorkId = null;
            batchGeneration.incrementAndGet();
        }
        signalBatchWait();
        if (wasRunning) {
            notifyChanged();
        }
    }

    private void runBatchRetryLoop(long gen) {
        boolean lastAttemptHadNoCooldown = false;

        while (isBatchActive(gen)) {
            LaterKudosItem peekNext;
            synchronized (lock) {
                if (!isBatchActive(gen) || queue.isEmpty()) {
                    finishBatchLocked(gen);
                    break;
                }
                peekNext = pickNextForBatchLocked();
                if (peekNext == null) {
                    attemptedInCurrentRound.clear();
                    peekNext = pickNextForBatchLocked();
                }
                if (peekNext == null) {
                    finishBatchLocked(gen);
                    break;
                }
            }

            awaitReadyForBatchAttempt(gen, lastAttemptHadNoCooldown);

            if (!isBatchActive(gen)) {
                break;
            }

            // 冷却等待结束后重新取队头可重试项（兼容等待期间用户手动点赞失败插队到下一位）
            LaterKudosItem itemToRun;
            synchronized (lock) {
                if (!isBatchActive(gen) || queue.isEmpty()) {
                    finishBatchLocked(gen);
                    break;
                }
                itemToRun = pickNextForBatchLocked();
                if (itemToRun == null) {
                    attemptedInCurrentRound.clear();
                    itemToRun = pickNextForBatchLocked();
                }
                if (itemToRun == null) {
                    finishBatchLocked(gen);
                    break;
                }
                currentBatchWorkId = itemToRun.getWorkId();
            }
            notifyChanged();

            final String targetWorkId = itemToRun.getWorkId();
            final String targetTitle = itemToRun.getWorkTitle();
            Ao3KudosResult result = executeKudosSync(targetWorkId, false);

            long cooldownAfter = Math.max(0L, cooldownPolicy.getRemainingCooldownMs());
            lastAttemptHadNoCooldown = (cooldownAfter <= 0L);

            boolean shouldToastSuccess = false;
            boolean shouldToastAbort = false;
            boolean shouldNotifyKudoed = false;

            synchronized (lock) {
                if (!isBatchActive(gen)) {
                    currentBatchWorkId = null;
                    break;
                }
                currentBatchWorkId = null;
                lastBatchProcessedWorkId = targetWorkId;

                Ao3KudosResult.Status status = (result != null) ? result.getStatus() : Ao3KudosResult.Status.ERROR;
                if (status == Ao3KudosResult.Status.SUCCESS) {
                    consecutiveFailures = 0;
                    removeLocked(targetWorkId);
                    attemptedInCurrentRound.remove(targetWorkId);
                    shouldToastSuccess = true;
                    shouldNotifyKudoed = true;
                    scheduleSaveLocked();
                } else if (status == Ao3KudosResult.Status.ALREADY_GIVEN) {
                    consecutiveFailures = 0;
                    removeLocked(targetWorkId);
                    attemptedInCurrentRound.remove(targetWorkId);
                    shouldNotifyKudoed = true;
                    scheduleSaveLocked();
                } else {
                    consecutiveFailures++;
                    String resolvedMsg = (result != null) ? result.getMessage().resolveOrNullContext(appContext).trim() : "";
                    String fallbackFail = (appContext != null)
                            ? appContext.getString(R.string.later_kudos_err_generic)
                            : "Kudos failed";
                    String errMsg = !resolvedMsg.isEmpty() ? resolvedMsg : fallbackFail;
                    updateErrorLocked(targetWorkId, errMsg);
                    attemptedInCurrentRound.add(targetWorkId);
                    scheduleSaveLocked();
                    if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                        finishBatchLocked(gen);
                        shouldToastAbort = true;
                    }
                }

                if (isBatchRetrying && queue.isEmpty()) {
                    finishBatchLocked(gen);
                }
            }

            if (shouldNotifyKudoed) {
                notifier.markKudoed(targetWorkId);
            }
            if (shouldToastSuccess) {
                notifier.showToast(UiText.res(R.string.later_kudos_toast_success_work, targetTitle));
            }
            if (shouldToastAbort) {
                notifier.showToast(UiText.res(R.string.later_kudos_toast_batch_aborted, MAX_CONSECUTIVE_FAILURES));
                notifyChanged();
                break;
            }
            notifyChanged();
        }

        // 确保退出循环时状态清理并通知监听者
        boolean changedOnExit = false;
        synchronized (lock) {
            if (batchGeneration.get() == gen && isBatchRetrying) {
                finishBatchLocked(gen);
                changedOnExit = true;
            }
        }
        if (changedOnExit) {
            notifyChanged();
        }
    }

    private void awaitReadyForBatchAttempt(long gen, boolean lastAttemptHadNoCooldown) {
        if (lastAttemptHadNoCooldown && Math.max(0L, cooldownPolicy.getRemainingCooldownMs()) <= 0L) {
            awaitFixedDuration(gen, cooldownPolicy.getNoCooldownFailureYieldMs());
        }
        while (isBatchActive(gen)) {
            long remainingWaitMs = Math.max(0L, cooldownPolicy.getRemainingCooldownMs());
            if (remainingWaitMs > 0L) {
                awaitBatchCooldown(gen);
                continue;
            }
            if (cooldownPolicy.isExternalKudosInFlight()) {
                awaitFixedDuration(gen, 200L);
                continue;
            }
            break;
        }
    }

    private void awaitBatchCooldown(long gen) {
        while (isBatchActive(gen)) {
            long remainingMs = Math.max(0L, cooldownPolicy.getRemainingCooldownMs());
            if (remainingMs <= 0L) {
                return;
            }
            long stepMs = Math.min(remainingMs, 1000L);
            awaitFixedDuration(gen, stepMs);
        }
    }

    private void awaitFixedDuration(long gen, long durationMs) {
        if (durationMs <= 0L || !isBatchActive(gen)) return;
        batchWaitLock.lock();
        try {
            if (isBatchActive(gen)) {
                batchWaitCondition.await(durationMs, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            batchWaitLock.unlock();
        }
    }

    private void signalBatchWait() {
        batchWaitLock.lock();
        try {
            batchWaitCondition.signalAll();
        } finally {
            batchWaitLock.unlock();
        }
    }

    @Nullable
    private Ao3KudosResult executeKudosSync(@NonNull String workId, boolean allowInteractiveSolver) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Ao3KudosResult> ref = new AtomicReference<>();
        try {
            apiDelegate.postKudos(workId, allowInteractiveSolver, new Ao3ApiService.Callback<Ao3KudosResult>() {
                @Override
                public void onSuccess(Ao3KudosResult result) {
                    ref.set(result);
                    latch.countDown();
                }

                @Override
                public void onError(Throwable error) {
                    UiText msg = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                            ? UiText.raw(error.getMessage().trim())
                            : UiText.res(R.string.ao3_err_network_connect_failed);
                    ref.set(new Ao3KudosResult(Ao3KudosResult.Status.ERROR, msg));
                    latch.countDown();
                }
            });
            latch.await(90, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Ao3KudosResult(Ao3KudosResult.Status.ERROR, UiText.res(R.string.later_kudos_err_interrupted));
        }
        Ao3KudosResult res = ref.get();
        return (res != null) ? res : new Ao3KudosResult(Ao3KudosResult.Status.ERROR, UiText.res(R.string.later_kudos_err_timeout));
    }

    private boolean isBatchActive(long gen) {
        return isBatchRetrying && batchGeneration.get() == gen;
    }

    private void finishBatchLocked(long gen) {
        if (batchGeneration.get() == gen) {
            isBatchRetrying = false;
            currentBatchWorkId = null;
            batchGeneration.incrementAndGet();
        }
    }

    @Nullable
    private LaterKudosItem pickNextForBatchLocked() {
        for (LaterKudosItem item : queue) {
            if (item != null && !attemptedInCurrentRound.contains(item.getWorkId())) {
                return item;
            }
        }
        return null;
    }

    @Nullable
    private LaterKudosItem findLocked(@NonNull String workId) {
        for (LaterKudosItem item : queue) {
            if (item != null && workId.equals(item.getWorkId())) {
                return item;
            }
        }
        return null;
    }

    private int indexOfLocked(@NonNull String workId) {
        for (int i = 0; i < queue.size(); i++) {
            LaterKudosItem item = queue.get(i);
            if (item != null && workId.equals(item.getWorkId())) {
                return i;
            }
        }
        return -1;
    }

    @Nullable
    private LaterKudosItem removeLocked(@NonNull String workId) {
        for (int i = 0; i < queue.size(); i++) {
            LaterKudosItem item = queue.get(i);
            if (item != null && workId.equals(item.getWorkId())) {
                return queue.remove(i);
            }
        }
        return null;
    }

    private void updateErrorLocked(@NonNull String workId, @Nullable String errorMessage) {
        int idx = indexOfLocked(workId);
        if (idx >= 0) {
            LaterKudosItem current = queue.get(idx);
            queue.set(idx, current.withUpdatedError(errorMessage, System.currentTimeMillis()));
        }
    }

    private static final class MetadataHint {
        @Nullable final String title;
        @Nullable final String author;

        MetadataHint(@Nullable String title, @Nullable String author) {
            this.title = title;
            this.author = author;
        }
    }

    @NonNull
    private MetadataHint resolveMetadataHint(@NonNull String workId,
                                             @Nullable String explicitTitle,
                                             @Nullable String explicitAuthor) {
        String title = (explicitTitle != null && !explicitTitle.trim().isEmpty()) ? explicitTitle.trim() : null;
        String author = (explicitAuthor != null && !explicitAuthor.trim().isEmpty()) ? explicitAuthor.trim() : null;

        if (appContext != null && (title == null || author == null)) {
            try {
                ShelfBook sb = ShelfManager.getInstance(appContext).findBookByAo3WorkId(workId);
                if (sb != null) {
                    if (title == null) {
                        String sbTitle = sb.getDisplayTitle();
                        if (sbTitle != null && !sbTitle.trim().isEmpty()) {
                            title = sbTitle.trim();
                        }
                    }
                    if (author == null && sb.getAo3Author() != null && !sb.getAo3Author().trim().isEmpty()) {
                        author = sb.getAo3Author().trim();
                    }
                }
            } catch (Throwable ignored) {}

            if (title == null || author == null) {
                try {
                    List<FootprintBook> footprints = FootprintManager.getInstance(appContext).getAllFootprints();
                    for (FootprintBook fb : footprints) {
                        if (fb != null && workId.equals(fb.getAo3WorkId())) {
                            if (title == null) {
                                String fbTitle = fb.getDisplayTitle();
                                if (fbTitle != null && !fbTitle.trim().isEmpty()) {
                                    title = fbTitle.trim();
                                }
                            }
                            if (author == null && fb.getAo3Author() != null && !fb.getAo3Author().trim().isEmpty()) {
                                author = fb.getAo3Author().trim();
                            }
                            break;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        return new MetadataHint(title, author);
    }

    @NonNull
    private static String choosePreferredTitle(@NonNull String workId,
                                               @Nullable String incomingTitle,
                                               @Nullable LaterKudosItem existing,
                                               @Nullable Context context) {
        String fallback = (context != null)
                ? context.getString(R.string.ao3_work_id_title_fallback, workId)
                : ("AO3 Work #" + workId);
        if (incomingTitle != null && !incomingTitle.trim().isEmpty() && !incomingTitle.trim().equals(fallback)) {
            return incomingTitle.trim();
        }
        if (existing != null && !existing.getWorkTitle().trim().isEmpty() && !existing.getWorkTitle().trim().equals(fallback)) {
            return existing.getWorkTitle();
        }
        return (incomingTitle != null && !incomingTitle.trim().isEmpty()) ? incomingTitle.trim() : fallback;
    }

    @Nullable
    private static String choosePreferredAuthor(@Nullable String incomingAuthor,
                                                @Nullable LaterKudosItem existing) {
        if (incomingAuthor != null && !incomingAuthor.trim().isEmpty()) {
            return incomingAuthor.trim();
        }
        return (existing != null) ? existing.getAuthor() : null;
    }

    @Nullable
    private static String normalizeId(@Nullable String workId) {
        if (workId == null) return null;
        String trimmed = workId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void postToast(@NonNull String message) {
        if (appContext == null) return;
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null) {
                new Handler(mainLooper).post(() ->
                        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show());
            }
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // JSON 原子化本地持久化 (统一委托给 IStorageService)
    // =========================================================================

    private void loadFromStorage() {
        if (storage == null) return;
        String raw = storage.loadLaterKudosJson();
        if (raw == null || raw.trim().isEmpty()) return;

        try {
            JSONArray arr = new JSONArray(raw.trim());
            List<LaterKudosItem> loaded = new ArrayList<>();
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                LaterKudosItem item = LaterKudosItem.fromJson(obj);
                if (item != null && seenIds.add(item.getWorkId())) {
                    loaded.add(item);
                }
            }
            synchronized (lock) {
                queue.clear();
                queue.addAll(loaded);
            }
        } catch (Throwable e) {
            safeLogE(TAG, "Failed to load later_kudos.json", e);
        }
    }

    private void scheduleSaveLocked() {
        if (storage == null) return;
        String jsonText = serializeQueueLocked();
        if (jsonText != null) {
            storage.saveLaterKudosJsonAsync(jsonText);
        }
    }

    public void flushSaveToDisk() {
        if (storage == null) return;
        String jsonText;
        synchronized (lock) {
            jsonText = serializeQueueLocked();
        }
        if (jsonText != null) {
            storage.saveLaterKudosJsonSync(jsonText);
        }
        storage.flushAllFilesSync();
    }

    @Nullable
    private String serializeQueueLocked() {
        try {
            JSONArray arr = new JSONArray();
            for (LaterKudosItem item : queue) {
                if (item != null) {
                    arr.put(item.toJson());
                }
            }
            return arr.toString();
        } catch (Throwable e) {
            safeLogE(TAG, "Failed to serialize later_kudos.json", e);
            return null;
        }
    }

    private static void safeLogE(String tag, String msg, @Nullable Throwable t) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_later_kudos_data), UiText.raw(msg), t);
        } catch (Throwable ignored) {}
        try {
            if (t != null) Log.e(tag, msg, t);
            else Log.e(tag, msg);
        } catch (Throwable ignored) {}
    }
}
