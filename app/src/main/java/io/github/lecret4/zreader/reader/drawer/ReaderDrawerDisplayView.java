package io.github.lecret4.zreader.reader.drawer;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import io.github.lecret4.zreader.common.ui.AppBrightnessHelper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.SliderViewTemplate;
import io.github.lecret4.zreader.settings.dialog.AdvancedColorPickerDialog;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.font.FontOption;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeType;
import io.github.lecret4.zreader.util.AppServices;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 显示抽屉视图组件 (ReaderDrawerDisplayView)
 * 职责：
 * 1. 管理 5 选项卡（常规、排版、字体、主题、其它）ViewPager2 与固定底部选项卡栏；
 * 2. 限高上限为原显示抽屉高度的 120% (206dp)，超出可上下滑动，不足时自适应降低高度；
 * 3. 统一调度亮度、字号、排版参数、字体选择与导入、主题切换与 9 色块微调、背景图、交互开关与评论上限设置；
 * 4. 随全局 ReaderThemePalette 平滑应用主题配色。
 */
public class ReaderDrawerDisplayView {

    public static final int TAB_GENERAL = 0;
    public static final int TAB_LAYOUT = 1;
    public static final int TAB_FONT = 2;
    public static final int TAB_THEME = 3;
    public static final int TAB_OTHER = 4;
    private static final int TAB_COUNT = 5;

    public static final int MAX_DRAWER_HEIGHT_DP = 206;
    private static final int TAB_BAR_TOTAL_HEIGHT_DP = 36;

    private static final float MIN_FONT_SIZE = SettingDefinitions.FONT_SIZE.getViewTemplate(SliderViewTemplate.class).getMinValue();
    private static final float MAX_DRAWER_FONT_SIZE = 28.0f;
    private static final int COMMENT_LIMIT_MIN = 0;
    private static final int COMMENT_LIMIT_MAX = 5000;
    private static final int COMMENT_LIMIT_DEFAULT = 600;

    public interface OnDisplayActionListener {
        void onBrightnessChanged(float brightnessPercent);
        void onFontSizeChanged(float fontSize);
        void onLineSpacingChanged(float lineSpacing);
        void onParagraphSpacingChanged(int paragraphSpacing);
        void onOrigTransSpacingChanged(float origTransSpacing);
        void onScreenHorizontalMarginChanged(int marginDp);
        void onParagraphIndentChanged(int indentSpaces);
        void onFontFamilyChanged(@NonNull String fontId);
        void onFontWeightChanged(float fontWeight);
        void onLetterSpacingChanged(float letterSpacing);
        void onImportFontRequested();
        void onCustomFontsMutated(@Nullable String fallbackFontId);
        void onThemeChanged(ThemeType themeType);
        void onThemeSettingChanged(@NonNull ThemeSetting themeSetting);
        void onImportBgImageRequested();
        void onRemoveBgImageRequested();
        void onBgOverlayAlphaChanged(int alphaPercent);
        void onKeepScreenOnChanged(boolean enabled);
        void onHideStatusBarChanged(boolean enabled);
        void onHideNavBarChanged(boolean enabled);
        void onVolumeKeyTurnChanged(boolean enabled);
        void onPageAnimationChanged(@NonNull PageAnimation pageAnimation);
        void onCommentPreviewMaxCharsChanged(int maxChars);
        void onDrawerContentHeightChanged(int targetHeightPx);
    }

    private interface SliderValueCallback {
        void onValueChanged(float value);
    }

    private interface SliderFormatter {
        String format(float value);
    }

    /**
     * 抽屉滑动条统一样式与事件绑定器（复用所有 11 组滑动条）
     */
    private final class DrawerSliderBinding {
        final View row;
        final TextView tvLabel;
        final TextView btnMinus;
        final SeekBar seekBar;
        final TextView btnPlus;
        final TextView tvValue;

        final float minVal;
        final float maxVal;
        final float step;
        final int maxProgress;
        final SliderFormatter formatter;
        final SliderValueCallback callback;
        boolean isDragging = false;

        DrawerSliderBinding(@NonNull View rowView,
                            @StringRes int labelRes,
                            int labelMinWidthDp,
                            boolean fixedLabelWidth,
                            @NonNull String minusText,
                            @NonNull String plusText,
                            float minVal,
                            float maxVal,
                            float step,
                            @NonNull SliderFormatter formatter,
                            @NonNull SliderValueCallback callback) {
            this.row = rowView;
            this.tvLabel = rowView.findViewById(R.id.tv_slider_label);
            this.btnMinus = rowView.findViewById(R.id.btn_slider_minus);
            this.sliderInitFix(rowView);
            this.seekBar = rowView.findViewById(R.id.slider_seekbar);
            this.btnPlus = rowView.findViewById(R.id.btn_slider_plus);
            this.tvValue = rowView.findViewById(R.id.tv_slider_val);

            this.minVal = minVal;
            this.maxVal = maxVal;
            this.step = step;
            this.maxProgress = Math.max(1, Math.round((maxVal - minVal) / step));
            this.formatter = formatter;
            this.callback = callback;

            if (tvLabel != null) {
                tvLabel.setText(labelRes);
                int minPx = dpToPxInt(labelMinWidthDp);
                if (fixedLabelWidth) {
                    ViewGroup.LayoutParams lp = tvLabel.getLayoutParams();
                    lp.width = minPx;
                    tvLabel.setLayoutParams(lp);
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                            tvLabel, 9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                } else {
                    tvLabel.setMinWidth(minPx);
                }
            }
            if (btnMinus != null) {
                btnMinus.setText(minusText);
                if (minusText.length() > 1) {
                    btnMinus.setTextSize(11.5f);
                }
            }
            if (btnPlus != null) {
                btnPlus.setText(plusText);
                if (plusText.length() > 1) {
                    btnPlus.setTextSize(11.5f);
                }
            }
            if (seekBar != null) {
                seekBar.setMax(maxProgress);
                seekBar.setClickable(true);
                seekBar.setFocusable(false);
                seekBar.setFocusableInTouchMode(false);
                // 防止水平拖拽滑动条时被 ViewPager2 拦截切页
                seekBar.setOnTouchListener((v, event) -> {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                    }
                    return false;
                });
                seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                        float val = progressToValue(progress);
                        if (tvValue != null && !isUpdatingUi) {
                            tvValue.setText(formatter.format(val));
                        }
                        if (fromUser && !isUpdatingUi) {
                            callback.onValueChanged(val);
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar sb) {
                        isDragging = true;
                        clearInputFocusAndCommit();
                    }

                    @Override
                    public void onStopTrackingTouch(SeekBar sb) {
                        isDragging = false;
                    }
                });
            }
            if (btnMinus != null && seekBar != null) {
                btnMinus.setOnClickListener(v -> {
                    clearInputFocusAndCommit();
                    int cur = seekBar.getProgress();
                    int next = Math.max(0, cur - 1);
                    if (next != cur || cur == 0) {
                        seekBar.setProgress(next);
                        float val = progressToValue(next);
                        if (tvValue != null) tvValue.setText(formatter.format(val));
                        callback.onValueChanged(val);
                    }
                });
            }
            if (btnPlus != null && seekBar != null) {
                btnPlus.setOnClickListener(v -> {
                    clearInputFocusAndCommit();
                    int cur = seekBar.getProgress();
                    int next = Math.min(maxProgress, cur + 1);
                    if (next != cur || cur == maxProgress) {
                        seekBar.setProgress(next);
                        float val = progressToValue(next);
                        if (tvValue != null) tvValue.setText(formatter.format(val));
                        callback.onValueChanged(val);
                    }
                });
            }
        }

        private void sliderInitFix(View rowView) {
            rowView.setClickable(true);
            rowView.setOnClickListener(v -> {});
        }

        float progressToValue(int progress) {
            int clampedP = Math.max(0, Math.min(maxProgress, progress));
            BigDecimal bd = BigDecimal.valueOf(minVal)
                    .add(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(clampedP)))
                    .setScale(4, RoundingMode.HALF_UP);
            float v = bd.floatValue();
            return Math.max(minVal, Math.min(maxVal, v));
        }

        int valueToProgress(float value) {
            float clamped = Math.max(minVal, Math.min(maxVal, value));
            return Math.max(0, Math.min(maxProgress, Math.round((clamped - minVal) / step)));
        }

        void bindValue(float actualValue, @Nullable String overrideDisplayText) {
            if (seekBar != null && !isDragging) {
                int targetProgress = valueToProgress(actualValue);
                if (seekBar.getProgress() != targetProgress) {
                    seekBar.setProgress(targetProgress);
                }
            }
            if (tvValue != null) {
                tvValue.setText(overrideDisplayText != null ? overrideDisplayText : formatter.format(actualValue));
            }
        }

        void applyTheme(@NonNull ReaderThemePalette palette) {
            if (tvLabel != null) tvLabel.setTextColor(palette.textSub);
            styleCarvedButton(btnMinus, palette);
            if (btnMinus != null) btnMinus.setTextColor(palette.textHeavy);
            styleCarvedButton(btnPlus, palette);
            if (btnPlus != null) btnPlus.setTextColor(palette.textHeavy);
            if (tvValue != null) tvValue.setTextColor(palette.accentPrimary);
            if (seekBar != null) {
                seekBar.setProgressTintList(ColorStateList.valueOf(palette.accentPrimary));
                seekBar.setThumbTintList(ColorStateList.valueOf(palette.accentPrimary));
            }
        }
    }

    private static final class FontOptionHolder {
        final FontOption option;
        final View container;
        final TextView tvLabel;
        @Nullable final ImageView btnMore;
        final Typeface baseTypeface;

        FontOptionHolder(@NonNull FontOption option,
                         @NonNull View container,
                         @NonNull TextView tvLabel,
                         @Nullable ImageView btnMore,
                         @NonNull Typeface baseTypeface) {
            this.option = option;
            this.container = container;
            this.tvLabel = tvLabel;
            this.btnMore = btnMore;
            this.baseTypeface = baseTypeface;
        }
    }

    private static final class ColorSwatchSpec {
        final int colorType;
        final int pickerType;
        @StringRes final int labelRes;
        @StringRes final int dialogTitleRes;

        ColorSwatchSpec(int colorType, int pickerType, @StringRes int labelRes, @StringRes int dialogTitleRes) {
            this.colorType = colorType;
            this.pickerType = pickerType;
            this.labelRes = labelRes;
            this.dialogTitleRes = dialogTitleRes;
        }
    }

    private static final class ColorSwatchViewHolder {
        final ColorSwatchSpec spec;
        final LinearLayout container;
        final View circle;
        final TextView tvLabel;
        final TextView tvHex;

        ColorSwatchViewHolder(@NonNull ColorSwatchSpec spec,
                              @NonNull LinearLayout container,
                              @NonNull View circle,
                              @NonNull TextView tvLabel,
                              @NonNull TextView tvHex) {
            this.spec = spec;
            this.container = container;
            this.circle = circle;
            this.tvLabel = tvLabel;
            this.tvHex = tvHex;
        }
    }

    private static final class ToggleCardBinding {
        final View card;
        final TextView tvTitle;
        final DrawerCheckboxView checkbox;

        ToggleCardBinding(@NonNull View cardRoot, @StringRes int titleRes, @NonNull ValueBooleanCallback callback) {
            this.card = cardRoot;
            this.tvTitle = cardRoot.findViewById(R.id.tv_toggle_title);
            this.checkbox = cardRoot.findViewById(R.id.cb_toggle);
            if (tvTitle != null) {
                tvTitle.setText(titleRes);
            }
            if (checkbox != null) {
                checkbox.setOnCheckedChangeListener((view, isChecked) -> callback.onChanged(isChecked));
                cardRoot.setOnClickListener(v -> checkbox.toggle());
            }
        }

        void bind(boolean checked) {
            if (checkbox != null) {
                checkbox.setChecked(checked, false);
            }
        }

        void applyTheme(@NonNull ReaderThemePalette palette) {
            if (tvTitle != null) tvTitle.setTextColor(palette.textHeavy);
            if (checkbox != null) checkbox.applyTheme(palette);
        }
    }

    private interface ValueBooleanCallback {
        void onChanged(boolean value);
    }

    private static final ColorSwatchSpec[] READER_COLOR_SLOTS = new ColorSwatchSpec[]{
            new ColorSwatchSpec(0, AdvancedColorPickerDialog.TYPE_BACKGROUND, R.string.settings_theme_color_bg, R.string.settings_theme_pick_bg),
            new ColorSwatchSpec(1, AdvancedColorPickerDialog.TYPE_TEXT, R.string.settings_theme_color_text, R.string.settings_theme_pick_text),
            new ColorSwatchSpec(2, AdvancedColorPickerDialog.TYPE_BAR, R.string.settings_theme_color_control_bar, R.string.settings_theme_pick_control_bar),
            new ColorSwatchSpec(4, AdvancedColorPickerDialog.TYPE_TEXT, R.string.settings_theme_color_text_sub, R.string.settings_theme_pick_text_sub),
            new ColorSwatchSpec(5, AdvancedColorPickerDialog.TYPE_BAR, R.string.settings_theme_color_divider, R.string.settings_theme_pick_divider),
            new ColorSwatchSpec(6, AdvancedColorPickerDialog.TYPE_BAR, R.string.settings_theme_color_accent, R.string.settings_theme_pick_accent),
            new ColorSwatchSpec(7, AdvancedColorPickerDialog.TYPE_BACKGROUND, R.string.settings_theme_color_surface, R.string.settings_theme_pick_surface),
            new ColorSwatchSpec(8, AdvancedColorPickerDialog.TYPE_BAR, R.string.settings_theme_color_nav_bar, R.string.settings_theme_pick_nav_bar),
            new ColorSwatchSpec(9, AdvancedColorPickerDialog.TYPE_TEXT, R.string.settings_theme_color_error_info, R.string.settings_theme_pick_error_info)
    };

    private final Context context;
    private final View sheetDisplay;
    private final OnDisplayActionListener listener;

    private final ViewPager2 vpDisplayDrawer;
    private final View displayTabDivider;
    private final View displayTabBar;
    private final TextView[] bottomTabs = new TextView[TAB_COUNT];
    private final View[] pageRoots = new View[TAB_COUNT];
    private final View[] pageContentContainers = new View[TAB_COUNT];

    // 常规页
    private DrawerSliderBinding sliderBrightness;
    private DrawerSliderBinding sliderFontSizeGeneral;
    private final Map<ThemeType, TextView> themePillMapGeneral = new EnumMap<>(ThemeType.class);
    private FrameLayout btnMoreSettings;
    private ImageView ivMoreSettings;

    // 排版页
    private DrawerSliderBinding sliderLetterSpacing;
    private DrawerSliderBinding sliderLineSpacing;
    private DrawerSliderBinding sliderParaSpacing;
    private DrawerSliderBinding sliderOrigTransSpacing;
    private DrawerSliderBinding sliderScreenHMargin;
    private DrawerSliderBinding sliderParaIndent;

    // 字体页
    private TextView tvLabelDrawerFont;
    private LinearLayout btnImportFont;
    private ImageView ivImportFont;
    private TextView tvImportFont;
    private LinearLayout layoutFontsBuiltIn;
    private LinearLayout layoutFontsCustom;
    private final List<FontOptionHolder> builtInFontHolders = new ArrayList<>();
    private final List<FontOptionHolder> customFontHolders = new ArrayList<>();
    private long boundFontVersion = -1L;
    private String selectedFontId = FontOption.ID_SYSTEM;
    private DrawerSliderBinding sliderFontSizeFontTab;
    private DrawerSliderBinding sliderFontWeight;

    // 主题页
    private final Map<ThemeType, TextView> themePillMapTheme = new EnumMap<>(ThemeType.class);
    private FrameLayout btnThemeToggleColors;
    private ImageView ivThemeToggleColors;
    private LinearLayout layoutThemeColorSwatches;
    private View themeSwatchesDivider;
    private final List<ColorSwatchViewHolder> colorSwatchHolders = new ArrayList<>();
    private boolean isThemeColorsExpanded = true;
    private LinearLayout btnBgImport;
    private ImageView ivBgImport;
    private TextView tvBgImport;
    private LinearLayout layoutBgActiveControls;
    private LinearLayout btnBgReplace;
    private ImageView ivBgReplace;
    private TextView tvBgReplace;
    private LinearLayout btnBgRemove;
    private ImageView ivBgRemove;
    private TextView tvBgRemove;
    private DrawerSliderBinding sliderBgOverlayAlpha;

    // 其它页
    private TextView tvLabelPageTurnMode;
    private LinearLayout capsuleGroupPageTurn;
    private final Map<PageAnimation, TextView> pageAnimPillMap = new EnumMap<>(PageAnimation.class);
    private ToggleCardBinding toggleKeepScreenOn;
    private ToggleCardBinding toggleHideStatusBar;
    private ToggleCardBinding toggleHideNavBar;
    private ToggleCardBinding toggleVolumeKeyTurn;
    private View otherCommentDivider;
    private View rowCommentPreviewLimit;
    private TextView tvLabelCommentLimit;
    private View boxCommentLimit;
    private EditText etCommentLimit;
    private View underlineCommentLimit;
    private TextView tvUnitCommentLimit;

    private ReaderThemePalette currentPalette;
    private SettingManager settingsManager;
    @NonNull
    private SettingContext settingCtx = SettingContext.global();
    private boolean isUpdatingUi = false;

    public ReaderDrawerDisplayView(@NonNull View root, @NonNull OnDisplayActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        this.sheetDisplay = root.findViewById(R.id.sheet_display);
        this.vpDisplayDrawer = root.findViewById(R.id.vp_display_drawer);
        this.displayTabDivider = root.findViewById(R.id.display_tab_divider);
        this.displayTabBar = root.findViewById(R.id.display_tab_bar);

        this.bottomTabs[TAB_GENERAL] = root.findViewById(R.id.tab_display_general);
        this.bottomTabs[TAB_LAYOUT] = root.findViewById(R.id.tab_display_layout);
        this.bottomTabs[TAB_FONT] = root.findViewById(R.id.tab_display_font);
        this.bottomTabs[TAB_THEME] = root.findViewById(R.id.tab_display_theme);
        this.bottomTabs[TAB_OTHER] = root.findViewById(R.id.tab_display_other);

        if (sheetDisplay != null) {
            sheetDisplay.setClickable(true);
            sheetDisplay.setFocusable(false);
            sheetDisplay.setFocusableInTouchMode(false);
            sheetDisplay.setOnClickListener(v -> {});
        }

        ensureTabInflated(TAB_GENERAL);
        setupViewPager();
        setupBottomTabBar();
        updateBottomTabsUi(TAB_GENERAL);
    }

    private View ensureTabInflated(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= TAB_COUNT) {
            return null;
        }
        if (pageRoots[tabIndex] != null) {
            return pageRoots[tabIndex];
        }
        LayoutInflater inflater = LayoutInflater.from(context);
        int layoutRes;
        int contentId;
        switch (tabIndex) {
            case TAB_GENERAL:
                layoutRes = R.layout.layout_reader_drawer_display_general;
                contentId = R.id.content_display_general;
                break;
            case TAB_LAYOUT:
                layoutRes = R.layout.layout_reader_drawer_display_layout;
                contentId = R.id.content_display_layout;
                break;
            case TAB_FONT:
                layoutRes = R.layout.layout_reader_drawer_display_font;
                contentId = R.id.content_display_font;
                break;
            case TAB_THEME:
                layoutRes = R.layout.layout_reader_drawer_display_theme;
                contentId = R.id.content_display_theme;
                break;
            case TAB_OTHER:
                layoutRes = R.layout.layout_reader_drawer_display_other;
                contentId = R.id.content_display_other;
                break;
            default:
                return null;
        }

        View page = inflater.inflate(layoutRes, vpDisplayDrawer, false);
        pageRoots[tabIndex] = page;
        View container = page.findViewById(contentId);
        pageContentContainers[tabIndex] = container;
        if (container != null) {
            container.setClickable(true);
            container.setOnClickListener(v -> {});
        }

        switch (tabIndex) {
            case TAB_GENERAL:
                initGeneralPage(page);
                break;
            case TAB_LAYOUT:
                initLayoutPage(page);
                break;
            case TAB_FONT:
                initFontPage(page);
                break;
            case TAB_THEME:
                initThemePage(page);
                break;
            case TAB_OTHER:
                initOtherPage(page);
                break;
        }
        refreshSettings();
        if (currentPalette != null) {
            applyTheme(currentPalette);
        }
        return page;
    }

    private void initGeneralPage(@NonNull View page) {
        sliderBrightness = new DrawerSliderBinding(
                page.findViewById(R.id.row_brightness),
                R.string.reader_display_brightness,
                32, false,
                "-", "+",
                0.0f, 100.0f, 1.0f,
                val -> Math.round(val) + "%",
                val -> {
                    if (listener != null) listener.onBrightnessChanged((float) Math.round(val));
                }
        );

        sliderFontSizeGeneral = new DrawerSliderBinding(
                page.findViewById(R.id.row_font_size),
                R.string.reader_console_font_size,
                32, false,
                "A-", "A+",
                MIN_FONT_SIZE, MAX_DRAWER_FONT_SIZE, 0.5f,
                val -> formatCleanDecimal(val) + "sp",
                val -> {
                    syncFontSizeSliders(val);
                    if (listener != null) listener.onFontSizeChanged(val);
                }
        );

        themePillMapGeneral.put(ThemeType.PARCHMENT, page.findViewById(R.id.pill_theme_parchment));
        themePillMapGeneral.put(ThemeType.WHITE, page.findViewById(R.id.pill_theme_white));
        themePillMapGeneral.put(ThemeType.NIGHT, page.findViewById(R.id.pill_theme_night));
        themePillMapGeneral.put(ThemeType.GREEN, page.findViewById(R.id.pill_theme_green));
        themePillMapGeneral.put(ThemeType.CUSTOM, page.findViewById(R.id.pill_theme_custom));
        bindThemePillMap(themePillMapGeneral);

        btnMoreSettings = page.findViewById(R.id.btn_drawer_more_settings);
        ivMoreSettings = page.findViewById(R.id.iv_drawer_more_settings);
        if (btnMoreSettings != null) {
            btnMoreSettings.setOnClickListener(v -> selectTab(TAB_THEME, true));
        }
    }

    private void initLayoutPage(@NonNull View page) {
        sliderLetterSpacing = new DrawerSliderBinding(
                page.findViewById(R.id.row_letter_spacing),
                R.string.reader_display_letter_spacing,
                58, true,
                "-", "+",
                0.0f, 0.5f, 0.01f,
                val -> formatCleanDecimal(val) + "em",
                val -> {
                    if (listener != null) listener.onLetterSpacingChanged(val);
                }
        );

        sliderLineSpacing = new DrawerSliderBinding(
                page.findViewById(R.id.row_line_spacing),
                R.string.reader_display_line_spacing,
                58, true,
                "-", "+",
                1.0f, 3.5f, 0.05f,
                val -> formatCleanDecimal(val) + "x",
                val -> {
                    if (listener != null) listener.onLineSpacingChanged(val);
                }
        );

        sliderParaSpacing = new DrawerSliderBinding(
                page.findViewById(R.id.row_paragraph_spacing),
                R.string.reader_display_para_spacing,
                58, true,
                "-", "+",
                0.0f, 60.0f, 1.0f,
                val -> Math.round(val) + "dp",
                val -> {
                    if (listener != null) listener.onParagraphSpacingChanged(Math.round(val));
                }
        );

        sliderOrigTransSpacing = new DrawerSliderBinding(
                page.findViewById(R.id.row_orig_trans_spacing),
                R.string.reader_display_orig_trans_spacing,
                58, true,
                "-", "+",
                0.0f, 40.0f, 1.0f,
                val -> Math.round(val) + "dp",
                val -> {
                    if (listener != null) listener.onOrigTransSpacingChanged((float) Math.round(val));
                }
        );

        sliderScreenHMargin = new DrawerSliderBinding(
                page.findViewById(R.id.row_screen_h_margin),
                R.string.reader_display_screen_h_margin,
                58, true,
                "-", "+",
                0.0f, 50.0f, 1.0f,
                val -> Math.round(val) + "dp",
                val -> {
                    if (listener != null) listener.onScreenHorizontalMarginChanged(Math.round(val));
                }
        );

        sliderParaIndent = new DrawerSliderBinding(
                page.findViewById(R.id.row_paragraph_indent),
                R.string.reader_display_para_indent,
                58, true,
                "-", "+",
                0.0f, 18.0f, 1.0f,
                val -> String.valueOf(Math.round(val)),
                val -> {
                    if (listener != null) listener.onParagraphIndentChanged(Math.round(val));
                }
        );
    }

    private void initFontPage(@NonNull View page) {
        tvLabelDrawerFont = page.findViewById(R.id.tv_label_drawer_font);
        btnImportFont = page.findViewById(R.id.btn_drawer_import_font);
        ivImportFont = page.findViewById(R.id.iv_drawer_import_font);
        tvImportFont = page.findViewById(R.id.tv_drawer_import_font);
        layoutFontsBuiltIn = page.findViewById(R.id.layout_drawer_fonts_builtin);
        layoutFontsCustom = page.findViewById(R.id.layout_drawer_fonts_custom);

        if (btnImportFont != null) {
            btnImportFont.setOnClickListener(v -> {
                if (listener != null) listener.onImportFontRequested();
            });
        }

        populateBuiltInFonts();
        rebuildCustomFontsGrid();

        sliderFontSizeFontTab = new DrawerSliderBinding(
                page.findViewById(R.id.row_font_tab_size),
                R.string.reader_console_font_size,
                56, true,
                "A-", "A+",
                MIN_FONT_SIZE, MAX_DRAWER_FONT_SIZE, 0.5f,
                val -> formatCleanDecimal(val) + "sp",
                val -> {
                    syncFontSizeSliders(val);
                    if (listener != null) listener.onFontSizeChanged(val);
                }
        );

        sliderFontWeight = new DrawerSliderBinding(
                page.findViewById(R.id.row_font_tab_weight),
                R.string.reader_display_font_weight,
                56, true,
                "-", "+",
                CustomFontManager.FONT_WEIGHT_MIN, CustomFontManager.FONT_WEIGHT_MAX, 0.5f,
                this::formatCleanDecimal,
                val -> {
                    if (listener != null) listener.onFontWeightChanged(val);
                }
        );
    }

    private void initThemePage(@NonNull View page) {
        themePillMapTheme.put(ThemeType.PARCHMENT, page.findViewById(R.id.pill_theme_tab_parchment));
        themePillMapTheme.put(ThemeType.WHITE, page.findViewById(R.id.pill_theme_tab_white));
        themePillMapTheme.put(ThemeType.NIGHT, page.findViewById(R.id.pill_theme_tab_night));
        themePillMapTheme.put(ThemeType.GREEN, page.findViewById(R.id.pill_theme_tab_green));
        themePillMapTheme.put(ThemeType.CUSTOM, page.findViewById(R.id.pill_theme_tab_custom));
        bindThemePillMap(themePillMapTheme);

        btnThemeToggleColors = page.findViewById(R.id.btn_theme_toggle_colors);
        ivThemeToggleColors = page.findViewById(R.id.iv_theme_toggle_colors);
        layoutThemeColorSwatches = page.findViewById(R.id.layout_theme_color_swatches);

        buildColorSwatchesGrid();
        updateThemeSwatchesVisibility(false);

        if (btnThemeToggleColors != null) {
            btnThemeToggleColors.setOnClickListener(v -> {
                isThemeColorsExpanded = !isThemeColorsExpanded;
                updateThemeSwatchesVisibility(true);
                notifyHeightChangedIfActiveTab(TAB_THEME);
            });
        }

        btnBgImport = page.findViewById(R.id.btn_drawer_bg_import);
        ivBgImport = page.findViewById(R.id.iv_drawer_bg_import);
        tvBgImport = page.findViewById(R.id.tv_drawer_bg_import);
        layoutBgActiveControls = page.findViewById(R.id.layout_bg_active_controls);
        btnBgReplace = page.findViewById(R.id.btn_drawer_bg_replace);
        ivBgReplace = page.findViewById(R.id.iv_drawer_bg_replace);
        tvBgReplace = page.findViewById(R.id.tv_drawer_bg_replace);
        btnBgRemove = page.findViewById(R.id.btn_drawer_bg_remove);
        ivBgRemove = page.findViewById(R.id.iv_drawer_bg_remove);
        tvBgRemove = page.findViewById(R.id.tv_drawer_bg_remove);

        if (btnBgImport != null) {
            btnBgImport.setOnClickListener(v -> {
                if (listener != null) listener.onImportBgImageRequested();
            });
        }
        if (btnBgReplace != null) {
            btnBgReplace.setOnClickListener(v -> {
                if (listener != null) listener.onImportBgImageRequested();
            });
        }
        if (btnBgRemove != null) {
            btnBgRemove.setOnClickListener(v -> {
                if (listener != null) listener.onRemoveBgImageRequested();
                Toast.makeText(context, R.string.settings_bg_clear_success, Toast.LENGTH_SHORT).show();
            });
        }

        sliderBgOverlayAlpha = new DrawerSliderBinding(
                page.findViewById(R.id.row_bg_overlay_alpha),
                R.string.reader_display_bg_overlay,
                56, false,
                "-", "+",
                0.0f, 90.0f, 1.0f,
                val -> Math.round(val) + "%",
                val -> {
                    if (listener != null) listener.onBgOverlayAlphaChanged(Math.round(val));
                }
        );
    }

    private void initOtherPage(@NonNull View page) {
        tvLabelPageTurnMode = page.findViewById(R.id.tv_label_page_turn_mode);
        capsuleGroupPageTurn = page.findViewById(R.id.capsule_group_page_turn);
        pageAnimPillMap.put(PageAnimation.SCROLL, page.findViewById(R.id.pill_page_anim_scroll));
        pageAnimPillMap.put(PageAnimation.SLIDE, page.findViewById(R.id.pill_page_anim_slide));
        pageAnimPillMap.put(PageAnimation.COVER, page.findViewById(R.id.pill_page_anim_cover));
        for (Map.Entry<PageAnimation, TextView> entry : pageAnimPillMap.entrySet()) {
            TextView pill = entry.getValue();
            if (pill != null) {
                pill.setOnClickListener(v -> {
                    if (listener != null) listener.onPageAnimationChanged(entry.getKey());
                    updatePageAnimPills(entry.getKey());
                });
            }
        }

        toggleKeepScreenOn = new ToggleCardBinding(
                page.findViewById(R.id.card_toggle_keep_screen_on),
                R.string.reader_display_keep_screen_on,
                val -> {
                    if (listener != null) listener.onKeepScreenOnChanged(val);
                }
        );
        toggleHideStatusBar = new ToggleCardBinding(
                page.findViewById(R.id.card_toggle_hide_status_bar),
                R.string.reader_display_hide_status_bar,
                val -> {
                    if (listener != null) listener.onHideStatusBarChanged(val);
                }
        );
        toggleHideNavBar = new ToggleCardBinding(
                page.findViewById(R.id.card_toggle_hide_nav_bar),
                R.string.reader_display_hide_nav_bar,
                val -> {
                    if (listener != null) listener.onHideNavBarChanged(val);
                }
        );
        toggleVolumeKeyTurn = new ToggleCardBinding(
                page.findViewById(R.id.card_toggle_volume_key_turn),
                R.string.reader_display_volume_key_turn,
                val -> {
                    if (listener != null) listener.onVolumeKeyTurnChanged(val);
                }
        );

        otherCommentDivider = page.findViewById(R.id.other_comment_divider);
        rowCommentPreviewLimit = page.findViewById(R.id.row_comment_preview_limit);
        tvLabelCommentLimit = page.findViewById(R.id.tv_label_comment_limit);
        boxCommentLimit = page.findViewById(R.id.box_drawer_comment_limit);
        etCommentLimit = page.findViewById(R.id.et_drawer_comment_limit);
        underlineCommentLimit = page.findViewById(R.id.underline_drawer_comment_limit);
        tvUnitCommentLimit = page.findViewById(R.id.tv_unit_comment_limit);

        setupCommentLimitInput();
    }

    private void setupCommentLimitInput() {
        if (etCommentLimit == null) return;
        View.OnClickListener focusClick = v -> {
            if (!etCommentLimit.hasFocus()) {
                etCommentLimit.requestFocus();
            }
            Editable editable = etCommentLimit.getText();
            if (editable != null) {
                etCommentLimit.setSelection(editable.length());
            }
            etCommentLimit.post(() -> {
                if (etCommentLimit.hasFocus()) {
                    InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(etCommentLimit, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
        };
        if (rowCommentPreviewLimit != null) rowCommentPreviewLimit.setOnClickListener(focusClick);
        if (boxCommentLimit != null) boxCommentLimit.setOnClickListener(focusClick);
        if (tvUnitCommentLimit != null) tvUnitCommentLimit.setOnClickListener(focusClick);

        etCommentLimit.addTextChangedListener(new TextWatcher() {
            private boolean selfChanging = false;

            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (selfChanging || isUpdatingUi || Boolean.TRUE.equals(etCommentLimit.getTag(R.id.tag_programmatic_binding))) {
                    return;
                }
                if (s != null && s.length() > 0) {
                    try {
                        int num = Integer.parseInt(s.toString().trim());
                        int clamped = Math.max(COMMENT_LIMIT_MIN, Math.min(COMMENT_LIMIT_MAX, num));
                        if (num > COMMENT_LIMIT_MAX) {
                            selfChanging = true;
                            etCommentLimit.setText(String.valueOf(COMMENT_LIMIT_MAX));
                            etCommentLimit.setSelection(etCommentLimit.getText().length());
                            selfChanging = false;
                        }
                        Object prev = etCommentLimit.getTag(R.id.tag_bound_value);
                        if (!Objects.equals(prev, clamped)) {
                            etCommentLimit.setTag(R.id.tag_bound_value, clamped);
                            if (listener != null) listener.onCommentPreviewMaxCharsChanged(clamped);
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        });

        etCommentLimit.setOnFocusChangeListener((v, hasFocus) -> {
            updateCommentInputUnderline(hasFocus);
            if (!hasFocus) {
                commitCommentLimitInput();
            }
        });

        etCommentLimit.setOnEditorActionListener((v, actionId, event) -> {
            boolean isDone = actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (isDone) {
                commitCommentLimitInput();
                hideSoftKeyboard(v);
                etCommentLimit.clearFocus();
                return true;
            }
            return false;
        });
    }

    private void updateCommentInputUnderline(boolean hasFocus) {
        if (underlineCommentLimit == null || currentPalette == null) return;
        underlineCommentLimit.setBackgroundColor(hasFocus
                ? currentPalette.accentPrimary
                : ColorUtils.setAlphaComponent(currentPalette.accentPrimary, 90));
    }

    private void commitCommentLimitInput() {
        if (etCommentLimit == null) return;
        String raw = etCommentLimit.getText() != null ? etCommentLimit.getText().toString().trim() : "";
        int resolved = COMMENT_LIMIT_DEFAULT;
        if (!raw.isEmpty()) {
            try {
                resolved = Math.max(COMMENT_LIMIT_MIN, Math.min(COMMENT_LIMIT_MAX, Integer.parseInt(raw)));
            } catch (NumberFormatException ignored) {}
        }
        setEditTextProgrammatically(etCommentLimit, String.valueOf(resolved));
        Object prev = etCommentLimit.getTag(R.id.tag_bound_value);
        if (!Objects.equals(prev, resolved)) {
            etCommentLimit.setTag(R.id.tag_bound_value, resolved);
            if (listener != null) listener.onCommentPreviewMaxCharsChanged(resolved);
        }
    }

    private static void setEditTextProgrammatically(@Nullable EditText et, @NonNull String text) {
        if (et == null) return;
        String cur = et.getText() != null ? et.getText().toString() : "";
        if (text.equals(cur)) return;
        et.setTag(R.id.tag_programmatic_binding, Boolean.TRUE);
        try {
            et.setText(text);
        } finally {
            et.setTag(R.id.tag_programmatic_binding, null);
        }
    }

    private void setupViewPager() {
        if (vpDisplayDrawer == null) return;
        vpDisplayDrawer.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @Override
            public int getItemCount() {
                return TAB_COUNT;
            }

            @Override
            public int getItemViewType(int position) {
                return position;
            }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View page = ensureTabInflated(viewType);
                if (page.getParent() instanceof ViewGroup) {
                    ((ViewGroup) page.getParent()).removeView(page);
                }
                page.setLayoutParams(new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                ));
                return new RecyclerView.ViewHolder(page) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {}
        });
        vpDisplayDrawer.setOffscreenPageLimit(1);
        vpDisplayDrawer.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                if (position != TAB_OTHER) {
                    clearInputFocusAndCommit();
                }
                updateBottomTabsUi(position);
                if (listener != null) {
                    listener.onDrawerContentHeightChanged(computeDesiredHeightPx());
                }
            }
        });
    }

    private void setupBottomTabBar() {
        for (int i = 0; i < TAB_COUNT; i++) {
            final int tabIdx = i;
            TextView tab = bottomTabs[i];
            if (tab != null) {
                tab.setOnClickListener(v -> selectTab(tabIdx, true));
            }
        }
    }

    public void selectTab(int tabIndex, boolean smoothScroll) {
        if (tabIndex < 0 || tabIndex >= TAB_COUNT) return;
        ensureTabInflated(tabIndex);
        if (vpDisplayDrawer != null) {
            if (vpDisplayDrawer.getCurrentItem() != tabIndex) {
                vpDisplayDrawer.setCurrentItem(tabIndex, smoothScroll);
            } else {
                updateBottomTabsUi(tabIndex);
                if (listener != null) {
                    listener.onDrawerContentHeightChanged(computeDesiredHeightPx());
                }
            }
        }
    }

    public void resetToDefaultTab() {
        clearInputFocusAndCommit();
        if (vpDisplayDrawer != null && vpDisplayDrawer.getCurrentItem() != TAB_GENERAL) {
            vpDisplayDrawer.setCurrentItem(TAB_GENERAL, false);
        }
        updateBottomTabsUi(TAB_GENERAL);
        refreshSettings();
    }

    public void clearInputFocusAndCommit() {
        if (etCommentLimit != null && etCommentLimit.hasFocus()) {
            commitCommentLimitInput();
            hideSoftKeyboard(etCommentLimit);
            etCommentLimit.clearFocus();
        }
    }

    private void hideSoftKeyboard(@NonNull View v) {
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
    }

    private void updateBottomTabsUi(int activeIndex) {
        int activeColor = (currentPalette != null) ? currentPalette.accentPrimary : 0xFF3E5F75;
        int activeBg = (currentPalette != null) ? currentPalette.accentSubtle : 0x1A3E5F75;
        int inactiveColor = (currentPalette != null) ? currentPalette.textSub : 0xFF7A7266;

        for (int i = 0; i < TAB_COUNT; i++) {
            TextView tab = bottomTabs[i];
            if (tab == null) continue;
            boolean isActive = (i == activeIndex);
            if (isActive) {
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(dpToPx(999));
                pill.setColor(activeBg);
                tab.setBackground(pill);
                tab.setTextColor(activeColor);
                tab.setTypeface(null, Typeface.BOLD);
            } else {
                tab.setBackground(null);
                tab.setTextColor(inactiveColor);
                tab.setTypeface(null, Typeface.NORMAL);
            }
        }
    }

    public int computeDesiredHeightPx() {
        int activeTab = (vpDisplayDrawer != null) ? vpDisplayDrawer.getCurrentItem() : TAB_GENERAL;
        if (activeTab < 0 || activeTab >= TAB_COUNT) activeTab = TAB_GENERAL;

        int maxH = dpToPxInt(MAX_DRAWER_HEIGHT_DP);
        ensureTabInflated(activeTab);
        View content = pageContentContainers[activeTab];
        if (content == null) {
            return maxH;
        }

        int width = (sheetDisplay != null && sheetDisplay.getWidth() > 0)
                ? sheetDisplay.getWidth()
                : context.getResources().getDisplayMetrics().widthPixels;
        content.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int desired = content.getMeasuredHeight() + dpToPxInt(TAB_BAR_TOTAL_HEIGHT_DP);
        return Math.max(dpToPxInt(96), Math.min(maxH, desired));
    }

    private void notifyHeightChangedIfActiveTab(int tabIndex) {
        if (listener != null && vpDisplayDrawer != null && vpDisplayDrawer.getCurrentItem() == tabIndex) {
            listener.onDrawerContentHeightChanged(computeDesiredHeightPx());
        }
    }

    private void bindThemePillMap(@NonNull Map<ThemeType, TextView> map) {
        for (Map.Entry<ThemeType, TextView> entry : map.entrySet()) {
            TextView pill = entry.getValue();
            if (pill != null) {
                pill.setOnClickListener(v -> {
                    if (listener != null) listener.onThemeChanged(entry.getKey());
                    updateThemePillSelection();
                });
            }
        }
    }

    private void syncFontSizeSliders(float sizeSp) {
        boolean prev = isUpdatingUi;
        isUpdatingUi = true;
        try {
            String text = formatCleanDecimal(sizeSp) + "sp";
            if (sliderFontSizeGeneral != null) sliderFontSizeGeneral.bindValue(sizeSp, text);
            if (sliderFontSizeFontTab != null) sliderFontSizeFontTab.bindValue(sizeSp, text);
        } finally {
            isUpdatingUi = prev;
        }
    }

    private void populateBuiltInFonts() {
        if (layoutFontsBuiltIn == null) return;
        layoutFontsBuiltIn.removeAllViews();
        builtInFontHolders.clear();

        List<FontOption> builtIns = FontOption.getBuiltInFonts();
        int gapPx = dpToPxInt(6);
        for (int i = 0; i < builtIns.size(); i++) {
            FontOption opt = builtIns.get(i);
            Typeface baseTf = FontOption.resolveBuiltInTypeface(opt.getId());

            TextView tv = new TextView(context);
            if (opt.getDisplayNameRes() != 0) {
                tv.setText(opt.getDisplayNameRes());
            }
            tv.setTextSize(12f);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dpToPxInt(4), 0, dpToPxInt(4), 0);
            tv.setClickable(true);
            tv.setFocusable(true);
            tv.setHapticFeedbackEnabled(false);
            tv.setTypeface(baseTf);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
            if (i > 0) lp.setMarginStart(gapPx);
            tv.setLayoutParams(lp);

            tv.setOnClickListener(v -> onFontSelected(opt.getId()));
            builtInFontHolders.add(new FontOptionHolder(opt, tv, tv, null, baseTf));
            layoutFontsBuiltIn.addView(tv);
        }
    }

    private void rebuildCustomFontsGrid() {
        if (layoutFontsCustom == null) return;
        CustomFontManager fontManager = CustomFontManager.getInstance(context);
        List<FontOption> customFonts = fontManager.getCustomFonts();
        boundFontVersion = fontManager.getVersion();
        customFontHolders.clear();
        layoutFontsCustom.removeAllViews();

        if (customFonts.isEmpty()) {
            layoutFontsCustom.setVisibility(View.GONE);
            return;
        }

        layoutFontsCustom.setVisibility(View.VISIBLE);
        int cols = 2;
        int gapPx = dpToPxInt(6);
        int heightPx = dpToPxInt(32);
        int total = customFonts.size();
        int rows = (int) Math.ceil((double) total / cols);

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    heightPx
            );
            if (r > 0) rowLp.topMargin = gapPx;
            row.setLayoutParams(rowLp);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx < total) {
                    FontOption opt = customFonts.get(idx);
                    FontOptionHolder holder = createCustomFontCard(opt);
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) itemLp.setMarginStart(gapPx);
                    holder.container.setLayoutParams(itemLp);
                    customFontHolders.add(holder);
                    row.addView(holder.container);
                } else {
                    View spacer = new View(context);
                    spacer.setVisibility(View.INVISIBLE);
                    LinearLayout.LayoutParams spaceLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) spaceLp.setMarginStart(gapPx);
                    spacer.setLayoutParams(spaceLp);
                    row.addView(spacer);
                }
            }
            layoutFontsCustom.addView(row);
        }
    }

    @NonNull
    private FontOptionHolder createCustomFontCard(@NonNull FontOption opt) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);
        card.setHapticFeedbackEnabled(false);
        card.setPadding(dpToPxInt(10), 0, dpToPxInt(4), 0);

        Typeface baseTf = CustomFontManager.getInstance(context).resolveTypeface(opt.getId());

        TextView tvName = new TextView(context);
        tvName.setText(opt.getDisplayName(context));
        tvName.setTextSize(12f);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        tvName.setGravity(Gravity.CENTER_VERTICAL);
        tvName.setTypeface(baseTf);
        tvName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        card.addView(tvName);

        ImageView btnMore = new ImageView(context);
        int moreSize = dpToPxInt(22);
        LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(moreSize, moreSize);
        moreLp.setMarginStart(dpToPxInt(2));
        btnMore.setLayoutParams(moreLp);
        btnMore.setPadding(dpToPxInt(3), dpToPxInt(3), dpToPxInt(3), dpToPxInt(3));
        btnMore.setImageResource(R.drawable.ic_more_vert);
        btnMore.setBackgroundResource(android.R.drawable.list_selector_background);
        btnMore.setClickable(true);
        btnMore.setFocusable(true);
        btnMore.setHapticFeedbackEnabled(false);
        card.addView(btnMore);

        card.setOnClickListener(v -> onFontSelected(opt.getId()));
        card.setOnLongClickListener(v -> {
            showManageFontDialog(opt);
            return true;
        });
        btnMore.setOnClickListener(v -> showManageFontDialog(opt));

        return new FontOptionHolder(opt, card, tvName, btnMore, baseTf);
    }

    private void onFontSelected(@NonNull String fontId) {
        this.selectedFontId = fontId;
        updateFontOptionStyles();
        if (listener != null) {
            listener.onFontFamilyChanged(fontId);
        }
    }

    private void showManageFontDialog(@NonNull FontOption opt) {
        Activity activity = findActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        String displayName = opt.getDisplayName(activity);
        String[] actions = new String[]{
                activity.getString(R.string.settings_font_action_rename),
                activity.getString(R.string.settings_font_action_delete)
        };
        new ZReaderSelectionDialog.Builder(activity)
                .setTitle(displayName)
                .setItems(actions, -1, (dialog, which, label) -> {
                    if (which == 0) {
                        showRenameFontDialog(activity, opt);
                    } else if (which == 1) {
                        showDeleteFontDialog(activity, opt);
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showRenameFontDialog(@NonNull Activity activity, @NonNull FontOption opt) {
        new ZReaderInputDialog.Builder(activity)
                .setTitle(R.string.settings_font_rename_title)
                .setHint(R.string.settings_font_rename_hint)
                .setInitialText(opt.getDisplayName(activity))
                .setMaxLength(48)
                .setPositiveButton(R.string.common_confirm, (dialog, inputText) -> {
                    if (CustomFontManager.getInstance(activity).renameCustomFont(opt.getId(), inputText)) {
                        dialog.dismiss();
                        Toast.makeText(activity, R.string.settings_font_rename_success, Toast.LENGTH_SHORT).show();
                        rebuildCustomFontsGrid();
                        updateFontOptionStyles();
                        if (listener != null) {
                            listener.onCustomFontsMutated(null);
                        }
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showDeleteFontDialog(@NonNull Activity activity, @NonNull FontOption opt) {
        String displayName = opt.getDisplayName(activity);
        new ZReaderConfirmDialog.Builder(activity)
                .setTitle(R.string.settings_font_delete_title)
                .setMessage(activity.getString(R.string.settings_font_delete_msg, displayName))
                .setDangerous(true)
                .setPositiveButton(R.string.common_delete, dialog -> {
                    boolean wasSelected = opt.getId().equals(selectedFontId);
                    if (CustomFontManager.getInstance(activity).deleteCustomFont(opt.getId())) {
                        Toast.makeText(activity, activity.getString(R.string.settings_font_delete_success, displayName), Toast.LENGTH_SHORT).show();
                        if (wasSelected) {
                            selectedFontId = FontOption.ID_SYSTEM;
                        }
                        rebuildCustomFontsGrid();
                        updateFontOptionStyles();
                        notifyHeightChangedIfActiveTab(TAB_FONT);
                        if (listener != null) {
                            listener.onCustomFontsMutated(wasSelected ? FontOption.ID_SYSTEM : null);
                        }
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void updateFontOptionStyles() {
        if (currentPalette == null) return;
        styleFontHolderList(builtInFontHolders, currentPalette);
        styleFontHolderList(customFontHolders, currentPalette);
    }

    private void styleFontHolderList(@NonNull List<FontOptionHolder> holders, @NonNull ReaderThemePalette palette) {
        int strokeSelected = Math.max(1, Math.round(dpToPx(1.5f)));
        int strokeNormal = Math.max(1, Math.round(dpToPx(1f)));
        int normalBg = palette.isDark ? 0x14FFFFFF : 0x0A000000;

        for (FontOptionHolder holder : holders) {
            boolean isSelected = holder.option.getId().equals(selectedFontId);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dpToPx(8));
            if (isSelected) {
                gd.setColor(palette.accentSubtle);
                gd.setStroke(strokeSelected, palette.accentPrimary);
                holder.container.setBackground(gd);
                holder.tvLabel.setTextColor(palette.accentPrimary);
                holder.tvLabel.setTypeface(holder.baseTypeface, Typeface.BOLD);
                if (holder.btnMore != null) {
                    holder.btnMore.setImageTintList(ColorStateList.valueOf(palette.accentPrimary));
                }
            } else {
                gd.setColor(normalBg);
                gd.setStroke(strokeNormal, palette.carveBorder);
                holder.container.setBackground(gd);
                holder.tvLabel.setTextColor(palette.textBody);
                holder.tvLabel.setTypeface(holder.baseTypeface, Typeface.NORMAL);
                if (holder.btnMore != null) {
                    holder.btnMore.setImageTintList(ColorStateList.valueOf(palette.textSub));
                }
            }
        }
    }

    private void buildColorSwatchesGrid() {
        if (layoutThemeColorSwatches == null) return;
        layoutThemeColorSwatches.removeAllViews();
        colorSwatchHolders.clear();
        themeSwatchesDivider = null;

        int cols = 3;
        int gapPx = dpToPxInt(6);
        int rows = (int) Math.ceil((double) READER_COLOR_SLOTS.length / cols);

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            if (r > 1) rowLp.topMargin = gapPx;
            row.setLayoutParams(rowLp);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx < READER_COLOR_SLOTS.length) {
                    ColorSwatchSpec spec = READER_COLOR_SLOTS[idx];
                    ColorSwatchViewHolder holder = createColorSwatchChip(spec);
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, dpToPxInt(36), 1.0f);
                    if (c > 0) itemLp.setMarginStart(gapPx);
                    holder.container.setLayoutParams(itemLp);
                    colorSwatchHolders.add(holder);
                    row.addView(holder.container);
                }
            }
            layoutThemeColorSwatches.addView(row);

            // 主要颜色 (第 1 行) 与次要颜色 (第 2-3 行) 之间的内缩细分割线
            if (r == 0) {
                themeSwatchesDivider = new View(context);
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        Math.max(1, dpToPxInt(1))
                );
                divLp.setMarginStart(dpToPxInt(14));
                divLp.setMarginEnd(dpToPxInt(14));
                divLp.topMargin = dpToPxInt(7);
                divLp.bottomMargin = dpToPxInt(7);
                themeSwatchesDivider.setLayoutParams(divLp);
                themeSwatchesDivider.setBackgroundColor(0x1F463C30);
                layoutThemeColorSwatches.addView(themeSwatchesDivider);
            }
        }
    }

    @NonNull
    private ColorSwatchViewHolder createColorSwatchChip(@NonNull ColorSwatchSpec spec) {
        LinearLayout chip = new LinearLayout(context);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dpToPxInt(4), dpToPxInt(2), dpToPxInt(2), dpToPxInt(2));
        android.util.TypedValue selectableBg = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectableBg, true)) {
            chip.setBackgroundResource(selectableBg.resourceId);
        }
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setHapticFeedbackEnabled(false);

        View circle = new View(context);
        int circleSize = dpToPxInt(20);
        LinearLayout.LayoutParams circleLp = new LinearLayout.LayoutParams(circleSize, circleSize);
        circle.setLayoutParams(circleLp);
        chip.addView(circle);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams textColLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        textColLp.setMarginStart(dpToPxInt(6));
        textCol.setLayoutParams(textColLp);

        TextView tvLabel = new TextView(context);
        tvLabel.setText(spec.labelRes);
        tvLabel.setTextSize(10.5f);
        tvLabel.setIncludeFontPadding(false);
        tvLabel.setTypeface(null, Typeface.BOLD);
        tvLabel.setMaxLines(1);
        tvLabel.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvLabel);

        TextView tvHex = new TextView(context);
        tvHex.setText("#FFFFFF");
        tvHex.setTextSize(9f);
        tvHex.setIncludeFontPadding(false);
        tvHex.setMaxLines(1);
        LinearLayout.LayoutParams hexLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        hexLp.topMargin = dpToPxInt(1);
        tvHex.setLayoutParams(hexLp);
        textCol.addView(tvHex);

        chip.addView(textCol);

        chip.setOnClickListener(v -> openColorPickerForSlot(spec));
        return new ColorSwatchViewHolder(spec, chip, circle, tvLabel, tvHex);
    }

    private void openColorPickerForSlot(@NonNull ColorSwatchSpec spec) {
        Activity act = findActivity(context);
        if (act == null || act.isFinishing() || act.isDestroyed()) return;

        ThemeSetting current = getActiveThemeSetting();
        ThemePalette activePalette = current.toThemePalette();
        ThemeType theme = current.getThemeType();

        int companionBg = (theme == ThemeType.CUSTOM) ? current.getCustomBgColor() : activePalette.primaryBg;
        int companionText = (theme == ThemeType.CUSTOM) ? current.getCustomTextColor() : activePalette.primaryText;
        int initialColor = resolveColorForSlot(current, activePalette, spec.colorType);

        new AdvancedColorPickerDialog.Builder(act)
                .setTitle(act.getString(spec.dialogTitleRes))
                .setInitialColor(initialColor)
                .setColorType(spec.pickerType)
                .setCompanionColors(companionBg, companionText)
                .setOnColorSelectedListener(color -> {
                    ThemeSetting updated = current.withCustomColor(spec.colorType, color);
                    if (listener != null) {
                        listener.onThemeSettingChanged(updated);
                    }
                    updateThemeSwatchesColors(updated);
                    updateThemePillSelection();
                })
                .show();
    }

    private static int resolveColorForSlot(@NonNull ThemeSetting current,
                                           @NonNull ThemePalette activePalette,
                                           int colorType) {
        boolean isCustom = current.getThemeType() == ThemeType.CUSTOM;
        switch (colorType) {
            case 0: return isCustom ? current.getCustomBgColor() : activePalette.primaryBg;
            case 1: return isCustom ? current.getCustomTextColor() : activePalette.primaryText;
            case 2: return isCustom ? current.getCustomBarColor() : activePalette.barBg;
            case 4: return activePalette.textSecondary;
            case 5: return activePalette.divider;
            case 6: return activePalette.accent;
            case 7: return activePalette.surfaceBg;
            case 8: return activePalette.navBarBg;
            case 9: return activePalette.errorInfo;
            default: return activePalette.accent;
        }
    }

    private void updateThemeSwatchesVisibility(boolean animateArrow) {
        if (layoutThemeColorSwatches != null) {
            layoutThemeColorSwatches.setVisibility(isThemeColorsExpanded ? View.VISIBLE : View.GONE);
        }
        if (ivThemeToggleColors != null) {
            float targetRotation = isThemeColorsExpanded ? 180f : 0f;
            if (animateArrow) {
                ivThemeToggleColors.animate().rotation(targetRotation).setDuration(180).start();
            } else {
                ivThemeToggleColors.setRotation(targetRotation);
            }
        }
    }

    private void updateThemeSwatchesColors(@NonNull ThemeSetting ts) {
        ThemePalette activePalette = ts.toThemePalette();
        for (ColorSwatchViewHolder holder : colorSwatchHolders) {
            int color = resolveColorForSlot(ts, activePalette, holder.spec.colorType);
            GradientDrawable circleBg = new GradientDrawable();
            circleBg.setShape(GradientDrawable.OVAL);
            circleBg.setColor(color);
            int strokeColor = (currentPalette != null)
                    ? currentPalette.carveBorder
                    : 0x33000000;
            circleBg.setStroke(Math.max(1, dpToPxInt(1)), strokeColor);
            holder.circle.setBackground(circleBg);
            holder.tvHex.setText(String.format(Locale.US, "#%06X", (0xFFFFFF & color)));
        }
    }

    public View getView() {
        return sheetDisplay;
    }

    public void setVisibility(int visibility) {
        if (sheetDisplay != null) {
            sheetDisplay.setVisibility(visibility);
        }
    }

    public void setScopeContext(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.settingsManager = settingsManager;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        refreshSettings();
    }

    public void refreshSettings() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        if (sm == null) return;

        isUpdatingUi = true;
        try {
            // 1. 常规：亮度
            float rawBrightness = sm.get(SettingKey.APP_BRIGHTNESS, Float.class, SettingContext.global(), AppBrightnessHelper.DEFAULT_BRIGHTNESS);
            float brightness = (Float.isFinite(rawBrightness) && rawBrightness >= 0.0f)
                    ? Math.max(0.0f, Math.min(100.0f, rawBrightness))
                    : AppBrightnessHelper.DEFAULT_BRIGHTNESS;
            if (sliderBrightness != null) {
                sliderBrightness.bindValue(brightness, Math.round(brightness) + "%");
            }

            // 2. 常规 & 字体：字号
            float fs = Math.max(MIN_FONT_SIZE, Math.min(32.0f, sm.get(SettingKey.FONT_SIZE, Float.class, settingCtx, 14.0f)));
            String fsText = formatCleanDecimal(fs) + "sp";
            if (sliderFontSizeGeneral != null) sliderFontSizeGeneral.bindValue(fs, fsText);
            if (sliderFontSizeFontTab != null) sliderFontSizeFontTab.bindValue(fs, fsText);

            // 3. 排版
            float letterSp = sm.get(SettingKey.LETTER_SPACING, Float.class, settingCtx, 0.03f);
            if (sliderLetterSpacing != null) sliderLetterSpacing.bindValue(letterSp, formatCleanDecimal(letterSp) + "em");

            float ls = sm.get(SettingKey.LINE_SPACING, Float.class, settingCtx, 1.6f);
            if (sliderLineSpacing != null) sliderLineSpacing.bindValue(ls, formatCleanDecimal(ls) + "x");

            int ps = sm.get(SettingKey.PARAGRAPH_SPACING, Integer.class, settingCtx, 16);
            if (sliderParaSpacing != null) sliderParaSpacing.bindValue(ps, ps + "dp");

            float ots = sm.get(SettingKey.ORIG_TRANS_SPACING, Float.class, settingCtx, 16.0f);
            if (sliderOrigTransSpacing != null) sliderOrigTransSpacing.bindValue(ots, Math.round(ots) + "dp");

            int hMargin = sm.get(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.class, settingCtx, 22);
            if (sliderScreenHMargin != null) sliderScreenHMargin.bindValue(hMargin, hMargin + "dp");

            int indent = Math.max(0, Math.min(18, sm.get(SettingKey.PARAGRAPH_INDENT, Integer.class, settingCtx, 0)));
            if (sliderParaIndent != null) sliderParaIndent.bindValue(indent, String.valueOf(indent));

            // 4. 字体
            CustomFontManager fontManager = CustomFontManager.getInstance(context);
            if (boundFontVersion != fontManager.getVersion()) {
                rebuildCustomFontsGrid();
            }
            String rawFontId = sm.get(SettingKey.FONT_FAMILY, String.class, settingCtx, FontOption.ID_SYSTEM);
            selectedFontId = fontManager.resolveEffectiveFontId(rawFontId);
            updateFontOptionStyles();

            float fw = CustomFontManager.clampFontWeight(sm.get(SettingKey.FONT_WEIGHT, Float.class, settingCtx, CustomFontManager.FONT_WEIGHT_DEFAULT));
            if (sliderFontWeight != null) sliderFontWeight.bindValue(fw, formatCleanDecimal(fw));

            // 5. 主题与背景
            ThemeSetting ts = getActiveThemeSetting();
            updateThemePillSelection();
            updateThemeSwatchesColors(ts);

            String rawBg = sm.get(SettingKey.READER_BG_IMAGE, String.class, settingCtx, "");
            boolean hasBg = ReaderBackgroundManager.hasBackground(rawBg);
            if (btnBgImport != null) btnBgImport.setVisibility(hasBg ? View.GONE : View.VISIBLE);
            if (layoutBgActiveControls != null) layoutBgActiveControls.setVisibility(hasBg ? View.VISIBLE : View.GONE);
            int overlayAlpha = Math.max(0, Math.min(90, sm.get(SettingKey.READER_BG_OVERLAY_ALPHA, Integer.class, settingCtx, 0)));
            if (sliderBgOverlayAlpha != null) sliderBgOverlayAlpha.bindValue(overlayAlpha, overlayAlpha + "%");

            // 6. 其它
            PageAnimation pageAnim = sm.get(SettingKey.PAGE_ANIMATION, PageAnimation.class, settingCtx, PageAnimation.SCROLL);
            updatePageAnimPills(pageAnim != null ? pageAnim : PageAnimation.SCROLL);
            if (toggleKeepScreenOn != null) {
                toggleKeepScreenOn.bind(Boolean.TRUE.equals(sm.get(SettingKey.KEEP_SCREEN_ON, Boolean.class, SettingContext.global(), false)));
            }
            if (toggleHideStatusBar != null) {
                toggleHideStatusBar.bind(Boolean.TRUE.equals(sm.get(SettingKey.HIDE_STATUS_BAR, Boolean.class, SettingContext.global(), true)));
            }
            if (toggleHideNavBar != null) {
                toggleHideNavBar.bind(Boolean.TRUE.equals(sm.get(SettingKey.HIDE_NAVIGATION_BAR, Boolean.class, SettingContext.global(), true)));
            }
            if (toggleVolumeKeyTurn != null) {
                toggleVolumeKeyTurn.bind(Boolean.TRUE.equals(sm.get(SettingKey.VOLUME_KEY_TURN, Boolean.class, SettingContext.global(), false)));
            }
            int commentLimit = Math.max(COMMENT_LIMIT_MIN, Math.min(COMMENT_LIMIT_MAX,
                    sm.get(SettingKey.COMMENT_PREVIEW_MAX_CHARS, Integer.class, settingCtx, COMMENT_LIMIT_DEFAULT)));
            if (etCommentLimit != null && !etCommentLimit.hasFocus()) {
                etCommentLimit.setTag(R.id.tag_bound_value, commentLimit);
                setEditTextProgrammatically(etCommentLimit, String.valueOf(commentLimit));
            }
        } finally {
            isUpdatingUi = false;
        }

        if (vpDisplayDrawer != null && vpDisplayDrawer.getCurrentItem() == TAB_THEME) {
            notifyHeightChangedIfActiveTab(TAB_THEME);
        } else if (vpDisplayDrawer != null && vpDisplayDrawer.getCurrentItem() == TAB_FONT) {
            notifyHeightChangedIfActiveTab(TAB_FONT);
        }
    }

    @NonNull
    private ThemeSetting getActiveThemeSetting() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        ThemeSetting ts = (sm != null)
                ? sm.get(SettingKey.READER_THEME, ThemeSetting.class, settingCtx, ThemeSetting.createDefaultReaderTheme())
                : ThemeSetting.createDefaultReaderTheme();
        return ts != null ? ts : ThemeSetting.createDefaultReaderTheme();
    }

    private void updateThemePillSelection() {
        ThemeSetting ts = getActiveThemeSetting();
        ThemeType theme = ts.getThemeType();
        applyThemePillsToMap(themePillMapGeneral, ts, theme);
        applyThemePillsToMap(themePillMapTheme, ts, theme);
    }

    private void applyThemePillsToMap(@NonNull Map<ThemeType, TextView> map,
                                      @NonNull ThemeSetting ts,
                                      @NonNull ThemeType activeTheme) {
        for (Map.Entry<ThemeType, TextView> entry : map.entrySet()) {
            ThemeType t = entry.getKey();
            TextView pill = entry.getValue();
            if (pill == null) continue;
            int bg = (t == ThemeType.CUSTOM) ? ts.getCustomBgColor() : t.getBackgroundColor();
            int text = (t == ThemeType.CUSTOM) ? ts.getCustomTextColor() : t.getDefaultTextColor();
            styleThemePill(pill, bg, text, t == activeTheme);
        }
    }

    private void styleThemePill(TextView pill, int bg, int text, boolean isSelected) {
        if (pill == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(10));
        gd.setColor(bg);
        if (isSelected && currentPalette != null) {
            gd.setStroke((int) dpToPx(2), currentPalette.accentPrimary);
            pill.setElevation(dpToPx(3));
        } else {
            gd.setStroke((int) dpToPx(1), (currentPalette != null && currentPalette.isDark) ? 0x24FFFFFF : 0x14000000);
            pill.setElevation(0);
        }
        pill.setBackground(gd);
        pill.setTextColor(text);
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        this.currentPalette = palette;

        if (displayTabDivider != null) displayTabDivider.setBackgroundColor(palette.carveDivider);
        if (displayTabBar != null) displayTabBar.setBackgroundColor(palette.drawerSurface);

        // 常规页
        if (sliderBrightness != null) sliderBrightness.applyTheme(palette);
        if (sliderFontSizeGeneral != null) sliderFontSizeGeneral.applyTheme(palette);
        styleCarvedButton(btnMoreSettings, palette);
        if (ivMoreSettings != null) ivMoreSettings.setColorFilter(palette.textSub);

        // 排版页
        if (sliderLetterSpacing != null) sliderLetterSpacing.applyTheme(palette);
        if (sliderLineSpacing != null) sliderLineSpacing.applyTheme(palette);
        if (sliderParaSpacing != null) sliderParaSpacing.applyTheme(palette);
        if (sliderOrigTransSpacing != null) sliderOrigTransSpacing.applyTheme(palette);
        if (sliderScreenHMargin != null) sliderScreenHMargin.applyTheme(palette);
        if (sliderParaIndent != null) sliderParaIndent.applyTheme(palette);

        // 字体页
        if (tvLabelDrawerFont != null) tvLabelDrawerFont.setTextColor(palette.textSub);
        styleAccentOutlinedButton(btnImportFont, ivImportFont, tvImportFont, palette);
        updateFontOptionStyles();
        if (sliderFontSizeFontTab != null) sliderFontSizeFontTab.applyTheme(palette);
        if (sliderFontWeight != null) sliderFontWeight.applyTheme(palette);

        // 主题页
        styleCarvedButton(btnThemeToggleColors, palette);
        if (ivThemeToggleColors != null) ivThemeToggleColors.setColorFilter(palette.textSub);
        styleTransparentOutlinedContainer(layoutThemeColorSwatches, palette);
        if (themeSwatchesDivider != null) {
            themeSwatchesDivider.setBackgroundColor(palette.carveDivider);
        }
        for (ColorSwatchViewHolder holder : colorSwatchHolders) {
            holder.tvLabel.setTextColor(palette.textHeavy);
            holder.tvHex.setTextColor(palette.textSub);
        }
        styleAccentOutlinedButton(btnBgImport, ivBgImport, tvBgImport, palette);
        styleAccentOutlinedButton(btnBgReplace, ivBgReplace, tvBgReplace, palette);
        styleCarvedButton(btnBgRemove, palette);
        if (ivBgRemove != null) ivBgRemove.setColorFilter(palette.errorInfo);
        if (tvBgRemove != null) tvBgRemove.setTextColor(palette.errorInfo);
        if (sliderBgOverlayAlpha != null) sliderBgOverlayAlpha.applyTheme(palette);

        // 其它页
        if (tvLabelPageTurnMode != null) tvLabelPageTurnMode.setTextColor(palette.textSub);
        styleTransparentOutlinedContainer(capsuleGroupPageTurn, palette);
        SettingManager pageAnimSm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        PageAnimation activeAnim = (pageAnimSm != null)
                ? pageAnimSm.get(SettingKey.PAGE_ANIMATION, PageAnimation.class, settingCtx, PageAnimation.SCROLL)
                : PageAnimation.SCROLL;
        updatePageAnimPills(activeAnim != null ? activeAnim : PageAnimation.SCROLL);
        if (toggleKeepScreenOn != null) toggleKeepScreenOn.applyTheme(palette);
        if (toggleHideStatusBar != null) toggleHideStatusBar.applyTheme(palette);
        if (toggleHideNavBar != null) toggleHideNavBar.applyTheme(palette);
        if (toggleVolumeKeyTurn != null) toggleVolumeKeyTurn.applyTheme(palette);
        if (otherCommentDivider != null) otherCommentDivider.setBackgroundColor(palette.carveDivider);
        if (tvLabelCommentLimit != null) tvLabelCommentLimit.setTextColor(palette.textHeavy);
        if (etCommentLimit != null) {
            etCommentLimit.setTextColor(palette.accentPrimary);
            etCommentLimit.setHintTextColor(palette.textLight);
        }
        if (tvUnitCommentLimit != null) tvUnitCommentLimit.setTextColor(palette.textSub);
        updateCommentInputUnderline(etCommentLimit != null && etCommentLimit.hasFocus());

        updateBottomTabsUi(vpDisplayDrawer != null ? vpDisplayDrawer.getCurrentItem() : TAB_GENERAL);

        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        if (sm != null) {
            ThemeSetting ts = getActiveThemeSetting();
            updateThemePillSelection();
            updateThemeSwatchesColors(ts);
        }
    }

    private void updatePageAnimPills(@NonNull PageAnimation activeAnim) {
        if (pageAnimPillMap.isEmpty()) return;
        int activeColor = (currentPalette != null) ? currentPalette.accentPrimary : 0xFF3E5F75;
        int activeBg = (currentPalette != null) ? currentPalette.accentSubtle : 0x1A3E5F75;
        int inactiveColor = (currentPalette != null) ? currentPalette.textSub : 0xFF7A7266;
        for (Map.Entry<PageAnimation, TextView> entry : pageAnimPillMap.entrySet()) {
            TextView pill = entry.getValue();
            if (pill == null) continue;
            boolean selected = (entry.getKey() == activeAnim);
            if (selected) {
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(dpToPx(6));
                gd.setColor(activeBg);
                pill.setBackground(gd);
                pill.setTextColor(activeColor);
                pill.setTypeface(null, Typeface.BOLD);
            } else {
                pill.setBackground(null);
                pill.setTextColor(inactiveColor);
                pill.setTypeface(null, Typeface.NORMAL);
            }
        }
    }

    private void styleAccentOutlinedButton(@Nullable View btn,
                                           @Nullable ImageView icon,
                                           @Nullable TextView text,
                                           @NonNull ReaderThemePalette palette) {
        if (btn == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(8));
        gd.setColor(palette.accentSubtle);
        gd.setStroke(Math.max(1, dpToPxInt(1)), palette.accentBorder);
        btn.setBackground(gd);
        if (icon != null) icon.setColorFilter(palette.accentPrimary);
        if (text != null) text.setTextColor(palette.accentPrimary);
    }

    private void styleTransparentOutlinedContainer(@Nullable View view, @NonNull ReaderThemePalette palette) {
        if (view == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(8));
        gd.setColor(Color.TRANSPARENT);
        gd.setStroke(Math.max(1, dpToPxInt(1)), palette.carveBorder);
        view.setBackground(gd);
    }

    private static void styleCarvedButton(@Nullable View btn, @NonNull ReaderThemePalette palette) {
        if (btn == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(btn.getContext(), 7));
        gd.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
        gd.setStroke(Math.max(1, Math.round(dpToPx(btn.getContext(), 1))), palette.carveBorder);
        btn.setBackground(gd);
    }

    @NonNull
    private String formatCleanDecimal(float val) {
        if (Math.abs(val) < 1e-4f) return "0";
        BigDecimal bd = BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        if (bd.scale() < 0) bd = bd.setScale(0, RoundingMode.UNNECESSARY);
        return bd.toPlainString();
    }

    @Nullable
    private static Activity findActivity(@Nullable Context ctx) {
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) return (Activity) ctx;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    private int dpToPxInt(float dp) {
        return Math.round(dpToPx(dp));
    }

    private static float dpToPx(@NonNull Context ctx, float dp) {
        return dp * ctx.getResources().getDisplayMetrics().density;
    }
}
