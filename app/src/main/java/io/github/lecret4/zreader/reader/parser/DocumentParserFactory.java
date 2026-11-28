package io.github.lecret4.zreader.reader.parser;

import io.github.lecret4.zreader.reader.data.RandomAccessSource;

/**
 * 文档解析器工厂
 * 统一提供纯文本字符解析器，专注原始字符 IO
 */
public class DocumentParserFactory {

    private static final DocumentParser DEFAULT_PARSER = new PlainTextParser();

    public static DocumentParser getParser(String fileName) {
        return DEFAULT_PARSER;
    }

    public static DocumentParser getParser(String fileName, RandomAccessSource source) {
        return DEFAULT_PARSER;
    }
}
