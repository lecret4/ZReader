package io.github.lecret4.zreader.translation.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.glossary.GlossaryTranslationService;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.util.AppServices;

import java.util.List;

/**
 * 复合分发翻译服务 (CompositeTranslationService)
 * 采用策略模式与外观模式，将本地离线翻译、远程机器翻译与 OpenAI 接口统一封装。
 * 依据 SettingManager 中的 SettingKey.TRANSLATION_METHOD 和 SettingKey.MACHINE_TRANSLATION_SERVICE 动态路由。
 */
public class CompositeTranslationService implements ITranslationService {

    private static volatile CompositeTranslationService instance;
    private static volatile CompositeTranslationService glossaryInstance;

    private final boolean glossaryEnabled;

    private ITranslationService googleMlKitService;
    private ITranslationService openAiService;
    private ITranslationService googleGtxService;
    private ITranslationService bingWebService;

    private volatile ITranslationService defaultAggregatedOpenAiService;
    private volatile ITranslationService defaultAggregatedGoogleGtxService;
    private volatile ITranslationService defaultAggregatedBingWebService;
    private volatile ITranslationService defaultGlossaryMlKitService;

    public CompositeTranslationService() {
        this(false);
    }

    public CompositeTranslationService(boolean glossaryEnabled) {
        this.glossaryEnabled = glossaryEnabled;
    }

    public static CompositeTranslationService getInstance() {
        if (instance == null) {
            synchronized (CompositeTranslationService.class) {
                if (instance == null) {
                    instance = new CompositeTranslationService(false);
                }
            }
        }
        return instance;
    }

    public static CompositeTranslationService getGlossaryInstance() {
        if (glossaryInstance == null) {
            synchronized (CompositeTranslationService.class) {
                if (glossaryInstance == null) {
                    glossaryInstance = new CompositeTranslationService(true);
                }
            }
        }
        return glossaryInstance;
    }

    public static void setInstance(CompositeTranslationService customInstance) {
        instance = customInstance;
    }

    public void setGoogleMlKitService(ITranslationService service) {
        this.googleMlKitService = service;
    }

    public void setOpenAiService(ITranslationService service) {
        this.openAiService = service;
    }

    public void setGoogleGtxService(ITranslationService service) {
        this.googleGtxService = service;
    }

    public void setBingWebService(ITranslationService service) {
        this.bingWebService = service;
    }

    public ITranslationService resolveService(@Nullable SettingContext settingCtx) {
        SettingManager settings = AppServices.getSettingManager();
        SettingContext ctx = settingCtx != null ? settingCtx : SettingContext.global();
        Object method = (settings != null) ? settings.get(SettingKey.TRANSLATION_METHOD, ctx) : 0;

        if (SettingDefinitions.isLocalTranslation(method)) {
            if (googleMlKitService != null) {
                return googleMlKitService;
            }
            ITranslationService mlKit = GoogleMlKitTranslationService.getInstance();
            if (!glossaryEnabled) {
                return mlKit;
            }
            if (defaultGlossaryMlKitService == null) {
                synchronized (this) {
                    if (defaultGlossaryMlKitService == null) {
                        defaultGlossaryMlKitService = new GlossaryTranslationService(
                                mlKit, GlossaryTranslationService.EngineType.LOCAL);
                    }
                }
            }
            return defaultGlossaryMlKitService;
        }

        if (SettingDefinitions.isMachineTranslation(method)) {
            String machineService = (settings != null)
                    ? settings.get(SettingKey.MACHINE_TRANSLATION_SERVICE, String.class, ctx, SettingDefinitions.MACHINE_SERVICE_BING)
                    : SettingDefinitions.MACHINE_SERVICE_BING;
            if (SettingDefinitions.MACHINE_SERVICE_BING.equals(machineService)) {
                if (bingWebService != null) {
                    return bingWebService;
                }
                if (defaultAggregatedBingWebService == null) {
                    synchronized (this) {
                        if (defaultAggregatedBingWebService == null) {
                            ITranslationService rawBing = BingWebTranslationService.getInstance();
                            ITranslationService delegate = glossaryEnabled
                                    ? new GlossaryTranslationService(rawBing, GlossaryTranslationService.EngineType.MACHINE)
                                    : rawBing;
                            defaultAggregatedBingWebService = new AggregatedRemoteTranslationService(delegate);
                        }
                    }
                }
                return defaultAggregatedBingWebService;
            } else {
                // 默认谷歌翻译
                if (googleGtxService != null) {
                    return googleGtxService;
                }
                if (defaultAggregatedGoogleGtxService == null) {
                    synchronized (this) {
                        if (defaultAggregatedGoogleGtxService == null) {
                            ITranslationService rawGtx = GoogleGtxTranslationService.getInstance();
                            ITranslationService delegate = glossaryEnabled
                                    ? new GlossaryTranslationService(rawGtx, GlossaryTranslationService.EngineType.MACHINE)
                                    : rawGtx;
                            defaultAggregatedGoogleGtxService = new AggregatedRemoteTranslationService(delegate);
                        }
                    }
                }
                return defaultAggregatedGoogleGtxService;
            }
        }

        // 默认 AI 翻译
        if (openAiService != null) {
            return openAiService;
        }
        if (defaultAggregatedOpenAiService == null) {
            synchronized (this) {
                if (defaultAggregatedOpenAiService == null) {
                    ITranslationService rawOpenAi = OpenAITranslationService.getInstance();
                    ITranslationService delegate = glossaryEnabled
                            ? new GlossaryTranslationService(rawOpenAi, GlossaryTranslationService.EngineType.AI)
                            : rawOpenAi;
                    defaultAggregatedOpenAiService = new AggregatedAiTranslationService(delegate);
                }
            }
        }
        return defaultAggregatedOpenAiService;
    }

    public ITranslationService resolveService() {
        return resolveService(SettingContext.global());
    }

    @Override
    public String validatePrerequisites(@Nullable SettingContext settingCtx) {
        return resolveService(settingCtx).validatePrerequisites(settingCtx);
    }

    @Override
    public void fetchModels(@Nullable SettingContext settingCtx, TranslationCallback<List<String>> callback) {
        resolveService(settingCtx).fetchModels(settingCtx, callback);
    }

    @Override
    public void testAvailability(@Nullable SettingContext settingCtx, TranslationCallback<TestResult> callback) {
        resolveService(settingCtx).testAvailability(settingCtx, callback);
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          @Nullable Language sourceLang,
                          @NonNull Language targetLang,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        resolveService(settingCtx).translate(settingCtx, sourceLang, targetLang, sourceText, contextText, systemPrompt, callback);
    }

    @Override
    public void translate(@Nullable SettingContext settingCtx,
                          String sourceText,
                          @Nullable String contextText,
                          @Nullable String systemPrompt,
                          TranslationCallback<String> callback) {
        resolveService(settingCtx).translate(settingCtx, sourceText, contextText, systemPrompt, callback);
    }

    @Override
    public void translateBatch(@Nullable SettingContext settingCtx,
                                @Nullable Language sourceLang,
                                @NonNull Language targetLang,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        resolveService(settingCtx).translateBatch(settingCtx, sourceLang, targetLang, sourceTexts, contextText, systemPrompt, callback);
    }

    @Override
    public void translateBatch(@Nullable SettingContext settingCtx,
                                @NonNull List<String> sourceTexts,
                                @Nullable String contextText,
                                @Nullable String systemPrompt,
                                @NonNull TranslationCallback<List<String>> callback) {
        resolveService(settingCtx).translateBatch(settingCtx, sourceTexts, contextText, systemPrompt, callback);
    }
}
