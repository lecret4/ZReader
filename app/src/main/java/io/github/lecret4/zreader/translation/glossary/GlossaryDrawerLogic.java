package io.github.lecret4.zreader.translation.glossary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

/**
 * 阅读器术语库抽屉实时查重与按键状态机解析器 (GlossaryDrawerLogic)
 * <p>
 * 统一规范抽屉内「原文 + 作用范围 + 忽略大小写」实时匹配库中已有术语时的回填与动作模式：
 * <ul>
 *     <li>未命中已有重复项 -> [保存]（原文与译文均非空时可点击）</li>
 *     <li>命中已启用重复项 -> 若用户未键入译文则自动回填译文；译文未改时 [修改] 置灰，修改后可点击</li>
 *     <li>命中未启用重复项 -> 译文未改时显示 [启用]（可点击）；修改译文后显示 [修改]，点击完成修改并顺带启用</li>
 *     <li>若译文为系统自动回填（用户未主动编辑过），切换回无重复组合恢复 [保存] 时自动清空回填文本</li>
 * </ul>
 */
public final class GlossaryDrawerLogic {

    public enum ActionKind {
        SAVE_NEW,
        MODIFY,
        ENABLE
    }

    public static final class ScopeResolution {
        @NonNull
        public final GlossaryEntry.ScopeType scopeType;
        @Nullable
        public final String scopeId;

        public ScopeResolution(@NonNull GlossaryEntry.ScopeType scopeType, @Nullable String scopeId) {
            this.scopeType = scopeType;
            this.scopeId = scopeId;
        }
    }

    public static final class Decision {
        @Nullable
        public final GlossaryEntry matchedDuplicate;
        @NonNull
        public final ActionKind actionKind;
        public final boolean actionEnabled;
        @StringRes
        public final int buttonTextRes;
        /**
         * 若需要同步更新译文输入框文本，则为目标文本（"" 表示清空自动回填）；无需改框时为 null。
         */
        @Nullable
        public final String suggestedTargetText;

        Decision(@Nullable GlossaryEntry matchedDuplicate,
                 @NonNull ActionKind actionKind,
                 boolean actionEnabled,
                 @StringRes int buttonTextRes,
                 @Nullable String suggestedTargetText) {
            this.matchedDuplicate = matchedDuplicate;
            this.actionKind = actionKind;
            this.actionEnabled = actionEnabled;
            this.buttonTextRes = buttonTextRes;
            this.suggestedTargetText = suggestedTargetText;
        }
    }

    private GlossaryDrawerLogic() {
    }

    @NonNull
    public static ScopeResolution resolveScope(int scopeMode,
                                               @Nullable String shelfId,
                                               @Nullable String bookUri) {
        if (scopeMode == GlossarySessionTracker.SCOPE_MODE_SHELF
                && shelfId != null && !shelfId.trim().isEmpty()) {
            return new ScopeResolution(GlossaryEntry.ScopeType.SHELF, shelfId.trim());
        }
        if (scopeMode == GlossarySessionTracker.SCOPE_MODE_WORK
                && bookUri != null && !bookUri.trim().isEmpty()) {
            return new ScopeResolution(GlossaryEntry.ScopeType.BOOK, bookUri.trim());
        }
        return new ScopeResolution(GlossaryEntry.ScopeType.GLOBAL, null);
    }

    public static int toDrawerScopeMode(@NonNull GlossaryEntry.ScopeType scopeType) {
        switch (scopeType) {
            case SHELF:
                return GlossarySessionTracker.SCOPE_MODE_SHELF;
            case BOOK:
                return GlossarySessionTracker.SCOPE_MODE_WORK;
            case GLOBAL:
            default:
                return GlossarySessionTracker.SCOPE_MODE_GLOBAL;
        }
    }

    /**
     * 评估当前输入组合对应的查重结果、译文回填指令与主操作按钮状态。
     *
     * @param glossaryManager    术语管理器
     * @param rawSource          当前原文输入
     * @param rawTarget          当前译文输入
     * @param scopeMode          当前作用范围模式
     * @param shelfId            当前作品所属书架 ID
     * @param bookUri            当前作品 URI
     * @param ignoreCase         是否忽略大小写
     * @param isTargetUserEdited 用户是否手动编辑过非空译文（系统自动回填为 false）
     * @param allowTargetSync    是否允许执行自动回填或清空非用户编辑译文（译文输入过程传 false）
     */
    @NonNull
    public static Decision evaluate(@NonNull GlossaryManager glossaryManager,
                                    @Nullable String rawSource,
                                    @Nullable String rawTarget,
                                    int scopeMode,
                                    @Nullable String shelfId,
                                    @Nullable String bookUri,
                                    boolean ignoreCase,
                                    boolean isTargetUserEdited,
                                    boolean allowTargetSync) {
        String cleanSource = rawSource != null ? rawSource.trim() : "";
        String cleanTarget = rawTarget != null ? rawTarget.trim() : "";
        ScopeResolution scope = resolveScope(scopeMode, shelfId, bookUri);

        GlossaryEntry dup = cleanSource.isEmpty()
                ? null
                : glossaryManager.findEffectiveDuplicate(cleanSource, scope.scopeType, scope.scopeId, ignoreCase);

        String suggestedTargetText = null;
        String effectiveTarget = cleanTarget;
        if (allowTargetSync && !isTargetUserEdited) {
            String nextTarget = (dup != null) ? dup.getTarget().trim() : "";
            if (!nextTarget.equals(cleanTarget)) {
                suggestedTargetText = nextTarget;
            }
            effectiveTarget = nextTarget;
        }

        if (dup == null) {
            boolean enabled = !cleanSource.isEmpty() && !effectiveTarget.isEmpty();
            return new Decision(null, ActionKind.SAVE_NEW, enabled, R.string.common_save, suggestedTargetText);
        }

        boolean targetChanged = !effectiveTarget.equals(dup.getTarget().trim());
        if (dup.isEnabled()) {
            boolean enabled = targetChanged && !effectiveTarget.isEmpty();
            return new Decision(dup, ActionKind.MODIFY, enabled, R.string.common_modify, suggestedTargetText);
        } else {
            if (!targetChanged) {
                return new Decision(dup, ActionKind.ENABLE, true, R.string.common_enable, suggestedTargetText);
            }
            boolean enabled = !effectiveTarget.isEmpty();
            return new Decision(dup, ActionKind.MODIFY, enabled, R.string.common_modify, suggestedTargetText);
        }
    }
}
