package io.github.lecret4.zreader.settings.font;

import android.content.Context;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 字体选项不可变模型 (FontOption)
 * 统一表达内置预设字体与用户导入的自定义字体，使用 String ID 作为持久化凭据。
 */
public final class FontOption {

    public static final String ID_SYSTEM = "system";
    public static final String ID_SANS = "sans";
    public static final String ID_SERIF = "serif";
    public static final String ID_MONOSPACE = "monospace";
    public static final String CUSTOM_ID_PREFIX = "custom:";

    private static final List<FontOption> BUILT_IN_FONTS = Collections.unmodifiableList(Arrays.asList(
            builtIn(ID_SYSTEM, R.string.font_family_system),
            builtIn(ID_SANS, R.string.font_family_sans),
            builtIn(ID_SERIF, R.string.font_family_serif),
            builtIn(ID_MONOSPACE, R.string.font_family_monospace)
    ));

    @NonNull
    private final String id;
    @StringRes
    private final int displayNameRes;
    @Nullable
    private final String customDisplayName;
    @Nullable
    private final String fileName;
    private final long fileSizeBytes;
    @Nullable
    private final String sha256;
    private final long addedAt;
    private final boolean builtIn;

    private FontOption(@NonNull String id,
                       @StringRes int displayNameRes,
                       @Nullable String customDisplayName,
                       @Nullable String fileName,
                       long fileSizeBytes,
                       @Nullable String sha256,
                       long addedAt,
                       boolean builtIn) {
        this.id = id;
        this.displayNameRes = displayNameRes;
        this.customDisplayName = customDisplayName;
        this.fileName = fileName;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256 = sha256;
        this.addedAt = addedAt;
        this.builtIn = builtIn;
    }

    @NonNull
    public static FontOption builtIn(@NonNull String id, @StringRes int displayNameRes) {
        return new FontOption(id, displayNameRes, null, null, 0L, null, 0L, true);
    }

    @NonNull
    public static FontOption custom(@NonNull String id,
                                    @NonNull String displayName,
                                    @NonNull String fileName,
                                    long fileSizeBytes,
                                    @Nullable String sha256,
                                    long addedAt) {
        return new FontOption(id, 0, displayName, fileName, fileSizeBytes, sha256, addedAt, false);
    }

    @NonNull
    public FontOption withCustomDisplayName(@NonNull String newDisplayName) {
        if (builtIn) return this;
        return new FontOption(id, 0, newDisplayName, fileName, fileSizeBytes, sha256, addedAt, false);
    }

    @NonNull
    public static List<FontOption> getBuiltInFonts() {
        return BUILT_IN_FONTS;
    }

    public static boolean isBuiltInId(@Nullable String id) {
        if (id == null) return false;
        for (FontOption opt : BUILT_IN_FONTS) {
            if (opt.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static FontOption findBuiltIn(@Nullable String id) {
        if (id == null) return null;
        for (FontOption opt : BUILT_IN_FONTS) {
            if (opt.id.equals(id)) {
                return opt;
            }
        }
        return null;
    }

    @NonNull
    public static Typeface resolveBuiltInTypeface(@Nullable String id) {
        if (ID_SANS.equals(id)) return Typeface.SANS_SERIF;
        if (ID_SERIF.equals(id)) return Typeface.SERIF;
        if (ID_MONOSPACE.equals(id)) return Typeface.MONOSPACE;
        return Typeface.DEFAULT;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @StringRes
    public int getDisplayNameRes() {
        return displayNameRes;
    }

    @Nullable
    public String getCustomDisplayName() {
        return customDisplayName;
    }

    @NonNull
    public String getDisplayName(@Nullable Context context) {
        if (builtIn) {
            if (context != null && displayNameRes != 0) {
                return context.getString(displayNameRes);
            }
            return id;
        }
        if (customDisplayName != null && !customDisplayName.trim().isEmpty()) {
            return customDisplayName;
        }
        return fileName != null ? fileName : id;
    }

    @Nullable
    public String getFileName() {
        return fileName;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    @Nullable
    public String getSha256() {
        return sha256;
    }

    public long getAddedAt() {
        return addedAt;
    }

    public boolean isBuiltIn() {
        return builtIn;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FontOption)) return false;
        FontOption that = (FontOption) o;
        return id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
