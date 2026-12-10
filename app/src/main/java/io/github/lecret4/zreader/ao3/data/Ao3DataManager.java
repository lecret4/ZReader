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
import io.github.lecret4.zreader.ao3.model.Ao3AuthorProfile;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorResult;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesResult;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AO3 数据管理中枢 (Ao3DataManager)
 * 职责：
 * 1. 位于 UI 与网络服务之间的统一委托中枢 (Response -> Data Manager -> UI)。
 * 2. 维度桥接：将 AO3 原生 20 篇/页 (?page=N) 的离散响应按需映射为 UI 所需的虚拟页切片 (如 50 篇/页)。
 * 3. 响应缓存与时效控制完全下沉至 {@link Ao3RealApiService} 统一网络缓存层，本层不保留任何作品或检索分页缓存。
 */
public class Ao3DataManager {

    private static final String TAG = "Ao3DataManager";

    /** AO3 原生接口单页固定作品数 */
    public static final int AO3_NATIVE_PAGE_SIZE = 20;

    /** 首屏预水合的最大作品数量（覆盖单屏可见卡片，避免扫描整页导致卡顿） */
    public static final int FIRST_SCREEN_PREHYDRATE_COUNT = 5;

    private static volatile Ao3DataManager sInstance;

    private final Context context;
    @Nullable
    private final ShelfManager testShelfManager;
    private Handler mainHandler;
    private Ao3ApiService apiService;
    private final ExecutorService prehydrateExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Ao3FirstScreenPrehydrate");
        t.setDaemon(true);
        return t;
    });

    private int currentRequestToken = 0;
    @Nullable
    private volatile Ao3AutocompleteEngine autocompleteEngine;

    public static Ao3DataManager getInstance(Context context) {
        if (sInstance == null) {
            synchronized (Ao3DataManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3DataManager(context != null ? context.getApplicationContext() : null);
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
        Ao3AutocompleteEngine engine = this.autocompleteEngine;
        if (engine != null) {
            engine.setApiService(apiService);
        }
    }

    /**
     * 重置当前检索会话，使在途旧请求回调失效。
     */
    public synchronized void resetSession() {
        currentRequestToken++;
    }

    /**
     * UI 获取作品列表的唯一数据入口：始终直接请求 API 服务，由 API 层透明决定是否命中网络响应缓存。
     *
     * @param params   筛选参数
     * @param page     UI 请求的虚拟页码 (1-based)
     * @param pageSize UI 请求的每页作品数量 (如 20 或 50)
     * @param callback 异步回调，主线程投递
     */
    public void getWorks(@NonNull Ao3FilterParams params, int page, int pageSize, @Nullable ProgressVisualMission mission, @NonNull Ao3ApiService.Callback<Ao3SearchResult> callback) {
        if (params.isDefault()) {
            resetSession();
            postSuccess(callback, new Ao3SearchResult(Collections.emptyList(), 0, 1, 1, pageSize));
            return;
        }

        final int requestedPage = Math.max(1, page);
        final int requestedPageSize = Math.max(1, pageSize);
        final int startIndex = (requestedPage - 1) * requestedPageSize;
        final int endIndex = startIndex + requestedPageSize;

        final int token;
        synchronized (this) {
            token = ++currentRequestToken;
        }

        List<Integer> requiredNativePages = new ArrayList<>();
        for (int i = startIndex; i < endIndex; i++) {
            int p = (i / AO3_NATIVE_PAGE_SIZE) + 1;
            if (!requiredNativePages.contains(p)) {
                requiredNativePages.add(p);
            }
        }

        ensureCloudflareSolverActivity();
        Map<Integer, Ao3WorkItem> collectedWorks = new LinkedHashMap<>();
        int[] observedTotalCount = new int[]{0};
        fetchNativePagesSequentially(token, params.clone(), requiredNativePages, 0,
                collectedWorks, observedTotalCount,
                requestedPage, requestedPageSize, startIndex, endIndex, mission, callback);
    }

    private void fetchNativePagesSequentially(int token,
                                              Ao3FilterParams params,
                                              List<Integer> nativePages,
                                              int index,
                                              Map<Integer, Ao3WorkItem> collectedWorks,
                                              int[] observedTotalCount,
                                              int requestedPage,
                                              int requestedPageSize,
                                              int startIndex,
                                              int endIndex,
                                              @Nullable ProgressVisualMission mission,
                                              Ao3ApiService.Callback<Ao3SearchResult> callback) {
        if (index >= nativePages.size()) {
            synchronized (this) {
                if (token != currentRequestToken) {
                    return;
                }
            }
            postSearchResultSuccess(token, callback, buildSearchResult(
                    collectedWorks, observedTotalCount[0], requestedPage, requestedPageSize, startIndex, endIndex));
            return;
        }

        int nativePage = nativePages.get(index);
        synchronized (this) {
            if (token != currentRequestToken) {
                return;
            }
        }
        if (observedTotalCount[0] > 0 && (nativePage - 1) * AO3_NATIVE_PAGE_SIZE >= observedTotalCount[0]) {
            postSearchResultSuccess(token, callback, buildSearchResult(
                    collectedWorks, observedTotalCount[0], requestedPage, requestedPageSize, startIndex, endIndex));
            return;
        }

        ensureCloudflareSolverActivity();
        if (apiService == null) {
            postError(callback, new IllegalStateException("ApiService is null"));
            return;
        }

        apiService.searchWorks(params, nativePage, AO3_NATIVE_PAGE_SIZE, mission, new Ao3ApiService.Callback<Ao3SearchResult>() {
            @Override
            public void onSuccess(Ao3SearchResult pageResult) {
                synchronized (Ao3DataManager.this) {
                    if (token != currentRequestToken) {
                        logD("fetchNativePages onSuccess: token expired, ignoring response for page " + nativePage);
                        return;
                    }
                }

                List<Ao3WorkItem> works = pageResult.getWorks();
                int baseIndex = (nativePage - 1) * AO3_NATIVE_PAGE_SIZE;
                for (int k = 0; k < works.size(); k++) {
                    collectedWorks.put(baseIndex + k, works.get(k));
                }
                observedTotalCount[0] = pageResult.getTotalCount();

                boolean reachedEnd = works.size() < AO3_NATIVE_PAGE_SIZE;
                if (reachedEnd) {
                    postSearchResultSuccess(token, callback, buildSearchResult(
                            collectedWorks, observedTotalCount[0], requestedPage, requestedPageSize, startIndex, endIndex));
                } else {
                    fetchNativePagesSequentially(token, params, nativePages, index + 1,
                            collectedWorks, observedTotalCount,
                            requestedPage, requestedPageSize, startIndex, endIndex, mission, callback);
                }
            }

            @Override
            public void onError(Throwable error) {
                synchronized (Ao3DataManager.this) {
                    if (token != currentRequestToken) {
                        return;
                    }
                }
                logE("fetchNativePages onError for native page " + nativePage, error);
                postError(callback, error);
            }
        });
    }

    @NonNull
    private static Ao3SearchResult buildSearchResult(@NonNull Map<Integer, Ao3WorkItem> collectedWorks,
                                                     int totalCount,
                                                     int requestedPage,
                                                     int requestedPageSize,
                                                     int startIndex,
                                                     int endIndex) {
        int targetEnd = totalCount > 0 ? Math.min(endIndex, totalCount) : endIndex;
        List<Ao3WorkItem> slice = new ArrayList<>(Math.max(0, targetEnd - startIndex));
        for (int i = startIndex; i < targetEnd; i++) {
            Ao3WorkItem work = collectedWorks.get(i);
            if (work != null) {
                slice.add(work);
            }
        }
        int uiTotalPages = totalCount > 0 ? (int) Math.ceil((double) totalCount / requestedPageSize) : 1;
        return new Ao3SearchResult(slice, totalCount, requestedPage, Math.max(1, uiTotalPages), requestedPageSize);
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

    @NonNull
    public static List<Ao3WorkItem> selectFirstScreenWorks(@Nullable List<Ao3WorkItem> works, int startIndex) {
        if (works == null || works.isEmpty()) {
            return Collections.emptyList();
        }
        int safeStart = Math.max(0, Math.min(startIndex, works.size() - 1));
        int safeEnd = Math.min(works.size(), safeStart + FIRST_SCREEN_PREHYDRATE_COUNT);
        if (safeStart >= safeEnd) {
            return Collections.emptyList();
        }
        return new ArrayList<>(works.subList(safeStart, safeEnd));
    }

    private synchronized boolean isRequestTokenCurrent(int expectedToken) {
        return expectedToken == currentRequestToken;
    }

    private boolean isAo3WorkTranslationEnabled() {
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm == null && context != null) {
                sm = SettingManager.getInstance(context);
            }
            return sm != null && Boolean.TRUE.equals(sm.get(SettingKey.AO3_TRANSLATION_ENABLED));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean shouldPrehydrateFirstScreen(@Nullable TranslatableUnit headerUnit,
                                                @Nullable List<Ao3WorkItem> works) {
        if (!isAo3WorkTranslationEnabled()) {
            return false;
        }
        if (context == null && AppServices.getTranslationRepository() == null) {
            return false;
        }
        return headerUnit != null || (works != null && !works.isEmpty());
    }

    private void hydrateFirstScreenUnits(@Nullable TranslatableUnit headerUnit,
                                         @Nullable List<Ao3WorkItem> works) {
        List<Ao3WorkItem> firstScreenWorks = selectFirstScreenWorks(works, 0);
        if (headerUnit == null && firstScreenWorks.isEmpty()) {
            return;
        }
        List<TranslatableUnit> units = new ArrayList<>(firstScreenWorks.size() + (headerUnit != null ? 1 : 0));
        if (headerUnit != null) {
            units.add(headerUnit);
        }
        units.addAll(firstScreenWorks);
        TranslationCoordinator.getInstance().hydrateCachedUnits(units, SettingContext.workInfo());
    }

    private <T> void deliverWithFirstScreenHydration(@Nullable TranslatableUnit headerUnit,
                                                     @Nullable List<Ao3WorkItem> works,
                                                     @NonNull Ao3ApiService.Callback<T> callback,
                                                     @NonNull T result,
                                                     int expectedToken) {
        if (!shouldPrehydrateFirstScreen(headerUnit, works)) {
            postSuccess(callback, result);
            return;
        }

        boolean isMainThread = false;
        try {
            isMainThread = (Looper.myLooper() == Looper.getMainLooper());
        } catch (Throwable ignored) {
        }

        if (isMainThread && mainHandler != null) {
            prehydrateExecutor.execute(() -> {
                if (expectedToken >= 0 && !isRequestTokenCurrent(expectedToken)) {
                    return;
                }
                hydrateFirstScreenUnits(headerUnit, works);
                if (expectedToken >= 0 && !isRequestTokenCurrent(expectedToken)) {
                    return;
                }
                postSuccess(callback, result);
            });
            return;
        }

        hydrateFirstScreenUnits(headerUnit, works);
        postSuccess(callback, result);
    }

    private void postSearchResultSuccess(int token,
                                         @NonNull Ao3ApiService.Callback<Ao3SearchResult> callback,
                                         @NonNull Ao3SearchResult result) {
        syncWorksShelfStatus(result.getWorks());
        deliverWithFirstScreenHydration(null, result.getWorks(), callback, result, token);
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
    // 联想推荐黑盒引擎与基础网络服务透传
    // =========================================================================

    @NonNull
    public Ao3AutocompleteEngine getAutocompleteEngine() {
        Ao3AutocompleteEngine current = autocompleteEngine;
        if (current == null) {
            synchronized (this) {
                current = autocompleteEngine;
                if (current == null) {
                    Ao3FilterHistoryQueue historyQueue = context != null ? Ao3FilterHistoryQueue.getInstance(context) : null;
                    Ao3FilterFavoriteStore favoriteStore = context != null ? Ao3FilterFavoriteStore.getInstance(context) : null;
                    current = new Ao3AutocompleteEngine(context, apiService, historyQueue, favoriteStore);
                    autocompleteEngine = current;
                }
            }
        }
        return current;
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
                        deliverWithFirstScreenHydration(result.getDetails(), result.getWorks(), callback, result, -1);
                    } else {
                        postSuccess(callback, null);
                    }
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

    public void getAuthorWorks(@NonNull String authorName,
                               @Nullable String authorPath,
                               @Nullable String fandomId,
                               @Nullable String fandomName,
                               int page,
                               @Nullable ProgressVisualMission mission,
                               @NonNull Ao3ApiService.Callback<Ao3AuthorResult> callback) {
        if (apiService != null) {
            apiService.getAuthorWorks(authorName, authorPath, fandomId, fandomName, page, mission, new Ao3ApiService.Callback<Ao3AuthorResult>() {
                @Override
                public void onSuccess(Ao3AuthorResult result) {
                    if (result != null) {
                        syncWorksShelfStatus(result.getWorks());
                        deliverWithFirstScreenHydration(result.getDetails(), result.getWorks(), callback, result, -1);
                    } else {
                        postSuccess(callback, null);
                    }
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

    public void getAuthorSeries(@NonNull String authorName,
                                @Nullable String authorPath,
                                int page,
                                @Nullable ProgressVisualMission mission,
                                @NonNull Ao3ApiService.Callback<Ao3AuthorResult> callback) {
        if (apiService != null) {
            apiService.getAuthorSeries(authorName, authorPath, page, mission, new Ao3ApiService.Callback<Ao3AuthorResult>() {
                @Override
                public void onSuccess(Ao3AuthorResult result) {
                    if (result != null) {
                        deliverWithFirstScreenHydration(result.getDetails(), result.getWorks(), callback, result, -1);
                    } else {
                        postSuccess(callback, null);
                    }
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

    public void getAuthorProfile(@NonNull String authorName,
                                 @Nullable String authorPath,
                                 @NonNull Ao3ApiService.Callback<Ao3AuthorProfile> callback) {
        if (apiService != null) {
            apiService.getAuthorProfile(authorName, authorPath, new Ao3ApiService.Callback<Ao3AuthorProfile>() {
                @Override
                public void onSuccess(Ao3AuthorProfile result) {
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
}
