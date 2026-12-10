package io.github.lecret4.zreader.theme;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import io.github.lecret4.zreader.settings.SettingManager;

/**
 * 阅读器主题与系统状态栏自适应辅助工具 (ReaderThemeHelper)
 * 隶属于 io.github.lecret4.zreader.theme 包。
 */
public final class ReaderThemeHelper {

    private ReaderThemeHelper() {}

    /**
     * 独立控制状态栏与导航栏的显隐
     */
    public static void updateSystemBars(Activity activity, boolean hideStatusBar, boolean hideNavBar, boolean isOverlayVisible) {
        if (activity == null || activity.getWindow() == null) return;
        Window window = activity.getWindow();
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, window.getDecorView());

        if (isOverlayVisible) {
            // 控制面板处于唤出状态，临时展示所有系统栏
            controller.show(WindowInsetsCompat.Type.systemBars());
        } else {
            // 正文阅读状态：根据独立设置分别隐藏/显示状态栏与导航栏
            if (hideStatusBar) {
                controller.hide(WindowInsetsCompat.Type.statusBars());
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars());
            }

            if (hideNavBar) {
                controller.hide(WindowInsetsCompat.Type.navigationBars());
            } else {
                controller.show(WindowInsetsCompat.Type.navigationBars());
            }

            if (hideStatusBar || hideNavBar) {
                controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    /**
     * 根据是否处于沉浸模式和控制栏是否可见动态控制系统栏状态（兼容历史接口）
     */
    public static void updateSystemBarsForImmersive(Activity activity, boolean isImmersive, boolean isOverlayVisible) {
        updateSystemBars(activity, isImmersive, isImmersive, isOverlayVisible);
    }

    /**
     * 全量应用阅读器主题样式 (基于统一调色盘)
     */
    public static void applyThemeStyling(Activity activity,
                                         SettingManager settings,
                                         View rootLayout,
                                         ReaderThemePalette palette,
                                         boolean transparentStatusBar,
                                         @Nullable Boolean lightStatusBarOverride) {
        if (activity == null || settings == null || palette == null) return;
        Window window = activity.getWindow();
        if (window == null) return;

        // 确保布局延伸至异形屏/挖孔短边，杜绝隐藏状态栏时由于Letterbox出现黑色空缺
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(lp);
            }
        }

        // 底层 Window 与 DecorView 填充背景纸张色，确保视图延伸时绝无黑色背景
        window.setBackgroundDrawable(new ColorDrawable(palette.paperBase));
        if (window.getDecorView() != null) {
            window.getDecorView().setBackgroundColor(palette.paperBase);
        }

        if (rootLayout != null) {
            rootLayout.setBackgroundColor(palette.paperBase);
        }

        applySystemBarColors(activity, palette, transparentStatusBar, lightStatusBarOverride);
    }

    /**
     * 强制应用阅读器系统状态栏与底部导航栏配色（防止呼出控制栏/抽屉/弹窗后导航栏恢复系统默认色）
     */
    public static void applySystemBarColors(Activity activity,
                                            ReaderThemePalette palette,
                                            boolean transparentStatusBar,
                                            @Nullable Boolean lightStatusBarOverride) {
        if (activity == null || palette == null) return;
        Window window = activity.getWindow();
        if (window == null) return;

        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }

        window.setStatusBarColor(transparentStatusBar ? Color.TRANSPARENT : palette.barBg);
        window.setNavigationBarColor(palette.dockBg);

        View decorView = window.getDecorView();
        if (decorView != null) {
            WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, decorView);
            boolean lightStatusBars = transparentStatusBar
                    ? ((lightStatusBarOverride != null) ? lightStatusBarOverride : !palette.isDark)
                    : !ThemePalette.calculateIsDark(palette.barBg);
            controller.setAppearanceLightStatusBars(lightStatusBars);
            controller.setAppearanceLightNavigationBars(!ThemePalette.calculateIsDark(palette.dockBg));
        }
    }
}
