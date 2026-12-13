package io.github.lecret4.zreader.storage;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.storage.db.Ao3CacheTier;
import io.github.lecret4.zreader.storage.db.Ao3NetworkCacheBackend;
import io.github.lecret4.zreader.storage.db.Ao3NetworkCacheDbHelper;
import io.github.lecret4.zreader.storage.db.ChapterCacheDbHelper;
import io.github.lecret4.zreader.storage.db.InMemoryAo3NetworkCacheBackend;
import io.github.lecret4.zreader.storage.db.TranslationDbHelper;
import io.github.lecret4.zreader.storage.file.JsonFileStore;
import io.github.lecret4.zreader.storage.mlkit.MlKitModelStorageHelper;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;
import io.github.lecret4.zreader.storage.web.WebKitStorageHelper;
import io.github.lecret4.zreader.storage.works.WorksFileStore;
import io.github.lecret4.zreader.util.AppServices;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 统一存储引擎外观实现类 (StorageManager)
 *
 * 职责：
 * 完整实现 IStorageService 接口，将全 App 持久化写入、删除与孤儿数据清理统一路由至：
 * - JsonFileStore：书架、阅读进度、足迹、稍后赞队列、AO3 页面缓存等 JSON 文件原子读写
 * - PreferencesStore：三层设置、加密凭据（AI/Cookie/Session）、Hit/Kudos 24h 去重与点赞冷却等 SP 存储
 * - WorksFileStore：works/ 目录下载落盘、本地/SAF 文件重命名与物理删除、SAF URI 权限管理
 * - ChapterCacheDbHelper / TranslationDbHelper：SQLite 章节目录与译文缓存
 * - WebKitStorageHelper / MlKitModelStorageHelper：WebKit Cookie 与离线模型物理目录清理
 */
public class StorageManager implements IStorageService {

    private static final String TAG = "StorageManager";

    public static final String FILE_SHELVES_JSON = "zreader_shelves.json";
    public static final String FILE_SHELF_NOTE_COLORS_JSON = "shelf_note_colors.json";
    public static final String FILE_ALL_BOOKS_NOTE_JSON = "shelf_all_note.json";
    public static final String FILE_PROGRESS_JSON = "reading_progress.json";
    public static final String FILE_FOOTPRINTS_JSON = "footprints.json";
    public static final String FILE_LATER_KUDOS_JSON = "later_kudos.json";
    public static final String FILE_AO3_FILTER_HISTORY_JSON = "ao3_filter_history.json";
    public static final String FILE_AO3_FILTER_FAVORITES_JSON = "ao3_filter_favorites.json";
    public static final String FILE_AO3_FILTER_LAYOUT_JSON = "ao3_filter_layout.json";
    public static final String FILE_GLOSSARY_JSON = "glossary.json";
    public static final String FILE_CUSTOM_FONTS_JSON = "custom_fonts.json";
    public static final String FILE_AO3_CACHE_JSON = "ao3_page_cache.json";
    public static final String DIR_FONTS = "fonts";
    public static final String DIR_BACKGROUNDS = "backgrounds";

    private static final long WORK_DEDUP_WINDOW_MS = 24L * 60L * 60L * 1000L;

    private static volatile StorageManager instance;

    @Nullable
    private Context appContext;
    @Nullable
    private File filesDir;
    private JsonFileStore jsonFileStore;
    private PreferencesStore preferencesStore;
    private WorksFileStore worksFileStore;
    @Nullable
    private ChapterCacheDbHelper chapterDb;
    @Nullable
    private TranslationDbHelper translationDb;
    @Nullable
    private Ao3NetworkCacheBackend networkCacheBackend;
    private final WebKitStorageHelper webKitHelper = new WebKitStorageHelper();
    @Nullable
    private MlKitModelStorageHelper mlKitHelper;

    private final ScheduledExecutorService debounceExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ZReader-Debounce");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ZReader-StorageBg");
        t.setDaemon(true);
        return t;
    });

    private final Object ao3CacheLock = new Object();
    @Nullable
    private ScheduledFuture<?> pendingAo3SaveFuture;
    @Nullable
    private Ao3CacheData ao3CacheMemory;
    private boolean isAo3CacheLoaded = false;

    @Nullable
    private volatile ProgressResidualCleaner progressResidualCleaner;
    @Nullable
    private volatile SettingsResidualCleaner settingsResidualCleaner;

    public static StorageManager getInstance(@Nullable Context context) {
        if (instance == null) {
            synchronized (StorageManager.class) {
                if (instance == null) {
                    Context ctx = (context != null) ? context.getApplicationContext() : AppServices.getAppContext();
                    instance = new StorageManager(ctx);
                }
            }
        } else if (instance.appContext == null && (context != null || AppServices.getAppContext() != null)) {
            synchronized (StorageManager.class) {
                if (instance.appContext == null) {
                    Context ctx = (context != null) ? context.getApplicationContext() : AppServices.getAppContext();
                    instance.attachAndroidContext(ctx);
                }
            }
        }
        return instance;
    }

    @NonNull
    public static StorageManager createForTesting(@NonNull File testFilesDir) {
        return createForTesting(testFilesDir, PreferencesStore.createInMemoryBackend(), new File(testFilesDir, "works"));
    }

    @NonNull
    public static StorageManager createForTesting(@NonNull File testFilesDir,
                                                  @NonNull PreferencesStore.Backend prefsBackend,
                                                  @Nullable File explicitWorksDir) {
        return new StorageManager(testFilesDir, prefsBackend, explicitWorksDir);
    }

    private StorageManager(@Nullable Context context) {
        if (context != null) {
            attachAndroidContext(context.getApplicationContext());
        } else {
            this.preferencesStore = new PreferencesStore((Context) null);
            this.worksFileStore = new WorksFileStore(null, null);
        }
    }

    private StorageManager(@NonNull File testFilesDir,
                           @NonNull PreferencesStore.Backend prefsBackend,
                           @Nullable File explicitWorksDir) {
        this.appContext = null;
        this.filesDir = testFilesDir;
        if (!testFilesDir.exists()) {
            testFilesDir.mkdirs();
        }
        this.jsonFileStore = new JsonFileStore(testFilesDir);
        this.preferencesStore = new PreferencesStore(prefsBackend);
        this.worksFileStore = new WorksFileStore(null, testFilesDir, explicitWorksDir);
        this.mlKitHelper = new MlKitModelStorageHelper(null);
        this.networkCacheBackend = new InMemoryAo3NetworkCacheBackend();
    }

    public void setNetworkCacheBackendForTesting(@Nullable Ao3NetworkCacheBackend backend) {
        this.networkCacheBackend = backend;
    }

    private void attachAndroidContext(@Nullable Context context) {
        if (context == null) {
            return;
        }
        this.appContext = context.getApplicationContext();
        this.filesDir = this.appContext.getFilesDir();
        this.jsonFileStore = new JsonFileStore(this.filesDir);
        this.preferencesStore = new PreferencesStore(this.appContext);
        this.worksFileStore = new WorksFileStore(this.appContext, this.filesDir);
        this.mlKitHelper = new MlKitModelStorageHelper(this.appContext);
        if (this.chapterDb == null) {
            this.chapterDb = ChapterCacheDbHelper.getInstance(this.appContext);
        }
        if (this.translationDb == null) {
            this.translationDb = TranslationDbHelper.getInstance(this.appContext);
        }
        if (this.networkCacheBackend == null) {
            this.networkCacheBackend = Ao3NetworkCacheDbHelper.getInstance(this.appContext);
        }
    }

    @NonNull
    public PreferencesStore getPreferencesStore() {
        return preferencesStore;
    }

    // =========================================================================
    // 1. JSON 文档存储 (Shelves / Progress / Footprints / LaterKudos / Ao3Cache)
    // =========================================================================

    @Override
    public boolean hasShelvesFile() {
        return jsonFileStore != null && jsonFileStore.exists(FILE_SHELVES_JSON);
    }

    @Nullable
    @Override
    public String loadShelvesJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_SHELVES_JSON) : null;
    }

    @Override
    public void saveShelvesJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_SHELVES_JSON, json);
        }
    }

    @Override
    public void saveShelvesJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_SHELVES_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadShelfNoteColorHistoryJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_SHELF_NOTE_COLORS_JSON) : null;
    }

    @Override
    public void saveShelfNoteColorHistoryJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_SHELF_NOTE_COLORS_JSON, json);
        }
    }

    @Override
    public void saveShelfNoteColorHistoryJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_SHELF_NOTE_COLORS_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadAllBooksNoteJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_ALL_BOOKS_NOTE_JSON) : null;
    }

    @Override
    public void saveAllBooksNoteJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_ALL_BOOKS_NOTE_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadReadingProgressJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_PROGRESS_JSON) : null;
    }

    @Override
    public void saveReadingProgressJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_PROGRESS_JSON, json);
        }
    }

    @Override
    public void saveReadingProgressJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_PROGRESS_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadFootprintsJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_FOOTPRINTS_JSON) : null;
    }

    @Override
    public void saveFootprintsJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_FOOTPRINTS_JSON, json);
        }
    }

    @Override
    public void saveFootprintsJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_FOOTPRINTS_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadLaterKudosJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_LATER_KUDOS_JSON) : null;
    }

    @Override
    public void saveLaterKudosJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_LATER_KUDOS_JSON, json);
        }
    }

    @Override
    public void saveLaterKudosJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_LATER_KUDOS_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadAo3FilterHistoryJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_AO3_FILTER_HISTORY_JSON) : null;
    }

    @Override
    public void saveAo3FilterHistoryJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_AO3_FILTER_HISTORY_JSON, json);
        }
    }

    @Override
    public void saveAo3FilterHistoryJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_AO3_FILTER_HISTORY_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadAo3FilterFavoritesJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_AO3_FILTER_FAVORITES_JSON) : null;
    }

    @Override
    public void saveAo3FilterFavoritesJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_AO3_FILTER_FAVORITES_JSON, json);
        }
    }

    @Override
    public void saveAo3FilterFavoritesJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_AO3_FILTER_FAVORITES_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadAo3FilterLayoutJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_AO3_FILTER_LAYOUT_JSON) : null;
    }

    @Override
    public void saveAo3FilterLayoutJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_AO3_FILTER_LAYOUT_JSON, json);
        }
    }

    @Override
    public void saveAo3FilterLayoutJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_AO3_FILTER_LAYOUT_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadGlossaryJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_GLOSSARY_JSON) : null;
    }

    @Override
    public void saveGlossaryJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_GLOSSARY_JSON, json);
        }
    }

    @Override
    public void saveGlossaryJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_GLOSSARY_JSON, json);
        }
    }

    @Nullable
    @Override
    public String loadCustomFontsJson() {
        return jsonFileStore != null ? jsonFileStore.readUtf8(FILE_CUSTOM_FONTS_JSON) : null;
    }

    @Override
    public void saveCustomFontsJsonSync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Sync(FILE_CUSTOM_FONTS_JSON, json);
        }
    }

    @Override
    public void saveCustomFontsJsonAsync(@NonNull String json) {
        if (jsonFileStore != null) {
            jsonFileStore.writeUtf8Async(FILE_CUSTOM_FONTS_JSON, json);
        }
    }

    private void ensureAo3CacheLoaded() {
        if (isAo3CacheLoaded) {
            return;
        }
        if (jsonFileStore == null) {
            ao3CacheMemory = Ao3CacheData.empty();
            isAo3CacheLoaded = true;
            return;
        }
        String content = jsonFileStore.readUtf8(FILE_AO3_CACHE_JSON);
        if (content == null || content.trim().isEmpty()) {
            ao3CacheMemory = Ao3CacheData.empty();
            isAo3CacheLoaded = true;
            return;
        }
        try {
            ao3CacheMemory = Ao3CacheData.fromJson(new JSONObject(content));
        } catch (Exception e) {
            safeLogE("Failed to load AO3 cache", e);
            ao3CacheMemory = Ao3CacheData.empty();
        }
        isAo3CacheLoaded = true;
    }

    @NonNull
    @Override
    public Ao3CacheData loadAo3Cache() {
        synchronized (ao3CacheLock) {
            ensureAo3CacheLoaded();
            return ao3CacheMemory != null ? ao3CacheMemory : Ao3CacheData.empty();
        }
    }

    @Override
    public void saveAo3Cache(@NonNull Ao3CacheData cacheData) {
        synchronized (ao3CacheLock) {
            ensureAo3CacheLoaded();
            this.ao3CacheMemory = cacheData != null ? cacheData : Ao3CacheData.empty();
            if (pendingAo3SaveFuture != null && !pendingAo3SaveFuture.isDone()) {
                pendingAo3SaveFuture.cancel(false);
            }
        }
        if (jsonFileStore != null) {
            jsonFileStore.submitWriteTask(this::persistAo3CacheToFileSync);
        }
    }

    @Override
    public void updateAo3ScrollPosition(@NonNull Ao3ScrollPosition scrollPosition) {
        if (scrollPosition == null) {
            return;
        }
        synchronized (ao3CacheLock) {
            ensureAo3CacheLoaded();
            if (ao3CacheMemory != null && !ao3CacheMemory.isEmpty()) {
                ao3CacheMemory.setScrollPosition(scrollPosition);
            }
            if (pendingAo3SaveFuture != null && !pendingAo3SaveFuture.isDone()) {
                pendingAo3SaveFuture.cancel(false);
            }
            pendingAo3SaveFuture = debounceExecutor.schedule(this::persistAo3CacheToFileSync, 300, TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public void clearAo3Cache() {
        synchronized (ao3CacheLock) {
            ensureAo3CacheLoaded();
            this.ao3CacheMemory = Ao3CacheData.empty();
            if (pendingAo3SaveFuture != null && !pendingAo3SaveFuture.isDone()) {
                pendingAo3SaveFuture.cancel(false);
            }
        }
        if (jsonFileStore != null) {
            jsonFileStore.submitWriteTask(this::persistAo3CacheToFileSync);
        }
    }

    @Override
    public boolean hasAo3Cache() {
        synchronized (ao3CacheLock) {
            ensureAo3CacheLoaded();
            return ao3CacheMemory != null && !ao3CacheMemory.isEmpty();
        }
    }

    @Override
    public void flushAo3Cache() {
        synchronized (ao3CacheLock) {
            if (pendingAo3SaveFuture != null && !pendingAo3SaveFuture.isDone()) {
                pendingAo3SaveFuture.cancel(false);
            }
        }
        persistAo3CacheToFileSync();
    }

    private void persistAo3CacheToFileSync() {
        if (jsonFileStore == null) {
            return;
        }
        Ao3CacheData snapshot;
        synchronized (ao3CacheLock) {
            snapshot = ao3CacheMemory != null ? ao3CacheMemory : Ao3CacheData.empty();
        }
        if (snapshot.isEmpty()) {
            jsonFileStore.deleteFileSync(FILE_AO3_CACHE_JSON);
            return;
        }
        try {
            JSONObject obj = snapshot.toJson();
            jsonFileStore.writeUtf8Sync(FILE_AO3_CACHE_JSON, obj.toString());
        } catch (Exception e) {
            safeLogE("Failed to persist AO3 cache", e);
        }
    }

    @Override
    public void flushAllFilesSync() {
        flushAo3Cache();
        if (jsonFileStore != null) {
            jsonFileStore.flushSync();
        }
    }

    // =========================================================================
    // 2. 三层设置与 UI 偏好 (PreferencesStore)
    // =========================================================================

    @NonNull
    @Override
    public Map<String, Object> loadGlobalSettings() {
        return preferencesStore.loadAllEntries(PreferencesStore.PREF_GLOBAL_SETTINGS);
    }

    @Override
    public void saveGlobalSettings(@NonNull Map<String, Object> entries, boolean sync) {
        preferencesStore.saveGlobalSettings(entries, sync);
    }

    @Override
    public void patchGlobalSettings(@NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync) {
        preferencesStore.patchGlobalSettings(toPut, toRemove, sync);
    }

    @NonNull
    @Override
    public Map<String, Object> loadWorkInfoSettings() {
        return preferencesStore.loadWorkInfoSettings();
    }

    @Override
    public void saveWorkInfoSettings(@NonNull Map<String, Object> entries, boolean sync) {
        preferencesStore.saveWorkInfoSettings(entries, sync);
    }

    @Override
    public void patchWorkInfoSettings(@NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync) {
        preferencesStore.patchWorkInfoSettings(toPut, toRemove, sync);
    }

    @Override
    public boolean deleteWorkInfoSettingsFile() {
        return preferencesStore.deleteWorkInfoSettingsFile();
    }

    @NonNull
    @Override
    public Map<String, Object> loadShelfSettings(@NonNull String shelfId) {
        return preferencesStore.loadShelfSettings(shelfId);
    }

    @Override
    public void saveShelfSettings(@NonNull String shelfId, @NonNull Map<String, Object> entries, boolean sync) {
        preferencesStore.saveShelfSettings(shelfId, entries, sync);
    }

    @Override
    public void patchShelfSettings(@NonNull String shelfId, @NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync) {
        preferencesStore.patchShelfSettings(shelfId, toPut, toRemove, sync);
    }

    @Override
    public boolean deleteShelfSettingsFile(@NonNull String shelfId) {
        return preferencesStore.deleteShelfSettingsFile(shelfId);
    }

    @NonNull
    @Override
    public List<String> listShelfOverrideIds() {
        return preferencesStore.listShelfOverrideIds();
    }

    @NonNull
    @Override
    public Map<String, Object> loadBookSettings(@NonNull String bookUri) {
        return preferencesStore.loadBookSettings(bookUri);
    }

    @Override
    public void saveBookSettings(@NonNull String bookUri, @NonNull Map<String, Object> entries, boolean sync) {
        preferencesStore.saveBookSettings(bookUri, entries, sync);
    }

    @Override
    public void patchBookSettings(@NonNull String bookUri, @NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync) {
        preferencesStore.patchBookSettings(bookUri, toPut, toRemove, sync);
    }

    @Override
    public boolean deleteBookSettingsFile(@NonNull String bookUri) {
        return preferencesStore.deleteBookSettingsFile(bookUri);
    }

    @Override
    public void migrateBookSettings(@NonNull String oldUri, @NonNull String newUri) {
        preferencesStore.migrateBookSettings(oldUri, newUri);
        SettingsResidualCleaner cleaner = this.settingsResidualCleaner;
        if (cleaner != null) {
            cleaner.migrateBookSettingsMemory(oldUri, newUri);
        }
    }

    @Override
    public float loadSettingsSplitRatio(float defaultRatio) {
        return preferencesStore.loadSettingsSplitRatio(defaultRatio);
    }

    @Override
    public void saveSettingsSplitRatio(float ratio) {
        preferencesStore.saveSettingsSplitRatio(ratio);
    }

    @Override
    public void clearSettingValueAcrossOverrides(@NonNull Collection<String> prefKeys, @NonNull String targetValue) {
        preferencesStore.clearSettingValueAcrossOverrides(prefKeys, targetValue);
    }

    @Override
    public void clearAllSettingsStorage() {
        preferencesStore.saveGlobalSettings(Collections.emptyMap(), true);
        preferencesStore.deleteWorkInfoSettingsFile();
        for (String shelfId : preferencesStore.listShelfOverrideIds()) {
            preferencesStore.deleteShelfSettingsFile(shelfId);
        }
        for (String hash : preferencesStore.listBookOverrideHashes()) {
            preferencesStore.deleteBookOverrideByHash(hash);
        }
    }

    @NonNull
    @Override
    public Set<String> collectSettingValuesAcrossOverrides(@NonNull String prefKey) {
        return preferencesStore.collectSettingValuesAcrossOverrides(prefKey);
    }

    // =========================================================================
    // 3. AI 接口配置
    // =========================================================================

    @Nullable
    @Override
    public String loadAiProfilesJson() {
        return preferencesStore.loadAiProfilesJson();
    }

    @Nullable
    @Override
    public String loadActiveAiProfileId() {
        return preferencesStore.loadActiveAiProfileId();
    }

    @Override
    public void saveAiProfiles(@NonNull String profilesJson, @Nullable String activeProfileId) {
        preferencesStore.saveAiProfiles(profilesJson, activeProfileId);
    }

    @Override
    public void clearAiProfiles() {
        preferencesStore.clearAiProfiles();
    }

    // =========================================================================
    // 4. AO3 Cookie / Session / WebKit / WorkHit / WorkKudos / RateLimit
    // =========================================================================

    @NonNull
    @Override
    public PreferencesStore.CookieStoreState loadAo3CookieState() {
        return preferencesStore.loadAo3CookieState();
    }

    @Override
    public void saveAo3CookieSet(boolean isGuestStore, @NonNull Set<String> encodedCookies) {
        preferencesStore.saveAo3CookieSet(isGuestStore, encodedCookies);
    }

    @Override
    public void saveAo3TempGuestMode(boolean enabled, boolean sync) {
        preferencesStore.saveAo3TempGuestMode(enabled, sync);
    }

    @Override
    public void clearAo3Cookies() {
        preferencesStore.clearAo3Cookies();
    }

    @NonNull
    @Override
    public PreferencesStore.SessionState loadAo3SessionState() {
        return preferencesStore.loadAo3SessionState();
    }

    @Override
    public void saveAo3SessionUsername(@Nullable String username) {
        preferencesStore.saveAo3SessionUsername(username);
    }

    @Override
    public void saveAo3GuestCommentIdentity(@Nullable String guestName, @Nullable String guestEmail) {
        preferencesStore.saveAo3GuestCommentIdentity(guestName, guestEmail);
    }

    @Override
    public void clearAo3SessionAll() {
        preferencesStore.clearAo3SessionAll();
    }

    @Override
    public void prepareWebViewCookies(@Nullable WebView webView) {
        webKitHelper.prepareWebViewCookies(webView);
    }

    @NonNull
    @Override
    public Map<String, String> readCookiesFromWebKit(@NonNull String url) {
        return webKitHelper.readCookiesFromWebKit(url);
    }

    @Nullable
    @Override
    public String getCookieHeaderFromWebKit(@NonNull String url) {
        return webKitHelper.getCookieHeaderFromWebKit(url);
    }

    @Override
    public void flushWebKitCookies() {
        webKitHelper.flush();
    }

    @Override
    public void syncCookiesToWebKit(@NonNull String domain,
                                    @NonNull List<String> activeCookieHeaders,
                                    @NonNull Collection<String> knownCookieNames) {
        webKitHelper.syncCookiesToWebKit(domain, activeCookieHeaders, knownCookieNames);
    }

    @Override
    public void expireWebKitCookie(@NonNull String domain, @NonNull String cookieName) {
        webKitHelper.expireCookie(domain, cookieName);
    }

    @Override
    public void clearAllWebKitCookies(@NonNull String domain, @NonNull Collection<String> knownCookieNames) {
        webKitHelper.clearAllCookiesForDomain(domain, knownCookieNames);
    }

    @NonNull
    @Override
    public Map<String, Long> loadWorkHitTimestamps() {
        return preferencesStore.loadWorkHitTimestamps();
    }

    @Override
    public void applyWorkHitUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
        preferencesStore.applyWorkHitUpdates(toPut, toRemove);
    }

    @NonNull
    @Override
    public Map<String, Long> loadWorkKudosTimestamps() {
        return preferencesStore.loadWorkKudosTimestamps();
    }

    @Override
    public void applyWorkKudosUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
        preferencesStore.applyWorkKudosUpdates(toPut, toRemove);
    }

    @Override
    public long loadLastKudosCommunicationTimeMs() {
        return preferencesStore.loadLastKudosCommunicationTimeMs();
    }

    @Override
    public void saveLastKudosCommunicationTimeMs(long timestampMs) {
        preferencesStore.saveLastKudosCommunicationTimeMs(timestampMs);
    }

    @Override
    public void clearRateLimitState() {
        preferencesStore.clearRateLimitState();
    }

    @Nullable
    @Override
    public PreferencesStore.ActiveReadingSession loadActiveReadingSession() {
        return preferencesStore.loadActiveReadingSession();
    }

    @Override
    public void saveActiveReadingSession(@NonNull String fileUri,
                                         @Nullable String fileTitle,
                                         @Nullable String shelfId,
                                         boolean adultConfirmed) {
        preferencesStore.saveActiveReadingSession(fileUri, fileTitle, shelfId, adultConfirmed);
    }

    @Override
    public void clearActiveReadingSession() {
        preferencesStore.clearActiveReadingSession();
    }

    @Override
    public boolean isResumeLastReadingEnabled() {
        return preferencesStore.isResumeLastReadingEnabled();
    }

    // =========================================================================
    // 5. SQLite 章节缓存与翻译缓存
    // =========================================================================

    @Nullable
    @Override
    public List<Chapter> getCachedChapters(String fileIdentifier, long fileLength, String regex) {
        return chapterDb != null ? chapterDb.getCachedChapters(fileIdentifier, fileLength, regex) : null;
    }

    @Override
    public void putCachedChapters(String fileIdentifier, long fileLength, String regex, List<Chapter> chapters, int maxCacheSizeMb) {
        if (chapterDb != null) {
            chapterDb.putCachedChapters(fileIdentifier, fileLength, regex, chapters, maxCacheSizeMb);
        }
    }

    @Override
    public void putCachedChaptersSync(String fileIdentifier, long fileLength, String regex, List<Chapter> chapters, int maxCacheSizeMb) {
        if (chapterDb != null) {
            chapterDb.putCachedChaptersSync(fileIdentifier, fileLength, regex, chapters, maxCacheSizeMb);
        }
    }

    @Override
    public void removeCachedChapters(String fileIdentifier, long fileLength, String regex) {
        if (chapterDb != null) {
            chapterDb.removeCachedChapters(fileIdentifier, fileLength, regex);
        }
    }

    @Override
    public void checkAndTrimChapterCache(int maxCacheSizeMb) {
        if (chapterDb != null) {
            chapterDb.checkAndTrimCache(maxCacheSizeMb);
        }
    }

    @Override
    public int clearChapterCacheForFileSync(@NonNull String fileIdentifier) {
        if (chapterDb == null) {
            return 0;
        }
        return chapterDb.clearCacheForIdentifiersSync(StorageUriNormalizer.collectUriVariants(fileIdentifier));
    }

    @Override
    public int clearAllChapterCacheSync() {
        return chapterDb != null ? chapterDb.clearAllSync() : 0;
    }

    @Override
    public long getChapterCacheCount() {
        return chapterDb != null ? chapterDb.getCacheCount() : 0L;
    }

    @Override
    public int getChapterCacheDistinctFileCount() {
        return chapterDb != null ? chapterDb.getDistinctFileCount() : 0;
    }

    @Override
    public long getChapterCacheSizeBytes() {
        return chapterDb != null ? chapterDb.getDatabaseSizeBytes() : 0L;
    }

    @Nullable
    @Override
    public String getTranslation(@NonNull String sourceText, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt) {
        return translationDb != null ? translationDb.getTranslation(sourceText, workId, targetLang, prompt) : null;
    }

    @NonNull
    @Override
    public Map<String, String> getTranslationsBatch(@NonNull List<String> sourceTexts, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt) {
        return translationDb != null ? translationDb.getTranslationsBatch(sourceTexts, workId, targetLang, prompt) : Collections.emptyMap();
    }

    @Override
    public void putTranslation(@NonNull String sourceText, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt, @NonNull String translatedText) {
        if (translationDb != null) {
            translationDb.putTranslation(sourceText, workId, targetLang, prompt, translatedText);
        }
    }

    @Override
    public void checkAndTrimTranslationCache(int maxCacheSizeMb) {
        if (translationDb != null) {
            translationDb.checkAndTrimCache(maxCacheSizeMb);
        }
    }

    @Override
    public int clearTranslationsForWorkIdsSync(@NonNull Collection<String> workIds) {
        return translationDb != null ? translationDb.clearForWorkIdsSync(workIds) : 0;
    }

    @Override
    public int clearTranslationsForWorkIdsAndGlobalTextsSync(@NonNull Collection<String> workIds,
                                                             @Nullable Collection<String> globalSourceTexts) {
        return translationDb != null ? translationDb.clearForWorkIdsAndGlobalTextsSync(workIds, globalSourceTexts) : 0;
    }

    @Override
    public int clearAllTranslationsSync() {
        return translationDb != null ? translationDb.clearAllSync() : 0;
    }

    @Override
    public long getTranslationCacheCount() {
        return translationDb != null ? translationDb.getCacheCount() : 0L;
    }

    @Override
    public long getTranslationCacheSizeBytes() {
        return translationDb != null ? translationDb.getDatabaseSizeBytes() : 0L;
    }

    @Nullable
    @Override
    public String getNetworkResponse(@NonNull String sessionScope,
                                     @NonNull String canonicalUrl,
                                     int shortTtlMinutes,
                                     int longTtlMinutes) {
        if (networkCacheBackend == null) {
            return null;
        }
        String cacheKey = Ao3NetworkCacheDbHelper.computeCacheKey(sessionScope, canonicalUrl);
        return networkCacheBackend.getCachedResponse(cacheKey, shortTtlMinutes, longTtlMinutes);
    }

    @Override
    public void putNetworkResponse(@NonNull String sessionScope,
                                   @NonNull String endpointGroup,
                                   @Nullable String workId,
                                   @NonNull String canonicalUrl,
                                   @NonNull Ao3CacheTier tier,
                                   @NonNull String responseBody,
                                   int maxCacheSizeMb) {
        if (networkCacheBackend == null) {
            return;
        }
        String cacheKey = Ao3NetworkCacheDbHelper.computeCacheKey(sessionScope, canonicalUrl);
        networkCacheBackend.putCachedResponse(
                cacheKey,
                sessionScope,
                endpointGroup,
                workId,
                canonicalUrl,
                tier,
                responseBody,
                maxCacheSizeMb
        );
    }

    @Override
    public void invalidateNetworkResponseForWorkEndpoint(@NonNull String workId, @NonNull String endpointGroup) {
        if (networkCacheBackend != null) {
            networkCacheBackend.invalidateWorkEndpoint(workId, endpointGroup);
        }
    }

    @Override
    public void clearNetworkResponsesForSession(@NonNull String sessionScope) {
        if (networkCacheBackend != null) {
            networkCacheBackend.clearSessionScope(sessionScope);
        }
    }

    @Override
    public void checkAndTrimNetworkCache(int maxCacheSizeMb) {
        if (networkCacheBackend != null) {
            networkCacheBackend.checkAndTrimCache(maxCacheSizeMb);
        }
    }

    @Override
    public int clearAllNetworkCacheSync() {
        return networkCacheBackend != null ? networkCacheBackend.clearAllSync() : 0;
    }

    @Override
    public long getNetworkCacheCount() {
        return networkCacheBackend != null ? networkCacheBackend.getCacheCount() : 0L;
    }

    @Override
    public long getNetworkCacheSizeBytes() {
        return networkCacheBackend != null ? networkCacheBackend.getDatabaseSizeBytes() : 0L;
    }

    // =========================================================================
    // 6. 作品物理文件、SAF 权限与 ML Kit 物理目录管理
    // =========================================================================

    @Nullable
    @Override
    public File getWorksDirectory() {
        return worksFileStore.getWorksDirectory();
    }

    @Nullable
    @Override
    public File findDownloadedWorkFile(@Nullable String workId, @Nullable String title) {
        return worksFileStore.findDownloadedWorkFile(workId, title);
    }

    @Override
    public boolean isFileInWorksDirectory(@Nullable File file) {
        return worksFileStore.isFileInWorksDirectory(file);
    }

    @NonNull
    @Override
    public File writeWorkStreamAtomically(@NonNull String workId, @Nullable String title, @NonNull InputStream input) throws IOException {
        return worksFileStore.writeWorkStreamAtomically(workId, title, input);
    }

    @NonNull
    @Override
    public File writeWorkStreamToFileAtomically(@NonNull File targetFile, @NonNull String workId, @NonNull InputStream input) throws IOException {
        return worksFileStore.writeWorkStreamToFileAtomically(targetFile, workId, input);
    }

    @NonNull
    @Override
    public List<File> listWorksFiles() {
        return worksFileStore.listWorksFiles();
    }

    @Override
    public boolean deleteWorksFile(@Nullable File file) {
        return worksFileStore.deleteWorksFile(file);
    }

    @Nullable
    @Override
    public String renameBookFile(@Nullable String oldUriStr, @Nullable String newDisplayName) {
        return worksFileStore.renameBookFile(oldUriStr, newDisplayName);
    }

    @Override
    public boolean deleteBookPhysicalFile(@Nullable String bookUri) {
        return worksFileStore.deleteBookPhysicalFile(bookUri);
    }

    @Override
    public boolean hasPersistedReadUriPermission(@Nullable Uri uri) {
        return worksFileStore.hasPersistedReadUriPermission(uri);
    }

    @Override
    public boolean takePersistableUriPermission(@Nullable Uri uri, int modeFlags) {
        return worksFileStore.takePersistableUriPermission(uri, modeFlags);
    }

    @Override
    public void releasePersistableUriPermission(@Nullable String uriStr) {
        worksFileStore.releasePersistableUriPermission(uriStr);
    }

    @Override
    public boolean cleanMlKitLanguagePairDir(@Nullable String pairDirName) {
        return mlKitHelper != null && mlKitHelper.cleanLanguagePairDir(pairDirName);
    }

    @Override
    public void cleanupOrphanedMlKitModelDirsAsync(@NonNull Set<String> validPairDirNames) {
        if (mlKitHelper == null) {
            return;
        }
        final Set<String> snapshot = new HashSet<>(validPairDirNames);
        backgroundExecutor.execute(() -> mlKitHelper.cleanupOrphanedModelDirs(snapshot));
    }

    // =========================================================================
    // 6.5 自定义字体物理文件管理
    // =========================================================================

    @Nullable
    @Override
    public File getFontsDirectory() {
        return getSubDirectory(DIR_FONTS);
    }

    @Nullable
    @Override
    public File getCustomFontFile(@NonNull String fileName) {
        return getManagedFile(getFontsDirectory(), fileName);
    }

    @NonNull
    @Override
    public File writeCustomFontStreamAtomically(@NonNull String fileName, @NonNull InputStream input) throws IOException {
        return writeStreamToDirectoryAtomically(getFontsDirectory(), fileName, input, "font");
    }

    @Override
    public boolean deleteCustomFontFile(@NonNull String fileName) {
        return deleteManagedFile(getCustomFontFile(fileName));
    }

    @Nullable
    @Override
    public File getBackgroundsDirectory() {
        return getSubDirectory(DIR_BACKGROUNDS);
    }

    @Nullable
    @Override
    public File getCustomBackgroundFile(@NonNull String fileName) {
        return getManagedFile(getBackgroundsDirectory(), fileName);
    }

    @NonNull
    @Override
    public File writeCustomBackgroundStreamAtomically(@NonNull String fileName, @NonNull InputStream input) throws IOException {
        return writeStreamToDirectoryAtomically(getBackgroundsDirectory(), fileName, input, "background");
    }

    @Override
    public boolean deleteCustomBackgroundFile(@NonNull String fileName) {
        return deleteManagedFile(getCustomBackgroundFile(fileName));
    }

    @Nullable
    private File getSubDirectory(@NonNull String dirName) {
        if (filesDir == null) {
            return null;
        }
        File dir = new File(filesDir, dirName);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @Nullable
    private static File getManagedFile(@Nullable File dir, @Nullable String fileName) {
        String safeName = sanitizeManagedFileName(fileName);
        if (dir == null || safeName == null) {
            return null;
        }
        return new File(dir, safeName);
    }

    private static boolean deleteManagedFile(@Nullable File target) {
        if (target == null || !target.exists()) {
            return false;
        }
        return target.delete();
    }

    @NonNull
    private static File writeStreamToDirectoryAtomically(@Nullable File dir,
                                                         @NonNull String fileName,
                                                         @NonNull InputStream input,
                                                         @NonNull String label) throws IOException {
        String safeName = sanitizeManagedFileName(fileName);
        if (dir == null || safeName == null) {
            throw new IOException("Invalid " + label + " directory or file name");
        }
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Failed to create " + label + " directory");
        }
        File targetFile = new File(dir, safeName);
        File tempFile = new File(dir, "." + safeName + ".tmp");
        try {
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tempFile)) {
                byte[] buf = new byte[16384];
                int len;
                while ((len = input.read(buf)) != -1) {
                    fos.write(buf, 0, len);
                }
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (Throwable ignored) {
                }
            }
            if (!tempFile.renameTo(targetFile)) {
                if (targetFile.exists() && targetFile.delete() && tempFile.renameTo(targetFile)) {
                    return targetFile;
                }
                throw new IOException("Failed to commit " + label + " file: " + safeName);
            }
            return targetFile;
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }
    }

    @Nullable
    private static String sanitizeManagedFileName(@Nullable String fileName) {
        if (fileName == null) return null;
        String trimmed = fileName.trim();
        if (trimmed.isEmpty() || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            return null;
        }
        return trimmed;
    }

    // =========================================================================
    // 7. 全链路残留清理与启动对账
    // =========================================================================

    @Override
    public void registerProgressResidualCleaner(@Nullable ProgressResidualCleaner cleaner) {
        this.progressResidualCleaner = cleaner;
    }

    @Override
    public void registerSettingsResidualCleaner(@Nullable SettingsResidualCleaner cleaner) {
        this.settingsResidualCleaner = cleaner;
    }

    @Override
    public void cleanupBookCachesOnly(@Nullable String bookUri,
                                      @Nullable String ao3WorkId,
                                      @Nullable String legacyFileName) {
        Set<String> chapterKeys = buildChapterKeys(bookUri, legacyFileName);
        if (chapterDb != null && !chapterKeys.isEmpty()) {
            chapterDb.clearCacheForIdentifiersSync(chapterKeys);
        }

        Set<String> translationWorkIds = buildTranslationWorkIds(bookUri, ao3WorkId, legacyFileName);
        if (translationDb != null && !translationWorkIds.isEmpty()) {
            translationDb.clearForWorkIdsSync(translationWorkIds);
        }
    }

    @Override
    public void cleanupBookAllResiduals(@Nullable String bookUri,
                                        @Nullable String ao3WorkId,
                                        @Nullable String legacyFileName) {
        cleanupBookCachesOnly(bookUri, ao3WorkId, legacyFileName);

        if (bookUri == null || bookUri.trim().isEmpty()) {
            return;
        }

        List<String> variants = StorageUriNormalizer.collectUriVariants(bookUri);
        if (variants.isEmpty()) {
            variants = Collections.singletonList(bookUri.trim());
        }

        // 1. 删除单书覆盖配置文件及其内存缓存
        preferencesStore.deleteBookSettingsFile(bookUri);
        SettingsResidualCleaner settingsCleaner = this.settingsResidualCleaner;
        if (settingsCleaner != null) {
            settingsCleaner.evictBookSettings(variants);
        }

        // 2. 删除精准阅读进度（优先通过已挂载的 ReadingProgressManager 内存+落盘双清，否则直接清理 JSON）
        ProgressResidualCleaner progressCleaner = this.progressResidualCleaner;
        if (progressCleaner != null) {
            progressCleaner.removeProgressForUris(variants);
        } else {
            removeProgressEntriesFromDiskDirectly(variants);
        }

        // 3. 释放 SAF PersistableUriPermission
        for (String variant : variants) {
            worksFileStore.releasePersistableUriPermission(variant);
        }

        // 4. 若被清理的书籍恰好为上次活跃阅读会话，同步清除恢复状态
        PreferencesStore.ActiveReadingSession session = preferencesStore.loadActiveReadingSession();
        if (session != null) {
            for (String variant : variants) {
                if (variant.equals(session.fileUri)) {
                    preferencesStore.clearActiveReadingSession();
                    break;
                }
            }
        }
    }

    @Override
    public void cleanupShelfResidualData(@NonNull String shelfId,
                                         @NonNull Collection<BookCleanupTarget> orphanedBooks) {
        preferencesStore.deleteShelfSettingsFile(shelfId);
        SettingsResidualCleaner settingsCleaner = this.settingsResidualCleaner;
        if (settingsCleaner != null) {
            settingsCleaner.evictShelfSettings(shelfId);
        }
        for (BookCleanupTarget book : orphanedBooks) {
            if (book != null) {
                cleanupBookAllResiduals(book.bookUri, book.ao3WorkId, book.legacyFileName);
            }
        }
    }

    @Override
    public void reconcileOrphanDataAsync(@NonNull Set<String> activeShelfIds,
                                         @NonNull Set<String> activeBookUris) {
        final Set<String> shelfIdsCopy = new HashSet<>(activeShelfIds);
        final Set<String> bookUrisCopy = new HashSet<>(activeBookUris);
        backgroundExecutor.execute(() -> reconcileOrphanDataSync(shelfIdsCopy, bookUrisCopy));
    }

    @Override
    public void reconcileOrphanDataSync(@NonNull Set<String> activeShelfIds,
                                        @NonNull Set<String> activeBookUris) {
        Set<String> activeNormBookUris = new HashSet<>();
        Set<String> activeAllBookUriStrings = new HashSet<>();
        Set<String> activeBookUriHashes = new HashSet<>();

        for (String rawUri : activeBookUris) {
            if (!StorageUriNormalizer.isValidTrackableUri(rawUri)) {
                continue;
            }
            activeAllBookUriStrings.add(rawUri);
            String norm = StorageUriNormalizer.normalizeUriKey(rawUri);
            if (!norm.isEmpty()) {
                activeNormBookUris.add(norm);
                activeAllBookUriStrings.add(norm);
            }
            for (String variant : StorageUriNormalizer.collectUriVariants(rawUri)) {
                activeAllBookUriStrings.add(variant);
                activeBookUriHashes.add(StorageUriNormalizer.md5Hex(variant));
            }
        }

        // 1. 清理不再属于任何书架或足迹的阅读进度条目
        ProgressResidualCleaner progressCleaner = this.progressResidualCleaner;
        if (progressCleaner != null) {
            progressCleaner.pruneOrphanProgress(activeNormBookUris);
        } else {
            pruneProgressFileOnDiskDirectly(activeNormBookUris);
        }

        // 2. 清理孤立的书架覆盖配置文件 (zreader_shelf_override_<shelfId>.xml)
        for (String shelfId : preferencesStore.listShelfOverrideIds()) {
            if (!activeShelfIds.contains(shelfId)) {
                preferencesStore.deleteShelfSettingsFile(shelfId);
            }
        }

        // 3. 清理孤立的单书覆盖配置文件 (zreader_book_override_<md5>.xml)
        for (String hash : preferencesStore.listBookOverrideHashes()) {
            if (!activeBookUriHashes.contains(hash)) {
                preferencesStore.deleteBookOverrideByHash(hash);
            }
        }

        SettingsResidualCleaner settingsCleaner = this.settingsResidualCleaner;
        if (settingsCleaner != null) {
            settingsCleaner.pruneOrphanSettings(activeShelfIds, activeNormBookUris);
        }

        // 4. 清理孤立的 SAF 持久化文档授权
        worksFileStore.pruneOrphanPersistableUriPermissions(activeAllBookUriStrings);

        // 5. 清理过期的 Hit 与 Kudos 24h 去重时间戳
        long expireBeforeMs = System.currentTimeMillis() - WORK_DEDUP_WINDOW_MS;
        preferencesStore.pruneExpiredWorkHits(expireBeforeMs);
        preferencesStore.pruneExpiredWorkKudos(expireBeforeMs);

        // 6. 清理 filesDir、fonts/、backgrounds/ 与 works/ 中遗留的半途 *.tmp 临时文件
        JsonFileStore.cleanupStrayTempFiles(filesDir);
        JsonFileStore.cleanupStrayTempFiles(getFontsDirectory());
        JsonFileStore.cleanupStrayTempFiles(getBackgroundsDirectory());
        worksFileStore.cleanupStrayTempFiles();
    }

    @NonNull
    private static Set<String> buildChapterKeys(@Nullable String bookUri, @Nullable String legacyFileName) {
        Set<String> keys = new LinkedHashSet<>();
        if (bookUri != null && !bookUri.trim().isEmpty()) {
            keys.addAll(StorageUriNormalizer.collectUriVariants(bookUri));
        }
        if (legacyFileName != null && !legacyFileName.trim().isEmpty()) {
            keys.add(legacyFileName.trim());
        }
        return keys;
    }

    @NonNull
    private static Set<String> buildTranslationWorkIds(@Nullable String bookUri,
                                                       @Nullable String ao3WorkId,
                                                       @Nullable String legacyFileName) {
        Set<String> workIds = new LinkedHashSet<>();
        if (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) {
            workIds.add(ao3WorkId.trim());
        }
        if (bookUri != null && !bookUri.trim().isEmpty()) {
            workIds.addAll(StorageUriNormalizer.collectUriVariants(bookUri));
        }
        if (legacyFileName != null && !legacyFileName.trim().isEmpty()) {
            workIds.add(legacyFileName.trim());
        }
        return workIds;
    }

    private void removeProgressEntriesFromDiskDirectly(@NonNull Collection<String> uriVariants) {
        if (jsonFileStore == null) {
            return;
        }
        String raw = jsonFileStore.readUtf8(FILE_PROGRESS_JSON);
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        Set<String> targetNorms = new HashSet<>();
        Set<String> targetRaws = new HashSet<>();
        for (String v : uriVariants) {
            if (v != null && !v.trim().isEmpty()) {
                targetRaws.add(v.trim());
                String n = StorageUriNormalizer.normalizeUriKey(v);
                if (!n.isEmpty()) {
                    targetNorms.add(n);
                }
            }
        }
        try {
            JSONArray arr = new JSONArray(raw);
            JSONArray kept = new JSONArray();
            boolean changed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String uri = obj.optString("uri", "");
                String norm = StorageUriNormalizer.normalizeUriKey(uri);
                if (targetRaws.contains(uri.trim()) || (!norm.isEmpty() && targetNorms.contains(norm))) {
                    changed = true;
                    continue;
                }
                kept.put(obj);
            }
            if (changed) {
                jsonFileStore.writeUtf8Sync(FILE_PROGRESS_JSON, kept.toString());
            }
        } catch (Exception e) {
            safeLogE("Direct progress removal failed", e);
        }
    }

    private void pruneProgressFileOnDiskDirectly(@NonNull Set<String> activeNormUris) {
        if (jsonFileStore == null) {
            return;
        }
        String raw = jsonFileStore.readUtf8(FILE_PROGRESS_JSON);
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            JSONArray kept = new JSONArray();
            boolean changed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String uri = obj.optString("uri", "");
                String norm = StorageUriNormalizer.normalizeUriKey(uri);
                if (!StorageUriNormalizer.isValidTrackableUri(uri) || norm.isEmpty() || !activeNormUris.contains(norm)) {
                    changed = true;
                    continue;
                }
                kept.put(obj);
            }
            if (changed) {
                jsonFileStore.writeUtf8Sync(FILE_PROGRESS_JSON, kept.toString());
            }
        } catch (Exception e) {
            safeLogE("Direct orphan progress prune failed", e);
        }
    }

    private static void safeLogE(String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_storage_manager),
                    io.github.lecret4.zreader.common.text.UiText.raw(msg),
                    e);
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
