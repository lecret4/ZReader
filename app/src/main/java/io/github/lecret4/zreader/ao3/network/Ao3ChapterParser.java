package io.github.lecret4.zreader.ao3.network;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.util.AppServices;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 /works/{workId}/navigate 目录解析器
 * 解析极为轻量的章节导航页 (~20-30KB)，提取 chapterId、序号、标题与发布时间，
 * 避免为了获取章节 ID 或评论而向 AO3 请求数十兆的全书 (view_full_work)。
 */
public class Ao3ChapterParser {

    private static final Pattern CHAPTER_ID_PATTERN = Pattern.compile("/chapters/(\\d+)");

    @NonNull
    public static List<Ao3ChapterEntry> parseNavigatePage(@NonNull String html, @NonNull String workId) {
        Document doc = Jsoup.parse(html, "https://archiveofourown.org");
        return parseNavigatePage(doc, workId);
    }

    @NonNull
    public static List<Ao3ChapterEntry> parseNavigatePage(@NonNull Document doc, @NonNull String workId) {
        List<Ao3ChapterEntry> list = new ArrayList<>();
        Elements chapterLinks = doc.select("ol.chapter.index li a[href*='/chapters/'], ol.index li a[href*='/chapters/'], .chapters-index li a[href*='/chapters/']");

        if (chapterLinks.isEmpty()) {
            chapterLinks = doc.select("a[href*='/works/" + workId + "/chapters/'], a[href*='/chapters/']");
        }

        int index = 1;
        for (Element a : chapterLinks) {
            String href = a.attr("href");
            Matcher m = CHAPTER_ID_PATTERN.matcher(href);
            if (!m.find()) continue;
            String chapterId = m.group(1);

            boolean duplicate = false;
            for (Ao3ChapterEntry existing : list) {
                if (chapterId.equals(existing.getChapterId())) {
                    duplicate = true;
                    break;
                }
            }
            if (duplicate) continue;

            String title = a.text().trim();
            if (title.isEmpty()) {
                title = resolveStr(R.string.ao3_chapter_default_title_format, "Chapter %d", index);
            }

            String date = null;
            Element parentLi = a.parent();
            if (parentLi != null) {
                Element dateElem = parentLi.selectFirst("span.datetime, .datetime");
                if (dateElem != null) {
                    date = dateElem.text().replaceAll("[()]", "").trim();
                }
            }

            list.add(new Ao3ChapterEntry(index, chapterId, title, date));
            index++;
        }

        if (list.isEmpty()) {
            list.add(new Ao3ChapterEntry(1, null, resolveStr(R.string.ao3_chapter_single_fallback, "Chapter 1"), null));
        }

        return Collections.unmodifiableList(list);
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
