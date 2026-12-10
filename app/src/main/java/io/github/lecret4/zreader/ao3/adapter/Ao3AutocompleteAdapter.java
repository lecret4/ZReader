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
import io.github.lecret4.zreader.ao3.data.Ao3AutocompleteEngine;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.common.text.UiText;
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
        void onSuggestionClick(@NonNull Ao3AutocompleteEngine.SuggestionItem item);
    }

    private final Context context;
    private final List<Ao3AutocompleteEngine.SuggestionItem> items = new ArrayList<>();
    private String currentQuery = "";
    private ThemePalette currentPalette;
    private OnSuggestionClickListener clickListener;

    public Ao3AutocompleteAdapter(@NonNull Context context) {
        this.context = context;
    }

    public void setClickListener(OnSuggestionClickListener clickListener) {
        this.clickListener = clickListener;
    }

    public void setSuggestions(List<Ao3AutocompleteEngine.SuggestionItem> list, String query) {
        this.items.clear();
        if (list != null) {
            this.items.addAll(list);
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
        Ao3AutocompleteEngine.SuggestionItem item = items.get(position);
        Ao3FilterCondition condition = item.getCondition();
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = context.getResources().getDisplayMetrics().density;

        // 1. 类型徽章（包含态与排除态仅通过颜色/描边区分，文案统一展示纯类型名）
        holder.tvType.setText(condition.getTypeLabel().resolve(context));
        GradientDrawable typeBg = new GradientDrawable();
        typeBg.setCornerRadius(4 * density);
        typeBg.setColor(palette.surfaceBg);
        boolean isExcluded = condition.isExcluded();
        int strokeWidth = Math.max(1, Math.round((isExcluded ? 1.2f : 1.0f) * density));
        typeBg.setStroke(strokeWidth, isExcluded ? palette.errorInfo : palette.divider);
        int badgeTextColor;
        if (isExcluded) {
            badgeTextColor = palette.errorInfo;
        } else if (condition.getType() == Ao3FilterCondition.Type.RELATIONSHIP) {
            badgeTextColor = palette.primaryText;
        } else {
            badgeTextColor = palette.textSecondary;
        }
        holder.tvType.setTextColor(badgeTextColor);
        holder.tvType.setBackground(typeBg);

        // 2. 补全文本（高亮匹配输入词）
        String valueText = condition.getValueDisplayText().resolve(context);
        holder.tvText.setText(highlightMatch(valueText, currentQuery, palette.accent));
        holder.tvText.setTextColor(palette.primaryText);

        // 3. 右侧来源/冲突替换标识
        UiText sourceHint = item.buildSourceHint();
        String hintStr = sourceHint.resolveOrNullContext(context);
        if (!hintStr.isEmpty() && item.isConflictsWithActive() && (item.isFromFavorite() || item.isFromHistory())) {
            hintStr = hintStr + " · " + context.getString(R.string.ao3_suggest_replace_hint);
        }
        if (hintStr.isEmpty()) {
            holder.tvCount.setVisibility(View.GONE);
            holder.tvCount.setText("");
        } else {
            holder.tvCount.setVisibility(View.VISIBLE);
            holder.tvCount.setText(hintStr);
        }
        if (item.isFromFavorite()) {
            holder.tvCount.setTextColor(palette.accent);
        } else if (item.isConflictsWithActive()) {
            holder.tvCount.setTextColor(palette.textSecondary);
        } else {
            holder.tvCount.setTextColor(palette.textMuted);
        }

        // 4. 点击应用条件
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
        String targetQuery = query.trim();
        CharSequence direct = applyHighlight(fullText, targetQuery, accentColor);
        if (direct != null) {
            return direct;
        }
        String stripped = Ao3AutocompleteEngine.stripExcludePrefix(targetQuery);
        if (!stripped.isEmpty() && !stripped.equalsIgnoreCase(targetQuery)) {
            CharSequence strippedMatch = applyHighlight(fullText, stripped, accentColor);
            if (strippedMatch != null) {
                return strippedMatch;
            }
        }
        return fullText;
    }

    private CharSequence applyHighlight(String fullText, String term, int accentColor) {
        try {
            Pattern pattern = Pattern.compile(Pattern.quote(term), Pattern.CASE_INSENSITIVE);
            Matcher matcher = pattern.matcher(fullText);
            if (!matcher.find()) {
                return null;
            }
            SpannableString spannable = new SpannableString(fullText);
            do {
                int start = matcher.start();
                int end = matcher.end();
                spannable.setSpan(new ForegroundColorSpan(accentColor), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } while (matcher.find());
            return spannable;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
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
