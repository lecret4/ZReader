package io.github.lecret4.zreader.settings.helper;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.background.ReaderBackgroundManager;
import io.github.lecret4.zreader.settings.definition.ViewGroup;
import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.definition.ViewStatus;
import io.github.lecret4.zreader.settings.definition.template.Ao3WorkTranslationViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.BackgroundImageViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.FontSelectorViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.LanguagePackViewTemplate;
import io.github.lecret4.zreader.settings.definition.template.PromptViewTemplate;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 分组设置项通用控制器 (SettingGroupSectionController)
 * <p>
 * 遵循 Schema-Driven 设计：前端 Page 页面无需知晓任何具体的设置项细节。
 * 每一个 Page 仅需根据其包含的 Group 分组挂载对应的控制器；
 * 控制器自动从 SettingDefinitions.getByGroup(group) 获取元数据列表，
 * 依次调用各设置项的 ViewTemplate.createView() 完成视图构建、分层覆盖值绑定、
 * 配置生效范围可见性联动（supportsScope）以及独立重置与高亮标色管理。
 */
public class SettingGroupSectionController {

    public interface OnSettingChangedCallback {
        void onSettingChanged(SettingKey key, Object newValue);
    }

    public interface FileImportRequestHandler {
        void requestImportFile(@androidx.annotation.NonNull SettingKey targetKey, @androidx.annotation.NonNull SettingContext targetContext);
    }

    private final ViewGroup viewGroup;
    private final android.view.ViewGroup container;
    private final SettingScopeCoordinator scopeCoordinator;
    private final SettingManager settingsManager;
    @Nullable
    private final ActivityResultLauncher<Intent> promptLauncher;
    @Nullable
    private final FileImportRequestHandler fileImportHandler;
    private final OnSettingChangedCallback changeCallback;

    private static class ItemHolder {
        final SettingDefinition<?> definition;
        final ViewTemplate template;
        View view;
        ThemePalette lastThemedPalette;

        ItemHolder(SettingDefinition<?> definition, ViewTemplate template) {
            this.definition = definition;
            this.template = template;
            this.view = null;
        }
    }

    private final List<ItemHolder> itemHolders = new ArrayList<>();
    private boolean isUpdatingUi = false;
    private boolean compactMode = false;
    private SettingContext lastBoundContext;
    private ThemePalette currentPalette;

    public SettingGroupSectionController(ViewGroup viewGroup,
                                         android.view.ViewGroup container,
                                         SettingScopeCoordinator scopeCoordinator,
                                         SettingManager settingsManager,
                                         @Nullable ActivityResultLauncher<Intent> promptLauncher,
                                         @Nullable FileImportRequestHandler fileImportHandler,
                                         OnSettingChangedCallback changeCallback) {
        this.viewGroup = viewGroup;
        this.container = container;
        this.scopeCoordinator = scopeCoordinator;
        this.settingsManager = settingsManager;
        this.promptLauncher = promptLauncher;
        this.fileImportHandler = fileImportHandler;
        this.changeCallback = changeCallback;

        buildViews();
    }

    public ViewGroup getGroup() {
        return viewGroup;
    }

    public void setCompactMode(boolean compactMode) {
        this.compactMode = compactMode;
    }

    public android.view.ViewGroup getContainer() {
        return container;
    }

    private void buildViews() {
        if (container == null) return;
        container.removeAllViews();
        itemHolders.clear();

        View blockHeader = createBlockHeader(container.getContext(), viewGroup);
        if (blockHeader != null) {
            container.addView(blockHeader);
        }

        List<SettingDefinition<?>> definitions = SettingDefinitions.getByGroup(viewGroup);
        for (SettingDefinition<?> def : definitions) {
            if (def.getViewTemplate() != null) {
                itemHolders.add(new ItemHolder(def, def.getViewTemplate()));
            }
        }
    }

    private View createBlockHeader(Context context, ViewGroup viewGroup) {
        return null;
    }

    private void handleValueChanged(SettingDefinition<?> def, Object newValue) {
        if (def != null && def.getKey() == SettingKey.APP_LANGUAGE) {
            AppLanguageHelper.applySelection(newValue != null ? String.valueOf(newValue) : null);
            if (changeCallback != null) {
                changeCallback.onSettingChanged(def.getKey(), newValue);
            }
            refreshUi();
            return;
        }
        SettingContext ctx = (scopeCoordinator != null)
                ? scopeCoordinator.getCurrentSettingContext()
                : SettingContext.global();

        if (newValue instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) newValue;
            settingsManager.batchUpdate(batch -> {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() instanceof SettingKey) {
                        batch.set((SettingKey) entry.getKey(), entry.getValue(), ctx);
                    } else if (entry.getKey() instanceof String) {
                        SettingKey resolved = SettingKey.fromKey((String) entry.getKey());
                        if (resolved != null) {
                            batch.set(resolved, entry.getValue(), ctx);
                        }
                    }
                }
            });
        } else {
            settingsManager.set(def.getKey(), newValue, ctx);
        }
        if (def != null && def.getKey() == SettingKey.TRANS_CACHE_SIZE_MB && newValue instanceof Number) {
            int mb = ((Number) newValue).intValue();
            Context androidCtx = container.getContext();
            if (androidCtx != null) {
                StorageManager.getInstance(androidCtx).checkAndTrimTranslationCache(mb);
            }
            AppCacheDataHelper.notifyAppCacheChanged();
        } else if (def != null && def.getKey() == SettingKey.AO3_NETWORK_CACHE_SIZE_MB && newValue instanceof Number) {
            int mb = ((Number) newValue).intValue();
            Context androidCtx = container.getContext();
            if (androidCtx != null) {
                StorageManager.getInstance(androidCtx).checkAndTrimNetworkCache(mb);
            }
            AppCacheDataHelper.notifyAppCacheChanged();
        } else if (def != null && (def.getKey() == SettingKey.READER_BG_IMAGE || def.getKey() == SettingKey.AO3_CARD_BG_IMAGE)) {
            Context androidCtx = container.getContext();
            if (androidCtx != null) {
                ReaderBackgroundManager.getInstance(androidCtx).pruneUnusedFilesAsync(settingsManager);
            }
        }
        if (changeCallback != null) {
            changeCallback.onSettingChanged(def.getKey(), newValue);
        }
        refreshUi();
    }

    public void refreshUi() {
        refreshUi(null, null);
    }

    public boolean needsPrewarm(@Nullable SettingContext precomputedContext,
                                @Nullable LevelSettings precomputedEffectiveSettings) {
        if (container == null) return false;
        SettingContext settingContext = (precomputedContext != null)
                ? precomputedContext
                : (scopeCoordinator != null ? scopeCoordinator.getCurrentSettingContext() : SettingContext.global());
        SettingScope scope = settingContext.getScope();
        LevelSettings effectiveSettings = (precomputedEffectiveSettings != null)
                ? precomputedEffectiveSettings
                : (scopeCoordinator != null ? scopeCoordinator.getEffectiveSettings() : null);

        for (int i = 0; i < itemHolders.size(); i++) {
            ItemHolder holder = itemHolders.get(i);
            if (holder.view != null) continue;
            if (!holder.definition.supportsScope(scope)) continue;
            ViewStatus status = ViewStatus.NORMAL;
            if (holder.definition.hasDependency()) {
                status = holder.definition.evaluateStatus(effectiveSettings, scope);
            }
            if (status != ViewStatus.HIDDEN) {
                return true;
            }
        }
        return false;
    }

    public void refreshUi(@Nullable SettingContext precomputedContext,
                          @Nullable LevelSettings precomputedEffectiveSettings) {
        if (container == null) return;
        isUpdatingUi = true;
        Context context = container.getContext();
        SettingContext settingContext = (precomputedContext != null)
                ? precomputedContext
                : (scopeCoordinator != null ? scopeCoordinator.getCurrentSettingContext() : SettingContext.global());
        SettingScope scope = settingContext.getScope();
        LevelSettings effectiveSettings = (precomputedEffectiveSettings != null)
                ? precomputedEffectiveSettings
                : (scopeCoordinator != null ? scopeCoordinator.getEffectiveSettings() : null);

        View blockHeader = container.findViewWithTag("block_header_layout");
        boolean scopeContextChanged = (lastBoundContext != null && !lastBoundContext.equals(settingContext));

        for (int i = 0; i < itemHolders.size(); i++) {
            ItemHolder holder = itemHolders.get(i);
            if (scopeContextChanged && holder.view != null) {
                ViewTemplate.clearFocusAndHideIme(holder.view, true);
            }

            // 1. 生效范围可见性：由 SettingDefinition.supportsScope 统一决定
            boolean supportsScope = holder.definition.supportsScope(scope);

            // 2. 依赖状态评估
            ViewStatus status = ViewStatus.NORMAL;
            if (holder.definition.hasDependency()) {
                status = holder.definition.evaluateStatus(effectiveSettings, scope);
            }

            boolean shouldBeVisible = supportsScope && (status != ViewStatus.HIDDEN);

            if (!shouldBeVisible) {
                // 如果已创建过 View，则隐藏；如果未创建，则不执行任何加载（按需延迟加载以保证性能）
                if (holder.view != null) {
                    holder.view.setVisibility(View.GONE);
                }
                continue;
            }

            // 按需延迟加载 View
            if (holder.view == null) {
                holder.view = holder.template.createView(context);
                if (holder.view != null) {
                    holder.view.setTag(holder.definition.getKey());
                    if (compactMode && holder.template.applyCompactStyle(holder.view)) {
                        holder.view.setTag(R.id.tag_compact_handled, Boolean.TRUE);
                    }

                    int targetIndex = (blockHeader != null ? 1 : 0);
                    for (int j = 0; j < i; j++) {
                        ItemHolder prev = itemHolders.get(j);
                        if (prev.view != null && prev.view.getParent() == container) {
                            targetIndex++;
                        }
                    }
                    if (targetIndex > container.getChildCount()) {
                        targetIndex = container.getChildCount();
                    }
                    container.addView(holder.view, targetIndex);

                    ThemePalette pal = (currentPalette != null) ? currentPalette : io.github.lecret4.zreader.theme.ThemeManager.getInstance(context).getAppPalette();
                    if (pal != null) {
                        if (holder.view.getTag(R.id.tag_theme_palette) != pal) {
                            holder.template.applyTheme(holder.view, pal);
                        }
                        holder.lastThemedPalette = pal;
                    }

                    if (holder.template instanceof PromptViewTemplate) {
                        ((PromptViewTemplate) holder.template).bindLaunchContext(
                                holder.view, promptLauncher, scopeCoordinator, settingsManager);
                    } else if (holder.template instanceof io.github.lecret4.zreader.settings.definition.template.DialogSelectViewTemplate
                            && ((io.github.lecret4.zreader.settings.definition.template.DialogSelectViewTemplate) holder.template).hasCustomEditorLauncher()) {
                        ((io.github.lecret4.zreader.settings.definition.template.DialogSelectViewTemplate) holder.template)
                                .bindLaunchContext(holder.view, promptLauncher);
                    } else if (holder.template instanceof Ao3WorkTranslationViewTemplate) {
                        ((Ao3WorkTranslationViewTemplate) holder.template).bindScopeContext(
                                holder.view,
                                scopeCoordinator,
                                settingsManager,
                                (changedKey, newValue) -> {
                                    if (isUpdatingUi) return;
                                    if (changeCallback != null) {
                                        changeCallback.onSettingChanged(changedKey, newValue);
                                    }
                                    refreshUi();
                                }
                        );
                    } else {
                        if (holder.template instanceof LanguagePackViewTemplate) {
                            ((LanguagePackViewTemplate) holder.template).setOnJumpToGlobalListener(() -> {
                                if (scopeCoordinator != null) {
                                    scopeCoordinator.setScope(SettingScope.GLOBAL);
                                }
                            });
                        } else if (holder.template instanceof FontSelectorViewTemplate) {
                            ((FontSelectorViewTemplate) holder.template).bindActionContext(
                                    holder.view,
                                    () -> {
                                        if (fileImportHandler != null) {
                                            SettingContext targetCtx = (scopeCoordinator != null)
                                                    ? scopeCoordinator.getCurrentSettingContext()
                                                    : SettingContext.global();
                                            fileImportHandler.requestImportFile(holder.definition.getKey(), targetCtx);
                                        }
                                    },
                                    () -> {
                                        if (changeCallback != null) {
                                            changeCallback.onSettingChanged(holder.definition.getKey(), null);
                                        }
                                        refreshUi();
                                    }
                            );
                        } else if (holder.template instanceof BackgroundImageViewTemplate) {
                            ((BackgroundImageViewTemplate) holder.template).bindActionContext(
                                    holder.view,
                                    () -> {
                                        if (fileImportHandler != null) {
                                            SettingContext targetCtx = (scopeCoordinator != null)
                                                    ? scopeCoordinator.getCurrentSettingContext()
                                                    : SettingContext.global();
                                            fileImportHandler.requestImportFile(holder.definition.getKey(), targetCtx);
                                        }
                                    }
                            );
                        }
                        holder.template.setOnValueChangedListener(holder.view, newValue -> {
                            if (isUpdatingUi) return;
                            handleValueChanged(holder.definition, newValue);
                        });
                    }
                }
            }

            if (holder.view != null) {
                holder.view.setVisibility(View.VISIBLE);
                holder.template.updateStatus(holder.view, status);

                if (holder.template instanceof Ao3WorkTranslationViewTemplate) {
                    ((Ao3WorkTranslationViewTemplate) holder.template).bindScopedState(
                            holder.view, settingContext, effectiveSettings);
                } else {
                    // 当前生效值绑定
                    Object effectiveVal;
                    if (holder.definition.getKey() == SettingKey.APP_LANGUAGE) {
                        effectiveVal = AppLanguageHelper.getCurrentSelectionValue();
                    } else if (holder.definition.getViewType() == ViewType.EFFECT_PREVIEW) {
                        effectiveVal = effectiveSettings;
                    } else if (effectiveSettings != null && effectiveSettings.has(holder.definition.getKey())) {
                        effectiveVal = effectiveSettings.get(holder.definition.getKey());
                    } else {
                        effectiveVal = settingsManager.get(holder.definition.getKey(), settingContext);
                    }
                    holder.template.bindValue(holder.view, effectiveVal);

                    // 独立定制覆盖与重置（提示词需联动配套的 TRANS_PROMPT_BATCH_APPEND）
                    boolean isCustomized = holder.definition.getKey() != SettingKey.APP_LANGUAGE
                            && isItemCustomized(holder.definition.getKey(), settingContext);
                    holder.template.updateCustomizedState(holder.view, isCustomized, scope, () -> {
                        clearItemOverride(holder.definition.getKey(), settingContext);
                        if (holder.definition.getKey() == SettingKey.TRANS_CACHE_SIZE_MB) {
                            Context ctx = container.getContext();
                            if (ctx != null) {
                                StorageManager.getInstance(ctx).checkAndTrimTranslationCache(100);
                            }
                            AppCacheDataHelper.notifyAppCacheChanged();
                        } else if (holder.definition.getKey() == SettingKey.AO3_NETWORK_CACHE_SIZE_MB) {
                            Context ctx = container.getContext();
                            if (ctx != null) {
                                StorageManager.getInstance(ctx).checkAndTrimNetworkCache(100);
                            }
                            AppCacheDataHelper.notifyAppCacheChanged();
                        } else if (holder.definition.getKey() == SettingKey.READER_BG_IMAGE || holder.definition.getKey() == SettingKey.AO3_CARD_BG_IMAGE) {
                            Context ctx = container.getContext();
                            if (ctx != null) {
                                ReaderBackgroundManager.getInstance(ctx).pruneUnusedFilesAsync(settingsManager);
                            }
                        }
                        if (changeCallback != null) {
                            changeCallback.onSettingChanged(holder.definition.getKey(), null);
                        }
                        refreshUi();
                    });
                }
            }
        }
        lastBoundContext = settingContext;

        // 若整组在当前作用域下均不支持或全部隐藏，则将外层卡片容器整体隐藏
        boolean anyChildVisible = false;
        for (ItemHolder holder : itemHolders) {
            if (holder.view != null && holder.view.getVisibility() == View.VISIBLE) {
                anyChildVisible = true;
                break;
            }
        }
        container.setVisibility(anyChildVisible ? View.VISIBLE : View.GONE);
        if (container.getParent() instanceof com.google.android.material.card.MaterialCardView) {
            ((com.google.android.material.card.MaterialCardView) container.getParent()).setVisibility(anyChildVisible ? View.VISIBLE : View.GONE);
        }
        isUpdatingUi = false;
    }

    private static final SettingKey[] PROMPT_COMPANION_KEYS = {
            SettingKey.TRANS_PROMPT_BATCH_APPEND,
            SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND
    };

    private boolean isItemCustomized(@Nullable SettingKey key, SettingContext context) {
        if (key == null) return false;
        if (settingsManager.isCustomized(key, context)) {
            return true;
        }
        if (key == SettingKey.TRANS_PROMPT) {
            for (SettingKey companion : PROMPT_COMPANION_KEYS) {
                if (settingsManager.isCustomized(companion, context)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void clearItemOverride(@Nullable SettingKey key, SettingContext context) {
        if (key == null) return;
        if (key == SettingKey.TRANS_PROMPT) {
            settingsManager.batchUpdate(batch -> {
                batch.reset(key, context);
                for (SettingKey companion : PROMPT_COMPANION_KEYS) {
                    batch.reset(companion, context);
                }
            });
        } else {
            settingsManager.reset(key, context);
        }
    }

    public void applyTheme(ThemePalette palette) {
        this.currentPalette = palette;
        if (container != null && palette != null) {
            View blockHeader = container.findViewWithTag("block_header_layout");
            if (blockHeader != null) {
                View divider = blockHeader.findViewWithTag("block_divider");
                if (divider != null) divider.setBackgroundColor(palette.divider);
                TextView tvDesc = blockHeader.findViewWithTag("block_desc");
                if (tvDesc != null) tvDesc.setTextColor(palette.textSecondary);
            }
        }
        for (ItemHolder holder : itemHolders) {
            if (holder.view != null && holder.lastThemedPalette != palette) {
                holder.template.applyTheme(holder.view, palette);
                holder.lastThemedPalette = palette;
            }
        }
    }

    private ItemHolder findHolderByKey(SettingKey key) {
        if (key == null) return null;
        for (ItemHolder holder : itemHolders) {
            if (holder.definition.getKey() == key) {
                return holder;
            }
        }
        return null;
    }
}
