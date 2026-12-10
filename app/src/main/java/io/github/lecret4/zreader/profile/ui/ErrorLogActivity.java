package io.github.lecret4.zreader.profile.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.log.ErrorLogEntry;
import io.github.lecret4.zreader.log.ErrorLogManager;
import io.github.lecret4.zreader.profile.adapter.ErrorLogAdapter;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 运行期错误日志页面（仅显示本次运行开启记录后收集到的翻译、网络及其它异常）。
 */
public class ErrorLogActivity extends BaseActivity implements Themable {

    private ErrorLogManager errorLogManager;

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private TextView tvStats;
    private ImageButton btnCopyAll;
    private ImageButton btnClearAll;
    private View dividerToolbar;

    private MaterialCardView cardSwitch;
    private TextView tvSwitchTitle;
    private TextView tvSwitchDesc;
    private SwitchMaterial switchEnabled;

    private TextView chipAll;
    private TextView chipTranslation;
    private TextView chipNetwork;
    private TextView chipOther;

    private RecyclerView rvErrorLogs;
    private ErrorLogAdapter adapter;
    private View layoutEmpty;
    private ImageView ivEmptyIcon;
    private TextView tvEmptyTitle;
    private TextView tvEmptyDesc;

    @Nullable
    private ErrorLogEntry.Category selectedFilter = null;
    @Nullable
    private ThemePalette currentPalette;
    private boolean suppressSwitchCallback = false;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ErrorLogManager.Listener logListener = () ->
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshUi();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_error_log);

        errorLogManager = ErrorLogManager.getInstance();

        initViews();
        setupRecyclerView();
        setupListeners();

        errorLogManager.addListener(logListener);
        ThemeManager.getInstance(this).register(this);
        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    @Override
    protected void onDestroy() {
        errorLogManager.removeListener(logListener);
        ThemeManager.getInstance(this).unregister(this);
        super.onDestroy();
    }

    private void initViews() {
        rootView = findViewById(R.id.page_error_log_root);
        toolbarContainer = findViewById(R.id.toolbar_error_log_container);
        btnBack = findViewById(R.id.btn_error_log_back);
        tvPageTitle = findViewById(R.id.tv_error_log_page_title);
        tvStats = findViewById(R.id.tv_error_log_stats);
        btnCopyAll = findViewById(R.id.btn_error_log_copy_all);
        btnClearAll = findViewById(R.id.btn_error_log_clear_all);
        dividerToolbar = findViewById(R.id.divider_error_log_toolbar);

        cardSwitch = findViewById(R.id.card_error_log_switch);
        tvSwitchTitle = findViewById(R.id.tv_error_log_switch_title);
        tvSwitchDesc = findViewById(R.id.tv_error_log_switch_desc);
        switchEnabled = findViewById(R.id.switch_error_log_enabled);

        chipAll = findViewById(R.id.chip_filter_all);
        chipTranslation = findViewById(R.id.chip_filter_translation);
        chipNetwork = findViewById(R.id.chip_filter_network);
        chipOther = findViewById(R.id.chip_filter_other);

        rvErrorLogs = findViewById(R.id.rv_error_logs);
        layoutEmpty = findViewById(R.id.layout_error_log_empty);
        ivEmptyIcon = findViewById(R.id.iv_error_log_empty_icon);
        tvEmptyTitle = findViewById(R.id.tv_error_log_empty_title);
        tvEmptyDesc = findViewById(R.id.tv_error_log_empty_desc);
    }

    private void setupRecyclerView() {
        rvErrorLogs.setLayoutManager(new LinearLayoutManager(this));
        rvErrorLogs.setItemAnimator(null);
        adapter = new ErrorLogAdapter();
        adapter.setCopyClickListener(entry -> copyTextToClipboard(
                entry.formatForClipboard(this),
                getString(R.string.error_log_copied_single)));
        rvErrorLogs.setAdapter(adapter);
    }

    private void setupListeners() {
        if (btnBack != null) {
            TouchEffectHelper.attach(btnBack, TouchEffectHelper.SCALE_BUTTON, v -> finish());
        }
        if (btnCopyAll != null) {
            TouchEffectHelper.attach(btnCopyAll, TouchEffectHelper.SCALE_BUTTON, v -> {
                String text = errorLogManager.formatAllForClipboard(this);
                if (text.isEmpty()) {
                    Toast.makeText(this, R.string.error_log_copy_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                copyTextToClipboard(text, getString(R.string.error_log_copied_all));
            });
        }
        if (btnClearAll != null) {
            TouchEffectHelper.attach(btnClearAll, TouchEffectHelper.SCALE_BUTTON, v -> {
                if (errorLogManager.getEntryCount() == 0) {
                    Toast.makeText(this, R.string.error_log_clear_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                new ZReaderConfirmDialog.Builder(this)
                        .setThemePalette(currentPalette)
                        .setTitle(getString(R.string.error_log_clear_title))
                        .setMessage(getString(R.string.error_log_clear_msg))
                        .setDangerous(true)
                        .setPositiveButton(getString(R.string.common_clear), dialog -> {
                            errorLogManager.clear();
                            Toast.makeText(this, R.string.error_log_cleared_toast, Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton(getString(R.string.common_cancel), null)
                        .show();
            });
        }
        if (switchEnabled != null) {
            switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (suppressSwitchCallback) return;
                errorLogManager.setEnabled(isChecked);
                refreshUi();
            });
        }
        if (cardSwitch != null && switchEnabled != null) {
            TouchEffectHelper.attachCard(cardSwitch, v -> switchEnabled.toggle());
        }

        setupFilterChip(chipAll, null);
        setupFilterChip(chipTranslation, ErrorLogEntry.Category.TRANSLATION);
        setupFilterChip(chipNetwork, ErrorLogEntry.Category.NETWORK);
        setupFilterChip(chipOther, ErrorLogEntry.Category.OTHER);
    }

    private void setupFilterChip(@Nullable TextView chip, @Nullable ErrorLogEntry.Category filterCategory) {
        if (chip == null) return;
        TouchEffectHelper.attachTile(chip, v -> {
            if (selectedFilter == filterCategory) return;
            selectedFilter = filterCategory;
            refreshUi();
        });
    }

    private void refreshUi() {
        boolean isEnabled = errorLogManager.isEnabled();
        if (switchEnabled != null && switchEnabled.isChecked() != isEnabled) {
            suppressSwitchCallback = true;
            switchEnabled.setChecked(isEnabled);
            suppressSwitchCallback = false;
        }

        List<ErrorLogEntry> allEntries = errorLogManager.getEntriesSnapshot();
        List<ErrorLogEntry> filtered = filterEntries(allEntries, selectedFilter);
        adapter.setItems(filtered);

        if (tvStats != null) {
            int entryCount = allEntries.size();
            tvStats.setText(getResources().getQuantityString(
                    R.plurals.error_log_stats,
                    entryCount,
                    entryCount,
                    errorLogManager.getCurrentTotalChars(),
                    errorLogManager.getMaxTotalChars()
            ));
        }

        boolean hasAnyLogs = !allEntries.isEmpty();
        if (btnCopyAll != null) {
            btnCopyAll.setAlpha(hasAnyLogs ? 1.0f : 0.4f);
        }
        if (btnClearAll != null) {
            btnClearAll.setAlpha(hasAnyLogs ? 1.0f : 0.4f);
        }

        boolean isEmpty = filtered.isEmpty();
        if (rvErrorLogs != null) {
            rvErrorLogs.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }
        if (layoutEmpty != null) {
            layoutEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        }
        if (tvEmptyTitle != null && tvEmptyDesc != null) {
            if (!isEnabled && allEntries.isEmpty()) {
                tvEmptyTitle.setText(R.string.error_log_empty_disabled_title);
                tvEmptyDesc.setText(R.string.error_log_empty_disabled_desc);
            } else if (selectedFilter != null && hasAnyLogs) {
                tvEmptyTitle.setText(R.string.error_log_empty_category_title);
                tvEmptyDesc.setText(getString(R.string.error_log_empty_category_desc, selectedFilter.getDisplayName(this)));
            } else {
                tvEmptyTitle.setText(R.string.error_log_empty_default_title);
                tvEmptyDesc.setText(R.string.error_log_empty_default_desc);
            }
        }

        updateFilterChipTheme();
    }

    @NonNull
    private static List<ErrorLogEntry> filterEntries(@NonNull List<ErrorLogEntry> source,
                                                     @Nullable ErrorLogEntry.Category filter) {
        if (filter == null) {
            return source;
        }
        List<ErrorLogEntry> out = new ArrayList<>();
        for (ErrorLogEntry entry : source) {
            if (entry.category == filter) {
                out.add(entry);
            }
        }
        return out;
    }

    private void copyTextToClipboard(@NonNull String text, @NonNull String toastMsg) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("ZReaderErrorLog", text));
            Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show();
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);
        ThemeBinder.bindBackground(palette.primaryBg, rootView);
        ThemeBinder.bindBackground(palette.barBg, toolbarContainer);
        ThemeBinder.bindImageButtonTint(palette.primaryText, btnBack, btnCopyAll, btnClearAll);
        ThemeBinder.bindTextColor(palette.primaryText, tvPageTitle, tvSwitchTitle);
        ThemeBinder.bindTextColor(palette.textSecondary, tvStats, tvSwitchDesc);
        ThemeBinder.bindDivider(palette.divider, dividerToolbar);
        ThemeBinder.bindCard(cardSwitch, palette.cardBg, palette.divider);
        ThemeBinder.bindSwitch(switchEnabled, palette.accent);

        if (ivEmptyIcon != null) {
            ivEmptyIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        ThemeBinder.bindTextColor(palette.textSecondary, tvEmptyTitle);
        ThemeBinder.bindTextColor(palette.textMuted, tvEmptyDesc);

        updateFilterChipTheme();
        adapter.setPalette(palette);
    }

    private void updateFilterChipTheme() {
        ThemePalette p = (currentPalette != null) ? currentPalette : ThemePalette.getDefaultApp();
        float density = getResources().getDisplayMetrics().density;
        bindChipTheme(chipAll, selectedFilter == null, p, density);
        bindChipTheme(chipTranslation, selectedFilter == ErrorLogEntry.Category.TRANSLATION, p, density);
        bindChipTheme(chipNetwork, selectedFilter == ErrorLogEntry.Category.NETWORK, p, density);
        bindChipTheme(chipOther, selectedFilter == ErrorLogEntry.Category.OTHER, p, density);
    }

    private static void bindChipTheme(@Nullable TextView chip,
                                      boolean selected,
                                      @NonNull ThemePalette p,
                                      float density) {
        if (chip == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * density);
        if (selected) {
            bg.setColor(p.accent);
            chip.setTextColor(ThemePalette.getContrastTextColor(p.accent));
        } else {
            bg.setColor(p.surfaceBg);
            bg.setStroke(Math.max(1, Math.round(1f * density)), p.divider);
            chip.setTextColor(p.textSecondary);
        }
        chip.setBackground(bg);
    }
}
