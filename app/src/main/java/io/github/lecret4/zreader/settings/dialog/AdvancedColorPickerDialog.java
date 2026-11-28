package io.github.lecret4.zreader.settings.dialog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.view.colorpicker.ColorHueBarView;
import io.github.lecret4.zreader.settings.view.colorpicker.ColorSatValView;

import java.util.Locale;

/**
 * 高级专业配色选择器对话框
 * 集成：
 * 1. 2D 饱和度与明度双向坐标渐变选板 (ColorSatValView)
 * 2. 1D 色相全谱渐变色带 (ColorHueBarView)
 * 3. 实时排版与对比度预览卡片
 * 4. Hex 码直接编辑、剪贴板一键复制与快速粘贴
 */
public class AdvancedColorPickerDialog {

    public interface OnColorSelectedListener {
        void onColorSelected(int color);
    }

    public static final int TYPE_BACKGROUND = 1;
    public static final int TYPE_BAR = 2;
    public static final int TYPE_TEXT = 3;
    public static final int TYPE_TEXT_SECONDARY = 4;
    public static final int TYPE_DIVIDER = 5;
    public static final int TYPE_ACCENT = 6;
    public static final int TYPE_SURFACE = 7;
    public static final int TYPE_NAV_BAR = 8;

    private final Context context;
    private final String title;
    private final int initialColor;
    private final int colorType;
    private final int companionBgColor;
    private final int companionTextColor;
    private final OnColorSelectedListener listener;

    private int currentColor;
    private float currentHue = 0f;
    private float currentSat = 1f;
    private float currentVal = 1f;
    private boolean isInternalTextChange = false;

    private AdvancedColorPickerDialog(Builder builder) {
        this.context = builder.context;
        this.title = builder.title;
        this.initialColor = builder.initialColor;
        this.colorType = builder.colorType;
        this.companionBgColor = builder.companionBgColor;
        this.companionTextColor = builder.companionTextColor;
        this.listener = builder.listener;
        this.currentColor = initialColor;
    }

    public void show() {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_advanced_color_picker, null);

        TextView tvTitle = view.findViewById(R.id.tv_dialog_title);
        MaterialCardView cardPreview = view.findViewById(R.id.card_color_preview);
        TextView tvPreviewSample = view.findViewById(R.id.tv_dialog_preview_sample);

        ColorSatValView viewSatVal = view.findViewById(R.id.view_sat_val);
        ColorHueBarView viewHueBar = view.findViewById(R.id.view_hue_bar);

        TextInputEditText etHex = view.findViewById(R.id.et_hex);
        MaterialButton btnCopy = view.findViewById(R.id.btn_copy_hex);
        MaterialButton btnPaste = view.findViewById(R.id.btn_paste_hex);

        MaterialButton btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

        if (title != null && !title.isEmpty()) {
            tvTitle.setText(title);
        }

        float[] hsv = new float[3];
        Color.colorToHSV(initialColor, hsv);
        currentHue = hsv[0];
        currentSat = hsv[1];
        currentVal = hsv[2];

        viewHueBar.setHue(currentHue);
        viewSatVal.setHue(currentHue);
        viewSatVal.setSatVal(currentSat, currentVal);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setView(view)
                .setCancelable(true)
                .create();

        Runnable updatePreviewCard = () -> {
            String hexStr = String.format(Locale.US, "#%06X", (0xFFFFFF & currentColor));

            int effectiveCardBg;
            int effectiveCardText;

            if (colorType == TYPE_BACKGROUND) {
                effectiveCardBg = currentColor;
                effectiveCardText = companionTextColor;
                tvPreviewSample.setText(R.string.color_picker_preview_bg);
            } else if (colorType == TYPE_TEXT) {
                effectiveCardBg = companionBgColor;
                effectiveCardText = currentColor;
                tvPreviewSample.setText(R.string.color_picker_preview_text);
            } else if (colorType == TYPE_TEXT_SECONDARY) {
                effectiveCardBg = companionBgColor;
                effectiveCardText = currentColor;
                tvPreviewSample.setText(R.string.color_picker_preview_text_sub);
            } else if (colorType == TYPE_ACCENT) {
                effectiveCardBg = currentColor;
                double lum = ColorUtils.calculateLuminance(currentColor);
                effectiveCardText = lum > 0.5 ? 0xFF1E293B : 0xFFFFFFFF;
                tvPreviewSample.setText(R.string.color_picker_preview_accent);
            } else if (colorType == TYPE_DIVIDER) {
                effectiveCardBg = currentColor;
                double lum = ColorUtils.calculateLuminance(currentColor);
                effectiveCardText = lum > 0.5 ? 0xFF1E293B : 0xFFFFFFFF;
                tvPreviewSample.setText(R.string.color_picker_preview_divider);
            } else if (colorType == TYPE_SURFACE) {
                effectiveCardBg = currentColor;
                effectiveCardText = companionTextColor;
                tvPreviewSample.setText(R.string.color_picker_preview_surface);
            } else {
                effectiveCardBg = currentColor;
                double lum = ColorUtils.calculateLuminance(currentColor);
                effectiveCardText = lum > 0.5 ? 0xFF1E293B : 0xFFFFFFFF;
                tvPreviewSample.setText(R.string.color_picker_preview_bar);
            }

            cardPreview.setCardBackgroundColor(effectiveCardBg);
            tvPreviewSample.setTextColor(effectiveCardText);

            if (!isInternalTextChange) {
                isInternalTextChange = true;
                etHex.setText(hexStr);
                etHex.setSelection(hexStr.length());
                isInternalTextChange = false;
            }
        };

        updatePreviewCard.run();

        viewHueBar.setOnHueChangeListener(hue -> {
            currentHue = hue;
            viewSatVal.setHue(hue);
            currentColor = Color.HSVToColor(new float[]{currentHue, currentSat, currentVal});
            updatePreviewCard.run();
        });

        viewSatVal.setOnSatValChangeListener((sat, val) -> {
            currentSat = sat;
            currentVal = val;
            currentColor = Color.HSVToColor(new float[]{currentHue, currentSat, currentVal});
            updatePreviewCard.run();
        });

        etHex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (isInternalTextChange || s == null) return;
                String input = s.toString().trim();
                if (!input.startsWith("#")) {
                    input = "#" + input;
                }
                if (input.length() == 7) {
                    try {
                        int parsed = Color.parseColor(input);
                        currentColor = parsed;
                        float[] newHsv = new float[3];
                        Color.colorToHSV(parsed, newHsv);
                        currentHue = newHsv[0];
                        currentSat = newHsv[1];
                        currentVal = newHsv[2];

                        viewHueBar.setHue(currentHue);
                        viewSatVal.setHue(currentHue);
                        viewSatVal.setSatVal(currentSat, currentVal);

                        isInternalTextChange = true;
                        updatePreviewCard.run();
                        isInternalTextChange = false;
                    } catch (Exception ignored) {}
                }
            }
        });

        btnCopy.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                String hex = String.format(Locale.US, "#%06X", (0xFFFFFF & currentColor));
                ClipData clip = ClipData.newPlainText("color_hex", hex);
                clipboard.setPrimaryClip(clip);
                Toast.makeText(context, context.getString(R.string.color_picker_copied_toast, hex), Toast.LENGTH_SHORT).show();
            }
        });

        btnPaste.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip().getItemCount() > 0) {
                CharSequence text = clipboard.getPrimaryClip().getItemAt(0).getText();
                if (text != null) {
                    String clean = text.toString().trim();
                    if (!clean.startsWith("#")) clean = "#" + clean;
                    try {
                        int parsed = Color.parseColor(clean);
                        currentColor = parsed;
                        float[] newHsv = new float[3];
                        Color.colorToHSV(parsed, newHsv);
                        currentHue = newHsv[0];
                        currentSat = newHsv[1];
                        currentVal = newHsv[2];

                        viewHueBar.setHue(currentHue);
                        viewSatVal.setHue(currentHue);
                        viewSatVal.setSatVal(currentSat, currentVal);

                        isInternalTextChange = true;
                        etHex.setText(clean.toUpperCase(Locale.US));
                        isInternalTextChange = false;

                        updatePreviewCard.run();
                        Toast.makeText(context, context.getString(R.string.color_picker_pasted_toast, clean.toUpperCase(Locale.US)), Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(context, R.string.color_picker_invalid_hex_toast, Toast.LENGTH_SHORT).show();
                    }
                }
            } else {
                Toast.makeText(context, R.string.color_picker_clipboard_empty_toast, Toast.LENGTH_SHORT).show();
            }
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            if (listener != null) {
                listener.onColorSelected(currentColor);
            }
            dialog.dismiss();
        });

        dialog.show();
    }

    public static class Builder {
        private final Context context;
        private String title;
        private int initialColor = 0xFFFFFFFF;
        private int colorType = TYPE_BACKGROUND;
        private int companionBgColor = 0xFFFAF7F2;
        private int companionTextColor = 0xFF2C2B29;
        private OnColorSelectedListener listener;

        public Builder(@NonNull Context context) {
            this.context = context;
        }

        public Builder setTitle(String title) {
            this.title = title;
            return this;
        }

        public Builder setInitialColor(int initialColor) {
            this.initialColor = initialColor;
            return this;
        }

        public Builder setColorType(int colorType) {
            this.colorType = colorType;
            return this;
        }

        public Builder setCompanionColors(int companionBgColor, int companionTextColor) {
            this.companionBgColor = companionBgColor;
            this.companionTextColor = companionTextColor;
            return this;
        }

        public Builder setOnColorSelectedListener(OnColorSelectedListener listener) {
            this.listener = listener;
            return this;
        }

        public AdvancedColorPickerDialog build() {
            return new AdvancedColorPickerDialog(this);
        }

        public void show() {
            build().show();
        }
    }
}
