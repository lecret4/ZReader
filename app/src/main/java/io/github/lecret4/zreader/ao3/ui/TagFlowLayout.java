package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

/**
 * 标签流式排版布局 (TagFlowLayout)
 * 职责：
 * 1. 自动测量并在达到屏幕行宽边界时优雅折行；
 * 2. 适用于 AO3 圈子徽章流、标签流与生效条件胶囊流；
 * 3. 内部提供子 View 对象池与索引复用，杜绝频繁 removeAllViews() 与内存抖动；
 * 4. onMeasure 与 onLayout 采用原生轻量数组索引，零临时对象分配。
 */
public class TagFlowLayout extends ViewGroup {

    private int horizontalSpacing = 16; // 默认水平间距 (px)
    private int verticalSpacing = 14;   // 默认行间距 (px)

    // 轻量原生行索引数组，杜绝 onMeasure 阶段分配 ArrayList<List<View>>
    private int[] lineStartIndices = new int[32];
    private int[] lineEndIndices = new int[32];
    private int[] lineHeights = new int[32];
    private int lineCount = 0;

    public TagFlowLayout(Context context) {
        super(context);
        init(context, null);
    }

    public TagFlowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public TagFlowLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        float density = context.getResources().getDisplayMetrics().density;
        horizontalSpacing = (int) (6 * density);
        verticalSpacing = (int) (6 * density);
    }

    public void setSpacing(int horizontalSpacingPx, int verticalSpacingPx) {
        this.horizontalSpacing = horizontalSpacingPx;
        this.verticalSpacing = verticalSpacingPx;
        requestLayout();
    }

    /**
     * 获取或按需创建子 TextView，实现子视图对象池高效复用
     */
    @NonNull
    public TextView getOrCreateChildTextView(int index) {
        if (index < getChildCount()) {
            View child = getChildAt(index);
            if (child instanceof TextView) {
                child.setVisibility(View.VISIBLE);
                return (TextView) child;
            }
        }
        TextView tv = new TextView(getContext());
        addView(tv, index);
        return tv;
    }

    /**
     * 隐藏超出实际使用数量的子 View，避免频繁 removeAllViews
     */
    public void trimUnusedViews(int usedCount) {
        int total = getChildCount();
        for (int i = usedCount; i < total; i++) {
            View v = getChildAt(i);
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        }
    }

    /**
     * 根据设置的 Tag Key 查找可见的子 TextView，用于细粒度单标签增量刷新
     */
    @Nullable
    public TextView findChildByTagKey(@Nullable String tagKey) {
        if (tagKey == null || tagKey.isEmpty()) return null;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View v = getChildAt(i);
            if (v != null && v.getVisibility() != View.GONE && v instanceof TextView) {
                if (tagKey.equals(v.getTag())) {
                    return (TextView) v;
                }
            }
        }
        return null;
    }

    private void ensureLineCapacity(int requiredCapacity) {
        if (requiredCapacity >= lineStartIndices.length) {
            int newCap = Math.max(requiredCapacity + 16, lineStartIndices.length * 2);
            lineStartIndices = Arrays.copyOf(lineStartIndices, newCap);
            lineEndIndices = Arrays.copyOf(lineEndIndices, newCap);
            lineHeights = Arrays.copyOf(lineHeights, newCap);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);

        lineCount = 0;

        int paddingLeft = getPaddingLeft();
        int paddingRight = getPaddingRight();
        int paddingTop = getPaddingTop();
        int paddingBottom = getPaddingBottom();

        int availableWidth = widthSize - paddingLeft - paddingRight;

        int lineWidth = 0;
        int lineHeight = 0;
        int totalHeight = 0;
        int maxLineWidth = 0;

        int lineStartIndex = -1;
        int lastVisibleIndex = -1;
        int count = getChildCount();

        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child == null || child.getVisibility() == GONE) continue;

            measureChild(child, widthMeasureSpec, heightMeasureSpec);
            int childWidth = child.getMeasuredWidth();
            int childHeight = child.getMeasuredHeight();

            if (lineStartIndex == -1) {
                lineStartIndex = i;
            }

            if (lineWidth + childWidth > availableWidth && lastVisibleIndex != -1) {
                // 折行并记录上一行
                ensureLineCapacity(lineCount + 1);
                lineStartIndices[lineCount] = lineStartIndex;
                lineEndIndices[lineCount] = lastVisibleIndex;
                lineHeights[lineCount] = lineHeight;
                lineCount++;

                totalHeight += lineHeight + verticalSpacing;
                maxLineWidth = Math.max(maxLineWidth, lineWidth);

                lineStartIndex = i;
                lineWidth = 0;
                lineHeight = 0;
            }

            lastVisibleIndex = i;
            lineWidth += childWidth + horizontalSpacing;
            lineHeight = Math.max(lineHeight, childHeight);
        }

        if (lineStartIndex != -1 && lastVisibleIndex != -1) {
            ensureLineCapacity(lineCount + 1);
            lineStartIndices[lineCount] = lineStartIndex;
            lineEndIndices[lineCount] = lastVisibleIndex;
            lineHeights[lineCount] = lineHeight;
            lineCount++;

            totalHeight += lineHeight;
            maxLineWidth = Math.max(maxLineWidth, lineWidth);
        }

        totalHeight += paddingTop + paddingBottom;
        int finalWidth = (widthMode == MeasureSpec.EXACTLY) ? widthSize : Math.min(widthSize, maxLineWidth + paddingLeft + paddingRight);
        int finalHeight = (heightMode == MeasureSpec.EXACTLY) ? heightSize : totalHeight;

        setMeasuredDimension(finalWidth, finalHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int leftStart = getPaddingLeft();
        int topStart = getPaddingTop();

        for (int line = 0; line < lineCount; line++) {
            int startIdx = lineStartIndices[line];
            int endIdx = lineEndIndices[line];
            int lineHeight = lineHeights[line];
            int currentLeft = leftStart;

            for (int i = startIdx; i <= endIdx; i++) {
                View child = getChildAt(i);
                if (child == null || child.getVisibility() == GONE) continue;

                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();

                // 垂直居中
                int topOffset = (lineHeight - childHeight) / 2;
                int childTop = topStart + topOffset;
                int childBottom = childTop + childHeight;
                int childRight = currentLeft + childWidth;

                child.layout(currentLeft, childTop, childRight, childBottom);
                currentLeft += childWidth + horizontalSpacing;
            }

            topStart += lineHeight + verticalSpacing;
        }
    }
}
