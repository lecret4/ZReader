package io.github.lecret4.zreader.shelf.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.util.Ao3Utils;
import io.github.lecret4.zreader.util.FileUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

/**
 * 书架书籍引用实体 (ShelfBook)
 * 记录书籍在书架中的元数据与精准阅读进度：
 * 1. 真实物理文件标识 (uri)；
 * 2. 完整物理文件名 (fileName) 与扩展名；
 * 3. 纯显示名称 (displayName)，由文件名自动剥离扩展名得到；
 * 4. 文件格式 (format)，由文件名后缀推导；
 * 5. AO3 绑定实体 (ao3BindInfo)，可由 HTML 作品来源声明提取并持久化；
 * 6. 精准阅读进度信息组 (readingProgress)，提供丝毫不差的定位锚点。
 */
public class ShelfBook implements IBookItem {

    private static final long serialVersionUID = 1L;

    private String uri;                      // 真实文件标识（SAF Uri 字符串或绝对路径）
    private String fileName;                 // 文件名（如 "示例小说.txt" 或 "示例小说.html"）
    private String displayName;              // 显示名称（去掉扩展名）
    private String format;                   // 文件格式（TXT, MD, HTML 等）
    private long addTime;                    // 加入书架时间戳
    private long lastAccessTime;             // 最后访问/阅读时间戳 (ms)，默认 0 (使用 addTime 替代)
    private ReadingProgress readingProgress; // 极其精准的进度信息组
    private AO3BindInfo ao3BindInfo = null;  // AO3远端作品绑定信息（可持久化，亦可从 HTML 作品来源动态解析）
    private String ao3Title = null;          // AO3 解析出的真实作品名称
    private String ao3Author = null;         // AO3 解析出的作者名称
    private String ao3Chapters = null;       // AO3 简洁连载信息（如 "11/21", "25/?"）
    private String ao3Rating = null;         // AO3 分级代码 (G, T, M, E, NOT_RATED)
    private String ao3Category = null;       // AO3 配对取向 (M/M, F/M, F/F, Multi, Other, Gen)
    private String ao3Warning = null;        // AO3 预警 (NONE, APPLIED, CHOSE_NOT_TO_USE)
    private Boolean ao3Completed = null;     // AO3 完结状态 (true = 完结, false = 连载中)
    private transient Boolean isAo3Cached = null;

    public ShelfBook() {
        this.addTime = System.currentTimeMillis();
        this.lastAccessTime = this.addTime;
    }

    public ShelfBook(String uri, String fileName) {
        this.uri = uri != null ? uri : "";
        this.addTime = System.currentTimeMillis();
        this.lastAccessTime = this.addTime;
        setFileName(fileName);
    }

    public ShelfBook(String uri, String fileName, String format) {
        this.uri = uri != null ? uri : "";
        this.addTime = System.currentTimeMillis();
        this.lastAccessTime = this.addTime;
        setFileName(fileName);
        if (format != null && !format.trim().isEmpty()) {
            this.format = format.trim().toUpperCase(Locale.ROOT);
        }
    }

    public ShelfBook(String uri, String fileName, String format, int readProgressPercent, long lastAccessTime) {
        this.uri = uri != null ? uri : "";
        this.addTime = System.currentTimeMillis();
        this.lastAccessTime = lastAccessTime > 0 ? lastAccessTime : this.addTime;
        setFileName(fileName);
        if (format != null && !format.trim().isEmpty()) {
            this.format = format.trim().toUpperCase(Locale.ROOT);
        }
        this.readingProgress = ReadingProgress.fromPercent(this.uri, readProgressPercent);
    }

    public ShelfBook(String uri, String fileName, ReadingProgress progress, long lastAccessTime) {
        this.uri = uri != null ? uri : "";
        this.addTime = System.currentTimeMillis();
        this.lastAccessTime = lastAccessTime > 0 ? lastAccessTime : this.addTime;
        setFileName(fileName);
        this.readingProgress = progress;
    }

    public ShelfBook(@NonNull ShelfBook src) {
        this.uri = src.uri != null ? src.uri : "";
        this.fileName = src.fileName;
        this.displayName = src.displayName;
        this.format = src.format;
        this.addTime = src.addTime > 0 ? src.addTime : System.currentTimeMillis();
        this.lastAccessTime = src.getLastAccessTime();
        this.readingProgress = (src.readingProgress != null)
                ? new ReadingProgress(
                this.uri,
                src.readingProgress.getChapterIndex(),
                src.readingProgress.getNodeIndex(),
                src.readingProgress.getOffsetY(),
                src.readingProgress.getProgressPercent(),
                src.readingProgress.getTotalLength(),
                src.readingProgress.getUpdateTime())
                : null;
        copyMetadataFrom(src);
    }

    public void copyMetadataFrom(@Nullable IBookItem src) {
        if (src == null) return;
        if (src instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) src;
            if (sb.ao3BindInfo != null && sb.ao3BindInfo.isValid()) {
                this.ao3BindInfo = new AO3BindInfo(sb.ao3BindInfo.getWorkId());
            }
            if (sb.ao3Title != null && !sb.ao3Title.isEmpty()) this.ao3Title = sb.ao3Title;
            if (sb.ao3Author != null && !sb.ao3Author.isEmpty()) this.ao3Author = sb.ao3Author;
            if (sb.ao3Chapters != null && !sb.ao3Chapters.isEmpty()) this.ao3Chapters = sb.ao3Chapters;
            if (sb.ao3Rating != null && !sb.ao3Rating.isEmpty()) this.ao3Rating = sb.ao3Rating;
            if (sb.ao3Category != null && !sb.ao3Category.isEmpty()) this.ao3Category = sb.ao3Category;
            if (sb.ao3Warning != null && !sb.ao3Warning.isEmpty()) this.ao3Warning = sb.ao3Warning;
            if (sb.ao3Completed != null) this.ao3Completed = sb.ao3Completed;
            this.isAo3Cached = sb.isAo3Cached;
        } else if (src instanceof FootprintBook) {
            FootprintBook fb = (FootprintBook) src;
            String workId = fb.peekAo3WorkId();
            if (workId != null && !workId.isEmpty()) {
                this.ao3BindInfo = new AO3BindInfo(workId);
            }
            if (fb.isAo3WorkCachedOnly()) {
                if (fb.getAo3Title() != null && !fb.getAo3Title().isEmpty()) this.ao3Title = fb.getAo3Title();
                if (fb.getAo3Author() != null && !fb.getAo3Author().isEmpty()) this.ao3Author = fb.getAo3Author();
                if (fb.getAo3Chapters() != null && !fb.getAo3Chapters().isEmpty()) this.ao3Chapters = fb.getAo3Chapters();
                this.ao3Rating = fb.getAo3Rating().name();
                if (!fb.getAo3Category().isEmpty()) this.ao3Category = fb.getAo3Category();
                this.ao3Warning = fb.getAo3Warning().name();
                this.ao3Completed = fb.isAo3Completed();
                this.isAo3Cached = true;
            }
        }
    }

    public String getUri() {
        return uri;
    }

    public void setUri(String uri) {
        this.uri = uri != null ? uri : "";
        if (readingProgress != null) {
            readingProgress.setUri(this.uri);
        }
    }

    @Override
    public String getFileName() {
        return fileName != null ? fileName : "";
    }

    public void setFileName(String fileName) {
        this.fileName = fileName != null ? fileName.trim() : "";
        parseFileNameProperties();
    }

    @Override
    public String getDisplayName() {
        return (displayName != null && !displayName.trim().isEmpty()) ? displayName : resolveUnknownDocumentTitle();
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName != null ? displayName.trim() : "";
        this.fileName = buildFileName(this.displayName, this.format);
    }

    @Override
    public String getDisplayTitle() {
        String ao3 = getAo3Title();
        if (ao3 != null && !ao3.isEmpty()) {
            return ao3;
        }
        return getDisplayName();
    }

    @Override
    public String getTitle() {
        return getDisplayTitle();
    }

    public String getAo3Title() {
        if (ao3Title != null && !ao3Title.trim().isEmpty()) {
            return ao3Title.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.title.isEmpty()) {
            this.ao3Title = meta.title;
            if (meta.author != null && !meta.author.isEmpty() && (ao3Author == null || ao3Author.isEmpty())) {
                this.ao3Author = meta.author;
            }
            if (meta.chapters != null && !meta.chapters.isEmpty() && (ao3Chapters == null || ao3Chapters.isEmpty())) {
                this.ao3Chapters = meta.chapters;
            }
            return this.ao3Title;
        }
        return null;
    }

    public void setAo3Title(String ao3Title) {
        this.ao3Title = ao3Title != null ? ao3Title.trim() : null;
    }

    public String getAo3Author() {
        if (ao3Author != null && !ao3Author.trim().isEmpty()) {
            return ao3Author.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.author.isEmpty()) {
            this.ao3Author = meta.author;
            return this.ao3Author;
        }
        return null;
    }

    public void setAo3Author(String ao3Author) {
        this.ao3Author = ao3Author != null ? ao3Author.trim() : null;
    }

    public String getAo3Chapters() {
        if (ao3Chapters != null && !ao3Chapters.trim().isEmpty()) {
            return ao3Chapters.trim();
        }
        Ao3Utils.Ao3WorkMetadata meta = resolveCachedMetadata();
        if (meta != null && !meta.chapters.isEmpty()) {
            this.ao3Chapters = meta.chapters;
            return this.ao3Chapters;
        }
        return null;
    }

    public void setAo3Chapters(String ao3Chapters) {
        this.ao3Chapters = ao3Chapters != null ? ao3Chapters.trim() : null;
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

    public void setAo3Rating(String ao3Rating) {
        this.ao3Rating = ao3Rating != null ? ao3Rating.trim() : null;
    }

    public void setAo3Rating(Ao3Rating rating) {
        this.ao3Rating = rating != null ? rating.name() : null;
    }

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

    public void setAo3Category(String ao3Category) {
        this.ao3Category = ao3Category != null ? ao3Category.trim() : null;
    }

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

    public void setAo3Warning(String ao3Warning) {
        this.ao3Warning = ao3Warning != null ? ao3Warning.trim() : null;
    }

    public void setAo3Warning(Ao3WorkItem.WarningType warning) {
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

    public void setAo3Completed(Boolean ao3Completed) {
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
        if (meta.workId != null && !meta.workId.isEmpty() && !hasAo3Bind()) {
            this.ao3BindInfo = new AO3BindInfo(meta.workId);
        }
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

    public boolean isAo3Work() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return true;
        }
        if ((ao3Title != null && !ao3Title.isEmpty()) || (ao3Author != null && !ao3Author.isEmpty())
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

    @Override
    public String getFormat() {
        return (format != null && !format.trim().isEmpty()) ? format : "TXT";
    }

    public void setFormat(String format) {
        if (format != null && !format.trim().isEmpty()) {
            this.format = format.trim().toUpperCase(Locale.ROOT);
        }
    }

    public long getAddTime() {
        return addTime;
    }

    public void setAddTime(long addTime) {
        this.addTime = addTime;
    }

    @Override
    public long getLastAccessTime() {
        return lastAccessTime > 0 ? lastAccessTime : addTime;
    }

    public void setLastAccessTime(long lastAccessTime) {
        this.lastAccessTime = lastAccessTime;
    }

    @Override
    public int getReadProgressPercent() {
        return readingProgress != null ? readingProgress.getProgressPercent() : 0;
    }

    public void setReadProgressPercent(int readProgressPercent) {
        if (readingProgress == null) {
            readingProgress = ReadingProgress.fromPercent(uri, readProgressPercent);
        } else {
            readingProgress.setProgressPercent(readProgressPercent);
        }
    }

    @Override
    public ReadingProgress getReadingProgress() {
        return readingProgress;
    }

    public void setReadingProgress(ReadingProgress readingProgress) {
        this.readingProgress = readingProgress;
    }

    public AO3BindInfo getAo3BindInfo() {
        if (ao3BindInfo != null && ao3BindInfo.isValid()) {
            return ao3BindInfo;
        }
        if (isHtmlFormat() && uri != null && !uri.isEmpty()) {
            try {
                File file = resolveLocalFile();
                if (file != null && file.exists() && file.isFile()) {
                    Ao3Utils.Ao3WorkMetadata meta = Ao3Utils.extractMetadata(file);
                    if (meta != null && meta.isValid()) {
                        if (!meta.workId.isEmpty()) {
                            this.ao3BindInfo = new AO3BindInfo(meta.workId);
                        }
                        if (!meta.title.isEmpty() && (this.ao3Title == null || this.ao3Title.isEmpty())) {
                            this.ao3Title = meta.title;
                        }
                        if (!meta.author.isEmpty() && (this.ao3Author == null || this.ao3Author.isEmpty())) {
                            this.ao3Author = meta.author;
                        }
                        if (!meta.chapters.isEmpty() && (this.ao3Chapters == null || this.ao3Chapters.isEmpty())) {
                            this.ao3Chapters = meta.chapters;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return ao3BindInfo;
    }

    public void setAo3BindInfo(AO3BindInfo bindInfo) {
        this.ao3BindInfo = bindInfo;
    }

    public boolean hasAo3Bind() {
        AO3BindInfo info = getAo3BindInfo();
        return info != null && info.isValid();
    }

    /**
     * 自动从 fileName 中推导 format 以及 displayName
     */
    private void parseFileNameProperties() {
        if (fileName == null || fileName.isEmpty()) {
            this.format = "TXT";
            this.displayName = resolveUnknownDocumentTitle();
            return;
        }

        String baseName = fileName;
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot > 0 && lastDot < fileName.length() - 1) {
            this.format = fileName.substring(lastDot + 1).toUpperCase(Locale.ROOT);
            baseName = fileName.substring(0, lastDot);
        } else if (this.format == null || this.format.isEmpty()) {
            this.format = "TXT";
        }

        this.displayName = baseName.trim();
        if (this.displayName.isEmpty()) {
            this.displayName = resolveUnknownDocumentTitle();
        }
    }

    /**
     * 根据显示名与格式合成标准文件名
     */
    public static String buildFileName(String displayName, String format) {
        String safeName = (displayName != null && !displayName.trim().isEmpty()) ? displayName.trim() : resolveUnknownDocumentTitle();
        if (format != null && !format.trim().isEmpty()) {
            return safeName + "." + format.trim().toLowerCase(Locale.ROOT);
        }
        return safeName;
    }

    private static String resolveUnknownDocumentTitle() {
        android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(io.github.lecret4.zreader.R.string.common_unknown_document) : "Unknown Document";
    }

    private boolean isHtmlFormat() {
        return "HTML".equalsIgnoreCase(format) || "HTM".equalsIgnoreCase(format);
    }

    public File resolveLocalFile() {
        return resolveLocalFile(this.uri);
    }

    public static File resolveLocalFile(String fileUri) {
        return io.github.lecret4.zreader.storage.StorageUriNormalizer.resolveLocalFile(fileUri);
    }

    /**
     * 判断当前书籍是否对应于指定本地磁盘文件（基于绝对路径、规范路径或纯文件名匹配）
     */
    public boolean matchesFile(File file) {
        if (file == null || uri == null) return false;
        String absPath = file.getAbsolutePath();
        if (absPath.equalsIgnoreCase(uri)) return true;
        try {
            if (file.getCanonicalPath().equalsIgnoreCase(new File(uri).getCanonicalPath())) {
                return true;
            }
        } catch (Exception ignored) {
        }
        String fileDiskName = file.getName();
        if (!fileDiskName.isEmpty()) {
            if (fileName != null && fileDiskName.equalsIgnoreCase(fileName)) return true;
            if (displayName != null && fileDiskName.equalsIgnoreCase(displayName)) return true;
            String bookFileName = FileUtils.extractFileName(uri);
            if (!bookFileName.isEmpty() && fileDiskName.equalsIgnoreCase(bookFileName)) return true;
        }
        return false;
    }

    /**
     * 序列化为 JSON：
     * 存储 uri, fileName, format, addTime, lastAccessTime, ao3BindInfo 及 readingProgress。
     */
    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("uri", uri);
            json.put("fileName", fileName);
            json.put("format", format);
            json.put("addTime", addTime);
            json.put("lastAccessTime", lastAccessTime);
            if (ao3BindInfo != null && ao3BindInfo.isValid()) {
                json.put("ao3BindInfo", ao3BindInfo.toJson());
            }
            if (ao3Title != null && !ao3Title.isEmpty()) {
                json.put("ao3Title", ao3Title);
            }
            if (ao3Author != null && !ao3Author.isEmpty()) {
                json.put("ao3Author", ao3Author);
            }
            if (ao3Chapters != null && !ao3Chapters.isEmpty()) {
                json.put("ao3Chapters", ao3Chapters);
            }
            if (ao3Rating != null && !ao3Rating.isEmpty()) {
                json.put("ao3Rating", ao3Rating);
            }
            if (ao3Category != null && !ao3Category.isEmpty()) {
                json.put("ao3Category", ao3Category);
            }
            if (ao3Warning != null && !ao3Warning.isEmpty()) {
                json.put("ao3Warning", ao3Warning);
            }
            if (ao3Completed != null) {
                json.put("ao3Completed", ao3Completed);
            }
            if (readingProgress != null) {
                json.put("readingProgress", readingProgress.toJson());
            }
        } catch (JSONException ignored) {
        }
        return json;
    }

    /**
     * 从 JSON 反序列化：
     * 读取 fileName 自动推导 displayName，并还原 ao3BindInfo, ao3 元数据与 readingProgress。
     */
    public static ShelfBook fromJson(JSONObject json) {
        if (json == null) return null;
        ShelfBook book = new ShelfBook();
        book.uri = json.optString("uri", "");

        String fName = json.optString("fileName", "");
        if (fName.isEmpty()) {
            fName = json.optString("title", "");
        }
        book.setFileName(fName);

        if (json.has("format")) {
            book.setFormat(json.optString("format", book.getFormat()));
        }

        book.addTime = json.optLong("addTime", System.currentTimeMillis());
        book.lastAccessTime = json.optLong("lastAccessTime", book.addTime);

        if (json.has("ao3BindInfo")) {
            book.ao3BindInfo = AO3BindInfo.fromJson(json.optJSONObject("ao3BindInfo"));
        }

        if (json.has("ao3Title")) {
            book.ao3Title = json.optString("ao3Title", null);
        }
        if (json.has("ao3Author")) {
            book.ao3Author = json.optString("ao3Author", null);
        }
        if (json.has("ao3Chapters")) {
            book.ao3Chapters = json.optString("ao3Chapters", null);
        }
        if (json.has("ao3Rating")) {
            book.ao3Rating = json.optString("ao3Rating", null);
        }
        if (json.has("ao3Category")) {
            book.ao3Category = json.optString("ao3Category", null);
        }
        if (json.has("ao3Warning")) {
            book.ao3Warning = json.optString("ao3Warning", null);
        }
        if (json.has("ao3Completed")) {
            book.ao3Completed = json.optBoolean("ao3Completed");
        }

        if (json.has("readingProgress")) {
            book.readingProgress = ReadingProgress.fromJson(json.optJSONObject("readingProgress"));
        } else if (json.has("readProgressPercent")) {
            int pct = json.optInt("readProgressPercent", 0);
            book.readingProgress = ReadingProgress.fromPercent(book.uri, pct);
        }

        return book;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        if (o instanceof File) {
            return matchesFile((File) o);
        }
        if (o instanceof String) {
            String str = (String) o;
            if (str.equalsIgnoreCase(uri)) return true;
            if (fileName != null && str.equalsIgnoreCase(fileName)) return true;
            String fName = FileUtils.extractFileName(uri);
            if (!fName.isEmpty() && fName.equalsIgnoreCase(FileUtils.extractFileName(str))) return true;
            return false;
        }
        if (getClass() != o.getClass()) return false;
        ShelfBook shelfBook = (ShelfBook) o;
        if (Objects.equals(uri, shelfBook.uri)) return true;
        if (uri != null && shelfBook.uri != null) {
            String f1 = FileUtils.extractFileName(uri);
            String f2 = FileUtils.extractFileName(shelfBook.uri);
            if (!f1.isEmpty() && f1.equalsIgnoreCase(f2)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int hashCode() {
        return Objects.hash(uri);
    }
}
