package io.github.lecret4.zreader.settings.page;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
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
 * 专为 "搜索相关" (AO3作品卡片样式自定义) 设计的高内聚控制器：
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
    private final Runnable changeListener;

    private DraggableSplitLayout splitLayout;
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
                                @Nullable Runnable changeListener) {
        this.activity = activity;
        this.rootView = rootView;
        this.scopeCoordinator = scopeCoordinator;
        this.settingsManager = settingsManager;
        this.changeListener = changeListener;

        initViews();
    }

    private void initViews() {
        if (rootView instanceof DraggableSplitLayout) {
            splitLayout = (DraggableSplitLayout) rootView;
        } else {
            splitLayout = rootView.findViewById(R.id.split_layout_root);
        }

        layoutPreviewSlot = rootView.findViewById(R.id.layout_split_preview_slot);
        scrollSplitBottom = rootView.findViewById(R.id.scroll_split_bottom);
        layoutBottomContainer = rootView.findViewById(R.id.layout_split_bottom_container);

        // 1. 初始化上半区预览卡片
        previewTemplate = new Ao3WorkCardPreviewViewTemplate();
        previewCardView = previewTemplate.createView(activity);
        if (layoutPreviewSlot != null && previewCardView != null) {
            layoutPreviewSlot.removeAllViews();
            layoutPreviewSlot.addView(previewCardView);

            // 读取持久化的当前选中部位 (默认为 title)
            String initPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_TITLE);
            previewTemplate.bindValue(previewCardView, initPart);

            // 监听卡片各部位的点选
            previewTemplate.setOnValueChangedListener(previewCardView, newPart -> {
                if (newPart instanceof String) {
                    settingsManager.set(SettingKey.AO3_CARD_SELECTED_PART, newPart);
                }
                if (bottomController != null) {
                    bottomController.refreshUi();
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
                    null,
                    this::onSettingChanged
            );
        }

        ThemePalette palette = ThemeManager.getInstance(activity).getAppPalette();
        if (palette != null) {
            applyTheme(palette);
        }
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
        if (key == SettingKey.AO3_CARD_TAGS_SUB_TYPE) {
            // 切换了标签细分子类型，立即刷新依赖该子类型的具体设置项
            if (bottomController != null) {
                bottomController.refreshUi();
            }
        }

        // 当下方设置被修改时（例如作者名是否显示切换），更新上方预览卡片
        if (previewCardView != null && previewTemplate != null) {
            String currentPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_TITLE);
            previewTemplate.bindValue(previewCardView, currentPart);
        }

        disableHapticFeedbackRecursively(rootView);

        if (changeListener != null) {
            changeListener.run();
        }
    }

    public void refreshUi() {
        if (bottomController != null) {
            bottomController.refreshUi();
        }
        if (previewCardView != null && previewTemplate != null) {
            String currentPart = settingsManager.get(SettingKey.AO3_CARD_SELECTED_PART, String.class, Ao3WorkCardPreviewViewTemplate.PART_TITLE);
            previewTemplate.bindValue(previewCardView, currentPart);
        }
        disableHapticFeedbackRecursively(rootView);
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
        if (previewCardView != null && previewTemplate != null) {
            previewTemplate.applyTheme(previewCardView, palette);
        }
        if (scrollSplitBottom != null) {
            scrollSplitBottom.setBackgroundColor(palette.cardBg);
        }
        if (bottomController != null) {
            bottomController.applyTheme(palette);
            bottomController.refreshUi();
        }
        disableHapticFeedbackRecursively(rootView);
    }
}
