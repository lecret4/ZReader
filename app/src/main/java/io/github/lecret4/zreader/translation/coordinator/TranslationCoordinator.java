package io.github.lecret4.zreader.translation.coordinator;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3CommentUnit;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesDetails;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ErrorWidget;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3NodeType;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.engine.Ao3RenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.DocumentContextProvider;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.ParagraphSplitter;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.translation.model.TranslationConstants;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.translation.scheduler.TranslationScheduler;
import io.github.lecret4.zreader.translation.service.ITranslationService;
import io.github.lecret4.zreader.translation.service.ProgressiveTranslationCallback;
import io.github.lecret4.zreader.translation.service.TranslationCallback;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;
import io.github.lecret4.zreader.util.TranslationValuator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 统一翻译协调器 (TranslationCoordinator)
 * 作为显式编排中心 (Explicit Orchestrator)，负责视口预测、价值判定、缓存查询、调度限流与译文分发：
 * 1. TranslationValuator：前置拦截无价值内容（纯符号、分隔线、数字等），填入 SKIPPED 哨兵；
 * 2. TranslationRepository：查询极简扁平化缓存数据库，命中则直接装配，绝不闪烁 Loading；
 * 3. TranslationScheduler：未命中时排队并限流调度，支持视口优先级插队与任务取消；
 * 4. CompositeTranslationService：负责底层多引擎（Google ML Kit/OpenAI）真实翻译；
 * 5. BatchUpdateBuffer：异步批次缓冲与主线程交付。
 */
public class TranslationCoordinator {

    private static final String TAG = "TranslationCoordinator";

    private static volatile TranslationCoordinator instance;

    public static TranslationCoordinator getInstance() {
        if (instance == null) {
            synchronized (TranslationCoordinator.class) {
                if (instance == null) {
                    instance = new TranslationCoordinator(
                            AppServices.getCoordinatorTranslationService(),
                            AppServices.getTranslationRepository(),
                            AppServices.getTranslationScheduler()
                    );
                }
            }
        }
        return instance;
    }

    public static void setInstance(@Nullable TranslationCoordinator coordinator) {
        synchronized (TranslationCoordinator.class) {
            instance = coordinator;
        }
    }

    public interface TranslationStateListener {
        default void onNodeStatusChanged(Ao3Node node) {}
        default void onUnitStatusChanged(TranslatableUnit unit) {
            if (unit instanceof Ao3Node) {
                onNodeStatusChanged((Ao3Node) unit);
            }
        }
        void onTranslationStateChanged(boolean isActive);
        default void onClearAllErrors() {}
        default void onTriggerVisibleEnqueue() {}
    }

    public interface UnitStatusListener {
        void onUnitStatusChanged(@NonNull TranslatableUnit unit);
    }

    private final List<UnitStatusListener> unitStatusListeners = new CopyOnWriteArrayList<>();

    public void addUnitStatusListener(@NonNull UnitStatusListener listener) {
        if (listener != null) {
            unitStatusListeners.add(listener);
        }
    }

    public void removeUnitStatusListener(@NonNull UnitStatusListener listener) {
        if (listener != null) {
            unitStatusListeners.remove(listener);
        }
    }

    private final BatchUpdateBuffer batchBuffer;
    private ITranslationService customService;
    private TranslationRepository repository;
    private TranslationScheduler scheduler;

    private SettingManager settingsManager;
    private DocumentContextProvider contextProvider;

    private SettingContext settingContext = SettingContext.global();
    private String fallbackWorkId;
    private volatile boolean isTranslationActive = false;
    private final AtomicLong stopGeneration = new AtomicLong(0);
    private final java.util.Set<String> sessionTranslatedUnitIds = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private final Map<Integer, List<Ao3ParagraphNode>> chapterCache = new HashMap<>();
    private TranslationStateListener stateListener;

    public TranslationCoordinator() {
        this(AppServices.getCoordinatorTranslationService(), null, null);
    }

    public TranslationCoordinator(@Nullable ITranslationService service) {
        this(service, null, null);
    }

    public TranslationCoordinator(@Nullable ITranslationService service,
                                  @Nullable TranslationRepository repository,
                                  @Nullable TranslationScheduler scheduler) {
        this.customService = service != null ? service : AppServices.getCoordinatorTranslationService();
        this.repository = repository;
        this.scheduler = scheduler;
        this.batchBuffer = new BatchUpdateBuffer();
    }

    @NonNull
    public BatchUpdateBuffer getBatchBuffer() {
        return batchBuffer;
    }

    public void setStateListener(@Nullable TranslationStateListener listener) {
        this.stateListener = listener;
    }

    public void setTranslationService(@Nullable ITranslationService service) {
        this.customService = service != null ? service : AppServices.getCoordinatorTranslationService();
    }

    public ITranslationService getActiveService() {
        return customService;
    }

    @NonNull
    public TranslationRepository getRepository() {
        if (repository == null) {
            repository = AppServices.getTranslationRepository();
        }
        return repository;
    }

    @NonNull
    public TranslationScheduler getScheduler() {
        if (scheduler == null) {
            scheduler = AppServices.getTranslationScheduler();
        }
        return scheduler;
    }

    public void setSettingsManager(@Nullable SettingManager settingsManager) {
        this.settingsManager = settingsManager;
    }

    public SettingManager getSettingsManager() {
        return settingsManager != null ? settingsManager : AppServices.getSettingManager();
    }

    public void setContextProvider(@Nullable DocumentContextProvider contextProvider) {
        this.contextProvider = contextProvider;
    }

    public synchronized void setSettingContext(@Nullable SettingContext context) {
        SettingContext next = context != null ? context : SettingContext.global();
        if (!Objects.equals(this.settingContext.getQueueScopeKey(), next.getQueueScopeKey())) {
            clearCache();
            this.fallbackWorkId = null;
        }
        this.settingContext = next;
    }

    @NonNull
    public synchronized SettingContext getSettingContext() {
        return settingContext;
    }

    @NonNull
    public synchronized String getQueueScopeKey() {
        return settingContext.getQueueScopeKey();
    }

    @NonNull
    public synchronized String getCommentDrawerQueueScopeKey() {
        return getQueueScopeKey() + "#comments_drawer";
    }

    private boolean isCommentDrawerBatch(@Nullable List<? extends TranslatableUnit> units) {
        return units != null && !units.isEmpty() && units.get(0) instanceof Ao3CommentUnit;
    }

    public synchronized void clearCommentDrawerTasks() {
        TranslationScheduler qs = getScheduler();
        if (qs == null) return;
        final String commentScope = getCommentDrawerQueueScopeKey();
        qs.clearTasks(task -> commentScope.equals(task.getScopeKey()));
    }

    @NonNull
    private String resolveWorkId(@NonNull TranslatableUnit unit) {
        return resolveWorkId(unit, this.settingContext);
    }

    @NonNull
    private String resolveWorkId(@NonNull TranslatableUnit unit, @NonNull SettingContext ctx) {
        if (!unit.getWorkId().isEmpty()) {
            return unit.getWorkId();
        }
        if (ctx == this.settingContext && fallbackWorkId != null && !fallbackWorkId.isEmpty()) {
            return fallbackWorkId;
        }
        String bookUri = ctx.getBookUri();
        return bookUri != null ? bookUri : "";
    }

    public boolean isTranslationActive() {
        return isTranslationActive;
    }

    public void startTranslation() {
        if (!isTranslationActive) {
            isTranslationActive = true;
            if (stateListener != null) {
                stateListener.onTranslationStateChanged(true);
            }
        }
    }

    public synchronized void stopTranslation() {
        stopGeneration.incrementAndGet();
        if (isTranslationActive) {
            isTranslationActive = false;
            TranslationScheduler sched = getScheduler();
            if (sched != null) {
                final String targetScopeKey = getQueueScopeKey();
                sched.clearTasks(task -> Objects.equals(targetScopeKey, task.getScopeKey()));
            }
            if (stateListener != null) {
                stateListener.onTranslationStateChanged(false);
            }
        }
    }

    /**
     * 取消并清空指定作用域下的在途/排队任务，并推进清理代次，确保作废响应不再回填。
     */
    public synchronized void stopScopeTasks(@Nullable SettingContext targetContext) {
        stopGeneration.incrementAndGet();
        TranslationScheduler sched = getScheduler();
        if (sched != null) {
            final String targetScopeKey = (targetContext != null ? targetContext : SettingContext.global()).getQueueScopeKey();
            sched.clearTasks(task -> Objects.equals(targetScopeKey, task.getScopeKey()));
        }
    }

    public boolean toggleTranslation(@Nullable SettingContext context, @Nullable Runnable onStarted) {
        if (isTranslationActive()) {
            stopTranslation();
            return false;
        } else {
            setSettingContext(context);
            startTranslation();
            if (onStarted != null) {
                onStarted.run();
            }
            return true;
        }
    }

    public void clearCache() {
        chapterCache.clear();
        sessionTranslatedUnitIds.clear();
    }

    private boolean isStaleRun(@Nullable TranslationRepository repo, long startClearGen, long startStopGen) {
        if (repo != null && repo.getClearGeneration() != startClearGen) {
            return true;
        }
        return stopGeneration.get() != startStopGen;
    }

    public void clearAll() {
        stopTranslation();
        chapterCache.clear();
        batchBuffer.clearListeners();
        unitStatusListeners.clear();
    }

    public boolean isAiTranslationEnabled() {
        SettingManager sm = getSettingsManager();
        Object method = (sm != null) ? sm.get(SettingKey.TRANSLATION_METHOD, settingContext) : 0;
        return SettingDefinitions.isAiTranslation(method);
    }

    public boolean isMachineTranslationEnabled() {
        SettingManager sm = getSettingsManager();
        Object method = (sm != null) ? sm.get(SettingKey.TRANSLATION_METHOD, settingContext) : 0;
        return SettingDefinitions.isMachineTranslation(method);
    }

    private int getUnitTranslatableCharCount(@Nullable TranslatableUnit unit) {
        if (unit == null || unit.getOriginalData() == null) return 0;
        Translatable orig = unit.getOriginalData();
        Translatable trans = unit.getTranslationData();
        Language targetLanguage = Language.from(getParaTargetLang());
        List<String> texts = orig.getTranslatableTexts(trans, targetLanguage, settingContext);
        if (texts == null || texts.isEmpty()) return 0;
        int count = 0;
        for (String s : texts) {
            if (s != null) {
                count += s.length();
            }
        }
        return count;
    }

    public static final long PRIORITY_IMMEDIATE = 100_000_000L;

    // ========================================================
    // 1. 通用 Unit / Node 调度与翻译生命周期（严格 6 阶段编排）
    // ========================================================

    public synchronized void enqueue(@Nullable TranslatableUnit unit) {
        if (unit == null) return;
        enqueueBatch(Collections.singletonList(unit), PRIORITY_IMMEDIATE);
    }

    public synchronized void enqueueNode(@Nullable Ao3Node node) {
        enqueue(node);
    }

    public synchronized void enqueueUnit(@Nullable TranslatableUnit unit) {
        enqueue(unit);
    }

    public synchronized void enqueueBatch(@Nullable List<? extends TranslatableUnit> units, long priority) {
        enqueueBatchInternal(units, priority, -1, -1);
    }

    public synchronized void enqueueBatch(@Nullable List<? extends TranslatableUnit> units,
                                          int minPos, int maxPos,
                                          int firstVisible, int lastVisible) {
        long priority = ViewportScheduler.calculatePriority(minPos, maxPos, firstVisible, lastVisible);
        enqueueBatchInternal(units, priority, minPos, maxPos);
    }

    /**
     * 仅从本地翻译缓存预水合指定单元列表（不触发状态回调、不入队远端翻译、不写入 BatchUpdateBuffer）。
     * 适用于首屏/锚点卡片在 Adapter 绑定前完成缓存装配，避免先渲染原文再闪切译文。
     */
    public void hydrateCachedUnits(@Nullable List<? extends TranslatableUnit> units,
                                   @Nullable SettingContext targetContext) {
        hydrateOrWarmUnits(units, targetContext, true);
    }

    /**
     * 仅预热指定单元列表在 TranslationRepository L1 内存缓存中的译文条目，不修改单元自身状态。
     * 适用于后台线程提前预热持久化对象，避免与 UI 线程共享实例产生并发读写竞争。
     */
    public void warmCacheForUnits(@Nullable List<? extends TranslatableUnit> units,
                                  @Nullable SettingContext targetContext) {
        hydrateOrWarmUnits(units, targetContext, false);
    }

    private void hydrateOrWarmUnits(@Nullable List<? extends TranslatableUnit> units,
                                    @Nullable SettingContext targetContext,
                                    boolean applyToUnits) {
        if (units == null || units.isEmpty()) {
            return;
        }
        SettingContext ctx = (targetContext != null) ? targetContext : SettingContext.global();
        SettingManager sm = getSettingsManager();
        TranslationRepository repo = getRepository();
        if (!applyToUnits && (repo == null || repo.isBackingStoreKnownEmpty())) {
            return;
        }
        String targetLang = TranslationUtils.resolveEffectiveTargetLanguageCode(sm, ctx);
        Language targetLanguage = Language.from(targetLang);

        List<TranslatableUnit> candidates = new ArrayList<>(units.size());
        for (TranslatableUnit unit : units) {
            if (unit == null || unit.getOriginalData() == null) {
                continue;
            }
            if (unit.isTranslated() || !unit.isTranslationEnabled(sm, ctx)) {
                continue;
            }
            if (applyToUnits) {
                if (unit.getTranslationData() == null) {
                    unit.setTranslationData(unit.createTranslationSkeleton(targetLang));
                }
                Translatable originalData = unit.getOriginalData();
                if (originalData.isFixedInfoTranslated() && originalData.isPayloadEmpty()) {
                    unit.setTranslationStatus(TranslationStatus.TRANSLATED);
                    continue;
                }
            }
            candidates.add(unit);
        }
        if (candidates.isEmpty()) {
            return;
        }

        applyCachedTranslationsBatch(candidates, ctx, sm, repo, targetLang, targetLanguage, applyToUnits, false);
    }

    private void applyCachedTranslationsBatch(@NonNull List<TranslatableUnit> units,
                                              @NonNull SettingContext ctx,
                                              @Nullable SettingManager sm,
                                              @Nullable TranslationRepository repo,
                                              @NonNull String targetLang,
                                              @NonNull Language targetLanguage,
                                              boolean applyToUnits,
                                              boolean notifyOnFullHit) {
        if (units.isEmpty()) {
            return;
        }

        class PendingSlot {
            final int unitIdx;
            final int slotIndex;
            final String rawText;

            PendingSlot(int unitIdx, int slotIndex, String rawText) {
                this.unitIdx = unitIdx;
                this.slotIndex = slotIndex;
                this.rawText = rawText;
            }
        }

        List<List<String>> cachedLists = new ArrayList<>(units.size());
        boolean[] anyHit = new boolean[units.size()];

        Map<String, List<PendingSlot>> queryByGroup = new LinkedHashMap<>();
        Map<String, String> groupWorkIds = new HashMap<>();
        Map<String, String> groupPrompts = new HashMap<>();
        Map<String, java.util.Set<String>> groupDistinctTexts = new HashMap<>();

        for (int uIdx = 0; uIdx < units.size(); uIdx++) {
            TranslatableUnit unit = units.get(uIdx);
            Translatable originalData = unit.getOriginalData();
            Translatable translationData = unit.getTranslationData();
            if (originalData == null || (applyToUnits && translationData == null)) {
                cachedLists.add(null);
                continue;
            }

            List<String> rawItems = originalData.getTranslatableTexts(translationData, targetLanguage, ctx);
            if (rawItems == null || rawItems.isEmpty()) {
                cachedLists.add(null);
                continue;
            }

            List<String> cachedList = applyToUnits
                    ? new ArrayList<>(Collections.nCopies(rawItems.size(), (String) null))
                    : null;
            cachedLists.add(cachedList);
            String workId = resolveWorkId(unit, ctx);

            for (int i = 0; i < rawItems.size(); i++) {
                String raw = rawItems.get(i);
                if (raw == null) {
                    continue;
                }
                if (!TranslationValuator.hasTranslationValue(raw, targetLanguage)) {
                    if (applyToUnits) {
                        translationData.applyTranslation(i, Translatable.SKIPPED);
                    }
                    continue;
                }
                if (repo != null) {
                    String slotWorkId = unit.getWorkIdForSlot(i, workId);
                    String slotPrompt = TranslationUtils.resolveEffectivePromptForCache(
                            sm, ctx, targetLanguage, raw);
                    String groupKey = slotWorkId + "\0" + (slotPrompt != null ? slotPrompt : "");
                    if (!groupWorkIds.containsKey(groupKey)) {
                        groupWorkIds.put(groupKey, slotWorkId);
                        groupPrompts.put(groupKey, slotPrompt);
                        groupDistinctTexts.put(groupKey, new java.util.LinkedHashSet<>());
                    }
                    groupDistinctTexts.get(groupKey).add(raw);
                    queryByGroup.computeIfAbsent(groupKey, k -> new ArrayList<>())
                            .add(new PendingSlot(uIdx, i, raw));
                }
            }
        }

        if (repo != null && !queryByGroup.isEmpty()) {
            for (Map.Entry<String, List<PendingSlot>> entry : queryByGroup.entrySet()) {
                String groupKey = entry.getKey();
                List<String> queryTexts = new ArrayList<>(groupDistinctTexts.get(groupKey));
                if (queryTexts.isEmpty()) {
                    continue;
                }
                Map<String, String> hitMap = repo.getTranslationsBatch(
                        queryTexts, groupWorkIds.get(groupKey), targetLang, groupPrompts.get(groupKey));
                if (applyToUnits && !hitMap.isEmpty()) {
                    for (PendingSlot slot : entry.getValue()) {
                        String cached = hitMap.get(slot.rawText);
                        if (cached != null && !cached.trim().isEmpty()) {
                            cachedLists.get(slot.unitIdx).set(slot.slotIndex, cached.trim());
                            anyHit[slot.unitIdx] = true;
                        }
                    }
                }
            }
        }

        if (!applyToUnits) {
            return;
        }

        for (int uIdx = 0; uIdx < units.size(); uIdx++) {
            TranslatableUnit unit = units.get(uIdx);
            Translatable translationData = unit.getTranslationData();
            if (translationData == null) {
                continue;
            }
            List<String> cachedList = cachedLists.get(uIdx);
            if (anyHit[uIdx] && cachedList != null) {
                translationData.applyTranslations(cachedList);
                if (unit instanceof Ao3Node && ((Ao3Node) unit).getNodeType() == Ao3NodeType.PARAGRAPH) {
                    for (String hitText : cachedList) {
                        if (hitText != null && !hitText.trim().isEmpty()) {
                            recordParagraphContextTranslation(unit, hitText, false);
                            break;
                        }
                    }
                }
            }

            if (unit.isFullyTranslated(targetLanguage, ctx)) {
                unit.setTranslationStatus(TranslationStatus.TRANSLATED);
                if (notifyOnFullHit) {
                    notifyUnitStatusChanged(unit);
                    String workId = resolveWorkId(unit, ctx);
                    batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(unit, workId));
                }
            }
        }
    }

    private synchronized void enqueueBatchInternal(@Nullable List<? extends TranslatableUnit> units,
                                                   long priority,
                                                   int minPos,
                                                   int maxPos) {
        if (units == null || units.isEmpty()) return;

        List<TranslatableUnit> validUnits = new ArrayList<>();
        for (TranslatableUnit u : units) {
            if (u != null && u.getOriginalData() != null) {
                validUnits.add(u);
            }
        }
        if (validUnits.isEmpty()) return;

        final String targetLang = getParaTargetLang();
        final Language targetLanguage = Language.from(targetLang);

        // Stage 1: 骨架生成 (Skeleton Generation)
        for (TranslatableUnit unit : validUnits) {
            if (unit.getTranslationData() == null) {
                Translatable skeleton = unit.createTranslationSkeleton(targetLang);
                unit.setTranslationData(skeleton);
            }
        }

        // Stage 2: 针对纯固定信息且无内容荷载的节点（如分隔线等），直接设为 TRANSLATED 并交付
        List<TranslatableUnit> unitsForCacheLookup = new ArrayList<>(validUnits.size());
        for (TranslatableUnit unit : validUnits) {
            Translatable originalData = unit.getOriginalData();
            if (originalData != null && originalData.isFixedInfoTranslated() && originalData.isPayloadEmpty()) {
                unit.setTranslationStatus(TranslationStatus.TRANSLATED);
                notifyUnitStatusChanged(unit);
                String workId = resolveWorkId(unit);
                batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(unit, workId));
            } else {
                unitsForCacheLookup.add(unit);
            }
        }

        // Stage 3: 本地缓存批量查询与空值价值判定 (Cache & Valuator Filtering)
        applyCachedTranslationsBatch(
                unitsForCacheLookup, settingContext, getSettingsManager(), getRepository(),
                targetLang, targetLanguage, true, true);

        boolean isImmediate = (priority >= PRIORITY_IMMEDIATE);

        // 过滤出真正需要发起网络/AI翻译的单元列表
        List<TranslatableUnit> pendingUnits = new ArrayList<>();
        for (TranslatableUnit unit : validUnits) {
            if (!unit.isFullyTranslated(targetLanguage, settingContext)) {
                if (!isImmediate && unit.isError()) {
                    continue;
                }
                pendingUnits.add(unit);
            }
        }

        if (pendingUnits.isEmpty()) {
            return;
        }

        // 远程机器翻译单次请求限制在 750 字符以内，以保证在 TranslationQueue 中作为一等公民排队
        List<List<TranslatableUnit>> subBatches = new ArrayList<>();
        if (isMachineTranslationEnabled() && pendingUnits.size() > 1) {
            List<TranslatableUnit> cur = new ArrayList<>();
            int curChars = 0;
            for (TranslatableUnit u : pendingUnits) {
                int uChars = getUnitTranslatableCharCount(u);
                if (!cur.isEmpty() && (curChars + uChars > 750)) {
                    subBatches.add(cur);
                    cur = new ArrayList<>();
                    curChars = 0;
                }
                cur.add(u);
                curChars += uChars;
            }
            if (!cur.isEmpty()) {
                subBatches.add(cur);
            }
        } else {
            subBatches.add(pendingUnits);
        }

        SettingManager sm = getSettingsManager();
        TranslationScheduler qs = getScheduler();
        final long startClearGeneration = getRepository().getClearGeneration();
        final long startStopGeneration = stopGeneration.get();

        for (List<TranslatableUnit> batchSlice : subBatches) {
            final String scopeKey = isCommentDrawerBatch(batchSlice)
                    ? getCommentDrawerQueueScopeKey()
                    : getQueueScopeKey();
            final String taskKey = "batch:" + batchSlice.get(0).getUnitId() + ":"
                    + batchSlice.get(batchSlice.size() - 1).getUnitId() + ":" + batchSlice.size()
                    + ":g" + startClearGeneration;
            if (qs != null && qs.isTaskPendingOrRunning(taskKey)) {
                continue;
            }

            // 将需要翻译的单元置为 TRANSLATING
            for (TranslatableUnit unit : batchSlice) {
                if (!unit.isFastStaticMappingOnly()) {
                    unit.setTranslationStatus(TranslationStatus.TRANSLATING);
                    notifyUnitStatusChanged(unit);
                    String workId = resolveWorkId(unit);
                    batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(unit, workId));
                }
            }

            if (qs != null) {
                qs.updateRateLimit(sm, settingContext);
                qs.schedule(taskKey, priority, scopeKey, minPos, maxPos,
                        new TranslationScheduler.TaskExecutionCallback() {
                            @Override
                            public void onExecuting() {}

                            @Override
                            public void onCancelled() {
                                for (TranslatableUnit unit : batchSlice) {
                                    if (unit.getTranslationStatus() == TranslationStatus.TRANSLATING) {
                                        unit.setTranslationStatus(TranslationStatus.IDLE);
                                        notifyUnitStatusChanged(unit);
                                        String workId = resolveWorkId(unit);
                                        batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(unit, workId));
                                    }
                                }
                            }
                        },
                        () -> executeBatchTranslation(batchSlice, targetLang, startClearGeneration, startStopGeneration, () -> qs.notifyTaskFinished(taskKey)));
            } else {
                executeBatchTranslation(batchSlice, targetLang, startClearGeneration, startStopGeneration, null);
            }
        }
    }

    private void executeBatchTranslation(@NonNull List<TranslatableUnit> units,
                                         @NonNull String targetLang,
                                         long startClearGeneration,
                                         long startStopGeneration,
                                         @Nullable Runnable onFinish) {
        final TranslationRepository initialRepo = getRepository();
        if (units.isEmpty() || isStaleRun(initialRepo, startClearGeneration, startStopGeneration)) {
            if (onFinish != null) onFinish.run();
            return;
        }

        class SlotTarget {
            final TranslatableUnit unit;
            final String expectedUnitId;
            final int slotIndex;
            final String rawText;
            final String prompt;
            final String workId;

            SlotTarget(TranslatableUnit unit, int slotIndex, String rawText, String prompt, String workId) {
                this.unit = unit;
                this.expectedUnitId = unit.getUnitId();
                this.slotIndex = slotIndex;
                this.rawText = rawText;
                this.prompt = prompt;
                this.workId = workId;
            }
        }

        final java.util.Map<TranslatableUnit, String> expectedUnitIds = new java.util.HashMap<>();
        for (TranslatableUnit unit : units) {
            expectedUnitIds.put(unit, unit.getUnitId());
        }

        List<SlotTarget> slotTargets = new ArrayList<>();
        List<String> textsToTranslate = new ArrayList<>();
        Language targetLanguage = Language.from(targetLang);
        Language sourceLanguage = TranslationUtils.resolveEffectiveSourceLanguage(getSettingsManager(), settingContext);

        for (TranslatableUnit unit : units) {
            Translatable orig = unit.getOriginalData();
            Translatable trans = unit.getTranslationData();
            if (orig == null || trans == null) continue;

            String unitWorkId = resolveWorkId(unit);

            List<String> rawSlots = orig.getTranslatableTexts(trans, targetLanguage, settingContext);
            if (rawSlots != null) {
                for (int i = 0; i < rawSlots.size(); i++) {
                    String text = rawSlots.get(i);
                    if (text != null) {
                        if (SimpleStyleCodec.isVisiblyBlank(text)) {
                            trans.applyTranslation(i, text);
                        } else {
                            String slotWorkId = unit.getWorkIdForSlot(i, unitWorkId);
                            String slotPrompt = TranslationUtils.resolveEffectivePromptForCache(
                                    getSettingsManager(), settingContext, targetLanguage, text);
                            slotTargets.add(new SlotTarget(unit, i, text, slotPrompt, slotWorkId));
                            textsToTranslate.add(text);
                        }
                    }
                }
            }
        }

        if (textsToTranslate.isEmpty()) {
            completeBatchWithoutRemoteCall(units, expectedUnitIds, onFinish);
            return;
        }

        // 执行前再次快速复核缓存，避免同源任务（如内嵌评论节点与评论抽屉）竞态时重复请求远端接口
        if (initialRepo != null) {
            List<SlotTarget> remainingTargets = new ArrayList<>(slotTargets.size());
            List<String> remainingTexts = new ArrayList<>(textsToTranslate.size());
            Map<String, List<Integer>> recheckGroups = new LinkedHashMap<>();
            Map<String, String> recheckWorkIds = new HashMap<>();
            Map<String, String> recheckPrompts = new HashMap<>();

            for (int i = 0; i < slotTargets.size(); i++) {
                SlotTarget target = slotTargets.get(i);
                String groupKey = target.workId + "\0" + (target.prompt != null ? target.prompt : "");
                if (!recheckWorkIds.containsKey(groupKey)) {
                    recheckWorkIds.put(groupKey, target.workId);
                    recheckPrompts.put(groupKey, target.prompt);
                }
                recheckGroups.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(i);
            }

            Map<Integer, String> recheckHits = new HashMap<>();
            for (Map.Entry<String, List<Integer>> entry : recheckGroups.entrySet()) {
                String gKey = entry.getKey();
                List<Integer> indices = entry.getValue();
                List<String> queryTexts = new ArrayList<>(indices.size());
                for (int idx : indices) {
                    queryTexts.add(textsToTranslate.get(idx));
                }
                Map<String, String> hitMap = initialRepo.getTranslationsBatch(
                        queryTexts, recheckWorkIds.get(gKey), targetLang, recheckPrompts.get(gKey));
                if (!hitMap.isEmpty()) {
                    for (int idx : indices) {
                        String cached = hitMap.get(textsToTranslate.get(idx));
                        if (cached != null && !cached.trim().isEmpty()) {
                            recheckHits.put(idx, cached.trim());
                        }
                    }
                }
            }

            if (!recheckHits.isEmpty()) {
                java.util.Set<TranslatableUnit> hitUnits = new java.util.HashSet<>();
                for (int i = 0; i < slotTargets.size(); i++) {
                    SlotTarget target = slotTargets.get(i);
                    String hit = recheckHits.get(i);
                    if (hit != null && Objects.equals(target.unit.getUnitId(), target.expectedUnitId)) {
                        Translatable td = target.unit.getTranslationData();
                        if (td != null) {
                            td.applyTranslation(target.slotIndex, hit);
                            recordParagraphContextTranslation(target.unit, hit, false);
                            hitUnits.add(target.unit);
                        }
                    } else {
                        remainingTargets.add(target);
                        remainingTexts.add(textsToTranslate.get(i));
                    }
                }
                slotTargets.clear();
                slotTargets.addAll(remainingTargets);
                textsToTranslate.clear();
                textsToTranslate.addAll(remainingTexts);
                if (textsToTranslate.isEmpty()) {
                    completeBatchWithoutRemoteCall(units, expectedUnitIds, onFinish);
                    return;
                }
                for (TranslatableUnit hitUnit : hitUnits) {
                    if (Objects.equals(hitUnit.getUnitId(), expectedUnitIds.get(hitUnit))
                            && hitUnit.isFullyTranslated(targetLanguage, settingContext)) {
                        hitUnit.setErrorInfo(null);
                        hitUnit.setTranslationStatus(TranslationStatus.TRANSLATED);
                        notifyUnitStatusChanged(hitUnit);
                        batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(hitUnit, resolveWorkId(hitUnit)));
                    }
                }
            }
        }

        // 按翻译质量档位 (低/中/高) 与文档类型为正文段落按需构建前文上下文
        String contextText = collectContextForUnits(units, targetLang);

        String primaryPrompt = isAiTranslationEnabled() ? resolvePrompt(targetLanguage) : null;

        ITranslationService service = getActiveService();
        service.translateBatch(settingContext, sourceLanguage, targetLanguage, textsToTranslate, contextText, primaryPrompt, new ProgressiveTranslationCallback() {
            @Override
            public void onChunkSuccess(int offsetInBatch, @NonNull List<String> chunkResults) {
                try {
                    if (isStaleRun(initialRepo, startClearGeneration, startStopGeneration)) {
                        return;
                    }
                    TranslationRepository repo = getRepository();
                    java.util.Set<TranslatableUnit> affectedUnits = new java.util.HashSet<>();
                    for (int j = 0; j < chunkResults.size(); j++) {
                        int globalK = offsetInBatch + j;
                        if (globalK < slotTargets.size()) {
                            SlotTarget target = slotTargets.get(globalK);
                            String trans = chunkResults.get(j);
                            if (repo != null && trans != null && !trans.trim().isEmpty()) {
                                repo.putTranslation(target.rawText, target.workId, targetLang, target.prompt, trans);
                            }
                            if (java.util.Objects.equals(target.unit.getUnitId(), target.expectedUnitId)) {
                                Translatable transData = target.unit.getTranslationData();
                                if (transData != null && trans != null) {
                                    String applied = trans.trim().isEmpty() ? Translatable.SKIPPED : trans;
                                    transData.applyTranslation(target.slotIndex, applied);
                                    if (!Translatable.SKIPPED.equals(applied)) {
                                        recordParagraphContextTranslation(target.unit, applied, true);
                                    }
                                }
                                affectedUnits.add(target.unit);
                            }
                        }
                    }
                    // 局部切片回填后立即通知 UI 渲染部分译文，保持状态为 TRANSLATING，使 mission 保持运行
                    for (TranslatableUnit u : affectedUnits) {
                        notifyUnitStatusChanged(u);
                    }
                } catch (Throwable t) {
                    try {
                        Log.w(TAG, "onChunkSuccess 增量回填异常: " + t.getMessage(), t);
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            public void onSuccess(List<String> results) {
                try {
                    if (isStaleRun(initialRepo, startClearGeneration, startStopGeneration)) {
                        return;
                    }
                    if (results.size() != textsToTranslate.size()) {
                        UiText mismatchText = UiText.res(
                                R.string.trans_err_batch_count_mismatch,
                                textsToTranslate.size(),
                                results.size());
                        String errMsg = mismatchText.resolveOrNullContext(AppServices.getLocalizedAppContext());
                        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationAggregationFailure(
                                UiText.res(R.string.error_src_batch_validation),
                                mismatchText,
                                io.github.lecret4.zreader.log.ErrorLogManager.joinLines(textsToTranslate),
                                io.github.lecret4.zreader.log.ErrorLogManager.joinLines(results)
                        );
                        for (TranslatableUnit u : units) {
                            if (!java.util.Objects.equals(u.getUnitId(), expectedUnitIds.get(u))) {
                                continue;
                            }
                            u.setErrorInfo(errMsg);
                            u.setTranslationStatus(TranslationStatus.ERROR);
                            notifyUnitStatusChanged(u);
                        }
                    } else {
                        TranslationRepository repo = getRepository();

                        // 核心规则：在拆分完成、回填到 TranslatableUnit 之前，先将原文与译文写入缓存
                        for (int k = 0; k < results.size(); k++) {
                            SlotTarget target = slotTargets.get(k);
                            String trans = results.get(k);
                            if (repo != null && trans != null && !trans.trim().isEmpty()) {
                                repo.putTranslation(target.rawText, target.workId, targetLang, target.prompt, trans);
                            }
                        }

                        // 回填各单元
                        for (int k = 0; k < results.size(); k++) {
                            SlotTarget target = slotTargets.get(k);
                            if (!java.util.Objects.equals(target.unit.getUnitId(), target.expectedUnitId)) {
                                continue;
                            }
                            String trans = results.get(k);
                            Translatable transData = target.unit.getTranslationData();
                            if (transData != null && trans != null) {
                                String applied = trans.trim().isEmpty() ? Translatable.SKIPPED : trans;
                                transData.applyTranslation(target.slotIndex, applied);
                                if (!Translatable.SKIPPED.equals(applied)) {
                                    recordParagraphContextTranslation(target.unit, applied, true);
                                }
                            }
                        }

                        boolean recordedPartialFailure = false;
                        for (TranslatableUnit u : units) {
                            if (!java.util.Objects.equals(u.getUnitId(), expectedUnitIds.get(u))) {
                                continue;
                            }
                            if (u.isFullyTranslated(targetLanguage, settingContext)) {
                                u.setErrorInfo(null);
                                u.setTranslationStatus(TranslationStatus.TRANSLATED);
                            } else {
                                if (!recordedPartialFailure) {
                                    recordedPartialFailure = true;
                                    io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationError(
                                            UiText.res(R.string.error_src_batch_translation),
                                            UiText.res(R.string.trans_err_partial_incomplete));
                                }
                                u.setErrorInfo(UiText.res(R.string.trans_err_partial_incomplete)
                                        .resolveOrNullContext(AppServices.getLocalizedAppContext()));
                                u.setTranslationStatus(TranslationStatus.ERROR);
                            }
                            notifyUnitStatusChanged(u);
                            String wId = resolveWorkId(u);
                            batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(u, wId));
                        }
                    }
                } finally {
                    if (onFinish != null) onFinish.run();
                }
            }

            @Override
            public void onError(String error, Throwable throwable) {
                try {
                    if (isStaleRun(initialRepo, startClearGeneration, startStopGeneration)) {
                        return;
                    }
                    if (throwable instanceof java.util.concurrent.CancellationException) {
                        for (TranslatableUnit u : units) {
                            if (!java.util.Objects.equals(u.getUnitId(), expectedUnitIds.get(u))) {
                                continue;
                            }
                            if (u.getTranslationStatus() == TranslationStatus.TRANSLATING) {
                                u.setErrorInfo(null);
                                u.setTranslationStatus(TranslationStatus.IDLE);
                                notifyUnitStatusChanged(u);
                            }
                        }
                        return;
                    }
                    try {
                        Log.e(TAG, "Batch translation failed: " + error, throwable);
                    } catch (Throwable ignored) {}
                    for (TranslatableUnit u : units) {
                        if (!java.util.Objects.equals(u.getUnitId(), expectedUnitIds.get(u))) {
                            continue;
                        }
                        u.setErrorInfo(error);
                        u.setTranslationStatus(TranslationStatus.ERROR);
                        notifyUnitStatusChanged(u);
                    }
                } finally {
                    if (onFinish != null) onFinish.run();
                }
            }
        });
    }

    public synchronized void retryFromUnit(@NonNull TranslatableUnit targetUnit) {
        clearAllErrors();
        targetUnit.setErrorInfo(null);
        targetUnit.setTranslationStatus(TranslationStatus.IDLE);
        enqueue(targetUnit);
        if (stateListener != null) {
            stateListener.onTriggerVisibleEnqueue();
        }
    }

    public synchronized void retryFromNode(@NonNull Ao3Node targetNode) {
        retryFromUnit(targetNode);
    }

    public synchronized void clearAllErrors() {
        for (List<Ao3ParagraphNode> list : chapterCache.values()) {
            if (list != null) {
                for (Ao3ParagraphNode p : list) {
                    if (p != null && p.isError()) {
                        p.setTranslationStatus(TranslationStatus.IDLE);
                        p.setErrorInfo(null);
                        notifyUnitStatusChanged(p);
                    }
                }
            }
        }
        if (stateListener != null) {
            stateListener.onClearAllErrors();
        }
    }

    private void notifyUnitStatusChanged(TranslatableUnit unit) {
        if (unit instanceof Ao3WorkItem || unit instanceof Ao3SeriesDetails) {
            updateWorkItemProgressVisual(unit);
        }
        if (stateListener != null) {
            stateListener.onUnitStatusChanged(unit);
        }
        for (UnitStatusListener l : unitStatusListeners) {
            l.onUnitStatusChanged(unit);
        }
    }

    public interface WorkRetryHandler {
        void onRetryWork(@NonNull Ao3WorkItem work);
    }

    private WorkRetryHandler workRetryHandler;

    public void setWorkRetryHandler(@Nullable WorkRetryHandler handler) {
        this.workRetryHandler = handler;
    }

    private void updateWorkItemProgressVisual(@NonNull TranslatableUnit unit) {
        String targetId = (unit instanceof Ao3WorkItem)
                ? ((Ao3WorkItem) unit).getId()
                : (unit instanceof Ao3SeriesDetails ? ((Ao3SeriesDetails) unit).getSeriesId() : unit.getUnitId());
        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (pvm == null) return;
        ProgressVisualMission mission = pvm.getTargetMission(targetId);

        TranslationStatus status = unit.getTranslationStatus();
        if (status == TranslationStatus.TRANSLATING) {
            if (mission == null || !mission.isRunning()) {
                mission = pvm.startForTarget(targetId, UiText.res(R.string.trans_status_translating));
                final TranslatableUnit targetUnit = unit;
                mission.onRetry(() -> {
                    if (targetUnit instanceof Ao3WorkItem && workRetryHandler != null) {
                        workRetryHandler.onRetryWork((Ao3WorkItem) targetUnit);
                    } else {
                        targetUnit.setTranslationStatus(TranslationStatus.IDLE);
                        targetUnit.setErrorInfo(null);
                        enqueue(targetUnit);
                    }
                });
                mission.step(UiText.res(R.string.trans_status_waiting_response));
            }
        } else if (status == TranslationStatus.TRANSLATED) {
            // Ao3WorkItem/Ao3SeriesDetails 的进度 Mission 延迟至 UI 完成译文显示后再 end，以纳入翻译结果不正确的情况
        } else if (status == TranslationStatus.ERROR) {
            final TranslatableUnit targetUnit = unit;
            Runnable retryRunnable = () -> {
                if (targetUnit instanceof Ao3WorkItem && workRetryHandler != null) {
                    workRetryHandler.onRetryWork((Ao3WorkItem) targetUnit);
                } else {
                    targetUnit.setTranslationStatus(TranslationStatus.IDLE);
                    targetUnit.setErrorInfo(null);
                    enqueue(targetUnit);
                }
            };
            String err = unit.getErrorInfo();
            UiText errorInfoText;
            if (err != null && !err.trim().isEmpty()) {
                String trimmed = err.trim();
                if (trimmed.length() <= 50 && !trimmed.contains("\n") && !trimmed.contains("Exception:")) {
                    errorInfoText = UiText.raw(trimmed);
                } else {
                    UiText concise = Ao3ErrorWidget.classifyConciseError(trimmed);
                    errorInfoText = (concise != null)
                            ? concise
                            : UiText.res(R.string.progress_default_error_reason);
                }
            } else {
                errorInfoText = UiText.res(R.string.progress_default_error_reason);
            }
            if (mission == null) {
                mission = pvm.startForTarget(targetId, UiText.res(R.string.trans_status_translating));
                mission.onRetry(retryRunnable);
                mission.error(UiText.res(R.string.trans_status_failed), errorInfoText);
            } else if (!mission.isError()) {
                mission.onRetry(retryRunnable);
                mission.error(UiText.res(R.string.trans_status_failed), errorInfoText);
            } else {
                mission.onRetry(retryRunnable);
            }
        } else if (status == TranslationStatus.IDLE) {
            if (mission != null && mission.isRunning()) {
                mission.end(UiText.res(R.string.progress_cancelled));
            }
        }
    }

    private void notifyNodeStatusChanged(Ao3Node node) {
        notifyUnitStatusChanged(node);
    }

    // ========================================================
    // 2. 阅读器视口排版与段落缓存管理
    // ========================================================

    public synchronized Ao3ParagraphNode getParagraph(int chapterIndex, int paragraphIndex) {
        List<Ao3ParagraphNode> list = chapterCache.get(chapterIndex);
        if (list != null && paragraphIndex >= 0 && paragraphIndex < list.size()) {
            return list.get(paragraphIndex);
        }
        return null;
    }

    public synchronized List<Ao3ParagraphNode> getChapterParagraphs(int chapterIndex) {
        return chapterCache.get(chapterIndex);
    }

    @NonNull
    public synchronized List<Ao3Node> snapshotActiveChapterParagraphNodes() {
        if (chapterCache.isEmpty()) {
            return Collections.emptyList();
        }
        List<Ao3Node> result = new ArrayList<>();
        for (List<Ao3ParagraphNode> list : chapterCache.values()) {
            if (list != null) {
                for (Ao3ParagraphNode node : list) {
                    if (node != null && node.hasActiveOrCompletedTranslation()) {
                        result.add(node);
                    }
                }
            }
        }
        return result;
    }

    public synchronized void registerChapterParagraphs(int chapterIndex, List<Ao3ParagraphNode> paragraphs) {
        if (paragraphs != null) {
            chapterCache.put(chapterIndex, paragraphs);
        }
    }

    public synchronized List<Ao3ParagraphNode> getOrInitChapterParagraphs(int chapterIndex, String content) {
        List<Ao3ParagraphNode> items = chapterCache.get(chapterIndex);
        if (items == null) {
            items = ParagraphSplitter.split(chapterIndex, content);
            chapterCache.put(chapterIndex, items);
        }
        return items;
    }

    public synchronized List<Ao3ParagraphNode> collectRangeParagraphs(int firstVisibleChap, int firstVisiblePara,
                                                                      int lastVisibleChap, int lastVisiblePara,
                                                                      int prevN, int nextM,
                                                                      int totalChapters) {
        List<Ao3ParagraphNode> result = new ArrayList<>();

        List<Ao3ParagraphNode> prevList = new ArrayList<>();
        int curChap = firstVisibleChap;
        int curPara = firstVisiblePara - 1;
        int countPrev = 0;
        while (countPrev < prevN && curChap >= 0) {
            List<Ao3ParagraphNode> list = getChapterParagraphs(curChap);
            if (curPara < 0) {
                curChap--;
                if (curChap >= 0) {
                    List<Ao3ParagraphNode> prevChapList = getChapterParagraphs(curChap);
                    curPara = (prevChapList != null) ? prevChapList.size() - 1 : -1;
                }
                continue;
            }
            if (list != null && curPara < list.size()) {
                Ao3ParagraphNode item = list.get(curPara);
                if (item != null && !item.isBlankLine()) {
                    prevList.add(item);
                    countPrev++;
                }
            }
            curPara--;
        }
        Collections.reverse(prevList);
        result.addAll(prevList);

        for (int c = firstVisibleChap; c <= lastVisibleChap; c++) {
            List<Ao3ParagraphNode> list = getChapterParagraphs(c);
            if (list == null) continue;
            int startP = (c == firstVisibleChap) ? Math.max(0, firstVisiblePara) : 0;
            int endP = (c == lastVisibleChap) ? Math.min(list.size() - 1, lastVisiblePara) : list.size() - 1;
            for (int p = startP; p <= endP; p++) {
                Ao3ParagraphNode item = list.get(p);
                if (item != null && !item.isBlankLine()) {
                    result.add(item);
                }
            }
        }

        curChap = lastVisibleChap;
        curPara = lastVisiblePara + 1;
        int countNext = 0;
        while (countNext < nextM && curChap < totalChapters) {
            List<Ao3ParagraphNode> list = getChapterParagraphs(curChap);
            if (list != null && curPara >= list.size()) {
                curChap++;
                curPara = 0;
                continue;
            }
            if (list != null && curPara < list.size()) {
                Ao3ParagraphNode item = list.get(curPara);
                if (item != null && !item.isBlankLine()) {
                    result.add(item);
                    countNext++;
                }
            }
            curPara++;
        }

        return result;
    }

    public synchronized void enqueueViewportParagraphs(int firstVisibleChap, int firstVisiblePara,
                                                       int lastVisibleChap, int lastVisiblePara,
                                                       int totalChapters) {
        int[] counts = TranslationUtils.parseOffscreenCounts(getParaOffscreenCount());
        int prevN = counts[0];
        int nextM = counts[1];

        List<Ao3ParagraphNode> items = collectRangeParagraphs(firstVisibleChap, firstVisiblePara,
                lastVisibleChap, lastVisiblePara, prevN, nextM, totalChapters);

        for (Ao3ParagraphNode item : items) {
            if (item != null && (item.isTranslated() || item.isTranslating() || item.isError())) {
                continue;
            }
            enqueue(item);
        }
    }

    public synchronized void reorderAndPruneViewport(int firstVisible, int lastVisible, int prevN, int nextM, int marginDelta) {
        reorderAndPruneScope(getQueueScopeKey(), firstVisible, lastVisible, prevN, nextM, marginDelta);
    }

    public synchronized void reorderAndPruneCommentDrawerViewport(int firstVisible, int lastVisible, int prevN, int nextM, int marginDelta) {
        reorderAndPruneScope(getCommentDrawerQueueScopeKey(), firstVisible, lastVisible, prevN, nextM, marginDelta);
    }

    private void reorderAndPruneScope(@NonNull String scope, int firstVisible, int lastVisible, int prevN, int nextM, int marginDelta) {
        TranslationScheduler qs = getScheduler();
        if (qs == null) return;
        qs.reorderAndPrune(
                scope,
                task -> ViewportScheduler.isOutsidePruneBoundary(
                        task.getMinPosition(), task.getMaxPosition(),
                        firstVisible, lastVisible, prevN, nextM, marginDelta
                ),
                task -> task.getMinPosition() < 0
                        ? task.getPriority()
                        : ViewportScheduler.calculatePriority(
                                task.getMinPosition(), task.getMaxPosition(),
                                firstVisible, lastVisible
                        )
        );
    }

    public void checkAndEnqueueVisibleReader(@Nullable androidx.recyclerview.widget.RecyclerView recyclerView,
                                             @Nullable androidx.recyclerview.widget.LinearLayoutManager layoutManager) {
        checkAndEnqueueVisibleReader(recyclerView, layoutManager, 1);
    }

    public void checkAndEnqueueVisibleReader(@Nullable androidx.recyclerview.widget.RecyclerView recyclerView,
                                             @Nullable androidx.recyclerview.widget.LinearLayoutManager layoutManager,
                                             int totalChapters) {
        if (!isTranslationActive || recyclerView == null || layoutManager == null) return;

        androidx.recyclerview.widget.RecyclerView.Adapter adapter = recyclerView.getAdapter();
        if (adapter instanceof Ao3RenderEngine) {
            checkAndEnqueueVisibleAo3Nodes(layoutManager, (Ao3RenderEngine) adapter);
            return;
        }

        int firstChapPos = layoutManager.findFirstVisibleItemPosition();
        int lastChapPos = layoutManager.findLastVisibleItemPosition();
        if (firstChapPos != androidx.recyclerview.widget.RecyclerView.NO_POSITION &&
                lastChapPos != androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
            int[] paraRange = resolvePlainTextVisibleParaRange(recyclerView, firstChapPos, lastChapPos);
            enqueueViewportParagraphs(firstChapPos, paraRange[0], lastChapPos, paraRange[1], totalChapters);
        }
    }

    /**
     * 解析纯文本章节视图中当前实际落入 RecyclerView 可见区域内的段落索引区间 [firstVisiblePara, lastVisiblePara]。
     * 若段落子视图尚未完成绑定或测量（例如非双语态首帧前），安全回退至 [0, 50]。
     */
    static int[] resolvePlainTextVisibleParaRange(@NonNull androidx.recyclerview.widget.RecyclerView recyclerView,
                                                  int firstChapPos,
                                                  int lastChapPos) {
        int rvBottom = recyclerView.getHeight();
        if (rvBottom <= 0) {
            return new int[]{0, 50};
        }

        androidx.recyclerview.widget.RecyclerView.ViewHolder firstRawVh =
                recyclerView.findViewHolderForAdapterPosition(firstChapPos);
        androidx.recyclerview.widget.RecyclerView.ViewHolder lastRawVh =
                (firstChapPos == lastChapPos)
                        ? firstRawVh
                        : recyclerView.findViewHolderForAdapterPosition(lastChapPos);

        if (!(firstRawVh instanceof io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder)
                || !(lastRawVh instanceof io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder)) {
            return new int[]{0, 50};
        }

        io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder firstVh =
                (io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder) firstRawVh;
        io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder lastVh =
                (io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine.ChapterViewHolder) lastRawVh;

        if (firstVh.layoutParagraphs == null || firstVh.layoutParagraphs.getVisibility() != android.view.View.VISIBLE
                || firstVh.layoutParagraphs.getChildCount() == 0
                || lastVh.layoutParagraphs == null || lastVh.layoutParagraphs.getVisibility() != android.view.View.VISIBLE
                || lastVh.layoutParagraphs.getChildCount() == 0) {
            return new int[]{0, 50};
        }

        int firstBaseTop = firstVh.itemView.getTop() + firstVh.layoutParagraphs.getTop();
        int firstChildCount = firstVh.layoutParagraphs.getChildCount();
        int firstVisiblePara = -1;
        for (int p = 0; p < firstChildCount; p++) {
            android.view.View pView = firstVh.layoutParagraphs.getChildAt(p);
            int pTop = firstBaseTop + pView.getTop();
            int pBottom = firstBaseTop + pView.getBottom();
            if (pBottom > 0 && pTop < rvBottom) {
                firstVisiblePara = p;
                break;
            }
        }
        if (firstVisiblePara < 0) {
            int lastBottomInFirst = firstBaseTop + firstVh.layoutParagraphs.getChildAt(firstChildCount - 1).getBottom();
            firstVisiblePara = (lastBottomInFirst <= 0) ? firstChildCount : 0;
        }

        int lastBaseTop = lastVh.itemView.getTop() + lastVh.layoutParagraphs.getTop();
        int lastChildCount = lastVh.layoutParagraphs.getChildCount();
        int lastVisiblePara = -1;
        for (int p = lastChildCount - 1; p >= 0; p--) {
            android.view.View pView = lastVh.layoutParagraphs.getChildAt(p);
            int pTop = lastBaseTop + pView.getTop();
            int pBottom = lastBaseTop + pView.getBottom();
            if (pBottom > 0 && pTop < rvBottom) {
                lastVisiblePara = p;
                break;
            }
        }
        if (lastVisiblePara < 0) {
            int firstTopInLast = lastBaseTop + lastVh.layoutParagraphs.getChildAt(0).getTop();
            lastVisiblePara = (firstTopInLast >= rvBottom) ? -1 : (lastChildCount - 1);
        }

        return new int[]{firstVisiblePara, lastVisiblePara};
    }

    public void checkAndEnqueueVisibleAo3Nodes(@NonNull androidx.recyclerview.widget.LinearLayoutManager layoutManager,
                                               @NonNull Ao3RenderEngine engine) {
        if (!isTranslationActive) return;

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == androidx.recyclerview.widget.RecyclerView.NO_POSITION ||
                lastPos == androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
            return;
        }

        checkAndEnqueueVisibleAo3Nodes(firstPos, lastPos, engine);
    }

    public void checkAndEnqueueVisibleAo3Nodes(int firstPos, int lastPos, @NonNull Ao3RenderEngine engine) {
        if (!isTranslationActive) return;

        List<Ao3Node> nodes = engine.getDisplayNodes();
        if (nodes == null || nodes.isEmpty()) return;

        if (engine.getAo3WorkModel() != null && engine.getAo3WorkModel().getWorkId() != null) {
            this.fallbackWorkId = engine.getAo3WorkModel().getWorkId();
        }

        SettingManager sm = getSettingsManager();
        int[] counts = TranslationUtils.parseOffscreenCounts(getParaOffscreenCount());
        int prevN = counts[0];
        int nextM = counts[1];

        // 1. 先对排队中的既有任务根据最新视口进行清洗与权重重排
        reorderAndPruneViewport(firstPos, lastPos, prevN, nextM, 2);

        int totalNodes = nodes.size();
        int startPos = Math.max(0, firstPos - prevN);
        int endPos = Math.min(totalNodes - 1, lastPos + nextM);

        int maxChars = resolveEffectiveBatchChars(sm);

        for (int i = startPos; i <= endPos; i++) {
            if (i < 0 || i >= totalNodes) continue;
            Ao3Node node = nodes.get(i);
            if (node == null || node.isTranslated() || node.isTranslating() || node.isError()) continue;
            if (!node.isTranslationEnabled(sm, settingContext)) continue;

            List<Ao3Node> batchNodes = ViewportScheduler.collectNodeBatch(
                    nodes, i, firstPos, lastPos, prevN, nextM, maxChars,
                    n -> n != null && !n.isTranslated() && !n.isTranslating() && !n.isError() && n.isTranslationEnabled(sm, settingContext)
            );

            if (batchNodes.isEmpty()) continue;

            int batchMinPos = nodes.indexOf(batchNodes.get(0));
            int batchMaxPos = nodes.indexOf(batchNodes.get(batchNodes.size() - 1));

            enqueueBatch(batchNodes, batchMinPos, batchMaxPos, firstPos, lastPos);
        }
    }

    public void checkAndEnqueueVisibleCommentUnits(
            @Nullable androidx.recyclerview.widget.LinearLayoutManager layoutManager,
            @Nullable List<Ao3CommentUnit> units) {
        if (!isTranslationActive || layoutManager == null || units == null || units.isEmpty()) {
            return;
        }

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == androidx.recyclerview.widget.RecyclerView.NO_POSITION ||
                lastPos == androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
            return;
        }

        checkAndEnqueueVisibleCommentUnits(firstPos, lastPos, units);
    }

    public void checkAndEnqueueVisibleCommentUnits(
            int firstPos, int lastPos, @NonNull List<Ao3CommentUnit> units) {
        if (!isTranslationActive || units.isEmpty()) return;

        SettingManager sm = getSettingsManager();
        int[] counts = TranslationUtils.parseOffscreenCounts(getParaOffscreenCount());
        int prevN = counts[0];
        int nextM = counts[1];

        // 1. 使用评论抽屉独立作用域对排队任务进行离屏清洗与重排，避免与正文阅读器互相误杀
        reorderAndPruneCommentDrawerViewport(firstPos, lastPos, prevN, nextM, 2);

        int totalUnits = units.size();
        int visStart = Math.max(0, firstPos);
        int visEnd = Math.min(totalUnits - 1, lastPos);
        int startPos = Math.max(0, firstPos - prevN);
        int endPos = Math.min(totalUnits - 1, lastPos + nextM);
        int maxChars = resolveEffectiveBatchChars(sm);

        // 2. 优先按字符上限打包可见评论，再处理预加载区域，提升 AI 批处理吞吐并加快首屏显现
        if (visStart <= visEnd) {
            enqueueCommentSliceRange(units, visStart, visEnd, firstPos, lastPos, maxChars, sm);
            enqueueCommentSliceRange(units, visEnd + 1, endPos, firstPos, lastPos, maxChars, sm);
            enqueueCommentSliceRange(units, startPos, visStart - 1, firstPos, lastPos, maxChars, sm);
        } else {
            enqueueCommentSliceRange(units, startPos, endPos, firstPos, lastPos, maxChars, sm);
        }
    }

    private void enqueueCommentSliceRange(
            @NonNull List<Ao3CommentUnit> units,
            int rangeStart,
            int rangeEnd,
            int firstPos,
            int lastPos,
            int maxChars,
            @Nullable SettingManager sm) {
        if (rangeStart > rangeEnd) return;
        boolean commentsPartEnabled = TranslationUtils.isPartEnabled(sm, settingContext, "comments");
        if (!commentsPartEnabled) return;

        List<Ao3CommentUnit> currentSlice = new ArrayList<>();
        int currentChars = 0;
        int sliceMinPos = -1;
        int sliceMaxPos = -1;

        for (int i = rangeStart; i <= rangeEnd; i++) {
            Ao3CommentUnit unit = units.get(i);
            boolean eligible = unit != null
                    && !unit.isFullyTranslated(settingContext)
                    && !unit.isTranslating()
                    && !unit.isError();
            if (!eligible) {
                if (!currentSlice.isEmpty()) {
                    enqueueBatch(currentSlice, sliceMinPos, sliceMaxPos, firstPos, lastPos);
                    currentSlice = new ArrayList<>();
                    currentChars = 0;
                    sliceMinPos = -1;
                    sliceMaxPos = -1;
                }
                continue;
            }
            int uChars = getUnitTranslatableCharCount(unit);
            if (!currentSlice.isEmpty() && currentChars + uChars > maxChars) {
                enqueueBatch(currentSlice, sliceMinPos, sliceMaxPos, firstPos, lastPos);
                currentSlice = new ArrayList<>();
                currentChars = 0;
                sliceMinPos = -1;
                sliceMaxPos = -1;
            }
            if (currentSlice.isEmpty()) {
                sliceMinPos = i;
            }
            currentSlice.add(unit);
            sliceMaxPos = i;
            currentChars += uChars;
        }
        if (!currentSlice.isEmpty()) {
            enqueueBatch(currentSlice, sliceMinPos, sliceMaxPos, firstPos, lastPos);
        }
    }

    private int resolveEffectiveBatchChars(@Nullable SettingManager sm) {
        int maxChars = (sm != null)
                ? sm.get(SettingKey.TRANS_PARA_BATCH_CHARS, Integer.class, settingContext, 1000)
                : 1000;
        if (isMachineTranslationEnabled()) {
            maxChars = Math.min(maxChars, 750);
        }
        return Math.max(100, maxChars);
    }

    // ========================================================
    // 2.5 上下文收集与质量档位调度
    // ========================================================

    private void completeBatchWithoutRemoteCall(
            @NonNull List<TranslatableUnit> units,
            @NonNull Map<TranslatableUnit, String> expectedUnitIds,
            @Nullable Runnable onFinish) {
        for (TranslatableUnit unit : units) {
            if (!Objects.equals(unit.getUnitId(), expectedUnitIds.get(unit))) {
                continue;
            }
            unit.setErrorInfo(null);
            unit.setTranslationStatus(TranslationStatus.TRANSLATED);
            notifyUnitStatusChanged(unit);
            String wId = resolveWorkId(unit);
            batchBuffer.enqueue(BatchUpdateBuffer.DeliveredItem.forUnit(unit, wId));
        }
        if (onFinish != null) onFinish.run();
    }

    private void recordParagraphContextTranslation(@Nullable TranslatableUnit unit,
                                                   @Nullable String translation,
                                                   boolean isSessionNew) {
        if (contextProvider == null || !(unit instanceof Ao3Node) || translation == null) return;
        Ao3Node node = (Ao3Node) unit;
        if (node.getNodeType() != Ao3NodeType.PARAGRAPH || node.getChapterIndex() < 0) return;

        String cleanTrans = SimpleStyleCodec.stripAllStyleTags(translation).trim();
        if (cleanTrans.isEmpty()) return;

        if (isSessionNew) {
            sessionTranslatedUnitIds.add(node.getUnitId());
        }
        if (contextProvider.isStructuredDocument()) {
            return;
        }
        long globalOffset = contextProvider.getGlobalOffset(node.getChapterIndex(), (int) node.getStartOffset());
        if (globalOffset >= 0) {
            int origLen = (node instanceof Ao3ParagraphNode && ((Ao3ParagraphNode) node).getOriginalText() != null)
                    ? ((Ao3ParagraphNode) node).getOriginalText().length()
                    : (int) Math.max(0L, node.getEndOffset() - node.getStartOffset());
            if (isSessionNew) {
                contextProvider.recordTranslation(globalOffset, origLen, cleanTrans);
            } else {
                contextProvider.recordHistoricalTranslation(globalOffset, origLen, cleanTrans);
            }
        }
    }

    @Nullable
    private String collectContextForUnits(@NonNull List<TranslatableUnit> units, @NonNull String targetLang) {
        if (contextProvider == null || units.isEmpty() || !isAiTranslationEnabled()) {
            return null;
        }

        Ao3Node leadingNode = null;
        Ao3Node trailingNode = null;
        List<Ao3ParagraphNode> targetParagraphNodes = new ArrayList<>();
        for (TranslatableUnit unit : units) {
            if (unit instanceof Ao3Node) {
                Ao3Node n = (Ao3Node) unit;
                if (n.getNodeType() == Ao3NodeType.PARAGRAPH && n.getChapterIndex() >= 0) {
                    if (leadingNode == null) leadingNode = n;
                    trailingNode = n;
                    if (n instanceof Ao3ParagraphNode && hasVisibleText((Ao3ParagraphNode) n)) {
                        targetParagraphNodes.add((Ao3ParagraphNode) n);
                    }
                }
            }
        }
        if (leadingNode == null || trailingNode == null) {
            return null;
        }

        int tier = getParaQualityTier();
        if (tier == TranslationConstants.QUALITY_LOW) {
            return null;
        }

        boolean includePrev = isParaIncludePrevTranslation();
        String result = null;
        if (tier == TranslationConstants.QUALITY_MEDIUM) {
            result = collectMediumTierContext(leadingNode, trailingNode, targetParagraphNodes, targetLang, includePrev);
        } else if (tier == TranslationConstants.QUALITY_HIGH) {
            result = collectHighTierContext(leadingNode, trailingNode, targetParagraphNodes, targetLang, includePrev);
        }
        return (result != null && !result.trim().isEmpty()) ? result.trim() : null;
    }

    @Nullable
    private String collectMediumTierContext(@NonNull Ao3Node leadingNode,
                                            @NonNull Ao3Node trailingNode,
                                            @NonNull List<Ao3ParagraphNode> targetParagraphNodes,
                                            @NonNull String targetLang,
                                            boolean includePrev) {
        int preWindow = getParaContextWindow();
        int postWindow = getParaContextAfterWindow();
        if (preWindow <= 0 && postWindow <= 0) return null;

        List<String> preSnippets = new ArrayList<>();
        if (preWindow > 0) {
            int curChap = leadingNode.getChapterIndex();
            List<Ao3ParagraphNode> curList = getParagraphsForChapter(curChap);
            int paraIdx = findNodePositionInParagraphs(curList, leadingNode) - 1;
            String prevHeader = resolvePrevTranslationHeader();
            TranslationRepository repo = getRepository();
            Language targetLanguage = Language.from(targetLang);
            String workId = resolveWorkId(leadingNode);
            int needed = preWindow;

            while (needed > 0 && curChap >= 0) {
                if (curList == null || paraIdx < 0) {
                    curChap--;
                    if (curChap < 0) break;
                    curList = getParagraphsForChapter(curChap);
                    paraIdx = (curList != null) ? (curList.size() - 1) : -1;
                    continue;
                }
                Ao3ParagraphNode pNode = curList.get(paraIdx--);
                if (pNode == null) continue;
                String cleanOrig = extractCleanParagraphText(pNode);
                if (cleanOrig == null) continue;

                String trans = includePrev
                        ? resolveExistingParagraphTranslation(pNode, workId, targetLang, targetLanguage, repo)
                        : null;
                preSnippets.add(trans != null ? (cleanOrig + "\n" + prevHeader + "\n" + trans) : cleanOrig);
                needed--;
            }
            Collections.reverse(preSnippets);
        }

        List<String> postSnippets = new ArrayList<>();
        if (postWindow > 0) {
            int curChap = trailingNode.getChapterIndex();
            int totalChapters = contextProvider != null ? contextProvider.getChapterCount() : -1;
            List<Ao3ParagraphNode> curList = getParagraphsForChapter(curChap);
            int paraIdx = findNextPositionInParagraphs(curList, trailingNode);
            int needed = postWindow;
            int emptyChapterStreak = 0;

            while (needed > 0) {
                if (curList == null || paraIdx >= curList.size()) {
                    curChap++;
                    if (totalChapters >= 0 && curChap >= totalChapters) break;
                    curList = getParagraphsForChapter(curChap);
                    if (curList == null) break;
                    if (curList.isEmpty()) {
                        emptyChapterStreak++;
                        if (totalChapters < 0 && emptyChapterStreak >= 2) break;
                    } else {
                        emptyChapterStreak = 0;
                    }
                    paraIdx = 0;
                    continue;
                }
                Ao3ParagraphNode pNode = curList.get(paraIdx++);
                if (pNode == null) continue;
                String cleanOrig = extractCleanParagraphText(pNode);
                if (cleanOrig == null) continue;

                postSnippets.add(cleanOrig);
                needed--;
            }
        }

        String preHeader = resolveContextHeader(R.string.prompt_context_pre_header, "[Previous Context]:");
        String postHeader = resolveContextHeader(R.string.prompt_context_post_header, "[Following Context]:");
        String mergedHeader = resolveContextHeader(R.string.prompt_context_merged_header, "[Context]:");

        boolean mergeWithTarget = (postWindow > TranslationConstants.MEDIUM_POST_MERGE_THRESHOLD)
                && !postSnippets.isEmpty();

        if (mergeWithTarget) {
            List<String> mergedParts = new ArrayList<>(preSnippets.size() + targetParagraphNodes.size() + postSnippets.size());
            mergedParts.addAll(preSnippets);
            for (Ao3ParagraphNode t : targetParagraphNodes) {
                String cleanTarget = extractCleanParagraphText(t);
                if (cleanTarget != null) {
                    mergedParts.add(cleanTarget);
                }
            }
            mergedParts.addAll(postSnippets);
            if (mergedParts.isEmpty()) return null;
            return mergedHeader + "\n" + joinSegments(mergedParts, "\n\n");
        }

        StringBuilder sb = new StringBuilder();
        if (!preSnippets.isEmpty()) {
            sb.append(preHeader).append("\n").append(joinSegments(preSnippets, "\n\n"));
        }
        if (!postSnippets.isEmpty()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(postHeader).append("\n").append(joinSegments(postSnippets, "\n\n"));
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    @Nullable
    private String collectHighTierContext(@NonNull Ao3Node leadingNode,
                                          @NonNull Ao3Node trailingNode,
                                          @NonNull List<Ao3ParagraphNode> targetParagraphNodes,
                                          @NonNull String targetLang,
                                          boolean includePrev) {
        int cacheScope = getParaCacheScope();
        int postScope = getParaPostContextScope();
        int prevLimit = getParaPrevLimit();

        if (contextProvider != null && contextProvider.isStructuredDocument()) {
            return collectStructuredHighTierContext(
                    leadingNode, trailingNode, targetParagraphNodes,
                    cacheScope, postScope, includePrev, prevLimit, targetLang
            );
        }
        if (contextProvider == null) return null;

        contextProvider.syncTranslationContextSettings(includePrev, prevLimit);
        if (includePrev) {
            syncPlainTextHistoricalTranslations(leadingNode, cacheScope, targetLang);
        }

        if (postScope == TranslationConstants.POST_CONTEXT_NONE) {
            String preText = contextProvider.getPrecedingText(
                    leadingNode.getChapterIndex(),
                    (int) leadingNode.getStartOffset(),
                    cacheScope
            );
            if (preText == null || preText.trim().isEmpty()) return null;
            String preHeader = resolveContextHeader(R.string.prompt_context_pre_header, "[Previous Context]:");
            return preHeader + "\n" + preText.trim();
        }

        String mergedText = contextProvider.getHighTierContextRange(
                leadingNode.getChapterIndex(),
                (int) leadingNode.getStartOffset(),
                trailingNode.getChapterIndex(),
                (int) trailingNode.getStartOffset(),
                cacheScope,
                postScope
        );
        if (mergedText == null || mergedText.trim().isEmpty()) return null;
        String mergedHeader = resolveContextHeader(R.string.prompt_context_merged_header, "[Context]:");
        return mergedHeader + "\n" + mergedText.trim();
    }

    @Nullable
    private String collectStructuredHighTierContext(@NonNull Ao3Node leadingNode,
                                                    @NonNull Ao3Node trailingNode,
                                                    @NonNull List<Ao3ParagraphNode> targetParagraphNodes,
                                                    int cacheScope,
                                                    int postScope,
                                                    boolean includePrev,
                                                    int prevLimit,
                                                    @NonNull String targetLang) {
        int leadingChapter = leadingNode.getChapterIndex();
        int startChapter = (cacheScope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) ? leadingChapter : 0;

        List<Ao3ParagraphNode> precedingNodes = new ArrayList<>();
        for (int c = startChapter; c <= leadingChapter; c++) {
            List<Ao3ParagraphNode> chapNodes = getParagraphsForChapter(c);
            if (chapNodes == null) continue;
            if (c < leadingChapter) {
                for (Ao3ParagraphNode p : chapNodes) {
                    if (p != null && hasVisibleText(p)) {
                        precedingNodes.add(p);
                    }
                }
            } else {
                int stopIdx = findNodePositionInParagraphs(chapNodes, leadingNode);
                for (int i = 0; i < stopIdx && i < chapNodes.size(); i++) {
                    Ao3ParagraphNode p = chapNodes.get(i);
                    if (p != null && hasVisibleText(p)) {
                        precedingNodes.add(p);
                    }
                }
            }
        }

        List<Ao3ParagraphNode> postNodes = new ArrayList<>();
        boolean includeTargetInContext = (postScope != TranslationConstants.POST_CONTEXT_NONE);
        if (includeTargetInContext) {
            int trailingChapter = trailingNode.getChapterIndex();
            int totalChapters = contextProvider != null ? contextProvider.getChapterCount() : -1;
            int endChapter = (postScope == TranslationConstants.POST_CONTEXT_CURRENT_CHAPTER)
                    ? trailingChapter
                    : (totalChapters >= 0 ? (totalChapters - 1) : Integer.MAX_VALUE);
            int emptyChapterStreak = 0;

            for (int c = trailingChapter; c <= endChapter; c++) {
                List<Ao3ParagraphNode> chapNodes = getParagraphsForChapter(c);
                if (chapNodes == null) break;
                if (chapNodes.isEmpty()) {
                    emptyChapterStreak++;
                    if (totalChapters < 0 && emptyChapterStreak >= 2) break;
                    continue;
                }
                emptyChapterStreak = 0;
                int startIdx = (c == trailingChapter) ? findNextPositionInParagraphs(chapNodes, trailingNode) : 0;
                for (int i = startIdx; i < chapNodes.size(); i++) {
                    Ao3ParagraphNode p = chapNodes.get(i);
                    if (p != null && hasVisibleText(p)) {
                        postNodes.add(p);
                    }
                }
            }
        }

        if (!includeTargetInContext && precedingNodes.isEmpty()) {
            return null;
        }
        if (includeTargetInContext && precedingNodes.isEmpty() && targetParagraphNodes.isEmpty() && postNodes.isEmpty()) {
            return null;
        }

        Map<Integer, String> resolvedTranslations = new HashMap<>();
        java.util.Set<Integer> historicalIndices = new java.util.HashSet<>();

        if (includePrev && !precedingNodes.isEmpty()) {
            TranslationRepository repo = getRepository();
            Language targetLanguage = Language.from(targetLang);
            String workId = resolveWorkId(leadingNode);

            List<Integer> missingIndices = new ArrayList<>();
            Map<String, List<Integer>> queryByGroup = new LinkedHashMap<>();
            Map<String, String> groupWorkIds = new HashMap<>();
            Map<String, String> groupPrompts = new HashMap<>();
            Map<Integer, String> keyTexts = new HashMap<>();

            for (int i = 0; i < precedingNodes.size(); i++) {
                Ao3ParagraphNode p = precedingNodes.get(i);
                String inMem = getInMemoryParagraphTranslation(p);
                if (inMem != null) {
                    resolvedTranslations.put(i, inMem);
                    if (!sessionTranslatedUnitIds.contains(p.getUnitId())) {
                        historicalIndices.add(i);
                    }
                } else if (repo != null) {
                    String cacheKeyText = resolveParagraphCacheKeyText(p, targetLanguage);
                    if (cacheKeyText != null) {
                        keyTexts.put(i, cacheKeyText);
                        String slotWorkId = p.getWorkIdForSlot(0, workId);
                        String slotPrompt = TranslationUtils.resolveEffectivePromptForCache(
                                getSettingsManager(), settingContext, targetLanguage, cacheKeyText);
                        String groupKey = slotWorkId + "\0" + (slotPrompt != null ? slotPrompt : "");
                        if (!groupWorkIds.containsKey(groupKey)) {
                            groupWorkIds.put(groupKey, slotWorkId);
                            groupPrompts.put(groupKey, slotPrompt);
                        }
                        queryByGroup.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(i);
                        missingIndices.add(i);
                    }
                }
            }

            if (repo != null && !missingIndices.isEmpty()) {
                for (Map.Entry<String, List<Integer>> entry : queryByGroup.entrySet()) {
                    String gKey = entry.getKey();
                    List<Integer> idxs = entry.getValue();
                    List<String> texts = new ArrayList<>(idxs.size());
                    for (int idx : idxs) {
                        texts.add(keyTexts.get(idx));
                    }
                    Map<String, String> hitMap = repo.getTranslationsBatch(
                            texts, groupWorkIds.get(gKey), targetLang, groupPrompts.get(gKey));
                    if (!hitMap.isEmpty()) {
                        for (int idx : idxs) {
                            String rawHit = hitMap.get(keyTexts.get(idx));
                            if (Ao3Node.Data.hasValidTranslation(rawHit)) {
                                String cleanHit = SimpleStyleCodec.stripAllStyleTags(rawHit).trim();
                                if (!cleanHit.isEmpty()) {
                                    resolvedTranslations.put(idx, cleanHit);
                                    historicalIndices.add(idx);
                                }
                            }
                        }
                    }
                }
            }

            if (historicalIndices.size() > prevLimit) {
                List<Integer> sortedHist = new ArrayList<>(historicalIndices);
                Collections.sort(sortedHist);
                int removeCount = sortedHist.size() - prevLimit;
                for (int r = 0; r < removeCount; r++) {
                    resolvedTranslations.remove(sortedHist.get(r));
                }
            }
        }

        String prevHeader = resolvePrevTranslationHeader();
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < precedingNodes.size(); i++) {
            String cleanOrig = extractCleanParagraphText(precedingNodes.get(i));
            if (cleanOrig == null) continue;
            if (body.length() > 0) body.append("\n");
            body.append(cleanOrig);
            String trans = resolvedTranslations.get(i);
            if (trans != null && !trans.isEmpty()) {
                body.append("\n").append(prevHeader).append("\n").append(trans).append("\n");
            }
        }

        if (includeTargetInContext) {
            for (Ao3ParagraphNode t : targetParagraphNodes) {
                String cleanTarget = extractCleanParagraphText(t);
                if (cleanTarget == null) continue;
                if (body.length() > 0) body.append("\n");
                body.append(cleanTarget);
            }
            for (Ao3ParagraphNode post : postNodes) {
                String cleanPost = extractCleanParagraphText(post);
                if (cleanPost == null) continue;
                if (body.length() > 0) body.append("\n");
                body.append(cleanPost);
            }
            if (body.length() == 0) return null;
            String mergedHeader = resolveContextHeader(R.string.prompt_context_merged_header, "[Context]:");
            return mergedHeader + "\n" + body.toString();
        }

        if (body.length() == 0) return null;
        String preHeader = resolveContextHeader(R.string.prompt_context_pre_header, "[Previous Context]:");
        return preHeader + "\n" + body.toString();
    }

    private void syncPlainTextHistoricalTranslations(@NonNull Ao3Node leadingNode,
                                                     int cacheScope,
                                                     @NonNull String targetLang) {
        if (contextProvider == null) return;
        TranslationRepository repo = getRepository();
        int targetChapter = leadingNode.getChapterIndex();
        int startChapter = (cacheScope == TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER) ? targetChapter : 0;
        Language targetLanguage = Language.from(targetLang);
        String workId = resolveWorkId(leadingNode);

        for (int c = startChapter; c <= targetChapter; c++) {
            List<Ao3ParagraphNode> paras = chapterCache.get(c);
            if (paras == null || paras.isEmpty()) continue;
            for (Ao3ParagraphNode p : paras) {
                if (p == null) continue;
                if (c == targetChapter && p.getStartOffset() >= leadingNode.getStartOffset()) {
                    break;
                }
                if (!hasVisibleText(p)) continue;
                String trans = getInMemoryParagraphTranslation(p);
                boolean isSession = sessionTranslatedUnitIds.contains(p.getUnitId());
                if (trans == null && repo != null) {
                    trans = resolveDbParagraphTranslation(p, workId, targetLang, targetLanguage, repo);
                    isSession = false;
                }
                if (trans != null && !isSession) {
                    long globalOffset = contextProvider.getGlobalOffset(p.getChapterIndex(), (int) p.getStartOffset());
                    if (globalOffset >= 0) {
                        int origLen = p.getOriginalText() != null ? p.getOriginalText().length() : 0;
                        contextProvider.recordHistoricalTranslation(globalOffset, origLen, trans);
                    }
                }
            }
        }
    }

    @Nullable
    private List<Ao3ParagraphNode> getParagraphsForChapter(int chapterIndex) {
        if (chapterIndex < 0) return null;
        if (contextProvider != null && contextProvider.isStructuredDocument()) {
            return contextProvider.getChapterParagraphs(chapterIndex);
        }
        List<Ao3ParagraphNode> cached = chapterCache.get(chapterIndex);
        if (cached != null) {
            return cached;
        }
        if (contextProvider != null) {
            String blockContent = contextProvider.getBlockContent(chapterIndex);
            if (blockContent != null) {
                return ParagraphSplitter.split(chapterIndex, blockContent);
            }
        }
        return null;
    }

    private int findNodePositionInParagraphs(@Nullable List<Ao3ParagraphNode> list, @NonNull Ao3Node target) {
        if (list == null || list.isEmpty()) return 0;
        for (int i = 0; i < list.size(); i++) {
            Ao3ParagraphNode p = list.get(i);
            if (p == null) continue;
            if (p == target
                    || Objects.equals(p.getUnitId(), target.getUnitId())
                    || (p.getChapterIndex() == target.getChapterIndex() && p.getStartOffset() == target.getStartOffset())) {
                return i;
            }
        }
        int pos = 0;
        for (int i = 0; i < list.size(); i++) {
            Ao3ParagraphNode p = list.get(i);
            if (p != null && p.getStartOffset() < target.getStartOffset()) {
                pos = i + 1;
            }
        }
        return pos;
    }

    private int findNextPositionInParagraphs(@Nullable List<Ao3ParagraphNode> list, @NonNull Ao3Node target) {
        if (list == null || list.isEmpty()) return 0;
        for (int i = 0; i < list.size(); i++) {
            Ao3ParagraphNode p = list.get(i);
            if (p == null) continue;
            if (p == target
                    || Objects.equals(p.getUnitId(), target.getUnitId())
                    || (p.getChapterIndex() == target.getChapterIndex() && p.getStartOffset() == target.getStartOffset())) {
                return i + 1;
            }
        }
        for (int i = 0; i < list.size(); i++) {
            Ao3ParagraphNode p = list.get(i);
            if (p != null && p.getStartOffset() > target.getStartOffset()) {
                return i;
            }
        }
        return list.size();
    }

    @Nullable
    private String extractCleanParagraphText(@Nullable Ao3ParagraphNode pNode) {
        if (pNode == null) return null;
        CharSequence origSeq = pNode.getOriginalText();
        if (origSeq == null) return null;
        String clean = SimpleStyleCodec.stripAllStyleTags(origSeq.toString());
        if (clean == null) return null;
        String trimmed = clean.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @NonNull
    private String joinSegments(@NonNull List<String> segments, @NonNull String separator) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            if (i > 0) sb.append(separator);
            sb.append(segments.get(i));
        }
        return sb.toString();
    }

    private boolean hasVisibleText(@NonNull Ao3ParagraphNode p) {
        CharSequence orig = p.getOriginalText();
        if (orig == null) return false;
        String clean = SimpleStyleCodec.stripAllStyleTags(orig.toString());
        return clean != null && !clean.trim().isEmpty();
    }

    @Nullable
    private String getInMemoryParagraphTranslation(@NonNull Ao3ParagraphNode p) {
        Ao3ParagraphNode.Data transData = p.getTranslationData();
        CharSequence transSeq = transData != null ? transData.getText() : null;
        if (transSeq == null || !Ao3Node.Data.hasValidTranslation(transSeq)) {
            return null;
        }
        String clean = SimpleStyleCodec.stripAllStyleTags(transSeq.toString()).trim();
        return clean.isEmpty() ? null : clean;
    }

    @Nullable
    private String resolveDbParagraphTranslation(@NonNull Ao3ParagraphNode p,
                                                 @Nullable String fallbackWId,
                                                 @NonNull String targetLang,
                                                 @NonNull Language targetLanguage,
                                                 @NonNull TranslationRepository repo) {
        String cacheKeyText = resolveParagraphCacheKeyText(p, targetLanguage);
        if (cacheKeyText == null) return null;
        String slotWorkId = p.getWorkIdForSlot(0, fallbackWId);
        String slotPrompt = TranslationUtils.resolveEffectivePromptForCache(
                getSettingsManager(), settingContext, targetLanguage, cacheKeyText);
        String rawHit = repo.getTranslation(cacheKeyText, slotWorkId, targetLang, slotPrompt);
        if (!Ao3Node.Data.hasValidTranslation(rawHit)) return null;
        String clean = SimpleStyleCodec.stripAllStyleTags(rawHit).trim();
        return clean.isEmpty() ? null : clean;
    }

    @Nullable
    private String resolveExistingParagraphTranslation(@NonNull Ao3ParagraphNode p,
                                                       @Nullable String fallbackWId,
                                                       @NonNull String targetLang,
                                                       @NonNull Language targetLanguage,
                                                       @Nullable TranslationRepository repo) {
        String inMem = getInMemoryParagraphTranslation(p);
        if (inMem != null) return inMem;
        if (repo == null) return null;
        return resolveDbParagraphTranslation(p, fallbackWId, targetLang, targetLanguage, repo);
    }

    @Nullable
    private String resolveParagraphCacheKeyText(@NonNull Ao3ParagraphNode node, @NonNull Language targetLanguage) {
        Ao3ParagraphNode.Data orig = node.getOriginalData();
        if (orig == null) return null;
        List<String> texts = orig.getTranslatableTexts(null, targetLanguage, settingContext);
        return (texts != null && !texts.isEmpty()) ? texts.get(0) : null;
    }

    @NonNull
    private String resolvePrevTranslationHeader() {
        return resolveContextHeader(R.string.prompt_context_prev_translation_header, "[Previous Translation Reference]");
    }

    @NonNull
    private String resolveContextHeader(@androidx.annotation.StringRes int resId, @NonNull String fallback) {
        android.content.Context ctx = AppServices.getLocalizedAppContext();
        if (ctx != null) {
            try {
                String value = ctx.getString(resId);
                if (value != null && !value.trim().isEmpty()) {
                    return value.trim();
                }
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    // ========================================================
    // 3. 配置与参数查询
    // ========================================================

    public int getParaQualityTier() {
        SettingManager sm = getSettingsManager();
        int tier = sm != null
                ? sm.get(SettingKey.TRANS_PARA_QUALITY_TIER, Integer.class, settingContext, TranslationConstants.QUALITY_MEDIUM)
                : TranslationConstants.QUALITY_MEDIUM;
        if (tier != TranslationConstants.QUALITY_LOW
                && tier != TranslationConstants.QUALITY_MEDIUM
                && tier != TranslationConstants.QUALITY_HIGH) {
            return TranslationConstants.QUALITY_MEDIUM;
        }
        return tier;
    }

    public int getParaContextWindow() {
        SettingManager sm = getSettingsManager();
        int val = sm != null
                ? sm.get(SettingKey.TRANS_PARA_CONTEXT_WINDOW, Integer.class, settingContext, 2)
                : 2;
        return Math.max(0, val);
    }

    public int getParaContextAfterWindow() {
        SettingManager sm = getSettingsManager();
        int val = sm != null
                ? sm.get(SettingKey.TRANS_PARA_CONTEXT_AFTER_WINDOW, Integer.class, settingContext, 2)
                : 2;
        return Math.max(0, val);
    }

    public int getParaCacheScope() {
        SettingManager sm = getSettingsManager();
        int scope = sm != null
                ? sm.get(SettingKey.TRANS_PARA_CACHE_SCOPE, Integer.class, settingContext, TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER)
                : TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER;
        return (scope == TranslationConstants.CACHE_SCOPE_FULL_BOOK)
                ? TranslationConstants.CACHE_SCOPE_FULL_BOOK
                : TranslationConstants.CACHE_SCOPE_CURRENT_CHAPTER;
    }

    public int getParaPostContextScope() {
        SettingManager sm = getSettingsManager();
        int scope = sm != null
                ? sm.get(SettingKey.TRANS_PARA_POST_CONTEXT_SCOPE, Integer.class, settingContext, TranslationConstants.POST_CONTEXT_NONE)
                : TranslationConstants.POST_CONTEXT_NONE;
        if (scope != TranslationConstants.POST_CONTEXT_CURRENT_CHAPTER
                && scope != TranslationConstants.POST_CONTEXT_FULL_BOOK) {
            return TranslationConstants.POST_CONTEXT_NONE;
        }
        return scope;
    }

    public boolean isParaIncludePrevTranslation() {
        SettingManager sm = getSettingsManager();
        return sm == null || Boolean.TRUE.equals(
                sm.get(SettingKey.TRANS_PARA_INCLUDE_PREV, Boolean.class, settingContext, true));
    }

    public int getParaPrevLimit() {
        SettingManager sm = getSettingsManager();
        int limit = sm != null
                ? sm.get(SettingKey.TRANS_PARA_PREV_LIMIT, Integer.class, settingContext, 50)
                : 50;
        return Math.max(1, limit);
    }

    private String getParaTargetLang() {
        return TranslationUtils.resolveEffectiveTargetLanguageCode(getSettingsManager(), settingContext);
    }

    public String resolvePrompt() {
        return resolvePrompt(null);
    }

    public String resolvePrompt(@Nullable Language targetLang) {
        return TranslationUtils.resolvePrompt(getSettingsManager(), settingContext, targetLang);
    }

    private String getParaOffscreenCount() {
        SettingManager sm = getSettingsManager();
        return sm != null ? sm.get(SettingKey.TRANS_PARA_OFFSCREEN_COUNT, String.class, settingContext, "1,2") : "1,2";
    }
}
