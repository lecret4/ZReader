package io.github.lecret4.zreader.shelf;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.common.dialog.ZReaderBottomSheetDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 阅读足迹交互与打开决策助手 (FootprintActionHelper)
 * 职责：
 * 1. 严格执行足迹点击打开决策树：
 *    - 已在书架中：与从书架打开一致，直接打开阅读器；
 *    - 未在书架中且路径仍可访问：直接打开阅读器；
 *    - 未在书架中且路径找不到文件：
 *        - 是 AO3 作品且仍有 workId：使用项目内置 ZReaderConfirmDialog 弹窗询问是否重新下载并阅读，确认后走与 AO3 "立即阅读" 完全一致的下载阅读流程；
 *        - 非 AO3 作品（或无 workId）：使用项目内置 ZReaderConfirmDialog 向用户弹窗报告；
 * 2. 提供足迹条目长按管理底部菜单 (ZReaderBottomSheetDialog) 与相对时间格式化。
 */
public final class FootprintActionHelper {

    public enum OpenResolution {
        OPEN_SHELF_BOOK,
        OPEN_LOCAL_FILE,
        PROMPT_AO3_REDOWNLOAD,
        REPORT_MISSING_NON_AO3
    }

    private static final Pattern AO3_FILENAME_ID_PATTERN = Pattern.compile("(?:ao3_|work_)(\\d+)");

    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT_HOLDER =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("MM-dd", Locale.getDefault()));
    private static final ThreadLocal<Date> REUSABLE_DATE_HOLDER =
            ThreadLocal.withInitial(Date::new);

    private FootprintActionHelper() {
    }

    /**
     * 纯决策方法：根据是否在书架、路径是否可访问、是否保有 AO3 workId 决定打开动作
     */
    @NonNull
    public static OpenResolution resolveOpenAction(boolean inShelf, boolean fileAccessible, @Nullable String ao3WorkId) {
        if (inShelf) {
            return OpenResolution.OPEN_SHELF_BOOK;
        }
        if (fileAccessible) {
            return OpenResolution.OPEN_LOCAL_FILE;
        }
        if (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) {
            return OpenResolution.PROMPT_AO3_REDOWNLOAD;
        }
        return OpenResolution.REPORT_MISSING_NON_AO3;
    }

    /**
     * 快速按足迹记录匹配书架书籍（仅使用内存字段与缓存，绝不触发同步磁盘 I/O，适用于主线程列表绑定）
     */
    @Nullable
    public static ShelfBook findShelfMatchFast(@Nullable ShelfManager shelfManager, @Nullable FootprintBook footprint) {
        if (shelfManager == null || footprint == null) return null;
        String uri = footprint.getUri();
        ShelfBook match = (uri != null && !uri.trim().isEmpty()) ? shelfManager.findBook(uri) : null;
        if (match == null) {
            String workId = footprint.peekAo3WorkId();
            if (workId != null && !workId.trim().isEmpty()) {
                match = shelfManager.findBookByAo3WorkId(workId.trim());
            }
        }
        return match;
    }

    /**
     * 尝试按足迹记录匹配书架中的对应书籍（先按 URI/文件名，再按 AO3 workId 匹配）
     */
    @Nullable
    public static ShelfBook findShelfMatch(@Nullable ShelfManager shelfManager, @Nullable FootprintBook footprint) {
        if (shelfManager == null || footprint == null) return null;
        ShelfBook match = findShelfMatchFast(shelfManager, footprint);
        if (match == null) {
            String workId = footprint.getAo3WorkId();
            if (workId != null && !workId.trim().isEmpty()) {
                match = shelfManager.findBookByAo3WorkId(workId.trim());
            }
        }
        return match;
    }

    /**
     * 校验指定路径/URI 对应的本地文本文件或 SAF 文档是否仍可正常访问
     */
    public static boolean isBookFileAccessible(@Nullable Context context, @Nullable String uriStr) {
        if (uriStr == null || uriStr.trim().isEmpty()) {
            return false;
        }
        String trimmed = uriStr.trim();
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("mock://")) {
            return false;
        }
        if (trimmed.startsWith("content://")) {
            if (context == null) {
                return false;
            }
            try {
                Uri uri = Uri.parse(trimmed);
                try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
                    return pfd != null;
                }
            } catch (Exception e) {
                return false;
            }
        }

        File file = null;
        if (trimmed.startsWith("file://") || trimmed.startsWith("file:/")) {
            if (context != null) {
                try {
                    String parsedPath = Uri.parse(trimmed).getPath();
                    if (parsedPath != null && !parsedPath.isEmpty()) {
                        file = new File(parsedPath);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (file == null) {
            file = ShelfBook.resolveLocalFile(trimmed);
        }
        return file != null && file.exists() && file.isFile() && file.canRead();
    }

    /**
     * 解析足迹条目对应的 AO3 workId（用于判断是否为 AO3 作品以及发起重新下载）
     */
    @Nullable
    public static String resolveAo3WorkId(@Nullable FootprintBook footprint) {
        if (footprint == null) return null;

        String storedId = footprint.getAo3WorkId();
        if (storedId != null && !storedId.trim().isEmpty()) {
            return storedId.trim();
        }

        String uri = footprint.getUri();
        if (uri != null && !uri.trim().isEmpty()) {
            Ao3Utils.Ao3WorkMetadata cached = Ao3Utils.getCachedMetadata(uri);
            if (cached != null && cached.workId != null && !cached.workId.trim().isEmpty()) {
                return cached.workId.trim();
            }
            String fromUrl = Ao3Utils.extractWorkId(uri);
            if (fromUrl != null && !fromUrl.trim().isEmpty()) {
                return fromUrl.trim();
            }
            Matcher m = AO3_FILENAME_ID_PATTERN.matcher(uri);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }

    /**
     * 打开阅读足迹中的指定作品，完整执行决策树逻辑
     */
    public static void openFootprintBook(@Nullable Context context, @Nullable FootprintBook footprint) {
        if (context == null || footprint == null) return;

        ShelfManager shelfManager = ShelfManager.getInstance(context);
        ShelfBook shelfBook = findShelfMatch(shelfManager, footprint);
        boolean inShelf = (shelfBook != null);
        boolean fileAccessible = !inShelf && isBookFileAccessible(context, footprint.getUri());
        String workId = (!inShelf && !fileAccessible) ? resolveAo3WorkId(footprint) : null;

        OpenResolution resolution = resolveOpenAction(inShelf, fileAccessible, workId);
        switch (resolution) {
            case OPEN_SHELF_BOOK: {
                Shelf shelf = shelfManager.getShelfForBook(shelfBook.getUri());
                String shelfId = (shelf != null) ? shelf.getId() : null;
                ShelfActionHelper.openBookInReader(context, shelfId, shelfBook);
                break;
            }
            case OPEN_LOCAL_FILE: {
                ShelfActionHelper.openBookInReader(context, null, footprint);
                break;
            }
            case PROMPT_AO3_REDOWNLOAD: {
                showAo3RedownloadDialog(context, footprint, workId);
                break;
            }
            case REPORT_MISSING_NON_AO3:
            default: {
                showMissingFileReportDialog(context, footprint);
                break;
            }
        }
    }

    private static void showAo3RedownloadDialog(
            @NonNull Context context,
            @NonNull FootprintBook footprint,
            @NonNull String workId
    ) {
        String displayTitle = footprint.getDisplayTitle();
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(context.getString(R.string.footprint_redownload_title))
                .setMessage(context.getString(R.string.footprint_redownload_msg, displayTitle))
                .setNegativeButton(context.getString(R.string.common_cancel), null)
                .setPositiveButton(context.getString(R.string.footprint_redownload_confirm), dialog -> triggerAo3RedownloadAndOpen(context, footprint, workId))
                .show();
    }

    private static void showMissingFileReportDialog(
            @NonNull Context context,
            @NonNull FootprintBook footprint
    ) {
        String displayTitle = footprint.getDisplayTitle();
        String path = (footprint.getUri() != null && !footprint.getUri().trim().isEmpty())
                ? footprint.getUri().trim()
                : context.getString(R.string.common_unknown_path);
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(context.getString(R.string.footprint_missing_title))
                .setMessage(context.getString(R.string.footprint_missing_msg, displayTitle, path))
                .setShowNegativeButton(false)
                .setPositiveButton(context.getString(R.string.common_got_it), dialog -> {})
                .show();
    }

    private static void triggerAo3RedownloadAndOpen(
            @NonNull Context context,
            @NonNull FootprintBook footprint,
            @NonNull String workId
    ) {
        Ao3WorkItem workItem = buildAo3WorkItem(footprint, workId);
        ShelfActionHelper.downloadAndOpenAo3Work(
                context,
                workItem,
                true,
                downloadedFile -> migrateReadingStateAfterRedownload(context, footprint, downloadedFile),
                null
        );
    }

    @NonNull
    public static Ao3WorkItem buildAo3WorkItem(@NonNull FootprintBook footprint, @NonNull String workId) {
        String title = footprint.getAo3Title();
        if (title == null || title.trim().isEmpty()) {
            title = footprint.getDisplayTitle();
        }
        String author = footprint.getAo3Author() != null ? footprint.getAo3Author() : "";
        String chapters = footprint.getAo3Chapters() != null ? footprint.getAo3Chapters() : "";
        Ao3Rating rating = footprint.getAo3Rating();
        Ao3WorkItem.WarningType warning = footprint.getAo3Warning();
        String category = footprint.getAo3Category();
        boolean completed = footprint.isAo3Completed();

        return new Ao3WorkItem(
                workId,
                title,
                author,
                "",
                Collections.emptyList(),
                Collections.emptyList(),
                "",
                "English",
                0L,
                chapters,
                0L,
                0L,
                0L,
                0L,
                completed,
                rating,
                warning,
                category,
                completed ? "✔" : "...",
                Collections.emptyList(),
                false
        );
    }

    private static void migrateReadingStateAfterRedownload(
            @NonNull Context context,
            @NonNull FootprintBook footprint,
            @NonNull File downloadedFile
    ) {
        String newUri = downloadedFile.getAbsolutePath();
        String oldUri = footprint.getUri();
        if (oldUri == null || FootprintManager.normalizeUriKey(oldUri).equals(FootprintManager.normalizeUriKey(newUri))) {
            return;
        }
        ReadingProgressManager rpm = ReadingProgressManager.getInstance(context);
        ReadingProgress oldProgress = rpm.getProgress(oldUri);
        if (oldProgress == null) {
            oldProgress = footprint.getReadingProgress();
        }
        if (oldProgress != null) {
            ReadingProgress migrated = new ReadingProgress(
                    newUri,
                    oldProgress.getChapterIndex(),
                    oldProgress.getNodeIndex(),
                    oldProgress.getOffsetY(),
                    oldProgress.getProgressPercent(),
                    oldProgress.getTotalLength(),
                    oldProgress.getUpdateTime()
            );
            rpm.removeProgress(oldUri);
            rpm.saveProgress(migrated);
        }
        FootprintManager.getInstance(context).migrateFootprintUri(oldUri, newUri, downloadedFile.getName(), "HTML");
    }

    /**
     * 弹出足迹卡片长按管理菜单（使用项目内置 ZReaderBottomSheetDialog）
     */
    public static void showFootprintActionsDialog(
            @Nullable Context context,
            @Nullable FootprintBook footprint,
            @Nullable Runnable onUpdated
    ) {
        if (context == null || footprint == null) return;

        ShelfManager shelfManager = ShelfManager.getInstance(context);
        ShelfBook inShelfBook = findShelfMatchFast(shelfManager, footprint);
        boolean inShelf = (inShelfBook != null);
        boolean fileAccessible = isBookFileAccessible(context, footprint.getUri());

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        ZReaderBottomSheetDialog dialog = new ZReaderBottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_book_actions, null);
        dialog.setCustomView(view);

        TextView tvTitle = view.findViewById(R.id.tv_dialog_book_title);
        TextView tvFormat = view.findViewById(R.id.tv_dialog_book_format);
        TextView tvShelf = view.findViewById(R.id.tv_dialog_book_shelf);

        String displayTitle = inShelf ? inShelfBook.getDisplayTitle() : footprint.getDisplayTitle();
        tvTitle.setText(displayTitle);
        tvTitle.setTextColor(palette.primaryText);

        tvFormat.setText(footprint.getFormat());
        tvFormat.setTextColor(palette.accent);
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable formatBg = new GradientDrawable();
        formatBg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(palette.accent, 24));
        formatBg.setCornerRadius(4 * density);
        tvFormat.setBackground(formatBg);

        Shelf currentShelf = inShelf ? shelfManager.getShelfForBook(inShelfBook.getUri()) : null;
        String shelfDesc;
        if (inShelf) {
            String sName = (currentShelf != null) ? currentShelf.getName() : Shelf.getDefaultShelfName(context);
            shelfDesc = context.getString(R.string.book_belong_shelf_format, sName);
        } else {
            shelfDesc = context.getString(fileAccessible
                    ? R.string.footprint_status_unshelved_available
                    : R.string.footprint_status_unshelved_missing);
        }
        tvShelf.setText(shelfDesc);
        tvShelf.setTextColor(palette.textSecondary);

        View btnRename = view.findViewById(R.id.btn_action_book_rename);
        View btnMove = view.findViewById(R.id.btn_action_book_move);
        View btnRemove = view.findViewById(R.id.btn_action_book_remove);
        View btnDelete = view.findViewById(R.id.btn_action_book_delete_file);

        if (btnRename != null) btnRename.setVisibility(View.GONE);
        if (btnRemove != null) btnRemove.setVisibility(View.GONE);

        if (btnMove != null) {
            if (inShelf || fileAccessible) {
                btnMove.setVisibility(View.VISIBLE);
                ImageView ivMove = view.findViewById(R.id.iv_action_book_move_icon);
                TextView tvMoveTitle = view.findViewById(R.id.tv_action_book_move_title);
                TextView tvMoveDesc = view.findViewById(R.id.tv_action_book_move_desc);
                if (ivMove != null) {
                    ivMove.setImageResource(inShelf ? R.drawable.ic_move : R.drawable.ic_bookmark_add);
                    ivMove.setImageTintList(ColorStateList.valueOf(palette.accent));
                }
                if (tvMoveTitle != null) {
                    tvMoveTitle.setText(inShelf ? R.string.action_move_to_other_shelf : R.string.action_add_to_shelf);
                    tvMoveTitle.setTextColor(palette.primaryText);
                }
                if (tvMoveDesc != null) {
                    tvMoveDesc.setText(inShelf ? R.string.footprint_action_move_desc : R.string.footprint_action_add_desc);
                    tvMoveDesc.setTextColor(palette.textSecondary);
                }
                btnMove.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (inShelf) {
                        if (currentShelf != null) {
                            ShelfActionHelper.showMoveBookDialog(context, currentShelf, inShelfBook, onUpdated);
                        } else {
                            ShelfActionHelper.showAddToShelfDialog(context, inShelfBook, onUpdated);
                        }
                    } else {
                        ShelfActionHelper.showAddToShelfDialog(context, footprint, onUpdated);
                    }
                });
            } else {
                btnMove.setVisibility(View.GONE);
            }
        }

        if (btnDelete != null) {
            ImageView ivDel = view.findViewById(R.id.iv_action_book_delete_icon);
            TextView tvDelTitle = view.findViewById(R.id.tv_action_book_delete_title);
            TextView tvDelDesc = view.findViewById(R.id.tv_action_book_delete_desc);
            if (ivDel != null) ivDel.setImageTintList(ColorStateList.valueOf(palette.errorInfo));
            if (tvDelTitle != null) {
                tvDelTitle.setText(R.string.footprint_action_remove_title);
                tvDelTitle.setTextColor(palette.errorInfo);
            }
            if (tvDelDesc != null) {
                tvDelDesc.setText(R.string.footprint_action_remove_desc);
                tvDelDesc.setTextColor(palette.textSecondary);
            }
            btnDelete.setOnClickListener(v -> {
                dialog.dismiss();
                FootprintManager.getInstance(context).removeFootprint(footprint.getUri());
                Toast.makeText(context, context.getString(R.string.footprint_removed_toast, displayTitle), Toast.LENGTH_SHORT).show();
                if (onUpdated != null) onUpdated.run();
            });
        }

        Button btnCancel = view.findViewById(R.id.btn_dialog_book_cancel);
        if (btnCancel != null) {
            btnCancel.setTextColor(palette.textSecondary);
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
    }

    @NonNull
    public static io.github.lecret4.zreader.common.text.UiText formatRelativeTimeText(long timestamp) {
        if (timestamp <= 0) return io.github.lecret4.zreader.common.text.UiText.res(R.string.time_unread);
        long diff = System.currentTimeMillis() - timestamp;
        if (diff < 60 * 1000) return io.github.lecret4.zreader.common.text.UiText.res(R.string.time_just_now);
        if (diff < 60 * 60 * 1000) {
            int mins = (int) (diff / (60 * 1000));
            return io.github.lecret4.zreader.common.text.UiText.plural(R.plurals.time_minutes_ago, mins, mins);
        }
        if (diff < 24 * 60 * 60 * 1000) {
            int hours = (int) (diff / (60 * 60 * 1000));
            return io.github.lecret4.zreader.common.text.UiText.plural(R.plurals.time_hours_ago, hours, hours);
        }
        if (diff < 48 * 60 * 60 * 1000) return io.github.lecret4.zreader.common.text.UiText.res(R.string.time_yesterday);
        if (diff < 7 * 24 * 60 * 60 * 1000) {
            int days = (int) (diff / (24 * 60 * 60 * 1000));
            return io.github.lecret4.zreader.common.text.UiText.plural(R.plurals.time_days_ago, days, days);
        }
        if (diff < 30 * 24 * 60 * 60 * 1000) {
            int weeks = (int) (diff / (7 * 24 * 60 * 60 * 1000));
            return io.github.lecret4.zreader.common.text.UiText.plural(R.plurals.time_weeks_ago, weeks, weeks);
        }

        Date date = REUSABLE_DATE_HOLDER.get();
        date.setTime(timestamp);
        return io.github.lecret4.zreader.common.text.UiText.raw(DATE_FORMAT_HOLDER.get().format(date));
    }
}
