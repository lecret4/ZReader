package io.github.lecret4.zreader.storage.mlkit;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.file.JsonFileStore;

import java.io.File;
import java.util.Set;

/**
 * Google ML Kit 离线翻译模型本地目录物理存储清理器 (MlKitModelStorageHelper)
 *
 * 职责：
 * 集中管理 noBackupFilesDir/com.google.mlkit.translate.models 目录的物理删除与孤立残留目录清理。
 */
public class MlKitModelStorageHelper {

    private static final String TAG = "MlKitModelStorage";
    private static final String MLKIT_MODELS_DIR = "com.google.mlkit.translate.models";

    @Nullable
    private final Context appContext;

    public MlKitModelStorageHelper(@Nullable Context context) {
        this.appContext = context != null ? context.getApplicationContext() : null;
    }

    /**
     * 物理递归删除指定语言对目录及其下载临时目录
     *
     * @param pairDirName 模型对目录名，例如 "en_zh"
     */
    public boolean cleanLanguagePairDir(@Nullable String pairDirName) {
        if (appContext == null || pairDirName == null || pairDirName.trim().isEmpty()) {
            return false;
        }
        try {
            File modelsDir = getModelsDir();
            if (modelsDir == null || !modelsDir.exists()) {
                return false;
            }
            boolean deletedMain = JsonFileStore.deleteRecursively(new File(modelsDir, pairDirName));
            boolean deletedTemp = JsonFileStore.deleteRecursively(new File(modelsDir, "temp/" + pairDirName));
            return deletedMain || deletedTemp;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to clean physical model files for " + pairDirName, t);
            return false;
        }
    }

    /**
     * 深度清理所有不在 validPairDirNames 中的孤立/残留离线模型目录
     */
    public int cleanupOrphanedModelDirs(@NonNull Set<String> validPairDirNames) {
        if (appContext == null) {
            return 0;
        }
        int deletedCount = 0;
        try {
            File modelsDir = getModelsDir();
            if (modelsDir == null || !modelsDir.exists() || !modelsDir.isDirectory()) {
                return 0;
            }
            File[] files = modelsDir.listFiles();
            if (files == null) {
                return 0;
            }
            for (File file : files) {
                if (!file.isDirectory()) {
                    continue;
                }
                String name = file.getName();
                if ("temp".equalsIgnoreCase(name)) {
                    File[] tempFiles = file.listFiles();
                    if (tempFiles != null) {
                        for (File tempFile : tempFiles) {
                            if (!validPairDirNames.contains(tempFile.getName())) {
                                if (JsonFileStore.deleteRecursively(tempFile)) {
                                    deletedCount++;
                                }
                            }
                        }
                    }
                } else if (!validPairDirNames.contains(name)) {
                    if (JsonFileStore.deleteRecursively(file)) {
                        deletedCount++;
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to cleanup orphaned models", t);
        }
        return deletedCount;
    }

    @Nullable
    private File getModelsDir() {
        if (appContext == null) {
            return null;
        }
        File noBackupDir = appContext.getNoBackupFilesDir();
        if (noBackupDir == null || !noBackupDir.exists()) {
            return null;
        }
        return new File(noBackupDir, MLKIT_MODELS_DIR);
    }
}
