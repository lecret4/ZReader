package io.github.lecret4.zreader.shelf.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.AlignmentSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.dialog.AdvancedColorPickerDialog;
import io.github.lecret4.zreader.shelf.ShelfNoteColorHistoryStore;
import io.github.lecret4.zreader.shelf.model.ShelfNote;
import io.github.lecret4.zreader.shelf.view.ShelfNoteEditText;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 书架备注富文本编辑器与渲染协调器 (ShelfNoteRichEditor)
 * 职责：
 * 1. 将 ShelfNote 渲染到展示态 TextView 与编辑态 EditText（保留首尾空格、换行等控制字符，并实时同步主题主要/次要文字色）；
 * 2. 支持“全部文本 / 选中文本”作用域切换（默认全部文本）：
 *    - 全部文本模式：字号、颜色、加粗、对齐均作用于整段基础样式，且已有局部样式覆盖的文本段保持独立不被覆盖；
 *    - 选中文本模式：有选区时作用于选中文本（对齐作用于覆盖段落），无选区时字号/颜色/加粗作用于后续新键入内容（对齐作用于全部文本）；
 * 3. 字号支持 +/- 步进与点击数字直接键入；颜色支持“主要 / 次要”、自定义色板与持久化最近使用颜色历史队列。
 */
public class ShelfNoteRichEditor {

    public static final class NoteBoldSpan extends MetricAffectingSpan {
        private final boolean bold;

        public NoteBoldSpan(boolean bold) {
            this.bold = bold;
        }

        public boolean isBold() {
            return bold;
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            applyBold(ds, bold);
        }

        @Override
        public void updateMeasureState(@NonNull TextPaint paint) {
            applyBold(paint, bold);
        }

        private static void applyBold(@NonNull Paint paint, boolean bold) {
            Typeface old = paint.getTypeface();
            int nonBoldStyle = (old != null) ? (old.getStyle() & ~Typeface.BOLD) : 0;
            int want = bold ? (nonBoldStyle | Typeface.BOLD) : nonBoldStyle;
            Typeface tf = (old == null)
                    ? Typeface.defaultFromStyle(want)
                    : Typeface.create(old, want);
            int fake = want & ~tf.getStyle();
            paint.setFakeBoldText((fake & Typeface.BOLD) != 0);
            paint.setTypeface(tf);
        }
    }

    public static final class NoteColorSpan extends ForegroundColorSpan {
        private final int colorMode;

        public NoteColorSpan(int colorMode, int resolvedColor) {
            super(resolvedColor);
            this.colorMode = ShelfNote.normalizeColorMode(colorMode);
        }

        public int getColorMode() {
            return colorMode;
        }
    }

    private final Context context;
    private final ShelfNoteColorHistoryStore colorHistoryStore;
    private final ShelfNoteEditText editText;
    private final View btnSizeDec;
    private final EditText etSizeValue;
    private final View viewSizeUnderline;
    private final View btnSizeInc;
    private final ImageButton btnBold;
    private final View btnColor;
    private final View viewColorDot;
    private final ImageButton btnAlignLeft;
    private final ImageButton btnAlignCenter;
    private final ImageButton btnAlignRight;
    private final TextView btnScopeToggle;
    private final View scrollColorBar;
    private final LinearLayout layoutColorBar;
    private final View dividerVertical1;
    private final View dividerVertical2;

    @NonNull
    private ThemePalette palette = ThemePalette.getDefault();

    private boolean isAllTextScope = true;

    private int baseAlignment = ShelfNote.ALIGN_LEFT;
    private int baseFontSizeSp = ShelfNote.DEFAULT_FONT_SIZE_SP;
    private boolean baseBold = false;
    private int baseColorMode = ShelfNote.DEFAULT_COLOR_MODE;
    private int baseCustomColor = 0;

    private int activeParagraphAlignment = ShelfNote.ALIGN_LEFT;
    private boolean typingBold = false;
    private int typingColorMode = ShelfNote.DEFAULT_COLOR_MODE;
    private int typingCustomColor = 0;
    private int typingSizeSp = ShelfNote.DEFAULT_FONT_SIZE_SP;
    private boolean isSelectionSizeMixed = false;
    private boolean isSelectionColorMixed = false;

    private boolean isProcessingTextChange = false;
    private boolean isInternalEdit = false;
    private int pendingInsertStart = 0;
    private int pendingInsertCount = 0;

    private boolean isProgrammaticSizeBind = false;
    private boolean suppressSizeFocusCommit = false;
    private int pendingSizeSelStart = 0;
    private int pendingSizeSelEnd = 0;

    private boolean isColorBarVisible = false;
    private TextView primaryColorChip;
    private TextView secondaryColorChip;
    private ImageButton customColorPickerBtn;
    private final List<View> recentColorSwatchViews = new ArrayList<>();

    public ShelfNoteRichEditor(@NonNull Context context,
                               @NonNull ShelfNoteEditText editText,
                               @NonNull View btnSizeDec,
                               @NonNull EditText etSizeValue,
                               @NonNull View viewSizeUnderline,
                               @NonNull View btnSizeInc,
                               @NonNull ImageButton btnBold,
                               @NonNull View btnColor,
                               @NonNull View viewColorDot,
                               @NonNull ImageButton btnAlignLeft,
                               @NonNull ImageButton btnAlignCenter,
                               @NonNull ImageButton btnAlignRight,
                               @NonNull TextView btnScopeToggle,
                               @NonNull View scrollColorBar,
                               @NonNull LinearLayout layoutColorBar,
                               @Nullable View dividerVertical1,
                               @Nullable View dividerVertical2) {
        this.context = context;
        this.colorHistoryStore = ShelfNoteColorHistoryStore.getInstance(context);
        this.editText = editText;
        this.btnSizeDec = btnSizeDec;
        this.etSizeValue = etSizeValue;
        this.viewSizeUnderline = viewSizeUnderline;
        this.btnSizeInc = btnSizeInc;
        this.btnBold = btnBold;
        this.btnColor = btnColor;
        this.viewColorDot = viewColorDot;
        this.btnAlignLeft = btnAlignLeft;
        this.btnAlignCenter = btnAlignCenter;
        this.btnAlignRight = btnAlignRight;
        this.btnScopeToggle = btnScopeToggle;
        this.scrollColorBar = scrollColorBar;
        this.layoutColorBar = layoutColorBar;
        this.dividerVertical1 = dividerVertical1;
        this.dividerVertical2 = dividerVertical2;

        rebuildColorSwatches();
        bindListeners();
        refreshToolbarUi();
    }

    public static void bindDisplayNote(@NonNull TextView tv,
                                       @NonNull ShelfNote note,
                                       @NonNull ThemePalette palette) {
        applyBaseGravity(tv, note.getAlignment());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, note.getFontSizeSp());
        tv.setTypeface(createStyledTypeface(tv.getTypeface(), note.isBold()));
        tv.setTextColor(resolveColor(note.getColorMode(), note.getCustomColor(), palette));
        tv.setText(toSpannable(note, palette), TextView.BufferType.SPANNABLE);
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.palette = palette;
        editText.setHintTextColor(palette.textMuted);
        editText.setTextColor(resolveColor(baseColorMode, baseCustomColor, palette));
        refreshAdaptiveColorSpansInEditor();

        if (dividerVertical1 != null) {
            dividerVertical1.setBackgroundColor(palette.divider);
        }
        if (dividerVertical2 != null) {
            dividerVertical2.setBackgroundColor(palette.divider);
        }
        refreshColorSwatchesTheme();
        refreshToolbarUi();
    }

    public void loadNote(@NonNull ShelfNote note) {
        clearSizeInputFocus(true, false);
        isAllTextScope = true;
        isInternalEdit = true;
        isProcessingTextChange = true;
        try {
            baseAlignment = note.getAlignment();
            baseFontSizeSp = note.getFontSizeSp();
            baseBold = note.isBold();
            baseColorMode = note.getColorMode();
            baseCustomColor = note.getCustomColor();
            activeParagraphAlignment = baseAlignment;

            applyBaseGravity(editText, baseAlignment);
            editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSizeSp);
            editText.setTypeface(createStyledTypeface(editText.getTypeface(), baseBold));
            editText.setTextColor(resolveColor(baseColorMode, baseCustomColor, palette));

            SpannableStringBuilder ssb = toSpannable(note, palette);
            editText.setText(ssb, TextView.BufferType.SPANNABLE);
            int end = ssb.length();
            editText.setSelection(end);
        } finally {
            isProcessingTextChange = false;
            isInternalEdit = false;
        }
        isColorBarVisible = false;
        scrollColorBar.setVisibility(View.GONE);
        rebuildColorSwatches();
        syncStateFromScopeAndSelection();
        refreshToolbarUi();
    }

    public void commitPendingToolbarInputs() {
        if (etSizeValue.hasFocus()) {
            normalizeAndCommitSizeInput(false);
        }
    }

    public void cancelPendingToolbarInputs() {
        if (etSizeValue.hasFocus()) {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(etSizeValue.getWindowToken(), 0);
            }
            clearSizeInputFocus(true, false);
        }
    }

    @NonNull
    public ShelfNote exportNote() {
        Editable editable = editText.getText();
        return fromSpanned(
                editable != null ? editable : "",
                baseAlignment,
                baseFontSizeSp,
                baseBold,
                baseColorMode,
                baseCustomColor
        );
    }

    private void bindListeners() {
        editText.setOnSelectionChangeListener((selStart, selEnd) -> {
            if (!isProcessingTextChange && !isInternalEdit && !etSizeValue.hasFocus()) {
                if (!isAllTextScope) {
                    syncSelectionTypingState(selStart, selEnd);
                    refreshToolbarUi();
                }
            }
        });

        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (!isInternalEdit) {
                    isProcessingTextChange = true;
                    pendingInsertStart = 0;
                    pendingInsertCount = 0;
                }
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!isInternalEdit && count > 0) {
                    pendingInsertStart = start;
                    pendingInsertCount = count;
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (isInternalEdit) {
                    return;
                }
                try {
                    if (!isAllTextScope && s != null && pendingInsertCount > 0) {
                        int insertStart = Math.max(0, Math.min(s.length(), pendingInsertStart));
                        int insertEnd = Math.max(insertStart, Math.min(s.length(), insertStart + pendingInsertCount));
                        if (insertStart < insertEnd) {
                            isInternalEdit = true;
                            applySelectionTypingAttributesToInsertedRange(s, insertStart, insertEnd);
                            isInternalEdit = false;
                        }
                    }
                } finally {
                    pendingInsertStart = 0;
                    pendingInsertCount = 0;
                    isProcessingTextChange = false;
                }
            }
        });

        btnSizeDec.setOnClickListener(v -> {
            clearSizeInputFocus(true, true);
            adjustFontSize(-1);
        });
        btnSizeInc.setOnClickListener(v -> {
            clearSizeInputFocus(true, true);
            adjustFontSize(1);
        });

        etSizeValue.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (isProgrammaticSizeBind || !etSizeValue.hasFocus()) {
                    return;
                }
                Integer parsed = parseSizeInput(s != null ? s.toString() : null);
                if (parsed != null && parsed >= ShelfNote.MIN_FONT_SIZE_SP && parsed <= ShelfNote.MAX_FONT_SIZE_SP) {
                    applyFontSizeValue(parsed, pendingSizeSelStart, pendingSizeSelEnd, false);
                }
            }
        });

        etSizeValue.setOnFocusChangeListener((v, hasFocus) -> {
            updateSizeInputFocusVisuals(hasFocus);
            if (hasFocus) {
                pendingSizeSelStart = Math.max(0, editText.getSelectionStart());
                pendingSizeSelEnd = Math.max(0, editText.getSelectionEnd());
                Editable txt = etSizeValue.getText();
                if (txt != null) {
                    etSizeValue.setSelection(txt.length());
                }
                showSoftKeyboard(etSizeValue);
            } else {
                if (suppressSizeFocusCommit) {
                    suppressSizeFocusCommit = false;
                    return;
                }
                normalizeAndCommitSizeInput(false);
            }
        });

        etSizeValue.setOnEditorActionListener((v, actionId, event) -> {
            boolean isDone = actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (isDone) {
                normalizeAndCommitSizeInput(true);
                return true;
            }
            return false;
        });

        btnBold.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            toggleBold();
        });
        btnColor.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            isColorBarVisible = !isColorBarVisible;
            scrollColorBar.setVisibility(isColorBarVisible ? View.VISIBLE : View.GONE);
        });
        btnAlignLeft.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            applyAlignment(ShelfNote.ALIGN_LEFT);
        });
        btnAlignCenter.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            applyAlignment(ShelfNote.ALIGN_CENTER);
        });
        btnAlignRight.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            applyAlignment(ShelfNote.ALIGN_RIGHT);
        });
        btnScopeToggle.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            isAllTextScope = !isAllTextScope;
            syncStateFromScopeAndSelection();
            refreshToolbarUi();
        });
    }

    private void rebuildColorSwatches() {
        layoutColorBar.removeAllViews();
        recentColorSwatchViews.clear();

        int touchMarginPx = dpToPx(5);
        int sizePx = dpToPx(22);

        primaryColorChip = createColorModeChip(
                context.getString(R.string.shelf_note_color_primary),
                ShelfNote.COLOR_PRIMARY,
                0,
                touchMarginPx
        );
        layoutColorBar.addView(primaryColorChip);

        secondaryColorChip = createColorModeChip(
                context.getString(R.string.shelf_note_color_secondary),
                ShelfNote.COLOR_SECONDARY,
                touchMarginPx,
                touchMarginPx
        );
        layoutColorBar.addView(secondaryColorChip);

        List<Integer> recentColors = colorHistoryStore.getColors();
        for (int color : recentColors) {
            View swatch = new View(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
            lp.setMargins(touchMarginPx, 0, touchMarginPx, 0);
            swatch.setLayoutParams(lp);
            swatch.setFocusable(false);
            swatch.setFocusableInTouchMode(false);
            swatch.setTag(color);
            swatch.setOnClickListener(v -> {
                clearSizeInputFocus(false, true);
                applyColor(ShelfNote.COLOR_CUSTOM, color, -1, -1);
            });
            recentColorSwatchViews.add(swatch);
            layoutColorBar.addView(swatch);
        }

        customColorPickerBtn = new ImageButton(context);
        int btnPx = dpToPx(28);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(btnPx, btnPx);
        btnLp.setMargins(touchMarginPx, 0, 0, 0);
        customColorPickerBtn.setLayoutParams(btnLp);
        customColorPickerBtn.setPadding(dpToPx(4), dpToPx(4), dpToPx(4), dpToPx(4));
        customColorPickerBtn.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
        customColorPickerBtn.setBackgroundResource(resolveBorderlessAttrRes());
        customColorPickerBtn.setImageResource(R.drawable.ic_palette);
        customColorPickerBtn.setFocusable(false);
        customColorPickerBtn.setFocusableInTouchMode(false);
        customColorPickerBtn.setContentDescription(context.getString(R.string.shelf_note_color_custom_cd));
        customColorPickerBtn.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            openCustomColorPicker();
        });
        layoutColorBar.addView(customColorPickerBtn);

        refreshColorSwatchesTheme();
    }

    @NonNull
    private TextView createColorModeChip(@NonNull String label,
                                         int mode,
                                         int marginStartPx,
                                         int marginEndPx) {
        TextView chip = new TextView(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(24)
        );
        lp.setMargins(marginStartPx, 0, marginEndPx, 0);
        chip.setLayoutParams(lp);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dpToPx(8), 0, dpToPx(8), 0);
        chip.setText(label);
        chip.setTextSize(11f);
        chip.setFocusable(false);
        chip.setFocusableInTouchMode(false);
        chip.setOnClickListener(v -> {
            clearSizeInputFocus(false, true);
            applyColor(mode, 0, -1, -1);
        });
        return chip;
    }

    private int resolveBorderlessAttrRes() {
        android.util.TypedValue outValue = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true);
        return outValue.resourceId;
    }

    private void refreshColorSwatchesTheme() {
        int activeMode = isAllTextScope ? baseColorMode : typingColorMode;
        int activeCustom = isAllTextScope ? baseCustomColor : typingCustomColor;
        boolean showSelected = isAllTextScope || !isSelectionColorMixed;

        styleColorModeChip(primaryColorChip, showSelected && activeMode == ShelfNote.COLOR_PRIMARY);
        styleColorModeChip(secondaryColorChip, showSelected && activeMode == ShelfNote.COLOR_SECONDARY);

        for (View swatch : recentColorSwatchViews) {
            Object tag = swatch.getTag();
            if (tag instanceof Integer) {
                int c = (Integer) tag;
                boolean selected = showSelected && activeMode == ShelfNote.COLOR_CUSTOM && activeCustom == c;
                swatch.setBackground(createSwatchCircle(c, selected));
            }
        }
        if (customColorPickerBtn != null) {
            customColorPickerBtn.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
    }

    private void styleColorModeChip(@Nullable TextView chip, boolean selected) {
        if (chip == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dpToPx(12));
        bg.setColor(selected ? palette.accentSecondary : Color.TRANSPARENT);
        bg.setStroke(dpToPx(1), selected ? palette.accent : palette.divider);
        chip.setBackground(bg);
        chip.setTextColor(selected ? palette.accent : palette.textSecondary);
    }

    private GradientDrawable createSwatchCircle(int fillColor, boolean isSelected) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        int strokeWidth = isSelected ? dpToPx(2) : dpToPx(1);
        int strokeColor = isSelected ? palette.accent : palette.divider;
        d.setStroke(strokeWidth, strokeColor);
        return d;
    }

    private void openCustomColorPicker() {
        final int capturedStart = Math.max(0, editText.getSelectionStart());
        final int capturedEnd = Math.max(0, editText.getSelectionEnd());
        int activeMode = isAllTextScope ? baseColorMode : typingColorMode;
        int activeCustom = isAllTextScope ? baseCustomColor : typingCustomColor;
        int initialColor = resolveColor(activeMode, activeCustom, palette);

        new AdvancedColorPickerDialog.Builder(context)
                .setTitle(context.getString(R.string.shelf_note_color_picker_title))
                .setColorType(AdvancedColorPickerDialog.TYPE_TEXT)
                .setInitialColor(initialColor)
                .setCompanionColors(palette.primaryBg, palette.primaryText)
                .setOnColorSelectedListener(color -> {
                    applyColor(ShelfNote.COLOR_CUSTOM, color, capturedStart, capturedEnd);
                    Editable ed = editText.getText();
                    if (ed != null) {
                        editText.requestFocus();
                        int s = Math.max(0, Math.min(ed.length(), Math.min(capturedStart, capturedEnd)));
                        int e = Math.max(s, Math.min(ed.length(), Math.max(capturedStart, capturedEnd)));
                        editText.setSelection(s, e);
                    }
                })
                .show();
    }

    private void applyColor(int colorMode, int customColor, int capturedStart, int capturedEnd) {
        int normalizedMode = ShelfNote.normalizeColorMode(colorMode);
        int normalizedCustom = (normalizedMode == ShelfNote.COLOR_CUSTOM) ? customColor : 0;

        if (normalizedMode == ShelfNote.COLOR_CUSTOM) {
            if (colorHistoryStore.recordColor(normalizedCustom)) {
                rebuildColorSwatches();
            }
        }

        if (isAllTextScope) {
            baseColorMode = normalizedMode;
            baseCustomColor = normalizedCustom;
            editText.setTextColor(resolveColor(baseColorMode, baseCustomColor, palette));
        } else {
            Editable ed = editText.getText();
            int rawStart = (capturedStart >= 0) ? capturedStart : editText.getSelectionStart();
            int rawEnd = (capturedEnd >= 0) ? capturedEnd : editText.getSelectionEnd();
            int s = Math.max(0, Math.min(rawStart, rawEnd));
            int e = Math.max(s, Math.max(rawStart, rawEnd));
            if (ed != null) {
                s = Math.min(s, ed.length());
                e = Math.min(e, ed.length());
                if (s < e) {
                    isInternalEdit = true;
                    boolean matchesBase = normalizedMode == baseColorMode
                            && (normalizedMode != ShelfNote.COLOR_CUSTOM || normalizedCustom == baseCustomColor);
                    if (matchesBase) {
                        setRangeColor(ed, s, e, ShelfNote.COLOR_SECONDARY, 0, true);
                    } else {
                        int resolved = resolveColor(normalizedMode, normalizedCustom, palette);
                        setRangeColor(ed, s, e, normalizedMode, resolved, false);
                    }
                    isInternalEdit = false;
                    editText.setSelection(s, e);
                }
            }
            typingColorMode = normalizedMode;
            typingCustomColor = normalizedCustom;
            isSelectionColorMixed = false;
        }
        refreshToolbarUi();
    }

    private void toggleBold() {
        if (isAllTextScope) {
            baseBold = !baseBold;
            editText.setTypeface(createStyledTypeface(editText.getTypeface(), baseBold));
            refreshToolbarUi();
            return;
        }

        Editable ed = editText.getText();
        int selStart = Math.max(0, editText.getSelectionStart());
        int selEnd = Math.max(0, editText.getSelectionEnd());
        int s = Math.min(selStart, selEnd);
        int e = Math.max(selStart, selEnd);

        if (ed != null && s < e) {
            boolean currentlyAllBold = isRangeAllBold(ed, s, e, baseBold);
            boolean targetBold = !currentlyAllBold;
            isInternalEdit = true;
            if (targetBold == baseBold) {
                setRangeBoldOverride(ed, s, e, false, true);
            } else {
                setRangeBoldOverride(ed, s, e, targetBold, false);
            }
            isInternalEdit = false;
            editText.setSelection(s, e);
            typingBold = targetBold;
        } else {
            typingBold = !typingBold;
        }
        refreshToolbarUi();
    }

    private void adjustFontSize(int delta) {
        int current = isAllTextScope
                ? baseFontSizeSp
                : (isSelectionSizeMixed ? baseFontSizeSp : typingSizeSp);
        int target = ShelfNote.clampFontSizeSp(current + delta);
        applyFontSizeValue(target, -1, -1, true);
    }

    private void applyFontSizeValue(int targetSizeSp, int capturedStart, int capturedEnd, boolean updateInputText) {
        int clamped = ShelfNote.clampFontSizeSp(targetSizeSp);

        if (isAllTextScope) {
            baseFontSizeSp = clamped;
            editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseFontSizeSp);
        } else {
            Editable ed = editText.getText();
            int rawStart = (capturedStart >= 0) ? capturedStart : editText.getSelectionStart();
            int rawEnd = (capturedEnd >= 0) ? capturedEnd : editText.getSelectionEnd();
            int s = Math.max(0, Math.min(rawStart, rawEnd));
            int e = Math.max(s, Math.max(rawStart, rawEnd));
            if (ed != null) {
                s = Math.min(s, ed.length());
                e = Math.min(e, ed.length());
                if (s < e) {
                    isInternalEdit = true;
                    if (clamped == baseFontSizeSp) {
                        setRangeSizeSp(ed, s, e, null);
                    } else {
                        setRangeSizeSp(ed, s, e, clamped);
                    }
                    isInternalEdit = false;
                    editText.setSelection(s, e);
                }
            }
            typingSizeSp = clamped;
            isSelectionSizeMixed = false;
        }
        if (updateInputText) {
            refreshToolbarUi();
        } else {
            refreshSizeStepButtonsState(clamped);
        }
    }

    private void applyAlignment(int alignment) {
        int normalizedAlign = ShelfNote.normalizeAlignment(alignment);
        Editable ed = editText.getText();
        int selStart = Math.max(0, editText.getSelectionStart());
        int selEnd = Math.max(0, editText.getSelectionEnd());
        int s = Math.min(selStart, selEnd);
        int e = Math.max(selStart, selEnd);

        isInternalEdit = true;
        try {
            if (isAllTextScope || ed == null || s == e) {
                baseAlignment = normalizedAlign;
                applyBaseGravity(editText, baseAlignment);
                if (ed != null) {
                    removeAllNonComposingAlignSpans(ed);
                }
                activeParagraphAlignment = normalizedAlign;
            } else {
                int len = ed.length();
                int paraStart = findParagraphStart(ed, s);
                int paraEnd = findParagraphEnd(ed, e);
                if (paraStart == 0 && paraEnd == len) {
                    baseAlignment = normalizedAlign;
                    applyBaseGravity(editText, baseAlignment);
                    removeAllNonComposingAlignSpans(ed);
                } else {
                    setParagraphRangeAlignment(ed, paraStart, paraEnd, normalizedAlign, baseAlignment);
                }
                activeParagraphAlignment = normalizedAlign;
                editText.setSelection(s, e);
            }
            editText.requestLayout();
            editText.invalidate();
        } finally {
            isInternalEdit = false;
        }
        refreshToolbarUi();
    }

    private void applySelectionTypingAttributesToInsertedRange(@NonNull Editable ed, int start, int end) {
        if (typingBold == baseBold) {
            setRangeBoldOverride(ed, start, end, false, true);
        } else {
            setRangeBoldOverride(ed, start, end, typingBold, false);
        }

        boolean colorMatchesBase = typingColorMode == baseColorMode
                && (typingColorMode != ShelfNote.COLOR_CUSTOM || typingCustomColor == baseCustomColor);
        if (colorMatchesBase) {
            setRangeColor(ed, start, end, ShelfNote.COLOR_SECONDARY, 0, true);
        } else {
            int resolved = resolveColor(typingColorMode, typingCustomColor, palette);
            setRangeColor(ed, start, end, typingColorMode, resolved, false);
        }

        if (typingSizeSp == baseFontSizeSp) {
            setRangeSizeSp(ed, start, end, null);
        } else {
            setRangeSizeSp(ed, start, end, typingSizeSp);
        }
    }

    private void syncStateFromScopeAndSelection() {
        if (isAllTextScope) {
            typingBold = baseBold;
            typingColorMode = baseColorMode;
            typingCustomColor = baseCustomColor;
            typingSizeSp = baseFontSizeSp;
            activeParagraphAlignment = baseAlignment;
            isSelectionSizeMixed = false;
            isSelectionColorMixed = false;
        } else {
            int selStart = Math.max(0, editText.getSelectionStart());
            int selEnd = Math.max(0, editText.getSelectionEnd());
            syncSelectionTypingState(selStart, selEnd);
        }
    }

    private void syncSelectionTypingState(int selStart, int selEnd) {
        Editable ed = editText.getText();
        if (ed == null || ed.length() == 0) {
            typingBold = baseBold;
            typingColorMode = baseColorMode;
            typingCustomColor = baseCustomColor;
            typingSizeSp = baseFontSizeSp;
            activeParagraphAlignment = baseAlignment;
            isSelectionSizeMixed = false;
            isSelectionColorMixed = false;
            return;
        }
        int s = Math.max(0, Math.min(ed.length(), Math.min(selStart, selEnd)));
        int e = Math.max(s, Math.min(ed.length(), Math.max(selStart, selEnd)));

        if (s < e) {
            typingBold = isRangeAllBold(ed, s, e, baseBold);
            ColorQueryResult colorRes = queryUniformColorAtRange(ed, s, e, baseColorMode, baseCustomColor);
            isSelectionColorMixed = colorRes.mixed;
            typingColorMode = colorRes.mode;
            typingCustomColor = colorRes.customColor;

            Integer uniformSize = queryUniformSizeAtRange(ed, s, e, baseFontSizeSp);
            if (uniformSize == null) {
                isSelectionSizeMixed = true;
                typingSizeSp = baseFontSizeSp;
            } else {
                isSelectionSizeMixed = false;
                typingSizeSp = uniformSize;
            }
            activeParagraphAlignment = getAlignmentAtPosition(ed, s, baseAlignment);
        } else {
            int probe = (s > 0) ? (s - 1) : 0;
            typingBold = isRangeAllBold(ed, probe, probe + 1, baseBold);
            ColorQueryResult colorRes = queryUniformColorAtRange(ed, probe, probe + 1, baseColorMode, baseCustomColor);
            isSelectionColorMixed = false;
            typingColorMode = colorRes.mode;
            typingCustomColor = colorRes.customColor;

            Integer uniformSize = queryUniformSizeAtRange(ed, probe, probe + 1, baseFontSizeSp);
            isSelectionSizeMixed = false;
            typingSizeSp = (uniformSize != null) ? uniformSize : baseFontSizeSp;
            activeParagraphAlignment = getAlignmentAtPosition(ed, s, baseAlignment);
        }
    }

    private void refreshToolbarUi() {
        int displaySize = isAllTextScope ? baseFontSizeSp : typingSizeSp;
        boolean mixedSize = !isAllTextScope && isSelectionSizeMixed;

        if (!etSizeValue.hasFocus()) {
            setSizeTextProgrammatically(mixedSize ? "" : String.valueOf(displaySize));
            etSizeValue.setHint(String.valueOf(baseFontSizeSp));
        }
        etSizeValue.setTextColor((!mixedSize && displaySize != ShelfNote.DEFAULT_FONT_SIZE_SP)
                ? palette.accent : palette.primaryText);
        etSizeValue.setHintTextColor(palette.textMuted);
        refreshSizeStepButtonsState(displaySize);

        boolean boldActive = isAllTextScope ? baseBold : typingBold;
        styleToggleButton(btnBold, boldActive);

        int dotColor;
        boolean dotHighlighted;
        if (isAllTextScope) {
            dotColor = resolveColor(baseColorMode, baseCustomColor, palette);
            dotHighlighted = (baseColorMode != ShelfNote.DEFAULT_COLOR_MODE);
        } else if (isSelectionColorMixed) {
            dotColor = palette.textMuted;
            dotHighlighted = false;
        } else {
            dotColor = resolveColor(typingColorMode, typingCustomColor, palette);
            dotHighlighted = (typingColorMode != ShelfNote.DEFAULT_COLOR_MODE);
        }
        viewColorDot.setBackground(createSwatchCircle(dotColor, dotHighlighted));
        refreshColorSwatchesTheme();

        int alignActive = isAllTextScope ? baseAlignment : activeParagraphAlignment;
        styleToggleButton(btnAlignLeft, alignActive == ShelfNote.ALIGN_LEFT);
        styleToggleButton(btnAlignCenter, alignActive == ShelfNote.ALIGN_CENTER);
        styleToggleButton(btnAlignRight, alignActive == ShelfNote.ALIGN_RIGHT);

        styleScopeToggleButton();
    }

    private void refreshSizeStepButtonsState(int displaySize) {
        boolean canDec = displaySize > ShelfNote.MIN_FONT_SIZE_SP;
        boolean canInc = displaySize < ShelfNote.MAX_FONT_SIZE_SP;
        if (btnSizeDec instanceof TextView) {
            ((TextView) btnSizeDec).setTextColor(canDec ? palette.textSecondary : palette.textMuted);
        }
        if (btnSizeInc instanceof TextView) {
            ((TextView) btnSizeInc).setTextColor(canInc ? palette.textSecondary : palette.textMuted);
        }
    }

    private void styleScopeToggleButton() {
        btnScopeToggle.setText(isAllTextScope ? R.string.shelf_note_scope_all : R.string.shelf_note_scope_selection);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dpToPx(13));
        if (isAllTextScope) {
            bg.setColor(palette.accentSecondary);
            bg.setStroke(dpToPx(1), palette.accent);
            btnScopeToggle.setTextColor(palette.accent);
        } else {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(dpToPx(1), palette.divider);
            btnScopeToggle.setTextColor(palette.textSecondary);
        }
        btnScopeToggle.setBackground(bg);
    }

    private void styleToggleButton(@NonNull ImageButton btn, boolean active) {
        if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dpToPx(6));
            bg.setColor(palette.accentSecondary);
            btn.setBackground(bg);
            btn.setImageTintList(ColorStateList.valueOf(palette.accent));
        } else {
            btn.setBackgroundResource(resolveBorderlessAttrRes());
            btn.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
    }

    // =========================================================================
    // 字号点击直接键入辅助（参照 SliderViewTemplate 交互设计）
    // =========================================================================

    @Nullable
    private static Integer parseSizeInput(@Nullable String raw) {
        if (raw == null) return null;
        String clean = raw.trim();
        if (clean.isEmpty()) return null;
        try {
            return Integer.parseInt(clean);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void setSizeTextProgrammatically(@NonNull String text) {
        String current = etSizeValue.getText() != null ? etSizeValue.getText().toString() : "";
        if (text.equals(current)) {
            return;
        }
        isProgrammaticSizeBind = true;
        try {
            etSizeValue.setText(text);
        } finally {
            isProgrammaticSizeBind = false;
        }
    }

    private void updateSizeInputFocusVisuals(boolean hasFocus) {
        if (hasFocus) {
            etSizeValue.setMinWidth(dpToPx(34));
            etSizeValue.setPadding(dpToPx(4), dpToPx(2), dpToPx(4), dpToPx(1));
        } else {
            etSizeValue.setMinWidth(dpToPx(24));
            etSizeValue.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(1));
        }
        viewSizeUnderline.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
        viewSizeUnderline.setBackgroundColor(hasFocus ? palette.accent : palette.divider);
    }

    private void normalizeAndCommitSizeInput(boolean returnFocusToNoteEditor) {
        String raw = etSizeValue.getText() != null ? etSizeValue.getText().toString() : "";
        Integer parsed = parseSizeInput(raw);
        int fallback = isAllTextScope ? ShelfNote.DEFAULT_FONT_SIZE_SP : baseFontSizeSp;
        int resolved = (parsed != null) ? ShelfNote.clampFontSizeSp(parsed) : fallback;

        applyFontSizeValue(resolved, pendingSizeSelStart, pendingSizeSelEnd, false);
        setSizeTextProgrammatically(String.valueOf(resolved));
        etSizeValue.setTextColor(resolved != ShelfNote.DEFAULT_FONT_SIZE_SP ? palette.accent : palette.primaryText);
        refreshSizeStepButtonsState(resolved);

        if (returnFocusToNoteEditor) {
            suppressSizeFocusCommit = true;
            etSizeValue.clearFocus();
            updateSizeInputFocusVisuals(false);
            restoreNoteEditorFocusAndSelection();
        }
    }

    private void clearSizeInputFocus(boolean suppressCommit, boolean restoreNoteFocus) {
        if (!etSizeValue.hasFocus()) {
            return;
        }
        if (suppressCommit) {
            suppressSizeFocusCommit = true;
        } else {
            normalizeAndCommitSizeInput(false);
            suppressSizeFocusCommit = true;
        }
        etSizeValue.clearFocus();
        updateSizeInputFocusVisuals(false);
        if (restoreNoteFocus) {
            restoreNoteEditorFocusAndSelection();
        }
    }

    private void restoreNoteEditorFocusAndSelection() {
        Editable ed = editText.getText();
        editText.requestFocus();
        if (ed != null) {
            int s = Math.max(0, Math.min(ed.length(), Math.min(pendingSizeSelStart, pendingSizeSelEnd)));
            int e = Math.max(s, Math.min(ed.length(), Math.max(pendingSizeSelStart, pendingSizeSelEnd)));
            editText.setSelection(s, e);
        }
        showSoftKeyboard(editText);
    }

    private static void showSoftKeyboard(@NonNull View target) {
        target.post(() -> {
            if (!target.hasFocus()) return;
            InputMethodManager imm = (InputMethodManager) target.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void refreshAdaptiveColorSpansInEditor() {
        Editable ed = editText.getText();
        if (ed == null || ed.length() == 0) {
            return;
        }
        NoteColorSpan[] spans = ed.getSpans(0, ed.length(), NoteColorSpan.class);
        if (spans.length == 0) {
            return;
        }
        isInternalEdit = true;
        try {
            for (NoteColorSpan span : spans) {
                if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
                int mode = span.getColorMode();
                if (mode == ShelfNote.COLOR_PRIMARY || mode == ShelfNote.COLOR_SECONDARY) {
                    int s = ed.getSpanStart(span);
                    int e = ed.getSpanEnd(span);
                    ed.removeSpan(span);
                    if (s >= 0 && e > s) {
                        ed.setSpan(new NoteColorSpan(mode, resolveColor(mode, 0, palette)),
                                s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            }
        } finally {
            isInternalEdit = false;
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    // =========================================================================
    // Spannable <-> ShelfNote 编解码与局部 Span 操作
    // =========================================================================

    public static int resolveColor(int colorMode, int customColor, @NonNull ThemePalette palette) {
        if (colorMode == ShelfNote.COLOR_PRIMARY) {
            return palette.primaryText;
        }
        if (colorMode == ShelfNote.COLOR_CUSTOM) {
            return customColor;
        }
        return palette.textSecondary;
    }

    @NonNull
    private static Typeface createStyledTypeface(@Nullable Typeface current, boolean bold) {
        int style = bold ? Typeface.BOLD : Typeface.NORMAL;
        if (current == null) {
            return Typeface.defaultFromStyle(style);
        }
        int nonBold = current.getStyle() & ~Typeface.BOLD;
        return Typeface.create(current, nonBold | style);
    }

    @NonNull
    public static SpannableStringBuilder toSpannable(@NonNull ShelfNote note, @NonNull ThemePalette palette) {
        String text = note.getText();
        SpannableStringBuilder ssb = new SpannableStringBuilder(text);
        int len = text.length();
        if (len == 0) {
            return ssb;
        }
        for (ShelfNote.BoldRange r : note.getBoldRanges()) {
            if (r.start >= 0 && r.end <= len && r.start < r.end) {
                ssb.setSpan(new NoteBoldSpan(r.bold), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        for (ShelfNote.ColorRange r : note.getColorRanges()) {
            if (r.start >= 0 && r.end <= len && r.start < r.end) {
                int resolved = resolveColor(r.colorMode, r.color, palette);
                ssb.setSpan(new NoteColorSpan(r.colorMode, resolved), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        for (ShelfNote.SizeRange r : note.getSizeRanges()) {
            if (r.start >= 0 && r.end <= len && r.start < r.end) {
                ssb.setSpan(new AbsoluteSizeSpan(r.sizeSp, true), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        for (ShelfNote.AlignRange r : note.getAlignRanges()) {
            if (r.start >= 0 && r.end <= len && r.start < r.end
                    && (r.start == 0 || text.charAt(r.start - 1) == '\n')
                    && (r.end == len || text.charAt(r.end - 1) == '\n')) {
                ssb.setSpan(new AlignmentSpan.Standard(toLayoutAlignment(r.alignment)), r.start, r.end, Spanned.SPAN_PARAGRAPH);
            }
        }
        return ssb;
    }

    @NonNull
    public static ShelfNote fromSpanned(@NonNull CharSequence cs,
                                        int baseAlignment,
                                        int baseFontSizeSp,
                                        boolean baseBold,
                                        int baseColorMode,
                                        int baseCustomColor) {
        String text = cs.toString();
        int len = text.length();
        if (len == 0 || !(cs instanceof Spanned)) {
            return new ShelfNote(text, baseAlignment, baseFontSizeSp, baseBold, baseColorMode, baseCustomColor,
                    null, null, null, null);
        }
        Spanned sp = (Spanned) cs;

        // 1. Bold overrides (NoteBoldSpan + external StyleSpan(BOLD))
        List<ShelfNote.BoldRange> boldList = new ArrayList<>();
        MetricAffectingSpan[] boldSpans = sp.getSpans(0, len, MetricAffectingSpan.class);
        if (boldSpans.length > 0) {
            boolean[] hasBoldOverride = new boolean[len];
            boolean[] boldValues = new boolean[len];
            for (MetricAffectingSpan span : boldSpans) {
                if ((sp.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
                boolean isBoldSpan = false;
                boolean val = false;
                if (span instanceof NoteBoldSpan) {
                    isBoldSpan = true;
                    val = ((NoteBoldSpan) span).isBold();
                } else if (span instanceof StyleSpan && (((StyleSpan) span).getStyle() & Typeface.BOLD) != 0) {
                    isBoldSpan = true;
                    val = true;
                }
                if (!isBoldSpan) continue;
                int s = Math.max(0, Math.min(len, sp.getSpanStart(span)));
                int e = Math.max(0, Math.min(len, sp.getSpanEnd(span)));
                for (int i = s; i < e; i++) {
                    hasBoldOverride[i] = true;
                    boldValues[i] = val;
                }
            }
            int runStart = -1;
            boolean runVal = false;
            for (int i = 0; i <= len; i++) {
                boolean active = (i < len) && hasBoldOverride[i];
                if (active) {
                    if (runStart < 0) {
                        runStart = i;
                        runVal = boldValues[i];
                    } else if (boldValues[i] != runVal) {
                        boldList.add(new ShelfNote.BoldRange(runStart, i, runVal));
                        runStart = i;
                        runVal = boldValues[i];
                    }
                } else if (runStart >= 0) {
                    boldList.add(new ShelfNote.BoldRange(runStart, i, runVal));
                    runStart = -1;
                }
            }
        }

        // 2. Color overrides (NoteColorSpan + external ForegroundColorSpan)
        List<ShelfNote.ColorRange> colorList = new ArrayList<>();
        ForegroundColorSpan[] colorSpans = sp.getSpans(0, len, ForegroundColorSpan.class);
        if (colorSpans.length > 0) {
            boolean[] hasColor = new boolean[len];
            int[] modes = new int[len];
            int[] colors = new int[len];
            for (ForegroundColorSpan span : colorSpans) {
                if ((sp.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
                int s = Math.max(0, Math.min(len, sp.getSpanStart(span)));
                int e = Math.max(0, Math.min(len, sp.getSpanEnd(span)));
                int mode = (span instanceof NoteColorSpan) ? ((NoteColorSpan) span).getColorMode() : ShelfNote.COLOR_CUSTOM;
                int c = (mode == ShelfNote.COLOR_CUSTOM) ? span.getForegroundColor() : 0;
                for (int i = s; i < e; i++) {
                    hasColor[i] = true;
                    modes[i] = mode;
                    colors[i] = c;
                }
            }
            int runStart = -1;
            int runMode = ShelfNote.COLOR_SECONDARY;
            int runColor = 0;
            for (int i = 0; i <= len; i++) {
                boolean active = (i < len) && hasColor[i];
                if (active) {
                    if (runStart < 0) {
                        runStart = i;
                        runMode = modes[i];
                        runColor = colors[i];
                    } else if (modes[i] != runMode || colors[i] != runColor) {
                        colorList.add(new ShelfNote.ColorRange(runStart, i, runMode, runColor));
                        runStart = i;
                        runMode = modes[i];
                        runColor = colors[i];
                    }
                } else if (runStart >= 0) {
                    colorList.add(new ShelfNote.ColorRange(runStart, i, runMode, runColor));
                    runStart = -1;
                }
            }
        }

        // 3. Size overrides
        List<ShelfNote.SizeRange> sizeList = new ArrayList<>();
        AbsoluteSizeSpan[] sizeSpans = sp.getSpans(0, len, AbsoluteSizeSpan.class);
        if (sizeSpans.length > 0) {
            boolean[] hasSize = new boolean[len];
            int[] sizes = new int[len];
            for (AbsoluteSizeSpan span : sizeSpans) {
                if ((sp.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
                if (!span.getDip()) continue;
                int s = Math.max(0, Math.min(len, sp.getSpanStart(span)));
                int e = Math.max(0, Math.min(len, sp.getSpanEnd(span)));
                int sz = ShelfNote.clampFontSizeSp(span.getSize());
                for (int i = s; i < e; i++) {
                    hasSize[i] = true;
                    sizes[i] = sz;
                }
            }
            int runStart = -1;
            int runSize = ShelfNote.DEFAULT_FONT_SIZE_SP;
            for (int i = 0; i <= len; i++) {
                boolean active = (i < len) && hasSize[i];
                if (active) {
                    if (runStart < 0) {
                        runStart = i;
                        runSize = sizes[i];
                    } else if (sizes[i] != runSize) {
                        sizeList.add(new ShelfNote.SizeRange(runStart, i, runSize));
                        runStart = i;
                        runSize = sizes[i];
                    }
                } else if (runStart >= 0) {
                    sizeList.add(new ShelfNote.SizeRange(runStart, i, runSize));
                    runStart = -1;
                }
            }
        }

        // 4. Paragraph alignment overrides
        List<ShelfNote.AlignRange> alignList = new ArrayList<>();
        AlignmentSpan[] alignSpans = sp.getSpans(0, len, AlignmentSpan.class);
        for (AlignmentSpan span : alignSpans) {
            if ((sp.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            int s = Math.max(0, Math.min(len, sp.getSpanStart(span)));
            int e = Math.max(0, Math.min(len, sp.getSpanEnd(span)));
            int align = fromLayoutAlignment(span.getAlignment());
            if (s < e && align != baseAlignment) {
                alignList.add(new ShelfNote.AlignRange(s, e, align));
            }
        }

        return new ShelfNote(
                text,
                baseAlignment,
                baseFontSizeSp,
                baseBold,
                baseColorMode,
                baseCustomColor,
                boldList,
                colorList,
                sizeList,
                alignList
        );
    }

    private static void applyBaseGravity(@NonNull TextView tv, int alignment) {
        if (alignment == ShelfNote.ALIGN_CENTER) {
            tv.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        } else if (alignment == ShelfNote.ALIGN_RIGHT) {
            tv.setGravity(Gravity.TOP | Gravity.RIGHT);
        } else {
            tv.setGravity(Gravity.TOP | Gravity.LEFT);
        }
    }

    @NonNull
    private static Layout.Alignment toLayoutAlignment(int alignment) {
        if (alignment == ShelfNote.ALIGN_CENTER) {
            return Layout.Alignment.ALIGN_CENTER;
        }
        if (alignment == ShelfNote.ALIGN_RIGHT) {
            return Layout.Alignment.ALIGN_OPPOSITE;
        }
        return Layout.Alignment.ALIGN_NORMAL;
    }

    private static int fromLayoutAlignment(@Nullable Layout.Alignment alignment) {
        if (alignment == Layout.Alignment.ALIGN_CENTER) {
            return ShelfNote.ALIGN_CENTER;
        }
        if (alignment == Layout.Alignment.ALIGN_OPPOSITE) {
            return ShelfNote.ALIGN_RIGHT;
        }
        return ShelfNote.ALIGN_LEFT;
    }

    private static boolean isRangeAllBold(@NonNull Editable ed, int s, int e, boolean baseBold) {
        if (s >= e) return baseBold;
        boolean[] state = new boolean[e - s];
        Arrays.fill(state, baseBold);
        MetricAffectingSpan[] spans = ed.getSpans(s, e, MetricAffectingSpan.class);
        for (MetricAffectingSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            boolean isBoldSpan = false;
            boolean val = false;
            if (span instanceof NoteBoldSpan) {
                isBoldSpan = true;
                val = ((NoteBoldSpan) span).isBold();
            } else if (span instanceof StyleSpan && (((StyleSpan) span).getStyle() & Typeface.BOLD) != 0) {
                isBoldSpan = true;
                val = true;
            }
            if (!isBoldSpan) continue;
            int start = Math.max(s, ed.getSpanStart(span));
            int end = Math.min(e, ed.getSpanEnd(span));
            for (int i = start; i < end; i++) {
                state[i - s] = val;
            }
        }
        for (boolean b : state) {
            if (!b) return false;
        }
        return true;
    }

    private static final class ColorQueryResult {
        final boolean mixed;
        final int mode;
        final int customColor;

        ColorQueryResult(boolean mixed, int mode, int customColor) {
            this.mixed = mixed;
            this.mode = mode;
            this.customColor = customColor;
        }
    }

    @NonNull
    private static ColorQueryResult queryUniformColorAtRange(@NonNull Editable ed,
                                                             int s,
                                                             int e,
                                                             int baseColorMode,
                                                             int baseCustomColor) {
        if (s >= e) {
            return new ColorQueryResult(false, baseColorMode, baseCustomColor);
        }
        int len = e - s;
        int[] modes = new int[len];
        int[] colors = new int[len];
        Arrays.fill(modes, baseColorMode);
        Arrays.fill(colors, baseCustomColor);

        ForegroundColorSpan[] spans = ed.getSpans(s, e, ForegroundColorSpan.class);
        for (ForegroundColorSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            int start = Math.max(s, ed.getSpanStart(span));
            int end = Math.min(e, ed.getSpanEnd(span));
            int mode = (span instanceof NoteColorSpan) ? ((NoteColorSpan) span).getColorMode() : ShelfNote.COLOR_CUSTOM;
            int c = (mode == ShelfNote.COLOR_CUSTOM) ? span.getForegroundColor() : 0;
            for (int i = start; i < end; i++) {
                modes[i - s] = mode;
                colors[i - s] = c;
            }
        }
        int firstMode = modes[0];
        int firstColor = colors[0];
        for (int i = 1; i < len; i++) {
            if (modes[i] != firstMode || (firstMode == ShelfNote.COLOR_CUSTOM && colors[i] != firstColor)) {
                return new ColorQueryResult(true, baseColorMode, baseCustomColor);
            }
        }
        return new ColorQueryResult(false, firstMode, firstColor);
    }

    @Nullable
    private static Integer queryUniformSizeAtRange(@NonNull Editable ed, int s, int e, int baseSizeSp) {
        if (s >= e) return baseSizeSp;
        int len = e - s;
        int[] sizes = new int[len];
        Arrays.fill(sizes, baseSizeSp);
        AbsoluteSizeSpan[] spans = ed.getSpans(s, e, AbsoluteSizeSpan.class);
        for (AbsoluteSizeSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            if (!span.getDip()) continue;
            int start = Math.max(s, ed.getSpanStart(span));
            int end = Math.min(e, ed.getSpanEnd(span));
            int sz = ShelfNote.clampFontSizeSp(span.getSize());
            for (int i = start; i < end; i++) {
                sizes[i - s] = sz;
            }
        }
        int first = sizes[0];
        for (int i = 1; i < len; i++) {
            if (sizes[i] != first) {
                return null;
            }
        }
        return first;
    }

    private static int getAlignmentAtPosition(@NonNull Editable ed, int pos, int baseAlignment) {
        int clamped = Math.max(0, Math.min(ed.length(), pos));
        AlignmentSpan[] spans = ed.getSpans(clamped, clamped, AlignmentSpan.class);
        for (int i = spans.length - 1; i >= 0; i--) {
            if ((ed.getSpanFlags(spans[i]) & Spanned.SPAN_COMPOSING) != 0) continue;
            return fromLayoutAlignment(spans[i].getAlignment());
        }
        return baseAlignment;
    }

    private static void setRangeBoldOverride(@NonNull Editable ed, int s, int e, boolean bold, boolean removeOnly) {
        if (s >= e) return;
        MetricAffectingSpan[] spans = ed.getSpans(s, e, MetricAffectingSpan.class);
        for (MetricAffectingSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            if (span instanceof NoteBoldSpan) {
                boolean oldBold = ((NoteBoldSpan) span).isBold();
                int spanStart = ed.getSpanStart(span);
                int spanEnd = ed.getSpanEnd(span);
                ed.removeSpan(span);
                if (spanStart < s) {
                    ed.setSpan(new NoteBoldSpan(oldBold), spanStart, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (spanEnd > e) {
                    ed.setSpan(new NoteBoldSpan(oldBold), e, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            } else if (span instanceof StyleSpan && (((StyleSpan) span).getStyle() & Typeface.BOLD) != 0) {
                int style = ((StyleSpan) span).getStyle();
                int spanStart = ed.getSpanStart(span);
                int spanEnd = ed.getSpanEnd(span);
                ed.removeSpan(span);
                if (spanStart < s) {
                    ed.setSpan(new StyleSpan(style), spanStart, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (spanEnd > e) {
                    ed.setSpan(new StyleSpan(style), e, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if ((style & Typeface.ITALIC) != 0) {
                    int midStart = Math.max(spanStart, s);
                    int midEnd = Math.min(spanEnd, e);
                    if (midStart < midEnd) {
                        ed.setSpan(new StyleSpan(Typeface.ITALIC), midStart, midEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            }
        }
        if (!removeOnly) {
            ed.setSpan(new NoteBoldSpan(bold), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static void setRangeColor(@NonNull Editable ed,
                                      int s,
                                      int e,
                                      int colorMode,
                                      int resolvedColor,
                                      boolean removeOnly) {
        if (s >= e) return;
        ForegroundColorSpan[] spans = ed.getSpans(s, e, ForegroundColorSpan.class);
        for (ForegroundColorSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            int spanStart = ed.getSpanStart(span);
            int spanEnd = ed.getSpanEnd(span);
            int oldMode = (span instanceof NoteColorSpan) ? ((NoteColorSpan) span).getColorMode() : ShelfNote.COLOR_CUSTOM;
            int oldColor = span.getForegroundColor();
            ed.removeSpan(span);
            if (spanStart < s) {
                ed.setSpan(new NoteColorSpan(oldMode, oldColor), spanStart, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (spanEnd > e) {
                ed.setSpan(new NoteColorSpan(oldMode, oldColor), e, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (!removeOnly) {
            ed.setSpan(new NoteColorSpan(colorMode, resolvedColor), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static void setRangeSizeSp(@NonNull Editable ed, int s, int e, @Nullable Integer sizeSp) {
        if (s >= e) return;
        AbsoluteSizeSpan[] spans = ed.getSpans(s, e, AbsoluteSizeSpan.class);
        for (AbsoluteSizeSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            if (!span.getDip()) continue;
            int spanStart = ed.getSpanStart(span);
            int spanEnd = ed.getSpanEnd(span);
            int oldSize = span.getSize();
            ed.removeSpan(span);
            if (spanStart < s) {
                ed.setSpan(new AbsoluteSizeSpan(oldSize, true), spanStart, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (spanEnd > e) {
                ed.setSpan(new AbsoluteSizeSpan(oldSize, true), e, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (sizeSp != null) {
            ed.setSpan(new AbsoluteSizeSpan(sizeSp, true), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static void removeAllNonComposingAlignSpans(@NonNull Editable ed) {
        AlignmentSpan[] spans = ed.getSpans(0, ed.length(), AlignmentSpan.class);
        for (AlignmentSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) == 0) {
                ed.removeSpan(span);
            }
        }
    }

    private static void setParagraphRangeAlignment(@NonNull Editable ed,
                                                   int paraStart,
                                                   int paraEnd,
                                                   int alignment,
                                                   int baseAlignment) {
        int len = ed.length();
        if (paraStart >= paraEnd || paraStart < 0 || paraEnd > len) {
            return;
        }
        AlignmentSpan[] spans = ed.getSpans(paraStart, paraEnd, AlignmentSpan.class);
        for (AlignmentSpan span : spans) {
            if ((ed.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) continue;
            int spanStart = ed.getSpanStart(span);
            int spanEnd = ed.getSpanEnd(span);
            Layout.Alignment oldAlign = span.getAlignment();
            ed.removeSpan(span);
            if (spanStart < paraStart && isValidParagraphBoundary(ed, spanStart, paraStart)) {
                ed.setSpan(new AlignmentSpan.Standard(oldAlign), spanStart, paraStart, Spanned.SPAN_PARAGRAPH);
            }
            if (spanEnd > paraEnd && isValidParagraphBoundary(ed, paraEnd, spanEnd)) {
                ed.setSpan(new AlignmentSpan.Standard(oldAlign), paraEnd, spanEnd, Spanned.SPAN_PARAGRAPH);
            }
        }
        if (alignment != baseAlignment && isValidParagraphBoundary(ed, paraStart, paraEnd)) {
            ed.setSpan(new AlignmentSpan.Standard(toLayoutAlignment(alignment)), paraStart, paraEnd, Spanned.SPAN_PARAGRAPH);
        }
    }

    private static boolean isValidParagraphBoundary(@NonNull CharSequence cs, int start, int end) {
        int len = cs.length();
        if (start < 0 || end > len || start >= end) {
            return false;
        }
        boolean validStart = (start == 0 || cs.charAt(start - 1) == '\n');
        boolean validEnd = (end == len || cs.charAt(end - 1) == '\n');
        return validStart && validEnd;
    }

    private static int findParagraphStart(@NonNull CharSequence cs, int index) {
        int i = Math.max(0, Math.min(cs.length(), index));
        while (i > 0 && cs.charAt(i - 1) != '\n') {
            i--;
        }
        return i;
    }

    private static int findParagraphEnd(@NonNull CharSequence cs, int index) {
        int len = cs.length();
        int i = Math.max(0, Math.min(len, index));
        if (i > 0 && cs.charAt(i - 1) == '\n') {
            return i;
        }
        while (i < len && cs.charAt(i) != '\n') {
            i++;
        }
        if (i < len && cs.charAt(i) == '\n') {
            i++;
        }
        return i;
    }
}
