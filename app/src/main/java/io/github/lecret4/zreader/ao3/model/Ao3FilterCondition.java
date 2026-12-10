package io.github.lecret4.zreader.ao3.model;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AO3 唯一单条筛选条件模型 (Ao3FilterCondition)
 * 职责：
 * 统一表示主浏览页顶栏活跃胶囊、筛选记录弹窗、以及联想推荐黑盒输入输出中的单条筛选条件，
 * 完整承载条件类别、包含/排除极性、本地化展示文本及可回写 Ao3FilterParams 的结构化载荷。
 */
public class Ao3FilterCondition implements Serializable, Comparable<Ao3FilterCondition> {

    public enum Type {
        KEYWORD(Ao3FilterFieldId.ANY_FIELD, R.string.ao3_suggest_type_keyword, false),
        TITLE(Ao3FilterFieldId.TITLE, R.string.ao3_suggest_type_title, false),
        CREATOR(Ao3FilterFieldId.CREATOR, R.string.ao3_suggest_type_creator, false),
        DATE(Ao3FilterFieldId.DATE, R.string.ao3_suggest_type_date, false),
        COMPLETION(Ao3FilterFieldId.COMPLETION, R.string.ao3_suggest_type_completion, false),
        CROSSOVER(Ao3FilterFieldId.CROSSOVER, R.string.ao3_suggest_type_crossover, false),
        SINGLE_CHAPTER(Ao3FilterFieldId.SINGLE_CHAPTER, R.string.ao3_suggest_type_single_chapter, false),
        WORDS(Ao3FilterFieldId.WORDS, R.string.ao3_suggest_type_words, false),
        LANGUAGE(Ao3FilterFieldId.LANGUAGE, R.string.ao3_suggest_type_language, false),
        FANDOM(Ao3FilterFieldId.FANDOMS, R.string.ao3_suggest_type_fandom, true),
        RATING(Ao3FilterFieldId.RATING, R.string.ao3_suggest_type_rating, false),
        WARNING(Ao3FilterFieldId.WARNINGS, R.string.ao3_suggest_type_warning, false),
        CATEGORY(Ao3FilterFieldId.CATEGORIES, R.string.ao3_suggest_type_category, false),
        CHARACTER(Ao3FilterFieldId.CHARACTERS, R.string.ao3_suggest_type_character, true),
        RELATIONSHIP(Ao3FilterFieldId.RELATIONSHIPS, R.string.ao3_suggest_type_relationship, true),
        ADDITIONAL_TAGS(Ao3FilterFieldId.ADDITIONAL_TAGS, R.string.ao3_suggest_type_freeform, true),
        HITS(Ao3FilterFieldId.HITS, R.string.ao3_suggest_type_hits, false),
        KUDOS(Ao3FilterFieldId.KUDOS, R.string.ao3_suggest_type_kudos, false),
        COMMENTS(Ao3FilterFieldId.COMMENTS, R.string.ao3_suggest_type_comments, false),
        BOOKMARKS(Ao3FilterFieldId.BOOKMARKS, R.string.ao3_suggest_type_bookmarks, false),
        SORT(Ao3FilterFieldId.SORT_BY, R.string.ao3_suggest_type_sort, false),
        SORT_DIRECTION(Ao3FilterFieldId.SORT_DIRECTION, R.string.ao3_suggest_type_sort_direction, false);

        private static final Map<Ao3FilterFieldId, Type> BY_FIELD_ID = buildFieldIdMap();

        @NonNull
        private final Ao3FilterFieldId fieldId;
        @StringRes
        private final int labelRes;
        private final boolean multiTag;

        Type(@NonNull Ao3FilterFieldId fieldId, @StringRes int labelRes, boolean multiTag) {
            this.fieldId = fieldId;
            this.labelRes = labelRes;
            this.multiTag = multiTag;
        }

        @NonNull
        public Ao3FilterFieldId getFieldId() {
            return fieldId;
        }

        @Nullable
        public static Type fromFieldId(@Nullable Ao3FilterFieldId fieldId) {
            return fieldId != null ? BY_FIELD_ID.get(fieldId) : null;
        }

        @StringRes
        public int getLabelRes() {
            return labelRes;
        }

        public boolean isMultiTag() {
            return multiTag;
        }

        private static Map<Ao3FilterFieldId, Type> buildFieldIdMap() {
            Map<Ao3FilterFieldId, Type> map = new EnumMap<>(Ao3FilterFieldId.class);
            for (Type t : values()) {
                map.put(t.fieldId, t);
            }
            return Collections.unmodifiableMap(map);
        }
    }

    public static final Comparator<Ao3FilterCondition> DISPLAY_PRIORITY_COMPARATOR =
            Ao3FilterCondition::compareDisplayPriority;

    private static final AtomicInteger PRIORITY_VERSION = new AtomicInteger(0);
    private static volatile int[] includePriorityWeights = buildDefaultPriorityWeights();
    private static volatile int[] excludePriorityWeights = buildDefaultPriorityWeights();

    private final Type type;
    private final UiText displayText;
    private final UiText valueDisplayText;
    private final boolean excluded;

    @Nullable private final String textValue;
    @Nullable private final Ao3FilterParams.CompletionFilter completion;
    @Nullable private final Ao3FilterParams.CrossoverFilter crossover;
    @Nullable private final Ao3FilterParams.SingleChapterFilter singleChapter;
    @Nullable private final Ao3FilterParams.LanguageFilterMode languageMode;
    @Nullable private final Ao3FilterParams.SortOrder sortOrder;
    @Nullable private final Ao3FilterParams.SortDirection sortDirection;
    @Nullable private final Ao3Rating singleRating;
    @Nullable private final Set<Ao3Rating> excludedRatings;
    @Nullable private final Set<Ao3Warning> warnings;
    @Nullable private final Set<String> categories;

    private Ao3FilterCondition(@NonNull Builder builder) {
        this.type = builder.type;
        this.displayText = builder.displayText;
        this.valueDisplayText = builder.valueDisplayText != null ? builder.valueDisplayText : builder.displayText;
        this.excluded = builder.excluded;
        this.textValue = builder.textValue;
        this.completion = builder.completion;
        this.crossover = builder.crossover;
        this.singleChapter = builder.singleChapter;
        this.languageMode = builder.languageMode;
        this.sortOrder = builder.sortOrder;
        this.sortDirection = builder.sortDirection;
        this.singleRating = builder.singleRating;
        this.excludedRatings = builder.excludedRatings != null
                ? Collections.unmodifiableSet(new LinkedHashSet<>(builder.excludedRatings))
                : null;
        this.warnings = builder.warnings != null
                ? Collections.unmodifiableSet(new LinkedHashSet<>(builder.warnings))
                : null;
        this.categories = builder.categories != null
                ? Collections.unmodifiableSet(new LinkedHashSet<>(builder.categories))
                : null;
    }

    @NonNull
    public static Ao3FilterCondition fromRemoteTag(@NonNull String remoteType, @NonNull String tagText) {
        String normalizedTag = tagText.trim();
        String lower = remoteType.trim().toLowerCase(Locale.ROOT);
        Type mappedType;
        int pillRes;
        switch (lower) {
            case "relationship":
                mappedType = Type.RELATIONSHIP;
                pillRes = R.string.ao3_pill_relationship;
                break;
            case "fandom":
                mappedType = Type.FANDOM;
                pillRes = R.string.ao3_pill_fandom;
                break;
            case "freeform":
                mappedType = Type.ADDITIONAL_TAGS;
                pillRes = R.string.ao3_pill_additional_tags;
                break;
            case "character":
            default:
                mappedType = Type.CHARACTER;
                pillRes = R.string.ao3_pill_character;
                break;
        }
        return new Builder(mappedType, UiText.res(pillRes, normalizedTag))
                .valueDisplayText(UiText.raw(normalizedTag))
                .textValue(normalizedTag)
                .excluded(false)
                .build();
    }

    @NonNull
    public Ao3FilterCondition withExcluded(boolean targetExcluded) {
        if (this.excluded == targetExcluded) {
            return this;
        }
        return new Builder(this.type, this.displayText)
                .valueDisplayText(this.valueDisplayText)
                .excluded(targetExcluded)
                .textValue(this.textValue)
                .completion(this.completion)
                .crossover(this.crossover)
                .singleChapter(this.singleChapter)
                .languageMode(this.languageMode)
                .sortOrder(this.sortOrder)
                .sortDirection(this.sortDirection)
                .singleRating(this.singleRating)
                .excludedRatings(this.excludedRatings)
                .warnings(this.warnings)
                .categories(this.categories)
                .build();
    }

    public static void updatePriorityWeights(@Nullable Ao3FilterLayoutConfig config) {
        if (config == null) {
            resetPriorityWeights();
            return;
        }
        includePriorityWeights = buildPagePriorityWeights(config.getIncludePage());
        excludePriorityWeights = buildPagePriorityWeights(config.getExcludePage());
        PRIORITY_VERSION.incrementAndGet();
    }

    public static void resetPriorityWeights() {
        includePriorityWeights = buildDefaultPriorityWeights();
        excludePriorityWeights = buildDefaultPriorityWeights();
        PRIORITY_VERSION.incrementAndGet();
    }

    public static int getPriorityVersion() {
        return PRIORITY_VERSION.get();
    }

    private static int[] buildDefaultPriorityWeights() {
        Type[] types = Type.values();
        int[] weights = new int[types.length];
        for (int i = 0; i < types.length; i++) {
            weights[i] = i;
        }
        return weights;
    }

    private static int[] buildPagePriorityWeights(@NonNull Ao3FilterLayoutConfig.PageConfig pageConfig) {
        Type[] types = Type.values();
        int[] weights = new int[types.length];
        for (int i = 0; i < types.length; i++) {
            weights[i] = types.length + i;
        }
        List<Ao3FilterLayoutConfig.FieldConfig> fields = pageConfig.getFields();
        for (int idx = 0; idx < fields.size(); idx++) {
            Type mapped = Type.fromFieldId(fields.get(idx).getFieldId());
            if (mapped != null) {
                weights[mapped.ordinal()] = idx;
            }
        }
        return weights;
    }

    public int getDisplayPriorityWeight() {
        int[] weights = excluded ? excludePriorityWeights : includePriorityWeights;
        int ord = type.ordinal();
        return (ord >= 0 && ord < weights.length) ? weights[ord] : ord;
    }

    public static int compareDisplayPriority(@Nullable Ao3FilterCondition a, @Nullable Ao3FilterCondition b) {
        if (a == b) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        if (a.excluded != b.excluded) {
            return a.excluded ? 1 : -1;
        }
        return Integer.compare(a.getDisplayPriorityWeight(), b.getDisplayPriorityWeight());
    }

    @Override
    public int compareTo(@NonNull Ao3FilterCondition other) {
        return compareDisplayPriority(this, other);
    }

    @NonNull
    public Type getType() {
        return type;
    }

    @NonNull
    public UiText getDisplayText() {
        return displayText;
    }

    @NonNull
    public UiText getValueDisplayText() {
        return valueDisplayText;
    }

    @NonNull
    public UiText getTypeLabel() {
        return UiText.res(type.getLabelRes());
    }

    public boolean isExcluded() {
        return excluded;
    }

    @Nullable
    public String getTextValue() {
        return textValue;
    }

    @Nullable
    public Ao3FilterParams.CompletionFilter getCompletion() {
        return completion;
    }

    @Nullable
    public Ao3FilterParams.CrossoverFilter getCrossover() {
        return crossover;
    }

    @Nullable
    public Ao3FilterParams.SingleChapterFilter getSingleChapter() {
        return singleChapter;
    }

    @Nullable
    public Ao3FilterParams.LanguageFilterMode getLanguageMode() {
        return languageMode;
    }

    @Nullable
    public Ao3FilterParams.SortOrder getSortOrder() {
        return sortOrder;
    }

    @Nullable
    public Ao3FilterParams.SortDirection getSortDirection() {
        return sortDirection;
    }

    @Nullable
    public Ao3Rating getSingleRating() {
        return singleRating;
    }

    @Nullable
    public Set<Ao3Rating> getExcludedRatings() {
        return excludedRatings;
    }

    @Nullable
    public Set<Ao3Warning> getWarnings() {
        return warnings;
    }

    @Nullable
    public Set<String> getCategories() {
        return categories;
    }

    public boolean isMultiTagType() {
        return type.isMultiTag();
    }

    public boolean isSingletonDimension() {
        return !type.isMultiTag();
    }

    public boolean sameTarget(@Nullable Ao3FilterCondition other) {
        if (other == null || this.type != other.type || this.excluded != other.excluded) {
            return false;
        }
        if (isMultiTagType() && this.textValue != null && other.textValue != null) {
            return this.textValue.equalsIgnoreCase(other.textValue);
        }
        return true;
    }

    public boolean sameConditionValue(@Nullable Ao3FilterCondition other) {
        if (!sameTarget(other) || other == null) {
            return false;
        }
        if (isMultiTagType()) {
            return normalizeCaseInsensitive(this.textValue).equals(normalizeCaseInsensitive(other.textValue));
        }
        return Objects.equals(normalizeTrim(this.textValue), normalizeTrim(other.textValue))
                && this.completion == other.completion
                && this.crossover == other.crossover
                && this.singleChapter == other.singleChapter
                && this.languageMode == other.languageMode
                && this.sortOrder == other.sortOrder
                && this.sortDirection == other.sortDirection
                && this.singleRating == other.singleRating
                && Objects.equals(this.excludedRatings, other.excludedRatings)
                && Objects.equals(this.warnings, other.warnings)
                && Objects.equals(this.categories, other.categories);
    }

    /**
     * 生成用于在本地索引、去重和缓存键中标识条件语义身份的规范键。
     */
    @NonNull
    public String getCanonicalIdentityKey() {
        StringBuilder sb = new StringBuilder();
        sb.append(type.name()).append('|').append(excluded ? 'E' : 'I').append('|');
        if (isMultiTagType()) {
            sb.append(normalizeCaseInsensitive(textValue));
            return sb.toString();
        }
        switch (type) {
            case KEYWORD:
            case TITLE:
            case CREATOR:
            case DATE:
            case WORDS:
            case HITS:
            case KUDOS:
            case COMMENTS:
            case BOOKMARKS:
                sb.append(normalizeTrim(textValue));
                break;
            case COMPLETION:
                sb.append(completion != null ? completion.name() : "");
                break;
            case CROSSOVER:
                sb.append(crossover != null ? crossover.name() : "");
                break;
            case SINGLE_CHAPTER:
                sb.append(singleChapter != null ? singleChapter.name() : "");
                break;
            case LANGUAGE:
                sb.append(languageMode != null ? languageMode.name() : "").append(':').append(normalizeTrim(textValue));
                break;
            case RATING:
                if (excluded) {
                    sb.append(sortedEnumSetKey(excludedRatings));
                } else {
                    sb.append(singleRating != null ? singleRating.name() : "");
                }
                break;
            case WARNING:
                sb.append(sortedEnumSetKey(warnings));
                break;
            case CATEGORY:
                sb.append(sortedStringSetKey(categories));
                break;
            case SORT:
                sb.append(sortOrder != null ? sortOrder.name() : "");
                break;
            case SORT_DIRECTION:
                sb.append(sortDirection != null ? sortDirection.name() : "");
                break;
        }
        return sb.toString();
    }

    private static String normalizeTrim(@Nullable String s) {
        return s != null ? s.trim() : "";
    }

    private static String normalizeCaseInsensitive(@Nullable String s) {
        return s != null ? s.trim().toLowerCase(Locale.ROOT) : "";
    }

    private static <E extends Enum<E>> String sortedEnumSetKey(@Nullable Set<E> set) {
        if (set == null || set.isEmpty()) return "";
        List<String> names = new ArrayList<>(set.size());
        for (E item : set) {
            if (item != null) names.add(item.name());
        }
        Collections.sort(names);
        return String.join(",", names);
    }

    private static String sortedStringSetKey(@Nullable Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        List<String> items = new ArrayList<>(set.size());
        for (String item : set) {
            if (item != null) items.add(item.trim());
        }
        Collections.sort(items);
        return String.join(",", items);
    }

    /**
     * 将形如 "圈子: Fandom A" 的展示文案拆分为次要前缀色调 + 主色调内容，适配时间轴弹窗视觉层级。
     */
    @NonNull
    public CharSequence formatStyledText(@NonNull Context context,
                                         @ColorInt int keyColor,
                                         @ColorInt int valueColor) {
        String text = displayText.resolve(context);
        int colonIdx = text.indexOf(": ");
        if (colonIdx <= 0) {
            return text;
        }
        SpannableStringBuilder ssb = new SpannableStringBuilder(text);
        ssb.setSpan(new ForegroundColorSpan(keyColor), 0, colonIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (colonIdx + 1 < text.length()) {
            ssb.setSpan(new ForegroundColorSpan(valueColor), colonIdx + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ssb;
    }

    public static final class Builder {
        private final Type type;
        private final UiText displayText;
        private UiText valueDisplayText;
        private boolean excluded;
        @Nullable private String textValue;
        @Nullable private Ao3FilterParams.CompletionFilter completion;
        @Nullable private Ao3FilterParams.CrossoverFilter crossover;
        @Nullable private Ao3FilterParams.SingleChapterFilter singleChapter;
        @Nullable private Ao3FilterParams.LanguageFilterMode languageMode;
        @Nullable private Ao3FilterParams.SortOrder sortOrder;
        @Nullable private Ao3FilterParams.SortDirection sortDirection;
        @Nullable private Ao3Rating singleRating;
        @Nullable private Set<Ao3Rating> excludedRatings;
        @Nullable private Set<Ao3Warning> warnings;
        @Nullable private Set<String> categories;

        public Builder(@NonNull Type type, @NonNull UiText displayText) {
            this.type = type;
            this.displayText = displayText;
        }

        public Builder valueDisplayText(@NonNull UiText valueDisplayText) {
            this.valueDisplayText = valueDisplayText;
            return this;
        }

        public Builder excluded(boolean excluded) {
            this.excluded = excluded;
            return this;
        }

        public Builder textValue(@Nullable String textValue) {
            this.textValue = textValue;
            return this;
        }

        public Builder completion(@Nullable Ao3FilterParams.CompletionFilter completion) {
            this.completion = completion;
            return this;
        }

        public Builder crossover(@Nullable Ao3FilterParams.CrossoverFilter crossover) {
            this.crossover = crossover;
            return this;
        }

        public Builder singleChapter(@Nullable Ao3FilterParams.SingleChapterFilter singleChapter) {
            this.singleChapter = singleChapter;
            return this;
        }

        public Builder languageMode(@Nullable Ao3FilterParams.LanguageFilterMode languageMode) {
            this.languageMode = languageMode;
            return this;
        }

        public Builder sortOrder(@Nullable Ao3FilterParams.SortOrder sortOrder) {
            this.sortOrder = sortOrder;
            return this;
        }

        public Builder sortDirection(@Nullable Ao3FilterParams.SortDirection sortDirection) {
            this.sortDirection = sortDirection;
            return this;
        }

        public Builder singleRating(@Nullable Ao3Rating singleRating) {
            this.singleRating = singleRating;
            return this;
        }

        public Builder excludedRatings(@Nullable Set<Ao3Rating> excludedRatings) {
            this.excludedRatings = excludedRatings;
            return this;
        }

        public Builder warnings(@Nullable Set<Ao3Warning> warnings) {
            this.warnings = warnings;
            return this;
        }

        public Builder categories(@Nullable Set<String> categories) {
            this.categories = categories;
            return this;
        }

        @NonNull
        public Ao3FilterCondition build() {
            return new Ao3FilterCondition(this);
        }
    }
}
