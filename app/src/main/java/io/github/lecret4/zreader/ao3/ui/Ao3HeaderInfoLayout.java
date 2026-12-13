package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;

/**
 * AO3 作品卡片头部自适应容器 (Ao3HeaderInfoLayout)
 * <p>
 * 布局契约：
 * 1. 水平排版：
 *    - 左列 (标题/作者/同人圈)：自适应填充剩余宽度 (totalWidth - 80dp - 8dp)；
 *    - 右侧 (日期 + 进度状态视图)：固定紧凑宽度 80dp，贴右排布；
 *    - 无论进度状态如何切换、出现或隐藏，左列宽度始终绝对恒定，绝不挤压左侧同人圈标签。
 * 2. 垂直排版：
 *    - 日期置于右上角；
 *    - 进度可视化视图置于日期下方；
 *    - 高度自适应：整体高度取 max(左列高度, 右侧总高度)；
 *    - 若同人圈标签过短，右侧进度视图 (特别是换行后的错误态) 自然撑开容器高度，推开下方其余标签组；
 *    - 若同人圈较长，进度视图高度拉伸并垂直居中。
 */
public class Ao3HeaderInfoLayout extends ViewGroup {

    public static final int FIXED_RIGHT_WIDTH_DP = 80;
    public static final int MARGIN_BETWEEN_DP = 8;
    public static final int DATE_BOTTOM_MARGIN_DP = 4;

    public Ao3HeaderInfoLayout(@NonNull Context context) {
        this(context, null);
    }

    public Ao3HeaderInfoLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Ao3HeaderInfoLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        float density = getResources().getDisplayMetrics().density;
        int marginBetweenPx = Math.round(MARGIN_BETWEEN_DP * density);
        int dateBottomMarginPx = Math.round(DATE_BOTTOM_MARGIN_DP * density);

        View leftView = findViewById(R.id.layout_work_left_header);
        View dateView = findViewById(R.id.tv_work_date);
        View rightSlotView = resolveRightSlotView();

        if (leftView == null && getChildCount() > 0) leftView = getChildAt(0);
        if (dateView == null && getChildCount() > 1) dateView = getChildAt(1);
        if (rightSlotView == null && getChildCount() > 2) rightSlotView = getChildAt(2);

        // 1. 测量右上角日期 (按 AT_MOST 测量其实际所需宽度，确保在日期格式较长或包含微内边距时绝不发生字尾截断)
        int dateHeight = 0;
        int dateWidth = 0;
        if (dateView != null && dateView.getVisibility() != GONE) {
            dateView.measure(
                    MeasureSpec.makeMeasureSpec(widthSize / 2, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            );
            dateHeight = dateView.getMeasuredHeight();
            dateWidth = dateView.getMeasuredWidth();
        }

        int rightWidthPx = Math.max(Math.round(FIXED_RIGHT_WIDTH_DP * density), dateWidth);
        int leftWidthPx = Math.max(0, widthSize - rightWidthPx - marginBetweenPx);

        // 2. 测量左列 (标题/作者/同人圈)
        int leftHeight = 0;
        if (leftView != null && leftView.getVisibility() != GONE) {
            leftView.measure(
                    MeasureSpec.makeMeasureSpec(leftWidthPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            );
            leftHeight = leftView.getMeasuredHeight();
        }

        // 3. 测量右侧下方槽位（进度视图或预览提示，先以 UNSPECIFIED 获取自然内容高度）
        int rightSlotHeight = 0;
        boolean hasRightSlot = rightSlotView != null && rightSlotView.getVisibility() != GONE;
        if (hasRightSlot) {
            rightSlotView.measure(
                    MeasureSpec.makeMeasureSpec(rightWidthPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            );
            rightSlotHeight = rightSlotView.getMeasuredHeight();
        }

        int rightTotalHeight = dateHeight + (hasRightSlot ? (dateBottomMarginPx + rightSlotHeight) : 0);
        int finalHeight = Math.max(leftHeight, rightTotalHeight);

        // 4. 当左侧同人圈较长时，右侧下方槽位扩展高度至填满日期下方的剩余空间，实现垂直居中
        if (hasRightSlot) {
            int remainingHeight = Math.max(rightSlotHeight, finalHeight - dateHeight - dateBottomMarginPx);
            rightSlotView.measure(
                    MeasureSpec.makeMeasureSpec(rightWidthPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(remainingHeight, MeasureSpec.EXACTLY)
            );
        }

        setMeasuredDimension(widthSize, finalHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        float density = getResources().getDisplayMetrics().density;
        int marginBetweenPx = Math.round(MARGIN_BETWEEN_DP * density);
        int dateBottomMarginPx = Math.round(DATE_BOTTOM_MARGIN_DP * density);

        View leftView = findViewById(R.id.layout_work_left_header);
        View dateView = findViewById(R.id.tv_work_date);
        View rightSlotView = resolveRightSlotView();

        if (leftView == null && getChildCount() > 0) leftView = getChildAt(0);
        if (dateView == null && getChildCount() > 1) dateView = getChildAt(1);
        if (rightSlotView == null && getChildCount() > 2) rightSlotView = getChildAt(2);

        // 布局右上角日期 (贴右)
        int dateHeight = 0;
        int dateWidth = 0;
        if (dateView != null && dateView.getVisibility() != GONE) {
            int dw = dateView.getMeasuredWidth();
            int dh = dateView.getMeasuredHeight();
            dateView.layout(width - dw, 0, width, dh);
            dateHeight = dh;
            dateWidth = dw;
        }

        int rightWidthPx = Math.max(Math.round(FIXED_RIGHT_WIDTH_DP * density), dateWidth);
        int leftWidthPx = Math.max(0, width - rightWidthPx - marginBetweenPx);

        // 布局左侧
        if (leftView != null && leftView.getVisibility() != GONE) {
            leftView.layout(0, 0, leftWidthPx, leftView.getMeasuredHeight());
        }

        // 布局右侧下方槽位 (日期下方，占满剩余高度垂直居中、贴右)
        if (rightSlotView != null && rightSlotView.getVisibility() != GONE) {
            int progTop = dateHeight + dateBottomMarginPx;
            int progBottom = Math.max(progTop + rightSlotView.getMeasuredHeight(), height);
            rightSlotView.layout(width - rightWidthPx, progTop, width, progBottom);
        }
    }

    @Nullable
    private View resolveRightSlotView() {
        View progressView = findViewById(R.id.view_work_trans_progress);
        if (progressView != null && progressView.getVisibility() != GONE) {
            return progressView;
        }
        View previewHint = findViewById(R.id.tv_preview_general_settings);
        if (previewHint != null && previewHint.getVisibility() != GONE) {
            return previewHint;
        }
        return progressView;
    }
}
