package io.github.lecret4.zreader.shelf.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantBadgeView;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantHelper;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.AO3BindInfo;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.view.ShelfProgressLineView;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * ZReader v3.0 书架主列表单本书籍卡片适配器 (ShelfBookItemAdapter)
 * 依照 v3_ui_prototype.html 规格高保真排版呈现：
 * 包含雅致微立图书脊封面、标题、相对时间、阅读锚点章节、阅读进度与所属书架胶囊标签
 */
public class ShelfBookItemAdapter extends RecyclerView.Adapter<ShelfBookItemAdapter.BookViewHolder> {

    public interface OnBookActionListener {
        void onBookClick(ShelfBook book, Shelf shelf);
        void onBookLongClick(ShelfBook book, Shelf shelf);
    }

    private final Context context;
    private final List<BookItemModel> bookItems = new ArrayList<>();
    private OnBookActionListener actionListener;
    private ThemePalette themePalette;

    // 复用时间格式化器与 Date 对象，彻底消除滚动期间的 GC 抖动
    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT_HOLDER =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("MM-dd", Locale.getDefault()));
    private static final ThreadLocal<Date> REUSABLE_DATE_HOLDER =
            ThreadLocal.withInitial(Date::new);

    // 主题 ColorStateList 缓存，避免每次 bind 重复生成堆对象
    private ColorStateList cachedSurfaceTint;
    private int lastSurfaceBgColor = 0;

    public void setThemePalette(ThemePalette themePalette) {
        if (this.themePalette == themePalette) {
            return;
        }
        this.themePalette = themePalette;
        this.cachedSurfaceTint = null;
        notifyDataSetChanged();
    }

    public static class BookItemModel {
        public final ShelfBook book;
        public final Shelf shelf;

        // 快照展示关键属性，避免后台单例中的 ShelfBook 实例被原地修改后 DiffUtil areContentsTheSame 误判相等
        public final String bookUri;
        public final String displayName;
        public final String ao3Title;
        public final String ao3Author;
        public final Ao3Rating ao3Rating;
        public final String ao3Category;
        public final Ao3WorkItem.WarningType ao3Warning;
        public final boolean ao3Completed;
        public final long lastAccessTime;
        public final int readProgressPercent;
        public final String shelfId;
        public final String shelfName;

        public BookItemModel(ShelfBook book, Shelf shelf, Context context) {
            this.book = book;
            this.shelf = shelf;
            if (book != null) {
                this.bookUri = book.getUri();
                this.displayName = book.getDisplayName();
                this.ao3Title = book.getAo3Title();
                this.ao3Author = book.getAo3Author();
                this.ao3Rating = book.getAo3Rating();
                this.ao3Category = book.getAo3Category();
                this.ao3Warning = book.getAo3Warning();
                this.ao3Completed = book.isAo3Completed();
                this.lastAccessTime = book.getLastAccessTime();

                int progress = 0;
                if (context != null && book.getUri() != null) {
                    ReadingProgress rp = ReadingProgressManager.getInstance(context).getProgress(book.getUri());
                    progress = (rp != null) ? rp.getProgressPercent() : book.getReadProgressPercent();
                } else {
                    progress = book.getReadProgressPercent();
                }
                this.readProgressPercent = progress;
            } else {
                this.bookUri = null;
                this.displayName = "";
                this.ao3Title = null;
                this.ao3Author = null;
                this.ao3Rating = Ao3Rating.NOT_RATED;
                this.ao3Category = null;
                this.ao3Warning = Ao3WorkItem.WarningType.NONE;
                this.ao3Completed = false;
                this.lastAccessTime = 0L;
                this.readProgressPercent = 0;
            }

            if (shelf != null) {
                this.shelfId = shelf.getId();
                this.shelfName = shelf.getName();
            } else {
                this.shelfId = null;
                this.shelfName = null;
            }
        }

        public BookItemModel(ShelfBook book, Shelf shelf) {
            this(book, shelf, null);
        }
    }

    public ShelfBookItemAdapter(Context context) {
        this.context = context;
    }

    public void setActionListener(OnBookActionListener listener) {
        this.actionListener = listener;
    }

    /**
     * 高性能增量数据集更新 (基于 DiffUtil，保持丝滑动画与零闪烁)
     */
    public void setItems(List<BookItemModel> items) {
        if (items == null) {
            bookItems.clear();
            notifyDataSetChanged();
            return;
        }
        if (bookItems.isEmpty()) {
            bookItems.addAll(items);
            notifyDataSetChanged();
            return;
        }
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new ShelfBookDiffCallback(this.bookItems, items));
        this.bookItems.clear();
        this.bookItems.addAll(items);
        diffResult.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public BookViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_shelf_book_v3, parent, false);
        return new BookViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BookViewHolder holder, int position) {
        BookItemModel item = bookItems.get(position);
        ShelfBook book = item.book;
        Shelf shelf = item.shelf;

        final String bookUri = book.getUri();
        holder.boundUri = bookUri;

        ThemePalette palette = (themePalette != null) ? themePalette : ThemeManager.getInstance(context).getAppPalette();
        float density = context.getResources().getDisplayMetrics().density;

        String defaultUnknown = "Unknown";
        String displayTitle;
        String authorName;

        boolean isAo3 = book.isAo3Work();
        if (isAo3) {
            String ao3Title = book.getAo3Title();
            String ao3Author = book.getAo3Author();

            displayTitle = (ao3Title != null && !ao3Title.isEmpty()) ? ao3Title : book.getDisplayName();
            authorName = (ao3Author != null && !ao3Author.isEmpty()) ? ao3Author : defaultUnknown;

            // 若元数据尚未完整解析（标题、作者或四象限属性缺失），启动异步懒加载（零阻塞主线程，支撑大量作品流畅滚动）
            boolean needAsyncLoad = (ao3Title == null || ao3Author == null
                    || book.getAo3Rating() == Ao3Rating.NOT_RATED
                    || (book.getAo3Category() == null || book.getAo3Category().isEmpty()));
            if (needAsyncLoad) {
                Ao3Utils.loadMetadataAsync(book.resolveLocalFile(), metadata -> {
                    if (metadata != null && metadata.isValid()) {
                        book.applyMetadata(metadata);
                        // 异步持久化回写到本地 JSON，杜绝冷启动后重复读盘与重解
                        ShelfManager.getInstance(context).saveToStorageAsync();
                        // 确保 ViewHolder 复用未被换走
                        if (Objects.equals(holder.boundUri, bookUri)) {
                            holder.tvBookTitle.setText(book.getDisplayTitle());
                            if (!metadata.author.isEmpty()) {
                                holder.tvBookChapter.setText(metadata.author);
                            }
                            if (holder.quadrantBadge != null && palette != null) {
                                holder.quadrantBadge.setMetadata(
                                        book.getAo3Rating(),
                                        book.getAo3Category(),
                                        book.getAo3Warning(),
                                        book.isAo3Completed(),
                                        palette
                                );
                            }
                        }
                    }
                });
            }
        } else {
            // 非 AO3 作品：老方法
            displayTitle = book.getDisplayName();
            authorName = defaultUnknown;
        }

        holder.tvBookTitle.setText(displayTitle);

        // 主题色彩适配
        if (palette != null) {
            holder.tvBookTitle.setTextColor(palette.primaryText);
            holder.tvBookTime.setTextColor(palette.textSecondary);
            holder.tvBookChapter.setTextColor(palette.textSecondary);
            holder.tvBookProgress.setTextColor(palette.accent);
            holder.tvBookShelfTag.setTextColor(palette.textSecondary);

            // 复用 ColorStateList，避免滚动时频繁 new 产生 GC 压力
            if (cachedSurfaceTint == null || lastSurfaceBgColor != palette.surfaceBg) {
                lastSurfaceBgColor = palette.surfaceBg;
                cachedSurfaceTint = ColorStateList.valueOf(palette.surfaceBg);
            }
            holder.tvBookShelfTag.setBackgroundTintList(cachedSurfaceTint);

            if (holder.dividerBookItem != null) {
                holder.dividerBookItem.setBackgroundColor(palette.divider);
            }
        }

        // 精准阅读进度与极速实线进度条 (单 View 纯 Canvas 重绘，零 requestLayout 布局抖动)
        ReadingProgress progress = (context != null && book.getUri() != null)
                ? ReadingProgressManager.getInstance(context).getProgress(book.getUri())
                : null;
        int progressPercent = (progress != null) ? progress.getProgressPercent() : item.readProgressPercent;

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

        // 1. AO3 风格四象限微徽章 (单 View 纯 Canvas 极速绘制)
        if (holder.quadrantBadge != null && palette != null) {
            if (isAo3) {
                holder.quadrantBadge.setMetadata(
                        book.getAo3Rating(),
                        book.getAo3Category(),
                        book.getAo3Warning(),
                        book.isAo3Completed(),
                        palette
                );
            } else {
                // 非 AO3 普通作品：以中性未评状态兜底
                holder.quadrantBadge.setMetadata(
                        Ao3Rating.NOT_RATED,
                        null,
                        Ao3WorkItem.WarningType.NONE,
                        progressPercent >= 100,
                        palette
                );
            }
        }

        // 2. 最近访问相对时间
        long accessTime = item.lastAccessTime;
        if (accessTime <= 0) accessTime = book.getLastAccessTime();
        if (accessTime <= 0) accessTime = book.getAddTime();
        holder.tvBookTime.setText(formatRelativeTime(holder.itemView.getContext(), accessTime));

        // 3. 最新章节与作者名 (副标题)
        holder.tvBookChapter.setText(authorName);

        // 4. 所属分类标签
        String shelfName = item.shelfName;
        if (shelfName == null || shelfName.isEmpty()) {
            shelfName = (shelf != null) ? shelf.getName() : null;
        }
        if (shelfName == null || shelfName.isEmpty()) {
            Shelf resolvedShelf = ShelfManager.getInstance(context).getShelfForBook(book.getUri());
            shelfName = (resolvedShelf != null) ? resolvedShelf.getName() : Shelf.getDefaultShelfName(holder.itemView.getContext());
        }
        holder.tvBookShelfTag.setText(shelfName);

        // 点击与长按事件：赋予与“磁贴矩阵”一致的微物理缩放 (0.965x) 与 accent 描边高亮
        final ThemePalette currentP = (palette != null) ? palette : ThemePalette.getDefault();
        TouchEffectHelper.bindRoundedCardTile(
                holder.itemView,
                currentP.cardBg,
                currentP.divider,
                currentP.accent,
                12f,
                v -> {
                    if (actionListener != null) {
                        actionListener.onBookClick(book, shelf);
                    }
                },
                v -> {
                    if (actionListener != null) {
                        actionListener.onBookLongClick(book, shelf);
                    }
                    return true;
                });
    }

    @Override
    public int getItemCount() {
        return bookItems.size();
    }

    public static class BookViewHolder extends RecyclerView.ViewHolder {
        String boundUri;
        Ao3QuadrantBadgeView quadrantBadge;
        TextView tvBookTitle;
        TextView tvBookTime;
        TextView tvBookChapter;
        TextView tvBookProgress;
        ShelfProgressLineView shelfProgressLine;
        TextView tvBookShelfTag;
        View dividerBookItem;

        public BookViewHolder(@NonNull View itemView) {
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

    private static String formatRelativeTime(Context context, long timestamp) {
        return io.github.lecret4.zreader.shelf.FootprintActionHelper.formatRelativeTimeText(timestamp).resolve(context);
    }

    private static class ShelfBookDiffCallback extends DiffUtil.Callback {
        private final List<BookItemModel> oldList;
        private final List<BookItemModel> newList;

        ShelfBookDiffCallback(List<BookItemModel> oldList, List<BookItemModel> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }

        @Override
        public int getOldListSize() {
            return oldList != null ? oldList.size() : 0;
        }

        @Override
        public int getNewListSize() {
            return newList != null ? newList.size() : 0;
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            BookItemModel oldItem = oldList.get(oldItemPosition);
            BookItemModel newItem = newList.get(newItemPosition);
            if (oldItem == null || newItem == null) {
                return false;
            }
            if (oldItem.bookUri != null && newItem.bookUri != null) {
                return Objects.equals(oldItem.bookUri, newItem.bookUri);
            }
            if (oldItem.book != null && newItem.book != null) {
                return Objects.equals(oldItem.book.getUri(), newItem.book.getUri());
            }
            return false;
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            BookItemModel oldItem = oldList.get(oldItemPosition);
            BookItemModel newItem = newList.get(newItemPosition);
            if (oldItem == null || newItem == null) return false;

            boolean shelfSame = Objects.equals(oldItem.shelfId, newItem.shelfId)
                    && Objects.equals(oldItem.shelfName, newItem.shelfName);

            return shelfSame
                    && Objects.equals(oldItem.displayName, newItem.displayName)
                    && Objects.equals(oldItem.ao3Title, newItem.ao3Title)
                    && Objects.equals(oldItem.ao3Author, newItem.ao3Author)
                    && oldItem.ao3Rating == newItem.ao3Rating
                    && Objects.equals(oldItem.ao3Category, newItem.ao3Category)
                    && oldItem.ao3Warning == newItem.ao3Warning
                    && oldItem.ao3Completed == newItem.ao3Completed
                    && oldItem.lastAccessTime == newItem.lastAccessTime
                    && oldItem.readProgressPercent == newItem.readProgressPercent;
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
