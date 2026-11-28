package io.github.lecret4.zreader.theme;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 调色盘模型 (ThemePalette)
 * 职责：存储整套主题的色彩信息，并划分为“核心主要配色”与“智能次要配色”。
 * 
 * 1. 核心主要配色 (Primary Colors)：轻度用户可随手修改的 3~4 个关键色彩
 *    - primaryBg: 页面底色（阅读页背景 / App全局背景）
 *    - primaryText: 主要文字色彩（阅读页正文 / App主要文本）
 *    - barBg: 顶栏底色（Toolbar / 顶部控制栏）
 *    - cardBg: 卡片底色（卡片背景 / 书架书籍卡片底色）
 * 
 * 2. 智能次要配色 (Secondary Colors)：自动从主要配色推导计算，亦允许展开深入微调
 *    - navBarBg: 底栏底色（MainActivity 底部导航栏 / 阅读器抽屉底栏）
 *    - textSecondary: 次要文字（说明文字、章节名、进度与相对时间）
 *    - textMuted: 弱提示文本（输入框 Hint、提示说明、弱化图标）
 *    - divider: 分割线与卡片边框描边
 *    - accent: 核心强调点缀（激活态 Tab、滑块进度、核心操作按钮）
 *    - accentSecondary: 辅助高亮底色（微弱高亮背景、胶囊标签）
 *    - surfaceBg: 浮层与内嵌容器底色（说明条、微调面板底色、搜索框背景）
 */
public class ThemePalette {

    /**
     * 当前调色盘所属的主题枚举标识（仅供调色盘内部系统、主题管理 Setting 与预设初始化逻辑使用）。
     *
     * 【严正架构规范 - 业务视图与排版节点严禁越界访问】：
     * 业务排版节点及各类 UI 视图，绝对不能也不需要感知当前使用了何种预设主题！
     * 业务视图在执行界面绘制与样式应用时，必须严格遵循“纯粹的调色盘色块驱动”原则：
     * 只需要向调色盘索取对应语义的色块（如 cardBg、primaryBg、divider、primaryText 等），
     * 任何阴影或高光微调也只能根据这些纯色块通过算法动态推导，绝不允许直接或间接判断 themeType。
     *
     * 项目预设主题未来随时可能新增、删减或彻底重构配色，除调色盘（theme 包）和设置模块（settings 包）外，
     * 严禁任何业务代码产生对具体预设主题的硬编码依赖。只有存在无法规避的底层框架级特殊原因（如序列化持久化），
     * 才能在受控范围内有限访问本字段。
     */
    public final ThemeType themeType;
    public final int primaryBg;
    public final int primaryText;
    public final int barBg;
    public final int cardBg;
    public final int navBarBg;
    public final int textSecondary;
    public final int textMuted;
    public final int divider;
    public final int accent;
    public final int accentSecondary;
    public final int surfaceBg;
    public final int dockBg; // 兼容别名 (同 navBarBg)
    public final int errorInfo;
    public final boolean isDark;

    // ==================== 4 套精心打磨的预设调色盘 ====================

    /**
     * 1. 羊皮纸 (PARCHMENT) - 经典典雅，暖色调护眼
     */
    public static final ThemePalette PARCHMENT = new ThemePalette(
            ThemeType.PARCHMENT,
            0xFFF4ECD8, // primaryBg
            0xFF2D241E, // primaryText
            0xFFE8DCBE, // barBg
            0xFFFAF6EC, // cardBg
            0xFFE4D5B4, // navBarBg
            0xFF736152, // textSecondary
            0xFF9E8B7C, // textMuted
            0x24422E1A, // divider
            0xFF8C5D3D, // accent
            0x1E8C5D3D, // accentSecondary
            0xFFEBE0C5, // surfaceBg
            0xFFB24C3D, // errorInfo (雅致陶土红)
            false
    );

    /**
     * 2. 纯白 (WHITE) - 现代极简天青，清爽通透
     */
    public static final ThemePalette WHITE = new ThemePalette(
            ThemeType.WHITE,
            0xFFF8FAFC, // primaryBg (柔和浅灰白背景，不刺眼)
            0xFF0F172A, // primaryText
            0xFFFFFFFF, // barBg
            0xFFFFFFFF, // cardBg
            0xFFFFFFFF, // navBarBg
            0xFF475569, // textSecondary
            0xFF94A3B8, // textMuted
            0xFFE2E8F0, // divider
            0xFF2563EB, // accent (天青蓝)
            0xFFEFF6FF, // accentSecondary
            0xFFF1F5F9, // surfaceBg
            0xFFDC2626, // errorInfo (清爽赤红)
            false
    );

    /**
     * 3. 暗夜 (NIGHT) - 舒适深色夜读，无炫光，层次分明
     */
    public static final ThemePalette NIGHT = new ThemePalette(
            ThemeType.NIGHT,
            0xFF0F1115, // primaryBg (深邃纯净夜空底色)
            0xFFE6EDF3, // primaryText
            0xFF14171C, // barBg
            0xFF181B20, // cardBg
            0xFF14171C, // navBarBg
            0xFF8B949E, // textSecondary
            0xFF545D68, // textMuted
            0x2AFFFFFF, // divider (16% 透亮精致边框)
            0xFF58A6FF, // accent (夜光星空冰蓝)
            0x26388BFD, // accentSecondary
            0xFF1F232B, // surfaceBg
            0xFFE06C75, // errorInfo (柔和浅珊瑚粉)
            true
    );

    /**
     * 4. 青草 (GREEN) - 苍翠玄竹，护眼温润
     */
    public static final ThemePalette GREEN = new ThemePalette(
            ThemeType.GREEN,
            0xFFEBF3EB, // primaryBg (柔润护眼草木绿底色)
            0xFF1A3D2B, // primaryText
            0xFFDCEADC, // barBg
            0xFFF4F8F4, // cardBg
            0xFFD5E4D5, // navBarBg
            0xFF476B55, // textSecondary
            0xFF739480, // textMuted
            0x201A3D2B, // divider
            0xFF2D8659, // accent (生机青翠绿)
            0x242D8659, // accentSecondary
            0xFFE0ECE0, // surfaceBg
            0xFFA84234, // errorInfo (温润红褐)
            false
    );

    public ThemePalette(@NonNull ThemeType themeType,
                        int primaryBg,
                        int primaryText,
                        int barBg,
                        int cardBg,
                        int navBarBg,
                        int textSecondary,
                        int textMuted,
                        int divider,
                        int accent,
                        int accentSecondary,
                        int surfaceBg,
                        int errorInfo,
                        boolean isDark) {
        this.themeType = themeType;
        this.primaryBg = primaryBg;
        this.primaryText = primaryText;
        this.barBg = barBg;
        this.cardBg = cardBg;
        this.navBarBg = navBarBg;
        this.textSecondary = textSecondary;
        this.textMuted = textMuted;
        this.divider = divider;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.surfaceBg = surfaceBg;
        this.dockBg = navBarBg;
        this.errorInfo = errorInfo;
        this.isDark = isDark;
    }

    public ThemePalette(@NonNull ThemeType themeType,
                        int primaryBg,
                        int primaryText,
                        int barBg,
                        int cardBg,
                        int navBarBg,
                        int textSecondary,
                        int textMuted,
                        int divider,
                        int accent,
                        int accentSecondary,
                        int surfaceBg,
                        boolean isDark) {
        this(themeType, primaryBg, primaryText, barBg, cardBg, navBarBg,
                textSecondary, textMuted, divider, accent, accentSecondary, surfaceBg,
                deriveErrorInfo(isDark), isDark);
    }

    /**
     * 简易重载构造器 (兼容旧代码)
     */
    public ThemePalette(@NonNull ThemeType themeType,
                        int primaryBg,
                        int primaryText,
                        int barBg,
                        int cardBg,
                        int textSecondary,
                        int divider,
                        int accent,
                        int dockBg,
                        boolean isDark) {
        this(themeType, primaryBg, primaryText, barBg, cardBg, dockBg,
             textSecondary,
             deriveTextMuted(primaryText, primaryBg),
             divider, accent,
             deriveAccentSecondary(accent, isDark),
             deriveSurfaceBg(primaryBg, isDark),
             isDark);
    }

    /**
     * 根据主要配色与可选的次要配色覆盖，构建自定义调色盘
     */
    public static ThemePalette forCustom(int primaryBg,
                                         int primaryText,
                                         int barBg,
                                         int cardBg,
                                         @Nullable Integer overrideTextSecondary,
                                         @Nullable Integer overrideDivider,
                                         @Nullable Integer overrideAccent) {
        return forCustom(primaryBg, primaryText, barBg, cardBg,
                overrideTextSecondary, null, overrideDivider, overrideAccent, null, null, null);
    }

    public static ThemePalette forCustom(int primaryBg,
                                         int primaryText,
                                         int barBg,
                                         int cardBg,
                                         @Nullable Integer overrideTextSecondary,
                                         @Nullable Integer overrideDivider,
                                         @Nullable Integer overrideAccent,
                                         @Nullable Integer overrideSurfaceBg,
                                         @Nullable Integer overrideNavBarBg) {
        return forCustom(primaryBg, primaryText, barBg, cardBg,
                overrideTextSecondary, null, overrideDivider, overrideAccent, null,
                overrideSurfaceBg, overrideNavBarBg);
    }

    public static ThemePalette forCustomDetailed(int primaryBg,
                                                 int primaryText,
                                                 int barBg,
                                                 int cardBg,
                                                 @Nullable Integer overrideTextSecondary,
                                                 @Nullable Integer overrideDivider,
                                                 @Nullable Integer overrideAccent,
                                                 @Nullable Integer overrideSurfaceBg,
                                                 @Nullable Integer overrideNavBarBg,
                                                 @Nullable Integer overrideTextMuted,
                                                 @Nullable Integer overrideAccentSecondary,
                                                 @Nullable Integer overrideErrorInfo) {
        return forCustom(primaryBg, primaryText, barBg, cardBg,
                overrideTextSecondary, overrideTextMuted, overrideDivider,
                overrideAccent, overrideAccentSecondary, overrideSurfaceBg, overrideNavBarBg, overrideErrorInfo);
    }

    /**
     * 全量可配置自定义调色盘
     */
    public static ThemePalette forCustom(int primaryBg,
                                         int primaryText,
                                         int barBg,
                                         int cardBg,
                                         @Nullable Integer overrideTextSecondary,
                                         @Nullable Integer overrideTextMuted,
                                         @Nullable Integer overrideDivider,
                                         @Nullable Integer overrideAccent,
                                         @Nullable Integer overrideAccentSecondary,
                                         @Nullable Integer overrideSurfaceBg,
                                         @Nullable Integer overrideNavBarBg,
                                         @Nullable Integer overrideErrorInfo) {
        boolean dark = calculateIsDark(primaryBg);

        int textSec = (overrideTextSecondary != null) ? overrideTextSecondary : deriveTextSecondary(primaryText, primaryBg);
        int textMut = (overrideTextMuted != null) ? overrideTextMuted : deriveTextMuted(primaryText, primaryBg);
        int div = (overrideDivider != null) ? overrideDivider : deriveDivider(primaryBg, dark);
        int acc = (overrideAccent != null) ? overrideAccent : deriveAccent(barBg, primaryText, dark);
        int accSec = (overrideAccentSecondary != null) ? overrideAccentSecondary : deriveAccentSecondary(acc, dark);
        int surface = (overrideSurfaceBg != null) ? overrideSurfaceBg : deriveSurfaceBg(primaryBg, dark);
        int navBar = (overrideNavBarBg != null) ? overrideNavBarBg : barBg;
        int error = (overrideErrorInfo != null) ? overrideErrorInfo : deriveErrorInfo(dark);

        return new ThemePalette(
                ThemeType.CUSTOM,
                primaryBg,
                primaryText,
                barBg,
                cardBg,
                navBar,
                textSec,
                textMut,
                div,
                acc,
                accSec,
                surface,
                error,
                dark
        );
    }

    public static ThemePalette forCustom(int primaryBg,
                                         int primaryText,
                                         int barBg,
                                         int cardBg,
                                         @Nullable Integer overrideTextSecondary,
                                         @Nullable Integer overrideTextMuted,
                                         @Nullable Integer overrideDivider,
                                         @Nullable Integer overrideAccent,
                                         @Nullable Integer overrideAccentSecondary,
                                         @Nullable Integer overrideSurfaceBg,
                                         @Nullable Integer overrideNavBarBg) {
        return forCustom(primaryBg, primaryText, barBg, cardBg,
                overrideTextSecondary, overrideTextMuted, overrideDivider,
                overrideAccent, overrideAccentSecondary, overrideSurfaceBg, overrideNavBarBg, null);
    }

    public static boolean calculateIsDark(int color) {
        double lum = (0.299 * red(color) + 0.587 * green(color) + 0.114 * blue(color)) / 255.0;
        return lum < 0.5;
    }

    /**
     * 根据背景色彩明度，计算最佳高对比度文字颜色（深字或浅字，符合 WCAG 规范）
     */
    public static int getContrastTextColor(int bgColor) {
        double lum = (0.299 * red(bgColor) + 0.587 * green(bgColor) + 0.114 * blue(bgColor)) / 255.0;
        return lum > 0.55 ? 0xFF111827 : 0xFFFFFFFF;
    }

    /**
     * 自动推测次要文本色彩：将主要文字色彩与主要背景按 65%:35% 进行色彩插值混合
     */
    public static int deriveTextSecondary(int textColor, int bgColor) {
        int r = (int) (red(textColor) * 0.65 + red(bgColor) * 0.35);
        int g = (int) (green(textColor) * 0.65 + green(bgColor) * 0.35);
        int b = (int) (blue(textColor) * 0.65 + blue(bgColor) * 0.35);
        return rgb(Math.min(255, Math.max(0, r)),
                   Math.min(255, Math.max(0, g)),
                   Math.min(255, Math.max(0, b)));
    }

    /**
     * 自动推测提示弱化文本色彩：主要文字色彩与主要背景按 40%:60% 进行插值
     */
    public static int deriveTextMuted(int textColor, int bgColor) {
        int r = (int) (red(textColor) * 0.40 + red(bgColor) * 0.60);
        int g = (int) (green(textColor) * 0.40 + green(bgColor) * 0.60);
        int b = (int) (blue(textColor) * 0.40 + blue(bgColor) * 0.60);
        return rgb(Math.min(255, Math.max(0, r)),
                   Math.min(255, Math.max(0, g)),
                   Math.min(255, Math.max(0, b)));
    }

    /**
     * 自动推测分割线与边框色彩
     */
    public static int deriveDivider(int bgColor, boolean isDark) {
        if (isDark) {
            return 0x2AFFFFFF; // 16% 柔白透光描边
        } else {
            int r = Math.max(0, red(bgColor) - 22);
            int g = Math.max(0, green(bgColor) - 22);
            int b = Math.max(0, blue(bgColor) - 22);
            return rgb(r, g, b);
        }
    }

    /**
     * 自动推测强调高亮色彩
     */
    public static int deriveAccent(int barBg, int textColor, boolean isDark) {
        if (isDark) {
            return 0xFF58A6FF; // 星空冰蓝
        } else {
            return 0xFF2563EB; // 经典天青蓝
        }
    }

    /**
     * 自动推测次强调/高亮底色
     */
    public static int deriveAccentSecondary(int accentColor, boolean isDark) {
        if (isDark) {
            return (0x26000000) | (accentColor & 0x00FFFFFF);
        } else {
            return 0xFFEFF6FF;
        }
    }

    /**
     * 自动推测微容器底色（用于说明条、微调色块框底色）
     */
    public static int deriveSurfaceBg(int primaryBg, boolean isDark) {
        if (isDark) {
            int r = Math.min(255, red(primaryBg) + 16);
            int g = Math.min(255, green(primaryBg) + 16);
            int b = Math.min(255, blue(primaryBg) + 22);
            return rgb(r, g, b);
        } else {
            int r = Math.max(0, red(primaryBg) - 10);
            int g = Math.max(0, green(primaryBg) - 10);
            int b = Math.max(0, blue(primaryBg) - 10);
            return rgb(r, g, b);
        }
    }

    /**
     * 自动推测报错信息文本与重试图标色彩
     */
    public static int deriveErrorInfo(boolean isDark) {
        return isDark ? 0xFFE06C75 : 0xFFC94A4A;
    }

    private static int red(int color) {
        return (color >> 16) & 0xFF;
    }

    private static int green(int color) {
        return (color >> 8) & 0xFF;
    }

    private static int blue(int color) {
        return color & 0xFF;
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /**
     * 按比例线性混合两个 ARGB 颜色（纯位运算实现，不依赖 android.graphics.Color）
     */
    public static int blendColors(int fromColor, int toColor, float ratio) {
        float clamped = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - clamped;
        int a = Math.round(((fromColor >>> 24) & 0xFF) * inv + ((toColor >>> 24) & 0xFF) * clamped);
        int r = Math.round(((fromColor >> 16) & 0xFF) * inv + ((toColor >> 16) & 0xFF) * clamped);
        int g = Math.round(((fromColor >> 8) & 0xFF) * inv + ((toColor >> 8) & 0xFF) * clamped);
        int b = Math.round((fromColor & 0xFF) * inv + (toColor & 0xFF) * clamped);
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /**
     * 获取系统默认调色盘
     */
    @NonNull
    public static ThemePalette getDefault() {
        return PARCHMENT;
    }

    /**
     * 获取阅读页默认调色盘
     */
    @NonNull
    public static ThemePalette getDefaultReader() {
        return PARCHMENT;
    }

    /**
     * 获取 App 界面默认调色盘
     */
    @NonNull
    public static ThemePalette getDefaultApp() {
        return PARCHMENT;
    }

    /**
     * 根据 ThemeType 获取内置预设对象
     */
    @NonNull
    public static ThemePalette fromPreset(@Nullable ThemeType type) {
        if (type == null) return getDefaultReader();
        switch (type) {
            case WHITE: return WHITE;
            case NIGHT: return NIGHT;
            case GREEN: return GREEN;
            case PARCHMENT:
            default:
                return getDefaultReader();
        }
    }
}
