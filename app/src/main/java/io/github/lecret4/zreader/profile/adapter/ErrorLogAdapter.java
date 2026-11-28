package io.github.lecret4.zreader.profile.adapter;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.log.ErrorLogEntry;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 运行期错误日志列表适配器。
 */
public class ErrorLogAdapter extends RecyclerView.Adapter<ErrorLogAdapter.ViewHolder> {

    private static final int COLLAPSED_PAYLOAD_MAX_LINES = 8;
    private static final int EXPAND_THRESHOLD_CHARS = 240;

    public interface OnCopyClickListener {
        void onCopyEntry(@NonNull ErrorLogEntry entry);
    }

    private final List<ErrorLogEntry> items = new ArrayList<>();
    private final Set<Long> expandedIds = new HashSet<>();
    @Nullable
    private ThemePalette palette;
    @Nullable
    private OnCopyClickListener copyClickListener;

    public void setCopyClickListener(@Nullable OnCopyClickListener listener) {
        this.copyClickListener = listener;
    }

    public void setPalette(@Nullable ThemePalette palette) {
        this.palette = palette;
        notifyDataSetChanged();
    }

    public void setItems(@NonNull List<ErrorLogEntry> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_error_log, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ErrorLogEntry entry = items.get(position);
        android.content.Context ctx = holder.itemView.getContext();
        float density = holder.itemView.getResources().getDisplayMetrics().density;
        ThemePalette p = (palette != null) ? palette : ThemePalette.getDefaultApp();

        holder.tvCategory.setText(entry.category.getDisplayName(ctx));
        holder.tvAggregationBadge.setVisibility(entry.aggregationFailure ? View.VISIBLE : View.GONE);
        holder.tvTime.setText(entry.formatTimestamp());

        String src = entry.getSource(ctx);
        if (!src.isEmpty()) {
            holder.tvSource.setVisibility(View.VISIBLE);
            holder.tvSource.setText(src);
        } else {
            holder.tvSource.setVisibility(View.GONE);
        }

        holder.tvMessage.setText(entry.getMessage(ctx));

        boolean hasPayload = entry.originalText != null || entry.translatedText != null;
        if (hasPayload) {
            holder.layoutPayload.setVisibility(View.VISIBLE);
            String emptyVal = ctx.getString(R.string.error_log_empty_value);
            String orig = (entry.originalText != null && !entry.originalText.isEmpty()) ? entry.originalText : emptyVal;
            String trans = (entry.translatedText != null && !entry.translatedText.isEmpty()) ? entry.translatedText : emptyVal;
            holder.tvOriginalText.setText(orig);
            holder.tvTranslatedText.setText(trans);

            boolean collapsible = orig.length() > EXPAND_THRESHOLD_CHARS
                    || trans.length() > EXPAND_THRESHOLD_CHARS
                    || countLines(orig) > COLLAPSED_PAYLOAD_MAX_LINES
                    || countLines(trans) > COLLAPSED_PAYLOAD_MAX_LINES;
            boolean expanded = expandedIds.contains(entry.id);

            holder.tvOriginalText.setMaxLines(collapsible && !expanded ? COLLAPSED_PAYLOAD_MAX_LINES : Integer.MAX_VALUE);
            holder.tvTranslatedText.setMaxLines(collapsible && !expanded ? COLLAPSED_PAYLOAD_MAX_LINES : Integer.MAX_VALUE);

            if (collapsible) {
                holder.btnToggleExpand.setVisibility(View.VISIBLE);
                holder.btnToggleExpand.setText(expanded ? R.string.error_log_collapse : R.string.error_log_expand_full);
                holder.btnToggleExpand.setOnClickListener(v -> {
                    if (expandedIds.contains(entry.id)) {
                        expandedIds.remove(entry.id);
                    } else {
                        expandedIds.add(entry.id);
                    }
                    int pos = holder.getAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        notifyItemChanged(pos);
                    }
                });
            } else {
                holder.btnToggleExpand.setVisibility(View.GONE);
                holder.btnToggleExpand.setOnClickListener(null);
            }
        } else {
            holder.layoutPayload.setVisibility(View.GONE);
            holder.btnToggleExpand.setOnClickListener(null);
        }

        applyItemTheme(holder, entry, p, density);

        TouchEffectHelper.attach(holder.btnCopy, TouchEffectHelper.SCALE_BUTTON, v -> {
            if (copyClickListener != null) {
                copyClickListener.onCopyEntry(entry);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private void applyItemTheme(@NonNull ViewHolder holder,
                                @NonNull ErrorLogEntry entry,
                                @NonNull ThemePalette p,
                                float density) {
        if (holder.card != null) {
            holder.card.setCardBackgroundColor(p.cardBg);
            holder.card.setStrokeColor(p.divider);
        }

        GradientDrawable categoryBg = new GradientDrawable();
        categoryBg.setCornerRadius(6 * density);
        int categoryFg;
        if (entry.category == ErrorLogEntry.Category.TRANSLATION) {
            categoryBg.setColor(p.accentSecondary);
            categoryFg = p.accent;
        } else if (entry.category == ErrorLogEntry.Category.NETWORK) {
            categoryBg.setColor(ThemePalette.blendColors(p.cardBg, p.errorInfo, 0.14f));
            categoryFg = p.errorInfo;
        } else {
            categoryBg.setColor(p.surfaceBg);
            categoryFg = p.textSecondary;
        }
        holder.tvCategory.setBackground(categoryBg);
        holder.tvCategory.setTextColor(categoryFg);

        if (entry.aggregationFailure) {
            GradientDrawable aggBg = new GradientDrawable();
            aggBg.setCornerRadius(6 * density);
            aggBg.setColor(ThemePalette.blendColors(p.cardBg, p.errorInfo, 0.14f));
            holder.tvAggregationBadge.setBackground(aggBg);
            holder.tvAggregationBadge.setTextColor(p.errorInfo);
        }

        holder.tvTime.setTextColor(p.textMuted);
        holder.btnCopy.setImageTintList(ColorStateList.valueOf(p.textSecondary));
        holder.tvSource.setTextColor(p.primaryText);
        holder.tvMessage.setTextColor(p.textSecondary);

        if (holder.layoutPayload.getVisibility() == View.VISIBLE) {
            holder.tvOriginalLabel.setTextColor(p.textSecondary);
            holder.tvTranslatedLabel.setTextColor(p.textSecondary);
            holder.btnToggleExpand.setTextColor(p.accent);

            GradientDrawable origBg = new GradientDrawable();
            origBg.setCornerRadius(10 * density);
            origBg.setColor(p.surfaceBg);
            origBg.setStroke(Math.max(1, Math.round(1f * density)), p.divider);
            holder.tvOriginalText.setBackground(origBg);
            holder.tvOriginalText.setTextColor(p.primaryText);

            GradientDrawable transBg = new GradientDrawable();
            transBg.setCornerRadius(10 * density);
            transBg.setColor(p.surfaceBg);
            transBg.setStroke(Math.max(1, Math.round(1f * density)), p.divider);
            holder.tvTranslatedText.setBackground(transBg);
            holder.tvTranslatedText.setTextColor(p.primaryText);
        }
    }

    private static int countLines(@NonNull String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView tvCategory;
        final TextView tvAggregationBadge;
        final TextView tvTime;
        final ImageButton btnCopy;
        final TextView tvSource;
        final TextView tvMessage;
        final View layoutPayload;
        final TextView tvOriginalLabel;
        final TextView btnToggleExpand;
        final TextView tvOriginalText;
        final TextView tvTranslatedLabel;
        final TextView tvTranslatedText;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_error_log_item);
            tvCategory = itemView.findViewById(R.id.tv_error_log_category);
            tvAggregationBadge = itemView.findViewById(R.id.tv_error_log_aggregation_badge);
            tvTime = itemView.findViewById(R.id.tv_error_log_time);
            btnCopy = itemView.findViewById(R.id.btn_error_log_item_copy);
            tvSource = itemView.findViewById(R.id.tv_error_log_source);
            tvMessage = itemView.findViewById(R.id.tv_error_log_message);
            layoutPayload = itemView.findViewById(R.id.layout_error_log_payload);
            tvOriginalLabel = itemView.findViewById(R.id.tv_error_log_original_label);
            btnToggleExpand = itemView.findViewById(R.id.btn_error_log_toggle_expand);
            tvOriginalText = itemView.findViewById(R.id.tv_error_log_original_text);
            tvTranslatedLabel = itemView.findViewById(R.id.tv_error_log_translated_label);
            tvTranslatedText = itemView.findViewById(R.id.tv_error_log_translated_text);
        }
    }
}
