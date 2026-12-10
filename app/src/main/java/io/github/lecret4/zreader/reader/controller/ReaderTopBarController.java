package io.github.lecret4.zreader.reader.controller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.view.View;
import android.view.ViewStub;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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

    private final Context context;
    @Nullable
    private ViewStub stubTopBar;
    @Nullable
    private View topBar;
    @Nullable
    private View statusBarSpacer;
    @Nullable
    private ImageButton btnBack;
    @Nullable
    private ImageButton btnOptions;
    @Nullable
    private TextView tvTopTitle;
    @Nullable
    private View viewTopDivider;
    private final OnTopBarActionListener listener;

    private boolean isVisible = false;
    @Nullable
    private String pendingTitle = null;
    private int pendingStatusBarHeight = 0;
    @Nullable
    private View.OnClickListener pendingOptionsClickListener = null;
    @Nullable
    private ReaderThemePalette currentPalette = null;

    public ReaderTopBarController(@NonNull View root, OnTopBarActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;
        this.stubTopBar = root.findViewById(R.id.stub_reader_top_bar);
        View existing = root.findViewById(R.id.reader_top_bar);
        if (existing != null) {
            bindTopBarViews(existing);
        }
    }

    private void bindTopBarViews(@NonNull View barRoot) {
        this.topBar = barRoot;
        this.statusBarSpacer = barRoot.findViewById(R.id.status_bar_spacer);
        this.btnBack = barRoot.findViewById(R.id.btn_reader_back);
        this.btnOptions = barRoot.findViewById(R.id.btn_reader_options);
        this.tvTopTitle = barRoot.findViewById(R.id.tv_reader_top_title);
        this.viewTopDivider = barRoot.findViewById(R.id.view_top_bar_divider);
        initListeners();
    }

    private void ensureInflated() {
        if (topBar != null || stubTopBar == null) {
            return;
        }
        View inflated = stubTopBar.inflate();
        stubTopBar = null;
        if (inflated != null) {
            bindTopBarViews(inflated);
            if (pendingTitle != null) {
                setTitle(pendingTitle);
            }
            setStatusBarHeight(pendingStatusBarHeight);
            if (pendingOptionsClickListener != null && btnOptions != null) {
                btnOptions.setOnClickListener(pendingOptionsClickListener);
            }
            if (currentPalette != null) {
                applyTheme(currentPalette);
            }
        }
    }

    private void initListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (listener != null) listener.onBackClicked();
            });
        }
    }

    public void showOptionsMenu(Context context) {
        ensureInflated();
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
        this.pendingOptionsClickListener = clickListener;
        if (btnOptions != null) {
            btnOptions.setOnClickListener(clickListener);
        }
    }

    public void setTitle(String title) {
        this.pendingTitle = title != null ? title : "";
        if (tvTopTitle != null) {
            tvTopTitle.setText(this.pendingTitle);
        }
    }

    public void setStatusBarHeight(int height) {
        this.pendingStatusBarHeight = height;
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

    public void hideImmediate() {
        isVisible = false;
        if (topBar != null) {
            topBar.animate().cancel();
            topBar.setVisibility(View.GONE);
        }
    }

    public void show() {
        ensureInflated();
        if (topBar == null) return;
        isVisible = true;
        topBar.setVisibility(View.VISIBLE);
        topBar.setAlpha(0f);
        float offsetY = topBar.getHeight() > 0
                ? topBar.getHeight()
                : (64f * context.getResources().getDisplayMetrics().density);
        topBar.setTranslationY(-offsetY);
        topBar.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200)
                .setListener(null)
                .start();
    }

    public void hide() {
        isVisible = false;
        if (topBar == null) return;
        topBar.animate()
                .alpha(0f)
                .translationY(-topBar.getHeight())
                .setDuration(200)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (topBar != null) {
                            topBar.setVisibility(View.GONE);
                        }
                    }
                })
                .start();
    }

    public boolean isVisible() {
        return isVisible;
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        this.currentPalette = palette;
        if (topBar == null) return;
        topBar.setBackgroundColor(palette.barBg);
        if (statusBarSpacer != null) statusBarSpacer.setBackgroundColor(palette.barBg);
        if (tvTopTitle != null) tvTopTitle.setTextColor(palette.textHeavy);
        if (btnBack != null) btnBack.setColorFilter(palette.textSub);
        if (btnOptions != null) btnOptions.setColorFilter(palette.textSub);
        if (viewTopDivider != null) viewTopDivider.setBackgroundColor(palette.carveDivider);
    }

    @Nullable
    public View getView() {
        return topBar;
    }
}
