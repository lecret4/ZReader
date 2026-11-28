package io.github.lecret4.zreader.util;

import android.text.SpannableStringBuilder;
import android.text.Spanned;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.template.Ao3WorkTranslationViewTemplate;
import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.translation.glossary.GlossaryCacheHelper;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.translation.model.Language;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 翻译模块通用纯工具函数类（无任何设置默认值常量字段，所有默认值统一从 SettingDefinitions 获取）
 */
public final class TranslationUtils {

    private static final Pattern AO3_ORIGIN_URL_PATTERN = Pattern.compile(
            "https?://(?:www\\.)?archiveofourown\\.org/works/(\\d+)",
            Pattern.CASE_INSENSITIVE
    );

    private TranslationUtils() {}

    public static String getLanguageDisplayName(@Nullable android.content.Context context, @Nullable String code) {
        android.content.Context ctx = (context != null) ? context : AppServices.getAppContext();
        if (code == null || code.trim().isEmpty()) {
            return Language.ZH_CN.getDisplayNameOrFallback(ctx);
        }
        Language lang = Language.from(code);
        return (lang != Language.UNKNOWN) ? lang.getDisplayNameOrFallback(ctx) : code;
    }

    @NonNull
    public static io.github.lecret4.zreader.common.text.UiText getLanguageDisplayNameText(@Nullable String code) {
        if (code == null || code.trim().isEmpty()) {
            return io.github.lecret4.zreader.common.text.UiText.res(Language.ZH_CN.getDisplayNameRes());
        }
        Language lang = Language.from(code);
        return (lang != Language.UNKNOWN)
                ? io.github.lecret4.zreader.common.text.UiText.res(lang.getDisplayNameRes())
                : io.github.lecret4.zreader.common.text.UiText.raw(code);
    }

    /**
     * 获取规范化 API 地址（去除首尾空格与末尾斜杠，补全协议头）
     */
    public static String getNormalizedEndpoint(String url) {
        if (url == null) return "";
        url = url.trim();
        if (url.isEmpty()) return "";
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    /**
     * 将提示词模板中的 {to} 替换为实际的目标语言展示名称
     * 默认值统一从 SettingDefinitions 动态获取
     */
    public static String resolvePrompt(SettingManager settings, @Nullable SettingContext ctx, @Nullable Language targetLang) {
        return resolvePromptByKey(settings, SettingKey.TRANS_PROMPT, ctx, targetLang);
    }

    public static String resolvePrompt(SettingManager settings, @Nullable SettingContext ctx) {
        return resolvePrompt(settings, ctx, null);
    }

    public static String resolvePrompt(SettingManager settings) {
        return resolvePrompt(settings, SettingContext.global(), null);
    }

    /**
     * 解析用于缓存读写 Key 对齐的提示词：
     * 仅在当前上下文实际启用 AI 翻译时返回解析后的提示词；非 AI（本地/远程机翻）统一返回 null，与写入方对齐。
     */
    @Nullable
    public static String resolveEffectivePromptForCache(@Nullable SettingManager settings,
                                                        @Nullable SettingContext ctx,
                                                        @Nullable Language targetLang) {
        return resolveEffectivePromptForCache(settings, ctx, targetLang, null);
    }

    @Nullable
    public static String resolveEffectivePromptForCache(@Nullable SettingManager settings,
                                                        @Nullable SettingContext ctx,
                                                        @Nullable Language targetLang,
                                                        @Nullable String sourceText) {
        if (settings == null) return null;
        SettingContext effectiveCtx = ctx != null ? ctx : SettingContext.global();
        Object method = settings.get(SettingKey.TRANSLATION_METHOD, effectiveCtx);
        String basePrompt = SettingDefinitions.isAiTranslation(method)
                ? resolvePrompt(settings, effectiveCtx, targetLang)
                : null;
        if (sourceText == null || sourceText.trim().isEmpty()) {
            return basePrompt;
        }
        String glossaryTag = GlossaryCacheHelper.buildMatchedCacheTag(settings, effectiveCtx, sourceText);
        return GlossaryCacheHelper.appendGlossaryTag(basePrompt, glossaryTag);
    }

    /**
     * 将批量翻译追加提示词模板中的 {to} 替换为实际的目标语言展示名称
     */
    public static String resolveBatchPrompt(SettingManager settings, @Nullable SettingContext ctx, @Nullable Language targetLang) {
        return resolvePromptByKey(settings, SettingKey.TRANS_PROMPT_BATCH_APPEND, ctx, targetLang);
    }

    public static String resolveBatchPrompt(SettingManager settings, @Nullable SettingContext ctx) {
        return resolveBatchPrompt(settings, ctx, null);
    }

    /**
     * 将保留样式追加提示词模板中的 {to} 替换为实际的目标语言展示名称
     */
    public static String resolveRetainStylesPrompt(SettingManager settings, @Nullable SettingContext ctx, @Nullable Language targetLang) {
        return resolvePromptByKey(settings, SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND, ctx, targetLang);
    }

    public static String resolveRetainStylesPrompt(SettingManager settings, @Nullable SettingContext ctx) {
        return resolveRetainStylesPrompt(settings, ctx, null);
    }

    private static String resolvePromptByKey(SettingManager settings,
                                             SettingKey promptKey,
                                             @Nullable SettingContext ctx,
                                             @Nullable Language targetLang) {
        String template = (settings != null) ? settings.get(promptKey, String.class, ctx) : null;
        if (template == null) {
            template = resolveDefaultPromptByKey(promptKey);
        }
        if (template == null || template.trim().isEmpty()) {
            return "";
        }
        return template.replace("{to}", resolveTargetLanguageDisplayName(settings, ctx, targetLang));
    }

    @Nullable
    private static String resolveDefaultPromptByKey(SettingKey promptKey) {
        String schemaDefault = SettingDefinitions.getByKey(promptKey, String.class).getDefaultValue();
        if (schemaDefault != null) {
            return schemaDefault;
        }
        int resId = 0;
        if (promptKey == SettingKey.TRANS_PROMPT) {
            resId = SettingDefinitions.DEFAULT_BASE_PROMPT_RES;
        } else if (promptKey == SettingKey.TRANS_PROMPT_BATCH_APPEND) {
            resId = SettingDefinitions.DEFAULT_BATCH_PROMPT_RES;
        } else if (promptKey == SettingKey.TRANS_PROMPT_RETAIN_STYLES_APPEND) {
            resId = SettingDefinitions.DEFAULT_RETAIN_STYLES_PROMPT_RES;
        }
        if (resId == 0) {
            return null;
        }
        android.content.Context appCtx = AppServices.getAppContext();
        return appCtx != null ? appCtx.getString(resId) : null;
    }

    private static String resolveTargetLanguageDisplayName(SettingManager settings, @Nullable SettingContext ctx, @Nullable Language targetLang) {
        if (targetLang != null && targetLang != Language.UNKNOWN && targetLang != Language.AUTO) {
            return targetLang.getNativeName();
        }
        String target = (settings != null) ? settings.get(SettingKey.TRANS_TARGET_LANG, String.class, ctx) : null;
        if (target == null) {
            target = SettingDefinitions.getByKey(SettingKey.TRANS_TARGET_LANG, String.class).getDefaultValue();
        }
        Language parsed = Language.from(target);
        if (parsed != Language.UNKNOWN && parsed != Language.AUTO) {
            return parsed.getNativeName();
        }
        return getLanguageDisplayName(AppServices.getAppContext(), target);
    }

    /**
     * 解析当前生效的源语言枚举（按 SettingContext 作用域读取 TRANS_SOURCE_LANG，默认 AUTO）
     */
    @NonNull
    public static Language resolveEffectiveSourceLanguage(@Nullable SettingManager settings,
                                                          @Nullable SettingContext ctx) {
        String defaultCode = SettingDefinitions.getByKey(SettingKey.TRANS_SOURCE_LANG, String.class).getDefaultValue();
        String sourceCode = (settings != null)
                ? settings.get(SettingKey.TRANS_SOURCE_LANG, String.class, ctx, defaultCode)
                : defaultCode;
        Language lang = Language.from(sourceCode);
        return lang != Language.UNKNOWN ? lang : Language.AUTO;
    }

    /**
     * 解析当前生效的目标语言枚举（按 SettingContext 作用域读取 TRANS_TARGET_LANG）
     */
    @NonNull
    public static Language resolveEffectiveTargetLanguage(@Nullable SettingManager settings,
                                                          @Nullable SettingContext ctx) {
        String defaultCode = SettingDefinitions.getByKey(SettingKey.TRANS_TARGET_LANG, String.class).getDefaultValue();
        String targetCode = (settings != null)
                ? settings.get(SettingKey.TRANS_TARGET_LANG, String.class, ctx, defaultCode)
                : defaultCode;
        return Language.from(targetCode);
    }

    /**
     * 校验当前配置是否已具备基本发起条件（Endpoint 与 Key 均非空）
     */
    public static String resolveModelName(SettingManager settings, @Nullable SettingContext ctx) {
        AiConfig config = io.github.lecret4.zreader.translation.service.OpenAITranslationService.resolveAiConfig(ctx);
        return (config != null && config.getModel() != null) ? config.getModel().trim() : "";
    }

    public static String resolveModelName(SettingManager settings) {
        return resolveModelName(settings, SettingContext.global());
    }

    /**
     * 获取当前生效的翻译引擎展示名称（用于 Badge 与状态芯片）
     */
    public static String resolveEngineDisplayName(SettingManager settings, @Nullable SettingContext ctx) {
        if (settings == null) return "GPT-4o-mini";
        Object method = settings.get(SettingKey.TRANSLATION_METHOD, ctx);
        if (SettingDefinitions.isLocalTranslation(method)) {
            return "Google ML Kit";
        }
        if (SettingDefinitions.isMachineTranslation(method)) {
            String service = settings.get(SettingKey.MACHINE_TRANSLATION_SERVICE, String.class, ctx,
                    io.github.lecret4.zreader.settings.definition.SettingDefinitions.MACHINE_SERVICE_BING);
            android.content.Context appCtx = AppServices.getAppContext();
            if (io.github.lecret4.zreader.settings.definition.SettingDefinitions.MACHINE_SERVICE_BING.equals(service)) {
                return appCtx != null ? appCtx.getString(io.github.lecret4.zreader.R.string.settings_machine_service_bing) : "Bing Translate";
            }
            if (io.github.lecret4.zreader.settings.definition.SettingDefinitions.MACHINE_SERVICE_GOOGLE.equals(service)
                    || service == null || service.isEmpty()) {
                return appCtx != null ? appCtx.getString(io.github.lecret4.zreader.R.string.settings_machine_service_google) : "Google Translate";
            }
            return service;
        }
        String modelName = resolveModelName(settings, ctx);
        return (modelName != null && !modelName.isEmpty()) ? modelName : "GPT-4o-mini";
    }

    public static String resolveEngineDisplayName(SettingManager settings) {
        return resolveEngineDisplayName(settings, SettingContext.global());
    }

    public static boolean isConfigured(SettingManager settings, @Nullable SettingContext ctx) {
        if (settings == null) return false;
        Object method = settings.get(SettingKey.TRANSLATION_METHOD, ctx);
        if (SettingDefinitions.isLocalTranslation(method) || SettingDefinitions.isMachineTranslation(method)) {
            return true;
        }
        AiConfig config = io.github.lecret4.zreader.translation.service.OpenAITranslationService.resolveAiConfig(ctx);
        return config != null && config.isConfigured();
    }

    public static boolean isConfigured(SettingManager settings) {
        return isConfigured(settings, SettingContext.global());
    }

    public static int[] parseOffscreenCounts(String text) {
        if (text == null || text.trim().isEmpty()) {
            text = SettingDefinitions.getByKey(SettingKey.TRANS_PARA_OFFSCREEN_COUNT, String.class).getDefaultValue();
        }
        int prev = 0;
        int next = 0;
        if (text != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(text);
            if (m.find()) {
                try {
                    prev = Integer.parseInt(m.group());
                } catch (Exception ignored) {}
            }
            if (m.find()) {
                try {
                    next = Integer.parseInt(m.group());
                } catch (Exception ignored) {}
            } else {
                next = prev;
            }
        }
        return new int[]{prev, next};
    }

    public static int[] parseAo3OffscreenCounts(String text) {
        if (text == null || text.trim().isEmpty()) {
            text = SettingDefinitions.getByKey(SettingKey.TRANS_AO3_OFFSCREEN, String.class).getDefaultValue();
        }
        int prev = 0;
        int next = 0;
        if (text != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(text);
            if (m.find()) {
                try {
                    prev = Integer.parseInt(m.group());
                } catch (Exception ignored) {}
            }
            if (m.find()) {
                try {
                    next = Integer.parseInt(m.group());
                } catch (Exception ignored) {}
            } else {
                next = prev;
            }
        }
        return new int[]{prev, next};
    }

    /**
     * 从来源语句或链接中提取标准 AO3 Work ID
     */
    @Nullable
    public static String extractWorkId(@Nullable String text) {
        return Ao3Utils.extractWorkId(text);
    }

    /**
     * 判断某个翻译部位（title, summary, fandom, tags 等）在当前作用域下是否启用
     */
    public static boolean isPartEnabled(@Nullable SettingManager sm,
                                        @Nullable SettingContext settingCtx,
                                        @NonNull String partId) {
        if (sm == null) sm = AppServices.getSettingManager();
        SettingKey partKey = Ao3WorkTranslationViewTemplate.resolvePartEnabledKey(partId);
        boolean defaultEnabled = (partKey == null) || io.github.lecret4.zreader.settings.definition.SettingDefinitions.getBooleanDefault(partKey, true);
        if (sm == null || partKey == null) return defaultEnabled;
        return Boolean.TRUE.equals(sm.get(partKey, Boolean.class, settingCtx, defaultEnabled));
    }

    /**
     * 逐段交错排版
     * <p>
     * 针对翻译引擎分段与原文分段不完全一致（如单段译为多段、行换行与段落换行混用等情况），
     * 采用多级对齐策略：
     * 1. 标准段落数一致时执行精确 1:1 交错排版；
     * 2. 段落数不一致但按行切分行数一致时按行对齐；
     * 3. 均不一致时采用比例桶归并，保证译文紧随对应原文段落，杜绝段落孤立和串行错位。
     */
    public static String formatPerParagraph(String original, String translated) {
        if (original == null) original = "";
        if (translated == null) translated = "";

        if (original.trim().isEmpty()) return translated.trim();
        if (translated.trim().isEmpty()) return original.trim();

        // 1. 标准段落切分 (按空行)
        List<String> origParas = splitParagraphs(original);
        List<String> transParas = splitParagraphs(translated);

        if (origParas.size() == transParas.size()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < origParas.size(); i++) {
                if (i > 0) sb.append("\n\n");
                sb.append(origParas.get(i)).append("\n").append(transParas.get(i));
            }
            return sb.toString();
        }

        // 2. 段落数不一致，尝试按单行切分 (处理 <br> 与 <p> 互换情况)
        List<String> origLines = splitLines(original);
        List<String> transLines = splitLines(translated);
        if (origLines.size() == transLines.size() && origLines.size() > 1) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < origLines.size(); i++) {
                if (i > 0) sb.append("\n\n");
                sb.append(origLines.get(i)).append("\n").append(transLines.get(i));
            }
            return sb.toString();
        }

        // 3. 比例桶分配对齐
        StringBuilder sb = new StringBuilder();
        int origCount = origParas.size();
        int transCount = transParas.size();

        if (origCount <= transCount) {
            for (int i = 0; i < origCount; i++) {
                if (i > 0) sb.append("\n\n");
                sb.append(origParas.get(i));

                int tStart = (int) Math.round((double) i * transCount / origCount);
                int tEnd = (i == origCount - 1) ? transCount : (int) Math.round((double) (i + 1) * transCount / origCount);
                tStart = Math.min(tStart, transCount);
                tEnd = Math.max(tStart, Math.min(tEnd, transCount));

                for (int t = tStart; t < tEnd; t++) {
                    sb.append("\n").append(transParas.get(t));
                }
            }
        } else {
            for (int j = 0; j < transCount; j++) {
                if (j > 0) sb.append("\n\n");

                int oStart = (int) Math.round((double) j * origCount / transCount);
                int oEnd = (j == transCount - 1) ? origCount : (int) Math.round((double) (j + 1) * origCount / transCount);
                oStart = Math.min(oStart, origCount);
                oEnd = Math.max(oStart, Math.min(oEnd, origCount));

                for (int o = oStart; o < oEnd; o++) {
                    if (o > oStart) sb.append("\n");
                    sb.append(origParas.get(o));
                }
                sb.append("\n").append(transParas.get(j));
            }
        }
        return sb.toString();
    }

    private static List<String> splitParagraphs(String text) {
        List<String> list = new ArrayList<>();
        if (text == null) return list;
        for (String p : text.split("\\n\\s*\\n+")) {
            String t = p.trim();
            if (!t.isEmpty()) list.add(t);
        }
        return list;
    }

    private static List<String> splitLines(String text) {
        List<String> list = new ArrayList<>();
        if (text == null) return list;
        for (String l : text.split("\\r?\\n+")) {
            String t = l.trim();
            if (!t.isEmpty()) list.add(t);
        }
        return list;
    }

    /**
     * 原文在上，译文在下的整块双语排版
     */
    public static String formatBelow(String original, String translated) {
        if (original == null || original.trim().isEmpty()) return (translated != null) ? translated : "";
        if (translated == null || translated.trim().isEmpty()) return original;
        return original.trim() + "\n\n" + translated.trim();
    }

    /**
     * 统一构建按行分段摘要/简介富文本排版（原文与译文段落 strict 1:1 对齐，不再需要启发式比例拆分）
     * <p>
     * 规范化行为：
     * 1. 逐段对照模式：原文行与隶属译文行之间严格采用 origTransSpacingDp；条目对之间采用 paraSpacingDp；
     * 2. 完整对照模式：原文块内部按原始分隔符采用行间距或 paraSpacingDp；原文与译文之间采用 origTransSpacingDp；
     * 3. 仅原文 / 仅译文模式：按原始分隔符（{@code \n} 行间距 / {@code \n\n} 段落间距）排版。
     */
    public static CharSequence buildSummarySpannable(
            @NonNull SimpleStyleCodec.SegmentedLines origSeg,
            @Nullable List<String> transLines,
            @NonNull String presentation,
            boolean showOriginalOnly,
            float paraSpacingDp,
            float origTransSpacingDp,
            float density,
            int retainedStyleMask
    ) {
        if (origSeg.isEmpty()) return "";

        boolean hasValidTrans = hasAnyValidLine(transLines);
        int paraSpacingPx = Math.round(paraSpacingDp * density);
        int origTransSpacingPx = Math.round(origTransSpacingDp * density);

        if ("ORIGINAL".equalsIgnoreCase(presentation) || (!hasValidTrans && !"TRANSLATION".equalsIgnoreCase(presentation))) {
            return buildSegmentedSingleSpannable(origSeg, null, paraSpacingPx, SimpleStyleCodec.ALL_STYLE_MASK);
        }

        if ("TRANSLATION".equalsIgnoreCase(presentation)) {
            boolean showingOrig = showOriginalOnly || !hasValidTrans;
            return buildSegmentedSingleSpannable(
                    origSeg,
                    showingOrig ? null : transLines,
                    paraSpacingPx,
                    showingOrig ? SimpleStyleCodec.ALL_STYLE_MASK : retainedStyleMask
            );
        }

        if ("BILINGUAL_FULL".equalsIgnoreCase(presentation) || "BILINGUAL".equalsIgnoreCase(presentation)) {
            SpannableStringBuilder ssb = new SpannableStringBuilder();
            appendSegmentedLines(ssb, origSeg, null, paraSpacingPx, SimpleStyleCodec.ALL_STYLE_MASK);
            appendNewlineWithSpacing(ssb, origTransSpacingPx);
            appendSegmentedLines(ssb, origSeg, transLines, paraSpacingPx, retainedStyleMask);
            return ssb;
        }

        // BILINGUAL_PER_PARA (逐段对照：严格 1:1 按行配对)
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int count = origSeg.lines.size();
        for (int i = 0; i < count; i++) {
            String origLine = origSeg.lines.get(i);
            String transLine = (transLines != null && i < transLines.size()) ? transLines.get(i) : null;
            boolean lineTranslated = isValidDisplayLine(transLine);

            ssb.append(SimpleStyleCodec.toSpanned(origLine));
            if (lineTranslated) {
                appendNewlineWithSpacing(ssb, origTransSpacingPx);
                ssb.append(SimpleStyleCodec.resolveSpanned(transLine, retainedStyleMask));
            }
            if (i < count - 1) {
                String sep = (i < origSeg.separators.size()) ? origSeg.separators.get(i) : "\n\n";
                int pairGap = (lineTranslated || "\n\n".equals(sep)) ? paraSpacingPx : 0;
                appendNewlineWithSpacing(ssb, pairGap);
            }
        }
        return ssb;
    }

    private static boolean hasAnyValidLine(@Nullable List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        for (String line : lines) {
            if (isValidDisplayLine(line)) return true;
        }
        return false;
    }

    private static boolean isValidDisplayLine(@Nullable String line) {
        return line != null && !line.trim().isEmpty() && !"\0".equals(line);
    }

    @NonNull
    private static CharSequence buildSegmentedSingleSpannable(@NonNull SimpleStyleCodec.SegmentedLines origSeg,
                                                              @Nullable List<String> transLines,
                                                              int paraSpacingPx,
                                                              int retainedStyleMask) {
        if (origSeg.lines.size() == 1) {
            String origLine = origSeg.lines.get(0);
            String transLine = (transLines != null && !transLines.isEmpty()) ? transLines.get(0) : null;
            if (isValidDisplayLine(transLine)) {
                return SimpleStyleCodec.resolveSpanned(transLine, retainedStyleMask);
            }
            return SimpleStyleCodec.toSpanned(origLine);
        }
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        appendSegmentedLines(ssb, origSeg, transLines, paraSpacingPx, retainedStyleMask);
        return ssb;
    }

    private static void appendSegmentedLines(@NonNull SpannableStringBuilder ssb,
                                             @NonNull SimpleStyleCodec.SegmentedLines origSeg,
                                             @Nullable List<String> transLines,
                                             int paraSpacingPx,
                                             int retainedStyleMask) {
        int count = origSeg.lines.size();
        for (int i = 0; i < count; i++) {
            String origLine = origSeg.lines.get(i);
            String transLine = (transLines != null && i < transLines.size()) ? transLines.get(i) : null;
            if (isValidDisplayLine(transLine)) {
                ssb.append(SimpleStyleCodec.resolveSpanned(transLine, retainedStyleMask));
            } else {
                ssb.append(SimpleStyleCodec.toSpanned(origLine));
            }
            if (i < count - 1) {
                String sep = (i < origSeg.separators.size()) ? origSeg.separators.get(i) : "\n\n";
                appendNewlineWithSpacing(ssb, "\n\n".equals(sep) ? paraSpacingPx : 0);
            }
        }
    }

    /**
     * 计算“作品信息（WORK_INFO）”作用域下影响翻译产出与缓存归属的设置指纹。
     * 用于 AO3 卡片页与系列页在设置变更时判定是否需要中断旧任务、重置内存译文并重新发起翻译。
     * 卡片展示样式等外观项不纳入其中，以避免无谓清除已翻译结果。
     */
    @NonNull
    public static String buildWorkInfoTranslationFingerprint(@Nullable SettingManager settings) {
        if (settings == null) return "";
        SettingContext ctx = SettingContext.workInfo();
        Object method = settings.get(SettingKey.TRANSLATION_METHOD, ctx);
        String machine = settings.get(SettingKey.MACHINE_TRANSLATION_SERVICE, String.class, ctx,
                io.github.lecret4.zreader.settings.definition.SettingDefinitions.MACHINE_SERVICE_BING);
        AiConfig ai = io.github.lecret4.zreader.translation.service.OpenAITranslationService.resolveAiConfig(ctx);
        Language source = resolveEffectiveSourceLanguage(settings, ctx);
        Language target = resolveEffectiveTargetLanguage(settings, ctx);
        String prompt = resolveEffectivePromptForCache(settings, ctx, target);
        String batchPrompt = SettingDefinitions.isAiTranslation(method)
                ? resolveBatchPrompt(settings, ctx, target) : "";
        String retainPrompt = SettingDefinitions.isAiTranslation(method)
                ? resolveRetainStylesPrompt(settings, ctx, target) : "";
        int cardRetain = SimpleStyleCodec.resolveCardSummaryRetainedMask(settings);
        int seriesRetain = SimpleStyleCodec.resolveSeriesDescRetainedMask(settings);
        boolean placeholderMode = Boolean.TRUE.equals(settings.get(
                SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE, Boolean.class, ctx, true));
        boolean injectPrompt = Boolean.TRUE.equals(settings.get(
                SettingKey.TRANS_GLOSSARY_INJECT_PROMPT, Boolean.class, ctx, true));
        long glossaryRev = GlossaryManager.getInstance().getRevision();

        return String.valueOf(method)
                + "|" + machine
                + "|" + (ai != null ? ai.getProfileId() : "")
                + "|" + (ai != null ? ai.getEndpoint() : "")
                + "|" + (ai != null ? ai.getModel() : "")
                + "|" + source.name()
                + "|" + target.name()
                + "|" + (prompt != null ? prompt : "")
                + "|" + (batchPrompt != null ? batchPrompt : "")
                + "|" + (retainPrompt != null ? retainPrompt : "")
                + "|" + cardRetain
                + "|" + seriesRetain
                + "|" + placeholderMode
                + "|" + injectPrompt
                + "|" + glossaryRev;
    }

    private static void appendNewlineWithSpacing(@NonNull SpannableStringBuilder ssb, int spacingPx) {
        ssb.append('\n');
        if (spacingPx > 0) {
            int end = ssb.length();
            ssb.setSpan(new PlainTextRenderEngine.ParagraphSpacingSpan(spacingPx), end - 1, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

}
