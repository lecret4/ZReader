package io.github.lecret4.zreader.reader.engine;

import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LineHeightSpan;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.reader.data.ReaderBlock;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.FontFamily;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.coordinator.TranslationCoordinator;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ErrorWidget;
import io.github.lecret4.zreader.reader.ao3.node.Ao3Node;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ParagraphNode;
import io.github.lecret4.zreader.reader.ao3.node.Ao3TypographyStyler;
import io.github.lecret4.zreader.reader.ao3.node.Ao3ViewHolder;

import java.util.ArrayList;
import java.util.List;

/**
 * 纯文本渲染引擎 (PlainTextRenderEngine)
 * 作为阅读器渲染引擎的基类，负责非 AO3 作品的所有类型文本文件的纯文本原始内容渲染。
 * 采用段落吸附对齐的虚拟视图块 (ReaderBlock) 进行平铺分块与按需懒加载。
 * 接入 SettingManager 动态排版监听，实时刷新字体、字号、行距、段落间距与文字配色。
 */
public class PlainTextRenderEngine extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnItemClickListener {
        void onItemClick();
    }

    public interface OnChapterActionListener {
        void onItemClick();
        void onTranslateSelection(int chapterIndex, String selectedSnippet);
        void onRetryTranslation(@NonNull Ao3Node node);
    }

    public static final int MENU_ITEM_TRANSLATE = 1002;

    protected final List<ReaderBlock> blocks = new ArrayList<>();
    protected Document document;
    protected final OnChapterActionListener actionListener;
    protected SettingManager settingsManager;
    @NonNull
    protected SettingContext settingCtx = SettingContext.global();
    protected TranslationCoordinator translationCoordinator;
    protected RecyclerView attachedRecyclerView;

    public PlainTextRenderEngine(Document doc, List<ReaderBlock> blocks, OnChapterActionListener actionListener,
                                 SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.document = doc;
        if (blocks != null) {
            this.blocks.addAll(blocks);
        }
        this.actionListener = actionListener;
        this.settingsManager = settingsManager;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
    }

    public void setDocument(Document document) {
        this.document = document;
    }

    public Document getDocument() {
        return document;
    }

    public void setBlocks(List<ReaderBlock> newBlocks) {
        this.blocks.clear();
        if (newBlocks != null) {
            this.blocks.addAll(newBlocks);
        }
        notifyDataSetChanged();
    }

    public List<ReaderBlock> getBlocks() {
        return blocks;
    }

    public ReaderBlock getBlock(int position) {
        if (blocks != null && position >= 0 && position < blocks.size()) {
            return blocks.get(position);
        }
        return null;
    }

    public long getOffsetForPosition(int position) {
        if (position >= 0 && position < blocks.size()) {
            return blocks.get(position).getStartOffset();
        }
        return 0;
    }

    public long getEndOffsetForPosition(int position) {
        if (position >= 0 && position < blocks.size()) {
            return blocks.get(position).getEndOffset();
        }
        return 0;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.attachedRecyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        this.attachedRecyclerView = null;
    }

    public void setTranslationCoordinator(TranslationCoordinator coordinator) {
        this.translationCoordinator = coordinator;
    }

    public TranslationCoordinator getTranslationCoordinator() {
        return translationCoordinator;
    }

    public void setSettings(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.settingsManager = settingsManager;
        this.settingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        notifyDataSetChanged();
    }

    public SettingManager getSettingsManager() {
        return settingsManager;
    }

    @NonNull
    public SettingContext getSettingContext() {
        return settingCtx;
    }

    public void notifyNodeChanged(Ao3Node node) {
        if (node == null || attachedRecyclerView == null) return;
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()
                || attachedRecyclerView.isComputingLayout()
                || attachedRecyclerView.isInLayout()) {
            attachedRecyclerView.post(() -> notifyNodeChanged(node));
            return;
        }
        int chapterIndex = node.getChapterIndex();
        RecyclerView.ViewHolder vh = attachedRecyclerView.findViewHolderForAdapterPosition(chapterIndex);
        if (vh instanceof ChapterViewHolder && node instanceof Ao3ParagraphNode) {
            ((ChapterViewHolder) vh).updateSingleParagraph((Ao3ParagraphNode) node, settingsManager, settingCtx);
        }
    }

    public boolean hasAnyParagraphs(int chapterPosition) {
        if (translationCoordinator == null) return false;
        List<Ao3ParagraphNode> list = translationCoordinator.getChapterParagraphs(chapterPosition);
        if (list == null || list.isEmpty()) return false;
        for (Ao3ParagraphNode item : list) {
            if (!item.isBlankLine() && item.getTranslationStatus() != TranslationStatus.IDLE) {
                return true;
            }
        }
        return false;
    }

    public static class ParagraphSpacingSpan implements LineHeightSpan {
        private final int extraSpacingPx;

        public ParagraphSpacingSpan(int extraSpacingPx) {
            this.extraSpacingPx = extraSpacingPx;
        }

        public int getExtraSpacingPx() {
            return extraSpacingPx;
        }

        @Override
        public void chooseHeight(CharSequence text, int start, int end, int spanstartv, int v, Paint.FontMetricsInt fm) {
            if (end >= text.length() || (end > 0 && text.charAt(end - 1) == '\n')) {
                fm.bottom += extraSpacingPx;
                fm.descent += extraSpacingPx;
            }
        }
    }

    public static int getLeadingChapterTitleLength(CharSequence content, String title) {
        if (content == null || title == null) return 0;
        String cleanTitle = title.trim();
        if (cleanTitle.isEmpty()) return 0;

        String contentStr = content.toString();
        int start = 0;
        int len = content.length();
        while (start < len && (content.charAt(start) == ' ' || content.charAt(start) == '\t' || content.charAt(start) == '\r' || content.charAt(start) == '\n')) {
            start++;
        }
        if (contentStr.startsWith(cleanTitle, start)) {
            int after = start + cleanTitle.length();
            while (after < len && (content.charAt(after) == ' ' || content.charAt(after) == '\t' || content.charAt(after) == '\r')) {
                after++;
            }
            if (after < len && content.charAt(after) == '\n') {
                after++;
            }
            return after;
        }
        return 0;
    }

    public static CharSequence stripLeadingChapterTitle(CharSequence content, String title) {
        int prefixLen = getLeadingChapterTitleLength(content, title);
        if (prefixLen > 0 && content != null && prefixLen <= content.length()) {
            return content.subSequence(prefixLen, content.length());
        }
        return content;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_reader_chapter, parent, false);
        return new ChapterViewHolder(view, actionListener);
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder rawHolder, int position) {
        if (!(rawHolder instanceof ChapterViewHolder)) return;
        final ChapterViewHolder holder = (ChapterViewHolder) rawHolder;
        final ReaderBlock block = blocks.get(position);

        String title = block.getHeaderTitle();
        if (title != null && !title.trim().isEmpty()) {
            holder.tvTitle.setVisibility(View.VISIBLE);
            holder.tvTitle.setText(title);

            if (settingsManager != null) {
                FontFamily ff = settingsManager.get(SettingKey.FONT_FAMILY, FontFamily.class, settingCtx, FontFamily.SYSTEM);
                Typeface tf = ff != null ? ff.getTypeface() : Typeface.DEFAULT;
                holder.tvTitle.setTypeface(tf);
                float fontSize = settingsManager.get(SettingKey.FONT_SIZE, Float.class, settingCtx, 14.0f);
                holder.tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(28f, fontSize + 4f));
                int textColor = io.github.lecret4.zreader.theme.ReaderThemePalette.getTextColor(settingsManager, settingCtx);
                holder.tvTitle.setTextColor(textColor);
            }
        } else {
            holder.tvTitle.setVisibility(View.GONE);
        }

        int hMarginDp = 22;
        if (settingsManager != null) {
            hMarginDp = settingsManager.get(SettingKey.SCREEN_HORIZONTAL_MARGIN, Integer.class, settingCtx, 22);
        }
        int padH = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, hMarginDp, holder.itemView.getResources().getDisplayMetrics());
        int padTop = (title != null && !title.trim().isEmpty())
                ? (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 28, holder.itemView.getResources().getDisplayMetrics())
                : 0;
        int padBottom = block.isChapterEnd()
                ? (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 32, holder.itemView.getResources().getDisplayMetrics())
                : 0;
        holder.itemView.setPadding(padH, padTop, padH, padBottom);

        if (holder.dividerLineView != null && settingsManager != null) {
            io.github.lecret4.zreader.theme.ReaderThemePalette palette = io.github.lecret4.zreader.theme.ReaderThemePalette.get(settingsManager, settingCtx);
            holder.dividerLineView.setBackgroundColor(palette.carveDivider);
        }

        if (block.isChapterEnd() && position != getItemCount() - 1) {
            holder.dividerLayout.setVisibility(View.VISIBLE);
        } else {
            holder.dividerLayout.setVisibility(View.GONE);
        }

        boolean isBilingualMode = translationCoordinator != null &&
                translationCoordinator.isTranslationActive();

        CharSequence rawContent = block.getContent();
        CharSequence displayContent = (title != null && !title.trim().isEmpty())
                ? stripLeadingChapterTitle(rawContent, title)
                : rawContent;

        if (isBilingualMode) {
            holder.tvContent.setVisibility(View.GONE);
            holder.layoutParagraphs.setVisibility(View.VISIBLE);
            holder.bindParagraphs(block, position, settingsManager, settingCtx, actionListener, translationCoordinator, displayContent);
        } else {
            holder.layoutParagraphs.setVisibility(View.GONE);
            holder.layoutParagraphs.removeAllViews();
            holder.tvContent.setVisibility(View.VISIBLE);

            if (settingsManager != null) {
                FontFamily ff = settingsManager.get(SettingKey.FONT_FAMILY, FontFamily.class, settingCtx, FontFamily.SYSTEM);
                Typeface tf = ff != null ? ff.getTypeface() : Typeface.DEFAULT;
                holder.tvContent.setTypeface(tf);

                float fontSize = settingsManager.get(SettingKey.FONT_SIZE, Float.class, settingCtx, 14.0f);
                holder.tvContent.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
                holder.tvContent.setLineSpacing(0f, settingsManager.get(SettingKey.LINE_SPACING, Float.class, settingCtx, 1.5f));
                holder.tvContent.setLetterSpacing(settingsManager.get(SettingKey.LETTER_SPACING, Float.class, settingCtx, 0.0f));

                int textColor = io.github.lecret4.zreader.theme.ReaderThemePalette.getTextColor(settingsManager, settingCtx);
                holder.tvContent.setTextColor(textColor);
                Ao3ViewHolder.applyCleanTypography(holder.tvContent);

                int paraSpacing = settingsManager.get(SettingKey.PARAGRAPH_SPACING, Integer.class, settingCtx, 16);
                if (paraSpacing > 0 && displayContent != null && displayContent.length() > 0) {
                    int spacingPx = (int) TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_DIP,
                            paraSpacing,
                            holder.itemView.getResources().getDisplayMetrics()
                    );
                    SpannableString spannable = new SpannableString(displayContent);
                    spannable.setSpan(new ParagraphSpacingSpan(spacingPx), 0, spannable.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    holder.tvContent.setTextIsSelectable(false);
                    holder.tvContent.setText(spannable);
                } else {
                    holder.tvContent.setTextIsSelectable(false);
                    holder.tvContent.setText(displayContent);
                }
            } else {
                holder.tvContent.setTextIsSelectable(false);
                holder.tvContent.setText(displayContent);
            }

            holder.tvContent.post(() -> holder.tvContent.setTextIsSelectable(true));
            Ao3ViewHolder.setupTapAndSelection(holder.tvContent, actionListener, position);
        }
    }

    @Override
    public int getItemCount() {
        return blocks != null ? blocks.size() : 0;
    }

    public class ChapterViewHolder extends RecyclerView.ViewHolder {
        public TextView tvTitle;
        public TextView tvContent;
        public LinearLayout layoutParagraphs;
        public View dividerLayout;
        public View dividerLineView;
        public ChapterViewHolder(View itemView, final OnChapterActionListener listener) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tv_item_chapter_title);
            tvContent = itemView.findViewById(R.id.tv_item_chapter_content);
            layoutParagraphs = itemView.findViewById(R.id.layout_chapter_paragraphs);
            dividerLayout = itemView.findViewById(R.id.layout_chapter_divider);
            dividerLineView = itemView.findViewById(R.id.view_chapter_divider_line);

            if (tvContent != null) {
                Ao3ViewHolder.setupTapAndSelection(tvContent, listener);
            }

            View.OnClickListener clickHandler = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) {
                        listener.onItemClick();
                    }
                }
            };

            itemView.setOnClickListener(clickHandler);
            if (tvTitle != null) {
                tvTitle.setOnClickListener(clickHandler);
            }
        }

        public void bindParagraphs(ReaderBlock block, int blockPosition, SettingManager settingsManager,
                                  @Nullable SettingContext settingCtx,
                                  OnChapterActionListener listener, TranslationCoordinator coordinator) {
            bindParagraphs(block, blockPosition, settingsManager, settingCtx, listener, coordinator, block != null ? block.getContent() : null);
        }

        public void bindParagraphs(ReaderBlock block, int blockPosition, SettingManager settingsManager,
                                  @Nullable SettingContext settingCtx,
                                  OnChapterActionListener listener, TranslationCoordinator coordinator,
                                  CharSequence displayContent) {
            if (coordinator == null || layoutParagraphs == null) return;

            String contentStr = (displayContent != null) ? displayContent.toString() : "";
            List<Ao3ParagraphNode> paragraphs = coordinator.getOrInitChapterParagraphs(blockPosition, contentStr);
            if (paragraphs == null || paragraphs.isEmpty()) {
                layoutParagraphs.removeAllViews();
                return;
            }

            int targetCount = paragraphs.size();
            while (layoutParagraphs.getChildCount() < targetCount) {
                View pView = LayoutInflater.from(layoutParagraphs.getContext()).inflate(R.layout.item_reader_paragraph, layoutParagraphs, false);
                layoutParagraphs.addView(pView);
            }
            while (layoutParagraphs.getChildCount() > targetCount) {
                layoutParagraphs.removeViewAt(layoutParagraphs.getChildCount() - 1);
            }

            for (int i = 0; i < targetCount; i++) {
                View pView = layoutParagraphs.getChildAt(i);
                Ao3ParagraphNode pItem = paragraphs.get(i);
                bindSingleParagraph(pView, pItem, block, blockPosition, i, settingsManager, settingCtx, listener);
            }
        }

        private void bindSingleParagraph(View pView, Ao3ParagraphNode item, ReaderBlock block, int blockPosition,
                                         int paragraphIndex, SettingManager settings, @Nullable SettingContext settingCtx, OnChapterActionListener listener) {
            TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
            View layoutLoading = pView.findViewById(R.id.layout_paragraph_loading);
            ProgressBar pbLoading = pView.findViewById(R.id.pb_paragraph_loading);
            TextView tvTarget = pView.findViewById(R.id.tv_paragraph_target);

            if (settings != null) {
                FontFamily ff = settings.get(SettingKey.FONT_FAMILY, FontFamily.class, settingCtx, FontFamily.SYSTEM);
                Typeface tf = ff != null ? ff.getTypeface() : Typeface.DEFAULT;
                float fontSize = settings.get(SettingKey.FONT_SIZE, Float.class, settingCtx, 14.0f);
                float letterSpacing = settings.get(SettingKey.LETTER_SPACING, Float.class, settingCtx, 0.0f);
                float lineSpacing = settings.get(SettingKey.LINE_SPACING, Float.class, settingCtx, 1.5f);
                int textColor = io.github.lecret4.zreader.theme.ReaderThemePalette.getTextColor(settings, settingCtx);
                int paraSpacing = settings.get(SettingKey.PARAGRAPH_SPACING, Integer.class, settingCtx, 16);

                tvSource.setTypeface(tf);
                tvTarget.setTypeface(tf);
                tvSource.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
                tvTarget.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
                tvSource.setLineSpacing(0f, lineSpacing);
                tvTarget.setLineSpacing(0f, lineSpacing);
                tvSource.setLetterSpacing(letterSpacing);
                tvTarget.setLetterSpacing(letterSpacing);
                tvSource.setTextColor(textColor);
                tvTarget.setTextColor(textColor);
                Ao3ViewHolder.applyCleanTypography(tvSource);
                Ao3ViewHolder.applyCleanTypography(tvTarget);

                if (pbLoading != null) {
                    pbLoading.setIndeterminateTintList(ColorStateList.valueOf(textColor));
                }

                Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();
                int fontLineHeight = Math.max(1, fm.bottom - fm.top);
                int lineSpacingGapPx = Math.max(0, Math.round(fontLineHeight * (lineSpacing - 1.0f)));
                int paraSpacingPx = (int) TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        paraSpacing,
                        pView.getResources().getDisplayMetrics()
                );

                if (item.isBlankLine()) {
                    int blankLineHeight = Math.round(fontLineHeight * lineSpacing);
                    tvSource.setText("");
                    tvSource.setMinHeight(blankLineHeight);
                    tvSource.setTextIsSelectable(false);

                    layoutLoading.setVisibility(View.GONE);
                    tvTarget.setVisibility(View.GONE);

                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pView.getLayoutParams();
                    if (lp != null) {
                        lp.bottomMargin = 0;
                        pView.setLayoutParams(lp);
                    }

                    Ao3ViewHolder.setupTapAndSelection(pView, listener, blockPosition);
                    Ao3ViewHolder.setupTapAndSelection(tvSource, listener, blockPosition);
                    return;
                }

                tvSource.setMinHeight(0);

                ViewGroup.MarginLayoutParams targetLp = (ViewGroup.MarginLayoutParams) tvTarget.getLayoutParams();
                if (targetLp != null) {
                    targetLp.topMargin = lineSpacingGapPx;
                    tvTarget.setLayoutParams(targetLp);
                }

                ViewGroup.MarginLayoutParams loadingLp = (ViewGroup.MarginLayoutParams) layoutLoading.getLayoutParams();
                if (loadingLp != null) {
                    loadingLp.topMargin = lineSpacingGapPx;
                    layoutLoading.setLayoutParams(loadingLp);
                }

                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pView.getLayoutParams();
                if (lp != null) {
                    lp.bottomMargin = lineSpacingGapPx + paraSpacingPx;
                    pView.setLayoutParams(lp);
                }
            } else {
                if (item.isBlankLine()) {
                    int defaultHeight = (int) TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_SP,
                            20,
                            pView.getResources().getDisplayMetrics()
                    );
                    tvSource.setText("");
                    tvSource.setMinHeight(defaultHeight);
                    tvSource.setTextIsSelectable(false);

                    layoutLoading.setVisibility(View.GONE);
                    tvTarget.setVisibility(View.GONE);

                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pView.getLayoutParams();
                    if (lp != null) {
                        lp.bottomMargin = 0;
                        pView.setLayoutParams(lp);
                    }

                    Ao3ViewHolder.setupTapAndSelection(pView, listener, blockPosition);
                    Ao3ViewHolder.setupTapAndSelection(tvSource, listener, blockPosition);
                    return;
                }
                tvSource.setMinHeight(0);
            }

            tvSource.setText(item.getOriginalText());

            if (item.isTranslating()) {
                layoutLoading.setVisibility(View.VISIBLE);
                tvTarget.setVisibility(View.GONE);
            } else if (item.isTranslated()) {
                layoutLoading.setVisibility(View.GONE);
                tvTarget.setVisibility(View.VISIBLE);
                tvTarget.setText(item.getTranslationText());
            } else if (item.isError()) {
                tvTarget.setVisibility(View.GONE);
                Ao3TypographyStyler styler = Ao3TypographyStyler.from(pView, settingsManager, settingCtx);
                Ao3ErrorWidget.bindParagraphError((ViewGroup) layoutLoading, styler, item, listener);
            } else {
                layoutLoading.setVisibility(View.GONE);
                tvTarget.setVisibility(View.GONE);
            }

            Ao3ViewHolder.setupTapAndSelection(tvSource, listener, blockPosition);
            Ao3ViewHolder.setupTapAndSelection(tvTarget, listener, blockPosition);

            tvSource.post(() -> tvSource.setTextIsSelectable(true));
            tvTarget.post(() -> tvTarget.setTextIsSelectable(true));
        }

        public void updateSingleParagraph(Ao3ParagraphNode item, SettingManager settings, @Nullable SettingContext settingCtx) {
            if (layoutParagraphs == null || item == null) return;
            if (item.isBlankLine()) return;

            int pIndex = item.getNodeIndex();
            if (pIndex >= 0 && pIndex < layoutParagraphs.getChildCount()) {
                View pView = layoutParagraphs.getChildAt(pIndex);
                View layoutLoading = pView.findViewById(R.id.layout_paragraph_loading);
                TextView tvTarget = pView.findViewById(R.id.tv_paragraph_target);

                if (settings != null) {
                    TextView tvSource = pView.findViewById(R.id.tv_paragraph_source);
                    Paint.FontMetricsInt fm = tvSource.getPaint().getFontMetricsInt();
                    int fontLineHeight = Math.max(1, fm.bottom - fm.top);
                    float lineSpacing = settings.get(SettingKey.LINE_SPACING, Float.class, settingCtx, 1.5f);
                    int lineSpacingGapPx = Math.max(0, Math.round(fontLineHeight * (lineSpacing - 1.0f)));

                    ViewGroup.MarginLayoutParams targetLp = (ViewGroup.MarginLayoutParams) tvTarget.getLayoutParams();
                    if (targetLp != null && targetLp.topMargin != lineSpacingGapPx) {
                        targetLp.topMargin = lineSpacingGapPx;
                        tvTarget.setLayoutParams(targetLp);
                    }

                    ViewGroup.MarginLayoutParams loadingLp = (ViewGroup.MarginLayoutParams) layoutLoading.getLayoutParams();
                    if (loadingLp != null && loadingLp.topMargin != lineSpacingGapPx) {
                        loadingLp.topMargin = lineSpacingGapPx;
                        layoutLoading.setLayoutParams(loadingLp);
                    }
                }

                if (item.isTranslating()) {
                    layoutLoading.setVisibility(View.VISIBLE);
                    tvTarget.setVisibility(View.GONE);
                } else if (item.isTranslated()) {
                    layoutLoading.setVisibility(View.GONE);
                    tvTarget.setVisibility(View.VISIBLE);
                    tvTarget.setText(item.getTranslationText());
                } else if (item.isError()) {
                    tvTarget.setVisibility(View.GONE);
                    Ao3TypographyStyler styler = Ao3TypographyStyler.from(pView, settings, settingCtx);
                    Ao3ErrorWidget.bindParagraphError((ViewGroup) layoutLoading, styler, item, actionListener);
                } else {
                    layoutLoading.setVisibility(View.GONE);
                    tvTarget.setVisibility(View.GONE);
                }
            }
        }


    }
}
