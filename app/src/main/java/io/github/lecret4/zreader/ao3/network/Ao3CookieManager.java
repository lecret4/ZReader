package io.github.lecret4.zreader.ao3.network;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;

/**
 * AO3 专用 Cookie 管理器 (Ao3CookieManager)
 * 职责：
 * 1. 实现 OkHttp 的 CookieJar 接口；
 * 2. 通过 IStorageService 加密持久化与保活关键凭据（如 cf_clearance, otwarchive_session, view_adult 等）；
 * 3. 与 WebKit CookieManager 双向同步通过 Storage 统一调度，支持 WebView 登录与 Cloudflare 穿盾凭据采集。
 */
public class Ao3CookieManager implements CookieJar {

    private static final String TAG = "Ao3CookieManager";
    public static final String AO3_DOMAIN = "archiveofourown.org";

    private static volatile Ao3CookieManager sInstance;

    private final IStorageService storage;
    private final Map<String, List<Cookie>> memoryStore = new ConcurrentHashMap<>();
    private final Map<String, List<Cookie>> guestMemoryStore = new ConcurrentHashMap<>();
    private volatile boolean temporaryGuestMode = false;

    public static Ao3CookieManager getInstance(Context context) {
        if (sInstance == null) {
            synchronized (Ao3CookieManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3CookieManager(StorageManager.getInstance(context));
                }
            }
        }
        return sInstance;
    }

    Ao3CookieManager(@NonNull IStorageService storage) {
        this.storage = storage;
        loadFromStorage();
    }

    @NonNull
    public static Ao3CookieManager createForTesting(@NonNull IStorageService storage) {
        return new Ao3CookieManager(storage);
    }

    private Map<String, List<Cookie>> activeStore() {
        return temporaryGuestMode ? guestMemoryStore : memoryStore;
    }

    public synchronized boolean isTemporaryGuestMode() {
        return temporaryGuestMode;
    }

    public synchronized void setTemporaryGuestMode(boolean guestMode) {
        if (guestMode && !hasStoredSessionCookie()) {
            guestMode = false;
        }
        if (this.temporaryGuestMode == guestMode) {
            return;
        }
        this.temporaryGuestMode = guestMode;
        try {
            storage.saveAo3TempGuestMode(guestMode, true);
        } catch (Throwable e) {
            safeLogE(TAG, "Failed saving temp guest mode flag", e);
        }
        syncToWebKit();
        safeLogD(TAG, "Switched cookie store mode: temporaryGuestMode=" + guestMode);
    }

    @Override
    public synchronized void saveFromResponse(@NonNull HttpUrl url, @NonNull List<Cookie> cookies) {
        if (cookies.isEmpty()) return;
        String host = url.host();
        Map<String, List<Cookie>> store = activeStore();
        List<Cookie> list = store.computeIfAbsent(host, k -> new ArrayList<>());
        long now = System.currentTimeMillis();

        for (Cookie newCookie : cookies) {
            list.removeIf(old -> old.name().equalsIgnoreCase(newCookie.name()));
            boolean isExpired = newCookie.persistent() && newCookie.expiresAt() <= now;
            if (!isExpired && newCookie.value() != null && !newCookie.value().trim().isEmpty()) {
                list.add(newCookie);
            }
        }

        saveStoreToStorage(store, temporaryGuestMode);
        syncToWebKit();
    }

    @NonNull
    @Override
    public synchronized List<Cookie> loadForRequest(@NonNull HttpUrl url) {
        String host = url.host();
        List<Cookie> matched = new ArrayList<>();

        for (Map.Entry<String, List<Cookie>> entry : activeStore().entrySet()) {
            if (host.endsWith(entry.getKey()) || entry.getKey().endsWith(host)) {
                matched.addAll(entry.getValue());
            }
        }

        // 仅在真正发出 AO3 网络请求时动态附带成人确认与条款默认值，不污染本地“已保存 Cookie”状态
        if (host.endsWith(AO3_DOMAIN)) {
            appendDefaultRequestCookiesIfAbsent(matched);
        }

        return matched;
    }

    public static void appendDefaultRequestCookiesIfAbsent(@NonNull List<Cookie> cookies) {
        boolean hasViewAdult = false;
        boolean hasTos = false;
        for (Cookie c : cookies) {
            if ("view_adult".equalsIgnoreCase(c.name())) hasViewAdult = true;
            if ("accepted_tos".equalsIgnoreCase(c.name())) hasTos = true;
        }
        if (!hasViewAdult) {
            cookies.add(new Cookie.Builder()
                    .domain(AO3_DOMAIN)
                    .path("/")
                    .name("view_adult")
                    .value("true")
                    .build());
        }
        if (!hasTos) {
            cookies.add(new Cookie.Builder()
                    .domain(AO3_DOMAIN)
                    .path("/")
                    .name("accepted_tos")
                    .value("20180523")
                    .build());
        }
    }

    /**
     * 从 WebKit CookieManager 同步读取最新 Cookie（统一经由 IStorageService）
     */
    public synchronized void syncFromWebKit(String url) {
        try {
            Map<String, String> parsedCookies = storage.readCookiesFromWebKit(url);
            if (parsedCookies.isEmpty()) {
                return;
            }

            HttpUrl httpUrl = HttpUrl.parse(url);
            String domain = httpUrl != null ? httpUrl.host() : AO3_DOMAIN;
            Map<String, List<Cookie>> store = activeStore();
            mergeCookiesIntoStore(store, domain, parsedCookies);

            saveStoreToStorage(store, temporaryGuestMode);
            safeLogD(TAG, "Successfully synced cookies from WebKit for domain: " + domain);
        } catch (Throwable e) {
            safeLogE(TAG, "Error syncing from WebKit", e);
        }
    }

    /**
     * 打开内置登录页前预置 WebKit Cookie：仅同步非认证 Cookie（如 cf_clearance），
     * 并主动清除 WebKit 中残留的旧会话/游客凭据，防止与新登录会话冲突产生重复 Cookie。
     */
    public synchronized void prepareWebKitForLogin() {
        try {
            Map<String, List<Cookie>> active = activeStore();
            List<String> nonAuthHeaders = new ArrayList<>();
            for (List<Cookie> cookies : active.values()) {
                if (cookies != null) {
                    for (Cookie c : cookies) {
                        if (!isAuthCookieName(c.name())) {
                            nonAuthHeaders.add(c.toString());
                        }
                    }
                }
            }
            Set<String> knownNames = collectAllKnownCookieNames();
            storage.syncCookiesToWebKit(AO3_DOMAIN, nonAuthHeaders, knownNames);
        } catch (Throwable e) {
            safeLogE(TAG, "Error preparing WebKit for login", e);
        }
    }

    /**
     * 登录成功确认后，从 WebKit 读取并提交已登录凭据到主存储区（强制退出临时游客态）。
     * 返回主存储区是否已成功捕获有效的 _otwarchive_session。
     */
    public synchronized boolean commitLoginCookiesFromWebKit(@NonNull Collection<String> urls) {
        try {
            if (temporaryGuestMode) {
                temporaryGuestMode = false;
                try {
                    storage.saveAo3TempGuestMode(false, true);
                } catch (Throwable e) {
                    safeLogE(TAG, "Failed clearing temp guest mode during login commit", e);
                }
            }

            Map<String, String> merged = new LinkedHashMap<>();
            Map<String, String> canonicalNames = new LinkedHashMap<>();
            for (String url : urls) {
                if (url == null || url.trim().isEmpty()) continue;
                Map<String, String> parsed = storage.readCookiesFromWebKit(url);
                for (Map.Entry<String, String> entry : parsed.entrySet()) {
                    String name = entry.getKey();
                    String value = entry.getValue();
                    if (name == null || name.trim().isEmpty() || value == null || value.trim().isEmpty()) {
                        continue;
                    }
                    String lower = name.trim().toLowerCase(Locale.ROOT);
                    String existingKey = canonicalNames.get(lower);
                    if (existingKey != null && !existingKey.equals(name)) {
                        merged.remove(existingKey);
                    }
                    canonicalNames.put(lower, name.trim());
                    merged.put(name.trim(), value.trim());
                }
            }

            if (!merged.isEmpty()) {
                for (String name : merged.keySet()) {
                    removeCookieByNameFromStore(memoryStore, name);
                }
                mergeCookiesIntoStore(memoryStore, AO3_DOMAIN, merged);
                saveStoreToStorage(memoryStore, false);
                safeLogD(TAG, "Committed authenticated cookies from WebKit: count=" + merged.size());
            }
        } catch (Throwable e) {
            safeLogE(TAG, "Error committing login cookies from WebKit", e);
        }
        return hasStoredSessionCookie();
    }

    /**
     * 将当前激活存储区（登录态或临时游客态）的 Cookie 同步到 WebKit CookieManager，并清理非激活存储区残留凭据
     */
    public synchronized void syncToWebKit() {
        try {
            Map<String, List<Cookie>> active = activeStore();
            List<String> activeHeaders = new ArrayList<>();
            for (List<Cookie> cookies : active.values()) {
                if (cookies != null) {
                    for (Cookie c : cookies) {
                        activeHeaders.add(c.toString());
                    }
                }
            }

            Set<String> knownNames = collectAllKnownCookieNames();
            storage.syncCookiesToWebKit(AO3_DOMAIN, activeHeaders, knownNames);
        } catch (Throwable e) {
            safeLogE(TAG, "Error syncing to WebKit", e);
        }
    }

    private static void mergeCookiesIntoStore(@NonNull Map<String, List<Cookie>> store,
                                              @NonNull String domain,
                                              @NonNull Map<String, String> parsedCookies) {
        List<Cookie> list = store.computeIfAbsent(domain, k -> new ArrayList<>());
        for (Map.Entry<String, String> entry : parsedCookies.entrySet()) {
            String name = entry.getKey();
            String value = entry.getValue();
            if (name == null || name.isEmpty()) continue;

            list.removeIf(old -> old.name().equalsIgnoreCase(name));
            if (value != null && !value.isEmpty()) {
                Cookie cookie = buildCookieFromWebKit(domain, name, value);
                list.add(cookie);
            }
        }
    }

    private static void removeCookieByNameFromStore(@NonNull Map<String, List<Cookie>> store,
                                                    @NonNull String name) {
        for (List<Cookie> list : store.values()) {
            if (list != null) {
                list.removeIf(old -> old.name().equalsIgnoreCase(name));
            }
        }
    }

    @NonNull
    private static Cookie buildCookieFromWebKit(@NonNull String domain,
                                                @NonNull String name,
                                                @NonNull String value) {
        Cookie.Builder builder = new Cookie.Builder()
                .path("/")
                .name(name)
                .value(value);
        if (isDomainCookieName(name)) {
            builder.domain(domain);
        } else {
            builder.hostOnlyDomain(domain);
        }
        return builder.build();
    }

    private static boolean isAuthCookieName(@Nullable String name) {
        if (name == null) return false;
        String lower = name.trim().toLowerCase(Locale.ROOT);
        return "_otwarchive_session".equals(lower)
                || "remember_user_token".equals(lower)
                || "user_credentials".equals(lower);
    }

    private static boolean isDomainCookieName(@Nullable String name) {
        if (name == null) return false;
        String lower = name.trim().toLowerCase(Locale.ROOT);
        return "cf_clearance".equals(lower)
                || "__cf_bm".equals(lower)
                || "__cflb".equals(lower)
                || "_cfuvid".equals(lower);
    }

    @NonNull
    private Set<String> collectAllKnownCookieNames() {
        Set<String> knownNames = new HashSet<>();
        knownNames.add("_otwarchive_session");
        knownNames.add("remember_user_token");
        knownNames.add("user_credentials");
        knownNames.add("cf_clearance");
        knownNames.add("__cf_bm");
        knownNames.add("view_adult");
        knownNames.add("accepted_tos");
        collectCookieNames(memoryStore, knownNames);
        collectCookieNames(guestMemoryStore, knownNames);
        return knownNames;
    }

    /**
     * 清除当前激活存储区失效的 Cloudflare 穿盾凭据 (cf_clearance)
     */
    public synchronized void clearCfClearance() {
        Map<String, List<Cookie>> store = activeStore();
        for (List<Cookie> list : store.values()) {
            if (list != null) {
                list.removeIf(c -> "cf_clearance".equalsIgnoreCase(c.name()));
            }
        }
        saveStoreToStorage(store, temporaryGuestMode);
        safeLogD(TAG, "Cleared cf_clearance from active Ao3CookieManager store");
    }

    /**
     * 判断当前激活存储区是否已捕获有效的 Cloudflare 穿盾凭据 (cf_clearance)
     */
    public synchronized boolean hasCfClearance() {
        return hasCookie("cf_clearance");
    }

    /**
     * 判断当前激活存储区是否存在有效的登录 Session Cookie (_otwarchive_session)
     */
    public synchronized boolean hasSessionCookie() {
        return hasCookie("_otwarchive_session");
    }

    /**
     * 判断主存储区是否仍保留已登录的 Session Cookie（即使当前正处于临时游客切换状态）
     */
    public synchronized boolean hasStoredSessionCookie() {
        return getCookieValueFromStore(memoryStore, "_otwarchive_session") != null;
    }

    /**
     * 获取当前激活存储区指定名称的 Cookie 字符串值
     */
    @Nullable
    public synchronized String getCookieValue(String name) {
        return getCookieValueFromStore(activeStore(), name);
    }

    @Nullable
    private static String getCookieValueFromStore(@NonNull Map<String, List<Cookie>> store, @Nullable String name) {
        if (name == null) return null;
        for (List<Cookie> cookies : store.values()) {
            if (cookies != null) {
                for (Cookie c : cookies) {
                    if (name.equalsIgnoreCase(c.name())) {
                        String val = c.value();
                        return (val != null && !val.trim().isEmpty()) ? val.trim() : null;
                    }
                }
            }
        }
        return null;
    }

    /**
     * 判断当前激活存储区是否存在指定且非空的 Cookie
     */
    public synchronized boolean hasCookie(String name) {
        return getCookieValue(name) != null;
    }

    /**
     * 将当前激活存储区的所有有效 Cookie 合并格式化为单个完整的 Cookie 文本块
     */
    @NonNull
    public synchronized String getFormattedCookieHeader() {
        List<Cookie> allCookies = new ArrayList<>();
        for (List<Cookie> list : activeStore().values()) {
            if (list != null) {
                allCookies.addAll(list);
            }
        }
        return formatCookieHeader(allCookies);
    }

    /**
     * 纯静态格式化 Cookie 列表为标准 Cookie 头字符串（优先排列核心认证及安全 Cookie）
     */
    @NonNull
    public static String formatCookieHeader(@Nullable Collection<Cookie> cookies) {
        if (cookies == null || cookies.isEmpty()) {
            return "";
        }
        Map<String, Cookie> deduped = new LinkedHashMap<>();
        for (Cookie c : cookies) {
            if (c == null || c.name() == null || c.name().trim().isEmpty()) continue;
            if (c.value() == null || c.value().trim().isEmpty()) continue;
            deduped.put(c.name().trim().toLowerCase(Locale.ROOT), c);
        }
        if (deduped.isEmpty()) {
            return "";
        }

        List<Cookie> sorted = new ArrayList<>(deduped.values());
        sorted.sort(Comparator.comparingInt((Cookie c) -> cookiePriority(c.name()))
                .thenComparing(c -> c.name().toLowerCase(Locale.ROOT)));

        StringBuilder sb = new StringBuilder();
        for (Cookie c : sorted) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(c.name().trim()).append("=").append(c.value().trim());
        }
        return sb.toString();
    }

    private static int cookiePriority(@NonNull String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if ("_otwarchive_session".equals(lower)) return 0;
        if ("remember_user_token".equals(lower)) return 1;
        if ("user_credentials".equals(lower)) return 2;
        if ("cf_clearance".equals(lower)) return 3;
        return 10;
    }

    private void saveStoreToStorage(@NonNull Map<String, List<Cookie>> store, boolean isGuestStore) {
        long now = System.currentTimeMillis();
        Set<String> set = new HashSet<>();
        for (List<Cookie> list : store.values()) {
            if (list != null) {
                for (Cookie c : list) {
                    try {
                        JSONObject obj = new JSONObject();
                        obj.put("domain", c.domain());
                        obj.put("path", c.path());
                        obj.put("name", c.name());
                        obj.put("value", c.value());
                        obj.put("hostOnly", c.hostOnly());
                        obj.put("secure", c.secure());
                        obj.put("httpOnly", c.httpOnly());
                        if (c.persistent() && c.expiresAt() > now) {
                            obj.put("expiresAt", c.expiresAt());
                        }
                        set.add(obj.toString());
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        storage.saveAo3CookieSet(isGuestStore, set);
    }

    private void decodeCookiesIntoStore(@NonNull Map<String, List<Cookie>> targetStore, @NonNull Set<String> set) {
        long now = System.currentTimeMillis();
        for (String raw : set) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            try {
                JSONObject obj = new JSONObject(raw);
                String domain = obj.optString("domain", "");
                String path = obj.optString("path", "/");
                String name = obj.optString("name", "");
                String value = obj.optString("value", "");
                if (domain.isEmpty() || name.isEmpty() || value.isEmpty()) {
                    continue;
                }
                boolean hostOnly = obj.optBoolean("hostOnly", !isDomainCookieName(name));
                boolean secure = obj.optBoolean("secure", false);
                boolean httpOnly = obj.optBoolean("httpOnly", false);
                long expiresAt = obj.optLong("expiresAt", -1L);

                Cookie.Builder builder = new Cookie.Builder()
                        .path(path)
                        .name(name)
                        .value(value);
                if (hostOnly) {
                    builder.hostOnlyDomain(domain);
                } else {
                    builder.domain(domain);
                }
                if (secure) {
                    builder.secure();
                }
                if (httpOnly) {
                    builder.httpOnly();
                }
                if (expiresAt > now) {
                    builder.expiresAt(expiresAt);
                }
                Cookie c = builder.build();
                targetStore.computeIfAbsent(domain, k -> new ArrayList<>()).add(c);
            } catch (Exception ignored) {
            }
        }
    }

    private void loadFromStorage() {
        PreferencesStore.CookieStoreState state = storage.loadAo3CookieState();
        decodeCookiesIntoStore(memoryStore, state.mainCookies);
        decodeCookiesIntoStore(guestMemoryStore, state.guestCookies);
        if (state.tempGuestMode && hasStoredSessionCookie()) {
            temporaryGuestMode = true;
        } else {
            temporaryGuestMode = false;
            if (state.tempGuestMode) {
                try {
                    storage.saveAo3TempGuestMode(false, true);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void collectCookieNames(@NonNull Map<String, List<Cookie>> store, @NonNull Set<String> out) {
        for (List<Cookie> list : store.values()) {
            if (list != null) {
                for (Cookie c : list) {
                    if (c.name() != null && !c.name().trim().isEmpty()) {
                        out.add(c.name().trim());
                    }
                }
            }
        }
    }

    /**
     * 清空全部已保存的 AO3 Cookie（包含主存储区、临时游客存储区、cf_clearance 以及 WebView 站点 Cookie）
     */
    public synchronized void clear() {
        Set<String> namesToExpire = collectAllKnownCookieNames();

        memoryStore.clear();
        guestMemoryStore.clear();
        temporaryGuestMode = false;

        try {
            storage.clearAo3Cookies();
        } catch (Throwable e) {
            safeLogE(TAG, "Failed clearing encrypted cookie entries", e);
        }

        try {
            storage.clearAllWebKitCookies(AO3_DOMAIN, namesToExpire);
        } catch (Throwable ignored) {}

        safeLogD(TAG, "Cleared all AO3 cookies from memory, storage, and WebKit");
    }

    private static void safeLogD(String tag, String msg) {
        try {
            Log.d(tag, msg);
        } catch (Throwable ignored) {}
    }

    private static void safeLogE(String tag, String msg, Throwable t) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    UiText.res(R.string.error_src_ao3_cookie), UiText.raw(msg), t);
        } catch (Throwable ignored) {}
        try {
            Log.e(tag, msg, t);
        } catch (Throwable ignored) {}
    }
}
