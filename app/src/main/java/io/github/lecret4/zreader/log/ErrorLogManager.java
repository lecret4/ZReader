package io.github.lecret4.zreader.log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.common.text.UiText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 运行期内存错误日志管理器。
 * <p>
 * 契约特性：
 * 1. 仅留存本次进程运行期间产生的信息，不写入磁盘或 SharedPreferences，应用关闭后自动清空；
 * 2. 开关默认关闭，仅在开启后才记录后续产生的错误信息；
 * 3. 受总字符上限约束，超出上限时按先入先出（FIFO）淘汰最早的日志；
 * 4. 翻译聚合失败（解析条目数不符）额外留存原文与译文，网络/常规错误仅记录简明原因。
 */
public final class ErrorLogManager {

    public static final int DEFAULT_MAX_TOTAL_CHARS = 100_000;
    private static final int MAX_CONCISE_REASON_CHARS = 280;
    private static final int MAX_TOTAL_CHARS = 50_000;

    public interface Listener {
        void onErrorLogsChanged();
    }

    private static volatile ErrorLogManager instance;

    private final Object lock = new Object();
    private final ArrayDeque<ErrorLogEntry> entries = new ArrayDeque<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicLong idGenerator = new AtomicLong(0);
    private final AtomicBoolean uncaughtHandlerInstalled = new AtomicBoolean(false);
    private final int maxTotalChars;

    private boolean enabled = false;
    private int currentTotalChars = 0;

    ErrorLogManager(int maxTotalChars) {
        this.maxTotalChars = Math.max(1, maxTotalChars);
    }

    @NonNull
    public static ErrorLogManager getInstance() {
        if (instance == null) {
            synchronized (ErrorLogManager.class) {
                if (instance == null) {
                    instance = new ErrorLogManager(DEFAULT_MAX_TOTAL_CHARS);
                }
            }
        }
        return instance;
    }

    /**
     * 供单元测试构造具有自定义字符上限的独立实例。
     */
    @NonNull
    public static ErrorLogManager createForTesting(int maxTotalChars) {
        return new ErrorLogManager(maxTotalChars);
    }

    public boolean isEnabled() {
        synchronized (lock) {
            return enabled;
        }
    }

    public void setEnabled(boolean enabled) {
        boolean changed;
        synchronized (lock) {
            changed = this.enabled != enabled;
            this.enabled = enabled;
        }
        if (changed) {
            notifyListeners();
        }
    }

    public int getMaxTotalChars() {
        return maxTotalChars;
    }

    public int getCurrentTotalChars() {
        synchronized (lock) {
            return currentTotalChars;
        }
    }

    public int getEntryCount() {
        synchronized (lock) {
            return entries.size();
        }
    }

    /**
     * 返回当前日志快照（按时间由新到旧排列，便于界面展示；内部淘汰仍按最旧先出）。
     */
    @NonNull
    public List<ErrorLogEntry> getEntriesSnapshot() {
        synchronized (lock) {
            if (entries.isEmpty()) {
                return Collections.emptyList();
            }
            List<ErrorLogEntry> list = new ArrayList<>(entries.size());
            Iterator<ErrorLogEntry> it = entries.descendingIterator();
            while (it.hasNext()) {
                list.add(it.next());
            }
            return list;
        }
    }

    public void clear() {
        boolean hadEntries;
        synchronized (lock) {
            hadEntries = !entries.isEmpty();
            entries.clear();
            currentTotalChars = 0;
        }
        if (hadEntries) {
            notifyListeners();
        }
    }

    public void addListener(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    public void installUncaughtExceptionHandler() {
        if (!uncaughtHandlerInstalled.compareAndSet(false, true)) {
            return;
        }
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                if (throwable != null && isEnabled()) {
                    String threadName = thread != null ? thread.getName() : "unknown";
                    recordOtherException(
                UiText.res(io.github.lecret4.zreader.R.string.error_src_uncaught, threadName),
                null,
                throwable);
                }
            } catch (Throwable ignored) {
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            }
        });
    }

    /**
     * 记录常规翻译错误（网络、鉴权、格式/空结果等），仅保留简明错误原因。
     */
    public void recordTranslationError(@NonNull UiText source, @Nullable UiText conciseReason) {
        recordTranslationError(source, conciseReason, null);
    }

    public void recordTranslationError(@NonNull UiText source,
                                       @Nullable UiText conciseReason,
                                       @Nullable Throwable throwable) {
        if (isCancellation(throwable) || !isEnabled()) {
            return;
        }
        UiText reason = buildConciseReason(conciseReason, throwable, UiText.res(io.github.lecret4.zreader.R.string.trans_status_failed));
        appendEntry(new ErrorLogEntry(
                idGenerator.incrementAndGet(),
                System.currentTimeMillis(),
                ErrorLogEntry.Category.TRANSLATION,
                source,
                reason,
                false,
                null,
                null
        ));
    }

    /**
     * 记录翻译聚合失败（解析的条目数不符合预期），额外留存本次请求的原文与返回译文。
     */
    public void recordTranslationAggregationFailure(@NonNull UiText source,
                                                    @Nullable UiText conciseReason,
                                                    @Nullable String originalText,
                                                    @Nullable String translatedText) {
        if (!isEnabled()) {
            return;
        }
        UiText reason = buildConciseReason(conciseReason, null, UiText.raw("Aggregation mismatch"));
        appendEntry(new ErrorLogEntry(
                idGenerator.incrementAndGet(),
                System.currentTimeMillis(),
                ErrorLogEntry.Category.TRANSLATION,
                source,
                reason,
                true,
                originalText != null ? originalText : "",
                translatedText != null ? translatedText : ""
        ));
    }

    /**
     * 记录网络错误。
     */
    public void recordNetworkError(@NonNull UiText source, @Nullable UiText conciseReason) {
        recordNetworkError(source, conciseReason, null);
    }

    public void recordNetworkError(@NonNull UiText source,
                                   @Nullable UiText conciseReason,
                                   @Nullable Throwable throwable) {
        if (isCancellation(throwable) || !isEnabled()) {
            return;
        }
        UiText reason = buildConciseReason(conciseReason, throwable, UiText.res(io.github.lecret4.zreader.R.string.common_network_request_failed));
        appendEntry(new ErrorLogEntry(
                idGenerator.incrementAndGet(),
                System.currentTimeMillis(),
                ErrorLogEntry.Category.NETWORK,
                source,
                reason,
                false,
                null,
                null
        ));
    }

    /**
     * 记录其它异常。
     */
    public void recordOtherException(@NonNull UiText source,
                                     @Nullable UiText conciseReason,
                                     @Nullable Throwable throwable) {
        if (isCancellation(throwable) || !isEnabled()) {
            return;
        }
        UiText reason = buildOtherExceptionReason(conciseReason, throwable);
        appendEntry(new ErrorLogEntry(
                idGenerator.incrementAndGet(),
                System.currentTimeMillis(),
                ErrorLogEntry.Category.OTHER,
                source,
                reason,
                false,
                null,
                null
        ));
    }

    private void appendEntry(@NonNull ErrorLogEntry rawEntry) {
        synchronized (lock) {
            if (!enabled) {
                return;
            }
            ErrorLogEntry entry = fitWithinBudget(rawEntry);
            int entryLen = entry.getCharLength();
            while (!entries.isEmpty() && currentTotalChars + entryLen > maxTotalChars) {
                ErrorLogEntry evicted = entries.pollFirst();
                if (evicted != null) {
                    currentTotalChars = Math.max(0, currentTotalChars - evicted.getCharLength());
                }
            }
            if (entryLen <= maxTotalChars) {
                entries.addLast(entry);
                currentTotalChars += entryLen;
            }
        }
        notifyListeners();
    }

    @NonNull
    private ErrorLogEntry fitWithinBudget(@NonNull ErrorLogEntry entry) {
        android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        if (entry.getCharLength(ctx) <= maxTotalChars) {
            return entry;
        }
        int categoryLen = entry.category.getDisplayName(ctx).length();
        int remaining = Math.max(0, maxTotalChars - categoryLen);

        String rawSource = entry.getSource(ctx);
        String clippedSource = clipText(rawSource, Math.min(rawSource.length(), Math.max(0, remaining / 4)));
        UiText sourceOut = (clippedSource.equals(rawSource)) ? entry.sourceText : UiText.raw(clippedSource);
        remaining = Math.max(0, remaining - clippedSource.length());

        String rawMessage = entry.getMessage(ctx);
        String orig = entry.originalText;
        String trans = entry.translatedText;

        String safeOrig = orig != null ? orig : "";
        String safeTrans = trans != null ? trans : "";
        String clippedMessage;
        if (orig == null && trans == null) {
            clippedMessage = clipText(rawMessage, remaining);
        } else {
            int msgCap = safeOrig.isEmpty() && safeTrans.isEmpty()
                    ? remaining
                    : Math.min(rawMessage.length(), Math.max(0, remaining / 3));
            clippedMessage = clipText(rawMessage, msgCap);
            int payloadBudget = Math.max(0, remaining - clippedMessage.length());

            int origLen = safeOrig.length();
            int transLen = safeTrans.length();
            if (origLen + transLen > payloadBudget) {
                int half = payloadBudget / 2;
                int origBudget;
                int transBudget;
                if (origLen <= half) {
                    origBudget = origLen;
                    transBudget = payloadBudget - origLen;
                } else if (transLen <= payloadBudget - half) {
                    transBudget = transLen;
                    origBudget = payloadBudget - transLen;
                } else {
                    origBudget = payloadBudget - half;
                    transBudget = half;
                }
                orig = clipText(safeOrig, origBudget);
                trans = clipText(safeTrans, transBudget);
            }
        }
        UiText messageOut = (clippedMessage.equals(rawMessage)) ? entry.messageText : UiText.raw(clippedMessage);

        return new ErrorLogEntry(
                entry.id,
                entry.timestampMs,
                entry.category,
                sourceOut,
                messageOut,
                entry.aggregationFailure,
                orig,
                trans
        );
    }

    @NonNull
    private static String getTruncatedSuffix() {
        android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
        return (ctx != null)
                ? ctx.getString(io.github.lecret4.zreader.R.string.error_log_truncated_suffix)
                : "...(truncated)";
    }

    @NonNull
    private static String clipText(@Nullable String text, int maxLen) {
        if (text == null || maxLen <= 0) {
            return "";
        }
        if (text.length() <= maxLen) {
            return text;
        }
        String suffix = getTruncatedSuffix();
        if (maxLen <= suffix.length()) {
            return text.substring(0, maxLen);
        }
        return text.substring(0, maxLen - suffix.length()) + suffix;
    }

    @NonNull
    private static UiText buildConciseReason(@Nullable UiText primaryMessage,
                                             @Nullable Throwable throwable,
                                             @NonNull UiText fallback) {
        if (primaryMessage != null && !primaryMessage.isEmpty()) {
            if (primaryMessage.isResource()) {
                return primaryMessage;
            }
            String msg = normalizeSingleParagraph(primaryMessage.getRawText());
            if (!msg.isEmpty()) {
                return UiText.raw(clipText(msg, MAX_CONCISE_REASON_CHARS));
            }
        }
        if (throwable != null) {
            String exMsg = normalizeSingleParagraph(throwable.getMessage());
            String cls = throwable.getClass().getSimpleName();
            String msg;
            if (!exMsg.isEmpty()) {
                msg = cls + ": " + exMsg;
            } else {
                Throwable cause = throwable.getCause();
                String causeMsg = cause != null ? normalizeSingleParagraph(cause.getMessage()) : "";
                msg = !causeMsg.isEmpty() ? (cls + ": " + causeMsg) : cls;
            }
            return UiText.raw(clipText(msg, MAX_CONCISE_REASON_CHARS));
        }
        return fallback;
    }

    @NonNull
    private static UiText buildOtherExceptionReason(@Nullable UiText primaryMessage,
                                                    @Nullable Throwable throwable) {
        if (primaryMessage != null && primaryMessage.isResource() && throwable == null) {
            return primaryMessage;
        }
        String resolvedPrimary = primaryMessage != null
                ? primaryMessage.resolveOrNullContext(io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext())
                : "";
        String msg = normalizeSingleParagraph(resolvedPrimary);
        if (throwable == null) {
            if (msg.isEmpty()) {
                return UiText.res(io.github.lecret4.zreader.R.string.error_reason_unknown);
            }
            return UiText.raw(clipText(msg, MAX_CONCISE_REASON_CHARS));
        }
        String cls = throwable.getClass().getSimpleName();
        String exMsg = normalizeSingleParagraph(throwable.getMessage());
        String combined;
        if (msg.isEmpty()) {
            combined = exMsg.isEmpty() ? cls : (cls + ": " + exMsg);
        } else if (exMsg.isEmpty() || msg.contains(exMsg)) {
            combined = msg + " (" + cls + ")";
        } else {
            combined = msg + " (" + cls + ": " + exMsg + ")";
        }
        return UiText.raw(clipText(combined, MAX_CONCISE_REASON_CHARS));
    }

    @NonNull
    private static String normalizeSingleParagraph(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.replace('\r', ' ').replace('\n', ' ').trim();
        return trimmed.replaceAll("\\s{2,}", " ");
    }

    private static boolean isCancellation(@Nullable Throwable throwable) {
        Throwable cursor = throwable;
        int depth = 0;
        while (cursor != null && depth < 5) {
            if (cursor instanceof CancellationException) {
                return true;
            }
            cursor = cursor.getCause();
            depth++;
        }
        return false;
    }

    @NonNull
    public static String joinLines(@Nullable List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            String item = lines.get(i);
            if (item != null) {
                sb.append(item);
            }
        }
        return sb.toString();
    }

    @NonNull
    public String formatAllForClipboard() {
        return formatAllForClipboard(null);
    }

    @NonNull
    public String formatAllForClipboard(@Nullable android.content.Context context) {
        List<ErrorLogEntry> snapshot = getEntriesSnapshot();
        if (snapshot.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < snapshot.size(); i++) {
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append(snapshot.get(i).formatForClipboard(context));
        }
        return sb.toString();
    }

    private void notifyListeners() {
        for (Listener listener : listeners) {
            try {
                listener.onErrorLogsChanged();
            } catch (Throwable ignored) {
            }
        }
    }
}
