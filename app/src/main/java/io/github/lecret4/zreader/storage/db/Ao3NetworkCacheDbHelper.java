package io.github.lecret4.zreader.storage.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AO3 统一网络响应缓存数据库 (zreader_ao3_network_cache.db)
 * <p>
 * 负责持久化存储所有 AO3 只读网络响应，内置两级 TTL（SHORT / LONG）、
 * 会话作用域隔离、按作品+端点粒度的定向失效，以及达到容量上限后的 LRU 活跃度主动淘汰。
 */
public class Ao3NetworkCacheDbHelper extends BaseDbHelper implements Ao3NetworkCacheBackend {

    private static final String TAG = "Ao3NetworkCacheDbHelper";
    private static final String DB_NAME = "zreader_ao3_network_cache.db";
    private static final int DB_VERSION = 2;

    private static final String TABLE_CACHE = "network_response_cache";
    private static final String COL_KEY = "cache_key";
    private static final String COL_SESSION_SCOPE = "session_scope";
    private static final String COL_ENDPOINT_GROUP = "endpoint_group";
    private static final String COL_WORK_ID = "work_id";
    private static final String COL_REQUEST_URL = "request_url";
    private static final String COL_TTL_TIER = "ttl_tier";
    private static final String COL_RESPONSE_BODY = "response_body";
    private static final String COL_BYTE_SIZE = "byte_size";
    private static final String COL_CREATED_TIME = "created_time";
    private static final String COL_LAST_ACCESS_TIME = "last_access_time";

    private static final int L1_MAX_ENTRIES = 32;
    private static final long ACCESS_TOUCH_DEBOUNCE_MS = 5_000L;

    private static volatile Ao3NetworkCacheDbHelper instance;

    private static final class MemoryEntry {
        final String cacheKey;
        final Ao3CacheTier tier;
        final String responseBody;
        final long createdTime;
        volatile long lastAccessTime;

        MemoryEntry(String cacheKey, Ao3CacheTier tier, String responseBody, long createdTime, long lastAccessTime) {
            this.cacheKey = cacheKey;
            this.tier = tier;
            this.responseBody = responseBody;
            this.createdTime = createdTime;
            this.lastAccessTime = lastAccessTime;
        }
    }

    private final LruCache<String, MemoryEntry> memoryCache = new LruCache<>(L1_MAX_ENTRIES);
    private final Object dbWriteLock = new Object();

    public static Ao3NetworkCacheDbHelper getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (Ao3NetworkCacheDbHelper.class) {
                if (instance == null) {
                    instance = new Ao3NetworkCacheDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private Ao3NetworkCacheDbHelper(@NonNull Context context) {
        super(context, DB_NAME, DB_VERSION);
    }

    @Override
    public String getTableName() {
        return TABLE_CACHE;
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
        String createSql = "CREATE TABLE IF NOT EXISTS " + TABLE_CACHE + " ("
                + COL_KEY + " TEXT PRIMARY KEY, "
                + COL_SESSION_SCOPE + " TEXT NOT NULL, "
                + COL_ENDPOINT_GROUP + " TEXT NOT NULL, "
                + COL_WORK_ID + " TEXT, "
                + COL_REQUEST_URL + " TEXT NOT NULL, "
                + COL_TTL_TIER + " TEXT NOT NULL, "
                + COL_RESPONSE_BODY + " TEXT NOT NULL, "
                + COL_BYTE_SIZE + " INTEGER NOT NULL, "
                + COL_CREATED_TIME + " INTEGER NOT NULL, "
                + COL_LAST_ACCESS_TIME + " INTEGER NOT NULL"
                + ")";
        db.execSQL(createSql);
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_net_cache_lru ON " + TABLE_CACHE + " (" + COL_LAST_ACCESS_TIME + " ASC)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_net_cache_work_ep ON " + TABLE_CACHE + " (" + COL_WORK_ID + ", " + COL_ENDPOINT_GROUP + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_net_cache_session ON " + TABLE_CACHE + " (" + COL_SESSION_SCOPE + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_CACHE);
        onCreate(db);
    }

    @NonNull
    public static String computeCacheKey(@NonNull String sessionScope, @NonNull String canonicalUrl) {
        String raw = sessionScope + "\0" + canonicalUrl;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return raw;
        }
    }

    public static long resolveLimitBytes(int maxCacheSizeMb) {
        int effectiveMb = Math.max(Ao3CacheTier.MIN_CACHE_SIZE_MB, maxCacheSizeMb);
        return effectiveMb * 1024L * 1024L;
    }

    @Nullable
    @Override
    public String getCachedResponse(@NonNull String cacheKey, int shortTtlMinutes, int longTtlMinutes) {
        long now = System.currentTimeMillis();
        MemoryEntry l1 = memoryCache.get(cacheKey);
        if (l1 != null) {
            if (l1.tier.isExpired(l1.createdTime, now, shortTtlMinutes, longTtlMinutes)) {
                memoryCache.remove(cacheKey);
                deleteEntryAsync(cacheKey);
                return null;
            }
            if (now - l1.lastAccessTime >= ACCESS_TOUCH_DEBOUNCE_MS) {
                l1.lastAccessTime = now;
                touchAccessTimeAsync(cacheKey, now);
            }
            return l1.responseBody;
        }

        Cursor cursor = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            cursor = db.query(
                    TABLE_CACHE,
                    new String[]{COL_TTL_TIER, COL_RESPONSE_BODY, COL_CREATED_TIME, COL_LAST_ACCESS_TIME},
                    COL_KEY + " = ?",
                    new String[]{cacheKey},
                    null,
                    null,
                    null
            );
            if (cursor != null && cursor.moveToFirst()) {
                Ao3CacheTier tier = Ao3CacheTier.fromStorageValue(cursor.getString(0));
                String body = cursor.getString(1);
                long createdTime = cursor.getLong(2);
                long lastAccess = cursor.getLong(3);

                if (tier.isExpired(createdTime, now, shortTtlMinutes, longTtlMinutes)) {
                    deleteEntryAsync(cacheKey);
                    return null;
                }

                memoryCache.put(cacheKey, new MemoryEntry(cacheKey, tier, body, createdTime, now));
                if (now - lastAccess >= ACCESS_TOUCH_DEBOUNCE_MS) {
                    touchAccessTimeAsync(cacheKey, now);
                }
                return body;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to query network cache", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    @Override
    public void putCachedResponse(@NonNull String cacheKey,
                                  @NonNull String sessionScope,
                                  @NonNull String endpointGroup,
                                  @Nullable String workId,
                                  @NonNull String requestUrl,
                                  @NonNull Ao3CacheTier tier,
                                  @NonNull String responseBody,
                                  int maxCacheSizeMb) {
        long now = System.currentTimeMillis();
        long byteSize = responseBody.getBytes(StandardCharsets.UTF_8).length;
        memoryCache.put(cacheKey, new MemoryEntry(cacheKey, tier, responseBody, now, now));

        synchronized (dbWriteLock) {
            try {
                SQLiteDatabase db = getWritableDatabase();
                ContentValues values = new ContentValues();
                values.put(COL_KEY, cacheKey);
                values.put(COL_SESSION_SCOPE, sessionScope);
                values.put(COL_ENDPOINT_GROUP, endpointGroup);
                if (workId != null && !workId.trim().isEmpty()) {
                    values.put(COL_WORK_ID, workId.trim());
                } else {
                    values.putNull(COL_WORK_ID);
                }
                values.put(COL_REQUEST_URL, requestUrl);
                values.put(COL_TTL_TIER, tier.getStorageValue());
                values.put(COL_RESPONSE_BODY, responseBody);
                values.put(COL_BYTE_SIZE, byteSize);
                values.put(COL_CREATED_TIME, now);
                values.put(COL_LAST_ACCESS_TIME, now);
                db.insertWithOnConflict(TABLE_CACHE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Exception e) {
                Log.e(TAG, "Failed to insert network cache", e);
            }
        }
        checkAndTrimCache(maxCacheSizeMb);
    }

    @Override
    public void invalidateWorkEndpoint(@NonNull String workId, @NonNull String endpointGroup) {
        String trimmedWorkId = workId.trim();
        if (trimmedWorkId.isEmpty()) {
            return;
        }
        clearMemoryCache();
        synchronized (dbWriteLock) {
            try {
                SQLiteDatabase db = getWritableDatabase();
                db.delete(TABLE_CACHE, COL_WORK_ID + " = ? AND " + COL_ENDPOINT_GROUP + " = ?",
                        new String[]{trimmedWorkId, endpointGroup});
            } catch (Exception e) {
                Log.e(TAG, "Failed to invalidate cache for work=" + trimmedWorkId + " ep=" + endpointGroup, e);
            }
        }
    }

    @Override
    public void clearSessionScope(@NonNull String sessionScope) {
        clearMemoryCache();
        synchronized (dbWriteLock) {
            try {
                SQLiteDatabase db = getWritableDatabase();
                db.delete(TABLE_CACHE, COL_SESSION_SCOPE + " = ?", new String[]{sessionScope});
            } catch (Exception e) {
                Log.e(TAG, "Failed to clear network cache for sessionScope=" + sessionScope, e);
            }
        }
    }

    @Override
    public void checkAndTrimCache(int maxCacheSizeMb) {
        long maxBytes = resolveLimitBytes(maxCacheSizeMb);
        long dbBytes = getDatabaseSizeBytes();
        long payloadBytes = queryTotalPayloadBytes();
        if (dbBytes <= maxBytes && payloadBytes <= maxBytes) {
            return;
        }

        long targetBytes = (long) (maxBytes * 0.85);
        synchronized (dbWriteLock) {
            try {
                SQLiteDatabase db = getWritableDatabase();
                long currentPayload = queryTotalPayloadBytesLocked(db);
                long currentDbBytes = getDatabaseSizeBytes();
                if (currentDbBytes <= maxBytes && currentPayload <= maxBytes) {
                    return;
                }

                long excessPayload = Math.max(0L, currentPayload - targetBytes);
                if (excessPayload == 0L && currentDbBytes > maxBytes) {
                    excessPayload = currentDbBytes - targetBytes;
                }

                List<String> keysToDelete = new ArrayList<>();
                long freedEstimate = 0L;
                Cursor cursor = null;
                try {
                    cursor = db.query(
                            TABLE_CACHE,
                            new String[]{COL_KEY, COL_BYTE_SIZE},
                            null,
                            null,
                            null,
                            null,
                            COL_LAST_ACCESS_TIME + " ASC",
                            "500"
                    );
                    while (cursor != null && cursor.moveToNext() && freedEstimate < excessPayload) {
                        keysToDelete.add(cursor.getString(0));
                        freedEstimate += Math.max(256L, cursor.getLong(1));
                    }
                } finally {
                    if (cursor != null) {
                        cursor.close();
                    }
                }

                if (!keysToDelete.isEmpty()) {
                    db.beginTransaction();
                    try {
                        for (String key : keysToDelete) {
                            memoryCache.remove(key);
                            db.delete(TABLE_CACHE, COL_KEY + " = ?", new String[]{key});
                        }
                        db.setTransactionSuccessful();
                    } finally {
                        db.endTransaction();
                    }
                }

                if (getDatabaseSizeBytes() > maxBytes) {
                    try {
                        db.execSQL("VACUUM");
                    } catch (Exception ignored) {
                    }
                }
                checkpointTruncate(db);
            } catch (Exception e) {
                Log.e(TAG, "Failed to trim network response cache", e);
            }
        }
    }

    private void deleteEntryAsync(@NonNull String cacheKey) {
        ioExecutor.execute(() -> {
            synchronized (dbWriteLock) {
                try {
                    SQLiteDatabase db = getWritableDatabase();
                    db.delete(TABLE_CACHE, COL_KEY + " = ?", new String[]{cacheKey});
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void touchAccessTimeAsync(@NonNull String cacheKey, long accessTimeMs) {
        ioExecutor.execute(() -> {
            synchronized (dbWriteLock) {
                try {
                    SQLiteDatabase db = getWritableDatabase();
                    ContentValues cv = new ContentValues();
                    cv.put(COL_LAST_ACCESS_TIME, accessTimeMs);
                    db.update(TABLE_CACHE, cv, COL_KEY + " = ?", new String[]{cacheKey});
                } catch (Exception ignored) {
                }
            }
        });
    }

    private long queryTotalPayloadBytes() {
        try {
            SQLiteDatabase db = getReadableDatabase();
            return queryTotalPayloadBytesLocked(db);
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private long queryTotalPayloadBytesLocked(@NonNull SQLiteDatabase db) {
        Cursor cursor = null;
        try {
            cursor = db.rawQuery("SELECT COALESCE(SUM(" + COL_BYTE_SIZE + "), 0) FROM " + TABLE_CACHE, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getLong(0);
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return 0L;
    }
}
