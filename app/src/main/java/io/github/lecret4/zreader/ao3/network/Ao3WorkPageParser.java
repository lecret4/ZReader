package io.github.lecret4.zreader.ao3.network;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.util.AppServices;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 作品单页（/works/{workId}?view_adult=true）解析器 (Ao3WorkPageParser)
 * 从单章阅读页一次提取作品核心元数据（Chapters、Words、Published、Updated/Completed、
 * 分级、预警、取向）及全章索引下拉框（#selected_id），避免请求高负荷的 view_full_work。
 */
public final class Ao3WorkPageParser {

    private static final Pattern CHAPTER_OPTION_PREFIX = Pattern.compile("^\\d+\\.\\s*(.+)$");
    private static final Pattern CHAPTER_TITLE_CLEANUP = Pattern.compile("^Chapter\\s+\\d+\\s*[:\\-]\\s*(.+)$", Pattern.CASE_INSENSITIVE);

    private Ao3WorkPageParser() {
    }

    @NonNull
    public static Ao3WorkRemoteSnapshot parseWorkPage(@NonNull String html,
                                                      @Nullable String finalUrlPath,
                                                      @NonNull String workId) throws IOException {
        Document doc = Jsoup.parse(html, "https://archiveofourown.org");
        return parseWorkPage(doc, html, finalUrlPath, workId);
    }

    @NonNull
    public static Ao3WorkRemoteSnapshot parseWorkPage(@NonNull Document doc,
                                                      @Nullable String rawHtml,
                                                      @Nullable String finalUrlPath,
                                                      @NonNull String workId) throws IOException {
        if (finalUrlPath != null && finalUrlPath.contains("/users/login")) {
            throw new IOException(resolveStr(R.string.ao3_parse_err_login_required_update,
                    "Login required on AO3 to view restricted works"));
        }

        String html = rawHtml != null ? rawHtml : doc.outerHtml();
        String lowerHtml = html.toLowerCase(Locale.ROOT);

        if (lowerHtml.contains("this work is only available to registered users")
                || lowerHtml.contains("sorry, you don't have permission")) {
            throw new IOException(resolveStr(R.string.ao3_parse_err_login_required_update,
                    "Login required on AO3 to view restricted works"));
        }
        if (lowerHtml.contains("this work is part of an ongoing challenge")
                || doc.selectFirst("div.mystery.notice") != null) {
            throw new IOException(resolveStr(R.string.ao3_parse_err_mystery_work,
                    "This work is currently unrevealed (Mystery Work)"));
        }
        if (lowerHtml.contains("we couldn't find the work") || lowerHtml.contains("error 404")) {
            throw new IOException(resolveStr(R.string.ao3_parse_err_work_not_found,
                    "Work not found on AO3"));
        }

        if (!Ao3RealApiService.isValidWorkPageDocument(doc)) {
            throw new IOException(resolveStr(R.string.ao3_parse_err_unrecognized_structure,
                    "Failed to recognize AO3 work page structure"));
        }

        Element workskin = doc.selectFirst("#workskin");
        Element metaDl = doc.selectFirst("dl.work.meta.group, dl.work.meta, dl.meta.group");

        // 1. 作品标题
        String title = "";
        Element titleElem = (workskin != null)
                ? workskin.selectFirst(".preface h2.title.heading, .preface h2.title, h2.title.heading, h2.title")
                : doc.selectFirst("h2.title.heading, h2.title");
        if (titleElem != null) {
            title = Ao3RealApiService.trimWhitespace(titleElem.text());
        }
        if (title.isEmpty()) {
            Element headTitle = doc.selectFirst("head title");
            if (headTitle != null) {
                String rawTitle = Ao3RealApiService.trimWhitespace(headTitle.text());
                int dashIdx = rawTitle.indexOf(" - ");
                title = dashIdx > 0 ? rawTitle.substring(0, dashIdx).trim() : rawTitle;
            }
        }

        // 2. 作者署名
        String author = "";
        Element bylineElem = (workskin != null)
                ? workskin.selectFirst(".preface .byline, .byline")
                : doc.selectFirst(".byline");
        if (bylineElem != null) {
            Elements authorLinks = bylineElem.select("a[rel=author]");
            if (!authorLinks.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Element a : authorLinks) {
                    String name = Ao3RealApiService.trimWhitespace(a.text());
                    if (!name.isEmpty()) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(name);
                    }
                }
                author = sb.toString();
            } else {
                String rawAuthor = Ao3RealApiService.trimWhitespace(bylineElem.text());
                if (rawAuthor.toLowerCase(Locale.ROOT).startsWith("by ")) {
                    rawAuthor = rawAuthor.substring(3).trim();
                }
                author = rawAuthor;
            }
        }
        if (author.isEmpty()) {
            author = "Anonymous";
        }

        // 3. 分级 (Rating)
        Ao3Rating rating = Ao3Rating.NOT_RATED;
        if (metaDl != null) {
            Element ratingDd = metaDl.selectFirst("dd.rating.tags, dd.rating");
            if (ratingDd != null) {
                String rText = Ao3RealApiService.trimWhitespace(ratingDd.text()).toLowerCase(Locale.ROOT);
                if (rText.contains("explicit")) rating = Ao3Rating.EXPLICIT;
                else if (rText.contains("mature")) rating = Ao3Rating.MATURE;
                else if (rText.contains("teen")) rating = Ao3Rating.TEEN;
                else if (rText.contains("general")) rating = Ao3Rating.GENERAL;
                else if (rText.contains("not rated")) rating = Ao3Rating.NOT_RATED;
            }
        }

        // 4. 官方预警 (Warning)
        Ao3WorkItem.WarningType warning = Ao3WorkItem.WarningType.NONE;
        if (metaDl != null) {
            Elements warnTags = metaDl.select("dd.warning.tags a.tag, dd.warnings.tags a.tag, dd.warning a.tag, dd.warnings a.tag");
            if (warnTags.isEmpty()) {
                Element warnDd = metaDl.selectFirst("dd.warning.tags, dd.warnings.tags, dd.warning, dd.warnings");
                if (warnDd != null) {
                    warning = classifyWarningText(warnDd.text());
                }
            } else {
                boolean hasApplied = false;
                boolean hasChoseNot = false;
                for (Element wt : warnTags) {
                    Ao3WorkItem.WarningType w = classifyWarningText(wt.text());
                    if (w == Ao3WorkItem.WarningType.APPLIED) {
                        hasApplied = true;
                    } else if (w == Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE) {
                        hasChoseNot = true;
                    }
                }
                if (hasApplied) {
                    warning = Ao3WorkItem.WarningType.APPLIED;
                } else if (hasChoseNot) {
                    warning = Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE;
                }
            }
        }

        // 5. 配对取向 (Category)
        String category = "";
        if (metaDl != null) {
            Elements catTags = metaDl.select("dd.category.tags a.tag, dd.category a.tag");
            if (!catTags.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Element ct : catTags) {
                    String txt = Ao3RealApiService.trimWhitespace(ct.text());
                    if (!txt.isEmpty()) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(txt);
                    }
                }
                category = sb.toString();
            } else {
                Element catDd = metaDl.selectFirst("dd.category.tags, dd.category");
                if (catDd != null) {
                    category = Ao3RealApiService.trimWhitespace(catDd.text());
                }
            }
        }

        // 6. 统计数据 (Stats: Published / Updated / Completed / Words / Chapters)
        Element statsDl = (metaDl != null) ? metaDl.selectFirst("dl.stats") : doc.selectFirst("dl.stats");
        if (statsDl == null) {
            statsDl = doc.selectFirst("dl.stats");
        }

        String publishedDate = "";
        String statusDate = "";
        boolean hasCompletedDt = false;
        long wordsCount = -1L;
        String chaptersProgress = "";

        if (statsDl != null) {
            Element pubDd = statsDl.selectFirst("dd.published");
            if (pubDd != null) {
                publishedDate = Ao3RealApiService.trimWhitespace(pubDd.text());
            }
            Element statusDt = statsDl.selectFirst("dt.status");
            if (statusDt != null) {
                hasCompletedDt = Ao3RealApiService.trimWhitespace(statusDt.text())
                        .toLowerCase(Locale.ROOT).contains("completed");
            }
            Element statusDd = statsDl.selectFirst("dd.status");
            if (statusDd != null) {
                statusDate = Ao3RealApiService.trimWhitespace(statusDd.text());
            }
            Element wordsDd = statsDl.selectFirst("dd.words");
            if (wordsDd != null) {
                String rawWords = Ao3RealApiService.trimWhitespace(wordsDd.text()).replace(",", "").replace(" ", "");
                if (!rawWords.isEmpty()) {
                    try {
                        wordsCount = Long.parseLong(rawWords);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            Element chaptersDd = statsDl.selectFirst("dd.chapters");
            if (chaptersDd != null) {
                chaptersProgress = Ao3RealApiService.trimWhitespace(chaptersDd.text()).replaceAll("[\\s\\u00A0]+", "");
            }
        }

        // 7. 章节下拉列表 (#selected_id)
        List<Ao3ChapterEntry> chapters = parseChapterDropdown(doc, title, publishedDate);
        int[] parsedCh = Ao3WorkRemoteSnapshot.parseChapterProgress(chaptersProgress);
        int publishedChapters = parsedCh[0] > 0 ? parsedCh[0] : chapters.size();
        int expectedChapters = parsedCh[1];

        if (chaptersProgress.isEmpty()) {
            chaptersProgress = publishedChapters + (expectedChapters > 0 ? ("/" + expectedChapters) : "/?");
        }

        boolean completed = hasCompletedDt
                || (expectedChapters > 0 && publishedChapters >= expectedChapters);

        String effectiveUpdated = !statusDate.isEmpty() ? statusDate : publishedDate;
        String downloadHtmlUrl = extractDownloadHtmlUrl(doc, workId);

        return new Ao3WorkRemoteSnapshot(
                workId,
                title,
                author,
                chaptersProgress,
                publishedChapters,
                expectedChapters,
                completed,
                wordsCount,
                publishedDate,
                effectiveUpdated,
                rating,
                category,
                warning,
                chapters,
                downloadHtmlUrl
        );
    }

    /**
     * 提取作品页顶部官方 Download -> HTML 链接（含 ?updated_at=... 缓存版本戳，规避 CDN 陈旧缓存）
     */
    @NonNull
    public static String extractDownloadHtmlUrl(@NonNull Document doc, @NonNull String workId) {
        String cleanId = workId.trim();
        Elements downloadLinks = doc.select("li.download a[href]");
        String resolved = findBestHtmlDownloadLink(downloadLinks, cleanId);
        if (!resolved.isEmpty()) {
            return resolved;
        }
        Elements fallbackLinks = doc.select(".work.navigation a[href*=\"/downloads/\"], a[href*=\"/downloads/\"]");
        return findBestHtmlDownloadLink(fallbackLinks, cleanId);
    }

    @NonNull
    private static String findBestHtmlDownloadLink(@NonNull Elements links, @NonNull String workId) {
        String secondaryCandidate = "";
        for (Element a : links) {
            String rawHref = Ao3RealApiService.trimWhitespace(a.attr("href"));
            if (rawHref.isEmpty() || "#".equals(rawHref)) {
                continue;
            }
            String lowerHref = rawHref.toLowerCase(Locale.ROOT);
            if (!lowerHref.contains("/downloads/")) {
                continue;
            }
            if (!workId.isEmpty() && !lowerHref.contains("/downloads/" + workId.toLowerCase(Locale.ROOT) + "/")) {
                continue;
            }
            String text = Ao3RealApiService.trimWhitespace(a.text());
            boolean isHtmlFormat = "html".equalsIgnoreCase(text)
                    || lowerHref.contains(".html");
            if (!isHtmlFormat) {
                continue;
            }
            String resolved = resolveAo3Url(a, rawHref);
            if ("html".equalsIgnoreCase(text)) {
                return resolved;
            }
            if (secondaryCandidate.isEmpty()) {
                secondaryCandidate = resolved;
            }
        }
        return secondaryCandidate;
    }

    @NonNull
    private static String resolveAo3Url(@NonNull Element element, @NonNull String rawHref) {
        String abs = element.absUrl("href");
        if (abs != null && !abs.trim().isEmpty()) {
            return abs.trim();
        }
        if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
            return rawHref;
        }
        if (rawHref.startsWith("//")) {
            return "https:" + rawHref;
        }
        if (rawHref.startsWith("/")) {
            return "https://archiveofourown.org" + rawHref;
        }
        return "https://archiveofourown.org/" + rawHref;
    }

    @NonNull
    private static Ao3WorkItem.WarningType classifyWarningText(@Nullable String raw) {
        if (raw == null) return Ao3WorkItem.WarningType.NONE;
        String lower = Ao3RealApiService.trimWhitespace(raw).toLowerCase(Locale.ROOT);
        if (lower.isEmpty() || lower.contains("no archive warnings apply")) {
            return Ao3WorkItem.WarningType.NONE;
        }
        if (lower.contains("chose not") || lower.contains("choose not")) {
            return Ao3WorkItem.WarningType.CHOSE_NOT_TO_USE;
        }
        return Ao3WorkItem.WarningType.APPLIED;
    }

    @NonNull
    private static List<Ao3ChapterEntry> parseChapterDropdown(@NonNull Document doc,
                                                              @NonNull String workTitle,
                                                              @NonNull String publishedDate) {
        Elements options = doc.select("select#selected_id option, select[name=selected_id] option");
        if (!options.isEmpty()) {
            List<Ao3ChapterEntry> result = new ArrayList<>(options.size());
            int index = 1;
            for (Element opt : options) {
                String chapterId = opt.attr("value").trim();
                String rawText = Ao3RealApiService.trimWhitespace(opt.text());
                String cleanTitle = rawText;
                Matcher m = CHAPTER_OPTION_PREFIX.matcher(rawText);
                if (m.find()) {
                    cleanTitle = m.group(1).trim();
                }
                if (cleanTitle.isEmpty()) {
                    cleanTitle = resolveStr(R.string.ao3_chapter_default_title_format, "Chapter %d", index);
                }
                result.add(new Ao3ChapterEntry(index, chapterId.isEmpty() ? null : chapterId, cleanTitle, null));
                index++;
            }
            if (!result.isEmpty()) {
                return Collections.unmodifiableList(result);
            }
        }

        // 单章作品兜底：尝试读取正文首章标题（如有），否则使用作品名
        String singleTitle = "";
        Element h3Title = doc.selectFirst("#chapters .chapter .preface h3.title, #chapters h3.title");
        if (h3Title != null) {
            Element copy = h3Title.clone();
            copy.select("a").remove();
            String t = Ao3RealApiService.trimWhitespace(copy.text()).replaceFirst("^:\\s*", "").trim();
            if (t.isEmpty()) {
                t = Ao3RealApiService.trimWhitespace(h3Title.text());
                Matcher m = CHAPTER_TITLE_CLEANUP.matcher(t);
                if (m.find()) {
                    t = m.group(1).trim();
                }
            }
            singleTitle = t;
        }
        if (singleTitle.isEmpty()) {
            singleTitle = !workTitle.isEmpty()
                    ? workTitle
                    : resolveStr(R.string.ao3_chapter_default_title_format, "Chapter %d", 1);
        }
        return Collections.singletonList(new Ao3ChapterEntry(1, null, singleTitle, publishedDate.isEmpty() ? null : publishedDate));
    }

    @NonNull
    private static String resolveStr(@StringRes int resId, @NonNull String fallback, Object... args) {
        Context appCtx = null;
        try {
            appCtx = AppServices.getLocalizedAppContext();
        } catch (Throwable ignored) {}
        if (appCtx != null) {
            return args.length == 0 ? appCtx.getString(resId) : appCtx.getString(resId, args);
        }
        return args.length == 0 ? fallback : String.format(Locale.ROOT, fallback, args);
    }
}
