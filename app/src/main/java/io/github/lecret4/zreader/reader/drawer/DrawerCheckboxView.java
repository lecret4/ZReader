package io.github.lecret4.zreader.reader.drawer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.widget.Checkable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.theme.ReaderThemePalette;

/**
 * 显示抽屉专属「口 + 溢出 √」自定义勾选框视图
 * 勾选时 √ 自方框内部起笔并向右上角适度溢出方框边界，支持随 ReaderThemePalette 动态着色。
 */
public class DrawerCheckboxView extends View implements Checkable {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(@NonNull DrawerCheckboxView view, boolean isChecked);
    }

    private boolean checked = false;
    private int accentColor = 0xFF3E5F75;
    private int subtleFillColor = 0x1A3E5F75;
    private int uncheckedBorderColor = 0xFF7A7266;
    private int uncheckedFillColor = 0x06000000;
    private int cutoutColor = 0xFFFAF6EC;

    private final Paint boxFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkCutoutPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF boxRect = new RectF();
    private final Path checkPath = new Path();
    private final Path cutoutPath = new Path();

    @Nullable
    private OnCheckedChangeListener checkedChangeListener;

    public DrawerCheckboxView(@NonNull Context context) {
        this(context, null);
    }

    public DrawerCheckboxView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public DrawerCheckboxView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initPaints();
    }

    private void initPaints() {
        boxFillPaint.setStyle(Paint.Style.FILL);

        boxStrokePaint.setStyle(Paint.Style.STROKE);
        boxStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        boxStrokePaint.setStrokeJoin(Paint.Join.ROUND);

        checkCutoutPaint.setStyle(Paint.Style.STROKE);
        checkCutoutPaint.setStrokeCap(Paint.Cap.ROUND);
        checkCutoutPaint.setStrokeJoin(Paint.Join.ROUND);

        checkPaint.setStyle(Paint.Style.STROKE);
        checkPaint.setStrokeCap(Paint.Cap.ROUND);
        checkPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setOnCheckedChangeListener(@Nullable OnCheckedChangeListener listener) {
        this.checkedChangeListener = listener;
    }

    public void applyTheme(@NonNull ReaderThemePalette palette) {
        this.accentColor = palette.accentPrimary;
        this.subtleFillColor = palette.accentSubtle;
        this.uncheckedBorderColor = ColorUtils.blendARGB(palette.carveBorder, palette.textSub, 0.55f);
        this.uncheckedFillColor = palette.isDark ? 0x0FFFFFFF : 0x06000000;
        this.cutoutColor = palette.drawerSurface;
        invalidate();
    }

    @Override
    public void setChecked(boolean checked) {
        setChecked(checked, true);
    }

    public void setChecked(boolean checked, boolean notifyListener) {
        if (this.checked == checked) return;
        this.checked = checked;
        invalidate();
        if (notifyListener && checkedChangeListener != null) {
            checkedChangeListener.onCheckedChanged(this, checked);
        }
    }

    @Override
    public boolean isChecked() {
        return checked;
    }

    @Override
    public void toggle() {
        setChecked(!checked, true);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredW = Math.round(dpToPx(22));
        int desiredH = Math.round(dpToPx(20));
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec)
        );
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        float d = getResources().getDisplayMetrics().density;
        float boxSize = 14f * d;
        float boxLeft = 2f * d;
        float boxTop = 4.5f * d;
        boxRect.set(boxLeft, boxTop, boxLeft + boxSize, boxTop + boxSize);
        float radius = 3.2f * d;

        boxStrokePaint.setStrokeWidth(1.5f * d);
        if (checked) {
            boxFillPaint.setColor(subtleFillColor);
            boxStrokePaint.setColor(accentColor);
        } else {
            boxFillPaint.setColor(uncheckedFillColor);
            boxStrokePaint.setColor(uncheckedBorderColor);
        }

        canvas.drawRoundRect(boxRect, radius, radius, boxFillPaint);
        canvas.drawRoundRect(boxRect, radius, radius, boxStrokePaint);

        if (checked) {
            float startX = boxLeft + 2.8f * d;
            float startY = boxTop + 7.2f * d;
            float midX = boxLeft + 6.2f * d;
            float midY = boxTop + 10.6f * d;
            // 右上角尾端适度溢出方框右/上边界
            float endX = boxLeft + boxSize + 3.2f * d;
            float endY = boxTop - 1.6f * d;

            // 在穿过边框处绘制微小隔断，让溢出 √ 更清晰立体
            cutoutPath.reset();
            cutoutPath.moveTo(midX + (endX - midX) * 0.45f, midY + (endY - midY) * 0.45f);
            cutoutPath.lineTo(midX + (endX - midX) * 0.90f, midY + (endY - midY) * 0.90f);
            checkCutoutPaint.setColor(cutoutColor);
            checkCutoutPaint.setStrokeWidth(3.6f * d);
            canvas.drawPath(cutoutPath, checkCutoutPaint);

            checkPath.reset();
            checkPath.moveTo(startX, startY);
            checkPath.lineTo(midX, midY);
            checkPath.lineTo(endX, endY);
            checkPaint.setColor(accentColor);
            checkPaint.setStrokeWidth(2.1f * d);
            canvas.drawPath(checkPath, checkPaint);
        }
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
