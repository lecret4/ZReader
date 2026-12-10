package io.github.lecret4.zreader.reader.data;

/**
 * 章节数据模型 (Chapter)
 * 封装章节索引、标题与该章节在全文中的起止字符偏移区间 [startIndexOnContent, endIndexOnContent)。
 * 去除冗余持有的正文字符串 content，由 Document 按需从底层数据源流式读取或分块缓存，杜绝内存膨胀。
 */
public class Chapter {

    private final int index;
    private final String title;
    private final long startIndexOnContent;
    private final long endIndexOnContent;

    public Chapter(int index, String title, long startIndexOnContent, long endIndexOnContent) {
        this.index = index;
        if (title != null && !title.trim().isEmpty()) {
            this.title = title.trim();
        } else {
            android.content.Context appContext = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            this.title = (appContext != null)
                    ? appContext.getString(io.github.lecret4.zreader.R.string.reader_chapter_part_format, index + 1)
                    : ("Part " + (index + 1));
        }
        this.startIndexOnContent = Math.max(0, startIndexOnContent);
        this.endIndexOnContent = Math.max(this.startIndexOnContent, endIndexOnContent);
    }

    public int getIndex() {
        return index;
    }

    public String getTitle() {
        return title;
    }

    public long getStartIndexOnContent() {
        return startIndexOnContent;
    }

    public long getEndIndexOnContent() {
        return endIndexOnContent;
    }

    public long getContentLength() {
        return Math.max(0, endIndexOnContent - startIndexOnContent);
    }

    @Override
    public String toString() {
        return title + " [" + startIndexOnContent + " ~ " + endIndexOnContent + "]";
    }
}
