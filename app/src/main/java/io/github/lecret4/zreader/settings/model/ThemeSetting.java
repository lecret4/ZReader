package io.github.lecret4.zreader.settings.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeType;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/**
 * 主题配置实体对象 (ThemeSetting)
 * 将主题选择 (ThemeType) 与自定义主题的所有色值聚合为单个设置项模型。
 * 支持完整导出为 ThemePalette，并支持 JSON 序列化持久化。
 */
public class ThemeSetting implements Serializable {

    private final ThemeType themeType;
    private final boolean isAppTheme;

    // 核心主要配色 (Primary)
    private final int customBgColor;
    private final int customTextColor;
    private final int customBarColor;
    private final int customCardColor;

    // 智能次要配色 (Secondary，为 null 时表示跟随算法自动推导)
    @Nullable private final Integer customTextSub;
    @Nullable private final Integer customDivider;
    @Nullable private final Integer customAccent;
    @Nullable private final Integer customSurfaceBg;
    @Nullable private final Integer customNavBarBg;
    @Nullable private final Integer customTextMuted;
    @Nullable private final Integer customAccentSecondary;
    @Nullable private final Integer customErrorInfo;

    private transient volatile ThemePalette cachedPalette;
    private transient volatile io.github.lecret4.zreader.theme.ReaderThemePalette cachedReaderPalette;

    public ThemeSetting(@NonNull ThemeType themeType,
                        boolean isAppTheme,
                        int customBgColor,
                        int customTextColor,
                        int customBarColor,
                        int customCardColor,
                        @Nullable Integer customTextSub,
                        @Nullable Integer customDivider,
                        @Nullable Integer customAccent,
                        @Nullable Integer customSurfaceBg,
                        @Nullable Integer customNavBarBg,
                        @Nullable Integer customTextMuted,
                        @Nullable Integer customAccentSecondary,
                        @Nullable Integer customErrorInfo) {
        this.themeType = Objects.requireNonNull(themeType, "themeType must not be null");
        this.isAppTheme = isAppTheme;
        this.customBgColor = customBgColor;
        this.customTextColor = customTextColor;
        this.customBarColor = customBarColor;
        this.customCardColor = customCardColor;
        this.customTextSub = customTextSub;
        this.customDivider = customDivider;
        this.customAccent = customAccent;
        this.customSurfaceBg = customSurfaceBg;
        this.customNavBarBg = customNavBarBg;
        this.customTextMuted = customTextMuted;
        this.customAccentSecondary = customAccentSecondary;
        this.customErrorInfo = customErrorInfo;
    }

    public static ThemeSetting createDefaultReaderTheme() {
        ThemePalette base = ThemePalette.getDefaultReader();
        int customBg = 0xFFD1C09E;
        int customText = 0xFF342503;
        int customBar = 0xFFCBB991;
        int customSurface = 0xFFDBCCAA;
        return new ThemeSetting(
                base.themeType,
                false,
                customBg,
                customText,
                customBar,
                customSurface,
                0xFF736152,
                0x24422E1A,
                0xFF8C5D3D,
                customSurface,
                0xFFCBB991,
                ThemePalette.deriveTextMuted(customText, customBg),
                base.accentSecondary,
                0xFFB24C3D
        );
    }

    public static ThemeSetting createDefaultAppTheme() {
        ThemePalette base = ThemePalette.getDefaultApp();
        return new ThemeSetting(
                base.themeType,
                true,
                base.primaryBg,
                base.primaryText,
                base.barBg,
                base.cardBg,
                base.textSecondary,
                base.divider,
                base.accent,
                base.surfaceBg,
                base.navBarBg,
                base.textMuted,
                base.accentSecondary,
                base.errorInfo
        );
    }

    public ThemeType getThemeType() {
        return themeType;
    }

    public boolean isAppTheme() {
        return isAppTheme;
    }

    public int getCustomBgColor() {
        return customBgColor;
    }

    public int getCustomTextColor() {
        return customTextColor;
    }

    public int getCustomBarColor() {
        return customBarColor;
    }

    public int getCustomCardColor() {
        return customCardColor;
    }

    @Nullable
    public Integer getCustomTextSub() {
        return customTextSub;
    }

    @Nullable
    public Integer getCustomDivider() {
        return customDivider;
    }

    @Nullable
    public Integer getCustomAccent() {
        return customAccent;
    }

    @Nullable
    public Integer getCustomSurfaceBg() {
        return customSurfaceBg;
    }

    @Nullable
    public Integer getCustomNavBarBg() {
        return customNavBarBg;
    }

    @Nullable
    public Integer getCustomTextMuted() {
        return customTextMuted;
    }

    @Nullable
    public Integer getCustomAccentSecondary() {
        return customAccentSecondary;
    }

    @Nullable
    public Integer getCustomErrorInfo() {
        return customErrorInfo;
    }

    /**
     * 根据当前选择的主题类型或自定义色彩导出完整的 ThemePalette 实例
     */
    public ThemePalette toThemePalette() {
        ThemePalette result = cachedPalette;
        if (result == null) {
            if (themeType != ThemeType.CUSTOM) {
                result = ThemePalette.fromPreset(themeType);
            } else {
                result = ThemePalette.forCustomDetailed(
                        customBgColor,
                        customTextColor,
                        customBarColor,
                        customCardColor,
                        customTextSub,
                        customDivider,
                        customAccent,
                        customSurfaceBg,
                        customNavBarBg,
                        customTextMuted,
                        customAccentSecondary,
                        customErrorInfo
                );
            }
            cachedPalette = result;
        }
        return result;
    }

    /**
     * 导出并缓存对应的 ReaderThemePalette 实例
     */
    public io.github.lecret4.zreader.theme.ReaderThemePalette toReaderThemePalette() {
        io.github.lecret4.zreader.theme.ReaderThemePalette result = cachedReaderPalette;
        if (result == null) {
            result = io.github.lecret4.zreader.theme.ReaderThemePalette.fromThemePalette(toThemePalette());
            cachedReaderPalette = result;
        }
        return result;
    }

    public ThemeSetting withThemeType(ThemeType newType) {
        return new ThemeSetting(newType, isAppTheme, customBgColor, customTextColor, customBarColor, customCardColor,
                customTextSub, customDivider, customAccent, customSurfaceBg, customNavBarBg, customTextMuted, customAccentSecondary, customErrorInfo);
    }

    public ThemeSetting withPrimaryColor(int bg, int text, int bar, int card) {
        return new ThemeSetting(ThemeType.CUSTOM, isAppTheme, bg, text, bar, card,
                customTextSub, customDivider, customAccent, customSurfaceBg, customNavBarBg, customTextMuted, customAccentSecondary, customErrorInfo);
    }

    public ThemeSetting withCustomColor(int colorType, int color) {
        // 若当前选中的是预设主题，则以该预设主题的全部色值为基准填充各个自定义色块，再覆写目标色块并切换至 CUSTOM
        ThemePalette base = this.toThemePalette();
        int bg = (themeType == ThemeType.CUSTOM) ? customBgColor : base.primaryBg;
        int text = (themeType == ThemeType.CUSTOM) ? customTextColor : base.primaryText;
        int bar = (themeType == ThemeType.CUSTOM) ? customBarColor : base.barBg;
        int card = (themeType == ThemeType.CUSTOM) ? customCardColor : base.cardBg;
        Integer textSub = (themeType == ThemeType.CUSTOM) ? customTextSub : base.textSecondary;
        Integer div = (themeType == ThemeType.CUSTOM) ? customDivider : base.divider;
        Integer acc = (themeType == ThemeType.CUSTOM) ? customAccent : base.accent;
        Integer surf = (themeType == ThemeType.CUSTOM) ? customSurfaceBg : base.surfaceBg;
        Integer nav = (themeType == ThemeType.CUSTOM) ? customNavBarBg : base.navBarBg;
        Integer textMuted = (themeType == ThemeType.CUSTOM) ? customTextMuted : base.textMuted;
        Integer accSec = (themeType == ThemeType.CUSTOM) ? customAccentSecondary : base.accentSecondary;
        Integer errInfo = (themeType == ThemeType.CUSTOM) ? customErrorInfo : base.errorInfo;

        switch (colorType) {
            case 0: bg = color; break;
            case 1: text = color; break;
            case 2: bar = color; break;
            case 3: card = color; break;
            case 4: textSub = color; break;
            case 5: div = color; break;
            case 6: acc = color; break;
            case 7: surf = color; break;
            case 8: nav = color; break;
            case 9: errInfo = color; break;
        }

        return new ThemeSetting(ThemeType.CUSTOM, isAppTheme, bg, text, bar, card,
                textSub, div, acc, surf, nav, textMuted, accSec, errInfo);
    }

    public ThemeSetting withCustomBgColor(int color) {
        return withCustomColor(0, color);
    }

    public ThemeSetting withCustomTextColor(int color) {
        return withCustomColor(1, color);
    }

    public ThemeSetting withCustomBarColor(int color) {
        return withCustomColor(2, color);
    }

    public ThemeSetting withCustomCardColor(int color) {
        return withCustomColor(3, color);
    }

    public String toJson() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("themeType", themeType.name());
            obj.put("isAppTheme", isAppTheme);
            obj.put("bg", customBgColor);
            obj.put("text", customTextColor);
            obj.put("bar", customBarColor);
            obj.put("card", customCardColor);
            if (customTextSub != null) obj.put("textSub", customTextSub);
            if (customDivider != null) obj.put("divider", customDivider);
            if (customAccent != null) obj.put("accent", customAccent);
            if (customSurfaceBg != null) obj.put("surfaceBg", customSurfaceBg);
            if (customNavBarBg != null) obj.put("navBarBg", customNavBarBg);
            if (customTextMuted != null) obj.put("textMuted", customTextMuted);
            if (customAccentSecondary != null) obj.put("accentSec", customAccentSecondary);
            if (customErrorInfo != null) obj.put("errorInfo", customErrorInfo);
            return obj.toString();
        } catch (JSONException e) {
            return "";
        }
    }

    public static ThemeSetting fromJson(String json, boolean isAppTheme) {
        if (json == null || json.trim().isEmpty()) {
            return isAppTheme ? createDefaultAppTheme() : createDefaultReaderTheme();
        }
        try {
            JSONObject obj = new JSONObject(json.trim());
            ThemeSetting def = isAppTheme ? createDefaultAppTheme() : createDefaultReaderTheme();
            String typeName = obj.optString("themeType", def.getThemeType().name());
            ThemeType type;
            try {
                type = ThemeType.valueOf(typeName);
            } catch (Exception e) {
                type = def.getThemeType();
            }
            int bg = obj.optInt("bg", def.getCustomBgColor());
            int text = obj.optInt("text", def.getCustomTextColor());
            int bar = obj.optInt("bar", def.getCustomBarColor());
            int card = obj.optInt("card", def.getCustomCardColor());

            Integer textSub = obj.has("textSub") ? Integer.valueOf(obj.getInt("textSub")) : def.getCustomTextSub();
            Integer div = obj.has("divider") ? Integer.valueOf(obj.getInt("divider")) : def.getCustomDivider();
            Integer acc = obj.has("accent") ? Integer.valueOf(obj.getInt("accent")) : def.getCustomAccent();
            Integer surf = obj.has("surfaceBg") ? Integer.valueOf(obj.getInt("surfaceBg")) : def.getCustomSurfaceBg();
            Integer nav = obj.has("navBarBg") ? Integer.valueOf(obj.getInt("navBarBg")) : def.getCustomNavBarBg();
            Integer textMuted = obj.has("textMuted") ? Integer.valueOf(obj.getInt("textMuted")) : def.getCustomTextMuted();
            Integer accSec = obj.has("accentSec") ? Integer.valueOf(obj.getInt("accentSec")) : def.getCustomAccentSecondary();
            Integer errInfo = obj.has("errorInfo") ? Integer.valueOf(obj.getInt("errorInfo")) : def.getCustomErrorInfo();

            return new ThemeSetting(type, isAppTheme, bg, text, bar, card,
                    textSub, div, acc, surf, nav, textMuted, accSec, errInfo);
        } catch (Exception e) {
            return isAppTheme ? createDefaultAppTheme() : createDefaultReaderTheme();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ThemeSetting that = (ThemeSetting) o;
        return isAppTheme == that.isAppTheme &&
                customBgColor == that.customBgColor &&
                customTextColor == that.customTextColor &&
                customBarColor == that.customBarColor &&
                customCardColor == that.customCardColor &&
                themeType == that.themeType &&
                Objects.equals(customTextSub, that.customTextSub) &&
                Objects.equals(customDivider, that.customDivider) &&
                Objects.equals(customAccent, that.customAccent) &&
                Objects.equals(customSurfaceBg, that.customSurfaceBg) &&
                Objects.equals(customNavBarBg, that.customNavBarBg) &&
                Objects.equals(customTextMuted, that.customTextMuted) &&
                Objects.equals(customAccentSecondary, that.customAccentSecondary) &&
                Objects.equals(customErrorInfo, that.customErrorInfo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(themeType, isAppTheme, customBgColor, customTextColor, customBarColor, customCardColor,
                customTextSub, customDivider, customAccent, customSurfaceBg, customNavBarBg, customTextMuted, customAccentSecondary, customErrorInfo);
    }
}
