package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3FilterConditionGroup;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * AO3 筛选记录先入先出队列 (Ao3FilterHistoryQueue)
 * <p>
 * 职责：
 * 1. 按“最新在最前（index 0）、最旧在最后（index size-1）”维护筛选条件组队列，超限时从末尾执行 FIFO 淘汰；
 * 2. 重复条件组入队时移除旧记录并刷新至队列最前方与最新时间戳；
 * 3. 修改容量上限不立刻裁剪已有记录，仅在每次新入队后检查并裁剪全部溢出最旧记录（容量为 0 时等价丢弃全部记录）；
 * 4. 所有持久化统一委托 IStorageService。
 */
public class Ao3FilterHistoryQueue {

    private static final String TAG = "Ao3FilterHistoryQueue";
    public static final int DEFAULT_MAX_COUNT = 20;

    public interface LimitProvider {
        int getMaxCount();
    }

    public interface TimeProvider {
        long nowMs();
    }

    public interface OnHistoryChangeListener {
        void onFilterHistoryChanged();
    }

    private static volatile Ao3FilterHistoryQueue sInstance;

    @Nullable
    private final IStorageService storage;
    private final LimitProvider limitProvider;
    private final TimeProvider timeProvider;

    private final Object lock = new Object();
    private final List<Ao3FilterConditionGroup> entries = new ArrayList<>();
    private final List<OnHistoryChangeListener> listeners = new CopyOnWriteArrayList<>();

    @NonNull
    public static Ao3FilterHistoryQueue getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (Ao3FilterHistoryQueue.class) {
                if (sInstance == null) {
                    sInstance = new Ao3FilterHistoryQueue(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3FilterHistoryQueue(@NonNull Context appContext) {
        this.storage = StorageManager.getInstance(appContext);
        SettingManager settingManager = SettingManager.getInstance(appContext);
        this.limitProvider = () -> {
            Integer configured = settingManager.get(SettingKey.AO3_FILTER_HISTORY_LIMIT, Integer.class, DEFAULT_MAX_COUNT);
            return configured != null ? Math.max(0, configured) : DEFAULT_MAX_COUNT;
        };
        this.timeProvider = System::currentTimeMillis;
        loadFromStorage();
    }

    Ao3FilterHistoryQueue(@Nullable IStorageService storage,
                          @NonNull LimitProvider limitProvider,
                          @NonNull TimeProvider timeProvider) {
        this.storage = storage;
        this.limitProvider = limitProvider;
        this.timeProvider = timeProvider;
        loadFromStorage();
    }

    @NonNull
    static Ao3FilterHistoryQueue createForTesting(@Nullable IStorageService storage,
                                                @NonNull LimitProvider limitProvider,
                                                @NonNull TimeProvider timeProvider) {
        return new Ao3FilterHistoryQueue(storage, limitProvider, timeProvider);
    }

    public void addListener(@Nullable OnHistoryChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnHistoryChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyChanged() {
        for (OnHistoryChangeListener listener : listeners) {
            try {
                listener.onFilterHistoryChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 在向 AO3 发送筛选请求前入队：
     * 去重刷新至最新位置，随后按当前设置上限执行统一 FIFO 裁剪（容量为 0 时丢弃全部条目）。
     */
    public void enqueue(@Nullable Ao3FilterParams rawParams) {
        if (rawParams == null) {
            return;
        }
        Ao3FilterParams normalized = rawParams.normalizedCopy();
        if (normalized.isDefault()) {
            return;
        }

        synchronized (lock) {
            removeMatchingLocked(normalized);
            entries.add(0, new Ao3FilterConditionGroup(normalized, timeProvider.nowMs()));

            int maxCount = Math.max(0, limitProvider.getMaxCount());
            while (entries.size() > maxCount) {
                entries.remove(entries.size() - 1);
            }
            scheduleSaveLocked();
        }
        notifyChanged();
    }

    public boolean remove(@Nullable Ao3FilterConditionGroup target) {
        if (target == null) {
            return false;
        }
        boolean removed;
        synchronized (lock) {
            removed = removeMatchingLocked(target.getParamsCopy());
            if (removed) {
                scheduleSaveLocked();
            }
        }
        if (removed) {
            notifyChanged();
        }
        return removed;
    }

    public void clear() {
        boolean hadEntries;
        synchronized (lock) {
            hadEntries = !entries.isEmpty();
            entries.clear();
            if (hadEntries) {
                scheduleSaveLocked();
            }
        }
        if (hadEntries) {
            notifyChanged();
        }
    }

    /**
     * 获取当前所有筛选条件组快照（按最新在最前、越往下越旧顺序排列）。
     */
    @NonNull
    public List<Ao3FilterConditionGroup> getEntries() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    public int size() {
        synchronized (lock) {
            return entries.size();
        }
    }

    private boolean removeMatchingLocked(@NonNull Ao3FilterParams targetNormalized) {
        boolean removed = false;
        for (Iterator<Ao3FilterConditionGroup> it = entries.iterator(); it.hasNext(); ) {
            Ao3FilterConditionGroup existing = it.next();
            if (existing.sameFilterAs(targetNormalized)) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    private void loadFromStorage() {
        if (storage == null) {
            return;
        }
        String raw = storage.loadAo3FilterHistoryJson();
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }

        try {
            List<Ao3FilterConditionGroup> loaded = Ao3FilterConditionGroup.parseJsonList(raw);
            synchronized (lock) {
                entries.clear();
                entries.addAll(loaded);
            }
        } catch (Throwable e) {
            safeLogE("Failed to load ao3_filter_history.json", e);
        }
    }

    private void scheduleSaveLocked() {
        if (storage == null) {
            return;
        }
        String jsonText = serializeLocked();
        if (jsonText != null) {
            storage.saveAo3FilterHistoryJsonAsync(jsonText);
        }
    }

    public void flushSaveToDisk() {
        if (storage == null) {
            return;
        }
        String jsonText;
        synchronized (lock) {
            jsonText = serializeLocked();
        }
        if (jsonText != null) {
            storage.saveAo3FilterHistoryJsonSync(jsonText);
        }
        storage.flushAllFilesSync();
    }

    @Nullable
    private String serializeLocked() {
        try {
            return Ao3FilterConditionGroup.serializeJsonList(entries);
        } catch (Throwable e) {
            safeLogE("Failed to serialize ao3_filter_history.json", e);
            return null;
        }
    }

    private static void safeLogE(String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_filter_history_data), UiText.raw(msg), e);
        } catch (Throwable ignored) {
        }
        try {
            if (e != null) {
                Log.e(TAG, msg, e);
            } else {
                Log.e(TAG, msg);
            }
        } catch (Throwable ignored) {
        }
    }
}
