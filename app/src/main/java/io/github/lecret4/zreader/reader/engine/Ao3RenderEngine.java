package io.github.lecret4.zreader.reader.engine;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3DataManager;
import io.github.lecret4.zreader.ao3.data.Ao3LaterKudosManager;
import io.github.lecret4.zreader.ao3.data.Ao3WorkKudosManager;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterHeaderNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3DividerNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NodeType;
import io.github.lecret4.zreader.reader.ao3.node.Ao3OriginNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3QuoteViewHolder;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TagsNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TitleBylineNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ViewHolder;
import io.github.lecret4.zreader.reader.ao3.ui.Ao3CommentGuideActivity;
import io.github.lecret4.zreader.reader.ao3.ui.Ao3CommentUrlHelper;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.coordinator.BatchUpdateBuffer;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AO3 作品专属渲染引擎 (Ao3RenderEngine)
 * 继承自纯文本渲染引擎 (PlainTextRenderEngine)。
 * 从 Ao3WorkModel 中按需获取 Ao3Node 进行结构化排版展示。
 * 遵循自渲染组件规范：根据各 Node 语义类型分发视图与渲染持有者，由各个 Node 子类负责自身的绘制表现。
 */
public class Ao3RenderEngine extends PlainTextRenderEngine implements Ao3ChapterFeedbackNode.FeedbackHost, Ao3AfterwordNode.AfterwordHost {

    public interface OnAfterwordUpdateListener {
        void onRequestCheckWorkUpdate(@NonNull Ao3WorkModel workModel, @NonNull Ao3AfterwordNode afterwordNode);
    }

    public interface OnExternalMutationListener {
        void onNodeChanged(@NonNull Ao3Node node, int position);
        void onDataSetChanged();
    }

    private final Ao3WorkModel ao3WorkModel;
    private int loadedStartChapter = 0;
    private int loadedEndChapter = 0;
    private final List<Ao3Node> displayNodes = new ArrayList<>();
    private RecyclerView attachedRecyclerView;
    @Nullable
    private View externalHostView;
    @Nullable
    private OnExternalMutationListener externalMutationListener;

    @Nullable
    private String resolvedAo3WorkId;
    @Nullable
    private OnAfterwordUpdateListener afterwordUpdateListener;

    private final BatchUpdateBuffer.OnBatchDeliveredListener translationBatchListener;
    private final Ao3WorkKudosManager.OnKudosStateChangedListener kudosStateListener;

    private void handleMetadataUpdated(String workId) {
        if (ao3WorkModel != null && workId.equals(ao3WorkModel.getWorkId())) {
            applyCachedTranslations(displayNodes);
            safeNotifyDataSetChanged();
        }
    }

    public Ao3RenderEngine(Ao3WorkModel ao3WorkModel, OnChapterActionListener actionListener, SettingManager settingsManager, @Nullable SettingContext settingCtx, @Nullable TranslationCoordinator coordinator) {
        super(ao3WorkModel != null ? ao3WorkModel.getDocument() : null, Collections.emptyList(), actionListener, settingsManager, settingCtx);
        this.ao3WorkModel = ao3WorkModel;
        this.translationCoordinator = coordinator;
        this.translationBatchListener = batch -> {
            if (ao3WorkModel == null || batch == null || batch.isEmpty()) return;
            String workId = ao3WorkModel.getWorkId();
            for (BatchUpdateBuffer.DeliveredItem item : batch) {
                if (item.getType() == BatchUpdateBuffer.DeliveredItem.PartType.NODE && item.getNode() != null) {
                    notifyNodeChanged(item.getNode());
                } else if (item.getType() == BatchUpdateBuffer.DeliveredItem.PartType.WORK_ITEM
                        && workId != null && workId.equals(item.getWorkId())) {
                    safeNotifyDataSetChanged();
                }
            }
        };
        BatchUpdateBuffer buffer = (this.translationCoordinator != null) ? this.translationCoordinator.getBatchBuffer() : TranslationCoordinator.getInstance().getBatchBuffer();
        buffer.addListener(translationBatchListener);
        this.kudosStateListener = (workId, isLoading, isKudoed) -> {
            String effectiveId = getEffectiveAo3WorkId();
            if (effectiveId != null && effectiveId.equals(workId)) {
                Runnable task = this::notifyAllFeedbackNodesChanged;
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    task.run();
                } else if (attachedRecyclerView != null) {
                    attachedRecyclerView.post(task);
                } else if (externalHostView != null) {
                    externalHostView.post(task);
                }
            }
        };
        if (this.ao3WorkModel != null) {
            initDisplay(0);
        }
    }

    public void attachExternalHost(@NonNull View hostView, @Nullable OnExternalMutationListener mutationListener) {
        if (this.externalHostView != null && this.externalHostView != hostView) {
            Ao3WorkKudosManager.getInstance(this.externalHostView.getContext()).removeListener(kudosStateListener);
        }
        this.externalHostView = hostView;
        this.externalMutationListener = mutationListener;
        Ao3WorkKudosManager.getInstance(hostView.getContext()).addListener(kudosStateListener);
    }

    public void detachExternalHost() {
        if (this.externalHostView != null) {
            Ao3WorkKudosManager.getInstance(this.externalHostView.getContext()).removeListener(kudosStateListener);
            this.externalHostView = null;
        }
        this.externalMutationListener = null;
        BatchUpdateBuffer buffer = (this.translationCoordinator != null)
                ? this.translationCoordinator.getBatchBuffer()
                : TranslationCoordinator.getInstance().getBatchBuffer();
        buffer.removeListener(translationBatchListener);
    }

    @Nullable
    private Context resolveHostContext() {
        if (attachedRecyclerView != null) return attachedRecyclerView.getContext();
        if (externalHostView != null) return externalHostView.getContext();
        return null;
    }

    public void setOnAfterwordUpdateListener(@Nullable OnAfterwordUpdateListener listener) {
        this.afterwordUpdateListener = listener;
    }

    public void setAo3WorkId(@Nullable String ao3WorkId) {
        this.resolvedAo3WorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
        if (this.ao3WorkModel != null) {
            this.ao3WorkModel.setResolvedAo3WorkId(this.resolvedAo3WorkId);
        }
        notifyAllFeedbackNodesChanged();
    }

    @Nullable
    private String getEffectiveAo3WorkId() {
        if (ao3WorkModel != null) {
            String modelId = ao3WorkModel.getAo3WorkId();
            if (modelId != null && !modelId.isEmpty()) {
                return modelId;
            }
        }
        return resolvedAo3WorkId;
    }

    private void notifyAllFeedbackNodesChanged() {
        String effectiveId = getEffectiveAo3WorkId();
        for (int i = 0; i < displayNodes.size(); i++) {
            Ao3Node n = displayNodes.get(i);
            if (n instanceof Ao3ChapterFeedbackNode) {
                ((Ao3ChapterFeedbackNode) n).setAo3WorkId(effectiveId);
                safeNotifyItemChanged(i);
            } else if (n instanceof Ao3AfterwordNode) {
                ((Ao3AfterwordNode) n).setAo3WorkId(effectiveId);
                safeNotifyItemChanged(i);
            }
        }
    }

    @Override
    public void setBlocks(List<io.github.lecret4.zreader.reader.data.ReaderBlock> newBlocks) {
        // AO3作品使用 displayNodes 自渲染节点流，不使用 ReaderBlock，忽略块重排以防位置错乱
    }

    public Ao3WorkModel getAo3WorkModel() {
        return ao3WorkModel;
    }

    public int getLoadedStartChapter() {
        return loadedStartChapter;
    }

    public int getLoadedEndChapter() {
        return loadedEndChapter;
    }

    /**
     * 首屏加载与充填：
     * 定位目标章节并检查屏幕内容充填度，必要时同时加载前/后章。
     */
    public synchronized void initDisplay(long initialCharOffset) {
        if (ao3WorkModel == null || ao3WorkModel.getChapterCount() == 0) {
            displayNodes.clear();
            notifyDataSetChanged();
            return;
        }

        if (ao3WorkModel.getWorkId() != null) {
            TranslationRepository cs = AppServices.getTranslationRepository();
            if (cs != null) {
                String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(settingsManager, settingCtx);
                cs.preloadMetadataSync(Collections.singletonList(ao3WorkModel.getWorkId()), targetLang);
            }
        }

        int targetChapter = ao3WorkModel.findChapterIndex(initialCharOffset);
        loadedStartChapter = targetChapter;
        loadedEndChapter = targetChapter;

        // 若接近章首，预先载入前一章
        Ao3WorkModel.ChapterInfo curInfo = ao3WorkModel.getChapterInfo(targetChapter);
        if (targetChapter > 0 && curInfo != null && (initialCharOffset - curInfo.startOffset < 500)) {
            loadedStartChapter = targetChapter - 1;
        }

        rebuildDisplayNodes();

        // 充填检查：若字数过少（不足以填满屏幕），继续向后加载章节
        int totalChars = computeTotalLoadedChars();
        while (totalChars < 1500 && loadedEndChapter + 1 < ao3WorkModel.getChapterCount()) {
            loadedEndChapter++;
            rebuildDisplayNodes();
            totalChars = computeTotalLoadedChars();
        }

        notifyDataSetChanged();
    }

    private int computeTotalLoadedChars() {
        int count = 0;
        for (Ao3Node node : displayNodes) {
            if (node.getText() != null) {
                count += node.getText().length();
            }
        }
        return count;
    }

    private void registerChapterParagraphNodes(int chapterIndex, List<Ao3Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return;
        List<Ao3ParagraphNode> pNodes = new ArrayList<>();
        for (Ao3Node n : nodes) {
            if (n instanceof Ao3ParagraphNode) {
                pNodes.add((Ao3ParagraphNode) n);
            }
        }
        TranslationCoordinator tc = getTranslationCoordinator();
        if (tc != null && !pNodes.isEmpty()) {
            tc.registerChapterParagraphs(chapterIndex, pNodes);
        }
    }

    private void bindFeedbackHosts(@Nullable List<Ao3Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return;
        String effectiveId = getEffectiveAo3WorkId();
        for (Ao3Node node : nodes) {
            if (node instanceof Ao3ChapterFeedbackNode) {
                Ao3ChapterFeedbackNode fbNode = (Ao3ChapterFeedbackNode) node;
                fbNode.setFeedbackHost(this);
                if (effectiveId != null) {
                    fbNode.setAo3WorkId(effectiveId);
                }
            } else if (node instanceof Ao3AfterwordNode) {
                Ao3AfterwordNode afNode = (Ao3AfterwordNode) node;
                afNode.setAfterwordHost(this);
                if (effectiveId != null) {
                    afNode.setAo3WorkId(effectiveId);
                }
            }
        }
    }

    private void rebuildDisplayNodes() {
        displayNodes.clear();
        for (int ch = loadedStartChapter; ch <= loadedEndChapter; ch++) {
            List<Ao3Node> nodes = ao3WorkModel.getChapterNodes(ch);
            if (nodes != null) {
                bindFeedbackHosts(nodes);
                registerChapterParagraphNodes(ch, nodes);
                displayNodes.addAll(nodes);
            }
        }
        applyCachedTranslations(displayNodes);
    }

    /**
     * 滑动时检测前后邻近章节并按需预加载
     */
    public synchronized void checkPreload(int firstVisiblePos, int lastVisiblePos) {
        if (ao3WorkModel == null) return;

        // 1. 接近顶部：预加载前一章
        if (firstVisiblePos >= 0 && firstVisiblePos < 4 && loadedStartChapter > 0) {
            prependPrevChapterNodes();
        }

        // 2. 接近底部：预加载后一章
        if (lastVisiblePos >= 0 && (displayNodes.size() - lastVisiblePos < 5) && loadedEndChapter < ao3WorkModel.getChapterCount() - 1) {
            appendNextChapterNodes();
        }
    }

    @NonNull
    public synchronized List<Ao3Node> prependPrevChapterNodes() {
        if (ao3WorkModel == null || loadedStartChapter <= 0) {
            return Collections.emptyList();
        }
        int prevChapter = loadedStartChapter - 1;
        List<Ao3Node> prevNodes = ao3WorkModel.getChapterNodes(prevChapter);
        if (prevNodes == null || prevNodes.isEmpty()) {
            return Collections.emptyList();
        }
        bindFeedbackHosts(prevNodes);
        registerChapterParagraphNodes(prevChapter, prevNodes);
        applyCachedTranslations(prevNodes);
        displayNodes.addAll(0, prevNodes);
        loadedStartChapter = prevChapter;
        if (attachedRecyclerView != null) {
            notifyItemRangeInserted(0, prevNodes.size());
        }
        return new ArrayList<>(prevNodes);
    }

    @NonNull
    public synchronized List<Ao3Node> appendNextChapterNodes() {
        if (ao3WorkModel == null || loadedEndChapter >= ao3WorkModel.getChapterCount() - 1) {
            return Collections.emptyList();
        }
        int nextChapter = loadedEndChapter + 1;
        List<Ao3Node> nextNodes = ao3WorkModel.getChapterNodes(nextChapter);
        if (nextNodes == null || nextNodes.isEmpty()) {
            return Collections.emptyList();
        }
        bindFeedbackHosts(nextNodes);
        registerChapterParagraphNodes(nextChapter, nextNodes);
        applyCachedTranslations(nextNodes);
        int startPos = displayNodes.size();
        displayNodes.addAll(nextNodes);
        loadedEndChapter = nextChapter;
        if (attachedRecyclerView != null) {
            notifyItemRangeInserted(startPos, nextNodes.size());
        }
        return new ArrayList<>(nextNodes);
    }

    public int findPositionByOffset(long charOffset) {
        if (displayNodes.isEmpty()) return 0;
        for (int i = displayNodes.size() - 1; i >= 0; i--) {
            if (charOffset >= displayNodes.get(i).getStartOffset()) {
                return i;
            }
        }
        return 0;
    }

    public synchronized void initDisplayByChapter(int targetChapter, int nodeIndex) {
        if (ao3WorkModel == null || ao3WorkModel.getChapterCount() == 0) {
            displayNodes.clear();
            notifyDataSetChanged();
            return;
        }

        if (ao3WorkModel.getWorkId() != null) {
            TranslationRepository cs = AppServices.getTranslationRepository();
            if (cs != null) {
                String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(settingsManager, settingCtx);
                cs.preloadMetadataSync(Collections.singletonList(ao3WorkModel.getWorkId()), targetLang);
            }
        }

        targetChapter = Math.max(0, Math.min(targetChapter, ao3WorkModel.getChapterCount() - 1));
        loadedStartChapter = targetChapter;
        loadedEndChapter = targetChapter;

        if (targetChapter > 0 && nodeIndex < 5) {
            loadedStartChapter = targetChapter - 1;
        }
        int targetChapterNodeCount = ao3WorkModel.getNodeCount(targetChapter);
        if (targetChapter + 1 < ao3WorkModel.getChapterCount()
                && targetChapterNodeCount > 0
                && nodeIndex >= Math.max(0, targetChapterNodeCount - 5)) {
            loadedEndChapter = targetChapter + 1;
        }

        rebuildDisplayNodes();

        int totalChars = computeTotalLoadedChars();
        while (totalChars < 1500 && loadedEndChapter + 1 < ao3WorkModel.getChapterCount()) {
            loadedEndChapter++;
            rebuildDisplayNodes();
            totalChars = computeTotalLoadedChars();
        }

        notifyDataSetChanged();
    }

    public int findNodePosition(int chapterIndex, int nodeIndex) {
        if (displayNodes.isEmpty()) return 0;
        for (int i = 0; i < displayNodes.size(); i++) {
            Ao3Node node = displayNodes.get(i);
            if (node.getChapterIndex() == chapterIndex && node.getNodeIndex() == nodeIndex) {
                return i;
            }
        }
        for (int i = 0; i < displayNodes.size(); i++) {
            Ao3Node node = displayNodes.get(i);
            if (node.getChapterIndex() == chapterIndex) {
                return i;
            }
        }
        return 0;
    }

    /**
     * 查找指定章节的“章节标题”节点在当前 displayNodes 中的位置。
     * 优先匹配指定章节的 CHAPTER_HEADER 节点；若无则回退至该章节首节点。
     */
    public int findChapterHeaderPosition(int chapterIndex) {
        if (displayNodes.isEmpty()) return 0;
        for (int i = 0; i < displayNodes.size(); i++) {
            Ao3Node node = displayNodes.get(i);
            if (node.getChapterIndex() == chapterIndex && node.getNodeType() == Ao3NodeType.CHAPTER_HEADER) {
                return i;
            }
        }
        for (int i = 0; i < displayNodes.size(); i++) {
            Ao3Node node = displayNodes.get(i);
            if (node.getChapterIndex() == chapterIndex) {
                return i;
            }
        }
        return 0;
    }

    public Ao3Node getNode(int position) {
        if (position >= 0 && position < displayNodes.size()) {
            return displayNodes.get(position);
        }
        return null;
    }

    public List<Ao3Node> getDisplayNodes() {
        return Collections.unmodifiableList(displayNodes);
    }

    @Override
    public long getOffsetForPosition(int position) {
        if (position >= 0 && position < displayNodes.size()) {
            return displayNodes.get(position).getStartOffset();
        }
        return 0;
    }

    @Override
    public long getEndOffsetForPosition(int position) {
        if (position >= 0 && position < displayNodes.size()) {
            return displayNodes.get(position).getEndOffset();
        }
        return 0;
    }

    @Override
    public int getItemCount() {
        return displayNodes.size();
    }

    @Override
    public int getItemViewType(int position) {
        if (position >= 0 && position < displayNodes.size()) {
            return displayNodes.get(position).getNodeType().ordinal();
        }
        return Ao3NodeType.PARAGRAPH.ordinal();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Ao3NodeType[] types = Ao3NodeType.values();
        Ao3NodeType type = (viewType >= 0 && viewType < types.length) ? types[viewType] : Ao3NodeType.PARAGRAPH;
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());

        switch (type) {
            case ORIGIN: {
                View v = inflater.inflate(R.layout.item_ao3_origin, parent, false);
                return new Ao3OriginNode.Ao3OriginViewHolder(v);
            }
            case TAGS: {
                View v = inflater.inflate(R.layout.item_ao3_tags, parent, false);
                return new Ao3TagsNode.Ao3TagsViewHolder(v);
            }
            case TITLE_BYLINE: {
                View v = inflater.inflate(R.layout.item_ao3_title_byline, parent, false);
                return new Ao3TitleBylineNode.Ao3TitleBylineViewHolder(v);
            }
            case SUMMARY:
            case PREFACE_NOTES:
            case CHAPTER_NOTES:
            case ENDNOTES: {
                View v = inflater.inflate(R.layout.item_ao3_quote, parent, false);
                return new Ao3QuoteViewHolder(v);
            }
            case CHAPTER_HEADER: {
                View v = inflater.inflate(R.layout.item_ao3_chapter_header, parent, false);
                return new Ao3ChapterHeaderNode.Ao3ChapterHeaderViewHolder(v);
            }
            case DIVIDER: {
                View v = inflater.inflate(R.layout.item_ao3_divider, parent, false);
                return new Ao3DividerNode.Ao3DividerViewHolder(v);
            }
            case AFTERWORD: {
                View v = inflater.inflate(R.layout.item_ao3_afterword, parent, false);
                return new Ao3AfterwordNode.Ao3AfterwordViewHolder(v);
            }
            case CHAPTER_FEEDBACK: {
                View v = inflater.inflate(R.layout.item_ao3_chapter_feedback, parent, false);
                return new Ao3ChapterFeedbackNode.FeedbackViewHolder(v);
            }
            case PARAGRAPH:
            default: {
                View v = inflater.inflate(R.layout.item_ao3_paragraph, parent, false);
                return new Ao3ParagraphNode.Ao3ParagraphViewHolder(v, actionListener);
            }
        }
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.attachedRecyclerView = recyclerView;
        Ao3WorkKudosManager.getInstance(recyclerView.getContext()).addListener(kudosStateListener);
        // 为整个 RecyclerView 容器注册手势监听，短按点击空白留白区域或 Item 之间缝隙呼出菜单控制栏，长按绝不呼出
        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private float downX, downY;
            private long downTime;
            private boolean movedOrLongPressed = false;
            private final int touchSlop = ViewConfiguration.get(recyclerView.getContext()).getScaledTouchSlop();
            private final int longPressTimeout = ViewConfiguration.getLongPressTimeout();

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        downTime = System.currentTimeMillis();
                        movedOrLongPressed = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx = Math.abs(e.getX() - downX);
                        float dy = Math.abs(e.getY() - downY);
                        if (dx > touchSlop || dy > touchSlop) {
                            movedOrLongPressed = true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        long duration = System.currentTimeMillis() - downTime;
                        float upDx = Math.abs(e.getX() - downX);
                        float upDy = Math.abs(e.getY() - downY);
                        boolean isTap = !movedOrLongPressed && (duration < longPressTimeout) && (upDx <= touchSlop) && (upDy <= touchSlop);
                        if (isTap) {
                            View child = rv.findChildViewUnder(e.getX(), e.getY());
                            if (child == null) {
                                Ao3ViewHolder.safeOnItemClick(actionListener);
                            }
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        movedOrLongPressed = true;
                        break;
                }
                return false;
            }
        });
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder rawHolder, int position) {
        if (position < 0 || position >= displayNodes.size()) return;
        Ao3Node node = displayNodes.get(position);

        // 核心规则：仅当相邻下一个节点同样为正文Node时生效；否则不受段落间距影响
        boolean hasNextBodyNode = node.isBodyNode()
                && (position + 1 < displayNodes.size())
                && displayNodes.get(position + 1).isBodyNode();

        boolean isTranslationActive = isTranslationActive();
        if (rawHolder instanceof Ao3ViewHolder) {
            Ao3ViewHolder ao3Holder = (Ao3ViewHolder) rawHolder;
            io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler styler =
                    getOrCreateStyler(ao3Holder.itemView.getResources());
            node.onBindViewHolder(ao3Holder, styler, actionListener, hasNextBodyNode, isTranslationActive);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof Ao3ViewHolder) {
            ((Ao3ViewHolder) holder).stopSpinners();
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        if (holder instanceof Ao3ViewHolder) {
            ((Ao3ViewHolder) holder).stopSpinners();
        }
    }

    @Override
    public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        if (holder instanceof Ao3ViewHolder) {
            ((Ao3ViewHolder) holder).startSpinners();
        }
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        this.attachedRecyclerView = null;
        Ao3WorkKudosManager.getInstance(recyclerView.getContext()).removeListener(kudosStateListener);
        BatchUpdateBuffer buffer = (this.translationCoordinator != null) ? this.translationCoordinator.getBatchBuffer() : TranslationCoordinator.getInstance().getBatchBuffer();
        buffer.removeListener(translationBatchListener);
    }

    @Override
    public void notifyNodeChanged(Ao3Node node) {
        if (node == null || displayNodes.isEmpty()) return;
        int pos = displayNodes.indexOf(node);
        if (pos >= 0) {
            safeNotifyItemChanged(pos);
        }
    }

    public synchronized void clearAllErrors() {
        if (ao3WorkModel != null) {
            ao3WorkModel.clearAllErrors();
        }
        for (Ao3Node node : displayNodes) {
            if (node != null && node.isError()) {
                node.setTranslationStatus(TranslationStatus.IDLE);
                node.setErrorInfo(null);
            }
        }
        safeNotifyDataSetChanged();
    }

    public synchronized void clearTranslations() {
        clearLoadedTranslations();
        safeNotifyDataSetChanged();
    }

    public synchronized void resetTranslationsForLanguageChange() {
        clearLoadedTranslations();
        applyCachedTranslations(displayNodes);
        safeNotifyDataSetChanged();
    }

    private void clearLoadedTranslations() {
        if (ao3WorkModel != null) {
            ao3WorkModel.clearTranslations();
        }
        for (Ao3Node node : displayNodes) {
            if (node != null) {
                node.clearTranslation();
            }
        }
    }

    public void applyCachedTranslations(List<Ao3Node> nodes) {
        if (nodes == null || nodes.isEmpty() || ao3WorkModel == null) return;
        String workId = ao3WorkModel.getWorkId();
        if (workId == null) return;

        TranslationRepository tm = AppServices.getTranslationRepository();
        if (tm == null) return;

        SettingManager sm = getSettingsManager();
        SettingContext effectiveCtx = (settingCtx != null) ? settingCtx : SettingContext.global();
        String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, effectiveCtx);
        Language langEnum = Language.from(targetLang);
        Object method = (sm != null) ? sm.get(SettingKey.TRANSLATION_METHOD, effectiveCtx) : 0;
        String basePrompt = (sm != null && io.github.lecret4.zreader.settings.definition.SettingDefinitions.isAiTranslation(method))
                ? TranslationUtils.resolvePrompt(sm, effectiveCtx, langEnum)
                : null;
        String modeTag = io.github.lecret4.zreader.translation.glossary.GlossaryCacheHelper.resolveModeTag(
                sm, effectiveCtx, method);
        io.github.lecret4.zreader.translation.glossary.GlossaryManager gm =
                io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance();
        List<io.github.lecret4.zreader.translation.glossary.GlossaryManager.ApplicableTerm> applicableTerms =
                (gm != null) ? gm.resolveApplicableTerms(effectiveCtx) : Collections.emptyList();

        for (Ao3Node node : nodes) {
            if (node == null) continue;
            Ao3Node.Data originalData = node.getOriginalData();
            if (originalData == null) continue;

            if (node.getTranslationData() == null) {
                node.setTranslationData(originalData.createTranslationSkeleton(targetLang));
            }
            Ao3Node.Data translationData = node.getTranslationData();
            if (translationData == null) continue;

            if (originalData.isFixedInfoFullyTranslated() && originalData.isEmptyExceptFixedInfo()) {
                node.setTranslationStatus(TranslationStatus.TRANSLATED);
                continue;
            }

            List<String> rawItems = originalData.extractTexts(translationData, langEnum, effectiveCtx);
            if (rawItems != null && !rawItems.isEmpty()) {
                List<String> cachedList = new ArrayList<>(rawItems.size());
                boolean anyHit = false;
                for (int i = 0; i < rawItems.size(); i++) {
                    String item = rawItems.get(i);
                    if (item == null) {
                        cachedList.add(null);
                        continue;
                    }
                    String slotWorkId = node.getWorkIdForSlot(i, workId);
                    String slotPrompt = TranslationUtils.resolveEffectivePromptForCache(
                            basePrompt, applicableTerms, method, modeTag, item);
                    String cached = tm.getTranslation(item, slotWorkId, targetLang, slotPrompt);
                    if (cached != null && !cached.trim().isEmpty()) {
                        cachedList.add(cached.trim());
                        anyHit = true;
                    } else {
                        cachedList.add(null);
                    }
                }
                if (anyHit) {
                    translationData.applyTranslations(cachedList);
                }
            }
            if (node.isFullyTranslated(langEnum, effectiveCtx)) {
                node.setTranslationStatus(TranslationStatus.TRANSLATED);
            }
        }
    }

    private boolean shouldDeferRecyclerMutation(@NonNull RecyclerView rv) {
        return Looper.myLooper() != Looper.getMainLooper()
                || rv.isComputingLayout()
                || rv.isInLayout();
    }

    public void safeNotifyItemChanged(int pos) {
        if (attachedRecyclerView != null) {
            if (shouldDeferRecyclerMutation(attachedRecyclerView)) {
                attachedRecyclerView.post(() -> {
                    if (pos >= 0 && pos < displayNodes.size()) {
                        notifyItemChanged(pos);
                    }
                });
                return;
            }
            if (pos >= 0 && pos < displayNodes.size()) {
                notifyItemChanged(pos);
            }
        }
        if (externalMutationListener != null && pos >= 0 && pos < displayNodes.size()) {
            Ao3Node node = displayNodes.get(pos);
            Runnable r = () -> {
                if (externalMutationListener != null && node != null) {
                    externalMutationListener.onNodeChanged(node, pos);
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                r.run();
            } else if (externalHostView != null) {
                externalHostView.post(r);
            }
        }
    }

    public void safeNotifyDataSetChanged() {
        if (attachedRecyclerView != null) {
            if (shouldDeferRecyclerMutation(attachedRecyclerView)) {
                attachedRecyclerView.post(this::notifyDataSetChanged);
                return;
            }
            notifyDataSetChanged();
        }
        if (externalMutationListener != null) {
            Runnable r = () -> {
                if (externalMutationListener != null) {
                    externalMutationListener.onDataSetChanged();
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                r.run();
            } else if (externalHostView != null) {
                externalHostView.post(r);
            }
        }
    }

    public void resetShowingOriginal() {
        for (Ao3Node node : displayNodes) {
            node.resetShowingOriginal();
        }
    }

    public void notifyNodeTranslationChanged(Ao3Node node) {
        if (node == null || displayNodes.isEmpty()) return;
        int pos = displayNodes.indexOf(node);
        if (pos >= 0) {
            safeNotifyItemChanged(pos);
        }
    }

    // =========================================================================
    // Ao3ChapterFeedbackNode.FeedbackHost Implementation
    // =========================================================================

    @Override
    public void onRequestChapterComments(@NonNull Ao3ChapterFeedbackNode node, int page) {
        final long requestToken = node.beginCommentsLoading(page);
        notifyNodeChanged(node);

        Context ctx = resolveHostContext();
        String effectiveWorkId = node.getAo3WorkId();
        if (effectiveWorkId == null || effectiveWorkId.isEmpty()) {
            effectiveWorkId = getEffectiveAo3WorkId();
        }
        if (ctx == null || effectiveWorkId == null || effectiveWorkId.isEmpty()) {
            node.setCommentsError(UiText.res(R.string.ao3_err_comments_no_work_id));
            notifyNodeChanged(node);
            return;
        }

        final String finalWorkId = effectiveWorkId;
        final Ao3DataManager dataManager = Ao3DataManager.getInstance(ctx);
        if (node.getTotalChapterCount() <= 1) {
            fetchCommentsPage(dataManager, node, finalWorkId, null, page, requestToken);
            return;
        }

        dataManager.getChapterList(finalWorkId, new Ao3ApiService.Callback<List<Ao3ChapterEntry>>() {
            @Override
            public void onSuccess(List<Ao3ChapterEntry> entries) {
                if (!node.isRequestTokenCurrent(requestToken)) return;
                String chapterId = (entries != null && !entries.isEmpty())
                        ? resolveChapterId(entries, node.getChapterIndex())
                        : null;
                fetchCommentsPage(dataManager, node, finalWorkId, chapterId, page, requestToken);
            }

            @Override
            public void onError(Throwable error) {
                if (!node.isRequestTokenCurrent(requestToken)) return;
                UiText msg = (error != null && error.getMessage() != null && !error.getMessage().isEmpty())
                        ? UiText.raw(error.getMessage())
                        : UiText.res(R.string.ao3_err_fetch_chapters_retry);
                node.setCommentsError(msg);
                notifyNodeChanged(node);
            }
        });
    }

    private void fetchCommentsPage(@NonNull Ao3DataManager dataManager,
                                   @NonNull Ao3ChapterFeedbackNode node,
                                   @NonNull String workId,
                                   @Nullable String chapterId,
                                   int page,
                                   long requestToken) {
        dataManager.getComments(workId, chapterId, page, new Ao3ApiService.Callback<Ao3CommentPageResult>() {
            @Override
            public void onSuccess(Ao3CommentPageResult result) {
                if (!node.isRequestTokenCurrent(requestToken)) return;
                if (result == null) {
                    node.setCommentsError(UiText.res(R.string.ao3_err_comments_parse_retry));
                    notifyNodeChanged(node);
                    return;
                }
                node.setCommentsResult(result);
                onFeedbackCommentsUpdated(node);
            }

            @Override
            public void onError(Throwable error) {
                if (!node.isRequestTokenCurrent(requestToken)) return;
                UiText msg = (error != null && error.getMessage() != null && !error.getMessage().isEmpty())
                        ? UiText.raw(error.getMessage())
                        : UiText.res(R.string.ao3_err_comments_fetch_retry);
                node.setCommentsError(msg);
                notifyNodeChanged(node);
            }
        });
    }

    @Nullable
    private static String resolveChapterId(@NonNull List<Ao3ChapterEntry> entries, int zeroBasedChapterIdx) {
        return Ao3CommentUrlHelper.resolveChapterIdFromEntries(entries, zeroBasedChapterIdx);
    }

    @Override
    public void onRequestKudos(@NonNull Ao3ChapterFeedbackNode node) {
        Context ctx = resolveHostContext();
        String effectiveWorkId = node.getAo3WorkId();
        if (effectiveWorkId == null || effectiveWorkId.isEmpty()) {
            effectiveWorkId = getEffectiveAo3WorkId();
        }
        if (ctx == null || effectiveWorkId == null || effectiveWorkId.isEmpty()) {
            if (ctx != null) {
                Toast.makeText(ctx, R.string.ao3_toast_local_kudos_no_id, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        final Ao3WorkKudosManager kudosManager = Ao3WorkKudosManager.getInstance(ctx);
        if (kudosManager.isLoading(effectiveWorkId) || kudosManager.isKudoed(effectiveWorkId)) {
            return;
        }

        final String finalWorkId = effectiveWorkId;
        final String workTitle = (ao3WorkModel != null && ao3WorkModel.getDocument() != null)
                ? ao3WorkModel.getDocument().getTitle()
                : null;
        final Ao3LaterKudosManager laterKudosManager = Ao3LaterKudosManager.getInstance(ctx);
        kudosManager.setLoading(finalWorkId, true);
        Ao3DataManager.getInstance(ctx).postKudos(finalWorkId, null, new Ao3ApiService.Callback<Ao3KudosResult>() {
            @Override
            public void onSuccess(Ao3KudosResult result) {
                if (result != null && result.getStatus() == Ao3KudosResult.Status.SUCCESS) {
                    laterKudosManager.removeByWorkId(finalWorkId);
                    kudosManager.markKudoed(finalWorkId);
                    Toast.makeText(ctx, R.string.ao3_kudos_success_toast, Toast.LENGTH_SHORT).show();
                } else if (result != null && result.getStatus() == Ao3KudosResult.Status.ALREADY_GIVEN) {
                    laterKudosManager.removeByWorkId(finalWorkId);
                    kudosManager.markKudoed(finalWorkId);
                    Toast.makeText(ctx, R.string.ao3_kudos_already_given_toast, Toast.LENGTH_SHORT).show();
                } else {
                    String rawMsg = result != null ? result.getMessage().resolve(ctx).trim() : "";
                    String reason = !rawMsg.isEmpty()
                            ? rawMsg
                            : ctx.getString(R.string.ao3_kudos_err_no_response);
                    laterKudosManager.enqueueFailed(finalWorkId, workTitle, null, reason);
                    kudosManager.setLoading(finalWorkId, false);
                    Toast.makeText(ctx, Ao3LaterKudosManager.resolveManualFailureToast(result).resolve(ctx), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(Throwable error) {
                String reason = (error != null && error.getMessage() != null && !error.getMessage().trim().isEmpty())
                        ? error.getMessage().trim()
                        : ctx.getString(R.string.ao3_err_network_connect_failed);
                laterKudosManager.enqueueFailed(finalWorkId, workTitle, null, reason);
                kudosManager.setLoading(finalWorkId, false);
                Toast.makeText(ctx, R.string.ao3_kudos_failed_moved_later_toast, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onFeedbackCommentsUpdated(@NonNull Ao3ChapterFeedbackNode node) {
        applyCachedTranslations(Collections.singletonList(node));
        TranslationCoordinator tc = getTranslationCoordinator();
        if (isTranslationActive() && tc != null && node.isTranslationEnabled(settingsManager, settingCtx) && !node.isFullyTranslated(settingCtx)) {
            node.setErrorInfo(null);
            tc.enqueueNode(node);
        }
        notifyNodeChanged(node);
    }

    @Override
    public void onFeedbackLayoutChanged(@NonNull Ao3ChapterFeedbackNode node) {
        notifyNodeChanged(node);
    }

    @Nullable
    private String resolveNodeWorkId(@NonNull Ao3ChapterFeedbackNode node) {
        String effectiveWorkId = node.getAo3WorkId();
        if (effectiveWorkId == null || effectiveWorkId.isEmpty()) {
            effectiveWorkId = getEffectiveAo3WorkId();
        }
        return (effectiveWorkId != null && !effectiveWorkId.isEmpty()) ? effectiveWorkId : null;
    }

    @Override
    public void onOpenCommentsDrawer(@NonNull Ao3ChapterFeedbackNode node) {
        Context ctx = resolveHostContext();
        if (ctx == null) return;

        String effectiveWorkId = resolveNodeWorkId(node);
        if (effectiveWorkId == null) {
            Toast.makeText(ctx, R.string.ao3_toast_comments_drawer_no_id, Toast.LENGTH_SHORT).show();
            return;
        }

        if (node.getTotalChapterCount() <= 1) {
            openCommentsDrawerWithChapterId(ctx, node, effectiveWorkId, null);
            return;
        }

        Ao3DataManager.getInstance(ctx).getChapterList(effectiveWorkId, new Ao3ApiService.Callback<List<Ao3ChapterEntry>>() {
            @Override
            public void onSuccess(List<Ao3ChapterEntry> entries) {
                String chapterId = (entries != null && !entries.isEmpty())
                        ? resolveChapterId(entries, node.getChapterIndex())
                        : null;
                openCommentsDrawerWithChapterId(ctx, node, effectiveWorkId, chapterId);
            }

            @Override
            public void onError(Throwable error) {
                openCommentsDrawerWithChapterId(ctx, node, effectiveWorkId, null);
            }
        });
    }

    private void openCommentsDrawerWithChapterId(@NonNull Context ctx,
                                                 @NonNull Ao3ChapterFeedbackNode node,
                                                 @NonNull String effectiveWorkId,
                                                 @Nullable String chapterId) {
        if (resolveHostContext() == null) return;
        io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler styler =
                getOrCreateStyler(ctx.getResources());
        io.github.lecret4.zreader.reader.ao3.dialog.Ao3CommentsDrawerDialog.show(
                ctx,
                effectiveWorkId,
                chapterId,
                node.getChapterIndex(),
                node.getCurrentPageResult(),
                styler,
                settingsManager,
                settingCtx,
                getTranslationCoordinator()
        );
    }

    @Override
    public void onRequestWriteComment(@NonNull Ao3ChapterFeedbackNode node) {
        Context ctx = resolveHostContext();
        if (ctx == null) return;

        String effectiveWorkId = resolveNodeWorkId(node);
        if (effectiveWorkId == null) {
            Toast.makeText(ctx, R.string.ao3_comment_guide_no_work_id_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        if (node.getTotalChapterCount() <= 1) {
            launchCommentGuideWithChapterId(ctx, node, effectiveWorkId, null);
            return;
        }

        Ao3DataManager.getInstance(ctx).getChapterList(effectiveWorkId, new Ao3ApiService.Callback<List<Ao3ChapterEntry>>() {
            @Override
            public void onSuccess(List<Ao3ChapterEntry> entries) {
                String chapterId = (entries != null && !entries.isEmpty())
                        ? resolveChapterId(entries, node.getChapterIndex())
                        : null;
                launchCommentGuideWithChapterId(ctx, node, effectiveWorkId, chapterId);
            }

            @Override
            public void onError(Throwable error) {
                launchCommentGuideWithChapterId(ctx, node, effectiveWorkId, null);
            }
        });
    }

    private void launchCommentGuideWithChapterId(@NonNull Context ctx,
                                                 @NonNull Ao3ChapterFeedbackNode node,
                                                 @NonNull String effectiveWorkId,
                                                 @Nullable String chapterId) {
        if (resolveHostContext() == null) return;
        String workTitle = (ao3WorkModel != null && ao3WorkModel.getDocument() != null)
                ? ao3WorkModel.getDocument().getTitle()
                : null;
        Ao3WorkModel.ChapterInfo chapterInfo = (ao3WorkModel != null)
                ? ao3WorkModel.getChapterInfo(node.getChapterIndex())
                : null;
        String chapterTitle = (chapterInfo != null) ? chapterInfo.title : null;

        Intent intent = Ao3CommentGuideActivity.createIntent(
                ctx,
                effectiveWorkId,
                chapterId,
                node.getChapterIndex(),
                node.getTotalChapterCount(),
                workTitle,
                chapterTitle,
                settingCtx.getShelfId(),
                settingCtx.getBookUri()
        );
        if (!(ctx instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(intent);
    }

    @Override
    public void onRequestCheckWorkUpdate(@NonNull Ao3AfterwordNode node) {
        if (afterwordUpdateListener != null && ao3WorkModel != null) {
            afterwordUpdateListener.onRequestCheckWorkUpdate(ao3WorkModel, node);
        }
    }
}
