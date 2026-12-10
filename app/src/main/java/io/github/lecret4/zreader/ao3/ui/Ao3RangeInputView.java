package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3FilterRangeHelper;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * AO3 筛选器双端数字区间输入组件：[ min ] ~ [ max ]。
 * 外框、圆角、高度与字体字号均对齐快捷选项按钮（32dp / 6dp / 11.5sp 常规体），
 * 默认通过 hint 展示 "0 ~ 不限 / No Limit"；若等价于 "0 ~ 不限"，模型层统一视作未填。
 */
public class Ao3RangeInputView extends LinearLayout {

    public interface OnRangeChangeListener {
        void onRangeChanged(long min, @Nullable Long max);
    }

    private static final int MAX_DIGITS = 10;

    private AppCompatEditText etMin;
    private AppCompatEditText etMax;
    private TextView tvSeparator;
    private GradientDrawable bgMin;
    private GradientDrawable bgMax;

    private String noLimitText = "";
    private boolean isProgrammaticUpdate = false;
    @Nullable private ThemePalette currentPalette;
    @Nullable private OnRangeChangeListener rangeChangeListener;

    public Ao3RangeInputView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public Ao3RangeInputView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public Ao3RangeInputView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        noLimitText = context.getString(R.string.ao3_filter_range_no_limit);
        int boxHeightPx = (int) (32f * density);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(null);
        setPadding(0, 0, 0, 0);
        setMinimumHeight(boxHeightPx);

        InputFilter[] digitFilters = new InputFilter[]{new InputFilter.LengthFilter(MAX_DIGITS)};

        bgMin = createBoxDrawable(density);
        etMin = createRangeEditText(context, density, boxHeightPx, "0", EditorInfo.IME_ACTION_NEXT, digitFilters, bgMin);
        addView(etMin);

        tvSeparator = new TextView(context);
        tvSeparator.setText("~");
        tvSeparator.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvSeparator.setTypeface(null, Typeface.NORMAL);
        tvSeparator.setGravity(Gravity.CENTER);
        tvSeparator.setIncludeFontPadding(false);
        int sepPadH = Math.round(10f * density);
        tvSeparator.setPadding(sepPadH, 0, sepPadH, 0);
        addView(tvSeparator, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        bgMax = createBoxDrawable(density);
        etMax = createRangeEditText(context, density, boxHeightPx, noLimitText, EditorInfo.IME_ACTION_DONE, digitFilters, bgMax);
        addView(etMax);

        setupListeners();
        setRange(0L, null);
    }

    @NonNull
    private static GradientDrawable createBoxDrawable(float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius((int) (6f * density));
        return bg;
    }

    @NonNull
    private static AppCompatEditText createRangeEditText(@NonNull Context context,
                                                           float density,
                                                           int boxHeightPx,
                                                           @NonNull String hintText,
                                                           int imeOptions,
                                                           @NonNull InputFilter[] filters,
                                                           @NonNull GradientDrawable background) {
        AppCompatEditText et = new AppCompatEditText(context);
        et.setLayoutParams(new LayoutParams(0, boxHeightPx, 1.0f));
        et.setMinHeight(boxHeightPx);
        et.setSingleLine(true);
        et.setMaxLines(1);
        et.setIncludeFontPadding(false);
        et.setGravity(Gravity.CENTER);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        et.setTypeface(null, Typeface.NORMAL);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setShowSoftInputOnFocus(true);
        et.setFilters(filters);
        et.setHint(hintText);
        int padH = (int) (6f * density);
        int padV = (int) (4f * density);
        et.setPadding(padH, padV, padH, padV);
        et.setImeOptions(imeOptions);
        et.setBackground(background);
        return et;
    }

    private void setupListeners() {
        etMin.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                refreshColors();
                ensureSoftKeyboardShown(etMin);
            } else {
                long parsed = parseDigitsOrZero(etMin.getText() != null ? etMin.getText().toString() : "");
                setTextSilently(etMin, parsed > 0L ? String.valueOf(parsed) : "");
                refreshColors();
                notifyRangeChanged();
            }
        });

        etMax.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                refreshColors();
                ensureSoftKeyboardShown(etMax);
            } else {
                Long parsed = parseDigitsOrNull(etMax.getText() != null ? etMax.getText().toString() : "");
                setTextSilently(etMax, parsed != null ? String.valueOf(Math.max(0L, parsed)) : "");
                refreshColors();
                notifyRangeChanged();
            }
        });

        etMin.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_NEXT) {
                etMax.requestFocus();
                return true;
            }
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                hideKeyboardAndClearFocus(etMin);
                return true;
            }
            return false;
        });

        etMax.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                hideKeyboardAndClearFocus(etMax);
                return true;
            }
            return false;
        });

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isProgrammaticUpdate) return;
                refreshColors();
                notifyRangeChanged();
            }
        };
        etMin.addTextChangedListener(watcher);
        etMax.addTextChangedListener(watcher);
    }

    private void ensureSoftKeyboardShown(@NonNull EditText et) {
        if (isProgrammaticUpdate) return;
        et.post(() -> {
            if (!et.hasFocus() || !et.isAttachedToWindow()) return;
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void setTextSilently(@NonNull EditText et, @NonNull String text) {
        CharSequence existing = et.getText();
        if (existing != null && text.equals(existing.toString())) {
            return;
        }
        isProgrammaticUpdate = true;
        try {
            et.setText(text);
        } finally {
            isProgrammaticUpdate = false;
        }
    }

    private void hideKeyboardAndClearFocus(@NonNull EditText et) {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(et.getWindowToken(), 0);
        }
        et.clearFocus();
    }

    public void setRange(long min, @Nullable Long max) {
        long safeMin = Math.max(0L, min);
        isProgrammaticUpdate = true;
        try {
            if (etMin.hasFocus()) {
                etMin.clearFocus();
            }
            if (etMax.hasFocus()) {
                etMax.clearFocus();
            }
            etMin.setText(safeMin > 0L ? String.valueOf(safeMin) : "");
            etMax.setText(max != null ? String.valueOf(Math.max(0L, max)) : "");
        } finally {
            isProgrammaticUpdate = false;
        }
        refreshColors();
    }

    public long getRawMinValue() {
        CharSequence raw = etMin.getText();
        return parseDigitsOrZero(raw != null ? raw.toString() : "");
    }

    @Nullable
    public Long getRawMaxValue() {
        CharSequence raw = etMax.getText();
        return parseDigitsOrNull(raw != null ? raw.toString() : "");
    }

    @NonNull
    public Ao3FilterRangeHelper.NumericRange getNormalizedRange() {
        return new Ao3FilterRangeHelper.NumericRange(getRawMinValue(), getRawMaxValue());
    }

    public void setOnRangeChangeListener(@Nullable OnRangeChangeListener listener) {
        this.rangeChangeListener = listener;
    }

    public void applyTheme(@Nullable ThemePalette palette) {
        this.currentPalette = palette;
        refreshColors();
    }

    private void refreshColors() {
        ThemePalette palette = currentPalette;
        if (palette == null) return;
        float density = getResources().getDisplayMetrics().density;
        int normalStroke = Math.max(1, Math.round(1.0f * density));
        int focusStroke = Math.max(1, Math.round(1.2f * density));

        boolean minFocused = etMin.hasFocus();
        boolean maxFocused = etMax.hasFocus();

        bgMin.setColor(palette.surfaceBg);
        bgMin.setStroke(minFocused ? focusStroke : normalStroke, minFocused ? palette.accent : palette.divider);
        etMin.invalidate();

        bgMax.setColor(palette.surfaceBg);
        bgMax.setStroke(maxFocused ? focusStroke : normalStroke, maxFocused ? palette.accent : palette.divider);
        etMax.invalidate();

        etMin.setTextColor(palette.primaryText);
        etMin.setHintTextColor(minFocused ? palette.textMuted : palette.textSecondary);
        etMax.setTextColor(palette.primaryText);
        etMax.setHintTextColor(maxFocused ? palette.textMuted : palette.textSecondary);

        tvSeparator.setTextColor(palette.textSecondary);
    }

    private void notifyRangeChanged() {
        if (rangeChangeListener != null) {
            rangeChangeListener.onRangeChanged(getRawMinValue(), getRawMaxValue());
        }
    }

    private static long parseDigitsOrZero(@Nullable String raw) {
        Long val = parseDigitsOrNull(raw);
        return val != null ? val : 0L;
    }

    @Nullable
    private static Long parseDigitsOrNull(@Nullable String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return null;
            }
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
