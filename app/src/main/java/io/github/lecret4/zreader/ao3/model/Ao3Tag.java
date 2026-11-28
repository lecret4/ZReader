package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;

import java.io.Serializable;
import java.util.Objects;

/**
 * AO3 标签实体 (Ao3Tag)
 * 分为：配对关系 (RELATIONSHIP)、角色 (CHARACTER)、自由标签 (FREEFORM)
 */
public class Ao3Tag implements Serializable {

    public enum Type {
        WARNING,      // 官方警告标签 (如 Creator Chose Not To Use Archive Warnings)
        RELATIONSHIP, // 关系配对 (如 角色A/角色B)
        CHARACTER,    // 角色名
        FREEFORM      // 自由标签 (如 自由标签名)
    }

    private final String name;
    private final Type type;

    public Ao3Tag(@NonNull String name, @NonNull Type type) {
        this.name = name;
        this.type = type;
    }

    @NonNull
    public String getName() {
        return name;
    }

    @NonNull
    public Type getType() {
        return type;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3Tag ao3Tag = (Ao3Tag) o;
        return Objects.equals(name, ao3Tag.name) && type == ao3Tag.type;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, type);
    }
}
