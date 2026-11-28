package io.github.lecret4.zreader.translation.model;

import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 章节段落划分工具类
 * 将整章文本按自然段落划分，每个自然段作为一个不可分割的独立 Ao3ParagraphNode 节点。
 */
public class ParagraphSplitter {

    public static boolean isBlank(CharSequence cs) {
        if (cs == null) return true;
        int len = cs.length();
        for (int i = 0; i < len; i++) {
            char c = cs.charAt(i);
            if (c > ' ' && c != '\u3000' && c != '\u00A0' && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /**
     * 将章节内容按换行划分为段落节点列表
     *
     * @param chapterIndex 章节索引
     * @param content      章节正文
     * @return 段落列表
     */
    public static List<Ao3ParagraphNode> split(int chapterIndex, String content) {
        List<Ao3ParagraphNode> result = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return result;
        }

        String[] rawLines = content.split("\\r\\n|\\r|\\n", -1);
        int paraIndex = 0;
        int cursor = 0;

        for (String line : rawLines) {
            int lineStart = content.indexOf(line, cursor);
            if (lineStart < 0) lineStart = cursor;
            cursor = lineStart + line.length();

            if (isBlank(line)) {
                result.add(new Ao3ParagraphNode("", "", lineStart, cursor, chapterIndex, paraIndex++));
                continue;
            }

            result.add(new Ao3ParagraphNode(line, "", lineStart, cursor, chapterIndex, paraIndex++));
        }

        // 仅移除章节末尾的连续空行
        while (!result.isEmpty() && isBlank(result.get(result.size() - 1).getText())) {
            result.remove(result.size() - 1);
        }

        return result;
    }
}
