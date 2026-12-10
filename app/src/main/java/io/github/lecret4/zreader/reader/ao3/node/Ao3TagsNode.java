package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.LineBackgroundSpan;
import android.text.style.ScaleXSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.ui.Ao3CardShadowDrawable;
import io.github.lecret4.zreader.ao3.ui.DottedUnderlineSpan;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 序幕第 2 节点：全量元数据与标签卡片 (Ao3TagsNode)
 * 1:1 原版排版还原 AO3 官方移动端卡片样式（<dl>/<dt>/<dd> 语义层级、大底与卡片温润浮雕投影、加粗官方警告、行内 Stats 等）。
 * 翻译中标签尾部展示 11px 旋转加载图标，文本底部的点状虚线平滑延伸贯通至图标正下方。
 * 已完成翻译或跳过翻译的项严禁出现转圈；全量完成时转圈全部销毁。
 * 支持点击单个标签独立在原文与译文之间切换。
 */
public class Ao3TagsNode extends Ao3Node {

    private final Ao3TagsNode.Data originalData;
    private Ao3TagsNode.Data translationData;
    private final Set<Integer> showingOriginalIndices = new HashSet<>();

    private static final Pattern STATS_PAIR_PATTERN = Pattern.compile(
            "(Published|Updated|Words|Chapters|Comments|Kudos|Bookmarks|Hits):\\s*([^:]+?)(?=\\s+(?:Published|Updated|Words|Chapters|Comments|Kudos|Bookmarks|Hits):|$)",
            Pattern.CASE_INSENSITIVE
    );

    public Ao3TagsNode(Map<String, String> tags, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        super(Ao3NodeType.TAGS, startOffset, endOffset, chapterIndex, nodeIndex);
        this.originalData = new Ao3TagsNode.Data(Language.AUTO.getCode(), tags);
    }

    @NonNull
    @Override
    public Ao3TagsNode.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3TagsNode.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3TagsNode.Data) {
            this.translationData = (Ao3TagsNode.Data) data;
        }
    }

    @Nullable
    @Override
    public String getSettingPartKey() {
        return null;
    }

    public static String mapRowKeyToSettingPartId(@Nullable String rawKey) {
        if (rawKey == null) return null;
        String k = rawKey.trim().toLowerCase();
        if (k.startsWith("rating")) return "rating";
        if (k.startsWith("archive warning")) return "warnings";
        if (k.startsWith("category") || k.startsWith("categories")) return "category";
        if (k.startsWith("fandom")) return "fandom";
        if (k.startsWith("relationship")) return "relationship_tags";
        if (k.startsWith("character")) return "character_tags";
        if (k.startsWith("additional tag") || k.startsWith("freeform")) return "freeform_tags";
        if (k.startsWith("stats")) return null;
        return "other";
    }

    @Override
    public boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx) {
        if (settings == null) return true;
        for (TagRow row : originalData.rows) {
            String partId = mapRowKeyToSettingPartId(row.rowKey);
            if (partId != null && TranslationUtils.isPartEnabled(settings, settingCtx, partId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean hasCrossWorkSlots() {
        return true;
    }

    @Override
    public boolean isCrossWorkSlot(int slotIndex) {
        return true;
    }

    @Override
    public CharSequence getText() {
        StringBuilder sb = new StringBuilder();
        for (TagRow row : originalData.rows) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(row.rowKey).append(": ");
            for (int i = 0; i < row.items.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(row.items.get(i));
            }
        }
        return sb.toString();
    }

    @Override
    public void resetShowingOriginal() {
        showingOriginalIndices.clear();
    }

    public boolean isShowingOriginalTag(int globalTagIndex) {
        return showingOriginalIndices.contains(globalTagIndex);
    }

    public boolean toggleShowingOriginalTag(int globalTagIndex) {
        if (showingOriginalIndices.contains(globalTagIndex)) {
            showingOriginalIndices.remove(globalTagIndex);
            return false;
        } else {
            showingOriginalIndices.add(globalTagIndex);
            return true;
        }
    }

    public Map<String, String> getTags() {
        Map<String, String> map = new LinkedHashMap<>();
        for (TagRow row : originalData.rows) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < row.items.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(row.items.get(i));
            }
            map.put(row.rowKey, sb.toString());
        }
        return map;
    }

    public static final class TagRowSliceSpec {
        public final int rowIndex;
        public final boolean showDt;
        public final int ddCharStart;
        public final int ddCharEnd;

        public TagRowSliceSpec(int rowIndex, boolean showDt, int ddCharStart, int ddCharEnd) {
            this.rowIndex = rowIndex;
            this.showDt = showDt;
            this.ddCharStart = ddCharStart;
            this.ddCharEnd = ddCharEnd;
        }

        public static TagRowSliceSpec full(int rowIndex) {
            return new TagRowSliceSpec(rowIndex, true, 0, Integer.MAX_VALUE);
        }
    }

    public int getRowCount() {
        return originalData.rows.size();
    }

    @Nullable
    public TagRow getRow(int index) {
        if (index >= 0 && index < originalData.rows.size()) {
            return originalData.rows.get(index);
        }
        return null;
    }

    public int getRowGlobalSlotStart(int rowIndex) {
        int offset = 0;
        for (int r = 0; r < rowIndex && r < originalData.rows.size(); r++) {
            TagRow row = originalData.rows.get(r);
            if (!"stats".equalsIgnoreCase(row.rowKey.trim())) {
                offset += row.items.size();
            }
        }
        return offset;
    }

    @Nullable
    public TagRow getTranslationRow(int rowIndex) {
        if (translationData != null && rowIndex >= 0 && rowIndex < translationData.rows.size()) {
            return translationData.rows.get(rowIndex);
        }
        return null;
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder,
                                 @NonNull Ao3TypographyStyler styler,
                                 @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof Ao3TagsViewHolder)) return;
        List<TagRowSliceSpec> allRows = new ArrayList<>(originalData.rows.size());
        for (int r = 0; r < originalData.rows.size(); r++) {
            allRows.add(TagRowSliceSpec.full(r));
        }
        bindRowSlices(
                (Ao3TagsViewHolder) rawHolder,
                styler,
                listener,
                isTranslationActive,
                allRows,
                true,
                true,
                isTranslationActive && isError(),
                null
        );
    }

    public static void applyCardChrome(@NonNull Ao3TagsViewHolder holder,
                                       @NonNull Ao3TypographyStyler styler,
                                       @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                       boolean isFirstSlice,
                                       boolean isLastSlice,
                                       @Nullable Ao3TagsNode errorRetryNode) {
        float density = styler.density;
        ReaderThemePalette palette = styler.palette;

        int padTop = isFirstSlice ? styler.dpToPx(6) : styler.dpToPx(4);
        int padBottom = isLastSlice ? styler.dpToPx(24) : styler.dpToPx(4);
        styler.setPaddingPx(holder.itemView, padTop, padBottom);

        if (holder.layoutCardInner != null) {
            float strokeWidthPx = 1.6f * density;
            float shadowPadLeftPx = 3.0f * density;
            float shadowPadTopPx = 3.0f * density;
            float shadowPadRightPx = 8.0f * density;
            float shadowPadBottomPx = 8.0f * density;

            holder.layoutCardInner.setElevation(0f);
            holder.layoutCardInner.setOutlineProvider(null);

            Ao3CardShadowDrawable cardShadowDrawable = new Ao3CardShadowDrawable(
                    Color.TRANSPARENT, palette.divider, palette.paperBase, palette.isDark,
                    strokeWidthPx, shadowPadLeftPx, shadowPadTopPx, shadowPadRightPx, shadowPadBottomPx, density
            );
            holder.layoutCardInner.setBackground(cardShadowDrawable);

            int basePadLeft = styler.dpToPx(14);
            int basePadTop = styler.dpToPx(12);
            int basePadRight = styler.dpToPx(14);
            int basePadBottom = styler.dpToPx(15);

            int cardPadLeft = (int) (basePadLeft + shadowPadLeftPx);
            int cardPadTop = (int) (basePadTop + shadowPadTopPx);
            int cardPadRight = (int) (basePadRight + shadowPadRightPx);
            int cardPadBottom = (int) (basePadBottom + shadowPadBottomPx);
            holder.layoutCardInner.setPadding(cardPadLeft, cardPadTop, cardPadRight, cardPadBottom);

            if (errorRetryNode != null) {
                holder.layoutCardInner.setClickable(true);
                holder.layoutCardInner.setFocusable(true);
                holder.layoutCardInner.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onRetryTranslation(errorRetryNode);
                    }
                });
            } else {
                Ao3ViewHolder.setupTapAndSelection(holder.layoutCardInner, listener);
            }
        }
    }

    public void bindRowSlices(@NonNull Ao3TagsViewHolder holder,
                              @NonNull Ao3TypographyStyler styler,
                              @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                              boolean isTranslationActive,
                              @NonNull List<TagRowSliceSpec> sliceSpecs,
                              boolean isFirstSlice,
                              boolean isLastSlice,
                              boolean showErrorBanner,
                              @Nullable Runnable onTagToggled) {
        holder.clearSpinners();

        Context context = holder.itemView.getContext();
        float density = styler.density;
        ReaderThemePalette palette = styler.palette;
        float baseFontSize = styler.baseFontSize;

        float tagTextSizeSp = Math.max(13.0f, baseFontSize * 0.81f);
        float tagTextSizePx = styler.spToPx(tagTextSizeSp);

        applyCardChrome(holder, styler, listener, isFirstSlice, isLastSlice, isError() ? this : null);

        if (holder.layoutTagsContainer == null) return;
        holder.layoutTagsContainer.removeAllViews();

        int tagUnderlineColor = palette.accentPrimary;
        int spinnerColor = tagUnderlineColor;
        int textColor = palette.textBody;
        int textHeavyColor = palette.textHeavy;

        for (int sIdx = 0; sIdx < sliceSpecs.size(); sIdx++) {
            TagRowSliceSpec spec = sliceSpecs.get(sIdx);
            int r = spec.rowIndex;
            if (r < 0 || r >= originalData.rows.size()) continue;
            TagRow origRow = originalData.rows.get(r);
            TagRow transRow = (translationData != null && r < translationData.rows.size()) ? translationData.rows.get(r) : null;

            final String rawKey = origRow.rowKey;
            final boolean isWarning = rawKey.trim().toLowerCase().startsWith("archive warning");
            final boolean isStats = "stats".equalsIgnoreCase(rawKey.trim());
            final int currentRowSlotStart = getRowGlobalSlotStart(r);
            final int currentRowSlotCount = origRow.items.size();

            final boolean fieldEnabled = styler.isTagRowEnabled(rawKey);
            final boolean bilingual = styler.isTagRowBilingual(rawKey);
            boolean isFirstVisualRow = (sIdx == 0);

            if (spec.showDt) {
                TextView tvDt = new TextView(context);
                LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                dtLp.topMargin = isFirstVisualRow ? 0 : (int) (0.55f * tagTextSizePx);
                dtLp.bottomMargin = (int) (0.12f * tagTextSizePx);
                tvDt.setLayoutParams(dtLp);
                tvDt.setTextSize(TypedValue.COMPLEX_UNIT_SP, tagTextSizeSp);
                tvDt.setTextColor(isWarning ? textHeavyColor : textColor);
                styler.applyTypeface(tvDt, isWarning ? Typeface.BOLD : Typeface.NORMAL);
                tvDt.setLetterSpacing(styler.letterSpacing);

                boolean rowTransActive = isTranslationActive && fieldEnabled;
                String dtLabel = (rowTransActive && transRow != null) ? transRow.dtTitle : origRow.dtTitle;
                tvDt.setText(dtLabel);
                tvDt.setTextIsSelectable(true);
                Ao3ViewHolder.applyCleanTypography(tvDt);
                Ao3ViewHolder.setupTapAndSelection(tvDt, listener);
                holder.layoutTagsContainer.addView(tvDt);
            }

            TextView tvDd = new TextView(context);
            LinearLayout.LayoutParams ddLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            ddLp.leftMargin = (int) (1.15f * tagTextSizePx);
            int ddPadBottomPx = (int) Math.ceil(4.0f * density);
            int baseBottomMargin = (int) (0.32f * tagTextSizePx);
            boolean isFullRowEnd = (spec.ddCharEnd == Integer.MAX_VALUE);
            ddLp.bottomMargin = (isFullRowEnd && sIdx < sliceSpecs.size() - 1)
                    ? Math.max(0, baseBottomMargin - ddPadBottomPx)
                    : 0;
            tvDd.setLayoutParams(ddLp);
            tvDd.setPadding(0, 0, 0, ddPadBottomPx);
            tvDd.setIncludeFontPadding(false);
            tvDd.setTextSize(TypedValue.COMPLEX_UNIT_SP, tagTextSizeSp);
            tvDd.setLineSpacing(0f, 1.44f);
            tvDd.setLetterSpacing(styler.letterSpacing);
            tvDd.setTextColor(isWarning ? textHeavyColor : textColor);
            styler.applyTypeface(tvDd, isWarning ? Typeface.BOLD : Typeface.NORMAL);

            boolean translatingNow = isTranslationActive && isTranslating();
            boolean isError = isTranslationActive && fieldEnabled && isError();
            tvDd.setTextIsSelectable(!translatingNow && !isError);
            tvDd.scrollTo(0, 0);
            Ao3ViewHolder.applyCleanTypography(tvDd);

            if (isStats) {
                String rawStatsValue = origRow.items.isEmpty() ? "" : origRow.items.get(0);
                CharSequence statsSpannable = formatStats(context, rawStatsValue, isTranslationActive, density);
                tvDd.setText(sliceSpannableRange(statsSpannable, spec.ddCharStart, spec.ddCharEnd));
                Ao3ViewHolder.setupTapAndSelection(tvDd, listener);
            } else {
                CharSequence tagSpannable = buildTagListSpannable(
                        origRow, transRow, currentRowSlotStart, isTranslationActive, fieldEnabled, bilingual,
                        tagUnderlineColor, spinnerColor, palette.errorInfo, density, tvDd, holder,
                        spec.ddCharStart, spec.ddCharEnd
                );
                tvDd.setText(sliceSpannableRange(tagSpannable, spec.ddCharStart, spec.ddCharEnd));

                if (isError) {
                    tvDd.setClickable(true);
                    tvDd.setFocusable(true);
                    tvDd.setOnClickListener(v -> {
                        if (listener != null) {
                            listener.onRetryTranslation(Ao3TagsNode.this);
                        }
                    });
                } else if (isTranslationActive && fieldEnabled && !bilingual) {
                    Ao3ViewHolder.setupTapToToggleOriginal(tvDd, listener, () -> {
                        boolean anyShowingOrig = false;
                        for (int i = 0; i < currentRowSlotCount; i++) {
                            if (showingOriginalIndices.contains(currentRowSlotStart + i)) {
                                anyShowingOrig = true;
                                break;
                            }
                        }
                        for (int i = 0; i < currentRowSlotCount; i++) {
                            int slot = currentRowSlotStart + i;
                            if (anyShowingOrig) {
                                showingOriginalIndices.remove(slot);
                            } else {
                                showingOriginalIndices.add(slot);
                            }
                        }
                        CharSequence updated = buildTagListSpannable(
                                origRow, transRow, currentRowSlotStart, isTranslationActive, fieldEnabled, bilingual,
                                tagUnderlineColor, spinnerColor, palette.errorInfo, density, tvDd, holder,
                                spec.ddCharStart, spec.ddCharEnd
                        );
                        tvDd.setText(sliceSpannableRange(updated, spec.ddCharStart, spec.ddCharEnd));
                        if (onTagToggled != null) {
                            onTagToggled.run();
                        }
                    });
                } else {
                    Ao3ViewHolder.setupTapAndSelection(tvDd, listener);
                }
            }

            holder.layoutTagsContainer.addView(tvDd);
        }

        if (showErrorBanner && isTranslationActive && isError()) {
            TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, this, listener);
            LinearLayout.LayoutParams lpErr = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpErr.topMargin = styler.dpToPx(6);
            errorTv.setLayoutParams(lpErr);
            holder.layoutTagsContainer.addView(errorTv);
        }

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        } else {
            holder.stopSpinners();
        }

        Ao3ViewHolder.setupTapAndSelection(holder.layoutTagsContainer, listener);
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);
    }

    @NonNull
    private static CharSequence sliceSpannableRange(@NonNull CharSequence source, int start, int end) {
        if (start <= 0 && end >= source.length()) {
            return source;
        }
        int s = Math.max(0, Math.min(start, source.length()));
        int e = Math.max(s, Math.min(end, source.length()));
        while (e > s && (source.charAt(e - 1) == '\n' || source.charAt(e - 1) == '\r')) {
            e--;
        }
        return source.subSequence(s, e);
    }

    public CharSequence formatStats(@NonNull Context context, String rawStats, boolean isTransActive, float density) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        Matcher matcher = STATS_PAIR_PATTERN.matcher(rawStats);
        List<String[]> pairs = new ArrayList<>();
        while (matcher.find()) {
            pairs.add(new String[]{matcher.group(1).trim(), matcher.group(2).trim()});
        }

        if (pairs.isEmpty()) {
            ssb.append(rawStats);
            return ssb;
        }

        int total = pairs.size();
        for (int i = 0; i < total; i++) {
            String[] pair = pairs.get(i);
            String rawKey = pair[0];
            String value = pair[1];

            String label = isTransActive
                    ? StaticDictionary.translateStatsKey(rawKey, null, context)
                    : rawKey + ":";

            ssb.append(label);
            ssb.append("\u00A0");

            int valStart = ssb.length();
            ssb.append(value);
            int valEnd = ssb.length();

            if ("bookmarks".equalsIgnoreCase(rawKey)) {
                ssb.setSpan(new UnderlineSpan(), valStart, valEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            if (i < total - 1) {
                int spaceStart = ssb.length();
                ssb.append(" ");
                int spaceEnd = ssb.length();
                ssb.setSpan(new ScaleXSpan(2.6f), spaceStart, spaceEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ssb;
    }

    public CharSequence buildTagListSpannable(TagRow origRow, @Nullable TagRow transRow, int rowSlotStart,
                                              boolean isTranslationActive, boolean fieldEnabled, boolean bilingual,
                                              int tagUnderlineColor, int spinnerColor, int errorColor, float density,
                                              @Nullable TextView tvDd, @Nullable Ao3ViewHolder holder,
                                              int sliceStart, int sliceEnd) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int total = origRow.items.size();

        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;

        int spinnerSizePx = (int) (11f * density + 0.5f);
        int spinnerLeftMarginPx = (int) (3f * density + 0.5f);
        int spinnerRightMarginPx = (int) (1f * density + 0.5f);

        for (int i = 0; i < total; i++) {
            int slotIndex = rowSlotStart + i;
            String rawTag = origRow.items.get(i);
            if (rawTag.isEmpty()) continue;

            String trans = (transRow != null && i < transRow.items.size()) ? transRow.items.get(i) : null;
            boolean hasTrans = Ao3Node.Data.hasValidTranslation(trans);
            boolean isSkipped = Ao3Node.Data.isSkipped(trans);
            boolean showOrig = showingOriginalIndices.contains(slotIndex);

            String displayText;
            boolean needsSpinner = false;
            boolean isTagError = isTranslationActive && fieldEnabled && isError() && !hasTrans;

            if (!isTranslationActive || !fieldEnabled || isSkipped) {
                displayText = rawTag;
            } else if (hasTrans) {
                if (bilingual) {
                    displayText = rawTag + " " + trans;
                } else {
                    displayText = showOrig ? rawTag : trans;
                }
            } else if (isTagError) {
                displayText = rawTag;
            } else {
                displayText = rawTag;
                if (isTranslating()) {
                    needsSpinner = true;
                }
            }

            int tagStart = ssb.length();
            ssb.append(displayText);
            int tagTextEnd = ssb.length();

            if (isTagError) {
                ssb.append(" ");
                int iconStart = ssb.length();
                ssb.append(Ao3ErrorWidget.RETRY_ICON);
                int iconEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(errorColor), iconStart, iconEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (needsSpinner) {
                ssb.append("\u2060");
                int spinnerStart = ssb.length();
                ssb.append("\uFFFC");
                int spinnerEnd = ssb.length();

                Ao3Spinner.Drawable spinnerDrawable = new Ao3Spinner.Drawable(spinnerColor, spinnerSizePx);
                if (tvDd != null) {
                    spinnerDrawable.setCallback(new Drawable.Callback() {
                        @Override
                        public void invalidateDrawable(@NonNull Drawable who) {
                            tvDd.invalidate();
                        }

                        @Override
                        public void scheduleDrawable(@NonNull Drawable who, @NonNull Runnable what, long when) {
                            tvDd.postDelayed(what, when);
                        }

                        @Override
                        public void unscheduleDrawable(@NonNull Drawable who, @NonNull Runnable what) {
                            tvDd.removeCallbacks(what);
                        }
                    });
                }
                if (holder != null && spinnerStart >= sliceStart && spinnerEnd <= sliceEnd) {
                    holder.registerSpinner(spinnerDrawable, tvDd);
                }

                ssb.setSpan(new Ao3Spinner.Span(spinnerDrawable, spinnerLeftMarginPx, spinnerRightMarginPx),
                        spinnerStart, spinnerEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            ssb.setSpan(new DottedUnderlineSpan(tvDd, tagUnderlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                    tagStart, tagTextEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            if (i < total - 1) {
                ssb.append(",");
                int spaceStart = ssb.length();
                ssb.append(" ");
                int spaceEnd = ssb.length();
                ssb.setSpan(new ScaleXSpan(2.6f), spaceStart, spaceEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ssb;
    }

    // =========================================================================
    // TagRow 数据结构
    // =========================================================================
    public static class TagRow {
        public final String rowKey;
        public String dtTitle;
        public final List<String> items;

        public TagRow(@NonNull String rowKey, @NonNull String dtTitle, @NonNull List<String> items) {
            this.rowKey = rowKey;
            this.dtTitle = dtTitle;
            this.items = items;
        }

        public TagRow copySkeleton(@NonNull String translatedDtTitle, @NonNull String targetLanguage) {
            if ("stats".equalsIgnoreCase(rowKey.trim())) {
                return new TagRow(rowKey, translatedDtTitle, new ArrayList<>(items));
            }
            if (StaticDictionary.isFixedInfoRow(rowKey)) {
                List<String> translatedItems = new ArrayList<>(items.size());
                for (String item : items) {
                    translatedItems.add(StaticDictionary.translateTagItem(rowKey, item, targetLanguage, null));
                }
                return new TagRow(rowKey, translatedDtTitle, translatedItems);
            }
            List<String> nullItems = new ArrayList<>(Collections.nCopies(items.size(), null));
            return new TagRow(rowKey, translatedDtTitle, nullItems);
        }
    }

    // =========================================================================
    // Ao3TagsNode.Data 专属数据模型
    // =========================================================================
    public static class Data extends Ao3Node.Data {

        public final List<TagRow> rows = new ArrayList<>();

        public Data(@NonNull String language, @Nullable Map<String, String> tagsMap) {
            super(language);
            if (tagsMap != null) {
                for (Map.Entry<String, String> entry : tagsMap.entrySet()) {
                    String rawKey = entry.getKey();
                    String rawVal = entry.getValue();
                    if (rawVal == null || rawVal.trim().isEmpty()) continue;

                    String dtTitle = StaticDictionary.formatDtLabel(rawKey, language, null);
                    List<String> items = new ArrayList<>();
                    if ("stats".equalsIgnoreCase(rawKey.trim())) {
                        items.add(rawVal.trim());
                    } else {
                        String[] split = rawVal.split(",\\s*");
                        for (String s : split) {
                            if (!s.trim().isEmpty()) items.add(s.trim());
                        }
                    }
                    rows.add(new TagRow(rawKey, dtTitle, items));
                }
            }
        }

        private Data(@NonNull String language) {
            super(language);
        }

        @NonNull
        @Override
        public Ao3TagsNode.Data createTranslationSkeleton(@NonNull String targetLanguage) {
            Ao3TagsNode.Data skeleton = new Ao3TagsNode.Data(targetLanguage);
            for (TagRow row : rows) {
                String translatedDt = StaticDictionary.formatDtLabel(row.rowKey, targetLanguage, null);
                skeleton.rows.add(row.copySkeleton(translatedDt, targetLanguage));
            }
            return skeleton;
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (other instanceof Ao3TagsNode.Data) {
                Ao3TagsNode.Data o = (Ao3TagsNode.Data) other;
                int rCount = Math.min(rows.size(), o.rows.size());
                for (int r = 0; r < rCount; r++) {
                    TagRow thisRow = rows.get(r);
                    TagRow otherRow = o.rows.get(r);
                    thisRow.dtTitle = otherRow.dtTitle;
                    int iCount = Math.min(thisRow.items.size(), otherRow.items.size());
                    for (int i = 0; i < iCount; i++) {
                        String val = otherRow.items.get(i);
                        if (val != null) {
                            thisRow.items.set(i, val);
                        }
                    }
                }
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            List<String> list = new ArrayList<>();
            Ao3TagsNode.Data otherData = (other instanceof Ao3TagsNode.Data) ? (Ao3TagsNode.Data) other : null;

            for (int r = 0; r < rows.size(); r++) {
                TagRow row = rows.get(r);
                if (StaticDictionary.isFixedInfoRow(row.rowKey)) {
                    continue; // 固定信息（分级、警告、分类、语言、统计数据）通过骨架静态翻译，不进入翻译调度
                }
                TagRow otherRow = (otherData != null && r < otherData.rows.size()) ? otherData.rows.get(r) : null;
                for (int i = 0; i < row.items.size(); i++) {
                    String origText = row.items.get(i);
                    if (otherRow != null && i < otherRow.items.size() && isResolved(otherRow.items.get(i))) {
                        list.add(null); // 保留槽位对齐
                    } else {
                        list.add(origText);
                    }
                }
            }
            return list;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            int slot = 0;
            for (int r = 0; r < rows.size(); r++) {
                TagRow row = rows.get(r);
                if (StaticDictionary.isFixedInfoRow(row.rowKey)) {
                    continue;
                }
                for (int i = 0; i < row.items.size(); i++) {
                    if (slot < results.size()) {
                        String res = results.get(slot);
                        if (res != null) {
                            row.items.set(i, res);
                        }
                    }
                    slot++;
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex < 0) return;
            int offset = 0;
            for (TagRow row : rows) {
                if (StaticDictionary.isFixedInfoRow(row.rowKey)) {
                    continue;
                }
                int local = globalIndex - offset;
                if (local >= 0 && local < row.items.size()) {
                    row.items.set(local, text);
                    return;
                }
                offset += row.items.size();
            }
        }

        @Override
        public boolean isFullyTranslated() {
            io.github.lecret4.zreader.settings.SettingManager sm = io.github.lecret4.zreader.util.AppServices.getSettingManager();
            for (TagRow row : rows) {
                if ("stats".equalsIgnoreCase(row.rowKey.trim())) {
                    continue;
                }
                String partId = mapRowKeyToSettingPartId(row.rowKey);
                if (sm != null && partId != null && !io.github.lecret4.zreader.util.TranslationUtils.isPartEnabled(sm, SettingContext.global(), partId)) {
                    continue;
                }
                for (String item : row.items) {
                    if (!isResolved(item)) return false;
                }
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (TagRow row : rows) {
                if (row.dtTitle != null) return false;
                for (String item : row.items) {
                    if (item != null) return false;
                }
            }
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            if (rows.isEmpty()) return false;
            for (TagRow row : rows) {
                if (row.dtTitle == null) return false;
                if (StaticDictionary.isFixedInfoRow(row.rowKey)) {
                    for (String item : row.items) {
                        if (item == null) return false;
                    }
                }
            }
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            for (TagRow row : rows) {
                if (StaticDictionary.isFixedInfoRow(row.rowKey)) {
                    continue;
                }
                for (String item : row.items) {
                    if (item != null) return false;
                }
            }
            return true;
        }
    }

    public static class Ao3TagsViewHolder extends Ao3ViewHolder {
        public final View layoutCardInner;
        public final LinearLayout layoutTagsContainer;

        public Ao3TagsViewHolder(@NonNull View itemView) {
            super(itemView);
            layoutCardInner = itemView.findViewById(R.id.layout_tags_card_inner);
            layoutTagsContainer = itemView.findViewById(R.id.layout_tags_container);
        }
    }
}
