package io.github.lecret4.zreader.settings.definition.template;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.ui.TranslationPromptActivity;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Objects;

/**
 * 提示词编辑模板 (对应 ViewType.PROMPT)
 * 专门用于 AI 翻译 Prompt 模板。
 * 区别于普通单行输入框，提示词条目展示标题、多行 Prompt 截断预览与向右箭头，
 * 点击整行直接唤起专业的提示词编辑与变量调试界面。
 */
public class PromptViewTemplate extends ViewTemplate {

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    @StringRes
    private final int defaultPromptRes;

    public PromptViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, @StringRes int defaultPromptRes) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.defaultPromptRes = defaultPromptRes;
    }

    public PromptViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes) {
        this(titleRes, subtitleRes, 0);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.PROMPT;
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
    public int getDefaultPromptRes() {
        return defaultPromptRes;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public String getDefaultPrompt(@Nullable Context context) {
        return context != null && defaultPromptRes != 0 ? context.getString(defaultPromptRes) : "";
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

        TextView tvDesc = new TextView(context);
        if (defaultPromptRes != 0) tvDesc.setText(defaultPromptRes);
        tvDesc.setTextSize(11f);
        tvDesc.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvDesc.setSingleLine(true);
        tvDesc.setEllipsize(TextUtils.TruncateAt.END);
        tvDesc.setTag("prompt_preview");
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        subParams.topMargin = (int) (2 * density);
        tvDesc.setLayoutParams(subParams);
        textCol.addView(tvDesc);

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

        // 箭头图标
        ImageView ivArrow = new ImageView(context);
        int arrowSize = (int) (18 * density);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(arrowSize, arrowSize);
        arrowParams.setMarginStart((int) (6 * density));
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
        String resolved = (value != null) ? value.toString() : getDefaultPrompt(view.getContext());
        TextView tvPreview = view.findViewWithTag("prompt_preview");
        if (tvPreview != null) {
            tvPreview.setText(resolved);
        }
        view.setTag(R.id.tag_prompt_value, resolved);
    }

    public void bindLaunchContext(@Nullable View view,
                                  @Nullable ActivityResultLauncher<Intent> promptLauncher,
                                  @Nullable SettingScopeCoordinator scopeCoordinator,
                                  @Nullable SettingManager settingsManager) {
        if (view == null) return;
        view.setOnClickListener(v -> {
            Activity act = findActivity(view.getContext());
            if (act == null) return;

            SettingContext ctx = (scopeCoordinator != null)
                    ? scopeCoordinator.getCurrentSettingContext()
                    : SettingContext.global();

            SettingManager sm = (settingsManager != null) ? settingsManager : AppServices.getSettingManager();
            String fallbackPrompt = getDefaultPrompt(act);
            String current = readEffectivePrompt(sm, ctx, SettingKey.TRANS_PROMPT, fallbackPrompt);
            if (current == null) {
                TextView tvPreview = view.findViewWithTag("prompt_preview");
                current = tvPreview != null ? tvPreview.getText().toString() : fallbackPrompt;
            }
            String currentBatch = readEffectivePrompt(
                    sm, ctx,
                    SettingKey.TRANS_PROMPT_BATCH_APPEND,
                    TranslationPromptActivity.getDefaultBatchPrompt(act)
            );
            String currentRetainStyles = readEffectivePrompt(
                    sm, ctx,
                    SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND,
                    TranslationPromptActivity.getDefaultRetainStylesPrompt(act)
            );
            String defaultTargetCode = SettingDefinitions.getByKey(SettingKey.TRANS_TARGET_LANG, String.class).getDefaultValue();
            String tgtCode = readEffectivePrompt(sm, ctx, SettingKey.TRANS_TARGET_LANG, defaultTargetCode);
            String tgtDisplayName = TranslationUtils.getLanguageDisplayName(act, tgtCode);

            Intent intent = new Intent(act, TranslationPromptActivity.class);
            intent.putExtra(TranslationPromptActivity.EXTRA_CURRENT_PROMPT, current);
            intent.putExtra(TranslationPromptActivity.EXTRA_CURRENT_BATCH_PROMPT, currentBatch);
            intent.putExtra(TranslationPromptActivity.EXTRA_CURRENT_RETAIN_STYLES_PROMPT, currentRetainStyles);
            intent.putExtra(TranslationPromptActivity.EXTRA_TARGET_LANG, tgtDisplayName);
            intent.putExtra(TranslationPromptActivity.EXTRA_SCOPE, ctx.getScope().name());
            if (ctx.getShelfId() != null) {
                intent.putExtra(TranslationPromptActivity.EXTRA_SHELF_ID, ctx.getShelfId());
            }
            if (ctx.getBookUri() != null) {
                intent.putExtra(TranslationPromptActivity.EXTRA_BOOK_ID, ctx.getBookUri());
            }

            if (promptLauncher != null) {
                promptLauncher.launch(intent);
            } else {
                act.startActivity(intent);
            }
        });
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        bindLaunchContext(view, null, null, null);
    }

    public static boolean applyPromptResult(@Nullable SettingManager settingsManager,
                                            @Nullable SettingScopeCoordinator scopeCoordinator,
                                            @Nullable Intent data,
                                            @Nullable Context context) {
        if (settingsManager == null || data == null) return false;
        SettingContext ctx = (scopeCoordinator != null)
                ? scopeCoordinator.getCurrentSettingContext()
                : SettingContext.global();

        final boolean[] changed = {false};
        settingsManager.batchUpdate(batch -> {
            changed[0] |= savePromptExtra(batch, ctx, data,
                    TranslationPromptActivity.EXTRA_RESULT_PROMPT, SettingKey.TRANS_PROMPT,
                    context != null ? context.getString(R.string.prompt_default_base) : null);
            changed[0] |= savePromptExtra(batch, ctx, data,
                    TranslationPromptActivity.EXTRA_RESULT_BATCH_PROMPT, SettingKey.TRANS_PROMPT_BATCH_APPEND,
                    context != null ? context.getString(R.string.prompt_default_batch_append) : null);
            changed[0] |= savePromptExtra(batch, ctx, data,
                    TranslationPromptActivity.EXTRA_RESULT_RETAIN_STYLES_PROMPT, SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND,
                    context != null ? context.getString(R.string.prompt_default_retain_styles_append) : null);
        });
        return changed[0];
    }

    private static boolean savePromptExtra(@NonNull SettingManager.BatchEditor batch,
                                           @NonNull SettingContext ctx,
                                           @NonNull Intent data,
                                           String extraKey,
                                           SettingKey settingKey,
                                           @Nullable String defaultStr) {
        if (!data.hasExtra(extraKey)) {
            return false;
        }
        String value = data.getStringExtra(extraKey);
        if (value == null) {
            return false;
        }
        if (ctx.isGlobal() && defaultStr != null && defaultStr.equals(value)) {
            batch.set(settingKey, null, ctx);
        } else {
            batch.set(settingKey, value, ctx);
        }
        return true;
    }

    @Nullable
    private static String readEffectivePrompt(@Nullable SettingManager sm,
                                              @NonNull SettingContext ctx,
                                              SettingKey key,
                                              @Nullable String fallback) {
        if (sm == null) return fallback;
        Object val = sm.get(key, ctx);
        return val != null ? val.toString() : fallback;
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

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        View titleView = targetView.findViewWithTag("title");
        if (titleView instanceof TextView && titleRes != 0) {
            ((TextView) titleView).setText(titleRes);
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

        TextView tvDesc = view.findViewWithTag("prompt_preview");
        if (tvDesc != null) {
            tvDesc.setTextColor(palette.textSecondary);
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
