package io.github.lecret4.zreader.storage.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.File;

/**
 * 安全加密偏好存储工厂 (SecurePreferencesFactory)
 *
 * 位于 storage.security 包内，统一为敏感凭据（Cookie/Session、AI Key 等）提供 AES256 加密 SP 实例：
 * - 主密钥由 AndroidKeyStore 托管；
 * - 若密文文件或 Keystore 损坏，自动物理删除残损加密文件并重建，避免永久崩溃；
 * - 极端设备环境下兜底降级为 MODE_PRIVATE SharedPreferences。
 */
public final class SecurePreferencesFactory {

    private static final String TAG = "SecurePrefsFactory";

    private SecurePreferencesFactory() {
    }

    @NonNull
    public static SharedPreferences createEncryptedPreferences(@NonNull Context context, @NonNull String prefName) {
        Context appContext = context.getApplicationContext();
        try {
            return buildEncryptedPrefs(appContext, prefName);
        } catch (Throwable firstError) {
            Log.w(TAG, "EncryptedSharedPreferences init failed for " + prefName + ", clearing corrupted store and retrying", firstError);
            clearCorruptedPrefFile(appContext, prefName);
            try {
                return buildEncryptedPrefs(appContext, prefName);
            } catch (Throwable retryError) {
                Log.e(TAG, "EncryptedSharedPreferences retry failed for " + prefName + ", falling back to private SharedPreferences", retryError);
                return appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE);
            }
        }
    }

    @NonNull
    private static SharedPreferences buildEncryptedPrefs(@NonNull Context appContext, @NonNull String prefName) throws Exception {
        MasterKey masterKey = new MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build();

        return EncryptedSharedPreferences.create(
                appContext,
                prefName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        );
    }

    private static void clearCorruptedPrefFile(@NonNull Context appContext, @NonNull String prefName) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appContext.deleteSharedPreferences(prefName);
            }
        } catch (Throwable ignored) {
        }
        try {
            File dataDir = new File(appContext.getApplicationInfo().dataDir);
            File sharedPrefsDir = new File(dataDir, "shared_prefs");
            File target = new File(sharedPrefsDir, prefName + ".xml");
            if (target.exists()) {
                target.delete();
            }
            File bak = new File(sharedPrefsDir, prefName + ".xml.bak");
            if (bak.exists()) {
                bak.delete();
            }
        } catch (Throwable ignored) {
        }
    }
}
