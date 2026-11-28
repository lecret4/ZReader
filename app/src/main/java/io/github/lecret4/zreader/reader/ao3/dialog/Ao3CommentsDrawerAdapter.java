package io.github.lecret4.zreader.reader.ao3.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3Comment;
import io.github.lecret4.zreader.ao3.model.Ao3CommentUnit;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ChapterFeedbackNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ErrorWidget;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3SpinnerView;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ViewHolder;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.translation.model.TranslatableUnit;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 伴生评论抽屉独立 RecyclerView 适配器 (Ao3CommentsDrawerAdapter)
 * 1. 采用稳定 ID (setHasStableIds(true))，杜绝译文刷新时的闪烁重影；
 * 2. 翻页按键组仅作为尾部 Footer 项在滑动到最底端时呈现，释放垂直视口空间；
 * 3. 严格对齐正文显示设置项与方案 C 美术规范：原文恒为“文字颜色”，支持段落对照/逐段翻译中加载转圈。
 */
public class Ao3CommentsDrawerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_COMMENT = 0;
    private static final int VIEW_TYPE_FOOTER = 1;

    public interface OnCommentItemActionListener {
        void onRetryUnitTranslation(@NonNull Ao3CommentUnit unit);
        void onTranslateSelection(int chapterIndex, @NonNull String text);
        void onToggleCommentOriginal(int position, @NonNull Ao3CommentUnit unit);
    }

    public interface OnPageActionListener {
        void onPageSelected(int targetPage);
    }

    @NonNull
    private final List<Ao3CommentUnit> items = new ArrayList<>();
    @NonNull
    private Ao3TypographyStyler styler;
    @Nullable
    private SettingManager settings;
    @NonNull
    private SettingContext settingCtx = SettingContext.global();
    private boolean isTranslationActive = false;
    private int chapterIndex = 0;
    @Nullable
    private OnCommentItemActionListener actionListener;

    private int currentPage = 1;
    private int totalPages = 1;
    private int totalCommentsCount = 0;
    @Nullable
    private OnPageActionListener pageActionListener;

    public Ao3CommentsDrawerAdapter(@NonNull Ao3TypographyStyler styler) {
        this.styler = styler;
        setHasStableIds(true);
    }

    public void setStyler(@NonNull Ao3TypographyStyler styler) {
        this.styler = styler;
        notifyDataSetChanged();
    }

    public void setContextInfo(@Nullable SettingManager settings,
                               @Nullable SettingContext settingCtx,
                               boolean isTranslationActive,
                               int chapterIndex) {
        this.settings = settings;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        this.isTranslationActive = isTranslationActive;
        this.chapterIndex = chapterIndex;
    }

    public void setActionListener(@Nullable OnCommentItemActionListener listener) {
        this.actionListener = listener;
    }

    public void setPagination(int currentPage,
                              int totalPages,
                              int totalCommentsCount,
                              @Nullable OnPageActionListener listener) {
        this.currentPage = currentPage;
        this.totalPages = totalPages;
        this.totalCommentsCount = totalCommentsCount;
        this.pageActionListener = listener;
        notifyDataSetChanged();
    }

    public void setItems(@Nullable List<Ao3CommentUnit> newItems) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    public List<Ao3CommentUnit> getItems() {
        return Collections.unmodifiableList(items);
    }

    public boolean updateUnitStatus(@Nullable TranslatableUnit unit) {
        if (unit == null) return false;
        String uid = unit.getUnitId();
        for (int i = 0; i < items.size(); i++) {
            if (uid.equals(items.get(i).getUnitId())) {
                notifyItemChanged(i);
                return true;
            }
        }
        return false;
    }

    private boolean hasFooter() {
        return !items.isEmpty() && (totalPages > 1 || totalCommentsCount > 0);
    }

    @Override
    public int getItemCount() {
        if (items.isEmpty()) return 0;
        return items.size() + (hasFooter() ? 1 : 0);
    }

    @Override
    public int getItemViewType(int position) {
        if (position == items.size()) {
            return VIEW_TYPE_FOOTER;
        }
        return VIEW_TYPE_COMMENT;
    }

    @Override
    public long getItemId(int position) {
        if (position < items.size()) {
            return items.get(position).getUnitId().hashCode();
        }
        return -9999L;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        if (viewType == VIEW_TYPE_FOOTER) {
            View footerView = LayoutInflater.from(context).inflate(
                    R.layout.item_ao3_comments_drawer_pagination, parent, false);
            return new PaginationViewHolder(footerView);
        }

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new CommentViewHolder(root);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder rawHolder, int position) {
        if (rawHolder instanceof PaginationViewHolder) {
            bindPaginationFooter((PaginationViewHolder) rawHolder);
            return;
        }

        CommentViewHolder holder = (CommentViewHolder) rawHolder;
        Ao3CommentUnit unit = items.get(position);
        Context context = holder.itemView.getContext();
        ReaderThemePalette palette = styler.palette;
        LinearLayout root = (LinearLayout) holder.itemView;
        root.removeAllViews();
        root.setPadding(styler.padH, 0, styler.padH, 0);

        int depth = Math.max(0, unit.getDepth());
        Ao3Comment comment = unit.getComment();

        // 1. 若为顶层评论 (depth == 0) 且不是首项，增加浅灰水平分割线
        if (depth == 0 && position > 0) {
            View divider = new View(context);
            divider.setBackgroundColor(palette.divider);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, styler.dpToPx(1)));
            divLp.topMargin = styler.dpToPx(24);
            divLp.bottomMargin = styler.dpToPx(18);
            root.addView(divider, divLp);
        }

        // 2. 评论卡片主体（负责挂载引线背景与内外边距）
        LinearLayout nodeLayout = new LinearLayout(context);
        nodeLayout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nodeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (depth == 1) {
            nodeLp.topMargin = styler.dpToPx(14);
            nodeLp.setMarginStart(styler.dpToPx(12));
            nodeLayout.setPadding(styler.dpToPx(16), 0, 0, 0);
            int spineColor = comment.isAuthorOfWork() ? palette.accentPrimary : palette.divider;
            nodeLayout.setBackground(new Ao3ChapterFeedbackNode.BranchConnectorDrawable(
                    false,
                    0f,
                    0f,
                    Math.max(1.5f, 1.5f * styler.density),
                    styler.dpToPx(12),
                    styler.dpToPx(10),
                    styler.dpToPx(9),
                    styler.dpToPx(6),
                    spineColor,
                    0
            ));
        } else if (depth >= 2) {
            int ancestorGapPx = styler.dpToPx(6);
            int innerPadPx = styler.dpToPx(15);
            nodeLp.topMargin = styler.dpToPx(13);
            nodeLp.setMarginStart(styler.dpToPx(14));
            nodeLayout.setPadding(ancestorGapPx + innerPadPx, 0, 0, 0);
            int spineColor = comment.isAuthorOfWork() ? palette.accentPrimary : palette.divider;
            int ancestorColor = (palette.divider & 0x00FFFFFF) | 0x99000000;
            nodeLayout.setBackground(new Ao3ChapterFeedbackNode.BranchConnectorDrawable(
                    true,
                    Math.max(1f, 0.5f * styler.density),
                    ancestorGapPx,
                    Math.max(1.5f, 1.5f * styler.density),
                    styler.dpToPx(12),
                    styler.dpToPx(9),
                    styler.dpToPx(8),
                    styler.dpToPx(5),
                    spineColor,
                    ancestorColor
            ));
        } else {
            nodeLp.topMargin = styler.dpToPx(8);
            nodeLayout.setPadding(0, 0, 0, 0);
            nodeLayout.setBackground(null);
        }
        nodeLayout.setLayoutParams(nodeLp);

        // 3. Header: 左侧可折行作者信息（带下划线与大1号字） + 右侧格式化时间
        nodeLayout.addView(buildCommentHeaderRow(context, comment, depth, unit.getParentAuthor()));

        // 4. Body 评论文本区
        LinearLayout bodyContainer = new LinearLayout(context);
        bodyContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = styler.dpToPx(9);
        bodyContainer.setLayoutParams(bodyLp);

        bindCommentBodyText(context, root, nodeLayout, bodyContainer, unit, position);
        nodeLayout.addView(bodyContainer);

        root.addView(nodeLayout);
    }

    @NonNull
    private View buildCommentHeaderRow(@NonNull Context context,
                                       @NonNull Ao3Comment comment,
                                       int depth,
                                       @Nullable String parentAuthor) {
        ReaderThemePalette palette = styler.palette;
        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.TOP);
        metaRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        float metaFontSizeSp = Math.max(12f, styler.baseFontSize * 0.80f);

        Ao3ChapterFeedbackNode.FlexWrapLayout leftWrap = new Ao3ChapterFeedbackNode.FlexWrapLayout(
                context, styler.dpToPx(6), styler.dpToPx(3));
        leftWrap.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 1) 作者名称：增大 1 点字体大小，无下划线，无胶囊背景
        TextView tvAuthor = new TextView(context);
        tvAuthor.setTypeface(styler.tf, Typeface.BOLD);
        tvAuthor.setLetterSpacing(styler.letterSpacing);
        tvAuthor.setTextSize(TypedValue.COMPLEX_UNIT_SP, metaFontSizeSp + 1f);
        tvAuthor.setTextColor(palette.textHeavy);
        String authorName = comment.getAuthor();
        tvAuthor.setText((authorName != null && !authorName.isEmpty()) ? authorName : "Anonymous");
        Ao3ViewHolder.applyCleanTypography(tvAuthor);
        leftWrap.addView(tvAuthor);

        // 2) (作者) 胶囊徽章
        if (comment.isAuthorOfWork()) {
            TextView tvBadge = new TextView(context);
            tvBadge.setTypeface(styler.tf, Typeface.BOLD);
            tvBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, metaFontSizeSp * 0.82f));
            tvBadge.setTextColor(palette.accentPrimary);
            tvBadge.setText(R.string.ao3_comment_badge_author);
            tvBadge.setPadding(styler.dpToPx(6), styler.dpToPx(1), styler.dpToPx(6), styler.dpToPx(1));
            tvBadge.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(palette.accentSubtle, 0, 999, 0, styler.density));
            Ao3ViewHolder.applyCleanTypography(tvBadge);
            leftWrap.addView(tvBadge);
        } else if (comment.isGuest()) {
            TextView tvGuest = new TextView(context);
            tvGuest.setTypeface(styler.tf, Typeface.NORMAL);
            tvGuest.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, metaFontSizeSp * 0.82f));
            tvGuest.setTextColor(palette.textLight);
            tvGuest.setText(R.string.ao3_comment_badge_guest);
            Ao3ViewHolder.applyCleanTypography(tvGuest);
            leftWrap.addView(tvGuest);
        }

        // 3) Depth >= 2 显示 L{depth} 标签及 回复 @父作者
        if (depth >= 2) {
            TextView tvDepth = new TextView(context);
            tvDepth.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
            tvDepth.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(9.5f, metaFontSizeSp * 0.76f));
            tvDepth.setTextColor(palette.textLight);
            tvDepth.setText("L" + depth);
            tvDepth.setPadding(styler.dpToPx(4), 0, styler.dpToPx(4), 0);
            tvDepth.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(Color.TRANSPARENT, palette.divider, 3, 1, styler.density));
            Ao3ViewHolder.applyCleanTypography(tvDepth);
            leftWrap.addView(tvDepth);

            if (parentAuthor != null && !parentAuthor.isEmpty()) {
                TextView tvReply = new TextView(context);
                tvReply.setTypeface(styler.tf, Typeface.NORMAL);
                tvReply.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(11f, metaFontSizeSp * 0.88f));
                tvReply.setTextColor(palette.textSub);
                tvReply.setText(context.getString(R.string.ao3_comment_reply_prefix, parentAuthor));
                Ao3ViewHolder.applyCleanTypography(tvReply);
                leftWrap.addView(tvReply);
            }
        }

        metaRow.addView(leftWrap);

        // 4) 右侧简洁时间戳
        TextView tvTime = new TextView(context);
        tvTime.setTypeface(styler.tf, Typeface.NORMAL);
        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10.5f, metaFontSizeSp * 0.84f));
        tvTime.setTextColor(palette.textLight);
        tvTime.setGravity(Gravity.END | Gravity.TOP);
        tvTime.setSingleLine(true);
        tvTime.setText(Ao3ChapterFeedbackNode.formatCommentTimestampText(comment.getPostedDate()).resolve(context));
        Ao3ViewHolder.applyCleanTypography(tvTime);
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        timeLp.setMarginStart(styler.dpToPx(8));
        timeLp.topMargin = styler.dpToPx(1);
        metaRow.addView(tvTime, timeLp);

        return metaRow;
    }

    private void bindCommentBodyText(@NonNull Context context,
                                     @NonNull LinearLayout root,
                                     @NonNull LinearLayout nodeLayout,
                                     @NonNull LinearLayout bodyContainer,
                                     @NonNull Ao3CommentUnit unit,
                                     int position) {
        ReaderThemePalette palette = styler.palette;
        boolean commentsEnabled = isTranslationActive && TranslationUtils.isPartEnabled(settings, settingCtx, "comments");
        boolean bilingual = settings != null && Boolean.TRUE.equals(
                settings.get(SettingKey.AO3_COMMENTS_PRESENTATION, Boolean.class, settingCtx, false));
        int retainedMask = SimpleStyleCodec.resolveReaderRetainedMask(settings, settingCtx);

        Ao3CommentUnit.CommentData origData = unit.getOriginalData();
        Ao3CommentUnit.CommentData transData = unit.getTranslationData();
        Ao3Comment comment = unit.getComment();

        List<CharSequence> origRichParas = Ao3ChapterFeedbackNode.extractRichCommentParagraphs(comment);
        if (origRichParas.isEmpty()) {
            origRichParas = new ArrayList<>(origData.paragraphs);
        }
        int paraCount = origRichParas.size();

        // 默认重置整条评论卡片触摸状态，防止非切换模式下拦截滑动
        root.setClickable(false);
        root.setOnTouchListener(null);
        nodeLayout.setClickable(false);
        nodeLayout.setOnTouchListener(null);

        // 1. 翻译错误状态提示：展示原文 + 下方重试行
        if (commentsEnabled && unit.isError()) {
            CharSequence origJoined = joinParagraphsWithSpacing(origRichParas);
            TextView tvOrig = createBodyTextView(context, palette.textHeavy, origJoined);
            bodyContainer.addView(tvOrig);

            TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, unit.getErrorInfo(), () -> {
                if (actionListener != null) {
                    actionListener.onRetryUnitTranslation(unit);
                }
            });
            LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            errLp.topMargin = styler.dpToPx(6);
            errorTv.setLayoutParams(errLp);
            bodyContainer.addView(errorTv);
            return;
        }

        // 2. 双语对照模式：恒为“段落对照”，每段下方交错展示译文段落，若在翻译中则展示转圈加载图标
        if (commentsEnabled && bilingual) {
            int pairInnerGapPx = Math.max(styler.dpToPx(4), Math.round(styler.paraSpacing * styler.density * 0.45f));
            for (int p = 0; p < paraCount; p++) {
                CharSequence origP = origRichParas.get(p);
                String transP = (transData != null && p < transData.paragraphs.size())
                        ? transData.paragraphs.get(p) : null;
                boolean hasValidTrans = Ao3Node.Data.hasValidTranslation(transP);
                boolean isPending = unit.isTranslating() && transP == null;
                boolean isLastPara = (p == paraCount - 1);

                // 原文颜色：严格使用“文字颜色” (palette.textHeavy)
                TextView tvOrig = createBodyTextView(context, palette.textHeavy, origP, !unit.isTranslating());
                LinearLayout.LayoutParams origLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (hasValidTrans || isPending) {
                    origLp.bottomMargin = pairInnerGapPx;
                } else if (!isLastPara) {
                    origLp.bottomMargin = styler.paraGapPx;
                }
                tvOrig.setLayoutParams(origLp);
                bodyContainer.addView(tvOrig);

                if (hasValidTrans) {
                    // 译文颜色：palette.textBody
                    TextView tvTrans = createBodyTextView(context, palette.textBody,
                            SimpleStyleCodec.resolveSpanned(transP, retainedMask), !unit.isTranslating());
                    LinearLayout.LayoutParams transLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        transLp.bottomMargin = styler.paraGapPx;
                    }
                    tvTrans.setLayoutParams(transLp);
                    bodyContainer.addView(tvTrans);
                } else if (isPending) {
                    // 翻译中：在每段文本下方展示转圈加载图标
                    int spinSize = (int) (13f * styler.density + 0.5f);
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, palette.accentWarm, spinSize);
                    LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        spinLp.bottomMargin = styler.paraGapPx;
                    }
                    spinnerView.setLayoutParams(spinLp);
                    bodyContainer.addView(spinnerView);
                    spinnerView.start();
                }
            }
            return;
        }

        // 3. 仅译文模式下翻译中（或者部分段落尚未返回）
        boolean anyPending = false;
        boolean anyValidTrans = false;
        if (commentsEnabled) {
            for (int p = 0; p < paraCount; p++) {
                String transP = (transData != null && p < transData.paragraphs.size()) ? transData.paragraphs.get(p) : null;
                if (Ao3Node.Data.hasValidTranslation(transP)) {
                    anyValidTrans = true;
                } else if (unit.isTranslating() && transP == null) {
                    anyPending = true;
                }
            }
        }

        if (commentsEnabled && anyPending) {
            for (int p = 0; p < paraCount; p++) {
                CharSequence origP = origRichParas.get(p);
                String transP = (transData != null && p < transData.paragraphs.size()) ? transData.paragraphs.get(p) : null;
                boolean hasValidTrans = Ao3Node.Data.hasValidTranslation(transP);
                boolean isSkipped = Ao3Node.Data.isSkipped(transP);
                boolean isPendingP = (transP == null);
                boolean isLastPara = (p == paraCount - 1);

                CharSequence displayText = (hasValidTrans && !isSkipped)
                        ? SimpleStyleCodec.resolveSpanned(transP, retainedMask) : origP;
                int color = (hasValidTrans && !isSkipped) ? palette.textBody : palette.textHeavy;
                TextView tv = createBodyTextView(context, color, displayText, false);
                LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (isPendingP) {
                    tvLp.bottomMargin = styler.dpToPx(4);
                } else if (!isLastPara) {
                    tvLp.bottomMargin = styler.paraGapPx;
                }
                tv.setLayoutParams(tvLp);
                bodyContainer.addView(tv);

                if (isPendingP) {
                    int spinSize = (int) (13f * styler.density + 0.5f);
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, palette.accentWarm, spinSize);
                    LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        spinLp.bottomMargin = styler.paraGapPx;
                    }
                    spinnerView.setLayoutParams(spinLp);
                    bodyContainer.addView(spinnerView);
                    spinnerView.start();
                }
            }
            return;
        }

        // 4. 已有译文（未开启双语对照）：整体替换呈现，支持整条评论任意区域点按切换原文/译文
        CharSequence origJoined = joinParagraphsWithSpacing(origRichParas);
        if (commentsEnabled && anyValidTrans) {
            List<CharSequence> transDisplayParas = new ArrayList<>(paraCount);
            for (int p = 0; p < paraCount; p++) {
                String transP = (transData != null && p < transData.paragraphs.size()) ? transData.paragraphs.get(p) : null;
                if (Ao3Node.Data.hasValidTranslation(transP)) {
                    transDisplayParas.add(SimpleStyleCodec.resolveSpanned(transP, retainedMask));
                } else {
                    transDisplayParas.add(origRichParas.get(p));
                }
            }
            CharSequence transJoined = joinParagraphsWithSpacing(transDisplayParas);

            boolean showOrig = unit.isShowingOriginal();
            TextView tvBody = createBodyTextView(
                    context, showOrig ? palette.textHeavy : palette.textBody,
                    showOrig ? origJoined : transJoined);

            Runnable onToggle = () -> {
                if (actionListener != null) {
                    actionListener.onToggleCommentOriginal(position, unit);
                }
            };
            Ao3ViewHolder.setupTapToToggleOriginal(root, null, onToggle);
            Ao3ViewHolder.setupTapToToggleOriginal(nodeLayout, null, onToggle);
            Ao3ViewHolder.setupTapToToggleOriginal(tvBody, null, onToggle);

            bodyContainer.addView(tvBody);
            return;
        }

        // 5. 默认状态：仅展示原文（颜色为“文字颜色” palette.textHeavy）
        TextView tvOrig = createBodyTextView(context, palette.textHeavy, origJoined);
        bodyContainer.addView(tvOrig);
    }

    @NonNull
    private TextView createBodyTextView(@NonNull Context context, int textColor, @NonNull CharSequence text) {
        return createBodyTextView(context, textColor, text, true);
    }

    @NonNull
    private TextView createBodyTextView(@NonNull Context context, int textColor, @NonNull CharSequence text, boolean selectable) {
        TextView tv = styler.createParagraphTextView(
                context, styler.baseFontSize, textColor, styler.lineSpacing, text, null);
        tv.setLinkTextColor(styler.palette.accentPrimary);
        tv.setTextIsSelectable(false);
        tv.setText(text);
        if (selectable) {
            tv.post(() -> tv.setTextIsSelectable(true));
        }
        setupSelectionActionMode(tv);
        return tv;
    }

    @NonNull
    private CharSequence joinParagraphsWithSpacing(@NonNull List<CharSequence> paragraphs) {
        if (paragraphs.isEmpty()) return "";
        if (paragraphs.size() == 1) return paragraphs.get(0);
        int paraSpacingPx = Math.round(styler.paraSpacing * styler.density);
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        for (int i = 0; i < paragraphs.size(); i++) {
            ssb.append(paragraphs.get(i));
            if (i < paragraphs.size() - 1) {
                ssb.append("\n");
                if (paraSpacingPx > 0) {
                    int end = ssb.length();
                    ssb.setSpan(
                            new PlainTextRenderEngine.ParagraphSpacingSpan(paraSpacingPx),
                            end - 1, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return ssb;
    }

    private void bindPaginationFooter(@NonNull PaginationViewHolder holder) {
        Context context = holder.itemView.getContext();
        ReaderThemePalette palette = styler.palette;
        holder.itemView.setPadding(styler.padH, styler.dpToPx(16), styler.padH, styler.dpToPx(24));

        if (holder.vDivider != null) {
            holder.vDivider.setBackgroundColor(palette.divider);
        }

        // Prev
        boolean hasPrev = currentPage > 1;
        holder.btnPagePrev.setEnabled(hasPrev);
        holder.btnPagePrev.setTypeface(styler.tf, Typeface.NORMAL);
        holder.btnPagePrev.setLetterSpacing(styler.letterSpacing);
        holder.btnPagePrev.setTextColor(hasPrev ? palette.textHeavy : palette.textLight);
        holder.btnPagePrev.setAlpha(hasPrev ? 1.0f : 0.45f);
        holder.btnPagePrev.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(
                palette.surfaceBg, palette.divider, 6, 1, styler.density));
        if (hasPrev) {
            TouchEffectHelper.attach(holder.btnPagePrev, TouchEffectHelper.SCALE_BUTTON, v -> {
                if (pageActionListener != null) {
                    pageActionListener.onPageSelected(currentPage - 1);
                }
            });
        } else {
            holder.btnPagePrev.setOnTouchListener(null);
            holder.btnPagePrev.setOnClickListener(null);
        }

        // Next
        boolean hasNext = currentPage < totalPages;
        holder.btnPageNext.setEnabled(hasNext);
        holder.btnPageNext.setTypeface(styler.tf, Typeface.NORMAL);
        holder.btnPageNext.setLetterSpacing(styler.letterSpacing);
        holder.btnPageNext.setTextColor(hasNext ? palette.textHeavy : palette.textLight);
        holder.btnPageNext.setAlpha(hasNext ? 1.0f : 0.45f);
        holder.btnPageNext.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(
                palette.surfaceBg, palette.divider, 6, 1, styler.density));
        if (hasNext) {
            TouchEffectHelper.attach(holder.btnPageNext, TouchEffectHelper.SCALE_BUTTON, v -> {
                if (pageActionListener != null) {
                    pageActionListener.onPageSelected(currentPage + 1);
                }
            });
        } else {
            holder.btnPageNext.setOnTouchListener(null);
            holder.btnPageNext.setOnClickListener(null);
        }

        // Page buttons
        holder.layoutPageNumbers.removeAllViews();
        int startPage = Math.max(1, currentPage - 2);
        int endPage = Math.min(totalPages, startPage + 3);
        if (endPage - startPage < 3 && startPage > 1) {
            startPage = Math.max(1, endPage - 3);
        }

        for (int p = startPage; p <= endPage; p++) {
            int pageTarget = p;
            TextView btn = Ao3ChapterFeedbackNode.buildPageNumberButton(
                    context, p, p == currentPage, palette, styler.density,
                    (p != currentPage) ? () -> {
                        if (pageActionListener != null) pageActionListener.onPageSelected(pageTarget);
                    } : null);
            holder.layoutPageNumbers.addView(btn);
        }
        if (endPage < totalPages) {
            holder.layoutPageNumbers.addView(Ao3ChapterFeedbackNode.createEllipsisView(context, palette, styler.density));
            int pageTarget = totalPages;
            TextView btn = Ao3ChapterFeedbackNode.buildPageNumberButton(
                    context, totalPages, totalPages == currentPage, palette, styler.density,
                    (totalPages != currentPage) ? () -> {
                        if (pageActionListener != null) pageActionListener.onPageSelected(pageTarget);
                    } : null);
            holder.layoutPageNumbers.addView(btn);
        }

        // Summary
        holder.tvPaginationSummary.setTypeface(styler.tf, Typeface.NORMAL);
        holder.tvPaginationSummary.setTextColor(palette.textSub);
        int displayTotal = Math.max(totalCommentsCount, items.size());
        holder.tvPaginationSummary.setText(context.getString(
                R.string.ao3_comments_drawer_pagination_summary, currentPage, totalPages, displayTotal));

        // Jumper
        holder.tvJumpPrefix.setTypeface(styler.tf, Typeface.NORMAL);
        holder.tvJumpPrefix.setTextColor(palette.textSub);
        holder.tvJumpSuffix.setTypeface(styler.tf, Typeface.NORMAL);
        holder.tvJumpSuffix.setTextColor(palette.textSub);

        holder.etJumpPage.setTypeface(styler.tf, Typeface.NORMAL);
        holder.etJumpPage.setLetterSpacing(styler.letterSpacing);
        holder.etJumpPage.setTextColor(palette.textHeavy);
        holder.etJumpPage.setHintTextColor(palette.textLight);
        holder.etJumpPage.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(
                palette.surfaceBg, palette.divider, 4, 1, styler.density));
        holder.etJumpPage.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                executeJump(context, holder.etJumpPage);
                return true;
            }
            return false;
        });

        holder.btnJumpAction.setTypeface(styler.tf, Typeface.BOLD);
        holder.btnJumpAction.setLetterSpacing(styler.letterSpacing);
        holder.btnJumpAction.setTextColor(palette.textHeavy);
        holder.btnJumpAction.setBackground(Ao3ChapterFeedbackNode.buildRoundedRectBg(
                palette.surfaceBg, palette.divider, 4, 1, styler.density));
        TouchEffectHelper.attach(holder.btnJumpAction, TouchEffectHelper.SCALE_BUTTON, v -> executeJump(context, holder.etJumpPage));
    }

    private void executeJump(@NonNull Context context, @NonNull EditText etJumpPage) {
        String input = etJumpPage.getText() != null ? etJumpPage.getText().toString().trim() : "";
        if (input.isEmpty()) {
            Toast.makeText(context, R.string.ao3_comments_jump_empty_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            int targetPage = Integer.parseInt(input);
            if (targetPage >= 1 && targetPage <= totalPages) {
                etJumpPage.clearFocus();
                InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(etJumpPage.getWindowToken(), 0);
                }
                if (pageActionListener != null) {
                    pageActionListener.onPageSelected(targetPage);
                }
            } else {
                Toast.makeText(context, context.getString(R.string.ao3_comments_jump_range_toast, totalPages), Toast.LENGTH_SHORT).show();
            }
        } catch (NumberFormatException e) {
            Toast.makeText(context, R.string.ao3_comments_jump_invalid_toast, Toast.LENGTH_SHORT).show();
        }
    }

    private void setupSelectionActionMode(@NonNull TextView textView) {
        textView.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                if (menu != null) {
                    menu.removeItem(PlainTextRenderEngine.MENU_ITEM_TRANSLATE);
                    menu.add(Menu.NONE, PlainTextRenderEngine.MENU_ITEM_TRANSLATE, 1,
                                    textView.getContext().getString(R.string.common_menu_translate))
                            .setIcon(R.drawable.ic_translate)
                            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                }
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() == PlainTextRenderEngine.MENU_ITEM_TRANSLATE) {
                    int start = textView.getSelectionStart();
                    int end = textView.getSelectionEnd();
                    if (start >= 0 && end > start) {
                        CharSequence selected = textView.getText().subSequence(start, end);
                        if (actionListener != null) {
                            actionListener.onTranslateSelection(chapterIndex, selected.toString());
                        }
                    }
                    mode.finish();
                    return true;
                }
                return false;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {}
        });
    }

    public static class CommentViewHolder extends RecyclerView.ViewHolder {
        public CommentViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class PaginationViewHolder extends RecyclerView.ViewHolder {
        final View vDivider;
        final TextView btnPagePrev;
        final LinearLayout layoutPageNumbers;
        final TextView btnPageNext;
        final TextView tvPaginationSummary;
        final TextView tvJumpPrefix;
        final EditText etJumpPage;
        final TextView tvJumpSuffix;
        final TextView btnJumpAction;

        public PaginationViewHolder(@NonNull View itemView) {
            super(itemView);
            vDivider = itemView.findViewById(R.id.v_drawer_pagination_divider);
            btnPagePrev = itemView.findViewById(R.id.btn_drawer_page_prev);
            layoutPageNumbers = itemView.findViewById(R.id.layout_drawer_page_numbers);
            btnPageNext = itemView.findViewById(R.id.btn_drawer_page_next);
            tvPaginationSummary = itemView.findViewById(R.id.tv_drawer_pagination_summary);
            tvJumpPrefix = itemView.findViewById(R.id.tv_drawer_jump_prefix);
            etJumpPage = itemView.findViewById(R.id.et_drawer_jump_page);
            tvJumpSuffix = itemView.findViewById(R.id.tv_drawer_jump_suffix);
            btnJumpAction = itemView.findViewById(R.id.btn_drawer_jump_action);
        }
    }
}
