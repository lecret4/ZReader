package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3WorkAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.ui.Ao3CardShadowDrawable;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkStatsView;
import io.github.lecret4.zreader.ao3.ui.DottedUnderlineSpan;
import io.github.lecret4.zreader.ao3.ui.LinkTouchListener;
import io.github.lecret4.zreader.ao3.ui.SolidUnderlineSpan;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.FontFamily;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AO3 作品卡片交互式效果实时预览模板 (Ao3WorkCardPreviewViewTemplate)
 * <p>
 * 1:1 复用官方 AO3 作品卡片排版，作为可点选检查器（Visual Inspector）：
 * 1. 划分 8 大可交互部位：方格组、作品名称、作者名称、日期、同人圈、标签组、简介、元信息组；
 * 2. 选中部分显示高亮框选矩形与微底色；
 * 3. 隐藏属性部件在预览中以半透明置灰（alpha = 0.38）保留，确保点击可达性；
 * 4. 绑定全要素中立虚拟作品与本地 StaticDictionary 静态字典，零网络请求。
 */
public class Ao3WorkCardPreviewViewTemplate extends ViewTemplate {

    public static final String PART_QUADRANT = "quadrant";
    public static final String PART_TITLE = "title";
    public static final String PART_AUTHOR = "author";
    public static final String PART_DATE = "date";
    public static final String PART_FANDOM = "fandom";
    public static final String PART_TAGS = "tags";
    public static final String PART_SUMMARY = "summary";
    public static final String PART_STATS = "stats";
    public static final String PART_SERIES = "series";

    private String selectedPart = PART_TITLE;
    private OnValueChangedListener valueChangedListener;
    private ThemePalette currentPalette;

    private boolean showOriginalTitle = false;
    private boolean showOriginalFandom = false;
    private boolean showOriginalTags = false;
    private boolean showOriginalSummary = false;

    public Ao3WorkCardPreviewViewTemplate() {
    }

    @Override
    public ViewType getViewType() {
        return ViewType.AO3_WORK_CARD_PREVIEW;
    }

    @Override
    public boolean providesOwnCard() {
        return true;
    }

    public String getSelectedPart() {
        return selectedPart;
    }

    public void setSelectedPart(String part) {
        if (part != null) {
            this.selectedPart = part;
        }
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        ThemePalette palette = ThemeManager.getInstance(context).getAppPalette();
        if (palette == null) {
            palette = ThemePalette.getDefault();
        }
        this.currentPalette = palette;

        // 加载 item_ao3_work 布局，设置标准卡片外边距 (14dp H, 4dp Top, 12dp Bottom)
        View cardView = LayoutInflater.from(context).inflate(R.layout.item_ao3_work, null);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.round(14 * density);
        lp.rightMargin = Math.round(14 * density);
        lp.topMargin = Math.round(4 * density);
        lp.bottomMargin = Math.round(12 * density);
        cardView.setLayoutParams(lp);

        // 隐藏不需要的操作行和任务进度
        View layoutActions = cardView.findViewById(R.id.layout_work_actions);
        if (layoutActions != null) layoutActions.setVisibility(View.GONE);
        View progressView = cardView.findViewById(R.id.view_work_trans_progress);
        if (progressView != null) progressView.setVisibility(View.GONE);

        // 绑定全要素中立虚拟作品数据
        Ao3WorkItem mockWork = createMockWork();
        bindCardData(cardView, mockWork, palette, density);

        // 设置点击事件与高亮
        setupPartClickListeners(cardView, density);
        updateAllPartHighlights(cardView, palette, density);

        return cardView;
    }

    @Override
    public void applyTo(View targetView) {
        // 无需额外实现
    }

    @Override
    public void bindValue(View view, Object value) {
        if (value instanceof String) {
            this.selectedPart = (String) value;
        }
        if (view != null) {
            Context context = view.getContext();
            float density = context != null ? context.getResources().getDisplayMetrics().density : 2.0f;
            ThemePalette palette = currentPalette != null ? currentPalette : (context != null ? ThemeManager.getInstance(context).getAppPalette() : ThemePalette.getDefault());
            bindCardData(view, createMockWork(), palette, density);
            updateAllPartHighlights(view, palette, density);
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        this.valueChangedListener = listener;
    }

    public void applyTheme(@NonNull View view, @NonNull ThemePalette palette) {
        this.currentPalette = palette;
        Context context = view.getContext();
        float density = context != null ? context.getResources().getDisplayMetrics().density : 2.0f;

        View cardInner = view.findViewById(R.id.layout_card_inner);
        if (cardInner != null) {
            float strokeWidthPx = 1.6f * density;
            float shadowPadLeftPx = 3.0f * density;
            float shadowPadTopPx = 3.0f * density;
            float shadowPadRightPx = 8.0f * density;
            float shadowPadBottomPx = 8.0f * density;

            Ao3CardShadowDrawable cardShadowDrawable = new Ao3CardShadowDrawable(
                    palette.cardBg, palette.divider, palette.primaryBg, palette.isDark,
                    strokeWidthPx, shadowPadLeftPx, shadowPadTopPx, shadowPadRightPx, shadowPadBottomPx, density
            );
            cardInner.setBackground(cardShadowDrawable);

            int cardPadLeft = (int) Math.ceil(shadowPadLeftPx + strokeWidthPx);
            int cardPadTop = (int) Math.ceil(shadowPadTopPx + strokeWidthPx);
            int cardPadRight = (int) Math.ceil(shadowPadRightPx + strokeWidthPx);
            int cardPadBottom = (int) Math.ceil(shadowPadBottomPx + strokeWidthPx);
            cardInner.setPadding(cardPadLeft, cardPadTop, cardPadRight, cardPadBottom);
        }

        Ao3WorkItem mockWork = createMockWork();
        bindCardData(view, mockWork, palette, density);
        updateAllPartHighlights(view, palette, density);
    }

    private void bindCardData(View root, Ao3WorkItem work, ThemePalette palette, float density) {
        Context context = root.getContext();

        View cardInner = root.findViewById(R.id.layout_card_inner);
        if (cardInner != null) {
            float strokeWidthPx = 1.6f * density;
            float shadowPadLeftPx = 3.0f * density;
            float shadowPadTopPx = 3.0f * density;
            float shadowPadRightPx = 8.0f * density;
            float shadowPadBottomPx = 8.0f * density;

            Ao3CardShadowDrawable cardShadowDrawable = new Ao3CardShadowDrawable(
                    palette.cardBg, palette.divider, palette.primaryBg, palette.isDark,
                    strokeWidthPx, shadowPadLeftPx, shadowPadTopPx, shadowPadRightPx, shadowPadBottomPx, density
            );
            cardInner.setBackground(cardShadowDrawable);

            int cardPadLeft = (int) Math.ceil(shadowPadLeftPx + strokeWidthPx);
            int cardPadTop = (int) Math.ceil(shadowPadTopPx + strokeWidthPx);
            int cardPadRight = (int) Math.ceil(shadowPadRightPx + strokeWidthPx);
            int cardPadBottom = (int) Math.ceil(shadowPadBottomPx + strokeWidthPx);
            cardInner.setPadding(cardPadLeft, cardPadTop, cardPadRight, cardPadBottom);
        }

        // 目标语言（按“作品信息”作用域解析，兼容全局默认）
        String targetLang = getSettingString(context, SettingKey.TRANS_TARGET_LANG, SettingContext.workInfo(), "zh-CN");

        // 1. 方格微徽章
        boolean centerQuadrant = isSettingTrue(context, SettingKey.AO3_CARD_QUADRANT_CENTER, false);
        View topRow = root.findViewById(R.id.layout_work_top_row);
        if (topRow instanceof LinearLayout) {
            ((LinearLayout) topRow).setGravity(centerQuadrant ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        }
        View quadrantBox = root.findViewById(R.id.ao3_status_quadrant_box);
        if (quadrantBox != null) {
            ViewGroup.LayoutParams qlp = quadrantBox.getLayoutParams();
            if (qlp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) qlp;
                mlp.topMargin = centerQuadrant ? 0 : Math.round(2.5f * density);
                quadrantBox.setLayoutParams(mlp);
            }
        }

        Ao3QuadrantHelper.bind(
                root.findViewById(R.id.tv_quadrant_rating),
                root.findViewById(R.id.tv_quadrant_category),
                root.findViewById(R.id.tv_quadrant_warning),
                root.findViewById(R.id.tv_quadrant_complete),
                work.getRating(),
                work.getCategory(),
                work.getWarning(),
                work.isCompleted(),
                palette,
                density
        );

        // 2. 标题
        TextView tvTitle = root.findViewById(R.id.tv_work_title);
        if (tvTitle != null) {
            float titleSize = getSettingFloat(context, SettingKey.AO3_CARD_TITLE_SIZE, 15.5f);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSize);

            String originalTitle = work.getTitle();
            String transTitle = StaticDictionary.translateMockPreview(originalTitle, targetLang, context);
            if (transTitle == null) transTitle = originalTitle;

            String titlePresentation = getSettingString(context, SettingKey.AO3_CARD_TITLE_PRESENTATION, "BILINGUAL");
            if ("BILINGUAL".equalsIgnoreCase(titlePresentation)) {
                tvTitle.setText(originalTitle + "\n" + transTitle);
            } else if ("TRANSLATION".equalsIgnoreCase(titlePresentation)) {
                tvTitle.setText(showOriginalTitle ? originalTitle : transTitle);
            } else {
                tvTitle.setText(originalTitle);
            }
            tvTitle.setTextColor(palette.primaryText);
        }

        // 3. 作者
        TextView tvAuthor = root.findViewById(R.id.tv_work_author);
        if (tvAuthor != null) {
            float authorSize = getSettingFloat(context, SettingKey.AO3_CARD_AUTHOR_SIZE, 12.5f);
            boolean hideBy = isSettingTrue(context, SettingKey.AO3_CARD_AUTHOR_HIDE_BY, false);
            boolean showRestricted = isSettingTrue(context, SettingKey.AO3_CARD_AUTHOR_SHOW_RESTRICTED, true);
            Ao3WorkAdapter.bindAuthorText(tvAuthor, work.getAuthor(), work.isRestricted(), palette, density, authorSize, hideBy, showRestricted);
        }

        // 4. 日期
        TextView tvDate = root.findViewById(R.id.tv_work_date);
        if (tvDate != null) {
            String dateFormat = getSettingString(context, SettingKey.AO3_CARD_DATE_FORMAT, "DEFAULT");
            tvDate.setText(Ao3WorkAdapter.formatAo3Date(work.getUpdatedDate(), dateFormat));
            tvDate.setTextColor(palette.textSecondary);
        }

        // 5. 同人圈
        TextView tvFandoms = root.findViewById(R.id.tv_work_fandoms);
        if (tvFandoms != null) {
            float fandomSize = getSettingFloat(context, SettingKey.AO3_CARD_FANDOM_SIZE, 12.5f);
            tvFandoms.setTextSize(TypedValue.COMPLEX_UNIT_SP, fandomSize);

            String fandomPresentation = getSettingString(context, SettingKey.AO3_CARD_FANDOM_PRESENTATION, "ORIGINAL");
            float strokeWidthPx = 1.2f * density;
            float dotSpacingPx = 2.4f * density;
            float underlineOffsetPx = 1.0f * density;
            int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

            SpannableStringBuilder ssb = new SpannableStringBuilder();
            List<String> fandoms = work.getFandoms();
            for (int i = 0; i < fandoms.size(); i++) {
                if (i > 0) ssb.append(", ");
                String origFandom = fandoms.get(i);
                String transFandom = StaticDictionary.translateMockPreview(origFandom, targetLang, context);
                if (transFandom == null) transFandom = origFandom;

                String displayFandom;
                if ("BILINGUAL".equalsIgnoreCase(fandomPresentation)) {
                    displayFandom = origFandom + " " + transFandom;
                } else if ("TRANSLATION".equalsIgnoreCase(fandomPresentation)) {
                    displayFandom = showOriginalFandom ? origFandom : transFandom;
                } else {
                    displayFandom = origFandom;
                }

                int start = ssb.length();
                ssb.append(displayFandom);
                int end = ssb.length();
                ssb.setSpan(new DottedUnderlineSpan(tvFandoms, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                        start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            tvFandoms.setText(ssb);
            tvFandoms.setTextColor(palette.textSecondary);
        }

        // 6. 标签流
        TextView tvTags = root.findViewById(R.id.tv_work_tags);
        if (tvTags != null) {
            float tagsSize = getSettingFloat(context, SettingKey.AO3_CARD_TAGS_SIZE, 12.5f);
            tvTags.setTextSize(TypedValue.COMPLEX_UNIT_SP, tagsSize);

            boolean warningHide = isSettingTrue(context, SettingKey.AO3_CARD_TAGS_WARNING_HIDE, false);
            boolean warningBold = isSettingTrue(context, SettingKey.AO3_CARD_TAGS_WARNING_BOLD, true);
            String warningPres = getSettingString(context, SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION, "ORIGINAL");
            String relPres = getSettingString(context, SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION, "ORIGINAL");
            String charPres = getSettingString(context, SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION, "ORIGINAL");
            String freePres = getSettingString(context, SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION, "ORIGINAL");

            float strokeWidthPx = 1.2f * density;
            float dotSpacingPx = 2.4f * density;
            float underlineOffsetPx = 1.0f * density;
            int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

            SpannableStringBuilder ssb = new SpannableStringBuilder();
            List<Ao3Tag> tags = work.getTags();
            int validCount = 0;
            for (int i = 0; i < tags.size(); i++) {
                Ao3Tag tag = tags.get(i);
                if (tag.getType() == Ao3Tag.Type.WARNING && warningHide) {
                    continue;
                }

                if (validCount > 0) ssb.append(", ");
                String origTag = tag.getName();
                String transTag = StaticDictionary.translateMockPreview(origTag, targetLang, context);
                if (transTag == null) transTag = origTag;

                String pres;
                if (tag.getType() == Ao3Tag.Type.WARNING) {
                    pres = warningPres;
                } else if (tag.getType() == Ao3Tag.Type.RELATIONSHIP) {
                    pres = relPres;
                } else if (tag.getType() == Ao3Tag.Type.CHARACTER) {
                    pres = charPres;
                } else {
                    pres = freePres;
                }

                String displayTag;
                if ("BILINGUAL".equalsIgnoreCase(pres)) {
                    displayTag = origTag + " " + transTag;
                } else if ("TRANSLATION".equalsIgnoreCase(pres)) {
                    displayTag = showOriginalTags ? origTag : transTag;
                } else {
                    displayTag = origTag;
                }

                int start = ssb.length();
                ssb.append(displayTag);
                int end = ssb.length();

                if (tag.getType() == Ao3Tag.Type.WARNING && warningBold) {
                    ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                ssb.setSpan(new DottedUnderlineSpan(tvTags, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                        start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                validCount++;
            }
            tvTags.setText(ssb);
            tvTags.setTextColor(palette.textSecondary);
        }

        // 7. 简介
        TextView tvSummary = root.findViewById(R.id.tv_work_summary);
        if (tvSummary != null) {
            float summarySize = getSettingFloat(context, SettingKey.AO3_CARD_SUMMARY_SIZE, 13.0f);
            float letterSpacing = getSettingFloat(context, SettingKey.AO3_CARD_SUMMARY_LETTER_SPACING, 0.0f);
            float lineSpacingDp = getSettingFloat(context, SettingKey.AO3_CARD_SUMMARY_LINE_SPACING, 3.0f);
            float paraSpacingDp = getSettingFloat(context, SettingKey.AO3_CARD_SUMMARY_PARAGRAPH_SPACING, 6.0f);
            float origTransSpacingDp = getSettingFloat(context, SettingKey.AO3_CARD_SUMMARY_ORIG_TRANS_SPACING, 4.0f);
            FontFamily fontFamily = getSettingFontFamily(context, SettingKey.AO3_CARD_SUMMARY_FONT_FAMILY, FontFamily.SYSTEM);

            tvSummary.setIncludeFontPadding(false);
            tvSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize);
            tvSummary.setLetterSpacing(letterSpacing);
            tvSummary.setLineSpacing(lineSpacingDp * density, 1.0f);
            tvSummary.setTypeface(fontFamily != null ? fontFamily.getTypeface() : Typeface.DEFAULT);

            String summaryPresentation = getSettingString(context, SettingKey.AO3_CARD_SUMMARY_PRESENTATION, "ORIGINAL");
            SimpleStyleCodec.SegmentedLines origSummarySeg = work.getOriginalData().getSummarySegments();
            String transSummary = StaticDictionary.translateMockPreview(work.getSummary(), targetLang, context);
            List<String> mockTransLines = SimpleStyleCodec.splitLinesForSlots(
                    transSummary != null ? transSummary : work.getSummary()).lines;

            int previewRetainedMask = SimpleStyleCodec.resolveCardSummaryRetainedMask(AppServices.getSettingManager());
            CharSequence displaySummary = io.github.lecret4.zreader.util.TranslationUtils.buildSummarySpannable(
                    origSummarySeg,
                    mockTransLines,
                    summaryPresentation,
                    showOriginalSummary,
                    paraSpacingDp,
                    origTransSpacingDp,
                    density,
                    previewRetainedMask
            );

            tvSummary.setText(displaySummary);
            tvSummary.setTextColor(palette.primaryText);
        }

        // 7.5 系列信息
        View seriesContainer = root.findViewById(R.id.layout_work_series_container);
        TextView tvSeries = root.findViewById(R.id.tv_work_series);
        if (seriesContainer != null && tvSeries != null) {
            if (!work.hasSeries()) {
                seriesContainer.setVisibility(View.GONE);
            } else {
                seriesContainer.setVisibility(View.VISIBLE);
                boolean seriesHidden = isSettingTrue(context, SettingKey.AO3_CARD_SERIES_HIDE, false);
                seriesContainer.setAlpha(seriesHidden ? 0.38f : 1.0f);

                Ao3SeriesInfo firstSeries = work.getFirstSeries();
                String origTitle = firstSeries != null ? firstSeries.getSeriesTitle() : "";
                int part = firstSeries != null ? firstSeries.getPart() : 1;
                String transTitle = StaticDictionary.translateMockPreview(origTitle, targetLang, context);
                if (transTitle == null) transTitle = origTitle;

                String origPrefix = "Part " + part + " of ";
                String transPrefix = StaticDictionary.translateSeriesPartPrefix(part, targetLang, context);

                String seriesPres = getSettingString(context, SettingKey.AO3_CARD_SERIES_PRESENTATION, "TRANSLATION");
                boolean clickable = isSettingTrue(context, SettingKey.AO3_CARD_SERIES_CLICKABLE, true);

                float strokeWidthPx = 1.0f * density;
                float underlineOffsetPx = 1.0f * density;

                SolidUnderlineSpan.OnSpanClickListener previewClickListener = v -> {
                    // 预览卡片仅用于样式展示与触摸交互反馈，禁用跳转行为以避免触发网络请求
                };

                SpannableStringBuilder ssb = new SpannableStringBuilder();
                if ("ORIGINAL".equalsIgnoreCase(seriesPres)) {
                    // 仅原文
                    int pStart = ssb.length();
                    ssb.append(origPrefix);
                    int pEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    int tStart = ssb.length();
                    ssb.append(origTitle);
                    int tEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    SolidUnderlineSpan span = new SolidUnderlineSpan(tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                    span.setClickable(clickable);
                    if (clickable) span.setClickListener(previewClickListener);
                    ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if ("TITLE_TRANSLATION".equalsIgnoreCase(seriesPres)) {
                    // 仅译文(标题): 只有 "Part N of " 会被翻译，系列名称不会被翻译
                    int pStart = ssb.length();
                    ssb.append(transPrefix);
                    int pEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    int tStart = ssb.length();
                    ssb.append(origTitle);
                    int tEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    SolidUnderlineSpan span = new SolidUnderlineSpan(tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                    span.setClickable(clickable);
                    if (clickable) span.setClickListener(previewClickListener);
                    ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if ("BILINGUAL".equalsIgnoreCase(seriesPres)) {
                    // 双语对照
                    int pStart1 = ssb.length();
                    ssb.append(origPrefix);
                    int pEnd1 = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart1, pEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    int tStart1 = ssb.length();
                    ssb.append(origTitle);
                    int tEnd1 = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart1, tEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    SolidUnderlineSpan span1 = new SolidUnderlineSpan(tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                    span1.setClickable(clickable);
                    if (clickable) span1.setClickListener(previewClickListener);
                    ssb.setSpan(span1, tStart1, tEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    ssb.append("\n");
                    int pStart2 = ssb.length();
                    ssb.append(transPrefix);
                    int pEnd2 = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart2, pEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    int tStart2 = ssb.length();
                    ssb.append(transTitle);
                    int tEnd2 = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart2, tEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    SolidUnderlineSpan span2 = new SolidUnderlineSpan(tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                    span2.setClickable(clickable);
                    if (clickable) span2.setClickListener(previewClickListener);
                    ssb.setSpan(span2, tStart2, tEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    // 仅译文 (TRANSLATION)
                    int pStart = ssb.length();
                    ssb.append(transPrefix);
                    int pEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    int tStart = ssb.length();
                    ssb.append(transTitle);
                    int tEnd = ssb.length();
                    ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    SolidUnderlineSpan span = new SolidUnderlineSpan(tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                    span.setClickable(clickable);
                    if (clickable) span.setClickListener(previewClickListener);
                    ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                tvSeries.setText(ssb);

                tvSeries.setPadding(0, 0, 0, Math.round(4.0f * density));
                if (seriesContainer instanceof ViewGroup) {
                    ((ViewGroup) seriesContainer).setClipChildren(false);
                    ((ViewGroup) seriesContainer).setClipToPadding(false);
                }

                tvSeries.setOnTouchListener(LinkTouchListener.getInstance());
                seriesContainer.setBackground(null);
            }
        }

        // 8. 元信息组
        Ao3WorkStatsView statsView = root.findViewById(R.id.layout_work_stats);
        if (statsView != null) {
            statsView.setStats(work, palette.primaryText);
        }
    }

    private void setupPartClickListeners(View root, float density) {
        Map<String, View> partViews = getPartViews(root);

        int padH = Math.max(1, Math.round(4.0f * density));
        int padV = Math.max(1, Math.round(2.5f * density));
        int padCompactV = Math.max(1, Math.round(2.0f * density));

        // 1. 标题: 原边距 0，负边距补偿保证文字位置与卡片整体布局 100% 严丝合缝
        View tvTitle = partViews.get(PART_TITLE);
        if (tvTitle != null) {
            tvTitle.setPadding(padH, padV, padH, padV);
            ViewGroup.LayoutParams lp = tvTitle.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = -padV;
                mlp.bottomMargin = -padV;
                tvTitle.setLayoutParams(mlp);
            }
        }

        // 2. 作者: XML 预置 marginTop 3dp, paddingBottom 3dp (虚线保护)
        View tvAuthor = partViews.get(PART_AUTHOR);
        if (tvAuthor != null) {
            int pbOriginal = Math.round(3.0f * density);
            tvAuthor.setPadding(padH, padCompactV, padH, pbOriginal + padCompactV);
            ViewGroup.LayoutParams lp = tvAuthor.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(3.0f * density - padCompactV);
                mlp.bottomMargin = -padCompactV;
                tvAuthor.setLayoutParams(mlp);
            }
        }

        // 3. 右上角日期: 4dp 水平内边距，2dp 垂直内边距，配合 Ao3HeaderInfoLayout 自适应测量确保字尾永不截断
        View tvDate = partViews.get(PART_DATE);
        if (tvDate != null) {
            tvDate.setPadding(padH, padCompactV, padH, padCompactV);
        }

        // 4. 同人圈: XML 预置 marginTop 3dp, paddingBottom 4dp (虚线保护)
        View tvFandoms = partViews.get(PART_FANDOM);
        if (tvFandoms != null) {
            int pbOriginal = Math.round(4.0f * density);
            tvFandoms.setPadding(padH, padCompactV, padH, pbOriginal + padCompactV);
            ViewGroup.LayoutParams lp = tvFandoms.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(3.0f * density - padCompactV);
                mlp.bottomMargin = -padCompactV;
                tvFandoms.setLayoutParams(mlp);
            }
        }

        // 5. 标签流: XML 预置 marginTop 5dp, paddingBottom 4dp
        View tvTags = partViews.get(PART_TAGS);
        if (tvTags != null) {
            int pbOriginal = Math.round(4.0f * density);
            tvTags.setPadding(padH, padCompactV, padH, pbOriginal + padCompactV);
            ViewGroup.LayoutParams lp = tvTags.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(5.0f * density - padCompactV);
                mlp.bottomMargin = -padCompactV;
                tvTags.setLayoutParams(mlp);
            }
        }

        // 6. 简介容器: XML 预置 marginTop 5dp
        View summaryContainer = partViews.get(PART_SUMMARY);
        if (summaryContainer != null) {
            summaryContainer.setPadding(padH, padV, padH, padV);
            ViewGroup.LayoutParams lp = summaryContainer.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(5.0f * density - padV);
                mlp.bottomMargin = -padV;
                summaryContainer.setLayoutParams(mlp);
            }
        }

        // 6.5 系列信息: XML 预置 marginTop 6dp
        View seriesContainer = partViews.get(PART_SERIES);
        if (seriesContainer != null) {
            seriesContainer.setPadding(padH, padV, padH, padV);
            ViewGroup.LayoutParams lp = seriesContainer.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(6.0f * density - padV);
                mlp.bottomMargin = -padV;
                seriesContainer.setLayoutParams(mlp);
            }
        }

        // 7. 元信息统计: XML 预置 marginTop 10dp
        View statsView = partViews.get(PART_STATS);
        if (statsView != null) {
            statsView.setPadding(padH, padV, padH, padV);
            ViewGroup.LayoutParams lp = statsView.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.leftMargin = -padH;
                mlp.rightMargin = -padH;
                mlp.topMargin = Math.round(10.0f * density - padV);
                mlp.bottomMargin = -padV;
                statsView.setLayoutParams(mlp);
            }
        }

        // 8. 左上角 2x2 方格徽章: XML 预置 44x44dp, marginTop 2.5dp, marginEnd 10dp
        View quadrantBox = partViews.get(PART_QUADRANT);
        if (quadrantBox != null) {
            int padQ = Math.max(1, Math.round(2.0f * density));
            quadrantBox.setPadding(padQ, padQ, padQ, padQ);
            ViewGroup.LayoutParams qlp = quadrantBox.getLayoutParams();
            if (qlp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) qlp;
                mlp.width = Math.round(44 * density + 2 * padQ);
                mlp.height = Math.round(44 * density + 2 * padQ);
                mlp.topMargin = Math.round(2.5f * density - padQ);
                mlp.setMarginEnd(Math.round(10.0f * density - padQ));
                quadrantBox.setLayoutParams(mlp);
            }
        }

        for (Map.Entry<String, View> entry : partViews.entrySet()) {
            final String partKey = entry.getKey();
            final View target = entry.getValue();
            if (target == null) continue;

            target.setClickable(true);
            target.setFocusable(true);
            target.setHapticFeedbackEnabled(false);

            target.setOnClickListener(v -> {
                Context ctx = root.getContext();
                ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();

                if (partKey.equals(selectedPart)) {
                    // 已选中该部件，检查是否触发"点按以显示原文"交互体验
                    boolean toggled = false;
                    if (PART_TITLE.equals(partKey)) {
                        String pres = getSettingString(ctx, SettingKey.AO3_CARD_TITLE_PRESENTATION, "BILINGUAL");
                        boolean clickToOrig = isSettingTrue(ctx, SettingKey.AO3_CARD_TITLE_CLICK_TO_ORIGINAL, true);
                        if ("TRANSLATION".equalsIgnoreCase(pres) && clickToOrig) {
                            showOriginalTitle = !showOriginalTitle;
                            toggled = true;
                        }
                    } else if (PART_FANDOM.equals(partKey)) {
                        String pres = getSettingString(ctx, SettingKey.AO3_CARD_FANDOM_PRESENTATION, "ORIGINAL");
                        boolean clickToOrig = isSettingTrue(ctx, SettingKey.AO3_CARD_FANDOM_CLICK_TO_ORIGINAL, true);
                        if ("TRANSLATION".equalsIgnoreCase(pres) && clickToOrig) {
                            showOriginalFandom = !showOriginalFandom;
                            toggled = true;
                        }
                    } else if (PART_TAGS.equals(partKey)) {
                        boolean clickToOrig = isSettingTrue(ctx, SettingKey.AO3_CARD_TAGS_CLICK_TO_ORIGINAL, true);
                        if (clickToOrig) {
                            showOriginalTags = !showOriginalTags;
                            toggled = true;
                        }
                    } else if (PART_SUMMARY.equals(partKey)) {
                        String pres = getSettingString(ctx, SettingKey.AO3_CARD_SUMMARY_PRESENTATION, "ORIGINAL");
                        boolean clickToOrig = isSettingTrue(ctx, SettingKey.AO3_CARD_SUMMARY_CLICK_TO_ORIGINAL, true);
                        if ("TRANSLATION".equalsIgnoreCase(pres) && clickToOrig) {
                            showOriginalSummary = !showOriginalSummary;
                            toggled = true;
                        }
                    } else if (PART_SERIES.equals(partKey)) {
                        // 预览卡片仅用于样式展示与触摸交互反馈，禁用跳转行为以避免触发网络请求
                        return;
                    }

                    if (toggled) {
                        bindCardData(root, createMockWork(), palette, density);
                        updateAllPartHighlights(root, palette, density);
                        return;
                    }
                }

                selectedPart = partKey;
                updateAllPartHighlights(root, palette, density);

                if (valueChangedListener != null) {
                    valueChangedListener.onValueChanged(selectedPart);
                }
            });
        }
    }

    private Map<String, View> getPartViews(View root) {
        Map<String, View> map = new HashMap<>();
        map.put(PART_QUADRANT, root.findViewById(R.id.ao3_status_quadrant_box));
        map.put(PART_TITLE, root.findViewById(R.id.tv_work_title));
        map.put(PART_AUTHOR, root.findViewById(R.id.tv_work_author));
        map.put(PART_DATE, root.findViewById(R.id.tv_work_date));
        map.put(PART_FANDOM, root.findViewById(R.id.tv_work_fandoms));
        map.put(PART_TAGS, root.findViewById(R.id.tv_work_tags));
        map.put(PART_SUMMARY, root.findViewById(R.id.layout_work_summary_container));
        map.put(PART_SERIES, root.findViewById(R.id.layout_work_series_container));
        map.put(PART_STATS, root.findViewById(R.id.layout_work_stats));
        return map;
    }

    private void updateAllPartHighlights(View root, ThemePalette palette, float density) {
        Map<String, View> partViews = getPartViews(root);
        Context context = root.getContext();

        // 检查设置项中是否存在被设置为"隐藏"的部件
        boolean quadrantHidden = isSettingTrue(context, SettingKey.AO3_CARD_QUADRANT_HIDE, false);
        boolean dateHidden = isSettingTrue(context, SettingKey.AO3_CARD_DATE_HIDE, false);
        boolean statsHidden = isSettingTrue(context, SettingKey.AO3_CARD_STATS_HIDE, false);
        boolean seriesHidden = isSettingTrue(context, SettingKey.AO3_CARD_SERIES_HIDE, false);

        for (Map.Entry<String, View> entry : partViews.entrySet()) {
            String partKey = entry.getKey();
            View target = entry.getValue();
            if (target == null) continue;

            boolean isSelected = partKey.equals(selectedPart);
            boolean isPartHidden = false;
            if (PART_QUADRANT.equals(partKey) && quadrantHidden) isPartHidden = true;
            if (PART_DATE.equals(partKey) && dateHidden) isPartHidden = true;
            if (PART_STATS.equals(partKey) && statsHidden) isPartHidden = true;
            if (PART_SERIES.equals(partKey) && seriesHidden) isPartHidden = true;

            applyHighlight(target, isSelected, isPartHidden, palette, density);
        }
    }

    private boolean isSettingTrue(Context context, SettingKey key, boolean defaultVal) {
        if (context == null) return defaultVal;
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm == null) sm = SettingManager.getInstance(context);
            if (sm != null) {
                Boolean val = sm.get(key, Boolean.class, defaultVal);
                return val != null ? val : defaultVal;
            }
        } catch (Exception ignored) {}
        return defaultVal;
    }

    private String getSettingString(Context context, SettingKey key, String defaultVal) {
        return getSettingString(context, key, SettingContext.global(), defaultVal);
    }

    private String getSettingString(Context context, SettingKey key, SettingContext settingCtx, String defaultVal) {
        if (context == null) return defaultVal;
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm == null) sm = SettingManager.getInstance(context);
            if (sm != null) {
                String val = sm.get(key, String.class, settingCtx, defaultVal);
                return val != null ? val : defaultVal;
            }
        } catch (Exception ignored) {}
        return defaultVal;
    }

    private float getSettingFloat(Context context, SettingKey key, float defaultVal) {
        if (context == null) return defaultVal;
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm == null) sm = SettingManager.getInstance(context);
            if (sm != null) {
                Float val = sm.get(key, Float.class, defaultVal);
                return val != null ? val : defaultVal;
            }
        } catch (Exception ignored) {}
        return defaultVal;
    }

    private FontFamily getSettingFontFamily(Context context, SettingKey key, FontFamily defaultVal) {
        if (context == null) return defaultVal;
        try {
            SettingManager sm = AppServices.getSettingManager();
            if (sm == null) sm = SettingManager.getInstance(context);
            if (sm != null) {
                FontFamily val = sm.get(key, FontFamily.class, defaultVal);
                return val != null ? val : defaultVal;
            }
        } catch (Exception ignored) {}
        return defaultVal;
    }



    private void applyHighlight(View view, boolean isSelected, boolean isHidden, ThemePalette palette, float density) {
        // 1. 透明度：如果用户在设置中关闭了显示，半透明置灰 (alpha = 0.38f)，保证可点击
        view.setAlpha(isHidden ? 0.38f : 1.0f);

        // 2. 框选效果：使用 setForeground 绘制 1.5dp 边框与微底色
        if (isSelected) {
            GradientDrawable stroke = new GradientDrawable();
            stroke.setShape(GradientDrawable.RECTANGLE);
            stroke.setCornerRadius(4.0f * density);
            int strokeWidth = Math.max(1, (int) Math.round(1.5f * density));
            int accentColor = palette.accent;
            stroke.setStroke(strokeWidth, accentColor);
            // 浅微底色 (约 10% 强调色填充)
            int fillColor = ColorUtils.setAlphaComponent(accentColor, 24);
            stroke.setColor(fillColor);
            view.setForeground(stroke);
        } else if (isHidden) {
            // 隐藏部件使用虚线占位框选
            GradientDrawable dashed = new GradientDrawable();
            dashed.setShape(GradientDrawable.RECTANGLE);
            dashed.setCornerRadius(4.0f * density);
            int strokeWidth = Math.max(1, (int) Math.round(1.0f * density));
            dashed.setStroke(strokeWidth, palette.divider, 4.0f * density, 3.0f * density);
            dashed.setColor(Color.TRANSPARENT);
            view.setForeground(dashed);
        } else {
            view.setForeground(null);
        }
    }

    private static RippleDrawable createRoundedRipple(int normalColor, int rippleColor, float cornerRadiusPx) {
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_pressed },
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_hovered },
                new int[] {}
        };
        int[] colors = new int[] {
                rippleColor,
                ColorUtils.setAlphaComponent(rippleColor, 0x80),
                ColorUtils.setAlphaComponent(rippleColor, 0x40),
                rippleColor
        };
        ColorStateList colorStateList = new ColorStateList(states, colors);
        GradientDrawable content = normalColor != Color.TRANSPARENT ? new GradientDrawable() : null;
        if (content != null) {
            content.setColor(normalColor);
            content.setCornerRadius(cornerRadiusPx);
        }
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(cornerRadiusPx);
        return new RippleDrawable(colorStateList, content, mask);
    }

    /**
     * 构建中立的全要素示例展示数据模型
     */
    public static Ao3WorkItem createMockWork() {
        List<String> fandoms = Arrays.asList("Fandom A", "Fandom B");

        List<Ao3Tag> tags = new ArrayList<>();
        tags.add(new Ao3Tag("No Archive Warnings Apply", Ao3Tag.Type.WARNING));
        tags.add(new Ao3Tag("Character A/Character B", Ao3Tag.Type.RELATIONSHIP));
        tags.add(new Ao3Tag("Character A", Ao3Tag.Type.CHARACTER));
        tags.add(new Ao3Tag("Character B", Ao3Tag.Type.CHARACTER));
        tags.add(new Ao3Tag("Alternate Universe", Ao3Tag.Type.FREEFORM));
        tags.add(new Ao3Tag("Fluff", Ao3Tag.Type.FREEFORM));
        tags.add(new Ao3Tag("Happy Ending", Ao3Tag.Type.FREEFORM));

        List<Ao3SeriesInfo> seriesList = Collections.singletonList(
                new Ao3SeriesInfo("mock_sample_series_1", "Sample Series Title", 1)
        );

        return new Ao3WorkItem(
                "mock_sample_work_1",
                "Sample Work Title",
                "Author A",
                "23 Nov 2026",
                fandoms,
                tags,
                "This is a sample summary for previewing the work card style. The story explores various themes and interactions between characters.\n\nHere is a second paragraph demonstrating typography spacing and layout effects.",
                "English",
                12345L,
                "3/3",
                42L,
                318L,
                86L,
                1520L,
                true,
                Ao3Rating.TEEN,
                Ao3WorkItem.WarningType.NONE,
                "M/M",
                "✔",
                seriesList,
                true
        );
    }
}
