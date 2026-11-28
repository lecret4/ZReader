package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 评论分页与作品评论状态结果模型 (Ao3CommentPageResult)
 */
public class Ao3CommentPageResult implements Serializable {

    private final List<Ao3Comment> rootComments;
    private final List<Ao3Comment> flattenedList;
    private final int totalCommentsCount;
    private final int currentPage;
    private final int totalPages;
    private final boolean isGuestCommentAllowed;
    private final boolean isCommentsDisabled;
    private final boolean isModerated;
    private final String csrfToken;

    public Ao3CommentPageResult(
            @NonNull List<Ao3Comment> rootComments,
            int totalCommentsCount,
            int currentPage,
            int totalPages,
            boolean isGuestCommentAllowed,
            boolean isCommentsDisabled,
            boolean isModerated,
            @Nullable String csrfToken
    ) {
        this.rootComments = Collections.unmodifiableList(new ArrayList<>(rootComments));
        List<Ao3Comment> flat = new ArrayList<>();
        for (Ao3Comment root : rootComments) {
            flat.addAll(root.flatten());
        }
        this.flattenedList = Collections.unmodifiableList(flat);
        this.totalCommentsCount = totalCommentsCount;
        this.currentPage = currentPage;
        this.totalPages = Math.max(1, totalPages);
        this.isGuestCommentAllowed = isGuestCommentAllowed;
        this.isCommentsDisabled = isCommentsDisabled;
        this.isModerated = isModerated;
        this.csrfToken = csrfToken != null ? csrfToken : "";
    }

    @NonNull
    public List<Ao3Comment> getRootComments() {
        return rootComments;
    }

    @NonNull
    public List<Ao3Comment> getFlattenedList() {
        return flattenedList;
    }

    public int getTotalCommentsCount() {
        return totalCommentsCount;
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public boolean isGuestCommentAllowed() {
        return isGuestCommentAllowed;
    }

    public boolean isCommentsDisabled() {
        return isCommentsDisabled;
    }

    public boolean isModerated() {
        return isModerated;
    }

    @NonNull
    public String getCsrfToken() {
        return csrfToken;
    }
}
