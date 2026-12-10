package io.github.lecret4.zreader.translation.glossary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.storage.db.TranslationDbHelper;
import io.github.lecret4.zreader.util.SimpleStyleCodec;

import java.util.List;

/**
 * 术语库缓存键辅助类 (GlossaryCacheHelper)
 * <p>
 * 根据原文在当前 SettingContext 下实际命中的术语对照项及当前翻译模式，
 * 计算轻量确定性的缓存摘要标记：
 * <ul>
 *     <li>若原文未命中任何适用术语：返回 null，保持既有缓存 Key 完全不变（零失效）；</li>
 *     <li>若命中至少一条术语：纳入当前模式与命中的术语规则摘要，使增删改或模式切换仅精准失效受影响条目。</li>
 * </ul>
 */
public final class GlossaryCacheHelper {

    private static final String PREFIX = "__GLOSSARY__:";

    private GlossaryCacheHelper() {
    }

    @Nullable
    public static String buildMatchedCacheTag(@Nullable SettingManager settings,
                                              @Nullable SettingContext settingCtx,
                                              @Nullable String sourceText) {
        return buildMatchedCacheTag(GlossaryManager.getInstance(), settings, settingCtx, sourceText);
    }

    @Nullable
    public static String buildMatchedCacheTag(@Nullable GlossaryManager glossaryManager,
                                              @Nullable SettingManager settings,
                                              @Nullable SettingContext settingCtx,
                                              @Nullable String sourceText) {
        if (glossaryManager == null || sourceText == null || sourceText.trim().isEmpty()) {
            return null;
        }
        SettingContext effectiveCtx = settingCtx != null ? settingCtx : SettingContext.global();
        List<GlossaryManager.ApplicableTerm> applicable = glossaryManager.resolveApplicableTerms(effectiveCtx);
        if (applicable.isEmpty()) {
            return null;
        }

        Object method = (settings != null) ? settings.get(SettingKey.TRANSLATION_METHOD, effectiveCtx) : 0;
        String textForMatching = normalizeSourceForGlossaryMatch(sourceText, method);
        GlossaryMatcher.MatchResult matchResult = GlossaryMatcher.match(textForMatching, applicable);
        if (!matchResult.hasMatches()) {
            return null;
        }

        String modeTag = resolveModeTag(settings, effectiveCtx, method);
        return buildMatchedCacheTag(applicable, method, modeTag, sourceText);
    }

    /**
     * 基于已预解析的术语表列表、翻译方式和模式标识计算缓存隔离 Tag，
     * 供批处理和节点列表缓存扫描阶段在循环外部提取公共前置查找，避免重复读取设置或重建术语列表。
     */
    @Nullable
    public static String buildMatchedCacheTag(@Nullable List<GlossaryManager.ApplicableTerm> applicable,
                                              @Nullable Object method,
                                              @NonNull String modeTag,
                                              @Nullable String sourceText) {
        if (applicable == null || applicable.isEmpty() || sourceText == null || sourceText.trim().isEmpty()) {
            return null;
        }
        String textForMatching = normalizeSourceForGlossaryMatch(sourceText, method);
        GlossaryMatcher.MatchResult matchResult = GlossaryMatcher.match(textForMatching, applicable);
        if (!matchResult.hasMatches()) {
            return null;
        }

        StringBuilder payload = new StringBuilder(modeTag);
        for (GlossaryEntry rule : matchResult.getUniqueRules()) {
            payload.append('|')
                    .append(rule.getSource())
                    .append("->")
                    .append(rule.getTarget())
                    .append(':')
                    .append(rule.isIgnoreCase() ? '1' : '0');
        }
        String hex = TranslationDbHelper.sha256Hex(payload.toString());
        String shortHex = hex.length() > 16 ? hex.substring(0, 16) : hex;
        return PREFIX + shortHex;
    }

    @Nullable
    public static String appendGlossaryTag(@Nullable String basePrompt, @Nullable String glossaryTag) {
        if (glossaryTag == null || glossaryTag.isEmpty()) {
            return basePrompt;
        }
        if (basePrompt == null || basePrompt.trim().isEmpty()) {
            return glossaryTag;
        }
        return basePrompt.trim() + "\n" + glossaryTag;
    }

    @NonNull
    public static String normalizeSourceForGlossaryMatch(@NonNull String sourceText, @Nullable Object method) {
        if (SettingDefinitions.isMachineTranslation(method) || SettingDefinitions.isLocalTranslation(method)) {
            SimpleStyleCodec.WholeStyleExtraction ext = SimpleStyleCodec.extractWholeParagraphStyles(sourceText);
            return SimpleStyleCodec.stripAllStyleTags(ext.strippedText);
        }
        SimpleStyleCodec.WholeStyleExtraction ext = SimpleStyleCodec.extractWholeParagraphStyles(sourceText);
        return ext.strippedText;
    }

    @NonNull
    public static String resolveModeTag(@Nullable SettingManager settings,
                                        @NonNull SettingContext ctx,
                                        @Nullable Object method) {
        if (SettingDefinitions.isMachineTranslation(method)) {
            boolean placeholder = (settings == null)
                    || Boolean.TRUE.equals(settings.get(SettingKey.TRANS_GLOSSARY_PLACEHOLDER_MODE, Boolean.class, ctx, true));
            return placeholder ? "MT:PH" : "MT:REP";
        }
        if (SettingDefinitions.isLocalTranslation(method)) {
            return "LOC:REP";
        }
        boolean inject = (settings == null)
                || Boolean.TRUE.equals(settings.get(SettingKey.TRANS_GLOSSARY_INJECT_PROMPT, Boolean.class, ctx, true));
        return inject ? "AI:INJ" : "AI:REP";
    }
}
