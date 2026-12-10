package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 作者个人主页详情实体 (Ao3AuthorProfile)
 * 对应 /users/{user}/profile 页面中的 My pseuds / I joined on / My user ID is / Bio 字段。
 * 实现 {@link TranslatableUnit} 支持个人简介的多语译文切换与进度调度。
 */
public class Ao3AuthorProfile implements Serializable, TranslatableUnit {

    private transient TranslationStatus translationStatus = TranslationStatus.IDLE;
    private transient String errorInfo = null;
    private transient Ao3AuthorProfile.Data translationData = null;

    private final Ao3AuthorProfile.Data originalData;

    public Ao3AuthorProfile(@Nullable String pseuds,
                            @Nullable String joinedDate,
                            @Nullable String userId,
                            @Nullable String bio) {
        this.originalData = new Ao3AuthorProfile.Data(pseuds, joinedDate, userId, bio);
    }

    @NonNull
    public String getPseuds() {
        return originalData.getPseuds();
    }

    @NonNull
    public String getJoinedDate() {
        return originalData.getJoinedDate();
    }

    @NonNull
    public String getUserId() {
        return originalData.getUserId();
    }

    @Nullable
    public String getBio() {
        return originalData.getBio();
    }

    @NonNull
    @Override
    public String getUnitId() {
        String key = !originalData.getUserId().isEmpty() ? originalData.getUserId() : originalData.getPseuds();
        return "author_profile:" + key;
    }

    @NonNull
    @Override
    public String getWorkId() {
        String key = !originalData.getUserId().isEmpty() ? originalData.getUserId() : originalData.getPseuds();
        return "author_profile_" + key;
    }

    @NonNull
    @Override
    public TranslationStatus getTranslationStatus() {
        return translationStatus != null ? translationStatus : TranslationStatus.IDLE;
    }

    @Override
    public void setTranslationStatus(@NonNull TranslationStatus status) {
        this.translationStatus = status;
        if (status != TranslationStatus.ERROR) {
            this.errorInfo = null;
        }
    }

    @Nullable
    @Override
    public String getErrorInfo() {
        return errorInfo;
    }

    @Override
    public void setErrorInfo(@Nullable String errorInfo) {
        this.errorInfo = errorInfo;
        if (errorInfo != null) {
            this.translationStatus = TranslationStatus.ERROR;
        }
    }

    @NonNull
    @Override
    public Ao3AuthorProfile.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3AuthorProfile.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3AuthorProfile.Data) {
            this.translationData = (Ao3AuthorProfile.Data) data;
        }
    }

    @NonNull
    @Override
    public Translatable createTranslationSkeleton(@NonNull String targetLanguage) {
        return originalData.createTranslationSkeleton();
    }

    @Override
    public boolean isFastStaticMappingOnly() {
        return false;
    }

    @Override
    public boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx) {
        if (settings == null) settings = AppServices.getSettingManager();
        if (settings == null) return true;
        return Ao3CardRenderConfig.get(settings).seriesDescTranslationEnabled;
    }

    public static final class Data implements Translatable, Serializable {
        private final String pseuds;
        private final String joinedDate;
        private final String userId;
        private final List<String> bioLines = new ArrayList<>();
        private final List<String> bioSeparators = new ArrayList<>();

        public Data(@Nullable String pseuds,
                    @Nullable String joinedDate,
                    @Nullable String userId,
                    @Nullable String bio) {
            this(pseuds, joinedDate, userId, SimpleStyleCodec.splitLinesForSlots(bio));
        }

        private Data(@Nullable String pseuds,
                     @Nullable String joinedDate,
                     @Nullable String userId,
                     @NonNull SimpleStyleCodec.SegmentedLines bioSeg) {
            this(pseuds, joinedDate, userId, bioSeg.lines, bioSeg.separators);
        }

        private Data(@Nullable String pseuds,
                     @Nullable String joinedDate,
                     @Nullable String userId,
                     @Nullable List<String> bioLines,
                     @Nullable List<String> bioSeparators) {
            this.pseuds = pseuds != null ? pseuds.trim() : "";
            this.joinedDate = joinedDate != null ? joinedDate.trim() : "";
            this.userId = userId != null ? userId.trim() : "";
            if (bioLines != null) this.bioLines.addAll(bioLines);
            if (bioSeparators != null) this.bioSeparators.addAll(bioSeparators);
        }

        public static boolean hasValidTranslations(@Nullable List<String> lines) {
            if (lines == null || lines.isEmpty()) return false;
            for (String line : lines) {
                if (line != null && !line.trim().isEmpty() && !Translatable.SKIPPED.contentEquals(line)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isResolved(@Nullable String val) {
            return val != null && (!val.trim().isEmpty() || Translatable.SKIPPED.contentEquals(val));
        }

        @NonNull
        public String getPseuds() {
            return pseuds;
        }

        @NonNull
        public String getJoinedDate() {
            return joinedDate;
        }

        @NonNull
        public String getUserId() {
            return userId;
        }

        @NonNull
        public List<String> getBioLines() {
            return Collections.unmodifiableList(bioLines);
        }

        @NonNull
        public SimpleStyleCodec.SegmentedLines getBioSegments() {
            return new SimpleStyleCodec.SegmentedLines(bioLines, bioSeparators);
        }

        @Nullable
        public String getBio() {
            if (bioLines.isEmpty()) return null;
            if (hasValidTranslations(bioLines)) {
                return SimpleStyleCodec.joinLinesWithSeparators(bioLines, bioSeparators);
            }
            for (String line : bioLines) {
                if (line == null || !Translatable.SKIPPED.contentEquals(line)) return null;
            }
            return Translatable.SKIPPED;
        }

        @NonNull
        public Ao3AuthorProfile.Data createTranslationSkeleton() {
            SettingManager sm = AppServices.getSettingManager();
            Ao3CardRenderConfig config = (sm != null) ? Ao3CardRenderConfig.get(sm) : null;
            boolean bioEnabled = config == null || config.seriesDescTranslationEnabled;
            List<String> skelBio = new ArrayList<>(bioLines.size());
            for (String line : bioLines) {
                skelBio.add((!bioEnabled || SimpleStyleCodec.isVisiblyBlank(line)) ? Translatable.SKIPPED : null);
            }
            return new Ao3AuthorProfile.Data(pseuds, joinedDate, userId, skelBio, bioSeparators);
        }

        public void merge(@NonNull Ao3AuthorProfile.Data other) {
            int count = Math.min(bioLines.size(), other.bioLines.size());
            for (int i = 0; i < count; i++) {
                String v = other.bioLines.get(i);
                if (v != null) bioLines.set(i, v);
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other, null);
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other, @Nullable Language targetLang) {
            Ao3AuthorProfile.Data otherData = (other instanceof Ao3AuthorProfile.Data) ? (Ao3AuthorProfile.Data) other : null;
            SettingManager sm = AppServices.getSettingManager();
            Ao3CardRenderConfig config = (sm != null) ? Ao3CardRenderConfig.get(sm) : null;
            boolean bioEnabled = config == null || config.seriesDescTranslationEnabled;
            int retainedMask = (config != null) ? config.seriesDescRetainedMask : SimpleStyleCodec.resolveSeriesDescRetainedMask(null);

            List<String> out = new ArrayList<>(bioLines.size());
            for (int i = 0; i < bioLines.size(); i++) {
                String line = bioLines.get(i);
                if (!bioEnabled || SimpleStyleCodec.isVisiblyBlank(line)) {
                    out.add(null);
                } else if (otherData != null && i < otherData.bioLines.size() && isResolved(otherData.bioLines.get(i))) {
                    out.add(null);
                } else {
                    out.add(SimpleStyleCodec.filterAllowedStyles(line, retainedMask));
                }
            }
            return out;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            for (int i = 0; i < results.size(); i++) {
                String res = results.get(i);
                if (res != null) {
                    applyTranslation(i, res);
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex >= 0 && globalIndex < bioLines.size()) {
                bioLines.set(globalIndex, text);
            }
        }

        @Override
        public boolean isFullyTranslated() {
            for (String line : bioLines) {
                if (!isResolved(line)) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            return !hasValidTranslations(bioLines);
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return isEmpty();
        }
    }
}
