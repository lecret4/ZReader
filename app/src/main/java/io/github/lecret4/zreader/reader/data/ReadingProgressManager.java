package io.github.lecret4.zreader.reader.data;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 极简阅读进度数据管理器 (ReadingProgressManager)
 * 职责：
 * 1. 负责每本书阅读进度 (reading_progress.json) 的内存缓存管理；
 * 2. 所有实际持久化读写与删除统一委托 IStorageService (JsonFileStore) 串行原子落盘；
 * 3. 注册为 StorageManager 的进度残留清理回调，保证删书/删足迹/对账时内存与磁盘同步干净清除。
 */
public class ReadingProgressManager {

    private static final String TAG = "ReadingProgressManager";

    private static volatile ReadingProgressManager instance;

    private final IStorageService storage;
    private final Object lock = new Object();
    private final Map<String, ReadingProgress> progressMap = new LinkedHashMap<>();

    private ReadingProgressManager(@NonNull IStorageService storage) {
        this.storage = storage;
        this.storage.registerProgressResidualCleaner(new IStorageService.ProgressResidualCleaner() {
            @Override
            public void removeProgressForUris(@NonNull Collection<String> uriVariants) {
                ReadingProgressManager.this.removeProgressForVariantsSync(uriVariants);
            }

            @Override
            public int pruneOrphanProgress(@NonNull Set<String> activeNormalizedUris) {
                return ReadingProgressManager.this.pruneOrphanProgressSync(activeNormalizedUris);
            }
        });
        loadFromStorage();
    }

    public static ReadingProgressManager getInstance(Context context) {
        if (instance == null) {
            synchronized (ReadingProgressManager.class) {
                if (instance == null) {
                    instance = new ReadingProgressManager(StorageManager.getInstance(context));
                }
            }
        }
        return instance;
    }

    @NonNull
    public static ReadingProgressManager createForTesting(@NonNull IStorageService storage) {
        return new ReadingProgressManager(storage);
    }

    /**
     * 保存或更新某本书的阅读进度 (内存即时更新 + 存储层异步队列持久化)
     */
    public void saveProgress(ReadingProgress progress) {
        if (progress == null || !StorageUriNormalizer.isValidTrackableUri(progress.getUri())) {
            return;
        }

        String jsonSnapshot;
        synchronized (lock) {
            progress.setUpdateTime(System.currentTimeMillis());
            progressMap.put(progress.getUri(), progress);
            jsonSnapshot = serializeProgressListLocked();
        }
        if (jsonSnapshot != null) {
            storage.saveReadingProgressJsonAsync(jsonSnapshot);
        }
    }

    /**
     * 同步强制刷盘 (用于 Activity onPause / onStop，确保在划掉后台前落盘)
     */
    public void saveSync() {
        String jsonSnapshot;
        synchronized (lock) {
            jsonSnapshot = serializeProgressListLocked();
        }
        if (jsonSnapshot != null) {
            storage.saveReadingProgressJsonSync(jsonSnapshot);
        }
    }

    /**
     * 读取指定书籍的阅读进度（优先精确匹配，兜底匹配同一本地路径的不同 URI 形式）
     */
    @Nullable
    public ReadingProgress getProgress(String uri) {
        if (uri == null || uri.trim().isEmpty()) {
            return null;
        }
        synchronized (lock) {
            ReadingProgress exact = progressMap.get(uri);
            if (exact != null) {
                return exact;
            }
            String normTarget = StorageUriNormalizer.normalizeUriKey(uri);
            if (normTarget.isEmpty()) {
                return null;
            }
            for (ReadingProgress candidate : progressMap.values()) {
                if (normTarget.equals(StorageUriNormalizer.normalizeUriKey(candidate.getUri()))) {
                    return candidate;
                }
            }
            return null;
        }
    }

    /**
     * 检查是否存在某本书的阅读进度
     */
    public boolean hasProgress(String uri) {
        return getProgress(uri) != null;
    }

    /**
     * 移除指定书籍（含所有等价 URI 变体）的阅读进度
     */
    public boolean removeProgress(String uri) {
        if (uri == null || uri.trim().isEmpty()) {
            return false;
        }
        return removeProgressForVariantsAsync(StorageUriNormalizer.collectUriVariants(uri)) > 0;
    }

    public int removeProgressForVariantsSync(@NonNull Collection<String> uriVariants) {
        return removeProgressInternal(uriVariants, true);
    }

    private int removeProgressForVariantsAsync(@NonNull Collection<String> uriVariants) {
        return removeProgressInternal(uriVariants, false);
    }

    private int removeProgressInternal(@NonNull Collection<String> uriVariants, boolean sync) {
        Set<String> rawTargets = new HashSet<>();
        Set<String> normTargets = new HashSet<>();
        for (String v : uriVariants) {
            if (v != null && !v.trim().isEmpty()) {
                rawTargets.add(v.trim());
                String norm = StorageUriNormalizer.normalizeUriKey(v);
                if (!norm.isEmpty()) {
                    normTargets.add(norm);
                }
            }
        }
        if (rawTargets.isEmpty() && normTargets.isEmpty()) {
            return 0;
        }

        int removedCount = 0;
        String jsonSnapshot = null;
        synchronized (lock) {
            Iterator<Map.Entry<String, ReadingProgress>> it = progressMap.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, ReadingProgress> entry = it.next();
                String key = entry.getKey();
                String norm = StorageUriNormalizer.normalizeUriKey(key);
                if (rawTargets.contains(key.trim()) || (!norm.isEmpty() && normTargets.contains(norm))) {
                    it.remove();
                    removedCount++;
                }
            }
            if (removedCount > 0) {
                jsonSnapshot = serializeProgressListLocked();
            }
        }
        if (jsonSnapshot != null) {
            if (sync) {
                storage.saveReadingProgressJsonSync(jsonSnapshot);
            } else {
                storage.saveReadingProgressJsonAsync(jsonSnapshot);
            }
        }
        return removedCount;
    }

    /**
     * 对账清理：移除所有不再位于书架或足迹中的孤立阅读进度
     */
    public int pruneOrphanProgressSync(@NonNull Set<String> activeNormalizedUris) {
        int removedCount = 0;
        String jsonSnapshot = null;
        synchronized (lock) {
            Iterator<Map.Entry<String, ReadingProgress>> it = progressMap.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, ReadingProgress> entry = it.next();
                String uri = entry.getKey();
                String norm = StorageUriNormalizer.normalizeUriKey(uri);
                if (!StorageUriNormalizer.isValidTrackableUri(uri)
                        || norm.isEmpty()
                        || !activeNormalizedUris.contains(norm)) {
                    it.remove();
                    removedCount++;
                }
            }
            if (removedCount > 0) {
                jsonSnapshot = serializeProgressListLocked();
            }
        }
        if (jsonSnapshot != null) {
            storage.saveReadingProgressJsonSync(jsonSnapshot);
        }
        return removedCount;
    }

    private void loadFromStorage() {
        boolean dirty = false;
        String jsonSnapshot = null;
        synchronized (lock) {
            progressMap.clear();
            String content = storage.loadReadingProgressJson();
            if (content == null || content.trim().isEmpty()) {
                return;
            }
            try {
                JSONArray arr = new JSONArray(content.trim());
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj != null) {
                        ReadingProgress p = ReadingProgress.fromJson(obj);
                        if (p != null && StorageUriNormalizer.isValidTrackableUri(p.getUri())) {
                            progressMap.put(p.getUri(), p);
                        } else if (p != null) {
                            dirty = true;
                        }
                    }
                }
                if (dirty) {
                    jsonSnapshot = serializeProgressListLocked();
                }
            } catch (Exception e) {
                safeLogE("Failed to load reading progress from storage", e);
            }
        }
        if (jsonSnapshot != null) {
            storage.saveReadingProgressJsonAsync(jsonSnapshot);
        }
    }

    @Nullable
    private String serializeProgressListLocked() {
        try {
            List<ReadingProgress> snapshot = new ArrayList<>(progressMap.values());
            JSONArray arr = new JSONArray();
            for (ReadingProgress p : snapshot) {
                arr.put(p.toJson());
            }
            return arr.toString();
        } catch (Exception e) {
            safeLogE("Failed to serialize reading progress", e);
            return null;
        }
    }

    private static void safeLogE(String msg, Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_reading_progress),
                    io.github.lecret4.zreader.common.text.UiText.raw(msg),
                    e);
        } catch (Throwable ignored) {
        }
        try {
            Log.e(TAG, msg, e);
        } catch (Throwable ignored) {
        }
    }
}
