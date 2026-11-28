package io.github.lecret4.zreader.ao3.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesResult;
import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.storage.Ao3CacheData;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AO3 数据管理中枢 (Ao3DataManager)
 * 职责：
 * 1. 位于 UI 与网络服务/本地持久化缓存之间的中间层 (Response -> Data Manager -> UI)。
 * 2. 内存暂留管理：单次运行中按当前筛选会话在内存中保留抓取的数据。
 *    同会话下翻页/回翻直接命中内存，零网络开销；新搜索/筛选应用/标签点击彻底清空内存暂留。
 * 3. 维度桥接：将 AO3 原生 20 篇/页 (?page=N) 的离散响应映射转换为 UI 所需的虚拟页/连续区间 (如 50 篇/页)。
 * 4. 内存容量受控：以作品为粒度，FIFO 先入先出淘汰超额数据，最大暂留 2500 篇。
 * 5. 陈旧冷缓存 (Stale Cold Cache) 优雅过渡：冷启动单页快照标记为陈旧，网络成功后彻底替换，失败时予以保留。
 */
public class Ao3DataManager {

    private static final String TAG = "Ao3DataManager";

    /** AO3 原生接口单页固定作品数 */
    public static final int AO3_NATIVE_PAGE_SIZE = 20;

    /** 内存中最大暂留作品数上限 (FIFO 淘汰) */
    public static final int MAX_IN_MEMORY_WORKS = 2500;

    private static volatile Ao3DataManager sInstance;

    private final Context context;
    @Nullable
    private final ShelfManager testShelfManager;
    private Handler mainHandler;
    private Ao3ApiService apiService;

    /**
     * 内存中暂留的作品缓存：连续全局索引 (0-based Work Index) -> 单篇作品 Ao3WorkItem
     * Key 是第 index 篇作品，Value 是单篇作品对象。
     * 使用 LinkedHashMap (默认插入顺序) 实现先入先出 (FIFO) 淘汰。
     */
    private final LinkedHashMap<Integer, Ao3WorkItem> nativePageCache = new LinkedHashMap<>();

    // 当前检索会话状态
    private Ao3FilterParams currentFilter;
    private int totalCount = 0;
    private int currentRequestToken = 0;
    // 实时联想建议内存 LRU 缓存 (最多缓存 60 个查询结果，极大降低网络频次与防封防护)
    private final LinkedHashMap<String, List<Ao3Suggestion>> suggestionCache = new LinkedHashMap<String, List<Ao3Suggestion>>(50, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<Ao3Suggestion>> eldest) {
            return size() > 60;
        }
    };

    // 冷缓存暂留状态 (陈旧数据，用于冷启动即刻渲染)
    private boolean isColdCacheStale = false;
    private int coldCachePage = -1;
    private List<Ao3WorkItem> coldCacheWorks = null;
    private int coldCacheTotalCount = 0;
    private int coldCacheTotalPages = 1;

    public static Ao3DataManager getInstance(Context context) {
        if (sInstance == null) {
            synchronized (Ao3DataManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3DataManager(context != null ? context.getApplicationContext() : null);
                    TranslationRepository repo = TranslationRepository.getInstance();
                    if (repo != null) {
                        repo.addCacheClearListener(sInstance::clearLoadedTranslations);
                    }
                }
            }
        }
        return sInstance;
    }

    public Ao3DataManager(Context context) {
        this(context, null);
    }

    public Ao3DataManager(@Nullable Context context, @Nullable Ao3ApiService apiService) {
        this(context, apiService, null);
    }

    public Ao3DataManager(@Nullable Context context, @Nullable Ao3ApiService apiService, @Nullable ShelfManager shelfManager) {
        this.context = context != null ? context.getApplicationContext() : null;
        this.testShelfManager = shelfManager;
        if (apiService != null) {
            this.apiService = apiService;
        } else if (context != null) {
            this.apiService = Ao3RealApiService.getInstance(context);
        }
        initHandlerSafely();
    }

    private void initHandlerSafely() {
        try {
            if (Looper.getMainLooper() != null) {
                this.mainHandler = new Handler(Looper.getMainLooper());
            }
        } catch (Throwable ignored) {
            this.mainHandler = null;
        }
    }

    /**
     * 允许单元测试注入 Mock 或替换 ApiService
     */
    public void setApiService(Ao3ApiService apiService) {
        this.apiService = apiService;
    }

    /**
     * 重置当前检索会话，清空所有内存中暂留的作品与冷缓存。
     * 触发场景：
     * 1. 搜索栏回车
     * 2. 筛选器点击“应用筛选”
     * 3. 点击标签、同人圈、作者名等触发的重新搜索/刷新
     */
    public synchronized void resetSession() {
        logD("resetSession: clearing all in-memory retained works");
        nativePageCache.clear();
        coldCacheWorks = null;
        isColdCacheStale = false;
        currentFilter = null;
        totalCount = 0;
        currentRequestToken++;
    }

    /**
     * 清空内存暂留分页与冷缓存快照中已载入的译文状态，
     * 确保切页或重访列表时触发重新翻译。
     */
    public synchronized void clearLoadedTranslations() {
        for (Ao3WorkItem work : nativePageCache.values()) {
            if (work != null) {
                work.clearTranslation();
            }
        }
        if (coldCacheWorks != null) {
            for (Ao3WorkItem work : coldCacheWorks) {
                if (work != null) {
                    work.clearTranslation();
                }
            }
        }
    }

    /**
     * 从本地持久化缓存装载冷启动快照 (陈旧数据，仅用于无网或首帧瞬时展示)
     */
    public synchronized void initFromColdCache(@Nullable Ao3CacheData coldCache) {
        nativePageCache.clear();
        if (coldCache != null && !coldCache.isEmpty()) {
            this.currentFilter = coldCache.getFilterParams() != null ? coldCache.getFilterParams().clone() : new Ao3FilterParams();
            this.coldCachePage = coldCache.getCurrentPage();
            this.coldCacheWorks = new ArrayList<>(coldCache.getWorks());
            syncWorksShelfStatus(this.coldCacheWorks);
            this.coldCacheTotalCount = coldCache.getTotalCount();
            this.coldCacheTotalPages = coldCache.getTotalPages();
            this.totalCount = coldCache.getTotalCount();
            this.isColdCacheStale = true;
            logD("initFromColdCache: initialized stale snapshot for page " + coldCachePage + ", works=" + coldCacheWorks.size());
        } else {
            this.coldCacheWorks = null;
            this.isColdCacheStale = false;
            this.currentFilter = null;
            this.totalCount = 0;
        }
    }

    /**
     * UI 获取作品列表的唯一数据入口
     *
     * @param params 筛选参数
     * @param page UI 请求的虚拟页码 (1-based)
     * @param pageSize UI 请求的每页作品数量 (如 50)
     * @param callback 异步回调，主线程投递
     */
    public void getWorks(@NonNull Ao3FilterParams params, int page, int pageSize, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Ao3SearchResult> callback) {
        if (params.isDefault()) {
            resetSession();
            postSuccess(callback, new Ao3SearchResult(Collections.emptyList(), 0, 1, 1, pageSize));
            return;
        }

        final int token;
        final List<Integer> missingPages;
        final int requestedPage = Math.max(1, page);
        final int requestedPageSize = Math.max(1, pageSize);
        final int startIndex = (requestedPage - 1) * requestedPageSize;
        final int endIndex = startIndex + requestedPageSize;

        synchronized (this) {
            // 若筛选条件变更，自动清空暂留
            if (currentFilter != null && !currentFilter.equals(params)) {
                logD("getWorks: filter changed, resetting session");
                resetSession();
            }
            if (currentFilter == null) {
                currentFilter = params.clone();
            }

            // 冷启动陈旧快照快速命中 (在尚未发起任何真实网络请求前，且请求的就是冷缓存那一页)
            if (isColdCacheStale && requestedPage == coldCachePage && coldCacheWorks != null && nativePageCache.isEmpty()) {
                logD("getWorks: returning stale cold cache for page " + requestedPage);
                postSearchResultSuccess(callback, new Ao3SearchResult(new ArrayList<>(coldCacheWorks), coldCacheTotalCount, coldCachePage, coldCacheTotalPages, requestedPageSize));
                return;
            }

            token = ++currentRequestToken;

            int targetEnd = totalCount > 0 ? Math.min(endIndex, totalCount) : endIndex;

            if (totalCount > 0 && startIndex >= totalCount) {
                // 已超出作品总数范围
                int uiTotalPages = (int) Math.ceil((double) totalCount / requestedPageSize);
                postSuccess(callback, new Ao3SearchResult(Collections.emptyList(), totalCount, requestedPage, Math.max(1, uiTotalPages), requestedPageSize));
                return;
            }

            // 检查区间内缺失的原生页
            missingPages = new ArrayList<>();
            for (int i = startIndex; i < targetEnd; i++) {
                if (!nativePageCache.containsKey(i)) {
                    int p = (i / AO3_NATIVE_PAGE_SIZE) + 1;
                    if (!missingPages.contains(p)) {
                        missingPages.add(p);
                    }
                }
            }

            // 若所有需要的原生页均已在内存中暂留，直接从内存切片返回！零网络请求！
            if (missingPages.isEmpty()) {
                logD("getWorks: 100% in-memory cache hit for UI page " + requestedPage + " (indices [" + startIndex + ", " + targetEnd + "))");
                if (mission != null) {
                    mission.step(UiText.res(R.string.ao3_progress_hit_memory_cache, nativePageCache.size()));
                }
                Ao3SearchResult result = buildSearchResultLocked(requestedPage, requestedPageSize, startIndex, endIndex);
                postSearchResultSuccess(callback, result);
                return;
            }
        }

        logD("getWorks: fetching " + missingPages.size() + " missing native pages: " + missingPages);
        ensureCloudflareSolverActivity();
        fetchMissingPages(token, params.clone(), missingPages, 0, requestedPage, requestedPageSize, startIndex, endIndex, mission, callback);
    }

    /**
     * 递归/按序抓取所有缺失的原生 AO3 页面
     */
    private void fetchMissingPages(int token, Ao3FilterParams params, List<Integer> missingPages, int index,
                                   int requestedPage, int requestedPageSize, int startIndex, int endIndex,
                                   @Nullable ProgressVisualMission mission,
                                   Ao3ApiService.Callback<Ao3SearchResult> callback) {
        if (index >= missingPages.size()) {
            // 所有缺失页抓取完成，构建切片返回
            Ao3SearchResult result;
            synchronized (this) {
                if (token != currentRequestToken) {
                    logD("fetchMissingPages: request token " + token + " is obsolete, ignoring");
                    return;
                }
                // 网络请求成功，冷缓存已完成其过渡使命，彻底清空陈旧快照
                if (isColdCacheStale) {
                    coldCacheWorks = null;
                    isColdCacheStale = false;
                }
                result = buildSearchResultLocked(requestedPage, requestedPageSize, startIndex, endIndex);
            }
            postSearchResultSuccess(callback, result);
            return;
        }

        int nativePage = missingPages.get(index);
        synchronized (this) {
            if (token != currentRequestToken) return;
            // 若前续页面已确认总作品数，且当前原生页已经超出作品总数，提前结束
            if (totalCount > 0 && (nativePage - 1) * AO3_NATIVE_PAGE_SIZE >= totalCount) {
                if (isColdCacheStale) {
                    coldCacheWorks = null;
                    isColdCacheStale = false;
                }
                Ao3SearchResult result = buildSearchResultLocked(requestedPage, requestedPageSize, startIndex, endIndex);
                postSearchResultSuccess(callback, result);
                return;
            }
        }

        ensureCloudflareSolverActivity();
        if (apiService == null) {
            postError(callback, new IllegalStateException("ApiService is null"));
            return;
        }

        apiService.searchWorks(params, nativePage, AO3_NATIVE_PAGE_SIZE, mission, new Ao3ApiService.Callback<Ao3SearchResult>() {
            @Override
            public void onSuccess(Ao3SearchResult pageResult) {
                boolean reachedEnd = false;
                synchronized (Ao3DataManager.this) {
                    if (token != currentRequestToken) {
                        logD("fetchMissingPages onSuccess: token expired, ignoring response for page " + nativePage);
                        return;
                    }

                    List<Ao3WorkItem> works = pageResult.getWorks();
                    int baseIndex = (nativePage - 1) * AO3_NATIVE_PAGE_SIZE;
                    for (int k = 0; k < works.size(); k++) {
                        int workIndex = baseIndex + k;
                        nativePageCache.remove(workIndex);
                        nativePageCache.put(workIndex, works.get(k));
                    }
                    totalCount = pageResult.getTotalCount();
                    applyEvictionPolicyLocked();

                    // 如果作品数不足原生单页容量或为空，说明已达真实末尾
                    if (works.size() < AO3_NATIVE_PAGE_SIZE) {
                        reachedEnd = true;
                    }
                }

                if (reachedEnd) {
                    // 后续缺失的原生页无需再请求
                    Ao3SearchResult result;
                    synchronized (Ao3DataManager.this) {
                        if (token != currentRequestToken) return;
                        if (isColdCacheStale) {
                            coldCacheWorks = null;
                            isColdCacheStale = false;
                        }
                        result = buildSearchResultLocked(requestedPage, requestedPageSize, startIndex, endIndex);
                    }
                    postSearchResultSuccess(callback, result);
                } else {
                    // 继续抓取下一个缺失页
                    fetchMissingPages(token, params, missingPages, index + 1, requestedPage, requestedPageSize, startIndex, endIndex, mission, callback);
                }
            }

            @Override
            public void onError(Throwable error) {
                synchronized (Ao3DataManager.this) {
                    if (token != currentRequestToken) {
                        return;
                    }
                }
                logE("fetchMissingPages onError for native page " + nativePage, error);
                postError(callback, error);
            }
        });
    }

    /**
     * 根据全局作品偏移区间 [startIndex, endIndex) 从已暂留的作品构建 UI 所需切片
     */
    @NonNull
    private Ao3SearchResult buildSearchResultLocked(int requestedPage, int requestedPageSize, int startIndex, int endIndex) {
        int targetEnd = totalCount > 0 ? Math.min(endIndex, totalCount) : endIndex;
        List<Ao3WorkItem> slice = new ArrayList<>(Math.max(0, targetEnd - startIndex));

        for (int i = startIndex; i < targetEnd; i++) {
            Ao3WorkItem work = nativePageCache.get(i);
            if (work != null) {
                slice.add(work);
            }
        }

        int uiTotalPages = totalCount > 0 ? (int) Math.ceil((double) totalCount / requestedPageSize) : 1;
        return new Ao3SearchResult(slice, totalCount, requestedPage, Math.max(1, uiTotalPages), requestedPageSize);
    }

    /**
     * 先入先出 (FIFO) 淘汰超额数据，确保总作品数不超过 MAX_IN_MEMORY_WORKS (2500 篇)
     */
    private void applyEvictionPolicyLocked() {
        int evictedCount = 0;
        Iterator<Map.Entry<Integer, Ao3WorkItem>> it = nativePageCache.entrySet().iterator();
        while (nativePageCache.size() > MAX_IN_MEMORY_WORKS && it.hasNext()) {
            it.next();
            it.remove();
            evictedCount++;
        }
        if (evictedCount > 0) {
            logD("FIFO evicted " + evictedCount + " works, remaining=" + nativePageCache.size());
        }
    }

    private void ensureCloudflareSolverActivity() {
        if (context == null) return;
        try {
            android.app.Activity act = Ao3CloudflareSolver.findActivity(context);
            if (act != null) {
                Ao3CloudflareSolver.setActivity(act);
            }
        } catch (Throwable ignored) {}
    }

    @Nullable
    private ShelfManager resolveShelfManager() {
        if (testShelfManager != null) {
            return testShelfManager;
        }
        if (context != null) {
            try {
                return ShelfManager.getInstance(context);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private void syncWorksShelfStatus(@Nullable List<Ao3WorkItem> works) {
        if (works == null || works.isEmpty()) {
            return;
        }
        ShelfManager sm = resolveShelfManager();
        if (sm != null) {
            sm.syncWorksInShelfStatus(works);
        }
    }

    private void postSearchResultSuccess(@NonNull Ao3ApiService.Callback<Ao3SearchResult> callback,
                                         @NonNull Ao3SearchResult result) {
        syncWorksShelfStatus(result.getWorks());
        postSuccess(callback, result);
    }

    private <T> void postSuccess(Ao3ApiService.Callback<T> callback, T result) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                callback.onSuccess(result);
                return;
            }
        } catch (Throwable ignored) {
            callback.onSuccess(result);
            return;
        }

        if (mainHandler != null) {
            try {
                mainHandler.post(() -> callback.onSuccess(result));
                return;
            } catch (Throwable ignored) {}
        }
        callback.onSuccess(result);
    }

    private <T> void postError(Ao3ApiService.Callback<T> callback, Throwable error) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                callback.onError(error);
                return;
            }
        } catch (Throwable ignored) {
            callback.onError(error);
            return;
        }

        if (mainHandler != null) {
            try {
                mainHandler.post(() -> callback.onError(error));
                return;
            } catch (Throwable ignored) {}
        }
        callback.onError(error);
    }

    private static void logD(String msg) {
        try {
            Log.d(TAG, msg);
        } catch (Throwable ignored) {}
    }

    private static void logE(String msg, Throwable tr) {
        try {
            Log.e(TAG, msg, tr);
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // 透传基础网络服务（使 UI 完全与 ApiService 解耦）
    // =========================================================================

    public void getSuggestions(@NonNull String query, @NonNull String category, @NonNull Ao3ApiService.Callback<List<Ao3Suggestion>> callback) {
        String cacheKey = category.toLowerCase(java.util.Locale.ROOT) + ":" + query.trim().toLowerCase(java.util.Locale.ROOT);
        synchronized (suggestionCache) {
            List<Ao3Suggestion> cached = suggestionCache.get(cacheKey);
            if (cached != null) {
                postSuccess(callback, new ArrayList<>(cached));
                return;
            }
        }

        if (apiService != null) {
            apiService.getSuggestions(query, category, new Ao3ApiService.Callback<List<Ao3Suggestion>>() {
                @Override
                public void onSuccess(List<Ao3Suggestion> result) {
                    if (result != null && !result.isEmpty()) {
                        synchronized (suggestionCache) {
                            suggestionCache.put(cacheKey, new ArrayList<>(result));
                        }
                    }
                    postSuccess(callback, result);
                }

                @Override
                public void onError(Throwable error) {
                    postError(callback, error);
                }
            });
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void clearSuggestionCache() {
        synchronized (suggestionCache) {
            suggestionCache.clear();
        }
    }

    public void downloadWork(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<File> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.downloadWork(work, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void downloadWorkUpdate(@NonNull Ao3WorkItem work,
                                   @Nullable File targetFile,
                                   @Nullable String preferredDownloadUrl,
                                   @Nullable ProgressVisualMission mission,
                                   @NonNull Ao3ApiService.Callback<File> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.downloadWorkUpdate(work, targetFile, preferredDownloadUrl, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void checkWorkUpdate(@NonNull String workId, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Ao3WorkRemoteSnapshot> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.checkWorkUpdate(workId, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void downloadWorkToShelf(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Boolean> callback) {
        downloadWorkToShelf(work, null, mission, callback);
    }

    public void downloadWorkToShelf(@NonNull Ao3WorkItem work,
                                    @Nullable String targetShelfId,
                                    @Nullable ProgressVisualMission mission,
                                    @NonNull Ao3ApiService.Callback<Boolean> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.downloadWorkToShelf(work, targetShelfId, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void getSeries(@NonNull String seriesId, int page, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Ao3SeriesResult> callback) {
        if (apiService != null) {
            apiService.getSeries(seriesId, page, mission, new Ao3ApiService.Callback<Ao3SeriesResult>() {
                @Override
                public void onSuccess(Ao3SeriesResult result) {
                    if (result != null) {
                        syncWorksShelfStatus(result.getWorks());
                    }
                    postSuccess(callback, result);
                }

                @Override
                public void onError(Throwable error) {
                    postError(callback, error);
                }
            });
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void recordWorkHit(@NonNull String workId, @NonNull Ao3ApiService.Callback<Boolean> callback) {
        String cleanId = workId.trim();
        if (cleanId.isEmpty()) {
            postSuccess(callback, false);
            return;
        }
        if (apiService != null) {
            apiService.recordWorkHit(cleanId, callback);
        } else {
            postSuccess(callback, false);
        }
    }

    public void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Ao3KudosResult> callback) {
        postKudos(workId, csrfToken, mission, true, callback);
    }

    public void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, boolean allowInteractiveSolver, @NonNull Ao3ApiService.Callback<Ao3KudosResult> callback) {
        if (allowInteractiveSolver) {
            ensureCloudflareSolverActivity();
        }
        if (apiService != null) {
            apiService.postKudos(workId, csrfToken, mission, allowInteractiveSolver, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void postKudos(@NonNull String workId, @Nullable String csrfToken, @NonNull Ao3ApiService.Callback<Ao3KudosResult> callback) {
        postKudos(workId, csrfToken, null, callback);
    }

    public void postKudos(@NonNull String workId, @NonNull Ao3ApiService.Callback<Ao3KudosResult> callback) {
        postKudos(workId, null, null, callback);
    }

    public void getChapterList(@NonNull String workId,
                               @Nullable ProgressVisualMission mission,
                               @NonNull Ao3ApiService.Callback<List<Ao3ChapterEntry>> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.getChapterList(workId, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void getChapterList(@NonNull String workId,
                               @NonNull Ao3ApiService.Callback<List<Ao3ChapterEntry>> callback) {
        getChapterList(workId, null, callback);
    }

    public void getComments(@NonNull String workId,
                            @Nullable String chapterId,
                            int page,
                            @Nullable ProgressVisualMission mission,
                            @NonNull Ao3ApiService.Callback<Ao3CommentPageResult> callback) {
        ensureCloudflareSolverActivity();
        if (apiService != null) {
            apiService.getComments(workId, chapterId, page, mission, callback);
        } else {
            postError(callback, new IllegalStateException("ApiService is null"));
        }
    }

    public void getComments(@NonNull String workId,
                            @Nullable String chapterId,
                            int page,
                            @NonNull Ao3ApiService.Callback<Ao3CommentPageResult> callback) {
        getComments(workId, chapterId, page, null, callback);
    }
    /**
     * 从本地 HTML 文件中解析并提取 AO3 Work ID
     */
    @Nullable
    public static String extractWorkIdFromFile(@Nullable File file) {
        return io.github.lecret4.zreader.util.Ao3Utils.extractWorkId(file);
    }

    /**
     * 检索指定作品在本地磁盘上的离线文件
     */
    @Nullable
    public static File findDownloadedWorkFile(@Nullable Context context, @Nullable Ao3WorkItem work) {
        if (context == null || work == null) return null;
        return findDownloadedWorkFile(context, work.getId(), work.getTitle());
    }

    /**
     * 根据作品 ID 和篇名在作品目录中定位已下载的 HTML 文件（统一委托 StorageManager）
     */
    @Nullable
    public static File findDownloadedWorkFile(@Nullable Context context, @Nullable String workId, @Nullable String title) {
        if (context == null || workId == null || workId.trim().isEmpty()) return null;
        return io.github.lecret4.zreader.storage.StorageManager.getInstance(context).findDownloadedWorkFile(workId, title);
    }

    // =========================================================================
    // 状态查询接口 (用于调试、监控与自动化测试)
    // =========================================================================

    public synchronized boolean isColdCacheStale() {
        return isColdCacheStale;
    }

    public synchronized int getCachedPagesCount() {
        java.util.HashSet<Integer> pages = new java.util.HashSet<>();
        for (Integer index : nativePageCache.keySet()) {
            pages.add((index / AO3_NATIVE_PAGE_SIZE) + 1);
        }
        return pages.size();
    }

    public synchronized int getCachedWorksCount() {
        return nativePageCache.size();
    }

    public synchronized int getTotalCount() {
        return totalCount;
    }

    public synchronized Ao3FilterParams getCurrentFilter() {
        return currentFilter != null ? currentFilter.clone() : null;
    }
}
