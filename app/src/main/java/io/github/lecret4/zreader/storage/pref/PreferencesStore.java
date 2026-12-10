package io.github.lecret4.zreader.storage.pref;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.storage.security.SecurePreferencesFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一 SharedPreferences / EncryptedSharedPreferences 持久化引擎 (PreferencesStore)
 *
 * 职责：
 * 1. 集中管理 App 内全部普通 SP 与 AES256 加密 SP 的创建、读取、更新与防崩溃密钥级删除；
 * 2. 管理三层配置 XML 文件（全局、书架覆盖、单书覆盖），空配置直接物理清理对应 XML；
 * 3. 提供与 AndroidContext 解耦的测试后端，支持纯 JVM 单元测试验证完整读写与删除契约。
 */
public class PreferencesStore {

    private static final String TAG = "PreferencesStore";

    public static final String PREF_GLOBAL_SETTINGS = "zreader_global_settings";
    public static final String PREF_WORK_INFO_SETTINGS = "zreader_work_info_settings";
    public static final String PREF_SHELF_PREFIX = "zreader_shelf_override_";
    public static final String PREF_BOOK_PREFIX = "zreader_book_override_";
    public static final String PREF_SETTINGS_UI = "zreader_settings_ui";
    public static final String KEY_SPLIT_RATIO = "split_ratio";

    public static final String PREF_AI_PROFILES = "zreader_ai_profiles";
    public static final String KEY_AI_PROFILES_JSON = "pref_saved_ai_profiles";
    public static final String KEY_AI_ACTIVE_PROFILE_ID = "active_profile_id";

    public static final String PREF_AO3_COOKIES = "ao3_cookie_prefs";
    public static final String KEY_COOKIE_STRINGS = "cookie_strings";
    public static final String KEY_GUEST_COOKIE_STRINGS = "guest_cookie_strings";
    public static final String KEY_TEMP_GUEST_MODE = "temp_guest_mode";

    public static final String PREF_AO3_SESSION = "ao3_session_prefs";
    public static final String KEY_SESSION_USERNAME = "cached_username";
    public static final String KEY_GUEST_NAME = "guest_name";
    public static final String KEY_GUEST_EMAIL = "guest_email";

    public static final String PREF_AO3_WORK_HIT = "ao3_work_hit_prefs";
    public static final String PREF_AO3_WORK_KUDOS = "ao3_work_kudos_prefs";
    public static final String PREF_AO3_RATE_LIMIT = "ao3_rate_limit_prefs";
    public static final String KEY_LAST_KUDOS_COMM_TIME = "last_kudos_comm_time_ms";

    public static final String PREF_ACTIVE_READING = "zreader_active_reading_session";
    public static final String KEY_RESUME_ACTIVE = "active";
    public static final String KEY_RESUME_URI = "file_uri";
    public static final String KEY_RESUME_TITLE = "file_title";
    public static final String KEY_RESUME_SHELF_ID = "shelf_id";
    public static final String KEY_RESUME_ADULT_CONFIRMED = "adult_confirmed";

    public static class ActiveReadingSession {
        @NonNull public final String fileUri;
        @Nullable public final String fileTitle;
        @Nullable public final String shelfId;
        public final boolean adultConfirmed;

        public ActiveReadingSession(@NonNull String fileUri,
                                    @Nullable String fileTitle,
                                    @Nullable String shelfId,
                                    boolean adultConfirmed) {
            this.fileUri = fileUri;
            this.fileTitle = fileTitle;
            this.shelfId = shelfId;
            this.adultConfirmed = adultConfirmed;
        }
    }

    public static class SessionState {
        @Nullable public final String username;
        @Nullable public final String guestName;
        @Nullable public final String guestEmail;

        public SessionState(@Nullable String username, @Nullable String guestName, @Nullable String guestEmail) {
            this.username = username;
            this.guestName = guestName;
            this.guestEmail = guestEmail;
        }
    }

    public static class CookieStoreState {
        @NonNull public final Set<String> mainCookies;
        @NonNull public final Set<String> guestCookies;
        public final boolean tempGuestMode;

        public CookieStoreState(@NonNull Set<String> mainCookies,
                                @NonNull Set<String> guestCookies,
                                boolean tempGuestMode) {
            this.mainCookies = mainCookies;
            this.guestCookies = guestCookies;
            this.tempGuestMode = tempGuestMode;
        }
    }

    /**
     * 偏好存储后端接口，支持 Android 实机与 JVM 内存测试实现无缝切换
     */
    public interface Backend {
        @Nullable
        SharedPreferences getPreferences(@NonNull String prefName, boolean encrypted);

        boolean deletePreferencesFileSync(@NonNull String prefName);

        @NonNull
        List<String> listPrefNamesWithPrefix(@NonNull String prefix);
    }

    @Nullable
    private final Backend backend;
    private final ConcurrentHashMap<String, SharedPreferences> cachedPrefs = new ConcurrentHashMap<>();

    public PreferencesStore(@Nullable Context context) {
        if (context != null) {
            this.backend = new AndroidBackend(context.getApplicationContext());
        } else {
            this.backend = null;
        }
    }

    public PreferencesStore(@NonNull Backend customBackend) {
        this.backend = customBackend;
    }

    @NonNull
    public static InMemoryBackend createInMemoryBackend() {
        return new InMemoryBackend();
    }

    @Nullable
    private SharedPreferences getPrefs(@NonNull String prefName, boolean encrypted) {
        if (backend == null) {
            return null;
        }
        return cachedPrefs.computeIfAbsent(prefName, key -> backend.getPreferences(key, encrypted));
    }

    private void evictCachedPref(@NonNull String prefName) {
        cachedPrefs.remove(prefName);
    }

    // =========================================================================
    // 1. 三层配置 (Global / Shelf Override / Book Override / Split UI)
    // =========================================================================

    @NonNull
    public Map<String, Object> loadAllEntries(@NonNull String prefName) {
        SharedPreferences sp = getPrefs(prefName, false);
        if (sp == null) {
            return Collections.emptyMap();
        }
        Map<String, ?> all = sp.getAll();
        if (all == null || all.isEmpty()) {
            return Collections.emptyMap();
        }
        return new LinkedHashMap<>(all);
    }

    public void saveGlobalSettings(@NonNull Map<String, Object> entries, boolean sync) {
        SharedPreferences sp = getPrefs(PREF_GLOBAL_SETTINGS, false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.clear();
        putTypedEntries(editor, entries);
        commitOrApply(editor, sync);
    }

    public void patchGlobalSettings(@NonNull Map<String, Object> toPut,
                                    @NonNull Collection<String> toRemove,
                                    boolean sync) {
        patchEntries(PREF_GLOBAL_SETTINGS, toPut, toRemove, sync);
    }

    @NonNull
    public Map<String, Object> loadWorkInfoSettings() {
        return loadAllEntries(PREF_WORK_INFO_SETTINGS);
    }

    public void saveWorkInfoSettings(@NonNull Map<String, Object> entries, boolean sync) {
        if (entries.isEmpty()) {
            deleteWorkInfoSettingsFile();
            return;
        }
        SharedPreferences sp = getPrefs(PREF_WORK_INFO_SETTINGS, false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.clear();
        putTypedEntries(editor, entries);
        commitOrApply(editor, sync);
    }

    public void patchWorkInfoSettings(@NonNull Map<String, Object> toPut,
                                      @NonNull Collection<String> toRemove,
                                      boolean sync) {
        patchEntries(PREF_WORK_INFO_SETTINGS, toPut, toRemove, sync);
    }

    public boolean deleteWorkInfoSettingsFile() {
        return clearAndDeletePlainPrefFile(PREF_WORK_INFO_SETTINGS);
    }

    @NonNull
    public Map<String, Object> loadShelfSettings(@NonNull String shelfId) {
        return loadAllEntries(getShelfPrefName(shelfId));
    }

    public void saveShelfSettings(@NonNull String shelfId, @NonNull Map<String, Object> entries, boolean sync) {
        if (entries.isEmpty()) {
            deleteShelfSettingsFile(shelfId);
            return;
        }
        SharedPreferences sp = getPrefs(getShelfPrefName(shelfId), false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.clear();
        putTypedEntries(editor, entries);
        commitOrApply(editor, sync);
    }

    public void patchShelfSettings(@NonNull String shelfId,
                                   @NonNull Map<String, Object> toPut,
                                   @NonNull Collection<String> toRemove,
                                   boolean sync) {
        patchEntries(getShelfPrefName(shelfId), toPut, toRemove, sync);
    }

    public boolean deleteShelfSettingsFile(@NonNull String shelfId) {
        String prefName = getShelfPrefName(shelfId);
        return clearAndDeletePlainPrefFile(prefName);
    }

    @NonNull
    public Map<String, Object> loadBookSettings(@NonNull String bookUri) {
        Map<String, Object> exact = loadAllEntries(getBookPrefName(bookUri));
        if (!exact.isEmpty()) {
            return exact;
        }
        for (String variant : StorageUriNormalizer.collectUriVariants(bookUri)) {
            if (!variant.equals(bookUri)) {
                Map<String, Object> alt = loadAllEntries(getBookPrefName(variant));
                if (!alt.isEmpty()) {
                    return alt;
                }
            }
        }
        return Collections.emptyMap();
    }

    public void saveBookSettings(@NonNull String bookUri, @NonNull Map<String, Object> entries, boolean sync) {
        if (entries.isEmpty()) {
            deleteBookSettingsFile(bookUri);
            return;
        }
        SharedPreferences sp = getPrefs(getBookPrefName(bookUri), false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.clear();
        putTypedEntries(editor, entries);
        commitOrApply(editor, sync);
    }

    public void patchBookSettings(@NonNull String bookUri,
                                  @NonNull Map<String, Object> toPut,
                                  @NonNull Collection<String> toRemove,
                                  boolean sync) {
        patchEntries(getBookPrefName(bookUri), toPut, toRemove, sync);
    }

    private void patchEntries(@NonNull String prefName,
                              @NonNull Map<String, Object> toPut,
                              @NonNull Collection<String> toRemove,
                              boolean sync) {
        if (toPut.isEmpty() && toRemove.isEmpty()) {
            return;
        }
        SharedPreferences sp = getPrefs(prefName, false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        for (String removeKey : toRemove) {
            if (removeKey != null) {
                editor.remove(removeKey);
            }
        }
        if (!toPut.isEmpty()) {
            putTypedEntries(editor, toPut);
        }
        commitOrApply(editor, sync);
    }

    public boolean deleteBookSettingsFile(@NonNull String bookUri) {
        boolean anyDeleted = false;
        Set<String> prefNames = new HashSet<>();
        prefNames.add(getBookPrefName(bookUri));
        for (String variant : StorageUriNormalizer.collectUriVariants(bookUri)) {
            prefNames.add(getBookPrefName(variant));
        }
        for (String prefName : prefNames) {
            if (clearAndDeletePlainPrefFile(prefName)) {
                anyDeleted = true;
            }
        }
        return anyDeleted;
    }

    public void migrateBookSettings(@NonNull String oldUri, @NonNull String newUri) {
        if (oldUri.equals(newUri)) {
            return;
        }
        Map<String, Object> existing = loadBookSettings(oldUri);
        if (!existing.isEmpty()) {
            saveBookSettings(newUri, existing, true);
        }
        deleteBookSettingsFile(oldUri);
    }

    @NonNull
    public List<String> listShelfOverrideIds() {
        if (backend == null) {
            return Collections.emptyList();
        }
        List<String> names = backend.listPrefNamesWithPrefix(PREF_SHELF_PREFIX);
        List<String> ids = new ArrayList<>(names.size());
        for (String name : names) {
            if (name.length() > PREF_SHELF_PREFIX.length()) {
                ids.add(name.substring(PREF_SHELF_PREFIX.length()));
            }
        }
        return ids;
    }

    @NonNull
    public List<String> listBookOverrideHashes() {
        if (backend == null) {
            return Collections.emptyList();
        }
        List<String> names = backend.listPrefNamesWithPrefix(PREF_BOOK_PREFIX);
        List<String> hashes = new ArrayList<>(names.size());
        for (String name : names) {
            if (name.length() > PREF_BOOK_PREFIX.length()) {
                hashes.add(name.substring(PREF_BOOK_PREFIX.length()));
            }
        }
        return hashes;
    }

    public boolean deleteBookOverrideByHash(@NonNull String hash) {
        return clearAndDeletePlainPrefFile(PREF_BOOK_PREFIX + hash);
    }

    public float loadSettingsSplitRatio(float defaultRatio) {
        SharedPreferences sp = getPrefs(PREF_SETTINGS_UI, false);
        return sp != null ? sp.getFloat(KEY_SPLIT_RATIO, defaultRatio) : defaultRatio;
    }

    public void saveSettingsSplitRatio(float ratio) {
        SharedPreferences sp = getPrefs(PREF_SETTINGS_UI, false);
        if (sp != null) {
            sp.edit().putFloat(KEY_SPLIT_RATIO, ratio).apply();
        }
    }

    public void clearSettingValueAcrossOverrides(@NonNull Collection<String> prefKeys, @NonNull String targetValue) {
        if (prefKeys.isEmpty()) {
            return;
        }
        List<String> prefNames = new ArrayList<>();
        for (String shelfId : listShelfOverrideIds()) {
            prefNames.add(getShelfPrefName(shelfId));
        }
        for (String hash : listBookOverrideHashes()) {
            prefNames.add(PREF_BOOK_PREFIX + hash);
        }
        for (String prefName : prefNames) {
            SharedPreferences sp = getPrefs(prefName, false);
            if (sp == null) continue;
            Map<String, ?> all = sp.getAll();
            if (all == null || all.isEmpty()) continue;
            List<String> toRemove = null;
            for (String key : prefKeys) {
                if (key == null) continue;
                Object val = all.get(key);
                if (val != null && targetValue.equals(String.valueOf(val))) {
                    if (toRemove == null) toRemove = new ArrayList<>(2);
                    toRemove.add(key);
                }
            }
            if (toRemove != null && !toRemove.isEmpty()) {
                if (toRemove.size() >= all.size()) {
                    clearAndDeletePlainPrefFile(prefName);
                } else {
                    SharedPreferences.Editor editor = sp.edit();
                    for (String k : toRemove) {
                        editor.remove(k);
                    }
                    commitOrApply(editor, false);
                }
            }
        }
    }

    @NonNull
    public Set<String> collectSettingValuesAcrossOverrides(@NonNull String prefKey) {
        Set<String> values = new HashSet<>();
        if (prefKey.trim().isEmpty()) {
            return values;
        }
        List<String> prefNames = new ArrayList<>();
        for (String shelfId : listShelfOverrideIds()) {
            prefNames.add(getShelfPrefName(shelfId));
        }
        for (String hash : listBookOverrideHashes()) {
            prefNames.add(PREF_BOOK_PREFIX + hash);
        }
        for (String prefName : prefNames) {
            SharedPreferences sp = getPrefs(prefName, false);
            if (sp == null) continue;
            Map<String, ?> all = sp.getAll();
            if (all == null || all.isEmpty()) continue;
            Object val = all.get(prefKey);
            if (val != null) {
                String str = String.valueOf(val).trim();
                if (!str.isEmpty()) {
                    values.add(str);
                }
            }
        }
        return values;
    }

    @NonNull
    public static String getShelfPrefName(@Nullable String shelfId) {
        return PREF_SHELF_PREFIX + (shelfId != null ? shelfId : "default");
    }

    @NonNull
    public static String getBookPrefName(@Nullable String bookUri) {
        if (bookUri == null) {
            return PREF_BOOK_PREFIX + "default";
        }
        return PREF_BOOK_PREFIX + StorageUriNormalizer.md5Hex(bookUri);
    }

    private boolean clearAndDeletePlainPrefFile(@NonNull String prefName) {
        SharedPreferences sp = getPrefs(prefName, false);
        if (sp != null) {
            try {
                sp.edit().clear().commit();
            } catch (Throwable ignored) {
            }
        }
        evictCachedPref(prefName);
        if (backend != null) {
            return backend.deletePreferencesFileSync(prefName);
        }
        return false;
    }

    // =========================================================================
    // 2. AI Profile (Encrypted)
    // =========================================================================

    @Nullable
    public String loadAiProfilesJson() {
        SharedPreferences sp = getPrefs(PREF_AI_PROFILES, true);
        return sp != null ? sp.getString(KEY_AI_PROFILES_JSON, null) : null;
    }

    @Nullable
    public String loadActiveAiProfileId() {
        SharedPreferences sp = getPrefs(PREF_AI_PROFILES, true);
        return sp != null ? sp.getString(KEY_AI_ACTIVE_PROFILE_ID, null) : null;
    }

    public void saveAiProfiles(@NonNull String profilesJson, @Nullable String activeProfileId) {
        SharedPreferences sp = getPrefs(PREF_AI_PROFILES, true);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.putString(KEY_AI_PROFILES_JSON, profilesJson);
        if (activeProfileId != null) {
            editor.putString(KEY_AI_ACTIVE_PROFILE_ID, activeProfileId);
        } else {
            editor.remove(KEY_AI_ACTIVE_PROFILE_ID);
        }
        editor.apply();
    }

    public void clearAiProfiles() {
        SharedPreferences sp = getPrefs(PREF_AI_PROFILES, true);
        if (sp == null) {
            return;
        }
        try {
            sp.edit()
                    .remove(KEY_AI_PROFILES_JSON)
                    .remove(KEY_AI_ACTIVE_PROFILE_ID)
                    .commit();
        } catch (Throwable e) {
            Log.e(TAG, "Failed clearing AI profiles", e);
        }
    }

    // =========================================================================
    // 3. AO3 Cookie Store (Encrypted - 严禁调用 Editor.clear())
    // =========================================================================

    @NonNull
    public CookieStoreState loadAo3CookieState() {
        SharedPreferences sp = getPrefs(PREF_AO3_COOKIES, true);
        if (sp == null) {
            return new CookieStoreState(Collections.emptySet(), Collections.emptySet(), false);
        }
        Set<String> main = new HashSet<>(sp.getStringSet(KEY_COOKIE_STRINGS, Collections.emptySet()));
        Set<String> guest = new HashSet<>(sp.getStringSet(KEY_GUEST_COOKIE_STRINGS, Collections.emptySet()));
        boolean tempGuest = sp.getBoolean(KEY_TEMP_GUEST_MODE, false);
        return new CookieStoreState(main, guest, tempGuest);
    }

    public void saveAo3CookieSet(boolean isGuestStore, @NonNull Set<String> encodedCookies) {
        SharedPreferences sp = getPrefs(PREF_AO3_COOKIES, true);
        if (sp == null) {
            return;
        }
        String key = isGuestStore ? KEY_GUEST_COOKIE_STRINGS : KEY_COOKIE_STRINGS;
        sp.edit().putStringSet(key, new HashSet<>(encodedCookies)).apply();
    }

    public void saveAo3TempGuestMode(boolean enabled, boolean sync) {
        SharedPreferences sp = getPrefs(PREF_AO3_COOKIES, true);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = enabled
                ? sp.edit().putBoolean(KEY_TEMP_GUEST_MODE, true)
                : sp.edit().remove(KEY_TEMP_GUEST_MODE);
        commitOrApply(editor, sync);
    }

    public void clearAo3Cookies() {
        SharedPreferences sp = getPrefs(PREF_AO3_COOKIES, true);
        if (sp == null) {
            return;
        }
        try {
            sp.edit()
                    .remove(KEY_COOKIE_STRINGS)
                    .remove(KEY_GUEST_COOKIE_STRINGS)
                    .remove(KEY_TEMP_GUEST_MODE)
                    .commit();
        } catch (Throwable e) {
            Log.e(TAG, "Failed removing encrypted cookie entries", e);
        }
    }

    // =========================================================================
    // 4. AO3 Session (Encrypted - 严禁调用 Editor.clear())
    // =========================================================================

    @NonNull
    public SessionState loadAo3SessionState() {
        SharedPreferences sp = getPrefs(PREF_AO3_SESSION, true);
        if (sp == null) {
            return new SessionState(null, null, null);
        }
        return new SessionState(
                sp.getString(KEY_SESSION_USERNAME, null),
                sp.getString(KEY_GUEST_NAME, null),
                sp.getString(KEY_GUEST_EMAIL, null)
        );
    }

    public void saveAo3SessionUsername(@Nullable String username) {
        SharedPreferences sp = getPrefs(PREF_AO3_SESSION, true);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        if (username != null) {
            editor.putString(KEY_SESSION_USERNAME, username);
        } else {
            editor.remove(KEY_SESSION_USERNAME);
        }
        editor.apply();
    }

    public void saveAo3GuestCommentIdentity(@Nullable String guestName, @Nullable String guestEmail) {
        SharedPreferences sp = getPrefs(PREF_AO3_SESSION, true);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        if (guestName != null) {
            editor.putString(KEY_GUEST_NAME, guestName);
        } else {
            editor.remove(KEY_GUEST_NAME);
        }
        if (guestEmail != null) {
            editor.putString(KEY_GUEST_EMAIL, guestEmail);
        } else {
            editor.remove(KEY_GUEST_EMAIL);
        }
        editor.apply();
    }

    public void clearAo3SessionAll() {
        SharedPreferences sp = getPrefs(PREF_AO3_SESSION, true);
        if (sp == null) {
            return;
        }
        try {
            sp.edit()
                    .remove(KEY_SESSION_USERNAME)
                    .remove(KEY_GUEST_NAME)
                    .remove(KEY_GUEST_EMAIL)
                    .commit();
        } catch (Throwable e) {
            Log.e(TAG, "Failed removing encrypted session entries", e);
        }
    }

    // =========================================================================
    // 5. AO3 Work Hit / Kudos 24h 去重与点赞冷却 (严禁对 Hit/Kudos SP 调用 clear())
    // =========================================================================

    @NonNull
    public Map<String, Long> loadWorkHitTimestamps() {
        return loadTimestampMap(PREF_AO3_WORK_HIT);
    }

    public void applyWorkHitUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
        applyTimestampUpdates(PREF_AO3_WORK_HIT, toPut, toRemove);
    }

    public int pruneExpiredWorkHits(long expireBeforeTimestampMs) {
        return pruneExpiredTimestamps(PREF_AO3_WORK_HIT, expireBeforeTimestampMs);
    }

    @NonNull
    public Map<String, Long> loadWorkKudosTimestamps() {
        return loadTimestampMap(PREF_AO3_WORK_KUDOS);
    }

    public void applyWorkKudosUpdates(@NonNull Map<String, Long> toPut, @NonNull Collection<String> toRemove) {
        applyTimestampUpdates(PREF_AO3_WORK_KUDOS, toPut, toRemove);
    }

    public int pruneExpiredWorkKudos(long expireBeforeTimestampMs) {
        return pruneExpiredTimestamps(PREF_AO3_WORK_KUDOS, expireBeforeTimestampMs);
    }

    @NonNull
    private Map<String, Long> loadTimestampMap(@NonNull String prefName) {
        SharedPreferences sp = getPrefs(prefName, false);
        if (sp == null) {
            return Collections.emptyMap();
        }
        Map<String, ?> all = sp.getAll();
        if (all == null || all.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Long> result = new HashMap<>();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (entry.getValue() instanceof Long) {
                result.put(entry.getKey(), (Long) entry.getValue());
            } else if (entry.getValue() instanceof Integer) {
                result.put(entry.getKey(), ((Integer) entry.getValue()).longValue());
            }
        }
        return result;
    }

    private void applyTimestampUpdates(@NonNull String prefName,
                                       @NonNull Map<String, Long> toPut,
                                       @NonNull Collection<String> toRemove) {
        if (toPut.isEmpty() && toRemove.isEmpty()) {
            return;
        }
        SharedPreferences sp = getPrefs(prefName, false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        for (String key : toRemove) {
            editor.remove(key);
        }
        for (Map.Entry<String, Long> entry : toPut.entrySet()) {
            editor.putLong(entry.getKey(), entry.getValue());
        }
        editor.apply();
    }

    private int pruneExpiredTimestamps(@NonNull String prefName, long expireBeforeTimestampMs) {
        Map<String, Long> all = loadTimestampMap(prefName);
        if (all.isEmpty()) {
            return 0;
        }
        List<String> toRemove = new ArrayList<>();
        for (Map.Entry<String, Long> entry : all.entrySet()) {
            Long ts = entry.getValue();
            if (ts == null || ts <= 0L || ts < expireBeforeTimestampMs) {
                toRemove.add(entry.getKey());
            }
        }
        if (!toRemove.isEmpty()) {
            applyTimestampUpdates(prefName, Collections.emptyMap(), toRemove);
        }
        return toRemove.size();
    }

    public long loadLastKudosCommunicationTimeMs() {
        SharedPreferences sp = getPrefs(PREF_AO3_RATE_LIMIT, false);
        return sp != null ? sp.getLong(KEY_LAST_KUDOS_COMM_TIME, 0L) : 0L;
    }

    public void saveLastKudosCommunicationTimeMs(long timestampMs) {
        SharedPreferences sp = getPrefs(PREF_AO3_RATE_LIMIT, false);
        if (sp != null) {
            sp.edit().putLong(KEY_LAST_KUDOS_COMM_TIME, timestampMs).apply();
        }
    }

    public void clearRateLimitState() {
        SharedPreferences sp = getPrefs(PREF_AO3_RATE_LIMIT, false);
        if (sp != null) {
            sp.edit().remove(KEY_LAST_KUDOS_COMM_TIME).apply();
        }
    }

    @Nullable
    public static ActiveReadingSession loadAutoResumeSessionFast(@Nullable Context context) {
        if (context == null) {
            return null;
        }
        Context appCtx = context.getApplicationContext();
        SharedPreferences activeSp = appCtx.getSharedPreferences(PREF_ACTIVE_READING, Context.MODE_PRIVATE);
        ActiveReadingSession session = readActiveReadingSession(activeSp);
        if (session == null) {
            return null;
        }
        String trimmedUri = session.fileUri.trim();
        if (trimmedUri.toLowerCase(java.util.Locale.ROOT).startsWith("mock://")) {
            return null;
        }
        SharedPreferences globalSp = appCtx.getSharedPreferences(PREF_GLOBAL_SETTINGS, Context.MODE_PRIVATE);
        if (!readResumeLastReadingEnabled(globalSp)) {
            return null;
        }
        return session;
    }

    @Nullable
    public ActiveReadingSession loadActiveReadingSession() {
        return readActiveReadingSession(getPrefs(PREF_ACTIVE_READING, false));
    }

    @Nullable
    private static ActiveReadingSession readActiveReadingSession(@Nullable SharedPreferences sp) {
        if (sp == null || !sp.getBoolean(KEY_RESUME_ACTIVE, false)) {
            return null;
        }
        String fileUri = sp.getString(KEY_RESUME_URI, null);
        if (fileUri == null || fileUri.trim().isEmpty()) {
            return null;
        }
        String fileTitle = sp.getString(KEY_RESUME_TITLE, null);
        String shelfId = sp.getString(KEY_RESUME_SHELF_ID, null);
        boolean adultConfirmed = sp.getBoolean(KEY_RESUME_ADULT_CONFIRMED, false);
        return new ActiveReadingSession(fileUri, fileTitle, shelfId, adultConfirmed);
    }

    public void saveActiveReadingSession(@NonNull String fileUri,
                                         @Nullable String fileTitle,
                                         @Nullable String shelfId,
                                         boolean adultConfirmed) {
        if (fileUri.trim().isEmpty()) {
            return;
        }
        SharedPreferences sp = getPrefs(PREF_ACTIVE_READING, false);
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.putBoolean(KEY_RESUME_ACTIVE, true);
        editor.putString(KEY_RESUME_URI, fileUri);
        if (fileTitle != null) {
            editor.putString(KEY_RESUME_TITLE, fileTitle);
        } else {
            editor.remove(KEY_RESUME_TITLE);
        }
        if (shelfId != null && !shelfId.trim().isEmpty()) {
            editor.putString(KEY_RESUME_SHELF_ID, shelfId);
        } else {
            editor.remove(KEY_RESUME_SHELF_ID);
        }
        editor.putBoolean(KEY_RESUME_ADULT_CONFIRMED, adultConfirmed);
        editor.apply();
    }

    public void clearActiveReadingSession() {
        SharedPreferences sp = getPrefs(PREF_ACTIVE_READING, false);
        if (sp != null) {
            sp.edit()
                    .putBoolean(KEY_RESUME_ACTIVE, false)
                    .remove(KEY_RESUME_URI)
                    .remove(KEY_RESUME_TITLE)
                    .remove(KEY_RESUME_SHELF_ID)
                    .remove(KEY_RESUME_ADULT_CONFIRMED)
                    .apply();
        }
    }

    public boolean isResumeLastReadingEnabled() {
        return readResumeLastReadingEnabled(getPrefs(PREF_GLOBAL_SETTINGS, false));
    }

    private static boolean readResumeLastReadingEnabled(@Nullable SharedPreferences sp) {
        if (sp == null) {
            return true;
        }
        String key = "resume_last_reading";
        if (!sp.contains(key)) {
            return true;
        }
        try {
            return sp.getBoolean(key, true);
        } catch (ClassCastException e) {
            Object raw = sp.getAll().get(key);
            if (raw instanceof String) {
                return Boolean.parseBoolean((String) raw);
            }
            return true;
        }
    }

    // =========================================================================
    // 内部工具
    // =========================================================================

    @SuppressWarnings("unchecked")
    private static void putTypedEntries(@NonNull SharedPreferences.Editor editor, @NonNull Map<String, Object> entries) {
        for (Map.Entry<String, Object> entry : entries.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (key == null || val == null) {
                continue;
            }
            if (val instanceof Boolean) {
                editor.putBoolean(key, (Boolean) val);
            } else if (val instanceof Integer) {
                editor.putInt(key, (Integer) val);
            } else if (val instanceof Long) {
                editor.putLong(key, (Long) val);
            } else if (val instanceof Float) {
                editor.putFloat(key, (Float) val);
            } else if (val instanceof Set<?>) {
                editor.putStringSet(key, (Set<String>) val);
            } else {
                editor.putString(key, String.valueOf(val));
            }
        }
    }

    private static void commitOrApply(@NonNull SharedPreferences.Editor editor, boolean sync) {
        if (sync) {
            editor.commit();
        } else {
            editor.apply();
        }
    }

    // =========================================================================
    // Backend 实现：Android Context / JVM 测试内存后端
    // =========================================================================

    private static class AndroidBackend implements Backend {
        private final Context appContext;

        AndroidBackend(@NonNull Context appContext) {
            this.appContext = appContext;
        }

        @Override
        @Nullable
        public SharedPreferences getPreferences(@NonNull String prefName, boolean encrypted) {
            if (encrypted) {
                return SecurePreferencesFactory.createEncryptedPreferences(appContext, prefName);
            }
            return appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE);
        }

        @Override
        public boolean deletePreferencesFileSync(@NonNull String prefName) {
            boolean deleted = false;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    deleted = appContext.deleteSharedPreferences(prefName);
                }
            } catch (Throwable ignored) {
            }
            try {
                File dir = getSharedPrefsDir();
                if (dir != null && dir.exists()) {
                    File xml = new File(dir, prefName + ".xml");
                    if (xml.exists() && xml.delete()) {
                        deleted = true;
                    }
                    File bak = new File(dir, prefName + ".xml.bak");
                    if (bak.exists()) {
                        bak.delete();
                    }
                }
            } catch (Throwable ignored) {
            }
            return deleted;
        }

        @Override
        @NonNull
        public List<String> listPrefNamesWithPrefix(@NonNull String prefix) {
            List<String> result = new ArrayList<>();
            File dir = getSharedPrefsDir();
            if (dir == null || !dir.exists() || !dir.isDirectory()) {
                return result;
            }
            File[] files = dir.listFiles();
            if (files == null) {
                return result;
            }
            for (File f : files) {
                if (f.isFile()) {
                    String name = f.getName();
                    if (name.startsWith(prefix) && name.endsWith(".xml")) {
                        result.add(name.substring(0, name.length() - 4));
                    }
                }
            }
            return result;
        }

        @Nullable
        private File getSharedPrefsDir() {
            try {
                File dataDir = new File(appContext.getApplicationInfo().dataDir);
                return new File(dataDir, "shared_prefs");
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /**
     * JVM 单元测试专用的内存 SharedPreferences 后端，支持直接注入自定义 SharedPreferences（如断言无 clear 调用）
     */
    public static class InMemoryBackend implements Backend {
        private final Map<String, SharedPreferences> stores = new ConcurrentHashMap<>();

        public void registerPreferences(@NonNull String prefName, @NonNull SharedPreferences prefs) {
            stores.put(prefName, prefs);
        }

        @Override
        @NonNull
        public SharedPreferences getPreferences(@NonNull String prefName, boolean encrypted) {
            return stores.computeIfAbsent(prefName, k -> new MapSharedPreferences());
        }

        @Override
        public boolean deletePreferencesFileSync(@NonNull String prefName) {
            return stores.remove(prefName) != null;
        }

        @Override
        @NonNull
        public List<String> listPrefNamesWithPrefix(@NonNull String prefix) {
            List<String> result = new ArrayList<>();
            for (String key : stores.keySet()) {
                if (key.startsWith(prefix)) {
                    result.add(key);
                }
            }
            return result;
        }
    }

    public static class MapSharedPreferences implements SharedPreferences {
        private final Map<String, Object> data = new HashMap<>();

        @Override
        public synchronized Map<String, ?> getAll() {
            return new HashMap<>(data);
        }

        @Nullable
        @Override
        public synchronized String getString(String key, @Nullable String defValue) {
            Object v = data.get(key);
            return v instanceof String ? (String) v : defValue;
        }

        @SuppressWarnings("unchecked")
        @Nullable
        @Override
        public synchronized Set<String> getStringSet(String key, @Nullable Set<String> defValues) {
            Object v = data.get(key);
            return v instanceof Set<?> ? new HashSet<>((Set<String>) v) : defValues;
        }

        @Override
        public synchronized int getInt(String key, int defValue) {
            Object v = data.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }

        @Override
        public synchronized long getLong(String key, long defValue) {
            Object v = data.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }

        @Override
        public synchronized float getFloat(String key, float defValue) {
            Object v = data.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }

        @Override
        public synchronized boolean getBoolean(String key, boolean defValue) {
            Object v = data.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }

        @Override
        public synchronized boolean contains(String key) {
            return data.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Set<String> removals = new HashSet<>();
                private boolean clearRequested = false;

                @Override
                public Editor putString(String key, @Nullable String value) {
                    pending.put(key, value);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, @Nullable Set<String> values) {
                    pending.put(key, values != null ? new HashSet<>(values) : null);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    pending.put(key, value);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    pending.put(key, value);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    pending.put(key, value);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    pending.put(key, value);
                    removals.remove(key);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    removals.add(key);
                    pending.remove(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    clearRequested = true;
                    pending.clear();
                    removals.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    synchronized (MapSharedPreferences.this) {
                        if (clearRequested) {
                            data.clear();
                        }
                        for (String r : removals) {
                            data.remove(r);
                        }
                        for (Map.Entry<String, Object> e : pending.entrySet()) {
                            if (e.getValue() == null) {
                                data.remove(e.getKey());
                            } else {
                                data.put(e.getKey(), e.getValue());
                            }
                        }
                    }
                    return true;
                }

                @Override
                public void apply() {
                    commit();
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }
    }
}
