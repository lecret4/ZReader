package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.SettingsActivity;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.coordinator.BatchUpdateBuffer;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.coordinator.ViewportScheduler;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;

/**
 * AO3 作品列表翻译调度统一控制器 (Ao3WorkTranslationController)
 * 职责：
 * 1. 统一收敛主搜索列表 (Ao3PageController) 与系列二级页列表 (Ao3SeriesActivity) 的视口调度、
 *    批次缓冲接收、状态监听与失败重试逻辑，实现代码 100% 高度复用；
 * 2. 结合 ViewportScheduler 智能计算屏幕可见窗口与预取缓冲区；
 * 3. 协同 ProgressVisualManager 保证卡片级翻译进度可视化表现完全统一。
 */
public class Ao3WorkTranslationController {

    public interface OnUnitStatusChangeListener {
        void onUnitStatusChanged(@NonNull TranslatableUnit unit);
    }

    private final Context context;
    private final RecyclerView recyclerView;
    private final Ao3WorkAdapter workAdapter;

    private boolean isTranslationEnabled = false;
    private boolean visibleCheckPosted = false;
    private boolean pendingLayoutCheck = false;
    private long lastScrollCheckUptime = 0L;
    private OnUnitStatusChangeListener unitStatusChangeListener;

    private final BatchUpdateBuffer.OnBatchDeliveredListener translationBatchListener;
    private final TranslationCoordinator.UnitStatusListener translationUnitStatusListener;
    private final TranslationRepository.CacheClearListener cacheClearListener;
    private final RecyclerView.OnScrollListener scrollListener;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener initialLayoutListener;

    public Ao3WorkTranslationController(@NonNull Context context,
                                        @NonNull RecyclerView recyclerView,
                                        @NonNull Ao3WorkAdapter workAdapter) {
        this.context = context;
        this.recyclerView = recyclerView;
        this.workAdapter = workAdapter;
        this.recyclerView.setItemAnimator(null);

        this.translationBatchListener = batch -> {
            if (batch == null || batch.isEmpty() || this.workAdapter == null) return;
            for (BatchUpdateBuffer.DeliveredItem item : batch) {
                if (item.getType() == BatchUpdateBuffer.DeliveredItem.PartType.WORK_ITEM
                        && item.getUnit() instanceof Ao3WorkItem) {
                    continue;
                }
                if (item.getWorkId() != null) {
                    this.workAdapter.notifyWorkChanged(item.getWorkId());
                }
            }
        };

        this.translationUnitStatusListener = unit -> {
            if (unit instanceof Ao3WorkItem && this.workAdapter != null) {
                this.workAdapter.notifyWorkChanged(unit.getWorkId(), null);
            }
            if (unitStatusChangeListener != null && unit != null) {
                unitStatusChangeListener.onUnitStatusChanged(unit);
            }
        };

        this.cacheClearListener = () -> {
            if (this.recyclerView != null) {
                this.recyclerView.post(this::handleTranslationCacheCleared);
            }
        };

        this.scrollListener = new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && isTranslationEnabled) {
                    scheduleVisibleWorksCheck();
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!isTranslationEnabled || Math.abs(dy) <= 4) {
                    return;
                }
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastScrollCheckUptime >= 100L) {
                    lastScrollCheckUptime = now;
                    scheduleVisibleWorksCheck();
                }
            }
        };

        this.initialLayoutListener = () -> {
            if (!pendingLayoutCheck) {
                return;
            }
            if (this.recyclerView == null || !isTranslationEnabled) {
                clearPendingLayoutListener();
                return;
            }
            RecyclerView.LayoutManager lm = this.recyclerView.getLayoutManager();
            if (lm instanceof LinearLayoutManager) {
                int first = ((LinearLayoutManager) lm).findFirstVisibleItemPosition();
                if (first != RecyclerView.NO_POSITION) {
                    clearPendingLayoutListener();
                    scheduleVisibleWorksCheck();
                }
            }
        };
    }

    private void armPendingLayoutListener() {
        if (pendingLayoutCheck || recyclerView == null) {
            return;
        }
        android.view.ViewTreeObserver vto = recyclerView.getViewTreeObserver();
        if (vto.isAlive()) {
            pendingLayoutCheck = true;
            vto.addOnGlobalLayoutListener(initialLayoutListener);
        }
    }

    private void clearPendingLayoutListener() {
        if (!pendingLayoutCheck || recyclerView == null) {
            pendingLayoutCheck = false;
            return;
        }
        pendingLayoutCheck = false;
        android.view.ViewTreeObserver vto = recyclerView.getViewTreeObserver();
        if (vto.isAlive()) {
            vto.removeOnGlobalLayoutListener(initialLayoutListener);
        }
    }

    public void setOnUnitStatusChangeListener(@Nullable OnUnitStatusChangeListener listener) {
        this.unitStatusChangeListener = listener;
    }

    public void attach() {
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.getBatchBuffer().addListener(translationBatchListener);
        coordinator.addUnitStatusListener(translationUnitStatusListener);
        coordinator.setWorkRetryHandler(this::onRetryTranslation);
        TranslationRepository repo = AppServices.getTranslationRepository();
        if (repo != null) {
            repo.addCacheClearListener(cacheClearListener);
        }
        recyclerView.addOnScrollListener(scrollListener);
    }

    public void detach() {
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.getBatchBuffer().removeListener(translationBatchListener);
        coordinator.removeUnitStatusListener(translationUnitStatusListener);
        TranslationRepository repo = AppServices.getTranslationRepository();
        if (repo != null) {
            repo.removeCacheClearListener(cacheClearListener);
        }
        visibleCheckPosted = false;
        clearPendingLayoutListener();
        recyclerView.removeOnScrollListener(scrollListener);
    }

    private void scheduleVisibleWorksCheck() {
        if (!isTranslationEnabled || recyclerView == null || visibleCheckPosted) {
            return;
        }
        visibleCheckPosted = true;
        recyclerView.post(() -> {
            visibleCheckPosted = false;
            checkAndEnqueueVisibleWorks();
        });
    }

    private void handleTranslationCacheCleared() {
        resetLoadedWorkTranslations(recyclerView != null && recyclerView.isShown());
    }

    /**
     * 清空已加载作品卡片的内存译文与进度指示状态；若仍在译状态且视图可见则按当前 SettingContext.workInfo() 重新入队。
     */
    public void resetLoadedWorkTranslations(boolean reEnqueueVisible) {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (works != null) {
            for (Ao3WorkItem work : works) {
                if (work == null) continue;
                work.clearTranslation();
                if (pvm != null && work.getId() != null) {
                    pvm.clearTargetMission(work.getId());
                }
            }
        }
        if (reEnqueueVisible && isTranslationEnabled) {
            prehydrateVisibleWorks();
        }
        workAdapter.notifyDataSetChanged();
        if (reEnqueueVisible && isTranslationEnabled) {
            checkAndEnqueueVisibleWorks();
        }
    }

    /**
     * 长按 AO3 翻译按钮直达「作品信息」作用域的翻译设置页。
     */
    public static void openWorkInfoTranslationSettings(@Nullable Context context) {
        if (context == null) return;
        Intent intent = new Intent(context, SettingsActivity.class);
        intent.putExtra(SettingsActivity.EXTRA_TARGET_PAGE, "AI_CONFIG");
        intent.putExtra(SettingsActivity.EXTRA_INITIAL_SCOPE, "WORK_INFO");
        context.startActivity(intent);
    }

    public boolean isTranslationEnabled() {
        return isTranslationEnabled;
    }

    public void setTranslationEnabled(boolean enabled) {
        this.isTranslationEnabled = enabled;
        if (!enabled) {
            clearPendingLayoutListener();
            if (workAdapter != null) {
                workAdapter.setTranslationEnabled(false);
            }
            return;
        }
        prehydrateVisibleWorks();
        if (workAdapter != null) {
            workAdapter.setTranslationEnabled(true);
        }
        checkAndEnqueueVisibleWorks();
    }

    private void prehydrateVisibleWorks() {
        if (workAdapter == null) return;
        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;

        int firstWorkIndex = 0;
        int lastWorkIndex = Math.min(works.size() - 1, Ao3DataManager.FIRST_SCREEN_PREHYDRATE_COUNT - 1);
        if (recyclerView != null && recyclerView.getLayoutManager() instanceof LinearLayoutManager) {
            LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
            int firstPos = layoutManager.findFirstVisibleItemPosition();
            int lastPos = layoutManager.findLastVisibleItemPosition();
            if (firstPos != RecyclerView.NO_POSITION && lastPos != RecyclerView.NO_POSITION) {
                int headerOffset = (workAdapter.getHeaderView() != null) ? 1 : 0;
                int computedFirst = Math.max(0, firstPos - headerOffset);
                int computedLast = Math.min(works.size() - 1, lastPos - headerOffset);
                if (computedLast >= computedFirst) {
                    firstWorkIndex = computedFirst;
                    lastWorkIndex = computedLast;
                }
            }
        }
        if (lastWorkIndex < firstWorkIndex) return;
        TranslationCoordinator.getInstance().hydrateCachedUnits(
                works.subList(firstWorkIndex, lastWorkIndex + 1),
                SettingContext.workInfo()
        );
    }

    public void checkAndEnqueueVisibleWorks() {
        if (!isTranslationEnabled || recyclerView == null || workAdapter == null) return;
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) return;
        LinearLayoutManager layoutManager = (LinearLayoutManager) lm;

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
            if (workAdapter.getItemCount() > 0) {
                armPendingLayoutListener();
            }
            return;
        }
        clearPendingLayoutListener();

        int headerOffset = (workAdapter.getHeaderView() != null) ? 1 : 0;
        int firstWorkIndex = Math.max(0, firstPos - headerOffset);
        int lastWorkIndex = lastPos - headerOffset;
        if (lastWorkIndex < 0) return;

        List<Ao3WorkItem> works = workAdapter.getWorks();
        if (works == null || works.isEmpty()) return;

        SettingContext workInfoCtx = SettingContext.workInfo();
        SettingManager sm = AppServices.getSettingManager();
        String offscreenStr = (sm != null)
                ? sm.get(SettingKey.TRANS_AO3_OFFSCREEN, String.class, workInfoCtx, "1,2")
                : "1,2";
        int[] counts = TranslationUtils.parseAo3OffscreenCounts(offscreenStr);
        int prevN = counts[0];
        int nextM = counts[1];

        ViewportScheduler.Range range = ViewportScheduler.calculateWindow(
                firstWorkIndex, lastWorkIndex, works.size(), prevN, nextM);
        if (!range.isValid()) return;

        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.setSettingContext(workInfoCtx);
        coordinator.reorderAndPruneViewport(firstWorkIndex, lastWorkIndex, prevN, nextM, 1);

        int batchSize = 1;
        if (coordinator.isAiTranslationEnabled() && sm != null) {
            batchSize = sm.get(SettingKey.TRANS_AO3_WORK_BATCH_SIZE, Integer.class, workInfoCtx, 1);
        }
        if (batchSize < 1) batchSize = 1;
        if (batchSize > 20) batchSize = 20;

        for (int i = range.start; i <= range.end; i++) {
            if (i < 0 || i >= works.size()) continue;
            Ao3WorkItem work = works.get(i);
            if (work == null || work.isTranslated() || work.isTranslating() || work.isError()) {
                continue;
            }
            if (!work.isTranslationEnabled(sm, workInfoCtx)) {
                continue;
            }

            List<Ao3WorkItem> batch = ViewportScheduler.collectWorkBatch(
                    works, i, firstWorkIndex, lastWorkIndex, prevN, nextM, batchSize,
                    w -> w != null && !w.isTranslated() && !w.isTranslating() && !w.isError() && w.isTranslationEnabled(sm, workInfoCtx)
            );

            if (batch.isEmpty()) {
                continue;
            }

            int batchMinPos = works.indexOf(batch.get(0));
            int batchMaxPos = works.indexOf(batch.get(batch.size() - 1));

            coordinator.enqueueBatch(batch, batchMinPos, batchMaxPos, firstWorkIndex, lastWorkIndex);
        }
    }

    public void onRetryTranslation(@NonNull Ao3WorkItem targetWork) {
        if (workAdapter == null || !isTranslationEnabled) return;
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (pvm != null) {
            pvm.startForTarget(targetWork.getId(), UiText.res(R.string.trans_status_translating));
        }
        targetWork.setErrorInfo(null);
        targetWork.setTranslationStatus(TranslationStatus.IDLE);
        TranslationCoordinator coordinator = TranslationCoordinator.getInstance();
        coordinator.setSettingContext(SettingContext.workInfo());
        coordinator.enqueue(targetWork);
        workAdapter.notifyWorkChanged(targetWork.getId(), null);
        checkAndEnqueueVisibleWorks();
    }
}
