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
import android.view.LayoutInflater;
import android.view.View;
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
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesInfo;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.ui.Ao3CardShadowDrawable;
import io.github.lecret4.zreader.ao3.ui.Ao3QuadrantHelper;
import io.github.lecret4.zreader.ao3.ui.Ao3WorkStatsView;
import io.github.lecret4.zreader.ao3.ui.DottedUnderlineSpan;
import io.github.lecret4.zreader.ao3.ui.LinkTouchListener;
import io.github.lecret4.zreader.ao3.ui.SolidUnderlineSpan;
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
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.settings.model.FontFamily;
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

/**
 * AO3 作品卡片适配器 (Ao3WorkAdapter)
 * 1:1 还原 AO3 官方作品卡片：直角卡片悬浮投影、2x2 状态徽章、标题/日期/作者/同人圈自然排版、按单词换行的无边框虚线标签流、简介及两行自适应元数据。
 * 卡片所有视图移除一切点击事件。
 */
public class Ao3WorkAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int TYPE_HEADER = 0;
    public static final int TYPE_WORK = 1;
    public static final int TYPE_FOOTER = 2;

    private View headerView;
    private View footerView;

    public interface OnWorkItemActionListener {
        void onAddShelfClick(Ao3WorkItem work, int position);
        void onReadNowClick(Ao3WorkItem work, int position);
        default void onSeriesClick(@NonNull Ao3SeriesInfo series) {}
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

    public View getHeaderView() {
        return headerView;
    }

    public View getFooterView() {
        return footerView;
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

        // 1. 卡片背景与投影 (直角、1.6dp 描边、与阅读器标签卡片 100% 像素级一致，仅当主题变更时更新)
        if (holder.appliedPalette != palette) {
            float strokeWidthPx = 1.6f * density;
            float shadowPadLeftPx = 3.0f * density;
            float shadowPadTopPx = 3.0f * density;
            float shadowPadRightPx = 8.0f * density;
            float shadowPadBottomPx = 8.0f * density;

            Ao3CardShadowDrawable cardShadowDrawable = new Ao3CardShadowDrawable(
                    palette.cardBg, palette.divider, palette.primaryBg, palette.isDark,
                    strokeWidthPx, shadowPadLeftPx, shadowPadTopPx, shadowPadRightPx, shadowPadBottomPx, density
            );
            holder.layoutCardInner.setBackground(cardShadowDrawable);

            // 内边距严格包含阴影偏移 + 1.6dp 描边宽度，确保所有子视图（包括底部操作底座）完全收纳于卡片边框内，绝不覆盖或溢出外框描边
            int cardPadLeft = (int) Math.ceil(shadowPadLeftPx + strokeWidthPx);
            int cardPadTop = (int) Math.ceil(shadowPadTopPx + strokeWidthPx);
            int cardPadRight = (int) Math.ceil(shadowPadRightPx + strokeWidthPx);
            int cardPadBottom = (int) Math.ceil(shadowPadBottomPx + strokeWidthPx);
            holder.layoutCardInner.setPadding(cardPadLeft, cardPadTop, cardPadRight, cardPadBottom);
            holder.appliedPalette = palette;
        }

        // 2. 4 象限微徽章 (固定缩略图)
        bindQuadrantBox(holder, work, palette, density);

        // 3. 右上角日期 (单章为发布日，多章更新后为最近更新日)
        SettingManager sm = AppServices.getSettingManager();
        boolean hideDate = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_DATE_HIDE, Boolean.class, false));
        if (hideDate) {
            holder.tvDate.setVisibility(View.GONE);
        } else {
            holder.tvDate.setVisibility(View.VISIBLE);
            String rawDate = work.getUpdatedDate();
            String dateFormat = (sm != null) ? sm.get(SettingKey.AO3_CARD_DATE_FORMAT, String.class, "DEFAULT") : "DEFAULT";
            holder.tvDate.setText(formatAo3Date(rawDate, dateFormat));
            holder.tvDate.setTextColor(palette.textSecondary);
        }

        // 4. 标题与作者
        bindTitle(holder, work, palette);
        bindAuthor(holder, work, palette, density);

        // 5. 同人原典 / 圈子 (单行/多行按单词换行，虚线底纹)
        bindFandoms(holder, work, palette, density);

        // 6. 标签流 (警告、配对、角色、自由标签；按单词换行，警告加粗，虚线底纹)
        bindTags(holder, work, palette, density);

        // 7. 作品简介 (纯净文本排版)
        bindSummary(holder, work, palette);

        // 7.5 系列信息
        bindSeries(holder, work, palette, density);

        // 8. 底部两行统计元信息 (字号动态同步统一缩放)
        boolean hideStats = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_STATS_HIDE, Boolean.class, false));
        if (hideStats) {
            holder.statsView.setVisibility(View.GONE);
        } else {
            holder.statsView.setVisibility(View.VISIBLE);
            holder.statsView.setStats(work, palette.primaryText);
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

        boolean hasContentUpdate = merged.isTitleUpdated()
                || merged.isSummaryUpdated()
                || !merged.getUpdatedTagNames().isEmpty();
        if (merged.isTitleUpdated()) {
            bindTitle(holder, work, palette);
        }
        if (merged.isSummaryUpdated()) {
            bindSummary(holder, work, palette);
        }
        if (!merged.getUpdatedTagNames().isEmpty()) {
            bindFandoms(holder, work, palette, density);
            bindTags(holder, work, palette, density);
        }
        if (hasContentUpdate || merged.isShelfStatusUpdated()) {
            bindActions(holder, work, palette, position);
        }
        if (hasContentUpdate) {
            bindTargetProgress(holder, work, palette);
            disableCardOuterClicks(holder);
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
        ColorDrawable content = new ColorDrawable(normalColor);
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

        // 1. 底座容器与分割线描边驱动：顶部及中间分割线增加描边粗度 (0.5dp 精细细线，与卡片外框同色)
        holder.layoutWorkActions.setBackgroundColor(palette.surfaceBg);
        int strokeColor = Ao3CardShadowDrawable.getCardStrokeColor(palette.primaryBg, palette.isDark);
        int strokePx = Math.max(1, (int) Math.round(0.5f * density));

        if (holder.viewActionsTopDivider != null) {
            holder.viewActionsTopDivider.setBackgroundColor(strokeColor);
            ViewGroup.LayoutParams lp = holder.viewActionsTopDivider.getLayoutParams();
            if (lp != null && lp.height != strokePx) {
                lp.height = strokePx;
                holder.viewActionsTopDivider.setLayoutParams(lp);
            }
        }
        if (holder.viewActionsCenterDivider != null) {
            holder.viewActionsCenterDivider.setBackgroundColor(strokeColor);
            ViewGroup.LayoutParams lp = holder.viewActionsCenterDivider.getLayoutParams();
            if (lp != null && lp.width != strokePx) {
                lp.width = strokePx;
                holder.viewActionsCenterDivider.setLayoutParams(lp);
            }
        }

        // 2. 右半区：立即阅读 (背景颜色与加入书架一致使用 surfaceBg，文字图标采用 accent，带水波纹触摸效果)
        if (holder.btnActionRead != null) {
            int readRippleColor = ColorUtils.setAlphaComponent(palette.accent, 0x36);
            holder.btnActionRead.setBackground(createActionRipple(palette.surfaceBg, readRippleColor));
            if (holder.tvActionReadText != null) {
                holder.tvActionReadText.setTextColor(palette.accent);
            }
            if (holder.ivActionReadIcon != null) {
                holder.ivActionReadIcon.setImageResource(R.drawable.ic_menu_book);
                holder.ivActionReadIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
            }
            holder.btnActionRead.setOnClickListener(v -> {
                if (actionListener != null) {
                    actionListener.onReadNowClick(work, position);
                }
            });
        }

        // 3. 左半区：加入书架 (已彻底删除"加载中"状态，全流程由 CardProgressVisualView 展现)
        if (holder.btnActionShelf != null) {
            int shelfRippleColor = ColorUtils.setAlphaComponent(palette.isDark ? Color.WHITE : palette.primaryText, palette.isDark ? 0x28 : 0x1E);
            holder.btnActionShelf.setBackground(createActionRipple(palette.surfaceBg, shelfRippleColor));

            if (work.isInShelf()) {
                // 已在书架：【关键要求】√ 号与文字均使用中立低调的 textMuted，绝不使用突兀的绿色
                if (holder.tvActionShelfText != null) {
                    holder.tvActionShelfText.setText(R.string.ao3_action_in_shelf);
                    holder.tvActionShelfText.setTextColor(palette.textMuted);
                }
                if (holder.ivActionShelfIcon != null) {
                    holder.ivActionShelfIcon.setImageResource(R.drawable.ic_check);
                    holder.ivActionShelfIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
                }
                holder.btnActionShelf.setOnClickListener(v -> {
                    Toast.makeText(context, context.getString(R.string.book_already_in_shelf_toast, work.getTitle()), Toast.LENGTH_SHORT).show();
                });
            } else {
                // 未入架状态：次要文本色彩与书签图标
                if (holder.tvActionShelfText != null) {
                    holder.tvActionShelfText.setText(R.string.action_add_to_shelf);
                    holder.tvActionShelfText.setTextColor(palette.textSecondary);
                }
                if (holder.ivActionShelfIcon != null) {
                    holder.ivActionShelfIcon.setImageResource(R.drawable.ic_bookmark_add);
                    holder.ivActionShelfIcon.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
                }
                holder.btnActionShelf.setOnClickListener(v -> {
                    if (actionListener != null) {
                        actionListener.onAddShelfClick(work, position);
                    }
                });
            }
        }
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
        holder.tvDate.setFocusable(false);
        holder.tvDate.setOnClickListener(null);

        holder.tvAuthor.setClickable(false);
        holder.tvAuthor.setFocusable(false);
        holder.tvAuthor.setOnClickListener(null);

        holder.statsView.setClickable(false);
        holder.statsView.setFocusable(false);
        holder.statsView.setOnClickListener(null);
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

    private void bindTitle(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette) {
        SettingManager sm = AppServices.getSettingManager();
        float titleSize = (sm != null) ? sm.get(SettingKey.AO3_CARD_TITLE_SIZE, Float.class, 15.5f) : 15.5f;
        holder.tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSize);

        final String originalTitle = (work.getTitle() != null) ? work.getTitle() : "";

        String presentation = (sm != null) ? sm.get(SettingKey.AO3_CARD_TITLE_PRESENTATION, String.class, "BILINGUAL") : "BILINGUAL";
        boolean clickToOriginal = (sm != null) ? sm.get(SettingKey.AO3_CARD_TITLE_CLICK_TO_ORIGINAL, Boolean.class, true) : true;

        if (!translationEnabled || "ORIGINAL".equalsIgnoreCase(presentation)) {
            holder.tvTitle.setText(originalTitle);
            holder.tvTitle.setTextColor(palette.primaryText);
            holder.tvTitle.setClickable(false);
            holder.tvTitle.setFocusable(false);
            holder.tvTitle.setOnClickListener(null);
            return;
        }

        TranslationRepository repo = AppServices.getTranslationRepository();
        String targetLang = sm != null ? sm.get(SettingKey.TRANS_TARGET_LANG, String.class, SettingContext.workInfo(), "zh-CN") : "zh-CN";
        String transTitle = (work.getTranslationData() != null) ? work.getTranslationData().getTitle() : null;
        if (transTitle == null && repo != null) {
            String prompt = TranslationUtils.resolveEffectivePromptForCache(
                    sm, SettingContext.workInfo(), Language.from(targetLang), originalTitle);
            transTitle = repo.getTranslation(originalTitle, work.getId(), targetLang, prompt);
        }

        boolean hasTrans = Ao3WorkItem.Data.hasValidTranslation(transTitle);
        if (!hasTrans) {
            holder.tvTitle.setText(originalTitle);
            holder.tvTitle.setClickable(false);
            holder.tvTitle.setFocusable(false);
            holder.tvTitle.setOnClickListener(null);
        } else if ("BILINGUAL".equalsIgnoreCase(presentation)) {
            holder.tvTitle.setText(originalTitle + "\n" + transTitle);
            holder.tvTitle.setClickable(false);
            holder.tvTitle.setFocusable(false);
            holder.tvTitle.setOnClickListener(null);
        } else { // "TRANSLATION"
            if (clickToOriginal && work.isShowingOriginalPart("title")) {
                holder.tvTitle.setText(originalTitle);
            } else {
                holder.tvTitle.setText(transTitle);
            }
            if (clickToOriginal) {
                holder.tvTitle.setClickable(true);
                holder.tvTitle.setFocusable(true);
                holder.tvTitle.setOnClickListener(v -> {
                    work.toggleShowingOriginalPart("title");
                    bindTitle(holder, work, palette);
                });
            } else {
                holder.tvTitle.setClickable(false);
                holder.tvTitle.setFocusable(false);
                holder.tvTitle.setOnClickListener(null);
            }
        }
        holder.tvTitle.setTextColor(palette.primaryText);
    }

    private void bindAuthor(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density) {
        SettingManager sm = AppServices.getSettingManager();
        float authorSize = (sm != null) ? sm.get(SettingKey.AO3_CARD_AUTHOR_SIZE, Float.class, 12.5f) : 12.5f;
        boolean hideBy = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_AUTHOR_HIDE_BY, Boolean.class, false));
        boolean showRestricted = (sm == null) || !Boolean.FALSE.equals(sm.get(SettingKey.AO3_CARD_AUTHOR_SHOW_RESTRICTED, Boolean.class, true));
        bindAuthorText(holder.tvAuthor, work.getAuthor(), work.isRestricted(), palette, density, authorSize, hideBy, showRestricted);
    }

    /**
     * 统一渲染作者名称、虚线底纹以及"仅登录用户可见"锁图标（供作品卡片与设置预览卡片共同复用）
     */
    public static void bindAuthorText(@NonNull TextView tvAuthor,
                                      @Nullable String rawAuthor,
                                      boolean isRestricted,
                                      @NonNull ThemePalette palette,
                                      float density,
                                      float authorSizeSp,
                                      boolean hideBy,
                                      boolean showRestricted) {
        tvAuthor.setTextSize(TypedValue.COMPLEX_UNIT_SP, authorSizeSp);

        String author = (rawAuthor == null || rawAuthor.trim().isEmpty()) ? "Anonymous" : rawAuthor.trim();
        SpannableStringBuilder authorSb = new SpannableStringBuilder();
        if (!hideBy) {
            authorSb.append("by ");
        }
        int aStart = authorSb.length();
        authorSb.append(author);
        int aEnd = authorSb.length();

        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        authorSb.setSpan(new DottedUnderlineSpan(tvAuthor, palette.accent, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                aStart, aEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        if (showRestricted && isRestricted) {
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

    private void bindQuadrantBox(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density) {
        if (holder.quadrantBox == null) return;
        SettingManager sm = AppServices.getSettingManager();
        boolean hideQuadrant = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_QUADRANT_HIDE, Boolean.class, false));
        if (hideQuadrant) {
            holder.quadrantBox.setVisibility(View.INVISIBLE);
        } else {
            holder.quadrantBox.setVisibility(View.VISIBLE);
        }

        boolean centerQuadrant = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_QUADRANT_CENTER, Boolean.class, false));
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
                palette,
                density
        );
    }

    private void bindFandoms(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density) {
        List<String> fandoms = work.getFandoms();
        if (fandoms == null || fandoms.isEmpty()) {
            holder.tvFandoms.setVisibility(View.GONE);
            return;
        }
        holder.tvFandoms.setVisibility(View.VISIBLE);

        SettingManager sm = AppServices.getSettingManager();
        float fandomSize = (sm != null) ? sm.get(SettingKey.AO3_CARD_FANDOM_SIZE, Float.class, 12.5f) : 12.5f;
        holder.tvFandoms.setTextSize(TypedValue.COMPLEX_UNIT_SP, fandomSize);

        String presentation = (sm != null) ? sm.get(SettingKey.AO3_CARD_FANDOM_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        boolean clickToOriginal = (sm != null) ? sm.get(SettingKey.AO3_CARD_FANDOM_CLICK_TO_ORIGINAL, Boolean.class, true) : true;
        boolean isOnlyOriginal = !translationEnabled || "ORIGINAL".equalsIgnoreCase(presentation);
        boolean isBilingual = translationEnabled && "BILINGUAL".equalsIgnoreCase(presentation);

        TranslationRepository repo = AppServices.getTranslationRepository();
        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int validCount = 0;
        boolean hasAnyValidTrans = false;
        boolean showOriginal = work.isShowingOriginalPart("fandoms");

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
            if (hasTrans) {
                hasAnyValidTrans = true;
            }

            String displayText;
            if (isOnlyOriginal || !hasTrans) {
                displayText = fandom;
            } else if (isBilingual) {
                displayText = fandom + " " + transFandom;
            } else if (showOriginal) {
                displayText = fandom;
            } else {
                displayText = transFandom;
            }

            int start = ssb.length();
            ssb.append(displayText);
            int end = ssb.length();
            ssb.setSpan(new DottedUnderlineSpan(holder.tvFandoms, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            validCount++;
        }

        holder.tvFandoms.setText(ssb);
        holder.tvFandoms.setTextColor(palette.textSecondary);

        if (!isOnlyOriginal && !isBilingual && clickToOriginal && hasAnyValidTrans) {
            holder.tvFandoms.setClickable(true);
            holder.tvFandoms.setFocusable(true);
            holder.tvFandoms.setOnClickListener(v -> {
                work.toggleShowingOriginalPart("fandoms");
                bindFandoms(holder, work, palette, density);
            });
        } else {
            holder.tvFandoms.setClickable(false);
            holder.tvFandoms.setFocusable(false);
            holder.tvFandoms.setOnClickListener(null);
        }
    }

    private void bindTags(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density) {
        List<Ao3Tag> tags = work.getTags();
        if (tags == null || tags.isEmpty()) {
            holder.tvTags.setVisibility(View.GONE);
            return;
        }

        SettingManager sm = AppServices.getSettingManager();
        float tagsSize = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_SIZE, Float.class, 12.5f) : 12.5f;
        holder.tvTags.setTextSize(TypedValue.COMPLEX_UNIT_SP, tagsSize);

        boolean clickToOriginal = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_CLICK_TO_ORIGINAL, Boolean.class, true) : true;

        boolean warningHide = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_TAGS_WARNING_HIDE, Boolean.class, false));
        boolean warningBold = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_WARNING_BOLD, Boolean.class, true) : true;
        String warningPres = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_WARNING_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        String relPres = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_RELATIONSHIP_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        String charPres = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_CHARACTER_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        String freePres = (sm != null) ? sm.get(SettingKey.AO3_CARD_TAGS_FREEFORM_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";

        TranslationRepository repo = AppServices.getTranslationRepository();
        float strokeWidthPx = 1.2f * density;
        float dotSpacingPx = 2.4f * density;
        float underlineOffsetPx = 1.0f * density;
        int underlineColor = palette.isDark ? 0x99DFE4EA : 0x994A3B32;

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int validCount = 0;
        boolean hasAnyToggleableTag = false;
        boolean showOriginal = work.isShowingOriginalPart("tags");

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
                    String targetLang = (sm != null) ? sm.get(SettingKey.TRANS_TARGET_LANG, String.class, SettingContext.workInfo(), "zh-CN") : "zh-CN";
                    transTag = StaticDictionary.translateWarning(tag.getName(), targetLang, holder.itemView.getContext());
                }
            }

            boolean hasTrans = Ao3WorkItem.Data.hasValidTranslation(transTag);

            String displayText;
            if (isOnlyOriginal || !hasTrans) {
                displayText = tag.getName();
            } else if (isBilingual) {
                displayText = tag.getName() + " " + transTag;
            } else {
                hasAnyToggleableTag = true;
                if (showOriginal) {
                    displayText = tag.getName();
                } else {
                    displayText = transTag;
                }
            }

            int start = ssb.length();
            ssb.append(displayText);
            int end = ssb.length();

            if (tag.getType() == Ao3Tag.Type.WARNING && warningBold) {
                ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            ssb.setSpan(new DottedUnderlineSpan(holder.tvTags, underlineColor, strokeWidthPx, dotSpacingPx, underlineOffsetPx),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            validCount++;
        }

        if (validCount == 0) {
            holder.tvTags.setVisibility(View.GONE);
            return;
        }
        holder.tvTags.setVisibility(View.VISIBLE);
        holder.tvTags.setText(ssb);
        holder.tvTags.setTextColor(palette.textSecondary);

        if (hasAnyToggleableTag && clickToOriginal) {
            holder.tvTags.setClickable(true);
            holder.tvTags.setFocusable(true);
            holder.tvTags.setOnClickListener(v -> {
                work.toggleShowingOriginalPart("tags");
                bindTags(holder, work, palette, density);
            });
        } else {
            holder.tvTags.setClickable(false);
            holder.tvTags.setFocusable(false);
            holder.tvTags.setOnClickListener(null);
        }
    }

    private void bindSummary(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette) {
        SimpleStyleCodec.SegmentedLines origSummarySeg = work.getOriginalData().getSummarySegments();
        if (origSummarySeg.isEmpty()) {
            holder.layoutSummaryContainer.setVisibility(View.GONE);
            return;
        }
        holder.layoutSummaryContainer.setVisibility(View.VISIBLE);

        SettingManager sm = AppServices.getSettingManager();
        float summarySize = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_SIZE, Float.class, 13.0f) : 13.0f;
        float letterSpacing = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_LETTER_SPACING, Float.class, 0.0f) : 0.0f;
        float lineSpacingDp = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_LINE_SPACING, Float.class, 3.0f) : 3.0f;
        float paraSpacingDp = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_PARAGRAPH_SPACING, Float.class, 6.0f) : 6.0f;
        float origTransSpacingDp = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_ORIG_TRANS_SPACING, Float.class, 4.0f) : 4.0f;
        FontFamily fontFamily = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_FONT_FAMILY, FontFamily.class, FontFamily.SYSTEM) : FontFamily.SYSTEM;

        float density = context.getResources().getDisplayMetrics().density;
        holder.tvSummary.setIncludeFontPadding(false);
        holder.tvSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize);
        holder.tvSummary.setLetterSpacing(letterSpacing);
        holder.tvSummary.setLineSpacing(lineSpacingDp * density, 1.0f);
        holder.tvSummary.setTypeface(fontFamily != null ? fontFamily.getTypeface() : Typeface.DEFAULT);

        String presentation = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_PRESENTATION, String.class, "ORIGINAL") : "ORIGINAL";
        boolean clickToOriginal = (sm != null) ? sm.get(SettingKey.AO3_CARD_SUMMARY_CLICK_TO_ORIGINAL, Boolean.class, true) : true;

        List<String> transSummaryLines = (work.getTranslationData() != null) ? work.getTranslationData().getSummaryLines() : null;
        boolean hasTrans = translationEnabled && Ao3WorkItem.Data.hasValidTranslations(transSummaryLines);
        String effectivePresentation = (!hasTrans || !translationEnabled) ? "ORIGINAL" : presentation;
        boolean showOriginalOnly = clickToOriginal && work.isShowingOriginalPart("summary");

        int summaryRetainedMask = SimpleStyleCodec.resolveCardSummaryRetainedMask(sm);
        CharSequence summarySpannable = TranslationUtils.buildSummarySpannable(
                origSummarySeg,
                transSummaryLines,
                effectivePresentation,
                showOriginalOnly,
                paraSpacingDp,
                origTransSpacingDp,
                density,
                summaryRetainedMask
        );
        holder.tvSummary.setText(summarySpannable);
        holder.tvSummary.setVisibility(View.VISIBLE);
        holder.tvSummary.setTextColor(palette.primaryText);
        if (holder.tvSummaryTrans != null) holder.tvSummaryTrans.setVisibility(View.GONE);

        if (translationEnabled && hasTrans && "TRANSLATION".equalsIgnoreCase(presentation) && clickToOriginal) {
            holder.layoutSummaryContainer.setClickable(true);
            holder.layoutSummaryContainer.setFocusable(true);
            holder.layoutSummaryContainer.setOnClickListener(v -> {
                work.toggleShowingOriginalPart("summary");
                bindSummary(holder, work, palette);
            });
        } else {
            holder.layoutSummaryContainer.setClickable(false);
            holder.layoutSummaryContainer.setFocusable(false);
            holder.layoutSummaryContainer.setOnClickListener(null);
        }
    }

    private void bindSeries(WorkViewHolder holder, Ao3WorkItem work, ThemePalette palette, float density) {
        if (holder.layoutSeriesContainer == null || holder.tvSeries == null) return;
        if (!work.hasSeries()) {
            holder.layoutSeriesContainer.setVisibility(View.GONE);
            return;
        }

        SettingManager sm = AppServices.getSettingManager();
        boolean hideSeries = (sm != null) && Boolean.TRUE.equals(sm.get(SettingKey.AO3_CARD_SERIES_HIDE, Boolean.class, false));
        if (hideSeries) {
            holder.layoutSeriesContainer.setVisibility(View.GONE);
            return;
        }

        holder.layoutSeriesContainer.setVisibility(View.VISIBLE);

        String presentation = (sm != null) ? sm.get(SettingKey.AO3_CARD_SERIES_PRESENTATION, String.class, "TRANSLATION") : "TRANSLATION";
        boolean clickable = (sm != null) ? sm.get(SettingKey.AO3_CARD_SERIES_CLICKABLE, Boolean.class, true) : true;

        List<Ao3SeriesInfo> seriesList = work.getSeriesList();
        SpannableStringBuilder ssb = new SpannableStringBuilder();

        TranslationRepository repo = AppServices.getTranslationRepository();
        String targetLang = sm != null ? sm.get(SettingKey.TRANS_TARGET_LANG, String.class, SettingContext.workInfo(), "zh-CN") : "zh-CN";

        float strokeWidthPx = 1.0f * density;
        float underlineOffsetPx = 1.0f * density;

        for (int i = 0; i < seriesList.size(); i++) {
            if (i > 0) ssb.append("\n");
            Ao3SeriesInfo s = seriesList.get(i);
            final Ao3SeriesInfo targetSeries = s;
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
                String prompt = TranslationUtils.resolveEffectivePromptForCache(
                        sm, SettingContext.workInfo(), Language.from(targetLang), origTitle);
                transTitle = repo.getTranslation(origTitle, work.getId(), targetLang, prompt);
            }

            boolean hasTrans = translationEnabled && Ao3WorkItem.Data.hasValidTranslation(transTitle);

            if ("ORIGINAL".equalsIgnoreCase(presentation)) {
                // 仅原文
                int pStart = ssb.length();
                ssb.append(origPrefix);
                int pEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart = ssb.length();
                ssb.append(origTitle);
                int tEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                span.setClickable(clickable);
                if (clickable && actionListener != null) {
                    span.setClickListener(v -> actionListener.onSeriesClick(targetSeries));
                }
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if ("TITLE_TRANSLATION".equalsIgnoreCase(presentation)) {
                // 仅译文(标题): 只有 "Part N of " 会被翻译，系列名称不会被翻译
                int pStart = ssb.length();
                ssb.append(transPrefix);
                int pEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart, pEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart = ssb.length();
                ssb.append(origTitle);
                int tEnd = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                span.setClickable(clickable);
                if (clickable && actionListener != null) {
                    span.setClickListener(v -> actionListener.onSeriesClick(targetSeries));
                }
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if ("BILINGUAL".equalsIgnoreCase(presentation)) {
                // 双语对照: 原文行与译文行
                int pStart1 = ssb.length();
                ssb.append(origPrefix);
                int pEnd1 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.primaryText), pStart1, pEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                int tStart1 = ssb.length();
                ssb.append(origTitle);
                int tEnd1 = ssb.length();
                ssb.setSpan(new ForegroundColorSpan(palette.accent), tStart1, tEnd1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                SolidUnderlineSpan span1 = new SolidUnderlineSpan(holder.tvSeries, palette.accent, strokeWidthPx, underlineOffsetPx);
                span1.setClickable(clickable);
                if (clickable && actionListener != null) {
                    span1.setClickListener(v -> actionListener.onSeriesClick(targetSeries));
                }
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
                span2.setClickable(clickable);
                if (clickable && actionListener != null) {
                    span2.setClickListener(v -> actionListener.onSeriesClick(targetSeries));
                }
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
                span.setClickable(clickable);
                if (clickable && actionListener != null) {
                    span.setClickListener(v -> actionListener.onSeriesClick(targetSeries));
                }
                ssb.setSpan(span, tStart, tEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        holder.tvSeries.setText(ssb);

        // 仅系列名称支持超链接触摸效果与点击跳转，容器不拦截且无水波纹
        holder.layoutSeriesContainer.setBackground(null);
        holder.layoutSeriesContainer.setClickable(false);
        holder.layoutSeriesContainer.setFocusable(false);
        holder.layoutSeriesContainer.setOnClickListener(null);

        holder.tvSeries.setOnTouchListener(LinkTouchListener.getInstance());
        holder.tvSeries.setClickable(false);
        holder.tvSeries.setFocusable(false);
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
        if (footerView != null && !works.isEmpty()) count++;
        return count;
    }

    @Override
    public int getItemViewType(int position) {
        if (headerView != null && position == 0) {
            return TYPE_HEADER;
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

    public static class WorkViewHolder extends RecyclerView.ViewHolder {
        View cardRoot;
        View layoutCardInner;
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

        public WorkViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.card_ao3_work);
            layoutCardInner = itemView.findViewById(R.id.layout_card_inner);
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
