package io.github.lecret4.zreader.settings.page;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.settings.definition.ViewGroup;
import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.definition.SettingsCategory;

import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置中心 - 一级主入口页面 (MainSettingsPage)
 * 职责：
 * 1. 分类展示 11 大二级分类导航卡片；
 * 2. 调度点击事件并分发给宿主容器（SettingsActivity / SettingsTabController）；
 * 3. 动态配置生效范围可见性联动：若某二级页面内的所有设置项均不支持当前选择的配置生效范围，
 *    则在主页面中自动隐藏该分类入口卡片；
 * 4. 接入 Themable 架构，支持全卡片深色/浅色主题适配。
 */
public class MainSettingsPage implements Themable, SettingScopeCoordinator.ScopeListener {

    public interface NavigationListener {

        void onNavigateToCategory(SettingsCategory category);
    }

    private static class CategoryCardItem {
        final MaterialCardView card;
        final SettingsCategory category;

        CategoryCardItem(MaterialCardView card, SettingsCategory category) {
            this.card = card;
            this.category = category;
        }
    }

    private final View rootView;
    private final SettingScopeCoordinator scopeCoordinator;
    private final NavigationListener navListener;

    private final List<CategoryCardItem> categoryItems = new ArrayList<>();
    private ThemePalette currentPalette;

    public MainSettingsPage(View rootView,
                            SettingScopeCoordinator scopeCoordinator,
                            NavigationListener navListener) {
        this.rootView = rootView;
        this.scopeCoordinator = scopeCoordinator;
        this.navListener = navListener;

        initViews();
        if (scopeCoordinator != null) {
            scopeCoordinator.addScopeListener(this);
        }
        if (rootView != null && rootView.getContext() != null) {
            applyTheme(io.github.lecret4.zreader.theme.ThemeManager.getInstance(rootView.getContext()).getAppPalette());
        }
    }

    private void initViews() {
        if (rootView == null) return;
        categoryItems.clear();

        bindCategoryCard(R.id.card_category_reading, SettingsCategory.TEXT_DISPLAY);
        bindCategoryCard(R.id.card_category_translation, SettingsCategory.TRANS_DISPLAY_STYLE);
        bindCategoryCard(R.id.card_category_ai_config, SettingsCategory.AI_CONFIG);
        bindCategoryCard(R.id.card_category_search, SettingsCategory.SEARCH);
        bindCategoryCard(R.id.card_category_app_cache, SettingsCategory.APP_CACHE);
        bindCategoryCard(R.id.card_category_other, SettingsCategory.SYSTEM);

        SettingScope currentScope = (scopeCoordinator != null) ? scopeCoordinator.getCurrentScope() : SettingScope.GLOBAL;
        updateCategoryVisibility(currentScope);
    }

    private void bindCategoryCard(int cardId, SettingsCategory category) {
        MaterialCardView card = rootView.findViewById(cardId);
        if (card != null) {
            categoryItems.add(new CategoryCardItem(card, category));
            TouchEffectHelper.attachTile(card,
                    (v, isPressed) -> {
                        ThemePalette p = currentPalette != null ? currentPalette : ThemePalette.getDefault();
                        float density = card.getResources().getDisplayMetrics().density;
                        card.setStrokeColor(isPressed ? p.accent : p.divider);
                        card.setStrokeWidth((int) ((isPressed ? 2.0f : 1.0f) * density));
                        card.invalidate();
                    },
                    v -> {
                        if (navListener != null) {
                            navListener.onNavigateToCategory(category);
                        }
                    });
        }
    }

    /**
     * 根据当前选择的配置生效范围动态计算并更新各分类入口卡片的可见性。
     * 若该分类所包含的全部设置项在当前 Scope 下均不可见（不支持），则在主页面中隐藏其卡片。
     */
    public void updateCategoryVisibility(@Nullable SettingScope currentScope) {
        if (currentScope == null) {
            currentScope = (scopeCoordinator != null) ? scopeCoordinator.getCurrentScope() : SettingScope.GLOBAL;
        }

        for (CategoryCardItem item : categoryItems) {
            if (item.category.getGroups().isEmpty()) {
                item.card.setVisibility(currentScope == SettingScope.GLOBAL ? View.VISIBLE : View.GONE);
                continue;
            }
            boolean hasSupportedSetting = false;
            for (ViewGroup viewGroup : item.category.getGroups()) {
                List<SettingDefinition<?>> defs = SettingDefinitions.getByGroup(viewGroup);
                for (SettingDefinition<?> def : defs) {
                    if (def.supportsScope(currentScope)) {
                        hasSupportedSetting = true;
                        break;
                    }
                }
                if (hasSupportedSetting) break;
            }
            item.card.setVisibility(hasSupportedSetting ? View.VISIBLE : View.GONE);
        }
    }

    public void setVisible(boolean visible) {
        if (rootView != null) {
            rootView.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (visible && scopeCoordinator != null) {
            updateCategoryVisibility(scopeCoordinator.getCurrentScope());
        }
    }

    @Nullable
    public View getRootView() {
        return rootView;
    }

    @Override
    public void onScopeChanged(SettingScope newScope) {
        updateCategoryVisibility(newScope);
    }

    @Override
    public void onScopeTargetChanged() {
        if (scopeCoordinator != null) {
            updateCategoryVisibility(scopeCoordinator.getCurrentScope());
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
        if (rootView != null) {
            rootView.setBackgroundColor(palette.primaryBg);
        }

        TextView tvTitle = rootView.findViewById(R.id.tv_title_scope_category);
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.textSecondary);
        }

        for (CategoryCardItem item : categoryItems) {
            item.card.setCardBackgroundColor(palette.cardBg);
            item.card.setStrokeColor(palette.divider);
            applyThemeToCard(item.card, palette);
        }
    }

    private void applyThemeToCard(android.view.ViewGroup viewGroup, ThemePalette palette) {
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof TextView) {
                TextView tv = (TextView) child;
                int id = child.getId();
                String entryName = "";
                if (id != View.NO_ID && child.getResources() != null) {
                    try {
                        entryName = child.getResources().getResourceEntryName(id);
                    } catch (Exception ignored) {}
                }
                if (entryName.contains("desc")) {
                    tv.setTextColor(palette.textSecondary);
                } else {
                    tv.setTextColor(palette.primaryText);
                }
            } else if (child instanceof android.widget.ImageView) {
                int id = child.getId();
                String entryName = "";
                if (id != View.NO_ID && child.getResources() != null) {
                    try {
                        entryName = child.getResources().getResourceEntryName(id);
                    } catch (Exception ignored) {}
                }
                if (entryName.contains("icon_category")) {
                    ((android.widget.ImageView) child).setImageTintList(
                            android.content.res.ColorStateList.valueOf(palette.accent));
                } else {
                    ((android.widget.ImageView) child).setImageTintList(
                            android.content.res.ColorStateList.valueOf(palette.textSecondary));
                }
            } else if (child instanceof android.view.ViewGroup) {
                applyThemeToCard((android.view.ViewGroup) child, palette);
            }
        }
    }
}
