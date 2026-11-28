package io.github.lecret4.zreader.common.progress;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.text.UiText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 进度可视化统一任务模型 (ProgressVisualMission)
 * <p>
 * 职责：
 * 1. 统一管理任务的开始、步骤演进、成功完成与失败报错生命周期；
 * 2. 0 后台开销时间戳管理：不启动任何后台定时心跳，仅在调用点记录高精度时间戳；
 * 3. 区分瞬时步骤与耗时读秒步骤（通过 step 重载决定是否展示耗时）；
 * 4. 内置重试契约与防抖保护机制。
 */
public class ProgressVisualMission {

    public enum Type {
        GLOBAL,
        TARGET
    }

    public enum State {
        IDLE,
        RUNNING,
        SUCCESS,
        ERROR
    }

    public enum StepState {
        RUNNING,
        SUCCESS,
        WARNING,
        ERROR
    }

    /**
     * 单个步骤条目
     */
    public static class Step {
        private final UiText title;
        private final boolean trackDuration;
        private final long startTimestamp;
        private volatile long endTimestamp = 0;
        private volatile StepState state;

        public Step(@NonNull UiText title, boolean trackDuration, @NonNull StepState state) {
            this.title = title;
            this.trackDuration = trackDuration;
            this.startTimestamp = System.currentTimeMillis();
            this.state = state;
        }

        @NonNull
        public UiText getTitleText() {
            return title;
        }

        @NonNull
        public String getTitle(@Nullable Context context) {
            return title.resolveOrNullContext(context);
        }

        public boolean isTrackDuration() {
            return trackDuration;
        }

        public long getStartTimestamp() {
            return startTimestamp;
        }

        public long getEndTimestamp() {
            return endTimestamp;
        }

        public void finish(long endTimestamp, @NonNull StepState state) {
            this.endTimestamp = endTimestamp;
            this.state = state;
        }

        @NonNull
        public StepState getState() {
            return state;
        }

        public void setState(@NonNull StepState state) {
            this.state = state;
        }

        public boolean isRunning() {
            return state == StepState.RUNNING;
        }

        /**
         * 获取格式化耗时描述。
         * 若为瞬时步骤（trackDuration == false），始终返回空串；
         * 若为计时步骤，根据运行中/已结束计算具体耗时秒数。
         */
        @NonNull
        public String getFormattedDuration() {
            if (!trackDuration) {
                return "";
            }

            long now = System.currentTimeMillis();
            long elapsed = (endTimestamp > 0) ? (endTimestamp - startTimestamp) : (now - startTimestamp);
            if (elapsed < 0) elapsed = 0;

            if (isRunning()) {
                long sec = elapsed / 1000;
                return sec > 0 ? (sec + "s") : "";
            }

            if (elapsed < 1000) {
                return elapsed + "ms";
            } else if (elapsed < 10000) {
                return String.format(Locale.ROOT, "%.1fs", elapsed / 1000.0);
            } else {
                return (elapsed / 1000) + "s";
            }
        }
    }

    public interface MissionListener {
        void onMissionStarted(@NonNull ProgressVisualMission mission);
        void onStepUpdated(@NonNull ProgressVisualMission mission, @NonNull Step currentStep);
        void onMissionCompleted(@NonNull ProgressVisualMission mission, boolean success, @NonNull UiText summary);
    }

    private final Type type;
    @Nullable
    private final String targetId;
    private volatile UiText title;

    private volatile State state = State.IDLE;
    private final List<Step> steps = new CopyOnWriteArrayList<>();
    private final List<MissionListener> listeners = new CopyOnWriteArrayList<>();

    private volatile long startTime = 0;
    private volatile long endTime = 0;
    private volatile UiText completionSummary = UiText.empty();
    private volatile UiText errorSummary = UiText.empty();
    @Nullable
    private volatile UiText errorDetail = null;
    @Nullable
    private volatile Runnable retryAction = null;

    private static volatile Handler sMainHandler = null;

    public static ProgressVisualMission createGlobal(@NonNull UiText title) {
        return new ProgressVisualMission(Type.GLOBAL, null, title);
    }

    public static ProgressVisualMission createForTarget(@NonNull String targetId, @NonNull UiText title) {
        return new ProgressVisualMission(Type.TARGET, targetId, title);
    }

    public ProgressVisualMission(@NonNull Type type, @Nullable String targetId, @NonNull UiText title) {
        this.type = type;
        this.targetId = targetId;
        this.title = title;
    }

    @NonNull
    public Type getType() {
        return type;
    }

    @Nullable
    public String getTargetId() {
        return targetId;
    }

    @NonNull
    public UiText getTitleText() {
        return title;
    }

    @NonNull
    public String getTitle(@Nullable Context context) {
        return title.resolveOrNullContext(context);
    }

    @NonNull
    public State getState() {
        return state;
    }

    public boolean isRunning() {
        return state == State.RUNNING;
    }

    public boolean isCompleted() {
        return state == State.SUCCESS || state == State.ERROR;
    }

    public boolean isSuccess() {
        return state == State.SUCCESS;
    }

    public boolean isError() {
        return state == State.ERROR;
    }

    @NonNull
    public UiText getCompletionSummaryText() {
        return completionSummary;
    }

    @NonNull
    public String getCompletionSummary(@Nullable Context context) {
        return completionSummary.resolveOrNullContext(context);
    }

    @NonNull
    public UiText getErrorSummaryText() {
        return errorSummary;
    }

    @NonNull
    public String getErrorSummary(@Nullable Context context) {
        return errorSummary.resolveOrNullContext(context);
    }

    @Nullable
    public UiText getErrorDetailText() {
        return errorDetail;
    }

    @Nullable
    public String getErrorDetail(@Nullable Context context) {
        return errorDetail != null ? errorDetail.resolveOrNullContext(context) : null;
    }

    @NonNull
    public List<Step> getSteps() {
        return Collections.unmodifiableList(new ArrayList<>(steps));
    }

    @Nullable
    public Step getCurrentStep() {
        if (steps.isEmpty()) return null;
        return steps.get(steps.size() - 1);
    }

    public long getStartTime() {
        return startTime;
    }

    public long getEndTime() {
        return endTime;
    }

    /**
     * 获取任务整体消耗时间（秒）
     */
    public long getElapsedDurationSeconds() {
        if (startTime <= 0) return 0;
        long end = (endTime > 0) ? endTime : System.currentTimeMillis();
        return Math.max(0, (end - startTime) / 1000);
    }

    public void addListener(@NonNull MissionListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@NonNull MissionListener listener) {
        listeners.remove(listener);
    }

    // =========================================================================
    // 进度流转核心接口
    // =========================================================================

    /**
     * 启动任务
     *
     * @param title 任务主标题（如："正在加载第 2 页"、"下载离线语言包 (英语)"、"作品翻译"）
     */
    public ProgressVisualMission start(@NonNull UiText title) {
        return start(title, null, false);
    }

    /**
     * 启动任务并推入首个瞬时步骤
     */
    public ProgressVisualMission start(@NonNull UiText title, @Nullable UiText initialStepInfo) {
        return start(title, initialStepInfo, false);
    }

    /**
     * 启动任务，显式指定首个步骤是否开启耗时追踪
     */
    public ProgressVisualMission start(@NonNull UiText title, @Nullable UiText initialStepInfo, boolean trackDuration) {
        synchronized (this) {
            this.title = title;
            this.state = State.RUNNING;
            this.startTime = System.currentTimeMillis();
            this.endTime = 0;
            this.completionSummary = UiText.empty();
            this.errorSummary = UiText.empty();
            this.errorDetail = null;
            this.steps.clear();

            if (initialStepInfo != null && !initialStepInfo.isEmpty()) {
                Step firstStep = new Step(initialStepInfo, trackDuration, StepState.RUNNING);
                this.steps.add(firstStep);
            }
        }
        notifyMissionStarted();
        return this;
    }

    /**
     * 追加瞬时步骤（不读秒，耗时不展示）
     */
    public ProgressVisualMission step(@NonNull UiText info) {
        return step(info, false);
    }

    /**
     * 追加步骤，显式指定是否开启耗时追踪
     */
    public ProgressVisualMission step(@NonNull UiText info, boolean trackDuration) {
        return step(info, trackDuration, StepState.RUNNING);
    }

    /**
     * 追加耗时读秒步骤（开启读秒）
     */
    public ProgressVisualMission stepTimed(@NonNull UiText info) {
        return step(info, true, StepState.RUNNING);
    }

    /**
     * 追加具有特定状态的步骤
     */
    public ProgressVisualMission step(@NonNull UiText info, boolean trackDuration, @NonNull StepState stepState) {
        Step newStep;
        synchronized (this) {
            long now = System.currentTimeMillis();
            if (!steps.isEmpty()) {
                Step last = steps.get(steps.size() - 1);
                if (last.isRunning()) {
                    last.finish(now, StepState.SUCCESS);
                }
            }
            newStep = new Step(info, trackDuration, stepState);
            steps.add(newStep);
        }
        notifyStepUpdated(newStep);
        return this;
    }

    /**
     * 正常完成任务
     *
     * @param title 完成时的标题
     * @param info  详细完成说明或最终步骤信息（展示在展开后的步骤列表中）
     */
    public ProgressVisualMission end(@NonNull UiText title, @Nullable UiText info) {
        synchronized (this) {
            long now = System.currentTimeMillis();
            this.title = title;
            this.endTime = now;
            this.state = State.SUCCESS;
            this.completionSummary = (info != null && !info.isEmpty()) ? info : title;

            if (!steps.isEmpty()) {
                Step last = steps.get(steps.size() - 1);
                if (last.isRunning()) {
                    last.finish(now, StepState.SUCCESS);
                }
            }

            if (info != null && !info.isEmpty()) {
                if (steps.isEmpty() || !info.equals(steps.get(steps.size() - 1).getTitleText())) {
                    Step doneStep = new Step(info, false, StepState.SUCCESS);
                    doneStep.finish(now, StepState.SUCCESS);
                    steps.add(doneStep);
                }
            }
        }
        notifyMissionCompleted(true, title);
        return this;
    }

    public ProgressVisualMission end(@NonNull UiText title) {
        return end(title, null);
    }

    /**
     * 任务发生异常报错
     *
     * @param title 纯净的错误标题
     * @param info  详细错误信息，留到展开后展示
     */
    public ProgressVisualMission error(@NonNull UiText title, @Nullable UiText info) {
        synchronized (this) {
            if (this.state == State.ERROR) {
                return this; // 防重
            }
            long now = System.currentTimeMillis();
            this.title = title;
            this.endTime = now;
            this.state = State.ERROR;
            this.errorSummary = title;
            this.errorDetail = info;

            // 正在运行中的耗时步骤正常终止（结束计时，不标记为金色）
            if (!steps.isEmpty()) {
                Step last = steps.get(steps.size() - 1);
                if (last.isRunning()) {
                    last.finish(now, StepState.SUCCESS);
                }
            }

            // 将具体错误信息作为错误步骤追加，供展开后查看
            UiText errStepTitle = (info != null && !info.isEmpty()) ? info : title;
            if (steps.isEmpty() || !errStepTitle.equals(steps.get(steps.size() - 1).getTitleText())) {
                Step errStep = new Step(errStepTitle, false, StepState.ERROR);
                errStep.finish(now, StepState.ERROR);
                steps.add(errStep);
            }
        }
        notifyMissionCompleted(false, title);
        return this;
    }

    public ProgressVisualMission error(@NonNull UiText title) {
        return error(title, null);
    }

    // =========================================================================
    // 重试交互闭环
    // =========================================================================

    public ProgressVisualMission onRetry(@Nullable Runnable retryAction) {
        this.retryAction = retryAction;
        return this;
    }

    public boolean canRetry() {
        return isError() && retryAction != null;
    }

    /**
     * 触发重试操作（内置防抖保护）
     */
    public void retry() {
        Runnable actionToRun = null;
        synchronized (this) {
            if (state == State.RUNNING) {
                return; // 防抖，正在运行中不可重复触发
            }
            actionToRun = this.retryAction;
            this.state = State.RUNNING;
            this.startTime = System.currentTimeMillis();
            this.endTime = 0;
            this.errorSummary = UiText.empty();
            this.errorDetail = null;

            Step retryStep = new Step(UiText.res(io.github.lecret4.zreader.R.string.progress_retrying_request), true, StepState.RUNNING);
            this.steps.add(retryStep);
        }
        notifyStepUpdated(steps.get(steps.size() - 1));

        if (actionToRun != null) {
            final Runnable action = actionToRun;
            postOnMainThread(action);
        }
    }

    // =========================================================================
    // 线程安全派发
    // =========================================================================

    private void notifyMissionStarted() {
        postOnMainThread(() -> {
            for (MissionListener l : listeners) {
                l.onMissionStarted(this);
            }
        });
    }

    private void notifyStepUpdated(Step step) {
        postOnMainThread(() -> {
            for (MissionListener l : listeners) {
                l.onStepUpdated(this, step);
            }
        });
    }

    private void notifyMissionCompleted(boolean success, UiText summary) {
        postOnMainThread(() -> {
            for (MissionListener l : listeners) {
                l.onMissionCompleted(this, success, summary);
            }
        });
    }

    private static void postOnMainThread(Runnable r) {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null && Looper.myLooper() != mainLooper) {
                if (sMainHandler == null) {
                    sMainHandler = new Handler(mainLooper);
                }
                sMainHandler.post(r);
                return;
            }
        } catch (Throwable ignored) {
            // Local JVM unit test environment where Looper is not mocked
        }
        r.run();
    }
}
