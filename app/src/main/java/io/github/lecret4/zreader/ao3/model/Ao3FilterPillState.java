package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * AO3 筛选胶囊展示状态管理器 (Ao3FilterPillState)
 * <p>
 * 负责维护“当前已生效筛选”中启用与暂禁用（半透明置灰）胶囊的列表与切换逻辑：
 * 1. 禁用某胶囊时立即从 Ao3FilterParams 移除该条件，但在展示列表中保留半透明占位；
 * 2. 再次点击禁用胶囊时按快照快速还原到 Ao3FilterParams 中并恢复激活态；
 * 3. 外部新增或复加某项条件时自动消除重复并对齐顺序；
 * 4. 仅当新筛选请求真正应用成功时移除已被排除的禁用胶囊。
 */
public class Ao3FilterPillState {

    public static final class Entry {
        private Ao3FilterParams.ActivePill pill;
        private boolean enabled;
        @Nullable
        private Ao3FilterParams.PillSnapshot snapshot;

        Entry(@NonNull Ao3FilterParams.ActivePill pill,
              boolean enabled,
              @Nullable Ao3FilterParams.PillSnapshot snapshot) {
            this.pill = pill;
            this.enabled = enabled;
            this.snapshot = snapshot;
        }

        @NonNull
        public Ao3FilterParams.ActivePill getPill() {
            return pill;
        }

        public boolean isEnabled() {
            return enabled;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    @NonNull
    public List<Entry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * 将展示胶囊列表与最新草稿参数对齐，保留未被覆盖的暂禁用胶囊占位。
     */
    public void syncWithParams(@NonNull Ao3FilterParams params) {
        List<Ao3FilterParams.ActivePill> activePills = params.buildActivePills();
        boolean[] consumed = new boolean[activePills.size()];

        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            int matchIdx = findMatchingActiveIndex(entry.pill, activePills, consumed);
            if (matchIdx >= 0) {
                consumed[matchIdx] = true;
                entry.pill = activePills.get(matchIdx);
                entry.enabled = true;
                entry.snapshot = null;
            } else if (entry.enabled) {
                it.remove();
            }
        }

        for (int i = 0; i < activePills.size(); i++) {
            if (!consumed[i]) {
                entries.add(new Entry(activePills.get(i), true, null));
            }
        }
    }

    /**
     * 切换指定胶囊的启用/禁用状态，并同步更新筛选参数。
     *
     * @return 切换后的状态（true = 已重新启用，false = 已禁用置灰）
     */
    public boolean toggle(@NonNull Entry entry, @NonNull Ao3FilterParams params) {
        if (entry.enabled) {
            entry.snapshot = params.removePill(entry.pill);
            entry.enabled = false;
            return false;
        }
        if (entry.snapshot != null) {
            params.restorePill(entry.snapshot);
        }
        entry.enabled = true;
        entry.snapshot = null;
        syncWithParams(params);
        return true;
    }

    /**
     * 当一次新筛选成功应用后，移除在本次请求中已生效排除的暂禁用胶囊。
     */
    public void onSearchApplied(@NonNull Ao3FilterParams appliedParams, @NonNull Ao3FilterParams currentParams) {
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (!entry.enabled && !appliedParams.hasPillTarget(entry.pill)) {
                it.remove();
            }
        }
        syncWithParams(currentParams);
    }

    /**
     * 清除所有暂禁用胶囊（用于从缓存恢复等完整重置场景）。
     */
    public void clearAllDisabled(@NonNull Ao3FilterParams currentParams) {
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            if (!it.next().enabled) {
                it.remove();
            }
        }
        syncWithParams(currentParams);
    }

    private static int findMatchingActiveIndex(@NonNull Ao3FilterParams.ActivePill target,
                                               @NonNull List<Ao3FilterParams.ActivePill> activePills,
                                               @NonNull boolean[] consumed) {
        for (int i = 0; i < activePills.size(); i++) {
            if (!consumed[i] && target.sameTarget(activePills.get(i))) {
                return i;
            }
        }
        return -1;
    }
}
