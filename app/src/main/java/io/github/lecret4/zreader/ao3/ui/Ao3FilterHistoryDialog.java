package io.github.lecret4.zreader.ao3.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.animation.PathInterpolatorCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3FilterFavoriteStore;
import io.github.lecret4.zreader.ao3.data.Ao3FilterHistoryQueue;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterConditionGroup;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 筛选记录弹窗视图类 (Ao3FilterHistoryDialog)
 * <p>
 * 职责与设计要点：
 * 1. 宽度占屏幕 90%，高度在 170dp 至约 67% 屏高（上限 496dp）间随内容自适应；
 * 2. 顶栏采用紧凑 38dp barBg，左侧为「历史 | 收藏」二选一滑块，右侧放置「清空」（仅历史非空）与常驻关闭「×」；
 * 3. 中部采用 ViewPager2 双页容器支持左右滑动并在「历史 / 收藏」间同步顶栏滑块，纸墨时间轴流式展示条目，匹配当前筛选条件的条目统一高亮「当前」标识；
 * 4. 历史条目支持单条右上角无动效删除，以及长按弹出类文本选择的「删除 | 收藏」浮窗（已收藏时「收藏」置灰不可点击）；
 * 5. 收藏条目不显示单条右上角删除键，支持原地长按弹出「重命名 | 移除」浮窗并在继续上下拖动时自动收起浮窗进入手动拖拽重排。
 */
public class Ao3FilterHistoryDialog extends Dialog implements Themable {

    public interface OnGroupSelectListener {
        void onGroupSelected(@NonNull Ao3FilterConditionGroup group);
    }

    public interface OnTabChangeListener {
        void onTabChanged(int activeTab);
    }

    public static final int TAB_HISTORY = 0;
    public static final int TAB_FAVORITES = 1;
    private static final float DIALOG_WIDTH_RATIO = 0.90f;

    private final Ao3FilterHistoryQueue historyQueue;
    private final Ao3FilterFavoriteStore favoriteStore;
    private final Ao3FilterParams currentFilterParams;
    @Nullable
    private OnGroupSelectListener selectListener;
    @Nullable
    private OnTabChangeListener tabChangeListener;
    @Nullable
    private ThemePalette currentPalette;

    private int activeTab;

    private PopupRootLayout popupRoot;
    private View layoutHeader;
    private View layoutTabToggle;
    private View viewTabThumb;
    private TextView btnTabHistory;
    private TextView btnTabFavorites;
    private TextView btnClear;
    private TextView btnHeaderClose;
    private View dividerHeader;
    private ViewPager2 vpPages;
    private View pageHistory;
    private View pageFavorites;
    private RecyclerView rvHistory;
    private RecyclerView rvFavorites;
    private TextView tvHistoryEmpty;
    private TextView tvFavoritesEmpty;

    private HistoryAdapter historyAdapter;
    private HistoryAdapter favoritesAdapter;
    private boolean currentHistoryEmpty = true;
    private ItemTouchHelper itemTouchHelper;
    @Nullable
    private PopupWindow floatingActionPopup;
    @Nullable
    private HistoryAdapter.ViewHolder activeFloatingHolder;
    private boolean consumeOutsidePopupTouch = false;

    private final Ao3FilterHistoryQueue.OnHistoryChangeListener queueChangeListener = () -> {
        if (popupRoot != null) {
            popupRoot.post(this::reloadData);
        }
    };

    private final Ao3FilterFavoriteStore.OnFavoritesChangeListener favoritesChangeListener = () -> {
        if (popupRoot != null) {
            popupRoot.post(this::reloadData);
        }
    };

    public Ao3FilterHistoryDialog(@NonNull Context context,
                                  @NonNull Ao3FilterHistoryQueue historyQueue,
                                  @NonNull Ao3FilterFavoriteStore favoriteStore,
                                  @Nullable Ao3FilterParams currentFilterParams,
                                  int initialTab,
                                  @Nullable ThemePalette initialPalette) {
        super(context);
        this.historyQueue = historyQueue;
        this.favoriteStore = favoriteStore;
        this.currentFilterParams = currentFilterParams != null
                ? currentFilterParams.normalizedCopy()
                : new Ao3FilterParams();
        this.activeTab = normalizeTab(initialTab);
        this.currentPalette = initialPalette;
    }

    public void setOnGroupSelectListener(@Nullable OnGroupSelectListener listener) {
        this.selectListener = listener;
    }

    public void setOnTabChangeListener(@Nullable OnTabChangeListener listener) {
        this.tabChangeListener = listener;
    }

    private static int normalizeTab(int tab) {
        return tab == TAB_FAVORITES ? TAB_FAVORITES : TAB_HISTORY;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_ao3_filter_history);
        setCanceledOnTouchOutside(true);

        initViews();
        bindActions();
        reloadData();

        ThemePalette palette = resolveActivePalette();
        applyTheme(palette);
        configureWindowSize(palette);
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(getContext(), getWindow());
    }

    @Override
    protected void onStart() {
        super.onStart();
        ThemeManager.getInstance(getContext()).register(this);
        historyQueue.addListener(queueChangeListener);
        favoriteStore.addListener(favoritesChangeListener);
        reloadData();
        ThemePalette palette = resolveActivePalette();
        applyTheme(palette);
        configureWindowSize(palette);
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(getContext(), getWindow());
    }

    @Override
    protected void onStop() {
        dismissFloatingActions();
        historyQueue.removeListener(queueChangeListener);
        favoriteStore.removeListener(favoritesChangeListener);
        ThemeManager.getInstance(getContext()).unregister(this);
        super.onStop();
    }

    @Override
    public void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        dismissFloatingActions();
        historyQueue.removeListener(queueChangeListener);
        favoriteStore.removeListener(favoritesChangeListener);
        ThemeManager.getInstance(getContext()).unregister(this);
    }

    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent ev) {
        if (floatingActionPopup != null && floatingActionPopup.isShowing()) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                boolean hitHeader = isPointInsideView(layoutHeader, ev.getRawX(), ev.getRawY());
                dismissFloatingActions();
                if (!hitHeader) {
                    // 点击列表或其他区域优先关闭浮动操作栏，不误触列表条目的应用点击
                    consumeOutsidePopupTouch = true;
                    return true;
                }
            }
        }
        if (consumeOutsidePopupTouch) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                consumeOutsidePopupTouch = false;
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private static boolean isPointInsideView(@Nullable View view, float rawX, float rawY) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + view.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + view.getHeight();
    }

    private void initViews() {
        popupRoot = findViewById(R.id.popup_history_root);
        layoutHeader = findViewById(R.id.layout_history_header);
        layoutTabToggle = findViewById(R.id.layout_history_tab_toggle);
        viewTabThumb = findViewById(R.id.view_history_tab_thumb);
        btnTabHistory = findViewById(R.id.btn_history_tab_history);
        btnTabFavorites = findViewById(R.id.btn_history_tab_favorites);
        btnClear = findViewById(R.id.btn_history_clear);
        btnHeaderClose = findViewById(R.id.btn_history_header_close);
        dividerHeader = findViewById(R.id.divider_history_header);
        vpPages = findViewById(R.id.vp_history_pages);

        LayoutInflater inflater = LayoutInflater.from(getContext());
        pageHistory = inflater.inflate(R.layout.page_ao3_history_list, vpPages, false);
        pageFavorites = inflater.inflate(R.layout.page_ao3_history_list, vpPages, false);
        pageHistory.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageFavorites.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rvHistory = pageHistory.findViewById(R.id.rv_history_groups);
        tvHistoryEmpty = pageHistory.findViewById(R.id.tv_history_empty);
        rvFavorites = pageFavorites.findViewById(R.id.rv_history_groups);
        tvFavoritesEmpty = pageFavorites.findViewById(R.id.tv_history_empty);

        historyAdapter = new HistoryAdapter(false);
        favoritesAdapter = new HistoryAdapter(true);
        configurePageRecyclerView(rvHistory, historyAdapter);
        configurePageRecyclerView(rvFavorites, favoritesAdapter);

        setupDragReorderHelper();

        vpPages.setAdapter(new HistoryPagerAdapter());
        vpPages.setOffscreenPageLimit(1);
        vpPages.setCurrentItem(activeTab, false);
        vpPages.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                updateTabSliderOffset(position + positionOffset);
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    dismissFloatingActions();
                }
            }

            @Override
            public void onPageSelected(int position) {
                applyActiveTabSelection(position);
            }
        });

        popupRoot.setActivePageSupplier(() -> activeTab == TAB_FAVORITES ? pageFavorites : pageHistory);
        updateTabSliderOffset(activeTab);
    }

    private void configurePageRecyclerView(@NonNull RecyclerView rv, @NonNull HistoryAdapter pageAdapter) {
        rv.setLayoutManager(new LinearLayoutManager(getContext()));
        rv.setItemAnimator(null);
        rv.setAdapter(pageAdapter);
    }

    private void setupDragReorderHelper() {
        itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {

            private boolean reorderedDuringDrag = false;

            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                if (recyclerView != rvFavorites || activeTab != TAB_FAVORITES) {
                    return 0;
                }
                return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                if (recyclerView != rvFavorites || activeTab != TAB_FAVORITES) {
                    return false;
                }
                int from = viewHolder.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) {
                    return false;
                }
                reorderedDuringDrag = true;
                favoritesAdapter.swapItems(from, to);
                return true;
            }

            @Override
            public void onSelectedChanged(@Nullable RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder instanceof HistoryAdapter.ViewHolder) {
                    dismissFloatingActions();
                    reorderedDuringDrag = false;
                    if (vpPages != null) {
                        vpPages.setUserInputEnabled(false);
                    }
                    ((HistoryAdapter.ViewHolder) viewHolder).setDraggingVisualState(true, resolveActivePalette());
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                if (vpPages != null) {
                    vpPages.setUserInputEnabled(true);
                }
                if (viewHolder instanceof HistoryAdapter.ViewHolder) {
                    ((HistoryAdapter.ViewHolder) viewHolder).setDraggingVisualState(false, resolveActivePalette());
                }
                if (recyclerView == rvFavorites) {
                    if (reorderedDuringDrag) {
                        reorderedDuringDrag = false;
                        favoriteStore.commitReorder(favoritesAdapter.snapshotItems());
                    }
                    recyclerView.post(() -> {
                        if (favoritesAdapter != null) {
                            favoritesAdapter.notifyDataSetChanged();
                        }
                    });
                }
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        itemTouchHelper.attachToRecyclerView(rvFavorites);
    }

    private void bindActions() {
        if (btnTabHistory != null) {
            btnTabHistory.setOnClickListener(v -> switchTab(TAB_HISTORY));
        }
        if (btnTabFavorites != null) {
            btnTabFavorites.setOnClickListener(v -> switchTab(TAB_FAVORITES));
        }
        if (btnClear != null) {
            TouchEffectHelper.attach(btnClear, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> styleClearButton(resolveActivePalette(), isPressed),
                    v -> {
                        dismissFloatingActions();
                        showClearConfirmDialog();
                    });
        }
        if (btnHeaderClose != null) {
            TouchEffectHelper.attach(btnHeaderClose, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> styleHeaderCloseButton(resolveActivePalette(), isPressed),
                    v -> {
                        dismissFloatingActions();
                        dismiss();
                    });
        }
    }

    private void switchTab(int targetTab) {
        int normalized = normalizeTab(targetTab);
        dismissFloatingActions();
        if (vpPages != null && vpPages.getCurrentItem() != normalized) {
            vpPages.setCurrentItem(normalized, true);
            return;
        }
        if (activeTab != normalized) {
            applyActiveTabSelection(normalized);
        }
    }

    private void applyActiveTabSelection(int position) {
        int normalized = normalizeTab(position);
        boolean changed = (activeTab != normalized);
        dismissFloatingActions();
        activeTab = normalized;
        if (changed && tabChangeListener != null) {
            tabChangeListener.onTabChanged(activeTab);
        }
        styleTabToggle(resolveActivePalette());
        updateClearButtonVisibility();
        requestPopupLayout();
    }

    private void updateTabSliderOffset(float pageFraction) {
        if (viewTabThumb == null) {
            return;
        }
        float tabWidth = (btnTabHistory != null && btnTabHistory.getWidth() > 0)
                ? btnTabHistory.getWidth()
                : 50f * getContext().getResources().getDisplayMetrics().density;
        float clamped = Math.max(0f, Math.min(1f, pageFraction));
        viewTabThumb.setTranslationX(clamped * tabWidth);
    }

    private void showClearConfirmDialog() {
        ThemePalette palette = resolveActivePalette();
        new ZReaderConfirmDialog.Builder(getContext())
                .setTitle(R.string.ao3_history_clear_confirm_title)
                .setMessage(R.string.ao3_history_clear_confirm_message)
                .setDangerous(true)
                .setThemePalette(palette)
                .setThemeScope(getThemeScope())
                .setPositiveButton(R.string.ao3_history_popup_clear, dialog -> historyQueue.clear())
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showRenameFavoriteDialog(@NonNull Ao3FilterConditionGroup group) {
        String defaultLabel = group.formatShortTimestamp(getContext());
        ThemePalette palette = resolveActivePalette();
        new ZReaderInputDialog.Builder(getContext())
                .setTitle(R.string.ao3_history_rename_title)
                .setDescription(R.string.ao3_history_rename_desc)
                .setHint(getContext().getString(R.string.ao3_history_rename_hint, defaultLabel))
                .setInitialText(group.getCustomName())
                .setSingleLine(true)
                .setMaxLength(40)
                .setSelectAllOnFocus(true)
                .setAutoEnablePositiveOnlyWhenNonEmpty(false)
                .setThemePalette(palette)
                .setPositiveButton(R.string.common_ok, (dialog, inputText) -> {
                    favoriteStore.rename(group, inputText);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void reloadData() {
        if (historyAdapter == null || favoritesAdapter == null || popupRoot == null) {
            return;
        }
        ThemePalette palette = resolveActivePalette();
        List<Ao3FilterConditionGroup> historyEntries = historyQueue.getEntries();
        List<Ao3FilterConditionGroup> favoriteEntries = favoriteStore.getEntries();

        currentHistoryEmpty = historyEntries.isEmpty();
        bindPageState(rvHistory, tvHistoryEmpty, historyAdapter, historyEntries,
                R.string.ao3_history_popup_empty, palette);
        bindPageState(rvFavorites, tvFavoritesEmpty, favoritesAdapter, favoriteEntries,
                R.string.ao3_history_favorites_empty, palette);

        updateClearButtonVisibility();
        requestPopupLayout();
    }

    private void bindPageState(@NonNull RecyclerView rv,
                               @NonNull TextView tvEmpty,
                               @NonNull HistoryAdapter pageAdapter,
                               @NonNull List<Ao3FilterConditionGroup> entries,
                               int emptyTextRes,
                               @NonNull ThemePalette palette) {
        if (entries.isEmpty()) {
            rv.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText(emptyTextRes);
        } else {
            rv.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
        }
        pageAdapter.submit(entries, currentFilterParams, palette);
    }

    private void updateClearButtonVisibility() {
        if (btnClear == null) {
            return;
        }
        // 清空按键仅在「历史」列表且非空时显示，「收藏」列表始终隐藏防止误清
        btnClear.setVisibility(activeTab == TAB_HISTORY && !currentHistoryEmpty ? View.VISIBLE : View.GONE);
    }

    private void requestPopupLayout() {
        if (popupRoot == null) {
            return;
        }
        if (popupRoot.isInLayout()) {
            popupRoot.post(() -> {
                if (popupRoot != null) {
                    popupRoot.requestLayout();
                }
            });
        } else {
            popupRoot.requestLayout();
        }
    }

    private void showFloatingActionsForHolder(@NonNull HistoryAdapter.ViewHolder holder) {
        Ao3FilterConditionGroup group = holder.getBoundGroup();
        if (group == null || !isShowing()) {
            return;
        }
        dismissFloatingActions();

        Context ctx = getContext();
        ThemePalette palette = resolveActivePalette();
        float density = ctx.getResources().getDisplayMetrics().density;
        boolean isFavorites = holder.isFavoritesMode();

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(palette.cardBg);
        barBg.setCornerRadius(8 * density);
        barBg.setStroke(Math.max(1, Math.round(1.0f * density)), palette.divider);
        bar.setBackground(barBg);
        bar.setElevation(8f * density);

        TextView leftAction;
        TextView rightAction;
        if (isFavorites) {
            leftAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_history_action_rename),
                    palette.primaryText,
                    true,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        showRenameFavoriteDialog(group);
                    }
            );
            rightAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_history_action_remove),
                    palette.errorInfo,
                    true,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        favoriteStore.remove(group);
                    }
            );
        } else {
            boolean alreadyFavorited = favoriteStore.containsFilter(group.getParamsCopy());
            leftAction = createFloatingActionButton(
                    ctx.getString(R.string.common_delete),
                    palette.errorInfo,
                    true,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        historyQueue.remove(group);
                    }
            );
            int favTextColor = alreadyFavorited
                    ? ColorUtils.setAlphaComponent(palette.textMuted, 110)
                    : palette.accent;
            rightAction = createFloatingActionButton(
                    ctx.getString(R.string.ao3_history_action_favorite),
                    favTextColor,
                    !alreadyFavorited,
                    palette,
                    density,
                    v -> {
                        dismissFloatingActions();
                        if (favoriteStore.addFavorite(group.getParamsCopy(), "")) {
                            Toast.makeText(ctx, R.string.ao3_history_favorite_added_toast, Toast.LENGTH_SHORT).show();
                        }
                    }
            );
        }

        View sep = new View(ctx);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                Math.max(1, Math.round(0.8f * density)),
                Math.round(18 * density)
        );
        sep.setLayoutParams(sepLp);
        sep.setBackgroundColor(palette.divider);

        bar.addView(leftAction);
        bar.addView(sep);
        bar.addView(rightAction);

        bar.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int popW = bar.getMeasuredWidth();
        int popH = bar.getMeasuredHeight();

        PopupWindow popup = new PopupWindow(bar, popW, popH, false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(false);
        popup.setClippingEnabled(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(8f * density);

        RecyclerView targetRv = isFavorites ? rvFavorites : rvHistory;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int[] itemScreenLoc = new int[2];
        holder.itemView.getLocationOnScreen(itemScreenLoc);
        int[] rvScreenLoc = new int[2];
        targetRv.getLocationOnScreen(rvScreenLoc);

        int marginScreen = Math.round(12f * density);
        int desiredScreenX = itemScreenLoc[0] + (holder.itemView.getWidth() - popW) / 2;
        int clampedScreenX = Math.max(marginScreen, Math.min(dm.widthPixels - popW - marginScreen, desiredScreenX));
        int xoff = clampedScreenX - itemScreenLoc[0];

        int overlapPad = Math.round(2f * density);
        int rvTop = rvScreenLoc[1];
        int rvBottom = rvTop + targetRv.getHeight();
        int safeTop = Math.max(Math.round(52f * density), rvTop - Math.round(6f * density));
        int safeBottom = Math.min(dm.heightPixels - Math.round(48f * density), rvBottom + Math.round(6f * density));

        int yAbove = itemScreenLoc[1] - popH + overlapPad;
        int yBelow = itemScreenLoc[1] + holder.itemView.getHeight() - overlapPad;
        int yoff;
        if (yAbove >= safeTop) {
            yoff = -(holder.itemView.getHeight() + popH - overlapPad);
        } else if (yBelow + popH <= safeBottom) {
            yoff = -overlapPad;
        } else {
            int clampedScreenY = Math.max(rvTop + Math.round(8f * density),
                    Math.min(rvBottom - popH - Math.round(8f * density),
                            itemScreenLoc[1] + Math.round(24f * density)));
            yoff = (clampedScreenY - itemScreenLoc[1]) - holder.itemView.getHeight();
        }

        bar.setAlpha(0f);
        bar.setScaleX(0.92f);
        bar.setScaleY(0.92f);
        popup.showAsDropDown(holder.itemView, xoff, yoff, Gravity.START | Gravity.TOP);
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToRootView(ctx, bar);
        bar.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(130L)
                .setInterpolator(PathInterpolatorCompat.create(0.16f, 1.0f, 0.3f, 1.0f))
                .start();

        this.floatingActionPopup = popup;
        this.activeFloatingHolder = holder;
        holder.setFloatingHighlight(true, palette);
    }

    @NonNull
    private TextView createFloatingActionButton(@NonNull CharSequence label,
                                                int textColor,
                                                boolean enabled,
                                                @NonNull ThemePalette palette,
                                                float density,
                                                @NonNull View.OnClickListener listener) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Math.round(16 * density), Math.round(8 * density),
                Math.round(16 * density), Math.round(8 * density));
        tv.setMinHeight(Math.round(36 * density));
        if (enabled) {
            TouchEffectHelper.attach(tv, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> {
                        if (isPressed) {
                            GradientDrawable bg = new GradientDrawable();
                            bg.setColor(palette.surfaceBg);
                            bg.setCornerRadius(6 * density);
                            v.setBackground(bg);
                        } else {
                            v.setBackground(null);
                        }
                    },
                    listener);
        } else {
            tv.setEnabled(false);
            tv.setClickable(false);
            tv.setFocusable(false);
            tv.setBackground(null);
        }
        return tv;
    }

    private void dismissFloatingActions() {
        consumeOutsidePopupTouch = false;
        if (activeFloatingHolder != null) {
            activeFloatingHolder.setFloatingHighlight(false, resolveActivePalette());
            activeFloatingHolder = null;
        }
        if (floatingActionPopup != null) {
            try {
                if (floatingActionPopup.isShowing()) {
                    floatingActionPopup.dismiss();
                }
            } catch (Throwable ignored) {
            }
            floatingActionPopup = null;
        }
    }

    private void configureWindowSize(@NonNull ThemePalette palette) {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
        int widthPx = Math.max(1, Math.round(dm.widthPixels * DIALOG_WIDTH_RATIO));
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
        WindowManager.LayoutParams lp = window.getAttributes();
        if (lp != null) {
            lp.dimAmount = palette.isDark ? 0.68f : 0.46f;
            window.setAttributes(lp);
        }
        ThemeBinder.applyDialogSystemBars(window, palette.navBarBg);
    }

    @NonNull
    private ThemePalette resolveActivePalette() {
        if (currentPalette != null) {
            return currentPalette;
        }
        return ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        if (popupRoot == null) {
            return;
        }

        popupRoot.applyPalette(palette);
        layoutHeader.setBackgroundColor(palette.barBg);
        styleTabToggle(palette);
        dividerHeader.setBackgroundColor(palette.divider);

        tvHistoryEmpty.setTextColor(palette.textMuted);
        tvFavoritesEmpty.setTextColor(palette.textMuted);

        styleClearButton(palette, false);
        styleHeaderCloseButton(palette, false);

        if (historyAdapter != null) {
            historyAdapter.updatePalette(palette);
        }
        if (favoritesAdapter != null) {
            favoritesAdapter.updatePalette(palette);
        }
        configureWindowSize(palette);
    }

    private void styleTabToggle(@NonNull ThemePalette palette) {
        if (layoutTabToggle == null || viewTabThumb == null) {
            return;
        }
        float density = getContext().getResources().getDisplayMetrics().density;
        int trackColor = palette.isDark
                ? palette.primaryBg
                : ColorUtils.compositeColors(ColorUtils.setAlphaComponent(palette.primaryText, 16), palette.barBg);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(trackColor);
        trackBg.setCornerRadius(6 * density);
        trackBg.setStroke(Math.max(1, Math.round(0.8f * density)), palette.divider);
        layoutTabToggle.setBackground(trackBg);

        GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setColor(palette.isDark ? palette.surfaceBg : palette.cardBg);
        thumbBg.setCornerRadius(4.5f * density);
        thumbBg.setStroke(Math.max(1, Math.round(0.8f * density)), palette.divider);
        viewTabThumb.setBackground(thumbBg);

        boolean historyActive = (activeTab == TAB_HISTORY);
        int inactiveColor = ColorUtils.setAlphaComponent(palette.textSecondary, 200);
        btnTabHistory.setTextColor(historyActive ? palette.primaryText : inactiveColor);
        btnTabHistory.setTypeface(null, historyActive ? Typeface.BOLD : Typeface.NORMAL);
        btnTabFavorites.setTextColor(!historyActive ? palette.primaryText : inactiveColor);
        btnTabFavorites.setTypeface(null, !historyActive ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void styleClearButton(@NonNull ThemePalette palette, boolean isPressed) {
        stylePressTextButton(btnClear, palette.textMuted, palette.errorInfo, palette.surfaceBg, isPressed);
    }

    private void styleHeaderCloseButton(@NonNull ThemePalette palette, boolean isPressed) {
        stylePressTextButton(btnHeaderClose, palette.textSecondary, palette.primaryText, palette.surfaceBg, isPressed);
    }

    private void stylePressTextButton(@Nullable TextView button,
                                      int normalColor,
                                      int pressedColor,
                                      int pressedBgColor,
                                      boolean isPressed) {
        if (button == null) {
            return;
        }
        float density = getContext().getResources().getDisplayMetrics().density;
        button.setTextColor(isPressed ? pressedColor : normalColor);
        if (isPressed) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(pressedBgColor);
            bg.setCornerRadius(4 * density);
            button.setBackground(bg);
        } else {
            button.setBackground(null);
        }
    }

    // =========================================================================
    // ViewPager2 双页适配器
    // =========================================================================

    private final class HistoryPagerAdapter extends RecyclerView.Adapter<HistoryPagerAdapter.PageHolder> {
        @Override
        public int getItemCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return position;
        }

        @NonNull
        @Override
        public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View pageView = (viewType == TAB_FAVORITES) ? pageFavorites : pageHistory;
            if (pageView.getParent() instanceof ViewGroup) {
                ((ViewGroup) pageView.getParent()).removeView(pageView);
            }
            pageView.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new PageHolder(pageView);
        }

        @Override
        public void onBindViewHolder(@NonNull PageHolder holder, int position) {
        }

        final class PageHolder extends RecyclerView.ViewHolder {
            PageHolder(@NonNull View itemView) {
                super(itemView);
            }
        }
    }

    // =========================================================================
    // RecyclerView 适配器与时间轴条目视图绑定
    // =========================================================================

    private final class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {

        private final List<Ao3FilterConditionGroup> items = new ArrayList<>();
        private final boolean favoritesMode;
        private Ao3FilterParams activeParams = new Ao3FilterParams();
        private ThemePalette palette = ThemePalette.getDefault();

        HistoryAdapter(boolean favoritesMode) {
            this.favoritesMode = favoritesMode;
        }

        void submit(@NonNull List<Ao3FilterConditionGroup> newItems,
                    @NonNull Ao3FilterParams currentParams,
                    @NonNull ThemePalette themePalette) {
            this.items.clear();
            this.items.addAll(newItems);
            this.activeParams = currentParams;
            this.palette = themePalette;
            notifyDataSetChanged();
        }

        void updatePalette(@NonNull ThemePalette themePalette) {
            this.palette = themePalette;
            notifyDataSetChanged();
        }

        void swapItems(int fromPosition, int toPosition) {
            if (fromPosition < 0 || fromPosition >= items.size()
                    || toPosition < 0 || toPosition >= items.size()) {
                return;
            }
            Collections.swap(items, fromPosition, toPosition);
            notifyItemMoved(fromPosition, toPosition);
        }

        @NonNull
        List<Ao3FilterConditionGroup> snapshotItems() {
            return new ArrayList<>(items);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_ao3_history_group, parent, false);
            return new ViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Ao3FilterConditionGroup group = items.get(position);
            boolean isCurrent = !activeParams.isDefault() && group.sameFilterAs(activeParams);
            boolean showTopLine = position > 0;
            boolean showBottomLine = position < items.size() - 1;
            holder.bind(group, favoritesMode, isCurrent, showTopLine, showBottomLine, palette);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class ViewHolder extends RecyclerView.ViewHolder {

            private final View itemRoot;
            private final TimelineNodeView timelineNodeView;
            private final View metaRow;
            private final TextView tvTime;
            private final TextView tvCurrentBadge;
            private final TextView btnDelete;
            private final TagFlowLayout flowConditions;

            @Nullable
            private Ao3FilterConditionGroup boundGroup;
            private boolean boundIsCurrent = false;
            private boolean boundFavoritesMode = false;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                itemRoot = itemView.findViewById(R.id.item_history_group_root);
                timelineNodeView = itemView.findViewById(R.id.view_history_timeline_node);
                metaRow = itemView.findViewById(R.id.layout_history_meta_row);
                tvTime = itemView.findViewById(R.id.tv_history_time);
                tvCurrentBadge = itemView.findViewById(R.id.tv_history_current_badge);
                btnDelete = itemView.findViewById(R.id.btn_history_item_delete);
                flowConditions = itemView.findViewById(R.id.flow_history_conditions);

                float density = itemView.getResources().getDisplayMetrics().density;
                int spacingPx = Math.max(1, Math.round(4.5f * density));
                flowConditions.setSpacing(spacingPx, spacingPx);

                // 历史条目的单条删除按钮：严禁添加点击/触摸动效，无二次确认
                btnDelete.setBackground(null);
                btnDelete.setStateListAnimator(null);
                btnDelete.setOnClickListener(v -> {
                    dismissFloatingActions();
                    if (boundGroup != null && !boundFavoritesMode) {
                        historyQueue.remove(boundGroup);
                    }
                });

                bindItemGestures();
            }

            @Nullable
            Ao3FilterConditionGroup getBoundGroup() {
                return boundGroup;
            }

            boolean isFavoritesMode() {
                return boundFavoritesMode;
            }

            @SuppressLint("ClickableViewAccessibility")
            private void bindItemGestures() {
                TouchEffectHelper.clearDefaultRipple(itemRoot);
                final int touchSlop = ViewConfiguration.get(itemRoot.getContext()).getScaledTouchSlop();
                final int longPressTimeout = ViewConfiguration.getLongPressTimeout();

                itemRoot.setOnTouchListener(new View.OnTouchListener() {
                    private boolean isDown = false;
                    private boolean isLongPressed = false;
                    private boolean isDragging = false;
                    private float downRawX = 0f;
                    private float downRawY = 0f;
                    private final Runnable longPressRunnable = () -> {
                        if (!isDown) {
                            return;
                        }
                        isLongPressed = true;
                        animateItemPress(false);
                        itemRoot.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        if (boundFavoritesMode) {
                            ViewParent parent = itemRoot.getParent();
                            if (parent != null) {
                                parent.requestDisallowInterceptTouchEvent(true);
                            }
                        }
                        showFloatingActionsForHolder(ViewHolder.this);
                    };

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                isDown = true;
                                isLongPressed = false;
                                isDragging = false;
                                downRawX = event.getRawX();
                                downRawY = event.getRawY();
                                animateItemPress(true);
                                applyRowBackground(boundIsCurrent, true, palette);
                                v.postDelayed(longPressRunnable, longPressTimeout);
                                return true;

                            case MotionEvent.ACTION_MOVE:
                                if (!isDown) {
                                    return false;
                                }
                                float dx = Math.abs(event.getRawX() - downRawX);
                                float dy = Math.abs(event.getRawY() - downRawY);
                                if (!isLongPressed) {
                                    if (dx > touchSlop || dy > touchSlop) {
                                        isDown = false;
                                        v.removeCallbacks(longPressRunnable);
                                        animateItemPress(false);
                                        applyRowBackground(boundIsCurrent, false, palette);
                                        return false;
                                    }
                                    return true;
                                }
                                if (boundFavoritesMode && !isDragging && (dx > touchSlop || dy > touchSlop)) {
                                    isDragging = true;
                                    isDown = false;
                                    dismissFloatingActions();
                                    ViewParent parent = v.getParent();
                                    if (parent != null) {
                                        parent.requestDisallowInterceptTouchEvent(false);
                                    }
                                    if (itemTouchHelper != null) {
                                        itemTouchHelper.startDrag(ViewHolder.this);
                                    }
                                    return false;
                                }
                                return true;

                            case MotionEvent.ACTION_UP:
                                v.removeCallbacks(longPressRunnable);
                                if (boundFavoritesMode) {
                                    ViewParent parent = v.getParent();
                                    if (parent != null) {
                                        parent.requestDisallowInterceptTouchEvent(false);
                                    }
                                }
                                boolean handleClick = isDown && !isLongPressed;
                                isDown = false;
                                isLongPressed = false;
                                isDragging = false;
                                animateItemPress(false);
                                if (activeFloatingHolder != ViewHolder.this) {
                                    applyRowBackground(boundIsCurrent, false, palette);
                                }
                                if (handleClick && boundGroup != null) {
                                    if (selectListener != null) {
                                        selectListener.onGroupSelected(boundGroup);
                                    }
                                    dismiss();
                                }
                                return true;

                            case MotionEvent.ACTION_CANCEL:
                                v.removeCallbacks(longPressRunnable);
                                if (boundFavoritesMode) {
                                    ViewParent parent = v.getParent();
                                    if (parent != null) {
                                        parent.requestDisallowInterceptTouchEvent(false);
                                    }
                                }
                                isDown = false;
                                isLongPressed = false;
                                isDragging = false;
                                animateItemPress(false);
                                if (activeFloatingHolder != ViewHolder.this) {
                                    applyRowBackground(boundIsCurrent, false, palette);
                                }
                                return true;

                            default:
                                return false;
                        }
                    }
                });
            }

            private void animateItemPress(boolean pressed) {
                float targetScale = pressed ? 0.972f : 1.0f;
                long duration = pressed ? 110L : 180L;
                itemRoot.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .setDuration(duration)
                        .setInterpolator(TouchEffectHelper.INTERPOLATOR)
                        .start();
            }

            void setDraggingVisualState(boolean dragging, @NonNull ThemePalette palette) {
                float density = itemRoot.getResources().getDisplayMetrics().density;
                itemRoot.setTranslationZ(dragging ? 6f * density : 0f);
                itemRoot.setAlpha(dragging ? 0.96f : 1.0f);
                applyRowBackground(boundIsCurrent, dragging, palette);
            }

            void setFloatingHighlight(boolean highlighted, @NonNull ThemePalette palette) {
                applyRowBackground(boundIsCurrent, highlighted, palette);
            }

            void bind(@NonNull Ao3FilterConditionGroup group,
                      boolean isFavoritesMode,
                      boolean isCurrent,
                      boolean showTopLine,
                      boolean showBottomLine,
                      @NonNull ThemePalette palette) {
                this.boundGroup = group;
                this.boundFavoritesMode = isFavoritesMode;
                this.boundIsCurrent = isCurrent;

                Context ctx = itemView.getContext();
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                float density = dm.density;

                applyRowBackground(isCurrent, false, palette);
                timelineNodeView.configure(showTopLine, showBottomLine, isCurrent, metaRow, palette);

                String titleText = isFavoritesMode
                        ? group.getDisplayLabel(ctx)
                        : group.formatShortTimestamp(ctx);
                tvTime.setText(titleText);
                tvTime.setTextColor(isCurrent ? palette.accent : palette.textSecondary);

                // 为自定义收藏名预留充足宽度，同时避免挤压末尾“当前”标记
                int popupW = Math.round(dm.widthPixels * DIALOG_WIDTH_RATIO);
                int reservedPx = Math.round((isFavoritesMode ? 105f : 132f) * density);
                tvTime.setMaxWidth(Math.max(Math.round(90f * density), popupW - reservedPx));

                int accentBorder = ColorUtils.setAlphaComponent(palette.accent, 72);
                if (isCurrent) {
                    tvCurrentBadge.setVisibility(View.VISIBLE);
                    tvCurrentBadge.setTextColor(palette.accent);
                    GradientDrawable badgeBg = new GradientDrawable();
                    badgeBg.setColor(palette.cardBg);
                    badgeBg.setCornerRadius(3 * density);
                    badgeBg.setStroke(Math.max(1, Math.round(1.0f * density)), accentBorder);
                    tvCurrentBadge.setBackground(badgeBg);
                } else {
                    tvCurrentBadge.setVisibility(View.GONE);
                }

                // 收藏页不展示单条右上角删除 ×，仅历史页展示
                btnDelete.setVisibility(isFavoritesMode ? View.GONE : View.VISIBLE);
                btnDelete.setTextColor(ColorUtils.setAlphaComponent(palette.textMuted, 184));

                List<Ao3FilterCondition> conditions = group.getConditions();
                int padH = Math.round(7.5f * density);
                int padV = Math.round(3f * density);
                float pillRadius = 5 * density;
                int currentStrokePx = Math.max(1, Math.round(0.8f * density));

                for (int i = 0; i < conditions.size(); i++) {
                    Ao3FilterCondition condition = conditions.get(i);
                    TextView pillView = flowConditions.getOrCreateChildTextView(i);
                    pillView.setPadding(padH, padV, padH, padV);
                    pillView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                    pillView.setSingleLine(false);
                    pillView.setIncludeFontPadding(false);
                    pillView.setTextColor(palette.primaryText);
                    pillView.setText(condition.formatStyledText(ctx, palette.textSecondary, palette.primaryText));

                    GradientDrawable pillBg = new GradientDrawable();
                    pillBg.setCornerRadius(pillRadius);
                    if (isCurrent) {
                        pillBg.setColor(palette.cardBg);
                    } else {
                        pillBg.setColor(palette.surfaceBg);
                    }
                    if (condition.isExcluded()) {
                        int excludeStrokePx = Math.max(1, Math.round(1.0f * density));
                        pillBg.setStroke(excludeStrokePx, palette.errorInfo);
                    } else if (isCurrent) {
                        pillBg.setStroke(currentStrokePx, accentBorder);
                    } else {
                        pillBg.setStroke(0, Color.TRANSPARENT);
                    }
                    pillView.setBackground(pillBg);
                }
                flowConditions.trimUnusedViews(conditions.size());
            }

            private void applyRowBackground(boolean isCurrent, boolean isPressed, @NonNull ThemePalette palette) {
                float density = itemRoot.getResources().getDisplayMetrics().density;
                if (!isCurrent && !isPressed) {
                    itemRoot.setBackground(null);
                    return;
                }
                int color;
                if (isCurrent) {
                    color = isPressed
                            ? ColorUtils.compositeColors(
                                    ColorUtils.setAlphaComponent(palette.primaryText, 12),
                                    ColorUtils.compositeColors(palette.accentSecondary, palette.cardBg))
                            : palette.accentSecondary;
                } else {
                    color = ColorUtils.compositeColors(
                            ColorUtils.setAlphaComponent(palette.primaryText, 10),
                            palette.surfaceBg);
                }
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(color);
                bg.setCornerRadius(6 * density);
                itemRoot.setBackground(bg);
            }
        }
    }

    // =========================================================================
    // 自定义限高与小圆角外边框弹窗根容器 (80% 宽 + minH 170dp .. maxH ~496dp)
    // =========================================================================

    public static class PopupRootLayout extends LinearLayout {

        interface ActivePageSupplier {
            @Nullable
            View getActivePageView();
        }

        private final float cornerRadiusPx;
        private final int strokeWidthPx;
        private final int minHeightPx;
        private final int baseMaxHeightPx;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF borderRect = new RectF();

        private View headerView;
        private View dividerHeaderView;
        private View bodyView;
        @Nullable
        private ActivePageSupplier activePageSupplier;

        public PopupRootLayout(Context context) {
            this(context, null);
        }

        public PopupRootLayout(Context context, @Nullable AttributeSet attrs) {
            this(context, attrs, 0);
        }

        public PopupRootLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
            super(context, attrs, defStyleAttr);
            float density = context.getResources().getDisplayMetrics().density;
            this.cornerRadiusPx = 8f * density;
            this.strokeWidthPx = Math.max(1, Math.round(1f * density));
            this.minHeightPx = Math.round(170f * density);
            int screenH = context.getResources().getDisplayMetrics().heightPixels;
            this.baseMaxHeightPx = Math.max(this.minHeightPx,
                    Math.min(Math.round(496f * density), Math.round(screenH * 0.67f)));

            setWillNotDraw(false);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeWidthPx);
            strokePaint.setColor(Color.TRANSPARENT);

            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadiusPx);
                }
            });
            setClipToOutline(true);
        }

        @Override
        protected void onFinishInflate() {
            super.onFinishInflate();
            headerView = findViewById(R.id.layout_history_header);
            dividerHeaderView = findViewById(R.id.divider_history_header);
            bodyView = findViewById(R.id.layout_history_body);
        }

        void setActivePageSupplier(@Nullable ActivePageSupplier supplier) {
            this.activePageSupplier = supplier;
        }

        void applyPalette(@NonNull ThemePalette palette) {
            setBackgroundColor(palette.cardBg);
            strokePaint.setColor(palette.divider);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (headerView == null || dividerHeaderView == null || bodyView == null) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                return;
            }

            int maxH = baseMaxHeightPx;
            int minH = minHeightPx;
            if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                int specH = MeasureSpec.getSize(heightMeasureSpec);
                if (specH > 0) {
                    maxH = Math.min(maxH, specH);
                    minH = Math.min(minH, maxH);
                }
            }

            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int specWrapH = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST);

            measureChildWithMargins(headerView, widthMeasureSpec, 0, specWrapH, 0);
            measureChildWithMargins(dividerHeaderView, widthMeasureSpec, 0, specWrapH, 0);

            int chromeH = headerView.getMeasuredHeight()
                    + dividerHeaderView.getMeasuredHeight();
            int maxBodyH = Math.max(0, maxH - chromeH);

            int bodyWidthSpec = getChildMeasureSpec(widthMeasureSpec, getPaddingLeft() + getPaddingRight(),
                    bodyView.getLayoutParams().width);
            View activePage = activePageSupplier != null ? activePageSupplier.getActivePageView() : null;
            int desiredBodyH;
            if (activePage != null) {
                activePage.measure(bodyWidthSpec, MeasureSpec.makeMeasureSpec(maxBodyH, MeasureSpec.AT_MOST));
                desiredBodyH = activePage.getMeasuredHeight();
            } else {
                bodyView.measure(bodyWidthSpec, MeasureSpec.makeMeasureSpec(maxBodyH, MeasureSpec.AT_MOST));
                desiredBodyH = bodyView.getMeasuredHeight();
            }

            int desiredTotal = chromeH + desiredBodyH;
            int clampedTotal = Math.max(minH, Math.min(maxH, desiredTotal));
            int finalBodyH = Math.max(0, clampedTotal - chromeH);

            bodyView.measure(bodyWidthSpec, MeasureSpec.makeMeasureSpec(finalBodyH, MeasureSpec.EXACTLY));

            setMeasuredDimension(widthSize, clampedTotal);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (strokePaint.getColor() != Color.TRANSPARENT && getWidth() > 0 && getHeight() > 0) {
                float half = strokeWidthPx * 0.5f;
                borderRect.set(half, half, getWidth() - half, getHeight() - half);
                float r = Math.max(0f, cornerRadiusPx - half);
                canvas.drawRoundRect(borderRect, r, r, strokePaint);
            }
        }
    }

    // =========================================================================
    // 左侧时间轴圆点与连接竖线自定义轨道视图
    // =========================================================================

    public static class TimelineNodeView extends View {

        private final float centerX;
        private final float defaultDotCenterY;
        private final float dotRadius;
        private final float dotStrokeWidth;
        private final float haloRadius;

        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private boolean showTopLine;
        private boolean showBottomLine;
        private boolean isCurrent;
        @Nullable
        private View alignTargetView;

        public TimelineNodeView(Context context) {
            this(context, null);
        }

        public TimelineNodeView(Context context, @Nullable AttributeSet attrs) {
            this(context, attrs, 0);
        }

        public TimelineNodeView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
            super(context, attrs, defStyleAttr);
            float density = context.getResources().getDisplayMetrics().density;
            this.centerX = 6f * density;
            this.defaultDotCenterY = 14f * density;
            this.dotRadius = 3.6f * density;
            this.dotStrokeWidth = 1.6f * density;
            this.haloRadius = 6.8f * density;

            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(Math.max(1f, 1.2f * density));

            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(dotStrokeWidth);
            haloPaint.setStyle(Paint.Style.FILL);
        }

        void configure(boolean showTopLine,
                       boolean showBottomLine,
                       boolean isCurrent,
                       @Nullable View alignTargetView,
                       @NonNull ThemePalette palette) {
            this.showTopLine = showTopLine;
            this.showBottomLine = showBottomLine;
            this.isCurrent = isCurrent;
            this.alignTargetView = alignTargetView;

            int solidDivider = ColorUtils.compositeColors(palette.divider, palette.cardBg);
            linePaint.setColor(solidDivider);

            if (isCurrent) {
                haloPaint.setColor(palette.accentSecondary);
                fillPaint.setColor(palette.accent);
                strokePaint.setColor(palette.accent);
            } else {
                haloPaint.setColor(Color.TRANSPARENT);
                fillPaint.setColor(palette.cardBg);
                strokePaint.setColor(palette.textMuted);
            }
            invalidate();
        }

        private float resolveDotCenterY() {
            if (alignTargetView != null && alignTargetView.getHeight() > 0 && alignTargetView.getParent() instanceof View) {
                View container = (View) alignTargetView.getParent();
                return container.getTop() + alignTargetView.getTop() + alignTargetView.getHeight() * 0.5f;
            }
            return defaultDotCenterY;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float h = getHeight();
            if (h <= 0f) {
                return;
            }

            float dotCy = resolveDotCenterY();
            float dotOuter = dotRadius + dotStrokeWidth * 0.5f;

            if (showTopLine && dotCy - dotOuter > 0f) {
                canvas.drawLine(centerX, 0f, centerX, dotCy - dotOuter, linePaint);
            }
            if (showBottomLine && dotCy + dotOuter < h) {
                canvas.drawLine(centerX, dotCy + dotOuter, centerX, h, linePaint);
            }

            if (isCurrent) {
                canvas.drawCircle(centerX, dotCy, haloRadius, haloPaint);
            }
            canvas.drawCircle(centerX, dotCy, dotRadius, fillPaint);
            canvas.drawCircle(centerX, dotCy, dotRadius, strokePaint);
        }
    }
}
