package io.github.lecret4.zreader.reader.ao3.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * AO3 官网评论区跳转 URL 构造与章节定位辅助类 (Ao3CommentUrlHelper)
 */
public final class Ao3CommentUrlHelper {

    public static final String AO3_BASE_URL = "https://archiveofourown.org";
    private static final String AO3_HOST = "archiveofourown.org";

    private Ao3CommentUrlHelper() {}

    @Nullable
    public static String normalizeId(@Nullable String rawId) {
        if (rawId == null) return null;
        String trimmed = rawId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 构造作品或指定章节的 AO3 官网评论区 URL。
     */
    @Nullable
    public static String buildCommentSectionUrl(@Nullable String workId, @Nullable String chapterId) {
        String cleanWorkId = normalizeId(workId);
        if (cleanWorkId == null) return null;

        String cleanChapterId = normalizeId(chapterId);
        if (cleanChapterId != null) {
            return AO3_BASE_URL + "/works/" + cleanWorkId + "/chapters/" + cleanChapterId
                    + "?show_comments=true&view_adult=true#comments";
        }
        return AO3_BASE_URL + "/works/" + cleanWorkId
                + "?show_comments=true&view_adult=true#comments";
    }

    /**
     * 构造多章作品章节导航页 URL（当本地尚未缓存 chapterId 时，在全屏 WebView 中作为首跳解析章节 ID）。
     */
    @Nullable
    public static String buildChapterNavigateUrl(@Nullable String workId) {
        String cleanWorkId = normalizeId(workId);
        if (cleanWorkId == null) return null;
        return AO3_BASE_URL + "/works/" + cleanWorkId + "/navigate?view_adult=true";
    }

    /**
     * 根据当前掌握的章节信息决策 WebView 初始加载 URL：
     * - 已有 chapterId 或单章作品：直接打开目标评论区；
     * - 多章作品且尚未缓存 chapterId：先进入官网章节索引页，加载完毕后自动跳转对应章节评论区。
     */
    @Nullable
    public static String resolveInitialUrl(@Nullable String workId,
                                           @Nullable String chapterId,
                                           int totalChapterCount) {
        String cleanWorkId = normalizeId(workId);
        if (cleanWorkId == null) return null;

        String cleanChapterId = normalizeId(chapterId);
        if (cleanChapterId != null) {
            return buildCommentSectionUrl(cleanWorkId, cleanChapterId);
        }
        if (totalChapterCount <= 1) {
            return buildCommentSectionUrl(cleanWorkId, null);
        }
        return buildChapterNavigateUrl(cleanWorkId);
    }

    /**
     * 根据 0-based 章节下标从导航页提取出的章节 ID 列表中选取对应 chapterId。
     */
    @Nullable
    public static String pickChapterIdForIndex(@Nullable List<String> chapterIds, int zeroBasedChapterIndex) {
        if (chapterIds == null || chapterIds.isEmpty()) return null;
        if (zeroBasedChapterIndex < 0 || zeroBasedChapterIndex >= chapterIds.size()) {
            return null;
        }
        return normalizeId(chapterIds.get(zeroBasedChapterIndex));
    }

    /**
     * 根据 0-based 章节下标从缓存的 Ao3ChapterEntry 目录列表中解析 chapterId。
     */
    @Nullable
    public static String resolveChapterIdFromEntries(@Nullable List<Ao3ChapterEntry> entries, int zeroBasedChapterIndex) {
        if (entries == null || entries.isEmpty()) return null;
        int oneBased = zeroBasedChapterIndex + 1;
        for (Ao3ChapterEntry entry : entries) {
            if (entry != null && entry.getChapterIndex() == oneBased) {
                return normalizeId(entry.getChapterId());
            }
        }
        if (zeroBasedChapterIndex >= 0 && zeroBasedChapterIndex < entries.size()) {
            Ao3ChapterEntry fallback = entries.get(zeroBasedChapterIndex);
            return fallback != null ? normalizeId(fallback.getChapterId()) : null;
        }
        return null;
    }

    public static boolean isNavigatePageUrl(@Nullable String url, @Nullable String workId) {
        String cleanWorkId = normalizeId(workId);
        if (url == null || cleanWorkId == null) return false;
        URI uri = parseSafeUri(url);
        if (uri == null || !isAo3Host(uri.getHost())) return false;
        String path = normalizePath(uri.getPath());
        return path.equals("/works/" + cleanWorkId + "/navigate");
    }

    public static boolean isTargetCommentPageUrl(@Nullable String url,
                                                 @Nullable String workId,
                                                 @Nullable String resolvedChapterId) {
        String cleanWorkId = normalizeId(workId);
        if (url == null || cleanWorkId == null) return false;
        URI uri = parseSafeUri(url);
        if (uri == null || !isAo3Host(uri.getHost())) return false;

        String path = normalizePath(uri.getPath());
        String cleanChapterId = normalizeId(resolvedChapterId);
        if (cleanChapterId != null) {
            return path.equals("/works/" + cleanWorkId + "/chapters/" + cleanChapterId);
        }
        return path.equals("/works/" + cleanWorkId)
                || path.startsWith("/works/" + cleanWorkId + "/chapters/");
    }

    @Nullable
    private static URI parseSafeUri(@NonNull String url) {
        try {
            return URI.create(url.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isAo3Host(@Nullable String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals(AO3_HOST) || lower.endsWith("." + AO3_HOST);
    }

    @NonNull
    private static String normalizePath(@Nullable String path) {
        if (path == null || path.isEmpty()) return "";
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }
}
