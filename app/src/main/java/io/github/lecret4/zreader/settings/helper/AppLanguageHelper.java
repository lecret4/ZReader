package io.github.lecret4.zreader.settings.helper;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.ConfigurationCompat;
import androidx.core.os.LocaleListCompat;

import io.github.lecret4.zreader.util.AppServices;

import java.util.Locale;

/**
 * 应用界面语言调度助手 (AppLanguageHelper)
 * 职责：
 * 1. 以 AndroidX AppCompatDelegate.getApplicationLocales() 作为应用界面语言的唯一真源，
 *    自动兼容 Android 13+ 系统应用语言设置与 API 24–32 本地持久化；
 * 2. 提供跟随系统 / English / 简体中文 的读取与切换接口；
 * 3. 为非 Activity 的 Application Context 提供随当前应用语言动态包装的 Context，
 *    确保后台服务与延迟解析文本在所有 API 版本上语言一致。
 */
public final class AppLanguageHelper {

    public static final String VALUE_SYSTEM = "system";
    public static final String VALUE_EN = "en";
    public static final String VALUE_ZH_CN = "zh-CN";

    private static volatile String cachedWrappedTag;
    private static volatile Context cachedWrappedBase;
    private static volatile Context cachedWrappedContext;

    private AppLanguageHelper() {
    }

    /**
     * 读取当前应用界面语言设置选项值（"system" / "en" / "zh-CN"）。
     */
    @NonNull
    public static String getCurrentSelectionValue() {
        Locale appLocale = getExplicitAppLocale();
        if (appLocale == null) {
            return VALUE_SYSTEM;
        }
        return isChineseLocale(appLocale) ? VALUE_ZH_CN : VALUE_EN;
    }

    /**
     * 应用用户选择的界面语言，并触发相关缓存刷新与 Activity 重建。
     */
    public static void applySelection(@Nullable String selection) {
        String normalized = normalizeSelection(selection);
        LocaleListCompat targetLocales;
        if (VALUE_EN.equals(normalized)) {
            targetLocales = LocaleListCompat.forLanguageTags(VALUE_EN);
        } else if (VALUE_ZH_CN.equals(normalized)) {
            targetLocales = LocaleListCompat.forLanguageTags(VALUE_ZH_CN);
        } else {
            targetLocales = LocaleListCompat.getEmptyLocaleList();
        }

        LocaleListCompat current = safeGetApplicationLocales();
        if (current != null && current.equals(targetLocales)) {
            return;
        }

        clearContextCache();
        AppCompatDelegate.setApplicationLocales(targetLocales);
        AppServices.refreshLocaleSensitiveCaches();
    }

    @NonNull
    private static String normalizeSelection(@Nullable String selection) {
        if (selection == null) {
            return VALUE_SYSTEM;
        }
        String trimmed = selection.trim();
        if (VALUE_EN.equalsIgnoreCase(trimmed) || trimmed.toLowerCase(Locale.ROOT).startsWith("en")) {
            return VALUE_EN;
        }
        if (VALUE_ZH_CN.equalsIgnoreCase(trimmed) || trimmed.toLowerCase(Locale.ROOT).startsWith("zh")) {
            return VALUE_ZH_CN;
        }
        return VALUE_SYSTEM;
    }

    /**
     * 解析当前生效的界面 Locale（优先应用内覆盖语言，否则回退至传入 Context 或系统首选 Locale）。
     */
    @NonNull
    public static Locale resolveEffectiveLocale(@Nullable Context context) {
        Locale explicit = getExplicitAppLocale();
        if (explicit != null) {
            return explicit;
        }
        if (context != null) {
            try {
                LocaleListCompat locales = ConfigurationCompat.getLocales(context.getResources().getConfiguration());
                if (!locales.isEmpty() && locales.get(0) != null) {
                    return locales.get(0);
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            LocaleListCompat sysLocales = ConfigurationCompat.getLocales(Resources.getSystem().getConfiguration());
            if (!sysLocales.isEmpty() && sysLocales.get(0) != null) {
                return sysLocales.get(0);
            }
        } catch (Throwable ignored) {
        }
        Locale def = Locale.getDefault();
        return def != null ? def : Locale.ENGLISH;
    }

    /**
     * 判断给定 Locale 是否属于中文系。
     */
    public static boolean isChineseLocale(@Nullable Locale locale) {
        return locale != null && "zh".equalsIgnoreCase(locale.getLanguage());
    }

    /**
     * 为 Application Context 包装当前生效的语言配置（主要解决 API < 33 下 Application Resources 未自动更新的问题）。
     */
    @Nullable
    public static Context wrapAppContextForCurrentLocale(@Nullable Context appContext) {
        if (appContext == null) {
            return null;
        }
        Locale explicit = getExplicitAppLocale();
        if (explicit == null) {
            return appContext;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return appContext;
        }
        String tag = explicit.toLanguageTag();
        if (cachedWrappedBase == appContext && tag.equals(cachedWrappedTag) && cachedWrappedContext != null) {
            return cachedWrappedContext;
        }
        try {
            Configuration config = new Configuration(appContext.getResources().getConfiguration());
            config.setLocale(explicit);
            Context localized = appContext.createConfigurationContext(config);
            cachedWrappedBase = appContext;
            cachedWrappedTag = tag;
            cachedWrappedContext = localized;
            return localized;
        } catch (Throwable ignored) {
            return appContext;
        }
    }

    public static void clearContextCache() {
        cachedWrappedBase = null;
        cachedWrappedTag = null;
        cachedWrappedContext = null;
    }

    @Nullable
    private static Locale getExplicitAppLocale() {
        LocaleListCompat locales = safeGetApplicationLocales();
        if (locales == null || locales.isEmpty()) {
            return null;
        }
        return locales.get(0);
    }

    @Nullable
    private static LocaleListCompat safeGetApplicationLocales() {
        try {
            return AppCompatDelegate.getApplicationLocales();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
