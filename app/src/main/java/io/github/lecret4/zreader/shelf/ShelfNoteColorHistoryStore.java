package io.github.lecret4.zreader.shelf;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 书架备注预设颜色历史队列持久化存储 (ShelfNoteColorHistoryStore)
 * 职责：
 * 1. 按“最近使用在最前 (index 0)”的顺序维护固定容量颜色队列，超限时淘汰末尾最久未使用的颜色；
 * 2. 首次无历史记录时提供一组均衡初始预设色；
 * 3. 所有持久化统一路由至 IStorageService。
 */
public class ShelfNoteColorHistoryStore {

    public static final int MAX_COLORS = 5;

    private static final int[] DEFAULT_COLORS = {
            0xFFDC2626,
            0xFFEA580C,
            0xFF16A34A,
            0xFF2563EB,
            0xFF7C3AED
    };

    private static volatile ShelfNoteColorHistoryStore instance;

    @NonNull
    private final IStorageService storage;
    private final Object lock = new Object();
    private final List<Integer> colors = new ArrayList<>();

    @NonNull
    public static ShelfNoteColorHistoryStore getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (ShelfNoteColorHistoryStore.class) {
                if (instance == null) {
                    instance = new ShelfNoteColorHistoryStore(StorageManager.getInstance(context.getApplicationContext()));
                }
            }
        }
        return instance;
    }

    @NonNull
    public static ShelfNoteColorHistoryStore createForTesting(@NonNull IStorageService storage) {
        return new ShelfNoteColorHistoryStore(storage);
    }

    private ShelfNoteColorHistoryStore(@NonNull IStorageService storage) {
        this.storage = storage;
        loadFromStorage();
    }

    @NonNull
    public List<Integer> getColors() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(colors));
        }
    }

    /**
     * 记录自定义颜色：仅当队列中尚未包含该颜色时插入队首并淘汰末尾最旧颜色；
     * 若采用队列中已有颜色，则队列顺序保持不变。
     * @return true 若队列发生变更；false 若该颜色已在队列中
     */
    public boolean recordColor(int color) {
        synchronized (lock) {
            if (colors.contains(color)) {
                return false;
            }
            colors.add(0, color);
            while (colors.size() > MAX_COLORS) {
                colors.remove(colors.size() - 1);
            }
            saveToStorageLocked();
            return true;
        }
    }

    private void loadFromStorage() {
        synchronized (lock) {
            colors.clear();
            String jsonStr = storage.loadShelfNoteColorHistoryJson();
            if (jsonStr != null && !jsonStr.trim().isEmpty()) {
                try {
                    JSONObject obj = new JSONObject(jsonStr.trim());
                    JSONArray arr = obj.optJSONArray("colors");
                    if (arr != null) {
                        for (int i = 0; i < arr.length() && colors.size() < MAX_COLORS; i++) {
                            Integer parsed = parseHexColor(arr.optString(i, null));
                            if (parsed != null && !colors.contains(parsed)) {
                                colors.add(parsed);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            if (colors.isEmpty()) {
                for (int def : DEFAULT_COLORS) {
                    if (colors.size() >= MAX_COLORS) break;
                    colors.add(def);
                }
            }
        }
    }

    private void saveToStorageLocked() {
        try {
            JSONArray arr = new JSONArray();
            for (Integer c : colors) {
                if (c != null) {
                    arr.put(formatHexColor(c));
                }
            }
            JSONObject obj = new JSONObject();
            obj.put("colors", arr);
            storage.saveShelfNoteColorHistoryJsonSync(obj.toString());
        } catch (Exception ignored) {
        }
    }

    @NonNull
    private static String formatHexColor(int color) {
        return String.format(Locale.US, "#%08X", color);
    }

    @Nullable
    private static Integer parseHexColor(@Nullable String hex) {
        if (hex == null) return null;
        String clean = hex.trim();
        if (!clean.startsWith("#")) return null;
        String body = clean.substring(1);
        try {
            if (body.length() == 6) {
                return (int) (0xFF000000L | Long.parseLong(body, 16));
            }
            if (body.length() == 8) {
                return (int) Long.parseLong(body, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }
}
