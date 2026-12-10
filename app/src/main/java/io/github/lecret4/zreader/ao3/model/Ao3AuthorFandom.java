package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.Serializable;

/**
 * AO3 作者页统计的同人圈条目 (Ao3AuthorFandom)
 */
public class Ao3AuthorFandom implements Serializable {

    private final String name;
    private final int count;
    private final String fandomId;

    public Ao3AuthorFandom(@NonNull String name, int count, @Nullable String fandomId) {
        this.name = name.trim();
        this.count = Math.max(0, count);
        this.fandomId = fandomId != null ? fandomId.trim() : "";
    }

    @NonNull
    public String getName() {
        return name;
    }

    public int getCount() {
        return count;
    }

    @NonNull
    public String getFandomId() {
        return fandomId;
    }
}
