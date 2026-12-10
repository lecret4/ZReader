package io.github.lecret4.zreader.storage.works;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.storage.file.JsonFileStore;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 作品文件与 SAF 文档权限存储引擎 (WorksFileStore)
 *
 * 职责：
 * 1. 统一管理 works/ 目录定位、AO3 下载流原子落盘、本地作品文件检索与列出；
 * 2. 统一处理书籍本地文件或 content:// SAF 文档的重命名与物理删除；
 * 3. 集中维护 SAF PersistableUriPermission 授予、释放与孤立权限清理；
 * 4. 清理 works/ 目录下的半途临时文件 (.tmp*)。
 */
public class WorksFileStore {

    private static final String TAG = "WorksFileStore";

    @Nullable
    private final Context appContext;
    @Nullable
    private final File fallbackFilesDir;
    @Nullable
    private final File explicitWorksDir;

    public WorksFileStore(@Nullable Context context, @Nullable File fallbackFilesDir) {
        this(context, fallbackFilesDir, null);
    }

    public WorksFileStore(@Nullable Context context,
                          @Nullable File fallbackFilesDir,
                          @Nullable File explicitWorksDir) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.fallbackFilesDir = fallbackFilesDir;
        this.explicitWorksDir = explicitWorksDir;
    }

    @Nullable
    public File getWorksDirectory() {
        if (explicitWorksDir != null) {
            if (!explicitWorksDir.exists()) {
                explicitWorksDir.mkdirs();
            }
            return explicitWorksDir;
        }
        File dir = null;
        if (appContext != null) {
            File extFiles = appContext.getExternalFilesDir(null);
            if (extFiles != null && extFiles.getParentFile() != null) {
                dir = new File(extFiles.getParentFile(), "works");
            } else {
                dir = new File(appContext.getFilesDir(), "works");
            }
        } else if (fallbackFilesDir != null) {
            dir = new File(fallbackFilesDir, "works");
        }
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @Nullable
    public File findDownloadedWorkFile(@Nullable String workId, @Nullable String title) {
        if (workId == null || workId.trim().isEmpty()) {
            return null;
        }
        File worksDir = getWorksDirectory();
        if (worksDir == null || !worksDir.exists() || !worksDir.isDirectory()) {
            return null;
        }
        String cleanId = workId.trim();
        if (title != null && !title.trim().isEmpty()) {
            String safeTitle = sanitizeFileName(title, cleanId);
            File exactFile = new File(worksDir, safeTitle + ".html");
            if (exactFile.exists() && exactFile.length() > 0) {
                String fileWorkId = Ao3Utils.extractWorkId(exactFile);
                if (cleanId.equals(fileWorkId)) {
                    return exactFile;
                }
            }
        }

        File[] files = worksDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.length() > 0) {
                    String name = f.getName().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".html") || name.endsWith(".htm")) {
                        String fileWorkId = Ao3Utils.extractWorkId(f);
                        if (cleanId.equals(fileWorkId)) {
                            return f;
                        }
                    }
                }
            }
        }
        return null;
    }

    @NonNull
    public File resolveWorkTargetFile(@NonNull String workId, @Nullable String title) throws IOException {
        File worksDir = getWorksDirectory();
        if (worksDir == null) {
            throw new IOException("Works directory unavailable");
        }
        String cleanId = workId.trim();
        String safeTitle = sanitizeFileName(title, cleanId);
        File candidate = new File(worksDir, safeTitle + ".html");
        if (candidate.exists()) {
            String existingWorkId = Ao3Utils.extractWorkId(candidate);
            if (existingWorkId != null && !existingWorkId.trim().isEmpty() && !cleanId.equals(existingWorkId.trim())) {
                return new File(worksDir, safeTitle + "_" + cleanId + ".html");
            }
        }
        return candidate;
    }

    public boolean isFileInWorksDirectory(@Nullable File file) {
        if (file == null) {
            return false;
        }
        File worksDir = getWorksDirectory();
        if (worksDir == null) {
            return false;
        }
        try {
            File canonicalDir = worksDir.getCanonicalFile();
            File canonicalParent = file.getCanonicalFile().getParentFile();
            return canonicalParent != null && canonicalDir.equals(canonicalParent);
        } catch (IOException e) {
            File parent = file.getParentFile();
            return parent != null && worksDir.equals(parent);
        }
    }

    @NonNull
    public File writeWorkStreamAtomically(@NonNull String workId,
                                          @Nullable String title,
                                          @NonNull InputStream input) throws IOException {
        File targetFile = resolveWorkTargetFile(workId, title);
        return writeWorkStreamToFileAtomically(targetFile, workId, input);
    }

    @NonNull
    public File writeWorkStreamToFileAtomically(@NonNull File targetFile,
                                                @NonNull String workId,
                                                @NonNull InputStream input) throws IOException {
        File parentDir = targetFile.getParentFile();
        if (parentDir == null) {
            parentDir = getWorksDirectory();
        }
        if (parentDir == null) {
            throw new IOException("Target directory unavailable");
        }
        if (!parentDir.exists()) {
            parentDir.mkdirs();
        }
        File tempFile = new File(parentDir, ".tmp_" + System.currentTimeMillis() + "_" + workId.trim() + ".html");
        try {
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = input.read(buffer)) != -1) {
                    fos.write(buffer, 0, len);
                }
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (Throwable ignored) {
                }
            }
            if (!tempFile.exists() || tempFile.length() == 0) {
                throw new IOException("Empty download stream for work " + workId);
            }
            if (targetFile.exists()) {
                targetFile.delete();
            }
            if (!tempFile.renameTo(targetFile)) {
                if (!JsonFileStore.copyFile(tempFile, targetFile)) {
                    throw new IOException("Failed to move downloaded file into place: " + targetFile.getAbsolutePath());
                }
            }
            return targetFile;
        } catch (IOException e) {
            if (tempFile.exists()) {
                tempFile.delete();
            }
            if (targetFile.exists() && targetFile.length() == 0) {
                targetFile.delete();
            }
            throw e;
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }
    }

    @NonNull
    public List<File> listWorksFiles() {
        List<File> result = new ArrayList<>();
        File worksDir = getWorksDirectory();
        if (worksDir == null || !worksDir.exists() || !worksDir.isDirectory()) {
            return result;
        }
        File[] files = worksDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !f.getName().startsWith(".tmp")) {
                    result.add(f);
                }
            }
        }
        return result;
    }

    public boolean deleteWorksFile(@Nullable File file) {
        if (file == null || !file.exists()) {
            return false;
        }
        return file.delete();
    }

    public int cleanupStrayTempFiles() {
        File worksDir = getWorksDirectory();
        if (worksDir == null || !worksDir.exists() || !worksDir.isDirectory()) {
            return 0;
        }
        File[] files = worksDir.listFiles();
        if (files == null) {
            return 0;
        }
        int deleted = 0;
        for (File f : files) {
            if (f.isFile() && (f.getName().endsWith(".tmp") || f.getName().startsWith(".tmp_"))) {
                if (f.delete()) {
                    deleted++;
                }
            }
        }
        return deleted;
    }

    /**
     * 物理重命名书籍文件（支持 SAF content:// 与本地文件路径），成功返回新 URI 字符串，失败返回 null
     */
    @Nullable
    public String renameBookFile(@Nullable String oldUriStr, @Nullable String newDisplayName) {
        if (oldUriStr == null || oldUriStr.trim().isEmpty() || newDisplayName == null || newDisplayName.trim().isEmpty()) {
            return null;
        }
        String trimmedOld = oldUriStr.trim();
        String trimmedNew = newDisplayName.trim();
        try {
            if (trimmedOld.startsWith("content://")) {
                if (appContext == null) {
                    return null;
                }
                Uri uri = Uri.parse(trimmedOld);
                Uri renamedUri = DocumentsContract.renameDocument(appContext.getContentResolver(), uri, trimmedNew);
                return renamedUri != null ? renamedUri.toString() : null;
            }
            File oldFile = StorageUriNormalizer.resolveLocalFile(trimmedOld);
            if (oldFile == null && !trimmedOld.contains("://")) {
                oldFile = new File(trimmedOld);
            }
            if (oldFile != null && oldFile.exists() && oldFile.getParentFile() != null) {
                String oldName = oldFile.getName();
                String ext = "";
                int dotIdx = oldName.lastIndexOf('.');
                if (dotIdx >= 0) {
                    ext = oldName.substring(dotIdx);
                }
                String targetName = trimmedNew.toLowerCase(Locale.ROOT).endsWith(ext.toLowerCase(Locale.ROOT))
                        ? trimmedNew
                        : (trimmedNew + ext);
                File newFile = new File(oldFile.getParentFile(), targetName);
                if (!newFile.exists() && oldFile.renameTo(newFile)) {
                    return trimmedOld.toLowerCase(Locale.ROOT).startsWith("file://")
                            ? Uri.fromFile(newFile).toString()
                            : newFile.getAbsolutePath();
                }
            }
        } catch (Throwable e) {
            safeLogE("Rename physical file failed: " + oldUriStr, e);
        }
        return null;
    }

    public boolean deleteBookPhysicalFile(@Nullable String bookUri) {
        if (bookUri == null || bookUri.trim().isEmpty()) {
            return false;
        }
        String trimmed = bookUri.trim();
        try {
            if (trimmed.startsWith("content://")) {
                if (appContext == null) {
                    return false;
                }
                Uri uri = Uri.parse(trimmed);
                return DocumentsContract.deleteDocument(appContext.getContentResolver(), uri);
            }
            File f = StorageUriNormalizer.resolveLocalFile(trimmed);
            if (f == null && !trimmed.contains("://")) {
                f = new File(trimmed);
            }
            if (f != null && f.exists()) {
                return f.delete();
            }
        } catch (Throwable e) {
            safeLogE("Delete physical file failed: " + bookUri, e);
        }
        return false;
    }

    public boolean hasPersistedReadUriPermission(@Nullable Uri uri) {
        if (uri == null) {
            return false;
        }
        if (!ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(uri.getScheme())) {
            return true;
        }
        if (appContext == null) {
            return false;
        }
        try {
            List<UriPermission> perms = appContext.getContentResolver().getPersistedUriPermissions();
            if (perms != null) {
                for (UriPermission perm : perms) {
                    if (perm != null && uri.equals(perm.getUri()) && perm.isReadPermission()) {
                        return true;
                    }
                }
            }
        } catch (Throwable e) {
            safeLogE("hasPersistedReadUriPermission failed: " + uri, e);
        }
        return false;
    }

    public boolean takePersistableUriPermission(@Nullable Uri uri, int modeFlags) {
        if (uri == null) {
            return false;
        }
        if (!ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(uri.getScheme())) {
            return true;
        }
        if (appContext == null) {
            return false;
        }
        int takeFlags = modeFlags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (takeFlags == 0) {
            takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        }
        try {
            appContext.getContentResolver().takePersistableUriPermission(uri, takeFlags);
            return true;
        } catch (Throwable e) {
            if ((takeFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0 && takeFlags != Intent.FLAG_GRANT_READ_URI_PERMISSION) {
                try {
                    appContext.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    return true;
                } catch (Throwable ignored) {
                }
            }
            if (hasPersistedReadUriPermission(uri)) {
                return true;
            }
            safeLogE("takePersistableUriPermission failed: " + uri, e);
            return false;
        }
    }

    public void releasePersistableUriPermission(@Nullable String uriStr) {
        if (appContext == null || uriStr == null || !uriStr.trim().startsWith("content://")) {
            return;
        }
        try {
            Uri target = Uri.parse(uriStr.trim());
            ContentResolver cr = appContext.getContentResolver();
            List<UriPermission> perms = cr.getPersistedUriPermissions();
            if (perms != null) {
                for (UriPermission perm : perms) {
                    if (perm != null && target.equals(perm.getUri())) {
                        int flags = 0;
                        if (perm.isReadPermission()) flags |= Intent.FLAG_GRANT_READ_URI_PERMISSION;
                        if (perm.isWritePermission()) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                        if (flags == 0) flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
                        cr.releasePersistableUriPermission(target, flags);
                    }
                }
            }
        } catch (Throwable e) {
            safeLogE("releasePersistableUriPermission failed: " + uriStr, e);
        }
    }

    public int pruneOrphanPersistableUriPermissions(@NonNull Collection<String> activeNormalizedUris) {
        if (appContext == null) {
            return 0;
        }
        int released = 0;
        try {
            ContentResolver cr = appContext.getContentResolver();
            List<UriPermission> perms = cr.getPersistedUriPermissions();
            if (perms == null || perms.isEmpty()) {
                return 0;
            }
            Set<String> activeSet = new HashSet<>(activeNormalizedUris);
            for (UriPermission perm : perms) {
                if (perm == null || perm.getUri() == null) {
                    continue;
                }
                String raw = perm.getUri().toString();
                String norm = StorageUriNormalizer.normalizeUriKey(raw);
                if (!activeSet.contains(raw) && !activeSet.contains(norm)) {
                    int flags = 0;
                    if (perm.isReadPermission()) flags |= Intent.FLAG_GRANT_READ_URI_PERMISSION;
                    if (perm.isWritePermission()) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    if (flags == 0) flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
                    try {
                        cr.releasePersistableUriPermission(perm.getUri(), flags);
                        released++;
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable e) {
            safeLogE("Failed pruning SAF permissions", e);
        }
        return released;
    }

    @NonNull
    public static String sanitizeFileName(@Nullable String title, @NonNull String workId) {
        if (title != null && !title.trim().isEmpty()) {
            return title.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        }
        return "work_" + workId.trim();
    }

    private static void safeLogE(String msg, Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_works_store),
                    io.github.lecret4.zreader.common.text.UiText.raw(msg),
                    e);
        } catch (Throwable ignored) {
        }
        try {
            Log.e(TAG, msg, e);
        } catch (Throwable ignored) {
        }
    }
}
