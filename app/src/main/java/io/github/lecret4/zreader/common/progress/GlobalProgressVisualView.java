package io.github.lecret4.zreader.common.progress;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.List;

/**
 * 全局屏幕右上角进度可视化浮层控件 (GlobalProgressVisualView)
 * <p>
 * 独立专属实现：
 * - 紧凑半胶囊收拢态；
 * - 展开态支持滚动查看各步骤详细日志与耗时标签；
 * - 0 消耗 UI 计时心跳（仅在展开且步骤为计时中时在 UI 线程读秒）；
 * - 贴附右边界的左圆右直背景绘制；
 * - 支持深色与浅色主题适配。
 */
public class GlobalProgressVisualView extends FrameLayout implements Themable, ProgressVisualMission.MissionListener {

    private View layoutCollapsed;
    private ImageView ivCollapsedIcon;
    private TextView tvCollapsedText;
    private ProgressBar pbCollapsedLoading;

    private View layoutExpanded;
    private View layoutExpandedHeader;
    private ImageView ivExpandedCollapse;
    private TextView tvExpandedTitle;
    private TextView tvExpandedStatus;
    private View dividerExpanded;
    private NestedScrollView scrollSteps;
    private LinearLayout layoutStepsContainer;

    private ProgressVisualMission currentMission = null;
    private ThemePalette currentPalette = null;

    private boolean isExpanded = false;
    private boolean isCompleted = false;
    private boolean isLastTaskSuccess = true;
    private boolean hasExpandedAfterFailure = false;
    private boolean isAnimating = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoHideRunnable = this::slideOut;

    private final Runnable uiTickerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isExpanded || currentMission == null || !currentMission.isRunning()) {
                return;
            }
            long elapsedSeconds = currentMission.getElapsedDurationSeconds();
            onTickDuration(elapsedSeconds);
            mainHandler.postDelayed(this, 1000);
        }
    };

    public GlobalProgressVisualView(@NonNull Context context) {
        this(context, null);
    }

    public GlobalProgressVisualView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public GlobalProgressVisualView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        LayoutInflater.from(getContext()).inflate(R.layout.layout_global_progress_visual, this, true);

        layoutCollapsed = findViewById(R.id.layout_bookmark_collapsed);
        ivCollapsedIcon = findViewById(R.id.iv_collapsed_icon);
        tvCollapsedText = findViewById(R.id.tv_collapsed_text);
        pbCollapsedLoading = findViewById(R.id.pb_collapsed_loading);

        layoutExpanded = findViewById(R.id.layout_bookmark_expanded);
        layoutExpandedHeader = findViewById(R.id.layout_expanded_header);
        ivExpandedCollapse = findViewById(R.id.iv_expanded_collapse);
        tvExpandedTitle = findViewById(R.id.tv_expanded_title);
        tvExpandedStatus = findViewById(R.id.tv_expanded_status);
        dividerExpanded = findViewById(R.id.divider_expanded);
        scrollSteps = findViewById(R.id.scroll_steps);
        layoutStepsContainer = findViewById(R.id.layout_steps_container);

        layoutCollapsed.setOnClickListener(v -> expand());
        layoutExpandedHeader.setOnClickListener(v -> collapse());

        setExpandedStateInternal(false, false);
        setVisibility(View.GONE);

        float density = getResources().getDisplayMetrics().density;
        setElevation(6 * density);

        applyTheme(getPalette());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            if (getContext() != null) {
                ThemeManager.getInstance(getContext()).register(this);
            }
        } catch (Throwable ignored) {}

        if (currentMission != null) {
            currentMission.addListener(this);
            if (currentMission.isRunning() && isExpanded) {
                startUiTicker();
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        try {
            if (getContext() != null) {
                ThemeManager.getInstance(getContext()).unregister(this);
            }
        } catch (Throwable ignored) {}

        stopUiTicker();
        mainHandler.removeCallbacks(autoHideRunnable);
        if (currentMission != null) {
            currentMission.removeListener(this);
        }
    }

    // =========================================================================
    // 绑定与解绑
    // =========================================================================

    public void bindMission(@Nullable ProgressVisualMission mission) {
        if (this.currentMission == mission && mission != null) {
            onBindMissionData(mission);
            return;
        }

        if (this.currentMission != null) {
            this.currentMission.removeListener(this);
        }

        stopUiTicker();
        mainHandler.removeCallbacks(autoHideRunnable);
        animate().cancel();
        isAnimating = false;
        setTranslationX(0f);
        setAlpha(1f);
        this.currentMission = mission;

        if (mission == null) {
            unbind();
            return;
        }

        mission.addListener(this);
        this.isCompleted = mission.isCompleted();
        this.isLastTaskSuccess = mission.isSuccess();
        this.hasExpandedAfterFailure = false;

        onBindMissionData(mission);

        if (mission.isRunning()) {
            if (getVisibility() != View.VISIBLE) {
                slideIn();
            }
            if (isExpanded) {
                startUiTicker();
            }
        } else if (mission.isError()) {
            if (getVisibility() != View.VISIBLE) {
                slideIn();
            }
        } else if (mission.isSuccess()) {
            if (!isExpanded) {
                setVisibility(View.GONE);
            }
        }
    }

    public void unbind() {
        if (this.currentMission != null) {
            this.currentMission.removeListener(this);
            this.currentMission = null;
        }
        stopUiTicker();
        mainHandler.removeCallbacks(autoHideRunnable);
        animate().cancel();
        isAnimating = false;
        setExpandedStateInternal(false, false);
        setVisibility(View.GONE);
    }

    // =========================================================================
    // 展开与收拢
    // =========================================================================

    public void expand() {
        if (isExpanded) return;
        mainHandler.removeCallbacks(autoHideRunnable);
        if (isCompleted && !isLastTaskSuccess) {
            hasExpandedAfterFailure = true;
        }
        setExpandedStateInternal(true, true);
        startUiTicker();
    }

    public void collapse() {
        if (!isExpanded) return;
        stopUiTicker();
        setExpandedStateInternal(false, true);

        if (isCompleted) {
            if (isLastTaskSuccess || hasExpandedAfterFailure) {
                mainHandler.removeCallbacks(autoHideRunnable);
                mainHandler.postDelayed(autoHideRunnable, 260);
            }
        }
    }

    public boolean isExpanded() {
        return isExpanded;
    }

    private void setExpandedStateInternal(boolean expanded, boolean animate) {
        this.isExpanded = expanded;

        if (animate) {
            performExpandCollapseTransition(expanded);
        } else {
            if (layoutCollapsed != null) {
                layoutCollapsed.animate().cancel();
                layoutCollapsed.setAlpha(1f);
                layoutCollapsed.setVisibility(expanded ? View.GONE : View.VISIBLE);
            }
            if (layoutExpanded != null) {
                layoutExpanded.animate().cancel();
                layoutExpanded.setAlpha(1f);
                layoutExpanded.setVisibility(expanded ? View.VISIBLE : View.GONE);
            }
            updateBookmarkBackground();
        }
    }

    private void performExpandCollapseTransition(boolean expanded) {
        if (getParent() instanceof ViewGroup) {
            ChangeBounds changeBounds = new ChangeBounds();
            changeBounds.setDuration(220);
            changeBounds.setInterpolator(new DecelerateInterpolator());
            TransitionManager.beginDelayedTransition((ViewGroup) getParent(), changeBounds);
        }

        if (expanded) {
            if (layoutCollapsed != null) {
                layoutCollapsed.animate().cancel();
                layoutCollapsed.setVisibility(View.GONE);
            }
            if (layoutExpanded != null) {
                layoutExpanded.animate().cancel();
                layoutExpanded.setAlpha(0f);
                layoutExpanded.setVisibility(View.VISIBLE);
                layoutExpanded.animate()
                        .alpha(1f)
                        .setDuration(220)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            }
        } else {
            if (layoutExpanded != null) {
                layoutExpanded.animate().cancel();
                layoutExpanded.setVisibility(View.GONE);
            }
            if (layoutCollapsed != null) {
                layoutCollapsed.animate().cancel();
                layoutCollapsed.setAlpha(0f);
                layoutCollapsed.setVisibility(View.VISIBLE);
                layoutCollapsed.animate()
                        .alpha(1f)
                        .setDuration(180)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            }
        }
        updateBookmarkBackground();
    }

    // =========================================================================
    // 滑入与滑出动画
    // =========================================================================

    public void slideIn() {
        mainHandler.removeCallbacks(autoHideRunnable);
        if (getVisibility() == View.VISIBLE && getTranslationX() == 0 && getAlpha() >= 0.99f) {
            return;
        }

        setVisibility(View.VISIBLE);
        setAlpha(0f);
        post(() -> {
            int width = getWidth();
            if (width <= 0) {
                float density = getResources().getDisplayMetrics().density;
                width = (int) (180 * density);
            }
            setTranslationX(width);
            animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(null)
                    .start();
        });
    }

    public void slideOut() {
        if (getVisibility() != View.VISIBLE || isAnimating) {
            return;
        }
        isAnimating = true;
        int width = getWidth();
        if (width <= 0) {
            float density = getResources().getDisplayMetrics().density;
            width = (int) (200 * density);
        }

        animate()
                .translationX(width)
                .alpha(0f)
                .setDuration(220)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        isAnimating = false;
                        setVisibility(View.GONE);
                        setTranslationX(0f);
                        setAlpha(1f);
                        setExpandedStateInternal(false, false);
                    }
                })
                .start();
    }

    // =========================================================================
    // UI 计时器调度 (按需开启，收拢 0 消耗)
    // =========================================================================

    private void startUiTicker() {
        stopUiTicker();
        if (isExpanded && currentMission != null && currentMission.isRunning()) {
            mainHandler.postDelayed(uiTickerRunnable, 1000);
        }
    }

    private void stopUiTicker() {
        mainHandler.removeCallbacks(uiTickerRunnable);
    }

    // =========================================================================
    // 进度回调 (ProgressVisualMission.MissionListener)
    // =========================================================================

    @Override
    public void onMissionStarted(@NonNull ProgressVisualMission mission) {
        if (mission != currentMission) return;
        mainHandler.removeCallbacks(autoHideRunnable);
        this.isCompleted = false;
        this.isLastTaskSuccess = true;
        this.hasExpandedAfterFailure = false;

        onBindMissionData(mission);

        if (getVisibility() == View.VISIBLE && getAlpha() > 0.5f) {
            animate().cancel();
            setTranslationX(0f);
            setAlpha(1f);
            isAnimating = false;
        } else {
            slideIn();
        }

        if (isExpanded) {
            startUiTicker();
        }
    }

    @Override
    public void onStepUpdated(@NonNull ProgressVisualMission mission, @NonNull ProgressVisualMission.Step currentStep) {
        if (mission != currentMission) return;
        onBindMissionData(mission);
        if (isExpanded) {
            onTickDuration(mission.getElapsedDurationSeconds());
        }
    }

    @Override
    public void onMissionCompleted(@NonNull ProgressVisualMission mission, boolean success, @NonNull io.github.lecret4.zreader.common.text.UiText summary) {
        if (mission != currentMission) return;
        this.isCompleted = true;
        this.isLastTaskSuccess = success;
        stopUiTicker();

        onBindMissionData(mission);

        mainHandler.removeCallbacks(autoHideRunnable);
        if (success) {
            if (!isExpanded) {
                mainHandler.postDelayed(autoHideRunnable, 1000);
            }
        }
    }

    // =========================================================================
    // 数据绑定与渲染
    // =========================================================================

    private void onBindMissionData(@NonNull ProgressVisualMission mission) {
        ThemePalette palette = getPalette();
        String title = mission.getTitle(getContext());

        if (mission.isRunning()) {
            tvCollapsedText.setText(title);
            tvCollapsedText.setTextColor(palette.primaryText);
            tvExpandedTitle.setText(title);
            tvExpandedTitle.setTextColor(palette.primaryText);
            tvExpandedStatus.setVisibility(View.VISIBLE);
            tvExpandedStatus.setText(io.github.lecret4.zreader.R.string.progress_status_running);
            tvExpandedStatus.setTextColor(palette.textSecondary);
            pbCollapsedLoading.setVisibility(View.VISIBLE);
        } else if (mission.isSuccess()) {
            tvCollapsedText.setText(title);
            tvCollapsedText.setTextColor(palette.primaryText);
            tvExpandedTitle.setText(title);
            tvExpandedTitle.setTextColor(palette.primaryText);
            tvExpandedStatus.setVisibility(View.VISIBLE);
            tvExpandedStatus.setText(io.github.lecret4.zreader.R.string.progress_status_completed);
            tvExpandedStatus.setTextColor(palette.accent);
            pbCollapsedLoading.setVisibility(View.GONE);
        } else if (mission.isError()) {
            int errorColor = palette.isDark ? 0xFFF87171 : 0xFFE53935;
            tvCollapsedText.setText(title);
            tvCollapsedText.setTextColor(errorColor);
            tvExpandedTitle.setText(title);
            tvExpandedTitle.setTextColor(errorColor);
            tvExpandedStatus.setVisibility(View.GONE);
            pbCollapsedLoading.setVisibility(View.GONE);
        }

        renderSteps(mission.getSteps());
    }

    private void onTickDuration(long elapsedSeconds) {
        if (currentMission != null) {
            renderSteps(currentMission.getSteps());
        }
    }

    private void renderSteps(List<ProgressVisualMission.Step> steps) {
        if (layoutStepsContainer == null) return;

        if (layoutStepsContainer.getChildCount() == steps.size()) {
            ThemePalette palette = getPalette();
            for (int i = 0; i < steps.size(); i++) {
                View itemView = layoutStepsContainer.getChildAt(i);
                ProgressVisualMission.Step step = steps.get(i);
                TextView tvTitle = itemView.findViewById(R.id.tv_step_title);
                TextView tvDuration = itemView.findViewById(R.id.tv_step_duration);
                View dot = itemView.findViewById(R.id.view_step_dot);

                if (tvTitle != null) {
                    tvTitle.setText(step.getTitle(getContext()));
                    if (step.isRunning()) {
                        tvTitle.setTextColor(palette.accent);
                    } else if (step.getState() == ProgressVisualMission.StepState.ERROR) {
                        tvTitle.setTextColor(palette.isDark ? 0xFFF87171 : 0xFFE53935);
                    } else {
                        tvTitle.setTextColor(palette.primaryText);
                    }
                }
                if (tvDuration != null) {
                    String durationStr = step.getFormattedDuration();
                    if (!durationStr.isEmpty()) {
                        tvDuration.setVisibility(View.VISIBLE);
                        tvDuration.setText(durationStr);
                        tvDuration.setTextColor(palette.textSecondary);
                    } else {
                        tvDuration.setVisibility(View.GONE);
                    }
                }
                if (dot != null) {
                    GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    if (step.getState() == ProgressVisualMission.StepState.ERROR) {
                        dotBg.setColor(palette.isDark ? 0xFFF87171 : 0xFFE53935);
                    } else {
                        dotBg.setColor(palette.accent);
                    }
                    dot.setBackground(dotBg);
                }
            }
            return;
        }

        layoutStepsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(getContext());
        ThemePalette palette = getPalette();

        for (int i = 0; i < steps.size(); i++) {
            ProgressVisualMission.Step step = steps.get(i);
            View itemView = inflater.inflate(R.layout.item_progress_visual_step, layoutStepsContainer, false);

            View dot = itemView.findViewById(R.id.view_step_dot);
            TextView tvTitle = itemView.findViewById(R.id.tv_step_title);
            TextView tvDuration = itemView.findViewById(R.id.tv_step_duration);

            tvTitle.setText(step.getTitle(getContext()));
            tvTitle.setTextColor(palette.primaryText);

            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);

            switch (step.getState()) {
                case RUNNING:
                    dotBg.setColor(palette.accent);
                    tvTitle.setTextColor(palette.accent);
                    break;
                case SUCCESS:
                case WARNING:
                    dotBg.setColor(palette.accent);
                    break;
                case ERROR:
                    int errColor = palette.isDark ? 0xFFF87171 : 0xFFE53935;
                    dotBg.setColor(errColor);
                    tvTitle.setTextColor(errColor);
                    break;
            }
            dot.setBackground(dotBg);

            String durationStr = step.getFormattedDuration();
            if (!durationStr.isEmpty()) {
                tvDuration.setVisibility(View.VISIBLE);
                tvDuration.setText(durationStr);
                tvDuration.setTextColor(palette.textSecondary);
            } else {
                tvDuration.setVisibility(View.GONE);
            }

            layoutStepsContainer.addView(itemView);
        }
    }

    private void updateBookmarkBackground() {
        float density = getResources().getDisplayMetrics().density;
        ThemePalette palette = getPalette();

        float leftRadius = isExpanded ? (16 * density) : (18 * density);
        int strokeWidth = (int) Math.max(1, 1 * density);
        GradientDrawable bg = createBookmarkBackground(leftRadius, palette.cardBg, palette.divider, strokeWidth);
        setBackground(bg);
    }

    private GradientDrawable createBookmarkBackground(float leftRadiusPx, int fillColor, int strokeColor, int strokeWidthPx) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillColor);
        if (strokeWidthPx > 0) {
            bg.setStroke(strokeWidthPx, strokeColor);
        }
        bg.setCornerRadii(new float[]{
                leftRadiusPx, leftRadiusPx,
                0, 0,
                0, 0,
                leftRadiusPx, leftRadiusPx
        });
        return bg;
    }

    // =========================================================================
    // 主题适配
    // =========================================================================

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        updateBookmarkBackground();
        onApplyTheme(palette);
    }

    private ThemePalette getPalette() {
        if (currentPalette != null) {
            return currentPalette;
        }
        try {
            if (getContext() != null) {
                return ThemeManager.getInstance(getContext()).resolveAppPalette();
            }
        } catch (Throwable ignored) {}
        return ThemePalette.getDefault();
    }

    private void onApplyTheme(@NonNull ThemePalette palette) {
        if (ivCollapsedIcon != null) ivCollapsedIcon.setColorFilter(palette.textSecondary);
        if (ivExpandedCollapse != null) ivExpandedCollapse.setColorFilter(palette.textSecondary);
        if (dividerExpanded != null) dividerExpanded.setBackgroundColor(palette.divider);

        if (currentMission != null) {
            onBindMissionData(currentMission);
        }
    }
}
