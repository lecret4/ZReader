package io.github.lecret4.zreader.shelf.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderDropdownMenu;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.ui.EmptyStateStyleHelper;
import io.github.lecret4.zreader.shelf.ShelfActionHelper;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.adapter.ShelfBookItemAdapter;
import io.github.lecret4.zreader.shelf.adapter.ShelfCategoryMenuAdapter;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.model.ShelfNote;
import io.github.lecret4.zreader.shelf.view.ShelfNoteEditText;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 书架页面前端控制器 (ShelfPageController)
 * 职责：
 * 1. 管理主界面书架 Tab 视图元素与用户交互；
 * 2. 联动 ShelfCategoryMenuAdapter 动态弹出分类下拉菜单，常驻末尾“新建书架”入口；
 * 3. 搜索栏输入联动实时多维度过滤与去重；
 * 4. 驱动 ShelfBookItemAdapter 与单本交互动作（点击阅读、长按管理）；
 * 5. 接入 Themable 架构，支持 App 主题换色响应。
 */
public class ShelfPageController implements ShelfBookItemAdapter.OnBookActionListener, Themable {

    public interface FilePickerRequester {
        void requestPickDocument(String targetShelfId);
        void onNavigateToBrowse();
    }

    private final Activity activity;
    private final View rootView;
    private final FilePickerRequester filePickerRequester;
    private final ShelfManager shelfManager;

    private View btnCategoryToggle;
    private TextView tvCurrentCatName;
    private TextView tvBookCountText;
    private ImageView ivCatArrow;
    private ImageButton btnShelfSearch;
    private ImageButton btnShelfMore;

    private View layoutSearchBar;
    private EditText etShelfSearchInput;
    private ImageButton btnSearchClear;
    private ImageButton btnSearchClose;
    private String currentSearchQuery = "";

    private View layoutShelfNoteContainer;
    private TextView tvShelfNote;
    private View layoutShelfNoteEdit;
    private ShelfNoteEditText etShelfNoteInput;
    private View dividerShelfNoteEdit;
    private ImageButton btnShelfNoteDelete;
    private ImageButton btnShelfNoteCancel;
    private ImageButton btnShelfNoteSave;
    private ShelfNoteRichEditor shelfNoteRichEditor;
    private boolean isEditingShelfNote = false;
    private String editingShelfId = null;

    private RecyclerView rvShelfBooks;
    private ShelfBookItemAdapter bookAdapter;
    private View layoutShelfEmpty;
    private TextView tvShelfEmptyTitle;
    private TextView tvShelfEmptyTip;
    private View btnEmptyImportBook;
    private ImageView ivShelfEmptyPrimaryIcon;
    private TextView tvShelfEmptyPrimaryText;
    private View btnEmptyBrowseAo3;
    private ImageView ivShelfEmptySecondaryIcon;
    private TextView tvShelfEmptySecondaryText;

    private String currentCategoryShelfId = "all";
    private String currentCategoryName;
    private ZReaderDropdownMenu categoryDropdownMenu;
    private ThemePalette currentPalette;
    private EditText currentDialogInput;

    private final ShelfManager.OnShelfChangeListener shelfChangeListener;

    public ShelfPageController(Activity activity, View rootView, FilePickerRequester filePickerRequester) {
        this.activity = activity;
        this.rootView = rootView;
        this.filePickerRequester = filePickerRequester;
        this.shelfManager = ShelfManager.getInstance(activity);
        this.currentCategoryName = activity.getString(R.string.v3_all_books);
        this.shelfChangeListener = shelves -> {
            activity.runOnUiThread(() -> {
                if (!"all".equals(currentCategoryShelfId) && shelfManager.getShelfById(currentCategoryShelfId) == null) {
                    currentCategoryShelfId = "all";
                    currentCategoryName = activity.getString(R.string.v3_all_books);
                }
                loadBooksForCurrentCategory();
            });
        };

        initViews();
        setupBookshelfRecyclerView();
        setupBookshelfListeners();
        shelfManager.addListener(shelfChangeListener);
        ThemeManager.getInstance(activity).register(this);
    }

    private void initViews() {
        btnCategoryToggle = rootView.findViewById(R.id.btn_category_toggle);
        tvCurrentCatName = rootView.findViewById(R.id.tv_current_cat_name);
        tvBookCountText = rootView.findViewById(R.id.tv_book_count_text);
        ivCatArrow = rootView.findViewById(R.id.iv_cat_arrow);
        btnShelfSearch = rootView.findViewById(R.id.btn_shelf_search);
        btnShelfMore = rootView.findViewById(R.id.btn_shelf_more);

        layoutShelfNoteContainer = rootView.findViewById(R.id.layout_shelf_note_container);
        tvShelfNote = rootView.findViewById(R.id.tv_shelf_note);
        layoutShelfNoteEdit = rootView.findViewById(R.id.layout_shelf_note_edit);
        etShelfNoteInput = rootView.findViewById(R.id.et_shelf_note_input);
        dividerShelfNoteEdit = rootView.findViewById(R.id.divider_shelf_note_edit);
        btnShelfNoteDelete = rootView.findViewById(R.id.btn_shelf_note_delete);
        btnShelfNoteCancel = rootView.findViewById(R.id.btn_shelf_note_cancel);
        btnShelfNoteSave = rootView.findViewById(R.id.btn_shelf_note_save);

        View btnNoteSizeDec = rootView.findViewById(R.id.btn_note_size_dec);
        EditText etNoteSizeValue = rootView.findViewById(R.id.et_note_size_value);
        View viewNoteSizeUnderline = rootView.findViewById(R.id.view_note_size_underline);
        View btnNoteSizeInc = rootView.findViewById(R.id.btn_note_size_inc);
        ImageButton btnNoteBold = rootView.findViewById(R.id.btn_note_bold);
        View btnNoteColor = rootView.findViewById(R.id.btn_note_color);
        View viewNoteColorDot = rootView.findViewById(R.id.view_note_color_dot);
        ImageButton btnNoteAlignLeft = rootView.findViewById(R.id.btn_note_align_left);
        ImageButton btnNoteAlignCenter = rootView.findViewById(R.id.btn_note_align_center);
        ImageButton btnNoteAlignRight = rootView.findViewById(R.id.btn_note_align_right);
        TextView btnNoteScopeToggle = rootView.findViewById(R.id.btn_note_scope_toggle);
        View scrollNoteColorBar = rootView.findViewById(R.id.scroll_note_color_bar);
        LinearLayout layoutNoteColorBar = rootView.findViewById(R.id.layout_note_color_bar);
        View dividerNoteToolbar1 = rootView.findViewById(R.id.divider_note_toolbar_1);
        View dividerNoteToolbar2 = rootView.findViewById(R.id.divider_note_toolbar_2);

        if (etShelfNoteInput != null && btnNoteSizeDec != null && etNoteSizeValue != null
                && viewNoteSizeUnderline != null && btnNoteSizeInc != null && btnNoteBold != null
                && btnNoteColor != null && viewNoteColorDot != null && btnNoteAlignLeft != null
                && btnNoteAlignCenter != null && btnNoteAlignRight != null
                && btnNoteScopeToggle != null && scrollNoteColorBar != null
                && layoutNoteColorBar != null) {
            shelfNoteRichEditor = new ShelfNoteRichEditor(
                    activity,
                    etShelfNoteInput,
                    btnNoteSizeDec,
                    etNoteSizeValue,
                    viewNoteSizeUnderline,
                    btnNoteSizeInc,
                    btnNoteBold,
                    btnNoteColor,
                    viewNoteColorDot,
                    btnNoteAlignLeft,
                    btnNoteAlignCenter,
                    btnNoteAlignRight,
                    btnNoteScopeToggle,
                    scrollNoteColorBar,
                    layoutNoteColorBar,
                    dividerNoteToolbar1,
                    dividerNoteToolbar2
            );
        }

        rvShelfBooks = rootView.findViewById(R.id.rv_shelf_books);
    }

    private void ensureSearchBarInflated() {
        if (layoutSearchBar != null || rootView == null) return;
        ViewStub stub = rootView.findViewById(R.id.stub_shelf_search_bar);
        if (stub != null) {
            layoutSearchBar = stub.inflate();
        } else {
            layoutSearchBar = rootView.findViewById(R.id.layout_search_bar);
        }
        if (layoutSearchBar == null) return;
        etShelfSearchInput = layoutSearchBar.findViewById(R.id.et_shelf_search_input);
        btnSearchClear = layoutSearchBar.findViewById(R.id.btn_search_clear);
        btnSearchClose = layoutSearchBar.findViewById(R.id.btn_search_close);

        if (etShelfSearchInput != null) {
            etShelfSearchInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchQuery = (s != null) ? s.toString().trim() : "";
                    if (btnSearchClear != null) {
                        btnSearchClear.setVisibility(currentSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    loadBooksForCurrentCategory();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }
        if (btnSearchClear != null) {
            btnSearchClear.setOnClickListener(v -> {
                if (etShelfSearchInput != null) etShelfSearchInput.setText("");
            });
        }
        if (btnSearchClose != null) {
            btnSearchClose.setOnClickListener(v -> toggleSearchBar(false));
        }
        if (currentPalette != null) {
            applySearchBarTheme(currentPalette);
        }
    }

    private void ensureEmptyViewInflated() {
        if (layoutShelfEmpty != null || rootView == null) return;
        ViewStub stub = rootView.findViewById(R.id.stub_shelf_empty);
        if (stub != null) {
            layoutShelfEmpty = stub.inflate();
        } else {
            layoutShelfEmpty = rootView.findViewById(R.id.layout_shelf_empty);
        }
        if (layoutShelfEmpty == null) return;
        tvShelfEmptyTitle = layoutShelfEmpty.findViewById(R.id.tv_shelf_empty_title);
        tvShelfEmptyTip = layoutShelfEmpty.findViewById(R.id.tv_shelf_empty_tip);
        btnEmptyImportBook = layoutShelfEmpty.findViewById(R.id.btn_empty_import_book);
        ivShelfEmptyPrimaryIcon = layoutShelfEmpty.findViewById(R.id.iv_shelf_empty_primary_icon);
        tvShelfEmptyPrimaryText = layoutShelfEmpty.findViewById(R.id.tv_shelf_empty_primary_text);
        btnEmptyBrowseAo3 = layoutShelfEmpty.findViewById(R.id.btn_empty_browse_ao3);
        ivShelfEmptySecondaryIcon = layoutShelfEmpty.findViewById(R.id.iv_shelf_empty_secondary_icon);
        tvShelfEmptySecondaryText = layoutShelfEmpty.findViewById(R.id.tv_shelf_empty_secondary_text);
        applyEmptyViewTheme(resolvePalette());
    }

    private void setupBookshelfRecyclerView() {
        if (rvShelfBooks != null) {
            rvShelfBooks.setLayoutManager(new LinearLayoutManager(activity));
            bookAdapter = new ShelfBookItemAdapter(activity);
            bookAdapter.setActionListener(this);
            rvShelfBooks.setAdapter(bookAdapter);
        }
    }

    private void setupBookshelfListeners() {
        if (btnCategoryToggle != null) {
            btnCategoryToggle.setOnClickListener(this::showCategoryDropdownMenu);
        }
        if (btnShelfSearch != null) {
            btnShelfSearch.setOnClickListener(v -> toggleSearchBar(true));
        }
        if (btnShelfMore != null) {
            btnShelfMore.setOnClickListener(this::showShelfMoreOptionsMenu);
        }
        if (btnShelfNoteCancel != null) {
            btnShelfNoteCancel.setOnClickListener(v -> exitShelfNoteEditMode(true));
        }
        if (btnShelfNoteSave != null) {
            btnShelfNoteSave.setOnClickListener(v -> saveShelfNoteEdit());
        }
        if (btnShelfNoteDelete != null) {
            btnShelfNoteDelete.setOnClickListener(v -> {
                if (hasCategoryNote(currentCategoryShelfId)) {
                    showDeleteShelfNoteDialog(currentCategoryShelfId);
                }
            });
        }
    }

    public void toggleSearchBar(boolean show) {
        if (show) {
            ensureSearchBarInflated();
            if (layoutSearchBar == null) return;
            layoutSearchBar.setVisibility(View.VISIBLE);
            if (etShelfSearchInput != null) {
                etShelfSearchInput.requestFocus();
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etShelfSearchInput, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        } else {
            if (layoutSearchBar != null) {
                layoutSearchBar.setVisibility(View.GONE);
            }
            if (etShelfSearchInput != null) {
                etShelfSearchInput.setText("");
            }
            currentSearchQuery = "";
            if (etShelfSearchInput != null) {
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(etShelfSearchInput.getWindowToken(), 0);
                }
            }
            loadBooksForCurrentCategory();
        }
    }

    public void showCategoryDropdownMenu(View anchor) {
        if (categoryDropdownMenu != null && categoryDropdownMenu.isShowing()) {
            categoryDropdownMenu.dismiss();
            return;
        }

        List<Shelf> shelves = shelfManager.getAllShelves();
        Map<String, ShelfBook> allBooksMap = new LinkedHashMap<>();
        for (Shelf s : shelves) {
            for (ShelfBook b : s.getBooks()) {
                allBooksMap.putIfAbsent(b.getUri(), b);
            }
        }
        int totalBookCount = allBooksMap.size();

        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(activity).resolveAppPalette();

        ZReaderDropdownMenu.Builder builder = new ZReaderDropdownMenu.Builder(activity, anchor)
                .setThemePalette(palette)
                .setMinWidthDp(210);

        boolean isAllSelected = "all".equals(currentCategoryShelfId);
        String allNotePreview = shelfManager.getAllBooksNote().getSingleLinePlainText();
        builder.addItemWithSubtitle(
                activity.getString(R.string.v3_all_books) + " (" + totalBookCount + ")",
                allNotePreview.isEmpty() ? null : allNotePreview,
                isAllSelected,
                (menu, pos) -> {
                    currentCategoryShelfId = "all";
                    currentCategoryName = activity.getString(R.string.v3_all_books);
                    loadBooksForCurrentCategory();
                });

        for (Shelf s : shelves) {
            boolean isSelected = s.getId().equals(currentCategoryShelfId);
            String notePreview = s.getShelfNote().getSingleLinePlainText();
            builder.addItemWithSubtitle(
                    activity.getString(R.string.shelf_dropdown_item_format, s.getName(), s.getBookCount()),
                    notePreview.isEmpty() ? null : notePreview,
                    isSelected,
                    (menu, pos) -> {
                        currentCategoryShelfId = s.getId();
                        currentCategoryName = s.getName();
                        loadBooksForCurrentCategory();
                    });
        }

        builder.setBottomAction(R.drawable.ic_add, activity.getString(R.string.v3_new_shelf), v -> showCreateShelfDialog());
        categoryDropdownMenu = builder.show();
    }

    public void showCreateShelfDialog() {
        AlertDialog dialog = new ZReaderInputDialog.Builder(activity)
                .setTitle(R.string.v3_new_shelf)
                .setHint(R.string.v3_input_shelf_name_hint)
                .setPositiveButton(activity.getString(R.string.shelf_create_btn), (d, name) -> {
                    if (name.isEmpty()) {
                        Toast.makeText(activity, R.string.shelf_name_empty_toast, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (shelfManager.hasShelfName(name)) {
                        Toast.makeText(activity, activity.getString(R.string.shelf_name_duplicate_hint_toast, name), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Shelf created = shelfManager.createShelf(name);
                    if (created != null) {
                        currentCategoryShelfId = created.getId();
                        currentCategoryName = created.getName();
                        loadBooksForCurrentCategory();
                        Toast.makeText(activity, activity.getString(R.string.shelf_created_toast, name), Toast.LENGTH_SHORT).show();
                        d.dismiss();
                    } else {
                        Toast.makeText(activity, R.string.shelf_create_failed_toast, Toast.LENGTH_SHORT).show();
                    }
                })
                .create();

        currentDialogInput = ZReaderInputDialog.getInputEditText(dialog);
        dialog.setOnDismissListener(d -> currentDialogInput = null);
        dialog.show();
    }

    private void showShelfMoreOptionsMenu(View anchor) {
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(activity).resolveAppPalette();
        ZReaderDropdownMenu.Builder builder = new ZReaderDropdownMenu.Builder(activity, anchor)
                .setThemePalette(palette)
                .setMinWidthDp(180)
                .addItem(1, R.drawable.ic_folder_open, activity.getString(R.string.v3_action_import_book), false, false, (m, pos) -> {
                    if (filePickerRequester != null) {
                        filePickerRequester.requestPickDocument(currentCategoryShelfId);
                    }
                })
                .addItem(2, R.drawable.ic_add, activity.getString(R.string.v3_new_shelf), false, false, (m, pos) -> showCreateShelfDialog());

        if (getCategoryNote(currentCategoryShelfId) != null) {
            int noteTitleRes = hasCategoryNote(currentCategoryShelfId)
                    ? R.string.shelf_menu_edit_note
                    : R.string.shelf_menu_add_note;
            builder.addItem(3, R.drawable.ic_description, activity.getString(noteTitleRes), false, false, (m, pos) -> {
                if (getCategoryNote(currentCategoryShelfId) != null) {
                    enterShelfNoteEditMode(currentCategoryShelfId);
                }
            });
        }

        if (!"all".equals(currentCategoryShelfId)) {
            builder.addItem(4, R.drawable.ic_edit, activity.getString(R.string.shelf_menu_rename_current), false, false, (m, pos) -> {
                Shelf s = shelfManager.getShelfById(currentCategoryShelfId);
                if (s != null) showRenameShelfDialog(s);
            });
            builder.addItem(5, R.drawable.ic_delete, activity.getString(R.string.shelf_menu_delete_current), false, true /* isDestructive */, (m, pos) -> {
                Shelf s = shelfManager.getShelfById(currentCategoryShelfId);
                if (s != null) showDeleteShelfDialog(s);
            });
        }
        builder.show();
    }

    private void showRenameShelfDialog(Shelf shelf) {
        AlertDialog dialog = new ZReaderInputDialog.Builder(activity)
                .setTitle(activity.getString(R.string.shelf_rename_dialog_title))
                .setInitialText(shelf.getName())
                .setSelectAllOnFocus(true)
                .setPositiveButton(activity.getString(R.string.common_confirm), (d, newName) -> {
                    if (newName.isEmpty()) {
                        Toast.makeText(activity, R.string.shelf_name_empty_toast, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (shelfManager.hasShelfNameExcluding(newName, shelf.getId())) {
                        Toast.makeText(activity, activity.getString(R.string.shelf_name_duplicate_toast, newName), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean success = shelfManager.renameShelf(shelf.getId(), newName);
                    if (success) {
                        currentCategoryName = newName;
                        loadBooksForCurrentCategory();
                        Toast.makeText(activity, activity.getString(R.string.shelf_renamed_toast, newName), Toast.LENGTH_SHORT).show();
                        d.dismiss();
                    }
                })
                .create();

        currentDialogInput = ZReaderInputDialog.getInputEditText(dialog);
        dialog.setOnDismissListener(d -> currentDialogInput = null);
        dialog.show();
    }

    private void showDeleteShelfDialog(Shelf shelf) {
        new ZReaderConfirmDialog.Builder(activity)
                .setTitle(activity.getString(R.string.shelf_delete_dialog_title))
                .setMessage(activity.getString(R.string.shelf_delete_dialog_msg, shelf.getName()))
                .setDangerous(true)
                .setPositiveButton(activity.getString(R.string.common_delete), d -> {
                    boolean success = shelfManager.deleteShelf(shelf.getId());
                    if (success) {
                        currentCategoryShelfId = "all";
                        currentCategoryName = activity.getString(R.string.v3_all_books);
                        loadBooksForCurrentCategory();
                        Toast.makeText(activity, activity.getString(R.string.shelf_deleted_toast, shelf.getName()), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    public void loadBooksForCurrentCategory() {
        if (tvCurrentCatName != null) {
            tvCurrentCatName.setText(currentCategoryName);
        }
        updateShelfNoteView();

        List<ShelfBookItemAdapter.BookItemModel> items = new ArrayList<>();

        if ("all".equals(currentCategoryShelfId)) {
            Map<String, ShelfBookItemAdapter.BookItemModel> map = new LinkedHashMap<>();
            List<Shelf> allShelves = shelfManager.getAllShelves();
            for (Shelf shelf : allShelves) {
                for (ShelfBook book : shelf.getBooks()) {
                    if (!map.containsKey(book.getUri())) {
                        map.put(book.getUri(), new ShelfBookItemAdapter.BookItemModel(book, shelf, activity));
                    }
                }
            }
            items.addAll(map.values());
        } else {
            Shelf target = shelfManager.getShelfById(currentCategoryShelfId);
            if (target != null) {
                for (ShelfBook book : target.getBooks()) {
                    items.add(new ShelfBookItemAdapter.BookItemModel(book, target, activity));
                }
            }
        }

        List<ShelfBookItemAdapter.BookItemModel> filtered = new ArrayList<>();
        if (!currentSearchQuery.isEmpty()) {
            String queryLower = currentSearchQuery.toLowerCase(Locale.getDefault());
            for (ShelfBookItemAdapter.BookItemModel item : items) {
                if ((item.displayName != null && item.displayName.toLowerCase(Locale.getDefault()).contains(queryLower)) ||
                        (item.book != null && item.book.getFileName().toLowerCase(Locale.getDefault()).contains(queryLower))) {
                    filtered.add(item);
                }
            }
        } else {
            filtered.addAll(items);
        }

        filtered.sort((a, b) -> Long.compare(b.lastAccessTime, a.lastAccessTime));

        if (bookAdapter != null) {
            bookAdapter.setItems(filtered);
        }

        if (tvBookCountText != null) {
            int count = filtered.size();
            tvBookCountText.setText(activity.getResources().getQuantityString(R.plurals.shelf_count_works, count, count));
        }

        boolean isEmpty = filtered.isEmpty();
        if (isEmpty) {
            ensureEmptyViewInflated();
            updateEmptyViewContent(resolvePalette());
        }
        if (layoutShelfEmpty != null) {
            layoutShelfEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        }
        if (rvShelfBooks != null) {
            rvShelfBooks.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    public void onBookClick(ShelfBook book, Shelf shelf) {
        if (book == null) return;
        String shelfId = (shelf != null) ? shelf.getId() : null;
        ShelfActionHelper.openBookInReader(activity, shelfId, book);
    }

    @Override
    public void onBookLongClick(ShelfBook book, Shelf shelf) {
        if (book == null) return;
        Shelf targetShelf = shelf;
        if (targetShelf == null) {
            targetShelf = shelfManager.getShelfForBook(book.getUri());
        }
        if (targetShelf != null) {
            ShelfActionHelper.showBookActionsDialog(activity, targetShelf, book, this::loadBooksForCurrentCategory);
        }
    }

    public void onFilePicked(Uri uri, String targetShelfId) {
        if (uri == null) return;
        final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if (!io.github.lecret4.zreader.storage.StorageManager.getInstance(activity).takePersistableUriPermission(uri, takeFlags)) {
            Toast.makeText(activity, R.string.reader_persist_uri_failed, Toast.LENGTH_LONG).show();
            return;
        }

        String fileName = FileUtils.getFileName(activity, uri);
        String format = FileUtils.getFileFormat(fileName);
        ShelfBook book = new ShelfBook(uri.toString(), fileName, format);

        String shelfId = targetShelfId;
        if (shelfId == null || "all".equals(shelfId)) {
            if (!shelfManager.getAllShelves().isEmpty()) {
                shelfId = shelfManager.getAllShelves().get(0).getId();
            } else {
                Shelf def = shelfManager.createShelf(Shelf.getDefaultShelfName(activity));
                shelfId = (def != null) ? def.getId() : Shelf.DEFAULT_SHELF_ID;
            }
        }

        boolean added = shelfManager.addBookToShelf(shelfId, book);
        Shelf target = shelfManager.getShelfById(shelfId);
        String sName = (target != null) ? target.getName() : activity.getString(R.string.shelf_fallback_name);

        if (added) {
            Toast.makeText(activity, activity.getString(R.string.book_added_to_shelf_toast, fileName, sName), Toast.LENGTH_SHORT).show();
        } else {
            Shelf existing = shelfManager.getShelfForBook(book.getUri());
            String existingName = (existing != null) ? existing.getName() : sName;
            Toast.makeText(activity, activity.getString(R.string.book_already_in_shelf_named_toast, fileName, existingName), Toast.LENGTH_SHORT).show();
        }

        if ("HTML".equalsIgnoreCase(format) || "HTM".equalsIgnoreCase(format)) {
            final String bookUriStr = uri.toString();
            Ao3Utils.loadMetadataAsync(activity, uri, meta -> {
                if (meta != null && meta.isValid()) {
                    shelfManager.updateBookAo3Metadata(bookUriStr, meta, meta.workId);
                }
            });
        }

        loadBooksForCurrentCategory();
    }

    public void setCategory(String shelfId) {
        this.currentCategoryShelfId = shelfId;
        Shelf s = shelfManager.getShelfById(shelfId);
        this.currentCategoryName = (s != null) ? s.getName() : activity.getString(R.string.v3_all_books);
        loadBooksForCurrentCategory();
    }

    public void openFirstBook() {
        List<Shelf> shelves = shelfManager.getAllShelves();
        for (Shelf s : shelves) {
            if (!s.getBooks().isEmpty()) {
                onBookClick(s.getBooks().get(0), s);
                break;
            }
        }
    }

    public void seedPrototypeData() {
        shelfManager.seedPrototypeData();
        currentCategoryShelfId = "all";
        currentCategoryName = activity.getString(R.string.v3_all_books);
        loadBooksForCurrentCategory();
    }

    public EditText getCurrentDialogInput() {
        return currentDialogInput;
    }

    public String getCurrentCategoryShelfId() {
        return currentCategoryShelfId;
    }

    public boolean handleBackPressed() {
        if (isEditingShelfNote) {
            exitShelfNoteEditMode(true);
            return true;
        }
        return false;
    }

    @Nullable
    private ShelfNote getCategoryNote(@Nullable String categoryId) {
        if ("all".equals(categoryId)) {
            return shelfManager.getAllBooksNote();
        }
        Shelf s = shelfManager.getShelfById(categoryId);
        return (s != null) ? s.getShelfNote() : null;
    }

    private boolean hasCategoryNote(@Nullable String categoryId) {
        ShelfNote note = getCategoryNote(categoryId);
        return note != null && !note.isEmpty();
    }

    private void saveCategoryNote(@NonNull String categoryId, @Nullable ShelfNote note) {
        if ("all".equals(categoryId)) {
            shelfManager.updateAllBooksNote(note);
        } else {
            shelfManager.updateShelfNote(categoryId, note);
        }
    }

    private void enterShelfNoteEditMode(@NonNull String targetCategoryId) {
        ShelfNote existingNote = getCategoryNote(targetCategoryId);
        if (existingNote == null) {
            return;
        }
        isEditingShelfNote = true;
        editingShelfId = targetCategoryId;
        if (shelfNoteRichEditor != null) {
            shelfNoteRichEditor.loadNote(existingNote);
        } else if (etShelfNoteInput != null) {
            String existing = existingNote.getText();
            etShelfNoteInput.setText(existing);
            etShelfNoteInput.setSelection(existing.length());
        }
        updateShelfNoteView();
        if (etShelfNoteInput != null) {
            etShelfNoteInput.post(() -> {
                if (!isEditingShelfNote || etShelfNoteInput == null) {
                    return;
                }
                etShelfNoteInput.requestFocus();
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etShelfNoteInput, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void exitShelfNoteEditMode(boolean refreshUi) {
        isEditingShelfNote = false;
        editingShelfId = null;
        if (shelfNoteRichEditor != null) {
            shelfNoteRichEditor.cancelPendingToolbarInputs();
        }
        if (etShelfNoteInput != null) {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(etShelfNoteInput.getWindowToken(), 0);
            }
            etShelfNoteInput.clearFocus();
        }
        if (refreshUi) {
            updateShelfNoteView();
        }
    }

    private void saveShelfNoteEdit() {
        String targetCategoryId = currentCategoryShelfId;
        if (etShelfNoteInput == null || getCategoryNote(targetCategoryId) == null) {
            exitShelfNoteEditMode(true);
            return;
        }
        if (shelfNoteRichEditor != null) {
            shelfNoteRichEditor.commitPendingToolbarInputs();
        }
        ShelfNote note = (shelfNoteRichEditor != null)
                ? shelfNoteRichEditor.exportNote()
                : new ShelfNote(etShelfNoteInput.getText() != null ? etShelfNoteInput.getText().toString() : "");
        if (note.isEmpty()) {
            if (hasCategoryNote(targetCategoryId)) {
                showDeleteShelfNoteDialog(targetCategoryId);
            } else {
                exitShelfNoteEditMode(true);
            }
            return;
        }
        exitShelfNoteEditMode(false);
        saveCategoryNote(targetCategoryId, note);
        updateShelfNoteView();
    }

    private void showDeleteShelfNoteDialog(@NonNull String targetCategoryId) {
        new ZReaderConfirmDialog.Builder(activity)
                .setTitle(R.string.shelf_note_delete_dialog_title)
                .setMessage(R.string.shelf_note_delete_dialog_msg)
                .setDangerous(true)
                .setThemePalette(resolvePalette())
                .setPositiveButton(R.string.common_delete, d -> {
                    exitShelfNoteEditMode(false);
                    saveCategoryNote(targetCategoryId, null);
                    updateShelfNoteView();
                })
                .show();
    }

    private void updateShelfNoteView() {
        if (layoutShelfNoteContainer == null) {
            return;
        }
        ShelfNote currentNote = getCategoryNote(currentCategoryShelfId);
        if (currentNote == null) {
            if (isEditingShelfNote) {
                exitShelfNoteEditMode(false);
            }
            layoutShelfNoteContainer.setVisibility(View.GONE);
            return;
        }
        if (isEditingShelfNote && !Objects.equals(editingShelfId, currentCategoryShelfId)) {
            exitShelfNoteEditMode(false);
        }

        if (isEditingShelfNote) {
            layoutShelfNoteContainer.setVisibility(View.VISIBLE);
            if (tvShelfNote != null) {
                tvShelfNote.setVisibility(View.GONE);
            }
            if (layoutShelfNoteEdit != null) {
                layoutShelfNoteEdit.setVisibility(View.VISIBLE);
            }
            if (btnShelfNoteDelete != null) {
                btnShelfNoteDelete.setVisibility(!currentNote.isEmpty() ? View.VISIBLE : View.GONE);
            }
        } else if (!currentNote.isEmpty()) {
            layoutShelfNoteContainer.setVisibility(View.VISIBLE);
            if (layoutShelfNoteEdit != null) {
                layoutShelfNoteEdit.setVisibility(View.GONE);
            }
            if (tvShelfNote != null) {
                tvShelfNote.setVisibility(View.VISIBLE);
                ShelfNoteRichEditor.bindDisplayNote(tvShelfNote, currentNote, resolvePalette());
            }
        } else {
            layoutShelfNoteContainer.setVisibility(View.GONE);
        }
    }

    public void onDestroy() {
        if (shelfManager != null) {
            shelfManager.removeListener(shelfChangeListener);
        }
        ThemeManager.getInstance(activity).unregister(this);
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        if (rootView == null) return;
        rootView.setBackgroundColor(palette.primaryBg);

        View toolbarContainer = rootView.findViewById(R.id.toolbar_shelf_container);
        if (toolbarContainer != null) {
            toolbarContainer.setBackgroundColor(palette.barBg);
        }

        if (tvCurrentCatName != null) {
            tvCurrentCatName.setTextColor(palette.primaryText);
        }
        if (ivCatArrow != null) {
            ivCatArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (tvBookCountText != null) {
            tvBookCountText.setTextColor(palette.textSecondary);
        }
        if (btnShelfSearch != null) {
            btnShelfSearch.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (btnShelfMore != null) {
            btnShelfMore.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }

        applySearchBarTheme(palette);
        applyShelfNoteTheme(palette);

        View divider = rootView.findViewById(R.id.divider_shelf_toolbar);
        if (divider != null) {
            divider.setBackgroundColor(palette.divider);
        }

        applyEmptyViewTheme(palette);

        if (bookAdapter != null) {
            bookAdapter.setThemePalette(palette);
        }
    }

    private void applySearchBarTheme(@NonNull ThemePalette palette) {
        if (layoutSearchBar != null) {
            layoutSearchBar.setBackgroundColor(palette.surfaceBg);
        }
        if (etShelfSearchInput != null) {
            etShelfSearchInput.setTextColor(palette.primaryText);
            etShelfSearchInput.setHintTextColor(palette.textMuted);
        }
        if (btnSearchClear != null) {
            btnSearchClear.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (btnSearchClose != null) {
            btnSearchClose.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
    }

    private void applyShelfNoteTheme(@NonNull ThemePalette palette) {
        if (shelfNoteRichEditor != null) {
            shelfNoteRichEditor.applyTheme(palette);
        } else if (etShelfNoteInput != null) {
            etShelfNoteInput.setTextColor(palette.primaryText);
            etShelfNoteInput.setHintTextColor(palette.textMuted);
        }
        updateShelfNoteView();
        if (dividerShelfNoteEdit != null) {
            dividerShelfNoteEdit.setBackgroundColor(palette.divider);
        }
        if (btnShelfNoteDelete != null) {
            btnShelfNoteDelete.setImageTintList(ColorStateList.valueOf(palette.errorInfo));
        }
        if (btnShelfNoteCancel != null) {
            btnShelfNoteCancel.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (btnShelfNoteSave != null) {
            btnShelfNoteSave.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
    }

    @NonNull
    private ThemePalette resolvePalette() {
        return currentPalette != null ? currentPalette : ThemeManager.getInstance(activity).resolveAppPalette();
    }

    private void applyEmptyViewTheme(@NonNull ThemePalette palette) {
        if (layoutShelfEmpty == null) return;
        updateEmptyViewContent(palette);
    }

    private void updateEmptyViewContent(@NonNull ThemePalette palette) {
        if (layoutShelfEmpty == null) return;

        if (tvShelfEmptyTitle != null) {
            tvShelfEmptyTitle.setTextColor(palette.primaryText);
        }
        if (tvShelfEmptyTip != null) {
            tvShelfEmptyTip.setTextColor(palette.textSecondary);
        }

        boolean isSearchEmpty = !currentSearchQuery.isEmpty();
        if (isSearchEmpty) {
            if (tvShelfEmptyTitle != null) {
                tvShelfEmptyTitle.setText(R.string.shelf_empty_search_title);
            }
            if (tvShelfEmptyTip != null) {
                tvShelfEmptyTip.setText(activity.getString(R.string.shelf_empty_search_desc, currentSearchQuery));
            }
            EmptyStateStyleHelper.bindPrimaryButton(
                    btnEmptyImportBook,
                    ivShelfEmptyPrimaryIcon,
                    tvShelfEmptyPrimaryText,
                    palette,
                    R.drawable.ic_close,
                    activity.getString(R.string.shelf_empty_action_clear_search),
                    v -> {
                        if (etShelfSearchInput != null) {
                            etShelfSearchInput.setText("");
                        } else {
                            currentSearchQuery = "";
                            loadBooksForCurrentCategory();
                        }
                    }
            );
            if (btnEmptyBrowseAo3 != null) {
                btnEmptyBrowseAo3.setVisibility(View.GONE);
            }
            return;
        }

        boolean isAllBooks = "all".equals(currentCategoryShelfId);
        if (tvShelfEmptyTitle != null) {
            if (isAllBooks) {
                tvShelfEmptyTitle.setText(R.string.shelf_empty_all_title);
            } else {
                tvShelfEmptyTitle.setText(activity.getString(R.string.shelf_empty_category_title, currentCategoryName));
            }
        }
        if (tvShelfEmptyTip != null) {
            tvShelfEmptyTip.setText(isAllBooks ? R.string.shelf_empty_all_desc : R.string.shelf_empty_category_desc);
        }

        EmptyStateStyleHelper.bindPrimaryButton(
                btnEmptyImportBook,
                ivShelfEmptyPrimaryIcon,
                tvShelfEmptyPrimaryText,
                palette,
                R.drawable.ic_add,
                activity.getString(R.string.v3_action_import_book),
                v -> {
                    if (filePickerRequester != null) {
                        filePickerRequester.requestPickDocument(currentCategoryShelfId);
                    }
                }
        );

        EmptyStateStyleHelper.bindSecondaryButton(
                btnEmptyBrowseAo3,
                ivShelfEmptySecondaryIcon,
                tvShelfEmptySecondaryText,
                palette,
                R.drawable.ic_nav_ao3,
                activity.getString(R.string.shelf_empty_action_browse),
                v -> {
                    if (filePickerRequester != null) {
                        filePickerRequester.onNavigateToBrowse();
                    }
                }
        );
    }

    private int dpToPx(int dp) {
        return (int) (dp * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
