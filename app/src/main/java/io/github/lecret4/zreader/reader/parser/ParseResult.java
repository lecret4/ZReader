package io.github.lecret4.zreader.reader.parser;

/**
 * 局部解析结果封装 (ParseResult)
 * 仅包含解析得到的字符区间与纯文本，彻底解耦样式信息。
 */
public class ParseResult {

    private final long actualStart;
    private final long actualEnd;
    private final String text;

    public ParseResult(long actualStart, long actualEnd, String text) {
        this.actualStart = actualStart;
        this.actualEnd = actualEnd;
        this.text = text != null ? text : "";
    }

    public long getActualStart() {
        return actualStart;
    }

    public long getActualEnd() {
        return actualEnd;
    }

    public String getText() {
        return text;
    }
}
