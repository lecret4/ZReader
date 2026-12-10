package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3FilterConditionGroup;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * AO3 永久收藏筛选条件组仓库 (Ao3FilterFavoriteStore)
 * <p>
 * 职责：
 * 1. 无容量上限、永不自动淘汰地永久保存用户收藏的筛选条件组（等价条件去重）；
 * 2. 新加入收藏的条目默认插入最上方（index 0），支持用户手动拖拽重排顺序与重命名（留空恢复加入时间戳）；
 * 3. 所有持久化统一委托 IStorageService。
 */
public class Ao3FilterFavoriteStore {

    private static final String TAG = "Ao3FilterFavoriteStore";

    public interface OnFavoritesChangeListener {
        void onFilterFavoritesChanged();
    }

    private static volatile Ao3FilterFavoriteStore sInstance;

    @Nullable
    private final IStorageService storage;
    private final Ao3FilterHistoryQueue.TimeProvider timeProvider;

    private final Object lock = new Object();
    private final List<Ao3FilterConditionGroup> favorites = new ArrayList<>();
    private final List<OnFavoritesChangeListener> listeners = new CopyOnWriteArrayList<>();

    @NonNull
    public static Ao3FilterFavoriteStore getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (Ao3FilterFavoriteStore.class) {
                if (sInstance == null) {
                    sInstance = new Ao3FilterFavoriteStore(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3FilterFavoriteStore(@NonNull Context appContext) {
        this.storage = StorageManager.getInstance(appContext);
        this.timeProvider = System::currentTimeMillis;
        loadFromStorage();
    }

    Ao3FilterFavoriteStore(@Nullable IStorageService storage,
                           @NonNull Ao3FilterHistoryQueue.TimeProvider timeProvider) {
        this.storage = storage;
        this.timeProvider = timeProvider;
        loadFromStorage();
    }

    @NonNull
    static Ao3FilterFavoriteStore createForTesting(@Nullable IStorageService storage,
                                                 @NonNull Ao3FilterHistoryQueue.TimeProvider timeProvider) {
        return new Ao3FilterFavoriteStore(storage, timeProvider);
    }

    public void addListener(@Nullable OnFavoritesChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnFavoritesChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyChanged() {
        for (OnFavoritesChangeListener listener : listeners) {
            try {
                listener.onFilterFavoritesChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    public boolean containsFilter(@Nullable Ao3FilterParams rawParams) {
        if (rawParams == null) {
            return false;
        }
        Ao3FilterParams normalized = rawParams.normalizedCopy();
        if (normalized.isDefault()) {
            return false;
        }
        synchronized (lock) {
            return findIndexLocked(normalized) >= 0;
        }
    }

    /**
     * 复制一份条件组副本加入收藏顶部；若已存在等价条件则拒绝重复加入并返回 false。
     */
    public boolean addFavorite(@Nullable Ao3FilterParams rawParams, @Nullable String rawCustomName) {
        if (rawParams == null) {
            return false;
        }
        Ao3FilterParams normalized = rawParams.normalizedCopy();
        if (normalized.isDefault()) {
            return false;
        }

        synchronized (lock) {
            if (findIndexLocked(normalized) >= 0) {
                return false;
            }
            favorites.add(0, new Ao3FilterConditionGroup(normalized, timeProvider.nowMs(), rawCustomName));
            scheduleSaveLocked();
        }
        notifyChanged();
        return true;
    }

    public boolean rename(@Nullable Ao3FilterConditionGroup target, @Nullable String rawNewName) {
        if (target == null) {
            return false;
        }
        Ao3FilterParams normalizedTarget = target.getParamsCopy().normalizedCopy();
        synchronized (lock) {
            int idx = findIndexLocked(normalizedTarget);
            if (idx < 0) {
                return false;
            }
            Ao3FilterConditionGroup existing = favorites.get(idx);
            Ao3FilterConditionGroup updated = existing.withCustomName(rawNewName);
            if (existing.getCustomName().equals(updated.getCustomName())) {
                return false;
            }
            favorites.set(idx, updated);
            scheduleSaveLocked();
        }
        notifyChanged();
        return true;
    }

    public boolean remove(@Nullable Ao3FilterConditionGroup target) {
        if (target == null) {
            return false;
        }
        Ao3FilterParams normalizedTarget = target.getParamsCopy().normalizedCopy();
        boolean removed = false;
        synchronized (lock) {
            for (Iterator<Ao3FilterConditionGroup> it = favorites.iterator(); it.hasNext(); ) {
                if (it.next().sameFilterAs(normalizedTarget)) {
                    it.remove();
                    removed = true;
                }
            }
            if (removed) {
                scheduleSaveLocked();
            }
        }
        if (removed) {
            notifyChanged();
        }
        return removed;
    }

    public void commitReorder(@NonNull List<Ao3FilterConditionGroup> orderedSnapshot) {
        synchronized (lock) {
            if (orderedSnapshot.size() != favorites.size()) {
                return;
            }
            List<Ao3FilterConditionGroup> validated = new ArrayList<>(orderedSnapshot.size());
            for (Ao3FilterConditionGroup item : orderedSnapshot) {
                int existingIdx = findIndexLocked(item.getParamsCopy());
                if (existingIdx < 0) {
                    return;
                }
                Ao3FilterConditionGroup current = favorites.get(existingIdx);
                if (!Ao3FilterConditionGroup.containsSameFilter(validated, current)) {
                    validated.add(current);
                }
            }
            if (validated.size() != favorites.size()) {
                return;
            }
            favorites.clear();
            favorites.addAll(validated);
            scheduleSaveLocked();
        }
        notifyChanged();
    }

    @NonNull
    public List<Ao3FilterConditionGroup> getEntries() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(favorites));
        }
    }

    public int size() {
        synchronized (lock) {
            return favorites.size();
        }
    }

    private int findIndexLocked(@NonNull Ao3FilterParams normalizedTarget) {
        for (int i = 0; i < favorites.size(); i++) {
            if (favorites.get(i).sameFilterAs(normalizedTarget)) {
                return i;
            }
        }
        return -1;
    }

    private void loadFromStorage() {
        if (storage == null) {
            return;
        }
        String raw = storage.loadAo3FilterFavoritesJson();
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        try {
            List<Ao3FilterConditionGroup> loaded = Ao3FilterConditionGroup.parseJsonList(raw);
            synchronized (lock) {
                favorites.clear();
                favorites.addAll(loaded);
            }
        } catch (Throwable e) {
            safeLogE("Failed to load ao3_filter_favorites.json", e);
        }
    }

    private void scheduleSaveLocked() {
        if (storage == null) {
            return;
        }
        String jsonText = serializeLocked();
        if (jsonText != null) {
            storage.saveAo3FilterFavoritesJsonAsync(jsonText);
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
            storage.saveAo3FilterFavoritesJsonSync(jsonText);
        }
        storage.flushAllFilesSync();
    }

    @Nullable
    private String serializeLocked() {
        try {
            return Ao3FilterConditionGroup.serializeJsonList(favorites);
        } catch (Throwable e) {
            safeLogE("Failed to serialize ao3_filter_favorites.json", e);
            return null;
        }
    }

    private static void safeLogE(String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_filter_favorites_data), UiText.raw(msg), e);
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
