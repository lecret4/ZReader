package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

/**
 * 最多两行的横向扩展标签布局 (TwoRowHorizontalTagLayout)
 * <p>
 * 布局规则：
 * 1. 先按可视视口宽度排满第一行，再排满第二行；
 * 2. 若标签总数超过两行视口宽度，后续标签依次追加到当前较短的一行并向右延伸，配合外层横向滚动查看；
 * 3. 整体高度严格控制在两行以内，确保悬浮筛选栏不会过度遮挡作品列表。
 */
public class TwoRowHorizontalTagLayout extends ViewGroup {

    private int horizontalSpacing;
    private int verticalSpacing;
    private int viewportWidthPx = 0;

    private int[] childRow = new int[32];
    private int[] childX = new int[32];
    private int row1Height = 0;
    private int row2Height = 0;
    private int row2Count = 0;

    public TwoRowHorizontalTagLayout(@NonNull Context context) {
        this(context, null);
    }

    public TwoRowHorizontalTagLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TwoRowHorizontalTagLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = context.getResources().getDisplayMetrics().density;
        horizontalSpacing = Math.round(6f * density);
        verticalSpacing = Math.round(6f * density);
    }

    public void setViewportWidth(int viewportWidthPx) {
        int clamped = Math.max(0, viewportWidthPx);
        if (this.viewportWidthPx != clamped) {
            this.viewportWidthPx = clamped;
            requestLayout();
        }
    }

    public void setSpacing(int horizontalSpacingPx, int verticalSpacingPx) {
        this.horizontalSpacing = Math.max(0, horizontalSpacingPx);
        this.verticalSpacing = Math.max(0, verticalSpacingPx);
        requestLayout();
    }

    private void ensureCapacity(int count) {
        if (count > childRow.length) {
            int newCap = Math.max(count + 16, childRow.length * 2);
            childRow = Arrays.copyOf(childRow, newCap);
            childX = Arrays.copyOf(childX, newCap);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int padLeft = getPaddingLeft();
        int padRight = getPaddingRight();
        int padTop = getPaddingTop();
        int padBottom = getPaddingBottom();

        int effectiveViewportWidth = viewportWidthPx;
        if (effectiveViewportWidth <= 0) {
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                effectiveViewportWidth = MeasureSpec.getSize(widthMeasureSpec);
            } else {
                effectiveViewportWidth = getResources().getDisplayMetrics().widthPixels;
            }
        }
        int availableWidth = Math.max(0, effectiveViewportWidth - padLeft - padRight);

        int count = getChildCount();
        ensureCapacity(count);

        int row1Width = 0;
        int row2Width = 0;
        row1Height = 0;
        row2Height = 0;
        int row1Count = 0;
        row2Count = 0;
        boolean row1Filled = false;
        boolean row2Filled = false;

        int unspecifiedSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child == null || child.getVisibility() == GONE) {
                childRow[i] = -1;
                childX[i] = 0;
                continue;
            }

            child.measure(unspecifiedSpec, unspecifiedSpec);
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();

            int targetRow;
            if (!row1Filled) {
                int candidateW = (row1Count == 0) ? w : (row1Width + horizontalSpacing + w);
                if (row1Count == 0 || candidateW <= availableWidth) {
                    targetRow = 0;
                } else {
                    row1Filled = true;
                    targetRow = 1;
                }
            } else if (!row2Filled) {
                int candidateW = (row2Count == 0) ? w : (row2Width + horizontalSpacing + w);
                if (row2Count == 0 || candidateW <= availableWidth) {
                    targetRow = 1;
                } else {
                    row2Filled = true;
                    targetRow = (row1Width <= row2Width) ? 0 : 1;
                }
            } else {
                targetRow = (row1Width <= row2Width) ? 0 : 1;
            }

            childRow[i] = targetRow;
            if (targetRow == 0) {
                childX[i] = (row1Count == 0) ? 0 : (row1Width + horizontalSpacing);
                row1Width = childX[i] + w;
                row1Height = Math.max(row1Height, h);
                row1Count++;
            } else {
                childX[i] = (row2Count == 0) ? 0 : (row2Width + horizontalSpacing);
                row2Width = childX[i] + w;
                row2Height = Math.max(row2Height, h);
                row2Count++;
            }
        }

        int contentWidth = Math.max(row1Width, row2Width);
        int contentHeight = 0;
        if (row1Count > 0) {
            contentHeight = row1Height + (row2Count > 0 ? verticalSpacing + row2Height : 0);
        }

        setMeasuredDimension(
                resolveSize(padLeft + contentWidth + padRight, widthMeasureSpec),
                resolveSize(padTop + contentHeight + padBottom, heightMeasureSpec)
        );
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int padLeft = getPaddingLeft();
        int padTop = getPaddingTop();
        int row2Top = padTop + row1Height + verticalSpacing;

        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child == null || child.getVisibility() == GONE || childRow[i] < 0) {
                continue;
            }
            int row = childRow[i];
            int rowTop = (row == 0) ? padTop : row2Top;
            int rowH = (row == 0) ? row1Height : row2Height;

            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            int left = padLeft + childX[i];
            int top = rowTop + (rowH - h) / 2;
            child.layout(left, top, left + w, top + h);
        }
    }
}
