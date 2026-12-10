package io.github.lecret4.zreader.profile.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.profile.adapter.GlossaryAdapter;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.glossary.GlossaryDefaults;
import io.github.lecret4.zreader.translation.glossary.GlossaryEntry;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 术语对照库管理页面 (GlossaryActivity)
 * <p>
 * 1. 检阅视图：支持实时搜索（原文/译文/书架名/书名）、一级分类筛选（全部/全局/书架/单本，存在重复失效项时显示“已失效”并支持一键清空确认）、
 *    选中“书架”/“单本”时展开二级筛选芯片条，支持单条快捷开关启停；
 * 2. 页内原生编辑视图：新增时自动继承上次新增的作用范围与忽略大小写设置，
 *    支持“保存并继续”快速连录；支持 全局 / 单个书架 / 单本书籍 三选一互斥切换；
 *    编辑支持内联两步确认删除，无需弹窗中断操作心流。
 */
public class GlossaryActivity extends BaseActivity
        implements GlossaryAdapter.OnItemActionListener, Themable {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_GLOBAL = 1;
    private static final int FILTER_SHELF = 2;
    private static final int FILTER_BOOK = 3;
    private static final int FILTER_INVALIDATED = 4;

    private static final long DELETE_CONFIRM_TIMEOUT_MS = 3000L;

    private GlossaryManager glossaryManager;
    private ShelfManager shelfManager;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    // 根容器与顶栏
    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private TextView tvPageSubtitle;
    private ImageButton btnSearchToggle;
    private MaterialButton btnAddTop;
    private View dividerToolbar;

    // 列表模式视图
    private View layoutListMode;
    private View layoutSearchBar;
    private ImageView ivSearchIcon;
    private EditText etSearch;
    private ImageButton btnSearchClear;
    private ImageButton btnSearchClose;
    private View dividerSearch;
    private TextView chipFilterAll;
    private TextView chipFilterGlobal;
    private TextView chipFilterShelf;
    private TextView chipFilterBook;
    private TextView chipFilterInvalidated;
    private View scrollSubFilters;
    private LinearLayout layoutSubFilters;
    private View layoutInvalidatedBar;
    private TextView tvInvalidatedHint;
    private MaterialButton btnClearInvalidated;
    private View dividerFilter;
    private RecyclerView rvGlossaryList;
    private GlossaryAdapter adapter;
    private ItemTouchHelper itemTouchHelper;
    private View layoutEmpty;
    private ImageView ivEmptyIcon;
    private TextView tvEmptyTitle;
    private TextView tvEmptyDesc;
    private MaterialButton btnEmptyAction;

    // 页内编辑模式视图
    private View layoutEditorMode;
    private ScrollView scrollEditor;
    private TextView tvEditorDefaultsBanner;
    private MaterialCardView cardEditorPair;
    private TextView tvLabelSource;
    private View boxEditorSource;
    private EditText etEditorSource;
    private ImageButton btnClearSource;
    private TextView tvLabelTarget;
    private View boxEditorTarget;
    private EditText etEditorTarget;
    private ImageButton btnClearTarget;

    private MaterialCardView cardEditorOptions;
    private TextView tvIgnoreCaseTitle;
    private SwitchMaterial switchIgnoreCase;
    private View dividerEditorOptions;
    private View rowEditorEnabled;
    private TextView tvEnabledTitle;
    private SwitchMaterial switchEnabled;

    private MaterialCardView cardEditorScope;
    private TextView tvScopeTitle;
    private TextView tvScopeSummary;
    private LinearLayout layoutScopeTabs;
    private TextView btnScopeGlobal;
    private TextView btnScopeShelf;
    private TextView btnScopeBook;
    private View layoutCustomScope;
    private View dividerEditorScope;
    private TextView tvScopeEmptyLibrary;
    private View layoutShelvesSection;
    private TextView tvShelvesLabel;
    private TextView tvShelvesCount;
    private LinearLayout layoutShelvesGrid;
    private View layoutBooksSection;
    private TextView tvBooksLabel;
    private TextView tvBooksCount;
    private View boxBookPickerSearch;
    private ImageView ivBookPickerSearch;
    private EditText etBookPickerSearch;
    private ImageButton btnBookPickerClear;
    private View boxEditorBooksList;
    private RecyclerView rvEditorBooks;
    private TextView tvEditorBooksEmpty;

    private View layoutEditorFooter;
    private View dividerEditorFooter;
    private MaterialButton btnEditorDelete;
    private MaterialButton btnEditorSaveSecondary;
    private MaterialButton btnEditorSavePrimary;

    @Nullable
    private ThemePalette currentPalette;

    // 列表筛选状态
    private int currentFilterMode = FILTER_ALL;
    @Nullable
    private String selectedSubFilterKey = null;
    @NonNull
    private String searchQuery = "";

    // 书架与藏书索引快照
    private final List<GlossaryEntry> visibleFilteredEntries = new ArrayList<>();
    private final List<ShelfOption> libraryShelves = new ArrayList<>();
    private final List<BookOption> libraryBooks = new ArrayList<>();
    private final Map<String, String> shelfNamesById = new LinkedHashMap<>();
    private final Map<String, String> bookTitlesByUri = new LinkedHashMap<>();
    private final List<TextView> subFilterChipViews = new ArrayList<>();
    private final List<TextView> editorShelfChipViews = new ArrayList<>();

    // 编辑状态
    private boolean inEditorMode = false;
    @Nullable
    private GlossaryEntry editingEntry = null;
    @NonNull
    private GlossaryEntry.ScopeType editorScopeType = GlossaryEntry.ScopeType.GLOBAL;
    @Nullable
    private String editorSelectedShelfId = null;
    @Nullable
    private String editorSelectedBookUri = null;
    private String bookPickerQuery = "";
    private EditorBookPickerAdapter bookPickerAdapter;

    // 两步内联删除状态
    private boolean pendingDeleteConfirm = false;
    private final Runnable resetDeleteConfirmRunnable = () -> {
        pendingDeleteConfirm = false;
        updateEditorFooterTheme();
    };

    private final GlossaryManager.OnGlossaryChangeListener glossaryListener = event ->
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshListAndSummary();
                }
            });

    private final ShelfManager.OnShelfChangeListener shelfListener = shelves ->
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    reloadLibraryCatalog();
                    if (inEditorMode) {
                        rebuildEditorShelfChips();
                        refreshEditorBookPickerList();
                        updateScopeSummaryTexts();
                    }
                    refreshListAndSummary();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_glossary);

        glossaryManager = GlossaryManager.getInstance(this);
        shelfManager = ShelfManager.getInstance(this);

        initViews();
        setupListeners();
        setupBackNavigation();
        reloadLibraryCatalog();

        glossaryManager.addListener(glossaryListener);
        shelfManager.addListener(shelfListener);
        ThemeManager.getInstance(this).register(this);

        showListMode();
        refreshListAndSummary();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadLibraryCatalog();
        if (inEditorMode) {
            rebuildEditorShelfChips();
            refreshEditorBookPickerList();
            updateScopeSummaryTexts();
        }
        refreshListAndSummary();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(resetDeleteConfirmRunnable);
        if (glossaryManager != null) {
            glossaryManager.removeListener(glossaryListener);
        }
        if (shelfManager != null) {
            shelfManager.removeListener(shelfListener);
        }
        ThemeManager.getInstance(this).unregister(this);
    }

    private void initViews() {
        rootView = findViewById(R.id.page_glossary_root);
        toolbarContainer = findViewById(R.id.toolbar_glossary_container);
        btnBack = findViewById(R.id.btn_glossary_back);
        tvPageTitle = findViewById(R.id.tv_glossary_page_title);
        tvPageSubtitle = findViewById(R.id.tv_glossary_page_subtitle);
        btnSearchToggle = findViewById(R.id.btn_glossary_search_toggle);
        btnAddTop = findViewById(R.id.btn_glossary_add_top);
        dividerToolbar = findViewById(R.id.divider_glossary_toolbar);

        layoutListMode = findViewById(R.id.layout_glossary_list_mode);
        layoutSearchBar = findViewById(R.id.layout_glossary_search_bar);
        ivSearchIcon = findViewById(R.id.iv_glossary_search_icon);
        etSearch = findViewById(R.id.et_glossary_search);
        btnSearchClear = findViewById(R.id.btn_glossary_search_clear);
        btnSearchClose = findViewById(R.id.btn_glossary_search_close);
        dividerSearch = findViewById(R.id.divider_glossary_search);
        chipFilterAll = findViewById(R.id.chip_glossary_filter_all);
        chipFilterGlobal = findViewById(R.id.chip_glossary_filter_global);
        chipFilterShelf = findViewById(R.id.chip_glossary_filter_shelf);
        chipFilterBook = findViewById(R.id.chip_glossary_filter_book);
        chipFilterInvalidated = findViewById(R.id.chip_glossary_filter_invalidated);
        scrollSubFilters = findViewById(R.id.scroll_glossary_subfilters);
        layoutSubFilters = findViewById(R.id.layout_glossary_subfilters);
        layoutInvalidatedBar = findViewById(R.id.layout_glossary_invalidated_bar);
        tvInvalidatedHint = findViewById(R.id.tv_glossary_invalidated_hint);
        btnClearInvalidated = findViewById(R.id.btn_glossary_clear_invalidated);
        dividerFilter = findViewById(R.id.divider_glossary_filter);
        rvGlossaryList = findViewById(R.id.rv_glossary_list);
        layoutEmpty = findViewById(R.id.layout_glossary_empty);
        ivEmptyIcon = findViewById(R.id.iv_glossary_empty_icon);
        tvEmptyTitle = findViewById(R.id.tv_glossary_empty_title);
        tvEmptyDesc = findViewById(R.id.tv_glossary_empty_desc);
        btnEmptyAction = findViewById(R.id.btn_glossary_empty_action);

        rvGlossaryList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new GlossaryAdapter(this);
        rvGlossaryList.setAdapter(adapter);
        itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView,
                                        @NonNull RecyclerView.ViewHolder viewHolder) {
                int dragFlags = adapter.getItemCount() > 1
                        ? (ItemTouchHelper.UP | ItemTouchHelper.DOWN)
                        : 0;
                return makeMovementFlags(dragFlags, 0);
            }

            @Override
            public boolean isLongPressDragEnabled() {
                // 由 TouchEffectHelper 长按回调触发 startDrag，避免长按未拖动松手时误触编辑页跳转
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int fromPos = viewHolder.getAdapterPosition();
                int toPos = target.getAdapterPosition();
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) {
                    return false;
                }
                return adapter.onItemMove(fromPos, toPos);
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                commitDragReorder();
            }
        });
        itemTouchHelper.attachToRecyclerView(rvGlossaryList);

        layoutEditorMode = findViewById(R.id.layout_glossary_editor_mode);
        scrollEditor = findViewById(R.id.scroll_glossary_editor);
        tvEditorDefaultsBanner = findViewById(R.id.tv_editor_defaults_banner);
        cardEditorPair = findViewById(R.id.card_editor_pair);
        tvLabelSource = findViewById(R.id.tv_editor_label_source);
        boxEditorSource = findViewById(R.id.box_editor_source);
        etEditorSource = findViewById(R.id.et_editor_source);
        btnClearSource = findViewById(R.id.btn_editor_clear_source);
        tvLabelTarget = findViewById(R.id.tv_editor_label_target);
        boxEditorTarget = findViewById(R.id.box_editor_target);
        etEditorTarget = findViewById(R.id.et_editor_target);
        btnClearTarget = findViewById(R.id.btn_editor_clear_target);

        cardEditorOptions = findViewById(R.id.card_editor_options);
        tvIgnoreCaseTitle = findViewById(R.id.tv_editor_ignore_case_title);
        switchIgnoreCase = findViewById(R.id.switch_editor_ignore_case);
        dividerEditorOptions = findViewById(R.id.divider_editor_options);
        rowEditorEnabled = findViewById(R.id.row_editor_enabled);
        tvEnabledTitle = findViewById(R.id.tv_editor_enabled_title);
        switchEnabled = findViewById(R.id.switch_editor_enabled);

        cardEditorScope = findViewById(R.id.card_editor_scope);
        tvScopeTitle = findViewById(R.id.tv_editor_scope_title);
        tvScopeSummary = findViewById(R.id.tv_editor_scope_summary);
        layoutScopeTabs = findViewById(R.id.layout_editor_scope_tabs);
        btnScopeGlobal = findViewById(R.id.btn_scope_global);
        btnScopeShelf = findViewById(R.id.btn_scope_shelf);
        btnScopeBook = findViewById(R.id.btn_scope_book);
        layoutCustomScope = findViewById(R.id.layout_editor_custom_scope);
        dividerEditorScope = findViewById(R.id.divider_editor_scope);
        tvScopeEmptyLibrary = findViewById(R.id.tv_scope_empty_library);
        layoutShelvesSection = findViewById(R.id.layout_scope_shelves_section);
        tvShelvesLabel = findViewById(R.id.tv_scope_shelves_label);
        tvShelvesCount = findViewById(R.id.tv_scope_shelves_count);
        layoutShelvesGrid = findViewById(R.id.layout_scope_shelves_grid);
        layoutBooksSection = findViewById(R.id.layout_scope_books_section);
        tvBooksLabel = findViewById(R.id.tv_scope_books_label);
        tvBooksCount = findViewById(R.id.tv_scope_books_count);
        boxBookPickerSearch = findViewById(R.id.box_book_picker_search);
        ivBookPickerSearch = findViewById(R.id.iv_book_picker_search);
        etBookPickerSearch = findViewById(R.id.et_book_picker_search);
        btnBookPickerClear = findViewById(R.id.btn_book_picker_clear);
        boxEditorBooksList = findViewById(R.id.box_editor_books_list);
        rvEditorBooks = findViewById(R.id.rv_editor_books);
        tvEditorBooksEmpty = findViewById(R.id.tv_editor_books_empty);

        rvEditorBooks.setLayoutManager(new LinearLayoutManager(this));
        bookPickerAdapter = new EditorBookPickerAdapter();
        rvEditorBooks.setAdapter(bookPickerAdapter);

        layoutEditorFooter = findViewById(R.id.layout_editor_footer);
        dividerEditorFooter = findViewById(R.id.divider_editor_footer);
        btnEditorDelete = findViewById(R.id.btn_editor_delete);
        btnEditorSaveSecondary = findViewById(R.id.btn_editor_save_secondary);
        btnEditorSavePrimary = findViewById(R.id.btn_editor_save_primary);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> handleBackNavigation());
        btnSearchToggle.setOnClickListener(v -> toggleSearchBar());
        TouchEffectHelper.attach(btnAddTop, 0.96f, v -> openAddEditor());

        btnSearchClear.setOnClickListener(v -> etSearch.setText(""));
        btnSearchClose.setOnClickListener(v -> closeSearchBar());
        etSearch.addTextChangedListener(new SimpleWatcher(text -> {
            searchQuery = text.trim();
            btnSearchClear.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
            refreshListAndSummary();
        }));
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(etSearch);
                return true;
            }
            return false;
        });

        chipFilterAll.setOnClickListener(v -> selectPrimaryFilter(FILTER_ALL));
        chipFilterGlobal.setOnClickListener(v -> selectPrimaryFilter(FILTER_GLOBAL));
        chipFilterShelf.setOnClickListener(v -> selectPrimaryFilter(FILTER_SHELF));
        chipFilterBook.setOnClickListener(v -> selectPrimaryFilter(FILTER_BOOK));
        chipFilterInvalidated.setOnClickListener(v -> selectPrimaryFilter(FILTER_INVALIDATED));
        btnClearInvalidated.setOnClickListener(v -> confirmClearInvalidated());

        btnEmptyAction.setOnClickListener(v -> {
            boolean hasAnyFilter = !searchQuery.isEmpty() || currentFilterMode != FILTER_ALL || selectedSubFilterKey != null;
            if (glossaryManager.getEntryCount() > 0 && hasAnyFilter) {
                searchQuery = "";
                etSearch.setText("");
                if (layoutSearchBar.getVisibility() == View.VISIBLE) {
                    closeSearchBar();
                }
                currentFilterMode = FILTER_ALL;
                selectedSubFilterKey = null;
                refreshListAndSummary();
            } else {
                openAddEditor();
            }
        });

        btnClearSource.setOnClickListener(v -> etEditorSource.setText(""));
        btnClearTarget.setOnClickListener(v -> etEditorTarget.setText(""));
        etEditorSource.addTextChangedListener(new SimpleWatcher(text ->
                btnClearSource.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE)));
        etEditorTarget.addTextChangedListener(new SimpleWatcher(text ->
                btnClearTarget.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE)));

        btnScopeGlobal.setOnClickListener(v -> selectEditorScopeType(GlossaryEntry.ScopeType.GLOBAL));
        btnScopeShelf.setOnClickListener(v -> selectEditorScopeType(GlossaryEntry.ScopeType.SHELF));
        btnScopeBook.setOnClickListener(v -> selectEditorScopeType(GlossaryEntry.ScopeType.BOOK));

        etBookPickerSearch.addTextChangedListener(new SimpleWatcher(text -> {
            bookPickerQuery = text.trim();
            btnBookPickerClear.setVisibility(bookPickerQuery.isEmpty() ? View.GONE : View.VISIBLE);
            refreshEditorBookPickerList();
        }));
        btnBookPickerClear.setOnClickListener(v -> etBookPickerSearch.setText(""));

        // 允许外层 ScrollView 内嵌的单本列表流畅上下滑动
        rvEditorBooks.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                if (rvEditorBooks.canScrollVertically(-1) || rvEditorBooks.canScrollVertically(1)) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            return false;
        });

        btnEditorSaveSecondary.setOnClickListener(v -> saveEditor(true));
        btnEditorSavePrimary.setOnClickListener(v -> saveEditor(false));
        btnEditorDelete.setOnClickListener(v -> handleInlineDeleteClick());
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });
    }

    private void handleBackNavigation() {
        if (inEditorMode) {
            showListMode();
        } else {
            finish();
        }
    }

    // =========================================================================
    // 列表模式：检索、分类、二级筛选、展示
    // =========================================================================

    private void showListMode() {
        inEditorMode = false;
        editingEntry = null;
        pendingDeleteConfirm = false;
        uiHandler.removeCallbacks(resetDeleteConfirmRunnable);
        hideKeyboard(etEditorSource);

        layoutEditorMode.setVisibility(View.GONE);
        layoutListMode.setVisibility(View.VISIBLE);
        btnSearchToggle.setVisibility(View.VISIBLE);
        btnAddTop.setVisibility(View.VISIBLE);
        tvPageTitle.setText(R.string.glossary_page_title);
        tvPageSubtitle.setVisibility(View.VISIBLE);
        refreshListAndSummary();
    }

    private void selectPrimaryFilter(int mode) {
        if (currentFilterMode != mode) {
            currentFilterMode = mode;
            selectedSubFilterKey = null;
            refreshListAndSummary();
        }
    }

    private void toggleSearchBar() {
        if (layoutSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            layoutSearchBar.setVisibility(View.VISIBLE);
            dividerSearch.setVisibility(View.VISIBLE);
            etSearch.requestFocus();
            showKeyboard(etSearch);
        }
    }

    private void closeSearchBar() {
        etSearch.setText("");
        searchQuery = "";
        btnSearchClear.setVisibility(View.GONE);
        layoutSearchBar.setVisibility(View.GONE);
        dividerSearch.setVisibility(View.GONE);
        hideKeyboard(etSearch);
        refreshListAndSummary();
    }

    private void reloadLibraryCatalog() {
        libraryShelves.clear();
        libraryBooks.clear();
        shelfNamesById.clear();
        bookTitlesByUri.clear();
        if (shelfManager == null) {
            return;
        }

        List<Shelf> shelves = shelfManager.getAllShelves();
        Set<String> seenNormUris = new LinkedHashSet<>();
        for (Shelf shelf : shelves) {
            if (shelf == null || shelf.getId() == null) continue;
            String shelfId = shelf.getId().trim();
            String shelfName = shelf.getName() != null && !shelf.getName().trim().isEmpty()
                    ? shelf.getName().trim() : getString(R.string.glossary_unnamed_shelf);
            List<ShelfBook> books = shelf.getBooks();
            int bookCount = books != null ? books.size() : 0;
            libraryShelves.add(new ShelfOption(shelfId, shelfName, bookCount));
            shelfNamesById.put(shelfId, shelfName);

            if (books != null) {
                for (ShelfBook book : books) {
                    if (book == null || book.getUri() == null || book.getUri().trim().isEmpty()) {
                        continue;
                    }
                    String rawUri = book.getUri().trim();
                    String title = resolveBookTitleText(book);
                    bookTitlesByUri.put(rawUri, title);
                    String normUri = StorageUriNormalizer.normalizeUriKey(rawUri);
                    if (!normUri.isEmpty()) {
                        bookTitlesByUri.put(normUri, title);
                    }
                    String dedupKey = !normUri.isEmpty() ? normUri : rawUri;
                    if (seenNormUris.add(dedupKey)) {
                        libraryBooks.add(new BookOption(rawUri, normUri, title, shelfName));
                    }
                }
            }
        }
    }

    @NonNull
    private String resolveBookTitleText(@NonNull ShelfBook book) {
        String title = book.getDisplayTitle();
        if (title != null && !title.trim().isEmpty()) {
            return title.trim();
        }
        String name = book.getDisplayName();
        return (name != null && !name.trim().isEmpty()) ? name.trim() : getString(R.string.glossary_unnamed_book);
    }

    private void refreshListAndSummary() {
        List<GlossaryEntry> allEntries = glossaryManager.getAllEntries();
        int total = allEntries.size();
        int enabledCount = 0;
        int globalCount = 0;
        int shelfCount = 0;
        int bookCount = 0;

        for (GlossaryEntry e : allEntries) {
            if (e.isEnabled()) enabledCount++;
            switch (e.getScopeType()) {
                case GLOBAL:
                    globalCount++;
                    break;
                case SHELF:
                    shelfCount++;
                    break;
                case BOOK:
                    bookCount++;
                    break;
            }
        }

        Map<String, GlossaryEntry> supersededByMap = glossaryManager.findSupersededEntries();
        int invalidatedCount = supersededByMap.size();

        if (!inEditorMode) {
            if (total == 0) {
                tvPageSubtitle.setText(R.string.glossary_subtitle_empty);
            } else if (invalidatedCount > 0) {
                tvPageSubtitle.setText(getString(
                        R.string.glossary_subtitle_with_invalidated, total));
            } else {
                tvPageSubtitle.setText(getString(R.string.glossary_subtitle_normal, total));
            }
        }

        chipFilterAll.setText(getString(R.string.glossary_filter_all_format, total));
        chipFilterGlobal.setText(getString(R.string.glossary_filter_global_format, globalCount));
        chipFilterShelf.setText(getString(R.string.glossary_filter_shelf_format, shelfCount));
        chipFilterBook.setText(getString(R.string.glossary_filter_book_format, bookCount));
        if (invalidatedCount > 0) {
            chipFilterInvalidated.setVisibility(View.VISIBLE);
            chipFilterInvalidated.setText(getString(R.string.glossary_filter_invalidated_format, invalidatedCount));
        } else {
            chipFilterInvalidated.setVisibility(View.GONE);
            if (currentFilterMode == FILTER_INVALIDATED) {
                currentFilterMode = FILTER_ALL;
                selectedSubFilterKey = null;
            }
        }
        updatePrimaryFilterChipTheme();

        rebuildSecondaryFilterChips(allEntries);

        List<GlossaryEntry> filtered = filterEntries(allEntries, supersededByMap);
        visibleFilteredEntries.clear();
        visibleFilteredEntries.addAll(filtered);
        adapter.setItems(filtered, supersededByMap, shelfNamesById, bookTitlesByUri);

        boolean showInvalidatedBar = currentFilterMode == FILTER_INVALIDATED && !filtered.isEmpty();
        layoutInvalidatedBar.setVisibility(showInvalidatedBar ? View.VISIBLE : View.GONE);
        if (showInvalidatedBar) {
            if (searchQuery.isEmpty()) {
                tvInvalidatedHint.setText(getString(R.string.glossary_invalidated_hint_all, filtered.size()));
            } else {
                tvInvalidatedHint.setText(getString(R.string.glossary_invalidated_hint_search, filtered.size()));
            }
        }

        boolean showEmpty = filtered.isEmpty();
        rvGlossaryList.setVisibility(showEmpty ? View.GONE : View.VISIBLE);
        layoutEmpty.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
        if (showEmpty) {
            boolean hasCondition = total > 0 && (!searchQuery.isEmpty() || currentFilterMode != FILTER_ALL || selectedSubFilterKey != null);
            if (hasCondition) {
                tvEmptyTitle.setText(R.string.glossary_empty_search_title);
                tvEmptyDesc.setText(R.string.glossary_empty_search_desc);
                btnEmptyAction.setText(R.string.glossary_empty_search_btn);
            } else {
                tvEmptyTitle.setText(R.string.glossary_empty_title);
                tvEmptyDesc.setText(R.string.glossary_empty_default_desc);
                btnEmptyAction.setText(R.string.glossary_empty_btn_add_first);
            }
        }
    }

    private void rebuildSecondaryFilterChips(@NonNull List<GlossaryEntry> allEntries) {
        layoutSubFilters.removeAllViews();
        subFilterChipViews.clear();

        if (currentFilterMode != FILTER_SHELF && currentFilterMode != FILTER_BOOK) {
            scrollSubFilters.setVisibility(View.GONE);
            selectedSubFilterKey = null;
            return;
        }

        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        int categoryTotal = 0;

        if (currentFilterMode == FILTER_SHELF) {
            for (GlossaryEntry e : allEntries) {
                if (!e.isShelfScope() || e.getShelfId() == null) continue;
                categoryTotal++;
                String sId = e.getShelfId();
                counts.put(sId, counts.getOrDefault(sId, 0) + 1);
                if (!labels.containsKey(sId)) {
                    String name = shelfNamesById.get(sId);
                    labels.put(sId, (name != null && !name.isEmpty()) ? name : getString(R.string.glossary_deleted_shelf));
                }
            }
        } else {
            for (GlossaryEntry e : allEntries) {
                if (!e.isBookScope() || e.getBookUri() == null) continue;
                categoryTotal++;
                String rawUri = e.getBookUri();
                String key = normalizeBookFilterKey(rawUri);
                counts.put(key, counts.getOrDefault(key, 0) + 1);
                if (!labels.containsKey(key)) {
                    labels.put(key, "《" + resolveBookDisplayTitle(rawUri) + "》");
                }
            }
        }

        if (counts.isEmpty()) {
            scrollSubFilters.setVisibility(View.GONE);
            selectedSubFilterKey = null;
            return;
        }

        if (selectedSubFilterKey != null && !counts.containsKey(selectedSubFilterKey)) {
            selectedSubFilterKey = null;
        }

        scrollSubFilters.setVisibility(View.VISIBLE);
        String allLabel = getString(
                R.string.glossary_subfilter_item_count,
                getString(currentFilterMode == FILTER_SHELF
                        ? R.string.glossary_subfilter_all_shelves
                        : R.string.glossary_subfilter_all_books),
                categoryTotal);
        addSecondaryFilterChip(null, allLabel);

        for (Map.Entry<String, Integer> item : counts.entrySet()) {
            String key = item.getKey();
            String label = labels.get(key) + " (" + item.getValue() + ")";
            addSecondaryFilterChip(key, label);
        }
        updateSecondaryChipTheme();
    }

    private void addSecondaryFilterChip(@Nullable String key, @NonNull String label) {
        TextView chip = new TextView(this);
        float density = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Math.round(7 * density));
        chip.setLayoutParams(lp);
        chip.setPadding(Math.round(11 * density), Math.round(5 * density),
                Math.round(11 * density), Math.round(5 * density));
        chip.setTextSize(11.5f);
        chip.setMaxLines(1);
        chip.setText(label);
        chip.setTag(key);
        chip.setOnClickListener(v -> {
            selectedSubFilterKey = key;
            updateSecondaryChipTheme();
            refreshListAndSummary();
        });
        layoutSubFilters.addView(chip);
        subFilterChipViews.add(chip);
    }

    @NonNull
    private List<GlossaryEntry> filterEntries(@NonNull List<GlossaryEntry> allEntries,
                                              @NonNull Map<String, GlossaryEntry> supersededByMap) {
        List<GlossaryEntry> out = new ArrayList<>();
        String qLower = searchQuery.toLowerCase(Locale.ROOT);
        for (GlossaryEntry entry : allEntries) {
            if (!matchesCategoryFilter(entry, supersededByMap)) {
                continue;
            }
            if (!qLower.isEmpty() && !matchesSearchQuery(entry, qLower)) {
                continue;
            }
            out.add(entry);
        }
        return out;
    }

    private boolean matchesCategoryFilter(@NonNull GlossaryEntry entry,
                                          @NonNull Map<String, GlossaryEntry> supersededByMap) {
        switch (currentFilterMode) {
            case FILTER_GLOBAL:
                return entry.isGlobal();
            case FILTER_SHELF:
                if (!entry.isShelfScope() || entry.getShelfId() == null) return false;
                return selectedSubFilterKey == null || selectedSubFilterKey.equals(entry.getShelfId());
            case FILTER_BOOK:
                if (!entry.isBookScope() || entry.getBookUri() == null) return false;
                return selectedSubFilterKey == null || selectedSubFilterKey.equals(normalizeBookFilterKey(entry.getBookUri()));
            case FILTER_INVALIDATED:
                return supersededByMap.containsKey(entry.getId());
            case FILTER_ALL:
            default:
                return true;
        }
    }

    private boolean matchesSearchQuery(@NonNull GlossaryEntry entry, @NonNull String qLower) {
        if (entry.getSource().toLowerCase(Locale.ROOT).contains(qLower)
                || entry.getTarget().toLowerCase(Locale.ROOT).contains(qLower)) {
            return true;
        }
        switch (entry.getScopeType()) {
            case GLOBAL:
                return getString(R.string.glossary_search_global_keyword).toLowerCase(Locale.ROOT).contains(qLower);
            case SHELF:
                if (entry.getShelfId() != null) {
                    String name = shelfNamesById.get(entry.getShelfId());
                    return name != null && name.toLowerCase(Locale.ROOT).contains(qLower);
                }
                return false;
            case BOOK:
                if (entry.getBookUri() != null) {
                    String title = resolveBookDisplayTitle(entry.getBookUri());
                    return title.toLowerCase(Locale.ROOT).contains(qLower);
                }
                return false;
            default:
                return false;
        }
    }

    @NonNull
    private String normalizeBookFilterKey(@NonNull String rawUri) {
        String norm = StorageUriNormalizer.normalizeUriKey(rawUri);
        return !norm.isEmpty() ? norm : rawUri;
    }

    @NonNull
    private String resolveBookDisplayTitle(@NonNull String rawUri) {
        String direct = bookTitlesByUri.get(rawUri);
        if (direct != null && !direct.isEmpty()) return direct;
        String norm = StorageUriNormalizer.normalizeUriKey(rawUri);
        if (!norm.isEmpty()) {
            String byNorm = bookTitlesByUri.get(norm);
            if (byNorm != null && !byNorm.isEmpty()) return byNorm;
        }
        return getString(R.string.glossary_removed_book);
    }

    // =========================================================================
    // Adapter 回调
    // =========================================================================

    @Override
    public void onItemClick(@NonNull GlossaryEntry entry) {
        openEditEditor(entry);
    }

    @Override
    public void onToggleEnabled(@NonNull GlossaryEntry entry, boolean enabled) {
        glossaryManager.setEntryEnabled(entry.getId(), enabled);
    }

    @Override
    public void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder) {
        if (itemTouchHelper != null && adapter.getItemCount() > 1) {
            itemTouchHelper.startDrag(viewHolder);
        }
    }

    private void commitDragReorder() {
        List<String> orderedIds = adapter.getOrderedEntryIds();
        glossaryManager.reorderSubset(orderedIds);
    }

    // =========================================================================
    // 页内原生编辑模式（新增套用默认设置 / 保存并继续 / 两步内联删除）
    // =========================================================================

    private void openAddEditor() {
        reloadLibraryCatalog();
        inEditorMode = true;
        editingEntry = null;
        pendingDeleteConfirm = false;
        uiHandler.removeCallbacks(resetDeleteConfirmRunnable);

        GlossaryDefaults defaults = glossaryManager.getLastAddDefaults();
        editorScopeType = defaults.getScopeType();
        editorSelectedShelfId = null;
        editorSelectedBookUri = null;
        if (editorScopeType == GlossaryEntry.ScopeType.SHELF) {
            String defShelfId = defaults.getScopeId();
            if (defShelfId != null && shelfNamesById.containsKey(defShelfId)) {
                editorSelectedShelfId = defShelfId;
            } else {
                editorScopeType = GlossaryEntry.ScopeType.GLOBAL;
            }
        } else if (editorScopeType == GlossaryEntry.ScopeType.BOOK) {
            BookOption matched = findLibraryBook(defaults.getScopeId());
            if (matched != null) {
                editorSelectedBookUri = matched.rawUri;
            } else {
                editorScopeType = GlossaryEntry.ScopeType.GLOBAL;
            }
        }

        etEditorSource.setText("");
        etEditorTarget.setText("");
        switchIgnoreCase.setChecked(defaults.isIgnoreCase());
        switchEnabled.setChecked(true);

        boolean hasEntriesBefore = glossaryManager.getEntryCount() > 0;
        if (hasEntriesBefore) {
            tvEditorDefaultsBanner.setText(R.string.glossary_editor_defaults_banner);
            tvEditorDefaultsBanner.setVisibility(View.VISIBLE);
        } else {
            tvEditorDefaultsBanner.setVisibility(View.GONE);
        }

        enterEditorUi(getString(R.string.glossary_editor_add_title));
        etEditorSource.requestFocus();
        showKeyboard(etEditorSource);
    }

    private void openEditEditor(@NonNull GlossaryEntry entry) {
        reloadLibraryCatalog();
        inEditorMode = true;
        editingEntry = entry;
        pendingDeleteConfirm = false;
        uiHandler.removeCallbacks(resetDeleteConfirmRunnable);

        editorScopeType = entry.getScopeType();
        editorSelectedShelfId = entry.getShelfId();
        if (entry.isBookScope() && entry.getBookUri() != null) {
            BookOption matched = findLibraryBook(entry.getBookUri());
            editorSelectedBookUri = matched != null ? matched.rawUri : entry.getBookUri();
        } else {
            editorSelectedBookUri = null;
        }

        etEditorSource.setText(entry.getSource());
        etEditorTarget.setText(entry.getTarget());
        switchIgnoreCase.setChecked(entry.isIgnoreCase());
        switchEnabled.setChecked(entry.isEnabled());
        tvEditorDefaultsBanner.setVisibility(View.GONE);

        enterEditorUi(getString(R.string.glossary_editor_edit_title));
    }

    private void enterEditorUi(@NonNull String title) {
        layoutListMode.setVisibility(View.GONE);
        btnSearchToggle.setVisibility(View.GONE);
        btnAddTop.setVisibility(View.GONE);
        layoutEditorMode.setVisibility(View.VISIBLE);

        tvPageTitle.setText(title);
        tvPageSubtitle.setVisibility(View.GONE);

        bookPickerQuery = "";
        etBookPickerSearch.setText("");
        btnBookPickerClear.setVisibility(View.GONE);

        boolean isAdd = (editingEntry == null);
        if (dividerEditorOptions != null) {
            dividerEditorOptions.setVisibility(isAdd ? View.GONE : View.VISIBLE);
        }
        if (rowEditorEnabled != null) {
            rowEditorEnabled.setVisibility(isAdd ? View.GONE : View.VISIBLE);
        }
        btnEditorDelete.setVisibility(isAdd ? View.GONE : View.VISIBLE);
        btnEditorSaveSecondary.setVisibility(isAdd ? View.VISIBLE : View.GONE);
        btnEditorSavePrimary.setText(isAdd ? R.string.common_save : R.string.glossary_editor_btn_save_modify);
        btnEditorSavePrimary.setIconResource(isAdd ? R.drawable.ic_save : R.drawable.ic_check);
        updateEditorFooterButtonWeights(isAdd);

        updateScopeSegmentUi();
        updateScopeSummaryTexts();
        updateEditorFooterTheme();
        scrollEditor.post(() -> {
            scrollEditor.scrollTo(0, 0);
            rebuildEditorShelfChips();
            refreshEditorBookPickerList();
        });
    }

    private void selectEditorScopeType(@NonNull GlossaryEntry.ScopeType nextType) {
        if (editorScopeType != nextType) {
            editorScopeType = nextType;
            updateScopeSegmentUi();
            updateScopeSummaryTexts();
            if (nextType == GlossaryEntry.ScopeType.SHELF) {
                layoutShelvesGrid.post(this::rebuildEditorShelfChips);
            } else if (nextType == GlossaryEntry.ScopeType.BOOK) {
                refreshEditorBookPickerList();
            }
        }
    }

    @Nullable
    private BookOption findLibraryBook(@Nullable String rawUri) {
        if (rawUri == null) return null;
        String targetNorm = StorageUriNormalizer.normalizeUriKey(rawUri);
        for (BookOption opt : libraryBooks) {
            if (rawUri.equals(opt.rawUri)) {
                return opt;
            }
            if (!targetNorm.isEmpty() && targetNorm.equals(opt.normUri)) {
                return opt;
            }
        }
        return null;
    }

    private boolean isBookSelected(@NonNull BookOption opt) {
        if (editorSelectedBookUri == null) {
            return false;
        }
        if (editorSelectedBookUri.equals(opt.rawUri)) {
            return true;
        }
        return !opt.normUri.isEmpty() && opt.normUri.equals(StorageUriNormalizer.normalizeUriKey(editorSelectedBookUri));
    }

    private void selectBookOption(@NonNull BookOption opt) {
        if (!isBookSelected(opt)) {
            editorSelectedBookUri = opt.rawUri;
            updateScopeSummaryTexts();
            bookPickerAdapter.notifyDataSetChanged();
        }
    }

    private void updateScopeSegmentUi() {
        ThemePalette p = resolvePalette();
        float density = getResources().getDisplayMetrics().density;

        GradientDrawable tabsBg = new GradientDrawable();
        tabsBg.setCornerRadius(10 * density);
        tabsBg.setColor(p.surfaceBg);
        layoutScopeTabs.setBackground(tabsBg);

        styleScopeTab(btnScopeGlobal, editorScopeType == GlossaryEntry.ScopeType.GLOBAL, p, density);
        styleScopeTab(btnScopeShelf, editorScopeType == GlossaryEntry.ScopeType.SHELF, p, density);
        styleScopeTab(btnScopeBook, editorScopeType == GlossaryEntry.ScopeType.BOOK, p, density);

        if (editorScopeType == GlossaryEntry.ScopeType.GLOBAL) {
            layoutCustomScope.setVisibility(View.GONE);
            return;
        }

        layoutCustomScope.setVisibility(View.VISIBLE);
        if (editorScopeType == GlossaryEntry.ScopeType.SHELF) {
            boolean hasShelves = !libraryShelves.isEmpty();
            tvScopeEmptyLibrary.setText(R.string.glossary_editor_empty_shelves);
            tvScopeEmptyLibrary.setVisibility(hasShelves ? View.GONE : View.VISIBLE);
            layoutShelvesSection.setVisibility(hasShelves ? View.VISIBLE : View.GONE);
            layoutBooksSection.setVisibility(View.GONE);
        } else {
            boolean hasBooks = !libraryBooks.isEmpty();
            tvScopeEmptyLibrary.setText(R.string.glossary_editor_empty_books);
            tvScopeEmptyLibrary.setVisibility(hasBooks ? View.GONE : View.VISIBLE);
            layoutShelvesSection.setVisibility(View.GONE);
            layoutBooksSection.setVisibility(hasBooks ? View.VISIBLE : View.GONE);
        }
    }

    private void styleScopeTab(@NonNull TextView tab,
                               boolean active,
                               @NonNull ThemePalette p,
                               float density) {
        if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(p.cardBg);
            bg.setStroke(Math.max(1, Math.round(1 * density)), p.accent);
            tab.setBackground(bg);
            tab.setTextColor(p.accent);
            tab.setTypeface(null, Typeface.BOLD);
        } else {
            tab.setBackground(null);
            tab.setTextColor(p.textSecondary);
            tab.setTypeface(null, Typeface.NORMAL);
        }
    }

    private void rebuildEditorShelfChips() {
        layoutShelvesGrid.removeAllViews();
        editorShelfChipViews.clear();

        if (libraryShelves.isEmpty()) {
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int availWidth = layoutShelvesGrid.getWidth();
        if (availWidth <= 0) {
            availWidth = getResources().getDisplayMetrics().widthPixels - Math.round(64 * density);
        }
        int spacingPx = Math.round(8 * density);

        LinearLayout currentRow = newRowLayout(0);
        int currentRowWidth = 0;

        for (ShelfOption shelf : libraryShelves) {
            TextView chip = createShelfToggleChip(shelf, density);
            chip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int chipWidth = chip.getMeasuredWidth();

            if (currentRow.getChildCount() > 0 && currentRowWidth + spacingPx + chipWidth > availWidth) {
                layoutShelvesGrid.addView(currentRow);
                currentRow = newRowLayout(spacingPx);
                currentRowWidth = 0;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (currentRow.getChildCount() > 0) {
                lp.setMarginStart(spacingPx);
            }
            chip.setLayoutParams(lp);
            currentRow.addView(chip);
            currentRowWidth += (currentRow.getChildCount() > 1 ? spacingPx : 0) + chipWidth;
            editorShelfChipViews.add(chip);
        }
        if (currentRow.getChildCount() > 0) {
            layoutShelvesGrid.addView(currentRow);
        }
        updateEditorShelfChipThemes();
    }

    @NonNull
    private LinearLayout newRowLayout(int topMarginPx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        row.setLayoutParams(lp);
        return row;
    }

    @NonNull
    private TextView createShelfToggleChip(@NonNull ShelfOption shelf, float density) {
        TextView chip = new TextView(this);
        chip.setPadding(Math.round(12 * density), Math.round(6 * density),
                Math.round(12 * density), Math.round(6 * density));
        chip.setTextSize(12.5f);
        chip.setMaxLines(1);
        chip.setTag(shelf);
        updateSingleShelfChipText(chip, shelf, shelf.id.equals(editorSelectedShelfId));
        chip.setOnClickListener(v -> {
            if (!shelf.id.equals(editorSelectedShelfId)) {
                editorSelectedShelfId = shelf.id;
                updateEditorShelfChipThemes();
                updateScopeSummaryTexts();
            }
        });
        return chip;
    }

    private void updateSingleShelfChipText(@NonNull TextView chip, @NonNull ShelfOption shelf, boolean selected) {
        chip.setText((selected ? "✓ " : "") + shelf.name + " (" + shelf.bookCount + ")");
    }

    private void updateEditorShelfChipThemes() {
        ThemePalette p = resolvePalette();
        float density = getResources().getDisplayMetrics().density;
        for (TextView chip : editorShelfChipViews) {
            ShelfOption shelf = (ShelfOption) chip.getTag();
            boolean selected = shelf != null && shelf.id.equals(editorSelectedShelfId);
            if (shelf != null) {
                updateSingleShelfChipText(chip, shelf, selected);
            }
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(16 * density);
            if (selected) {
                bg.setColor((p.accent & 0x00FFFFFF) | 0x1E000000);
                bg.setStroke(Math.max(1, Math.round(1.2f * density)), p.accent);
                chip.setTextColor(p.accent);
                chip.setTypeface(null, Typeface.BOLD);
            } else {
                bg.setColor(p.surfaceBg);
                bg.setStroke(Math.max(1, Math.round(1 * density)), p.divider);
                chip.setTextColor(p.textSecondary);
                chip.setTypeface(null, Typeface.NORMAL);
            }
            chip.setBackground(bg);
        }
    }

    private void refreshEditorBookPickerList() {
        List<BookOption> filtered = new ArrayList<>();
        String qLower = bookPickerQuery.toLowerCase(Locale.ROOT);
        for (BookOption opt : libraryBooks) {
            if (!qLower.isEmpty()) {
                boolean matchTitle = opt.title.toLowerCase(Locale.ROOT).contains(qLower);
                boolean matchShelf = opt.shelfName.toLowerCase(Locale.ROOT).contains(qLower);
                if (!matchTitle && !matchShelf) {
                    continue;
                }
            }
            filtered.add(opt);
        }
        bookPickerAdapter.setItems(filtered);
        boolean empty = filtered.isEmpty();
        rvEditorBooks.setVisibility(empty ? View.GONE : View.VISIBLE);
        tvEditorBooksEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            tvEditorBooksEmpty.setText(R.string.glossary_editor_books_empty);
        }
    }

    private void updateScopeSummaryTexts() {
        switch (editorScopeType) {
            case GLOBAL:
                tvScopeSummary.setText(R.string.glossary_editor_scope_global);
                tvShelvesCount.setText(R.string.common_unselected);
                tvBooksCount.setText(R.string.common_unselected);
                break;
            case SHELF: {
                String shelfName = (editorSelectedShelfId != null) ? shelfNamesById.get(editorSelectedShelfId) : null;
                if (editorSelectedShelfId != null) {
                    String display = (shelfName != null && !shelfName.isEmpty())
                            ? shelfName : getString(R.string.glossary_deleted_shelf);
                    tvScopeSummary.setText(getString(R.string.glossary_scope_shelf_prefix, display));
                    tvShelvesCount.setText(display);
                } else {
                    tvScopeSummary.setText(R.string.glossary_editor_pick_one_shelf);
                    tvShelvesCount.setText(R.string.common_unselected);
                }
                break;
            }
            case BOOK: {
                if (editorSelectedBookUri != null) {
                    String title = resolveBookDisplayTitle(editorSelectedBookUri);
                    tvScopeSummary.setText(getString(R.string.glossary_scope_book_format, title));
                    tvBooksCount.setText(title);
                } else {
                    tvScopeSummary.setText(R.string.glossary_editor_pick_one_book);
                    tvBooksCount.setText(R.string.common_unselected);
                }
                break;
            }
        }
    }

    private void saveEditor(boolean continueAdding) {
        String source = etEditorSource.getText() != null ? etEditorSource.getText().toString().trim() : "";
        String target = etEditorTarget.getText() != null ? etEditorTarget.getText().toString().trim() : "";

        if (source.isEmpty()) {
            etEditorSource.requestFocus();
            Toast.makeText(this, R.string.glossary_toast_empty_source, Toast.LENGTH_SHORT).show();
            return;
        }
        if (target.isEmpty()) {
            etEditorTarget.requestFocus();
            Toast.makeText(this, R.string.glossary_toast_empty_target, Toast.LENGTH_SHORT).show();
            return;
        }
        String scopeId = null;
        if (editorScopeType == GlossaryEntry.ScopeType.SHELF) {
            if (editorSelectedShelfId == null || editorSelectedShelfId.trim().isEmpty()) {
                Toast.makeText(this, R.string.glossary_toast_pick_shelf, Toast.LENGTH_SHORT).show();
                return;
            }
            scopeId = editorSelectedShelfId;
        } else if (editorScopeType == GlossaryEntry.ScopeType.BOOK) {
            if (editorSelectedBookUri == null || editorSelectedBookUri.trim().isEmpty()) {
                Toast.makeText(this, R.string.glossary_toast_pick_book, Toast.LENGTH_SHORT).show();
                return;
            }
            scopeId = editorSelectedBookUri;
        }

        boolean ignoreCase = switchIgnoreCase.isChecked();
        boolean enabled = switchEnabled.isChecked();

        if (editingEntry == null) {
            GlossaryEntry added = glossaryManager.addEntry(
                    source, target, editorScopeType, scopeId, ignoreCase, enabled
            );
            if (added == null) {
                Toast.makeText(this, R.string.glossary_toast_save_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            if (continueAdding) {
                etEditorSource.setText("");
                etEditorTarget.setText("");
                btnClearSource.setVisibility(View.GONE);
                btnClearTarget.setVisibility(View.GONE);
                tvEditorDefaultsBanner.setText(getString(
                        R.string.glossary_editor_saved_continue_banner, added.getSource(), added.getTarget()));
                tvEditorDefaultsBanner.setVisibility(View.VISIBLE);
                etEditorSource.requestFocus();
                scrollEditor.smoothScrollTo(0, 0);
            } else {
                Toast.makeText(this, R.string.glossary_toast_saved, Toast.LENGTH_SHORT).show();
                showListMode();
            }
        } else {
            GlossaryEntry updated = glossaryManager.updateEntry(
                    editingEntry.getId(), source, target, editorScopeType, scopeId, ignoreCase, enabled
            );
            if (updated == null) {
                Toast.makeText(this, R.string.glossary_toast_update_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, R.string.glossary_toast_updated, Toast.LENGTH_SHORT).show();
            showListMode();
        }
    }

    private void handleInlineDeleteClick() {
        if (editingEntry == null) {
            return;
        }
        if (!pendingDeleteConfirm) {
            pendingDeleteConfirm = true;
            updateEditorFooterTheme();
            uiHandler.removeCallbacks(resetDeleteConfirmRunnable);
            uiHandler.postDelayed(resetDeleteConfirmRunnable, DELETE_CONFIRM_TIMEOUT_MS);
            return;
        }
        uiHandler.removeCallbacks(resetDeleteConfirmRunnable);
        pendingDeleteConfirm = false;
        glossaryManager.deleteEntry(editingEntry.getId());
        Toast.makeText(this, R.string.glossary_toast_deleted, Toast.LENGTH_SHORT).show();
        showListMode();
    }

    private void confirmClearInvalidated() {
        if (visibleFilteredEntries.isEmpty()) {
            return;
        }
        List<String> targetIds = new ArrayList<>(visibleFilteredEntries.size());
        for (GlossaryEntry entry : visibleFilteredEntries) {
            targetIds.add(entry.getId());
        }
        int count = targetIds.size();
        String message = searchQuery.isEmpty()
                ? getString(R.string.glossary_clear_invalid_msg_all, count)
                : getString(R.string.glossary_clear_invalid_msg_search, count);

        new ZReaderConfirmDialog.Builder(this)
                .setThemePalette(resolvePalette())
                .setDangerous(true)
                .setTitle(getString(R.string.glossary_clear_invalid_title))
                .setMessage(message)
                .setNegativeButton(getString(R.string.common_cancel), null)
                .setPositiveButton(getString(R.string.glossary_clear_invalid_confirm), dialog -> {
                    int deleted = glossaryManager.deleteEntries(targetIds);
                    if (deleted > 0) {
                        Toast.makeText(this, getString(R.string.glossary_toast_cleared_invalid, deleted), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    // =========================================================================
    // 主题绑定 (Themable)
    // =========================================================================

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @NonNull
    private ThemePalette resolvePalette() {
        return currentPalette != null ? currentPalette : ThemeManager.getInstance(this).getAppPalette();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        float density = getResources().getDisplayMetrics().density;

        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnBack, btnSearchToggle);
        ThemeBinder.bindTextColor(palette.primaryText, tvPageTitle);
        ThemeBinder.bindTextColor(palette.textSecondary, tvPageSubtitle);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar, dividerSearch, dividerFilter,
                dividerEditorOptions, dividerEditorScope, dividerEditorFooter);

        int addFg = ThemePalette.getContrastTextColor(palette.accent);
        btnAddTop.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
        btnAddTop.setTextColor(addFg);
        btnAddTop.setIconTint(ColorStateList.valueOf(addFg));

        // 搜索条
        layoutSearchBar.setBackgroundColor(palette.surfaceBg);
        ThemeBinder.bindIconTint(palette.textMuted, ivSearchIcon, ivEmptyIcon, ivBookPickerSearch);
        ThemeBinder.bindTextColor(palette.primaryText, etSearch, etEditorSource, etEditorTarget, etBookPickerSearch);
        ThemeBinder.bindHintTextColor(palette.textMuted, etSearch, etEditorSource, etEditorTarget, etBookPickerSearch);
        ThemeBinder.bindImageButtonTint(palette.textMuted, btnSearchClear, btnClearSource, btnClearTarget, btnBookPickerClear);
        ThemeBinder.bindImageButtonTint(palette.textSecondary, btnSearchClose);

        // 空状态
        ThemeBinder.bindTextColor(palette.textSecondary, tvEmptyTitle);
        ThemeBinder.bindTextColor(palette.textMuted, tvEmptyDesc);
        btnEmptyAction.setTextColor(palette.accent);
        btnEmptyAction.setStrokeColor(ColorStateList.valueOf(palette.accent));

        // 筛选条与列表
        updatePrimaryFilterChipTheme();
        updateSecondaryChipTheme();
        ThemeBinder.bindTextColor(palette.textSecondary, tvInvalidatedHint);
        btnClearInvalidated.setTextColor(palette.errorInfo);
        btnClearInvalidated.setIconTint(ColorStateList.valueOf(palette.errorInfo));
        btnClearInvalidated.setStrokeColor(ColorStateList.valueOf(palette.errorInfo));
        btnClearInvalidated.setStrokeWidth(Math.max(1, Math.round(1.0f * density)));
        adapter.setPalette(palette);

        // 编辑卡片与输入控件
        ThemeBinder.bindCard(palette.cardBg, palette.divider, cardEditorPair, cardEditorOptions, cardEditorScope);

        GradientDrawable defaultsBannerBg = new GradientDrawable();
        defaultsBannerBg.setCornerRadius(10 * density);
        defaultsBannerBg.setColor((palette.accent & 0x00FFFFFF) | 0x14000000);
        tvEditorDefaultsBanner.setBackground(defaultsBannerBg);
        tvEditorDefaultsBanner.setTextColor(palette.accent);

        ThemeBinder.bindTextColor(palette.primaryText, tvLabelSource, tvLabelTarget,
                tvIgnoreCaseTitle, tvEnabledTitle, tvScopeTitle, tvShelvesLabel, tvBooksLabel);
        ThemeBinder.bindTextColor(palette.textMuted, tvScopeEmptyLibrary, tvEditorBooksEmpty,
                tvShelvesCount, tvBooksCount);
        tvScopeSummary.setTextColor(palette.accent);

        styleInputBox(boxEditorSource, palette, density);
        styleInputBox(boxEditorTarget, palette, density);
        styleInputBox(boxBookPickerSearch, palette, density);
        styleInputBox(boxEditorBooksList, palette, density);

        ThemeBinder.bindSwitch(switchIgnoreCase, palette.accent);
        ThemeBinder.bindSwitch(switchEnabled, palette.accent);

        updateScopeSegmentUi();
        updateEditorShelfChipThemes();
        bookPickerAdapter.notifyDataSetChanged();

        layoutEditorFooter.setBackgroundColor(palette.barBg);
        updateEditorFooterTheme();
    }

    private void styleInputBox(@Nullable View box, @NonNull ThemePalette p, float density) {
        if (box == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(10 * density);
        bg.setColor(p.surfaceBg);
        bg.setStroke(Math.max(1, Math.round(1 * density)), p.divider);
        box.setBackground(bg);
    }

    private void updatePrimaryFilterChipTheme() {
        ThemePalette p = resolvePalette();
        float density = getResources().getDisplayMetrics().density;
        styleFilterChip(chipFilterAll, currentFilterMode == FILTER_ALL, p, density);
        styleFilterChip(chipFilterGlobal, currentFilterMode == FILTER_GLOBAL, p, density);
        styleFilterChip(chipFilterShelf, currentFilterMode == FILTER_SHELF, p, density);
        styleFilterChip(chipFilterBook, currentFilterMode == FILTER_BOOK, p, density);
        styleErrorFilterChip(chipFilterInvalidated, currentFilterMode == FILTER_INVALIDATED, p, density);
    }

    private void updateSecondaryChipTheme() {
        ThemePalette p = resolvePalette();
        float density = getResources().getDisplayMetrics().density;
        for (TextView chip : subFilterChipViews) {
            Object tag = chip.getTag();
            boolean selected = (tag == null && selectedSubFilterKey == null)
                    || (tag != null && tag.equals(selectedSubFilterKey));
            styleFilterChip(chip, selected, p, density);
        }
    }

    private void styleFilterChip(@NonNull TextView chip, boolean active, @NonNull ThemePalette p, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * density);
        if (active) {
            bg.setColor((p.accent & 0x00FFFFFF) | 0x1F000000);
            bg.setStroke(Math.max(1, Math.round(1.2f * density)), p.accent);
            chip.setTextColor(p.accent);
            chip.setTypeface(null, Typeface.BOLD);
        } else {
            bg.setColor(p.surfaceBg);
            bg.setStroke(Math.max(1, Math.round(1 * density)), p.divider);
            chip.setTextColor(p.textSecondary);
            chip.setTypeface(null, Typeface.NORMAL);
        }
        chip.setBackground(bg);
    }

    private void styleErrorFilterChip(@NonNull TextView chip, boolean active, @NonNull ThemePalette p, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * density);
        if (active) {
            bg.setColor((p.errorInfo & 0x00FFFFFF) | 0x24000000);
            bg.setStroke(Math.max(1, Math.round(1.3f * density)), p.errorInfo);
            chip.setTextColor(p.errorInfo);
            chip.setTypeface(null, Typeface.BOLD);
        } else {
            bg.setColor((p.errorInfo & 0x00FFFFFF) | 0x0F000000);
            bg.setStroke(Math.max(1, Math.round(1 * density)), (p.errorInfo & 0x00FFFFFF) | 0x55000000);
            chip.setTextColor(p.errorInfo);
            chip.setTypeface(null, Typeface.NORMAL);
        }
        chip.setBackground(bg);
    }

    private void updateEditorFooterButtonWeights(boolean isAdd) {
        if (btnEditorSaveSecondary.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams secLp = (LinearLayout.LayoutParams) btnEditorSaveSecondary.getLayoutParams();
            secLp.weight = 1.25f;
            btnEditorSaveSecondary.setLayoutParams(secLp);
        }
        if (btnEditorSavePrimary.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams priLp = (LinearLayout.LayoutParams) btnEditorSavePrimary.getLayoutParams();
            priLp.weight = isAdd ? 1.0f : 1.5f;
            btnEditorSavePrimary.setLayoutParams(priLp);
        }
    }

    private void updateEditorFooterTheme() {
        ThemePalette p = resolvePalette();
        float density = getResources().getDisplayMetrics().density;

        int primaryFg = ThemePalette.getContrastTextColor(p.accent);
        btnEditorSavePrimary.setBackgroundTintList(ColorStateList.valueOf(p.accent));
        btnEditorSavePrimary.setTextColor(primaryFg);
        btnEditorSavePrimary.setIconTint(ColorStateList.valueOf(primaryFg));

        btnEditorSaveSecondary.setTextColor(p.accent);
        btnEditorSaveSecondary.setIconTint(ColorStateList.valueOf(p.accent));
        btnEditorSaveSecondary.setStrokeColor(ColorStateList.valueOf(p.accent));
        btnEditorSaveSecondary.setStrokeWidth(Math.max(1, Math.round(1.0f * density)));

        if (pendingDeleteConfirm) {
            int deleteFg = ThemePalette.getContrastTextColor(p.errorInfo);
            btnEditorDelete.setText(R.string.glossary_btn_confirm_delete);
            btnEditorDelete.setBackgroundTintList(ColorStateList.valueOf(p.errorInfo));
            btnEditorDelete.setTextColor(deleteFg);
            btnEditorDelete.setIconTint(ColorStateList.valueOf(deleteFg));
            btnEditorDelete.setStrokeWidth(0);
        } else {
            btnEditorDelete.setText(R.string.common_delete);
            btnEditorDelete.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            btnEditorDelete.setTextColor(p.errorInfo);
            btnEditorDelete.setIconTint(ColorStateList.valueOf(p.errorInfo));
            btnEditorDelete.setStrokeColor(ColorStateList.valueOf(p.errorInfo));
            btnEditorDelete.setStrokeWidth(Math.max(1, Math.round(1.0f * density)));
        }
    }

    // =========================================================================
    // 软键盘辅助
    // =========================================================================

    private void showKeyboard(@Nullable View view) {
        if (view == null) return;
        view.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void hideKeyboard(@Nullable View view) {
        if (view == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    // =========================================================================
    // 内部数据模型与单本选择器适配器
    // =========================================================================

    private static final class ShelfOption {
        final String id;
        final String name;
        final int bookCount;

        ShelfOption(String id, String name, int bookCount) {
            this.id = id;
            this.name = name;
            this.bookCount = bookCount;
        }
    }

    private static final class BookOption {
        final String rawUri;
        final String normUri;
        final String title;
        final String shelfName;

        BookOption(String rawUri, String normUri, String title, String shelfName) {
            this.rawUri = rawUri;
            this.normUri = normUri;
            this.title = title;
            this.shelfName = shelfName;
        }
    }

    private final class EditorBookPickerAdapter extends RecyclerView.Adapter<EditorBookPickerAdapter.BookViewHolder> {

        private final List<BookOption> items = new ArrayList<>();

        void setItems(@NonNull List<BookOption> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public BookViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_glossary_book_picker, parent, false);
            return new BookViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull BookViewHolder holder, int position) {
            BookOption opt = items.get(position);
            ThemePalette p = resolvePalette();
            float density = holder.itemView.getResources().getDisplayMetrics().density;
            boolean selected = isBookSelected(opt);

            holder.tvTitle.setText(opt.title);
            holder.tvTitle.setTextColor(selected ? p.accent : p.primaryText);
            holder.tvTitle.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            holder.tvShelf.setText(getString(R.string.glossary_book_picker_shelf_prefix, opt.shelfName));
            holder.tvShelf.setTextColor(p.textMuted);

            GradientDrawable checkBg = new GradientDrawable();
            checkBg.setCornerRadius(10 * density);
            if (selected) {
                checkBg.setColor(p.accent);
                holder.ivCheck.setVisibility(View.VISIBLE);
                holder.ivCheck.setImageTintList(ColorStateList.valueOf(ThemePalette.getContrastTextColor(p.accent)));
            } else {
                checkBg.setColor(Color.TRANSPARENT);
                checkBg.setStroke(Math.max(1, Math.round(1.4f * density)), p.textMuted);
                holder.ivCheck.setVisibility(View.GONE);
            }
            holder.boxCheck.setBackground(checkBg);

            holder.itemView.setOnClickListener(v -> selectBookOption(opt));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class BookViewHolder extends RecyclerView.ViewHolder {
            final View boxCheck;
            final ImageView ivCheck;
            final TextView tvTitle;
            final TextView tvShelf;

            BookViewHolder(@NonNull View itemView) {
                super(itemView);
                boxCheck = itemView.findViewById(R.id.box_book_picker_check);
                ivCheck = itemView.findViewById(R.id.iv_book_picker_check);
                tvTitle = itemView.findViewById(R.id.tv_book_picker_title);
                tvShelf = itemView.findViewById(R.id.tv_book_picker_shelf);
            }
        }
    }

    private interface TextConsumer {
        void onTextChanged(@NonNull String text);
    }

    private static final class SimpleWatcher implements TextWatcher {
        private final TextConsumer consumer;

        SimpleWatcher(TextConsumer consumer) {
            this.consumer = consumer;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            consumer.onTextChanged(s != null ? s.toString() : "");
        }
    }
}
