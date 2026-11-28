package io.github.lecret4.zreader.reader.helper;

import android.graphics.Rect;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;

/**
 * 统一的阅读器正文划选与 ActionMode 回调 (ReaderSelectionActionModeCallback)
 * 职责：
 * 1. 注入并管理原生悬浮菜单中的 [翻译] 选项；
 * 2. 实时向 ReaderSelectionTracker 同步选区文本变动；
 * 3. 彻底取代各节点内部冗余分散的 CustomSelectionActionModeCallback 实现。
 */
public class ReaderSelectionActionModeCallback extends ActionMode.Callback2 {

    private final TextView textView;
    private final ReaderSelectionTracker tracker;
    private final PlainTextRenderEngine.OnChapterActionListener listener;
    private int chapterIndex;

    public ReaderSelectionActionModeCallback(@NonNull TextView textView,
                                            @NonNull ReaderSelectionTracker tracker,
                                            @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                            int chapterIndex) {
        this.textView = textView;
        this.tracker = tracker;
        this.listener = listener;
        this.chapterIndex = chapterIndex;
    }

    public void setChapterIndex(int chapterIndex) {
        this.chapterIndex = chapterIndex;
    }

    private void addOrUpdateCustomItems(Menu menu) {
        if (menu == null) return;
        menu.removeItem(PlainTextRenderEngine.MENU_ITEM_TRANSLATE);
        menu.add(Menu.NONE, PlainTextRenderEngine.MENU_ITEM_TRANSLATE, 1,
                        textView.getContext().getString(R.string.common_menu_translate))
                .setIcon(R.drawable.ic_translate)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
    }

    @Nullable
    private String extractSelectedText() {
        if (textView == null || textView.getText() == null) return null;
        int start = textView.getSelectionStart();
        int end = textView.getSelectionEnd();
        if (start >= 0 && end > start && end <= textView.getText().length()) {
            return textView.getText().subSequence(start, end).toString();
        }
        return null;
    }

    @Override
    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
        addOrUpdateCustomItems(menu);
        String selected = extractSelectedText();
        if (selected != null && !selected.trim().isEmpty()) {
            tracker.onSelectionCreated(textView, selected);
        }
        return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
        addOrUpdateCustomItems(menu);
        String selected = extractSelectedText();
        if (selected != null && !selected.trim().isEmpty()) {
            tracker.onSelectionChanged(textView, selected);
        }
        return true;
    }

    @Override
    public void onGetContentRect(ActionMode mode, View view, Rect outRect) {
        super.onGetContentRect(mode, view, outRect);
        String selected = extractSelectedText();
        if (selected != null && !selected.trim().isEmpty()) {
            tracker.onSelectionChanged(textView, selected);
        }
    }

    @Override
    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
        if (item.getItemId() == PlainTextRenderEngine.MENU_ITEM_TRANSLATE) {
            String selected = extractSelectedText();
            if (selected != null && !selected.trim().isEmpty()) {
                if (listener != null) {
                    listener.onTranslateSelection(chapterIndex, selected);
                }
            }
            mode.finish();
            return true;
        }
        return false;
    }

    @Override
    public void onDestroyActionMode(ActionMode mode) {
        tracker.onSelectionDestroyed(textView);
    }
}
