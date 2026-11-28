package io.github.lecret4.zreader.storage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 统一存储 URI 与标识符规范化工具 (StorageUriNormalizer)
 *
 * 职责：
 * 1. 将 local path、file:// URL、百分号编码路径统一转换为标准归一化 Key，消除跨模块匹配偏差；
 * 2. 生成同一本书所有可能存在过的历史键变体（原始 URI、归一化路径、file:// URI），确保删除与迁移彻底；
 * 3. 提供统一 MD5 哈希（与单书配置文件名保持一致）与有效可追踪 URI 校验（过滤 mock://）。
 */
public final class StorageUriNormalizer {

    private StorageUriNormalizer() {
    }

    public static boolean isValidTrackableUri(@Nullable String uri) {
        if (uri == null) {
            return false;
        }
        String trimmed = uri.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        return !trimmed.toLowerCase(Locale.ROOT).startsWith("mock://");
    }

    @Nullable
    public static File resolveLocalFile(@Nullable String fileUri) {
        if (fileUri == null) {
            return null;
        }
        String trimmed = fileUri.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("mock://") || trimmed.startsWith("content://")) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("file://")) {
            String raw = trimmed.substring(7);
            if (raw.toLowerCase(Locale.ROOT).startsWith("localhost/")) {
                raw = raw.substring(9);
            }
            String decoded = decodePercentUtf8(raw);
            if (decoded.matches("^/[a-zA-Z]:[/\\\\].*")) {
                decoded = decoded.substring(1);
            }
            return decoded.isEmpty() ? null : new File(decoded);
        }
        if (lower.startsWith("file:/")) {
            String raw = trimmed.substring(5);
            String decoded = decodePercentUtf8(raw);
            if (decoded.matches("^/[a-zA-Z]:[/\\\\].*")) {
                decoded = decoded.substring(1);
            }
            return decoded.isEmpty() ? null : new File(decoded);
        }
        if (trimmed.startsWith("/") || trimmed.matches("^[a-zA-Z]:[/\\\\].*")) {
            return new File(trimmed);
        }
        return null;
    }

    @NonNull
    public static String normalizeUriKey(@Nullable String uri) {
        if (uri == null) {
            return "";
        }
        String trimmed = uri.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        File local = resolveLocalFile(trimmed);
        if (local != null) {
            String path = local.getPath().replace('\\', '/');
            if (path.matches("^[a-zA-Z]:/.*")) {
                return path.toLowerCase(Locale.ROOT);
            }
            return path;
        }
        return trimmed;
    }

    /**
     * 收集同一 URI 可能用于存储键（如进度、章节缓存、单书配置）的所有等价字符串变体
     */
    @NonNull
    public static List<String> collectUriVariants(@Nullable String uri) {
        Set<String> variants = new LinkedHashSet<>();
        if (uri == null) {
            return new ArrayList<>();
        }
        String trimmed = uri.trim();
        if (trimmed.isEmpty()) {
            return new ArrayList<>();
        }
        variants.add(trimmed);

        String normalized = normalizeUriKey(trimmed);
        if (!normalized.isEmpty()) {
            variants.add(normalized);
        }

        File local = resolveLocalFile(trimmed);
        if (local != null) {
            String path = local.getPath().replace('\\', '/');
            variants.add(path);
            variants.add(local.getAbsolutePath());
            if (path.startsWith("/")) {
                variants.add("file://" + path);
            } else if (path.matches("^[a-zA-Z]:/.*")) {
                variants.add("file:///" + path);
            }
            try {
                String canonical = local.getCanonicalPath();
                variants.add(canonical);
                String canonicalForward = canonical.replace('\\', '/');
                variants.add(canonicalForward);
                if (canonicalForward.startsWith("/")) {
                    variants.add("file://" + canonicalForward);
                }
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(variants);
    }

    @NonNull
    public static String decodePercentUtf8(@NonNull String input) {
        if (input.indexOf('%') < 0) {
            return input;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '%' && i + 2 < input.length()) {
                int hi = Character.digit(input.charAt(i + 1), 16);
                int lo = Character.digit(input.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 2;
                    continue;
                }
            }
            byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            out.write(utf8, 0, utf8.length);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    @NonNull
    public static String md5Hex(@NonNull String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(Math.abs(input.hashCode()));
        }
    }
}
