package io.github.lecret4.zreader.log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.text.UiText;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 运行期错误日志单条记录（纯内存对象，不进行持久化）。
 */
public final class ErrorLogEntry {

    public enum Category {
        TRANSLATION(io.github.lecret4.zreader.R.string.error_log_cat_translation),
        NETWORK(io.github.lecret4.zreader.R.string.error_log_cat_network),
        OTHER(io.github.lecret4.zreader.R.string.error_log_cat_other);

        @androidx.annotation.StringRes
        public final int displayNameRes;

        Category(@androidx.annotation.StringRes int displayNameRes) {
            this.displayNameRes = displayNameRes;
        }

        @NonNull
        public String getDisplayName(@Nullable android.content.Context context) {
            android.content.Context ctx = (context != null)
                    ? context
                    : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            return (ctx != null) ? ctx.getString(displayNameRes) : name();
        }
    }

    private static final ThreadLocal<SimpleDateFormat> TIME_FORMAT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()));

    public final long id;
    public final long timestampMs;
    @NonNull
    public final Category category;
    @NonNull
    public final UiText sourceText;
    @NonNull
    public final UiText messageText;
    public final boolean aggregationFailure;
    @Nullable
    public final String originalText;
    @Nullable
    public final String translatedText;

    public ErrorLogEntry(long id,
                         long timestampMs,
                         @NonNull Category category,
                         @Nullable UiText sourceText,
                         @Nullable UiText messageText,
                         boolean aggregationFailure,
                         @Nullable String originalText,
                         @Nullable String translatedText) {
        this.id = id;
        this.timestampMs = timestampMs;
        this.category = category;
        this.sourceText = sourceText != null ? sourceText : UiText.empty();
        this.messageText = messageText != null ? messageText : UiText.empty();
        this.aggregationFailure = aggregationFailure;
        this.originalText = originalText;
        this.translatedText = translatedText;
    }

    @NonNull
    public String getSource(@Nullable android.content.Context context) {
        return sourceText.resolveOrNullContext(context);
    }

    @NonNull
    public String getMessage(@Nullable android.content.Context context) {
        return messageText.resolveOrNullContext(context);
    }

    /**
     * 计算本条日志占用的总字符数（用于 FIFO 总字符上限裁剪）。
     */
    public int getCharLength() {
        return getCharLength(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext());
    }

    public int getCharLength(@Nullable android.content.Context context) {
        int len = category.getDisplayName(context).length()
                + getSource(context).length()
                + getMessage(context).length();
        if (originalText != null) {
            len += originalText.length();
        }
        if (translatedText != null) {
            len += translatedText.length();
        }
        return len;
    }

    @NonNull
    public String formatTimestamp() {
        SimpleDateFormat fmt = TIME_FORMAT.get();
        if (fmt == null) {
            fmt = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
        }
        return fmt.format(new Date(timestampMs));
    }

    @NonNull
    public String formatForClipboard() {
        return formatForClipboard(null);
    }

    @NonNull
    public String formatForClipboard(@Nullable android.content.Context context) {
        android.content.Context ctx = (context != null)
                ? context
                : io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(formatTimestamp()).append("] ");
        sb.append('[').append(category.getDisplayName(ctx));
        if (aggregationFailure) {
            sb.append(ctx != null
                    ? ctx.getString(io.github.lecret4.zreader.R.string.error_log_agg_failed_suffix)
                    : " · Aggregation Failed");
        }
        sb.append("] ");
        String src = getSource(ctx);
        if (!src.isEmpty()) {
            sb.append(src).append(": ");
        }
        sb.append(getMessage(ctx));
        if (originalText != null || translatedText != null) {
            String emptyVal = ctx != null ? ctx.getString(io.github.lecret4.zreader.R.string.error_log_empty_value) : "(empty)";
            String origHeader = ctx != null ? ctx.getString(io.github.lecret4.zreader.R.string.error_log_clip_orig_header) : "--- Source ---";
            String transHeader = ctx != null ? ctx.getString(io.github.lecret4.zreader.R.string.error_log_clip_trans_header) : "--- Translation ---";
            sb.append('\n').append(origHeader).append('\n');
            sb.append(originalText != null && !originalText.isEmpty() ? originalText : emptyVal);
            sb.append('\n').append(transHeader).append('\n');
            sb.append(translatedText != null && !translatedText.isEmpty() ? translatedText : emptyVal);
        }
        return sb.toString();
    }
}
