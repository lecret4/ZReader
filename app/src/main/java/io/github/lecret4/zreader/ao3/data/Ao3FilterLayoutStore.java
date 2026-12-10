package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterLayoutConfig;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * AO3 筛选器抽屉布局与自定义快捷预设仓库 (Ao3FilterLayoutStore)。
 */
public class Ao3FilterLayoutStore {

    private static final String TAG = "Ao3FilterLayoutStore";

    public interface OnLayoutChangeListener {
        void onFilterLayoutChanged(@NonNull Ao3FilterLayoutConfig newConfig);
    }

    private static volatile Ao3FilterLayoutStore sInstance;

    @Nullable
    private final IStorageService storage;
    private final Object lock = new Object();
    @NonNull
    private Ao3FilterLayoutConfig config;
    private final List<OnLayoutChangeListener> listeners = new CopyOnWriteArrayList<>();

    @NonNull
    public static Ao3FilterLayoutStore getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (Ao3FilterLayoutStore.class) {
                if (sInstance == null) {
                    sInstance = new Ao3FilterLayoutStore(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3FilterLayoutStore(@NonNull Context appContext) {
        this.storage = StorageManager.getInstance(appContext);
        this.config = loadFromStorage();
        Ao3FilterCondition.updatePriorityWeights(this.config);
    }

    Ao3FilterLayoutStore(@Nullable IStorageService storage) {
        this.storage = storage;
        this.config = loadFromStorage();
        Ao3FilterCondition.updatePriorityWeights(this.config);
    }

    @NonNull
    public static Ao3FilterLayoutStore createForTesting(@Nullable IStorageService storage) {
        return new Ao3FilterLayoutStore(storage);
    }

    public void addListener(@Nullable OnLayoutChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnLayoutChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    @NonNull
    public Ao3FilterLayoutConfig getConfig() {
        synchronized (lock) {
            return config.copy();
        }
    }

    public void saveConfig(@NonNull Ao3FilterLayoutConfig newConfig) {
        Ao3FilterLayoutConfig snapshot = newConfig.copy();
        synchronized (lock) {
            this.config = snapshot;
            Ao3FilterCondition.updatePriorityWeights(snapshot);
            if (storage != null) {
                try {
                    storage.saveAo3FilterLayoutJsonAsync(snapshot.toJsonString());
                } catch (Throwable e) {
                    Log.e(TAG, "Failed to serialize ao3_filter_layout.json", e);
                }
            }
        }
        Ao3FilterLayoutConfig notifyCopy = snapshot.copy();
        for (OnLayoutChangeListener listener : listeners) {
            try {
                listener.onFilterLayoutChanged(notifyCopy);
            } catch (Throwable ignored) {
            }
        }
    }

    @NonNull
    private Ao3FilterLayoutConfig loadFromStorage() {
        if (storage == null) {
            return Ao3FilterLayoutConfig.createDefault();
        }
        try {
            String raw = storage.loadAo3FilterLayoutJson();
            return Ao3FilterLayoutConfig.fromJsonString(raw);
        } catch (Throwable e) {
            Log.e(TAG, "Failed to load ao3_filter_layout.json", e);
            return Ao3FilterLayoutConfig.createDefault();
        }
    }
}
