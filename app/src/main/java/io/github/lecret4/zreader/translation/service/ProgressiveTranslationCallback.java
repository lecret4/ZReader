package io.github.lecret4.zreader.translation.service;

import androidx.annotation.NonNull;
import java.util.List;

/**
 * 支持切片增量渐进式交付的翻译回调契约。
 * 允许在整个批次尚未完全结束时，逐切片（Chunk）向调用方提前通知并回填已完成的局部译文。
 */
public interface ProgressiveTranslationCallback extends TranslationCallback<List<String>> {

    /**
     * 当某一个中间切片翻译成功并完成槽位还原时触发
     *
     * @param offsetInBatch 在总待译列表中的起始下标（0-based）
     * @param chunkResults 本切片还原出的局部译文列表
     */
    void onChunkSuccess(int offsetInBatch, @NonNull List<String> chunkResults);
}
