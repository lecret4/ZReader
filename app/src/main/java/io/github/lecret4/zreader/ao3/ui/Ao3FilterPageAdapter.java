package io.github.lecret4.zreader.ao3.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3AutocompleteEngine;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterFieldId;
import io.github.lecret4.zreader.ao3.model.Ao3FilterLayoutConfig;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3FilterRangeHelper;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;
import io.github.lecret4.zreader.common.ui.AdaptiveOptionTextView;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * AO3 筛选器单页（包含页或排除页）动态列表适配器与拖拽控制器。
 */
final class Ao3FilterPageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Host {
        @NonNull ThemePalette resolvePalette();
        @NonNull Ao3FilterLayoutConfig.PageConfig getActivePageConfig(boolean excludePage);
        boolean isEditMode();

        void clearFocusAndSuggest();
        void onSuggestQuery(@NonNull String rawQuery,
                            @NonNull Ao3AutocompleteEngine.Scope scope,
                            boolean excluded,
                            @NonNull RecyclerView rv,
                            @NonNull Ao3AutocompleteAdapter adapter);

        // 正常模式：工作状态读写
        @NonNull String getTextValue(@NonNull Ao3FilterFieldId fieldId, boolean excludePage);
        void setTextValue(@NonNull Ao3FilterFieldId fieldId, boolean excludePage, @NonNull String value);

        @NonNull Set<String> getTagSet(@NonNull Ao3FilterFieldId fieldId, boolean excludePage);

        @NonNull String getNumericRule(@NonNull Ao3FilterFieldId fieldId);
        void setNumericRule(@NonNull Ao3FilterFieldId fieldId, @NonNull String rule);

        @NonNull String getDateRule();
        void setDateRule(@NonNull String rule);
        boolean isCustomDateExpanded();
        void setCustomDateExpanded(boolean expanded);
        @NonNull Ao3FilterRangeHelper.DateUnit getSelectedDateUnit();
        void setSelectedDateUnit(@NonNull Ao3FilterRangeHelper.DateUnit unit);

        @NonNull Ao3FilterParams.LanguageFilterMode getLanguageMode(boolean excludePage);
        void setLanguageMode(boolean excludePage, @NonNull Ao3FilterParams.LanguageFilterMode mode);
        @NonNull String getCustomLanguageCode(boolean excludePage);
        void setCustomLanguageCode(boolean excludePage, @NonNull String code);
        boolean isCustomLanguageBoxOpen(boolean excludePage);
        void setCustomLanguageBoxOpen(boolean excludePage, boolean open);

        @NonNull Ao3FilterParams.CompletionFilter getCompletion();
        void setCompletion(@NonNull Ao3FilterParams.CompletionFilter value);
        @NonNull Ao3FilterParams.CrossoverFilter getCrossover();
        void setCrossover(@NonNull Ao3FilterParams.CrossoverFilter value);
        @NonNull Ao3FilterParams.SingleChapterFilter getSingleChapter();
        void setSingleChapter(@NonNull Ao3FilterParams.SingleChapterFilter value);
        @Nullable Ao3Rating getIncludeRating();
        void setIncludeRating(@Nullable Ao3Rating value);
        @NonNull Set<Ao3Rating> getExcludeRatings();
        @NonNull Set<Ao3Warning> getWarnings(boolean excludePage);
        @NonNull Set<String> getCategories(boolean excludePage);
        @NonNull Ao3FilterParams.SortOrder getSortOrder();
        void setSortOrder(@NonNull Ao3FilterParams.SortOrder value);
        @NonNull Ao3FilterParams.SortDirection getSortDirection();
        void setSortDirection(@NonNull Ao3FilterParams.SortDirection value);

        // 编辑模式交互回调
        void onFieldLongPressMenu(@NonNull Ao3FilterPageAdapter adapter,
                                  @NonNull FieldViewHolder holder,
                                  @NonNull Ao3FilterLayoutConfig.FieldConfig config);
        void onFieldDragStart(@NonNull Ao3FilterPageAdapter adapter,
                              @NonNull FieldViewHolder holder);
        void onFieldDragStateChanged(boolean dragging);
        void onFieldOrderCommitted(@NonNull Ao3FilterPageAdapter adapter,
                                   boolean excludePage,
                                   @NonNull List<Ao3FilterFieldId> normalOrder,
                                   @NonNull List<Ao3FilterFieldId> uncommonOrder,
                                   @NonNull List<Ao3FilterFieldId> hiddenOrder);
        void onPresetAddClicked(boolean excludePage, @NonNull Ao3FilterFieldId fieldId);
        void onPresetEditClicked(boolean excludePage,
                                 @NonNull Ao3FilterFieldId fieldId,
                                 @NonNull Ao3FilterLayoutConfig.PresetOption option);
        void onFixedOptionRenameClicked(boolean excludePage,
                                        @NonNull Ao3FilterFieldId fieldId,
                                        @NonNull String optionKey,
                                        @NonNull String defaultDisplayLabel,
                                        @NonNull String currentCustomLabel);
        void onFreeInputToggleClicked(boolean excludePage, @NonNull Ao3FilterFieldId fieldId);
        void dismissFloatingActions();
    }

    private enum RowType {
        FIELD,
        UNCOMMON_HEADER,
        UNCOMMON_EMPTY,
        HIDDEN_HEADER
    }

    private static final class PageRow {
        final RowType type;
        @Nullable final Ao3FilterFieldId fieldId;
        @NonNull Ao3FilterLayoutConfig.Section section;
        int uncommonVisibleCount = 0;

        PageRow(@NonNull RowType type,
                @Nullable Ao3FilterFieldId fieldId,
                @NonNull Ao3FilterLayoutConfig.Section section) {
            this.type = type;
            this.fieldId = fieldId;
            this.section = section;
        }
    }

    private static final int VIEW_TYPE_UNCOMMON_HEADER = 1;
    private static final int VIEW_TYPE_UNCOMMON_EMPTY = 2;
    private static final int VIEW_TYPE_HIDDEN_HEADER = 3;
    private static final int VIEW_TYPE_FIELD_BASE = 100;

    private static final String ADD_PRESET_SENTINEL = "__ADD_PRESET__";
    private static final String FREE_INPUT_TOGGLE_SENTINEL = "__FREE_INPUT_TOGGLE__";

    private final Context context;
    private final boolean excludePage;
    private final Host host;
    private final List<PageRow> rows = new ArrayList<>();
    private final List<Ao3AutocompleteAdapter> suggestAdapters = new ArrayList<>();
    private final List<RecyclerView> suggestRecyclers = new ArrayList<>();
    private final List<FieldViewHolder> createdFieldHolders = new ArrayList<>();

    private boolean uncommonExpandedInNormal = false;
    @Nullable private ItemTouchHelper itemTouchHelper;
    @Nullable private RecyclerView attachedRecyclerView;
    @Nullable private DefaultItemAnimator defaultItemAnimator;
    @Nullable private View.OnLayoutChangeListener pendingRestoreAnimatorListener;
    @Nullable private Ao3FilterFieldId floatingHighlightFieldId;

    Ao3FilterPageAdapter(@NonNull Context context, boolean excludePage, @NonNull Host host) {
        this.context = context;
        this.excludePage = excludePage;
        this.host = host;
    }

    void attachToRecyclerView(@NonNull RecyclerView rv) {
        this.attachedRecyclerView = rv;
        rv.setLayoutManager(new LinearLayoutManager(context));
        rv.setItemViewCacheSize(24);
        DefaultItemAnimator animator = new DefaultItemAnimator();
        animator.setSupportsChangeAnimations(false);
        this.defaultItemAnimator = animator;
        rv.setItemAnimator(animator);
        rv.addItemDecoration(new UncommonGroupDecoration());
        rv.setAdapter(this);

        this.itemTouchHelper = new ItemTouchHelper(new DragCallback());
        this.itemTouchHelper.attachToRecyclerView(rv);
    }

    void resetUncommonExpandedState() {
        this.uncommonExpandedInNormal = false;
    }

    void setFloatingHighlightFieldId(@Nullable Ao3FilterFieldId fieldId) {
        this.floatingHighlightFieldId = fieldId;
    }

    void hideAllSuggestions() {
        for (RecyclerView rv : suggestRecyclers) {
            rv.setVisibility(View.GONE);
        }
    }

    void notifyThemeChanged(@NonNull ThemePalette palette) {
        for (Ao3AutocompleteAdapter adapter : suggestAdapters) {
            adapter.applyTheme(palette);
        }
        notifyDataSetChanged();
    }

    void flushAllPendingInputs() {
        for (FieldViewHolder holder : createdFieldHolders) {
            holder.flushPendingTagIfVisible();
            holder.flushCustomDateToHostIfOpen();
        }
    }

    void syncKeywordFieldIfBound(@NonNull String keyword) {
        if (excludePage) {
            return;
        }
        for (FieldViewHolder holder : createdFieldHolders) {
            if (holder.fieldId == Ao3FilterFieldId.ANY_FIELD && !host.isEditMode()) {
                holder.syncExternalText(keyword);
                break;
            }
        }
    }

    void rebuild() {
        Ao3FilterLayoutConfig.PageConfig pageConfig = host.getActivePageConfig(excludePage);
        boolean editMode = host.isEditMode();
        rows.clear();

        if (editMode) {
            for (Ao3FilterLayoutConfig.FieldConfig fc : pageConfig.getFieldsBySection(Ao3FilterLayoutConfig.Section.NORMAL)) {
                rows.add(new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.NORMAL));
            }

            PageRow uncommonHeader = new PageRow(RowType.UNCOMMON_HEADER, null, Ao3FilterLayoutConfig.Section.UNCOMMON);
            List<Ao3FilterLayoutConfig.FieldConfig> uncommonFields = pageConfig.getFieldsBySection(Ao3FilterLayoutConfig.Section.UNCOMMON);
            uncommonHeader.uncommonVisibleCount = uncommonFields.size();
            rows.add(uncommonHeader);

            if (uncommonFields.isEmpty()) {
                rows.add(new PageRow(RowType.UNCOMMON_EMPTY, null, Ao3FilterLayoutConfig.Section.UNCOMMON));
            } else {
                for (Ao3FilterLayoutConfig.FieldConfig fc : uncommonFields) {
                    rows.add(new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.UNCOMMON));
                }
            }

            List<Ao3FilterLayoutConfig.FieldConfig> hiddenFields = pageConfig.getFieldsBySection(Ao3FilterLayoutConfig.Section.HIDDEN);
            if (!hiddenFields.isEmpty()) {
                rows.add(new PageRow(RowType.HIDDEN_HEADER, null, Ao3FilterLayoutConfig.Section.HIDDEN));
                for (Ao3FilterLayoutConfig.FieldConfig fc : hiddenFields) {
                    rows.add(new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.HIDDEN));
                }
            }
        } else {
            for (Ao3FilterLayoutConfig.FieldConfig fc : pageConfig.getVisibleNormalModeFields(Ao3FilterLayoutConfig.Section.NORMAL)) {
                rows.add(new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.NORMAL));
            }

            List<Ao3FilterLayoutConfig.FieldConfig> uncommonVisible = pageConfig.getVisibleNormalModeFields(Ao3FilterLayoutConfig.Section.UNCOMMON);
            if (!uncommonVisible.isEmpty()) {
                if (uncommonExpandedInNormal) {
                    for (Ao3FilterLayoutConfig.FieldConfig fc : uncommonVisible) {
                        rows.add(new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.UNCOMMON));
                    }
                }
                PageRow header = new PageRow(RowType.UNCOMMON_HEADER, null, Ao3FilterLayoutConfig.Section.UNCOMMON);
                header.uncommonVisibleCount = uncommonVisible.size();
                rows.add(header);
            }
        }

        restoreDefaultItemAnimatorIfNeeded();
        notifyDataSetChanged();
        if (attachedRecyclerView != null) {
            attachedRecyclerView.invalidateItemDecorations();
        }
    }

    private void suppressNextLayoutAnimation() {
        if (attachedRecyclerView == null) {
            return;
        }
        RecyclerView.ItemAnimator currentAnimator = attachedRecyclerView.getItemAnimator();
        if (currentAnimator != null) {
            currentAnimator.endAnimations();
        }
        if (pendingRestoreAnimatorListener != null) {
            attachedRecyclerView.removeOnLayoutChangeListener(pendingRestoreAnimatorListener);
            pendingRestoreAnimatorListener = null;
        }
        attachedRecyclerView.setItemAnimator(null);
        pendingRestoreAnimatorListener = new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                v.removeOnLayoutChangeListener(this);
                if (pendingRestoreAnimatorListener == this) {
                    pendingRestoreAnimatorListener = null;
                }
                if (attachedRecyclerView == v && defaultItemAnimator != null) {
                    attachedRecyclerView.setItemAnimator(defaultItemAnimator);
                }
            }
        };
        attachedRecyclerView.addOnLayoutChangeListener(pendingRestoreAnimatorListener);
    }

    private void restoreDefaultItemAnimatorIfNeeded() {
        if (attachedRecyclerView == null) {
            return;
        }
        if (pendingRestoreAnimatorListener != null) {
            attachedRecyclerView.removeOnLayoutChangeListener(pendingRestoreAnimatorListener);
            pendingRestoreAnimatorListener = null;
        }
        if (attachedRecyclerView.getItemAnimator() == null && defaultItemAnimator != null) {
            attachedRecyclerView.setItemAnimator(defaultItemAnimator);
        }
    }

    private void toggleUncommonExpandedInNormal() {
        if (host.isEditMode()) {
            return;
        }
        int headerIdx = findRowIndex(RowType.UNCOMMON_HEADER);
        if (headerIdx < 0) {
            uncommonExpandedInNormal = !uncommonExpandedInNormal;
            rebuild();
            return;
        }

        List<Ao3FilterLayoutConfig.FieldConfig> uncommonVisible =
                host.getActivePageConfig(excludePage).getVisibleNormalModeFields(Ao3FilterLayoutConfig.Section.UNCOMMON);

        if (uncommonExpandedInNormal) {
            restoreDefaultItemAnimatorIfNeeded();
            int firstUncommonIdx = headerIdx;
            while (firstUncommonIdx > 0
                    && rows.get(firstUncommonIdx - 1).type == RowType.FIELD
                    && rows.get(firstUncommonIdx - 1).section == Ao3FilterLayoutConfig.Section.UNCOMMON) {
                firstUncommonIdx--;
            }
            int removeCount = headerIdx - firstUncommonIdx;
            uncommonExpandedInNormal = false;
            if (removeCount > 0) {
                rows.subList(firstUncommonIdx, headerIdx).clear();
                notifyItemRangeRemoved(firstUncommonIdx, removeCount);
            }
            PageRow headerRow = rows.get(firstUncommonIdx);
            headerRow.uncommonVisibleCount = uncommonVisible.size();
            notifyItemChanged(firstUncommonIdx, headerRow);

            if (attachedRecyclerView != null) {
                attachedRecyclerView.invalidateItemDecorations();
                attachedRecyclerView.post(() -> {
                    if (attachedRecyclerView != null && !rows.isEmpty()) {
                        attachedRecyclerView.scrollBy(0, 100000);
                    }
                });
            }
        } else {
            uncommonExpandedInNormal = true;
            suppressNextLayoutAnimation();
            if (!uncommonVisible.isEmpty()) {
                for (int i = 0; i < uncommonVisible.size(); i++) {
                    Ao3FilterLayoutConfig.FieldConfig fc = uncommonVisible.get(i);
                    rows.add(headerIdx + i, new PageRow(RowType.FIELD, fc.getFieldId(), Ao3FilterLayoutConfig.Section.UNCOMMON));
                }
                notifyItemRangeInserted(headerIdx, uncommonVisible.size());
                int newHeaderIdx = headerIdx + uncommonVisible.size();
                PageRow headerRow = rows.get(newHeaderIdx);
                headerRow.uncommonVisibleCount = uncommonVisible.size();
                notifyItemChanged(newHeaderIdx, headerRow);
            } else {
                notifyItemChanged(headerIdx, rows.get(headerIdx));
            }
            if (attachedRecyclerView != null) {
                attachedRecyclerView.invalidateItemDecorations();
            }
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @Override
    public int getItemViewType(int position) {
        PageRow row = rows.get(position);
        switch (row.type) {
            case UNCOMMON_HEADER:
                return VIEW_TYPE_UNCOMMON_HEADER;
            case UNCOMMON_EMPTY:
                return VIEW_TYPE_UNCOMMON_EMPTY;
            case HIDDEN_HEADER:
                return VIEW_TYPE_HIDDEN_HEADER;
            case FIELD:
            default:
                return VIEW_TYPE_FIELD_BASE + (row.fieldId != null ? row.fieldId.ordinal() : 0);
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_UNCOMMON_HEADER) {
            return new UncommonHeaderHolder(createUncommonHeaderView());
        }
        if (viewType == VIEW_TYPE_UNCOMMON_EMPTY) {
            return new SimpleTextHolder(createUncommonEmptyView());
        }
        if (viewType == VIEW_TYPE_HIDDEN_HEADER) {
            return new SimpleTextHolder(createHiddenHeaderView());
        }
        Ao3FilterFieldId fieldId = Ao3FilterFieldId.values()[viewType - VIEW_TYPE_FIELD_BASE];
        FieldViewHolder holder = new FieldViewHolder(fieldId);
        createdFieldHolders.add(holder);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        PageRow row = rows.get(position);
        ThemePalette palette = host.resolvePalette();
        boolean editMode = host.isEditMode();

        if (holder instanceof UncommonHeaderHolder) {
            ((UncommonHeaderHolder) holder).bind(row, editMode, palette, position);
        } else if (holder instanceof SimpleTextHolder) {
            ((SimpleTextHolder) holder).bind(row.type, palette);
        } else if (holder instanceof FieldViewHolder && row.fieldId != null) {
            Ao3FilterLayoutConfig.FieldConfig fieldConfig = host.getActivePageConfig(excludePage).getFieldConfig(row.fieldId);
            if (fieldConfig != null) {
                boolean isLastUncommon = isLastUncommonRow(position);
                ((FieldViewHolder) holder).bind(fieldConfig, row.section, editMode, palette, position, isLastUncommon);
            }
        }
    }

    private boolean isUncommonGroupRow(int pos) {
        if (pos < 0 || pos >= rows.size()) return false;
        PageRow row = rows.get(pos);
        return row.type == RowType.UNCOMMON_HEADER
                || row.type == RowType.UNCOMMON_EMPTY
                || (row.type == RowType.FIELD && row.section == Ao3FilterLayoutConfig.Section.UNCOMMON);
    }

    private boolean isLastUncommonRow(int pos) {
        if (!isUncommonGroupRow(pos)) return false;
        return (pos + 1 >= rows.size()) || !isUncommonGroupRow(pos + 1);
    }

    // =========================================================================
    // 统一绘制「不常用筛选条件组」外框与内部分割线
    // =========================================================================

    private final class UncommonGroupDecoration extends RecyclerView.ItemDecoration {
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF groupRect = new RectF();

        UncommonGroupDecoration() {
            strokePaint.setStyle(Paint.Style.STROKE);
            dividerPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            if (host.isEditMode()) {
                drawUncommonGroupContainer(c, parent);
            }
        }

        private void drawUncommonGroupContainer(@NonNull Canvas c, @NonNull RecyclerView parent) {
            int firstGroupPos = findRowIndex(RowType.UNCOMMON_HEADER);
            if (firstGroupPos < 0) {
                return;
            }
            int lastGroupPos = firstGroupPos;
            while (lastGroupPos + 1 < rows.size() && isUncommonGroupRow(lastGroupPos + 1)) {
                lastGroupPos++;
            }

            View firstVisibleChild = null;
            int firstVisiblePos = Integer.MAX_VALUE;
            View lastVisibleChild = null;
            int lastVisiblePos = Integer.MIN_VALUE;
            View headerChild = null;

            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                int pos = parent.getChildAdapterPosition(child);
                if (pos == RecyclerView.NO_POSITION) continue;
                if (pos >= firstGroupPos && pos <= lastGroupPos) {
                    if (pos == firstGroupPos) {
                        headerChild = child;
                    }
                    if (pos < firstVisiblePos) {
                        firstVisiblePos = pos;
                        firstVisibleChild = child;
                    }
                    if (pos > lastVisiblePos) {
                        lastVisiblePos = pos;
                        lastVisibleChild = child;
                    }
                }
            }

            if (firstVisibleChild == null || lastVisibleChild == null) {
                return;
            }

            ThemePalette palette = host.resolvePalette();
            float density = context.getResources().getDisplayMetrics().density;
            float cornerRadius = 10f * density;
            float strokeW = Math.max(1f, 1.15f * density);

            float insetPx = 8f * density;
            float left = parent.getPaddingLeft() + insetPx;
            float right = parent.getWidth() - parent.getPaddingRight() - insetPx;
            float top = (firstVisiblePos == firstGroupPos)
                    ? (firstVisibleChild.getTop() + firstVisibleChild.getTranslationY())
                    : (-cornerRadius * 2f);
            float bottom = (lastVisiblePos == lastGroupPos)
                    ? (lastVisibleChild.getBottom() + lastVisibleChild.getTranslationY())
                    : (parent.getHeight() + cornerRadius * 2f);

            if (bottom <= top) {
                return;
            }

            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(ColorUtils.setAlphaComponent(palette.accent, 130));
            strokePaint.setPathEffect(new DashPathEffect(new float[]{5f * density, 3.5f * density}, 0f));

            float half = strokeW * 0.5f;
            groupRect.set(left + half, top + half, right - half, bottom - half);
            c.drawRoundRect(groupRect, cornerRadius, cornerRadius, strokePaint);

            // 编辑态时在组头底部绘制一条轻细内部分割线
            if (headerChild != null && lastGroupPos > firstGroupPos) {
                float divY = headerChild.getBottom() + headerChild.getTranslationY();
                dividerPaint.setStrokeWidth(Math.max(1f, 0.8f * density));
                dividerPaint.setColor(palette.divider);
                c.drawLine(left + 12f * density, divY, right - 12f * density, divY, dividerPaint);
            }
        }
    }

    // =========================================================================
    // 拖拽回调（仅编辑模式可用，支持跨「不常用筛选条件组」边界拖入与拖出）
    // =========================================================================

    private final class DragCallback extends ItemTouchHelper.SimpleCallback {

        private boolean reorderedDuringDrag = false;

        DragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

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
            if (!host.isEditMode() || !(viewHolder instanceof FieldViewHolder)) {
                return 0;
            }
            int pos = viewHolder.getAdapterPosition();
            if (pos < 0 || pos >= rows.size()) {
                return 0;
            }
            PageRow row = rows.get(pos);
            if (row.section == Ao3FilterLayoutConfig.Section.HIDDEN) {
                return 0;
            }
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean canDropOver(@NonNull RecyclerView recyclerView,
                                   @NonNull RecyclerView.ViewHolder current,
                                   @NonNull RecyclerView.ViewHolder target) {
            int to = target.getAdapterPosition();
            if (to < 0 || to >= rows.size()) {
                return false;
            }
            PageRow targetRow = rows.get(to);
            if (targetRow.type == RowType.HIDDEN_HEADER) {
                return false;
            }
            if (targetRow.type == RowType.FIELD && targetRow.section == Ao3FilterLayoutConfig.Section.HIDDEN) {
                return false;
            }
            return true;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView,
                              @NonNull RecyclerView.ViewHolder viewHolder,
                              @NonNull RecyclerView.ViewHolder target) {
            if (!host.isEditMode()) {
                return false;
            }
            int from = viewHolder.getAdapterPosition();
            int to = target.getAdapterPosition();
            if (from < 0 || from >= rows.size() || to < 0 || to >= rows.size() || from == to) {
                return false;
            }
            PageRow targetRow = rows.get(to);
            if (targetRow.type == RowType.HIDDEN_HEADER
                    || (targetRow.type == RowType.FIELD && targetRow.section == Ao3FilterLayoutConfig.Section.HIDDEN)) {
                return false;
            }

            if (targetRow.type == RowType.UNCOMMON_EMPTY) {
                rows.remove(to);
                notifyItemRemoved(to);
                int headerIdx = findRowIndex(RowType.UNCOMMON_HEADER);
                if (headerIdx < 0) {
                    return false;
                }
                int targetPos = (from < headerIdx) ? headerIdx : Math.min(rows.size(), headerIdx + 1);
                PageRow moved = rows.remove(from);
                rows.add(targetPos, moved);
                notifyItemMoved(from, targetPos);
            } else {
                PageRow moved = rows.remove(from);
                rows.add(to, moved);
                notifyItemMoved(from, to);
            }

            reconcileSectionsAndEmptyPlaceholder();
            recyclerView.invalidateItemDecorations();
            reorderedDuringDrag = true;
            return true;
        }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder viewHolder, int actionState) {
            super.onSelectedChanged(viewHolder, actionState);
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder instanceof FieldViewHolder) {
                reorderedDuringDrag = false;
                host.dismissFloatingActions();
                host.onFieldDragStateChanged(true);
                ((FieldViewHolder) viewHolder).setDraggingVisual(true, host.resolvePalette());
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            host.onFieldDragStateChanged(false);
            if (viewHolder instanceof FieldViewHolder) {
                ((FieldViewHolder) viewHolder).setDraggingVisual(false, host.resolvePalette());
            }
            if (reorderedDuringDrag) {
                reorderedDuringDrag = false;
                commitCurrentRowOrder();
            }
            recyclerView.post(() -> {
                if (host.isEditMode()) {
                    rebuild();
                }
            });
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
        }
    }

    private int findRowIndex(@NonNull RowType type) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).type == type) {
                return i;
            }
        }
        return -1;
    }

    private void reconcileSectionsAndEmptyPlaceholder() {
        int headerIdx = findRowIndex(RowType.UNCOMMON_HEADER);
        if (headerIdx < 0) {
            return;
        }
        int hiddenHeaderIdx = findRowIndex(RowType.HIDDEN_HEADER);
        int endExclusive = hiddenHeaderIdx >= 0 ? hiddenHeaderIdx : rows.size();

        int uncommonCount = 0;
        int emptyIdx = -1;
        for (int i = 0; i < endExclusive; i++) {
            PageRow row = rows.get(i);
            if (row.type == RowType.UNCOMMON_EMPTY) {
                emptyIdx = i;
            } else if (row.type == RowType.FIELD) {
                Ao3FilterLayoutConfig.Section nextSection = (i < headerIdx)
                        ? Ao3FilterLayoutConfig.Section.NORMAL
                        : Ao3FilterLayoutConfig.Section.UNCOMMON;
                if (row.section != nextSection) {
                    row.section = nextSection;
                    updateBoundHolderSectionAppearance(i, nextSection);
                }
                if (nextSection == Ao3FilterLayoutConfig.Section.UNCOMMON) {
                    uncommonCount++;
                }
            }
        }

        if (uncommonCount == 0 && emptyIdx < 0) {
            int insertPos = headerIdx + 1;
            rows.add(insertPos, new PageRow(RowType.UNCOMMON_EMPTY, null, Ao3FilterLayoutConfig.Section.UNCOMMON));
            notifyItemInserted(insertPos);
        } else if (uncommonCount > 0 && emptyIdx >= 0) {
            rows.remove(emptyIdx);
            notifyItemRemoved(emptyIdx);
        }
    }

    private void updateBoundHolderSectionAppearance(int adapterPos, @NonNull Ao3FilterLayoutConfig.Section section) {
        if (attachedRecyclerView == null) {
            return;
        }
        RecyclerView.ViewHolder vh = attachedRecyclerView.findViewHolderForAdapterPosition(adapterPos);
        if (vh instanceof FieldViewHolder) {
            ((FieldViewHolder) vh).updateSectionDuringDrag(section, host.resolvePalette());
        }
    }

    private void commitCurrentRowOrder() {
        List<Ao3FilterFieldId> normalOrder = new ArrayList<>();
        List<Ao3FilterFieldId> uncommonOrder = new ArrayList<>();
        List<Ao3FilterFieldId> hiddenOrder = new ArrayList<>();
        for (PageRow row : rows) {
            if (row.type != RowType.FIELD || row.fieldId == null) {
                continue;
            }
            switch (row.section) {
                case UNCOMMON:
                    uncommonOrder.add(row.fieldId);
                    break;
                case HIDDEN:
                    hiddenOrder.add(row.fieldId);
                    break;
                case NORMAL:
                default:
                    normalOrder.add(row.fieldId);
                    break;
            }
        }
        host.onFieldOrderCommitted(this, excludePage, normalOrder, uncommonOrder, hiddenOrder);
    }

    // =========================================================================
    // 头部 / 空状态 ViewHolders
    // =========================================================================

    private View createUncommonHeaderView() {
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Math.round(8 * density));
        lp.setMarginEnd(Math.round(8 * density));
        box.setLayoutParams(lp);

        TextView tvTitle = new TextView(context);
        tvTitle.setId(android.R.id.text1);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tvTitle.setLayoutParams(titleLp);
        box.addView(tvTitle);

        TextView tvRight = new TextView(context);
        tvRight.setId(android.R.id.text2);
        tvRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        box.addView(tvRight);

        ImageView ivArrow = new ImageView(context);
        ivArrow.setId(android.R.id.icon);
        int arrowSize = Math.round(14 * density);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(arrowSize, arrowSize);
        arrowLp.setMarginStart(Math.round(4 * density));
        ivArrow.setLayoutParams(arrowLp);
        ivArrow.setImageResource(R.drawable.ic_chevron_right);
        box.addView(ivArrow);

        return box;
    }

    private View createUncommonEmptyView() {
        float density = context.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(context);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setPadding(Math.round(14 * density), Math.round(18 * density),
                Math.round(14 * density), Math.round(18 * density));
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Math.round(8 * density));
        lp.setMarginEnd(Math.round(8 * density));
        tv.setLayoutParams(lp);
        return tv;
    }

    private View createHiddenHeaderView() {
        float density = context.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(context);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, Math.round(2 * density), 0, 0);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(18 * density);
        lp.setMarginStart(Math.round(8 * density));
        lp.setMarginEnd(Math.round(8 * density));
        tv.setLayoutParams(lp);
        return tv;
    }

    private final class UncommonHeaderHolder extends RecyclerView.ViewHolder {
        private final LinearLayout container;
        private final TextView tvTitle;
        private final TextView tvRight;
        private final ImageView ivArrow;

        UncommonHeaderHolder(@NonNull View itemView) {
            super(itemView);
            container = (LinearLayout) itemView;
            tvTitle = itemView.findViewById(android.R.id.text1);
            tvRight = itemView.findViewById(android.R.id.text2);
            ivArrow = itemView.findViewById(android.R.id.icon);
        }

        void bind(@NonNull PageRow row,
                  boolean editMode,
                  @NonNull ThemePalette palette,
                  int position) {
            float density = context.getResources().getDisplayMetrics().density;
            RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) container.getLayoutParams();
            lp.setMarginStart(Math.round(8 * density));
            lp.setMarginEnd(Math.round(8 * density));
            container.setBackground(null);

            if (editMode) {
                lp.topMargin = position > 0 ? Math.round(14 * density) : 0;
                container.setLayoutParams(lp);
                container.setGravity(Gravity.CENTER_VERTICAL);
                container.setPadding(Math.round(14 * density), Math.round(12 * density),
                        Math.round(14 * density), Math.round(12 * density));
                container.setOnTouchListener(null);
                container.setOnClickListener(null);
                container.setClickable(false);
                container.setFocusable(false);
                container.setScaleX(1f);
                container.setScaleY(1f);
                container.setAlpha(1f);

                LinearLayout.LayoutParams titleLp = (LinearLayout.LayoutParams) tvTitle.getLayoutParams();
                titleLp.width = 0;
                titleLp.weight = 1f;
                tvTitle.setLayoutParams(titleLp);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                tvTitle.setTypeface(null, Typeface.BOLD);
                tvTitle.setText(R.string.ao3_filter_uncommon_group_title);
                tvTitle.setTextColor(palette.primaryText);

                tvRight.setVisibility(View.VISIBLE);
                tvRight.setText(R.string.ao3_filter_uncommon_group_edit_hint);
                tvRight.setTextColor(palette.textMuted);

                ivArrow.setVisibility(View.GONE);
            } else {
                lp.topMargin = position > 0 ? Math.round(8 * density) : 0;
                container.setLayoutParams(lp);
                container.setGravity(Gravity.CENTER);
                container.setPadding(Math.round(14 * density), Math.round(10 * density),
                        Math.round(14 * density), Math.round(10 * density));
                container.setScaleX(1f);
                container.setScaleY(1f);

                LinearLayout.LayoutParams titleLp = (LinearLayout.LayoutParams) tvTitle.getLayoutParams();
                titleLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                titleLp.weight = 0f;
                tvTitle.setLayoutParams(titleLp);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tvTitle.setTypeface(null, Typeface.NORMAL);
                tvTitle.setText(uncommonExpandedInNormal
                        ? context.getString(R.string.ao3_filter_uncommon_collapse)
                        : context.getString(R.string.ao3_filter_uncommon_expand, row.uncommonVisibleCount));
                tvTitle.setTextColor(palette.textSecondary);

                tvRight.setVisibility(View.GONE);

                ivArrow.setVisibility(View.VISIBLE);
                ivArrow.setColorFilter(palette.textSecondary);
                ivArrow.setRotation(uncommonExpandedInNormal ? 270f : 90f);

                TouchEffectHelper.attach(
                        container,
                        TouchEffectHelper.SCALE_BUTTON,
                        1.0f,
                        (v, isPressed) -> {
                            if (isPressed) {
                                GradientDrawable bg = new GradientDrawable();
                                bg.setColor(ColorUtils.setAlphaComponent(palette.primaryText, 12));
                                bg.setCornerRadius(8 * density);
                                v.setBackground(bg);
                            } else {
                                v.setBackground(null);
                            }
                        },
                        v -> {
                            host.clearFocusAndSuggest();
                            toggleUncommonExpandedInNormal();
                        }
                );
            }
        }
    }

    private final class SimpleTextHolder extends RecyclerView.ViewHolder {
        private final TextView tv;

        SimpleTextHolder(@NonNull View itemView) {
            super(itemView);
            tv = (TextView) itemView;
        }

        void bind(@NonNull RowType type, @NonNull ThemePalette palette) {
            tv.setBackground(null);
            if (type == RowType.UNCOMMON_EMPTY) {
                tv.setText(R.string.ao3_filter_uncommon_group_empty);
                tv.setTextColor(palette.textMuted);
            } else {
                tv.setText(R.string.ao3_filter_hidden_group_title);
                tv.setTextColor(palette.textMuted);
            }
        }
    }

    // =========================================================================
    // 筛选条件卡片 ViewHolder（每个 Ao3FilterFieldId 独立视图实例，不跨字段复用）
    // =========================================================================

    final class FieldViewHolder extends RecyclerView.ViewHolder {

        final Ao3FilterFieldId fieldId;
        final FilterFieldCardLayout cardRoot;
        private final TextView tvLabel;
        @Nullable private final TextView tvSubHint;

        @Nullable private LinearLayout gridContainer;

        // Text / Tag 输入与联想
        @Nullable private FrameLayout freeInputWrapper;
        @Nullable private View freeInputOverlay;
        @Nullable private EditText etSingleText;
        @Nullable private TagFlowLayout flowTagChips;
        @Nullable private RecyclerView rvSuggest;
        @Nullable private Ao3AutocompleteAdapter suggestAdapter;

        // 数值区间
        @Nullable private Ao3RangeInputView rangeNumeric;

        // 日期自定义面板
        @Nullable private LinearLayout layoutCustomDatePanel;
        @Nullable private Ao3RangeInputView rangeDate;
        @Nullable private LinearLayout gridDateUnitContainer;
        @Nullable private TextView tvDatePreview;

        // 语言自定义输入框
        @Nullable private EditText etCustomLangCode;

        private boolean isSyncingProgrammaticText = false;
        private boolean isEditModeBound = false;
        private boolean isDraggingVisual = false;
        private boolean isLastUncommonBound = false;
        @NonNull private Ao3FilterLayoutConfig.Section boundSection = Ao3FilterLayoutConfig.Section.NORMAL;
        @NonNull private Ao3FilterLayoutConfig.FieldConfig boundConfig;

        FieldViewHolder(@NonNull Ao3FilterFieldId fieldId) {
            super(new FilterFieldCardLayout(context));
            this.fieldId = fieldId;
            this.cardRoot = (FilterFieldCardLayout) itemView;
            this.boundConfig = Ao3FilterLayoutConfig.PageConfig.createDefault(excludePage).getFieldConfig(fieldId);

            RecyclerView.LayoutParams rootLp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardRoot.setLayoutParams(rootLp);

            float density = context.getResources().getDisplayMetrics().density;

            RelativeLayout headerRow = new RelativeLayout(context);
            headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            tvLabel = new TextView(context);
            tvLabel.setText(fieldId.getLabelRes());
            tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tvLabel.setTypeface(null, Typeface.BOLD);
            RelativeLayout.LayoutParams labelLp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.addRule(RelativeLayout.ALIGN_PARENT_START);
            labelLp.addRule(RelativeLayout.CENTER_VERTICAL);
            tvLabel.setLayoutParams(labelLp);
            headerRow.addView(tvLabel);

            Integer subHintRes = resolveSubHintRes(fieldId, excludePage);
            if (subHintRes != null) {
                tvSubHint = new TextView(context);
                tvSubHint.setText(subHintRes);
                tvSubHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                RelativeLayout.LayoutParams hintLp = new RelativeLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hintLp.addRule(RelativeLayout.ALIGN_PARENT_END);
                hintLp.addRule(RelativeLayout.CENTER_VERTICAL);
                tvSubHint.setLayoutParams(hintLp);
                headerRow.addView(tvSubHint);
            } else {
                tvSubHint = null;
            }
            cardRoot.addView(headerRow);

            buildBodyViews(density);
            bindEditGestureCallbacks();
        }

        private void buildBodyViews(float density) {
            int topGapPx = Math.round(6 * density);

            if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.FIXED_ENUM) {
                gridContainer = createGridContainer(topGapPx);
                cardRoot.addView(gridContainer);
                return;
            }

            gridContainer = createGridContainer(topGapPx);
            cardRoot.addView(gridContainer);

            switch (fieldId.getKind()) {
                case TEXT:
                    buildTextFreeInput(density, topGapPx);
                    break;
                case TAG_LIST:
                    buildTagListBody(density, topGapPx);
                    break;
                case NUMERIC_RANGE:
                    buildNumericFreeInput(topGapPx);
                    break;
                case DATE:
                    buildDateBody(density, topGapPx);
                    break;
                case LANGUAGE:
                    buildLanguageBody(density, topGapPx);
                    break;
                default:
                    break;
            }
        }

        private LinearLayout createGridContainer(int topMarginPx) {
            LinearLayout ll = new LinearLayout(context);
            ll.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = topMarginPx;
            ll.setLayoutParams(lp);
            return ll;
        }

        private void wrapWithFreeInputOverlay(@NonNull View innerView, int topMarginPx) {
            freeInputWrapper = new FrameLayout(context);
            LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wrapLp.topMargin = topMarginPx;
            freeInputWrapper.setLayoutParams(wrapLp);
            freeInputWrapper.addView(innerView);

            freeInputOverlay = new View(context);
            freeInputOverlay.setClickable(true);
            freeInputOverlay.setFocusable(false);
            TouchEffectHelper.attach(
                    freeInputOverlay,
                    TouchEffectHelper.SCALE_TILE,
                    1.0f,
                    (v, isPressed) -> {
                        if (!isEditModeBound || freeInputWrapper == null) return;
                        float targetScale = isPressed ? TouchEffectHelper.SCALE_TILE : 1.0f;
                        freeInputWrapper.animate()
                                .scaleX(targetScale)
                                .scaleY(targetScale)
                                .setDuration(isPressed ? 110L : 180L)
                                .setInterpolator(TouchEffectHelper.INTERPOLATOR)
                                .start();
                        applyFreeInputPressedHighlight(isPressed);
                    },
                    v -> {
                        if (isEditModeBound) {
                            host.dismissFloatingActions();
                            host.onFreeInputToggleClicked(excludePage, fieldId);
                        }
                    }
            );
            freeInputWrapper.addView(freeInputOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            cardRoot.addView(freeInputWrapper);
        }

        private void applyFreeInputPressedHighlight(boolean isPressed) {
            ThemePalette palette = host.resolvePalette();
            float density = context.getResources().getDisplayMetrics().density;
            boolean hideFree = boundConfig.isHideFreeInput();
            if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.TEXT
                    || fieldId.getKind() == Ao3FilterFieldId.FieldKind.TAG_LIST) {
                if (etSingleText != null) {
                    styleEditTextBox(etSingleText, palette, density, hideFree, isPressed);
                }
            } else if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.LANGUAGE) {
                if (etCustomLangCode != null) {
                    styleEditTextBox(etCustomLangCode, palette, density, hideFree, isPressed);
                }
            } else if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.NUMERIC_RANGE
                    || fieldId.getKind() == Ao3FilterFieldId.FieldKind.DATE) {
                if (freeInputWrapper != null) {
                    if (isPressed) {
                        GradientDrawable pressBg = new GradientDrawable();
                        pressBg.setCornerRadius(6 * density);
                        pressBg.setColor(ColorUtils.setAlphaComponent(palette.accentSecondary, 90));
                        pressBg.setStroke(Math.max(1, Math.round(1.5f * density)), palette.accent);
                        freeInputOverlay.setBackground(pressBg);
                    } else {
                        freeInputOverlay.setBackground(null);
                    }
                }
            }
        }

        private void buildTextFreeInput(float density, int topGapPx) {
            int boxHeightPx = Math.round(38 * density);
            etSingleText = new EditText(context);
            etSingleText.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, boxHeightPx));
            etSingleText.setMinHeight(boxHeightPx);
            etSingleText.setGravity(Gravity.CENTER_VERTICAL);
            etSingleText.setPadding(Math.round(10 * density), 0, Math.round(10 * density), 0);
            etSingleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            etSingleText.setSingleLine(true);
            etSingleText.setHint(resolveTextHintRes(fieldId, excludePage));
            etSingleText.setOnFocusChangeListener((v, hasFocus) -> {
                if (!isEditModeBound) {
                    styleEditTextBox(etSingleText, host.resolvePalette(),
                            context.getResources().getDisplayMetrics().density, false, hasFocus);
                }
            });
            etSingleText.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (!isSyncingProgrammaticText && !isEditModeBound) {
                        host.setTextValue(fieldId, excludePage, s.toString());
                        syncTextPresetHighlight();
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });
            wrapWithFreeInputOverlay(etSingleText, topGapPx);
        }

        private void buildTagListBody(float density, int topGapPx) {
            flowTagChips = new TagFlowLayout(context);
            LinearLayout.LayoutParams flowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flowLp.topMargin = Math.round(4 * density);
            flowTagChips.setLayoutParams(flowLp);
            flowTagChips.setVisibility(View.GONE);
            cardRoot.addView(flowTagChips);

            int boxHeightPx = Math.round(38 * density);
            etSingleText = new EditText(context);
            etSingleText.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, boxHeightPx));
            etSingleText.setMinHeight(boxHeightPx);
            etSingleText.setGravity(Gravity.CENTER_VERTICAL);
            etSingleText.setPadding(Math.round(10 * density), 0, Math.round(10 * density), 0);
            etSingleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            etSingleText.setSingleLine(true);
            etSingleText.setImeOptions(EditorInfo.IME_ACTION_DONE);
            wrapWithFreeInputOverlay(etSingleText, topGapPx);

            rvSuggest = new RecyclerView(context);
            LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rvLp.topMargin = Math.round(2 * density);
            rvSuggest.setLayoutParams(rvLp);
            rvSuggest.setLayoutManager(new LinearLayoutManager(context));
            rvSuggest.setNestedScrollingEnabled(false);
            rvSuggest.setVisibility(View.GONE);

            suggestAdapter = new Ao3AutocompleteAdapter(context);
            suggestAdapters.add(suggestAdapter);
            suggestRecyclers.add(rvSuggest);
            rvSuggest.setAdapter(suggestAdapter);
            cardRoot.addView(rvSuggest);

            Ao3AutocompleteEngine.Scope scope = resolveScope(fieldId);
            suggestAdapter.setClickListener(item -> {
                if (isEditModeBound) return;
                Ao3FilterCondition condition = item.getCondition();
                String val = condition.getTextValue();
                if (val != null && !val.trim().isEmpty()) {
                    host.getTagSet(fieldId, excludePage).add(val.trim());
                    renderTagChipsAndPresets(host.resolvePalette());
                }
                setTextSilently(etSingleText, "");
                rvSuggest.setVisibility(View.GONE);
                host.clearFocusAndSuggest();
            });

            etSingleText.setOnFocusChangeListener((v, hasFocus) -> {
                if (isEditModeBound) return;
                styleEditTextBox(etSingleText, host.resolvePalette(),
                        context.getResources().getDisplayMetrics().density, false, hasFocus);
                if (hasFocus) {
                    String q = etSingleText.getText() != null ? etSingleText.getText().toString() : "";
                    host.onSuggestQuery(q, scope, excludePage, rvSuggest, suggestAdapter);
                } else {
                    rvSuggest.setVisibility(View.GONE);
                }
            });

            etSingleText.setOnEditorActionListener((v, actionId, event) -> {
                if (isEditModeBound) return false;
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_GO
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    String val = etSingleText.getText() != null ? etSingleText.getText().toString().trim() : "";
                    if (!val.isEmpty()) {
                        host.getTagSet(fieldId, excludePage).add(val);
                        renderTagChipsAndPresets(host.resolvePalette());
                        setTextSilently(etSingleText, "");
                        rvSuggest.setVisibility(View.GONE);
                        return true;
                    }
                }
                return false;
            });

            etSingleText.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (!isSyncingProgrammaticText && !isEditModeBound && etSingleText.hasFocus()) {
                        host.onSuggestQuery(s.toString(), scope, excludePage, rvSuggest, suggestAdapter);
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        private void buildNumericFreeInput(int topGapPx) {
            rangeNumeric = new Ao3RangeInputView(context);
            rangeNumeric.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            rangeNumeric.setOnRangeChangeListener((min, max) -> {
                if (isEditModeBound || isSyncingProgrammaticText) return;
                String compiled = Ao3FilterRangeHelper.compileNumericRule(min, max);
                host.setNumericRule(fieldId, compiled);
                renderNumericPresetsGrid(host.resolvePalette());
            });
            wrapWithFreeInputOverlay(rangeNumeric, topGapPx);
        }

        private void buildDateBody(float density, int topGapPx) {
            layoutCustomDatePanel = new LinearLayout(context);
            layoutCustomDatePanel.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            layoutCustomDatePanel.setOrientation(LinearLayout.VERTICAL);

            rangeDate = new Ao3RangeInputView(context);
            layoutCustomDatePanel.addView(rangeDate, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            gridDateUnitContainer = new LinearLayout(context);
            gridDateUnitContainer.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams unitLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            unitLp.topMargin = topGapPx;
            layoutCustomDatePanel.addView(gridDateUnitContainer, unitLp);

            tvDatePreview = new TextView(context);
            tvDatePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tvDatePreview.setPadding(Math.round(2 * density), 0, Math.round(2 * density), 0);
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            previewLp.topMargin = topGapPx;
            layoutCustomDatePanel.addView(tvDatePreview, previewLp);

            rangeDate.setOnRangeChangeListener((min, max) -> {
                if (!isEditModeBound && !isSyncingProgrammaticText) {
                    if (boundConfig.getPresets().isEmpty()) {
                        Ao3FilterRangeHelper.NumericRange r = rangeDate.getNormalizedRange();
                        host.setDateRule(Ao3FilterRangeHelper.compileDateRule(
                                r.min, r.max, host.getSelectedDateUnit()));
                    }
                    updateDatePreviewText(host.resolvePalette());
                }
            });

            wrapWithFreeInputOverlay(layoutCustomDatePanel, topGapPx);
        }

        private void buildLanguageBody(float density, int topGapPx) {
            int boxHeightPx = Math.round(38 * density);
            etCustomLangCode = new EditText(context);
            etCustomLangCode.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, boxHeightPx));
            etCustomLangCode.setMinHeight(boxHeightPx);
            etCustomLangCode.setGravity(Gravity.CENTER_VERTICAL);
            etCustomLangCode.setPadding(Math.round(10 * density), 0, Math.round(10 * density), 0);
            etCustomLangCode.setHint(R.string.ao3_filter_hint_lang_custom);
            etCustomLangCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            etCustomLangCode.setSingleLine(true);
            etCustomLangCode.setOnFocusChangeListener((v, hasFocus) -> {
                if (!isEditModeBound) {
                    styleEditTextBox(etCustomLangCode, host.resolvePalette(),
                            context.getResources().getDisplayMetrics().density, false, hasFocus);
                }
            });
            etCustomLangCode.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (!isSyncingProgrammaticText && !isEditModeBound) {
                        String code = s.toString();
                        host.setCustomLanguageCode(excludePage, code);
                        if (boundConfig.getPresets().isEmpty()) {
                            host.setLanguageMode(excludePage,
                                    code.trim().isEmpty()
                                            ? Ao3FilterParams.LanguageFilterMode.ALL
                                            : Ao3FilterParams.LanguageFilterMode.CUSTOM);
                        }
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            wrapWithFreeInputOverlay(etCustomLangCode, topGapPx);
        }

        private void bindEditGestureCallbacks() {
            cardRoot.setOnEditGestureListener(new FilterFieldCardLayout.OnEditGestureListener() {
                @Override
                public void onLongPressMenuRequested(@NonNull FilterFieldCardLayout card) {
                    host.onFieldLongPressMenu(Ao3FilterPageAdapter.this, FieldViewHolder.this, boundConfig);
                }

                @Override
                public void onDragRequested(@NonNull FilterFieldCardLayout card) {
                    if (boundSection == Ao3FilterLayoutConfig.Section.HIDDEN) {
                        return;
                    }
                    host.dismissFloatingActions();
                    host.onFieldDragStart(Ao3FilterPageAdapter.this, FieldViewHolder.this);
                    if (itemTouchHelper != null) {
                        itemTouchHelper.startDrag(FieldViewHolder.this);
                    }
                }
            });
        }

        void setDraggingVisual(boolean dragging, @NonNull ThemePalette palette) {
            isDraggingVisual = dragging;
            float density = context.getResources().getDisplayMetrics().density;
            cardRoot.setTranslationZ(dragging ? 6f * density : 0f);
            applyCardChrome(palette);
        }

        void updateSectionDuringDrag(@NonNull Ao3FilterLayoutConfig.Section section, @NonNull ThemePalette palette) {
            this.boundSection = section;
            applyCardChrome(palette);
            if (attachedRecyclerView != null) {
                attachedRecyclerView.invalidateItemDecorations();
            }
        }

        void refreshCardChrome(@NonNull ThemePalette palette) {
            applyCardChrome(palette);
        }

        void flushPendingTagIfVisible() {
            if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.TAG_LIST
                    && etSingleText != null
                    && !boundConfig.isHideFreeInput()) {
                String left = etSingleText.getText() != null ? etSingleText.getText().toString().trim() : "";
                if (!left.isEmpty()) {
                    host.getTagSet(fieldId, excludePage).add(left);
                    setTextSilently(etSingleText, "");
                }
            }
        }

        void flushCustomDateToHostIfOpen() {
            if (fieldId == Ao3FilterFieldId.DATE
                    && rangeDate != null
                    && !boundConfig.isHideFreeInput()
                    && (boundConfig.getPresets().isEmpty() || host.isCustomDateExpanded())) {
                Ao3FilterRangeHelper.NumericRange r = rangeDate.getNormalizedRange();
                host.setDateRule(Ao3FilterRangeHelper.compileDateRule(
                        r.min, r.max, host.getSelectedDateUnit()));
            }
        }

        void bind(@NonNull Ao3FilterLayoutConfig.FieldConfig fieldConfig,
                  @NonNull Ao3FilterLayoutConfig.Section section,
                  boolean editMode,
                  @NonNull ThemePalette palette,
                  int position,
                  boolean isLastUncommon) {
            this.boundConfig = fieldConfig;
            this.boundSection = section;
            this.isEditModeBound = editMode;
            this.isLastUncommonBound = isLastUncommon;

            applyContainerInsets(palette);

            float density = context.getResources().getDisplayMetrics().density;
            RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) cardRoot.getLayoutParams();
            lp.topMargin = position > 0 ? Math.round(2 * density) : 0;
            cardRoot.setLayoutParams(lp);
            cardRoot.setEditMode(editMode);

            tvLabel.setTextColor(palette.textSecondary);
            if (tvSubHint != null) {
                boolean showHint = !(fieldId == Ao3FilterFieldId.LANGUAGE
                        && (fieldConfig.isHideFreeInput() || fieldConfig.getPresets().isEmpty()));
                tvSubHint.setVisibility(showHint ? View.VISIBLE : View.GONE);
                tvSubHint.setTextColor(palette.textMuted);
            }

            applyCardChrome(palette);
            bindFieldContent(fieldConfig, editMode, palette, density);
        }

        private void applyContainerInsets(@NonNull ThemePalette palette) {
            float density = context.getResources().getDisplayMetrics().density;
            boolean editUncommon = isEditModeBound && boundSection == Ao3FilterLayoutConfig.Section.UNCOMMON;
            int padH = editUncommon ? Math.round(20 * density) : Math.round(8 * density);
            int padTop = Math.round(6 * density);
            int padBottom = (editUncommon && isLastUncommonBound)
                    ? Math.round(14 * density)
                    : Math.round(6 * density);
            cardRoot.setPadding(padH, padTop, padH, padBottom);
        }

        private void applyCardChrome(@NonNull ThemePalette palette) {
            boolean highlighted = isEditModeBound && (isDraggingVisual || floatingHighlightFieldId == fieldId);
            if (highlighted) {
                float density = context.getResources().getDisplayMetrics().density;
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(8 * density);
                bg.setColor(palette.accentSecondary);
                bg.setStroke(Math.max(1, Math.round(1.5f * density)), palette.accent);
                boolean editUncommon = boundSection == Ao3FilterLayoutConfig.Section.UNCOMMON;
                if (editUncommon && isLastUncommonBound && !isDraggingVisual) {
                    cardRoot.setBackground(new InsetDrawable(bg, 0, 0, 0, Math.round(8 * density)));
                } else {
                    cardRoot.setBackground(bg);
                }
            } else {
                cardRoot.setBackground(null);
            }
            if (!isEditModeBound) {
                cardRoot.setAlpha(1.0f);
                return;
            }
            boolean isHidden = (boundSection == Ao3FilterLayoutConfig.Section.HIDDEN);
            cardRoot.setAlpha(isDraggingVisual ? 0.96f : (isHidden ? 0.42f : 1.0f));
        }

        private void bindFieldContent(@NonNull Ao3FilterLayoutConfig.FieldConfig fieldConfig,
                                      boolean editMode,
                                      @NonNull ThemePalette palette,
                                      float density) {
            if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.FIXED_ENUM) {
                renderFixedEnumGrid(editMode, palette, density);
                return;
            }

            boolean hideFree = fieldConfig.isHideFreeInput();
            switch (fieldId.getKind()) {
                case TEXT:
                    renderTextField(editMode, hideFree, palette, density);
                    break;
                case TAG_LIST:
                    renderTagListField(editMode, hideFree, palette, density);
                    break;
                case NUMERIC_RANGE:
                    renderNumericField(editMode, hideFree, palette, density);
                    break;
                case DATE:
                    renderDateField(editMode, hideFree, palette, density);
                    break;
                case LANGUAGE:
                    renderLanguageField(editMode, hideFree, palette, density);
                    break;
                default:
                    break;
            }
        }

        private void configureFreeInputVisibilityAndEditOverlay(boolean editMode,
                                                                boolean hideFree) {
            if (freeInputWrapper == null || freeInputOverlay == null) {
                return;
            }
            freeInputWrapper.setScaleX(1f);
            freeInputWrapper.setScaleY(1f);
            freeInputOverlay.setBackground(null);
            if (editMode) {
                freeInputWrapper.setVisibility(View.VISIBLE);
                freeInputWrapper.setAlpha(hideFree ? 0.38f : 1.0f);
                freeInputOverlay.setVisibility(View.VISIBLE);
                freeInputOverlay.setEnabled(true);
                freeInputOverlay.setClickable(true);
            } else {
                freeInputWrapper.setAlpha(1.0f);
                freeInputOverlay.setVisibility(View.GONE);
                freeInputOverlay.setEnabled(false);
                freeInputOverlay.setClickable(false);
            }
        }

        private void setEditTextInteractive(@Nullable EditText et, boolean interactive) {
            if (et == null) return;
            et.setFocusable(interactive);
            et.setFocusableInTouchMode(interactive);
            et.setClickable(interactive);
            et.setLongClickable(interactive);
            et.setCursorVisible(interactive);
            if (!interactive && et.hasFocus()) {
                et.clearFocus();
            }
        }

        // ==================== 1. TEXT 字段渲染 ====================

        private void renderTextField(boolean editMode,
                                     boolean hideFree,
                                     @NonNull ThemePalette palette,
                                     float density) {
            renderTextPresetsGrid(palette);

            configureFreeInputVisibilityAndEditOverlay(editMode, hideFree);
            if (etSingleText != null && freeInputWrapper != null) {
                setEditTextInteractive(etSingleText, !editMode);
                etSingleText.setHint(resolveTextHintRes(fieldId, excludePage));
                if (editMode) {
                    freeInputWrapper.setVisibility(View.VISIBLE);
                    setTextSilently(etSingleText, "");
                    styleEditTextBox(etSingleText, palette, density, hideFree, false);
                } else {
                    freeInputWrapper.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    setTextSilently(etSingleText, host.getTextValue(fieldId, excludePage));
                    styleEditTextBox(etSingleText, palette, density, false, etSingleText.hasFocus());
                }
            }
        }

        private void renderTextPresetsGrid(@NonNull ThemePalette palette) {
            if (gridContainer == null) return;
            float density = context.getResources().getDisplayMetrics().density;
            List<Ao3FilterLayoutConfig.PresetOption> presets = boundConfig.getPresets();
            if (!isEditModeBound && presets.isEmpty()) {
                gridContainer.setVisibility(View.GONE);
                return;
            }
            gridContainer.setVisibility(View.VISIBLE);
            String current = isEditModeBound ? "" : host.getTextValue(fieldId, excludePage).trim();
            List<GridItem<Object>> items = new ArrayList<>();
            for (Ao3FilterLayoutConfig.PresetOption opt : presets) {
                boolean selected = !isEditModeBound && opt.getPrimaryValue().equals(current);
                items.add(new GridItem<>(opt, opt.resolveDisplayText(context, fieldId), selected, false, false));
            }
            if (isEditModeBound) {
                items.add(new GridItem<>(ADD_PRESET_SENTINEL, context.getString(R.string.ao3_filter_preset_add), false, true, false));
            }
            populateGridInternal(gridContainer, items, 3, palette, density, excludePage, true, item -> {
                if (isEditModeBound) {
                    handleEditModePresetTap(item.key);
                } else if (item.key instanceof Ao3FilterLayoutConfig.PresetOption) {
                    host.clearFocusAndSuggest();
                    Ao3FilterLayoutConfig.PresetOption opt = (Ao3FilterLayoutConfig.PresetOption) item.key;
                    String target = opt.getPrimaryValue();
                    String next = target.equals(host.getTextValue(fieldId, excludePage).trim()) ? "" : target;
                    host.setTextValue(fieldId, excludePage, next);
                    if (etSingleText != null) {
                        setTextSilently(etSingleText, next);
                    }
                    renderTextPresetsGrid(host.resolvePalette());
                }
            });
        }

        private void syncTextPresetHighlight() {
            if (!isEditModeBound) {
                renderTextPresetsGrid(host.resolvePalette());
            }
        }

        // ==================== 2. TAG_LIST 字段渲染 ====================

        private void renderTagListField(boolean editMode,
                                        boolean hideFree,
                                        @NonNull ThemePalette palette,
                                        float density) {
            renderTagChipsAndPresets(palette);

            configureFreeInputVisibilityAndEditOverlay(editMode, hideFree);
            if (etSingleText != null && freeInputWrapper != null) {
                setEditTextInteractive(etSingleText, !editMode);
                etSingleText.setHint("");
                if (editMode) {
                    freeInputWrapper.setVisibility(View.VISIBLE);
                    setTextSilently(etSingleText, "");
                    styleEditTextBox(etSingleText, palette, density, hideFree, false);
                } else {
                    freeInputWrapper.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    styleEditTextBox(etSingleText, palette, density, false, etSingleText.hasFocus());
                }
            }
            if (rvSuggest != null) {
                if (editMode || hideFree) {
                    rvSuggest.setVisibility(View.GONE);
                }
                if (suggestAdapter != null) {
                    suggestAdapter.applyTheme(palette);
                }
            }
        }

        private void renderTagChipsAndPresets(@NonNull ThemePalette palette) {
            if (flowTagChips != null) {
                if (isEditModeBound) {
                    flowTagChips.removeAllViews();
                    flowTagChips.setVisibility(View.GONE);
                } else {
                    Set<String> tags = host.getTagSet(fieldId, excludePage);
                    flowTagChips.removeAllViews();
                    if (tags.isEmpty()) {
                        flowTagChips.setVisibility(View.GONE);
                    } else {
                        flowTagChips.setVisibility(View.VISIBLE);
                        for (String tag : new ArrayList<>(tags)) {
                            Ao3RemovablePillView chip = new Ao3RemovablePillView(context);
                            chip.configure(tag, palette, true, excludePage);
                            TouchEffectHelper.attach(chip, TouchEffectHelper.SCALE_TILE, v -> {
                                host.clearFocusAndSuggest();
                                tags.remove(tag);
                                renderTagChipsAndPresets(host.resolvePalette());
                            });
                            flowTagChips.addView(chip);
                        }
                    }
                }
            }

            if (gridContainer == null) return;
            float density = context.getResources().getDisplayMetrics().density;
            List<Ao3FilterLayoutConfig.PresetOption> presets = boundConfig.getPresets();
            if (!isEditModeBound && presets.isEmpty()) {
                gridContainer.setVisibility(View.GONE);
                return;
            }
            gridContainer.setVisibility(View.VISIBLE);
            Set<String> activeTags = host.getTagSet(fieldId, excludePage);
            List<GridItem<Object>> items = new ArrayList<>();
            for (Ao3FilterLayoutConfig.PresetOption opt : presets) {
                boolean selected = !isEditModeBound
                        && !opt.getValues().isEmpty()
                        && activeTags.containsAll(opt.getValues());
                items.add(new GridItem<>(opt, opt.resolveDisplayText(context, fieldId), selected, false, false));
            }
            if (isEditModeBound) {
                items.add(new GridItem<>(ADD_PRESET_SENTINEL, context.getString(R.string.ao3_filter_preset_add), false, true, false));
            }
            populateGridInternal(gridContainer, items, 3, palette, density, excludePage, true, item -> {
                if (isEditModeBound) {
                    handleEditModePresetTap(item.key);
                } else if (item.key instanceof Ao3FilterLayoutConfig.PresetOption) {
                    host.clearFocusAndSuggest();
                    Ao3FilterLayoutConfig.PresetOption opt = (Ao3FilterLayoutConfig.PresetOption) item.key;
                    List<String> presetTags = opt.getValues();
                    Set<String> tags = host.getTagSet(fieldId, excludePage);
                    if (!presetTags.isEmpty() && tags.containsAll(presetTags)) {
                        tags.removeAll(presetTags);
                    } else {
                        tags.addAll(presetTags);
                    }
                    renderTagChipsAndPresets(host.resolvePalette());
                }
            });
        }

        // ==================== 3. NUMERIC_RANGE 字段渲染 ====================

        private void renderNumericField(boolean editMode,
                                        boolean hideFree,
                                        @NonNull ThemePalette palette,
                                        float density) {
            renderNumericPresetsGrid(palette);

            configureFreeInputVisibilityAndEditOverlay(editMode, hideFree);
            if (rangeNumeric != null && freeInputWrapper != null) {
                rangeNumeric.applyTheme(palette);
                if (editMode) {
                    freeInputWrapper.setVisibility(View.VISIBLE);
                    setRangeInputEnabled(rangeNumeric, false);
                    isSyncingProgrammaticText = true;
                    try {
                        rangeNumeric.setRange(0L, null);
                    } finally {
                        isSyncingProgrammaticText = false;
                    }
                } else {
                    freeInputWrapper.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    setRangeInputEnabled(rangeNumeric, true);
                    Ao3FilterRangeHelper.NumericRange parsed = Ao3FilterRangeHelper.parseNumericRule(
                            host.getNumericRule(fieldId));
                    isSyncingProgrammaticText = true;
                    try {
                        rangeNumeric.setRange(parsed.min, parsed.max);
                    } finally {
                        isSyncingProgrammaticText = false;
                    }
                }
            }
        }

        private void renderNumericPresetsGrid(@NonNull ThemePalette palette) {
            if (gridContainer == null) return;
            float density = context.getResources().getDisplayMetrics().density;
            List<Ao3FilterLayoutConfig.PresetOption> presets = boundConfig.getPresets();
            if (!isEditModeBound && presets.isEmpty()) {
                gridContainer.setVisibility(View.GONE);
                return;
            }
            gridContainer.setVisibility(View.VISIBLE);
            String currentRule = isEditModeBound ? "" : Ao3FilterRangeHelper.normalizeNumericRule(host.getNumericRule(fieldId));
            List<GridItem<Object>> items = new ArrayList<>();
            for (Ao3FilterLayoutConfig.PresetOption opt : presets) {
                String normalizedPreset = Ao3FilterRangeHelper.normalizeNumericRule(opt.getPrimaryValue());
                boolean selected = !isEditModeBound && !normalizedPreset.isEmpty() && normalizedPreset.equals(currentRule);
                items.add(new GridItem<>(opt, opt.resolveDisplayText(context, fieldId), selected, false, false));
            }
            if (isEditModeBound) {
                items.add(new GridItem<>(ADD_PRESET_SENTINEL, context.getString(R.string.ao3_filter_preset_add), false, true, false));
            }
            populateGridInternal(gridContainer, items, 3, palette, density, false, true, item -> {
                if (isEditModeBound) {
                    handleEditModePresetTap(item.key);
                } else if (item.key instanceof Ao3FilterLayoutConfig.PresetOption) {
                    host.clearFocusAndSuggest();
                    Ao3FilterLayoutConfig.PresetOption opt = (Ao3FilterLayoutConfig.PresetOption) item.key;
                    String normalizedOpt = Ao3FilterRangeHelper.normalizeNumericRule(opt.getPrimaryValue());
                    String current = Ao3FilterRangeHelper.normalizeNumericRule(host.getNumericRule(fieldId));
                    if (normalizedOpt.equals(current)) {
                        host.setNumericRule(fieldId, "");
                        if (rangeNumeric != null) {
                            isSyncingProgrammaticText = true;
                            try {
                                rangeNumeric.setRange(0L, null);
                            } finally {
                                isSyncingProgrammaticText = false;
                            }
                        }
                    } else {
                        host.setNumericRule(fieldId, normalizedOpt);
                        if (rangeNumeric != null) {
                            Ao3FilterRangeHelper.NumericRange parsed = Ao3FilterRangeHelper.parseNumericRule(normalizedOpt);
                            isSyncingProgrammaticText = true;
                            try {
                                rangeNumeric.setRange(parsed.min, parsed.max);
                            } finally {
                                isSyncingProgrammaticText = false;
                            }
                        }
                    }
                    renderNumericPresetsGrid(host.resolvePalette());
                }
            });
        }

        // ==================== 4. DATE 字段渲染 ====================

        private void renderDateField(boolean editMode,
                                     boolean hideFree,
                                     @NonNull ThemePalette palette,
                                     float density) {
            boolean hasPresets = !boundConfig.getPresets().isEmpty();
            renderDatePresetsGrid(palette, hasPresets);

            configureFreeInputVisibilityAndEditOverlay(editMode, hideFree);
            if (freeInputWrapper == null || layoutCustomDatePanel == null || rangeDate == null) {
                return;
            }
            rangeDate.applyTheme(palette);

            if (!hasPresets) {
                // 无预设选项时：常态显示自由输入框（不显示「自定义」按钮），编辑模式样式一致且点击切换显隐
                if (editMode) {
                    freeInputWrapper.setVisibility(View.VISIBLE);
                    layoutCustomDatePanel.setVisibility(View.VISIBLE);
                    setRangeInputEnabled(rangeDate, false);
                    isSyncingProgrammaticText = true;
                    try {
                        rangeDate.setRange(0L, null);
                    } finally {
                        isSyncingProgrammaticText = false;
                    }
                    renderDateUnitGrid(palette, density, true);
                    if (tvDatePreview != null) {
                        tvDatePreview.setVisibility(View.VISIBLE);
                        tvDatePreview.setText(Ao3FilterRangeHelper.buildDatePreviewText(
                                context, 0L, null, host.getSelectedDateUnit()));
                        tvDatePreview.setTextColor(palette.textSecondary);
                    }
                } else {
                    setRangeInputEnabled(rangeDate, true);
                    freeInputWrapper.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    layoutCustomDatePanel.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    if (!hideFree) {
                        Ao3FilterRangeHelper.DateRange parsed = Ao3FilterRangeHelper.parseDateRule(host.getDateRule());
                        if (!host.getDateRule().isEmpty()) {
                            host.setSelectedDateUnit(parsed.unit);
                        }
                        isSyncingProgrammaticText = true;
                        try {
                            rangeDate.setRange(parsed.min, parsed.max);
                        } finally {
                            isSyncingProgrammaticText = false;
                        }
                        renderDateUnitGrid(palette, density, false);
                        updateDatePreviewText(palette, true);
                    }
                }
                return;
            }

            // 有预设选项时：编辑模式仅显示网格（含「自定义」与「+ 新增」），不强制展开自由面板
            if (editMode) {
                freeInputWrapper.setVisibility(View.GONE);
                layoutCustomDatePanel.setVisibility(View.GONE);
                return;
            }

            setRangeInputEnabled(rangeDate, true);
            boolean showCustom = !hideFree && host.isCustomDateExpanded();
            freeInputWrapper.setVisibility(showCustom ? View.VISIBLE : View.GONE);
            layoutCustomDatePanel.setVisibility(showCustom ? View.VISIBLE : View.GONE);
            if (showCustom) {
                Ao3FilterRangeHelper.DateRange parsed = Ao3FilterRangeHelper.parseDateRule(host.getDateRule());
                isSyncingProgrammaticText = true;
                try {
                    rangeDate.setRange(parsed.min, parsed.max);
                } finally {
                    isSyncingProgrammaticText = false;
                }
                renderDateUnitGrid(palette, density, false);
                updateDatePreviewText(palette, false);
            }
        }

        private void renderDatePresetsGrid(@NonNull ThemePalette palette, boolean hasPresets) {
            if (gridContainer == null) return;
            float density = context.getResources().getDisplayMetrics().density;
            List<Ao3FilterLayoutConfig.PresetOption> presets = boundConfig.getPresets();
            boolean hideFree = boundConfig.isHideFreeInput();

            if (!isEditModeBound && !hasPresets) {
                gridContainer.setVisibility(View.GONE);
                return;
            }
            gridContainer.setVisibility(View.VISIBLE);

            String currentRule = Ao3FilterRangeHelper.normalizeDateRule(host.getDateRule());
            boolean customExpanded = host.isCustomDateExpanded();
            List<GridItem<Object>> items = new ArrayList<>();
            for (Ao3FilterLayoutConfig.PresetOption opt : presets) {
                String optRule = Ao3FilterRangeHelper.normalizeDateRule(opt.getPrimaryValue());
                boolean selected = !isEditModeBound
                        && !customExpanded
                        && !optRule.isEmpty()
                        && optRule.equalsIgnoreCase(currentRule);
                items.add(new GridItem<>(opt, opt.resolveDisplayText(context, fieldId), selected, false, false));
            }
            if (hasPresets && (isEditModeBound || !hideFree)) {
                boolean customDimmed = isEditModeBound && hideFree;
                items.add(new GridItem<>(FREE_INPUT_TOGGLE_SENTINEL,
                        context.getString(R.string.ao3_filter_custom),
                        !isEditModeBound && customExpanded,
                        false,
                        customDimmed));
            }
            if (isEditModeBound) {
                items.add(new GridItem<>(ADD_PRESET_SENTINEL, context.getString(R.string.ao3_filter_preset_add), false, true, false));
            }

            populateGridInternal(gridContainer, items, 3, palette, density, false, true, item -> {
                if (isEditModeBound) {
                    handleEditModePresetTap(item.key);
                } else if (FREE_INPUT_TOGGLE_SENTINEL.equals(item.key)) {
                    host.clearFocusAndSuggest();
                    boolean nextExpanded = !host.isCustomDateExpanded();
                    host.setCustomDateExpanded(nextExpanded);
                    if (!nextExpanded) {
                        host.setDateRule("");
                    } else if (!host.getDateRule().isEmpty()) {
                        Ao3FilterRangeHelper.DateRange parsed = Ao3FilterRangeHelper.parseDateRule(host.getDateRule());
                        host.setSelectedDateUnit(parsed.unit);
                    } else {
                        host.setSelectedDateUnit(Ao3FilterRangeHelper.DateUnit.DAYS);
                    }
                    ThemePalette p = host.resolvePalette();
                    renderDateField(false, boundConfig.isHideFreeInput(), p,
                            context.getResources().getDisplayMetrics().density);
                } else if (item.key instanceof Ao3FilterLayoutConfig.PresetOption) {
                    host.clearFocusAndSuggest();
                    Ao3FilterLayoutConfig.PresetOption opt = (Ao3FilterLayoutConfig.PresetOption) item.key;
                    String optRule = Ao3FilterRangeHelper.normalizeDateRule(opt.getPrimaryValue());
                    String current = Ao3FilterRangeHelper.normalizeDateRule(host.getDateRule());
                    boolean wasCustom = host.isCustomDateExpanded();
                    host.setCustomDateExpanded(false);
                    if (!wasCustom && optRule.equalsIgnoreCase(current)) {
                        host.setDateRule("");
                    } else {
                        host.setDateRule(optRule);
                    }
                    ThemePalette p = host.resolvePalette();
                    renderDateField(false, boundConfig.isHideFreeInput(), p,
                            context.getResources().getDisplayMetrics().density);
                }
            });
        }

        private void renderDateUnitGrid(@NonNull ThemePalette palette, float density, boolean editMode) {
            if (gridDateUnitContainer == null) return;
            Ao3FilterRangeHelper.DateUnit activeUnit = host.getSelectedDateUnit();
            List<GridItem<Ao3FilterRangeHelper.DateUnit>> unitItems = new ArrayList<>();
            for (Ao3FilterRangeHelper.DateUnit unit : Ao3FilterRangeHelper.DateUnit.values()) {
                unitItems.add(new GridItem<>(unit, context.getString(unit.getButtonLabelRes()), !editMode && activeUnit == unit, false, false));
            }
            populateGridInternal(gridDateUnitContainer, unitItems, 4, palette, density, false, !editMode, item -> {
                if (editMode) return;
                if (host.getSelectedDateUnit() != item.key) {
                    host.setSelectedDateUnit(item.key);
                    boolean alwaysOpen = boundConfig.getPresets().isEmpty();
                    if (alwaysOpen && rangeDate != null) {
                        Ao3FilterRangeHelper.NumericRange r = rangeDate.getNormalizedRange();
                        host.setDateRule(Ao3FilterRangeHelper.compileDateRule(r.min, r.max, item.key));
                    }
                    ThemePalette p = host.resolvePalette();
                    renderDateUnitGrid(p, context.getResources().getDisplayMetrics().density, false);
                    updateDatePreviewText(p, alwaysOpen);
                }
            });
        }

        private void updateDatePreviewText(@NonNull ThemePalette palette) {
            updateDatePreviewText(palette, boundConfig.getPresets().isEmpty());
        }

        private void updateDatePreviewText(@NonNull ThemePalette palette, boolean alwaysOpen) {
            if (tvDatePreview == null || rangeDate == null) return;
            if (!alwaysOpen && !host.isCustomDateExpanded()) {
                tvDatePreview.setVisibility(View.GONE);
                tvDatePreview.setText("");
                return;
            }
            long min = rangeDate.getRawMinValue();
            Long max = rangeDate.getRawMaxValue();
            String preview = Ao3FilterRangeHelper.buildDatePreviewText(context, min, max, host.getSelectedDateUnit());
            if (preview.isEmpty()) {
                tvDatePreview.setVisibility(View.GONE);
                tvDatePreview.setText("");
            } else {
                tvDatePreview.setVisibility(View.VISIBLE);
                tvDatePreview.setText(preview);
                tvDatePreview.setTextColor(palette.textSecondary);
            }
        }

        // ==================== 5. LANGUAGE 字段渲染 ====================

        private void renderLanguageField(boolean editMode,
                                         boolean hideFree,
                                         @NonNull ThemePalette palette,
                                         float density) {
            boolean hasPresets = !boundConfig.getPresets().isEmpty();
            renderLanguagePresetsGrid(palette, hasPresets);

            configureFreeInputVisibilityAndEditOverlay(editMode, hideFree);
            if (freeInputWrapper == null || etCustomLangCode == null) {
                return;
            }

            etCustomLangCode.setHint(R.string.ao3_filter_hint_lang_custom);
            if (!hasPresets) {
                // 无预设选项时：常态显示自由输入框（不显示「自定义代码」按钮），外观与 Any Field 一致
                if (editMode) {
                    freeInputWrapper.setVisibility(View.VISIBLE);
                    setEditTextInteractive(etCustomLangCode, false);
                    setTextSilently(etCustomLangCode, "");
                    styleEditTextBox(etCustomLangCode, palette, density, hideFree, false);
                } else {
                    freeInputWrapper.setVisibility(hideFree ? View.GONE : View.VISIBLE);
                    setEditTextInteractive(etCustomLangCode, true);
                    setTextSilently(etCustomLangCode, resolveCurrentLanguageDisplayCode());
                    styleEditTextBox(etCustomLangCode, palette, density, false, etCustomLangCode.hasFocus());
                }
                return;
            }

            // 有预设选项时
            if (editMode) {
                freeInputWrapper.setVisibility(View.GONE);
                return;
            }

            boolean showCustomBox = !hideFree && host.isCustomLanguageBoxOpen(excludePage);
            freeInputWrapper.setVisibility(showCustomBox ? View.VISIBLE : View.GONE);
            setEditTextInteractive(etCustomLangCode, true);
            setTextSilently(etCustomLangCode, host.getCustomLanguageCode(excludePage));
            styleEditTextBox(etCustomLangCode, palette, density, false, etCustomLangCode.hasFocus());
        }

        @NonNull
        private String resolveCurrentLanguageDisplayCode() {
            Ao3FilterParams.LanguageFilterMode mode = host.getLanguageMode(excludePage);
            if (mode == Ao3FilterParams.LanguageFilterMode.CUSTOM) {
                return host.getCustomLanguageCode(excludePage);
            }
            return mode.getCode() != null ? mode.getCode() : "";
        }

        private void renderLanguagePresetsGrid(@NonNull ThemePalette palette, boolean hasPresets) {
            if (gridContainer == null) return;
            float density = context.getResources().getDisplayMetrics().density;
            List<Ao3FilterLayoutConfig.PresetOption> presets = boundConfig.getPresets();
            boolean hideFree = boundConfig.isHideFreeInput();
            if (!isEditModeBound && !hasPresets) {
                gridContainer.setVisibility(View.GONE);
                return;
            }
            gridContainer.setVisibility(View.VISIBLE);

            Ao3FilterParams.LanguageFilterMode activeMode = host.getLanguageMode(excludePage);
            String activeCustom = host.getCustomLanguageCode(excludePage).trim();
            boolean customBoxOpen = host.isCustomLanguageBoxOpen(excludePage);

            List<GridItem<Object>> items = new ArrayList<>();
            for (Ao3FilterLayoutConfig.PresetOption opt : presets) {
                String code = opt.getPrimaryValue().trim();
                boolean selected = !isEditModeBound
                        && !customBoxOpen
                        && isLanguageCodeMatched(activeMode, activeCustom, code);
                items.add(new GridItem<>(opt, opt.resolveDisplayText(context, fieldId), selected, false, false));
            }
            if (hasPresets && (isEditModeBound || !hideFree)) {
                boolean customDimmed = isEditModeBound && hideFree;
                items.add(new GridItem<>(FREE_INPUT_TOGGLE_SENTINEL,
                        context.getString(R.string.ao3_filter_custom_code),
                        !isEditModeBound && customBoxOpen,
                        false,
                        customDimmed));
            }
            if (isEditModeBound) {
                items.add(new GridItem<>(ADD_PRESET_SENTINEL, context.getString(R.string.ao3_filter_preset_add), false, true, false));
            }

            populateGridInternal(gridContainer, items, 3, palette, density, excludePage, true, item -> {
                if (isEditModeBound) {
                    handleEditModePresetTap(item.key);
                } else if (FREE_INPUT_TOGGLE_SENTINEL.equals(item.key)) {
                    host.clearFocusAndSuggest();
                    boolean nextOpen = !host.isCustomLanguageBoxOpen(excludePage);
                    host.setCustomLanguageBoxOpen(excludePage, nextOpen);
                    if (nextOpen) {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.CUSTOM);
                    } else {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.ALL);
                        host.setCustomLanguageCode(excludePage, "");
                    }
                    ThemePalette p = host.resolvePalette();
                    renderLanguageField(false, boundConfig.isHideFreeInput(), p,
                            context.getResources().getDisplayMetrics().density);
                } else if (item.key instanceof Ao3FilterLayoutConfig.PresetOption) {
                    host.clearFocusAndSuggest();
                    Ao3FilterLayoutConfig.PresetOption opt = (Ao3FilterLayoutConfig.PresetOption) item.key;
                    String code = opt.getPrimaryValue().trim();
                    boolean wasSelected = !host.isCustomLanguageBoxOpen(excludePage)
                            && isLanguageCodeMatched(host.getLanguageMode(excludePage),
                            host.getCustomLanguageCode(excludePage).trim(), code);
                    host.setCustomLanguageBoxOpen(excludePage, false);
                    if (wasSelected) {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.ALL);
                        host.setCustomLanguageCode(excludePage, "");
                    } else if ("zh".equalsIgnoreCase(code)) {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.ZH);
                        host.setCustomLanguageCode(excludePage, "");
                    } else if ("en".equalsIgnoreCase(code)) {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.EN);
                        host.setCustomLanguageCode(excludePage, "");
                    } else {
                        host.setLanguageMode(excludePage, Ao3FilterParams.LanguageFilterMode.CUSTOM);
                        host.setCustomLanguageCode(excludePage, code);
                    }
                    ThemePalette p = host.resolvePalette();
                    renderLanguageField(false, boundConfig.isHideFreeInput(), p,
                            context.getResources().getDisplayMetrics().density);
                }
            });
        }

        private boolean isLanguageCodeMatched(@NonNull Ao3FilterParams.LanguageFilterMode mode,
                                              @NonNull String customCode,
                                              @NonNull String targetCode) {
            if (targetCode.isEmpty()) return false;
            if ("zh".equalsIgnoreCase(targetCode)) {
                return mode == Ao3FilterParams.LanguageFilterMode.ZH
                        || (mode == Ao3FilterParams.LanguageFilterMode.CUSTOM && "zh".equalsIgnoreCase(customCode));
            }
            if ("en".equalsIgnoreCase(targetCode)) {
                return mode == Ao3FilterParams.LanguageFilterMode.EN
                        || (mode == Ao3FilterParams.LanguageFilterMode.CUSTOM && "en".equalsIgnoreCase(customCode));
            }
            return mode == Ao3FilterParams.LanguageFilterMode.CUSTOM && targetCode.equalsIgnoreCase(customCode);
        }

        // ==================== 6. 固定枚举类字段渲染 ====================

        private void addFixedEnumItem(@NonNull List<GridItem<Object>> items,
                                      @NonNull Object valueKey,
                                      @NonNull String optionKey,
                                      int defaultLabelRes,
                                      boolean selected) {
            FixedOptionSpec spec = new FixedOptionSpec(valueKey, optionKey, context.getString(defaultLabelRes));
            String label = boundConfig.resolveFixedOptionDisplayText(optionKey, spec.defaultLabel);
            items.add(new GridItem<>(spec, label, selected, false, false));
        }

        private void populateFixedEnumGrid(@NonNull List<GridItem<Object>> items,
                                           int columns,
                                           @NonNull ThemePalette palette,
                                           float density,
                                           boolean excludedStyle,
                                           boolean editMode,
                                           @NonNull OnFixedValueClickListener normalClick) {
            if (gridContainer == null) return;
            populateGridInternal(gridContainer, items, columns, palette, density, excludedStyle, true, item -> {
                FixedOptionSpec spec = (FixedOptionSpec) item.key;
                if (editMode) {
                    host.dismissFloatingActions();
                    host.onFixedOptionRenameClicked(
                            excludePage,
                            fieldId,
                            spec.optionKey,
                            spec.defaultLabel,
                            boundConfig.getFixedOptionLabel(spec.optionKey)
                    );
                } else {
                    host.clearFocusAndSuggest();
                    normalClick.onClick(spec.valueKey);
                    renderFixedEnumGrid(false, host.resolvePalette(),
                            context.getResources().getDisplayMetrics().density);
                }
            });
        }

        private void renderFixedEnumGrid(boolean editMode, @NonNull ThemePalette palette, float density) {
            if (gridContainer == null) return;
            switch (fieldId) {
                case COMPLETION: {
                    Ao3FilterParams.CompletionFilter cur = host.getCompletion();
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3FilterParams.CompletionFilter.COMPLETED_ONLY,
                            Ao3FilterParams.CompletionFilter.COMPLETED_ONLY.name(),
                            R.string.ao3_filter_completed_only,
                            !editMode && cur == Ao3FilterParams.CompletionFilter.COMPLETED_ONLY);
                    addFixedEnumItem(items, Ao3FilterParams.CompletionFilter.IN_PROGRESS,
                            Ao3FilterParams.CompletionFilter.IN_PROGRESS.name(),
                            R.string.ao3_filter_in_progress,
                            !editMode && cur == Ao3FilterParams.CompletionFilter.IN_PROGRESS);
                    populateFixedEnumGrid(items, 3, palette, density, false, editMode, valueKey -> {
                        Ao3FilterParams.CompletionFilter val = (Ao3FilterParams.CompletionFilter) valueKey;
                        host.setCompletion(host.getCompletion() == val ? Ao3FilterParams.CompletionFilter.ALL : val);
                    });
                    break;
                }
                case CROSSOVER: {
                    Ao3FilterParams.CrossoverFilter cur = host.getCrossover();
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS,
                            Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS.name(),
                            R.string.ao3_filter_exclude_crossovers,
                            !editMode && cur == Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS);
                    addFixedEnumItem(items, Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS,
                            Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS.name(),
                            R.string.ao3_filter_only_crossovers,
                            !editMode && cur == Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS);
                    populateFixedEnumGrid(items, 3, palette, density, false, editMode, valueKey -> {
                        Ao3FilterParams.CrossoverFilter val = (Ao3FilterParams.CrossoverFilter) valueKey;
                        host.setCrossover(host.getCrossover() == val ? Ao3FilterParams.CrossoverFilter.ALL : val);
                    });
                    break;
                }
                case SINGLE_CHAPTER: {
                    Ao3FilterParams.SingleChapterFilter cur = host.getSingleChapter();
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY,
                            Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY.name(),
                            R.string.ao3_filter_single_chapter_full,
                            !editMode && cur == Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY);
                    populateFixedEnumGrid(items, 3, palette, density, false, editMode, valueKey -> {
                        Ao3FilterParams.SingleChapterFilter val = (Ao3FilterParams.SingleChapterFilter) valueKey;
                        host.setSingleChapter(host.getSingleChapter() == val ? Ao3FilterParams.SingleChapterFilter.ALL : val);
                    });
                    break;
                }
                case RATING: {
                    List<GridItem<Object>> items = new ArrayList<>();
                    Ao3Rating single = excludePage ? null : host.getIncludeRating();
                    Set<Ao3Rating> multi = excludePage ? host.getExcludeRatings() : Collections.emptySet();
                    addFixedEnumItem(items, Ao3Rating.GENERAL, Ao3Rating.GENERAL.name(), R.string.ao3_rating_general_label,
                            !editMode && (excludePage ? multi.contains(Ao3Rating.GENERAL) : single == Ao3Rating.GENERAL));
                    addFixedEnumItem(items, Ao3Rating.TEEN, Ao3Rating.TEEN.name(), R.string.ao3_rating_teen_label,
                            !editMode && (excludePage ? multi.contains(Ao3Rating.TEEN) : single == Ao3Rating.TEEN));
                    addFixedEnumItem(items, Ao3Rating.MATURE, Ao3Rating.MATURE.name(), R.string.ao3_rating_mature_label,
                            !editMode && (excludePage ? multi.contains(Ao3Rating.MATURE) : single == Ao3Rating.MATURE));
                    addFixedEnumItem(items, Ao3Rating.EXPLICIT, Ao3Rating.EXPLICIT.name(), R.string.ao3_rating_explicit_label,
                            !editMode && (excludePage ? multi.contains(Ao3Rating.EXPLICIT) : single == Ao3Rating.EXPLICIT));
                    addFixedEnumItem(items, Ao3Rating.NOT_RATED, Ao3Rating.NOT_RATED.name(), R.string.ao3_rating_not_rated_label,
                            !editMode && (excludePage ? multi.contains(Ao3Rating.NOT_RATED) : single == Ao3Rating.NOT_RATED));
                    populateFixedEnumGrid(items, 3, palette, density, excludePage, editMode, valueKey -> {
                        Ao3Rating val = (Ao3Rating) valueKey;
                        if (excludePage) {
                            toggleSetItem(host.getExcludeRatings(), val);
                        } else {
                            host.setIncludeRating(host.getIncludeRating() == val ? null : val);
                        }
                    });
                    break;
                }
                case WARNINGS: {
                    Set<Ao3Warning> selected = host.getWarnings(excludePage);
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3Warning.CHOSE_NOT_TO_WARN, Ao3Warning.CHOSE_NOT_TO_WARN.name(), R.string.ao3_filter_warning_chose_not_to_warn, !editMode && selected.contains(Ao3Warning.CHOSE_NOT_TO_WARN));
                    addFixedEnumItem(items, Ao3Warning.NO_WARNINGS_APPLY, Ao3Warning.NO_WARNINGS_APPLY.name(), R.string.ao3_filter_warning_no_warnings_apply, !editMode && selected.contains(Ao3Warning.NO_WARNINGS_APPLY));
                    addFixedEnumItem(items, Ao3Warning.VIOLENCE, Ao3Warning.VIOLENCE.name(), R.string.ao3_filter_warning_violence, !editMode && selected.contains(Ao3Warning.VIOLENCE));
                    addFixedEnumItem(items, Ao3Warning.MAJOR_DEATH, Ao3Warning.MAJOR_DEATH.name(), R.string.ao3_filter_warning_major_death, !editMode && selected.contains(Ao3Warning.MAJOR_DEATH));
                    addFixedEnumItem(items, Ao3Warning.RAPE_NON_CON, Ao3Warning.RAPE_NON_CON.name(), R.string.ao3_filter_warning_rape_non_con, !editMode && selected.contains(Ao3Warning.RAPE_NON_CON));
                    addFixedEnumItem(items, Ao3Warning.UNDERAGE, Ao3Warning.UNDERAGE.name(), R.string.ao3_filter_warning_underage, !editMode && selected.contains(Ao3Warning.UNDERAGE));
                    populateFixedEnumGrid(items, 3, palette, density, excludePage, editMode,
                            valueKey -> toggleSetItem(host.getWarnings(excludePage), (Ao3Warning) valueKey));
                    break;
                }
                case CATEGORIES: {
                    Set<String> selected = host.getCategories(excludePage);
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, "M/M", "M/M", R.string.ao3_filter_cat_mm, !editMode && selected.contains("M/M"));
                    addFixedEnumItem(items, "F/M", "F/M", R.string.ao3_filter_cat_fm, !editMode && selected.contains("F/M"));
                    addFixedEnumItem(items, "F/F", "F/F", R.string.ao3_filter_cat_ff, !editMode && selected.contains("F/F"));
                    addFixedEnumItem(items, "Gen", "Gen", R.string.ao3_filter_cat_gen, !editMode && selected.contains("Gen"));
                    addFixedEnumItem(items, "Multi", "Multi", R.string.ao3_filter_cat_multi, !editMode && selected.contains("Multi"));
                    addFixedEnumItem(items, "Other", "Other", R.string.ao3_filter_cat_other, !editMode && selected.contains("Other"));
                    populateFixedEnumGrid(items, 3, palette, density, excludePage, editMode,
                            valueKey -> toggleSetItem(host.getCategories(excludePage), (String) valueKey));
                    break;
                }
                case SORT_BY: {
                    Ao3FilterParams.SortOrder cur = host.getSortOrder();
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.DATE_UPDATED, Ao3FilterParams.SortOrder.DATE_UPDATED.name(), R.string.ao3_filter_sort_date_updated, !editMode && cur == Ao3FilterParams.SortOrder.DATE_UPDATED);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.BEST_MATCH, Ao3FilterParams.SortOrder.BEST_MATCH.name(), R.string.ao3_filter_sort_best_match, !editMode && cur == Ao3FilterParams.SortOrder.BEST_MATCH);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.KUDOS, Ao3FilterParams.SortOrder.KUDOS.name(), R.string.ao3_filter_sort_kudos, !editMode && cur == Ao3FilterParams.SortOrder.KUDOS);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.WORDS, Ao3FilterParams.SortOrder.WORDS.name(), R.string.ao3_filter_sort_words, !editMode && cur == Ao3FilterParams.SortOrder.WORDS);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.DATE_POSTED, Ao3FilterParams.SortOrder.DATE_POSTED.name(), R.string.ao3_filter_sort_date_posted, !editMode && cur == Ao3FilterParams.SortOrder.DATE_POSTED);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.HITS, Ao3FilterParams.SortOrder.HITS.name(), R.string.ao3_filter_sort_hits, !editMode && cur == Ao3FilterParams.SortOrder.HITS);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.COMMENTS, Ao3FilterParams.SortOrder.COMMENTS.name(), R.string.ao3_filter_sort_comments, !editMode && cur == Ao3FilterParams.SortOrder.COMMENTS);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.BOOKMARKS, Ao3FilterParams.SortOrder.BOOKMARKS.name(), R.string.ao3_filter_sort_bookmarks, !editMode && cur == Ao3FilterParams.SortOrder.BOOKMARKS);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.AUTHOR, Ao3FilterParams.SortOrder.AUTHOR.name(), R.string.ao3_filter_sort_author, !editMode && cur == Ao3FilterParams.SortOrder.AUTHOR);
                    addFixedEnumItem(items, Ao3FilterParams.SortOrder.TITLE, Ao3FilterParams.SortOrder.TITLE.name(), R.string.ao3_filter_sort_title, !editMode && cur == Ao3FilterParams.SortOrder.TITLE);
                    populateFixedEnumGrid(items, 2, palette, density, false, editMode,
                            valueKey -> host.setSortOrder((Ao3FilterParams.SortOrder) valueKey));
                    break;
                }
                case SORT_DIRECTION: {
                    Ao3FilterParams.SortDirection cur = host.getSortDirection();
                    List<GridItem<Object>> items = new ArrayList<>();
                    addFixedEnumItem(items, Ao3FilterParams.SortDirection.DESC, Ao3FilterParams.SortDirection.DESC.name(), R.string.ao3_filter_dir_desc, !editMode && cur == Ao3FilterParams.SortDirection.DESC);
                    addFixedEnumItem(items, Ao3FilterParams.SortDirection.ASC, Ao3FilterParams.SortDirection.ASC.name(), R.string.ao3_filter_dir_asc, !editMode && cur == Ao3FilterParams.SortDirection.ASC);
                    populateFixedEnumGrid(items, 2, palette, density, false, editMode,
                            valueKey -> host.setSortDirection((Ao3FilterParams.SortDirection) valueKey));
                    break;
                }
                default:
                    break;
            }
        }

        private void handleEditModePresetTap(@NonNull Object key) {
            host.dismissFloatingActions();
            if (ADD_PRESET_SENTINEL.equals(key)) {
                host.onPresetAddClicked(excludePage, fieldId);
            } else if (FREE_INPUT_TOGGLE_SENTINEL.equals(key)) {
                host.onFreeInputToggleClicked(excludePage, fieldId);
            } else if (key instanceof Ao3FilterLayoutConfig.PresetOption) {
                host.onPresetEditClicked(excludePage, fieldId, (Ao3FilterLayoutConfig.PresetOption) key);
            }
        }

        void syncExternalText(@NonNull String value) {
            if (etSingleText != null) {
                setTextSilently(etSingleText, value);
                syncTextPresetHighlight();
            }
        }

        private void setTextSilently(@NonNull EditText et, @NonNull String text) {
            CharSequence existing = et.getText();
            if (existing != null && text.equals(existing.toString())) {
                return;
            }
            isSyncingProgrammaticText = true;
            try {
                et.setText(text);
            } finally {
                isSyncingProgrammaticText = false;
            }
        }
    }

    // =========================================================================
    // 网格与样式通用辅助方法（独立子项点击微交互）
    // =========================================================================

    private static final class FixedOptionSpec {
        final Object valueKey;
        final String optionKey;
        final String defaultLabel;

        FixedOptionSpec(@NonNull Object valueKey, @NonNull String optionKey, @NonNull String defaultLabel) {
            this.valueKey = valueKey;
            this.optionKey = optionKey;
            this.defaultLabel = defaultLabel;
        }
    }

    private interface OnFixedValueClickListener {
        void onClick(@NonNull Object valueKey);
    }

    private interface OnGridItemClickListener<T> {
        void onItemClick(@NonNull GridItem<T> item);
    }

    private static final class GridItem<T> {
        final T key;
        final String label;
        final boolean selected;
        final boolean isAddButton;
        final boolean isDimmedHidden;

        GridItem(T key, String label, boolean selected, boolean isAddButton, boolean isDimmedHidden) {
            this.key = key;
            this.label = label;
            this.selected = selected;
            this.isAddButton = isAddButton;
            this.isDimmedHidden = isDimmedHidden;
        }
    }

    private static final class GridContainerHolder {
        final int columns;
        final List<TextView> buttons;

        GridContainerHolder(int columns, List<TextView> buttons) {
            this.columns = columns;
            this.buttons = buttons;
        }
    }

    private static final class GridButtonHolder<T> {
        GridItem<T> item;
        OnGridItemClickListener<T> listener;
        ThemePalette palette;
        float density;
        boolean excludedStyle;
        boolean clickable = true;
        boolean isPressed = false;
        boolean hasStyled;
        boolean lastSelected;
        boolean lastAddButton;
        boolean lastDimmedHidden;
        boolean lastExcludedStyle;
        boolean lastPressed;
        int lastPrimaryText;
        int lastTextSecondary;
        int lastSurfaceBg;
        int lastDivider;
        int lastAccent;
        int lastErrorInfo;
    }

    private <T> void populateGridInternal(@NonNull LinearLayout container,
                                            @NonNull List<GridItem<T>> items,
                                            int columns,
                                            @NonNull ThemePalette palette,
                                            float density,
                                            boolean excludedStyle,
                                            boolean clickable,
                                            @NonNull OnGridItemClickListener<T> listener) {
        int total = items.size();
        Object tag = container.getTag();
        if (tag instanceof GridContainerHolder) {
            GridContainerHolder cached = (GridContainerHolder) tag;
            if (cached.columns == columns && cached.buttons.size() == total) {
                for (int i = 0; i < total; i++) {
                    bindGridButton(cached.buttons.get(i), items.get(i), palette, density, excludedStyle, clickable, listener);
                }
                return;
            }
        }

        container.removeAllViews();
        int rowsCount = (int) Math.ceil((double) total / columns);
        int gapPx = (int) (6 * density);
        int minHeightPx = (int) (32 * density);
        int padH = (int) (6 * density);
        int padV = (int) (4 * density);
        List<TextView> buttons = new ArrayList<>(total);

        for (int r = 0; r < rowsCount; r++) {
            LinearLayout rowLayout = new LinearLayout(context);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setMinimumHeight(minHeightPx);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (r > 0) rowLp.topMargin = gapPx;
            rowLayout.setLayoutParams(rowLp);

            for (int c = 0; c < columns; c++) {
                int index = r * columns + c;
                if (index < total) {
                    GridItem<T> item = items.get(index);
                    AdaptiveOptionTextView btn = new AdaptiveOptionTextView(context);
                    btn.configureAdaptive(9.5f, 11.5f, padH, padV, minHeightPx);

                    LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
                    if (c > 0) btnLp.setMarginStart(gapPx);
                    btn.setLayoutParams(btnLp);

                    GridButtonHolder<T> holder = new GridButtonHolder<>();
                    btn.setTag(holder);

                    TouchEffectHelper.attach(
                            btn,
                            TouchEffectHelper.SCALE_TILE,
                            1.0f,
                            (v, pressed) -> {
                                @SuppressWarnings("unchecked")
                                GridButtonHolder<T> h = (GridButtonHolder<T>) v.getTag();
                                if (h != null && h.clickable && h.palette != null) {
                                    h.isPressed = pressed;
                                    applyGridButtonAppearance((TextView) v, h);
                                }
                            },
                            v -> {
                                @SuppressWarnings("unchecked")
                                GridButtonHolder<T> h = (GridButtonHolder<T>) v.getTag();
                                if (h != null && h.clickable && h.listener != null && h.item != null) {
                                    h.listener.onItemClick(h.item);
                                }
                            }
                    );

                    bindGridButton(btn, item, palette, density, excludedStyle, clickable, listener);
                    buttons.add(btn);
                    rowLayout.addView(btn);
                } else {
                    View placeholder = new View(context);
                    placeholder.setMinimumHeight(minHeightPx);
                    LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
                    if (c > 0) btnLp.setMarginStart(gapPx);
                    placeholder.setLayoutParams(btnLp);
                    placeholder.setVisibility(View.INVISIBLE);
                    rowLayout.addView(placeholder);
                }
            }
            container.addView(rowLayout);
        }
        container.setTag(new GridContainerHolder(columns, buttons));
    }

    @SuppressWarnings("unchecked")
    private static <T> void bindGridButton(@NonNull TextView btn,
                                           @NonNull GridItem<T> item,
                                           @NonNull ThemePalette palette,
                                           float density,
                                           boolean excludedStyle,
                                           boolean clickable,
                                           @NonNull OnGridItemClickListener<T> listener) {
        if (!item.label.contentEquals(btn.getText())) {
            btn.setText(item.label);
        }
        GridButtonHolder<T> holder = (GridButtonHolder<T>) btn.getTag();
        holder.item = item;
        holder.listener = listener;
        holder.palette = palette;
        holder.density = density;
        holder.excludedStyle = excludedStyle;
        holder.clickable = clickable;
        holder.isPressed = false;
        btn.setEnabled(clickable);
        btn.setClickable(clickable);
        btn.setFocusable(false);
        btn.setScaleX(1f);
        btn.setScaleY(1f);

        applyGridButtonAppearance(btn, holder);
    }

    private static <T> void applyGridButtonAppearance(@NonNull TextView btn, @NonNull GridButtonHolder<T> holder) {
        GridItem<T> item = holder.item;
        ThemePalette palette = holder.palette;
        float density = holder.density;
        boolean excludedStyle = holder.excludedStyle;
        boolean isPressed = holder.isPressed;

        if (holder.hasStyled
                && holder.lastSelected == item.selected
                && holder.lastAddButton == item.isAddButton
                && holder.lastDimmedHidden == item.isDimmedHidden
                && holder.lastExcludedStyle == excludedStyle
                && holder.lastPressed == isPressed
                && holder.lastPrimaryText == palette.primaryText
                && holder.lastTextSecondary == palette.textSecondary
                && holder.lastSurfaceBg == palette.surfaceBg
                && holder.lastDivider == palette.divider
                && holder.lastAccent == palette.accent
                && holder.lastErrorInfo == palette.errorInfo) {
            return;
        }

        int radiusPx = (int) (6 * density);
        int normalStroke = Math.max(1, Math.round(1.0f * density));
        int pressedStroke = Math.max(1, Math.round(1.5f * density));
        int excludeSelectedStroke = Math.max(1, Math.round(1.3f * density));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);

        if (item.isAddButton) {
            btn.setAlpha(1.0f);
            btn.setTextColor(palette.accent);
            btn.setTypeface(null, Typeface.NORMAL);
            bg.setColor(isPressed ? ColorUtils.setAlphaComponent(palette.accentSecondary, 140) : Color.TRANSPARENT);
            int dashColor = isPressed ? palette.accent : ColorUtils.setAlphaComponent(palette.accent, 170);
            bg.setStroke(isPressed ? pressedStroke : normalStroke, dashColor, 4f * density, 3f * density);
        } else if (item.isDimmedHidden) {
            btn.setAlpha(0.38f);
            btn.setTextColor(palette.textSecondary);
            btn.setTypeface(null, Typeface.NORMAL);
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(isPressed ? pressedStroke : normalStroke,
                    isPressed ? palette.accent : palette.divider,
                    4f * density, 3f * density);
        } else if (item.selected) {
            btn.setAlpha(1.0f);
            if (excludedStyle) {
                btn.setTextColor(palette.primaryText);
                btn.setTypeface(null, Typeface.BOLD);
                bg.setColor(palette.surfaceBg);
                bg.setStroke(excludeSelectedStroke, palette.errorInfo);
            } else {
                btn.setTextColor(Color.WHITE);
                btn.setTypeface(null, Typeface.BOLD);
                bg.setColor(palette.accent);
                bg.setStroke(isPressed ? pressedStroke : 0, isPressed ? palette.surfaceBg : 0);
            }
        } else {
            btn.setAlpha(1.0f);
            btn.setTextColor(isPressed ? palette.primaryText : palette.textSecondary);
            btn.setTypeface(null, Typeface.NORMAL);
            bg.setColor(palette.surfaceBg);
            bg.setStroke(isPressed ? pressedStroke : normalStroke,
                    isPressed ? (excludedStyle ? palette.errorInfo : palette.accent) : palette.divider);
        }
        btn.setBackground(bg);

        holder.hasStyled = true;
        holder.lastSelected = item.selected;
        holder.lastAddButton = item.isAddButton;
        holder.lastDimmedHidden = item.isDimmedHidden;
        holder.lastExcludedStyle = excludedStyle;
        holder.lastPressed = isPressed;
        holder.lastPrimaryText = palette.primaryText;
        holder.lastTextSecondary = palette.textSecondary;
        holder.lastSurfaceBg = palette.surfaceBg;
        holder.lastDivider = palette.divider;
        holder.lastAccent = palette.accent;
        holder.lastErrorInfo = palette.errorInfo;
    }

    private static void setRangeInputEnabled(@NonNull Ao3RangeInputView rangeView, boolean enabled) {
        int count = rangeView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = rangeView.getChildAt(i);
            if (child instanceof EditText) {
                EditText et = (EditText) child;
                et.setFocusable(enabled);
                et.setFocusableInTouchMode(enabled);
                et.setClickable(enabled);
                et.setLongClickable(enabled);
                et.setCursorVisible(enabled);
                if (!enabled && et.hasFocus()) {
                    et.clearFocus();
                }
            }
        }
    }

    private static void styleEditTextBox(@NonNull EditText et,
                                         @NonNull ThemePalette palette,
                                         float density,
                                         boolean dashedTransparent,
                                         boolean highlighted) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(8 * density);
        int strokePx = Math.max(1, Math.round((highlighted ? 1.4f : 1.0f) * density));
        int strokeColor = highlighted ? palette.accent : palette.divider;
        if (dashedTransparent) {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(strokePx, strokeColor, 4f * density, 3f * density);
        } else {
            bg.setColor(palette.surfaceBg);
            bg.setStroke(strokePx, strokeColor);
        }
        et.setBackground(bg);
        et.setTextColor(palette.primaryText);
        et.setHintTextColor(palette.textMuted);
    }

    private static <T> void toggleSetItem(@NonNull Set<T> set, @NonNull T value) {
        if (set.contains(value)) {
            set.remove(value);
        } else {
            set.add(value);
        }
    }

    @Nullable
    private static Integer resolveSubHintRes(@NonNull Ao3FilterFieldId fieldId, boolean excludePage) {
        switch (fieldId) {
            case LANGUAGE:
                return R.string.ao3_filter_sub_single_or_custom_code;
            case RATING:
                return excludePage ? R.string.ao3_filter_sub_multi : R.string.ao3_filter_sub_single;
            case WARNINGS:
            case CATEGORIES:
                return R.string.ao3_filter_sub_multi;
            default:
                return null;
        }
    }

    private static int resolveTextHintRes(@NonNull Ao3FilterFieldId fieldId, boolean excludePage) {
        switch (fieldId) {
            case TITLE:
                return excludePage ? R.string.ao3_filter_exclude_hint_title : R.string.ao3_filter_hint_title;
            case CREATOR:
                return excludePage ? R.string.ao3_filter_exclude_hint_creator : R.string.ao3_filter_hint_creator;
            case ANY_FIELD:
            default:
                return excludePage ? R.string.ao3_filter_exclude_hint_any : R.string.ao3_filter_hint_any;
        }
    }

    @NonNull
    private static Ao3AutocompleteEngine.Scope resolveScope(@NonNull Ao3FilterFieldId fieldId) {
        switch (fieldId) {
            case FANDOMS:
                return Ao3AutocompleteEngine.Scope.FANDOM;
            case CHARACTERS:
                return Ao3AutocompleteEngine.Scope.CHARACTER;
            case RELATIONSHIPS:
                return Ao3AutocompleteEngine.Scope.RELATIONSHIP;
            case ADDITIONAL_TAGS:
            default:
                return Ao3AutocompleteEngine.Scope.ADDITIONAL_TAGS;
        }
    }
}
