package io.github.lecret4.zreader.reader.adapter;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.data.Chapter;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 抽屉中极简美学时间轴目录列表适配器 (DrawerCatalogAdapter)
 * 复刻 reader_drawer_v4.html:
 * - 01/02 暗淡序号垂直严格居中
 * - 舒适章节字号与排版
 * - “在读”高亮药丸与选中行弱底色
 */
public class DrawerCatalogAdapter extends RecyclerView.Adapter<DrawerCatalogAdapter.ChapterViewHolder> {

    public interface OnChapterClickListener {
        void onChapterClick(int index, Chapter chapter);
    }

    private List<Chapter> chapters;
    private int currentChapterIndex;
    private final OnChapterClickListener listener;

    private int accentColor = 0xFF3E5F75;
    private int accentSubtleColor = 0x1F3E5F75;
    private int textBodyColor = 0xFF3D3730;
    private int textLightColor = 0xFFA8A094;

    public DrawerCatalogAdapter(List<Chapter> chapters, int currentChapterIndex, OnChapterClickListener listener) {
        this.chapters = (chapters != null) ? chapters : Collections.emptyList();
        this.currentChapterIndex = currentChapterIndex;
        this.listener = listener;
    }

    public void setChapters(List<Chapter> chapters, int currentChapterIndex) {
        this.chapters = (chapters != null) ? chapters : Collections.emptyList();
        this.currentChapterIndex = currentChapterIndex;
        notifyDataSetChanged();
    }

    public void setCurrentChapterIndex(int index) {
        if (this.currentChapterIndex != index) {
            int old = this.currentChapterIndex;
            this.currentChapterIndex = index;
            if (old >= 0 && old < chapters.size()) notifyItemChanged(old);
            if (index >= 0 && index < chapters.size()) notifyItemChanged(index);
        }
    }

    public void setPalette(int accentColor, int accentSubtleColor, int textBodyColor, int textLightColor) {
        this.accentColor = accentColor;
        this.accentSubtleColor = accentSubtleColor;
        this.textBodyColor = textBodyColor;
        this.textLightColor = textLightColor;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ChapterViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_drawer_catalog_chapter, parent, false);
        return new ChapterViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ChapterViewHolder holder, int position) {
        Chapter chapter = chapters.get(position);
        holder.tvNum.setText(String.format(Locale.US, "%02d", position + 1));
        holder.tvNum.setTextColor(textLightColor);

        holder.tvTitle.setText(chapter != null ? chapter.getTitle() : "");

        boolean isCurrent = (position == currentChapterIndex);
        if (isCurrent) {
            holder.tvTitle.setTextColor(accentColor);
            holder.tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            holder.tvReadingNow.setVisibility(View.VISIBLE);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dpToPx(holder.itemView, 4));
            badgeBg.setColor(accentColor);
            holder.tvReadingNow.setBackground(badgeBg);

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setCornerRadius(dpToPx(holder.itemView, 8));
            rowBg.setColor(accentSubtleColor);
            holder.itemView.setBackground(rowBg);
        } else {
            holder.tvTitle.setTextColor(textBodyColor);
            holder.tvTitle.setTypeface(Typeface.DEFAULT);
            holder.tvReadingNow.setVisibility(View.GONE);
            holder.itemView.setBackground(null);
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null && pos < chapters.size()) {
                listener.onChapterClick(pos, chapters.get(pos));
            }
        });
    }

    @Override
    public int getItemCount() {
        return chapters != null ? chapters.size() : 0;
    }

    private static float dpToPx(View v, float dp) {
        return dp * v.getResources().getDisplayMetrics().density;
    }

    static class ChapterViewHolder extends RecyclerView.ViewHolder {
        final TextView tvNum;
        final TextView tvTitle;
        final TextView tvReadingNow;

        ChapterViewHolder(@NonNull View itemView) {
            super(itemView);
            tvNum = itemView.findViewById(R.id.tv_drawer_chapter_num);
            tvTitle = itemView.findViewById(R.id.tv_drawer_chapter_title);
            tvReadingNow = itemView.findViewById(R.id.tv_drawer_reading_now);
        }
    }
}
