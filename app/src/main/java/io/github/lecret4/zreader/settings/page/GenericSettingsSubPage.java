package io.github.lecret4.zreader.settings.page;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.AppBrightnessHelper;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.ViewGroup;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.EffectPreviewViewTemplate;
import io.github.lecret4.zreader.settings.helper.AppLanguageHelper;
import io.github.lecret4.zreader.settings.helper.SettingGroupSectionController;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用设置二级页面控制器 (GenericSettingsSubPage)
 * <p>
 * 彻底践行 Schema-Driven 架构复用：
 * 1. 唯一且通用的二级设置页面，由传入的 SettingsCategory 动态决定呈现内容；
 * 2. 依据各分类包含的 Group，从 SettingDefinitions.getByGroup(group) 动态加载设置项并构建视图；
 * 3. 依赖 SettingDefinition.supportsScope() 自动响应生效范围可见性，杜绝任何硬编码；
 * 4. 完美融合正文实时效果预览、置顶图钉交互与全量 ThemePalette 主题切换。
 */
public class GenericSettingsSubPage implements Themable {

    public interface OnSettingsChangeListener {
        void onSettingChanged();
    }

    private final Activity activity;
    private final View rootView;
    private final MaterialCardView cardPreviewBox;
    private final SettingScopeCoordinator scopeCoordinator;
    private final SettingManager settingsManager;
    private final ActivityResultLauncher<Intent> promptLauncher;
    @Nullable
    private final SettingGroupSectionController.FileImportRequestHandler fileImportHandler;
    private final OnSettingsChangeListener changeListener;

    private NestedScrollView scrollView;
    private View cardPreviewWrapper;
    private FrameLayout layoutPreviewSlot;
    private MaterialButton btnPinPreview;
    private MaterialButton btnPinIconOnly;
    private ImageView ivPreviewBgImage;
    private View viewPreviewBgOverlay;
    private TextView tvPreviewContent;
    private LinearLayout layoutCardsContainer;
    private TextView btnResetAllSettings;

    private SettingsCategory currentCategory;
    private final List<SettingGroupSectionController> controllers = new ArrayList<>();
    private final List<MaterialCardView> generatedCards = new ArrayList<>();
    private SettingGroupSectionController previewSectionController;

    private static class CategoryCacheEntry {
        final List<View> cardViews = new ArrayList<>();
        final List<SettingGroupSectionController> controllers = new ArrayList<>();
        ThemePalette appliedPalette;

        CategoryCacheEntry(List<View> cardViews, List<SettingGroupSectionController> controllers, ThemePalette appliedPalette) {
            this.cardViews.addAll(cardViews);
            this.controllers.addAll(controllers);
            this.appliedPalette = appliedPalette;
        }
    }

    private static final SettingsCategory[] PREWARM_ORDER = {
            SettingsCategory.AI_CONFIG,
            SettingsCategory.TEXT_DISPLAY,
            SettingsCategory.TRANS_DISPLAY_STYLE,
            SettingsCategory.SYSTEM,
            SettingsCategory.APP_CACHE
    };

    private final java.util.Map<SettingsCategory, CategoryCacheEntry> categoryCache = new java.util.EnumMap<>(SettingsCategory.class);
    private int prewarmCatIndex = 0;
    private int prewarmGroupIndex = 0;

    private boolean isStickyPinned = false;
    private ThemePalette currentPalette;

    public GenericSettingsSubPage(Activity activity,
                                 View rootView,
                                 @Nullable View cardPreviewBox,
                                 SettingScopeCoordinator scopeCoordinator,
                                 SettingManager settingsManager,
                                 @Nullable ActivityResultLauncher<Intent> promptLauncher,
                                 @Nullable SettingGroupSectionController.FileImportRequestHandler fileImportHandler,
                                 @Nullable OnSettingsChangeListener changeListener) {
        this.activity = activity;
        this.rootView = rootView;
        this.cardPreviewBox = (cardPreviewBox instanceof MaterialCardView) ? (MaterialCardView) cardPreviewBox : null;
        this.scopeCoordinator = scopeCoordinator;
        this.settingsManager = settingsManager;
        this.promptLauncher = promptLauncher;
        this.fileImportHandler = fileImportHandler;
        this.changeListener = changeListener;

        initViews();
        setupPreviewPinInteraction();
    }

    private void initViews() {
        if (rootView == null) return;
        scrollView = rootView.findViewById(R.id.scroll_settings_generic);
        if (scrollView == null && rootView instanceof NestedScrollView) {
            scrollView = (NestedScrollView) rootView;
        }

        cardPreviewWrapper = rootView.findViewById(R.id.card_preview_wrapper);
        layoutPreviewSlot = rootView.findViewById(R.id.layout_preview_slot);
        btnPinPreview = rootView.findViewById(R.id.btn_pin_preview);
        layoutCardsContainer = rootView.findViewById(R.id.layout_generic_cards_container);
        btnResetAllSettings = rootView.findViewById(R.id.btn_reset_all_settings);
        if (btnResetAllSettings != null) {
            TouchEffectHelper.attachTile(btnResetAllSettings,
                    (v, isPressed) -> styleResetAllButton(
                            currentPalette != null ? currentPalette : ThemeManager.getInstance(activity).resolveAppPalette(),
                            isPressed),
                    v -> showResetAllSettingsConfirmDialog());
        }

        if (cardPreviewBox != null) {
            ivPreviewBgImage = cardPreviewBox.findViewById(R.id.iv_preview_bg_image);
            viewPreviewBgOverlay = cardPreviewBox.findViewById(R.id.view_preview_bg_overlay);
            tvPreviewContent = cardPreviewBox.findViewById(R.id.tv_preview_content);
            btnPinIconOnly = cardPreviewBox.findViewById(R.id.btn_pin_icon_only);
        }
    }

    private void setupPreviewPinInteraction() {
        if (btnPinPreview != null) {
            btnPinPreview.setOnClickListener(v -> toggleStickyPin());
        }
        if (btnPinIconOnly != null) {
            btnPinIconOnly.setOnClickListener(v -> {
                isStickyPinned = false;
                updatePinButtonUi();
                if (scrollView != null) {
                    updateStickyPreview(scrollView.getScrollY());
                }
                android.widget.Toast.makeText(activity, R.string.settings_unpinned_toast, android.widget.Toast.LENGTH_SHORT).show();
            });
        }

        if (scrollView != null) {
            scrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                    (v, scrollX, scrollY, oldScrollX, oldScrollY) -> updateStickyPreview(scrollY));
        }
    }

    private void toggleStickyPin() {
        isStickyPinned = !isStickyPinned;
        updatePinButtonUi();
        if (scrollView != null) {
            updateStickyPreview(scrollView.getScrollY());
        }
    }

    private void updatePinButtonUi() {
        if (btnPinPreview != null) {
            btnPinPreview.setText(isStickyPinned ? R.string.settings_unpin_preview : R.string.settings_pin_preview);
            int color;
            if (currentPalette != null) {
                color = isStickyPinned ? currentPalette.accent : ContextCompat.getColor(activity, R.color.brand_primary);
            } else {
                color = ContextCompat.getColor(activity, isStickyPinned ? R.color.brand_accent : R.color.brand_primary);
            }
            btnPinPreview.setTextColor(color);
            btnPinPreview.setIconTint(ColorStateList.valueOf(color));
        }
        if (btnPinIconOnly != null) {
            btnPinIconOnly.setVisibility(isStickyPinned ? View.VISIBLE : View.GONE);
            if (currentPalette != null) {
                btnPinIconOnly.setIconTint(ColorStateList.valueOf(currentPalette.accent));
            }
        }
    }

    public SettingsCategory getCurrentCategory() {
        return currentCategory;
    }

    private boolean isSelfCardGroup(@NonNull ViewGroup viewGroup) {
        List<SettingDefinition<?>> defs = SettingDefinitions.getByGroup(viewGroup);
        return defs.size() == 1
                && defs.get(0).getViewTemplate() != null
                && defs.get(0).getViewTemplate().providesOwnCard();
    }

    /**
     * 核心驱动方法：根据分类动态装配二级页面所包含的全部设置卡片与控制器
     */
    public void prewarmCategory(@NonNull SettingsCategory category) {
        if (categoryCache.containsKey(category)) return;
        Context context = (layoutCardsContainer != null) ? layoutCardsContainer.getContext() : activity;
        float density = context.getResources().getDisplayMetrics().density;
        ThemePalette initialPalette = (currentPalette != null)
                ? currentPalette
                : io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).getAppPalette();
        List<View> builtCardViews = new ArrayList<>();
        List<SettingGroupSectionController> builtControllers = new ArrayList<>();

        for (ViewGroup viewGroup : category.getGroups()) {
            if (viewGroup == ViewGroup.EFFECT_PREVIEW) continue;

            long tGroupStart = android.os.SystemClock.elapsedRealtime();
            if (isSelfCardGroup(viewGroup)) {
                LinearLayout innerContainer = new LinearLayout(context);
                innerContainer.setOrientation(LinearLayout.VERTICAL);
                innerContainer.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                SettingGroupSectionController controller = new SettingGroupSectionController(
                        viewGroup,
                        innerContainer,
                        scopeCoordinator,
                        settingsManager,
                        promptLauncher,
                        fileImportHandler,
                        (key, newValue) -> notifySettingChanged()
                );
                if (initialPalette != null) {
                    controller.applyTheme(initialPalette);
                }

                builtControllers.add(controller);
                builtCardViews.add(innerContainer);
                long tGroupEnd = android.os.SystemClock.elapsedRealtime();
                android.util.Log.i("SettingsPerf", "    [SubPage] Group: " + viewGroup.name() + " created in " + (tGroupEnd - tGroupStart) + "ms");
                continue;
            }

            MaterialCardView cardView = new MaterialCardView(context);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cardParams.topMargin = (int) (12 * density);
            cardView.setLayoutParams(cardParams);
            cardView.setRadius(16 * density);
            cardView.setCardElevation(1 * density);
            cardView.setStrokeWidth((int) (1 * density));
            cardView.setStrokeColor(initialPalette != null ? initialPalette.divider : Color.parseColor("#E5E7EB"));
            cardView.setCardBackgroundColor(initialPalette != null ? initialPalette.cardBg : Color.WHITE);

            LinearLayout innerContainer = new LinearLayout(context);
            innerContainer.setOrientation(LinearLayout.VERTICAL);
            int pad = (int) (16 * density);
            innerContainer.setPadding(pad, pad, pad, pad);
            cardView.addView(innerContainer);

            SettingGroupSectionController controller = new SettingGroupSectionController(
                    viewGroup,
                    innerContainer,
                    scopeCoordinator,
                    settingsManager,
                    promptLauncher,
                    fileImportHandler,
                    (key, newValue) -> notifySettingChanged()
            );
            if (initialPalette != null) {
                controller.applyTheme(initialPalette);
            }

            builtControllers.add(controller);
            builtCardViews.add(cardView);
            long tGroupEnd = android.os.SystemClock.elapsedRealtime();
            android.util.Log.i("SettingsPerf", "    [SubPage] Group: " + viewGroup.name() + " created in " + (tGroupEnd - tGroupStart) + "ms");
        }

        categoryCache.put(category, new CategoryCacheEntry(builtCardViews, builtControllers, initialPalette));
    }

    /**
     * 增量分片预热下一个尚未构建子视图的设置分组。
     * 每次调用最多构建 1 个可见分组（约数毫秒），供 IdleHandler 在主线程空闲帧渐进执行。
     *
     * @return true 表示仍有后续待预热任务，false 表示全部预热完成
     */
    public boolean prewarmNextStep() {
        while (prewarmCatIndex < PREWARM_ORDER.length) {
            SettingsCategory cat = PREWARM_ORDER[prewarmCatIndex];
            if (!categoryCache.containsKey(cat)) {
                prewarmCategory(cat);
            }
            CategoryCacheEntry entry = categoryCache.get(cat);
            if (entry != null && prewarmGroupIndex < entry.controllers.size()) {
                io.github.lecret4.zreader.settings.model.SettingContext settingCtx = scopeCoordinator != null
                        ? scopeCoordinator.getCurrentSettingContext()
                        : io.github.lecret4.zreader.settings.model.SettingContext.global();
                LevelSettings effective = scopeCoordinator != null
                        ? scopeCoordinator.getEffectiveSettings()
                        : null;

                while (prewarmGroupIndex < entry.controllers.size()) {
                    SettingGroupSectionController controller = entry.controllers.get(prewarmGroupIndex++);
                    if (controller.needsPrewarm(settingCtx, effective)) {
                        controller.refreshUi(settingCtx, effective);
                        return (prewarmCatIndex < PREWARM_ORDER.length);
                    }
                }
            }
            prewarmCatIndex++;
            prewarmGroupIndex = 0;
        }
        return false;
    }

    public void setCategory(@NonNull SettingsCategory category) {
        this.currentCategory = category;
        controllers.clear();
        generatedCards.clear();

        if (layoutCardsContainer != null) {
            io.github.lecret4.zreader.settings.definition.ViewTemplate.clearFocusAndHideIme(layoutCardsContainer, false);
            layoutCardsContainer.removeAllViews();
        }

        // 1. 处理 Category 1 (正文显示样式) 的排版实时预览卡片
        boolean isTextDisplay = (category == SettingsCategory.TEXT_DISPLAY);
        if (cardPreviewWrapper != null) {
            cardPreviewWrapper.setVisibility(isTextDisplay ? View.VISIBLE : View.GONE);
        }
        if (cardPreviewBox != null) {
            cardPreviewBox.setVisibility(isTextDisplay ? View.VISIBLE : View.GONE);
        }
        if (!isTextDisplay) {
            isStickyPinned = false;
            updatePinButtonUi();
        } else {
            if (cardPreviewBox != null && scrollView != null) {
                cardPreviewBox.post(() -> updateStickyPreview(scrollView.getScrollY()));
            }
        }
        if (btnResetAllSettings != null) {
            btnResetAllSettings.setVisibility(category == SettingsCategory.SYSTEM ? View.VISIBLE : View.GONE);
        }

        long t0 = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "  [SubPage] setCategory start: " + category.name());

        boolean cacheHit = categoryCache.containsKey(category);
        if (!cacheHit) {
            prewarmCategory(category);
        }

        CategoryCacheEntry cached = categoryCache.get(category);
        if (cached != null) {
            controllers.addAll(cached.controllers);
            for (View card : cached.cardViews) {
                if (card.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) card.getParent()).removeView(card);
                }
                if (layoutCardsContainer != null) {
                    layoutCardsContainer.addView(card);
                }
                if (card instanceof MaterialCardView) {
                    generatedCards.add((MaterialCardView) card);
                }
            }
        }

        long tBeforeRefresh = android.os.SystemClock.elapsedRealtime();
        refreshUi();
        long tAfterRefresh = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "    [SubPage" + (cacheHit ? "-CacheHit" : "") + "] refreshUi() took " + (tAfterRefresh - tBeforeRefresh) + "ms");

        long tBeforeTheme = android.os.SystemClock.elapsedRealtime();
        if (currentPalette != null && (cached == null || cached.appliedPalette != currentPalette)) {
            applyThemeInternal(currentPalette, false);
            if (cached != null) {
                cached.appliedPalette = currentPalette;
            }
        }
        long tAfterTheme = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "    [SubPage" + (cacheHit ? "-CacheHit" : "") + "] applyTheme() took " + (tAfterTheme - tBeforeTheme) + "ms");
        android.util.Log.i("SettingsPerf", "  [SubPage" + (cacheHit ? "-CacheHit" : "") + "] Total setCategory completed in " + (tAfterTheme - t0) + "ms");
    }

    private void notifySettingChanged() {
        refreshUi();
        if (changeListener != null) {
            changeListener.onSettingChanged();
        }
    }

    private LevelSettings getEffectiveSettings() {
        return scopeCoordinator.getEffectiveSettings();
    }

    public void refreshUi() {
        io.github.lecret4.zreader.settings.model.SettingContext settingCtx = scopeCoordinator != null
                ? scopeCoordinator.getCurrentSettingContext()
                : io.github.lecret4.zreader.settings.model.SettingContext.global();
        LevelSettings effective = scopeCoordinator != null ? scopeCoordinator.getEffectiveSettings() : null;

        if (previewSectionController != null && currentCategory == SettingsCategory.TEXT_DISPLAY) {
            previewSectionController.refreshUi(settingCtx, effective);
        }

        for (SettingGroupSectionController controller : controllers) {
            controller.refreshUi(settingCtx, effective);
        }

        if (currentCategory == SettingsCategory.TEXT_DISPLAY) {
            updatePreviewCard(effective);
            if (scrollView != null) {
                updateStickyPreview(scrollView.getScrollY());
            }
        }
    }

    private void updatePreviewCard(LevelSettings settings) {
        if (settings == null) return;
        io.github.lecret4.zreader.settings.model.ThemeSetting theme = settings.get(SettingKey.READER_THEME, io.github.lecret4.zreader.settings.model.ThemeSetting.class, io.github.lecret4.zreader.settings.model.ThemeSetting.createDefaultReaderTheme());
        io.github.lecret4.zreader.theme.ThemePalette palette = (theme != null) ? theme.toThemePalette() : io.github.lecret4.zreader.theme.ThemePalette.getDefaultReader();
        int bgColor = palette.primaryBg;
        int textColor = palette.primaryText;

        // 更新吸顶浮动预览框
        if (cardPreviewBox != null) {
            cardPreviewBox.setCardBackgroundColor(bgColor);
            if (currentPalette != null) {
                cardPreviewBox.setStrokeColor(currentPalette.divider);
            }
        }
        EffectPreviewViewTemplate.bindPreviewBackground(ivPreviewBgImage, viewPreviewBgOverlay, settings, bgColor);
        if (tvPreviewContent != null) {
            EffectPreviewViewTemplate.bindPreviewContent(
                    tvPreviewContent, settings, textColor, activity.getString(R.string.settings_preview_sample));
        }

        if (cardPreviewBox != null && scrollView != null) {
            cardPreviewBox.post(() -> updateStickyPreview(scrollView.getScrollY()));
        }
    }

    private void updateStickyPreview(int scrollY) {
        if (rootView == null || rootView.getVisibility() != View.VISIBLE || currentCategory != SettingsCategory.TEXT_DISPLAY) {
            if (cardPreviewBox != null) cardPreviewBox.setVisibility(View.GONE);
            return;
        }
        if (cardPreviewBox == null || layoutPreviewSlot == null || cardPreviewWrapper == null) return;
        cardPreviewBox.setVisibility(View.VISIBLE);

        float density = activity.getResources().getDisplayMetrics().density;
        View appBarSettings = activity.findViewById(R.id.app_bar_settings);
        if (appBarSettings == null) {
            appBarSettings = activity.findViewById(R.id.app_bar_settings_tab);
        }
        int toolbarHeight = (appBarSettings != null && appBarSettings.getHeight() > 0)
                ? appBarSettings.getHeight()
                : (int) (56 * density);

        int slotTopInScroll = cardPreviewWrapper.getTop() + layoutPreviewSlot.getTop();
        int slotY = toolbarHeight + slotTopInScroll - scrollY;
        int stickyTop = toolbarHeight + (int) (8 * density);

        if (isStickyPinned) {
            if (slotY < stickyTop) {
                cardPreviewBox.setTranslationY(stickyTop);
                cardPreviewBox.setElevation(8f * density);
                cardPreviewBox.setZ(50f);
                if (btnPinIconOnly != null) {
                    btnPinIconOnly.setVisibility(View.VISIBLE);
                }
                return;
            }
        }

        cardPreviewBox.setTranslationY(slotY);
        cardPreviewBox.setElevation(0f);
        cardPreviewBox.setZ(0f);
        if (btnPinIconOnly != null) {
            btnPinIconOnly.setVisibility(View.GONE);
        }
    }

    public void setVisible(boolean visible) {
        if (rootView != null) {
            rootView.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (!visible) {
            io.github.lecret4.zreader.settings.definition.ViewTemplate.clearFocusAndHideIme(rootView, false);
            if (cardPreviewBox != null) {
                cardPreviewBox.setVisibility(View.GONE);
            }
        } else {
            if (currentCategory == SettingsCategory.TEXT_DISPLAY) {
                if (cardPreviewBox != null) {
                    cardPreviewBox.setVisibility(View.VISIBLE);
                    if (scrollView != null) {
                        cardPreviewBox.post(() -> updateStickyPreview(scrollView.getScrollY()));
                    }
                }
            } else {
                if (cardPreviewBox != null) {
                    cardPreviewBox.setVisibility(View.GONE);
                }
            }
            refreshUi();
        }
    }

    @Nullable
    public View getRootView() {
        return rootView;
    }

    @Nullable
    public MaterialCardView getCardPreviewBox() {
        return cardPreviewBox;
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        applyThemeInternal(palette, true);
    }

    private void applyThemeInternal(@NonNull ThemePalette palette, boolean updatePreview) {
        this.currentPalette = palette;
        if (rootView != null) {
            rootView.setBackgroundColor(palette.primaryBg);
        }
        if (scrollView != null) {
            scrollView.setBackgroundColor(palette.primaryBg);
        }

        // Category 1 预览包装卡片主题
        if (cardPreviewWrapper instanceof MaterialCardView) {
            MaterialCardView cv = (MaterialCardView) cardPreviewWrapper;
            cv.setCardBackgroundColor(palette.cardBg);
            cv.setStrokeColor(palette.divider);
            TextView tvTitle = cardPreviewWrapper.findViewById(R.id.tv_title_preview);
            if (tvTitle != null) tvTitle.setTextColor(palette.textSecondary);
        }

        // 动态生成的卡片主题
        for (MaterialCardView card : generatedCards) {
            card.setCardBackgroundColor(palette.cardBg);
            card.setStrokeColor(palette.divider);
        }

        if (currentCategory != null) {
            CategoryCacheEntry currentEntry = categoryCache.get(currentCategory);
            if (currentEntry != null) {
                currentEntry.appliedPalette = palette;
            }
        }

        if (previewSectionController != null) {
            previewSectionController.applyTheme(palette);
        }
        for (SettingGroupSectionController controller : controllers) {
            controller.applyTheme(palette);
        }
        styleResetAllButton(palette, false);

        if (updatePreview && currentCategory == SettingsCategory.TEXT_DISPLAY) {
            updatePreviewCard(getEffectiveSettings());
        }
    }

    private void styleResetAllButton(@NonNull ThemePalette palette, boolean isPressed) {
        if (btnResetAllSettings == null) return;
        float density = activity.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(14 * density);
        bg.setColor(isPressed ? ColorUtils.setAlphaComponent(palette.errorInfo, 26) : Color.TRANSPARENT);
        bg.setStroke(Math.max(1, Math.round((isPressed ? 2.0f : 1.2f) * density)), palette.errorInfo);
        btnResetAllSettings.setBackground(bg);
        btnResetAllSettings.setTextColor(palette.errorInfo);
    }

    private void showResetAllSettingsConfirmDialog() {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        new ZReaderConfirmDialog.Builder(activity)
                .setThemeScope(ThemeScope.app())
                .setTitle(R.string.settings_reset_all_dialog_title)
                .setMessage(R.string.settings_reset_all_dialog_msg)
                .setDangerous(true)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.settings_reset_all_confirm_btn, dialog -> performResetAllSettings())
                .show();
    }

    private void performResetAllSettings() {
        if (settingsManager == null) return;
        settingsManager.resetAllSettings();
        AppLanguageHelper.applySelection(AppLanguageHelper.VALUE_SYSTEM);
        ReaderBackgroundManager.getInstance(activity).pruneUnusedFilesAsync(settingsManager);
        AppBrightnessHelper.applyToActivity(activity);
        AppBrightnessHelper.applyToAllWindows(activity);
        refreshUi();
        if (changeListener != null) {
            changeListener.onSettingChanged();
        }
        Toast.makeText(activity, R.string.settings_reset_all_done_toast, Toast.LENGTH_SHORT).show();
    }
}
