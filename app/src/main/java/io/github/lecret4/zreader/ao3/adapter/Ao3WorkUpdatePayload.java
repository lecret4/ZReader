package io.github.lecret4.zreader.ao3.adapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * AO3 作品卡片局部更新增量 Payload (Ao3WorkUpdatePayload)
 * 供 RecyclerView onBindViewHolder(holder, pos, payloads) 识别差异刷新范围。
 */
public class Ao3WorkUpdatePayload {

    private boolean titleUpdated = false;
    private boolean summaryUpdated = false;
    private boolean shelfStatusUpdated = false;
    private final Set<String> updatedTagNames = new HashSet<>();

    public boolean isTitleUpdated() {
        return titleUpdated;
    }

    public void setTitleUpdated(boolean titleUpdated) {
        this.titleUpdated = titleUpdated;
    }

    public boolean isSummaryUpdated() {
        return summaryUpdated;
    }

    public void setSummaryUpdated(boolean summaryUpdated) {
        this.summaryUpdated = summaryUpdated;
    }

    public boolean isShelfStatusUpdated() {
        return shelfStatusUpdated;
    }

    public void setShelfStatusUpdated(boolean shelfStatusUpdated) {
        this.shelfStatusUpdated = shelfStatusUpdated;
    }

    @NonNull
    public Set<String> getUpdatedTagNames() {
        return Collections.unmodifiableSet(updatedTagNames);
    }

    public void addUpdatedTagName(@Nullable String tagName) {
        if (tagName != null && !tagName.trim().isEmpty()) {
            this.updatedTagNames.add(tagName.trim());
        }
    }

    public void addUpdatedTagNames(@Nullable Set<String> tagNames) {
        if (tagNames != null) {
            for (String t : tagNames) {
                addUpdatedTagName(t);
            }
        }
    }

    public void mergeWith(@Nullable Ao3WorkUpdatePayload other) {
        if (other == null) return;
        if (other.isTitleUpdated()) {
            this.titleUpdated = true;
        }
        if (other.isSummaryUpdated()) {
            this.summaryUpdated = true;
        }
        if (other.isShelfStatusUpdated()) {
            this.shelfStatusUpdated = true;
        }
        addUpdatedTagNames(other.getUpdatedTagNames());
    }

    public boolean isEmpty() {
        return !titleUpdated && !summaryUpdated && !shelfStatusUpdated && updatedTagNames.isEmpty();
    }
}
