package io.github.lecret4.zreader.settings.font;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.storage.IStorageService;
import io.github.lecret4.zreader.storage.StorageManager;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.FileUtils;

/**
 * 自定义字体注册、导入、缓存与生命周期管理中心 (CustomFontManager)
 * <p>
 * 职责：
 * 1. 维护内置预设与用户导入字体的有序列表，通过 custom_fonts.json 与 fonts/ 持久化；
 * 2. 缓存已加载的 Android Typeface 实例，保证阅读器与卡片列表滑动零 I/O 阻塞；
 * 3. 提供基于 SAF Uri 的后台异步校验导入、SHA-256 去重、重命名、安全删除与失效引用回退。
 */
public final class CustomFontManager {

    public static final float FONT_WEIGHT_MIN = 0.0f;
    public static final float FONT_WEIGHT_MAX = 10.0f;
    public static final float FONT_WEIGHT_DEFAULT = 0.0f;
    private static final float STROKE_FACTOR_PER_LEVEL = 0.0045f;
    private static final float MAX_EFFECTIVE_STROKE_LEVEL = 100.0f;

    public static final long MAX_FONT_FILE_BYTES = 100L * 1024L * 1024L;
    public static final String[] FONT_PICKER_MIME_TYPES = new String[]{
            "font/*",
            "application/x-font-ttf",
            "application/x-font-opentype",
            "application/vnd.ms-opentype",
            "application/octet-stream",
            "*/*"
    };

    public static final class ResolvedFont {
        @NonNull
        public final Typeface typeface;
        public final boolean weightAppliedNatively;

        public ResolvedFont(@NonNull Typeface typeface, boolean weightAppliedNatively) {
            this.typeface = typeface;
            this.weightAppliedNatively = weightAppliedNatively;
        }
    }

    public static final class ImportResult {
        public final boolean success;
        public final boolean duplicate;
        @Nullable
        public final FontOption font;
        @Nullable
        public final String errorMessage;

        private ImportResult(boolean success, boolean duplicate, @Nullable FontOption font, @Nullable String errorMessage) {
            this.success = success;
            this.duplicate = duplicate;
            this.font = font;
            this.errorMessage = errorMessage;
        }

        @NonNull
        public static ImportResult success(@NonNull FontOption font, boolean duplicate) {
            return new ImportResult(true, duplicate, font, null);
        }

        @NonNull
        public static ImportResult failure(@NonNull String errorMessage) {
            return new ImportResult(false, false, null, errorMessage);
        }
    }

    public interface ImportCallback {
        void onComplete(@NonNull ImportResult result);
    }

    public interface OnFontsChangedListener {
        void onFontsChanged();
    }

    private static volatile CustomFontManager instance;

    @Nullable
    private final IStorageService storage;
    @Nullable
    private final SettingManager settingManagerOverride;
    private final Object lock = new Object();
    private final List<FontOption> customFonts = new ArrayList<>();
    private final Map<String, Typeface> typefaceCache = new ConcurrentHashMap<>();
    private final Map<String, FontMetadataParser.WeightAxisInfo> weightAxisCache = new ConcurrentHashMap<>();
    private final List<OnFontsChangedListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicLong version = new AtomicLong(1L);
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ZReader-CustomFonts");
        t.setDaemon(true);
        return t;
    });

    private CustomFontManager(@Nullable IStorageService storage, @Nullable SettingManager settingManagerOverride) {
        this.storage = storage;
        this.settingManagerOverride = settingManagerOverride;
        loadFromStorage();
    }

    @NonNull
    public static CustomFontManager getInstance(@Nullable Context context) {
        if (instance == null) {
            synchronized (CustomFontManager.class) {
                if (instance == null) {
                    Context appCtx = context != null ? context.getApplicationContext() : AppServices.getAppContext();
                    IStorageService storage = appCtx != null ? StorageManager.getInstance(appCtx) : null;
                    instance = new CustomFontManager(storage, null);
                }
            }
        }
        return instance;
    }

    @NonNull
    public static CustomFontManager createForTesting(@Nullable IStorageService storage,
                                                     @Nullable SettingManager settingManager) {
        return new CustomFontManager(storage, settingManager);
    }

    public long getVersion() {
        return version.get();
    }

    public void addListener(@Nullable OnFontsChangedListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@Nullable OnFontsChangedListener listener) {
        listeners.remove(listener);
    }

    @NonNull
    public List<FontOption> getCustomFonts() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(customFonts));
        }
    }

    @NonNull
    public List<FontOption> getAllFonts() {
        List<FontOption> builtIns = FontOption.getBuiltInFonts();
        synchronized (lock) {
            List<FontOption> all = new ArrayList<>(builtIns.size() + customFonts.size());
            all.addAll(builtIns);
            all.addAll(customFonts);
            return Collections.unmodifiableList(all);
        }
    }

    @Nullable
    public FontOption findFont(@Nullable String fontId) {
        if (fontId == null) return null;
        FontOption builtIn = FontOption.findBuiltIn(fontId);
        if (builtIn != null) return builtIn;
        synchronized (lock) {
            for (FontOption opt : customFonts) {
                if (opt.getId().equals(fontId)) {
                    return opt;
                }
            }
        }
        return null;
    }

    @NonNull
    public String resolveEffectiveFontId(@Nullable String fontId) {
        if (fontId == null || fontId.trim().isEmpty()) {
            return FontOption.ID_SYSTEM;
        }
        if (FontOption.isBuiltInId(fontId)) {
            return fontId;
        }
        return findFont(fontId) != null ? fontId : FontOption.ID_SYSTEM;
    }

    public static float clampFontWeight(float level) {
        if (!Float.isFinite(level) || level <= FONT_WEIGHT_MIN) {
            return FONT_WEIGHT_MIN;
        }
        return level;
    }

    public static float mapVariableWeight(@NonNull FontMetadataParser.WeightAxisInfo axis, float level) {
        float clamped = clampFontWeight(level);
        if (clamped <= 0.0f || !axis.supported || axis.maxWeight <= axis.defaultWeight) {
            return axis.defaultWeight;
        }
        float effectiveMax = (axis.defaultWeight < 900f)
                ? Math.min(axis.maxWeight, 900f)
                : axis.maxWeight;
        float mapped = axis.defaultWeight + (effectiveMax - axis.defaultWeight) * (clamped / FONT_WEIGHT_MAX);
        return Math.max(axis.minWeight, Math.min(axis.maxWeight, mapped));
    }

    @NonNull
    public Typeface resolveTypeface(@Nullable String fontId) {
        return resolveFont(fontId, FONT_WEIGHT_DEFAULT).typeface;
    }

    @NonNull
    public ResolvedFont resolveFont(@Nullable String fontId, float fontWeightLevel) {
        float level = clampFontWeight(fontWeightLevel);
        if (fontId == null || fontId.trim().isEmpty() || FontOption.isBuiltInId(fontId)) {
            return new ResolvedFont(FontOption.resolveBuiltInTypeface(fontId), level <= 0.0f);
        }

        Typeface baseTf = typefaceCache.get(fontId);
        File file = null;
        if (baseTf == null || (level > 0.0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)) {
            FontOption opt = findFont(fontId);
            if (opt == null || opt.getFileName() == null || storage == null) {
                return new ResolvedFont(Typeface.DEFAULT, level <= 0.0f);
            }
            file = storage.getCustomFontFile(opt.getFileName());
            if (file == null || !file.exists() || !file.isFile()) {
                return new ResolvedFont(Typeface.DEFAULT, level <= 0.0f);
            }
        }

        if (baseTf == null) {
            baseTf = tryLoadTypefaceFromFile(file);
            if (baseTf == null) {
                return new ResolvedFont(Typeface.DEFAULT, level <= 0.0f);
            }
            typefaceCache.put(fontId, baseTf);
        }

        if (level <= 0.0f) {
            return new ResolvedFont(baseTf, true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && file != null) {
            FontMetadataParser.WeightAxisInfo axis = getOrLoadWeightAxis(fontId, file);
            if (axis.supported && axis.maxWeight > axis.defaultWeight) {
                float targetWght = Math.round(mapVariableWeight(axis, level) * 10.0f) / 10.0f;
                String wghtStr = (Math.abs(targetWght - Math.round(targetWght)) < 1e-4f)
                        ? String.valueOf(Math.round(targetWght))
                        : String.format(Locale.US, "%.1f", targetWght);
                String variantKey = fontId + "#wght:" + wghtStr;
                Typeface variantTf = typefaceCache.get(variantKey);
                if (variantTf == null) {
                    variantTf = tryLoadVariableTypefaceFromFile(file, wghtStr);
                    if (variantTf != null) {
                        typefaceCache.put(variantKey, variantTf);
                    }
                }
                if (variantTf != null) {
                    return new ResolvedFont(variantTf, true);
                }
            }
        }

        return new ResolvedFont(baseTf, false);
    }

    @NonNull
    public static Typeface resolveTypeface(@Nullable Context context, @Nullable String fontId) {
        return resolveFont(context, fontId, FONT_WEIGHT_DEFAULT).typeface;
    }

    @NonNull
    public static ResolvedFont resolveFont(@Nullable Context context, @Nullable String fontId, float fontWeightLevel) {
        float level = clampFontWeight(fontWeightLevel);
        if (fontId == null || fontId.trim().isEmpty() || FontOption.isBuiltInId(fontId)) {
            return new ResolvedFont(FontOption.resolveBuiltInTypeface(fontId), level <= 0.0f);
        }
        Context ctx = context != null ? context : AppServices.getAppContext();
        if (ctx == null && instance == null) {
            return new ResolvedFont(Typeface.DEFAULT, level <= 0.0f);
        }
        return getInstance(ctx).resolveFont(fontId, level);
    }

    /**
     * 将字体与文字粗细统一应用到 TextView。
     * 注意：若采用描边补粗，需在 setTextSize 之后调用本方法，以便按最新像素字号计算描边宽度。
     */
    public static void applyFont(@Nullable TextView tv,
                                 @NonNull Typeface typeface,
                                 int style,
                                 float fontWeightLevel,
                                 boolean weightAppliedNatively) {
        if (tv == null) return;
        if (style == Typeface.NORMAL) {
            tv.setTypeface(typeface);
        } else {
            tv.setTypeface(typeface, style);
        }

        float level = clampFontWeight(fontWeightLevel);
        TextPaint paint = tv.getPaint();
        if (level > 0.0f && !weightAppliedNatively) {
            float effectiveLevel = Math.min(level, MAX_EFFECTIVE_STROKE_LEVEL);
            float factor = effectiveLevel * STROKE_FACTOR_PER_LEVEL;
            if ((style & Typeface.BOLD) != 0) {
                factor *= 0.5f;
            }
            float strokePx = Math.max(0.1f, tv.getTextSize() * factor);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(strokePx);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
        } else {
            if (paint.getStyle() != Paint.Style.FILL) {
                paint.setStyle(Paint.Style.FILL);
            }
            if (paint.getStrokeWidth() != 0f) {
                paint.setStrokeWidth(0f);
            }
        }
        tv.invalidate();
    }

    @NonNull
    private FontMetadataParser.WeightAxisInfo getOrLoadWeightAxis(@NonNull String fontId, @NonNull File file) {
        FontMetadataParser.WeightAxisInfo cached = weightAxisCache.get(fontId);
        if (cached != null) {
            return cached;
        }
        FontMetadataParser.WeightAxisInfo parsed = FontMetadataParser.parseWeightAxis(file);
        weightAxisCache.put(fontId, parsed);
        return parsed;
    }

    public void importFontAsync(@NonNull Context context,
                                @NonNull Uri sourceUri,
                                @NonNull ImportCallback callback) {
        final Context appCtx = context.getApplicationContext();
        final Handler handler = new Handler(Looper.getMainLooper());
        ioExecutor.execute(() -> {
            ImportResult result = importFontInternal(appCtx, sourceUri);
            handler.post(() -> callback.onComplete(result));
        });
    }

    public static void importAndApplyAsync(@NonNull Context context,
                                           @NonNull Uri sourceUri,
                                           @NonNull SettingManager settingManager,
                                           @NonNull SettingKey targetKey,
                                           @NonNull SettingContext targetContext,
                                           @Nullable Runnable onUiRefresh) {
        final Context appCtx = context.getApplicationContext();
        getInstance(appCtx).importFontAsync(appCtx, sourceUri, result -> {
            if (result.success && result.font != null) {
                settingManager.set(targetKey, result.font.getId(), targetContext);
                String msg = appCtx.getString(
                        result.duplicate ? R.string.settings_font_import_duplicate : R.string.settings_font_import_success,
                        result.font.getDisplayName(appCtx)
                );
                android.widget.Toast.makeText(appCtx, msg, android.widget.Toast.LENGTH_SHORT).show();
                if (onUiRefresh != null) {
                    onUiRefresh.run();
                }
            } else {
                String err = result.errorMessage != null ? result.errorMessage : appCtx.getString(R.string.settings_font_import_failed);
                android.widget.Toast.makeText(appCtx, err, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    @NonNull
    private ImportResult importFontInternal(@NonNull Context context, @NonNull Uri sourceUri) {
        if (storage == null) {
            return ImportResult.failure(context.getString(R.string.settings_font_import_failed));
        }

        String rawFileName = FileUtils.getFileName(context, sourceUri);
        String extFromName = extractSupportedExt(rawFileName);
        if (rawFileName != null && hasDisallowedExplicitExtension(rawFileName)) {
            return ImportResult.failure(context.getString(R.string.settings_font_import_unsupported));
        }

        String tempToken = "tmp_import_" + UUID.randomUUID().toString().replace("-", "");
        File writtenTempFile = null;
        try {
            try (InputStream in = context.getContentResolver().openInputStream(sourceUri)) {
                if (in == null) {
                    return ImportResult.failure(context.getString(R.string.settings_font_import_failed));
                }
                writtenTempFile = storage.writeCustomFontStreamAtomically(tempToken, in);
            }

            long sizeBytes = writtenTempFile.length();
            if (sizeBytes <= 12) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_corrupted));
            }
            if (sizeBytes > MAX_FONT_FILE_BYTES) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_too_large));
            }

            FontMetadataParser.ParseResult parsed = FontMetadataParser.parse(writtenTempFile);
            if (!parsed.valid || parsed.extension == null) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_unsupported));
            }

            Typeface loaded = tryLoadTypefaceFromFile(writtenTempFile);
            if (loaded == null) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_corrupted));
            }

            String sha256 = computeSha256Hex(writtenTempFile);
            if (sha256 != null) {
                FontOption existing = findBySha256(sha256);
                if (existing != null) {
                    storage.deleteCustomFontFile(tempToken);
                    typefaceCache.putIfAbsent(existing.getId(), loaded);
                    return ImportResult.success(existing, true);
                }
            }

            String finalExt = (extFromName != null) ? extFromName : parsed.extension;
            String uuidPart = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            String fontId = FontOption.CUSTOM_ID_PREFIX + uuidPart;
            String finalFileName = "font_" + uuidPart + "." + finalExt;

            File targetFile = storage.getCustomFontFile(finalFileName);
            if (targetFile == null) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_failed));
            }
            if (!writtenTempFile.renameTo(targetFile)) {
                storage.deleteCustomFontFile(tempToken);
                return ImportResult.failure(context.getString(R.string.settings_font_import_failed));
            }

            String displayName = (parsed.displayName != null && !parsed.displayName.trim().isEmpty())
                    ? parsed.displayName.trim()
                    : FontMetadataParser.cleanDisplayNameFromFileName(rawFileName);
            if (displayName.isEmpty()) {
                displayName = finalFileName;
            }

            FontOption newFont = FontOption.custom(
                    fontId,
                    displayName,
                    finalFileName,
                    sizeBytes,
                    sha256,
                    System.currentTimeMillis()
            );

            synchronized (lock) {
                customFonts.add(newFont);
                persistSyncLocked();
                typefaceCache.put(fontId, loaded);
                weightAxisCache.put(fontId, parsed.weightAxis);
                version.incrementAndGet();
            }
            notifyChanged();
            return ImportResult.success(newFont, false);
        } catch (Exception e) {
            if (writtenTempFile != null) {
                storage.deleteCustomFontFile(tempToken);
            }
            return ImportResult.failure(context.getString(R.string.settings_font_import_failed));
        }
    }

    /**
     * 供单元测试与无 SAF 场景直接注册字体文件并走完整入库校验
     */
    @NonNull
    public ImportResult importFontFileSync(@NonNull File sourceFile, @Nullable String originalName) {
        if (storage == null || !sourceFile.exists() || !sourceFile.isFile()) {
            return ImportResult.failure("Source file not available");
        }
        long sizeBytes = sourceFile.length();
        if (sizeBytes <= 12 || sizeBytes > MAX_FONT_FILE_BYTES) {
            return ImportResult.failure("Invalid font file size");
        }
        FontMetadataParser.ParseResult parsed = FontMetadataParser.parse(sourceFile);
        if (!parsed.valid || parsed.extension == null) {
            return ImportResult.failure("Unsupported font file");
        }
        try (InputStream in = new java.io.FileInputStream(sourceFile)) {
            String sha256 = computeSha256Hex(sourceFile);
            if (sha256 != null) {
                FontOption existing = findBySha256(sha256);
                if (existing != null) {
                    return ImportResult.success(existing, true);
                }
            }
            String uuidPart = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            String fontId = FontOption.CUSTOM_ID_PREFIX + uuidPart;
            String finalFileName = "font_" + uuidPart + "." + parsed.extension;
            storage.writeCustomFontStreamAtomically(finalFileName, in);

            String displayName = (parsed.displayName != null && !parsed.displayName.trim().isEmpty())
                    ? parsed.displayName.trim()
                    : FontMetadataParser.cleanDisplayNameFromFileName(originalName != null ? originalName : sourceFile.getName());
            if (displayName.isEmpty()) {
                displayName = finalFileName;
            }
            FontOption opt = FontOption.custom(fontId, displayName, finalFileName, sizeBytes, sha256, System.currentTimeMillis());
            synchronized (lock) {
                customFonts.add(opt);
                persistSyncLocked();
                version.incrementAndGet();
            }
            notifyChanged();
            return ImportResult.success(opt, false);
        } catch (Exception e) {
            return ImportResult.failure("Failed to import font");
        }
    }

    public boolean renameCustomFont(@NonNull String fontId, @NonNull String newDisplayName) {
        String trimmed = newDisplayName.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        boolean updated = false;
        synchronized (lock) {
            for (int i = 0; i < customFonts.size(); i++) {
                FontOption current = customFonts.get(i);
                if (current.getId().equals(fontId)) {
                    if (trimmed.equals(current.getCustomDisplayName())) {
                        return true;
                    }
                    customFonts.set(i, current.withCustomDisplayName(trimmed));
                    persistSyncLocked();
                    version.incrementAndGet();
                    updated = true;
                    break;
                }
            }
        }
        if (updated) {
            notifyChanged();
        }
        return updated;
    }

    public boolean deleteCustomFont(@NonNull String fontId) {
        FontOption removed = null;
        synchronized (lock) {
            for (int i = 0; i < customFonts.size(); i++) {
                if (customFonts.get(i).getId().equals(fontId)) {
                    removed = customFonts.remove(i);
                    persistSyncLocked();
                    evictFontCachesLocked(fontId);
                    version.incrementAndGet();
                    break;
                }
            }
        }
        if (removed == null) {
            return false;
        }
        if (storage != null && removed.getFileName() != null) {
            storage.deleteCustomFontFile(removed.getFileName());
        }
        SettingManager sm = settingManagerOverride != null ? settingManagerOverride : AppServices.getSettingManager();
        if (sm != null) {
            sm.clearFontReferences(fontId);
        }
        notifyChanged();
        return true;
    }

    @Nullable
    private FontOption findBySha256(@NonNull String sha256) {
        synchronized (lock) {
            for (FontOption opt : customFonts) {
                if (sha256.equalsIgnoreCase(opt.getSha256())) {
                    return opt;
                }
            }
        }
        return null;
    }

    private void loadFromStorage() {
        if (storage == null) return;
        String raw = storage.loadCustomFontsJson();
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            List<FontOption> loaded = new ArrayList<>();
            boolean needsResave = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String id = obj.optString("id", "").trim();
                String displayName = obj.optString("displayName", "").trim();
                String fileName = obj.optString("fileName", "").trim();
                long fileSize = obj.optLong("fileSizeBytes", 0L);
                String sha256 = obj.optString("sha256", "").trim();
                long addedAt = obj.optLong("addedAt", 0L);

                if (id.isEmpty() || fileName.isEmpty()) {
                    needsResave = true;
                    continue;
                }
                File f = storage.getCustomFontFile(fileName);
                if (f == null || !f.exists() || !f.isFile()) {
                    needsResave = true;
                    continue;
                }
                loaded.add(FontOption.custom(id, displayName.isEmpty() ? fileName : displayName, fileName, fileSize, sha256.isEmpty() ? null : sha256, addedAt));
            }
            synchronized (lock) {
                customFonts.clear();
                customFonts.addAll(loaded);
                if (needsResave) {
                    persistSyncLocked();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void persistSyncLocked() {
        if (storage == null) return;
        JSONArray arr = new JSONArray();
        for (FontOption opt : customFonts) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", opt.getId());
                obj.put("displayName", opt.getCustomDisplayName() != null ? opt.getCustomDisplayName() : "");
                obj.put("fileName", opt.getFileName() != null ? opt.getFileName() : "");
                obj.put("fileSizeBytes", opt.getFileSizeBytes());
                if (opt.getSha256() != null) {
                    obj.put("sha256", opt.getSha256());
                }
                obj.put("addedAt", opt.getAddedAt());
                arr.put(obj);
            } catch (Exception ignored) {
            }
        }
        storage.saveCustomFontsJsonSync(arr.toString());
    }

    private void notifyChanged() {
        for (OnFontsChangedListener l : listeners) {
            try {
                l.onFontsChanged();
            } catch (Exception ignored) {
            }
        }
    }

    private void evictFontCachesLocked(@NonNull String fontId) {
        typefaceCache.remove(fontId);
        String prefix = fontId + "#wght:";
        for (String key : new ArrayList<>(typefaceCache.keySet())) {
            if (key.startsWith(prefix)) {
                typefaceCache.remove(key);
            }
        }
        weightAxisCache.remove(fontId);
    }

    @Nullable
    private static Typeface tryLoadTypefaceFromFile(@NonNull File file) {
        try {
            Typeface tf;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tf = new Typeface.Builder(file).build();
            } else {
                tf = Typeface.createFromFile(file);
            }
            return tf;
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static Typeface tryLoadVariableTypefaceFromFile(@NonNull File file, @NonNull String weight) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        try {
            return new Typeface.Builder(file)
                    .setFontVariationSettings("'wght' " + weight)
                    .build();
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static String extractSupportedExt(@Nullable String fileName) {
        if (fileName == null) return null;
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ttf")) return "ttf";
        if (lower.endsWith(".otf")) return "otf";
        if (lower.endsWith(".ttc")) return "ttc";
        return null;
    }

    private static boolean hasDisallowedExplicitExtension(@NonNull String fileName) {
        String trimmed = fileName.trim().toLowerCase(Locale.ROOT);
        int dot = trimmed.lastIndexOf('.');
        if (dot <= 0 || dot >= trimmed.length() - 1) {
            return false;
        }
        String ext = trimmed.substring(dot + 1);
        return !"ttf".equals(ext) && !"otf".equals(ext) && !"ttc".equals(ext);
    }

    @Nullable
    private static String computeSha256Hex(@NonNull File file) {
        try (InputStream fis = new java.io.FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            int len;
            while ((len = fis.read(buf)) != -1) {
                md.update(buf, 0, len);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
