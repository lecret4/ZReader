package io.github.lecret4.zreader.profile.adapter;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3LaterKudosManager;
import io.github.lecret4.zreader.ao3.data.LaterKudosItem;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.shelf.FootprintActionHelper;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * 稍后再赞队列适配器 (LaterKudosAdapter)
 */
public class LaterKudosAdapter extends RecyclerView.Adapter<LaterKudosAdapter.ViewHolder> {

    public interface OnItemActionListener {
        void onCancelItem(@NonNull LaterKudosItem item);
        void onRetryItem(@NonNull LaterKudosItem item);
    }

    private final List<LaterKudosItem> items = new ArrayList<>();
    @Nullable
    private Ao3LaterKudosManager manager;
    @Nullable
    private ThemePalette palette;
    @Nullable
    private OnItemActionListener actionListener;

    public void setManager(@Nullable Ao3LaterKudosManager manager) {
        this.manager = manager;
    }

    public void setActionListener(@Nullable OnItemActionListener listener) {
        this.actionListener = listener;
    }

    public void setPalette(@Nullable ThemePalette palette) {
        this.palette = palette;
        notifyDataSetChanged();
    }

    public void setItems(@NonNull List<LaterKudosItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_later_kudos, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        LaterKudosItem item = items.get(position);
        float density = holder.itemView.getResources().getDisplayMetrics().density;
        ThemePalette p = (palette != null) ? palette : ThemePalette.getDefault();

        holder.tvRank.setText("#" + (position + 1));
        holder.tvTitle.setText(item.getWorkTitle());

        StringBuilder meta = new StringBuilder();
        meta.append("Work #").append(item.getWorkId());
        if (item.getAuthor() != null && !item.getAuthor().isEmpty()) {
            meta.append(" · ").append(item.getAuthor());
        }
        meta.append(" · ").append(FootprintActionHelper.formatRelativeTimeText(item.getUpdatedAt()).resolve(holder.itemView.getContext()));
        holder.tvMeta.setText(meta.toString());

        String err = item.getLastErrorMessage();
        if (err != null && !err.isEmpty()) {
            holder.tvError.setVisibility(View.VISIBLE);
            holder.tvError.setText(holder.itemView.getContext().getString(R.string.later_kudos_recent_reason_prefix, err));
        } else {
            holder.tvError.setVisibility(View.GONE);
        }

        boolean isRetrying = manager != null && manager.isItemRetrying(item.getWorkId());
        resetButtonPressState(holder.btnCancel);
        resetButtonPressState(holder.btnRetry);

        holder.tvStatusBadge.setVisibility(isRetrying ? View.VISIBLE : View.GONE);
        holder.btnRetry.setEnabled(!isRetrying);
        holder.btnRetry.setText(isRetrying ? R.string.later_kudos_item_sending : R.string.common_retry);
        holder.btnRetry.setAlpha(isRetrying ? 0.55f : 1.0f);

        applyItemTheme(holder, p, density);

        TouchEffectHelper.attachTileStroke(
                holder.btnCancel,
                new TouchEffectHelper.StrokePaletteSupplier() {
                    @Override
                    public int getNormalStrokeColor() {
                        return resolvePalette().divider;
                    }

                    @Override
                    public int getPressedStrokeColor() {
                        return resolvePalette().accent;
                    }
                },
                1.0f,
                v -> {
                    if (actionListener != null) {
                        actionListener.onCancelItem(item);
                    }
                }
        );

        TouchEffectHelper.attachTileStroke(
                holder.btnRetry,
                new TouchEffectHelper.StrokePaletteSupplier() {
                    @Override
                    public int getNormalStrokeColor() {
                        return resolvePalette().accent;
                    }

                    @Override
                    public int getPressedStrokeColor() {
                        return resolvePalette().accent;
                    }
                },
                1.0f,
                v -> {
                    if (!isRetrying && actionListener != null) {
                        actionListener.onRetryItem(item);
                    }
                }
        );
    }

    @NonNull
    private ThemePalette resolvePalette() {
        return (palette != null) ? palette : ThemePalette.getDefault();
    }

    private static void resetButtonPressState(@NonNull MaterialButton btn) {
        btn.animate().cancel();
        btn.setScaleX(1.0f);
        btn.setScaleY(1.0f);
    }

    private void applyItemTheme(@NonNull ViewHolder holder, @NonNull ThemePalette p, float density) {
        if (holder.card != null) {
            holder.card.setCardBackgroundColor(p.cardBg);
            holder.card.setStrokeColor(p.divider);
        }

        GradientDrawable rankBg = new GradientDrawable();
        rankBg.setCornerRadius(6 * density);
        rankBg.setColor(p.accentSecondary);
        holder.tvRank.setBackground(rankBg);
        holder.tvRank.setTextColor(p.accent);

        holder.tvTitle.setTextColor(p.primaryText);
        holder.tvMeta.setTextColor(p.textSecondary);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(999 * density);
        badgeBg.setColor(p.accentSecondary);
        holder.tvStatusBadge.setBackground(badgeBg);
        holder.tvStatusBadge.setTextColor(p.accent);

        GradientDrawable errBg = new GradientDrawable();
        errBg.setCornerRadius(8 * density);
        errBg.setColor(p.surfaceBg);
        holder.tvError.setBackground(errBg);
        holder.tvError.setTextColor(p.textSecondary);

        holder.divider.setBackgroundColor(p.divider);

        int normalStrokePx = Math.max(1, Math.round(1.0f * density));
        holder.btnCancel.setTextColor(p.textSecondary);
        holder.btnCancel.setStrokeColor(ColorStateList.valueOf(p.divider));
        holder.btnCancel.setStrokeWidth(normalStrokePx);

        holder.btnRetry.setTextColor(p.accent);
        holder.btnRetry.setStrokeColor(ColorStateList.valueOf(p.accent));
        holder.btnRetry.setStrokeWidth(normalStrokePx);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView tvRank;
        final TextView tvTitle;
        final TextView tvStatusBadge;
        final TextView tvMeta;
        final TextView tvError;
        final View divider;
        final MaterialButton btnCancel;
        final MaterialButton btnRetry;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_later_kudos_item);
            tvRank = itemView.findViewById(R.id.tv_later_kudos_rank);
            tvTitle = itemView.findViewById(R.id.tv_later_kudos_title);
            tvStatusBadge = itemView.findViewById(R.id.tv_later_kudos_status_badge);
            tvMeta = itemView.findViewById(R.id.tv_later_kudos_meta);
            tvError = itemView.findViewById(R.id.tv_later_kudos_error);
            divider = itemView.findViewById(R.id.divider_later_kudos_item);
            btnCancel = itemView.findViewById(R.id.btn_later_kudos_cancel);
            btnRetry = itemView.findViewById(R.id.btn_later_kudos_retry);
        }
    }
}
