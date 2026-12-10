package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkKudosManager;
import io.github.lecret4.zreader.ao3.model.Ao3Comment;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.reader.ao3.Ao3WorkModel;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.model.Language;
import io.github.lecret4.zreader.translation.model.Translatable;
import io.github.lecret4.zreader.translation.model.TranslationStatus;
import io.github.lecret4.zreader.util.AppServices;
import io.github.lecret4.zreader.util.SimpleStyleCodec;
import io.github.lecret4.zreader.util.TranslationUtils;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 章节末尾交互反馈节点 (Ao3ChapterFeedbackNode)
 * <p>
 * 位于每个章节的最后，不包含故事正文内容。
 * 视觉与交互 1:1 复刻方案 C 设计：
 * - 单行 3 枚小圆角方框按键（点赞 / 读评论 / 写评论），具备与全 App 一致的 [缩小反弹+描边] 触控反馈；
 * - 树状书卷脉络嵌套评论：带弧形 L 型引导线、作者强调色线、作者/层级/回复对象标签、右对齐本地化简洁时间；
 * - 二维段落级 SLOT 翻译管理（第 N 条评论的第 M 个段落），双语对照恒为逐段对照；
 * - 仅译文模式下严格限制轻触切换仅在命中实际文本字符区时触发。
 */
public class Ao3ChapterFeedbackNode extends Ao3Node {

    public enum CommentsLoadState {
        UNLOADED,
        LOADING,
        ERROR,
        LOADED
    }

    public interface FeedbackHost {
        void onRequestChapterComments(@NonNull Ao3ChapterFeedbackNode node, int page);
        void onRequestKudos(@NonNull Ao3ChapterFeedbackNode node);
        void onFeedbackCommentsUpdated(@NonNull Ao3ChapterFeedbackNode node);
        void onFeedbackLayoutChanged(@NonNull Ao3ChapterFeedbackNode node);
        void onOpenCommentsDrawer(@NonNull Ao3ChapterFeedbackNode node);
        void onRequestWriteComment(@NonNull Ao3ChapterFeedbackNode node);
    }

    private static final Pattern BR_PATTERN = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_CLOSE_PATTERN = Pattern.compile("</p\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_OPEN_PATTERN = Pattern.compile("<p\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern AM_PM_NO_SPACE_PATTERN = Pattern.compile("(\\d{1,2}:\\d{2})\\s*([AaPp][Mm])\\b");
    private static final Pattern TRAILING_TZ_TOKEN_PATTERN = Pattern.compile("\\s+([A-Za-z]{2,5})$");

    private static final Map<String, String> AO3_TIMEZONE_OFFSETS = new HashMap<>();
    static {
        AO3_TIMEZONE_OFFSETS.put("UTC", "+0000");
        AO3_TIMEZONE_OFFSETS.put("GMT", "+0000");
        AO3_TIMEZONE_OFFSETS.put("Z", "+0000");
        AO3_TIMEZONE_OFFSETS.put("EST", "-0500");
        AO3_TIMEZONE_OFFSETS.put("EDT", "-0400");
        AO3_TIMEZONE_OFFSETS.put("CST", "-0600");
        AO3_TIMEZONE_OFFSETS.put("CDT", "-0500");
        AO3_TIMEZONE_OFFSETS.put("MST", "-0700");
        AO3_TIMEZONE_OFFSETS.put("MDT", "-0600");
        AO3_TIMEZONE_OFFSETS.put("PST", "-0800");
        AO3_TIMEZONE_OFFSETS.put("PDT", "-0700");
        AO3_TIMEZONE_OFFSETS.put("BST", "+0100");
        AO3_TIMEZONE_OFFSETS.put("CET", "+0100");
        AO3_TIMEZONE_OFFSETS.put("CEST", "+0200");
        AO3_TIMEZONE_OFFSETS.put("JST", "+0900");
    }

    @Nullable
    private String ao3WorkId;
    private final int totalChapterCount;

    @NonNull
    private Data originalData;
    @Nullable
    private Data translationData;

    private boolean isExpanded = false;
    private CommentsLoadState commentsLoadState = CommentsLoadState.UNLOADED;
    private int requestedPage = 1;
    private long activeRequestToken = 0L;
    private long pageGeneration = 0L;
    @Nullable
    private Ao3CommentPageResult currentPageResult;
    @NonNull
    private List<Ao3Comment> flattenedComments = Collections.emptyList();
    @Nullable
    private UiText commentsErrorMessage;

    private final Set<String> showingOriginalCommentIds = new HashSet<>();

    @Nullable
    private transient FeedbackHost feedbackHost;

    public Ao3ChapterFeedbackNode(int chapterIndex,
                                  int nodeIndex,
                                  long charOffset,
                                  @Nullable String workId,
                                  @Nullable String ao3WorkId,
                                  int totalChapterCount) {
        super(Ao3NodeType.CHAPTER_FEEDBACK, charOffset, charOffset, chapterIndex, nodeIndex);
        if (workId != null && !workId.isEmpty()) {
            setWorkId(workId);
        }
        this.ao3WorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
        this.totalChapterCount = Math.max(1, totalChapterCount);
        this.originalData = new Data(Language.AUTO.getCode(), Collections.emptyList());
    }

    public void setFeedbackHost(@Nullable FeedbackHost host) {
        this.feedbackHost = host;
    }

    @Nullable
    public String getAo3WorkId() {
        return ao3WorkId;
    }

    public void setAo3WorkId(@Nullable String ao3WorkId) {
        this.ao3WorkId = (ao3WorkId != null && !ao3WorkId.trim().isEmpty()) ? ao3WorkId.trim() : null;
    }

    public int getTotalChapterCount() {
        return totalChapterCount;
    }

    public boolean isExpanded() {
        return isExpanded;
    }

    public CommentsLoadState getCommentsLoadState() {
        return commentsLoadState;
    }

    public int getRequestedPage() {
        return requestedPage;
    }

    @Nullable
    public Ao3CommentPageResult getCurrentPageResult() {
        return currentPageResult;
    }

    @NonNull
    public List<Ao3Comment> getFlattenedComments() {
        return flattenedComments;
    }

    public synchronized long beginCommentsLoading(int page) {
        this.requestedPage = Math.max(1, page);
        this.commentsLoadState = CommentsLoadState.LOADING;
        this.commentsErrorMessage = null;
        this.activeRequestToken++;
        return this.activeRequestToken;
    }

    public synchronized boolean isRequestTokenCurrent(long token) {
        return token == this.activeRequestToken;
    }

    public synchronized void setCommentsError(@Nullable UiText errorMessage) {
        this.commentsLoadState = CommentsLoadState.ERROR;
        this.commentsErrorMessage = (errorMessage != null)
                ? errorMessage
                : UiText.res(R.string.ao3_comments_error_desc);
    }

    public synchronized void setCommentsResult(@NonNull Ao3CommentPageResult result) {
        this.currentPageResult = result;
        this.requestedPage = Math.max(1, result.getCurrentPage());
        this.flattenedComments = result.getFlattenedList();
        this.commentsLoadState = CommentsLoadState.LOADED;
        this.commentsErrorMessage = null;

        List<CommentRow> rows = new ArrayList<>(this.flattenedComments.size());
        for (Ao3Comment comment : this.flattenedComments) {
            rows.add(new CommentRow(extractCommentParagraphStrings(comment)));
        }

        this.pageGeneration++;
        this.originalData = new Data(Language.AUTO.getCode(), rows);
        this.translationData = null;
        this.showingOriginalCommentIds.clear();
        setErrorInfo(null);
        setTranslationStatus(TranslationStatus.IDLE);
    }

    @Override
    public boolean isBodyNode() {
        return false;
    }

    @NonNull
    @Override
    public String getUnitId() {
        return "ao3_ch" + getChapterIndex() + "_fb_" + getNodeIndex()
                + "_p" + requestedPage + "_g" + pageGeneration;
    }

    @Nullable
    @Override
    public String getSettingPartKey() {
        return "comments";
    }

    @Override
    public CharSequence getText() {
        return "";
    }

    @NonNull
    @Override
    public Data getOriginalData() {
        return originalData;
    }

    @Nullable
    @Override
    public Data getTranslationData() {
        return translationData;
    }

    @Override
    public void setTranslationData(@Nullable Translatable data) {
        if (data == null) {
            this.translationData = null;
        } else if (data instanceof Data) {
            this.translationData = (Data) data;
        }
    }

    @Override
    public void resetShowingOriginal() {
        super.resetShowingOriginal();
        showingOriginalCommentIds.clear();
    }

    public boolean isShowingOriginalComment(@NonNull Ao3Comment comment, int slotIndex) {
        return showingOriginalCommentIds.contains(buildCommentToggleKey(comment, slotIndex));
    }

    public void toggleShowingOriginalComment(@NonNull Ao3Comment comment, int slotIndex) {
        String key = buildCommentToggleKey(comment, slotIndex);
        if (showingOriginalCommentIds.contains(key)) {
            showingOriginalCommentIds.remove(key);
        } else {
            showingOriginalCommentIds.add(key);
        }
    }

    private static String buildCommentToggleKey(@NonNull Ao3Comment comment, int slotIndex) {
        String cid = comment.getCommentId();
        return (cid != null && !cid.isEmpty()) ? cid : ("slot_" + slotIndex);
    }

    /**
     * 规范提取单条评论的段落纯文本列表（供 Data 2D SLOT 与 JVM 单元测试使用，与富文本段落一一对应）
     */
    @NonNull
    public static List<String> extractCommentParagraphStrings(@Nullable Ao3Comment comment) {
        List<String> out = new ArrayList<>();
        if (comment == null) return out;

        String html = comment.getContentHtml();
        if (html != null && !html.trim().isEmpty()) {
            List<CharSequence> parsed = Ao3WorkModel.parseBlockquoteParagraphList(html);
            for (CharSequence cs : parsed) {
                String line = cs != null ? cs.toString().trim() : "";
                if (!line.isEmpty()) {
                    out.add(line);
                }
            }
            if (!out.isEmpty()) {
                return out;
            }
            String normalized = P_CLOSE_PATTERN.matcher(html).replaceAll("\n");
            normalized = P_OPEN_PATTERN.matcher(normalized).replaceAll("");
            normalized = BR_PATTERN.matcher(normalized).replaceAll("\n");
            String cleaned = SimpleStyleCodec.normalizeHtmlFragment(normalized);
            splitLinesIntoList(cleaned, out);
            if (!out.isEmpty()) {
                return out;
            }
        }

        splitLinesIntoList(comment.getContentText(), out);
        return out;
    }

    @NonNull
    public static List<CharSequence> extractRichCommentParagraphs(@Nullable Ao3Comment comment) {
        List<String> canonical = extractCommentParagraphStrings(comment);
        List<CharSequence> out = new ArrayList<>(canonical.size());
        for (String p : canonical) {
            if (!SimpleStyleCodec.isVisiblyBlank(p)) {
                out.add(SimpleStyleCodec.toSpanned(p));
            }
        }
        return out;
    }

    private static void splitLinesIntoList(@Nullable String text, @NonNull List<String> out) {
        if (text == null || text.trim().isEmpty()) return;
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
    }

    /**
     * 将 AO3 评论时间转换为用户本地时区下的简洁易读格式（自动适配系统时区）
     */
    @NonNull
    public static UiText formatCommentTimestampText(@Nullable String rawDate) {
        return formatCommentTimestampText(rawDate, TimeZone.getDefault(), System.currentTimeMillis());
    }

    @NonNull
    public static UiText formatCommentTimestampText(@Nullable String rawDate,
                                                    @NonNull TimeZone targetTz,
                                                    long nowMs) {
        if (rawDate == null) return UiText.empty();
        String trimmed = rawDate.trim();
        if (trimmed.isEmpty()) return UiText.empty();

        ParsedTimestamp parsed = parseAo3Timestamp(trimmed);
        if (parsed == null) {
            return UiText.raw(trimmed);
        }

        Calendar targetCal = Calendar.getInstance(targetTz);
        targetCal.setTimeInMillis(parsed.epochMs);

        Calendar nowCal = Calendar.getInstance(targetTz);
        nowCal.setTimeInMillis(nowMs);

        if (!parsed.hasTimeOfDay) {
            boolean sameYear = targetCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR);
            SimpleDateFormat outFmt = new SimpleDateFormat(sameYear ? "MM-dd" : "yyyy-MM-dd", Locale.getDefault());
            outFmt.setTimeZone(targetTz);
            return UiText.raw(outFmt.format(new Date(parsed.epochMs)));
        }

        long diffMs = nowMs - parsed.epochMs;
        if (diffMs >= 0L) {
            if (diffMs < 60_000L) {
                return UiText.res(R.string.time_just_now);
            }
            if (diffMs < 3_600_000L) {
                int mins = (int) (diffMs / 60_000L);
                return UiText.plural(R.plurals.time_minutes_ago, mins, mins);
            }
            if (diffMs < 86_400_000L) {
                int hours = (int) (diffMs / 3_600_000L);
                return UiText.plural(R.plurals.time_hours_ago, hours, hours);
            }

            Calendar yesterdayCal = Calendar.getInstance(targetTz);
            yesterdayCal.setTimeInMillis(nowMs);
            yesterdayCal.add(Calendar.DAY_OF_YEAR, -1);
            boolean isYesterday = targetCal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR)
                    && targetCal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR);
            if (isYesterday) {
                SimpleDateFormat hmFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
                hmFmt.setTimeZone(targetTz);
                return UiText.res(R.string.time_yesterday_hm, hmFmt.format(new Date(parsed.epochMs)));
            }

            if (diffMs < 7L * 86_400_000L) {
                int days = (int) (diffMs / 86_400_000L);
                return UiText.plural(R.plurals.time_days_ago, days, days);
            }
        }

        boolean sameYear = targetCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR);
        SimpleDateFormat dateTimeFmt = new SimpleDateFormat(
                sameYear ? "MM-dd HH:mm" : "yyyy-MM-dd HH:mm",
                Locale.getDefault()
        );
        dateTimeFmt.setTimeZone(targetTz);
        return UiText.raw(dateTimeFmt.format(new Date(parsed.epochMs)));
    }

    private static final class ParsedTimestamp {
        final long epochMs;
        final boolean hasTimeOfDay;

        ParsedTimestamp(long epochMs, boolean hasTimeOfDay) {
            this.epochMs = epochMs;
            this.hasTimeOfDay = hasTimeOfDay;
        }
    }

    @Nullable
    private static ParsedTimestamp parseAo3Timestamp(@NonNull String input) {
        String normalized = input.replaceAll("\\s+", " ").trim();
        // 统一将 12:29PM 转换为 12:29 PM 以确保在各类 ICU/JDK 下解析一致
        Matcher amPmMatcher = AM_PM_NO_SPACE_PATTERN.matcher(normalized);
        if (amPmMatcher.find()) {
            normalized = amPmMatcher.replaceFirst(amPmMatcher.group(1) + " " + amPmMatcher.group(2).toUpperCase(Locale.ROOT));
        }

        // 将尾随缩写时区映射为明确的数字偏移，防止设备本地时区或 ICU 歧义（例如 CST 在美区与亚洲的差异）
        String withNumericTz = normalized;
        Matcher tzMatcher = TRAILING_TZ_TOKEN_PATTERN.matcher(normalized);
        if (tzMatcher.find()) {
            String tzToken = tzMatcher.group(1).toUpperCase(Locale.ROOT);
            String offset = AO3_TIMEZONE_OFFSETS.get(tzToken);
            if (offset != null) {
                withNumericTz = normalized.substring(0, tzMatcher.start()) + " " + offset;
            }
        }

        String[] timeFormats = {
                "EEE d MMM yyyy h:mm a Z",
                "EEE dd MMM yyyy hh:mm a Z",
                "EEE d MMM yyyy HH:mm Z",
                "d MMM yyyy h:mm a Z",
                "d MMM yyyy HH:mm Z",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm"
        };
        for (String pattern : timeFormats) {
            SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ENGLISH);
            sdf.setLenient(false);
            if (pattern.endsWith("'Z'")) {
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            } else if (!pattern.contains("Z")) {
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            }
            ParsePosition pos = new ParsePosition(0);
            Date d = sdf.parse(withNumericTz, pos);
            if (d != null && pos.getIndex() == withNumericTz.length()) {
                return new ParsedTimestamp(d.getTime(), true);
            }
        }

        String[] dateOnlyFormats = {
                "EEE d MMM yyyy",
                "d MMM yyyy",
                "yyyy-MM-dd"
        };
        for (String pattern : dateOnlyFormats) {
            SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ENGLISH);
            sdf.setLenient(false);
            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            ParsePosition pos = new ParsePosition(0);
            Date d = sdf.parse(normalized, pos);
            if (d != null && pos.getIndex() == normalized.length()) {
                return new ParsedTimestamp(d.getTime(), false);
            }
        }

        return null;
    }

    public boolean isStreamSplitEligible() {
        return isExpanded
                && commentsLoadState == CommentsLoadState.LOADED
                && currentPageResult != null
                && !currentPageResult.isCommentsDisabled()
                && !flattenedComments.isEmpty();
    }

    public static final class CommentSliceInfo {
        @NonNull
        public final ThreadEntry entry;
        public final boolean showThreadDivider;
        public final int padTopPx;
        public final int padBottomPx;

        CommentSliceInfo(@NonNull ThreadEntry entry, boolean showThreadDivider, int padTopPx, int padBottomPx) {
            this.entry = entry;
            this.showThreadDivider = showThreadDivider;
            this.padTopPx = padTopPx;
            this.padBottomPx = padBottomPx;
        }
    }

    public static final class FeedbackExpandedPlan {
        @NonNull
        public final List<CommentSliceInfo> commentSlices;
        public final boolean hasAnyErrorBanner;
        public final boolean showViewMore;
        public final int previewCount;
        public final int totalCommentsCount;
        public final int remainingCount;

        FeedbackExpandedPlan(@NonNull List<CommentSliceInfo> commentSlices,
                             boolean hasAnyErrorBanner,
                             boolean showViewMore,
                             int previewCount,
                             int totalCommentsCount,
                             int remainingCount) {
            this.commentSlices = commentSlices;
            this.hasAnyErrorBanner = hasAnyErrorBanner;
            this.showViewMore = showViewMore;
            this.previewCount = previewCount;
            this.totalCommentsCount = totalCommentsCount;
            this.remainingCount = remainingCount;
        }
    }

    @Nullable
    public FeedbackExpandedPlan buildExpandedPlan(@NonNull Ao3TypographyStyler styler,
                                                  boolean isTranslationActive) {
        if (!isStreamSplitEligible() || currentPageResult == null) {
            return null;
        }
        int maxChars = styler.commentPreviewMaxChars;
        List<Ao3Comment> previewComments = filterPreviewComments(flattenedComments, maxChars);
        int previewCount = previewComments.size();
        boolean commentsEnabled = isTranslationActive && styler.commentsEnabled;
        List<CommentRow> transRows = (commentsEnabled && translationData != null)
                ? translationData.rows
                : Collections.emptyList();

        List<CommentSliceInfo> slices = new ArrayList<>();
        boolean hasAnyErrorBanner = false;

        if (previewCount > 0) {
            List<List<ThreadEntry>> threads = buildThreadGroups(currentPageResult.getRootComments(), flattenedComments);
            int renderedThreadCount = 0;
            for (int tIdx = 0; tIdx < threads.size(); tIdx++) {
                List<ThreadEntry> threadItems = threads.get(tIdx);
                List<ThreadEntry> filteredEntries = new ArrayList<>();
                for (ThreadEntry entry : threadItems) {
                    if (entry.flatIndex < previewCount) {
                        filteredEntries.add(entry);
                    }
                }
                if (filteredEntries.isEmpty()) continue;

                boolean isFirstThread = (renderedThreadCount == 0);
                renderedThreadCount++;

                for (int eIdx = 0; eIdx < filteredEntries.size(); eIdx++) {
                    ThreadEntry entry = filteredEntries.get(eIdx);
                    boolean isFirstInThread = (eIdx == 0);
                    boolean isLastInThread = (eIdx == filteredEntries.size() - 1);
                    boolean showDiv = !isFirstThread && isFirstInThread;
                    int topPad = isFirstInThread ? (isFirstThread ? styler.dpToPx(8) : styler.dpToPx(20)) : 0;
                    int bottomPad = isLastInThread ? styler.dpToPx(20) : 0;
                    slices.add(new CommentSliceInfo(entry, showDiv, topPad, bottomPad));

                    CommentRow origRow = (entry.flatIndex < originalData.rows.size())
                            ? originalData.rows.get(entry.flatIndex)
                            : null;
                    CommentRow transRow = (entry.flatIndex < transRows.size())
                            ? transRows.get(entry.flatIndex)
                            : null;
                    if (commentsEnabled && isError() && hasUnresolvedParagraph(origRow, transRow)) {
                        hasAnyErrorBanner = true;
                    }
                }
            }
        }

        int totalCommentsCount = Math.max(currentPageResult.getTotalCommentsCount(), flattenedComments.size());
        int remainingCount = totalCommentsCount - previewCount;
        boolean showViewMore = remainingCount > 0 || currentPageResult.getTotalPages() > 1 || previewCount == 0;
        return new FeedbackExpandedPlan(slices, hasAnyErrorBanner, showViewMore, previewCount, totalCommentsCount, remainingCount);
    }

    public void bindActionBarSlice(@NonNull FeedbackViewHolder holder,
                                   @NonNull Ao3TypographyStyler styler,
                                   @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                   boolean isTranslationActive,
                                   boolean compactTopOnly) {
        holder.clearSpinners();
        int topGapPx = Math.max(styler.dpToPx(16), styler.calculateParagraphGapPx(null));
        int bottomGapPx = compactTopOnly ? styler.dpToPx(8) : styler.dpToPx(24);
        styler.setPaddingPx(holder.itemView, topGapPx, bottomGapPx);
        if (holder.itemView instanceof ViewGroup) {
            ((ViewGroup) holder.itemView).setClipChildren(false);
            ((ViewGroup) holder.itemView).setClipToPadding(false);
        }
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        View actionRow = holder.itemView.findViewById(R.id.feedback_action_row);
        if (actionRow != null) actionRow.setVisibility(View.VISIBLE);
        bindActionRow(holder, styler);
        if (compactTopOnly) {
            if (holder.layoutStreamRegion != null) {
                holder.layoutStreamRegion.setVisibility(View.GONE);
            }
        } else {
            bindCommentStream(holder, styler, listener, isTranslationActive);
        }
        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        }
    }

    public void bindStreamHeaderSlice(@NonNull FeedbackViewHolder holder,
                                      @NonNull Ao3TypographyStyler styler,
                                      @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        holder.clearSpinners();
        styler.setPaddingPx(holder.itemView, styler.dpToPx(4), styler.dpToPx(4));
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        View actionRow = holder.itemView.findViewById(R.id.feedback_action_row);
        if (actionRow != null) actionRow.setVisibility(View.GONE);

        if (holder.layoutStreamRegion != null) {
            holder.layoutStreamRegion.setVisibility(View.VISIBLE);
            if (holder.layoutStreamRegion.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) holder.layoutStreamRegion.getLayoutParams()).topMargin = styler.dpToPx(8);
            }
            ReaderThemePalette palette = styler.palette;
            if (holder.vStreamDivider != null) {
                holder.vStreamDivider.setVisibility(View.VISIBLE);
                holder.vStreamDivider.setBackgroundColor(palette.divider);
                Ao3ViewHolder.setupTapAndSelection(holder.vStreamDivider, listener);
            }
            View streamHeader = holder.itemView.findViewById(R.id.layout_feedback_stream_header);
            if (streamHeader != null) streamHeader.setVisibility(View.VISIBLE);
            bindStreamHeader(holder, styler, palette, listener);
            if (holder.layoutLoading != null) holder.layoutLoading.setVisibility(View.GONE);
            if (holder.layoutError != null) holder.layoutError.setVisibility(View.GONE);
            if (holder.layoutEmpty != null) holder.layoutEmpty.setVisibility(View.GONE);
            if (holder.layoutCommentTree != null) {
                holder.layoutCommentTree.removeAllViews();
                holder.layoutCommentTree.setVisibility(View.GONE);
            }
            if (holder.btnViewMore != null) holder.btnViewMore.setVisibility(View.GONE);
        }
    }

    public void bindSingleCommentSlice(@NonNull FeedbackViewHolder holder,
                                       @NonNull Ao3TypographyStyler styler,
                                       @NonNull CommentSliceInfo info,
                                       @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                       boolean isTranslationActive) {
        holder.clearSpinners();
        styler.setPaddingPx(holder.itemView, 0, 0);
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        View actionRow = holder.itemView.findViewById(R.id.feedback_action_row);
        if (actionRow != null) actionRow.setVisibility(View.GONE);
        if (holder.layoutStreamRegion == null) return;

        holder.layoutStreamRegion.setVisibility(View.VISIBLE);
        if (holder.layoutStreamRegion.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) holder.layoutStreamRegion.getLayoutParams()).topMargin = 0;
        }
        if (holder.vStreamDivider != null) holder.vStreamDivider.setVisibility(View.GONE);
        View streamHeader = holder.itemView.findViewById(R.id.layout_feedback_stream_header);
        if (streamHeader != null) streamHeader.setVisibility(View.GONE);
        if (holder.layoutLoading != null) holder.layoutLoading.setVisibility(View.GONE);
        if (holder.layoutError != null) holder.layoutError.setVisibility(View.GONE);
        if (holder.layoutEmpty != null) holder.layoutEmpty.setVisibility(View.GONE);
        if (holder.btnViewMore != null) holder.btnViewMore.setVisibility(View.GONE);

        if (holder.layoutCommentTree != null) {
            holder.layoutCommentTree.removeAllViews();
            holder.layoutCommentTree.setVisibility(View.VISIBLE);
            Context context = holder.itemView.getContext();
            ReaderThemePalette palette = styler.palette;

            if (info.showThreadDivider) {
                View divider = new View(context);
                divider.setBackgroundColor(palette.divider);
                Ao3ViewHolder.setupTapAndSelection(divider, listener);
                holder.layoutCommentTree.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, styler.dpToPx(1))));
            }

            boolean commentsEnabled = isTranslationActive && styler.commentsEnabled;
            boolean bilingual = styler.commentsBilingual;
            int retainedMask = styler.retainedStyleMask;
            List<CommentRow> transRows = (commentsEnabled && translationData != null)
                    ? translationData.rows
                    : Collections.emptyList();
            CommentRow origRow = (info.entry.flatIndex < originalData.rows.size())
                    ? originalData.rows.get(info.entry.flatIndex)
                    : null;
            CommentRow transRow = (info.entry.flatIndex < transRows.size())
                    ? transRows.get(info.entry.flatIndex)
                    : null;

            View nodeView = buildCommentNodeView(
                    context, holder, styler, info.entry, origRow, transRow,
                    commentsEnabled, bilingual, retainedMask, listener
            );
            nodeView.setPadding(
                    nodeView.getPaddingLeft(),
                    nodeView.getPaddingTop() + info.padTopPx,
                    nodeView.getPaddingRight(),
                    nodeView.getPaddingBottom() + info.padBottomPx
            );
            holder.layoutCommentTree.addView(nodeView);
        }

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        }
    }

    public void bindFooterSlice(@NonNull FeedbackViewHolder holder,
                                @NonNull Ao3TypographyStyler styler,
                                @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                boolean showErrorBanner,
                                @NonNull FeedbackExpandedPlan plan) {
        holder.clearSpinners();
        styler.setPaddingPx(holder.itemView, styler.dpToPx(4), styler.dpToPx(24));
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        View actionRow = holder.itemView.findViewById(R.id.feedback_action_row);
        if (actionRow != null) actionRow.setVisibility(View.GONE);
        if (holder.layoutStreamRegion == null) return;

        holder.layoutStreamRegion.setVisibility(View.VISIBLE);
        if (holder.layoutStreamRegion.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) holder.layoutStreamRegion.getLayoutParams()).topMargin = 0;
        }
        if (holder.vStreamDivider != null) holder.vStreamDivider.setVisibility(View.GONE);
        View streamHeader = holder.itemView.findViewById(R.id.layout_feedback_stream_header);
        if (streamHeader != null) streamHeader.setVisibility(View.GONE);
        if (holder.layoutLoading != null) holder.layoutLoading.setVisibility(View.GONE);
        if (holder.layoutError != null) holder.layoutError.setVisibility(View.GONE);
        if (holder.layoutEmpty != null) holder.layoutEmpty.setVisibility(View.GONE);

        Context context = holder.itemView.getContext();
        ReaderThemePalette palette = styler.palette;

        if (holder.layoutCommentTree != null) {
            holder.layoutCommentTree.removeAllViews();
            if (showErrorBanner) {
                holder.layoutCommentTree.setVisibility(View.VISIBLE);
                TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, this, listener);
                LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                errLp.topMargin = styler.dpToPx(8);
                errorTv.setLayoutParams(errLp);
                holder.layoutCommentTree.addView(errorTv);
            } else {
                holder.layoutCommentTree.setVisibility(View.GONE);
            }
        }

        if (holder.btnViewMore != null) {
            if (plan.showViewMore) {
                holder.btnViewMore.setVisibility(View.VISIBLE);
                resetPressState(holder.btnViewMore);
                holder.btnViewMore.setBackground(buildRoundedRectBg(palette.surfaceBg, palette.divider, 6, 1, styler.density));

                if (holder.tvViewMoreLabel != null) {
                    styler.applyTypeface(holder.tvViewMoreLabel, Typeface.NORMAL);
                    holder.tvViewMoreLabel.setLetterSpacing(styler.letterSpacing);
                    holder.tvViewMoreLabel.setTextColor(palette.textHeavy);
                    int countToShow = (plan.remainingCount > 0) ? plan.remainingCount : plan.totalCommentsCount;
                    holder.tvViewMoreLabel.setText(holder.tvViewMoreLabel.getContext().getResources().getQuantityString(
                            R.plurals.ao3_comments_view_more, countToShow, countToShow));
                }

                attachBounceStrokeEffect(
                        holder.btnViewMore, palette.surfaceBg, palette.divider,
                        palette.accentPrimary, 6, styler.density,
                        v -> {
                            if (feedbackHost != null) {
                                feedbackHost.onOpenCommentsDrawer(this);
                            }
                        }
                );
            } else {
                holder.btnViewMore.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onBindViewHolder(Ao3ViewHolder rawHolder,
                                 @NonNull Ao3TypographyStyler styler,
                                 @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                 boolean hasNextBodyNode,
                                 boolean isTranslationActive) {
        if (!(rawHolder instanceof FeedbackViewHolder)) return;
        FeedbackViewHolder holder = (FeedbackViewHolder) rawHolder;
        holder.clearSpinners();

        int topGapPx = Math.max(styler.dpToPx(16), styler.calculateParagraphGapPx(null));
        int bottomGapPx = styler.dpToPx(24);
        styler.setPaddingPx(holder.itemView, topGapPx, bottomGapPx);

        if (holder.itemView instanceof ViewGroup) {
            ((ViewGroup) holder.itemView).setClipChildren(false);
            ((ViewGroup) holder.itemView).setClipToPadding(false);
        }
        Ao3ViewHolder.setupTapAndSelection(holder.itemView, listener);

        bindActionRow(holder, styler);
        bindCommentStream(holder, styler, listener, isTranslationActive);

        if (holder.hasActiveSpinners()) {
            holder.startSpinners();
        }
    }

    private void bindActionRow(@NonNull FeedbackViewHolder holder, @NonNull Ao3TypographyStyler styler) {
        bindKudosButton(holder, styler);
        bindReadCommentsButton(holder, styler);
        bindWriteCommentButton(holder, styler);
    }

    private void bindKudosButton(@NonNull FeedbackViewHolder holder, @NonNull Ao3TypographyStyler styler) {
        if (holder.btnKudos == null) return;
        resetPressState(holder.btnKudos);
        ReaderThemePalette palette = styler.palette;
        String kudosWorkId = resolveEffectiveWorkId();
        Ao3WorkKudosManager kudosManager = Ao3WorkKudosManager.getInstance(holder.itemView.getContext());
        boolean kudoed = kudosWorkId != null && kudosManager.isKudoed(kudosWorkId);
        boolean loading = kudosWorkId != null && kudosManager.isLoading(kudosWorkId);

        int bgColor = kudoed ? palette.accentSubtle : palette.surfaceBg;
        int strokeColor = kudoed ? palette.accentPrimary : palette.divider;
        int fgColor = kudoed ? palette.accentPrimary : (loading ? palette.textSub : palette.textHeavy);

        holder.btnKudos.setBackground(buildRoundedRectBg(bgColor, strokeColor, 6, 1, styler.density));
        holder.btnKudos.setEnabled(!loading);

        if (holder.tvKudosLabel != null) {
            styler.applyTypeface(holder.tvKudosLabel, kudoed ? Typeface.BOLD : Typeface.NORMAL);
            holder.tvKudosLabel.setLetterSpacing(styler.letterSpacing);
            holder.tvKudosLabel.setTextColor(fgColor);
            holder.tvKudosLabel.setText(loading
                    ? R.string.ao3_kudos_submitting
                    : (kudoed ? R.string.ao3_kudos_done : R.string.ao3_chapter_kudos_btn));
        }

        if (loading) {
            if (holder.ivKudosIcon != null) holder.ivKudosIcon.setVisibility(View.GONE);
            if (holder.svKudosLoading != null) {
                holder.svKudosLoading.setVisibility(View.VISIBLE);
                int spinPx = styler.dpToPx(14);
                holder.svKudosLoading.setSpinnerDrawable(new Ao3Spinner.Drawable(palette.accentWarm, spinPx));
                holder.registerSpinner(holder.svKudosLoading.getSpinnerDrawable(), holder.svKudosLoading);
            }
        } else {
            if (holder.svKudosLoading != null) holder.svKudosLoading.setVisibility(View.GONE);
            if (holder.ivKudosIcon != null) {
                holder.ivKudosIcon.setVisibility(View.VISIBLE);
                holder.ivKudosIcon.setColorFilter(fgColor);
            }
        }

        if (!loading && !kudoed) {
            attachBounceStrokeEffect(holder.btnKudos, bgColor, strokeColor, palette.accentPrimary, 6, styler.density, v -> {
                if (feedbackHost == null) return;
                String activeId = resolveEffectiveWorkId();
                Ao3WorkKudosManager activeKudosManager = Ao3WorkKudosManager.getInstance(v.getContext());
                if (activeId != null && (activeKudosManager.isLoading(activeId)
                        || activeKudosManager.isKudoed(activeId))) {
                    return;
                }
                feedbackHost.onRequestKudos(this);
            });
        } else {
            holder.btnKudos.setOnTouchListener(null);
            holder.btnKudos.setOnClickListener(v -> {});
        }
    }

    private void bindReadCommentsButton(@NonNull FeedbackViewHolder holder, @NonNull Ao3TypographyStyler styler) {
        if (holder.btnReadComments == null) return;
        resetPressState(holder.btnReadComments);
        ReaderThemePalette palette = styler.palette;

        int bgColor = isExpanded ? palette.accentSubtle : palette.surfaceBg;
        int strokeColor = isExpanded ? palette.accentPrimary : palette.divider;
        int fgColor = isExpanded ? palette.accentPrimary : palette.textHeavy;

        holder.btnReadComments.setBackground(buildRoundedRectBg(bgColor, strokeColor, 6, 1, styler.density));

        if (holder.ivCommentsIcon != null) {
            holder.ivCommentsIcon.setColorFilter(fgColor);
        }
        if (holder.tvCommentsLabel != null) {
            styler.applyTypeface(holder.tvCommentsLabel, isExpanded ? Typeface.BOLD : Typeface.NORMAL);
            holder.tvCommentsLabel.setLetterSpacing(styler.letterSpacing);
            holder.tvCommentsLabel.setTextColor(fgColor);
            holder.tvCommentsLabel.setText(R.string.ao3_chapter_read_comments_btn);
        }
        if (holder.ivCommentsChevron != null) {
            holder.ivCommentsChevron.setColorFilter(fgColor);
            holder.ivCommentsChevron.setRotation(isExpanded ? 180f : 0f);
        }

        attachBounceStrokeEffect(holder.btnReadComments, bgColor, strokeColor, palette.accentPrimary, 6, styler.density, v -> toggleCommentsPanel());
    }

    private void bindWriteCommentButton(@NonNull FeedbackViewHolder holder, @NonNull Ao3TypographyStyler styler) {
        if (holder.btnWriteComment == null) return;
        resetPressState(holder.btnWriteComment);
        ReaderThemePalette palette = styler.palette;

        int bgColor = palette.surfaceBg;
        int strokeColor = palette.divider;
        int fgColor = palette.textHeavy;

        holder.btnWriteComment.setBackground(buildRoundedRectBg(bgColor, strokeColor, 6, 1, styler.density));

        if (holder.ivWriteIcon != null) {
            holder.ivWriteIcon.setColorFilter(fgColor);
        }
        if (holder.tvWriteLabel != null) {
            styler.applyTypeface(holder.tvWriteLabel, Typeface.NORMAL);
            holder.tvWriteLabel.setLetterSpacing(styler.letterSpacing);
            holder.tvWriteLabel.setTextColor(fgColor);
            holder.tvWriteLabel.setText(R.string.ao3_chapter_write_comment_btn);
        }

        attachBounceStrokeEffect(holder.btnWriteComment, bgColor, strokeColor, palette.accentPrimary, 6, styler.density, v -> {
            if (feedbackHost != null) {
                feedbackHost.onRequestWriteComment(this);
            }
        });
    }

    private void toggleCommentsPanel() {
        isExpanded = !isExpanded;
        if (isExpanded) {
            if (commentsLoadState == CommentsLoadState.UNLOADED || commentsLoadState == CommentsLoadState.ERROR) {
                requestPage(requestedPage);
                return;
            }
            if (commentsLoadState == CommentsLoadState.LOADED && feedbackHost != null) {
                feedbackHost.onFeedbackCommentsUpdated(this);
                return;
            }
        }
        if (feedbackHost != null) {
            feedbackHost.onFeedbackLayoutChanged(this);
        }
    }

    public void requestPage(int targetPage) {
        int clamped = Math.max(1, targetPage);
        this.isExpanded = true;
        if (feedbackHost != null) {
            feedbackHost.onRequestChapterComments(this, clamped);
        } else {
            beginCommentsLoading(clamped);
        }
    }

    @Nullable
    private String resolveEffectiveWorkId() {
        if (ao3WorkId != null && !ao3WorkId.isEmpty()) {
            return ao3WorkId;
        }
        return null;
    }

    private void bindCommentStream(@NonNull FeedbackViewHolder holder,
                                   @NonNull Ao3TypographyStyler styler,
                                   @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                   boolean isTranslationActive) {
        if (holder.layoutStreamRegion == null) return;
        if (!isExpanded) {
            holder.layoutStreamRegion.setVisibility(View.GONE);
            return;
        }

        holder.layoutStreamRegion.setVisibility(View.VISIBLE);
        if (holder.layoutStreamRegion.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) holder.layoutStreamRegion.getLayoutParams()).topMargin = styler.dpToPx(22);
        }
        Ao3ViewHolder.setupTapAndSelection(holder.layoutStreamRegion, listener);
        ReaderThemePalette palette = styler.palette;

        if (holder.vStreamDivider != null) {
            holder.vStreamDivider.setVisibility(View.VISIBLE);
            holder.vStreamDivider.setBackgroundColor(palette.divider);
            Ao3ViewHolder.setupTapAndSelection(holder.vStreamDivider, listener);
        }
        View streamHeader = holder.itemView.findViewById(R.id.layout_feedback_stream_header);
        if (streamHeader != null) streamHeader.setVisibility(View.VISIBLE);
        bindStreamHeader(holder, styler, palette, listener);

        if (holder.layoutLoading != null) holder.layoutLoading.setVisibility(View.GONE);
        if (holder.layoutError != null) holder.layoutError.setVisibility(View.GONE);
        if (holder.layoutEmpty != null) holder.layoutEmpty.setVisibility(View.GONE);
        if (holder.layoutCommentTree != null) {
            holder.layoutCommentTree.removeAllViews();
            holder.layoutCommentTree.setVisibility(View.GONE);
            Ao3ViewHolder.setupTapAndSelection(holder.layoutCommentTree, listener);
        }
        if (holder.btnViewMore != null) holder.btnViewMore.setVisibility(View.GONE);

        if (commentsLoadState == CommentsLoadState.LOADING) {
            bindLoadingState(holder, styler, palette);
        } else if (commentsLoadState == CommentsLoadState.ERROR) {
            bindErrorState(holder, styler, palette);
        } else if (commentsLoadState == CommentsLoadState.LOADED) {
            bindLoadedComments(holder, styler, palette, listener, isTranslationActive);
        }
    }

    private void bindStreamHeader(@NonNull FeedbackViewHolder holder,
                                  @NonNull Ao3TypographyStyler styler,
                                  @NonNull ReaderThemePalette palette,
                                  @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        if (holder.tvStreamTitle != null) {
            styler.applyTypeface(holder.tvStreamTitle, Typeface.BOLD);
            holder.tvStreamTitle.setLetterSpacing(styler.letterSpacing);
            holder.tvStreamTitle.setTextColor(palette.textSub);
            Ao3ViewHolder.setupTapAndSelection(holder.tvStreamTitle, listener);

            Context ctx = holder.tvStreamTitle.getContext();
            String title;
            if (commentsLoadState == CommentsLoadState.LOADING) {
                title = ctx.getString(R.string.ao3_comments_stream_title);
            } else if (commentsLoadState == CommentsLoadState.ERROR) {
                title = ctx.getString(R.string.ao3_comments_stream_error);
            } else if (commentsLoadState == CommentsLoadState.LOADED && currentPageResult != null) {
                if (currentPageResult.isCommentsDisabled()) {
                    title = ctx.getString(R.string.ao3_comments_stream_disabled);
                } else if (flattenedComments.isEmpty() && currentPageResult.getTotalCommentsCount() == 0) {
                    title = ctx.getString(R.string.ao3_comments_stream_empty);
                } else {
                    int displayTotal = Math.max(currentPageResult.getTotalCommentsCount(), flattenedComments.size());
                    title = ctx.getString(R.string.ao3_comments_stream_count_format, displayTotal);
                }
            } else {
                title = ctx.getString(R.string.ao3_comments_stream_title);
            }
            holder.tvStreamTitle.setText(title);
        }

        if (holder.tvStreamPageTag != null) {
            holder.tvStreamPageTag.setVisibility(View.GONE);
        }

        if (holder.tvStreamCollapse != null) {
            resetPressState(holder.tvStreamCollapse);
            styler.applyTypeface(holder.tvStreamCollapse, Typeface.NORMAL);
            holder.tvStreamCollapse.setTextColor(palette.textSub);
            TouchEffectHelper.attach(holder.tvStreamCollapse, TouchEffectHelper.SCALE_BUTTON, v -> {
                isExpanded = false;
                if (feedbackHost != null) {
                    feedbackHost.onFeedbackLayoutChanged(this);
                }
            });
        }
    }

    private void bindLoadingState(@NonNull FeedbackViewHolder holder,
                                  @NonNull Ao3TypographyStyler styler,
                                  @NonNull ReaderThemePalette palette) {
        if (holder.layoutLoading == null) return;
        holder.layoutLoading.setVisibility(View.VISIBLE);

        if (holder.svCommentsLoading != null) {
            int spinPx = styler.dpToPx(14);
            holder.svCommentsLoading.setSpinnerDrawable(new Ao3Spinner.Drawable(palette.accentWarm, spinPx));
            holder.registerSpinner(holder.svCommentsLoading.getSpinnerDrawable(), holder.svCommentsLoading);
        }
        if (holder.tvLoadingHint != null) {
            styler.applyTypeface(holder.tvLoadingHint, Typeface.NORMAL);
            holder.tvLoadingHint.setLetterSpacing(styler.letterSpacing);
            holder.tvLoadingHint.setTextColor(palette.textSub);
        }

        int skelColor = (palette.surfaceBg & 0x00FFFFFF) | 0xB3000000;
        if (holder.vSkeleton1 != null) holder.vSkeleton1.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeleton2 != null) holder.vSkeleton2.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeleton3 != null) holder.vSkeleton3.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeletonTime1 != null) holder.vSkeletonTime1.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeletonReplyBar != null) holder.vSkeletonReplyBar.setBackgroundColor(palette.divider);
        if (holder.vSkeletonReplyName != null) holder.vSkeletonReplyName.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeletonReplyTime != null) holder.vSkeletonReplyTime.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
        if (holder.vSkeletonReplyLine != null) holder.vSkeletonReplyLine.setBackground(buildRoundedRectBg(skelColor, 0, 4, 0, styler.density));
    }

    private void bindErrorState(@NonNull FeedbackViewHolder holder,
                                @NonNull Ao3TypographyStyler styler,
                                @NonNull ReaderThemePalette palette) {
        if (holder.layoutError == null) return;
        holder.layoutError.setVisibility(View.VISIBLE);

        if (holder.ivErrorIcon != null) {
            holder.ivErrorIcon.setColorFilter(palette.errorInfo);
        }
        if (holder.tvErrorTitle != null) {
            styler.applyTypeface(holder.tvErrorTitle, Typeface.BOLD);
            holder.tvErrorTitle.setLetterSpacing(styler.letterSpacing);
            holder.tvErrorTitle.setTextColor(palette.textHeavy);
        }
        if (holder.tvErrorMsg != null) {
            styler.applyTypeface(holder.tvErrorMsg, Typeface.NORMAL);
            holder.tvErrorMsg.setLetterSpacing(styler.letterSpacing);
            holder.tvErrorMsg.setTextColor(palette.textSub);
            holder.tvErrorMsg.setText((commentsErrorMessage != null
                    ? commentsErrorMessage
                    : UiText.res(R.string.ao3_comments_error_desc)).resolve(holder.tvErrorMsg.getContext()));
        }
        if (holder.btnErrorRetry != null) {
            resetPressState(holder.btnErrorRetry);
            styler.applyTypeface(holder.btnErrorRetry, Typeface.NORMAL);
            holder.btnErrorRetry.setTextColor(palette.textHeavy);
            holder.btnErrorRetry.setBackground(buildRoundedRectBg(Color.TRANSPARENT, palette.divider, 999, 1, styler.density));
            attachBounceStrokeEffect(holder.btnErrorRetry, Color.TRANSPARENT, palette.divider, palette.accentPrimary, 999, styler.density, v -> requestPage(requestedPage));
        }
    }

    private void bindLoadedComments(@NonNull FeedbackViewHolder holder,
                                    @NonNull Ao3TypographyStyler styler,
                                    @NonNull ReaderThemePalette palette,
                                    @Nullable PlainTextRenderEngine.OnChapterActionListener listener,
                                    boolean isTranslationActive) {
        if (currentPageResult == null) return;

        if (currentPageResult.isCommentsDisabled()) {
            Context ctx = holder.itemView.getContext();
            showEmptyCard(holder, styler, palette,
                    ctx.getString(R.string.ao3_comments_disabled_title),
                    ctx.getString(R.string.ao3_comments_disabled_desc));
            return;
        }

        if (flattenedComments.isEmpty()) {
            Context ctx = holder.itemView.getContext();
            showEmptyCard(holder, styler, palette,
                    ctx.getString(R.string.ao3_comments_empty_title),
                    ctx.getString(R.string.ao3_comments_empty_desc));
            return;
        }

        int maxChars = styler.commentPreviewMaxChars;
        List<Ao3Comment> previewComments = filterPreviewComments(flattenedComments, maxChars);
        int previewCount = previewComments.size();

        Context context = holder.itemView.getContext();
        if (holder.layoutCommentTree != null) {
            if (previewCount > 0) {
                holder.layoutCommentTree.setVisibility(View.VISIBLE);

                boolean commentsEnabled = isTranslationActive && styler.commentsEnabled;
                boolean bilingual = styler.commentsBilingual;
                int retainedMask = styler.retainedStyleMask;
                List<CommentRow> transRows = (commentsEnabled && translationData != null)
                        ? translationData.rows
                        : Collections.emptyList();

                List<List<ThreadEntry>> threads = buildThreadGroups(currentPageResult.getRootComments(), flattenedComments);
                boolean hasAnyErrorBanner = false;
                int renderedThreadCount = 0;

                for (int tIdx = 0; tIdx < threads.size(); tIdx++) {
                    List<ThreadEntry> threadItems = threads.get(tIdx);
                    List<ThreadEntry> filteredEntries = new ArrayList<>();
                    for (ThreadEntry entry : threadItems) {
                        if (entry.flatIndex < previewCount) {
                            filteredEntries.add(entry);
                        }
                    }
                    if (filteredEntries.isEmpty()) {
                        continue;
                    }

                    LinearLayout threadView = new LinearLayout(context);
                    threadView.setOrientation(LinearLayout.VERTICAL);
                    threadView.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    Ao3ViewHolder.setupTapAndSelection(threadView, listener);

                    if (renderedThreadCount > 0) {
                        View divider = new View(context);
                        divider.setBackgroundColor(palette.divider);
                        Ao3ViewHolder.setupTapAndSelection(divider, listener);
                        threadView.addView(divider, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, styler.dpToPx(1))));
                    }
                    renderedThreadCount++;

                    LinearLayout threadInner = new LinearLayout(context);
                    threadInner.setOrientation(LinearLayout.VERTICAL);
                    int padTop = (renderedThreadCount == 1) ? styler.dpToPx(8) : styler.dpToPx(20);
                    int padBottom = styler.dpToPx(20);
                    threadInner.setPadding(0, padTop, 0, padBottom);
                    Ao3ViewHolder.setupTapAndSelection(threadInner, listener);

                    for (ThreadEntry entry : filteredEntries) {
                        CommentRow origRow = (entry.flatIndex < originalData.rows.size())
                                ? originalData.rows.get(entry.flatIndex)
                                : null;
                        CommentRow transRow = (entry.flatIndex < transRows.size())
                                ? transRows.get(entry.flatIndex)
                                : null;

                        View nodeView = buildCommentNodeView(
                                context, holder, styler, entry, origRow, transRow,
                                commentsEnabled, bilingual, retainedMask, listener
                        );
                        threadInner.addView(nodeView);

                        if (commentsEnabled && isError() && hasUnresolvedParagraph(origRow, transRow)) {
                            hasAnyErrorBanner = true;
                        }
                    }

                    threadView.addView(threadInner);
                    holder.layoutCommentTree.addView(threadView);
                }

                if (hasAnyErrorBanner) {
                    TextView errorTv = Ao3ErrorWidget.createErrorLineView(context, styler, this, listener);
                    LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    errLp.topMargin = styler.dpToPx(8);
                    errorTv.setLayoutParams(errLp);
                    holder.layoutCommentTree.addView(errorTv);
                }
            } else {
                holder.layoutCommentTree.setVisibility(View.GONE);
            }
        }

        int totalCommentsCount = Math.max(currentPageResult.getTotalCommentsCount(), flattenedComments.size());
        int remainingCount = totalCommentsCount - previewCount;

        if (holder.btnViewMore != null) {
            if (remainingCount > 0 || currentPageResult.getTotalPages() > 1 || previewCount == 0) {
                holder.btnViewMore.setVisibility(View.VISIBLE);
                resetPressState(holder.btnViewMore);
                holder.btnViewMore.setBackground(buildRoundedRectBg(palette.surfaceBg, palette.divider, 6, 1, styler.density));

                if (holder.tvViewMoreLabel != null) {
                    styler.applyTypeface(holder.tvViewMoreLabel, Typeface.NORMAL);
                    holder.tvViewMoreLabel.setLetterSpacing(styler.letterSpacing);
                    holder.tvViewMoreLabel.setTextColor(palette.textHeavy);
                    int countToShow = (remainingCount > 0) ? remainingCount : totalCommentsCount;
                    holder.tvViewMoreLabel.setText(holder.tvViewMoreLabel.getContext().getResources().getQuantityString(
                            R.plurals.ao3_comments_view_more, countToShow, countToShow));
                }

                attachBounceStrokeEffect(
                        holder.btnViewMore, palette.surfaceBg, palette.divider,
                        palette.accentPrimary, 6, styler.density,
                        v -> {
                            if (feedbackHost != null) {
                                feedbackHost.onOpenCommentsDrawer(this);
                            }
                        }
                );
            } else {
                holder.btnViewMore.setVisibility(View.GONE);
            }
        }
    }

    /**
     * 根据设置项的字符数上限，对评论列表进行内联预览截断
     * 1. 若 maxChars <= 0：返回空列表；
     * 2. 若首条评论字数超过 maxChars * 3：返回空列表（熔断，防止万字长评撑爆内联区域）；
     * 3. 否则首条评论保底展示；后续评论在累计总字数不超过 maxChars 时依次加入。
     */
    @NonNull
    public static List<Ao3Comment> filterPreviewComments(
            @Nullable List<Ao3Comment> allFlattened,
            int maxChars) {
        if (allFlattened == null || allFlattened.isEmpty() || maxChars <= 0) {
            return Collections.emptyList();
        }
        List<Ao3Comment> preview = new ArrayList<>();
        int accumulatedChars = 0;

        for (int i = 0; i < allFlattened.size(); i++) {
            Ao3Comment comment = allFlattened.get(i);
            int commentLen = getCommentCharLength(comment);
            if (i == 0) {
                if (commentLen > maxChars * 3) {
                    return Collections.emptyList();
                }
                preview.add(comment);
                accumulatedChars += commentLen;
                if (accumulatedChars >= maxChars) {
                    break;
                }
            } else {
                if (accumulatedChars + commentLen > maxChars) {
                    break;
                }
                preview.add(comment);
                accumulatedChars += commentLen;
            }
        }
        return preview;
    }

    /**
     * 计算单条评论所有段落纯文本字符长度总和
     */
    public static int getCommentCharLength(@Nullable Ao3Comment comment) {
        if (comment == null) return 0;
        List<String> paragraphs = extractCommentParagraphStrings(comment);
        if (paragraphs.isEmpty()) return 0;
        int len = 0;
        for (String p : paragraphs) {
            if (p != null) len += SimpleStyleCodec.stripAllStyleTags(p).length();
        }
        return len;
    }

    private void showEmptyCard(@NonNull FeedbackViewHolder holder,
                               @NonNull Ao3TypographyStyler styler,
                               @NonNull ReaderThemePalette palette,
                               @NonNull String title,
                               @NonNull String desc) {
        if (holder.layoutEmpty == null) return;
        holder.layoutEmpty.setVisibility(View.VISIBLE);
        if (holder.ivEmptyIcon != null) {
            holder.ivEmptyIcon.setColorFilter(palette.textLight);
        }
        if (holder.tvEmptyMsg != null) {
            styler.applyTypeface(holder.tvEmptyMsg, Typeface.BOLD);
            holder.tvEmptyMsg.setLetterSpacing(styler.letterSpacing);
            holder.tvEmptyMsg.setTextColor(palette.textHeavy);
            holder.tvEmptyMsg.setText(title);
        }
        if (holder.tvEmptyDesc != null) {
            styler.applyTypeface(holder.tvEmptyDesc, Typeface.NORMAL);
            holder.tvEmptyDesc.setLetterSpacing(styler.letterSpacing);
            holder.tvEmptyDesc.setTextColor(palette.textLight);
            holder.tvEmptyDesc.setText(desc);
        }
    }

    private static boolean hasUnresolvedParagraph(@Nullable CommentRow origRow, @Nullable CommentRow transRow) {
        if (origRow == null || origRow.paragraphs.isEmpty()) return false;
        for (int i = 0; i < origRow.paragraphs.size(); i++) {
            String t = (transRow != null && i < transRow.paragraphs.size()) ? transRow.paragraphs.get(i) : null;
            if (!Ao3Node.Data.isResolved(t)) {
                return true;
            }
        }
        return false;
    }

    private static final class ThreadEntry {
        final Ao3Comment comment;
        final int depth;
        @Nullable
        final String parentAuthor;
        final int flatIndex;

        ThreadEntry(@NonNull Ao3Comment comment, int depth, @Nullable String parentAuthor, int flatIndex) {
            this.comment = comment;
            this.depth = depth;
            this.parentAuthor = parentAuthor;
            this.flatIndex = flatIndex;
        }
    }

    @NonNull
    private static List<List<ThreadEntry>> buildThreadGroups(@NonNull List<Ao3Comment> roots,
                                                             @NonNull List<Ao3Comment> flattenedFallback) {
        List<List<ThreadEntry>> threads = new ArrayList<>();
        if (!roots.isEmpty()) {
            int[] flatCursor = {0};
            for (Ao3Comment root : roots) {
                List<ThreadEntry> group = new ArrayList<>();
                collectThreadDfs(root, 0, null, flatCursor, group);
                threads.add(group);
            }
            return threads;
        }
        for (int i = 0; i < flattenedFallback.size(); i++) {
            Ao3Comment c = flattenedFallback.get(i);
            threads.add(Collections.singletonList(new ThreadEntry(c, c.getDepth(), null, i)));
        }
        return threads;
    }

    private static void collectThreadDfs(@NonNull Ao3Comment node,
                                         int depth,
                                         @Nullable String parentAuthor,
                                         @NonNull int[] flatCursor,
                                         @NonNull List<ThreadEntry> out) {
        int myIndex = flatCursor[0]++;
        out.add(new ThreadEntry(node, depth, parentAuthor, myIndex));
        String authorName = (node.getAuthor() != null && !node.getAuthor().isEmpty())
                ? node.getAuthor() : "Anonymous";
        for (Ao3Comment reply : node.getReplies()) {
            collectThreadDfs(reply, depth + 1, authorName, flatCursor, out);
        }
    }

    @NonNull
    private View buildCommentNodeView(@NonNull Context context,
                                      @NonNull FeedbackViewHolder holder,
                                      @NonNull Ao3TypographyStyler styler,
                                      @NonNull ThreadEntry entry,
                                      @Nullable CommentRow origRow,
                                      @Nullable CommentRow transRow,
                                      boolean commentsEnabled,
                                      boolean bilingual,
                                      int retainedMask,
                                      @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        ReaderThemePalette palette = styler.palette;
        Ao3Comment comment = entry.comment;
        int depth = Math.max(0, entry.depth);

        LinearLayout nodeLayout = new LinearLayout(context);
        nodeLayout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (depth == 1) {
            lp.topMargin = styler.dpToPx(14);
            lp.setMarginStart(styler.dpToPx(12));
            nodeLayout.setPadding(styler.dpToPx(16), 0, 0, 0);
            int spineColor = comment.isAuthorOfWork() ? palette.accentPrimary : palette.divider;
            nodeLayout.setBackground(new BranchConnectorDrawable(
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
            // 对标方案 C：margin-left: 14dp 内部包含 6dp 外层祖先线（opacity 0.6）与 15dp 主分支区
            int ancestorGapPx = styler.dpToPx(6);
            int innerPadPx = styler.dpToPx(15);
            lp.topMargin = styler.dpToPx(13);
            lp.setMarginStart(styler.dpToPx(14));
            nodeLayout.setPadding(ancestorGapPx + innerPadPx, 0, 0, 0);
            int spineColor = comment.isAuthorOfWork() ? palette.accentPrimary : palette.divider;
            int ancestorColor = (palette.divider & 0x00FFFFFF) | 0x99000000;
            nodeLayout.setBackground(new BranchConnectorDrawable(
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
        }
        nodeLayout.setLayoutParams(lp);
        Ao3ViewHolder.setupTapAndSelection(nodeLayout, listener);

        // Header: 左侧可折行作者/徽章/回复对象 + 右侧简洁本地化时间（去除无用的 on Chapter X）
        nodeLayout.addView(buildCommentHeaderRow(context, styler, comment, depth, entry.parentAuthor, listener));

        // 评论正文区
        LinearLayout bodyContainer = new LinearLayout(context);
        bodyContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = styler.dpToPx(9);
        bodyContainer.setLayoutParams(bodyLp);
        Ao3ViewHolder.setupTapAndSelection(bodyContainer, listener);

        bindCommentBodyText(context, holder, styler, bodyContainer, comment, entry.flatIndex,
                origRow, transRow, commentsEnabled, bilingual, retainedMask, listener);

        nodeLayout.addView(bodyContainer);
        return nodeLayout;
    }

    @NonNull
    private View buildCommentHeaderRow(@NonNull Context context,
                                       @NonNull Ao3TypographyStyler styler,
                                       @NonNull Ao3Comment comment,
                                       int depth,
                                       @Nullable String parentAuthor,
                                       @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        ReaderThemePalette palette = styler.palette;

        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.TOP);
        metaRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ao3ViewHolder.setupTapAndSelection(metaRow, listener);

        float metaFontSizeSp = Math.max(12f, styler.baseFontSize * 0.80f);

        FlexWrapLayout leftWrap = new FlexWrapLayout(context, styler.dpToPx(6), styler.dpToPx(3));
        leftWrap.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ao3ViewHolder.setupTapAndSelection(leftWrap, listener);

        // 1) 作者名称：增大 1 点字体大小，无下划线，无胶囊背景
        TextView tvAuthor = new TextView(context);
        tvAuthor.setTextSize(TypedValue.COMPLEX_UNIT_SP, metaFontSizeSp + 1f);
        styler.applyTypeface(tvAuthor, Typeface.BOLD);
        tvAuthor.setLetterSpacing(styler.letterSpacing);
        tvAuthor.setTextColor(palette.textHeavy);
        String authorName = comment.getAuthor();
        tvAuthor.setText((authorName != null && !authorName.isEmpty()) ? authorName : "Anonymous");
        Ao3ViewHolder.applyCleanTypography(tvAuthor);
        Ao3ViewHolder.setupTapAndSelection(tvAuthor, listener);
        leftWrap.addView(tvAuthor);

        // 2) (作者) 胶囊徽章（无边框，严格对齐方案 C）
        if (comment.isAuthorOfWork()) {
            TextView tvBadge = new TextView(context);
            tvBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, metaFontSizeSp * 0.82f));
            styler.applyTypeface(tvBadge, Typeface.BOLD);
            tvBadge.setTextColor(palette.accentPrimary);
            tvBadge.setText(R.string.ao3_comment_badge_author);
            tvBadge.setPadding(styler.dpToPx(6), styler.dpToPx(1), styler.dpToPx(6), styler.dpToPx(1));
            tvBadge.setBackground(buildRoundedRectBg(palette.accentSubtle, 0, 999, 0, styler.density));
            Ao3ViewHolder.applyCleanTypography(tvBadge);
            Ao3ViewHolder.setupTapAndSelection(tvBadge, listener);
            leftWrap.addView(tvBadge);
        } else if (comment.isGuest()) {
            TextView tvGuest = new TextView(context);
            tvGuest.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, metaFontSizeSp * 0.82f));
            styler.applyTypeface(tvGuest, Typeface.NORMAL);
            tvGuest.setTextColor(palette.textLight);
            tvGuest.setText(R.string.ao3_comment_badge_guest);
            Ao3ViewHolder.applyCleanTypography(tvGuest);
            Ao3ViewHolder.setupTapAndSelection(tvGuest, listener);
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
            tvDepth.setBackground(buildRoundedRectBg(Color.TRANSPARENT, palette.divider, 3, 1, styler.density));
            Ao3ViewHolder.applyCleanTypography(tvDepth);
            Ao3ViewHolder.setupTapAndSelection(tvDepth, listener);
            leftWrap.addView(tvDepth);

            if (parentAuthor != null && !parentAuthor.isEmpty()) {
                TextView tvReplyCue = new TextView(context);
                tvReplyCue.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(11f, metaFontSizeSp * 0.88f));
                styler.applyTypeface(tvReplyCue, Typeface.NORMAL);
                tvReplyCue.setLetterSpacing(styler.letterSpacing);
                tvReplyCue.setTextColor(palette.textSub);
                tvReplyCue.setText(context.getString(R.string.ao3_comment_reply_prefix, parentAuthor));
                Ao3ViewHolder.applyCleanTypography(tvReplyCue);
                Ao3ViewHolder.setupTapAndSelection(tvReplyCue, listener);
                leftWrap.addView(tvReplyCue);
            }
        }

        metaRow.addView(leftWrap);

        // 4) 右侧对齐：简洁本地化日期（不附带 on Chapter X）
        String formattedTime = formatCommentTimestampText(comment.getPostedDate()).resolve(context);
        if (!formattedTime.isEmpty()) {
            TextView tvTime = new TextView(context);
            tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10.5f, metaFontSizeSp * 0.84f));
            styler.applyTypeface(tvTime, Typeface.NORMAL);
            tvTime.setTextColor(palette.textLight);
            tvTime.setText(formattedTime);
            tvTime.setSingleLine(true);
            Ao3ViewHolder.applyCleanTypography(tvTime);
            Ao3ViewHolder.setupTapAndSelection(tvTime, listener);
            LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.setMarginStart(styler.dpToPx(8));
            timeLp.topMargin = styler.dpToPx(1);
            metaRow.addView(tvTime, timeLp);
        }

        return metaRow;
    }

    private void bindCommentBodyText(@NonNull Context context,
                                     @NonNull FeedbackViewHolder holder,
                                     @NonNull Ao3TypographyStyler styler,
                                     @NonNull LinearLayout bodyContainer,
                                     @NonNull Ao3Comment comment,
                                     int commentIndex,
                                     @Nullable CommentRow origRow,
                                     @Nullable CommentRow transRow,
                                     boolean commentsEnabled,
                                     boolean bilingual,
                                     int retainedMask,
                                     @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        ReaderThemePalette palette = styler.palette;
        List<CharSequence> origRichParas = extractRichCommentParagraphs(comment);
        if (origRichParas.isEmpty()) {
            return;
        }
        int paraCount = origRichParas.size();

        // 双语对照模式：恒为“段落对照”（逐段交错展示原文段落 + 译文段落/转圈）
        if (commentsEnabled && bilingual) {
            int pairInnerGapPx = styler.origTransGapPx;
            for (int p = 0; p < paraCount; p++) {
                CharSequence origP = origRichParas.get(p);
                String transP = (transRow != null && p < transRow.paragraphs.size())
                        ? transRow.paragraphs.get(p) : null;
                boolean hasValidTrans = Ao3Node.Data.hasValidTranslation(transP);
                boolean isPending = isTranslating() && transP == null;
                boolean isLastPara = (p == paraCount - 1);

                TextView tvOrig = createCommentBodyTextView(context, styler, palette.textHeavy, origP, listener);
                Ao3ViewHolder.setupTapAndSelection(tvOrig, listener);
                LinearLayout.LayoutParams origLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (hasValidTrans || isPending) {
                    origLp.bottomMargin = pairInnerGapPx;
                } else if (!isLastPara) {
                    origLp.bottomMargin = styler.paraGapPx;
                }
                bodyContainer.addView(tvOrig, origLp);

                if (hasValidTrans) {
                    TextView tvTrans = createCommentBodyTextView(context, styler, palette.textBody,
                            SimpleStyleCodec.resolveSpanned(transP, retainedMask), listener);
                    Ao3ViewHolder.setupTapAndSelection(tvTrans, listener);
                    LinearLayout.LayoutParams transLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        transLp.bottomMargin = styler.paraGapPx;
                    }
                    bodyContainer.addView(tvTrans, transLp);
                } else if (isPending) {
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, palette.accentWarm, (int) (13f * styler.density + 0.5f));
                    LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        spinLp.bottomMargin = styler.paraGapPx;
                    }
                    bodyContainer.addView(spinnerView, spinLp);
                    holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                }
            }
            return;
        }

        // 仅译文模式或未开启翻译
        boolean anyPending = false;
        boolean anyValidTrans = false;
        for (int p = 0; p < paraCount; p++) {
            String transP = (transRow != null && p < transRow.paragraphs.size()) ? transRow.paragraphs.get(p) : null;
            if (commentsEnabled) {
                if (Ao3Node.Data.hasValidTranslation(transP)) {
                    anyValidTrans = true;
                } else if (isTranslating() && transP == null) {
                    anyPending = true;
                }
            }
        }

        // 正在翻译且部分/全部尚未返回：渐进渲染已译段落 + 原文段落与转圈
        if (commentsEnabled && anyPending) {
            for (int p = 0; p < paraCount; p++) {
                CharSequence origP = origRichParas.get(p);
                String transP = (transRow != null && p < transRow.paragraphs.size()) ? transRow.paragraphs.get(p) : null;
                boolean hasValidTrans = Ao3Node.Data.hasValidTranslation(transP);
                boolean isSkipped = Ao3Node.Data.isSkipped(transP);
                boolean isPendingP = (transP == null);
                boolean isLastPara = (p == paraCount - 1);

                CharSequence displayText = (hasValidTrans && !isSkipped)
                        ? SimpleStyleCodec.resolveSpanned(transP, retainedMask) : origP;
                int color = (hasValidTrans && !isSkipped) ? palette.textBody : palette.textHeavy;
                TextView tv = createCommentBodyTextView(context, styler, color, displayText, listener);
                Ao3ViewHolder.setupTapAndSelection(tv, listener);
                LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (isPendingP) {
                    tvLp.bottomMargin = styler.dpToPx(4);
                } else if (!isLastPara) {
                    tvLp.bottomMargin = styler.paraGapPx;
                }
                bodyContainer.addView(tv, tvLp);

                if (isPendingP) {
                    Ao3SpinnerView spinnerView = new Ao3SpinnerView(context, palette.accentWarm, (int) (13f * styler.density + 0.5f));
                    LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!isLastPara) {
                        spinLp.bottomMargin = styler.paraGapPx;
                    }
                    bodyContainer.addView(spinnerView, spinLp);
                    holder.registerSpinner(spinnerView.getSpinnerDrawable(), spinnerView);
                }
            }
            return;
        }

        CharSequence origJoined = joinParagraphsWithSpacing(origRichParas, styler);
        if (commentsEnabled && anyValidTrans) {
            List<CharSequence> transDisplayParas = new ArrayList<>(paraCount);
            for (int p = 0; p < paraCount; p++) {
                String transP = (transRow != null && p < transRow.paragraphs.size()) ? transRow.paragraphs.get(p) : null;
                if (Ao3Node.Data.hasValidTranslation(transP)) {
                    transDisplayParas.add(SimpleStyleCodec.resolveSpanned(transP, retainedMask));
                } else {
                    transDisplayParas.add(origRichParas.get(p));
                }
            }
            CharSequence transJoined = joinParagraphsWithSpacing(transDisplayParas, styler);

            boolean showOrig = isShowingOriginalComment(comment, commentIndex);
            TextView tvBody = createCommentBodyTextView(
                    context, styler, showOrig ? palette.textHeavy : palette.textBody,
                    showOrig ? origJoined : transJoined, listener);
            // 仅译文模式下严格限制命中实际可见字符才允许切换译文/原文，排除行间距与段间距区域
            Ao3ViewHolder.setupStrictTextTapToToggleOriginal(tvBody, listener, () -> {
                Ao3ViewHolder.performSmoothTransition(tvBody);
                toggleShowingOriginalComment(comment, commentIndex);
                boolean nowOrig = isShowingOriginalComment(comment, commentIndex);
                tvBody.setTextColor(nowOrig ? palette.textHeavy : palette.textBody);
                tvBody.setTextIsSelectable(false);
                tvBody.setText(nowOrig ? origJoined : transJoined);
                tvBody.post(() -> tvBody.setTextIsSelectable(true));
            });
            bodyContainer.addView(tvBody);
        } else {
            TextView tvOrig = createCommentBodyTextView(context, styler, palette.textHeavy, origJoined, listener);
            Ao3ViewHolder.setupTapAndSelection(tvOrig, listener);
            bodyContainer.addView(tvOrig);
        }
    }

    @NonNull
    private TextView createCommentBodyTextView(@NonNull Context context,
                                               @NonNull Ao3TypographyStyler styler,
                                               int textColor,
                                               @NonNull CharSequence text,
                                               @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        TextView tv = styler.createParagraphTextView(
                context, styler.baseFontSize, textColor, styler.lineSpacing, text, listener);
        tv.setLinkTextColor(styler.palette.accentPrimary);
        tv.setTextIsSelectable(false);
        tv.setText(text);
        tv.post(() -> tv.setTextIsSelectable(true));
        setupSelectionActionMode(tv, this, listener);
        return tv;
    }

    @NonNull
    private static CharSequence joinParagraphsWithSpacing(@NonNull List<CharSequence> paragraphs,
                                                            @NonNull Ao3TypographyStyler styler) {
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

    private void setupSelectionActionMode(@NonNull TextView textView,
                                          @NonNull Ao3Node node,
                                          @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        textView.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            private void addOrUpdateCustomItems(Menu menu) {
                if (menu == null) return;
                menu.removeItem(PlainTextRenderEngine.MENU_ITEM_TRANSLATE);
                menu.add(Menu.NONE, PlainTextRenderEngine.MENU_ITEM_TRANSLATE, 1,
                                textView.getContext().getString(R.string.common_menu_translate))
                        .setIcon(R.drawable.ic_translate)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            }

            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                addOrUpdateCustomItems(menu);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                addOrUpdateCustomItems(menu);
                return true;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() == PlainTextRenderEngine.MENU_ITEM_TRANSLATE) {
                    int start = textView.getSelectionStart();
                    int end = textView.getSelectionEnd();
                    if (start >= 0 && end > start) {
                        CharSequence selected = textView.getText().subSequence(start, end);
                        if (listener != null) {
                            listener.onTranslateSelection(node.getChapterIndex(), selected.toString());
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

    @NonNull
    public static TextView buildPageNumberButton(@NonNull Context context,
                                                 int pageNum,
                                                 boolean isActive,
                                                 @NonNull ReaderThemePalette palette,
                                                 float density,
                                                 @Nullable Runnable onClick) {
        TextView btn = io.github.lecret4.zreader.ao3.ui.Ao3PaginationHelper.createBasePageNumberButton(context, pageNum, density);

        if (isActive) {
            btn.setTextColor(ThemePalette.getContrastTextColor(palette.accentPrimary));
            btn.setTypeface(null, Typeface.BOLD);
            btn.setBackground(buildRoundedRectBg(palette.accentPrimary, 0, 6, 0, density));
            TouchEffectHelper.attachTile(btn, (v, isPressed) -> {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(6 * density);
                bg.setColor(palette.accentPrimary);
                if (isPressed) {
                    bg.setStroke(Math.max(1, Math.round(2.0f * density)), palette.surfaceBg);
                } else {
                    bg.setStroke(0, Color.TRANSPARENT);
                }
                btn.setBackground(bg);
            }, v -> {});
        } else {
            btn.setTextColor(palette.textHeavy);
            btn.setTypeface(null, Typeface.NORMAL);
            btn.setBackground(buildRoundedRectBg(palette.surfaceBg, palette.divider, 6, 1, density));
            attachBounceStrokeEffect(btn, palette.surfaceBg, palette.divider, palette.accentPrimary, 6, density,
                    v -> {
                        if (onClick != null) onClick.run();
                    });
        }
        return btn;
    }

    @NonNull
    public static TextView createEllipsisView(@NonNull Context context,
                                              @NonNull ReaderThemePalette palette,
                                              float density) {
        return io.github.lecret4.zreader.ao3.ui.Ao3PaginationHelper.createBaseEllipsisView(context, palette.textLight, density);
    }

    public static void resetPressState(@NonNull View view) {
        view.animate().cancel();
        view.setScaleX(1.0f);
        view.setScaleY(1.0f);
        view.setAlpha(1.0f);
    }

    public static void attachBounceStrokeEffect(@NonNull View target,
                                                int fillColor,
                                                int normalStrokeColor,
                                                int pressedStrokeColor,
                                                int radiusDp,
                                                float density,
                                                @NonNull View.OnClickListener onClick) {
        TouchEffectHelper.attachTile(target, (v, isPressed) -> {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radiusDp * density);
            bg.setColor(fillColor);
            if (isPressed) {
                bg.setStroke(Math.max(1, Math.round(2.0f * density)), pressedStrokeColor);
            } else if (normalStrokeColor != 0) {
                bg.setStroke(Math.max(1, Math.round(1.0f * density)), normalStrokeColor);
            }
            v.setBackground(bg);
        }, onClick);
    }

    @NonNull
    public static GradientDrawable buildRoundedRectBg(int fillColor, int strokeColor,
                                                       int radiusDp, int strokeWidthDp, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusDp * density);
        bg.setColor(fillColor);
        if (strokeWidthDp > 0 && strokeColor != 0) {
            bg.setStroke(Math.max(1, Math.round(strokeWidthDp * density)), strokeColor);
        }
        return bg;
    }

    /**
     * 轻量流式折行容器，用于评论作者 + 身份标签 + 回复线索自动换行（绝不挤压右对齐时间戳）
     */
    public static class FlexWrapLayout extends ViewGroup {
        private final int hGapPx;
        private final int vGapPx;

        public FlexWrapLayout(@NonNull Context context, int hGapPx, int vGapPx) {
            super(context);
            this.hGapPx = hGapPx;
            this.vGapPx = vGapPx;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int maxWidth = (widthMode == MeasureSpec.UNSPECIFIED)
                    ? Integer.MAX_VALUE
                    : MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();

            int childCount = getChildCount();
            int curX = 0;
            int curY = 0;
            int lineHeight = 0;
            int usedWidth = 0;

            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;

                measureChild(child,
                        widthMode == MeasureSpec.UNSPECIFIED
                                ? widthMeasureSpec
                                : MeasureSpec.makeMeasureSpec(Math.max(0, maxWidth), MeasureSpec.AT_MOST),
                        heightMeasureSpec);

                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();

                if (curX > 0 && curX + hGapPx + cw > maxWidth) {
                    usedWidth = Math.max(usedWidth, curX);
                    curY += lineHeight + vGapPx;
                    curX = 0;
                    lineHeight = 0;
                }

                if (curX > 0) {
                    curX += hGapPx;
                }
                curX += cw;
                lineHeight = Math.max(lineHeight, ch);
            }

            usedWidth = Math.max(usedWidth, curX) + getPaddingLeft() + getPaddingRight();
            int totalHeight = curY + lineHeight + getPaddingTop() + getPaddingBottom();

            setMeasuredDimension(
                    widthMode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec) : resolveSize(usedWidth, widthMeasureSpec),
                    resolveSize(totalHeight, heightMeasureSpec)
            );
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int availWidth = (r - l) - getPaddingLeft() - getPaddingRight();
            int curX = 0;
            int curY = getPaddingTop();
            int lineStartIdx = 0;
            int lineHeight = 0;
            int childCount = getChildCount();

            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();

                if (curX > 0 && curX + hGapPx + cw > availWidth) {
                    layoutLine(lineStartIdx, i, curY, lineHeight);
                    curY += lineHeight + vGapPx;
                    curX = 0;
                    lineHeight = 0;
                    lineStartIdx = i;
                }

                if (curX > 0) {
                    curX += hGapPx;
                }
                curX += cw;
                lineHeight = Math.max(lineHeight, ch);
            }
            layoutLine(lineStartIdx, childCount, curY, lineHeight);
        }

        private void layoutLine(int startIdx, int endIdx, int lineTop, int lineHeight) {
            int x = getPaddingLeft();
            for (int i = startIdx; i < endIdx; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int childTop = lineTop + (lineHeight - ch) / 2;
                child.layout(x, childTop, x + cw, childTop + ch);
                x += cw + hGapPx;
            }
        }
    }

    /**
     * 精确绘制方案 C 的书卷树状垂直主干线 + 弧形 L 型弯折枝线（以及 depth >= 2 的外侧祖先线）
     */
    public static class BranchConnectorDrawable extends Drawable {
        private final boolean hasAncestorSpine;
        private final float ancestorX;
        private final float mainSpineX;
        private final float elbowTop;
        private final float elbowWidth;
        private final float elbowHeight;
        private final float elbowRadius;

        private final Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ancestorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path elbowPath = new Path();
        private final RectF elbowRect = new RectF();

        public BranchConnectorDrawable(boolean hasAncestorSpine,
                                float ancestorX,
                                float mainSpineX,
                                float strokePx,
                                float elbowTop,
                                float elbowWidth,
                                float elbowHeight,
                                float elbowRadius,
                                int mainColor,
                                int ancestorColor) {
            this.hasAncestorSpine = hasAncestorSpine;
            this.ancestorX = ancestorX;
            this.mainSpineX = mainSpineX;
            this.elbowTop = elbowTop;
            this.elbowWidth = elbowWidth;
            this.elbowHeight = elbowHeight;
            this.elbowRadius = elbowRadius;

            mainPaint.setColor(mainColor);
            mainPaint.setStrokeWidth(strokePx);
            mainPaint.setStyle(Paint.Style.STROKE);
            mainPaint.setStrokeCap(Paint.Cap.ROUND);

            ancestorPaint.setColor(ancestorColor);
            ancestorPaint.setStrokeWidth(Math.max(1f, strokePx * 0.67f));
            ancestorPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            if (hasAncestorSpine) {
                float ax = bounds.left + ancestorX;
                canvas.drawLine(ax, bounds.top, ax, bounds.bottom, ancestorPaint);
            }

            float sx = bounds.left + mainSpineX + mainPaint.getStrokeWidth() * 0.5f;
            canvas.drawLine(sx, bounds.top, sx, bounds.bottom, mainPaint);

            float r = Math.min(elbowRadius, Math.min(elbowWidth, elbowHeight));
            float elbowBottom = bounds.top + elbowTop + elbowHeight;
            elbowPath.reset();
            elbowPath.moveTo(sx, elbowBottom - r);
            elbowRect.set(sx, elbowBottom - 2f * r, sx + 2f * r, elbowBottom);
            elbowPath.arcTo(elbowRect, 180f, -90f, false);
            elbowPath.lineTo(sx + elbowWidth, elbowBottom);
            canvas.drawPath(elbowPath, mainPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            mainPaint.setAlpha(alpha);
            ancestorPaint.setAlpha((int) (alpha * 0.6f));
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            mainPaint.setColorFilter(colorFilter);
            ancestorPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * 章节反馈节点专属 ViewHolder
     */
    public static class FeedbackViewHolder extends Ao3ViewHolder {
        final View btnKudos;
        final ImageView ivKudosIcon;
        final Ao3SpinnerView svKudosLoading;
        final TextView tvKudosLabel;

        final View btnReadComments;
        final ImageView ivCommentsIcon;
        final TextView tvCommentsLabel;
        final ImageView ivCommentsChevron;

        final View btnWriteComment;
        final ImageView ivWriteIcon;
        final TextView tvWriteLabel;

        final View layoutStreamRegion;
        final View vStreamDivider;
        final TextView tvStreamTitle;
        final TextView tvStreamPageTag;
        final TextView tvStreamCollapse;

        final View layoutLoading;
        final Ao3SpinnerView svCommentsLoading;
        final TextView tvLoadingHint;
        final View vSkeleton1;
        final View vSkeleton2;
        final View vSkeleton3;
        final View vSkeletonTime1;
        final View vSkeletonReplyBar;
        final View vSkeletonReplyName;
        final View vSkeletonReplyTime;
        final View vSkeletonReplyLine;

        final View layoutError;
        final ImageView ivErrorIcon;
        final TextView tvErrorTitle;
        final TextView tvErrorMsg;
        final TextView btnErrorRetry;

        final View layoutEmpty;
        final ImageView ivEmptyIcon;
        final TextView tvEmptyMsg;
        final TextView tvEmptyDesc;

        final LinearLayout layoutCommentTree;
        final View btnViewMore;
        final TextView tvViewMoreLabel;

        public FeedbackViewHolder(@NonNull View itemView) {
            super(itemView);
            btnKudos = itemView.findViewById(R.id.btn_feedback_kudos);
            ivKudosIcon = itemView.findViewById(R.id.iv_feedback_kudos_icon);
            svKudosLoading = itemView.findViewById(R.id.sv_feedback_kudos_loading);
            tvKudosLabel = itemView.findViewById(R.id.tv_feedback_kudos_label);

            btnReadComments = itemView.findViewById(R.id.btn_feedback_read_comments);
            ivCommentsIcon = itemView.findViewById(R.id.iv_feedback_comments_icon);
            tvCommentsLabel = itemView.findViewById(R.id.tv_feedback_comments_label);
            ivCommentsChevron = itemView.findViewById(R.id.iv_feedback_comments_chevron);

            btnWriteComment = itemView.findViewById(R.id.btn_feedback_write_comment);
            ivWriteIcon = itemView.findViewById(R.id.iv_feedback_write_icon);
            tvWriteLabel = itemView.findViewById(R.id.tv_feedback_write_label);

            layoutStreamRegion = itemView.findViewById(R.id.layout_feedback_stream_region);
            vStreamDivider = itemView.findViewById(R.id.v_feedback_stream_divider);
            tvStreamTitle = itemView.findViewById(R.id.tv_feedback_stream_title);
            tvStreamPageTag = itemView.findViewById(R.id.tv_feedback_stream_page_tag);
            tvStreamCollapse = itemView.findViewById(R.id.tv_feedback_stream_collapse);

            layoutLoading = itemView.findViewById(R.id.layout_feedback_loading);
            svCommentsLoading = itemView.findViewById(R.id.sv_feedback_comments_loading);
            tvLoadingHint = itemView.findViewById(R.id.tv_feedback_loading_hint);
            vSkeleton1 = itemView.findViewById(R.id.v_feedback_skeleton_1);
            vSkeleton2 = itemView.findViewById(R.id.v_feedback_skeleton_2);
            vSkeleton3 = itemView.findViewById(R.id.v_feedback_skeleton_3);
            vSkeletonTime1 = itemView.findViewById(R.id.v_feedback_skeleton_time_1);
            vSkeletonReplyBar = itemView.findViewById(R.id.v_feedback_skeleton_reply_bar);
            vSkeletonReplyName = itemView.findViewById(R.id.v_feedback_skeleton_reply_name);
            vSkeletonReplyTime = itemView.findViewById(R.id.v_feedback_skeleton_reply_time);
            vSkeletonReplyLine = itemView.findViewById(R.id.v_feedback_skeleton_reply_line);

            layoutError = itemView.findViewById(R.id.layout_feedback_error);
            ivErrorIcon = itemView.findViewById(R.id.iv_feedback_error_icon);
            tvErrorTitle = itemView.findViewById(R.id.tv_feedback_error_title);
            tvErrorMsg = itemView.findViewById(R.id.tv_feedback_error_msg);
            btnErrorRetry = itemView.findViewById(R.id.btn_feedback_error_retry);

            layoutEmpty = itemView.findViewById(R.id.layout_feedback_empty);
            ivEmptyIcon = itemView.findViewById(R.id.iv_feedback_empty_icon);
            tvEmptyMsg = itemView.findViewById(R.id.tv_feedback_empty_msg);
            tvEmptyDesc = itemView.findViewById(R.id.tv_feedback_empty_desc);

            layoutCommentTree = itemView.findViewById(R.id.layout_feedback_comment_tree);
            btnViewMore = itemView.findViewById(R.id.btn_feedback_view_more);
            tvViewMoreLabel = itemView.findViewById(R.id.tv_feedback_view_more_label);
        }
    }

    /**
     * 单条评论的段落切分记录（第 r 条评论 -> 第 p 个段落，对齐 Ao3TagsNode.TagRow 设计）
     */
    public static class CommentRow {
        @NonNull
        public final List<String> paragraphs;

        public CommentRow(@NonNull List<String> paragraphs) {
            this.paragraphs = new ArrayList<>(paragraphs);
        }

        @NonNull
        public CommentRow createNullSkeleton() {
            return new CommentRow(new ArrayList<>(Collections.nCopies(paragraphs.size(), null)));
        }
    }

    /**
     * 二维（评论 x 段落）强类型翻译数据模型，映射一维 SLOT 并双向回填
     */
    public static class Data extends Ao3Node.Data {
        @NonNull
        public final List<CommentRow> rows;

        public Data(@NonNull String language, @NonNull List<CommentRow> rows) {
            super(language);
            this.rows = new ArrayList<>(rows);
        }

        @NonNull
        @Override
        public Data createTranslationSkeleton(@NonNull String targetLanguage) {
            List<CommentRow> skeletonRows = new ArrayList<>(rows.size());
            for (CommentRow row : rows) {
                skeletonRows.add(row.createNullSkeleton());
            }
            return new Data(targetLanguage, skeletonRows);
        }

        @Override
        public void merge(@NonNull Ao3Node.Data other) {
            if (!(other instanceof Data)) return;
            Data o = (Data) other;
            int rCount = Math.min(rows.size(), o.rows.size());
            for (int r = 0; r < rCount; r++) {
                List<String> thisParas = rows.get(r).paragraphs;
                List<String> otherParas = o.rows.get(r).paragraphs;
                int pCount = Math.min(thisParas.size(), otherParas.size());
                for (int p = 0; p < pCount; p++) {
                    String val = otherParas.get(p);
                    if (val != null) {
                        thisParas.set(p, val);
                    }
                }
            }
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other) {
            return getTranslatableTexts(other, null, SettingContext.global());
        }

        @Nullable
        @Override
        public List<String> getTranslatableTexts(@Nullable Translatable other,
                                                 @Nullable Language targetLang,
                                                 @Nullable SettingContext settingCtx) {
            int allowedMask = SimpleStyleCodec.resolveReaderRetainedMask(
                    AppServices.getSettingManager(), settingCtx);
            List<String> list = new ArrayList<>();
            Data o = (other instanceof Data) ? (Data) other : null;
            for (int r = 0; r < rows.size(); r++) {
                CommentRow row = rows.get(r);
                CommentRow otherRow = (o != null && r < o.rows.size()) ? o.rows.get(r) : null;
                for (int p = 0; p < row.paragraphs.size(); p++) {
                    String origText = row.paragraphs.get(p);
                    if (otherRow != null && p < otherRow.paragraphs.size() && isResolved(otherRow.paragraphs.get(p))) {
                        list.add(null);
                    } else {
                        list.add(origText != null ? SimpleStyleCodec.filterAllowedStyles(origText, allowedMask) : "");
                    }
                }
            }
            return list;
        }

        @Override
        public void applyTranslations(@NonNull List<String> results) {
            int slot = 0;
            for (int r = 0; r < rows.size(); r++) {
                CommentRow row = rows.get(r);
                for (int p = 0; p < row.paragraphs.size(); p++) {
                    if (slot < results.size()) {
                        String res = results.get(slot);
                        if (res != null) {
                            row.paragraphs.set(p, res);
                        }
                    }
                    slot++;
                }
            }
        }

        @Override
        public void applyTranslation(int globalIndex, @Nullable String text) {
            if (globalIndex < 0) return;
            int offset = 0;
            for (CommentRow row : rows) {
                int local = globalIndex - offset;
                if (local >= 0 && local < row.paragraphs.size()) {
                    row.paragraphs.set(local, text);
                    return;
                }
                offset += row.paragraphs.size();
            }
        }

        @Override
        public boolean isFullyTranslated() {
            for (CommentRow row : rows) {
                for (String s : row.paragraphs) {
                    if (!isResolved(s)) return false;
                }
            }
            return true;
        }

        @Override
        public boolean isEmpty() {
            for (CommentRow row : rows) {
                for (String s : row.paragraphs) {
                    if (s != null && !s.isEmpty()) return false;
                }
            }
            return true;
        }

        @Override
        public boolean isFixedInfoTranslated() {
            return true;
        }

        @Override
        public boolean isPayloadEmpty() {
            return isEmpty();
        }
    }
}
