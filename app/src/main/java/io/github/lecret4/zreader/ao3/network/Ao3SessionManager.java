package io.github.lecret4.zreader.ao3.network;

import android.content.Context;
import android.util.Log;

import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.storage.pref.PreferencesStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 用户会话与凭据状态管理器 (Ao3SessionManager)
 * 职责：
 * 1. 监测与维护用户登录态 (依托 Ao3CookieManager 中的 _otwarchive_session)；
 * 2. 缓存与从抓取的网页顶栏节点中自动同步已登录用户的用户名，经由 IStorageService 加密落盘；
 * 3. 记录与持久化游客发表评论时的常用昵称与邮箱；
 * 4. 登出清理操作，彻底清空 Session Cookie 与本地缓存身份。
 */
public class Ao3SessionManager {

    public interface OnSessionChangeListener {
        void onSessionChanged(boolean isLoggedIn, @Nullable String username);
    }

    private static final String TAG = "Ao3SessionManager";

    private static volatile Ao3SessionManager sInstance;

    private final IStorageService storage;
    private final Ao3CookieManager cookieManager;
    private final CopyOnWriteArrayList<OnSessionChangeListener> listeners = new CopyOnWriteArrayList<>();

    private volatile String currentUsername;
    private volatile String cachedGuestName = "";
    private volatile String cachedGuestEmail = "";
    private boolean lastNotifiedLoggedIn;
    private String lastNotifiedUsername;

    public static Ao3SessionManager getInstance(Context context) {
        if (sInstance == null) {
            synchronized (Ao3SessionManager.class) {
                if (sInstance == null) {
                    sInstance = new Ao3SessionManager(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private Ao3SessionManager(Context context) {
        this(StorageManager.getInstance(context), Ao3CookieManager.getInstance(context));
    }

    Ao3SessionManager(@NonNull IStorageService storage,
                      @NonNull Ao3CookieManager cookieManager) {
        this.storage = storage;
        this.cookieManager = cookieManager;
        PreferencesStore.SessionState state = storage.loadAo3SessionState();
        this.currentUsername = state.username;
        this.cachedGuestName = state.guestName != null ? state.guestName : "";
        this.cachedGuestEmail = state.guestEmail != null ? state.guestEmail : "";
        if (this.cookieManager.isTemporaryGuestMode() && !hasAuthenticatedAccount()) {
            this.cookieManager.setTemporaryGuestMode(false);
        }
        this.lastNotifiedLoggedIn = isLoggedIn();
        this.lastNotifiedUsername = getCurrentUsername();
    }

    @NonNull
    public static Ao3SessionManager createForTesting(@NonNull IStorageService storage,
                                                     @NonNull Ao3CookieManager cookieManager) {
        return new Ao3SessionManager(storage, cookieManager);
    }

    public void addListener(@Nullable OnSessionChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnSessionChangeListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private synchronized void notifyIfChanged() {
        boolean nowLoggedIn = isLoggedIn();
        String nowUsername = getCurrentUsername();
        if (nowLoggedIn != lastNotifiedLoggedIn || !Objects.equals(nowUsername, lastNotifiedUsername)) {
            lastNotifiedLoggedIn = nowLoggedIn;
            lastNotifiedUsername = nowUsername;
            for (OnSessionChangeListener listener : listeners) {
                try {
                    listener.onSessionChanged(nowLoggedIn, nowUsername);
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * 判断本机是否已保存有效且未注销的 AO3 账号登录凭据（不受临时切换为游客身份影响）
     */
    public boolean hasAuthenticatedAccount() {
        return cookieManager.hasStoredSessionCookie() && currentUsername != null && !currentUsername.trim().isEmpty();
    }

    /**
     * 判断当前是否被用户暂时切换为游客身份（原登录信息与 Cookie 仍保留）
     */
    public boolean isTemporaryGuestMode() {
        return cookieManager.isTemporaryGuestMode() && hasAuthenticatedAccount();
    }

    /**
     * 在已登录账号与临时游客身份之间快速切换
     */
    public synchronized void setTemporaryGuestMode(boolean guestMode) {
        if (guestMode && !hasAuthenticatedAccount()) {
            guestMode = false;
        }
        cookieManager.setTemporaryGuestMode(guestMode);
        notifyIfChanged();
    }

    /**
     * 判断当前生效身份是否处于登录状态 (必须同时具备有效 Session Cookie、已识别的用户身份且未处于临时游客模式)
     */
    public boolean isLoggedIn() {
        return !isTemporaryGuestMode() && hasAuthenticatedAccount();
    }

    /**
     * 判断当前生效存储区是否已与 AO3 建立会话 (无论是游客会话还是已登录账号会话)
     */
    public boolean hasSessionCookie() {
        return cookieManager.hasSessionCookie();
    }

    /**
     * 判断当前是否处于未登录的游客会话状态 (已分配 _otwarchive_session 但当前未以账号身份生效)
     */
    public boolean isGuestSession() {
        return cookieManager.hasSessionCookie() && !isLoggedIn();
    }

    /**
     * 获取当前生效登录用户的用户名 (未登录、尚未捕获或暂时切换为游客时返回 null)
     */
    @Nullable
    public String getCurrentUsername() {
        if (!isLoggedIn()) {
            return null;
        }
        return currentUsername;
    }

    /**
     * 获取已保留的真实登录用户名（即使当前处于临时游客切换状态也返回原账号用户名）
     */
    @Nullable
    public String getAuthenticatedUsername() {
        if (!hasAuthenticatedAccount()) {
            return null;
        }
        return currentUsername;
    }

    /**
     * 判断提取的用户名是否为合法的用户标识，严格过滤系统保留关键字
     */
    public static boolean isValidUsername(@Nullable String username) {
        if (username == null) return false;
        String clean = username.trim().toLowerCase(java.util.Locale.ROOT);
        if (clean.isEmpty()) return false;
        return !clean.equals("password") && !clean.equals("login") && !clean.equals("logout")
                && !clean.equals("new") && !clean.equals("edit") && !clean.equals("sign_in")
                && !clean.equals("sign_up") && !clean.equals("users")
                && !clean.equals("sessions") && !clean.equals("confirm_logout");
    }

    /**
     * 更新并持久化当前用户名
     */
    public synchronized void updateUsername(@Nullable String username) {
        String clean = (username != null && !username.trim().isEmpty() && isValidUsername(username)) ? username.trim() : null;
        this.currentUsername = clean;
        try {
            storage.saveAo3SessionUsername(clean);
        } catch (Throwable ignored) {}
        if (clean == null && cookieManager.isTemporaryGuestMode()) {
            cookieManager.setTemporaryGuestMode(false);
        }
        notifyIfChanged();
    }

    /**
     * 从抓取的 AO3 真实网页中自动解析并提取当前登录用户身份
     */
    public void updateUserFromHtml(@Nullable Document doc) {
        if (doc == null || isTemporaryGuestMode()) return;
        try {
            // 1. 优先尝试 meta 标记
            Element metaUser = doc.selectFirst("meta[name=current-user]");
            if (metaUser != null) {
                String user = metaUser.attr("content").trim();
                if (isValidUsername(user)) {
                    updateUsername(user);
                    return;
                }
            }

            // 2. 检查顶栏问候语与用户主页链接
            // 仅在明确拥有 #greeting 或 logout 链接时才提取，严格避免匹配游客状态下的登录/找回密码链接
            boolean hasLogout = doc.selectFirst("#header a[href*='/users/logout'], #header form[action*='/users/logout'], a[href*='/users/logout'], form[action*='/users/logout']") != null;
            Element greeting = doc.selectFirst("#greeting");
            if (greeting == null) {
                greeting = doc.selectFirst("li.user.dropdown");
            }
            if (greeting != null && hasLogout) {
                for (Element a : greeting.select("a[href*='/users/']")) {
                    String href = a.attr("href");
                    Matcher m = Pattern.compile("/users/([^/?#]+)").matcher(href);
                    if (m.find()) {
                        String extracted = decodePathSegment(m.group(1));
                        if (isValidUsername(extracted)) {
                            updateUsername(extracted);
                            return;
                        }
                    }
                }
                Matcher greetTextMatcher = Pattern.compile("Hi,\\s*([^!\\r\\n]+?)(?:!|\\r|\\n|$)", Pattern.CASE_INSENSITIVE)
                        .matcher(greeting.text());
                if (greetTextMatcher.find()) {
                    String text = greetTextMatcher.group(1).trim();
                    if (isValidUsername(text)) {
                        updateUsername(text);
                        return;
                    }
                }
            }

            // 3. 若发现明确的 "Log In" 登录入口且没有登出按钮，说明当前网页是以游客身份呈现，复位用户名为游客状态
            Element loginLink = doc.selectFirst("#header a[href*='/users/login'], #login a[href*='/users/login']");
            if (loginLink != null && !hasLogout) {
                updateUsername(null);
            }
        } catch (Exception e) {
            safeLogW(TAG, "Error extracting user info from HTML: " + e.getMessage());
        }
    }

    @NonNull
    private static String decodePathSegment(@NonNull String raw) {
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8.name()).trim();
        } catch (Exception ignored) {
            return raw.trim();
        }
    }

    /**
     * 获取持久化记忆的游客昵称
     */
    @NonNull
    public String getRememberedGuestName() {
        return cachedGuestName != null ? cachedGuestName : "";
    }

    /**
     * 获取持久化记忆的游客邮箱
     */
    @NonNull
    public String getRememberedGuestEmail() {
        return cachedGuestEmail != null ? cachedGuestEmail : "";
    }

    /**
     * 保存游客评论时填写的昵称与邮箱，供后续自动回填
     */
    public synchronized void saveGuestInfo(@Nullable String name, @Nullable String email) {
        if (name != null) {
            this.cachedGuestName = name.trim();
        }
        if (email != null) {
            this.cachedGuestEmail = email.trim();
        }
        storage.saveAo3GuestCommentIdentity(
                name != null ? name.trim() : cachedGuestName,
                email != null ? email.trim() : cachedGuestEmail
        );
    }

    /**
     * 退出登录并清空全部 AO3 Cookie（含登录会话、cf_clearance 与 WebView 站点 Cookie）
     */
    public synchronized void logout() {
        cookieManager.clear();
        updateUsername(null);
        notifyIfChanged();
        safeLogD(TAG, "User logged out and all AO3 cookies cleared");
    }

    private static void safeLogD(String tag, String msg) {
        try {
            Log.d(tag, msg);
        } catch (Throwable ignored) {}
    }

    private static void safeLogW(String tag, String msg) {
        try {
            Log.w(tag, msg);
        } catch (Throwable ignored) {}
    }
}
