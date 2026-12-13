package io.github.lecret4.zreader.storage;

import android.net.Uri;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.storage.db.Ao3CacheTier;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 应用统一存储高级抽象接口 (IStorageService)
 *
 * 职责：
 * 集中统一管理 ZReader 的所有持久化写入、更新、删除与孤儿数据清理能力，
 * 上层业务模块与 UI 不直接触达磁盘文件、SharedPreferences、SQLite、WebKit Cookie 或 SAF 持久化权限。
 */
public interface IStorageService {

    interface ProgressResidualCleaner {
        void removeProgressForUris(@NonNull Collection<String> uriVariants);
        int pruneOrphanProgress(@NonNull Set<String> activeNormalizedUris);
    }

    interface SettingsResidualCleaner {
        void evictBookSettings(@NonNull Collection<String> uriVariants);
        void evictShelfSettings(@NonNull String shelfId);
        void migrateBookSettingsMemory(@NonNull String oldUri, @NonNull String newUri);
        void pruneOrphanSettings(@NonNull Set<String> activeShelfIds, @NonNull Set<String> activeNormalizedBookUris);
    }

    // =========================================================================
    // 1. JSON 文档存储 (Shelves / Progress / Footprints / LaterKudos / Ao3Cache)
    // =========================================================================

    boolean hasShelvesFile();

    @Nullable
    String loadShelvesJson();

    void saveShelvesJsonSync(@NonNull String json);

    void saveShelvesJsonAsync(@NonNull String json);

    @Nullable
    String loadShelfNoteColorHistoryJson();

    void saveShelfNoteColorHistoryJsonSync(@NonNull String json);

    void saveShelfNoteColorHistoryJsonAsync(@NonNull String json);

    @Nullable
    String loadAllBooksNoteJson();

    void saveAllBooksNoteJsonSync(@NonNull String json);

    @Nullable
    String loadReadingProgressJson();

    void saveReadingProgressJsonAsync(@NonNull String json);

    void saveReadingProgressJsonSync(@NonNull String json);

    @Nullable
    String loadFootprintsJson();

    void saveFootprintsJsonAsync(@NonNull String json);

    void saveFootprintsJsonSync(@NonNull String json);

    @Nullable
    String loadLaterKudosJson();

    void saveLaterKudosJsonSync(@NonNull String json);

    void saveLaterKudosJsonAsync(@NonNull String json);

    @Nullable
    String loadAo3FilterHistoryJson();

    void saveAo3FilterHistoryJsonSync(@NonNull String json);

    void saveAo3FilterHistoryJsonAsync(@NonNull String json);

    @Nullable
    String loadAo3FilterFavoritesJson();

    void saveAo3FilterFavoritesJsonSync(@NonNull String json);

    void saveAo3FilterFavoritesJsonAsync(@NonNull String json);

    @Nullable
    String loadAo3FilterLayoutJson();

    void saveAo3FilterLayoutJsonSync(@NonNull String json);

    void saveAo3FilterLayoutJsonAsync(@NonNull String json);

    @Nullable
    String loadGlossaryJson();

    void saveGlossaryJsonSync(@NonNull String json);

    void saveGlossaryJsonAsync(@NonNull String json);

    @Nullable
    String loadCustomFontsJson();

    void saveCustomFontsJsonSync(@NonNull String json);

    void saveCustomFontsJsonAsync(@NonNull String json);

    @NonNull
    Ao3CacheData loadAo3Cache();

    void saveAo3Cache(@NonNull Ao3CacheData cacheData);

    void updateAo3ScrollPosition(@NonNull Ao3ScrollPosition scrollPosition);

    void clearAo3Cache();

    boolean hasAo3Cache();

    void flushAo3Cache();

    void flushAllFilesSync();

    // =========================================================================
    // 2. 三层设置与 UI 偏好 (PreferencesStore)
    // =========================================================================

    @NonNull
    Map<String, Object> loadGlobalSettings();

    void saveGlobalSettings(@NonNull Map<String, Object> entries, boolean sync);

    void patchGlobalSettings(@NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync);

    @NonNull
    Map<String, Object> loadWorkInfoSettings();

    void saveWorkInfoSettings(@NonNull Map<String, Object> entries, boolean sync);

    void patchWorkInfoSettings(@NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync);

    boolean deleteWorkInfoSettingsFile();

    @NonNull
    Map<String, Object> loadShelfSettings(@NonNull String shelfId);

    void saveShelfSettings(@NonNull String shelfId, @NonNull Map<String, Object> entries, boolean sync);

    void patchShelfSettings(@NonNull String shelfId, @NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync);

    boolean deleteShelfSettingsFile(@NonNull String shelfId);

    @NonNull
    List<String> listShelfOverrideIds();

    @NonNull
    Map<String, Object> loadBookSettings(@NonNull String bookUri);

    void saveBookSettings(@NonNull String bookUri, @NonNull Map<String, Object> entries, boolean sync);

    void patchBookSettings(@NonNull String bookUri, @NonNull Map<String, Object> toPut, @NonNull Collection<String> toRemove, boolean sync);

    boolean deleteBookSettingsFile(@NonNull String bookUri);

    void migrateBookSettings(@NonNull String oldUri, @NonNull String newUri);

    float loadSettingsSplitRatio(float defaultRatio);

    void saveSettingsSplitRatio(float ratio);

    void clearSettingValueAcrossOverrides(@NonNull Collection<String> prefKeys, @NonNull String targetValue);

    void clearAllSettingsStorage();

    @NonNull
    Set<String> collectSettingValuesAcrossOverrides(@NonNull String prefKey);

    // =========================================================================
    // 3. AI 接口配置 (Encrypted)
    // =========================================================================

    @Nullable
    String loadAiProfilesJson();

    @Nullable
    String loadActiveAiProfileId();

    void saveAiProfiles(@NonNull String profilesJson, @Nullable String activeProfileId);

    void clearAiProfiles();

    // =========================================================================
    // 4. AO3 Cookie / Session / WebKit / WorkHit / WorkKudos / RateLimit
    // =========================================================================

    @NonNull
    PreferencesStore.CookieStoreState loadAo3CookieState();

    void saveAo3CookieSet(boolean isGuestStore, @NonNull Set<String> encodedCookies);

    void saveAo3TempGuestMode(boolean enabled, boolean sync);

    void clearAo3Cookies();

    @NonNull
    PreferencesStore.SessionState loadAo3SessionState();

    void saveAo3SessionUsername(@Nullable String username);

    void saveAo3GuestCommentIdentity(@Nullable String guestName, @Nullable String guestEmail);

    void clearAo3SessionAll();

    void prepareWebViewCookies(@Nullable WebView webView);

    @NonNull
    Map<String, String> readCookiesFromWebKit(@NonNull String url);

    @Nullable
    String getCookieHeaderFromWebKit(@NonNull String url);

    void flushWebKitCookies();

    void syncCookiesToWebKit(@NonNull String domain,
                             @NonNull List<String> activeCookieHeaders,
                             @NonNull Collection<String> knownCookieNames);

    void expireWebKitCookie(@NonNull String domain, @NonNull String cookieName);

    void clearAllWebKitCookies(@NonNull String domain, @NonNull Collection<String> knownCookieNames);

    @NonNull
    Map<String, Long> loadWorkHitTimestamps();

    void applyWorkHitUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove);

    @NonNull
    Map<String, Long> loadWorkKudosTimestamps();

    void applyWorkKudosUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove);

    long loadLastKudosCommunicationTimeMs();

    void saveLastKudosCommunicationTimeMs(long timestampMs);

    void clearRateLimitState();

    @Nullable
    PreferencesStore.ActiveReadingSession loadActiveReadingSession();

    void saveActiveReadingSession(@NonNull String fileUri,
                                  @Nullable String fileTitle,
                                  @Nullable String shelfId,
                                  boolean adultConfirmed);

    void clearActiveReadingSession();

    boolean isResumeLastReadingEnabled();

    // =========================================================================
    // 5. SQLite 章节缓存与翻译缓存
    // =========================================================================

    @Nullable
    List<Chapter> getCachedChapters(String fileIdentifier, long fileLength, String regex);

    void putCachedChapters(String fileIdentifier, long fileLength, String regex, List<Chapter> chapters, int maxCacheSizeMb);

    void putCachedChaptersSync(String fileIdentifier, long fileLength, String regex, List<Chapter> chapters, int maxCacheSizeMb);

    void removeCachedChapters(String fileIdentifier, long fileLength, String regex);

    void checkAndTrimChapterCache(int maxCacheSizeMb);

    int clearChapterCacheForFileSync(@NonNull String fileIdentifier);

    int clearAllChapterCacheSync();

    long getChapterCacheCount();

    int getChapterCacheDistinctFileCount();

    long getChapterCacheSizeBytes();

    @Nullable
    String getTranslation(@NonNull String sourceText, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt);

    @NonNull
    Map<String, String> getTranslationsBatch(@NonNull List<String> sourceTexts, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt);

    void putTranslation(@NonNull String sourceText, @Nullable String workId, @NonNull String targetLang, @Nullable String prompt, @NonNull String translatedText);

    void checkAndTrimTranslationCache(int maxCacheSizeMb);

    int clearTranslationsForWorkIdsSync(@NonNull Collection<String> workIds);

    int clearTranslationsForWorkIdsAndGlobalTextsSync(@NonNull Collection<String> workIds,
                                                      @Nullable Collection<String> globalSourceTexts);

    int clearAllTranslationsSync();

    long getTranslationCacheCount();

    long getTranslationCacheSizeBytes();

    // =========================================================================
    // 5.5 SQLite AO3 网络响应统一缓存
    // =========================================================================

    @Nullable
    String getNetworkResponse(@NonNull String sessionScope,
                              @NonNull String canonicalUrl,
                              int shortTtlMinutes,
                              int longTtlMinutes);

    void putNetworkResponse(@NonNull String sessionScope,
                            @NonNull String endpointGroup,
                            @Nullable String workId,
                            @NonNull String canonicalUrl,
                            @NonNull Ao3CacheTier tier,
                            @NonNull String responseBody,
                            int maxCacheSizeMb);

    void invalidateNetworkResponseForWorkEndpoint(@NonNull String workId,
                                                  @NonNull String endpointGroup);

    void clearNetworkResponsesForSession(@NonNull String sessionScope);

    void checkAndTrimNetworkCache(int maxCacheSizeMb);

    int clearAllNetworkCacheSync();

    long getNetworkCacheCount();

    long getNetworkCacheSizeBytes();

    // =========================================================================
    // 6. 作品物理文件、SAF 权限与 ML Kit 物理目录管理
    // =========================================================================

    @Nullable
    File getWorksDirectory();

    @Nullable
    File findDownloadedWorkFile(@Nullable String workId, @Nullable String title);

    boolean isFileInWorksDirectory(@Nullable File file);

    @NonNull
    File writeWorkStreamAtomically(@NonNull String workId, @Nullable String title, @NonNull InputStream input) throws IOException;

    @NonNull
    File writeWorkStreamToFileAtomically(@NonNull File targetFile, @NonNull String workId, @NonNull InputStream input) throws IOException;

    @NonNull
    List<File> listWorksFiles();

    boolean deleteWorksFile(@Nullable File file);

    @Nullable
    String renameBookFile(@Nullable String oldUriStr, @Nullable String newDisplayName);

    boolean deleteBookPhysicalFile(@Nullable String bookUri);

    boolean hasPersistedReadUriPermission(@Nullable Uri uri);

    boolean takePersistableUriPermission(@Nullable Uri uri, int modeFlags);

    void releasePersistableUriPermission(@Nullable String uriStr);

    boolean cleanMlKitLanguagePairDir(@Nullable String pairDirName);

    void cleanupOrphanedMlKitModelDirsAsync(@NonNull Set<String> validPairDirNames);

    // =========================================================================
    // 6.5 自定义字体物理文件管理
    // =========================================================================

    @Nullable
    File getFontsDirectory();

    @Nullable
    File getCustomFontFile(@NonNull String fileName);

    @NonNull
    File writeCustomFontStreamAtomically(@NonNull String fileName, @NonNull InputStream input) throws IOException;

    boolean deleteCustomFontFile(@NonNull String fileName);

    // =========================================================================
    // 6.6 自定义阅读背景图片物理文件管理
    // =========================================================================

    @Nullable
    File getBackgroundsDirectory();

    @Nullable
    File getCustomBackgroundFile(@NonNull String fileName);

    @NonNull
    File writeCustomBackgroundStreamAtomically(@NonNull String fileName, @NonNull InputStream input) throws IOException;

    boolean deleteCustomBackgroundFile(@NonNull String fileName);

    // =========================================================================
    // 7. URI 规范化与全链路残留数据清理 / 启动对账
    // =========================================================================

    void registerProgressResidualCleaner(@Nullable ProgressResidualCleaner cleaner);

    void registerSettingsResidualCleaner(@Nullable SettingsResidualCleaner cleaner);

    /**
     * 仅清理指定书籍关联的数据库缓存（章节目录 + 作品级本地翻译缓存），保留进度与单书设置
     */
    void cleanupBookCachesOnly(@Nullable String bookUri,
                               @Nullable String ao3WorkId,
                               @Nullable String legacyFileName);

    /**
     * 当书籍不再位于任何书架且不在足迹中时，彻底清理全部关联持久化残留：
     * 1. 精准阅读进度（内存与 reading_progress.json）
     * 2. 单书设置覆盖文件（zreader_book_override_<MD5>.xml 及内存缓存）
     * 3. 章节解析缓存（全部 URI 变体）
     * 4. 书籍专属翻译缓存（全部 URI 变体 + ao3WorkId + legacyFileName，保护全局共有词条 ""）
     * 5. SAF PersistableUriPermission
     */
    void cleanupBookAllResiduals(@Nullable String bookUri,
                                 @Nullable String ao3WorkId,
                                 @Nullable String legacyFileName);

    /**
     * 清理指定书架及其下孤立书籍的所有关联持久化残留
     */
    void cleanupShelfResidualData(@NonNull String shelfId,
                                  @NonNull Collection<BookCleanupTarget> orphanedBooks);

    /**
     * 异步对账清理全库孤立废数据（阅读进度、孤立书架/单书配置 XML、SAF 权限、过期 Hit 去重与半途 .tmp 文件）
     */
    void reconcileOrphanDataAsync(@NonNull Set<String> activeShelfIds,
                                  @NonNull Set<String> activeBookUris);

    /**
     * 同步执行全库孤立废数据对账清理（用于测试及启动期显式阻塞阶段）
     */
    void reconcileOrphanDataSync(@NonNull Set<String> activeShelfIds,
                                 @NonNull Set<String> activeBookUris);

    final class BookCleanupTarget {
        @NonNull public final String bookUri;
        @Nullable public final String ao3WorkId;
        @Nullable public final String legacyFileName;

        public BookCleanupTarget(@NonNull String bookUri,
                                 @Nullable String ao3WorkId,
                                 @Nullable String legacyFileName) {
            this.bookUri = bookUri;
            this.ao3WorkId = ao3WorkId;
            this.legacyFileName = legacyFileName;
        }
    }
}
