package io.github.lecret4.zreader.profile.ui;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3LaterKudosManager;
import io.github.lecret4.zreader.ao3.data.LaterKudosItem;
import io.github.lecret4.zreader.ao3.network.Ao3RateLimiter;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.profile.adapter.LaterKudosAdapter;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.List;
import java.util.Locale;

/**
 * 稍后再赞队列管理页面 (Ao3LaterKudosActivity)
 * 职责：
 * 1. 展示待重新发送的失败点赞队列，显示队列顺位、作品标题、最近失败原因与时间；
 * 2. 支持单条取消（出队）与单条立即重试（严格遵守后端点赞速率限制）；
 * 3. 支持「全部清空」（二次确认弹窗）与「全部重试 / 停止重试」（全局后台静默循环执行）；
 * 4. 实时展示后台重试状态与后端冷却倒计时。
 */
public class Ao3LaterKudosActivity extends BaseActivity
        implements LaterKudosAdapter.OnItemActionListener, Themable {

    private Ao3LaterKudosManager laterKudosManager;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private TextView tvCountText;
    private View dividerToolbar;

    private View layoutStatusBanner;
    private ImageView ivStatusIcon;
    private TextView tvStatusText;

    private RecyclerView rvLaterKudos;
    private LaterKudosAdapter adapter;
    private View layoutEmpty;
    private ImageView ivEmptyIcon;
    private TextView tvEmptyTitle;
    private TextView tvEmptyDesc;

    private View layoutFooter;
    private View dividerFooter;
    private MaterialButton btnClearAll;
    private MaterialButton btnRetryAll;

    @Nullable
    private ThemePalette currentPalette;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean isTickerActive = false;

    private final Ao3LaterKudosManager.OnLaterKudosChangeListener queueListener = () ->
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshUi();
                }
            });

    private final Runnable cooldownTicker = new Runnable() {
        @Override
        public void run() {
            if (!isTickerActive || isFinishing() || isDestroyed()) return;
            updateStatusBanner();
            uiHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_later_kudos);

        laterKudosManager = Ao3LaterKudosManager.getInstance(this);

        initViews();
        setupRecyclerView();
        setupListeners();

        laterKudosManager.addListener(queueListener);
        ThemeManager.getInstance(this).register(this);
        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isTickerActive = true;
        uiHandler.removeCallbacks(cooldownTicker);
        uiHandler.post(cooldownTicker);
        refreshUi();
    }

    @Override
    protected void onPause() {
        isTickerActive = false;
        uiHandler.removeCallbacks(cooldownTicker);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        isTickerActive = false;
        uiHandler.removeCallbacks(cooldownTicker);
        if (laterKudosManager != null) {
            laterKudosManager.removeListener(queueListener);
        }
        ThemeManager.getInstance(this).unregister(this);
        super.onDestroy();
    }

    private void initViews() {
        rootView = findViewById(R.id.page_later_kudos_root);
        toolbarContainer = findViewById(R.id.toolbar_later_kudos_container);
        btnBack = findViewById(R.id.btn_later_kudos_back);
        tvPageTitle = findViewById(R.id.tv_later_kudos_page_title);
        tvCountText = findViewById(R.id.tv_later_kudos_count_text);
        dividerToolbar = findViewById(R.id.divider_later_kudos_toolbar);

        layoutStatusBanner = findViewById(R.id.layout_later_kudos_status_banner);
        ivStatusIcon = findViewById(R.id.iv_later_kudos_status_icon);
        tvStatusText = findViewById(R.id.tv_later_kudos_status_text);

        rvLaterKudos = findViewById(R.id.rv_later_kudos);
        layoutEmpty = findViewById(R.id.layout_later_kudos_empty);
        ivEmptyIcon = findViewById(R.id.iv_later_kudos_empty_icon);
        tvEmptyTitle = findViewById(R.id.tv_later_kudos_empty_title);
        tvEmptyDesc = findViewById(R.id.tv_later_kudos_empty_desc);

        layoutFooter = findViewById(R.id.layout_later_kudos_footer);
        dividerFooter = findViewById(R.id.divider_later_kudos_footer);
        btnClearAll = findViewById(R.id.btn_later_kudos_clear_all);
        btnRetryAll = findViewById(R.id.btn_later_kudos_retry_all);
    }

    private void setupRecyclerView() {
        rvLaterKudos.setLayoutManager(new LinearLayoutManager(this));
        rvLaterKudos.setItemAnimator(null);
        adapter = new LaterKudosAdapter();
        adapter.setManager(laterKudosManager);
        adapter.setActionListener(this);
        rvLaterKudos.setAdapter(adapter);
    }

    private void setupListeners() {
        if (btnBack != null) {
            TouchEffectHelper.attach(btnBack, TouchEffectHelper.SCALE_BUTTON, v -> finish());
        }
        if (btnClearAll != null) {
            TouchEffectHelper.attachTileStroke(
                    btnClearAll,
                    new TouchEffectHelper.StrokePaletteSupplier() {
                        @Override
                        public int getNormalStrokeColor() {
                            ThemePalette p = resolvePalette();
                            return laterKudosManager.isEmpty() ? p.divider : p.errorInfo;
                        }

                        @Override
                        public int getPressedStrokeColor() {
                            return resolvePalette().errorInfo;
                        }
                    },
                    1.0f,
                    v -> showClearAllConfirmDialog()
            );
        }
        if (btnRetryAll != null) {
            TouchEffectHelper.attachTileStroke(
                    btnRetryAll,
                    new TouchEffectHelper.StrokePaletteSupplier() {
                        @Override
                        public int getNormalStrokeColor() {
                            return Color.TRANSPARENT;
                        }

                        @Override
                        public int getPressedStrokeColor() {
                            return resolvePalette().surfaceBg;
                        }
                    },
                    0f,
                    v -> {
                        if (laterKudosManager.isBatchRetrying()) {
                            laterKudosManager.stopBatchRetry();
                            Toast.makeText(this, R.string.later_kudos_toast_stopped, Toast.LENGTH_SHORT).show();
                        } else {
                            if (laterKudosManager.isEmpty()) {
                                Toast.makeText(this, R.string.later_kudos_toast_empty, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            boolean started = laterKudosManager.startBatchRetry();
                            if (started) {
                                Toast.makeText(this, R.string.later_kudos_toast_started, Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
            );
        }
    }

    @NonNull
    private ThemePalette resolvePalette() {
        return currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAppPalette();
    }

    private void showClearAllConfirmDialog() {
        if (laterKudosManager.isEmpty()) return;
        ThemePalette palette = currentPalette != null ? currentPalette : ThemeManager.getInstance(this).resolveAppPalette();
        new ZReaderConfirmDialog.Builder(this)
                .setThemePalette(palette)
                .setTitle(getString(R.string.later_kudos_clear_dialog_title))
                .setMessage(getString(R.string.later_kudos_clear_dialog_msg))
                .setDangerous(true)
                .setPositiveButton(getString(R.string.later_kudos_btn_clear_all), dialog -> {
                    laterKudosManager.clearAll();
                    Toast.makeText(this, R.string.later_kudos_cleared_toast, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(getString(R.string.common_cancel), null)
                .show();
    }

    private void refreshUi() {
        List<LaterKudosItem> snapshot = laterKudosManager.getQueueSnapshot();
        adapter.setItems(snapshot);

        int count = snapshot.size();
        boolean isEmpty = count == 0;
        boolean batchRunning = laterKudosManager.isBatchRetrying();

        if (tvCountText != null) {
            tvCountText.setText(getResources().getQuantityString(R.plurals.later_kudos_count, count, count));
        }
        if (layoutEmpty != null) {
            layoutEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        }
        if (rvLaterKudos != null) {
            rvLaterKudos.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }

        if (btnClearAll != null) {
            btnClearAll.setEnabled(!isEmpty);
            btnClearAll.setAlpha(isEmpty ? 0.45f : 1.0f);
        }

        if (btnRetryAll != null) {
            boolean retryEnabled = batchRunning || !isEmpty;
            btnRetryAll.setEnabled(retryEnabled);
            btnRetryAll.setAlpha(retryEnabled ? 1.0f : 0.45f);
            btnRetryAll.setText(batchRunning ? R.string.later_kudos_btn_stop_retry : R.string.later_kudos_btn_retry_all);
            btnRetryAll.setIconResource(batchRunning ? R.drawable.ic_close : R.drawable.ic_refresh);
        }

        updateFooterButtonTheme();
        updateStatusBanner();
    }

    private void updateStatusBanner() {
        if (layoutStatusBanner == null || tvStatusText == null) return;
        boolean batchRunning = laterKudosManager.isBatchRetrying();
        boolean inFlight = Ao3RealApiService.getInstance(this).isAnyKudosInProgress();
        long remainingMs = Math.max(
                Ao3RateLimiter.getRemainingKudosCooldownMs(this),
                Ao3RateLimiter.getRemainingCircuitBreakerMs()
        );
        long remainingSec = (remainingMs > 0L) ? Math.max(1L, (remainingMs + 999L) / 1000L) : 0L;

        if (!batchRunning && remainingSec <= 0L && !inFlight) {
            layoutStatusBanner.setVisibility(View.GONE);
            return;
        }

        layoutStatusBanner.setVisibility(View.VISIBLE);
        if (batchRunning) {
            if (remainingSec > 0L) {
                tvStatusText.setText(getString(R.string.later_kudos_status_retrying_cooldown, remainingSec));
            } else if (inFlight) {
                tvStatusText.setText(R.string.later_kudos_status_retrying_waiting);
            } else {
                tvStatusText.setText(R.string.later_kudos_status_retrying_sending);
            }
        } else if (remainingSec > 0L) {
            tvStatusText.setText(getString(R.string.later_kudos_status_cooldown, remainingSec));
        } else {
            tvStatusText.setText(R.string.later_kudos_status_submitting);
        }
    }

    @Override
    public void onCancelItem(@NonNull LaterKudosItem item) {
        laterKudosManager.removeByWorkId(item.getWorkId());
    }

    @Override
    public void onRetryItem(@NonNull LaterKudosItem item) {
        laterKudosManager.retrySingle(item.getWorkId(), null);
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnBack);
        ThemeBinder.bindTextColor(palette.primaryText, tvPageTitle);
        ThemeBinder.bindTextColor(palette.textSecondary, tvCountText);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar, dividerFooter);

        float density = getResources().getDisplayMetrics().density;
        if (layoutStatusBanner != null) {
            GradientDrawable bannerBg = new GradientDrawable();
            bannerBg.setCornerRadius(12 * density);
            bannerBg.setColor(palette.accentSecondary);
            layoutStatusBanner.setBackground(bannerBg);
        }
        if (ivStatusIcon != null) {
            ivStatusIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvStatusText != null) {
            tvStatusText.setTextColor(palette.accent);
        }

        if (ivEmptyIcon != null) {
            ivEmptyIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        ThemeBinder.bindTextColor(palette.textSecondary, tvEmptyTitle);
        ThemeBinder.bindTextColor(palette.textMuted, tvEmptyDesc);

        if (layoutFooter != null) {
            layoutFooter.setBackgroundColor(palette.barBg);
        }

        adapter.setPalette(palette);
        updateFooterButtonTheme();
    }

    private void updateFooterButtonTheme() {
        ThemePalette palette = resolvePalette();
        boolean isEmpty = laterKudosManager.isEmpty();
        boolean batchRunning = laterKudosManager.isBatchRetrying();
        float density = getResources().getDisplayMetrics().density;

        if (btnClearAll != null) {
            int clearColor = isEmpty ? palette.textMuted : palette.errorInfo;
            btnClearAll.setTextColor(clearColor);
            btnClearAll.setIconTint(ColorStateList.valueOf(clearColor));
            btnClearAll.setStrokeColor(ColorStateList.valueOf(isEmpty ? palette.divider : palette.errorInfo));
            btnClearAll.setStrokeWidth(Math.max(1, Math.round(1.0f * density)));
        }

        if (btnRetryAll != null) {
            int bgColor = batchRunning ? palette.errorInfo : palette.accent;
            int fgColor = ThemePalette.getContrastTextColor(bgColor);
            btnRetryAll.setBackgroundTintList(ColorStateList.valueOf(bgColor));
            btnRetryAll.setTextColor(fgColor);
            btnRetryAll.setIconTint(ColorStateList.valueOf(fgColor));
            btnRetryAll.setStrokeColor(ColorStateList.valueOf(Color.TRANSPARENT));
            btnRetryAll.setStrokeWidth(0);
        }
    }
}
