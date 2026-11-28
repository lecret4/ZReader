package io.github.lecret4.zreader.reader.ao3;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkHitManager;

/**
 * 阅读器 AO3 Hit 防误触停留追踪器 (ReaderAo3HitTracker)
 * <p>
 * 职责：
 * 1. 绑定 ReaderActivity 的前景生命周期与文档加载状态；
 * 2. 仅当作品处于前景有效阅读累计满 {@link #DEFAULT_DWELL_THRESHOLD_MS} (3 秒) 时才触发 Hit 请求，
 *    过滤用户误点后秒退或未完成阅读的切后台操作；
 * 3. 在 24 小时冷却期内的作品不会启动计时调度；
 * 4. 切换作品 (onNewIntent) 或销毁页面时立即取消待发送任务，杜绝串台与内存泄漏。
 */
public class ReaderAo3HitTracker {

    public static final long DEFAULT_DWELL_THRESHOLD_MS = 3000L;

    interface EligibilityChecker {
        boolean isEligible(@NonNull String workId);
    }

    interface HitDispatcher {
        void dispatchHit(@NonNull String workId);
    }

    interface DelayScheduler {
        void postDelayed(@NonNull Runnable task, long delayMs);
        void removeCallbacks(@NonNull Runnable task);
    }

    interface TimeProvider {
        long nowMs();
    }

    private final EligibilityChecker eligibilityChecker;
    private final HitDispatcher hitDispatcher;
    private final DelayScheduler scheduler;
    private final TimeProvider timeProvider;
    private final long dwellThresholdMs;

    private boolean isForeground = false;
    private boolean isReleased = false;
    @Nullable
    private String trackedWorkId = null;
    private long accumulatedDwellMs = 0L;
    private long foregroundStartMs = -1L;
    private boolean triggeredForCurrentWork = false;
    private long sessionToken = 0L;
    @Nullable
    private Runnable pendingTask = null;

    @NonNull
    public static ReaderAo3HitTracker create(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        Ao3WorkHitManager hitManager = Ao3WorkHitManager.getInstance(appContext);
        Handler mainHandler = createMainHandlerSafely();
        DelayScheduler androidScheduler = new DelayScheduler() {
            @Override
            public void postDelayed(@NonNull Runnable task, long delayMs) {
                if (mainHandler != null) {
                    mainHandler.postDelayed(task, delayMs);
                }
            }

            @Override
            public void removeCallbacks(@NonNull Runnable task) {
                if (mainHandler != null) {
                    mainHandler.removeCallbacks(task);
                }
            }
        };
        return new ReaderAo3HitTracker(
                hitManager::canRecordHit,
                hitManager::triggerHitIfEligible,
                androidScheduler,
                SystemClock::elapsedRealtime,
                DEFAULT_DWELL_THRESHOLD_MS
        );
    }

    ReaderAo3HitTracker(@NonNull EligibilityChecker eligibilityChecker,
                        @NonNull HitDispatcher hitDispatcher,
                        @NonNull DelayScheduler scheduler,
                        @NonNull TimeProvider timeProvider,
                        long dwellThresholdMs) {
        this.eligibilityChecker = eligibilityChecker;
        this.hitDispatcher = hitDispatcher;
        this.scheduler = scheduler;
        this.timeProvider = timeProvider;
        this.dwellThresholdMs = Math.max(0L, dwellThresholdMs);
    }

    /**
     * 在加载新文档前清空当前作品状态并取消未执行的延迟任务。
     */
    public void onWorkCleared() {
        onWorkOpened(null);
    }

    /**
     * 当阅读器完成一篇作品解析绑定时调用。
     */
    public void onWorkOpened(@Nullable String workId) {
        if (isReleased) {
            return;
        }
        cancelPendingTask();
        sessionToken++;
        trackedWorkId = null;
        accumulatedDwellMs = 0L;
        foregroundStartMs = -1L;
        triggeredForCurrentWork = false;

        String cleanId = normalizeWorkId(workId);
        if (cleanId == null || !eligibilityChecker.isEligible(cleanId)) {
            return;
        }

        trackedWorkId = cleanId;
        if (isForeground) {
            scheduleRemainingDwell();
        }
    }

    public void onResumed() {
        if (isReleased) {
            return;
        }
        isForeground = true;
        if (trackedWorkId != null && !triggeredForCurrentWork && pendingTask == null) {
            scheduleRemainingDwell();
        }
    }

    public void onPaused() {
        if (isForeground && foregroundStartMs >= 0L) {
            long elapsed = Math.max(0L, timeProvider.nowMs() - foregroundStartMs);
            accumulatedDwellMs += elapsed;
        }
        isForeground = false;
        foregroundStartMs = -1L;
        cancelPendingTask();
    }

    public void release() {
        isReleased = true;
        isForeground = false;
        trackedWorkId = null;
        foregroundStartMs = -1L;
        sessionToken++;
        cancelPendingTask();
    }

    private void scheduleRemainingDwell() {
        if (isReleased || !isForeground || trackedWorkId == null || triggeredForCurrentWork) {
            return;
        }
        cancelPendingTask();
        long remainingMs = Math.max(0L, dwellThresholdMs - accumulatedDwellMs);
        foregroundStartMs = timeProvider.nowMs();
        final long expectedToken = sessionToken;
        final String targetWorkId = trackedWorkId;
        Runnable task = () -> {
            if (isReleased || !isForeground || triggeredForCurrentWork || expectedToken != sessionToken) {
                return;
            }
            if (!targetWorkId.equals(trackedWorkId)) {
                return;
            }
            triggeredForCurrentWork = true;
            pendingTask = null;
            foregroundStartMs = -1L;
            accumulatedDwellMs = dwellThresholdMs;
            hitDispatcher.dispatchHit(targetWorkId);
        };
        pendingTask = task;
        scheduler.postDelayed(task, remainingMs);
    }

    private void cancelPendingTask() {
        if (pendingTask != null) {
            scheduler.removeCallbacks(pendingTask);
            pendingTask = null;
        }
    }

    @Nullable
    private static String normalizeWorkId(@Nullable String workId) {
        if (workId == null) {
            return null;
        }
        String trimmed = workId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Nullable
    private static Handler createMainHandlerSafely() {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null) {
                return new Handler(mainLooper);
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
