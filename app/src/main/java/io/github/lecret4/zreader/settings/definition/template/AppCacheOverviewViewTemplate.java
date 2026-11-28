package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.helper.AppCacheDataHelper;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 应用缓存 - 总占用空间概览卡片模板 (AppCacheOverviewViewTemplate)
 * 现代极简风格：仅展示“总占用空间”与当前总存储大小数值。
 */
public class AppCacheOverviewViewTemplate extends ViewTemplate {

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    @Override
    public ViewType getViewType() {
        return ViewType.APP_CACHE_OVERVIEW;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        root.setTag("app_cache_overview_root");

        TextView tvLabel = new TextView(context);
        tvLabel.setText(io.github.lecret4.zreader.R.string.settings_cache_overview_label);
        tvLabel.setTextSize(13f);
        tvLabel.setTag("overview_label");
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        tvLabel.setLayoutParams(labelParams);
        root.addView(tvLabel);

        TextView tvValue = new TextView(context);
        tvValue.setText(io.github.lecret4.zreader.R.string.settings_cache_zero_kb);
        tvValue.setTextSize(22f);
        tvValue.setTypeface(null, Typeface.BOLD);
        tvValue.setTag("overview_value");
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tvValue.setLayoutParams(valueParams);
        root.addView(tvValue);

        AppCacheDataHelper.OnAppCacheChangeListener listener = () -> refreshData(root);
        AppCacheDataHelper.registerChangeListener(listener);

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                AppCacheDataHelper.registerChangeListener(listener);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                AppCacheDataHelper.unregisterChangeListener(listener);
            }
        });

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);
        refreshData(root);

        return root;
    }

    private void refreshData(View root) {
        if (root == null) return;
        Context context = root.getContext();
        if (context == null) return;

        ioExecutor.execute(() -> {
            long totalBytes = AppCacheDataHelper.getTotalStorageBytes(context);
            final String sizeText = AppCacheDataHelper.formatFileSize(totalBytes);
            root.post(() -> {
                TextView tvValue = root.findViewWithTag("overview_value");
                if (tvValue != null) {
                    tvValue.setText(sizeText);
                }
            });
        });
    }

    @Override
    public void bindValue(View view, Object value) {
        refreshData(view);
    }

    @Override
    public void applyTo(View targetView) {
        refreshData(targetView);
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;

        TextView tvLabel = view.findViewWithTag("overview_label");
        if (tvLabel != null) {
            tvLabel.setTextColor(palette.textSecondary);
        }

        TextView tvValue = view.findViewWithTag("overview_value");
        if (tvValue != null) {
            tvValue.setTextColor(palette.primaryText);
        }
    }
}
