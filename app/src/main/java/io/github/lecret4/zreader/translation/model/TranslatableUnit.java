package io.github.lecret4.zreader.translation.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import java.util.List;

/**
 * 翻译调度单元契约接口 (TranslatableUnit)
 * 由阅读器节点 (Ao3Node) 与搜索页面作品卡片 (Ao3WorkItem) 共同实现，
 * 统一视口调度、多级缓存查询、限流排队、错误处理与批次交付。
 */
public interface TranslatableUnit {

    /**
     * 唯一标识该单元的键值（用于任务调度去重与批次缓冲跟踪）
     */
    @NonNull
    String getUnitId();

    /**
     * 所属作品 ID（用于 TranslationRepository 进行作品维度的缓存隔离与查询）
     */
    @NonNull
    String getWorkId();

    /**
     * 获取当前翻译状态
     */
    @NonNull
    TranslationStatus getTranslationStatus();

    /**
     * 设置翻译状态
     */
    void setTranslationStatus(@NonNull TranslationStatus status);

    /**
     * 是否已被翻译完成
     */
    default boolean isTranslated() {
        return getTranslationStatus() == TranslationStatus.TRANSLATED;
    }

    /**
     * 判定该单元所有在当前设置下启用的待译字段是否已全部完成翻译
     * 核心契约：以 originalData.getTranslatableTexts(translationData) 为唯一真实依据，
     * 若已无任何待翻译文本（全部槽位为 null 或列表为空），即视为完全翻译完毕。
     */
    default boolean isFullyTranslated() {
        return isFullyTranslated(SettingContext.global());
    }

    default boolean isFullyTranslated(@Nullable SettingContext settingCtx) {
        io.github.lecret4.zreader.settings.SettingManager sm = io.github.lecret4.zreader.util.AppServices.getSettingManager();
        Language targetLang = null;
        if (sm != null) {
            String target = sm.get(io.github.lecret4.zreader.settings.definition.SettingKey.TRANS_TARGET_LANG, String.class, settingCtx);
            if (target != null) {
                targetLang = Language.from(target);
            }
        }
        return isFullyTranslated(targetLang, settingCtx);
    }

    default boolean isFullyTranslated(@Nullable Language targetLang) {
        return isFullyTranslated(targetLang, SettingContext.global());
    }

    default boolean isFullyTranslated(@Nullable Language targetLang,
                                      @Nullable SettingContext settingCtx) {
        Translatable orig = getOriginalData();
        Translatable trans = getTranslationData();
        if (orig == null || trans == null) return false;
        List<String> remaining = orig.getTranslatableTexts(trans, targetLang, settingCtx);
        if (remaining == null || remaining.isEmpty()) return true;
        for (String s : remaining) {
            if (s != null) return false;
        }
        return true;
    }

    /**
     * 是否正在翻译中
     */
    default boolean isTranslating() {
        return getTranslationStatus() == TranslationStatus.TRANSLATING;
    }

    /**
     * 是否处于翻译错误状态
     */
    default boolean isError() {
        return getTranslationStatus() == TranslationStatus.ERROR;
    }

    /**
     * 获取错误详情信息
     */
    @Nullable
    String getErrorInfo();

    /**
     * 设置错误详情信息（设置非空时状态将置为 ERROR）
     */
    void setErrorInfo(@Nullable String errorInfo);

    /**
     * 获取不可变的原文数据模型 (Translatable)
     */
    @NonNull
    Translatable getOriginalData();

    /**
     * 获取渐进填充的译文数据模型 (Translatable)
     */
    @Nullable
    Translatable getTranslationData();

    /**
     * 设置译文数据模型
     */
    void setTranslationData(@Nullable Translatable data);

    /**
     * 清空当前单元已载入的译文、错误信息和翻译状态，重置为待翻译状态
     */
    default void clearTranslation() {
        setTranslationData(null);
        setErrorInfo(null);
        setTranslationStatus(TranslationStatus.IDLE);
    }

    /**
     * 创建目标语言的翻译骨架数据模型
     */
    @NonNull
    Translatable createTranslationSkeleton(@NonNull String targetLanguage);

    /**
     * 判定该单元是否仅依赖本地静态字典快速映射（不走网络请求，绝不显示转圈）
     */
    default boolean isFastStaticMappingOnly() {
        return false;
    }

    /**
     * 判定在当前设置与作用域下该单元是否启用了翻译
     */
    boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx);

    /**
     * 判定该单元是否包含跨作品全局共享缓存的槽位（用于局部清理时快速预判）。
     */
    default boolean hasCrossWorkSlots() {
        return false;
    }

    /**
     * 判定指定槽位是否允许跨作品全局共享缓存（如圈名、角色、配对、标签等通用元数据）。
     * 默认返回 false（即绑定所属作品）。
     *
     * @param slotIndex 槽位索引
     * @return true 表示跨作品全局共享，false 表示作品级隔离
     */
    default boolean isCrossWorkSlot(int slotIndex) {
        return false;
    }

    /**
     * 获取指定槽位生效的缓存归属作品 ID。
     * 若当前槽位被标记为跨作品共享，则统一返回 {@link TranslationConstants#GLOBAL_WORK_ID}；
     * 否则优先返回单元所属的 {@link #getWorkId()}，若为空则回退至 fallbackWorkId。
     *
     * @param slotIndex 槽位索引
     * @param fallbackWorkId 单元自身未指定 workId 时的回退作品 ID（如阅读器书籍 ID）
     * @return 该槽位存取缓存时对应的 workId
     */
    @NonNull
    default String getWorkIdForSlot(int slotIndex, @Nullable String fallbackWorkId) {
        if (isCrossWorkSlot(slotIndex)) {
            return TranslationConstants.GLOBAL_WORK_ID;
        }
        String wid = getWorkId();
        if (!wid.isEmpty()) {
            return wid;
        }
        return fallbackWorkId != null ? fallbackWorkId : "";
    }

    @NonNull
    default String getWorkIdForSlot(int slotIndex) {
        return getWorkIdForSlot(slotIndex, null);
    }
}
