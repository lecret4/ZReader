package io.github.lecret4.zreader.util;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.RandomAccessSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 作品辅助工具中枢 (Ao3Utils)
 * 提供 AO3 HTML 结构检测、元数据快速提取与内存/异步懒加载服务。
 */
public final class Ao3Utils {

    public static final int SAMPLE_HEADER_BYTES = 49152; // 采样首部 48KB，涵盖所有 preface 与 meta 信息
    private static final int EXTENDED_HEADER_BYTES = 196608; // 标签极多时扩充采样至 192KB 以覆盖 Stats
    private static final int HEAD_SKIP_CHUNK_BYTES = 16384; // 跳过超大 <head>/<style> 时的流式块大小
    private static final int MAX_HEAD_SKIP_BYTES = 1024 * 1024; // 跳过超大 <head> 的上限 (1MB)
    private static final int BODY_MIN_TAIL_CHARS = 16384; // 首屏已读到足够 <body> 正文时直接早退

    private static final Pattern AO3_ORIGIN_URL_PATTERN = Pattern.compile(
            "https?://(?:www\\.)?archiveofourown\\.org/works/(\\d+)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern MESSAGE_TITLE_PATTERN = Pattern.compile(
            "<p\\s+class=[\"']message[\"'][^>]*>\\s*<b>(.*?)</b>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern H1_TITLE_PATTERN = Pattern.compile(
            "<h1[^>]*>(.*?)</h1>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern HEAD_TITLE_PATTERN = Pattern.compile(
            "<title[^>]*>(.*?)(?:\\s*-\\s*.*)?</title>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern BYLINE_PATTERN = Pattern.compile(
            "<div\\s+class=[\"']byline[\"'][^>]*>(.*?)</div>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern STATS_DD_PATTERN = Pattern.compile(
            "<dt[^>]*>\\s*Stats\\s*:?\\s*</dt>\\s*<dd[^>]*>(.*?)</dd>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern CHAPTERS_PATTERN = Pattern.compile(
            "Chapters:\\s*(\\d+[\\s\\u00A0]*/[\\s\\u00A0]*(?:\\d+|\\?))",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern WORDS_PATTERN = Pattern.compile(
            "Words:\\s*([0-9,]+)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PUBLISHED_DATE_PATTERN = Pattern.compile(
            "Published:\\s*(\\d{4}-\\d{2}-\\d{2})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern UPDATED_DATE_PATTERN = Pattern.compile(
            "Updated:\\s*(\\d{4}-\\d{2}-\\d{2})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern COMPLETED_DATE_PATTERN = Pattern.compile(
            "Completed:\\s*(\\d{4}-\\d{2}-\\d{2})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern RATING_PATTERN = Pattern.compile(
            "<dt[^>]*>\\s*Rating\\s*:?\\s*</dt>\\s*<dd[^>]*>(.*?)</dd>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern WARNING_PATTERN = Pattern.compile(
            "<dt[^>]*>\\s*Archive\\s+Warnings?\\s*:\\s*</dt>\\s*<dd[^>]*>(.*?)</dd>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern CATEGORY_PATTERN = Pattern.compile(
            "<dt[^>]*>\\s*Categor(?:y|ies)\\s*:\\s*</dt>\\s*<dd[^>]*>(.*?)</dd>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern STATS_COMPLETED_PATTERN = Pattern.compile(
            "Completed:\\s*\\d{4}-\\d{2}-\\d{2}",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");

    private static final Pattern NUMERIC_ENTITY_PATTERN = Pattern.compile(
            "&#(?:x([0-9a-fA-F]+)|([0-9]+));"
    );

    private static final Map<String, String> COMMON_ENTITIES = new HashMap<>();
    static {
        COMMON_ENTITIES.put("quot", "\"");
        COMMON_ENTITIES.put("amp", "&");
        COMMON_ENTITIES.put("apos", "'");
        COMMON_ENTITIES.put("lt", "<");
        COMMON_ENTITIES.put("gt", ">");
        COMMON_ENTITIES.put("nbsp", " ");
        COMMON_ENTITIES.put("ensp", " ");
        COMMON_ENTITIES.put("emsp", " ");
        COMMON_ENTITIES.put("thinsp", " ");
        COMMON_ENTITIES.put("mdash", "—");
        COMMON_ENTITIES.put("ndash", "–");
        COMMON_ENTITIES.put("hellip", "…");
        COMMON_ENTITIES.put("lsquo", "‘");
        COMMON_ENTITIES.put("rsquo", "’");
        COMMON_ENTITIES.put("ldquo", "“");
        COMMON_ENTITIES.put("rdquo", "”");
        COMMON_ENTITIES.put("sbquo", "‚");
        COMMON_ENTITIES.put("bdquo", "„");
        COMMON_ENTITIES.put("laquo", "«");
        COMMON_ENTITIES.put("raquo", "»");
        COMMON_ENTITIES.put("bull", "•");
        COMMON_ENTITIES.put("middot", "·");
        COMMON_ENTITIES.put("copy", "©");
        COMMON_ENTITIES.put("reg", "®");
        COMMON_ENTITIES.put("trade", "™");
        COMMON_ENTITIES.put("deg", "°");
        COMMON_ENTITIES.put("plusmn", "±");
        COMMON_ENTITIES.put("times", "×");
        COMMON_ENTITIES.put("divide", "÷");
    }

    // 内存元数据缓存（以文件绝对路径或 URI 为 Key），保证高频访问零 I/O 开销
    private static final Map<String, Ao3WorkMetadata> METADATA_CACHE = new ConcurrentHashMap<>();

    // 守护线程池执行后台文件采样与元数据解析
    private static final ExecutorService ASYNC_EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "Ao3Utils-AsyncLoader");
        t.setDaemon(true);
        return t;
    });

    private static void postToMainThread(@NonNull Runnable action) {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null) {
                new Handler(mainLooper).post(action);
                return;
            }
        } catch (Throwable ignored) {
        }
        action.run();
    }

    private Ao3Utils() {}

    /**
     * AO3 作品核心元数据结构
     */
    public static class Ao3WorkMetadata implements Serializable {
        private static final long serialVersionUID = 3L;

        public final String workId;
        public final String title;
        public final String author;
        public final String chapters;
        public final Ao3Rating rating;
        public final String category;
        public final Ao3WorkItem.WarningType warning;
        public final boolean completed;
        public final long wordsCount;
        public final String publishedDate;
        public final String updatedDate;

        public Ao3WorkMetadata(String workId, String title, String author, String chapters) {
            this(workId, title, author, chapters, Ao3Rating.NOT_RATED, "", Ao3WorkItem.WarningType.NONE, computeCompleted(chapters));
        }

        public Ao3WorkMetadata(String workId, String title, String author, String chapters,
                               Ao3Rating rating, String category, Ao3WorkItem.WarningType warning, boolean completed) {
            this(workId, title, author, chapters, rating, category, warning, completed, -1L, "", "");
        }

        public Ao3WorkMetadata(String workId, String title, String author, String chapters,
                               Ao3Rating rating, String category, Ao3WorkItem.WarningType warning, boolean completed,
                               long wordsCount, String publishedDate, String updatedDate) {
            this.workId = workId != null ? workId.trim() : "";
            this.title = title != null ? title.trim() : "";
            this.author = author != null ? author.trim() : "";
            this.chapters = chapters != null ? chapters.trim() : "";
            this.rating = rating != null ? rating : Ao3Rating.NOT_RATED;
            this.category = category != null ? category.trim() : "";
            this.warning = warning != null ? warning : Ao3WorkItem.WarningType.NONE;
            this.completed = completed;
            this.wordsCount = wordsCount >= 0L ? wordsCount : -1L;
            this.publishedDate = publishedDate != null ? publishedDate.trim() : "";
            this.updatedDate = updatedDate != null ? updatedDate.trim() : "";
        }

        private static boolean computeCompleted(String chapters) {
            if (chapters == null || chapters.isEmpty() || chapters.contains("?")) return false;
            String[] parts = chapters.split("/");
            return parts.length == 2 && parts[0].trim().equals(parts[1].trim());
        }

        public boolean isValid() {
            return !workId.isEmpty() || !title.isEmpty();
        }

        public boolean isCompleted() {
            return completed || computeCompleted(chapters);
        }

        @NonNull
        public String getEffectiveUpdatedDate() {
            if (!updatedDate.isEmpty()) {
                return updatedDate;
            }
            return publishedDate;
        }

        @NonNull
        @Override
        public String toString() {
            return "Ao3WorkMetadata{" +
                    "workId='" + workId + '\'' +
                    ", title='" + title + '\'' +
                    ", author='" + author + '\'' +
                    ", chapters='" + chapters + '\'' +
                    ", rating=" + rating +
                    ", category='" + category + '\'' +
                    ", warning=" + warning +
                    ", completed=" + completed +
                    ", wordsCount=" + wordsCount +
                    ", publishedDate='" + publishedDate + '\'' +
                    ", updatedDate='" + updatedDate + '\'' +
                    '}';
        }
    }

    @FunctionalInterface
    public interface MetadataCallback {
        void onLoaded(@Nullable Ao3WorkMetadata metadata);
    }

    // =========================================================================
    // 快速检测能力
    // =========================================================================

    /**
     * 快速判断指定本地文件是否为合法有效的 AO3 作品 HTML 文件
     */
    public static boolean isAo3Work(@Nullable File file) {
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0) {
            return false;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".html") && !name.endsWith(".htm")) {
            return false;
        }
        String cacheKey = file.getAbsolutePath();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            return cached.isValid();
        }
        String sample = readCandidateHtml(file, false);
        boolean isAo3 = isAo3Work(sample);
        if (isAo3) {
            Ao3WorkMetadata meta = extractMetadata(sample);
            METADATA_CACHE.put(cacheKey, meta);
        }
        return isAo3;
    }

    /**
     * 快速判断指定文本/采样头部是否符合 AO3 结构特征
     */
    public static boolean isAo3Work(@Nullable String sample) {
        if (sample == null || sample.isEmpty()) {
            return false;
        }
        boolean hasAo3Identity = sample.contains("archiveofourown.org") || sample.contains("Archive of Our Own");
        if (!hasAo3Identity) {
            return false;
        }

        int markerCount = 0;
        if (sample.contains("id=\"preface\"") || sample.contains("id='preface'")) markerCount++;
        if (sample.contains("class=\"userstuff\"") || sample.contains("class='userstuff'")) markerCount++;
        if (sample.contains("class=\"tags\"") || sample.contains("class='tags'") || sample.contains("<dl class=\"tags\">")) markerCount++;
        if (sample.contains("class=\"byline\"") || sample.contains("class='byline'")) markerCount++;
        if (sample.contains("id=\"chapters\"") || sample.contains("id='chapters'")) markerCount++;
        if (sample.contains("class=\"message\"") || sample.contains("class='message'")) markerCount++;
        if (AO3_ORIGIN_URL_PATTERN.matcher(sample).find()) markerCount++;

        return markerCount >= 2;
    }

    /**
     * 快速判断指定 Content/File URI 是否为合法有效的 AO3 作品 HTML 文件
     */
    public static boolean isAo3Work(@Nullable Context context, @Nullable Uri uri) {
        if (context == null || uri == null) {
            return false;
        }
        String cacheKey = uri.toString();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            return cached.isValid();
        }
        String sample = readCandidateHtml(context, uri, false);
        boolean isAo3 = isAo3Work(sample);
        if (isAo3) {
            Ao3WorkMetadata meta = extractMetadata(sample);
            METADATA_CACHE.put(cacheKey, meta);
        }
        return isAo3;
    }

    /**
     * 快速判断 Document 是否为 AO3 作品
     */
    public static boolean isAo3Work(@Nullable Document document) {
        String sample = readCandidateHtml(document, false);
        return !sample.isEmpty() && isAo3Work(sample);
    }

    @NonNull
    public static String readCandidateHtml(@Nullable Document document, boolean forMetadata) {
        if (document == null) return "";
        String fileType = document.getFileType();
        if (fileType == null || (!fileType.equalsIgnoreCase(".html") && !fileType.equalsIgnoreCase(".htm"))) {
            return "";
        }
        RandomAccessSource source = document.getSource();
        if (source == null) {
            try {
                long totalLen = document.getSourceLength();
                if (totalLen <= 0) return "";
                long sampleLen = Math.min(SAMPLE_HEADER_BYTES, totalLen);
                CharSequence sample = document.getText(0, sampleLen);
                return sample != null ? sample.toString() : "";
            } catch (Throwable t) {
                return "";
            }
        }
        Charset charset = document.getCharset() != null ? document.getCharset() : StandardCharsets.UTF_8;
        final long[] cursor = {0L};
        return readCandidateHtml((buf, off, len) -> {
            synchronized (source) {
                long totalLen = source.length();
                if (cursor[0] >= totalLen) {
                    return -1;
                }
                int toRead = (int) Math.min(len, totalLen - cursor[0]);
                byte[] chunk = source.readRange(cursor[0], cursor[0] + toRead);
                if (chunk.length == 0) {
                    return -1;
                }
                System.arraycopy(chunk, 0, buf, off, chunk.length);
                cursor[0] += chunk.length;
                return chunk.length;
            }
        }, charset, forMetadata);
    }

    @NonNull
    private static String readCandidateHtml(@Nullable File file, boolean forMetadata) {
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0) {
            return "";
        }
        try (InputStream in = new FileInputStream(file)) {
            return readCandidateHtml(in::read, StandardCharsets.UTF_8, forMetadata);
        } catch (Exception ignored) {
            return "";
        }
    }

    @NonNull
    private static String readCandidateHtml(@Nullable Context context, @Nullable Uri uri, boolean forMetadata) {
        if (context == null || uri == null) {
            return "";
        }
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return "";
            }
            return readCandidateHtml(in::read, StandardCharsets.UTF_8, forMetadata);
        } catch (Exception ignored) {
            return "";
        }
    }

    // =========================================================================
    // 快速元数据提领与解析
    // =========================================================================

    /**
     * 快速提领本地 HTML 文件中的完整 AO3 作品元数据（带内存缓存）
     */
    @NonNull
    public static Ao3WorkMetadata extractMetadata(@Nullable File file) {
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0) {
            return new Ao3WorkMetadata("", "", "", "");
        }
        String cacheKey = file.getAbsolutePath();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        String sample = readCandidateHtml(file, true);
        Ao3WorkMetadata meta = extractMetadata(sample);
        METADATA_CACHE.put(cacheKey, meta);
        return meta;
    }

    /**
     * 快速提领指定 URI 中的完整 AO3 作品元数据（带内存缓存）
     */
    @NonNull
    public static Ao3WorkMetadata extractMetadata(@Nullable Context context, @Nullable Uri uri) {
        if (context == null || uri == null) {
            return new Ao3WorkMetadata("", "", "", "");
        }
        String cacheKey = uri.toString();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        String sample = readCandidateHtml(context, uri, true);
        if (sample.isEmpty()) {
            return new Ao3WorkMetadata("", "", "", "");
        }
        Ao3WorkMetadata meta = extractMetadata(sample);
        METADATA_CACHE.put(cacheKey, meta);
        return meta;
    }

    /**
     * 从 Document 首部采样提取 AO3 作品完整元数据
     */
    @NonNull
    public static Ao3WorkMetadata extractMetadata(@Nullable Document document) {
        String sample = readCandidateHtml(document, true);
        if (sample.isEmpty()) {
            return new Ao3WorkMetadata("", "", "", "");
        }
        return extractMetadata(sample);
    }

    /**
     * 从 HTML 片段/采样头部解析提取 AO3 作品完整元数据
     */
    @NonNull
    public static Ao3WorkMetadata extractMetadata(@Nullable String htmlContent) {
        if (htmlContent == null || htmlContent.isEmpty()) {
            return new Ao3WorkMetadata("", "", "", "");
        }
        htmlContent = stripStyleAndScriptBlocks(htmlContent);

        // 1. 作品 ID
        String workId = "";
        Matcher idMatcher = AO3_ORIGIN_URL_PATTERN.matcher(htmlContent);
        if (idMatcher.find()) {
            workId = idMatcher.group(1);
        }

        // 2. 作品名称
        String title = "";
        Matcher msgMatcher = MESSAGE_TITLE_PATTERN.matcher(htmlContent);
        if (msgMatcher.find()) {
            title = unescapeHtml(stripHtmlTags(msgMatcher.group(1))).trim();
        }
        if (title.isEmpty()) {
            Matcher h1Matcher = H1_TITLE_PATTERN.matcher(htmlContent);
            if (h1Matcher.find()) {
                title = unescapeHtml(stripHtmlTags(h1Matcher.group(1))).trim();
            }
        }
        if (title.isEmpty()) {
            Matcher headTitleMatcher = HEAD_TITLE_PATTERN.matcher(htmlContent);
            if (headTitleMatcher.find()) {
                title = unescapeHtml(stripHtmlTags(headTitleMatcher.group(1))).trim();
            }
        }

        // 3. 作者名称
        String author = "";
        Matcher bylineMatcher = BYLINE_PATTERN.matcher(htmlContent);
        if (bylineMatcher.find()) {
            String rawAuthor = unescapeHtml(stripHtmlTags(bylineMatcher.group(1))).trim();
            if (rawAuthor.toLowerCase(Locale.ROOT).startsWith("by ")) {
                rawAuthor = rawAuthor.substring(3).trim();
            }
            author = rawAuthor;
        }

        // 4. 简洁连载信息与 Stats 统计 (比如 "11/21", "21/21", "25/?", Words, Published, Updated)
        String statsScope = htmlContent;
        Matcher statsDdMatcher = STATS_DD_PATTERN.matcher(htmlContent);
        if (statsDdMatcher.find()) {
            statsScope = statsDdMatcher.group(1);
        }

        String chapters = "";
        Matcher chaptersMatcher = CHAPTERS_PATTERN.matcher(statsScope);
        if (chaptersMatcher.find()) {
            chapters = chaptersMatcher.group(1).replaceAll("[\\s\\u00A0]+", "");
        }

        long wordsCount = -1L;
        Matcher wordsMatcher = WORDS_PATTERN.matcher(statsScope);
        if (wordsMatcher.find()) {
            try {
                wordsCount = Long.parseLong(wordsMatcher.group(1).replace(",", "").trim());
            } catch (Exception ignored) {
            }
        }

        String publishedDate = "";
        Matcher pubMatcher = PUBLISHED_DATE_PATTERN.matcher(statsScope);
        if (pubMatcher.find()) {
            publishedDate = pubMatcher.group(1).trim();
        }

        String updatedDate = "";
        Matcher updMatcher = UPDATED_DATE_PATTERN.matcher(statsScope);
        if (updMatcher.find()) {
            updatedDate = updMatcher.group(1).trim();
        } else {
            Matcher compMatcher = COMPLETED_DATE_PATTERN.matcher(statsScope);
            if (compMatcher.find()) {
                updatedDate = compMatcher.group(1).trim();
            }
        }

        // 5. 分级 (G/T/M/E/?)
        Ao3Rating rating = Ao3Rating.NOT_RATED;
        Matcher ratingMatcher = RATING_PATTERN.matcher(htmlContent);
        if (ratingMatcher.find()) {
            String rText = unescapeHtml(stripHtmlTags(ratingMatcher.group(1))).trim().toLowerCase(Locale.ROOT);
            if (rText.contains("explicit")) {
                rating = Ao3Rating.EXPLICIT;
            } else if (rText.contains("mature")) {
                rating = Ao3Rating.MATURE;
            } else if (rText.contains("teen")) {
                rating = Ao3Rating.TEEN;
            } else if (rText.contains("general")) {
                rating = Ao3Rating.GENERAL;
            } else if (rText.contains("not rated")) {
                rating = Ao3Rating.NOT_RATED;
            }
        }

        // 6. 配对取向 (M/M, F/M, F/F, Multi, Other, Gen)
        String category = "";
        Matcher catMatcher = CATEGORY_PATTERN.matcher(htmlContent);
        if (catMatcher.find()) {
            category = unescapeHtml(stripHtmlTags(catMatcher.group(1))).trim();
        }

        // 7. 预警 (– / ! / ?)
        Ao3WorkItem.WarningType warning = Ao3WorkItem.WarningType.NONE;
        Matcher warnMatcher = WARNING_PATTERN.matcher(htmlContent);
        if (warnMatcher.find()) {
            String wText = unescapeHtml(stripHtmlTags(warnMatcher.group(1))).trim().toLowerCase(Locale.ROOT);
            if (wText.contains("choose not") || wText.contains("chose not")) {
                warning = Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE;
            } else if (wText.contains("violence") || wText.contains("death") || wText.contains("underage") || wText.contains("rape") || wText.contains("non-con")) {
                warning = Ao3WorkItem.WarningType.APPLIED;
            } else if (wText.contains("no archive")) {
                warning = Ao3WorkItem.WarningType.NONE;
            }
        }

        // 8. 完结状态
        boolean isCompleted = false;
        if (!chapters.isEmpty() && !chapters.contains("?")) {
            String[] parts = chapters.split("/");
            if (parts.length == 2 && parts[0].trim().equals(parts[1].trim())) {
                isCompleted = true;
            }
        }
        if (!isCompleted && STATS_COMPLETED_PATTERN.matcher(statsScope).find()) {
            isCompleted = true;
        }

        return new Ao3WorkMetadata(workId, title, author, chapters, rating, category, warning, isCompleted, wordsCount, publishedDate, updatedDate);
    }

    // =========================================================================
    // 单项便捷获取方法
    // =========================================================================

    @Nullable
    public static String extractWorkId(@Nullable File file) {
        return extractMetadata(file).workId;
    }

    @Nullable
    public static String extractWorkId(@Nullable String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = AO3_ORIGIN_URL_PATTERN.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    @Nullable
    public static String extractTitle(@Nullable File file) {
        return extractMetadata(file).title;
    }

    @Nullable
    public static String extractTitle(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).title;
    }

    @Nullable
    public static String extractAuthor(@Nullable File file) {
        return extractMetadata(file).author;
    }

    @Nullable
    public static String extractAuthor(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).author;
    }

    @Nullable
    public static String extractChapters(@Nullable File file) {
        return extractMetadata(file).chapters;
    }

    @Nullable
    public static String extractChapters(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).chapters;
    }

    @NonNull
    public static Ao3Rating extractRating(@Nullable File file) {
        return extractMetadata(file).rating;
    }

    @NonNull
    public static Ao3Rating extractRating(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).rating;
    }

    @NonNull
    public static Ao3Rating extractRating(@Nullable Document document) {
        return extractMetadata(document).rating;
    }

    @NonNull
    public static String extractCategory(@Nullable File file) {
        return extractMetadata(file).category;
    }

    @NonNull
    public static String extractCategory(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).category;
    }

    @NonNull
    public static Ao3WorkItem.WarningType extractWarning(@Nullable File file) {
        return extractMetadata(file).warning;
    }

    @NonNull
    public static Ao3WorkItem.WarningType extractWarning(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).warning;
    }

    public static boolean isCompletedWork(@Nullable File file) {
        return extractMetadata(file).completed;
    }

    public static boolean isCompletedWork(@Nullable String htmlContent) {
        return extractMetadata(htmlContent).completed;
    }

    // =========================================================================
    // 异步懒加载与缓存管理 (支撑上万书籍极速流畅展示)
    // =========================================================================

    @Nullable
    public static Ao3WorkMetadata getCachedMetadata(@Nullable String cacheKey) {
        if (cacheKey == null) return null;
        return METADATA_CACHE.get(cacheKey);
    }

    public static void cacheMetadata(@Nullable String cacheKey, @Nullable Ao3WorkMetadata metadata) {
        if (cacheKey != null && metadata != null) {
            METADATA_CACHE.put(cacheKey, metadata);
        }
    }

    public static void invalidateCache(@Nullable String cacheKey) {
        if (cacheKey != null && !cacheKey.trim().isEmpty()) {
            METADATA_CACHE.remove(cacheKey);
            METADATA_CACHE.remove(cacheKey.trim());
        }
    }

    public static void invalidateCacheForFile(@Nullable File file) {
        if (file != null) {
            METADATA_CACHE.remove(file.getAbsolutePath());
        }
    }

    public static void clearCache() {
        METADATA_CACHE.clear();
    }

    /**
     * 异步懒加载指定文件的 AO3 元数据，在后台线程解析，在主线程回调
     */
    public static void loadMetadataAsync(@Nullable File file, @NonNull MetadataCallback callback) {
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0) {
            callback.onLoaded(null);
            return;
        }

        String cacheKey = file.getAbsolutePath();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            callback.onLoaded(cached);
            return;
        }

        ASYNC_EXECUTOR.execute(() -> {
            Ao3WorkMetadata meta = extractMetadata(file);
            postToMainThread(() -> callback.onLoaded(meta));
        });
    }

    /**
     * 异步懒加载指定 URI 的 AO3 元数据，在后台线程解析，在主线程回调
     */
    public static void loadMetadataAsync(@Nullable Context context, @Nullable Uri uri, @NonNull MetadataCallback callback) {
        if (context == null || uri == null) {
            callback.onLoaded(null);
            return;
        }
        String cacheKey = uri.toString();
        Ao3WorkMetadata cached = METADATA_CACHE.get(cacheKey);
        if (cached != null) {
            callback.onLoaded(cached);
            return;
        }
        Context appContext = context.getApplicationContext();
        ASYNC_EXECUTOR.execute(() -> {
            Ao3WorkMetadata meta = extractMetadata(appContext, uri);
            postToMainThread(() -> callback.onLoaded(meta));
        });
    }

    // =========================================================================
    // 两段式跳过 <head>/<style> 的高性能 HTML 采样与文本清理
    // =========================================================================

    private interface ByteChunkReader {
        int read(byte[] buffer, int offset, int length) throws IOException;
    }

    @NonNull
    private static String readCandidateHtml(@NonNull ByteChunkReader reader,
                                            @NonNull Charset charset,
                                            boolean forMetadata) {
        try {
            byte[] initialBytes = readBytes(reader, SAMPLE_HEADER_BYTES);
            if (initialBytes.length == 0) {
                return "";
            }
            String initialSample = new String(initialBytes, charset);

            if (isAo3Work(initialSample)) {
                if (!forMetadata || initialSample.contains("Chapters:") || initialBytes.length < SAMPLE_HEADER_BYTES) {
                    return initialSample;
                }
                byte[] extra = readBytes(reader, EXTENDED_HEADER_BYTES - initialBytes.length);
                if (extra.length == 0) {
                    return initialSample;
                }
                byte[] combined = new byte[initialBytes.length + extra.length];
                System.arraycopy(initialBytes, 0, combined, 0, initialBytes.length);
                System.arraycopy(extra, 0, combined, initialBytes.length, extra.length);
                return new String(combined, charset);
            }

            int bodyIdx = indexOfBodyTag(initialSample);
            if (bodyIdx >= 0) {
                int capturedBodyChars = initialSample.length() - bodyIdx;
                if (capturedBodyChars >= BODY_MIN_TAIL_CHARS || initialBytes.length < SAMPLE_HEADER_BYTES) {
                    return initialSample;
                }
                int targetRead = forMetadata ? EXTENDED_HEADER_BYTES : SAMPLE_HEADER_BYTES;
                byte[] extra = readBytes(reader, targetRead);
                String bodyTail = initialSample.substring(bodyIdx) + new String(extra, charset);
                if (!forMetadata && bodyTail.length() > SAMPLE_HEADER_BYTES) {
                    bodyTail = bodyTail.substring(0, SAMPLE_HEADER_BYTES);
                }
                return extractTitleTag(initialSample) + bodyTail;
            }

            if (initialBytes.length < SAMPLE_HEADER_BYTES || !hasHtmlHeadOrAo3Hint(initialSample)) {
                return initialSample;
            }

            // 未能在前 48KB 到达 <body>（典型如超大 Work Skin CSS 或网页保存版样式），流式跳过 <head>
            byte[] chunkBuf = new byte[HEAD_SKIP_CHUNK_BYTES];
            String tailOverlap = initialSample.length() > 16
                    ? initialSample.substring(initialSample.length() - 16)
                    : initialSample;
            int skippedBytes = 0;

            while (skippedBytes < MAX_HEAD_SKIP_BYTES) {
                int read = reader.read(chunkBuf, 0, chunkBuf.length);
                if (read <= 0) {
                    break;
                }
                skippedBytes += read;
                String chunkStr = tailOverlap + new String(chunkBuf, 0, read, charset);
                int foundBody = indexOfBodyTag(chunkStr);
                if (foundBody >= 0) {
                    byte[] bodyBytes = readBytes(reader, SAMPLE_HEADER_BYTES);
                    String bodySample = chunkStr.substring(foundBody) + new String(bodyBytes, charset);
                    if (forMetadata && !bodySample.contains("Chapters:") && bodyBytes.length == SAMPLE_HEADER_BYTES) {
                        byte[] extendedBytes = readBytes(reader, EXTENDED_HEADER_BYTES - SAMPLE_HEADER_BYTES);
                        if (extendedBytes.length > 0) {
                            bodySample = bodySample + new String(extendedBytes, charset);
                        }
                    }
                    return extractTitleTag(initialSample) + bodySample;
                }
                tailOverlap = chunkStr.length() > 16
                        ? chunkStr.substring(chunkStr.length() - 16)
                        : chunkStr;
            }
            return initialSample;
        } catch (Throwable ignored) {
            return "";
        }
    }

    @NonNull
    private static byte[] readBytes(@NonNull ByteChunkReader reader, int maxBytes) throws IOException {
        if (maxBytes <= 0) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, SAMPLE_HEADER_BYTES));
        byte[] buf = new byte[Math.min(16384, maxBytes)];
        int remaining = maxBytes;
        while (remaining > 0) {
            int read = reader.read(buf, 0, Math.min(buf.length, remaining));
            if (read <= 0) {
                break;
            }
            out.write(buf, 0, read);
            remaining -= read;
        }
        return out.toByteArray();
    }

    private static int indexOfBodyTag(@NonNull String html) {
        String lower = html.toLowerCase(Locale.ROOT);
        int from = 0;
        while (true) {
            int idx = lower.indexOf("<body", from);
            if (idx < 0) {
                return -1;
            }
            int after = idx + 5;
            if (after >= lower.length()) {
                return idx;
            }
            char next = lower.charAt(after);
            if (next == '>' || Character.isWhitespace(next) || next == '/') {
                return idx;
            }
            from = after;
        }
    }

    private static boolean hasHtmlHeadOrAo3Hint(@NonNull String sample) {
        if (sample.contains("archiveofourown.org") || sample.contains("Archive of Our Own")) {
            return true;
        }
        String lower = sample.toLowerCase(Locale.ROOT);
        return lower.contains("<style")
                || lower.contains("<head")
                || lower.contains("<script")
                || lower.contains("<!doctype")
                || lower.contains("<html");
    }

    @NonNull
    private static String extractTitleTag(@NonNull String html) {
        String lower = html.toLowerCase(Locale.ROOT);
        int start = lower.indexOf("<title");
        if (start < 0) {
            return "";
        }
        int end = lower.indexOf("</title>", start);
        if (end < 0) {
            return "";
        }
        return html.substring(start, end + 8) + "\n";
    }

    @NonNull
    private static String stripStyleAndScriptBlocks(@NonNull String html) {
        String lower = html.toLowerCase(Locale.ROOT);
        if (!lower.contains("<style") && !lower.contains("<script")) {
            return html;
        }
        StringBuilder sb = new StringBuilder(html.length());
        int pos = 0;
        int len = html.length();
        while (pos < len) {
            int nextStyle = lower.indexOf("<style", pos);
            int nextScript = lower.indexOf("<script", pos);
            int nextTag;
            String closeTag;
            if (nextStyle >= 0 && (nextScript < 0 || nextStyle <= nextScript)) {
                nextTag = nextStyle;
                closeTag = "</style>";
            } else if (nextScript >= 0) {
                nextTag = nextScript;
                closeTag = "</script>";
            } else {
                sb.append(html, pos, len);
                break;
            }

            int afterName = nextTag + (closeTag.equals("</style>") ? 6 : 7);
            if (afterName < len) {
                char c = lower.charAt(afterName);
                if (c != '>' && !Character.isWhitespace(c) && c != '/') {
                    sb.append(html, pos, afterName);
                    pos = afterName;
                    continue;
                }
            }

            int closeIdx = lower.indexOf(closeTag, afterName);
            if (closeIdx < 0) {
                sb.append(html, pos, len);
                break;
            }
            sb.append(html, pos, nextTag);
            pos = closeIdx + closeTag.length();
        }
        return sb.toString();
    }

    // =========================================================================
    // 文本与 HTML 工具方法
    // =========================================================================

    @NonNull
    public static String readSampleText(@Nullable File file, int maxBytes) {
        if (file == null || !file.exists() || !file.isFile() || file.length() == 0) {
            return "";
        }
        int readLen = (int) Math.min(maxBytes > 0 ? maxBytes : SAMPLE_HEADER_BYTES, file.length());
        try (InputStream in = new FileInputStream(file)) {
            return readSampleText(in, readLen);
        } catch (Exception ignored) {
            return "";
        }
    }

    @NonNull
    public static String readSampleText(@Nullable Context context, @Nullable Uri uri, int maxBytes) {
        if (context == null || uri == null) {
            return "";
        }
        int readLen = maxBytes > 0 ? maxBytes : SAMPLE_HEADER_BYTES;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            return readSampleText(in, readLen);
        } catch (Exception ignored) {
            return "";
        }
    }

    @NonNull
    private static String readSampleText(@Nullable InputStream in, int maxBytes) {
        if (in == null || maxBytes <= 0) {
            return "";
        }
        try {
            byte[] buf = new byte[maxBytes];
            int offset = 0;
            while (offset < maxBytes) {
                int read = in.read(buf, offset, maxBytes - offset);
                if (read <= 0) break;
                offset += read;
            }
            if (offset <= 0) return "";
            return new String(buf, 0, offset, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return "";
        }
    }

    @NonNull
    public static String stripHtmlTags(@Nullable String input) {
        if (input == null) return "";
        return HTML_TAG_PATTERN.matcher(input).replaceAll("");
    }

    @NonNull
    public static String unescapeHtml(@Nullable String input) {
        if (input == null || !input.contains("&")) return input != null ? input : "";

        for (Map.Entry<String, String> entry : COMMON_ENTITIES.entrySet()) {
            input = input.replace("&" + entry.getKey() + ";", entry.getValue());
        }

        Matcher m = NUMERIC_ENTITY_PATTERN.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String hex = m.group(1);
            String dec = m.group(2);
            try {
                int codePoint = (hex != null) ? Integer.parseInt(hex, 16) : Integer.parseInt(dec, 10);
                if (Character.isValidCodePoint(codePoint)) {
                    m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(codePoint))));
                } else {
                    m.appendReplacement(sb, "");
                }
            } catch (Exception e) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
