package io.github.lecret4.zreader.translation.glossary;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 阅读器术语库抽屉会话记录与偏好管理 (GlossarySessionTracker)
 * 职责：
 * 1. 记录每篇作品本次运行期间最近一次保存的术语对照项（无需永久本地化）；
 * 2. 监听 GlossaryManager 变更，若条目被用户从术语库删除，则自动清空该记录；
 * 3. 永久记住用户的对忽略大小写和作用范围模式（0: 全局, 1: 书架, 2: 单本）的选择。
 */
public class GlossarySessionTracker {

    public static final int SCOPE_MODE_GLOBAL = 0;
    public static final int SCOPE_MODE_SHELF = 1;
    public static final int SCOPE_MODE_WORK = 2;

    private static final String PREF_NAME = "reader_drawer_glossary_pref";
    private static final String KEY_SCOPE_MODE = "scope_mode";
    private static final String KEY_IGNORE_CASE = "ignore_case";

    private static final Map<String, GlossaryEntry> RECENT_ENTRIES = new ConcurrentHashMap<>();
    private static volatile boolean sListenerRegistered = false;

    private static void ensureListener() {
        if (!sListenerRegistered) {
            synchronized (GlossarySessionTracker.class) {
                if (!sListenerRegistered) {
                    GlossaryManager.getInstance().addListener(event -> {
                        Iterator<Map.Entry<String, GlossaryEntry>> it = RECENT_ENTRIES.entrySet().iterator();
                        while (it.hasNext()) {
                            Map.Entry<String, GlossaryEntry> item = it.next();
                            GlossaryEntry live = GlossaryManager.getInstance().getEntryById(item.getValue().getId());
                            if (live == null) {
                                it.remove();
                            } else {
                                item.setValue(live);
                            }
                        }
                    });
                    sListenerRegistered = true;
                }
            }
        }
    }

    public static void recordRecent(@Nullable String bookKey, @NonNull GlossaryEntry entry) {
        if (bookKey == null || bookKey.trim().isEmpty()) {
            return;
        }
        ensureListener();
        RECENT_ENTRIES.put(bookKey.trim(), entry);
    }

    @Nullable
    public static GlossaryEntry getRecent(@Nullable String bookKey) {
        if (bookKey == null || bookKey.trim().isEmpty()) {
            return null;
        }
        ensureListener();
        String key = bookKey.trim();
        GlossaryEntry entry = RECENT_ENTRIES.get(key);
        if (entry == null) {
            return null;
        }
        GlossaryEntry live = GlossaryManager.getInstance().getEntryById(entry.getId());
        if (live == null) {
            RECENT_ENTRIES.remove(key);
            return null;
        }
        RECENT_ENTRIES.put(key, live);
        return live;
    }

    public static void clearRecentForTesting() {
        RECENT_ENTRIES.clear();
    }

    public static int getSavedScopeMode(@NonNull Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return sp.getInt(KEY_SCOPE_MODE, SCOPE_MODE_GLOBAL);
    }

    public static void saveScopeMode(@NonNull Context context, int mode) {
        SharedPreferences sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        sp.edit().putInt(KEY_SCOPE_MODE, mode).apply();
    }

    public static boolean getSavedIgnoreCase(@NonNull Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_IGNORE_CASE, false);
    }

    public static void saveIgnoreCase(@NonNull Context context, boolean ignoreCase) {
        SharedPreferences sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        sp.edit().putBoolean(KEY_IGNORE_CASE, ignoreCase).apply();
    }
}
