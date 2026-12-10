package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.font.FontOption;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * 字体选择与管理模板 (对应 ViewType.FONT_SELECTOR)
 * <p>
 * 特性：
 * 1. 上方提供标题、作用域重置图标及「+ 导入字体」动作按钮；
 * 2. 内置字体 4 列圆角选项卡，直接以对应 Typeface 渲染字体预览；
 * 3. 已导入自定义字体以 2 列圆角卡片网格展示，支持实时预览、点击选中及「重命名 / 删除」管理菜单；
 * 4. 完整遵循 ThemePalette 莫兰迪/古典视觉规范与多级作用域覆盖高亮。
 */
public class FontSelectorViewTemplate extends ViewTemplate {

    private static final class OptionHolder {
        final FontOption option;
        final View container;
        final TextView tvLabel;
        @Nullable final ImageView btnMore;
        final Typeface baseTypeface;

        OptionHolder(@NonNull FontOption option,
                     @NonNull View container,
                     @NonNull TextView tvLabel,
                     @Nullable ImageView btnMore,
                     @NonNull Typeface baseTypeface) {
            this.option = option;
            this.container = container;
            this.tvLabel = tvLabel;
            this.btnMore = btnMore;
            this.baseTypeface = baseTypeface;
        }
    }

    private static final class SelectorState {
        final List<OptionHolder> builtInHolders = new ArrayList<>();
        final List<OptionHolder> customHolders = new ArrayList<>();
        @NonNull String selectedFontId = FontOption.ID_SYSTEM;
        long boundFontVersion = -1L;
        @Nullable OnValueChangedListener valueChangedListener;
        @Nullable Runnable onImportRequested;
        @Nullable Runnable onFontsMutated;
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final boolean allowImport;

    public FontSelectorViewTemplate(@StringRes int titleRes, boolean allowImport) {
        this(titleRes, 0, allowImport);
    }

    public FontSelectorViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, boolean allowImport) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.allowImport = allowImport;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.FONT_SELECTOR;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public boolean isAllowImport() {
        return allowImport;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        SelectorState state = new SelectorState();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootParams.topMargin = (int) (16 * density);
        root.setLayoutParams(rootParams);
        root.setTag(R.id.tag_font_selector_state, state);

        // 1. 标题行（标题 + 作用域重置 + 右侧导入字体按钮）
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

        View spacer = new View(context);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1.0f));
        titleRow.addView(spacer);

        if (allowImport) {
            LinearLayout btnImport = new LinearLayout(context);
            btnImport.setOrientation(LinearLayout.HORIZONTAL);
            btnImport.setGravity(Gravity.CENTER_VERTICAL);
            btnImport.setClickable(true);
            btnImport.setFocusable(true);
            btnImport.setHapticFeedbackEnabled(false);
            btnImport.setPadding((int) (10 * density), (int) (5 * density), (int) (10 * density), (int) (5 * density));
            btnImport.setTag("btn_import");

            ImageView ivAdd = new ImageView(context);
            int iconSize = (int) (14 * density);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
            iconLp.setMarginEnd((int) (4 * density));
            ivAdd.setLayoutParams(iconLp);
            ivAdd.setImageResource(R.drawable.ic_add);
            ivAdd.setTag("iv_import_add");
            btnImport.addView(ivAdd);

            TextView tvImport = new TextView(context);
            tvImport.setText(R.string.settings_font_import_btn);
            tvImport.setTextSize(12f);
            tvImport.setTypeface(null, Typeface.BOLD);
            tvImport.setTag("tv_import_label");
            btnImport.addView(tvImport);

            btnImport.setOnClickListener(v -> {
                if (state.onImportRequested != null) {
                    state.onImportRequested.run();
                }
            });
            titleRow.addView(btnImport);
        }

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

        // 2. 内置预设字体行（4 列等分）
        LinearLayout builtInContainer = new LinearLayout(context);
        builtInContainer.setOrientation(LinearLayout.VERTICAL);
        builtInContainer.setTag("built_in_container");
        LinearLayout.LayoutParams builtInLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        builtInLp.topMargin = (int) (10 * density);
        builtInContainer.setLayoutParams(builtInLp);
        populateBuiltInGrid(context, builtInContainer, root, state);
        root.addView(builtInContainer);

        // 3. 已导入自定义字体区（2 列网格）
        TextView tvCustomHeader = new TextView(context);
        tvCustomHeader.setText(R.string.settings_font_custom_section);
        tvCustomHeader.setTextSize(11.5f);
        tvCustomHeader.setTag("custom_section_header");
        LinearLayout.LayoutParams customHeaderLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        customHeaderLp.topMargin = (int) (12 * density);
        tvCustomHeader.setLayoutParams(customHeaderLp);
        root.addView(tvCustomHeader);

        LinearLayout customContainer = new LinearLayout(context);
        customContainer.setOrientation(LinearLayout.VERTICAL);
        customContainer.setTag("custom_container");
        LinearLayout.LayoutParams customLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        customLp.topMargin = (int) (6 * density);
        customContainer.setLayoutParams(customLp);
        root.addView(customContainer);

        rebuildCustomGrid(root, state);

        root.setHapticFeedbackEnabled(false);
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    public void bindActionContext(@Nullable View view,
                                  @Nullable Runnable onImportRequested,
                                  @Nullable Runnable onFontsMutated) {
        if (view == null) return;
        SelectorState state = getState(view);
        if (state != null) {
            state.onImportRequested = onImportRequested;
            state.onFontsMutated = onFontsMutated;
        }
    }

    private void populateBuiltInGrid(@NonNull Context context,
                                     @NonNull LinearLayout container,
                                     @NonNull View root,
                                     @NonNull SelectorState state) {
        container.removeAllViews();
        state.builtInHolders.clear();

        float density = context.getResources().getDisplayMetrics().density;
        List<FontOption> builtIns = FontOption.getBuiltInFonts();
        int cols = builtIns.size();
        int gapPx = (int) (6 * density);
        int heightPx = (int) (40 * density);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                heightPx
        ));

        for (int i = 0; i < cols; i++) {
            FontOption opt = builtIns.get(i);
            Typeface baseTf = FontOption.resolveBuiltInTypeface(opt.getId());

            TextView tv = new TextView(context);
            if (opt.getDisplayNameRes() != 0) {
                tv.setText(opt.getDisplayNameRes());
            }
            tv.setTextSize(13f);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setClickable(true);
            tv.setFocusable(true);
            tv.setHapticFeedbackEnabled(false);
            tv.setTypeface(baseTf);

            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
            if (i > 0) {
                itemLp.setMarginStart(gapPx);
            }
            tv.setLayoutParams(itemLp);

            OptionHolder holder = new OptionHolder(opt, tv, tv, null, baseTf);
            state.builtInHolders.add(holder);

            tv.setOnClickListener(v -> selectFontOption(root, state, opt.getId()));
            row.addView(tv);
        }

        container.addView(row);
    }

    private void rebuildCustomGrid(@NonNull View root, @NonNull SelectorState state) {
        Context context = root.getContext();
        CustomFontManager fontManager = CustomFontManager.getInstance(context);
        List<FontOption> customFonts = fontManager.getCustomFonts();
        state.boundFontVersion = fontManager.getVersion();
        state.customHolders.clear();

        View headerView = root.findViewWithTag("custom_section_header");
        LinearLayout customContainer = root.findViewWithTag("custom_container");
        if (customContainer == null) return;
        customContainer.removeAllViews();

        if (customFonts.isEmpty()) {
            if (headerView != null) headerView.setVisibility(View.GONE);
            customContainer.setVisibility(View.GONE);
            return;
        }

        if (headerView != null) headerView.setVisibility(View.VISIBLE);
        customContainer.setVisibility(View.VISIBLE);

        float density = context.getResources().getDisplayMetrics().density;
        int cols = 2;
        int gapPx = (int) (6 * density);
        int heightPx = (int) (42 * density);
        int total = customFonts.size();
        int rows = (int) Math.ceil((double) total / cols);

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    heightPx
            );
            if (r > 0) rowLp.topMargin = gapPx;
            row.setLayoutParams(rowLp);

            for (int c = 0; c < cols; c++) {
                int index = r * cols + c;
                if (index < total) {
                    FontOption opt = customFonts.get(index);
                    OptionHolder holder = createCustomOptionItem(context, root, state, opt, density);
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) itemLp.setMarginStart(gapPx);
                    holder.container.setLayoutParams(itemLp);
                    state.customHolders.add(holder);
                    row.addView(holder.container);
                } else {
                    View placeholder = new View(context);
                    placeholder.setVisibility(View.INVISIBLE);
                    LinearLayout.LayoutParams placeLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
                    if (c > 0) placeLp.setMarginStart(gapPx);
                    placeholder.setLayoutParams(placeLp);
                    row.addView(placeholder);
                }
            }
            customContainer.addView(row);
        }
    }

    @NonNull
    private OptionHolder createCustomOptionItem(@NonNull Context context,
                                                @NonNull View root,
                                                @NonNull SelectorState state,
                                                @NonNull FontOption opt,
                                                float density) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);
        card.setHapticFeedbackEnabled(false);
        card.setPadding((int) (10 * density), 0, (int) (4 * density), 0);

        Typeface baseTf = CustomFontManager.getInstance(context).resolveTypeface(opt.getId());

        TextView tvName = new TextView(context);
        tvName.setText(opt.getDisplayName(context));
        tvName.setTextSize(13f);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        tvName.setGravity(Gravity.CENTER_VERTICAL);
        tvName.setTypeface(baseTf);
        tvName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        card.addView(tvName);

        ImageView btnMore = new ImageView(context);
        int moreSize = (int) (26 * density);
        LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(moreSize, moreSize);
        moreLp.setMarginStart((int) (2 * density));
        btnMore.setLayoutParams(moreLp);
        btnMore.setPadding((int) (4 * density), (int) (4 * density), (int) (4 * density), (int) (4 * density));
        btnMore.setImageResource(R.drawable.ic_more_vert);
        btnMore.setBackgroundResource(android.R.drawable.list_selector_background);
        btnMore.setClickable(true);
        btnMore.setFocusable(true);
        btnMore.setHapticFeedbackEnabled(false);
        card.addView(btnMore);

        card.setOnClickListener(v -> selectFontOption(root, state, opt.getId()));
        card.setOnLongClickListener(v -> {
            showManageFontDialog(root, state, opt);
            return true;
        });
        btnMore.setOnClickListener(v -> showManageFontDialog(root, state, opt));

        return new OptionHolder(opt, card, tvName, btnMore, baseTf);
    }

    private void selectFontOption(@NonNull View root, @NonNull SelectorState state, @NonNull String fontId) {
        state.selectedFontId = fontId;
        ThemePalette palette = ThemeManager.getInstance(root.getContext()).resolveAppPalette();
        updateAllOptionStyles(root, state, palette);
        if (state.valueChangedListener != null) {
            state.valueChangedListener.onValueChanged(fontId);
        }
    }

    private void showManageFontDialog(@NonNull View root, @NonNull SelectorState state, @NonNull FontOption opt) {
        Activity activity = findActivity(root.getContext());
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        String displayName = opt.getDisplayName(activity);
        String[] actions = new String[]{
                activity.getString(R.string.settings_font_action_rename),
                activity.getString(R.string.settings_font_action_delete)
        };
        new ZReaderSelectionDialog.Builder(activity)
                .setTitle(displayName)
                .setItems(actions, -1, (dialog, which, label) -> {
                    if (which == 0) {
                        showRenameFontDialog(activity, root, state, opt);
                    } else if (which == 1) {
                        showDeleteFontDialog(activity, root, state, opt);
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showRenameFontDialog(@NonNull Activity activity,
                                      @NonNull View root,
                                      @NonNull SelectorState state,
                                      @NonNull FontOption opt) {
        new ZReaderInputDialog.Builder(activity)
                .setTitle(R.string.settings_font_rename_title)
                .setHint(R.string.settings_font_rename_hint)
                .setInitialText(opt.getDisplayName(activity))
                .setMaxLength(48)
                .setPositiveButton(R.string.common_confirm, (dialog, inputText) -> {
                    if (CustomFontManager.getInstance(activity).renameCustomFont(opt.getId(), inputText)) {
                        dialog.dismiss();
                        Toast.makeText(activity, R.string.settings_font_rename_success, Toast.LENGTH_SHORT).show();
                        rebuildCustomGrid(root, state);
                        ThemePalette palette = ThemeManager.getInstance(activity).resolveAppPalette();
                        updateAllOptionStyles(root, state, palette);
                        if (state.onFontsMutated != null) {
                            state.onFontsMutated.run();
                        }
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showDeleteFontDialog(@NonNull Activity activity,
                                      @NonNull View root,
                                      @NonNull SelectorState state,
                                      @NonNull FontOption opt) {
        String displayName = opt.getDisplayName(activity);
        new ZReaderConfirmDialog.Builder(activity)
                .setTitle(R.string.settings_font_delete_title)
                .setMessage(activity.getString(R.string.settings_font_delete_msg, displayName))
                .setDangerous(true)
                .setPositiveButton(R.string.common_delete, dialog -> {
                    boolean wasSelected = opt.getId().equals(state.selectedFontId);
                    if (CustomFontManager.getInstance(activity).deleteCustomFont(opt.getId())) {
                        Toast.makeText(activity, activity.getString(R.string.settings_font_delete_success, displayName), Toast.LENGTH_SHORT).show();
                        if (wasSelected) {
                            state.selectedFontId = FontOption.ID_SYSTEM;
                        }
                        rebuildCustomGrid(root, state);
                        ThemePalette palette = ThemeManager.getInstance(activity).resolveAppPalette();
                        updateAllOptionStyles(root, state, palette);
                        if (state.onFontsMutated != null) {
                            state.onFontsMutated.run();
                        }
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        SelectorState state = getState(view);
        if (state == null) return;

        Context ctx = view.getContext();
        CustomFontManager fontManager = CustomFontManager.getInstance(ctx);
        if (state.boundFontVersion != fontManager.getVersion()) {
            rebuildCustomGrid(view, state);
        }

        String rawId = (value != null) ? String.valueOf(value) : FontOption.ID_SYSTEM;
        state.selectedFontId = fontManager.resolveEffectiveFontId(rawId);

        ThemePalette palette = ThemeManager.getInstance(ctx).resolveAppPalette();
        updateAllOptionStyles(view, state, palette);
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null) return;
        SelectorState state = getState(view);
        if (state != null) {
            state.valueChangedListener = listener;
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
            ((TextView) subView).setText(subtitleRes != 0 ? targetView.getContext().getString(subtitleRes) : "");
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

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) {
            tvSub.setTextColor(palette.textSecondary);
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
        }

        View btnImport = view.findViewWithTag("btn_import");
        if (btnImport != null) {
            float density = view.getContext().getResources().getDisplayMetrics().density;
            GradientDrawable importBg = new GradientDrawable();
            importBg.setCornerRadius(8 * density);
            importBg.setColor(ColorUtils.setAlphaComponent(palette.accent, palette.isDark ? 36 : 20));
            importBg.setStroke((int) Math.max(1, 1 * density), ColorUtils.setAlphaComponent(palette.accent, 110));
            btnImport.setBackground(importBg);

            ImageView ivAdd = btnImport.findViewWithTag("iv_import_add");
            if (ivAdd != null) {
                ivAdd.setImageTintList(ColorStateList.valueOf(palette.accent));
            }
            TextView tvImport = btnImport.findViewWithTag("tv_import_label");
            if (tvImport != null) {
                tvImport.setTextColor(palette.accent);
            }
        }

        TextView tvCustomHeader = view.findViewWithTag("custom_section_header");
        if (tvCustomHeader != null) {
            tvCustomHeader.setTextColor(palette.textSecondary);
        }

        SelectorState state = getState(view);
        if (state != null) {
            updateAllOptionStyles(view, state, palette);
        }
    }

    private void updateAllOptionStyles(@NonNull View root,
                                       @NonNull SelectorState state,
                                       @Nullable ThemePalette palette) {
        if (palette == null) return;
        float density = root.getContext().getResources().getDisplayMetrics().density;
        updateHoldersStyle(state.builtInHolders, state.selectedFontId, palette, density);
        updateHoldersStyle(state.customHolders, state.selectedFontId, palette, density);
    }

    private static void updateHoldersStyle(@NonNull List<OptionHolder> holders,
                                         @NonNull String selectedFontId,
                                         @NonNull ThemePalette palette,
                                         float density) {
        int contrastColor = ThemePalette.getContrastTextColor(palette.accent);
        int selectedStroke = (int) (1.5f * density);
        int normalStroke = (int) (1 * density);

        for (OptionHolder holder : holders) {
            boolean isSelected = holder.option.getId().equals(selectedFontId);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(8 * density);

            if (isSelected) {
                gd.setColor(palette.accent);
                gd.setStroke(selectedStroke, palette.accent);
                holder.container.setBackground(gd);
                holder.tvLabel.setTextColor(contrastColor);
                holder.tvLabel.setTypeface(holder.baseTypeface, Typeface.BOLD);
                if (holder.btnMore != null) {
                    holder.btnMore.setImageTintList(ColorStateList.valueOf(contrastColor));
                }
            } else {
                gd.setColor(palette.surfaceBg);
                gd.setStroke(normalStroke, palette.divider);
                holder.container.setBackground(gd);
                holder.tvLabel.setTextColor(palette.textSecondary);
                holder.tvLabel.setTypeface(holder.baseTypeface, Typeface.NORMAL);
                if (holder.btnMore != null) {
                    holder.btnMore.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
                }
            }
        }
    }

    @Nullable
    private static SelectorState getState(@Nullable View view) {
        if (view == null) return null;
        Object tag = view.getTag(R.id.tag_font_selector_state);
        return tag instanceof SelectorState ? (SelectorState) tag : null;
    }

    @Nullable
    private static Activity findActivity(@Nullable Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
