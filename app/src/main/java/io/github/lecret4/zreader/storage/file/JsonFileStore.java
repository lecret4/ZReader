package io.github.lecret4.zreader.storage.file;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 统一 JSON 与本地文件原子读写引擎 (JsonFileStore)
 *
 * 职责：
 * 1. 统一提供本地 JSON / 文本文件的读取、原子化写入 (tmp + fsync + replace) 与物理删除；
 * 2. 管理统一的串行后台写盘线程池，支持异步落盘与 flushSync 同步屏障；
 * 3. 清理残留的临时文件 (*.tmp)。
 */
public class JsonFileStore {

    private static final String TAG = "JsonFileStore";

    private final File baseDir;
    private final ExecutorService writeExecutor;
    private volatile Thread workerThread;

    public JsonFileStore(@NonNull File baseDir) {
        this.baseDir = baseDir;
        this.writeExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ZReader-JsonFileStore");
            t.setDaemon(true);
            workerThread = t;
            return t;
        });
    }

    @NonNull
    public File getBaseDir() {
        return baseDir;
    }

    @NonNull
    public File resolveFile(@NonNull String fileName) {
        return new File(baseDir, fileName);
    }

    public boolean exists(@NonNull String fileName) {
        return resolveFile(fileName).exists();
    }

    @Nullable
    public String readUtf8(@NonNull String fileName) {
        return readFileUtf8(resolveFile(fileName));
    }

    @Nullable
    public static String readFileUtf8(@NonNull File file) {
        if (!file.exists() || !file.isFile()) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = fis.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_json_read),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_msg_json_read_failed, file.getName()),
                    e);
            Log.e(TAG, "Failed to read file: " + file.getAbsolutePath(), e);
            return null;
        }
    }

    public boolean writeUtf8Sync(@NonNull String fileName, @NonNull String content) {
        final File target = resolveFile(fileName);
        return runSyncOnWriter(() -> writeFileUtf8Atomically(target, content));
    }

    public void writeUtf8Async(@NonNull String fileName, @NonNull String content) {
        final File target = resolveFile(fileName);
        writeExecutor.execute(() -> writeFileUtf8Atomically(target, content));
    }

    public void submitWriteTask(@NonNull Runnable task) {
        writeExecutor.execute(task);
    }

    public void flushSync() {
        if (Thread.currentThread() == workerThread) {
            return;
        }
        try {
            Future<?> future = writeExecutor.submit(() -> {
            });
            future.get();
        } catch (Exception e) {
            Log.w(TAG, "flushSync interrupted", e);
        }
    }

    public boolean deleteFileSync(@NonNull String fileName) {
        return runSyncOnWriter(() -> {
            File file = resolveFile(fileName);
            File tempFile = new File(baseDir, fileName + ".tmp");
            boolean deletedMain = !file.exists() || file.delete();
            if (tempFile.exists()) {
                tempFile.delete();
            }
            return deletedMain;
        });
    }

    /**
     * 将同步写/删也串行排队到后台写线程，防止同步写入与在途异步写入竞争同一 *.tmp 或被旧异步快照回写覆盖。
     */
    private boolean runSyncOnWriter(@NonNull Callable<Boolean> task) {
        if (Thread.currentThread() == workerThread) {
            try {
                return Boolean.TRUE.equals(task.call());
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                return false;
            }
        }
        try {
            return Boolean.TRUE.equals(writeExecutor.submit(task).get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            return false;
        }
    }

    /**
     * 原子写入 UTF-8 文本到目标文件：
     * 1. 写入 .tmp 并强制 getFD().sync()；
     * 2. renameTo 覆盖目标文件（必要时删除旧文件重命名，仍失败则流拷贝兜底）。
     */
    public static boolean writeFileUtf8Atomically(@NonNull File targetFile, @NonNull String content) {
        File parent = targetFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_json_write),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_msg_json_mkdir_failed, parent.getName()),
                    null);
            Log.e(TAG, "Failed to create parent dir: " + parent.getAbsolutePath());
            return false;
        }

        File tempFile = new File(parent, targetFile.getName() + ".tmp");
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);

        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(bytes);
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (Throwable ignored) {
            }
        } catch (IOException e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_json_write),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_msg_json_write_tmp_failed, tempFile.getName()),
                    e);
            Log.e(TAG, "Failed to write temp file: " + tempFile.getAbsolutePath(), e);
            if (tempFile.exists()) {
                tempFile.delete();
            }
            return false;
        }

        if (tempFile.renameTo(targetFile)) {
            return true;
        }

        if (targetFile.exists() && targetFile.delete() && tempFile.renameTo(targetFile)) {
            return true;
        }

        // 兜底直接覆写目标文件并清理 tmp
        try (FileOutputStream fos = new FileOutputStream(targetFile)) {
            fos.write(bytes);
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (Throwable ignored) {
            }
            return true;
        } catch (IOException e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_json_write),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_msg_json_write_target_failed, targetFile.getName()),
                    e);
            Log.e(TAG, "Fallback write failed: " + targetFile.getAbsolutePath(), e);
            return false;
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }
    }

    /**
     * 清理指定目录下所有遗留的 *.tmp 临时文件（如写入崩溃遗留）
     */
    public static int cleanupStrayTempFiles(@Nullable File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            return 0;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return 0;
        }
        int deleted = 0;
        for (File child : children) {
            if (child.isFile() && child.getName().endsWith(".tmp")) {
                if (child.delete()) {
                    deleted++;
                }
            }
        }
        return deleted;
    }

    public static boolean copyFile(@NonNull File src, @NonNull File dst) {
        if (!src.exists() || !src.isFile()) {
            return false;
        }
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            out.flush();
            return true;
        } catch (IOException e) {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_json_copy),
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_msg_json_copy_failed, src.getName()),
                    e);
            Log.e(TAG, "Failed to copy file: " + src.getAbsolutePath(), e);
            return false;
        }
    }

    public static boolean deleteRecursively(@Nullable File fileOrDirectory) {
        if (fileOrDirectory == null || !fileOrDirectory.exists()) {
            return false;
        }
        if (fileOrDirectory.isDirectory()) {
            File[] children = fileOrDirectory.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        return fileOrDirectory.delete();
    }
}
