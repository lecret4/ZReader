package io.github.lecret4.zreader.ao3.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * AO3 筛选器抽屉布局与快捷预设配置模型。
 * 包含页与排除页完全独立维护：
 * - 字段排序（常用区 / 不常用筛选条件组 / 已隐藏）
 * - 自由键入框显隐状态
 * - 自定义快捷预设选项列表
 */
public final class Ao3FilterLayoutConfig {

    private static final int SCHEMA_VERSION = 1;

    public enum Section {
        NORMAL("normal"),
        UNCOMMON("uncommon"),
        HIDDEN("hidden");

        private final String key;

        Section(@NonNull String key) {
            this.key = key;
        }

        @NonNull
        public String getKey() {
            return key;
        }

        @NonNull
        public static Section fromKey(@Nullable String raw) {
            if (raw != null) {
                for (Section s : values()) {
                    if (s.key.equalsIgnoreCase(raw.trim())) {
                        return s;
                    }
                }
            }
            return NORMAL;
        }
    }

    public static final class PresetOption {
        @NonNull private final String id;
        @NonNull private final String label;
        @NonNull private final List<String> values;

        public PresetOption(@NonNull String id, @Nullable String label, @NonNull List<String> values) {
            String safeId = id.trim();
            this.id = safeId.isEmpty() ? UUID.randomUUID().toString() : safeId;
            this.label = label != null ? label.trim() : "";
            List<String> cleaned = new ArrayList<>();
            for (String v : values) {
                if (v != null && !v.trim().isEmpty()) {
                    String trimmed = v.trim();
                    if (!cleaned.contains(trimmed)) {
                        cleaned.add(trimmed);
                    }
                }
            }
            this.values = Collections.unmodifiableList(cleaned);
        }

        @NonNull
        public static PresetOption createSingle(@Nullable String id, @Nullable String label, @NonNull String value) {
            List<String> list = new ArrayList<>(1);
            if (!value.trim().isEmpty()) {
                list.add(value.trim());
            }
            return new PresetOption(
                    id != null ? id : UUID.randomUUID().toString(),
                    label,
                    list
            );
        }

        @NonNull
        public static PresetOption createMulti(@Nullable String id, @Nullable String label, @NonNull List<String> values) {
            return new PresetOption(
                    id != null ? id : UUID.randomUUID().toString(),
                    label,
                    values
            );
        }

        @NonNull
        public String getId() {
            return id;
        }

        @NonNull
        public String getLabel() {
            return label;
        }

        @NonNull
        public List<String> getValues() {
            return values;
        }

        @NonNull
        public String getPrimaryValue() {
            return values.isEmpty() ? "" : values.get(0);
        }

        @NonNull
        public String resolveDisplayText(@NonNull Context context, @NonNull Ao3FilterFieldId fieldId) {
            if (!label.isEmpty()) {
                return label;
            }
            String primary = getPrimaryValue();
            switch (fieldId.getKind()) {
                case NUMERIC_RANGE:
                    return Ao3FilterRangeHelper.formatNumericRuleDisplay(primary);
                case DATE:
                    if (Ao3FilterRangeHelper.PRESET_DATE_LAST_7_DAYS.equalsIgnoreCase(primary)) {
                        return context.getString(R.string.ao3_filter_date_last_7_days);
                    }
                    if (Ao3FilterRangeHelper.PRESET_DATE_LAST_1_YEAR.equalsIgnoreCase(primary)) {
                        return context.getString(R.string.ao3_filter_date_last_1_year);
                    }
                    return Ao3FilterRangeHelper.formatCompactDateLabel(context, primary);
                case LANGUAGE:
                    if ("zh".equalsIgnoreCase(primary)) {
                        return context.getString(R.string.ao3_filter_lang_zh);
                    }
                    if ("en".equalsIgnoreCase(primary)) {
                        return "English (en)";
                    }
                    return primary;
                case TAG_LIST:
                    return String.join(", ", values);
                case TEXT:
                default:
                    return primary;
            }
        }

        @NonNull
        public PresetOption copy() {
            return new PresetOption(id, label, new ArrayList<>(values));
        }

        @NonNull
        public JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("label", label);
            JSONArray arr = new JSONArray();
            for (String v : values) {
                arr.put(v);
            }
            obj.put("values", arr);
            return obj;
        }

        @Nullable
        public static PresetOption fromJson(@Nullable JSONObject obj) {
            if (obj == null) {
                return null;
            }
            String id = obj.optString("id", UUID.randomUUID().toString());
            String label = obj.optString("label", "");
            JSONArray arr = obj.optJSONArray("values");
            List<String> values = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    String s = arr.optString(i, "");
                    if (!s.trim().isEmpty()) {
                        values.add(s.trim());
                    }
                }
            }
            if (values.isEmpty()) {
                return null;
            }
            return new PresetOption(id, label, values);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PresetOption that = (PresetOption) o;
            return Objects.equals(id, that.id)
                    && Objects.equals(label, that.label)
                    && Objects.equals(values, that.values);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, label, values);
        }
    }

    public static final class FieldConfig {
        @NonNull private final Ao3FilterFieldId fieldId;
        @NonNull private Section section;
        private boolean hideFreeInput;
        @NonNull private final List<PresetOption> presets;
        @NonNull private final Map<String, String> fixedOptionLabels;

        public FieldConfig(@NonNull Ao3FilterFieldId fieldId,
                           @NonNull Section section,
                           boolean hideFreeInput,
                           @Nullable List<PresetOption> presets) {
            this(fieldId, section, hideFreeInput, presets, null);
        }

        public FieldConfig(@NonNull Ao3FilterFieldId fieldId,
                           @NonNull Section section,
                           boolean hideFreeInput,
                           @Nullable List<PresetOption> presets,
                           @Nullable Map<String, String> fixedOptionLabels) {
            this.fieldId = fieldId;
            this.section = section;
            this.hideFreeInput = fieldId.isCustomizable() && hideFreeInput;
            this.presets = new ArrayList<>();
            if (fieldId.isCustomizable() && presets != null) {
                for (PresetOption opt : presets) {
                    if (opt != null && !opt.getValues().isEmpty()) {
                        this.presets.add(opt.copy());
                    }
                }
            }
            this.fixedOptionLabels = new LinkedHashMap<>();
            if (!fieldId.isCustomizable() && fixedOptionLabels != null) {
                for (Map.Entry<String, String> entry : fixedOptionLabels.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) {
                        continue;
                    }
                    String k = entry.getKey().trim();
                    String v = entry.getValue().trim();
                    if (!k.isEmpty() && !v.isEmpty()) {
                        this.fixedOptionLabels.put(k, v);
                    }
                }
            }
        }

        @NonNull
        public Ao3FilterFieldId getFieldId() {
            return fieldId;
        }

        @NonNull
        public Section getSection() {
            return section;
        }

        public void setSection(@NonNull Section section) {
            this.section = section;
        }

        public boolean isHideFreeInput() {
            return fieldId.isCustomizable() && hideFreeInput;
        }

        public void setHideFreeInput(boolean hideFreeInput) {
            this.hideFreeInput = fieldId.isCustomizable() && hideFreeInput;
        }

        @NonNull
        public List<PresetOption> getPresets() {
            return presets;
        }

        @NonNull
        public String getFixedOptionLabel(@NonNull String optionKey) {
            String v = fixedOptionLabels.get(optionKey.trim());
            return v != null ? v : "";
        }

        @NonNull
        public String resolveFixedOptionDisplayText(@NonNull String optionKey, @NonNull String defaultLabel) {
            String custom = getFixedOptionLabel(optionKey);
            return custom.isEmpty() ? defaultLabel : custom;
        }

        public void setFixedOptionLabel(@NonNull String optionKey, @Nullable String label) {
            if (fieldId.isCustomizable()) {
                return;
            }
            String key = optionKey.trim();
            if (key.isEmpty()) {
                return;
            }
            String trimmed = label != null ? label.trim() : "";
            if (trimmed.isEmpty()) {
                fixedOptionLabels.remove(key);
            } else {
                fixedOptionLabels.put(key, trimmed);
            }
        }

        @NonNull
        public Map<String, String> getFixedOptionLabels() {
            return Collections.unmodifiableMap(fixedOptionLabels);
        }

        public boolean hasVisibleContentInNormalMode() {
            if (section == Section.HIDDEN) {
                return false;
            }
            if (!fieldId.isCustomizable()) {
                return true;
            }
            return !hideFreeInput || !presets.isEmpty();
        }

        @NonNull
        public FieldConfig copy() {
            return new FieldConfig(fieldId, section, hideFreeInput, presets, fixedOptionLabels);
        }

        @NonNull
        public JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("fieldId", fieldId.getKey());
            obj.put("section", section.getKey());
            obj.put("hideFreeInput", isHideFreeInput());
            JSONArray arr = new JSONArray();
            for (PresetOption opt : presets) {
                arr.put(opt.toJson());
            }
            obj.put("presets", arr);
            if (!fixedOptionLabels.isEmpty()) {
                JSONObject labelObj = new JSONObject();
                for (Map.Entry<String, String> entry : fixedOptionLabels.entrySet()) {
                    labelObj.put(entry.getKey(), entry.getValue());
                }
                obj.put("fixedOptionLabels", labelObj);
            }
            return obj;
        }

        @Nullable
        public static FieldConfig fromJson(@Nullable JSONObject obj, boolean excludePage) {
            if (obj == null) {
                return null;
            }
            Ao3FilterFieldId id = Ao3FilterFieldId.fromKey(obj.optString("fieldId", ""));
            if (id == null || !id.isSupportedOnPage(excludePage)) {
                return null;
            }
            Section section = Section.fromKey(obj.optString("section", Section.NORMAL.getKey()));
            boolean hideFree = obj.optBoolean("hideFreeInput", false);
            List<PresetOption> presets = new ArrayList<>();
            JSONArray arr = obj.optJSONArray("presets");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    PresetOption opt = PresetOption.fromJson(arr.optJSONObject(i));
                    if (opt != null) {
                        presets.add(opt);
                    }
                }
            }
            Map<String, String> labels = new LinkedHashMap<>();
            JSONObject labelObj = obj.optJSONObject("fixedOptionLabels");
            if (labelObj != null) {
                Iterator<String> keys = labelObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = labelObj.optString(k, "").trim();
                    if (!k.trim().isEmpty() && !v.isEmpty()) {
                        labels.put(k.trim(), v);
                    }
                }
            }
            return new FieldConfig(id, section, hideFree, presets, labels);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FieldConfig that = (FieldConfig) o;
            return hideFreeInput == that.hideFreeInput
                    && fieldId == that.fieldId
                    && section == that.section
                    && Objects.equals(presets, that.presets)
                    && Objects.equals(fixedOptionLabels, that.fixedOptionLabels);
        }

        @Override
        public int hashCode() {
            return Objects.hash(fieldId, section, hideFreeInput, presets, fixedOptionLabels);
        }
    }

    public static final class PageConfig {
        private final boolean excludePage;
        @NonNull private final List<FieldConfig> fields;

        private PageConfig(boolean excludePage, @NonNull List<FieldConfig> rawFields) {
            this.excludePage = excludePage;
            this.fields = normalizeFields(excludePage, rawFields);
        }

        @NonNull
        public static PageConfig createDefault(boolean excludePage) {
            List<FieldConfig> defaults = new ArrayList<>();
            for (Ao3FilterFieldId id : Ao3FilterFieldId.defaultOrder(excludePage)) {
                defaults.add(createDefaultField(id));
            }
            return new PageConfig(excludePage, defaults);
        }

        @NonNull
        private static FieldConfig createDefaultField(@NonNull Ao3FilterFieldId id) {
            List<PresetOption> presets = new ArrayList<>();
            if (id == Ao3FilterFieldId.WORDS) {
                presets.add(PresetOption.createSingle("default_words_1000", "", Ao3FilterRangeHelper.PRESET_WORD_GT_1000));
                presets.add(PresetOption.createSingle("default_words_5000", "", Ao3FilterRangeHelper.PRESET_WORD_GT_5000));
                presets.add(PresetOption.createSingle("default_words_20000", "", Ao3FilterRangeHelper.PRESET_WORD_GT_20000));
            } else if (id == Ao3FilterFieldId.DATE) {
                presets.add(PresetOption.createSingle("default_date_7d", "", Ao3FilterRangeHelper.PRESET_DATE_LAST_7_DAYS));
                presets.add(PresetOption.createSingle("default_date_1y", "", Ao3FilterRangeHelper.PRESET_DATE_LAST_1_YEAR));
            } else if (id == Ao3FilterFieldId.LANGUAGE) {
                presets.add(PresetOption.createSingle("default_lang_zh", "", "zh"));
                presets.add(PresetOption.createSingle("default_lang_en", "", "en"));
            }
            return new FieldConfig(id, Section.NORMAL, false, presets);
        }

        @NonNull
        private static List<FieldConfig> normalizeFields(boolean excludePage, @NonNull List<FieldConfig> raw) {
            Map<Ao3FilterFieldId, FieldConfig> seen = new EnumMap<>(Ao3FilterFieldId.class);
            List<FieldConfig> normal = new ArrayList<>();
            List<FieldConfig> uncommon = new ArrayList<>();
            List<FieldConfig> hidden = new ArrayList<>();

            for (FieldConfig fc : raw) {
                if (fc == null) continue;
                Ao3FilterFieldId id = fc.getFieldId();
                if (!id.isSupportedOnPage(excludePage) || seen.containsKey(id)) {
                    continue;
                }
                FieldConfig copy = fc.copy();
                seen.put(id, copy);
                addToBucket(copy, normal, uncommon, hidden);
            }

            for (Ao3FilterFieldId id : Ao3FilterFieldId.defaultOrder(excludePage)) {
                if (!seen.containsKey(id)) {
                    FieldConfig fallback = createDefaultField(id);
                    seen.put(id, fallback);
                    normal.add(fallback);
                }
            }

            List<FieldConfig> merged = new ArrayList<>(normal.size() + uncommon.size() + hidden.size());
            merged.addAll(normal);
            merged.addAll(uncommon);
            merged.addAll(hidden);
            return merged;
        }

        private static void addToBucket(@NonNull FieldConfig fc,
                                        @NonNull List<FieldConfig> normal,
                                        @NonNull List<FieldConfig> uncommon,
                                        @NonNull List<FieldConfig> hidden) {
            switch (fc.getSection()) {
                case UNCOMMON:
                    uncommon.add(fc);
                    break;
                case HIDDEN:
                    hidden.add(fc);
                    break;
                case NORMAL:
                default:
                    normal.add(fc);
                    break;
            }
        }

        public boolean isExcludePage() {
            return excludePage;
        }

        @NonNull
        public List<FieldConfig> getFields() {
            return fields;
        }

        @NonNull
        public List<FieldConfig> getFieldsBySection(@NonNull Section section) {
            List<FieldConfig> result = new ArrayList<>();
            for (FieldConfig fc : fields) {
                if (fc.getSection() == section) {
                    result.add(fc);
                }
            }
            return result;
        }

        @NonNull
        public List<FieldConfig> getVisibleNormalModeFields(@NonNull Section section) {
            List<FieldConfig> result = new ArrayList<>();
            for (FieldConfig fc : fields) {
                if (fc.getSection() == section && fc.hasVisibleContentInNormalMode()) {
                    result.add(fc);
                }
            }
            return result;
        }

        @Nullable
        public FieldConfig getFieldConfig(@NonNull Ao3FilterFieldId fieldId) {
            for (FieldConfig fc : fields) {
                if (fc.getFieldId() == fieldId) {
                    return fc;
                }
            }
            return null;
        }

        public void moveFieldToSection(@NonNull Ao3FilterFieldId fieldId, @NonNull Section targetSection) {
            FieldConfig target = getFieldConfig(fieldId);
            if (target == null || target.getSection() == targetSection) {
                return;
            }
            target.setSection(targetSection);
            fields.remove(target);
            fields.add(target);
            List<FieldConfig> reordered = normalizeFields(excludePage, fields);
            fields.clear();
            fields.addAll(reordered);
        }

        public void commitSectionOrders(@NonNull List<Ao3FilterFieldId> normalOrder,
                                        @NonNull List<Ao3FilterFieldId> uncommonOrder,
                                        @NonNull List<Ao3FilterFieldId> hiddenOrder) {
            Map<Ao3FilterFieldId, FieldConfig> byId = new EnumMap<>(Ao3FilterFieldId.class);
            for (FieldConfig fc : fields) {
                byId.put(fc.getFieldId(), fc);
            }
            Set<Ao3FilterFieldId> used = EnumSet.noneOf(Ao3FilterFieldId.class);
            List<FieldConfig> next = new ArrayList<>(fields.size());

            appendOrder(normalOrder, Section.NORMAL, byId, used, next);
            appendOrder(uncommonOrder, Section.UNCOMMON, byId, used, next);
            appendOrder(hiddenOrder, Section.HIDDEN, byId, used, next);

            for (FieldConfig fc : fields) {
                if (!used.contains(fc.getFieldId())) {
                    next.add(fc);
                }
            }

            List<FieldConfig> normalized = normalizeFields(excludePage, next);
            fields.clear();
            fields.addAll(normalized);
        }

        private static void appendOrder(@NonNull List<Ao3FilterFieldId> order,
                                        @NonNull Section section,
                                        @NonNull Map<Ao3FilterFieldId, FieldConfig> byId,
                                        @NonNull Set<Ao3FilterFieldId> used,
                                        @NonNull List<FieldConfig> out) {
            for (Ao3FilterFieldId id : order) {
                FieldConfig fc = byId.get(id);
                if (fc != null && !used.contains(id)) {
                    fc.setSection(section);
                    used.add(id);
                    out.add(fc);
                }
            }
        }

        public boolean toggleHideFreeInput(@NonNull Ao3FilterFieldId fieldId) {
            FieldConfig fc = getFieldConfig(fieldId);
            if (fc == null || !fieldId.isCustomizable()) {
                return false;
            }
            fc.setHideFreeInput(!fc.isHideFreeInput());
            return true;
        }

        public void addPreset(@NonNull Ao3FilterFieldId fieldId, @NonNull PresetOption option) {
            FieldConfig fc = getFieldConfig(fieldId);
            if (fc == null || !fieldId.isCustomizable() || option.getValues().isEmpty()) {
                return;
            }
            fc.getPresets().add(option.copy());
        }

        public void updatePreset(@NonNull Ao3FilterFieldId fieldId, @NonNull PresetOption updated) {
            FieldConfig fc = getFieldConfig(fieldId);
            if (fc == null || !fieldId.isCustomizable() || updated.getValues().isEmpty()) {
                return;
            }
            List<PresetOption> presets = fc.getPresets();
            for (int i = 0; i < presets.size(); i++) {
                if (presets.get(i).getId().equals(updated.getId())) {
                    presets.set(i, updated.copy());
                    return;
                }
            }
        }

        public void removePreset(@NonNull Ao3FilterFieldId fieldId, @NonNull String presetId) {
            FieldConfig fc = getFieldConfig(fieldId);
            if (fc == null || !fieldId.isCustomizable()) {
                return;
            }
            List<PresetOption> presets = fc.getPresets();
            for (int i = 0; i < presets.size(); i++) {
                if (presets.get(i).getId().equals(presetId)) {
                    presets.remove(i);
                    return;
                }
            }
        }

        public void setFixedOptionLabel(@NonNull Ao3FilterFieldId fieldId,
                                        @NonNull String optionKey,
                                        @Nullable String label) {
            FieldConfig fc = getFieldConfig(fieldId);
            if (fc == null || fieldId.getKind() != Ao3FilterFieldId.FieldKind.FIXED_ENUM) {
                return;
            }
            fc.setFixedOptionLabel(optionKey, label);
        }

        @NonNull
        public PageConfig copy() {
            List<FieldConfig> copied = new ArrayList<>(fields.size());
            for (FieldConfig fc : fields) {
                copied.add(fc.copy());
            }
            return new PageConfig(excludePage, copied);
        }

        @NonNull
        public JSONArray toJsonArray() throws JSONException {
            JSONArray arr = new JSONArray();
            for (FieldConfig fc : fields) {
                arr.put(fc.toJson());
            }
            return arr;
        }

        @NonNull
        public static PageConfig fromJsonArray(@Nullable JSONArray arr, boolean excludePage) {
            if (arr == null) {
                return createDefault(excludePage);
            }
            List<FieldConfig> loaded = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                FieldConfig fc = FieldConfig.fromJson(arr.optJSONObject(i), excludePage);
                if (fc != null) {
                    loaded.add(fc);
                }
            }
            return new PageConfig(excludePage, loaded);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PageConfig that = (PageConfig) o;
            return excludePage == that.excludePage && Objects.equals(fields, that.fields);
        }

        @Override
        public int hashCode() {
            return Objects.hash(excludePage, fields);
        }
    }

    @NonNull private final PageConfig includePage;
    @NonNull private final PageConfig excludePage;

    public Ao3FilterLayoutConfig(@NonNull PageConfig includePage, @NonNull PageConfig excludePage) {
        this.includePage = includePage.copy();
        this.excludePage = excludePage.copy();
    }

    @NonNull
    public static Ao3FilterLayoutConfig createDefault() {
        return new Ao3FilterLayoutConfig(
                PageConfig.createDefault(false),
                PageConfig.createDefault(true)
        );
    }

    @NonNull
    public PageConfig getIncludePage() {
        return includePage;
    }

    @NonNull
    public PageConfig getExcludePage() {
        return excludePage;
    }

    @NonNull
    public PageConfig getPage(boolean exclude) {
        return exclude ? excludePage : includePage;
    }

    @NonNull
    public Ao3FilterLayoutConfig copy() {
        return new Ao3FilterLayoutConfig(includePage, excludePage);
    }

    @NonNull
    public String toJsonString() throws JSONException {
        JSONObject root = new JSONObject();
        root.put("version", SCHEMA_VERSION);
        root.put("includePage", includePage.toJsonArray());
        root.put("excludePage", excludePage.toJsonArray());
        return root.toString();
    }

    @NonNull
    public static Ao3FilterLayoutConfig fromJsonString(@Nullable String jsonText) {
        if (jsonText == null || jsonText.trim().isEmpty()) {
            return createDefault();
        }
        try {
            JSONObject root = new JSONObject(jsonText);
            PageConfig include = PageConfig.fromJsonArray(root.optJSONArray("includePage"), false);
            PageConfig exclude = PageConfig.fromJsonArray(root.optJSONArray("excludePage"), true);
            return new Ao3FilterLayoutConfig(include, exclude);
        } catch (Throwable ignored) {
            return createDefault();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3FilterLayoutConfig that = (Ao3FilterLayoutConfig) o;
        return Objects.equals(includePage, that.includePage)
                && Objects.equals(excludePage, that.excludePage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(includePage, excludePage);
    }
}
