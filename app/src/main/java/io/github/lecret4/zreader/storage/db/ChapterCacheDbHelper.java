package io.github.lecret4.zreader.storage.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.util.AppServices;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 章节解析结果本地缓存数据库管理器 (ChapterCacheDbHelper)
 * 采用 SQLite + 内存一级 LruCache 实现持久化存储与检索。
 */
public class ChapterCacheDbHelper extends BaseDbHelper {

    private static final String TAG = "ChapterCacheDbHelper";
    private static final String DATABASE_NAME = "zreader_chapter_cache.db";
    private static final int DATABASE_VERSION = 2;

    public static final String TABLE_NAME = "chapter_cache";
    public static final String COL_KEY = "cache_key";
    public static final String COL_FILE_ID = "file_identifier";
    public static final String COL_CHAPTER_JSON = "chapter_json";
    public static final String COL_CHAR_SIZE = "char_size";
    public static final String COL_CREATED_TIME = "created_time";
    public static final String COL_LAST_ACCESS_TIME = "last_access_time";

    private static final String CREATE_TABLE_SQL =
            "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                    COL_KEY + " TEXT PRIMARY KEY, " +
                    COL_FILE_ID + " TEXT, " +
                    COL_CHAPTER_JSON + " TEXT NOT NULL, " +
                    COL_CHAR_SIZE + " INTEGER NOT NULL, " +
                    COL_CREATED_TIME + " INTEGER NOT NULL, " +
                    COL_LAST_ACCESS_TIME + " INTEGER NOT NULL" +
                    ");";

    private static final String CREATE_INDEX_SQL =
            "CREATE INDEX IF NOT EXISTS idx_chap_last_access ON " + TABLE_NAME + " (" + COL_LAST_ACCESS_TIME + ");";

    private static final String CREATE_INDEX_FILE_SQL =
            "CREATE INDEX IF NOT EXISTS idx_chap_file_id ON " + TABLE_NAME + " (" + COL_FILE_ID + ");";

    private static volatile ChapterCacheDbHelper instance;
    private final LruCache<String, List<Chapter>> memoryCache = new LruCache<>(50);

    public static ChapterCacheDbHelper getInstance(Context context) {
        if (context == null) return null;
        if (instance == null) {
            synchronized (ChapterCacheDbHelper.class) {
                if (instance == null) {
                    instance = new ChapterCacheDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public ChapterCacheDbHelper(@NonNull Context context) {
        super(context, DATABASE_NAME, DATABASE_VERSION);
    }

    public ChapterCacheDbHelper(@Nullable Context context, @Nullable String name) {
        super(context, name, null, DATABASE_VERSION);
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
        synchronized (memoryCache) {
            memoryCache.evictAll();
        }
    }

    /**
     * 获取缓存中去重后的书籍总篇数
     */
    public int getDistinctFileCount() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(DISTINCT " + COL_FILE_ID + ") FROM " + TABLE_NAME, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getInt(0);
            }
        } catch (Exception ignored) {
        }
        return (int) getCacheCount();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE_TABLE_SQL);
        db.execSQL(CREATE_INDEX_SQL);
        db.execSQL(CREATE_INDEX_FILE_SQL);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_NAME);
        onCreate(db);
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        ensureTableValid(db);
    }

    private void ensureTableValid(SQLiteDatabase db) {
        if (db == null || !db.isOpen() || db.isReadOnly()) return;
        boolean hasCorrectColumns = false;
        try (Cursor cursor = db.rawQuery("PRAGMA table_info(" + TABLE_NAME + ")", null)) {
            if (cursor != null) {
                boolean hasChapterJson = false;
                boolean hasFileId = false;
                int nameIdx = cursor.getColumnIndex("name");
                if (nameIdx >= 0) {
                    while (cursor.moveToNext()) {
                        String colName = cursor.getString(nameIdx);
                        if (COL_CHAPTER_JSON.equalsIgnoreCase(colName)) {
                            hasChapterJson = true;
                        } else if (COL_FILE_ID.equalsIgnoreCase(colName)) {
                            hasFileId = true;
                        }
                    }
                }
                hasCorrectColumns = hasChapterJson && hasFileId;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to check table info for " + TABLE_NAME, e);
        }

        if (!hasCorrectColumns) {
            Log.w(TAG, "Schema mismatch detected for " + TABLE_NAME + ", recreating table");
            try {
                db.execSQL("DROP TABLE IF EXISTS " + TABLE_NAME);
                db.execSQL(CREATE_TABLE_SQL);
                db.execSQL(CREATE_INDEX_SQL);
                db.execSQL(CREATE_INDEX_FILE_SQL);
            } catch (Exception e) {
                Log.e(TAG, "Failed to recreate table " + TABLE_NAME, e);
            }
        }
    }

    public static String computeCacheKey(String fileIdentifier, long fileLength, String regex) {
        String raw = (fileIdentifier != null ? fileIdentifier.trim() : "") + "|" +
                fileLength + "|" +
                (regex != null ? regex.trim() : "");
        return sha256(raw);
    }

    @Nullable
    public List<Chapter> getCachedChapters(String fileIdentifier, long fileLength, String regex) {
        if (fileIdentifier == null || fileIdentifier.trim().isEmpty()) {
            return null;
        }

        final String cacheKey = computeCacheKey(fileIdentifier, fileLength, regex);

        synchronized (memoryCache) {
            List<Chapter> inMem = memoryCache.get(cacheKey);
            if (inMem != null) {
                updateAccessTimeAsync(cacheKey);
                return new ArrayList<>(inMem);
            }
        }

        SQLiteDatabase db;
        try {
            db = getReadableDatabase();
        } catch (Exception e) {
            return null;
        }

        String json = null;
        try (Cursor cursor = db.query(TABLE_NAME, new String[]{COL_CHAPTER_JSON},
                COL_KEY + " = ?", new String[]{cacheKey}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                json = cursor.getString(0);
            }
        } catch (Exception e) {
            Log.e(TAG, "Query chapter cache failed", e);
        }

        if (json != null) {
            List<Chapter> chapters = deserializeChapters(json);
            if (chapters != null && !chapters.isEmpty()) {
                synchronized (memoryCache) {
                    memoryCache.put(cacheKey, chapters);
                }
                updateAccessTimeAsync(cacheKey);
                return new ArrayList<>(chapters);
            }
        }
        return null;
    }

    public void putCachedChapters(String fileIdentifier, long fileLength, String regex,
                                 List<Chapter> chapters, int maxCacheSizeMb) {
        if (fileIdentifier == null || chapters == null || chapters.isEmpty()) {
            return;
        }
        final String cacheKey = computeCacheKey(fileIdentifier, fileLength, regex);
        synchronized (memoryCache) {
            memoryCache.put(cacheKey, new ArrayList<>(chapters));
        }
        ioExecutor.execute(() -> putCachedChaptersSync(fileIdentifier, fileLength, regex, chapters, maxCacheSizeMb));
    }

    public void putCachedChaptersSync(String fileIdentifier, long fileLength, String regex,
                                     List<Chapter> chapters, int maxCacheSizeMb) {
        if (fileIdentifier == null || chapters == null || chapters.isEmpty()) {
            return;
        }

        final String cacheKey = computeCacheKey(fileIdentifier, fileLength, regex);
        final String json = serializeChapters(chapters);
        if (json == null) {
            return;
        }

        final int charSize = json.length();
        final long now = System.currentTimeMillis();

        synchronized (memoryCache) {
            memoryCache.put(cacheKey, new ArrayList<>(chapters));
        }

        try {
            SQLiteDatabase db = getWritableDatabase();
            ContentValues cv = new ContentValues();
            cv.put(COL_KEY, cacheKey);
            cv.put(COL_FILE_ID, fileIdentifier);
            cv.put(COL_CHAPTER_JSON, json);
            cv.put(COL_CHAR_SIZE, charSize);
            cv.put(COL_CREATED_TIME, now);
            cv.put(COL_LAST_ACCESS_TIME, now);

            db.insertWithOnConflict(TABLE_NAME, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            int targetMb = maxCacheSizeMb > 0 ? maxCacheSizeMb : resolveMaxCacheMb();
            checkAndTrimCacheInternal(targetMb);
        } catch (Exception e) {
            Log.e(TAG, "Insert chapter cache failed", e);
        }
    }

    public int resolveMaxCacheMb() {
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm != null) {
                return sm.get(SettingKey.CHAPTER_CACHE_SIZE_MB, Integer.class, 20);
            }
        } catch (Exception ignored) {
        }
        return 20;
    }

    public void checkAndTrimCache(int maxCacheSizeMb) {
        ioExecutor.execute(() -> checkAndTrimCacheInternal(maxCacheSizeMb));
    }

    public void checkAndTrimCacheSync(int maxCacheSizeMb) {
        checkAndTrimCacheInternal(maxCacheSizeMb);
    }

    public void removeCachedChapters(String fileIdentifier, long fileLength, String regex) {
        if (fileIdentifier == null || fileIdentifier.trim().isEmpty()) {
            return;
        }
        final String cacheKey = computeCacheKey(fileIdentifier, fileLength, regex);

        synchronized (memoryCache) {
            memoryCache.remove(cacheKey);
        }

        ioExecutor.execute(() -> {
            try {
                SQLiteDatabase db = getWritableDatabase();
                db.delete(TABLE_NAME, COL_KEY + " = ?", new String[]{cacheKey});
            } catch (Exception e) {
                Log.e(TAG, "Remove chapter cache failed", e);
            }
        });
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
            Log.e(TAG, "Trim chapter cache failed", e);
        } finally {
            db.endTransaction();
        }

        synchronized (memoryCache) {
            memoryCache.evictAll();
        }

        try {
            db.execSQL("VACUUM");
        } catch (Exception ignored) {
        }
    }

    private void updateAccessTimeAsync(String cacheKey) {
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

    private String serializeChapters(List<Chapter> chapters) {
        try {
            JSONArray arr = new JSONArray();
            for (Chapter ch : chapters) {
                JSONObject obj = new JSONObject();
                obj.put("index", ch.getIndex());
                obj.put("title", ch.getTitle());
                obj.put("start", ch.getStartIndexOnContent());
                obj.put("end", ch.getEndIndexOnContent());
                arr.put(obj);
            }
            return arr.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private List<Chapter> deserializeChapters(String json) {
        try {
            JSONArray arr = new JSONArray(json);
            List<Chapter> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                int index = obj.optInt("index", i);
                Context appCtx = AppServices.getAppContext();
                String fallbackTitle = (appCtx != null)
                        ? appCtx.getString(io.github.lecret4.zreader.R.string.reader_chapter_index_format, i + 1)
                        : ("Chapter " + (i + 1));
                String title = obj.optString("title", fallbackTitle);
                long start = obj.optLong("start", 0);
                long end = obj.optLong("end", 0);
                list.add(new Chapter(index, title, start, end));
            }
            return list;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 清空指定文件的所有章节目录缓存
     */
    public void clearCacheForFile(String fileIdentifier) {
        ioExecutor.execute(() -> clearCacheForFileSync(fileIdentifier));
    }

    public int clearCacheForFileSync(String fileIdentifier) {
        if (fileIdentifier == null || fileIdentifier.trim().isEmpty()) {
            clearMemoryCache();
            try {
                SQLiteDatabase db = getWritableDatabase();
                int deleted = db.delete(TABLE_NAME, COL_FILE_ID + " IS NULL OR " + COL_FILE_ID + " = ''", null);
                checkpointTruncate(db);
                return deleted;
            } catch (Exception e) {
                Log.e(TAG, "Clear empty fileIdentifier cache failed", e);
                return 0;
            }
        }
        return clearCacheForIdentifiersSync(Collections.singletonList(fileIdentifier));
    }

    /**
     * 批量清空同一本书多种 URI/路径标识变体对应的章节目录缓存
     */
    public int clearCacheForIdentifiersSync(@NonNull Collection<String> identifiers) {
        Set<String> validIds = new LinkedHashSet<>();
        for (String id : identifiers) {
            if (id != null && !id.trim().isEmpty()) {
                validIds.add(id.trim());
            }
        }
        if (validIds.isEmpty()) {
            return 0;
        }

        clearMemoryCache();
        int totalDeleted = 0;
        try {
            SQLiteDatabase db = getWritableDatabase();
            List<String> idList = new ArrayList<>(validIds);
            final int batchSize = 400;
            db.beginTransaction();
            try {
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
                            COL_FILE_ID + " IN (" + placeholders + ")",
                            sub.toArray(new String[0])
                    );
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            checkpointTruncate(db);
            return totalDeleted;
        } catch (Exception e) {
            Log.e(TAG, "Clear cache for identifiers failed: " + validIds, e);
            return 0;
        }
    }
}
