package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * AO3 作品阅读 Hit 计数与 24 小时去重管理器 (Ao3WorkHitManager)
 * <p>
 * 职责：
 * 1. 按 workId 通过 IStorageService 持久化记录最近一次成功触发 Hit 的时间戳，保证 24 小时内不重复请求；
 * 2. 防止并发或快速重复打开同一作品导致重复发起网络请求；
 * 3. 仅在服务端明确返回成功作品页后才记录 24 小时冷却并弹出成功 Toast；
 *    超时、断网、限流、拦截等异常一律静默跳过且不计入冷却，不影响阅读体验。
 */
public class Ao3WorkHitManager {

    private static final String TAG = "Ao3WorkHitManager";
    public static final long HIT_COOLDOWN_MS = Ao3TimedWorkRecordStore.DEFAULT_TTL_MS;
    @StringRes
    public static final int TOAST_HIT_SUCCESS_RES = R.string.ao3_toast_hit_success;

    interface HitApiDelegate {
        void recordWorkHit(@NonNull String workId, @NonNull Ao3ApiService.Callback<Boolean> callback);
    }

    interface TimeProvider {
        long nowMs();
    }

    interface UiNotifier {
        void showHitSuccessToast();
    }

    private static volatile Ao3WorkHitManager sInstance;

    private final HitApiDelegate apiDelegate;
    private final UiNotifier notifier;

    private final Object lock = new Object();
    private final Ao3TimedWorkRecordStore recordStore;
    private final Set<String> inFlightWorkIds = new HashSet<>();

    public static Ao3WorkHitManager getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (Ao3WorkHitManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3WorkHitManager(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3WorkHitManager(@NonNull Context appContext) {
        this(
                StorageManager.getInstance(appContext),
                (workId, callback) -> Ao3DataManager.getInstance(appContext).recordWorkHit(workId, callback),
                System::currentTimeMillis,
                () -> postToast(appContext, appContext.getString(TOAST_HIT_SUCCESS_RES))
        );
    }

    Ao3WorkHitManager(@Nullable IStorageService storage,
                      @NonNull HitApiDelegate apiDelegate,
                      @NonNull TimeProvider timeProvider,
                      @NonNull UiNotifier notifier) {
        this.apiDelegate = apiDelegate;
        this.notifier = notifier;
        this.recordStore = new Ao3TimedWorkRecordStore(
                lock,
                toStorageAdapter(storage),
                timeProvider::nowMs,
                HIT_COOLDOWN_MS,
                (workId, error) -> safeLogD("Failed persisting work hit timestamp for workId=" + workId)
        );
    }

    @NonNull
    static Ao3WorkHitManager createForTesting(@Nullable IStorageService storage,
                                            @NonNull HitApiDelegate apiDelegate,
                                            @NonNull TimeProvider timeProvider,
                                            @NonNull UiNotifier notifier) {
        return new Ao3WorkHitManager(storage, apiDelegate, timeProvider, notifier);
    }

    /**
     * 判断当前作品是否允许触发一次 Hit 记录（未在途且距离上次成功记录已超过 24 小时）。
     */
    public boolean canRecordHit(@Nullable String workId) {
        String cleanId = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (cleanId == null) {
            return false;
        }
        synchronized (lock) {
            return !inFlightWorkIds.contains(cleanId) && !recordStore.hasActiveRecord(cleanId);
        }
    }

    /**
     * 获取当前作品距离下次可计 Hit 的剩余冷却毫秒数；0 表示可立即触发。
     */
    public long getRemainingCooldownMs(@Nullable String workId) {
        return recordStore.getRemainingTtlMs(workId);
    }

    /**
     * 若作品满足 24 小时去重条件且未在请求中，则发起一次后台静默 Hit 请求。
     *
     * @return true 表示本次实际派发了请求；false 表示跳过（参数无效、在途或 24h 内已计过）
     */
    public boolean triggerHitIfEligible(@Nullable String workId) {
        final String cleanId = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (cleanId == null) {
            return false;
        }
        synchronized (lock) {
            if (inFlightWorkIds.contains(cleanId) || recordStore.hasActiveRecord(cleanId)) {
                return false;
            }
            inFlightWorkIds.add(cleanId);
        }

        try {
            apiDelegate.recordWorkHit(cleanId, new Ao3ApiService.Callback<Boolean>() {
                @Override
                public void onSuccess(Boolean counted) {
                    boolean shouldNotify = false;
                    synchronized (lock) {
                        inFlightWorkIds.remove(cleanId);
                        if (Boolean.TRUE.equals(counted)) {
                            recordStore.record(cleanId);
                            shouldNotify = true;
                        }
                    }
                    if (shouldNotify) {
                        try {
                            notifier.showHitSuccessToast();
                        } catch (Throwable ignored) {}
                    }
                }

                @Override
                public void onError(Throwable error) {
                    synchronized (lock) {
                        inFlightWorkIds.remove(cleanId);
                    }
                    safeLogD("Silent skip work hit on error for workId=" + cleanId);
                }
            });
            return true;
        } catch (Throwable t) {
            synchronized (lock) {
                inFlightWorkIds.remove(cleanId);
            }
            safeLogD("Silent skip work hit on dispatch exception for workId=" + cleanId);
            return false;
        }
    }

    @Nullable
    private static Ao3TimedWorkRecordStore.StorageAdapter toStorageAdapter(@Nullable IStorageService storage) {
        if (storage == null) {
            return null;
        }
        return new Ao3TimedWorkRecordStore.StorageAdapter() {
            @NonNull
            @Override
            public Map<String, Long> loadTimestamps() {
                return storage.loadWorkHitTimestamps();
            }

            @Override
            public void applyUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
                storage.applyWorkHitUpdates(toPut, toRemove);
            }
        };
    }

    private static void postToast(@NonNull Context appContext, @NonNull String message) {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null) {
                if (Looper.myLooper() == mainLooper) {
                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show();
                } else {
                    new Handler(mainLooper).post(() ->
                            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show());
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void safeLogD(String msg) {
        try {
            Log.d(TAG, msg);
        } catch (Throwable ignored) {}
    }
}
