package io.github.lecret4.zreader.shelf.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 书架置顶备注数据模型 (ShelfNote)
 * 职责：
 * 1. 原始保留所有文本字符（包括首尾空格、换行等控制字符，不做 trim 裁剪）；
 * 2. 存储整段基础样式（对齐、字号、加粗、颜色模式/自定义色）供全部文本继承；
 * 3. 存储局部区间覆盖（BoldRange / ColorRange / SizeRange / AlignRange），
 *    在调整全部文本样式时已有局部覆盖的片段保持独立不被覆盖。
 */
public class ShelfNote implements Serializable {

    public static final int ALIGN_LEFT = 0;
    public static final int ALIGN_CENTER = 1;
    public static final int ALIGN_RIGHT = 2;

    public static final int COLOR_PRIMARY = 0;
    public static final int COLOR_SECONDARY = 1;
    public static final int COLOR_CUSTOM = 2;

    public static final int DEFAULT_FONT_SIZE_SP = 13;
    public static final int MIN_FONT_SIZE_SP = 10;
    public static final int MAX_FONT_SIZE_SP = 28;
    public static final int DEFAULT_COLOR_MODE = COLOR_SECONDARY;

    public static final class BoldRange implements Serializable {
        public final int start;
        public final int end;
        public final boolean bold;

        public BoldRange(int start, int end, boolean bold) {
            this.start = start;
            this.end = end;
            this.bold = bold;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BoldRange)) return false;
            BoldRange that = (BoldRange) o;
            return start == that.start && end == that.end && bold == that.bold;
        }

        @Override
        public int hashCode() {
            return Objects.hash(start, end, bold);
        }
    }

    public static final class ColorRange implements Serializable {
        public final int start;
        public final int end;
        public final int colorMode;
        public final int color;

        public ColorRange(int start, int end, int colorMode, int color) {
            this.start = start;
            this.end = end;
            this.colorMode = normalizeColorMode(colorMode);
            this.color = (this.colorMode == COLOR_CUSTOM) ? color : 0;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ColorRange)) return false;
            ColorRange that = (ColorRange) o;
            return start == that.start
                    && end == that.end
                    && colorMode == that.colorMode
                    && color == that.color;
        }

        @Override
        public int hashCode() {
            return Objects.hash(start, end, colorMode, color);
        }
    }

    public static final class SizeRange implements Serializable {
        public final int start;
        public final int end;
        public final int sizeSp;

        public SizeRange(int start, int end, int sizeSp) {
            this.start = start;
            this.end = end;
            this.sizeSp = clampFontSizeSp(sizeSp);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SizeRange)) return false;
            SizeRange that = (SizeRange) o;
            return start == that.start && end == that.end && sizeSp == that.sizeSp;
        }

        @Override
        public int hashCode() {
            return Objects.hash(start, end, sizeSp);
        }
    }

    public static final class AlignRange implements Serializable {
        public final int start;
        public final int end;
        public final int alignment;

        public AlignRange(int start, int end, int alignment) {
            this.start = start;
            this.end = end;
            this.alignment = normalizeAlignment(alignment);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AlignRange)) return false;
            AlignRange that = (AlignRange) o;
            return start == that.start && end == that.end && alignment == that.alignment;
        }

        @Override
        public int hashCode() {
            return Objects.hash(start, end, alignment);
        }
    }

    @NonNull
    private final String text;
    private final int alignment;
    private final int fontSizeSp;
    private final boolean bold;
    private final int colorMode;
    private final int customColor;

    @NonNull
    private final List<BoldRange> boldRanges;
    @NonNull
    private final List<ColorRange> colorRanges;
    @NonNull
    private final List<SizeRange> sizeRanges;
    @NonNull
    private final List<AlignRange> alignRanges;

    public ShelfNote() {
        this("", ALIGN_LEFT, DEFAULT_FONT_SIZE_SP, false, DEFAULT_COLOR_MODE, 0,
                null, null, null, null);
    }

    public ShelfNote(@Nullable String text) {
        this(text, ALIGN_LEFT, DEFAULT_FONT_SIZE_SP, false, DEFAULT_COLOR_MODE, 0,
                null, null, null, null);
    }

    public ShelfNote(@Nullable String text,
                     int alignment,
                     int fontSizeSp,
                     boolean bold,
                     int colorMode,
                     int customColor,
                     @Nullable List<BoldRange> boldRanges,
                     @Nullable List<ColorRange> colorRanges,
                     @Nullable List<SizeRange> sizeRanges,
                     @Nullable List<AlignRange> alignRanges) {
        this.text = (text != null) ? text : "";
        this.alignment = normalizeAlignment(alignment);
        this.fontSizeSp = clampFontSizeSp(fontSizeSp);
        this.bold = bold;
        this.colorMode = normalizeColorMode(colorMode);
        this.customColor = (this.colorMode == COLOR_CUSTOM) ? customColor : 0;

        int len = this.text.length();
        this.boldRanges = Collections.unmodifiableList(normalizeBoldRanges(boldRanges, len));
        this.colorRanges = Collections.unmodifiableList(normalizeColorRanges(colorRanges, len));
        this.sizeRanges = Collections.unmodifiableList(normalizeSizeRanges(sizeRanges, len));
        this.alignRanges = Collections.unmodifiableList(normalizeAlignRanges(alignRanges, this.text, this.alignment));
    }

    public static int normalizeAlignment(int alignment) {
        if (alignment == ALIGN_CENTER || alignment == ALIGN_RIGHT) {
            return alignment;
        }
        return ALIGN_LEFT;
    }

    public static int normalizeColorMode(int colorMode) {
        if (colorMode == COLOR_PRIMARY || colorMode == COLOR_CUSTOM) {
            return colorMode;
        }
        return COLOR_SECONDARY;
    }

    public static int clampFontSizeSp(int sizeSp) {
        return Math.max(MIN_FONT_SIZE_SP, Math.min(MAX_FONT_SIZE_SP, sizeSp));
    }

    @NonNull
    public String getText() {
        return text;
    }

    public boolean isEmpty() {
        return text.isEmpty();
    }

    /**
     * 生成用于列表副标题展示的无样式单行纯文本预览：
     * 将连续换行、制表符等控制字符统一折叠为单个空格，并去除首尾空白。
     */
    @NonNull
    public String getSingleLinePlainText() {
        if (text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        boolean lastWasControl = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isISOControl(c) || c == '\u2028' || c == '\u2029') {
                if (!lastWasControl) {
                    sb.append(' ');
                    lastWasControl = true;
                }
            } else {
                sb.append(c);
                lastWasControl = false;
            }
        }
        String trimmed = sb.toString().trim();
        return trimmed.isEmpty() ? "" : trimmed;
    }

    public int getAlignment() {
        return alignment;
    }

    public int getFontSizeSp() {
        return fontSizeSp;
    }

    public boolean isBold() {
        return bold;
    }

    public int getColorMode() {
        return colorMode;
    }

    public int getCustomColor() {
        return customColor;
    }

    @NonNull
    public List<BoldRange> getBoldRanges() {
        return boldRanges;
    }

    @NonNull
    public List<ColorRange> getColorRanges() {
        return colorRanges;
    }

    @NonNull
    public List<SizeRange> getSizeRanges() {
        return sizeRanges;
    }

    @NonNull
    public List<AlignRange> getAlignRanges() {
        return alignRanges;
    }

    @NonNull
    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("text", text);
            if (alignment != ALIGN_LEFT) {
                json.put("alignment", alignment);
            }
            if (fontSizeSp != DEFAULT_FONT_SIZE_SP) {
                json.put("fontSizeSp", fontSizeSp);
            }
            if (bold) {
                json.put("boldBase", true);
            }
            if (colorMode != DEFAULT_COLOR_MODE) {
                json.put("colorMode", colorMode);
            }
            if (colorMode == COLOR_CUSTOM) {
                json.put("customColor", customColor);
            }
            if (!boldRanges.isEmpty()) {
                JSONArray arr = new JSONArray();
                for (BoldRange r : boldRanges) {
                    JSONObject item = new JSONObject();
                    item.put("s", r.start);
                    item.put("e", r.end);
                    item.put("b", r.bold);
                    arr.put(item);
                }
                json.put("bold", arr);
            }
            if (!colorRanges.isEmpty()) {
                JSONArray arr = new JSONArray();
                for (ColorRange r : colorRanges) {
                    JSONObject item = new JSONObject();
                    item.put("s", r.start);
                    item.put("e", r.end);
                    item.put("m", r.colorMode);
                    if (r.colorMode == COLOR_CUSTOM) {
                        item.put("c", r.color);
                    }
                    arr.put(item);
                }
                json.put("color", arr);
            }
            if (!sizeRanges.isEmpty()) {
                JSONArray arr = new JSONArray();
                for (SizeRange r : sizeRanges) {
                    JSONObject item = new JSONObject();
                    item.put("s", r.start);
                    item.put("e", r.end);
                    item.put("sz", r.sizeSp);
                    arr.put(item);
                }
                json.put("size", arr);
            }
            if (!alignRanges.isEmpty()) {
                JSONArray arr = new JSONArray();
                for (AlignRange r : alignRanges) {
                    JSONObject item = new JSONObject();
                    item.put("s", r.start);
                    item.put("e", r.end);
                    item.put("a", r.alignment);
                    arr.put(item);
                }
                json.put("align", arr);
            }
        } catch (JSONException ignored) {
        }
        return json;
    }

    @NonNull
    public static ShelfNote fromJson(@Nullable JSONObject json) {
        if (json == null) {
            return new ShelfNote();
        }
        String text = json.optString("text", "");
        int alignment = normalizeAlignment(json.optInt("alignment", ALIGN_LEFT));
        int fontSizeSp = clampFontSizeSp(json.optInt("fontSizeSp", DEFAULT_FONT_SIZE_SP));
        boolean boldBase = json.optBoolean("boldBase", false);
        int colorMode = normalizeColorMode(json.optInt("colorMode", DEFAULT_COLOR_MODE));
        int customColor = (colorMode == COLOR_CUSTOM) ? json.optInt("customColor", 0) : 0;

        List<BoldRange> boldList = new ArrayList<>();
        JSONArray boldArr = json.optJSONArray("bold");
        if (boldArr != null) {
            for (int i = 0; i < boldArr.length(); i++) {
                JSONObject item = boldArr.optJSONObject(i);
                if (item != null) {
                    boldList.add(new BoldRange(item.optInt("s", 0), item.optInt("e", 0), item.optBoolean("b", true)));
                }
            }
        }

        List<ColorRange> colorList = new ArrayList<>();
        JSONArray colorArr = json.optJSONArray("color");
        if (colorArr != null) {
            for (int i = 0; i < colorArr.length(); i++) {
                JSONObject item = colorArr.optJSONObject(i);
                if (item != null && item.has("m")) {
                    int mode = normalizeColorMode(item.optInt("m", DEFAULT_COLOR_MODE));
                    int c = (mode == COLOR_CUSTOM) ? item.optInt("c", 0) : 0;
                    colorList.add(new ColorRange(item.optInt("s", 0), item.optInt("e", 0), mode, c));
                }
            }
        }

        List<SizeRange> sizeList = new ArrayList<>();
        JSONArray sizeArr = json.optJSONArray("size");
        if (sizeArr != null) {
            for (int i = 0; i < sizeArr.length(); i++) {
                JSONObject item = sizeArr.optJSONObject(i);
                if (item != null && item.has("sz")) {
                    sizeList.add(new SizeRange(item.optInt("s", 0), item.optInt("e", 0), item.optInt("sz")));
                }
            }
        }

        List<AlignRange> alignList = new ArrayList<>();
        JSONArray alignArr = json.optJSONArray("align");
        if (alignArr != null) {
            for (int i = 0; i < alignArr.length(); i++) {
                JSONObject item = alignArr.optJSONObject(i);
                if (item != null && item.has("a")) {
                    alignList.add(new AlignRange(item.optInt("s", 0), item.optInt("e", 0), item.optInt("a")));
                }
            }
        }

        return new ShelfNote(
                text,
                alignment,
                fontSizeSp,
                boldBase,
                colorMode,
                customColor,
                boldList,
                colorList,
                sizeList,
                alignList
        );
    }

    @NonNull
    private static List<BoldRange> normalizeBoldRanges(@Nullable List<BoldRange> raw, int len) {
        if (raw == null || raw.isEmpty() || len <= 0) {
            return Collections.emptyList();
        }
        List<BoldRange> valid = new ArrayList<>();
        for (BoldRange r : raw) {
            if (r == null) continue;
            int s = Math.max(0, Math.min(len, r.start));
            int e = Math.max(0, Math.min(len, r.end));
            if (s < e) {
                valid.add(new BoldRange(s, e, r.bold));
            }
        }
        if (valid.isEmpty()) {
            return Collections.emptyList();
        }
        valid.sort(Comparator.comparingInt((BoldRange r) -> r.start).thenComparingInt(r -> r.end));
        List<BoldRange> merged = new ArrayList<>();
        for (BoldRange next : valid) {
            if (!merged.isEmpty()) {
                BoldRange prev = merged.get(merged.size() - 1);
                if (prev.bold == next.bold && next.start <= prev.end) {
                    merged.set(merged.size() - 1, new BoldRange(prev.start, Math.max(prev.end, next.end), prev.bold));
                    continue;
                }
            }
            merged.add(next);
        }
        return merged;
    }

    @NonNull
    private static List<ColorRange> normalizeColorRanges(@Nullable List<ColorRange> raw, int len) {
        if (raw == null || raw.isEmpty() || len <= 0) {
            return Collections.emptyList();
        }
        List<ColorRange> valid = new ArrayList<>();
        for (ColorRange r : raw) {
            if (r == null) continue;
            int s = Math.max(0, Math.min(len, r.start));
            int e = Math.max(0, Math.min(len, r.end));
            if (s < e) {
                valid.add(new ColorRange(s, e, r.colorMode, r.color));
            }
        }
        if (valid.isEmpty()) {
            return Collections.emptyList();
        }
        valid.sort(Comparator.comparingInt((ColorRange r) -> r.start).thenComparingInt(r -> r.end));
        List<ColorRange> merged = new ArrayList<>();
        for (ColorRange next : valid) {
            if (!merged.isEmpty()) {
                ColorRange prev = merged.get(merged.size() - 1);
                if (prev.colorMode == next.colorMode && prev.color == next.color && next.start <= prev.end) {
                    merged.set(merged.size() - 1, new ColorRange(prev.start, Math.max(prev.end, next.end), prev.colorMode, prev.color));
                    continue;
                }
            }
            merged.add(next);
        }
        return merged;
    }

    @NonNull
    private static List<SizeRange> normalizeSizeRanges(@Nullable List<SizeRange> raw, int len) {
        if (raw == null || raw.isEmpty() || len <= 0) {
            return Collections.emptyList();
        }
        List<SizeRange> valid = new ArrayList<>();
        for (SizeRange r : raw) {
            if (r == null) continue;
            int s = Math.max(0, Math.min(len, r.start));
            int e = Math.max(0, Math.min(len, r.end));
            if (s < e) {
                valid.add(new SizeRange(s, e, r.sizeSp));
            }
        }
        if (valid.isEmpty()) {
            return Collections.emptyList();
        }
        valid.sort(Comparator.comparingInt((SizeRange r) -> r.start).thenComparingInt(r -> r.end));
        List<SizeRange> merged = new ArrayList<>();
        for (SizeRange next : valid) {
            if (!merged.isEmpty()) {
                SizeRange prev = merged.get(merged.size() - 1);
                if (prev.sizeSp == next.sizeSp && next.start <= prev.end) {
                    merged.set(merged.size() - 1, new SizeRange(prev.start, Math.max(prev.end, next.end), prev.sizeSp));
                    continue;
                }
            }
            merged.add(next);
        }
        return merged;
    }

    @NonNull
    private static List<AlignRange> normalizeAlignRanges(@Nullable List<AlignRange> raw,
                                                         @NonNull String text,
                                                         int baseAlignment) {
        int len = text.length();
        if (raw == null || raw.isEmpty() || len <= 0) {
            return Collections.emptyList();
        }
        List<AlignRange> valid = new ArrayList<>();
        for (AlignRange r : raw) {
            if (r == null) continue;
            int s = Math.max(0, Math.min(len, r.start));
            int e = Math.max(0, Math.min(len, r.end));
            if (s >= e) continue;
            if (r.alignment == baseAlignment) continue;
            if ((s == 0 || text.charAt(s - 1) == '\n') && (e == len || text.charAt(e - 1) == '\n')) {
                valid.add(new AlignRange(s, e, r.alignment));
            }
        }
        if (valid.isEmpty()) {
            return Collections.emptyList();
        }
        valid.sort(Comparator.comparingInt((AlignRange r) -> r.start).thenComparingInt(r -> r.end));
        List<AlignRange> merged = new ArrayList<>();
        for (AlignRange next : valid) {
            if (!merged.isEmpty()) {
                AlignRange prev = merged.get(merged.size() - 1);
                if (prev.alignment == next.alignment && next.start == prev.end) {
                    merged.set(merged.size() - 1, new AlignRange(prev.start, next.end, prev.alignment));
                    continue;
                }
            }
            merged.add(next);
        }
        return merged;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ShelfNote)) return false;
        ShelfNote shelfNote = (ShelfNote) o;
        return alignment == shelfNote.alignment
                && fontSizeSp == shelfNote.fontSizeSp
                && bold == shelfNote.bold
                && colorMode == shelfNote.colorMode
                && customColor == shelfNote.customColor
                && Objects.equals(text, shelfNote.text)
                && Objects.equals(boldRanges, shelfNote.boldRanges)
                && Objects.equals(colorRanges, shelfNote.colorRanges)
                && Objects.equals(sizeRanges, shelfNote.sizeRanges)
                && Objects.equals(alignRanges, shelfNote.alignRanges);
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, alignment, fontSizeSp, bold, colorMode, customColor,
                boldRanges, colorRanges, sizeRanges, alignRanges);
    }
}
