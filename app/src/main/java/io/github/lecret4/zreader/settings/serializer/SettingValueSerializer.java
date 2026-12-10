package io.github.lecret4.zreader.settings.serializer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.settings.model.ThemeSetting;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 设置项通用序列化转换器 (SettingValueSerializer)
 *
 * 职责：
 * 基于 SettingDefinition.getValueType() 在强类型设置值与基础存储 Map 键值之间互相转换，
 * 不直接触碰 SharedPreferences，统一交由 storage 层落盘。
 */
public final class SettingValueSerializer {

    private SettingValueSerializer() {
    }

    @Nullable
    public static Object toStorageValue(@Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean
                || value instanceof Integer
                || value instanceof Float
                || value instanceof Long
                || value instanceof String) {
            return value;
        }
        if (value.getClass().isEnum()) {
            return ((Enum<?>) value).name();
        }
        if (value instanceof ThemeSetting) {
            return ((ThemeSetting) value).toJson();
        }
        if (value instanceof AiConfig) {
            return ((AiConfig) value).toJson();
        }
        if (value instanceof Collection<?>) {
            JSONArray arr = new JSONArray();
            for (Object item : (Collection<?>) value) {
                if (item != null) {
                    arr.put(item.toString());
                }
            }
            return arr.toString();
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    public static Object readFromEntries(@Nullable Map<String, Object> entries,
                                         @Nullable String prefKey,
                                         @Nullable SettingDefinition<?> def) {
        if (entries == null || prefKey == null || def == null || !entries.containsKey(prefKey)) {
            return null;
        }
        Class<?> type = def.getValueType();
        if (type == null || type == Void.class) {
            return null;
        }
        Object raw = entries.get(prefKey);
        if (raw == null) {
            return null;
        }

        try {
            if (type == Boolean.class) {
                if (raw instanceof Boolean) return raw;
                return Boolean.parseBoolean(String.valueOf(raw));
            } else if (type == Integer.class) {
                if (raw instanceof Number) return ((Number) raw).intValue();
                return Integer.parseInt(String.valueOf(raw));
            } else if (type == Float.class) {
                if (raw instanceof Number) return ((Number) raw).floatValue();
                return Float.parseFloat(String.valueOf(raw));
            } else if (type == Long.class) {
                if (raw instanceof Number) return ((Number) raw).longValue();
                return Long.parseLong(String.valueOf(raw));
            } else if (type == String.class) {
                return String.valueOf(raw);
            } else if (type.isEnum()) {
                String name = String.valueOf(raw).trim();
                if (!name.isEmpty()) {
                    return Enum.valueOf((Class<Enum>) type, name);
                }
            } else if (type == ThemeSetting.class) {
                String json = String.valueOf(raw);
                boolean defaultApp = prefKey.contains("app") || prefKey.contains("home") || prefKey.contains("browse");
                return ThemeSetting.fromJson(json, defaultApp);
            } else if (type == AiConfig.class) {
                return AiConfig.fromJson(String.valueOf(raw));
            } else if (Set.class.isAssignableFrom(type)) {
                return parseStringCollection(String.valueOf(raw), new HashSet<>());
            } else if (List.class.isAssignableFrom(type) || Collection.class.isAssignableFrom(type)) {
                return parseStringCollection(String.valueOf(raw), new ArrayList<>());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @NonNull
    private static <T extends Collection<String>> T parseStringCollection(@Nullable String json, @NonNull T target) throws Exception {
        if (json != null && !json.trim().isEmpty()) {
            if (json.startsWith("[")) {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    target.add(arr.getString(i));
                }
            } else {
                for (String part : json.split(",")) {
                    if (!part.trim().isEmpty()) {
                        target.add(part.trim());
                    }
                }
            }
        }
        return target;
    }
}
