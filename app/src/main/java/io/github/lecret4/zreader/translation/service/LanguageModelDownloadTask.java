package io.github.lecret4.zreader.translation.service;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.definition.template.LanguagePackViewTemplate;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.UUID;

/**
 * Google ML Kit 离线语言包下载任务 (LanguageModelDownloadTask)
 * 封装模型下载流程，交付给 ProgressVisualManager 全局展示下载进度。
 */
public class LanguageModelDownloadTask {

    private final String id = UUID.randomUUID().toString();
    private final String langCode;
    @Nullable
    private final String sizeText;
    private final Runnable onFinishedCallback;

    private ProgressVisualMission mission;
    private boolean isCancelled = false;

    public LanguageModelDownloadTask(@NonNull String langCode, @Nullable String sizeText, @Nullable Runnable onFinishedCallback) {
        this.langCode = langCode;
        this.sizeText = sizeText;
        this.onFinishedCallback = onFinishedCallback;
    }

    public LanguageModelDownloadTask(@NonNull String langCode, @Nullable Runnable onFinishedCallback) {
        this(langCode, null, onFinishedCallback);
    }

    @NonNull
    public String getTaskId() {
        return id;
    }

    @NonNull
    public UiText getTaskTitle() {
        return UiText.res(R.string.mlkit_download_task_title, TranslationUtils.getLanguageDisplayNameText(langCode));
    }

    public void start() {
        this.mission = AppServices.getProgressVisualManager().startGlobal(getTaskTitle());
        startDownload();
    }

    public void cancel() {
        isCancelled = true;
        if (mission != null) {
            UiText name = TranslationUtils.getLanguageDisplayNameText(langCode);
            mission.error(
                    UiText.res(R.string.mlkit_download_failed_title, name),
                    UiText.res(R.string.mlkit_download_cancelled_reason));
        }
    }

    private void startDownload() {
        UiText name = TranslationUtils.getLanguageDisplayNameText(langCode);
        mission.step(UiText.res(R.string.mlkit_download_connecting));

        if ("en".equalsIgnoreCase(langCode)) {
            // 英语为基础内置模型，无需网络下载，直接校验就绪
            mission.step(UiText.res(R.string.mlkit_download_verifying));
            GoogleMlKitTranslationService.getInstance().markLanguageDownloaded("en", true);
            boolean posted = false;
            try {
                if (Looper.getMainLooper() != null) {
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        mission.end(
                                UiText.res(R.string.mlkit_download_en_ready),
                                UiText.res(R.string.mlkit_download_en_ready_info));
                        if (onFinishedCallback != null) onFinishedCallback.run();
                    }, 350);
                    posted = true;
                }
            } catch (Throwable ignored) {}
            if (!posted) {
                mission.end(
                        UiText.res(R.string.mlkit_download_en_ready),
                        UiText.res(R.string.mlkit_download_en_ready_info));
                if (onFinishedCallback != null) onFinishedCallback.run();
            }
            return;
        }

        GoogleMlKitTranslationService.ensureMlKitInitialized();
        RemoteModelManager modelManager = RemoteModelManager.getInstance();
        DownloadConditions conditions = new DownloadConditions.Builder().build();
        TranslateRemoteModel model = new TranslateRemoteModel.Builder(langCode).build();

        modelManager.isModelDownloaded(model).addOnCompleteListener(checkTask -> {
            if (isCancelled) return;
            boolean already = checkTask.isSuccessful() && Boolean.TRUE.equals(checkTask.getResult());
            if (already) {
                GoogleMlKitTranslationService.getInstance().markLanguageDownloaded(langCode, true);
                mission.end(
                        UiText.res(R.string.mlkit_download_ready, name),
                        UiText.res(R.string.mlkit_download_already_exists));
                if (onFinishedCallback != null) onFinishedCallback.run();
                return;
            }

            String size = (sizeText != null && !sizeText.isEmpty())
                    ? sizeText
                    : LanguagePackViewTemplate.getModelSizeText(AppServices.getLocalizedAppContext(), langCode);
            mission.stepTimed(UiText.res(R.string.mlkit_download_downloading, name, size));
            modelManager.download(model, conditions).addOnSuccessListener(unused -> {
                if (isCancelled) return;
                GoogleMlKitTranslationService.getInstance().markLanguageDownloaded(langCode, true);
                mission.end(
                        UiText.res(R.string.mlkit_download_done, name),
                        UiText.res(R.string.mlkit_download_done_info));
                if (onFinishedCallback != null) onFinishedCallback.run();
            }).addOnFailureListener(e -> {
                if (isCancelled) return;
                UiText errMsgText = (e != null && e.getMessage() != null && !e.getMessage().isEmpty())
                        ? UiText.raw(e.getMessage())
                        : UiText.res(R.string.mlkit_download_err_default);
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                        UiText.res(R.string.error_src_mlkit_download, name), errMsgText, e);
                mission.error(UiText.res(R.string.mlkit_download_failed_title, name), errMsgText);
            });
        });
    }
}
