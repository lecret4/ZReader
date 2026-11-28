package io.github.lecret4.zreader.ao3.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单条 AO3 评论独立翻译调度单元 (Ao3CommentUnit)
 * 实现 TranslatableUnit 契约，支持视口调度、多段落槽位映射与仅译文点击切原文。
 */
public class Ao3CommentUnit implements TranslatableUnit, Serializable {

    private final Ao3Comment comment;
    private final String workId;
    private final int depth;
    private final String parentAuthor;
    private final boolean isWorkAuthorReply;
    private final boolean[] ancestorGuideLines;
    private final int flatIndex;

    @NonNull
    private final CommentData originalData;
    @Nullable
    private CommentData translationData;

    @NonNull
    private TranslationStatus translationStatus = TranslationStatus.IDLE;
    @Nullable
    private String errorInfo;
    private boolean showingOriginal = false;

    public Ao3CommentUnit(
            @NonNull Ao3Comment comment,
            @NonNull String workId,
            int depth,
            @Nullable String parentAuthor,
            boolean isWorkAuthorReply,
            @Nullable boolean[] ancestorGuideLines,
            int flatIndex
    ) {
        this.comment = comment;
        this.workId = workId != null ? workId : "";
        this.depth = depth;
        this.parentAuthor = parentAuthor;
        this.isWorkAuthorReply = isWorkAuthorReply;
        this.ancestorGuideLines = (ancestorGuideLines != null) ? ancestorGuideLines.clone() : new boolean[0];
        this.flatIndex = flatIndex;

        List<String> paragraphs = Ao3ChapterFeedbackNode.extractCommentParagraphStrings(comment);
        this.originalData = new CommentData(Language.AUTO.getCode(), paragraphs);
    }

    @NonNull
    public Ao3Comment getComment() {
        return comment;
    }

    public int getDepth() {
        return depth;
    }

    @Nullable
    public String getParentAuthor() {
        return parentAuthor;
    }

    public boolean isWorkAuthorReply() {
        return isWorkAuthorReply;
    }

    @NonNull
    public boolean[] getAncestorGuideLines() {
        return ancestorGuideLines;
    }

    public int getFlatIndex() {
        return flatIndex;
    }

    public boolean isShowingOriginal() {
        return showingOriginal;
    }

    public void setShowingOriginal(boolean showingOriginal) {
        this.showingOriginal = showingOriginal;
    }

    public void toggleShowingOriginal() {
        this.showingOriginal = !this.showingOriginal;
    }

    // =========================================================================
    // TranslatableUnit 契约实现
    // =========================================================================

    @NonNull
    @Override
    public String getUnitId() {
        String cid = comment.getCommentId();
        return "ao3_comment_" + ((cid != null && !cid.isEmpty()) ? cid : ("idx_" + flatIndex));
    }

    @NonNull
    @Override
    public String getWorkId() {
        return workId;
    }

    @NonNull
    @Override
    public TranslationStatus getTranslationStatus() {
        return translationStatus;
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
        if (errorInfo != null && !errorInfo.trim().isEmpty()) {
            this.translationStatus = TranslationStatus.ERROR;
        }
    }

    @NonNull
    @Override
    public CommentData getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public CommentData getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof CommentData) {
            this.translationData = (CommentData) data;
        }
    }

    @Override
    public void clearTranslation() {
        TranslatableUnit.super.clearTranslation();
        setShowingOriginal(false);
    }

    @NonNull
    @Override
    public Translatable createTranslationSkeleton(@NonNull String targetLanguage) {
        List<String> nullSlots = new ArrayList<>(Collections.nCopies(originalData.paragraphs.size(), null));
        return new CommentData(targetLanguage, nullSlots);
    }

    @Override
    public boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx) {
        return TranslationUtils.isPartEnabled(settings, settingCtx, "comments");
    }

    @Nullable
    public String getSettingPartKey() {
        return "comments";
    }

    // =========================================================================
    // CommentData 契约实现
    // =========================================================================

    public static class CommentData implements Translatable, Serializable {
        @NonNull
        public final String language;
        @NonNull
        public final List<String> paragraphs;

        public CommentData(@NonNull String language, @NonNull List<String> paragraphs) {
            this.language = language;
            this.paragraphs = new ArrayList<>(paragraphs);
        }

        @NonNull
        public List<String> getParagraphs() {
            return Collections.unmodifiableList(paragraphs);
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other, null, SettingContext.global());
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other,
                                                 @Nullable Language targetLang,
                                                 @Nullable SettingContext settingCtx) {
            int allowedMask = SimpleStyleCodec.resolveReaderRetainedMask(
                    AppServices.getSettingManager(), settingCtx);
            List<String> out = new ArrayList<>(paragraphs.size());
            CommentData o = (other instanceof CommentData) ? (CommentData) other : null;
            for (int i = 0; i < paragraphs.size(); i++) {
                String orig = paragraphs.get(i);
                if (SimpleStyleCodec.isVisiblyBlank(orig)) {
                    out.add(null);
                    continue;
                }
                if (o != null && i < o.paragraphs.size() && o.paragraphs.get(i) != null) {
                    out.add(null);
                } else {
                    String filtered = SimpleStyleCodec.filterAllowedStyles(orig, allowedMask);
                    out.add(SimpleStyleCodec.isVisiblyBlank(filtered) ? null : filtered);
                }
            }
            return out;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            for (int i = 0; i < Math.min(paragraphs.size(), results.size()); i++) {
                String res = results.get(i);
                if (res != null) {
                    paragraphs.set(i, res);
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex >= 0 && globalIndex < paragraphs.size() && text != null) {
                paragraphs.set(globalIndex, text);
            }
        }

        @Override
        public boolean isFullyTranslated() {
            if (paragraphs.isEmpty()) return true;
            for (String p : paragraphs) {
                if (p == null) return false;
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (String p : paragraphs) {
                if (p != null) return false;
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
