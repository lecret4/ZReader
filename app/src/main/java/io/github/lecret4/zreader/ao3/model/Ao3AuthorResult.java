package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 作者作品列表响应结果实体 (Ao3AuthorResult)
 * 包含作者元数据、当前分页作品列表与分页信息。
 */
public class Ao3AuthorResult implements Serializable {

    private final Ao3AuthorDetails details;
    private final List<Ao3WorkItem> works;
    private final int currentPage;
    private final int totalPages;
    private final int totalWorksCount;

    public Ao3AuthorResult(@NonNull Ao3AuthorDetails details,
                           @Nullable List<Ao3WorkItem> works,
                           int currentPage,
                           int totalPages,
                           int totalWorksCount) {
        this.details = details;
        this.works = works != null ? new ArrayList<>(works) : Collections.emptyList();
        this.currentPage = Math.max(1, currentPage);
        this.totalPages = Math.max(1, totalPages);
        this.totalWorksCount = Math.max(this.works.size(), totalWorksCount);
    }

    @NonNull
    public Ao3AuthorDetails getDetails() {
        return details;
    }

    @NonNull
    public List<Ao3WorkItem> getWorks() {
        return Collections.unmodifiableList(works);
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public int getTotalWorksCount() {
        return totalWorksCount;
    }
}
