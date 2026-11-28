package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.FontFamily;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.util.SimpleStyleCodec;

import java.util.Arrays;

/**
 * AO3 节点排版与样式统一调度器 (Ao3TypographyStyler)
 * 集中封装从 SettingManager 读取字体、字号、间距与配色调色板的解析逻辑，
 * 并提供高性能、零冗余的 TextView 样式应用与段落生成方法。
 */
public final class Ao3TypographyStyler {

    @NonNull
    public final Resources res;
    @NonNull
    public final ReaderThemePalette palette;
    @NonNull
    public final Typeface tf;

    public final float baseFontSize;
    public final float letterSpacing;
    public final float lineSpacing;
    public final int paraSpacing;
    public final int hMarginDp;
    public final int padH;
    public final int paraGapPx;
    public final float density;
    public final int paragraphIndent;
    @NonNull
    public final String paragraphIndentPrefix;

    private Ao3TypographyStyler(@NonNull Resources res,
                                @NonNull ReaderThemePalette palette,
                                @NonNull Typeface tf,
                                float baseFontSize,
                                float letterSpacing,
                                float lineSpacing,
                                int paraSpacing,
                                int hMarginDp,
                                int padH,
                                int paraGapPx,
                                float density,
                                int paragraphIndent) {
        this.res = res;
        this.palette = palette;
        this.tf = tf;
        this.baseFontSize = baseFontSize;
        this.letterSpacing = letterSpacing;
        this.lineSpacing = lineSpacing;
        this.paraSpacing = paraSpacing;
        this.hMarginDp = hMarginDp;
        this.padH = padH;
        this.paraGapPx = paraGapPx;
        this.density = density;
        this.paragraphIndent = Math.max(0, paragraphIndent);
        this.paragraphIndentPrefix = createIndentSpaces(this.paragraphIndent);
    }

    @NonNull
    public static Ao3TypographyStyler from(@NonNull View itemView,
                                          @Nullable SettingManager settings,
                                          @Nullable SettingContext settingCtx) {
        return from(itemView.getResources(), settings, settingCtx);
    }

    @NonNull
    public static Ao3TypographyStyler from(@NonNull Resources res,
                                          @Nullable SettingManager settings,
                                          @Nullable SettingContext settingCtx) {
        SettingContext ctx = settingCtx != null ? settingCtx : SettingContext.global();
        ReaderThemePalette palette = ReaderThemePalette.get(settings, ctx);
        FontFamily ff = settings != null ? settings.get(SettingKey.FONT_FAMILY, FontFamily.class, ctx, FontFamily.SYSTEM) : FontFamily.SYSTEM;
        Typeface tf = ff != null ? ff.getTypeface() : Typeface.DEFAULT;

        float baseFontSize = settings != null ? settings.get(SettingKey.FONT_SIZE, Float.class, ctx, 14.0f) : 14.0f;
        float letterSpacing = settings != null ? settings.get(SettingKey.LETTER_SPACING, Float.class, ctx, 0.0f) : 0.0f;
        float lineSpacing = settings != null ? settings.get(SettingKey.LINE_SPACING, Float.class, ctx, 1.45f) : 1.45f;
        int paraSpacing = settings != null ? settings.get(SettingKey.PARAGRAPH_SPACING, Integer.class, ctx, 16) : 16;
        int hMarginDp = settings != null ? settings.get(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.class, ctx, 22) : 22;
        int paragraphIndent = Math.max(0, settings != null ? settings.get(SettingKey.PARAGRAPH_INDENT, Integer.class, ctx, 0) : 0);

        float density = res.getDisplayMetrics().density;
        int padH = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, hMarginDp, res.getDisplayMetrics());

        int paraSpacingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, paraSpacing, res.getDisplayMetrics());
        int fontLineHeight = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, baseFontSize, res.getDisplayMetrics());
        int lineSpacingGapPx = Math.max(0, Math.round(fontLineHeight * (lineSpacing - 1.0f)));
        int paraGapPx = lineSpacingGapPx + Math.round(paraSpacingPx * 2.0f);

        return new Ao3TypographyStyler(res, palette, tf, baseFontSize, letterSpacing, lineSpacing, paraSpacing, hMarginDp, padH, paraGapPx, density, paragraphIndent);
    }

    @NonNull
    public static String createIndentSpaces(int count) {
        if (count <= 0) {
            return "";
        }
        char[] spaces = new char[count];
        Arrays.fill(spaces, ' ');
        return new String(spaces);
    }

    /**
     * 渲染原文段落并按当前设置施加段首缩进空格。
     */
    @NonNull
    public CharSequence renderOriginalText(@Nullable CharSequence raw) {
        if (raw == null || raw.length() == 0) {
            return "";
        }
        return applyParagraphIndent(SimpleStyleCodec.toSpanned(raw.toString()));
    }

    /**
     * 渲染译文段落（按保留样式掩码过滤/还原样式）并按当前设置施加段首缩进空格。
     */
    @NonNull
    public CharSequence renderTranslatedText(@Nullable CharSequence raw, int retainedMask) {
        if (raw == null || raw.length() == 0) {
            return "";
        }
        return applyParagraphIndent(SimpleStyleCodec.resolveSpanned(raw.toString(), retainedMask));
    }

    @NonNull
    public CharSequence applyParagraphIndent(@Nullable CharSequence text) {
        return applyParagraphIndent(text, paragraphIndentPrefix);
    }

    @NonNull
    public static CharSequence applyParagraphIndent(@Nullable CharSequence text, int indentSpaces) {
        return applyParagraphIndent(text, createIndentSpaces(indentSpaces));
    }

    /**
     * 在非空白段落（及内部换行后的非空白行）开头加入缩进空格；
     * 若传入 {@link Spanned}，将保持原有样式区间不覆盖新增缩进空格。
     */
    @NonNull
    public static CharSequence applyParagraphIndent(@Nullable CharSequence text, @NonNull String indentPrefix) {
        if (text == null || text.length() == 0) {
            return "";
        }
        if (indentPrefix.isEmpty() || isBlankRange(text, 0, text.length())) {
            return text;
        }
        String str = text.toString();
        boolean hasNewline = str.indexOf('\n') >= 0;
        if (!(text instanceof Spanned)) {
            return hasNewline ? indentPlainLines(str, indentPrefix) : (indentPrefix + str);
        }

        Spanned spanned = (Spanned) text;
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        if (!hasNewline) {
            ssb.append(indentPrefix);
            ssb.append(spanned);
            return ssb;
        }
        int len = str.length();
        int lineStart = 0;
        while (lineStart <= len) {
            int nl = str.indexOf('\n', lineStart);
            int lineEnd = (nl >= 0) ? nl : len;
            if (lineEnd > lineStart) {
                if (!isBlankRange(str, lineStart, lineEnd)) {
                    ssb.append(indentPrefix);
                }
                ssb.append(spanned, lineStart, lineEnd);
            }
            if (nl < 0) {
                break;
            }
            ssb.append('\n');
            lineStart = nl + 1;
        }
        return ssb;
    }

    @NonNull
    private static String indentPlainLines(@NonNull String str, @NonNull String indentPrefix) {
        int len = str.length();
        StringBuilder sb = new StringBuilder(len + indentPrefix.length() * 2);
        int lineStart = 0;
        while (lineStart <= len) {
            int nl = str.indexOf('\n', lineStart);
            int lineEnd = (nl >= 0) ? nl : len;
            if (lineEnd > lineStart) {
                if (!isBlankRange(str, lineStart, lineEnd)) {
                    sb.append(indentPrefix);
                }
                sb.append(str, lineStart, lineEnd);
            }
            if (nl < 0) {
                break;
            }
            sb.append('\n');
            lineStart = nl + 1;
        }
        return sb.toString();
    }

    private static boolean isBlankRange(@NonNull CharSequence cs, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = cs.charAt(i);
            if (c > ' ' && c != '\u3000' && c != '\u00A0' && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    public int dpToPx(float dp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, res.getDisplayMetrics());
    }

    public int spToPx(float sp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, res.getDisplayMetrics());
    }

    public int calculateParagraphGapPx(@Nullable Paint.FontMetricsInt fm) {
        int fontLineHeight = (fm != null) ? Math.max(1, fm.bottom - fm.top) : spToPx(baseFontSize);
        int lineSpacingGapPx = Math.max(0, Math.round(fontLineHeight * (lineSpacing - 1.0f)));
        int paraSpacingPx = dpToPx(paraSpacing);
        return lineSpacingGapPx + Math.round(paraSpacingPx * 2.0f);
    }

    public void setPaddingDp(@NonNull View view, int topDp, int bottomDp) {
        view.setPadding(padH, dpToPx(topDp), padH, dpToPx(bottomDp));
    }

    public void setPaddingPx(@NonNull View view, int topPx, int bottomPx) {
        view.setPadding(padH, topPx, padH, bottomPx);
    }

    /**
     * 应用正文叙事段落字体样式
     */
    public void applyBodyTypography(@Nullable TextView tv) {
        if (tv == null) return;
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize);
        tv.setLineSpacing(0f, lineSpacing);
        tv.setLetterSpacing(letterSpacing);
        tv.setTextColor(palette.textBody);
        Ao3ViewHolder.applyCleanTypography(tv);
    }

    /**
     * 应用标题排版样式
     */
    public void applyHeadingTypography(@Nullable TextView tv, float scale, int textColor, int style) {
        if (tv == null) return;
        tv.setTypeface(tf, style);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize * scale);
        tv.setLetterSpacing(letterSpacing);
        tv.setTextColor(textColor);
    }

    public void applyHeadingTypography(@Nullable TextView tv, float scale) {
        applyHeadingTypography(tv, scale, palette.textHeavy, Typeface.BOLD);
    }

    /**
     * 应用副标题 / 署名等文本排版样式
     */
    public void applySubTypography(@Nullable TextView tv, float scale, int textColor, int style) {
        if (tv == null) return;
        tv.setTypeface(tf, style);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize * scale);
        tv.setLetterSpacing(letterSpacing);
        tv.setTextColor(textColor);
    }

    /**
     * 应用引用块标题样式（如 Summary, Notes, End Notes）
     */
    public void applyQuoteTitleTypography(@Nullable TextView tv, int textColor, @Nullable CharSequence title, @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        if (tv == null) return;
        tv.setText(title);
        tv.setTextColor(textColor);
        tv.setTypeface(tf, Typeface.BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(13.0f, baseFontSize * 0.85f));
        tv.setLetterSpacing(letterSpacing);
        tv.setTextIsSelectable(true);
        Ao3ViewHolder.setupTapAndSelection(tv, listener);
    }

    /**
     * 创建引用块内部段落 TextView（自动按原文/译文分配字号与配色）
     */
    @NonNull
    public TextView createQuoteParagraphTextView(@NonNull Context context,
                                                @Nullable CharSequence text,
                                                boolean isTranslation,
                                                @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        float fontSizeSp = isTranslation ? baseFontSize * 0.92f : baseFontSize * 0.95f;
        int textColor = palette.textBody;
        return createParagraphTextView(context, fontSizeSp, textColor, lineSpacing, text, listener);
    }

    /**
     * 通用段落 TextView 快速创建
     */
    @NonNull
    public TextView createParagraphTextView(@NonNull Context context,
                                           float fontSizeSp,
                                           int textColor,
                                           float lineSpacing,
                                           @Nullable CharSequence text,
                                           @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        TextView tv = new TextView(context);
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp);
        tv.setLineSpacing(0f, lineSpacing);
        tv.setLetterSpacing(letterSpacing);
        tv.setTextColor(textColor);
        tv.setTextIsSelectable(true);
        tv.setText(text);
        Ao3ViewHolder.applyCleanTypography(tv);
        Ao3ViewHolder.setupTapAndSelection(tv, listener);
        return tv;
    }
}
