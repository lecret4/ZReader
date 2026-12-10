package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * AO3 分页按钮与省略号统一样式工具。
 * 职责：保证大页码（3~6 位及以上）时按钮按文本宽度横向平滑撑开并严格单行居中对齐，
 * 避免固定正方形宽度导致文本折行、底部裁切与基线偏移。
 */
public final class Ao3PaginationHelper {

    private Ao3PaginationHelper() {
    }

    /**
     * 创建并配置页码按钮的基础排版参数（最小宽度 32dp，固定高度 32dp，单行居中不折行）。
     */
    @NonNull
    public static TextView createBasePageNumberButton(@NonNull Context context, int pageNum, float density) {
        TextView btn = new TextView(context);
        int heightPx = Math.round(32f * density);
        int padHPx = Math.round(6f * density);
        int marginPx = Math.round(2f * density);

        btn.setText(String.valueOf(pageNum));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setMaxLines(1);
        btn.setIncludeFontPadding(false);
        btn.setMinWidth(heightPx);
        btn.setMinimumWidth(heightPx);
        btn.setPadding(padHPx, 0, padHPx, 0);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, heightPx);
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.setMargins(marginPx, 0, marginPx, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    /**
     * 创建与页码按钮等高垂直居中的分页省略号视图。
     */
    @NonNull
    public static TextView createBaseEllipsisView(@NonNull Context context, int textColor, float density) {
        TextView ellipsis = new TextView(context);
        int heightPx = Math.round(32f * density);
        int padHPx = Math.round(4f * density);

        ellipsis.setText("…");
        ellipsis.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        ellipsis.setTextColor(textColor);
        ellipsis.setGravity(Gravity.CENTER);
        ellipsis.setSingleLine(true);
        ellipsis.setMaxLines(1);
        ellipsis.setIncludeFontPadding(false);
        ellipsis.setPadding(padHPx, 0, padHPx, 0);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, heightPx);
        lp.gravity = Gravity.CENTER_VERTICAL;
        ellipsis.setLayoutParams(lp);
        return ellipsis;
    }
}
