package io.github.lecret4.zreader.reader.ao3.node;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;

/**
 * AO3 作品节点抽象基类 (Ao3Node)
 * 规范节点类型、章节索引、章节内节点索引与字符偏移范围。
 * 遵循自渲染组件规范：各个 Node 子类负责自包含定义其 ViewHolder 与视图绘制逻辑。
 * 持有对称的 originalData 与 translationData，利用返回值协变支持子类强类型操作。
 * 实现 TranslatableUnit 统一接入调度编排体系。
 */
public abstract class Ao3Node implements TranslatableUnit {

    private final Ao3NodeType nodeType;
    private final long startOffset;
    private final long endOffset;
    private final int chapterIndex;
    private final int nodeIndex;
    private String workId = "";

    private TranslationStatus translationStatus = TranslationStatus.IDLE;
    private String errorInfo = null;

    /**
     * 判定本节点是否仅通过“静态词典与固定术语本地快速映射”获取译文（无需远端网络/AI翻译服务）
     * 默认返回 false。
     * 若返回 true，则本节点绝不进入 TRANSLATING 状态，仅有 原文/译文 两种形态。
     */
    public boolean isFastStaticMappingOnly() {
        return false;
    }

    public Ao3Node(Ao3NodeType nodeType, long startOffset, long endOffset, int chapterIndex, int nodeIndex) {
        this.nodeType = nodeType;
        this.startOffset = startOffset;
        this.endOffset = endOffset;
        this.chapterIndex = chapterIndex;
        this.nodeIndex = nodeIndex;
    }

    public Ao3NodeType getNodeType() {
        return nodeType;
    }

    public long getStartOffset() {
        return startOffset;
    }

    public long getEndOffset() {
        return endOffset;
    }

    public int getChapterIndex() {
        return chapterIndex;
    }

    public int getNodeIndex() {
        return nodeIndex;
    }

    public boolean isBodyNode() {
        return nodeType == Ao3NodeType.PARAGRAPH;
    }

    @NonNull
    @Override
    public String getUnitId() {
        return "node:" + nodeType.name() + ":" + chapterIndex + ":" + nodeIndex;
    }

    @NonNull
    @Override
    public String getWorkId() {
        return workId != null ? workId : "";
    }

    public void setWorkId(@Nullable String workId) {
        this.workId = workId != null ? workId : "";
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

    public boolean isTranslated() {
        return translationStatus == TranslationStatus.TRANSLATED;
    }

    public boolean isTranslating() {
        return translationStatus == TranslationStatus.TRANSLATING;
    }

    public boolean isError() {
        return translationStatus == TranslationStatus.ERROR;
    }

    /**
     * 判断节点当前是否持有已完成译文、部分译文或正在进行翻译（用于术语变更时筛选需扫描的候选节点）。
     */
    public boolean hasActiveOrCompletedTranslation() {
        if (translationStatus == TranslationStatus.TRANSLATED || translationStatus == TranslationStatus.TRANSLATING) {
            return true;
        }
        Ao3Node.Data trans = getTranslationData();
        return trans != null && !trans.isPayloadEmpty();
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

    protected final java.util.Set<String> showingOriginalParts = new java.util.HashSet<>();

    public java.util.Set<String> getShowingOriginalParts() {
        return java.util.Collections.unmodifiableSet(showingOriginalParts);
    }

    public boolean hasShowingOriginalParts() {
        return !showingOriginalParts.isEmpty();
    }

    public void setShowingOriginalPart(@NonNull String partId, boolean showingOriginal) {
        if (showingOriginal) {
            showingOriginalParts.add(partId);
        } else {
            showingOriginalParts.remove(partId);
        }
    }

    public boolean isShowingOriginalPart(@NonNull String partId) {
        return showingOriginalParts.contains(partId);
    }

    public void resetShowingOriginal() {
        showingOriginalParts.clear();
    }

    @Override
    public void clearTranslation() {
        TranslatableUnit.super.clearTranslation();
        resetShowingOriginal();
    }

    @Nullable
    public String getLanguage() {
        Ao3Node.Data orig = getOriginalData();
        return orig != null ? orig.getLanguage() : null;
    }

    /**
     * 获取不可变的原文数据模型
     */
    @NonNull
    @Override
    public abstract Ao3Node.Data getOriginalData();

    /**
     * 获取译文数据模型（渐进填充）
     */
    @Nullable
    @Override
    public abstract Ao3Node.Data getTranslationData();

    /**
     * 设置/更新译文数据模型
     */
    @Override
    public abstract void setTranslationData(@Nullable Translatable data);

    @NonNull
    @Override
    public Translatable createTranslationSkeleton(@NonNull String targetLanguage) {
        Ao3Node.Data orig = getOriginalData();
        return orig.createTranslationSkeleton(targetLanguage);
    }

    /**
     * 获取该节点在设置项中的开关 Key（如 "title", "summary", "author_notes", "chapter_name", "body"）
     */
    @Nullable
    public String getSettingPartKey() {
        return null;
    }

    /**
     * 获取待翻译文本内容
     */
    @NonNull
    public String getSourceTextForTranslation() {
        CharSequence cs = getText();
        return cs != null ? cs.toString().trim() : "";
    }

    /**
     * 判定当前设置下是否启用了本节点的翻译
     */
    @Override
    public boolean isTranslationEnabled(@Nullable SettingManager settings, @Nullable SettingContext settingCtx) {
        String key = getSettingPartKey();
        if (key == null) return false;
        return TranslationUtils.isPartEnabled(settings, settingCtx, key);
    }

    /**
     * 获取节点纯文本展示内容
     */
    public abstract CharSequence getText();

    /**
     * 节点自绘制其对应的 ViewHolder 视图与样式表现
     */
    public void onBindViewHolder(Ao3ViewHolder holder, SettingManager settings, @Nullable SettingContext settingCtx) {
        onBindViewHolder(holder, settings, settingCtx, null, false, true);
    }

    public void onBindViewHolder(Ao3ViewHolder holder, SettingManager settings, @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode) {
        onBindViewHolder(holder, settings, settingCtx, listener, hasNextBodyNode, true);
    }

    public void onBindViewHolder(Ao3ViewHolder holder, SettingManager settings, @Nullable SettingContext settingCtx,
                                 PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
    }

    @Override
    public String toString() {
        return "Ao3Node{" +
                "type=" + nodeType +
                ", ch=" + chapterIndex +
                ", nodeIdx=" + nodeIndex +
                ", isBody=" + isBodyNode() +
                ", [" + startOffset + "~" + endOffset + "]" +
                '}';
    }

    // =========================================================================
    // Ao3Node.Data 虚拟基类
    // =========================================================================
    public abstract static class Data implements Translatable {

        /**
         * 无价值/跳过标记。与 null（待翻译）区分，视图遇到此标记时直接展示原文且不转圈。
         */
        public static final String SKIPPED = Translatable.SKIPPED;

        public static boolean isResolved(@Nullable CharSequence text) {
            return text != null && (SKIPPED.contentEquals(text) || text.toString().trim().length() > 0);
        }

        public static boolean isSkipped(@Nullable CharSequence text) {
            return text != null && SKIPPED.contentEquals(text);
        }

        public static boolean hasValidTranslation(@Nullable CharSequence text) {
            return text != null && !SKIPPED.contentEquals(text) && text.toString().trim().length() > 0;
        }

        @NonNull
        protected String language;

        public Data(@NonNull String language) {
            this.language = language;
        }

        @NonNull
        public String getLanguage() {
            return language;
        }

        @Nullable
        public List<String> extractTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other);
        }

        @Nullable
        public List<String> extractTexts(@Nullable Translatable other,
                                         @Nullable Language targetLang,
                                         @Nullable SettingContext settingCtx) {
            return getTranslatableTexts(other, targetLang, settingCtx);
        }

        public boolean isFixedInfoFullyTranslated() {
            return isFixedInfoTranslated();
        }

        public boolean isEmptyExceptFixedInfo() {
            return isPayloadEmpty();
        }

        /**
         * 生成目标语言的翻译骨架对象：
         * 自行调用静态词典完成固定信息部分（第 3 部分）翻译，语言设为 targetLanguage，动态负载全置为 null。
         */
        @NonNull
        public abstract Ao3Node.Data createTranslationSkeleton(@NonNull String targetLanguage);

        /**
         * 吸收合并另一个相同类型的 Data 对象（用 other 的非 null 字段覆盖自身）。
         */
        public abstract void merge(@NonNull Ao3Node.Data other);
    }
}
