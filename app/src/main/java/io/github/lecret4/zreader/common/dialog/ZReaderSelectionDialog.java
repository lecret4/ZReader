package io.github.lecret4.zreader.common.dialog;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
 * 通用主题化单选卡片弹窗 (ZReaderSelectionDialog)
 * 替代原生 AlertDialog 单选框，支持 ThemePalette 强调色高亮与微圆角列表项。
 */
public final class ZReaderSelectionDialog {

    public interface OnItemSelectedListener {
        void onSelected(@NonNull Dialog dialog, int which, @NonNull CharSequence label);
    }

    public static class SelectionItem {
        public final CharSequence label;
        @Nullable public final CharSequence note;

        public SelectionItem(@NonNull CharSequence label, @Nullable CharSequence note) {
            this.label = label;
            this.note = note;
        }

        public SelectionItem(@NonNull CharSequence label) {
            this(label, null);
        }
    }

    public static class Builder {
        private final Context context;
        private CharSequence title;
        private CharSequence description;
        private final List<SelectionItem> items = new ArrayList<>();
        private int selectedIndex = -1;
        private boolean autoDismissOnSelect = true;

        private OnItemSelectedListener itemSelectListener;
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
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
            return this;
        }

        public Builder setItems(@NonNull List<? extends CharSequence> labels, int selectedIndex, @NonNull OnItemSelectedListener listener) {
            this.items.clear();
            for (CharSequence label : labels) {
                this.items.add(new SelectionItem(label));
            }
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
            return this;
        }

        public Builder setItemsWithNotes(@NonNull List<SelectionItem> items, int selectedIndex, @NonNull OnItemSelectedListener listener) {
            this.items.clear();
            this.items.addAll(items);
            this.selectedIndex = selectedIndex;
            this.itemSelectListener = listener;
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

            if (!autoDismissOnSelect) {
                btnConfirm.setVisibility(View.VISIBLE);
                if (positiveText != null) {
                    btnConfirm.setText(positiveText);
                }
                btnConfirm.setTextColor(palette.accent);
                btnConfirm.setOnClickListener(v -> {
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
            SelectionAdapter adapter = new SelectionAdapter(context, items, currentSelected, palette, (which, label) -> {
                currentSelected[0] = which;
                if (autoDismissOnSelect) {
                    dialog.dismiss();
                    if (itemSelectListener != null) {
                        itemSelectListener.onSelected(dialog, which, label);
                    }
                }
            });
            rv.setAdapter(adapter);

            if (selectedIndex >= 0 && selectedIndex < items.size()) {
                rv.scrollToPosition(selectedIndex);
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

    private interface InternalSelectCallback {
        void onItemSelected(int which, @NonNull CharSequence label);
    }

    private static class SelectionAdapter extends RecyclerView.Adapter<SelectionAdapter.ViewHolder> {
        private final Context context;
        private final List<SelectionItem> items;
        private final int[] selectedIndexHolder;
        private final ThemePalette palette;
        private final InternalSelectCallback callback;
        private final float density;

        SelectionAdapter(Context context, List<SelectionItem> items, int[] selectedIndexHolder, ThemePalette palette, InternalSelectCallback callback) {
            this.context = context;
            this.items = items;
            this.selectedIndexHolder = selectedIndexHolder;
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
            boolean isChecked = position == selectedIndexHolder[0];

            holder.tvTitle.setText(item.label);
            holder.tvTitle.setTextColor(isChecked ? palette.accent : palette.primaryText);
            holder.tvTitle.setTypeface(null, isChecked ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);

            if (item.note != null && item.note.length() > 0) {
                holder.tvNote.setVisibility(View.VISIBLE);
                holder.tvNote.setText(item.note);
                holder.tvNote.setTextColor(palette.textSecondary);
            } else {
                holder.tvNote.setVisibility(View.GONE);
            }

            // Radio 徽标绘制
            holder.ivRadio.setImageDrawable(createRadioDrawable(palette, isChecked, density));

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
                int prev = selectedIndexHolder[0];
                selectedIndexHolder[0] = pos;
                notifyItemChanged(prev);
                notifyItemChanged(selectedIndexHolder[0]);
                if (callback != null) {
                    callback.onItemSelected(selectedIndexHolder[0], item.label);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivRadio;
            final TextView tvTitle;
            final TextView tvNote;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivRadio = itemView.findViewById(R.id.iv_selection_radio);
                tvTitle = itemView.findViewById(R.id.tv_selection_item_title);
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
}
