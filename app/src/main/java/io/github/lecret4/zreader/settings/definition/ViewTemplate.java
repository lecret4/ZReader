package io.github.lecret4.zreader.settings.definition;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 设置项前端样式模板基类 (ViewTemplate)
 * <p>
 * 每个设置项的前端展示与交互均由模板统一承载。
 * 每一个 ViewType 均严格有一个与其对应的具体模板子类，保持数量与语义的一一映射。
 * 所有设置项的视图构建与模板绑定均集中在对应的 ViewTemplate.createView / applyTo 中实现。
 */
public abstract class ViewTemplate {

    public interface OnValueChangedListener {
        void onValueChanged(Object newValue);
    }

    /**
     * 获取当前模板对应的 ViewType 枚举
     *
     * @return 对应的 ViewType
     */
    public abstract ViewType getViewType();

    /**
     * 该模板是否自带外层卡片容器（若为 true，通用设置页将不再额外包裹 MaterialCardView 与外层内边距）
     */
    public boolean providesOwnCard() {
        return false;
    }

    /**
     * 将当前模板生成的视图调整为适合半屏/紧凑容器的紧凑样式。
     * 返回 true 表示该模板已自行完成完整的紧凑化适配，调用方无需再对其子节点执行通用缩放。
     */
    public boolean applyCompactStyle(@NonNull View view) {
        return false;
    }

    /**
     * 根据当前模板定义构建可直接展示在页面中的 View 视图
     *
     * @param context Android 上下文环境
     * @return 渲染出的 View 对象；若 context 为 null 返回 null
     */
    public abstract View createView(Context context);

    /**
     * 将当前模板中的信息与状态应用/绑定到已存在的 View 视图上
     *
     * @param targetView 目标 View 模板实例
     */
    public abstract void applyTo(View targetView);

    /**
     * 将当前生效的设置项值绑定至 View 控件中进行显示
     *
     * @param view 目标视图
     * @param value 当前生效的值
     */
    public void bindValue(View view, Object value) {
        // 默认空实现，由支持数值绑定的子类覆写
    }

    /**
     * 注册用户交互变更监听器。当用户操作该控件导致值改变时，回调 listener.onValueChanged(newValue)
     *
     * @param view 目标视图
     * @param listener 变更监听器
     */
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        // 默认空实现，由支持交互编辑的子类覆写
    }

    /**
     * 根据 {@link ViewStatus} 更新该设置项的视图状态（显示/置灰/隐藏/自定义状态）
     *
     * @param view 目标视图
     * @param status 目标状态
     */
    public void updateStatus(View view, ViewStatus status) {
        if (view == null) return;
        if (status == null) status = ViewStatus.NORMAL;
        switch (status) {
            case HIDDEN:
                view.setVisibility(View.GONE);
                break;
            case DISABLED:
                view.setVisibility(View.VISIBLE);
                updateAvailableState(view, false);
                break;
            case CUSTOM_1:
                updateCustom1State(view);
                break;
            case CUSTOM_2:
                updateCustom2State(view);
                break;
            case CUSTOM_3:
                updateCustom3State(view);
                break;
            case NORMAL:
            default:
                view.setVisibility(View.VISIBLE);
                updateAvailableState(view, true);
                break;
        }
    }

    /**
     * 自定义状态1钩子方法，供具体子类覆写定制。未覆写时默认等同于 NORMAL 状态。
     */
    protected void updateCustom1State(View view) {
        view.setVisibility(View.VISIBLE);
        updateAvailableState(view, true);
    }

    /**
     * 自定义状态2钩子方法，供具体子类覆写定制。未覆写时默认等同于 NORMAL 状态。
     */
    protected void updateCustom2State(View view) {
        view.setVisibility(View.VISIBLE);
        updateAvailableState(view, true);
    }

    /**
     * 自定义状态3钩子方法，供具体子类覆写定制。未覆写时默认等同于 NORMAL 状态。
     */
    protected void updateCustom3State(View view) {
        view.setVisibility(View.VISIBLE);
        updateAvailableState(view, true);
    }

    /**
     * 更新该项的可用性状态。
     * 由各个 ViewTemplate 自由定义不可用时的视觉与交互表现形式（例如置灰半透明、禁用输入、禁用点击，或收起隐藏等）。
     * 控制器层仅负责调度此方法，不应在控制器中手动干预视图的具体样式与属性。
     *
     * @param view 目标视图
     * @param isAvailable 当前设置项是否可用（依赖规则全部满足为 true，任一不满足为 false）
     */
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        view.setEnabled(isAvailable);
        view.setClickable(isAvailable);

        View input = view.findViewWithTag("input");
        if (input != null) input.setEnabled(isAvailable);

        View sw = view.findViewWithTag("switch");
        if (sw != null) sw.setEnabled(isAvailable);

        View toggleGroup = view.findViewWithTag("toggle_group");
        if (toggleGroup != null) toggleGroup.setEnabled(isAvailable);

        View slider = view.findViewWithTag("slider");
        if (slider != null) slider.setEnabled(isAvailable);

        View btnAction = view.findViewWithTag("btn_action");
        if (btnAction != null) btnAction.setEnabled(isAvailable);

        View resetBtn = view.findViewWithTag("reset");
        if (resetBtn != null) resetBtn.setEnabled(isAvailable);
    }

    /**
     * 兼容别名方法，等价于 updateAvailableState(view, enabled)
     */
    public void setEnabled(View view, boolean enabled) {
        updateAvailableState(view, enabled);
    }

    /**
     * 兼容别名方法，等价于 updateAvailableState(view, isAvailable)
     */
    public void setAvailable(View view, boolean isAvailable) {
        updateAvailableState(view, isAvailable);
    }

    @NonNull
    public static ColorStateList resolveScopeHighlightColorStateList(@Nullable SettingScope scope, @NonNull ThemePalette palette) {
        return ColorStateList.valueOf(resolveScopeHighlightColor(scope, palette));
    }

    public static int resolveScopeHighlightColor(@Nullable SettingScope scope, @NonNull ThemePalette palette) {
        if (scope == SettingScope.SHELF) {
            return palette.isDark ? 0xFF58A6FF : 0xFF2563EB;
        }
        if (scope == SettingScope.WORK_INFO) {
            return palette.isDark ? 0xFFA78BFA : 0xFF7C3AED;
        }
        return palette.isDark ? 0xFFFB923C : 0xFFEA580C;
    }

    /**
     * 在执行重置或作用域切换前清理视图内部焦点并收起软键盘；
     * 若 {@code suppressFocusCommit} 为 true，则抑制本次失焦触发提交，防止旧输入内容回写。
     */
    public static void clearFocusAndHideIme(@Nullable View view, boolean suppressFocusCommit) {
        if (view == null) return;
        View focused = view.findFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager) focused.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
        if (suppressFocusCommit) {
            focused.setTag(R.id.tag_suppress_focus_commit, Boolean.TRUE);
        }
        try {
            focused.clearFocus();
        } finally {
            if (suppressFocusCommit) {
                focused.setTag(R.id.tag_suppress_focus_commit, null);
            }
        }
    }

    /**
     * 更新该项的定制高亮状态与重置按钮行为
     *
     * @param view 目标视图
     * @param isCustomized 当前生效范围是否定制了该项
     * @param scope 当前生效范围 (GLOBAL / SHELF / SINGLE_BOOK / WORK_INFO)
     * @param onResetClicked 点击重置按钮时的回调
     */
    public void updateCustomizedState(View view, boolean isCustomized, SettingScope scope, Runnable onResetClicked) {
        if (view == null) return;
        TextView tvTitle = view.findViewWithTag("title");
        ImageView btnReset = view.findViewWithTag("reset");
        ThemePalette palette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();

        if (scope == SettingScope.GLOBAL || scope == null || !isCustomized) {
            if (tvTitle != null) {
                tvTitle.setTextColor(palette.primaryText);
            }
            if (btnReset != null) {
                btnReset.setVisibility(View.GONE);
                btnReset.setClickable(false);
                btnReset.setOnClickListener(null);
            }
        } else {
            int highlightColor = resolveScopeHighlightColor(scope, palette);
            if (tvTitle != null) {
                tvTitle.setTextColor(highlightColor);
            }
            if (btnReset != null) {
                btnReset.setVisibility(View.VISIBLE);
                btnReset.setClickable(true);
                btnReset.setImageTintList(ColorStateList.valueOf(highlightColor));
                btnReset.setOnClickListener(v -> {
                    clearFocusAndHideIme(view, true);
                    if (onResetClicked != null) {
                        onResetClicked.run();
                    }
                });
            }
        }
    }

    /**
     * 响应 App 主题换色刷新
     *
     * @param view 目标视图
     * @param palette 主题调色板
     */
    public void applyTheme(View view, ThemePalette palette) {
        // 默认空实现，由需要深度主题联动的子类覆写
    }

    /**
     * 构建具有圆角遮罩的 Material 水波纹触摸背景 (RippleDrawable)。
     * 避免系统默认 list_selector 产生高对比度或橙色尖角色块，提供优雅精致的点击与长按反馈。
     *
     * @param context 上下文
     * @param palette 当前调色板
     * @param cornerRadiusDp 圆角大小 (dp)
     * @return 适用于条目整行交互的 RippleDrawable
     */
    public static Drawable createItemRippleDrawable(@NonNull Context context, @Nullable ThemePalette palette, float cornerRadiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        int cornerRadiusPx = (int) (cornerRadiusDp * density);

        int baseColor = (palette != null)
                ? (palette.isDark ? Color.WHITE : palette.primaryText)
                : Color.BLACK;

        // 遵循 Material Design 规范的状态色阶，提供清晰舒适的触觉视觉反馈
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_pressed },
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_hovered },
                new int[] {}
        };

        int[] colors = new int[] {
                ColorUtils.setAlphaComponent(baseColor, palette != null && palette.isDark ? 0x40 : 0x30),
                ColorUtils.setAlphaComponent(baseColor, 0x24),
                ColorUtils.setAlphaComponent(baseColor, 0x14),
                ColorUtils.setAlphaComponent(baseColor, 0x20)
        };

        ColorStateList colorStateList = new ColorStateList(states, colors);

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(cornerRadiusPx);

        return new RippleDrawable(colorStateList, null, mask);
    }

    /**
     * 构建圆形遮罩的小图标水波纹触摸背景 (RippleDrawable)。
     * 适用于重置按钮等小型圆形操作图标。
     *
     * @param context 上下文
     * @param palette 当前调色板
     * @return 圆形操作图标水波纹 Drawable
     */
    public static Drawable createIconRippleDrawable(@NonNull Context context, @Nullable ThemePalette palette) {
        int baseColor = (palette != null)
                ? (palette.isDark ? Color.WHITE : palette.primaryText)
                : Color.BLACK;

        int[][] states = new int[][] {
                new int[] { android.R.attr.state_pressed },
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_hovered },
                new int[] {}
        };

        int[] colors = new int[] {
                ColorUtils.setAlphaComponent(baseColor, palette != null && palette.isDark ? 0x48 : 0x36),
                ColorUtils.setAlphaComponent(baseColor, 0x28),
                ColorUtils.setAlphaComponent(baseColor, 0x18),
                ColorUtils.setAlphaComponent(baseColor, 0x28)
        };

        ColorStateList colorStateList = new ColorStateList(states, colors);

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);

        return new RippleDrawable(colorStateList, null, mask);
    }
}
