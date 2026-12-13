package io.github.lecret4.zreader.shelf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver;
import io.github.lecret4.zreader.ao3.ui.Ao3AdultWarningHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkUpdateHelper;
import io.github.lecret4.zreader.common.dialog.ZReaderBottomSheetDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.reader.ReaderActivity;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.model.AO3BindInfo;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;
import io.github.lecret4.zreader.R;
import androidx.core.graphics.ColorUtils;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 书架与书籍交互动作统筹助手 (ShelfActionHelper)
 * 职责：
 * 1. 呼出书籍长按管理菜单（重命名、移动到其它书架、从当前书架移出）；
 * 2. 呼出“加入书架”单选收纳/移动弹窗（全局单书架唯一归属：未入架时单选加入，已在架时单选移动至其它书架）；
 * 3. 书籍点击阅读接续与最近访问时间同步更新。
 */
public class ShelfActionHelper {

    /**
     * 呼出长按书籍管理二级菜单
     */
    public static void showBookActionsDialog(Context context, Shelf currentShelf, ShelfBook book, Runnable onUpdated) {
        if (context == null || currentShelf == null || book == null) return;

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        ZReaderBottomSheetDialog dialog = new ZReaderBottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_book_actions, null);
        dialog.setCustomView(view);

        TextView tvTitle = view.findViewById(R.id.tv_dialog_book_title);
        TextView tvFormat = view.findViewById(R.id.tv_dialog_book_format);
        TextView tvShelf = view.findViewById(R.id.tv_dialog_book_shelf);

        tvTitle.setText(book.getDisplayTitle());
        tvTitle.setTextColor(palette.primaryText);

        tvFormat.setText(book.getFormat());
        tvFormat.setTextColor(palette.accent);
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable formatBg = new GradientDrawable();
        formatBg.setColor(ColorUtils.setAlphaComponent(palette.accent, 24));
        formatBg.setCornerRadius(4 * density);
        tvFormat.setBackground(formatBg);

        tvShelf.setText(context.getString(R.string.book_belong_shelf_format, currentShelf.getName()));
        tvShelf.setTextColor(palette.textSecondary);

        // 设置普通操作项图标及文字配色
        int[] btnIds = new int[]{
                R.id.btn_action_book_check_update,
                R.id.btn_action_book_rename,
                R.id.btn_action_book_move,
                R.id.btn_action_book_remove
        };
        for (int id : btnIds) {
            View btn = view.findViewById(id);
            if (btn instanceof LinearLayout) {
                LinearLayout ll = (LinearLayout) btn;
                for (int i = 0; i < ll.getChildCount(); i++) {
                    View child = ll.getChildAt(i);
                    if (child instanceof ImageView) {
                        ((ImageView) child).setImageTintList(ColorStateList.valueOf(palette.accent));
                    } else if (child instanceof TextView) {
                        ((TextView) child).setTextColor(palette.primaryText);
                    } else if (child instanceof LinearLayout) {
                        LinearLayout textContainer = (LinearLayout) child;
                        for (int j = 0; j < textContainer.getChildCount(); j++) {
                            View textChild = textContainer.getChildAt(j);
                            if (textChild instanceof TextView) {
                                ((TextView) textChild).setTextColor(j == 0 ? palette.primaryText : palette.textSecondary);
                            }
                        }
                    }
                }
            }
        }

        // 删除书籍为危险项，使用主题中的 errorInfo
        View btnDelete = view.findViewById(R.id.btn_action_book_delete_file);
        if (btnDelete instanceof LinearLayout) {
            LinearLayout ll = (LinearLayout) btnDelete;
            for (int i = 0; i < ll.getChildCount(); i++) {
                View child = ll.getChildAt(i);
                if (child instanceof ImageView) {
                    ((ImageView) child).setImageTintList(ColorStateList.valueOf(palette.errorInfo));
                } else if (child instanceof TextView) {
                    ((TextView) child).setTextColor(palette.errorInfo);
                }
            }
        }

        Button btnCancel = view.findViewById(R.id.btn_dialog_book_cancel);
        if (btnCancel != null) {
            btnCancel.setTextColor(palette.textSecondary);
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        // 0. 检查更新（仅 AO3 作品可见）
        View btnCheckUpdate = view.findViewById(R.id.btn_action_book_check_update);
        if (btnCheckUpdate != null) {
            boolean showCheckUpdate = book.hasAo3Bind() || book.isAo3Work();
            btnCheckUpdate.setVisibility(showCheckUpdate ? View.VISIBLE : View.GONE);
            btnCheckUpdate.setOnClickListener(v -> {
                dialog.dismiss();
                Ao3WorkUpdateHelper.checkAndUpdateFromShelf(context, currentShelf, book, onUpdated);
            });
            // 若是刚通过 SAF 导入的 HTML 且尚未缓存 AO3 绑定信息，异步探测头部后无感显现检查更新按钮
            if (!showCheckUpdate
                    && ("HTML".equalsIgnoreCase(book.getFormat()) || "HTM".equalsIgnoreCase(book.getFormat()))
                    && book.getUri() != null
                    && book.getUri().startsWith("content://")) {
                final String targetUri = book.getUri();
                new Thread(() -> {
                    io.github.lecret4.zreader.util.Ao3Utils.Ao3WorkMetadata meta =
                            io.github.lecret4.zreader.util.Ao3Utils.extractMetadata(context, Uri.parse(targetUri));
                    if (meta.isValid() && !meta.workId.isEmpty()) {
                        book.applyMetadata(meta);
                        ShelfManager.getInstance(context).saveToStorageAsync();
                        runOnMainThread(() -> {
                            if (dialog.isShowing()) {
                                btnCheckUpdate.setVisibility(View.VISIBLE);
                            }
                        });
                    }
                }, "Ao3ActionProbe").start();
            }
        }

        // 1. 重命名书籍
        view.findViewById(R.id.btn_action_book_rename).setOnClickListener(v -> {
            dialog.dismiss();
            showRenameBookDialog(context, book, onUpdated);
        });

        // 2. 移动到其它书架
        view.findViewById(R.id.btn_action_book_move).setOnClickListener(v -> {
            dialog.dismiss();
            showMoveBookDialog(context, currentShelf, book, onUpdated);
        });

        // 3. 从该书架移除
        view.findViewById(R.id.btn_action_book_remove).setOnClickListener(v -> {
            dialog.dismiss();
            boolean removed = ShelfManager.getInstance(context).removeBookFromShelf(currentShelf.getId(), book.getUri());
            if (removed) {
                Toast.makeText(context, context.getString(R.string.book_removed_from_shelf_toast, currentShelf.getName(), book.getDisplayTitle()), Toast.LENGTH_SHORT).show();
                if (onUpdated != null) onUpdated.run();
            }
        });

        // 4. 删除书籍及物理文件
        view.findViewById(R.id.btn_action_book_delete_file).setOnClickListener(v -> {
            dialog.dismiss();
            showDeleteBookDialog(context, book, onUpdated);
        });

        dialog.show();
    }

    /**
     * 重命名书籍弹窗交互 (统一支持 ShelfBook 与 FootprintBook)
     */
    public static void showRenameBookDialog(Context context, IBookItem book, Runnable onUpdated) {
        if (context == null || book == null) return;
        new ZReaderInputDialog.Builder(context)
                .setTitle(context.getString(R.string.book_rename_dialog_title))
                .setInitialText(book.getDisplayTitle())
                .setSelectAllOnFocus(true)
                .setPositiveButton(context.getString(R.string.common_confirm), (dialog, newTitle) -> {
                    if (newTitle.isEmpty()) {
                        Toast.makeText(context, R.string.book_name_empty_toast, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (newTitle.equals(book.getDisplayTitle())) {
                        dialog.dismiss();
                        return;
                    }
                    String oldUri = book.getUri();
                    boolean success = ShelfManager.getInstance(context).renameBook(oldUri, newTitle);
                    boolean successFootprint = !success
                            && FootprintManager.getInstance(context).renameFootprint(oldUri, newTitle);
                    if (success || successFootprint) {
                        Toast.makeText(context, context.getString(R.string.book_renamed_toast, newTitle), Toast.LENGTH_SHORT).show();
                        if (onUpdated != null) onUpdated.run();
                        dialog.dismiss();
                    } else {
                        Toast.makeText(context, R.string.book_rename_failed_toast, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    public static void showRenameBookDialog(Context context, ShelfBook book, Runnable onUpdated) {
        showRenameBookDialog(context, (IBookItem) book, onUpdated);
    }

    /**
     * 移动书籍到其它书架弹窗
     */
    public static void showMoveBookDialog(Context context, Shelf currentShelf, ShelfBook book, Runnable onUpdated) {
        ShelfManager sm = ShelfManager.getInstance(context);
        List<Shelf> allShelves = sm.getAllShelves();
        List<Shelf> candidateShelves = new ArrayList<>();
        for (Shelf s : allShelves) {
            if (!s.getId().equals(currentShelf.getId())) {
                candidateShelves.add(s);
            }
        }

        if (candidateShelves.isEmpty()) {
            Toast.makeText(context, R.string.book_move_no_other_shelf_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        List<ZReaderSelectionDialog.SelectionItem> items = new ArrayList<>();
        for (Shelf s : candidateShelves) {
            int bookCount = s.getBookCount();
            String notePreview = s.getShelfNote().getSingleLinePlainText();
            items.add(new ZReaderSelectionDialog.SelectionItem(
                    s.getName(),
                    notePreview.isEmpty() ? null : notePreview,
                    context.getResources().getQuantityString(R.plurals.shelf_book_count_suffix, bookCount, bookCount),
                    null
            ));
        }

        new ZReaderSelectionDialog.Builder(context)
                .setTitle(context.getString(R.string.action_move_to_other_shelf))
                .setItemsWithNotes(items, 0, (dialog, which, label) -> {
                    Shelf target = candidateShelves.get(which);
                    boolean moved = sm.moveBook(currentShelf.getId(), target.getId(), book.getUri());
                    if (moved) {
                        Toast.makeText(context, context.getString(R.string.book_moved_toast, book.getDisplayTitle(), target.getName()), Toast.LENGTH_SHORT).show();
                        if (onUpdated != null) onUpdated.run();
                    } else {
                        Toast.makeText(context, R.string.book_move_failed_toast, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }


    /**
     * 彻底删除书籍弹窗（二次确认，从书架移除并删除本地物理文件）
     */
    public static void showDeleteBookDialog(Context context, ShelfBook book, Runnable onUpdated) {
        if (context == null || book == null) return;
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(context.getString(R.string.book_delete_dialog_title))
                .setMessage(context.getString(R.string.book_delete_dialog_msg, book.getDisplayTitle()))
                .setDangerous(true)
                .setPositiveButton(context.getString(R.string.book_delete_confirm_btn), dialog -> {
                    boolean deleted = ShelfManager.getInstance(context).deleteBookAndFile(book.getUri());
                    if (deleted) {
                        Toast.makeText(context, context.getString(R.string.book_deleted_toast, book.getDisplayName()), Toast.LENGTH_SHORT).show();
                        if (onUpdated != null) onUpdated.run();
                    } else {
                        Toast.makeText(context, R.string.book_delete_failed_toast, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    public enum AddShelfAction {
        ALREADY_IN_SHELF,
        DIRECT_TO_ONLY_SHELF,
        PROMPT_USER_SELECTION
    }

    /**
     * 纯决策方法：判断“加入书架”操作应弹窗移动、直接收纳至唯一书架，还是弹窗选择书架
     */
    @NonNull
    public static AddShelfAction resolveAddShelfAction(boolean alreadyInShelf, int shelfCount) {
        if (alreadyInShelf) {
            return AddShelfAction.ALREADY_IN_SHELF;
        }
        if (shelfCount == 1) {
            return AddShelfAction.DIRECT_TO_ONLY_SHELF;
        }
        return AddShelfAction.PROMPT_USER_SELECTION;
    }

    public static void showAddToShelfDialog(Context context, String bookUri, String bookTitle, String format, int currentProgress, Runnable onUpdated) {
        showAddToShelfDialog(context, bookUri, bookTitle, format, currentProgress, null, onUpdated);
    }

    public static void showAddToShelfDialog(Context context, @Nullable IBookItem sourceBook, Runnable onUpdated) {
        if (sourceBook == null) return;
        showAddToShelfDialog(
                context,
                sourceBook.getUri(),
                sourceBook.getFileName(),
                sourceBook.getFormat(),
                sourceBook.getReadProgressPercent(),
                sourceBook,
                onUpdated
        );
    }

    private static final class ShelfRowHolder {
        final String shelfId;
        final RadioButton radioButton;
        final ImageView icon;
        final TextView title;

        ShelfRowHolder(String shelfId, RadioButton radioButton, ImageView icon, TextView title) {
            this.shelfId = shelfId;
            this.radioButton = radioButton;
            this.icon = icon;
            this.title = title;
        }
    }

    @Nullable
    private static String extractAo3WorkId(@Nullable IBookItem sourceBook) {
        if (sourceBook instanceof FootprintBook) {
            String wid = ((FootprintBook) sourceBook).peekAo3WorkId();
            return (wid != null && !wid.trim().isEmpty()) ? wid.trim() : null;
        }
        if (sourceBook instanceof ShelfBook) {
            AO3BindInfo info = ((ShelfBook) sourceBook).getAo3BindInfo();
            return (info != null && info.isValid()) ? info.getWorkId() : null;
        }
        return null;
    }

    private static void showAddToShelfDialog(
            Context context,
            @Nullable String bookUri,
            @Nullable String bookTitle,
            @Nullable String format,
            int currentProgress,
            @Nullable IBookItem sourceBook,
            @Nullable Runnable onUpdated
    ) {
        if (context == null) return;

        String displayTitle = (sourceBook != null)
                ? sourceBook.getDisplayTitle()
                : ((bookTitle != null && !bookTitle.isEmpty()) ? FileUtils.cleanDisplayTitle(bookTitle) : context.getString(R.string.common_current_book));

        ShelfManager sm = ShelfManager.getInstance(context);
        List<Shelf> shelves = sm.getAllShelves();

        Shelf existingShelf = (bookUri != null && !bookUri.trim().isEmpty()) ? sm.getShelfForBook(bookUri) : null;
        String sourceWorkId = extractAo3WorkId(sourceBook);
        if (existingShelf == null && sourceWorkId != null) {
            existingShelf = sm.getShelfByAo3WorkId(sourceWorkId);
        }
        String existingBookUri = null;
        if (existingShelf != null) {
            ShelfBook matched = (bookUri != null) ? existingShelf.getBook(bookUri) : null;
            if (matched == null && sourceWorkId != null) {
                matched = sm.findBookByAo3WorkId(sourceWorkId);
            }
            existingBookUri = (matched != null && matched.getUri() != null && !matched.getUri().isEmpty())
                    ? matched.getUri()
                    : bookUri;
        }

        final Shelf currentOwnedShelf = existingShelf;
        final String finalMoveUri = existingBookUri;

        if (resolveAddShelfAction(currentOwnedShelf != null, shelves.size()) == AddShelfAction.DIRECT_TO_ONLY_SHELF) {
            addBookToTargetShelf(context, sm, shelves.get(0), bookUri, bookTitle, format, currentProgress, sourceBook, onUpdated);
            return;
        }

        showShelfSelectionBottomSheet(context, displayTitle, shelves, currentOwnedShelf, (dialog, targetShelf) -> {
            if (currentOwnedShelf != null) {
                if (currentOwnedShelf.getId().equals(targetShelf.getId())) {
                    return;
                }
                boolean moved = sm.moveBook(currentOwnedShelf.getId(), targetShelf.getId(), finalMoveUri);
                if (moved) {
                    Toast.makeText(context, context.getString(R.string.book_moved_toast, displayTitle, targetShelf.getName()), Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    if (onUpdated != null) onUpdated.run();
                } else {
                    Toast.makeText(context, R.string.book_move_failed_toast, Toast.LENGTH_SHORT).show();
                }
                return;
            }

            addBookToTargetShelf(context, sm, targetShelf, bookUri, bookTitle, format, currentProgress, sourceBook, onUpdated);
            dialog.dismiss();
        });
    }

    private static void addBookToTargetShelf(
            @NonNull Context context,
            @NonNull ShelfManager sm,
            @NonNull Shelf targetShelf,
            @Nullable String bookUri,
            @Nullable String bookTitle,
            @Nullable String format,
            int currentProgress,
            @Nullable IBookItem sourceBook,
            @Nullable Runnable onUpdated
    ) {
        String resolvedUri = (bookUri != null && !bookUri.trim().isEmpty())
                ? bookUri.trim()
                : ("uri://" + System.currentTimeMillis());
        String resolvedFormat = (format != null && !format.trim().isEmpty()) ? format.trim() : "TXT";
        String rawName = (bookTitle != null && !bookTitle.trim().isEmpty()) ? bookTitle.trim() : context.getString(R.string.common_unknown_book);
        String resolvedFileName = rawName.contains(".")
                ? rawName
                : ShelfBook.buildFileName(rawName, resolvedFormat);

        ShelfBook newBook = new ShelfBook(
                resolvedUri,
                resolvedFileName,
                resolvedFormat,
                currentProgress,
                System.currentTimeMillis()
        );
        ReadingProgress storedProgress = ReadingProgressManager.getInstance(context).getProgress(resolvedUri);
        if (storedProgress != null) {
            newBook.setReadingProgress(storedProgress);
        } else if (sourceBook != null && sourceBook.getReadingProgress() != null) {
            newBook.setReadingProgress(sourceBook.getReadingProgress());
        }
        if (sourceBook != null) {
            newBook.copyMetadataFrom(sourceBook);
        }
        if ("HTML".equalsIgnoreCase(resolvedFormat) || "HTM".equalsIgnoreCase(resolvedFormat)) {
            Ao3Utils.Ao3WorkMetadata cachedMeta = Ao3Utils.getCachedMetadata(resolvedUri);
            if (cachedMeta != null && cachedMeta.isValid()) {
                newBook.applyMetadata(cachedMeta);
            }
        }

        boolean added = sm.addBookToShelf(targetShelf.getId(), newBook);
        if (added) {
            Toast.makeText(context, context.getString(R.string.book_added_to_shelf_toast, newBook.getDisplayTitle(), targetShelf.getName()), Toast.LENGTH_SHORT).show();
        } else {
            Shelf actualShelf = sm.getShelfForBook(resolvedUri);
            if (actualShelf == null && newBook.hasAo3Bind()) {
                actualShelf = sm.getShelfByAo3WorkId(newBook.getAo3BindInfo().getWorkId());
            }
            String msg = (actualShelf != null)
                    ? context.getString(R.string.book_already_in_shelf_named_toast, newBook.getDisplayTitle(), actualShelf.getName())
                    : context.getString(R.string.book_add_failed_toast);
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
        }
        if (onUpdated != null) onUpdated.run();
    }

    private static void showShelfSelectionBottomSheet(
            @NonNull Context context,
            @NonNull String displayTitle,
            @NonNull List<Shelf> shelves,
            @Nullable Shelf currentOwnedShelf,
            @NonNull BiConsumer<ZReaderBottomSheetDialog, Shelf> onConfirmed
    ) {
        Activity hostActivity = Ao3CloudflareSolver.findActivity(context);
        if (hostActivity != null && (hostActivity.isFinishing() || hostActivity.isDestroyed())) {
            return;
        }

        ShelfManager sm = ShelfManager.getInstance(context);
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        ZReaderBottomSheetDialog dialog = new ZReaderBottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_add_to_shelf, null);
        dialog.setCustomView(view);

        TextView tvTitle = view.findViewById(R.id.tv_add_shelf_title);
        if (tvTitle != null) {
            tvTitle.setText(currentOwnedShelf != null ? R.string.shelf_move_sheet_title : R.string.action_add_to_shelf);
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvSubtitle = view.findViewById(R.id.tv_add_shelf_subtitle);
        if (tvSubtitle != null) {
            if (currentOwnedShelf != null) {
                tvSubtitle.setText(context.getString(R.string.shelf_move_sheet_subtitle, displayTitle, currentOwnedShelf.getName()));
            } else {
                tvSubtitle.setText(context.getString(R.string.shelf_add_sheet_subtitle, displayTitle));
            }
            tvSubtitle.setTextColor(palette.textSecondary);
        }

        View dividerTop = view.findViewById(R.id.divider_add_shelf_top);
        if (dividerTop != null) dividerTop.setBackgroundColor(palette.divider);
        View dividerBottom = view.findViewById(R.id.divider_add_shelf_bottom);
        if (dividerBottom != null) dividerBottom.setBackgroundColor(palette.divider);

        LinearLayout container = view.findViewById(R.id.container_shelf_options);
        container.removeAllViews();

        Button btnConfirm = view.findViewById(R.id.btn_dialog_add_confirm);
        Button btnCancel = view.findViewById(R.id.btn_dialog_add_cancel);
        if (btnCancel != null) {
            btnCancel.setTextColor(palette.textSecondary);
        }

        if (shelves.isEmpty()) {
            TextView emptyTv = new TextView(context);
            emptyTv.setText(R.string.shelf_empty_hint);
            emptyTv.setTextColor(palette.textSecondary);
            emptyTv.setPadding(0, dpToPx(context, 16), 0, dpToPx(context, 16));
            container.addView(emptyTv);
            if (btnConfirm != null) {
                btnConfirm.setEnabled(false);
                btnConfirm.setAlpha(0.45f);
            }
        } else {
            final String[] selectedShelfId = new String[]{
                    (currentOwnedShelf != null)
                            ? currentOwnedShelf.getId()
                            : (shelves.size() == 1 ? shelves.get(0).getId() : null)
            };
            final List<ShelfRowHolder> rowHolders = new ArrayList<>();

            Runnable refreshSelectionUi = () -> {
                for (ShelfRowHolder holder : rowHolders) {
                    boolean isSelected = holder.shelfId.equals(selectedShelfId[0]);
                    holder.radioButton.setChecked(isSelected);
                    holder.radioButton.setButtonTintList(ColorStateList.valueOf(isSelected ? palette.accent : palette.textSecondary));
                    holder.icon.setImageTintList(ColorStateList.valueOf(isSelected ? palette.accent : palette.textSecondary));
                    holder.title.setTextColor(isSelected ? palette.accent : palette.primaryText);
                }
                if (btnConfirm != null) {
                    boolean hasTarget = selectedShelfId[0] != null;
                    boolean isSameAsCurrent = currentOwnedShelf != null && currentOwnedShelf.getId().equals(selectedShelfId[0]);
                    boolean canConfirm = hasTarget && !isSameAsCurrent;
                    btnConfirm.setText(currentOwnedShelf != null ? R.string.shelf_confirm_move : R.string.shelf_confirm_add);
                    btnConfirm.setEnabled(canConfirm);
                    btnConfirm.setAlpha(canConfirm ? 1.0f : 0.45f);
                    btnConfirm.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
                    btnConfirm.setTextColor(palette.isDark ? Color.BLACK : Color.WHITE);
                }
            };

            for (Shelf shelf : shelves) {
                boolean isCurrentShelf = currentOwnedShelf != null && shelf.getId().equals(currentOwnedShelf.getId());

                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dpToPx(context, 48));
                row.setPadding(0, dpToPx(context, 8), 0, dpToPx(context, 8));
                row.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                RadioButton rb = new RadioButton(context);
                rb.setClickable(false);
                rb.setFocusable(false);
                row.addView(rb);

                ImageView ivFolder = new ImageView(context);
                LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dpToPx(context, 20), dpToPx(context, 20));
                ivLp.setMarginStart(dpToPx(context, 6));
                ivFolder.setLayoutParams(ivLp);
                ivFolder.setImageResource(R.drawable.ic_folder_open);
                row.addView(ivFolder);

                LinearLayout textCol = new LinearLayout(context);
                textCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                colLp.setMarginStart(dpToPx(context, 8));
                textCol.setLayoutParams(colLp);

                TextView tvName = new TextView(context);
                tvName.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                tvName.setText(shelf.getName());
                tvName.setTextSize(14f);
                tvName.setSingleLine(true);
                tvName.setMaxLines(1);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                textCol.addView(tvName);

                String notePreview = shelf.getShelfNote().getSingleLinePlainText();
                if (!notePreview.isEmpty()) {
                    TextView tvNote = new TextView(context);
                    LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    noteLp.topMargin = dpToPx(context, 2);
                    tvNote.setLayoutParams(noteLp);
                    tvNote.setText(notePreview);
                    tvNote.setTextSize(11.5f);
                    tvNote.setTextColor(palette.textSecondary);
                    tvNote.setSingleLine(true);
                    tvNote.setMaxLines(1);
                    tvNote.setEllipsize(TextUtils.TruncateAt.END);
                    textCol.addView(tvNote);
                }

                row.addView(textCol);

                if (isCurrentShelf) {
                    TextView tvTag = new TextView(context);
                    LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    tagLp.setMarginStart(dpToPx(context, 8));
                    tvTag.setLayoutParams(tagLp);
                    tvTag.setText(R.string.shelf_current_badge);
                    tvTag.setTextSize(11f);
                    tvTag.setTextColor(palette.textMuted);
                    row.addView(tvTag);
                }

                row.setClickable(true);
                row.setFocusable(true);
                row.setOnClickListener(v -> {
                    selectedShelfId[0] = shelf.getId();
                    refreshSelectionUi.run();
                });

                container.addView(row);
                rowHolders.add(new ShelfRowHolder(shelf.getId(), rb, ivFolder, tvName));
            }

            refreshSelectionUi.run();

            if (btnConfirm != null) {
                btnConfirm.setOnClickListener(v -> {
                    String targetShelfId = selectedShelfId[0];
                    if (targetShelfId == null) {
                        Toast.makeText(context, R.string.shelf_select_target_toast, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Shelf targetShelf = sm.getShelfById(targetShelfId);
                    if (targetShelf == null) {
                        Toast.makeText(context, R.string.shelf_target_not_found_toast, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    onConfirmed.accept(dialog, targetShelf);
                });
            }
        }

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }
        dialog.show();
    }

    /**
     * 统一的 AO3 作品卡片“加入书架”流程：
     * 1. 已在书架中 -> 同步状态并提示；
     * 2. 若仅 1 个书架 -> 不弹窗询问，直接进入收纳/下载流程；
     * 3. 若存在多个书架 -> 先弹出“加入书架”底部抽屉让用户选择目标书架，确认后再下载入架。
     */
    public static void addAo3WorkToShelf(
            @Nullable Context context,
            @Nullable Ao3WorkItem work,
            @Nullable Runnable onStateChanged
    ) {
        addAo3WorkToShelfInternal(context, work, onStateChanged, false, false);
    }

    /**
     * 统一的 AO3 作品“立即阅读，并加入书架”流程：
     * 若已在书架中直接打开阅读器；否则加入书架（本地已存在则直接入架，否则下载入架）并在成功后打开阅读器。
     */
    public static void downloadAndAddToShelfAndOpenAo3Work(
            @Nullable Context context,
            @Nullable Ao3WorkItem work,
            @Nullable Runnable onStateChanged
    ) {
        if (context == null || work == null) return;
        if (Ao3AdultWarningHelper.shouldWarnForWork(context, work)) {
            AlertDialog dialog = Ao3AdultWarningHelper.showWarningDialog(
                    context,
                    null,
                    () -> addAo3WorkToShelfInternal(context, work, onStateChanged, true, true),
                    null
            );
            if (dialog != null) {
                return;
            }
        }
        addAo3WorkToShelfInternal(
                context,
                work,
                onStateChanged,
                true,
                Ao3AdultWarningHelper.isSessionAdultWarningConfirmed()
        );
    }

    private static void addAo3WorkToShelfInternal(
            @Nullable Context context,
            @Nullable Ao3WorkItem work,
            @Nullable Runnable onStateChanged,
            boolean openAfterAdd,
            boolean adultWarningConfirmed
    ) {
        if (context == null || work == null) return;

        String safeTitle = resolveSafeWorkTitle(context, work);
        ShelfManager shelfManager = ShelfManager.getInstance(context);
        if (openAfterAdd) {
            ShelfBook inShelfBook = shelfManager.findBookByAo3WorkId(work.getId());
            if (inShelfBook != null) {
                if (!work.isInShelf()) {
                    work.setInShelf(true);
                    if (onStateChanged != null) onStateChanged.run();
                }
                if (adultWarningConfirmed) {
                    launchReaderActivity(context, null, inShelfBook, true);
                } else {
                    openBookInReader(context, inShelfBook);
                }
                return;
            }
        } else if (notifyIfAo3WorkAlreadyInShelf(context, shelfManager, work, safeTitle, onStateChanged)) {
            return;
        }

        File existingFile = Ao3DataManager.findDownloadedWorkFile(context, work);
        boolean hasLocalFile = existingFile != null && existingFile.exists() && existingFile.length() > 0;
        if (!hasLocalFile && hasActiveGlobalMissionWithToast(context)) {
            return;
        }

        List<Shelf> shelves = shelfManager.getAllShelves();
        if (resolveAddShelfAction(false, shelves.size()) == AddShelfAction.DIRECT_TO_ONLY_SHELF) {
            executeAddAo3WorkToShelf(context, work, shelves.get(0), onStateChanged, openAfterAdd, adultWarningConfirmed);
            return;
        }

        showShelfSelectionBottomSheet(context, safeTitle, shelves, null, (dialog, targetShelf) -> {
            dialog.dismiss();
            executeAddAo3WorkToShelf(context, work, targetShelf, onStateChanged, openAfterAdd, adultWarningConfirmed);
        });
    }

    private static void executeAddAo3WorkToShelf(
            @NonNull Context context,
            @NonNull Ao3WorkItem work,
            @NonNull Shelf targetShelf,
            @Nullable Runnable onStateChanged,
            boolean openAfterAdd,
            boolean adultWarningConfirmed
    ) {
        String safeTitle = resolveSafeWorkTitle(context, work);
        ShelfManager shelfManager = ShelfManager.getInstance(context);
        if (openAfterAdd) {
            ShelfBook inShelfBook = shelfManager.findBookByAo3WorkId(work.getId());
            if (inShelfBook != null) {
                if (!work.isInShelf()) {
                    work.setInShelf(true);
                    if (onStateChanged != null) onStateChanged.run();
                }
                if (adultWarningConfirmed) {
                    launchReaderActivity(context, null, inShelfBook, true);
                } else {
                    openBookInReader(context, inShelfBook);
                }
                return;
            }
        } else if (notifyIfAo3WorkAlreadyInShelf(context, shelfManager, work, safeTitle, onStateChanged)) {
            return;
        }

        Shelf validTarget = shelfManager.getShelfById(targetShelf.getId());
        if (validTarget == null) {
            Toast.makeText(context, R.string.shelf_target_not_found_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        // 1. 若本地已存在离线文件（如先前通过“立即阅读”下载过），直接加入所选书架，零网络等待
        File existingFile = Ao3DataManager.findDownloadedWorkFile(context, work);
        if (existingFile != null && existingFile.exists() && existingFile.length() > 0) {
            try {
                ShelfBook shelfBook = buildAo3ShelfBook(context, existingFile, work);
                boolean added = shelfManager.addBookToShelf(validTarget.getId(), shelfBook);
                if (added || shelfManager.isAo3WorkInShelf(work.getId()) || shelfManager.isBookInAnyShelf(existingFile.getAbsolutePath())) {
                    work.setInShelf(true);
                    if (onStateChanged != null) onStateChanged.run();
                    if (added) {
                        Toast.makeText(context, context.getString(R.string.book_added_to_shelf_toast, safeTitle, validTarget.getName()), Toast.LENGTH_SHORT).show();
                    } else if (!openAfterAdd) {
                        Shelf actualShelf = shelfManager.getShelfByAo3WorkId(work.getId());
                        if (actualShelf == null) {
                            actualShelf = shelfManager.getShelfForBook(existingFile.getAbsolutePath());
                        }
                        String msg = (actualShelf != null)
                                ? context.getString(R.string.book_already_in_shelf_named_toast, safeTitle, actualShelf.getName())
                                : context.getString(R.string.book_already_in_shelf_toast, safeTitle);
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                    }
                    if (openAfterAdd) {
                        if (adultWarningConfirmed) {
                            launchReaderActivity(context, validTarget.getId(), shelfBook, true);
                        } else {
                            openBookInReader(context, validTarget.getId(), shelfBook);
                        }
                    }
                    return;
                }
            } catch (Exception e) {
                io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                        io.github.lecret4.zreader.common.text.UiText.res(R.string.error_src_add_to_shelf),
                        io.github.lecret4.zreader.common.text.UiText.res(R.string.error_msg_add_local_work_failed),
                        e);
            }
        }

        // 2. 本地不存在，启动全局 ProgressVisualMission 追踪下载进度并在成功后收纳至所选书架
        if (hasActiveGlobalMissionWithToast(context)) {
            return;
        }

        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission mission = (pvm != null)
                ? pvm.startGlobal(io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_title_download_to_shelf, safeTitle))
                : null;
        if (mission != null) {
            mission.onRetry(() -> executeAddAo3WorkToShelf(context, work, validTarget, onStateChanged, openAfterAdd, adultWarningConfirmed));
        }

        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        Ao3DataManager.getInstance(context).downloadWorkToShelf(work, validTarget.getId(), mission, new Ao3ApiService.Callback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                runOnMainThread(() -> {
                    work.setInShelf(true);
                    if (mission != null) {
                        mission.end(
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_end_added_to_shelf),
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_status_completed));
                    }
                    if (onStateChanged != null) {
                        onStateChanged.run();
                    }
                    Toast.makeText(context, context.getString(R.string.book_added_to_shelf_toast, safeTitle, validTarget.getName()), Toast.LENGTH_SHORT).show();
                    if (openAfterAdd) {
                        ShelfBook addedBook = shelfManager.findBookByAo3WorkId(work.getId());
                        if (addedBook != null) {
                            if (adultWarningConfirmed) {
                                launchReaderActivity(context, validTarget.getId(), addedBook, true);
                            } else {
                                openBookInReader(context, validTarget.getId(), addedBook);
                            }
                        } else {
                            File downloadedFile = Ao3DataManager.findDownloadedWorkFile(context, work);
                            if (downloadedFile != null && downloadedFile.exists()) {
                                ShelfBook tempBook = buildAo3ShelfBook(context, downloadedFile, work);
                                if (adultWarningConfirmed) {
                                    launchReaderActivity(context, validTarget.getId(), tempBook, true);
                                } else {
                                    openBookInReader(context, validTarget.getId(), tempBook);
                                }
                            }
                        }
                    }
                });
            }

            @Override
            public void onError(Throwable error) {
                runOnMainThread(() -> {
                    String msg = (error != null && error.getMessage() != null) ? error.getMessage() : context.getString(R.string.common_network_error);
                    if (mission != null) {
                        mission.error(
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.book_add_failed_toast),
                                io.github.lecret4.zreader.common.text.UiText.raw(msg));
                    }
                    if (onStateChanged != null) {
                        onStateChanged.run();
                    }
                    Toast.makeText(context, context.getString(R.string.book_add_failed_reason_toast, msg), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    /**
     * 基于已落盘的 AO3 作品文件与卡片摘要构建书架书籍实体，并补全头部元数据与既有阅读进度
     */
    @NonNull
    public static ShelfBook buildAo3ShelfBook(
            @Nullable Context context,
            @NonNull File targetFile,
            @NonNull Ao3WorkItem work
    ) {
        ShelfBook shelfBook = new ShelfBook(targetFile.getAbsolutePath(), targetFile.getName());
        applyAo3WorkMetadata(shelfBook, work);
        Ao3Utils.invalidateCacheForFile(targetFile);
        Ao3Utils.Ao3WorkMetadata parsedMeta = Ao3Utils.extractMetadata(targetFile);
        if (parsedMeta != null && parsedMeta.isValid()) {
            shelfBook.applyMetadata(parsedMeta);
        }
        if (context != null) {
            ReadingProgress storedProgress = ReadingProgressManager.getInstance(context)
                    .getProgress(targetFile.getAbsolutePath());
            if (storedProgress != null) {
                shelfBook.setReadingProgress(storedProgress);
            }
        }
        return shelfBook;
    }

    private static boolean notifyIfAo3WorkAlreadyInShelf(
            @NonNull Context context,
            @NonNull ShelfManager shelfManager,
            @NonNull Ao3WorkItem work,
            @NonNull String safeTitle,
            @Nullable Runnable onStateChanged
    ) {
        if (!work.isInShelf() && !shelfManager.isAo3WorkInShelf(work.getId())) {
            return false;
        }
        if (!work.isInShelf()) {
            work.setInShelf(true);
            if (onStateChanged != null) onStateChanged.run();
        }
        Toast.makeText(context, context.getString(R.string.book_already_in_shelf_toast, safeTitle), Toast.LENGTH_SHORT).show();
        return true;
    }

    private static boolean hasActiveGlobalMissionWithToast(@NonNull Context context) {
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission runningGlobal = (pvm != null) ? pvm.getActiveGlobalMission() : null;
        if (runningGlobal != null && runningGlobal.isRunning()) {
            Toast.makeText(context, R.string.common_busy_task_toast, Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }

    @NonNull
    private static String resolveSafeWorkTitle(@NonNull Context context, @NonNull Ao3WorkItem work) {
        String title = work.getTitle();
        return (title != null && !title.trim().isEmpty()) ? title.trim() : context.getString(R.string.common_work_fallback);
    }

    /**
     * 打开阅读书籍（指定书架 ID，统一支持 ShelfBook 与 FootprintBook）
     * 访问时间与足迹入队由 ReaderActivity 成功加载文档后再记录，避免损坏/缺失文件污染足迹或重复落盘。
     */
    public static void openBookInReader(Context context, String shelfId, IBookItem book) {
        if (context == null || book == null) return;

        String uriStr = book.getUri();
        if (uriStr != null && uriStr.trim().startsWith("content://")
                && !FootprintActionHelper.isBookFileAccessible(context, uriStr)) {
            Toast.makeText(context, R.string.book_uri_permission_expired_toast, Toast.LENGTH_LONG).show();
            return;
        }

        String resolvedShelfId = resolveShelfId(context, shelfId, book);
        if (Ao3AdultWarningHelper.shouldWarnForBook(context, book)) {
            AlertDialog dialog = Ao3AdultWarningHelper.showWarningDialog(
                    context,
                    null,
                    () -> launchReaderActivity(context, resolvedShelfId, book, true),
                    null
            );
            if (dialog != null) {
                return;
            }
            launchReaderActivity(context, resolvedShelfId, book, Ao3AdultWarningHelper.isSessionAdultWarningConfirmed());
            return;
        }
        launchReaderActivity(context, resolvedShelfId, book, Ao3AdultWarningHelper.isSessionAdultWarningConfirmed());
    }

    @Nullable
    private static String resolveShelfId(@NonNull Context context, @Nullable String shelfId, @NonNull IBookItem book) {
        if (shelfId != null && !shelfId.trim().isEmpty()) {
            return shelfId;
        }
        if (book.getUri() != null) {
            Shelf shelf = ShelfManager.getInstance(context).getShelfForBook(book.getUri());
            if (shelf != null) {
                return shelf.getId();
            }
        }
        return shelfId;
    }

    private static void launchReaderActivity(
            @NonNull Context context,
            @Nullable String shelfId,
            @NonNull IBookItem book,
            boolean adultWarningConfirmed
    ) {
        String resolvedShelfId = resolveShelfId(context, shelfId, book);
        Intent intent = new Intent(context, ReaderActivity.class);
        intent.putExtra(ReaderActivity.EXTRA_BOOK_ITEM, book);
        intent.putExtra(ReaderActivity.EXTRA_FILE_URI, book.getUri());
        intent.putExtra(ReaderActivity.EXTRA_FILE_TITLE, book.getDisplayTitle());
        intent.putExtra(ReaderActivity.EXTRA_ADULT_WARNING_CONFIRMED, adultWarningConfirmed);
        if (resolvedShelfId != null && !resolvedShelfId.trim().isEmpty()) {
            intent.putExtra(ReaderActivity.EXTRA_SHELF_ID, resolvedShelfId);
        }
        context.startActivity(intent);
    }

    public static void openBookInReader(Context context, ShelfBook book) {
        openBookInReader(context, null, (IBookItem) book);
    }

    /**
     * 将 AO3WorkItem 元数据同步填充到 ShelfBook 实体上
     */
    public static void applyAo3WorkMetadata(@Nullable ShelfBook book, @Nullable Ao3WorkItem work) {
        if (book == null || work == null) return;
        if (work.getId() != null && !work.getId().trim().isEmpty()) {
            book.setAo3BindInfo(new AO3BindInfo(work.getId().trim()));
        }
        book.setAo3Title(work.getTitle());
        book.setAo3Author(work.getAuthor());
        book.setAo3Chapters(work.getChapterProgress());
        book.setAo3Rating(work.getRating() != null ? work.getRating().name() : null);
        book.setAo3Category(work.getCategory());
        book.setAo3Warning(work.getWarning() != null ? work.getWarning().name() : null);
        book.setAo3Completed(work.isCompleted());
    }

    /**
     * 统一的 AO3 作品“立即阅读 / 重新下载并阅读”流程（与 AO3 卡片点击“立即阅读”完全一致）：
     * 1. 已在书架中 -> 直接以书架书籍打开；
     * 2. 本地已有离线文件（且允许复用） -> 直接打开；
     * 3. 否则通过全局 ProgressVisualMission 下载后打开阅读器。
     */
    public static void downloadAndOpenAo3Work(
            @NonNull Context context,
            @NonNull Ao3WorkItem work,
            boolean checkExistingLocalFile,
            @Nullable Consumer<File> beforeOpenCallback,
            @Nullable Runnable onStateChanged
    ) {
        if (Ao3AdultWarningHelper.shouldWarnForWork(context, work)) {
            AlertDialog dialog = Ao3AdultWarningHelper.showWarningDialog(
                    context,
                    null,
                    () -> executeDownloadAndOpenAo3Work(
                            context, work, checkExistingLocalFile, beforeOpenCallback, onStateChanged, true
                    ),
                    null
            );
            if (dialog != null) {
                return;
            }
        }
        executeDownloadAndOpenAo3Work(
                context, work, checkExistingLocalFile, beforeOpenCallback, onStateChanged,
                Ao3AdultWarningHelper.isSessionAdultWarningConfirmed()
        );
    }

    private static void executeDownloadAndOpenAo3Work(
            @NonNull Context context,
            @NonNull Ao3WorkItem work,
            boolean checkExistingLocalFile,
            @Nullable Consumer<File> beforeOpenCallback,
            @Nullable Runnable onStateChanged,
            boolean adultWarningConfirmed
    ) {
        ShelfManager shelfManager = ShelfManager.getInstance(context);
        ShelfBook inShelfBook = shelfManager.findBookByAo3WorkId(work.getId());
        if (inShelfBook != null) {
            if (adultWarningConfirmed) {
                launchReaderActivity(context, null, inShelfBook, true);
            } else {
                openBookInReader(context, inShelfBook);
            }
            return;
        }

        if (checkExistingLocalFile) {
            File existingFile = Ao3DataManager.findDownloadedWorkFile(context, work);
            if (existingFile != null && existingFile.exists() && existingFile.length() > 0) {
                ShelfBook tempBook = new ShelfBook(existingFile.getAbsolutePath(), existingFile.getName());
                applyAo3WorkMetadata(tempBook, work);
                if (beforeOpenCallback != null) {
                    beforeOpenCallback.accept(existingFile);
                }
                if (adultWarningConfirmed) {
                    launchReaderActivity(context, null, tempBook, true);
                } else {
                    openBookInReader(context, tempBook);
                }
                return;
            }
        }

        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        ProgressVisualMission runningGlobal = (pvm != null) ? pvm.getActiveGlobalMission() : null;
        if (runningGlobal != null && runningGlobal.isRunning()) {
            Toast.makeText(context, R.string.common_busy_task_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        String safeTitle = (work.getTitle() != null && !work.getTitle().trim().isEmpty())
                ? work.getTitle()
                : context.getString(R.string.common_work_fallback);
        ProgressVisualMission mission = (pvm != null)
                ? pvm.startGlobal(io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_title_prepare_reading, safeTitle))
                : null;
        if (mission != null) {
            mission.onRetry(() -> executeDownloadAndOpenAo3Work(
                    context, work, checkExistingLocalFile, beforeOpenCallback, onStateChanged, adultWarningConfirmed
            ));
        }

        Ao3CloudflareSolver.setActivity(Ao3CloudflareSolver.findActivity(context));
        Ao3DataManager.getInstance(context).downloadWork(work, mission, new Ao3ApiService.Callback<File>() {
            @Override
            public void onSuccess(File file) {
                runOnMainThread(() -> {
                    if (mission != null) {
                        mission.end(
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_end_work_ready),
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_status_completed));
                    }
                    if (onStateChanged != null) {
                        onStateChanged.run();
                    }

                    if (file != null && file.exists()) {
                        if (beforeOpenCallback != null) {
                            beforeOpenCallback.accept(file);
                        }
                        if (context instanceof Activity) {
                            Activity act = (Activity) context;
                            if (act.isFinishing() || act.isDestroyed()) {
                                return;
                            }
                        }
                        ShelfBook tempBook = new ShelfBook(file.getAbsolutePath(), file.getName());
                        applyAo3WorkMetadata(tempBook, work);
                        if (adultWarningConfirmed) {
                            launchReaderActivity(context, null, tempBook, true);
                        } else {
                            openBookInReader(context, tempBook);
                        }
                    }
                });
            }

            @Override
            public void onError(Throwable error) {
                runOnMainThread(() -> {
                    String errMsg = (error != null && error.getMessage() != null)
                            ? error.getMessage()
                            : context.getString(R.string.common_network_error);
                    if (mission != null) {
                        mission.error(
                                io.github.lecret4.zreader.common.text.UiText.res(R.string.progress_err_prepare_reading_failed),
                                io.github.lecret4.zreader.common.text.UiText.raw(errMsg));
                    }
                    if (onStateChanged != null) {
                        onStateChanged.run();
                    }
                    Toast.makeText(context, context.getString(R.string.book_download_failed_reason_toast, errMsg), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private static void runOnMainThread(@NonNull Runnable action) {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null && Looper.myLooper() != mainLooper) {
                new Handler(mainLooper).post(action);
                return;
            }
        } catch (Throwable ignored) {
        }
        action.run();
    }

    private static int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
