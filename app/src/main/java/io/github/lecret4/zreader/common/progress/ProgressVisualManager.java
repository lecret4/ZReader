package io.github.lecret4.zreader.common.progress;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.text.UiText;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进度可视化管理中枢 (ProgressVisualManager)
 * <p>
 * 职责：
 * 1. 统一调度全局任务与局部卡片任务的生命周期与可视化派发；
 * 2. 外部主调仅需与 Manager 及 ProgressVisualMission 交互；
 * 3. 负责 RecyclerView 中 CardProgressVisualView 的被动弱引用绑定与解绑，杜绝复用串台与内存泄漏。
 */
public class ProgressVisualManager {

    private static volatile ProgressVisualManager sInstance;

    private volatile ProgressVisualMission activeGlobalMission = null;
    private final Map<String, ProgressVisualMission> activeTargetMissions = new ConcurrentHashMap<>();
    private final Map<String, WeakReference<CardProgressVisualView>> boundTargetViews = new ConcurrentHashMap<>();

    public static ProgressVisualManager getInstance() {
        if (sInstance == null) {
            synchronized (ProgressVisualManager.class) {
                if (sInstance == null) {
                    sInstance = new ProgressVisualManager();
                }
            }
        }
        return sInstance;
    }

    private ProgressVisualManager() {}

    // =========================================================================
    // 快速创建与注册接口
    // =========================================================================

    @NonNull
    public ProgressVisualMission startGlobal(@NonNull UiText title) {
        ProgressVisualMission mission = ProgressVisualMission.createGlobal(title);
        mission.start(title);
        register(mission);
        return mission;
    }

    @NonNull
    public ProgressVisualMission startForTarget(@NonNull String targetId, @NonNull UiText title) {
        ProgressVisualMission mission = ProgressVisualMission.createForTarget(targetId, title);
        mission.start(title);
        register(mission);
        return mission;
    }

    public void register(@NonNull ProgressVisualMission mission) {
        if (mission.getType() == ProgressVisualMission.Type.GLOBAL) {
            this.activeGlobalMission = mission;
            GlobalProgressVisualHost.getInstance().updateActiveMission(mission);
        } else {
            String targetId = mission.getTargetId();
            if (targetId != null) {
                activeTargetMissions.put(targetId, mission);
                WeakReference<CardProgressVisualView> viewRef = boundTargetViews.get(targetId);
                if (viewRef != null) {
                    CardProgressVisualView view = viewRef.get();
                    if (view != null) {
                        view.bindMission(mission);
                    }
                }
            }
        }
    }

    @Nullable
    public ProgressVisualMission getActiveGlobalMission() {
        return activeGlobalMission;
    }

    @Nullable
    public ProgressVisualMission getTargetMission(@NonNull String targetId) {
        return activeTargetMissions.get(targetId);
    }

    public void clearTargetMission(@NonNull String targetId) {
        activeTargetMissions.remove(targetId);
    }

    // =========================================================================
    // RecyclerView 目标视图绑定 (防串台 & 防内存泄漏)
    // =========================================================================

    /**
     * 在 onBindViewHolder 中绑定卡片视图与目标 ID
     */
    public void bindTarget(@NonNull String targetId, @NonNull CardProgressVisualView view) {
        boundTargetViews.put(targetId, new WeakReference<>(view));

        ProgressVisualMission mission = activeTargetMissions.get(targetId);
        if (mission != null) {
            if (mission.isRunning() || mission.isError()) {
                view.bindMission(mission);
                return;
            } else {
                activeTargetMissions.remove(targetId);
            }
        }
        view.unbind();
    }

    /**
     * 在 onViewRecycled 中解绑卡片视图
     */
    public void unbindTarget(@NonNull CardProgressVisualView view) {
        view.unbind();
        boundTargetViews.values().removeIf(ref -> {
            CardProgressVisualView v = ref.get();
            return v == null || v == view;
        });
    }
}
