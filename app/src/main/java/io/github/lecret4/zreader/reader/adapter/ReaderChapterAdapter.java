package io.github.lecret4.zreader.reader.adapter;

import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 整本连续阅读模式下的视图块列表适配器 (ReaderChapterAdapter)
 * 继承自纯文本渲染引擎 (PlainTextRenderEngine)，向前兼容现有组件。
 */
public class ReaderChapterAdapter extends PlainTextRenderEngine {

    public ReaderChapterAdapter(List<ReaderBlock> blocks, final OnItemClickListener clickListener) {
        this(blocks, clickListener, null, SettingContext.global());
    }

    public ReaderChapterAdapter(List<ReaderBlock> blocks, final OnItemClickListener clickListener,
                                SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        super(null, blocks, new OnChapterActionListener() {
            @Override
            public void onItemClick() {
                if (clickListener != null) {
                    clickListener.onItemClick();
                }
            }

            @Override
            public void onTranslateSelection(int chapterIndex, String selectedSnippet) {
            }

            @Override
            public void onRetryTranslation(@NonNull io.github.lecret4.zreader.reader.ao3.node.Ao3Node node) {
            }
        }, settingsManager, settingCtx);
    }

    public ReaderChapterAdapter(List<ReaderBlock> blocks, OnChapterActionListener actionListener) {
        this(blocks, actionListener, null, SettingContext.global());
    }

    public ReaderChapterAdapter(List<ReaderBlock> blocks, OnChapterActionListener actionListener,
                                SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        super(null, blocks, actionListener, settingsManager, settingCtx);
    }

    public static ReaderChapterAdapter fromChapters(List<Chapter> chapters, OnChapterActionListener actionListener,
                                                    SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        List<ReaderBlock> converted = new ArrayList<>();
        if (chapters != null) {
            for (Chapter ch : chapters) {
                converted.add(new ReaderBlock(ch.getIndex(), ch.getStartIndexOnContent(), ch.getEndIndexOnContent(), "", ch.getTitle()));
            }
        }
        return new ReaderChapterAdapter(converted, actionListener, settingsManager, settingCtx);
    }
}
