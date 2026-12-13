package io.github.lecret4.zreader.settings.dialog;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import io.github.lecret4.zreader.common.dialog.ZReaderBottomSheetDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.settings.model.ShelfBookPickerItem;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.R;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 设置中心生效范围书籍与书架选择弹窗工具类 (ShelfBookPickerDialog)
 */
public class ShelfBookPickerDialog {

    public interface OnBookPickedListener {
        void onBookPicked(ShelfBookPickerItem item);
    }

    public interface OnShelfPickedListener {
        void onShelfPicked(Shelf shelf);
    }

    public static boolean hasAnyAvailableBooks(Context context) {
        return ShelfManager.getInstance(context).hasAnyBooks()
                || FootprintManager.getInstance(context).getFootprintCount() > 0;
    }

    public static List<ShelfBookPickerItem> loadAllLibraryBooks(Context context) {
        List<Shelf> shelves = ShelfManager.getInstance(context).getAllShelves();
        Map<String, ShelfBookPickerItem> map = new LinkedHashMap<>();
        for (Shelf s : shelves) {
            for (ShelfBook b : s.getBooks()) {
                ShelfBookPickerItem item = map.get(b.getUri());
                if (item == null) {
                    String title = b.getDisplayName();
                    if (title == null || title.isEmpty()) {
                        title = b.getTitle();
                    }
                    item = new ShelfBookPickerItem(b.getUri(), title, b.getFormat(), b.getReadProgressPercent(), b.getLastAccessTime());
                    map.put(b.getUri(), item);
                }
                item.shelfIds.add(s.getId());
                if (!item.shelfNames.contains(s.getName())) {
                    item.shelfNames.add(s.getName());
                }
            }
        }
        List<FootprintBook> footprints = FootprintManager.getInstance(context).getAllFootprints();
        for (FootprintBook fb : footprints) {
            if (fb == null || fb.getUri() == null) continue;
            ShelfBookPickerItem item = map.get(fb.getUri());
            if (item == null) {
                item = new ShelfBookPickerItem(fb.getUri(), fb.getDisplayTitle(), fb.getFormat(), fb.getReadProgressPercent(), fb.getLastAccessTime());
                map.put(fb.getUri(), item);
            }
            item.shelfIds.add("footprint");
            if (!item.inFootprint) {
                item.inFootprint = true;
                item.shelfNames.add(context.getString(R.string.settings_book_picker_footprint_tab));
            }
        }
        List<ShelfBookPickerItem> list = new ArrayList<>(map.values());
        Collections.sort(list, (o1, o2) -> Long.compare(o2.lastAccessTime, o1.lastAccessTime));
        return list;
    }

    public static void showShelfSelector(Context context, String currentShelfId, OnShelfPickedListener listener) {
        List<Shelf> shelves = ShelfManager.getInstance(context).getAllShelves();
        if (shelves.isEmpty()) {
            Toast.makeText(context, R.string.settings_scope_no_shelves_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        int selectedIndex = 0;
        List<ZReaderSelectionDialog.SelectionItem> selectionItems = new ArrayList<>();
        for (int i = 0; i < shelves.size(); i++) {
            Shelf s = shelves.get(i);
            int bookCount = s.getBookCount();
            String notePreview = s.getShelfNote().getSingleLinePlainText();
            selectionItems.add(new ZReaderSelectionDialog.SelectionItem(
                    s.getName(),
                    notePreview.isEmpty() ? null : notePreview,
                    context.getResources().getQuantityString(R.plurals.settings_shelf_book_count_short, bookCount, bookCount),
                    null
            ));
            if (s.getId().equals(currentShelfId)) {
                selectedIndex = i;
            }
        }

        new ZReaderSelectionDialog.Builder(context)
                .setTitle(R.string.settings_shelf_select_dialog_title)
                .setItemsWithNotes(selectionItems, selectedIndex, (dialog, which, label) -> {
                    Shelf chosen = shelves.get(which);
                    if (listener != null) {
                        listener.onShelfPicked(chosen);
                    }
                    Toast.makeText(context, context.getString(R.string.settings_scope_switched_shelf_toast, chosen.getName()), Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    public static void showBookPicker(Context context, Uri currentBookUri, OnBookPickedListener listener) {
        List<ShelfBookPickerItem> allBooks = loadAllLibraryBooks(context);
        if (allBooks.isEmpty()) {
            Toast.makeText(context, R.string.settings_scope_no_books_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        ZReaderBottomSheetDialog dialog = new ZReaderBottomSheetDialog(context);
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_select_shelf_book, null);
        dialog.setCustomView(dialogView);

        ImageButton btnClose = dialogView.findViewById(R.id.btn_close_picker);
        EditText etSearch = dialogView.findViewById(R.id.et_picker_search);
        ChipGroup chipGroupShelves = dialogView.findViewById(R.id.chip_group_picker_shelves);
        RecyclerView rvBooks = dialogView.findViewById(R.id.rv_picker_books);
        View layoutEmpty = dialogView.findViewById(R.id.layout_picker_empty);

        if (btnClose != null) {
            btnClose.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        if (etSearch != null) {
            float density = context.getResources().getDisplayMetrics().density;
            GradientDrawable searchBg = new GradientDrawable();
            searchBg.setColor(palette.surfaceBg);
            searchBg.setCornerRadius(8 * density);
            searchBg.setStroke((int) (1 * density), palette.divider);
            etSearch.setBackground(searchBg);
            etSearch.setTextColor(palette.primaryText);
            etSearch.setHintTextColor(palette.textMuted);
        }

        rvBooks.setLayoutManager(new LinearLayoutManager(context));
        PickerBookAdapter adapter = new PickerBookAdapter(context, allBooks, currentBookUri, item -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onBookPicked(item);
            }
        });
        rvBooks.setAdapter(adapter);

        Chip chipAll = new Chip(context);
        chipAll.setText(context.getString(R.string.settings_book_picker_chip_all, allBooks.size()));
        chipAll.setCheckable(true);
        chipAll.setChecked(true);
        chipGroupShelves.addView(chipAll);

        List<Shelf> shelves = ShelfManager.getInstance(context).getAllShelves();
        for (Shelf s : shelves) {
            Chip c = new Chip(context);
            c.setText(context.getString(R.string.settings_book_picker_chip_shelf, s.getName(), s.getBookCount()));
            c.setCheckable(true);
            c.setTag(s.getId());
            chipGroupShelves.addView(c);
        }

        int footprintCount = FootprintManager.getInstance(context).getFootprintCount();
        if (footprintCount > 0) {
            Chip c = new Chip(context);
            c.setText(context.getString(R.string.settings_book_picker_chip_footprint, footprintCount));
            c.setCheckable(true);
            c.setTag("footprint");
            chipGroupShelves.addView(c);
        }

        chipGroupShelves.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                chipAll.setChecked(true);
                return;
            }
            int checkedId = checkedIds.get(0);
            Chip selectedChip = group.findViewById(checkedId);
            String selectedShelfId = (selectedChip != null && selectedChip.getTag() != null)
                    ? (String) selectedChip.getTag() : null;

            filterPickerBooks(allBooks, etSearch.getText().toString(), selectedShelfId, adapter, layoutEmpty, rvBooks);
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                int checkedId = chipGroupShelves.getCheckedChipId();
                Chip selectedChip = chipGroupShelves.findViewById(checkedId);
                String selectedShelfId = (selectedChip != null && selectedChip.getTag() != null)
                        ? (String) selectedChip.getTag() : null;
                filterPickerBooks(allBooks, s != null ? s.toString() : "", selectedShelfId, adapter, layoutEmpty, rvBooks);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        dialog.show();
    }

    private static void filterPickerBooks(List<ShelfBookPickerItem> allBooks, String query, String shelfId,
                                          PickerBookAdapter adapter, View layoutEmpty, RecyclerView rvBooks) {
        String q = query != null ? query.trim().toLowerCase(Locale.getDefault()) : "";
        List<ShelfBookPickerItem> filtered = new ArrayList<>();
        for (ShelfBookPickerItem b : allBooks) {
            boolean matchesQuery = q.isEmpty() || b.title.toLowerCase(Locale.getDefault()).contains(q);
            boolean matchesShelf = shelfId == null || b.shelfIds.contains(shelfId);
            if (matchesQuery && matchesShelf) {
                filtered.add(b);
            }
        }
        adapter.setItems(filtered);
        if (filtered.isEmpty()) {
            layoutEmpty.setVisibility(View.VISIBLE);
            rvBooks.setVisibility(View.GONE);
        } else {
            layoutEmpty.setVisibility(View.GONE);
            rvBooks.setVisibility(View.VISIBLE);
        }
    }

    private static String formatTimeAgo(Context context, long time) {
        long diff = System.currentTimeMillis() - time;
        if (diff < 60 * 1000) return context.getString(R.string.time_ago_just_now);
        if (diff < 60 * 60 * 1000) {
            int mins = (int) (diff / (60 * 1000));
            return context.getResources().getQuantityString(R.plurals.time_ago_minutes, mins, mins);
        }
        if (diff < 24 * 60 * 60 * 1000) {
            int hours = (int) (diff / (60 * 60 * 1000));
            return context.getResources().getQuantityString(R.plurals.time_ago_hours, hours, hours);
        }
        if (diff < 7 * 24 * 60 * 60 * 1000) {
            int days = (int) (diff / (24 * 60 * 60 * 1000));
            return context.getResources().getQuantityString(R.plurals.time_ago_days, days, days);
        }
        return context.getString(R.string.time_ago_earlier);
    }

    private static int dpToPx(Context context, float dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static class PickerBookAdapter extends RecyclerView.Adapter<PickerBookAdapter.ViewHolder> {
        private final Context context;
        private List<ShelfBookPickerItem> items;
        private final Uri currentBookUri;
        private final OnBookPickedListener listener;

        PickerBookAdapter(Context context, List<ShelfBookPickerItem> items, Uri currentBookUri, OnBookPickedListener listener) {
            this.context = context;
            this.items = items;
            this.currentBookUri = currentBookUri;
            this.listener = listener;
        }

        void setItems(List<ShelfBookPickerItem> newItems) {
            this.items = newItems;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_shelf_book_picker, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ShelfBookPickerItem item = items.get(position);
            holder.tvTitle.setText(item.title);
            holder.tvFormat.setText(item.format != null ? item.format.toUpperCase(Locale.ROOT) : "TXT");

            if (!item.shelfNames.isEmpty()) {
                holder.tvShelf.setVisibility(View.VISIBLE);
                holder.tvShelf.setText(item.shelfNames.get(0));
            } else {
                holder.tvShelf.setVisibility(View.GONE);
            }

            if (item.progressPercent > 0) {
                holder.tvProgress.setText(context.getString(R.string.settings_book_picker_progress_read, item.progressPercent));
            } else {
                holder.tvProgress.setText(R.string.settings_book_picker_progress_unread);
            }
            holder.pbProgress.setProgress(item.progressPercent);
            holder.tvTime.setText(context.getString(R.string.settings_book_picker_time_prefix, formatTimeAgo(context, item.lastAccessTime)));

            boolean isCurrent = currentBookUri != null && item.uri.equals(currentBookUri.toString());
            if (isCurrent) {
                holder.layoutSelected.setVisibility(View.VISIBLE);
                holder.ivChevron.setVisibility(View.GONE);
                holder.cardItem.setStrokeColor(Color.parseColor("#4A6572"));
                holder.cardItem.setStrokeWidth(dpToPx(context, 1.5f));
            } else {
                holder.layoutSelected.setVisibility(View.GONE);
                holder.ivChevron.setVisibility(View.VISIBLE);
                holder.cardItem.setStrokeColor(Color.parseColor("#E2E8F0"));
                holder.cardItem.setStrokeWidth(dpToPx(context, 1));
            }

            holder.itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onBookPicked(item);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final MaterialCardView cardItem;
            final MaterialCardView cardCover;
            final TextView tvFormat;
            final TextView tvTitle;
            final TextView tvShelf;
            final TextView tvProgress;
            final ProgressBar pbProgress;
            final TextView tvTime;
            final View layoutSelected;
            final View ivChevron;

            ViewHolder(View itemView) {
                super(itemView);
                cardItem = itemView.findViewById(R.id.card_picker_item);
                cardCover = itemView.findViewById(R.id.card_picker_book_cover);
                tvTitle = itemView.findViewById(R.id.tv_picker_book_title);
                tvFormat = itemView.findViewById(R.id.tv_picker_book_format);
                tvShelf = itemView.findViewById(R.id.tv_picker_book_shelf);
                tvProgress = itemView.findViewById(R.id.tv_picker_book_progress);
                tvTime = itemView.findViewById(R.id.tv_picker_book_time);
                pbProgress = itemView.findViewById(R.id.pb_picker_book_progress);
                layoutSelected = itemView.findViewById(R.id.layout_picker_selected_indicator);
                ivChevron = itemView.findViewById(R.id.iv_picker_chevron);
            }
        }
    }
}
