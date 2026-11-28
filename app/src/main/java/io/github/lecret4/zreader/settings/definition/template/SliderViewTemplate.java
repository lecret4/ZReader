package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.Locale;

/**
 * 滑动条样式模板 (对应 ViewType.SLIDER)
 * 包含：标题、滑动条最小值/最大值、步长、左右两侧按键显示文案（如 A- / A+，- / +）、数值单位等
 */
public class SliderViewTemplate extends ViewTemplate {

    @StringRes
    private final int titleRes;
    private final float minValue;
    private final float maxValue;
    private final float step;
    private final String leftButtonText;
    private final String rightButtonText;
    private final String unit;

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

        // 1. 标题与数值行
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

        TextView tvValue = new TextView(context);
        tvValue.setText(formatValue(minValue));
        tvValue.setTextSize(14f);
        tvValue.setTextColor(ContextCompat.getColor(context, R.color.brand_primary));
        tvValue.setTypeface(null, Typeface.BOLD);
        tvValue.setTag("value");
        titleRow.addView(tvValue);
        root.addView(titleRow);

        // 2. 左右调节按钮与滑动条行
        LinearLayout sliderRow = new LinearLayout(context);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sliderRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        sliderRowParams.topMargin = (int) (8 * density);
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
        slider.setValue(minValue);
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

        ThemePalette palette = io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        float val = (value instanceof Number) ? ((Number) value).floatValue() : minValue;
        val = Math.max(minValue, Math.min(maxValue, val));
        if (step > 0.0f) {
            float stepsCount = Math.round((val - minValue) / step);
            val = minValue + stepsCount * step;
            val = Math.max(minValue, Math.min(maxValue, val));
            val = Math.round(val * 100.0f) / 100.0f;
        }
        Slider slider = view.findViewWithTag("slider");
        if (slider != null) {
            slider.setValue(val);
        }
        TextView tvValue = view.findViewWithTag("value");
        if (tvValue != null) {
            tvValue.setText(formatValue(val));
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        Slider slider = view.findViewWithTag("slider");
        TextView tvValue = view.findViewWithTag("value");
        View btnLeft = view.findViewWithTag("btn_left");
        View btnRight = view.findViewWithTag("btn_right");

        if (slider != null) {
            slider.addOnChangeListener((s, value, fromUser) -> {
                if (!fromUser) return;
                if (tvValue != null) {
                    tvValue.setText(formatValue(value));
                }
                if ("dp".equals(unit)) {
                    listener.onValueChanged(Math.round(value));
                } else {
                    listener.onValueChanged(value);
                }
            });
        }

        if (btnLeft != null && slider != null) {
            btnLeft.setOnClickListener(v -> {
                float cur = slider.getValue();
                float next = Math.max(minValue, (float) (Math.round((cur - (step > 0 ? step : 1.0f)) * 100.0) / 100.0));
                slider.setValue(next);
                if (tvValue != null) {
                    tvValue.setText(formatValue(next));
                }
                if ("dp".equals(unit)) {
                    listener.onValueChanged(Math.round(next));
                } else {
                    listener.onValueChanged(next);
                }
            });
        }

        if (btnRight != null && slider != null) {
            btnRight.setOnClickListener(v -> {
                float cur = slider.getValue();
                float next = Math.min(maxValue, (float) (Math.round((cur + (step > 0 ? step : 1.0f)) * 100.0) / 100.0));
                slider.setValue(next);
                if (tvValue != null) {
                    tvValue.setText(formatValue(next));
                }
                if ("dp".equals(unit)) {
                    listener.onValueChanged(Math.round(next));
                } else {
                    listener.onValueChanged(next);
                }
            });
        }
    }

    private String formatValue(float val) {
        if ("dp".equals(unit)) {
            return Math.round(val) + " " + unit;
        } else if ("sp".equals(unit)) {
            if (Math.abs(val - Math.round(val)) < 1e-4f) {
                return Math.round(val) + " " + unit;
            } else {
                return String.format(Locale.US, "%.1f %s", val, unit);
            }
        } else if ("x".equals(unit)) {
            return String.format(Locale.US, "%.1fx", val);
        } else if ("em".equals(unit)) {
            if (Math.abs(val) < 1e-4f) val = 0.0f;
            return String.format(Locale.US, "%.2fem", val);
        } else {
            return String.format(Locale.US, "%.1f %s", val, unit).trim();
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

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvValue = view.findViewWithTag("value");
        if (tvValue != null) {
            tvValue.setTextColor(palette.accent);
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
