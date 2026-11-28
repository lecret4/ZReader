package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.helper.AppCacheDataHelper;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.AO3BindInfo;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 应用缓存 - 未在书架作品卡片视图模板 (OrphanWorksViewTemplate)
 * 现代极简风格：极简文件项列表与小圆角方框操作按键，100% 映射调色盘。
 */
public class OrphanWorksViewTemplate extends ViewTemplate {

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    @Override
    public ViewType getViewType() {
        return ViewType.ORPHAN_WORKS;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        root.setTag("orphan_works_root");

        // 1. 顶栏：左侧标题与指标
        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.VERTICAL);
        headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView tvTitle = new TextView(context);
        tvTitle.setText(R.string.settings_orphan_works_title);
        tvTitle.setTextSize(14.5f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTag("tv_title");
        headerRow.addView(tvTitle);

        TextView tvMetric = new TextView(context);
        tvMetric.setText(context.getResources().getQuantityString(
                R.plurals.cache_metric_works_size, 0, 0, context.getString(R.string.settings_cache_zero_kb)));
        tvMetric.setTextSize(12.5f);
        LinearLayout.LayoutParams metricParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metricParams.topMargin = (int) (3 * density);
        tvMetric.setLayoutParams(metricParams);
        tvMetric.setTag("tv_metric");
        headerRow.addView(tvMetric);

        root.addView(headerRow);

        // 2. 空状态提示文案
        TextView tvEmpty = new TextView(context);
        tvEmpty.setText(R.string.settings_orphan_works_empty);
        tvEmpty.setTextSize(12.5f);
        tvEmpty.setGravity(Gravity.CENTER);
        int padEmpty = (int) (14 * density);
        tvEmpty.setPadding(0, padEmpty, 0, padEmpty);
        tvEmpty.setTag("tv_empty");
        root.addView(tvEmpty);

        // 3. 文件项列表容器
        LinearLayout listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        listParams.topMargin = (int) (10 * density);
        listContainer.setLayoutParams(listParams);
        listContainer.setTag("list_container");
        listContainer.setVisibility(View.GONE);
        root.addView(listContainer);

        // 4. 底部批量操作行
        LinearLayout bottomActionsRow = new LinearLayout(context);
        bottomActionsRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomActionsRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bottomParams.topMargin = (int) (10 * density);
        bottomActionsRow.setLayoutParams(bottomParams);
        bottomActionsRow.setTag("bottom_actions_row");
        bottomActionsRow.setVisibility(View.GONE);

        TextView btnClaimAll = new TextView(context);
        btnClaimAll.setText(R.string.settings_orphan_btn_claim_all);
        btnClaimAll.setTextSize(12.5f);
        btnClaimAll.setGravity(Gravity.CENTER);
        int padH = (int) (12 * density);
        int padV = (int) (6 * density);
        btnClaimAll.setPadding(padH, padV, padH, padV);
        btnClaimAll.setClickable(true);
        btnClaimAll.setFocusable(true);
        btnClaimAll.setTag("btn_claim_all");
        btnClaimAll.setOnClickListener(v -> handleClaimAll(context, root));
        bottomActionsRow.addView(btnClaimAll);

        TextView btnClearAll = new TextView(context);
        btnClearAll.setText(R.string.common_clear);
        btnClearAll.setTextSize(12.5f);
        btnClearAll.setGravity(Gravity.CENTER);
        btnClearAll.setPadding(padH, padV, padH, padV);
        btnClearAll.setClickable(true);
        btnClearAll.setFocusable(true);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        clearParams.setMarginStart((int) (8 * density));
        btnClearAll.setLayoutParams(clearParams);
        btnClearAll.setTag("btn_clear_all");
        btnClearAll.setOnClickListener(v -> handleClearAll(context, root));
        bottomActionsRow.addView(btnClearAll);

        root.addView(bottomActionsRow);

        AppCacheDataHelper.OnAppCacheChangeListener listener = () -> refreshDataAsync(root, context);
        AppCacheDataHelper.registerChangeListener(listener);

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                AppCacheDataHelper.registerChangeListener(listener);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                AppCacheDataHelper.unregisterChangeListener(listener);
            }
        });

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);
        refreshDataAsync(root, context);

        return root;
    }

    private void refreshDataAsync(View root, Context context) {
        if (root == null || context == null) return;

        ioExecutor.execute(() -> {
            List<File> files = AppCacheDataHelper.getOrphanWorks(context);
            long totalBytes = 0;
            for (File f : files) {
                if (f != null && f.isFile()) {
                    totalBytes += f.length();
                }
            }
            final long finalBytes = totalBytes;
            root.post(() -> renderOrphanList(root, context, files, finalBytes));
        });
    }

    private void renderOrphanList(View root, Context context, List<File> files, long totalBytes) {
        if (root == null || context == null) return;
        float density = context.getResources().getDisplayMetrics().density;

        TextView tvMetric = root.findViewWithTag("tv_metric");
        TextView tvEmpty = root.findViewWithTag("tv_empty");
        LinearLayout listContainer = root.findViewWithTag("list_container");
        LinearLayout bottomActionsRow = root.findViewWithTag("bottom_actions_row");

        if (files == null || files.isEmpty()) {
            if (tvMetric != null) {
                tvMetric.setText(context.getResources().getQuantityString(
                        R.plurals.cache_metric_works_size, 0, 0, context.getString(R.string.settings_cache_zero_kb)));
            }
            if (tvEmpty != null) tvEmpty.setVisibility(View.VISIBLE);
            if (listContainer != null) {
                listContainer.removeAllViews();
                listContainer.setVisibility(View.GONE);
            }
            if (bottomActionsRow != null) {
                bottomActionsRow.setVisibility(View.GONE);
            }
            return;
        }

        if (tvMetric != null) {
            int count = files.size();
            tvMetric.setText(context.getResources().getQuantityString(
                    R.plurals.cache_metric_works_size, count, count, AppCacheDataHelper.formatFileSize(totalBytes)));
        }
        if (tvEmpty != null) {
            tvEmpty.setVisibility(View.GONE);
        }
        if (bottomActionsRow != null) {
            bottomActionsRow.setVisibility(View.VISIBLE);
        }

        if (listContainer != null) {
            listContainer.removeAllViews();
            listContainer.setVisibility(View.VISIBLE);

            for (File file : files) {
                final String fileName = file.getName();

                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                rowParams.bottomMargin = (int) (6 * density);
                row.setLayoutParams(rowParams);
                int padH = (int) (10 * density);
                int padV = (int) (8 * density);
                row.setPadding(padH, padV, padH, padV);
                row.setTag("orphan_item_row");

                // 左侧信息容器
                LinearLayout infoCol = new LinearLayout(context);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                colParams.setMarginEnd((int) (8 * density));
                infoCol.setLayoutParams(colParams);

                TextView tvName = new TextView(context);
                tvName.setText(fileName);
                tvName.setTextSize(12.5f);
                tvName.setSingleLine(true);
                tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tvName.setTag("item_title");
                infoCol.addView(tvName);

                TextView tvSize = new TextView(context);
                tvSize.setText(AppCacheDataHelper.formatFileSize(file.length()));
                tvSize.setTextSize(11f);
                LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                sizeParams.topMargin = (int) (2 * density);
                tvSize.setLayoutParams(sizeParams);
                tvSize.setTag("item_size");
                infoCol.addView(tvSize);

                row.addView(infoCol);

                // 右侧小圆角方框操作组
                LinearLayout btnGroup = new LinearLayout(context);
                btnGroup.setOrientation(LinearLayout.HORIZONTAL);
                btnGroup.setGravity(Gravity.CENTER_VERTICAL);

                TextView btnAdd = new TextView(context);
                btnAdd.setText(R.string.settings_orphan_btn_add);
                btnAdd.setTextSize(11.5f);
                btnAdd.setGravity(Gravity.CENTER);
                int padHBtn = (int) (8 * density);
                int padVBtn = (int) (4 * density);
                btnAdd.setPadding(padHBtn, padVBtn, padHBtn, padVBtn);
                btnAdd.setClickable(true);
                btnAdd.setFocusable(true);
                btnAdd.setTag("btn_add_shelf");
                btnAdd.setOnClickListener(v -> handleAddToShelf(context, root, file, fileName));
                btnGroup.addView(btnAdd);

                TextView btnDelete = new TextView(context);
                btnDelete.setText(R.string.common_delete);
                btnDelete.setTextSize(11.5f);
                btnDelete.setGravity(Gravity.CENTER);
                btnDelete.setPadding(padHBtn, padVBtn, padHBtn, padVBtn);
                btnDelete.setClickable(true);
                btnDelete.setFocusable(true);
                LinearLayout.LayoutParams delParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                delParams.setMarginStart((int) (6 * density));
                btnDelete.setLayoutParams(delParams);
                btnDelete.setTag("btn_delete_file");
                btnDelete.setOnClickListener(v -> handleDeleteFile(context, root, file, fileName));
                btnGroup.addView(btnDelete);

                row.addView(btnGroup);
                listContainer.addView(row);
            }
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);
    }

    private interface OnTargetShelfChosen {
        void onChosen(@NonNull Shelf target);
    }

    private void selectTargetShelf(@NonNull Context context, @NonNull OnTargetShelfChosen callback) {
        ShelfManager sm = ShelfManager.getInstance(context);
        List<Shelf> shelves = sm.getAllShelves();

        if (shelves.isEmpty()) {
            Toast.makeText(context, R.string.settings_orphan_no_shelf_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        if (shelves.size() == 1) {
            callback.onChosen(shelves.get(0));
            return;
        }

        String[] shelfNames = new String[shelves.size()];
        for (int i = 0; i < shelves.size(); i++) {
            shelfNames[i] = shelves.get(i).getName();
        }

        new ZReaderSelectionDialog.Builder(context)
                .setTitle(R.string.settings_orphan_select_shelf_title)
                .setItems(shelfNames, 0, (dialog, which, label) -> {
                    if (which >= 0 && which < shelves.size()) {
                        callback.onChosen(shelves.get(which));
                    }
                })
                .show();
    }

    @NonNull
    private static ShelfBook buildShelfBookFromFile(@NonNull File file, @NonNull String fileName) {
        String format = FileUtils.getFileFormat(fileName);
        ShelfBook book = new ShelfBook(file.getAbsolutePath(), fileName, format);
        String workId = Ao3DataManager.extractWorkIdFromFile(file);
        if (workId != null && !workId.isEmpty()) {
            book.setAo3BindInfo(new AO3BindInfo(workId));
        }
        return book;
    }

    private void handleAddToShelf(Context context, View root, File file, String fileName) {
        selectTargetShelf(context, target -> addFileToShelf(context, root, file, fileName, target));
    }

    private void addFileToShelf(Context context, View root, File file, String fileName, Shelf target) {
        ShelfManager sm = ShelfManager.getInstance(context);
        ShelfBook book = buildShelfBookFromFile(file, fileName);
        String workId = book.getAo3BindInfo() != null ? book.getAo3BindInfo().getWorkId() : null;

        boolean added = sm.addBookToShelf(target.getId(), book);
        if (added) {
            Toast.makeText(context, context.getString(R.string.settings_orphan_added_toast, target.getName()), Toast.LENGTH_SHORT).show();
        } else {
            Shelf existing = sm.getShelfForBook(book.getUri());
            if (existing == null && workId != null && !workId.isEmpty()) {
                existing = sm.getShelfByAo3WorkId(workId);
            }
            String shelfName = (existing != null) ? existing.getName() : target.getName();
            Toast.makeText(context, context.getString(R.string.settings_orphan_already_in_shelf_toast, shelfName), Toast.LENGTH_SHORT).show();
        }
        refreshDataAsync(root, context);
        AppCacheDataHelper.notifyAppCacheChanged();
    }

    private void handleDeleteFile(Context context, View root, File file, String fileName) {
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(R.string.settings_orphan_delete_file_title)
                .setMessage(context.getString(R.string.settings_orphan_delete_file_msg, fileName))
                .setDangerous(true)
                .setPositiveButton(R.string.common_delete, dialog -> {
                    IStorageService storage = StorageManager.getInstance(context);
                    String workId = Ao3Utils.extractWorkId(file);
                    String absPath = file.getAbsolutePath();
                    boolean deleted = storage.deleteWorksFile(file);

                    cleanupDeletedOrphanFileResiduals(context, storage, absPath, workId, fileName);

                    if (deleted) {
                        Toast.makeText(context, context.getString(R.string.settings_orphan_delete_success_toast, fileName), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(context, R.string.settings_orphan_delete_failed_toast, Toast.LENGTH_SHORT).show();
                    }
                    refreshDataAsync(root, context);
                    AppCacheDataHelper.notifyAppCacheChanged();
                })
                .show();
    }

    private void handleClaimAll(Context context, View root) {
        selectTargetShelf(context, target -> claimAllToShelf(context, root, target));
    }

    private void claimAllToShelf(Context context, View root, Shelf target) {
        ShelfManager sm = ShelfManager.getInstance(context);
        ioExecutor.execute(() -> {
            List<File> files = AppCacheDataHelper.getOrphanWorks(context);
            if (files.isEmpty()) return;

            int count = 0;
            for (File file : files) {
                ShelfBook book = buildShelfBookFromFile(file, file.getName());
                if (sm.addBookToShelf(target.getId(), book)) {
                    count++;
                }
            }
            final int addedCount = count;
            root.post(() -> {
                Toast.makeText(context, context.getResources().getQuantityString(
                        R.plurals.settings_orphan_claimed_all_toast, addedCount, addedCount, target.getName()), Toast.LENGTH_SHORT).show();
                refreshDataAsync(root, context);
                AppCacheDataHelper.notifyAppCacheChanged();
            });
        });
    }

    private void handleClearAll(Context context, View root) {
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(R.string.settings_orphan_clear_all_title)
                .setMessage(R.string.settings_orphan_clear_all_msg)
                .setDangerous(true)
                .setPositiveButton(R.string.common_clear, dialog -> {
                    ioExecutor.execute(() -> {
                        IStorageService storage = StorageManager.getInstance(context);
                        List<File> files = AppCacheDataHelper.getOrphanWorks(context);
                        int count = 0;
                        for (File file : files) {
                            String fileName = file.getName();
                            String workId = Ao3Utils.extractWorkId(file);
                            String absPath = file.getAbsolutePath();
                            if (storage.deleteWorksFile(file)) {
                                count++;
                            }
                            cleanupDeletedOrphanFileResiduals(context, storage, absPath, workId, fileName);
                        }
                        final int deletedCount = count;
                        root.post(() -> {
                            Toast.makeText(context, context.getResources().getQuantityString(
                                    R.plurals.settings_orphan_cleared_all_toast, deletedCount, deletedCount), Toast.LENGTH_SHORT).show();
                            refreshDataAsync(root, context);
                            AppCacheDataHelper.notifyAppCacheChanged();
                        });
                    });
                })
                .show();
    }

    private static void cleanupDeletedOrphanFileResiduals(Context context,
                                                          IStorageService storage,
                                                          String absPath,
                                                          String workId,
                                                          String fileName) {
        try {
            FootprintManager fm = FootprintManager.getInstance(context);
            boolean inFootprints = fm.findFootprint(absPath) != null
                    || (workId != null && !workId.trim().isEmpty() && fm.findFootprintByAo3WorkId(workId) != null);
            if (inFootprints) {
                storage.cleanupBookCachesOnly(absPath, workId, fileName);
            } else {
                storage.cleanupBookAllResiduals(absPath, workId, fileName);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView != null) {
            refreshDataAsync(targetView, targetView.getContext());
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view != null) {
            refreshDataAsync(view, view.getContext());
        }
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;
        float density = view.getContext().getResources().getDisplayMetrics().density;

        TextView tvTitle = view.findViewWithTag("tv_title");
        if (tvTitle != null) tvTitle.setTextColor(palette.primaryText);

        TextView tvMetric = view.findViewWithTag("tv_metric");
        if (tvMetric != null) tvMetric.setTextColor(palette.textSecondary);

        TextView tvEmpty = view.findViewWithTag("tv_empty");
        if (tvEmpty != null) tvEmpty.setTextColor(palette.textMuted);

        LinearLayout listContainer = view.findViewWithTag("list_container");
        if (listContainer != null) {
            for (int i = 0; i < listContainer.getChildCount(); i++) {
                View row = listContainer.getChildAt(i);
                if (row != null) {
                    row.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                            density, 8, palette.surfaceBg, palette.divider));

                    TextView itemTitle = row.findViewWithTag("item_title");
                    if (itemTitle != null) itemTitle.setTextColor(palette.primaryText);

                    TextView itemSize = row.findViewWithTag("item_size");
                    if (itemSize != null) itemSize.setTextColor(palette.textSecondary);

                    TextView btnAdd = row.findViewWithTag("btn_add_shelf");
                    if (btnAdd != null) {
                        btnAdd.setTextColor(palette.textSecondary);
                        btnAdd.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                                density, 6, palette.cardBg, palette.divider));
                    }

                    TextView btnDelete = row.findViewWithTag("btn_delete_file");
                    if (btnDelete != null) {
                        btnDelete.setTextColor(palette.errorInfo);
                        btnDelete.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                                density, 6, palette.cardBg, palette.divider));
                    }
                }
            }
        }

        TextView btnClaimAll = view.findViewWithTag("btn_claim_all");
        if (btnClaimAll != null) {
            btnClaimAll.setTextColor(palette.primaryText);
            btnClaimAll.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                    density, 7, palette.surfaceBg, palette.divider));
        }

        TextView btnClearAll = view.findViewWithTag("btn_clear_all");
        if (btnClearAll != null) {
            btnClearAll.setTextColor(palette.errorInfo);
            btnClearAll.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                    density, 7, palette.surfaceBg, palette.divider));
        }
    }
}
