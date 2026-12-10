package io.github.lecret4.zreader.settings.helper;

import android.content.Context;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 应用缓存数据辅助与格式化工具类 (AppCacheDataHelper)
 */
public final class AppCacheDataHelper {

    private AppCacheDataHelper() {
    }

    public interface OnAppCacheChangeListener {
        void onAppCacheChanged();
    }

    private static final Set<OnAppCacheChangeListener> listeners = new CopyOnWriteArraySet<>();

    public static void registerChangeListener(@NonNull OnAppCacheChangeListener listener) {
        listeners.add(listener);
    }

    public static void unregisterChangeListener(@NonNull OnAppCacheChangeListener listener) {
        listeners.remove(listener);
    }

    public static void notifyAppCacheChanged() {
        for (OnAppCacheChangeListener listener : listeners) {
            try {
                listener.onAppCacheChanged();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 计算应用占用的总存储字节数（翻译缓存 + 网络响应缓存 + 章节目录缓存 + 在架离线作品 + 未在架孤立文件）
     */
    public static long getTotalStorageBytes(@Nullable Context context) {
        if (context == null) return 0;
        long total = 0;
        IStorageService storage = StorageManager.getInstance(context);
        try {
            total += storage.getTranslationCacheSizeBytes();
        } catch (Exception ignored) {
        }
        try {
            total += storage.getNetworkCacheSizeBytes();
        } catch (Exception ignored) {
        }
        try {
            total += storage.getChapterCacheSizeBytes();
        } catch (Exception ignored) {
        }
        try {
            DownloadedWorksInfo downInfo = getDownloadedWorksInfo(context);
            total += downInfo.totalBytes;
        } catch (Exception ignored) {
        }
        try {
            List<File> orphans = getOrphanWorks(context);
            for (File f : orphans) {
                if (f != null && f.isFile()) {
                    total += f.length();
                }
            }
        } catch (Exception ignored) {
        }
        return total;
    }

    /**
     * 创建符合现代极简规范的小圆角方框 Drawable（小圆角 6~8dp，细线边框，平齐内嵌）
     */
    @NonNull
    public static Drawable createSquareButtonBackground(float density, int cornerRadiusDp, int bgColor, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(cornerRadiusDp * density);
        gd.setColor(bgColor);
        gd.setStroke((int) Math.max(1, density), strokeColor);
        return gd;
    }

    public static class DownloadedWorksInfo {
        public final int count;
        public final long totalBytes;

        public DownloadedWorksInfo(int count, long totalBytes) {
            this.count = count;
            this.totalBytes = totalBytes;
        }
    }

    /**
     * 将字节大小格式化为符合设计规范的文本描述（如 0.1 KB、29 KB、146 MB、15 KB）
     */
    @NonNull
    public static String formatFileSize(long bytes) {
        if (bytes <= 0) {
            return "0 KB";
        }
        if (bytes < 1024) {
            return String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0);
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            if (kb < 10.0) {
                return String.format(Locale.getDefault(), "%.1f KB", kb);
            } else {
                return String.format(Locale.getDefault(), "%.0f KB", kb);
            }
        }
        double mb = kb / 1024.0;
        if (mb < 10.0) {
            return String.format(Locale.getDefault(), "%.1f MB", mb);
        } else {
            return String.format(Locale.getDefault(), "%.0f MB", mb);
        }
    }

    /**
     * 辅助方法：获取单个已在架书籍对应本地文件的字节大小
     */
    public static long getBookFileSize(@Nullable Context context, @Nullable String uriStr) {
        if (uriStr == null || uriStr.trim().isEmpty()) return 0;
        try {
            if (context != null && uriStr.startsWith("content://")) {
                Uri uri = Uri.parse(uriStr);
                try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                        if (sizeIndex != -1) {
                            return cursor.getLong(sizeIndex);
                        }
                    }
                }
            } else {
                String path = uriStr;
                if (path.startsWith("file://")) {
                    path = Uri.parse(path).getPath();
                }
                if (path != null) {
                    File file = new File(path);
                    if (file.exists() && file.isFile()) {
                        return file.length();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /**
     * 统计已加入书架的作品总篇数与磁盘体积
     * 规范：从 ShelfManager（即包含书架信息的 zreader_shelves.json）读取数据，跨书架按 URI 排重，不扫描磁盘历史遗留目录
     */
    @NonNull
    public static DownloadedWorksInfo getDownloadedWorksInfo(@Nullable Context context) {
        if (context == null) {
            return new DownloadedWorksInfo(0, 0);
        }

        ShelfManager shelfManager = ShelfManager.getInstance(context);
        List<Shelf> shelves = shelfManager.getAllShelves();
        Set<String> countedUris = new HashSet<>();
        int count = 0;
        long totalBytes = 0;

        for (Shelf shelf : shelves) {
            if (shelf == null || shelf.getBooks() == null) continue;
            for (ShelfBook book : shelf.getBooks()) {
                if (book != null && book.getUri() != null) {
                    if (countedUris.add(book.getUri())) {
                        count++;
                        totalBytes += getBookFileSize(context, book.getUri());
                    }
                }
            }
        }

        return new DownloadedWorksInfo(count, totalBytes);
    }

    /**
     * 扫描获取所有未收录于任何书架的孤立作品文件
     * 规范：仅采用 FileUtils.getWorksDirectory(context) 扫描，利用 ShelfManager.isFileInAnyShelf() 严谨排重
     */
    @NonNull
    public static List<File> getOrphanWorks(@Nullable Context context) {
        List<File> orphanList = new ArrayList<>();
        if (context == null) return orphanList;

        File worksDir = StorageManager.getInstance(context).getWorksDirectory();
        if (worksDir == null || !worksDir.exists() || !worksDir.isDirectory()) {
            return orphanList;
        }

        ShelfManager shelfManager = ShelfManager.getInstance(context);
        File[] files = worksDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !f.getName().startsWith(".") && f.length() > 0) {
                    if (!shelfManager.isFileInAnyShelf(f)) {
                        orphanList.add(f);
                    }
                }
            }
        }
        return orphanList;
    }

    /**
     * 根据 bookId 解析书籍标题
     * 规范：在本项目中，“纯文件名”即书名，“书名”即纯文件名，不做任何异化区分
     */
    @NonNull
    public static String resolveBookDisplayTitle(@Nullable Context context, @Nullable String bookId) {
        if (bookId == null || bookId.trim().isEmpty()) {
            return context != null ? context.getString(io.github.lecret4.zreader.R.string.settings_cache_uncategorized_book) : "";
        }

        if (context != null) {
            try {
                ShelfManager shelfManager = ShelfManager.getInstance(context);
                List<Shelf> shelves = shelfManager.getAllShelves();
                for (Shelf s : shelves) {
                    for (ShelfBook book : s.getBooks()) {
                        if (book != null && (bookId.equals(book.getUri()) || bookId.equalsIgnoreCase(book.getTitle()))) {
                            return book.getDisplayTitle();
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        return FileUtils.extractFileName(bookId);
    }
}
