package io.github.lecret4.zreader.settings.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import com.google.android.material.textfield.TextInputEditText;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.Objects;

/**
 * 翻译提示词编辑页面 (TranslationPromptActivity)
 * 职责：
 * 支持翻译提示词模板与批量追加模板的自定义编辑，支持 {to} 占位符指代目标语言，
 * 并提供实时效果预览与一键恢复默认模板功能。
 */
public class TranslationPromptActivity extends BaseActivity implements io.github.lecret4.zreader.theme.Themable {

    public static final String EXTRA_CURRENT_PROMPT = "extra_current_prompt";
    public static final String EXTRA_CURRENT_BATCH_PROMPT = "extra_current_batch_prompt";
    public static final String EXTRA_CURRENT_RETAIN_STYLES_PROMPT = "extra_current_retain_styles_prompt";
    public static final String EXTRA_TARGET_LANG = "extra_target_lang";
    public static final String EXTRA_SCOPE = "extra_scope";
    public static final String EXTRA_SHELF_ID = "extra_shelf_id";
    public static final String EXTRA_BOOK_ID = "extra_book_id";
    public static final String EXTRA_RESULT_PROMPT = "extra_result_prompt";
    public static final String EXTRA_RESULT_BATCH_PROMPT = "extra_result_batch_prompt";
    public static final String EXTRA_RESULT_RETAIN_STYLES_PROMPT = "extra_result_retain_styles_prompt";

    private String targetLang = "";
    private String initialPrompt = "";
    private String initialBatchPrompt = "";
    private String initialRetainStylesPrompt = "";

    private TextInputEditText etPromptContent;
    private TextInputEditText etPromptBatchContent;
    private TextInputEditText etPromptRetainStylesContent;
    private TextView tvLivePreview;
    private TextView tvBatchPreview;
    private TextView tvRetainStylesPreview;
    private TextView tvTargetLangBadge;
    private TextView tvBatchEditLabel;
    private TextView tvRetainStylesEditLabel;
    private MaterialButton btnReset;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_translation_prompt);

        initIntentData();
        initViews();
        setupListeners();
        updatePreview();
        setResult(RESULT_CANCELED);
        io.github.lecret4.zreader.theme.ThemeManager.getInstance(this).register(this);
    }

    private void initIntentData() {
        Intent intent = getIntent();
        SettingManager sm = AppServices.getSettingManager();
        SettingScope scope = SettingScope.GLOBAL;
        String shelfId = null;
        String bookId = null;
        String rawTargetLang = null;

        if (intent != null) {
            String scopeName = intent.getStringExtra(EXTRA_SCOPE);
            if (scopeName != null) {
                try {
                    scope = SettingScope.valueOf(scopeName);
                } catch (IllegalArgumentException ignored) {}
            }
            shelfId = intent.getStringExtra(EXTRA_SHELF_ID);
            bookId = intent.getStringExtra(EXTRA_BOOK_ID);
            rawTargetLang = intent.getStringExtra(EXTRA_TARGET_LANG);
            initialPrompt = intent.getStringExtra(EXTRA_CURRENT_PROMPT);
            initialBatchPrompt = intent.getStringExtra(EXTRA_CURRENT_BATCH_PROMPT);
            initialRetainStylesPrompt = intent.getStringExtra(EXTRA_CURRENT_RETAIN_STYLES_PROMPT);
        }

        SettingContext settingContext = SettingContext.of(scope, shelfId, bookId);
        if (rawTargetLang == null || rawTargetLang.trim().isEmpty()) {
            Object effectiveTarget = (sm != null)
                    ? sm.get(SettingKey.TRANS_TARGET_LANG, settingContext)
                    : null;
            rawTargetLang = (effectiveTarget != null)
                    ? effectiveTarget.toString()
                    : SettingDefinitions.getByKey(SettingKey.TRANS_TARGET_LANG, String.class).getDefaultValue();
        }
        targetLang = TranslationUtils.getLanguageDisplayName(this, rawTargetLang);

        if (initialPrompt == null) {
            initialPrompt = resolveInitialValue(sm, SettingKey.TRANS_PROMPT, settingContext, getDefaultPrompt(this));
        }
        if (initialBatchPrompt == null) {
            initialBatchPrompt = resolveInitialValue(sm, SettingKey.TRANS_PROMPT_BATCH_APPEND, settingContext, getDefaultBatchPrompt(this));
        }
        if (initialRetainStylesPrompt == null) {
            initialRetainStylesPrompt = resolveInitialValue(sm, SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND, settingContext, getDefaultRetainStylesPrompt(this));
        }
    }

    private static String resolveInitialValue(@Nullable SettingManager sm, SettingKey key, SettingContext ctx, String fallback) {
        Object val = (sm != null) ? sm.get(key, ctx) : null;
        return (val != null) ? val.toString() : fallback;
    }

    private void initViews() {
        Toolbar toolbar = findViewById(R.id.toolbar_prompt);
        toolbar.setTitle(R.string.prompt_edit_title);
        toolbar.setNavigationOnClickListener(v -> finish());

        tvTargetLangBadge = findViewById(R.id.tv_prompt_target_lang_badge);
        tvTargetLangBadge.setText(getString(R.string.prompt_edit_target_lang_badge, targetLang));

        tvLivePreview = findViewById(R.id.tv_prompt_live_preview);
        tvBatchPreview = findViewById(R.id.tv_prompt_batch_preview);
        tvRetainStylesPreview = findViewById(R.id.tv_prompt_retain_styles_preview);
        etPromptContent = findViewById(R.id.et_prompt_content);
        etPromptBatchContent = findViewById(R.id.et_prompt_batch_content);
        etPromptRetainStylesContent = findViewById(R.id.et_prompt_retain_styles_content);
        tvBatchEditLabel = findViewById(R.id.tv_prompt_batch_edit_label);
        tvRetainStylesEditLabel = findViewById(R.id.tv_prompt_retain_styles_edit_label);
        btnReset = findViewById(R.id.btn_reset_prompt);

        etPromptContent.setText(initialPrompt);
        if (etPromptContent.getText() != null) {
            etPromptContent.setSelection(etPromptContent.getText().length());
        }

        etPromptBatchContent.setText(initialBatchPrompt);
        if (etPromptBatchContent.getText() != null) {
            etPromptBatchContent.setSelection(etPromptBatchContent.getText().length());
        }

        etPromptRetainStylesContent.setText(initialRetainStylesPrompt);
        if (etPromptRetainStylesContent.getText() != null) {
            etPromptRetainStylesContent.setSelection(etPromptRetainStylesContent.getText().length());
        }
    }

    private void setupListeners() {
        TextWatcher previewWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void afterTextChanged(Editable s) {
                updatePreview();
                applyResult();
            }
        };

        etPromptContent.addTextChangedListener(previewWatcher);
        etPromptBatchContent.addTextChangedListener(previewWatcher);
        etPromptRetainStylesContent.addTextChangedListener(previewWatcher);

        btnReset.setOnClickListener(v -> {
            new ZReaderConfirmDialog.Builder(this)
                    .setTitle(R.string.prompt_edit_reset_dialog_title)
                    .setMessage(R.string.prompt_edit_reset_confirm)
                    .setDangerous(true)
                    .setPositiveButton(R.string.common_reset, dialog -> {
                        etPromptContent.setText(getDefaultPrompt(this));
                        etPromptBatchContent.setText(getDefaultBatchPrompt(this));
                        etPromptRetainStylesContent.setText(getDefaultRetainStylesPrompt(this));
                        if (etPromptContent.getText() != null) {
                            etPromptContent.setSelection(etPromptContent.getText().length());
                        }
                        Toast.makeText(this, R.string.prompt_edit_reset_success, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(R.string.common_cancel, null)
                    .show();
        });
    }

    private void updatePreview() {
        updateSectionPreview(etPromptContent, tvLivePreview, getString(R.string.prompt_preview_empty_base));
        updateSectionPreview(etPromptBatchContent, tvBatchPreview, getString(R.string.prompt_preview_empty_batch));
        updateSectionPreview(etPromptRetainStylesContent, tvRetainStylesPreview, getString(R.string.prompt_preview_empty_retain_styles));
    }

    private void updateSectionPreview(@Nullable TextInputEditText input, @Nullable TextView preview, String emptyHint) {
        if (preview == null) return;
        String text = readInputText(input);
        preview.setText(text.trim().isEmpty() ? emptyHint : text.replace("{to}", targetLang));
    }

    private static String readInputText(@Nullable TextInputEditText input) {
        return (input != null && input.getText() != null) ? input.getText().toString() : "";
    }

    private void applyResult() {
        String content = readInputText(etPromptContent);
        String batchContent = readInputText(etPromptBatchContent);
        String retainStylesContent = readInputText(etPromptRetainStylesContent);

        boolean promptChanged = !Objects.equals(content, initialPrompt);
        boolean batchChanged = !Objects.equals(batchContent, initialBatchPrompt);
        boolean retainStylesChanged = !Objects.equals(retainStylesContent, initialRetainStylesPrompt);
        if (!promptChanged && !batchChanged && !retainStylesChanged) {
            setResult(RESULT_CANCELED);
            return;
        }

        Intent data = new Intent();
        if (promptChanged) {
            data.putExtra(EXTRA_RESULT_PROMPT, content);
        }
        if (batchChanged) {
            data.putExtra(EXTRA_RESULT_BATCH_PROMPT, batchContent);
        }
        if (retainStylesChanged) {
            data.putExtra(EXTRA_RESULT_RETAIN_STYLES_PROMPT, retainStylesContent);
        }
        setResult(RESULT_OK, data);
    }

    @Override
    public void finish() {
        applyResult();
        super.finish();
    }

    public static String getDefaultPrompt(@Nullable android.content.Context context) {
        return resolveDefaultPromptValue(context, SettingKey.TRANS_PROMPT, R.string.prompt_default_base);
    }

    public static String getDefaultBatchPrompt(@Nullable android.content.Context context) {
        return resolveDefaultPromptValue(context, SettingKey.TRANS_PROMPT_BATCH_APPEND, R.string.prompt_default_batch_append);
    }

    public static String getDefaultRetainStylesPrompt(@Nullable android.content.Context context) {
        return resolveDefaultPromptValue(context, SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND, R.string.prompt_default_retain_styles_append);
    }

    private static String resolveDefaultPromptValue(@Nullable android.content.Context context,
                                                    SettingKey key,
                                                    @androidx.annotation.StringRes int fallbackRes) {
        String def = SettingDefinitions.getByKey(key, String.class).getDefaultValue();
        if (def != null) {
            return def;
        }
        android.content.Context ctx = (context != null) ? context : AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(fallbackRes) : "";
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.github.lecret4.zreader.theme.ThemeManager.getInstance(this).unregister(this);
    }

    
    @androidx.annotation.NonNull
    @Override
    public io.github.lecret4.zreader.theme.ThemeScope getThemeScope() {
        return io.github.lecret4.zreader.theme.ThemeScope.app();
    }

    @Override
    public void applyTheme(@androidx.annotation.NonNull io.github.lecret4.zreader.theme.ThemePalette palette) {
        io.github.lecret4.zreader.theme.ThemeBinder.bindSystemBars(this, palette);
        android.view.View root = findViewById(R.id.prompt_root_layout);
        if (root != null) root.setBackgroundColor(palette.primaryBg);

        Toolbar toolbar = findViewById(R.id.toolbar_prompt);
        if (toolbar != null) {
            toolbar.setBackgroundColor(palette.barBg);
            toolbar.setTitleTextColor(palette.primaryText);
            if (toolbar.getNavigationIcon() != null) {
                toolbar.getNavigationIcon().setTint(palette.primaryText);
            }
        }

        io.github.lecret4.zreader.theme.ThemeBinder.bindCard((com.google.android.material.card.MaterialCardView) findViewById(R.id.card_prompt_preview), palette.cardBg, palette.divider);
        io.github.lecret4.zreader.theme.ThemeBinder.bindCard((com.google.android.material.card.MaterialCardView) findViewById(R.id.card_prompt_edit), palette.cardBg, palette.divider);

        com.google.android.material.card.MaterialCardView tipCard = findViewById(R.id.card_prompt_tips);
        if (tipCard != null) {
            tipCard.setCardBackgroundColor(palette.surfaceBg);
            tipCard.setStrokeColor(palette.divider);
        }

        if (tvTargetLangBadge != null) tvTargetLangBadge.setTextColor(palette.accent);
        android.widget.TextView tvInstruction = findViewById(R.id.tv_prompt_instruction);
        if (tvInstruction != null) tvInstruction.setTextColor(palette.textSecondary);

        if (tvLivePreview != null) {
            tvLivePreview.setBackgroundColor(palette.surfaceBg);
            tvLivePreview.setTextColor(palette.primaryText);
        }
        if (tvBatchPreview != null) {
            tvBatchPreview.setBackgroundColor(palette.surfaceBg);
            tvBatchPreview.setTextColor(palette.primaryText);
        }
        if (tvRetainStylesPreview != null) {
            tvRetainStylesPreview.setBackgroundColor(palette.surfaceBg);
            tvRetainStylesPreview.setTextColor(palette.primaryText);
        }

        android.widget.TextView tvLabel = findViewById(R.id.tv_prompt_edit_label);
        if (tvLabel != null) tvLabel.setTextColor(palette.primaryText);
        if (tvBatchEditLabel != null) tvBatchEditLabel.setTextColor(palette.primaryText);
        if (tvRetainStylesEditLabel != null) tvRetainStylesEditLabel.setTextColor(palette.primaryText);

        if (etPromptContent != null) {
            etPromptContent.setTextColor(palette.primaryText);
            etPromptContent.setHintTextColor(palette.textMuted);
        }
        if (etPromptBatchContent != null) {
            etPromptBatchContent.setTextColor(palette.primaryText);
            etPromptBatchContent.setHintTextColor(palette.textMuted);
        }
        if (etPromptRetainStylesContent != null) {
            etPromptRetainStylesContent.setTextColor(palette.primaryText);
            etPromptRetainStylesContent.setHintTextColor(palette.textMuted);
        }
    }

}
