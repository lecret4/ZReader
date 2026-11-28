package io.github.lecret4.zreader.reader.parser;

import io.github.lecret4.zreader.reader.data.RandomAccessSource;

import java.io.IOException;
import java.nio.charset.Charset;

/**
 * 统一文档解析器接口 (DocumentParser)
 * 纯粹负责按字节范围解码并提供原始文本字符，不涉及任何样式信息。
 */
public interface DocumentParser {

    ParseResult parse(RandomAccessSource source, Charset charset, long start, long end) throws IOException;
}
