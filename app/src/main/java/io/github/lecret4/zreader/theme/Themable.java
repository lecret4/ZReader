package io.github.lecret4.zreader.theme;

import androidx.annotation.NonNull;

/**
 * 可换色视图/控制器接入接口 (Themable)
 * 职责：
 * 1. 声明自身关心的配色作用域 (ThemeScope，如 APP 或 READER)；
 * 2. 接收 ThemeManager 分发的 ThemePalette 调色盘并执行涂色逻辑。
 */
public interface Themable {

    /**
     * 应用调色盘中的色彩到当前视图元素
     *
     * @param palette 当前作用域生效的调色盘对象
     */
    void applyTheme(@NonNull ThemePalette palette);

    /**
     * 返回当前视图/页面关心的主题作用域
     */
    @NonNull
    ThemeScope getThemeScope();
}
