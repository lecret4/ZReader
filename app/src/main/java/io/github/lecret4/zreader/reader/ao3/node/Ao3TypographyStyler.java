package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.font.FontOption;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Arrays;
import java.util.Locale;

/**
 * AO3 节点排版与样式统一调度器 (Ao3TypographyStyler)
 * 集中封装从 SettingManager 读取字体、字号、间距、配色调色板以及 AO3 阅读各分区显示策略的解析逻辑，
 * 并在一次构建后供同修订版本下的所有节点复用，消除列表滑动过程中的重复配置读取与对象分配。
 */
public final class Ao3TypographyStyler {

    @NonNull
    public final Resources res;
    @NonNull
    public final ReaderThemePalette palette;
    @NonNull
    public final Typeface tf;
    public final float fontWeight;
    public final boolean weightAppliedNatively;

    public final long revision;
    public final float scaledDensity;
    public final boolean hasSettings;

    public final float baseFontSize;
    public final float letterSpacing;
    public final float lineSpacing;
    public final int paraSpacing;
    public final float origTransSpacing;
    public final int hMarginDp;
    public final int padH;
    public final int paraGapPx;
    public final int origTransGapPx;
    public final float density;
    public final int paragraphIndent;
    @NonNull
    public final String paragraphIndentPrefix;

    // AO3 样式保留与阅读器翻译预解析配置
    public final int retainedStyleMask;
    public final boolean titleEnabled;
    public final boolean summaryEnabled;
    public final boolean chapterEnabled;
    public final boolean bodyEnabled;
    public final boolean commentsEnabled;
    public final boolean notesEnabled;
    public final boolean freeformTagsEnabled;
    public final boolean characterTagsEnabled;
    public final boolean relationshipTagsEnabled;
    public final boolean fandomEnabled;
    public final boolean ratingEnabled;
    public final boolean warningsEnabled;
    public final boolean categoryEnabled;
    public final boolean sourceDeclarationEnabled;

    public final boolean titleBilingual;
    public final boolean summaryBilingual;
    public final boolean summaryByParagraph;
    public final boolean chapterBilingual;
    public final boolean bodyBilingual;
    public final boolean commentsBilingual;
    public final boolean notesBilingual;
    public final boolean notesHideHeader;
    public final boolean notesFilterMeaningless;
    public final boolean freeformTagsBilingual;
    public final boolean characterTagsBilingual;
    public final boolean relationshipTagsBilingual;
    public final boolean fandomBilingual;
    public final boolean ratingBilingual;
    public final boolean warningsBilingual;
    public final boolean categoryBilingual;
    public final boolean sourceCopyLink;
    public final int commentPreviewMaxChars;

    private Ao3TypographyStyler(@NonNull Resources res,
                                @NonNull ReaderThemePalette palette,
                                @NonNull Typeface tf,
                                float fontWeight,
                                boolean weightAppliedNatively,
                                long revision,
                                float scaledDensity,
                                boolean hasSettings,
                                float baseFontSize,
                                float letterSpacing,
                                float lineSpacing,
                                int paraSpacing,
                                float origTransSpacing,
                                int hMarginDp,
                                int padH,
                                int paraGapPx,
                                int origTransGapPx,
                                float density,
                                int paragraphIndent,
                                int retainedStyleMask,
                                boolean titleEnabled,
                                boolean summaryEnabled,
                                boolean chapterEnabled,
                                boolean bodyEnabled,
                                boolean commentsEnabled,
                                boolean notesEnabled,
                                boolean freeformTagsEnabled,
                                boolean characterTagsEnabled,
                                boolean relationshipTagsEnabled,
                                boolean fandomEnabled,
                                boolean ratingEnabled,
                                boolean warningsEnabled,
                                boolean categoryEnabled,
                                boolean sourceDeclarationEnabled,
                                boolean titleBilingual,
                                boolean summaryBilingual,
                                boolean summaryByParagraph,
                                boolean chapterBilingual,
                                boolean bodyBilingual,
                                boolean commentsBilingual,
                                boolean notesBilingual,
                                boolean notesHideHeader,
                                boolean notesFilterMeaningless,
                                boolean freeformTagsBilingual,
                                boolean characterTagsBilingual,
                                boolean relationshipTagsBilingual,
                                boolean fandomBilingual,
                                boolean ratingBilingual,
                                boolean warningsBilingual,
                                boolean categoryBilingual,
                                boolean sourceCopyLink,
                                int commentPreviewMaxChars) {
        this.res = res;
        this.palette = palette;
        this.tf = tf;
        this.fontWeight = fontWeight;
        this.weightAppliedNatively = weightAppliedNatively;
        this.revision = revision;
        this.scaledDensity = scaledDensity;
        this.hasSettings = hasSettings;
        this.baseFontSize = baseFontSize;
        this.letterSpacing = letterSpacing;
        this.lineSpacing = lineSpacing;
        this.paraSpacing = paraSpacing;
        this.origTransSpacing = origTransSpacing;
        this.hMarginDp = hMarginDp;
        this.padH = padH;
        this.paraGapPx = paraGapPx;
        this.origTransGapPx = origTransGapPx;
        this.density = density;
        this.paragraphIndent = Math.max(0, paragraphIndent);
        this.paragraphIndentPrefix = createIndentSpaces(this.paragraphIndent);
        this.retainedStyleMask = retainedStyleMask;
        this.titleEnabled = titleEnabled;
        this.summaryEnabled = summaryEnabled;
        this.chapterEnabled = chapterEnabled;
        this.bodyEnabled = bodyEnabled;
        this.commentsEnabled = commentsEnabled;
        this.notesEnabled = notesEnabled;
        this.freeformTagsEnabled = freeformTagsEnabled;
        this.characterTagsEnabled = characterTagsEnabled;
        this.relationshipTagsEnabled = relationshipTagsEnabled;
        this.fandomEnabled = fandomEnabled;
        this.ratingEnabled = ratingEnabled;
        this.warningsEnabled = warningsEnabled;
        this.categoryEnabled = categoryEnabled;
        this.sourceDeclarationEnabled = sourceDeclarationEnabled;
        this.titleBilingual = titleBilingual;
        this.summaryBilingual = summaryBilingual;
        this.summaryByParagraph = summaryByParagraph;
        this.chapterBilingual = chapterBilingual;
        this.bodyBilingual = bodyBilingual;
        this.commentsBilingual = commentsBilingual;
        this.notesBilingual = notesBilingual;
        this.notesHideHeader = notesHideHeader;
        this.notesFilterMeaningless = notesFilterMeaningless;
        this.freeformTagsBilingual = freeformTagsBilingual;
        this.characterTagsBilingual = characterTagsBilingual;
        this.relationshipTagsBilingual = relationshipTagsBilingual;
        this.fandomBilingual = fandomBilingual;
        this.ratingBilingual = ratingBilingual;
        this.warningsBilingual = warningsBilingual;
        this.categoryBilingual = categoryBilingual;
        this.sourceCopyLink = sourceCopyLink;
        this.commentPreviewMaxChars = commentPreviewMaxChars;
    }

    @NonNull
    public static Ao3TypographyStyler from(@NonNull View itemView,
                                          @Nullable SettingManager settings,
                                          @Nullable SettingContext settingCtx) {
        return from(itemView.getContext(), itemView.getResources(), settings, settingCtx);
    }

    @NonNull
    public static Ao3TypographyStyler from(@NonNull Resources res,
                                          @Nullable SettingManager settings,
                                          @Nullable SettingContext settingCtx) {
        return from(null, res, settings, settingCtx);
    }

    @NonNull
    public static Ao3TypographyStyler from(@Nullable Context context,
                                          @NonNull Resources res,
                                          @Nullable SettingManager settings,
                                          @Nullable SettingContext settingCtx) {
        SettingContext ctx = settingCtx != null ? settingCtx : SettingContext.global();
        boolean hasSettings = settings != null;
        long revision = hasSettings ? settings.getRevision(ctx) : -1L;
        ReaderThemePalette palette = ReaderThemePalette.get(settings, ctx);
        String fontId = hasSettings ? settings.get(SettingKey.FONT_FAMILY, String.class, ctx, FontOption.ID_SYSTEM) : FontOption.ID_SYSTEM;
        float fontWeight = hasSettings
                ? CustomFontManager.clampFontWeight(settings.get(SettingKey.FONT_WEIGHT, Float.class, ctx, CustomFontManager.FONT_WEIGHT_DEFAULT))
                : CustomFontManager.FONT_WEIGHT_DEFAULT;
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, fontId, fontWeight);
        Typeface tf = resolvedFont.typeface;
        boolean weightAppliedNatively = resolvedFont.weightAppliedNatively;

        float baseFontSize = hasSettings ? settings.get(SettingKey.FONT_SIZE, Float.class, ctx, 14.0f) : 14.0f;
        float letterSpacing = hasSettings ? settings.get(SettingKey.LETTER_SPACING, Float.class, ctx, 0.03f) : 0.03f;
        float lineSpacing = hasSettings ? settings.get(SettingKey.LINE_SPACING, Float.class, ctx, 1.6f) : 1.6f;
        int paraSpacing = hasSettings ? settings.get(SettingKey.PARAGRAPH_SPACING, Integer.class, ctx, 16) : 16;
        float origTransSpacing = Math.max(0.0f, hasSettings ? settings.get(SettingKey.ORIG_TRANS_SPACING, Float.class, ctx, 16.0f) : 16.0f);
        int hMarginDp = hasSettings ? settings.get(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.class, ctx, 22) : 22;
        int paragraphIndent = Math.max(0, hasSettings ? settings.get(SettingKey.PARAGRAPH_INDENT, Integer.class, ctx, 0) : 0);

        float density = res.getDisplayMetrics().density;
        float scaledDensity = res.getDisplayMetrics().scaledDensity;
        int padH = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, hMarginDp, res.getDisplayMetrics());

        int paraSpacingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, paraSpacing, res.getDisplayMetrics());
        int origTransGapPx = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, origTransSpacing, res.getDisplayMetrics()));
        int fontLineHeight = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, baseFontSize, res.getDisplayMetrics());
        int lineSpacingGapPx = Math.max(0, Math.round(fontLineHeight * (lineSpacing - 1.0f)));
        int paraGapPx = lineSpacingGapPx + Math.round(paraSpacingPx * 2.0f);

        int retainedStyleMask = SimpleStyleCodec.resolveReaderRetainedMask(settings, ctx);

        boolean titleEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "title");
        boolean summaryEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "summary");
        boolean chapterEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "chapter_name");
        boolean bodyEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "body");
        boolean commentsEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "comments");
        boolean notesEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "author_notes");
        boolean freeformTagsEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "freeform_tags");
        boolean characterTagsEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "character_tags");
        boolean relationshipTagsEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "relationship_tags");
        boolean fandomEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "fandom");
        boolean ratingEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "rating");
        boolean warningsEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "warnings");
        boolean categoryEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "category");
        boolean sourceDeclarationEnabled = !hasSettings || TranslationUtils.isPartEnabled(settings, ctx, "source_declaration");

        boolean titleBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_TITLE_PRESENTATION, Boolean.class, ctx, true));
        boolean summaryBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_SUMMARY_PRESENTATION, Boolean.class, ctx, true));
        boolean summaryByParagraph = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_SUMMARY_BY_PARAGRAPH, Boolean.class, ctx, true));
        boolean chapterBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_CHAPTER_PRESENTATION, Boolean.class, ctx, true));
        boolean bodyBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_BODY_PRESENTATION, Boolean.class, ctx, true));
        boolean commentsBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_COMMENTS_PRESENTATION, Boolean.class, ctx, true));
        boolean notesBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_NOTES_PRESENTATION, Boolean.class, ctx, false));
        boolean notesHideHeader = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_NOTES_HIDE_HEADER, Boolean.class, ctx, false));
        boolean notesFilterMeaningless = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_NOTES_FILTER_MEANINGLESS, Boolean.class, ctx, false));
        boolean freeformTagsBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_FREEFORM_TAGS_PRESENTATION, Boolean.class, ctx, false));
        boolean characterTagsBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_CHARACTER_TAGS_PRESENTATION, Boolean.class, ctx, false));
        boolean relationshipTagsBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_RELATIONSHIP_TAGS_PRESENTATION, Boolean.class, ctx, false));
        boolean fandomBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_FANDOM_PRESENTATION, Boolean.class, ctx, false));
        boolean ratingBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_RATING_PRESENTATION, Boolean.class, ctx, false));
        boolean warningsBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_WARNINGS_PRESENTATION, Boolean.class, ctx, false));
        boolean categoryBilingual = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_CATEGORY_PRESENTATION, Boolean.class, ctx, false));
        boolean sourceCopyLink = hasSettings && Boolean.TRUE.equals(settings.get(SettingKey.AO3_SOURCE_COPY_LINK, Boolean.class, ctx, false));
        int commentPreviewMaxChars = hasSettings ? settings.get(SettingKey.COMMENT_PREVIEW_MAX_CHARS, Integer.class, ctx, 600) : 600;

        return new Ao3TypographyStyler(
                res, palette, tf, fontWeight, weightAppliedNatively, revision, scaledDensity, hasSettings,
                baseFontSize, letterSpacing, lineSpacing, paraSpacing, origTransSpacing, hMarginDp, padH, paraGapPx, origTransGapPx, density, paragraphIndent,
                retainedStyleMask,
                titleEnabled, summaryEnabled, chapterEnabled, bodyEnabled, commentsEnabled, notesEnabled,
                freeformTagsEnabled, characterTagsEnabled, relationshipTagsEnabled, fandomEnabled,
                ratingEnabled, warningsEnabled, categoryEnabled, sourceDeclarationEnabled,
                titleBilingual, summaryBilingual, summaryByParagraph, chapterBilingual, bodyBilingual,
                commentsBilingual, notesBilingual, notesHideHeader, notesFilterMeaningless,
                freeformTagsBilingual, characterTagsBilingual, relationshipTagsBilingual, fandomBilingual,
                ratingBilingual, warningsBilingual, categoryBilingual, sourceCopyLink, commentPreviewMaxChars
        );
    }

    public boolean matches(@NonNull Resources res, @Nullable SettingManager settings) {
        if (this.hasSettings != (settings != null)) return false;
        android.util.DisplayMetrics dm = res.getDisplayMetrics();
        if (this.density != dm.density || this.scaledDensity != dm.scaledDensity) return false;
        return this.res == res;
    }

    public boolean isPartEnabled(@Nullable String partId) {
        if (partId == null) return true;
        switch (partId) {
            case "title":
                return titleEnabled;
            case "summary":
                return summaryEnabled;
            case "chapter_name":
                return chapterEnabled;
            case "body":
                return bodyEnabled;
            case "comments":
                return commentsEnabled;
            case "author_notes":
                return notesEnabled;
            case "freeform_tags":
                return freeformTagsEnabled;
            case "character_tags":
                return characterTagsEnabled;
            case "relationship_tags":
                return relationshipTagsEnabled;
            case "fandom":
                return fandomEnabled;
            case "rating":
                return ratingEnabled;
            case "warnings":
                return warningsEnabled;
            case "category":
                return categoryEnabled;
            case "source_declaration":
                return sourceDeclarationEnabled;
            default:
                return true;
        }
    }

    public boolean isTagRowEnabled(@Nullable String rowKey) {
        String partId = Ao3TagsNode.mapRowKeyToSettingPartId(rowKey);
        return partId == null || isPartEnabled(partId);
    }

    public boolean isTagRowBilingual(@Nullable String rowKey) {
        if (!hasSettings || rowKey == null) return false;
        String k = rowKey.trim().toLowerCase(Locale.ROOT);
        if (k.startsWith("rating")) return ratingBilingual;
        if (k.startsWith("archive warning")) return warningsBilingual;
        if (k.startsWith("category") || k.startsWith("categories")) return categoryBilingual;
        if (k.startsWith("fandom")) return fandomBilingual;
        if (k.startsWith("relationship")) return relationshipTagsBilingual;
        if (k.startsWith("character")) return characterTagsBilingual;
        if (k.startsWith("additional tag") || k.startsWith("freeform")) return freeformTagsBilingual;
        return false;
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
     * 统一应用当前字体与文字粗细到 TextView（需在 setTextSize 之后调用）
     */
    public void applyTypeface(@Nullable TextView tv) {
        applyTypeface(tv, Typeface.NORMAL);
    }

    public void applyTypeface(@Nullable TextView tv, int style) {
        CustomFontManager.applyFont(tv, tf, style, fontWeight, weightAppliedNatively);
    }

    /**
     * 应用正文叙事段落字体样式
     */
    public void applyBodyTypography(@Nullable TextView tv) {
        if (tv == null) return;
        tv.setIncludeFontPadding(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize);
        applyTypeface(tv);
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
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize * scale);
        applyTypeface(tv, style);
        tv.setLetterSpacing(letterSpacing);
        tv.setTextColor(textColor);
    }

    public void applyHeadingTypography(@Nullable TextView tv, float scale) {
        applyHeadingTypography(tv, scale, palette.textHeavy, Typeface.BOLD);
    }

    /**
     * 绑定双语标题的译文视图，使其与原文之间严格仅受 origTransGapPx 控制
     */
    public void bindBilingualTitleTarget(@Nullable TextView tvTarget,
                                         @Nullable CharSequence transText,
                                         float scale,
                                         @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        if (tvTarget == null) return;
        if (transText == null || transText.length() == 0) {
            tvTarget.setVisibility(View.GONE);
            return;
        }
        tvTarget.setVisibility(View.VISIBLE);
        tvTarget.setIncludeFontPadding(false);
        tvTarget.setTextIsSelectable(true);
        tvTarget.scrollTo(0, 0);
        Ao3ViewHolder.applyCleanTypography(tvTarget);
        tvTarget.setText(transText);
        Ao3ViewHolder.setupTapAndSelection(tvTarget, listener);
        applyHeadingTypography(tvTarget, scale);
        ViewGroup.LayoutParams tLp = tvTarget.getLayoutParams();
        if (tLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams tmlp = (ViewGroup.MarginLayoutParams) tLp;
            if (tmlp.topMargin != origTransGapPx) {
                tmlp.topMargin = origTransGapPx;
                tvTarget.setLayoutParams(tmlp);
            }
        }
    }

    /**
     * 应用副标题 / 署名等文本排版样式
     */
    public void applySubTypography(@Nullable TextView tv, float scale, int textColor, int style) {
        if (tv == null) return;
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSize * scale);
        applyTypeface(tv, style);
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
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(13.0f, baseFontSize * 0.85f));
        applyTypeface(tv, Typeface.BOLD);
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
        tv.setIncludeFontPadding(false);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp);
        applyTypeface(tv);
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
