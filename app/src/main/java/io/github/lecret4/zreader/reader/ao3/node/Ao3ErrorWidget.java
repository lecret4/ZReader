package io.github.lecret4.zreader.reader.ao3.node;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.reader.engine.PlainTextRenderEngine;
import io.github.lecret4.zreader.util.AppServices;

import java.util.Locale;

/**
 * AO3 翻译错误视图与交互组件 (Ao3ErrorWidget)
 * 职责：
 * 1. 提炼底层错误描述为极致简短的错误短语；
 * 2. 构造与双语对照排版位置严格对齐的错误原因与重试图标行；
 * 3. 封装统一的重试交互分发，点击错误行即刻触发阅读器全局错误清空与目标节点插队特权重试（不弹 Toast）。
 */
public final class Ao3ErrorWidget {

    public static final String RETRY_ICON = "⟳";

    private Ao3ErrorWidget() {}

    /**
     * 将底层抛出的原始异常或详细报错信息提炼为结构化精简错误描述；若为空则仅表示通用失败标题。
     */
    @Nullable
    public static UiText classifyConciseError(@Nullable String rawError) {
        if (rawError == null || rawError.trim().isEmpty()) {
            return null;
        }
        String msg = rawError.trim();
        // 若为多行异常，仅取首行核心描述
        int newlineIdx = msg.indexOf('\n');
        if (newlineIdx >= 0) {
            msg = msg.substring(0, newlineIdx).trim();
        }
        // 剔除 Java 异常类名前缀 (如 io.github.lecret4.zreader...SlotMismatchException: )
        msg = msg.replaceFirst("^[a-zA-Z0-9_.]+(?:Exception|Error):\\s*", "");

        // 剔除已有的 "翻译失败[:：\s]*" / "Translation failed[:\s]*" 等前缀，避免重复拼接
        msg = msg.replaceFirst("(?i)^(?:翻译失败|翻译错误|Translation\\s+failed|Translation\\s+error)[:：\\s]*", "").trim();

        if (msg.isEmpty()) {
            return null;
        }

        String rawLower = rawError.toLowerCase(Locale.ROOT);
        if (rawLower.contains("'message' is not set")
                || rawLower.contains("content_filter")
                || rawLower.contains("content management policy")
                || rawLower.contains("safety filter")
                || msg.contains("内容安全过滤")) {
            return UiText.res(R.string.trans_concise_content_filter);
        } else if (rawLower.contains("429") || rawLower.contains("ratelimit") || rawLower.contains("rate limit")
                || rawLower.contains("quota") || rawLower.contains("too many requests")
                || msg.contains("配额") || msg.contains("频率")) {
            return UiText.res(R.string.trans_concise_429);
        } else if (rawLower.contains("401") || rawLower.contains("unauthorized") || rawLower.contains("api key") || msg.contains("密钥")) {
            return UiText.res(R.string.trans_concise_401);
        } else if (rawLower.contains("403") || rawLower.contains("permission")) {
            return UiText.res(R.string.trans_concise_403);
        } else if (rawLower.contains("404") || rawLower.contains("notfound") || rawLower.contains("not found")) {
            return UiText.res(R.string.trans_concise_404);
        } else if (rawLower.contains("500") || rawLower.contains("502") || rawLower.contains("503") || rawLower.contains("504") || rawLower.contains("server")) {
            return UiText.res(R.string.trans_concise_500);
        } else if (rawLower.contains("timeout") || rawLower.contains("timed out") || msg.contains("超时")) {
            return UiText.res(R.string.trans_concise_timeout);
        } else if (rawLower.contains("unknownhost") || rawLower.contains("connectexception")
                || rawLower.contains("unable to resolve host") || rawLower.contains("network")
                || rawLower.contains("connection") || rawLower.contains("dns")
                || msg.contains("网络") || msg.contains("连接")) {
            return UiText.res(R.string.trans_concise_network);
        } else if (msg.contains("离线语言模型") || msg.contains("语言包") || msg.contains("未下载")
                || rawLower.contains("offline language") || rawLower.contains("not downloaded")
                || rawLower.contains("language pack") || rawLower.contains("model")) {
            return UiText.res(R.string.trans_concise_model_missing);
        } else {
            // 保留原始具体错误描述（若过长截断至 40 字符并加省略号）
            String detail = (msg.length() > 40) ? (msg.substring(0, 37) + "...") : msg;
            return UiText.raw(detail);
        }
    }

    /**
     * 将底层抛出的原始异常或详细报错信息提炼为统一格式的错误信息
     */
    @NonNull
    public static String formatConciseError(@Nullable String rawError) {
        return formatConciseError(null, rawError);
    }

    @NonNull
    public static String formatConciseError(@Nullable Context context, @Nullable String rawError) {
        Context ctx = (context != null) ? context : AppServices.getLocalizedAppContext();
        UiText detail = classifyConciseError(rawError);
        if (detail == null) {
            return ctx != null ? ctx.getString(R.string.trans_status_failed) : "Translation failed";
        }
        return UiText.res(R.string.trans_status_failed_with_reason, detail).resolveOrNullContext(ctx);
    }

    /**
     * 创建独立的换行错误视图 (显示极为简短的错误原因 + 重试图标)
     */
    @NonNull
    public static TextView createErrorLineView(@NonNull Context context,
                                               @NonNull Ao3TypographyStyler styler,
                                               @Nullable String errorInfo,
                                               @Nullable Runnable onRetry) {
        TextView tv = new TextView(context);
        String text = formatConciseError(context, errorInfo) + "   " + RETRY_ICON;
        tv.setText(text);
        tv.setTextColor(styler.palette.errorInfo);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(12f, styler.baseFontSize * 0.75f));
        styler.applyTypeface(tv, Typeface.NORMAL);
        tv.setLineSpacing(0f, 1.35f);
        tv.setLetterSpacing(styler.letterSpacing);

        // 设置点击事件（点击错误行与重试图标触发全量清空与特权重试，不弹 Toast）
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnClickListener(v -> {
            if (onRetry != null) {
                onRetry.run();
            }
        });

        Ao3ViewHolder.applyCleanTypography(tv);
        return tv;
    }

    public static TextView createErrorLineView(@NonNull Context context,
                                               @NonNull Ao3TypographyStyler styler,
                                               @NonNull Ao3Node node,
                                               @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        return createErrorLineView(context, styler, node.getErrorInfo(), () -> {
            if (listener != null) {
                listener.onRetryTranslation(node);
            }
        });
    }

    /**
     * 为正文段落 layoutLoading 绑定错误视图
     */
    public static void bindParagraphError(@NonNull ViewGroup container,
                                          @NonNull Ao3TypographyStyler styler,
                                          @NonNull Ao3Node node,
                                          @Nullable PlainTextRenderEngine.OnChapterActionListener listener) {
        container.removeAllViews();
        TextView errorView = createErrorLineView(container.getContext(), styler, node, listener);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        flp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        errorView.setLayoutParams(flp);
        container.addView(errorView);
        container.setVisibility(View.VISIBLE);
    }
}
