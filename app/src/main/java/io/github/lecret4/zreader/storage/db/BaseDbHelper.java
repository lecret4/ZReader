package io.github.lecret4.zreader.storage.db;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 本地 SQLite 缓存数据库抽象基类 (BaseDbHelper)
 * 提取并封装通用的数据库文件大小统计、记录计数、内存与磁盘异步清空以及哈希摘要计算等公共逻辑。
 */
public abstract class BaseDbHelper extends SQLiteOpenHelper {

    protected final Context appContext;
    protected final ExecutorService ioExecutor;

    public BaseDbHelper(@NonNull Context context, @NonNull String name, int version) {
        super(context.getApplicationContext(), name, null, version);
        this.appContext = context.getApplicationContext();
        this.ioExecutor = Executors.newSingleThreadExecutor();
    }

    public BaseDbHelper(@Nullable Context context, @Nullable String name, @Nullable SQLiteDatabase.CursorFactory factory, int version) {
        super(context != null ? context.getApplicationContext() : null, name, factory, version);
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.ioExecutor = Executors.newSingleThreadExecutor();
    }

    /**
     * 获取当前数据库管理的主表名称
     */
    public abstract String getTableName();

    /**
     * 获取日志 TAG
     */
    public abstract String getTag();

    /**
     * 清空内存一级 LruCache
     */
    public abstract void clearMemoryCache();

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        try {
            db.enableWriteAheadLogging();
        } catch (Exception ignored) {
        }
    }

    /**
     * 获取当前主表的数据记录总数
     */
    public long getCacheCount() {
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM " + getTableName(), null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getLong(0);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /**
     * 计算数据库磁盘文件所占用的字节大小（包含 .db、-wal 与 -shm 文件）
     * 当主表记录数为 0 时，直接返回 0L，避免展示 SQLite 表结构元数据物理开销（如 60 KB）
     */
    public long getDatabaseSizeBytes() {
        if (getCacheCount() == 0) {
            return 0;
        }
        if (appContext != null) {
            File dbFile = appContext.getDatabasePath(getDatabaseName());
            if (dbFile != null && dbFile.exists()) {
                long size = dbFile.length();
                File walFile = new File(dbFile.getPath() + "-wal");
                if (walFile.exists()) size += walFile.length();
                File shmFile = new File(dbFile.getPath() + "-shm");
                if (shmFile.exists()) size += shmFile.length();
                return size;
            }
        }
        return 0;
    }

    /**
     * 强制截断并重置 WAL 日志文件至 0 字节，防止多次写入/清空后 WAL 膨胀
     */
    public void checkpointTruncate(@Nullable SQLiteDatabase db) {
        if (db == null || !db.isOpen()) return;
        try (Cursor cursor = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
            if (cursor != null) {
                cursor.moveToFirst();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 同步清空缓存：清空内存缓存、删除主表数据、执行 VACUUM 回收磁盘空间并截断 WAL
     */
    public int clearAllSync() {
        clearMemoryCache();
        try {
            SQLiteDatabase db = getWritableDatabase();
            int deleted = db.delete(getTableName(), null, null);
            try {
                db.execSQL("VACUUM");
            } catch (Exception ignored) {
            }
            checkpointTruncate(db);
            return deleted;
        } catch (Exception e) {
            Log.e(getTag(), "Clear cache failed", e);
            return 0;
        }
    }

    /**
     * 异步清空缓存
     */
    public void clearAll() {
        ioExecutor.execute(this::clearAllSync);
    }

    /**
     * 清空缓存别名（兼容性方法）
     */
    public void clearAllCache() {
        clearAll();
    }

    public static String md5(String input) {
        if (input == null) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(input.hashCode());
        }
    }

    public static String sha256(String input) {
        if (input == null) return "";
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
