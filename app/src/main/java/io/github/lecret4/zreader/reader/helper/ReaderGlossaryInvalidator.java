package io.github.lecret4.zreader.reader.helper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.glossary.GlossaryCacheHelper;
import io.github.lecret4.zreader.translation.glossary.GlossaryEntry;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.glossary.GlossaryMatcher;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.TranslationStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * 阅读器术语变更细粒度 Slot 局部失效编排器 (ReaderGlossaryInvalidator)
 * <p>
 * 职责：
 * 1. 根据 {@link GlossaryManager.GlossaryChangeEvent} 与当前阅读上下文过滤出实际影响当前作品的术语条目；
 * 2. 在后台线程安全遍历活跃/已译 {@link Ao3Node} 的 {@code originalData} 各个槽位，识别命中的 Slot 索引；
 * 3. 在主线程仅置空受影响的 Slot、将节点降级为 {@link TranslationStatus#IDLE} 并按需中断陈旧在途任务，
 *    保持未命中术语的段落与槽位译文完好无损。
 */
public final class ReaderGlossaryInvalidator {

    private ReaderGlossaryInvalidator() {
    }

    /**
     * 单节点命中的失效结果快照。
     */
    public static final class NodeSlotInvalidation {
        @NonNull
        public final Ao3Node node;
        @NonNull
        public final Ao3Node.Data originalDataSnapshot;
        @NonNull
        public final int[] matchedSlots;
        public final boolean wasTranslating;

        public NodeSlotInvalidation(@NonNull Ao3Node node,
                                    @NonNull Ao3Node.Data originalDataSnapshot,
                                    @NonNull int[] matchedSlots,
                                    boolean wasTranslating) {
            this.node = node;
            this.originalDataSnapshot = originalDataSnapshot;
            this.matchedSlots = matchedSlots;
            this.wasTranslating = wasTranslating;
        }
    }

    /**
     * 解析当前阅读上下文受本次术语事件影响的规则列表。
     *
     * @return 若需要全局全量清空兜底（如批量清理/URI迁移）返回 {@code null}；
     *         若本次变更与当前作品完全无关则返回空列表；否则返回需参与检索的规则集合。
     */
    @Nullable
    public static List<GlossaryEntry> collectRelevantEntries(@NonNull GlossaryManager.GlossaryChangeEvent event,
                                                             @Nullable SettingContext readerCtx) {
        if (event.action == GlossaryManager.GlossaryChangeEvent.Action.BULK_CHANGED) {
            return null;
        }
        String shelfId = (readerCtx != null) ? readerCtx.getShelfId() : null;
        String bookUri = (readerCtx != null) ? readerCtx.getBookUri() : null;

        List<GlossaryEntry> relevant = new ArrayList<>(2);
        if (event.currentEntry != null
                && event.currentEntry.resolveMatchTier(shelfId, bookUri) > GlossaryEntry.TIER_NONE) {
            addDistinctMatchRule(relevant, event.currentEntry);
        }
        if (event.previousEntry != null
                && event.previousEntry.resolveMatchTier(shelfId, bookUri) > GlossaryEntry.TIER_NONE) {
            addDistinctMatchRule(relevant, event.previousEntry);
        }
        return relevant;
    }

    private static void addDistinctMatchRule(@NonNull List<GlossaryEntry> out, @NonNull GlossaryEntry candidate) {
        String src = candidate.getSource();
        boolean ignoreCase = candidate.isIgnoreCase();
        for (int i = 0; i < out.size(); i++) {
            GlossaryEntry existing = out.get(i);
            if (existing.getSource().equals(src)) {
                if (existing.isIgnoreCase() == ignoreCase || existing.isIgnoreCase()) {
                    return;
                }
                out.set(i, candidate);
                return;
            }
        }
        out.add(candidate);
    }

    /**
     * 后台线程检索全部候选节点中命中目标术语列表的精准槽位。
     */
    @NonNull
    public static List<NodeSlotInvalidation> scanMatchingSlots(@NonNull List<Ao3Node> candidateNodes,
                                                               @NonNull List<GlossaryEntry> targetEntries,
                                                               @Nullable Language targetLang,
                                                               @Nullable SettingContext settingCtx,
                                                               @Nullable Object translationMethod) {
        if (candidateNodes.isEmpty() || targetEntries.isEmpty()) {
            return Collections.emptyList();
        }

        List<NodeSlotInvalidation> hits = new ArrayList<>();
        Set<Ao3Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        for (int i = 0; i < candidateNodes.size(); i++) {
            Ao3Node node = candidateNodes.get(i);
            if (node == null || !seen.add(node) || !node.hasActiveOrCompletedTranslation()) {
                continue;
            }
            Ao3Node.Data origData = node.getOriginalData();
            if (origData == null) {
                continue;
            }
            List<String> slotTexts = origData.getTranslatableTexts(null, targetLang, settingCtx);
            if (slotTexts == null || slotTexts.isEmpty()) {
                continue;
            }

            Ao3Node.Data transData = node.getTranslationData();
            boolean isTranslating = node.isTranslating();
            List<String> unresolvedSlots = (!isTranslating && transData != null)
                    ? origData.getTranslatableTexts(transData, targetLang, settingCtx)
                    : null;

            int slotCount = slotTexts.size();
            int[] tempMatched = null;
            int matchedCount = 0;

            for (int slotIdx = 0; slotIdx < slotCount; slotIdx++) {
                String rawSlot = slotTexts.get(slotIdx);
                if (rawSlot == null || rawSlot.isEmpty()) {
                    continue;
                }
                if (!isTranslating && unresolvedSlots != null
                        && slotIdx < unresolvedSlots.size()
                        && unresolvedSlots.get(slotIdx) != null) {
                    continue;
                }
                String normalized = GlossaryCacheHelper.normalizeSourceForGlossaryMatch(rawSlot, translationMethod);
                if (GlossaryMatcher.matchesAnyEntry(normalized, targetEntries)) {
                    if (tempMatched == null) {
                        tempMatched = new int[slotCount];
                    }
                    tempMatched[matchedCount++] = slotIdx;
                }
            }

            if (matchedCount > 0) {
                int[] matchedSlots = (matchedCount == tempMatched.length)
                        ? tempMatched
                        : Arrays.copyOf(tempMatched, matchedCount);
                hits.add(new NodeSlotInvalidation(node, origData, matchedSlots, isTranslating));
            }
        }
        return hits;
    }

    /**
     * 主线程执行细粒度槽位清除与状态重置，并按需取消包含命中节点的陈旧在途翻译任务。
     *
     * @return 实际发生变更的节点集合（用于调用方局部刷新可见项）
     */
    @NonNull
    public static Set<Ao3Node> applySlotInvalidations(@NonNull List<NodeSlotInvalidation> hits,
                                                      @Nullable TranslationCoordinator coordinator,
                                                      @Nullable SettingContext readerCtx) {
        if (hits.isEmpty()) {
            return Collections.emptySet();
        }

        boolean anyTranslatingHit = false;
        for (int i = 0; i < hits.size(); i++) {
            NodeSlotInvalidation hit = hits.get(i);
            if (hit.wasTranslating || hit.node.isTranslating()) {
                anyTranslatingHit = true;
                break;
            }
        }
        if (anyTranslatingHit && coordinator != null) {
            coordinator.stopScopeTasks(readerCtx);
        }

        Set<Ao3Node> invalidatedNodes = Collections.newSetFromMap(new IdentityHashMap<>(hits.size()));
        for (int i = 0; i < hits.size(); i++) {
            NodeSlotInvalidation hit = hits.get(i);
            Ao3Node node = hit.node;
            if (node.getOriginalData() != hit.originalDataSnapshot) {
                continue;
            }
            Ao3Node.Data transData = node.getTranslationData();
            if (transData != null) {
                for (int slotIdx : hit.matchedSlots) {
                    transData.applyTranslation(slotIdx, null);
                }
            }
            if (node.getTranslationStatus() == TranslationStatus.TRANSLATED
                    || node.getTranslationStatus() == TranslationStatus.TRANSLATING
                    || node.getTranslationStatus() == TranslationStatus.ERROR) {
                node.setErrorInfo(null);
                node.setTranslationStatus(TranslationStatus.IDLE);
            }
            invalidatedNodes.add(node);
        }
        return invalidatedNodes;
    }
}
