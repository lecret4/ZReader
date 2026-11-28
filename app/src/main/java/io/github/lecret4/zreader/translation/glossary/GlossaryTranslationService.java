package io.github.lecret4.zreader.translation.glossary;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.log.ErrorLogManager;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.service.ITranslationService;
import io.github.lecret4.zreader.translation.service.TestResult;
import io.github.lecret4.zreader.translation.service.TranslationCallback;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.List;

/**
 * 术语库翻译包装服务 (GlossaryTranslationService)
 * <p>
 * 处于价值判断 (TranslationValuator) 之后、聚合打包完成之后，根据当前底层引擎类型对术语库提供支持：
 * <ul>
 *     <li>未命中任何适用术语：零改动直通，不污染提示词与原文；</li>
 *     <li>机器翻译 (MACHINE)：开启「占位符模式」时用 {@code [[T0]]} 替换并在响应返回前拦截换回译文，
 *         若占位符遭引擎破坏丢失则自动降级用直接替换重试一次；关闭时直接用译文替换原文；</li>
 *     <li>AI 翻译 (AI)：开启「注入提示词」时仅将本次命中的术语对照项追加至系统提示词；
 *         关闭时直接用译文替换原文由 AI 自适应；</li>
 *     <li>本地翻译 (LOCAL)：直接用译文替换原文。</li>
 * </ul>
 */
public class GlossaryTranslationService implements ITranslationService {

    private static final String TAG = "GlossaryTransService";

    public enum EngineType {
        MACHINE,
        AI,
        LOCAL
    }

    @NonNull
    private final ITranslationService delegate;
    @NonNull
    private final EngineType engineType;
    @Nullable
    private final GlossaryManager customGlossaryManager;
    @Nullable
    private final SettingManager customSettingManager;

    public GlossaryTranslationService(@NonNull ITranslationService delegate,
                                      @NonNull EngineType engineType) {
        this(delegate, engineType, null, null);
    }

    public GlossaryTranslationService(@NonNull ITranslationService delegate,
                                      @NonNull EngineType engineType,
                                      @Nullable GlossaryManager glossaryManager,
                                      @Nullable SettingManager settingManager) {
        this.delegate = delegate;
        this.engineType = engineType;
        this.customGlossaryManager = glossaryManager;
        this.customSettingManager = settingManager;
    }

    @NonNull
    public ITranslationService getDelegate() {
        return delegate;
    }

    @NonNull
    public EngineType getEngineType() {
        return engineType;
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
        if (sourceText == null || sourceText.isEmpty()) {
            delegate.translate(settingCtx, sourceLang, targetLang, sourceText, contextText, systemPrompt, callback);
            return;
        }

        GlossaryManager gm = resolveGlossaryManager();
        if (gm == null) {
            delegate.translate(settingCtx, sourceLang, targetLang, sourceText, contextText, systemPrompt, callback);
            return;
        }

        SettingContext effectiveCtx = settingCtx != null ? settingCtx : SettingContext.global();
        List<GlossaryManager.ApplicableTerm> applicable = gm.resolveApplicableTerms(effectiveCtx);
        if (applicable.isEmpty()) {
            delegate.translate(settingCtx, sourceLang, targetLang, sourceText, contextText, systemPrompt, callback);
            return;
        }

        GlossaryMatcher.MatchResult matchResult = GlossaryMatcher.match(sourceText, applicable);
        if (!matchResult.hasMatches()) {
            // 未命中：提示词无任何污染，原文保持原样
            delegate.translate(settingCtx, sourceLang, targetLang, sourceText, contextText, systemPrompt, callback);
            return;
        }

        SettingManager sm = resolveSettingManager();
        switch (engineType) {
            case MACHINE:
                handleMachineTranslation(settingCtx, sourceLang, targetLang, matchResult, contextText, systemPrompt, sm, callback);
                break;
            case AI:
                handleAiTranslation(settingCtx, sourceLang, targetLang, matchResult, contextText, systemPrompt, sm, callback);
                break;
            case LOCAL:
            default:
                delegate.translate(settingCtx, sourceLang, targetLang, matchResult.replaceDirectly(), contextText, systemPrompt, callback);
                break;
        }
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        SettingManager sm = resolveSettingManager();
        Language source = TranslationUtils.resolveEffectiveSourceLanguage(sm, settingCtx);
        Language target = TranslationUtils.resolveEffectiveTargetLanguage(sm, settingCtx);
        translate(settingCtx, source, target, sourceText, contextText, systemPrompt, callback);
    }

    private void handleMachineTranslation(@Nullable SettingContext settingCtx,
                                          @Nullable Language sourceLang,
                                          @NonNull Language targetLang,
                                          @NonNull GlossaryMatcher.MatchResult matchResult,
                                          @Nullable String contextText,
                                          @Nullable String systemPrompt,
                                          @Nullable SettingManager sm,
                                          @Nullable TranslationCallback<String> callback) {
        boolean placeholderMode = (sm == null)
                || Boolean.TRUE.equals(sm.get(SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE, Boolean.class, settingCtx, true));
        if (!placeholderMode) {
            delegate.translate(settingCtx, sourceLang, targetLang, matchResult.replaceDirectly(), contextText, systemPrompt, callback);
            return;
        }

        GlossaryMatcher.PlaceholderReplacement replacement = matchResult.replaceWithPlaceholders();
        delegate.translate(settingCtx, sourceLang, targetLang, replacement.replacedText, contextText, systemPrompt,
                new TranslationCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        GlossaryMatcher.RestoreResult restore =
                                GlossaryMatcher.restorePlaceholders(result, replacement.idToTarget);
                        if (restore.allRestored) {
                            if (callback != null) {
                                callback.onSuccess(restore.text);
                            }
                            return;
                        }
                        logPlaceholderFallback();
                        delegate.translate(
                                settingCtx, sourceLang, targetLang,
                                matchResult.replaceDirectly(), contextText, systemPrompt,
                                callback
                        );
                    }

                    @Override
                    public void onError(String error, Throwable throwable) {
                        if (callback != null) {
                            callback.onError(error, throwable);
                        }
                    }
                });
    }

    private void handleAiTranslation(@Nullable SettingContext settingCtx,
                                     @Nullable Language sourceLang,
                                     @NonNull Language targetLang,
                                     @NonNull GlossaryMatcher.MatchResult matchResult,
                                     @Nullable String contextText,
                                     @Nullable String systemPrompt,
                                     @Nullable SettingManager sm,
                                     @Nullable TranslationCallback<String> callback) {
        boolean injectPrompt = (sm == null)
                || Boolean.TRUE.equals(sm.get(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT, Boolean.class, settingCtx, true));
        if (!injectPrompt) {
            delegate.translate(settingCtx, sourceLang, targetLang, matchResult.replaceDirectly(), contextText, systemPrompt, callback);
            return;
        }

        String basePrompt = (systemPrompt != null && !systemPrompt.trim().isEmpty())
                ? systemPrompt.trim()
                : TranslationUtils.resolvePrompt(sm, settingCtx, targetLang);
        String glossarySection = GlossaryMatcher.buildAiPromptSection(matchResult.getUniqueRules());
        String combinedPrompt;
        if (basePrompt == null || basePrompt.trim().isEmpty()) {
            combinedPrompt = glossarySection;
        } else {
            combinedPrompt = basePrompt.trim() + "\n\n" + glossarySection;
        }

        delegate.translate(settingCtx, sourceLang, targetLang, matchResult.getSourceText(), contextText, combinedPrompt, callback);
    }

    @Nullable
    private GlossaryManager resolveGlossaryManager() {
        if (customGlossaryManager != null) {
            return customGlossaryManager;
        }
        try {
            return GlossaryManager.getInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private SettingManager resolveSettingManager() {
        if (customSettingManager != null) {
            return customSettingManager;
        }
        try {
            return AppServices.getSettingManager();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void logPlaceholderFallback() {
        try {
            ErrorLogManager.getInstance().recordTranslationError(
                    UiText.res(R.string.error_src_glossary_placeholder),
                    UiText.res(R.string.error_log_glossary_placeholder_fallback));
        } catch (Throwable ignored) {
        }
        try {
            Log.w(TAG, "Machine translation dropped/mangled glossary placeholders, falling back to direct replacement");
        } catch (Throwable ignored) {
        }
    }
}
