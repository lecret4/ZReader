package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.AdaptiveOptionTextView;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 分段按钮组模板 (对应 ViewType.TOGGLE_GROUP)
 * 水平相连的 MaterialButtonToggleGroup 样式，支持单选（如翻译质量档位）与多选（如自动翻译作品内容），
 * 并可联动下方的说明卡片框。
 * 支持隐藏 Title/Subtitle/Descriptions，支持每行最大数量 N 换行，以及语义化样式与选中动态文本。
 */
public class ToggleGroupViewTemplate extends ViewTemplate {

    /**
     * 选项按钮文本自定义格式化提供者（支持语义样式如斜体加粗，或根据选中状态动态切换文本如 Words/词数）
     */
    public interface OptionLabelProvider {
        CharSequence getLabel(int index, String key, String defaultLabel, boolean isChecked);
    }

    @StringRes private final int titleRes;
    @StringRes private final int subtitleRes;
    private final List<Integer> optionLabelResIds;
    private final List<String> optionKeys;
    private final boolean singleSelection;
    @Nullable private final List<Integer> dynamicDescriptionResIds;
    @StringRes private final int staticDescriptionRes;
    private final int maxItemsPerRow;
    @Nullable private final OptionLabelProvider labelProvider;
    private final boolean adaptTextWidth;

    public ToggleGroupViewTemplate(@StringRes int titleRes,
                                   @StringRes int subtitleRes,
                                   List<Integer> optionLabelResIds,
                                   @Nullable List<String> optionKeys,
                                   boolean singleSelection,
                                   @Nullable List<Integer> dynamicDescriptionResIds,
                                   @StringRes int staticDescriptionRes,
                                   int maxItemsPerRow,
                                   @Nullable OptionLabelProvider labelProvider,
                                   boolean adaptTextWidth) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.optionLabelResIds = optionLabelResIds != null ? Collections.unmodifiableList(new ArrayList<>(optionLabelResIds)) : Collections.emptyList();
        if (optionKeys != null) {
            this.optionKeys = Collections.unmodifiableList(new ArrayList<>(optionKeys));
        } else {
            List<String> idxKeys = new ArrayList<>(this.optionLabelResIds.size());
            for (int i = 0; i < this.optionLabelResIds.size(); i++) {
                idxKeys.add(String.valueOf(i));
            }
            this.optionKeys = Collections.unmodifiableList(idxKeys);
        }
        this.singleSelection = singleSelection;
        this.dynamicDescriptionResIds = dynamicDescriptionResIds != null ? Collections.unmodifiableList(new ArrayList<>(dynamicDescriptionResIds)) : null;
        this.staticDescriptionRes = staticDescriptionRes;
        this.maxItemsPerRow = Math.max(0, maxItemsPerRow);
        this.labelProvider = labelProvider;
        this.adaptTextWidth = adaptTextWidth;
    }

    public ToggleGroupViewTemplate(@StringRes int titleRes,
                                   @StringRes int subtitleRes,
                                   List<Integer> optionLabelResIds,
                                   @Nullable List<String> optionKeys,
                                   boolean singleSelection,
                                   @Nullable List<Integer> dynamicDescriptionResIds,
                                   @StringRes int staticDescriptionRes,
                                   int maxItemsPerRow,
                                   @Nullable OptionLabelProvider labelProvider) {
        this(titleRes, subtitleRes, optionLabelResIds, optionKeys, singleSelection, dynamicDescriptionResIds, staticDescriptionRes, maxItemsPerRow, labelProvider, false);
    }

    public ToggleGroupViewTemplate(@StringRes int titleRes,
                                   @StringRes int subtitleRes,
                                   List<Integer> optionLabelResIds,
                                   @Nullable List<String> optionKeys,
                                   boolean singleSelection,
                                   @Nullable List<Integer> dynamicDescriptionResIds,
                                   @StringRes int staticDescriptionRes) {
        this(titleRes, subtitleRes, optionLabelResIds, optionKeys, singleSelection, dynamicDescriptionResIds, staticDescriptionRes, 0, null, false);
    }

    public static class Builder {
        @StringRes private int titleRes;
        @StringRes private int subtitleRes;
        private List<Integer> optionLabelResIds = new ArrayList<>();
        private List<String> optionKeys;
        private boolean singleSelection = true;
        private List<Integer> dynamicDescriptionResIds;
        @StringRes private int staticDescriptionRes;
        private int maxItemsPerRow = 0;
        private OptionLabelProvider labelProvider;
        private boolean adaptTextWidth = false;

        public Builder title(@StringRes int titleRes) {
            this.titleRes = titleRes;
            return this;
        }

        public Builder subtitle(@StringRes int subtitleRes) {
            this.subtitleRes = subtitleRes;
            return this;
        }

        public Builder options(List<Integer> labelResIds) {
            this.optionLabelResIds = labelResIds;
            return this;
        }

        public Builder options(List<Integer> labelResIds, List<String> keys) {
            this.optionLabelResIds = labelResIds;
            this.optionKeys = keys;
            return this;
        }

        public Builder singleSelection(boolean single) {
            this.singleSelection = single;
            return this;
        }

        public Builder dynamicDescriptions(List<Integer> descResIds) {
            this.dynamicDescriptionResIds = descResIds;
            return this;
        }

        public Builder staticDescription(@StringRes int descRes) {
            this.staticDescriptionRes = descRes;
            return this;
        }

        public Builder maxItemsPerRow(int max) {
            this.maxItemsPerRow = max;
            return this;
        }

        public Builder labelProvider(OptionLabelProvider provider) {
            this.labelProvider = provider;
            return this;
        }

        public Builder adaptTextWidth(boolean adapt) {
            this.adaptTextWidth = adapt;
            return this;
        }

        public ToggleGroupViewTemplate build() {
            return new ToggleGroupViewTemplate(
                    titleRes,
                    subtitleRes,
                    optionLabelResIds,
                    optionKeys,
                    singleSelection,
                    dynamicDescriptionResIds,
                    staticDescriptionRes,
                    maxItemsPerRow,
                    labelProvider,
                    adaptTextWidth
            );
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * 构建无 Title、Subtitle、Description 的简洁呈现形式选项组（单选且必选）
     */
    public static ToggleGroupViewTemplate forPresentation(List<Integer> optionLabelResIds) {
        return new Builder()
                .title(0)
                .subtitle(0)
                .options(optionLabelResIds)
                .singleSelection(true)
                .build();
    }

    /**
     * 构建保留样式的多选 ToggleGroup（具有真实语义文本效果：斜体、加粗、下划线、删除）
     */
    public static ToggleGroupViewTemplate forRetainedStyles() {
        return forRetainedStyles(R.string.settings_retain_styles_title, R.string.settings_retain_styles_subtitle);
    }

    /**
     * 构建自定义标题的保留样式多选 ToggleGroup
     */
    public static ToggleGroupViewTemplate forRetainedStyles(@StringRes int titleRes, @StringRes int subtitleRes) {
        List<Integer> labels = Arrays.asList(
                R.string.settings_style_italic,
                R.string.settings_style_bold,
                R.string.settings_style_underline,
                R.string.settings_style_strikethrough
        );
        List<String> keys = Arrays.asList("italic", "bold", "underline", "strikethrough");

        OptionLabelProvider provider = (index, key, defaultLabel, isChecked) -> {
            try {
                SpannableString ss = new SpannableString(defaultLabel);
                if ("italic".equals(key)) {
                    ss.setSpan(new StyleSpan(Typeface.ITALIC), 0, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if ("bold".equals(key)) {
                    ss.setSpan(new StyleSpan(Typeface.BOLD), 0, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if ("underline".equals(key)) {
                    ss.setSpan(new UnderlineSpan(), 0, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if ("strikethrough".equals(key)) {
                    ss.setSpan(new StrikethroughSpan(), 0, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                return ss;
            } catch (Throwable t) {
                return defaultLabel;
            }
        };

        return new Builder()
                .title(titleRes)
                .subtitle(subtitleRes)
                .options(labels, keys)
                .singleSelection(false)
                .labelProvider(provider)
                .adaptTextWidth(true)
                .build();
    }

    public static ToggleGroupViewTemplate forQualityTier() {
        List<Integer> labels = Arrays.asList(
                R.string.settings_trans_quality_low,
                R.string.settings_trans_quality_mid,
                R.string.settings_trans_quality_high
        );

        List<Integer> descs = Arrays.asList(
                R.string.settings_trans_quality_low_desc,
                R.string.settings_trans_quality_mid_desc,
                R.string.settings_trans_quality_high_desc
        );

        return new ToggleGroupViewTemplate(
                R.string.settings_trans_quality_title,
                R.string.settings_trans_quality_subtitle,
                labels,
                null,
                true,
                descs,
                0
        );
    }

    @Override
    public ViewType getViewType() {
        return ViewType.TOGGLE_GROUP;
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

    public List<Integer> getOptionLabelResIds() {
        return optionLabelResIds;
    }

    public List<String> getOptionKeys() {
        return optionKeys;
    }

    public boolean isSingleSelection() {
        return singleSelection;
    }

    @Nullable
    public List<Integer> getDynamicDescriptionResIds() {
        return dynamicDescriptionResIds;
    }

    @StringRes
    public int getStaticDescriptionRes() {
        return staticDescriptionRes;
    }

    public int getMaxItemsPerRow() {
        return maxItemsPerRow;
    }

    public boolean isAdaptTextWidth() {
        return adaptTextWidth;
    }

    @Nullable
    public OptionLabelProvider getLabelProvider() {
        return labelProvider;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        boolean hasTitle = (titleRes != 0);
        boolean hasSubtitle = (subtitleRes != 0);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootParams.topMargin = (int) ((hasTitle ? 12 : 2) * density);
        root.setLayoutParams(rootParams);

        // 1. 标题行 (可选)
        if (hasTitle) {
            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            TextView tvTitle = new TextView(context);
            tvTitle.setText(titleRes);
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

            root.addView(titleRow);
        }

        // 2. 副标题 (可选)
        if (hasSubtitle) {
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
            root.addView(tvSub);
        }

        // 3. MaterialButtonToggleGroup 容器（支持按 maxItemsPerRow 换行）
        int total = optionLabelResIds.size();
        int chunkSize = (maxItemsPerRow > 0 && total > maxItemsPerRow) ? maxItemsPerRow : total;
        if (chunkSize <= 0) chunkSize = 1;

        int rowCount = (total + chunkSize - 1) / chunkSize;
        for (int r = 0; r < rowCount; r++) {
            MaterialButtonToggleGroup toggleGroup = new MaterialButtonToggleGroup(
                    context, null, com.google.android.material.R.attr.materialButtonToggleGroupStyle);
            toggleGroup.setSingleSelection(singleSelection);
            if (singleSelection) {
                toggleGroup.setSelectionRequired(true);
            }
            toggleGroup.setTag("toggle_group");

            LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            int top = (r == 0) ? (hasTitle ? 8 : (hasSubtitle ? 6 : 2)) : 6;
            groupParams.topMargin = (int) (top * density);
            toggleGroup.setLayoutParams(groupParams);

            int startIdx = r * chunkSize;
            int endIdx = Math.min(startIdx + chunkSize, total);
            int padH = (int) (8 * density);
            float textSizeSp = (maxItemsPerRow > 3 ? 12f : 13f);

            float[] rowWeights = new float[endIdx - startIdx];
            if (adaptTextWidth) {
                android.graphics.Paint measurePaint = new android.graphics.Paint();
                measurePaint.setTextSize(TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP, textSizeSp, context.getResources().getDisplayMetrics()));
                float padTotalPx = 2f * padH;

                for (int i = startIdx; i < endIdx; i++) {
                    String label = resolveOptionLabel(context, i);
                    String key = (i < optionKeys.size()) ? optionKeys.get(i) : label;
                    float w = 0;
                    try {
                        if (labelProvider != null) {
                            CharSequence s1 = labelProvider.getLabel(i, key, label, false);
                            CharSequence s2 = labelProvider.getLabel(i, key, label, true);
                            float w1 = s1 != null ? measurePaint.measureText(s1.toString()) : 0;
                            float w2 = s2 != null ? measurePaint.measureText(s2.toString()) : 0;
                            w = Math.max(w1, w2);
                        } else {
                            w = measurePaint.measureText(label);
                        }
                    } catch (Throwable t) {
                        w = label != null ? label.length() * 10f : 10f;
                    }
                    rowWeights[i - startIdx] = Math.max(w + padTotalPx, 1.0f);
                }
            }

            for (int i = startIdx; i < endIdx; i++) {
                String label = resolveOptionLabel(context, i);
                String key = (i < optionKeys.size()) ? optionKeys.get(i) : label;

                MaterialButton btn = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btn.setId(View.generateViewId());
                btn.setTag(i);
                btn.setCheckable(true);
                btn.setTransformationMethod(null); // 保留富文本 Span 与原始大小写
                btn.setPadding(padH, 0, padH, 0);
                btn.setMinWidth(0);
                btn.setMinimumWidth(0);
                btn.setInsetTop(0);
                btn.setInsetBottom(0);
                AdaptiveOptionTextView.applySingleLineAutoSize(btn, 9.0f, textSizeSp);

                CharSequence text = (labelProvider != null) ? labelProvider.getLabel(i, key, label, false) : label;
                btn.setText(text);

                float weight = adaptTextWidth ? rowWeights[i - startIdx] : 1.0f;
                LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
                btn.setLayoutParams(btnParams);
                toggleGroup.addView(btn);
            }

            root.addView(toggleGroup);
        }

        // 4. 说明框 (动态或静态)
        if (dynamicDescriptionResIds != null || staticDescriptionRes != 0) {
            TextView tvDesc = new TextView(context);
            tvDesc.setTag("desc");
            tvDesc.setTextSize(12f);
            tvDesc.setLineSpacing(3 * density, 1.0f);
            tvDesc.setPadding((int) (12 * density), (int) (10 * density), (int) (12 * density), (int) (10 * density));
            LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            descParams.topMargin = (int) (8 * density);
            tvDesc.setLayoutParams(descParams);

            if (staticDescriptionRes != 0) {
                tvDesc.setText(staticDescriptionRes);
            } else if (dynamicDescriptionResIds != null && !dynamicDescriptionResIds.isEmpty() && dynamicDescriptionResIds.get(0) != 0) {
                tvDesc.setText(dynamicDescriptionResIds.get(0));
            }
            root.addView(tvDesc);
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    private String resolveOptionLabel(@Nullable Context context, int index) {
        if (context == null || index < 0 || index >= optionLabelResIds.size()) return "";
        int resId = optionLabelResIds.get(index);
        return resId != 0 ? context.getString(resId) : "";
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        List<MaterialButtonToggleGroup> toggleGroups = getToggleGroups(view);
        if (toggleGroups.isEmpty()) return;
        TextView tvDesc = view.findViewWithTag("desc");
        Context ctx = view.getContext();

        view.setTag(R.id.tag_programmatic_binding, Boolean.TRUE);
        try {
            if (singleSelection) {
                int selectedIndex = -1;
                if (value instanceof Number) {
                    selectedIndex = ((Number) value).intValue();
                } else if (value instanceof String) {
                    String strVal = (String) value;
                    selectedIndex = optionKeys.indexOf(strVal);
                    if (selectedIndex < 0 && ctx != null) {
                        for (int i = 0; i < optionLabelResIds.size(); i++) {
                            if (resolveOptionLabel(ctx, i).equals(strVal)) {
                                selectedIndex = i;
                                break;
                            }
                        }
                    }
                }

                for (MaterialButtonToggleGroup group : toggleGroups) {
                    boolean hasSelectedInGroup = false;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child instanceof MaterialButton && child.getTag() instanceof Integer) {
                            int idx = (Integer) child.getTag();
                            boolean shouldCheck = (idx == selectedIndex);
                            MaterialButton btn = (MaterialButton) child;
                            if (btn.isChecked() != shouldCheck) {
                                btn.setChecked(shouldCheck);
                            }
                            if (shouldCheck) {
                                hasSelectedInGroup = true;
                            }
                            String label = resolveOptionLabel(ctx, idx);
                            String key = (idx < optionKeys.size()) ? optionKeys.get(idx) : label;
                            if (labelProvider != null) {
                                btn.setText(labelProvider.getLabel(idx, key, label, shouldCheck));
                            }
                        }
                    }
                    if (!hasSelectedInGroup && toggleGroups.size() > 1) {
                        group.clearChecked();
                    }
                }

                if (tvDesc != null && dynamicDescriptionResIds != null && selectedIndex >= 0 && selectedIndex < dynamicDescriptionResIds.size()) {
                    int descRes = dynamicDescriptionResIds.get(selectedIndex);
                    if (descRes != 0) tvDesc.setText(descRes);
                }
            } else {
                // 多选模式
                Set<String> checkedKeys = new HashSet<>();
                if (value instanceof Collection<?>) {
                    for (Object item : (Collection<?>) value) {
                        if (item != null) checkedKeys.add(item.toString());
                    }
                } else if (value instanceof String) {
                    String str = (String) value;
                    String[] parts = str.split(",");
                    for (String p : parts) {
                        if (!p.trim().isEmpty()) checkedKeys.add(p.trim());
                    }
                }

                for (MaterialButtonToggleGroup group : toggleGroups) {
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child instanceof MaterialButton && child.getTag() instanceof Integer) {
                            MaterialButton btn = (MaterialButton) child;
                            int idx = (Integer) child.getTag();
                            String label = resolveOptionLabel(ctx, idx);
                            String key = (idx < optionKeys.size()) ? optionKeys.get(idx) : label;
                            boolean shouldCheck = checkedKeys.contains(key) || checkedKeys.contains(label);
                            if (btn.isChecked() != shouldCheck) {
                                btn.setChecked(shouldCheck);
                            }
                            if (labelProvider != null) {
                                btn.setText(labelProvider.getLabel(idx, key, label, shouldCheck));
                            }
                        }
                    }
                }
            }
        } finally {
            view.setTag(R.id.tag_programmatic_binding, null);
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        List<MaterialButtonToggleGroup> toggleGroups = getToggleGroups(view);
        if (toggleGroups.isEmpty()) return;
        TextView tvDesc = view.findViewWithTag("desc");
        Context ctx = view.getContext();

        for (MaterialButtonToggleGroup group : toggleGroups) {
            group.addOnButtonCheckedListener((grp, checkedId, isChecked) -> {
                if (Boolean.TRUE.equals(view.getTag(R.id.tag_programmatic_binding))) {
                    return;
                }
                View checkedBtn = grp.findViewById(checkedId);
                if (checkedBtn instanceof MaterialButton && checkedBtn.getTag() instanceof Integer) {
                    int idx = (Integer) checkedBtn.getTag();
                    String label = resolveOptionLabel(ctx, idx);
                    String key = (idx < optionKeys.size()) ? optionKeys.get(idx) : label;
                    if (labelProvider != null) {
                        ((MaterialButton) checkedBtn).setText(labelProvider.getLabel(idx, key, label, isChecked));
                    }
                }

                if (singleSelection) {
                    if (!isChecked) return;
                    if (toggleGroups.size() > 1) {
                        for (MaterialButtonToggleGroup other : toggleGroups) {
                            if (other != grp) {
                                other.clearChecked();
                            }
                        }
                    }
                    if (checkedBtn != null && checkedBtn.getTag() instanceof Integer) {
                        int index = (Integer) checkedBtn.getTag();
                        if (tvDesc != null && dynamicDescriptionResIds != null && index < dynamicDescriptionResIds.size()) {
                            int descRes = dynamicDescriptionResIds.get(index);
                            if (descRes != 0) tvDesc.setText(descRes);
                        }
                        listener.onValueChanged(index);
                    }
                } else {
                    List<String> selectedKeys = new ArrayList<>();
                    for (MaterialButtonToggleGroup g : toggleGroups) {
                        for (int j = 0; j < g.getChildCount(); j++) {
                            View child = g.getChildAt(j);
                            if (child instanceof MaterialButton && ((MaterialButton) child).isChecked()) {
                                int bIdx = (Integer) child.getTag();
                                String bKey = (bIdx < optionKeys.size()) ? optionKeys.get(bIdx) : resolveOptionLabel(ctx, bIdx);
                                selectedKeys.add(bKey);
                            }
                        }
                    }
                    listener.onValueChanged(selectedKeys);
                }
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
        if (subView instanceof TextView && subtitleRes != 0) {
            ((TextView) subView).setText(subtitleRes);
        }
    }

    @Override
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
        Context context = view.getContext();
        float density = context.getResources().getDisplayMetrics().density;

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) {
            tvSub.setTextColor(palette.textSecondary);
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
        }

        List<MaterialButtonToggleGroup> toggleGroups = getToggleGroups(view);
        for (MaterialButtonToggleGroup tg : toggleGroups) {
            ThemeBinder.bindScopeToggleGroup(tg, palette);
        }

        TextView tvDesc = view.findViewWithTag("desc");
        if (tvDesc != null) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(palette.surfaceBg);
            gd.setCornerRadius(8 * density);
            gd.setStroke((int) (1 * density), palette.divider);
            tvDesc.setBackground(gd);
            tvDesc.setTextColor(palette.textSecondary);
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        List<MaterialButtonToggleGroup> toggleGroups = getToggleGroups(view);
        for (MaterialButtonToggleGroup tg : toggleGroups) {
            tg.setEnabled(isAvailable);
            for (int i = 0; i < tg.getChildCount(); i++) {
                View child = tg.getChildAt(i);
                if (child != null) child.setEnabled(isAvailable);
            }
        }
        View reset = view.findViewWithTag("reset");
        if (reset != null) {
            reset.setEnabled(isAvailable);
        }
    }

    private List<MaterialButtonToggleGroup> getToggleGroups(View root) {
        List<MaterialButtonToggleGroup> list = new ArrayList<>();
        findToggleGroupsRecursive(root, list);
        return list;
    }

    private void findToggleGroupsRecursive(View view, List<MaterialButtonToggleGroup> out) {
        if (view == null) return;
        if (view instanceof MaterialButtonToggleGroup) {
            out.add((MaterialButtonToggleGroup) view);
        } else if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                findToggleGroupsRecursive(vg.getChildAt(i), out);
            }
        }
    }
}
