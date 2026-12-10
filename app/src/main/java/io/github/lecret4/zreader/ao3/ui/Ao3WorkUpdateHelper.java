package io.github.lecret4.zreader.ao3.ui;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.ao3.model.Ao3WorkUpdateReport;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.FileRandomAccessSource;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AO3 作品更新检查与执行统筹助手 (Ao3WorkUpdateHelper)
 * 统一服务于「书架长按菜单」和「阅读器末尾 Ao3AfterwordNode」两个入口：
 * 1. 异步读取本地 HTML 统计基准并向 AO3 发起轻量单页检查；
 * 2. 展示结构化更新摘要弹窗（章节进度、字数增量、更新日期、新章预览、外部文件迁移提醒）；
 * 3. 执行最新完整 HTML 下载：应用 works/ 内作品原地原子覆盖，外部 SAF/导入文件另存至 works/ 并迁移绑定；
 * 4. 重算并保底收敛阅读进度（停留于原位置/原终章末尾，不覆盖已有翻译缓存）。
 */
public final class Ao3WorkUpdateHelper {

    public static final class LocalContextSnapshot {
        @NonNull public final Ao3WorkUpdateReport.LocalSnapshot localSnapshot;
        @Nullable public final File localFile;
        public final boolean isManagedInWorksDir;
        public final boolean preserveCustomTitle;
        @Nullable public final String customDisplayTitle;

        LocalContextSnapshot(@NonNull Ao3WorkUpdateReport.LocalSnapshot localSnapshot,
                             @Nullable File localFile,
                             boolean isManagedInWorksDir,
                             boolean preserveCustomTitle,
                             @Nullable String customDisplayTitle) {
            this.localSnapshot = localSnapshot;
            this.localFile = localFile;
            this.isManagedInWorksDir = isManagedInWorksDir;
            this.preserveCustomTitle = preserveCustomTitle;
            this.customDisplayTitle = customDisplayTitle;
        }
    }

    public static final class CheckOutcome {
        @NonNull public final LocalContextSnapshot localContext;
        @NonNull public final Ao3WorkUpdateReport report;

        CheckOutcome(@NonNull LocalContextSnapshot localContext,
                     @NonNull Ao3WorkUpdateReport report) {
            this.localContext = localContext;
            this.report = report;
        }
    }

    public static final class ApplyResult {
        @NonNull public final String oldUri;
        @NonNull public final String newUri;
        @NonNull public final File downloadedFile;
        @NonNull public final Ao3Utils.Ao3WorkMetadata newMetadata;
        @Nullable public final ReadingProgress recalculatedProgress;
        public final int newChapterCount;
        public final boolean uriMigrated;

        ApplyResult(@NonNull String oldUri,
                    @NonNull String newUri,
                    @NonNull File downloadedFile,
                    @NonNull Ao3Utils.Ao3WorkMetadata newMetadata,
                    @Nullable ReadingProgress recalculatedProgress,
                    int newChapterCount,
                    boolean uriMigrated) {
            this.oldUri = oldUri;
            this.newUri = newUri;
            this.downloadedFile = downloadedFile;
            this.newMetadata = newMetadata;
            this.recalculatedProgress = recalculatedProgress;
            this.newChapterCount = newChapterCount;
            this.uriMigrated = uriMigrated;
        }
    }

    public interface CheckCallback {
        void onResult(@NonNull CheckOutcome outcome);
        void onError(@NonNull String message);
    }

    public interface ApplyCallback {
        void onSuccess(@NonNull ApplyResult result);
        void onError(@NonNull String message);
    }

    private static final ExecutorService WORKER = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "Ao3WorkUpdateHelper");
        t.setDaemon(true);
        return t;
    });

    private Ao3WorkUpdateHelper() {
    }

    /**
     * 书架入口：一键执行「检查更新 -> 无更新轻提示 / 有更新弹窗确认 -> 原子下载并刷新书架」
     */
    public static void checkAndUpdateFromShelf(@NonNull Context context,
                                               @Nullable Shelf shelf,
                                               @NonNull ShelfBook book,
                                               @Nullable Runnable onUpdated) {
        String bookUri = book.getUri();
        String workId = resolveWorkIdSync(context, book, bookUri);
        if (workId == null || workId.isEmpty()) {
            Toast.makeText(context, R.string.ao3_update_no_work_id_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission runningGlobal = (pvm != null) ? pvm.getActiveGlobalMission() : null;
        if (runningGlobal != null && runningGlobal.isRunning()) {
            Toast.makeText(context, R.string.common_busy_task_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        String displayTitle = book.getDisplayTitle();
        ProgressVisualMission mission = (pvm != null)
                ? pvm.startGlobal(UiText.res(R.string.ao3_update_check_global_title, displayTitle))
                : null;
        if (mission != null) {
            mission.onRetry(() -> checkAndUpdateFromShelf(context, shelf, book, onUpdated));
        }

        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        checkWorkUpdate(context, workId, bookUri, book, null, mission, new CheckCallback() {
            @Override
            public void onResult(@NonNull CheckOutcome outcome) {
                if (!isContextAlive(context)) {
                    if (mission != null) {
                        mission.end(UiText.res(R.string.ao3_update_check_done), UiText.res(R.string.common_done));
                    }
                    return;
                }
                Ao3WorkUpdateReport report = outcome.report;
                if (!report.hasUpdate()) {
                    if (mission != null) {
                        mission.end(UiText.res(R.string.ao3_update_already_latest), UiText.res(R.string.common_done));
                    }
                    String chapInfo = report.getRemote().getChaptersProgress();
                    Toast.makeText(context,
                            context.getString(R.string.ao3_update_toast_latest, displayTitle, chapInfo),
                            Toast.LENGTH_SHORT).show();
                    return;
                }

                if (mission != null) {
                    mission.end(UiText.res(R.string.ao3_update_found_title), UiText.res(R.string.common_pending_confirm));
                }
                showUpdateConfirmDialog(
                        context,
                        ThemeScope.app(),
                        displayTitle,
                        outcome,
                        () -> applyWorkUpdate(context, workId, bookUri, book, outcome, new ApplyCallback() {
                            @Override
                            public void onSuccess(@NonNull ApplyResult result) {
                                if (!isContextAlive(context)) return;
                                String chap = !result.newMetadata.chapters.isEmpty()
                                        ? result.newMetadata.chapters
                                        : context.getString(R.string.ao3_update_new_chapters_unit, result.newChapterCount);
                                Toast.makeText(context,
                                        context.getString(R.string.ao3_update_toast_updated, displayTitle, chap),
                                        Toast.LENGTH_SHORT).show();
                                if (onUpdated != null) {
                                    onUpdated.run();
                                }
                            }

                            @Override
                            public void onError(@NonNull String message) {
                                if (!isContextAlive(context)) return;
                                Toast.makeText(context,
                                        context.getString(R.string.reader_toast_update_failed, message),
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                );
            }

            @Override
            public void onError(@NonNull String message) {
                if (mission != null) {
                    mission.error(UiText.res(R.string.ao3_update_check_failed_title), UiText.raw(message));
                }
                if (isContextAlive(context)) {
                    Toast.makeText(context,
                            context.getString(R.string.reader_toast_check_update_failed, message),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    /**
     * 执行纯检查更新流程（可复用与阅读器内 Ao3AfterwordNode）
     */
    public static void checkWorkUpdate(@NonNull Context context,
                                       @NonNull String workId,
                                       @Nullable String bookUri,
                                       @Nullable IBookItem bookItem,
                                       @Nullable Ao3WorkModel openWorkModel,
                                       @Nullable ProgressVisualMission mission,
                                       @NonNull CheckCallback callback) {
        final Context appCtx = context.getApplicationContext();
        final String cleanWorkId = workId.trim();
        WORKER.execute(() -> {
            try {
                LocalContextSnapshot localCtx = buildLocalContextSnapshot(appCtx, cleanWorkId, bookUri, bookItem, openWorkModel);
                Ao3DataManager.getInstance(appCtx).checkWorkUpdate(cleanWorkId, mission, new Ao3ApiService.Callback<Ao3WorkRemoteSnapshot>() {
                    @Override
                    public void onSuccess(Ao3WorkRemoteSnapshot remote) {
                        if (remote == null) {
                            postToMain(() -> callback.onError(appCtx.getString(R.string.ao3_update_err_no_remote)));
                            return;
                        }
                        Ao3WorkUpdateReport report = Ao3WorkUpdateReport.compare(localCtx.localSnapshot, remote);
                        CheckOutcome outcome = new CheckOutcome(localCtx, report);
                        postToMain(() -> callback.onResult(outcome));
                    }

                    @Override
                    public void onError(Throwable error) {
                        String msg = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                                ? error.getMessage().trim()
                                : appCtx.getString(R.string.common_network_error_retry);
                        postToMain(() -> callback.onError(msg));
                    }
                });
            } catch (Exception e) {
                String msg = e.getMessage() != null
                        ? e.getMessage()
                        : appCtx.getString(R.string.ao3_update_err_read_local);
                postToMain(() -> callback.onError(msg));
            }
        });
    }

    /**
     * 展示作品更新摘要与确认对话框（主题跟随 ThemeScope）
     */
    @Nullable
    public static AlertDialog showUpdateConfirmDialog(@NonNull Context context,
                                                      @Nullable ThemeScope themeScope,
                                                      @NonNull String displayTitle,
                                                      @NonNull CheckOutcome outcome,
                                                      @NonNull Runnable onConfirmUpdate) {
        if (!isContextAlive(context)) {
            return null;
        }
        Ao3WorkUpdateReport report = outcome.report;
        Ao3WorkUpdateReport.LocalSnapshot local = report.getLocal();
        Ao3WorkRemoteSnapshot remote = report.getRemote();

        ThemePalette palette = (themeScope != null)
                ? ThemeManager.getInstance(context).resolvePalette(themeScope)
                : ThemeManager.getInstance(context).resolveAppPalette();
        float density = context.getResources().getDisplayMetrics().density;

        View view = LayoutInflater.from(context).inflate(R.layout.dialog_ao3_work_update, null);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(palette.cardBg);
        cardBg.setCornerRadius(16 * density);
        cardBg.setStroke((int) Math.max(1f, density), palette.divider);
        view.setBackground(cardBg);

        TextView tvTitle = view.findViewById(R.id.tv_ao3_update_title);
        TextView tvBadge = view.findViewById(R.id.tv_ao3_update_badge);
        TextView tvWorkName = view.findViewById(R.id.tv_ao3_update_work_name);
        LinearLayout statsCard = view.findViewById(R.id.ll_ao3_update_stats_card);
        TextView tvChaptersLabel = view.findViewById(R.id.tv_ao3_update_chapters_label);
        TextView tvChaptersValue = view.findViewById(R.id.tv_ao3_update_chapters_value);
        TextView tvWordsLabel = view.findViewById(R.id.tv_ao3_update_words_label);
        TextView tvWordsValue = view.findViewById(R.id.tv_ao3_update_words_value);
        View rowDate = view.findViewById(R.id.row_ao3_update_date);
        TextView tvDateLabel = view.findViewById(R.id.tv_ao3_update_date_label);
        TextView tvDateValue = view.findViewById(R.id.tv_ao3_update_date_value);
        LinearLayout previewSection = view.findViewById(R.id.ll_ao3_update_chapters_preview);
        TextView tvPreviewHeader = view.findViewById(R.id.tv_ao3_update_preview_header);
        LinearLayout previewList = view.findViewById(R.id.ll_ao3_update_preview_list);
        TextView tvNotice = view.findViewById(R.id.tv_ao3_update_notice);
        MaterialButton btnLater = view.findViewById(R.id.btn_ao3_update_later);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_ao3_update_confirm);

        // 顶部结论标题
        String heading;
        if (report.getAddedChaptersCount() > 0) {
            heading = context.getString(R.string.ao3_update_heading_new_chapters, report.getAddedChaptersCount());
        } else if (report.getChapterCountDelta() < 0) {
            heading = context.getString(R.string.ao3_update_heading_chapters_changed);
        } else if (report.isNewlyCompleted()) {
            heading = context.getString(R.string.ao3_update_heading_completed);
        } else {
            heading = context.getString(R.string.ao3_update_heading_content_updated);
        }
        tvTitle.setText(heading);
        tvTitle.setTextColor(palette.primaryText);

        if (report.isNewlyCompleted()) {
            tvBadge.setVisibility(View.VISIBLE);
            tvBadge.setText(R.string.ao3_update_badge_completed);
            tvBadge.setTextColor(palette.accent);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(ColorUtils.setAlphaComponent(palette.accent, 28));
            badgeBg.setCornerRadius(999f * density);
            tvBadge.setBackground(badgeBg);
        } else if (!local.completed && !remote.isCompleted() && report.getAddedChaptersCount() > 0) {
            tvBadge.setVisibility(View.VISIBLE);
            tvBadge.setText(R.string.ao3_update_badge_ongoing);
            tvBadge.setTextColor(palette.textSecondary);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(palette.surfaceBg);
            badgeBg.setCornerRadius(999f * density);
            tvBadge.setBackground(badgeBg);
        } else {
            tvBadge.setVisibility(View.GONE);
        }

        tvWorkName.setText(context.getString(R.string.ao3_update_book_title_format, displayTitle));
        tvWorkName.setTextColor(palette.textSecondary);

        // 核心对比卡片
        GradientDrawable statsBg = new GradientDrawable();
        statsBg.setColor(palette.surfaceBg);
        statsBg.setCornerRadius(10 * density);
        statsCard.setBackground(statsBg);

        tvChaptersLabel.setTextColor(palette.textSecondary);
        String localChapText = !local.chaptersProgress.isEmpty()
                ? local.chaptersProgress
                : (local.publishedChapters > 0 ? String.valueOf(local.publishedChapters) : "?");
        String remoteChapText = remote.getChaptersProgress()
                + (remote.isCompleted() ? context.getString(R.string.ao3_update_remote_completed_suffix) : "");
        tvChaptersValue.setText(localChapText + "  →  " + remoteChapText);
        tvChaptersValue.setTextColor(palette.accent);

        tvWordsLabel.setTextColor(palette.textSecondary);
        tvWordsValue.setTextColor(palette.primaryText);
        String remoteWordsText = remote.getWordsCount() >= 0L
                ? context.getString(R.string.ao3_update_words_count_format, Ao3WorkItem.formatCount(remote.getWordsCount()))
                : context.getString(R.string.common_unknown);
        if (local.wordsCount >= 0L) {
            String localWordsText = context.getString(
                    R.string.ao3_update_words_count_format, Ao3WorkItem.formatCount(local.wordsCount));
            String deltaText = "";
            if (remote.getWordsCount() >= 0L && report.getWordsDelta() != 0L) {
                long delta = report.getWordsDelta();
                deltaText = " (" + (delta > 0 ? "+" : "-") + Ao3WorkItem.formatCount(Math.abs(delta)) + ")";
            }
            tvWordsValue.setText(localWordsText + "  →  " + remoteWordsText + deltaText);
        } else {
            tvWordsValue.setText(context.getString(R.string.ao3_update_words_unrecorded) + "  →  " + remoteWordsText);
        }

        String localDate = local.updatedDate;
        String remoteDate = remote.getEffectiveUpdatedDate();
        if (!localDate.isEmpty() || !remoteDate.isEmpty()) {
            rowDate.setVisibility(View.VISIBLE);
            tvDateLabel.setTextColor(palette.textSecondary);
            tvDateValue.setTextColor(palette.primaryText);
            String unknown = context.getString(R.string.common_unknown);
            String left = !localDate.isEmpty() ? localDate : unknown;
            String right = !remoteDate.isEmpty() ? remoteDate : unknown;
            tvDateValue.setText(left.equals(right) ? right : (left + "  →  " + right));
        } else {
            rowDate.setVisibility(View.GONE);
        }

        // 新增章节预览
        List<Ao3ChapterEntry> newChapters = report.getNewChapters();
        if (report.getAddedChaptersCount() > 0 && !newChapters.isEmpty()) {
            previewSection.setVisibility(View.VISIBLE);
            tvPreviewHeader.setTextColor(palette.primaryText);
            previewList.removeAllViews();
            int maxShow = Math.min(5, newChapters.size());
            for (int i = 0; i < maxShow; i++) {
                Ao3ChapterEntry entry = newChapters.get(i);
                TextView lineTv = new TextView(context);
                lineTv.setTextSize(12f);
                lineTv.setTextColor(palette.textSecondary);
                lineTv.setEllipsize(TextUtils.TruncateAt.END);
                lineTv.setSingleLine(true);
                if (i > 0) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = (int) (3 * density);
                    lineTv.setLayoutParams(lp);
                }
                String chTitle = entry.getTitle();
                String prefix = context.getString(R.string.ao3_update_chapter_index_format, entry.getChapterIndex());
                lineTv.setText(chTitle.toLowerCase(Locale.ROOT).startsWith("chapter ")
                        ? ("• " + chTitle)
                        : ("• " + prefix + "：" + chTitle));
                previewList.addView(lineTv);
            }
            if (newChapters.size() > maxShow) {
                TextView moreTv = new TextView(context);
                moreTv.setTextSize(11.5f);
                moreTv.setTextColor(palette.textMuted);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = (int) (4 * density);
                moreTv.setLayoutParams(lp);
                moreTv.setText(context.getString(R.string.ao3_update_chapters_more_format, newChapters.size()));
                previewList.addView(moreTv);
            }
        } else {
            previewSection.setVisibility(View.GONE);
        }

        // 附加提醒
        StringBuilder noticeBuilder = new StringBuilder();
        if (!outcome.localContext.isManagedInWorksDir) {
            noticeBuilder.append(context.getString(R.string.ao3_update_notice_external_import));
        }
        if (report.isWarningChanged()) {
            if (noticeBuilder.length() > 0) noticeBuilder.append("\n");
            noticeBuilder.append(context.getString(R.string.ao3_update_notice_warning_changed));
        }
        if (report.isTitleChanged()) {
            if (noticeBuilder.length() > 0) noticeBuilder.append("\n");
            noticeBuilder.append(context.getString(R.string.ao3_update_notice_title_changed, remote.getTitle()));
        }
        if (noticeBuilder.length() > 0) {
            tvNotice.setVisibility(View.VISIBLE);
            tvNotice.setText(noticeBuilder.toString());
            tvNotice.setTextColor(palette.textMuted);
        } else {
            tvNotice.setVisibility(View.GONE);
        }

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(view)
                .create();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            ThemeBinder.applyDialogSystemBars(window, palette.navBarBg);
            io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(context, window);
        }

        btnLater.setTextColor(palette.textSecondary);
        btnLater.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setTextColor(palette.accent);
        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            onConfirmUpdate.run();
        });

        dialog.show();
        return dialog;
    }

    /**
     * 执行完整 work.html 强制重下、文件落盘与书架/足迹/阅读进度刷新
     */
    public static void applyWorkUpdate(@NonNull Context context,
                                       @NonNull String workId,
                                       @Nullable String currentBookUri,
                                       @Nullable IBookItem bookItem,
                                       @NonNull CheckOutcome outcome,
                                       @NonNull ApplyCallback callback) {
        final Context appCtx = context.getApplicationContext();
        final String safeWorkId = workId.trim();
        final LocalContextSnapshot localCtx = outcome.localContext;
        final Ao3WorkRemoteSnapshot remote = outcome.report.getRemote();

        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission runningGlobal = (pvm != null) ? pvm.getActiveGlobalMission() : null;
        if (runningGlobal != null && runningGlobal.isRunning()) {
            callback.onError(appCtx.getString(R.string.ao3_update_err_other_task_running));
            return;
        }

        String displayTitle = !remote.getTitle().isEmpty()
                ? remote.getTitle()
                : (bookItem != null ? bookItem.getDisplayTitle() : appCtx.getString(R.string.common_work_fallback));
        ProgressVisualMission mission = (pvm != null)
                ? pvm.startGlobal(UiText.res(R.string.ao3_update_global_title, displayTitle))
                : null;
        if (mission != null) {
            mission.onRetry(() -> applyWorkUpdate(context, workId, currentBookUri, bookItem, outcome, callback));
        }

        // 若位于应用 works/ 目录则原地覆写；若是外部导入文件/SAF URI，则另存到 works/ 并保留自定义名称
        final File overwriteTarget = localCtx.isManagedInWorksDir ? localCtx.localFile : null;
        String preferredSaveTitle = (localCtx.preserveCustomTitle && localCtx.customDisplayTitle != null && !localCtx.customDisplayTitle.isEmpty())
                ? localCtx.customDisplayTitle
                : remote.getTitle();
        Ao3WorkItem downloadItem = remote.toAo3WorkItem(preferredSaveTitle);

        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        String officialDownloadUrl = remote.getDownloadHtmlUrl();
        Ao3DataManager.getInstance(appCtx).downloadWorkUpdate(downloadItem, overwriteTarget, officialDownloadUrl, mission, new Ao3ApiService.Callback<File>() {
            @Override
            public void onSuccess(File downloadedFile) {
                if (downloadedFile == null || !downloadedFile.exists() || downloadedFile.length() == 0) {
                    String err = appCtx.getString(R.string.ao3_update_err_write_failed);
                    if (mission != null) {
                        mission.error(UiText.res(R.string.ao3_update_failed_title), UiText.raw(err));
                    }
                    postToMain(() -> callback.onError(err));
                    return;
                }

                WORKER.execute(() -> {
                    try {
                        String oldUri = (currentBookUri != null && !currentBookUri.trim().isEmpty())
                                ? currentBookUri.trim()
                                : (bookItem != null ? bookItem.getUri() : downloadedFile.getAbsolutePath());

                        // 清理旧缓存，重新提取最新元数据
                        Ao3Utils.invalidateCache(oldUri);
                        Ao3Utils.invalidateCacheForFile(localCtx.localFile);
                        Ao3Utils.invalidateCacheForFile(downloadedFile);
                        Ao3Utils.Ao3WorkMetadata newMeta = Ao3Utils.extractMetadata(downloadedFile);

                        // 原地更新保持原 URI 不变；外部文件另存到 works/ 后迁移为新本地绝对路径
                        boolean uriMigrated = !localCtx.isManagedInWorksDir;
                        String newUri = uriMigrated ? downloadedFile.getAbsolutePath() : oldUri;
                        String newFileName = downloadedFile.getName();

                        // 解析新版模型并重算进度
                        Document newDoc = new Document(new FileRandomAccessSource(downloadedFile), newFileName);
                        Ao3WorkModel newModel = Ao3WorkModel.fromDocument(newDoc);
                        int newChapterCount = (newModel != null && newModel.getChapterCount() > 0)
                                ? newModel.getChapterCount()
                                : Math.max(1, remote.getPublishedChapters());

                        ReadingProgressManager rpm = ReadingProgressManager.getInstance(appCtx);
                        ReadingProgress oldProgress = rpm.getProgress(oldUri);
                        if (oldProgress == null && bookItem != null) {
                            oldProgress = bookItem.getReadingProgress();
                        }

                        int oldChapterCount = localCtx.localSnapshot.actualHtmlChapterCount > 0
                                ? localCtx.localSnapshot.actualHtmlChapterCount
                                : localCtx.localSnapshot.publishedChapters;
                        ReadingProgress recalculated = recalculateProgress(
                                newModel,
                                newDoc.getSourceLength(),
                                newUri,
                                oldProgress,
                                oldChapterCount
                        );

                        ShelfManager sm = ShelfManager.getInstance(appCtx);
                        boolean updatedShelf = sm.applyAo3BookUpdate(
                                oldUri,
                                safeWorkId,
                                newUri,
                                newFileName,
                                newMeta,
                                recalculated,
                                localCtx.preserveCustomTitle
                        );

                        if (!updatedShelf) {
                            // 未入架书籍（仅在阅读器/足迹中存在）：独立同步进度、单书配置、章节缓存与足迹
                            if (recalculated != null) {
                                if (!oldUri.equals(newUri)) {
                                    rpm.removeProgress(oldUri);
                                }
                                rpm.saveProgress(recalculated);
                            }
                            IStorageService storage = StorageManager.getInstance(appCtx);
                            if (!oldUri.equals(newUri)) {
                                storage.migrateBookSettings(oldUri, newUri);
                                storage.clearChapterCacheForFileSync(oldUri);
                            } else {
                                storage.clearChapterCacheForFileSync(newUri);
                            }
                            FootprintManager.getInstance(appCtx).refreshAo3BookAfterUpdate(
                                    oldUri,
                                    newUri,
                                    newFileName,
                                    newMeta,
                                    recalculated,
                                    newChapterCount,
                                    localCtx.preserveCustomTitle
                            );
                            if (!oldUri.equals(newUri) && oldUri.startsWith("content://")
                                    && !sm.isBookInAnyShelf(oldUri)
                                    && FootprintManager.getInstance(appCtx).findFootprint(oldUri) == null) {
                                storage.releasePersistableUriPermission(oldUri);
                            }
                        }

                        ApplyResult result = new ApplyResult(
                                oldUri,
                                newUri,
                                downloadedFile,
                                newMeta,
                                recalculated,
                                newChapterCount,
                                uriMigrated
                        );
                        if (mission != null) {
                            mission.end(UiText.res(R.string.ao3_update_end_title), UiText.res(R.string.common_done));
                        }
                        postToMain(() -> callback.onSuccess(result));
                    } catch (Exception e) {
                        String msg = e.getMessage() != null
                                ? e.getMessage()
                                : appCtx.getString(R.string.ao3_update_err_apply_exception);
                        if (mission != null) {
                            mission.error(UiText.res(R.string.ao3_update_failed_title), UiText.raw(msg));
                        }
                        postToMain(() -> callback.onError(msg));
                    }
                });
            }

            @Override
            public void onError(Throwable error) {
                String msg = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                        ? error.getMessage().trim()
                        : appCtx.getString(R.string.common_network_error_retry);
                if (mission != null) {
                    mission.error(UiText.res(R.string.ao3_update_failed_title), UiText.raw(msg));
                }
                postToMain(() -> callback.onError(msg));
            }
        });
    }

    /**
     * 更新后按新文档模型重算阅读进度：
     * 1. 保持用户停留在原章节原位置（若原终章的 Ao3AfterwordNode 移至新终章，则温和收敛到该章末尾节点）；
     * 2. 新增章节后自动重算进度百分比，避免旧终章 100% 误导为已读完新章。
     */
    @Nullable
    public static ReadingProgress recalculateProgress(@Nullable Ao3WorkModel newModel,
                                                      long newTotalLength,
                                                      @NonNull String newUri,
                                                      @Nullable ReadingProgress oldProgress,
                                                      int oldChapterCount) {
        if (oldProgress == null) {
            return null;
        }
        if (oldProgress.getProgressPercent() == 0
                && oldProgress.getChapterIndex() == 0
                && oldProgress.getNodeIndex() == 0
                && oldProgress.getOffsetY() == 0) {
            return new ReadingProgress(newUri, 0, 0, 0, 0, Math.max(0L, newTotalLength), System.currentTimeMillis());
        }

        int newChapterCount = (newModel != null && newModel.getChapterCount() > 0) ? newModel.getChapterCount() : 1;
        int chIdx = Math.max(0, Math.min(oldProgress.getChapterIndex(), newChapterCount - 1));
        int nodeIdx = Math.max(0, oldProgress.getNodeIndex());
        int offsetY = oldProgress.getOffsetY();

        if (newModel != null) {
            int nodeCount = newModel.getNodeCount(chIdx);
            if (nodeCount > 0 && nodeIdx >= nodeCount) {
                nodeIdx = nodeCount - 1;
                offsetY = 0;
            }
            if (chIdx != oldProgress.getChapterIndex()) {
                offsetY = 0;
            }
        }

        long charOffset = 0L;
        if (newModel != null) {
            Ao3Node node = newModel.getNode(chIdx, nodeIdx);
            if (node != null) {
                charOffset = node.getStartOffset();
            } else {
                Ao3WorkModel.ChapterInfo ci = newModel.getChapterInfo(chIdx);
                if (ci != null) {
                    charOffset = ci.startOffset;
                }
            }
        }

        int newPercent;
        boolean addedChapters = oldChapterCount > 0 && newChapterCount > oldChapterCount;
        if (oldProgress.getProgressPercent() >= 100 && chIdx >= newChapterCount - 1 && !addedChapters) {
            newPercent = 100;
        } else if (newTotalLength > 0L) {
            newPercent = (int) Math.min(100, Math.max(0, (charOffset * 100L) / newTotalLength));
            if (chIdx < newChapterCount - 1 && newPercent >= 100) {
                newPercent = 99;
            }
            if (addedChapters && oldProgress.getProgressPercent() >= 100 && newPercent >= 100) {
                newPercent = 99;
            }
        } else {
            newPercent = oldProgress.getProgressPercent();
        }

        return new ReadingProgress(
                newUri,
                chIdx,
                nodeIdx,
                offsetY,
                newPercent,
                Math.max(0L, newTotalLength),
                System.currentTimeMillis()
        );
    }

    @Nullable
    public static String resolveWorkIdSync(@NonNull Context context,
                                           @Nullable IBookItem bookItem,
                                           @Nullable String bookUri) {
        if (bookItem instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) bookItem;
            if (sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
                return sb.getAo3BindInfo().getWorkId();
            }
        } else if (bookItem instanceof FootprintBook) {
            String wid = ((FootprintBook) bookItem).getAo3WorkId();
            if (wid != null && !wid.trim().isEmpty()) {
                return wid.trim();
            }
        }

        String uri = (bookUri != null && !bookUri.trim().isEmpty())
                ? bookUri.trim()
                : (bookItem != null ? bookItem.getUri() : null);
        if (uri != null && !uri.isEmpty()) {
            ShelfBook sb = ShelfManager.getInstance(context).findBook(uri);
            if (sb != null && sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
                return sb.getAo3BindInfo().getWorkId();
            }
            File localFile = ShelfBook.resolveLocalFile(uri);
            if (localFile != null && localFile.exists()) {
                String wid = Ao3Utils.extractWorkId(localFile);
                if (wid != null && !wid.trim().isEmpty()) {
                    return wid.trim();
                }
            }
            if (uri.startsWith("content://")) {
                Ao3Utils.Ao3WorkMetadata meta = Ao3Utils.extractMetadata(context, Uri.parse(uri));
                if (!meta.workId.isEmpty()) {
                    return meta.workId;
                }
            }
        }
        return null;
    }

    @NonNull
    private static LocalContextSnapshot buildLocalContextSnapshot(@NonNull Context context,
                                                                  @NonNull String workId,
                                                                  @Nullable String bookUri,
                                                                  @Nullable IBookItem bookItem,
                                                                  @Nullable Ao3WorkModel openWorkModel) {
        String effectiveUri = (bookUri != null && !bookUri.trim().isEmpty())
                ? bookUri.trim()
                : (bookItem != null && bookItem.getUri() != null ? bookItem.getUri().trim() : "");

        File localFile = !effectiveUri.isEmpty() ? ShelfBook.resolveLocalFile(effectiveUri) : null;
        boolean isManagedInWorks = localFile != null
                && localFile.exists()
                && StorageManager.getInstance(context).isFileInWorksDirectory(localFile);

        Ao3Utils.Ao3WorkMetadata fileMeta = null;
        int actualHtmlChapterCount = 0;

        if (openWorkModel != null && openWorkModel.getDocument() != null) {
            actualHtmlChapterCount = openWorkModel.getChapterCount();
            try {
                long totalLen = openWorkModel.getDocument().getSourceLength();
                long sampleLen = Math.min(196608L, totalLen);
                if (sampleLen > 0) {
                    CharSequence sample = openWorkModel.getDocument().getText(0, sampleLen);
                    if (sample != null && sample.length() > 0) {
                        fileMeta = Ao3Utils.extractMetadata(sample.toString());
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (fileMeta == null && localFile != null && localFile.exists()) {
            Ao3Utils.invalidateCacheForFile(localFile);
            fileMeta = Ao3Utils.extractMetadata(localFile);
            actualHtmlChapterCount = countChaptersInFile(localFile);
        } else if (fileMeta == null && effectiveUri.startsWith("content://")) {
            Uri uri = Uri.parse(effectiveUri);
            Ao3Utils.invalidateCache(effectiveUri);
            fileMeta = Ao3Utils.extractMetadata(context, uri);
            actualHtmlChapterCount = countChaptersInUri(context.getContentResolver(), uri);
        }

        ShelfBook shelfBook = (bookItem instanceof ShelfBook) ? (ShelfBook) bookItem : null;
        if (shelfBook == null && !effectiveUri.isEmpty()) {
            shelfBook = ShelfManager.getInstance(context).findBook(effectiveUri);
        }
        if (shelfBook == null) {
            shelfBook = ShelfManager.getInstance(context).findBookByAo3WorkId(workId);
        }

        Ao3WorkUpdateReport.LocalSnapshot localSnapshot = Ao3WorkUpdateReport.LocalSnapshot.from(
                workId, fileMeta, shelfBook, actualHtmlChapterCount);

        boolean preserveCustomTitle = false;
        String customDisplayTitle = null;
        String rawHtmlTitle = (fileMeta != null) ? fileMeta.title : "";
        if (shelfBook != null) {
            String storedTitle = shelfBook.getDisplayTitle();
            if (!rawHtmlTitle.isEmpty() && !storedTitle.isEmpty() && !storedTitle.equals(rawHtmlTitle)) {
                preserveCustomTitle = true;
                customDisplayTitle = storedTitle;
            }
        } else if (bookItem != null) {
            String storedTitle = bookItem.getDisplayTitle();
            if (!rawHtmlTitle.isEmpty() && !storedTitle.isEmpty() && !storedTitle.equals(rawHtmlTitle)) {
                preserveCustomTitle = true;
                customDisplayTitle = storedTitle;
            }
        }

        return new LocalContextSnapshot(
                localSnapshot,
                localFile,
                isManagedInWorks,
                preserveCustomTitle,
                customDisplayTitle
        );
    }

    private static int countChaptersInFile(@NonNull File file) {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            return countChaptersInStream(in);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int countChaptersInUri(@NonNull ContentResolver cr, @NonNull Uri uri) {
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) return 0;
            return countChaptersInStream(new BufferedInputStream(in));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int countChaptersInStream(@NonNull InputStream in) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int read;
        while ((read = in.read(buf)) != -1) {
            baos.write(buf, 0, read);
        }
        String html = new String(baos.toByteArray(), StandardCharsets.UTF_8);
        return Ao3WorkUpdateReport.LocalSnapshot.countHtmlChapters(html);
    }

    private static boolean isContextAlive(@Nullable Context context) {
        if (context == null) return false;
        if (context instanceof Activity) {
            Activity act = (Activity) context;
            return !act.isFinishing() && !act.isDestroyed();
        }
        return true;
    }

    private static void postToMain(@NonNull Runnable action) {
        try {
            Looper main = Looper.getMainLooper();
            if (main != null && Looper.myLooper() != main) {
                new Handler(main).post(action);
                return;
            }
        } catch (Throwable ignored) {
        }
        action.run();
    }
}
