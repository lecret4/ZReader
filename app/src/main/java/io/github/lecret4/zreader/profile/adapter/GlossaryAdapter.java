package io.github.lecret4.zreader.profile.adapter;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.storage.StorageUriNormalizer;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.glossary.GlossaryEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 术语对照库列表适配器 (GlossaryAdapter)
 * 一目了然展示「原文 → 译文」、作用范围徽标、大小写标记与行内启用开关。
 */
public class GlossaryAdapter extends RecyclerView.Adapter<GlossaryAdapter.ViewHolder> {

    public interface OnItemActionListener {
        void onItemClick(@NonNull GlossaryEntry entry);

        void onToggleEnabled(@NonNull GlossaryEntry entry, boolean enabled);

        void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder);
    }

    @NonNull
    private final OnItemActionListener listener;
    private final List<GlossaryEntry> items = new ArrayList<>();
    private final Map<String, GlossaryEntry> supersededByMap = new HashMap<>();
    private final Map<String, String> shelfNamesById = new HashMap<>();
    private final Map<String, String> bookTitlesByUri = new HashMap<>();

    @Nullable
    private ThemePalette palette;

    public GlossaryAdapter(@NonNull OnItemActionListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<GlossaryEntry> newItems,
                         @Nullable Map<String, GlossaryEntry> supersededBy,
                         @Nullable Map<String, String> shelfNames,
                         @Nullable Map<String, String> bookTitles) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        supersededByMap.clear();
        if (supersededBy != null) {
            supersededByMap.putAll(supersededBy);
        }
        shelfNamesById.clear();
        if (shelfNames != null) {
            shelfNamesById.putAll(shelfNames);
        }
        bookTitlesByUri.clear();
        if (bookTitles != null) {
            bookTitlesByUri.putAll(bookTitles);
        }
        notifyDataSetChanged();
    }

    public void setPalette(@Nullable ThemePalette palette) {
        this.palette = palette;
        notifyDataSetChanged();
    }

    public boolean onItemMove(int fromPosition, int toPosition) {
        if (fromPosition < 0 || toPosition < 0
                || fromPosition >= items.size() || toPosition >= items.size()
                || fromPosition == toPosition) {
            return false;
        }
        if (fromPosition < toPosition) {
            for (int i = fromPosition; i < toPosition; i++) {
                Collections.swap(items, i, i + 1);
            }
        } else {
            for (int i = fromPosition; i > toPosition; i--) {
                Collections.swap(items, i, i - 1);
            }
        }
        notifyItemMoved(fromPosition, toPosition);
        return true;
    }

    @NonNull
    public List<String> getOrderedEntryIds() {
        List<String> ids = new ArrayList<>(items.size());
        for (GlossaryEntry entry : items) {
            ids.add(entry.getId());
        }
        return ids;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_glossary_entry, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        GlossaryEntry entry = items.get(position);
        ThemePalette p = palette != null ? palette : ThemePalette.WHITE;
        float density = holder.itemView.getResources().getDisplayMetrics().density;
        GlossaryEntry winner = supersededByMap.get(entry.getId());
        boolean isInvalidated = winner != null;

        int strokeColor = isInvalidated
                ? ((p.errorInfo & 0x00FFFFFF) | 0x73000000)
                : p.divider;
        ThemeBinder.bindCard(holder.cardRoot, p.cardBg, strokeColor);
        holder.contentLayout.setAlpha(entry.isEnabled() ? 1.0f : 0.52f);

        // 1. 原文 → 译文 主视觉行
        SpannableStringBuilder pairText = new SpannableStringBuilder();
        pairText.append(entry.getSource());
        int sourceEnd = pairText.length();
        pairText.setSpan(new ForegroundColorSpan(p.primaryText), 0, sourceEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        pairText.setSpan(new StyleSpan(Typeface.BOLD), 0, sourceEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        String arrow = "  →  ";
        pairText.append(arrow);
        int arrowEnd = pairText.length();
        pairText.setSpan(new ForegroundColorSpan(p.accent), sourceEnd, arrowEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        pairText.setSpan(new StyleSpan(Typeface.BOLD), sourceEnd, arrowEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        pairText.append(entry.getTarget());
        int targetEnd = pairText.length();
        pairText.setSpan(new ForegroundColorSpan(p.primaryText), arrowEnd, targetEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        pairText.setSpan(new StyleSpan(Typeface.BOLD), arrowEnd, targetEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        holder.tvPair.setText(pairText);

        Context context = holder.itemView.getContext();

        // 2. 作用范围徽标
        holder.tvScopeBadge.setText(buildScopeLabel(context, entry));
        GradientDrawable scopeBg = new GradientDrawable();
        scopeBg.setCornerRadius(7 * density);
        if (entry.isGlobal()) {
            scopeBg.setColor((p.accent & 0x00FFFFFF) | 0x1A000000);
            holder.tvScopeBadge.setTextColor(p.accent);
        } else {
            scopeBg.setColor(p.surfaceBg);
            holder.tvScopeBadge.setTextColor(p.textSecondary);
        }
        holder.tvScopeBadge.setBackground(scopeBg);

        // 3. 忽略大小写徽标
        holder.tvCaseBadge.setText(entry.isIgnoreCase()
                ? R.string.glossary_case_ignore
                : R.string.glossary_case_sensitive);
        GradientDrawable caseBg = new GradientDrawable();
        caseBg.setCornerRadius(7 * density);
        caseBg.setColor(p.surfaceBg);
        holder.tvCaseBadge.setBackground(caseBg);
        holder.tvCaseBadge.setTextColor(entry.isIgnoreCase() ? p.textSecondary : p.textMuted);

        // 4. 独立启用开关（绑定前先清除旧监听器防止触发回调）
        holder.switchEnabled.setOnCheckedChangeListener(null);
        holder.switchEnabled.setChecked(entry.isEnabled());
        ThemeBinder.bindSwitch(holder.switchEnabled, p.accent);
        holder.switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked != entry.isEnabled()) {
                listener.onToggleEnabled(entry, isChecked);
            }
        });

        // 5. 被同范围重复术语取代时的失效警告（置于 contentLayout 之外以在禁用态也保持警示清晰）
        if (isInvalidated) {
            holder.tvInvalidWarning.setVisibility(View.VISIBLE);
            String warnText = context.getString(
                    (!entry.isEnabled() && winner.isEnabled())
                            ? R.string.glossary_invalid_disabled_warning
                            : R.string.glossary_invalid_superseded_warning,
                    winner.getTarget());
            holder.tvInvalidWarning.setText(warnText);

            GradientDrawable warnBg = new GradientDrawable();
            warnBg.setCornerRadius(8 * density);
            warnBg.setColor((p.errorInfo & 0x00FFFFFF) | 0x14000000);
            warnBg.setStroke(Math.max(1, Math.round(0.8f * density)), (p.errorInfo & 0x00FFFFFF) | 0x4D000000);
            holder.tvInvalidWarning.setBackground(warnBg);
            holder.tvInvalidWarning.setTextColor(p.errorInfo);
        } else {
            holder.tvInvalidWarning.setVisibility(View.GONE);
        }

        // 6. 整卡点击进入内联编辑，长按即直接开始拖拽重排序
        TouchEffectHelper.attach(holder.cardRoot, TouchEffectHelper.SCALE_CARD,
                v -> listener.onItemClick(entry),
                v -> {
                    listener.onStartDrag(holder);
                    return true;
                });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    private String buildScopeLabel(@NonNull Context context, @NonNull GlossaryEntry entry) {
        switch (entry.getScopeType()) {
            case GLOBAL:
                return context.getString(R.string.glossary_editor_scope_global);
            case SHELF:
                return entry.getShelfId() != null
                        ? context.getString(R.string.glossary_scope_shelf_prefix, resolveShelfName(context, entry.getShelfId()))
                        : context.getString(R.string.glossary_scope_shelf_unselected);
            case BOOK:
                return entry.getBookUri() != null
                        ? context.getString(R.string.glossary_scope_book_format, resolveBookTitle(context, entry.getBookUri()))
                        : context.getString(R.string.glossary_scope_book_unselected);
            default:
                return context.getString(R.string.glossary_scope_unselected);
        }
    }

    @NonNull
    private String resolveShelfName(@NonNull Context context, @NonNull String shelfId) {
        String found = shelfNamesById.get(shelfId);
        return (found != null && !found.trim().isEmpty()) ? found : context.getString(R.string.glossary_deleted_shelf);
    }

    @NonNull
    private String resolveBookTitle(@NonNull Context context, @NonNull String rawUri) {
        String direct = bookTitlesByUri.get(rawUri);
        if (direct != null && !direct.trim().isEmpty()) {
            return direct;
        }
        String norm = StorageUriNormalizer.normalizeUriKey(rawUri);
        if (!norm.isEmpty()) {
            String byNorm = bookTitlesByUri.get(norm);
            if (byNorm != null && !byNorm.trim().isEmpty()) {
                return byNorm;
            }
        }
        return context.getString(R.string.glossary_removed_book);
    }

    @NonNull
    public static Map<String, String> buildBookTitleLookup(@Nullable Map<String, String> rawTitles) {
        if (rawTitles == null || rawTitles.isEmpty()) {
            return Collections.emptyMap();
        }
        return rawTitles;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView cardRoot;
        final View contentLayout;
        final TextView tvPair;
        final TextView tvScopeBadge;
        final TextView tvCaseBadge;
        final SwitchMaterial switchEnabled;
        final TextView tvInvalidWarning;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.card_glossary_item);
            contentLayout = itemView.findViewById(R.id.layout_glossary_item_content);
            tvPair = itemView.findViewById(R.id.tv_glossary_pair);
            tvScopeBadge = itemView.findViewById(R.id.tv_glossary_scope_badge);
            tvCaseBadge = itemView.findViewById(R.id.tv_glossary_case_badge);
            switchEnabled = itemView.findViewById(R.id.switch_glossary_item_enabled);
            tvInvalidWarning = itemView.findViewById(R.id.tv_glossary_invalid_warning);
        }
    }
}
