package io.github.lecret4.zreader.settings.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

/**
 * 上下自由拖拽调节分屏容器 (DraggableSplitLayout)
 * 内部严格包含 3 个子组件：
 * 1. 上半区滚动页面 (Top Pane, 承载作品预览卡片)；
 * 2. 中间可拖拽指示把手分割条 (SplitterHandleView)；
 * 3. 下半区滚动页面 (Bottom Pane, 承载动态依赖属性卡片)。
 * 深度支持：允许自由拖拽调节至最顶部（收起上半区）或最底部（收起下半区）、平滑实时重绘、比例持久化记忆及 ThemePalette 配色。
 */
public class DraggableSplitLayout extends ViewGroup implements Themable, SplitterHandleView.OnSplitterDragListener {

    private static final String PREFS_NAME = "zreader_settings_ui";
    private static final String KEY_SPLIT_RATIO = "ao3_card_split_ratio";

    private static final float DEFAULT_RATIO = 0.44f;
    private static final float MIN_RATIO = 0.0f;
    private static final float MAX_RATIO = 1.0f;

    private static final int MIN_TOP_DP = 0;
    private static final int MIN_BOTTOM_DP = 0;

    private View topPane;
    private SplitterHandleView splitterBar;
    private View bottomPane;

    private float splitRatio = DEFAULT_RATIO;
    private int topHeightPx = 0;

    public DraggableSplitLayout(Context context) {
        super(context);
        init(context);
    }

    public DraggableSplitLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public DraggableSplitLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        this.splitRatio = StorageManager.getInstance(context).loadSettingsSplitRatio(DEFAULT_RATIO);
        if (Float.isNaN(this.splitRatio) || this.splitRatio < MIN_RATIO || this.splitRatio > MAX_RATIO) {
            this.splitRatio = DEFAULT_RATIO;
        }
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        if (getChildCount() >= 3) {
            topPane = getChildAt(0);
            View middle = getChildAt(1);
            bottomPane = getChildAt(2);

            if (middle instanceof SplitterHandleView) {
                splitterBar = (SplitterHandleView) middle;
                splitterBar.setOnSplitterDragListener(this);
            }
        }
    }

    public float getSplitRatio() {
        return splitRatio;
    }

    public void setSplitRatio(float ratio) {
        float clamped = Math.max(MIN_RATIO, Math.min(MAX_RATIO, ratio));
        boolean hitBoundary = (clamped == MIN_RATIO && this.splitRatio != MIN_RATIO)
                || (clamped == MAX_RATIO && this.splitRatio != MAX_RATIO);
        if (Math.abs(this.splitRatio - clamped) > 0.001f || hitBoundary) {
            this.splitRatio = clamped;
            requestLayout();
        }
    }

    @Override
    public void onDragStart() {
        // 拖拽开始
    }

    @Override
    public void onDrag(float dy) {
        if (getHeight() <= 0 || splitterBar == null) return;
        int splitterHeight = splitterBar.getHeight();
        int availableHeight = getHeight() - splitterHeight - getPaddingTop() - getPaddingBottom();
        if (availableHeight <= 0) return;

        float dRatio = dy / (float) availableHeight;
        setSplitRatio(splitRatio + dRatio);
    }

    @Override
    public void onDragEnd() {
        // 异步保存用户定制的高度比例
        post(() -> {
            try {
                StorageManager.getInstance(getContext()).saveSettingsSplitRatio(splitRatio);
            } catch (Exception ignored) {}
        });
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);

        float density = getResources().getDisplayMetrics().density;
        int minTopPx = (int) (MIN_TOP_DP * density);
        int minBottomPx = (int) (MIN_BOTTOM_DP * density);

        int contentWidth = width - getPaddingLeft() - getPaddingRight();
        int widthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, contentWidth), MeasureSpec.EXACTLY);

        // 1. 测量中部分割条
        int splitterHeight = (int) (28 * density);
        if (splitterBar != null) {
            splitterBar.measure(widthSpec, MeasureSpec.makeMeasureSpec(splitterHeight, MeasureSpec.EXACTLY));
            splitterHeight = splitterBar.getMeasuredHeight();
        }

        // 2. 计算可供上下两半分配的高度
        int availableHeight = height - splitterHeight - getPaddingTop() - getPaddingBottom();
        if (availableHeight <= 0) {
            availableHeight = 0;
            topHeightPx = 0;
        } else {
            int calculatedTop = Math.round(availableHeight * splitRatio);
            int safeMinTop = Math.min(minTopPx, availableHeight / 2);
            int safeMinBottom = Math.min(minBottomPx, availableHeight / 2);

            calculatedTop = Math.max(safeMinTop, Math.min(calculatedTop, availableHeight - safeMinBottom));
            topHeightPx = calculatedTop;
        }

        int bottomHeightPx = Math.max(0, availableHeight - topHeightPx);

        // 3. 测量上半区与下半区
        if (topPane != null) {
            topPane.measure(widthSpec, MeasureSpec.makeMeasureSpec(topHeightPx, MeasureSpec.EXACTLY));
        }
        if (bottomPane != null) {
            bottomPane.measure(widthSpec, MeasureSpec.makeMeasureSpec(bottomHeightPx, MeasureSpec.EXACTLY));
        }

        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int left = getPaddingLeft();
        int right = getWidth() - getPaddingRight();
        int curY = getPaddingTop();

        if (topPane != null) {
            topPane.layout(left, curY, right, curY + topHeightPx);
            curY += topHeightPx;
        }

        if (splitterBar != null) {
            int splitterH = splitterBar.getMeasuredHeight();
            splitterBar.layout(left, curY, right, curY + splitterH);
            curY += splitterH;
        }

        if (bottomPane != null) {
            int bottomH = Math.max(0, getHeight() - getPaddingBottom() - curY);
            bottomPane.layout(left, curY, right, curY + bottomH);
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        if (splitterBar != null) {
            splitterBar.applyTheme(palette);
        }
        setBackgroundColor(palette.primaryBg);
    }
}
