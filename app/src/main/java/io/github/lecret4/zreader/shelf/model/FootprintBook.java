package io.github.lecret4.zreader.shelf.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Locale;


/**
 * 阅读足迹数据实体 (FootprintBook)
 * 记录用户打开与阅读书籍的时间、进度、章节上下文与 AO3 元数据
 */
public class FootprintBook implements IBookItem {

    private static final long serialVersionUID = 1L;

    private String uri;
    private String title;
    private String format;
    private int readProgressPercent;
    private long lastAccessTime;
    private String shelfName;
    private ReadingProgress readingProgress;

    private AO3BindInfo ao3BindInfo = null;
    private String ao3Title = null;
    private String ao3Author = null;
    private String ao3Chapters = null;
    private String ao3Rating = null;
    private String ao3Category = null;
    private String ao3Warning = null;
    private Boolean ao3Completed = null;

    private int currentChapterIndex = -1;
    private int totalChapters = 0;
    private String currentChapterTitle = null;
    private transient Boolean isAo3Cached = null;

    public FootprintBook() {
        this.lastAccessTime = System.currentTimeMillis();
    }

    public FootprintBook(String uri, String title, String format, int readProgressPercent, long lastAccessTime) {
        this.uri = uri;
        this.title = title;
        this.format = format;
        this.readProgressPercent = readProgressPercent;
        this.lastAccessTime = lastAccessTime;
        this.readingProgress = ReadingProgress.fromPercent(uri, readProgressPercent);
    }

    public FootprintBook(String uri, String title, String format, int readProgressPercent, long lastAccessTime, String shelfName) {
        this.uri = uri;
        this.title = title;
        this.format = format;
        this.readProgressPercent = readProgressPercent;
        this.lastAccessTime = lastAccessTime;
        this.shelfName = shelfName;
        this.readingProgress = ReadingProgress.fromPercent(uri, readProgressPercent);
    }

    public String getUri() {
        return uri;
    }

    public void setUri(String uri) {
        this.uri = uri;
        if (readingProgress != null) {
            readingProgress.setUri(uri);
        }
    }

    @Override
    public String getFileName() {
        String name = FileUtils.extractFileName(uri);
        return (!name.isEmpty()) ? name : ((title != null) ? title : "");
    }

    @Override
    public String getDisplayName() {
        if (title == null || title.trim().isEmpty()) {
            android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            return (ctx != null) ? ctx.getString(io.github.lecret4.zreader.R.string.common_unknown_document) : "Unknown Document";
        }
        String cleaned = FileUtils.cleanDisplayTitle(title);
        return !cleaned.isEmpty() ? cleaned : title.trim();
    }

    public String getTitle() {
        return title;
    }

    @Override
    public String getDisplayTitle() {
        String ao3 = getAo3Title();
        if (ao3 != null && !ao3.isEmpty()) {
            return ao3;
        }
        return getDisplayName();
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getFormat() {
        return (format != null && !format.isEmpty()) ? format : "TXT";
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public int getReadProgressPercent() {
        if (readingProgress != null) {
            return readingProgress.getProgressPercent();
        }
        return Math.max(0, Math.min(100, readProgressPercent));
    }

    public void setReadProgressPercent(int readProgressPercent) {
        this.readProgressPercent = Math.max(0, Math.min(100, readProgressPercent));
        if (readingProgress == null) {
            readingProgress = ReadingProgress.fromPercent(uri, this.readProgressPercent);
        } else {
            readingProgress.setProgressPercent(this.readProgressPercent);
        }
    }

    @Override
    public ReadingProgress getReadingProgress() {
        if (readingProgress == null) {
            readingProgress = ReadingProgress.fromPercent(uri, readProgressPercent);
        }
        return readingProgress;
    }

    public void setReadingProgress(ReadingProgress readingProgress) {
        this.readingProgress = readingProgress;
        if (readingProgress != null) {
            if ((readingProgress.getUri() == null || readingProgress.getUri().isEmpty()) && this.uri != null) {
                readingProgress.setUri(this.uri);
            }
            this.readProgressPercent = readingProgress.getProgressPercent();
        }
    }

    public long getLastAccessTime() {
        return lastAccessTime;
    }

    public void setLastAccessTime(long lastAccessTime) {
        this.lastAccessTime = lastAccessTime;
    }

    public String getShelfName() {
        return shelfName;
    }

    public void setShelfName(String shelfName) {
        this.shelfName = (shelfName != null && !shelfName.trim().isEmpty()) ? shelfName.trim() : null;
    }

    public int getCurrentChapterIndex() {
        return currentChapterIndex;
    }

    public void setCurrentChapterIndex(int currentChapterIndex) {
        this.currentChapterIndex = currentChapterIndex;
    }

    public int getTotalChapters() {
        return totalChapters;
    }

    public void setTotalChapters(int totalChapters) {
        this.totalChapters = Math.max(0, totalChapters);
    }

    @Nullable
    public String getCurrentChapterTitle() {
        return currentChapterTitle;
    }

    public void setCurrentChapterTitle(@Nullable String currentChapterTitle) {
        this.currentChapterTitle = (currentChapterTitle != null && !currentChapterTitle.trim().isEmpty())
                ? currentChapterTitle.trim()
                : null;
    }

    @Nullable
    public AO3BindInfo getAo3BindInfo() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return ao3BindInfo;
        }
        Ao3Utils.Ao3WorkMetadata cached = resolveCachedMetadata();
        if (cached != null && cached.isValid()) {
            applyMetadata(cached);
        }
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return ao3BindInfo;
        }
        if (isHtmlFormat() && uri != null && !uri.isEmpty()) {
            try {
                File file = resolveLocalFile();
                if (file != null && file.exists() && file.isFile()) {
                    Ao3Utils.Ao3WorkMetadata meta = Ao3Utils.extractMetadata(file);
                    if (meta != null && meta.isValid()) {
                        applyMetadata(meta);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return ao3BindInfo;
    }

    /**
     * 仅从内存持久化字段与内存缓存快速读取 AO3 workId，绝不触发磁盘 I/O（适用于 UI 列表/主线程刷新）
     */
    @Nullable
    public String peekAo3WorkId() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return ao3BindInfo.getWorkId();
        }
        Ao3Utils.Ao3WorkMetadata cached = resolveCachedMetadata();
        if (cached != null && cached.workId != null && !cached.workId.trim().isEmpty()) {
            return cached.workId.trim();
        }
        return null;
    }

    /**
     * 仅基于内存字段与缓存判断是否为 AO3 作品，绝不触发同步磁盘读取
     */
    public boolean isAo3WorkCachedOnly() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return true;
        }
        if ((ao3Title != null && !ao3Title.isEmpty())
                || (ao3Author != null && !ao3Author.isEmpty())
                || (ao3Rating != null && !ao3Rating.isEmpty())) {
            return true;
        }
        if (isAo3Cached != null) {
            return isAo3Cached;
        }
        Ao3Utils.Ao3WorkMetadata cached = resolveCachedMetadata();
        if (cached != null && cached.isValid()) {
            applyMetadata(cached);
            isAo3Cached = true;
            return true;
        }
        return false;
    }

    public void setAo3BindInfo(@Nullable AO3BindInfo ao3BindInfo) {
        this.ao3BindInfo = ao3BindInfo;
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            this.isAo3Cached = true;
        }
    }

    public boolean hasAo3Bind() {
        AO3BindInfo info = getAo3BindInfo();
        return info != null && info.isValid();
    }

    @Nullable
    public String getAo3WorkId() {
        AO3BindInfo info = getAo3BindInfo();
        return (info != null && info.isValid()) ? info.getWorkId() : null;
    }

    public void setAo3WorkId(@Nullable String workId) {
        if (workId != null && !workId.trim().isEmpty()) {
            this.ao3BindInfo = new AO3BindInfo(workId.trim());
            this.isAo3Cached = true;
        }
    }

    @Nullable
    public String getAo3Title() {
        if (ao3Title != null && !ao3Title.trim().isEmpty()) {
            return ao3Title.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.title.isEmpty()) {
            applyMetadata(meta);
            return this.ao3Title;
        }
        return null;
    }

    public void setAo3Title(@Nullable String ao3Title) {
        this.ao3Title = (ao3Title != null && !ao3Title.trim().isEmpty()) ? ao3Title.trim() : null;
    }

    @Nullable
    public String getAo3Author() {
        if (ao3Author != null && !ao3Author.trim().isEmpty()) {
            return ao3Author.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.author.isEmpty()) {
            applyMetadata(meta);
            return this.ao3Author;
        }
        return null;
    }

    public void setAo3Author(@Nullable String ao3Author) {
        this.ao3Author = (ao3Author != null && !ao3Author.trim().isEmpty()) ? ao3Author.trim() : null;
    }

    @Nullable
    public String getAo3Chapters() {
        if (ao3Chapters != null && !ao3Chapters.trim().isEmpty()) {
            return ao3Chapters.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.chapters.isEmpty()) {
            applyMetadata(meta);
            return this.ao3Chapters;
        }
        return null;
    }

    public void setAo3Chapters(@Nullable String ao3Chapters) {
        this.ao3Chapters = (ao3Chapters != null && !ao3Chapters.trim().isEmpty()) ? ao3Chapters.trim() : null;
    }

    public boolean hasExplicitAo3Rating() {
        if (parseStoredRating(ao3Rating) != null) {
            return true;
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        return meta != null && meta.rating != null;
    }

    @Nullable
    private static Ao3Rating parseStoredRating(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return Ao3Rating.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            for (Ao3Rating r : Ao3Rating.values()) {
                if (r.getCode().equalsIgnoreCase(raw)) return r;
            }
            return null;
        }
    }

    @NonNull
    public Ao3Rating getAo3Rating() {
        Ao3Rating parsed = parseStoredRating(ao3Rating);
        if (parsed != null) {
            return parsed;
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null) {
            applyMetadata(meta);
            if (meta.rating != null) return meta.rating;
        }
        return Ao3Rating.NOT_RATED;
    }

    public void setAo3Rating(@Nullable String ao3Rating) {
        this.ao3Rating = (ao3Rating != null && !ao3Rating.trim().isEmpty()) ? ao3Rating.trim() : null;
    }

    public void setAo3Rating(@Nullable Ao3Rating rating) {
        this.ao3Rating = rating != null ? rating.name() : null;
    }

    @NonNull
    public String getAo3Category() {
        if (ao3Category != null && !ao3Category.isEmpty()) {
            return ao3Category;
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null) {
            applyMetadata(meta);
            if (meta.category != null && !meta.category.isEmpty()) return meta.category;
        }
        return "";
    }

    public void setAo3Category(@Nullable String ao3Category) {
        this.ao3Category = (ao3Category != null && !ao3Category.trim().isEmpty()) ? ao3Category.trim() : null;
    }

    @NonNull
    public Ao3WorkItem.WarningType getAo3Warning() {
        if (ao3Warning != null && !ao3Warning.isEmpty()) {
            try {
                return Ao3WorkItem.WarningType.valueOf(ao3Warning.toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
                for (Ao3WorkItem.WarningType w : Ao3WorkItem.WarningType.values()) {
                    if (w.getSymbol().equals(ao3Warning)) return w;
                }
            }
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null) {
            applyMetadata(meta);
            if (meta.warning != null) return meta.warning;
        }
        return Ao3WorkItem.WarningType.NONE;
    }

    public void setAo3Warning(@Nullable String ao3Warning) {
        this.ao3Warning = (ao3Warning != null && !ao3Warning.trim().isEmpty()) ? ao3Warning.trim() : null;
    }

    public void setAo3Warning(@Nullable Ao3WorkItem.WarningType warning) {
        this.ao3Warning = warning != null ? warning.name() : null;
    }

    public boolean isAo3Completed() {
        if (ao3Completed != null) {
            return ao3Completed;
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null) {
            applyMetadata(meta);
            return meta.completed;
        }
        return false;
    }

    public void setAo3Completed(@Nullable Boolean ao3Completed) {
        this.ao3Completed = ao3Completed;
    }

    public void applyMetadata(@NonNull Ao3Utils.Ao3WorkMetadata meta) {
        if (meta.title != null && !meta.title.isEmpty() && (ao3Title == null || ao3Title.isEmpty())) {
            this.ao3Title = meta.title;
        }
        if (meta.author != null && !meta.author.isEmpty() && (ao3Author == null || ao3Author.isEmpty())) {
            this.ao3Author = meta.author;
        }
        if (meta.chapters != null && !meta.chapters.isEmpty() && (ao3Chapters == null || ao3Chapters.isEmpty())) {
            this.ao3Chapters = meta.chapters;
        }
        if (meta.rating != null && (ao3Rating == null || ao3Rating.isEmpty())) {
            this.ao3Rating = meta.rating.name();
        }
        if (meta.category != null && !meta.category.isEmpty() && (ao3Category == null || ao3Category.isEmpty())) {
            this.ao3Category = meta.category;
        }
        if (meta.warning != null && (ao3Warning == null || ao3Warning.isEmpty())) {
            this.ao3Warning = meta.warning.name();
        }
        if (ao3Completed == null) {
            this.ao3Completed = meta.completed;
        }
        if (meta.workId != null && !meta.workId.isEmpty() && (ao3BindInfo == null || !ao3BindInfo.isValid())) {
            this.ao3BindInfo = new AO3BindInfo(meta.workId);
        }
        if (meta.isValid()) {
            this.isAo3Cached = true;
        }
    }

    public void applyShelfBookMetadata(@Nullable ShelfBook sb) {
        if (sb == null) return;
        if (sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
            this.ao3BindInfo = new AO3BindInfo(sb.getAo3BindInfo().getWorkId());
        }
        if (sb.isAo3Work()) {
            setAo3Title(sb.getAo3Title());
            setAo3Author(sb.getAo3Author());
            setAo3Chapters(sb.getAo3Chapters());
            setAo3Rating(sb.getAo3Rating());
            setAo3Category(sb.getAo3Category());
            setAo3Warning(sb.getAo3Warning());
            setAo3Completed(sb.isAo3Completed());
            this.isAo3Cached = true;
        }
    }

    @Nullable
    public File resolveLocalFile() {
        return ShelfBook.resolveLocalFile(this.uri);
    }

    @Nullable
    private Ao3Utils.Ao3WorkMetadata resolveCachedMetadata() {
        if (uri != null && !uri.isEmpty()) {
            Ao3Utils.Ao3WorkMetadata meta = Ao3Utils.getCachedMetadata(uri);
            if (meta != null) return meta;
        }
        File file = resolveLocalFile();
        if (file != null) {
            return Ao3Utils.getCachedMetadata(file.getAbsolutePath());
        }
        return null;
    }

    public boolean isHtmlFormat() {
        String fmt = getFormat();
        return "HTML".equalsIgnoreCase(fmt) || "HTM".equalsIgnoreCase(fmt)
                || (uri != null && (uri.toLowerCase(Locale.ROOT).endsWith(".html") || uri.toLowerCase(Locale.ROOT).endsWith(".htm")));
    }

    public boolean isAo3Work() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return true;
        }
        if ((ao3Title != null && !ao3Title.isEmpty())
                || (ao3Author != null && !ao3Author.isEmpty())
                || (ao3Rating != null && !ao3Rating.isEmpty())) {
            return true;
        }
        if (isAo3Cached != null) {
            return isAo3Cached;
        }
        if (isHtmlFormat() && uri != null && !uri.isEmpty()) {
            Ao3Utils.Ao3WorkMetadata cached = resolveCachedMetadata();
            if (cached != null && cached.isValid()) {
                applyMetadata(cached);
                isAo3Cached = true;
                return true;
            }
            File file = resolveLocalFile();
            if (file != null && file.exists()) {
                boolean result = Ao3Utils.isAo3Work(file);
                isAo3Cached = result;
                if (result) {
                    Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
                    if (meta != null && meta.isValid()) {
                        applyMetadata(meta);
                    }
                }
                return result;
            }
        }
        isAo3Cached = false;
        return false;
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("uri", uri);
            obj.put("title", title);
            obj.put("format", format);
            obj.put("readProgressPercent", getReadProgressPercent());
            obj.put("lastAccessTime", lastAccessTime);
            if (shelfName != null) {
                obj.put("shelfName", shelfName);
            }
            if (readingProgress != null) {
                obj.put("readingProgress", readingProgress.toJson());
            }
            if (ao3BindInfo != null && ao3BindInfo.isValid()) {
                obj.put("ao3BindInfo", ao3BindInfo.toJson());
            }
            if (ao3Title != null && !ao3Title.isEmpty()) {
                obj.put("ao3Title", ao3Title);
            }
            if (ao3Author != null && !ao3Author.isEmpty()) {
                obj.put("ao3Author", ao3Author);
            }
            if (ao3Chapters != null && !ao3Chapters.isEmpty()) {
                obj.put("ao3Chapters", ao3Chapters);
            }
            if (ao3Rating != null && !ao3Rating.isEmpty()) {
                obj.put("ao3Rating", ao3Rating);
            }
            if (ao3Category != null && !ao3Category.isEmpty()) {
                obj.put("ao3Category", ao3Category);
            }
            if (ao3Warning != null && !ao3Warning.isEmpty()) {
                obj.put("ao3Warning", ao3Warning);
            }
            if (ao3Completed != null) {
                obj.put("ao3Completed", ao3Completed);
            }
            if (currentChapterIndex >= 0) {
                obj.put("currentChapterIndex", currentChapterIndex);
            }
            if (totalChapters > 0) {
                obj.put("totalChapters", totalChapters);
            }
            if (currentChapterTitle != null && !currentChapterTitle.isEmpty()) {
                obj.put("currentChapterTitle", currentChapterTitle);
            }
        } catch (JSONException e) {
            android.util.Log.e("FootprintBook", "Failed to serialize footprint to JSON", e);
        }
        return obj;
    }

    public static FootprintBook fromJson(JSONObject obj) {
        if (obj == null) return null;
        FootprintBook book = new FootprintBook();
        book.setUri(obj.optString("uri", ""));
        book.setTitle(obj.optString("title", ""));
        book.setFormat(obj.optString("format", "TXT"));
        book.setReadProgressPercent(obj.optInt("readProgressPercent", 0));
        book.setLastAccessTime(obj.optLong("lastAccessTime", System.currentTimeMillis()));
        if (obj.has("shelfName")) {
            book.setShelfName(obj.optString("shelfName", null));
        }
        if (obj.has("readingProgress")) {
            book.readingProgress = ReadingProgress.fromJson(obj.optJSONObject("readingProgress"));
        }
        if (obj.has("ao3BindInfo")) {
            book.ao3BindInfo = AO3BindInfo.fromJson(obj.optJSONObject("ao3BindInfo"));
        }
        if (obj.has("ao3Title")) {
            book.setAo3Title(obj.optString("ao3Title", null));
        }
        if (obj.has("ao3Author")) {
            book.setAo3Author(obj.optString("ao3Author", null));
        }
        if (obj.has("ao3Chapters")) {
            book.setAo3Chapters(obj.optString("ao3Chapters", null));
        }
        if (obj.has("ao3Rating")) {
            book.setAo3Rating(obj.optString("ao3Rating", null));
        }
        if (obj.has("ao3Category")) {
            book.setAo3Category(obj.optString("ao3Category", null));
        }
        if (obj.has("ao3Warning")) {
            book.setAo3Warning(obj.optString("ao3Warning", null));
        }
        if (obj.has("ao3Completed")) {
            book.setAo3Completed(obj.optBoolean("ao3Completed"));
        }
        if (obj.has("currentChapterIndex")) {
            book.setCurrentChapterIndex(obj.optInt("currentChapterIndex", -1));
        }
        if (obj.has("totalChapters")) {
            book.setTotalChapters(obj.optInt("totalChapters", 0));
        }
        if (obj.has("currentChapterTitle")) {
            book.setCurrentChapterTitle(obj.optString("currentChapterTitle", null));
        }
        return book;
    }
}
