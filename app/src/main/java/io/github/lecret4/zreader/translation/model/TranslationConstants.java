package io.github.lecret4.zreader.translation.model;

/**
 * 翻译模块通用常量定义 (TranslationConstants)
 */
public final class TranslationConstants {

    private TranslationConstants() {}

    // 翻译质量档位
    public static final int QUALITY_LOW = 0;
    public static final int QUALITY_MEDIUM = 1;
    public static final int QUALITY_HIGH = 2;

    // 前文缓存范围
    public static final int CACHE_SCOPE_FULL_BOOK = 0;
    public static final int CACHE_SCOPE_CURRENT_CHAPTER = 1;

    // 高档后文提供范围
    public static final int POST_CONTEXT_NONE = 0;
    public static final int POST_CONTEXT_CURRENT_CHAPTER = 1;
    public static final int POST_CONTEXT_FULL_BOOK = 2;

    // 中档后文段落数超过此阈值时，合并为 [上下文] 并附带本次待译正文原文
    public static final int MEDIUM_POST_MERGE_THRESHOLD = 15;

    // AO3 简介译文显示位置兼容常量
    public static final int SUMMARY_POS_REPLACE = 0;
    public static final int SUMMARY_POS_PER_PARA = 1;
    public static final int SUMMARY_POS_BELOW = 2;

    // 全局跨作品通用缓存标识 (用于标签、角色、同人圈等通用元数据跨作品共享)
    public static final String GLOBAL_WORK_ID = "";
}
