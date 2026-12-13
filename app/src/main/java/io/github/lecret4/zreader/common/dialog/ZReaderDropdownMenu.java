package io.github.lecret4.zreader.common.dialog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用主题化下拉菜单与浮窗组件 (ZReaderDropdownMenu)
 * 基于 AI Profile 菜单抽取与改进，修复默认灰色波纹与硬编码，由 ThemePalette 统一渲染。
 */
public final class ZReaderDropdownMenu {

    public interface OnItemClickListener {
        void onItemClick(@NonNull ZReaderDropdownMenu menu, int position);
    }

    public static class MenuItem {
        public final int id;
        @DrawableRes public final int iconRes;
        public final CharSequence title;
        @Nullable public final CharSequence subtitle;
        public final boolean isSelected;
        public final boolean isDestructive;
        public final OnItemClickListener listener;

        public MenuItem(int id, int iconRes, CharSequence title, @Nullable CharSequence subtitle, boolean isSelected, boolean isDestructive, OnItemClickListener listener) {
            this.id = id;
            this.iconRes = iconRes;
            this.title = title;
            this.subtitle = subtitle;
            this.isSelected = isSelected;
            this.isDestructive = isDestructive;
            this.listener = listener;
        }
    }

    public static class Builder {
        private final Context context;
        private final View anchor;
        private final List<MenuItem> items = new ArrayList<>();
        private int width = -1;
        private boolean matchAnchorWidth = false;
        private int minWidthDp = 180;
        private int yOffsetDp = 4;
        private int xOffsetDp = 0;

        @DrawableRes private int bottomActionIcon = 0;
        private CharSequence bottomActionTitle;
        private View.OnClickListener bottomActionListener;

        private ThemePalette customPalette;

        public Builder(@NonNull Context context, @NonNull View anchor) {
            this.context = context;
            this.anchor = anchor;
        }

        public Builder addItem(int id, @DrawableRes int iconRes, @NonNull CharSequence title, boolean isSelected, boolean isDestructive, @Nullable OnItemClickListener listener) {
            items.add(new MenuItem(id, iconRes, title, null, isSelected, isDestructive, listener));
            return this;
        }

        public Builder addItemWithSubtitle(@NonNull CharSequence title, @Nullable CharSequence subtitle, boolean isSelected, @Nullable OnItemClickListener listener) {
            items.add(new MenuItem(items.size(), 0, title, subtitle, isSelected, false, listener));
            return this;
        }

        public Builder addItem(@DrawableRes int iconRes, @NonNull CharSequence title, @Nullable OnItemClickListener listener) {
            return addItem(items.size(), iconRes, title, false, false, listener);
        }

        public Builder addItem(@NonNull CharSequence title, boolean isSelected, @Nullable OnItemClickListener listener) {
            return addItem(items.size(), 0, title, isSelected, false, listener);
        }

        public Builder addItem(@NonNull CharSequence title, @Nullable OnItemClickListener listener) {
            return addItem(items.size(), 0, title, false, false, listener);
        }

        public Builder addItem(int id, @NonNull CharSequence title, boolean isDestructive, @Nullable OnItemClickListener listener) {
            return addItem(id, 0, title, false, isDestructive, listener);
        }

        public Builder setBottomAction(@DrawableRes int iconRes, @NonNull CharSequence title, @NonNull View.OnClickListener listener) {
            this.bottomActionIcon = iconRes;
            this.bottomActionTitle = title;
            this.bottomActionListener = listener;
            return this;
        }

        public Builder setBottomAction(@NonNull CharSequence title, @NonNull View.OnClickListener listener) {
            return setBottomAction(0, title, listener);
        }

        public Builder setWidth(int widthPx) {
            this.width = widthPx;
            return this;
        }

        public Builder setWidthDp(int widthDp) {
            float density = context.getResources().getDisplayMetrics().density;
            this.width = (int) (widthDp * density);
            return this;
        }

        public Builder setMatchAnchorWidth(boolean match) {
            this.matchAnchorWidth = match;
            return this;
        }

        public Builder setMinWidthDp(int minWidthDp) {
            this.minWidthDp = minWidthDp;
            return this;
        }

        public Builder setYOffsetDp(int yOffsetDp) {
            this.yOffsetDp = yOffsetDp;
            return this;
        }

        public Builder setXOffsetDp(int xOffsetDp) {
            this.xOffsetDp = xOffsetDp;
            return this;
        }

        public Builder setThemePalette(@Nullable ThemePalette palette) {
            this.customPalette = palette;
            return this;
        }

        @NonNull
        public ZReaderDropdownMenu build() {
            ThemePalette palette = customPalette != null ? customPalette : ThemeManager.getInstance(context).resolveAppPalette();
            float density = context.getResources().getDisplayMetrics().density;

            View popupView = LayoutInflater.from(context).inflate(R.layout.layout_zreader_dropdown_menu, null);
            RecyclerView rv = popupView.findViewById(R.id.rv_dropdown_items);
            View divider = popupView.findViewById(R.id.divider_dropdown_bottom);
            LinearLayout btnBottom = popupView.findViewById(R.id.btn_dropdown_bottom_action);
            ImageView ivBottomIcon = popupView.findViewById(R.id.iv_dropdown_bottom_icon);
            TextView tvBottomText = popupView.findViewById(R.id.tv_dropdown_bottom_text);

            // 卡片圆角及边框背景
            GradientDrawable popupBg = new GradientDrawable();
            popupBg.setColor(palette.cardBg);
            popupBg.setCornerRadius(14 * density);
            popupBg.setStroke((int) (1 * density), palette.divider);
            popupView.setBackground(popupBg);

            // 计算宽度
            int targetWidth = width;
            if (targetWidth <= 0) {
                if (matchAnchorWidth && anchor.getWidth() > 0) {
                    targetWidth = anchor.getWidth();
                } else {
                    targetWidth = Math.max(anchor.getWidth(), (int) (minWidthDp * density));
                }
            }

            final PopupWindow popupWindow = new PopupWindow(
                    popupView,
                    targetWidth,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    true
            );
            popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            popupWindow.setOutsideTouchable(true);
            popupWindow.setElevation(8 * density);

            ZReaderDropdownMenu menu = new ZReaderDropdownMenu(popupWindow);

            // 适配列表
            rv.setLayoutManager(new LinearLayoutManager(context));
            DropdownMenuAdapter adapter = new DropdownMenuAdapter(context, items, palette, menu);
            rv.setAdapter(adapter);

            // 底部动作按钮
            if (bottomActionTitle != null && bottomActionListener != null) {
                divider.setVisibility(View.VISIBLE);
                divider.setBackgroundColor(palette.divider);

                btnBottom.setVisibility(View.VISIBLE);
                btnBottom.setBackground(createThemeRipple(palette.accent));

                if (bottomActionIcon != 0) {
                    ivBottomIcon.setVisibility(View.VISIBLE);
                    ivBottomIcon.setImageResource(bottomActionIcon);
                    ivBottomIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
                } else {
                    ivBottomIcon.setVisibility(View.GONE);
                }

                tvBottomText.setText(bottomActionTitle);
                tvBottomText.setTextColor(palette.accent);
                btnBottom.setOnClickListener(v -> {
                    popupWindow.dismiss();
                    bottomActionListener.onClick(v);
                });
            } else {
                divider.setVisibility(View.GONE);
                btnBottom.setVisibility(View.GONE);
            }

            menu.setAnchorInfo(anchor, (int) (xOffsetDp * density), (int) (yOffsetDp * density));
            return menu;
        }

        @NonNull
        public ZReaderDropdownMenu show() {
            ZReaderDropdownMenu menu = build();
            menu.show();
            return menu;
        }
    }

    private final PopupWindow popupWindow;
    private View anchor;
    private int xOffset;
    private int yOffset;

    private ZReaderDropdownMenu(@NonNull PopupWindow popupWindow) {
        this.popupWindow = popupWindow;
    }

    void setAnchorInfo(View anchor, int xOffset, int yOffset) {
        this.anchor = anchor;
        this.xOffset = xOffset;
        this.yOffset = yOffset;
    }

    public void show() {
        if (anchor != null) {
            popupWindow.showAsDropDown(anchor, xOffset, yOffset);
            View contentView = popupWindow.getContentView();
            if (contentView != null) {
                io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToRootView(
                        anchor.getContext(), contentView);
            }
        }
    }

    public void dismiss() {
        if (popupWindow.isShowing()) {
            popupWindow.dismiss();
        }
    }

    public boolean isShowing() {
        return popupWindow.isShowing();
    }

    private static RippleDrawable createThemeRipple(int rippleColor) {
        int colorWithAlpha = ColorUtils.setAlphaComponent(rippleColor, 28);
        return new RippleDrawable(
                ColorStateList.valueOf(colorWithAlpha),
                null,
                new ColorDrawable(Color.WHITE)
        );
    }

    private static class DropdownMenuAdapter extends RecyclerView.Adapter<DropdownMenuAdapter.ViewHolder> {
        private final Context context;
        private final List<MenuItem> items;
        private final ThemePalette palette;
        private final ZReaderDropdownMenu menu;

        DropdownMenuAdapter(Context context, List<MenuItem> items, ThemePalette palette, ZReaderDropdownMenu menu) {
            this.context = context;
            this.items = items;
            this.palette = palette;
            this.menu = menu;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(context).inflate(R.layout.item_zreader_dropdown_menu, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            MenuItem item = items.get(position);

            int textColor = item.isDestructive ? palette.errorInfo : (item.isSelected ? palette.accent : palette.primaryText);
            holder.tvTitle.setText(item.title);
            holder.tvTitle.setTextColor(textColor);

            if (holder.tvSubtitle != null) {
                if (item.subtitle != null && item.subtitle.length() > 0) {
                    holder.tvSubtitle.setVisibility(View.VISIBLE);
                    holder.tvSubtitle.setText(item.subtitle);
                    holder.tvSubtitle.setTextColor(palette.textSecondary);
                } else {
                    holder.tvSubtitle.setVisibility(View.GONE);
                    holder.tvSubtitle.setText(null);
                }
            }

            if (item.iconRes != 0) {
                holder.ivIcon.setVisibility(View.VISIBLE);
                holder.ivIcon.setImageResource(item.iconRes);
                int iconColor = item.isDestructive ? palette.errorInfo : (item.isSelected ? palette.accent : palette.textSecondary);
                holder.ivIcon.setImageTintList(ColorStateList.valueOf(iconColor));
            } else {
                holder.ivIcon.setVisibility(View.GONE);
            }

            if (item.isSelected) {
                holder.ivCheck.setVisibility(View.VISIBLE);
                holder.ivCheck.setImageTintList(ColorStateList.valueOf(palette.accent));
            } else {
                holder.ivCheck.setVisibility(View.GONE);
            }

            int rippleColor = item.isDestructive ? palette.errorInfo : palette.accent;
            holder.itemView.setBackground(createThemeRipple(rippleColor));

            holder.itemView.setOnClickListener(v -> {
                menu.dismiss();
                if (item.listener != null) {
                    item.listener.onItemClick(menu, position);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivIcon;
            final TextView tvTitle;
            final TextView tvSubtitle;
            final ImageView ivCheck;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivIcon = itemView.findViewById(R.id.iv_dropdown_item_icon);
                tvTitle = itemView.findViewById(R.id.tv_dropdown_item_title);
                tvSubtitle = itemView.findViewById(R.id.tv_dropdown_item_subtitle);
                ivCheck = itemView.findViewById(R.id.iv_dropdown_item_check);
            }
        }
    }
}
