package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.switchmaterial.SwitchMaterial;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 开关模板 (对应 ViewType.SWITCH)
 * 包含：标题、一句话副标题/说明，右侧 MaterialSwitch 开关与可选位置的分割线
 */
public class SwitchViewTemplate extends ViewTemplate {

    public enum DividerPosition {
        NONE,
        TOP,
        BOTTOM,
        BOTH
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final DividerPosition dividerPosition;

    public SwitchViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, DividerPosition dividerPosition) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.dividerPosition = dividerPosition != null ? dividerPosition : DividerPosition.NONE;
    }

    public SwitchViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes) {
        this(titleRes, subtitleRes, DividerPosition.BOTTOM);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.SWITCH;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getTitle(Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public boolean hasSubtitle() {
        return subtitleRes != 0;
    }

    public DividerPosition getDividerPosition() {
        return dividerPosition;
    }

    private View createDividerView(Context context, float density, boolean hasSubtitle, String tag) {
        View divider = new View(context);
        int divMargin = hasSubtitle ? (int) (4 * density) : (int) (2 * density);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, (int) (1 * density)));
        divParams.topMargin = divMargin;
        divParams.bottomMargin = divMargin;
        divider.setLayoutParams(divParams);
        divider.setBackgroundColor(Color.parseColor("#F1F5F9"));
        divider.setTag(tag);
        return divider;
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

        boolean hasSubtitle = hasSubtitle();

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int verticalPadding = hasSubtitle ? (int) (8 * density) : (int) (2 * density);
        row.setPadding(0, verticalPadding, 0, verticalPadding);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        colParams.setMarginEnd((int) (12 * density));
        textCol.setLayoutParams(colParams);

        TextView tvTitle = new TextView(context);
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(13f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTag("title");
        textCol.addView(tvTitle);

        if (subtitleRes != 0) {
            String sub = context.getString(subtitleRes);
            TextView tvSub = new TextView(context);
            if (sub.contains("<") && sub.contains(">")) {
                tvSub.setText(androidx.core.text.HtmlCompat.fromHtml(sub, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY));
            } else {
                tvSub.setText(sub);
            }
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
        row.addView(btnReset);

        SwitchMaterial switchMaterial = new SwitchMaterial(context);
        switchMaterial.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        switchMaterial.setTag("switch");
        switchMaterial.setHapticFeedbackEnabled(false);
        row.addView(switchMaterial);

        row.setClickable(true);
        row.setFocusable(true);
        row.setHapticFeedbackEnabled(false);
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        row.setBackgroundResource(outValue.resourceId);

        row.setTag("row");
        if (dividerPosition == DividerPosition.TOP || dividerPosition == DividerPosition.BOTH) {
            root.addView(createDividerView(context, density, hasSubtitle, "divider_top"));
        }
        root.addView(row);
        root.setHapticFeedbackEnabled(false);

        if (dividerPosition == DividerPosition.BOTTOM || dividerPosition == DividerPosition.BOTH) {
            root.addView(createDividerView(context, density, hasSubtitle, "divider_bottom"));
        }

        ThemePalette palette = io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        SwitchMaterial sw = view.findViewWithTag("switch");
        if (sw != null) {
            boolean checked = Boolean.TRUE.equals(value);
            sw.setTag("programmatic"); // mark programmatic update
            sw.setChecked(checked);
            sw.setTag("switch"); // restore tag
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;
        SwitchMaterial sw = view.findViewWithTag("switch");
        if (sw != null) {
            sw.setOnCheckedChangeListener((btn, isChecked) -> {
                if (!"programmatic".equals(btn.getTag())) {
                    listener.onValueChanged(isChecked);
                }
            });
            View row = view.findViewWithTag("row");
            if (row != null) {
                row.setOnClickListener(v -> sw.toggle());
            } else {
                view.setOnClickListener(v -> sw.toggle());
            }
        }
    }

    @Override
    public void updateCustomizedState(View view, boolean isCustomized, SettingScope scope, Runnable onResetClicked) {
        super.updateCustomizedState(view, isCustomized, scope, onResetClicked);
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

        View topDivider = view.findViewWithTag("divider_top");
        if (topDivider != null) {
            topDivider.setBackgroundColor(palette.divider);
        }

        View bottomDivider = view.findViewWithTag("divider_bottom");
        if (bottomDivider != null) {
            bottomDivider.setBackgroundColor(palette.divider);
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
        }

        SwitchMaterial sw = view.findViewWithTag("switch");
        if (sw != null) {
            ThemeBinder.bindSwitch(sw, palette.accent);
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
                String sub = targetView.getContext().getString(subtitleRes);
                if (sub.contains("<") && sub.contains(">")) {
                    ((TextView) subView).setText(androidx.core.text.HtmlCompat.fromHtml(sub, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY));
                } else {
                    ((TextView) subView).setText(sub);
                }
            } else {
                ((TextView) subView).setText("");
            }
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        View sw = view.findViewWithTag("switch");
        if (sw != null) {
            sw.setEnabled(isAvailable);
        }
        View reset = view.findViewWithTag("reset");
        if (reset != null) {
            reset.setEnabled(isAvailable);
        }
    }
}
