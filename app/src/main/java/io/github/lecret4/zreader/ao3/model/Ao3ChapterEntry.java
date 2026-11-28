package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.Objects;

/**
 * AO3 章节目录条目 (Ao3ChapterEntry)
 * 对应 AO3 /works/{workId}/navigate 页面中的单章索引信息
 */
public class Ao3ChapterEntry implements Serializable {
    private static final long serialVersionUID = 1L;

    private final int chapterIndex; // 1-based 序号 (1, 2, 3...)
    @Nullable
    private final String chapterId;  // AO3 章节唯一 ID (如 78703816)，若为单章作品则为 null
    @NonNull
    private final String title;      // 章节标题
    @Nullable
    private final String date;       // 发布/更新日期

    public Ao3ChapterEntry(int chapterIndex, @Nullable String chapterId, @NonNull String title, @Nullable String date) {
        this.chapterIndex = chapterIndex;
        this.chapterId = chapterId;
        this.title = title;
        this.date = date;
    }

    public int getChapterIndex() {
        return chapterIndex;
    }

    @Nullable
    public String getChapterId() {
        return chapterId;
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    @Nullable
    public String getDate() {
        return date;
    }

    public boolean isSingleChapter() {
        return chapterId == null || chapterId.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3ChapterEntry that = (Ao3ChapterEntry) o;
        return chapterIndex == that.chapterIndex &&
                Objects.equals(chapterId, that.chapterId) &&
                Objects.equals(title, that.title);
    }

    @Override
    public int hashCode() {
        return Objects.hash(chapterIndex, chapterId, title);
    }

    @NonNull
    @Override
    public String toString() {
        return "Ao3ChapterEntry{" +
                "chapterIndex=" + chapterIndex +
                ", chapterId='" + chapterId + '\'' +
                ", title='" + title + '\'' +
                ", date='" + date + '\'' +
                '}';
    }
}
