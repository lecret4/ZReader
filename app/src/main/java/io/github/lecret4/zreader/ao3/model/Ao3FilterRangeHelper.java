package io.github.lecret4.zreader.ao3.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 区间类筛选条件（字数、点击量、点赞、评论、收藏及更新日期）的统一解析、归一化与展示工具。
 * 核心契约：等价于“0 ~ 不限”的输入统一归一化为空串 ""，不视作有效筛选条件。
 */
public final class Ao3FilterRangeHelper {

    public static final String PRESET_WORD_GT_1000 = ">1000";
    public static final String PRESET_WORD_GT_5000 = ">5000";
    public static final String PRESET_WORD_GT_20000 = ">20000";

    public static final String PRESET_DATE_LAST_7_DAYS = "< 7 days ago";
    public static final String PRESET_DATE_LAST_1_YEAR = "< 1 year ago";

    private static final Pattern NUMERIC_RANGE_PATTERN = Pattern.compile("^(\\d+)\\s*-\\s*(\\d+)$");
    private static final Pattern NUMERIC_OPEN_MAX_PATTERN = Pattern.compile("^(\\d+)\\s*-\\s*$");
    private static final Pattern NUMERIC_GT_PATTERN = Pattern.compile("^>\\s*(\\d+)$");
    private static final Pattern NUMERIC_LT_PATTERN = Pattern.compile("^<\\s*(\\d+)$");
    private static final Pattern NUMERIC_EXACT_PATTERN = Pattern.compile("^(\\d+)$");

    private static final Pattern DATE_RANGE_PATTERN = Pattern.compile(
            "^(\\d+)\\s*-\\s*(\\d+)\\s+(hour|hours|day|days|week|weeks|month|months|year|years)\\s+ago$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_CMP_PATTERN = Pattern.compile(
            "^([<>])\\s*(\\d+)\\s+(hour|hours|day|days|week|weeks|month|months|year|years)\\s+ago$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_EXACT_PATTERN = Pattern.compile(
            "^(\\d+)\\s+(hour|hours|day|days|week|weeks|month|months|year|years)\\s+ago$",
            Pattern.CASE_INSENSITIVE);

    private Ao3FilterRangeHelper() {
    }

    public enum DatePreset {
        NONE,
        LAST_7_DAYS,
        LAST_1_YEAR,
        CUSTOM
    }

    public enum DateUnit {
        DAYS("day", "days", R.string.ao3_filter_date_unit_days, R.string.ao3_filter_date_unit_day_singular, R.string.ao3_filter_date_unit_days_plural),
        WEEKS("week", "weeks", R.string.ao3_filter_date_unit_weeks, R.string.ao3_filter_date_unit_week_singular, R.string.ao3_filter_date_unit_weeks_plural),
        MONTHS("month", "months", R.string.ao3_filter_date_unit_months, R.string.ao3_filter_date_unit_month_singular, R.string.ao3_filter_date_unit_months_plural),
        YEARS("year", "years", R.string.ao3_filter_date_unit_years, R.string.ao3_filter_date_unit_year_singular, R.string.ao3_filter_date_unit_years_plural);

        private final String singular;
        private final String plural;
        @StringRes private final int buttonLabelRes;
        @StringRes private final int previewSingularRes;
        @StringRes private final int previewPluralRes;

        DateUnit(@NonNull String singular,
                 @NonNull String plural,
                 @StringRes int buttonLabelRes,
                 @StringRes int previewSingularRes,
                 @StringRes int previewPluralRes) {
            this.singular = singular;
            this.plural = plural;
            this.buttonLabelRes = buttonLabelRes;
            this.previewSingularRes = previewSingularRes;
            this.previewPluralRes = previewPluralRes;
        }

        @NonNull
        public String getToken(long value) {
            return value == 1L ? singular : plural;
        }

        @NonNull
        public String getPlural() {
            return plural;
        }

        @StringRes
        public int getButtonLabelRes() {
            return buttonLabelRes;
        }

        @StringRes
        public int getPreviewUnitRes(long value) {
            return value == 1L ? previewSingularRes : previewPluralRes;
        }

        @NonNull
        public static DateUnit fromToken(@Nullable String rawToken) {
            if (rawToken == null) return DAYS;
            String lower = rawToken.trim().toLowerCase(Locale.ROOT);
            if (lower.startsWith("week")) return WEEKS;
            if (lower.startsWith("month")) return MONTHS;
            if (lower.startsWith("year")) return YEARS;
            return DAYS;
        }
    }

    public static final class NumericRange {
        public final long min;
        @Nullable public final Long max;

        public NumericRange(long min, @Nullable Long max) {
            long safeMin = Math.max(0L, min);
            if (max != null && safeMin > max) {
                this.min = Math.max(0L, max);
                this.max = safeMin;
            } else {
                this.min = safeMin;
                this.max = (max != null) ? Math.max(0L, max) : null;
            }
        }

        public boolean isUnlimited() {
            return min == 0L && max == null;
        }
    }

    public static final class DateRange {
        public final long min;
        @Nullable public final Long max;
        @NonNull public final DateUnit unit;

        public DateRange(long min, @Nullable Long max, @NonNull DateUnit unit) {
            long safeMin = Math.max(0L, min);
            if (max != null && safeMin > max) {
                this.min = Math.max(0L, max);
                this.max = safeMin;
            } else {
                this.min = safeMin;
                this.max = (max != null) ? Math.max(0L, max) : null;
            }
            this.unit = unit;
        }
    }

    /**
     * 将数值区间编译为 AO3 搜索规则串；"0 ~ 不限" 返回空串 ""。
     */
    @NonNull
    public static String compileNumericRule(long min, @Nullable Long max) {
        NumericRange range = new NumericRange(min, max);
        if (range.isUnlimited()) {
            return "";
        }
        if (range.max == null) {
            return ">" + range.min;
        }
        if (range.min == range.max) {
            return String.valueOf(range.min);
        }
        return range.min + "-" + range.max;
    }

    /**
     * 解析数值规则串为前端可编辑的 (min, max) 区间；空串或无效串回退为 (0, null)。
     */
    @NonNull
    public static NumericRange parseNumericRule(@Nullable String rule) {
        if (rule == null) {
            return new NumericRange(0L, null);
        }
        String cleaned = rule.trim().replace(",", "");
        if (cleaned.isEmpty()) {
            return new NumericRange(0L, null);
        }
        Matcher rangeMatcher = NUMERIC_RANGE_PATTERN.matcher(cleaned);
        if (rangeMatcher.matches()) {
            long a = safeParseNonNegativeLong(rangeMatcher.group(1), 0L);
            long b = safeParseNonNegativeLong(rangeMatcher.group(2), a);
            return new NumericRange(a, b);
        }
        Matcher gtMatcher = NUMERIC_GT_PATTERN.matcher(cleaned);
        if (gtMatcher.matches()) {
            long val = safeParseNonNegativeLong(gtMatcher.group(1), 0L);
            return new NumericRange(val, null);
        }
        Matcher openMaxMatcher = NUMERIC_OPEN_MAX_PATTERN.matcher(cleaned);
        if (openMaxMatcher.matches()) {
            long val = safeParseNonNegativeLong(openMaxMatcher.group(1), 0L);
            return new NumericRange(val, null);
        }
        Matcher ltMatcher = NUMERIC_LT_PATTERN.matcher(cleaned);
        if (ltMatcher.matches()) {
            long val = safeParseNonNegativeLong(ltMatcher.group(1), 0L);
            long inclusiveMax = val > 0L ? val - 1L : 0L;
            return new NumericRange(0L, inclusiveMax);
        }
        Matcher exactMatcher = NUMERIC_EXACT_PATTERN.matcher(cleaned);
        if (exactMatcher.matches()) {
            long val = safeParseNonNegativeLong(exactMatcher.group(1), 0L);
            return new NumericRange(val, val);
        }
        return new NumericRange(0L, null);
    }

    /**
     * 归一化数值规则串（如将 ">0" 归一化为空串 ""，去除逗号与多余空格，修正倒挂区间）。
     */
    @NonNull
    public static String normalizeNumericRule(@Nullable String rule) {
        if (rule == null) return "";
        String cleaned = rule.trim().replace(",", "");
        if (cleaned.isEmpty()) return "";
        if (NUMERIC_RANGE_PATTERN.matcher(cleaned).matches()
                || NUMERIC_OPEN_MAX_PATTERN.matcher(cleaned).matches()
                || NUMERIC_GT_PATTERN.matcher(cleaned).matches()
                || NUMERIC_EXACT_PATTERN.matcher(cleaned).matches()) {
            NumericRange parsed = parseNumericRule(cleaned);
            return compileNumericRule(parsed.min, parsed.max);
        }
        Matcher ltMatcher = NUMERIC_LT_PATTERN.matcher(cleaned);
        if (ltMatcher.matches()) {
            long val = safeParseNonNegativeLong(ltMatcher.group(1), 0L);
            return "<" + val;
        }
        return cleaned;
    }

    /**
     * 格式化数值规则用于胶囊展示（如 ">1000" -> "> 1,000"，"1000-20000" -> "1,000 - 20,000"）。
     */
    @NonNull
    public static String formatNumericRuleDisplay(@Nullable String rule) {
        String normalized = normalizeNumericRule(rule);
        if (normalized.isEmpty()) return "";
        Matcher rangeMatcher = NUMERIC_RANGE_PATTERN.matcher(normalized);
        if (rangeMatcher.matches()) {
            long a = safeParseNonNegativeLong(rangeMatcher.group(1), 0L);
            long b = safeParseNonNegativeLong(rangeMatcher.group(2), a);
            return formatGroupedNumber(a) + " - " + formatGroupedNumber(b);
        }
        Matcher gtMatcher = NUMERIC_GT_PATTERN.matcher(normalized);
        if (gtMatcher.matches()) {
            long val = safeParseNonNegativeLong(gtMatcher.group(1), 0L);
            return "> " + formatGroupedNumber(val);
        }
        Matcher ltMatcher = NUMERIC_LT_PATTERN.matcher(normalized);
        if (ltMatcher.matches()) {
            long val = safeParseNonNegativeLong(ltMatcher.group(1), 0L);
            return "< " + formatGroupedNumber(val);
        }
        Matcher exactMatcher = NUMERIC_EXACT_PATTERN.matcher(normalized);
        if (exactMatcher.matches()) {
            long val = safeParseNonNegativeLong(exactMatcher.group(1), 0L);
            return formatGroupedNumber(val);
        }
        return normalized;
    }

    /**
     * 将日期距今区间与单位编译为 AO3 work_search[revised_at] 规则串；"0 ~ 不限" 返回 ""。
     */
    @NonNull
    public static String compileDateRule(long min, @Nullable Long max, @NonNull DateUnit unit) {
        DateRange range = new DateRange(min, max, unit);
        if (range.max == null) {
            if (range.min == 0L) {
                return "";
            }
            return "> " + range.min + " " + unit.getToken(range.min) + " ago";
        }
        if (range.min == 0L) {
            if (range.max == 0L) {
                return "0 " + unit.getPlural() + " ago";
            }
            return "< " + range.max + " " + unit.getToken(range.max) + " ago";
        }
        if (range.min == range.max) {
            return range.min + " " + unit.getToken(range.min) + " ago";
        }
        return range.min + "-" + range.max + " " + unit.getPlural() + " ago";
    }

    /**
     * 归一化日期规则串（忽略首尾及多余空白，等价 "0 ~ 不限" 归一化为空串 ""）。
     */
    @NonNull
    public static String normalizeDateRule(@Nullable String rule) {
        if (rule == null) return "";
        String trimmed = rule.trim().replaceAll("\\s+", " ");
        if (trimmed.isEmpty()) return "";
        if (DATE_RANGE_PATTERN.matcher(trimmed).matches()
                || DATE_CMP_PATTERN.matcher(trimmed).matches()
                || DATE_EXACT_PATTERN.matcher(trimmed).matches()) {
            DateRange parsed = parseDateRule(trimmed);
            return compileDateRule(parsed.min, parsed.max, parsed.unit);
        }
        return trimmed;
    }

    /**
     * 解析日期规则串为结构化区间（非标准相对时间规则时回退为 (0, null, DAYS)）。
     */
    @NonNull
    public static DateRange parseDateRule(@Nullable String rule) {
        if (rule == null || rule.trim().isEmpty()) {
            return new DateRange(0L, null, DateUnit.DAYS);
        }
        String trimmed = rule.trim().replaceAll("\\s+", " ");
        Matcher rangeMatcher = DATE_RANGE_PATTERN.matcher(trimmed);
        if (rangeMatcher.matches()) {
            long a = safeParseNonNegativeLong(rangeMatcher.group(1), 0L);
            long b = safeParseNonNegativeLong(rangeMatcher.group(2), a);
            DateUnit u = DateUnit.fromToken(rangeMatcher.group(3));
            return new DateRange(a, b, u);
        }
        Matcher cmpMatcher = DATE_CMP_PATTERN.matcher(trimmed);
        if (cmpMatcher.matches()) {
            String op = cmpMatcher.group(1);
            long val = safeParseNonNegativeLong(cmpMatcher.group(2), 0L);
            DateUnit u = DateUnit.fromToken(cmpMatcher.group(3));
            if ("<".equals(op)) {
                return new DateRange(0L, val, u);
            }
            return new DateRange(val, null, u);
        }
        Matcher exactMatcher = DATE_EXACT_PATTERN.matcher(trimmed);
        if (exactMatcher.matches()) {
            long val = safeParseNonNegativeLong(exactMatcher.group(1), 0L);
            DateUnit u = DateUnit.fromToken(exactMatcher.group(2));
            return new DateRange(val, val, u);
        }
        return new DateRange(0L, null, DateUnit.DAYS);
    }

    /**
     * 判断当前保存的日期规则对应哪个预设档位。
     */
    @NonNull
    public static DatePreset resolveDatePreset(@Nullable String rule) {
        String normalized = normalizeDateRule(rule);
        if (normalized.isEmpty()) {
            return DatePreset.NONE;
        }
        if (PRESET_DATE_LAST_7_DAYS.equalsIgnoreCase(normalized)) {
            return DatePreset.LAST_7_DAYS;
        }
        if (PRESET_DATE_LAST_1_YEAR.equalsIgnoreCase(normalized)) {
            return DatePreset.LAST_1_YEAR;
        }
        return DatePreset.CUSTOM;
    }

    /**
     * 生成自然语言日期预览文案，帮助用户直观理解当前设置的时间范围。
     */
    @NonNull
    public static String buildDatePreviewText(@NonNull Context context,
                                              long min,
                                              @Nullable Long max,
                                              @NonNull DateUnit unit) {
        DateRange range = new DateRange(min, max, unit);
        if (range.max == null) {
            if (range.min == 0L) {
                return context.getString(R.string.ao3_filter_date_preview_unlimited);
            }
            return context.getString(R.string.ao3_filter_date_preview_older,
                    range.min, context.getString(unit.getPreviewUnitRes(range.min)));
        }
        if (range.min == 0L) {
            if (range.max == 0L) {
                return context.getString(R.string.ao3_filter_date_preview_today);
            }
            return context.getString(R.string.ao3_filter_date_preview_within,
                    range.max, context.getString(unit.getPreviewUnitRes(range.max)));
        }
        if (range.min == range.max) {
            return context.getString(R.string.ao3_filter_date_preview_exact,
                    range.min, context.getString(unit.getPreviewUnitRes(range.min)));
        }
        return context.getString(R.string.ao3_filter_date_preview_between,
                range.min, range.max, context.getString(unit.getPreviewUnitRes(range.max)));
    }

    /**
     * 生成用于快捷预设按钮的紧凑日期标签（例如 "< 30 天"、"7 - 30 天"、"> 14 天"）。
     */
    @NonNull
    public static String formatCompactDateLabel(@NonNull Context context, @Nullable String rule) {
        String normalized = normalizeDateRule(rule);
        if (normalized.isEmpty()) {
            return "";
        }
        DateRange range = parseDateRule(normalized);
        String unitLabel = context.getString(range.unit.getButtonLabelRes());
        if (range.max == null) {
            return "> " + formatGroupedNumber(range.min) + " " + unitLabel;
        }
        if (range.min == 0L) {
            if (range.max == 0L) {
                return context.getString(R.string.ao3_filter_date_compact_today);
            }
            return "< " + formatGroupedNumber(range.max) + " " + unitLabel;
        }
        if (range.min == range.max) {
            return context.getString(R.string.ao3_filter_date_compact_exact,
                    formatGroupedNumber(range.min),
                    context.getString(range.unit.getPreviewUnitRes(range.min)));
        }
        return formatGroupedNumber(range.min) + " - " + formatGroupedNumber(range.max) + " " + unitLabel;
    }

    @NonNull
    private static String formatGroupedNumber(long value) {
        return NumberFormat.getNumberInstance(Locale.US).format(value);
    }

    private static long safeParseNonNegativeLong(@Nullable String raw, long fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Math.max(0L, Long.parseLong(raw.trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
