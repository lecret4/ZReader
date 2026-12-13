package io.github.lecret4.zreader.ao3.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.ao3.ui.Ao3CommentUrlHelper;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 官网链接模板解析、拼装、校验与渲染助手 (Ao3OfficialLinkTemplateHelper)
 * <p>
 * 支持：
 * 1. 页面模式：正文 (/works/{id})、目录 (/works/{id}/navigate)、下载 (/downloads/{id}/{name}.{ext})；
 * 2. 常用参数双向同步：view_adult=true、view_full_work=true、style=disable、show_comments=true#comments；
 * 3. 保留用户手改的自定义域名（如镜像站）与其它自定义 Query 参数。
 */
public final class Ao3OfficialLinkTemplateHelper {

    public static final String DEFAULT_ORIGIN = Ao3CommentUrlHelper.AO3_BASE_URL;
    public static final String DEFAULT_TEMPLATE = DEFAULT_ORIGIN + "/works/{id}";
    public static final String PLACEHOLDER_ID = "{id}";
    public static final String PLACEHOLDER_TITLE = "{title}";
    public static final String DEFAULT_DOWNLOAD_FORMAT = "epub";
    public static final List<String> DOWNLOAD_FORMATS = Collections.unmodifiableList(
            Arrays.asList("epub", "pdf", "mobi", "azw3", "html")
    );

    private static final Pattern SCHEME_HOST_PATTERN =
            Pattern.compile("^(https?://[^/?#]+)(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOWNLOAD_PATH_PATTERN =
            Pattern.compile("^/downloads/\\{id\\}/([^/?#]+)\\.([a-zA-Z0-9]+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAVIGATE_PATH_PATTERN =
            Pattern.compile("^/works/\\{id\\}/navigate/?$", Pattern.CASE_INSENSITIVE);

    private Ao3OfficialLinkTemplateHelper() {
    }

    public enum PageMode {
        BODY,
        NAVIGATE,
        DOWNLOAD
    }

    public enum ValidationError {
        NONE,
        EMPTY,
        INVALID_SCHEME,
        MISSING_HOST,
        MISSING_ID
    }

    public static final class ParsedTemplate {
        @NonNull public String origin;
        @NonNull public PageMode pageMode;
        @NonNull public String downloadFormat;
        @NonNull public String downloadFileNameStem;
        public boolean skipAdultWarning;
        public boolean viewFullWork;
        public boolean disableStyle;
        public boolean jumpToComments;
        @NonNull public final Map<String, String> extraQueryParams;
        @Nullable public String extraFragment;

        public ParsedTemplate(@NonNull String origin,
                              @NonNull PageMode pageMode,
                              @NonNull String downloadFormat,
                              @NonNull String downloadFileNameStem,
                              boolean skipAdultWarning,
                              boolean viewFullWork,
                              boolean disableStyle,
                              boolean jumpToComments,
                              @Nullable Map<String, String> extraQueryParams,
                              @Nullable String extraFragment) {
            this.origin = origin;
            this.pageMode = pageMode;
            this.downloadFormat = downloadFormat;
            this.downloadFileNameStem = downloadFileNameStem;
            this.skipAdultWarning = skipAdultWarning;
            this.viewFullWork = viewFullWork;
            this.disableStyle = disableStyle;
            this.jumpToComments = jumpToComments;
            this.extraQueryParams = extraQueryParams != null
                    ? new LinkedHashMap<>(extraQueryParams)
                    : new LinkedHashMap<>();
            this.extraFragment = extraFragment;
        }
    }

    @NonNull
    public static ValidationError validateTemplate(@Nullable String rawTemplate) {
        if (rawTemplate == null || rawTemplate.trim().isEmpty()) {
            return ValidationError.EMPTY;
        }
        String trimmed = rawTemplate.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return ValidationError.INVALID_SCHEME;
        }
        Matcher m = SCHEME_HOST_PATTERN.matcher(trimmed);
        if (!m.matches() || m.group(1) == null) {
            return ValidationError.MISSING_HOST;
        }
        String origin = m.group(1);
        int schemeIdx = origin.indexOf("://");
        String host = schemeIdx >= 0 ? origin.substring(schemeIdx + 3).trim() : "";
        if (host.isEmpty()) {
            return ValidationError.MISSING_HOST;
        }
        if (!trimmed.contains(PLACEHOLDER_ID)) {
            return ValidationError.MISSING_ID;
        }
        return ValidationError.NONE;
    }

    @NonNull
    public static ParsedTemplate parse(@Nullable String rawTemplate) {
        String input = (rawTemplate != null && !rawTemplate.trim().isEmpty())
                ? rawTemplate.trim()
                : DEFAULT_TEMPLATE;

        String origin = DEFAULT_ORIGIN;
        String rest = input;
        Matcher originMatcher = SCHEME_HOST_PATTERN.matcher(input);
        if (originMatcher.matches()) {
            String matchedOrigin = originMatcher.group(1);
            if (matchedOrigin != null && !matchedOrigin.trim().isEmpty()) {
                origin = matchedOrigin.trim();
            }
            rest = originMatcher.group(2) != null ? originMatcher.group(2) : "";
        }

        String fragment = null;
        int hashIdx = rest.indexOf('#');
        if (hashIdx >= 0) {
            fragment = rest.substring(hashIdx + 1);
            rest = rest.substring(0, hashIdx);
        }

        String query = null;
        int queryIdx = rest.indexOf('?');
        if (queryIdx >= 0) {
            query = rest.substring(queryIdx + 1);
            rest = rest.substring(0, queryIdx);
        }

        String path = rest.trim();
        PageMode mode = PageMode.BODY;
        String downloadFormat = DEFAULT_DOWNLOAD_FORMAT;
        String downloadStem = "work";

        Matcher dlMatcher = DOWNLOAD_PATH_PATTERN.matcher(path);
        if (dlMatcher.matches()) {
            mode = PageMode.DOWNLOAD;
            String stem = dlMatcher.group(1);
            String ext = dlMatcher.group(2);
            if (stem != null && !stem.trim().isEmpty()) {
                downloadStem = stem.trim();
            }
            if (ext != null && DOWNLOAD_FORMATS.contains(ext.toLowerCase(Locale.ROOT))) {
                downloadFormat = ext.toLowerCase(Locale.ROOT);
            }
        } else if (NAVIGATE_PATH_PATTERN.matcher(path).matches()) {
            mode = PageMode.NAVIGATE;
        }

        boolean skipAdult = false;
        boolean viewFullWork = false;
        boolean disableStyle = false;
        boolean hasShowComments = false;
        Map<String, String> extraParams = new LinkedHashMap<>();

        if (query != null && !query.isEmpty()) {
            String[] pairs = query.split("&");
            for (String pair : pairs) {
                if (pair.isEmpty()) continue;
                int eqIdx = pair.indexOf('=');
                String k = eqIdx >= 0 ? pair.substring(0, eqIdx) : pair;
                String v = eqIdx >= 0 ? pair.substring(eqIdx + 1) : "";
                if ("view_adult".equalsIgnoreCase(k) && "true".equalsIgnoreCase(v)) {
                    skipAdult = true;
                } else if ("view_full_work".equalsIgnoreCase(k) && "true".equalsIgnoreCase(v)) {
                    viewFullWork = true;
                } else if ("style".equalsIgnoreCase(k) && "disable".equalsIgnoreCase(v)) {
                    disableStyle = true;
                } else if ("show_comments".equalsIgnoreCase(k) && "true".equalsIgnoreCase(v)) {
                    hasShowComments = true;
                } else {
                    extraParams.put(k, v);
                }
            }
        }

        boolean hasCommentsFragment = "comments".equalsIgnoreCase(fragment);
        boolean jumpToComments = hasShowComments || hasCommentsFragment;
        String extraFragment = (!hasCommentsFragment && fragment != null && !fragment.trim().isEmpty())
                ? fragment.trim()
                : null;

        return new ParsedTemplate(
                origin,
                mode,
                downloadFormat,
                downloadStem,
                skipAdult,
                viewFullWork,
                disableStyle,
                jumpToComments,
                extraParams,
                extraFragment
        );
    }

    @NonNull
    public static String build(@NonNull ParsedTemplate state) {
        String origin = !state.origin.trim().isEmpty() ? state.origin.trim() : DEFAULT_ORIGIN;
        if (origin.endsWith("/")) {
            origin = origin.substring(0, origin.length() - 1);
        }

        String path;
        if (state.pageMode == PageMode.NAVIGATE) {
            path = "/works/" + PLACEHOLDER_ID + "/navigate";
        } else if (state.pageMode == PageMode.DOWNLOAD) {
            String stem = !state.downloadFileNameStem.trim().isEmpty() ? state.downloadFileNameStem.trim() : "work";
            String fmt = DOWNLOAD_FORMATS.contains(state.downloadFormat.toLowerCase(Locale.ROOT))
                    ? state.downloadFormat.toLowerCase(Locale.ROOT)
                    : DEFAULT_DOWNLOAD_FORMAT;
            path = "/downloads/" + PLACEHOLDER_ID + "/" + stem + "." + fmt;
        } else {
            path = "/works/" + PLACEHOLDER_ID;
        }

        List<String> queryParts = new ArrayList<>();
        if (state.skipAdultWarning) {
            queryParts.add("view_adult=true");
        }
        if (state.pageMode == PageMode.BODY) {
            if (state.viewFullWork) {
                queryParts.add("view_full_work=true");
            }
            if (state.disableStyle) {
                queryParts.add("style=disable");
            }
            if (state.jumpToComments) {
                queryParts.add("show_comments=true");
            }
        }
        for (Map.Entry<String, String> entry : state.extraQueryParams.entrySet()) {
            String k = entry.getKey();
            if (k == null || k.trim().isEmpty()) continue;
            String v = entry.getValue();
            if (v != null && !v.isEmpty()) {
                queryParts.add(k + "=" + v);
            } else {
                queryParts.add(k);
            }
        }

        StringBuilder sb = new StringBuilder(origin).append(path);
        if (!queryParts.isEmpty()) {
            sb.append('?');
            for (int i = 0; i < queryParts.size(); i++) {
                if (i > 0) sb.append('&');
                sb.append(queryParts.get(i));
            }
        }

        if (state.pageMode == PageMode.BODY && state.jumpToComments) {
            sb.append("#comments");
        } else if (state.extraFragment != null && !state.extraFragment.trim().isEmpty()) {
            sb.append('#').append(state.extraFragment.trim());
        }

        return sb.toString();
    }

    @Nullable
    public static String renderWorkUrl(@Nullable String rawTemplate, @Nullable Ao3WorkItem work) {
        if (work == null) return null;
        String cleanId = Ao3CommentUrlHelper.normalizeId(work.getId());
        if (cleanId == null) return null;
        return renderUrl(rawTemplate, cleanId, work.getTitle(), work.isSeriesCard());
    }

    @NonNull
    public static String renderUrl(@Nullable String rawTemplate,
                                   @NonNull String cleanId,
                                   @Nullable String title,
                                   boolean isSeriesCard) {
        String effectiveTemplate = (validateTemplate(rawTemplate) == ValidationError.NONE)
                ? rawTemplate.trim()
                : DEFAULT_TEMPLATE;

        if (isSeriesCard) {
            ParsedTemplate parsed = parse(effectiveTemplate);
            return parsed.origin + "/series/" + cleanId;
        }

        String safeTitleSlug = sanitizeTitleSlug(title);
        return effectiveTemplate
                .replace(PLACEHOLDER_ID, cleanId)
                .replace(PLACEHOLDER_TITLE, safeTitleSlug);
    }

    @NonNull
    public static String sanitizeTitleSlug(@Nullable String title) {
        if (title == null || title.trim().isEmpty()) {
            return "work";
        }
        String collapsed = title.trim()
                .replaceAll("[\\\\/:*?\"<>|\\s]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "");
        if (collapsed.isEmpty()) {
            return "work";
        }
        if (collapsed.length() > 64) {
            collapsed = collapsed.substring(0, 64);
        }
        try {
            return URLEncoder.encode(collapsed, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return "work";
        }
    }
}
