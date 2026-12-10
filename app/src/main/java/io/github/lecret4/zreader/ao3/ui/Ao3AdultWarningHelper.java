package io.github.lecret4.zreader.ao3.ui;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkDetector;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.File;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * AO3 成人内容警示判定与弹窗调度助手
 * <p>
 * 规则：
 * 1. 非 AO3 作品始终不弹出警示；
 * 2. 本次运行期间用户已点击“是的，继续”，或开启“不再警示成人内容”设置后不弹出警示；
 * 3. 仅对 Mature、Explicit、Not Rated 分级的 AO3 作品弹出二次确认窗口。
 */
public final class Ao3AdultWarningHelper {

    /**
     * 进程级（仅本次运行期间有效，不持久化）成人内容警示确认状态。
     */
    private static volatile boolean sessionAdultWarningConfirmed = false;

    private Ao3AdultWarningHelper() {
    }

    /**
     * 返回本次运行期间是否已通过警告弹窗确认继续查看成人内容。
     */
    public static boolean isSessionAdultWarningConfirmed() {
        return sessionAdultWarningConfirmed;
    }

    /**
     * 记录本次运行期间已确认继续查看成人内容（仅驻留内存，不持久化）。
     */
    public static void markSessionAdultWarningConfirmed() {
        sessionAdultWarningConfirmed = true;
    }

    /**
     * 重置本次运行期间的成人内容警示确认状态（主要用于测试隔离）。
     */
    public static void resetSessionAdultWarningConfirmed() {
        sessionAdultWarningConfirmed = false;
    }

    /**
     * 判断给定 AO3 分级是否属于需要警示的成人/未分级类别。
     */
    public static boolean requiresAdultWarning(@Nullable Ao3Rating rating) {
        return rating == Ao3Rating.MATURE
                || rating == Ao3Rating.EXPLICIT
                || rating == Ao3Rating.NOT_RATED;
    }

    /**
     * 判断当前是否跳过成人内容警示：
     * 本次运行期间已确认继续，或已开启“不再警示成人内容”系统开关（默认 false）。
     */
    public static boolean isAdultWarningSkipped(@Nullable Context context) {
        if (sessionAdultWarningConfirmed) {
            return true;
        }
        if (context == null) {
            return false;
        }
        try {
            SettingManager sm = SettingManager.getInstance(context);
            return Boolean.TRUE.equals(sm.get(SettingKey.SKIP_ADULT_CONTENT_WARNING, Boolean.class, false));
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * 纯判定契约：在已知是否为 AO3 作品、分级、跳过开关及本次运行确认状态的前提下决定是否应警示。
     */
    public static boolean shouldWarnBeforeOpening(
            boolean isAo3Work,
            @Nullable Ao3Rating rating,
            boolean skipWarningSetting,
            boolean sessionConfirmed
    ) {
        if (!isAo3Work || skipWarningSetting || sessionConfirmed) {
            return false;
        }
        return requiresAdultWarning(rating);
    }

    /**
     * 判断打开 AO3 列表/详情项前是否需要弹出成人内容警示。
     */
    public static boolean shouldWarnForWork(@Nullable Context context, @Nullable Ao3WorkItem work) {
        if (work == null || isAdultWarningSkipped(context)) {
            return false;
        }
        Ao3Rating rating = work.getRating() != null ? work.getRating() : Ao3Rating.NOT_RATED;
        return requiresAdultWarning(rating);
    }

    /**
     * 判断从书架或足迹打开书籍前是否需要弹出成人内容警示。
     * 非 AO3 作品始终返回 false。
     */
    public static boolean shouldWarnForBook(@Nullable Context context, @Nullable IBookItem book) {
        if (book == null || isAdultWarningSkipped(context)) {
            return false;
        }

        if (book instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) book;
            return shouldWarnForMetadataBook(
                    context,
                    sb.getUri(),
                    sb.getFormat(),
                    sb.isAo3Work(),
                    sb.hasExplicitAo3Rating() ? sb.getAo3Rating() : null,
                    sb.resolveLocalFile(),
                    sb::applyMetadata
            );
        }
        if (book instanceof FootprintBook) {
            FootprintBook fb = (FootprintBook) book;
            return shouldWarnForMetadataBook(
                    context,
                    fb.getUri(),
                    fb.getFormat(),
                    fb.isAo3Work(),
                    fb.hasExplicitAo3Rating() ? fb.getAo3Rating() : null,
                    fb.resolveLocalFile(),
                    fb::applyMetadata
            );
        }
        return shouldWarnForGenericBook(context, book);
    }

    /**
     * 在阅读器绑定文档渲染前做最终兜底校验（适配外部 ACTION_VIEW 或非 Activity 唤起路径）。
     */
    public static boolean shouldWarnForDocument(
            @Nullable Context context,
            @Nullable IBookItem bookItem,
            @Nullable Document document
    ) {
        if (document == null || isAdultWarningSkipped(context)) {
            return false;
        }
        boolean isAo3Doc = Ao3WorkDetector.isAo3Work(document) || Ao3Utils.isAo3Work(document);
        boolean isAo3Book = isKnownAo3Book(bookItem);
        if (!isAo3Doc && !isAo3Book) {
            return false;
        }

        Ao3Rating docRating = isAo3Doc ? Ao3Utils.extractRating(document) : null;
        if (docRating != null && docRating != Ao3Rating.NOT_RATED) {
            return requiresAdultWarning(docRating);
        }

        Ao3Rating explicitBookRating = resolveExplicitBookRating(bookItem);
        if (explicitBookRating != null) {
            return requiresAdultWarning(explicitBookRating);
        }

        Ao3Rating resolved = (docRating != null) ? docRating : Ao3Rating.NOT_RATED;
        return requiresAdultWarning(resolved);
    }

    /**
     * 尝试在当前宿主 Activity 上弹出 AO3 成人内容二次确认弹窗（基于 ZReaderConfirmDialog）。
     * 若找不到可用 Activity（如后台 Context），返回 null。
     */
    @Nullable
    public static AlertDialog showWarningDialog(
            @NonNull Context context,
            @Nullable ThemeScope themeScope,
            @NonNull Runnable onProceed,
            @Nullable Runnable onCancel
    ) {
        Activity activity = Ao3CloudflareSolver.findActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return null;
        }
        final boolean[] handled = {false};
        Runnable cancelOnce = () -> {
            if (!handled[0]) {
                handled[0] = true;
                if (onCancel != null) {
                    onCancel.run();
                }
            }
        };
        return new ZReaderConfirmDialog.Builder(activity)
                .setTitle(activity.getString(R.string.ao3_adult_warning_title))
                .setMessage(activity.getString(R.string.ao3_adult_warning_message))
                .setDangerous(true)
                .setThemeScope(themeScope)
                .setPositiveButton(activity.getString(R.string.ao3_adult_warning_proceed), dialog -> {
                    handled[0] = true;
                    markSessionAdultWarningConfirmed();
                    onProceed.run();
                })
                .setNegativeButton(activity.getString(R.string.ao3_adult_warning_cancel), v -> cancelOnce.run())
                .setOnCancelListener(dialog -> cancelOnce.run())
                .show();
    }

    private static boolean shouldWarnForMetadataBook(
            @Nullable Context context,
            @Nullable String uriStr,
            @Nullable String format,
            boolean isKnownAo3,
            @Nullable Ao3Rating explicitRating,
            @Nullable File localFile,
            @NonNull Consumer<Ao3Utils.Ao3WorkMetadata> metadataApplier
    ) {
        if (!isKnownAo3) {
            if (!isPotentialHtml(context, format, uriStr)) {
                return false;
            }
            Ao3Utils.Ao3WorkMetadata uriMeta = inspectHtmlUriIfAo3(context, uriStr);
            if (uriMeta == null) {
                return false;
            }
            metadataApplier.accept(uriMeta);
            return requiresAdultWarning(uriMeta.rating != null ? uriMeta.rating : Ao3Rating.NOT_RATED);
        }

        if (explicitRating != null) {
            return requiresAdultWarning(explicitRating);
        }

        Ao3Utils.Ao3WorkMetadata diskMeta = extractMetadataFromFileOrUri(context, localFile, uriStr);
        if (diskMeta != null) {
            metadataApplier.accept(diskMeta);
            if (diskMeta.rating != null) {
                return requiresAdultWarning(diskMeta.rating);
            }
        }
        return requiresAdultWarning(Ao3Rating.NOT_RATED);
    }

    private static boolean shouldWarnForGenericBook(@Nullable Context context, @NonNull IBookItem book) {
        String uriStr = book.getUri();
        if (!isPotentialHtml(context, book.getFormat(), uriStr)) {
            return false;
        }
        File localFile = ShelfBook.resolveLocalFile(uriStr);
        if (localFile != null && localFile.exists()) {
            if (!Ao3Utils.isAo3Work(localFile)) {
                return false;
            }
            return requiresAdultWarning(Ao3Utils.extractRating(localFile));
        }
        Ao3Utils.Ao3WorkMetadata uriMeta = inspectHtmlUriIfAo3(context, uriStr);
        if (uriMeta == null) {
            return false;
        }
        return requiresAdultWarning(uriMeta.rating);
    }

    private static boolean isKnownAo3Book(@Nullable IBookItem bookItem) {
        if (bookItem instanceof ShelfBook) {
            return ((ShelfBook) bookItem).isAo3Work();
        }
        if (bookItem instanceof FootprintBook) {
            return ((FootprintBook) bookItem).isAo3Work();
        }
        return false;
    }

    @Nullable
    private static Ao3Rating resolveExplicitBookRating(@Nullable IBookItem bookItem) {
        if (bookItem instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) bookItem;
            return sb.hasExplicitAo3Rating() ? sb.getAo3Rating() : null;
        }
        if (bookItem instanceof FootprintBook) {
            FootprintBook fb = (FootprintBook) bookItem;
            return fb.hasExplicitAo3Rating() ? fb.getAo3Rating() : null;
        }
        return null;
    }

    @Nullable
    private static Ao3Utils.Ao3WorkMetadata inspectHtmlUriIfAo3(@Nullable Context context, @Nullable String uriStr) {
        if (context == null || uriStr == null || uriStr.trim().isEmpty()) {
            return null;
        }
        Uri uri = Uri.parse(uriStr);
        if (!Ao3Utils.isAo3Work(context, uri)) {
            return null;
        }
        return Ao3Utils.extractMetadata(context, uri);
    }

    @Nullable
    private static Ao3Utils.Ao3WorkMetadata extractMetadataFromFileOrUri(
            @Nullable Context context,
            @Nullable File localFile,
            @Nullable String uriStr
    ) {
        if (localFile != null && localFile.exists() && localFile.isFile()) {
            return Ao3Utils.extractMetadata(localFile);
        }
        if (context != null && uriStr != null && !uriStr.trim().isEmpty()) {
            Uri uri = Uri.parse(uriStr);
            if ("content".equalsIgnoreCase(uri.getScheme())) {
                return Ao3Utils.extractMetadata(context, uri);
            }
        }
        return null;
    }

    private static boolean isPotentialHtml(@Nullable Context context, @Nullable String format, @Nullable String uriStr) {
        if (format != null && !format.trim().isEmpty()) {
            String upper = format.trim().toUpperCase(Locale.ROOT);
            if ("HTML".equals(upper) || "HTM".equals(upper)) {
                return true;
            }
            if (!"UNKNOWN".equals(upper)) {
                return false;
            }
        }
        if (uriStr == null || uriStr.trim().isEmpty()) {
            return false;
        }
        String lower = uriStr.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return true;
        }
        if (context != null && "content".equalsIgnoreCase(Uri.parse(uriStr).getScheme())) {
            try {
                String name = FileUtils.getFileName(context, Uri.parse(uriStr));
                if (name != null) {
                    String lowerName = name.toLowerCase(Locale.ROOT);
                    return lowerName.endsWith(".html") || lowerName.endsWith(".htm") || !lowerName.contains(".");
                }
            } catch (Exception ignored) {
            }
            return true;
        }
        return false;
    }
}
