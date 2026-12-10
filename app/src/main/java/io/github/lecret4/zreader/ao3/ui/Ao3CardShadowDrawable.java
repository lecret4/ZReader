package io.github.lecret4.zreader.ao3.ui;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AO3 官方 1:1 立体悬浮卡片专属背景 Drawable
 * 采用九宫格模板高精光影合成技术：
 * 1. 彻底解决 Android 硬件加速下 Paint.setShadowLayer 无法模糊矩形的问题；
 * 2. 彻底规避 View.LAYER_TYPE_SOFTWARE 导致的超长卡片超过绘制缓存上限 (13MB) 被系统强制丢弃/变空白的致命缺陷；
 * 3. 引入静态主题模板单例缓存机制 (ShadowTemplate Cache)，全生命周期内同一主题下高斯模糊仅计算一次，
 *    避免滑动 RecyclerView 时每帧反复创建 Bitmap 与执行 CPU 软件模糊导致渲染缓冲队列阻塞 (BLASTBufferQueue)；
 * 4. 严密限制左侧与顶部裁剪，保证卡片左侧与顶部干净贴合，右侧与底部延展出细腻自然的悬浮投影。
 */
public class Ao3CardShadowDrawable extends Drawable {

    public static class ShadowTemplate {
        final Bitmap bmp;
        final int bmpW;
        final int bmpH;
        final int cL;
        final int cR;
        final int cT;
        final int cB;
        final int centerW;
        final int centerH;

        public ShadowTemplate(Bitmap bmp, int bmpW, int bmpH, int cL, int cR, int cT, int cB, int centerW, int centerH) {
            this.bmp = bmp;
            this.bmpW = bmpW;
            this.bmpH = bmpH;
            this.cL = cL;
            this.cR = cR;
            this.cT = cT;
            this.cB = cB;
            this.centerW = centerW;
            this.centerH = centerH;
        }
    }

    private static final int MAX_TEMPLATE_CACHE_SIZE = 24;
    private static final Map<String, ShadowTemplate> sTemplateCache = new LinkedHashMap<String, ShadowTemplate>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ShadowTemplate> eldest) {
            return size() > MAX_TEMPLATE_CACHE_SIZE;
        }
    };

    private final ShadowTemplate template;
    private final Rect srcRect = new Rect();
    private final Rect dstRect = new Rect();
    private final Paint bmpPaint = new Paint(0);

    public Ao3CardShadowDrawable(int contentBg, int dividerColor, int paperBase, boolean isDark,
                                 float strokeWidth,
                                 float shadowPadLeft, float shadowPadTop,
                                 float shadowPadRight, float shadowPadBottom, float density) {
        this(contentBg, getCardStrokeColor(paperBase, isDark), paperBase, isDark,
                strokeWidth, shadowPadLeft, shadowPadTop, shadowPadRight, shadowPadBottom, density, true);
    }

    private Ao3CardShadowDrawable(int contentBg, int strokeColor, int paperBase, boolean isDark,
                                  float strokeWidth,
                                  float shadowPadLeft, float shadowPadTop,
                                  float shadowPadRight, float shadowPadBottom, float density,
                                  boolean explicitStroke) {
        this.template = getOrCreateTemplate(contentBg, strokeColor, paperBase, isDark,
                strokeWidth, shadowPadLeft, shadowPadTop, shadowPadRight, shadowPadBottom, density);
    }

    @NonNull
    public static Ao3CardShadowDrawable createWithStrokeColor(int contentBg, int strokeColor,
                                                              int paperBase, boolean isDark,
                                                              float strokeWidth,
                                                              float shadowPadLeft, float shadowPadTop,
                                                              float shadowPadRight, float shadowPadBottom,
                                                              float density) {
        return new Ao3CardShadowDrawable(contentBg, strokeColor, paperBase, isDark,
                strokeWidth, shadowPadLeft, shadowPadTop, shadowPadRight, shadowPadBottom, density, true);
    }

    private static ShadowTemplate getOrCreateTemplate(int contentBg, int strokeColor, int paperBase, boolean isDark,
                                                      float strokeWidth,
                                                      float shadowPadLeft, float shadowPadTop,
                                                      float shadowPadRight, float shadowPadBottom, float density) {
        int padL = Math.max(0, Math.round(shadowPadLeft));
        int padT = Math.max(0, Math.round(shadowPadTop));
        int padR = Math.max(0, Math.round(shadowPadRight));
        int padB = Math.max(0, Math.round(shadowPadBottom));
        int strokeW = strokeWidth > 0f ? Math.max(1, Math.round(strokeWidth)) : 0;
        String key = contentBg + "_" + strokeColor + "_" + paperBase + "_" + isDark
                + "_" + strokeW + "_" + padL + "_" + padT + "_" + padR + "_" + padB + "_" + density;
        synchronized (sTemplateCache) {
            ShadowTemplate cached = sTemplateCache.get(key);
            if (cached != null && cached.bmp != null && !cached.bmp.isRecycled()) {
                return cached;
            }
            ShadowTemplate created = createTemplate(contentBg, strokeColor, paperBase, isDark,
                    strokeW, padL, padT, padR, padB, density);
            sTemplateCache.put(key, created);
            return created;
        }
    }

    public static int getCardStrokeColor(int paperBase, boolean isDark) {
        if (isDark) {
            return Color.argb(0x38, 0xDF, 0xE4, 0xEA);
        }
        // 保持羊皮纸主题原有的暖色描边效果不变
        if ((paperBase & 0x00FFFFFF) == 0xF4ECD8) {
            int strokeR = Math.max(0, (int) (Color.red(paperBase) * 0.85f));
            int strokeG = Math.max(0, (int) (Color.green(paperBase) * 0.79f));
            int strokeB = Math.max(0, (int) (Color.blue(paperBase) * 0.70f));
            return Color.rgb(strokeR, strokeG, strokeB);
        }
        // 其它浅色主题等比例加深底色，保留原主题色相且与卡片底色/背景保持清晰对比
        int strokeR = Math.max(0, (int) (Color.red(paperBase) * 0.78f));
        int strokeG = Math.max(0, (int) (Color.green(paperBase) * 0.78f));
        int strokeB = Math.max(0, (int) (Color.blue(paperBase) * 0.78f));
        return Color.rgb(strokeR, strokeG, strokeB);
    }

    private static ShadowTemplate createTemplate(int contentBg, int strokeColor, int paperBase, boolean isDark,
                                                 int strokeW,
                                                 int padL, int padT,
                                                 int padR, int padB, float density) {
        float ambientBlur = 2.4f * density;
        float directionalBlur = 3.6f * density;
        float dx = 2.0f * density;
        float dy = 2.6f * density;

        int cL = (int) Math.ceil(padL + Math.max(strokeW, 16f * density));
        int cR = (int) Math.ceil(padR + Math.max(strokeW, 16f * density));
        int cT = (int) Math.ceil(padT + Math.max(strokeW, 16f * density));
        int cB = (int) Math.ceil(padB + Math.max(strokeW, 16f * density));
        int centerW = (int) Math.ceil(4f * density);
        int centerH = (int) Math.ceil(4f * density);
        int bmpW = cL + centerW + cR;
        int bmpH = cT + centerH + cB;

        Bitmap templateBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(templateBmp);

        int baseR, baseG, baseB;
        int ambientAlpha, directionalAlpha;
        if (isDark) {
            baseR = 0; baseG = 0; baseB = 0;
            ambientAlpha = 0x24;
            directionalAlpha = 0x90;
        } else {
            baseR = Math.max(0, (int) (Color.red(paperBase) * 0.35f));
            baseG = Math.max(0, (int) (Color.green(paperBase) * 0.28f));
            baseB = Math.max(0, (int) (Color.blue(paperBase) * 0.20f));
            ambientAlpha = 0x24; // ~14% 极淡漫反射微光
            directionalAlpha = 0x58; // ~35% 主定向落影
        }
        int ambientShadowColor = Color.argb(ambientAlpha, baseR, baseG, baseB);
        int directionalShadowColor = Color.argb(directionalAlpha, baseR, baseG, baseB);

        int cardLeft = padL;
        int cardTop = padT;
        int cardRight = bmpW - padR;
        int cardBottom = bmpH - padB;
        RectF templateCardRect = new RectF(cardLeft, cardTop, cardRight, cardBottom);

        // 1. 绘制第一层：全向微弱漫反射阴影 (提供左侧和上侧微量柔影)
        Paint ambPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ambPaint.setColor(ambientShadowColor);
        ambPaint.setStyle(Paint.Style.FILL);
        ambPaint.setMaskFilter(new BlurMaskFilter(ambientBlur, BlurMaskFilter.Blur.NORMAL));
        c.drawRect(templateCardRect, ambPaint);

        // 2. 绘制第二层：右下主定向下落阴影 (提供右侧和下侧丰富立体悬浮落影)
        Paint dirPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dirPaint.setColor(directionalShadowColor);
        dirPaint.setStyle(Paint.Style.FILL);
        dirPaint.setMaskFilter(new BlurMaskFilter(directionalBlur, BlurMaskFilter.Blur.NORMAL));
        RectF dirShadowRect = new RectF(
                templateCardRect.left + dx,
                templateCardRect.top + dy,
                templateCardRect.right + dx,
                templateCardRect.bottom + dy
        );
        c.drawRect(dirShadowRect, dirPaint);

        // 2.5 整数像素对齐清除卡片主体内部阴影，彻底消除亚像素阴影渗入与留缝溢色
        Rect cardRectInt = new Rect(cardLeft, cardTop, cardRight, cardBottom);
        Paint clearPaint = new Paint();
        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        clearPaint.setStyle(Paint.Style.FILL);
        c.drawRect(cardRectInt, clearPaint);

        // 3. 绘制卡片底色主体 (仅填充边框内侧，避免与半透明描边叠加产生接缝色差)
        if (Color.alpha(contentBg) > 0) {
            Rect innerRectInt = new Rect(
                    cardLeft + strokeW,
                    cardTop + strokeW,
                    cardRight - strokeW,
                    cardBottom - strokeW
            );
            if (innerRectInt.right > innerRectInt.left && innerRectInt.bottom > innerRectInt.top) {
                Paint bgPaint = new Paint();
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setColor(contentBg);
                c.drawRect(innerRectInt, bgPaint);
            }
        }

        // 4. 分四条整数像素矩形绘制直角描边 (角落互不重叠，消除半透明边框角部叠加与亚像素渗色)
        if (strokeW > 0 && Color.alpha(strokeColor) > 0) {
            Paint strokePaint = new Paint();
            strokePaint.setStyle(Paint.Style.FILL);
            strokePaint.setColor(strokeColor);
            // 上边与下边覆盖全宽
            c.drawRect(cardLeft, cardTop, cardRight, cardTop + strokeW, strokePaint);
            c.drawRect(cardLeft, cardBottom - strokeW, cardRight, cardBottom, strokePaint);
            // 左边与右边仅覆盖上下边之间的区间
            int sideTop = cardTop + strokeW;
            int sideBottom = cardBottom - strokeW;
            if (sideBottom > sideTop) {
                c.drawRect(cardLeft, sideTop, cardLeft + strokeW, sideBottom, strokePaint);
                c.drawRect(cardRight - strokeW, sideTop, cardRight, sideBottom, strokePaint);
            }
        }

        return new ShadowTemplate(templateBmp, bmpW, bmpH, cL, cR, cT, cB, centerW, centerH);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (template == null || template.bmp == null || template.bmp.isRecycled()) return;
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;

        int dstL = bounds.left + template.cL;
        int dstR = bounds.right - template.cR;
        int dstT = bounds.top + template.cT;
        int dstB = bounds.bottom - template.cB;

        if (dstR <= dstL || dstB <= dstT) {
            dstRect.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
            canvas.drawBitmap(template.bmp, null, dstRect, bmpPaint);
            return;
        }

        int srcX0 = 0;
        int srcX1 = template.cL;
        int srcX2 = template.cL + template.centerW;
        int srcX3 = template.bmpW;

        int srcY0 = 0;
        int srcY1 = template.cT;
        int srcY2 = template.cT + template.centerH;
        int srcY3 = template.bmpH;

        int dstX0 = bounds.left;
        int dstX1 = dstL;
        int dstX2 = dstR;
        int dstX3 = bounds.right;

        int dstY0 = bounds.top;
        int dstY1 = dstT;
        int dstY2 = dstB;
        int dstY3 = bounds.bottom;

        // 1. Top-Left
        drawSlice(canvas, srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1);
        // 2. Top
        drawSlice(canvas, srcX1, srcY0, srcX2, srcY1, dstX1, dstY0, dstX2, dstY1);
        // 3. Top-Right
        drawSlice(canvas, srcX2, srcY0, srcX3, srcY1, dstX2, dstY0, dstX3, dstY1);

        // 4. Left
        drawSlice(canvas, srcX0, srcY1, srcX1, srcY2, dstX0, dstY1, dstX1, dstY2);
        // 5. Center
        drawSlice(canvas, srcX1, srcY1, srcX2, srcY2, dstX1, dstY1, dstX2, dstY2);
        // 6. Right
        drawSlice(canvas, srcX2, srcY1, srcX3, srcY2, dstX2, dstY1, dstX3, dstY2);

        // 7. Bottom-Left
        drawSlice(canvas, srcX0, srcY2, srcX1, srcY3, dstX0, dstY2, dstX1, dstY3);
        // 8. Bottom
        drawSlice(canvas, srcX1, srcY2, srcX2, srcY3, dstX1, dstY2, dstX2, dstY3);
        // 9. Bottom-Right
        drawSlice(canvas, srcX2, srcY2, srcX3, srcY3, dstX2, dstY2, dstX3, dstY3);
    }

    private void drawSlice(Canvas canvas, int sl, int st, int sr, int sb,
                           int dl, int dt, int dr, int db) {
        if (sr <= sl || sb <= st || dr <= dl || db <= dt) return;
        srcRect.set(sl, st, sr, sb);
        dstRect.set(dl, dt, dr, db);
        canvas.drawBitmap(template.bmp, srcRect, dstRect, bmpPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        bmpPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        bmpPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
