package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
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
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * 弹窗选择模板 (对应 ViewType.DIALOG_SELECT)
 * 表现为整行条目，左侧主标题与副标题，右侧显示当前选中项文本（或汇总数量/无）及向右箭头；
 * 点击整行弹出 ZReaderSelectionDialog 单选或多选列表。
 */
public class DialogSelectViewTemplate extends ViewTemplate {

    public static final class DynamicOption {
        @NonNull public final CharSequence label;
        @Nullable public final CharSequence note;
        @Nullable public final Drawable icon;
        @NonNull public final Object value;

        public DynamicOption(@NonNull CharSequence label,
                             @Nullable CharSequence note,
                             @Nullable Drawable icon,
                             @NonNull Object value) {
            this.label = label;
            this.note = note;
            this.icon = icon;
            this.value = value;
        }
    }

    public interface DynamicOptionsProvider {
        @NonNull
        List<DynamicOption> loadOptions(@NonNull Context context);

        @NonNull
        String resolveDisplayText(@NonNull Context context, @Nullable Object value);
    }

    public interface CustomEditorLauncher {
        void launch(@NonNull Activity activity,
                    @Nullable Object currentValue,
                    @Nullable ActivityResultLauncher<Intent> launcher);

        @NonNull
        String resolveDisplayText(@NonNull Context context, @Nullable Object value);
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final List<UiText> optionLabels;
    @Nullable private final List<?> optionValues;
    private final boolean returnIndex; // true 表示监听器回调选中下标 (0, 1, 2)，false 表示回调 optionValues 或显示文本
    private final boolean multiSelect;
    private final boolean allowEmpty;
    @StringRes
    private final int multiPrefixRes;
    @StringRes
    private final int multiSuffixRes;
    @StringRes
    private final int emptyTextRes;
    @Nullable private final DynamicOptionsProvider dynamicOptionsProvider;
    @Nullable private final CustomEditorLauncher customEditorLauncher;
    @StringRes
    private final int dialogDescriptionRes;
    @StringRes
    private final int emptyOptionsToastRes;

    private DialogSelectViewTemplate(Builder builder) {
        this.titleRes = builder.titleRes;
        this.subtitleRes = builder.subtitleRes;
        this.optionLabels = builder.optionLabels != null
                ? Collections.unmodifiableList(new ArrayList<>(builder.optionLabels))
                : Collections.emptyList();
        this.optionValues = builder.optionValues != null
                ? Collections.unmodifiableList(new ArrayList<>(builder.optionValues))
                : null;
        this.returnIndex = builder.returnIndex;
        this.multiSelect = builder.multiSelect;
        this.allowEmpty = builder.allowEmpty;
        this.multiPrefixRes = builder.multiPrefixRes;
        this.multiSuffixRes = builder.multiSuffixRes;
        this.emptyTextRes = builder.emptyTextRes != 0 ? builder.emptyTextRes : R.string.common_none;
        this.dynamicOptionsProvider = builder.dynamicOptionsProvider;
        this.customEditorLauncher = builder.customEditorLauncher;
        this.dialogDescriptionRes = builder.dialogDescriptionRes;
        this.emptyOptionsToastRes = builder.emptyOptionsToastRes;
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels, @Nullable List<?> optionValues) {
        this(new Builder(titleRes)
                .subtitle(subtitleRes)
                .options(optionLabels)
                .optionValues(optionValues)
                .returnIndex(false));
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels, boolean returnIndex) {
        this(new Builder(titleRes)
                .subtitle(subtitleRes)
                .options(optionLabels)
                .returnIndex(returnIndex));
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<UiText> optionLabels) {
        this(titleRes, subtitleRes, optionLabels, true);
    }

    public DialogSelectViewTemplate(@StringRes int titleRes, List<UiText> optionLabels) {
        this(titleRes, 0, optionLabels, true);
    }

    public static final class Builder {
        @StringRes
        private final int titleRes;
        @StringRes
        private int subtitleRes = 0;
        private List<UiText> optionLabels = Collections.emptyList();
        @Nullable
        private List<?> optionValues = null;
        private boolean returnIndex = true;
        private boolean multiSelect = false;
        private boolean allowEmpty = false;
        @StringRes
        private int multiPrefixRes = 0;
        @StringRes
        private int multiSuffixRes = 0;
        @StringRes
        private int emptyTextRes = R.string.common_none;
        @Nullable
        private DynamicOptionsProvider dynamicOptionsProvider = null;
        @Nullable
        private CustomEditorLauncher customEditorLauncher = null;
        @StringRes
        private int dialogDescriptionRes = 0;
        @StringRes
        private int emptyOptionsToastRes = 0;

        public Builder(@StringRes int titleRes) {
            this.titleRes = titleRes;
        }

        public Builder subtitle(@StringRes int subtitleRes) {
            this.subtitleRes = subtitleRes;
            return this;
        }

        public Builder options(@Nullable List<UiText> optionLabels) {
            this.optionLabels = optionLabels != null ? optionLabels : Collections.emptyList();
            return this;
        }

        public Builder optionValues(@Nullable List<?> optionValues) {
            this.optionValues = optionValues;
            if (optionValues != null) {
                this.returnIndex = false;
            }
            return this;
        }

        public Builder returnIndex(boolean returnIndex) {
            this.returnIndex = returnIndex;
            return this;
        }

        public Builder multiSelect(boolean multiSelect) {
            this.multiSelect = multiSelect;
            return this;
        }

        public Builder allowEmpty(boolean allowEmpty) {
            this.allowEmpty = allowEmpty;
            return this;
        }

        public Builder multiCountTexts(@StringRes int prefixRes, @StringRes int suffixRes) {
            this.multiPrefixRes = prefixRes;
            this.multiSuffixRes = suffixRes;
            return this;
        }

        public Builder emptyText(@StringRes int emptyTextRes) {
            this.emptyTextRes = emptyTextRes;
            return this;
        }

        public Builder dynamicOptionsProvider(@Nullable DynamicOptionsProvider provider) {
            this.dynamicOptionsProvider = provider;
            if (provider != null) {
                this.returnIndex = false;
            }
            return this;
        }

        public Builder customEditorLauncher(@Nullable CustomEditorLauncher launcher) {
            this.customEditorLauncher = launcher;
            if (launcher != null) {
                this.returnIndex = false;
            }
            return this;
        }

        public Builder dialogDescription(@StringRes int dialogDescriptionRes) {
            this.dialogDescriptionRes = dialogDescriptionRes;
            return this;
        }

        public Builder emptyOptionsToast(@StringRes int emptyOptionsToastRes) {
            this.emptyOptionsToastRes = emptyOptionsToastRes;
            return this;
        }

        public DialogSelectViewTemplate build() {
            return new DialogSelectViewTemplate(this);
        }
    }

    public boolean hasCustomEditorLauncher() {
        return customEditorLauncher != null;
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
        int padVertical = (int) (13 * density);
        int marginVertical = (int) (3 * density);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(-padHorizontal, marginVertical, -padHorizontal, marginVertical);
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
        tvVal.setSingleLine(true);
        tvVal.setEllipsize(TextUtils.TruncateAt.END);
        if (dynamicOptionsProvider != null || customEditorLauncher != null) {
            tvVal.setMaxWidth((int) (140 * density));
        }
        tvVal.setTag("val");
        if (customEditorLauncher != null) {
            tvVal.setText(customEditorLauncher.resolveDisplayText(context, null));
        } else if (dynamicOptionsProvider != null) {
            tvVal.setText(dynamicOptionsProvider.resolveDisplayText(context, null));
        } else if (allowEmpty) {
            tvVal.setText(resolveEmptyText(context));
        } else if (!optionLabels.isEmpty()) {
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
        if (view == null) return;
        view.setTag(R.id.tag_bound_value, value);
        TextView tvVal = view.findViewWithTag("val");
        if (tvVal == null) return;
        Context ctx = view.getContext();

        if (customEditorLauncher != null) {
            tvVal.setText(customEditorLauncher.resolveDisplayText(ctx, value));
            return;
        }

        if (dynamicOptionsProvider != null) {
            tvVal.setText(dynamicOptionsProvider.resolveDisplayText(ctx, value));
            return;
        }

        if (multiSelect) {
            List<Integer> selectedIndices = resolveSelectedIndices(ctx, value);
            tvVal.setText(formatMultiSelectionText(ctx, selectedIndices));
            return;
        }

        if (allowEmpty && isSingleValueEmpty(value)) {
            tvVal.setText(resolveEmptyText(ctx));
            return;
        }
        if (value == null) return;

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

    private String resolveEmptyText(@Nullable Context context) {
        if (context == null) return "";
        return context.getString(emptyTextRes != 0 ? emptyTextRes : R.string.common_none);
    }

    private boolean isSingleValueEmpty(@Nullable Object value) {
        if (value == null) return true;
        if (value instanceof Number && optionValues == null) {
            return ((Number) value).intValue() < 0;
        }
        if (value instanceof String) {
            String str = ((String) value).trim();
            return str.isEmpty();
        }
        return false;
    }

    private int resolveOptionIndex(@Nullable Context context, @Nullable Object itemValue) {
        if (itemValue == null || optionLabels.isEmpty()) {
            return -1;
        }
        String itemStr = String.valueOf(itemValue);
        if (optionValues != null) {
            int exactIdx = optionValues.indexOf(itemValue);
            if (exactIdx >= 0 && exactIdx < optionLabels.size()) {
                return exactIdx;
            }
            for (int i = 0; i < optionValues.size() && i < optionLabels.size(); i++) {
                Object optVal = optionValues.get(i);
                if (itemValue instanceof Number && optVal instanceof Number
                        && ((Number) optVal).intValue() == ((Number) itemValue).intValue()) {
                    return i;
                }
                if (String.valueOf(optVal).equalsIgnoreCase(itemStr)) {
                    return i;
                }
            }
        }
        if (optionValues == null && itemValue instanceof Number) {
            int num = ((Number) itemValue).intValue();
            if (num >= 0 && num < optionLabels.size()) {
                return num;
            }
        }
        String mappedVal = TranslationUtils.getLanguageDisplayName(context, itemStr);
        for (int i = 0; i < optionLabels.size(); i++) {
            String label = optionLabels.get(i).resolveOrNullContext(context);
            if (label.equalsIgnoreCase(itemStr) || label.equalsIgnoreCase(mappedVal)) {
                return i;
            }
        }
        return -1;
    }

    private int resolveSelectedIndex(@Nullable Context context, @Nullable Object currentValue) {
        if (allowEmpty && isSingleValueEmpty(currentValue)) {
            return -1;
        }
        int matched = resolveOptionIndex(context, currentValue);
        return matched >= 0 ? matched : (allowEmpty ? -1 : 0);
    }

    @NonNull
    private List<Integer> resolveSelectedIndices(@Nullable Context context, @Nullable Object currentValue) {
        if (optionLabels.isEmpty() || currentValue == null) {
            return Collections.emptyList();
        }
        boolean[] flags = new boolean[optionLabels.size()];
        if (currentValue instanceof Collection<?>) {
            for (Object entry : (Collection<?>) currentValue) {
                int idx = resolveOptionIndex(context, entry);
                if (idx >= 0 && idx < flags.length) {
                    flags[idx] = true;
                }
            }
        } else if (currentValue instanceof String) {
            String raw = ((String) currentValue).trim();
            if (!raw.isEmpty()) {
                for (String part : raw.split(",")) {
                    int idx = resolveOptionIndex(context, part.trim());
                    if (idx >= 0 && idx < flags.length) {
                        flags[idx] = true;
                    }
                }
            }
        } else {
            int idx = resolveOptionIndex(context, currentValue);
            if (idx >= 0 && idx < flags.length) {
                flags[idx] = true;
            }
        }
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < flags.length; i++) {
            if (flags[i]) {
                result.add(i);
            }
        }
        return result;
    }

    @NonNull
    private String formatMultiSelectionText(@NonNull Context context, @NonNull List<Integer> selectedIndices) {
        int count = selectedIndices.size();
        if (count == 0) {
            return resolveEmptyText(context);
        }
        if (count == 1) {
            int idx = selectedIndices.get(0);
            if (idx >= 0 && idx < optionLabels.size()) {
                return optionLabels.get(idx).resolve(context);
            }
        }
        String prefix = multiPrefixRes != 0 ? context.getString(multiPrefixRes) : "";
        String suffix = multiSuffixRes != 0 ? context.getString(multiSuffixRes) : "";
        return prefix + count + suffix;
    }

    /**
     * 复用与设置页面完全一致的标题、选项与当前项高亮状态，直接弹出单选或多选列表弹窗。
     */
    public void showSelectionDialog(@Nullable Context context,
                                    @Nullable Object currentValue,
                                    @Nullable OnValueChangedListener listener) {
        Activity activity = findActivity(context);
        if (activity == null) return;

        if (dynamicOptionsProvider != null) {
            List<DynamicOption> dynamicOptions = dynamicOptionsProvider.loadOptions(activity);
            if (dynamicOptions.isEmpty()) {
                if (emptyOptionsToastRes != 0) {
                    Toast.makeText(activity, emptyOptionsToastRes, Toast.LENGTH_SHORT).show();
                }
                return;
            }
            List<ZReaderSelectionDialog.SelectionItem> selectionItems = new ArrayList<>(dynamicOptions.size());
            int checkedItem = -1;
            String currentStr = currentValue != null ? String.valueOf(currentValue).trim() : "";
            for (int i = 0; i < dynamicOptions.size(); i++) {
                DynamicOption opt = dynamicOptions.get(i);
                selectionItems.add(new ZReaderSelectionDialog.SelectionItem(opt.label, opt.note, opt.icon));
                if (!currentStr.isEmpty() && String.valueOf(opt.value).equalsIgnoreCase(currentStr)) {
                    checkedItem = i;
                }
            }
            ZReaderSelectionDialog.Builder dialogBuilder = new ZReaderSelectionDialog.Builder(activity)
                    .setTitle(titleRes)
                    .setAllowEmptySelection(allowEmpty)
                    .setItemsWithNotes(selectionItems, checkedItem, (dialog, which, selectedLabel) -> {
                        if (listener == null) return;
                        if (which == -1 && allowEmpty) {
                            listener.onValueChanged("");
                            return;
                        }
                        if (which >= 0 && which < dynamicOptions.size()) {
                            listener.onValueChanged(dynamicOptions.get(which).value);
                        }
                    });
            if (dialogDescriptionRes != 0) {
                dialogBuilder.setDescription(dialogDescriptionRes);
            }
            dialogBuilder.show();
            return;
        }

        if (optionLabels.isEmpty()) return;

        CharSequence[] items = new CharSequence[optionLabels.size()];
        for (int i = 0; i < optionLabels.size(); i++) {
            items[i] = optionLabels.get(i).resolve(activity);
        }

        if (multiSelect) {
            List<Integer> selected = resolveSelectedIndices(activity, currentValue);
            boolean[] initialStates = new boolean[optionLabels.size()];
            for (int idx : selected) {
                if (idx >= 0 && idx < initialStates.length) {
                    initialStates[idx] = true;
                }
            }
            new ZReaderSelectionDialog.Builder(activity)
                    .setTitle(titleRes)
                    .setMultiSelectItems(items, initialStates, allowEmpty, (dialog, selectedStates, selectedIndices) -> {
                        if (listener == null) return;
                        List<Object> selectedValues = new ArrayList<>(selectedIndices.size());
                        for (int idx : selectedIndices) {
                            if (optionValues != null && idx >= 0 && idx < optionValues.size()) {
                                selectedValues.add(optionValues.get(idx));
                            } else if (returnIndex) {
                                selectedValues.add(idx);
                            } else if (idx >= 0 && idx < items.length) {
                                selectedValues.add(items[idx].toString());
                            }
                        }
                        listener.onValueChanged(selectedValues);
                    })
                    .show();
            return;
        }

        int checkedItem = resolveSelectedIndex(activity, currentValue);
        new ZReaderSelectionDialog.Builder(activity)
                .setTitle(titleRes)
                .setAllowEmptySelection(allowEmpty)
                .setItems(items, checkedItem, (dialog, which, selectedLabel) -> {
                    if (listener == null) return;
                    if (which == -1 && allowEmpty) {
                        listener.onValueChanged(optionValues == null && returnIndex ? -1 : "");
                        return;
                    }
                    if (which >= 0 && which < optionLabels.size()) {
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

    public void bindLaunchContext(@Nullable View view,
                                  @Nullable ActivityResultLauncher<Intent> launcher) {
        if (view == null || customEditorLauncher == null) return;
        view.setOnClickListener(v -> {
            Activity activity = findActivity(v.getContext());
            if (activity == null) return;
            Object currentVal = view.getTag(R.id.tag_bound_value);
            customEditorLauncher.launch(activity, currentVal, launcher);
        });
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        if (customEditorLauncher != null) {
            bindLaunchContext(view, null);
            return;
        }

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
