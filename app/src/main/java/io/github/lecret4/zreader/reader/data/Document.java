package io.github.lecret4.zreader.reader.data;

import android.content.Context;

import io.github.lecret4.zreader.reader.parser.DocumentParser;
import io.github.lecret4.zreader.reader.parser.DocumentParserFactory;
import io.github.lecret4.zreader.reader.parser.ParseResult;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.util.CharsetDetector;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 核心文档模型 (Document)
 * 基于 RandomAccessSource 构建，专注于提供原始字符的低层文件 IO 接口。
 * 彻底解耦样式信息，支持按字节范围随机只读解码与正文碎片缓存管理。
 */
public class Document implements Closeable {

    public static final int DEFAULT_BLOCK_SIZE = 10000;

    private RandomAccessSource source;
    private String title;
    private String fileType;
    private String documentUri;
    private String language;
    private Charset charset;
    private DocumentParser parser;

    // 1. 正文碎片字符缓存管理
    private final ParsedTextManager textManager = new ParsedTextManager();

    // 2. 章节信息
    private final List<Chapter> chapters = new ArrayList<>();

    // 3. AO3 判定与模型缓存（同一 Document 实例内避免重复扫描和重建）
    private volatile Boolean ao3WorkCached;
    private volatile io.github.lecret4.zreader.reader.ao3.Ao3WorkModel ao3WorkModelCached;

    public static Document fromBookItem(Context context, IBookItem bookItem) throws IOException {
        return FileUtils.parseDocument(context, bookItem);
    }

    public Document(RandomAccessSource source, String title) throws IOException {
        this(source, title, null, null, null);
    }

    public Document(RandomAccessSource source, String title, Charset charset, DocumentParser parser, List<Chapter> chapters) throws IOException {
        this.source = source;
        this.title = (title != null && !title.trim().isEmpty()) ? title.trim() : resolveUnknownDocumentTitle();

        // 提取文件类型后缀（如 .html, .txt 等）
        if (this.title != null) {
            int dot = this.title.lastIndexOf('.');
            if (dot >= 0) {
                this.fileType = this.title.substring(dot).toLowerCase();
            }
        }

        // 自动探测字符编码
        if (charset != null) {
            this.charset = charset;
        } else {
            this.charset = detectCharsetSafe(source);
        }

        // 自动匹配解析器
        if (parser != null) {
            this.parser = parser;
        } else {
            this.parser = DocumentParserFactory.getParser(this.title, source);
        }

        // 章节信息：外部传入；缺失时默认只有一章 [0, 文件名, 0, 文件末尾]
        if (chapters != null && !chapters.isEmpty()) {
            this.chapters.addAll(chapters);
        } else {
            resetToDefaultSingleChapter();
        }
    }

    private void resetToDefaultSingleChapter() {
        this.chapters.clear();
        long endOffset = 0;
        try {
            endOffset = (source != null) ? source.length() : 0;
        } catch (Exception ignored) {
        }
        this.chapters.add(new Chapter(0, this.title, 0, endOffset));
    }

    private Charset detectCharsetSafe(RandomAccessSource src) {
        if (src == null) return StandardCharsets.UTF_8;
        try {
            long totalLen = src.length();
            int sampleSize = (int) Math.min(8192, totalLen);
            if (sampleSize <= 0) return StandardCharsets.UTF_8;

            byte[] sample = src.readRange(0, sampleSize);
            InputStream is = new java.io.ByteArrayInputStream(sample);
            return CharsetDetector.detectCharset(new BufferedInputStream(is));
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title != null ? title : resolveUnknownDocumentTitle();
        this.ao3WorkCached = null;
        this.ao3WorkModelCached = null;
        if (this.fileType == null && this.title != null) {
            int dot = this.title.lastIndexOf('.');
            if (dot >= 0) {
                this.fileType = this.title.substring(dot).toLowerCase();
            }
        }
    }

    private static String resolveUnknownDocumentTitle() {
        Context appCtx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (appCtx != null) ? appCtx.getString(io.github.lecret4.zreader.R.string.common_unknown_document) : "Unknown Document";
    }

    public String getFileType() {
        return fileType;
    }

    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    public boolean isHtml() {
        if (fileType != null) {
            String lower = fileType.toLowerCase();
            return lower.endsWith(".html") || lower.endsWith(".htm") || lower.equals("html") || lower.equals("htm");
        }
        return false;
    }

    public String getDocumentUri() {
        return documentUri;
    }

    @androidx.annotation.Nullable
    public String getLanguage() {
        return language;
    }

    public void setLanguage(@androidx.annotation.Nullable String language) {
        this.language = language;
    }

    public Charset getCharset() {
        return charset;
    }

    public void setCharset(Charset charset) {
        if (charset != null && !charset.equals(this.charset)) {
            this.charset = charset;
            this.ao3WorkCached = null;
            this.ao3WorkModelCached = null;
            // 编码变动，失效已解析的碎片以防乱码
            synchronized (textManager) {
                textManager.clear();
            }
        }
    }

    public DocumentParser getParser() {
        return parser;
    }

    public void setParser(DocumentParser parser) {
        if (parser != null) {
            this.parser = parser;
            this.ao3WorkCached = null;
            this.ao3WorkModelCached = null;
            synchronized (textManager) {
                textManager.clear();
            }
        }
    }

    @androidx.annotation.Nullable
    public Boolean getCachedAo3WorkFlag() {
        return ao3WorkCached;
    }

    public void setCachedAo3WorkFlag(boolean isAo3) {
        this.ao3WorkCached = isAo3;
    }

    @androidx.annotation.Nullable
    public io.github.lecret4.zreader.reader.ao3.Ao3WorkModel getCachedAo3WorkModel() {
        return ao3WorkModelCached;
    }

    public void setCachedAo3WorkModel(@androidx.annotation.Nullable io.github.lecret4.zreader.reader.ao3.Ao3WorkModel model) {
        this.ao3WorkModelCached = model;
    }

    public RandomAccessSource getSource() {
        return source;
    }

    public long getSourceLength() {
        try {
            return (source != null) ? source.length() : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    public List<Chapter> getChapters() {
        return Collections.unmodifiableList(chapters);
    }

    public void setChapters(List<Chapter> newChapters) {
        this.chapters.clear();
        if (newChapters != null && !newChapters.isEmpty()) {
            this.chapters.addAll(newChapters);
        } else {
            resetToDefaultSingleChapter();
        }
    }

    public int getChapterCount() {
        return chapters.size();
    }

    public Chapter getChapter(int index) {
        if (index < 0 || index >= chapters.size()) {
            return chapters.isEmpty() ? new Chapter(0, title, 0, 0) : chapters.get(0);
        }
        return chapters.get(index);
    }

    /**
     * 随机只读：给定字节范围 [start, end)，自适应按需读取并解码原始字符
     */
    public CharSequence getText(long start, long end) throws IOException {
        long fileLen = getSourceLength();
        if (fileLen <= 0) {
            return "";
        }
        long s = Math.max(0, Math.min(fileLen, start));
        long e = Math.max(s, Math.min(fileLen, end));
        if (e <= s) {
            return "";
        }
        ensureRangeParsed(s, e);
        return textManager.getTextRange(s, e);
    }

    /**
     * 获取全本文本（会导致整书被完全解析加载）
     */
    public CharSequence getFullText() throws IOException {
        long len = getSourceLength();
        return getText(0, len);
    }

    /**
     * 兼容全量正文获取
     */
    public String getFullDocumentText() {
        try {
            return getFullText().toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 确保 [start, end) 字节范围已全部解析到碎片缓存中
     */
    private void ensureRangeParsed(long start, long end) throws IOException {
        List<long[]> missing = textManager.getMissingIntervals(start, end);
        for (long[] interval : missing) {
            long reqStart = interval[0];
            long reqEnd = interval[1];
            if (reqEnd <= reqStart) continue;

            ParseResult result = parser.parse(source, charset, reqStart, reqEnd);
            if (result != null) {
                textManager.addFragment(result.getActualStart(), result.getActualEnd(),
                        result.getText());
            }
        }
    }

    public List<ReaderBlock> generateBlocks(int blockSize) {
        if (blockSize <= 0) blockSize = 10000;
        List<ReaderBlock> blocks = new ArrayList<>();
        long totalLen = getSourceLength();

        if (totalLen <= 0) {
            ReaderBlock empty = new ReaderBlock(0, 0, 0, "", title, true);
            empty.setDocument(this);
            blocks.add(empty);
            return blocks;
        }

        // 以字节为单位切分，纯英文约为 1 字节/字，中文字符通常约为 2~3 字节/字。使用 blockSize 作为基础步长
        long targetBytes = Math.max(100, (long) blockSize);
        long cur = 0;
        int blockIdx = 0;
        int nextChIdx = 0;
        int chCount = (chapters != null) ? chapters.size() : 0;

        while (cur < totalLen) {
            long targetEnd = Math.min(totalLen, cur + targetBytes);
            boolean isChapterEnd = false;

            // 1. 检查是否存在新章节的起始点在 (cur, targetEnd] 范围内，优先在章节边界截断
            Chapter nextCh = null;
            while (nextChIdx < chCount && chapters.get(nextChIdx).getStartIndexOnContent() <= cur) {
                nextChIdx++;
            }
            if (nextChIdx < chCount) {
                Chapter candidate = chapters.get(nextChIdx);
                if (candidate.getStartIndexOnContent() <= targetEnd) {
                    nextCh = candidate;
                }
            }

            if (nextCh != null) {
                targetEnd = nextCh.getStartIndexOnContent();
                isChapterEnd = true;
            } else if (targetEnd < totalLen) {
                // 2. 吸附换行符，避免拆碎段落
                long maxSearch = Math.min(2048, Math.max(200, targetBytes / 4));
                long snapped = snapToNewline(cur, targetEnd, totalLen, maxSearch);
                if (snapped != -1) {
                    targetEnd = snapped;
                } else {
                    targetEnd = alignEncodingEnd(targetEnd, totalLen);
                }
            } else {
                isChapterEnd = true;
            }

            if (targetEnd <= cur) {
                targetEnd = Math.min(totalLen, cur + 1);
            }

            // 判断当前块起始位置是否衔接了新章节
            Chapter chAtStart = findChapterByOffset(cur);
            String headerTitle = (cur == 0 || (chAtStart != null && chAtStart.getStartIndexOnContent() == cur))
                    ? (chAtStart != null ? chAtStart.getTitle() : null) : null;

            ReaderBlock block = new ReaderBlock(blockIdx++, cur, targetEnd, null, headerTitle, isChapterEnd);
            block.setDocument(this);
            blocks.add(block);
            cur = targetEnd;
        }

        if (blocks.isEmpty()) {
            ReaderBlock fallback = new ReaderBlock(0, 0, totalLen, null, title, true);
            fallback.setDocument(this);
            blocks.add(fallback);
        }
        return blocks;
    }

    private long snapToNewline(long cur, long targetEnd, long totalLen, long maxSearch) {
        if (source == null || targetEnd >= totalLen) return totalLen;
        try {
            // 向前探测换行符
            long forwardLimit = Math.min(totalLen, targetEnd + maxSearch);
            int forwardBytes = (int) (forwardLimit - targetEnd);
            if (forwardBytes > 0) {
                byte[] buf = source.readRange(targetEnd, forwardLimit);
                for (int i = 0; i < buf.length; i++) {
                    if (buf[i] == '\n') {
                        return targetEnd + i + 1;
                    }
                }
            }

            // 向后回溯换行符
            long backwardStart = Math.max(cur + 1, targetEnd - maxSearch);
            int backwardBytes = (int) (targetEnd - backwardStart);
            if (backwardBytes > 0) {
                byte[] buf = source.readRange(backwardStart, targetEnd);
                for (int i = buf.length - 1; i >= 0; i--) {
                    if (buf[i] == '\n') {
                        return backwardStart + i + 1;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private long alignEncodingEnd(long targetEnd, long totalLen) {
        if (source == null || targetEnd >= totalLen) return totalLen;
        if (charset != null && charset.name().toUpperCase().startsWith("UTF-8")) {
            long pos = targetEnd;
            int forwardSteps = 0;
            try {
                while (pos < totalLen && forwardSteps < 4) {
                    source.seek(pos);
                    int b = source.read();
                    if (b == -1) break;
                    if ((b & 0xC0) != 0x80) {
                        return pos;
                    }
                    pos++;
                    forwardSteps++;
                }
            } catch (Exception ignored) {
            }
            return pos;
        }
        return targetEnd;
    }

    /**
     * 根据字符偏移查找所属章节
     */
    public Chapter findChapterByOffset(long charOffset) {
        if (chapters.isEmpty()) {
            return new Chapter(0, title, 0, getSourceLength());
        }
        for (int i = chapters.size() - 1; i >= 0; i--) {
            Chapter c = chapters.get(i);
            if (charOffset >= c.getStartIndexOnContent()) {
                return c;
            }
        }
        return chapters.get(0);
    }

    /**
     * 根据字符偏移查找所属章节索引
     */
    public int findChapterIndexByOffset(long charOffset) {
        if (chapters.isEmpty()) return 0;
        for (int i = chapters.size() - 1; i >= 0; i--) {
            Chapter c = chapters.get(i);
            if (charOffset >= c.getStartIndexOnContent()) {
                return i;
            }
        }
        return 0;
    }

    /**
     * 根据目标字符偏移在生成的 Block 列表中找到包含该偏移的 Block 索引
     */
    public static int findBlockIndexByOffset(List<ReaderBlock> blocks, long charOffset) {
        if (blocks == null || blocks.isEmpty()) return 0;
        for (int i = blocks.size() - 1; i >= 0; i--) {
            ReaderBlock b = blocks.get(i);
            if (charOffset >= b.getStartOffset()) {
                return i;
            }
        }
        return 0;
    }

    @Override
    public void close() throws IOException {
        if (source != null) {
            source.close();
        }
    }

    // ==================== 碎片化正文管理内部数据结构 ====================

    /**
     * 碎片化正文管理器
     * 采用自排序区间表，支持碎片插入、相邻/重叠碎片自动合并
     */
    public static class ParsedTextManager {

        public static class Fragment {
            long startByte;
            long endByte;
            String text;

            public Fragment(long startByte, long endByte, String text) {
                this.startByte = startByte;
                this.endByte = endByte;
                this.text = text != null ? text : "";
            }
        }

        private final List<Fragment> fragments = new ArrayList<>();

        public synchronized void clear() {
            fragments.clear();
        }

        /**
         * 查找在指定目标区间 [reqStart, reqEnd) 中尚未被现有碎片覆盖的缺失区间列表
         */
        public synchronized List<long[]> getMissingIntervals(long reqStart, long reqEnd) {
            List<long[]> missing = new ArrayList<>();
            long cur = reqStart;

            for (Fragment f : fragments) {
                if (f.endByte <= cur) {
                    continue;
                }
                if (f.startByte > cur) {
                    long gapEnd = Math.min(reqEnd, f.startByte);
                    missing.add(new long[]{cur, gapEnd});
                    cur = f.endByte;
                } else {
                    cur = Math.max(cur, f.endByte);
                }
                if (cur >= reqEnd) {
                    break;
                }
            }

            if (cur < reqEnd) {
                missing.add(new long[]{cur, reqEnd});
            }
            return missing;
        }

        /**
         * 插入新解析的碎片并与相邻或重叠的已有碎片进行合并扩大
         */
        public synchronized void addFragment(long start, long end, String text) {
            if (end <= start || text == null) return;
            Fragment newFrag = new Fragment(start, end, text);

            List<Fragment> merged = new ArrayList<>();
            boolean inserted = false;

            for (Fragment existing : fragments) {
                if (existing.endByte <= newFrag.startByte) {
                    merged.add(existing);
                } else if (existing.startByte >= newFrag.endByte) {
                    if (!inserted) {
                        merged.add(newFrag);
                        inserted = true;
                    }
                    merged.add(existing);
                } else {
                    // 存在交叠或相邻：合并两个碎片
                    long combinedStart = Math.min(existing.startByte, newFrag.startByte);
                    long combinedEnd = Math.max(existing.endByte, newFrag.endByte);

                    // 文本合并策略：如果新碎片完全覆盖旧碎片，优先使用新碎片；否则拼接两端
                    String combinedText;
                    if (newFrag.startByte <= existing.startByte && newFrag.endByte >= existing.endByte) {
                        combinedText = newFrag.text;
                    } else if (existing.startByte <= newFrag.startByte && existing.endByte >= newFrag.endByte) {
                        combinedText = existing.text;
                    } else if (existing.startByte < newFrag.startByte) {
                        combinedText = existing.text + newFrag.text;
                    } else {
                        combinedText = newFrag.text + existing.text;
                    }

                    newFrag = new Fragment(combinedStart, combinedEnd, combinedText);
                }
            }

            if (!inserted) {
                merged.add(newFrag);
            }

            fragments.clear();
            fragments.addAll(merged);
        }

        /**
         * 提取 [reqStart, reqEnd) 对应的纯文本
         */
        public synchronized CharSequence getTextRange(long reqStart, long reqEnd) {
            StringBuilder sb = new StringBuilder();
            long cur = reqStart;

            for (Fragment f : fragments) {
                if (f.endByte <= cur) continue;
                if (f.startByte >= reqEnd) break;

                long overlapStart = Math.max(cur, f.startByte);
                long overlapEnd = Math.min(reqEnd, f.endByte);

                if (overlapEnd > overlapStart) {
                    if (overlapStart == f.startByte && overlapEnd == f.endByte) {
                        sb.append(f.text);
                    } else {
                        long fLen = Math.max(1, f.endByte - f.startByte);
                        int strLen = f.text.length();

                        // 按字节比例近似映射字符子串（对纯文本近 1:1，对复杂格式平滑切取）
                        int charStart = (int) Math.max(0, Math.min(strLen, (overlapStart - f.startByte) * strLen / fLen));
                        int charEnd = (int) Math.max(charStart, Math.min(strLen, (overlapEnd - f.startByte) * strLen / fLen));

                        if (charEnd > charStart && charStart < strLen) {
                            sb.append(f.text, charStart, charEnd);
                        }
                    }
                    cur = overlapEnd;
                }
            }
            return sb.toString();
        }
    }
}
