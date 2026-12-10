package io.github.lecret4.zreader.translation.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.nl.translate.TranslateLanguage;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 统一语言模型定义 (Language)
 * 集中管理项目中所有支持语种的标识、标准代码、中英文名称、本地名称以及各大引擎（Google GTX, Bing, ML Kit）的映射关系。
 */
public enum Language {

    AUTO("auto", io.github.lecret4.zreader.R.string.lang_auto_detect, "Auto Detect", "Auto Detect", null, "auto", "auto-detect"),
    ZH_CN("zh-CN", io.github.lecret4.zreader.R.string.lang_zh_cn, "Chinese (Simplified)", "简体中文", TranslateLanguage.CHINESE, "zh-CN", "zh-Hans"),
    ZH_TW("zh-TW", io.github.lecret4.zreader.R.string.lang_zh_tw, "Chinese (Traditional)", "繁體中文", TranslateLanguage.CHINESE, "zh-TW", "zh-Hant"),
    EN("en", io.github.lecret4.zreader.R.string.lang_en, "English", "English", TranslateLanguage.ENGLISH, "en", "en"),
    JA("ja", io.github.lecret4.zreader.R.string.lang_ja, "Japanese", "日本語", TranslateLanguage.JAPANESE, "ja", "ja"),
    KO("ko", io.github.lecret4.zreader.R.string.lang_ko, "Korean", "한국어", TranslateLanguage.KOREAN, "ko", "ko"),
    FR("fr", io.github.lecret4.zreader.R.string.lang_fr, "French", "Français", TranslateLanguage.FRENCH, "fr", "fr"),
    ES("es", io.github.lecret4.zreader.R.string.lang_es, "Spanish", "Español", TranslateLanguage.SPANISH, "es", "es"),
    DE("de", io.github.lecret4.zreader.R.string.lang_de, "German", "Deutsch", TranslateLanguage.GERMAN, "de", "de"),
    RU("ru", io.github.lecret4.zreader.R.string.lang_ru, "Russian", "Русский", TranslateLanguage.RUSSIAN, "ru", "ru"),
    UNKNOWN("unknown", io.github.lecret4.zreader.R.string.lang_unknown, "Unknown", "Unknown", null, null, null);

    private final String code;
    @androidx.annotation.StringRes
    private final int displayNameRes;
    private final String englishName;
    private final String nativeName;
    private final String mlKitCode;
    private final String googleGtxCode;
    private final String bingCode;

    Language(String code, @androidx.annotation.StringRes int displayNameRes, String englishName, String nativeName,
             String mlKitCode, String googleGtxCode, String bingCode) {
        this.code = code;
        this.displayNameRes = displayNameRes;
        this.englishName = englishName;
        this.nativeName = nativeName;
        this.mlKitCode = mlKitCode;
        this.googleGtxCode = googleGtxCode;
        this.bingCode = bingCode;
    }

    @NonNull
    public String getCode() {
        return code;
    }

    @androidx.annotation.StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    @NonNull
    public String getEnglishName() {
        return englishName;
    }

    @NonNull
    public String getNativeName() {
        return nativeName;
    }

    @Nullable
    public String getMlKitCode() {
        return mlKitCode;
    }

    @NonNull
    public String getGoogleGtxCode() {
        return googleGtxCode != null ? googleGtxCode : code;
    }

    @NonNull
    public String getBingCode() {
        return bingCode != null ? bingCode : code;
    }

    /**
     * 获取本地化展示名称
     */
    @NonNull
    public String getDisplayName(@NonNull android.content.Context context) {
        return context.getString(displayNameRes);
    }

    @NonNull
    public String getDisplayNameOrFallback(@Nullable android.content.Context context) {
        android.content.Context ctx = (context != null)
                ? context
                : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(displayNameRes) : nativeName;
    }

    @NonNull
    public io.github.lecret4.zreader.common.text.UiText getDisplayNameText() {
        return io.github.lecret4.zreader.common.text.UiText.res(displayNameRes);
    }

    /**
     * 是否支持 Google ML Kit 端侧离线翻译模型
     */
    public boolean isMlKitSupported() {
        return mlKitCode != null;
    }

    /**
     * 判断两门语言在业务语义上是否属于同一语言
     */
    public boolean isSame(@Nullable Language other) {
        if (this == other) return true;
        if (other == null) return false;
        if (this == UNKNOWN || other == UNKNOWN) return false;
        return this == other;
    }

    /**
     * 判断传入的代码/字符串是否与当前语言匹配
     */
    public boolean matches(@Nullable String raw) {
        return this == from(raw);
    }

    /**
     * 静态辅助：两段表示是否代表同一门语言
     */
    public static boolean isSame(@Nullable String rawA, @Nullable String rawB) {
        Language a = from(rawA);
        Language b = from(rawB);
        return a != UNKNOWN && a.isSame(b);
    }

    /**
     * 全局收敛解析入口：
     * 无论传入 "zh", "zh-CN", "简体中文", "中文-普通话 國語", "English", "en", "ja", "日本語" 等
     * 统一归一化为标准 Language 枚举
     */
    @NonNull
    public static Language from(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return UNKNOWN;
        }
        String s = raw.trim().toLowerCase();

        // 0. 自动检测优先精确识别
        if (s.equals("auto") || s.equals("auto-detect") || s.contains("自动")) {
            return AUTO;
        }

        // 1. 中文系 (处理简繁与 AO3 爬取文本如 "中文-普通话 國語", "中文-广东话 粵語")
        if (s.contains("繁体") || s.contains("繁體") || s.contains("traditional")
                || s.equals("zh-tw") || s.equals("zh-hk") || s.equals("zh-hant")) {
            return ZH_TW;
        }
        if (matchesCodePrefix(s, "zh") || s.contains("中文") || s.contains("chinese")
                || s.equals("zh-hans") || s.contains("简体") || s.contains("简中")
                || s.contains("國語") || s.contains("普通话")) {
            return ZH_CN;
        }

        // 2. 常用语种标准匹配（语言码使用精确边界匹配，避免 Estonian/Javanese/Faroese 等误命中）
        if (matchesCodePrefix(s, "en") || s.contains("english") || s.contains("英语") || s.contains("英文")) return EN;
        if (matchesCodePrefix(s, "ja") || matchesCodePrefix(s, "jp") || s.contains("japanese") || s.contains("日本") || s.contains("日语") || s.contains("日文")) return JA;
        if (matchesCodePrefix(s, "ko") || matchesCodePrefix(s, "kr") || s.contains("korean") || s.contains("한국") || s.contains("韩语") || s.contains("韩文")) return KO;
        if (matchesCodePrefix(s, "fr") || s.contains("french") || s.contains("français") || s.contains("francais") || s.contains("法语") || s.contains("法文")) return FR;
        if (matchesCodePrefix(s, "es") || s.contains("spanish") || s.contains("español") || s.contains("espanol") || s.contains("西班牙")) return ES;
        if (matchesCodePrefix(s, "de") || s.contains("german") || s.contains("deutsch") || s.contains("德语") || s.contains("德文")) return DE;
        if (matchesCodePrefix(s, "ru") || s.contains("russian") || s.contains("русский") || s.contains("俄语") || s.contains("俄文")) return RU;

        return UNKNOWN;
    }

    private static boolean matchesCodePrefix(@NonNull String normalized, @NonNull String code) {
        return normalized.equals(code)
                || normalized.startsWith(code + "-")
                || normalized.startsWith(code + "_");
    }

    /**
     * 获取所有可作为翻译目标语言的列表（排除 AUTO 与 UNKNOWN）
     */
    public static List<Language> getTargetLanguages() {
        return Collections.unmodifiableList(Arrays.asList(ZH_CN, ZH_TW, EN, JA, KO, FR, ES, DE, RU));
    }
}
