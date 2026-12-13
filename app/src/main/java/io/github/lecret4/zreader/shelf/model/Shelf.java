package io.github.lecret4.zreader.shelf.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 书架实体 (Shelf)
 * 包含书架唯一标识、书架名称、创建时间与所包含书籍的引用列表
 */
public class Shelf implements Serializable {

    public static final String DEFAULT_SHELF_ID = "shelf_default";
    /**
     * 解析当前语言下的默认书架名称（纯 JVM 无 Context 测试下回退为 "Default"）
     */
    public static String getDefaultShelfName(android.content.Context context) {
        android.content.Context ctx = (context != null) ? context : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(io.github.lecret4.zreader.R.string.shelf_default_name) : "Default";
    }

    public static final int SORT_ACCESS_TIME = 0; // 按最近访问时间（默认）
    public static final int SORT_TITLE = 1;       // 按书籍名称 (A-Z)
    public static final int SORT_ADD_TIME = 2;    // 按加入时间
    public static final int SORT_PROGRESS = 3;    // 按阅读进度

    private String id;              // 书架唯一标识符
    private String name;            // 书架名称（不可为空、同一时间各书架不重名）
    private long createTime;        // 创建时间戳
    private int order;              // 排序权重
    private int sortMode = SORT_ACCESS_TIME; // 书籍排序依据
    private ShelfNote shelfNote = new ShelfNote(); // 书架备注（可选，置顶展示）
    private final List<ShelfBook> books = new ArrayList<>(); // 书籍列表（在同一书架内不重复）
    private transient final Map<AO3BindInfo, ShelfBook> ao3BookMap = new HashMap<>();

    public Shelf() {
    }

    public Shelf(String id, String name) {
        this.id = id;
        this.name = name;
        this.createTime = System.currentTimeMillis();
        this.order = 0;
        this.sortMode = SORT_ACCESS_TIME;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getCreateTime() {
        return createTime;
    }

    public void setCreateTime(long createTime) {
        this.createTime = createTime;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public int getSortMode() {
        return sortMode;
    }

    public void setSortMode(int sortMode) {
        this.sortMode = sortMode;
    }

    public ShelfNote getShelfNote() {
        return shelfNote != null ? shelfNote : new ShelfNote();
    }

    public void setShelfNote(ShelfNote note) {
        this.shelfNote = (note != null) ? note : new ShelfNote();
    }

    public boolean hasNote() {
        return shelfNote != null && !shelfNote.isEmpty();
    }

    public List<ShelfBook> getBooks() {
        List<ShelfBook> list = new ArrayList<>(books);
        if (sortMode == SORT_TITLE) {
            list.sort((b1, b2) -> b1.getDisplayName().compareToIgnoreCase(b2.getDisplayName()));
        } else if (sortMode == SORT_ADD_TIME) {
            list.sort((b1, b2) -> Long.compare(b2.getAddTime(), b1.getAddTime()));
        } else if (sortMode == SORT_PROGRESS) {
            list.sort((b1, b2) -> Integer.compare(b2.getReadProgressPercent(), b1.getReadProgressPercent()));
        } else {
            // 默认：按最近访问时间倒序
            list.sort((b1, b2) -> Long.compare(b2.getLastAccessTime(), b1.getLastAccessTime()));
        }
        return list;
    }

    public void setBooks(List<ShelfBook> newBooks) {
        this.books.clear();
        this.ao3BookMap.clear();
        if (newBooks != null) {
            this.books.addAll(newBooks);
            syncAo3BookMap();
        }
    }

    public int getBookCount() {
        return books.size();
    }

    /**
     * 判断该书架中是否已包含指定书籍（基于 URI 或文件标识排重）
     */
    public boolean containsBook(String uri) {
        if (uri == null) return false;
        for (ShelfBook book : books) {
            if (book != null && book.equals(uri)) {
                return true;
            }
        }
        return false;
    }

    public boolean containsBook(ShelfBook target) {
        if (target == null) return false;
        for (ShelfBook book : books) {
            if (book != null && book.equals(target)) {
                return true;
            }
        }
        return false;
    }

    public boolean containsFile(File file) {
        if (file == null) return false;
        for (ShelfBook book : books) {
            if (book != null && book.matchesFile(file)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 向书架追加书籍（同一书架内防重）
     * @return true 若添加成功；false 若已存在
     */
    public boolean addBook(ShelfBook book) {
        if (book == null || book.getUri() == null) return false;
        if (containsBook(book)) {
            return false;
        }
        if (book.hasAo3Bind() && getBookByAo3Bind(book.getAo3BindInfo()) != null) {
            return false;
        }
        books.add(book);
        if (book.hasAo3Bind()) {
            ao3BookMap.put(book.getAo3BindInfo(), book);
        }
        return true;
    }

    /**
     * 从当前书架移除书籍
     * @return true 若移除成功；false 若不存在
     */
    public boolean removeBook(String uri) {
        if (uri == null) return false;
        for (int i = 0; i < books.size(); i++) {
            ShelfBook b = books.get(i);
            if (b != null && b.equals(uri)) {
                books.remove(i);
                if (b.hasAo3Bind()) {
                    ao3BookMap.remove(b.getAo3BindInfo());
                }
                return true;
            }
        }
        return false;
    }

    /**
     * 获取书籍引用
     */
    public ShelfBook getBook(String uri) {
        if (uri == null) return null;
        for (ShelfBook book : books) {
            if (book != null && book.equals(uri)) {
                return book;
            }
        }
        return null;
    }

    /**
     * 清空书架内的所有书籍
     */
    public void clearBooks() {
        books.clear();
        ao3BookMap.clear();
    }

    public void syncAo3BookMap() {
        ao3BookMap.clear();
        for (ShelfBook b : books) {
            if (b != null && b.hasAo3Bind()) {
                ao3BookMap.put(b.getAo3BindInfo(), b);
            }
        }
    }

    public ShelfBook getBookByAo3Bind(AO3BindInfo bindInfo) {
        if (bindInfo == null) return null;
        syncAo3BookMap();
        return ao3BookMap.get(bindInfo);
    }

    public Map<AO3BindInfo, ShelfBook> getAo3BookMap() {
        syncAo3BookMap();
        return new HashMap<>(ao3BookMap);
    }

    public void collectAo3WorkIds(Set<String> out) {
        if (out == null) return;
        for (ShelfBook b : books) {
            if (b != null && b.hasAo3Bind()) {
                AO3BindInfo info = b.getAo3BindInfo();
                if (info != null && info.isValid()) {
                    out.add(info.getWorkId().trim());
                }
            }
        }
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id);
            json.put("name", name);
            json.put("createTime", createTime);
            json.put("order", order);
            json.put("sortMode", sortMode);
            if (hasNote()) {
                json.put("shelfNote", shelfNote.toJson());
            }

            JSONArray booksArr = new JSONArray();
            for (ShelfBook book : books) {
                booksArr.put(book.toJson());
            }
            json.put("books", booksArr);
        } catch (JSONException ignored) {
        }
        return json;
    }

    public static Shelf fromJson(JSONObject json) {
        if (json == null) return null;
        Shelf shelf = new Shelf();
        shelf.id = json.optString("id", "");
        shelf.name = json.optString("name", "");
        shelf.createTime = json.optLong("createTime", System.currentTimeMillis());
        shelf.order = json.optInt("order", 0);
        shelf.sortMode = json.optInt("sortMode", SORT_ACCESS_TIME);
        JSONObject noteObj = json.optJSONObject("shelfNote");
        shelf.shelfNote = (noteObj != null) ? ShelfNote.fromJson(noteObj) : new ShelfNote();

        shelf.books.clear();
        shelf.ao3BookMap.clear();
        JSONArray booksArr = json.optJSONArray("books");
        if (booksArr != null) {
            for (int i = 0; i < booksArr.length(); i++) {
                JSONObject bJson = booksArr.optJSONObject(i);
                if (bJson != null) {
                    ShelfBook book = ShelfBook.fromJson(bJson);
                    if (book != null) {
                        shelf.addBook(book);
                    }
                }
            }
        }
        shelf.syncAo3BookMap();
        return shelf;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Shelf shelf = (Shelf) o;
        return Objects.equals(id, shelf.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
