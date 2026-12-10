package io.github.lecret4.zreader.common.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;

/**
 * 全应用 Activity 统一基类。
 * 职责：
 * 1. 在 attachBaseContext、applyOverrideConfiguration、onConfigurationChanged 与 onResume 阶段
 *    强制锁定应用字体缩放倍率为固定值，避免界面排版受系统文字大小设置影响；
 * 2. 在全应用所有 Activity 生命周期中同步并实时响应全局屏幕亮度设置。
 */
public abstract class BaseActivity extends AppCompatActivity {

    private SettingManager.OnSettingsChangeListener appBrightnessListener;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(FontScaleHelper.wrapContext(newBase));
    }

    @Override
    public void applyOverrideConfiguration(Configuration overrideConfiguration) {
        if (overrideConfiguration != null) {
            FontScaleHelper.applyToConfiguration(overrideConfiguration);
        }
        super.applyOverrideConfiguration(overrideConfiguration);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppBrightnessHelper.applyToActivity(this);
        SettingManager sm = SettingManager.getInstance(this);
        if (sm != null) {
            appBrightnessListener = (ctx, changedKeys) -> {
                if (changedKeys != null && changedKeys.contains(SettingKey.APP_BRIGHTNESS)) {
                    runOnUiThread(() -> {
                        AppBrightnessHelper.applyToActivity(BaseActivity.this);
                        AppBrightnessHelper.applyToAllWindows(BaseActivity.this);
                    });
                }
            };
            sm.registerListener(appBrightnessListener);
        }
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        AppBrightnessHelper.applyToActivity(this);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        FontScaleHelper.applyToResources(getResources());
    }

    @Override
    protected void onResume() {
        super.onResume();
        FontScaleHelper.applyToResources(getResources());
        AppBrightnessHelper.applyToActivity(this);
        AppBrightnessHelper.applyToAllWindows(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        AppBrightnessHelper.applyToActivity(this);
        AppBrightnessHelper.applyToAllWindows(this);
    }

    @Override
    protected void onDestroy() {
        if (appBrightnessListener != null) {
            SettingManager sm = SettingManager.getInstance(this);
            if (sm != null) {
                sm.unregisterListener(appBrightnessListener);
            }
            appBrightnessListener = null;
        }
        super.onDestroy();
    }
}
