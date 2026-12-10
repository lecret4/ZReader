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
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return new LinkedHashMap<>();
            }
            webkit.flush();
            return parseCookieHeader(webkit.getCookie(url));
        } catch (Throwable e) {
            safeLogE("Error reading cookies from WebKit", e);
            return new LinkedHashMap<>();
        }
    }

    /**
     * 解析 WebKit Cookie 头字符串；若同一 Cookie 名出现多次（如旧域 Cookie 与 host-only Cookie 并存），
     * 优先保留非空值，避免空值条目覆盖有效凭据。
     */
    @NonNull
    public static Map<String, String> parseCookieHeader(@Nullable String cookieHeader) {
        Map<String, String> result = new LinkedHashMap<>();
        if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
            return result;
        }
        Map<String, String> canonicalNames = new LinkedHashMap<>();
        String[] pairs = cookieHeader.split(";");
        for (String pair : pairs) {
            String[] kv = pair.trim().split("=", 2);
            if (kv.length != 2) {
                continue;
            }
            String name = kv[0].trim();
            String value = kv[1].trim();
            if (name.isEmpty()) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            String existingKey = canonicalNames.get(lower);
            if (value.isEmpty() && existingKey != null) {
                String existingVal = result.get(existingKey);
                if (existingVal != null && !existingVal.isEmpty()) {
                    continue;
                }
            }
            if (existingKey != null && !existingKey.equals(name)) {
                result.remove(existingKey);
            }
            canonicalNames.put(lower, name);
            result.put(name, value);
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
                                    @NonNull Collection<String> knownCookieNames) {
        try {
            CookieManager webkit = CookieManager.getInstance();
            if (webkit == null) {
                return;
            }
            webkit.setAcceptCookie(true);
            String url = "https://" + domain;

            Set<String> namesToExpire = collectCookieNamesToExpire(webkit, url, knownCookieNames);
            for (String name : namesToExpire) {
                expireSingleCookie(webkit, url, domain, name);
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
            Set<String> namesToExpire = collectCookieNamesToExpire(webkit, url, knownCookieNames);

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

    @NonNull
    private static Set<String> collectCookieNamesToExpire(@NonNull CookieManager webkit,
                                                          @NonNull String url,
                                                          @NonNull Collection<String> knownCookieNames) {
        Set<String> namesToExpire = new HashSet<>();
        for (String known : knownCookieNames) {
            if (known != null && !known.trim().isEmpty()) {
                namesToExpire.add(known.trim());
            }
        }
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
        return namesToExpire;
    }

    private static void expireSingleCookie(@NonNull CookieManager webkit,
                                           @NonNull String url,
                                           @NonNull String domain,
                                           @NonNull String name) {
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=." + domain);
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=" + domain);
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Secure");
        webkit.setCookie(url, name + "=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/;");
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
