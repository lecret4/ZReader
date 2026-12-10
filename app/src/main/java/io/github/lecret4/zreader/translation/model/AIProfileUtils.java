package io.github.lecret4.zreader.translation.model;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * AI 接口配置辅助工具类
 * 提供配置默认名称生成（提取 API 请求地址的二级域名，若无法解析则取全部）
 */
public final class AIProfileUtils {

    // 常见双段国家/地区顶级域名 (ccTLD / Second-level domain suffix)
    private static final Set<String> COMPOUND_TLDS = new HashSet<>(Arrays.asList(
            "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
            "co.uk", "org.uk", "me.uk", "net.uk", "ltd.uk", "plc.uk",
            "co.jp", "ne.jp", "ac.jp", "go.jp", "or.jp",
            "com.au", "net.au", "org.au", "edu.au",
            "com.hk", "org.hk", "edu.hk", "net.hk",
            "com.tw", "org.tw", "net.tw", "idv.tw"
    ));

    private AIProfileUtils() {}

    /**
     * 根据 API 请求地址推导默认配置名称：
     * 默认取 API 请求地址的二级域名，如果无法解析出该地址的二级域名，则取其全部。
     * 例如 https://api.chatgpt.com/v1 取 chatgpt 作为默认名。
     *
     * @param endpoint API 请求地址
     * @return 推导出的配置名称
     */
    public static String extractDefaultName(String endpoint) {
        if (endpoint == null || endpoint.trim().isEmpty()) {
            android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            return (ctx != null)
                    ? ctx.getString(io.github.lecret4.zreader.R.string.ai_profile_default_name)
                    : "Default";
        }

        String raw = endpoint.trim();
        String host = null;
        String hostWithPort = null;

        // 尝试用 URI 解析 host
        try {
            String uriStr = raw;
            if (!uriStr.contains("://")) {
                uriStr = "https://" + uriStr;
            }
            URI uri = URI.create(uriStr);
            host = uri.getHost();
            if (host != null) {
                int port = uri.getPort();
                hostWithPort = (port != -1) ? (host + ":" + port) : host;
            }
        } catch (Exception ignored) {
        }

        // URI 解析失败时使用手动截取兜底
        if (host == null || host.isEmpty()) {
            String temp = raw;
            int schemeIdx = temp.indexOf("://");
            if (schemeIdx != -1) {
                temp = temp.substring(schemeIdx + 3);
            }
            int slashIdx = temp.indexOf('/');
            if (slashIdx != -1) {
                temp = temp.substring(0, slashIdx);
            }
            int qIdx = temp.indexOf('?');
            if (qIdx != -1) {
                temp = temp.substring(0, qIdx);
            }
            hostWithPort = temp.trim();
            int colonIdx = temp.indexOf(':');
            if (colonIdx != -1) {
                host = temp.substring(0, colonIdx).trim();
            } else {
                host = temp.trim();
            }
        }

        if (host == null || host.isEmpty()) {
            return raw;
        }

        // 判断是否是纯 IPv4 地址或包含 IPv6
        boolean isIpv4 = host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$");
        boolean isIpv6 = host.startsWith("[") || host.contains(":");
        if (isIpv4 || isIpv6) {
            // 无法解析出二级域名，取其全部
            return (hostWithPort != null && !hostWithPort.isEmpty()) ? hostWithPort : host;
        }

        String[] parts = host.split("\\.");
        if (parts.length < 2) {
            // 如 localhost 或无点的主机名，无法解析二级域名，取其全部
            return (hostWithPort != null && !hostWithPort.isEmpty()) ? hostWithPort : host;
        }

        // 处理复合国家域名，如 xxx.com.cn
        if (parts.length >= 3) {
            String lastTwo = (parts[parts.length - 2] + "." + parts[parts.length - 1]).toLowerCase(Locale.ROOT);
            if (COMPOUND_TLDS.contains(lastTwo)) {
                String sld = parts[parts.length - 3].trim();
                if (!sld.isEmpty()) {
                    return sld;
                }
            }
        }

        // 标准域名：倒数第二段为二级域名，如 api.chatgpt.com -> chatgpt, chatgpt.com -> chatgpt
        String secondLevel = parts[parts.length - 2].trim();
        if (!secondLevel.isEmpty()) {
            return secondLevel;
        }

        return (hostWithPort != null && !hostWithPort.isEmpty()) ? hostWithPort : host;
    }

    /**
     * 别名方法：提取 API 请求地址的二级域名
     */
    public static String extractSecondaryDomain(String endpoint) {
        return extractDefaultName(endpoint);
    }

    /**
     * 计算删除某个配置后应当回退切换的目标配置：
     * 将当前配置切至配置列表中的上一个配置（如果没有上一个，则选择下一个）。
     * 例如，当前有三个配置 [1, 2, 3]：
     * - 如果删的是 1，自动切至 2（因为没有上一个配置了）；
     * - 如果删的是 2，自动切至 1；
     * - 如果删的是 3，自动切至 2。
     *
     * @param allBefore 包含被删除项的完整配置列表
     * @param deletedId 被删除配置的 ID
     * @return 应当切换到的下一个 AIProfile；若删除后列表为空则返回 null
     */
    public static AIProfile calculateFallbackProfileOnDelete(List<AIProfile> allBefore, String deletedId) {
        if (allBefore == null || allBefore.isEmpty() || deletedId == null) {
            return null;
        }
        int deletedIndex = -1;
        for (int i = 0; i < allBefore.size(); i++) {
            if (deletedId.equals(allBefore.get(i).getId())) {
                deletedIndex = i;
                break;
            }
        }
        if (deletedIndex == -1) {
            return allBefore.get(0);
        }

        if (allBefore.size() <= 1) {
            return null;
        }

        if (deletedIndex > 0) {
            // 有上一个配置，选择上一个配置
            return allBefore.get(deletedIndex - 1);
        } else {
            // 没有上一个配置（删的是第 0 项），则选择下一个配置（即第 1 项）
            return allBefore.get(1);
        }
    }
}
