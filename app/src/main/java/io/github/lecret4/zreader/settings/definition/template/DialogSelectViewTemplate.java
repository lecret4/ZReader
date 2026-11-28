package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 弹窗选择模板 (对应 ViewType.DIALOG_SELECT)
 * 表现为整行条目，左侧主标题与副标题，右侧显示当前选中项文本及向右箭头；
 * 点击整行弹出 AlertDialog 单选列表。
 * 例如：前文缓存范围、简介译文显示位置、统一/段落/划词目标语言等。
 */
public class DialogSelectViewTemplate extends ViewTemplate {

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final List<UiText> optionLabels;
    @Nullable private final List<?> optionValues;
    private final boolean returnIndex; // true 表示监听器回调选中下标 (0, 1, 2)，false 表示回调 optionValues 或显示文本

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels, @Nullable List<?> optionValues) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.optionLabels = optionLabels != null ? Collections.unmodifiableList(new ArrayList<>(optionLabels)) : Collections.emptyList();
        this.optionValues = optionValues != null ? Collections.unmodifiableList(new ArrayList<>(optionValues)) : null;
        this.returnIndex = false;
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels, boolean returnIndex) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.optionLabels = optionLabels != null ? Collections.unmodifiableList(new ArrayList<>(optionLabels)) : Collections.emptyList();
        this.optionValues = null;
        this.returnIndex = returnIndex;
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels) {
        this(titleRes, subtitleRes, optionLabels, true);
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, List<UiText> optionLabels) {
        this(titleRes, 0, optionLabels, true);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.DIALOG_SELECT;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public List<UiText> getOptionLabels() {
        return optionLabels;
    }

    @Nullable
    public List<?> getOptionValues() {
        return optionValues;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);

        int padHorizontal = (int) (8 * density);
        int padVertical = (int) (10 * density);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(-padHorizontal, 0, -padHorizontal, 0);
        row.setLayoutParams(rowParams);
        row.setPadding(padHorizontal, padVertical, padHorizontal, padVertical);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        textCol.setLayoutParams(textParams);

        TextView tvTitle = new TextView(context);
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTag("title");
        textCol.addView(tvTitle);

        if (subtitleRes != 0) {
            TextView tvSub = new TextView(context);
            tvSub.setText(subtitleRes);
            tvSub.setTextSize(11f);
            tvSub.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvSub.setTag("subtitle");
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            subParams.topMargin = (int) (2 * density);
            tvSub.setLayoutParams(subParams);
            textCol.addView(tvSub);
        }
        row.addView(textCol);

        // 重置按钮
        ImageView btnReset = new ImageView(context);
        int resetSize = (int) (24 * density);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(resetSize, resetSize);
        resetParams.setMarginEnd((int) (6 * density));
        btnReset.setLayoutParams(resetParams);
        btnReset.setPadding((int) (3 * density), (int) (3 * density), (int) (3 * density), (int) (3 * density));
        btnReset.setImageResource(R.drawable.ic_restore);
        btnReset.setVisibility(View.GONE);
        btnReset.setTag("reset");
        row.addView(btnReset);

        // 当前值文本
        TextView tvVal = new TextView(context);
        tvVal.setTextSize(13f);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(ContextCompat.getColor(context, R.color.brand_primary));
        tvVal.setTag("val");
        if (!optionLabels.isEmpty()) {
            tvVal.setText(optionLabels.get(0).resolve(context));
        }
        row.addView(tvVal);

        // 箭头图标
        ImageView ivArrow = new ImageView(context);
        int arrowSize = (int) (18 * density);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(arrowSize, arrowSize);
        arrowParams.setMarginStart((int) (4 * density));
        ivArrow.setLayoutParams(arrowParams);
        ivArrow.setImageResource(R.drawable.ic_chevron_right);
        ivArrow.setTag("arrow");
        row.addView(ivArrow);

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(row, palette);

        return row;
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        view.setTag(R.id.tag_bound_value, value);
        TextView tvVal = view.findViewWithTag("val");
        if (tvVal == null) return;
        Context ctx = view.getContext();

        if (optionValues != null) {
            int idx = optionValues.indexOf(value);
            if (idx >= 0 && idx < optionLabels.size()) {
                tvVal.setText(optionLabels.get(idx).resolve(ctx));
                return;
            }
        }

        if (value instanceof Number) {
            int idx = ((Number) value).intValue();
            if (idx >= 0 && idx < optionLabels.size()) {
                tvVal.setText(optionLabels.get(idx).resolve(ctx));
            }
        } else if (value instanceof String) {
            String str = (String) value;
            boolean matched = false;
            if (optionValues != null) {
                for (int i = 0; i < optionValues.size() && i < optionLabels.size(); i++) {
                    if (String.valueOf(optionValues.get(i)).equalsIgnoreCase(str)) {
                        tvVal.setText(optionLabels.get(i).resolve(ctx));
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                for (UiText labelUi : optionLabels) {
                    String label = labelUi.resolve(ctx);
                    if (label.equalsIgnoreCase(str)) {
                        tvVal.setText(label);
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                String mapped = TranslationUtils.getLanguageDisplayName(ctx, str);
                for (UiText labelUi : optionLabels) {
                    String label = labelUi.resolve(ctx);
                    if (label.equalsIgnoreCase(mapped)) {
                        tvVal.setText(label);
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                tvVal.setText(str);
            }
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

    private int resolveSelectedIndex(@Nullable Context context, @Nullable Object currentValue) {
        if (currentValue == null || optionLabels.isEmpty()) {
            return 0;
        }
        String currentStr = String.valueOf(currentValue);
        if (optionValues != null) {
            int exactIdx = optionValues.indexOf(currentValue);
            if (exactIdx >= 0 && exactIdx < optionLabels.size()) {
                return exactIdx;
            }
            for (int i = 0; i < optionValues.size() && i < optionLabels.size(); i++) {
                Object optVal = optionValues.get(i);
                if (currentValue instanceof Number && optVal instanceof Number
                        && ((Number) optVal).intValue() == ((Number) currentValue).intValue()) {
                    return i;
                }
                if (String.valueOf(optVal).equalsIgnoreCase(currentStr)) {
                    return i;
                }
            }
        }
        if (optionValues == null && currentValue instanceof Number) {
            int num = ((Number) currentValue).intValue();
            if (num >= 0 && num < optionLabels.size()) {
                return num;
            }
        }
        String mappedVal = TranslationUtils.getLanguageDisplayName(context, currentStr);
        for (int i = 0; i < optionLabels.size(); i++) {
            String label = optionLabels.get(i).resolveOrNullContext(context);
            if (label.equalsIgnoreCase(currentStr) || label.equalsIgnoreCase(mappedVal)) {
                return i;
            }
        }
        return 0;
    }

    /**
     * 复用与设置页面完全一致的标题、选项与当前项高亮状态，直接弹出单选列表弹窗。
     */
    public void showSelectionDialog(@Nullable Context context,
                                    @Nullable Object currentValue,
                                    @Nullable OnValueChangedListener listener) {
        Activity activity = findActivity(context);
        if (activity == null || optionLabels.isEmpty()) return;

        int checkedItem = resolveSelectedIndex(activity, currentValue);
        CharSequence[] items = new CharSequence[optionLabels.size()];
        for (int i = 0; i < optionLabels.size(); i++) {
            items[i] = optionLabels.get(i).resolve(activity);
        }
        new ZReaderSelectionDialog.Builder(activity)
                .setTitle(titleRes)
                .setItems(items, checkedItem, (dialog, which, selectedLabel) -> {
                    if (which >= 0 && which < optionLabels.size() && listener != null) {
                        if (optionValues != null && which < optionValues.size()) {
                            listener.onValueChanged(optionValues.get(which));
                        } else if (returnIndex) {
                            listener.onValueChanged(which);
                        } else {
                            listener.onValueChanged(selectedLabel);
                        }
                    }
                })
                .show();
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;

        view.setOnClickListener(v -> {
            Object currentVal = view.getTag(R.id.tag_bound_value);
            if (currentVal == null) {
                TextView tvVal = view.findViewWithTag("val");
                currentVal = tvVal != null ? tvVal.getText().toString() : "";
            }
            showSelectionDialog(v.getContext(), currentVal, newValue -> {
                bindValue(view, newValue);
                listener.onValueChanged(newValue);
            });
        });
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

    @Override
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        view.setBackground(createItemRippleDrawable(view.getContext(), palette, 8f));

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) {
            tvSub.setTextColor(palette.textSecondary);
        }

        TextView tvVal = view.findViewWithTag("val");
        if (tvVal != null) {
            tvVal.setTextColor(palette.accent);
        }

        ImageView ivArrow = view.findViewWithTag("arrow");
        if (ivArrow != null) {
            ivArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
            btnReset.setBackground(createIconRippleDrawable(view.getContext(), palette));
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        view.setEnabled(isAvailable);
        view.setClickable(isAvailable);
        View reset = view.findViewWithTag("reset");
        if (reset != null) {
            reset.setEnabled(isAvailable);
        }
    }
}
