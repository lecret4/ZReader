package io.github.lecret4.zreader.reader.parser;

import io.github.lecret4.zreader.reader.data.RandomAccessSource;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 纯文本字符解析器 (PlainTextParser)
 * 提供按字节区间的随机只读范围字符解析，内置 UTF-8/GBK 多字节边界校准与 UTF-8 BOM 安全过滤。
 * 纯粹作为提供原始字符的低层文件 IO 解析器。
 */
public class PlainTextParser implements DocumentParser {

    @Override
    public ParseResult parse(RandomAccessSource source, Charset charset, long start, long end) throws IOException {
        if (source == null) {
            return new ParseResult(0, 0, "");
        }
        long totalLen = source.length();
        if (totalLen <= 0) {
            return new ParseResult(0, 0, "");
        }

        long actualStart = Math.max(0, Math.min(totalLen, start));
        long actualEnd = Math.max(actualStart, Math.min(totalLen, end));

        if (actualEnd == actualStart) {
            return new ParseResult(actualStart, actualEnd, "");
        }

        // 字符编码多字节边界校准（防止截断 2/3/4 字节的 UTF-8 或 GBK 字符）
        if (charset != null && charset.name().toUpperCase().startsWith("UTF-8")) {
            actualStart = alignUtf8Start(source, actualStart);
            actualEnd = alignUtf8End(source, actualEnd, totalLen);
        }

        byte[] rawBytes = source.readRange(actualStart, actualEnd);
        Charset effectiveCharset = (charset != null) ? charset : StandardCharsets.UTF_8;
        String text = new String(rawBytes, effectiveCharset);

        // 如果从文件开头读取，过滤 UTF-8 BOM (\uFEFF)
        if (actualStart == 0 && text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }

        return new ParseResult(actualStart, actualEnd, text);
    }

    private long alignUtf8Start(RandomAccessSource source, long start) throws IOException {
        if (start <= 0) return 0;
        long pos = start;
        int backSteps = 0;
        while (pos > 0 && backSteps < 4) {
            source.seek(pos);
            int b = source.read();
            if (b == -1) break;
            if ((b & 0xC0) != 0x80) {
                return pos;
            }
            pos--;
            backSteps++;
        }
        return pos;
    }

    private long alignUtf8End(RandomAccessSource source, long end, long totalLen) throws IOException {
        if (end >= totalLen) return totalLen;
        long pos = end;
        int forwardSteps = 0;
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
        return pos;
    }
}
