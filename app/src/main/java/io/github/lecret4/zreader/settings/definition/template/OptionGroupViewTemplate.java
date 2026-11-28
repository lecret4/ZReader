package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.FontFamily;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 雅致单选按钮组模板 (对应 ViewType.OPTION_GROUP)
 * 专为正文字体、翻页方式、文字颜色等核心选项设计。
 * 彻底废除 Material Chip 默认的杂乱圆圈勾选，采用契合 App 莫兰迪/古典典雅设计语言的圆角选项卡，
 * 具备精致微描边、高对比度选中态、字体专属预览与全套主题自适应支持。
 */
public class OptionGroupViewTemplate extends ViewTemplate {

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final List<Integer> optionLabelResIds;
    @Nullable private final List<?> optionValues;
    private final int columns;

    public OptionGroupViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<Integer> optionLabelResIds, @Nullable List<?> optionValues, int columns) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.optionLabelResIds = optionLabelResIds != null ? Collections.unmodifiableList(new ArrayList<>(optionLabelResIds)) : Collections.emptyList();
        this.optionValues = optionValues != null ? Collections.unmodifiableList(new ArrayList<>(optionValues)) : null;
        this.columns = Math.max(0, columns);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, List<Integer> optionLabelResIds, @Nullable List<?> optionValues, int columns) {
        this(titleRes, 0, optionLabelResIds, optionValues, columns);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<Integer> optionLabelResIds, int columns) {
        this(titleRes, subtitleRes, optionLabelResIds, null, columns);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, List<Integer> optionLabelResIds, int columns) {
        this(titleRes, 0, optionLabelResIds, null, columns);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<Integer> optionLabelResIds, @Nullable List<?> optionValues) {
        this(titleRes, subtitleRes, optionLabelResIds, optionValues, 0);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, List<Integer> optionLabelResIds, @Nullable List<?> optionValues) {
        this(titleRes, 0, optionLabelResIds, optionValues, 0);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, List<Integer> optionLabelResIds) {
        this(titleRes, subtitleRes, optionLabelResIds, null, 0);
    }

    public OptionGroupViewTemplate(@StringRes int titleRes, List<Integer> optionLabelResIds) {
        this(titleRes, 0, optionLabelResIds, null, 0);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.OPTION_GROUP;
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

    @Nullable
    public List<?> getOptionValues() {
        return optionValues;
    }

    public int getColumns() {
        return columns;
    }

    private boolean isFontFamilyGroup() {
        return optionValues != null && !optionValues.isEmpty() && optionValues.get(0) instanceof FontFamily;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootParams.topMargin = (int) (16 * density);
        root.setLayoutParams(rootParams);

        // 1. 标题与重置按钮行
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
        btnReset.setHapticFeedbackEnabled(false);
        titleRow.addView(btnReset);

        root.addView(titleRow);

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
            root.addView(tvSub);
        }

        // 2. 独立圆角选项卡容器 (支持多行网格与占位对齐)
        LinearLayout groupContainer = new LinearLayout(context);
        groupContainer.setOrientation(LinearLayout.VERTICAL);
        groupContainer.setTag("option_container");
        LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        groupParams.topMargin = (int) (10 * density);
        groupContainer.setLayoutParams(groupParams);

        int total = optionLabelResIds.size();
        int effectiveCols = columns > 0 ? columns : Math.max(1, total);
        int rows = (int) Math.ceil((double) total / effectiveCols);
        int gapPx = (int) (6 * density);
        int heightPx = (int) (40 * density);
        boolean fontGroup = isFontFamilyGroup();

        for (int r = 0; r < rows; r++) {
            LinearLayout rowLayout = new LinearLayout(context);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    heightPx
            );
            if (r > 0) rowLp.topMargin = gapPx;
            rowLayout.setLayoutParams(rowLp);

            for (int c = 0; c < effectiveCols; c++) {
                int index = r * effectiveCols + c;
                if (index < total) {
                    int labelRes = optionLabelResIds.get(index);
                    TextView btnOption = new TextView(context);
                    if (labelRes != 0) btnOption.setText(labelRes);
                    btnOption.setTextSize(13f);
                    btnOption.setGravity(Gravity.CENTER);
                    btnOption.setClickable(true);
                    btnOption.setFocusable(true);
                    btnOption.setHapticFeedbackEnabled(false);
                    btnOption.setTag(index);

                    // 专属字体预览渲染
                    if (fontGroup && index < optionValues.size() && optionValues.get(index) instanceof FontFamily) {
                        FontFamily ff = (FontFamily) optionValues.get(index);
                        if (ff != FontFamily.SYSTEM) {
                            try {
                                btnOption.setTypeface(ff.getTypeface());
                            } catch (Exception ignored) {}
                        }
                    }

                    LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) {
                        itemParams.setMarginStart(gapPx);
                    }
                    btnOption.setLayoutParams(itemParams);
                    rowLayout.addView(btnOption);
                } else {
                    View placeholder = new View(context);
                    placeholder.setTag("placeholder");
                    placeholder.setVisibility(View.INVISIBLE);
                    LinearLayout.LayoutParams placeParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) {
                        placeParams.setMarginStart(gapPx);
                    }
                    placeholder.setLayoutParams(placeParams);
                    rowLayout.addView(placeholder);
                }
            }
            groupContainer.addView(rowLayout);
        }
        root.addView(groupContainer);
        root.setHapticFeedbackEnabled(false);

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    private List<TextView> getOptionViews(LinearLayout groupContainer) {
        List<TextView> list = new ArrayList<>();
        if (groupContainer == null) return list;
        findOptionViewsRecursive(groupContainer, list);
        Collections.sort(list, (a, b) -> {
            int tagA = a.getTag() instanceof Integer ? (Integer) a.getTag() : 0;
            int tagB = b.getTag() instanceof Integer ? (Integer) b.getTag() : 0;
            return Integer.compare(tagA, tagB);
        });
        return list;
    }

    private void findOptionViewsRecursive(ViewGroup parent, List<TextView> list) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof TextView && child.getTag() instanceof Integer) {
                list.add((TextView) child);
            } else if (child instanceof ViewGroup) {
                findOptionViewsRecursive((ViewGroup) child, list);
            }
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null || value == null) return;
        LinearLayout groupContainer = view.findViewWithTag("option_container");
        if (groupContainer == null) return;

        int targetIndex = -1;
        if (optionValues != null && optionValues.contains(value)) {
            targetIndex = optionValues.indexOf(value);
        } else if (value instanceof FontFamily) {
            FontFamily ff = (FontFamily) value;
            if (ff == FontFamily.SYSTEM) targetIndex = 0;
            else if (ff == FontFamily.SANS) targetIndex = 1;
            else if (ff == FontFamily.SERIF) targetIndex = 2;
            else if (ff == FontFamily.KAITI) targetIndex = 3;
        } else if (value instanceof PageAnimation) {
            PageAnimation pa = (PageAnimation) value;
            if (pa == PageAnimation.SCROLL) targetIndex = 0;
        } else if (value instanceof Number) {
            targetIndex = ((Number) value).intValue();
        } else if (value instanceof String) {
            String str = (String) value;
            Context ctx = view.getContext();
            if (optionValues != null) {
                for (int i = 0; i < optionValues.size(); i++) {
                    if (String.valueOf(optionValues.get(i)).equalsIgnoreCase(str)) {
                        targetIndex = i;
                        break;
                    }
                }
            }
            if (targetIndex < 0 && ctx != null) {
                for (int i = 0; i < optionLabelResIds.size(); i++) {
                    int resId = optionLabelResIds.get(i);
                    if (resId != 0 && ctx.getString(resId).equalsIgnoreCase(str)) {
                        targetIndex = i;
                        break;
                    }
                }
            }
        }

        view.setTag(R.id.tag_selected_index, targetIndex);
        ThemePalette palette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();
        updateSelectionStyle(groupContainer, targetIndex, palette);
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        LinearLayout groupContainer = view.findViewWithTag("option_container");
        if (groupContainer == null) return;

        List<TextView> optionViews = getOptionViews(groupContainer);
        for (int i = 0; i < optionViews.size(); i++) {
            TextView child = optionViews.get(i);
            final int index = i;
            child.setOnClickListener(v -> {
                view.setTag(R.id.tag_selected_index, index);
                ThemePalette palette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();
                updateSelectionStyle(groupContainer, index, palette);

                if (optionValues != null && index >= 0 && index < optionValues.size()) {
                    listener.onValueChanged(optionValues.get(index));
                } else {
                    listener.onValueChanged(index);
                }
            });
        }
    }

    private void updateSelectionStyle(LinearLayout groupContainer, int selectedIndex, ThemePalette palette) {
        if (groupContainer == null || palette == null) return;
        Context context = groupContainer.getContext();
        float density = context.getResources().getDisplayMetrics().density;

        List<TextView> optionViews = getOptionViews(groupContainer);
        for (int i = 0; i < optionViews.size(); i++) {
            TextView tv = optionViews.get(i);
            boolean isSelected = (i == selectedIndex);

            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(8 * density);

            if (isSelected) {
                gd.setColor(palette.accent);
                gd.setStroke((int) (1.5f * density), palette.accent);
                tv.setBackground(gd);
                tv.setTextColor(ThemePalette.getContrastTextColor(palette.accent));
                tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
            } else {
                gd.setColor(palette.surfaceBg);
                gd.setStroke((int) (1 * density), palette.divider);
                tv.setBackground(gd);
                tv.setTextColor(palette.textSecondary);
                tv.setTypeface(tv.getTypeface(), Typeface.NORMAL);
            }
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
    }

    @Override
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;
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

        LinearLayout groupContainer = view.findViewWithTag("option_container");
        if (groupContainer != null) {
            Object selectedObj = view.getTag(R.id.tag_selected_index);
            int selectedIndex = (selectedObj instanceof Integer) ? (Integer) selectedObj : 0;
            updateSelectionStyle(groupContainer, selectedIndex, palette);
        }
    }
}
