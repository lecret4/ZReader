package io.github.lecret4.zreader.common.progress;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

/**
 * 作品卡片内部进度可视化视图 (CardProgressVisualView)
 * <p>
 * 契约规范 (严格参照 plan/card_progress_visual_styles.html)：
 * 1. 翻译中 (Running): 复古虚线微戳 + 转圈微标 + 状态词 (无计时，无背景底色仅有边框)；
 * 2. 翻译完成直接隐藏 (无需显示"已翻译"状态)；
 * 3. 翻译失败 (Error):
 *    - 顶行: "翻译失败" (来自 mission.getTitle()，仅标题文本使用红色 errorInfo，无计时)；
 *    - 分割线 1: 细实线 divider；
 *    - 中间行: 简短错误原因 (显示 mission.getErrorDetail() 即 info，次要文字颜色 textSecondary，支持自动换行)；
 *    - 分割线 2: 细实线 divider；
 *    - 底行: "⟳ 重试" (无按键边框，水平居中，自然嵌入，点击触发重试)；
 *    - 外框保留精致虚线边框，无背景底色，仅有边框，不随错误全框变红。
 * 4. 垂直居中、水平贴右；宽度固定 80dp，出现或切换状态不挤压左侧同人圈；高度随内容自适应。
 */
public class CardProgressVisualView extends FrameLayout implements Themable, ProgressVisualMission.MissionListener {

    public interface OnRetryClickListener {
        void onRetry();
    }

    private View layoutRunning;
    private ProgressBar pbRunning;
    private TextView tvRunningText;

    private View layoutError;
    private TextView tvErrorTitle;
    private View dividerError1;
    private TextView tvErrorReason;
    private View dividerError2;
    private View layoutRetryBtn;
    private TextView tvRetryAction;

    private ProgressVisualMission currentMission;
    private ThemePalette currentPalette;
    private OnRetryClickListener retryClickListener;

    public CardProgressVisualView(@NonNull Context context) {
        this(context, null);
    }

    public CardProgressVisualView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CardProgressVisualView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        LayoutInflater.from(getContext()).inflate(R.layout.layout_card_progress_visual, this, true);

        layoutRunning = findViewById(R.id.layout_card_running);
        pbRunning = findViewById(R.id.pb_card_running);
        tvRunningText = findViewById(R.id.tv_card_running_text);

        layoutError = findViewById(R.id.layout_card_error);
        tvErrorTitle = findViewById(R.id.tv_card_error_title);
        dividerError1 = findViewById(R.id.divider_card_error_1);
        tvErrorReason = findViewById(R.id.tv_card_error_reason);
        dividerError2 = findViewById(R.id.divider_card_error_2);
        layoutRetryBtn = findViewById(R.id.layout_card_retry_btn);
        tvRetryAction = findViewById(R.id.tv_card_retry_action);

        if (layoutRetryBtn != null) {
            layoutRetryBtn.setOnClickListener(v -> handleRetry());
        }

        setVisibility(View.GONE);
        updateStyle();
    }

    public void setOnRetryClickListener(@Nullable OnRetryClickListener listener) {
        this.retryClickListener = listener;
    }

    private void handleRetry() {
        if (retryClickListener != null) {
            retryClickListener.onRetry();
        } else if (currentMission != null) {
            currentMission.retry();
        }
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
            updateMissionUi(currentMission);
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

        if (currentMission != null) {
            currentMission.removeListener(this);
        }
    }

    public void bindMission(@Nullable ProgressVisualMission mission) {
        if (this.currentMission == mission && mission != null) {
            updateMissionUi(mission);
            return;
        }

        if (this.currentMission != null) {
            this.currentMission.removeListener(this);
        }

        this.currentMission = mission;

        if (mission == null) {
            unbind();
            return;
        }

        mission.addListener(this);
        updateMissionUi(mission);
    }

    public void unbind() {
        if (this.currentMission != null) {
            this.currentMission.removeListener(this);
            this.currentMission = null;
        }
        setVisibility(View.GONE);
    }

    @Override
    public void onMissionStarted(@NonNull ProgressVisualMission mission) {
        if (mission != currentMission) return;
        post(() -> updateMissionUi(mission));
    }

    @Override
    public void onStepUpdated(@NonNull ProgressVisualMission mission, @NonNull ProgressVisualMission.Step currentStep) {
        if (mission != currentMission) return;
        post(() -> updateMissionUi(mission));
    }

    @Override
    public void onMissionCompleted(@NonNull ProgressVisualMission mission, boolean success, @NonNull io.github.lecret4.zreader.common.text.UiText summary) {
        if (mission != currentMission) return;
        post(() -> updateMissionUi(mission));
    }

    private void updateMissionUi(@NonNull ProgressVisualMission mission) {
        android.content.Context ctx = getContext();
        if (mission.isRunning()) {
            setVisibility(View.VISIBLE);
            if (layoutRunning != null) layoutRunning.setVisibility(View.VISIBLE);
            if (layoutError != null) layoutError.setVisibility(View.GONE);

            if (tvRunningText != null) {
                String title = mission.getTitle(ctx);
                tvRunningText.setText(!title.isEmpty() ? title : ctx.getString(io.github.lecret4.zreader.R.string.progress_default_running));
            }

        } else if (mission.isSuccess()) {
            // 翻译完成直接隐藏，无需显示已翻译
            setVisibility(View.GONE);

        } else if (mission.isError()) {
            setVisibility(View.VISIBLE);
            if (layoutRunning != null) layoutRunning.setVisibility(View.GONE);
            if (layoutError != null) layoutError.setVisibility(View.VISIBLE);

            if (tvErrorTitle != null) {
                String title = mission.getTitle(ctx);
                tvErrorTitle.setText(!title.isEmpty() ? title : ctx.getString(io.github.lecret4.zreader.R.string.progress_default_error_title));
            }

            if (tvErrorReason != null) {
                // 必须显示 info (errorDetail)，而不是 title (errorSummary)
                String reason = mission.getErrorDetail(ctx);
                if (reason == null || reason.trim().isEmpty()) {
                    reason = ctx.getString(io.github.lecret4.zreader.R.string.progress_default_error_reason);
                }
                tvErrorReason.setText(reason);
            }
        } else {
            setVisibility(View.GONE);
        }

        updateStyle();
    }

    private void updateStyle() {
        ThemePalette palette = getPalette();
        float density = getResources().getDisplayMetrics().density;
        int strokeWidth = Math.max(1, (int) (1.2f * density));
        float dashWidth = 3f * density;
        float dashGap = 2f * density;

        // 1. 翻译中样式 (无背景底色，仅保留虚线边框)
        if (layoutRunning != null) {
            GradientDrawable runningBg = new GradientDrawable();
            runningBg.setCornerRadius(3f * density);
            runningBg.setColor(Color.TRANSPARENT);
            runningBg.setStroke(strokeWidth, palette.accent, dashWidth, dashGap);
            layoutRunning.setBackground(runningBg);
        }
        if (pbRunning != null) {
            pbRunning.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvRunningText != null) {
            tvRunningText.setTextColor(palette.accent);
        }

        // 2. 翻译失败样式 (无背景底色，仅保留虚线边框，仅标题使用错误红)
        if (layoutError != null) {
            GradientDrawable errorBg = new GradientDrawable();
            errorBg.setCornerRadius(4f * density);
            errorBg.setColor(Color.TRANSPARENT);
            errorBg.setStroke(strokeWidth, palette.accent, dashWidth, dashGap);
            layoutError.setBackground(errorBg);
        }
        if (tvErrorTitle != null) {
            tvErrorTitle.setTextColor(palette.errorInfo); // ★ 仅此行文本使用红色 (错误信息颜色)
        }
        if (dividerError1 != null) {
            dividerError1.setBackgroundColor(palette.divider);
        }
        if (tvErrorReason != null) {
            tvErrorReason.setTextColor(palette.textSecondary); // ★ 错误原因使用次要文字颜色 (info)
        }
        if (dividerError2 != null) {
            dividerError2.setBackgroundColor(palette.divider);
        }
        if (tvRetryAction != null) {
            tvRetryAction.setTextColor(palette.primaryText); // ★ 重试操作使用主要文字颜色
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        updateStyle();
    }

    private ThemePalette getPalette() {
        if (currentPalette != null) {
            return currentPalette;
        }
        try {
            if (getContext() != null) {
                return ThemeManager.getInstance(getContext()).resolveAo3BrowsePalette();
            }
        } catch (Throwable ignored) {}
        return ThemePalette.getDefault();
    }
}
