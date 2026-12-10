package io.github.lecret4.zreader;

import android.app.Application;
import android.content.res.Configuration;

import androidx.annotation.NonNull;

import io.github.lecret4.zreader.common.ui.FontScaleHelper;

/**
 * 应用入口 Application：全局锁定字体缩放倍率为 110%，避免 Application 级资源解析受系统文字大小影响。
 */
public class ZReaderApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        FontScaleHelper.applyToResources(getResources());
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        FontScaleHelper.applyToResources(getResources());
    }
}
