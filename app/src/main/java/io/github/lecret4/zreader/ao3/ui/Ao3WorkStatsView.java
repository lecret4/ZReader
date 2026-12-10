package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.UnderlineSpan;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.font.CustomFontManager;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.translation.dictionary.StaticDictionary;
import io.github.lecret4.zreader.util.AppServices;

import java.util.Arrays;
import java.util.List;

/**
 * AO3 作品元数据统计组件 (Ao3WorkStatsView)
 * 严格两行展示，无自动换行、无超范围截断。
 * 动态同步统一字号：min(line1.textSize, line2.textSize)。
 * 窄行间距扩展：当单行在达到最大字号仍较窄时，自适应扩大项间间距以消除右侧突兀空白。
 * 性能优化：结合先验视口宽度预设文本大小与间距，消除 onMeasure 引发的二次排版。
 */
public class Ao3WorkStatsView extends LinearLayout {

    private static final float MAX_SP = 12.5f;
    private static final float MIN_SP = 6.0f;
    private static final int BASE_SPACE_COUNT = 4;
    private static final int MAX_SPACE_COUNT = 8;

    private static int sLastAvailableWidth = 0;

    private TextView tvLine1;
    private TextView tvLine2;

    private int mLastAppliedWidth = 0;
    private float mMaxSp = MAX_SP;
    private float mFontWeight = CustomFontManager.FONT_WEIGHT_DEFAULT;
    private float mLetterSpacing = 0.0f;
    private Typeface mTypeface = Typeface.DEFAULT;
    private boolean mWeightAppliedNatively = true;

    private String mLabelLang = "Language: ";
    private String mLanguage = "English";
    private String mLabelWords = "Words: ";
    private String mWords = "0";
    private String mLabelWorks = "Works: ";
    private String mWorksCount = "0";
    private String mLabelChapters = "Chapters: ";
    private String mChapters = "1/1";

    private boolean mIsSeriesCard = false;

    private String mLabelComments = "Comments: ";
    private String mComments = "0";
    private String mLabelKudos = "Kudos: ";
    private String mKudos = "0";
    private String mLabelBookmarks = "Bookmarks: ";
    private String mBookmarks = "0";
    private String mLabelHits = "Hits: ";
    private String mHits = "0";

    public Ao3WorkStatsView(Context context) {
        super(context);
        init(context);
    }

    public Ao3WorkStatsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public Ao3WorkStatsView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setOrientation(VERTICAL);

        float density = context.getResources().getDisplayMetrics().density;
        float scaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
        float defaultPx = MAX_SP * scaledDensity;

        tvLine1 = new TextView(context);
        tvLine1.setSingleLine(true);
        tvLine1.setEllipsize(TextUtils.TruncateAt.END);
        tvLine1.setIncludeFontPadding(false);
        tvLine1.setTextColor(0xFF2D241E);
        tvLine1.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultPx);

        tvLine2 = new TextView(context);
        tvLine2.setSingleLine(true);
        tvLine2.setEllipsize(TextUtils.TruncateAt.END);
        tvLine2.setIncludeFontPadding(false);
        tvLine2.setTextColor(0xFF2D241E);
        tvLine2.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultPx);

        int spacingPx = (int) (3f * density + 0.5f);

        LayoutParams lp1 = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        LayoutParams lp2 = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp2.topMargin = spacingPx;

        addView(tvLine1, lp1);
        addView(tvLine2, lp2);
    }

    public void setStats(@NonNull Ao3WorkItem work, int textColor,
                         @Nullable io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config) {
        if (work.isSeriesCard()) {
            setSeriesStats(work.getWordsFormatted(), work.getSeriesWorksCount(), work.getBookmarksFormatted(), textColor, config);
            return;
        }
        setStats(work.getLanguage(), work.getWordsFormatted(), work.getChapterProgress(),
                 work.getCommentsFormatted(), work.getKudosFormatted(),
                 work.getBookmarksFormatted(), work.getHitsFormatted(), textColor, config);
    }

    public void setSeriesStats(String words, int worksCount, String bookmarks,
                               int textColor,
                               @Nullable io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config) {
        this.mIsSeriesCard = true;
        tvLine1.setTextColor(textColor);
        tvLine2.setVisibility(GONE);

        if (config == null) {
            config = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(AppServices.getSettingManager());
        }
        android.content.Context ctx = getContext();
        mMaxSp = Math.max(1.0f, config.statsSize);
        mFontWeight = config.cardFontWeight;
        mLetterSpacing = config.cardLetterSpacing;
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(ctx, config.cardFontId, mFontWeight);
        mTypeface = resolvedFont.typeface;
        mWeightAppliedNatively = resolvedFont.weightAppliedNatively;
        tvLine1.setLetterSpacing(mLetterSpacing);

        boolean translateStats = "TRANSLATION".equalsIgnoreCase(config.statsPresentation);
        String statsTargetLang = translateStats ? config.targetLang : null;

        this.mLabelWords = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_words).resolveForLanguage(ctx, statsTargetLang)
                : "Words: ";
        this.mWords = (words != null && !words.trim().isEmpty()) ? words.trim() : "0";
        this.mLabelWorks = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_works).resolveForLanguage(ctx, statsTargetLang)
                : "Works: ";
        this.mWorksCount = String.format(java.util.Locale.US, "%,d", Math.max(0, worksCount));
        this.mLabelBookmarks = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_bookmarks).resolveForLanguage(ctx, statsTargetLang)
                : "Bookmarks: ";
        this.mBookmarks = (bookmarks != null && !bookmarks.trim().isEmpty()) ? bookmarks.trim() : "0";

        if (sLastAvailableWidth > 0) {
            mLastAppliedWidth = sLastAvailableWidth;
            applyStatsLayout(sLastAvailableWidth);
        } else {
            mLastAppliedWidth = 0;
            applyStatsLayout(0);
        }
    }

    public void setStats(String language, String words, String chapters,
                         String comments, String kudos, String bookmarks, String hits,
                         int textColor,
                         @Nullable io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig config) {
        this.mIsSeriesCard = false;
        tvLine2.setVisibility(VISIBLE);
        tvLine1.setTextColor(textColor);
        tvLine2.setTextColor(textColor);

        if (config == null) {
            config = io.github.lecret4.zreader.ao3.data.Ao3CardRenderConfig.get(AppServices.getSettingManager());
        }
        android.content.Context ctx = getContext();
        mMaxSp = Math.max(1.0f, config.statsSize);
        mFontWeight = config.cardFontWeight;
        mLetterSpacing = config.cardLetterSpacing;
        CustomFontManager.ResolvedFont resolvedFont = CustomFontManager.resolveFont(ctx, config.cardFontId, mFontWeight);
        mTypeface = resolvedFont.typeface;
        mWeightAppliedNatively = resolvedFont.weightAppliedNatively;
        tvLine1.setLetterSpacing(mLetterSpacing);
        tvLine2.setLetterSpacing(mLetterSpacing);

        String statsPresentation = config.statsPresentation;
        boolean translateStats = "TRANSLATION".equalsIgnoreCase(statsPresentation);
        String statsTargetLang = translateStats ? config.targetLang : null;

        this.mLabelLang = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_language).resolveForLanguage(ctx, statsTargetLang)
                : "Language: ";
        this.mLanguage = (language != null && !language.trim().isEmpty())
                ? (translateStats ? StaticDictionary.translateLanguage(language.trim(), statsTargetLang, ctx) : language.trim())
                : (translateStats ? StaticDictionary.translateLanguage("English", statsTargetLang, ctx) : "English");
        this.mLabelWords = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_words).resolveForLanguage(ctx, statsTargetLang)
                : "Words: ";
        this.mWords = (words != null && !words.trim().isEmpty()) ? words.trim() : "0";
        this.mLabelChapters = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_chapters).resolveForLanguage(ctx, statsTargetLang)
                : "Chapters: ";
        this.mChapters = (chapters != null && !chapters.trim().isEmpty()) ? chapters.trim() : "1/1";

        this.mLabelComments = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_comments).resolveForLanguage(ctx, statsTargetLang)
                : "Comments: ";
        this.mComments = (comments != null && !comments.trim().isEmpty()) ? comments.trim() : "0";
        this.mLabelKudos = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_kudos).resolveForLanguage(ctx, statsTargetLang)
                : "Kudos: ";
        this.mKudos = (kudos != null && !kudos.trim().isEmpty()) ? kudos.trim() : "0";
        this.mLabelBookmarks = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_bookmarks).resolveForLanguage(ctx, statsTargetLang)
                : "Bookmarks: ";
        this.mBookmarks = (bookmarks != null && !bookmarks.trim().isEmpty()) ? bookmarks.trim() : "0";
        this.mLabelHits = translateStats
                ? io.github.lecret4.zreader.common.text.UiText.res(io.github.lecret4.zreader.R.string.ao3_stats_label_hits).resolveForLanguage(ctx, statsTargetLang)
                : "Hits: ";
        this.mHits = (hits != null && !hits.trim().isEmpty()) ? hits.trim() : "0";

        if (sLastAvailableWidth > 0) {
            mLastAppliedWidth = sLastAvailableWidth;
            applyStatsLayout(sLastAvailableWidth);
        } else {
            mLastAppliedWidth = 0;
            applyStatsLayout(0);
        }
    }

    private static String buildSpaces(int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, '\u00A0');
        return new String(chars);
    }

    private SpannableStringBuilder buildLine1(String labelLang, String language,
                                              String labelWords, String words,
                                              String labelChapters, String chapters,
                                              String sep) {
        SpannableStringBuilder sb1 = new SpannableStringBuilder();
        sb1.append(labelLang).append(language);
        sb1.append(sep);
        sb1.append(labelWords).append(words);
        sb1.append(sep);
        sb1.append(labelChapters);

        String chapStr = (chapters != null && !chapters.trim().isEmpty()) ? chapters.trim() : "1/1";
        int slashIdx = chapStr.indexOf('/');
        if (slashIdx >= 0) {
            String currentPart = chapStr.substring(0, slashIdx);
            String restPart = chapStr.substring(slashIdx);
            int chapStart = sb1.length();
            sb1.append(currentPart);
            int chapEnd = sb1.length();
            if (chapEnd > chapStart) {
                sb1.setSpan(new UnderlineSpan(), chapStart, chapEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            sb1.append(restPart);
        } else {
            int chapStart = sb1.length();
            sb1.append(chapStr);
            int chapEnd = sb1.length();
            if (chapEnd > chapStart) {
                sb1.setSpan(new UnderlineSpan(), chapStart, chapEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb1;
    }

    private SpannableStringBuilder buildLine2(String labelComments, String comments,
                                              String labelKudos, String kudos,
                                              String labelBookmarks, String bookmarks,
                                              String labelHits, String hits,
                                              String sep) {
        SpannableStringBuilder sb2 = new SpannableStringBuilder();

        sb2.append(labelComments);
        int cStart = sb2.length();
        sb2.append(comments);
        int cEnd = sb2.length();
        sb2.setSpan(new UnderlineSpan(), cStart, cEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb2.append(sep);

        sb2.append(labelKudos);
        int kStart = sb2.length();
        sb2.append(kudos);
        int kEnd = sb2.length();
        sb2.setSpan(new UnderlineSpan(), kStart, kEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb2.append(sep);

        sb2.append(labelBookmarks);
        int bStart = sb2.length();
        sb2.append(bookmarks);
        int bEnd = sb2.length();
        sb2.setSpan(new UnderlineSpan(), bStart, bEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb2.append(sep);

        sb2.append(labelHits).append(hits);
        return sb2;
    }

    private SpannableStringBuilder buildSeriesLine1(String labelWords, String words,
                                                    String labelWorks, String worksCount,
                                                    String labelBookmarks, String bookmarks,
                                                    String sep) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(labelWords).append(words);
        sb.append(sep);
        sb.append(labelWorks);
        int wStart = sb.length();
        sb.append(worksCount);
        sb.setSpan(new UnderlineSpan(), wStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(sep);
        sb.append(labelBookmarks);
        int bStart = sb.length();
        sb.append(bookmarks);
        sb.setSpan(new UnderlineSpan(), bStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private void applyStatsLayout(int availableWidth) {
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float targetMaxSp = Math.max(1.0f, mMaxSp);
        float targetMinSp = Math.min(targetMaxSp, MIN_SP);
        float maxPx = targetMaxSp * scaledDensity;
        float minPx = targetMinSp * scaledDensity;

        float safetyBuffer = 2f * density;
        float usableWidth = Math.max(0, availableWidth - safetyBuffer);

        String baseSep = buildSpaces(BASE_SPACE_COUNT);
        if (mIsSeriesCard) {
            SpannableStringBuilder sbSeriesBase = buildSeriesLine1(
                    mLabelWords, mWords, mLabelWorks, mWorksCount, mLabelBookmarks, mBookmarks, baseSep);
            if (usableWidth <= 0) {
                tvLine1.setText(sbSeriesBase);
                applyLinesStyle(maxPx);
                return;
            }
            TextPaint paint = new TextPaint(tvLine1.getPaint());
            paint.setTypeface(mTypeface);
            paint.setLetterSpacing(mLetterSpacing);
            paint.setTextSize(maxPx);
            float wBase = measureLineWidth(paint, sbSeriesBase);
            if (wBase <= usableWidth) {
                float spaceWidth = measureLineWidth(paint, "\u00A0");
                int spaces = BASE_SPACE_COUNT;
                float surplus = usableWidth - wBase;
                if (surplus > usableWidth * 0.15f && spaceWidth > 0) {
                    int extra = Math.round((surplus * 0.35f) / (2f * spaceWidth));
                    spaces = Math.min(MAX_SPACE_COUNT, BASE_SPACE_COUNT + Math.max(0, extra));
                }
                SpannableStringBuilder sb = (spaces == BASE_SPACE_COUNT) ? sbSeriesBase
                        : buildSeriesLine1(mLabelWords, mWords, mLabelWorks, mWorksCount, mLabelBookmarks, mBookmarks, buildSpaces(spaces));
                while (measureLineWidth(paint, sb) > usableWidth && spaces > BASE_SPACE_COUNT) {
                    spaces--;
                    sb = buildSeriesLine1(mLabelWords, mWords, mLabelWorks, mWorksCount, mLabelBookmarks, mBookmarks, buildSpaces(spaces));
                }
                tvLine1.setText(sb);
                applyLinesStyle(maxPx);
            } else {
                tvLine1.setText(sbSeriesBase);
                float targetPx = maxPx * (usableWidth / wBase);
                paint.setTextSize(targetPx);
                while (measureLineWidth(paint, sbSeriesBase) > usableWidth && targetPx > minPx) {
                    targetPx -= 0.5f;
                    paint.setTextSize(targetPx);
                }
                if (targetPx < minPx) {
                    targetPx = minPx;
                }
                applyLinesStyle(targetPx);
            }
            return;
        }
        SpannableStringBuilder sb1Base = buildLine1(mLabelLang, mLanguage, mLabelWords, mWords, mLabelChapters, mChapters, baseSep);
        SpannableStringBuilder sb2Base = buildLine2(mLabelComments, mComments, mLabelKudos, mKudos, mLabelBookmarks, mBookmarks, mLabelHits, mHits, baseSep);

        if (usableWidth <= 0) {
            tvLine1.setText(sb1Base);
            tvLine2.setText(sb2Base);
            applyLinesStyle(maxPx);
            return;
        }

        TextPaint paint = new TextPaint(tvLine1.getPaint());
        paint.setTypeface(mTypeface);
        paint.setLetterSpacing(mLetterSpacing);
        paint.setTextSize(maxPx);

        float w1Base = measureLineWidth(paint, sb1Base);
        float w2Base = measureLineWidth(paint, sb2Base);
        float maxW = Math.max(w1Base, w2Base);

        if (maxW <= usableWidth) {
            // 已达最大字号，检查单行是否足够窄且右侧留白过大，适当扩展项间间距以消除空旷感
            float spaceWidth = measureLineWidth(paint, "\u00A0");
            int spaces1 = BASE_SPACE_COUNT;
            int spaces2 = BASE_SPACE_COUNT;

            float surplus1 = usableWidth - w1Base;
            if (surplus1 > usableWidth * 0.15f && spaceWidth > 0) {
                int extra1 = Math.round((surplus1 * 0.35f) / (2f * spaceWidth));
                spaces1 = Math.min(MAX_SPACE_COUNT, BASE_SPACE_COUNT + Math.max(0, extra1));
            }

            float surplus2 = usableWidth - w2Base;
            if (surplus2 > usableWidth * 0.15f && spaceWidth > 0) {
                int extra2 = Math.round((surplus2 * 0.35f) / (3f * spaceWidth));
                spaces2 = Math.min(MAX_SPACE_COUNT, BASE_SPACE_COUNT + Math.max(0, extra2));
            }

            SpannableStringBuilder sb1 = (spaces1 == BASE_SPACE_COUNT) ? sb1Base :
                    buildLine1(mLabelLang, mLanguage, mLabelWords, mWords, mLabelChapters, mChapters, buildSpaces(spaces1));
            SpannableStringBuilder sb2 = (spaces2 == BASE_SPACE_COUNT) ? sb2Base :
                    buildLine2(mLabelComments, mComments, mLabelKudos, mKudos, mLabelBookmarks, mBookmarks, mLabelHits, mHits, buildSpaces(spaces2));

            while (measureLineWidth(paint, sb1) > usableWidth && spaces1 > BASE_SPACE_COUNT) {
                spaces1--;
                sb1 = buildLine1(mLabelLang, mLanguage, mLabelWords, mWords, mLabelChapters, mChapters, buildSpaces(spaces1));
            }
            while (measureLineWidth(paint, sb2) > usableWidth && spaces2 > BASE_SPACE_COUNT) {
                spaces2--;
                sb2 = buildLine2(mLabelComments, mComments, mLabelKudos, mKudos, mLabelBookmarks, mBookmarks, mLabelHits, mHits, buildSpaces(spaces2));
            }

            tvLine1.setText(sb1);
            tvLine2.setText(sb2);
            applyLinesStyle(maxPx);
        } else {
            // 文本宽度超过可用空间，维持基准 4 空格间距，等比下调统一字号
            tvLine1.setText(sb1Base);
            tvLine2.setText(sb2Base);

            float targetPx = maxPx * (usableWidth / maxW);
            paint.setTextSize(targetPx);
            while ((measureLineWidth(paint, sb1Base) > usableWidth ||
                    measureLineWidth(paint, sb2Base) > usableWidth) && targetPx > minPx) {
                targetPx -= 0.5f;
                paint.setTextSize(targetPx);
            }

            if (targetPx < minPx) {
                targetPx = minPx;
            }
            applyLinesStyle(targetPx);
        }
    }

    private void applyLinesStyle(float textSizePx) {
        if (Math.abs(tvLine1.getTextSize() - textSizePx) > 0.1f) {
            tvLine1.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx);
            tvLine2.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx);
        }
        tvLine1.setLetterSpacing(mLetterSpacing);
        tvLine2.setLetterSpacing(mLetterSpacing);
        CustomFontManager.applyFont(tvLine1, mTypeface, Typeface.NORMAL, mFontWeight, mWeightAppliedNatively);
        CustomFontManager.applyFont(tvLine2, mTypeface, Typeface.NORMAL, mFontWeight, mWeightAppliedNatively);
    }

    private float measureLineWidth(TextPaint paint, @Nullable CharSequence text) {
        if (text == null || text.length() == 0) {
            return 0f;
        }
        float layoutWidth = Layout.getDesiredWidth(text, paint);
        float paintWidth = paint.measureText(text, 0, text.length());
        return Math.max(layoutWidth, paintWidth);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int availableWidth = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
        if (availableWidth > 0 && tvLine1 != null && tvLine2 != null) {
            sLastAvailableWidth = availableWidth;
            if (mLastAppliedWidth != availableWidth) {
                mLastAppliedWidth = availableWidth;
                applyStatsLayout(availableWidth);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
