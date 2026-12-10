package io.github.lecret4.zreader.common.dialog;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 通用主题化单行/多行文本输入卡片弹窗 (ZReaderInputDialog)
 * 基于 AI Profile 输入弹窗提取与收紧内边距，完全由 ThemePalette 驱动。
 */
public final class ZReaderInputDialog {

    public interface OnInputConfirmListener {
        void onConfirm(@NonNull Dialog dialog, @NonNull String inputText);
    }

    @Nullable
    public static TextInputEditText getInputEditText(@NonNull Dialog dialog) {
        return dialog.findViewById(R.id.et_input);
    }

    public static class Builder {
        private final Context context;
        private CharSequence title;
        private CharSequence description;
        private CharSequence hint;
        private CharSequence initialText;
        private int inputType = android.text.InputType.TYPE_CLASS_TEXT;
        private boolean singleLine = true;
        private int maxLength = -1;
        private boolean selectAllOnFocus = true;
        private boolean autoEnablePositiveOnlyWhenNonEmpty = true;

        private CharSequence positiveText;
        private OnInputConfirmListener positiveListener;

        private CharSequence negativeText;
        private View.OnClickListener negativeListener;

        private CharSequence neutralText;
        private boolean neutralDangerous = false;
        private View.OnClickListener neutralListener;

        private ThemePalette customPalette;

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

        public Builder setDescription(@Nullable CharSequence description) {
            this.description = description;
            return this;
        }

        public Builder setDescription(@StringRes int descResId) {
            this.description = context.getString(descResId);
            return this;
        }

        public Builder setHint(@Nullable CharSequence hint) {
            this.hint = hint;
            return this;
        }

        public Builder setHint(@StringRes int hintResId) {
            this.hint = context.getString(hintResId);
            return this;
        }

        public Builder setInitialText(@Nullable CharSequence initialText) {
            this.initialText = initialText;
            return this;
        }

        public Builder setInputType(int inputType) {
            this.inputType = inputType;
            return this;
        }

        public Builder setSingleLine(boolean singleLine) {
            this.singleLine = singleLine;
            return this;
        }

        public Builder setMaxLength(int maxLength) {
            this.maxLength = maxLength;
            return this;
        }

        public Builder setSelectAllOnFocus(boolean selectAllOnFocus) {
            this.selectAllOnFocus = selectAllOnFocus;
            return this;
        }

        public Builder setAutoEnablePositiveOnlyWhenNonEmpty(boolean autoEnable) {
            this.autoEnablePositiveOnlyWhenNonEmpty = autoEnable;
            return this;
        }

        public Builder setPositiveButton(@NonNull CharSequence text, @NonNull OnInputConfirmListener listener) {
            this.positiveText = text;
            this.positiveListener = listener;
            return this;
        }

        public Builder setPositiveButton(@StringRes int textResId, @NonNull OnInputConfirmListener listener) {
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

        public Builder setNeutralButton(@NonNull CharSequence text, boolean isDangerous, @NonNull View.OnClickListener listener) {
            this.neutralText = text;
            this.neutralDangerous = isDangerous;
            this.neutralListener = listener;
            return this;
        }

        public Builder setNeutralButton(@StringRes int textResId, boolean isDangerous, @NonNull View.OnClickListener listener) {
            this.neutralText = context.getString(textResId);
            this.neutralDangerous = isDangerous;
            this.neutralListener = listener;
            return this;
        }

        public Builder setThemePalette(@Nullable ThemePalette palette) {
            this.customPalette = palette;
            return this;
        }

        @NonNull
        public AlertDialog create() {
            ThemePalette palette = customPalette != null ? customPalette : ThemeManager.getInstance(context).resolveAppPalette();
            float density = context.getResources().getDisplayMetrics().density;

            View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_zreader_input, null);
            TextView tvTitle = dialogView.findViewById(R.id.tv_input_title);
            TextView tvDesc = dialogView.findViewById(R.id.tv_input_desc);
            TextInputLayout til = dialogView.findViewById(R.id.til_input);
            TextInputEditText et = dialogView.findViewById(R.id.et_input);
            MaterialButton btnCancel = dialogView.findViewById(R.id.btn_input_cancel);
            MaterialButton btnNeutral = dialogView.findViewById(R.id.btn_input_neutral);
            MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_input_confirm);

            // 1. 卡片圆角背景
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

            if (description != null && description.length() > 0) {
                tvDesc.setText(description);
                tvDesc.setTextColor(palette.textSecondary);
                tvDesc.setVisibility(View.VISIBLE);
            } else {
                tvDesc.setVisibility(View.GONE);
            }

            // 3. 输入框外框与样式
            ColorStateList boxStrokeColors = new ColorStateList(
                    new int[][]{
                            new int[]{android.R.attr.state_focused},
                            new int[]{}
                    },
                    new int[]{
                            palette.accent,
                            palette.divider
                    }
            );
            til.setBoxStrokeColorStateList(boxStrokeColors);
            til.setHintTextColor(ColorStateList.valueOf(palette.accent));
            til.setDefaultHintTextColor(ColorStateList.valueOf(palette.textMuted));
            if (hint != null) {
                til.setHint(hint);
            }

            et.setInputType(inputType);
            et.setSingleLine(singleLine);
            et.setTextColor(palette.primaryText);
            et.setHintTextColor(palette.textMuted);
            if (maxLength > 0) {
                et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
            }
            if (initialText != null) {
                et.setText(initialText);
                et.setSelection(initialText.length());
            }
            if (selectAllOnFocus) {
                et.setSelectAllOnFocus(true);
            }

            // 4. 对话框实例
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setView(dialogView)
                    .create();

            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(context, window);
            }

            // 5. 按键状态与颜色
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

            if (neutralText != null) {
                btnNeutral.setVisibility(View.VISIBLE);
                btnNeutral.setText(neutralText);
                btnNeutral.setTextColor(neutralDangerous ? palette.errorInfo : palette.textSecondary);
                btnNeutral.setOnClickListener(v -> {
                    if (neutralListener != null) {
                        neutralListener.onClick(v);
                    }
                    dialog.dismiss();
                });
            } else {
                btnNeutral.setVisibility(View.GONE);
            }

            ColorStateList actionTextColor = new ColorStateList(
                    new int[][]{
                            new int[]{android.R.attr.state_enabled},
                            new int[]{}
                    },
                    new int[]{
                            palette.accent,
                            palette.textMuted
                    }
            );
            if (positiveText != null) {
                btnConfirm.setText(positiveText);
            }
            btnConfirm.setTextColor(actionTextColor);

            boolean hasInitial = initialText != null && initialText.toString().trim().length() > 0;
            if (autoEnablePositiveOnlyWhenNonEmpty) {
                btnConfirm.setEnabled(hasInitial);
                et.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}
                    @Override
                    public void afterTextChanged(Editable s) {
                        String str = s != null ? s.toString().trim() : "";
                        btnConfirm.setEnabled(!str.isEmpty());
                    }
                });
            }

            btnConfirm.setOnClickListener(v -> {
                String input = et.getText() != null ? et.getText().toString().trim() : "";
                if (positiveListener != null) {
                    positiveListener.onConfirm(dialog, input);
                }
            });

            return dialog;
        }

        @NonNull
        public AlertDialog show() {
            AlertDialog dialog = create();
            dialog.show();
            return dialog;
        }
    }
}
