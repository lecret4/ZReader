package io.github.lecret4.zreader.translation.service;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.common.sdkinternal.MlKitContext;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.progress.GlobalProgressVisualHost;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingsActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 基于 Google ML Kit On-Device Translate 的端侧离线翻译服务
 * 完全在手机本地运行，无需用户配置 API Key，且不产生任何云端网络请求，满足非 AI 及隐私敏感内容翻译需求。
 */
public class GoogleMlKitTranslationService implements ITranslationService {

    private static final String TAG = "GoogleMlKitTranslation";
    private static volatile GoogleMlKitTranslationService instance;

    private final Handler mainHandler;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, Translator> translatorCache = new ConcurrentHashMap<>();
    private final Set<String> downloadedLanguages = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile boolean isModelsSynced = false;

    public static void ensureMlKitInitialized() {
        Context context = AppServices.getAppContext();
        if (context != null) {
            MlKitContext.initializeIfNeeded(context);
        }
    }

    private GoogleMlKitTranslationService() {
        Handler h = null;
        try {
            if (Looper.getMainLooper() != null) {
                h = new Handler(Looper.getMainLooper());
            }
        } catch (Throwable ignored) {
            h = null;
        }
        this.mainHandler = h;
        try {
            ensureMlKitInitialized();
            syncDownloadedModels(null);
        } catch (Throwable ignored) {
            isModelsSynced = true;
        }
    }

    public static GoogleMlKitTranslationService getInstance() {
        if (instance == null) {
            synchronized (GoogleMlKitTranslationService.class) {
                if (instance == null) {
                    instance = new GoogleMlKitTranslationService();
                }
            }
        }
        return instance;
    }

    public interface DeleteCallback {
        void onResult(boolean success, @Nullable String message);
    }

    public void syncDownloadedModels(@Nullable Runnable onDone) {
        try {
            ensureMlKitInitialized();
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                    .addOnSuccessListener(models -> {
                        downloadedLanguages.clear();
                        if (models != null) {
                            for (TranslateRemoteModel m : models) {
                                // 过滤掉 ML Kit 硬编码返回的内置 en，避免强制覆盖用户的删除状态
                                if (!"en".equalsIgnoreCase(m.getLanguage())) {
                                    downloadedLanguages.add(m.getLanguage());
                                }
                            }
                        }
                        restoreFromSettings();
                        cleanupOrphanedModelFiles();
                        isModelsSynced = true;
                        if (onDone != null) onDone.run();
                    })
                    .addOnFailureListener(e -> {
                        restoreFromSettings();
                        cleanupOrphanedModelFiles();
                        isModelsSynced = true;
                        if (onDone != null) onDone.run();
                    });
        } catch (Throwable t) {
            restoreFromSettings();
            cleanupOrphanedModelFiles();
            isModelsSynced = true;
            if (onDone != null) onDone.run();
        }
    }

    private Set<String> getSavedModelPack() {
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm != null) {
                Set<?> pack = sm.get(SettingKey.TRANS_GOOGLE_MODEL_PACK, Set.class);
                if (pack != null) {
                    Set<String> result = new HashSet<>();
                    for (Object o : pack) {
                        if (o != null) result.add(o.toString());
                    }
                    return result;
                }
            }
        } catch (Throwable ignored) {}
        return Collections.emptySet();
    }

    private void saveModelPack(Set<String> pack) {
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm != null) {
                sm.set(SettingKey.TRANS_GOOGLE_MODEL_PACK, pack);
            }
        } catch (Throwable ignored) {}
    }

    private void restoreFromSettings() {
        Set<String> saved = getSavedModelPack();
        for (String item : saved) {
            downloadedLanguages.add(mapToMlKitLanguage(item));
            downloadedLanguages.add(item);
        }
    }

    public void markLanguageDownloaded(@NonNull String langCode, boolean downloaded) {
        String normalized = mapToMlKitLanguage(langCode);
        if (downloaded) {
            downloadedLanguages.add(normalized);
            downloadedLanguages.add(langCode);
            sUserSuppressedUntilTime = 0;
            Set<String> pack = new HashSet<>(getSavedModelPack());
            pack.add(langCode);
            pack.add(normalized);
            saveModelPack(pack);
        } else {
            downloadedLanguages.remove(normalized);
            downloadedLanguages.remove(langCode);
            Set<String> saved = new HashSet<>(getSavedModelPack());
            Set<String> updated = new HashSet<>();
            for (String c : saved) {
                if (!langCode.equalsIgnoreCase(c) && !normalized.equalsIgnoreCase(mapToMlKitLanguage(c))) {
                    updated.add(c);
                }
            }
            saveModelPack(updated);
        }
    }

    public boolean isLanguageDownloaded(@NonNull String langCode) {
        String code = mapToMlKitLanguage(langCode);
        if (downloadedLanguages.contains(code) || downloadedLanguages.contains(langCode)) {
            return true;
        }
        SettingManager settings = AppServices.getSettingManager();
        if (settings != null) {
            Set<?> pack = settings.get(SettingKey.TRANS_GOOGLE_MODEL_PACK, Set.class);
            if (pack != null) {
                for (Object item : pack) {
                    if (item != null) {
                        String s = item.toString();
                        if (code.equalsIgnoreCase(mapToMlKitLanguage(s)) || langCode.equalsIgnoreCase(s)) {
                            downloadedLanguages.add(code);
                            return true;
                        }
                    }
                }
            }
        }
        Set<String> saved = getSavedModelPack();
        for (String item : saved) {
            String itemCode = mapToMlKitLanguage(item);
            if (code.equalsIgnoreCase(itemCode) || langCode.equalsIgnoreCase(item)) {
                downloadedLanguages.add(code);
                return true;
            }
        }
        return false;
    }

    public boolean isLanguagePairDownloaded(@NonNull String sourceLang, @NonNull String targetLang) {
        String s = mapToMlKitLanguage(sourceLang);
        String t = mapToMlKitLanguage(targetLang);
        return isLanguageDownloaded(s) && isLanguageDownloaded(t);
    }

    public void deleteLanguageModel(@NonNull String langCode, @Nullable DeleteCallback callback) {
        String normalized = mapToMlKitLanguage(langCode);
        markLanguageDownloaded(normalized, false);
        markLanguageDownloaded(langCode, false);
        cleanPhysicalModelFiles(normalized);
        cleanPhysicalModelFiles(langCode);

        // 同步从应用全局设置 TRANS_GOOGLE_MODEL_PACK 中清除该语言
        Set<String> saved = new HashSet<>(getSavedModelPack());
        Set<String> updated = new HashSet<>();
        for (String c : saved) {
            if (!langCode.equalsIgnoreCase(c) && !normalized.equalsIgnoreCase(mapToMlKitLanguage(c))) {
                updated.add(c);
            }
        }
        saveModelPack(updated);

        if ("en".equalsIgnoreCase(langCode) || "en".equalsIgnoreCase(normalized)) {
            // Google ML Kit 端侧将英语作为基础内置模型打包在应用内，无需调用远程模型删除
            for (String key : new java.util.ArrayList<>(translatorCache.keySet())) {
                if (key.startsWith("en->") || key.endsWith("->en")) {
                    Translator t = translatorCache.remove(key);
                    if (t != null) t.close();
                }
            }
            if (downloadedLanguages.isEmpty()) {
                cleanupOrphanedModelFiles();
            }
            if (callback != null) {
                callback.onResult(true, null);
            }
            return;
        }

        try {
            ensureMlKitInitialized();
            RemoteModelManager mgr = RemoteModelManager.getInstance();
            TranslateRemoteModel tm = new TranslateRemoteModel.Builder(normalized).build();
            mgr.deleteDownloadedModel(tm).addOnCompleteListener(task -> {
                markLanguageDownloaded(normalized, false);
                markLanguageDownloaded(langCode, false);
                cleanPhysicalModelFiles(normalized);
                cleanPhysicalModelFiles(langCode);
                cleanupOrphanedModelFiles();
                for (String key : new java.util.ArrayList<>(translatorCache.keySet())) {
                    if (key.startsWith(normalized + "->") || key.endsWith("->" + normalized)) {
                        Translator t = translatorCache.remove(key);
                        if (t != null) t.close();
                    }
                }
                if (task.isSuccessful()) {
                    if (callback != null) callback.onResult(true, null);
                } else {
                    Exception e = task.getException();
                    String msg = (e != null && e.getMessage() != null && !e.getMessage().isEmpty())
                            ? e.getMessage()
                            : resolveStr(R.string.mlkit_err_delete_failed);
                    if (callback != null) callback.onResult(false, msg);
                }
            });
        } catch (Throwable t) {
            markLanguageDownloaded(normalized, false);
            markLanguageDownloaded(langCode, false);
            cleanPhysicalModelFiles(normalized);
            cleanPhysicalModelFiles(langCode);
            cleanupOrphanedModelFiles();
            if (callback != null) callback.onResult(false, t.getMessage());
        }
    }

    public void deleteLanguageModel(@NonNull String langCode, @Nullable Runnable onComplete) {
        deleteLanguageModel(langCode, (success, message) -> {
            if (onComplete != null) onComplete.run();
        });
    }

    public void deleteLanguagePair(@NonNull String sourceLang, @NonNull String targetLang, @Nullable Runnable onComplete) {
        ensureMlKitInitialized();
        RemoteModelManager mgr = RemoteModelManager.getInstance();
        TranslateRemoteModel tm = new TranslateRemoteModel.Builder(targetLang).build();
        mgr.deleteDownloadedModel(tm).addOnCompleteListener(task -> {
            markLanguageDownloaded(targetLang, false);
            cleanPhysicalModelFiles(targetLang);
            cleanupOrphanedModelFiles();
            translatorCache.remove(sourceLang + "->" + targetLang);
            if (onComplete != null) onComplete.run();
        });
    }

    /**
     * 根据语言代码获取其与英语构成的模型目录名（遵循 ML Kit 内部字母序排序规则，如 en_zh, en_ja, de_en 等）
     */
    @NonNull
    public static String getLanguagePairDirName(@NonNull String langCode) {
        String normalized = mapToMlKitLanguage(langCode);
        String[] pair = new String[] { "en", normalized.toLowerCase(Locale.ROOT) };
        Arrays.sort(pair);
        return pair[0] + "_" + pair[1];
    }

    /**
     * 物理递归删除指定语言对应的离线模型目录及下载临时目录（统一委托 StorageManager）
     */
    private void cleanPhysicalModelFiles(@NonNull String langCode) {
        Context context = AppServices.getAppContext();
        if (context == null) return;
        io.github.lecret4.zreader.storage.StorageManager.getInstance(context)
                .cleanMlKitLanguagePairDir(getLanguagePairDirName(langCode));
    }

    /**
     * 深度异步清理所有未在已下载列表中的孤立/残留离线模型文件（统一委托 StorageManager）
     */
    public void cleanupOrphanedModelFiles() {
        Context context = AppServices.getAppContext();
        if (context == null) return;
        Set<String> validPairs = new HashSet<>();
        for (String lang : downloadedLanguages) {
            if (!"en".equalsIgnoreCase(lang)) {
                validPairs.add(getLanguagePairDirName(lang));
            }
        }
        Set<String> savedPack = getSavedModelPack();
        for (String lang : savedPack) {
            if (!"en".equalsIgnoreCase(lang)) {
                validPairs.add(getLanguagePairDirName(lang));
            }
        }
        io.github.lecret4.zreader.storage.StorageManager.getInstance(context)
                .cleanupOrphanedMlKitModelDirsAsync(validPairs);
    }

    public static String mapToMlKitLanguage(@Nullable String code) {
        if (code == null || code.trim().isEmpty()) {
            return TranslateLanguage.CHINESE;
        }
        Language lang = Language.from(code);
        if (lang.isMlKitSupported()) {
            return lang.getMlKitCode();
        }
        String resolved = TranslateLanguage.fromLanguageTag(code.trim());
        return resolved != null ? resolved : TranslateLanguage.CHINESE;
    }

    private synchronized Translator getOrCreateTranslator(String sourceLang, String targetLang) {
        String cacheKey = sourceLang + "->" + targetLang;
        Translator translator = translatorCache.get(cacheKey);
        if (translator == null) {
            ensureMlKitInitialized();
            TranslatorOptions options = new TranslatorOptions.Builder()
                    .setSourceLanguage(sourceLang)
                    .setTargetLanguage(targetLang)
                    .build();
            translator = Translation.getClient(options);
            translatorCache.put(cacheKey, translator);
        }
        return translator;
    }

    private String getTargetLanguageFromSettings(@Nullable SettingContext settingCtx) {
        SettingManager settings = AppServices.getSettingManager();
        if (settings == null) {
            return TranslateLanguage.CHINESE;
        }
        String lang = settings.get(SettingKey.TRANS_TARGET_LANG, String.class, settingCtx);
        return mapToMlKitLanguage(lang);
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        List<String> languages = new ArrayList<>(TranslateLanguage.getAllLanguages());
        Collections.sort(languages);
        postSuccess(callback, languages);
    }

    @Override
    public void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {
        long startTime = System.currentTimeMillis();
        SettingManager settings = AppServices.getSettingManager();
        String targetStr = (settings != null) ? settings.get(SettingKey.TRANS_TARGET_LANG, String.class, settingCtx, "zh-CN") : "zh-CN";
        String targetLang = mapToMlKitLanguage(targetStr);
        String sourceLang = TranslateLanguage.ENGLISH;

        if (!isLanguagePairDownloaded(sourceLang, targetLang)) {
            long latency = System.currentTimeMillis() - startTime;
            postSuccess(callback, new TestResult(false, latency, resolveStr(R.string.mlkit_test_missing)));
            return;
        }

        long latency = System.currentTimeMillis() - startTime;
        postSuccess(callback, new TestResult(true, latency, resolveStr(R.string.mlkit_test_ready)));
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          @Nullable Language sourceLang,
                          @NonNull Language targetLang,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        if (sourceText == null || sourceText.trim().isEmpty()) {
            postSuccess(callback, "");
            return;
        }

        String sCode = (sourceLang != null && sourceLang.isMlKitSupported()) ? sourceLang.getMlKitCode() : TranslateLanguage.ENGLISH;
        String tCode = targetLang.isMlKitSupported() ? targetLang.getMlKitCode() : TranslateLanguage.CHINESE;

        if (sCode.equalsIgnoreCase(tCode)) {
            postSuccess(callback, sourceText);
            return;
        }

        if (!isLanguagePairDownloaded(sCode, tCode)) {
            UiText sName = (sourceLang != null && sourceLang != Language.AUTO && sourceLang != Language.UNKNOWN)
                    ? sourceLang.getDisplayNameText()
                    : TranslationUtils.getLanguageDisplayNameText(sCode);
            UiText tName = targetLang.getDisplayNameText();
            boolean sourceMissing = !isLanguageDownloaded(sCode);
            boolean targetMissing = !isLanguageDownloaded(tCode);

            UiText missingNamesUi;
            if (sourceMissing && targetMissing) {
                missingNamesUi = UiText.res(R.string.mlkit_lang_pair_and, sName, tName);
            } else if (sourceMissing) {
                missingNamesUi = UiText.res(R.string.mlkit_lang_single, sName);
            } else {
                missingNamesUi = UiText.res(R.string.mlkit_lang_single, tName);
            }
            String missingNames = missingNamesUi.resolveOrNullContext(AppServices.getAppContext());
            String errorMessage = resolveStr(R.string.mlkit_err_missing_model, missingNames);
            postError(callback, errorMessage, new MissingLanguageModelException(errorMessage));

            Activity currentActivity = GlobalProgressVisualHost.getInstance().getCurrentActivity();
            if (currentActivity != null && !currentActivity.isFinishing()) {
                currentActivity.runOnUiThread(() -> showMissingModelDialog(currentActivity, missingNames));
            }
            return;
        }

        SimpleStyleCodec.WholeStyleExtraction extraction = SimpleStyleCodec.extractWholeParagraphStyles(sourceText);
        String pureText = SimpleStyleCodec.stripAllStyleTags(extraction.strippedText);

        Translator translator = getOrCreateTranslator(sCode, tCode);
        translateMultilineText(pureText, (line, lineCallback) -> {
            translator.translate(line)
                    .addOnSuccessListener(result -> postSuccess(lineCallback, result))
                    .addOnFailureListener(e -> postError(lineCallback, resolveStr(R.string.mlkit_err_translate, e.getMessage()), e));
        }, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                if (callback != null) {
                    callback.onSuccess(SimpleStyleCodec.wrapWholeStyles(result, extraction.wholeStyleMask));
                }
            }

            @Override
            public void onError(String error, Throwable throwable) {
                if (callback != null) {
                    callback.onError(error, throwable);
                }
            }
        });
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        SettingManager settings = AppServices.getSettingManager();
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(settings, settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(settings, settingCtx);
        translate(settingCtx, source, target, sourceText, contextText, systemPrompt, callback);
    }

    public interface SingleLineTranslator {
        void translate(String line, TranslationCallback<String> callback);
    }

    /**
     * 解决 Google ML Kit 端侧 NMT 模型无法处理多行换行符的问题：
     * ML Kit 遇到换行符会截断或剔除换行符，导致仅翻译第一段或将所有段落挤在单行。
     * 此方法将多行/多段落文本切分后逐行翻译，并保持原始换行空行结构重新组装。
     */
    public static void translateMultilineText(String sourceText, SingleLineTranslator lineTranslator, TranslationCallback<String> callback) {
        if (sourceText == null || sourceText.isEmpty()) {
            if (callback != null) callback.onSuccess("");
            return;
        }
        if (!sourceText.contains("\n") && !sourceText.contains("\r")) {
            lineTranslator.translate(sourceText, callback);
            return;
        }

        String normalized = sourceText.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = normalized.split("\n", -1);
        final String[] translatedLines = new String[lines.length];
        final java.util.concurrent.atomic.AtomicInteger pendingCount = new java.util.concurrent.atomic.AtomicInteger(lines.length);

        for (int i = 0; i < lines.length; i++) {
            final int index = i;
            String line = lines[i];
            if (line == null || line.trim().isEmpty()) {
                translatedLines[index] = (line != null) ? line : "";
                if (pendingCount.decrementAndGet() == 0) {
                    if (callback != null) callback.onSuccess(String.join("\n", translatedLines));
                }
            } else {
                lineTranslator.translate(line, new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        translatedLines[index] = result;
                        if (pendingCount.decrementAndGet() == 0) {
                            if (callback != null) callback.onSuccess(String.join("\n", translatedLines));
                        }
                    }

                    @Override
                    public void onError(String userFriendlyMessage, Throwable error) {
                        translatedLines[index] = line;
                        if (pendingCount.decrementAndGet() == 0) {
                            if (callback != null) callback.onSuccess(String.join("\n", translatedLines));
                        }
                    }
                });
            }
        }
    }

    private static volatile AlertDialog sMissingModelDialog = null;
    private static volatile long sLastDialogShowTime = 0;
    private static volatile long sUserSuppressedUntilTime = 0;

    public static synchronized void showMissingModelDialog(@NonNull Activity activity, @NonNull String missingNames) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (sMissingModelDialog != null && sMissingModelDialog.isShowing()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < sUserSuppressedUntilTime) {
            return;
        }
        if (now - sLastDialogShowTime < 3000) {
            return;
        }
        sLastDialogShowTime = now;

        try {
            sMissingModelDialog = new ZReaderConfirmDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.mlkit_dialog_missing_title))
                    .setMessage(activity.getString(R.string.mlkit_dialog_missing_msg, missingNames))
                    .setDangerous(false)
                    .setPositiveButton(activity.getString(R.string.mlkit_dialog_btn_goto_settings), dialog -> {
                        sMissingModelDialog = null;
                        sUserSuppressedUntilTime = 0;
                        Intent intent = new Intent(activity, SettingsActivity.class);
                        intent.putExtra(SettingsActivity.EXTRA_TARGET_PAGE, "AI_CONFIG");
                        activity.startActivity(intent);
                    })
                    .setNegativeButton(activity.getString(R.string.mlkit_dialog_btn_later), v -> {
                        if (sMissingModelDialog != null) {
                            sMissingModelDialog.dismiss();
                        }
                        sMissingModelDialog = null;
                        // 用户明确点击稍后再说，抑制 60 秒内因连续段落翻译再次弹窗
                        sUserSuppressedUntilTime = System.currentTimeMillis() + 60000;
                    })
                    .setOnDismissListener(dialog -> {
                        sMissingModelDialog = null;
                        // 用户外部点击或返回键取消，同样抑制 30 秒
                        if (sUserSuppressedUntilTime < System.currentTimeMillis()) {
                            sUserSuppressedUntilTime = System.currentTimeMillis() + 30000;
                        }
                    })
                    .create();
            sMissingModelDialog.show();
        } catch (Throwable ignored) {}
    }

    public static void showMissingModelDialog(@NonNull Activity activity, @NonNull String sourceLang, @NonNull String targetLang) {
        String sName = TranslationUtils.getLanguageDisplayName(activity, sourceLang);
        String tName = TranslationUtils.getLanguageDisplayName(activity, targetLang);
        String missingNames = activity.getString(R.string.mlkit_lang_pair_and, sName, tName);
        showMissingModelDialog(activity, missingNames);
    }

    /**
     * 离线语言包未下载异常，供错误提示组件与日志模块精确识别。
     */
    public static final class MissingLanguageModelException extends IllegalStateException {
        public MissingLanguageModelException(@NonNull String message) {
            super(message);
        }
    }

    private static String resolveStr(@androidx.annotation.StringRes int resId, Object... args) {
        return UiText.res(resId, args).resolveOrNullContext(AppServices.getAppContext());
    }

    private <T> void postSuccess(TranslationCallback<T> callback, T result) {
        if (callback == null) return;
        if (mainHandler == null) {
            callback.onSuccess(result);
        } else {
            mainHandler.post(() -> callback.onSuccess(result));
        }
    }

    private <T> void postError(TranslationCallback<T> callback, String msg, Throwable error) {
        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                UiText.res(R.string.error_src_mlkit_translation), UiText.raw(msg), error);
        if (callback == null) return;
        if (mainHandler == null) {
            callback.onError(msg, error);
        } else {
            mainHandler.post(() -> callback.onError(msg, error));
        }
    }
}
