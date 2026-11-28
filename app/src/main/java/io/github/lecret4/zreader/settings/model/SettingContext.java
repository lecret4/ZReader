package io.github.lecret4.zreader.settings.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * 强语义配置解析与调度上下文 (SettingContext)
 * <p>
 * 统一表达设置的生效分支（全局默认 / 书架分类 / 单本专属 / 作品信息卡片），
 * 用于替代早期隐含阅读器假设的 {@code (shelfId, bookUri)} 双字符串参数。
 */
public final class SettingContext {

    private static final SettingContext GLOBAL = new SettingContext(SettingScope.GLOBAL, null, null);
    private static final SettingContext WORK_INFO = new SettingContext(SettingScope.WORK_INFO, null, null);

    @NonNull
    private final SettingScope scope;
    @Nullable
    private final String shelfId;
    @Nullable
    private final String bookUri;

    private SettingContext(@NonNull SettingScope scope,
                           @Nullable String shelfId,
                           @Nullable String bookUri) {
        this.scope = Objects.requireNonNull(scope, "scope must not be null");
        this.shelfId = normalize(shelfId);
        this.bookUri = normalize(bookUri);
    }

    @NonNull
    public static SettingContext global() {
        return GLOBAL;
    }

    @NonNull
    public static SettingContext workInfo() {
        return WORK_INFO;
    }

    @NonNull
    public static SettingContext shelf(@Nullable String shelfId) {
        String cleanShelf = normalize(shelfId);
        return cleanShelf != null ? new SettingContext(SettingScope.SHELF, cleanShelf, null) : GLOBAL;
    }

    /**
     * 按阅读器层级惯例解析上下文：存在有效 bookUri 时落入单本层，否则有 shelfId 时落入书架层，均空时回退全局。
     */
    @NonNull
    public static SettingContext forReader(@Nullable String shelfId, @Nullable String bookUri) {
        String cleanBook = normalize(bookUri);
        String cleanShelf = normalize(shelfId);
        if (cleanBook != null) {
            return new SettingContext(SettingScope.SINGLE_BOOK, cleanShelf, cleanBook);
        }
        if (cleanShelf != null) {
            return new SettingContext(SettingScope.SHELF, cleanShelf, null);
        }
        return GLOBAL;
    }

    @NonNull
    public static SettingContext of(@Nullable SettingScope scope,
                                    @Nullable String shelfId,
                                    @Nullable String bookUri) {
        if (scope == null || scope == SettingScope.GLOBAL) {
            return GLOBAL;
        }
        if (scope == SettingScope.WORK_INFO) {
            return WORK_INFO;
        }
        if (scope == SettingScope.SHELF) {
            return new SettingContext(SettingScope.SHELF, shelfId, null);
        }
        return new SettingContext(SettingScope.SINGLE_BOOK, shelfId, bookUri);
    }

    @NonNull
    public SettingScope getScope() {
        return scope;
    }

    @Nullable
    public String getShelfId() {
        return shelfId;
    }

    @Nullable
    public String getBookUri() {
        return bookUri;
    }

    public boolean isGlobal() {
        return scope == SettingScope.GLOBAL;
    }

    public boolean isWorkInfo() {
        return scope == SettingScope.WORK_INFO;
    }

    public boolean isShelf() {
        return scope == SettingScope.SHELF;
    }

    public boolean isSingleBook() {
        return scope == SettingScope.SINGLE_BOOK;
    }

    @NonNull
    public SettingContext withBookUri(@Nullable String newBookUri) {
        if (scope == SettingScope.WORK_INFO) {
            return this;
        }
        return forReader(this.shelfId, newBookUri);
    }

    /**
     * 生成翻译任务队列隔离 Key（保证阅读器与作品信息浏览任务互不误杀或混淆）。
     */
    @NonNull
    public String getQueueScopeKey() {
        switch (scope) {
            case WORK_INFO:
                return "scope:work_info";
            case SINGLE_BOOK:
                return bookUri != null ? bookUri : "scope:book";
            case SHELF:
                return shelfId != null ? ("shelf:" + shelfId) : "scope:shelf";
            case GLOBAL:
            default:
                return "scope:global";
        }
    }

    @Nullable
    private static String normalize(@Nullable String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SettingContext)) return false;
        SettingContext that = (SettingContext) o;
        return scope == that.scope
                && Objects.equals(shelfId, that.shelfId)
                && Objects.equals(bookUri, that.bookUri);
    }

    @Override
    public int hashCode() {
        return Objects.hash(scope, shelfId, bookUri);
    }

    @NonNull
    @Override
    public String toString() {
        return "SettingContext{" +
                "scope=" + scope +
                ", shelfId='" + shelfId + '\'' +
                ", bookUri='" + bookUri + '\'' +
                '}';
    }
}
