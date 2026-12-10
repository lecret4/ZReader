package io.github.lecret4.zreader.ao3.network;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.util.AppServices;

import java.io.IOException;

/**
 * AO3 网络请求速率限制与熔断保护器 (Ao3RateLimiter)
 * 职责：
 * 1. 严格限制向 AO3 域名发起的网络请求频率（默认每秒最多 1 次，即相邻请求间隔至少 1000ms），
 *    从底层物理切断由于上层 UI 连击、高频打字或异常重试循环引发的请求轰炸；
 * 2. 集中管理 HTTP 429 (Too Many Requests) 熔断状态机，收到 429 后自动跳闸并进入全局保护冷却，
 *    在冷却期内立即拒绝新发起的在线请求，杜绝被 AO3/Cloudflare 永久封禁 IP；
 * 3. 管理点赞请求专属冷却计时（按系统设置「每次点赞间隔」，默认 60 秒，最小 30 秒）：
 *    仅在点赞请求真正与 AO3 服务端完成通信并收到响应后开始计算冷却；未抵达服务端的超时/断网不触发冷却。
 */
public class Ao3RateLimiter {

    private static final String TAG = "Ao3RateLimiter";

    /** 严格限制：相邻两次普通请求之间的最小时间间隔 (毫秒) */
    public static final long DEFAULT_MIN_INTERVAL_MS = 1000L;

    /** 点赞专属最小间隔常量 (秒 / 毫秒) */
    public static final int DEFAULT_KUDOS_INTERVAL_SECONDS = 60;
    public static final int MIN_KUDOS_INTERVAL_SECONDS = 30;
    public static final long DEFAULT_KUDOS_INTERVAL_MS = DEFAULT_KUDOS_INTERVAL_SECONDS * 1000L;

    private static final Object LOCK = new Object();
    private static long sMinIntervalMs = DEFAULT_MIN_INTERVAL_MS;
    private static long sLastRequestStartTime = 0;

    // 点赞专属冷却状态（从收到 AO3 服务端响应时刻起算）
    private static final Object KUDOS_LOCK = new Object();
    private static long sLastKudosCommunicationTimeMs = 0L;
    private static boolean sLoadedKudosTimeFromPrefs = false;
    private static volatile long sTestKudosIntervalMs = -1L;

    // 熔断状态控制
    private static volatile long sCircuitBreakerUntil = 0;
    private static volatile UiText sCircuitBreakerReason = null;

    /**
     * 自定义速率限制异常，携带用户友好的冷却提示
     */
    public static class Ao3RateLimitException extends IOException implements Ao3NetworkErrorClassifier.Ao3HasUiText {
        private final long remainingSeconds;
        @Nullable
        private final UiText uiText;

        public Ao3RateLimitException(String message, long remainingSeconds) {
            this(message, remainingSeconds, null);
        }

        public Ao3RateLimitException(String message, long remainingSeconds, @Nullable UiText uiText) {
            super(message);
            this.remainingSeconds = remainingSeconds;
            this.uiText = uiText;
        }

        public long getRemainingSeconds() {
            return remainingSeconds;
        }

        @Override
        @NonNull
        public UiText getUiText() {
            if (uiText != null) {
                return uiText;
            }
            return (getMessage() != null && !getMessage().isEmpty())
                    ? UiText.raw(getMessage())
                    : UiText.res(R.string.ao3_err_rate_limited_default);
        }
    }

    /**
     * 检查当前是否处于熔断冷却期。若是，直接抛出异常拒绝请求。
     */
    public static void checkCircuitBreaker() throws Ao3RateLimitException {
        long remainingMs = getRemainingCircuitBreakerMs();
        if (remainingMs > 0L) {
            long remainingSec = Math.max(1L, (remainingMs + 999L) / 1000L);
            UiText reasonText = (sCircuitBreakerReason != null)
                    ? sCircuitBreakerReason
                    : UiText.res(R.string.ao3_err_rate_limit_reason_default);
            UiText msgText = UiText.res(R.string.ao3_err_circuit_breaker, reasonText, remainingSec);
            String msg = msgText.resolveOrNullContext(AppServices.getLocalizedAppContext());
            throw new Ao3RateLimitException(
                    !msg.isEmpty() ? msg : ("HTTP 429 cooldown: " + remainingSec + "s"),
                    remainingSec,
                    msgText);
        }
    }

    public static long getRemainingCircuitBreakerMs() {
        long now = System.currentTimeMillis();
        long until = sCircuitBreakerUntil;
        return Math.max(0L, until - now);
    }

    private static void safeLogW(String tag, String msg) {
        try {
            Log.w(tag, msg);
        } catch (Throwable ignored) {}
    }

    /**
     * 触发全局熔断
     * @param cooldownDurationMs 冷却时长 (毫秒)
     * @param reason 熔断原因
     */
    public static void tripCircuitBreaker(long cooldownDurationMs, @NonNull UiText reason) {
        long safeDuration = Math.max(5000L, cooldownDurationMs);
        sCircuitBreakerUntil = System.currentTimeMillis() + safeDuration;
        sCircuitBreakerReason = reason;
        safeLogW(TAG, "Circuit breaker tripped for " + (safeDuration / 1000) + "s. Reason: "
                + reason.resolveOrNullContext(AppServices.getLocalizedAppContext()));
    }

    /**
     * 手动重置熔断状态 (测试或网络恢复时可用)
     */
    public static void resetCircuitBreaker() {
        sCircuitBreakerUntil = 0;
        sCircuitBreakerReason = null;
    }

    /**
     * 获取请求通行许可。
     * 阻塞当前工作线程，直到满足每秒最多 1 次的平滑时间间隔。
     * 若被中断或处于熔断期，抛出异常。
     */
    public static void acquirePermit() throws InterruptedException, Ao3RateLimitException {
        checkCircuitBreaker();

        synchronized (LOCK) {
            checkCircuitBreaker();
            long now = System.currentTimeMillis();
            long elapsed = now - sLastRequestStartTime;
            if (elapsed < sMinIntervalMs) {
                long waitTime = sMinIntervalMs - elapsed;
                Thread.sleep(waitTime);
            }
            checkCircuitBreaker();
            sLastRequestStartTime = System.currentTimeMillis();
        }
    }

    /**
     * 获取当前配置的每次点赞最小冷却间隔 (毫秒)。
     */
    public static long getKudosIntervalMs(@Nullable Context context) {
        if (sTestKudosIntervalMs >= 0L) {
            return sTestKudosIntervalMs;
        }
        if (context != null) {
            try {
                Integer seconds = SettingManager.getInstance(context)
                        .get(SettingKey.KUDOS_RETRY_INTERVAL_SECONDS, Integer.class, DEFAULT_KUDOS_INTERVAL_SECONDS);
                int clamped = (seconds != null) ? Math.max(MIN_KUDOS_INTERVAL_SECONDS, seconds) : DEFAULT_KUDOS_INTERVAL_SECONDS;
                return clamped * 1000L;
            } catch (Throwable ignored) {}
        }
        return DEFAULT_KUDOS_INTERVAL_MS;
    }

    private static void ensureLoadedKudosTimeLocked(@Nullable Context context) {
        if (sLoadedKudosTimeFromPrefs || context == null) {
            return;
        }
        try {
            long saved = StorageManager.getInstance(context).loadLastKudosCommunicationTimeMs();
            if (saved > sLastKudosCommunicationTimeMs) {
                sLastKudosCommunicationTimeMs = saved;
            }
            sLoadedKudosTimeFromPrefs = true;
        } catch (Throwable ignored) {}
    }

    /**
     * 记录点赞请求已实际抵达 AO3 服务端并收到响应，从此刻开始计算点赞冷却时间。
     */
    public static void recordKudosCommunication(@Nullable Context context) {
        long now = System.currentTimeMillis();
        synchronized (KUDOS_LOCK) {
            sLastKudosCommunicationTimeMs = now;
            sLoadedKudosTimeFromPrefs = true;
            if (context != null) {
                try {
                    StorageManager.getInstance(context).saveLastKudosCommunicationTimeMs(now);
                } catch (Throwable ignored) {}
            }
        }
    }

    public static void recordKudosCommunication() {
        recordKudosCommunication(null);
    }

    /**
     * 获取当前点赞冷却剩余毫秒数；0 表示立即可发起点赞请求。
     */
    public static long getRemainingKudosCooldownMs(@Nullable Context context) {
        long intervalMs = getKudosIntervalMs(context);
        if (intervalMs <= 0L) {
            return 0L;
        }
        synchronized (KUDOS_LOCK) {
            ensureLoadedKudosTimeLocked(context);
            if (sLastKudosCommunicationTimeMs <= 0L) {
                return 0L;
            }
            long now = System.currentTimeMillis();
            if (now < sLastKudosCommunicationTimeMs) {
                // 系统时钟回拨保护
                sLastKudosCommunicationTimeMs = 0L;
                return 0L;
            }
            long elapsed = now - sLastKudosCommunicationTimeMs;
            return Math.max(0L, intervalMs - elapsed);
        }
    }

    /**
     * 校验点赞请求速率限制与全局熔断；处于冷却期时立即抛出 Ao3RateLimitException（不阻塞）。
     */
    public static void checkKudosCooldown(@Nullable Context context) throws Ao3RateLimitException {
        checkCircuitBreaker();
        long remainingMs = getRemainingKudosCooldownMs(context);
        if (remainingMs > 0L) {
            long remainingSec = Math.max(1L, (remainingMs + 999L) / 1000L);
            io.github.lecret4.zreader.common.text.UiText msgText =
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_err_kudos_too_fast, remainingSec);
            String msg = msgText.resolveOrNullContext(context);
            throw new Ao3RateLimitException(msg.isEmpty() ? ("Rate limited: " + remainingSec + "s") : msg, remainingSec, msgText);
        }
    }

    /**
     * 允许在单元测试中临时调整间隔
     */
    public static void setMinIntervalMsForTesting(long intervalMs) {
        sMinIntervalMs = intervalMs;
    }

    public static void resetIntervalForTesting() {
        sMinIntervalMs = DEFAULT_MIN_INTERVAL_MS;
        sLastRequestStartTime = 0;
    }

    public static void setKudosIntervalMsForTesting(long intervalMs) {
        sTestKudosIntervalMs = intervalMs;
    }

    public static void resetKudosCooldownForTesting() {
        synchronized (KUDOS_LOCK) {
            sLastKudosCommunicationTimeMs = 0L;
            sLoadedKudosTimeFromPrefs = false;
        }
        sTestKudosIntervalMs = -1L;
    }
}
