package io.github.lecret4.zreader.reader.drawer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.translation.glossary.GlossaryDrawerLogic;
import io.github.lecret4.zreader.translation.glossary.GlossaryEntry;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.glossary.GlossarySessionTracker;

/**
 * 术语库抽屉视图组件 (ReaderDrawerGlossaryView)
 * <p>
 * 职责：
 * 1. 作用范围单选胶囊（全局、当前作品书架、当前作品），支持横向平滑滑动；
 * 2. 忽略大小写紧凑开关，固定右侧不可滑动；
 * 3. 单行聚焦高亮输入框（含一键清空）+ Hero 质感操作按钮（保存 / 修改 / 启用）；
 * 4. 基于 {@link GlossaryDrawerLogic} 实时根据「原文 + 作用范围 + 忽略大小写」查重：
 *    命中同配置条目时自动回填缺失译文，支持启用禁用条目、修改译文并顺带启用、或恢复新增模式。
 */
public class ReaderDrawerGlossaryView {

    private final Context context;
    private final View rootView;

    // 顶部行
    private final HorizontalScrollView hsvScope;
    private final TextView tagScopeGlobal;
    private final TextView tagScopeShelf;
    private final TextView tagScopeWork;
    private final View dividerScopeCase;
    private final LinearLayout btnIgnoreCase;
    private final ImageView ivIgnoreCaseBox;
    private final TextView tvIgnoreCaseLabel;

    // 主行
    private final LinearLayout boxSource;
    private final EditText etSource;
    private final ImageView ivSourceClear;
    private final ImageView ivArrow;
    private final LinearLayout boxTarget;
    private final EditText etTarget;
    private final ImageView ivTargetClear;
    private final LinearLayout btnSave;
    private final ImageView ivSaveIcon;
    private final TextView tvSaveText;

    // 当前上下文信息
    private String currentBookKey;
    private String currentBookUri;
    private String currentShelfId;
    private String currentShelfName;

    // 交互与状态机
    private int selectedScopeMode = GlossarySessionTracker.SCOPE_MODE_GLOBAL;
    private boolean isIgnoreCase = false;
    private boolean isTargetUserEdited = false;
    private boolean isUpdatingTextProgrammatically = false;

    @NonNull
    private GlossaryDrawerLogic.ActionKind currentActionKind = GlossaryDrawerLogic.ActionKind.SAVE_NEW;
    @Nullable
    private GlossaryEntry currentMatchedDuplicate = null;
    private boolean isActionEnabled = false;

    private ReaderThemePalette currentPalette;

    public ReaderDrawerGlossaryView(@NonNull View root) {
        this.context = root.getContext();
        this.rootView = root.findViewById(R.id.page_drawer_glossary);

        this.hsvScope = root.findViewById(R.id.hsv_glossary_scope);
        this.tagScopeGlobal = root.findViewById(R.id.tag_scope_global);
        this.tagScopeShelf = root.findViewById(R.id.tag_scope_shelf);
        this.tagScopeWork = root.findViewById(R.id.tag_scope_work);
        this.dividerScopeCase = root.findViewById(R.id.divider_glossary_scope_case);
        this.btnIgnoreCase = root.findViewById(R.id.btn_glossary_ignore_case);
        this.ivIgnoreCaseBox = root.findViewById(R.id.iv_glossary_ignore_case_box);
        this.tvIgnoreCaseLabel = root.findViewById(R.id.tv_glossary_ignore_case_label);

        this.boxSource = root.findViewById(R.id.box_glossary_source);
        this.etSource = root.findViewById(R.id.et_glossary_source);
        this.ivSourceClear = root.findViewById(R.id.iv_glossary_source_clear);
        this.ivArrow = root.findViewById(R.id.iv_glossary_arrow);
        this.boxTarget = root.findViewById(R.id.box_glossary_target);
        this.etTarget = root.findViewById(R.id.et_glossary_target);
        this.ivTargetClear = root.findViewById(R.id.iv_glossary_target_clear);
        this.btnSave = root.findViewById(R.id.btn_glossary_save);
        this.ivSaveIcon = root.findViewById(R.id.iv_glossary_save_icon);
        this.tvSaveText = root.findViewById(R.id.tv_glossary_save_text);

        if (rootView != null) {
            rootView.setClickable(true);
            rootView.setFocusable(false);
            rootView.setFocusableInTouchMode(false);
            rootView.setOnClickListener(v -> {});
        }

        initListeners();
    }

    private void initListeners() {
        if (hsvScope != null) {
            // 横向滑动作用范围胶囊时，阻止外层 ViewPager2 抢占手势
            hsvScope.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
        }

        attachChipMicroPress(tagScopeGlobal, v -> selectScopeMode(GlossarySessionTracker.SCOPE_MODE_GLOBAL));
        attachChipMicroPress(tagScopeShelf, v -> selectScopeMode(GlossarySessionTracker.SCOPE_MODE_SHELF));
        attachChipMicroPress(tagScopeWork, v -> selectScopeMode(GlossarySessionTracker.SCOPE_MODE_WORK));
        attachChipMicroPress(btnIgnoreCase, v -> {
            isIgnoreCase = !isIgnoreCase;
            GlossarySessionTracker.saveIgnoreCase(context, isIgnoreCase);
            updateIgnoreCaseUi();
            evaluateAndApply(true);
        });

        bindInputBoxInteractions(boxSource, etSource, ivSourceClear, true);
        bindInputBoxInteractions(boxTarget, etTarget, ivTargetClear, false);

        if (etTarget != null) {
            etTarget.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE && isActionEnabled) {
                    performPrimaryAction();
                    hideKeyboard(etTarget);
                    return true;
                }
                return false;
            });
        }

        if (btnSave != null) {
            TouchEffectHelper.attach(btnSave, TouchEffectHelper.SCALE_TILE, 1.0f, null, v -> performPrimaryAction(), null);
        }
    }

    private void bindInputBoxInteractions(@Nullable View box,
                                          @Nullable EditText editText,
                                          @Nullable ImageView clearBtn,
                                          boolean isSourceField) {
        if (box != null && editText != null) {
            box.setOnClickListener(v -> focusInputAndShowKeyboard(editText));
        }
        if (editText != null) {
            editText.setOnFocusChangeListener((v, hasFocus) -> styleInputBox(box, editText));
            editText.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    updateClearButtonVisibility(clearBtn, s != null ? s.toString() : "");
                    if (isUpdatingTextProgrammatically) {
                        return;
                    }
                    if (!isSourceField) {
                        String curTarget = s != null ? s.toString().trim() : "";
                        isTargetUserEdited = !curTarget.isEmpty();
                        evaluateAndApply(false);
                    } else {
                        evaluateAndApply(true);
                    }
                }
            });
        }
        if (clearBtn != null && editText != null) {
            TouchEffectHelper.attach(clearBtn, TouchEffectHelper.SCALE_BUTTON, v -> {
                editText.setText("");
                focusInputAndShowKeyboard(editText);
            });
        }
    }

    private void attachChipMicroPress(@Nullable View view, @NonNull View.OnClickListener clickListener) {
        if (view == null) return;
        view.setOnClickListener(clickListener);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140)
                            .setInterpolator(TouchEffectHelper.INTERPOLATOR).start();
                    break;
            }
            return false;
        });
    }

    public View getView() {
        return rootView;
    }

    public void setBookContext(@Nullable String bookKey,
                               @Nullable String bookUri,
                               @Nullable String shelfId,
                               @Nullable String shelfName) {
        this.currentBookKey = (bookKey != null && !bookKey.trim().isEmpty()) ? bookKey.trim() : bookUri;
        this.currentBookUri = bookUri;
        this.currentShelfId = shelfId;
        this.currentShelfName = shelfName;

        if (tagScopeShelf != null) {
            if (shelfId != null && !shelfId.trim().isEmpty()) {
                tagScopeShelf.setText((shelfName != null && !shelfName.trim().isEmpty()) ? shelfName : context.getString(R.string.shelf_fallback_name));
                tagScopeShelf.setVisibility(View.VISIBLE);
            } else {
                tagScopeShelf.setVisibility(View.GONE);
            }
        }
    }

    public void onOpenedWithSelection(@Nullable String snippet) {
        String cleanSnippet = snippet != null ? snippet.trim() : "";
        isTargetUserEdited = false;

        loadSavedPreferences();

        isUpdatingTextProgrammatically = true;
        setEditTextValue(etSource, cleanSnippet);
        setEditTextValue(etTarget, "");
        isUpdatingTextProgrammatically = false;

        updateScopeChipsUi();
        updateIgnoreCaseUi();
        evaluateAndApply(true);
    }

    public void onOpenedWithoutSelection() {
        GlossaryEntry recent = GlossarySessionTracker.getRecent(currentBookKey);
        isTargetUserEdited = false;

        if (recent != null) {
            int mappedMode = GlossaryDrawerLogic.toDrawerScopeMode(recent.getScopeType());
            if (mappedMode == GlossarySessionTracker.SCOPE_MODE_SHELF
                    && (currentShelfId == null || currentShelfId.trim().isEmpty())) {
                selectedScopeMode = GlossarySessionTracker.SCOPE_MODE_GLOBAL;
            } else {
                selectedScopeMode = mappedMode;
            }
            isIgnoreCase = recent.isIgnoreCase();

            isUpdatingTextProgrammatically = true;
            setEditTextValue(etSource, recent.getSource());
            setEditTextValue(etTarget, recent.getTarget());
            isUpdatingTextProgrammatically = false;
        } else {
            loadSavedPreferences();

            isUpdatingTextProgrammatically = true;
            setEditTextValue(etSource, "");
            setEditTextValue(etTarget, "");
            isUpdatingTextProgrammatically = false;
        }

        updateScopeChipsUi();
        updateIgnoreCaseUi();
        evaluateAndApply(recent != null);
    }

    public void updateSelectedSourceText(@Nullable String snippet) {
        String cleanSnippet = snippet != null ? snippet.trim() : "";

        isUpdatingTextProgrammatically = true;
        setEditTextValue(etSource, cleanSnippet);
        isUpdatingTextProgrammatically = false;

        evaluateAndApply(true);
    }

    private void loadSavedPreferences() {
        int savedMode = GlossarySessionTracker.getSavedScopeMode(context);
        if (savedMode == GlossarySessionTracker.SCOPE_MODE_SHELF
                && (currentShelfId == null || currentShelfId.trim().isEmpty())) {
            selectedScopeMode = GlossarySessionTracker.SCOPE_MODE_GLOBAL;
        } else {
            selectedScopeMode = savedMode;
        }
        isIgnoreCase = GlossarySessionTracker.getSavedIgnoreCase(context);
    }

    private void selectScopeMode(int mode) {
        if (mode == GlossarySessionTracker.SCOPE_MODE_SHELF
                && (currentShelfId == null || currentShelfId.trim().isEmpty())) {
            return;
        }
        if (selectedScopeMode != mode) {
            selectedScopeMode = mode;
            GlossarySessionTracker.saveScopeMode(context, mode);
            updateScopeChipsUi();
            evaluateAndApply(true);
        }
    }

    private void evaluateAndApply(boolean allowTargetSync) {
        String curSource = getTrimmedText(etSource);
        String curTarget = getTrimmedText(etTarget);

        GlossaryDrawerLogic.Decision decision = GlossaryDrawerLogic.evaluate(
                GlossaryManager.getInstance(),
                curSource,
                curTarget,
                selectedScopeMode,
                currentShelfId,
                currentBookUri,
                isIgnoreCase,
                isTargetUserEdited,
                allowTargetSync
        );

        if (decision.suggestedTargetText != null && etTarget != null) {
            isUpdatingTextProgrammatically = true;
            setEditTextValue(etTarget, decision.suggestedTargetText);
            isUpdatingTextProgrammatically = false;
        }

        currentMatchedDuplicate = decision.matchedDuplicate;
        currentActionKind = decision.actionKind;
        isActionEnabled = decision.actionEnabled;

        updateArrowTint();
        applyActionButtonVisual(decision.buttonTextRes, decision.actionKind, decision.actionEnabled);
    }

    private void performPrimaryAction() {
        if (!isActionEnabled) {
            return;
        }
        String source = getTrimmedText(etSource);
        String target = getTrimmedText(etTarget);
        if (source.isEmpty()) {
            return;
        }

        GlossaryDrawerLogic.ScopeResolution scope = GlossaryDrawerLogic.resolveScope(
                selectedScopeMode, currentShelfId, currentBookUri
        );
        GlossaryManager gm = GlossaryManager.getInstance();

        if (currentActionKind == GlossaryDrawerLogic.ActionKind.ENABLE && currentMatchedDuplicate != null) {
            boolean enabledOk = gm.setEntryEnabled(currentMatchedDuplicate.getId(), true);
            GlossaryEntry refreshed = enabledOk ? gm.getEntryById(currentMatchedDuplicate.getId()) : null;
            if (refreshed != null) {
                isTargetUserEdited = false;
                GlossarySessionTracker.recordRecent(currentBookKey, refreshed);
                evaluateAndApply(true);
                Toast.makeText(context, R.string.reader_glossary_toast_enabled, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, R.string.reader_glossary_toast_enable_failed, Toast.LENGTH_SHORT).show();
            }
            return;
        }

        if (target.isEmpty()) {
            return;
        }

        if (currentActionKind == GlossaryDrawerLogic.ActionKind.MODIFY && currentMatchedDuplicate != null) {
            boolean wasDisabled = !currentMatchedDuplicate.isEnabled();
            GlossaryEntry updated = gm.updateEntry(
                    currentMatchedDuplicate.getId(),
                    source,
                    target,
                    scope.scopeType,
                    scope.scopeId,
                    isIgnoreCase,
                    true
            );
            if (updated != null) {
                isTargetUserEdited = false;
                GlossarySessionTracker.recordRecent(currentBookKey, updated);
                evaluateAndApply(true);
                Toast.makeText(context, wasDisabled ? R.string.reader_glossary_toast_modified_enabled : R.string.reader_glossary_toast_modified, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, R.string.reader_glossary_toast_modify_failed, Toast.LENGTH_SHORT).show();
            }
        } else {
            GlossaryEntry added = gm.addEntry(
                    source,
                    target,
                    scope.scopeType,
                    scope.scopeId,
                    isIgnoreCase,
                    true
            );
            if (added != null) {
                isTargetUserEdited = false;
                GlossarySessionTracker.recordRecent(currentBookKey, added);
                evaluateAndApply(true);
                Toast.makeText(context, R.string.reader_glossary_toast_saved, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, R.string.reader_glossary_toast_save_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    public void applyTheme(@NonNull ReaderThemePalette palette) {
        this.currentPalette = palette;

        if (dividerScopeCase != null) {
            dividerScopeCase.setBackgroundColor(palette.carveDivider);
        }

        styleInputBox(boxSource, etSource);
        styleInputBox(boxTarget, etTarget);
        styleClearIcon(ivSourceClear, palette);
        styleClearIcon(ivTargetClear, palette);

        updateArrowTint();
        updateScopeChipsUi();
        updateIgnoreCaseUi();
        evaluateAndApply(false);
    }

    private void styleInputBox(@Nullable View box, @Nullable EditText editText) {
        if (editText == null || currentPalette == null) return;
        ReaderThemePalette p = currentPalette;
        editText.setTextColor(p.textHeavy);
        editText.setHintTextColor(p.textLight);

        if (box == null) return;
        boolean focused = editText.isFocused();
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpToPx(10));
        if (focused) {
            bg.setColor(p.cardBg);
            bg.setStroke(Math.max(1, Math.round(dpToPx(1.5f))), p.accentPrimary);
        } else {
            bg.setColor(p.isDark ? 0x14FFFFFF : 0x0A000000);
            bg.setStroke(Math.max(1, Math.round(dpToPx(1))), p.carveBorder);
        }
        box.setBackground(bg);
    }

    private void styleClearIcon(@Nullable ImageView clearBtn, @NonNull ReaderThemePalette palette) {
        if (clearBtn != null) {
            clearBtn.setColorFilter(palette.textSub);
        }
    }

    private void updateArrowTint() {
        if (ivArrow == null || currentPalette == null) return;
        boolean highlight = currentMatchedDuplicate != null || isActionEnabled;
        ivArrow.setColorFilter(highlight ? currentPalette.accentPrimary : currentPalette.textSub);
    }

    private void updateScopeChipsUi() {
        if (currentPalette == null) return;
        styleScopeChip(tagScopeGlobal, selectedScopeMode == GlossarySessionTracker.SCOPE_MODE_GLOBAL);
        styleScopeChip(tagScopeShelf, selectedScopeMode == GlossarySessionTracker.SCOPE_MODE_SHELF);
        styleScopeChip(tagScopeWork, selectedScopeMode == GlossarySessionTracker.SCOPE_MODE_WORK);
    }

    private void styleScopeChip(@Nullable TextView chip, boolean selected) {
        if (chip == null || currentPalette == null) return;
        ReaderThemePalette p = currentPalette;

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpToPx(14));
        if (selected) {
            bg.setColor(resolveTonalAccent(p));
            bg.setStroke(Math.max(1, Math.round(dpToPx(1.2f))), p.accentPrimary);
            chip.setTextColor(p.accentPrimary);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            bg.setColor(p.isDark ? 0x12FFFFFF : 0x08000000);
            bg.setStroke(Math.max(1, Math.round(dpToPx(1))), p.carveBorder);
            chip.setTextColor(p.textSub);
            chip.setTypeface(Typeface.DEFAULT);
        }
        chip.setBackground(bg);
    }

    private void updateIgnoreCaseUi() {
        if (currentPalette == null) return;
        ReaderThemePalette p = currentPalette;

        if (btnIgnoreCase != null) {
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(dpToPx(9));
            if (isIgnoreCase) {
                pillBg.setColor(resolveTonalAccent(p));
                pillBg.setStroke(Math.max(1, Math.round(dpToPx(0.8f))), ColorUtils.setAlphaComponent(p.accentPrimary, 0x4D));
            } else {
                pillBg.setColor(Color.TRANSPARENT);
            }
            btnIgnoreCase.setBackground(pillBg);
        }

        if (tvIgnoreCaseLabel != null) {
            tvIgnoreCaseLabel.setTextColor(isIgnoreCase ? p.accentPrimary : p.textSub);
            tvIgnoreCaseLabel.setTypeface(isIgnoreCase ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }

        if (ivIgnoreCaseBox != null) {
            GradientDrawable boxBg = new GradientDrawable();
            boxBg.setCornerRadius(dpToPx(4));
            if (isIgnoreCase) {
                int contrast = resolveContrastForeground(p.accentPrimary);
                boxBg.setColor(p.accentPrimary);
                boxBg.setStroke(Math.max(1, Math.round(dpToPx(1))), p.accentPrimary);
                ivIgnoreCaseBox.setColorFilter(contrast);
                ivIgnoreCaseBox.setImageAlpha(255);
            } else {
                boxBg.setColor(Color.TRANSPARENT);
                boxBg.setStroke(Math.max(1, Math.round(dpToPx(1.2f))), p.textSub);
                ivIgnoreCaseBox.clearColorFilter();
                ivIgnoreCaseBox.setImageAlpha(0);
            }
            ivIgnoreCaseBox.setAlpha(1.0f);
            ivIgnoreCaseBox.setBackground(boxBg);
        }
    }

    private void applyActionButtonVisual(@androidx.annotation.StringRes int textRes,
                                         @NonNull GlossaryDrawerLogic.ActionKind kind,
                                         boolean enabled) {
        if (tvSaveText != null) {
            tvSaveText.setText(textRes);
        }
        if (ivSaveIcon != null) {
            int iconRes;
            if (kind == GlossaryDrawerLogic.ActionKind.ENABLE) {
                iconRes = R.drawable.ic_check;
            } else if (kind == GlossaryDrawerLogic.ActionKind.MODIFY) {
                iconRes = R.drawable.ic_edit;
            } else {
                iconRes = R.drawable.ic_save;
            }
            ivSaveIcon.setImageResource(iconRes);
        }

        if (btnSave == null) return;
        btnSave.setEnabled(enabled);

        if (currentPalette == null) {
            btnSave.setAlpha(enabled ? 1.0f : 0.45f);
            return;
        }

        ReaderThemePalette p = currentPalette;
        btnSave.setAlpha(enabled ? 1.0f : 0.58f);

        GradientDrawable bg;
        int fgColor;
        if (!enabled) {
            bg = new GradientDrawable();
            bg.setCornerRadius(dpToPx(11));
            bg.setColor(p.isDark ? 0x10FFFFFF : 0x07000000);
            bg.setStroke(Math.max(1, Math.round(dpToPx(1))), p.carveBorder);
            fgColor = p.textLight;
            btnSave.setElevation(0f);
        } else if (kind == GlossaryDrawerLogic.ActionKind.ENABLE) {
            bg = new GradientDrawable();
            bg.setCornerRadius(dpToPx(11));
            bg.setColor(resolveTonalAccent(p));
            bg.setStroke(Math.max(1, Math.round(dpToPx(1.4f))), p.accentPrimary);
            fgColor = p.accentPrimary;
            btnSave.setElevation(0f);
        } else {
            int accent = p.accentPrimary;
            int endColor = ColorUtils.blendARGB(accent, Color.BLACK, 0.20f);
            bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{accent, endColor});
            bg.setCornerRadius(dpToPx(11));
            fgColor = resolveContrastForeground(accent);
            btnSave.setElevation(dpToPx(2.5f));
        }

        btnSave.setBackground(bg);
        if (tvSaveText != null) {
            tvSaveText.setTextColor(fgColor);
        }
        if (ivSaveIcon != null) {
            ivSaveIcon.setColorFilter(fgColor);
        }
    }

    private int resolveTonalAccent(@NonNull ReaderThemePalette palette) {
        return ColorUtils.blendARGB(
                palette.drawerSurface,
                palette.accentPrimary,
                palette.isDark ? 0.24f : 0.14f
        );
    }

    private static int resolveContrastForeground(int bgColor) {
        return ColorUtils.calculateLuminance(bgColor) > 0.45 ? 0xFF14171A : Color.WHITE;
    }

    private void setEditTextValue(@Nullable EditText editText, @NonNull String value) {
        if (editText == null) return;
        editText.setText(value);
        editText.setSelection(value.length());
        ImageView clearBtn = (editText == etSource) ? ivSourceClear : ivTargetClear;
        updateClearButtonVisibility(clearBtn, value);
    }

    private static void updateClearButtonVisibility(@Nullable ImageView clearBtn, @NonNull String text) {
        if (clearBtn != null) {
            clearBtn.setVisibility(text.trim().isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    @NonNull
    private static String getTrimmedText(@Nullable EditText editText) {
        return (editText != null && editText.getText() != null)
                ? editText.getText().toString().trim()
                : "";
    }

    private void focusInputAndShowKeyboard(@NonNull EditText editText) {
        editText.requestFocus();
        editText.post(() -> {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void hideKeyboard(@Nullable View view) {
        if (view == null) return;
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }
}
