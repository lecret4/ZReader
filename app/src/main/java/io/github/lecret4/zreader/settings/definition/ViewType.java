package io.github.lecret4.zreader.settings.definition;

/**
 * 设置项前端样式模板类型 (ViewType)
 * 严格以前端样式表现差异作为划分依据，每一个 ViewType 唯一对应一个 ViewTemplate 实现。
 */
public enum ViewType {

    /**
     * 滑动条模板（如正文字号、行间距、段间距等）
     */
    SLIDER,

    /**
     * 开关模板（如屏幕常亮、沉浸模式、音量键翻页、自动解析章节等）
     */
    SWITCH,

    /**
     * 主题配色模板（阅读主题配色、App主题配色等共用，聚合选择与自定义色值）
     */
    THEME_PALETTE,

    /**
     * 分段按钮组模板（风格1：水平相连的 MaterialButtonToggleGroup，支持单选/多选及下方说明框联动，如翻译质量、自动翻译作品内容）
     */
    TOGGLE_GROUP,

    /**
     * 弹窗选择模板（风格2：整行右侧显示当前选中项文本及右箭头，点击弹出单选对话框，如前文缓存范围、简介译文位置、目标语言等）
     */
    DIALOG_SELECT,

    /**
     * 选项按钮组模板（风格3：符合 App 典雅设计风格的独立圆角单选按钮组，如翻页方式、显示方式等）
     */
    OPTION_GROUP,

    /**
     * 字体选择与管理模板（内置预设 + 已导入自定义字体网格，支持导入、重命名与删除）
     */
    FONT_SELECTOR,

    /**
     * 提示词编辑模板（多行 Prompt 预览及跳转专用模板，如段落提示词、划词提示词）
     */
    PROMPT,

    /**
     * 文本输入框模板（如章节正则等普通文本输入）
     */
    INPUT_TEXT,

    /**
     * 数字输入框模板（如视图块大小、缓存上限等数字输入）
     */
    INPUT_NUMBER,

    /**
     * AI 接口配置复合模板（高内聚定制模板）
     */
    AI_CONFIG,

    /**
     * 效果实时预览模板（承载排版与配色的视窗预览内容）
     */
    EFFECT_PREVIEW,

    /**
     * 离线语言包管理模板（自选源/目标语言、状态感知与下载删除操作入口）
     */
    LANGUAGE_PACK,

    /**
     * 应用缓存 - 总占用空间概览卡片模板
     */
    APP_CACHE_OVERVIEW,

    /**
     * 应用缓存 - 缓存数据项卡片模板 (包含翻译缓存、下载作品、章节与目录缓存等)
     */
    APP_CACHE_CARD,

    /**
     * 应用缓存 - 未在书架作品卡片模板
     */
    ORPHAN_WORKS,

    /**
     * AO3作品翻译设置复合卡片模板（包含左侧竖向部分分段选择开关及右侧对应子设置项区域）
     */
    AO3_WORK_TRANSLATION,

    /**
     * AO3作品卡片交互式效果实时预览模板
     */
    AO3_WORK_CARD_PREVIEW,

    /**
     * 告示板模板（纯信息展示条/卡片，无设置值，支持 info / warn 两种样式方案）
     */
    NOTICE_BOARD,

    /**
     * 阅读器自定义背景图片模板（支持单张图片导入、缩略图预览与移除）
     */
    BACKGROUND_IMAGE
}
