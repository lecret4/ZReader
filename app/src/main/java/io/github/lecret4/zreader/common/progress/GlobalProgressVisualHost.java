package io.github.lecret4.zreader.common.progress;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/**
 * 全局进度可视化宿主管理器 (GlobalProgressVisualHost)
 * <p>
 * 依托 ActivityLifecycleCallbacks 自动将 GlobalProgressVisualView 挂载至顶层 Activity，
 * 并与 ProgressVisualManager 中的 activeGlobalMission 实时联动。
 */
public class GlobalProgressVisualHost implements Application.ActivityLifecycleCallbacks {

    private static volatile GlobalProgressVisualHost sInstance;
    private static final String TAG_GLOBAL_VISUAL_VIEW = "global_progress_visual_view";

    private WeakReference<Activity> currentActivityRef = null;
    private WeakReference<GlobalProgressVisualView> currentGlobalViewRef = null;

    public static GlobalProgressVisualHost getInstance() {
        if (sInstance == null) {
            synchronized (GlobalProgressVisualHost.class) {
                if (sInstance == null) {
                    sInstance = new GlobalProgressVisualHost();
                }
            }
        }
        return sInstance;
    }

    public static void init(@Nullable Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        if (app instanceof Application) {
            ((Application) app).registerActivityLifecycleCallbacks(getInstance());
        }
    }

    @Nullable
    public Activity getCurrentActivity() {
        return currentActivityRef != null ? currentActivityRef.get() : null;
    }

    @Nullable
    public GlobalProgressVisualView getCurrentGlobalView() {
        return currentGlobalViewRef != null ? currentGlobalViewRef.get() : null;
    }

    public void updateActiveMission(@Nullable ProgressVisualMission mission) {
        Runnable task = () -> {
            if (mission != null) {
                Activity activity = getCurrentActivity();
                GlobalProgressVisualView view = getCurrentGlobalView();
                if (activity != null && (view == null || view.getContext() != activity)) {
                    attachVisualViewToActivity(activity);
                }
            }
            GlobalProgressVisualView view = getCurrentGlobalView();
            if (view != null) {
                view.bindMission(mission);
            }
        };
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null && Looper.myLooper() != mainLooper) {
                new Handler(mainLooper).post(task);
                return;
            }
        } catch (Throwable ignored) {}
        task.run();
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}

    @Override
    public void onActivityStarted(@NonNull Activity activity) {}

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        currentActivityRef = new WeakReference<>(activity);
        if (ProgressVisualManager.getInstance().getActiveGlobalMission() != null) {
            attachVisualViewToActivity(activity);
        }
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (currentActivityRef != null && currentActivityRef.get() == activity) {
            currentActivityRef = null;
        }
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        if (currentActivityRef != null && currentActivityRef.get() == activity) {
            currentActivityRef = null;
        }
    }

    private void attachVisualViewToActivity(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        FrameLayout content = activity.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }

        View existing = content.findViewWithTag(TAG_GLOBAL_VISUAL_VIEW);
        GlobalProgressVisualView visualView;
        if (existing instanceof GlobalProgressVisualView) {
            visualView = (GlobalProgressVisualView) existing;
        } else {
            visualView = new GlobalProgressVisualView(activity);
            visualView.setTag(TAG_GLOBAL_VISUAL_VIEW);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
            );
            lp.gravity = Gravity.TOP | Gravity.END;
            float density = activity.getResources().getDisplayMetrics().density;
            lp.topMargin = (int) (56 * density);
            content.addView(visualView, lp);
        }

        currentGlobalViewRef = new WeakReference<>(visualView);

        // 同步当前正在运行的全局任务
        ProgressVisualMission activeMission = ProgressVisualManager.getInstance().getActiveGlobalMission();
        if (activeMission != null) {
            visualView.bindMission(activeMission);
        }
    }
}
