package io.github.lecret4.zreader.ao3.adapter;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Looper;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.ui.Ao3CardActionHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3CardShadowDrawable;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkLinkHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkStatsView;
import io.github.lecret4.zreader.ao3.ui.DottedUnderlineSpan;
import io.github.lecret4.zreader.ao3.ui.InteractiveUnderlineSpan;
import io.github.lecret4.zreader.ao3.ui.LinkTouchListener;
import io.github.lecret4.zreader.ao3.ui.SolidUnderlineSpan;
import io.github.lecret4.zreader.ao3.ui.SummaryTouchListener;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.common.progress.CardProgressVisualView;
import io.github.lecret4.zreader.common.progress.ProgressVisualManager;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ErrorWidget;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Spinner;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SpinnerView;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.translation.repository.TranslationRepository;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * AO3 作品卡片适配器 (Ao3WorkAdapter)
 * 1:1 还原 AO3 官方作品卡片：直角卡片悬浮投影、2x2 状态徽章、标题/日期/作者/同人圈自然排版、按单词换行的无边框虚线标签流、简介及两行自适应元数据。
 * 卡片所有视图移除一切点击事件。
 */
public class Ao3WorkAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int TYPE_HEADER = 0;
    public static final int TYPE_WORK = 1;
    public static final int TYPE_FOOTER = 2;
    public static final int TYPE_EMPTY = 3;

    private View headerView;
    private View footerView;
    private View emptyView;

    public interface OnWorkItemActionListener {
        void onAddShelfClick(Ao3WorkItem work, int position);
        void onReadNowClick(Ao3WorkItem work, int position);
        default void onReadAndAddShelfClick(@NonNull Ao3WorkItem work, int position) {}
        default void onAuthorClick(@NonNull Ao3WorkItem work) {}
        default void onSeriesClick(@NonNull Ao3SeriesInfo series) {}
        default void onFilterAction(@NonNull String targetType,
                                    @NonNull String targetValue,
                                    boolean isOverride,
                                    boolean searchImmediately) {}
        default void onRetryTranslation(@NonNull Ao3WorkItem work) {}
    }

    private final Context context;
    private final List<Ao3WorkItem> works = new ArrayList<>();
    private String searchKeyword = "";
    private ThemePalette currentPalette;
    private OnWorkItemActionListener actionListener;
    private boolean translationEnabled = false;

    public Ao3WorkAdapter(@NonNull Context context) {
        this.context = context;
    }

    public void setTranslationEnabled(boolean enabled) {
        if (this.translationEnabled != enabled) {
            this.translationEnabled = enabled;
            notifyDataSetChanged();
        }
    }

    public boolean isTranslationEnabled() {
        return translationEnabled;
    }

    public void setActionListener(OnWorkItemActionListener actionListener) {
        this.actionListener = actionListener;
    }

    public void setHeaderView(View headerView) {
        this.headerView = headerView;
        notifyDataSetChanged();
    }

    public void setFooterView(View footerView) {
        this.footerView = footerView;
        notifyDataSetChanged();
    }

    public void setEmptyView(@Nullable View emptyView) {
        this.emptyView = emptyView;
        notifyDataSetChanged();
    }

    public View getHeaderView() {
        return headerView;
    }

    public View getFooterView() {
        return footerView;
    }

    @Nullable
    public View getEmptyView() {
        return emptyView;
    }

    private RecyclerView attachedRecyclerView;

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.attachedRecyclerView = recyclerView;
        recyclerView.setItemAnimator(null);
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        this.attachedRecyclerView = null;
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder baseHolder) {
        super.onViewRecycled(baseHolder);
        if (baseHolder instanceof WorkViewHolder) {
            WorkViewHolder workHolder = (WorkViewHolder) baseHolder;
            if (workHolder.progressVisualView != null) {
                AppServices.getProgressVisualManager().unbindTarget(workHolder.progressVisualView);
            }
        }
    }

    public int getWorksCount() {
        return works.size();
    }

    public List<Ao3WorkItem> getWorks() {
        return works;
    }

    public void notifyWorkChanged(@Nullable String workId, @Nullable Ao3WorkUpdatePayload payload) {
        if (workId == null) return;
        if (attachedRecyclerView != null && (attachedRecyclerView.isComputingLayout()
                || attachedRecyclerView.isInLayout()
                || attachedRecyclerView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE
                || Looper.myLooper() != Looper.getMainLooper())) {
            attachedRecyclerView.post(() -> notifyWorkChangedWhenSafe(workId, payload));
        } else {
            notifyWorkChangedImmediate(workId, payload);
        }
    }

    private void notifyWorkChangedWhenSafe(@NonNull String workId, @Nullable Ao3WorkUpdatePayload payload) {
        if (attachedRecyclerView == null) {
            return;
        }
        if (attachedRecyclerView.isComputingLayout() || attachedRecyclerView.isInLayout()) {
            attachedRecyclerView.post(() -> notifyWorkChangedWhenSafe(workId, payload));
            return;
        }
        notifyWorkChangedImmediate(workId, payload);
    }

    private void notifyWorkChangedImmediate(@NonNull String workId, @Nullable Ao3WorkUpdatePayload payload) {
        for (int i = 0; i < works.size(); i++) {
            if (workId.equals(works.get(i).getId())) {
                int adapterPos = (headerView != null) ? i + 1 : i;
                if (payload != null) {
                    notifyItemChanged(adapterPos, payload);
                } else {
                    notifyItemChanged(adapterPos);
                }
                break;
            }
        }
    }

    public void notifyWorkChanged(@Nullable String workId) {
        if (workId == null) return;
        notifyWorkChanged(workId, null);
    }

    public void notifyShelfStatusChanged(@Nullable List<String> changedWorkIds) {
        if (changedWorkIds == null || changedWorkIds.isEmpty()) {
            return;
        }
        Ao3WorkUpdatePayload payload = new Ao3WorkUpdatePayload();
        payload.setShelfStatusUpdated(true);
        for (String workId : changedWorkIds) {
            notifyWorkChanged(workId, payload);
        }
    }

    public void setWorks(List<Ao3WorkItem> newWorks) {
        this.works.clear();
        if (newWorks != null) {
            this.works.addAll(newWorks);
        }
        notifyDataSetChanged();
    }

    public void setSearchKeyword(String keyword) {
        this.searchKeyword = keyword != null ? keyword.trim() : "";
        notifyDataSetChanged();
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            HeaderViewHolder h = new HeaderViewHolder(headerView);
            h.setIsRecyclable(false);
            return h;
        } else if (viewType == TYPE_FOOTER) {
            FooterViewHolder f = new FooterViewHolder(footerView);
            f.setIsRecyclable(false);
            return f;
        } else if (viewType == TYPE_EMPTY) {
            EmptyViewHolder e = new EmptyViewHolder(emptyView);
            e.setIsRecyclable(false);
            return e;
        }
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_ao3_work, parent, false);
        return new WorkViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder baseHolder, int position) {
        if (!(baseHolder instanceof WorkViewHolder)) {
            return;
        }

        WorkViewHolder holder = (WorkViewHolder) baseHolder;
        int workIndex = (headerView != null) ? position - 1 : position;
        if (workIndex < 0 || workIndex >= works.size()) return;
        Ao3WorkItem work = works.get(workIndex);
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;

        SettingManager sm = AppServices.getSettingManager();
        io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config =
                io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(sm);

        // 1. 卡片左右边距、上下间距、背景底色不透明度与边框/投影
        if (holder.appliedPalette != palette
                || holder.appliedCardBgOpacity != config.cardBgOpacity
                || holder.appliedHideBorder != config.hideBorder
                || holder.appliedBorderOpacity != config.borderOpacity
                || holder.appliedHorizontalMarginDp != config.horizontalMarginDp
                || holder.appliedVerticalSpacingDp != config.verticalSpacingDp) {
            applyCardSurface(holder.cardRoot, holder.layoutCardInner, holder.layoutCardContent, palette, density, config);
            holder.appliedPalette = palette;
            holder.appliedCardBgOpacity = config.cardBgOpacity;
            holder.appliedHideBorder = config.hideBorder;
            holder.appliedBorderOpacity = config.borderOpacity;
            holder.appliedHorizontalMarginDp = config.horizontalMarginDp;
            holder.appliedVerticalSpacingDp = config.verticalSpacingDp;
        }

        // 2. 4 象限微徽章 (固定缩略图)
        bindQuadrantBox(holder, work, palette, density, config);

        // 3. 右上角日期 (单章为发布日，多章更新后为最近更新日)
        if (config.hideDate) {
            holder.tvDate.setVisibility(View.GONE);
        } else {
            holder.tvDate.setVisibility(View.VISIBLE);
            String rawDate = work.getUpdatedDate();
            CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
            applyCardTextStyle(holder.tvDate, config.dateSize, Typeface.NORMAL, config, resolvedFont, 0.0f);
            holder.tvDate.setText(formatAo3Date(rawDate, config.dateFormat));
            holder.tvDate.setTextColor(palette.textSecondary);
        }

        // 4. 标题与作者
        bindTitle(holder, work, palette, config);
        bindAuthor(holder, work, palette, density, config);

        // 5. 同人原典 / 圈子 (单行/多行按单词换行，虚线底纹)
        bindFandoms(holder, work, palette, density, config);

        // 6. 标签流 (警告、配对、角色、自由标签；按单词换行，警告加粗，虚线底纹)
        bindTags(holder, work, palette, density, config);

        // 7. 作品简介 (纯净文本排版)
        bindSummary(holder, work, palette, config);

        // 7.5 系列信息
        bindSeries(holder, work, palette, density, config);

        // 8. 底部两行统计元信息 (字号动态同步统一缩放)
        if (config.hideStats) {
            holder.statsView.setVisibility(View.GONE);
        } else {
            holder.statsView.setVisibility(View.VISIBLE);
            holder.statsView.setStats(work, palette.primaryText, config);
        }

        // 9. 方案 4: 底部操作栏 (加入书架 / 立即阅读)
        bindActions(holder, work, palette, position);

        // 10. 任务进度状态 (翻译/下载)
        bindTargetProgress(holder, work, palette);

        // 11. 移除卡片外层无关点击事件
        disableCardOuterClicks(holder);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder baseHolder, int position, @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(baseHolder, position, payloads);
            return;
        }

        if (!(baseHolder instanceof WorkViewHolder)) {
            return;
        }

        Ao3WorkUpdatePayload merged = new Ao3WorkUpdatePayload();
        boolean hasPayload = false;
        for (Object p : payloads) {
            if (p instanceof Ao3WorkUpdatePayload) {
                merged.mergeWith((Ao3WorkUpdatePayload) p);
                hasPayload = true;
            }
        }

        if (!hasPayload || merged.isEmpty()) {
            super.onBindViewHolder(baseHolder, position, payloads);
            return;
        }

        WorkViewHolder holder = (WorkViewHolder) baseHolder;
        int workIndex = (headerView != null) ? position - 1 : position;
        if (workIndex < 0 || workIndex >= works.size()) return;
        Ao3WorkItem work = works.get(workIndex);
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;
        io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config =
                io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(AppServices.getSettingManager());

        boolean hasContentUpdate = merged.isTitleUpdated()
                || merged.isSummaryUpdated()
                || !merged.getUpdatedTagNames().isEmpty();
        if (merged.isTitleUpdated()) {
            bindTitle(holder, work, palette, config);
        }
        if (merged.isSummaryUpdated()) {
            bindSummary(holder, work, palette, config);
        }
        if (!merged.getUpdatedTagNames().isEmpty()) {
            bindFandoms(holder, work, palette, density, config);
            bindTags(holder, work, palette, density, config);
        }
        if (hasContentUpdate || merged.isShelfStatusUpdated()) {
            bindActions(holder, work, palette, position);
        }
        if (hasContentUpdate) {
            bindTargetProgress(holder, work, palette);
            disableCardOuterClicks(holder);
        }
    }

    public static void applyCardSurface(@Nullable View cardRoot,
                                        @Nullable View cardInner,
                                        @Nullable View cardContent,
                                        @NonNull ThemePalette palette,
                                        float density,
                                        @NonNull io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config) {
        if (cardRoot != null) {
            ViewGroup.LayoutParams lp = cardRoot.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                int marginPx = Math.round(config.horizontalMarginDp * density);
                int bottomMarginPx = Math.round(config.verticalSpacingDp * density);
                if (mlp.leftMargin != marginPx || mlp.rightMargin != marginPx || mlp.bottomMargin != bottomMarginPx) {
                    mlp.leftMargin = marginPx;
                    mlp.rightMargin = marginPx;
                    mlp.bottomMargin = bottomMarginPx;
                    cardRoot.setLayoutParams(mlp);
                }
            }
        }

        // 卡片正文底色独立绘制在 layout_card_content 上，确保"作品卡片不透明度"不影响底部操作栏
        if (cardContent != null) {
            int cardBgWithAlpha = ColorUtils.setAlphaComponent(palette.cardBg, config.getCardBgAlphaByte());
            cardContent.setBackground(Color.alpha(cardBgWithAlpha) > 0 ? new ColorDrawable(cardBgWithAlpha) : null);
        }

        if (cardInner == null) return;
        if (config.hideBorder) {
            cardInner.setBackground(null);
            cardInner.setPadding(0, 0, 0, 0);
            return;
        }
        int strokeWidthPx = Math.max(1, Math.round(1.6f * density));
        int shadowPadLeftPx = Math.round(3.0f * density);
        int shadowPadTopPx = Math.round(3.0f * density);
        int shadowPadRightPx = Math.round(8.0f * density);
        int shadowPadBottomPx = Math.round(8.0f * density);
        int effectiveBorderColor = config.resolveBorderColor(palette);

        Ao3CardShadowDrawable cardShadowDrawable = Ao3CardShadowDrawable.createWithStrokeColor(
                Color.TRANSPARENT, effectiveBorderColor, palette.primaryBg, palette.isDark,
                strokeWidthPx, shadowPadLeftPx, shadowPadTopPx, shadowPadRightPx, shadowPadBottomPx, density
        );
        cardInner.setBackground(cardShadowDrawable);

        // 内边距与边框整数像素完全对齐，确保子视图紧贴描边内沿且绝不留缝或溢色
        int cardPadLeft = shadowPadLeftPx + strokeWidthPx;
        int cardPadTop = shadowPadTopPx + strokeWidthPx;
        int cardPadRight = shadowPadRightPx + strokeWidthPx;
        int cardPadBottom = shadowPadBottomPx + strokeWidthPx;
        cardInner.setPadding(cardPadLeft, cardPadTop, cardPadRight, cardPadBottom);
    }

    public static void applyCardTextStyle(@Nullable TextView tv,
                                          float sizeSp,
                                          int style,
                                          @NonNull io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config,
                                          @NonNull CustomFontManager.ResolvedFont resolvedFont,
                                          float extraLetterSpacing) {
        if (tv == null) return;
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(1.0f, sizeSp));
        tv.setLetterSpacing(Math.max(0.0f, config.cardLetterSpacing + extraLetterSpacing));
        CustomFontManager.applyFont(tv, resolvedFont.typeface, style, config.cardFontWeight, resolvedFont.weightAppliedNatively);
    }

    public static void applyActionsAppearance(@Nullable View layoutWorkActions,
                                              @Nullable View viewActionsTopDivider,
                                              @Nullable View viewActionsCenterDivider,
                                              @Nullable View btnActionShelf,
                                              @Nullable ImageView ivActionShelfIcon,
                                              @Nullable TextView tvActionShelfText,
                                              @Nullable View btnActionRead,
                                              @Nullable ImageView ivActionReadIcon,
                                              @Nullable TextView tvActionReadText,
                                              @NonNull ThemePalette palette,
                                              float density,
                                              @NonNull Ao3CardRenderConfig config,
                                              boolean withRipple,
                                              boolean isSeriesCard,
                                              boolean isInShelf,
                                              boolean isPreview) {
        if (layoutWorkActions == null) return;
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(
                layoutWorkActions.getContext(), config.cardFontId, config.cardFontWeight);
        int actionBgWithAlpha = ColorUtils.setAlphaComponent(palette.surfaceBg, config.getActionsBgAlphaByte());
        boolean hideBorder = config.hideBorder;
        int strokeColor = config.resolveBorderColor(palette);
        int strokePx = Math.max(1, (int) Math.round(0.5f * density));

        layoutWorkActions.setBackgroundColor(Color.TRANSPARENT);

        if (isSeriesCard) {
            layoutWorkActions.setVisibility(View.VISIBLE);
            applyHorizontalDivider(viewActionsTopDivider, hideBorder, strokeColor, strokePx);
            if (viewActionsCenterDivider != null) {
                viewActionsCenterDivider.setVisibility(View.GONE);
            }
            if (btnActionShelf != null) {
                btnActionShelf.setVisibility(View.GONE);
            }
            if (btnActionRead != null) {
                btnActionRead.setVisibility(View.VISIBLE);
                applyActionButtonStyleAndContent(
                        btnActionRead, ivActionReadIcon, tvActionReadText,
                        SettingDefinitions.AO3_CARD_ACTION_VIEW_SERIES,
                        true, false, actionBgWithAlpha,
                        palette, config, resolvedFont, withRipple);
            }
            return;
        }

        boolean showLeft = config.hasLeftActionButton();
        boolean showRight = config.hasRightActionButton();
        boolean allHidden = !showLeft && !showRight;

        if (allHidden && !isPreview) {
            layoutWorkActions.setVisibility(View.GONE);
            if (viewActionsTopDivider != null) viewActionsTopDivider.setVisibility(View.GONE);
            if (viewActionsCenterDivider != null) viewActionsCenterDivider.setVisibility(View.GONE);
            if (btnActionShelf != null) btnActionShelf.setVisibility(View.GONE);
            if (btnActionRead != null) btnActionRead.setVisibility(View.GONE);
            return;
        }

        layoutWorkActions.setVisibility(View.VISIBLE);
        applyHorizontalDivider(viewActionsTopDivider, hideBorder, strokeColor, strokePx);

        if (allHidden) {
            // 预览模式下全隐藏时保留占位外观以便点击选中 PART_ACTIONS（整体将由预览高亮置灰）
            applyVerticalDivider(viewActionsCenterDivider, hideBorder, strokeColor, strokePx);
            if (btnActionShelf != null) {
                btnActionShelf.setVisibility(View.VISIBLE);
                applyActionButtonStyleAndContent(
                        btnActionShelf, ivActionShelfIcon, tvActionShelfText,
                        SettingDefinitions.AO3_CARD_ACTION_ADD_TO_SHELF,
                        false, false, actionBgWithAlpha,
                        palette, config, resolvedFont, withRipple);
            }
            if (btnActionRead != null) {
                btnActionRead.setVisibility(View.VISIBLE);
                applyActionButtonStyleAndContent(
                        btnActionRead, ivActionReadIcon, tvActionReadText,
                        SettingDefinitions.AO3_CARD_ACTION_READ_NOW,
                        true, false, actionBgWithAlpha,
                        palette, config, resolvedFont, withRipple);
            }
            return;
        }

        boolean singleButton = (showLeft != showRight);
        applyVerticalDivider(viewActionsCenterDivider, hideBorder || singleButton, strokeColor, strokePx);

        if (btnActionShelf != null) {
            if (showLeft) {
                btnActionShelf.setVisibility(View.VISIBLE);
                String leftDisplayAction = Ao3CardRenderConfig.resolveActionsDisplayAction(
                        config.actionsLeftClickAction, config.actionsLeftLongPressAction);
                applyActionButtonStyleAndContent(
                        btnActionShelf, ivActionShelfIcon, tvActionShelfText,
                        leftDisplayAction, singleButton, isInShelf, actionBgWithAlpha,
                        palette, config, resolvedFont, withRipple);
            } else {
                btnActionShelf.setVisibility(View.GONE);
            }
        }

        if (btnActionRead != null) {
            if (showRight) {
                btnActionRead.setVisibility(View.VISIBLE);
                String rightDisplayAction = Ao3CardRenderConfig.resolveActionsDisplayAction(
                        config.actionsRightClickAction, config.actionsRightLongPressAction);
                applyActionButtonStyleAndContent(
                        btnActionRead, ivActionReadIcon, tvActionReadText,
                        rightDisplayAction, true, isInShelf, actionBgWithAlpha,
                        palette, config, resolvedFont, withRipple);
            } else {
                btnActionRead.setVisibility(View.GONE);
            }
        }
    }

    private static void applyHorizontalDivider(@Nullable View divider, boolean hide, int color, int heightPx) {
        if (divider == null) return;
        if (hide) {
            divider.setVisibility(View.GONE);
            return;
        }
        divider.setVisibility(View.VISIBLE);
        divider.setBackgroundColor(color);
        ViewGroup.LayoutParams lp = divider.getLayoutParams();
        if (lp != null && lp.height != heightPx) {
            lp.height = heightPx;
            divider.setLayoutParams(lp);
        }
    }

    private static void applyVerticalDivider(@Nullable View divider, boolean hide, int color, int widthPx) {
        if (divider == null) return;
        if (hide) {
            divider.setVisibility(View.GONE);
            return;
        }
        divider.setVisibility(View.VISIBLE);
        divider.setBackgroundColor(color);
        ViewGroup.LayoutParams lp = divider.getLayoutParams();
        if (lp != null && lp.width != widthPx) {
            lp.width = widthPx;
            divider.setLayoutParams(lp);
        }
    }

    private static void applyActionButtonStyleAndContent(@NonNull View btn,
                                                         @Nullable ImageView ivIcon,
                                                         @Nullable TextView tvText,
                                                         @NonNull String displayAction,
                                                         boolean isEmphasized,
                                                         boolean isInShelf,
                                                         int actionBgWithAlpha,
                                                         @NonNull ThemePalette palette,
                                                         @NonNull Ao3CardRenderConfig config,
                                                         @NonNull CustomFontManager.ResolvedFont resolvedFont,
                                                         boolean withRipple) {
        if (withRipple) {
            int rippleColor = isEmphasized
                    ? ColorUtils.setAlphaComponent(palette.accent, 0x36)
                    : ColorUtils.setAlphaComponent(palette.isDark ? Color.WHITE : palette.primaryText, palette.isDark ? 0x28 : 0x1E);
            btn.setBackground(createActionRipple(actionBgWithAlpha, rippleColor));
        } else {
            btn.setBackground(Color.alpha(actionBgWithAlpha) > 0 ? new ColorDrawable(actionBgWithAlpha) : null);
        }

        int textStyle = isEmphasized ? Typeface.BOLD : Typeface.NORMAL;
        applyCardTextStyle(tvText, config.actionsSize, textStyle, config, resolvedFont, 0.0f);

        int iconRes;
        int textRes;
        int contentColor;
        if (SettingDefinitions.AO3_CARD_ACTION_VIEW_SERIES.equalsIgnoreCase(displayAction)) {
            iconRes = R.drawable.ic_menu_book;
            textRes = R.string.ao3_action_view_series;
            contentColor = palette.accent;
        } else if (SettingDefinitions.AO3_CARD_ACTION_ADD_TO_SHELF.equalsIgnoreCase(displayAction)) {
            if (isInShelf) {
                iconRes = R.drawable.ic_check;
                textRes = R.string.ao3_action_in_shelf;
                contentColor = palette.textMuted;
            } else {
                iconRes = R.drawable.ic_bookmark_add;
                textRes = R.string.action_add_to_shelf;
                contentColor = isEmphasized ? palette.accent : palette.textSecondary;
            }
        } else if (SettingDefinitions.AO3_CARD_ACTION_COPY_LINK.equalsIgnoreCase(displayAction)) {
            iconRes = R.drawable.ic_link;
            textRes = R.string.ao3_action_get_link;
            contentColor = isEmphasized ? palette.accent : palette.textSecondary;
        } else if (SettingDefinitions.AO3_CARD_ACTION_OPEN_OFFICIAL.equalsIgnoreCase(displayAction)
                || SettingDefinitions.AO3_CARD_ACTION_COPY_AND_OPEN_OFFICIAL.equalsIgnoreCase(displayAction)) {
            iconRes = R.drawable.ic_open_in_new;
            textRes = R.string.ao3_action_open_official;
            contentColor = isEmphasized ? palette.accent : palette.textSecondary;
        } else {
            iconRes = R.drawable.ic_menu_book;
            textRes = R.string.action_read_now;
            contentColor = isEmphasized ? palette.accent : palette.textSecondary;
        }

        if (tvText != null) {
            tvText.setText(textRes);
            tvText.setTextColor(contentColor);
        }
        if (ivIcon != null) {
            ivIcon.setImageResource(iconRes);
            ivIcon.setImageTintList(ColorStateList.valueOf(contentColor));
        }
    }

    private static Drawable createActionRipple(int normalColor, int rippleColor) {
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_pressed },
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_hovered },
                new int[] {}
        };
        int[] colors = new int[] {
                rippleColor,
                ColorUtils.setAlphaComponent(rippleColor, 0x80),
                ColorUtils.setAlphaComponent(rippleColor, 0x40),
                rippleColor
        };
        ColorStateList colorStateList = new ColorStateList(states, colors);
        Drawable content = Color.alpha(normalColor) > 0 ? new ColorDrawable(normalColor) : null;
        ColorDrawable mask = new ColorDrawable(Color.WHITE);
        return new RippleDrawable(colorStateList, content, mask);
    }

    private static Drawable createRoundedRipple(int normalColor, int rippleColor, float cornerRadiusPx) {
        int[][] states = new int[][] {
                new int[] { android.R.attr.state_pressed },
                new int[] { android.R.attr.state_focused },
                new int[] { android.R.attr.state_hovered },
                new int[] {}
        };
        int[] colors = new int[] {
                rippleColor,
                ColorUtils.setAlphaComponent(rippleColor, 0x80),
                ColorUtils.setAlphaComponent(rippleColor, 0x40),
                rippleColor
        };
        ColorStateList colorStateList = new ColorStateList(states, colors);
        GradientDrawable content = normalColor != Color.TRANSPARENT ? new GradientDrawable() : null;
        if (content != null) {
            content.setColor(normalColor);
            content.setCornerRadius(cornerRadiusPx);
        }
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(cornerRadiusPx);
        return new RippleDrawable(colorStateList, content, mask);
    }

    private void bindActions(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, int position) {
        if (holder.layoutWorkActions == null) return;
        float density = context.getResources().getDisplayMetrics().density;
        Ao3CardRenderConfig config = Ao3CardRenderConfig.get(AppServices.getSettingManager());

        // 1. 统一应用底部操作栏视觉（系列卡片、左右隐藏/占满整行、按钮文字与图标、配色权重）
        applyActionsAppearance(
                holder.layoutWorkActions,
                holder.viewActionsTopDivider,
                holder.viewActionsCenterDivider,
                holder.btnActionShelf,
                holder.ivActionShelfIcon,
                holder.tvActionShelfText,
                holder.btnActionRead,
                holder.ivActionReadIcon,
                holder.tvActionReadText,
                palette,
                density,
                config,
                true,
                work.isSeriesCard(),
                work.isInShelf(),
                false
        );

        // 2. 绑定交互事件
        if (work.isSeriesCard()) {
            clearActionButtonListeners(holder.btnActionShelf);
            if (holder.btnActionRead != null) {
                holder.btnActionRead.setClickable(true);
                holder.btnActionRead.setLongClickable(false);
                holder.btnActionRead.setOnLongClickListener(null);
                holder.btnActionRead.setOnClickListener(v -> {
                    if (actionListener != null) {
                        actionListener.onSeriesClick(new Ao3SeriesInfo(work.getId(), work.getTitle(), 1));
                    }
                });
            }
            return;
        }

        if (!config.hasAnyActionButton()) {
            clearActionButtonListeners(holder.btnActionShelf);
            clearActionButtonListeners(holder.btnActionRead);
            return;
        }

        if (config.hasLeftActionButton()) {
            bindCustomActionButtonListeners(
                    holder.btnActionShelf,
                    config.actionsLeftClickAction,
                    config.actionsLeftLongPressAction,
                    work,
                    holder
            );
        } else {
            clearActionButtonListeners(holder.btnActionShelf);
        }

        if (config.hasRightActionButton()) {
            bindCustomActionButtonListeners(
                    holder.btnActionRead,
                    config.actionsRightClickAction,
                    config.actionsRightLongPressAction,
                    work,
                    holder
            );
        } else {
            clearActionButtonListeners(holder.btnActionRead);
        }
    }

    private static void clearActionButtonListeners(@Nullable View btn) {
        if (btn == null) return;
        btn.setOnClickListener(null);
        btn.setOnLongClickListener(null);
        btn.setClickable(false);
        btn.setLongClickable(false);
    }

    private void bindCustomActionButtonListeners(@Nullable View btn,
                                                 @NonNull String clickAction,
                                                 @NonNull String longPressAction,
                                                 @NonNull Ao3WorkItem work,
                                                 @NonNull WorkViewHolder holder) {
        if (btn == null) return;
        boolean hasClick = Ao3CardRenderConfig.isActionActive(clickAction);
        boolean hasLongPress = Ao3CardRenderConfig.isActionActive(longPressAction);

        if (hasClick) {
            btn.setOnClickListener(v -> executePartAction(clickAction, work, null, holder, null, 0f, null));
        } else {
            btn.setOnClickListener(null);
        }

        if (hasLongPress) {
            btn.setOnLongClickListener(v -> {
                executePartAction(longPressAction, work, null, holder, null, 0f, null);
                return true;
            });
        } else {
            btn.setOnLongClickListener(null);
        }

        btn.setClickable(hasClick);
        btn.setLongClickable(hasLongPress);
    }

    private void bindTargetProgress(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette) {
        if (holder.progressVisualView == null) return;
        if (palette != null) {
            holder.progressVisualView.applyTheme(palette);
        }

        ProgressVisualManager pvm = AppServices.getProgressVisualManager();
        if (pvm != null) {
            // 必须在每一次绑定卡片时，将 CardProgressVisualView 注册至管理器，保证任务启动时能即刻接收回调与生命周期更新
            pvm.bindTarget(work.getId(), holder.progressVisualView);
        }

        ProgressVisualMission mission = (pvm != null) ? pvm.getTargetMission(work.getId()) : null;

        if (mission != null && mission.isRunning()) {
            if (translationEnabled && work.isTranslated()) {
                if (work.getTranslationData() != null && !work.getTranslationData().isEmpty()) {
                    mission.end(io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_status_translated));
                    if (pvm != null) {
                        pvm.clearTargetMission(work.getId());
                    }
                    holder.progressVisualView.setVisibility(View.GONE);
                    holder.progressVisualView.unbind();
                } else {
                    work.setTranslationStatus(TranslationStatus.ERROR);
                    work.setErrorInfo(holder.itemView.getContext().getString(io.github.lecret4.zreader.R.string.trans_err_no_valid_translation));
                    mission.error(
                            io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_status_failed),
                            io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.trans_err_empty_translation_detail));
                    holder.progressVisualView.setVisibility(View.VISIBLE);
                    holder.progressVisualView.bindMission(mission);
                    holder.progressVisualView.setOnRetryClickListener(() -> {
                        if (mission.canRetry()) {
                            mission.retry();
                        } else if (actionListener != null) {
                            actionListener.onRetryTranslation(work);
                        }
                    });
                }
            } else {
                holder.progressVisualView.setVisibility(View.VISIBLE);
                holder.progressVisualView.bindMission(mission);
            }
        } else if (mission != null && mission.getState() == ProgressVisualMission.State.ERROR) {
            holder.progressVisualView.setVisibility(View.VISIBLE);
            holder.progressVisualView.bindMission(mission);
            holder.progressVisualView.setOnRetryClickListener(() -> {
                if (mission.canRetry()) {
                    mission.retry();
                } else if (actionListener != null) {
                    actionListener.onRetryTranslation(work);
                }
            });
        } else if (translationEnabled && work.isError()) {
            holder.progressVisualView.setVisibility(View.VISIBLE);
            holder.progressVisualView.setOnRetryClickListener(() -> {
                if (actionListener != null) {
                    actionListener.onRetryTranslation(work);
                }
            });
        } else {
            holder.progressVisualView.setVisibility(View.GONE);
            holder.progressVisualView.unbind();
        }
    }

    private void disableCardOuterClicks(WorkViewHolder holder) {
        holder.itemView.setClickable(false);
        holder.itemView.setFocusable(false);
        holder.itemView.setOnClickListener(null);

        holder.layoutCardInner.setClickable(false);
        holder.layoutCardInner.setFocusable(false);
        holder.layoutCardInner.setOnClickListener(null);

        holder.tvDate.setClickable(false);
        holder.tvDate.setLongClickable(false);
        holder.tvDate.setFocusable(false);
        holder.tvDate.setOnClickListener(null);
        holder.tvDate.setOnLongClickListener(null);

        holder.tvAuthor.setClickable(false);
        holder.tvAuthor.setLongClickable(false);
        holder.tvAuthor.setFocusable(false);
        holder.tvAuthor.setOnClickListener(null);
        holder.tvAuthor.setOnLongClickListener(null);

        holder.statsView.setClickable(false);
        holder.statsView.setLongClickable(false);
        holder.statsView.setFocusable(false);
        holder.statsView.setOnClickListener(null);
        holder.statsView.setOnLongClickListener(null);
    }

    private static final class FandomSpanPayload {
        final int index;
        final String fandom;

        FandomSpanPayload(int index, @NonNull String fandom) {
            this.index = index;
            this.fandom = fandom;
        }
    }

    private static final class TagSpanPayload {
        final int index;
        final Ao3Tag tag;

        TagSpanPayload(int index, @NonNull Ao3Tag tag) {
            this.index = index;
            this.tag = tag;
        }
    }

    private static final class SeriesSpanPayload {
        final int index;
        final Ao3SeriesInfo series;

        SeriesSpanPayload(int index, @NonNull Ao3SeriesInfo series) {
            this.index = index;
            this.series = series;
        }
    }

    @NonNull
    private static String resolveEffectiveAction(@NonNull String action, boolean canViewOriginal) {
        if (SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL.equalsIgnoreCase(action)
                || SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_PARA.equalsIgnoreCase(action)
                || SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_ALL.equalsIgnoreCase(action)) {
            return canViewOriginal ? action : SettingDefinitions.AO3_CARD_ACTION_NONE;
        }
        return action;
    }

    private void executePartAction(@NonNull String action,
                                   @NonNull Ao3WorkItem work,
                                   @Nullable Object payload,
                                   @Nullable WorkViewHolder holder,
                                   @Nullable ThemePalette palette,
                                   float density,
                                   @Nullable Ao3CardRenderConfig config) {
        if (!Ao3CardRenderConfig.isActionActive(action)) {
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL.equalsIgnoreCase(action)) {
            if (payload instanceof FandomSpanPayload) {
                work.toggleShowingOriginalFandom(((FandomSpanPayload) payload).index);
                if (holder != null && palette != null && config != null) {
                    bindFandoms(holder, work, palette, density, config);
                }
            } else if (payload instanceof TagSpanPayload) {
                work.toggleShowingOriginalTag(((TagSpanPayload) payload).index);
                if (holder != null && palette != null && config != null) {
                    bindTags(holder, work, palette, density, config);
                }
            } else if (payload instanceof SeriesSpanPayload) {
                work.toggleShowingOriginalSeries(((SeriesSpanPayload) payload).index);
                if (holder != null && palette != null && config != null) {
                    bindSeries(holder, work, palette, density, config);
                }
            } else {
                work.toggleShowingOriginalTitle();
                if (holder != null && palette != null && config != null) {
                    bindTitle(holder, work, palette, config);
                }
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_VIEW_SERIES.equalsIgnoreCase(action)) {
            Ao3SeriesInfo series = (payload instanceof SeriesSpanPayload)
                    ? ((SeriesSpanPayload) payload).series
                    : (payload instanceof Ao3SeriesInfo ? (Ao3SeriesInfo) payload
                            : (work.isSeriesCard() ? new Ao3SeriesInfo(work.getId(), work.getTitle(), 1) : null));
            if (series != null && actionListener != null) {
                actionListener.onSeriesClick(series);
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_VIEW_AUTHOR_WORKS.equalsIgnoreCase(action)) {
            if (actionListener != null) {
                actionListener.onAuthorClick(work);
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_READ_NOW.equalsIgnoreCase(action)) {
            if (actionListener != null) {
                int pos = holder != null ? holder.getAdapterPosition() : RecyclerView.NO_POSITION;
                actionListener.onReadNowClick(work, pos);
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_ADD_TO_SHELF.equalsIgnoreCase(action)) {
            if (work.isInShelf()) {
                Toast.makeText(context, context.getString(R.string.book_already_in_shelf_toast, work.getTitle()), Toast.LENGTH_SHORT).show();
            } else if (actionListener != null) {
                int pos = holder != null ? holder.getAdapterPosition() : RecyclerView.NO_POSITION;
                actionListener.onAddShelfClick(work, pos);
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_READ_AND_ADD_SHELF.equalsIgnoreCase(action)) {
            if (actionListener != null) {
                int pos = holder != null ? holder.getAdapterPosition() : RecyclerView.NO_POSITION;
                actionListener.onReadAndAddShelfClick(work, pos);
            }
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_COPY_LINK.equalsIgnoreCase(action)) {
            Ao3WorkLinkHelper.copyWorkLink(context, work);
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_OPEN_OFFICIAL.equalsIgnoreCase(action)) {
            Ao3WorkLinkHelper.openOfficialPage(context, work);
            return;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_COPY_AND_OPEN_OFFICIAL.equalsIgnoreCase(action)) {
            Ao3WorkLinkHelper.copyWorkLink(context, work);
            Ao3WorkLinkHelper.openOfficialPage(context, work);
            return;
        }
        boolean isOverride = SettingDefinitions.AO3_CARD_ACTION_FILTER_OVERRIDE.equalsIgnoreCase(action)
                || SettingDefinitions.AO3_CARD_ACTION_FILTER_OVERRIDE_SEARCH.equalsIgnoreCase(action);
        boolean isAppend = SettingDefinitions.AO3_CARD_ACTION_FILTER_APPEND.equalsIgnoreCase(action)
                || SettingDefinitions.AO3_CARD_ACTION_FILTER_APPEND_SEARCH.equalsIgnoreCase(action);
        if ((isOverride || isAppend) && actionListener != null) {
            boolean searchNow = SettingDefinitions.AO3_CARD_ACTION_FILTER_OVERRIDE_SEARCH.equalsIgnoreCase(action)
                    || SettingDefinitions.AO3_CARD_ACTION_FILTER_APPEND_SEARCH.equalsIgnoreCase(action);
            if (payload instanceof FandomSpanPayload) {
                actionListener.onFilterAction(
                        Ao3CardActionHelper.TARGET_FANDOM,
                        ((FandomSpanPayload) payload).fandom,
                        isOverride,
                        searchNow
                );
            } else if (payload instanceof TagSpanPayload) {
                Ao3Tag tag = ((TagSpanPayload) payload).tag;
                actionListener.onFilterAction(
                        Ao3CardActionHelper.mapTagType(tag.getType()),
                        tag.getName(),
                        isOverride,
                        searchNow
                );
            } else {
                String author = work.getAuthor() != null ? work.getAuthor().trim() : "";
                if (!author.isEmpty()) {
                    actionListener.onFilterAction(
                            Ao3CardActionHelper.TARGET_AUTHOR,
                            author,
                            isOverride,
                            searchNow
                    );
                }
            }
        }
    }

    private void configureInteractiveSpan(@NonNull InteractiveUnderlineSpan span,
                                          @NonNull String clickAction,
                                          @NonNull String longPressAction,
                                          @Nullable Object payload,
                                          @Nullable InteractiveUnderlineSpan.OnSpanActionListener clickListener,
                                          @Nullable InteractiveUnderlineSpan.OnSpanActionListener longClickListener) {
        boolean hasClick = Ao3CardRenderConfig.isActionActive(clickAction);
        boolean hasLongPress = Ao3CardRenderConfig.isActionActive(longPressAction);
        span.setClickable(hasClick);
        span.setLongClickable(hasLongPress);
        span.setPayload(payload);
        span.setOnClickActionListener(hasClick ? clickListener : null);
        span.setOnLongClickActionListener(hasLongPress ? longClickListener : null);
    }

    private static void configureInteractiveTextView(@NonNull TextView tv, boolean hasInteractiveSpan) {
        tv.setOnTouchListener(hasInteractiveSpan ? LinkTouchListener.getInstance() : null);
        tv.setClickable(false);
        tv.setLongClickable(false);
        tv.setFocusable(false);
    }

    private void configureInteractiveView(@NonNull View target,
                                            @NonNull String clickAction,
                                            @NonNull String longPressAction,
                                            @NonNull Ao3WorkItem work,
                                            @NonNull WorkViewHolder holder,
                                            @NonNull Ao3CardRenderConfig config,
                                            @NonNull ThemePalette palette,
                                            float density,
                                            int origMarginTopDp) {
        boolean hasClick = Ao3CardRenderConfig.isActionActive(clickAction);
        boolean hasLongPress = Ao3CardRenderConfig.isActionActive(longPressAction);
        boolean interactive = hasClick || hasLongPress;

        int padH = interactive ? Math.max(1, Math.round(4.0f * density)) : 0;
        int padV = interactive ? Math.max(1, Math.round(2.5f * density)) : 0;
        int origTopPx = Math.round(origMarginTopDp * density);

        if (target.getPaddingLeft() != padH || target.getPaddingTop() != padV
                || target.getPaddingRight() != padH || target.getPaddingBottom() != padV) {
            target.setPadding(padH, padV, padH, padV);
        }
        ViewGroup.LayoutParams lp = target.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            int targetLeft = -padH;
            int targetRight = -padH;
            int targetTop = origTopPx - padV;
            int targetBottom = -padV;
            if (mlp.leftMargin != targetLeft || mlp.rightMargin != targetRight
                    || mlp.topMargin != targetTop || mlp.bottomMargin != targetBottom) {
                mlp.leftMargin = targetLeft;
                mlp.rightMargin = targetRight;
                mlp.topMargin = targetTop;
                mlp.bottomMargin = targetBottom;
                target.setLayoutParams(mlp);
            }
        }

        if (!interactive) {
            target.setBackground(null);
            target.setOnTouchListener(null);
            target.setOnClickListener(null);
            target.setOnLongClickListener(null);
            target.setClickable(false);
            target.setLongClickable(false);
            target.setFocusable(false);
            return;
        }

        int rippleColor = ColorUtils.setAlphaComponent(palette.accent, palette.isDark ? 0x30 : 0x24);
        target.setBackground(createRoundedRipple(Color.TRANSPARENT, rippleColor, 4.0f * density));

        if (!hasLongPress) {
            target.setOnTouchListener(null);
            target.setOnLongClickListener(null);
            target.setLongClickable(false);
            if (hasClick) {
                target.setOnClickListener(v -> executePartAction(clickAction, work, null, holder, palette, density, config));
                target.setClickable(true);
            } else {
                target.setOnClickListener(null);
                target.setClickable(false);
            }
        } else {
            target.setOnClickListener(null);
            target.setOnLongClickListener(null);
            target.setClickable(true);
            target.setLongClickable(false);
            final int touchSlop = ViewConfiguration.get(target.getContext()).getScaledTouchSlop();
            target.setOnTouchListener(new View.OnTouchListener() {
                private float downX;
                private float downY;
                private boolean longPressed;
                private final Runnable longPressRunnable = () -> {
                    longPressed = true;
                    target.setPressed(false);
                    target.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    executePartAction(longPressAction, work, null, holder, palette, density, config);
                };

                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = event.getX();
                            downY = event.getY();
                            longPressed = false;
                            v.removeCallbacks(longPressRunnable);
                            v.drawableHotspotChanged(downX, downY);
                            v.setPressed(true);
                            v.postDelayed(longPressRunnable, getCardLongPressTimeoutMs());
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            v.drawableHotspotChanged(event.getX(), event.getY());
                            if (!longPressed && Math.hypot(event.getX() - downX, event.getY() - downY) > touchSlop) {
                                v.removeCallbacks(longPressRunnable);
                                v.setPressed(false);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                            v.removeCallbacks(longPressRunnable);
                            boolean validUp = !longPressed && v.isPressed();
                            v.setPressed(false);
                            if (validUp && hasClick) {
                                v.playSoundEffect(SoundEffectConstants.CLICK);
                                executePartAction(clickAction, work, null, holder, palette, density, config);
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            v.removeCallbacks(longPressRunnable);
                            v.setPressed(false);
                            return true;
                        default:
                            return false;
                    }
                }
            });
        }
        target.setFocusable(true);
    }

    public static long getCardLongPressTimeoutMs() {
        return ViewConfiguration.getLongPressTimeout() + 200L;
    }

    public static String formatAo3Date(String rawDate, String formatOption) {
        if (rawDate == null || rawDate.trim().isEmpty()) return "";
        if (formatOption == null || "DEFAULT".equalsIgnoreCase(formatOption)) {
            return rawDate;
        }
        try {
            java.text.SimpleDateFormat inFormat = new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH);
            java.util.Date date = inFormat.parse(rawDate.trim());
            if (date != null) {
                if ("DOT".equalsIgnoreCase(formatOption)) {
                    return new java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.getDefault()).format(date);
                } else if ("SPACE".equalsIgnoreCase(formatOption)) {
                    return new java.text.SimpleDateFormat("yyyy MM dd", java.util.Locale.getDefault()).format(date);
                }
            }
        } catch (Exception e) {
            try {
                java.text.SimpleDateFormat inFormat2 = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault());
                java.util.Date date = inFormat2.parse(rawDate.trim());
                if (date != null) {
                    if ("DOT".equalsIgnoreCase(formatOption)) {
                        return new java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.getDefault()).format(date);
                    } else if ("SPACE".equalsIgnoreCase(formatOption)) {
                        return new java.text.SimpleDateFormat("yyyy MM dd", java.util.Locale.getDefault()).format(date);
                    }
                }
            } catch (Exception ignored) {}
        }
        return rawDate;
    }

    private void bindTitle(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette,
                           Ao3CardRenderConfig config) {
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
        applyCardTextStyle(holder.tvTitle, config.titleSize, Typeface.BOLD, config, resolvedFont, 0.0f);

        final String originalTitle = (work.getTitle() != null) ? work.getTitle() : "";
        String presentation = config.titlePresentation;
        boolean canToggleOriginal = false;

        if (!translationEnabled || "ORIGINAL".equalsIgnoreCase(presentation)) {
            holder.tvTitle.setText(originalTitle);
        } else {
            TranslationRepository repo = AppServices.getTranslationRepository();
            String targetLang = config.targetLang;
            String transTitle = (work.getTranslationData() != null) ? work.getTranslationData().getTitle() : null;
            if (transTitle == null && repo != null) {
                io.github.lecret4.zreader.translation.glossary.GlossaryManager gm =
                        io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance();
                List<io.github.lecret4.zreader.translation.glossary.GlossaryManager.ApplicableTerm> applicable =
                        (gm != null) ? gm.resolveApplicableTerms(SettingContext.workInfo()) : java.util.Collections.emptyList();
                String prompt = config.resolveWorkInfoCachePrompt(applicable, originalTitle);
                transTitle = repo.getTranslation(originalTitle, work.getId(), targetLang, prompt);
            }

            boolean hasTrans = Ao3WorkItem.Data.hasValidTranslation(transTitle);
            if (!hasTrans) {
                holder.tvTitle.setText(originalTitle);
            } else {
                canToggleOriginal = true;
                if (work.isShowingOriginalTitle()) {
                    holder.tvTitle.setText(originalTitle);
                } else if ("BILINGUAL".equalsIgnoreCase(presentation)) {
                    holder.tvTitle.setText(originalTitle + "\n" + transTitle);
                } else { // "TRANSLATION"
                    holder.tvTitle.setText(transTitle);
                }
            }
        }
        holder.tvTitle.setTextColor(palette.primaryText);
        float density = context.getResources().getDisplayMetrics().density;
        String effectiveClick = resolveTitleEffectiveAction(config.titleClickAction, canToggleOriginal, work.isSeriesCard());
        String effectiveLongPress = resolveTitleEffectiveAction(config.titleLongPressAction, canToggleOriginal, work.isSeriesCard());
        configureInteractiveView(
                holder.tvTitle,
                effectiveClick,
                effectiveLongPress,
                work,
                holder,
                config,
                palette,
                density,
                0
        );
    }

    @NonNull
    private static String resolveTitleEffectiveAction(@NonNull String action,
                                                      boolean canToggleOriginal,
                                                      boolean isSeriesCard) {
        String effective = resolveEffectiveAction(action, canToggleOriginal);
        if (!isSeriesCard) {
            return effective;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_READ_NOW.equalsIgnoreCase(effective)
                || SettingDefinitions.AO3_CARD_ACTION_READ_AND_ADD_SHELF.equalsIgnoreCase(effective)) {
            return SettingDefinitions.AO3_CARD_ACTION_VIEW_SERIES;
        }
        if (SettingDefinitions.AO3_CARD_ACTION_ADD_TO_SHELF.equalsIgnoreCase(effective)) {
            return SettingDefinitions.AO3_CARD_ACTION_NONE;
        }
        return effective;
    }

    private void bindAuthor(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density,
                            Ao3CardRenderConfig config) {
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
        DottedUnderlineSpan authorSpan = bindAuthorText(
                holder.tvAuthor, work.getAuthor(), work.isRestricted(), palette, density, config, resolvedFont);
        boolean hasClick = Ao3CardRenderConfig.isActionActive(config.authorClickAction);
        boolean hasLongPress = Ao3CardRenderConfig.isActionActive(config.authorLongPressAction);
        boolean interactive = hasClick || hasLongPress;
        if (interactive) {
            InteractiveUnderlineSpan.OnSpanActionListener clickListener = hasClick
                    ? (widget, span) -> executePartAction(config.authorClickAction, work, span.getPayload(), holder, palette, density, config)
                    : null;
            InteractiveUnderlineSpan.OnSpanActionListener longClickListener = hasLongPress
                    ? (widget, span) -> executePartAction(config.authorLongPressAction, work, span.getPayload(), holder, palette, density, config)
                    : null;
            configureInteractiveSpan(
                    authorSpan,
                    config.authorClickAction,
                    config.authorLongPressAction,
                    work.getAuthor(),
                    clickListener,
                    longClickListener
            );
        }
        configureInteractiveTextView(holder.tvAuthor, interactive);
    }

    /**
     * 统一渲染作者名称、虚线底纹以及"仅登录用户可见"锁图标（供作品卡片与设置预览卡片共同复用）
     */
    @NonNull
    public static DottedUnderlineSpan bindAuthorText(@NonNull TextView tvAuthor,
                                                     @Nullable String rawAuthor,
                                                     boolean isRestricted,
                                                     @NonNull ThemePalette palette,
                                                     float density,
                                                     @NonNull Ao3CardRenderConfig config,
                                                     @NonNull CustomFontManager.ResolvedFont resolvedFont) {
        applyCardTextStyle(tvAuthor, config.authorSize, Typeface.NORMAL, config, resolvedFont, 0.0f);

        String author = (rawAuthor == null || rawAuthor.trim().isEmpty()) ? "Anonymous" : rawAuthor.trim();
        SpannableStringBuilder authorSb = new SpannableStringBuilder();
        if (!config.authorHideBy) {
            authorSb.append("by ");
        }
        int aStart = authorSb.length();
        authorSb.append(author);
        int aEnd = authorSb.length();

        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        DottedUnderlineSpan authorSpan = new DottedUnderlineSpan(
                tvAuthor, palette.accent, strokeWidthPx, dotSpacingPx, underlineOffsetPx);
        authorSb.setSpan(authorSpan, aStart, aEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        if (config.authorShowRestricted && isRestricted) {
            Drawable lockDrawable = ContextCompat.getDrawable(tvAuthor.getContext(), R.drawable.ic_lock);
            if (lockDrawable != null) {
                Drawable tinted = DrawableCompat.wrap(lockDrawable.mutate());
                DrawableCompat.setTint(tinted, palette.accent);
                int iconSizePx = Math.max(1, Math.round(tvAuthor.getTextSize() * 0.96f));
                tinted.setBounds(0, 0, iconSizePx, iconSizePx);

                authorSb.append("\u00A0\uFFFC");
                int iconStart = authorSb.length() - 1;
                authorSb.setSpan(new BaselineAlignedIconSpan(tinted), iconStart, authorSb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        tvAuthor.setText(authorSb);
        tvAuthor.setTextColor(palette.textSecondary);
        return authorSpan;
    }

    private static final class BaselineAlignedIconSpan extends ReplacementSpan {
        private final Drawable drawable;

        BaselineAlignedIconSpan(@NonNull Drawable drawable) {
            this.drawable = drawable;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end,
                           @Nullable Paint.FontMetricsInt fm) {
            if (fm != null) {
                paint.getFontMetricsInt(fm);
                int neededAscent = -Math.round(drawable.getBounds().height() * 22.0f / 24.0f);
                if (fm.ascent > neededAscent) {
                    fm.ascent = neededAscent;
                }
                if (fm.top > fm.ascent) {
                    fm.top = fm.ascent;
                }
            }
            return drawable.getBounds().width();
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            canvas.save();
            int transY = y - Math.round(drawable.getBounds().height() * 22.0f / 24.0f);
            canvas.translate(x, transY);
            drawable.draw(canvas);
            canvas.restore();
        }
    }

    private void bindQuadrantBox(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density,
                                 io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config) {
        if (holder.quadrantBox == null) return;
        boolean hideQuadrant = config.hideQuadrant;
        if (hideQuadrant) {
            holder.quadrantBox.setVisibility(View.INVISIBLE);
        } else {
            holder.quadrantBox.setVisibility(View.VISIBLE);
        }

        boolean centerQuadrant = config.centerQuadrant;
        if (holder.layoutWorkTopRow instanceof LinearLayout) {
            ((LinearLayout) holder.layoutWorkTopRow).setGravity(centerQuadrant ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        }
        ViewGroup.LayoutParams qlp = holder.quadrantBox.getLayoutParams();
        if (qlp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) qlp;
            mlp.topMargin = centerQuadrant ? 0 : Math.round(2.5f * density);
            holder.quadrantBox.setLayoutParams(mlp);
        }

        if (hideQuadrant) {
            return;
        }

        Ao3QuadrantHelper.bind(
                holder.tvRating,
                holder.tvCategory,
                holder.tvWarning,
                holder.tvComplete,
                work.getRating(),
                work.getCategory(),
                work.getWarning(),
                work.isCompleted(),
                palette.cardBg,
                density
        );
    }

    private void bindFandoms(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density,
                             Ao3CardRenderConfig config) {
        List<String> fandoms = work.getFandoms();
        if (fandoms == null || fandoms.isEmpty()) {
            configureInteractiveTextView(holder.tvFandoms, false);
            holder.tvFandoms.setVisibility(View.GONE);
            return;
        }
        holder.tvFandoms.setVisibility(View.VISIBLE);

        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
        applyCardTextStyle(holder.tvFandoms, config.fandomSize, Typeface.NORMAL, config, resolvedFont, 0.0f);

        String presentation = config.fandomPresentation;
        boolean isOnlyOriginal = !translationEnabled || "ORIGINAL".equalsIgnoreCase(presentation);
        boolean isBilingual = translationEnabled && "BILINGUAL".equalsIgnoreCase(presentation);

        InteractiveUnderlineSpan.OnSpanActionListener clickListener = Ao3CardRenderConfig.isActionActive(config.fandomClickAction)
                ? (widget, span) -> executePartAction(config.fandomClickAction, work, span.getPayload(), holder, palette, density, config)
                : null;
        InteractiveUnderlineSpan.OnSpanActionListener longClickListener = Ao3CardRenderConfig.isActionActive(config.fandomLongPressAction)
                ? (widget, span) -> executePartAction(config.fandomLongPressAction, work, span.getPayload(), holder, palette, density, config)
                : null;

        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int validCount = 0;
        boolean anyInteractive = false;

        for (int i = 0; i < fandoms.size(); i++) {
            String fandom = fandoms.get(i);
            if (fandom == null || fandom.trim().isEmpty()) continue;

            if (validCount > 0) {
                ssb.append(", ");
            }

            String transFandom = null;
            if (translationEnabled && !isOnlyOriginal) {
                if (work.getTranslationData() != null && i < work.getTranslationData().getFandoms().size()) {
                    transFandom = work.getTranslationData().getFandoms().get(i);
                }
            }

            boolean hasTrans = Ao3WorkItem.Data.hasValidTranslation(transFandom);
            boolean canToggleOriginal = !isOnlyOriginal && hasTrans;
            boolean showOriginal = canToggleOriginal && work.isShowingOriginalFandom(i);

            String displayText;
            if (!canToggleOriginal || showOriginal) {
                displayText = fandom;
            } else if (isBilingual) {
                displayText = fandom + " " + transFandom;
            } else {
                displayText = transFandom;
            }

            int start = ssb.length();
            ssb.append(displayText);
            int end = ssb.length();
            DottedUnderlineSpan span = new DottedUnderlineSpan(
                    holder.tvFandoms, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx);
            String effClick = resolveEffectiveAction(config.fandomClickAction, canToggleOriginal);
            String effLongPress = resolveEffectiveAction(config.fandomLongPressAction, canToggleOriginal);
            if (Ao3CardRenderConfig.isActionActive(effClick) || Ao3CardRenderConfig.isActionActive(effLongPress)) {
                configureInteractiveSpan(
                        span,
                        effClick,
                        effLongPress,
                        new FandomSpanPayload(i, fandom),
                        clickListener,
                        longClickListener
                );
                anyInteractive = true;
            }
            ssb.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            validCount++;
        }

        holder.tvFandoms.setText(ssb);
        holder.tvFandoms.setTextColor(palette.textSecondary);
        configureInteractiveTextView(holder.tvFandoms, validCount > 0 && anyInteractive);
    }

    private void bindTags(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density,
                          Ao3CardRenderConfig config) {
        List<Ao3Tag> tags = work.getTags();
        if (tags == null || tags.isEmpty()) {
            configureInteractiveTextView(holder.tvTags, false);
            holder.tvTags.setVisibility(View.GONE);
            return;
        }

        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
        applyCardTextStyle(holder.tvTags, config.tagsSize, Typeface.NORMAL, config, resolvedFont, 0.0f);

        boolean warningHide = config.warningHide;
        boolean warningBold = config.warningBold;
        String warningPres = config.warningPresentation;
        String relPres = config.relationshipPresentation;
        String charPres = config.characterPresentation;
        String freePres = config.freeformPresentation;

        InteractiveUnderlineSpan.OnSpanActionListener clickListener = Ao3CardRenderConfig.isActionActive(config.tagsClickAction)
                ? (widget, span) -> executePartAction(config.tagsClickAction, work, span.getPayload(), holder, palette, density, config)
                : null;
        InteractiveUnderlineSpan.OnSpanActionListener longClickListener = Ao3CardRenderConfig.isActionActive(config.tagsLongPressAction)
                ? (widget, span) -> executePartAction(config.tagsLongPressAction, work, span.getPayload(), holder, palette, density, config)
                : null;

        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int validCount = 0;
        boolean anyInteractive = false;

        for (int i = 0; i < tags.size(); i++) {
            Ao3Tag tag = tags.get(i);
            if (tag == null || tag.getName() == null || tag.getName().trim().isEmpty()) continue;

            if (tag.getType() == Ao3Tag.Type.WARNING && warningHide) {
                continue;
            }

            if (validCount > 0) {
                ssb.append(", ");
            }

            String pres;
            if (tag.getType() == Ao3Tag.Type.WARNING) {
                pres = warningPres;
            } else if (tag.getType() == Ao3Tag.Type.RELATIONSHIP) {
                pres = relPres;
            } else if (tag.getType() == Ao3Tag.Type.CHARACTER) {
                pres = charPres;
            } else {
                pres = freePres;
            }

            boolean isOnlyOriginal = !translationEnabled || "ORIGINAL".equalsIgnoreCase(pres);
            boolean isBilingual = translationEnabled && "BILINGUAL".equalsIgnoreCase(pres);

            String transTag = null;
            if (translationEnabled && !isOnlyOriginal) {
                if (work.getTranslationData() != null && i < work.getTranslationData().getTags().size()) {
                    Ao3Tag tr = work.getTranslationData().getTags().get(i);
                    if (tr != null) transTag = tr.getName();
                }
                if (transTag == null && tag.getType() == Ao3Tag.Type.WARNING) {
                    transTag = StaticDictionary.translateWarning(tag.getName(), config.targetLang, holder.itemView.getContext());
                }
            }

            boolean hasTrans = Ao3WorkItem.Data.hasValidTranslation(transTag);
            boolean canToggleOriginal = !isOnlyOriginal && hasTrans;
            boolean showOriginal = canToggleOriginal && work.isShowingOriginalTag(i);

            String displayText;
            if (!canToggleOriginal || showOriginal) {
                displayText = tag.getName();
            } else if (isBilingual) {
                displayText = tag.getName() + " " + transTag;
            } else {
                displayText = transTag;
            }

            int start = ssb.length();
            ssb.append(displayText);
            int end = ssb.length();

            if (tag.getType() == Ao3Tag.Type.WARNING && warningBold) {
                ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            DottedUnderlineSpan span = new DottedUnderlineSpan(
                    holder.tvTags, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx);
            String effClick = resolveEffectiveAction(config.tagsClickAction, canToggleOriginal);
            String effLongPress = resolveEffectiveAction(config.tagsLongPressAction, canToggleOriginal);
            if (Ao3CardRenderConfig.isActionActive(effClick) || Ao3CardRenderConfig.isActionActive(effLongPress)) {
                configureInteractiveSpan(
                        span,
                        effClick,
                        effLongPress,
                        new TagSpanPayload(i, tag),
                        clickListener,
                        longClickListener
                );
                anyInteractive = true;
            }
            ssb.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            validCount++;
        }

        if (validCount == 0) {
            configureInteractiveTextView(holder.tvTags, false);
            holder.tvTags.setVisibility(View.GONE);
            return;
        }
        holder.tvTags.setVisibility(View.VISIBLE);
        holder.tvTags.setText(ssb);
        holder.tvTags.setTextColor(palette.textSecondary);
        configureInteractiveTextView(holder.tvTags, anyInteractive);
    }

    private void bindSummary(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette,
                             Ao3CardRenderConfig config) {
        SimpleStyleCodec.SegmentedLines origSummarySeg = work.getOriginalData().getSummarySegments();
        if (origSummarySeg.isEmpty()) {
            holder.tvSummary.setOnTouchListener(null);
            holder.layoutSummaryContainer.setVisibility(View.GONE);
            return;
        }
        holder.layoutSummaryContainer.setVisibility(View.VISIBLE);

        float lineSpacingDp = config.summaryLineSpacingDp;
        float paraSpacingDp = config.summaryParaSpacingDp;
        float origTransSpacingDp = config.summaryOrigTransSpacingDp;
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);

        float density = context.getResources().getDisplayMetrics().density;
        holder.tvSummary.setIncludeFontPadding(false);
        holder.tvSummary.setLineSpacing(lineSpacingDp * density, 1.0f);
        applyCardTextStyle(holder.tvSummary, config.summarySize, Typeface.NORMAL, config, resolvedFont, config.summaryLetterSpacing);

        String presentation = config.summaryPresentation;
        List<String> transSummaryLines = (work.getTranslationData() != null) ? work.getTranslationData().getSummaryLines() : null;
        boolean hasTrans = translationEnabled && Ao3WorkItem.Data.hasValidTranslations(transSummaryLines);
        String effectivePresentation = (!hasTrans || !translationEnabled) ? "ORIGINAL" : presentation;
        boolean canToggleOriginal = !"ORIGINAL".equalsIgnoreCase(effectivePresentation);

        String effClick = resolveEffectiveAction(config.summaryClickAction, canToggleOriginal);
        String effLongPress = resolveEffectiveAction(config.summaryLongPressAction, canToggleOriginal);
        boolean hasClick = Ao3CardRenderConfig.isActionActive(effClick);
        boolean hasLongPress = Ao3CardRenderConfig.isActionActive(effLongPress);
        boolean attachParaSpans = SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_PARA.equalsIgnoreCase(effClick)
                || SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_PARA.equalsIgnoreCase(effLongPress);

        int summaryRetainedMask = config.summaryRetainedMask;
        CharSequence summarySpannable = TranslationUtils.buildSummarySpannable(
                origSummarySeg,
                transSummaryLines,
                effectivePresentation,
                canToggleOriginal ? work.getShowingOriginalSummaryParas() : null,
                attachParaSpans,
                paraSpacingDp,
                origTransSpacingDp,
                density,
                summaryRetainedMask
        );
        holder.tvSummary.setText(summarySpannable);
        holder.tvSummary.setVisibility(View.VISIBLE);
        holder.tvSummary.setTextColor(palette.primaryText);
        if (holder.tvSummaryTrans != null) holder.tvSummaryTrans.setVisibility(View.GONE);

        // 去掉 PART_SUMMARY 的触摸视觉效果：外层容器始终保持无背景与不可点击状态
        holder.layoutSummaryContainer.setBackground(null);
        holder.layoutSummaryContainer.setClickable(false);
        holder.layoutSummaryContainer.setLongClickable(false);
        holder.layoutSummaryContainer.setFocusable(false);
        holder.layoutSummaryContainer.setOnClickListener(null);
        holder.layoutSummaryContainer.setOnLongClickListener(null);

        if (hasClick || hasLongPress) {
            final int totalParas = origSummarySeg.lines.size();
            holder.tvSummary.setOnTouchListener(new SummaryTouchListener(hasClick, hasLongPress, (isLongPress, paraIndex) -> {
                String action = isLongPress ? effLongPress : effClick;
                if (SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_ALL.equalsIgnoreCase(action)) {
                    work.toggleAllSummaryOriginal(totalParas, transSummaryLines);
                    bindSummary(holder, work, palette, config);
                } else if (SettingDefinitions.AO3_CARD_ACTION_VIEW_ORIGINAL_PARA.equalsIgnoreCase(action)) {
                    if (paraIndex >= 0 && paraIndex < totalParas) {
                        work.toggleShowingOriginalSummaryPara(paraIndex);
                        bindSummary(holder, work, palette, config);
                    }
                }
            }));
        } else {
            holder.tvSummary.setOnTouchListener(null);
        }
        holder.tvSummary.setClickable(false);
        holder.tvSummary.setLongClickable(false);
        holder.tvSummary.setFocusable(false);
    }

    private void bindSeries(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density,
                            Ao3CardRenderConfig config) {
        if (holder.layoutSeriesContainer == null || holder.tvSeries == null) return;
        if (!work.hasSeries()) {
            configureInteractiveTextView(holder.tvSeries, false);
            holder.layoutSeriesContainer.setVisibility(View.GONE);
            return;
        }

        if (config.hideSeries) {
            configureInteractiveTextView(holder.tvSeries, false);
            holder.layoutSeriesContainer.setVisibility(View.GONE);
            return;
        }

        holder.layoutSeriesContainer.setVisibility(View.VISIBLE);
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(context, config.cardFontId, config.cardFontWeight);
        applyCardTextStyle(holder.tvSeries, config.seriesSize, Typeface.NORMAL, config, resolvedFont, 0.0f);

        String presentation = config.seriesPresentation;
        InteractiveUnderlineSpan.OnSpanActionListener clickListener = Ao3CardRenderConfig.isActionActive(config.seriesClickAction)
                ? (widget, span) -> executePartAction(config.seriesClickAction, work, span.getPayload(), holder, palette, density, config)
                : null;
        InteractiveUnderlineSpan.OnSpanActionListener longClickListener = Ao3CardRenderConfig.isActionActive(config.seriesLongPressAction)
                ? (widget, span) -> executePartAction(config.seriesLongPressAction, work, span.getPayload(), holder, palette, density, config)
                : null;

        List<Ao3SeriesInfo> seriesList = work.getSeriesList();
        SpannableStringBuilder ssb = new SpannableStringBuilder();

        TranslationRepository repo = AppServices.getTranslationRepository();
        String targetLang = config.targetLang;
        List<io.github.lecret4.zreader.translation.glossary.GlossaryManager.ApplicableTerm> applicableTerms = null;

        float strokeWidthPx = 1.0f * density;
        float underlineOffsetPx = 1.0f * density;
        boolean anyInteractive = false;

        for (int i = 0; i < seriesList.size(); i++) {
            if (i > 0) ssb.append("\n");
            Ao3SeriesInfo s = seriesList.get(i);
            final SeriesSpanPayload spanPayload = new SeriesSpanPayload(i, s);
            String origTitle = s.getSeriesTitle();
            int part = s.getPart();
            String origPrefix = "Part " + part + " of ";
            String transPrefix = StaticDictionary.translateSeriesPartPrefix(part, targetLang, holder.itemView.getContext());

            String transTitle = null;
            if (work.getTranslationData() != null && i < work.getTranslationData().getSeriesList().size()) {
                Ao3SeriesInfo ts = work.getTranslationData().getSeriesList().get(i);
                if (ts != null && Ao3WorkItem.Data.hasValidTranslation(ts.getSeriesTitle())) {
                    transTitle = ts.getSeriesTitle();
                }
            }
            if (transTitle == null && repo != null) {
                if (applicableTerms == null) {
                    io.github.lecret4.zreader.translation.glossary.GlossaryManager gm =
                            io.github.lecret4.zreader.translation.glossary.GlossaryManager.getInstance();
                    applicableTerms = (gm != null)
                            ? gm.resolveApplicableTerms(SettingContext.workInfo())
                            : java.util.Collections.emptyList();
                }
                String prompt = config.resolveWorkInfoCachePrompt(applicableTerms, origTitle);
                transTitle = repo.getTranslation(origTitle, work.getId(), targetLang, prompt);
            }

            boolean hasTrans = translationEnabled && Ao3WorkItem.Data.hasValidTranslation(transTitle);
            boolean canToggleOriginal = translationEnabled && !"ORIGINAL".equalsIgnoreCase(presentation)
                    && ("TITLE_TRANSLATION".equalsIgnoreCase(presentation)
                    ? !origPrefix.equals(transPrefix)
                    : (hasTrans || !origPrefix.equals(transPrefix)));
            boolean showOriginal = canToggleOriginal && work.isShowingOriginalSeries(i);

            String effClick = resolveEffectiveAction(config.seriesClickAction, canToggleOriginal);
            String effLongPress = resolveEffectiveAction(config.seriesLongPressAction, canToggleOriginal);
            boolean itemInteractive = Ao3CardRenderConfig.isActionActive(effClick)
                    || Ao3CardRenderConfig.isActionActive(effLongPress);
            if (itemInteractive) {
                anyInteractive = true;
            }

            if (showOriginal || "ORIGINAL".equalsIgnoreCase(presentation) || !translationEnabled) {
                int pStart = ssb.length();
                ssb.append(origPrefix);
                int pEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart = ssb.length();
                ssb.append(origTitle);
                int tEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                configureInteractiveSpan(span, effClick, effLongPress, spanPayload, clickListener, longClickListener);
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if ("TITLE_TRANSLATION".equalsIgnoreCase(presentation)) {
                int pStart = ssb.length();
                ssb.append(transPrefix);
                int pEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart = ssb.length();
                ssb.append(origTitle);
                int tEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                configureInteractiveSpan(span, effClick, effLongPress, spanPayload, clickListener, longClickListener);
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if ("BILINGUAL".equalsIgnoreCase(presentation)) {
                int pStart1 = ssb.length();
                ssb.append(origPrefix);
                int pEnd1 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart1, pEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart1 = ssb.length();
                ssb.append(origTitle);
                int tEnd1 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart1, tEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span1 = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                configureInteractiveSpan(span1, effClick, effLongPress, spanPayload, clickListener, longClickListener);
                ssb.setSpan(span1, tStart1, tEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                ssb.append("\n");
                int pStart2 = ssb.length();
                ssb.append(transPrefix);
                int pEnd2 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart2, pEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart2 = ssb.length();
                String displayTitle = (hasTrans && transTitle != null) ? transTitle : origTitle;
                ssb.append(displayTitle);
                int tEnd2 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart2, tEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span2 = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                configureInteractiveSpan(span2, effClick, effLongPress, spanPayload, clickListener, longClickListener);
                ssb.setSpan(span2, tStart2, tEnd2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                // 仅译文 (TRANSLATION)
                int pStart = ssb.length();
                ssb.append(transPrefix);
                int pEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart = ssb.length();
                String displayTitle = (hasTrans && transTitle != null) ? transTitle : origTitle;
                ssb.append(displayTitle);
                int tEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                configureInteractiveSpan(span, effClick, effLongPress, spanPayload, clickListener, longClickListener);
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        holder.tvSeries.setText(ssb);

        // 仅系列名称支持超链接触摸效果与点击/长按事件，容器不拦截且无水波纹
        holder.layoutSeriesContainer.setBackground(null);
        holder.layoutSeriesContainer.setClickable(false);
        holder.layoutSeriesContainer.setFocusable(false);
        holder.layoutSeriesContainer.setOnClickListener(null);

        configureInteractiveTextView(holder.tvSeries, anyInteractive);
    }

    /**
     * 高效无正则匹配查找子串的所有区间，支持大小写不敏感与特殊符号安全
     */
    @NonNull
    public static List<int[]> findMatchRanges(@NonNull String text, @Nullable String query) {
        if (query == null) {
            return java.util.Collections.emptyList();
        }
        String q = query.trim();
        if (q.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        int textLen = text.length();
        int qLen = q.length();
        if (qLen > textLen) {
            return java.util.Collections.emptyList();
        }

        List<int[]> ranges = new ArrayList<>();
        for (int i = 0; i <= textLen - qLen; ) {
            if (text.regionMatches(true, i, q, 0, qLen)) {
                ranges.add(new int[]{i, i + qLen});
                i += qLen;
            } else {
                i++;
            }
        }
        return ranges;
    }

    /**
     * 仅高亮标签中匹配的字符（使用高效的无正则字符串匹配，杜绝 Pattern 编译开销与正则注入崩溃）
     */
    public static CharSequence highlightTagMatch(@NonNull String text, @Nullable String query, int accentColor) {
        List<int[]> ranges = findMatchRanges(text, query);
        if (ranges.isEmpty()) {
            return text;
        }

        try {
            android.text.SpannableString spannable = new android.text.SpannableString(text);
            for (int[] r : ranges) {
                int start = r[0];
                int end = r[1];
                spannable.setSpan(new android.text.style.ForegroundColorSpan(accentColor), start, end, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new StyleSpan(Typeface.BOLD), start, end, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new android.text.style.UnderlineSpan(), start, end, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return spannable;
        } catch (Throwable ignored) {
            return text;
        }
    }

    @Override
    public int getItemCount() {
        int count = works.size();
        if (headerView != null) count++;
        if (works.isEmpty()) {
            if (emptyView != null) count++;
        } else if (footerView != null) {
            count++;
        }
        return count;
    }

    @Override
    public int getItemViewType(int position) {
        if (headerView != null && position == 0) {
            return TYPE_HEADER;
        }
        if (works.isEmpty() && emptyView != null) {
            return TYPE_EMPTY;
        }
        if (footerView != null && !works.isEmpty() && position == getItemCount() - 1) {
            return TYPE_FOOTER;
        }
        return TYPE_WORK;
    }

    public static class HeaderViewHolder extends RecyclerView.ViewHolder {
        public HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class FooterViewHolder extends RecyclerView.ViewHolder {
        public FooterViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class EmptyViewHolder extends RecyclerView.ViewHolder {
        public EmptyViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class WorkViewHolder extends RecyclerView.ViewHolder {
        View cardRoot;
        View layoutCardInner;
        View layoutCardContent;
        View layoutWorkTopRow;
        View quadrantBox;
        TextView tvRating;
        TextView tvWarning;
        TextView tvCategory;
        TextView tvComplete;
        TextView tvDate;
        TextView tvTitle;
        TextView tvAuthor;
        TextView tvFandoms;
        TextView tvTags;
        FrameLayout layoutSummaryContainer;
        TextView tvSummary;
        TextView tvSummaryTrans;
        View layoutSeriesContainer;
        TextView tvSeries;
        Ao3WorkStatsView statsView;
        CardProgressVisualView progressVisualView;
        View layoutWorkActions;
        View viewActionsTopDivider;
        View viewActionsCenterDivider;
        View btnActionShelf;
        ImageView ivActionShelfIcon;
        TextView tvActionShelfText;
        View btnActionRead;
        ImageView ivActionReadIcon;
        TextView tvActionReadText;
        ThemePalette appliedPalette;
        int appliedCardBgOpacity = -1;
        boolean appliedHideBorder = false;
        int appliedBorderOpacity = -1;
        int appliedHorizontalMarginDp = -1;
        int appliedVerticalSpacingDp = -1;

        public WorkViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.card_ao3_work);
            layoutCardInner = itemView.findViewById(R.id.layout_card_inner);
            layoutCardContent = itemView.findViewById(R.id.layout_card_content);
            layoutWorkTopRow = itemView.findViewById(R.id.layout_work_top_row);
            quadrantBox = itemView.findViewById(R.id.ao3_status_quadrant_box);
            tvRating = itemView.findViewById(R.id.tv_quadrant_rating);
            tvWarning = itemView.findViewById(R.id.tv_quadrant_warning);
            tvCategory = itemView.findViewById(R.id.tv_quadrant_category);
            tvComplete = itemView.findViewById(R.id.tv_quadrant_complete);
            tvDate = itemView.findViewById(R.id.tv_work_date);
            tvTitle = itemView.findViewById(R.id.tv_work_title);
            tvAuthor = itemView.findViewById(R.id.tv_work_author);
            tvFandoms = itemView.findViewById(R.id.tv_work_fandoms);
            tvTags = itemView.findViewById(R.id.tv_work_tags);
            layoutSummaryContainer = itemView.findViewById(R.id.layout_work_summary_container);
            tvSummary = itemView.findViewById(R.id.tv_work_summary);
            tvSummaryTrans = itemView.findViewById(R.id.tv_work_summary_trans);
            layoutSeriesContainer = itemView.findViewById(R.id.layout_work_series_container);
            tvSeries = itemView.findViewById(R.id.tv_work_series);
            statsView = itemView.findViewById(R.id.layout_work_stats);
            progressVisualView = itemView.findViewById(R.id.view_work_trans_progress);
            layoutWorkActions = itemView.findViewById(R.id.layout_work_actions);
            viewActionsTopDivider = itemView.findViewById(R.id.view_actions_top_divider);
            viewActionsCenterDivider = itemView.findViewById(R.id.view_actions_center_divider);
            btnActionShelf = itemView.findViewById(R.id.btn_action_shelf);
            ivActionShelfIcon = itemView.findViewById(R.id.iv_action_shelf_icon);
            tvActionShelfText = itemView.findViewById(R.id.tv_action_shelf_text);
            btnActionRead = itemView.findViewById(R.id.btn_action_read);
            ivActionReadIcon = itemView.findViewById(R.id.iv_action_read_icon);
            tvActionReadText = itemView.findViewById(R.id.tv_action_read_text);
        }
    }
}
