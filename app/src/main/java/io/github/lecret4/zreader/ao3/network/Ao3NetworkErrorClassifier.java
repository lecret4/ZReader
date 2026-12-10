package io.github.lecret4.zreader.ao3.network;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.text.UiText;
import io.github.lecret4.zreader.util.AppServices;

import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

/**
 * AO3 网络异常分诊与语义翻译器 (Ao3NetworkErrorClassifier)
 * 职责：
 * 针对国内网络环境特点，将底层 OkHttp/Java 网络异常与 HTTP 响应码
 * 精准归类，并翻译为通俗易懂、具有明确行动指引的用户提示文案。
 */
public class Ao3NetworkErrorClassifier {

    /**
     * 将底层 Throwable 转换为用户友好的错误诊断信息
     */
    @NonNull
    public static String classify(@Nullable Throwable t) {
        return classifyToUiText(t).resolveOrNullContext(AppServices.getLocalizedAppContext());
    }

    @NonNull
    public static String classify(@Nullable android.content.Context context, @Nullable Throwable t) {
        return classifyToUiText(t).resolveOrNullContext(context);
    }

    @NonNull
    public static UiText classifyToUiText(@Nullable Throwable t) {
        if (t == null) {
            return UiText.res(R.string.ao3_err_unknown_network);
        }

        if (t instanceof Ao3RateLimiter.Ao3RateLimitException) {
            Ao3RateLimiter.Ao3RateLimitException rle = (Ao3RateLimiter.Ao3RateLimitException) t;
            if (rle.getUiText() != null) {
                return rle.getUiText();
            }
            return (t.getMessage() != null && !t.getMessage().isEmpty())
                    ? UiText.raw(t.getMessage())
                    : UiText.res(R.string.ao3_err_rate_limited_default);
        }

        if (t instanceof Ao3HasUiText) {
            return ((Ao3HasUiText) t).getUiText();
        }

        String msg = t.getMessage();
        if (t instanceof UnknownHostException) {
            return UiText.res(R.string.ao3_err_no_network);
        }

        if (t instanceof SocketTimeoutException) {
            return UiText.res(R.string.ao3_err_timeout);
        }

        if (t instanceof SSLHandshakeException || t instanceof SSLException ||
                t instanceof ConnectException || t instanceof SocketException) {
            return UiText.res(R.string.ao3_err_ssl_handshake);
        }

        if (msg != null && !msg.trim().isEmpty()) {
            return UiText.raw(msg.trim());
        }

        return UiText.res(R.string.ao3_err_connection_interrupted);
    }

    /**
     * 针对 HTTP 状态码与响应体进行语义分类
     */
    @NonNull
    public static String classifyHttpStatus(int statusCode, @Nullable String responseBody) {
        return classifyHttpStatusToUiText(statusCode, responseBody).resolveOrNullContext(AppServices.getLocalizedAppContext());
    }

    @NonNull
    public static UiText classifyHttpStatusToUiText(int statusCode, @Nullable String responseBody) {
        if (statusCode == 429) {
            return UiText.res(R.string.ao3_err_http_429);
        }

        if (Ao3CloudflareSolver.isCloudflareChallenge(statusCode, responseBody)) {
            return UiText.res(R.string.ao3_err_cloudflare_http, statusCode);
        }

        if (responseBody != null && (responseBody.contains("Archive of Our Own is currently down for maintenance")
                || responseBody.contains("AO3 is currently down for maintenance")
                || responseBody.contains("down for maintenance"))) {
            return UiText.res(R.string.ao3_err_maintenance);
        }

        if (statusCode == 404) {
            return UiText.res(R.string.ao3_err_not_found_404);
        }

        if (statusCode >= 500) {
            return UiText.res(R.string.ao3_err_server_5xx, statusCode);
        }

        return UiText.res(R.string.ao3_err_http_status, statusCode);
    }

    /**
     * 异常可选实现的本地化文本接口。
     */
    public interface Ao3HasUiText {
        @NonNull
        UiText getUiText();
    }
}
