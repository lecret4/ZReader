package io.github.lecret4.zreader.ao3.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.ao3.ui.Ao3CommentUrlHelper;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.util.AppServices;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AO3 作品链接复制、官网跳转与已安装浏览器查询工具类 (Ao3WorkLinkHelper)
 */
public final class Ao3WorkLinkHelper {

    /**
     * 用于探测设备上通用网页浏览器的中性测试地址（不请求网络，仅用于 PackageManager Intent 解析）。
     */
    private static final String BROWSER_PROBE_URL = "https://example.com";

    private Ao3WorkLinkHelper() {
    }

    public static final class BrowserAppInfo {
        @NonNull public final String packageName;
        @NonNull public final String label;
        @Nullable public final Drawable icon;
        public final boolean isCategoryBrowser;

        public BrowserAppInfo(@NonNull String packageName,
                              @NonNull String label,
                              @Nullable Drawable icon,
                              boolean isCategoryBrowser) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.isCategoryBrowser = isCategoryBrowser;
        }
    }

    @Nullable
    public static String buildWorkUrl(@Nullable Ao3WorkItem work) {
        if (work == null) return null;
        String template = null;
        SettingManager sm = AppServices.getSettingManager();
        if (sm != null) {
            template = sm.get(SettingKey.AO3_CARD_OFFICIAL_LINK_TEMPLATE, String.class,
                    Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE);
        }
        return Ao3OfficialLinkTemplateHelper.renderWorkUrl(template, work);
    }

    @NonNull
    public static String formatTemplateSummary(@Nullable Context context, @Nullable String rawTemplate) {
        if (context == null) return "";
        String trimmed = rawTemplate != null ? rawTemplate.trim() : "";
        if (trimmed.isEmpty() || Ao3OfficialLinkTemplateHelper.DEFAULT_TEMPLATE.equals(trimmed)) {
            return context.getString(R.string.settings_ao3_link_template_summary_default);
        }
        Ao3OfficialLinkTemplateHelper.ParsedTemplate parsed = Ao3OfficialLinkTemplateHelper.parse(trimmed);
        String modeLabel;
        if (parsed.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.NAVIGATE) {
            modeLabel = context.getString(R.string.settings_ao3_link_mode_navigate);
        } else if (parsed.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.DOWNLOAD) {
            modeLabel = context.getString(R.string.settings_ao3_link_mode_download)
                    + " (" + parsed.downloadFormat.toUpperCase(Locale.ROOT) + ")";
        } else {
            modeLabel = context.getString(R.string.settings_ao3_link_mode_body);
        }

        List<String> tags = new ArrayList<>();
        tags.add(modeLabel);
        if (parsed.skipAdultWarning) {
            tags.add(context.getString(R.string.settings_ao3_link_param_skip_adult));
        }
        if (parsed.pageMode == Ao3OfficialLinkTemplateHelper.PageMode.BODY) {
            if (parsed.viewFullWork) {
                tags.add(context.getString(R.string.settings_ao3_link_param_full_work));
            }
            if (parsed.disableStyle) {
                tags.add(context.getString(R.string.settings_ao3_link_param_disable_style));
            }
            if (parsed.jumpToComments) {
                tags.add(context.getString(R.string.settings_ao3_link_param_comments));
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(tags.get(i));
        }
        return sb.toString();
    }

    public static boolean copyWorkLink(@Nullable Context context, @Nullable Ao3WorkItem work) {
        if (context == null || work == null) return false;
        String url = buildWorkUrl(work);
        return copyUrl(context, url);
    }

    public static boolean copyUrl(@Nullable Context context, @Nullable String url) {
        if (context == null || url == null || url.trim().isEmpty()) return false;
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return false;
        cm.setPrimaryClip(ClipData.newPlainText("AO3 Work URL", url.trim()));
        Toast.makeText(context, R.string.ao3_origin_link_copied, Toast.LENGTH_SHORT).show();
        return true;
    }

    public static void openOfficialPage(@Nullable Context context, @Nullable Ao3WorkItem work) {
        if (context == null || work == null) return;
        String url = buildWorkUrl(work);
        if (url == null) return;

        SettingManager sm = AppServices.getSettingManager();
        if (sm == null) {
            try {
                sm = SettingManager.getInstance(context);
            } catch (Exception ignored) {
            }
        }
        String linkTarget = sm != null
                ? sm.get(SettingKey.AO3_CARD_ACTIONS_LINK_TARGET, String.class, SettingDefinitions.AO3_LINK_TARGET_INTERNAL_WEBVIEW)
                : SettingDefinitions.AO3_LINK_TARGET_INTERNAL_WEBVIEW;
        String browserPkg = sm != null
                ? sm.get(SettingKey.AO3_CARD_ACTIONS_BROWSER_PACKAGE, String.class, "")
                : "";

        if (SettingDefinitions.AO3_LINK_TARGET_DEFAULT_BROWSER.equalsIgnoreCase(linkTarget)) {
            openInDefaultBrowser(context, url);
            return;
        }

        if (SettingDefinitions.AO3_LINK_TARGET_SPECIFIC_BROWSER.equalsIgnoreCase(linkTarget)) {
            String trimmedPkg = browserPkg != null ? browserPkg.trim() : "";
            if (!trimmedPkg.isEmpty() && openInSpecificBrowser(context, url, trimmedPkg)) {
                return;
            }
            Toast.makeText(context, R.string.ao3_browser_unavailable_fallback, Toast.LENGTH_SHORT).show();
            openInDefaultBrowser(context, url);
            return;
        }

        Intent webIntent = Ao3OfficialWebActivity.createIntent(context, url, work.getTitle());
        if (!(context instanceof Activity)) {
            webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(webIntent);
    }

    public static boolean openInDefaultBrowser(@Nullable Context context, @Nullable String url) {
        if (context == null || url == null || url.trim().isEmpty()) return false;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.ao3_no_browser_available, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public static boolean openInSpecificBrowser(@Nullable Context context,
                                                @Nullable String url,
                                                @Nullable String packageName) {
        if (context == null || url == null || url.trim().isEmpty()
                || packageName == null || packageName.trim().isEmpty()) {
            return false;
        }
        String pkg = packageName.trim();
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setPackage(pkg);
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        PackageManager pm = context.getPackageManager();
        if (pm == null || intent.resolveActivity(pm) == null) {
            return false;
        }
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }

    @NonNull
    public static List<BrowserAppInfo> queryInstalledBrowsers(@Nullable Context context) {
        if (context == null) return Collections.emptyList();
        PackageManager pm = context.getPackageManager();
        if (pm == null) return Collections.emptyList();

        String selfPackage = context.getPackageName();

        // 1. 先收集显式声明 CATEGORY_APP_BROWSER 的包，用于排序置顶与补全识别
        Set<String> categoryBrowserPackages = new HashSet<>();
        Intent categoryIntent = new Intent(Intent.ACTION_MAIN);
        categoryIntent.addCategory(Intent.CATEGORY_APP_BROWSER);
        List<ResolveInfo> categoryMatches = queryActivitiesCompat(pm, categoryIntent);
        for (ResolveInfo info : categoryMatches) {
            if (info != null && info.activityInfo != null && info.activityInfo.packageName != null) {
                categoryBrowserPackages.add(info.activityInfo.packageName);
            }
        }

        // 2. 查询可响应标准 https 网页链接的所有应用
        Intent viewIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(BROWSER_PROBE_URL));
        viewIntent.addCategory(Intent.CATEGORY_BROWSABLE);
        List<ResolveInfo> viewMatches = queryActivitiesCompat(pm, viewIntent);

        Map<String, BrowserAppInfo> byPackage = new LinkedHashMap<>();
        for (ResolveInfo info : viewMatches) {
            if (info == null || info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg == null || pkg.isEmpty() || pkg.equals(selfPackage)) continue;
            if (!info.activityInfo.exported) continue;
            if (byPackage.containsKey(pkg)) continue;

            CharSequence rawLabel = info.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : "";
            if (label.isEmpty()) {
                label = pkg;
            }
            Drawable icon = null;
            try {
                icon = info.loadIcon(pm);
            } catch (Throwable ignored) {
            }
            byPackage.put(pkg, new BrowserAppInfo(pkg, label, icon, categoryBrowserPackages.contains(pkg)));
        }

        List<BrowserAppInfo> result = new ArrayList<>(byPackage.values());
        Collections.sort(result, new Comparator<BrowserAppInfo>() {
            @Override
            public int compare(BrowserAppInfo a, BrowserAppInfo b) {
                if (a.isCategoryBrowser != b.isCategoryBrowser) {
                    return a.isCategoryBrowser ? -1 : 1;
                }
                int labelCmp = a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT));
                if (labelCmp != 0) return labelCmp;
                return a.packageName.compareTo(b.packageName);
            }
        });
        return result;
    }

    @NonNull
    public static String resolveBrowserDisplayLabel(@Nullable Context context, @Nullable String packageName) {
        if (context == null) return "";
        String pkg = packageName != null ? packageName.trim() : "";
        if (pkg.isEmpty()) {
            return context.getString(R.string.common_none);
        }
        PackageManager pm = context.getPackageManager();
        if (pm == null) {
            return pkg;
        }
        try {
            ApplicationInfo appInfo = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(appInfo);
            String name = label != null ? label.toString().trim() : "";
            return name.isEmpty() ? pkg : name;
        } catch (PackageManager.NameNotFoundException e) {
            return context.getString(R.string.settings_ao3_browser_not_installed_format, pkg);
        }
    }

    @NonNull
    private static List<ResolveInfo> queryActivitiesCompat(@NonNull PackageManager pm, @NonNull Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL));
            }
            return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL);
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }
}
