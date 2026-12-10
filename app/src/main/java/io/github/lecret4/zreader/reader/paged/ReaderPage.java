package io.github.lecret4.zreader.reader.paged;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/**
 * Immutable representation of a single horizontal page in the paged reader.
 */
public final class ReaderPage {

    @NonNull
    public final List<PageSlice> slices;
    public final int chapterIndex;
    public final long startGlobalOffset;
    public final long endGlobalOffset;
    @NonNull
    public final ReaderPageAnchor startAnchor;
    public final int firstAdapterPos;
    public final int lastAdapterPos;
    public final int firstParaIndex;
    public final int lastParaIndex;
    public final boolean requiresScrollFallback;

    public ReaderPage(@NonNull List<PageSlice> slices,
                      int chapterIndex,
                      long startGlobalOffset,
                      long endGlobalOffset,
                      @NonNull ReaderPageAnchor startAnchor,
                      int firstAdapterPos,
                      int lastAdapterPos,
                      int firstParaIndex,
                      int lastParaIndex,
                      boolean requiresScrollFallback) {
        this.slices = Collections.unmodifiableList(slices);
        this.chapterIndex = Math.max(0, chapterIndex);
        this.startGlobalOffset = Math.max(0L, startGlobalOffset);
        this.endGlobalOffset = Math.max(this.startGlobalOffset, endGlobalOffset);
        this.startAnchor = startAnchor;
        this.firstAdapterPos = firstAdapterPos;
        this.lastAdapterPos = lastAdapterPos;
        this.firstParaIndex = firstParaIndex;
        this.lastParaIndex = lastParaIndex;
        this.requiresScrollFallback = requiresScrollFallback;
    }
}
