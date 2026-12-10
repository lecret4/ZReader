package io.github.lecret4.zreader.common.text;

import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.util.AppServices;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 界面文本延迟解析载体 (UiText)
 * <p>
 * 用于让无 {@link Context} 依赖的模型、错误分类器、进度任务与后台服务持有资源 ID 与格式化参数，
 * 直至 UI 层绑定视图时再通过有效 {@link Context} 解析为当前语言文本。
 */
public final class UiText implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final int JOINED_RES_ID = -1;
    private static final int PLURAL_RES_ID = -2;
    private static final ConcurrentHashMap<String, Context> LOCALE_CONTEXT_CACHE = new ConcurrentHashMap<>();

    private final int resId;
    private final int pluralResId;
    private final int pluralQuantity;
    @NonNull
    private final Object[] args;
    @Nullable
    private final String rawText;

    private UiText(int resId, int pluralResId, int pluralQuantity, @NonNull Object[] args, @Nullable String rawText) {
        this.resId = resId;
        this.pluralResId = pluralResId;
        this.pluralQuantity = pluralQuantity;
        this.args = args;
        this.rawText = rawText;
    }

    /**
     * 基于字符串资源 ID 构造 UiText。
     */
    @NonNull
    public static UiText res(@StringRes int resId, @NonNull Object... args) {
        if (resId == 0) {
            throw new IllegalArgumentException("resId must not be 0");
        }
        Object[] safeArgs = (args == null || args.length == 0) ? new Object[0] : args.clone();
        return new UiText(resId, 0, 0, safeArgs, null);
    }

    /**
     * 基于复数字符串资源 ID 构造 UiText。
     */
    @NonNull
    public static UiText plural(@PluralsRes int pluralResId, int quantity, @NonNull Object... args) {
        if (pluralResId == 0) {
            throw new IllegalArgumentException("pluralResId must not be 0");
        }
        Object[] safeArgs = (args == null || args.length == 0) ? new Object[0] : args.clone();
        return new UiText(PLURAL_RES_ID, pluralResId, quantity, safeArgs, null);
    }

    /**
     * 使用指定分隔符将多个 {@link UiText} 拼接为一个延迟解析文本。
     */
    @NonNull
    public static UiText joined(@NonNull String separator, @NonNull java.util.List<UiText> parts) {
        if (parts.isEmpty()) {
            return empty();
        }
        return new UiText(JOINED_RES_ID, 0, 0, parts.toArray(new UiText[0]), separator);
    }

    /**
     * 基于动态原始文本构造 UiText（例如远端服务端返回的具体报错或文件名）。
     */
    @NonNull
    public static UiText raw(@Nullable String text) {
        return new UiText(0, 0, 0, new Object[0], text != null ? text : "");
    }

    /**
     * 返回空文本实例。
     */
    @NonNull
    public static UiText empty() {
        return new UiText(0, 0, 0, new Object[0], "");
    }

    public boolean isResource() {
        return resId > 0;
    }

    @StringRes
    public int getResId() {
        return resId > 0 ? resId : 0;
    }

    @NonNull
    public Object[] getArgs() {
        return args.clone();
    }

    @Nullable
    public String getRawText() {
        return rawText;
    }

    public boolean isEmpty() {
        if (resId == JOINED_RES_ID) {
            return args.length == 0;
        }
        if (resId == PLURAL_RES_ID) {
            return pluralResId == 0;
        }
        return resId == 0 && (rawText == null || rawText.isEmpty());
    }

    /**
     * 使用传入的 {@link Context} 将资源 ID 与嵌套参数解析为最终展示文本。
     */
    @NonNull
    public String resolve(@NonNull Context context) {
        if (resId == 0) {
            return rawText != null ? rawText : "";
        }
        if (resId == JOINED_RES_ID) {
            String sep = rawText != null ? rawText : "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < args.length; i++) {
                if (i > 0) sb.append(sep);
                Object part = args[i];
                sb.append(part instanceof UiText ? ((UiText) part).resolve(context) : String.valueOf(part));
            }
            return sb.toString();
        }
        if (resId == PLURAL_RES_ID) {
            if (args.length == 0) {
                return context.getResources().getQuantityString(pluralResId, pluralQuantity);
            }
            Object[] resolvedArgs = resolveArgs(context);
            return context.getResources().getQuantityString(pluralResId, pluralQuantity, resolvedArgs);
        }
        if (args.length == 0) {
            return context.getString(resId);
        }
        return context.getString(resId, resolveArgs(context));
    }

    @NonNull
    private Object[] resolveArgs(@NonNull Context context) {
        Object[] resolvedArgs = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof UiText) {
                resolvedArgs[i] = ((UiText) arg).resolve(context);
            } else {
                resolvedArgs[i] = arg;
            }
        }
        return resolvedArgs;
    }

    /**
     * 优先使用传入 {@link Context}，为空时回退至 {@link AppServices#getAppContext()}；
     * 若仍不可用（例如纯 JVM 单元测试环境），对于原始文本直接返回，对于资源项返回空串。
     */
    @NonNull
    public String resolveOrNullContext(@Nullable Context context) {
        if (resId == 0) {
            return rawText != null ? rawText : "";
        }
        Context effective = context != null ? context : safeAppContext();
        if (effective == null) {
            return "";
        }
        return resolve(effective);
    }

    /**
     * 按指定目标语言标签解析文本（用于如 StaticDictionary 等需按译文目标语种而非界面语种解析的场景）。
     */
    @NonNull
    public String resolveForLanguage(@Nullable Context context, @Nullable String languageTag) {
        if (resId == 0) {
            return rawText != null ? rawText : "";
        }
        Context base = context != null ? context : safeAppContext();
        if (base == null) {
            return "";
        }
        Context targetCtx = resolveLocalizedContext(base, languageTag);
        return resolve(targetCtx);
    }

    @NonNull
    private static Context resolveLocalizedContext(@NonNull Context base, @Nullable String languageTag) {
        if (languageTag == null || languageTag.trim().isEmpty()) {
            return base;
        }
        String normalized = normalizeLanguageTag(languageTag);
        Context appBase = base.getApplicationContext() != null ? base.getApplicationContext() : base;
        String cacheKey = System.identityHashCode(appBase) + ":" + normalized;
        Context cached = LOCALE_CONTEXT_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        try {
            Locale locale = Locale.forLanguageTag(normalized);
            Configuration config = new Configuration(appBase.getResources().getConfiguration());
            config.setLocale(locale);
            Context localized = appBase.createConfigurationContext(config);
            LOCALE_CONTEXT_CACHE.putIfAbsent(cacheKey, localized);
            return localized;
        } catch (Throwable ignored) {
            return base;
        }
    }

    @NonNull
    private static String normalizeLanguageTag(@NonNull String languageTag) {
        String trimmed = languageTag.trim();
        if ("zh-cn".equalsIgnoreCase(trimmed) || "zh_cn".equalsIgnoreCase(trimmed)) {
            return "zh-CN";
        }
        if ("zh-tw".equalsIgnoreCase(trimmed) || "zh_tw".equalsIgnoreCase(trimmed)) {
            return "zh-TW";
        }
        return trimmed.replace('_', '-');
    }

    public static void clearLocaleContextCache() {
        LOCALE_CONTEXT_CACHE.clear();
    }

    @Nullable
    private static Context safeAppContext() {
        try {
            return AppServices.getLocalizedAppContext();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UiText)) return false;
        UiText uiText = (UiText) o;
        return resId == uiText.resId
                && pluralResId == uiText.pluralResId
                && pluralQuantity == uiText.pluralQuantity
                && Arrays.equals(args, uiText.args)
                && Objects.equals(rawText, uiText.rawText);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(resId, pluralResId, pluralQuantity, rawText);
        result = 31 * result + Arrays.hashCode(args);
        return result;
    }

    @NonNull
    @Override
    public String toString() {
        if (resId != 0) {
            return "UiText{resId=" + resId + ", args=" + Arrays.toString(args) + '}';
        }
        return rawText != null ? rawText : "";
    }
}
