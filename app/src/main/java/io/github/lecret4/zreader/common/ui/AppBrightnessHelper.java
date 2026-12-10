package io.github.lecret4.zreader.common.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inspector.WindowInspector;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;

import java.util.List;

/**
 * 全应用软件压暗亮度管理助手 (AppBrightnessHelper)
 * 职责：
 * 1. 读取全局亮度设置（0.0f ~ 100.0f，默认 100.0f 表示完全无遮罩层）；
 * 2. 通过全屏半透明纯黑软件遮罩层（Extra Dim）压暗所有 Activity、Dialog 与 PopupWindow，
 *    不修改系统或窗口硬件亮度，从而支持在夜晚把画面压暗到系统最低硬件亮度以下；
 * 3. 在 100% 时完全隐藏遮罩与图层滤镜，做到零额外绘制开销。
 */
public final class AppBrightnessHelper {

    public static final float DEFAULT_BRIGHTNESS = 100.0f;
    public static final float MAX_OVERLAY_ALPHA = 0.85f;
    private static final float OVERLAY_TRANSLATION_Z = 100_000.0f;

    private AppBrightnessHelper() {
    }

    public static float getConfiguredBrightness(@NonNull Context context) {
        SettingManager sm = SettingManager.getInstance(context);
        if (sm == null) {
            return DEFAULT_BRIGHTNESS;
        }
        Float val = sm.get(SettingKey.APP_BRIGHTNESS, Float.class, SettingContext.global(), DEFAULT_BRIGHTNESS);
        if (val == null || !Float.isFinite(val) || val < 0.0f) {
            return DEFAULT_BRIGHTNESS;
        }
        return Math.max(0.0f, Math.min(100.0f, val));
    }

    public static float computeOverlayAlpha(float brightnessPercent) {
        if (!Float.isFinite(brightnessPercent) || brightnessPercent < 0.0f) {
            return 0.0f;
        }
        float clamped = Math.max(0.0f, Math.min(100.0f, brightnessPercent));
        return (1.0f - clamped / 100.0f) * MAX_OVERLAY_ALPHA;
    }

    public static void applyToActivity(@Nullable Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        View decorView = window.getDecorView();
        if (!(decorView instanceof ViewGroup)) {
            return;
        }
        decorView.setTag(R.id.tag_brightness_is_activity_decor, Boolean.TRUE);
        float overlayAlpha = computeOverlayAlpha(getConfiguredBrightness(activity));
        applyOverlayToActivityDecor((ViewGroup) decorView, overlayAlpha);
    }

    public static void applyToWindow(@Nullable Context context, @Nullable Window window) {
        if (context == null || window == null) {
            return;
        }
        View decorView = window.getDecorView();
        float overlayAlpha = computeOverlayAlpha(getConfiguredBrightness(context));
        if (Boolean.TRUE.equals(decorView.getTag(R.id.tag_brightness_is_activity_decor))
                && decorView instanceof ViewGroup) {
            applyOverlayToActivityDecor((ViewGroup) decorView, overlayAlpha);
        } else {
            applyLayerDim(decorView, overlayAlpha);
        }
    }

    public static void applyToRootView(@Nullable Context context, @Nullable View view) {
        if (context == null || view == null) {
            return;
        }
        View rootView = view.getRootView();
        float overlayAlpha = computeOverlayAlpha(getConfiguredBrightness(context));
        if (Boolean.TRUE.equals(rootView.getTag(R.id.tag_brightness_is_activity_decor))
                && rootView instanceof ViewGroup) {
            applyOverlayToActivityDecor((ViewGroup) rootView, overlayAlpha);
        } else {
            applyLayerDim(rootView, overlayAlpha);
        }
    }

    public static void applyToAllWindows(@Nullable Context context) {
        if (context == null) {
            return;
        }
        float overlayAlpha = computeOverlayAlpha(getConfiguredBrightness(context));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                List<View> roots = WindowInspector.getGlobalWindowViews();
                for (int i = 0; i < roots.size(); i++) {
                    View root = roots.get(i);
                    if (root == null) continue;
                    if (Boolean.TRUE.equals(root.getTag(R.id.tag_brightness_is_activity_decor))
                            && root instanceof ViewGroup) {
                        applyOverlayToActivityDecor((ViewGroup) root, overlayAlpha);
                    } else {
                        applyLayerDim(root, overlayAlpha);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void applyOverlayToActivityDecor(@NonNull ViewGroup decorView, float overlayAlpha) {
        View overlay = decorView.findViewById(R.id.brightness_overlay_view);
        if (overlayAlpha <= 0.0001f) {
            if (overlay != null && overlay.getVisibility() != View.GONE) {
                overlay.setVisibility(View.GONE);
            }
            return;
        }
        if (overlay == null) {
            overlay = new View(decorView.getContext());
            overlay.setId(R.id.brightness_overlay_view);
            overlay.setClickable(false);
            overlay.setFocusable(false);
            overlay.setFocusableInTouchMode(false);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.setTranslationZ(OVERLAY_TRANSLATION_Z);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            );
            decorView.addView(overlay, lp);
        } else if (decorView.indexOfChild(overlay) != decorView.getChildCount() - 1) {
            overlay.bringToFront();
        }
        int alphaInt = Math.max(0, Math.min(255, Math.round(overlayAlpha * 255.0f)));
        overlay.setBackgroundColor(Color.argb(alphaInt, 0, 0, 0));
        if (overlay.getVisibility() != View.VISIBLE) {
            overlay.setVisibility(View.VISIBLE);
        }
    }

    private static void applyLayerDim(@Nullable View rootView, float overlayAlpha) {
        if (rootView == null) {
            return;
        }
        if (overlayAlpha <= 0.0001f) {
            if (rootView.getLayerType() != View.LAYER_TYPE_NONE) {
                rootView.setLayerType(View.LAYER_TYPE_NONE, null);
            }
            return;
        }
        float rgbScale = Math.max(0.0f, Math.min(1.0f, 1.0f - overlayAlpha));
        Paint paint = new Paint();
        ColorMatrix cm = new ColorMatrix(new float[] {
                rgbScale, 0f, 0f, 0f, 0f,
                0f, rgbScale, 0f, 0f, 0f,
                0f, 0f, rgbScale, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
        });
        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        if (rootView.getLayerType() != View.LAYER_TYPE_HARDWARE) {
            rootView.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
        } else {
            rootView.setLayerPaint(paint);
        }
    }
}
