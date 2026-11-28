package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 评论节点模型 (Ao3Comment)
 * 支持树状嵌套结构 (replies) 与展开扁平列表 (flatten) 渲染
 */
public class Ao3Comment implements Serializable {

    private final String commentId;
    private final String author;
    private final String authorUrl;
    private final String avatarUrl;
    private final boolean isAuthorOfWork;
    private final boolean isGuest;
    private final String postedDate;
    private final String chapterInfo;
    private final String contentHtml;
    private final String contentText;
    private final String parentId;
    private final int depth;
    private final List<Ao3Comment> replies;

    public Ao3Comment(
            @NonNull String commentId,
            @NonNull String author,
            @Nullable String authorUrl,
            @Nullable String avatarUrl,
            boolean isAuthorOfWork,
            boolean isGuest,
            @NonNull String postedDate,
            @Nullable String chapterInfo,
            @NonNull String contentHtml,
            @NonNull String contentText,
            @Nullable String parentId,
            int depth,
            @Nullable List<Ao3Comment> replies
    ) {
        this.commentId = commentId;
        this.author = author;
        this.authorUrl = authorUrl;
        this.avatarUrl = avatarUrl;
        this.isAuthorOfWork = isAuthorOfWork;
        this.isGuest = isGuest;
        this.postedDate = postedDate;
        this.chapterInfo = chapterInfo;
        this.contentHtml = contentHtml;
        this.contentText = contentText;
        this.parentId = parentId;
        this.depth = depth;
        this.replies = replies != null ? new ArrayList<>(replies) : new ArrayList<>();
    }

    @NonNull
    public String getCommentId() {
        return commentId;
    }

    @NonNull
    public String getAuthor() {
        return author;
    }

    @Nullable
    public String getAuthorUrl() {
        return authorUrl;
    }

    @Nullable
    public String getAvatarUrl() {
        return avatarUrl;
    }

    public boolean isAuthorOfWork() {
        return isAuthorOfWork;
    }

    public boolean isGuest() {
        return isGuest;
    }

    @NonNull
    public String getPostedDate() {
        return postedDate;
    }

    @Nullable
    public String getChapterInfo() {
        return chapterInfo;
    }

    @NonNull
    public String getContentHtml() {
        return contentHtml;
    }

    @NonNull
    public String getContentText() {
        return contentText;
    }

    @Nullable
    public String getParentId() {
        return parentId;
    }

    public int getDepth() {
        return depth;
    }

    @NonNull
    public List<Ao3Comment> getReplies() {
        return Collections.unmodifiableList(replies);
    }

    public void addReply(@NonNull Ao3Comment child) {
        replies.add(child);
    }

    public void addReplies(@Nullable List<Ao3Comment> children) {
        if (children != null && !children.isEmpty()) {
            replies.addAll(children);
        }
    }

    /**
     * 将该节点及其所有子回复按深度优先扁平化为一维列表
     */
    @NonNull
    public List<Ao3Comment> flatten() {
        List<Ao3Comment> list = new ArrayList<>();
        flattenInternal(this, list);
        return list;
    }

    private static void flattenInternal(@NonNull Ao3Comment node, @NonNull List<Ao3Comment> out) {
        out.add(node);
        for (Ao3Comment child : node.getReplies()) {
            flattenInternal(child, out);
        }
    }
}
