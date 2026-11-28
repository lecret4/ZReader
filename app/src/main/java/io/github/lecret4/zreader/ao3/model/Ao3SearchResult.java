package io.github.lecret4.zreader.ao3.model;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 搜文结果实体 (Ao3SearchResult)
 */
public class Ao3SearchResult implements Serializable {

    private final List<Ao3WorkItem> works;
    private final int totalCount;
    private final int currentPage;
    private final int totalPages;
    private final int pageSize;

    public Ao3SearchResult(List<Ao3WorkItem> works, int totalCount, int currentPage, int totalPages, int pageSize) {
        this.works = works != null ? works : Collections.emptyList();
        this.totalCount = totalCount;
        this.currentPage = currentPage;
        this.totalPages = totalPages;
        this.pageSize = pageSize;
    }

    public List<Ao3WorkItem> getWorks() {
        return works;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public int getPageSize() {
        return pageSize;
    }
}
