package io.github.lecret4.zreader.profile.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderDropdownMenu;
import io.github.lecret4.zreader.shelf.FootprintActionHelper;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.adapter.FootprintBookAdapter;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 全部阅读足迹二级页面 (FootprintActivity)
 * 职责：
 * 1. 与书架主页面保持一致的卡片列表、搜索栏与主题配色风格（标题栏提供返回与“全部足迹”标识）；
 * 2. 展示最近阅读队列中的全部作品（无论其是否仍在书架中），按最近阅读时间倒序排列；
 * 3. 点击条目委托 FootprintActionHelper 执行书架/本地文件/AO3重下/缺失报告分支逻辑；
 * 4. 支持搜索过滤、单条长按管理及清空全部足迹。
 */
public class FootprintActivity extends BaseActivity
        implements FootprintBookAdapter.OnFootprintActionListener, Themable {

    private FootprintManager footprintManager;
    private ShelfManager shelfManager;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private TextView tvCountText;
    private ImageButton btnSearch;
    private ImageButton btnMore;

    private View layoutSearchBar;
    private ImageView ivSearchBarIcon;
    private EditText etSearchInput;
    private ImageButton btnSearchClear;
    private ImageButton btnSearchClose;
    private View dividerToolbar;

    private RecyclerView rvFootprints;
    private FootprintBookAdapter adapter;
    private View layoutEmpty;
    private ImageView ivEmptyIcon;
    private TextView tvEmptyTip;

    private String currentSearchQuery = "";
    private ThemePalette currentPalette;

    private final FootprintManager.OnFootprintChangeListener footprintListener = () -> runOnUiThread(this::loadFootprints);
    private final ShelfManager.OnShelfChangeListener shelfListener = shelves -> runOnUiThread(this::loadFootprints);

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_footprint);

        footprintManager = FootprintManager.getInstance(this);
        shelfManager = ShelfManager.getInstance(this);

        initViews();
        setupRecyclerView();
        setupListeners();
        setupBackNavigation();

        footprintManager.addListener(footprintListener);
        shelfManager.addListener(shelfListener);
        ThemeManager.getInstance(this).register(this);

        loadFootprints();
    }

    private void initViews() {
        rootView = findViewById(R.id.page_footprint_root);
        toolbarContainer = findViewById(R.id.toolbar_footprint_container);
        btnBack = findViewById(R.id.btn_footprint_back);
        tvPageTitle = findViewById(R.id.tv_footprint_page_title);
        tvCountText = findViewById(R.id.tv_footprint_count_text);
        btnSearch = findViewById(R.id.btn_footprint_search);
        btnMore = findViewById(R.id.btn_footprint_more);

        layoutSearchBar = findViewById(R.id.layout_footprint_search_bar);
        ivSearchBarIcon = findViewById(R.id.iv_footprint_search_bar_icon);
        etSearchInput = findViewById(R.id.et_footprint_search_input);
        btnSearchClear = findViewById(R.id.btn_footprint_search_clear);
        btnSearchClose = findViewById(R.id.btn_footprint_search_close);
        dividerToolbar = findViewById(R.id.divider_footprint_toolbar);

        rvFootprints = findViewById(R.id.rv_footprint_books);
        layoutEmpty = findViewById(R.id.layout_footprint_empty);
        ivEmptyIcon = findViewById(R.id.iv_footprint_empty_icon);
        tvEmptyTip = findViewById(R.id.tv_footprint_empty_tip);
    }

    private void setupRecyclerView() {
        rvFootprints.setLayoutManager(new LinearLayoutManager(this));
        adapter = new FootprintBookAdapter(this);
        adapter.setActionListener(this);
        rvFootprints.setAdapter(adapter);
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
        if (btnSearch != null) {
            btnSearch.setOnClickListener(v -> toggleSearchBar(true));
        }
        if (etSearchInput != null) {
            etSearchInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchQuery = (s != null) ? s.toString().trim() : "";
                    if (btnSearchClear != null) {
                        btnSearchClear.setVisibility(currentSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    loadFootprints();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }
        if (btnSearchClear != null) {
            btnSearchClear.setOnClickListener(v -> {
                if (etSearchInput != null) {
                    etSearchInput.setText("");
                }
            });
        }
        if (btnSearchClose != null) {
            btnSearchClose.setOnClickListener(v -> toggleSearchBar(false));
        }
        if (btnMore != null) {
            btnMore.setOnClickListener(this::showMoreOptionsMenu);
        }
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (layoutSearchBar != null && layoutSearchBar.getVisibility() == View.VISIBLE) {
                    toggleSearchBar(false);
                    return;
                }
                finish();
            }
        });
    }

    private void toggleSearchBar(boolean show) {
        if (layoutSearchBar == null) return;
        if (show) {
            layoutSearchBar.setVisibility(View.VISIBLE);
            if (etSearchInput != null) {
                etSearchInput.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etSearchInput, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        } else {
            layoutSearchBar.setVisibility(View.GONE);
            if (etSearchInput != null) {
                etSearchInput.setText("");
            }
            currentSearchQuery = "";
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && etSearchInput != null) {
                imm.hideSoftInputFromWindow(etSearchInput.getWindowToken(), 0);
            }
            loadFootprints();
        }
    }

    private void showMoreOptionsMenu(View anchor) {
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAppPalette();
        ZReaderDropdownMenu.Builder builder = new ZReaderDropdownMenu.Builder(this, anchor)
                .setThemePalette(palette)
                .setMinWidthDp(180)
                .addItem(1, R.drawable.ic_search, getString(R.string.footprint_menu_search), false, false, (m, pos) -> toggleSearchBar(true));

        if (footprintManager.getFootprintCount() > 0) {
            builder.addItem(2, R.drawable.ic_delete, getString(R.string.footprint_menu_clear_all), false, true, (m, pos) -> showClearAllConfirmDialog());
        }
        builder.show();
    }

    private void showClearAllConfirmDialog() {
        new ZReaderConfirmDialog.Builder(this)
                .setTitle(getString(R.string.footprint_clear_dialog_title))
                .setMessage(getString(R.string.footprint_clear_dialog_msg))
                .setDangerous(true)
                .setPositiveButton(getString(R.string.common_clear), dialog -> {
                    footprintManager.clearAll();
                    Toast.makeText(FootprintActivity.this, R.string.footprint_cleared_toast, Toast.LENGTH_SHORT).show();
                    loadFootprints();
                })
                .show();
    }

    private void loadFootprints() {
        List<FootprintBook> all = footprintManager.getAllFootprints();
        all.sort((a, b) -> Long.compare(b.getLastAccessTime(), a.getLastAccessTime()));

        List<FootprintBookAdapter.FootprintItemModel> models = new ArrayList<>();
        String queryLower = currentSearchQuery.toLowerCase(Locale.getDefault());

        for (FootprintBook fb : all) {
            if (fb == null) continue;
            ShelfBook inShelf = FootprintActionHelper.findShelfMatchFast(shelfManager, fb);
            FootprintBookAdapter.FootprintItemModel model = new FootprintBookAdapter.FootprintItemModel(fb, inShelf, this);
            if (!queryLower.isEmpty()) {
                boolean matchesTitle = model.displayTitle != null && model.displayTitle.toLowerCase(Locale.getDefault()).contains(queryLower);
                boolean matchesRawTitle = fb.getTitle() != null && fb.getTitle().toLowerCase(Locale.getDefault()).contains(queryLower);
                boolean matchesFile = fb.getFileName().toLowerCase(Locale.getDefault()).contains(queryLower);
                boolean matchesAuthor = model.ao3Author != null && model.ao3Author.toLowerCase(Locale.getDefault()).contains(queryLower);
                if (!matchesTitle && !matchesRawTitle && !matchesFile && !matchesAuthor) {
                    continue;
                }
            }
            models.add(model);
        }

        if (adapter != null) {
            adapter.setItems(models);
        }

        if (tvCountText != null) {
            int count = models.size();
            tvCountText.setText(getResources().getQuantityString(R.plurals.footprint_count, count, count));
        }

        boolean isEmpty = models.isEmpty();
        if (layoutEmpty != null) {
            layoutEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        }
        if (tvEmptyTip != null) {
            tvEmptyTip.setText(currentSearchQuery.isEmpty()
                    ? getString(R.string.footprint_empty_default)
                    : getString(R.string.footprint_empty_search));
        }
        if (rvFootprints != null) {
            rvFootprints.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadFootprints();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (footprintManager != null) {
            footprintManager.removeListener(footprintListener);
        }
        if (shelfManager != null) {
            shelfManager.removeListener(shelfListener);
        }
        ThemeManager.getInstance(this).unregister(this);
    }

    @Override
    public void onFootprintClick(@NonNull FootprintBook footprint) {
        FootprintActionHelper.openFootprintBook(this, footprint);
    }

    @Override
    public void onFootprintLongClick(@NonNull FootprintBook footprint) {
        FootprintActionHelper.showFootprintActionsDialog(this, footprint, this::loadFootprints);
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);

        if (rootView != null) {
            rootView.setBackgroundColor(palette.primaryBg);
        }
        if (toolbarContainer != null) {
            toolbarContainer.setBackgroundColor(palette.barBg);
        }
        if (btnBack != null) {
            btnBack.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (tvPageTitle != null) {
            tvPageTitle.setTextColor(palette.primaryText);
        }
        if (tvCountText != null) {
            tvCountText.setTextColor(palette.textSecondary);
        }
        if (btnSearch != null) {
            btnSearch.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (btnMore != null) {
            btnMore.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (layoutSearchBar != null) {
            layoutSearchBar.setBackgroundColor(palette.surfaceBg);
        }
        if (ivSearchBarIcon != null) {
            ivSearchBarIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (etSearchInput != null) {
            etSearchInput.setTextColor(palette.primaryText);
            etSearchInput.setHintTextColor(palette.textMuted);
        }
        if (btnSearchClear != null) {
            btnSearchClear.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (btnSearchClose != null) {
            btnSearchClose.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (dividerToolbar != null) {
            dividerToolbar.setBackgroundColor(palette.divider);
        }
        if (ivEmptyIcon != null) {
            ivEmptyIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (tvEmptyTip != null) {
            tvEmptyTip.setTextColor(palette.textSecondary);
        }
        if (adapter != null) {
            adapter.setThemePalette(palette);
        }
    }
}
