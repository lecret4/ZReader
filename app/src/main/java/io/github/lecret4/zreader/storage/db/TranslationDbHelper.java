package io.github.lecret4.zreader.storage.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统一翻译缓存数据库管理器 (TranslationDbHelper)
 * 扁平化存储与管理所有阅读器翻译译文（包含作品标题、简介、标签、章节、正文段落等）。
 * 单一存储格式：hash(原文 | 作品标识 | 目标语言 | 提示词) -> 译文。
 * 彻底废弃旧版按部件和偏移量隔离的特化机制。
 */
public class TranslationDbHelper extends BaseDbHelper {

    private static final String TAG = "TranslationDbHelper";
    private static final String DATABASE_NAME = "zreader_translations.db";
    private static final int DATABASE_VERSION = 2;

    public static final String TABLE_NAME = "translations";
    public static final String COL_KEY = "key_hash";
    public static final String COL_WORK_ID = "work_id";
    public static final String COL_TARGET_LANG = "target_lang";
    public static final String COL_SOURCE_TEXT = "source_text";
    public static final String COL_PROMPT = "prompt";
    public static final String COL_TRANSLATED_TEXT = "translated_text";
    public static final String COL_CREATED_TIME = "created_time";
    public static final String COL_LAST_ACCESS_TIME = "last_access_time";

    private static final String CREATE_TABLE_SQL =
            "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                    COL_KEY + " TEXT PRIMARY KEY, " +
                    COL_WORK_ID + " TEXT NOT NULL, " +
                    COL_TARGET_LANG + " TEXT NOT NULL, " +
                    COL_SOURCE_TEXT + " TEXT NOT NULL, " +
                    COL_PROMPT + " TEXT, " +
                    COL_TRANSLATED_TEXT + " TEXT NOT NULL, " +
                    COL_CREATED_TIME + " INTEGER NOT NULL, " +
                    COL_LAST_ACCESS_TIME + " INTEGER NOT NULL" +
                    ");";

    private static final String CREATE_INDEX_WORK_LANG_SQL =
            "CREATE INDEX IF NOT EXISTS idx_trans_work_lang ON " + TABLE_NAME + " (" +
                    COL_WORK_ID + ", " + COL_TARGET_LANG + ");";

    private static final String CREATE_INDEX_ACCESS_SQL =
            "CREATE INDEX IF NOT EXISTS idx_trans_last_access ON " + TABLE_NAME + " (" +
                    COL_LAST_ACCESS_TIME + ");";

    private static volatile TranslationDbHelper instance;

    public static TranslationDbHelper getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (TranslationDbHelper.class) {
                if (instance == null) {
                    instance = new TranslationDbHelper(context);
                }
            }
        }
        return instance;
    }

    public static void setInstance(@Nullable TranslationDbHelper helper) {
        synchronized (TranslationDbHelper.class) {
            instance = helper;
        }
    }

    private final LruCache<String, String> memoryCache = new LruCache<>(2000);

    public TranslationDbHelper(@NonNull Context context) {
        super(context, DATABASE_NAME, DATABASE_VERSION);
    }

    @Override
    public String getTableName() {
        return TABLE_NAME;
    }

    @Override
    public String getTag() {
        return TAG;
    }

    @Override
    public void clearMemoryCache() {
        memoryCache.evictAll();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE_TABLE_SQL);
        db.execSQL(CREATE_INDEX_WORK_LANG_SQL);
        db.execSQL(CREATE_INDEX_ACCESS_SQL);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            try {
                db.execSQL(CREATE_INDEX_ACCESS_SQL);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 计算统一缓存键哈希
     */
    public static String computeCacheKey(@NonNull String sourceText, @Nullable String workId,
                                         @NonNull String targetLang, @Nullable String prompt) {
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        String payload = sourceText.trim() + "|" + safeWorkId + "|" + targetLang.trim() + "|" + (prompt != null ? prompt.trim() : "");
        return sha256Hex(payload);
    }

    /**
     * 写入单条翻译缓存
     */
    public void putTranslation(@NonNull String sourceText, @Nullable String workId,
                               @NonNull String targetLang, @Nullable String prompt,
                               @NonNull String translatedText) {
        if (sourceText.trim().isEmpty() || translatedText.trim().isEmpty()) {
            return;
        }

        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        String key = computeCacheKey(sourceText, safeWorkId, targetLang, prompt);
        memoryCache.put(key, translatedText);

        long now = System.currentTimeMillis();
        ioExecutor.execute(() -> {
            try {
                SQLiteDatabase db = getWritableDatabase();
                ContentValues cv = new ContentValues();
                cv.put(COL_KEY, key);
                cv.put(COL_WORK_ID, safeWorkId);
                cv.put(COL_TARGET_LANG, targetLang);
                cv.put(COL_SOURCE_TEXT, sourceText);
                cv.put(COL_PROMPT, prompt);
                cv.put(COL_TRANSLATED_TEXT, translatedText);
                cv.put(COL_CREATED_TIME, now);
                cv.put(COL_LAST_ACCESS_TIME, now);
                db.insertWithOnConflict(TABLE_NAME, null, cv, SQLiteDatabase.CONFLICT_REPLACE);

                int maxMb = resolveMaxCacheMb();
                checkAndTrimCacheInternal(maxMb);
            } catch (Exception e) {
                Log.w(TAG, "Failed to persist translation cache for key=" + key, e);
            }
        });
    }

    public int resolveMaxCacheMb() {
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm != null) {
                return sm.get(SettingKey.TRANS_CACHE_SIZE_MB, Integer.class, 100);
            }
        } catch (Exception ignored) {
        }
        return 100;
    }

    public void checkAndTrimCache(int maxCacheSizeMb) {
        ioExecutor.execute(() -> checkAndTrimCacheInternal(maxCacheSizeMb));
    }

    public void checkAndTrimCacheSync(int maxCacheSizeMb) {
        checkAndTrimCacheInternal(maxCacheSizeMb);
    }

    private void checkAndTrimCacheInternal(int maxCacheSizeMb) {
        int targetMb = maxCacheSizeMb > 0 ? maxCacheSizeMb : resolveMaxCacheMb();
        long limitBytes = (long) Math.max(20, targetMb) * 1024 * 1024;
        long currentSize = getDatabaseSizeBytes();
        if (currentSize <= limitBytes) {
            return;
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long totalCount = getCacheCount();
            int trimCount = (int) Math.max(1, Math.ceil(totalCount * 0.7));

            String deleteSql = "DELETE FROM " + TABLE_NAME + " WHERE " + COL_KEY + " IN (" +
                    "SELECT " + COL_KEY + " FROM " + TABLE_NAME +
                    " ORDER BY " + COL_LAST_ACCESS_TIME + " ASC LIMIT " + trimCount + ")";
            db.execSQL(deleteSql);
            db.setTransactionSuccessful();
        } catch (Exception e) {
            Log.e(TAG, "Trim translation cache failed", e);
        } finally {
            db.endTransaction();
        }

        clearMemoryCache();
        try {
            TranslationRepository.getInstance().clearMemoryCache();
        } catch (Exception ignored) {
        }

        try {
            db.execSQL("VACUUM");
        } catch (Exception ignored) {
        }
    }

    private void updateAccessTimeAsync(@NonNull String cacheKey) {
        final long now = System.currentTimeMillis();
        ioExecutor.execute(() -> {
            try {
                SQLiteDatabase db = getWritableDatabase();
                ContentValues cv = new ContentValues();
                cv.put(COL_LAST_ACCESS_TIME, now);
                db.update(TABLE_NAME, cv, COL_KEY + " = ?", new String[]{cacheKey});
            } catch (Exception ignored) {
            }
        });
    }

    private void updateAccessTimesAsync(@NonNull List<String> cacheKeys) {
        if (cacheKeys.isEmpty()) return;
        final long now = System.currentTimeMillis();
        ioExecutor.execute(() -> {
            try {
                SQLiteDatabase db = getWritableDatabase();
                ContentValues cv = new ContentValues();
                cv.put(COL_LAST_ACCESS_TIME, now);
                db.beginTransaction();
                try {
                    for (String key : cacheKeys) {
                        db.update(TABLE_NAME, cv, COL_KEY + " = ?", new String[]{key});
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * 查询单条翻译缓存（L1 内存优先，L2 数据库兜底）
     */
    @Nullable
    public String getTranslation(@NonNull String sourceText, @Nullable String workId,
                                 @NonNull String targetLang, @Nullable String prompt) {
        if (sourceText.trim().isEmpty()) return null;
        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        String key = computeCacheKey(sourceText, safeWorkId, targetLang, prompt);

        // L1 内存缓存
        String cached = memoryCache.get(key);
        if (cached != null) {
            updateAccessTimeAsync(key);
            return cached;
        }

        // L2 SQLite 查询
        try {
            SQLiteDatabase db = getReadableDatabase();
            try (Cursor cursor = db.query(TABLE_NAME,
                    new String[]{COL_TRANSLATED_TEXT},
                    COL_KEY + " = ?",
                    new String[]{key},
                    null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String result = cursor.getString(0);
                    if (result != null) {
                        memoryCache.put(key, result);
                        updateAccessTimeAsync(key);
                        return result;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to query translation cache for key=" + key, e);
        }
        return null;
    }

    /**
     * 批量查询翻译缓存
     */
    @NonNull
    public Map<String, String> getTranslationsBatch(@NonNull List<String> sourceTexts,
                                                    @Nullable String workId,
                                                    @NonNull String targetLang,
                                                    @Nullable String prompt) {
        if (sourceTexts.isEmpty()) return Collections.emptyMap();

        String safeWorkId = (workId != null) ? workId.trim() : TranslationConstants.GLOBAL_WORK_ID;
        Map<String, String> resultMap = new HashMap<>();
        Map<String, String> keyToSourceMap = new HashMap<>();
        List<String> hitKeys = new ArrayList<>();

        for (String source : sourceTexts) {
            if (source == null || source.trim().isEmpty()) continue;
            String key = computeCacheKey(source, safeWorkId, targetLang, prompt);
            String cached = memoryCache.get(key);
            if (cached != null) {
                resultMap.put(source, cached);
                hitKeys.add(key);
            } else {
                keyToSourceMap.put(key, source);
            }
        }

        if (keyToSourceMap.isEmpty()) {
            if (!hitKeys.isEmpty()) {
                updateAccessTimesAsync(hitKeys);
            }
            return resultMap;
        }

        try {
            SQLiteDatabase db = getReadableDatabase();
            // 分批查询防止 SQLite in 参数超过限制
            List<String> keys = new java.util.ArrayList<>(keyToSourceMap.keySet());
            int batchSize = 100;
            for (int i = 0; i < keys.size(); i += batchSize) {
                List<String> subList = keys.subList(i, Math.min(i + batchSize, keys.size()));
                StringBuilder sb = new StringBuilder();
                sb.append(COL_KEY).append(" IN (");
                String[] args = new String[subList.size()];
                for (int j = 0; j < subList.size(); j++) {
                    if (j > 0) sb.append(",");
                    sb.append("?");
                    args[j] = subList.get(j);
                }
                sb.append(")");

                try (Cursor cursor = db.query(TABLE_NAME,
                        new String[]{COL_KEY, COL_TRANSLATED_TEXT},
                        sb.toString(), args, null, null, null)) {
                    while (cursor != null && cursor.moveToNext()) {
                        String key = cursor.getString(0);
                        String trans = cursor.getString(1);
                        String source = keyToSourceMap.get(key);
                        if (source != null && trans != null) {
                            memoryCache.put(key, trans);
                            resultMap.put(source, trans);
                            hitKeys.add(key);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Batch query translations error", e);
        }

        if (!hitKeys.isEmpty()) {
            updateAccessTimesAsync(hitKeys);
        }

        return resultMap;
    }

    /**
     * 清理指定作品的全部缓存（严禁清理全局共享词条 "" 与临时划词 "selection"）
     */
    public int clearForWork(@NonNull String workId) {
        return clearForWorkIdsSync(Collections.singletonList(workId));
    }

    /**
     * 批量清理多个作品标识对应的本地翻译缓存（显式保护 GLOBAL_WORK_ID="" 与 "selection"）
     */
    public int clearForWorkIdsSync(@NonNull Collection<String> workIds) {
        return clearForWorkIdsAndGlobalTextsSync(workIds, Collections.emptyList());
    }

    /**
     * 清理指定作品标识以及该作品关联的跨作品共享译文（如 Tag 等以 GLOBAL_WORK_ID="" 存储的词条）。
     * 显式保护 GLOBAL_WORK_ID="" 与 "selection" 不被当作 workId 全表误删；
     * 仅按传入的 globalSourceTexts 精确匹配删除 GLOBAL_WORK_ID 下的对应词条。
     */
    public int clearForWorkIdsAndGlobalTextsSync(@NonNull Collection<String> workIds,
                                                 @Nullable Collection<String> globalSourceTexts) {
        Set<String> validIds = new LinkedHashSet<>();
        for (String id : workIds) {
            if (id == null) continue;
            String trimmed = id.trim();
            if (trimmed.isEmpty()
                    || TranslationConstants.GLOBAL_WORK_ID.equals(trimmed)
                    || "selection".equalsIgnoreCase(trimmed)) {
                continue;
            }
            validIds.add(trimmed);
        }

        Set<String> validGlobalTexts = new LinkedHashSet<>();
        if (globalSourceTexts != null) {
            for (String src : globalSourceTexts) {
                if (src == null) continue;
                String trimmed = src.trim();
                if (!trimmed.isEmpty()) {
                    validGlobalTexts.add(trimmed);
                }
            }
        }

        if (validIds.isEmpty() && validGlobalTexts.isEmpty()) {
            return 0;
        }

        clearMemoryCache();
        try {
            TranslationRepository instanceRepo = TranslationRepository.getInstance();
            if (instanceRepo != null) {
                instanceRepo.clearMemoryCache();
            }
            TranslationRepository serviceRepo = AppServices.getTranslationRepository();
            if (serviceRepo != null && serviceRepo != instanceRepo) {
                serviceRepo.clearMemoryCache();
            }
        } catch (Exception ignored) {
        }

        int totalDeleted = 0;
        try {
            SQLiteDatabase db = getWritableDatabase();
            final int batchSize = 400;
            db.beginTransaction();
            try {
                if (!validIds.isEmpty()) {
                    List<String> idList = new ArrayList<>(validIds);
                    for (int i = 0; i < idList.size(); i += batchSize) {
                        int end = Math.min(i + batchSize, idList.size());
                        List<String> sub = idList.subList(i, end);
                        StringBuilder placeholders = new StringBuilder();
                        for (int k = 0; k < sub.size(); k++) {
                            if (k > 0) placeholders.append(",");
                            placeholders.append("?");
                        }
                        totalDeleted += db.delete(
                                TABLE_NAME,
                                COL_WORK_ID + " IN (" + placeholders + ")",
                                sub.toArray(new String[0])
                        );
                    }
                }

                if (!validGlobalTexts.isEmpty()) {
                    List<String> textList = new ArrayList<>(validGlobalTexts);
                    for (int i = 0; i < textList.size(); i += batchSize) {
                        int end = Math.min(i + batchSize, textList.size());
                        List<String> sub = textList.subList(i, end);
                        StringBuilder placeholders = new StringBuilder();
                        String[] args = new String[sub.size() + 1];
                        args[0] = TranslationConstants.GLOBAL_WORK_ID;
                        for (int k = 0; k < sub.size(); k++) {
                            if (k > 0) placeholders.append(",");
                            placeholders.append("?");
                            args[k + 1] = sub.get(k);
                        }
                        totalDeleted += db.delete(
                                TABLE_NAME,
                                COL_WORK_ID + " = ? AND TRIM(" + COL_SOURCE_TEXT + ") IN (" + placeholders + ")",
                                args
                        );
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            checkpointTruncate(db);
        } catch (Exception e) {
            Log.w(TAG, "Failed to clear translations for workIds=" + validIds + ", globalTextsCount=" + validGlobalTexts.size(), e);
        }
        return totalDeleted;
    }

    /**
     * 清理所有翻译缓存（同步）
     */
    @Override
    public int clearAllSync() {
        clearMemoryCache();
        try {
            TranslationRepository repo = TranslationRepository.getInstance();
            repo.clearMemoryCache();
            repo.markBackingStoreCleared();
        } catch (Exception ignored) {
        }
        try {
            SQLiteDatabase db = getWritableDatabase();
            int deleted = db.delete(TABLE_NAME, null, null);
            checkpointTruncate(db);
            return deleted;
        } catch (Exception e) {
            Log.w(TAG, "Failed to clear all translations", e);
            return 0;
        }
    }

    @NonNull
    public static String sha256Hex(@NonNull String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(input.hashCode());
        }
    }
}
