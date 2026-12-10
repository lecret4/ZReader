package io.github.lecret4.zreader.common.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

/**
 * 通用主题化底部抽屉基类 (ZReaderBottomSheetDialog)
 * 解决顶部圆角漏白底问题，支持参数化最大高度与自定义内部视图，由 ThemePalette 驱动。
 */
public class ZReaderBottomSheetDialog extends BottomSheetDialog implements Themable {

    private View rootLayout;
    private View handleBar;
    private RelativeLayout headerLayout;
    private TextView tvTitle;
    private TextView btnAction;
    private View dividerHeader;
    private FrameLayout contentContainer;

    private View customContentView;
    private int customLayoutResId = 0;

    private CharSequence sheetTitle;
    private CharSequence actionText;
    private View.OnClickListener actionListener;

    private float maxHeightRatio = 0.85f;
    private int maxHeightDp = -1;
    private boolean showHandle = true;

    private ThemePalette currentPalette;
    private ThemeScope themeScope = ThemeScope.app();

    public ZReaderBottomSheetDialog(@NonNull Context context) {
        super(context);
    }

    public ZReaderBottomSheetDialog(@NonNull Context context, int theme) {
        super(context, theme);
    }

    public void setThemeScope(@NonNull ThemeScope scope) {
        this.themeScope = scope;
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return themeScope;
    }

    public void setSheetTitle(@Nullable CharSequence title) {
        this.sheetTitle = title;
        if (tvTitle != null) {
            tvTitle.setText(title);
            updateHeaderVisibility();
        }
    }

    public void setSheetTitle(@StringRes int titleResId) {
        setSheetTitle(getContext().getString(titleResId));
    }

    public void setSheetAction(@Nullable CharSequence actionText, @Nullable View.OnClickListener listener) {
        this.actionText = actionText;
        this.actionListener = listener;
        if (btnAction != null) {
            btnAction.setText(actionText);
            btnAction.setOnClickListener(listener);
            updateHeaderVisibility();
        }
    }

    public void setSheetAction(@StringRes int actionResId, @Nullable View.OnClickListener listener) {
        setSheetAction(getContext().getString(actionResId), listener);
    }

    public void setCustomView(@NonNull View view) {
        this.customContentView = view;
        if (contentContainer != null) {
            contentContainer.removeAllViews();
            contentContainer.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }
    }

    public void setCustomView(@LayoutRes int layoutResId) {
        this.customLayoutResId = layoutResId;
        if (contentContainer != null && layoutResId != 0) {
            contentContainer.removeAllViews();
            LayoutInflater.from(getContext()).inflate(layoutResId, contentContainer, true);
        }
    }

    public void setMaxHeightRatio(float ratio) {
        this.maxHeightRatio = Math.max(0.1f, Math.min(1.0f, ratio));
    }

    public void setMaxHeightDp(int maxHeightDp) {
        this.maxHeightDp = maxHeightDp;
    }

    public void setShowHandle(boolean show) {
        this.showHandle = show;
        if (handleBar != null) {
            handleBar.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    @Nullable
    public View getCustomContentView() {
        if (customContentView != null) {
            return customContentView;
        }
        if (contentContainer != null && contentContainer.getChildCount() > 0) {
            return contentContainer.getChildAt(0);
        }
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = LayoutInflater.from(getContext()).inflate(R.layout.layout_zreader_bottom_sheet, null);
        handleBar = rootLayout.findViewById(R.id.v_bottom_sheet_handle);
        headerLayout = rootLayout.findViewById(R.id.rl_bottom_sheet_header);
        tvTitle = rootLayout.findViewById(R.id.tv_bottom_sheet_title);
        btnAction = rootLayout.findViewById(R.id.btn_bottom_sheet_action);
        dividerHeader = rootLayout.findViewById(R.id.v_bottom_sheet_divider);
        contentContainer = rootLayout.findViewById(R.id.fl_bottom_sheet_content);

        setContentView(rootLayout);

        // 处理自定义内容
        if (customContentView != null) {
            setCustomView(customContentView);
        } else if (customLayoutResId != 0) {
            setCustomView(customLayoutResId);
        }

        // 标题与动作按钮
        if (sheetTitle != null) {
            tvTitle.setText(sheetTitle);
        }
        if (actionText != null && actionListener != null) {
            btnAction.setText(actionText);
            btnAction.setOnClickListener(actionListener);
        }
        updateHeaderVisibility();
        setShowHandle(showHandle);

        // 关键：将宿主设计层背景设为透明，避免 18dp 顶部圆角处漏白边
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        View bottomSheetInternal = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (bottomSheetInternal != null) {
            bottomSheetInternal.setBackgroundColor(Color.TRANSPARENT);
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheetInternal);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);

            // 最大高度限制
            int screenHeight = getContext().getResources().getDisplayMetrics().heightPixels;
            int maxAllowedHeight;
            if (maxHeightDp > 0) {
                float density = getContext().getResources().getDisplayMetrics().density;
                maxAllowedHeight = (int) (maxHeightDp * density);
            } else {
                maxAllowedHeight = (int) (screenHeight * maxHeightRatio);
            }

            try {
                behavior.setMaxHeight(maxAllowedHeight);
            } catch (Throwable ignored) {
                ViewGroup.LayoutParams lp = bottomSheetInternal.getLayoutParams();
                if (lp != null && lp.height > maxAllowedHeight) {
                    lp.height = maxAllowedHeight;
                    bottomSheetInternal.setLayoutParams(lp);
                }
            }
        }

        ThemeManager.getInstance(getContext()).register(this);
    }

    private void updateHeaderVisibility() {
        boolean hasTitle = sheetTitle != null && sheetTitle.length() > 0;
        boolean hasAction = actionText != null && actionText.length() > 0;

        if (headerLayout != null) {
            headerLayout.setVisibility(hasTitle || hasAction ? View.VISIBLE : View.GONE);
        }
        if (dividerHeader != null) {
            dividerHeader.setVisibility(hasTitle || hasAction ? View.VISIBLE : View.GONE);
        }
        if (btnAction != null) {
            btnAction.setVisibility(hasAction ? View.VISIBLE : View.GONE);
        }
    }

    private void applyDialogNavigationBar(@Nullable ThemePalette palette) {
        if (palette == null) return;
        ThemeBinder.applyDialogSystemBars(getWindow(), palette.cardBg);
    }

    @NonNull
    private ThemePalette resolveActivePalette() {
        if (currentPalette != null) return currentPalette;
        return ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
    }

    @Override
    protected void onStart() {
        super.onStart();
        applyDialogNavigationBar(resolveActivePalette());
        io.github.lecret4.zreader.common.ui.AppBrightnessHelper.applyToWindow(getContext(), getWindow());
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyDialogNavigationBar(resolveActivePalette());
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        applyDialogNavigationBar(palette);
        if (rootLayout == null) return;
        float density = getContext().getResources().getDisplayMetrics().density;

        // 抽屉卡片底色（顶部直角）
        GradientDrawable drawerBg = new GradientDrawable();
        drawerBg.setColor(palette.cardBg);
        rootLayout.setBackground(drawerBg);

        // 手柄条
        if (handleBar != null) {
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setColor(palette.divider);
            handleBg.setCornerRadius(2 * density);
            handleBar.setBackground(handleBg);
        }

        // 头部与分割线
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }
        if (btnAction != null) {
            btnAction.setTextColor(palette.accent);
        }
        if (dividerHeader != null) {
            dividerHeader.setBackgroundColor(palette.divider);
        }

        // 若自定义子视图实现了 Themable，联动换色
        View custom = getCustomContentView();
        if (custom instanceof Themable) {
            ((Themable) custom).applyTheme(palette);
        }
    }

    @Override
    public void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ThemeManager.getInstance(getContext()).unregister(this);
    }
}
