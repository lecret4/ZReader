package io.github.lecret4.zreader.translation.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.log.ErrorLogManager;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.protocol.XmlSlotProtocol;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;

/**
 * AI 翻译服务结构化聚合包装器 (AggregatedAiTranslationService)
 * <p>
 * 采用装饰器模式（Decorator Pattern），包装底层纯文本 AI 翻译服务（如 OpenAITranslationService）：
 * 1. 当收到单条文本请求时，直接委托给底层服务；
 * 2. 当收到批量文本请求时，通过 XmlSlotProtocol 打包为无标点编号标签（{@code <item0>...</item0>}）发起请求；
 * 3. 收到响应后执行结构审计：若完全匹配则直接还原输出；若存在少数孤立缺标签且有游离文本证实未发生跨段吞并，
 *    则先采纳已解析项并仅对缺失项单条补孔；其余异常一律保守触发二分拆半降级重试（全部子请求均经由 TranslationQueue 限流调度），
 *    同时通过 ProgressiveTranslationCallback 渐进交付已完成的切片结果。
 */
public class AggregatedAiTranslationService implements ITranslationService {

    private static final String SUB_TASK_PREFIX = "ai-sub:";

    private final ITranslationService delegate;
    @Nullable
    private final TranslationQueue requestQueue;

    public AggregatedAiTranslationService(@NonNull ITranslationService delegate) {
        this(delegate, null);
    }

    public AggregatedAiTranslationService(@NonNull ITranslationService delegate,
                                          @Nullable TranslationQueue requestQueue) {
        this.delegate = delegate;
        this.requestQueue = requestQueue;
    }

    public ITranslationService getDelegate() {
        return delegate;
    }

    @Override
    public String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return delegate.validatePrerequisites(settingCtx);
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        delegate.fetchModels(settingCtx, callback);
    }

    @Override
    public void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {
        delegate.testAvailability(settingCtx, callback);
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          @Nullable Language sourceLang,
                          @NonNull Language targetLang,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        SimpleStyleCodec.WholeStyleExtraction extraction = SimpleStyleCodec.extractWholeParagraphStyles(sourceText);
        String effectivePrompt = resolveSingleItemPrompt(settingCtx, targetLang, systemPrompt, extraction.strippedText);

        delegate.translate(settingCtx, sourceLang, targetLang, extraction.strippedText, contextText, effectivePrompt,
                new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        callback.onSuccess(finalizeSlotTranslation(
                                extraction.strippedText, result, extraction.wholeStyleMask));
                    }

                    @Override
                    public void onError(String error, Throwable throwable) {
                        callback.onError(error, throwable);
                    }
                });
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(AppServices.getSettingManager(), settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(AppServices.getSettingManager(), settingCtx);
        translate(settingCtx, source, target, sourceText, contextText, systemPrompt, callback);
    }

    @Override
    public void translateBatch(@Nullable SettingContext settingCtx,
                                @Nullable Language sourceLang,
                                @NonNull Language targetLang,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        if (sourceTexts.isEmpty()) {
            callback.onSuccess(Collections.emptyList());
            return;
        }

        if (sourceTexts.size() == 1) {
            translate(settingCtx, sourceLang, targetLang, sourceTexts.get(0), contextText, systemPrompt,
                    new TranslationCallback<String>() {
                        @Override
                        public void onSuccess(String result) {
                            callback.onSuccess(Collections.singletonList(result != null ? result : ""));
                        }

                        @Override
                        public void onError(String error, Throwable throwable) {
                            callback.onError(error, throwable);
                        }
                    });
            return;
        }

        int totalCount = sourceTexts.size();
        List<SimpleStyleCodec.WholeStyleExtraction> extractions = new ArrayList<>(totalCount);
        List<String> strippedTexts = new ArrayList<>(totalCount);
        for (String src : sourceTexts) {
            SimpleStyleCodec.WholeStyleExtraction ext = SimpleStyleCodec.extractWholeParagraphStyles(src);
            extractions.add(ext);
            strippedTexts.add(ext.strippedText);
        }

        RateLimitedBatchDispatcher.Context dispatchCtx =
                RateLimitedBatchDispatcher.createContext(requestQueue, settingCtx);

        translateSliceRecursive(
                settingCtx, sourceLang, targetLang,
                strippedTexts, extractions,
                0, totalCount,
                contextText, systemPrompt,
                dispatchCtx, callback, callback
        );
    }

    @Override
    public void translateBatch(@Nullable SettingContext settingCtx,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(AppServices.getSettingManager(), settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(AppServices.getSettingManager(), settingCtx);
        translateBatch(settingCtx, source, target, sourceTexts, contextText, systemPrompt, callback);
    }

    private void translateSliceRecursive(@Nullable SettingContext settingCtx,
                                         @Nullable Language sourceLang,
                                         @NonNull Language targetLang,
                                         @NonNull List<String> allStripped,
                                         @NonNull List<SimpleStyleCodec.WholeStyleExtraction> allExtractions,
                                         int offset,
                                         int len,
                                         @Nullable String contextText,
                                         @Nullable String baseSystemPrompt,
                                         @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                          @NonNull TranslationCallback<List<String>> rootCallback,
                                         @NonNull TranslationCallback<List<String>> sliceCallback) {
        if (dispatchCtx.isAborted()) {
            String msg = UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
            sliceCallback.onError(msg, new CancellationException(msg));
            return;
        }
        if (len == 1) {
            translateSingleSlotInBatch(
                    settingCtx, sourceLang, targetLang,
                    allStripped.get(offset), allExtractions.get(offset),
                    offset, allStripped.size(),
                    contextText, baseSystemPrompt,
                    dispatchCtx, rootCallback, sliceCallback
            );
            return;
        }

        List<String> sliceStripped = allStripped.subList(offset, offset + len);
        boolean anyInlineStyle = false;
        for (String s : sliceStripped) {
            if (SimpleStyleCodec.hasAnyStyleTag(s)) {
                anyInlineStyle = true;
                break;
            }
        }

        String xmlPrompt = XmlSlotProtocol.buildPrompt(sliceStripped);
        SettingManager sm = AppServices.getSettingManager();
        String batchAppend = TranslationUtils.resolveBatchPrompt(sm, settingCtx, targetLang);
        String augmentedSystemPrompt = appendPromptSection(baseSystemPrompt, batchAppend);
        if (anyInlineStyle) {
            String retainAppend = TranslationUtils.resolveRetainStylesPrompt(sm, settingCtx, targetLang);
            augmentedSystemPrompt = appendPromptSection(augmentedSystemPrompt, retainAppend);
        }

        RateLimitedBatchDispatcher.dispatchTranslate(
                dispatchCtx, delegate, SUB_TASK_PREFIX,
                settingCtx, sourceLang, targetLang,
                xmlPrompt, contextText, augmentedSystemPrompt,
                new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String rawResult) {
                        XmlSlotProtocol.ParseResult audit = XmlSlotProtocol.parseWithAudit(rawResult, len);
                        if (audit.isExactSuccess()) {
                            List<String> parsed = audit.toOrderedListOrThrow();
                            List<String> restored = new ArrayList<>(len);
                            for (int i = 0; i < len; i++) {
                                restored.add(finalizeSlotTranslation(
                                        sliceStripped.get(i),
                                        parsed.get(i),
                                        allExtractions.get(offset + i).wholeStyleMask));
                            }
                            if (len < allStripped.size()) {
                                notifyChunkSuccess(rootCallback, offset, restored);
                            }
                            sliceCallback.onSuccess(restored);
                            return;
                        }

                        if (audit.canSafelyRecoverPartial(sliceStripped)) {
                            List<Integer> missingIds = audit.getMissingIds();
                            UiText reason = UiText.res(
                                    R.string.trans_err_xml_partial_recovered,
                                    audit.buildDiagnosticUiText(),
                                    String.valueOf(missingIds));
                            ErrorLogManager.getInstance().recordTranslationAggregationFailure(
                                    UiText.res(R.string.error_src_ai_aggregation), reason, xmlPrompt, rawResult);

                            String[] partialRestored = new String[len];
                            for (int i = 0; i < len; i++) {
                                String itemVal = audit.getItems().get(i);
                                if (itemVal != null) {
                                    partialRestored[i] = finalizeSlotTranslation(
                                            sliceStripped.get(i),
                                            itemVal,
                                            allExtractions.get(offset + i).wholeStyleMask);
                                }
                            }
                            emitContiguousResolvedRuns(rootCallback, offset, partialRestored);
                            recoverMissingSlotsSequentially(
                                    settingCtx, sourceLang, targetLang,
                                    allStripped, allExtractions, offset,
                                    partialRestored, missingIds, 0,
                                    contextText, baseSystemPrompt,
                                    dispatchCtx, rootCallback, sliceCallback
                            );
                            return;
                        }

                        int mid = len / 2;
                        UiText reason = UiText.res(
                                R.string.trans_err_xml_bisect_retry,
                                audit.buildDiagnosticUiText(),
                                mid,
                                len - mid);
                        ErrorLogManager.getInstance().recordTranslationAggregationFailure(
                                UiText.res(R.string.error_src_ai_aggregation), reason, xmlPrompt, rawResult);

                        translateSliceRecursive(
                                settingCtx, sourceLang, targetLang,
                                allStripped, allExtractions,
                                offset, mid,
                                contextText, baseSystemPrompt,
                                dispatchCtx, rootCallback,
                                new TranslationCallback<List<String>>() {
                                    @Override
                                    public void onSuccess(List<String> leftResult) {
                                        translateSliceRecursive(
                                                settingCtx, sourceLang, targetLang,
                                                allStripped, allExtractions,
                                                offset + mid, len - mid,
                                                contextText, baseSystemPrompt,
                                                dispatchCtx, rootCallback,
                                                new TranslationCallback<List<String>>() {
                                                    @Override
                                                    public void onSuccess(List<String> rightResult) {
                                                        List<String> combined = new ArrayList<>(len);
                                                        combined.addAll(leftResult);
                                                        combined.addAll(rightResult);
                                                        sliceCallback.onSuccess(combined);
                                                    }

                                                    @Override
                                                    public void onError(String error, Throwable throwable) {
                                                        sliceCallback.onError(error, throwable);
                                                    }
                                                }
                                        );
                                    }

                                    @Override
                                    public void onError(String error, Throwable throwable) {
                                        sliceCallback.onError(error, throwable);
                                    }
                                }
                        );
                    }

                    @Override
                    public void onError(String error, Throwable throwable) {
                        sliceCallback.onError(error, throwable);
                    }
                }
        );
    }

    private void recoverMissingSlotsSequentially(@Nullable SettingContext settingCtx,
                                                 @Nullable Language sourceLang,
                                                 @NonNull Language targetLang,
                                                 @NonNull List<String> allStripped,
                                                 @NonNull List<SimpleStyleCodec.WholeStyleExtraction> allExtractions,
                                                 int sliceOffset,
                                                 @NonNull String[] partialRestored,
                                                 @NonNull List<Integer> missingIds,
                                                 int missingCursor,
                                                 @Nullable String contextText,
                                                 @Nullable String baseSystemPrompt,
                                                 @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                                 @NonNull TranslationCallback<List<String>> rootCallback,
                                                 @NonNull TranslationCallback<List<String>> sliceCallback) {
        if (missingCursor >= missingIds.size()) {
            sliceCallback.onSuccess(new ArrayList<>(Arrays.asList(partialRestored)));
            return;
        }
        if (dispatchCtx.isAborted()) {
            String msg = UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
            sliceCallback.onError(msg, new CancellationException(msg));
            return;
        }

        int localIdx = missingIds.get(missingCursor);
        int globalIdx = sliceOffset + localIdx;
        translateSingleSlotInBatch(
                settingCtx, sourceLang, targetLang,
                allStripped.get(globalIdx), allExtractions.get(globalIdx),
                globalIdx, allStripped.size(),
                contextText, baseSystemPrompt,
                dispatchCtx, rootCallback,
                new TranslationCallback<List<String>>() {
                    @Override
                    public void onSuccess(List<String> singleResult) {
                        partialRestored[localIdx] = singleResult.isEmpty() ? "" : singleResult.get(0);
                        recoverMissingSlotsSequentially(
                                settingCtx, sourceLang, targetLang,
                                allStripped, allExtractions, sliceOffset,
                                partialRestored, missingIds, missingCursor + 1,
                                contextText, baseSystemPrompt,
                                dispatchCtx, rootCallback, sliceCallback
                        );
                    }

                    @Override
                    public void onError(String error, Throwable throwable) {
                        sliceCallback.onError(error, throwable);
                    }
                }
        );
    }

    private void translateSingleSlotInBatch(@Nullable SettingContext settingCtx,
                                            @Nullable Language sourceLang,
                                            @NonNull Language targetLang,
                                            @NonNull String strippedText,
                                            @NonNull SimpleStyleCodec.WholeStyleExtraction extraction,
                                            int globalIndex,
                                            int totalCount,
                                            @Nullable String contextText,
                                            @Nullable String baseSystemPrompt,
                                            @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                            @NonNull TranslationCallback<List<String>> rootCallback,
                                            @NonNull TranslationCallback<List<String>> singleCallback) {
        String effectivePrompt = resolveSingleItemPrompt(settingCtx, targetLang, baseSystemPrompt, strippedText);
        RateLimitedBatchDispatcher.dispatchTranslate(
                dispatchCtx, delegate, SUB_TASK_PREFIX,
                settingCtx, sourceLang, targetLang,
                strippedText, contextText, effectivePrompt,
                new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        String restored = finalizeSlotTranslation(
                                strippedText, result, extraction.wholeStyleMask);
                        List<String> list = Collections.singletonList(restored);
                        if (totalCount > 1) {
                            notifyChunkSuccess(rootCallback, globalIndex, list);
                        }
                        singleCallback.onSuccess(list);
                    }

                    @Override
                    public void onError(String error, Throwable throwable) {
                        singleCallback.onError(error, throwable);
                    }
                }
        );
    }

    @NonNull
    private static String finalizeSlotTranslation(@NonNull String strippedSource,
                                                  @Nullable String rawTranslation,
                                                  int wholeStyleMask) {
        String repaired = SimpleStyleCodec.repairAiTranslationTags(strippedSource, rawTranslation);
        return SimpleStyleCodec.wrapWholeStyles(repaired, wholeStyleMask);
    }

    @Nullable
    private static String resolveSingleItemPrompt(@Nullable SettingContext settingCtx,
                                                  @NonNull Language targetLang,
                                                  @Nullable String basePrompt,
                                                  @NonNull String strippedText) {
        if (!SimpleStyleCodec.hasAnyStyleTag(strippedText)) {
            return basePrompt;
        }
        SettingManager sm = AppServices.getSettingManager();
        String retainAppend = TranslationUtils.resolveRetainStylesPrompt(sm, settingCtx, targetLang);
        return appendPromptSection(basePrompt, retainAppend);
    }

    private static void emitContiguousResolvedRuns(@NonNull TranslationCallback<List<String>> rootCallback,
                                                   int baseOffset,
                                                   @NonNull String[] partialRestored) {
        if (!(rootCallback instanceof ProgressiveTranslationCallback)) {
            return;
        }
        int runStart = -1;
        for (int i = 0; i <= partialRestored.length; i++) {
            boolean present = (i < partialRestored.length && partialRestored[i] != null);
            if (present && runStart < 0) {
                runStart = i;
            } else if (!present && runStart >= 0) {
                List<String> run = new ArrayList<>(i - runStart);
                for (int j = runStart; j < i; j++) {
                    run.add(partialRestored[j]);
                }
                notifyChunkSuccess(rootCallback, baseOffset + runStart, run);
                runStart = -1;
            }
        }
    }

    private static void notifyChunkSuccess(@NonNull TranslationCallback<List<String>> callback,
                                           int offsetInBatch,
                                           @NonNull List<String> chunkResults) {
        if (callback instanceof ProgressiveTranslationCallback && !chunkResults.isEmpty()) {
            try {
                ((ProgressiveTranslationCallback) callback).onChunkSuccess(offsetInBatch, chunkResults);
            } catch (Throwable ignored) {
            }
        }
    }

    @NonNull
    private static String appendPromptSection(@Nullable String base, @Nullable String addition) {
        boolean hasBase = base != null && !base.trim().isEmpty();
        boolean hasAdd = addition != null && !addition.trim().isEmpty();
        if (!hasAdd) {
            return base != null ? base : "";
        }
        return hasBase ? (base.trim() + "\n\n" + addition.trim()) : addition.trim();
    }
}
