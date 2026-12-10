package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import io.github.lecret4.zreader.MainActivity;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.helper.AppCacheDataHelper;
import io.github.lecret4.zreader.settings.ui.SettingsTabController;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.AppServices;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 应用缓存卡片视图模板 (AppCacheCardViewTemplate)
 * 合并翻译缓存、网络响应缓存、下载作品三类设置项卡片。
 * 现代极简风格：左侧标题与指标数据，右侧小圆角方框操作/导航按键，100% 映射调色盘。
 */
public class AppCacheCardViewTemplate extends ViewTemplate {

    /**
     * 缓存卡片业务类型
     */
    public enum CardType {
        TRANSLATION,
        NETWORK_RESPONSE,
        DOWNLOADED_WORKS
    }

    private final CardType cardType;
    private final boolean isNavigationButton;
    private final boolean extraVerticalSpacing;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    public AppCacheCardViewTemplate(CardType cardType) {
        this(cardType, cardType == CardType.DOWNLOADED_WORKS, cardType != CardType.DOWNLOADED_WORKS);
    }

    public AppCacheCardViewTemplate(CardType cardType, boolean isNavigationButton) {
        this(cardType, isNavigationButton, cardType != CardType.DOWNLOADED_WORKS);
    }

    public AppCacheCardViewTemplate(CardType cardType, boolean isNavigationButton, boolean extraVerticalSpacing) {
        this.cardType = cardType != null ? cardType : CardType.TRANSLATION;
        this.isNavigationButton = isNavigationButton;
        this.extraVerticalSpacing = extraVerticalSpacing;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.APP_CACHE_CARD;
    }

    public CardType getCardType() {
        return cardType;
    }

    public boolean isNavigationButton() {
        return isNavigationButton;
    }

    public boolean isExtraVerticalSpacing() {
        return extraVerticalSpacing;
    }

    public boolean hasExtraVerticalSpacing() {
        return extraVerticalSpacing;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        root.setTag("app_cache_card_root");

        // 间距控制：允许选择是否略微增加上侧空白间距，中等增加下侧空白间距
        if (extraVerticalSpacing) {
            int padTop = (int) (4 * density);
            int padBottom = (int) (12 * density);
            root.setPadding(0, padTop, 0, padBottom);
        } else {
            root.setPadding(0, 0, 0, 0);
        }

        // 左侧垂直信息容器
        LinearLayout infoLayout = new LinearLayout(context);
        infoLayout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        infoParams.setMarginEnd((int) (12 * density));
        infoLayout.setLayoutParams(infoParams);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(resolveDefaultTitleRes());
        tvTitle.setTextSize(14.5f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTag("tv_title");
        infoLayout.addView(tvTitle);

        TextView tvMetric = new TextView(context);
        tvMetric.setText(context.getResources().getQuantityString(
                cardType == CardType.TRANSLATION ? R.plurals.cache_metric_items_size : R.plurals.cache_metric_works_size,
                0, 0, context.getString(R.string.settings_cache_zero_kb)));
        tvMetric.setTextSize(12.5f);
        LinearLayout.LayoutParams metricParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metricParams.topMargin = (int) (3 * density);
        tvMetric.setLayoutParams(metricParams);
        tvMetric.setTag("tv_metric");
        infoLayout.addView(tvMetric);

        root.addView(infoLayout);

        // 右侧小圆角方框按键（操作清空 或 前往书架导航）
        TextView btnAction = new TextView(context);
        btnAction.setText(isNavigationButton ? R.string.settings_cache_btn_goto_shelf : R.string.common_clear);
        btnAction.setTextSize(12.5f);
        if (isNavigationButton) {
            btnAction.setTypeface(null, Typeface.BOLD);
        }
        btnAction.setGravity(Gravity.CENTER);
        int padH = (int) (12 * density);
        int padV = (int) (6 * density);
        btnAction.setPadding(padH, padV, padH, padV);
        btnAction.setClickable(true);
        btnAction.setFocusable(true);
        btnAction.setTag("btn_action");
        btnAction.setOnClickListener(v -> {
            if (isNavigationButton) {
                navigateToShelf(context);
            } else {
                showClearConfirmDialog(context, root);
            }
        });
        root.addView(btnAction);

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

    @androidx.annotation.StringRes
    private int resolveDefaultTitleRes() {
        if (cardType == CardType.TRANSLATION) {
            return R.string.settings_cache_card_translation;
        } else if (cardType == CardType.NETWORK_RESPONSE) {
            return R.string.settings_cache_card_network_response;
        } else {
            return R.string.settings_cache_card_downloaded_works;
        }
    }

    private void showClearConfirmDialog(Context context, View root) {
        int titleRes;
        int messageRes;
        int toastTextRes;

        if (cardType == CardType.TRANSLATION) {
            titleRes = R.string.settings_cache_clear_trans_title;
            messageRes = R.string.settings_cache_clear_trans_msg;
            toastTextRes = R.string.settings_cache_clear_trans_toast;
        } else if (cardType == CardType.NETWORK_RESPONSE) {
            titleRes = R.string.settings_cache_clear_network_title;
            messageRes = R.string.settings_cache_clear_network_msg;
            toastTextRes = R.string.settings_cache_clear_network_toast;
        } else {
            titleRes = R.string.settings_cache_clear_generic_title;
            messageRes = R.string.settings_cache_clear_generic_msg;
            toastTextRes = R.string.settings_cache_clear_generic_toast;
        }

        final int resolvedToastRes = toastTextRes;
        new ZReaderConfirmDialog.Builder(context)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setDangerous(true)
                .setPositiveButton(R.string.common_clear, dialog -> {
                    ioExecutor.execute(() -> {
                        performClear(context);
                        root.post(() -> {
                            Toast.makeText(context, resolvedToastRes, Toast.LENGTH_SHORT).show();
                            refreshData(root);
                            AppCacheDataHelper.notifyAppCacheChanged();
                        });
                    });
                })
                .show();
    }

    private void performClear(Context context) {
        IStorageService storage = StorageManager.getInstance(context);
        if (cardType == CardType.TRANSLATION) {
            AppServices.cancelScheduledTranslations(null);
            storage.clearAllTranslationsSync();
            AppServices.onTranslationCacheCleared(null);
        } else if (cardType == CardType.NETWORK_RESPONSE) {
            storage.clearAllNetworkCacheSync();
        }
    }

    private void navigateToShelf(Context context) {
        Activity act = findActivity(context);
        if (act instanceof MainActivity) {
            MainActivity mainActivity = (MainActivity) act;
            SettingsTabController controller = mainActivity.getSettingsTabController();
            if (controller != null && controller.isInSubPage()) {
                controller.handleBackPress();
            }
            mainActivity.switchTab(MainActivity.TAB_SHELF);
            return;
        }

        if (act != null) {
            Intent intent = new Intent(act, MainActivity.class);
            intent.setAction("switch_tab");
            intent.putExtra("tab", MainActivity.TAB_SHELF);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            act.startActivity(intent);
            act.finish();
        } else {
            Intent intent = new Intent(context, MainActivity.class);
            intent.setAction("switch_tab");
            intent.putExtra("tab", MainActivity.TAB_SHELF);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(intent);
        }
    }

    @Nullable
    private Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private void refreshData(View root) {
        if (root == null) return;
        Context context = root.getContext();
        if (context == null) return;

        ioExecutor.execute(() -> {
            IStorageService storage = StorageManager.getInstance(context);
            final String statsText;
            if (cardType == CardType.TRANSLATION) {
                long count = storage.getTranslationCacheCount();
                long bytes = storage.getTranslationCacheSizeBytes();
                int qty = (int) Math.min(Integer.MAX_VALUE, count);
                statsText = context.getResources().getQuantityString(
                        R.plurals.cache_metric_items_size, qty, qty, AppCacheDataHelper.formatFileSize(bytes));
            } else if (cardType == CardType.NETWORK_RESPONSE) {
                long responseCount = storage.getNetworkCacheCount();
                long bytes = storage.getNetworkCacheSizeBytes();
                int qty = (int) Math.min(Integer.MAX_VALUE, responseCount);
                statsText = context.getResources().getQuantityString(
                        R.plurals.cache_metric_responses_size, qty, qty, AppCacheDataHelper.formatFileSize(bytes));
            } else {
                AppCacheDataHelper.DownloadedWorksInfo info = AppCacheDataHelper.getDownloadedWorksInfo(context);
                statsText = context.getResources().getQuantityString(
                        R.plurals.cache_metric_works_size, info.count, info.count, AppCacheDataHelper.formatFileSize(info.totalBytes));
            }

            root.post(() -> {
                TextView tvMetric = root.findViewWithTag("tv_metric");
                if (tvMetric != null) {
                    tvMetric.setText(statsText);
                }
            });
        });
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView != null) {
            refreshData(targetView);
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        refreshData(view);
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;
        float density = view.getContext().getResources().getDisplayMetrics().density;

        TextView tvTitle = view.findViewWithTag("tv_title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvMetric = view.findViewWithTag("tv_metric");
        if (tvMetric != null) {
            tvMetric.setTextColor(palette.textSecondary);
        }

        TextView btnAction = view.findViewWithTag("btn_action");
        if (btnAction != null) {
            if (isNavigationButton) {
                btnAction.setTextColor(ThemePalette.getContrastTextColor(palette.accent));
                btnAction.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                        density, 7, palette.accent, palette.accent));
            } else {
                btnAction.setTextColor(palette.errorInfo);
                btnAction.setBackground(AppCacheDataHelper.createSquareButtonBackground(
                        density, 7, palette.surfaceBg, palette.divider));
            }
        }
    }
}
