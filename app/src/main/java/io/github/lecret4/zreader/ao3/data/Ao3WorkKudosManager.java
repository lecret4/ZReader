package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.util.AppServices;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * AO3 作品点赞 24 小时持久化状态管理器 (Ao3WorkKudosManager)
 * <p>
 * 职责：
 * 1. 按 workId 通过 IStorageService 持久化记录最近一次点赞状态（包含成功点赞或服务端反馈已点过赞），
 *    有效期为最近 24 小时，应用重启后在 24 小时内保持已赞状态，满 24 小时自动失效；
 * 2. 维护当前会话内的提交中（loading）状态，防止并发重复提交；
 * 3. 线程安全并支持状态变更监听，供阅读器悬浮按钮、章节反馈卡片与稍后再赞同步判定。
 */
public class Ao3WorkKudosManager {

    private static final String TAG = "Ao3WorkKudosManager";
    public static final long KUDOS_RECORD_TTL_MS = Ao3TimedWorkRecordStore.DEFAULT_TTL_MS;

    public interface OnKudosStateChangedListener {
        void onKudosStateChanged(@NonNull String workId, boolean isLoading, boolean isKudoed);
    }

    interface TimeProvider {
        long nowMs();
    }

    private static volatile Ao3WorkKudosManager sInstance;

    private final Object lock = new Object();
    private final Ao3TimedWorkRecordStore recordStore;
    private final Set<String> loadingWorkIds = new HashSet<>();
    private final CopyOnWriteArrayList<OnKudosStateChangedListener> listeners = new CopyOnWriteArrayList<>();
    private volatile boolean storageAttached;

    @NonNull
    public static Ao3WorkKudosManager getInstance() {
        return getInstance(null);
    }

    @NonNull
    public static Ao3WorkKudosManager getInstance(@Nullable Context context) {
        Context resolvedAppCtx = resolveAppContext(context);
        if (sInstance == null) {
            synchronized (Ao3WorkKudosManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3WorkKudosManager(resolvedAppCtx);
                }
            }
        }
        if (resolvedAppCtx != null && !sInstance.storageAttached) {
            sInstance.ensureStorageAttached(resolvedAppCtx);
        }
        return sInstance;
    }

    private Ao3WorkKudosManager(@Nullable Context appContext) {
        this(appContext != null ? StorageManager.getInstance(appContext) : null, System::currentTimeMillis);
    }

    Ao3WorkKudosManager(@Nullable IStorageService storage, @NonNull TimeProvider timeProvider) {
        this.storageAttached = (storage != null);
        this.recordStore = new Ao3TimedWorkRecordStore(
                lock,
                toStorageAdapter(storage),
                timeProvider::nowMs,
                KUDOS_RECORD_TTL_MS,
                (workId, error) -> safeLogD("Failed persisting work kudos timestamp for workId=" + workId)
        );
    }

    @NonNull
    static Ao3WorkKudosManager createForTesting(@Nullable IStorageService storage,
                                                @NonNull TimeProvider timeProvider) {
        return new Ao3WorkKudosManager(storage, timeProvider);
    }

    public void addListener(@NonNull OnKudosStateChangedListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@NonNull OnKudosStateChangedListener listener) {
        listeners.remove(listener);
    }

    public boolean isLoading(@Nullable String workId) {
        String normalized = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (normalized == null) {
            return false;
        }
        synchronized (lock) {
            return loadingWorkIds.contains(normalized);
        }
    }

    public void setLoading(@Nullable String workId, boolean loading) {
        String normalized = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (normalized == null) {
            return;
        }
        boolean kudoed;
        synchronized (lock) {
            if (loading) {
                loadingWorkIds.add(normalized);
            } else {
                loadingWorkIds.remove(normalized);
            }
            kudoed = recordStore.hasActiveRecord(normalized);
        }
        notifyStateChanged(normalized, loading, kudoed);
    }

    /**
     * 判断指定作品在最近 24 小时内是否已被标记为已点赞。
     *
     * @param workId AO3 作品数字 ID
     * @return true 表示最近 24 小时内已点赞，不应再允许点赞
     */
    public boolean isKudoed(@Nullable String workId) {
        return recordStore.hasActiveRecord(workId);
    }

    /**
     * 获取当前作品已点赞记录距离 24 小时到期的剩余毫秒数；0 表示未点赞或已过期。
     */
    public long getRemainingKudosRecordMs(@Nullable String workId) {
        return recordStore.getRemainingTtlMs(workId);
    }

    /**
     * 标记指定作品已点赞（点赞成功或服务端反馈已点过赞），持续记录 24 小时。
     *
     * @param workId AO3 作品数字 ID
     */
    public void markKudoed(@Nullable String workId) {
        String normalized = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (normalized == null) {
            return;
        }
        synchronized (lock) {
            loadingWorkIds.remove(normalized);
            recordStore.record(normalized);
        }
        notifyStateChanged(normalized, false, true);
    }

    /**
     * 移除已点赞标记（主要用于单元测试与调试）。
     */
    public void unmarkKudoed(@Nullable String workId) {
        String normalized = Ao3TimedWorkRecordStore.normalizeWorkId(workId);
        if (normalized == null) {
            return;
        }
        synchronized (lock) {
            loadingWorkIds.remove(normalized);
            recordStore.remove(normalized);
        }
        notifyStateChanged(normalized, false, false);
    }

    /**
     * 清空已点赞记录与加载态（主要用于单元测试重置）。
     */
    public void clear() {
        synchronized (lock) {
            loadingWorkIds.clear();
            recordStore.clear();
        }
    }

    private void ensureStorageAttached(@NonNull Context appContext) {
        synchronized (lock) {
            if (storageAttached) {
                return;
            }
            Ao3TimedWorkRecordStore.StorageAdapter adapter = toStorageAdapter(StorageManager.getInstance(appContext));
            if (adapter != null) {
                recordStore.attachStorageIfAbsent(adapter);
                storageAttached = true;
            }
        }
    }

    private void notifyStateChanged(@NonNull String normalizedWorkId, boolean loading, boolean kudoed) {
        for (OnKudosStateChangedListener listener : listeners) {
            listener.onKudosStateChanged(normalizedWorkId, loading, kudoed);
        }
    }

    @Nullable
    private static Context resolveAppContext(@Nullable Context context) {
        if (context != null) {
            Context app = context.getApplicationContext();
            if (app != null) {
                return app;
            }
        }
        return AppServices.getAppContext();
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
                return storage.loadWorkKudosTimestamps();
            }

            @Override
            public void applyUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
                storage.applyWorkKudosUpdates(toPut, toRemove);
            }
        };
    }

    private static void safeLogD(String msg) {
        try {
            Log.d(TAG, msg);
        } catch (Throwable ignored) {}
    }
}
