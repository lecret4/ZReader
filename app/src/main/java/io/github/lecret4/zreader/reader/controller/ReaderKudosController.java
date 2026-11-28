package io.github.lecret4.zreader.reader.controller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3LaterKudosManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkKudosManager;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.theme.ReaderThemePalette;

/**
 * 阅读器点赞悬浮按钮控制器 (ReaderKudosController)
 * <p>
 * 视觉方案：方案 A · 金石印章与文学微浮雕 (Ink Stamp & Tactile Letterpress)
 * <p>
 * 核心特征：
 * 1. 结构层级：外层圆形微浮雕底板 + 内圈同心虚线暗纹印槽 (Double-rim Carving Motif) + 顶边微高光倒角；
 * 2. 触控质感：按下时呈现高阻尼下沉（Scale 0.91 + Y轴微下陷 1.5dp + 投影收缩）；
 * 3. 释放回弹：钤印弹性过冲回弹（Scale Overshoot 1.8f），并在纸面荡开一层克制的朱砂墨晕扩散波（Organic Ink Bloom）；
 * 4. 墨环等待：极简旋转墨环 Loading 动效，期间静默禁止并发提交，不进行多余 Toast 干扰；
 * 5. 定稿离场：成功或已点赞后，按键瞬间转为朱砂定稿印信（外扩定稿 1.15x），随后微向上浮动并优雅淡出；
 * 6. 统一提示：
 *    - 成功：Toast("Kudos已成功送达作者！")
 *    - 已点赞：Toast("你已经点过赞了哦 :)")
 *    - 失败/异常：Toast("点赞失败，已移至稍后再赞中") 并重置按键（附带轻微水平摇晃警示）；
 * 7. 纯调色盘驱动：严格对标 ReaderThemePalette 5 大主题色，完全解耦具体主题枚举。
 */
public class ReaderKudosController {

    private final Context context;
    private final View rootLayout;
    private final FrameLayout anchorContainer;
    private final FrameLayout btnReaderKudos;
    private final View vKudosInkBloom;
    private final View kudosBtnBg;
    private final View kudosBtnInnerRing;
    private final View kudosBtnHighlight;
    private final ImageView ivKudosIcon;
    private final ProgressBar pbKudosLoading;

    private String currentWorkId;
    private String currentWorkTitle;
    private ReaderThemePalette currentPalette;

    private boolean isOverlayVisible = false;
    private boolean isDrawerOpen = false;
    private boolean isLoading = false;
    private int currentNavBarHeight = 0;

    private final Ao3WorkKudosManager.OnKudosStateChangedListener kudosStateListener =
            (workId, loading, kudoed) -> handleExternalKudosStateChanged(workId, loading, kudoed);

    public ReaderKudosController(@NonNull View root) {
        this.rootLayout = root;
        this.context = root.getContext();

        this.anchorContainer = root.findViewById(R.id.kudos_anchor_container);
        this.btnReaderKudos = root.findViewById(R.id.btn_reader_kudos);
        this.vKudosInkBloom = root.findViewById(R.id.v_kudos_ink_bloom);
        this.kudosBtnBg = root.findViewById(R.id.kudos_btn_bg);
        this.kudosBtnInnerRing = root.findViewById(R.id.kudos_btn_inner_ring);
        this.kudosBtnHighlight = root.findViewById(R.id.kudos_btn_highlight);
        this.ivKudosIcon = root.findViewById(R.id.iv_kudos_icon);
        this.pbKudosLoading = root.findViewById(R.id.pb_kudos_loading);

        initInteractions();
    }

    private void initInteractions() {
        if (btnReaderKudos == null) return;

        // 方案 A：金石印章阻尼下沉与弹性过冲触控动效
        btnReaderKudos.setOnTouchListener((v, event) -> {
            if (!v.isEnabled() || isLoading) return false;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    // 1. 金石下沉阻尼感 (Scale 0.91, TranslationY +1.5dp, 降低外投影至 1.5dp)
                    v.animate()
                            .scaleX(0.91f)
                            .scaleY(0.91f)
                            .translationY(dpToPx(1.5f))
                            .setDuration(90)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    if (kudosBtnInnerRing != null) {
                        kudosBtnInnerRing.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                    }
                    if (ivKudosIcon != null) {
                        ivKudosIcon.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                    }
                    v.setElevation(dpToPx(1.5f));
                    break;
                case MotionEvent.ACTION_UP:
                    // 2. 钤印弹性过冲回弹 (Scale Overshoot 1.8f, TranslationY 0, 恢复外投影至 4dp)
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .translationY(0f)
                            .setDuration(280)
                            .setInterpolator(new OvershootInterpolator(1.8f))
                            .start();
                    if (kudosBtnInnerRing != null) {
                        kudosBtnInnerRing.animate().scaleX(1.0f).scaleY(1.0f).setDuration(280).start();
                    }
                    if (ivKudosIcon != null) {
                        ivKudosIcon.animate().scaleX(1.0f).scaleY(1.0f).setDuration(280).start();
                    }
                    v.setElevation(dpToPx(4f));
                    // 抬起释放时触发纸上朱砂墨晕扩散波
                    triggerInkBloomWave();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .translationY(0f)
                            .setDuration(160)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    if (kudosBtnInnerRing != null) {
                        kudosBtnInnerRing.animate().scaleX(1.0f).scaleY(1.0f).setDuration(160).start();
                    }
                    if (ivKudosIcon != null) {
                        ivKudosIcon.animate().scaleX(1.0f).scaleY(1.0f).setDuration(160).start();
                    }
                    v.setElevation(dpToPx(4f));
                    break;
            }
            return false;
        });

        // 点击触发点赞操作
        btnReaderKudos.setOnClickListener(v -> performKudos());

        // 与 24 小时点赞状态管理器双向实时同步（章节内嵌点赞按钮与右下角悬浮按钮联动）
        Ao3WorkKudosManager.getInstance(context).addListener(kudosStateListener);
        btnReaderKudos.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                Ao3WorkKudosManager.getInstance(context).addListener(kudosStateListener);
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                Ao3WorkKudosManager.getInstance(context).removeListener(kudosStateListener);
            }
        });
    }

    public void release() {
        Ao3WorkKudosManager.getInstance(context).removeListener(kudosStateListener);
    }

    private void handleExternalKudosStateChanged(@NonNull String workId, boolean loading, boolean kudoed) {
        if (currentWorkId == null || !currentWorkId.equals(workId)) {
            return;
        }
        runOnUiThread(() -> {
            if (currentWorkId == null || !currentWorkId.equals(workId)) {
                return;
            }
            if (kudoed) {
                playSuccessExitAnimation();
            } else if (loading) {
                if (!isLoading) {
                    setLoadingState(true);
                }
            } else {
                resetLoadingState();
            }
        });
    }

    private void runOnUiThread(@NonNull Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            rootLayout.post(action);
        }
    }

    private static void cancelViewAnimator(@Nullable View view) {
        if (view != null) {
            view.animate().withEndAction(null).cancel();
        }
    }

    /**
     * 方案 A 触发纸上朱砂墨晕扩散波
     */
    private void triggerInkBloomWave() {
        if (vKudosInkBloom == null) return;
        vKudosInkBloom.setVisibility(View.VISIBLE);
        vKudosInkBloom.setScaleX(0.85f);
        vKudosInkBloom.setScaleY(0.85f);
        vKudosInkBloom.setAlpha(0.65f);
        vKudosInkBloom.animate()
                .scaleX(2.5f)
                .scaleY(2.5f)
                .alpha(0f)
                .setDuration(480)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    if (vKudosInkBloom != null) {
                        vKudosInkBloom.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    /**
     * 设置当前阅读作品的 workId 与标题
     */
    public void setWorkInfo(@Nullable String workId, @Nullable String workTitle) {
        this.currentWorkId = (workId != null && !workId.trim().isEmpty()) ? workId.trim() : null;
        this.currentWorkTitle = workTitle;
        android.util.Log.d("ReaderKudos", "setWorkInfo: workId=" + currentWorkId + ", title=" + workTitle + ", shouldBeVisible=" + shouldBeVisible());

        boolean remoteLoading = Ao3WorkKudosManager.getInstance(context).isLoading(currentWorkId);
        if (remoteLoading) {
            setLoadingState(true);
        } else if (isLoading) {
            resetLoadingState();
        }

        View targetView = getView();
        if (targetView != null) {
            if (!shouldBeVisible()) {
                targetView.setVisibility(View.GONE);
            } else if (isOverlayVisible && !isDrawerOpen) {
                show(false);
            }
        }
    }

    @Nullable
    public String getWorkId() {
        return currentWorkId;
    }

    /**
     * 当前按键是否具备展示资格：存在 workId 且最近 24 小时内未曾点过赞
     */
    public boolean shouldBeVisible() {
        if (currentWorkId == null || currentWorkId.isEmpty()) {
            return false;
        }
        return !Ao3WorkKudosManager.getInstance(context).isKudoed(currentWorkId);
    }

    /**
     * 呼出点赞悬浮按键（与底部控制台联动）
     */
    public void show() {
        show(true);
    }

    public void show(boolean animate) {
        this.isOverlayVisible = true;
        View targetView = getView();
        android.util.Log.d("ReaderKudos", "show(animate=" + animate + "): shouldBeVisible=" + shouldBeVisible() + ", isDrawerOpen=" + isDrawerOpen + ", targetView=" + targetView);
        if (targetView == null || !shouldBeVisible() || isDrawerOpen) {
            return;
        }

        targetView.setVisibility(View.VISIBLE);
        if (animate) {
            targetView.setAlpha(0f);
            targetView.setTranslationY(dpToPx(36f));
            targetView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(null)
                    .start();
        } else {
            targetView.setAlpha(1f);
            targetView.setTranslationY(0f);
        }
    }

    /**
     * 收起隐藏点赞悬浮按键
     */
    public void hide() {
        this.isOverlayVisible = false;
        View targetView = getView();
        if (targetView == null || targetView.getVisibility() != View.VISIBLE) {
            return;
        }

        targetView.animate()
                .alpha(0f)
                .translationY(dpToPx(36f))
                .setDuration(200)
                .setInterpolator(new AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        targetView.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    /**
     * 抽屉展开/关闭状态同步联动
     */
    public void onDrawerStateChanged(boolean isOpen) {
        this.isDrawerOpen = isOpen;
        View targetView = getView();
        if (targetView == null) return;

        if (isOpen) {
            if (targetView.getVisibility() == View.VISIBLE) {
                targetView.animate()
                        .alpha(0f)
                        .setDuration(160)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                targetView.setVisibility(View.GONE);
                            }
                        })
                        .start();
            }
        } else {
            if (isOverlayVisible && shouldBeVisible()) {
                targetView.setVisibility(View.VISIBLE);
                targetView.setAlpha(0f);
                targetView.setTranslationY(0f);
                targetView.animate()
                        .alpha(1f)
                        .setDuration(200)
                        .setListener(null)
                        .start();
            }
        }
    }

    /**
     * 响应系统导航栏高度动态变化，确保贴合底座上方
     */
    public void setNavBarHeight(int navBarHeight) {
        this.currentNavBarHeight = Math.max(0, navBarHeight);
        View targetView = getView();
        if (targetView != null && targetView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) targetView.getLayoutParams();
            // 底座高度：进度区 44dp + 分割线 1dp + 按钮行 52dp = 97dp + 悬浮间距 14dp = 111dp
            int targetMarginBottom = dpToPx(111f) + currentNavBarHeight;
            if (lp.bottomMargin != targetMarginBottom) {
                lp.bottomMargin = targetMarginBottom;
                targetView.setLayoutParams(lp);
            }
        }
    }

    /**
     * 执行点赞网络提交与 UI 状态扭转
     * 注：点击后不进行 Toast 提示；当结果返回后再进行 Toast 汇报
     */
    private void performKudos() {
        Ao3WorkKudosManager kudosManager = Ao3WorkKudosManager.getInstance(context);
        if (isLoading || currentWorkId == null
                || kudosManager.isLoading(currentWorkId)
                || kudosManager.isKudoed(currentWorkId)) {
            return;
        }

        final String targetWorkId = currentWorkId;
        final String targetWorkTitle = currentWorkTitle;

        // 1. 切换为 Loading 状态并同步至点赞状态管理器，防止并发重复点击
        kudosManager.setLoading(targetWorkId, true);
        if (!isLoading) {
            setLoadingState(true);
        }

        // 2. 提交后端请求
        Ao3DataManager.getInstance(context).postKudos(targetWorkId, null, new Ao3ApiService.Callback<Ao3KudosResult>() {
            @Override
            public void onSuccess(Ao3KudosResult result) {
                if (result == null) {
                    Ao3LaterKudosManager.getInstance(context).enqueueFailed(
                            targetWorkId, targetWorkTitle, null, context.getString(R.string.ao3_kudos_err_no_response));
                    handleKudosFailure(targetWorkId, context.getString(R.string.ao3_kudos_failed_moved_later_toast));
                    return;
                }

                if (result.getStatus() == Ao3KudosResult.Status.SUCCESS) {
                    Ao3LaterKudosManager.getInstance(context).removeByWorkId(targetWorkId);
                    handleKudosSuccess(targetWorkId, context.getString(R.string.ao3_kudos_success_toast));
                } else if (result.getStatus() == Ao3KudosResult.Status.ALREADY_GIVEN) {
                    Ao3LaterKudosManager.getInstance(context).removeByWorkId(targetWorkId);
                    handleKudosAlreadyGiven(targetWorkId, context.getString(R.string.ao3_kudos_already_given_toast));
                } else {
                    Ao3LaterKudosManager.getInstance(context).enqueueFailed(
                            targetWorkId, targetWorkTitle, null, result.getMessage().resolve(context));
                    handleKudosFailure(targetWorkId, Ao3LaterKudosManager.resolveManualFailureToast(result).resolve(context));
                }
            }

            @Override
            public void onError(Throwable error) {
                String reason = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                        ? error.getMessage().trim()
                        : context.getString(R.string.ao3_err_network_connect_failed);
                Ao3LaterKudosManager.getInstance(context).enqueueFailed(
                        targetWorkId, targetWorkTitle, null, reason);
                handleKudosFailure(targetWorkId, context.getString(R.string.ao3_kudos_failed_moved_later_toast));
            }
        });
    }

    private void setLoadingState(boolean loading) {
        this.isLoading = loading;
        if (btnReaderKudos == null) return;

        btnReaderKudos.setEnabled(!loading);

        if (loading) {
            if (ivKudosIcon != null) {
                cancelViewAnimator(ivKudosIcon);
                ivKudosIcon.setVisibility(View.VISIBLE);
                ivKudosIcon.animate()
                        .alpha(0f)
                        .scaleX(0.2f)
                        .scaleY(0.2f)
                        .setDuration(150)
                        .withEndAction(() -> {
                            if (isLoading && ivKudosIcon != null) {
                                ivKudosIcon.setVisibility(View.GONE);
                            }
                        })
                        .start();
            }
            if (pbKudosLoading != null) {
                cancelViewAnimator(pbKudosLoading);
                pbKudosLoading.setScaleX(0.2f);
                pbKudosLoading.setScaleY(0.2f);
                pbKudosLoading.setAlpha(0f);
                pbKudosLoading.setVisibility(View.VISIBLE);
                pbKudosLoading.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(160)
                        .start();
            }
        } else {
            resetLoadingState();
        }
    }

    private void resetLoadingState() {
        this.isLoading = false;
        if (btnReaderKudos != null) {
            cancelViewAnimator(btnReaderKudos);
            btnReaderKudos.setEnabled(true);
            btnReaderKudos.setClickable(true);
            btnReaderKudos.setAlpha(1f);
            btnReaderKudos.setScaleX(1f);
            btnReaderKudos.setScaleY(1f);
            btnReaderKudos.setTranslationX(0f);
            btnReaderKudos.setTranslationY(0f);
        }
        if (kudosBtnInnerRing != null) {
            cancelViewAnimator(kudosBtnInnerRing);
            kudosBtnInnerRing.setScaleX(1f);
            kudosBtnInnerRing.setScaleY(1f);
        }
        if (pbKudosLoading != null) {
            cancelViewAnimator(pbKudosLoading);
            pbKudosLoading.setVisibility(View.GONE);
            pbKudosLoading.setAlpha(1f);
            pbKudosLoading.setScaleX(1f);
            pbKudosLoading.setScaleY(1f);
        }
        if (ivKudosIcon != null) {
            cancelViewAnimator(ivKudosIcon);
            ivKudosIcon.setVisibility(View.VISIBLE);
            ivKudosIcon.setAlpha(1f);
            ivKudosIcon.setScaleX(1f);
            ivKudosIcon.setScaleY(1f);
        }
        if (currentPalette != null) {
            applyTheme(currentPalette);
        }
    }

    /**
     * 点赞成功：持久化记录 24 小时已赞状态，展示 Toast，并执行方案 A 朱砂印章定稿与优雅淡出动效
     */
    private void handleKudosSuccess(String workId, String message) {
        runOnUiThread(() -> {
            if (workId != null) {
                Ao3WorkKudosManager.getInstance(context).markKudoed(workId);
            }

            if (message != null && !message.isEmpty()) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }

            if (workId != null && workId.equals(currentWorkId)) {
                playSuccessExitAnimation();
            }
        });
    }

    /**
     * 已经点过赞：同样持久化记录 24 小时已赞状态，展示 Toast，并执行方案 A 优雅淡出动效
     */
    private void handleKudosAlreadyGiven(String workId, String message) {
        runOnUiThread(() -> {
            if (workId != null) {
                Ao3WorkKudosManager.getInstance(context).markKudoed(workId);
            }

            if (message != null && !message.isEmpty()) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }

            if (workId != null && workId.equals(currentWorkId)) {
                playSuccessExitAnimation();
            }
        });
    }

    /**
     * 方案 A 专属成功钤印与离场动效：
     * 1. 印章瞬间化为朱砂红定稿外观，手势图标转为纯白；
     * 2. 先轻微外扩定稿 (1.15x)，再微向上浮动并缩小淡出 (0.65x, -8dp)。
     */
    private void playSuccessExitAnimation() {
        this.isLoading = false;
        View targetView = getView();
        if (targetView == null || targetView.getVisibility() != View.VISIBLE) {
            resetLoadingState();
            if (targetView != null) targetView.setVisibility(View.GONE);
            return;
        }

        // 1. 切换为方案 A 朱砂印章定稿外观 (Cinnabar Stamp Motif)
        if (pbKudosLoading != null) {
            cancelViewAnimator(pbKudosLoading);
            pbKudosLoading.setVisibility(View.GONE);
        }
        int cinnabar = getCinnabarColor();
        if (kudosBtnBg != null) {
            GradientDrawable successBg = new GradientDrawable();
            successBg.setShape(GradientDrawable.OVAL);
            successBg.setColor(cinnabar);
            successBg.setStroke(dpToPx(1.5f), cinnabar);
            kudosBtnBg.setBackground(successBg);
        }
        if (kudosBtnInnerRing != null) {
            GradientDrawable successRing = new GradientDrawable();
            successRing.setShape(GradientDrawable.OVAL);
            successRing.setColor(Color.TRANSPARENT);
            successRing.setStroke(dpToPx(1f), 0x66FFFFFF, dpToPx(3f), dpToPx(2.5f));
            kudosBtnInnerRing.setBackground(successRing);
        }
        if (ivKudosIcon != null) {
            cancelViewAnimator(ivKudosIcon);
            ivKudosIcon.setVisibility(View.VISIBLE);
            ivKudosIcon.setColorFilter(Color.WHITE);
            ivKudosIcon.setAlpha(1f);
            ivKudosIcon.setScaleX(1f);
            ivKudosIcon.setScaleY(1f);
        }

        // 2. 方案 A 专属离场动效：先轻微外扩定稿 (1.15x, 120ms)，再微向上浮动并缩小淡出 (0.65x, -8dp, 240ms)
        if (btnReaderKudos != null) {
            btnReaderKudos.animate()
                    .scaleX(1.15f)
                    .scaleY(1.15f)
                    .setDuration(120)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        btnReaderKudos.animate()
                                .scaleX(0.65f)
                                .scaleY(0.65f)
                                .translationY(-dpToPx(8f))
                                .alpha(0f)
                                .setDuration(240)
                                .setInterpolator(new AccelerateInterpolator())
                                .withEndAction(() -> {
                                    targetView.setVisibility(View.GONE);
                                    btnReaderKudos.setScaleX(1f);
                                    btnReaderKudos.setScaleY(1f);
                                    btnReaderKudos.setTranslationY(0f);
                                    btnReaderKudos.setAlpha(1f);
                                    btnReaderKudos.setElevation(dpToPx(4f));
                                    resetLoadingState();
                                })
                                .start();
                    })
                    .start();
        } else {
            targetView.setVisibility(View.GONE);
            resetLoadingState();
        }
    }

    /**
     * 点赞失败或限制：恢复按钮可点击状态，提示"点赞失败，已移至稍后再赞中"，并给予定向轻微晃动警示
     */
    private void handleKudosFailure(String workId, String errorMessage) {
        runOnUiThread(() -> {
            if (workId != null) {
                Ao3WorkKudosManager.getInstance(context).setLoading(workId, false);
            }

            if (errorMessage != null && !errorMessage.isEmpty()) {
                Toast.makeText(context, errorMessage, Toast.LENGTH_SHORT).show();
            }

            if (workId != null && workId.equals(currentWorkId)) {
                resetLoadingState();
                if (btnReaderKudos != null && btnReaderKudos.getVisibility() == View.VISIBLE) {
                    // 方案 A 失败定向轻微晃动 (Subtle Shake)
                    PropertyValuesHolder pvhX = PropertyValuesHolder.ofFloat(
                            View.TRANSLATION_X, 0, -dpToPx(6f), dpToPx(6f), -dpToPx(4f), dpToPx(4f), -dpToPx(2f), dpToPx(2f), 0);
                    ObjectAnimator shakeAnim = ObjectAnimator.ofPropertyValuesHolder(btnReaderKudos, pvhX);
                    shakeAnim.setDuration(380);
                    shakeAnim.start();
                }
            }
        });
    }

    /**
     * 严格接入主题统一调色盘，纯色块驱动，适配 5 大阅读主题
     */
    public void applyTheme(@NonNull ReaderThemePalette palette) {
        this.currentPalette = palette;
        if (btnReaderKudos == null) return;

        int cinnabar = getCinnabarColor();

        // 1. 外层圆形微浮雕底板
        if (kudosBtnBg != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(palette.cardBg);
            bg.setStroke(dpToPx(1.5f), palette.carveBorder);
            kudosBtnBg.setBackground(bg);
        }

        // 2. 内圈同心虚线暗纹印槽 (Double-rim Carving Motif)
        if (kudosBtnInnerRing != null) {
            GradientDrawable innerRing = new GradientDrawable();
            innerRing.setShape(GradientDrawable.OVAL);
            innerRing.setColor(Color.TRANSPARENT);
            int subtleBorder = (palette.carveBorder & 0x00FFFFFF) | (palette.isDark ? 0x59000000 : 0x48000000);
            innerRing.setStroke(dpToPx(1f), subtleBorder, dpToPx(3f), dpToPx(2.5f));
            kudosBtnInnerRing.setBackground(innerRing);
        }

        // 3. 顶边倒角微高光层 (Letterpress Bevel Highlight)
        if (kudosBtnHighlight != null) {
            int highlightStart = palette.isDark ? 0x22FFFFFF : 0x55FFFFFF;
            int highlightEnd = palette.isDark ? 0x33000000 : 0x10000000;
            GradientDrawable highlight = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ highlightStart, 0x00FFFFFF, highlightEnd }
            );
            highlight.setShape(GradientDrawable.OVAL);
            kudosBtnHighlight.setBackground(highlight);
        }

        // 4. 纸上朱砂墨晕扩散波底色
        if (vKudosInkBloom != null) {
            GradientDrawable bloom = new GradientDrawable();
            bloom.setShape(GradientDrawable.OVAL);
            bloom.setColor((cinnabar & 0x00FFFFFF) | 0x55000000);
            vKudosInkBloom.setBackground(bloom);
        }

        // 5. 主体文学手势印文图标
        if (ivKudosIcon != null) {
            ivKudosIcon.setColorFilter(palette.accentPrimary);
        }

        // 6. 简约旋转墨环 Loading
        if (pbKudosLoading != null) {
            pbKudosLoading.setIndeterminateTintList(ColorStateList.valueOf(cinnabar));
        }
    }

    private int getCinnabarColor() {
        if (currentPalette != null) {
            return currentPalette.isDark ? 0xFFE05A47 : 0xFFA83626;
        }
        return 0xFFA83626;
    }

    public View getView() {
        return anchorContainer != null ? anchorContainer : btnReaderKudos;
    }

    public boolean isVisible() {
        View view = getView();
        return view != null && view.getVisibility() == View.VISIBLE;
    }

    private int dpToPx(float dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private int dpToPx(int dp) {
        return dpToPx((float) dp);
    }
}
