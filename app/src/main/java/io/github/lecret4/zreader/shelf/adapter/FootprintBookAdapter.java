package io.github.lecret4.zreader.shelf.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantBadgeView;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.FootprintActionHelper;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.view.ShelfProgressLineView;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 全部足迹列表适配器 (FootprintBookAdapter)
 * 复用书架卡片布局 (item_shelf_book_v3) 与四象限徽章/进度条样式，
 * 支持同时展示在架与未在架的最近阅读作品。
 */
public class FootprintBookAdapter extends RecyclerView.Adapter<FootprintBookAdapter.FootprintViewHolder> {

    public interface OnFootprintActionListener {
        void onFootprintClick(@NonNull FootprintBook footprint);
        void onFootprintLongClick(@NonNull FootprintBook footprint);
    }

    private final Context context;
    private final List<FootprintItemModel> items = new ArrayList<>();
    private final Set<String> attemptedMetadataUris = new HashSet<>();
    private OnFootprintActionListener actionListener;
    private ThemePalette themePalette;

    private ColorStateList cachedSurfaceTint;
    private int lastSurfaceBgColor = 0;

    public static class FootprintItemModel {
        public final FootprintBook footprint;
        @Nullable
        public final ShelfBook shelfBook;
        public final String uri;
        public final String displayTitle;
        public final String ao3Author;
        public final Ao3Rating ao3Rating;
        public final String ao3Category;
        public final Ao3WorkItem.WarningType ao3Warning;
        public final boolean ao3Completed;
        public final boolean isAo3;
        public final long lastAccessTime;
        public final int readProgressPercent;
        public final String shelfTag;

        public FootprintItemModel(@NonNull FootprintBook footprint, @Nullable ShelfBook shelfBook, @NonNull Context context) {
            this.footprint = footprint;
            this.shelfBook = shelfBook;
            this.uri = footprint.getUri();
            this.lastAccessTime = footprint.getLastAccessTime();

            ShelfManager sm = ShelfManager.getInstance(context);
            if (shelfBook != null) {
                this.isAo3 = shelfBook.isAo3Work();
                this.displayTitle = shelfBook.getDisplayTitle();
                this.ao3Author = shelfBook.getAo3Author();
                this.ao3Rating = shelfBook.getAo3Rating();
                this.ao3Category = shelfBook.getAo3Category();
                this.ao3Warning = shelfBook.getAo3Warning();
                this.ao3Completed = shelfBook.isAo3Completed();

                Shelf shelf = sm.getShelfForBook(shelfBook.getUri());
                this.shelfTag = (shelf != null) ? shelf.getName() : Shelf.getDefaultShelfName(context);
            } else {
                this.isAo3 = footprint.isAo3WorkCachedOnly();
                this.displayTitle = footprint.getDisplayTitle();
                this.ao3Author = footprint.getAo3Author();
                this.ao3Rating = footprint.getAo3Rating();
                this.ao3Category = footprint.getAo3Category();
                this.ao3Warning = footprint.getAo3Warning();
                this.ao3Completed = footprint.isAo3Completed();
                this.shelfTag = context.getString(R.string.shelf_tag_unshelved);
            }

            String progressKey = (shelfBook != null && shelfBook.getUri() != null) ? shelfBook.getUri() : footprint.getUri();
            ReadingProgressManager rpm = ReadingProgressManager.getInstance(context);
            ReadingProgress rp = (progressKey != null) ? rpm.getProgress(progressKey) : null;
            if (rp == null && progressKey != null) {
                String normKey = FootprintManager.normalizeUriKey(progressKey);
                if (!normKey.isEmpty() && !normKey.equals(progressKey)) {
                    rp = rpm.getProgress(normKey);
                }
            }
            if (rp != null) {
                this.readProgressPercent = rp.getProgressPercent();
            } else if (shelfBook != null) {
                this.readProgressPercent = Math.max(shelfBook.getReadProgressPercent(), footprint.getReadProgressPercent());
            } else {
                this.readProgressPercent = footprint.getReadProgressPercent();
            }
        }
    }

    public FootprintBookAdapter(@NonNull Context context) {
        this.context = context;
    }

    public void setThemePalette(@Nullable ThemePalette themePalette) {
        if (this.themePalette == themePalette) {
            return;
        }
        this.themePalette = themePalette;
        this.cachedSurfaceTint = null;
        notifyDataSetChanged();
    }

    public void setActionListener(@Nullable OnFootprintActionListener listener) {
        this.actionListener = listener;
    }

    public void setItems(@Nullable List<FootprintItemModel> newItems) {
        if (newItems == null) {
            items.clear();
            notifyDataSetChanged();
            return;
        }
        if (items.isEmpty()) {
            items.addAll(newItems);
            notifyDataSetChanged();
            return;
        }
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new FootprintDiffCallback(this.items, newItems));
        this.items.clear();
        this.items.addAll(newItems);
        diffResult.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public FootprintViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_shelf_book_v3, parent, false);
        return new FootprintViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FootprintViewHolder holder, int position) {
        FootprintItemModel item = items.get(position);
        FootprintBook footprint = item.footprint;
        ShelfBook shelfBook = item.shelfBook;

        final String bookUri = footprint.getUri();
        holder.boundUri = bookUri;

        ThemePalette palette = (themePalette != null) ? themePalette : ThemeManager.getInstance(context).getAppPalette();
        float density = context.getResources().getDisplayMetrics().density;

        String defaultUnknown = "Unknown";
        String displayTitle = item.displayTitle;
        String authorName = (item.isAo3 && item.ao3Author != null && !item.ao3Author.isEmpty())
                ? item.ao3Author
                : defaultUnknown;

        if ((item.isAo3 || footprint.isHtmlFormat()) && shelfBook == null) {
            boolean needAsyncLoad = (footprint.getAo3Title() == null
                    || footprint.getAo3Author() == null
                    || footprint.getAo3Rating() == Ao3Rating.NOT_RATED
                    || footprint.getAo3Category().isEmpty());
            if (needAsyncLoad && bookUri != null && attemptedMetadataUris.add(bookUri)) {
                Ao3Utils.loadMetadataAsync(footprint.resolveLocalFile(), metadata -> {
                    if (metadata != null && metadata.isValid()) {
                        footprint.applyMetadata(metadata);
                        FootprintManager.getInstance(context).saveToStorageAsync();
                        if (Objects.equals(holder.boundUri, bookUri)) {
                            holder.tvBookTitle.setText(footprint.getDisplayTitle());
                            if (!metadata.author.isEmpty()) {
                                holder.tvBookChapter.setText(metadata.author);
                            }
                            if (holder.quadrantBadge != null && palette != null) {
                                holder.quadrantBadge.setMetadata(
                                        footprint.getAo3Rating(),
                                        footprint.getAo3Category(),
                                        footprint.getAo3Warning(),
                                        footprint.isAo3Completed(),
                                        palette
                                );
                            }
                        }
                    }
                });
            }
        } else if (item.isAo3 && shelfBook != null) {
            boolean needAsyncLoad = (shelfBook.getAo3Title() == null
                    || shelfBook.getAo3Author() == null
                    || shelfBook.getAo3Rating() == Ao3Rating.NOT_RATED
                    || shelfBook.getAo3Category().isEmpty());
            if (needAsyncLoad) {
                Ao3Utils.loadMetadataAsync(shelfBook.resolveLocalFile(), metadata -> {
                    if (metadata != null && metadata.isValid()) {
                        shelfBook.applyMetadata(metadata);
                        ShelfManager.getInstance(context).saveToStorageAsync();
                        if (Objects.equals(holder.boundUri, bookUri)) {
                            holder.tvBookTitle.setText(footprint.getDisplayTitle());
                            if (!metadata.author.isEmpty()) {
                                holder.tvBookChapter.setText(metadata.author);
                            }
                            if (holder.quadrantBadge != null && palette != null) {
                                holder.quadrantBadge.setMetadata(
                                        shelfBook.getAo3Rating(),
                                        shelfBook.getAo3Category(),
                                        shelfBook.getAo3Warning(),
                                        shelfBook.isAo3Completed(),
                                        palette
                                );
                            }
                        }
                    }
                });
            }
        }

        holder.tvBookTitle.setText(displayTitle);
        holder.tvBookChapter.setText(authorName);
        holder.tvBookTime.setText(FootprintActionHelper.formatRelativeTimeText(item.lastAccessTime).resolve(holder.itemView.getContext()));
        holder.tvBookShelfTag.setText(item.shelfTag);

        if (palette != null) {
            holder.tvBookTitle.setTextColor(palette.primaryText);
            holder.tvBookTime.setTextColor(palette.textSecondary);
            holder.tvBookChapter.setTextColor(palette.textSecondary);
            holder.tvBookProgress.setTextColor(palette.accent);
            holder.tvBookShelfTag.setTextColor(palette.textSecondary);

            if (cachedSurfaceTint == null || lastSurfaceBgColor != palette.surfaceBg) {
                lastSurfaceBgColor = palette.surfaceBg;
                cachedSurfaceTint = ColorStateList.valueOf(palette.surfaceBg);
            }
            holder.tvBookShelfTag.setBackgroundTintList(cachedSurfaceTint);

            if (holder.dividerBookItem != null) {
                holder.dividerBookItem.setBackgroundColor(palette.divider);
            }
        }

        int progressPercent = item.readProgressPercent;
        if (progressPercent > 0) {
            holder.tvBookProgress.setText(holder.itemView.getContext().getString(R.string.shelf_progress_read_percent, progressPercent));
            if (holder.shelfProgressLine != null) {
                holder.shelfProgressLine.setProgress(progressPercent);
                if (palette != null) {
                    holder.shelfProgressLine.setLineColor(palette.accent);
                }
            }
        } else {
            holder.tvBookProgress.setText(holder.itemView.getContext().getString(R.string.shelf_progress_not_started));
            if (holder.shelfProgressLine != null) {
                holder.shelfProgressLine.setProgress(0);
            }
        }

        if (holder.quadrantBadge != null && palette != null) {
            if (item.isAo3) {
                holder.quadrantBadge.setMetadata(
                        item.ao3Rating,
                        item.ao3Category,
                        item.ao3Warning,
                        item.ao3Completed,
                        palette
                );
            } else {
                holder.quadrantBadge.setMetadata(
                        Ao3Rating.NOT_RATED,
                        null,
                        Ao3WorkItem.WarningType.NONE,
                        progressPercent >= 100,
                        palette
                );
            }
        }

        final ThemePalette currentP = (palette != null) ? palette : ThemePalette.getDefault();
        TouchEffectHelper.bindRoundedCardTile(
                holder.itemView,
                currentP.cardBg,
                currentP.divider,
                currentP.accent,
                12f,
                v -> {
                    if (actionListener != null) {
                        actionListener.onFootprintClick(footprint);
                    }
                },
                v -> {
                    if (actionListener != null) {
                        actionListener.onFootprintLongClick(footprint);
                    }
                    return true;
                });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class FootprintViewHolder extends RecyclerView.ViewHolder {
        String boundUri;
        Ao3QuadrantBadgeView quadrantBadge;
        TextView tvBookTitle;
        TextView tvBookTime;
        TextView tvBookChapter;
        TextView tvBookProgress;
        ShelfProgressLineView shelfProgressLine;
        TextView tvBookShelfTag;
        View dividerBookItem;

        public FootprintViewHolder(@NonNull View itemView) {
            super(itemView);
            quadrantBadge = itemView.findViewById(R.id.ao3_status_quadrant_badge);
            tvBookTitle = itemView.findViewById(R.id.tv_book_title);
            tvBookTime = itemView.findViewById(R.id.tv_book_time);
            tvBookChapter = itemView.findViewById(R.id.tv_book_chapter);
            tvBookProgress = itemView.findViewById(R.id.tv_book_progress);
            shelfProgressLine = itemView.findViewById(R.id.view_shelf_progress_line);
            tvBookShelfTag = itemView.findViewById(R.id.tv_book_shelf_tag);
            dividerBookItem = itemView.findViewById(R.id.divider_book_item);
        }
    }

    private static class FootprintDiffCallback extends DiffUtil.Callback {
        private final List<FootprintItemModel> oldList;
        private final List<FootprintItemModel> newList;

        FootprintDiffCallback(List<FootprintItemModel> oldList, List<FootprintItemModel> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }

        @Override
        public int getOldListSize() {
            return oldList.size();
        }

        @Override
        public int getNewListSize() {
            return newList.size();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            FootprintItemModel oldItem = oldList.get(oldItemPosition);
            FootprintItemModel newItem = newList.get(newItemPosition);
            return Objects.equals(oldItem.uri, newItem.uri);
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            FootprintItemModel o = oldList.get(oldItemPosition);
            FootprintItemModel n = newList.get(newItemPosition);
            return o.isAo3 == n.isAo3
                    && Objects.equals(o.displayTitle, n.displayTitle)
                    && Objects.equals(o.ao3Author, n.ao3Author)
                    && o.ao3Rating == n.ao3Rating
                    && Objects.equals(o.ao3Category, n.ao3Category)
                    && o.ao3Warning == n.ao3Warning
                    && o.ao3Completed == n.ao3Completed
                    && o.lastAccessTime == n.lastAccessTime
                    && o.readProgressPercent == n.readProgressPercent
                    && Objects.equals(o.shelfTag, n.shelfTag);
        }
    }
}
