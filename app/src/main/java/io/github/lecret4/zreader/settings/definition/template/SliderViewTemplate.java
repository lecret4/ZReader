package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 滑动条样式模板 (对应 ViewType.SLIDER)
 * 包含：标题、滑动条最小值/最大值、步长、左右两侧按键显示文案（如 A- / A+，- / +）、数值单位等。
 * 右上角数值支持点击直接聚焦键入：聚焦期间显示下划线与光标，留空显示默认值提示，留空或非法输入确认后自动回填默认值；
 * 仅拦截绝对非法值（如负数或字号/倍距<=0），允许突破滑动条上限并尽量保留浮点数精度。
 */
public class SliderViewTemplate extends ViewTemplate {

    public static final float GENEROUS_MAX_VALUE = 100_000.0f;

    @StringRes
    private final int titleRes;
    private final float minValue;
    private final float maxValue;
    private final float step;
    private final String leftButtonText;
    private final String rightButtonText;
    private final String unit;

    @Nullable
    private Object defaultValue;
    @Nullable
    private Class<?> valueType;

    public SliderViewTemplate(@StringRes int titleRes,
                              float minValue,
                              float maxValue,
                              float step,
                              String leftButtonText,
                              String rightButtonText,
                              String unit) {
        this.titleRes = titleRes;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.step = step;
        this.leftButtonText = leftButtonText != null ? leftButtonText : "-";
        this.rightButtonText = rightButtonText != null ? rightButtonText : "+";
        this.unit = unit != null ? unit : "";
    }

    public void bindSettingMetadata(@Nullable Object defaultValue, @Nullable Class<?> valueType) {
        this.defaultValue = defaultValue;
        this.valueType = valueType;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.SLIDER;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    public String getTitle(Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public float getMinValue() {
        return minValue;
    }

    public float getMaxValue() {
        return maxValue;
    }

    public float getStep() {
        return step;
    }

    public String getLeftButtonText() {
        return leftButtonText;
    }

    public String getRightButtonText() {
        return rightButtonText;
    }

    public String getUnit() {
        return unit;
    }

    public boolean isIntegerOnly() {
        if (valueType == Integer.class) {
            return true;
        }
        if (valueType == Float.class || valueType == Double.class) {
            return false;
        }
        return "%".equals(unit) || isUnitlessIntegerStep();
    }

    private boolean isUnitlessIntegerStep() {
        return unit.isEmpty() && step >= 1.0f && Math.abs(step - Math.round(step)) < 1e-4f;
    }

    public float getGenerousMaxValue() {
        if ("%".equals(unit)) {
            return Math.max(100.0f, maxValue);
        }
        return Math.max(GENEROUS_MAX_VALUE, maxValue * 100.0f);
    }

    public boolean isValidInputValue(double candidate) {
        if (Double.isNaN(candidate) || Double.isInfinite(candidate)) {
            return false;
        }
        double generousMin = minValue < 0.0f
                ? Math.min(-GENEROUS_MAX_VALUE, minValue * 100.0)
                : 0.0;
        if (candidate < generousMin) {
            return false;
        }
        if (minValue >= 0.0f && ("sp".equals(unit) || "x".equals(unit)) && candidate <= 0.0) {
            return false;
        }
        return candidate <= getGenerousMaxValue();
    }

    @NonNull
    public Number resolveDefaultNumber() {
        if (defaultValue instanceof Number) {
            double dv = ((Number) defaultValue).doubleValue();
            if (isValidInputValue(dv)) {
                if (isIntegerOnly()) {
                    return Integer.valueOf((int) Math.round(dv));
                }
                return Float.valueOf((float) dv);
            }
        }
        double fallback = (minValue < 0.0f) ? 0.0 : Math.max(0.0, minValue);
        if (minValue >= 0.0f && ("sp".equals(unit) || "x".equals(unit)) && fallback <= 0.0) {
            fallback = 1.0;
        }
        if (isIntegerOnly()) {
            return Integer.valueOf((int) Math.round(fallback));
        }
        return Float.valueOf((float) fallback);
    }

    @Nullable
    public Number parseManualInput(@Nullable String rawText) {
        if (rawText == null) {
            return null;
        }
        String trimmed = rawText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            if (isIntegerOnly()) {
                long parsed = Long.parseLong(trimmed);
                if (!isValidInputValue((double) parsed)) {
                    return null;
                }
                return Integer.valueOf((int) parsed);
            }
            char last = trimmed.charAt(trimmed.length() - 1);
            if (last == 'f' || last == 'F' || last == 'd' || last == 'D') {
                return null;
            }
            double parsed = Double.parseDouble(trimmed);
            if (!isValidInputValue(parsed)) {
                return null;
            }
            float asFloat = (float) parsed;
            if (!Float.isFinite(asFloat)) {
                return null;
            }
            if (asFloat == 0.0f) {
                asFloat = 0.0f;
            }
            return Float.valueOf(asFloat);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @NonNull
    public String formatNumberForInput(@Nullable Number value) {
        if (value == null) {
            value = resolveDefaultNumber();
        }
        if (isIntegerOnly()) {
            return String.valueOf(Math.round(value.floatValue()));
        }
        float f = value.floatValue();
        if (!Float.isFinite(f)) {
            f = resolveDefaultNumber().floatValue();
        }
        if (f == 0.0f) {
            return "0";
        }
        if (Math.abs(f - Math.round(f)) < 1e-6f && Math.abs(f) < 1e7f) {
            return String.valueOf(Math.round(f));
        }
        BigDecimal bd = new BigDecimal(Float.toString(f)).stripTrailingZeros();
        if (bd.scale() < 0) {
            bd = bd.setScale(0, RoundingMode.UNNECESSARY);
        }
        return bd.toPlainString();
    }

    @Override
    public View createView(Context context) {
        if (context == null) {
            return null;
        }

        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootParams.topMargin = (int) (16 * density);
        root.setLayoutParams(rootParams);

        // 1. 标题与可编辑数值行
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setTag("title_row");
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

        View spacer = new View(context);
        LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(0, 1, 1.0f);
        spacer.setLayoutParams(spacerParams);
        titleRow.addView(spacer);

        LinearLayout valueBox = new LinearLayout(context);
        valueBox.setOrientation(LinearLayout.HORIZONTAL);
        valueBox.setGravity(Gravity.CENTER_VERTICAL);
        valueBox.setTag("value_box");
        valueBox.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout inputUnderlineBox = new LinearLayout(context);
        inputUnderlineBox.setOrientation(LinearLayout.VERTICAL);
        inputUnderlineBox.setGravity(Gravity.CENTER_HORIZONTAL);
        inputUnderlineBox.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        EditText etValue = new EditText(context);
        etValue.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        etValue.setSingleLine(true);
        etValue.setBackground(null);
        etValue.setGravity(Gravity.CENTER);
        etValue.setTextSize(14f);
        etValue.setTypeface(null, Typeface.BOLD);
        etValue.setTextColor(ContextCompat.getColor(context, R.color.brand_primary));
        etValue.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etValue.setInputType(resolveInputType());
        etValue.setHint(formatNumberForInput(resolveDefaultNumber()));
        etValue.setText(formatNumberForInput(resolveDefaultNumber()));
        etValue.setMinWidth(0);
        etValue.setPadding((int) (2 * density), (int) (2 * density), (int) (2 * density), (int) (1 * density));
        etValue.setTag("value");
        inputUnderlineBox.addView(etValue);

        View underline = new View(context);
        LinearLayout.LayoutParams ulParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, (int) (1.5f * density))
        );
        ulParams.topMargin = (int) (1 * density);
        underline.setLayoutParams(ulParams);
        underline.setVisibility(View.INVISIBLE);
        underline.setTag("underline");
        inputUnderlineBox.addView(underline);

        valueBox.addView(inputUnderlineBox);

        TextView tvUnit = new TextView(context);
        tvUnit.setText(unit);
        tvUnit.setTextSize(14f);
        tvUnit.setTypeface(null, Typeface.BOLD);
        tvUnit.setTextColor(ContextCompat.getColor(context, R.color.brand_primary));
        tvUnit.setTag("unit");
        LinearLayout.LayoutParams unitParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        unitParams.setMarginStart(("dp".equals(unit) || "sp".equals(unit)) ? (int) (3 * density) : 0);
        unitParams.bottomMargin = Math.max(1, (int) (2.5f * density));
        tvUnit.setLayoutParams(unitParams);
        tvUnit.setVisibility(unit.isEmpty() ? View.GONE : View.VISIBLE);
        valueBox.addView(tvUnit);

        View.OnClickListener focusInputClick = v -> focusValueInput(etValue);
        valueBox.setOnClickListener(focusInputClick);
        tvUnit.setOnClickListener(focusInputClick);

        titleRow.addView(valueBox);
        root.addView(titleRow);

        // 2. 左右调节按钮与滑动条行
        LinearLayout sliderRow = new LinearLayout(context);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);
        sliderRow.setTag("slider_row");
        LinearLayout.LayoutParams sliderRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        sliderRowParams.topMargin = (int) (4 * density);
        sliderRow.setLayoutParams(sliderRowParams);

        MaterialButton btnLeft = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams((int) (44 * density), (int) (40 * density));
        btnLeft.setLayoutParams(btnParams);
        btnLeft.setPadding(0, 0, 0, 0);
        btnLeft.setText(leftButtonText);
        btnLeft.setTextSize(13f);
        btnLeft.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        btnLeft.setTag("btn_left");
        btnLeft.setHapticFeedbackEnabled(false);
        sliderRow.addView(btnLeft);

        Slider slider = new Slider(context);
        slider.setValueFrom(minValue);
        slider.setValueTo(maxValue);
        slider.setStepSize(step > 0 ? step : 0.0f);
        slider.setValue(snapToSliderRange(minValue));
        slider.setHapticFeedbackEnabled(false);
        slider.setTag("slider");
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        sliderParams.setMarginStart((int) (8 * density));
        sliderParams.setMarginEnd((int) (8 * density));
        slider.setLayoutParams(sliderParams);
        sliderRow.addView(slider);

        MaterialButton btnRight = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnRight.setLayoutParams(new LinearLayout.LayoutParams((int) (44 * density), (int) (40 * density)));
        btnRight.setPadding(0, 0, 0, 0);
        btnRight.setText(rightButtonText);
        btnRight.setTextSize(13f);
        btnRight.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        btnRight.setTag("btn_right");
        btnRight.setHapticFeedbackEnabled(false);
        sliderRow.addView(btnRight);

        root.addView(sliderRow);
        root.setHapticFeedbackEnabled(false);

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    @Override
    public boolean applyCompactStyle(@NonNull View view) {
        float density = view.getResources().getDisplayMetrics().density;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) view;
            vg.setClipChildren(false);
            vg.setClipToPadding(false);
        }
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams();
            lp.topMargin = Math.round(12 * density);
            view.setLayoutParams(lp);
        }

        View tvTitle = view.findViewWithTag("title");
        if (tvTitle instanceof TextView) {
            ((TextView) tvTitle).setTextSize(13f);
        }
        View etValue = view.findViewWithTag("value");
        if (etValue instanceof TextView) {
            ((TextView) etValue).setTextSize(13f);
        }
        View tvUnit = view.findViewWithTag("unit");
        if (tvUnit instanceof TextView) {
            ((TextView) tvUnit).setTextSize(13f);
        }
        View btnReset = view.findViewWithTag("reset");
        if (btnReset != null && btnReset.getLayoutParams() != null) {
            int resetSize = Math.round(22 * density);
            btnReset.getLayoutParams().width = resetSize;
            btnReset.getLayoutParams().height = resetSize;
            int pad = Math.round(2.5f * density);
            btnReset.setPadding(pad, pad, pad, pad);
        }

        View sliderRow = view.findViewWithTag("slider_row");
        if (sliderRow instanceof android.view.ViewGroup) {
            android.view.ViewGroup rowVg = (android.view.ViewGroup) sliderRow;
            rowVg.setClipChildren(false);
            rowVg.setClipToPadding(false);
            if (sliderRow.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                android.view.ViewGroup.MarginLayoutParams rowLp =
                        (android.view.ViewGroup.MarginLayoutParams) sliderRow.getLayoutParams();
                rowLp.topMargin = Math.round(3 * density);
                rowLp.height = Math.round(32 * density);
                sliderRow.setLayoutParams(rowLp);
            }
        }

        compactAdjustButton(view.findViewWithTag("btn_left"), density);
        compactAdjustButton(view.findViewWithTag("btn_right"), density);

        View sliderView = view.findViewWithTag("slider");
        if (sliderView instanceof Slider) {
            Slider slider = (Slider) sliderView;
            slider.setThumbRadius(Math.round(7 * density));
            slider.setHaloRadius(Math.round(13 * density));
            slider.setTrackHeight(Math.round(3 * density));
        }
        return true;
    }

    private static void compactAdjustButton(@Nullable View buttonView, float density) {
        if (!(buttonView instanceof MaterialButton)) return;
        MaterialButton btn = (MaterialButton) buttonView;
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setPadding(0, 0, 0, 0);
        btn.setTextSize(12f);
        if (btn.getLayoutParams() != null) {
            btn.getLayoutParams().width = Math.round(36 * density);
            btn.getLayoutParams().height = Math.round(26 * density);
        }
    }

    private int resolveInputType() {
        int base = InputType.TYPE_CLASS_NUMBER;
        if (minValue < 0.0f) {
            base |= InputType.TYPE_NUMBER_FLAG_SIGNED;
        }
        if (!isIntegerOnly()) {
            base |= InputType.TYPE_NUMBER_FLAG_DECIMAL;
        }
        return base;
    }

    private static void focusValueInput(@Nullable EditText etValue) {
        if (etValue == null || !etValue.isEnabled()) {
            return;
        }
        if (!etValue.hasFocus()) {
            etValue.requestFocus();
        }
        Editable editable = etValue.getText();
        if (editable != null) {
            etValue.setSelection(editable.length());
        }
        showSoftKeyboard(etValue);
    }

    private static void showSoftKeyboard(@NonNull View target) {
        target.post(() -> {
            if (!target.hasFocus()) return;
            InputMethodManager imm = (InputMethodManager) target.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private static void hideSoftKeyboard(@NonNull View target) {
        InputMethodManager imm = (InputMethodManager) target.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(target.getWindowToken(), 0);
        }
    }

    private void updateFocusVisuals(@NonNull View rootView, boolean hasFocus) {
        EditText etValue = rootView.findViewWithTag("value");
        View underline = rootView.findViewWithTag("underline");
        if (etValue == null) return;
        float density = rootView.getResources().getDisplayMetrics().density;
        if (hasFocus) {
            etValue.setMinWidth((int) (36 * density));
            etValue.setPadding((int) (4 * density), (int) (2 * density), (int) (4 * density), (int) (1 * density));
        } else {
            etValue.setMinWidth(0);
            etValue.setPadding((int) (2 * density), (int) (2 * density), (int) (2 * density), (int) (1 * density));
        }
        if (underline != null) {
            underline.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
            Object palObj = rootView.getTag(R.id.tag_theme_palette);
            if (palObj instanceof ThemePalette) {
                ThemePalette palette = (ThemePalette) palObj;
                underline.setBackgroundColor(hasFocus ? palette.accent : palette.divider);
            }
        }
    }

    private float snapToSliderRange(float val) {
        if (!Float.isFinite(val)) {
            return minValue;
        }
        float clamped = Math.max(minValue, Math.min(maxValue, val));
        if (step > 0.0f) {
            long stepsCount = Math.round((clamped - minValue) / step);
            BigDecimal snapped = BigDecimal.valueOf(minValue)
                    .add(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(stepsCount)));
            float result = snapped.floatValue();
            return Math.max(minValue, Math.min(maxValue, result));
        }
        return clamped;
    }

    private void setSliderProgrammatically(@Nullable Slider slider, float val) {
        if (slider == null) return;
        float snapped = snapToSliderRange(val);
        if (Math.abs(slider.getValue() - snapped) < 1e-6f) {
            return;
        }
        try {
            slider.setValue(snapped);
        } catch (IllegalStateException ignored) {
        }
    }

    private static void setTextProgrammatically(@Nullable EditText et, @NonNull String text) {
        if (et == null) return;
        String current = et.getText() != null ? et.getText().toString() : "";
        if (text.equals(current)) return;
        et.setTag(R.id.tag_programmatic_binding, Boolean.TRUE);
        try {
            et.setText(text);
        } finally {
            et.setTag(R.id.tag_programmatic_binding, null);
        }
    }

    @NonNull
    private Number toTypedNumber(float val) {
        if (isIntegerOnly()) {
            return Integer.valueOf(Math.round(val));
        }
        return Float.valueOf(val == 0.0f ? 0.0f : val);
    }

    private void commitSliderSelection(@Nullable EditText etValue,
                                       @NonNull Number typed,
                                       @NonNull OnValueChangedListener listener) {
        if (etValue != null) {
            etValue.setTag(R.id.tag_bound_value, typed);
            setTextProgrammatically(etValue, formatNumberForInput(typed));
        }
        listener.onValueChanged(typed);
    }

    private void normalizeAndCommit(@NonNull EditText etValue,
                                    @Nullable Slider slider,
                                    @NonNull OnValueChangedListener listener) {
        String raw = etValue.getText() != null ? etValue.getText().toString() : "";
        Number parsed = parseManualInput(raw);
        Number resolved = (parsed != null) ? parsed : resolveDefaultNumber();

        setTextProgrammatically(etValue, formatNumberForInput(resolved));
        setSliderProgrammatically(slider, resolved.floatValue());

        Object prevBound = etValue.getTag(R.id.tag_bound_value);
        if (!Objects.equals(prevBound, resolved)) {
            etValue.setTag(R.id.tag_bound_value, resolved);
            listener.onValueChanged(resolved);
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        Number resolved;
        if (value instanceof Number) {
            double dv = ((Number) value).doubleValue();
            if (isValidInputValue(dv)) {
                resolved = isIntegerOnly()
                        ? Integer.valueOf((int) Math.round(dv))
                        : Float.valueOf((float) (dv == 0.0 ? 0.0 : dv));
            } else {
                resolved = resolveDefaultNumber();
            }
        } else {
            Number parsed = parseManualInput(value.toString());
            resolved = (parsed != null) ? parsed : resolveDefaultNumber();
        }

        Slider slider = view.findViewWithTag("slider");
        setSliderProgrammatically(slider, resolved.floatValue());

        EditText etValue = view.findViewWithTag("value");
        if (etValue != null && !etValue.hasFocus()) {
            etValue.setTag(R.id.tag_bound_value, resolved);
            setTextProgrammatically(etValue, formatNumberForInput(resolved));
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        Slider slider = view.findViewWithTag("slider");
        EditText etValue = view.findViewWithTag("value");
        View btnLeft = view.findViewWithTag("btn_left");
        View btnRight = view.findViewWithTag("btn_right");

        if (slider != null) {
            slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@NonNull Slider s) {
                    clearFocusAndHideIme(view, true);
                }

                @Override
                public void onStopTrackingTouch(@NonNull Slider s) {
                }
            });
            slider.addOnChangeListener((s, value, fromUser) -> {
                if (!fromUser) return;
                float cleanVal = snapToSliderRange(value);
                commitSliderSelection(etValue, toTypedNumber(cleanVal), listener);
            });
        }

        if (btnLeft != null && slider != null) {
            btnLeft.setOnClickListener(v -> {
                clearFocusAndHideIme(view, true);
                float cur = slider.getValue();
                float delta = step > 0 ? step : 1.0f;
                float rawNext = BigDecimal.valueOf(cur).subtract(BigDecimal.valueOf(delta)).floatValue();
                float next = snapToSliderRange(Math.max(minValue, rawNext));
                setSliderProgrammatically(slider, next);
                commitSliderSelection(etValue, toTypedNumber(next), listener);
            });
        }

        if (btnRight != null && slider != null) {
            btnRight.setOnClickListener(v -> {
                clearFocusAndHideIme(view, true);
                float cur = slider.getValue();
                float delta = step > 0 ? step : 1.0f;
                float rawNext = BigDecimal.valueOf(cur).add(BigDecimal.valueOf(delta)).floatValue();
                float next = snapToSliderRange(Math.min(maxValue, rawNext));
                setSliderProgrammatically(slider, next);
                commitSliderSelection(etValue, toTypedNumber(next), listener);
            });
        }

        if (etValue != null) {
            etValue.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    if (Boolean.TRUE.equals(etValue.getTag(R.id.tag_programmatic_binding))) {
                        return;
                    }
                    Number parsed = parseManualInput(s != null ? s.toString() : null);
                    if (parsed == null) {
                        return;
                    }
                    setSliderProgrammatically(slider, parsed.floatValue());
                    Object prevBound = etValue.getTag(R.id.tag_bound_value);
                    if (!Objects.equals(prevBound, parsed)) {
                        etValue.setTag(R.id.tag_bound_value, parsed);
                        listener.onValueChanged(parsed);
                    }
                }
            });

            etValue.setOnFocusChangeListener((v, hasFocus) -> {
                updateFocusVisuals(view, hasFocus);
                if (hasFocus) {
                    Editable text = etValue.getText();
                    if (text != null) {
                        etValue.setSelection(text.length());
                    }
                    showSoftKeyboard(etValue);
                } else {
                    if (Boolean.TRUE.equals(v.getTag(R.id.tag_suppress_focus_commit))) {
                        return;
                    }
                    normalizeAndCommit(etValue, slider, listener);
                }
            });

            etValue.setOnEditorActionListener((v, actionId, event) -> {
                boolean isDone = actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                if (isDone) {
                    normalizeAndCommit(etValue, slider, listener);
                    hideSoftKeyboard(v);
                    etValue.clearFocus();
                    return true;
                }
                return false;
            });
        }
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        View titleView = targetView.findViewWithTag("title");
        if (titleView instanceof TextView && titleRes != 0) {
            ((TextView) titleView).setText(titleRes);
        }
        View leftBtn = targetView.findViewWithTag("btn_left");
        if (leftBtn instanceof TextView) {
            ((TextView) leftBtn).setText(leftButtonText);
        }
        View rightBtn = targetView.findViewWithTag("btn_right");
        if (rightBtn instanceof TextView) {
            ((TextView) rightBtn).setText(rightButtonText);
        }
        View valueView = targetView.findViewWithTag("value");
        if (valueView instanceof EditText) {
            EditText et = (EditText) valueView;
            et.setInputType(resolveInputType());
            et.setHint(formatNumberForInput(resolveDefaultNumber()));
        }
        View unitView = targetView.findViewWithTag("unit");
        if (unitView instanceof TextView) {
            TextView tvUnit = (TextView) unitView;
            tvUnit.setText(unit);
            tvUnit.setVisibility(unit.isEmpty() ? View.GONE : View.VISIBLE);
        }
        View sliderView = targetView.findViewWithTag("slider");
        if (sliderView instanceof Slider) {
            Slider slider = (Slider) sliderView;
            slider.setValueFrom(minValue);
            slider.setValueTo(maxValue);
            if (step > 0) {
                slider.setStepSize(step);
            }
        }
    }

    @Override
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        view.setTag(R.id.tag_theme_palette, palette);

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        EditText etValue = view.findViewWithTag("value");
        if (etValue != null) {
            etValue.setTextColor(palette.accent);
            etValue.setHintTextColor(palette.textMuted);
        }

        View underline = view.findViewWithTag("underline");
        if (underline != null) {
            boolean focused = etValue != null && etValue.hasFocus();
            underline.setBackgroundColor(focused ? palette.accent : palette.divider);
        }

        TextView tvUnit = view.findViewWithTag("unit");
        if (tvUnit != null) {
            tvUnit.setTextColor(palette.accent);
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
        }

        MaterialButton btnLeft = view.findViewWithTag("btn_left");
        if (btnLeft != null) {
            btnLeft.setTextColor(palette.primaryText);
            btnLeft.setStrokeColor(ColorStateList.valueOf(palette.divider));
        }

        MaterialButton btnRight = view.findViewWithTag("btn_right");
        if (btnRight != null) {
            btnRight.setTextColor(palette.primaryText);
            btnRight.setStrokeColor(ColorStateList.valueOf(palette.divider));
        }

        Slider slider = view.findViewWithTag("slider");
        if (slider != null) {
            slider.setThumbTintList(ColorStateList.valueOf(palette.accent));
            slider.setTrackActiveTintList(ColorStateList.valueOf(palette.accent));
            slider.setTrackInactiveTintList(ColorStateList.valueOf(palette.divider));
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        EditText etValue = view.findViewWithTag("value");
        if (etValue != null) {
            etValue.setEnabled(isAvailable);
            etValue.setFocusable(isAvailable);
            etValue.setFocusableInTouchMode(isAvailable);
        }
        View valueBox = view.findViewWithTag("value_box");
        if (valueBox != null) valueBox.setEnabled(isAvailable);
        View tvUnit = view.findViewWithTag("unit");
        if (tvUnit != null) tvUnit.setEnabled(isAvailable);
        Slider slider = view.findViewWithTag("slider");
        if (slider != null) slider.setEnabled(isAvailable);
        View btnLeft = view.findViewWithTag("btn_left");
        if (btnLeft != null) btnLeft.setEnabled(isAvailable);
        View btnRight = view.findViewWithTag("btn_right");
        if (btnRight != null) btnRight.setEnabled(isAvailable);
        View reset = view.findViewWithTag("reset");
        if (reset != null) reset.setEnabled(isAvailable);
    }
}
