package io.github.lecret4.zreader.translation.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 统一翻译数据与持久化仓库 (TranslationRepository)
 * 集中管理两级缓存（L1 内存热缓存 + L2 本地持久化），所有持久化读写与清理统一委托给 IStorageService。
 * 格式统一：hash(原文 | 作品标识 | 目标语言 | 提示词) -> 译文。
 */
public class TranslationRepository {

    public interface CacheClearListener {
        void onTranslationCacheCleared();
    }

    private static volatile TranslationRepository sInstance;

    @Nullable
    private IStorageService storage;

    // 一级内存热缓存 (L1 Cache)
    private final Map<String, String> memoryCache = new ConcurrentHashMap<>();
    private final AtomicLong clearGeneration = new AtomicLong(0);
    private volatile boolean backingStoreKnownEmpty = false;
    private final CopyOnWriteArraySet<CacheClearListener> cacheClearListeners = new CopyOnWriteArraySet<>();

    public static TranslationRepository getInstance() {
        if (sInstance == null) {
            synchronized (TranslationRepository.class) {
                if (sInstance == null) {
                    sInstance = new TranslationRepository();
                }
            }
        }
        return sInstance;
    }

    public static void setInstance(@Nullable TranslationRepository instance) {
        synchronized (TranslationRepository.class) {
            sInstance = instance;
        }
    }

    public TranslationRepository() {
        this(null);
    }

    public TranslationRepository(@Nullable IStorageService storage) {
        this.storage = storage;
    }

    @Nullable
    private IStorageService getStorage() {
        if (storage == null && AppServices.getAppContext() != null) {
            storage = StorageManager.getInstance(AppServices.getAppContext());
        }
        return storage;
    }

    public void clearMemoryCache() {
        clearGeneration.incrementAndGet();
        memoryCache.clear();
    }

    public long getClearGeneration() {
        return clearGeneration.get();
    }

    public boolean isBackingStoreKnownEmpty() {
        return backingStoreKnownEmpty;
    }

    public void markBackingStoreCleared() {
        this.backingStoreKnownEmpty = true;
    }

    public void addCacheClearListener(@Nullable CacheClearListener listener) {
        if (listener != null) {
            cacheClearListeners.add(listener);
        }
    }

    public void removeCacheClearListener(@Nullable CacheClearListener listener) {
        if (listener != null) {
            cacheClearListeners.remove(listener);
        }
    }

    /**
     * 清理 L1 内存缓存、推进代际版本号，并通知所有已挂载监听者清理内存译文。
     */
    public void notifyCacheCleared() {
        clearMemoryCache();
        for (CacheClearListener listener : cacheClearListeners) {
            try {
                listener.onTranslationCacheCleared();
            } catch (Throwable ignored) {
            }
        }
    }

    private String buildMemKey(@NonNull String sourceText, @Nullable String workId,
                               @NonNull String targetLang, @Nullable String prompt) {
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        return sourceText.trim() + "|" + safeWorkId + "|" + targetLang.trim() + "|" + (prompt != null ? prompt.trim() : "");
    }

    /**
     * 查询单条译文
     */
    @Nullable
    public String getTranslation(@Nullable String sourceText, @Nullable String workId,
                                 @Nullable String targetLang, @Nullable String prompt) {
        if (sourceText == null || sourceText.trim().isEmpty() || targetLang == null) {
            return null;
        }
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        String memKey = buildMemKey(sourceText, safeWorkId, targetLang, prompt);
        String cached = memoryCache.get(memKey);
        if (cached != null) {
            return cached;
        }
        if (backingStoreKnownEmpty) {
            return null;
        }

        IStorageService svc = getStorage();
        if (svc != null) {
            cached = svc.getTranslation(sourceText, safeWorkId, targetLang, prompt);
            if (cached != null && !cached.trim().isEmpty()) {
                memoryCache.put(memKey, cached);
                return cached;
            }
        }
        return null;
    }

    /**
     * 保存单条译文
     */
    public void putTranslation(@Nullable String sourceText, @Nullable String workId,
                               @Nullable String targetLang, @Nullable String prompt,
                               @Nullable String translatedText) {
        if (sourceText == null || sourceText.trim().isEmpty() ||
                targetLang == null || translatedText == null || translatedText.trim().isEmpty()) {
            return;
        }
        backingStoreKnownEmpty = false;
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        String memKey = buildMemKey(sourceText, safeWorkId, targetLang, prompt);
        String cleanTranslated = translatedText.trim();
        memoryCache.put(memKey, cleanTranslated);

        IStorageService svc = getStorage();
        if (svc != null) {
            svc.putTranslation(sourceText, safeWorkId, targetLang, prompt, cleanTranslated);
        }
    }

    /**
     * 批量查询译文（优先命中 L1 内存，清库后空态直接零开销返回，其余批量回查 L2 并回填 L1）
     */
    @NonNull
    public Map<String, String> getTranslationsBatch(@NonNull List<String> sourceTexts,
                                                    @Nullable String workId,
                                                    @NonNull String targetLang,
                                                    @Nullable String prompt) {
        if (sourceTexts.isEmpty()) return Collections.emptyMap();
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        Map<String, String> resultMap = new java.util.HashMap<>();
        List<String> misses = null;

        for (String src : sourceTexts) {
            if (src == null || src.trim().isEmpty()) continue;
            String memKey = buildMemKey(src, safeWorkId, targetLang, prompt);
            String cached = memoryCache.get(memKey);
            if (cached != null) {
                resultMap.put(src, cached);
            } else if (!backingStoreKnownEmpty) {
                if (misses == null) {
                    misses = new java.util.ArrayList<>();
                }
                misses.add(src);
            }
        }

        if (misses == null || misses.isEmpty() || backingStoreKnownEmpty) {
            return resultMap;
        }

        IStorageService svc = getStorage();
        if (svc != null) {
            Map<String, String> dbHits = svc.getTranslationsBatch(misses, safeWorkId, targetLang, prompt);
            if (dbHits != null && !dbHits.isEmpty()) {
                for (Map.Entry<String, String> entry : dbHits.entrySet()) {
                    String src = entry.getKey();
                    String val = entry.getValue();
                    if (src != null && val != null && !val.trim().isEmpty()) {
                        String memKey = buildMemKey(src, safeWorkId, targetLang, prompt);
                        memoryCache.put(memKey, val);
                        resultMap.put(src, val);
                    }
                }
            }
        }
        return resultMap;
    }

    @Nullable
    public String getTranslatedTag(@Nullable SettingManager settings, @Nullable SettingContext settingCtx, @Nullable String tag) {
        if (tag == null) return null;
        String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(settings, settingCtx);
        return getTranslation(tag, TranslationConstants.GLOBAL_WORK_ID, targetLang, null);
    }

    public void preloadMetadataSync(@Nullable List<String> workIds, @Nullable String targetLang) {
    }

    /**
     * 清理指定作品的所有缓存
     */
    public int clearForWork(@NonNull String workId) {
        memoryCache.clear();
        IStorageService svc = getStorage();
        if (svc != null) {
            return svc.clearTranslationsForWorkIdsSync(Collections.singletonList(workId));
        }
        return 0;
    }
}
