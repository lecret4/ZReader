package io.github.lecret4.zreader.settings.model;

import io.github.lecret4.zreader.settings.definition.SettingKey;

import java.io.Serializable;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * 层级设置键值对容器 (LevelSettings)
 * 纯粹的设置属性包，用于存储某一特定层级（全局 / 某一书架 / 某一单本）的个性化设置项。
 * 内部仅维护 EnumMap<SettingKey, Object>，彻底无任何业务特化字段或 if-else 分支。
 *
 * 【架构红线约束 WARNING】：
 * 绝不允许任何 setting 包外的使用者在需要 get/set 设置项的值时使用 SettingManager 以外的对象，尤其是 LevelSettings。
 * SettingManager 统一集中管理所有的 LevelSettings，绝不将 LevelSettings 暴露给外界。
 * setting 包外业务模块严禁感知或持有 LevelSettings 引用，必须统一且唯一地通过 SettingManager 提供的对外通用接口进行设置读取与修改！
 */
public class LevelSettings implements Serializable {

    private final Map<SettingKey, Object> values = new EnumMap<>(SettingKey.class);

    public LevelSettings() {
    }

    public LevelSettings(LevelSettings other) {
        if (other != null) {
            this.values.putAll(other.values);
        }
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    public boolean has(SettingKey key) {
        return key != null && values.containsKey(key);
    }

    public boolean hasAnyOverride() {
        return !isEmpty();
    }

    public boolean isCustomized(SettingKey key) {
        return has(key);
    }

    public boolean isCustomized(String key) {
        SettingKey k = SettingKey.fromKey(key);
        return k != null && isCustomized(k);
    }

    public void clearOverride(SettingKey key) {
        remove(key);
    }

    public void clearOverride(String key) {
        SettingKey k = SettingKey.fromKey(key);
        if (k != null) {
            clearOverride(k);
        }
    }

    public void clearAllOverrides() {
        clear();
    }

    public void clearAll() {
        clear();
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey key) {
        return key != null ? (T) values.get(key) : null;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey key, Class<T> clazz) {
        return get(key, clazz, null);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey key, Class<T> clazz, T fallback) {
        Object val = get(key);
        if (val == null) {
            if (fallback != null) {
                val = fallback;
            } else {
                io.github.lecret4.zreader.settings.definition.SettingDefinition<?> def = io.github.lecret4.zreader.settings.definition.SettingDefinitions.getByKey(key);
                if (def != null) {
                    val = def.getDefaultValue();
                }
            }
        }
        if (val == null) return null;
        if (clazz != null) {
            if (clazz.isInstance(val)) {
                return (T) val;
            }
            if (java.util.Set.class.isAssignableFrom(clazz) && val instanceof java.util.Collection) {
                return (T) new java.util.HashSet<>((java.util.Collection<?>) val);
            }
            if (java.util.List.class.isAssignableFrom(clazz) && val instanceof java.util.Collection) {
                return (T) new java.util.ArrayList<>((java.util.Collection<?>) val);
            }
            if (Number.class.isAssignableFrom(clazz)) {
                if (val instanceof Number) {
                    Number num = (Number) val;
                    if (clazz == Float.class) return (T) Float.valueOf(num.floatValue());
                    if (clazz == Integer.class) return (T) Integer.valueOf(num.intValue());
                    if (clazz == Double.class) return (T) Double.valueOf(num.doubleValue());
                    if (clazz == Long.class) return (T) Long.valueOf(num.longValue());
                } else if (val instanceof String) {
                    try {
                        if (clazz == Integer.class) return (T) Integer.valueOf((String) val);
                        if (clazz == Float.class) return (T) Float.valueOf((String) val);
                        if (clazz == Double.class) return (T) Double.valueOf((String) val);
                        if (clazz == Long.class) return (T) Long.valueOf((String) val);
                    } catch (NumberFormatException ignored) {
                        return fallback;
                    }
                }
            }
            if (clazz == io.github.lecret4.zreader.theme.ThemeType.class && val instanceof io.github.lecret4.zreader.settings.model.ThemeSetting) {
                return (T) ((io.github.lecret4.zreader.settings.model.ThemeSetting) val).getThemeType();
            }
        }
        return (T) val;
    }

    public Object getSettingValue(SettingKey key) {
        return get(key);
    }

    public Object getSettingValue(String keyStr) {
        return get(SettingKey.fromKey(keyStr));
    }

    public void setSettingValue(SettingKey key, Object value) {
        set(key, value);
    }

    public void setSettingValue(String keyStr, Object value) {
        SettingKey key = SettingKey.fromKey(keyStr);
        if (key != null) {
            set(key, value);
        }
    }

    public <T> void set(SettingKey key, T value) {
        if (key == null) return;
        if (value == null) {
            values.remove(key);
        } else {
            values.put(key, value);
        }
    }

    public void remove(SettingKey key) {
        if (key != null) {
            values.remove(key);
        }
    }

    public void clear() {
        values.clear();
    }

    public Map<SettingKey, Object> getAll() {
        return Collections.unmodifiableMap(values);
    }

    public Map<SettingKey, Object> getOverrides() {
        return getAll();
    }

    public void putAll(Map<SettingKey, Object> map) {
        if (map != null) {
            values.putAll(map);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        LevelSettings that = (LevelSettings) o;
        return Objects.equals(values, that.values);
    }

    @Override
    public int hashCode() {
        return Objects.hash(values);
    }
}
