package io.github.lecret4.zreader.theme;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 主题与调色盘全局调度管理器 (ThemeManager)
 * 职责：
 * 1. 集中管理 4 类调色盘（全局App/主页、全局阅读、书架阅读、单本阅读）；
 * 2. 托管 Themable 视图对象的弱引用上报注册，杜绝内存泄漏；
 * 3. 当任何级别的调色盘发生变更时，自动计算受影响范围并精准通知对应 Themable 视图刷新；
 * 4. 提供智能选择器方法（getPalette / getPaletteForDocument 等），让视图无需关心设置层级。
 */
public final class ThemeManager {

    private static volatile ThemeManager sInstance;
    private final Context appContext;
    private final SettingManager settingsManager;
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    private final List<WeakReference<Themable>> registeredThemables = new ArrayList<>();
    private volatile ThemePalette cachedAppPalette;
    private volatile ThemePalette cachedAo3BrowsePalette;
    private volatile ThemePalette cachedReaderGlobalPalette;

    private ThemeManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.settingsManager = SettingManager.getInstance(appContext);

        // 监听设置底层变更
        this.settingsManager.registerListener((settingCtx, changedKeys) -> {
            boolean appChanged = changedKeys.contains(SettingKey.APP_THEME);
            boolean browseChanged = changedKeys.contains(SettingKey.AO3_CARD_FOLLOW_APP_THEME)
                    || changedKeys.contains(SettingKey.AO3_BROWSE_THEME);
            boolean readerChanged = changedKeys.contains(SettingKey.READER_THEME);
            if (!appChanged && !browseChanged && !readerChanged) {
                return;
            }
            invalidatePaletteCache();
            if (appChanged) {
                notifyThemeChanged(ThemeScope.app());
            } else if (browseChanged) {
                notifyThemeChanged(ThemeScope.ao3Browse());
            }
            if (readerChanged) {
                notifyThemeChanged(ThemeScope.readerGlobal());
                if (settingCtx.isSingleBook() && settingCtx.getBookUri() != null) {
                    notifyThemeChanged(ThemeScope.readerBook(settingCtx.getBookUri(), settingCtx.getShelfId()));
                } else if (settingCtx.isShelf() && settingCtx.getShelfId() != null) {
                    notifyThemeChanged(ThemeScope.readerShelf(settingCtx.getShelfId()));
                }
            }
        });
    }

    private void invalidatePaletteCache() {
        cachedAppPalette = null;
        cachedAo3BrowsePalette = null;
        cachedReaderGlobalPalette = null;
    }

    public static ThemeManager getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (ThemeManager.class) {
                if (sInstance == null) {
                    sInstance = new ThemeManager(context);
                }
            }
        }
        return sInstance;
    }

    /**
     * 视图通过此方法向管理器上报自己
     * 1. 记录弱引用（无需担心销毁后内存泄漏）
     * 2. 自动立即为该视图解析适用的 ThemePalette 并执行首次涂色
     */
    public synchronized void register(@NonNull Themable themable) {
        cleanupDeadReferences();
        for (WeakReference<Themable> ref : registeredThemables) {
            if (ref.get() == themable) {
                ThemePalette palette = resolvePalette(themable.getThemeScope());
                themable.applyTheme(palette);
                return;
            }
        }
        registeredThemables.add(new WeakReference<>(themable));
        ThemePalette palette = resolvePalette(themable.getThemeScope());
        themable.applyTheme(palette);
    }

    /**
     * 视图注销（可选，若 Activity 销毁也会被垃圾回收自动清理）
     */
    public synchronized void unregister(@Nullable Themable themable) {
        if (themable == null) return;
        for (Iterator<WeakReference<Themable>> it = registeredThemables.iterator(); it.hasNext(); ) {
            Themable t = it.next().get();
            if (t == null || t == themable) {
                it.remove();
            }
        }
    }

    /**
     * 某项配色变更时，通知所有受影响的视图
     */
    public synchronized void notifyThemeChanged(@NonNull ThemeScope changedScope) {
        if (changedScope.getType() == ThemeScope.Type.APP) {
            cachedAppPalette = null;
            cachedAo3BrowsePalette = null;
        } else if (changedScope.getType() == ThemeScope.Type.AO3_BROWSE) {
            cachedAo3BrowsePalette = null;
        } else if (changedScope.getType() == ThemeScope.Type.READER_GLOBAL) {
            cachedReaderGlobalPalette = null;
        }
        for (Iterator<WeakReference<Themable>> it = registeredThemables.iterator(); it.hasNext(); ) {
            Themable t = it.next().get();
            if (t == null) {
                it.remove();
            } else if (t.getThemeScope().isAffectedBy(changedScope)) {
                ThemePalette palette = resolvePalette(t.getThemeScope());
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                    t.applyTheme(palette);
                } else {
                    mainHandler.post(() -> t.applyTheme(palette));
                }
            }
        }
    }

    /**
     * 根据作用域解析出当前生效的 ThemePalette
     */
    @NonNull
    public ThemePalette resolvePalette(@Nullable ThemeScope scope) {
        if (scope == null || scope.getType() == ThemeScope.Type.APP) {
            return resolveAppPalette();
        }
        if (scope.getType() == ThemeScope.Type.AO3_BROWSE) {
            return resolveAo3BrowsePalette();
        }

        boolean isReaderGlobal = (scope.getType() == ThemeScope.Type.READER_GLOBAL);
        if (isReaderGlobal) {
            ThemePalette cached = cachedReaderGlobalPalette;
            if (cached != null) return cached;
        }

        SettingContext settingCtx;
        if (scope.getType() == ThemeScope.Type.READER_BOOK && scope.getTargetId() != null) {
            settingCtx = SettingContext.forReader(scope.getSecondaryId(), scope.getTargetId());
        } else if (scope.getType() == ThemeScope.Type.READER_SHELF && scope.getTargetId() != null) {
            settingCtx = SettingContext.shelf(scope.getTargetId());
        } else {
            settingCtx = SettingContext.global();
        }

        io.github.lecret4.zreader.settings.model.ThemeSetting themeSetting = settingsManager != null
                ? settingsManager.get(SettingKey.READER_THEME, io.github.lecret4.zreader.settings.model.ThemeSetting.class, settingCtx)
                : null;
        ThemePalette resolved = themeSetting != null ? themeSetting.toThemePalette() : ThemePalette.getDefaultReader();
        if (isReaderGlobal) {
            cachedReaderGlobalPalette = resolved;
        }
        return resolved;
    }

    /**
     * 解析 App 全局界面配色方案
     */
    @NonNull
    public ThemePalette resolveAppPalette() {
        ThemePalette cached = cachedAppPalette;
        if (cached != null) {
            return cached;
        }
        io.github.lecret4.zreader.settings.model.ThemeSetting appTheme = settingsManager != null ? settingsManager.get(SettingKey.APP_THEME) : null;
        ThemePalette resolved = (appTheme != null) ? appTheme.toThemePalette() : ThemePalette.getDefaultApp();
        cachedAppPalette = resolved;
        return resolved;
    }

    // ==================== 智能选择器方法 (极简接入) ====================

    /**
     * 解析 AO3 浏览页面与作品卡片生效的配色方案（跟随 App 主题或使用独立浏览主题）
     */
    @NonNull
    public ThemePalette resolveAo3BrowsePalette() {
        ThemePalette cached = cachedAo3BrowsePalette;
        if (cached != null) {
            return cached;
        }
        boolean followApp = settingsManager == null
                || Boolean.TRUE.equals(settingsManager.get(SettingKey.AO3_CARD_FOLLOW_APP_THEME, Boolean.class, true));
        ThemePalette resolved;
        if (followApp) {
            resolved = resolveAppPalette();
        } else {
            io.github.lecret4.zreader.settings.model.ThemeSetting browseTheme =
                    settingsManager.get(SettingKey.AO3_BROWSE_THEME, io.github.lecret4.zreader.settings.model.ThemeSetting.class);
            resolved = browseTheme != null ? browseTheme.toThemePalette() : resolveAppPalette();
        }
        cachedAo3BrowsePalette = resolved;
        return resolved;
    }

    /**
     * 获取当前 App 主题调色盘
     */
    @NonNull
    public ThemePalette getAppPalette() {
        return resolveAppPalette();
    }

    /**
     * 极简选择器：为阅读中的 Document 自动推导并返回适用的调色盘
     */
    @NonNull
    public ThemePalette getPaletteForDocument(@Nullable Document document) {
        if (document != null && document.getDocumentUri() != null) {
            return resolvePalette(ThemeScope.readerBook(document.getDocumentUri(), null));
        }
        return resolvePalette(ThemeScope.readerGlobal());
    }

    /**
     * 极简选择器：为任意视图自动推导调色盘（默认返回 App 主题）
     */
    @NonNull
    public ThemePalette getPaletteForView(@Nullable View view) {
        return getAppPalette();
    }

    private void cleanupDeadReferences() {
        for (Iterator<WeakReference<Themable>> it = registeredThemables.iterator(); it.hasNext(); ) {
            if (it.next().get() == null) {
                it.remove();
            }
        }
    }
}
