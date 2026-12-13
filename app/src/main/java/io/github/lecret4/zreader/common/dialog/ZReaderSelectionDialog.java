package io.github.lecret4.zreader.common.dialog;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用主题化选择卡片弹窗 (ZReaderSelectionDialog)
 * 替代原生 AlertDialog 单选/多选框，支持 ThemePalette 强调色高亮与微圆角列表项。
 */
public final class ZReaderSelectionDialog {

    public interface OnItemSelectedListener {
        void onSelected(@NonNull Dialog dialog, int which, @NonNull CharSequence label);
    }

    public interface OnMultiItemsSelectedListener {
        void onSelected(@NonNull Dialog dialog, @NonNull boolean[] selectedStates, @NonNull List<Integer> selectedIndices);
    }

    public static class SelectionItem {
        public final CharSequence label;
        @Nullable public final CharSequence subtitle;
        @Nullable public final CharSequence note;
        @Nullable public final Drawable icon;

        public SelectionItem(@NonNull CharSequence label,
                             @Nullable CharSequence subtitle,
                             @Nullable CharSequence note,
                             @Nullable Drawable icon) {
            this.label = label;
            this.subtitle = subtitle;
            this.note = note;
            this.icon = icon;
        }

        public SelectionItem(@NonNull CharSequence label, @Nullable CharSequence note, @Nullable Drawable icon) {
            this(label, null, note, icon);
        }

        public SelectionItem(@NonNull CharSequence label, @Nullable CharSequence note) {
            this(label, null, note, null);
        }

        public SelectionItem(@NonNull CharSequence label) {
            this(label, null, null, null);
        }
    }

    public static class Builder {
        private final Context context;
        private CharSequence title;
        private CharSequence description;
        private final List<SelectionItem> items = new ArrayList<>();
        private int selectedIndex = -1;
        private boolean autoDismissOnSelect = true;
        private boolean multiSelect = false;
        private boolean allowEmptySelection = false;
        private boolean[] initialSelectedStates;
        private CharSequence emptySelectionGuardToast;

        private OnItemSelectedListener itemSelectListener;
        private OnMultiItemsSelectedListener multiSelectListener;
        private CharSequence positiveText;
        private OnItemSelectedListener confirmListener;

        private CharSequence negativeText;
        private View.OnClickListener cancelListener;

        private ThemePalette customPalette;

        public Builder(@NonNull Context context) {
            this.context = context;
        }

        public Builder setTitle(@NonNull CharSequence title) {
            this.title = title;
            return this;
        }

        public Builder setTitle(@StringRes int titleResId) {
            this.title = context.getString(titleResId);
            return this;
        }

        public Builder setDescription(@Nullable CharSequence description) {
            this.description = description;
            return this;
        }

        public Builder setDescription(@StringRes int descResId) {
            this.description = context.getString(descResId);
            return this;
        }

        public Builder setItems(@NonNull CharSequence[] labels, int selectedIndex, @NonNull OnItemSelectedListener listener) {
            this.items.clear();
            for (CharSequence label : labels) {
                this.items.add(new SelectionItem(label));
            }
            this.multiSelect = false;
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
            return this;
        }

        public Builder setItems(@NonNull List<? extends CharSequence> labels, int selectedIndex, @NonNull OnItemSelectedListener listener) {
            this.items.clear();
            for (CharSequence label : labels) {
                this.items.add(new SelectionItem(label));
            }
            this.multiSelect = false;
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
            return this;
        }

        public Builder setItemsWithNotes(@NonNull List<SelectionItem> items, int selectedIndex, @NonNull OnItemSelectedListener listener) {
            this.items.clear();
            this.items.addAll(items);
            this.multiSelect = false;
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
            return this;
        }

        public Builder setMultiSelectItems(@NonNull CharSequence[] labels,
                                           @Nullable boolean[] selectedStates,
                                           boolean allowEmptySelection,
                                           @NonNull OnMultiItemsSelectedListener listener) {
            this.items.clear();
            for (CharSequence label : labels) {
                this.items.add(new SelectionItem(label));
            }
            return configureMultiSelect(selectedStates, allowEmptySelection, listener);
        }

        public Builder setMultiSelectItems(@NonNull List<? extends CharSequence> labels,
                                           @Nullable boolean[] selectedStates,
                                           boolean allowEmptySelection,
                                           @NonNull OnMultiItemsSelectedListener listener) {
            this.items.clear();
            for (CharSequence label : labels) {
                this.items.add(new SelectionItem(label));
            }
            return configureMultiSelect(selectedStates, allowEmptySelection, listener);
        }

        private Builder configureMultiSelect(@Nullable boolean[] selectedStates,
                                             boolean allowEmptySelection,
                                             @NonNull OnMultiItemsSelectedListener listener) {
            this.multiSelect = true;
            this.allowEmptySelection = allowEmptySelection;
            this.initialSelectedStates = selectedStates != null ? selectedStates.clone() : new boolean[this.items.size()];
            this.multiSelectListener = listener;
            this.autoDismissOnSelect = false;
            return this;
        }

        public Builder setAllowEmptySelection(boolean allowEmptySelection) {
            this.allowEmptySelection = allowEmptySelection;
            return this;
        }

        public Builder setEmptySelectionGuardToast(@StringRes int textResId) {
            this.emptySelectionGuardToast = textResId != 0 ? context.getString(textResId) : null;
            return this;
        }

        public Builder setEmptySelectionGuardToast(@Nullable CharSequence text) {
            this.emptySelectionGuardToast = text;
            return this;
        }

        public Builder setAutoDismissOnSelect(boolean autoDismiss) {
            this.autoDismissOnSelect = autoDismiss;
            return this;
        }

        public Builder setPositiveButton(@NonNull CharSequence text, @NonNull OnItemSelectedListener listener) {
            this.positiveText = text;
            this.confirmListener = listener;
            this.autoDismissOnSelect = false;
            return this;
        }

        public Builder setPositiveButton(@StringRes int textResId, @NonNull OnItemSelectedListener listener) {
            return setPositiveButton(context.getString(textResId), listener);
        }

        public Builder setNegativeButton(@Nullable CharSequence text, @Nullable View.OnClickListener listener) {
            this.negativeText = text;
            this.cancelListener = listener;
            return this;
        }

        public Builder setNegativeButton(@StringRes int textResId, @Nullable View.OnClickListener listener) {
            return setNegativeButton(context.getString(textResId), listener);
        }

        public Builder setThemePalette(@Nullable ThemePalette palette) {
            this.customPalette = palette;
            return this;
        }

        @NonNull
        public AlertDialog create() {
            ThemePalette palette = customPalette != null ? customPalette : ThemeManager.getInstance(context).resolveAppPalette();
            float density = context.getResources().getDisplayMetrics().density;

            View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_zreader_selection, null);
            TextView tvTitle = dialogView.findViewById(R.id.tv_selection_title);
            TextView tvDesc = dialogView.findViewById(R.id.tv_selection_desc);
            RecyclerView rv = dialogView.findViewById(R.id.rv_selection_items);
            MaterialButton btnCancel = dialogView.findViewById(R.id.btn_selection_cancel);
            MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_selection_confirm);

            // 1. 卡片圆角及边框
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(palette.cardBg);
            cardBg.setCornerRadius(16 * density);
            cardBg.setStroke((int) (1 * density), palette.divider);
            dialogView.setBackground(cardBg);

            // 2. 标题与说明
            if (title != null) {
                tvTitle.setText(title);
            }
            tvTitle.setTextColor(palette.primaryText);

            if (description != null && description.length() > 0) {
                tvDesc.setText(description);
                tvDesc.setTextColor(palette.textSecondary);
                tvDesc.setVisibility(View.VISIBLE);
            } else {
                tvDesc.setVisibility(View.GONE);
            }

            // 3. 构建对话框实例
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setView(dialogView)
                    .create();

            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(context, window);
            }

            // 4. 按键设置
            if (negativeText != null) {
                btnCancel.setText(negativeText);
            }
            btnCancel.setTextColor(palette.textSecondary);
            btnCancel.setOnClickListener(v -> {
                if (cancelListener != null) {
                    cancelListener.onClick(v);
                }
                dialog.dismiss();
            });

            final int[] currentSelected = new int[]{selectedIndex};
            final boolean[] currentMultiStates = new boolean[items.size()];
            if (multiSelect && initialSelectedStates != null) {
                int copyLen = Math.min(currentMultiStates.length, initialSelectedStates.length);
                System.arraycopy(initialSelectedStates, 0, currentMultiStates, 0, copyLen);
            }

            if (multiSelect || !autoDismissOnSelect) {
                btnConfirm.setVisibility(View.VISIBLE);
                if (positiveText != null) {
                    btnConfirm.setText(positiveText);
                } else {
                    btnConfirm.setText(R.string.common_ok);
                }
                btnConfirm.setTextColor(palette.accent);
                btnConfirm.setOnClickListener(v -> {
                    if (multiSelect) {
                        List<Integer> selectedIndices = new ArrayList<>();
                        for (int i = 0; i < currentMultiStates.length; i++) {
                            if (currentMultiStates[i]) {
                                selectedIndices.add(i);
                            }
                        }
                        if (!allowEmptySelection && selectedIndices.isEmpty()) {
                            showEmptyGuardToast(context, emptySelectionGuardToast);
                            return;
                        }
                        dialog.dismiss();
                        if (multiSelectListener != null) {
                            multiSelectListener.onSelected(dialog, currentMultiStates.clone(), selectedIndices);
                        }
                        return;
                    }
                    dialog.dismiss();
                    int idx = currentSelected[0];
                    if (confirmListener != null && idx >= 0 && idx < items.size()) {
                        confirmListener.onSelected(dialog, idx, items.get(idx).label);
                    } else if (itemSelectListener != null && idx >= 0 && idx < items.size()) {
                        itemSelectListener.onSelected(dialog, idx, items.get(idx).label);
                    }
                });
            } else {
                btnConfirm.setVisibility(View.GONE);
            }

            // 5. 列表适配器
            rv.setLayoutManager(new LinearLayoutManager(context));
            SelectionAdapter adapter = new SelectionAdapter(
                    context,
                    items,
                    currentSelected,
                    multiSelect,
                    allowEmptySelection,
                    currentMultiStates,
                    emptySelectionGuardToast,
                    palette,
                    (which, label) -> {
                        currentSelected[0] = which;
                        if (autoDismissOnSelect) {
                            dialog.dismiss();
                            if (itemSelectListener != null) {
                                itemSelectListener.onSelected(dialog, which, label);
                            }
                        }
                    }
            );
            rv.setAdapter(adapter);

            if (!multiSelect && selectedIndex >= 0 && selectedIndex < items.size()) {
                rv.scrollToPosition(selectedIndex);
            } else if (multiSelect) {
                for (int i = 0; i < currentMultiStates.length; i++) {
                    if (currentMultiStates[i]) {
                        rv.scrollToPosition(i);
                        break;
                    }
                }
            }

            return dialog;
        }

        @NonNull
        public AlertDialog show() {
            AlertDialog dialog = create();
            dialog.show();
            return dialog;
        }
    }

    private static void showEmptyGuardToast(@NonNull Context context, @Nullable CharSequence customMessage) {
        CharSequence msg = (customMessage != null && customMessage.length() > 0)
                ? customMessage
                : context.getString(R.string.common_select_at_least_one);
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
    }

    private interface InternalSelectCallback {
        void onItemSelected(int which, @NonNull CharSequence label);
    }

    private static class SelectionAdapter extends RecyclerView.Adapter<SelectionAdapter.ViewHolder> {
        private final Context context;
        private final List<SelectionItem> items;
        private final int[] selectedIndexHolder;
        private final boolean multiSelect;
        private final boolean allowEmptySelection;
        private final boolean[] multiSelectedStates;
        @Nullable
        private final CharSequence emptyGuardToast;
        private final ThemePalette palette;
        private final InternalSelectCallback callback;
        private final float density;

        SelectionAdapter(Context context,
                         List<SelectionItem> items,
                         int[] selectedIndexHolder,
                         boolean multiSelect,
                         boolean allowEmptySelection,
                         boolean[] multiSelectedStates,
                         @Nullable CharSequence emptyGuardToast,
                         ThemePalette palette,
                         InternalSelectCallback callback) {
            this.context = context;
            this.items = items;
            this.selectedIndexHolder = selectedIndexHolder;
            this.multiSelect = multiSelect;
            this.allowEmptySelection = allowEmptySelection;
            this.multiSelectedStates = multiSelectedStates;
            this.emptyGuardToast = emptyGuardToast;
            this.palette = palette;
            this.callback = callback;
            this.density = context.getResources().getDisplayMetrics().density;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(context).inflate(R.layout.item_zreader_selection, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            SelectionItem item = items.get(position);
            boolean isChecked = multiSelect
                    ? (position < multiSelectedStates.length && multiSelectedStates[position])
                    : (position == selectedIndexHolder[0]);

            holder.tvTitle.setText(item.label);
            holder.tvTitle.setTextColor(isChecked ? palette.accent : palette.primaryText);
            holder.tvTitle.setTypeface(null, isChecked ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);

            if (holder.tvSubtitle != null) {
                if (item.subtitle != null && item.subtitle.length() > 0) {
                    holder.tvSubtitle.setVisibility(View.VISIBLE);
                    holder.tvSubtitle.setText(item.subtitle);
                    holder.tvSubtitle.setTextColor(palette.textSecondary);
                } else {
                    holder.tvSubtitle.setVisibility(View.GONE);
                    holder.tvSubtitle.setText(null);
                }
            }

            if (item.icon != null) {
                holder.ivIcon.setVisibility(View.VISIBLE);
                holder.ivIcon.setImageDrawable(item.icon);
            } else {
                holder.ivIcon.setVisibility(View.GONE);
                holder.ivIcon.setImageDrawable(null);
            }

            if (item.note != null && item.note.length() > 0) {
                holder.tvNote.setVisibility(View.VISIBLE);
                holder.tvNote.setText(item.note);
                holder.tvNote.setTextColor(palette.textSecondary);
            } else {
                holder.tvNote.setVisibility(View.GONE);
            }

            // 单选圆点 / 多选圆角复选框徽标
            holder.ivRadio.setImageDrawable(multiSelect
                    ? createCheckboxDrawable(palette, isChecked, density)
                    : createRadioDrawable(palette, isChecked, density));

            // 行背景及微圆角
            GradientDrawable itemBg = new GradientDrawable();
            itemBg.setCornerRadius(8 * density);
            if (isChecked) {
                itemBg.setColor(ColorUtils.setAlphaComponent(palette.accent, 20));
            } else {
                itemBg.setColor(Color.TRANSPARENT);
            }

            int rippleColor = ColorUtils.setAlphaComponent(palette.accent, 35);
            RippleDrawable rippleDrawable = new RippleDrawable(
                    ColorStateList.valueOf(rippleColor),
                    itemBg,
                    new ColorDrawable(Color.WHITE)
            );
            holder.itemView.setBackground(rippleDrawable);

            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                if (multiSelect) {
                    if (pos >= multiSelectedStates.length) return;
                    if (multiSelectedStates[pos]) {
                        if (!allowEmptySelection && countSelected(multiSelectedStates) <= 1) {
                            showEmptyGuardToast(context, emptyGuardToast);
                            return;
                        }
                        multiSelectedStates[pos] = false;
                    } else {
                        multiSelectedStates[pos] = true;
                    }
                    notifyItemChanged(pos);
                    return;
                }
                int prev = selectedIndexHolder[0];
                if (allowEmptySelection && prev == pos) {
                    selectedIndexHolder[0] = -1;
                    notifyItemChanged(prev);
                    if (callback != null) {
                        callback.onItemSelected(-1, "");
                    }
                    return;
                }
                selectedIndexHolder[0] = pos;
                if (prev >= 0 && prev < items.size()) {
                    notifyItemChanged(prev);
                }
                notifyItemChanged(selectedIndexHolder[0]);
                if (callback != null) {
                    callback.onItemSelected(selectedIndexHolder[0], item.label);
                }
            });
        }

        private static int countSelected(@NonNull boolean[] states) {
            int count = 0;
            for (boolean state : states) {
                if (state) count++;
            }
            return count;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivRadio;
            final ImageView ivIcon;
            final TextView tvTitle;
            final TextView tvSubtitle;
            final TextView tvNote;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivRadio = itemView.findViewById(R.id.iv_selection_radio);
                ivIcon = itemView.findViewById(R.id.iv_selection_item_icon);
                tvTitle = itemView.findViewById(R.id.tv_selection_item_title);
                tvSubtitle = itemView.findViewById(R.id.tv_selection_item_subtitle);
                tvNote = itemView.findViewById(R.id.tv_selection_item_note);
            }
        }
    }

    @NonNull
    private static Drawable createRadioDrawable(ThemePalette palette, boolean isChecked, float density) {
        int size = (int) (18 * density);
        if (!isChecked) {
            GradientDrawable uncheck = new GradientDrawable();
            uncheck.setShape(GradientDrawable.OVAL);
            uncheck.setSize(size, size);
            uncheck.setColor(Color.TRANSPARENT);
            uncheck.setStroke((int) (1.5f * density), palette.divider);
            return uncheck;
        }

        // 外圆环
        GradientDrawable outerRing = new GradientDrawable();
        outerRing.setShape(GradientDrawable.OVAL);
        outerRing.setSize(size, size);
        outerRing.setColor(Color.TRANSPARENT);
        outerRing.setStroke((int) (2 * density), palette.accent);

        // 内圆心
        int innerInset = (int) (4.5f * density);
        GradientDrawable innerDot = new GradientDrawable();
        innerDot.setShape(GradientDrawable.OVAL);
        innerDot.setColor(palette.accent);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{outerRing, innerDot});
        layer.setLayerInset(1, innerInset, innerInset, innerInset, innerInset);
        return layer;
    }

    @NonNull
    private static Drawable createCheckboxDrawable(ThemePalette palette, boolean isChecked, float density) {
        int size = (int) (18 * density);
        float cornerRadius = 4.5f * density;
        if (!isChecked) {
            GradientDrawable uncheck = new GradientDrawable();
            uncheck.setShape(GradientDrawable.RECTANGLE);
            uncheck.setCornerRadius(cornerRadius);
            uncheck.setSize(size, size);
            uncheck.setColor(Color.TRANSPARENT);
            uncheck.setStroke((int) (1.5f * density), palette.divider);
            return uncheck;
        }
        return new CheckedBoxDrawable(
                size,
                cornerRadius,
                palette.accent,
                ThemePalette.getContrastTextColor(palette.accent),
                density
        );
    }

    private static final class CheckedBoxDrawable extends Drawable {
        private final int size;
        private final float cornerRadius;
        private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path checkPath = new Path();

        CheckedBoxDrawable(int size, float cornerRadius, int fillColor, int checkColor, float density) {
            this.size = size;
            this.cornerRadius = cornerRadius;
            boxPaint.setStyle(Paint.Style.FILL);
            boxPaint.setColor(fillColor);

            checkPaint.setStyle(Paint.Style.STROKE);
            checkPaint.setColor(checkColor);
            checkPaint.setStrokeWidth(Math.max(1.5f, 2.0f * density));
            checkPaint.setStrokeCap(Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            float w = bounds.width() > 0 ? bounds.width() : size;
            float h = bounds.height() > 0 ? bounds.height() : size;
            float left = bounds.left;
            float top = bounds.top;

            canvas.drawRoundRect(left, top, left + w, top + h, cornerRadius, cornerRadius, boxPaint);

            checkPath.reset();
            checkPath.moveTo(left + w * 0.24f, top + h * 0.52f);
            checkPath.lineTo(left + w * 0.43f, top + h * 0.71f);
            checkPath.lineTo(left + w * 0.76f, top + h * 0.31f);
            canvas.drawPath(checkPath, checkPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            boxPaint.setAlpha(alpha);
            checkPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            boxPaint.setColorFilter(colorFilter);
            checkPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
