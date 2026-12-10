package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.HorizontalScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 配合 {@link TwoRowHorizontalTagLayout} 使用的横向滚动容器，
 * 在测量阶段将当前可视区域宽度透传给子容器，以便精准在两行内折行并在超出时向右延伸。
 */
public class TwoRowTagScrollView extends HorizontalScrollView {

    public TwoRowTagScrollView(@NonNull Context context) {
        super(context);
    }

    public TwoRowTagScrollView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public TwoRowTagScrollView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        if (widthMode != MeasureSpec.UNSPECIFIED && widthSize > 0) {
            int viewportWidth = Math.max(0, widthSize - getPaddingLeft() - getPaddingRight());
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child instanceof TwoRowHorizontalTagLayout) {
                    ((TwoRowHorizontalTagLayout) child).setViewportWidth(viewportWidth);
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
