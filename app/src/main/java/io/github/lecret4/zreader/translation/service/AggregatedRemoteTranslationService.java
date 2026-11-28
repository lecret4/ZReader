package io.github.lecret4.zreader.translation.service;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.protocol.MachineTranslationSlotProtocol;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;

/**
 * 远程机器翻译聚合包装器 (AggregatedRemoteTranslationService)
 * <p>
 * 采用装饰器模式（Decorator Pattern），包装底层纯文本远程机翻服务（如 GoogleGtxTranslationService、BingWebTranslationService）：
 * 1. 当收到单条文本请求时，直接委托给底层服务；
 * 2. 当收到批量文本请求时，自动按安全上限（600字符及条目上限）切分成若干子切片，通过 MachineTranslationSlotProtocol 结构化打包并发起请求；
 * 3. 收到响应后，自动拆分还原并执行条目完整性校验；若期望条目数与实际成功解析条目数不符（或槽位解析异常），
 *    则静默进行一次降级重试：不再聚合，将本次失败切片的条目经由统一速率限制队列逐条请求；若拆分后的单条翻译仍失败，则照常触发 onError。
 */
public class AggregatedRemoteTranslationService implements ITranslationService {

    private static final String TAG = "AggregatedRemote";
    private static final int MAX_CHUNK_CHARS = 600;
    private static final int BING_MAX_CHUNK_ITEMS = 5;
    private static final int DEFAULT_MAX_CHUNK_ITEMS = 15;

    private final ITranslationService delegate;
    @Nullable
    private final TranslationQueue requestQueue;

    public AggregatedRemoteTranslationService(@NonNull ITranslationService delegate) {
        this(delegate, null);
    }

    public AggregatedRemoteTranslationService(@NonNull ITranslationService delegate,
                                              @Nullable TranslationQueue requestQueue) {
        this.delegate = delegate;
        this.requestQueue = requestQueue;
    }

    public ITranslationService getDelegate() {
        return delegate;
    }

    public int getMaxChunkItems() {
        if (delegate instanceof BingWebTranslationService
                || (delegate != null && delegate.getClass().getSimpleName().toLowerCase().contains("bing"))) {
            return BING_MAX_CHUNK_ITEMS;
        }
        return DEFAULT_MAX_CHUNK_ITEMS;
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
        String pureText = SimpleStyleCodec.stripAllStyleTags(extraction.strippedText);
        delegate.translate(settingCtx, sourceLang, targetLang, pureText, contextText, systemPrompt, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                callback.onSuccess(SimpleStyleCodec.wrapWholeStyles(result, extraction.wholeStyleMask));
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

        // 机器翻译服务一律剥离整段外层样式并清空所有残余内联标签，翻译完成后仅恢复整段外层样式
        List<SimpleStyleCodec.WholeStyleExtraction> extractions = new ArrayList<>(sourceTexts.size());
        int maxChunkItems = getMaxChunkItems();
        List<List<String>> chunks = new ArrayList<>();
        List<String> curChunk = new ArrayList<>();
        int curChars = 0;

        for (String text : sourceTexts) {
            SimpleStyleCodec.WholeStyleExtraction extraction = SimpleStyleCodec.extractWholeParagraphStyles(text);
            extractions.add(extraction);
            String pureText = SimpleStyleCodec.stripAllStyleTags(extraction.strippedText);

            int textLen = pureText.length();
            boolean chunkFull = !curChunk.isEmpty() && (
                    curChunk.size() >= maxChunkItems
                    || (curChars + textLen + MachineTranslationSlotProtocol.DELIMITER.length() > MAX_CHUNK_CHARS)
            );
            if (chunkFull) {
                chunks.add(curChunk);
                curChunk = new ArrayList<>();
                curChars = 0;
            }
            curChunk.add(pureText);
            curChars += textLen + MachineTranslationSlotProtocol.DELIMITER.length();
        }
        if (!curChunk.isEmpty()) {
            chunks.add(curChunk);
        }

        RateLimitedBatchDispatcher.Context dispatchCtx =
                RateLimitedBatchDispatcher.createContext(requestQueue, settingCtx);

        if (chunks.size() == 1) {
            translateSingleChunk(settingCtx, sourceLang, targetLang, chunks.get(0), 0, extractions, contextText, systemPrompt, dispatchCtx, new TranslationCallback<List<String>>() {
                @Override
                public void onSuccess(List<String> result) {
                    if (callback instanceof ProgressiveTranslationCallback) {
                        try {
                            ((ProgressiveTranslationCallback) callback).onChunkSuccess(0, result);
                        } catch (Throwable t) {
                            logW("onChunkSuccess error: " + t.getMessage(), t);
                        }
                    }
                    callback.onSuccess(result);
                }

                @Override
                public void onError(String error, Throwable throwable) {
                    callback.onError(error, throwable);
                }
            });
        } else {
            translateChunksSequentially(settingCtx, sourceLang, targetLang, chunks, 0, extractions, new ArrayList<>(sourceTexts.size()), contextText, systemPrompt, dispatchCtx, callback);
        }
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

    private void translateSingleChunk(@Nullable SettingContext settingCtx,
                                      @Nullable Language sourceLang,
                                      @NonNull Language targetLang,
                                      @NonNull List<String> chunk,
                                      int baseOffset,
                                      @NonNull List<SimpleStyleCodec.WholeStyleExtraction> extractions,
                                      @Nullable String contextText,
                                      @Nullable String systemPrompt,
                                      @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                      @NonNull TranslationCallback<List<String>> callback) {
        if (chunk.size() == 1) {
            RateLimitedBatchDispatcher.dispatchTranslate(dispatchCtx, delegate, "remote-sub:", settingCtx, sourceLang, targetLang, chunk.get(0), contextText, systemPrompt, new TranslationCallback<String>() {
                @Override
                public void onSuccess(String result) {
                    String restored = SimpleStyleCodec.wrapWholeStyles(
                            result != null ? result : "", extractions.get(baseOffset).wholeStyleMask);
                    callback.onSuccess(Collections.singletonList(restored));
                }

                @Override
                public void onError(String error, Throwable throwable) {
                    callback.onError(error, throwable);
                }
            });
            return;
        }

        String prompt = MachineTranslationSlotProtocol.buildPrompt(chunk);

        RateLimitedBatchDispatcher.dispatchTranslate(dispatchCtx, delegate, "remote-sub:", settingCtx, sourceLang, targetLang, prompt, contextText, systemPrompt, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                try {
                    List<String> parsed = MachineTranslationSlotProtocol.parseResponse(result, chunk.size());
                    List<String> restored = new ArrayList<>(parsed.size());
                    for (int j = 0; j < parsed.size(); j++) {
                        restored.add(SimpleStyleCodec.wrapWholeStyles(
                                parsed.get(j), extractions.get(baseOffset + j).wholeStyleMask));
                    }
                    callback.onSuccess(restored);
                } catch (MachineTranslationSlotProtocol.SlotMismatchException e) {
                    io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordTranslationAggregationFailure(
                            UiText.res(R.string.error_src_machine_aggregation),
                            e.getUiText(), prompt, result);
                    logW("切片槽位解析条目数不符，静默降级为逐条翻译: " + e.getMessage(), null);
                    if (dispatchCtx.isAborted()) {
                        String msg = UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
                        callback.onError(msg, new CancellationException(msg));
                        return;
                    }
                    fallbackItemsSequentially(
                            settingCtx, sourceLang, targetLang,
                            chunk, 0, baseOffset, extractions,
                            new ArrayList<>(chunk.size()),
                            contextText, systemPrompt, dispatchCtx, callback
                    );
                }
            }

            @Override
            public void onError(String error, Throwable throwable) {
                callback.onError(error, throwable);
            }
        });
    }

    /**
     * 当聚合解析的条目数与期望不符时，对本次切片的条目执行一次不聚合的逐条降级请求，
     * 所有拆分子请求均通过统一翻译队列执行，严格遵守速率限制；若单条仍失败则照常上报错误。
     */
    private void fallbackItemsSequentially(@Nullable SettingContext settingCtx,
                                           @Nullable Language sourceLang,
                                           @NonNull Language targetLang,
                                           @NonNull List<String> chunk,
                                           int itemIndex,
                                           int baseOffset,
                                           @NonNull List<SimpleStyleCodec.WholeStyleExtraction> extractions,
                                           @NonNull List<String> restoredResults,
                                           @Nullable String contextText,
                                           @Nullable String systemPrompt,
                                           @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                           @NonNull TranslationCallback<List<String>> callback) {
        if (itemIndex >= chunk.size()) {
            callback.onSuccess(restoredResults);
            return;
        }
        if (dispatchCtx.isAborted()) {
            String msg = UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
            callback.onError(msg, new CancellationException(msg));
            return;
        }

        String singleText = chunk.get(itemIndex);
        RateLimitedBatchDispatcher.dispatchTranslate(dispatchCtx, delegate, "remote-sub:", settingCtx, sourceLang, targetLang, singleText, contextText, systemPrompt, new TranslationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                String restored = SimpleStyleCodec.wrapWholeStyles(
                        result != null ? result : "", extractions.get(baseOffset + itemIndex).wholeStyleMask);
                restoredResults.add(restored);
                fallbackItemsSequentially(
                        settingCtx, sourceLang, targetLang,
                        chunk, itemIndex + 1, baseOffset, extractions,
                        restoredResults, contextText, systemPrompt, dispatchCtx, callback
                );
            }

            @Override
            public void onError(String error, Throwable throwable) {
                logE("降级逐条翻译第 " + (itemIndex + 1) + "/" + chunk.size() + " 条失败: " + error, throwable);
                callback.onError(error, throwable);
            }
        });
    }

    private void translateChunksSequentially(@Nullable SettingContext settingCtx,
                                             @Nullable Language sourceLang,
                                             @NonNull Language targetLang,
                                             @NonNull List<List<String>> chunks,
                                             int index,
                                             @NonNull List<SimpleStyleCodec.WholeStyleExtraction> extractions,
                                             @NonNull List<String> accumulatedResults,
                                             @Nullable String contextText,
                                             @Nullable String systemPrompt,
                                             @NonNull RateLimitedBatchDispatcher.Context dispatchCtx,
                                             @NonNull TranslationCallback<List<String>> callback) {
        if (index >= chunks.size()) {
            callback.onSuccess(accumulatedResults);
            return;
        }
        if (dispatchCtx.isAborted()) {
            String msg = UiText.res(R.string.trans_err_cancelled).resolveOrNullContext(null);
            callback.onError(msg, new CancellationException(msg));
            return;
        }

        List<String> chunk = chunks.get(index);
        int baseOffset = accumulatedResults.size();
        translateSingleChunk(settingCtx, sourceLang, targetLang, chunk, baseOffset, extractions, contextText, systemPrompt, dispatchCtx, new TranslationCallback<List<String>>() {
            @Override
            public void onSuccess(List<String> result) {
                accumulatedResults.addAll(result);
                if (callback instanceof ProgressiveTranslationCallback) {
                    try {
                        ((ProgressiveTranslationCallback) callback).onChunkSuccess(baseOffset, result);
                    } catch (Throwable t) {
                        io.github.lecret4.zreader.log.ErrorLogManager.getInstance().recordOtherException(
                                UiText.res(R.string.error_src_remote_chunk_callback),
                                UiText.raw(t.getMessage()), t);
                        logW("onChunkSuccess error: " + t.getMessage(), t);
                    }
                }
                translateChunksSequentially(settingCtx, sourceLang, targetLang, chunks, index + 1, extractions, accumulatedResults, contextText, systemPrompt, dispatchCtx, callback);
            }

            @Override
            public void onError(String error, Throwable throwable) {
                callback.onError(error, throwable);
            }
        });
    }

    private static void logW(@NonNull String msg, @Nullable Throwable tr) {
        try {
            if (tr != null) {
                Log.w(TAG, msg, tr);
            } else {
                Log.w(TAG, msg);
            }
        } catch (Throwable ignored) {}
    }

    private static void logE(@NonNull String msg, @Nullable Throwable tr) {
        try {
            if (tr != null) {
                Log.e(TAG, msg, tr);
            } else {
                Log.e(TAG, msg);
            }
        } catch (Throwable ignored) {}
    }
}
