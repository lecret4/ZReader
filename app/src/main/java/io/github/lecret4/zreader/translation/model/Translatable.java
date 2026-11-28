package io.github.lecret4.zreader.translation.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.settings.model.SettingContext;
import java.util.List;

/**
 * 翻译单元契约接口 (Translatable)
 * 由各类 Node / Item 的专属 Data 类实现，赋予数据模型自主提取待翻译文本、自主回填译文与自我状态判定的能力。
 * 对具体翻译服务类型（机翻/AI）、单次或批量请求行为完全不可知。
 */
public interface Translatable {

    /**
     * 无价值/无需翻译的跳过标记。与 null（待翻译）区分，视图遇到此标记时直接展示原文且不转圈。
     */
    String SKIPPED = "\0";

    /**
     * 提取待翻译文本列表。
     * 列表中元素的总数量与顺序对应内部全部可翻译字段。
     * 若传入 other（当前的 translationData），根据 other 中已存在的非空译文，将对应下标置为 null，
     * 以保持全局槽位下标严格对齐。
     */
    @Nullable
    List<String> getTranslatableTexts(@Nullable Translatable other);

    /**
     * 提取待翻译文本列表（支持传入目标语言，以便特定节点自主执行同质短路过滤）。
     *
     * @param other 当前已存在的译文骨架（用于槽位差量提取）
     * @param targetLang 当前生效的翻译目标语言（用于特定节点自主同质短路）
     * @return 槽位对齐的待译文本列表（无需翻译或已解决的槽位填入 null）
     */
    @Nullable
    default List<String> getTranslatableTexts(@Nullable Translatable other, @Nullable Language targetLang) {
        return getTranslatableTexts(other);
    }

    /**
     * 提取待翻译文本列表（支持传入目标语言与作用域上下文，以遵守按书架/单本/作品信息定制的样式保留等设置）。
     */
    @Nullable
    default List<String> getTranslatableTexts(@Nullable Translatable other,
                                              @Nullable Language targetLang,
                                              @Nullable SettingContext settingCtx) {
        return getTranslatableTexts(other, targetLang);
    }

    /**
     * 批量回填译文列表。
     * results 的大小必须与 getTranslatableTexts 返回的大小一致。
     * 忽略 results 中的 null 元素。
     */
    void applyTranslations(@NonNull List<String> results);

    /**
     * 单条/快速回填译文。
     * 依据全局槽位索引（Global Index）将单一字段的译文填入。
     *
     * @param globalIndex 确定性的全局槽位序号
     * @param text 译文或无价值跳过标记 ("\0")
     */
    void applyTranslation(int globalIndex, @Nullable String text);

    /**
     * 是否已被完全翻译/解决。
     * 当且仅当所有需要翻译的字段均不为 null（包含真实译文与跳过标记 "\0"）时返回 true。
     */
    boolean isFullyTranslated();

    /**
     * 判定除了语言之外的所有字段是否皆为 null。
     */
    boolean isEmpty();

    /**
     * 固定信息部分（如卡片标题、统计标签前缀等）是否已被完全翻译。
     */
    boolean isFixedInfoTranslated();

    /**
     * 除了固定信息和语言之外，动态负载数据是否全为 null。
     */
    boolean isPayloadEmpty();
}
