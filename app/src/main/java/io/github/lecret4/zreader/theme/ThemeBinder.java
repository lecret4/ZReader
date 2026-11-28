package io.github.lecret4.zreader.theme;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import io.github.lecret4.zreader.R;

/**
 * 视图批量涂色辅助工具 (ThemeBinder)
 * 为 Themable 视图提供简明易读的单行链式/批量绑定能力，极大减少样板代码，杜绝漏网之鱼。
 */
public final class ThemeBinder {

    private ThemeBinder() {}

    /**
     * 批量设置视图背景色
     */
    public static void bindBackground(int color, View... views) {
        if (views == null) return;
        for (View v : views) {
            if (v != null) {
                v.setBackgroundColor(color);
            }
        }
    }

    /**
     * 批量设置 TextView 文字颜色
     */
    public static void bindTextColor(int color, TextView... textViews) {
        if (textViews == null) return;
        for (TextView tv : textViews) {
            if (tv != null) {
                tv.setTextColor(color);
            }
        }
    }

    /**
     * 批量设置 EditText 提示文本颜色
     */
    public static void bindHintTextColor(int color, EditText... editTexts) {
        if (editTexts == null) return;
        for (EditText et : editTexts) {
            if (et != null) {
                et.setHintTextColor(color);
            }
        }
    }

    /**
     * 批量设置 MaterialCardView 卡片底色
     */
    public static void bindCardBackground(int color, MaterialCardView... cards) {
        if (cards == null) return;
        for (MaterialCardView card : cards) {
            if (card != null) {
                card.setCardBackgroundColor(color);
            }
        }
    }

    /**
     * 批量设置 MaterialCardView 卡片底色 (接收通用 View 参数)
     */
    public static void bindCardBackground(int color, View... cards) {
        if (cards == null) return;
        for (View card : cards) {
            if (card instanceof MaterialCardView) {
                ((MaterialCardView) card).setCardBackgroundColor(color);
            }
        }
    }

    /**
     * 批量设置 MaterialCardView 卡片描边颜色与宽度
     */
    public static void bindCardStroke(int strokeColor, int strokeWidthPx, View... cards) {
        if (cards == null) return;
        for (View card : cards) {
            if (card instanceof MaterialCardView) {
                MaterialCardView c = (MaterialCardView) card;
                c.setStrokeColor(strokeColor);
                c.setStrokeWidth(strokeWidthPx);
            }
        }
    }

    /**
     * 批量设置卡片底色与描边
     */
    public static void bindCard(int bgColor, int strokeColor, View... cards) {
        if (cards == null) return;
        for (View card : cards) {
            if (card instanceof MaterialCardView) {
                MaterialCardView c = (MaterialCardView) card;
                c.setCardBackgroundColor(bgColor);
                c.setStrokeColor(strokeColor);
            }
        }
    }

    /**
     * 单个卡片设置底色与描边
     */
    public static void bindCard(View card, int bgColor, int strokeColor) {
        if (card instanceof MaterialCardView) {
            MaterialCardView c = (MaterialCardView) card;
            c.setCardBackgroundColor(bgColor);
            c.setStrokeColor(strokeColor);
        }
    }

    /**
     * 批量设置 ImageView / ImageButton 图标着色
     */
    public static void bindIconTint(int color, ImageView... imageViews) {
        if (imageViews == null) return;
        for (ImageView iv : imageViews) {
            if (iv != null) {
                iv.setImageTintList(ColorStateList.valueOf(color));
            }
        }
    }

    public static void bindImageButtonTint(int color, ImageButton... imageButtons) {
        if (imageButtons == null) return;
        for (ImageButton btn : imageButtons) {
            if (btn != null) {
                btn.setImageTintList(ColorStateList.valueOf(color));
            }
        }
    }

    /**
     * 批量设置 MaterialButton 文本与图标着色
     */
    public static void bindButtonTextColor(int color, MaterialButton... buttons) {
        if (buttons == null) return;
        for (MaterialButton btn : buttons) {
            if (btn != null) {
                btn.setTextColor(color);
                btn.setIconTint(ColorStateList.valueOf(color));
            }
        }
    }

    public static void bindButtonStroke(int color, MaterialButton... buttons) {
        if (buttons == null) return;
        for (MaterialButton btn : buttons) {
            if (btn != null) {
                btn.setStrokeColor(ColorStateList.valueOf(color));
            }
        }
    }

    /**
     * 批量设置分割线颜色
     */
    public static void bindDivider(int color, View... dividers) {
        if (dividers == null) return;
        for (View d : dividers) {
            if (d != null) {
                d.setBackgroundColor(color);
            }
        }
    }

    /**
     * 应用系统状态栏与虚拟导航栏颜色及深浅字模式
     */
    public static void bindSystemBars(@Nullable Activity activity, @NonNull ThemePalette palette) {
        if (activity == null || palette == null) return;
        applySystemBars(activity, palette.barBg, palette.navBarBg, palette.isDark);
    }

    public static void applySystemBars(@Nullable Activity activity, int statusBarColor, int navBarColor, boolean isDark) {
        if (activity == null || activity.getWindow() == null) return;
        Window window = activity.getWindow();
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, window.getDecorView());

        controller.setAppearanceLightStatusBars(!isDark);
        controller.setAppearanceLightNavigationBars(!ThemePalette.calculateIsDark(navBarColor));

        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }

        window.setStatusBarColor(statusBarColor);
        window.setNavigationBarColor(navBarColor);
    }

    /**
     * 为弹窗/底部抽屉 Window 应用底部系统导航栏配色，防止呼出弹窗时导航栏恢复默认颜色
     */
    public static void applyDialogSystemBars(@Nullable Window window, int navBarColor) {
        if (window == null) return;
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }
        window.setNavigationBarColor(navBarColor);

        View decorView = window.getDecorView();
        if (decorView != null) {
            WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, decorView);
            controller.setAppearanceLightNavigationBars(!ThemePalette.calculateIsDark(navBarColor));
        }
    }

    /**
     * 深度绑定配置生效范围卡片（包含切换按钮组、说明框、书架/单本横幅及所有子元素）
     */
    public static void bindScopeSection(@Nullable View scopeCard, @NonNull ThemePalette palette) {
        if (scopeCard == null || palette == null) return;
        Context ctx = scopeCard.getContext();

        // 1. 卡片本身
        bindCard(scopeCard, palette.cardBg, palette.divider);

        // 2. 标题 "配置生效范围"
        TextView tvTitle = scopeCard.findViewById(R.id.tv_title_scope_category);
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.textSecondary);
        }

        // 3. 模式切换按钮组
        MaterialButtonToggleGroup toggleGroup = findChildViewOfType(scopeCard, MaterialButtonToggleGroup.class);
        if (toggleGroup != null) {
            bindScopeToggleGroup(toggleGroup, palette);
        }

        // 4. 全局模式说明文本框
        int[] descIds = new int[]{
                R.id.tv_global_desc
        };
        for (int id : descIds) {
            TextView tvDesc = scopeCard.findViewById(id);
            if (tvDesc != null) {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(palette.surfaceBg);
                gd.setCornerRadius(dpToPx(ctx, 8));
                gd.setStroke(dpToPx(ctx, 1), palette.divider);
                tvDesc.setBackground(gd);
                tvDesc.setTextColor(palette.textSecondary);
            }
        }

        // 5. 书架模式与单本模式横幅
        int[] bannerIds = new int[]{
                R.id.layout_shelf_banner,
                R.id.layout_single_book_banner
        };
        for (int id : bannerIds) {
            View banner = scopeCard.findViewById(id);
            if (banner != null) {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(palette.surfaceBg);
                gd.setCornerRadius(dpToPx(ctx, 8));
                gd.setStroke(dpToPx(ctx, 1), palette.divider);
                banner.setBackground(gd);
                bindViewHierarchy(banner, palette);
            }
        }

        // 6. 横幅内文字
        int[] bannerTextPrimaryIds = new int[]{
                R.id.tv_shelf_name,
                R.id.tv_single_book_name
        };
        for (int id : bannerTextPrimaryIds) {
            TextView tv = scopeCard.findViewById(id);
            if (tv != null) tv.setTextColor(palette.primaryText);
        }

        View tvShelfHint = scopeCard.findViewById(R.id.tv_shelf_hint);
        if (tvShelfHint instanceof TextView) {
            ((TextView) tvShelfHint).setTextColor(palette.textSecondary);
        }

        // 7. 横幅内操作按钮
        int[] actionAccentBtnIds = new int[]{
                R.id.btn_change_shelf
        };
        for (int id : actionAccentBtnIds) {
            MaterialButton btn = scopeCard.findViewById(id);
            if (btn != null) btn.setTextColor(palette.accent);
        }

        int[] restoreBtnIds = new int[]{
                R.id.btn_restore_shelf_to_global,
                R.id.btn_restore_all_to_global
        };
        for (int id : restoreBtnIds) {
            MaterialButton btn = scopeCard.findViewById(id);
            if (btn != null) {
                btn.setTextColor(palette.textSecondary);
                btn.setIconTint(ColorStateList.valueOf(palette.textSecondary));
                btn.setStrokeColor(ColorStateList.valueOf(palette.divider));
            }
        }
    }

    /**
     * 绑定分段选择按钮组（MaterialButtonToggleGroup）
     */
    public static void bindScopeToggleGroup(@Nullable MaterialButtonToggleGroup group, @NonNull ThemePalette palette) {
        if (group == null || palette == null) return;
        int checkedBg = palette.accent;
        int uncheckBg = palette.surfaceBg;
        int checkedStroke = palette.accent;
        int uncheckStroke = palette.divider;
        int checkedText = ThemePalette.getContrastTextColor(palette.accent);
        int uncheckText = palette.textSecondary;

        ColorStateList bgStates = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{checkedBg, uncheckBg}
        );

        ColorStateList strokeStates = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{checkedStroke, uncheckStroke}
        );

        ColorStateList textStates = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{checkedText, uncheckText}
        );

        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof MaterialButton) {
                MaterialButton btn = (MaterialButton) child;
                btn.setBackgroundTintList(bgStates);
                btn.setStrokeColor(strokeStates);
                btn.setTextColor(textStates);
            }
        }
    }

    /**
     * 绑定预设色块卡片（羊皮纸、纯白、暗夜、青草、自定义）
     */
    public static void bindPresetSwatches(@NonNull ThemeType activeTheme,
                                          @NonNull ThemePalette currentPalette,
                                          @Nullable MaterialCardView parchment,
                                          @Nullable MaterialCardView white,
                                          @Nullable MaterialCardView night,
                                          @Nullable MaterialCardView green,
                                          @Nullable MaterialCardView custom) {
        if (currentPalette == null) return;
        Context ctx = (parchment != null) ? parchment.getContext() : (custom != null ? custom.getContext() : null);
        int activeWidth = dpToPx(ctx, 3);
        int inactiveWidth = dpToPx(ctx, 1);

        if (parchment != null) {
            parchment.setCardBackgroundColor(ThemePalette.PARCHMENT.primaryBg);
            parchment.setStrokeWidth(activeTheme == ThemeType.PARCHMENT ? activeWidth : 0);
            parchment.setStrokeColor(activeTheme == ThemeType.PARCHMENT ? currentPalette.accent : Color.TRANSPARENT);
            TextView tv = findChildTextView(parchment);
            if (tv != null) tv.setTextColor(ThemePalette.PARCHMENT.primaryText);
        }

        if (white != null) {
            white.setCardBackgroundColor(ThemePalette.WHITE.primaryBg);
            white.setStrokeWidth(activeTheme == ThemeType.WHITE ? activeWidth : inactiveWidth);
            white.setStrokeColor(activeTheme == ThemeType.WHITE ? currentPalette.accent : currentPalette.divider);
            TextView tv = findChildTextView(white);
            if (tv != null) tv.setTextColor(ThemePalette.WHITE.primaryText);
        }

        if (night != null) {
            night.setCardBackgroundColor(ThemePalette.NIGHT.primaryBg);
            night.setStrokeWidth(activeTheme == ThemeType.NIGHT ? activeWidth : inactiveWidth);
            night.setStrokeColor(activeTheme == ThemeType.NIGHT ? currentPalette.accent : currentPalette.divider);
            TextView tv = findChildTextView(night);
            if (tv != null) tv.setTextColor(ThemePalette.NIGHT.primaryText);
        }

        if (green != null) {
            green.setCardBackgroundColor(ThemePalette.GREEN.primaryBg);
            green.setStrokeWidth(activeTheme == ThemeType.GREEN ? activeWidth : inactiveWidth);
            green.setStrokeColor(activeTheme == ThemeType.GREEN ? currentPalette.accent : currentPalette.divider);
            TextView tv = findChildTextView(green);
            if (tv != null) tv.setTextColor(ThemePalette.GREEN.primaryText);
        }

        if (custom != null) {
            custom.setCardBackgroundColor(currentPalette.surfaceBg);
            custom.setStrokeWidth(activeTheme == ThemeType.CUSTOM ? activeWidth : inactiveWidth);
            custom.setStrokeColor(activeTheme == ThemeType.CUSTOM ? currentPalette.accent : currentPalette.divider);
            TextView tv = findChildTextView(custom);
            if (tv != null) tv.setTextColor(currentPalette.primaryText);
        }
    }

    /**
     * 绑定微调色块面板内部所有拾色器标签与十六进制文字
     */
    public static void bindMicroTunePickers(@Nullable View container, @NonNull ThemePalette palette) {
        if (container == null || palette == null) return;
        container.setBackgroundColor(palette.surfaceBg);

        if (container instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) container;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup) {
                    bindMicroTuneItem((ViewGroup) child, palette);
                } else if (child instanceof TextView) {
                    TextView tv = (TextView) child;
                    if (tv.getId() != View.NO_ID) {
                        String name = tv.getResources().getResourceEntryName(tv.getId());
                        if (name.startsWith("tv_hex_") || name.startsWith("tv_toggle_") || name.contains("title_custom")) {
                            tv.setTextColor(palette.textSecondary);
                            continue;
                        }
                    }
                    tv.setTextColor(palette.textSecondary);
                } else if (child instanceof ImageView) {
                    ((ImageView) child).setImageTintList(ColorStateList.valueOf(palette.textSecondary));
                }
            }
        }
    }

    private static void bindMicroTuneItem(@NonNull ViewGroup item, @NonNull ThemePalette palette) {
        boolean hasCircle = false;
        TextView titleTv = null;
        TextView hexTv = null;

        for (int i = 0; i < item.getChildCount(); i++) {
            View child = item.getChildAt(i);
            if (child.getId() != View.NO_ID) {
                String name = child.getResources().getResourceEntryName(child.getId());
                if (name.startsWith("view_preview_")) {
                    hasCircle = true;
                } else if (name.startsWith("tv_hex_")) {
                    hexTv = (TextView) child;
                }
            }
            if (child instanceof TextView && child != hexTv && titleTv == null) {
                titleTv = (TextView) child;
            }
            if (child instanceof ViewGroup) {
                bindMicroTuneItem((ViewGroup) child, palette);
            }
        }

        if (hasCircle) {
            if (titleTv != null) titleTv.setTextColor(palette.primaryText);
            if (hexTv != null) hexTv.setTextColor(palette.textSecondary);
        } else {
            for (int i = 0; i < item.getChildCount(); i++) {
                View child = item.getChildAt(i);
                if (child instanceof TextView) {
                    TextView tv = (TextView) child;
                    if (tv.getId() != View.NO_ID && tv.getResources().getResourceEntryName(tv.getId()).startsWith("tv_hex_")) {
                        tv.setTextColor(palette.textSecondary);
                    } else if (tv.getId() != View.NO_ID && tv.getResources().getResourceEntryName(tv.getId()).startsWith("tv_toggle_")) {
                        tv.setTextColor(palette.textSecondary);
                    } else {
                        tv.setTextColor(palette.primaryText);
                    }
                } else if (child instanceof ImageView) {
                    ((ImageView) child).setImageTintList(ColorStateList.valueOf(palette.textSecondary));
                }
            }
        }
    }

    /**
     * 递归绑定通用卡片或视图层级（绝无漏网之鱼）
     */
    public static void bindViewHierarchy(@Nullable View root, @NonNull ThemePalette palette) {
        if (root == null || palette == null) return;

        if (root instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) root;
            if (card.getId() != View.NO_ID) {
                String name = card.getResources().getResourceEntryName(card.getId());
                if (name.startsWith("swatch_")) {
                    return; // 预设卡片由专属方法处理
                }
            }
            card.setCardBackgroundColor(palette.cardBg);
            card.setStrokeColor(palette.divider);
        }

        if (root instanceof SwitchMaterial) {
            bindSwitch((SwitchMaterial) root, palette.accent);
            return;
        }

        if (root instanceof EditText) {
            EditText et = (EditText) root;
            et.setTextColor(palette.primaryText);
            et.setHintTextColor(palette.textMuted);
            return;
        }

        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            int count = group.getChildCount();
            int maxDividerPx = dpToPx(root.getContext(), 3);

            for (int i = 0; i < count; i++) {
                View child = group.getChildAt(i);

                // 检查是否为分割线 View
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                if (!(child instanceof ViewGroup) && lp != null) {
                    boolean isHorizontal = (lp.height > 0 && lp.height <= maxDividerPx && lp.width == ViewGroup.LayoutParams.MATCH_PARENT);
                    boolean isVertical = (lp.width > 0 && lp.width <= maxDividerPx && lp.height == ViewGroup.LayoutParams.MATCH_PARENT);
                    if (isHorizontal || isVertical) {
                        child.setBackgroundColor(palette.divider);
                        continue;
                    }
                }

                if (child instanceof TextView) {
                    TextView tv = (TextView) child;
                    if (tv.getId() != View.NO_ID) {
                        if (tv.getId() == R.id.tv_title_scope_category) {
                            tv.setTextColor(palette.textSecondary);
                            continue;
                        }
                        String name = tv.getResources().getResourceEntryName(tv.getId());
                        if (name.startsWith("tv_hex_") || name.startsWith("tv_desc_") || name.contains("subtitle") || name.contains("hint")) {
                            tv.setTextColor(palette.textSecondary);
                            continue;
                        }
                        if (name.startsWith("tv_title_") || name.contains("title") || name.startsWith("tv_val_")) {
                            tv.setTextColor(palette.primaryText);
                            continue;
                        }
                    }
                    if (tv.getTypeface() != null && tv.getTypeface().isBold()) {
                        tv.setTextColor(palette.primaryText);
                    } else if (tv.getTextSize() >= 14 * tv.getContext().getResources().getDisplayMetrics().density) {
                        tv.setTextColor(palette.primaryText);
                    } else {
                        tv.setTextColor(palette.textSecondary);
                    }
                } else if (child instanceof ImageView) {
                    ImageView iv = (ImageView) child;
                    if (iv.getId() != View.NO_ID) {
                        String name = iv.getResources().getResourceEntryName(iv.getId());
                        if (name.startsWith("view_preview_")) continue;
                    }
                    iv.setImageTintList(ColorStateList.valueOf(palette.textMuted));
                } else {
                    bindViewHierarchy(child, palette);
                }
            }
        }
    }

    /**
     * 批量设置 Switch 开关着色
     */
    public static void bindSwitches(int accentColor, View... views) {
        if (views == null) return;
        for (View v : views) {
            if (v instanceof SwitchMaterial) {
                bindSwitch((SwitchMaterial) v, accentColor);
            }
        }
    }

    public static void bindSwitch(@Nullable SwitchMaterial switchView, int activeColor) {
        if (switchView == null) return;
        ColorStateList thumbTint = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{activeColor, 0xFFB0B0B0}
        );
        ColorStateList trackTint = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{(activeColor & 0x00FFFFFF) | 0x70000000, 0x30888888}
        );
        switchView.setThumbTintList(thumbTint);
        switchView.setTrackTintList(trackTint);
    }

    private static TextView findChildTextView(@NonNull ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c instanceof TextView) return (TextView) c;
            if (c instanceof ViewGroup) {
                TextView t = findChildTextView((ViewGroup) c);
                if (t != null) return t;
            }
        }
        return null;
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static <T extends View> T findChildViewOfType(@NonNull View root, @NonNull Class<T> clazz) {
        if (clazz.isInstance(root)) return (T) root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = findChildViewOfType(group.getChildAt(i), clazz);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static int dpToPx(@Nullable Context context, int dp) {
        if (context == null) return dp;
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
