package io.github.lecret4.zreader.settings.helper;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.dialog.ShelfBookPickerDialog;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置生效范围调度协调器 (SettingScopeCoordinator)
 * 职责：
 * 1. 集中管理与同步跨页面的“全局 / 书架 / 单本”三层作用域切换；
 * 2. 托管顶部栏右上角类似书架切换的下拉选择菜单 (Toolbar Scope Dropdown)；
 * 3. 调度书架选择弹窗与书籍选择弹窗；
 * 4. 维护当前选中的书架和单本覆盖状态，支持一键重置恢复全局默认配置。
 */
public class SettingScopeCoordinator {

    public interface ScopeListener {
        void onScopeChanged(SettingScope newScope);
        void onScopeTargetChanged();
    }

    private final Context context;
    private final SettingManager settingsManager;
    private final ScopeListener listener;
    private final List<ScopeListener> additionalListeners = new ArrayList<>();

    public void addScopeListener(ScopeListener l) {
        if (l != null && !additionalListeners.contains(l)) {
            additionalListeners.add(l);
        }
    }

    public void removeScopeListener(ScopeListener l) {
        additionalListeners.remove(l);
    }

    private void dispatchScopeChanged(SettingScope scope) {
        if (listener != null) {
            listener.onScopeChanged(scope);
        }
        for (ScopeListener l : additionalListeners) {
            l.onScopeChanged(scope);
        }
    }

    private void dispatchScopeTargetChanged() {
        if (listener != null) {
            listener.onScopeTargetChanged();
        }
        for (ScopeListener l : additionalListeners) {
            l.onScopeTargetChanged();
        }
    }

    private SettingScope currentScope = SettingScope.GLOBAL;
    private boolean workInfoOptionVisible = false;
    private String currentShelfId;
    private String currentShelfName;
    private Uri currentBookUri;
    private String currentBookTitle;

    private boolean isUpdatingScope = false;

    // 顶部工具栏下拉菜单组件
    private final List<View> dropdownViews = new ArrayList<>();
    private final List<TextView> dropdownNameViews = new ArrayList<>();
    private final List<ImageView> dropdownArrowViews = new ArrayList<>();
    private PopupWindow scopePopupWindow;
    private ThemePalette currentPalette;

    // 历史兼容视图
    private final List<MaterialButtonToggleGroup> toggleGroups = new ArrayList<>();
    private final List<View> shelfBanners = new ArrayList<>();
    private final List<TextView> shelfNameViews = new ArrayList<>();
    private final List<View> singleBookBanners = new ArrayList<>();
    private final List<TextView> singleBookNameViews = new ArrayList<>();
    private final List<View> globalDescViews = new ArrayList<>();

    public SettingScopeCoordinator(Context context,
                                  SettingManager settingsManager,
                                  String initialShelfId,
                                  String initialShelfName,
                                  Uri initialBookUri,
                                  String initialBookTitle,
                                  ScopeListener listener) {
        this.context = context;
        this.settingsManager = settingsManager;
        this.currentShelfId = initialShelfId;
        this.currentShelfName = initialShelfName;
        this.currentBookUri = initialBookUri;
        this.currentBookTitle = initialBookTitle;
        this.listener = listener;

        initDefaultTargets();
    }

    private void initDefaultTargets() {
        if (currentShelfId == null) {
            List<Shelf> shelves = ShelfManager.getInstance(context).getAllShelves();
            if (!shelves.isEmpty()) {
                currentShelfId = shelves.get(0).getId();
                currentShelfName = shelves.get(0).getName();
            }
        }
    }

    public SettingScope getCurrentScope() {
        return currentScope;
    }

    public void setWorkInfoOptionVisible(boolean visible) {
        this.workInfoOptionVisible = visible;
    }

    public boolean isWorkInfoOptionVisible() {
        return workInfoOptionVisible;
    }

    @NonNull
    public SettingContext getCurrentSettingContext() {
        if (currentScope == SettingScope.WORK_INFO) {
            return SettingContext.workInfo();
        }
        if (currentScope == SettingScope.SINGLE_BOOK) {
            String bookId = (currentBookUri != null) ? currentBookUri.toString() : null;
            return SettingContext.of(SettingScope.SINGLE_BOOK, currentShelfId, bookId);
        }
        if (currentScope == SettingScope.SHELF) {
            return SettingContext.of(SettingScope.SHELF, currentShelfId, null);
        }
        return SettingContext.global();
    }

    public String getCurrentShelfId() {
        return currentShelfId;
    }

    public String getCurrentShelfName() {
        return currentShelfName;
    }

    public Uri getCurrentBookUri() {
        return currentBookUri;
    }

    public String getCurrentBookTitle() {
        return currentBookTitle;
    }

    /**
     * 注册顶部工具栏生效范围下拉组件 (Toolbar右上角)
     */
    public void registerScopeDropdown(@Nullable View dropdownView,
                                      @Nullable TextView tvScopeName,
                                      @Nullable ImageView ivArrow) {
        if (dropdownView != null && !dropdownViews.contains(dropdownView)) {
            dropdownViews.add(dropdownView);
            dropdownView.setOnClickListener(v -> showScopeDropdownMenu(dropdownView));
        }
        if (tvScopeName != null && !dropdownNameViews.contains(tvScopeName)) {
            dropdownNameViews.add(tvScopeName);
        }
        if (ivArrow != null && !dropdownArrowViews.contains(ivArrow)) {
            dropdownArrowViews.add(ivArrow);
        }
        syncDropdownUi();
        if (currentPalette != null) {
            applyTheme(currentPalette);
        }
    }

    /**
     * 同步顶部下拉按钮的文本展示
     */
    public void syncDropdownUi() {
        String displayName;
        if (currentScope == SettingScope.GLOBAL) {
            displayName = context.getString(R.string.settings_scope_global_label);
        } else if (currentScope == SettingScope.WORK_INFO) {
            displayName = context.getString(R.string.settings_scope_work_info_label);
        } else if (currentScope == SettingScope.SHELF) {
            String name = (currentShelfName != null && !currentShelfName.isEmpty())
                    ? currentShelfName
                    : context.getString(R.string.settings_scope_default_shelf_fallback);
            if (name.length() > 6) {
                name = name.substring(0, 5) + "…";
            }
            displayName = context.getString(R.string.settings_scope_shelf_prefix, name);
        } else {
            String name = (currentBookTitle != null && !currentBookTitle.isEmpty())
                    ? currentBookTitle
                    : (currentBookUri != null ? currentBookUri.getLastPathSegment() : context.getString(R.string.settings_scope_no_book_selected));
            if (name.length() > 6) {
                name = name.substring(0, 5) + "…";
            }
            displayName = context.getString(R.string.settings_scope_book_prefix, name);
        }

        for (TextView tv : dropdownNameViews) {
            tv.setText(displayName);
        }
    }

    @Nullable
    private static Activity findActivity(@Nullable Context ctx) {
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) {
                return (Activity) ctx;
            }
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    /**
     * 在切换作用域或变更书架/单本目标之前，提交并清理当前焦点的输入框，
     * 防止输入框在 PopupWindow / Button 切换期间保留旧作用域焦点，进而在后续失焦时篡改上层设置。
     */
    private void clearFocusedInput() {
        Activity activity = findActivity(context);
        if (activity != null) {
            View focused = activity.getCurrentFocus();
            if (focused != null) {
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
                }
                focused.clearFocus();
            }
        }
        for (View v : dropdownViews) {
            if (v != null && v.getRootView() != null) {
                ViewTemplate.clearFocusAndHideIme(v.getRootView(), false);
                break;
            }
        }
    }

    /**
     * 点击弹出配置生效范围下拉菜单 (类似书架切换下拉菜单)
     */
    public void showScopeDropdownMenu(View anchor) {
        if (anchor == null) return;
        clearFocusedInput();
        if (scopePopupWindow != null && scopePopupWindow.isShowing()) {
            scopePopupWindow.dismiss();
            return;
        }

        View popupView = LayoutInflater.from(context).inflate(R.layout.popup_setting_scope_menu, null);

        // 绑定副标题文本
        TextView tvShelfName = popupView.findViewById(R.id.tv_popup_shelf_name);
        if (tvShelfName != null) {
            tvShelfName.setText(context.getString(R.string.settings_scope_current_prefix,
                currentShelfName != null ? currentShelfName : context.getString(R.string.settings_scope_default_shelf_fallback)));
        }
        TextView tvSingleName = popupView.findViewById(R.id.tv_popup_single_name);
        if (tvSingleName != null) {
            String name = (currentBookTitle != null && !currentBookTitle.isEmpty())
                    ? currentBookTitle
                    : (currentBookUri != null ? currentBookUri.getLastPathSegment() : context.getString(R.string.settings_scope_no_book_bound));
            tvSingleName.setText(context.getString(R.string.settings_scope_current_prefix, name));
        }

        // 勾选状态图标展示
        View checkGlobal = popupView.findViewById(R.id.iv_check_global);
        View checkShelf = popupView.findViewById(R.id.iv_check_shelf);
        View checkSingle = popupView.findViewById(R.id.iv_check_single);
        View checkWorkInfo = popupView.findViewById(R.id.iv_check_work_info);
        if (checkGlobal != null) checkGlobal.setVisibility(currentScope == SettingScope.GLOBAL ? View.VISIBLE : View.GONE);
        if (checkShelf != null) checkShelf.setVisibility(currentScope == SettingScope.SHELF ? View.VISIBLE : View.GONE);
        if (checkSingle != null) checkSingle.setVisibility(currentScope == SettingScope.SINGLE_BOOK ? View.VISIBLE : View.GONE);
        if (checkWorkInfo != null) checkWorkInfo.setVisibility(currentScope == SettingScope.WORK_INFO ? View.VISIBLE : View.GONE);

        // 子操作项区域展示
        View shelfActions = popupView.findViewById(R.id.layout_popup_shelf_actions);
        if (shelfActions != null) {
            shelfActions.setVisibility(currentScope == SettingScope.SHELF ? View.VISIBLE : View.GONE);
        }
        View singleActions = popupView.findViewById(R.id.layout_popup_single_actions);
        if (singleActions != null) {
            singleActions.setVisibility(currentScope == SettingScope.SINGLE_BOOK ? View.VISIBLE : View.GONE);
        }
        View workInfoActions = popupView.findViewById(R.id.layout_popup_work_info_actions);
        if (workInfoActions != null) {
            workInfoActions.setVisibility(currentScope == SettingScope.WORK_INFO ? View.VISIBLE : View.GONE);
        }

        // 作品信息仅在「翻译设置」子页提供切换入口
        View dividerWorkInfo = popupView.findViewById(R.id.divider_scope_work_info);
        View itemWorkInfo = popupView.findViewById(R.id.item_scope_work_info);
        boolean showWorkInfoOption = workInfoOptionVisible;
        if (dividerWorkInfo != null) dividerWorkInfo.setVisibility(showWorkInfoOption ? View.VISIBLE : View.GONE);
        if (itemWorkInfo != null) itemWorkInfo.setVisibility(showWorkInfoOption ? View.VISIBLE : View.GONE);

        // 点击切换为全局设置
        View itemGlobal = popupView.findViewById(R.id.item_scope_global);
        if (itemGlobal != null) {
            itemGlobal.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                setScope(SettingScope.GLOBAL);
            });
        }

        // 点击切换为书架设置
        View rowShelf = popupView.findViewById(R.id.row_scope_shelf);
        if (rowShelf != null) {
            rowShelf.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                setScope(SettingScope.SHELF);
            });
        }
        View btnChangeShelf = popupView.findViewById(R.id.btn_popup_change_shelf);
        if (btnChangeShelf != null) {
            btnChangeShelf.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                showShelfSelectorDialog();
            });
        }
        View btnRestoreShelf = popupView.findViewById(R.id.btn_popup_restore_shelf);
        if (btnRestoreShelf != null) {
            btnRestoreShelf.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                showRestoreShelfDialog();
            });
        }

        // 点击切换为单本设置
        View rowSingle = popupView.findViewById(R.id.row_scope_single);
        if (rowSingle != null) {
            rowSingle.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                setScope(SettingScope.SINGLE_BOOK);
            });
        }
        View btnChangeBook = popupView.findViewById(R.id.btn_popup_change_book);
        if (btnChangeBook != null) {
            btnChangeBook.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                showBookPickerDialog();
            });
        }
        View btnRestoreSingle = popupView.findViewById(R.id.btn_popup_restore_single);
        if (btnRestoreSingle != null) {
            btnRestoreSingle.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                showRestoreSingleBookDialog();
            });
        }

        // 点击切换为作品信息设置
        View rowWorkInfo = popupView.findViewById(R.id.row_scope_work_info);
        if (rowWorkInfo != null) {
            rowWorkInfo.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                setScope(SettingScope.WORK_INFO);
            });
        }
        View btnRestoreWorkInfo = popupView.findViewById(R.id.btn_popup_restore_work_info);
        if (btnRestoreWorkInfo != null) {
            btnRestoreWorkInfo.setOnClickListener(v -> {
                if (scopePopupWindow != null) scopePopupWindow.dismiss();
                showRestoreWorkInfoDialog();
            });
        }

        // 主题配色适配
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(context).resolveAppPalette();
        applyPopupTheme(popupView, palette);

        float density = context.getResources().getDisplayMetrics().density;
        int popupWidth = (int) (240 * density);
        scopePopupWindow = new PopupWindow(popupView, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        scopePopupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        scopePopupWindow.setOutsideTouchable(true);
        scopePopupWindow.setElevation(8 * density);

        int xOffset = (int) (-130 * density);
        int yOffset = (int) (4 * density);
        scopePopupWindow.showAsDropDown(anchor, xOffset, yOffset);
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToRootView(context, popupView);
    }

    private void applyPopupTheme(View popupView, ThemePalette palette) {
        if (popupView == null || palette == null) return;
        View root = popupView.findViewById(R.id.layout_popup_scope_root);
        if (root != null) {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(14 * context.getResources().getDisplayMetrics().density);
            gd.setColor(palette.cardBg);
            gd.setStroke((int) (1 * context.getResources().getDisplayMetrics().density), palette.divider);
            root.setBackground(gd);
        }

        TextView tvTitleGlobal = popupView.findViewById(R.id.tv_popup_title_global);
        if (tvTitleGlobal != null) tvTitleGlobal.setTextColor(palette.primaryText);
        TextView tvTitleShelf = popupView.findViewById(R.id.tv_popup_title_shelf);
        if (tvTitleShelf != null) tvTitleShelf.setTextColor(palette.primaryText);
        TextView tvTitleSingle = popupView.findViewById(R.id.tv_popup_title_single);
        if (tvTitleSingle != null) tvTitleSingle.setTextColor(palette.primaryText);
        TextView tvTitleWorkInfo = popupView.findViewById(R.id.tv_popup_title_work_info);
        if (tvTitleWorkInfo != null) tvTitleWorkInfo.setTextColor(palette.primaryText);

        TextView tvDescGlobal = popupView.findViewById(R.id.tv_popup_desc_global);
        if (tvDescGlobal != null) tvDescGlobal.setTextColor(palette.textSecondary);
        TextView tvDescShelf = popupView.findViewById(R.id.tv_popup_shelf_name);
        if (tvDescShelf != null) tvDescShelf.setTextColor(palette.textSecondary);
        TextView tvDescSingle = popupView.findViewById(R.id.tv_popup_single_name);
        if (tvDescSingle != null) tvDescSingle.setTextColor(palette.textSecondary);
        TextView tvDescWorkInfo = popupView.findViewById(R.id.tv_popup_desc_work_info);
        if (tvDescWorkInfo != null) tvDescWorkInfo.setTextColor(palette.textSecondary);

        View div1 = popupView.findViewById(R.id.divider_scope_1);
        if (div1 != null) div1.setBackgroundColor(palette.divider);
        View div2 = popupView.findViewById(R.id.divider_scope_2);
        if (div2 != null) div2.setBackgroundColor(palette.divider);
        View divWorkInfo = popupView.findViewById(R.id.divider_scope_work_info);
        if (divWorkInfo != null) divWorkInfo.setBackgroundColor(palette.divider);

        ImageView ivGlobal = popupView.findViewById(R.id.iv_popup_icon_global);
        if (ivGlobal != null) ivGlobal.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView ivShelf = popupView.findViewById(R.id.iv_popup_icon_shelf);
        if (ivShelf != null) ivShelf.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView ivSingle = popupView.findViewById(R.id.iv_popup_icon_single);
        if (ivSingle != null) ivSingle.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView ivWorkInfo = popupView.findViewById(R.id.iv_popup_icon_work_info);
        if (ivWorkInfo != null) ivWorkInfo.setImageTintList(ColorStateList.valueOf(palette.accent));

        ImageView checkGlobal = popupView.findViewById(R.id.iv_check_global);
        if (checkGlobal != null) checkGlobal.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView checkShelf = popupView.findViewById(R.id.iv_check_shelf);
        if (checkShelf != null) checkShelf.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView checkSingle = popupView.findViewById(R.id.iv_check_single);
        if (checkSingle != null) checkSingle.setImageTintList(ColorStateList.valueOf(palette.accent));
        ImageView checkWorkInfo = popupView.findViewById(R.id.iv_check_work_info);
        if (checkWorkInfo != null) checkWorkInfo.setImageTintList(ColorStateList.valueOf(palette.accent));

        TextView btnRestoreShelf = popupView.findViewById(R.id.btn_popup_restore_shelf);
        if (btnRestoreShelf != null) btnRestoreShelf.setTextColor(palette.textSecondary);
        TextView btnRestoreSingle = popupView.findViewById(R.id.btn_popup_restore_single);
        if (btnRestoreSingle != null) btnRestoreSingle.setTextColor(palette.textSecondary);
        TextView btnRestoreWorkInfo = popupView.findViewById(R.id.btn_popup_restore_work_info);
        if (btnRestoreWorkInfo != null) btnRestoreWorkInfo.setTextColor(palette.textSecondary);
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        float density = context.getResources().getDisplayMetrics().density;
        for (View dropdownView : dropdownViews) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(18 * density);
            bg.setColor(palette.cardBg);
            bg.setStroke((int) (1 * density), palette.divider);
            dropdownView.setBackground(bg);
        }
        for (TextView tv : dropdownNameViews) {
            tv.setTextColor(palette.primaryText);
        }
        for (ImageView iv : dropdownArrowViews) {
            iv.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
    }

    private SettingContext cachedEffectiveContext;
    private long cachedEffectiveRevision = -1L;
    private LevelSettings cachedEffectiveSettings;

    /**
     * 根据当前选中的作用域解析最终生效的配置
     */
    public LevelSettings getEffectiveSettings() {
        SettingContext ctx = getCurrentSettingContext();
        long rev = settingsManager.getRevision(ctx);
        if (cachedEffectiveSettings != null && cachedEffectiveRevision == rev && ctx.equals(cachedEffectiveContext)) {
            return cachedEffectiveSettings;
        }
        LevelSettings fresh = settingsManager.getEffectiveSettings(ctx);
        cachedEffectiveContext = ctx;
        cachedEffectiveRevision = rev;
        cachedEffectiveSettings = fresh;
        return fresh;
    }

    public void setBookTarget(Uri uri, String title) {
        clearFocusedInput();
        this.currentBookUri = uri;
        this.currentBookTitle = title;
        syncDropdownUi();
        updateBanners();
        dispatchScopeTargetChanged();
    }

    public void setShelfTarget(String shelfId, String shelfName) {
        clearFocusedInput();
        this.currentShelfId = shelfId;
        this.currentShelfName = shelfName;
        syncDropdownUi();
        updateBanners();
        dispatchScopeTargetChanged();
    }

    public void registerScopeToggleGroup(MaterialButtonToggleGroup group,
                                         int globalBtnId,
                                         int shelfBtnId,
                                         int singleBtnId) {
        if (group == null) return;
        toggleGroups.add(group);
        group.addOnButtonCheckedListener((grp, checkedId, isChecked) -> {
            if (isUpdatingScope || !isChecked) return;
            if (checkedId == globalBtnId) {
                setScope(SettingScope.GLOBAL);
            } else if (checkedId == shelfBtnId) {
                setScope(SettingScope.SHELF);
            } else if (checkedId == singleBtnId) {
                setScope(SettingScope.SINGLE_BOOK);
            }
        });
    }

    public void registerShelfBanner(View banner, TextView tvName, MaterialButton btnChange, MaterialButton btnRestore) {
        if (banner != null) {
            if (!shelfBanners.contains(banner)) {
                shelfBanners.add(banner);
            }
            banner.setVisibility(currentScope == SettingScope.SHELF ? View.VISIBLE : View.GONE);
        }
        if (tvName != null) {
            if (!shelfNameViews.contains(tvName)) {
                shelfNameViews.add(tvName);
            }
            String name = currentShelfName != null ? currentShelfName : context.getString(R.string.settings_scope_default_shelf_fallback);
            tvName.setText(name);
        }

        if (btnChange != null) {
            btnChange.setOnClickListener(v -> showShelfSelectorDialog());
        }
        if (btnRestore != null) {
            btnRestore.setOnClickListener(v -> showRestoreShelfDialog());
        }
    }

    public void registerSingleBookBanner(View banner, TextView tvName, MaterialButton btnChange, MaterialButton btnRestore) {
        if (banner != null) {
            if (!singleBookBanners.contains(banner)) {
                singleBookBanners.add(banner);
            }
            banner.setVisibility(currentScope == SettingScope.SINGLE_BOOK ? View.VISIBLE : View.GONE);
        }
        if (tvName != null) {
            if (!singleBookNameViews.contains(tvName)) {
                singleBookNameViews.add(tvName);
            }
            String name = (currentBookTitle != null && !currentBookTitle.isEmpty())
                    ? currentBookTitle
                    : (currentBookUri != null ? currentBookUri.getLastPathSegment() : context.getString(R.string.settings_scope_book_unselected));
            tvName.setText(name);
        }

        if (btnChange != null) {
            btnChange.setOnClickListener(v -> showBookPickerDialog());
        }
        if (btnRestore != null) {
            btnRestore.setOnClickListener(v -> showRestoreSingleBookDialog());
        }
    }

    public void registerGlobalDesc(View descView) {
        if (descView != null) {
            if (!globalDescViews.contains(descView)) {
                globalDescViews.add(descView);
            }
            descView.setVisibility(currentScope == SettingScope.GLOBAL ? View.VISIBLE : View.GONE);
        }
    }

    public void setScope(SettingScope scope) {
        clearFocusedInput();
        if (scope == SettingScope.SINGLE_BOOK && currentBookUri == null) {
            if (!ShelfBookPickerDialog.hasAnyAvailableBooks(context)) {
                Toast.makeText(context, R.string.settings_scope_no_books_toast, Toast.LENGTH_SHORT).show();
                syncToggles();
                syncDropdownUi();
                return;
            }
            showBookPickerDialog();
            return;
        }

        if (scope == SettingScope.SHELF && currentShelfId == null) {
            List<Shelf> shelves = ShelfManager.getInstance(context).getAllShelves();
            if (shelves.isEmpty()) {
                Toast.makeText(context, R.string.settings_scope_no_shelves_toast, Toast.LENGTH_SHORT).show();
                syncToggles();
                syncDropdownUi();
                return;
            }
            currentShelfId = shelves.get(0).getId();
            currentShelfName = shelves.get(0).getName();
        }

        this.currentScope = scope;
        syncToggles();
        syncDropdownUi();
        updateBanners();

        dispatchScopeChanged(scope);
    }

    public void syncToggles() {
        isUpdatingScope = true;
        for (MaterialButtonToggleGroup grp : toggleGroups) {
            if (currentScope == SettingScope.GLOBAL) {
                grp.check(R.id.btn_scope_global);
            } else if (currentScope == SettingScope.SHELF) {
                grp.check(R.id.btn_scope_shelf);
            } else if (currentScope == SettingScope.SINGLE_BOOK) {
                grp.check(R.id.btn_scope_single);
            }
        }
        isUpdatingScope = false;
    }

    public void updateBanners() {
        boolean isGlobal = (currentScope == SettingScope.GLOBAL);
        boolean isShelf = (currentScope == SettingScope.SHELF);
        boolean isSingle = (currentScope == SettingScope.SINGLE_BOOK);

        for (View v : globalDescViews) {
            v.setVisibility(isGlobal ? View.VISIBLE : View.GONE);
        }

        for (View v : shelfBanners) {
            v.setVisibility(isShelf ? View.VISIBLE : View.GONE);
        }
        for (TextView tv : shelfNameViews) {
            String name = currentShelfName != null ? currentShelfName : context.getString(R.string.settings_scope_default_shelf_fallback);
            tv.setText(name);
        }

        for (View v : singleBookBanners) {
            v.setVisibility(isSingle ? View.VISIBLE : View.GONE);
        }
        for (TextView tv : singleBookNameViews) {
            String name = (currentBookTitle != null && !currentBookTitle.isEmpty())
                    ? currentBookTitle
                    : (currentBookUri != null ? currentBookUri.getLastPathSegment() : context.getString(R.string.settings_scope_book_unselected));
            tv.setText(name);
        }
    }

    public void showShelfSelectorDialog() {
        clearFocusedInput();
        ShelfBookPickerDialog.showShelfSelector(context, currentShelfId, shelf -> {
            currentShelfId = shelf.getId();
            currentShelfName = shelf.getName();
            syncDropdownUi();
            updateBanners();
            dispatchScopeTargetChanged();
        });
    }

    public void showBookPickerDialog() {
        clearFocusedInput();
        ShelfBookPickerDialog.showBookPicker(context, currentBookUri, item -> {
            currentBookUri = Uri.parse(item.uri);
            currentBookTitle = item.title;
            currentScope = SettingScope.SINGLE_BOOK;
            syncToggles();
            syncDropdownUi();
            updateBanners();
            dispatchScopeChanged(currentScope);
            dispatchScopeTargetChanged();
        });
    }

    public void showRestoreShelfDialog() {
        if (currentShelfId == null) return;
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(R.string.settings_scope_reset_shelf_title)
                .setMessage(context.getString(R.string.settings_scope_reset_shelf_msg, currentShelfName != null ? currentShelfName : ""))
                .setDangerous(true)
                .setPositiveButton(R.string.common_reset, dialog -> {
                    settingsManager.clearShelfSettings(currentShelfId);
                    Toast.makeText(context, R.string.settings_scope_reset_shelf_toast, Toast.LENGTH_SHORT).show();
                    dispatchScopeTargetChanged();
                })
                .show();
    }

    public void showRestoreSingleBookDialog() {
        if (currentBookUri == null) return;
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(R.string.settings_scope_reset_book_title)
                .setMessage(context.getString(R.string.settings_scope_reset_book_msg, currentBookTitle != null ? currentBookTitle : ""))
                .setDangerous(true)
                .setPositiveButton(R.string.common_reset, dialog -> {
                    settingsManager.clearBookSettings(currentBookUri.toString());
                    Toast.makeText(context, R.string.settings_scope_reset_book_toast, Toast.LENGTH_SHORT).show();
                    dispatchScopeTargetChanged();
                })
                .show();
    }

    public void showRestoreWorkInfoDialog() {
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(R.string.settings_scope_reset_work_info_title)
                .setMessage(R.string.settings_scope_reset_work_info_msg)
                .setDangerous(true)
                .setPositiveButton(R.string.common_reset, dialog -> {
                    settingsManager.clearWorkInfoSettings();
                    Toast.makeText(context, R.string.settings_scope_reset_work_info_toast, Toast.LENGTH_SHORT).show();
                    dispatchScopeTargetChanged();
                })
                .show();
    }
}
