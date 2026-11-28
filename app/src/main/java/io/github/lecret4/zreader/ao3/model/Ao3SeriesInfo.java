package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.Objects;

/**
 * AO3 作品所属系列指针实体 (Ao3SeriesInfo)
 * 记录单篇作品在某个系列中的序号、所属系列 ID、名称以及序号前缀文案。
 */
public class Ao3SeriesInfo implements Serializable {

    private final String seriesId;
    private final String seriesTitle;
    private final int part;
    private final String partPrefix;

    public Ao3SeriesInfo(@NonNull String seriesId, @NonNull String seriesTitle, int part) {
        this(seriesId, seriesTitle, part, "Part " + Math.max(1, part) + " of ");
    }

    public Ao3SeriesInfo(@NonNull String seriesId, @NonNull String seriesTitle, int part, @Nullable String partPrefix) {
        this.seriesId = seriesId.trim();
        this.seriesTitle = seriesTitle.trim();
        this.part = Math.max(1, part);
        this.partPrefix = (partPrefix != null && !partPrefix.isEmpty()) ? partPrefix : ("Part " + this.part + " of ");
    }

    @NonNull
    public String getSeriesId() {
        return seriesId;
    }

    @NonNull
    public String getSeriesTitle() {
        return seriesTitle;
    }

    public int getPart() {
        return part;
    }

    @NonNull
    public String getPartPrefix() {
        return partPrefix;
    }

    @NonNull
    public String formatDisplayText() {
        return partPrefix + seriesTitle;
    }

    @NonNull
    public Ao3SeriesInfo withTitle(@NonNull String newTitle) {
        return new Ao3SeriesInfo(seriesId, newTitle, part, partPrefix);
    }

    @NonNull
    public Ao3SeriesInfo withPrefix(@NonNull String newPrefix) {
        return new Ao3SeriesInfo(seriesId, seriesTitle, part, newPrefix);
    }

    @NonNull
    public Ao3SeriesInfo withTitleAndPrefix(@NonNull String newTitle, @NonNull String newPrefix) {
        return new Ao3SeriesInfo(seriesId, newTitle, part, newPrefix);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Ao3SeriesInfo that = (Ao3SeriesInfo) o;
        return part == that.part &&
                Objects.equals(seriesId, that.seriesId) &&
                Objects.equals(seriesTitle, that.seriesTitle) &&
                Objects.equals(partPrefix, that.partPrefix);
    }

    @Override
    public int hashCode() {
        return Objects.hash(seriesId, seriesTitle, part, partPrefix);
    }

    @Override
    public String toString() {
        return formatDisplayText();
    }
}
