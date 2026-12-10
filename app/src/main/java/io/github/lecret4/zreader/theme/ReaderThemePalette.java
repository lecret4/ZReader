package io.github.lecret4.zreader.theme;

import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;

/**
 * 阅读页与抽屉统一调色盘 (ReaderThemePalette)
 * 严格对标 plan/reader_drawer_v4.html 的 5 套色彩规范：
 * 1. 羊皮纸 (parchment) - 莫兰迪黛蓝主色 #3E5F75，沉静温润暖金 #A06F3D
 * 2. 纯白 (white) - 精致素简天青蓝 #3B5F79
 * 3. 暗夜 (night) - 深邃夜蓝 #5882A3，柔和灰阶
 * 4. 青草 (green) - 护眼森绿 #2B6652
 * 5. 自定义 (custom) - 雅致暖木棕 #8C5D3D
 */
public class ReaderThemePalette {

    /**
     * 当前调色盘所属的主题枚举标识（仅供调色盘内部系统、主题管理 Setting 与预设初始化逻辑使用）。
     *
     * 【严正架构规范 - 业务视图与排版节点严禁越界访问】：
     * Ao3TagsNode 等所有业务排版节点及各类 UI 视图，绝对不能也不需要感知当前使用了何种预设主题！
     * 业务视图在执行界面绘制与样式应用时，必须严格遵循“纯粹的调色盘色块驱动”原则：
     * 只需要向调色盘索取对应语义的色块（如 cardBg、paperBase、divider、textBody 等），
     * 任何阴影或高光微调也只能根据这些纯色块通过算法动态推导，绝不允许直接或间接判断 themeType。
     *
     * 项目预设主题未来随时可能新增、删减或彻底重构配色，除调色盘（theme 包）和设置模块（settings 包）外，
     * 严禁任何业务代码产生对具体预设主题的硬编码依赖。只有存在无法规避的底层框架级特殊原因（如序列化持久化），
     * 才能在受控范围内有限访问本字段。
     */
    public final ThemeType themeType;
    public final int paperBase;
    public final int barBg;
    public final int dockBg;
    public final int drawerSurface;
    public final int surfaceBg;
    public final int cardBg;
    public final int divider;
    public final int accentPrimary;
    public final int accentPrimaryHover;
    public final int accentSubtle;
    public final int accentBorder;
    public final int accentWarm;
    public final int textHeavy;
    public final int textBody;
    public final int textSub;
    public final int textLight;
    public final int carveBorder;
    public final int carveDivider;
    public final int errorInfo;
    public final boolean isDark;

    public ReaderThemePalette(ThemeType themeType,
                              int paperBase,
                              int barBg,
                              int dockBg,
                              int drawerSurface,
                              int surfaceBg,
                              int cardBg,
                              int divider,
                              int accentPrimary,
                              int accentPrimaryHover,
                              int accentSubtle,
                              int accentBorder,
                              int accentWarm,
                              int textHeavy,
                              int textBody,
                              int textSub,
                              int textLight,
                              int carveBorder,
                              int carveDivider,
                              int errorInfo,
                              boolean isDark) {
        this.themeType = themeType;
        this.paperBase = paperBase;
        this.barBg = barBg;
        this.dockBg = dockBg;
        this.drawerSurface = drawerSurface;
        this.surfaceBg = surfaceBg;
        this.cardBg = cardBg;
        this.divider = divider;
        this.accentPrimary = accentPrimary;
        this.accentPrimaryHover = accentPrimaryHover;
        this.accentSubtle = accentSubtle;
        this.accentBorder = accentBorder;
        this.accentWarm = accentWarm;
        this.textHeavy = textHeavy;
        this.textBody = textBody;
        this.textSub = textSub;
        this.textLight = textLight;
        this.carveBorder = carveBorder;
        this.carveDivider = carveDivider;
        this.errorInfo = errorInfo;
        this.isDark = isDark;
    }

    private static final ReaderThemePalette PRESET_PARCHMENT = createFromThemePalette(ThemePalette.fromPreset(ThemeType.PARCHMENT));
    private static final ReaderThemePalette PRESET_WHITE = createFromThemePalette(ThemePalette.fromPreset(ThemeType.WHITE));
    private static final ReaderThemePalette PRESET_NIGHT = createFromThemePalette(ThemePalette.fromPreset(ThemeType.NIGHT));
    private static final ReaderThemePalette PRESET_GREEN = createFromThemePalette(ThemePalette.fromPreset(ThemeType.GREEN));

    private static ReaderThemePalette createFromThemePalette(ThemePalette tp) {
        boolean dark = tp.isDark;
        int accentRgb = tp.accent & 0x00FFFFFF;
        return new ReaderThemePalette(
                tp.themeType,
                tp.primaryBg,
                tp.barBg,
                tp.navBarBg,
                tp.primaryBg,
                tp.surfaceBg,
                tp.cardBg,
                tp.divider,
                tp.accent,
                tp.accentSecondary,
                (dark ? 0x29000000 : 0x1A000000) | accentRgb,
                (dark ? 0x52000000 : 0x40000000) | accentRgb,
                tp.accent,
                tp.primaryText,
                tp.primaryText,
                tp.textSecondary,
                tp.textMuted,
                tp.divider,
                tp.divider,
                tp.errorInfo,
                dark
        );
    }

    public static ReaderThemePalette fromThemePalette(ThemePalette tp) {
        if (tp == null) tp = ThemePalette.getDefaultReader();
        switch (tp.themeType) {
            case PARCHMENT:
                return PRESET_PARCHMENT;
            case WHITE:
                return PRESET_WHITE;
            case NIGHT:
                return PRESET_NIGHT;
            case GREEN:
                return PRESET_GREEN;
            case CUSTOM:
            default:
                return createFromThemePalette(tp);
        }
    }

    public static ReaderThemePalette get(SettingManager settings, SettingContext settingCtx) {
        if (settings != null) {
            io.github.lecret4.zreader.settings.model.ThemeSetting ts = settings.get(
                    SettingKey.READER_THEME, io.github.lecret4.zreader.settings.model.ThemeSetting.class, settingCtx);
            if (ts != null) {
                return ts.toReaderThemePalette();
            }
        }
        return fromThemePalette(ThemePalette.getDefaultReader());
    }

    public static ReaderThemePalette get(SettingManager settings) {
        return get(settings, SettingContext.global());
    }

    public static int getSurfaceBackgroundColor(SettingManager settings, SettingContext settingCtx) {
        return get(settings, settingCtx).surfaceBg;
    }

    public static int getSurfaceBackgroundColor(SettingManager settings) {
        return get(settings, SettingContext.global()).surfaceBg;
    }

    public static int getBackgroundColor(SettingManager settings, SettingContext settingCtx) {
        return get(settings, settingCtx).paperBase;
    }

    public static int getBackgroundColor(SettingManager settings) {
        return get(settings, SettingContext.global()).paperBase;
    }

    public static int getTextColor(SettingManager settings, SettingContext settingCtx) {
        return get(settings, settingCtx).textBody;
    }

    public static int getTextColor(SettingManager settings) {
        return get(settings, SettingContext.global()).textBody;
    }

    public static int getBarBackgroundColor(SettingManager settings, SettingContext settingCtx) {
        return get(settings, settingCtx).barBg;
    }

    public static int getBarBackgroundColor(SettingManager settings) {
        return get(settings, SettingContext.global()).barBg;
    }
}
