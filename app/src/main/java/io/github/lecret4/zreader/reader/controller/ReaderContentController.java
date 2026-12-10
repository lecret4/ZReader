package io.github.lecret4.zreader.reader.controller;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.adapter.ReaderChapterAdapter;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkDetector;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.ao3.node.Ao3AfterwordNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.TranslatedDocumentWrapper;
import io.github.lecret4.zreader.reader.engine.Ao3RenderEngine;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.reader.helper.ReaderAnchorModel;
import io.github.lecret4.zreader.reader.helper.ReaderScrollAnchorStabilizer;
import io.github.lecret4.zreader.reader.paged.ReaderPage;
import io.github.lecret4.zreader.reader.paged.ReaderPageAnchor;
import io.github.lecret4.zreader.reader.paged.ReaderPagedController;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.DocumentContextProvider;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.util.AppServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 阅读正文展示与滚动控制器 (ReaderContentController)
 * 职责：
 * 1. 驱动全书无缝纵向滑动列表与排版分块挂载（分流 PlainTextRenderEngine 与 Ao3RenderEngine）；
 * 2. 实时监测视口阅读进度、章节跨度定位与音量键翻页；
 * 3. 衔接文本划选、段落重译与视口位置还原。
 */
public class ReaderContentController {

    public interface OnContentActionListener {
        void onReadingAreaClicked();
        void onScrollProgressChanged(int percent, int chapterIndex, String chapterTitle);
        void onScrollIdle();
        void onTranslateSelection(int blockIndex, String selectedSnippet);
        void onRetryTranslation(@NonNull Ao3Node node);
        void onCheckAo3WorkUpdateRequested(@NonNull Ao3WorkModel workModel, @NonNull Ao3AfterwordNode node);
        default void onContentLayoutCompleted() {}
        default void onUserScrolled() {}
        default boolean isOverlayOrDrawerOpen() { return false; }
    }

    private final Context context;
    private final RecyclerView recyclerView;
    @Nullable
    private final ViewPager2 viewPager;
    @Nullable
    private final ReaderPagedController pagedController;
    private final LinearLayoutManager layoutManager;
    private final ProgressBar loadingProgress;
    private final OnContentActionListener listener;

    private PlainTextRenderEngine renderEngine;
    private Document document;
    private TranslatedDocumentWrapper documentWrapper;
    @Nullable
    private TranslationCoordinator translationCoordinator;
    private SettingManager settingsManager;
    @NonNull
    private SettingContext settingCtx = SettingContext.global();
    @NonNull
    private PageAnimation currentPageAnimation = PageAnimation.SCROLL;
    @Nullable
    private ReaderPageAnchor lastCapturedPagedAnchor = null;
    private int currentChapterIndex = 0;
    private int dragChapterIndex = -1;
    private boolean isUserDraggingSeekBar = false;
    private Runnable pendingSeekRunnable = null;
    private final ReaderScrollAnchorStabilizer anchorStabilizer = new ReaderScrollAnchorStabilizer();
    private final Runnable layoutCompletedNotifyRunnable;
    private final Runnable pendingPreloadRunnable;

    public ReaderContentController(@NonNull View root, @NonNull OnContentActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        this.recyclerView = root.findViewById(R.id.reader_recycler_view);
        this.viewPager = root.findViewById(R.id.reader_view_pager);
        this.loadingProgress = root.findViewById(R.id.reader_loading_progress);
        this.pagedController = (this.viewPager != null)
                ? new ReaderPagedController(this.viewPager, new ReaderPagedController.HostCallback() {
            @Override
            public void onReadingAreaClicked() {
                if (ReaderContentController.this.listener != null) {
                    ReaderContentController.this.listener.onReadingAreaClicked();
                }
            }

            @Override
            public boolean isOverlayOrDrawerOpen() {
                return ReaderContentController.this.listener != null
                        && ReaderContentController.this.listener.isOverlayOrDrawerOpen();
            }

            @Override
            public void onProgressChanged(int percent, int chapterIndex, @Nullable String chapterTitle) {
                currentChapterIndex = chapterIndex;
                if (ReaderContentController.this.listener != null) {
                    ReaderContentController.this.listener.onScrollProgressChanged(percent, chapterIndex, chapterTitle);
                }
            }

            @Override
            public void onPageSettled() {
                if (ReaderContentController.this.listener != null) {
                    ReaderContentController.this.listener.onScrollIdle();
                }
            }

            @Override
            public void onUserPaged() {
                if (ReaderContentController.this.listener != null) {
                    ReaderContentController.this.listener.onUserScrolled();
                }
            }

            @Override
            public void onContentLayoutCompleted() {
                if (ReaderContentController.this.listener != null) {
                    ReaderContentController.this.listener.onContentLayoutCompleted();
                }
            }
        })
                : null;

        this.layoutManager = new LinearLayoutManager(context) {
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate) {
                return false;
            }

            @Override
            public boolean onRequestChildFocus(@NonNull RecyclerView parent, @NonNull RecyclerView.State state, @NonNull View child, View focused) {
                return true;
            }

            @Override
            public void onLayoutCompleted(RecyclerView.State state) {
                super.onLayoutCompleted(state);
                // 首屏/重排/进度跳转完成布局且子节点已绑定后，再通知触发视口翻译调度，避免早于首帧布局返回 NO_POSITION
                if (state != null && !state.isPreLayout() && document != null && getChildCount() > 0 && recyclerView != null) {
                    recyclerView.removeCallbacks(layoutCompletedNotifyRunnable);
                    recyclerView.post(layoutCompletedNotifyRunnable);
                }
            }
        };
        this.layoutCompletedNotifyRunnable = this::handleLayoutCompletedNotify;
        this.pendingPreloadRunnable = this::handlePendingPreload;
        this.recyclerView.setLayoutManager(layoutManager);
        this.recyclerView.setItemAnimator(null);

        initScrollListener();
    }

    private void handleLayoutCompletedNotify() {
        if (isHorizontalPaged() || document == null || this.recyclerView == null || this.layoutManager == null) {
            return;
        }
        if (this.recyclerView.isComputingLayout() || this.recyclerView.isInLayout()) {
            this.recyclerView.post(this.layoutCompletedNotifyRunnable);
            return;
        }
        if (this.layoutManager.getChildCount() > 0
                && this.layoutManager.findFirstVisibleItemPosition() != RecyclerView.NO_POSITION) {
            this.listener.onContentLayoutCompleted();
        }
    }

    private void handlePendingPreload() {
        if (isHorizontalPaged() || document == null || this.recyclerView == null || this.layoutManager == null) {
            return;
        }
        if (this.recyclerView.isComputingLayout() || this.recyclerView.isInLayout()) {
            this.recyclerView.post(this.pendingPreloadRunnable);
            return;
        }
        if (this.renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) this.renderEngine).checkPreload(
                    this.layoutManager.findFirstVisibleItemPosition(),
                    this.layoutManager.findLastVisibleItemPosition()
            );
        }
    }

    private void initScrollListener() {
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                super.onScrollStateChanged(rv, newState);
                if (isHorizontalPaged()) return;
                if (newState == RecyclerView.SCROLL_STATE_IDLE && listener != null) {
                    listener.onScrollIdle();
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                super.onScrolled(rv, dx, dy);
                if (isHorizontalPaged()) return;

                int topOffset = 0;
                View visibleChild = rv.findChildViewUnder(rv.getWidth() / 2f, topOffset + 15);
                int visiblePos = (visibleChild != null) ? layoutManager.getPosition(visibleChild) : layoutManager.findFirstVisibleItemPosition();

                String chapterTitle = null;
                long currentOffset = 0;
                if (visiblePos != RecyclerView.NO_POSITION && document != null && renderEngine != null) {
                    currentOffset = renderEngine.getOffsetForPosition(visiblePos);
                    long effectiveEndOffset = renderEngine.getEndOffsetForPosition(visiblePos);
                    if (visiblePos + 1 < renderEngine.getItemCount()) {
                        long nextStartOffset = renderEngine.getOffsetForPosition(visiblePos + 1);
                        if (nextStartOffset > currentOffset) {
                            effectiveEndOffset = Math.max(effectiveEndOffset, nextStartOffset);
                        }
                    }

                    int activeIdx = (dragChapterIndex >= 0) ? dragChapterIndex : currentChapterIndex;
                    Chapter activeChTemp = (document != null && activeIdx >= 0 && activeIdx < document.getChapterCount()) ? document.getChapter(activeIdx) : null;
                    if (activeChTemp != null && effectiveEndOffset > activeChTemp.getEndIndexOnContent()) {
                        effectiveEndOffset = activeChTemp.getEndIndexOnContent();
                    }

                    View itemView = (visibleChild != null) ? visibleChild : layoutManager.findViewByPosition(visiblePos);
                    if (itemView != null) {
                        TextView tvContent = itemView.findViewById(R.id.tv_item_chapter_content);
                        if (tvContent == null) {
                            tvContent = itemView.findViewById(R.id.tv_paragraph_source);
                        }
                        if (tvContent == null || tvContent.getVisibility() != View.VISIBLE) {
                            tvContent = itemView.findViewById(R.id.tv_paragraph_target);
                        }
                        if (tvContent != null && tvContent.getVisibility() == View.VISIBLE && tvContent.getLayout() != null) {
                            int topInRv = itemView.getTop() + tvContent.getTop();
                            int scrollY = Math.max(0, -topInRv + topOffset);
                            int line = tvContent.getLayout().getLineForVertical(scrollY);
                            int charOffset = tvContent.getLayout().getLineStart(line);
                            currentOffset += charOffset;
                        } else if (itemView.getHeight() > 0 && effectiveEndOffset > currentOffset) {
                            int scrollY = Math.max(0, -itemView.getTop() + topOffset);
                            float fraction = Math.max(0f, Math.min(1.0f, (float) scrollY / itemView.getHeight()));
                            currentOffset = currentOffset + (long) (fraction * (effectiveEndOffset - currentOffset));
                        }
                    }
                    if (dragChapterIndex < 0) {
                        currentChapterIndex = document.findChapterIndexByOffset(currentOffset);
                        Chapter curCh = document.findChapterByOffset(currentOffset);
                        if (curCh != null) {
                            chapterTitle = curCh.getTitle();
                        }
                    } else {
                        currentChapterIndex = dragChapterIndex;
                        Chapter curCh = document.getChapter(dragChapterIndex);
                        if (curCh != null) {
                            chapterTitle = curCh.getTitle();
                        }
                    }

                    // AO3 预加载检测：严禁在 onScrolled / onLayout 期间同步触发 notifyItemRangeInserted
                    if (renderEngine instanceof Ao3RenderEngine && (dx != 0 || dy != 0)) {
                        rv.removeCallbacks(pendingPreloadRunnable);
                        rv.post(pendingPreloadRunnable);
                    }
                }

                int activeChapterIdx = (dragChapterIndex >= 0) ? dragChapterIndex : currentChapterIndex;
                Chapter activeCh = (document != null) ? document.getChapter(activeChapterIdx) : null;
                int chapterPercent = 0;
                if (activeCh != null) {
                    long chStart = activeCh.getStartIndexOnContent();
                    long chEnd = activeCh.getEndIndexOnContent();
                    long chLen = activeCh.getContentLength();
                    if (chLen > 0) {
                        long progressInCh = Math.max(0, Math.min(chLen, currentOffset - chStart));
                        chapterPercent = (int) Math.round((progressInCh * 100.0) / chLen);
                        chapterPercent = Math.max(0, Math.min(100, chapterPercent));
                    }
                }

                // 若已滑动到全文物理最底部，且处于最后一章，则保证进度为 100%
                if (!rv.canScrollVertically(1)) {
                    boolean isLastChapter = false;
                    if (renderEngine instanceof Ao3RenderEngine) {
                        Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
                        isLastChapter = (ao3Engine.getAo3WorkModel() != null
                                && ao3Engine.getLoadedEndChapter() >= ao3Engine.getAo3WorkModel().getChapterCount() - 1);
                    } else if (document != null) {
                        isLastChapter = (activeChapterIdx >= document.getChapterCount() - 1);
                    }
                    if (isLastChapter) {
                        chapterPercent = 100;
                    }
                }

                if (listener != null) {
                    listener.onScrollProgressChanged(chapterPercent, activeChapterIdx, chapterTitle);
                    if (dx != 0 || dy != 0) {
                        listener.onUserScrolled();
                    }
                }
            }
        });
    }

    public void setContext(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.settingsManager = settingsManager;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
    }

    public void bindDocument(Document doc, boolean isHtml, TranslationCoordinator transManager) {
        bindDocument(doc, isHtml, transManager, doc != null ? doc.getTitle() : "");
    }

    public void bindDocument(Document doc, boolean isHtml, TranslationCoordinator transManager, String bookId) {
        bindDocument(doc, isHtml, transManager, bookId, null);
    }

    public void bindDocument(Document doc, boolean isHtml, TranslationCoordinator transManager, String bookId, List<ReaderBlock> preGeneratedBlocks) {
        this.document = doc;
        this.translationCoordinator = transManager;
        this.lastCapturedPagedAnchor = null;
        if (bookId != null && !bookId.isEmpty() && !bookId.equals(this.settingCtx.getBookUri())) {
            this.settingCtx = SettingContext.forReader(this.settingCtx.getShelfId(), bookId);
        }
        if (this.settingsManager == null) {
            this.settingsManager = AppServices.getSettingManager();
        }

        List<ReaderBlock> blocks = preGeneratedBlocks;
        if (blocks == null && doc != null) {
            blocks = doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
        }
        if (blocks == null) {
            blocks = new ArrayList<>();
        }

        PlainTextRenderEngine.OnChapterActionListener actionListener = new PlainTextRenderEngine.OnChapterActionListener() {
            @Override
            public void onItemClick() {
                if (listener != null) listener.onReadingAreaClicked();
            }

            @Override
            public void onTranslateSelection(int blockIndex, String selectedSnippet) {
                if (listener != null) {
                    listener.onTranslateSelection(blockIndex, selectedSnippet);
                }
            }

            @Override
            public void onRetryTranslation(@NonNull Ao3Node node) {
                if (listener != null) {
                    listener.onRetryTranslation(node);
                }
            }
        };

        boolean isAo3 = Ao3WorkDetector.isAo3Work(doc);
        if (isAo3) {
            Ao3WorkModel ao3Model = Ao3WorkModel.fromDocument(doc);
            if (ao3Model != null) {
                doc.setChapters(ao3Model.getDocumentChapters());
                Ao3RenderEngine ao3Engine = new Ao3RenderEngine(ao3Model, actionListener, settingsManager, settingCtx, transManager);
                ao3Engine.setOnAfterwordUpdateListener((workModel, afterwordNode) -> {
                    if (listener != null) {
                        listener.onCheckAo3WorkUpdateRequested(workModel, afterwordNode);
                    }
                });
                this.renderEngine = ao3Engine;
            } else {
                this.renderEngine = new ReaderChapterAdapter(blocks, actionListener, settingsManager, settingCtx);
            }
        } else {
            this.renderEngine = new ReaderChapterAdapter(blocks, actionListener, settingsManager, settingCtx);
        }

        renderEngine.setTranslationCoordinator(transManager);

        if (transManager != null) {
            this.documentWrapper = new TranslatedDocumentWrapper(doc);
            SettingManager sm = settingsManager != null ? settingsManager : (transManager.getSettingsManager() != null ? transManager.getSettingsManager() : AppServices.getSettingManager());
            SettingContext effectiveCtx = (transManager.getSettingContext().getScope() != io.github.lecret4.zreader.settings.model.SettingScope.GLOBAL)
                    ? transManager.getSettingContext()
                    : this.settingCtx;
            if (sm != null) {
                this.documentWrapper.setIncludePrevTranslation(sm.get(SettingKey.TRANS_PARA_INCLUDE_PREV, Boolean.class, effectiveCtx, true));
                this.documentWrapper.setHistoryLimit(sm.get(SettingKey.TRANS_PARA_PREV_LIMIT, Integer.class, effectiveCtx, 50));
            }

            final Document finalDoc = doc;
            final List<ReaderBlock> finalBlocks = blocks;
            final TranslatedDocumentWrapper finalWrapper = this.documentWrapper;
            final String finalBookId = bookId != null ? bookId : (doc != null ? doc.getTitle() : "");
            final SettingContext fallbackCtx = this.settingCtx;
            final Ao3WorkModel finalAo3Model = (this.renderEngine instanceof Ao3RenderEngine)
                    ? ((Ao3RenderEngine) this.renderEngine).getAo3WorkModel()
                    : null;

            transManager.setContextProvider(new DocumentContextProvider() {
                @Override
                public boolean isStructuredDocument() {
                    return finalAo3Model != null;
                }

                @Override
                public int getChapterCount() {
                    if (finalAo3Model != null) {
                        return finalAo3Model.getChapterCount();
                    }
                    return finalBlocks != null ? finalBlocks.size() : 0;
                }

                @Override
                public String getHighTierContextRange(int startBlockIdx,
                                                      int startCharOffsetInBlock,
                                                      int endBlockIdx,
                                                      int endCharOffsetInBlock,
                                                      int preScope,
                                                      int postScope) {
                    if (postScope == TranslationConstants.POST_CONTEXT_NONE) {
                        return getPrecedingText(startBlockIdx, startCharOffsetInBlock, preScope);
                    }
                    if (finalDoc == null) return null;

                    SettingManager currSm = transManager.getSettingsManager() != null ? transManager.getSettingsManager() : settingsManager;
                    SettingContext currCtx = (transManager.getSettingContext().getScope() != io.github.lecret4.zreader.settings.model.SettingScope.GLOBAL)
                            ? transManager.getSettingContext()
                            : fallbackCtx;
                    if (currSm != null) {
                        finalWrapper.setIncludePrevTranslation(currSm.get(SettingKey.TRANS_PARA_INCLUDE_PREV, Boolean.class, currCtx, true));
                        finalWrapper.setHistoryLimit(currSm.get(SettingKey.TRANS_PARA_PREV_LIMIT, Integer.class, currCtx, 50));
                    }

                    if (finalAo3Model != null) {
                        if (startBlockIdx < 0 || startBlockIdx >= finalAo3Model.getChapterCount()) return null;
                        int startChap = (preScope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) ? startBlockIdx : 0;
                        int stopChap = (postScope == TranslationConstants.POST_CONTEXT_FULL_BOOK)
                                ? (finalAo3Model.getChapterCount() - 1)
                                : Math.min(finalAo3Model.getChapterCount() - 1, Math.max(startBlockIdx, endBlockIdx));
                        StringBuilder sb = new StringBuilder();
                        for (int c = startChap; c <= stopChap; c++) {
                            List<Ao3ParagraphNode> paras = getChapterParagraphs(c);
                            if (paras == null) continue;
                            for (Ao3ParagraphNode p : paras) {
                                CharSequence origSeq = p.getOriginalText();
                                String cleanText = io.github.lecret4.zreader.util.SimpleStyleCodec.stripAllStyleTags(origSeq != null ? origSeq.toString() : null);
                                if (cleanText != null && !cleanText.trim().isEmpty()) {
                                    if (sb.length() > 0) sb.append("\n");
                                    sb.append(cleanText.trim());
                                }
                            }
                        }
                        return sb.toString();
                    }

                    if (finalBlocks == null || startBlockIdx < 0 || startBlockIdx >= finalBlocks.size()) return null;
                    long firstGlobalOffset = finalBlocks.get(startBlockIdx).getStartOffset() + Math.max(0, startCharOffsetInBlock);
                    int safeEndBlock = (endBlockIdx >= 0 && endBlockIdx < finalBlocks.size()) ? endBlockIdx : startBlockIdx;
                    long lastGlobalOffset = finalBlocks.get(safeEndBlock).getStartOffset() + Math.max(0, endCharOffsetInBlock);

                    long ctxStartOffset = 0;
                    if (preScope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) {
                        int firstChapIdx = finalDoc.findChapterIndexByOffset(firstGlobalOffset);
                        Chapter firstCh = finalDoc.getChapter(firstChapIdx);
                        if (firstCh != null) {
                            ctxStartOffset = firstCh.getStartIndexOnContent();
                        }
                    }

                    long ctxEndOffset = finalDoc.getSourceLength();
                    if (postScope == TranslationConstants.POST_CONTEXT_CURRENT_CHAPTER) {
                        int lastChapIdx = finalDoc.findChapterIndexByOffset(lastGlobalOffset);
                        Chapter lastCh = finalDoc.getChapter(lastChapIdx);
                        if (lastCh != null && lastCh.getEndIndexOnContent() > lastCh.getStartIndexOnContent()) {
                            ctxEndOffset = Math.min(finalDoc.getSourceLength(), lastCh.getEndIndexOnContent());
                        } else if (lastChapIdx >= 0 && lastChapIdx + 1 < finalDoc.getChapterCount()) {
                            Chapter nextCh = finalDoc.getChapter(lastChapIdx + 1);
                            if (nextCh != null) {
                                ctxEndOffset = Math.min(finalDoc.getSourceLength(), nextCh.getStartIndexOnContent());
                            }
                        }
                    }

                    return finalWrapper.getText(ctxStartOffset, ctxEndOffset, firstGlobalOffset);
                }

                @Override
                public List<Ao3ParagraphNode> getChapterParagraphs(int chapterOrBlockIndex) {
                    if (finalAo3Model == null || chapterOrBlockIndex < 0 || chapterOrBlockIndex >= finalAo3Model.getChapterCount()) {
                        return null;
                    }
                    List<Ao3Node> nodes = finalAo3Model.getChapterNodes(chapterOrBlockIndex);
                    if (nodes == null || nodes.isEmpty()) {
                        return java.util.Collections.emptyList();
                    }
                    List<Ao3ParagraphNode> result = new ArrayList<>();
                    for (Ao3Node node : nodes) {
                        if (node instanceof Ao3ParagraphNode) {
                            result.add((Ao3ParagraphNode) node);
                        }
                    }
                    return result;
                }

                @Override
                public void syncTranslationContextSettings(boolean includePrev, int historyLimit) {
                    finalWrapper.setIncludePrevTranslation(includePrev);
                    finalWrapper.setHistoryLimit(historyLimit);
                }

                @Override
                public void recordHistoricalTranslation(long globalOffset, int length, String translation) {
                    finalWrapper.addHistoricalTranslation(globalOffset, length, translation);
                }

                @Override
                public String getPrecedingText(int blockIndex, int charOffsetInBlock, int scope) {
                    if (finalDoc == null) return null;

                    SettingManager currSm = transManager.getSettingsManager() != null ? transManager.getSettingsManager() : settingsManager;
                    SettingContext currCtx = (transManager.getSettingContext().getScope() != io.github.lecret4.zreader.settings.model.SettingScope.GLOBAL)
                            ? transManager.getSettingContext()
                            : fallbackCtx;

                    if (currSm != null) {
                        finalWrapper.setIncludePrevTranslation(currSm.get(SettingKey.TRANS_PARA_INCLUDE_PREV, Boolean.class, currCtx, true));
                        finalWrapper.setHistoryLimit(currSm.get(SettingKey.TRANS_PARA_PREV_LIMIT, Integer.class, currCtx, 50));
                    }

                    // 结构化 AO3 HTML 作品：按解析后的纯文本段落提取前文，避免把 charOffsetInBlock 当作 block 相对偏移并截出原始 HTML 标签
                    if (finalAo3Model != null) {
                        if (blockIndex < 0 || blockIndex >= finalAo3Model.getChapterCount()) return null;
                        int startChap = (scope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) ? blockIndex : 0;
                        StringBuilder sb = new StringBuilder();
                        for (int c = startChap; c <= blockIndex; c++) {
                            List<Ao3ParagraphNode> paras = getChapterParagraphs(c);
                            if (paras == null) continue;
                            for (Ao3ParagraphNode p : paras) {
                                if (c == blockIndex && p.getStartOffset() >= charOffsetInBlock) {
                                    break;
                                }
                                CharSequence origSeq = p.getOriginalText();
                                String rawText = origSeq != null ? origSeq.toString() : null;
                                String cleanText = io.github.lecret4.zreader.util.SimpleStyleCodec.stripAllStyleTags(rawText);
                                if (cleanText != null && !cleanText.trim().isEmpty()) {
                                    if (sb.length() > 0) sb.append("\n");
                                    sb.append(cleanText.trim());
                                }
                            }
                        }
                        return sb.toString();
                    }

                    if (finalBlocks == null) return null;
                    if (blockIndex < 0 || blockIndex >= finalBlocks.size()) return null;

                    ReaderBlock block = finalBlocks.get(blockIndex);
                    long globalOffset = block.getStartOffset() + Math.max(0, charOffsetInBlock);

                    long startOffset = 0;
                    if (scope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) {
                        int chapterIdx = finalDoc.findChapterIndexByOffset(globalOffset);
                        Chapter ch = finalDoc.getChapter(chapterIdx);
                        if (ch != null) {
                            startOffset = ch.getStartIndexOnContent();
                        }
                    }

                    return finalWrapper.getText(startOffset, globalOffset);
                }

                @Override
                public String getBlockContent(int blockIndex) {
                    if (finalBlocks != null && blockIndex >= 0 && blockIndex < finalBlocks.size()) {
                        CharSequence cs = finalBlocks.get(blockIndex).getContent();
                        return cs != null ? cs.toString() : "";
                    }
                    return null;
                }

                @Override
                public long getGlobalOffset(int blockIndex, int charOffsetInBlock) {
                    if (finalAo3Model != null) {
                        return Math.max(0L, charOffsetInBlock);
                    }
                    if (finalBlocks != null && blockIndex >= 0 && blockIndex < finalBlocks.size()) {
                        return finalBlocks.get(blockIndex).getStartOffset() + Math.max(0, charOffsetInBlock);
                    }
                    return -1;
                }

                @Override
                public String getBookId() {
                    return finalBookId;
                }

                @Override
                public void recordTranslation(long globalOffset, int length, String translation) {
                    finalWrapper.addSessionTranslation(globalOffset, length, translation);
                }
            });
        }

        recyclerView.removeCallbacks(layoutCompletedNotifyRunnable);
        recyclerView.removeCallbacks(pendingPreloadRunnable);
        recyclerView.setAdapter(renderEngine);
        currentChapterIndex = 0;

        currentPageAnimation = resolveConfiguredPageAnimation();
        if (pagedController != null) {
            pagedController.bind(document, renderEngine, transManager);
            if (currentPageAnimation.isHorizontalPaged()) {
                recyclerView.setVisibility(View.GONE);
                pagedController.setActive(true, currentPageAnimation);
                pagedController.restoreFromAnchor(null);
            } else {
                pagedController.setActive(false, PageAnimation.SCROLL);
                recyclerView.setVisibility(View.VISIBLE);
            }
        }
    }

    public boolean isHorizontalPaged() {
        return pagedController != null && currentPageAnimation.isHorizontalPaged();
    }

    @NonNull
    private PageAnimation resolveConfiguredPageAnimation() {
        SettingManager sm = (settingsManager != null) ? settingsManager : AppServices.getSettingManager();
        if (sm == null) return PageAnimation.SCROLL;
        PageAnimation anim = sm.get(SettingKey.PAGE_ANIMATION, PageAnimation.class, settingCtx, PageAnimation.SCROLL);
        return (anim != null) ? anim : PageAnimation.SCROLL;
    }

    public void clearPendingCallbacks() {
        if (recyclerView != null) {
            recyclerView.removeCallbacks(layoutCompletedNotifyRunnable);
            recyclerView.removeCallbacks(pendingPreloadRunnable);
            if (pendingSeekRunnable != null) {
                recyclerView.removeCallbacks(pendingSeekRunnable);
            }
        }
        if (pagedController != null) {
            pagedController.clearPendingCallbacks();
        }
    }

    public void restoreProgress(ReadingProgress progress, List<ReaderBlock> blocks) {
        if (progress == null || document == null) return;

        if (isHorizontalPaged()) {
            pagedController.restoreProgress(progress, blocks);
            return;
        }
        if (layoutManager == null) return;

        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            int chIdx = progress.getChapterIndex();
            int nodeIdx = progress.getNodeIndex();
            ao3Engine.initDisplayByChapter(chIdx, nodeIdx);
            int targetPos = ao3Engine.findNodePosition(chIdx, nodeIdx);
            currentChapterIndex = chIdx;
            if (progress.getCharOffset() > 0 && progress.getOffsetY() == 0) {
                int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
                scrollVerticalToGlobalOffset(progress.getCharOffset(), -padTop);
            } else {
                layoutManager.scrollToPositionWithOffset(targetPos, progress.getOffsetY());
            }
            return;
        }

        if (blocks == null || blocks.isEmpty()) return;
        int targetBlock = Math.max(0, Math.min(progress.getNodeIndex(), blocks.size() - 1));
        ReaderBlock block = blocks.get(targetBlock);
        currentChapterIndex = document.findChapterIndexByOffset(block.getStartOffset());
        if (progress.getCharOffset() > 0 && progress.getOffsetY() == 0) {
            int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
            scrollVerticalToGlobalOffset(progress.getCharOffset(), -padTop);
        } else {
            layoutManager.scrollToPositionWithOffset(targetBlock, progress.getOffsetY());
        }
    }

    public void scrollToChapter(int chapterIndex, int topOffset) {
        if (document == null || renderEngine == null) return;
        if (isHorizontalPaged()) {
            pagedController.scrollToChapter(chapterIndex);
            return;
        }
        Chapter chapter = document.getChapter(chapterIndex);
        if (chapter == null) return;

        currentChapterIndex = chapterIndex;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            ao3Engine.initDisplay(chapter.getStartIndexOnContent());
            final int targetPos = ao3Engine.findChapterHeaderPosition(chapterIndex);
            recyclerView.stopScroll();
            View currentFocus = recyclerView.findFocus();
            if (currentFocus != null) {
                currentFocus.clearFocus();
            }
            final Runnable jumpRunnable = () -> {
                recyclerView.stopScroll();
                int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
                layoutManager.scrollToPositionWithOffset(targetPos, -padTop);
            };
            jumpRunnable.run();
            recyclerView.post(jumpRunnable);
            return;
        }

        final List<ReaderBlock> blocks = renderEngine.getBlocks();
        final int targetBlock = Document.findBlockIndexByOffset(blocks, chapter.getStartIndexOnContent());

        recyclerView.stopScroll();
        View currentFocus = recyclerView.findFocus();
        if (currentFocus != null) {
            currentFocus.clearFocus();
        }

        long intraBlockOffset = 0;
        if (targetBlock >= 0 && targetBlock < blocks.size()) {
            intraBlockOffset = Math.max(0, chapter.getStartIndexOnContent() - blocks.get(targetBlock).getStartOffset());
        }
        final long finalIntraBlockOffset = intraBlockOffset;

        final Runnable jumpRunnable = () -> {
            recyclerView.stopScroll();
            int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
            layoutManager.scrollToPositionWithOffset(targetBlock, -padTop);

            if (finalIntraBlockOffset > 0) {
                recyclerView.post(() -> {
                    View targetItem = layoutManager.findViewByPosition(targetBlock);
                    if (targetItem != null) {
                        TextView tvContent = targetItem.findViewById(R.id.tv_item_chapter_content);
                        if (tvContent != null && tvContent.getLayout() != null) {
                            CharSequence text = tvContent.getText();
                            int safeOffset = (int) Math.max(0, Math.min(finalIntraBlockOffset, text.length()));
                            int line = tvContent.getLayout().getLineForOffset(safeOffset);
                            int lineTop = tvContent.getLayout().getLineTop(line);
                            int desiredOffset = -padTop - (tvContent.getTop() + lineTop);
                            layoutManager.scrollToPositionWithOffset(targetBlock, desiredOffset);
                        }
                    }
                });
            }
        };

        recyclerView.post(jumpRunnable);
        recyclerView.postDelayed(jumpRunnable, 250);
    }

    public void onProgressDragStarted() {
        isUserDraggingSeekBar = true;
        dragChapterIndex = currentChapterIndex;
        if (pagedController != null) {
            pagedController.onProgressDragStarted();
        }
    }

    public void onProgressDragStopped() {
        isUserDraggingSeekBar = false;
        dragChapterIndex = -1;
        if (pagedController != null) {
            pagedController.onProgressDragStopped();
        }
    }

    public void seekToChapterProgress(int percent, int topOffset) {
        if (document == null || renderEngine == null || document.getChapterCount() == 0) return;
        if (isHorizontalPaged()) {
            pagedController.seekToChapterProgress(percent);
            return;
        }
        int targetChapterIndex = (dragChapterIndex >= 0) ? dragChapterIndex : currentChapterIndex;
        targetChapterIndex = Math.max(0, Math.min(targetChapterIndex, document.getChapterCount() - 1));
        Chapter chapter = document.getChapter(targetChapterIndex);
        if (chapter == null) return;

        if (percent <= 0) {
            scrollToChapter(targetChapterIndex, 0);
            return;
        }

        long startOffset = chapter.getStartIndexOnContent();
        long endOffset = chapter.getEndIndexOnContent();
        long length = chapter.getContentLength();

        long targetOffset = startOffset;
        if (length > 0) {
            if (percent >= 100) {
                targetOffset = Math.max(startOffset, endOffset - 1);
            } else {
                targetOffset = startOffset + (long) Math.round((length * (double) percent) / 100.0);
                targetOffset = Math.max(startOffset, Math.min(targetOffset, endOffset - 1));
            }
        }

        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            List<Ao3Node> nodes = ao3Engine.getDisplayNodes();
            boolean inRange = false;
            if (nodes != null && !nodes.isEmpty()) {
                long minOffset = nodes.get(0).getStartOffset();
                long maxOffset = nodes.get(nodes.size() - 1).getEndOffset();
                inRange = (targetOffset >= minOffset && targetOffset <= maxOffset);
            }
            if (!inRange) {
                ao3Engine.initDisplay(targetOffset);
            }
            int targetPos = ao3Engine.findPositionByOffset(targetOffset);
            recyclerView.stopScroll();

            long nodeStart = ao3Engine.getOffsetForPosition(targetPos);
            long nodeEnd = ao3Engine.getEndOffsetForPosition(targetPos);
            if (targetPos + 1 < ao3Engine.getItemCount()) {
                long nextStart = ao3Engine.getOffsetForPosition(targetPos + 1);
                if (nextStart > nodeStart) {
                    nodeEnd = Math.max(nodeEnd, nextStart);
                }
            }

            float fraction = 0f;
            if (nodeEnd > nodeStart) {
                fraction = Math.max(0f, Math.min(1.0f, (float) (targetOffset - nodeStart) / (nodeEnd - nodeStart)));
            }

            if (fraction == 0f) {
                layoutManager.scrollToPositionWithOffset(targetPos, topOffset);
                return;
            }

            View targetItem = layoutManager.findViewByPosition(targetPos);
            if (targetItem != null && targetItem.getHeight() > 0) {
                TextView tv = targetItem.findViewById(R.id.tv_item_chapter_content);
                if (tv == null) tv = targetItem.findViewById(R.id.tv_paragraph_source);
                if (tv == null || tv.getVisibility() != View.VISIBLE) tv = targetItem.findViewById(R.id.tv_paragraph_target);

                if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getLayout() != null) {
                    long intraOffset = targetOffset - nodeStart;
                    CharSequence text = tv.getText();
                    int safeOffset = (int) Math.max(0, Math.min(intraOffset, text.length()));
                    int line = tv.getLayout().getLineForOffset(safeOffset);
                    int lineTop = tv.getLayout().getLineTop(line);
                    int desiredOffset = topOffset - (tv.getTop() + lineTop);
                    layoutManager.scrollToPositionWithOffset(targetPos, desiredOffset);
                    return;
                }

                int desiredOffset = topOffset - (int) (fraction * targetItem.getHeight());
                layoutManager.scrollToPositionWithOffset(targetPos, desiredOffset);
                return;
            }

            layoutManager.scrollToPositionWithOffset(targetPos, topOffset);
            final float finalFraction = fraction;
            final int finalTargetPos = targetPos;
            final long finalNodeStart = nodeStart;
            final long finalTargetOffset = targetOffset;
            if (pendingSeekRunnable != null) {
                recyclerView.removeCallbacks(pendingSeekRunnable);
            }
            pendingSeekRunnable = () -> {
                View item = layoutManager.findViewByPosition(finalTargetPos);
                if (item != null && item.getHeight() > 0) {
                    TextView tv = item.findViewById(R.id.tv_item_chapter_content);
                    if (tv == null) tv = item.findViewById(R.id.tv_paragraph_source);
                    if (tv == null || tv.getVisibility() != View.VISIBLE) tv = item.findViewById(R.id.tv_paragraph_target);

                    if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getLayout() != null) {
                        long intraOffset = finalTargetOffset - finalNodeStart;
                        CharSequence text = tv.getText();
                        int safeOffset = (int) Math.max(0, Math.min(intraOffset, text.length()));
                        int line = tv.getLayout().getLineForOffset(safeOffset);
                        int lineTop = tv.getLayout().getLineTop(line);
                        int desiredOffset = topOffset - (tv.getTop() + lineTop);
                        layoutManager.scrollToPositionWithOffset(finalTargetPos, desiredOffset);
                        return;
                    }

                    int desiredOffset = topOffset - (int) (finalFraction * item.getHeight());
                    layoutManager.scrollToPositionWithOffset(finalTargetPos, desiredOffset);
                }
            };
            recyclerView.post(pendingSeekRunnable);
            return;
        }

        final List<ReaderBlock> blocks = renderEngine.getBlocks();
        if (blocks == null || blocks.isEmpty()) return;
        final int targetBlock = Document.findBlockIndexByOffset(blocks, targetOffset);
        if (targetBlock < 0 || targetBlock >= blocks.size()) return;

        ReaderBlock block = blocks.get(targetBlock);
        final long blockStart = block.getStartOffset();
        final long blockEnd = block.getEndOffset();
        final long intraBlockOffset = Math.max(0, targetOffset - blockStart);

        recyclerView.stopScroll();
        View currentFocus = recyclerView.findFocus();
        if (currentFocus != null) {
            currentFocus.clearFocus();
        }

        if (intraBlockOffset == 0) {
            layoutManager.scrollToPositionWithOffset(targetBlock, topOffset);
            return;
        }

        View targetItem = layoutManager.findViewByPosition(targetBlock);
        if (targetItem != null && targetItem.getHeight() > 0) {
            TextView tvContent = targetItem.findViewById(R.id.tv_item_chapter_content);
            if (tvContent != null && tvContent.getLayout() != null) {
                CharSequence text = tvContent.getText();
                int safeOffset = (int) Math.max(0, Math.min(intraBlockOffset, text.length()));
                int line = tvContent.getLayout().getLineForOffset(safeOffset);
                int lineTop = tvContent.getLayout().getLineTop(line);
                int desiredOffset = topOffset - (tvContent.getTop() + lineTop);
                layoutManager.scrollToPositionWithOffset(targetBlock, desiredOffset);
                return;
            }
            float fraction = (blockEnd > blockStart) ? (float) intraBlockOffset / (blockEnd - blockStart) : 0f;
            int desiredOffset = topOffset - (int) (fraction * targetItem.getHeight());
            layoutManager.scrollToPositionWithOffset(targetBlock, desiredOffset);
            return;
        }

        layoutManager.scrollToPositionWithOffset(targetBlock, topOffset);
        if (pendingSeekRunnable != null) {
            recyclerView.removeCallbacks(pendingSeekRunnable);
        }
        pendingSeekRunnable = () -> {
            View item = layoutManager.findViewByPosition(targetBlock);
            if (item != null && item.getHeight() > 0) {
                TextView tv = item.findViewById(R.id.tv_item_chapter_content);
                if (tv != null && tv.getLayout() != null) {
                    CharSequence text = tv.getText();
                    int safeOffset = (int) Math.max(0, Math.min(intraBlockOffset, text.length()));
                    int line = tv.getLayout().getLineForOffset(safeOffset);
                    int lineTop = tv.getLayout().getLineTop(line);
                    int desiredOffset = topOffset - (tv.getTop() + lineTop);
                    layoutManager.scrollToPositionWithOffset(targetBlock, desiredOffset);
                    return;
                }
                float fraction = (blockEnd > blockStart) ? (float) intraBlockOffset / (blockEnd - blockStart) : 0f;
                int desiredOffset = topOffset - (int) (fraction * item.getHeight());
                layoutManager.scrollToPositionWithOffset(targetBlock, desiredOffset);
            }
        };
        recyclerView.post(pendingSeekRunnable);
    }

    public void scrollPageDown() {
        if (isHorizontalPaged()) {
            pagedController.turnToNextPage();
            return;
        }
        if (recyclerView != null) {
            int distance = (int) (recyclerView.getHeight() * 0.85f);
            if (distance <= 0) distance = 800;
            recyclerView.smoothScrollBy(0, distance);
        }
    }

    public void scrollPageUp() {
        if (isHorizontalPaged()) {
            pagedController.turnToPreviousPage();
            return;
        }
        if (recyclerView != null) {
            int distance = (int) (recyclerView.getHeight() * 0.85f);
            if (distance <= 0) distance = 800;
            recyclerView.smoothScrollBy(0, -distance);
        }
    }

    public void setLoading(boolean loading) {
        if (loadingProgress != null) {
            loadingProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        }
    }

    public void refreshSettings(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        setContext(settingsManager, settingCtx);
        applySettings();
    }

    public void applySettings() {
        if (settingsManager == null) {
            settingsManager = AppServices.getSettingManager();
        }
        PageAnimation desiredAnim = resolveConfiguredPageAnimation();
        boolean wasPaged = currentPageAnimation.isHorizontalPaged();
        boolean nowPaged = (pagedController != null) && desiredAnim.isHorizontalPaged();

        ReaderPageAnchor switchAnchor = null;
        long switchGlobalOffset = 0L;
        if (wasPaged && !nowPaged && pagedController != null) {
            switchAnchor = pagedController.captureAnchor();
            switchGlobalOffset = pagedController.getCurrentGlobalOffset();
        } else if (!wasPaged && nowPaged) {
            switchAnchor = capturePageAnchorFromScroll();
        }

        if (renderEngine != null) {
            renderEngine.setSettings(settingsManager, settingCtx);
        }
        if (documentWrapper != null && settingsManager != null) {
            documentWrapper.setIncludePrevTranslation(settingsManager.get(SettingKey.TRANS_PARA_INCLUDE_PREV, Boolean.class, settingCtx, true));
            documentWrapper.setHistoryLimit(settingsManager.get(SettingKey.TRANS_PARA_PREV_LIMIT, Integer.class, settingCtx, 50));
        }

        currentPageAnimation = desiredAnim;
        if (pagedController == null) {
            return;
        }

        if (!wasPaged && nowPaged) {
            if (recyclerView != null) {
                recyclerView.stopScroll();
                recyclerView.setVisibility(View.GONE);
            }
            pagedController.setActive(true, desiredAnim);
            pagedController.restoreFromAnchor(switchAnchor);
        } else if (wasPaged && !nowPaged) {
            pagedController.setActive(false, PageAnimation.SCROLL);
            if (recyclerView != null) {
                recyclerView.setVisibility(View.VISIBLE);
            }
            if (renderEngine != null) {
                renderEngine.notifyDataSetChanged();
            }
            if (switchAnchor != null && renderEngine instanceof Ao3RenderEngine) {
                ((Ao3RenderEngine) renderEngine).initDisplayByChapter(switchAnchor.primaryIndex, switchAnchor.secondaryIndex);
            }
            if (switchGlobalOffset > 0L) {
                int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
                scrollVerticalToGlobalOffset(switchGlobalOffset, -padTop);
            } else if (switchAnchor != null && layoutManager != null && renderEngine instanceof Ao3RenderEngine) {
                int pos = ((Ao3RenderEngine) renderEngine).findNodePosition(switchAnchor.primaryIndex, switchAnchor.secondaryIndex);
                int padTop = (recyclerView != null) ? recyclerView.getPaddingTop() : 0;
                layoutManager.scrollToPositionWithOffset(Math.max(0, pos), -padTop);
            }
        } else if (nowPaged) {
            pagedController.setActive(true, desiredAnim);
            pagedController.applySettings();
        }
    }

    public void applyTheme(ReaderThemePalette palette,
                           boolean hasBackgroundImage,
                           @Nullable android.graphics.Bitmap backgroundBitmap,
                           int backgroundOverlayColor) {
        if (palette == null) return;
        if (recyclerView != null) {
            recyclerView.setBackgroundColor(hasBackgroundImage ? Color.TRANSPARENT : palette.paperBase);
        }
        if (pagedController != null) {
            pagedController.applyTheme(palette, hasBackgroundImage, backgroundBitmap, backgroundOverlayColor);
        }
    }

    public void setContentVerticalPadding(int padTop, int padBottom) {
        if (recyclerView != null) {
            recyclerView.setPadding(recyclerView.getPaddingLeft(), padTop, recyclerView.getPaddingRight(), padBottom);
        }
        if (pagedController != null) {
            pagedController.setContentVerticalPadding(padTop, padBottom);
        }
    }

    public void setBlocks(List<ReaderBlock> blocks) {
        if (renderEngine != null) {
            renderEngine.setBlocks(blocks);
        }
        if (isHorizontalPaged()) {
            pagedController.applySettings();
        }
    }

    public void notifyNodeChanged(Ao3Node node) {
        if (renderEngine != null) {
            renderEngine.notifyNodeChanged(node);
        }
        if (isHorizontalPaged() && !(renderEngine instanceof Ao3RenderEngine) && node != null) {
            pagedController.refreshMutatedNodes(java.util.Collections.singleton(node));
        }
    }

    public void clearAllErrors() {
        if (renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).clearAllErrors();
        } else if (renderEngine != null) {
            renderEngine.notifyDataSetChanged();
        }
        if (isHorizontalPaged()) {
            pagedController.applySettings();
        }
    }

    public void clearTranslations() {
        if (renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).clearTranslations();
        } else if (renderEngine != null) {
            renderEngine.notifyDataSetChanged();
        }
        if (isHorizontalPaged()) {
            pagedController.applySettings();
        }
    }

    public void resetTranslationsForLanguageChange() {
        if (renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).resetTranslationsForLanguageChange();
        } else if (renderEngine != null) {
            renderEngine.notifyDataSetChanged();
        }
        if (isHorizontalPaged()) {
            pagedController.applySettings();
        }
    }

    public ReaderAnchorModel captureAnchor() {
        if (isHorizontalPaged()) {
            ReaderPageAnchor pageAnchor = pagedController.captureAnchor();
            this.lastCapturedPagedAnchor = pageAnchor;
            if (pageAnchor == null) {
                return ReaderAnchorModel.invalid();
            }
            int posOrBlock = pageAnchor.primaryIndex;
            if (renderEngine instanceof Ao3RenderEngine) {
                posOrBlock = Math.max(0, ((Ao3RenderEngine) renderEngine).findNodePosition(
                        pageAnchor.primaryIndex, pageAnchor.secondaryIndex));
            }
            return new ReaderAnchorModel(posOrBlock, pageAnchor.secondaryIndex, 0, pageAnchor.charOffset, 0, true);
        }
        return anchorStabilizer.captureAnchor(recyclerView, renderEngine, layoutManager);
    }

    public void restoreAnchor(ReaderAnchorModel anchor, Runnable onComplete) {
        if (isHorizontalPaged()) {
            ReaderPageAnchor target = lastCapturedPagedAnchor;
            lastCapturedPagedAnchor = null;
            if (target == null && anchor != null && anchor.isValid()) {
                target = convertScrollAnchorToPageAnchor(anchor);
            }
            pagedController.restoreFromAnchor(target);
            if (onComplete != null && viewPager != null) {
                viewPager.post(onComplete);
            }
            return;
        }
        anchorStabilizer.restoreAnchorAfterModeToggle(recyclerView, renderEngine, layoutManager, anchor, onComplete);
    }

    public void notifyDataSetChanged() {
        if (isHorizontalPaged()) {
            if (renderEngine != null && !(renderEngine instanceof Ao3RenderEngine)) {
                renderEngine.notifyDataSetChanged();
            }
            pagedController.applySettings();
            return;
        }
        if (recyclerView != null && recyclerView.isComputingLayout()) {
            recyclerView.post(() -> {
                if (renderEngine != null) {
                    renderEngine.notifyDataSetChanged();
                }
            });
        } else if (renderEngine != null) {
            renderEngine.notifyDataSetChanged();
        }
    }

    public ReadingProgress computeReadingProgress(String uriStr, String title) {
        if (isHorizontalPaged()) {
            return pagedController.computeReadingProgress(uriStr);
        }
        if (document == null || layoutManager == null || renderEngine == null || recyclerView == null) return null;

        ReaderAnchorModel anchor = captureAnchor();
        if (anchor == null || !anchor.isValid()) {
            return null;
        }

        long totalLength = document.getSourceLength();

        // 检查是否已滚动到全文最终末尾 (物理上无法再向下滚动，且展示内容已触达全书最后一章的末项)
        boolean isAtEnd = false;
        if (!recyclerView.canScrollVertically(1)) {
            int lastVisiblePos = layoutManager.findLastVisibleItemPosition();
            if (renderEngine instanceof Ao3RenderEngine) {
                Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
                boolean isLastChapter = (ao3Engine.getAo3WorkModel() != null
                        && ao3Engine.getLoadedEndChapter() >= ao3Engine.getAo3WorkModel().getChapterCount() - 1);
                boolean isLastNode = (lastVisiblePos >= 0 && lastVisiblePos >= ao3Engine.getItemCount() - 1);
                isAtEnd = isLastChapter && isLastNode;
            } else {
                int totalItems = renderEngine.getItemCount();
                isAtEnd = (lastVisiblePos >= 0 && lastVisiblePos >= totalItems - 1);
            }
        }

        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            int pos = anchor.getChapterIndex();
            Ao3Node node = ao3Engine.getNode(pos);
            if (node == null) return null;

            int chapterIndex = node.getChapterIndex();
            int nodeIndex = node.getNodeIndex();
            int offsetY = anchor.getItemOffsetY();

            long charOffset = node.getStartOffset();
            int percent = isAtEnd ? 100 : (totalLength > 0 ? (int) Math.min(100, Math.max(0, (charOffset * 100L) / totalLength)) : 0);

            return new ReadingProgress(uriStr, chapterIndex, nodeIndex, offsetY, percent, totalLength, System.currentTimeMillis());
        }

        List<ReaderBlock> blocks = renderEngine.getBlocks();
        int blockIndex = Math.max(0, Math.min(anchor.getChapterIndex(), (blocks != null && !blocks.isEmpty()) ? blocks.size() - 1 : 0));
        int offsetY = anchor.getItemOffsetY();

        long charOffset = 0;
        int chapterIndex = 0;
        if (blocks != null && blockIndex < blocks.size()) {
            ReaderBlock b = blocks.get(blockIndex);
            charOffset = b.getStartOffset();
            chapterIndex = document.findChapterIndexByOffset(charOffset);
        }
        int percent = isAtEnd ? 100 : (totalLength > 0 ? (int) Math.min(100, Math.max(0, (charOffset * 100L) / totalLength)) : 0);

        return new ReadingProgress(uriStr, chapterIndex, blockIndex, offsetY, percent, totalLength, System.currentTimeMillis());
    }

    public void updateCurrentChapter(int chapterIndex, String title) {
        this.currentChapterIndex = chapterIndex;
    }

    public int getCurrentChapterIndex() {
        return currentChapterIndex;
    }

    public RecyclerView getRecyclerView() {
        return recyclerView;
    }

    public LinearLayoutManager getLayoutManager() {
        return layoutManager;
    }

    public PlainTextRenderEngine getAdapter() {
        return renderEngine;
    }

    public ReaderChapterAdapter getChapterAdapter() {
        return (renderEngine instanceof ReaderChapterAdapter) ? (ReaderChapterAdapter) renderEngine : null;
    }

    public void setAo3WorkId(@androidx.annotation.Nullable String ao3WorkId) {
        if (renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).setAo3WorkId(ao3WorkId);
        }
    }

    public long getCurrentReadingOffset() {
        if (isHorizontalPaged()) {
            return pagedController.getCurrentGlobalOffset();
        }
        if (layoutManager != null && renderEngine != null) {
            int firstVis = layoutManager.findFirstVisibleItemPosition();
            if (firstVis >= 0 && firstVis < renderEngine.getItemCount()) {
                return renderEngine.getOffsetForPosition(firstVis);
            }
        }
        return 0L;
    }

    public void enqueueVisibleTranslation(@Nullable TranslationCoordinator coordinator) {
        if (coordinator == null || !coordinator.isTranslationActive()) {
            return;
        }
        if (isHorizontalPaged()) {
            pagedController.enqueueVisibleTranslation(coordinator);
            return;
        }
        if (recyclerView == null || layoutManager == null) {
            return;
        }
        if (layoutManager.getChildCount() == 0 || layoutManager.findFirstVisibleItemPosition() == RecyclerView.NO_POSITION) {
            return;
        }
        coordinator.checkAndEnqueueVisibleReader(
                recyclerView,
                layoutManager,
                renderEngine != null ? renderEngine.getItemCount() : 0
        );
    }

    public void refreshNodesIfVisible(@NonNull Set<Ao3Node> invalidatedNodes) {
        if (invalidatedNodes.isEmpty()) {
            return;
        }
        if (isHorizontalPaged()) {
            pagedController.refreshMutatedNodes(invalidatedNodes);
            return;
        }
        if (layoutManager == null || layoutManager.getChildCount() == 0) {
            return;
        }
        int firstVis = layoutManager.findFirstVisibleItemPosition();
        int lastVis = layoutManager.findLastVisibleItemPosition();
        if (firstVis == RecyclerView.NO_POSITION || lastVis == RecyclerView.NO_POSITION) {
            return;
        }
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            int count = ao3Engine.getItemCount();
            if (count <= 0) return;
            int visStart = Math.max(0, firstVis - 4);
            int visEnd = Math.min(count - 1, lastVis + 4);
            for (int pos = visStart; pos <= visEnd; pos++) {
                Ao3Node node = ao3Engine.getNode(pos);
                if (node != null && invalidatedNodes.contains(node)) {
                    ao3Engine.safeNotifyItemChanged(pos);
                }
            }
        } else if (renderEngine != null) {
            int count = renderEngine.getItemCount();
            if (count <= 0) return;
            int visStart = Math.max(0, firstVis - 2);
            int visEnd = Math.min(count - 1, lastVis + 2);
            for (Ao3Node node : invalidatedNodes) {
                int chapIdx = node.getChapterIndex();
                if (chapIdx >= visStart && chapIdx <= visEnd) {
                    renderEngine.notifyNodeChanged(node);
                }
            }
        }
    }

    public void ensureBlocksIfMissing(@Nullable Document doc) {
        boolean isAo3 = Ao3WorkDetector.isAo3Work(doc) || (renderEngine instanceof Ao3RenderEngine);
        if (isAo3 || doc == null || renderEngine == null || !renderEngine.getBlocks().isEmpty()) {
            return;
        }
        long curOffset = getCurrentReadingOffset();
        List<ReaderBlock> newBlocks = doc.generateBlocks(Document.DEFAULT_BLOCK_SIZE);
        setBlocks(newBlocks);
        if (!isHorizontalPaged() && layoutManager != null) {
            int newBlockIdx = Document.findBlockIndexByOffset(newBlocks, curOffset);
            layoutManager.scrollToPositionWithOffset(newBlockIdx, 0);
        }
    }

    public void postToContent(@NonNull Runnable runnable) {
        View target = isHorizontalPaged() ? viewPager : recyclerView;
        if (target != null) {
            target.removeCallbacks(runnable);
            target.post(runnable);
        }
    }

    public void removeFromContent(@NonNull Runnable runnable) {
        if (recyclerView != null) {
            recyclerView.removeCallbacks(runnable);
        }
        if (viewPager != null) {
            viewPager.removeCallbacks(runnable);
        }
    }

    @Nullable
    private ReaderPageAnchor capturePageAnchorFromScroll() {
        ReaderAnchorModel scrollAnchor = anchorStabilizer.captureAnchor(recyclerView, renderEngine, layoutManager);
        return convertScrollAnchorToPageAnchor(scrollAnchor);
    }

    @Nullable
    private ReaderPageAnchor convertScrollAnchorToPageAnchor(@Nullable ReaderAnchorModel scrollAnchor) {
        if (scrollAnchor == null || !scrollAnchor.isValid() || renderEngine == null) {
            return null;
        }
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
            Ao3Node node = ao3.getNode(scrollAnchor.getChapterIndex());
            if (node == null) return null;
            int intra = Math.max(0, scrollAnchor.getCharOffsetInChapter());
            int subPart = (intra > 0 && node instanceof Ao3ParagraphNode)
                    ? (renderEngine.isTranslationActive() ? ReaderPageAnchor.PART_TARGET : ReaderPageAnchor.PART_SOURCE)
                    : ReaderPageAnchor.PART_DEFAULT;
            return ReaderPageAnchor.forAo3Node(
                    node.getChapterIndex(),
                    node.getNodeIndex(),
                    subPart,
                    0,
                    intra,
                    node.getStartOffset() + intra
            );
        }
        List<ReaderBlock> blocks = renderEngine.getBlocks();
        if (blocks == null || blocks.isEmpty()) return null;
        int blockIdx = Math.max(0, Math.min(scrollAnchor.getChapterIndex(), blocks.size() - 1));
        ReaderBlock block = blocks.get(blockIdx);
        int intra = Math.max(0, scrollAnchor.getCharOffsetInChapter());
        int subPart = (intra > 0) ? ReaderPageAnchor.PART_PLAIN_BODY : ReaderPageAnchor.PART_DEFAULT;
        return ReaderPageAnchor.forPlainText(blockIdx, 0, subPart, intra, block.getStartOffset() + intra);
    }

    private void scrollVerticalToGlobalOffset(long targetOffset, int topOffset) {
        if (recyclerView == null || layoutManager == null || renderEngine == null) return;

        final int targetPos;
        final long startOffset;
        final long endOffset;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
            ao3.initDisplay(targetOffset);
            targetPos = ao3.findPositionByOffset(targetOffset);
            startOffset = ao3.getOffsetForPosition(targetPos);
            long eOff = ao3.getEndOffsetForPosition(targetPos);
            if (targetPos + 1 < ao3.getItemCount()) {
                long nextStart = ao3.getOffsetForPosition(targetPos + 1);
                if (nextStart > startOffset) {
                    eOff = Math.max(eOff, nextStart);
                }
            }
            endOffset = eOff;
        } else {
            List<ReaderBlock> blocks = renderEngine.getBlocks();
            if (blocks == null || blocks.isEmpty()) return;
            targetPos = Document.findBlockIndexByOffset(blocks, targetOffset);
            if (targetPos < 0 || targetPos >= blocks.size()) return;
            ReaderBlock block = blocks.get(targetPos);
            startOffset = block.getStartOffset();
            endOffset = block.getEndOffset();
        }

        final long intraOffset = Math.max(0L, targetOffset - startOffset);
        layoutManager.scrollToPositionWithOffset(targetPos, topOffset);
        if (intraOffset == 0L) {
            return;
        }
        if (pendingSeekRunnable != null) {
            recyclerView.removeCallbacks(pendingSeekRunnable);
        }
        pendingSeekRunnable = () -> {
            View item = layoutManager.findViewByPosition(targetPos);
            if (item != null && item.getHeight() > 0) {
                TextView tv = item.findViewById(R.id.tv_item_chapter_content);
                if (tv == null) tv = item.findViewById(R.id.tv_paragraph_source);
                if (tv == null || tv.getVisibility() != View.VISIBLE) tv = item.findViewById(R.id.tv_paragraph_target);
                if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getLayout() != null) {
                    CharSequence text = tv.getText();
                    int safeOffset = (int) Math.max(0, Math.min(intraOffset, text.length()));
                    int line = tv.getLayout().getLineForOffset(safeOffset);
                    int lineTop = tv.getLayout().getLineTop(line);
                    int desiredOffset = topOffset - (tv.getTop() + lineTop);
                    layoutManager.scrollToPositionWithOffset(targetPos, desiredOffset);
                    return;
                }
                float fraction = (endOffset > startOffset) ? (float) intraOffset / (endOffset - startOffset) : 0f;
                int desiredOffset = topOffset - (int) (fraction * item.getHeight());
                layoutManager.scrollToPositionWithOffset(targetPos, desiredOffset);
            }
        };
        recyclerView.post(pendingSeekRunnable);
    }
}
