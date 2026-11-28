package io.github.lecret4.zreader.translation.coordinator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.translation.model.Translatable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * 视口索引窗口调度器 (ViewportScheduler)
 * 纯数学区间计算与多单元合并拼车获取算法。
 */
public final class ViewportScheduler {

    private ViewportScheduler() {}

    public static class Range {
        public final int start;
        public final int end;

        public Range(int start, int end) {
            this.start = start;
            this.end = end;
        }

        public boolean isValid() {
            return start >= 0 && end >= start;
        }
    }

    /**
     * 根据当前可见条目索引与离屏缓冲配置，计算有效区间 [start, end]
     *
     * @param firstVisible 当前第一个可见项索引
     * @param lastVisible  当前最后一个可见项索引
     * @param totalItems   数据集总大小
     * @param prevN        上方预取数量
     * @param nextM        下方预取数量
     */
    @NonNull
    public static Range calculateWindow(int firstVisible, int lastVisible, int totalItems, int prevN, int nextM) {
        if (totalItems <= 0 || firstVisible < 0 || lastVisible < 0) {
            return new Range(-1, -1);
        }
        int start = Math.max(0, firstVisible - Math.max(0, prevN));
        int end = Math.min(totalItems - 1, lastVisible + Math.max(0, nextM));
        return new Range(start, end);
    }

    /**
     * 计算一个批次相对于当前可见区间的动态优先级权重
     *
     * @param minPos       批次在列表中的最小索引
     * @param maxPos       批次在列表中的最大索引
     * @param firstVisible 屏幕当前第一个可见项索引
     * @param lastVisible  屏幕当前最后一个可见项索引
     * @return 优先级得分 (得分越高越优先出队，屏幕内自上而下严格正序)
     */
    public static long calculatePriority(int minPos, int maxPos, int firstVisible, int lastVisible) {
        if (minPos < 0 || firstVisible < 0 || lastVisible < 0) {
            return 0L;
        }
        // 1. 屏幕内（包含可见项）：绝对最高优先级，严格按 minPos 正序排列 (从上到下)
        if (minPos <= lastVisible && maxPos >= firstVisible) {
            return 100_000_000L - minPos;
        }
        // 2. 屏幕下方预读区：次高优先级，越靠近屏幕底端得分越高
        if (minPos > lastVisible) {
            long delta = minPos - lastVisible;
            return 50_000_000L - delta * 10L;
        }
        // 3. 屏幕上方回看区：较低优先级，衰减系数更大
        if (maxPos < firstVisible) {
            long delta = firstVisible - maxPos;
            return 10_000_000L - delta * 30L;
        }
        return 0L;
    }

    /**
     * 判定批次是否已经超出迟滞外圈安全范围，应被清洗并回滚为 IDLE
     *
     * @param minPos       批次在列表中的最小索引
     * @param maxPos       批次在列表中的最大索引
     * @param firstVisible 屏幕当前第一个可见项索引
     * @param lastVisible  屏幕当前最后一个可见项索引
     * @param prevN        设置的上方预取数
     * @param nextM        设置的下方预取数
     * @param marginDelta  弹性容差余量 (例如正文为 2，卡片列表为 1)
     * @return true 表示超出外圈，应当清洗移除
     */
    public static boolean isOutsidePruneBoundary(int minPos, int maxPos,
                                                 int firstVisible, int lastVisible,
                                                 int prevN, int nextM, int marginDelta) {
        if (minPos < 0 || firstVisible < 0 || lastVisible < 0) {
            return false;
        }
        int upperBoundary = firstVisible - (Math.max(0, prevN) * 2 + marginDelta);
        int lowerBoundary = lastVisible + (Math.max(0, nextM) * 2 + marginDelta);

        // 如果批次的最大位置都小于上方清洗边界，说明整批彻底在上方外圈之外
        if (maxPos < upperBoundary) {
            return true;
        }
        // 如果批次的最小位置都大于下方清洗边界，说明整批彻底在下方外圈之外
        if (minPos > lowerBoundary) {
            return true;
        }
        return false;
    }

    /**
     * 计算单个 Ao3Node 当前待翻译文本的总字符数
     */
    public static int getNodeTranslatableCharCount(@Nullable Ao3Node node) {
        if (node == null || node.getOriginalData() == null) return 0;
        Translatable orig = node.getOriginalData();
        Translatable trans = node.getTranslationData();
        List<String> texts = orig.getTranslatableTexts(trans);
        if (texts == null || texts.isEmpty()) return 0;
        int count = 0;
        for (String s : texts) {
            if (s != null) {
                count += s.length();
            }
        }
        return count;
    }

    /**
     * 作品卡片合并请求获取算法
     * <p>
     * 1. 允许跳过已完全翻译的作品，向上/向下交替探索；
     * 2. 在预翻译范围 [firstVisible - prevN, lastVisible + nextM] 内优先探索；
     * 3. 若向上越过预翻译上界则转向下，若向下越过预翻译下界则转向上；
     * 4. 若上下均触碰预翻译边界且未达 batchSize 上限，优先向下突破预翻译边界，向下的作品耗尽后向上突破预翻译边界，
     *    直至整页作品遍历完毕或达到设置的合并请求上限；
     * 5. 最终结果按列表自然顺序排列。
     */
    @NonNull
    public static List<Ao3WorkItem> collectWorkBatch(
            @NonNull List<Ao3WorkItem> allWorks,
            int centerIndex,
            int firstVisible,
            int lastVisible,
            int prevN,
            int nextM,
            int maxBatchSize,
            @NonNull Predicate<Ao3WorkItem> isEligible) {
        if (allWorks.isEmpty() || centerIndex < 0 || centerIndex >= allWorks.size()) {
            return Collections.emptyList();
        }

        Ao3WorkItem centerWork = allWorks.get(centerIndex);
        if (centerWork == null || !isEligible.test(centerWork)) {
            return Collections.emptyList();
        }

        // 保底机制：无论 maxBatchSize 设为 0、负数还是 1，中心作品均作为基本单位直接返回
        if (maxBatchSize <= 1) {
            return Collections.singletonList(centerWork);
        }
        if (maxBatchSize > 20) {
            maxBatchSize = 20;
        }

        int totalWorks = allWorks.size();
        int windowStart = Math.max(0, firstVisible - Math.max(0, prevN));
        int windowEnd = Math.min(totalWorks - 1, lastVisible + Math.max(0, nextM));

        List<Integer> selectedIndices = new ArrayList<>();
        selectedIndices.add(centerIndex);

        int up = centerIndex - 1;
        int down = centerIndex + 1;

        // 阶段一：在预翻译范围 [windowStart, windowEnd] 内向上/向下交替探索
        while (selectedIndices.size() < maxBatchSize && (up >= windowStart || down <= windowEnd)) {
            if (up >= windowStart) {
                Ao3WorkItem item = allWorks.get(up);
                if (item != null && isEligible.test(item)) {
                    selectedIndices.add(up);
                    if (selectedIndices.size() >= maxBatchSize) {
                        break;
                    }
                }
                up--;
            }
            if (down <= windowEnd) {
                Ao3WorkItem item = allWorks.get(down);
                if (item != null && isEligible.test(item)) {
                    selectedIndices.add(down);
                    if (selectedIndices.size() >= maxBatchSize) {
                        break;
                    }
                }
                down++;
            }
        }

        // 阶段二：若两端均已触达预翻译边界且未达上限，突破预翻译边界
        // 优先继续向下获取
        while (selectedIndices.size() < maxBatchSize && down < totalWorks) {
            Ao3WorkItem item = allWorks.get(down);
            if (item != null && isEligible.test(item)) {
                selectedIndices.add(down);
            }
            down++;
        }

        // 若向下获取完仍不够，再向上突破预翻译边界获取
        while (selectedIndices.size() < maxBatchSize && up >= 0) {
            Ao3WorkItem item = allWorks.get(up);
            if (item != null && isEligible.test(item)) {
                selectedIndices.add(up);
            }
            up--;
        }

        Collections.sort(selectedIndices);
        List<Ao3WorkItem> result = new ArrayList<>(selectedIndices.size());
        for (int idx : selectedIndices) {
            result.add(allWorks.get(idx));
        }
        return result;
    }

    /**
     * 正文段落合并请求获取算法
     * <p>
     * 1. 严格保证获取的 Ao3Node 为连续相邻段落；
     * 2. 截止单位为累计待译字符数 (maxBatchChars)，当字符数达到上限即停止获取；
     * 3. 在预翻译范围 [firstVisible - prevN, lastVisible + nextM] 内优先探索；
     * 4. 触碰预翻译边界后，优先向下突破边界获取连续段落，向下耗尽后向上突破边界；
     * 5. 若相邻段落不满足翻译条件（例如已翻译或正在翻译），则对应方向受阻停止扩展，确保段落严格连续；
     * 6. 返回按列表自然顺序排列的连续段落列表。
     */
    @NonNull
    public static List<Ao3Node> collectNodeBatch(
            @NonNull List<Ao3Node> allNodes,
            int centerIndex,
            int firstVisible,
            int lastVisible,
            int prevN,
            int nextM,
            int maxBatchChars,
            @NonNull Predicate<Ao3Node> isEligible) {
        if (allNodes.isEmpty() || centerIndex < 0 || centerIndex >= allNodes.size()) {
            return Collections.emptyList();
        }

        Ao3Node centerNode = allNodes.get(centerIndex);
        if (centerNode == null || !isEligible.test(centerNode)) {
            return Collections.emptyList();
        }

        // 保底机制：Ao3Node 为不可切割的最小原子单元，无论 maxBatchChars 设得多低（如 0 或 10），
        // 至少保证获取中心节点自身 (N=1)
        if (maxBatchChars <= 0) {
            return Collections.singletonList(centerNode);
        }

        int totalChars = getNodeTranslatableCharCount(centerNode);
        if (totalChars >= maxBatchChars) {
            return Collections.singletonList(centerNode);
        }

        int totalNodes = allNodes.size();
        int windowStart = Math.max(0, firstVisible - Math.max(0, prevN));
        int windowEnd = Math.min(totalNodes - 1, lastVisible + Math.max(0, nextM));

        int rangeStart = centerIndex;
        int rangeEnd = centerIndex;

        boolean upBlocked = false;
        boolean downBlocked = false;

        // 阶段一：在预翻译范围 [windowStart, windowEnd] 内向上/向下交替探索连续段落
        while (totalChars < maxBatchChars && ((!upBlocked && rangeStart - 1 >= windowStart) || (!downBlocked && rangeEnd + 1 <= windowEnd))) {
            if (!upBlocked && rangeStart - 1 >= windowStart) {
                Ao3Node candidate = allNodes.get(rangeStart - 1);
                if (candidate != null && isEligible.test(candidate)) {
                    rangeStart--;
                    totalChars += getNodeTranslatableCharCount(candidate);
                    if (totalChars >= maxBatchChars) {
                        break;
                    }
                } else {
                    upBlocked = true;
                }
            }
            if (!downBlocked && rangeEnd + 1 <= windowEnd) {
                Ao3Node candidate = allNodes.get(rangeEnd + 1);
                if (candidate != null && isEligible.test(candidate)) {
                    rangeEnd++;
                    totalChars += getNodeTranslatableCharCount(candidate);
                    if (totalChars >= maxBatchChars) {
                        break;
                    }
                } else {
                    downBlocked = true;
                }
            }
        }

        // 阶段二：若两端均已触达预翻译边界（或受阻）且字符数未达上限，突破预翻译边界
        // 优先继续向下获取连续段落
        while (totalChars < maxBatchChars && !downBlocked && rangeEnd + 1 < totalNodes) {
            Ao3Node candidate = allNodes.get(rangeEnd + 1);
            if (candidate != null && isEligible.test(candidate)) {
                rangeEnd++;
                totalChars += getNodeTranslatableCharCount(candidate);
            } else {
                downBlocked = true;
            }
        }

        // 若向下获取完仍未达到字符上限，再向上突破预翻译边界获取连续段落
        while (totalChars < maxBatchChars && !upBlocked && rangeStart - 1 >= 0) {
            Ao3Node candidate = allNodes.get(rangeStart - 1);
            if (candidate != null && isEligible.test(candidate)) {
                rangeStart--;
                totalChars += getNodeTranslatableCharCount(candidate);
            } else {
                upBlocked = true;
            }
        }

        return new ArrayList<>(allNodes.subList(rangeStart, rangeEnd + 1));
    }
}
