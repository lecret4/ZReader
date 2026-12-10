package io.github.lecret4.zreader.reader.drawer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.reader.helper.ReaderTouchFeedbackHelper;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.DialogSelectViewTemplate;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.AIProfileManager;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.translation.model.Language;

/**
 * 翻译抽屉视图组件 (ReaderDrawerTranslateView)
 * 职责：
 * 1. 管理翻译抽屉 (sheetTranslate) 内语言对/模型信息条、翻译整本/清除缓存按键、配置超链与 50px Hero 核心按键；
 * 2. 消费抽屉内空白区域点击，避免误收起；
 * 3. 随全局调色盘平滑应用各主题色，维持比例和谐质感。
 */
public class ReaderDrawerTranslateView {

    public interface OnTranslateActionListener {
        void onToggleTranslationRequested();
        void onTranslateEntireBookRequested();
        void onClearTranslationCacheRequested();
        void onConfigureTranslationRequested();
        void onOpenTranslationSettingsRequested();
        void onSourceLanguageChanged(@NonNull String sourceLangCode);
        void onTargetLanguageChanged(@NonNull String targetLangCode);
    }

    private final Context context;
    private final View sheetTranslate;
    private final OnTranslateActionListener listener;

    private final RelativeLayout stripTransInfo;
    private final TextView tvTransSrcLang;
    private final ImageView ivTransArrow;
    private final TextView tvTransTgtLang;
    private final TextView tvTransModelChip;

    private final View btnTransWholeBook;
    private final ImageView ivTransWhole;
    private final TextView tvTransWhole;

    private final View btnTransClearCache;
    private final ImageView ivTransClear;
    private final TextView tvTransClear;

    private final View btnTransConfigLink;
    private final ImageView ivTransConfigGear;
    private final TextView tvTransConfigText;

    private final LinearLayout btnTransHero;
    private final ImageView ivTransHeroIcon;
    private final TextView tvTransHeroText;

    private ReaderThemePalette currentPalette;
    private boolean isTranslationActive = false;

    public ReaderDrawerTranslateView(@NonNull View root, @NonNull OnTranslateActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        View pageView = root.findViewById(R.id.page_drawer_translate);
        this.sheetTranslate = (pageView != null) ? pageView : (root.findViewById(R.id.sheet_translate) != null ? root.findViewById(R.id.sheet_translate) : root);
        this.stripTransInfo = root.findViewById(R.id.strip_trans_info);
        this.tvTransSrcLang = root.findViewById(R.id.tv_trans_src_lang);
        this.ivTransArrow = root.findViewById(R.id.iv_trans_arrow);
        this.tvTransTgtLang = root.findViewById(R.id.tv_trans_tgt_lang);
        this.tvTransModelChip = root.findViewById(R.id.tv_trans_model_chip);

        this.btnTransWholeBook = root.findViewById(R.id.btn_trans_whole_book);
        this.ivTransWhole = root.findViewById(R.id.iv_trans_whole);
        this.tvTransWhole = root.findViewById(R.id.tv_trans_whole);

        this.btnTransClearCache = root.findViewById(R.id.btn_trans_clear_cache);
        this.ivTransClear = root.findViewById(R.id.iv_trans_clear);
        this.tvTransClear = root.findViewById(R.id.tv_trans_clear);

        this.btnTransConfigLink = root.findViewById(R.id.btn_trans_config_link);
        this.ivTransConfigGear = root.findViewById(R.id.iv_trans_config_gear);
        this.tvTransConfigText = root.findViewById(R.id.tv_trans_config_text);

        this.btnTransHero = root.findViewById(R.id.btn_trans_hero);
        this.ivTransHeroIcon = root.findViewById(R.id.iv_trans_hero_icon);
        this.tvTransHeroText = root.findViewById(R.id.tv_trans_hero_text);

        // 消费抽屉内空白区域触摸，阻止事件穿透到遮罩层收起抽屉
        if (sheetTranslate != null) {
            sheetTranslate.setClickable(true);
            sheetTranslate.setFocusable(false);
            sheetTranslate.setFocusableInTouchMode(false);
            sheetTranslate.setOnTouchListener((v, event) -> true);
            sheetTranslate.setOnClickListener(v -> {});
        }

        initListeners();
    }

    private void initListeners() {
        if (stripTransInfo != null) {
            // 仅消费顶部信息条空白区域的点击，避免穿透关闭抽屉
            stripTransInfo.setOnClickListener(v -> {});
        }
        if (tvTransSrcLang != null) {
            tvTransSrcLang.setOnClickListener(v -> showSourceLanguageDialog());
        }
        if (tvTransTgtLang != null) {
            tvTransTgtLang.setOnClickListener(v -> showTargetLanguageDialog());
        }
        if (tvTransModelChip != null) {
            tvTransModelChip.setOnClickListener(v -> {
                if (listener != null) listener.onOpenTranslationSettingsRequested();
            });
        }
        if (btnTransConfigLink != null) {
            btnTransConfigLink.setOnClickListener(v -> {
                if (listener != null) listener.onConfigureTranslationRequested();
            });
        }
        updateButtonTouchEffects();
    }

    private void showSourceLanguageDialog() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        String currentVal = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx).getCode();
        DialogSelectViewTemplate template = SettingDefinitions.TRANS_SOURCE_LANG.getViewTemplate(DialogSelectViewTemplate.class);
        template.showSelectionDialog(context, currentVal, newValue -> {
            if (listener != null && newValue != null) {
                listener.onSourceLanguageChanged(String.valueOf(newValue));
            }
        });
    }

    private void showTargetLanguageDialog() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        String currentVal = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, settingCtx, context);
        DialogSelectViewTemplate template = SettingDefinitions.TRANS_TARGET_LANG.getViewTemplate(DialogSelectViewTemplate.class);
        template.showSelectionDialog(context, currentVal, newValue -> {
            if (listener != null && newValue != null) {
                listener.onTargetLanguageChanged(String.valueOf(newValue));
            }
        });
    }

    private void updateButtonTouchEffects() {
        if (btnTransWholeBook != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnTransWholeBook, currentPalette, () -> {
                if (listener != null) listener.onTranslateEntireBookRequested();
            });
        }
        if (btnTransClearCache != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnTransClearCache, currentPalette, () -> {
                if (listener != null) listener.onClearTranslationCacheRequested();
            });
        }
        if (btnTransHero != null) {
            ReaderTouchFeedbackHelper.attachHeroTouchEffect(btnTransHero, () -> {
                if (listener != null) listener.onToggleTranslationRequested();
            });
        }
    }

    public View getView() {
        return sheetTranslate;
    }

    public void setVisibility(int visibility) {
        if (sheetTranslate != null) {
            sheetTranslate.setVisibility(visibility);
        }
    }

    private SettingManager settingsManager;
    @NonNull
    private SettingContext settingCtx = SettingContext.global();
    private boolean awaitingAiProfileLoad = false;

    public void setScopeContext(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.settingsManager = settingsManager;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        refreshTranslationSettings();
    }

    public void refreshTranslationSettings() {
        SettingManager sm = settingsManager != null ? settingsManager : AppServices.getSettingManager();
        if (sm == null) return;
        if (tvTransSrcLang != null) {
            Language srcLang = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
            tvTransSrcLang.setText(srcLang.getDisplayName(context));
        }
        if (tvTransTgtLang != null) {
            String tgt = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, settingCtx, context);
            Language tgtLang = Language.from(tgt);
            tvTransTgtLang.setText(tgtLang != Language.UNKNOWN
                    ? tgtLang.getDisplayName(context)
                    : tgt);
        }
        if (tvTransModelChip != null) {
            Object method = sm.get(SettingKey.TRANSLATION_METHOD, settingCtx);
            boolean isAiMethod = !SettingDefinitions.isLocalTranslation(method)
                    && !SettingDefinitions.isMachineTranslation(method);
            if (isAiMethod) {
                AIProfileManager aiMgr = AIProfileManager.getInstance(context);
                if (!aiMgr.isLoaded()) {
                    tvTransModelChip.setText("GPT-4o-mini");
                    if (!awaitingAiProfileLoad) {
                        awaitingAiProfileLoad = true;
                        aiMgr.runWhenLoaded(() -> {
                            awaitingAiProfileLoad = false;
                            if (tvTransModelChip != null) {
                                refreshTranslationSettings();
                            }
                        });
                    }
                    return;
                }
            }
            String engineName = TranslationUtils.resolveEngineDisplayName(sm, settingCtx);
            tvTransModelChip.setText(engineName);
        }
    }

    public void setTranslationActive(boolean isActive) {
        this.isTranslationActive = isActive;
        updateHeroButtonAppearance();
    }

    public boolean isTranslationActive() {
        return isTranslationActive;
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        this.currentPalette = palette;

        styleTransInfoStrip(stripTransInfo, palette);
        if (tvTransSrcLang != null) tvTransSrcLang.setTextColor(palette.textHeavy);
        if (ivTransArrow != null) ivTransArrow.setColorFilter(palette.textSub);
        if (tvTransTgtLang != null) tvTransTgtLang.setTextColor(palette.textHeavy);
        if (tvTransModelChip != null) {
            tvTransModelChip.setTextColor(palette.accentPrimary);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setCornerRadius(dpToPx(5));
            chipBg.setColor(palette.accentSubtle);
            tvTransModelChip.setBackground(chipBg);
        }

        styleCarvedButton(btnTransWholeBook, palette);
        if (ivTransWhole != null) ivTransWhole.setColorFilter(palette.textSub);
        if (tvTransWhole != null) tvTransWhole.setTextColor(palette.textSub);

        styleCarvedButton(btnTransClearCache, palette);
        if (ivTransClear != null) ivTransClear.setColorFilter(palette.textSub);
        if (tvTransClear != null) tvTransClear.setTextColor(palette.textSub);

        if (ivTransConfigGear != null) ivTransConfigGear.setColorFilter(palette.accentPrimary);
        if (tvTransConfigText != null) tvTransConfigText.setTextColor(palette.accentPrimary);

        updateHeroButtonAppearance();
        updateButtonTouchEffects();
    }

    private void updateHeroButtonAppearance() {
        if (tvTransHeroText != null) {
            tvTransHeroText.setText(isTranslationActive ? R.string.reader_trans_show_original : R.string.reader_trans_start);
        }
        if (btnTransHero == null) return;

        if (currentPalette == null) {
            btnTransHero.setBackgroundResource(isTranslationActive ? R.drawable.bg_trans_hero_active : R.drawable.bg_trans_hero_normal);
            if (ivTransHeroIcon != null) ivTransHeroIcon.setColorFilter(Color.WHITE);
            if (tvTransHeroText != null) tvTransHeroText.setTextColor(Color.WHITE);
            return;
        }

        int accent = currentPalette.accentPrimary;
        GradientDrawable bg;
        int fgColor;
        if (isTranslationActive) {
            bg = new GradientDrawable();
            bg.setCornerRadius(dpToPx(12));
            int tonalBg = ColorUtils.blendARGB(
                    currentPalette.drawerSurface,
                    accent,
                    currentPalette.isDark ? 0.26f : 0.14f
            );
            bg.setColor(tonalBg);
            bg.setStroke(Math.max(1, Math.round(dpToPx(1.5f))), accent);
            fgColor = accent;
        } else {
            int endColor = ColorUtils.blendARGB(accent, Color.BLACK, 0.22f);
            bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{accent, endColor});
            bg.setCornerRadius(dpToPx(12));
            fgColor = ColorUtils.calculateLuminance(accent) > 0.45 ? 0xFF14171A : Color.WHITE;
        }

        btnTransHero.setBackground(bg);
        if (ivTransHeroIcon != null) ivTransHeroIcon.setColorFilter(fgColor);
        if (tvTransHeroText != null) tvTransHeroText.setTextColor(fgColor);
    }

    private void styleTransInfoStrip(View strip, ReaderThemePalette palette) {
        if (strip == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(8));
        gd.setColor(palette.isDark ? 0x12FFFFFF : 0x0A000000);
        gd.setStroke((int) dpToPx(1), palette.carveBorder);
        strip.setBackground(gd);
    }

    private void styleCarvedButton(View btn, ReaderThemePalette palette) {
        if (btn == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(6));
        gd.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
        gd.setStroke((int) dpToPx(1), palette.carveBorder);
        btn.setBackground(gd);
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }
}
