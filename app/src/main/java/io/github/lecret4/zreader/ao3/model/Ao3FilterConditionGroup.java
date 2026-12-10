package io.github.lecret4.zreader.ao3.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * AO3 筛选条件组模型 (Ao3FilterConditionGroup)
 * 职责：
 * 1. 封装单次完整筛选的归一化参数快照、时间戳及可选自定义名称（收藏条目可重命名）；
 * 2. 提供与当前筛选参数的语义比对能力（去重与“当前记录”标识匹配）；
 * 3. 懒构建单条筛选条件列表并支持 JSON 持久化读写。
 */
public class Ao3FilterConditionGroup {

    private final Ao3FilterParams params;
    private final long timestampMs;
    @NonNull
    private final String customName;
    @Nullable
    private transient List<Ao3FilterCondition> cachedConditions;
    private transient int cachedPriorityVersion = -1;

    public Ao3FilterConditionGroup(@NonNull Ao3FilterParams params, long timestampMs) {
        this(params, timestampMs, "");
    }

    public Ao3FilterConditionGroup(@NonNull Ao3FilterParams params,
                                   long timestampMs,
                                   @Nullable String customName) {
        this.params = params.normalizedCopy();
        this.timestampMs = Math.max(0L, timestampMs);
        this.customName = normalizeCustomName(customName);
    }

    @NonNull
    public Ao3FilterParams getParamsCopy() {
        return params.clone();
    }

    public long getTimestampMs() {
        return timestampMs;
    }

    @NonNull
    public String getCustomName() {
        return customName;
    }

    public boolean hasCustomName() {
        return !customName.isEmpty();
    }

    @NonNull
    public Ao3FilterConditionGroup withCustomName(@Nullable String newCustomName) {
        return new Ao3FilterConditionGroup(params, timestampMs, newCustomName);
    }

    @NonNull
    public String getDisplayLabel(@NonNull Context context) {
        return !customName.isEmpty() ? customName : formatShortTimestamp(context);
    }

    @NonNull
    public List<Ao3FilterCondition> getConditions() {
        int currentVersion = Ao3FilterCondition.getPriorityVersion();
        if (cachedConditions == null || cachedPriorityVersion != currentVersion) {
            cachedConditions = Collections.unmodifiableList(params.buildConditions());
            cachedPriorityVersion = currentVersion;
        }
        return cachedConditions;
    }

    public boolean sameFilterAs(@Nullable Ao3FilterParams other) {
        if (other == null) {
            return false;
        }
        return params.equals(other.normalizedCopy());
    }

    public boolean sameFilterAs(@Nullable Ao3FilterConditionGroup other) {
        return other != null && params.equals(other.params);
    }

    @NonNull
    public String formatShortTimestamp(@NonNull Context context) {
        return formatShortTimestamp(context, System.currentTimeMillis());
    }

    @NonNull
    public String formatShortTimestamp(@NonNull Context context, long nowMs) {
        long deltaMs = nowMs - timestampMs;
        if (deltaMs >= -5000L && deltaMs < 60_000L) {
            return context.getString(R.string.ao3_history_time_just_now);
        }

        Calendar nowCal = Calendar.getInstance();
        nowCal.setTimeInMillis(nowMs);
        Calendar targetCal = Calendar.getInstance();
        targetCal.setTimeInMillis(timestampMs);

        Date date = new Date(timestampMs);
        int nowYear = nowCal.get(Calendar.YEAR);
        int targetYear = targetCal.get(Calendar.YEAR);
        int nowDay = nowCal.get(Calendar.DAY_OF_YEAR);
        int targetDay = targetCal.get(Calendar.DAY_OF_YEAR);

        if (nowYear == targetYear && nowDay == targetDay) {
            return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(date);
        }

        Calendar yesterdayCal = (Calendar) nowCal.clone();
        yesterdayCal.add(Calendar.DAY_OF_YEAR, -1);
        if (yesterdayCal.get(Calendar.YEAR) == targetYear
                && yesterdayCal.get(Calendar.DAY_OF_YEAR) == targetDay) {
            String hm = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(date);
            return context.getString(R.string.ao3_history_time_yesterday, hm);
        }

        if (nowYear == targetYear) {
            return new SimpleDateFormat("MM-dd", Locale.getDefault()).format(date);
        }
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date);
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("params", params.toJson());
        obj.put("timestampMs", timestampMs);
        if (!customName.isEmpty()) {
            obj.put("customName", customName);
        }
        return obj;
    }

    @Nullable
    public static Ao3FilterConditionGroup fromJson(@Nullable JSONObject obj) {
        if (obj == null) {
            return null;
        }
        JSONObject paramsObj = obj.optJSONObject("params");
        if (paramsObj == null) {
            return null;
        }
        Ao3FilterParams parsed = Ao3FilterParams.fromJson(paramsObj).normalizedCopy();
        if (parsed.isDefault()) {
            return null;
        }
        long ts = obj.optLong("timestampMs", System.currentTimeMillis());
        String customName = obj.optString("customName", "");
        return new Ao3FilterConditionGroup(parsed, ts, customName);
    }

    @NonNull
    public static List<Ao3FilterConditionGroup> parseJsonList(@Nullable String rawJson) throws JSONException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        JSONArray arr = new JSONArray(rawJson.trim());
        List<Ao3FilterConditionGroup> loaded = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            Ao3FilterConditionGroup group = fromJson(obj);
            if (group != null && !containsSameFilter(loaded, group)) {
                loaded.add(group);
            }
        }
        return loaded;
    }

    @NonNull
    public static String serializeJsonList(@NonNull List<Ao3FilterConditionGroup> list) throws JSONException {
        JSONArray arr = new JSONArray();
        for (Ao3FilterConditionGroup group : list) {
            if (group != null) {
                arr.put(group.toJson());
            }
        }
        return arr.toString();
    }

    public static boolean containsSameFilter(@NonNull List<Ao3FilterConditionGroup> list,
                                             @NonNull Ao3FilterConditionGroup candidate) {
        for (Ao3FilterConditionGroup existing : list) {
            if (existing.sameFilterAs(candidate)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String normalizeCustomName(@Nullable String name) {
        return name != null ? name.trim() : "";
    }
}
