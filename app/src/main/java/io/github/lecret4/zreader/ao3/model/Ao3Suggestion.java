package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;

import io.github.lecret4.zreader.common.text.UiText;

import java.io.Serializable;

/**
 * 联想推荐项实体 (Ao3Suggestion)
 */
public class Ao3Suggestion implements Serializable {

    private final String text;
    private final String type;       // relationship, character, fandom, tag
    private final UiText label;      // 配对 CP, 角色, 圈子, 自由标签
    private final String countText;  // 如 "14.2k 篇"

    public Ao3Suggestion(@NonNull String text, @NonNull String type, @NonNull UiText label, @NonNull String countText) {
        this.text = text;
        this.type = type;
        this.label = label;
        this.countText = countText;
    }

    @NonNull
    public String getText() {
        return text;
    }

    @NonNull
    public String getType() {
        return type;
    }

    @NonNull
    public UiText getLabel() {
        return label;
    }

    @NonNull
    public String getCountText() {
        return countText;
    }
}
