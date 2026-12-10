package io.github.lecret4.zreader.ao3.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.data.Ao3AutocompleteEngine;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.model.Ao3FilterFieldId;
import io.github.lecret4.zreader.ao3.model.Ao3FilterLayoutConfig;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3FilterRangeHelper;
import io.github.lecret4.zreader.common.ui.AdaptiveOptionTextView;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * AO3 筛选条件快捷预设专属弹窗 (Ao3FilterPresetEditDialog)。
 * 继承自 Dialog，与 AO3 筛选器抽屉保持完全一致的纸墨底色（primaryBg）、
 * 输入框形态（surfaceBg + divider/accent 描边）与交互细节。
 */
public class Ao3FilterPresetEditDialog extends Dialog implements Themable {

    public interface OnPresetSaveListener {
        void onSave(@NonNull Ao3FilterLayoutConfig.PresetOption option);
    }

    public interface OnPresetDeleteListener {
        void onDelete(@NonNull String presetId);
    }

    public interface OnFixedOptionRenameListener {
        void onRename(@NonNull String customLabel);
    }

    private final Ao3FilterFieldId fieldId;
    private final boolean excludePage;
    private final boolean isFixedOptionRename;
    @Nullable
    private final Ao3FilterLayoutConfig.PresetOption editingPreset;
    @Nullable
    private final String fixedOptionDefaultLabel;
    @Nullable
    private final String fixedOptionInitialLabel;
    @Nullable
    private final OnPresetSaveListener saveListener;
    @Nullable
    private final OnPresetDeleteListener deleteListener;
    @Nullable
    private final OnFixedOptionRenameListener renameListener;
    private ThemePalette currentPalette;

    private View rootView;
    private View dividerHeader;
    private TextView tvTitle;
    private TextView tvDisplayNameLabel;
    private EditText etDisplayName;
    private TextView tvValueLabel;
    private TextView tvValidationError;

    private EditText etTextValue;
    private Ao3RangeInputView rangeNumeric;
    private LinearLayout layoutDateValue;
    private Ao3RangeInputView rangeDate;
    private LinearLayout gridDateUnits;
    private TextView tvDatePreview;
    private LinearLayout layoutTagValue;
    private TagFlowLayout flowTagChips;
    private EditText etTagInput;
    private RecyclerView rvTagSuggest;
    @Nullable
    private Ao3AutocompleteAdapter suggestAdapter;
    @Nullable
    private Ao3AutocompleteEngine.Session tagSession;

    private TextView btnDelete;
    private View spacerButtons;
    private TextView btnCancel;
    private TextView btnConfirm;

    private Ao3FilterRangeHelper.DateUnit selectedDateUnit = Ao3FilterRangeHelper.DateUnit.DAYS;
    private final Set<String> selectedTags = new LinkedHashSet<>();

    public static void show(@NonNull Context context,
                            @NonNull Ao3FilterFieldId fieldId,
                            boolean excludePage,
                            @Nullable Ao3FilterLayoutConfig.PresetOption editingPreset,
                            @Nullable ThemePalette customPalette,
                            @NonNull OnPresetSaveListener saveListener,
                            @Nullable OnPresetDeleteListener deleteListener) {
        Ao3FilterPresetEditDialog dialog = new Ao3FilterPresetEditDialog(
                context, fieldId, excludePage, false, editingPreset,
                null, null, customPalette, saveListener, deleteListener, null);
        dialog.show();
    }

    public static void showForFixedOption(@NonNull Context context,
                                          @NonNull Ao3FilterFieldId fieldId,
                                          @NonNull String defaultDisplayLabel,
                                          @Nullable String currentCustomLabel,
                                          @Nullable ThemePalette customPalette,
                                          @NonNull OnFixedOptionRenameListener renameListener) {
        Ao3FilterPresetEditDialog dialog = new Ao3FilterPresetEditDialog(
                context, fieldId, false, true, null,
                defaultDisplayLabel, currentCustomLabel, customPalette,
                null, null, renameListener);
        dialog.show();
    }

    private Ao3FilterPresetEditDialog(@NonNull Context context,
                                      @NonNull Ao3FilterFieldId fieldId,
                                      boolean excludePage,
                                      boolean isFixedOptionRename,
                                      @Nullable Ao3FilterLayoutConfig.PresetOption editingPreset,
                                      @Nullable String fixedOptionDefaultLabel,
                                      @Nullable String fixedOptionInitialLabel,
                                      @Nullable ThemePalette initialPalette,
                                      @Nullable OnPresetSaveListener saveListener,
                                      @Nullable OnPresetDeleteListener deleteListener,
                                      @Nullable OnFixedOptionRenameListener renameListener) {
        super(context);
        this.fieldId = fieldId;
        this.excludePage = excludePage;
        this.isFixedOptionRename = isFixedOptionRename;
        this.editingPreset = editingPreset;
        this.fixedOptionDefaultLabel = fixedOptionDefaultLabel;
        this.fixedOptionInitialLabel = fixedOptionInitialLabel;
        this.currentPalette = initialPalette;
        this.saveListener = saveListener;
        this.deleteListener = deleteListener;
        this.renameListener = renameListener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_ao3_filter_preset_edit);
        setCanceledOnTouchOutside(true);

        initViews();
        bindInitialData();
        applyTheme(resolveActivePalette());
        configureWindow();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ThemeManager.getInstance(getContext()).register(this);
        ThemePalette palette = resolveActivePalette();
        applyTheme(palette);
        configureWindow();
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(getContext(), getWindow());
    }

    @Override
    protected void onStop() {
        if (tagSession != null) {
            tagSession.cancel();
        }
        ThemeManager.getInstance(getContext()).unregister(this);
        super.onStop();
    }

    private void initViews() {
        rootView = findViewById(R.id.ll_preset_dialog_root);
        dividerHeader = findViewById(R.id.divider_preset_header);
        tvTitle = findViewById(R.id.tv_preset_dialog_title);
        tvDisplayNameLabel = findViewById(R.id.tv_preset_display_name_label);
        etDisplayName = findViewById(R.id.et_preset_display_name);
        tvValueLabel = findViewById(R.id.tv_preset_value_label);
        tvValidationError = findViewById(R.id.tv_preset_validation_error);

        etTextValue = findViewById(R.id.et_preset_text_value);
        rangeNumeric = findViewById(R.id.range_preset_numeric_value);
        layoutDateValue = findViewById(R.id.layout_preset_date_value);
        rangeDate = findViewById(R.id.range_preset_date_value);
        gridDateUnits = findViewById(R.id.grid_preset_date_units);
        tvDatePreview = findViewById(R.id.tv_preset_date_preview);
        layoutTagValue = findViewById(R.id.layout_preset_tag_value);
        flowTagChips = findViewById(R.id.flow_preset_tag_chips);
        etTagInput = findViewById(R.id.et_preset_tag_input);
        rvTagSuggest = findViewById(R.id.rv_preset_tag_suggest);

        btnDelete = findViewById(R.id.btn_preset_delete);
        spacerButtons = findViewById(R.id.spacer_preset_buttons);
        btnCancel = findViewById(R.id.btn_preset_cancel);
        btnConfirm = findViewById(R.id.btn_preset_confirm);

        tvTitle.setText(fieldId.getLabelRes());
        tvDisplayNameLabel.setText(isFixedOptionRename
                ? R.string.ao3_filter_preset_label_display_name_fixed
                : R.string.ao3_filter_preset_label_display_name);
        if (isFixedOptionRename) {
            tvValueLabel.setVisibility(View.GONE);
        }
        etDisplayName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        etDisplayName.setOnFocusChangeListener((v, hasFocus) ->
                styleDrawerInputBox(etDisplayName, resolveActivePalette(), hasFocus));

        TouchEffectHelper.attach(btnCancel, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                (v, isPressed) -> styleTextActionButton(btnCancel,
                        resolveActivePalette().textSecondary, resolveActivePalette().primaryText,
                        resolveActivePalette().surfaceBg, isPressed),
                v -> dismiss());

        boolean showDelete = (!isFixedOptionRename && editingPreset != null && deleteListener != null);
        btnDelete.setVisibility(showDelete ? View.VISIBLE : View.GONE);
        spacerButtons.setVisibility(showDelete ? View.VISIBLE : View.GONE);
        if (showDelete) {
            TouchEffectHelper.attach(btnDelete, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> styleTextActionButton(btnDelete,
                            resolveActivePalette().errorInfo, resolveActivePalette().errorInfo,
                            resolveActivePalette().surfaceBg, isPressed),
                    v -> {
                        if (editingPreset != null && deleteListener != null) {
                            deleteListener.onDelete(editingPreset.getId());
                        }
                        dismiss();
                    });
        }

        TouchEffectHelper.attach(btnConfirm, TouchEffectHelper.SCALE_TILE, 1.0f,
                (v, isPressed) -> styleConfirmButton(resolveActivePalette(), isPressed),
                v -> handleSave());
    }

    private void bindInitialData() {
        if (isFixedOptionRename) {
            etDisplayName.setHint(fixedOptionDefaultLabel != null ? fixedOptionDefaultLabel : "");
            if (fixedOptionInitialLabel != null && !fixedOptionInitialLabel.trim().isEmpty()) {
                String trimmed = fixedOptionInitialLabel.trim();
                etDisplayName.setText(trimmed);
                etDisplayName.setSelection(trimmed.length());
            }
            return;
        }

        if (editingPreset != null && !editingPreset.getLabel().isEmpty()) {
            etDisplayName.setText(editingPreset.getLabel());
            etDisplayName.setSelection(editingPreset.getLabel().length());
        }

        switch (fieldId.getKind()) {
            case NUMERIC_RANGE: {
                rangeNumeric.setVisibility(View.VISIBLE);
                if (editingPreset != null) {
                    Ao3FilterRangeHelper.NumericRange parsed = Ao3FilterRangeHelper.parseNumericRule(
                            editingPreset.getPrimaryValue());
                    rangeNumeric.setRange(parsed.min, parsed.max);
                } else {
                    rangeNumeric.setRange(0L, null);
                }
                rangeNumeric.setOnRangeChangeListener((min, max) -> tvValidationError.setVisibility(View.GONE));
                break;
            }
            case DATE: {
                layoutDateValue.setVisibility(View.VISIBLE);
                if (editingPreset != null) {
                    Ao3FilterRangeHelper.DateRange parsed = Ao3FilterRangeHelper.parseDateRule(
                            editingPreset.getPrimaryValue());
                    selectedDateUnit = parsed.unit;
                    rangeDate.setRange(parsed.min, parsed.max);
                } else {
                    selectedDateUnit = Ao3FilterRangeHelper.DateUnit.DAYS;
                    rangeDate.setRange(0L, null);
                }
                rangeDate.setOnRangeChangeListener((min, max) -> {
                    tvValidationError.setVisibility(View.GONE);
                    updateDatePreviewText(resolveActivePalette());
                });
                break;
            }
            case TAG_LIST: {
                layoutTagValue.setVisibility(View.VISIBLE);
                etTagInput.setHint("");
                if (editingPreset != null) {
                    selectedTags.addAll(editingPreset.getValues());
                }

                Ao3AutocompleteEngine.Scope scope = resolveAutocompleteScope(fieldId);
                tagSession = Ao3DataManager.getInstance(getContext())
                        .getAutocompleteEngine()
                        .createSession(260L);
                suggestAdapter = new Ao3AutocompleteAdapter(getContext());
                rvTagSuggest.setLayoutManager(new LinearLayoutManager(getContext()));
                rvTagSuggest.setNestedScrollingEnabled(false);
                rvTagSuggest.setAdapter(suggestAdapter);

                suggestAdapter.setClickListener(item -> {
                    String val = item.getCondition().getTextValue();
                    if (val != null && !val.trim().isEmpty()) {
                        selectedTags.add(val.trim());
                        renderPresetTagChips(resolveActivePalette());
                        tvValidationError.setVisibility(View.GONE);
                    }
                    etTagInput.setText("");
                    rvTagSuggest.setVisibility(View.GONE);
                    if (tagSession != null) {
                        tagSession.cancel();
                    }
                });

                etTagInput.setOnFocusChangeListener((v, hasFocus) -> {
                    styleDrawerInputBox(etTagInput, resolveActivePalette(), hasFocus);
                    if (hasFocus) {
                        String q = etTagInput.getText() != null ? etTagInput.getText().toString() : "";
                        queryPresetTagSuggest(q, scope);
                    } else {
                        rvTagSuggest.setVisibility(View.GONE);
                    }
                });

                etTagInput.setOnEditorActionListener((v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_DONE
                            || actionId == EditorInfo.IME_ACTION_SEARCH
                            || actionId == EditorInfo.IME_ACTION_GO
                            || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                        String val = etTagInput.getText() != null ? etTagInput.getText().toString().trim() : "";
                        if (!val.isEmpty()) {
                            selectedTags.add(val);
                            renderPresetTagChips(resolveActivePalette());
                            tvValidationError.setVisibility(View.GONE);
                            etTagInput.setText("");
                            rvTagSuggest.setVisibility(View.GONE);
                            if (tagSession != null) {
                                tagSession.cancel();
                            }
                            return true;
                        }
                    }
                    return false;
                });

                etTagInput.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (etTagInput.hasFocus()) {
                            queryPresetTagSuggest(s.toString(), scope);
                        }
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                break;
            }
            case LANGUAGE:
            case TEXT:
            default: {
                etTextValue.setVisibility(View.VISIBLE);
                int hintRes = resolveTextOrLanguageHintRes(fieldId, excludePage);
                if (hintRes != 0) {
                    etTextValue.setHint(hintRes);
                }
                if (editingPreset != null) {
                    etTextValue.setText(editingPreset.getPrimaryValue());
                    etTextValue.setSelection(editingPreset.getPrimaryValue().length());
                }
                etTextValue.setOnFocusChangeListener((v, hasFocus) ->
                        styleDrawerInputBox(etTextValue, resolveActivePalette(), hasFocus));
                etTextValue.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        tvValidationError.setVisibility(View.GONE);
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                break;
            }
        }
    }

    private void handleSave() {
        String displayName = etDisplayName.getText() != null ? etDisplayName.getText().toString().trim() : "";
        if (isFixedOptionRename) {
            if (renameListener != null) {
                renameListener.onRename(displayName);
            }
            dismiss();
            return;
        }
        String existingId = editingPreset != null ? editingPreset.getId() : null;

        Ao3FilterLayoutConfig.PresetOption result;
        switch (fieldId.getKind()) {
            case NUMERIC_RANGE: {
                Ao3FilterRangeHelper.NumericRange r = rangeNumeric.getNormalizedRange();
                String compiled = Ao3FilterRangeHelper.compileNumericRule(r.min, r.max);
                if (compiled.isEmpty()) {
                    tvValidationError.setText(R.string.ao3_filter_preset_err_empty_range);
                    tvValidationError.setVisibility(View.VISIBLE);
                    return;
                }
                result = Ao3FilterLayoutConfig.PresetOption.createSingle(existingId, displayName, compiled);
                break;
            }
            case DATE: {
                Ao3FilterRangeHelper.NumericRange r = rangeDate.getNormalizedRange();
                String compiled = Ao3FilterRangeHelper.compileDateRule(r.min, r.max, selectedDateUnit);
                if (compiled.isEmpty()) {
                    tvValidationError.setText(R.string.ao3_filter_preset_err_empty_date);
                    tvValidationError.setVisibility(View.VISIBLE);
                    return;
                }
                result = Ao3FilterLayoutConfig.PresetOption.createSingle(existingId, displayName, compiled);
                break;
            }
            case TAG_LIST: {
                String left = etTagInput.getText() != null ? etTagInput.getText().toString().trim() : "";
                if (!left.isEmpty()) {
                    selectedTags.add(left);
                }
                if (selectedTags.isEmpty()) {
                    tvValidationError.setText(R.string.ao3_filter_preset_err_empty_value);
                    tvValidationError.setVisibility(View.VISIBLE);
                    return;
                }
                result = Ao3FilterLayoutConfig.PresetOption.createMulti(
                        existingId, displayName, new ArrayList<>(selectedTags));
                break;
            }
            case LANGUAGE:
            case TEXT:
            default: {
                String textVal = etTextValue.getText() != null ? etTextValue.getText().toString().trim() : "";
                if (textVal.isEmpty()) {
                    tvValidationError.setText(R.string.ao3_filter_preset_err_empty_value);
                    tvValidationError.setVisibility(View.VISIBLE);
                    return;
                }
                result = Ao3FilterLayoutConfig.PresetOption.createSingle(existingId, displayName, textVal);
                break;
            }
        }

        if (saveListener != null) {
            saveListener.onSave(result);
        }
        dismiss();
    }

    private void renderDateUnitButtons(@NonNull ThemePalette palette) {
        Context ctx = getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        gridDateUnits.removeAllViews();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int gapPx = (int) (6 * density);
        int minHeightPx = (int) (32 * density);
        int padH = (int) (6 * density);
        int padV = (int) (4 * density);
        int radiusPx = (int) (6 * density);
        int normalStroke = Math.max(1, Math.round(1.0f * density));

        Ao3FilterRangeHelper.DateUnit[] units = Ao3FilterRangeHelper.DateUnit.values();
        for (int i = 0; i < units.length; i++) {
            Ao3FilterRangeHelper.DateUnit unit = units[i];
            AdaptiveOptionTextView btn = new AdaptiveOptionTextView(ctx);
            btn.configureAdaptive(9.5f, 11.5f, padH, padV, minHeightPx);
            btn.setText(unit.getButtonLabelRes());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) {
                lp.setMarginStart(gapPx);
            }
            btn.setLayoutParams(lp);

            boolean selected = (selectedDateUnit == unit);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radiusPx);
            if (selected) {
                btn.setTextColor(Color.WHITE);
                btn.setTypeface(null, Typeface.BOLD);
                bg.setColor(palette.accent);
                bg.setStroke(0, 0);
            } else {
                btn.setTextColor(palette.textSecondary);
                btn.setTypeface(null, Typeface.NORMAL);
                bg.setColor(palette.surfaceBg);
                bg.setStroke(normalStroke, palette.divider);
            }
            btn.setBackground(bg);

            TouchEffectHelper.attach(btn, TouchEffectHelper.SCALE_TILE, v -> {
                if (selectedDateUnit != unit) {
                    selectedDateUnit = unit;
                    ThemePalette p = resolveActivePalette();
                    renderDateUnitButtons(p);
                    updateDatePreviewText(p);
                }
            });
            row.addView(btn);
        }
        gridDateUnits.addView(row);
    }

    private void updateDatePreviewText(@NonNull ThemePalette palette) {
        if (tvDatePreview == null || rangeDate == null) return;
        long min = rangeDate.getRawMinValue();
        Long max = rangeDate.getRawMaxValue();
        tvDatePreview.setText(Ao3FilterRangeHelper.buildDatePreviewText(
                getContext(), min, max, selectedDateUnit));
        tvDatePreview.setTextColor(palette.textSecondary);
    }

    private void renderPresetTagChips(@NonNull ThemePalette palette) {
        flowTagChips.removeAllViews();
        if (selectedTags.isEmpty()) {
            flowTagChips.setVisibility(View.GONE);
            return;
        }
        flowTagChips.setVisibility(View.VISIBLE);
        for (String tag : new ArrayList<>(selectedTags)) {
            Ao3RemovablePillView chip = new Ao3RemovablePillView(getContext());
            chip.configure(tag, palette, true, excludePage);
            TouchEffectHelper.attach(chip, TouchEffectHelper.SCALE_TILE, v -> {
                selectedTags.remove(tag);
                renderPresetTagChips(resolveActivePalette());
            });
            flowTagChips.addView(chip);
        }
    }

    private void queryPresetTagSuggest(@NonNull String rawQuery, @NonNull Ao3AutocompleteEngine.Scope scope) {
        if (tagSession == null || suggestAdapter == null) return;
        int limit = rawQuery.trim().isEmpty()
                ? Ao3AutocompleteEngine.DEFAULT_QUICK_MAX_RESULTS
                : Ao3AutocompleteEngine.DEFAULT_MAX_RESULTS;
        Ao3AutocompleteEngine.Request request = new Ao3AutocompleteEngine.Request(
                rawQuery, scope, excludePage, new Ao3FilterParams(), limit);
        tagSession.submit(request, (resolvedQuery, items, isFinal) -> {
            if (items.isEmpty()) {
                rvTagSuggest.setVisibility(View.GONE);
            } else {
                suggestAdapter.setSuggestions(items, resolvedQuery);
                rvTagSuggest.setVisibility(View.VISIBLE);
            }
        });
    }

    private void configureWindow() {
        Window window = getWindow();
        if (window == null) return;
        DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
        int widthPx = Math.max(1, Math.round(dm.widthPixels * 0.88f));
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ThemePalette palette = resolveActivePalette();
        WindowManager.LayoutParams lp = window.getAttributes();
        if (lp != null) {
            lp.dimAmount = palette.isDark ? 0.68f : 0.46f;
            window.setAttributes(lp);
        }
        ThemeBinder.applyDialogSystemBars(window, palette.navBarBg);
    }

    @NonNull
    private ThemePalette resolveActivePalette() {
        if (currentPalette != null) return currentPalette;
        return ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.ao3Browse();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        if (rootView == null) return;

        float density = getContext().getResources().getDisplayMetrics().density;
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(palette.primaryBg);
        rootBg.setCornerRadius(14 * density);
        rootBg.setStroke(Math.max(1, Math.round(1.0f * density)), palette.divider);
        rootView.setBackground(rootBg);

        tvTitle.setTextColor(palette.primaryText);
        dividerHeader.setBackgroundColor(palette.divider);
        tvDisplayNameLabel.setTextColor(palette.textSecondary);
        tvValueLabel.setTextColor(palette.textSecondary);
        tvValidationError.setTextColor(palette.errorInfo);

        styleDrawerInputBox(etDisplayName, palette, etDisplayName.hasFocus());
        styleDrawerInputBox(etTextValue, palette, etTextValue.hasFocus());
        styleDrawerInputBox(etTagInput, palette, etTagInput.hasFocus());

        if (rangeNumeric != null) {
            rangeNumeric.applyTheme(palette);
        }
        if (rangeDate != null) {
            rangeDate.applyTheme(palette);
        }
        if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.DATE) {
            renderDateUnitButtons(palette);
            updateDatePreviewText(palette);
        }
        if (fieldId.getKind() == Ao3FilterFieldId.FieldKind.TAG_LIST) {
            renderPresetTagChips(palette);
            if (suggestAdapter != null) {
                suggestAdapter.applyTheme(palette);
            }
        }

        styleTextActionButton(btnCancel, palette.textSecondary, palette.primaryText, palette.surfaceBg, false);
        styleTextActionButton(btnDelete, palette.errorInfo, palette.errorInfo, palette.surfaceBg, false);
        styleConfirmButton(palette, false);
    }

    private void styleDrawerInputBox(@Nullable EditText et, @NonNull ThemePalette palette, boolean focused) {
        if (et == null) return;
        float density = getContext().getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(palette.surfaceBg);
        bg.setCornerRadius(8 * density);
        int strokePx = Math.max(1, Math.round((focused ? 1.4f : 1.0f) * density));
        bg.setStroke(strokePx, focused ? palette.accent : palette.divider);
        et.setBackground(bg);
        et.setTextColor(palette.primaryText);
        et.setHintTextColor(palette.textMuted);
    }

    private void styleTextActionButton(@Nullable TextView button,
                                       int normalColor,
                                       int pressedColor,
                                       int pressedBgColor,
                                       boolean isPressed) {
        if (button == null) return;
        float density = getContext().getResources().getDisplayMetrics().density;
        button.setTextColor(isPressed ? pressedColor : normalColor);
        if (isPressed) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(pressedBgColor);
            bg.setCornerRadius(6 * density);
            button.setBackground(bg);
        } else {
            button.setBackground(null);
        }
    }

    private void styleConfirmButton(@NonNull ThemePalette palette, boolean isPressed) {
        if (btnConfirm == null) return;
        float density = getContext().getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(palette.accent);
        bg.setCornerRadius(8 * density);
        if (isPressed) {
            bg.setStroke(Math.max(1, Math.round(1.5f * density)), palette.surfaceBg);
        } else {
            bg.setStroke(0, Color.TRANSPARENT);
        }
        btnConfirm.setBackground(bg);
        btnConfirm.setTextColor(Color.WHITE);
    }

    @NonNull
    private static Ao3AutocompleteEngine.Scope resolveAutocompleteScope(@NonNull Ao3FilterFieldId fieldId) {
        switch (fieldId) {
            case FANDOMS:
                return Ao3AutocompleteEngine.Scope.FANDOM;
            case CHARACTERS:
                return Ao3AutocompleteEngine.Scope.CHARACTER;
            case RELATIONSHIPS:
                return Ao3AutocompleteEngine.Scope.RELATIONSHIP;
            case ADDITIONAL_TAGS:
            default:
                return Ao3AutocompleteEngine.Scope.ADDITIONAL_TAGS;
        }
    }

    private static int resolveTextOrLanguageHintRes(@NonNull Ao3FilterFieldId fieldId, boolean excludePage) {
        switch (fieldId) {
            case LANGUAGE:
                return R.string.ao3_filter_hint_lang_custom;
            case TITLE:
                return excludePage ? R.string.ao3_filter_exclude_hint_title : R.string.ao3_filter_hint_title;
            case CREATOR:
                return excludePage ? R.string.ao3_filter_exclude_hint_creator : R.string.ao3_filter_hint_creator;
            case ANY_FIELD:
            default:
                return excludePage ? R.string.ao3_filter_exclude_hint_any : R.string.ao3_filter_hint_any;
        }
    }
}
