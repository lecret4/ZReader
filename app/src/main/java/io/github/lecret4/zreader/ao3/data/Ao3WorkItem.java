package io.github.lecret4.zreader.ao3.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AO3 作品卡片实体 (Ao3WorkItem)
 * 遵循自渲染组件与调度单元规范：
 * 1. 实现 TranslatableUnit，作为视口与调度生命周期实体；
 * 2. 内部持有对称的 originalData（不可变原文）与 translationData（渐进填充译文）；
 * 3. 瞬时运行时状态 (translationStatus, errorInfo 等) 声明为 transient，不参与序列化；
 * 4. 对外透明暴露便利委托方法，与旧代码保持一致调用。
 */
public class Ao3WorkItem implements Serializable, TranslatableUnit {

    public enum WarningType {
        NONE("–"),                  // 无警告 (短横杠 en-dash)
        APPLIED("!"),               // 警告适用
        CHOSE_NOT_TO_USE("?");      // 作者选择不采用警告

        private final String symbol;

        WarningType(String symbol) {
            this.symbol = symbol;
        }

        public String getSymbol() {
            return symbol;
        }
    }

    // 1. 运行时交互与翻译状态 (瞬时状态，不参与持久化)
    private transient TranslationStatus translationStatus = TranslationStatus.IDLE;
    private transient String errorInfo = null;
    private transient Ao3WorkItem.Data translationData = null;
    private transient boolean inShelf;
    @Nullable
    private transient String authorPath = null;
    private transient boolean seriesCard = false;
    private transient int seriesWorksCount = 0;
    private transient boolean showingOriginalTitle = false;
    private transient final Set<Integer> showingOriginalFandomIndices = new HashSet<>();
    private transient final Set<Integer> showingOriginalTagIndices = new HashSet<>();
    private transient final Set<Integer> showingOriginalSeriesIndices = new HashSet<>();
    private transient final Set<Integer> showingOriginalSummaryParas = new HashSet<>();

    // 2. 原文数据模型 (包含卡片所有元数据，字段全部只读不可变)
    private final Ao3WorkItem.Data originalData;

    public Ao3WorkItem(String id,
                       String title,
                       String author,
                       String updatedDate,
                       List<String> fandoms,
                       List<Ao3Tag> tags,
                       String summary,
                       String language,
                       long wordsCount,
                       String chapterProgress,
                       long comments,
                       long kudos,
                       long bookmarks,
                       long hits,
                       boolean isCompleted,
                       Ao3Rating rating,
                       WarningType warning,
                       String category,
                       String completionBadge,
                       List<Ao3SeriesInfo> seriesList,
                       boolean isRestricted) {
        this.originalData = new Ao3WorkItem.Data(
                id, title, author, updatedDate, fandoms, tags, summary, language,
                wordsCount, chapterProgress, comments, kudos, bookmarks, hits,
                isCompleted, rating, warning, category, completionBadge, seriesList,
                isRestricted
        );
        this.inShelf = false;
    }

    public Ao3WorkItem(@NonNull Ao3WorkItem.Data originalData) {
        this.originalData = originalData;
        this.inShelf = false;
    }

    // =========================================================================
    // TranslatableUnit 接口实现
    // =========================================================================

    @NonNull
    @Override
    public String getUnitId() {
        return "work:" + originalData.getId();
    }

    @NonNull
    @Override
    public String getWorkId() {
        return originalData.getId();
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
    public Ao3WorkItem.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3WorkItem.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3WorkItem.Data) {
            this.translationData = (Ao3WorkItem.Data) data;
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
        return Ao3CardRenderConfig.get(settings).anyWorkPartTranslationEnabled;
    }

    @Override
    public boolean hasCrossWorkSlots() {
        return true;
    }

    @Override
    public boolean isCrossWorkSlot(int slotIndex) {
        // 槽位布局：
        // [0 .. S - 1]: Summary 按行分段 (作品专属，S >= 0)
        // [S]: Title (作品专属)
        // [S + 1 .. S + F]: Fandoms (跨作品共享)
        // [S + F + 1 .. S + F + T]: Tags (跨作品共享)
        // [S + F + T + 1 .. S + F + T + Sr]: Series (跨作品共享)
        return slotIndex >= originalData.getSummaryLineCount() + 1;
    }

    @Nullable
    public String getAuthorPath() {
        return authorPath;
    }

    public void setAuthorPath(@Nullable String authorPath) {
        this.authorPath = (authorPath != null && !authorPath.trim().isEmpty()) ? authorPath.trim() : null;
    }

    public boolean isShowingOriginalTitle() {
        return showingOriginalTitle;
    }

    public void toggleShowingOriginalTitle() {
        this.showingOriginalTitle = !this.showingOriginalTitle;
    }

    public boolean isShowingOriginalFandom(int index) {
        return showingOriginalFandomIndices.contains(index);
    }

    public void toggleShowingOriginalFandom(int index) {
        if (!showingOriginalFandomIndices.remove(index)) {
            showingOriginalFandomIndices.add(index);
        }
    }

    public boolean isShowingOriginalTag(int index) {
        return showingOriginalTagIndices.contains(index);
    }

    public void toggleShowingOriginalTag(int index) {
        if (!showingOriginalTagIndices.remove(index)) {
            showingOriginalTagIndices.add(index);
        }
    }

    public boolean isShowingOriginalSeries(int index) {
        return showingOriginalSeriesIndices.contains(index);
    }

    public void toggleShowingOriginalSeries(int index) {
        if (!showingOriginalSeriesIndices.remove(index)) {
            showingOriginalSeriesIndices.add(index);
        }
    }

    public boolean isShowingOriginalSummaryPara(int paraIndex) {
        return showingOriginalSummaryParas.contains(paraIndex);
    }

    public void toggleShowingOriginalSummaryPara(int paraIndex) {
        if (!showingOriginalSummaryParas.remove(paraIndex)) {
            showingOriginalSummaryParas.add(paraIndex);
        }
    }

    @NonNull
    public Set<Integer> getShowingOriginalSummaryParas() {
        return Collections.unmodifiableSet(showingOriginalSummaryParas);
    }

    public void toggleAllSummaryOriginal(int totalParas, @Nullable List<String> transLines) {
        if (totalParas <= 0) return;
        boolean allTransHidden = true;
        for (int i = 0; i < totalParas; i++) {
            String t = (transLines != null && i < transLines.size()) ? transLines.get(i) : null;
            if (Data.hasValidTranslation(t) && !showingOriginalSummaryParas.contains(i)) {
                allTransHidden = false;
                break;
            }
        }
        if (allTransHidden) {
            showingOriginalSummaryParas.clear();
        } else {
            for (int i = 0; i < totalParas; i++) {
                showingOriginalSummaryParas.add(i);
            }
        }
    }

    public void resetShowingOriginal() {
        showingOriginalTitle = false;
        showingOriginalFandomIndices.clear();
        showingOriginalTagIndices.clear();
        showingOriginalSeriesIndices.clear();
        showingOriginalSummaryParas.clear();
    }

    @Override
    public void clearTranslation() {
        TranslatableUnit.super.clearTranslation();
        resetShowingOriginal();
    }

    // =========================================================================
    // 便利委托方法 (向下兼容现有调用)
    // =========================================================================

    public static String formatCount(long count) {
        return String.format(Locale.US, "%,d", count);
    }

    public static String formatWords(long count) {
        return formatCount(count);
    }

    public static String formatKudos(long count) {
        return formatCount(count);
    }

    public String getWordsFormatted() {
        return originalData.getWordsFormatted();
    }

    public String getCommentsFormatted() {
        return originalData.getCommentsFormatted();
    }

    public String getKudosFormatted() {
        return originalData.getKudosFormatted();
    }

    public String getBookmarksFormatted() {
        return originalData.getBookmarksFormatted();
    }

    public String getHitsFormatted() {
        return originalData.getHitsFormatted();
    }

    public String getId() {
        return originalData.getId();
    }

    public boolean isSeriesCard() {
        return seriesCard;
    }

    public int getSeriesWorksCount() {
        return seriesWorksCount;
    }

    public void setSeriesCard(boolean seriesCard, int seriesWorksCount) {
        this.seriesCard = seriesCard;
        this.seriesWorksCount = Math.max(0, seriesWorksCount);
    }

    public String getTitle() {
        return originalData.getTitle();
    }

    public String getAuthor() {
        return originalData.getAuthor();
    }

    public String getUpdatedDate() {
        return originalData.getUpdatedDate();
    }

    public String getDate() {
        return originalData.getDate();
    }

    public List<String> getFandoms() {
        return originalData.getFandoms();
    }

    public List<Ao3Tag> getTags() {
        return originalData.getTags();
    }

    public List<String> getWarnings() {
        return originalData.getWarnings();
    }

    public List<String> getCharacters() {
        return originalData.getCharacters();
    }

    public List<String> getRelationships() {
        return originalData.getRelationships();
    }

    public List<String> getFreeforms() {
        return originalData.getFreeforms();
    }

    public List<Ao3SeriesInfo> getSeriesList() {
        return originalData.getSeriesList();
    }

    public boolean hasSeries() {
        return originalData.hasSeries();
    }

    @Nullable
    public Ao3SeriesInfo getFirstSeries() {
        return originalData.getFirstSeries();
    }

    public String getSummary() {
        return originalData.getSummary();
    }

    public String getLanguage() {
        return originalData.getLanguage();
    }

    public long getWordsCount() {
        return originalData.getWordsCount();
    }

    public String getChapterProgress() {
        return originalData.getChapterProgress();
    }

    public long getComments() {
        return originalData.getComments();
    }

    public long getKudos() {
        return originalData.getKudos();
    }

    public long getBookmarks() {
        return originalData.getBookmarks();
    }

    public long getHits() {
        return originalData.getHits();
    }

    public boolean isCompleted() {
        return originalData.isCompleted();
    }

    public Ao3Rating getRating() {
        return originalData.getRating();
    }

    public WarningType getWarning() {
        return originalData.getWarning();
    }

    public String getCategory() {
        return originalData.getCategory();
    }

    @NonNull
    public static String getCategorySymbol(@Nullable String category) {
        if (category == null || category.trim().isEmpty() || "None".equalsIgnoreCase(category.trim())) {
            return "";
        }
        String cat = category.trim();
        if ("M/M".equalsIgnoreCase(cat)) return "♂♂";
        if ("F/F".equalsIgnoreCase(cat)) return "♀♀";
        if ("F/M".equalsIgnoreCase(cat)) return "⚥";
        if ("Gen".equalsIgnoreCase(cat)) return "∅";
        if ("Multi".equalsIgnoreCase(cat)) return "✦";
        if ("Other".equalsIgnoreCase(cat)) return "~";

        if (cat.contains(",")) return "✦";
        if (cat.contains("M/M")) return "♂♂";
        if (cat.contains("F/F")) return "♀♀";
        if (cat.contains("F/M")) return "⚥";
        if (cat.contains("Multi")) return "✦";
        if (cat.contains("Other")) return "~";
        if (cat.contains("Gen")) return "∅";

        return cat;
    }

    @NonNull
    public String getCategorySymbol() {
        return getCategorySymbol(getCategory());
    }

    public String getCompletionBadge() {
        return originalData.getCompletionBadge();
    }

    public boolean isRestricted() {
        return originalData.isRestricted();
    }

    public boolean isInShelf() {
        return inShelf;
    }

    public void setInShelf(boolean inShelf) {
        this.inShelf = inShelf;
    }

    // =========================================================================
    // Ao3WorkItem.Data 虚拟数据模型 (实现 Translatable 契约)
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

        @NonNull
        private String language;
        private final String id;
        private String title;
        private final String author;
        private final String updatedDate;
        private final List<String> fandoms = new ArrayList<>();
        private final List<Ao3Tag> tags = new ArrayList<>();
        private final List<Ao3SeriesInfo> seriesList = new ArrayList<>();
        private final List<String> summaryLines = new ArrayList<>();
        private final List<String> summarySeparators = new ArrayList<>();
        private final long wordsCount;
        private final String wordsFormatted;
        private final String chapterProgress;
        private final long comments;
        private final long kudos;
        private final long bookmarks;
        private final long hits;
        private final boolean isCompleted;
        private final Ao3Rating rating;
        private final WarningType warning;
        private final String category;
        private final String completionBadge;
        private final boolean isRestricted;

        public Data(String id,
                    String title,
                    String author,
                    String updatedDate,
                    List<String> fandoms,
                    List<Ao3Tag> tags,
                    String summary,
                    String language,
                    long wordsCount,
                    String chapterProgress,
                    long comments,
                    long kudos,
                    long bookmarks,
                    long hits,
                    boolean isCompleted,
                    Ao3Rating rating,
                    WarningType warning,
                    String category,
                    String completionBadge,
                    List<Ao3SeriesInfo> seriesList,
                    boolean isRestricted) {
            this(id, title, author, updatedDate, fandoms, tags,
                    SimpleStyleCodec.splitLinesForSlots(summary),
                    language, wordsCount, chapterProgress, comments, kudos, bookmarks, hits,
                    isCompleted, rating, warning, category, completionBadge, seriesList, isRestricted);
        }

        private Data(String id,
                     String title,
                     String author,
                     String updatedDate,
                     List<String> fandoms,
                     List<Ao3Tag> tags,
                     @NonNull SimpleStyleCodec.SegmentedLines summarySegments,
                     String language,
                     long wordsCount,
                     String chapterProgress,
                     long comments,
                     long kudos,
                     long bookmarks,
                     long hits,
                     boolean isCompleted,
                     Ao3Rating rating,
                     WarningType warning,
                     String category,
                     String completionBadge,
                     List<Ao3SeriesInfo> seriesList,
                     boolean isRestricted) {
            this(id, title, author, updatedDate, fandoms, tags,
                    summarySegments.lines, summarySegments.separators,
                    language, wordsCount, chapterProgress, comments, kudos, bookmarks, hits,
                    isCompleted, rating, warning, category, completionBadge, seriesList, isRestricted);
        }

        private Data(String id,
                     String title,
                     String author,
                     String updatedDate,
                     List<String> fandoms,
                     List<Ao3Tag> tags,
                     @Nullable List<String> summaryLines,
                     @Nullable List<String> summarySeparators,
                     String language,
                     long wordsCount,
                     String chapterProgress,
                     long comments,
                     long kudos,
                     long bookmarks,
                     long hits,
                     boolean isCompleted,
                     Ao3Rating rating,
                     WarningType warning,
                     String category,
                     String completionBadge,
                     List<Ao3SeriesInfo> seriesList,
                     boolean isRestricted) {
            this.id = id != null ? id : "";
            if (title != null && !title.isEmpty()) {
                if (isSkipped(title)) {
                    this.title = SKIPPED;
                } else {
                    this.title = !title.trim().isEmpty() ? title : null;
                }
            } else {
                this.title = null;
            }
            this.author = author != null ? author : "";
            this.updatedDate = updatedDate != null ? updatedDate : "";
            if (fandoms != null) this.fandoms.addAll(fandoms);
            if (tags != null) this.tags.addAll(tags);
            if (seriesList != null) this.seriesList.addAll(seriesList);
            if (summaryLines != null) this.summaryLines.addAll(summaryLines);
            if (summarySeparators != null) this.summarySeparators.addAll(summarySeparators);
            this.language = (language != null && !language.trim().isEmpty()) ? language.trim() : "English";
            this.wordsCount = wordsCount;
            this.wordsFormatted = Ao3WorkItem.formatCount(wordsCount);
            this.chapterProgress = chapterProgress != null ? chapterProgress : (isCompleted ? "1/1" : "1/?");
            this.comments = comments;
            this.kudos = kudos;
            this.bookmarks = bookmarks;
            this.hits = hits;
            this.isCompleted = isCompleted;
            this.rating = rating != null ? rating : Ao3Rating.GENERAL;
            this.warning = warning != null ? warning : WarningType.NONE;
            this.category = category != null ? category : "Gen";
            this.completionBadge = (completionBadge != null && ("✔".equals(completionBadge) || "...".equals(completionBadge)))
                    ? completionBadge
                    : (isCompleted ? "✔" : "...");
            this.isRestricted = isRestricted;
        }

        @NonNull
        public String getLanguage() {
            return language;
        }

        public void setLanguage(@NonNull String language) {
            this.language = language;
        }

        public String getId() {
            return id;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(@Nullable String title) {
            this.title = title;
        }

        public String getAuthor() {
            return author;
        }

        public String getUpdatedDate() {
            return updatedDate;
        }

        public String getDate() {
            return updatedDate;
        }

        public List<String> getFandoms() {
            return fandoms;
        }

        public List<Ao3Tag> getTags() {
            return tags;
        }

        public List<String> getWarnings() {
            List<String> list = new ArrayList<>();
            for (Ao3Tag t : tags) {
                if (t != null && t.getType() == Ao3Tag.Type.WARNING) {
                    list.add(t.getName());
                }
            }
            return list;
        }

        public List<String> getCharacters() {
            List<String> list = new ArrayList<>();
            for (Ao3Tag t : tags) {
                if (t != null && t.getType() == Ao3Tag.Type.CHARACTER) {
                    list.add(t.getName());
                }
            }
            return list;
        }

        public List<String> getRelationships() {
            List<String> list = new ArrayList<>();
            for (Ao3Tag t : tags) {
                if (t != null && t.getType() == Ao3Tag.Type.RELATIONSHIP) {
                    list.add(t.getName());
                }
            }
            return list;
        }

        public List<String> getFreeforms() {
            List<String> list = new ArrayList<>();
            for (Ao3Tag t : tags) {
                if (t != null && t.getType() == Ao3Tag.Type.FREEFORM) {
                    list.add(t.getName());
                }
            }
            return list;
        }

        public List<Ao3SeriesInfo> getSeriesList() {
            return Collections.unmodifiableList(seriesList);
        }

        public boolean hasSeries() {
            return !seriesList.isEmpty();
        }

        @Nullable
        public Ao3SeriesInfo getFirstSeries() {
            return seriesList.isEmpty() ? null : seriesList.get(0);
        }

        public int getSummaryLineCount() {
            return summaryLines.size();
        }

        @NonNull
        public List<String> getSummaryLines() {
            return Collections.unmodifiableList(summaryLines);
        }

        @NonNull
        public SimpleStyleCodec.SegmentedLines getSummarySegments() {
            return new SimpleStyleCodec.SegmentedLines(summaryLines, summarySeparators);
        }

        @Nullable
        public String getSummary() {
            if (summaryLines.isEmpty()) {
                return null;
            }
            if (hasValidTranslations(summaryLines)) {
                return SimpleStyleCodec.joinLinesWithSeparators(summaryLines, summarySeparators);
            }
            boolean allSkipped = true;
            for (String line : summaryLines) {
                if (!isSkipped(line)) {
                    allSkipped = false;
                    break;
                }
            }
            return allSkipped ? SKIPPED : null;
        }

        public void setSummary(@Nullable String summary) {
            summaryLines.clear();
            summarySeparators.clear();
            SimpleStyleCodec.SegmentedLines seg = SimpleStyleCodec.splitLinesForSlots(summary);
            summaryLines.addAll(seg.lines);
            summarySeparators.addAll(seg.separators);
        }

        public long getWordsCount() {
            return wordsCount;
        }

        public String getWordsFormatted() {
            return wordsFormatted;
        }

        public String getChapterProgress() {
            return chapterProgress;
        }

        public long getComments() {
            return comments;
        }

        public String getCommentsFormatted() {
            return Ao3WorkItem.formatCount(comments);
        }

        public long getKudos() {
            return kudos;
        }

        public String getKudosFormatted() {
            return Ao3WorkItem.formatCount(kudos);
        }

        public long getBookmarks() {
            return bookmarks;
        }

        public String getBookmarksFormatted() {
            return Ao3WorkItem.formatCount(bookmarks);
        }

        public long getHits() {
            return hits;
        }

        public String getHitsFormatted() {
            return Ao3WorkItem.formatCount(hits);
        }

        public boolean isCompleted() {
            return isCompleted;
        }

        public Ao3Rating getRating() {
            return rating;
        }

        public WarningType getWarning() {
            return warning;
        }

        public String getCategory() {
            return category;
        }

        public String getCompletionBadge() {
            return (completionBadge != null && ("✔".equals(completionBadge) || "...".equals(completionBadge)))
                    ? completionBadge
                    : (isCompleted ? "✔" : "...");
        }

        public boolean isRestricted() {
            return isRestricted;
        }

        // =========================================================================
        // 翻译骨架与合并 (Skeleton & Merge)
        // =========================================================================

        @NonNull
        public Ao3WorkItem.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            List<String> skelFandoms = new ArrayList<>();
            for (String f : fandoms) {
                skelFandoms.add((f == null || f.trim().isEmpty()) ? Translatable.SKIPPED : null);
            }

            List<Ao3Tag> skelTags = new ArrayList<>();
            for (Ao3Tag t : tags) {
                Ao3Tag.Type type = (t != null) ? t.getType() : Ao3Tag.Type.FREEFORM;
                String name = (t != null && t.getName() != null && !t.getName().trim().isEmpty()) ? null : Translatable.SKIPPED;
                skelTags.add(new Ao3Tag(name, type));
            }

            boolean isSameLang = Language.from(this.language).isSame(Language.from(targetLanguage));
            List<String> skelSummaryLines = new ArrayList<>(summaryLines.size());
            for (String line : summaryLines) {
                skelSummaryLines.add((isSameLang || SimpleStyleCodec.isVisiblyBlank(line)) ? Translatable.SKIPPED : null);
            }
            String skelTitle = (title == null || title.trim().isEmpty()) ? Translatable.SKIPPED : null;

            List<Ao3SeriesInfo> skelSeries = new ArrayList<>();
            for (Ao3SeriesInfo s : seriesList) {
                if (s == null) continue;
                String skelSTitle = (s.getSeriesTitle().trim().isEmpty()) ? Translatable.SKIPPED : null;
                String transPrefix = StaticDictionary.translateSeriesPartPrefix(s.getPart(), targetLanguage, null);
                skelSeries.add(new Ao3SeriesInfo(s.getSeriesId(), skelSTitle != null ? skelSTitle : "", s.getPart(), transPrefix));
            }

            return new Ao3WorkItem.Data(
                    id, skelTitle, author, updatedDate, skelFandoms, skelTags,
                    skelSummaryLines, summarySeparators, targetLanguage,
                    wordsCount, chapterProgress, comments, kudos, bookmarks, hits,
                    isCompleted, rating, warning, category, completionBadge, skelSeries,
                    isRestricted
            );
        }

        public void merge(@NonNull Ao3WorkItem.Data other) {
            if (other.title != null) this.title = other.title;
            int summaryCount = Math.min(summaryLines.size(), other.summaryLines.size());
            for (int i = 0; i < summaryCount; i++) {
                String val = other.summaryLines.get(i);
                if (val != null) summaryLines.set(i, val);
            }
            int fCount = Math.min(fandoms.size(), other.fandoms.size());
            for (int i = 0; i < fCount; i++) {
                String val = other.fandoms.get(i);
                if (val != null) fandoms.set(i, val);
            }
            int tCount = Math.min(tags.size(), other.tags.size());
            for (int i = 0; i < tCount; i++) {
                Ao3Tag oTag = other.tags.get(i);
                if (oTag != null && oTag.getName() != null) {
                    tags.set(i, oTag);
                }
            }
            int seriesCount = Math.min(seriesList.size(), other.seriesList.size());
            for (int i = 0; i < seriesCount; i++) {
                Ao3SeriesInfo oSeries = other.seriesList.get(i);
                if (oSeries != null && oSeries.getSeriesTitle() != null && !oSeries.getSeriesTitle().isEmpty()) {
                    Ao3SeriesInfo cur = seriesList.get(i);
                    if (cur != null) {
                        seriesList.set(i, cur.withTitle(oSeries.getSeriesTitle()));
                    }
                }
            }
        }

        // =========================================================================
        // Translatable 契约实现 (动态槽位映射协议)
        // 槽位布局：
        // [0 .. S - 1]                  -> SummaryLines (优先入队，按行/段拆分为 S 槽位)
        // [S]                           -> Title
        // [S + 1 .. S + F]              -> Fandoms (1..F)
        // [S + F + 1 .. S + F + T]      -> Tags (1..T)
        // [S + F + T + 1 .. S + F + T + Sr] -> Series (1..Sr)
        // =========================================================================

        private boolean isTagTypeEnabled(@Nullable SettingManager sm, @Nullable Ao3Tag.Type type) {
            if (sm == null) sm = AppServices.getSettingManager();
            if (sm == null || type == null) return true;
            switch (type) {
                case WARNING:
                    return !"ORIGINAL".equalsIgnoreCase(sm.get(SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION, String.class, "ORIGINAL"));
                case RELATIONSHIP:
                    return !"ORIGINAL".equalsIgnoreCase(sm.get(SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION, String.class, "ORIGINAL"));
                case CHARACTER:
                    return !"ORIGINAL".equalsIgnoreCase(sm.get(SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION, String.class, "ORIGINAL"));
                case FREEFORM:
                default:
                    return !"ORIGINAL".equalsIgnoreCase(sm.get(SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION, String.class, "ORIGINAL"));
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
            List<String> list = new ArrayList<>();
            Ao3WorkItem.Data otherData = (other instanceof Ao3WorkItem.Data) ? (Ao3WorkItem.Data) other : null;
            SettingManager sm = AppServices.getSettingManager();
            Ao3CardRenderConfig config = (sm != null) ? Ao3CardRenderConfig.get(sm) : null;
            boolean isSameLang = targetLang != null && Language.from(this.language).isSame(targetLang);

            // 1. Summary Lines (槽位 0 ~ S - 1，优先入队)
            // 当作品本身语言与目标语言一致时，简介固定无需翻译
            boolean summaryEnabled = config == null || config.summaryTranslationEnabled;
            int cardSummaryMask = (config != null) ? config.summaryRetainedMask : SimpleStyleCodec.resolveCardSummaryRetainedMask(null);
            for (int i = 0; i < summaryLines.size(); i++) {
                String origLine = summaryLines.get(i);
                if (!summaryEnabled || SimpleStyleCodec.isVisiblyBlank(origLine) || isSameLang) {
                    list.add(null);
                } else if (otherData != null && i < otherData.summaryLines.size() && isResolved(otherData.summaryLines.get(i))) {
                    list.add(null);
                } else {
                    list.add(SimpleStyleCodec.filterAllowedStyles(origLine, cardSummaryMask));
                }
            }

            // 2. Title (槽位 S)
            boolean titleEnabled = config == null || config.titleTranslationEnabled;
            if (!titleEnabled || title == null || title.trim().isEmpty()) {
                list.add(null);
            } else if (otherData != null && isResolved(otherData.title)) {
                list.add(null);
            } else {
                list.add(title);
            }

            // 3. Fandoms (槽位 2 ~ F + 1)
            boolean fandomEnabled = config == null || config.fandomTranslationEnabled;
            for (int i = 0; i < fandoms.size(); i++) {
                String fandom = fandoms.get(i);
                if (!fandomEnabled || fandom == null || fandom.trim().isEmpty()) {
                    list.add(null);
                } else if (otherData != null && i < otherData.fandoms.size() && isResolved(otherData.fandoms.get(i))) {
                    list.add(null);
                } else {
                    list.add(fandom);
                }
            }

            // 4. Tags (槽位 F + 2 ~ F + T + 1)
            boolean warningEnabled = config == null || config.warningTranslationEnabled;
            boolean relEnabled = config == null || config.relationshipTranslationEnabled;
            boolean charEnabled = config == null || config.characterTranslationEnabled;
            boolean freeEnabled = config == null || config.freeformTranslationEnabled;

            for (int i = 0; i < tags.size(); i++) {
                Ao3Tag tag = tags.get(i);
                boolean tagEnabled = tag != null;
                if (tagEnabled) {
                    switch (tag.getType()) {
                        case WARNING: tagEnabled = warningEnabled; break;
                        case RELATIONSHIP: tagEnabled = relEnabled; break;
                        case CHARACTER: tagEnabled = charEnabled; break;
                        case FREEFORM: default: tagEnabled = freeEnabled; break;
                    }
                }
                if (!tagEnabled || tag == null || tag.getName() == null || tag.getName().trim().isEmpty()) {
                    list.add(null);
                } else if (otherData != null && i < otherData.tags.size() && otherData.tags.get(i) != null && isResolved(otherData.tags.get(i).getName())) {
                    list.add(null);
                } else {
                    list.add(tag.getName());
                }
            }

            // 5. Series (槽位 F + T + 2 ~ F + T + S + 1)
            boolean seriesTitleEnabled = config == null || config.seriesTranslationEnabled;
            for (int i = 0; i < seriesList.size(); i++) {
                Ao3SeriesInfo s = seriesList.get(i);
                if (!seriesTitleEnabled || s == null || s.getSeriesTitle().trim().isEmpty()) {
                    list.add(null);
                } else if (otherData != null && i < otherData.seriesList.size() && isResolved(otherData.seriesList.get(i).getSeriesTitle())) {
                    list.add(null);
                } else {
                    list.add(s.getSeriesTitle());
                }
            }

            return list;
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

            // 0 .. S - 1 -> Summary Lines (优先槽位)
            int sSize = summaryLines.size();
            if (globalIndex < sSize) {
                summaryLines.set(globalIndex, text);
                return;
            }

            // S -> Title
            if (globalIndex == sSize) {
                this.title = text;
                return;
            }

            // S + 1 .. S + F -> Fandoms
            int fandomStart = sSize + 1;
            int fSize = fandoms.size();
            if (globalIndex < fandomStart + fSize) {
                int fIdx = globalIndex - fandomStart;
                while (fandoms.size() <= fIdx) {
                    fandoms.add(null);
                }
                fandoms.set(fIdx, text);
                return;
            }

            // S + F + 1 .. S + F + T -> Tags
            int tagStart = fandomStart + fSize;
            int tSize = tags.size();
            if (globalIndex < tagStart + tSize) {
                int tIdx = globalIndex - tagStart;
                if (tIdx < tags.size()) {
                    Ao3Tag orig = tags.get(tIdx);
                    Ao3Tag.Type type = (orig != null) ? orig.getType() : Ao3Tag.Type.FREEFORM;
                    tags.set(tIdx, new Ao3Tag(text, type));
                }
                return;
            }

            // S + F + T + 1 .. S + F + T + Sr -> Series
            int seriesStart = tagStart + tSize;
            int srSize = seriesList.size();
            if (globalIndex < seriesStart + srSize) {
                int sIdx = globalIndex - seriesStart;
                if (sIdx < seriesList.size()) {
                    Ao3SeriesInfo orig = seriesList.get(sIdx);
                    if (orig != null && text != null) {
                        seriesList.set(sIdx, orig.withTitle(text));
                    }
                }
            }
        }

        @Override
        public boolean isFullyTranslated() {
            SettingManager sm = AppServices.getSettingManager();
            Ao3CardRenderConfig config = (sm != null) ? Ao3CardRenderConfig.get(sm) : null;
            boolean titleEnabled = config == null || config.titleTranslationEnabled;
            boolean fandomEnabled = config == null || config.fandomTranslationEnabled;
            boolean summaryEnabled = config == null || config.summaryTranslationEnabled;
            boolean seriesTitleEnabled = config == null || config.seriesTranslationEnabled;

            // 1. Title
            if (titleEnabled && !isResolved(title)) return false;

            // 2. Fandoms
            if (fandomEnabled) {
                for (String f : fandoms) {
                    if (!isResolved(f)) return false;
                }
            }

            // 3. Tags
            boolean warningEnabled = config == null || config.warningTranslationEnabled;
            boolean relEnabled = config == null || config.relationshipTranslationEnabled;
            boolean charEnabled = config == null || config.characterTranslationEnabled;
            boolean freeEnabled = config == null || config.freeformTranslationEnabled;

            for (Ao3Tag t : tags) {
                if (t != null && t.getType() != null) {
                    boolean enabled;
                    switch (t.getType()) {
                        case WARNING: enabled = warningEnabled; break;
                        case RELATIONSHIP: enabled = relEnabled; break;
                        case CHARACTER: enabled = charEnabled; break;
                        case FREEFORM: default: enabled = freeEnabled; break;
                    }
                    if (enabled && !isResolved(t.getName())) return false;
                }
            }

            // 4. Summary
            if (summaryEnabled) {
                for (String sLine : summaryLines) {
                    if (!isResolved(sLine)) return false;
                }
            }

            // 5. Series
            if (seriesTitleEnabled) {
                for (Ao3SeriesInfo s : seriesList) {
                    if (s != null && !isResolved(s.getSeriesTitle())) return false;
                }
            }

            return true;
        }

        @Override
        public boolean isEmpty() {
            if (hasValidTranslation(title)) return false;
            if (hasValidTranslations(summaryLines)) return false;
            for (String f : fandoms) {
                if (hasValidTranslation(f)) return false;
            }
            for (Ao3Tag t : tags) {
                if (t != null && hasValidTranslation(t.getName())) return false;
            }
            for (Ao3SeriesInfo s : seriesList) {
                if (s != null && hasValidTranslation(s.getSeriesTitle())) return false;
            }
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return rating != null && warning != null && category != null;
        }

        @Override
        public boolean isPayloadEmpty() {
            return isEmpty();
        }
    }
}
