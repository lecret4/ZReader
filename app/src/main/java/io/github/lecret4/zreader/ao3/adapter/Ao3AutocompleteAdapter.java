package io.github.lecret4.zreader.ao3.adapter;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 智能联想补全列表适配器 (Ao3AutocompleteAdapter)
 */
public class Ao3AutocompleteAdapter extends RecyclerView.Adapter<Ao3AutocompleteAdapter.SuggestionViewHolder> {

    public interface OnSuggestionClickListener {
        void onSuggestionClick(Ao3Suggestion suggestion);
    }

    private final Context context;
    private final List<Ao3Suggestion> suggestions = new ArrayList<>();
    private String currentQuery = "";
    private ThemePalette currentPalette;
    private OnSuggestionClickListener clickListener;

    public Ao3AutocompleteAdapter(@NonNull Context context) {
        this.context = context;
    }

    public void setClickListener(OnSuggestionClickListener clickListener) {
        this.clickListener = clickListener;
    }

    public void setSuggestions(List<Ao3Suggestion> list, String query) {
        this.suggestions.clear();
        if (list != null) {
            this.suggestions.addAll(list);
        }
        this.currentQuery = query != null ? query.trim() : "";
        notifyDataSetChanged();
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public SuggestionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_ao3_autocomplete, parent, false);
        return new SuggestionViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SuggestionViewHolder holder, int position) {
        Ao3Suggestion item = suggestions.get(position);
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;

        // 1. 类型徽章 (统一从主题调色盘取色，消除硬编码刺眼杂色)
        holder.tvType.setText(item.getLabel().resolve(context));
        GradientDrawable typeBg = new GradientDrawable();
        typeBg.setCornerRadius(4 * density);
        typeBg.setColor(palette.surfaceBg);
        typeBg.setStroke((int) (1 * density), palette.divider);
        holder.tvType.setTextColor("relationship".equalsIgnoreCase(item.getType()) ? palette.primaryText : palette.textSecondary);
        holder.tvType.setBackground(typeBg);

        // 2. 补全文本 (高亮匹配前缀)
        holder.tvText.setText(highlightMatch(item.getText(), currentQuery, palette.accent));
        holder.tvText.setTextColor(palette.primaryText);

        // 3. 作品基数
        holder.tvCount.setText(item.getCountText());
        holder.tvCount.setTextColor(palette.textMuted);

        // 4. 点击
        holder.itemView.setOnClickListener(v -> {
            if (clickListener != null) {
                clickListener.onSuggestionClick(item);
            }
        });
    }

    private CharSequence highlightMatch(String fullText, String query, int accentColor) {
        if (query == null || query.trim().isEmpty()) {
            return fullText;
        }
        SpannableString spannable = new SpannableString(fullText);
        try {
            Pattern pattern = Pattern.compile(Pattern.quote(query.trim()), Pattern.CASE_INSENSITIVE);
            Matcher matcher = pattern.matcher(fullText);
            boolean matched = false;
            while (matcher.find()) {
                matched = true;
                int start = matcher.start();
                int end = matcher.end();
                spannable.setSpan(new ForegroundColorSpan(accentColor), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return matched ? spannable : fullText;
        } catch (Exception e) {
            return fullText;
        }
    }

    @Override
    public int getItemCount() {
        return suggestions.size();
    }

    public static class SuggestionViewHolder extends RecyclerView.ViewHolder {
        TextView tvType;
        TextView tvText;
        TextView tvCount;

        public SuggestionViewHolder(@NonNull View itemView) {
            super(itemView);
            tvType = itemView.findViewById(R.id.tv_suggest_type);
            tvText = itemView.findViewById(R.id.tv_suggest_text);
            tvCount = itemView.findViewById(R.id.tv_suggest_count);
        }
    }
}
