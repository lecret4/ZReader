package io.github.lecret4.zreader.shelf.model;

import android.content.Context;

import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.util.FileUtils;

import java.io.IOException;
import java.io.Serializable;

/**
 * 书籍条目统一领域抽象契约 (IBookItem)
 * 统一 ShelfBook（书架藏书）与 FootprintBook（阅读足迹）的核心契约。
 */
public interface IBookItem extends Serializable {

    String getUri();

    String getFileName();

    String getDisplayName();

    default String getDisplayTitle() {
        return getDisplayName();
    }

    default String getTitle() {
        return getDisplayName();
    }

    String getFormat();

    int getReadProgressPercent();

    ReadingProgress getReadingProgress();

    long getLastAccessTime();

    default Document toDocument(Context context) throws IOException {
        return FileUtils.parseDocument(context, this);
    }
}
