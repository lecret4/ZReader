package io.github.lecret4.zreader.reader.controller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderDropdownMenu;
import io.github.lecret4.zreader.theme.ReaderThemePalette;

/**
 * 顶部控制栏控制器 (ReaderTopBarController)
 * 职责：
 * 1. 控制顶部标题、返回键、选项溢出菜单的展现与事件响应；
 * 2. 状态栏高度动态适配与沉浸模式切换过渡；
 * 3. 随全局调色盘平滑应用主题。
 */
public class ReaderTopBarController {

    public interface OnTopBarActionListener {
        void onBackClicked();
        void onAddToShelfClicked();
        void onParseChaptersClicked();
        void onSettingsClicked();
    }

    private final View topBar;
    private final View statusBarSpacer;
    private final ImageButton btnBack;
    private final ImageButton btnOptions;
    private final TextView tvTopTitle;
    private final View viewTopDivider;
    private final OnTopBarActionListener listener;

    private boolean isVisible = false;

    public ReaderTopBarController(View root, OnTopBarActionListener listener) {
        this.listener = listener;
        this.topBar = root.findViewById(R.id.reader_top_bar);
        this.statusBarSpacer = root.findViewById(R.id.status_bar_spacer);
        this.btnBack = root.findViewById(R.id.btn_reader_back);
        this.btnOptions = root.findViewById(R.id.btn_reader_options);
        this.tvTopTitle = root.findViewById(R.id.tv_reader_top_title);
        this.viewTopDivider = root.findViewById(R.id.view_top_bar_divider);

        initListeners();
    }

    private void initListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (listener != null) listener.onBackClicked();
            });
        }
    }

    public void showOptionsMenu(Context context) {
        if (btnOptions == null || context == null) return;
        new ZReaderDropdownMenu.Builder(context, btnOptions)
                .addItem(R.id.menu_reader_add_to_shelf, R.drawable.ic_add, context.getString(R.string.reader_menu_add_to_shelf), false, false, (menu, item) -> {
                    if (listener != null) listener.onAddToShelfClicked();
                })
                .addItem(R.id.menu_reader_parse_chapters, R.drawable.ic_toc, context.getString(R.string.menu_reader_parse_chapters), false, false, (menu, item) -> {
                    if (listener != null) listener.onParseChaptersClicked();
                })
                .addItem(R.id.menu_reader_settings, R.drawable.ic_settings, context.getString(R.string.reader_menu_settings), false, false, (menu, item) -> {
                    if (listener != null) listener.onSettingsClicked();
                })
                .setXOffsetDp(-20)
                .show();
    }

    public void setOptionsClickListener(View.OnClickListener clickListener) {
        if (btnOptions != null) {
            btnOptions.setOnClickListener(clickListener);
        }
    }

    public void setTitle(String title) {
        if (tvTopTitle != null) {
            tvTopTitle.setText(title != null ? title : "");
        }
    }

    public void setStatusBarHeight(int height) {
        if (statusBarSpacer != null) {
            if (height > 0) {
                statusBarSpacer.setVisibility(View.VISIBLE);
                if (statusBarSpacer.getLayoutParams().height != height) {
                    statusBarSpacer.getLayoutParams().height = height;
                    statusBarSpacer.requestLayout();
                }
            } else {
                statusBarSpacer.setVisibility(View.GONE);
                if (statusBarSpacer.getLayoutParams().height != 0) {
                    statusBarSpacer.getLayoutParams().height = 0;
                    statusBarSpacer.requestLayout();
                }
            }
        }
    }

    public void show() {
        if (topBar == null) return;
        isVisible = true;
        topBar.setVisibility(View.VISIBLE);
        topBar.setAlpha(0f);
        topBar.setTranslationY(-topBar.getHeight());
        topBar.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200)
                .setListener(null)
                .start();
    }

    public void hide() {
        if (topBar == null) return;
        isVisible = false;
        topBar.animate()
                .alpha(0f)
                .translationY(-topBar.getHeight())
                .setDuration(200)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        topBar.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    public boolean isVisible() {
        return isVisible;
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        if (topBar != null) topBar.setBackgroundColor(palette.barBg);
        if (statusBarSpacer != null) statusBarSpacer.setBackgroundColor(palette.barBg);
        if (tvTopTitle != null) tvTopTitle.setTextColor(palette.textHeavy);
        if (btnBack != null) btnBack.setColorFilter(palette.textSub);
        if (btnOptions != null) btnOptions.setColorFilter(palette.textSub);
        if (viewTopDivider != null) viewTopDivider.setBackgroundColor(palette.carveDivider);
    }

    public View getView() {
        return topBar;
    }
}
