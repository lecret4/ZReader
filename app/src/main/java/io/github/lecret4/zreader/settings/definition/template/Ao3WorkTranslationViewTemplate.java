package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingDefinition;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.definition.ViewGroup;
import io.github.lecret4.zreader.settings.definition.ViewStatus;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.helper.SettingScopeCoordinator;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AO3作品翻译设置复合卡片模板 (对应 ViewType.AO3_WORK_TRANSLATION)
 * <p>
 * 本身作为一个设置项，内部聚合包含多个针对作品不同部分的专属开关与 ViewGroup 子设置项：
 * - 左侧为竖向排列的各部分启用开关按钮，支持按全局 / 书架 / 单本作用域独立覆盖与精准点击图标重置跟随；
 * - 右侧为该部分对应的专属子设置项区域，同样完整遵循当前作用域读取、写入、前置依赖求值与 btnReset 重置机制；
 * - 自身即为升级版“卡片”，不被外层普通卡片包裹，直接应用主题系统卡片底色与分割线色块。
 */
public class Ao3WorkTranslationViewTemplate extends ViewTemplate {

    private static final int MIN_ROW_HEIGHT_DP = 48;

    public interface ScopedChildChangeListener {
        void onScopedChildChanged(@NonNull SettingKey key, @Nullable Object newValue);
    }

    public static class SectionInfo {
        public final String id;
        @androidx.annotation.StringRes
        public final int labelRes;
        public final ViewGroup group;
        public final SettingKey enabledKey;

        public SectionInfo(String id, @androidx.annotation.StringRes int labelRes, ViewGroup group, SettingKey enabledKey) {
            this.id = id;
            this.labelRes = labelRes;
            this.group = group;
            this.enabledKey = enabledKey;
        }
    }

    private static final List<SectionInfo> DEFAULT_SECTIONS = Collections.unmodifiableList(Arrays.asList(
            new SectionInfo("title", R.string.settings_group_ao3_title, ViewGroup.AO3_TITLE, SettingKey.AO3_TITLE_ENABLED),
            new SectionInfo("summary", R.string.settings_group_ao3_summary, ViewGroup.AO3_SUMMARY, SettingKey.AO3_SUMMARY_ENABLED),
            new SectionInfo("chapter_name", R.string.settings_group_ao3_chapter_name, ViewGroup.AO3_CHAPTER_NAME, SettingKey.AO3_CHAPTER_ENABLED),
            new SectionInfo("body", R.string.settings_group_ao3_body, ViewGroup.AO3_BODY, SettingKey.AO3_BODY_ENABLED),
            new SectionInfo("comments", R.string.settings_group_ao3_comments, ViewGroup.AO3_COMMENTS, SettingKey.AO3_COMMENTS_ENABLED),
            new SectionInfo("author_notes", R.string.settings_group_ao3_author_notes, ViewGroup.AO3_AUTHOR_NOTES, SettingKey.AO3_NOTES_ENABLED),
            new SectionInfo("freeform_tags", R.string.settings_group_ao3_freeform_tags, ViewGroup.AO3_FREEFORM_TAGS, SettingKey.AO3_FREEFORM_TAGS_ENABLED),
            new SectionInfo("character_tags", R.string.settings_group_ao3_character_tags, ViewGroup.AO3_CHARACTER_TAGS, SettingKey.AO3_CHARACTER_TAGS_ENABLED),
            new SectionInfo("relationship_tags", R.string.settings_group_ao3_relationship_tags, ViewGroup.AO3_RELATIONSHIP_TAGS, SettingKey.AO3_RELATIONSHIP_TAGS_ENABLED),
            new SectionInfo("fandom", R.string.settings_group_ao3_fandom, ViewGroup.AO3_FANDOM, SettingKey.AO3_FANDOM_ENABLED),
            new SectionInfo("rating", R.string.settings_group_ao3_rating, ViewGroup.AO3_RATING, SettingKey.AO3_RATING_ENABLED),
            new SectionInfo("warnings", R.string.settings_group_ao3_warnings, ViewGroup.AO3_WARNINGS, SettingKey.AO3_WARNINGS_ENABLED),
            new SectionInfo("category", R.string.settings_group_ao3_category, ViewGroup.AO3_CATEGORY, SettingKey.AO3_CATEGORY_ENABLED),
            new SectionInfo("source_declaration", R.string.settings_group_ao3_source_declaration, ViewGroup.AO3_SOURCE_DECLARATION, SettingKey.AO3_SOURCE_DECLARATION_ENABLED)
    ));

    private static boolean isAllCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x4E00 || c > 0x9FFF) {
                return false;
            }
        }
        return !text.isEmpty();
    }

    private static final Map<String, SettingKey> PART_KEY_MAP;

    static {
        Map<String, SettingKey> map = new HashMap<>();
        for (SectionInfo info : DEFAULT_SECTIONS) {
            map.put(info.id, info.enabledKey);
        }
        PART_KEY_MAP = Collections.unmodifiableMap(map);
    }

    @Nullable
    public static SettingKey resolvePartEnabledKey(@Nullable String partId) {
        return partId != null ? PART_KEY_MAP.get(partId) : null;
    }

    private static final class HostState {
        @Nullable SettingScopeCoordinator scopeCoordinator;
        @Nullable SettingManager settingsManager;
        @Nullable ScopedChildChangeListener changeListener;
        @NonNull SettingContext currentContext = SettingContext.global();
        @Nullable LevelSettings currentEffectiveSettings;
        final Set<String> enabledParts = new HashSet<>();
        final Set<String> customizedLeftParts = new HashSet<>();
        boolean isUpdatingUi = false;
    }

    /**
     * 确保当左侧竖栏因展示居中重置图标而增高时，行高按两侧自然高度最大值撑开不裁剪，
     * 同时仍保持右侧设置区较长时左侧平滑拉满行高。
     */
    private static final class Ao3SectionRowLayout extends LinearLayout {
        private final View leftBtn;
        private final int baseMinHeightPx;

        Ao3SectionRowLayout(Context context, View leftBtn, int baseMinHeightPx) {
            super(context);
            this.leftBtn = leftBtn;
            this.baseMinHeightPx = baseMinHeightPx;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setBaselineAligned(false);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int minH = baseMinHeightPx;
            if (leftBtn != null && leftBtn.getVisibility() != GONE) {
                android.view.ViewGroup.LayoutParams lp = leftBtn.getLayoutParams();
                int leftWSpec = MeasureSpec.makeMeasureSpec(
                        lp != null && lp.width > 0 ? lp.width : 0,
                        lp != null && lp.width > 0 ? MeasureSpec.EXACTLY : MeasureSpec.UNSPECIFIED);
                int leftHSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                leftBtn.measure(leftWSpec, leftHSpec);
                minH = Math.max(minH, leftBtn.getMeasuredHeight());
            }
            if (getSuggestedMinimumHeight() != minH) {
                setMinimumHeight(minH);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    private final List<SectionInfo> sections;

    public Ao3WorkTranslationViewTemplate() {
        this.sections = DEFAULT_SECTIONS;
    }

    @Override
    public ViewType getViewType() {
        return ViewType.AO3_WORK_TRANSLATION;
    }

    @Override
    public boolean providesOwnCard() {
        return true;
    }

    public List<SectionInfo> getSections() {
        return sections;
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        float density = context.getResources().getDisplayMetrics().density;

        MaterialCardView card = new MaterialCardView(context);
        card.setTag("ao3_work_card");
        card.setRadius(16 * density);
        card.setCardElevation(1 * density);
        card.setStrokeWidth((int) (1 * density));
        card.setStrokeColor(Color.parseColor("#E5E7EB"));
        card.setCardBackgroundColor(Color.WHITE);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = (int) (12 * density);
        cardParams.bottomMargin = (int) (16 * density);
        card.setLayoutParams(cardParams);

        LinearLayout contentVertical = new LinearLayout(context);
        contentVertical.setOrientation(LinearLayout.VERTICAL);
        contentVertical.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(contentVertical);

        HostState hostState = new HostState();
        for (SectionInfo s : sections) {
            if (SettingDefinitions.getBooleanDefault(s.enabledKey, true)) {
                hostState.enabledParts.add(s.id);
            }
        }
        card.setTag(R.id.tag_ao3_work_host_state, hostState);
        card.setTag(R.id.tag_enabled_parts, new HashSet<>(hostState.enabledParts));

        ThemePalette initialPalette = ThemeManager.getInstance(context).getAppPalette();
        if (initialPalette == null) {
            initialPalette = ThemePalette.getDefaultReader();
        }

        boolean hasNonCjkLabel = false;
        for (SectionInfo s : sections) {
            if (!isAllCjk(context.getString(s.labelRes))) {
                hasNonCjkLabel = true;
                break;
            }
        }
        int leftWidthDp = hasNonCjkLabel ? 96 : 65;

        int resetSize = (int) (24 * density);
        int baseMinHeightPx = (int) (MIN_ROW_HEIGHT_DP * density);

        for (int i = 0; i < sections.size(); i++) {
            final SectionInfo section = sections.get(i);

            if (i > 0) {
                View hDivider = new View(context);
                hDivider.setTag("row_divider");
                LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (int) (1 * density));
                hDivider.setLayoutParams(divParams);
                hDivider.setBackgroundColor(Color.parseColor("#E5E7EB"));
                contentVertical.addView(hDivider);
            }

            // 1. 左侧竖栏切换按钮 (Toggle Switch + 下方居中精准重置图标)
            FrameLayout leftBtn = new FrameLayout(context);
            leftBtn.setTag("left_btn_" + section.id);
            leftBtn.setClickable(true);
            leftBtn.setFocusable(true);
            leftBtn.setHapticFeedbackEnabled(false);
            TypedValue outValue = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
            leftBtn.setForeground(ContextCompat.getDrawable(context, outValue.resourceId));

            LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(
                    (int) (leftWidthDp * density), LinearLayout.LayoutParams.MATCH_PARENT);
            leftBtn.setLayoutParams(leftParams);

            View indicator = new View(context);
            indicator.setTag("indicator_" + section.id);
            FrameLayout.LayoutParams indParams = new FrameLayout.LayoutParams(
                    (int) (3.5f * density), FrameLayout.LayoutParams.MATCH_PARENT);
            indParams.gravity = Gravity.START;
            indicator.setLayoutParams(indParams);
            indicator.setBackgroundColor(Color.parseColor("#2563EB"));
            leftBtn.addView(indicator);

            LinearLayout leftContent = new LinearLayout(context);
            leftContent.setOrientation(LinearLayout.VERTICAL);
            leftContent.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout.LayoutParams leftContentParams = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            leftContentParams.gravity = Gravity.CENTER;
            leftContent.setPadding((int) (6 * density), (int) (6 * density), (int) (5 * density), (int) (6 * density));
            leftContent.setLayoutParams(leftContentParams);

            TextView tvLabel = new TextView(context);
            tvLabel.setTag("label_" + section.id);
            String displayLabel = context.getString(section.labelRes);
            if (displayLabel.length() == 4 && !displayLabel.contains("\n") && isAllCjk(displayLabel)) {
                displayLabel = displayLabel.substring(0, 2) + "\n" + displayLabel.substring(2);
            }
            tvLabel.setText(displayLabel);
            tvLabel.setTextSize(hasNonCjkLabel ? 11.5f : 13f);
            tvLabel.setGravity(Gravity.CENTER);
            tvLabel.setLineSpacing(0f, 1.15f);
            tvLabel.setTypeface(null, Typeface.BOLD);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                tvLabel.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            }
            tvLabel.setTextColor(Color.parseColor("#2563EB"));
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    hasNonCjkLabel ? LinearLayout.LayoutParams.MATCH_PARENT : LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            labelParams.gravity = Gravity.CENTER_HORIZONTAL;
            tvLabel.setLayoutParams(labelParams);
            leftContent.addView(tvLabel);

            ImageView leftReset = new ImageView(context);
            leftReset.setTag("left_reset_" + section.id);
            LinearLayout.LayoutParams leftResetParams = new LinearLayout.LayoutParams(resetSize, resetSize);
            leftResetParams.gravity = Gravity.CENTER_HORIZONTAL;
            leftResetParams.topMargin = (int) (3 * density);
            leftReset.setLayoutParams(leftResetParams);
            leftReset.setPadding((int) (3 * density), (int) (3 * density), (int) (3 * density), (int) (3 * density));
            leftReset.setImageResource(R.drawable.ic_restore);
            leftReset.setBackground(createIconRippleDrawable(context, initialPalette));
            leftReset.setVisibility(View.GONE);
            leftReset.setClickable(false);
            leftReset.setHapticFeedbackEnabled(false);
            leftContent.addView(leftReset);

            leftBtn.addView(leftContent);

            Ao3SectionRowLayout rowLayout = new Ao3SectionRowLayout(context, leftBtn, baseMinHeightPx);
            rowLayout.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            rowLayout.addView(leftBtn);

            // 2. 竖向分割线
            View vDivider = new View(context);
            vDivider.setTag("v_divider");
            LinearLayout.LayoutParams vDivParams = new LinearLayout.LayoutParams(
                    (int) (1 * density), LinearLayout.LayoutParams.MATCH_PARENT);
            vDivider.setLayoutParams(vDivParams);
            vDivider.setBackgroundColor(Color.parseColor("#E5E7EB"));
            rowLayout.addView(vDivider);

            // 3. 右侧对应专属设置项区域
            LinearLayout rightArea = new LinearLayout(context);
            rightArea.setTag("right_area_" + section.id);
            rightArea.setOrientation(LinearLayout.VERTICAL);
            rightArea.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            rightParams.gravity = Gravity.CENTER_VERTICAL;
            rightArea.setLayoutParams(rightParams);
            rightArea.setMinimumHeight(baseMinHeightPx);
            rightArea.setPadding((int) (12 * density), (int) (6 * density), (int) (12 * density), (int) (6 * density));

            List<SettingDefinition<?>> childDefs = SettingDefinitions.getByGroup(section.group);
            if (childDefs != null && !childDefs.isEmpty()) {
                for (int c = 0; c < childDefs.size(); c++) {
                    final SettingDefinition<?> childDef = childDefs.get(c);
                    ViewTemplate template = childDef.getViewTemplate();
                    if (template == null) continue;

                    View childView = template.createView(context);
                    if (childView != null) {
                        childView.setTag(childDef.getKey());
                        template.setOnValueChangedListener(childView, newVal -> {
                            HostState state = getOrCreateHostState(card);
                            if (state.isUpdatingUi) return;
                            SettingManager sm = resolveSettingManager(card, state);
                            SettingContext ctx = resolveSettingContext(state);
                            if (sm != null) {
                                sm.set(childDef.getKey(), newVal, ctx);
                            }
                            notifyScopedChanged(card, childDef.getKey(), newVal);
                        });
                        rightArea.addView(childView);
                    }
                }
            }

            rowLayout.addView(rightArea);
            contentVertical.addView(rowLayout);

            // 点击左侧按钮其余区域切换该部分开关；精准点击 leftReset 则独立恢复跟随上层
            leftBtn.setOnClickListener(v -> {
                HostState state = getOrCreateHostState(card);
                if (state.isUpdatingUi) return;
                SettingManager sm = resolveSettingManager(card, state);
                SettingContext ctx = resolveSettingContext(state);
                if (sm == null) return;
                boolean defaultEnabled = SettingDefinitions.getBooleanDefault(section.enabledKey, true);
                boolean curEnabled = Boolean.TRUE.equals(sm.get(section.enabledKey, Boolean.class, ctx, defaultEnabled));
                boolean nextEnabled = !curEnabled;
                sm.set(section.enabledKey, nextEnabled, ctx);
                notifyScopedChanged(card, section.enabledKey, nextEnabled);
            });
        }

        applyTheme(card, initialPalette);
        bindScopedState(card, SettingContext.global(), null);
        return card;
    }

    public void bindScopeContext(@Nullable View view,
                                 @Nullable SettingScopeCoordinator scopeCoordinator,
                                 @Nullable SettingManager settingsManager,
                                 @Nullable ScopedChildChangeListener changeListener) {
        if (view == null) return;
        HostState state = getOrCreateHostState(view);
        state.scopeCoordinator = scopeCoordinator;
        state.settingsManager = settingsManager;
        state.changeListener = changeListener;
    }

    public void bindScopedState(@Nullable View view,
                                @Nullable SettingContext settingContext,
                                @Nullable LevelSettings effectiveSettings) {
        if (view == null) return;
        HostState state = getOrCreateHostState(view);
        SettingContext ctx = (settingContext != null) ? settingContext : resolveSettingContext(state);
        SettingManager sm = resolveSettingManager(view, state);
        LevelSettings effective = effectiveSettings;
        if (effective == null && sm != null) {
            effective = sm.getEffectiveSettings(ctx);
        }
        if (effective == null) {
            effective = new LevelSettings();
        }

        state.currentContext = ctx;
        state.currentEffectiveSettings = effective;

        ThemePalette pal = (ThemePalette) view.getTag(R.id.tag_theme_palette);
        if (pal == null) {
            pal = ThemeManager.getInstance(view.getContext()).resolveAppPalette();
        }

        SettingScope scope = ctx.getScope();
        state.isUpdatingUi = true;
        try {
            state.enabledParts.clear();
            state.customizedLeftParts.clear();

            for (SectionInfo section : sections) {
                boolean defaultEnabled = SettingDefinitions.getBooleanDefault(section.enabledKey, true);
                boolean isEnabled = (sm == null) ? defaultEnabled : Boolean.TRUE.equals(sm.get(section.enabledKey, Boolean.class, ctx, defaultEnabled));
                boolean isLeftCustomized = (sm != null) && sm.isCustomized(section.enabledKey, ctx);
                if (isEnabled) {
                    state.enabledParts.add(section.id);
                }
                if (isLeftCustomized) {
                    state.customizedLeftParts.add(section.id);
                }
                updateLeftSectionState(view, section, isEnabled, isLeftCustomized, scope, pal);
                refreshSectionChildren(view, section, isEnabled, ctx, effective, sm);
            }
            view.setTag(R.id.tag_enabled_parts, new HashSet<>(state.enabledParts));
        } finally {
            state.isUpdatingUi = false;
        }
    }

    @Override
    public void applyTo(View targetView) {
        // 无需额外实现
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;
        HostState state = getOrCreateHostState(view);
        bindScopedState(view, resolveSettingContext(state), state.currentEffectiveSettings);
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        if (view != null) {
            view.setTag(R.id.tag_value_listener, listener);
        }
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        if (view == null) return;
        view.setAlpha(isAvailable ? 1.0f : 0.38f);
        view.setEnabled(isAvailable);
        for (SectionInfo section : sections) {
            View leftBtn = view.findViewWithTag("left_btn_" + section.id);
            if (leftBtn != null) {
                leftBtn.setEnabled(isAvailable);
            }
            View leftReset = view.findViewWithTag("left_reset_" + section.id);
            if (leftReset != null) {
                leftReset.setEnabled(isAvailable);
            }
        }
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;
        view.setTag(R.id.tag_theme_palette, palette);

        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            card.setCardBackgroundColor(palette.cardBg);
            card.setStrokeColor(palette.divider);
        }

        List<View> rowDividers = findViewsWithTag(view, "row_divider");
        for (View d : rowDividers) {
            d.setBackgroundColor(palette.divider);
        }
        List<View> vDividers = findViewsWithTag(view, "v_divider");
        for (View d : vDividers) {
            d.setBackgroundColor(palette.divider);
        }

        HostState state = getOrCreateHostState(view);
        SettingContext ctx = resolveSettingContext(state);
        SettingScope scope = ctx.getScope();
        SettingManager sm = resolveSettingManager(view, state);

        for (SectionInfo section : sections) {
            boolean isEnabled = state.enabledParts.contains(section.id);
            boolean isLeftCustomized = state.customizedLeftParts.contains(section.id);
            updateLeftSectionState(view, section, isEnabled, isLeftCustomized, scope, palette);

            View rightArea = view.findViewWithTag("right_area_" + section.id);
            if (rightArea instanceof android.view.ViewGroup) {
                android.view.ViewGroup vg = (android.view.ViewGroup) rightArea;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View child = vg.getChildAt(i);
                    Object tag = child.getTag();
                    if (tag instanceof SettingKey) {
                        SettingKey childKey = (SettingKey) tag;
                        SettingDefinition<?> childDef = SettingDefinitions.getByKey(childKey);
                        if (childDef != null && childDef.getViewTemplate() != null) {
                            childDef.getViewTemplate().applyTheme(child, palette);
                        }
                    }
                }
            }
            refreshSectionChildren(view, section, isEnabled, ctx, state.currentEffectiveSettings, sm);
        }
    }

    private void updateLeftSectionState(View root,
                                        SectionInfo section,
                                        boolean isEnabled,
                                        boolean isCustomized,
                                        SettingScope scope,
                                        @Nullable ThemePalette palette) {
        if (root == null) return;

        View leftBtn = root.findViewWithTag("left_btn_" + section.id);
        View indicator = root.findViewWithTag("indicator_" + section.id);
        TextView tvLabel = root.findViewWithTag("label_" + section.id);
        ImageView leftReset = root.findViewWithTag("left_reset_" + section.id);

        ThemePalette pal = palette != null ? palette : ThemeManager.getInstance(root.getContext()).resolveAppPalette();
        int accentColor = pal.accent;
        int cardBg = pal.cardBg;
        int primaryBg = pal.primaryBg;
        int textSecondary = pal.textSecondary;

        if (leftBtn != null) {
            if (isEnabled) {
                int activeBg = ColorUtils.setAlphaComponent(accentColor, 32);
                leftBtn.setBackgroundColor(activeBg);
            } else {
                int inactiveBg = ColorUtils.blendARGB(cardBg, primaryBg, 0.5f);
                leftBtn.setBackgroundColor(inactiveBg);
            }
        }

        if (indicator != null) {
            indicator.setBackgroundColor(isEnabled ? accentColor : Color.TRANSPARENT);
            indicator.setVisibility(isEnabled ? View.VISIBLE : View.INVISIBLE);
        }

        boolean showCustomized = (scope != null && scope != SettingScope.GLOBAL && isCustomized);
        int highlightColor = showCustomized ? resolveScopeHighlightColor(scope, pal) : accentColor;

        if (tvLabel != null) {
            if (showCustomized) {
                tvLabel.setTextColor(highlightColor);
            } else {
                tvLabel.setTextColor(isEnabled ? accentColor : textSecondary);
            }
            tvLabel.setTypeface(null, isEnabled ? Typeface.BOLD : Typeface.NORMAL);
        }

        if (leftReset != null) {
            if (showCustomized) {
                leftReset.setVisibility(View.VISIBLE);
                leftReset.setClickable(true);
                leftReset.setImageTintList(ColorStateList.valueOf(highlightColor));
                leftReset.setBackground(createIconRippleDrawable(root.getContext(), pal));
                leftReset.setOnClickListener(v -> {
                    HostState state = getOrCreateHostState(root);
                    if (state.isUpdatingUi) return;
                    SettingManager sm = resolveSettingManager(root, state);
                    SettingContext ctx = resolveSettingContext(state);
                    if (sm != null && !ctx.isGlobal()) {
                        sm.reset(section.enabledKey, ctx);
                        notifyScopedChanged(root, section.enabledKey, null);
                    }
                });
            } else {
                leftReset.setVisibility(View.GONE);
                leftReset.setClickable(false);
                leftReset.setOnClickListener(null);
            }
        }
    }

    private void refreshSectionChildren(View root,
                                        SectionInfo section,
                                        boolean isSectionEnabled,
                                        @NonNull SettingContext settingContext,
                                        @Nullable LevelSettings effectiveSettings,
                                        @Nullable SettingManager sm) {
        if (root == null || section == null) return;
        View rightArea = root.findViewWithTag("right_area_" + section.id);
        if (!(rightArea instanceof android.view.ViewGroup)) return;

        LevelSettings effective = effectiveSettings;
        if (effective == null && sm != null) {
            effective = sm.getEffectiveSettings(settingContext);
        }
        if (effective == null) {
            effective = new LevelSettings();
        }

        SettingScope scope = settingContext.getScope();
        List<SettingDefinition<?>> childDefs = SettingDefinitions.getByGroup(section.group);
        if (childDefs == null) return;

        for (SettingDefinition<?> childDef : childDefs) {
            ViewTemplate childTemplate = childDef.getViewTemplate();
            if (childTemplate == null) continue;

            View childView = rightArea.findViewWithTag(childDef.getKey());
            if (childView == null) continue;

            if (!childDef.supportsScope(scope)) {
                childView.setVisibility(View.GONE);
                continue;
            }

            ViewStatus status = childDef.evaluateStatus(effective, scope);
            if (!isSectionEnabled && status != ViewStatus.HIDDEN) {
                status = ViewStatus.DISABLED;
            }
            if (status == ViewStatus.HIDDEN) {
                childView.setVisibility(View.GONE);
                continue;
            }
            childView.setVisibility(View.VISIBLE);

            Object childVal = (sm != null)
                    ? sm.get(childDef.getKey(), settingContext)
                    : childDef.getDefaultValue();
            childTemplate.bindValue(childView, childVal);

            boolean isCustomized = sm != null && sm.isCustomized(childDef.getKey(), settingContext);
            final SettingKey childKey = childDef.getKey();
            childTemplate.updateCustomizedState(childView, isCustomized, scope, () -> {
                HostState curHost = getOrCreateHostState(root);
                SettingManager curSm = resolveSettingManager(root, curHost);
                SettingContext curCtx = resolveSettingContext(curHost);
                if (curSm != null && !curCtx.isGlobal()) {
                    curSm.reset(childKey, curCtx);
                    notifyScopedChanged(root, childKey, null);
                }
            });
            childTemplate.updateStatus(childView, status);
        }
    }

    private void notifyScopedChanged(View root, @NonNull SettingKey key, @Nullable Object newValue) {
        HostState state = getOrCreateHostState(root);
        if (state.changeListener != null) {
            state.changeListener.onScopedChildChanged(key, newValue);
        } else {
            SettingContext ctx = resolveSettingContext(state);
            SettingManager sm = resolveSettingManager(root, state);
            bindScopedState(root, ctx, sm != null ? sm.getEffectiveSettings(ctx) : null);
        }
    }

    @NonNull
    private static HostState getOrCreateHostState(View view) {
        Object tag = view.getTag(R.id.tag_ao3_work_host_state);
        if (tag instanceof HostState) {
            return (HostState) tag;
        }
        HostState state = new HostState();
        view.setTag(R.id.tag_ao3_work_host_state, state);
        return state;
    }

    @NonNull
    private static SettingContext resolveSettingContext(@NonNull HostState state) {
        if (state.scopeCoordinator != null) {
            return state.scopeCoordinator.getCurrentSettingContext();
        }
        return state.currentContext;
    }

    @Nullable
    private static SettingManager resolveSettingManager(@NonNull View view, @NonNull HostState state) {
        if (state.settingsManager != null) {
            return state.settingsManager;
        }
        try {
            return SettingManager.getInstance(view.getContext());
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<View> findViewsWithTag(View root, String tag) {
        List<View> results = new ArrayList<>();
        findViewsWithTagRecursive(root, tag, results);
        return results;
    }

    private void findViewsWithTagRecursive(View root, String tag, List<View> outList) {
        if (root == null) return;
        if (tag.equals(root.getTag())) {
            outList.add(root);
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                findViewsWithTagRecursive(vg.getChildAt(i), tag, outList);
            }
        }
    }
}
