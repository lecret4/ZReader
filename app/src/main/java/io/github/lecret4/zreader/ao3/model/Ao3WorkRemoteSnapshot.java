package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 远端作品页（/works/{workId}?view_adult=true）快照模型
 * 用于与本地已下载作品做精准对比，识别新增章节、完结状态变更、字数修订与元信息变更。
 */
public class Ao3WorkRemoteSnapshot implements Serializable {

    private static final long serialVersionUID = 1L;

    @NonNull
    private final String workId;
    @NonNull
    private final String title;
    @NonNull
    private final String author;
    @NonNull
    private final String chaptersProgress;
    private final int publishedChapters;
    private final int expectedChapters;
    private final boolean completed;
    private final long wordsCount;
    @NonNull
    private final String publishedDate;
    @NonNull
    private final String updatedDate;
    @NonNull
    private final Ao3Rating rating;
    @NonNull
    private final String category;
    @NonNull
    private final Ao3WorkItem.WarningType warning;
    @NonNull
    private final List<Ao3ChapterEntry> chapters;
    @NonNull
    private final String downloadHtmlUrl;

    public Ao3WorkRemoteSnapshot(@NonNull String workId,
                                 @Nullable String title,
                                 @Nullable String author,
                                 @Nullable String chaptersProgress,
                                 int publishedChapters,
                                 int expectedChapters,
                                 boolean completed,
                                 long wordsCount,
                                 @Nullable String publishedDate,
                                 @Nullable String updatedDate,
                                 @Nullable Ao3Rating rating,
                                 @Nullable String category,
                                 @Nullable Ao3WorkItem.WarningType warning,
                                 @Nullable List<Ao3ChapterEntry> chapters,
                                 @Nullable String downloadHtmlUrl) {
        this.workId = workId.trim();
        this.title = title != null ? title.trim() : "";
        this.author = author != null ? author.trim() : "";
        this.chaptersProgress = (chaptersProgress != null && !chaptersProgress.trim().isEmpty())
                ? chaptersProgress.trim()
                : (completed ? Math.max(1, publishedChapters) + "/" + Math.max(1, publishedChapters)
                             : Math.max(1, publishedChapters) + "/?");
        this.publishedChapters = Math.max(0, publishedChapters);
        this.expectedChapters = expectedChapters > 0 ? expectedChapters : -1;
        this.completed = completed;
        this.wordsCount = wordsCount >= 0L ? wordsCount : -1L;
        this.publishedDate = publishedDate != null ? publishedDate.trim() : "";
        this.updatedDate = updatedDate != null ? updatedDate.trim() : "";
        this.rating = rating != null ? rating : Ao3Rating.NOT_RATED;
        this.category = category != null ? category.trim() : "";
        this.warning = warning != null ? warning : Ao3WorkItem.WarningType.NONE;
        this.chapters = chapters != null
                ? Collections.unmodifiableList(new ArrayList<>(chapters))
                : Collections.emptyList();
        this.downloadHtmlUrl = downloadHtmlUrl != null ? downloadHtmlUrl.trim() : "";
    }

    /**
     * 解析 "25/?" 或 "10/10" 格式字符串，返回 [已发布章数, 预期总章数（未知为 -1）]
     */
    @NonNull
    public static int[] parseChapterProgress(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new int[]{0, -1};
        }
        String clean = raw.replaceAll("[\\s\\u00A0]+", "");
        String[] parts = clean.split("/");
        int published = 0;
        int expected = -1;
        if (parts.length >= 1) {
            try {
                published = Math.max(0, Integer.parseInt(parts[0].trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length >= 2) {
            String denom = parts[1].trim();
            if (!"?".equals(denom) && !denom.isEmpty()) {
                try {
                    expected = Integer.parseInt(denom);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return new int[]{published, expected};
    }

    @NonNull
    public String getWorkId() {
        return workId;
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    @NonNull
    public String getAuthor() {
        return author;
    }

    @NonNull
    public String getChaptersProgress() {
        return chaptersProgress;
    }

    public int getPublishedChapters() {
        return publishedChapters;
    }

    public int getExpectedChapters() {
        return expectedChapters;
    }

    public boolean isCompleted() {
        return completed;
    }

    public long getWordsCount() {
        return wordsCount;
    }

    @NonNull
    public String getPublishedDate() {
        return publishedDate;
    }

    @NonNull
    public String getUpdatedDate() {
        return updatedDate;
    }

    @NonNull
    public String getEffectiveUpdatedDate() {
        return !updatedDate.isEmpty() ? updatedDate : publishedDate;
    }

    @NonNull
    public Ao3Rating getRating() {
        return rating;
    }

    @NonNull
    public String getCategory() {
        return category;
    }

    @NonNull
    public Ao3WorkItem.WarningType getWarning() {
        return warning;
    }

    @NonNull
    public List<Ao3ChapterEntry> getChapters() {
        return chapters;
    }

    @NonNull
    public String getDownloadHtmlUrl() {
        return downloadHtmlUrl;
    }

    /**
     * 转为供下载通道使用的 Ao3WorkItem（支持传入自定义保存标题以尊重用户重命名）
     */
    @NonNull
    public Ao3WorkItem toAo3WorkItem(@Nullable String preferredFileTitle) {
        String resolvedTitle = (preferredFileTitle != null && !preferredFileTitle.trim().isEmpty())
                ? preferredFileTitle.trim()
                : (!title.isEmpty() ? title : "work_" + workId);
        return new Ao3WorkItem(
                workId,
                resolvedTitle,
                author,
                getEffectiveUpdatedDate(),
                Collections.emptyList(),
                Collections.emptyList(),
                "",
                "English",
                Math.max(0L, wordsCount),
                chaptersProgress,
                0L,
                0L,
                0L,
                0L,
                completed,
                rating,
                warning,
                category.isEmpty() ? "Gen" : category,
                completed ? "✔" : "...",
                Collections.emptyList(),
                false
        );
    }
}
