package io.github.lecret4.zreader.settings.background;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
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

/**
 * 阅读器自定义背景图片管理中心 (ReaderBackgroundManager)
 * <p>
 * 职责：
 * 1. 基于 SAF Uri 异步导入图片，自动校正 EXIF 方向并按最大分辨率降采样压缩保存至私有目录 backgrounds/；
 * 2. 管理单张背景图片的加载缓存（按目标尺寸降采样防 OOM）与顶部像素亮度统计（用于状态栏图标深浅色自适应）；
 * 3. 更换或移除背景图片时安全清理不再被任何作用域引用的旧物理文件。
 */
public final class ReaderBackgroundManager {

    public static final long MAX_IMAGE_FILE_BYTES = 50L * 1024L * 1024L;
    public static final int MAX_IMPORT_DIMENSION_PX = 2560;

    @NonNull
    public static Intent createGalleryPickerIntent() {
        Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        intent.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    @NonNull
    public static Intent createFallbackImageGetContentIntent() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    public static final class LoadedBackground {
        @NonNull
        public final String fileName;
        @NonNull
        public final Bitmap bitmap;
        public final int sourceWidth;
        public final int sourceHeight;
        public final int topAvgColor;

        public LoadedBackground(@NonNull String fileName,
                                @NonNull Bitmap bitmap,
                                int sourceWidth,
                                int sourceHeight,
                                int topAvgColor) {
            this.fileName = fileName;
            this.bitmap = bitmap;
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.topAvgColor = topAvgColor;
        }
    }

    public static final class ImportResult {
        public final boolean success;
        @Nullable
        public final String fileName;
        @Nullable
        public final String errorMessage;

        private ImportResult(boolean success, @Nullable String fileName, @Nullable String errorMessage) {
            this.success = success;
            this.fileName = fileName;
            this.errorMessage = errorMessage;
        }

        @NonNull
        public static ImportResult success(@NonNull String fileName) {
            return new ImportResult(true, fileName, null);
        }

        @NonNull
        public static ImportResult failure(@NonNull String errorMessage) {
            return new ImportResult(false, null, errorMessage);
        }
    }

    public interface ImportCallback {
        void onComplete(@NonNull ImportResult result);
    }

    public interface LoadCallback {
        void onLoaded(@Nullable LoadedBackground background);
    }

    public interface PageBackgroundCallback {
        void onApplied(boolean hasBackground);
    }

    private static volatile ReaderBackgroundManager instance;

    @Nullable
    private final IStorageService storage;
    private final LruCache<String, LoadedBackground> bitmapCache;
    private final AtomicLong version = new AtomicLong(1L);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ZReader-Backgrounds");
        t.setDaemon(true);
        return t;
    });

    private ReaderBackgroundManager(@Nullable IStorageService storage) {
        this.storage = storage;
        int maxMemoryKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        int cacheSizeKb = Math.max(4096, Math.min(24576, maxMemoryKb / 10));
        this.bitmapCache = new LruCache<String, LoadedBackground>(cacheSizeKb) {
            @Override
            protected int sizeOf(String key, LoadedBackground value) {
                return (value != null && value.bitmap != null)
                        ? Math.max(1, value.bitmap.getAllocationByteCount() / 1024)
                        : 1;
            }
        };
    }

    @NonNull
    public static ReaderBackgroundManager getInstance(@Nullable Context context) {
        if (instance == null) {
            synchronized (ReaderBackgroundManager.class) {
                if (instance == null) {
                    Context appCtx = context != null ? context.getApplicationContext() : AppServices.getAppContext();
                    IStorageService storage = appCtx != null ? StorageManager.getInstance(appCtx) : null;
                    instance = new ReaderBackgroundManager(storage);
                }
            }
        }
        return instance;
    }

    @NonNull
    public static ReaderBackgroundManager createForTesting(@Nullable IStorageService storage) {
        return new ReaderBackgroundManager(storage);
    }

    public long getVersion() {
        return version.get();
    }

    public static boolean hasBackground(@Nullable String fileName) {
        return fileName != null && !fileName.trim().isEmpty();
    }

    @Nullable
    public File getBackgroundFile(@Nullable String fileName) {
        if (!hasBackground(fileName) || storage == null) {
            return null;
        }
        File file = storage.getCustomBackgroundFile(fileName.trim());
        return (file != null && file.exists() && file.isFile()) ? file : null;
    }

    @Nullable
    public LoadedBackground getCachedBackground(@Nullable String fileName, int reqWidth, int reqHeight) {
        if (!hasBackground(fileName)) {
            return null;
        }
        String key = buildCacheKey(fileName.trim(), reqWidth, reqHeight);
        LoadedBackground hit = bitmapCache.get(key);
        if (hit != null && !hit.bitmap.isRecycled()) {
            return hit;
        }
        return null;
    }

    public void loadBackgroundAsync(@Nullable String fileName,
                                    int reqWidth,
                                    int reqHeight,
                                    @NonNull LoadCallback callback) {
        if (!hasBackground(fileName)) {
            callback.onLoaded(null);
            return;
        }
        final String trimmed = fileName.trim();
        final int targetW = Math.max(64, reqWidth);
        final int targetH = Math.max(64, reqHeight);
        LoadedBackground cached = getCachedBackground(trimmed, targetW, targetH);
        if (cached != null) {
            callback.onLoaded(cached);
            return;
        }
        ioExecutor.execute(() -> {
            LoadedBackground loaded = loadBackgroundSync(trimmed, targetW, targetH);
            mainHandler.post(() -> callback.onLoaded(loaded));
        });
    }

    @Nullable
    public LoadedBackground loadBackgroundSync(@Nullable String fileName, int reqWidth, int reqHeight) {
        if (!hasBackground(fileName)) {
            return null;
        }
        String trimmed = fileName.trim();
        int targetW = Math.max(64, reqWidth);
        int targetH = Math.max(64, reqHeight);
        String cacheKey = buildCacheKey(trimmed, targetW, targetH);
        LoadedBackground cached = bitmapCache.get(cacheKey);
        if (cached != null && !cached.bitmap.isRecycled()) {
            return cached;
        }
        File file = getBackgroundFile(trimmed);
        if (file == null) {
            return null;
        }
        try {
            BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
            boundsOpts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), boundsOpts);
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return null;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetW, targetH);
            decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), decodeOpts);
            if (bitmap == null) {
                return null;
            }
            int topAvgColor = computeTopStripAverageColor(bitmap);
            LoadedBackground result = new LoadedBackground(
                    trimmed,
                    bitmap,
                    boundsOpts.outWidth,
                    boundsOpts.outHeight,
                    topAvgColor
            );
            bitmapCache.put(cacheKey, result);
            return result;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void importAndApplyAsync(@NonNull Context context,
                                           @NonNull Uri sourceUri,
                                           @NonNull SettingManager settingManager,
                                           @NonNull SettingKey targetKey,
                                           @NonNull SettingContext targetContext,
                                           @Nullable Runnable onUiRefresh) {
        final Context appCtx = context.getApplicationContext();
        ReaderBackgroundManager manager = getInstance(appCtx);
        manager.importImageAsync(appCtx, sourceUri, result -> {
            if (result.success && result.fileName != null) {
                settingManager.set(targetKey, result.fileName, targetContext);
                manager.pruneUnusedFilesAsync(settingManager);
                Toast.makeText(appCtx, R.string.settings_bg_import_success, Toast.LENGTH_SHORT).show();
                if (onUiRefresh != null) {
                    onUiRefresh.run();
                }
            } else {
                String err = result.errorMessage != null
                        ? result.errorMessage
                        : appCtx.getString(R.string.settings_bg_import_failed);
                Toast.makeText(appCtx, err, Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void importImageAsync(@NonNull Context context,
                                 @NonNull Uri sourceUri,
                                 @NonNull ImportCallback callback) {
        final Context appCtx = context.getApplicationContext();
        ioExecutor.execute(() -> {
            ImportResult result = importImageInternal(appCtx, sourceUri);
            mainHandler.post(() -> callback.onComplete(result));
        });
    }

    @NonNull
    public ImportResult importImageFileSync(@NonNull Context context, @NonNull File sourceFile) {
        if (storage == null || !sourceFile.exists() || !sourceFile.isFile()) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
        }
        return transcodeAndStoreFile(context, sourceFile);
    }

    public void clearAndPrune(@NonNull SettingManager settingManager, @NonNull SettingContext targetContext) {
        settingManager.set(SettingKey.READER_BG_IMAGE, "", targetContext);
        pruneUnusedFilesAsync(settingManager);
    }

    public void pruneUnusedFilesAsync(@NonNull SettingManager settingManager) {
        ioExecutor.execute(() -> pruneUnusedFilesSync(settingManager));
    }

    public void pruneUnusedFilesSync(@NonNull SettingManager settingManager) {
        if (storage == null) {
            return;
        }
        File dir = storage.getBackgroundsDirectory();
        if (dir == null || !dir.isDirectory()) {
            return;
        }
        Set<String> referenced = new HashSet<>(settingManager.collectReferencedBackgroundImages());
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            if (f == null || !f.isFile()) {
                continue;
            }
            String name = f.getName();
            if (name.startsWith("tmp_") || name.startsWith(".")) {
                continue;
            }
            if (!referenced.contains(name)) {
                f.delete();
            }
        }
    }

    @NonNull
    private ImportResult importImageInternal(@NonNull Context context, @NonNull Uri sourceUri) {
        if (storage == null) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
        }
        String tempToken = "tmp_bg_" + UUID.randomUUID().toString().replace("-", "");
        File tempFile = null;
        try {
            try (InputStream in = context.getContentResolver().openInputStream(sourceUri)) {
                if (in == null) {
                    return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
                }
                tempFile = storage.writeCustomBackgroundStreamAtomically(tempToken, in);
            }
            return transcodeAndStoreFile(context, tempFile);
        } catch (Throwable t) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
        } finally {
            storage.deleteCustomBackgroundFile(tempToken);
        }
    }

    @NonNull
    private ImportResult transcodeAndStoreFile(@NonNull Context context, @NonNull File sourceFile) {
        if (storage == null) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
        }
        long sizeBytes = sourceFile.length();
        if (sizeBytes <= 0) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_invalid));
        }
        if (sizeBytes > MAX_IMAGE_FILE_BYTES) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_too_large));
        }

        Bitmap decoded = null;
        Bitmap processed = null;
        try {
            BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
            boundsOpts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), boundsOpts);
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return ImportResult.failure(context.getString(R.string.settings_bg_import_invalid));
            }

            int orientation = readExifOrientation(sourceFile);
            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = calculateInSampleSize(
                    boundsOpts.outWidth, boundsOpts.outHeight,
                    MAX_IMPORT_DIMENSION_PX, MAX_IMPORT_DIMENSION_PX
            );
            decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            decoded = BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), decodeOpts);
            if (decoded == null) {
                return ImportResult.failure(context.getString(R.string.settings_bg_import_invalid));
            }

            processed = applyOrientationAndClamp(decoded, orientation, MAX_IMPORT_DIMENSION_PX);
            boolean preserveAlpha = processed.hasAlpha();
            String ext = preserveAlpha ? "png" : "jpg";
            Bitmap.CompressFormat format = preserveAlpha ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
            int quality = preserveAlpha ? 100 : 92;

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            if (!processed.compress(format, quality, baos)) {
                return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
            }
            byte[] outputBytes = baos.toByteArray();
            String finalFileName = "bg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "." + ext;
            storage.writeCustomBackgroundStreamAtomically(finalFileName, new ByteArrayInputStream(outputBytes));
            version.incrementAndGet();
            return ImportResult.success(finalFileName);
        } catch (Throwable t) {
            return ImportResult.failure(context.getString(R.string.settings_bg_import_failed));
        } finally {
            if (processed != null && processed != decoded && !processed.isRecycled()) {
                processed.recycle();
            }
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    private static int readExifOrientation(@NonNull File file) {
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            return exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable ignored) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    @NonNull
    private static Bitmap applyOrientationAndClamp(@NonNull Bitmap source, int orientation, int maxDim) {
        Matrix matrix = new Matrix();
        boolean swapDims = false;
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90f);
                swapDims = true;
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270f);
                swapDims = true;
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.postScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.postRotate(90f);
                matrix.postScale(-1f, 1f);
                swapDims = true;
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.postRotate(270f);
                matrix.postScale(-1f, 1f);
                swapDims = true;
                break;
            default:
                break;
        }

        int orientedW = swapDims ? source.getHeight() : source.getWidth();
        int orientedH = swapDims ? source.getWidth() : source.getHeight();
        int longest = Math.max(orientedW, orientedH);
        float scale = (longest > maxDim && maxDim > 0) ? ((float) maxDim / (float) longest) : 1.0f;
        if (scale < 1.0f) {
            matrix.postScale(scale, scale);
        }

        if (matrix.isIdentity()) {
            return source;
        }
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    public static int calculateInSampleSize(int rawWidth, int rawHeight, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (rawHeight > reqHeight || rawWidth > reqWidth) {
            int halfHeight = rawHeight / 2;
            int halfWidth = rawWidth / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private static int computeTopStripAverageColor(@NonNull Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w <= 0 || h <= 0) {
            return Color.WHITE;
        }
        int sampleMaxY = Math.max(1, h / 10);
        int cols = Math.min(12, w);
        int rows = Math.min(4, sampleMaxY);
        long rSum = 0;
        long gSum = 0;
        long bSum = 0;
        int count = 0;
        for (int r = 0; r < rows; r++) {
            int y = Math.min(sampleMaxY - 1, (r * sampleMaxY) / rows);
            for (int c = 0; c < cols; c++) {
                int x = Math.min(w - 1, (c * w) / cols);
                int pixel = bitmap.getPixel(x, y);
                rSum += Color.red(pixel);
                gSum += Color.green(pixel);
                bSum += Color.blue(pixel);
                count++;
            }
        }
        if (count == 0) {
            return Color.WHITE;
        }
        return Color.rgb((int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
    }

    @NonNull
    private static String buildCacheKey(@NonNull String fileName, int reqWidth, int reqHeight) {
        int bucketW = ((Math.max(64, reqWidth) + 63) / 64) * 64;
        int bucketH = ((Math.max(64, reqHeight) + 63) / 64) * 64;
        return fileName + "|" + bucketW + "x" + bucketH;
    }

    @NonNull
    public static Set<String> emptySet() {
        return Collections.emptySet();
    }

    /**
     * 将自定义背景图片绑定到整页背景 ImageView（带缓存命中与异步加载防错位校验）。
     */
    public static void bindPageBackgroundImageView(@NonNull Context context,
                                                   @Nullable ImageView targetView,
                                                   @Nullable String rawFileName,
                                                   @Nullable PageBackgroundCallback callback) {
        String bgFile = rawFileName != null ? rawFileName.trim() : "";
        if (targetView != null) {
            targetView.setTag(R.id.tag_bg_image_key, bgFile);
        }
        if (!hasBackground(bgFile)) {
            if (targetView != null) {
                targetView.setImageDrawable(null);
                targetView.setVisibility(View.GONE);
            }
            if (callback != null) {
                callback.onApplied(false);
            }
            return;
        }

        int screenW = Math.max(720, context.getResources().getDisplayMetrics().widthPixels);
        int screenH = Math.max(1280, context.getResources().getDisplayMetrics().heightPixels);
        ReaderBackgroundManager bgManager = getInstance(context);
        LoadedBackground cached = bgManager.getCachedBackground(bgFile, screenW, screenH);
        if (cached != null) {
            if (targetView != null) {
                targetView.setImageBitmap(cached.bitmap);
                targetView.setVisibility(View.VISIBLE);
            }
            if (callback != null) {
                callback.onApplied(true);
            }
            return;
        }

        bgManager.loadBackgroundAsync(bgFile, screenW, screenH, loaded -> {
            if (targetView != null) {
                Object activeKey = targetView.getTag(R.id.tag_bg_image_key);
                if (!bgFile.equals(activeKey)) {
                    return;
                }
            }
            if (loaded != null) {
                if (targetView != null) {
                    targetView.setImageBitmap(loaded.bitmap);
                    targetView.setVisibility(View.VISIBLE);
                }
                if (callback != null) {
                    callback.onApplied(true);
                }
            } else {
                if (targetView != null) {
                    targetView.setImageDrawable(null);
                    targetView.setVisibility(View.GONE);
                }
                if (callback != null) {
                    callback.onApplied(false);
                }
            }
        });
    }
}
