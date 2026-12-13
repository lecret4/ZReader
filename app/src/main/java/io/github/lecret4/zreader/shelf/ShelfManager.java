package io.github.lecret4.zreader.shelf;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.model.AO3BindInfo;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.shelf.model.ShelfNote;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 书架管理中心 (ShelfManager)
 * 职责：
 * 1. 负责书架列表的持久化管理与生命周期维护（所有底层落盘与删除统一路由至 IStorageService）；
 * 2. 首次安装/初始化时自动创建并预设“默认”书架；
 * 3. 支持书架创建、重命名、单一删除及作品在书架间的移动；
 * 4. 严格保证全局单书架归属约束：一篇作品最多只能同时存在于单个书架中；
 * 5. 在删书、移出或删架后精确判断是否已脱离全部书架与足迹，及时触发全链路废数据清理。
 */
public class ShelfManager {

    private static final String TAG = "ShelfManager";

    public interface OnShelfChangeListener {
        /**
         * 书架数据发生变动时触发
         * @param shelves 变更后的完整书架列表快照
         */
        void onShelvesChanged(List<Shelf> shelves);
    }

    private static volatile ShelfManager instance;
    @Nullable
    private final Context appContext;
    @NonNull
    private final IStorageService storage;
    @Nullable
    private final FootprintManager testFootprintManager;
    private final List<Shelf> shelfList = new ArrayList<>();
    @NonNull
    private ShelfNote allBooksNote = new ShelfNote();
    private final List<OnShelfChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    public static ShelfManager getInstance(Context context) {
        if (instance == null) {
            synchronized (ShelfManager.class) {
                if (instance == null) {
                    instance = new ShelfManager(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private ShelfManager(@NonNull Context context) {
        this(context.getApplicationContext(), StorageManager.getInstance(context), null);
    }

    private ShelfManager(@Nullable Context appContext,
                         @NonNull IStorageService storage,
                         @Nullable FootprintManager testFootprintManager) {
        this.appContext = appContext;
        this.storage = storage;
        this.testFootprintManager = testFootprintManager;
        loadFromStorage();
    }

    @NonNull
    public static ShelfManager createForTesting(@NonNull IStorageService storage) {
        return new ShelfManager(null, storage, null);
    }

    @NonNull
    public static ShelfManager createForTesting(@NonNull IStorageService storage,
                                                @Nullable FootprintManager footprintManager) {
        return new ShelfManager(null, storage, footprintManager);
    }

    public void addListener(OnShelfChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(OnShelfChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyListeners() {
        List<Shelf> snapshot = getAllShelves();
        for (OnShelfChangeListener listener : listeners) {
            try {
                listener.onShelvesChanged(snapshot);
            } catch (Exception e) {
                safeLogE("Error notifying shelf listener", e);
            }
        }
    }

    /**
     * 获取所有书架的不可变副本列表
     */
    public List<Shelf> getAllShelves() {
        synchronized (lock) {
            return new ArrayList<>(shelfList);
        }
    }

    public int getShelfCount() {
        synchronized (lock) {
            return shelfList.size();
        }
    }

    public Shelf getShelfById(String shelfId) {
        if (shelfId == null) return null;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                if (shelfId.equals(s.getId())) {
                    return s;
                }
            }
        }
        return null;
    }

    public Shelf getShelfByName(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                if (trimmed.equalsIgnoreCase(s.getName().trim())) {
                    return s;
                }
            }
        }
        return null;
    }

    /**
     * 校验书架名称是否已被占用
     */
    public boolean hasShelfName(String name) {
        return getShelfByName(name) != null;
    }

    /**
     * 校验书架名称是否被其他书架占用（排除指定书架自身）
     */
    public boolean hasShelfNameExcluding(String name, String excludeShelfId) {
        if (name == null) return false;
        String trimmed = name.trim();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                if (!s.getId().equals(excludeShelfId) && trimmed.equalsIgnoreCase(s.getName().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 创建新书架
     * @param name 书架名称（不可为空、不能重名）
     * @return 创建成功返回 Shelf 实体；若名称不合法或重名则返回 null
     */
    public Shelf createShelf(String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        String trimmedName = name.trim();
        synchronized (lock) {
            if (hasShelfName(trimmedName)) {
                return null;
            }
            String newId = "shelf_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 1000);
            Shelf shelf = new Shelf(newId, trimmedName);
            shelf.setOrder(shelfList.size());
            shelfList.add(shelf);
            saveToStorage();
        }
        notifyListeners();
        return getShelfByName(trimmedName);
    }

    /**
     * 重命名书架
     * @param shelfId 目标书架 ID
     * @param newName 新名称
     * @return true 成功；false 失败（不存在或新名称重名/为空）
     */
    public boolean renameShelf(String shelfId, String newName) {
        if (shelfId == null || newName == null || newName.trim().isEmpty()) {
            return false;
        }
        String trimmedName = newName.trim();
        synchronized (lock) {
            Shelf target = getShelfById(shelfId);
            if (target == null) return false;
            if (target.getName().trim().equalsIgnoreCase(trimmedName)) {
                // 名称未变，无需修改
                return true;
            }
            if (hasShelfNameExcluding(trimmedName, shelfId)) {
                return false;
            }
            target.setName(trimmedName);
            saveToStorage();
        }
        syncAllFootprintShelfNames();
        notifyListeners();
        return true;
    }

    /**
     * 更新或清空书架备注（保留所有控制字符与富文本样式）
     * @param shelfId 目标书架 ID
     * @param note 新备注实体（null 或空文本视为清空）
     * @return true 更新成功；false 书架不存在或参数非法
     */
    public boolean updateShelfNote(@Nullable String shelfId, @Nullable ShelfNote note) {
        if (shelfId == null) {
            return false;
        }
        ShelfNote normalized = (note != null && !note.isEmpty()) ? note : new ShelfNote();
        boolean changed = false;
        synchronized (lock) {
            Shelf target = getShelfById(shelfId);
            if (target == null) {
                return false;
            }
            if (!normalized.equals(target.getShelfNote())) {
                target.setShelfNote(normalized);
                saveToStorage();
                changed = true;
            }
        }
        if (changed) {
            notifyListeners();
        }
        return true;
    }

    /**
     * 获取“全部作品”视图的置顶备注（仅作展示效果，不对应真实书架实体）
     */
    @NonNull
    public ShelfNote getAllBooksNote() {
        synchronized (lock) {
            return allBooksNote;
        }
    }

    public boolean hasAllBooksNote() {
        synchronized (lock) {
            return !allBooksNote.isEmpty();
        }
    }

    /**
     * 更新或清空“全部作品”视图的置顶备注
     */
    public boolean updateAllBooksNote(@Nullable ShelfNote note) {
        ShelfNote normalized = (note != null && !note.isEmpty()) ? note : new ShelfNote();
        boolean changed = false;
        synchronized (lock) {
            if (!normalized.equals(allBooksNote)) {
                allBooksNote = normalized;
                saveAllBooksNoteToStorageLocked();
                changed = true;
            }
        }
        if (changed) {
            notifyListeners();
        }
        return true;
    }

    /**
     * 删除指定书架（同步删除书架设置覆写文件及不再位于足迹下的孤立书籍关联残余数据）
     * @param shelfId 目标书架 ID
     * @return true 删除成功
     */
    public boolean deleteShelf(String shelfId) {
        if (shelfId == null) return false;
        boolean removed = false;
        List<ShelfBook> removedBooks = new ArrayList<>();
        synchronized (lock) {
            for (int i = 0; i < shelfList.size(); i++) {
                if (shelfId.equals(shelfList.get(i).getId())) {
                    Shelf removedShelf = shelfList.remove(i);
                    if (removedShelf.getBooks() != null) {
                        removedBooks.addAll(removedShelf.getBooks());
                    }
                    removed = true;
                    break;
                }
            }
            if (removed) {
                saveToStorage();
            }
        }
        if (removed) {
            List<IStorageService.BookCleanupTarget> orphaned = new ArrayList<>();
            for (ShelfBook b : removedBooks) {
                if (b == null || b.getUri() == null || b.getUri().trim().isEmpty()) {
                    continue;
                }
                String workId = extractWorkId(b);
                if (!isBookInAnyShelf(b.getUri()) && !isBookInFootprints(b.getUri(), workId)) {
                    orphaned.add(new IStorageService.BookCleanupTarget(
                            b.getUri(),
                            workId,
                            resolveLegacyFileName(b.getUri(), b.getTitle())
                    ));
                }
            }
            storage.cleanupShelfResidualData(shelfId, orphaned);
            syncAllFootprintShelfNames();
            notifyListeners();
        }
        return removed;
    }

    /**
     * 获取默认加入的目标书架 ID（优先默认书架，若被删则回退为首个书架）
     */
    @Nullable
    public String resolveDefaultTargetShelfId() {
        synchronized (lock) {
            Shelf def = getShelfById(Shelf.DEFAULT_SHELF_ID);
            if (def != null) return def.getId();
            if (!shelfList.isEmpty()) return shelfList.get(0).getId();
            return null;
        }
    }

    /**
     * 向指定书架加入作品（全局防重：同一作品最多只能存在于单个书架中）
     */
    public boolean addBookToShelf(String shelfId, ShelfBook book) {
        if (shelfId == null || book == null || book.getUri() == null || book.getUri().trim().isEmpty()) {
            return false;
        }
        boolean added = false;
        String shelfName = null;
        synchronized (lock) {
            Shelf target = getShelfById(shelfId);
            if (target != null && findShelfForBookLocked(book) == null) {
                added = target.addBook(book);
                if (added) {
                    shelfName = target.getName();
                    saveToStorage();
                }
            }
        }
        if (added) {
            syncFootprintShelfName(book.getUri(), shelfName);
            notifyListeners();
        }
        return added;
    }

    /**
     * 判断某本书是否被正式书架包含
     */
    public boolean isBookInAnyShelf(String bookUri) {
        return getShelfForBook(bookUri) != null;
    }

    public boolean isFileInAnyShelf(java.io.File file) {
        if (file == null) return false;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                if (s.containsFile(file)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 将作品从一个书架移动至另一个书架（保证全局仅归属目标书架）
     */
    public boolean moveBook(String fromShelfId, String toShelfId, String bookUri) {
        if (fromShelfId == null || toShelfId == null || bookUri == null) return false;
        if (fromShelfId.equals(toShelfId)) return false;
        boolean changed = false;
        synchronized (lock) {
            Shelf fromShelf = getShelfById(fromShelfId);
            Shelf toShelf = getShelfById(toShelfId);
            if (fromShelf == null || toShelf == null) return false;

            ShelfBook book = fromShelf.getBook(bookUri);
            if (book == null) return false;

            String canonicalUri = book.getUri();
            if (!toShelf.containsBook(book)) {
                ShelfBook copy = new ShelfBook(book);
                toShelf.addBook(copy);
            }
            for (Shelf s : shelfList) {
                if (!toShelfId.equals(s.getId())) {
                    s.removeBook(bookUri);
                    if (canonicalUri != null && !canonicalUri.equals(bookUri)) {
                        s.removeBook(canonicalUri);
                    }
                }
            }
            changed = true;
            saveToStorage();
        }
        if (changed) {
            syncAllFootprintShelfNames();
            notifyListeners();
        }
        return true;
    }

    /**
     * 将已在架的作品从当前所属书架移动至目标书架
     */
    public boolean moveBookToShelf(String toShelfId, String bookUri) {
        if (toShelfId == null || bookUri == null) return false;
        Shelf currentShelf;
        synchronized (lock) {
            currentShelf = findShelfForBookUriLocked(bookUri);
        }
        if (currentShelf == null) return false;
        return moveBook(currentShelf.getId(), toShelfId, bookUri);
    }

    /**
     * 重命名书籍对应的物理文件/文档，并更新所属书架实体
     */
    public boolean renameBookFile(String bookUri, String newFileName) {
        if (bookUri == null || newFileName == null || newFileName.trim().isEmpty()) return false;
        String trimmedName = newFileName.trim();

        String newUriStr = storage.renameBookFile(bookUri, trimmedName);

        boolean changed = false;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook book = s.getBook(bookUri);
                if (book != null) {
                    boolean isAo3 = book.hasAo3Bind() || book.isAo3Work();
                    book.setFileName(trimmedName);
                    if (isAo3) {
                        book.setAo3Title(book.getDisplayName());
                    }
                    if (newUriStr != null && !newUriStr.equals(bookUri)) {
                        book.setUri(newUriStr);
                    }
                    s.syncAo3BookMap();
                    changed = true;
                }
            }
            if (changed) {
                saveToStorage();
            }
        }

        // 如果 URI 发生了变化，联动迁移 ReadingProgress、单书设置 XML、Footprint 及过期章节缓存
        if (changed && newUriStr != null && !newUriStr.equals(bookUri)) {
            if (appContext != null) {
                try {
                    ReadingProgressManager rpm = ReadingProgressManager.getInstance(appContext);
                    ReadingProgress progress = rpm.getProgress(bookUri);
                    if (progress != null) {
                        rpm.removeProgress(bookUri);
                        progress.setUri(newUriStr);
                        rpm.saveProgress(progress);
                    }
                } catch (Exception ignored) {
                }
            }
            try {
                storage.migrateBookSettings(bookUri, newUriStr);
                storage.clearChapterCacheForFileSync(bookUri);
                storage.releasePersistableUriPermission(bookUri);
                if (appContext != null) {
                    io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance(appContext)
                            .migrateBookUri(bookUri, newUriStr);
                }
            } catch (Exception ignored) {
            }
            FootprintManager fm = resolveFootprintManager();
            if (fm != null) {
                try {
                    fm.migrateFootprintUri(bookUri, newUriStr, trimmedName, null);
                } catch (Exception ignored) {
                }
            }
        } else if (changed) {
            FootprintManager fm = resolveFootprintManager();
            if (fm != null) {
                try {
                    fm.renameFootprint(bookUri, trimmedName);
                } catch (Exception ignored) {
                }
            }
        }

        if (changed) {
            notifyListeners();
        }
        return changed;
    }

    /**
     * 重命名书籍显示名称（更新 displayName 与底层物理文件名，保留格式后缀）
     */
    public boolean renameBook(String bookUri, String newDisplayName) {
        if (bookUri == null || newDisplayName == null || newDisplayName.trim().isEmpty()) return false;
        ShelfBook book = findBook(bookUri);
        if (book == null) return false;
        String targetFileName = ShelfBook.buildFileName(newDisplayName.trim(), book.getFormat());
        return renameBookFile(bookUri, targetFileName);
    }

    /**
     * 应用 AO3 作品更新（支持原地覆写与从 SAF/外部文件另存至 works/ 后迁移 URI）
     */
    public boolean applyAo3BookUpdate(
            @NonNull String targetUri,
            @Nullable String workId,
            @NonNull String newUri,
            @Nullable String newFileName,
            @NonNull Ao3Utils.Ao3WorkMetadata newMeta,
            @Nullable ReadingProgress recalculatedProgress,
            boolean preserveCustomTitle
    ) {
        String oldUri = null;
        boolean updated = false;
        synchronized (lock) {
            ShelfBook targetBook = findBookLocked(targetUri);
            if (targetBook == null && workId != null && !workId.trim().isEmpty()) {
                AO3BindInfo bindInfo = new AO3BindInfo(workId.trim());
                for (Shelf s : shelfList) {
                    ShelfBook b = s.getBookByAo3Bind(bindInfo);
                    if (b != null) {
                        targetBook = b;
                        break;
                    }
                }
            }
            if (targetBook != null) {
                oldUri = targetBook.getUri();
                if (!newUri.equals(oldUri)) {
                    targetBook.setUri(newUri);
                }
                if (newFileName != null && !newFileName.trim().isEmpty()) {
                    targetBook.setFileName(newFileName.trim());
                }
                targetBook.setFormat("HTML");

                if (workId != null && !workId.trim().isEmpty()) {
                    targetBook.setAo3BindInfo(new AO3BindInfo(workId.trim()));
                } else if (!newMeta.workId.isEmpty()) {
                    targetBook.setAo3BindInfo(new AO3BindInfo(newMeta.workId));
                }

                if (!preserveCustomTitle && !newMeta.title.isEmpty()) {
                    targetBook.setAo3Title(newMeta.title);
                }
                if (!newMeta.author.isEmpty()) {
                    targetBook.setAo3Author(newMeta.author);
                }
                if (!newMeta.chapters.isEmpty()) {
                    targetBook.setAo3Chapters(newMeta.chapters);
                }
                targetBook.setAo3Rating(newMeta.rating);
                if (!newMeta.category.isEmpty()) {
                    targetBook.setAo3Category(newMeta.category);
                }
                targetBook.setAo3Warning(newMeta.warning);
                targetBook.setAo3Completed(newMeta.isCompleted());
                if (recalculatedProgress != null) {
                    targetBook.setReadingProgress(recalculatedProgress);
                }

                for (Shelf s : shelfList) {
                    s.syncAo3BookMap();
                }
                saveToStorage();
                updated = true;
            }
        }

        if (!updated) {
            return false;
        }

        boolean uriChanged = oldUri != null && !oldUri.equals(newUri);
        if (appContext != null && recalculatedProgress != null) {
            try {
                ReadingProgressManager rpm = ReadingProgressManager.getInstance(appContext);
                if (uriChanged) {
                    rpm.removeProgress(oldUri);
                }
                rpm.saveProgress(recalculatedProgress);
            } catch (Exception ignored) {
            }
        }

        try {
            if (uriChanged) {
                storage.migrateBookSettings(oldUri, newUri);
                storage.clearChapterCacheForFileSync(oldUri);
                if (appContext != null) {
                    io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance(appContext)
                            .migrateBookUri(oldUri, newUri);
                }
            } else {
                storage.clearChapterCacheForFileSync(newUri);
            }
        } catch (Exception ignored) {
        }

        FootprintManager fm = resolveFootprintManager();
        if (fm != null) {
            try {
                fm.refreshAo3BookAfterUpdate(
                        oldUri != null ? oldUri : targetUri,
                        newUri,
                        newFileName,
                        newMeta,
                        recalculatedProgress,
                        -1,
                        preserveCustomTitle
                );
            } catch (Exception ignored) {
            }
        }

        if (uriChanged && oldUri.startsWith("content://") && !isBookInAnyShelf(oldUri) && !isBookInFootprints(oldUri, workId)) {
            try {
                storage.releasePersistableUriPermission(oldUri);
            } catch (Exception ignored) {
            }
        }

        notifyListeners();
        return true;
    }

    @Nullable
    private ShelfBook findBookLocked(@Nullable String bookUri) {
        if (bookUri == null) return null;
        for (Shelf s : shelfList) {
            ShelfBook b = s.getBook(bookUri);
            if (b != null) return b;
        }
        return null;
    }

    /**
     * 更新书籍最近访问时间戳（使其按访问时间倒序自动置顶）
     */
    public void updateBookAccessTime(String bookUri) {
        if (bookUri == null) return;
        boolean changed = false;
        long now = System.currentTimeMillis();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook book = s.getBook(bookUri);
                if (book != null) {
                    book.setLastAccessTime(now);
                    changed = true;
                }
            }
            if (changed) {
                saveToStorageAsync();
            }
        }
        if (changed) {
            notifyListeners();
        }
    }

    /**
     * 更新书籍精准阅读进度与访问时间戳
     */
    public void updateBookProgress(String bookUri, ReadingProgress progress) {
        if (bookUri == null || progress == null) return;
        boolean changed = false;
        long now = System.currentTimeMillis();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook book = s.getBook(bookUri);
                if (book != null) {
                    book.setReadingProgress(progress);
                    book.setLastAccessTime(now);
                    changed = true;
                }
            }
            if (changed) {
                saveToStorage();
            }
        }
        if (changed) {
            notifyListeners();
        }
    }

    /**
     * 更新书籍阅读进度与访问时间戳
     */
    public void updateBookProgress(String bookUri, int progressPercent) {
        if (bookUri == null) return;
        boolean changed = false;
        long now = System.currentTimeMillis();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook book = s.getBook(bookUri);
                if (book != null) {
                    book.setReadProgressPercent(progressPercent);
                    book.setLastAccessTime(now);
                    changed = true;
                }
            }
            if (changed) {
                saveToStorage();
            }
        }
        if (changed) {
            notifyListeners();
        }
    }

    /**
     * 更新指定书籍的 AO3 解析元数据并持久化（对 content:// 外部文件卡片识别尤为关键）
     */
    public void updateBookAo3Metadata(@Nullable String bookUri,
                                      @Nullable Ao3Utils.Ao3WorkMetadata meta,
                                      @Nullable String workId) {
        if (bookUri == null || bookUri.trim().isEmpty()) return;
        String cleanWorkId = (workId != null && !workId.trim().isEmpty()) ? workId.trim() : null;
        if ((meta == null || !meta.isValid()) && cleanWorkId == null) return;

        boolean changed = false;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook book = s.getBook(bookUri);
                if (book != null) {
                    if (meta != null && meta.isValid()) {
                        book.applyMetadata(meta);
                        changed = true;
                    }
                    if (cleanWorkId != null && !book.hasAo3Bind()) {
                        book.setAo3BindInfo(new AO3BindInfo(cleanWorkId));
                        changed = true;
                    }
                    if (changed) {
                        s.syncAo3BookMap();
                    }
                }
            }
            if (changed) {
                saveToStorage();
            }
        }
        if (changed) {
            notifyListeners();
        }
    }

    /**
     * 从所有书架中查找指定书籍实体
     */
    public ShelfBook findBook(String bookUri) {
        if (bookUri == null) return null;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook b = s.getBook(bookUri);
                if (b != null) return b;
            }
        }
        return null;
    }

    /**
     * 判断指定 AO3 作品是否已收纳于书架中
     */
    public boolean isAo3WorkInShelf(@Nullable String workId) {
        return getShelfByAo3WorkId(workId) != null;
    }

    /**
     * 一次性收集所有书架中已收纳的 AO3 作品 ID 集合（单次遍历，避免对列表逐项轮询）
     */
    @NonNull
    public Set<String> getInShelfAo3WorkIds() {
        Set<String> ids = new HashSet<>();
        synchronized (lock) {
            for (Shelf s : shelfList) {
                s.collectAo3WorkIds(ids);
            }
        }
        return ids;
    }

    /**
     * 将给定的 AO3 作品列表与当前书架真实状态同步。
     *
     * @return 本次状态发生变化的 workId 列表（保持原始 item.getId() 以便精确局部刷新）
     */
    @NonNull
    public List<String> syncWorksInShelfStatus(@Nullable List<Ao3WorkItem> works) {
        if (works == null || works.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> inShelfIds = getInShelfAo3WorkIds();
        List<String> changedWorkIds = new ArrayList<>();
        for (Ao3WorkItem item : works) {
            if (item == null) {
                continue;
            }
            String rawId = item.getId();
            String normalizedId = rawId != null ? rawId.trim() : "";
            boolean inShelf = !normalizedId.isEmpty() && inShelfIds.contains(normalizedId);
            if (item.isInShelf() != inShelf) {
                item.setInShelf(inShelf);
                if (rawId != null && !rawId.isEmpty()) {
                    changedWorkIds.add(rawId);
                }
            }
        }
        return changedWorkIds;
    }

    /**
     * 根据 AO3 workId 查找所属书架
     */
    @Nullable
    public Shelf getShelfByAo3WorkId(@Nullable String workId) {
        if (workId == null || workId.trim().isEmpty()) return null;
        synchronized (lock) {
            AO3BindInfo bindInfo = new AO3BindInfo(workId.trim());
            for (Shelf s : shelfList) {
                if (s.getBookByAo3Bind(bindInfo) != null) {
                    return s;
                }
            }
        }
        return null;
    }

    /**
     * 根据 AO3 workId 查找书架中已收纳的书籍实体
     */
    @Nullable
    public ShelfBook findBookByAo3WorkId(@Nullable String workId) {
        if (workId == null || workId.trim().isEmpty()) return null;
        synchronized (lock) {
            AO3BindInfo bindInfo = new AO3BindInfo(workId.trim());
            for (Shelf s : shelfList) {
                ShelfBook b = s.getBookByAo3Bind(bindInfo);
                if (b != null) return b;
            }
        }
        return null;
    }

    /**
     * 从书架中移出指定书籍（若移出后也不在足迹中，彻底清理精准进度、单书配置及缓存）
     */
    public boolean removeBookFromShelf(String shelfId, String bookUri) {
        if (shelfId == null || bookUri == null) return false;
        boolean removed = false;
        String canonicalUri = bookUri;
        String ao3WorkId = null;
        String bookTitle = null;
        synchronized (lock) {
            Shelf target = getShelfById(shelfId);
            if (target != null) {
                ShelfBook existing = target.getBook(bookUri);
                if (existing != null) {
                    if (existing.getUri() != null && !existing.getUri().trim().isEmpty()) {
                        canonicalUri = existing.getUri();
                    }
                    ao3WorkId = extractWorkId(existing);
                    bookTitle = existing.getTitle();
                }
                removed = target.removeBook(bookUri);
                if (removed) {
                    saveToStorage();
                }
            }
        }
        if (removed) {
            syncAllFootprintShelfNames();
            if (!isBookInAnyShelf(canonicalUri) && !isBookInFootprints(canonicalUri, ao3WorkId)) {
                storage.cleanupBookAllResiduals(canonicalUri, ao3WorkId, resolveLegacyFileName(canonicalUri, bookTitle));
            }
            notifyListeners();
        }
        return removed;
    }


    /**
     * 彻底删除书籍：从书架移除、连带移出足迹、删除本地物理文件，并清理全部关联持久化残留
     */
    public boolean deleteBookAndFile(String bookUri) {
        if (bookUri == null) return false;
        boolean removedFromAnyShelf = false;
        String canonicalUri = bookUri;
        String bookTitle = null;
        String ao3WorkId = null;
        synchronized (lock) {
            for (Shelf s : shelfList) {
                ShelfBook b = s.getBook(bookUri);
                if (b != null) {
                    if (b.getUri() != null && !b.getUri().trim().isEmpty()) {
                        canonicalUri = b.getUri();
                    }
                    if (bookTitle == null) bookTitle = b.getTitle();
                    if (ao3WorkId == null) ao3WorkId = extractWorkId(b);
                    s.removeBook(bookUri);
                    removedFromAnyShelf = true;
                }
            }
            if (removedFromAnyShelf) {
                saveToStorage();
            }
        }

        // 删除底层物理文件
        boolean fileDeleted = storage.deleteBookPhysicalFile(canonicalUri);
        if (!fileDeleted && !canonicalUri.equals(bookUri)) {
            fileDeleted = storage.deleteBookPhysicalFile(bookUri);
        }

        // 连带从足迹中移除，防止删除本地文件后留下死链足迹与孤立进度
        FootprintManager fm = resolveFootprintManager();
        if (fm != null) {
            try {
                fm.removeFootprintWithoutCleanup(canonicalUri, ao3WorkId);
            } catch (Throwable ignored) {
            }
        }

        // 全量清理精准进度、单书配置 XML、章节缓存、作品级翻译缓存及 SAF 权限
        storage.cleanupBookAllResiduals(canonicalUri, ao3WorkId, resolveLegacyFileName(canonicalUri, bookTitle));

        if (removedFromAnyShelf) {
            notifyListeners();
        }
        return removedFromAnyShelf || fileDeleted;
    }


    /**
     * 获取指定书籍当前所属的唯一书架（若未在架则返回 null）
     */
    @Nullable
    public Shelf getShelfForBook(@Nullable String bookUri) {
        if (bookUri == null) return null;
        synchronized (lock) {
            return findShelfForBookUriLocked(bookUri);
        }
    }

    @Nullable
    private Shelf findShelfForBookUriLocked(@Nullable String bookUri) {
        if (bookUri == null) return null;
        for (Shelf s : shelfList) {
            if (s.containsBook(bookUri)) {
                return s;
            }
        }
        File local = ShelfBook.resolveLocalFile(bookUri);
        if (local != null) {
            for (Shelf s : shelfList) {
                if (s.containsFile(local)) {
                    return s;
                }
            }
        }
        return null;
    }

    @Nullable
    private Shelf findShelfForBookLocked(@Nullable ShelfBook book) {
        if (book == null) return null;
        for (Shelf s : shelfList) {
            if (s.containsBook(book)) {
                return s;
            }
        }
        File local = book.resolveLocalFile();
        if (local != null) {
            for (Shelf s : shelfList) {
                if (s.containsFile(local)) {
                    return s;
                }
            }
        }
        if (book.hasAo3Bind()) {
            AO3BindInfo bindInfo = book.getAo3BindInfo();
            for (Shelf s : shelfList) {
                if (s.getBookByAo3Bind(bindInfo) != null) {
                    return s;
                }
            }
        }
        return null;
    }

    public boolean hasAnyBooks() {
        synchronized (lock) {
            for (Shelf s : shelfList) {
                if (s.getBookCount() > 0) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * 重置并保留唯一初始空书架 (默认书架)
     */
    public void seedPrototypeData() {
        synchronized (lock) {
            shelfList.clear();
            Shelf defaultShelf = new Shelf(Shelf.DEFAULT_SHELF_ID, Shelf.getDefaultShelfName(appContext));
            defaultShelf.setOrder(0);
            shelfList.add(defaultShelf);
            saveToStorage();
        }
        syncAllFootprintShelfNames();
        notifyListeners();
    }

    @Nullable
    private static String extractWorkId(@Nullable ShelfBook book) {
        if (book == null || !book.hasAo3Bind()) {
            return null;
        }
        AO3BindInfo info = book.getAo3BindInfo();
        if (info == null || info.getWorkId() == null || info.getWorkId().trim().isEmpty()) {
            return null;
        }
        return info.getWorkId().trim();
    }

    @Nullable
    private FootprintManager resolveFootprintManager() {
        if (testFootprintManager != null) {
            return testFootprintManager;
        }
        if (appContext != null) {
            try {
                return FootprintManager.getInstance(appContext);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private boolean isBookInFootprints(@Nullable String bookUri, @Nullable String ao3WorkId) {
        FootprintManager fm = resolveFootprintManager();
        if (fm == null) {
            return false;
        }
        try {
            if (bookUri != null && fm.findFootprint(bookUri) != null) {
                return true;
            }
            if (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) {
                return fm.findFootprintByAo3WorkId(ao3WorkId) != null;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Nullable
    private static String resolveLegacyFileName(@Nullable String bookUri, @Nullable String bookTitle) {
        String bookName = bookUri != null ? FileUtils.extractFileName(bookUri) : null;
        if (bookName == null || bookName.trim().isEmpty()) {
            bookName = bookTitle;
        }
        return bookName;
    }

    private void syncFootprintShelfName(@Nullable String uri, @Nullable String shelfName) {
        FootprintManager fm = resolveFootprintManager();
        if (fm == null) return;
        try {
            fm.syncBookShelfName(uri, shelfName);
        } catch (Throwable ignored) {
        }
    }

    private void syncAllFootprintShelfNames() {
        FootprintManager fm = resolveFootprintManager();
        if (fm == null) return;
        try {
            fm.syncAllShelfNames(this);
        } catch (Throwable ignored) {
        }
    }

    // =========================================================================
    // 本地持久化 (统一经由 IStorageService)
    // =========================================================================

    private void loadFromStorage() {
        synchronized (lock) {
            loadAllBooksNoteLocked();
            shelfList.clear();
            if (!storage.hasShelvesFile()) {
                Shelf defaultShelf = new Shelf(Shelf.DEFAULT_SHELF_ID, Shelf.getDefaultShelfName(appContext));
                shelfList.add(defaultShelf);
                saveToStorage();
                return;
            }

            try {
                String content = storage.loadShelvesJson();
                if (content != null && !content.trim().isEmpty()) {
                    JSONArray arr = new JSONArray(content.trim());
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject obj = arr.optJSONObject(i);
                        if (obj != null) {
                            Shelf shelf = Shelf.fromJson(obj);
                            if (shelf != null) {
                                shelfList.add(shelf);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                safeLogE("Failed to load shelves from storage", e);
            }

            boolean dataChanged = false;
            List<Shelf> toKeep = new ArrayList<>();
            for (Shelf s : shelfList) {
                List<ShelfBook> cleanBooks = new ArrayList<>();
                for (ShelfBook b : s.getBooks()) {
                    if (b == null || !StorageUriNormalizer.isValidTrackableUri(b.getUri())) {
                        dataChanged = true;
                        continue;
                    }
                    if (isBookPresentInShelves(toKeep, b) || isBookPresentInList(cleanBooks, b)) {
                        dataChanged = true;
                        continue;
                    }
                    cleanBooks.add(b);
                }
                s.setBooks(cleanBooks);
                toKeep.add(s);
            }
            shelfList.clear();
            shelfList.addAll(toKeep);

            if (shelfList.isEmpty()) {
                Shelf defaultShelf = new Shelf(Shelf.DEFAULT_SHELF_ID, Shelf.getDefaultShelfName(appContext));
                shelfList.add(defaultShelf);
                dataChanged = true;
            }

            if (dataChanged) {
                saveToStorage();
            }
        }
    }

    private static boolean isBookPresentInShelves(List<Shelf> shelves, ShelfBook book) {
        File local = book.resolveLocalFile();
        AO3BindInfo bindInfo = book.hasAo3Bind() ? book.getAo3BindInfo() : null;
        for (Shelf existing : shelves) {
            if (existing.containsBook(book)) return true;
            if (local != null && existing.containsFile(local)) return true;
            if (bindInfo != null && existing.getBookByAo3Bind(bindInfo) != null) return true;
        }
        return false;
    }

    private static boolean isBookPresentInList(List<ShelfBook> list, ShelfBook book) {
        File local = book.resolveLocalFile();
        AO3BindInfo bindInfo = book.hasAo3Bind() ? book.getAo3BindInfo() : null;
        for (ShelfBook item : list) {
            if (item == null) continue;
            if (item.equals(book)) return true;
            if (local != null && item.matchesFile(local)) return true;
            if (bindInfo != null && item.hasAo3Bind() && bindInfo.equals(item.getAo3BindInfo())) return true;
        }
        return false;
    }

    /**
     * 异步后台持久化 (零阻塞主线程，适用于后台抓取到元数据后回写落盘)
     */
    public void saveToStorageAsync() {
        String json = serializeShelvesLocked();
        if (json != null) {
            storage.saveShelvesJsonAsync(json);
        }
    }

    private void loadAllBooksNoteLocked() {
        allBooksNote = new ShelfNote();
        try {
            String content = storage.loadAllBooksNoteJson();
            if (content != null && !content.trim().isEmpty()) {
                allBooksNote = ShelfNote.fromJson(new JSONObject(content.trim()));
            }
        } catch (Exception e) {
            safeLogE("Failed to load all-books note from storage", e);
        }
    }

    private void saveAllBooksNoteToStorageLocked() {
        try {
            storage.saveAllBooksNoteJsonSync(allBooksNote.toJson().toString());
        } catch (Exception e) {
            safeLogE("Failed to save all-books note", e);
        }
    }

    private void saveToStorage() {
        String json = serializeShelvesLocked();
        if (json != null) {
            storage.saveShelvesJsonSync(json);
        }
    }

    @Nullable
    private String serializeShelvesLocked() {
        synchronized (lock) {
            try {
                JSONArray arr = new JSONArray();
                for (Shelf s : shelfList) {
                    arr.put(s.toJson());
                }
                return arr.toString();
            } catch (Exception e) {
                safeLogE("Failed to serialize shelves", e);
                return null;
            }
        }
    }

    private static void safeLogE(String msg, @Nullable Throwable e) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_shelf_manager),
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
