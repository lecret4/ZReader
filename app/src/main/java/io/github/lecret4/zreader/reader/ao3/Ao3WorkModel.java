package io.github.lecret4.zreader.reader.ao3;

import android.os.Build;
import android.text.Html;
import android.text.Spanned;

import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterHeaderNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3DividerNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NotesNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3OriginNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SummaryNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TitleBylineNode;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 作品数据模型 (Ao3WorkModel)
 * 从 Document 中懒获取字符，按需（以章节为粒度）将字符解析为渲染引擎所需的 Ao3Node。
 * 遵循精细化结构解析规范：
 * 1. 序幕 (Preface) 划分为 5 个标准序幕节点（出处、标签、标题与作者、简介、前言附注）；
 * 2. 章节 (Chapter) 划分为章节标题、章前附注、正文段落与场景分割线、章尾附注；
 * 3. 终章尾部承载全书后记 (Afterword)。
 */
public class Ao3WorkModel {

    public static class ChapterInfo {
        public final int chapterIndex;
        public final String title;
        public final long startOffset;
        public final long endOffset;

        public ChapterInfo(int chapterIndex, String title, long startOffset, long endOffset) {
            this.chapterIndex = chapterIndex;
            this.title = title != null ? title.trim() : "Chapter " + (chapterIndex + 1);
            this.startOffset = startOffset;
            this.endOffset = endOffset;
        }
    }

    private static final Pattern CHAPTER_HEADING_PATTERN = Pattern.compile(
            "<h2\\s+class=[\"']heading[\"'][^>]*>(.*?)</h2>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern PREFACE_PATTERN = Pattern.compile(
            "<div\\s+id=[\"']preface[\"'][^>]*>(.*?)</div>\\s*(?=<div\\s+id=[\"']chapters[\"']|<div\\s+class=[\"']meta group[\"'])",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern ORIGIN_MESSAGE_PATTERN = Pattern.compile(
            "<p\\s+class=[\"']message[\"'][^>]*>(.*?)</p>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern B_TAG_PATTERN = Pattern.compile(
            "<b>(.*?)</b>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern TAGS_DL_PATTERN = Pattern.compile(
            "<dl\\s+class=[\"']tags[\"'][^>]*>(.*?)</dl>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern DT_DD_PATTERN = Pattern.compile(
            "<dt[^>]*>(.*?)</dt>\\s*<dd[^>]*>(.*?)</dd>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern H1_TITLE_PATTERN = Pattern.compile(
            "<h1[^>]*>(.*?)</h1>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern BYLINE_PATTERN = Pattern.compile(
            "<div\\s+class=[\"']byline[\"'][^>]*>(.*?)</div>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern SUMMARY_BLOCK_PATTERN = Pattern.compile(
            "<p>\\s*Summary\\s*</p>\\s*<blockquote(?:\\s+class=[\"']userstuff[\"'])?[^>]*>(.*?)</blockquote>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern PREFACE_NOTES_PATTERN = Pattern.compile(
            "<p>\\s*Notes\\s*</p>\\s*<blockquote(?:\\s+class=[\"']userstuff[\"'])?[^>]*>(.*?)</blockquote>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern CHAPTER_NOTES_PATTERN = Pattern.compile(
            "<p>\\s*Chapter Notes\\s*</p>(?:\\s*<blockquote(?:\\s+class=[\"']userstuff[\"'])?[^>]*>(.*?)</blockquote>)?(?:\\s*<div\\s+class=[\"']endnote-link[\"'][^>]*>(.*?)</div>)?",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern ENDNOTES_PATTERN = Pattern.compile(
            "<div\\s+class=[\"']meta[\"']\\s+id=[\"']endnotes(\\d*)[\"'][^>]*>\\s*<p>\\s*Chapter End Notes\\s*</p>\\s*<blockquote(?:\\s+class=[\"']userstuff[\"'])?[^>]*>(.*?)</blockquote>\\s*</div>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern AFTERWORD_PATTERN = Pattern.compile(
            "<div\\s+id=[\"']afterword[\"'][^>]*>.*?<p\\s+class=[\"']message[\"'][^>]*>(.*?)</p>.*?</div>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern CONTENT_ITEM_PATTERN = Pattern.compile(
            "(<p(?:\\s+[^>]*)?>.*?</p>|<hr\\s*/?>)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern P_TAG_PATTERN = Pattern.compile(
            "<p(?:\\s+[^>]*)?>(.*?)</p>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern BR_PATTERN = Pattern.compile(
            "<br\\s*/?>",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern HTML_TAG_PATTERN = Pattern.compile(
            "<[^>]+>"
    );

    private static final Pattern INLINE_TAG_PATTERN = Pattern.compile(
            "<(/?)(\\w+)([^>]*)>"
    );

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

    private final Document document;
    private String fullHtml;
    private final List<ChapterInfo> chapters = new ArrayList<>();
    private final Map<Integer, List<Ao3Node>> chapterNodesCache = new HashMap<>();
    private String prefaceHtmlCache = null;
    private long prefaceStartOffset = 0;
    private long prefaceEndOffset = 0;
    private String afterwordHtmlCache = null;
    private long afterwordStartOffset = 0;
    private long afterwordEndOffset = 0;
    private String rawAo3WorkId;
    private String resolvedAo3WorkId;
    private String workId;
    private String workLanguage;

    public String getWorkId() {
        return workId;
    }

    public void setResolvedAo3WorkId(@androidx.annotation.Nullable String resolvedAo3WorkId) {
        this.resolvedAo3WorkId = (resolvedAo3WorkId != null && !resolvedAo3WorkId.trim().isEmpty())
                ? resolvedAo3WorkId.trim()
                : null;
        String effective = getAo3WorkId();
        for (List<Ao3Node> nodes : chapterNodesCache.values()) {
            for (Ao3Node node : nodes) {
                if (node instanceof Ao3ChapterFeedbackNode) {
                    ((Ao3ChapterFeedbackNode) node).setAo3WorkId(effective);
                } else if (node instanceof Ao3AfterwordNode) {
                    ((Ao3AfterwordNode) node).setAo3WorkId(effective);
                }
            }
        }
    }

    @androidx.annotation.Nullable
    public String getAo3WorkId() {
        if (rawAo3WorkId != null && !rawAo3WorkId.isEmpty()) {
            return rawAo3WorkId;
        }
        return resolvedAo3WorkId;
    }

    @androidx.annotation.Nullable
    public String getLanguage() {
        if (workLanguage != null) return workLanguage;
        if (document != null) return document.getLanguage();
        return null;
    }

    public Ao3WorkModel(Document document) throws IOException {
        if (document == null) {
            throw new IllegalArgumentException("Document cannot be null");
        }
        this.document = document;
        initChapterBoundaries();
    }

    public static Ao3WorkModel tryBuild(Document document) {
        if (document == null) return null;
        Ao3WorkModel cached = document.getCachedAo3WorkModel();
        if (cached != null) {
            return cached;
        }
        try {
            Ao3WorkModel model = new Ao3WorkModel(document);
            if (model.getChapterCount() > 0) {
                int nodeCount = model.getNodeCount(0);
                if (nodeCount > 0) {
                    document.setCachedAo3WorkModel(model);
                    return model;
                }
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static Ao3WorkModel fromDocument(Document document) {
        Ao3WorkModel model = tryBuild(document);
        if (model == null) {
            try {
                return new Ao3WorkModel(document);
            } catch (Exception e) {
                return null;
            }
        }
        return model;
    }

    private void initChapterBoundaries() throws IOException {
        long totalLen = document.getSourceLength();
        if (totalLen <= 0) return;

        CharSequence fullContent = document.getText(0, totalLen);
        fullHtml = fullContent.toString();

        rawAo3WorkId = TranslationUtils.extractWorkId(fullHtml);
        if (rawAo3WorkId != null && !rawAo3WorkId.isEmpty()) {
            workId = rawAo3WorkId;
        } else {
            String docTitle = document.getTitle();
            if (docTitle != null && !docTitle.isEmpty()) {
                workId = docTitle;
            } else {
                workId = "work_" + System.identityHashCode(this);
            }
        }

        // 1. 扫描 preface 序幕范围
        int prefaceIdx = fullHtml.indexOf("<div id=\"preface\"");
        if (prefaceIdx == -1) {
            prefaceIdx = fullHtml.indexOf("<div id='preface'");
        }
        if (prefaceIdx != -1) {
            prefaceStartOffset = prefaceIdx;
            int prefaceClose = fullHtml.indexOf("</div>\n\n\n<div id=\"chapters\"", prefaceIdx);
            if (prefaceClose == -1) {
                prefaceClose = fullHtml.indexOf("</div>\r\n\r\n\r\n<div id=\"chapters\"", prefaceIdx);
            }
            if (prefaceClose == -1) {
                prefaceClose = fullHtml.indexOf("<div id=\"chapters\"", prefaceIdx);
            }
            if (prefaceClose == -1) {
                prefaceClose = fullHtml.indexOf("<div class=\"meta group\"", prefaceIdx);
            }
            prefaceEndOffset = (prefaceClose != -1) ? prefaceClose : prefaceIdx + 2000;
            if (prefaceEndOffset <= totalLen) {
                prefaceHtmlCache = fullHtml.substring((int) prefaceStartOffset, (int) prefaceEndOffset);
                extractLanguageFromPreface(prefaceHtmlCache);
            }
        }
        if (this.workLanguage == null && document != null && document.getLanguage() != null) {
            this.workLanguage = document.getLanguage();
        }

        // 2. 扫描 afterword 后记范围
        int afterwordIdx = fullHtml.indexOf("<div id=\"afterword\"");
        if (afterwordIdx == -1) {
            afterwordIdx = fullHtml.indexOf("<div id='afterword'");
        }
        long contentEnd = totalLen;
        if (afterwordIdx != -1) {
            afterwordStartOffset = afterwordIdx;
            afterwordEndOffset = totalLen;
            afterwordHtmlCache = fullHtml.substring(afterwordIdx);
            contentEnd = afterwordIdx;
        }

        // 3. 扫描各章节标题
        Matcher m = CHAPTER_HEADING_PATTERN.matcher(fullHtml);
        List<int[]> headingRanges = new ArrayList<>();
        List<String> headingTitles = new ArrayList<>();

        while (m.find()) {
            int start = m.start();
            int end = m.end();
            String rawTitle = m.group(1);
            String title = unescapeHtml(stripHtmlTags(rawTitle)).trim();
            headingRanges.add(new int[]{start, end});
            headingTitles.add(title.isEmpty() ? "Chapter " + (headingRanges.size()) : title);
        }

        if (!headingRanges.isEmpty()) {
            for (int i = 0; i < headingRanges.size(); i++) {
                int[] cur = headingRanges.get(i);
                // 首章起始范围向前延伸包含序幕，确保从 0 偏移开始阅读时无缝展示序幕
                long chStart = (i == 0 && prefaceIdx != -1) ? Math.min((long) prefaceIdx, (long) cur[0]) : cur[0];
                long chEnd = (i + 1 < headingRanges.size()) ? headingRanges.get(i + 1)[0] : contentEnd;
                chapters.add(new ChapterInfo(i, headingTitles.get(i), chStart, chEnd));
            }
        } else {
            // 单章作品或未找到 h2.heading 标签，整体作为单章
            String title = document.getTitle();
            int userstuffIdx = fullHtml.indexOf("<div class=\"userstuff\"");
            if (userstuffIdx == -1) {
                userstuffIdx = fullHtml.indexOf("<div class='userstuff'");
            }
            long chStart = (prefaceIdx != -1) ? prefaceIdx : ((userstuffIdx != -1) ? userstuffIdx : 0);
            chapters.add(new ChapterInfo(0, title, chStart, contentEnd));
        }
    }

    public Document getDocument() {
        return document;
    }

    public int getChapterCount() {
        return chapters.size();
    }

    public ChapterInfo getChapterInfo(int chapterIndex) {
        if (chapterIndex >= 0 && chapterIndex < chapters.size()) {
            return chapters.get(chapterIndex);
        }
        return null;
    }

    private void extractLanguageFromPreface(String prefaceHtml) {
        if (prefaceHtml == null) return;
        Matcher tagsMatcher = TAGS_DL_PATTERN.matcher(prefaceHtml);
        if (tagsMatcher.find()) {
            Matcher dtDdMatcher = DT_DD_PATTERN.matcher(tagsMatcher.group(1));
            while (dtDdMatcher.find()) {
                String key = unescapeHtml(stripHtmlTags(dtDdMatcher.group(1))).replace(":", "").trim();
                if ("Language".equalsIgnoreCase(key)) {
                    this.workLanguage = unescapeHtml(stripHtmlTags(dtDdMatcher.group(2))).replaceAll("[ \\t\\r\\n]+", " ").trim();
                    if (document != null && document.getLanguage() == null) {
                        document.setLanguage(this.workLanguage);
                    }
                    break;
                }
            }
        }
    }

    public List<Chapter> getDocumentChapters() {
        List<Chapter> result = new ArrayList<>();
        for (ChapterInfo ci : chapters) {
            result.add(new Chapter(ci.chapterIndex, ci.title, ci.startOffset, ci.endOffset));
        }
        return Collections.unmodifiableList(result);
    }

    public int findChapterIndex(long charOffset) {
        if (chapters.isEmpty()) return 0;
        for (int i = chapters.size() - 1; i >= 0; i--) {
            if (charOffset >= chapters.get(i).startOffset) {
                return i;
            }
        }
        return 0;
    }

    public synchronized void ensureChapterParsed(int chapterIndex) {
        if (chapterIndex < 0 || chapterIndex >= chapters.size()) return;
        if (chapterNodesCache.containsKey(chapterIndex)) return;

        ChapterInfo ci = chapters.get(chapterIndex);
        List<Ao3Node> nodes = new ArrayList<>();
        int nodeIdx = 0;

        try {
            if (fullHtml == null) {
                fullHtml = document.getText(0, document.getSourceLength()).toString();
            }
            int s = (int) Math.max(0, Math.min(fullHtml.length(), ci.startOffset));
            int e = (int) Math.max(s, Math.min(fullHtml.length(), ci.endOffset));
            String html = fullHtml.substring(s, e);

            // 若为第 0 章且包含序幕，优先解析并添加序幕 5 节点
            if (chapterIndex == 0 && prefaceHtmlCache != null && !prefaceHtmlCache.isEmpty()) {
                nodeIdx = parsePrefaceNodes(prefaceHtmlCache, prefaceStartOffset, prefaceEndOffset, chapterIndex, nodes, nodeIdx);
            }

            // 解析当前章节：章节标题、章前附注、正文段落与场景分割线、章尾附注
            nodeIdx = parseChapterContentNodes(html, ci.startOffset, ci.endOffset, ci.title, chapterIndex, nodes, nodeIdx);

            // 每个章节正文/章尾附注之后固定追加章节反馈节点（点赞 / 读评论 / 写评论，不含正文文本）
            long feedbackOffset = Math.max(ci.startOffset, ci.endOffset - 1);
            nodes.add(new Ao3ChapterFeedbackNode(chapterIndex, nodeIdx++, feedbackOffset, workId, getAo3WorkId(), chapters.size()));

            // 若为最后一章，统一在其 Ao3ChapterFeedbackNode 之后追加全书后记/更新检查节点（无正文后记时提供保底空消息节点）
            if (chapterIndex == chapters.size() - 1) {
                long afterwordFallbackOffset = Math.max(feedbackOffset, ci.endOffset);
                nodeIdx = parseAfterwordNode(afterwordHtmlCache, afterwordStartOffset, afterwordEndOffset, afterwordFallbackOffset, chapterIndex, nodes, nodeIdx);
            }

        } catch (Exception ignored) {
        }

        chapterNodesCache.put(chapterIndex, nodes);
    }

    /**
     * 解析序幕 5 大标准节点：
     * Node 1: Origin/Source banner (<p class="message">...</p>)
     * Node 2: Metadata / Tags card (<dl class="tags">...</dl>)
     * Node 3: Title & Byline (<h1>...</h1><div class="byline">...</div>)
     * Node 4: Summary card (<p>Summary</p><blockquote>...</blockquote>)
     * Node 5: Preface Notes card (<p>Notes</p><blockquote>...</blockquote>)
     */
    private int parsePrefaceNodes(String prefaceHtml, long startOffset, long endOffset,
                                  int chapterIndex, List<Ao3Node> nodes, int nodeIdx) {
        // Node 1: Origin banner
        Matcher originMatcher = ORIGIN_MESSAGE_PATTERN.matcher(prefaceHtml);
        if (originMatcher.find()) {
            String originRaw = originMatcher.group(1);
            long oStart = startOffset + originMatcher.start();
            long oEnd = startOffset + originMatcher.end();

            String originTitle = "";
            Matcher bMatcher = B_TAG_PATTERN.matcher(originRaw);
            if (bMatcher.find()) {
                originTitle = unescapeHtml(stripHtmlTags(bMatcher.group(1))).trim();
            }

            String originUrl = "";
            int workIdx = originRaw.indexOf("https://archiveofourown.org/works/");
            if (workIdx != -1) {
                int endUrl = originRaw.indexOf("\"", workIdx);
                if (endUrl == -1) endUrl = originRaw.indexOf("<", workIdx);
                if (endUrl == -1) endUrl = originRaw.length();
                originUrl = originRaw.substring(workIdx, endUrl).trim();
            }

            String cleanOriginMsg = unescapeHtml(stripHtmlTags(BR_PATTERN.matcher(originRaw).replaceAll("\n"))).trim();
            if (!originTitle.isEmpty() && cleanOriginMsg.startsWith(originTitle)) {
                cleanOriginMsg = cleanOriginMsg.substring(originTitle.length()).trim();
            }
            nodes.add(new Ao3OriginNode(originTitle, originUrl, cleanOriginMsg, oStart, oEnd, chapterIndex, nodeIdx++));
        }

        // Node 2: Tags card
        Matcher tagsMatcher = TAGS_DL_PATTERN.matcher(prefaceHtml);
        if (tagsMatcher.find()) {
            String dlContent = tagsMatcher.group(1);
            long tStart = startOffset + tagsMatcher.start();
            long tEnd = startOffset + tagsMatcher.end();

            Map<String, String> tagsMap = new LinkedHashMap<>();
            Matcher dtDdMatcher = DT_DD_PATTERN.matcher(dlContent);
            while (dtDdMatcher.find()) {
                String rawDt = dtDdMatcher.group(1);
                String rawDd = dtDdMatcher.group(2);

                String key = unescapeHtml(stripHtmlTags(rawDt)).replace(":", "").trim();
                String val = unescapeHtml(stripHtmlTags(rawDd)).replaceAll("[ \\t\\r\\n]+", " ").trim();
                if (!key.isEmpty() && !val.isEmpty()) {
                    tagsMap.put(key, val);
                }
            }
            if (!tagsMap.isEmpty()) {
                nodes.add(new Ao3TagsNode(tagsMap, tStart, tEnd, chapterIndex, nodeIdx++));
            }
        }

        // Node 3: Title & Byline
        String h1Title = "";
        long titleStart = startOffset;
        long titleEnd = startOffset;
        Matcher h1Matcher = H1_TITLE_PATTERN.matcher(prefaceHtml);
        if (h1Matcher.find()) {
            h1Title = unescapeHtml(stripHtmlTags(h1Matcher.group(1))).trim();
            titleStart = startOffset + h1Matcher.start();
            titleEnd = startOffset + h1Matcher.end();
        }

        String author = "";
        Matcher bylineMatcher = BYLINE_PATTERN.matcher(prefaceHtml);
        if (bylineMatcher.find()) {
            author = unescapeHtml(stripHtmlTags(bylineMatcher.group(1))).trim();
            if (author.toLowerCase().startsWith("by ")) {
                author = author.substring(3).trim();
            }
            titleEnd = startOffset + bylineMatcher.end();
        }

        if (!h1Title.isEmpty()) {
            nodes.add(new Ao3TitleBylineNode(h1Title, author, titleStart, titleEnd, chapterIndex, nodeIdx++));
        }

        // Node 4: Summary card
        Matcher summaryMatcher = SUMMARY_BLOCK_PATTERN.matcher(prefaceHtml);
        if (summaryMatcher.find()) {
            long sStart = startOffset + summaryMatcher.start();
            long sEnd = startOffset + summaryMatcher.end();
            String bqContent = summaryMatcher.group(1);
            List<CharSequence> summaryParas = parseBlockquoteParagraphList(bqContent);
            if (!summaryParas.isEmpty()) {
                String lang = getLanguage();
                nodes.add(new Ao3SummaryNode(lang != null && !lang.isEmpty() ? lang : Language.AUTO.getCode(), summaryParas, sStart, sEnd, chapterIndex, nodeIdx++));
            }
        }

        // Node 5: Preface Notes card
        Matcher notesMatcher = PREFACE_NOTES_PATTERN.matcher(prefaceHtml);
        if (notesMatcher.find()) {
            long nStart = startOffset + notesMatcher.start();
            long nEnd = startOffset + notesMatcher.end();
            String bqContent = notesMatcher.group(1);
            List<CharSequence> notesParas = parseBlockquoteParagraphList(bqContent);
            if (!notesParas.isEmpty()) {
                nodes.add(Ao3NotesNode.createPrefaceNotes(notesParas, nStart, nEnd, chapterIndex, nodeIdx++));
            }
        }

        return nodeIdx;
    }

    /**
     * 解析章节正文结构：
     * 1. 章节标题 (Ao3ChapterHeaderNode)
     * 2. 章前附注 (Ao3NotesNode)
     * 3. 正文段落与场景分割线 (Ao3ParagraphNode, Ao3DividerNode)
     * 4. 章尾附注 (Ao3NotesNode)
     */
    private int parseChapterContentNodes(String html, long chStart, long chEnd, String defaultTitle,
                                         int chapterIndex, List<Ao3Node> nodes, int nodeIdx) {

        // 1. 章节标题
        String chapterTitle = defaultTitle;
        long headerStart = chStart;
        long headerEnd = chStart;
        Matcher h2Matcher = CHAPTER_HEADING_PATTERN.matcher(html);
        if (h2Matcher.find()) {
            chapterTitle = unescapeHtml(stripHtmlTags(h2Matcher.group(1))).trim();
            headerStart = chStart + h2Matcher.start();
            headerEnd = chStart + h2Matcher.end();
        }
        nodes.add(new Ao3ChapterHeaderNode(chapterTitle, headerStart, headerEnd, chapterIndex, nodeIdx++));

        // 2. 章前附注 (Chapter Notes)
        Matcher chNotesMatcher = CHAPTER_NOTES_PATTERN.matcher(html);
        if (chNotesMatcher.find()) {
            long cnStart = chStart + chNotesMatcher.start();
            long cnEnd = chStart + chNotesMatcher.end();
            String rawBq = chNotesMatcher.group(1);
            String rawNotice = chNotesMatcher.group(2);

            List<CharSequence> notesParas = (rawBq != null) ? parseBlockquoteParagraphList(rawBq) : Collections.emptyList();
            String notice = (rawNotice != null) ? unescapeHtml(stripHtmlTags(rawNotice)).trim() : "";

            if (!notesParas.isEmpty() || !notice.isEmpty()) {
                nodes.add(Ao3NotesNode.createChapterNotes(notesParas, notice, cnStart, cnEnd, chapterIndex, nodeIdx++));
            }
        }

        // 3. 提取叙事正文区 (在 <!--chapter content--> 或 <div class="userstuff"> 内部)
        int contentStart = 0;
        int contentEnd = html.length();

        int cCommentStart = html.indexOf("<!--chapter content-->");
        if (cCommentStart != -1) {
            contentStart = cCommentStart;
            int cCommentEnd = html.indexOf("<!--/chapter content-->", cCommentStart);
            if (cCommentEnd != -1) {
                contentEnd = cCommentEnd;
            }
        } else {
            int uIdx = html.indexOf("<div class=\"userstuff\"");
            if (uIdx == -1) uIdx = html.indexOf("<div class='userstuff'");
            if (uIdx != -1) {
                contentStart = uIdx;
            }
            int endnotesIdx = html.indexOf("<div class=\"meta\" id=\"endnotes");
            if (endnotesIdx == -1) endnotesIdx = html.indexOf("<div class='meta' id='endnotes");
            if (endnotesIdx != -1) {
                contentEnd = endnotesIdx;
            }
        }

        String narrativeSection = html.substring(contentStart, contentEnd);
        Matcher itemMatcher = CONTENT_ITEM_PATTERN.matcher(narrativeSection);
        while (itemMatcher.find()) {
            String item = itemMatcher.group(1);
            long itemStart = chStart + contentStart + itemMatcher.start();
            long itemEnd = chStart + contentStart + itemMatcher.end();

            if (item.toLowerCase().startsWith("<hr")) {
                nodes.add(new Ao3DividerNode(itemStart, itemEnd, chapterIndex, nodeIdx++));
            } else {
                // <p>...</p> 正文段落（支持按 <br> 拆分为独立段落，并在段落之间施加完整段间距）
                Matcher pMatcher = P_TAG_PATTERN.matcher(item);
                if (pMatcher.find()) {
                    String rawPara = pMatcher.group(1);
                    int pInnerStart = pMatcher.start(1);
                    List<HtmlSegment> segments = splitParagraphByBrWithOffsets(rawPara);
                    for (HtmlSegment seg : segments) {
                        long subStart = itemStart + pInnerStart + seg.startInRaw;
                        long subEnd = itemStart + pInnerStart + seg.endInRaw;
                        String canonical = normalizeInlineStyleText(seg.html);
                        if (!SimpleStyleCodec.isVisiblyBlank(canonical)) {
                            nodes.add(new Ao3ParagraphNode(canonical, seg.html, subStart, subEnd, chapterIndex, nodeIdx++));
                        }
                    }
                }
            }
        }

        // 4. 章尾附注 (Chapter End Notes)
        Matcher endnotesMatcher = ENDNOTES_PATTERN.matcher(html);
        if (endnotesMatcher.find()) {
            long enStart = chStart + endnotesMatcher.start();
            long enEnd = chStart + endnotesMatcher.end();
            String endnotesId = endnotesMatcher.group(1);
            String rawBq = endnotesMatcher.group(2);
            List<CharSequence> endnotesParas = parseBlockquoteParagraphList(rawBq);
            if (!endnotesParas.isEmpty()) {
                nodes.add(Ao3NotesNode.createEndnotes(endnotesParas, endnotesId, enStart, enEnd, chapterIndex, nodeIdx++));
            }
        }

        return nodeIdx;
    }

    /**
     * 解析全书后记 (Afterword)
     */
    private int parseAfterwordNode(@androidx.annotation.Nullable String afterwordHtml,
                                   long startOffset,
                                   long endOffset,
                                   long fallbackOffset,
                                   int chapterIndex,
                                   List<Ao3Node> nodes,
                                   int nodeIdx) {
        Ao3AfterwordNode afterwordNode = null;
        if (afterwordHtml != null && !afterwordHtml.isEmpty()) {
            Matcher afMatcher = AFTERWORD_PATTERN.matcher(afterwordHtml);
            if (afMatcher.find()) {
                String rawMsg = afMatcher.group(1);
                String message = unescapeHtml(stripHtmlTags(rawMsg)).trim();
                long aStart = Math.max(fallbackOffset, startOffset + afMatcher.start());
                long aEnd = Math.max(aStart, startOffset + afMatcher.end());
                afterwordNode = new Ao3AfterwordNode(message, aStart, aEnd, chapterIndex, nodeIdx++);
            }
        }
        if (afterwordNode == null) {
            afterwordNode = new Ao3AfterwordNode("", fallbackOffset, fallbackOffset, chapterIndex, nodeIdx++);
        }
        afterwordNode.setAo3WorkId(getAo3WorkId());
        nodes.add(afterwordNode);
        return nodeIdx;
    }

    /**
     * 解析引用块内部的多段段落列表（统一清洗规范化为包含 {@code <i>/<b>/<u>/<s>} 的字符串，供渲染与翻译提取共同使用）
     */
    public static List<CharSequence> parseBlockquoteParagraphList(String blockquoteHtml) {
        List<CharSequence> result = new ArrayList<>();
        if (blockquoteHtml == null || blockquoteHtml.trim().isEmpty()) return result;

        Matcher pMatcher = P_TAG_PATTERN.matcher(blockquoteHtml);
        while (pMatcher.find()) {
            String rawPara = pMatcher.group(1);
            List<HtmlSegment> segments = splitParagraphByBrWithOffsets(rawPara);
            for (HtmlSegment seg : segments) {
                String canonical = normalizeInlineStyleText(seg.html);
                if (!SimpleStyleCodec.isVisiblyBlank(canonical)) {
                    result.add(canonical);
                }
            }
        }

        if (result.isEmpty()) {
            List<HtmlSegment> segments = splitParagraphByBrWithOffsets(blockquoteHtml);
            for (HtmlSegment seg : segments) {
                String canonical = normalizeInlineStyleText(seg.html);
                if (!SimpleStyleCodec.isVisiblyBlank(canonical)) {
                    result.add(canonical);
                }
            }
        }
        return result;
    }

    /**
     * 将单段行内 HTML 清洗并规范化为仅保留 {@code <i>/<b>/<u>/<s>} 四种单字符标签的标准文本。
     */
    public static String normalizeInlineStyleText(String rawHtml) {
        return SimpleStyleCodec.trimUnicodeWhitespace(SimpleStyleCodec.normalizeHtmlFragment(rawHtml));
    }


    public static class HtmlSegment {
        public final String html;
        public final int startInRaw;
        public final int endInRaw;

        public HtmlSegment(String html, int startInRaw, int endInRaw) {
            this.html = html;
            this.startInRaw = startInRaw;
            this.endInRaw = endInRaw;
        }
    }

    private static class OpenTag {
        final String fullOpenTag;
        final String tagName;

        OpenTag(String fullOpenTag, String tagName) {
            this.fullOpenTag = fullOpenTag;
            this.tagName = tagName;
        }
    }

    /**
     * 按 <br> 拆分段落，并在拆分出的子段落之间正确闭合与继承未结束的内联样式标签，
     * 同时保留各子段落相对于 rawPara 的精确字符偏移量。
     */
    public static List<HtmlSegment> splitParagraphByBrWithOffsets(String rawPara) {
        List<HtmlSegment> results = new ArrayList<>();
        if (rawPara == null || rawPara.isEmpty()) return results;

        Matcher brMatcher = BR_PATTERN.matcher(rawPara);
        int segStart = 0;
        List<OpenTag> openTags = new ArrayList<>();

        while (brMatcher.find()) {
            int segEnd = brMatcher.start();
            processSegment(rawPara, segStart, segEnd, openTags, results);
            segStart = brMatcher.end();
        }

        if (segStart < rawPara.length()) {
            processSegment(rawPara, segStart, rawPara.length(), openTags, results);
        }

        return results;
    }

    private static void processSegment(String rawPara, int start, int end,
                                       List<OpenTag> openTags, List<HtmlSegment> results) {
        if (start > end) return;
        String rawSeg = rawPara.substring(start, end);

        // 构建当前段的前缀（继承此前跨段未闭合的内联标签）
        StringBuilder prefix = new StringBuilder();
        for (OpenTag ot : openTags) {
            prefix.append(ot.fullOpenTag);
        }

        // 扫描当前段内部标签以维护 openTags 栈
        Matcher tm = INLINE_TAG_PATTERN.matcher(rawSeg);
        while (tm.find()) {
            boolean isClose = "/".equals(tm.group(1));
            String tagName = tm.group(2).toLowerCase();
            String attrs = tm.group(3);

            if (isInlineStylingTag(tagName)) {
                if (isClose) {
                    for (int i = openTags.size() - 1; i >= 0; i--) {
                        if (openTags.get(i).tagName.equals(tagName)) {
                            openTags.remove(i);
                            break;
                        }
                    }
                } else if (!attrs.trim().endsWith("/")) {
                    String fullTag = "<" + tm.group(2) + attrs + ">";
                    openTags.add(new OpenTag(fullTag, tagName));
                }
            }
        }

        // 构建当前段的后缀（为当前段闭合所有仍打开的标签）
        StringBuilder suffix = new StringBuilder();
        for (int i = openTags.size() - 1; i >= 0; i--) {
            suffix.append("</").append(openTags.get(i).tagName).append(">");
        }

        String formatted = prefix + rawSeg + suffix;
        String plain = unescapeHtml(stripHtmlTags(formatted)).trim();
        if (!isBlankParagraph(plain)) {
            results.add(new HtmlSegment(formatted, start, end));
        }
    }

    private static boolean isInlineStylingTag(String tag) {
        return "em".equalsIgnoreCase(tag) || "i".equalsIgnoreCase(tag) ||
                "b".equalsIgnoreCase(tag) || "strong".equalsIgnoreCase(tag) ||
                "strike".equalsIgnoreCase(tag) || "s".equalsIgnoreCase(tag) ||
                "del".equalsIgnoreCase(tag) || "u".equalsIgnoreCase(tag) ||
                "span".equalsIgnoreCase(tag) || "a".equalsIgnoreCase(tag);
    }

    public static boolean isBlankParagraph(String plain) {
        if (plain == null || plain.isEmpty()) return true;
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r' && c != '\n' && c != '\u00A0' && c != '\u200B' && c != '\u3000') {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析行内样式并转化为具备 Spanned 富文本表现的 CharSequence。
     * 在标准 Android 环境下调用 Html.fromHtml 渲染斜体、粗体、删除线等；
     * 在纯 JVM 单元测试环境下自动无感降级为纯文本，杜绝 Stub 异常。
     */
    public static CharSequence parseInlineHtml(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        try {
            Spanned spanned;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                spanned = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY);
            } else {
                spanned = Html.fromHtml(raw);
            }
            if (spanned != null) {
                // 剔除末尾多余换行
                int len = spanned.length();
                while (len > 0 && (spanned.charAt(len - 1) == '\n' || spanned.charAt(len - 1) == '\r')) {
                    len--;
                }
                return (len == spanned.length()) ? spanned : spanned.subSequence(0, len);
            }
        } catch (Throwable ignored) {
            // JVM 单元测试环境降级处理
        }
        return unescapeHtml(stripHtmlTags(BR_PATTERN.matcher(raw).replaceAll("\n"))).trim();
    }

    public synchronized int getNodeCount(int chapterIndex) {
        ensureChapterParsed(chapterIndex);
        List<Ao3Node> nodes = chapterNodesCache.get(chapterIndex);
        return nodes != null ? nodes.size() : 0;
    }

    public synchronized Ao3Node getNode(int chapterIndex, int nodeIndex) {
        ensureChapterParsed(chapterIndex);
        List<Ao3Node> nodes = chapterNodesCache.get(chapterIndex);
        if (nodes != null && nodeIndex >= 0 && nodeIndex < nodes.size()) {
            return nodes.get(nodeIndex);
        }
        return null;
    }

    public synchronized List<Ao3Node> getChapterNodes(int chapterIndex) {
        ensureChapterParsed(chapterIndex);
        List<Ao3Node> nodes = chapterNodesCache.get(chapterIndex);
        return nodes != null ? Collections.unmodifiableList(nodes) : Collections.emptyList();
    }

    public synchronized void clearAllErrors() {
        for (List<Ao3Node> nodes : chapterNodesCache.values()) {
            if (nodes != null) {
                for (Ao3Node node : nodes) {
                    if (node != null && node.isError()) {
                        node.setTranslationStatus(TranslationStatus.IDLE);
                        node.setErrorInfo(null);
                    }
                }
            }
        }
    }

    public synchronized void clearTranslations() {
        for (List<Ao3Node> nodes : chapterNodesCache.values()) {
            if (nodes != null) {
                for (Ao3Node node : nodes) {
                    if (node != null) {
                        node.clearTranslation();
                    }
                }
            }
        }
    }

    public synchronized List<Ao3Node> snapshotActiveTranslatedNodes() {
        if (chapterNodesCache.isEmpty()) {
            return Collections.emptyList();
        }
        List<Ao3Node> result = new ArrayList<>();
        for (List<Ao3Node> nodes : chapterNodesCache.values()) {
            if (nodes != null) {
                for (Ao3Node node : nodes) {
                    if (node != null && node.hasActiveOrCompletedTranslation()) {
                        result.add(node);
                    }
                }
            }
        }
        return result;
    }

    public static String stripHtmlTags(String input) {
        if (input == null) return "";
        return HTML_TAG_PATTERN.matcher(input).replaceAll("");
    }

    public static String unescapeHtml(String input) {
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
