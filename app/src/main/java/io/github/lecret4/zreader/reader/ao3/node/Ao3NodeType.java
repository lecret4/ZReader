package io.github.lecret4.zreader.reader.ao3.node;

/**
 * AO3 作品节点类型枚举
 * 标识不同结构语义的节点类型。
 */
public enum Ao3NodeType {
    ORIGIN,          // 序幕第 1 节点：作品来源 / 发帖出处横幅
    TAGS,            // 序幕第 2 节点：全量元数据与标签卡片
    TITLE_BYLINE,    // 序幕第 3 节点：作品标题与作者署名
    SUMMARY,         // 序幕第 4 节点：作品简介
    PREFACE_NOTES,   // 序幕第 5 节点：作品前言说明 / 附注
    CHAPTER_HEADER,  // 章节标题 (h2.heading)
    CHAPTER_NOTES,   // 章节章前附注 (Chapter Notes)
    PARAGRAPH,       // 正文叙事段落 (<p>)
    DIVIDER,         // 场景分割线 (<hr>)
    ENDNOTES,        // 章节章尾附注 (Chapter End Notes)
    AFTERWORD,       // 全书后记 (Afterword)
    CHAPTER_FEEDBACK,// 章节末尾交互反馈栏（点赞、读评论、写评论与展开评论树）
    CUSTOM_CSS       // 自定义样式块 (保留给后续阶段)
}
