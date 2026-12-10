package io.github.lecret4.zreader.reader.dialog;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.settings.SettingsActivity;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.translation.service.TranslationCallback;

/**
 * 选中文本 AI 划词翻译底部弹窗交互类 (SelectionTranslationDialog)
 */
public class SelectionTranslationDialog {

    public static void show(
            @NonNull Activity activity,
            @NonNull String selectedSnippet,
            @Nullable SettingContext settingCtx
    ) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final SettingContext effectiveCtx = settingCtx != null ? settingCtx : SettingContext.global();
        final String bookIdentifier = effectiveCtx.getBookUri();

        ThemePalette palette = ThemeManager.getInstance(activity).resolveAppPalette();
        BottomSheetDialog dialog = new BottomSheetDialog(activity) {
            @Override
            protected void onStart() {
                super.onStart();
                ThemeBinder.applyDialogSystemBars(getWindow(), palette.cardBg);
            }

            @Override
            public void onAttachedToWindow() {
                super.onAttachedToWindow();
                ThemeBinder.applyDialogSystemBars(getWindow(), palette.cardBg);
            }
        };
        View dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_selection_translation, null, false);
        dialog.setContentView(dialogView);

        View bottomSheetInternal = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (bottomSheetInternal != null) {
            bottomSheetInternal.setBackgroundResource(android.R.color.transparent);
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheetInternal);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }

        float density = activity.getResources().getDisplayMetrics().density;

        // 1. 抽屉背景与顶部手柄条
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(palette.cardBg);
        float r18 = 18 * density;
        sheetBg.setCornerRadii(new float[]{r18, r18, r18, r18, 0, 0, 0, 0});
        dialogView.setBackground(sheetBg);

        View handleBar = dialogView.findViewById(R.id.trans_handle_bar);
        if (handleBar != null) {
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setColor(palette.divider);
            handleBg.setCornerRadius(2 * density);
            handleBar.setBackground(handleBg);
        }

        TextView tvModelBadge = dialogView.findViewById(R.id.tv_trans_model_badge);
        ImageButton btnCopy = dialogView.findViewById(R.id.btn_trans_copy);
        ImageButton btnClose = dialogView.findViewById(R.id.btn_trans_close);

        // 2. 标题行与控制按钮
        ImageView ivTransIcon = dialogView.findViewById(R.id.iv_trans_icon);
        if (ivTransIcon != null) ivTransIcon.setImageTintList(ColorStateList.valueOf(palette.accent));

        TextView tvTitle = dialogView.findViewById(R.id.tv_trans_dialog_title);
        if (tvTitle != null) tvTitle.setTextColor(palette.primaryText);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(palette.surfaceBg);
        badgeBg.setCornerRadius(4 * density);
        tvModelBadge.setBackground(badgeBg);
        tvModelBadge.setTextColor(palette.textSecondary);

        btnCopy.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        btnClose.setImageTintList(ColorStateList.valueOf(palette.textSecondary));

        TextView tvSourceText = dialogView.findViewById(R.id.tv_trans_source_text);
        TextView tvLatency = dialogView.findViewById(R.id.tv_trans_latency);

        // 3. 原文卡片
        com.google.android.material.card.MaterialCardView cardSource = dialogView.findViewById(R.id.card_trans_source);
        if (cardSource != null) {
            cardSource.setCardBackgroundColor(palette.surfaceBg);
            cardSource.setStrokeColor(palette.divider);
        }
        TextView tvSourceLabel = dialogView.findViewById(R.id.tv_trans_source_label);
        if (tvSourceLabel != null) tvSourceLabel.setTextColor(palette.textSecondary);
        tvSourceText.setTextColor(palette.primaryText);

        // 4. 译文卡片
        com.google.android.material.card.MaterialCardView cardResult = dialogView.findViewById(R.id.card_trans_result);
        if (cardResult != null) {
            cardResult.setCardBackgroundColor(palette.cardBg);
            cardResult.setStrokeColor(palette.divider);
        }
        TextView tvResultLabel = dialogView.findViewById(R.id.tv_trans_result_label);
        if (tvResultLabel != null) tvResultLabel.setTextColor(palette.accent);
        tvLatency.setTextColor(palette.textSecondary);

        View layoutLoading = dialogView.findViewById(R.id.layout_trans_loading);
        ProgressBar pbLoading = dialogView.findViewById(R.id.pb_trans_loading);
        if (pbLoading != null) pbLoading.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
        TextView tvLoadingHint = dialogView.findViewById(R.id.tv_trans_loading_hint);
        if (tvLoadingHint != null) tvLoadingHint.setTextColor(palette.accent);

        View layoutSuccess = dialogView.findViewById(R.id.layout_trans_success);
        TextView tvResultText = dialogView.findViewById(R.id.tv_trans_result_text);
        tvResultText.setTextColor(palette.primaryText);

        View layoutError = dialogView.findViewById(R.id.layout_trans_error);
        ImageView ivErrorIcon = dialogView.findViewById(R.id.iv_trans_error_icon);
        if (ivErrorIcon != null) ivErrorIcon.setImageTintList(ColorStateList.valueOf(palette.errorInfo));
        TextView tvErrorText = dialogView.findViewById(R.id.tv_trans_error_text);
        tvErrorText.setTextColor(palette.errorInfo);
        MaterialButton btnRetry = dialogView.findViewById(R.id.btn_trans_retry);
        btnRetry.setStrokeColor(ColorStateList.valueOf(palette.divider));
        btnRetry.setTextColor(palette.accent);
        btnRetry.setIconTint(ColorStateList.valueOf(palette.accent));
        MaterialButton btnErrorSettings = dialogView.findViewById(R.id.btn_trans_error_settings);
        btnErrorSettings.setTextColor(palette.accent);
        btnErrorSettings.setIconTint(ColorStateList.valueOf(palette.accent));

        View layoutUnconfigured = dialogView.findViewById(R.id.layout_trans_unconfigured);
        TextView tvUnconfiguredTitle = dialogView.findViewById(R.id.tv_trans_unconfigured_title);
        if (tvUnconfiguredTitle != null) tvUnconfiguredTitle.setTextColor(palette.primaryText);
        TextView tvUnconfiguredDesc = dialogView.findViewById(R.id.tv_trans_unconfigured_desc);
        if (tvUnconfiguredDesc != null) tvUnconfiguredDesc.setTextColor(palette.textSecondary);
        MaterialButton btnGoSettings = dialogView.findViewById(R.id.btn_trans_go_settings);
        btnGoSettings.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
        btnGoSettings.setTextColor(Color.WHITE);

        tvSourceText.setText(selectedSnippet);
        btnClose.setOnClickListener(v -> dialog.dismiss());

        View.OnClickListener openSettingsListener = v -> {
            dialog.dismiss();
            Intent intent = new Intent(activity, SettingsActivity.class);
            intent.putExtra(SettingsActivity.EXTRA_TARGET_PAGE, "TRANSLATION");
            if (bookIdentifier != null) {
                intent.putExtra(SettingsActivity.EXTRA_FILE_URI, bookIdentifier);
            }
            String shelfId = effectiveCtx.getShelfId();
            if (shelfId != null) {
                intent.putExtra(SettingsActivity.EXTRA_SHELF_ID, shelfId);
            }
            activity.startActivity(intent);
        };
        btnGoSettings.setOnClickListener(openSettingsListener);
        btnErrorSettings.setOnClickListener(openSettingsListener);

        btnCopy.setEnabled(false);
        btnCopy.setAlpha(0.4f);
        btnCopy.setOnClickListener(v -> {
            CharSequence translated = tvResultText.getText();
            if (translated != null && translated.length() > 0) {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    ClipData clip = ClipData.newPlainText("AI Translation", translated);
                    cm.setPrimaryClip(clip);
                    Toast.makeText(activity, R.string.trans_dialog_copied, Toast.LENGTH_SHORT).show();
                }
            }
        });

        Runnable executeTranslation = new Runnable() {
            @Override
            public void run() {
                SettingManager settings = AppServices.getSettingManager();

                if (settings == null || !TranslationUtils.isConfigured(settings, effectiveCtx)) {
                    tvModelBadge.setText(R.string.trans_dialog_badge_unconfigured);
                    tvLatency.setVisibility(View.GONE);
                    layoutLoading.setVisibility(View.GONE);
                    layoutSuccess.setVisibility(View.GONE);
                    layoutError.setVisibility(View.GONE);
                    layoutUnconfigured.setVisibility(View.VISIBLE);
                    btnCopy.setEnabled(false);
                    btnCopy.setAlpha(0.4f);
                    return;
                }

                int snippetLength = (selectedSnippet != null) ? selectedSnippet.trim().length() : 0;
                int maxLimit = settings.get(SettingKey.TRANS_SELECT_LIMIT, Integer.class, effectiveCtx, 500);
                if (snippetLength > maxLimit) {
                    tvModelBadge.setText(R.string.trans_dialog_badge_over_limit);
                    tvLatency.setVisibility(View.GONE);
                    layoutLoading.setVisibility(View.GONE);
                    layoutSuccess.setVisibility(View.GONE);
                    layoutError.setVisibility(View.VISIBLE);
                    layoutUnconfigured.setVisibility(View.GONE);
                    btnCopy.setEnabled(false);
                    btnCopy.setAlpha(0.4f);
                    btnRetry.setVisibility(View.GONE);
                    tvErrorText.setText(activity.getString(R.string.trans_err_limit_exceeded, snippetLength, maxLimit));
                    return;
                }

                String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(settings, effectiveCtx, activity);
                Language targetLangEnum = Language.from(targetLang);
                String cachePrompt = TranslationUtils.resolveEffectivePromptForCache(settings, effectiveCtx, targetLangEnum);
                String requestPrompt = (cachePrompt != null) ? cachePrompt : null;
                String badgeName = TranslationUtils.resolveEngineDisplayName(settings, effectiveCtx);
                if ("Google ML Kit".equals(badgeName)) {
                    badgeName = activity.getString(R.string.trans_dialog_badge_google_offline);
                }

                String workId = bookIdentifier != null ? bookIdentifier : "selection";
                String cached = TranslationRepository.getInstance().getTranslation(selectedSnippet, workId, targetLang, cachePrompt);
                if (cached != null && !cached.trim().isEmpty()) {
                    tvModelBadge.setText(badgeName);
                    tvLatency.setText(R.string.trans_dialog_latency_cached);
                    tvLatency.setVisibility(View.VISIBLE);
                    tvResultText.setText(cached);
                    layoutLoading.setVisibility(View.GONE);
                    layoutSuccess.setVisibility(View.VISIBLE);
                    layoutError.setVisibility(View.GONE);
                    layoutUnconfigured.setVisibility(View.GONE);
                    btnCopy.setEnabled(true);
                    btnCopy.setAlpha(1.0f);
                    btnRetry.setVisibility(View.VISIBLE);
                    return;
                }

                btnRetry.setVisibility(View.VISIBLE);
                tvModelBadge.setText(badgeName);
                tvLatency.setVisibility(View.GONE);
                layoutLoading.setVisibility(View.VISIBLE);
                layoutSuccess.setVisibility(View.GONE);
                layoutError.setVisibility(View.GONE);
                layoutUnconfigured.setVisibility(View.GONE);
                btnCopy.setEnabled(false);
                btnCopy.setAlpha(0.4f);

                final long startTime = System.currentTimeMillis();
                AppServices.getTranslationService().translate(effectiveCtx, selectedSnippet, null, requestPrompt, new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String translatedResult) {
                        if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                            return;
                        }
                        long elapsed = System.currentTimeMillis() - startTime;
                        tvLatency.setText(elapsed + " ms");
                        tvLatency.setVisibility(View.VISIBLE);

                        tvResultText.setText(translatedResult);
                        layoutLoading.setVisibility(View.GONE);
                        layoutSuccess.setVisibility(View.VISIBLE);
                        layoutError.setVisibility(View.GONE);
                        layoutUnconfigured.setVisibility(View.GONE);

                        btnCopy.setEnabled(true);
                        btnCopy.setAlpha(1.0f);

                        if (translatedResult != null && !translatedResult.trim().isEmpty()) {
                            TranslationRepository.getInstance().putTranslation(selectedSnippet, workId, targetLang, cachePrompt, translatedResult);
                        }
                    }

                    @Override
                    public void onError(String errorMessage, Throwable error) {
                        if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                            return;
                        }
                        tvLatency.setVisibility(View.GONE);
                        tvErrorText.setText(errorMessage);
                        layoutLoading.setVisibility(View.GONE);
                        layoutSuccess.setVisibility(View.GONE);
                        layoutError.setVisibility(View.VISIBLE);
                        layoutUnconfigured.setVisibility(View.GONE);

                        btnCopy.setEnabled(false);
                        btnCopy.setAlpha(0.4f);
                    }
                });
            }
        };

        btnRetry.setOnClickListener(v -> executeTranslation.run());
        executeTranslation.run();
        ThemeBinder.applyDialogSystemBars(dialog.getWindow(), palette.cardBg);
        dialog.show();
    }
}
