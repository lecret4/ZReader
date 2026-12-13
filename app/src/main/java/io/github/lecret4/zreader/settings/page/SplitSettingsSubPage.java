package io.github.lecret4.zreader.settings.page;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup.MarginLayoutParams;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.AdaptiveOptionTextView;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewGroup;
import io.github.lecret4.zreader.settings.definition.template.Ao3WorkCardPreviewViewTemplate;
import io.github.lecret4.zreader.settings.helper.SettingGroupSectionController;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.ui.DraggableSplitLayout;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

/**
 * 上下分屏二级设置页面控制器 (SplitSettingsSubPage)
 * <p>
 * 专为 "浏览相关" (AO3作品卡片样式自定义) 设计的高内聚控制器：
 * 1. 上半区承载 AO3 作品卡片可点选实时预览 (Ao3WorkCardPreviewViewTemplate)；
 * 2. 中部为可拖拽指示把手分割线，支持自由调节上下高度比例；
 * 3. 下半区通过 SettingGroupSectionController 动态驱动依赖于卡片当前选中部件的所有属性设置项；
 * 4. 深度契合 Schema-Driven 与双重依赖评估机制，全量支持 ThemePalette 主题联动。
 */
public class SplitSettingsSubPage implements Themable {

    private final Activity activity;
    private final View rootView;
    private final SettingScopeCoordinator scopeCoordinator;
    private final SettingManager settingsManager;
    @Nullable
    private final ActivityResultLauncher<Intent> promptLauncher;
    @Nullable
    private final SettingGroupSectionController.FileImportRequestHandler fileImportHandler;
    private final Runnable changeListener;

    private DraggableSplitLayout splitLayout;
    private View layoutSplitTopPane;
    private ImageView ivSplitTopBg;
    private FrameLayout layoutPreviewSlot;
    private View scrollSplitBottom;
    private LinearLayout layoutBottomContainer;

    private Ao3WorkCardPreviewViewTemplate previewTemplate;
    private View previewCardView;
    private SettingGroupSectionController bottomController;
    private ThemePalette currentPalette;

    public SplitSettingsSubPage(@NonNull Activity activity,
                                @NonNull View rootView,
                                @Nullable SettingScopeCoordinator scopeCoordinator,
                                @NonNull SettingManager settingsManager,
                                @Nullable ActivityResultLauncher<Intent> promptLauncher,
                                @Nullable SettingGroupSectionController.FileImportRequestHandler fileImportHandler,
                                @Nullable Runnable changeListener) {
        this.activity = activity;
        this.rootView = rootView;
        this.scopeCoordinator = scopeCoordinator;
        this.settingsManager = settingsManager;
        this.promptLauncher = promptLauncher;
        this.fileImportHandler = fileImportHandler;
        this.changeListener = changeListener;

        initViews();
    }

    private void initViews() {
        if (rootView instanceof DraggableSplitLayout) {
            splitLayout = (DraggableSplitLayout) rootView;
        } else {
            splitLayout = rootView.findViewById(R.id.split_layout_root);
        }

        layoutSplitTopPane = rootView.findViewById(R.id.layout_split_top_pane);
        ivSplitTopBg = rootView.findViewById(R.id.iv_split_top_bg);
        layoutPreviewSlot = rootView.findViewById(R.id.layout_split_preview_slot);
        scrollSplitBottom = rootView.findViewById(R.id.scroll_split_bottom);
        layoutBottomContainer = rootView.findViewById(R.id.layout_split_bottom_container);

        // 1. 初始化上半区预览卡片
        previewTemplate = new Ao3WorkCardPreviewViewTemplate();
        previewCardView = previewTemplate.createView(activity);
        if (layoutPreviewSlot != null && previewCardView != null) {
            layoutPreviewSlot.removeAllViews();
            layoutPreviewSlot.addView(previewCardView);
            layoutPreviewSlot.setClickable(true);
            layoutPreviewSlot.setOnClickListener(v -> previewTemplate.selectWholeCard(previewCardView));

            // 读取持久化的当前选中部位 (默认为 card)
            String initPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_CARD);
            previewTemplate.bindValue(previewCardView, initPart);

            // 监听卡片各部位的点选
            previewTemplate.setOnValueChangedListener(previewCardView, newPart -> {
                if (newPart instanceof String) {
                    settingsManager.set(SettingKey.AO3_CARD_SELECTED_PART, newPart);
                }
                if (bottomController != null) {
                    bottomController.refreshUi();
                    applyCompactBottomStyles();
                }
                if (changeListener != null) {
                    changeListener.run();
                }
            });
        }

        // 2. 初始化下半区依赖属性设置项控制器
        if (layoutBottomContainer != null) {
            bottomController = new SettingGroupSectionController(
                    ViewGroup.AO3_CARD_STYLE,
                    layoutBottomContainer,
                    scopeCoordinator,
                    settingsManager,
                    promptLauncher,
                    fileImportHandler,
                    this::onSettingChanged
            );
            bottomController.setCompactMode(true);
        }

        ThemePalette palette = ThemeManager.getInstance(activity).getAppPalette();
        if (palette != null) {
            applyTheme(palette);
        }
        applyCompactBottomStyles();
        disableHapticFeedbackRecursively(rootView);
    }

    private void disableHapticFeedbackRecursively(@Nullable View view) {
        if (view == null) return;
        view.setHapticFeedbackEnabled(false);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                disableHapticFeedbackRecursively(vg.getChildAt(i));
            }
        }
    }

    private void onSettingChanged(SettingKey key, Object newValue) {
        if (key == SettingKey.AO3_CARD_TAGS_SUB_TYPE
                || key == SettingKey.AO3_CARD_SUB_TYPE
                || key == SettingKey.AO3_CARD_TITLE_CLICK_ACTION
                || key == SettingKey.AO3_CARD_TITLE_LONG_PRESS_ACTION
                || key == SettingKey.AO3_CARD_ACTIONS_LEFT_CLICK_ACTION
                || key == SettingKey.AO3_CARD_ACTIONS_LEFT_LONG_PRESS_ACTION
                || key == SettingKey.AO3_CARD_ACTIONS_RIGHT_CLICK_ACTION
                || key == SettingKey.AO3_CARD_ACTIONS_RIGHT_LONG_PRESS_ACTION
                || key == SettingKey.AO3_CARD_ACTIONS_LINK_TARGET) {
            // 切换了分组或底部操作栏依赖项，立即刷新依赖设置项并确保新显隐的控件被紧凑化
            if (bottomController != null) {
                bottomController.refreshUi();
            }
        }

        // 当下方设置被修改时（例如主题、作者名等），同步更新上方预览卡片与浏览背景
        applyPreviewTheme();
        if (previewCardView != null && previewTemplate != null) {
            String currentPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_CARD);
            previewTemplate.bindValue(previewCardView, currentPart);
        }
        updatePreviewBackground();
        applyCompactBottomStyles();
        disableHapticFeedbackRecursively(rootView);

        if (changeListener != null) {
            changeListener.run();
        }
    }

    public void refreshUi() {
        if (bottomController != null) {
            bottomController.refreshUi();
        }
        applyPreviewTheme();
        if (previewCardView != null && previewTemplate != null) {
            String currentPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_CARD);
            previewTemplate.bindValue(previewCardView, currentPart);
        }
        updatePreviewBackground();
        applyCompactBottomStyles();
        disableHapticFeedbackRecursively(rootView);
    }

    private void applyPreviewTheme() {
        ThemePalette browsePalette = ThemeManager.getInstance(activity).resolveAo3BrowsePalette();
        if (layoutSplitTopPane != null) {
            layoutSplitTopPane.setBackgroundColor(browsePalette.primaryBg);
        }
        if (previewCardView != null && previewTemplate != null) {
            previewTemplate.applyTheme(previewCardView, browsePalette);
        }
    }

    private void updatePreviewBackground() {
        if (ivSplitTopBg == null) return;
        String bgFile = settingsManager.get(SettingKey.AO3_CARD_BG_IMAGE, String.class, "");
        ReaderBackgroundManager.bindPageBackgroundImageView(activity, ivSplitTopBg, bgFile, null);
    }

    @NonNull
    public View getRootView() {
        return rootView;
    }

    public void setVisible(boolean visible) {
        if (rootView != null) {
            rootView.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (visible) {
            refreshUi();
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
        if (splitLayout != null) {
            splitLayout.applyTheme(palette);
        }
        applyPreviewTheme();
        if (scrollSplitBottom != null) {
            scrollSplitBottom.setBackgroundColor(palette.cardBg);
        }
        if (bottomController != null) {
            bottomController.applyTheme(palette);
            bottomController.refreshUi();
            applyCompactBottomStyles();
        }
        disableHapticFeedbackRecursively(rootView);
    }

    private static final float COMPACT_TEXT_SCALE = 0.93f;

    /**
     * 对分屏下半区动态生成的设置项视图执行一次性紧凑化调整：
     * 不改变容器左右 16dp 边距、不添加卡片/边框，仅收紧纵向间距、控件高度与文本字号。
     */
    private void applyCompactBottomStyles() {
        if (layoutBottomContainer == null) return;
        float density = rootView.getResources().getDisplayMetrics().density;
        for (int i = 0; i < layoutBottomContainer.getChildCount(); i++) {
            View itemRoot = layoutBottomContainer.getChildAt(i);
            if (itemRoot == null) continue;
            if (Boolean.TRUE.equals(itemRoot.getTag(R.id.tag_compact_handled))) {
                continue;
            }
            if (!Boolean.TRUE.equals(itemRoot.getTag(R.id.tag_compact_applied))) {
                itemRoot.setTag(R.id.tag_compact_applied, Boolean.TRUE);
                compactItemRoot(itemRoot, density);
            }
            compactViewsRecursively(itemRoot, density);
        }
    }

    private void compactItemRoot(@NonNull View itemRoot, float density) {
        if (itemRoot.getLayoutParams() instanceof MarginLayoutParams) {
            MarginLayoutParams mlp = (MarginLayoutParams) itemRoot.getLayoutParams();
            boolean changed = false;
            if (mlp.topMargin > 0) {
                mlp.topMargin = Math.max(2, Math.round(mlp.topMargin * 0.80f));
                changed = true;
            }
            if (mlp.bottomMargin > 0) {
                mlp.bottomMargin = Math.max(2, Math.round(mlp.bottomMargin * 0.80f));
                changed = true;
            }
            if (changed) {
                itemRoot.setLayoutParams(mlp);
            }
        }

        // DialogSelectViewTemplate 根节点即为整行条目
        if (itemRoot.findViewWithTag("arrow") != null && itemRoot.findViewWithTag("val") != null) {
            int padV = Math.round(10 * density);
            itemRoot.setPadding(itemRoot.getPaddingLeft(), padV, itemRoot.getPaddingRight(), padV);
            View arrow = itemRoot.findViewWithTag("arrow");
            if (arrow != null && arrow.getLayoutParams() != null) {
                int arrowSize = Math.round(16 * density);
                arrow.getLayoutParams().width = arrowSize;
                arrow.getLayoutParams().height = arrowSize;
            }
        }

        // OptionGroupViewTemplate 容器与行高
        View optionContainer = itemRoot.findViewWithTag("option_container");
        if (optionContainer instanceof LinearLayout) {
            if (optionContainer.getLayoutParams() instanceof MarginLayoutParams) {
                ((MarginLayoutParams) optionContainer.getLayoutParams()).topMargin = Math.round(8 * density);
            }
            LinearLayout group = (LinearLayout) optionContainer;
            int minH = Math.round(36 * density);
            int padH = Math.round(7 * density);
            int padV = Math.round(4 * density);
            for (int r = 0; r < group.getChildCount(); r++) {
                View row = group.getChildAt(r);
                if (row instanceof LinearLayout) {
                    row.setMinimumHeight(minH);
                    if (row.getLayoutParams() instanceof MarginLayoutParams) {
                        MarginLayoutParams rlp = (MarginLayoutParams) row.getLayoutParams();
                        if (rlp.topMargin > 0) {
                            rlp.topMargin = Math.round(5 * density);
                        }
                    }
                    LinearLayout rowLayout = (LinearLayout) row;
                    for (int c = 0; c < rowLayout.getChildCount(); c++) {
                        View cell = rowLayout.getChildAt(c);
                        if (cell instanceof AdaptiveOptionTextView) {
                            ((AdaptiveOptionTextView) cell).configureAdaptive(9.0f, 12.0f, padH, padV, minH);
                            cell.setTag(R.id.tag_compact_applied, Boolean.TRUE);
                        } else if ("placeholder".equals(cell.getTag())) {
                            cell.setMinimumHeight(minH);
                        }
                    }
                }
            }
        }

        // FontSelectorViewTemplate 容器行高与间距
        if (itemRoot.getTag(R.id.tag_font_selector_state) != null) {
            View builtIn = itemRoot.findViewWithTag("built_in_container");
            if (builtIn != null && builtIn.getLayoutParams() instanceof MarginLayoutParams) {
                ((MarginLayoutParams) builtIn.getLayoutParams()).topMargin = Math.round(8 * density);
            }
            View customHeader = itemRoot.findViewWithTag("custom_section_header");
            if (customHeader != null && customHeader.getLayoutParams() instanceof MarginLayoutParams) {
                ((MarginLayoutParams) customHeader.getLayoutParams()).topMargin = Math.round(10 * density);
            }
            View customContainer = itemRoot.findViewWithTag("custom_container");
            if (customContainer instanceof android.view.ViewGroup) {
                if (customContainer.getLayoutParams() instanceof MarginLayoutParams) {
                    ((MarginLayoutParams) customContainer.getLayoutParams()).topMargin = Math.round(5 * density);
                }
                ((android.view.ViewGroup) customContainer).setOnHierarchyChangeListener(
                        new android.view.ViewGroup.OnHierarchyChangeListener() {
                            @Override
                            public void onChildViewAdded(View parent, View child) {
                                if (child.getLayoutParams() != null) {
                                    child.getLayoutParams().height = Math.round(37 * density);
                                }
                                compactViewsRecursively(child, density);
                            }

                            @Override
                            public void onChildViewRemoved(View parent, View child) {
                            }
                        });
            }
            View btnImport = itemRoot.findViewWithTag("btn_import");
            if (btnImport != null) {
                btnImport.setPadding(Math.round(9 * density), Math.round(4 * density), Math.round(9 * density), Math.round(4 * density));
            }
            View ivAdd = itemRoot.findViewWithTag("iv_import_add");
            if (ivAdd != null && ivAdd.getLayoutParams() != null) {
                int iconSize = Math.round(13 * density);
                ivAdd.getLayoutParams().width = iconSize;
                ivAdd.getLayoutParams().height = iconSize;
            }
        }

        // BackgroundImageViewTemplate 缩略图与按钮尺寸
        if (itemRoot.getTag(R.id.tag_bg_selector_state) != null) {
            View previewCard = itemRoot.findViewWithTag("bg_preview_card");
            if (previewCard != null && previewCard.getLayoutParams() instanceof MarginLayoutParams) {
                MarginLayoutParams lp = (MarginLayoutParams) previewCard.getLayoutParams();
                lp.topMargin = Math.round(8 * density);
                lp.height = Math.round(116 * density);
                previewCard.setLayoutParams(lp);
            }
            View emptyBox = itemRoot.findViewWithTag("layout_bg_empty");
            if (emptyBox != null) {
                int pad = Math.round(12 * density);
                emptyBox.setPadding(pad, pad, pad, pad);
            }
            View emptyIcon = itemRoot.findViewWithTag("iv_bg_empty_icon");
            if (emptyIcon != null && emptyIcon.getLayoutParams() != null) {
                int iconSize = Math.round(26 * density);
                emptyIcon.getLayoutParams().width = iconSize;
                emptyIcon.getLayoutParams().height = iconSize;
            }
            View actionsRow = itemRoot.findViewWithTag("layout_bg_actions");
            if (actionsRow != null && actionsRow.getLayoutParams() instanceof MarginLayoutParams) {
                ((MarginLayoutParams) actionsRow.getLayoutParams()).topMargin = Math.round(8 * density);
            }
            compactBgActionButton(itemRoot.findViewWithTag("btn_bg_import"), density);
            compactBgActionButton(itemRoot.findViewWithTag("btn_bg_clear"), density);
        }

        // ThemePaletteViewTemplate 色块与微调区紧凑化
        View swatches = itemRoot.findViewWithTag("swatches_container");
        if (swatches != null && swatches.getLayoutParams() instanceof MarginLayoutParams) {
            MarginLayoutParams lp = (MarginLayoutParams) swatches.getLayoutParams();
            lp.topMargin = Math.round(10 * density);
            lp.height = Math.round(46 * density);
            swatches.setLayoutParams(lp);
        }
        View customColors = itemRoot.findViewWithTag("layout_custom_colors_container");
        if (customColors != null) {
            if (customColors.getLayoutParams() instanceof MarginLayoutParams) {
                ((MarginLayoutParams) customColors.getLayoutParams()).topMargin = Math.round(10 * density);
            }
            int pad = Math.round(10 * density);
            customColors.setPadding(pad, pad, pad, pad);
        }
    }

    private static void compactBgActionButton(@Nullable View view, float density) {
        if (!(view instanceof MaterialButton)) return;
        MaterialButton btn = (MaterialButton) view;
        int h = Math.round(35 * density);
        btn.setMinHeight(h);
        btn.setMinimumHeight(h);
        btn.setIconSize(Math.round(15 * density));
        if (btn.getLayoutParams() != null) {
            btn.getLayoutParams().height = h;
        }
    }

    private void compactViewsRecursively(@NonNull View view, float density) {
        if (!Boolean.TRUE.equals(view.getTag(R.id.tag_compact_applied))) {
            view.setTag(R.id.tag_compact_applied, Boolean.TRUE);

            if (view instanceof MaterialButtonToggleGroup) {
                MaterialButtonToggleGroup group = (MaterialButtonToggleGroup) view;
                if (group.getLayoutParams() instanceof MarginLayoutParams) {
                    MarginLayoutParams lp = (MarginLayoutParams) group.getLayoutParams();
                    if (lp.topMargin > 0) {
                        lp.topMargin = Math.max(2, Math.round(lp.topMargin * 0.75f));
                    }
                }
                int minH = Math.round(35 * density);
                int padH = Math.round(7 * density);
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child instanceof MaterialButton) {
                        MaterialButton btn = (MaterialButton) child;
                        btn.setMinHeight(minH);
                        btn.setMinimumHeight(minH);
                        btn.setPadding(padH, 0, padH, 0);
                        AdaptiveOptionTextView.applySingleLineAutoSize(btn, 9.0f, 12.0f);
                        btn.setTag(R.id.tag_compact_applied, Boolean.TRUE);
                    }
                }
            } else if (view instanceof SwitchMaterial) {
                SwitchMaterial sw = (SwitchMaterial) view;
                sw.setMinHeight(0);
                sw.setMinimumHeight(0);
                sw.setScaleX(0.90f);
                sw.setScaleY(0.90f);
                sw.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    v.setPivotX(v.getWidth());
                    v.setPivotY(v.getHeight() * 0.5f);
                });
                if (sw.getParent() instanceof View) {
                    View row = (View) sw.getParent();
                    boolean hasSubtitle = row.findViewWithTag("subtitle") != null;
                    int padV = hasSubtitle ? Math.round(6 * density) : Math.round(2 * density);
                    row.setPadding(row.getPaddingLeft(), padV, row.getPaddingRight(), padV);
                }
            } else if (view instanceof TextView && !(view instanceof AdaptiveOptionTextView)) {
                TextView tv = (TextView) view;
                if (TextViewCompat.getAutoSizeTextType(tv) == TextViewCompat.AUTO_SIZE_TEXT_TYPE_UNIFORM) {
                    int minPx = TextViewCompat.getAutoSizeMinTextSize(tv);
                    int maxPx = TextViewCompat.getAutoSizeMaxTextSize(tv);
                    int stepPx = Math.max(1, TextViewCompat.getAutoSizeStepGranularity(tv));
                    if (minPx > 0 && maxPx >= minPx) {
                        int scaledMin = Math.max(1, Math.round(minPx * COMPACT_TEXT_SCALE));
                        int scaledMax = Math.max(scaledMin, Math.round(maxPx * COMPACT_TEXT_SCALE));
                        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                                tv, scaledMin, scaledMax, stepPx, TypedValue.COMPLEX_UNIT_PX);
                    }
                } else {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, tv.getTextSize() * COMPACT_TEXT_SCALE);
                }
                if ("desc".equals(tv.getTag())) {
                    if (tv.getLayoutParams() instanceof MarginLayoutParams) {
                        ((MarginLayoutParams) tv.getLayoutParams()).topMargin = Math.round(7 * density);
                    }
                    tv.setPadding(Math.round(11 * density), Math.round(8 * density), Math.round(11 * density), Math.round(8 * density));
                }
            } else if ("reset".equals(view.getTag()) && view.getLayoutParams() != null) {
                int resetSize = Math.round(22 * density);
                view.getLayoutParams().width = resetSize;
                view.getLayoutParams().height = resetSize;
                int pad = Math.round(2.5f * density);
                view.setPadding(pad, pad, pad, pad);
            } else if (("divider_top".equals(view.getTag()) || "divider_bottom".equals(view.getTag()))
                    && view.getLayoutParams() instanceof MarginLayoutParams) {
                MarginLayoutParams dlp = (MarginLayoutParams) view.getLayoutParams();
                int divMargin = Math.round(3 * density);
                dlp.topMargin = divMargin;
                dlp.bottomMargin = divMargin;
            }
        }

        // 动态重建的字体网格行需要在每次刷新时自适应收紧高度
        if ("built_in_container".equals(view.getTag()) && view instanceof LinearLayout) {
            LinearLayout container = (LinearLayout) view;
            int rowH = Math.round(36 * density);
            for (int i = 0; i < container.getChildCount(); i++) {
                View row = container.getChildAt(i);
                if (row.getLayoutParams() != null) {
                    row.getLayoutParams().height = rowH;
                }
            }
        } else if ("custom_container".equals(view.getTag()) && view instanceof LinearLayout) {
            LinearLayout container = (LinearLayout) view;
            int rowH = Math.round(37 * density);
            for (int i = 0; i < container.getChildCount(); i++) {
                View row = container.getChildAt(i);
                if (row.getLayoutParams() != null) {
                    row.getLayoutParams().height = rowH;
                }
            }
        }

        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                compactViewsRecursively(vg.getChildAt(i), density);
            }
        }
    }
}
