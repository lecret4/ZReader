package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.dialog.AdvancedColorPickerDialog;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeType;

import java.util.Locale;
import java.util.Objects;

/**
 * 主题配色模板 (对应 ViewType.THEME_PALETTE)
 * 完整复现 v4.4 精美前端样式：
 * 1. 5 个预设调色盘卡片 (羊皮纸、纯白、暗夜、青草、自定义)；
 * 2. 自定义主题核心主要配色微调 (背景色、文字色、控制栏/顶栏色、卡片色)；
 * 3. 折叠式次要配色深度微调 (次要文字、分割线、高亮强调、浮层容器、底栏底色)；
 * 4. 完美融合深色暗夜模式与多级设置体系。
 */
public class ThemePaletteViewTemplate extends ViewTemplate {

    @androidx.annotation.StringRes private final int titleRes;
    @androidx.annotation.StringRes private final int subtitleRes;
    private final boolean isAppTheme;

    private boolean isSecondaryExpanded = false;

    public ThemePaletteViewTemplate(@androidx.annotation.StringRes int titleRes, @androidx.annotation.StringRes int subtitleRes, boolean isAppTheme) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.isAppTheme = isAppTheme;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.THEME_PALETTE;
    }

    @androidx.annotation.StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @androidx.annotation.StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public boolean isAppTheme() {
        return isAppTheme;
    }

    public boolean isHomeTheme() {
        return isAppTheme;
    }

    public boolean isSecondaryExpanded() {
        return isSecondaryExpanded;
    }

    public void setSecondaryExpanded(boolean secondaryExpanded) {
        this.isSecondaryExpanded = secondaryExpanded;
    }

    public void setSecondaryExpanded(View rootView, boolean secondaryExpanded) {
        this.isSecondaryExpanded = secondaryExpanded;
        if (rootView != null) {
            View secondaryArea = rootView.findViewWithTag("layout_secondary_colors_area");
            TextView tvToggle = rootView.findViewWithTag("tv_toggle_secondary");
            ImageView ivArrow = rootView.findViewWithTag("iv_arrow_secondary");
            if (secondaryArea != null) {
                secondaryArea.setVisibility(secondaryExpanded ? View.VISIBLE : View.GONE);
            }
            if (tvToggle != null) {
                tvToggle.setText(secondaryExpanded ? R.string.settings_theme_collapse_secondary : R.string.settings_theme_expand_secondary);
            }
            if (ivArrow != null) {
                ivArrow.setRotation(secondaryExpanded ? 270f : 90f);
            }
        }
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootParams.topMargin = (int) (14 * density);
        root.setLayoutParams(rootParams);

        // 1. 标题与重置按钮行
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView tvTitle = new TextView(context);
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTag("title");
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        tvTitle.setLayoutParams(titleParams);
        titleRow.addView(tvTitle);

        ImageView btnReset = new ImageView(context);
        int resetSize = (int) (24 * density);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(resetSize, resetSize);
        resetParams.setMarginStart((int) (6 * density));
        btnReset.setLayoutParams(resetParams);
        btnReset.setPadding((int) (3 * density), (int) (3 * density), (int) (3 * density), (int) (3 * density));
        btnReset.setImageResource(R.drawable.ic_restore);
        btnReset.setBackgroundResource(android.R.drawable.list_selector_background);
        btnReset.setVisibility(View.GONE);
        btnReset.setTag("reset");
        titleRow.addView(btnReset);

        root.addView(titleRow);

        if (subtitleRes != 0) {
            TextView tvSub = new TextView(context);
            tvSub.setText(subtitleRes);
            tvSub.setTextSize(11f);
            tvSub.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvSub.setTag("subtitle");
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            subParams.topMargin = (int) (2 * density);
            tvSub.setLayoutParams(subParams);
            root.addView(tvSub);
        }

        // 2. 5 个预设色块卡片
        LinearLayout swatchesRow = new LinearLayout(context);
        swatchesRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchesRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams swatchesParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (52 * density)
        );
        swatchesParams.topMargin = (int) (12 * density);
        swatchesRow.setLayoutParams(swatchesParams);
        swatchesRow.setTag("swatches_container");

        MaterialCardView swatchParchment = createPresetCard(context, density, R.string.theme_parchment, 0xFFFAF6EC, 0xFF2D241E, "swatch_parchment");
        MaterialCardView swatchWhite = createPresetCard(context, density, R.string.theme_white, 0xFFFFFFFF, 0xFF2563EB, "swatch_white");
        MaterialCardView swatchNight = createPresetCard(context, density, R.string.theme_night, 0xFF14171C, 0xFF58A6FF, "swatch_night");
        MaterialCardView swatchGreen = createPresetCard(context, density, R.string.theme_green, 0xFFEBF3EB, 0xFF1A3D2B, "swatch_green");
        MaterialCardView swatchCustom = createPresetCard(context, density, R.string.theme_custom, 0xFFFFFFFF, 0xFF111827, "swatch_custom");

        swatchesRow.addView(swatchParchment);
        swatchesRow.addView(swatchWhite);
        swatchesRow.addView(swatchNight);
        swatchesRow.addView(swatchGreen);
        swatchesRow.addView(swatchCustom);
        root.addView(swatchesRow);

        // 3. 自定义色彩微调区卡片式容器
        LinearLayout customContainer = new LinearLayout(context);
        customContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams customParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        customParams.topMargin = (int) (12 * density);
        customContainer.setLayoutParams(customParams);
        customContainer.setPadding((int) (12 * density), (int) (12 * density), (int) (12 * density), (int) (12 * density));
        customContainer.setTag("layout_custom_colors_container");

        GradientDrawable containerBg = new GradientDrawable();
        containerBg.setCornerRadius(8 * density);
        containerBg.setColor(palette.surfaceBg);
        containerBg.setStroke((int) (1 * density), palette.divider);
        customContainer.setBackground(containerBg);

        // 3.1 主要配色小标题
        TextView tvPrimarySectionTitle = new TextView(context);
        tvPrimarySectionTitle.setText(isAppTheme ? R.string.settings_theme_custom_app_section : R.string.settings_theme_custom_reader_section);
        tvPrimarySectionTitle.setTextSize(12f);
        tvPrimarySectionTitle.setTypeface(null, Typeface.BOLD);
        tvPrimarySectionTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvPrimarySectionTitle.setTag("custom_section_title");
        customContainer.addView(tvPrimarySectionTitle);

        // 3.2 核心配色行：背景颜色、文字颜色、控制栏底色（App主题增加卡片底色）
        LinearLayout primaryRow = new LinearLayout(context);
        primaryRow.setOrientation(LinearLayout.HORIZONTAL);
        primaryRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams primaryParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        primaryParams.topMargin = (int) (10 * density);
        primaryRow.setLayoutParams(primaryParams);

        View btnBg = createColorItem(context, density, R.string.settings_theme_color_bg, 28, "btn_pick_bg", "circle_bg", "hex_bg");
        View btnText = createColorItem(context, density, R.string.settings_theme_color_text, 28, "btn_pick_text", "circle_text", "hex_text");
        View btnBar = createColorItem(context, density, isAppTheme ? R.string.settings_theme_color_top_bar : R.string.settings_theme_color_control_bar, 28, "btn_pick_bar", "circle_bar", "hex_bar");

        primaryRow.addView(btnBg);
        primaryRow.addView(btnText);
        primaryRow.addView(btnBar);

        if (isAppTheme) {
            View btnCard = createColorItem(context, density, R.string.settings_theme_color_card, 28, "btn_pick_card", "circle_card", "hex_card");
            primaryRow.addView(btnCard);
        }
        customContainer.addView(primaryRow);

        // 3.3 展开/收起次要配色微调按钮
        LinearLayout btnToggleSecondary = new LinearLayout(context);
        btnToggleSecondary.setOrientation(LinearLayout.HORIZONTAL);
        btnToggleSecondary.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        toggleParams.topMargin = (int) (10 * density);
        btnToggleSecondary.setLayoutParams(toggleParams);
        btnToggleSecondary.setPadding(0, (int) (6 * density), 0, (int) (4 * density));
        btnToggleSecondary.setClickable(true);
        btnToggleSecondary.setFocusable(true);
        btnToggleSecondary.setBackgroundResource(android.R.drawable.list_selector_background);
        btnToggleSecondary.setTag("btn_toggle_secondary");

        TextView tvToggle = new TextView(context);
        tvToggle.setText(isSecondaryExpanded ? R.string.settings_theme_collapse_secondary : R.string.settings_theme_expand_secondary);
        tvToggle.setTextSize(11f);
        tvToggle.setTextColor(palette.textSecondary);
        tvToggle.setTag("tv_toggle_secondary");
        btnToggleSecondary.addView(tvToggle);

        ImageView ivArrow = new ImageView(context);
        int arrowSize = (int) (14 * density);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(arrowSize, arrowSize);
        arrowParams.setMarginStart((int) (4 * density));
        ivArrow.setLayoutParams(arrowParams);
        ivArrow.setImageResource(R.drawable.ic_chevron_right);
        ivArrow.setRotation(isSecondaryExpanded ? 270f : 90f);
        ivArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        ivArrow.setTag("iv_arrow_secondary");
        btnToggleSecondary.addView(ivArrow);

        customContainer.addView(btnToggleSecondary);

        // 3.4 折叠式次要配色微调区域 (次要文字、分割线、高亮强调、浮层容器、底栏底色)
        LinearLayout secondaryArea = new LinearLayout(context);
        secondaryArea.setOrientation(LinearLayout.VERTICAL);
        secondaryArea.setVisibility(isSecondaryExpanded ? View.VISIBLE : View.GONE);
        secondaryArea.setTag("layout_secondary_colors_area");
        LinearLayout.LayoutParams secAreaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        secAreaParams.topMargin = (int) (6 * density);
        secondaryArea.setLayoutParams(secAreaParams);

        View dividerSec = new View(context);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (1 * density)
        );
        divParams.bottomMargin = (int) (8 * density);
        dividerSec.setLayoutParams(divParams);
        dividerSec.setBackgroundColor(palette.divider);
        dividerSec.setTag("divider_secondary");
        secondaryArea.addView(dividerSec);

        TextView tvSecNote = new TextView(context);
        tvSecNote.setText(R.string.settings_theme_secondary_note);
        tvSecNote.setTextSize(10f);
        tvSecNote.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvSecNote.setTag("tv_sec_note");
        secondaryArea.addView(tvSecNote);

        // 次要配色第 1 行：次要文字、分割线条、高亮强调
        LinearLayout secRow1 = new LinearLayout(context);
        secRow1.setOrientation(LinearLayout.HORIZONTAL);
        secRow1.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams secRow1Params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        secRow1Params.topMargin = (int) (8 * density);
        secRow1.setLayoutParams(secRow1Params);

        View btnTextSub = createColorItem(context, density, R.string.settings_theme_color_text_sub, 24, "btn_pick_text_sub", "circle_text_sub", "hex_text_sub");
        View btnDivider = createColorItem(context, density, R.string.settings_theme_color_divider, 24, "btn_pick_divider", "circle_divider", "hex_divider");
        View btnAccent = createColorItem(context, density, R.string.settings_theme_color_accent, 24, "btn_pick_accent", "circle_accent", "hex_accent");
        secRow1.addView(btnTextSub);
        secRow1.addView(btnDivider);
        secRow1.addView(btnAccent);
        secondaryArea.addView(secRow1);

        // 次要配色第 2 行：浮层容器、底栏底色、报错信息
        LinearLayout secRow2 = new LinearLayout(context);
        secRow2.setOrientation(LinearLayout.HORIZONTAL);
        secRow2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams secRow2Params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        secRow2Params.topMargin = (int) (8 * density);
        secRow2.setLayoutParams(secRow2Params);

        View btnSurface = createColorItem(context, density, R.string.settings_theme_color_surface, 24, "btn_pick_surface", "circle_surface", "hex_surface");
        View btnNavBar = createColorItem(context, density, R.string.settings_theme_color_nav_bar, 24, "btn_pick_nav_bar", "circle_nav_bar", "hex_nav_bar");
        View btnErrorInfo = createColorItem(context, density, R.string.settings_theme_color_error_info, 24, "btn_pick_error_info", "circle_error_info", "hex_error_info");
        secRow2.addView(btnSurface);
        secRow2.addView(btnNavBar);
        secRow2.addView(btnErrorInfo);
        secondaryArea.addView(secRow2);

        customContainer.addView(secondaryArea);
        root.addView(customContainer);

        // 展开/收起监听
        btnToggleSecondary.setOnClickListener(v -> {
            boolean willExpand = (secondaryArea.getVisibility() != View.VISIBLE);
            isSecondaryExpanded = willExpand;
            secondaryArea.setVisibility(willExpand ? View.VISIBLE : View.GONE);
            tvToggle.setText(willExpand ? R.string.settings_theme_collapse_secondary : R.string.settings_theme_expand_secondary);
            ivArrow.setRotation(willExpand ? 270f : 90f);
        });

        applyTheme(root, palette);

        return root;
    }

    private MaterialCardView createPresetCard(Context context, float density, @androidx.annotation.StringRes int labelRes, int defaultBg, int defaultTextColor, String tag) {
        MaterialCardView card = new MaterialCardView(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
        lp.setMarginStart((int) (3 * density));
        lp.setMarginEnd((int) (3 * density));
        card.setLayoutParams(lp);
        card.setRadius(8 * density);
        card.setCardElevation(1 * density);
        card.setStrokeWidth((int) (1 * density));
        card.setStrokeColor(Color.parseColor("#CBD5E1"));
        card.setCardBackgroundColor(defaultBg);
        card.setTag(tag);
        card.setClickable(true);
        card.setFocusable(true);

        TextView tv = new TextView(context);
        tv.setText(labelRes);
        tv.setTextSize(12f);
        tv.setMaxLines(1);
        int padH = (int) (3 * density);
        tv.setPadding(padH, 0, padH, 0);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tv, 9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(defaultTextColor);
        tv.setTag("label");
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));
        card.addView(tv);
        return card;
    }

    private View createColorItem(Context context, float density, @androidx.annotation.StringRes int labelRes, int circleSizeDp, String btnTag, String circleTag, String hexTag) {
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        col.setLayoutParams(lp);
        col.setTag(btnTag);
        col.setBackgroundResource(android.R.drawable.list_selector_background);
        col.setClickable(true);
        col.setFocusable(true);
        int pad = (int) (4 * density);
        col.setPadding(pad, pad, pad, pad);

        View circle = new View(context);
        int circleSize = (int) (circleSizeDp * density);
        LinearLayout.LayoutParams circleLp = new LinearLayout.LayoutParams(circleSize, circleSize);
        circle.setLayoutParams(circleLp);
        circle.setBackgroundResource(R.drawable.bg_color_circle);
        circle.setTag(circleTag);
        col.addView(circle);

        TextView tvLabel = new TextView(context);
        tvLabel.setText(labelRes);
        tvLabel.setTextSize(11f);
        tvLabel.setGravity(Gravity.CENTER);
        tvLabel.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvLabel.setTag("item_label");
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        labelLp.topMargin = (int) (4 * density);
        tvLabel.setLayoutParams(labelLp);
        col.addView(tvLabel);

        TextView tvHex = new TextView(context);
        tvHex.setText("#FFFFFF");
        tvHex.setTextSize(10f);
        tvHex.setGravity(Gravity.CENTER);
        tvHex.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvHex.setTag(hexTag);
        LinearLayout.LayoutParams hexLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tvHex.setLayoutParams(hexLp);
        col.addView(tvHex);

        return col;
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        ThemeSetting setting;
        if (value instanceof ThemeSetting) {
            setting = (ThemeSetting) value;
        } else if (value instanceof ThemeType) {
            ThemeType tt = (ThemeType) value;
            setting = isAppTheme ? ThemeSetting.createDefaultAppTheme().withThemeType(tt) : ThemeSetting.createDefaultReaderTheme().withThemeType(tt);
        } else {
            return;
        }

        view.setTag(R.id.tag_prompt_value, setting);
        ThemeType theme = setting.getThemeType();
        ThemePalette activePalette = setting.toThemePalette();
        ThemePalette currentAppPalette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();

        // 1. 高亮选中的预设卡片
        updatePresetCardState(view.findViewWithTag("swatch_parchment"), theme == ThemeType.PARCHMENT, currentAppPalette);
        updatePresetCardState(view.findViewWithTag("swatch_white"), theme == ThemeType.WHITE, currentAppPalette);
        updatePresetCardState(view.findViewWithTag("swatch_night"), theme == ThemeType.NIGHT, currentAppPalette);
        updatePresetCardState(view.findViewWithTag("swatch_green"), theme == ThemeType.GREEN, currentAppPalette);
        updatePresetCardState(view.findViewWithTag("swatch_custom"), theme == ThemeType.CUSTOM, currentAppPalette);

        int displayBg = (theme == ThemeType.CUSTOM) ? setting.getCustomBgColor() : activePalette.primaryBg;
        int displayText = (theme == ThemeType.CUSTOM) ? setting.getCustomTextColor() : activePalette.primaryText;
        int displayBar = (theme == ThemeType.CUSTOM) ? setting.getCustomBarColor() : activePalette.barBg;
        int displayCard = (theme == ThemeType.CUSTOM) ? setting.getCustomCardColor() : activePalette.cardBg;

        // 自定义色块预览卡片同步色彩
        MaterialCardView swatchCustom = view.findViewWithTag("swatch_custom");
        if (swatchCustom != null) {
            swatchCustom.setCardBackgroundColor(displayBg);
            TextView tvCustomLabel = swatchCustom.findViewWithTag("label");
            if (tvCustomLabel != null) {
                tvCustomLabel.setTextColor(displayText);
            }
        }

        // 2. 更新主要配色微调圆圈与 Hex 文本 (预设模式下展示该预设的色值)
        updateColorPreview(view, "circle_bg", "hex_bg", displayBg);
        updateColorPreview(view, "circle_text", "hex_text", displayText);
        updateColorPreview(view, "circle_bar", "hex_bar", displayBar);
        if (isAppTheme) {
            updateColorPreview(view, "circle_card", "hex_card", displayCard);
        }

        // 3. 更新次要配色微调圆圈与 Hex 文本
        updateColorPreview(view, "circle_text_sub", "hex_text_sub", activePalette.textSecondary);
        updateColorPreview(view, "circle_divider", "hex_divider", activePalette.divider);
        updateColorPreview(view, "circle_accent", "hex_accent", activePalette.accent);
        updateColorPreview(view, "circle_surface", "hex_surface", activePalette.surfaceBg);
        updateColorPreview(view, "circle_nav_bar", "hex_nav_bar", activePalette.navBarBg);
        updateColorPreview(view, "circle_error_info", "hex_error_info", activePalette.errorInfo);
    }

    private void updatePresetCardState(@Nullable MaterialCardView card, boolean isSelected, ThemePalette palette) {
        if (card == null || palette == null) return;
        float density = card.getContext().getResources().getDisplayMetrics().density;
        if (isSelected) {
            card.setStrokeWidth((int) (2.5f * density));
            card.setStrokeColor(palette.accent);
            card.setCardElevation(3 * density);
        } else {
            card.setStrokeWidth((int) (1 * density));
            card.setStrokeColor(palette.divider);
            card.setCardElevation(1 * density);
        }
    }

    private void updateColorPreview(View root, String circleTag, String hexTag, int color) {
        View circle = root.findViewWithTag(circleTag);
        if (circle != null) {
            circle.setBackgroundTintList(ColorStateList.valueOf(color));
        }
        TextView tvHex = root.findViewWithTag(hexTag);
        if (tvHex != null) {
            String hex = String.format(Locale.US, "#%06X", (0xFFFFFF & color));
            tvHex.setText(hex);
        }
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;

        // 点击 5 套预设
        setupPresetClick(view, "swatch_parchment", ThemeType.PARCHMENT, listener);
        setupPresetClick(view, "swatch_white", ThemeType.WHITE, listener);
        setupPresetClick(view, "swatch_night", ThemeType.NIGHT, listener);
        setupPresetClick(view, "swatch_green", ThemeType.GREEN, listener);
        setupPresetClick(view, "swatch_custom", ThemeType.CUSTOM, listener);

        // 点击各个颜色微调 (唤起色盘)
        setupColorPickerClick(view, "btn_pick_bg", R.string.settings_theme_pick_bg, 0, AdvancedColorPickerDialog.TYPE_BACKGROUND, listener);
        setupColorPickerClick(view, "btn_pick_text", R.string.settings_theme_pick_text, 1, AdvancedColorPickerDialog.TYPE_TEXT, listener);
        setupColorPickerClick(view, "btn_pick_bar", isAppTheme ? R.string.settings_theme_pick_top_bar : R.string.settings_theme_pick_control_bar, 2, AdvancedColorPickerDialog.TYPE_BAR, listener);
        if (isAppTheme) {
            setupColorPickerClick(view, "btn_pick_card", R.string.settings_theme_pick_card, 3, AdvancedColorPickerDialog.TYPE_BACKGROUND, listener);
        }
        setupColorPickerClick(view, "btn_pick_text_sub", R.string.settings_theme_pick_text_sub, 4, AdvancedColorPickerDialog.TYPE_TEXT, listener);
        setupColorPickerClick(view, "btn_pick_divider", R.string.settings_theme_pick_divider, 5, AdvancedColorPickerDialog.TYPE_BAR, listener);
        setupColorPickerClick(view, "btn_pick_accent", R.string.settings_theme_pick_accent, 6, AdvancedColorPickerDialog.TYPE_BAR, listener);
        setupColorPickerClick(view, "btn_pick_surface", R.string.settings_theme_pick_surface, 7, AdvancedColorPickerDialog.TYPE_BACKGROUND, listener);
        setupColorPickerClick(view, "btn_pick_nav_bar", R.string.settings_theme_pick_nav_bar, 8, AdvancedColorPickerDialog.TYPE_BAR, listener);
        setupColorPickerClick(view, "btn_pick_error_info", R.string.settings_theme_pick_error_info, 9, AdvancedColorPickerDialog.TYPE_TEXT, listener);
    }

    private void setupPresetClick(View root, String tag, ThemeType targetType, OnValueChangedListener listener) {
        View swatch = root.findViewWithTag(tag);
        if (swatch != null) {
            swatch.setOnClickListener(v -> {
                ThemeSetting current = getOrCreateCurrentSetting(root);
                ThemeSetting updated = current.withThemeType(targetType);
                root.setTag(R.id.tag_prompt_value, updated);
                bindValue(root, updated);
                listener.onValueChanged(updated);
            });
        }
    }

    private void setupColorPickerClick(View root, String btnTag, @androidx.annotation.StringRes int titleRes, int colorType, int pickerType, OnValueChangedListener listener) {
        View btn = root.findViewWithTag(btnTag);
        if (btn != null) {
            btn.setOnClickListener(v -> {
                Activity act = findActivity(v.getContext());
                if (act == null) return;
                ThemeSetting current = getOrCreateCurrentSetting(root);
                ThemePalette activePalette = current.toThemePalette();
                ThemeType theme = current.getThemeType();

                int companionBg = (theme == ThemeType.CUSTOM) ? current.getCustomBgColor() : activePalette.primaryBg;
                int companionText = (theme == ThemeType.CUSTOM) ? current.getCustomTextColor() : activePalette.primaryText;

                int initialColor;
                switch (colorType) {
                    case 0: initialColor = companionBg; break;
                    case 1: initialColor = companionText; break;
                    case 2: initialColor = (theme == ThemeType.CUSTOM) ? current.getCustomBarColor() : activePalette.barBg; break;
                    case 3: initialColor = (theme == ThemeType.CUSTOM) ? current.getCustomCardColor() : activePalette.cardBg; break;
                    case 4: initialColor = activePalette.textSecondary; break;
                    case 5: initialColor = activePalette.divider; break;
                    case 6: initialColor = activePalette.accent; break;
                    case 7: initialColor = activePalette.surfaceBg; break;
                    case 8: initialColor = activePalette.navBarBg; break;
                    case 9: initialColor = activePalette.errorInfo; break;
                    default: initialColor = activePalette.accent; break;
                }

                new AdvancedColorPickerDialog.Builder(act)
                        .setTitle(act.getString(titleRes))
                        .setInitialColor(initialColor)
                        .setColorType(pickerType)
                        .setCompanionColors(companionBg, companionText)
                        .setOnColorSelectedListener(color -> {
                            ThemeSetting updated = current.withCustomColor(colorType, color);
                            root.setTag(R.id.tag_prompt_value, updated);
                            bindValue(root, updated);
                            listener.onValueChanged(updated);
                        })
                        .show();
            });
        }
    }

    private ThemeSetting getOrCreateCurrentSetting(View root) {
        Object tagVal = root.getTag(R.id.tag_prompt_value);
        if (tagVal instanceof ThemeSetting) {
            return (ThemeSetting) tagVal;
        }
        return isAppTheme ? ThemeSetting.createDefaultAppTheme() : ThemeSetting.createDefaultReaderTheme();
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        View titleView = targetView.findViewWithTag("title");
        if (titleView instanceof TextView && titleRes != 0) {
            ((TextView) titleView).setText(titleRes);
        }
        View subView = targetView.findViewWithTag("subtitle");
        if (subView instanceof TextView) {
            if (subtitleRes != 0) {
                ((TextView) subView).setText(subtitleRes);
            } else {
                ((TextView) subView).setText("");
            }
        }
    }

    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        Context context = view.getContext();
        float density = context.getResources().getDisplayMetrics().density;

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) tvTitle.setTextColor(palette.primaryText);

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) tvSub.setTextColor(palette.textSecondary);

        // 自定义微调容器
        LinearLayout customContainer = view.findViewWithTag("layout_custom_colors_container");
        if (customContainer != null) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(palette.surfaceBg);
            gd.setCornerRadius(8 * density);
            gd.setStroke((int) (1 * density), palette.divider);
            customContainer.setBackground(gd);
        }

        TextView tvCustomTitle = view.findViewWithTag("custom_section_title");
        if (tvCustomTitle != null) tvCustomTitle.setTextColor(palette.primaryText);

        TextView tvToggle = view.findViewWithTag("tv_toggle_secondary");
        if (tvToggle != null) tvToggle.setTextColor(palette.textSecondary);

        ImageView ivArrow = view.findViewWithTag("iv_arrow_secondary");
        if (ivArrow != null) ivArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));

        View divider = view.findViewWithTag("divider_secondary");
        if (divider != null) divider.setBackgroundColor(palette.divider);

        TextView tvSecNote = view.findViewWithTag("tv_sec_note");
        if (tvSecNote != null) tvSecNote.setTextColor(palette.textSecondary);

        // 更新子项文字色彩
        updateChildTextColors(view, palette);

        // 重新同步色块描边状态
        ThemeSetting current = getOrCreateCurrentSetting(view);
        bindValue(view, current);
    }

    private void updateChildTextColors(View root, ThemePalette palette) {
        String[] labels = new String[]{"btn_pick_bg", "btn_pick_text", "btn_pick_bar", "btn_pick_card",
                "btn_pick_text_sub", "btn_pick_divider", "btn_pick_accent", "btn_pick_surface", "btn_pick_nav_bar", "btn_pick_error_info"};
        for (String tag : labels) {
            View item = root.findViewWithTag(tag);
            if (item instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) item;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    if (c instanceof TextView) {
                        TextView tv = (TextView) c;
                        if ("item_label".equals(tv.getTag())) {
                            tv.setTextColor(palette.primaryText);
                        } else {
                            tv.setTextColor(palette.textSecondary);
                        }
                    }
                }
            }
        }
    }
}
