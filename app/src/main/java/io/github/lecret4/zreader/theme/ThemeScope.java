package io.github.lecret4.zreader.theme;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * 主题作用域 (ThemeScope)
 * 定义调色盘适用的业务范围：
 * 1. APP: 全局应用界面（书架主页、一/二/三级设置页面、弹窗等）
 * 2. READER_GLOBAL: 全局默认阅读配色
 * 3. READER_SHELF: 针对特定书架分类的阅读配色
 * 4. READER_BOOK: 针对特定单本小说的阅读配色
 */
public final class ThemeScope {

    public enum Type {
        APP,
        AO3_BROWSE,
        READER_GLOBAL,
        READER_SHELF,
        READER_BOOK
    }

    private final Type type;
    @Nullable
    private final String targetId; // shelfId or bookUri
    @Nullable
    private final String secondaryId; // shelfId when type == READER_BOOK

    private ThemeScope(@NonNull Type type, @Nullable String targetId, @Nullable String secondaryId) {
        this.type = type;
        this.targetId = targetId;
        this.secondaryId = secondaryId;
    }

    public static ThemeScope app() {
        return new ThemeScope(Type.APP, null, null);
    }

    public static ThemeScope ao3Browse() {
        return new ThemeScope(Type.AO3_BROWSE, null, null);
    }

    public static ThemeScope readerGlobal() {
        return new ThemeScope(Type.READER_GLOBAL, null, null);
    }

    public static ThemeScope readerShelf(@NonNull String shelfId) {
        return new ThemeScope(Type.READER_SHELF, shelfId, null);
    }

    public static ThemeScope readerBook(@NonNull String bookUri, @Nullable String shelfId) {
        return new ThemeScope(Type.READER_BOOK, bookUri, shelfId);
    }

    @NonNull
    public Type getType() {
        return type;
    }

    @Nullable
    public String getTargetId() {
        return targetId;
    }

    @Nullable
    public String getSecondaryId() {
        return secondaryId;
    }

    /**
     * 判断当前作用域是否受变更的 changedScope 影响
     */
    public boolean isAffectedBy(@NonNull ThemeScope changedScope) {
        if (this.type == Type.APP) {
            return changedScope.type == Type.APP;
        }

        if (this.type == Type.AO3_BROWSE) {
            return changedScope.type == Type.AO3_BROWSE || changedScope.type == Type.APP;
        }

        if (changedScope.type == Type.APP || changedScope.type == Type.AO3_BROWSE) {
            return false;
        }

        // 全局阅读变更影响所有未被单本/书架阻断的阅读作用域
        if (changedScope.type == Type.READER_GLOBAL) {
            return this.type == Type.READER_GLOBAL
                    || this.type == Type.READER_SHELF
                    || this.type == Type.READER_BOOK;
        }

        // 书架阅读变更
        if (changedScope.type == Type.READER_SHELF) {
            if (this.type == Type.READER_SHELF) {
                return Objects.equals(this.targetId, changedScope.targetId);
            }
            if (this.type == Type.READER_BOOK) {
                return Objects.equals(this.secondaryId, changedScope.targetId);
            }
            return false;
        }

        // 单本阅读变更
        if (changedScope.type == Type.READER_BOOK) {
            return this.type == Type.READER_BOOK && Objects.equals(this.targetId, changedScope.targetId);
        }

        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ThemeScope that = (ThemeScope) o;
        return type == that.type &&
                Objects.equals(targetId, that.targetId) &&
                Objects.equals(secondaryId, that.secondaryId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, targetId, secondaryId);
    }

    @Override
    public String toString() {
        return "ThemeScope{" +
                "type=" + type +
                ", targetId='" + targetId + '\'' +
                ", secondaryId='" + secondaryId + '\'' +
                '}';
    }
}
