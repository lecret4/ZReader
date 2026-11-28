package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 作品本地快照与远端更新对比报告 (Ao3WorkUpdateReport)
 * 纯领域对比模型，支持：
 * 1. 新增 / 删减章节判断与新增章节列表提取；
 * 2. 完结状态变更与预期总章数分母变更（如 25/? -> 25/25 或 25/30）；
 * 3. 已完结作品同章修文检测（字数 wordsDelta 与更新日期变更）；
 * 4. 作品原名与官方预警变更检测。
 */
public class Ao3WorkUpdateReport {

    public static final class LocalSnapshot {
        @NonNull
        public final String workId;
        @NonNull
        public final String rawTitle;
        @NonNull
        public final String chaptersProgress;
        public final int publishedChapters;
        public final int expectedChapters;
        public final boolean completed;
        public final long wordsCount;
        @NonNull
        public final String updatedDate;
        @Nullable
        public final Ao3WorkItem.WarningType warning;
        public final int actualHtmlChapterCount;

        public LocalSnapshot(@NonNull String workId,
                             @Nullable String rawTitle,
                             @Nullable String chaptersProgress,
                             int publishedChapters,
                             int expectedChapters,
                             boolean completed,
                             long wordsCount,
                             @Nullable String updatedDate,
                             @Nullable Ao3WorkItem.WarningType warning,
                             int actualHtmlChapterCount) {
            this.workId = workId.trim();
            this.rawTitle = rawTitle != null ? rawTitle.trim() : "";
            this.chaptersProgress = chaptersProgress != null ? chaptersProgress.trim() : "";
            this.publishedChapters = Math.max(0, publishedChapters);
            this.expectedChapters = expectedChapters > 0 ? expectedChapters : -1;
            this.completed = completed;
            this.wordsCount = wordsCount >= 0L ? wordsCount : -1L;
            this.updatedDate = updatedDate != null ? updatedDate.trim() : "";
            this.warning = warning;
            this.actualHtmlChapterCount = Math.max(0, actualHtmlChapterCount);
        }

        @NonNull
        public static LocalSnapshot from(@NonNull String workId,
                                         @Nullable Ao3Utils.Ao3WorkMetadata fileMeta,
                                         @Nullable ShelfBook shelfBook,
                                         int actualHtmlChapterCount) {
            String rawTitle = (fileMeta != null && !fileMeta.title.isEmpty()) ? fileMeta.title : "";
            String chaptersStr = "";
            if (fileMeta != null && !fileMeta.chapters.isEmpty()) {
                chaptersStr = fileMeta.chapters;
            } else if (shelfBook != null && shelfBook.getAo3Chapters() != null) {
                chaptersStr = shelfBook.getAo3Chapters();
            }

            int[] parsed = Ao3WorkRemoteSnapshot.parseChapterProgress(chaptersStr);
            int published = parsed[0];
            int expected = parsed[1];
            if (published <= 0 && actualHtmlChapterCount > 0) {
                published = actualHtmlChapterCount;
                if (chaptersStr.isEmpty()) {
                    boolean comp = shelfBook != null && shelfBook.isAo3Completed();
                    chaptersStr = comp ? (published + "/" + published) : (published + "/?");
                    if (comp) expected = published;
                }
            }

            boolean completed = (fileMeta != null && !fileMeta.chapters.isEmpty())
                    ? fileMeta.isCompleted()
                    : (shelfBook != null && shelfBook.isAo3Completed());
            long wordsCount = (fileMeta != null) ? fileMeta.wordsCount : -1L;
            String updatedDate = (fileMeta != null) ? fileMeta.getEffectiveUpdatedDate() : "";
            Ao3WorkItem.WarningType warning = (fileMeta != null && !fileMeta.title.isEmpty())
                    ? fileMeta.warning
                    : (shelfBook != null ? shelfBook.getAo3Warning() : null);

            return new LocalSnapshot(
                    workId,
                    rawTitle,
                    chaptersStr,
                    published,
                    expected,
                    completed,
                    wordsCount,
                    updatedDate,
                    warning,
                    actualHtmlChapterCount > 0 ? actualHtmlChapterCount : published
            );
        }

        private static final Pattern H2_HEADING_PATTERN = Pattern.compile(
                "<h2\\s+class=[\"']heading[\"'][^>]*>",
                Pattern.CASE_INSENSITIVE
        );

        public static int countHtmlChapters(@Nullable CharSequence html) {
            if (html == null || html.length() == 0) {
                return 0;
            }
            int count = 0;
            Matcher m = H2_HEADING_PATTERN.matcher(html);
            while (m.find()) {
                count++;
            }
            return count > 0 ? count : 1;
        }
    }

    @NonNull
    private final LocalSnapshot local;
    @NonNull
    private final Ao3WorkRemoteSnapshot remote;
    private final int chapterCountDelta;
    private final int addedChaptersCount;
    private final boolean newlyCompleted;
    private final boolean completionStatusChanged;
    private final boolean expectedChaptersChanged;
    private final long wordsDelta;
    private final boolean wordsChanged;
    private final boolean updatedDateChanged;
    private final boolean titleChanged;
    private final boolean warningChanged;
    @NonNull
    private final List<Ao3ChapterEntry> newChapters;
    private final boolean hasUpdate;

    private Ao3WorkUpdateReport(@NonNull LocalSnapshot local,
                                @NonNull Ao3WorkRemoteSnapshot remote,
                                int chapterCountDelta,
                                int addedChaptersCount,
                                boolean newlyCompleted,
                                boolean completionStatusChanged,
                                boolean expectedChaptersChanged,
                                long wordsDelta,
                                boolean wordsChanged,
                                boolean updatedDateChanged,
                                boolean titleChanged,
                                boolean warningChanged,
                                @NonNull List<Ao3ChapterEntry> newChapters,
                                boolean hasUpdate) {
        this.local = local;
        this.remote = remote;
        this.chapterCountDelta = chapterCountDelta;
        this.addedChaptersCount = addedChaptersCount;
        this.newlyCompleted = newlyCompleted;
        this.completionStatusChanged = completionStatusChanged;
        this.expectedChaptersChanged = expectedChaptersChanged;
        this.wordsDelta = wordsDelta;
        this.wordsChanged = wordsChanged;
        this.updatedDateChanged = updatedDateChanged;
        this.titleChanged = titleChanged;
        this.warningChanged = warningChanged;
        this.newChapters = Collections.unmodifiableList(newChapters);
        this.hasUpdate = hasUpdate;
    }

    @NonNull
    public static Ao3WorkUpdateReport compare(@NonNull LocalSnapshot local,
                                              @NonNull Ao3WorkRemoteSnapshot remote) {
        int localCount = local.publishedChapters > 0 ? local.publishedChapters : local.actualHtmlChapterCount;
        int remoteCount = remote.getPublishedChapters();
        int chapterDelta = (localCount > 0 && remoteCount > 0) ? (remoteCount - localCount) : 0;
        int addedCount = Math.max(0, chapterDelta);

        boolean completionChanged = local.completed != remote.isCompleted();
        boolean newlyCompleted = !local.completed && remote.isCompleted();
        boolean expectedChanged = (localCount > 0 && remoteCount > 0)
                && (local.expectedChapters != remote.getExpectedChapters());

        boolean wordsChanged = local.wordsCount >= 0L
                && remote.getWordsCount() >= 0L
                && local.wordsCount != remote.getWordsCount();
        long wordsDelta = (local.wordsCount >= 0L && remote.getWordsCount() >= 0L)
                ? (remote.getWordsCount() - local.wordsCount)
                : 0L;

        String remoteDate = remote.getEffectiveUpdatedDate();
        boolean dateChanged = !local.updatedDate.isEmpty()
                && !remoteDate.isEmpty()
                && !local.updatedDate.equals(remoteDate);

        boolean titleChanged = !local.rawTitle.isEmpty()
                && !remote.getTitle().isEmpty()
                && !local.rawTitle.equals(remote.getTitle());

        boolean warningChanged = local.warning != null
                && local.warning != remote.getWarning();

        List<Ao3ChapterEntry> addedList = new ArrayList<>();
        if (addedCount > 0 && !remote.getChapters().isEmpty()) {
            for (Ao3ChapterEntry entry : remote.getChapters()) {
                if (entry != null && entry.getChapterIndex() > localCount) {
                    addedList.add(entry);
                }
            }
        }

        boolean hasUpdate = chapterDelta != 0
                || completionChanged
                || expectedChanged
                || wordsChanged
                || dateChanged
                || titleChanged
                || warningChanged;

        return new Ao3WorkUpdateReport(
                local,
                remote,
                chapterDelta,
                addedCount,
                newlyCompleted,
                completionChanged,
                expectedChanged,
                wordsDelta,
                wordsChanged,
                dateChanged,
                titleChanged,
                warningChanged,
                addedList,
                hasUpdate
        );
    }

    @NonNull
    public LocalSnapshot getLocal() {
        return local;
    }

    @NonNull
    public Ao3WorkRemoteSnapshot getRemote() {
        return remote;
    }

    public int getChapterCountDelta() {
        return chapterCountDelta;
    }

    public int getAddedChaptersCount() {
        return addedChaptersCount;
    }

    public boolean isNewlyCompleted() {
        return newlyCompleted;
    }

    public boolean isCompletionStatusChanged() {
        return completionStatusChanged;
    }

    public boolean isExpectedChaptersChanged() {
        return expectedChaptersChanged;
    }

    public long getWordsDelta() {
        return wordsDelta;
    }

    public boolean isWordsChanged() {
        return wordsChanged;
    }

    public boolean isUpdatedDateChanged() {
        return updatedDateChanged;
    }

    public boolean isTitleChanged() {
        return titleChanged;
    }

    public boolean isWarningChanged() {
        return warningChanged;
    }

    @NonNull
    public List<Ao3ChapterEntry> getNewChapters() {
        return newChapters;
    }

    public boolean hasUpdate() {
        return hasUpdate;
    }
}
