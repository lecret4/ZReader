package io.github.lecret4.zreader.reader.drawer;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.ThemeSetting;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.settings.definition.template.SliderViewTemplate;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.theme.ThemeType;

import java.util.EnumMap;
import java.util.Map;

/**
 * 显示抽屉视图组件 (ReaderDrawerDisplayView)
 * 职责：
 * 1. 管理显示抽屉 (sheetDisplay) 内字号步进滑动、行距/段距胶囊组、5大主题药丸及更多设置直通入口；
 * 2. 消费抽屉内空白区域点击，避免误收起；
 * 3. 随全局调色盘平滑应用各主题色与高亮视觉。
 */
public class ReaderDrawerDisplayView {

    public interface OnDisplayActionListener {
        void onFontSizeChanged(int fontSize);
        void onLineSpacingChanged(float lineSpacing);
        void onParagraphSpacingChanged(int paragraphSpacing);
        void onThemeChanged(ThemeType themeType);
        void onOpenSettingsRequested();
    }

    private final Context context;
    private final View sheetDisplay;
    private final OnDisplayActionListener listener;

    // 字号调节
    private final TextView tvLabelFontSize;
    private final TextView btnFontMinus;
    private final SeekBar sliderFontSize;
    private final TextView btnFontPlus;
    private final TextView tvFontSizeVal;

    // 行距胶囊
    private final TextView tvLabelLineHeight;
    private final View capsuleGroupLineHeight;
    private final TextView optLineCompact;
    private final TextView optLineComfortable;
    private final TextView optLineLoose;

    // 段距胶囊
    private final TextView tvLabelParaSpacing;
    private final View capsuleGroupParaSpacing;
    private final TextView optPara8dp;
    private final TextView optPara16dp;
    private final TextView optPara24dp;

    private static final int MIN_FONT_SIZE = Math.round(SettingDefinitions.FONT_SIZE.getViewTemplate(SliderViewTemplate.class).getMinValue());
    private static final int MAX_DRAWER_FONT_SIZE = 28;

    // 主题药丸映射与设置入口
    private final Map<ThemeType, TextView> themePillMap = new EnumMap<>(ThemeType.class);
    private final FrameLayout btnMoreSettings;
    private final ImageView ivMoreSettings;

    private ReaderThemePalette currentPalette;
    private SettingManager settingsManager;
    @NonNull
    private SettingContext settingCtx = SettingContext.global();

    public ReaderDrawerDisplayView(@NonNull View root, @NonNull OnDisplayActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        this.sheetDisplay = root.findViewById(R.id.sheet_display);

        // 字号
        this.tvLabelFontSize = root.findViewById(R.id.tv_label_font_size);
        this.btnFontMinus = root.findViewById(R.id.btn_stepper_font_minus);
        this.sliderFontSize = root.findViewById(R.id.slider_drawer_font_size);
        this.btnFontPlus = root.findViewById(R.id.btn_stepper_font_plus);
        this.tvFontSizeVal = root.findViewById(R.id.tv_drawer_font_size_val);

        // 行距
        this.tvLabelLineHeight = root.findViewById(R.id.tv_label_line_height);
        this.capsuleGroupLineHeight = root.findViewById(R.id.capsule_group_line_height);
        this.optLineCompact = root.findViewById(R.id.opt_line_compact);
        this.optLineComfortable = root.findViewById(R.id.opt_line_comfortable);
        this.optLineLoose = root.findViewById(R.id.opt_line_loose);

        // 段距
        this.tvLabelParaSpacing = root.findViewById(R.id.tv_label_para_spacing);
        this.capsuleGroupParaSpacing = root.findViewById(R.id.capsule_group_para_spacing);
        this.optPara8dp = root.findViewById(R.id.opt_para_8dp);
        this.optPara16dp = root.findViewById(R.id.opt_para_16dp);
        this.optPara24dp = root.findViewById(R.id.opt_para_24dp);

        // 主题与设置
        this.themePillMap.put(ThemeType.PARCHMENT, root.findViewById(R.id.pill_theme_parchment));
        this.themePillMap.put(ThemeType.WHITE, root.findViewById(R.id.pill_theme_white));
        this.themePillMap.put(ThemeType.NIGHT, root.findViewById(R.id.pill_theme_night));
        this.themePillMap.put(ThemeType.GREEN, root.findViewById(R.id.pill_theme_green));
        this.themePillMap.put(ThemeType.CUSTOM, root.findViewById(R.id.pill_theme_custom));
        this.btnMoreSettings = root.findViewById(R.id.btn_drawer_more_settings);
        this.ivMoreSettings = root.findViewById(R.id.iv_drawer_more_settings);

        // 彻底杜绝点击抽屉空白区域时 Thumb 错误放大：
        // 1. SeekBar 设置为 clickable 并禁止 focusable，防止父级 dispatchSetPressed 污染
        if (sliderFontSize != null) {
            sliderFontSize.setClickable(true);
            sliderFontSize.setFocusable(false);
            sliderFontSize.setFocusableInTouchMode(false);
        }

        // 2. 消费字号行及抽屉内空白区域触摸，阻止事件穿透到遮罩层收起抽屉，同时阻止触发父容器 pressed 状态
        View rowFontSize = root.findViewById(R.id.row_font_size);
        if (rowFontSize != null) {
            rowFontSize.setClickable(true);
            rowFontSize.setOnTouchListener((v, event) -> true);
        }

        if (sheetDisplay instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) sheetDisplay).setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
        if (sheetDisplay != null) {
            sheetDisplay.setClickable(true);
            sheetDisplay.setFocusable(false);
            sheetDisplay.setFocusableInTouchMode(false);
            sheetDisplay.setOnTouchListener((v, event) -> true);
            sheetDisplay.setOnClickListener(v -> {});
        }

        initListeners();
    }

    private void initListeners() {
        if (sliderFontSize != null) {
            sliderFontSize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int sizeSp = MIN_FONT_SIZE + progress;
                    if (tvFontSizeVal != null) tvFontSizeVal.setText(sizeSp + "sp");
                    if (fromUser && listener != null) {
                        listener.onFontSizeChanged(sizeSp);
                    }
                }
                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }
        if (btnFontMinus != null && sliderFontSize != null) {
            btnFontMinus.setOnClickListener(v -> {
                int cur = sliderFontSize.getProgress();
                if (cur > 0) {
                    sliderFontSize.setProgress(cur - 1);
                    if (listener != null) listener.onFontSizeChanged(MIN_FONT_SIZE + cur - 1);
                }
            });
        }
        if (btnFontPlus != null && sliderFontSize != null) {
            btnFontPlus.setOnClickListener(v -> {
                int cur = sliderFontSize.getProgress();
                if (cur < sliderFontSize.getMax()) {
                    sliderFontSize.setProgress(cur + 1);
                    if (listener != null) listener.onFontSizeChanged(MIN_FONT_SIZE + cur + 1);
                }
            });
        }

        // 行距 (1.3, 1.7, 2.1)
        if (optLineCompact != null) {
            optLineCompact.setOnClickListener(v -> {
                updateCapsuleSelection(optLineCompact, optLineComfortable, optLineLoose);
                if (listener != null) listener.onLineSpacingChanged(1.3f);
            });
        }
        if (optLineComfortable != null) {
            optLineComfortable.setOnClickListener(v -> {
                updateCapsuleSelection(optLineComfortable, optLineCompact, optLineLoose);
                if (listener != null) listener.onLineSpacingChanged(1.7f);
            });
        }
        if (optLineLoose != null) {
            optLineLoose.setOnClickListener(v -> {
                updateCapsuleSelection(optLineLoose, optLineCompact, optLineComfortable);
                if (listener != null) listener.onLineSpacingChanged(2.1f);
            });
        }

        // 段距 (8, 16, 24)
        if (optPara8dp != null) {
            optPara8dp.setOnClickListener(v -> {
                updateCapsuleSelection(optPara8dp, optPara16dp, optPara24dp);
                if (listener != null) listener.onParagraphSpacingChanged(8);
            });
        }
        if (optPara16dp != null) {
            optPara16dp.setOnClickListener(v -> {
                updateCapsuleSelection(optPara16dp, optPara8dp, optPara24dp);
                if (listener != null) listener.onParagraphSpacingChanged(16);
            });
        }
        if (optPara24dp != null) {
            optPara24dp.setOnClickListener(v -> {
                updateCapsuleSelection(optPara24dp, optPara8dp, optPara16dp);
                if (listener != null) listener.onParagraphSpacingChanged(24);
            });
        }

        // 主题切换
        for (Map.Entry<ThemeType, TextView> entry : themePillMap.entrySet()) {
            TextView pill = entry.getValue();
            if (pill != null) {
                pill.setOnClickListener(v -> {
                    if (listener != null) listener.onThemeChanged(entry.getKey());
                    updateThemePillSelection();
                });
            }
        }

        if (btnMoreSettings != null) {
            btnMoreSettings.setOnClickListener(v -> {
                if (listener != null) listener.onOpenSettingsRequested();
            });
        }
    }

    private void updateCapsuleSelection(TextView selected, TextView... unselected) {
        if (selected == null) return;
        selected.setBackgroundResource(R.drawable.bg_capsule_item_selected);
        if (currentPalette != null) {
            selected.setTextColor(currentPalette.accentPrimary);
            if (currentPalette.isDark) {
                GradientDrawable d = new GradientDrawable();
                d.setCornerRadius(dpToPx(999));
                d.setColor(0xFF282C34);
                selected.setBackground(d);
            }
        }
        if (unselected != null) {
            for (TextView u : unselected) {
                if (u != null) {
                    u.setBackground(null);
                    if (currentPalette != null) {
                        u.setTextColor(currentPalette.textSub);
                    }
                }
            }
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

        // 字号 MIN_FONT_SIZE..MAX_DRAWER_FONT_SIZE
        float fs = Math.max(MIN_FONT_SIZE, Math.min(MAX_DRAWER_FONT_SIZE, sm.get(SettingKey.FONT_SIZE, Float.class, settingCtx, 14.0f)));
        int progress = (int) Math.max(0, Math.min(MAX_DRAWER_FONT_SIZE - MIN_FONT_SIZE, fs - MIN_FONT_SIZE));
        if (sliderFontSize != null) sliderFontSize.setProgress(progress);
        if (tvFontSizeVal != null) tvFontSizeVal.setText(Math.round(fs) + "sp");

        // 行距 (1.3, 1.7, 2.1)
        float ls = sm.get(SettingKey.LINE_SPACING, Float.class, settingCtx, 1.5f);
        if (Math.abs(ls - 1.3f) < 0.2f) {
            updateCapsuleSelection(optLineCompact, optLineComfortable, optLineLoose);
        } else if (Math.abs(ls - 2.1f) < 0.2f) {
            updateCapsuleSelection(optLineLoose, optLineCompact, optLineComfortable);
        } else {
            updateCapsuleSelection(optLineComfortable, optLineCompact, optLineLoose);
        }

        // 段距 (8, 16, 24)
        int ps = sm.get(SettingKey.PARAGRAPH_SPACING, Integer.class, settingCtx, 16);
        if (ps <= 10) {
            updateCapsuleSelection(optPara8dp, optPara16dp, optPara24dp);
        } else if (ps >= 20) {
            updateCapsuleSelection(optPara24dp, optPara8dp, optPara16dp);
        } else {
            updateCapsuleSelection(optPara16dp, optPara8dp, optPara24dp);
        }

        updateThemePillSelection();
    }

    private void updateThemePillSelection() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        ThemeSetting ts = (sm != null)
                ? sm.get(SettingKey.READER_THEME, ThemeSetting.class, settingCtx, ThemeSetting.createDefaultReaderTheme())
                : ThemeSetting.createDefaultReaderTheme();
        ThemeType theme = (ts != null) ? ts.getThemeType() : ThemeSetting.createDefaultReaderTheme().getThemeType();
        for (Map.Entry<ThemeType, TextView> entry : themePillMap.entrySet()) {
            ThemeType t = entry.getKey();
            TextView pill = entry.getValue();
            if (pill == null) continue;
            int bg = (t == ThemeType.CUSTOM && ts != null)
                    ? ts.getCustomBgColor()
                    : t.getBackgroundColor();
            int text = (t == ThemeType.CUSTOM && ts != null)
                    ? ts.getCustomTextColor()
                    : t.getDefaultTextColor();
            styleThemePill(pill, bg, text, t == theme);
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

        if (tvLabelFontSize != null) tvLabelFontSize.setTextColor(palette.textSub);
        if (tvLabelLineHeight != null) tvLabelLineHeight.setTextColor(palette.textSub);
        if (tvLabelParaSpacing != null) tvLabelParaSpacing.setTextColor(palette.textSub);

        styleCarvedButton(btnFontMinus, palette);
        if (btnFontMinus != null) btnFontMinus.setTextColor(palette.textHeavy);
        styleCarvedButton(btnFontPlus, palette);
        if (btnFontPlus != null) btnFontPlus.setTextColor(palette.textHeavy);
        if (tvFontSizeVal != null) tvFontSizeVal.setTextColor(palette.accentPrimary);

        if (sliderFontSize != null) {
            sliderFontSize.setProgressTintList(android.content.res.ColorStateList.valueOf(palette.accentPrimary));
            sliderFontSize.setThumbTintList(android.content.res.ColorStateList.valueOf(palette.accentPrimary));
        }

        styleCarvedButton(btnMoreSettings, palette);
        if (ivMoreSettings != null) ivMoreSettings.setColorFilter(palette.textSub);

        styleCapsuleContainer(capsuleGroupLineHeight, palette);
        styleCapsuleContainer(capsuleGroupParaSpacing, palette);

        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        if (sm != null) {
            updateThemePillSelection();
        }
    }

    private void styleCarvedButton(View btn, ReaderThemePalette palette) {
        if (btn == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(6));
        gd.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
        gd.setStroke((int) dpToPx(1), palette.carveBorder);
        btn.setBackground(gd);
    }

    private void styleCapsuleContainer(View container, ReaderThemePalette palette) {
        if (container == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(999));
        gd.setColor(palette.isDark ? 0x0FFFFFFF : 0x09000000);
        gd.setStroke((int) dpToPx(1), palette.carveBorder);
        container.setBackground(gd);
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }
}
