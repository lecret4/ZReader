package io.github.lecret4.zreader.ao3.ui;

import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.widget.TextView;

/**
 * 点状虚线 Span (基于 Paint 与 DashPathEffect 绘制，精准支撑跨行平滑延伸与按压局部高亮)
 */
public class DottedUnderlineSpan extends InteractiveUnderlineSpan {

    public DottedUnderlineSpan(TextView textView, int color, float strokeWidth, float dotSpacing, float underlineOffset) {
        super(textView, color, getOrCreatePaint(color, strokeWidth, dotSpacing), underlineOffset, false, false);
    }

    private static Paint getOrCreatePaint(int color, float strokeWidth, float dotSpacing) {
        String key = "dotted_" + color + "_" + strokeWidth + "_" + dotSpacing;
        synchronized (sPaintCache) {
            Paint p = sPaintCache.get(key);
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(color);
                p.setStrokeWidth(strokeWidth);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setPathEffect(new DashPathEffect(new float[]{0.01f, dotSpacing}, 0));
                sPaintCache.put(key, p);
            }
            return p;
        }
    }
}
