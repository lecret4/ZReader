package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.adapter.ReaderChapterAdapter;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.font.FontOption;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;


/**
 * 效果实时预览模板 (对应 ViewType.EFFECT_PREVIEW)
 * 仅负责渲染预览框本身（背景色、正文文字色、字号、行距与段距），
 * 外层大卡片与置顶交互由页面容器统一承载，避免内外两层卡片重复嵌套。
 */
public class EffectPreviewViewTemplate extends ViewTemplate {

    @StringRes
    private final int sampleTextRes;

    public EffectPreviewViewTemplate(@StringRes int sampleTextRes) {
        this.sampleTextRes = sampleTextRes != 0 ? sampleTextRes : R.string.settings_preview_sample;
    }

    public EffectPreviewViewTemplate() {
        this(R.string.settings_preview_sample);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.EFFECT_PREVIEW;
    }

    @StringRes
    public int getSampleTextRes() {
        return sampleTextRes;
    }

    public String getSampleText(@Nullable Context context) {
        return context != null ? context.getString(sampleTextRes) : "";
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        MaterialCardView card = new MaterialCardView(context);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        );
        card.setLayoutParams(cardParams);
        card.setRadius(10 * density);
        card.setCardElevation(0f);
        card.setStrokeWidth((int) (1 * density));
        card.setStrokeColor(Color.parseColor("#CBD5E1"));
        card.setCardBackgroundColor(Color.parseColor("#FAF6EC"));
        card.setTag("preview_card");

        FrameLayout frame = new FrameLayout(context);
        frame.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        ImageView ivBg = new ImageView(context);
        ivBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivBg.setVisibility(View.GONE);
        ivBg.setTag("preview_bg_image");
        ivBg.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        frame.addView(ivBg);

        View overlay = new View(context);
        overlay.setVisibility(View.GONE);
        overlay.setTag("preview_bg_overlay");
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        frame.addView(overlay);

        TextView tvPreview = new TextView(context);
        tvPreview.setText(sampleTextRes);
        tvPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvPreview.setTextColor(Color.parseColor("#2D241E"));
        tvPreview.setLineSpacing(0, 1.5f);
        int padH = (int) (22 * density);
        int padTop = (int) (16 * density);
        tvPreview.setPadding(padH, padTop, padH, 0);
        tvPreview.setTag("preview_content");
        tvPreview.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        frame.addView(tvPreview);
        card.addView(frame);

        return card;
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || !(value instanceof LevelSettings)) return;
        LevelSettings settings = (LevelSettings) value;
        MaterialCardView card = view.findViewWithTag("preview_card");
        if (card == null && view instanceof MaterialCardView) {
            card = (MaterialCardView) view;
        }
        TextView tvPreview = view.findViewWithTag("preview_content");
        ImageView ivBg = view.findViewWithTag("preview_bg_image");
        View overlay = view.findViewWithTag("preview_bg_overlay");

        io.github.lecret4.zreader.settings.model.ThemeSetting theme = settings.get(SettingKey.READER_THEME, io.github.lecret4.zreader.settings.model.ThemeSetting.class, io.github.lecret4.zreader.settings.model.ThemeSetting.createDefaultReaderTheme());
        io.github.lecret4.zreader.theme.ThemePalette palette = (theme != null) ? theme.toThemePalette() : io.github.lecret4.zreader.theme.ThemePalette.getDefaultReader();
        int bgColor = palette.primaryBg;
        int textColor = palette.primaryText;

        if (card != null) {
            card.setCardBackgroundColor(bgColor);
            ThemePalette appPalette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();
            card.setStrokeColor(appPalette.divider);
        }
        bindPreviewBackground(ivBg, overlay, settings, bgColor);
        if (tvPreview != null) {
            bindPreviewContent(tvPreview, settings, textColor, getSampleText(view.getContext()));
        }
    }

    /**
     * 将“正文显示”中的自定义背景图片与遮罩透明度绑定到预览视图。
     */
    public static void bindPreviewBackground(@Nullable ImageView ivBg,
                                             @Nullable View overlayView,
                                             @NonNull LevelSettings settings,
                                             int paperBgColor) {
        if (ivBg == null) {
            if (overlayView != null) overlayView.setVisibility(View.GONE);
            return;
        }
        String bgFile = settings.get(SettingKey.READER_BG_IMAGE, String.class, "");
        String trimmed = bgFile != null ? bgFile.trim() : "";
        ivBg.setTag(R.id.tag_bound_value, trimmed);

        if (!ReaderBackgroundManager.hasBackground(trimmed)) {
            ivBg.setImageDrawable(null);
            ivBg.setVisibility(View.GONE);
            if (overlayView != null) overlayView.setVisibility(View.GONE);
            return;
        }

        int alphaPercent = Math.max(0, Math.min(90, settings.get(SettingKey.READER_BG_OVERLAY_ALPHA, Integer.class, 0)));
        int alphaByte = Math.round(alphaPercent * 255.0f / 100.0f);
        if (overlayView != null) {
            overlayView.setBackgroundColor(ColorUtils.setAlphaComponent(paperBgColor, alphaByte));
            overlayView.setVisibility(alphaByte > 0 ? View.VISIBLE : View.GONE);
        }

        ReaderBackgroundManager bgManager = ReaderBackgroundManager.getInstance(ivBg.getContext());
        ReaderBackgroundManager.LoadedBackground cached = bgManager.getCachedBackground(trimmed, 720, 480);
        if (cached != null) {
            ivBg.setImageBitmap(cached.bitmap);
            ivBg.setVisibility(View.VISIBLE);
            return;
        }

        bgManager.loadBackgroundAsync(trimmed, 720, 480, loaded -> {
            Object currentBound = ivBg.getTag(R.id.tag_bound_value);
            if (!(currentBound instanceof String) || !trimmed.equals(currentBound)) {
                return;
            }
            if (loaded != null) {
                ivBg.setImageBitmap(loaded.bitmap);
                ivBg.setVisibility(View.VISIBLE);
            } else {
                ivBg.setImageDrawable(null);
                ivBg.setVisibility(View.GONE);
                if (overlayView != null) overlayView.setVisibility(View.GONE);
            }
        });
    }

    /**
     * 将“正文显示”排版配置（边距、字体、字号、间距、段首缩进等）统一绑定到预览文本框。
     */
    public static void bindPreviewContent(@NonNull TextView tvPreview,
                                          @NonNull LevelSettings settings,
                                          int textColor,
                                          @NonNull String sampleText) {
        float density = tvPreview.getContext().getResources().getDisplayMetrics().density;
        int hMargin = settings.get(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.class, 22);
        int padH = (int) (hMargin * density);
        int padTop = (int) (16 * density);
        tvPreview.setPadding(padH, padTop, padH, 0);

        tvPreview.setTextColor(textColor);
        String fontId = settings.get(SettingKey.FONT_FAMILY, String.class, FontOption.ID_SYSTEM);
        float fontWeight = CustomFontManager.clampFontWeight(
                settings.get(SettingKey.FONT_WEIGHT, Float.class, CustomFontManager.FONT_WEIGHT_DEFAULT));
        CustomFontManager.ResolvedFont resolvedFont =
                CustomFontManager.resolveFont(tvPreview.getContext(), fontId, fontWeight);
        tvPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.get(SettingKey.FONT_SIZE, Float.class, 14.0f));
        CustomFontManager.applyFont(
                tvPreview, resolvedFont.typeface, Typeface.NORMAL, fontWeight, resolvedFont.weightAppliedNatively);
        tvPreview.setLineSpacing(0, settings.get(SettingKey.LINE_SPACING, Float.class, 1.6f));
        tvPreview.setLetterSpacing(settings.get(SettingKey.LETTER_SPACING, Float.class, 0.03f));

        int paraIndent = Math.max(0, settings.get(SettingKey.PARAGRAPH_INDENT, Integer.class, 0));
        CharSequence indentedText = Ao3TypographyStyler.applyParagraphIndent(sampleText, paraIndent);

        int paraSpacing = settings.get(SettingKey.PARAGRAPH_SPACING, Integer.class, 16);
        if (paraSpacing > 0 && indentedText.length() > 0) {
            int spacingPx = (int) (paraSpacing * density);
            SpannableString spannable = new SpannableString(indentedText);
            spannable.setSpan(
                    new ReaderChapterAdapter.ParagraphSpacingSpan(spacingPx),
                    0,
                    spannable.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            );
            tvPreview.setText(spannable);
        } else {
            tvPreview.setText(indentedText);
        }
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        View previewView = targetView.findViewWithTag("preview_content");
        if (previewView instanceof TextView) {
            ((TextView) previewView).setText(sampleTextRes);
        }
    }

    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        MaterialCardView card = view.findViewWithTag("preview_card");
        if (card == null && view instanceof MaterialCardView) {
            card = (MaterialCardView) view;
        }
        if (card != null) {
            card.setStrokeColor(palette.divider);
        }
    }
}
