package io.github.lecret4.zreader.reader.parser;

import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.RandomAccessSource;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 章节独立解析器 (ChapterParser)
 * 采用极速流式逐行扫描，对 Document 的原始字节流进行轻量级扫描并进行正则匹配，
 * 绝不在内存中加载整本文档字符串，亦不冗余持有正文，实现极低开销的秒级章节索引。
 */
public class ChapterParser {

    public static List<Chapter> parseChapters(Document document, String regex) throws IOException {
        if (document == null) return null;
        if (regex == null || regex.trim().isEmpty()) {
            return null;
        }

        Pattern pattern;
        try {
            pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            return null;
        }

        long totalLen = document.getSourceLength();
        if (totalLen <= 0) return null;

        RandomAccessSource source = document.getSource();
        if (source == null) return null;

        Charset charset = document.getCharset();
        if (charset == null) charset = StandardCharsets.UTF_8;
        String charsetName = charset.name().toUpperCase();
        boolean isUtf8 = charsetName.contains("UTF-8");
        boolean isGbk = charsetName.contains("GBK") || charsetName.contains("GB2312") || charsetName.contains("GB18030");
        boolean isDefaultRegex = regex.contains("第") && regex.contains("Chapter");
        boolean usePrefixCheck = (isUtf8 || isGbk) && isDefaultRegex;

        List<Chapter> chapters = new ArrayList<>();
        int chapterIndex = 0;
        long currentChapterStart = 0;
        android.content.Context appContext = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        String currentChapterTitle = (appContext != null)
                ? appContext.getString(io.github.lecret4.zreader.R.string.reader_prologue_title)
                : "Prologue";
        boolean isCurrentChapterPrologue = true;
        boolean firstAddedIsPrologue = false;
        boolean hasFoundAnyChapter = false;

        source.seek(0);
        byte[] buffer = new byte[65536];
        long curPos = 0;
        long lineStartPos = 0;
        int readBytes;

        byte[] lineBuf = new byte[256];
        int lineLen = 0;

        while ((readBytes = source.read(buffer, 0, buffer.length)) != -1) {
            for (int i = 0; i < readBytes; i++) {
                byte b = buffer[i];
                if (b == '\n') {
                    // 章节标题一般较短（<= 180 字节），超长的大段正文直接跳过，杜绝冗余字符串创建与正则开销
                    if (lineLen > 0 && lineLen <= 180) {
                        if (!usePrefixCheck || isCandidateDefaultChapterLine(lineBuf, lineLen, isUtf8, isGbk)) {
                            String line = new String(lineBuf, 0, lineLen, charset);
                            String trimmed = line.trim();
                            if (trimmed.length() > 0 && trimmed.length() <= 60) {
                                // 兼容处理可能携带的简单 HTML 标签（如 <h2>Chapter 1</h2>）
                                if (trimmed.indexOf('<') != -1 && trimmed.indexOf('>') != -1) {
                                    trimmed = trimmed.replaceAll("<[^>]+>", "").trim();
                                }
                                if (pattern.matcher(trimmed).matches()) {
                                    if (lineStartPos > currentChapterStart) {
                                        if (chapters.isEmpty()) {
                                            firstAddedIsPrologue = isCurrentChapterPrologue;
                                        }
                                        chapters.add(new Chapter(chapterIndex++, currentChapterTitle, currentChapterStart, lineStartPos));
                                    }
                                    currentChapterTitle = trimmed;
                                    currentChapterStart = lineStartPos;
                                    isCurrentChapterPrologue = false;
                                    hasFoundAnyChapter = true;
                                }
                            }
                        }
                    }

                    lineLen = 0;
                    lineStartPos = curPos + i + 1;
                } else if (b != '\r') {
                    if (lineLen < 220) {
                        lineBuf[lineLen++] = b;
                    }
                }
            }
            curPos += readBytes;
        }

        // 处理文件末尾最后一行（若末尾未以换行符结尾）
        if (lineLen > 0 && lineLen <= 180) {
            if (!usePrefixCheck || isCandidateDefaultChapterLine(lineBuf, lineLen, isUtf8, isGbk)) {
                String line = new String(lineBuf, 0, lineLen, charset);
                String trimmed = line.trim();
                if (trimmed.length() > 0 && trimmed.length() <= 60) {
                    if (trimmed.indexOf('<') != -1 && trimmed.indexOf('>') != -1) {
                        trimmed = trimmed.replaceAll("<[^>]+>", "").trim();
                    }
                    if (pattern.matcher(trimmed).matches()) {
                        if (lineStartPos > currentChapterStart) {
                            if (chapters.isEmpty()) {
                                firstAddedIsPrologue = isCurrentChapterPrologue;
                            }
                            chapters.add(new Chapter(chapterIndex++, currentChapterTitle, currentChapterStart, lineStartPos));
                        }
                        currentChapterTitle = trimmed;
                        currentChapterStart = lineStartPos;
                        isCurrentChapterPrologue = false;
                        hasFoundAnyChapter = true;
                    }
                }
            }
        }

        if (currentChapterStart < totalLen) {
            if (chapters.isEmpty()) {
                firstAddedIsPrologue = isCurrentChapterPrologue;
            }
            chapters.add(new Chapter(chapterIndex++, currentChapterTitle, currentChapterStart, totalLen));
        }

        // 若全书没有任何一行命中章节标题正则，完全移除兜底机制，视为解析失败
        if (!hasFoundAnyChapter || chapters.isEmpty()) {
            return null;
        }

        // 若仅匹配到唯一章节且为默认序章，视为无有效章节
        if (chapters.size() == 1 && firstAddedIsPrologue) {
            return null;
        }

        return chapters;
    }

    private static boolean isCandidateDefaultChapterLine(byte[] buf, int len, boolean isUtf8, boolean isGbk) {
        int i = 0;
        // 略过行首空白字符（半角空格、制表符、全角空格）
        while (i < len) {
            byte b = buf[i];
            if (b == ' ' || b == '\t') {
                i++;
            } else if (isUtf8 && i + 2 < len && (buf[i] & 0xFF) == 0xE3 && (buf[i + 1] & 0xFF) == 0x80 && (buf[i + 2] & 0xFF) == 0x80) {
                // UTF-8 全角空格 \u3000
                i += 3;
            } else if (isGbk && i + 1 < len && (buf[i] & 0xFF) == 0xA1 && (buf[i + 1] & 0xFF) == 0xA1) {
                // GBK 全角空格 \u3000
                i += 2;
            } else {
                break;
            }
        }
        if (i >= len) return false;

        byte b0 = buf[i];
        // 常见 ASCII 英文起始 (Chapter, Episode, Part, Act, Book, Preface, Prologue, Epilogue, Afterword) 或 HTML 标签
        if (b0 == 'C' || b0 == 'c' || b0 == 'E' || b0 == 'e' || b0 == 'P' || b0 == 'p' ||
                b0 == 'A' || b0 == 'a' || b0 == 'B' || b0 == 'b' || b0 == '<') {
            return true;
        }

        if (isUtf8 && i + 2 < len) {
            int u0 = buf[i] & 0xFF;
            int u1 = buf[i + 1] & 0xFF;
            int u2 = buf[i + 2] & 0xFF;

            if (u0 == 0xE7 && u1 == 0xAC && u2 == 0xAC) return true; // 第
            if (u0 == 0xE6 && u1 == 0xAD && u2 == 0xA3) return true; // 正
            if (u0 == 0xE5 && u1 == 0x8D && u2 == 0xB7) return true; // 卷
            if (u0 == 0xE5 && u1 == 0xBC && u2 == 0x95) return true; // 引
            if (u0 == 0xE5 && u1 == 0x89 && u2 == 0x8D) return true; // 前
            if (u0 == 0xE5 && u1 == 0xBA && u2 == 0x8F) return true; // 序
            if (u0 == 0xE5 && u1 == 0xB0 && u2 == 0xBE) return true; // 尾
            if (u0 == 0xE5 && u1 == 0x90 && u2 == 0x8E) return true; // 后
            if (u0 == 0xE7 && u1 == 0xBB && u2 == 0x93) return true; // 结
            if (u0 == 0xE7 && u1 == 0x95 && u2 == 0xAA) return true; // 番
            if (u0 == 0xE9 && u1 == 0x99 && u2 == 0x84) return true; // 附
        } else if (isGbk && i + 1 < len) {
            int g0 = buf[i] & 0xFF;
            int g1 = buf[i + 1] & 0xFF;

            if (g0 == 0xB5 && g1 == 0xDA) return true; // 第
            if (g0 == 0xD5 && g1 == 0xFD) return true; // 正
            if (g0 == 0xBE && g1 == 0xED) return true; // 卷
            if (g0 == 0xD2 && g1 == 0xFD) return true; // 引
            if (g0 == 0xC7 && g1 == 0xB0) return true; // 前
            if (g0 == 0xD0 && g1 == 0xF2) return true; // 序
            if (g0 == 0xCE && g1 == 0xB2) return true; // 尾
            if (g0 == 0xBA && g1 == 0xF3) return true; // 后
            if (g0 == 0xBD && g1 == 0xE1) return true; // 结
            if (g0 == 0xB7 && g1 == 0xAC) return true; // 番
            if (g0 == 0xB8 && g1 == 0xBD) return true; // 附
        }
        return false;
    }
}
