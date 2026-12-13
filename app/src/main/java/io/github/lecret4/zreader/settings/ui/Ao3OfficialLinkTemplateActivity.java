package io.github.lecret4.zreader.settings.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.ui.Ao3OfficialLinkTemplateHelper;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.AdaptiveOptionTextView;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.Objects;

/**
 * 自定义官网链接模板编辑页面 (Ao3OfficialLinkTemplateActivity)
 * <p>
 * 提供「页面类型（正文/目录/下载）+ 常用参数开关」与「自由编辑框」的双向实时同步，
 * 并通过中立示例作品实时预览最终生成的官网链接。
 */
public class Ao3OfficialLinkTemplateActivity extends BaseActivity implements Themable {

    public static final String EXTRA_CURRENT_TEMPLATE = "extra_current_template";
    public static final String EXTRA_RESULT_TEMPLATE = "extra_result_template";

    private static final String SAMPLE_WORK_ID = "123456";
    private static final String SAMPLE_WORK_TITLE = "Sample Work";

    private String initialTemplate = Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE;
    private boolean isSyncingUi = false;
    private ThemePalette currentPalette;

    private Toolbar toolbar;
    private View toolbarDivider;
    private TextView tvLivePreview;
    private TextView tvValidationError;
    private TextInputEditText etTemplate;

    private AdaptiveOptionTextView btnModeBody;
    private AdaptiveOptionTextView btnModeNavigate;
    private AdaptiveOptionTextView btnModeDownload;

    private LinearLayout layoutDownloadFormatSection;
    private AdaptiveOptionTextView[] btnDownloadFormats;

    private View rowParamSkipAdult;
    private View rowParamFullWork;
    private View rowParamDisableStyle;
    private View rowParamComments;

    private SwitchMaterial switchSkipAdult;
    private SwitchMaterial switchFullWork;
    private SwitchMaterial switchDisableStyle;
    private SwitchMaterial switchComments;

    private MaterialButton btnReset;

    @NonNull
    public static Intent createIntent(@NonNull Context context, @Nullable String currentTemplate) {
        Intent intent = new Intent(context, Ao3OfficialLinkTemplateActivity.class);
        intent.putExtra(EXTRA_CURRENT_TEMPLATE, currentTemplate);
        return intent;
    }

    public static boolean applyTemplateResult(@Nullable SettingManager settingsManager,
                                              @Nullable io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator scopeCoordinator,
                                              @Nullable Intent data) {
        if (settingsManager == null || data == null || !data.hasExtra(EXTRA_RESULT_TEMPLATE)) {
            return false;
        }
        String tpl = data.getStringExtra(EXTRA_RESULT_TEMPLATE);
        if (tpl == null) {
            return false;
        }
        io.github.lecret4.zreader.settings.model.SettingContext ctx = (scopeCoordinator != null)
                ? scopeCoordinator.getCurrentSettingContext()
                : io.github.lecret4.zreader.settings.model.SettingContext.global();
        if (ctx.isGlobal() && Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE.equals(tpl)) {
            settingsManager.set(SettingKey.AO3_CARD_OFFICIAL_LINK_TEMPLATE, null, ctx);
        } else {
            settingsManager.set(SettingKey.AO3_CARD_OFFICIAL_LINK_TEMPLATE, tpl, ctx);
        }
        return true;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_official_link_template);

        initIntentData();
        initViews();
        setupListeners();

        isSyncingUi = true;
        etTemplate.setText(initialTemplate);
        if (etTemplate.getText() != null) {
            etTemplate.setSelection(etTemplate.getText().length());
        }
        isSyncingUi = false;

        syncBuilderFromText(initialTemplate);
        updatePreviewAndResult(initialTemplate);
        setResult(RESULT_CANCELED);
        ThemeManager.getInstance(this).register(this);
    }

    private void initIntentData() {
        Intent intent = getIntent();
        String raw = intent != null ? intent.getStringExtra(EXTRA_CURRENT_TEMPLATE) : null;
        if (raw == null || raw.trim().isEmpty()) {
            SettingManager sm = AppServices.getSettingManager();
            if (sm != null) {
                raw = sm.get(SettingKey.AO3_CARD_OFFICIAL_LINK_TEMPLATE, String.class,
                        Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE);
            }
        }
        initialTemplate = (raw != null && !raw.trim().isEmpty())
                ? raw.trim()
                : Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE;
    }

    private void initViews() {
        toolbar = findViewById(R.id.toolbar_link_template);
        toolbarDivider = findViewById(R.id.divider_link_template_toolbar);
        toolbar.setTitle(R.string.link_template_edit_title);
        toolbar.setNavigationOnClickListener(v -> finish());

        tvLivePreview = findViewById(R.id.tv_link_live_preview);
        tvValidationError = findViewById(R.id.tv_link_validation_error);
        etTemplate = findViewById(R.id.et_link_template_content);

        btnModeBody = findViewById(R.id.btn_link_mode_body);
        btnModeNavigate = findViewById(R.id.btn_link_mode_navigate);
        btnModeDownload = findViewById(R.id.btn_link_mode_download);

        float density = getResources().getDisplayMetrics().density;
        int modeH = Math.round(38 * density);
        int modePadH = Math.round(8 * density);
        int modePadV = Math.round(4 * density);
        btnModeBody.configureAdaptive(11f, 13.5f, modePadH, modePadV, modeH);
        btnModeNavigate.configureAdaptive(11f, 13.5f, modePadH, modePadV, modeH);
        btnModeDownload.configureAdaptive(11f, 13.5f, modePadH, modePadV, modeH);

        layoutDownloadFormatSection = findViewById(R.id.layout_link_download_format_section);
        btnDownloadFormats = new AdaptiveOptionTextView[] {
                findViewById(R.id.btn_dl_fmt_epub),
                findViewById(R.id.btn_dl_fmt_pdf),
                findViewById(R.id.btn_dl_fmt_mobi),
                findViewById(R.id.btn_dl_fmt_azw3),
                findViewById(R.id.btn_dl_fmt_html)
        };
        int fmtH = Math.round(34 * density);
        int fmtPadH = Math.round(4 * density);
        for (AdaptiveOptionTextView fmtBtn : btnDownloadFormats) {
            if (fmtBtn != null) {
                fmtBtn.configureAdaptive(9.5f, 12f, fmtPadH, modePadV, fmtH);
            }
        }

        rowParamSkipAdult = findViewById(R.id.row_param_skip_adult);
        rowParamFullWork = findViewById(R.id.row_param_full_work);
        rowParamDisableStyle = findViewById(R.id.row_param_disable_style);
        rowParamComments = findViewById(R.id.row_param_comments);

        switchSkipAdult = findViewById(R.id.switch_param_skip_adult);
        switchFullWork = findViewById(R.id.switch_param_full_work);
        switchDisableStyle = findViewById(R.id.switch_param_disable_style);
        switchComments = findViewById(R.id.switch_param_comments);

        btnReset = findViewById(R.id.btn_reset_link_template);
    }

    private void setupListeners() {
        btnModeBody.setOnClickListener(v -> mutateTemplate(state ->
                state.pageMode = Ao3OfficialLinkTemplateHelper.PageMode.BODY));
        btnModeNavigate.setOnClickListener(v -> mutateTemplate(state ->
                state.pageMode = Ao3OfficialLinkTemplateHelper.PageMode.NAVIGATE));
        btnModeDownload.setOnClickListener(v -> mutateTemplate(state ->
                state.pageMode = Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD));

        for (int i = 0; i < btnDownloadFormats.length; i++) {
            final String fmt = Ao3OfficialLinkTemplateHelper.DOWNLOAD_FORMATS.get(i);
            AdaptiveOptionTextView btn = btnDownloadFormats[i];
            if (btn != null) {
                btn.setOnClickListener(v -> mutateTemplate(state -> {
                    state.pageMode = Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD;
                    state.downloadFormat = fmt;
                }));
            }
        }

        bindParamRowAndSwitch(rowParamSkipAdult, switchSkipAdult,
                (state, checked) -> state.skipAdultWarning = checked);
        bindParamRowAndSwitch(rowParamFullWork, switchFullWork,
                (state, checked) -> state.viewFullWork = checked);
        bindParamRowAndSwitch(rowParamDisableStyle, switchDisableStyle,
                (state, checked) -> state.disableStyle = checked);
        bindParamRowAndSwitch(rowParamComments, switchComments,
                (state, checked) -> state.jumpToComments = checked);

        etTemplate.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncingUi) return;
                String current = s != null ? s.toString() : "";
                syncBuilderFromText(current);
                updatePreviewAndResult(current);
            }
        });

        btnReset.setOnClickListener(v -> new ZReaderConfirmDialog.Builder(this)
                .setTitle(R.string.link_template_reset_dialog_title)
                .setMessage(R.string.link_template_reset_confirm)
                .setDangerous(true)
                .setPositiveButton(R.string.common_reset, dialog -> {
                    applyBuilderOutput(Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE);
                    Toast.makeText(this, R.string.link_template_reset_success, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show());
    }

    private interface TemplateMutator {
        void mutate(@NonNull Ao3OfficialLinkTemplateHelper.ParsedTemplate state);
    }

    private interface ParamMutator {
        void mutate(@NonNull Ao3OfficialLinkTemplateHelper.ParsedTemplate state, boolean checked);
    }

    private void bindParamRowAndSwitch(@Nullable View row,
                                       @Nullable SwitchMaterial sw,
                                       @NonNull ParamMutator mutator) {
        if (sw == null) return;
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingUi) return;
            mutateTemplate(state -> mutator.mutate(state, isChecked));
        });
        if (row != null) {
            row.setOnClickListener(v -> {
                if (sw.isEnabled()) {
                    sw.toggle();
                }
            });
        }
    }

    private void mutateTemplate(@NonNull TemplateMutator mutator) {
        String currentText = readTemplateInput();
        Ao3OfficialLinkTemplateHelper.ParsedTemplate state = Ao3OfficialLinkTemplateHelper.parse(currentText);
        mutator.mutate(state);
        String rebuilt = Ao3OfficialLinkTemplateHelper.build(state);
        applyBuilderOutput(rebuilt);
    }

    private void applyBuilderOutput(@NonNull String rebuilt) {
        isSyncingUi = true;
        etTemplate.setText(rebuilt);
        if (etTemplate.getText() != null) {
            etTemplate.setSelection(etTemplate.getText().length());
        }
        isSyncingUi = false;

        syncBuilderFromText(rebuilt);
        updatePreviewAndResult(rebuilt);
    }

    private void syncBuilderFromText(@Nullable String rawText) {
        Ao3OfficialLinkTemplateHelper.ParsedTemplate state = Ao3OfficialLinkTemplateHelper.parse(rawText);
        boolean wasSyncing = isSyncingUi;
        isSyncingUi = true;

        layoutDownloadFormatSection.setVisibility(
                state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD ? View.VISIBLE : View.GONE
        );

        switchSkipAdult.setChecked(state.skipAdultWarning);
        boolean isBody = state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.BODY;
        switchFullWork.setChecked(isBody && state.viewFullWork);
        switchDisableStyle.setChecked(isBody && state.disableStyle);
        switchComments.setChecked(isBody && state.jumpToComments);

        setParamRowEnabled(rowParamFullWork, switchFullWork, isBody);
        setParamRowEnabled(rowParamDisableStyle, switchDisableStyle, isBody);
        setParamRowEnabled(rowParamComments, switchComments, isBody);

        updateOptionButtonStyles(state);
        isSyncingUi = wasSyncing;
    }

    private void setParamRowEnabled(@Nullable View row, @Nullable SwitchMaterial sw, boolean enabled) {
        if (row != null) {
            row.setAlpha(enabled ? 1.0f : 0.38f);
            row.setEnabled(enabled);
        }
        if (sw != null) {
            sw.setEnabled(enabled);
        }
    }

    private void updateOptionButtonStyles(@NonNull Ao3OfficialLinkTemplateHelper.ParsedTemplate state) {
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = getResources().getDisplayMetrics().density;

        styleOptionButton(btnModeBody, state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.BODY, palette, density);
        styleOptionButton(btnModeNavigate, state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.NAVIGATE, palette, density);
        styleOptionButton(btnModeDownload, state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD, palette, density);

        for (int i = 0; i < btnDownloadFormats.length; i++) {
            AdaptiveOptionTextView btn = btnDownloadFormats[i];
            if (btn == null) continue;
            String fmt = Ao3OfficialLinkTemplateHelper.DOWNLOAD_FORMATS.get(i);
            boolean selected = state.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD
                    && fmt.equalsIgnoreCase(state.downloadFormat);
            styleOptionButton(btn, selected, palette, density);
        }
    }

    private static void styleOptionButton(@Nullable AdaptiveOptionTextView btn,
                                          boolean selected,
                                          @NonNull ThemePalette palette,
                                          float density) {
        if (btn == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(8 * density);
        if (selected) {
            bg.setColor(ColorUtils.setAlphaComponent(palette.accent, 24));
            bg.setStroke(Math.max(1, (int) (1.2f * density)), palette.accent);
            btn.setTextColor(palette.accent);
            btn.setTypeface(null, Typeface.BOLD);
        } else {
            bg.setColor(palette.surfaceBg);
            bg.setStroke(Math.max(1, (int) (0.8f * density)), palette.divider);
            btn.setTextColor(palette.textSecondary);
            btn.setTypeface(null, Typeface.NORMAL);
        }
        btn.setBackground(bg);
    }

    private void updatePreviewAndResult(@Nullable String rawText) {
        Ao3OfficialLinkTemplateHelper.ValidationError err = Ao3OfficialLinkTemplateHelper.validateTemplate(rawText);
        if (err != Ao3OfficialLinkTemplateHelper.ValidationError.NONE) {
            tvValidationError.setVisibility(View.VISIBLE);
            tvValidationError.setText(resolveErrorText(err));
            tvLivePreview.setText(rawText != null ? rawText.trim() : "");
            setResult(RESULT_CANCELED);
            return;
        }

        tvValidationError.setVisibility(View.GONE);
        String previewUrl = Ao3OfficialLinkTemplateHelper.renderUrl(
                rawText, SAMPLE_WORK_ID, SAMPLE_WORK_TITLE, false);
        tvLivePreview.setText(previewUrl);

        String normalized = rawText.trim();
        if (Objects.equals(normalized, initialTemplate)) {
            setResult(RESULT_CANCELED);
        } else {
            Intent data = new Intent();
            data.putExtra(EXTRA_RESULT_TEMPLATE, normalized);
            setResult(RESULT_OK, data);
        }
    }

    @NonNull
    private String resolveErrorText(@NonNull Ao3OfficialLinkTemplateHelper.ValidationError err) {
        switch (err) {
            case EMPTY:
                return getString(R.string.link_template_err_empty);
            case INVALID_SCHEME:
                return getString(R.string.link_template_err_scheme);
            case MISSING_HOST:
                return getString(R.string.link_template_err_host);
            case MISSING_ID:
                return getString(R.string.link_template_err_missing_id);
            default:
                return "";
        }
    }

    @NonNull
    private String readTemplateInput() {
        return (etTemplate != null && etTemplate.getText() != null)
                ? etTemplate.getText().toString()
                : "";
    }

    @Override
    public void finish() {
        String current = readTemplateInput();
        Ao3OfficialLinkTemplateHelper.ValidationError err = Ao3OfficialLinkTemplateHelper.validateTemplate(current);
        if (err != Ao3OfficialLinkTemplateHelper.ValidationError.NONE) {
            setResult(RESULT_CANCELED);
            Toast.makeText(this, R.string.link_template_invalid_not_saved, Toast.LENGTH_SHORT).show();
        } else {
            updatePreviewAndResult(current);
        }
        super.finish();
    }

    @Override
    protected void onDestroy() {
        ThemeManager.getInstance(this).unregister(this);
        super.onDestroy();
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);

        View root = findViewById(R.id.link_template_root_layout);
        if (root != null) root.setBackgroundColor(palette.primaryBg);

        if (toolbar != null) {
            toolbar.setBackgroundColor(palette.barBg);
            toolbar.setTitleTextColor(palette.primaryText);
            if (toolbar.getNavigationIcon() != null) {
                toolbar.getNavigationIcon().setTint(palette.primaryText);
            }
        }
        ThemeBinder.bindDivider(palette.divider, toolbarDivider);

        MaterialCardView tipCard = findViewById(R.id.card_link_tips);
        if (tipCard != null) {
            tipCard.setCardBackgroundColor(palette.surfaceBg);
            tipCard.setStrokeColor(palette.divider);
        }
        ThemeBinder.bindCard(findViewById(R.id.card_link_preview), palette.cardBg, palette.divider);
        ThemeBinder.bindCard(findViewById(R.id.card_link_builder), palette.cardBg, palette.divider);
        ThemeBinder.bindCard(findViewById(R.id.card_link_edit), palette.cardBg, palette.divider);

        ImageView tipsIcon = findViewById(R.id.iv_link_tips_icon);
        if (tipsIcon != null) tipsIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        TextView tipsBadge = findViewById(R.id.tv_link_tips_badge);
        if (tipsBadge != null) tipsBadge.setTextColor(palette.accent);
        TextView tipsDesc = findViewById(R.id.tv_link_tips_desc);
        if (tipsDesc != null) tipsDesc.setTextColor(palette.textSecondary);

        ThemeBinder.bindTextColor(palette.textSecondary,
                findViewById(R.id.tv_link_preview_label),
                findViewById(R.id.tv_link_mode_label),
                findViewById(R.id.tv_link_download_format_label),
                findViewById(R.id.tv_link_params_label),
                findViewById(R.id.tv_param_skip_adult_desc),
                findViewById(R.id.tv_param_full_work_desc),
                findViewById(R.id.tv_param_disable_style_desc),
                findViewById(R.id.tv_param_comments_desc));

        ThemeBinder.bindTextColor(palette.primaryText,
                findViewById(R.id.tv_param_skip_adult_title),
                findViewById(R.id.tv_param_full_work_title),
                findViewById(R.id.tv_param_disable_style_title),
                findViewById(R.id.tv_param_comments_title),
                findViewById(R.id.tv_link_edit_label));

        if (tvLivePreview != null) {
            tvLivePreview.setBackgroundColor(palette.surfaceBg);
            tvLivePreview.setTextColor(palette.primaryText);
        }

        if (etTemplate != null) {
            etTemplate.setTextColor(palette.primaryText);
            etTemplate.setHintTextColor(palette.textMuted);
        }

        applySwitchTheme(switchSkipAdult, palette);
        applySwitchTheme(switchFullWork, palette);
        applySwitchTheme(switchDisableStyle, palette);
        applySwitchTheme(switchComments, palette);

        updateOptionButtonStyles(Ao3OfficialLinkTemplateHelper.parse(readTemplateInput()));
    }

    private static void applySwitchTheme(@Nullable SwitchMaterial sw, @NonNull ThemePalette palette) {
        if (sw == null) return;
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_checked },
                new int[] {}
        };
        int[] thumbColors = new int[] {
                palette.accent,
                palette.isDark ? Color.parseColor("#CBD5E1") : Color.WHITE
        };
        int[] trackColors = new int[] {
                ColorUtils.setAlphaComponent(palette.accent, 0x66),
                ColorUtils.setAlphaComponent(palette.textMuted, 0x44)
        };
        sw.setThumbTintList(new ColorStateList(states, thumbColors));
        sw.setTrackTintList(new ColorStateList(states, trackColors));
    }
}
