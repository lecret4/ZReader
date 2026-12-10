package io.github.lecret4.zreader.ao3.ui;

import android.graphics.Paint;
import android.widget.TextView;

/**
 * 实线下划线 Span (基于 Paint 绘制，精准支撑跨行平滑延伸与按压局部高亮)
 */
public class SolidUnderlineSpan extends InteractiveUnderlineSpan {

    public SolidUnderlineSpan(TextView textView, int color, float strokeWidth, float underlineOffset) {
        super(textView, color, getOrCreatePaint(color, strokeWidth), underlineOffset, true, false);
    }

    private static Paint getOrCreatePaint(int color, float strokeWidth) {
        String key = "solid_" + color + "_" + strokeWidth;
        synchronized (sPaintCache) {
            Paint p = sPaintCache.get(key);
            if (p == null) {
                p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(color);
                p.setStrokeWidth(strokeWidth);
                p.setStrokeCap(Paint.Cap.ROUND);
                sPaintCache.put(key, p);
            }
            return p;
        }
    }
}
