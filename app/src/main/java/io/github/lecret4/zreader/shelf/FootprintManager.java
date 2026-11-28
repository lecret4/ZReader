package io.github.lecret4.zreader.shelf;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 阅读足迹数据管理器 (FootprintManager)
 * 职责：
 * 1. 负责“足迹”书籍列表的逻辑管理与监听通知，底层读写与删除全部路由至 IStorageService；
 * 2. 自动入列并按最近访问时间倒序排列（最近使用置顶，容量上限 50 本）；
 * 3. 支持 URI 规范化与 AO3 workId 去重迁移，杜绝同一作品产生重复足迹；
 * 4. 淘汰或移除未入架书籍时在锁外联动触发全量残留清理（阅读进度、单书配置 XML、章节/翻译缓存与 SAF 权限）；
 * 5. 完整持久化 AO3 元数据 (workId 等) 与章节阅读上下文，支撑离线失联与足迹展示；
 * 6. 支持数据变更监听机制 (OnFootprintChangeListener)。
 */
public class FootprintManager {

    private static final String TAG = "FootprintManager";
    public static final int MAX_FOOTPRINT_COUNT = 50;

    private static volatile FootprintManager instance;

    public interface StorageDelegate {
        boolean isUriInAnyShelf(@NonNull String uri);
        void cleanupBookResiduals(@NonNull String uri, @Nullable String ao3WorkId, @Nullable String legacyFileName);
        void migrateBookResiduals(@NonNull String oldUri, @NonNull String newUri);
    }

    @Nullable
    private final Context appContext;
    @NonNull
    private final IStorageService storage;
    private final StorageDelegate storageDelegate;
    private final Object lock = new Object();
    private final List<FootprintBook> footprintList = new ArrayList<>();
    private final List<OnFootprintChangeListener> listeners = new CopyOnWriteArrayList<>();

    public interface OnFootprintChangeListener {
        void onFootprintsChanged();
    }

    private FootprintManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.storage = StorageManager.getInstance(this.appContext);
        this.storageDelegate = createDefaultDelegate(this.appContext, this.storage);
        loadFromStorage();
    }

    FootprintManager(@NonNull IStorageService storage, @Nullable StorageDelegate customDelegate) {
        this.appContext = null;
        this.storage = storage;
        this.storageDelegate = (customDelegate != null) ? customDelegate : new StorageDelegate() {
            @Override
            public boolean isUriInAnyShelf(@NonNull String uri) {
                return false;
            }

            @Override
            public void cleanupBookResiduals(@NonNull String uri, @Nullable String ao3WorkId, @Nullable String legacyFileName) {
                storage.cleanupBookAllResiduals(uri, ao3WorkId, legacyFileName);
            }

            @Override
            public void migrateBookResiduals(@NonNull String oldUri, @NonNull String newUri) {
                storage.migrateBookSettings(oldUri, newUri);
                storage.clearChapterCacheForFileSync(oldUri);
            }
        };
        loadFromStorage();
    }

    @NonNull
    public static FootprintManager createForTesting(@NonNull IStorageService storage, @Nullable StorageDelegate customDelegate) {
        return new FootprintManager(storage, customDelegate);
    }

    private static StorageDelegate createDefaultDelegate(@NonNull Context appContext, @NonNull IStorageService storage) {
        return new StorageDelegate() {
            @Override
            public boolean isUriInAnyShelf(@NonNull String uri) {
                try {
                    ShelfManager sm = ShelfManager.getInstance(appContext);
                    ShelfBook match = sm.findBook(uri);
                    if (match == null) return false;
                    String targetNorm = normalizeUriKey(uri);
                    String matchNorm = normalizeUriKey(match.getUri());
                    return !targetNorm.isEmpty() && targetNorm.equals(matchNorm);
                } catch (Throwable ignored) {
                    return false;
                }
            }

            @Override
            public void cleanupBookResiduals(@NonNull String uri, @Nullable String ao3WorkId, @Nullable String legacyFileName) {
                try {
                    storage.cleanupBookAllResiduals(uri, ao3WorkId, legacyFileName);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void migrateBookResiduals(@NonNull String oldUri, @NonNull String newUri) {
                try {
                    if (oldUri.equals(newUri)) return;
                    ReadingProgressManager rpm = ReadingProgressManager.getInstance(appContext);
                    ReadingProgress existing = rpm.getProgress(oldUri);
                    if (existing != null && rpm.getProgress(newUri) == null) {
                        rpm.removeProgress(oldUri);
                        existing.setUri(newUri);
                        rpm.saveProgress(existing);
                    }
                    storage.migrateBookSettings(oldUri, newUri);
                    storage.clearChapterCacheForFileSync(oldUri);
                } catch (Throwable ignored) {
                }
            }
        };
    }

    public static FootprintManager getInstance(Context context) {
        if (instance == null) {
            synchronized (FootprintManager.class) {
                if (instance == null) {
                    instance = new FootprintManager(context);
                }
            }
        }
        return instance;
    }

    public static boolean isValidFootprintUri(@Nullable String uri) {
        return StorageUriNormalizer.isValidTrackableUri(uri);
    }

    @NonNull
    public static String normalizeUriKey(@Nullable String uri) {
        return StorageUriNormalizer.normalizeUriKey(uri);
    }

    public void addListener(OnFootprintChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(OnFootprintChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyListeners() {
        for (OnFootprintChangeListener l : listeners) {
            try {
                l.onFootprintsChanged();
            } catch (Throwable e) {
                safeLogE("Error notifying footprint listener", e);
            }
        }
    }

    public List<FootprintBook> getAllFootprints() {
        synchronized (lock) {
            return new ArrayList<>(footprintList);
        }
    }

    @Nullable
    public FootprintBook getLatestFootprint() {
        synchronized (lock) {
            return footprintList.isEmpty() ? null : footprintList.get(0);
        }
    }

    @Nullable
    public FootprintBook findFootprint(@Nullable String uri) {
        if (!isValidFootprintUri(uri)) return null;
        synchronized (lock) {
            return findFootprintLocked(uri);
        }
    }

    @Nullable
    private FootprintBook findFootprintLocked(@Nullable String uri) {
        if (uri == null) return null;
        String trimmed = uri.trim();
        for (FootprintBook b : footprintList) {
            if (trimmed.equals(b.getUri())) {
                return b;
            }
        }
        String norm = normalizeUriKey(trimmed);
        if (!norm.isEmpty()) {
            for (FootprintBook b : footprintList) {
                if (norm.equals(normalizeUriKey(b.getUri()))) {
                    return b;
                }
            }
        }
        return null;
    }

    @Nullable
    public FootprintBook findFootprintByAo3WorkId(@Nullable String workId) {
        if (workId == null || workId.trim().isEmpty()) return null;
        synchronized (lock) {
            return findFootprintByWorkIdLocked(workId);
        }
    }

    @Nullable
    private FootprintBook findFootprintByWorkIdLocked(@Nullable String workId) {
        if (workId == null || workId.trim().isEmpty()) return null;
        String target = workId.trim();
        for (FootprintBook b : footprintList) {
            String wid = b.peekAo3WorkId();
            if (target.equals(wid)) {
                return b;
            }
        }
        return null;
    }

    public int getFootprintCount() {
        synchronized (lock) {
            return footprintList.size();
        }
    }

    public void recordOrUpdateAccess(String uri, String title, String format, int readProgressPercent, String shelfName) {
        if (!isValidFootprintUri(uri)) return;
        String cleanUri = uri.trim();

        List<IStorageService.BookCleanupTarget> evictedTargets = new ArrayList<>();
        String migrateOldUri = null;
        synchronized (lock) {
            FootprintBook existing = findFootprintLocked(cleanUri);
            long now = System.currentTimeMillis();
            if (existing != null) {
                if (!cleanUri.equals(existing.getUri())) {
                    migrateOldUri = existing.getUri();
                    existing.setUri(cleanUri);
                }
                if (title != null && !title.trim().isEmpty()) existing.setTitle(title.trim());
                if (format != null && !format.trim().isEmpty()) existing.setFormat(format.trim());
                if (percentIsValid(readProgressPercent)) existing.setReadProgressPercent(readProgressPercent);
                existing.setLastAccessTime(now);
                if (shelfName != null) {
                    existing.setShelfName(shelfName);
                }
                footprintList.remove(existing);
                footprintList.add(0, existing);
            } else {
                FootprintBook newBook = new FootprintBook(
                        cleanUri,
                        (title != null && !title.trim().isEmpty()) ? title.trim() : ((appContext != null) ? appContext.getString(io.github.lecret4.zreader.R.string.common_unknown_book) : "Unknown Book"),
                        (format != null && !format.trim().isEmpty()) ? format.trim() : "TXT",
                        Math.max(0, readProgressPercent),
                        now,
                        shelfName
                );
                footprintList.add(0, newBook);
                trimExcessFootprintsLocked(evictedTargets);
            }
        }

        if (migrateOldUri != null) {
            storageDelegate.migrateBookResiduals(migrateOldUri, cleanUri);
        }
        cleanupEvictedResiduals(evictedTargets);
        scheduleSave();
        notifyListeners();
    }

    private static boolean percentIsValid(int readProgressPercent) {
        return readProgressPercent >= 0;
    }

    public void recordOrUpdateAccess(@Nullable IBookItem bookItem, @Nullable String shelfName) {
        if (bookItem == null || !isValidFootprintUri(bookItem.getUri())) return;

        String uri = bookItem.getUri().trim();
        String title = (bookItem.getTitle() != null && !bookItem.getTitle().trim().isEmpty())
                ? bookItem.getTitle().trim()
                : bookItem.getDisplayName();
        String format = bookItem.getFormat();
        int percent = bookItem.getReadProgressPercent();

        String incomingWorkId = null;
        if (bookItem instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) bookItem;
            if (sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
                incomingWorkId = sb.getAo3BindInfo().getWorkId();
            }
        } else if (bookItem instanceof FootprintBook) {
            incomingWorkId = ((FootprintBook) bookItem).peekAo3WorkId();
        }

        List<IStorageService.BookCleanupTarget> evictedTargets = new ArrayList<>();
        String migrateOldUri = null;

        synchronized (lock) {
            FootprintBook existing = findFootprintLocked(uri);
            if (existing == null && incomingWorkId != null && !incomingWorkId.trim().isEmpty()) {
                existing = findFootprintByWorkIdLocked(incomingWorkId);
            }

            long now = System.currentTimeMillis();
            FootprintBook target;
            if (existing != null) {
                if (!uri.equals(existing.getUri())) {
                    migrateOldUri = existing.getUri();
                    existing.setUri(uri);
                }
                if (title != null && !title.trim().isEmpty()) existing.setTitle(title.trim());
                if (format != null && !format.trim().isEmpty()) existing.setFormat(format.trim());
                if (percent >= 0 && (bookItem.getReadingProgress() != null || existing.getReadProgressPercent() == 0 || percent > 0)) {
                    existing.setReadProgressPercent(percent);
                }
                existing.setLastAccessTime(now);
                if (shelfName != null) {
                    existing.setShelfName(shelfName);
                }
                footprintList.remove(existing);
                footprintList.add(0, existing);
                target = existing;
            } else {
                target = new FootprintBook(
                        uri,
                        (title != null && !title.trim().isEmpty()) ? title.trim() : ((appContext != null) ? appContext.getString(io.github.lecret4.zreader.R.string.common_unknown_book) : "Unknown Book"),
                        (format != null && !format.trim().isEmpty()) ? format.trim() : "TXT",
                        Math.max(0, percent),
                        now,
                        shelfName
                );
                footprintList.add(0, target);
                trimExcessFootprintsLocked(evictedTargets);
            }

            if (bookItem instanceof ShelfBook) {
                target.applyShelfBookMetadata((ShelfBook) bookItem);
                ReadingProgress sbProgress = bookItem.getReadingProgress();
                if (sbProgress != null && sbProgress.getProgressPercent() >= 0
                        && (target.getReadingProgress().getTotalLength() == 0 || sbProgress.getUpdateTime() >= target.getReadingProgress().getUpdateTime())) {
                    ReadingProgress copy = new ReadingProgress(
                            uri,
                            sbProgress.getChapterIndex(),
                            sbProgress.getNodeIndex(),
                            sbProgress.getOffsetY(),
                            sbProgress.getProgressPercent(),
                            sbProgress.getTotalLength(),
                            sbProgress.getUpdateTime()
                    );
                    target.setReadingProgress(copy);
                }
            } else if (bookItem instanceof FootprintBook && bookItem != target) {
                FootprintBook src = (FootprintBook) bookItem;
                String srcWorkId = src.peekAo3WorkId();
                if (srcWorkId != null && !srcWorkId.isEmpty()) {
                    target.setAo3WorkId(srcWorkId);
                }
                if (src.getAo3Title() != null) target.setAo3Title(src.getAo3Title());
                if (src.getAo3Author() != null) target.setAo3Author(src.getAo3Author());
                if (src.getAo3Chapters() != null) target.setAo3Chapters(src.getAo3Chapters());
                if (src.isAo3WorkCachedOnly()) {
                    target.setAo3Rating(src.getAo3Rating());
                    target.setAo3Category(src.getAo3Category());
                    target.setAo3Warning(src.getAo3Warning());
                    target.setAo3Completed(src.isAo3Completed());
                }
                if (src.getTotalChapters() > 0 && target.getTotalChapters() == 0) {
                    target.setTotalChapters(src.getTotalChapters());
                }
                if (src.getCurrentChapterIndex() >= 0 && target.getCurrentChapterIndex() < 0) {
                    target.setCurrentChapterIndex(src.getCurrentChapterIndex());
                }
                if (src.getCurrentChapterTitle() != null && target.getCurrentChapterTitle() == null) {
                    target.setCurrentChapterTitle(src.getCurrentChapterTitle());
                }
            }
        }

        if (migrateOldUri != null) {
            storageDelegate.migrateBookResiduals(migrateOldUri, uri);
        }
        cleanupEvictedResiduals(evictedTargets);
        scheduleSave();
        notifyListeners();
    }

    private void trimExcessFootprintsLocked(@NonNull List<IStorageService.BookCleanupTarget> evictedTargets) {
        while (footprintList.size() > MAX_FOOTPRINT_COUNT) {
            FootprintBook evicted = footprintList.remove(footprintList.size() - 1);
            if (evicted != null && evicted.getUri() != null && !evicted.getUri().isEmpty()) {
                evictedTargets.add(toCleanupTarget(evicted));
            }
        }
    }

    @NonNull
    private static IStorageService.BookCleanupTarget toCleanupTarget(@NonNull FootprintBook book) {
        String uri = book.getUri() != null ? book.getUri() : "";
        String legacyName = FileUtils.extractFileName(uri);
        if (legacyName == null || legacyName.trim().isEmpty()) {
            legacyName = book.getTitle();
        }
        return new IStorageService.BookCleanupTarget(uri, book.peekAo3WorkId(), legacyName);
    }

    private void cleanupEvictedResiduals(@NonNull List<IStorageService.BookCleanupTarget> targets) {
        for (IStorageService.BookCleanupTarget target : targets) {
            if (!storageDelegate.isUriInAnyShelf(target.bookUri)) {
                storageDelegate.cleanupBookResiduals(target.bookUri, target.ao3WorkId, target.legacyFileName);
            }
        }
    }

    public void updateProgress(String uri, int readProgressPercent) {
        if (!isValidFootprintUri(uri)) return;
        boolean updated = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                b.setReadProgressPercent(readProgressPercent);
                b.setLastAccessTime(System.currentTimeMillis());
                footprintList.remove(b);
                footprintList.add(0, b);
                updated = true;
            }
        }
        if (updated) {
            scheduleSave();
            notifyListeners();
        }
    }

    public void updateReadingState(@Nullable String uri, @Nullable ReadingProgress progress, int totalChapters, @Nullable String chapterTitle) {
        if (!isValidFootprintUri(uri) || progress == null) return;
        boolean updated = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                ReadingProgress copy = new ReadingProgress(
                        b.getUri(),
                        progress.getChapterIndex(),
                        progress.getNodeIndex(),
                        progress.getOffsetY(),
                        progress.getProgressPercent(),
                        progress.getTotalLength(),
                        progress.getUpdateTime()
                );
                b.setReadingProgress(copy);
                b.setCurrentChapterIndex(progress.getChapterIndex());
                if (totalChapters > 0) {
                    b.setTotalChapters(totalChapters);
                }
                if (chapterTitle != null && !chapterTitle.trim().isEmpty()) {
                    b.setCurrentChapterTitle(chapterTitle);
                }
                b.setLastAccessTime(System.currentTimeMillis());
                footprintList.remove(b);
                footprintList.add(0, b);
                updated = true;
            }
        }
        if (updated) {
            scheduleSave();
            notifyListeners();
        }
    }

    public void updateReadingState(@Nullable String uri, int readProgressPercent, int chapterIndex, int totalChapters, @Nullable String chapterTitle) {
        if (!isValidFootprintUri(uri)) return;
        boolean updated = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                if (readProgressPercent >= 0) {
                    b.setReadProgressPercent(readProgressPercent);
                }
                if (chapterIndex >= 0) {
                    b.setCurrentChapterIndex(chapterIndex);
                }
                if (totalChapters > 0) {
                    b.setTotalChapters(totalChapters);
                }
                if (chapterTitle != null && !chapterTitle.trim().isEmpty()) {
                    b.setCurrentChapterTitle(chapterTitle);
                }
                b.setLastAccessTime(System.currentTimeMillis());
                footprintList.remove(b);
                footprintList.add(0, b);
                updated = true;
            }
        }
        if (updated) {
            scheduleSave();
            notifyListeners();
        }
    }

    public void updateChapterInfo(@Nullable String uri, int chapterIndex, int totalChapters, @Nullable String chapterTitle) {
        if (!isValidFootprintUri(uri)) return;
        boolean updated = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                boolean changed = false;
                if (chapterIndex >= 0 && b.getCurrentChapterIndex() != chapterIndex) {
                    b.setCurrentChapterIndex(chapterIndex);
                    changed = true;
                }
                if (totalChapters > 0 && b.getTotalChapters() != totalChapters) {
                    b.setTotalChapters(totalChapters);
                    changed = true;
                }
                String cleanTitle = (chapterTitle != null && !chapterTitle.trim().isEmpty()) ? chapterTitle.trim() : null;
                if (cleanTitle != null && !cleanTitle.equals(b.getCurrentChapterTitle())) {
                    b.setCurrentChapterTitle(cleanTitle);
                    changed = true;
                }
                if (changed) {
                    updated = true;
                }
            }
        }
        if (updated) {
            scheduleSave();
            notifyListeners();
        }
    }

    public void updateAo3Metadata(@Nullable String uri, @Nullable Ao3Utils.Ao3WorkMetadata meta, @Nullable String workId) {
        if (!isValidFootprintUri(uri)) return;
        if (meta == null && (workId == null || workId.trim().isEmpty())) return;
        boolean updated = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                if (meta != null && meta.isValid()) {
                    b.applyMetadata(meta);
                    updated = true;
                }
                if (workId != null && !workId.trim().isEmpty() && !workId.trim().equals(b.peekAo3WorkId())) {
                    b.setAo3WorkId(workId.trim());
                    updated = true;
                }
            }
        }
        if (updated) {
            scheduleSave();
            notifyListeners();
        }
    }

    /**
     * 在 AO3 作品更新完成后刷新足迹元数据、URI 归属与重算后的阅读进度
     */
    public void refreshAo3BookAfterUpdate(@Nullable String oldUri,
                                          @NonNull String newUri,
                                          @Nullable String newFileName,
                                          @NonNull Ao3Utils.Ao3WorkMetadata newMeta,
                                          @Nullable ReadingProgress recalculatedProgress,
                                          int totalChapters,
                                          boolean preserveCustomTitle) {
        if (!isValidFootprintUri(newUri)) return;
        String cleanNewUri = newUri.trim();
        String cleanOldUri = (oldUri != null && !oldUri.trim().isEmpty()) ? oldUri.trim() : cleanNewUri;
        String workId = !newMeta.workId.isEmpty() ? newMeta.workId : null;

        boolean changed = false;
        boolean uriChanged = false;
        synchronized (lock) {
            FootprintBook target = findFootprintLocked(cleanOldUri);
            if (target == null && !cleanOldUri.equals(cleanNewUri)) {
                target = findFootprintLocked(cleanNewUri);
            }
            if (target == null && workId != null) {
                target = findFootprintByWorkIdLocked(workId);
            }
            if (target != null) {
                String previousUri = target.getUri();
                if (!cleanNewUri.equals(previousUri)) {
                    FootprintBook duplicate = findFootprintLocked(cleanNewUri);
                    if (duplicate != null && duplicate != target) {
                        footprintList.remove(duplicate);
                    }
                    target.setUri(cleanNewUri);
                    uriChanged = true;
                }
                if (!preserveCustomTitle) {
                    if (newFileName != null && !newFileName.trim().isEmpty()) {
                        target.setTitle(FileUtils.cleanDisplayTitle(newFileName.trim()));
                    } else if (!newMeta.title.isEmpty()) {
                        target.setTitle(newMeta.title);
                    }
                    if (!newMeta.title.isEmpty()) {
                        target.setAo3Title(newMeta.title);
                    }
                }
                target.setFormat("HTML");
                if (workId != null) {
                    target.setAo3WorkId(workId);
                }
                if (!newMeta.author.isEmpty()) {
                    target.setAo3Author(newMeta.author);
                }
                if (!newMeta.chapters.isEmpty()) {
                    target.setAo3Chapters(newMeta.chapters);
                }
                target.setAo3Rating(newMeta.rating);
                if (!newMeta.category.isEmpty()) {
                    target.setAo3Category(newMeta.category);
                }
                target.setAo3Warning(newMeta.warning);
                target.setAo3Completed(newMeta.isCompleted());
                if (totalChapters > 0) {
                    target.setTotalChapters(totalChapters);
                }
                if (recalculatedProgress != null) {
                    ReadingProgress copy = new ReadingProgress(
                            cleanNewUri,
                            recalculatedProgress.getChapterIndex(),
                            recalculatedProgress.getNodeIndex(),
                            recalculatedProgress.getOffsetY(),
                            recalculatedProgress.getProgressPercent(),
                            recalculatedProgress.getTotalLength(),
                            recalculatedProgress.getUpdateTime()
                    );
                    target.setReadingProgress(copy);
                    target.setCurrentChapterIndex(recalculatedProgress.getChapterIndex());
                }
                changed = true;
            }
        }

        if (changed) {
            if (uriChanged && !cleanOldUri.equals(cleanNewUri)) {
                storageDelegate.migrateBookResiduals(cleanOldUri, cleanNewUri);
            }
            scheduleSave();
            notifyListeners();
        }
    }

    public boolean migrateFootprintUri(@Nullable String oldUri, @Nullable String newUri, @Nullable String newTitle, @Nullable String newFormat) {
        if (!isValidFootprintUri(oldUri) || !isValidFootprintUri(newUri)) {
            return false;
        }
        String cleanOld = oldUri.trim();
        String cleanNew = newUri.trim();
        if (cleanOld.equals(cleanNew)) {
            return true;
        }
        boolean migrated = false;
        synchronized (lock) {
            FootprintBook oldBook = findFootprintLocked(cleanOld);
            if (oldBook != null) {
                FootprintBook existingNew = findFootprintLocked(cleanNew);
                if (existingNew != null && existingNew != oldBook) {
                    footprintList.remove(existingNew);
                }
                oldBook.setUri(cleanNew);
                if (newTitle != null && !newTitle.trim().isEmpty()) {
                    String trimmed = newTitle.trim();
                    oldBook.setTitle(trimmed);
                    if (oldBook.peekAo3WorkId() != null || oldBook.isAo3WorkCachedOnly()) {
                        oldBook.setAo3Title(io.github.lecret4.zreader.util.FileUtils.cleanDisplayTitle(trimmed));
                    }
                }
                if (newFormat != null && !newFormat.trim().isEmpty()) {
                    oldBook.setFormat(newFormat.trim());
                }
                oldBook.setLastAccessTime(System.currentTimeMillis());
                footprintList.remove(oldBook);
                footprintList.add(0, oldBook);
                migrated = true;
            }
        }
        if (migrated) {
            storageDelegate.migrateBookResiduals(cleanOld, cleanNew);
            scheduleSave();
            notifyListeners();
        }
        return migrated;
    }

    /**
     * 同步指定足迹书籍的所属书架名称（传 null 表示已从所有书架移除）
     */
    public void syncBookShelfName(@Nullable String uri, @Nullable String shelfName) {
        if (!isValidFootprintUri(uri)) return;
        String targetShelf = (shelfName != null && !shelfName.trim().isEmpty()) ? shelfName.trim() : null;
        boolean changed = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null && !Objects.equals(b.getShelfName(), targetShelf)) {
                b.setShelfName(targetShelf);
                changed = true;
            }
        }
        if (changed) {
            scheduleSave();
            notifyListeners();
        }
    }

    /**
     * 根据最新 ShelfManager 账本同步所有足迹条目的 shelfName，避免书架移出/删架后残留脏标签
     */
    public void syncAllShelfNames(@Nullable ShelfManager shelfManager) {
        if (shelfManager == null) return;
        List<FootprintBook> snapshot;
        synchronized (lock) {
            snapshot = new ArrayList<>(footprintList);
        }
        if (snapshot.isEmpty()) return;

        List<String> resolvedNames = new ArrayList<>(snapshot.size());
        for (FootprintBook b : snapshot) {
            ShelfBook match = FootprintActionHelper.findShelfMatchFast(shelfManager, b);
            String targetName = null;
            if (match != null) {
                Shelf shelf = shelfManager.getShelfForBook(match.getUri());
                targetName = (shelf != null) ? shelf.getName() : io.github.lecret4.zreader.shelf.model.Shelf.getDefaultShelfName(appContext);
            }
            resolvedNames.add(targetName);
        }

        boolean changed = false;
        synchronized (lock) {
            for (int i = 0; i < snapshot.size(); i++) {
                FootprintBook b = snapshot.get(i);
                String targetName = resolvedNames.get(i);
                if (footprintList.contains(b) && !Objects.equals(b.getShelfName(), targetName)) {
                    b.setShelfName(targetName);
                    changed = true;
                }
            }
        }
        if (changed) {
            scheduleSave();
            notifyListeners();
        }
    }

    public void removeFootprint(String uri) {
        if (!isValidFootprintUri(uri)) return;
        List<IStorageService.BookCleanupTarget> removedTargets = new ArrayList<>();
        synchronized (lock) {
            FootprintBook target = findFootprintLocked(uri);
            if (target != null && footprintList.remove(target)) {
                removedTargets.add(toCleanupTarget(target));
            }
        }
        if (!removedTargets.isEmpty()) {
            cleanupEvictedResiduals(removedTargets);
            scheduleSave();
            notifyListeners();
        }
    }

    /**
     * 仅从足迹列表移除（不重复触发全量关联清理），供书架彻底删除书籍后合并执行单次全链路清理时调用
     */
    public void removeFootprintWithoutCleanup(@Nullable String uri, @Nullable String ao3WorkId) {
        boolean removed = false;
        String targetNorm = uri != null ? normalizeUriKey(uri) : "";
        String cleanWorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
        synchronized (lock) {
            Iterator<FootprintBook> it = footprintList.iterator();
            while (it.hasNext()) {
                FootprintBook b = it.next();
                boolean uriMatch = (!targetNorm.isEmpty() && targetNorm.equals(normalizeUriKey(b.getUri())))
                        || (uri != null && uri.trim().equals(b.getUri()));
                boolean workMatch = cleanWorkId != null && cleanWorkId.equals(b.peekAo3WorkId());
                if (uriMatch || workMatch) {
                    it.remove();
                    removed = true;
                }
            }
        }
        if (removed) {
            saveSync();
            notifyListeners();
        }
    }

    public void clearAll() {
        List<IStorageService.BookCleanupTarget> clearedTargets = new ArrayList<>();
        synchronized (lock) {
            if (footprintList.isEmpty()) {
                return;
            }
            for (FootprintBook b : footprintList) {
                if (b.getUri() != null && !b.getUri().isEmpty()) {
                    clearedTargets.add(toCleanupTarget(b));
                }
            }
            footprintList.clear();
        }
        cleanupEvictedResiduals(clearedTargets);
        scheduleSave();
        notifyListeners();
    }

    public boolean renameFootprint(String uri, String newTitle) {
        if (!isValidFootprintUri(uri) || newTitle == null || newTitle.trim().isEmpty()) return false;
        String trimmed = newTitle.trim();
        boolean renamed = false;
        synchronized (lock) {
            FootprintBook b = findFootprintLocked(uri);
            if (b != null) {
                b.setTitle(trimmed);
                if (b.peekAo3WorkId() != null || b.isAo3WorkCachedOnly()) {
                    b.setAo3Title(io.github.lecret4.zreader.util.FileUtils.cleanDisplayTitle(trimmed));
                }
                renamed = true;
            }
        }
        if (renamed) {
            scheduleSave();
            notifyListeners();
        }
        return renamed;
    }

    public void saveToStorageAsync() {
        scheduleSave();
    }

    /**
     * 同步强制刷盘（适用于 Activity onPause / onStop，防止划掉后台时足迹更新丢失）
     */
    public void saveSync() {
        String json = serializeFootprintsLocked();
        if (json != null) {
            storage.saveFootprintsJsonSync(json);
        }
    }

    private void scheduleSave() {
        String json = serializeFootprintsLocked();
        if (json != null) {
            storage.saveFootprintsJsonAsync(json);
        }
    }

    @Nullable
    private String serializeFootprintsLocked() {
        synchronized (lock) {
            try {
                JSONArray arr = new JSONArray();
                for (FootprintBook b : footprintList) {
                    arr.put(b.toJson());
                }
                return arr.toString();
            } catch (Exception e) {
                safeLogE("Failed to serialize footprints", e);
                return null;
            }
        }
    }

    private void loadFromStorage() {
        List<IStorageService.BookCleanupTarget> extraEvicted = new ArrayList<>();
        boolean dirty = false;
        synchronized (lock) {
            footprintList.clear();
            String content = storage.loadFootprintsJson();
            if (content == null || content.trim().isEmpty()) {
                return;
            }

            List<FootprintBook> rawLoaded = new ArrayList<>();
            try {
                JSONArray arr = new JSONArray(content.trim());
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj != null) {
                        FootprintBook book = FootprintBook.fromJson(obj);
                        if (book != null && isValidFootprintUri(book.getUri())) {
                            rawLoaded.add(book);
                        } else {
                            dirty = true;
                        }
                    }
                }
            } catch (Exception e) {
                safeLogE("Failed to load footprints from storage", e);
            }

            Collections.sort(rawLoaded, (o1, o2) -> Long.compare(o2.getLastAccessTime(), o1.getLastAccessTime()));

            Set<String> seenUriKeys = new HashSet<>();
            Set<String> seenWorkIds = new HashSet<>();
            for (FootprintBook b : rawLoaded) {
                String normKey = normalizeUriKey(b.getUri());
                String workId = b.peekAo3WorkId();
                boolean duplicateUri = !normKey.isEmpty() && !seenUriKeys.add(normKey);
                boolean duplicateWork = (workId != null && !workId.isEmpty() && !seenWorkIds.add(workId));
                if (duplicateUri || duplicateWork) {
                    dirty = true;
                    continue;
                }
                footprintList.add(b);
            }

            int beforeTrim = footprintList.size();
            trimExcessFootprintsLocked(extraEvicted);
            if (footprintList.size() < beforeTrim) {
                dirty = true;
            }
        }

        if (!extraEvicted.isEmpty()) {
            cleanupEvictedResiduals(extraEvicted);
        }
        if (dirty) {
            scheduleSave();
        }
    }

    private static void safeLogE(String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_footprint),
                    io.github.lecret4.zreader.common.text.UiText.raw(msg),
                    e);
        } catch (Throwable ignored) {
        }
        try {
            if (e != null) {
                Log.e(TAG, msg, e);
            } else {
                Log.e(TAG, msg);
            }
        } catch (Throwable ignored) {
        }
    }
}
