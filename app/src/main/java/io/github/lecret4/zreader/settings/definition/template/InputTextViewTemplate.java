package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.util.TypedValue;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemePalette;

/**
 * 文本/对话框行式设置项模板 (对应 ViewType.INPUT_TEXT)
 * <p>
 * 完美还原 v4.4 前端视觉与交互：
 * 采用统一的水平卡片列表行（高度紧凑、左右布局），根据 {@link InputMode} 支持：
 * 1. 目标语言选择（点击弹出语言单选对话框，右侧显示高亮语言标签与角标）
 * 2. 章节正则匹配（点击弹出输入并支持恢复默认规则）
 * 3. 屏幕外预翻译范围（紧凑行内上/下双数值输入框与单位）
 * 4. 通用输入项（右侧显示当前值与角标，点击弹窗编辑）
 */
public class InputTextViewTemplate extends ViewTemplate {

    public enum InputMode {
        PLAIN,
        LANGUAGE,
        REGEX,
        OFFSCREEN
    }

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;
    private final UiText hint;
    @StringRes
    private final int unitRes;
    private final InputMode inputMode;
    private final boolean showUnderline;

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, UiText hint, @StringRes int unitRes, InputMode inputMode, boolean showUnderline) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.hint = hint != null ? hint : UiText.empty();
        this.unitRes = unitRes;
        this.inputMode = inputMode != null ? inputMode : InputMode.PLAIN;
        this.showUnderline = showUnderline;
    }

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, InputMode inputMode, boolean showUnderline) {
        this(titleRes, subtitleRes, UiText.raw(hint), unitRes, inputMode, showUnderline);
    }

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, @StringRes int unitRes, InputMode inputMode) {
        this(titleRes, subtitleRes, UiText.raw(hint), unitRes, inputMode, true);
    }

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint, InputMode inputMode) {
        this(titleRes, subtitleRes, UiText.raw(hint), 0, inputMode, true);
    }

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes, String hint) {
        this(titleRes, subtitleRes, UiText.raw(hint), 0, InputMode.PLAIN, true);
    }

    public InputTextViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes) {
        this(titleRes, subtitleRes, UiText.empty(), 0, InputMode.PLAIN, true);
    }

    public InputTextViewTemplate(@StringRes int titleRes) {
        this(titleRes, 0, UiText.empty(), 0, InputMode.PLAIN, true);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.INPUT_TEXT;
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
    public int getUnitRes() {
        return unitRes;
    }

    public InputMode getInputMode() {
        return inputMode;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public boolean isShowUnderline() {
        return showUnderline;
    }

    public String getHint(@Nullable Context context) {
        return hint.resolveOrNullContext(context);
    }

    public String getUnit(@Nullable Context context) {
        return context != null && unitRes != 0 ? context.getString(unitRes) : "";
    }

    private boolean isLanguageSelector() {
        return inputMode == InputMode.LANGUAGE;
    }

    private boolean isRegexItem() {
        return inputMode == InputMode.REGEX;
    }

    private boolean isOffscreenItem() {
        return inputMode == InputMode.OFFSCREEN;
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

        // 核心水平交互行
        LinearLayout row = new LinearLayout(context);
        row.setTag("row");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (8 * density), 0, (int) (8 * density));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        // 左侧文本列 (Title + Subtitle)
        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textColParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        textCol.setLayoutParams(textColParams);

        TextView tvTitle = new TextView(context);
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(13f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTag("title");
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(context);
        if (subtitleRes != 0) tvSub.setText(subtitleRes);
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

        row.addView(textCol);

        // 重置图标 (默认 GONE)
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
        row.addView(btnReset);

        // 右侧区域根据语义构建
        if (isOffscreenItem()) {
            // "上 " [1] " 篇/段，下 " [4] " 篇/段"
            LinearLayout offscreenContainer = new LinearLayout(context);
            offscreenContainer.setOrientation(LinearLayout.HORIZONTAL);
            offscreenContainer.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams ocParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            ocParams.setMarginStart((int) (8 * density));
            offscreenContainer.setLayoutParams(ocParams);
            offscreenContainer.setTag("offscreen_container");

            TextView tvUp = new TextView(context);
            tvUp.setText(R.string.settings_offscreen_prefix_up);
            tvUp.setTextSize(13f);
            tvUp.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvUp.setTag("tv_offscreen_up");
            offscreenContainer.addView(tvUp);

            LinearLayout editWrapPrev = new LinearLayout(context);
            editWrapPrev.setOrientation(LinearLayout.VERTICAL);
            editWrapPrev.setGravity(Gravity.CENTER_HORIZONTAL);

            String[] defaultParts = parseOffscreen(hint.resolve(context));

            EditText etPrev = new EditText(context);
            etPrev.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            etPrev.setMinWidth((int) (28 * density));
            etPrev.setBackground(null);
            etPrev.setGravity(Gravity.CENTER);
            etPrev.setInputType(EditorInfo.TYPE_CLASS_NUMBER);
            etPrev.setSingleLine(true);
            etPrev.setHint(defaultParts[0]);
            etPrev.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            etPrev.setTextSize(13f);
            etPrev.setTypeface(null, Typeface.BOLD);
            etPrev.setTextColor(Color.parseColor("#2563EB"));
            etPrev.setPadding((int) (2 * density), (int) (2 * density), (int) (2 * density), (int) (2 * density));
            etPrev.setTag("et_offscreen_prev");
            editWrapPrev.addView(etPrev);

            View underlinePrev = new View(context);
            underlinePrev.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (1.5f * density)));
            underlinePrev.setBackgroundColor(Color.parseColor("#94A3B8"));
            underlinePrev.setTag("underline_prev");
            editWrapPrev.addView(underlinePrev);
            offscreenContainer.addView(editWrapPrev);

            String unitName = (unitRes != 0) ? context.getString(unitRes) : context.getString(R.string.settings_unit_paragraphs);
            TextView tvMid = new TextView(context);
            tvMid.setText(context.getString(R.string.settings_offscreen_mid_format, unitName));
            tvMid.setTextSize(13f);
            tvMid.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvMid.setTag("tv_offscreen_mid");
            offscreenContainer.addView(tvMid);

            LinearLayout editWrapNext = new LinearLayout(context);
            editWrapNext.setOrientation(LinearLayout.VERTICAL);
            editWrapNext.setGravity(Gravity.CENTER_HORIZONTAL);

            EditText etNext = new EditText(context);
            etNext.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            etNext.setMinWidth((int) (28 * density));
            etNext.setBackground(null);
            etNext.setGravity(Gravity.CENTER);
            etNext.setInputType(EditorInfo.TYPE_CLASS_NUMBER);
            etNext.setSingleLine(true);
            etNext.setHint(defaultParts[1]);
            etNext.setImeOptions(EditorInfo.IME_ACTION_DONE);
            etNext.setTextSize(13f);
            etNext.setTypeface(null, Typeface.BOLD);
            etNext.setTextColor(Color.parseColor("#2563EB"));
            etNext.setPadding((int) (2 * density), (int) (2 * density), (int) (2 * density), (int) (2 * density));
            etNext.setTag("et_offscreen_next");
            editWrapNext.addView(etNext);

            View underlineNext = new View(context);
            underlineNext.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (1.5f * density)));
            underlineNext.setBackgroundColor(Color.parseColor("#94A3B8"));
            underlineNext.setTag("underline_next");
            editWrapNext.addView(underlineNext);
            offscreenContainer.addView(editWrapNext);

            TextView tvDown = new TextView(context);
            tvDown.setText(context.getString(R.string.settings_offscreen_suffix_format, unitName));
            tvDown.setTextSize(13f);
            tvDown.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvDown.setTag("tv_offscreen_down");
            offscreenContainer.addView(tvDown);

            row.addView(offscreenContainer);
        } else {
            // 右侧值标签 + 箭头角标
            LinearLayout rightWrap = new LinearLayout(context);
            rightWrap.setOrientation(LinearLayout.HORIZONTAL);
            rightWrap.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rwParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rwParams.setMarginStart((int) (8 * density));
            rightWrap.setLayoutParams(rwParams);
            rightWrap.setTag("right_wrap");

            TextView tvVal = new TextView(context);
            tvVal.setTextSize(13f);
            tvVal.setTypeface(null, Typeface.BOLD);
            tvVal.setTextColor(Color.parseColor("#2563EB"));
            tvVal.setTag("tv_val");
            if (isRegexItem()) {
                tvVal.setMaxWidth((int) (160 * density));
                tvVal.setSingleLine(true);
                tvVal.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                tvVal.setTextSize(12f);
            }
            rightWrap.addView(tvVal);

            ImageView ivArrow = new ImageView(context);
            int arrowSize = (int) (18 * density);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(arrowSize, arrowSize);
            arrowParams.setMarginStart((int) (4 * density));
            ivArrow.setLayoutParams(arrowParams);
            ivArrow.setImageResource(R.drawable.ic_chevron_right);
            ivArrow.setColorFilter(ContextCompat.getColor(context, R.color.text_secondary));
            ivArrow.setTag("iv_arrow");
            rightWrap.addView(ivArrow);

            row.addView(rightWrap);
            row.setClickable(true);
            row.setFocusable(true);
            TypedValue outValue = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
            row.setBackgroundResource(outValue.resourceId);
        }

        root.addView(row);

        // 底部细分割线
        if (showUnderline) {
            View divider = new View(context);
            LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (1 * density));
            divParams.topMargin = (int) (4 * density);
            divParams.bottomMargin = (int) (4 * density);
            divider.setLayoutParams(divParams);
            divider.setBackgroundColor(Color.parseColor("#F1F5F9"));
            divider.setTag("divider");
            root.addView(divider);
        }

        ThemePalette palette = io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(root, palette);

        return root;
    }

    private static void setTextProgrammatically(EditText et, String text) {
        if (et == null) return;
        String current = et.getText() != null ? et.getText().toString() : "";
        if (text.equals(current)) return;
        et.setTag(R.id.tag_programmatic_binding, Boolean.TRUE);
        try {
            et.setText(text);
        } finally {
            et.setTag(R.id.tag_programmatic_binding, null);
        }
    }

    private static boolean isProgrammatic(@androidx.annotation.Nullable EditText et) {
        return et != null && Boolean.TRUE.equals(et.getTag(R.id.tag_programmatic_binding));
    }

    private static void emitOffscreenIfChanged(View rootView, String prev, String next, OnValueChangedListener listener) {
        String combined = prev + "," + next;
        Object prevBound = rootView.getTag(R.id.tag_bound_value);
        if (!combined.equals(prevBound)) {
            rootView.setTag(R.id.tag_bound_value, combined);
            listener.onValueChanged(combined);
        }
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        String valStr = (value != null) ? value.toString() : "";
        view.setTag(R.id.tag_input_value, valStr);

        if (isOffscreenItem()) {
            EditText etPrev = view.findViewWithTag("et_offscreen_prev");
            EditText etNext = view.findViewWithTag("et_offscreen_next");
            String[] parts = parseOffscreen(valStr);
            boolean prevFocused = etPrev != null && etPrev.hasFocus();
            boolean nextFocused = etNext != null && etNext.hasFocus();
            if (!prevFocused && !nextFocused) {
                view.setTag(R.id.tag_bound_value, parts[0] + "," + parts[1]);
            }
            if (etPrev != null && !prevFocused) {
                setTextProgrammatically(etPrev, parts[0]);
            }
            if (etNext != null && !nextFocused) {
                setTextProgrammatically(etNext, parts[1]);
            }
        } else {
            TextView tvVal = view.findViewWithTag("tv_val");
            if (tvVal != null) {
                String resolvedHint = hint.resolve(view.getContext());
                if (isRegexItem()) {
                    if (valStr.isEmpty() || valStr.equals(resolvedHint)) {
                        tvVal.setText(R.string.common_default_rule);
                    } else {
                        tvVal.setText(valStr);
                    }
                } else {
                    tvVal.setText(valStr.isEmpty() ? resolvedHint : valStr);
                }
            }
        }
    }

    private String[] parseOffscreen(String raw) {
        if (TextUtils.isEmpty(raw)) return new String[]{"1", "2"};
        String cleaned = raw.replaceAll("[^0-9,，]", "");
        String[] split = cleaned.split("[,，]");
        if (split.length >= 2) {
            return new String[]{split[0].trim(), split[1].trim()};
        } else if (split.length == 1 && !split[0].isEmpty()) {
            return new String[]{split[0].trim(), "2"};
        }
        return new String[]{"1", "2"};
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view == null || listener == null) return;

        Context context = view.getContext();

        if (isOffscreenItem()) {
            EditText etPrev = view.findViewWithTag("et_offscreen_prev");
            EditText etNext = view.findViewWithTag("et_offscreen_next");
            String[] defaultParts = parseOffscreen(hint.resolve(context));

            TextWatcher watcher = new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void afterTextChanged(Editable s) {
                    if (isProgrammatic(etPrev) || isProgrammatic(etNext)) {
                        return;
                    }
                    String p = etPrev != null ? etPrev.getText().toString().trim() : "";
                    String n = etNext != null ? etNext.getText().toString().trim() : "";
                    if (!p.isEmpty() && !n.isEmpty()) {
                        emitOffscreenIfChanged(view, p, n, listener);
                    }
                }
            };
            if (etPrev != null) etPrev.addTextChangedListener(watcher);
            if (etNext != null) etNext.addTextChangedListener(watcher);

            if (etPrev != null) {
                etPrev.setOnEditorActionListener((v, actionId, event) -> {
                    boolean isNext = actionId == EditorInfo.IME_ACTION_NEXT
                            || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                    if (isNext) {
                        String p = etPrev.getText() != null ? etPrev.getText().toString().trim() : "";
                        if (p.isEmpty()) {
                            p = defaultParts[0];
                            setTextProgrammatically(etPrev, p);
                        }
                        String n = etNext != null && etNext.getText() != null ? etNext.getText().toString().trim() : "";
                        if (n.isEmpty()) {
                            n = defaultParts[1];
                        }
                        emitOffscreenIfChanged(view, p, n, listener);
                        if (etNext != null) {
                            etNext.requestFocus();
                        }
                        return true;
                    }
                    return false;
                });
                etPrev.setOnFocusChangeListener((v, hasFocus) -> {
                    if (!hasFocus) {
                        if (Boolean.TRUE.equals(v.getTag(R.id.tag_suppress_focus_commit))) {
                            return;
                        }
                        String p = etPrev.getText() != null ? etPrev.getText().toString().trim() : "";
                        if (p.isEmpty()) {
                            p = defaultParts[0];
                            setTextProgrammatically(etPrev, p);
                        }
                        String n = etNext != null && etNext.getText() != null ? etNext.getText().toString().trim() : "";
                        if (n.isEmpty()) {
                            n = defaultParts[1];
                        }
                        emitOffscreenIfChanged(view, p, n, listener);
                    }
                });
            }

            if (etNext != null) {
                etNext.setOnEditorActionListener((v, actionId, event) -> {
                    boolean isDone = actionId == EditorInfo.IME_ACTION_DONE
                            || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                    if (isDone) {
                        String n = etNext.getText() != null ? etNext.getText().toString().trim() : "";
                        if (n.isEmpty()) {
                            n = defaultParts[1];
                            setTextProgrammatically(etNext, n);
                        }
                        String p = etPrev != null && etPrev.getText() != null ? etPrev.getText().toString().trim() : "";
                        if (p.isEmpty()) {
                            p = defaultParts[0];
                        }
                        emitOffscreenIfChanged(view, p, n, listener);

                        InputMethodManager imm = (InputMethodManager)
                                v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                        }
                        etNext.clearFocus();
                        return true;
                    }
                    return false;
                });
                etNext.setOnFocusChangeListener((v, hasFocus) -> {
                    if (!hasFocus) {
                        if (Boolean.TRUE.equals(v.getTag(R.id.tag_suppress_focus_commit))) {
                            return;
                        }
                        String n = etNext.getText() != null ? etNext.getText().toString().trim() : "";
                        if (n.isEmpty()) {
                            n = defaultParts[1];
                            setTextProgrammatically(etNext, n);
                        }
                        String p = etPrev != null && etPrev.getText() != null ? etPrev.getText().toString().trim() : "";
                        if (p.isEmpty()) {
                            p = defaultParts[0];
                        }
                        emitOffscreenIfChanged(view, p, n, listener);
                    }
                });
            }
        } else {
            // 点击整行触发对应编辑弹窗或活动
            View row = view.findViewWithTag("row");
            View clickTarget = row != null ? row : view;
            clickTarget.setOnClickListener(v -> {
                Object currentValObj = view.getTag(R.id.tag_input_value);
                String currentVal = (currentValObj != null) ? currentValObj.toString() : "";

                if (isLanguageSelector()) {
                    showLanguageDialog(context, currentVal, listener);
                } else if (isRegexItem()) {
                    showRegexDialog(context, currentVal, listener);
                } else {
                    showGeneralInputDialog(context, currentVal, listener);
                }
            });
        }
    }

    private void showLanguageDialog(Context context, String currentVal, OnValueChangedListener listener) {
        final String[] languages = {
                context.getString(R.string.lang_zh_cn),
                context.getString(R.string.lang_zh_tw),
                "English", "日本語", "한국어", "Français", "Español", "Deutsch", "Русский"
        };
        int checkedItem = 0;
        for (int i = 0; i < languages.length; i++) {
            if (languages[i].equalsIgnoreCase(currentVal)) {
                checkedItem = i;
                break;
            }
        }

        new ZReaderSelectionDialog.Builder(context)
                .setTitle(context.getString(R.string.settings_dialog_select_prefix, getTitle(context)))
                .setItems(languages, checkedItem, (dialog, which, label) -> {
                    listener.onValueChanged(label.toString());
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showRegexDialog(Context context, String currentVal, OnValueChangedListener listener) {
        String resolvedHint = hint.resolve(context);
        new ZReaderInputDialog.Builder(context)
                .setTitle(getTitle(context))
                .setInitialText(currentVal)
                .setHint(resolvedHint)
                .setSingleLine(false)
                .setAutoEnablePositiveOnlyWhenNonEmpty(false)
                .setPositiveButton(R.string.common_ok, (d, text) -> {
                    listener.onValueChanged(text.trim());
                })
                .setNeutralButton(R.string.common_restore_default, false, v -> {
                    listener.onValueChanged(resolvedHint);
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showGeneralInputDialog(Context context, String currentVal, OnValueChangedListener listener) {
        new ZReaderInputDialog.Builder(context)
                .setTitle(getTitle(context))
                .setInitialText(currentVal)
                .setHint(hint.resolve(context))
                .setSingleLine(true)
                .setAutoEnablePositiveOnlyWhenNonEmpty(false)
                .setPositiveButton(R.string.common_ok, (d, text) -> {
                    listener.onValueChanged(text.trim());
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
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

        TextView tvVal = view.findViewWithTag("tv_val");
        if (tvVal != null) {
            tvVal.setTextColor(palette.accent);
        }

        ImageView ivArrow = view.findViewWithTag("iv_arrow");
        if (ivArrow != null) {
            ivArrow.setColorFilter(palette.textSecondary);
        }

        View divider = view.findViewWithTag("divider");
        if (divider != null) {
            divider.setBackgroundColor(palette.divider);
        }

        ImageView btnReset = view.findViewWithTag("reset");
        if (btnReset != null) {
            btnReset.setColorFilter(palette.accent);
        }

        if (isOffscreenItem()) {
            TextView tvUp = view.findViewWithTag("tv_offscreen_up");
            if (tvUp != null) tvUp.setTextColor(palette.primaryText);
            TextView tvMid = view.findViewWithTag("tv_offscreen_mid");
            if (tvMid != null) tvMid.setTextColor(palette.primaryText);
            TextView tvDown = view.findViewWithTag("tv_offscreen_down");
            if (tvDown != null) tvDown.setTextColor(palette.primaryText);

            EditText etPrev = view.findViewWithTag("et_offscreen_prev");
            if (etPrev != null) {
                etPrev.setTextColor(palette.accent);
                etPrev.setHintTextColor(palette.textMuted);
            }
            EditText etNext = view.findViewWithTag("et_offscreen_next");
            if (etNext != null) {
                etNext.setTextColor(palette.accent);
                etNext.setHintTextColor(palette.textMuted);
            }

            View underlinePrev = view.findViewWithTag("underline_prev");
            if (underlinePrev != null) underlinePrev.setBackgroundColor(palette.divider);
            View underlineNext = view.findViewWithTag("underline_next");
            if (underlineNext != null) underlineNext.setBackgroundColor(palette.divider);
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
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        View row = view.findViewWithTag("row");
        if (row != null) {
            row.setEnabled(isAvailable);
            row.setClickable(isAvailable);
        }
        View etPrev = view.findViewWithTag("et_offscreen_prev");
        if (etPrev != null) {
            etPrev.setEnabled(isAvailable);
            etPrev.setFocusable(isAvailable);
            etPrev.setFocusableInTouchMode(isAvailable);
        }
        View etNext = view.findViewWithTag("et_offscreen_next");
        if (etNext != null) {
            etNext.setEnabled(isAvailable);
            etNext.setFocusable(isAvailable);
            etNext.setFocusableInTouchMode(isAvailable);
        }
        View reset = view.findViewWithTag("reset");
        if (reset != null) reset.setEnabled(isAvailable);
    }
}
