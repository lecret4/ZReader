package io.github.lecret4.zreader.translation.model;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI 接口配置全局管理引擎 (AIProfileManager - v2.4)
 * 职责：
 * 1. 负责多个 AI 接口配置（AIProfile）的全局增删改查与统一加密持久化（委托 IStorageService）；
 * 2. 创建并保存 AI 接口配置这一行为不分全局、书架、单本，在任何生效范围均可见；
 * 3. 自动提供基于二级域名的配置默认命名能力；
 * 4. 首次启动或配置为空时，自动初始化默认空白配置。
 */
public class AIProfileManager {

    private static volatile AIProfileManager instance;
    private static final ExecutorService WARMUP_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ZReader-AIProfileWarmup");
        t.setDaemon(true);
        return t;
    });

    private final IStorageService storage;
    private final List<AIProfile> cachedProfiles = new ArrayList<>();
    private final Object listenersLock = new Object();
    private final List<Runnable> onLoadedListeners = new ArrayList<>();
    private volatile boolean isLoaded = false;
    private volatile boolean warmUpQueued = false;
    private volatile Map<String, AiConfig> resolvedAiConfigMap = Collections.emptyMap();
    private volatile AiConfig defaultResolvedAiConfig = new AiConfig();

    private AIProfileManager(@NonNull IStorageService storage) {
        this.storage = storage;
    }

    public static AIProfileManager getInstance(Context context) {
        if (instance == null) {
            synchronized (AIProfileManager.class) {
                if (instance == null) {
                    instance = new AIProfileManager(StorageManager.getInstance(context));
                }
            }
        }
        return instance;
    }

    @NonNull
    public static AIProfileManager createForTesting(@NonNull IStorageService storage) {
        return new AIProfileManager(storage);
    }

    /**
     * 获取所有已保存的 AI 接口配置列表（按保存顺序）
     */
    public synchronized List<AIProfile> getAllProfiles() {
        ensureLoaded();
        List<AIProfile> copy = new ArrayList<>();
        for (AIProfile p : cachedProfiles) {
            copy.add(new AIProfile(p));
        }
        return copy;
    }

    /**
     * 根据 ID 获取特定的 AI 接口配置
     * 若未找到，返回列表第一个或默认配置
     */
    public synchronized AIProfile getProfile(String id) {
        ensureLoaded();
        if (id != null && !id.trim().isEmpty()) {
            for (AIProfile p : cachedProfiles) {
                if (id.equals(p.getId())) {
                    return new AIProfile(p);
                }
            }
        }
        if (!cachedProfiles.isEmpty()) {
            return new AIProfile(cachedProfiles.get(0));
        }
        return createDefaultProfile();
    }

    /**
     * 保存或更新一个配置
     */
    public synchronized AIProfile saveOrUpdateProfile(AIProfile profile) {
        if (profile == null) return null;
        ensureLoaded();

        if (profile.getName() == null || profile.getName().trim().isEmpty()) {
            profile.setName(AIProfileUtils.extractDefaultName(profile.getEndpoint()));
        }

        int index = -1;
        for (int i = 0; i < cachedProfiles.size(); i++) {
            if (cachedProfiles.get(i).getId().equals(profile.getId())) {
                index = i;
                break;
            }
        }

        if (index >= 0) {
            cachedProfiles.set(index, new AIProfile(profile));
        } else {
            cachedProfiles.add(new AIProfile(profile));
        }

        persistProfiles();
        return new AIProfile(profile);
    }

    /**
     * 新建并保存一个 AI 接口配置
     *
     * @param name     配置名称（可选，留空则自动提取 API 请求地址的二级域名）
     * @param endpoint API 请求地址
     * @param apiKey   API Key
     * @param model    模型名称
     * @return 新建的 AIProfile 实体
     */
    public synchronized AIProfile createProfile(String name, String endpoint, String apiKey, String model) {
        String finalName = (name != null) ? name.trim() : "";
        if (finalName.isEmpty()) {
            finalName = AIProfileUtils.extractDefaultName(endpoint);
        }

        AIProfile profile = new AIProfile(null, finalName, endpoint, apiKey, model);
        return saveOrUpdateProfile(profile);
    }

    /**
     * 更新指定 ID 的配置内容
     */
    public synchronized boolean updateProfile(String id, String name, String endpoint, String apiKey, String model) {
        if (id == null) return false;
        ensureLoaded();

        for (AIProfile p : cachedProfiles) {
            if (id.equals(p.getId())) {
                if (name != null && !name.trim().isEmpty()) {
                    p.setName(name.trim());
                }
                if (endpoint != null) {
                    p.setEndpoint(endpoint.trim());
                }
                if (apiKey != null) {
                    p.setApiKey(apiKey.trim());
                }
                if (model != null) {
                    p.setModel(model.trim());
                }
                persistProfiles();
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static String getBlankDefaultProfileName() {
        android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null)
                ? ctx.getString(io.github.lecret4.zreader.R.string.ai_profile_default_name)
                : "Default";
    }

    /**
     * 删除指定 ID 的配置
     * 允许删除最后一个配置；若全部删除，自动生成一个名称为“默认配置”的空白配置
     */
    public synchronized boolean deleteProfile(String id) {
        if (id == null) return false;
        ensureLoaded();

        boolean removed = false;
        for (int i = 0; i < cachedProfiles.size(); i++) {
            if (id.equals(cachedProfiles.get(i).getId())) {
                cachedProfiles.remove(i);
                removed = true;
                break;
            }
        }

        if (cachedProfiles.isEmpty()) {
            createBlankDefaultProfile();
        } else if (removed) {
            persistProfiles();
        }
        return removed;
    }

    public synchronized AIProfile createBlankDefaultProfile() {
        AIProfile blank = new AIProfile(
                java.util.UUID.randomUUID().toString(),
                getBlankDefaultProfileName(),
                "",
                "",
                ""
        );
        cachedProfiles.add(blank);
        persistProfiles();
        return new AIProfile(blank);
    }

    public boolean isLoaded() {
        return isLoaded;
    }

    /**
     * 在后台线程异步预热加密配置，避免首次进入设置页时阻塞主线程解密 EncryptedSharedPreferences。
     */
    public void warmUpAsync() {
        if (isLoaded || warmUpQueued) {
            return;
        }
        warmUpQueued = true;
        try {
            WARMUP_EXECUTOR.execute(() -> {
                synchronized (AIProfileManager.this) {
                    ensureLoaded();
                }
            });
        } catch (Throwable ignored) {
            warmUpQueued = false;
        }
    }

    /**
     * 注册配置加载完成回调；若已加载则立即同步执行，否则在异步预热完成后切回主线程回调。
     */
    public void runWhenLoaded(@NonNull Runnable callback) {
        if (isLoaded) {
            callback.run();
            return;
        }
        boolean alreadyLoaded = false;
        synchronized (listenersLock) {
            if (isLoaded) {
                alreadyLoaded = true;
            } else {
                onLoadedListeners.add(callback);
            }
        }
        if (alreadyLoaded) {
            callback.run();
        } else {
            warmUpAsync();
        }
    }

    private void ensureLoaded() {
        if (isLoaded) return;
        cachedProfiles.clear();
        String jsonStr = storage.loadAiProfilesJson();
        if (jsonStr != null && !jsonStr.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(jsonStr);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj != null) {
                        AIProfile p = AIProfile.fromJson(obj);
                        if (p != null) {
                            cachedProfiles.add(p);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (cachedProfiles.isEmpty()) {
            cachedProfiles.add(createDefaultProfile());
            persistProfiles();
        } else {
            rebuildResolvedAiConfigCache();
        }

        isLoaded = true;
        dispatchLoadedListeners();
    }

    private void dispatchLoadedListeners() {
        List<Runnable> toRun;
        synchronized (listenersLock) {
            if (onLoadedListeners.isEmpty()) {
                return;
            }
            toRun = new ArrayList<>(onLoadedListeners);
            onLoadedListeners.clear();
        }
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper != null && Looper.myLooper() != mainLooper) {
                new Handler(mainLooper).post(() -> {
                    for (Runnable r : toRun) {
                        r.run();
                    }
                });
                return;
            }
        } catch (Throwable ignored) {}
        for (Runnable r : toRun) {
            r.run();
        }
    }

    @NonNull
    public AiConfig resolveAiConfig(@Nullable String profileId) {
        if (!isLoaded) {
            synchronized (this) {
                ensureLoaded();
            }
        }
        Map<String, AiConfig> map = this.resolvedAiConfigMap;
        if (profileId != null && !profileId.trim().isEmpty()) {
            AiConfig found = map.get(profileId);
            if (found != null) {
                return found;
            }
        }
        return this.defaultResolvedAiConfig;
    }

    private void rebuildResolvedAiConfigCache() {
        Map<String, AiConfig> nextMap = new HashMap<>(Math.max(4, cachedProfiles.size() * 2));
        AiConfig first = null;
        for (AIProfile p : cachedProfiles) {
            AiConfig cfg = new AiConfig(p.getId(), p.getEndpoint(), p.getApiKey(), p.getModel());
            if (first == null) {
                first = cfg;
            }
            if (p.getId() != null) {
                nextMap.put(p.getId(), cfg);
            }
        }
        this.defaultResolvedAiConfig = (first != null) ? first : new AiConfig();
        this.resolvedAiConfigMap = Collections.unmodifiableMap(nextMap);
    }

    private AIProfile createDefaultProfile() {
        return new AIProfile(
                java.util.UUID.randomUUID().toString(),
                getBlankDefaultProfileName(),
                "",
                "",
                ""
        );
    }

    private void persistProfiles() {
        rebuildResolvedAiConfigCache();
        JSONArray arr = new JSONArray();
        for (AIProfile p : cachedProfiles) {
            arr.put(p.toJson());
        }
        storage.saveAiProfiles(arr.toString(), null);
    }
}
