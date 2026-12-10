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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AO3 作者单页元数据实体 (Ao3AuthorDetails)
 * 来自作者 Works / Series 页面的单次请求响应，包含展示名、作品/系列/书签计数及 Fandoms 列表。
 * 实现 {@link TranslatableUnit} 接口，Fandoms 槽位标记为跨作品共享（与作品卡片 PART_FANDOM 复用全局缓存与设置）。
 */
public class Ao3AuthorDetails implements Serializable, TranslatableUnit {

    private transient TranslationStatus translationStatus = TranslationStatus.IDLE;
    private transient String errorInfo = null;
    private transient Ao3AuthorDetails.Data translationData = null;

    private final Ao3AuthorDetails.Data originalData;
    private final List<Ao3AuthorFandom> fandoms;

    public Ao3AuthorDetails(@NonNull String authorKey,
                            @NonNull String displayName,
                            int worksCount,
                            int seriesCount,
                            int bookmarksCount,
                            @Nullable List<Ao3AuthorFandom> fandoms) {
        List<Ao3AuthorFandom> safeFandoms = (fandoms == null || fandoms.isEmpty())
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(fandoms));
        this.fandoms = safeFandoms;
        List<String> fandomNames = new ArrayList<>(safeFandoms.size());
        for (Ao3AuthorFandom f : safeFandoms) {
            fandomNames.add(f != null ? f.getName() : "");
        }
        this.originalData = new Ao3AuthorDetails.Data(
                authorKey, displayName, worksCount, seriesCount, bookmarksCount, fandomNames
        );
    }

    @NonNull
    public String getAuthorKey() {
        return originalData.getAuthorKey();
    }

    @NonNull
    public String getDisplayName() {
        return originalData.getDisplayName();
    }

    public int getWorksCount() {
        return originalData.getWorksCount();
    }

    public int getSeriesCount() {
        return originalData.getSeriesCount();
    }

    public int getBookmarksCount() {
        return originalData.getBookmarksCount();
    }

    @NonNull
    public List<Ao3AuthorFandom> getFandoms() {
        return fandoms;
    }

    @NonNull
    @Override
    public String getUnitId() {
        return "author:" + originalData.getAuthorKey();
    }

    @NonNull
    @Override
    public String getWorkId() {
        return "author_" + originalData.getAuthorKey();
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
    public Ao3AuthorDetails.Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Ao3AuthorDetails.Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Ao3AuthorDetails.Data) {
            this.translationData = (Ao3AuthorDetails.Data) data;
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
        if (settings == null) return false;
        return Ao3CardRenderConfig.get(settings).fandomTranslationEnabled;
    }

    @Override
    public boolean hasCrossWorkSlots() {
        return true;
    }

    @Override
    public boolean isCrossWorkSlot(int slotIndex) {
        return true;
    }

    public static final class Data implements Translatable, Serializable {
        private final String authorKey;
        private final String displayName;
        private final int worksCount;
        private final int seriesCount;
        private final int bookmarksCount;
        private final List<String> fandomNames;

        public Data(@NonNull String authorKey,
                    @NonNull String displayName,
                    int worksCount,
                    int seriesCount,
                    int bookmarksCount,
                    @Nullable List<String> fandomNames) {
            this.authorKey = authorKey.trim();
            this.displayName = displayName.trim();
            this.worksCount = Math.max(0, worksCount);
            this.seriesCount = Math.max(0, seriesCount);
            this.bookmarksCount = Math.max(0, bookmarksCount);
            this.fandomNames = fandomNames != null ? new ArrayList<>(fandomNames) : new ArrayList<>();
        }

        public static boolean hasValidTranslation(@Nullable String text) {
            return text != null && !text.trim().isEmpty() && !Translatable.SKIPPED.contentEquals(text);
        }

        private static boolean isResolved(@Nullable String val) {
            return val != null && (!val.trim().isEmpty() || Translatable.SKIPPED.contentEquals(val));
        }

        @NonNull
        public String getAuthorKey() {
            return authorKey;
        }

        @NonNull
        public String getDisplayName() {
            return displayName;
        }

        public int getWorksCount() {
            return worksCount;
        }

        public int getSeriesCount() {
            return seriesCount;
        }

        public int getBookmarksCount() {
            return bookmarksCount;
        }

        @NonNull
        public List<String> getFandomNames() {
            return Collections.unmodifiableList(fandomNames);
        }

        @NonNull
        public Ao3AuthorDetails.Data createTranslationSkeleton() {
            List<String> skel = new ArrayList<>(fandomNames.size());
            for (String f : fandomNames) {
                skel.add((f == null || f.trim().isEmpty()) ? Translatable.SKIPPED : null);
            }
            return new Ao3AuthorDetails.Data(authorKey, displayName, worksCount, seriesCount, bookmarksCount, skel);
        }

        public void merge(@NonNull Ao3AuthorDetails.Data other) {
            int count = Math.min(fandomNames.size(), other.fandomNames.size());
            for (int i = 0; i < count; i++) {
                String v = other.fandomNames.get(i);
                if (v != null) fandomNames.set(i, v);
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
            Ao3AuthorDetails.Data otherData = (other instanceof Ao3AuthorDetails.Data) ? (Ao3AuthorDetails.Data) other : null;
            SettingManager sm = AppServices.getSettingManager();
            boolean fandomEnabled = sm == null || Ao3CardRenderConfig.get(sm).fandomTranslationEnabled;

            List<String> list = new ArrayList<>(fandomNames.size());
            for (int i = 0; i < fandomNames.size(); i++) {
                String name = fandomNames.get(i);
                if (!fandomEnabled || name == null || name.trim().isEmpty()) {
                    list.add(null);
                } else if (otherData != null && i < otherData.fandomNames.size() && isResolved(otherData.fandomNames.get(i))) {
                    list.add(null);
                } else {
                    list.add(name);
                }
            }
            return list;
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
            if (globalIndex >= 0 && globalIndex < fandomNames.size()) {
                fandomNames.set(globalIndex, text);
            }
        }

        @Override
        public boolean isFullyTranslated() {
            for (String f : fandomNames) {
                if (!isResolved(f)) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (String f : fandomNames) {
                if (hasValidTranslation(f)) return false;
            }
            return true;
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
