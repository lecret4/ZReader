package io.github.lecret4.zreader.shelf.view;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

/**
 * 支持选区变化回调的书架备注输入框 (ShelfNoteEditText)
 */
public class ShelfNoteEditText extends AppCompatEditText {

    public interface OnSelectionChangeListener {
        void onSelectionChanged(int selStart, int selEnd);
    }

    @Nullable
    private OnSelectionChangeListener selectionChangeListener;

    public ShelfNoteEditText(@NonNull Context context) {
        super(context);
    }

    public ShelfNoteEditText(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public ShelfNoteEditText(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setOnSelectionChangeListener(@Nullable OnSelectionChangeListener listener) {
        this.selectionChangeListener = listener;
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (selectionChangeListener != null) {
            selectionChangeListener.onSelectionChanged(selStart, selEnd);
        }
    }
}
