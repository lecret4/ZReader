package io.github.lecret4.zreader.settings.definition;

/**
 * 设置项前端视图状态枚举
 * <p>
 * 表示该设置项在当前依赖条件或全局状态下的显示与可用形式：
 * <ul>
 *     <li>{@link #NORMAL}：正常显示且可用</li>
 *     <li>{@link #DISABLED}：不可用（置灰且禁用交互）</li>
 *     <li>{@link #HIDDEN}：不可见（View.GONE）</li>
 *     <li>{@link #CUSTOM_1}：自定义状态1（由各 ViewTemplate 子类自由发挥，未重载时等价于 NORMAL）</li>
 *     <li>{@link #CUSTOM_2}：自定义状态2（由各 ViewTemplate 子类自由发挥，未重载时等价于 NORMAL）</li>
 *     <li>{@link #CUSTOM_3}：自定义状态3（由各 ViewTemplate 子类自由发挥，未重载时等价于 NORMAL）</li>
 * </ul>
 */
public enum ViewStatus {
    /** 正常显示且可用 */
    NORMAL,
    /** 不可用（置灰、禁用交互） */
    DISABLED,
    /** 隐藏（View.GONE） */
    HIDDEN,
    /** 自定义状态1 */
    CUSTOM_1,
    /** 自定义状态2 */
    CUSTOM_2,
    /** 自定义状态3 */
    CUSTOM_3;

    public boolean isNormal() {
        return this == NORMAL;
    }

    public boolean isDisabled() {
        return this == DISABLED;
    }

    public boolean isHidden() {
        return this == HIDDEN;
    }
}
