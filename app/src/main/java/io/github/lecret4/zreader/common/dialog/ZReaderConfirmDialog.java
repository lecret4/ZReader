package io.github.lecret4.zreader.common.dialog;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

/**
 * 通用主题化二次确认与危险操作弹窗 (ZReaderConfirmDialog)
 * 替代原生 AlertDialog，支持危险破坏性操作主题警示色 (palette.errorInfo) 与 ThemePalette 统一着色。
 */
public final class ZReaderConfirmDialog {

    public interface OnConfirmClickListener {
        void onConfirm(@NonNull Dialog dialog);
    }

    public static class Builder {
        private final Context context;
        private CharSequence title;
        private CharSequence message;
        private boolean isDangerous = false;

        private CharSequence positiveText;
        private OnConfirmClickListener positiveListener;

        private CharSequence negativeText;
        private View.OnClickListener negativeListener;
        private boolean showNegativeButton = true;

        private DialogInterface.OnCancelListener cancelListener;
        private DialogInterface.OnDismissListener dismissListener;
        private ThemePalette customPalette;
        private ThemeScope themeScope;

        public Builder(@NonNull Context context) {
            this.context = context;
        }

        public Builder setTitle(@NonNull CharSequence title) {
            this.title = title;
            return this;
        }

        public Builder setTitle(@StringRes int titleResId) {
            this.title = context.getString(titleResId);
            return this;
        }

        public Builder setMessage(@NonNull CharSequence message) {
            this.message = message;
            return this;
        }

        public Builder setMessage(@StringRes int messageResId) {
            this.message = context.getString(messageResId);
            return this;
        }

        public Builder setDangerous(boolean dangerous) {
            this.isDangerous = dangerous;
            return this;
        }

        public Builder setPositiveButton(@NonNull CharSequence text, @NonNull OnConfirmClickListener listener) {
            this.positiveText = text;
            this.positiveListener = listener;
            return this;
        }

        public Builder setPositiveButton(@StringRes int textResId, @NonNull OnConfirmClickListener listener) {
            this.positiveText = context.getString(textResId);
            this.positiveListener = listener;
            return this;
        }

        public Builder setNegativeButton(@Nullable CharSequence text, @Nullable View.OnClickListener listener) {
            this.negativeText = text;
            this.negativeListener = listener;
            return this;
        }

        public Builder setNegativeButton(@StringRes int textResId, @Nullable View.OnClickListener listener) {
            this.negativeText = context.getString(textResId);
            this.negativeListener = listener;
            return this;
        }

        public Builder setShowNegativeButton(boolean showNegativeButton) {
            this.showNegativeButton = showNegativeButton;
            return this;
        }

        public Builder setOnCancelListener(@Nullable DialogInterface.OnCancelListener listener) {
            this.cancelListener = listener;
            return this;
        }

        public Builder setOnDismissListener(@Nullable DialogInterface.OnDismissListener listener) {
            this.dismissListener = listener;
            return this;
        }

        public Builder setThemePalette(@Nullable ThemePalette palette) {
            this.customPalette = palette;
            return this;
        }

        public Builder setThemeScope(@Nullable ThemeScope scope) {
            this.themeScope = scope;
            return this;
        }

        @NonNull
        public AlertDialog create() {
            ThemePalette palette = resolvePalette();
            float density = context.getResources().getDisplayMetrics().density;

            View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_zreader_confirm, null);
            TextView tvTitle = dialogView.findViewById(R.id.tv_confirm_title);
            TextView tvMessage = dialogView.findViewById(R.id.tv_confirm_message);
            MaterialButton btnCancel = dialogView.findViewById(R.id.btn_confirm_cancel);
            MaterialButton btnAction = dialogView.findViewById(R.id.btn_confirm_action);

            // 1. 卡片圆角及边框
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(palette.cardBg);
            cardBg.setCornerRadius(16 * density);
            cardBg.setStroke((int) (1 * density), palette.divider);
            dialogView.setBackground(cardBg);

            // 2. 标题与说明
            if (title != null) {
                tvTitle.setText(title);
            }
            tvTitle.setTextColor(palette.primaryText);

            if (message != null) {
                tvMessage.setText(message);
            }
            tvMessage.setTextColor(palette.textSecondary);

            // 3. 构建对话框
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setView(dialogView)
                    .create();

            if (cancelListener != null) {
                dialog.setOnCancelListener(cancelListener);
            }
            if (dismissListener != null) {
                dialog.setOnDismissListener(dismissListener);
            }

            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                ThemeBinder.applyDialogSystemBars(window, palette.navBarBg);
                io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(context, window);
            }

            // 4. 按键设置
            if (!showNegativeButton) {
                btnCancel.setVisibility(View.GONE);
            } else {
                btnCancel.setVisibility(View.VISIBLE);
                if (negativeText != null) {
                    btnCancel.setText(negativeText);
                }
                btnCancel.setTextColor(palette.textSecondary);
                btnCancel.setOnClickListener(v -> {
                    if (negativeListener != null) {
                        negativeListener.onClick(v);
                    }
                    dialog.dismiss();
                });
            }

            if (positiveText != null) {
                btnAction.setText(positiveText);
            }
            // 关键：危险操作使用主题的 errorInfo 错误/警示色；普通确认使用 accent 强调色
            int actionColor = isDangerous ? palette.errorInfo : palette.accent;
            btnAction.setTextColor(actionColor);
            btnAction.setOnClickListener(v -> {
                dialog.dismiss();
                if (positiveListener != null) {
                    positiveListener.onConfirm(dialog);
                }
            });

            return dialog;
        }

        @NonNull
        private ThemePalette resolvePalette() {
            if (customPalette != null) {
                return customPalette;
            }
            ThemeManager tm = ThemeManager.getInstance(context);
            if (themeScope != null) {
                return tm.resolvePalette(themeScope);
            }
            return tm.resolveAppPalette();
        }

        @NonNull
        public AlertDialog show() {
            AlertDialog dialog = create();
            dialog.show();
            return dialog;
        }
    }
}
