package io.github.lecret4.zreader.storage.web;

import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * WebKit Cookie 持久化同步器 (WebKitStorageHelper)
 *
 * 职责：
 * 集中封装所有对 android.webkit.CookieManager 的读写、域覆盖、过期清除与 flush() 落盘调用，
 * 使上层网络与 WebView 界面代码不直接操作底层 WebKit 持久化存储。
 */
public class WebKitStorageHelper {

    private static final String TAG = "WebKitStorageHelper";

    public void prepareWebViewCookies(@Nullable WebView webView) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return;
            }
            webkit.setAcceptCookie(true);
            if (webView != null) {
                webkit.setAcceptThirdPartyCookies(webView, true);
            }
        } catch (Throwable e) {
            safeLogE("Error configuring WebView cookies", e);
        }
    }

    @NonNull
    public Map<String, String> readCookiesFromWebKit(@NonNull String url) {
        Map<String, String> result = new LinkedHashMap<>();
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return result;
            }
            webkit.flush();
            String cookieHeader = webkit.getCookie(url);
            if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
                return result;
            }
            String[] pairs = cookieHeader.split(";");
            for (String pair : pairs) {
                String[] kv = pair.trim().split("=", 2);
                if (kv.length == 2) {
                    String name = kv[0].trim();
                    String value = kv[1].trim();
                    if (!name.isEmpty()) {
                        result.put(name, value);
                    }
                }
            }
        } catch (Throwable e) {
            safeLogE("Error reading cookies from WebKit", e);
        }
        return result;
    }

    @Nullable
    public String getCookieHeaderFromWebKit(@NonNull String url) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            return webkit != null ? webkit.getCookie(url) : null;
        } catch (Throwable e) {
            safeLogE("Error getting WebKit cookie header", e);
            return null;
        }
    }

    public void flush() {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit != null) {
                webkit.flush();
            }
        } catch (Throwable ignored) {
        }
    }

    public void syncCookiesToWebKit(@NonNull String domain,
                                    @NonNull List<String> activeCookieHeaders,
                                    @NonNull Set<String> activeCookieNamesLower,
                                    @NonNull Collection<String> knownCookieNames) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return;
            }
            webkit.setAcceptCookie(true);
            String url = "https://" + domain;

            Set<String> namesToExpire = new HashSet<>(knownCookieNames);
            String existingWebKit = webkit.getCookie(url);
            if (existingWebKit != null && !existingWebKit.trim().isEmpty()) {
                String[] pairs = existingWebKit.split(";");
                for (String pair : pairs) {
                    String[] kv = pair.trim().split("=", 2);
                    if (kv.length >= 1 && !kv[0].trim().isEmpty()) {
                        namesToExpire.add(kv[0].trim());
                    }
                }
            }

            for (String name : namesToExpire) {
                if (!activeCookieNamesLower.contains(name.toLowerCase(Locale.ROOT))) {
                    expireSingleCookie(webkit, url, domain, name);
                }
            }

            for (String header : activeCookieHeaders) {
                webkit.setCookie(url, header);
            }
            webkit.flush();
        } catch (Throwable e) {
            safeLogE("Error syncing cookies to WebKit", e);
        }
    }

    public void expireCookie(@NonNull String domain, @NonNull String cookieName) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return;
            }
            expireSingleCookie(webkit, "https://" + domain, domain, cookieName);
            webkit.flush();
        } catch (Throwable e) {
            safeLogE("Error expiring WebKit cookie: " + cookieName, e);
        }
    }

    public void clearAllCookiesForDomain(@NonNull String domain, @NonNull Collection<String> knownCookieNames) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return;
            }
            String url = "https://" + domain;
            Set<String> namesToExpire = new HashSet<>(knownCookieNames);
            String existingWebKit = webkit.getCookie(url);
            if (existingWebKit != null && !existingWebKit.trim().isEmpty()) {
                String[] pairs = existingWebKit.split(";");
                for (String pair : pairs) {
                    String[] kv = pair.trim().split("=", 2);
                    if (kv.length >= 1 && !kv[0].trim().isEmpty()) {
                        namesToExpire.add(kv[0].trim());
                    }
                }
            }

            for (String name : namesToExpire) {
                expireSingleCookie(webkit, url, domain, name);
            }
            webkit.removeAllCookies(ignored -> {
                try {
                    webkit.flush();
                } catch (Throwable ignored2) {
                }
            });
            webkit.flush();
        } catch (Throwable e) {
            safeLogE("Error clearing all WebKit cookies", e);
        }
    }

    private static void expireSingleCookie(@NonNull CookieManager webkit,
                                           @NonNull String url,
                                           @NonNull String domain,
                                           @NonNull String name) {
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=." + domain);
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=" + domain);
        webkit.setCookie(url, name + "=; Max-Age=0; Path=/;");
    }

    private static void safeLogE(String msg, Throwable t) {
        try {
            io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                    io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.error_src_webkit_storage),
                    io.github.lecret4.zreader.common.text.UiText.raw(msg),
                    t);
        } catch (Throwable ignored) {
        }
        try {
            Log.e(TAG, msg, t);
        } catch (Throwable ignored) {
        }
    }
}
