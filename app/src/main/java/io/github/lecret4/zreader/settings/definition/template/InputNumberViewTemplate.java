package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.Objects;

/**
 * 数字输入框模板 (对应 ViewType.INPUT_NUMBER)
 * 采用水平左右布局，左侧标题/说明，右侧下划线紧凑数字输入框及单位，与 v4.4 保持完全一致。
 */
public class InputNumberViewTemplate extends ViewTemplate {

    public enum UnderlinePosition {
        TOP,
        BOTTOM
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final String hint;
    @StringRes
    private final int unitRes;
    private final boolean showUnderline;
    private final int minValue;
    private final int maxValue;
    private final UnderlinePosition underlinePosition;

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, boolean showUnderline, int minValue, int maxValue, UnderlinePosition underlinePosition) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.hint = hint != null ? hint : "";
        this.unitRes = unitRes;
        this.showUnderline = showUnderline;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.underlinePosition = underlinePosition != null ? underlinePosition : UnderlinePosition.BOTTOM;
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, int minValue, int maxValue, UnderlinePosition underlinePosition) {
        this(titleRes, subtitleRes, hint, unitRes, true, minValue, maxValue, underlinePosition);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, boolean showUnderline, UnderlinePosition underlinePosition) {
        this(titleRes, subtitleRes, hint, unitRes, showUnderline, Integer.MIN_VALUE, Integer.MAX_VALUE, underlinePosition);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, UnderlinePosition underlinePosition) {
        this(titleRes, subtitleRes, hint, unitRes, true, Integer.MIN_VALUE, Integer.MAX_VALUE, underlinePosition);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, boolean showUnderline, int minValue, int maxValue) {
        this(titleRes, subtitleRes, hint, unitRes, showUnderline, minValue, maxValue, UnderlinePosition.BOTTOM);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, int minValue, int maxValue) {
        this(titleRes, subtitleRes, hint, unitRes, true, minValue, maxValue, UnderlinePosition.BOTTOM);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, boolean showUnderline) {
        this(titleRes, subtitleRes, hint, unitRes, showUnderline, Integer.MIN_VALUE, Integer.MAX_VALUE, UnderlinePosition.BOTTOM);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes) {
        this(titleRes, subtitleRes, hint, unitRes, true, Integer.MIN_VALUE, Integer.MAX_VALUE, UnderlinePosition.BOTTOM);
    }

    public InputNumberViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint) {
        this(titleRes, subtitleRes, hint, 0, true, Integer.MIN_VALUE, Integer.MAX_VALUE, UnderlinePosition.BOTTOM);
    }

    public int getMinValue() {
        return minValue;
    }

    public int getMaxValue() {
        return maxValue;
    }

    public UnderlinePosition getUnderlinePosition() {
        return underlinePosition;
    }

    public boolean isUnderlineOnTop() {
        return underlinePosition == UnderlinePosition.TOP;
    }

    private int clamp(int val) {
        if (minValue != Integer.MIN_VALUE && val < minValue) {
            return minValue;
        }
        if (maxValue != Integer.MAX_VALUE && val > maxValue) {
            return maxValue;
        }
        return val;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.INPUT_NUMBER;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    @StringRes
    public int getUnitRes() {
        return unitRes;
    }

    public String getTitle(Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public String getHint() {
        return hint;
    }

    public String getUnit(Context context) {
        return context != null && unitRes != 0 ? context.getString(unitRes) : "";
    }

    public boolean isShowUnderline() {
        return showUnderline;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;

        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        // 水平内容行
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        row.setPadding(0, (int) (8 * density), 0, (int) (8 * density));
        row.setLayoutParams(rowParams);

        // 左侧文案列
        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textColParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        textCol.setLayoutParams(textColParams);

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView tvTitle = new TextView(context);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(13f);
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

        textCol.addView(titleRow);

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
            textCol.addView(tvSub);
        }

        row.addView(textCol);

        // 右侧输入区域
        LinearLayout rightCol = new LinearLayout(context);
        rightCol.setOrientation(LinearLayout.HORIZONTAL);
        rightCol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rightParams.setMarginStart((int) (8 * density));
        rightCol.setLayoutParams(rightParams);

        LinearLayout inputUnderlineBox = new LinearLayout(context);
        inputUnderlineBox.setOrientation(LinearLayout.VERTICAL);
        inputUnderlineBox.setGravity(Gravity.CENTER_HORIZONTAL);
        inputUnderlineBox.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        EditText etInput = new EditText(context);
        etInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        etInput.setHint(hint);
        etInput.setSingleLine(true);
        etInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        etInput.setMinWidth((int) (36 * density));
        etInput.setBackground(null);
        etInput.setGravity(Gravity.CENTER);
        etInput.setTextSize(13f);
        etInput.setTypeface(null, Typeface.BOLD);
        etInput.setTextColor(Color.parseColor("#2563EB"));
        etInput.setPadding((int) (4 * density), (int) (2 * density), (int) (4 * density), (int) (2 * density));
        etInput.setTag("input");
        etInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        inputUnderlineBox.addView(etInput);

        View underline = new View(context);
        LinearLayout.LayoutParams ulParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (1.5f * density)
        );
        ulParams.topMargin = (int) (1 * density);
        underline.setLayoutParams(ulParams);
        underline.setBackgroundColor(Color.parseColor("#94A3B8"));
        underline.setTag("underline");
        inputUnderlineBox.addView(underline);

        rightCol.addView(inputUnderlineBox);

        if (unitRes != 0) {
            TextView tvUnit = new TextView(context);
            tvUnit.setText(unitRes);
            tvUnit.setTextSize(13f);
            tvUnit.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvUnit.setTag("unit");
            LinearLayout.LayoutParams unitParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            unitParams.setMarginStart((int) (4 * density));
            tvUnit.setLayoutParams(unitParams);
            rightCol.addView(tvUnit);
        }

        row.addView(rightCol);

        // 分割线与间距 (上方)
        if (showUnderline && underlinePosition == UnderlinePosition.TOP) {
            View divider = new View(context);
            LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (int) (1 * density)
            );
            divParams.topMargin = (int) (6 * density);
            divParams.bottomMargin = (int) (6 * density);
            divider.setLayoutParams(divParams);
            divider.setBackgroundColor(Color.parseColor("#F8FAFC"));
            divider.setTag("divider");
            root.addView(divider);
        }

        root.addView(row);

        // 分割线与间距 (下方)
        if (showUnderline && underlinePosition == UnderlinePosition.BOTTOM) {
            View divider = new View(context);
            LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (int) (1 * density)
            );
            divParams.topMargin = (int) (4 * density);
            divParams.bottomMargin = (int) (4 * density);
            divider.setLayoutParams(divParams);
            divider.setBackgroundColor(Color.parseColor("#F8FAFC"));
            divider.setTag("divider");
            root.addView(divider);
        }

        io.github.lecret4.zreader.theme.ThemePalette palette = io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    private static void setTextProgrammatically(EditText et, String text) {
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

    private int resolveFallbackValue() {
        int fallback = (minValue != Integer.MIN_VALUE) ? minValue : 0;
        if (!hint.isEmpty()) {
            try {
                fallback = clamp(Integer.parseInt(hint.trim()));
            } catch (Exception ignored) {}
        }
        return fallback;
    }

    private void normalizeAndCommitIfChanged(EditText et, OnValueChangedListener listener) {
        String text = et.getText() != null ? et.getText().toString().trim() : "";
        Integer resolved = null;
        if (text.isEmpty()) {
            resolved = resolveFallbackValue();
        } else {
            try {
                resolved = clamp(Integer.parseInt(text));
            } catch (Exception ignored) {}
        }
        if (resolved == null) return;

        setTextProgrammatically(et, String.valueOf(resolved));
        Object prevBound = et.getTag(R.id.tag_bound_value);
        if (!Objects.equals(prevBound, resolved)) {
            et.setTag(R.id.tag_bound_value, resolved);
            listener.onValueChanged(resolved);
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        EditText et = view.findViewWithTag("input");
        if (et == null) return;

        Integer boundInt = null;
        String valStr;
        if (value instanceof Number) {
            int val = clamp(((Number) value).intValue());
            boundInt = val;
            valStr = String.valueOf(val);
        } else {
            valStr = (value != null) ? value.toString() : "";
            try {
                if (!valStr.trim().isEmpty()) {
                    boundInt = clamp(Integer.parseInt(valStr.trim()));
                }
            } catch (Exception ignored) {}
        }

        if (!et.hasFocus()) {
            et.setTag(R.id.tag_bound_value, boundInt);
            setTextProgrammatically(et, valStr);
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        EditText et = view.findViewWithTag("input");
        if (et != null) {
            et.addTextChangedListener(new android.text.TextWatcher() {
                private boolean isSelfChanging = false;

                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void afterTextChanged(android.text.Editable s) {
                    if (isSelfChanging || Boolean.TRUE.equals(et.getTag(R.id.tag_programmatic_binding))) {
                        return;
                    }
                    if (s != null && s.length() > 0) {
                        try {
                            int num = Integer.parseInt(s.toString().trim());
                            int toEmit = num;
                            if (maxValue != Integer.MAX_VALUE && num > maxValue) {
                                isSelfChanging = true;
                                et.setText(String.valueOf(maxValue));
                                et.setSelection(et.getText().length());
                                isSelfChanging = false;
                                toEmit = maxValue;
                            } else if (minValue != Integer.MIN_VALUE && num < minValue) {
                                return;
                            }
                            Object prevBound = et.getTag(R.id.tag_bound_value);
                            if (!Objects.equals(prevBound, toEmit)) {
                                et.setTag(R.id.tag_bound_value, toEmit);
                                listener.onValueChanged(toEmit);
                            }
                        } catch (Exception ignored) {}
                    }
                }
            });
            et.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) {
                    if (Boolean.TRUE.equals(v.getTag(R.id.tag_suppress_focus_commit))) {
                        return;
                    }
                    normalizeAndCommitIfChanged(et, listener);
                }
            });
            et.setOnEditorActionListener((v, actionId, event) -> {
                boolean isDone = actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                if (isDone) {
                    normalizeAndCommitIfChanged(et, listener);
                    InputMethodManager imm = (InputMethodManager)
                            v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                    }
                    et.clearFocus();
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
        View subView = targetView.findViewWithTag("subtitle");
        if (subView instanceof TextView) {
            if (subtitleRes != 0) {
                ((TextView) subView).setText(subtitleRes);
            } else {
                ((TextView) subView).setText("");
            }
        }
        View inputView = targetView.findViewWithTag("input");
        if (inputView instanceof EditText) {
            ((EditText) inputView).setHint(hint);
        }
        View unitView = targetView.findViewWithTag("unit");
        if (unitView instanceof TextView) {
            if (unitRes != 0) {
                ((TextView) unitView).setText(unitRes);
            } else {
                ((TextView) unitView).setText("");
            }
        }
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;
        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }
        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) {
            tvSub.setTextColor(palette.textSecondary);
        }
        EditText et = view.findViewWithTag("input");
        if (et != null) {
            et.setTextColor(palette.accent);
            et.setHintTextColor(palette.textMuted);
        }
        View underline = view.findViewWithTag("underline");
        if (underline != null) {
            underline.setBackgroundColor(palette.divider);
        }
        TextView tvUnit = view.findViewWithTag("unit");
        if (tvUnit != null) {
            tvUnit.setTextColor(palette.primaryText);
        }
        View divider = view.findViewWithTag("divider");
        if (divider != null) {
            divider.setBackgroundColor(palette.divider);
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        EditText et = view.findViewWithTag("input");
        if (et != null) {
            et.setEnabled(isAvailable);
            et.setFocusable(isAvailable);
            et.setFocusableInTouchMode(isAvailable);
        }
        View reset = view.findViewWithTag("reset");
        if (reset != null) {
            reset.setEnabled(isAvailable);
        }
    }
}
