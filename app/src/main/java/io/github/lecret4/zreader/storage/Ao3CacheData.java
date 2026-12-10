package io.github.lecret4.zreader.storage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 本地页面持久化快照模型 (Ao3CacheData)
 * <p>
 * 封装退出并重开 AO3 浏览页时永久化接续所需的完整单页状态：
 * 1. 上次应用的筛选器（仅保存一组）
 * 2. 上次正在浏览的作品列表（单页，最多 DEFAULT_PAGE_SIZE=20 篇作品）
 * 3. 分页元数据（当前页码、总页数、总作品数）
 * 4. 上次浏览时的屏幕滚动锚点 (Ao3ScrollPosition)
 */
public class Ao3CacheData implements Serializable {

    /**
     * 单页显示与缓存的作品数量基准，与 AO3 官网原生 20 篇/页 1:1 对齐
     */
    public static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 当前缓存格式版本号
     */
    public static final int CURRENT_CACHE_VERSION = 5;

    private Ao3FilterParams filterParams;
    private final List<Ao3WorkItem> works = new ArrayList<>();
    private int currentPage;
    private int totalPages;
    private int totalCount;
    private Ao3ScrollPosition scrollPosition;
    private long updateTime;

    public Ao3CacheData() {
        this.filterParams = new Ao3FilterParams();
        this.currentPage = 1;
        this.totalPages = 1;
        this.totalCount = 0;
        this.scrollPosition = Ao3ScrollPosition.top();
        this.updateTime = System.currentTimeMillis();
    }

    public Ao3CacheData(@Nullable Ao3FilterParams filterParams,
                        @Nullable List<Ao3WorkItem> works,
                        int currentPage,
                        int totalPages,
                        int totalCount,
                        @Nullable Ao3ScrollPosition scrollPosition,
                        long updateTime) {
        this.filterParams = (filterParams != null) ? filterParams.clone() : new Ao3FilterParams();
        setWorks(works);
        this.currentPage = Math.max(1, currentPage);
        this.totalPages = Math.max(1, totalPages);
        this.totalCount = Math.max(0, totalCount);
        this.scrollPosition = (scrollPosition != null) ? scrollPosition : Ao3ScrollPosition.top();
        this.updateTime = updateTime > 0 ? updateTime : System.currentTimeMillis();
    }

    public static Ao3CacheData empty() {
        return new Ao3CacheData();
    }

    public boolean isEmpty() {
        return (filterParams == null || filterParams.isDefault()) && works.isEmpty();
    }

    @NonNull
    public Ao3FilterParams getFilterParams() {
        return filterParams != null ? filterParams : new Ao3FilterParams();
    }

    public void setFilterParams(@Nullable Ao3FilterParams filterParams) {
        this.filterParams = (filterParams != null) ? filterParams.clone() : new Ao3FilterParams();
    }

    @NonNull
    public List<Ao3WorkItem> getWorks() {
        return Collections.unmodifiableList(works);
    }

    public void setWorks(@Nullable List<Ao3WorkItem> newWorks) {
        this.works.clear();
        if (newWorks != null) {
            int limit = Math.min(newWorks.size(), DEFAULT_PAGE_SIZE);
            this.works.addAll(newWorks.subList(0, limit));
        }
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public void setCurrentPage(int currentPage) {
        this.currentPage = Math.max(1, currentPage);
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(int totalPages) {
        this.totalPages = Math.max(1, totalPages);
    }

    public int getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(int totalCount) {
        this.totalCount = Math.max(0, totalCount);
    }

    @NonNull
    public Ao3ScrollPosition getScrollPosition() {
        return scrollPosition != null ? scrollPosition : Ao3ScrollPosition.top();
    }

    public void setScrollPosition(@Nullable Ao3ScrollPosition scrollPosition) {
        this.scrollPosition = (scrollPosition != null) ? scrollPosition : Ao3ScrollPosition.top();
    }

    public long getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(long updateTime) {
        this.updateTime = updateTime;
    }

    // =========================================================================
    // JSON 序列化与反序列化
    // =========================================================================

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("version", CURRENT_CACHE_VERSION);
            obj.put("filterParams", filterParams != null ? filterParams.toJson() : new JSONObject());
            JSONArray worksArr = new JSONArray();
            for (Ao3WorkItem w : works) {
                worksArr.put(workItemToJson(w));
            }
            obj.put("works", worksArr);
            obj.put("currentPage", currentPage);
            obj.put("totalPages", totalPages);
            obj.put("totalCount", totalCount);
            obj.put("scrollPosition", scrollPosition != null ? scrollPosition.toJson() : Ao3ScrollPosition.top().toJson());
            obj.put("updateTime", updateTime);
        } catch (JSONException ignored) {}
        return obj;
    }

    public static Ao3CacheData fromJson(@Nullable JSONObject obj) {
        if (obj == null) return empty();
        int version = obj.optInt("version", -1);
        if (version != CURRENT_CACHE_VERSION) {
            return empty();
        }
        Ao3FilterParams filter = Ao3FilterParams.fromJson(obj.optJSONObject("filterParams"));

        List<Ao3WorkItem> worksList = new ArrayList<>();
        JSONArray worksArr = obj.optJSONArray("works");
        if (worksArr != null) {
            int limit = Math.min(worksArr.length(), DEFAULT_PAGE_SIZE);
            for (int i = 0; i < limit; i++) {
                JSONObject itemObj = worksArr.optJSONObject(i);
                if (itemObj != null) {
                    Ao3WorkItem item = workItemFromJson(itemObj);
                    if (item != null) {
                        worksList.add(item);
                    }
                }
            }
        }

        int currentPage = obj.optInt("currentPage", 1);
        int totalPages = obj.optInt("totalPages", 1);
        int totalCount = obj.optInt("totalCount", 0);
        Ao3ScrollPosition scrollPos = Ao3ScrollPosition.fromJson(obj.optJSONObject("scrollPosition"));
        long updateTime = obj.optLong("updateTime", System.currentTimeMillis());

        return new Ao3CacheData(filter, worksList, currentPage, totalPages, totalCount, scrollPos, updateTime);
    }

    public static JSONObject workItemToJson(@Nullable Ao3WorkItem item) throws JSONException {
        JSONObject obj = new JSONObject();
        if (item == null) return obj;
        obj.put("id", item.getId());
        obj.put("title", item.getTitle());
        obj.put("author", item.getAuthor());
        if (item.getAuthorPath() != null) {
            obj.put("authorPath", item.getAuthorPath());
        }
        obj.put("updatedDate", item.getUpdatedDate());
        obj.put("language", item.getLanguage());

        JSONArray fandomsArr = new JSONArray();
        for (String f : item.getFandoms()) {
            fandomsArr.put(f);
        }
        obj.put("fandoms", fandomsArr);

        JSONArray tagsArr = new JSONArray();
        for (Ao3Tag tag : item.getTags()) {
            JSONObject tagObj = new JSONObject();
            tagObj.put("name", tag.getName());
            tagObj.put("type", tag.getType().name());
            tagsArr.put(tagObj);
        }
        obj.put("tags", tagsArr);

        JSONArray seriesArr = new JSONArray();
        for (Ao3SeriesInfo s : item.getSeriesList()) {
            JSONObject sObj = new JSONObject();
            sObj.put("id", s.getSeriesId());
            sObj.put("title", s.getSeriesTitle());
            sObj.put("part", s.getPart());
            seriesArr.put(sObj);
        }
        obj.put("series", seriesArr);

        obj.put("summary", item.getSummary());
        obj.put("wordsCount", item.getWordsCount());
        obj.put("comments", item.getComments());
        obj.put("kudos", item.getKudos());
        obj.put("bookmarks", item.getBookmarks());
        obj.put("hits", item.getHits());
        obj.put("chapterProgress", item.getChapterProgress());
        obj.put("isCompleted", item.isCompleted());
        obj.put("rating", item.getRating().name());
        obj.put("warning", item.getWarning().name());
        obj.put("category", item.getCategory());
        obj.put("completionBadge", item.getCompletionBadge());
        obj.put("isRestricted", item.isRestricted());
        return obj;
    }

    public static Ao3WorkItem workItemFromJson(@Nullable JSONObject obj) {
        if (obj == null) return null;
        String id = obj.optString("id", "");
        String title = obj.optString("title", "");
        String author = obj.optString("author", "");
        String updatedDate = obj.optString("updatedDate", "");
        String language = obj.optString("language", "English");

        List<String> fandoms = new ArrayList<>();
        JSONArray fandomsArr = obj.optJSONArray("fandoms");
        if (fandomsArr != null) {
            for (int i = 0; i < fandomsArr.length(); i++) {
                String fa = fandomsArr.optString(i, null);
                if (fa != null) fandoms.add(fa);
            }
        }

        List<Ao3Tag> tags = new ArrayList<>();
        JSONArray tagsArr = obj.optJSONArray("tags");
        if (tagsArr != null) {
            for (int i = 0; i < tagsArr.length(); i++) {
                JSONObject tagObj = tagsArr.optJSONObject(i);
                if (tagObj != null) {
                    String name = tagObj.optString("name", "");
                    String typeStr = tagObj.optString("type", Ao3Tag.Type.FREEFORM.name());
                    Ao3Tag.Type type;
                    try {
                        type = Ao3Tag.Type.valueOf(typeStr);
                    } catch (Exception e) {
                        type = Ao3Tag.Type.FREEFORM;
                    }
                    tags.add(new Ao3Tag(name, type));
                }
            }
        }

        List<Ao3SeriesInfo> seriesList = new ArrayList<>();
        JSONArray seriesArr = obj.optJSONArray("series");
        if (seriesArr != null) {
            for (int i = 0; i < seriesArr.length(); i++) {
                JSONObject sObj = seriesArr.optJSONObject(i);
                if (sObj != null) {
                    String sId = sObj.optString("id", "");
                    String sTitle = sObj.optString("title", "");
                    int part = sObj.optInt("part", 1);
                    if (!sId.isEmpty() || !sTitle.isEmpty()) {
                        seriesList.add(new Ao3SeriesInfo(sId, sTitle, part));
                    }
                }
            }
        }

        String summary = obj.optString("summary", "");
        long wordsCount = obj.optLong("wordsCount", 0);
        long comments = obj.optLong("comments", 0);
        long kudos = obj.optLong("kudos", 0);
        long bookmarks = obj.optLong("bookmarks", 0);
        long hits = obj.optLong("hits", 0);
        String chapterProgress = obj.optString("chapterProgress", "");
        boolean isCompleted = obj.optBoolean("isCompleted", false);

        Ao3Rating rating = Ao3Rating.GENERAL;
        try {
            rating = Ao3Rating.valueOf(obj.optString("rating", Ao3Rating.GENERAL.name()));
        } catch (Exception ignored) {}

        Ao3WorkItem.WarningType warning = Ao3WorkItem.WarningType.NONE;
        try {
            warning = Ao3WorkItem.WarningType.valueOf(obj.optString("warning", Ao3WorkItem.WarningType.NONE.name()));
        } catch (Exception ignored) {}

        String category = obj.optString("category", "Gen");
        String completionBadge = obj.optString("completionBadge", isCompleted ? "✔" : "...");
        boolean isRestricted = obj.optBoolean("isRestricted", false);

        Ao3WorkItem item = new Ao3WorkItem(id, title, author, updatedDate, fandoms, tags, summary, language, wordsCount,
                chapterProgress, comments, kudos, bookmarks, hits, isCompleted, rating, warning, category, completionBadge, seriesList, isRestricted);
        String authorPath = obj.optString("authorPath", "");
        if (!authorPath.isEmpty()) {
            item.setAuthorPath(authorPath);
        }
        return item;
    }
}
