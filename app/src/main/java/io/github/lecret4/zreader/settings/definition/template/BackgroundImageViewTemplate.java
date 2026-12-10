package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 阅读器自定义背景图片管理模板 (对应 ViewType.BACKGROUND_IMAGE)
 * <p>
 * 特性：
 * 1. 展示当前作用域下的单张背景图片缩略图预览（未设置时显示优雅空态引导）；
 * 2. 提供「导入 / 更换图片」与「移除背景」操作入口；
 * 3. 支持跟随 ThemePalette 与多级作用域重置交互。
 */
public class BackgroundImageViewTemplate extends ViewTemplate {

    private static final class SelectorState {
        @NonNull String boundFileName = "";
        @Nullable OnValueChangedListener valueChangedListener;
        @Nullable Runnable onImportRequested;
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;

    public BackgroundImageViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.BACKGROUND_IMAGE;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        SelectorState state = new SelectorState();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rootLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rootLp.topMargin = (int) (16 * density);
        root.setLayoutParams(rootLp);
        root.setTag(R.id.tag_bg_selector_state, state);

        // 1. 标题行（标题 + 作用域重置）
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

        // 2. 缩略图 / 空态预览卡片
        MaterialCardView previewCard = new MaterialCardView(context);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (136 * density)
        );
        cardLp.topMargin = (int) (10 * density);
        previewCard.setLayoutParams(cardLp);
        previewCard.setRadius(10 * density);
        previewCard.setCardElevation(0f);
        previewCard.setStrokeWidth((int) (1 * density));
        previewCard.setClickable(true);
        previewCard.setFocusable(true);
        previewCard.setHapticFeedbackEnabled(false);
        previewCard.setTag("bg_preview_card");

        FrameLayout frame = new FrameLayout(context);
        frame.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        ImageView ivThumb = new ImageView(context);
        ivThumb.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivThumb.setVisibility(View.GONE);
        ivThumb.setTag("iv_bg_thumb");
        frame.addView(ivThumb);

        // 空态提示容器
        LinearLayout emptyBox = new LinearLayout(context);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        int emptyPad = (int) (16 * density);
        emptyBox.setPadding(emptyPad, emptyPad, emptyPad, emptyPad);
        emptyBox.setTag("layout_bg_empty");

        ImageView ivEmptyIcon = new ImageView(context);
        int iconSize = (int) (30 * density);
        ivEmptyIcon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        ivEmptyIcon.setImageResource(R.drawable.ic_image);
        ivEmptyIcon.setTag("iv_bg_empty_icon");
        emptyBox.addView(ivEmptyIcon);

        TextView tvEmptyTitle = new TextView(context);
        tvEmptyTitle.setText(R.string.settings_bg_empty_title);
        tvEmptyTitle.setTextSize(13f);
        tvEmptyTitle.setTypeface(null, Typeface.BOLD);
        tvEmptyTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams emptyTitleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        emptyTitleLp.topMargin = (int) (6 * density);
        tvEmptyTitle.setLayoutParams(emptyTitleLp);
        tvEmptyTitle.setTag("tv_bg_empty_title");
        emptyBox.addView(tvEmptyTitle);

        TextView tvEmptyHint = new TextView(context);
        tvEmptyHint.setText(R.string.settings_bg_empty_hint);
        tvEmptyHint.setTextSize(11f);
        tvEmptyHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams emptyHintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        emptyHintLp.topMargin = (int) (2 * density);
        tvEmptyHint.setLayoutParams(emptyHintLp);
        tvEmptyHint.setTag("tv_bg_empty_hint");
        emptyBox.addView(tvEmptyHint);

        frame.addView(emptyBox);

        // 分辨率角标
        TextView tvBadge = new TextView(context);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START
        );
        int badgeMargin = (int) (8 * density);
        badgeLp.setMargins(badgeMargin, badgeMargin, badgeMargin, badgeMargin);
        tvBadge.setLayoutParams(badgeLp);
        tvBadge.setPadding((int) (8 * density), (int) (3 * density), (int) (8 * density), (int) (3 * density));
        tvBadge.setTextSize(10.5f);
        tvBadge.setTextColor(Color.WHITE);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(6 * density);
        badgeBg.setColor(0x99111827);
        tvBadge.setBackground(badgeBg);
        tvBadge.setVisibility(View.GONE);
        tvBadge.setTag("tv_bg_badge");
        frame.addView(tvBadge);

        previewCard.addView(frame);
        previewCard.setOnClickListener(v -> {
            if (state.onImportRequested != null) {
                state.onImportRequested.run();
            }
        });
        root.addView(previewCard);

        // 3. 操作按钮行（仅在已设置背景图片时显示更换与移除按钮）
        LinearLayout actionsRow = new LinearLayout(context);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actionsLp.topMargin = (int) (10 * density);
        actionsRow.setLayoutParams(actionsLp);
        actionsRow.setVisibility(View.GONE);
        actionsRow.setTag("layout_bg_actions");

        MaterialButton btnImport = new MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnImport.setText(R.string.settings_bg_replace_btn);
        btnImport.setTextSize(12.5f);
        btnImport.setAllCaps(false);
        btnImport.setCornerRadius((int) (8 * density));
        btnImport.setIconResource(R.drawable.ic_folder_open);
        btnImport.setIconSize((int) (16 * density));
        btnImport.setIconPadding((int) (6 * density));
        btnImport.setInsetTop(0);
        btnImport.setInsetBottom(0);
        btnImport.setMinimumHeight((int) (38 * density));
        btnImport.setMinHeight((int) (38 * density));
        btnImport.setHapticFeedbackEnabled(false);
        btnImport.setTag("btn_bg_import");
        LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(0, (int) (38 * density), 1.0f);
        btnImport.setLayoutParams(importLp);
        btnImport.setOnClickListener(v -> {
            if (state.onImportRequested != null) {
                state.onImportRequested.run();
            }
        });
        actionsRow.addView(btnImport);

        MaterialButton btnClear = new MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnClear.setText(R.string.settings_bg_clear_btn);
        btnClear.setTextSize(12.5f);
        btnClear.setAllCaps(false);
        btnClear.setCornerRadius((int) (8 * density));
        btnClear.setIconResource(R.drawable.ic_delete);
        btnClear.setIconSize((int) (16 * density));
        btnClear.setIconPadding((int) (6 * density));
        btnClear.setInsetTop(0);
        btnClear.setInsetBottom(0);
        btnClear.setMinimumHeight((int) (38 * density));
        btnClear.setMinHeight((int) (38 * density));
        btnClear.setHapticFeedbackEnabled(false);
        btnClear.setTag("btn_bg_clear");
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (38 * density));
        clearLp.setMarginStart((int) (8 * density));
        btnClear.setLayoutParams(clearLp);
        btnClear.setOnClickListener(v -> {
            state.boundFileName = "";
            showEmptyState(root);
            if (state.valueChangedListener != null) {
                state.valueChangedListener.onValueChanged("");
            }
            Toast.makeText(context, R.string.settings_bg_clear_success, Toast.LENGTH_SHORT).show();
        });
        actionsRow.addView(btnClear);

        root.addView(actionsRow);

        root.setHapticFeedbackEnabled(false);
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);
        return root;
    }

    public void bindActionContext(@Nullable View view, @Nullable Runnable onImportRequested) {
        if (view == null) return;
        SelectorState state = getState(view);
        if (state != null) {
            state.onImportRequested = onImportRequested;
        }
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        TextView tvTitle = targetView.findViewWithTag("title");
        if (tvTitle != null && titleRes != 0) tvTitle.setText(titleRes);
        TextView tvSub = targetView.findViewWithTag("subtitle");
        if (tvSub != null && subtitleRes != 0) tvSub.setText(subtitleRes);
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        SelectorState state = getState(view);
        if (state == null) return;

        String fileName = (value instanceof String) ? ((String) value).trim() : "";
        state.boundFileName = fileName;

        if (!ReaderBackgroundManager.hasBackground(fileName)) {
            showEmptyState(view);
            return;
        }

        ImageView ivThumb = view.findViewWithTag("iv_bg_thumb");
        View emptyBox = view.findViewWithTag("layout_bg_empty");
        TextView tvBadge = view.findViewWithTag("tv_bg_badge");
        View actionsRow = view.findViewWithTag("layout_bg_actions");

        if (emptyBox != null) emptyBox.setVisibility(View.GONE);
        if (ivThumb != null) ivThumb.setVisibility(View.VISIBLE);
        if (actionsRow != null) actionsRow.setVisibility(View.VISIBLE);

        ReaderBackgroundManager bgManager = ReaderBackgroundManager.getInstance(view.getContext());
        ReaderBackgroundManager.LoadedBackground cached = bgManager.getCachedBackground(fileName, 720, 360);
        if (cached != null) {
            applyLoadedThumbnail(view, cached);
            return;
        }

        if (tvBadge != null) tvBadge.setVisibility(View.GONE);
        bgManager.loadBackgroundAsync(fileName, 720, 360, loaded -> {
            if (!fileName.equals(state.boundFileName)) {
                return;
            }
            if (loaded == null) {
                showEmptyState(view);
            } else {
                applyLoadedThumbnail(view, loaded);
            }
        });
    }

    private static void applyLoadedThumbnail(@NonNull View root,
                                             @NonNull ReaderBackgroundManager.LoadedBackground loaded) {
        ImageView ivThumb = root.findViewWithTag("iv_bg_thumb");
        View emptyBox = root.findViewWithTag("layout_bg_empty");
        TextView tvBadge = root.findViewWithTag("tv_bg_badge");
        if (emptyBox != null) emptyBox.setVisibility(View.GONE);
        if (ivThumb != null) {
            ivThumb.setVisibility(View.VISIBLE);
            ivThumb.setImageBitmap(loaded.bitmap);
        }
        if (tvBadge != null) {
            tvBadge.setText(loaded.sourceWidth + " × " + loaded.sourceHeight);
            tvBadge.setVisibility(View.VISIBLE);
        }
    }

    private static void showEmptyState(@NonNull View root) {
        ImageView ivThumb = root.findViewWithTag("iv_bg_thumb");
        View emptyBox = root.findViewWithTag("layout_bg_empty");
        TextView tvBadge = root.findViewWithTag("tv_bg_badge");
        View actionsRow = root.findViewWithTag("layout_bg_actions");

        if (ivThumb != null) {
            ivThumb.setImageDrawable(null);
            ivThumb.setVisibility(View.GONE);
        }
        if (emptyBox != null) emptyBox.setVisibility(View.VISIBLE);
        if (tvBadge != null) tvBadge.setVisibility(View.GONE);
        if (actionsRow != null) actionsRow.setVisibility(View.GONE);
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
    public void applyTheme(@Nullable View view, @Nullable ThemePalette palette) {
        if (view == null || palette == null) return;

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) tvTitle.setTextColor(palette.primaryText);

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) tvSub.setTextColor(palette.textSecondary);

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) btnReset.setColorFilter(palette.accent);

        MaterialCardView previewCard = view.findViewWithTag("bg_preview_card");
        if (previewCard != null) {
            previewCard.setCardBackgroundColor(palette.surfaceBg);
            previewCard.setStrokeColor(palette.divider);
            previewCard.setRippleColor(ColorStateList.valueOf(
                    ColorUtils.setAlphaComponent(palette.accent, 32)));
        }

        ImageView ivEmptyIcon = view.findViewWithTag("iv_bg_empty_icon");
        if (ivEmptyIcon != null) ivEmptyIcon.setColorFilter(palette.accent);

        TextView tvEmptyTitle = view.findViewWithTag("tv_bg_empty_title");
        if (tvEmptyTitle != null) tvEmptyTitle.setTextColor(palette.primaryText);

        TextView tvEmptyHint = view.findViewWithTag("tv_bg_empty_hint");
        if (tvEmptyHint != null) tvEmptyHint.setTextColor(palette.textMuted);

        MaterialButton btnImport = view.findViewWithTag("btn_bg_import");
        if (btnImport != null) {
            btnImport.setTextColor(palette.accent);
            btnImport.setIconTint(ColorStateList.valueOf(palette.accent));
            btnImport.setStrokeColor(ColorStateList.valueOf(palette.divider));
            btnImport.setBackgroundTintList(ColorStateList.valueOf(palette.surfaceBg));
        }

        MaterialButton btnClear = view.findViewWithTag("btn_bg_clear");
        if (btnClear != null) {
            btnClear.setTextColor(palette.errorInfo);
            btnClear.setIconTint(ColorStateList.valueOf(palette.errorInfo));
            btnClear.setStrokeColor(ColorStateList.valueOf(palette.divider));
            btnClear.setBackgroundTintList(ColorStateList.valueOf(palette.surfaceBg));
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        View previewCard = view.findViewWithTag("bg_preview_card");
        if (previewCard != null) previewCard.setEnabled(isAvailable);
        View btnImport = view.findViewWithTag("btn_bg_import");
        if (btnImport != null) btnImport.setEnabled(isAvailable);
        View btnClear = view.findViewWithTag("btn_bg_clear");
        if (btnClear != null) btnClear.setEnabled(isAvailable);
        View reset = view.findViewWithTag("reset");
        if (reset != null) reset.setEnabled(isAvailable);
    }

    @Nullable
    private static SelectorState getState(@NonNull View view) {
        Object tag = view.getTag(R.id.tag_bg_selector_state);
        return (tag instanceof SelectorState) ? (SelectorState) tag : null;
    }
}
