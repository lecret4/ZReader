package io.github.lecret4.zreader.reader.paged;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.engine.Ao3RenderEngine;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.reader.helper.ReaderSelectionTracker;
import io.github.lecret4.zreader.settings.model.PageAnimation;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Controller driving horizontal page-turning via ViewPager2 and {@link ReaderPagePaginator}.
 * Manages SLIDE and COVER modes, tap-zone navigation, sliding chapter/block windows,
 * anchor-preserving reflows, and translation visibility scheduling.
 */
public final class ReaderPagedController {

    public interface HostCallback {
        void onReadingAreaClicked();
        boolean isOverlayOrDrawerOpen();
        void onProgressChanged(int percent, int chapterIndex, @Nullable String chapterTitle);
        void onPageSettled();
        void onUserPaged();
        void onContentLayoutCompleted();
    }

    private static final int TARGET_PLAIN_WINDOW_MIN_CHARS = 4000;
    private static final int MAX_PLAIN_WINDOW_BLOCKS = 5;
    private static final int PRELOAD_THRESHOLD_PAGES = 2;
    private static final long MUTATION_COALESCE_DELAY_MS = 40L;

    private final Context context;
    private final ViewPager2 viewPager;
    @Nullable
    private final RecyclerView pagerRecyclerView;
    private final HostCallback hostCallback;

    private ReaderPagedAdapter adapter;
    private PageAnimation pageAnimation = PageAnimation.SLIDE;
    private int padTopPx = 0;
    private int padBottomPx = 0;
    private int pagePaperColor = 0xFFF5EFE2;
    @Nullable
    private Bitmap pageBgBitmap = null;
    private int pageBgOverlayColor = Color.TRANSPARENT;
    private int lastLayoutWidth = 0;
    private int lastLayoutHeight = 0;
    private int scrollState = ViewPager2.SCROLL_STATE_IDLE;
    private float lastTouchX = -1f;
    private boolean isActive = false;

    @Nullable
    private Document document;
    @Nullable
    private PlainTextRenderEngine renderEngine;
    @Nullable
    private TranslationCoordinator translationCoordinator;

    private int currentChapterIndex = 0;
    private int dragChapterIndex = -1;
    private boolean isUserDraggingSeekBar = false;

    // PlainText sliding block window [loadedStartBlock .. loadedEndBlock]
    private int loadedStartBlock = 0;
    private int loadedEndBlock = -1;

    @Nullable
    private ReaderPageAnchor pendingAnchor = null;
    private boolean hasPendingFullRepaginate = false;
    private boolean hasPendingMutationReflow = false;
    private final Set<Ao3Node> pendingMutatedNodes = new HashSet<>();

    private final Runnable preloadCheckRunnable = this::performBoundaryPreloadIfNeeded;
    private final Runnable coalescedMutationRunnable = this::flushMutatedNodes;

    private final PlainTextRenderEngine.OnChapterActionListener pagedActionListener =
            new PlainTextRenderEngine.OnChapterActionListener() {
                @Override
                public void onItemClick() {
                    handlePageTap();
                }

                @Override
                public void onTranslateSelection(int blockIndex, String selectedSnippet) {
                    PlainTextRenderEngine.OnChapterActionListener base =
                            (renderEngine != null) ? renderEngine.getActionListener() : null;
                    if (base != null) {
                        base.onTranslateSelection(blockIndex, selectedSnippet);
                    }
                }

                @Override
                public void onRetryTranslation(@NonNull Ao3Node node) {
                    PlainTextRenderEngine.OnChapterActionListener base =
                            (renderEngine != null) ? renderEngine.getActionListener() : null;
                    if (base != null) {
                        base.onRetryTranslation(node);
                    }
                }
            };

    private final Ao3RenderEngine.OnExternalMutationListener ao3ExternalMutationListener =
            new Ao3RenderEngine.OnExternalMutationListener() {
                @Override
                public void onNodeChanged(@NonNull Ao3Node node, int position) {
                    if (!isActive) return;
                    synchronized (pendingMutatedNodes) {
                        pendingMutatedNodes.add(node);
                    }
                    viewPager.removeCallbacks(coalescedMutationRunnable);
                    viewPager.postDelayed(coalescedMutationRunnable, MUTATION_COALESCE_DELAY_MS);
                }

                @Override
                public void onDataSetChanged() {
                    if (!isActive) return;
                    requestFullRepaginate(captureAnchor());
                }
            };

    public ReaderPagedController(@NonNull ViewPager2 viewPager, @NonNull HostCallback hostCallback) {
        this.context = viewPager.getContext();
        this.viewPager = viewPager;
        this.hostCallback = hostCallback;

        View child0 = viewPager.getChildAt(0);
        this.pagerRecyclerView = (child0 instanceof RecyclerView) ? (RecyclerView) child0 : null;
        if (this.pagerRecyclerView != null) {
            this.pagerRecyclerView.setItemAnimator(null);
            this.pagerRecyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            this.pagerRecyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
                @Override
                public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN
                            || e.getActionMasked() == MotionEvent.ACTION_UP) {
                        lastTouchX = e.getX();
                    }
                    return false;
                }
            });
        }

        this.viewPager.setOffscreenPageLimit(1);
        this.viewPager.setOrientation(ViewPager2.ORIENTATION_HORIZONTAL);
        this.viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (!isActive) return;
                updateProgressFromCurrentPage();
                viewPager.removeCallbacks(preloadCheckRunnable);
                viewPager.post(preloadCheckRunnable);
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                scrollState = state;
                if (!isActive) return;
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    if (hostCallback != null) hostCallback.onUserPaged();
                } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    if (hasPendingFullRepaginate) {
                        ReaderPageAnchor anchor = (pendingAnchor != null) ? pendingAnchor : captureAnchor();
                        hasPendingFullRepaginate = false;
                        pendingAnchor = null;
                        rebuildAllPages(anchor);
                    } else if (hasPendingMutationReflow) {
                        hasPendingMutationReflow = false;
                        flushMutatedNodes();
                    }
                    viewPager.removeCallbacks(preloadCheckRunnable);
                    viewPager.post(preloadCheckRunnable);
                    if (hostCallback != null) hostCallback.onPageSettled();
                }
            }
        });

        this.viewPager.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!isActive) return;
            int w = right - left;
            int h = bottom - top;
            if (w <= 0 || h <= 0) return;
            if (w != lastLayoutWidth || h != lastLayoutHeight) {
                lastLayoutWidth = w;
                lastLayoutHeight = h;
                ReaderPageAnchor anchor = (pendingAnchor != null) ? pendingAnchor : captureAnchor();
                pendingAnchor = null;
                hasPendingFullRepaginate = false;
                rebuildAllPages(anchor);
            } else if (hasPendingFullRepaginate && scrollState == ViewPager2.SCROLL_STATE_IDLE) {
                ReaderPageAnchor anchor = (pendingAnchor != null) ? pendingAnchor : captureAnchor();
                pendingAnchor = null;
                hasPendingFullRepaginate = false;
                rebuildAllPages(anchor);
            }
        });
    }

    public void bind(@Nullable Document doc,
                     @Nullable PlainTextRenderEngine engine,
                     @Nullable TranslationCoordinator coordinator) {
        detachEngineHost();
        this.document = doc;
        this.renderEngine = engine;
        this.translationCoordinator = coordinator;
        this.loadedStartBlock = 0;
        this.loadedEndBlock = -1;
        this.pendingAnchor = null;
        this.hasPendingFullRepaginate = false;
        this.hasPendingMutationReflow = false;
        synchronized (pendingMutatedNodes) {
            pendingMutatedNodes.clear();
        }
        ensureAdapter();
        if (isActive && renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).attachExternalHost(viewPager, ao3ExternalMutationListener);
        }
    }

    public void setActive(boolean active, @NonNull PageAnimation animation) {
        boolean modeChanged = (this.pageAnimation != animation);
        this.pageAnimation = animation;
        if (active && !this.isActive) {
            this.isActive = true;
            this.scrollState = ViewPager2.SCROLL_STATE_IDLE;
            ensureAdapter();
            if (renderEngine instanceof Ao3RenderEngine) {
                ((Ao3RenderEngine) renderEngine).attachExternalHost(viewPager, ao3ExternalMutationListener);
            }
            applyPageTransformer(animation);
            syncAdapterPageSurface();
            viewPager.setVisibility(View.VISIBLE);
        } else if (!active && this.isActive) {
            this.isActive = false;
            clearPendingCallbacks();
            detachEngineHost();
            viewPager.setPageTransformer(null);
            viewPager.setVisibility(View.GONE);
        } else if (active && modeChanged) {
            applyPageTransformer(animation);
            syncAdapterPageSurface();
        }
    }

    public boolean isActive() {
        return isActive;
    }

    public void setContentVerticalPadding(int padTopPx, int padBottomPx) {
        if (this.padTopPx == padTopPx && this.padBottomPx == padBottomPx) return;
        ReaderPageAnchor anchor = isActive ? captureAnchor() : null;
        this.padTopPx = padTopPx;
        this.padBottomPx = padBottomPx;
        if (isActive && renderEngine != null) {
            requestFullRepaginate(anchor);
        }
    }

    public void applySettings() {
        ensureAdapter();
        if (!isActive || renderEngine == null) return;
        requestFullRepaginate(captureAnchor());
    }

    public void applyTheme(@Nullable ReaderThemePalette palette,
                           boolean hasBackgroundImage,
                           @Nullable Bitmap backgroundBitmap,
                           int backgroundOverlayColor) {
        if (palette == null) return;
        this.pagePaperColor = palette.paperBase;
        this.pageBgBitmap = hasBackgroundImage ? backgroundBitmap : null;
        this.pageBgOverlayColor = hasBackgroundImage ? backgroundOverlayColor : Color.TRANSPARENT;
        viewPager.setBackgroundColor(hasBackgroundImage ? Color.TRANSPARENT : palette.paperBase);
        syncAdapterPageSurface();
    }

    private void syncAdapterPageSurface() {
        if (adapter == null) return;
        boolean opaqueSurface = (pageAnimation == PageAnimation.COVER);
        adapter.updatePageSurface(opaqueSurface, pagePaperColor, pageBgBitmap, pageBgOverlayColor);
        if (pagerRecyclerView != null) {
            for (int i = 0; i < pagerRecyclerView.getChildCount(); i++) {
                View child = pagerRecyclerView.getChildAt(i);
                if (child != null) {
                    adapter.applyPageSurfaceToView(child);
                }
            }
        }
    }

    public void clearPendingCallbacks() {
        viewPager.removeCallbacks(preloadCheckRunnable);
        viewPager.removeCallbacks(coalescedMutationRunnable);
    }

    private void detachEngineHost() {
        if (renderEngine instanceof Ao3RenderEngine) {
            ((Ao3RenderEngine) renderEngine).detachExternalHost();
        }
    }

    private void applyPageTransformer(@NonNull PageAnimation animation) {
        if (animation == PageAnimation.COVER) {
            float density = context.getResources().getDisplayMetrics().density;
            viewPager.setPageTransformer(new CoverPageTransformer(density));
        } else {
            viewPager.setPageTransformer(null);
            resetVisibleItemTransforms();
        }
    }

    private void resetVisibleItemTransforms() {
        if (pagerRecyclerView == null) return;
        for (int i = 0; i < pagerRecyclerView.getChildCount(); i++) {
            View child = pagerRecyclerView.getChildAt(i);
            if (child != null) {
                child.setAlpha(1f);
                child.setTranslationX(0f);
                child.setTranslationZ(0f);
            }
        }
    }

    private void ensureAdapter() {
        if (renderEngine == null) return;
        Ao3TypographyStyler styler = getEffectiveStyler();
        boolean transActive = renderEngine.isTranslationActive();
        if (adapter == null) {
            adapter = new ReaderPagedAdapter(styler, pagedActionListener, transActive);
            adapter.setInlineRelayoutListener(() -> {
                if (isActive) {
                    requestFullRepaginate(captureAnchor());
                }
            });
            viewPager.setAdapter(adapter);
        }
        adapter.updateConfig(styler, pagedActionListener, transActive, padTopPx, padBottomPx);
        syncAdapterPageSurface();
    }

    @NonNull
    private Ao3TypographyStyler getEffectiveStyler() {
        if (renderEngine instanceof Ao3RenderEngine) {
            return ((Ao3RenderEngine) renderEngine).getOrCreateStyler(context.getResources());
        }
        return renderEngine.getOrCreateStyler(context.getResources());
    }

    @Nullable
    private ReaderPagePaginator createPaginator() {
        int w = viewPager.getWidth();
        int h = viewPager.getHeight();
        if (w <= 0) w = lastLayoutWidth;
        if (h <= 0) h = lastLayoutHeight;
        int contentH = h - padTopPx - padBottomPx;
        if (w <= 0 || contentH <= 0 || renderEngine == null) {
            return null;
        }
        Ao3TypographyStyler styler = getEffectiveStyler();
        boolean transActive = renderEngine.isTranslationActive();
        ensureAdapter();
        adapter.updateConfig(styler, pagedActionListener, transActive, padTopPx, padBottomPx);
        return new ReaderPagePaginator(context, w, contentH, styler, pagedActionListener, transActive);
    }

    // =========================================================================
    // Tap Zones & Volume Keys
    // =========================================================================

    private void handlePageTap() {
        if (hostCallback == null) return;
        if (hostCallback.isOverlayOrDrawerOpen()) {
            hostCallback.onReadingAreaClicked();
            return;
        }
        String selected = ReaderSelectionTracker.getInstance().getActiveSelectedText();
        if (selected != null && !selected.trim().isEmpty()) {
            hostCallback.onReadingAreaClicked();
            return;
        }
        int width = viewPager.getWidth();
        if (lastTouchX >= 0f && width > 0) {
            float ratio = lastTouchX / width;
            if (ratio < 0.28f) {
                turnToPreviousPage();
                return;
            }
            if (ratio > 0.72f) {
                turnToNextPage();
                return;
            }
        }
        hostCallback.onReadingAreaClicked();
    }

    public boolean turnToNextPage() {
        if (!isActive || adapter == null || adapter.getItemCount() == 0) return false;
        int cur = viewPager.getCurrentItem();
        if (cur + 1 < adapter.getItemCount()) {
            viewPager.setCurrentItem(cur + 1, true);
            return true;
        }
        return false;
    }

    public boolean turnToPreviousPage() {
        if (!isActive || adapter == null || adapter.getItemCount() == 0) return false;
        int cur = viewPager.getCurrentItem();
        if (cur > 0) {
            viewPager.setCurrentItem(cur - 1, true);
            return true;
        }
        return false;
    }

    // =========================================================================
    // Anchor Capture, Navigation & Progress
    // =========================================================================

    @Nullable
    public ReaderPage getCurrentPage() {
        if (adapter == null || adapter.getItemCount() == 0) return null;
        return adapter.getPage(viewPager.getCurrentItem());
    }

    @Nullable
    public ReaderPageAnchor captureAnchor() {
        ReaderPage page = getCurrentPage();
        if (page != null) {
            return page.startAnchor;
        }
        return pendingAnchor;
    }

    public long getCurrentGlobalOffset() {
        ReaderPage page = getCurrentPage();
        if (page != null) {
            return page.startGlobalOffset;
        }
        if (pendingAnchor != null) {
            return pendingAnchor.globalCharOffset;
        }
        return 0L;
    }

    public void restoreFromAnchor(@Nullable ReaderPageAnchor anchor) {
        if (!isActive) {
            pendingAnchor = anchor;
            return;
        }
        requestFullRepaginate(anchor);
    }

    public void restoreProgress(@Nullable ReadingProgress progress, @Nullable List<ReaderBlock> blocks) {
        if (progress == null || document == null || renderEngine == null) return;

        ReaderPageAnchor anchor;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            int chIdx = Math.max(0, progress.getChapterIndex());
            int nodeIdx = Math.max(0, progress.getNodeIndex());
            ao3Engine.initDisplayByChapter(chIdx, nodeIdx);
            int pos = ao3Engine.findNodePosition(chIdx, nodeIdx);
            Ao3Node node = ao3Engine.getNode(pos);
            long baseOffset = (node != null) ? node.getStartOffset() : 0L;
            int intraOffset = (progress.getCharOffset() > baseOffset)
                    ? (int) Math.min(Integer.MAX_VALUE, progress.getCharOffset() - baseOffset)
                    : 0;
            long globalOffset = (progress.getCharOffset() > 0) ? progress.getCharOffset() : baseOffset;
            int subPart = (intraOffset > 0 && node instanceof Ao3ParagraphNode)
                    ? (ao3Engine.isTranslationActive() ? ReaderPageAnchor.PART_TARGET : ReaderPageAnchor.PART_SOURCE)
                    : ReaderPageAnchor.PART_DEFAULT;
            currentChapterIndex = chIdx;
            anchor = ReaderPageAnchor.forAo3Node(chIdx, nodeIdx, subPart, 0, intraOffset, globalOffset);
        } else {
            List<ReaderBlock> effectiveBlocks = (blocks != null && !blocks.isEmpty()) ? blocks : renderEngine.getBlocks();
            if (effectiveBlocks == null || effectiveBlocks.isEmpty()) return;
            int targetBlock = Math.max(0, Math.min(progress.getNodeIndex(), effectiveBlocks.size() - 1));
            ReaderBlock block = effectiveBlocks.get(targetBlock);
            long baseOffset = block.getStartOffset();
            long savedGlobal = progress.getCharOffset();
            int intraOffset = (savedGlobal >= baseOffset && savedGlobal < block.getEndOffset())
                    ? (int) (savedGlobal - baseOffset)
                    : 0;
            long effectiveGlobal = (intraOffset > 0) ? savedGlobal : baseOffset;
            currentChapterIndex = document.findChapterIndexByOffset(effectiveGlobal);
            int subPart = (intraOffset > 0) ? ReaderPageAnchor.PART_PLAIN_BODY : ReaderPageAnchor.PART_DEFAULT;
            anchor = ReaderPageAnchor.forPlainText(targetBlock, 0, subPart, intraOffset, effectiveGlobal);
        }

        requestFullRepaginate(anchor);
    }

    public void scrollToChapter(int chapterIndex) {
        if (document == null || renderEngine == null) return;
        Chapter chapter = document.getChapter(chapterIndex);
        if (chapter == null) return;
        currentChapterIndex = chapterIndex;

        ReaderPageAnchor anchor;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            ao3Engine.initDisplay(chapter.getStartIndexOnContent());
            int headerPos = ao3Engine.findChapterHeaderPosition(chapterIndex);
            Ao3Node node = ao3Engine.getNode(headerPos);
            int nodeIdx = (node != null) ? node.getNodeIndex() : 0;
            long globalOff = (node != null) ? node.getStartOffset() : chapter.getStartIndexOnContent();
            anchor = ReaderPageAnchor.forAo3Node(chapterIndex, nodeIdx, ReaderPageAnchor.PART_DEFAULT, 0, 0, globalOff);
        } else {
            List<ReaderBlock> blocks = renderEngine.getBlocks();
            if (blocks == null || blocks.isEmpty()) return;
            long chStart = chapter.getStartIndexOnContent();
            int targetBlock = Document.findBlockIndexByOffset(blocks, chStart);
            targetBlock = Math.max(0, Math.min(targetBlock, blocks.size() - 1));
            ReaderBlock b = blocks.get(targetBlock);
            int intra = (int) Math.max(0L, chStart - b.getStartOffset());
            int subPart = (intra > 0) ? ReaderPageAnchor.PART_PLAIN_BODY : ReaderPageAnchor.PART_DEFAULT;
            anchor = ReaderPageAnchor.forPlainText(targetBlock, 0, subPart, intra, chStart);
        }

        requestFullRepaginate(anchor);
    }

    public void onProgressDragStarted() {
        isUserDraggingSeekBar = true;
        dragChapterIndex = currentChapterIndex;
    }

    public void onProgressDragStopped() {
        isUserDraggingSeekBar = false;
        dragChapterIndex = -1;
    }

    public void seekToChapterProgress(int percent) {
        if (document == null || renderEngine == null || document.getChapterCount() == 0) return;
        int targetChapterIndex = (dragChapterIndex >= 0) ? dragChapterIndex : currentChapterIndex;
        targetChapterIndex = Math.max(0, Math.min(targetChapterIndex, document.getChapterCount() - 1));
        Chapter chapter = document.getChapter(targetChapterIndex);
        if (chapter == null) return;

        if (percent <= 0) {
            scrollToChapter(targetChapterIndex);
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

        ReaderPageAnchor anchor;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3Engine = (Ao3RenderEngine) renderEngine;
            List<Ao3Node> nodes = ao3Engine.getDisplayNodes();
            boolean inRange = nodes != null && !nodes.isEmpty()
                    && targetOffset >= nodes.get(0).getStartOffset()
                    && targetOffset <= nodes.get(nodes.size() - 1).getEndOffset();
            if (!inRange) {
                ao3Engine.initDisplay(targetOffset);
            }
            int pos = ao3Engine.findPositionByOffset(targetOffset);
            Ao3Node node = ao3Engine.getNode(pos);
            if (node == null) return;
            int intra = (int) Math.max(0L, targetOffset - node.getStartOffset());
            int subPart = (intra > 0 && node instanceof Ao3ParagraphNode)
                    ? ReaderPageAnchor.PART_SOURCE
                    : ReaderPageAnchor.PART_DEFAULT;
            anchor = ReaderPageAnchor.forAo3Node(node.getChapterIndex(), node.getNodeIndex(), subPart, 0, intra, targetOffset);
        } else {
            List<ReaderBlock> blocks = renderEngine.getBlocks();
            if (blocks == null || blocks.isEmpty()) return;
            int targetBlock = Document.findBlockIndexByOffset(blocks, targetOffset);
            targetBlock = Math.max(0, Math.min(targetBlock, blocks.size() - 1));
            ReaderBlock b = blocks.get(targetBlock);
            int intra = (int) Math.max(0L, targetOffset - b.getStartOffset());
            int subPart = (intra > 0) ? ReaderPageAnchor.PART_PLAIN_BODY : ReaderPageAnchor.PART_DEFAULT;
            anchor = ReaderPageAnchor.forPlainText(targetBlock, 0, subPart, intra, targetOffset);
        }

        // Fast-path: if target anchor already falls inside current paginated pages, flip directly!
        if (adapter != null && adapter.getItemCount() > 0 && isAnchorCoveredByCurrentWindow(anchor)) {
            int idx = findPageIndexForAnchor(adapter.getPages(), anchor);
            if (percent >= 100 && targetChapterIndex >= document.getChapterCount() - 1) {
                idx = Math.max(idx, adapter.getItemCount() - 1);
            }
            viewPager.setCurrentItem(idx, false);
            updateProgressFromCurrentPage();
            return;
        }

        requestFullRepaginate(anchor);
    }

    @Nullable
    public ReadingProgress computeReadingProgress(String uriStr) {
        if (document == null || renderEngine == null || adapter == null || adapter.getItemCount() == 0) {
            return null;
        }
        int curPos = viewPager.getCurrentItem();
        ReaderPage page = adapter.getPage(curPos);
        if (page == null) return null;

        long totalLength = document.getSourceLength();
        boolean isLastPage = (curPos >= adapter.getItemCount() - 1);
        boolean isAtEnd = false;
        if (isLastPage) {
            if (renderEngine instanceof Ao3RenderEngine) {
                Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
                Ao3WorkModel model = ao3.getAo3WorkModel();
                isAtEnd = model != null && ao3.getLoadedEndChapter() >= model.getChapterCount() - 1;
            } else {
                List<ReaderBlock> blocks = renderEngine.getBlocks();
                isAtEnd = blocks == null || loadedEndBlock >= blocks.size() - 1;
            }
        }

        long charOffset = page.startGlobalOffset;
        int chapterIndex;
        int nodeIndex;
        if (renderEngine instanceof Ao3RenderEngine) {
            chapterIndex = page.startAnchor.primaryIndex;
            nodeIndex = page.startAnchor.secondaryIndex;
        } else {
            chapterIndex = document.findChapterIndexByOffset(charOffset);
            nodeIndex = page.startAnchor.primaryIndex;
        }
        int percent = isAtEnd ? 100
                : (totalLength > 0 ? (int) Math.min(100, Math.max(0, (charOffset * 100L) / totalLength)) : 0);

        return new ReadingProgress(
                uriStr,
                chapterIndex,
                nodeIndex,
                0,
                percent,
                totalLength,
                charOffset,
                System.currentTimeMillis()
        );
    }

    public void enqueueVisibleTranslation(@Nullable TranslationCoordinator coordinator) {
        if (!isActive || coordinator == null || adapter == null || renderEngine == null) return;
        ReaderPage page = getCurrentPage();
        if (page == null) return;

        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
            int firstPos = page.firstAdapterPos;
            int lastPos = page.lastAdapterPos;
            // Re-resolve exact positions by start/last slice anchor in case preceding chapters were prepended
            if (!page.slices.isEmpty()) {
                ReaderPageAnchor firstA = page.slices.get(0).startAnchor;
                ReaderPageAnchor lastA = page.slices.get(page.slices.size() - 1).startAnchor;
                int resolvedFirst = ao3.findNodePosition(firstA.primaryIndex, firstA.secondaryIndex);
                int resolvedLast = ao3.findNodePosition(lastA.primaryIndex, lastA.secondaryIndex);
                if (resolvedFirst >= 0) firstPos = resolvedFirst;
                if (resolvedLast >= 0) lastPos = resolvedLast;
            }
            if (firstPos >= 0 && lastPos >= firstPos) {
                coordinator.checkAndEnqueueVisibleAo3Nodes(firstPos, lastPos, ao3);
            }
        } else if (renderEngine.isTranslationActive() && page.firstParaIndex >= 0) {
            List<ReaderBlock> blocks = renderEngine.getBlocks();
            int totalBlocks = blocks != null ? blocks.size() : 0;
            coordinator.enqueueViewportParagraphs(
                    page.firstAdapterPos,
                    page.firstParaIndex,
                    page.lastAdapterPos,
                    Math.max(page.firstParaIndex, page.lastParaIndex),
                    totalBlocks
            );
        }
    }

    public void refreshMutatedNodes(@Nullable Set<Ao3Node> nodes) {
        if (!isActive || nodes == null || nodes.isEmpty()) return;
        synchronized (pendingMutatedNodes) {
            pendingMutatedNodes.addAll(nodes);
        }
        viewPager.removeCallbacks(coalescedMutationRunnable);
        viewPager.post(coalescedMutationRunnable);
    }

    // =========================================================================
    // Pagination & Reflow Engine
    // =========================================================================

    private void requestFullRepaginate(@Nullable ReaderPageAnchor anchor) {
        if (!isActive || renderEngine == null) {
            this.pendingAnchor = anchor;
            return;
        }
        if (scrollState != ViewPager2.SCROLL_STATE_IDLE || createPaginator() == null) {
            this.pendingAnchor = anchor;
            this.hasPendingFullRepaginate = true;
            return;
        }
        this.pendingAnchor = null;
        this.hasPendingFullRepaginate = false;
        rebuildAllPages(anchor);
    }

    private void rebuildAllPages(@Nullable ReaderPageAnchor targetAnchor) {
        if (!isActive || renderEngine == null) return;
        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) {
            this.pendingAnchor = targetAnchor;
            this.hasPendingFullRepaginate = true;
            return;
        }

        List<ReaderPage> newPages;
        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
            if (targetAnchor != null && targetAnchor.isAo3) {
                if (targetAnchor.primaryIndex < ao3.getLoadedStartChapter()
                        || targetAnchor.primaryIndex > ao3.getLoadedEndChapter()) {
                    ao3.initDisplayByChapter(targetAnchor.primaryIndex, targetAnchor.secondaryIndex);
                }
            }
            List<Ao3Node> nodes = ao3.getDisplayNodes();
            newPages = (nodes != null && !nodes.isEmpty())
                    ? paginator.paginateAo3Nodes(nodes, 0, nodes.size() - 1, null, null)
                    : Collections.emptyList();
        } else {
            List<ReaderBlock> blocks = renderEngine.getBlocks();
            if (blocks == null || blocks.isEmpty()) {
                newPages = Collections.emptyList();
                loadedStartBlock = 0;
                loadedEndBlock = -1;
            } else {
                int focusBlock = (targetAnchor != null && !targetAnchor.isAo3)
                        ? Math.max(0, Math.min(targetAnchor.primaryIndex, blocks.size() - 1))
                        : 0;
                computePlainBlockWindow(blocks, focusBlock);
                newPages = paginator.paginatePlainText(
                        document,
                        blocks,
                        loadedStartBlock,
                        loadedEndBlock,
                        translationCoordinator,
                        null,
                        null
                );
            }
        }

        adapter.setPages(newPages);
        if (!newPages.isEmpty()) {
            int targetIdx = (targetAnchor != null) ? findPageIndexForAnchor(newPages, targetAnchor) : 0;
            viewPager.setCurrentItem(targetIdx, false);
        }
        updateProgressFromCurrentPage();
        enqueueVisibleTranslation(translationCoordinator);
        if (hostCallback != null) {
            hostCallback.onContentLayoutCompleted();
        }
    }

    private void computePlainBlockWindow(@NonNull List<ReaderBlock> blocks, int focusBlock) {
        int total = blocks.size();
        int start = Math.max(0, focusBlock - 1);
        int end = Math.min(total - 1, focusBlock + 1);
        int charCount = 0;
        for (int i = start; i <= end; i++) {
            ReaderBlock b = blocks.get(i);
            if (b != null) charCount += b.getLength();
        }
        while (charCount < TARGET_PLAIN_WINDOW_MIN_CHARS && (end - start + 1) < MAX_PLAIN_WINDOW_BLOCKS) {
            boolean expanded = false;
            if (start > 0) {
                start--;
                ReaderBlock b = blocks.get(start);
                if (b != null) charCount += b.getLength();
                expanded = true;
            }
            if (end < total - 1 && (end - start + 1) < MAX_PLAIN_WINDOW_BLOCKS) {
                end++;
                ReaderBlock b = blocks.get(end);
                if (b != null) charCount += b.getLength();
                expanded = true;
            }
            if (!expanded) break;
        }
        loadedStartBlock = start;
        loadedEndBlock = end;
    }

    private void flushMutatedNodes() {
        if (!isActive || renderEngine == null || adapter == null) return;
        if (scrollState != ViewPager2.SCROLL_STATE_IDLE) {
            hasPendingMutationReflow = true;
            return;
        }

        List<Ao3Node> batch;
        synchronized (pendingMutatedNodes) {
            if (pendingMutatedNodes.isEmpty()) return;
            batch = new ArrayList<>(pendingMutatedNodes);
            pendingMutatedNodes.clear();
        }

        if (!(renderEngine instanceof Ao3RenderEngine)) {
            requestFullRepaginate(captureAnchor());
            return;
        }

        Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
        List<Ao3Node> displayNodes = ao3.getDisplayNodes();
        if (displayNodes == null || displayNodes.isEmpty()) return;

        ReaderPage curPage = getCurrentPage();
        if (curPage == null) {
            rebuildAllPages(captureAnchor());
            return;
        }
        int curIdx = viewPager.getCurrentItem();
        ReaderPageAnchor curAnchor = curPage.startAnchor;

        boolean hasBeforeCurrent = false;
        boolean hasAtOrAfterCurrent = false;
        for (Ao3Node n : batch) {
            if (n == null) continue;
            int chCmp = Integer.compare(n.getChapterIndex(), curAnchor.primaryIndex);
            int nodeCmp = (chCmp != 0) ? chCmp : Integer.compare(n.getNodeIndex(), curAnchor.secondaryIndex);
            if (nodeCmp < 0) {
                hasBeforeCurrent = true;
            } else {
                hasAtOrAfterCurrent = true;
            }
        }

        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) {
            synchronized (pendingMutatedNodes) {
                pendingMutatedNodes.addAll(batch);
            }
            hasPendingMutationReflow = true;
            return;
        }

        List<ReaderPage> currentPages = adapter.getPages();
        if (hasBeforeCurrent && !hasAtOrAfterCurrent) {
            // Only earlier pages changed: keep currentPage..end untouched!
            int stopPos = ao3.findNodePosition(curAnchor.primaryIndex, curAnchor.secondaryIndex);
            if (stopPos < 0) stopPos = displayNodes.size() - 1;
            List<ReaderPage> newPrefix = paginator.paginateAo3Nodes(displayNodes, 0, stopPos, null, curAnchor);
            List<ReaderPage> combined = new ArrayList<>(newPrefix.size() + (currentPages.size() - curIdx));
            combined.addAll(newPrefix);
            combined.addAll(currentPages.subList(curIdx, currentPages.size()));
            adapter.setPages(combined);
            viewPager.setCurrentItem(newPrefix.size(), false);
            updateProgressFromCurrentPage();
            return;
        }

        if (hasAtOrAfterCurrent && !hasBeforeCurrent) {
            // Current page or later pages changed: keep 0..curIdx-1 untouched!
            int startPos = ao3.findNodePosition(curAnchor.primaryIndex, curAnchor.secondaryIndex);
            if (startPos < 0) startPos = 0;
            List<ReaderPage> newSuffix = paginator.paginateAo3Nodes(
                    displayNodes, startPos, displayNodes.size() - 1, curAnchor, null);
            List<ReaderPage> combined = new ArrayList<>(curIdx + newSuffix.size());
            combined.addAll(currentPages.subList(0, curIdx));
            combined.addAll(newSuffix);
            adapter.setPages(combined);
            viewPager.setCurrentItem(Math.min(curIdx, Math.max(0, combined.size() - 1)), false);
            updateProgressFromCurrentPage();
            enqueueVisibleTranslation(translationCoordinator);
            return;
        }

        // Mixed updates spanning both before and at/after curAnchor
        rebuildAllPages(curAnchor);
    }

    // =========================================================================
    // Sliding Window Boundary Preload
    // =========================================================================

    private void performBoundaryPreloadIfNeeded() {
        if (!isActive || renderEngine == null || adapter == null || scrollState != ViewPager2.SCROLL_STATE_IDLE) {
            return;
        }
        int totalPages = adapter.getItemCount();
        if (totalPages == 0) return;
        int curPos = viewPager.getCurrentItem();

        if (renderEngine instanceof Ao3RenderEngine) {
            Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
            Ao3WorkModel model = ao3.getAo3WorkModel();
            if (model == null) return;

            if (curPos <= PRELOAD_THRESHOLD_PAGES && ao3.getLoadedStartChapter() > 0) {
                prependPrevAo3Chapter(ao3);
                return;
            }
            if (curPos >= totalPages - 1 - PRELOAD_THRESHOLD_PAGES
                    && ao3.getLoadedEndChapter() < model.getChapterCount() - 1) {
                appendNextAo3Chapter(ao3);
            }
            return;
        }

        List<ReaderBlock> blocks = renderEngine.getBlocks();
        if (blocks == null || blocks.isEmpty()) return;
        if (curPos <= PRELOAD_THRESHOLD_PAGES && loadedStartBlock > 0) {
            prependPrevPlainBlock(blocks);
        } else if (curPos >= adapter.getItemCount() - 1 - PRELOAD_THRESHOLD_PAGES
                && loadedEndBlock < blocks.size() - 1) {
            appendNextPlainBlock(blocks);
        }
    }

    private void prependPrevAo3Chapter(@NonNull Ao3RenderEngine ao3) {
        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) return;
        List<Ao3Node> prevNodes = ao3.prependPrevChapterNodes();
        if (prevNodes.isEmpty()) return;

        List<ReaderPage> prevPages = paginator.paginateAo3Nodes(prevNodes, 0, prevNodes.size() - 1, null, null);
        if (prevPages.isEmpty()) return;

        int curPos = viewPager.getCurrentItem();
        adapter.prependPages(prevPages);
        viewPager.setCurrentItem(curPos + prevPages.size(), false);
        updateProgressFromCurrentPage();
    }

    private void appendNextAo3Chapter(@NonNull Ao3RenderEngine ao3) {
        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) return;
        int oldNodeCount = ao3.getItemCount();
        List<Ao3Node> nextNodes = ao3.appendNextChapterNodes();
        if (nextNodes.isEmpty()) return;

        List<Ao3Node> displayNodes = ao3.getDisplayNodes();
        if (displayNodes == null || oldNodeCount >= displayNodes.size()) return;
        List<ReaderPage> nextPages = paginator.paginateAo3Nodes(
                displayNodes, oldNodeCount, displayNodes.size() - 1, null, null);
        if (!nextPages.isEmpty()) {
            adapter.appendPages(nextPages);
        }
    }

    private void prependPrevPlainBlock(@NonNull List<ReaderBlock> blocks) {
        if (loadedStartBlock <= 0) return;
        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) return;

        int prevBlock = loadedStartBlock - 1;
        ReaderBlock firstLoadedBlock = blocks.get(loadedStartBlock);
        boolean startsWithHeader = firstLoadedBlock != null
                && !TextUtils.isEmpty(firstLoadedBlock.getHeaderTitle() != null ? firstLoadedBlock.getHeaderTitle().trim() : "");

        if (startsWithHeader) {
            List<ReaderPage> prevPages = paginator.paginatePlainText(
                    document, blocks, prevBlock, prevBlock, translationCoordinator, null, null);
            loadedStartBlock = prevBlock;
            if (!prevPages.isEmpty()) {
                int curPos = viewPager.getCurrentItem();
                adapter.prependPages(prevPages);
                viewPager.setCurrentItem(curPos + prevPages.size(), false);
                updateProgressFromCurrentPage();
            }
            return;
        }

        ReaderPage curPage = getCurrentPage();
        if (curPage == null) return;
        int curPos = viewPager.getCurrentItem();
        ReaderPageAnchor curAnchor = curPage.startAnchor;
        List<ReaderPage> newPrefix = paginator.paginatePlainText(
                document, blocks, prevBlock, curAnchor.primaryIndex, translationCoordinator, null, curAnchor);
        loadedStartBlock = prevBlock;

        List<ReaderPage> currentPages = adapter.getPages();
        List<ReaderPage> combined = new ArrayList<>(newPrefix.size() + (currentPages.size() - curPos));
        combined.addAll(newPrefix);
        combined.addAll(currentPages.subList(curPos, currentPages.size()));
        adapter.setPages(combined);
        viewPager.setCurrentItem(newPrefix.size(), false);
        updateProgressFromCurrentPage();
    }

    private void appendNextPlainBlock(@NonNull List<ReaderBlock> blocks) {
        if (loadedEndBlock >= blocks.size() - 1) return;
        ReaderPagePaginator paginator = createPaginator();
        if (paginator == null) return;

        int nextBlock = loadedEndBlock + 1;
        ReaderBlock nb = blocks.get(nextBlock);
        boolean startsWithHeader = nb != null
                && !TextUtils.isEmpty(nb.getHeaderTitle() != null ? nb.getHeaderTitle().trim() : "");

        if (startsWithHeader) {
            List<ReaderPage> nextPages = paginator.paginatePlainText(
                    document, blocks, nextBlock, nextBlock, translationCoordinator, null, null);
            loadedEndBlock = nextBlock;
            if (!nextPages.isEmpty()) {
                adapter.appendPages(nextPages);
            }
            return;
        }

        List<ReaderPage> currentPages = adapter.getPages();
        int curPos = viewPager.getCurrentItem();
        int tailStartIdx = Math.max(curPos, currentPages.size() - 1);
        ReaderPage tailPage = currentPages.get(tailStartIdx);
        List<ReaderPage> newTail = paginator.paginatePlainText(
                document,
                blocks,
                tailPage.startAnchor.primaryIndex,
                nextBlock,
                translationCoordinator,
                tailPage.startAnchor,
                null
        );
        loadedEndBlock = nextBlock;

        List<ReaderPage> combined = new ArrayList<>(tailStartIdx + newTail.size());
        combined.addAll(currentPages.subList(0, tailStartIdx));
        combined.addAll(newTail);
        adapter.setPages(combined);
        viewPager.setCurrentItem(Math.min(curPos, Math.max(0, combined.size() - 1)), false);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private boolean isAnchorCoveredByCurrentWindow(@NonNull ReaderPageAnchor anchor) {
        if (adapter == null || adapter.getItemCount() == 0) return false;
        ReaderPage first = adapter.getPage(0);
        ReaderPage last = adapter.getPage(adapter.getItemCount() - 1);
        if (first == null || last == null) return false;
        return anchor.globalCharOffset >= first.startGlobalOffset
                && anchor.globalCharOffset <= last.endGlobalOffset;
    }

    static int findPageIndexForAnchor(@NonNull List<ReaderPage> pages, @NonNull ReaderPageAnchor target) {
        if (pages.isEmpty()) return 0;
        int best = 0;
        for (int i = 0; i < pages.size(); i++) {
            ReaderPage p = pages.get(i);
            int cmp = p.startAnchor.compareTo(target);
            if (cmp <= 0) {
                best = i;
            } else {
                break;
            }
        }
        return best;
    }

    private void updateProgressFromCurrentPage() {
        if (document == null || hostCallback == null) return;
        ReaderPage page = getCurrentPage();
        long currentOffset = (page != null) ? page.startGlobalOffset : 0L;
        int activeChapterIdx;
        String chapterTitle = null;

        if (isUserDraggingSeekBar && dragChapterIndex >= 0) {
            activeChapterIdx = dragChapterIndex;
            Chapter curCh = document.getChapter(dragChapterIndex);
            if (curCh != null) chapterTitle = curCh.getTitle();
        } else {
            activeChapterIdx = document.findChapterIndexByOffset(currentOffset);
            currentChapterIndex = activeChapterIdx;
            Chapter curCh = document.getChapter(activeChapterIdx);
            if (curCh != null) chapterTitle = curCh.getTitle();
        }

        int chapterPercent = 0;
        Chapter activeCh = document.getChapter(activeChapterIdx);
        if (activeCh != null) {
            long chLen = activeCh.getContentLength();
            if (chLen > 0) {
                long progressInCh = Math.max(0L, Math.min(chLen, currentOffset - activeCh.getStartIndexOnContent()));
                chapterPercent = (int) Math.round((progressInCh * 100.0) / chLen);
                chapterPercent = Math.max(0, Math.min(100, chapterPercent));
            }
        }

        if (adapter != null && viewPager.getCurrentItem() >= adapter.getItemCount() - 1) {
            boolean isLastChapter = false;
            if (renderEngine instanceof Ao3RenderEngine) {
                Ao3RenderEngine ao3 = (Ao3RenderEngine) renderEngine;
                Ao3WorkModel model = ao3.getAo3WorkModel();
                isLastChapter = model != null && ao3.getLoadedEndChapter() >= model.getChapterCount() - 1;
            } else if (renderEngine != null && renderEngine.getBlocks() != null) {
                isLastChapter = loadedEndBlock >= renderEngine.getBlocks().size() - 1;
            }
            if (isLastChapter) {
                chapterPercent = 100;
            }
        }

        hostCallback.onProgressChanged(chapterPercent, activeChapterIdx, chapterTitle);
    }
}
