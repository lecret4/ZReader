package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 系列全量元数据实体 (Ao3SeriesDetails)
 * 记录整个系列的标题、创作者、简介说明、统计数据与完结状态。
 * 实现 TranslatableUnit 接口，支持统一视口调度、多级缓存查询与翻译进度可视化 (ProgressVisualMission.Target)。
 */
public class Ao3SeriesDetails implements Serializable, TranslatableUnit {

    // 1. 运行时交互与翻译状态 (瞬时状态，不参与持久化)
    private transient TranslationStatus translationStatus = TranslationStatus.IDLE;
    private transient String errorInfo = null;
    private transient Ao3SeriesDetails.Data translationData = null;

    // 2. 原文数据模型 (包含系列所有元数据，字段全部只读不可变)
    private final Ao3SeriesDetails.Data originalData;

    public Ao3SeriesDetails(@NonNull String seriesId,
                            @NonNull String title,
                            @Nullable String author,
                            @Nullable String description,
                            @Nullable String notes,
                            @Nullable String begunDate,
                            @Nullable String updatedDate,
                            long wordsCount,
                            int worksCount,
                            boolean isCompleted,
                            long bookmarksCount) {
        this.originalData = new Ao3SeriesDetails.Data(
                seriesId, title, author, description, notes,
                begunDate, updatedDate, wordsCount, worksCount, isCompleted, bookmarksCount
        );
    }

    public Ao3SeriesDetails(@NonNull Ao3SeriesDetails.Data originalData) {
        this.originalData = originalData;
    }

    // =========================================================================
    // TranslatableUnit 接口实现
    // =========================================================================

    @NonNull
    @Override
    public String getUnitId() {
        return "series:" + originalData.getSeriesId();
    }

    @NonNull
    @Override
    public String getWorkId() {
        return "series_" + originalData.getSeriesId();
    }

    @NonNull
    @Override
    public TranslationStatus getTranslationStatus() {
        return translationStatus != null ? translationStatus : TranslationStatus.IDLE;
    }

    @Override
    public void setTranslationStatus(@NonNull TranslationStatus status) {
        this.translationStatus = status;
        if (status != TranslationStatus.ERROR) {
            this.errorInfo = null;
        }
    }

    @Nullable
    @Override
    public String getErrorInfo() {
        return errorInfo;
    }

    @Override
    public void setErrorInfo(@Nullable String errorInfo) {
        this.errorInfo = errorInfo;
        if (errorInfo != null) {
            this.translationStatus = TranslationStatus.ERROR;
        }
    }

    @NonNull
    @Override
    public Ao3SeriesDetails.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3SeriesDetails.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3SeriesDetails.Data) {
            this.translationData = (Ao3SeriesDetails.Data) data;
        }
    }

    @NonNull
    @Override
    public Translatable createTranslationSkeleton(@NonNull String targetLanguage) {
        return originalData.createTranslationSkeleton(targetLanguage);
    }

    @Override
    public boolean isFastStaticMappingOnly() {
        return false;
    }

    @Override
    public boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx) {
        if (settings == null) settings = AppServices.getSettingManager();
        if (settings == null) return true;
        io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig cfg =
                io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(settings);
        return cfg.seriesTitleTranslationEnabled || cfg.seriesDescTranslationEnabled;
    }

    @Override
    public boolean isCrossWorkSlot(int slotIndex) {
        return false;
    }

    // =========================================================================
    // 基础数据访问委托
    // =========================================================================

    @NonNull
    public String getSeriesId() {
        return originalData.getSeriesId();
    }

    @NonNull
    public String getTitle() {
        return originalData.getTitle();
    }

    @NonNull
    public String getAuthor() {
        return originalData.getAuthor();
    }

    @Nullable
    public String getDescription() {
        return originalData.getDescription();
    }

    @Nullable
    public String getNotes() {
        return originalData.getNotes();
    }

    @NonNull
    public String getBegunDate() {
        return originalData.getBegunDate();
    }

    @NonNull
    public String getUpdatedDate() {
        return originalData.getUpdatedDate();
    }

    public long getWordsCount() {
        return originalData.getWordsCount();
    }

    public int getWorksCount() {
        return originalData.getWorksCount();
    }

    public boolean isCompleted() {
        return originalData.isCompleted();
    }

    public long getBookmarksCount() {
        return originalData.getBookmarksCount();
    }

    // =========================================================================
    // 翻译展示内容获取
    // =========================================================================

    @NonNull
    public String getDisplayTitle(boolean isTranslationEnabled) {
        if (isTranslationEnabled && translationData != null && Data.hasValidTranslation(translationData.getTitle())) {
            return translationData.getTitle();
        }
        return originalData.getTitle();
    }

    @NonNull
    public String getDisplayDescription(boolean isTranslationEnabled) {
        String merged = buildDisplaySegmented(
                originalData.getDescriptionSegments(),
                translationData != null ? translationData.getDescriptionLines() : null,
                isTranslationEnabled
        );
        return merged != null ? merged : "";
    }

    @NonNull
    public String getDisplayNotes(boolean isTranslationEnabled) {
        String merged = buildDisplaySegmented(
                originalData.getNotesSegments(),
                translationData != null ? translationData.getNotesLines() : null,
                isTranslationEnabled
        );
        return merged != null ? merged : "";
    }

    @Nullable
    private static String buildDisplaySegmented(@NonNull SimpleStyleCodec.SegmentedLines origSeg,
                                                @Nullable List<String> transLines,
                                                boolean isTranslationEnabled) {
        if (origSeg.isEmpty()) return null;
        if (!isTranslationEnabled || transLines == null || !Data.hasValidTranslations(transLines)) {
            return SimpleStyleCodec.joinLinesWithSeparators(origSeg.lines, origSeg.separators);
        }
        List<String> merged = new ArrayList<>(origSeg.lines.size());
        for (int i = 0; i < origSeg.lines.size(); i++) {
            String t = i < transLines.size() ? transLines.get(i) : null;
            merged.add(Data.hasValidTranslation(t) ? t : origSeg.lines.get(i));
        }
        return SimpleStyleCodec.joinLinesWithSeparators(merged, origSeg.separators);
    }

    // =========================================================================
    // 内部数据载体 (Ao3SeriesDetails.Data)
    // =========================================================================

    public static class Data implements Translatable, Serializable {

        public static final String SKIPPED = Translatable.SKIPPED;

        public static boolean isResolved(@Nullable CharSequence text) {
            return text != null && text.length() > 0;
        }

        public static boolean isSkipped(@Nullable CharSequence text) {
            return text != null && SKIPPED.contentEquals(text);
        }

        public static boolean hasValidTranslation(@Nullable CharSequence text) {
            return text != null && text.length() > 0 && !SKIPPED.contentEquals(text);
        }

        public static boolean hasValidTranslations(@Nullable List<String> lines) {
            if (lines == null || lines.isEmpty()) return false;
            for (String line : lines) {
                if (hasValidTranslation(line)) return true;
            }
            return false;
        }

        private final String seriesId;
        private String title;
        private final String author;
        private final List<String> descriptionLines = new ArrayList<>();
        private final List<String> descriptionSeparators = new ArrayList<>();
        private final List<String> notesLines = new ArrayList<>();
        private final List<String> notesSeparators = new ArrayList<>();
        private final String begunDate;
        private final String updatedDate;
        private final long wordsCount;
        private final int worksCount;
        private final boolean isCompleted;
        private final long bookmarksCount;

        public Data(@NonNull String seriesId,
                    @Nullable String title,
                    @Nullable String author,
                    @Nullable String description,
                    @Nullable String notes,
                    @Nullable String begunDate,
                    @Nullable String updatedDate,
                    long wordsCount,
                    int worksCount,
                    boolean isCompleted,
                    long bookmarksCount) {
            this(seriesId, title, author,
                    SimpleStyleCodec.splitLinesForSlots(description),
                    SimpleStyleCodec.splitLinesForSlots(notes),
                    begunDate, updatedDate, wordsCount, worksCount, isCompleted, bookmarksCount);
        }

        private Data(@NonNull String seriesId,
                     @Nullable String title,
                     @Nullable String author,
                     @NonNull SimpleStyleCodec.SegmentedLines descriptionSeg,
                     @NonNull SimpleStyleCodec.SegmentedLines notesSeg,
                     @Nullable String begunDate,
                     @Nullable String updatedDate,
                     long wordsCount,
                     int worksCount,
                     boolean isCompleted,
                     long bookmarksCount) {
            this(seriesId, title, author,
                    descriptionSeg.lines, descriptionSeg.separators,
                    notesSeg.lines, notesSeg.separators,
                    begunDate, updatedDate, wordsCount, worksCount, isCompleted, bookmarksCount);
        }

        private Data(@NonNull String seriesId,
                     @Nullable String title,
                     @Nullable String author,
                     @Nullable List<String> descriptionLines,
                     @Nullable List<String> descriptionSeparators,
                     @Nullable List<String> notesLines,
                     @Nullable List<String> notesSeparators,
                     @Nullable String begunDate,
                     @Nullable String updatedDate,
                     long wordsCount,
                     int worksCount,
                     boolean isCompleted,
                     long bookmarksCount) {
            this.seriesId = seriesId.trim();
            if (title != null && !title.isEmpty()) {
                if (isSkipped(title)) {
                    this.title = SKIPPED;
                } else {
                    this.title = !title.trim().isEmpty() ? title.trim() : null;
                }
            } else {
                this.title = null;
            }
            this.author = (author != null && !author.trim().isEmpty()) ? author.trim() : "Anonymous";
            if (descriptionLines != null) this.descriptionLines.addAll(descriptionLines);
            if (descriptionSeparators != null) this.descriptionSeparators.addAll(descriptionSeparators);
            if (notesLines != null) this.notesLines.addAll(notesLines);
            if (notesSeparators != null) this.notesSeparators.addAll(notesSeparators);
            this.begunDate = begunDate != null ? begunDate.trim() : "";
            this.updatedDate = updatedDate != null ? updatedDate.trim() : "";
            this.wordsCount = Math.max(0, wordsCount);
            this.worksCount = Math.max(0, worksCount);
            this.isCompleted = isCompleted;
            this.bookmarksCount = Math.max(0, bookmarksCount);
        }

        @NonNull
        public String getSeriesId() {
            return seriesId;
        }

        @Nullable
        public String getTitle() {
            return title;
        }

        public void setTitle(@Nullable String title) {
            this.title = title;
        }

        @NonNull
        public String getAuthor() {
            return author;
        }

        @NonNull
        public List<String> getDescriptionLines() {
            return Collections.unmodifiableList(descriptionLines);
        }

        @NonNull
        public SimpleStyleCodec.SegmentedLines getDescriptionSegments() {
            return new SimpleStyleCodec.SegmentedLines(descriptionLines, descriptionSeparators);
        }

        @Nullable
        public String getDescription() {
            return resolveJoinedOrState(descriptionLines, descriptionSeparators);
        }

        public void setDescription(@Nullable String description) {
            descriptionLines.clear();
            descriptionSeparators.clear();
            SimpleStyleCodec.SegmentedLines seg = SimpleStyleCodec.splitLinesForSlots(description);
            descriptionLines.addAll(seg.lines);
            descriptionSeparators.addAll(seg.separators);
        }

        @NonNull
        public List<String> getNotesLines() {
            return Collections.unmodifiableList(notesLines);
        }

        @NonNull
        public SimpleStyleCodec.SegmentedLines getNotesSegments() {
            return new SimpleStyleCodec.SegmentedLines(notesLines, notesSeparators);
        }

        @Nullable
        public String getNotes() {
            return resolveJoinedOrState(notesLines, notesSeparators);
        }

        public void setNotes(@Nullable String notes) {
            notesLines.clear();
            notesSeparators.clear();
            SimpleStyleCodec.SegmentedLines seg = SimpleStyleCodec.splitLinesForSlots(notes);
            notesLines.addAll(seg.lines);
            notesSeparators.addAll(seg.separators);
        }

        @Nullable
        private static String resolveJoinedOrState(@NonNull List<String> lines, @NonNull List<String> separators) {
            if (lines.isEmpty()) return null;
            if (hasValidTranslations(lines)) {
                return SimpleStyleCodec.joinLinesWithSeparators(lines, separators);
            }
            for (String line : lines) {
                if (!isSkipped(line)) return null;
            }
            return SKIPPED;
        }

        @NonNull
        public String getBegunDate() {
            return begunDate;
        }

        @NonNull
        public String getUpdatedDate() {
            return updatedDate;
        }

        public long getWordsCount() {
            return wordsCount;
        }

        public int getWorksCount() {
            return worksCount;
        }

        public boolean isCompleted() {
            return isCompleted;
        }

        public long getBookmarksCount() {
            return bookmarksCount;
        }

        @NonNull
        public Ao3SeriesDetails.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            SettingManager sm = AppServices.getSettingManager();
            io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config =
                    (sm != null) ? io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(sm) : null;
            boolean titleEnabled = config == null || config.seriesTitleTranslationEnabled;
            boolean descEnabled = config == null || config.seriesDescTranslationEnabled;

            String skelTitle = (!titleEnabled || title == null || title.trim().isEmpty()) ? Translatable.SKIPPED : null;
            List<String> skelDescLines = createLineSkeleton(descriptionLines, descEnabled);
            List<String> skelNotesLines = createLineSkeleton(notesLines, descEnabled);
            return new Ao3SeriesDetails.Data(
                    seriesId, skelTitle, author,
                    skelDescLines, descriptionSeparators,
                    skelNotesLines, notesSeparators,
                    begunDate, updatedDate, wordsCount, worksCount, isCompleted, bookmarksCount
            );
        }

        private static List<String> createLineSkeleton(@NonNull List<String> srcLines, boolean enabled) {
            List<String> out = new ArrayList<>(srcLines.size());
            for (String line : srcLines) {
                out.add((!enabled || SimpleStyleCodec.isVisiblyBlank(line)) ? Translatable.SKIPPED : null);
            }
            return out;
        }

        public void merge(@NonNull Ao3SeriesDetails.Data other) {
            if (other.title != null) this.title = other.title;
            int dCount = Math.min(descriptionLines.size(), other.descriptionLines.size());
            for (int i = 0; i < dCount; i++) {
                String v = other.descriptionLines.get(i);
                if (v != null) descriptionLines.set(i, v);
            }
            int nCount = Math.min(notesLines.size(), other.notesLines.size());
            for (int i = 0; i < nCount; i++) {
                String v = other.notesLines.get(i);
                if (v != null) notesLines.set(i, v);
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other, null);
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other, @Nullable Language targetLang) {
            List<String> list = new ArrayList<>(1 + descriptionLines.size() + notesLines.size());
            Ao3SeriesDetails.Data otherData = (other instanceof Ao3SeriesDetails.Data) ? (Ao3SeriesDetails.Data) other : null;
            SettingManager sm = AppServices.getSettingManager();
            io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config =
                    (sm != null) ? io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(sm) : null;

            boolean titleEnabled = config == null || config.seriesTitleTranslationEnabled;
            boolean descEnabled = config == null || config.seriesDescTranslationEnabled;
            int seriesDescMask = (config != null) ? config.seriesDescRetainedMask : SimpleStyleCodec.resolveSeriesDescRetainedMask(null);

            // Slot 0: Title
            if (!titleEnabled || title == null || title.trim().isEmpty()) {
                list.add(null);
            } else if (otherData != null && isResolved(otherData.title)) {
                list.add(null);
            } else {
                list.add(title);
            }

            // Slots 1 .. D: Description Lines
            appendTranslatableLines(list, descriptionLines,
                    otherData != null ? otherData.descriptionLines : null, descEnabled, seriesDescMask);

            // Slots D + 1 .. D + N: Notes Lines
            appendTranslatableLines(list, notesLines,
                    otherData != null ? otherData.notesLines : null, descEnabled, seriesDescMask);

            return list;
        }

        private static void appendTranslatableLines(@NonNull List<String> out,
                                                    @NonNull List<String> origLines,
                                                    @Nullable List<String> otherLines,
                                                    boolean enabled,
                                                    int retainedMask) {
            for (int i = 0; i < origLines.size(); i++) {
                String line = origLines.get(i);
                if (!enabled || SimpleStyleCodec.isVisiblyBlank(line)) {
                    out.add(null);
                } else if (otherLines != null && i < otherLines.size() && isResolved(otherLines.get(i))) {
                    out.add(null);
                } else {
                    out.add(SimpleStyleCodec.filterAllowedStyles(line, retainedMask));
                }
            }
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            for (int i = 0; i < results.size(); i++) {
                String res = results.get(i);
                if (res != null) {
                    applyTranslation(i, res);
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex < 0) return;
            if (globalIndex == 0) {
                this.title = text;
                return;
            }
            int descIdx = globalIndex - 1;
            int dSize = descriptionLines.size();
            if (descIdx < dSize) {
                descriptionLines.set(descIdx, text);
                return;
            }
            int notesIdx = descIdx - dSize;
            if (notesIdx < notesLines.size()) {
                notesLines.set(notesIdx, text);
            }
        }

        @Override
        public boolean isFullyTranslated() {
            if (!isResolved(title)) return false;
            for (String d : descriptionLines) {
                if (!isResolved(d)) return false;
            }
            for (String n : notesLines) {
                if (!isResolved(n)) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            if (hasValidTranslation(title)) return false;
            if (hasValidTranslations(descriptionLines)) return false;
            if (hasValidTranslations(notesLines)) return false;
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return isEmpty();
        }
    }
}
