package io.github.lecret4.zreader.util;

import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.progress.GlobalProgressVisualHost;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.settings.helper.AppLanguageHelper;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.Shelf;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.translation.service.ITranslationService;
import io.github.lecret4.zreader.translation.service.CompositeTranslationService;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.translation.scheduler.TranslationScheduler;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 全局单例与核心服务集中管理访问门面 (AppServices)
 * 职责：
 * 统一集中管理所有核心服务与单例实例的获取，对外提供统一、规范的访问点，
 * 避免散落在各处零碎调用各种 getInstance(context)，为日后平滑过渡至依赖注入打好基础。
 */
public final class AppServices {

    private static volatile Context appContext;
    private static volatile SettingManager settingsManager;
    private static volatile ShelfManager shelfManager;
    private static volatile ITranslationService translationService;

    private static final ExecutorService HOUSEKEEPING_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ZReader-OrphanReconcile");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicBoolean ORPHAN_RECONCILE_DISPATCHED = new AtomicBoolean(false);

    private AppServices() {}

    public static void init(Context context) {
        if (appContext == null && context != null) {
            synchronized (AppServices.class) {
                if (appContext == null) {
                    appContext = context.getApplicationContext();
                    GlobalProgressVisualHost.init(appContext);
                    io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance(appContext);
                    io.github.lecret4.zreader.log.ErrorLogManager.getInstance().installUncaughtExceptionHandler();
                    io.github.lecret4.zreader.ao3.network.Ao3CloudflareSolver.init(appContext);
                    io.github.lecret4.zreader.translation.model.AIProfileManager.getInstance(appContext).warmUpAsync();
                    scheduleStartupOrphanReconciliation(appContext);
                }
            }
        }
    }

    private static void scheduleStartupOrphanReconciliation(Context ctx) {
        if (ctx == null) return;
        Runnable dispatch = () -> {
            if (ORPHAN_RECONCILE_DISPATCHED.compareAndSet(false, true)) {
                executeStartupOrphanReconciliation(ctx);
            }
        };
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null) {
                Handler mainHandler = new Handler(mainLooper);
                Runnable armIdle = () -> {
                    try {
                        Looper.myQueue().addIdleHandler(() -> {
                            dispatch.run();
                            return false;
                        });
                    } catch (Throwable ignored) {
                        dispatch.run();
                    }
                    mainHandler.postDelayed(dispatch, 2500L);
                };
                if (Looper.myLooper() == mainLooper) {
                    armIdle.run();
                } else {
                    mainHandler.post(armIdle);
                }
                return;
            }
        } catch (Throwable ignored) {}
        dispatch.run();
    }

    private static void executeStartupOrphanReconciliation(Context ctx) {
        HOUSEKEEPING_EXECUTOR.execute(() -> {
            try {
                SettingManager.getInstance(ctx);
                ReadingProgressManager.getInstance(ctx);
                ShelfManager sm = getShelfManager();
                FootprintManager fm = FootprintManager.getInstance(ctx);

                Set<String> activeShelfIds = new HashSet<>();
                Set<String> activeBookUris = new HashSet<>();
                if (sm != null) {
                    for (Shelf s : sm.getAllShelves()) {
                        if (s == null) continue;
                        if (s.getId() != null && !s.getId().trim().isEmpty()) {
                            activeShelfIds.add(s.getId().trim());
                        }
                        for (ShelfBook b : s.getBooks()) {
                            if (b != null && b.getUri() != null && !b.getUri().trim().isEmpty()) {
                                activeBookUris.add(b.getUri().trim());
                            }
                        }
                    }
                }
                if (fm != null) {
                    for (FootprintBook fb : fm.getAllFootprints()) {
                        if (fb != null && fb.getUri() != null && !fb.getUri().trim().isEmpty()) {
                            activeBookUris.add(fb.getUri().trim());
                        }
                    }
                }
                StorageManager.getInstance(ctx).reconcileOrphanDataSync(activeShelfIds, activeBookUris);
            } catch (Throwable ignored) {
            }
        });
    }

    public static Context getAppContext() {
        return appContext;
    }

    /**
     * 获取随当前应用语言设置包装后的 Application Context（用于后台服务/无 Activity 场景解析多语言资源）。
     */
    @Nullable
    public static Context getLocalizedAppContext() {
        return AppLanguageHelper.wrapAppContextForCurrentLocale(appContext);
    }

    /**
     * 当应用界面语言变更时刷新所有依赖语言或动态默认值的全局缓存。
     */
    public static void refreshLocaleSensitiveCaches() {
        io.github.lecret4.zreader.common.text.UiText.clearLocaleContextCache();
        SettingManager sm = settingsManager;
        if (sm != null) {
            sm.invalidateSnapshotsForLocaleChange();
        }
    }

    public static SettingManager getSettingManager() {
        if (settingsManager == null) {
            synchronized (AppServices.class) {
                if (settingsManager == null) {
                    settingsManager = SettingManager.getInstance(appContext);
                }
            }
        }
        return settingsManager;
    }

    public static ShelfManager getShelfManager() {
        if (shelfManager == null) {
            synchronized (AppServices.class) {
                if (shelfManager == null) {
                    shelfManager = ShelfManager.getInstance(appContext);
                }
            }
        }
        return shelfManager;
    }

    private static volatile TranslationRepository translationRepository;
    private static volatile TranslationScheduler translationScheduler;

    public static ITranslationService getTranslationService() {
        if (translationService == null) {
            synchronized (AppServices.class) {
                if (translationService == null) {
                    translationService = CompositeTranslationService.getInstance();
                }
            }
        }
        return translationService;
    }

    public static ITranslationService getCoordinatorTranslationService() {
        ITranslationService current = translationService;
        if (current != null && !(current instanceof CompositeTranslationService)) {
            return current;
        }
        return CompositeTranslationService.getGlossaryInstance();
    }

    public static void setTranslationService(ITranslationService customService) {
        synchronized (AppServices.class) {
            translationService = customService;
        }
    }

    public static TranslationRepository getTranslationRepository() {
        if (translationRepository == null) {
            synchronized (AppServices.class) {
                if (translationRepository == null) {
                    translationRepository = TranslationRepository.getInstance();
                }
            }
        }
        return translationRepository;
    }

    public static TranslationScheduler getTranslationScheduler() {
        if (translationScheduler == null) {
            synchronized (AppServices.class) {
                if (translationScheduler == null) {
                    translationScheduler = TranslationScheduler.getInstance();
                }
            }
        }
        return translationScheduler;
    }

    public static TranslationCoordinator getTranslationCoordinator() {
        return TranslationCoordinator.getInstance();
    }

    public static void cancelScheduledTranslations(@Nullable TranslationScheduler extraScheduler) {
        TranslationScheduler globalScheduler = getTranslationScheduler();
        if (globalScheduler != null) {
            globalScheduler.cancelAllTasks();
        }
        if (extraScheduler != null && extraScheduler != globalScheduler) {
            extraScheduler.cancelAllTasks();
        }
    }

    public static void onTranslationCacheCleared(@Nullable TranslationScheduler extraScheduler) {
        cancelScheduledTranslations(extraScheduler);
        TranslationRepository instanceRepo = TranslationRepository.getInstance();
        TranslationRepository serviceRepo = getTranslationRepository();
        if (instanceRepo != null) {
            instanceRepo.markBackingStoreCleared();
            instanceRepo.notifyCacheCleared();
        }
        if (serviceRepo != null && serviceRepo != instanceRepo) {
            serviceRepo.markBackingStoreCleared();
            serviceRepo.notifyCacheCleared();
        }
    }

    public static FootprintManager getFootprintManager() {
        return FootprintManager.getInstance(appContext);
    }

    public static ProgressVisualManager getProgressVisualManager() {
        return ProgressVisualManager.getInstance();
    }

}

