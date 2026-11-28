package io.github.lecret4.zreader.reader.ao3.node;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import io.github.lecret4.zreader.R;

/**
 * AO3 块引用样式视图持有者 (Ao3QuoteViewHolder)
 * 复用于 Summary、Work Notes、Chapter Notes 以及 Chapter End Notes 等引用附注卡片。
 * 支持在 layoutQuoteParagraphs 容器内对多段文本进行自适应排版，段落间距实时生效。
 */
public class Ao3QuoteViewHolder extends Ao3ViewHolder {

    public final TextView tvQuoteTitle;
    public final View viewQuoteBar;
    public final LinearLayout layoutQuoteParagraphs;
    public final TextView tvQuoteText;

    public Ao3QuoteViewHolder(@NonNull View itemView) {
        super(itemView);
        tvQuoteTitle = itemView.findViewById(R.id.tv_ao3_quote_title);
        viewQuoteBar = itemView.findViewById(R.id.view_quote_bar);
        layoutQuoteParagraphs = itemView.findViewById(R.id.layout_quote_paragraphs);
        tvQuoteText = itemView.findViewById(R.id.tv_ao3_quote_text);
    }
}
