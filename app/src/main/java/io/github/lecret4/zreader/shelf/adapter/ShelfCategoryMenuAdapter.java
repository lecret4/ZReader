package io.github.lecret4.zreader.shelf.adapter;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * ZReader v3.0 左上角书架分类下拉菜单列表适配器
 */
public class ShelfCategoryMenuAdapter extends RecyclerView.Adapter<ShelfCategoryMenuAdapter.CategoryViewHolder> {

    public interface OnCategorySelectListener {
        void onCategorySelected(CategoryItem item);
    }

    public static class CategoryItem {
        public final String id;
        public final String name;
        public final int count;
        public final boolean isSelected;

        public CategoryItem(String id, String name, int count, boolean isSelected) {
            this.id = id;
            this.name = name;
            this.count = count;
            this.isSelected = isSelected;
        }
    }

    private final Context context;
    private final List<CategoryItem> items = new ArrayList<>();
    private OnCategorySelectListener listener;
    private ThemePalette palette;

    public ShelfCategoryMenuAdapter(Context context) {
        this.context = context;
    }

    public void setThemePalette(ThemePalette palette) {
        this.palette = palette;
    }

    public void setListener(OnCategorySelectListener listener) {
        this.listener = listener;
    }

    public void setItems(List<CategoryItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public CategoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_shelf_dropdown_category, parent, false);
        return new CategoryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CategoryViewHolder holder, int position) {
        CategoryItem item = items.get(position);
        holder.tvName.setText(item.name);
        holder.tvCount.setText(String.valueOf(item.count));

        ThemePalette pal = palette != null ? palette : ThemeManager.getInstance(context).resolveAppPalette();
        float density = context.getResources().getDisplayMetrics().density;

        if (item.isSelected) {
            holder.tvName.setTextColor(pal.accent);
            holder.tvName.setTypeface(null, Typeface.BOLD);
        } else {
            holder.tvName.setTextColor(pal.primaryText);
            holder.tvName.setTypeface(null, Typeface.NORMAL);
        }

        holder.tvCount.setTextColor(pal.textSecondary);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(pal.surfaceBg);
        badgeBg.setCornerRadius(6 * density);
        holder.tvCount.setBackground(badgeBg);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onCategorySelected(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class CategoryViewHolder extends RecyclerView.ViewHolder {
        TextView tvName;
        TextView tvCount;

        public CategoryViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_category_name);
            tvCount = itemView.findViewById(R.id.tv_category_count);
        }
    }
}
