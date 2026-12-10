package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.settings.definition.ViewStatus;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.service.GoogleMlKitTranslationService;
import io.github.lecret4.zreader.translation.service.LanguageModelDownloadTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 离线语言模型管理模板 (对应 ViewType.LANGUAGE_PACK)
 * <p>
 * 特性：
 * 1. 语言包不分源和目标，独立表示单语言翻译模型；
 * 2. 标题前不显示图标，整体不带有底部分割下划线；
 * 3. 采用每行 3 个方格网格布局罗列全部语言包，风格参考 OptionGroupViewTemplate；
 * 4. 默认仅展示前 3 行（9 种语言），提供展开/收起切换按钮；
 * 5. 方格内以较小字号显示模型大小（如 27.9MB）；
 * 6. 未下载方格点击弹出二次确认弹窗，确认后触发全局进度浮层下载；
 * 7. 已下载方格显示主题“高亮强调”色（accent），原大小文本由“✓”替代；
 * 8. 已下载方格点击弹出二次确认弹窗以删除并释放空间。
 */
public class LanguagePackViewTemplate extends ViewTemplate {

    public static class LanguageItem {
        public final String code;
        @StringRes
        public final int nameRes;
        public final String sizeText;

        public LanguageItem(String code, @StringRes int nameRes, String sizeText) {
            this.code = code;
            this.nameRes = nameRes;
            this.sizeText = sizeText;
        }
    }

    private static final class BoxHolder {
        final LanguageItem item;
        final LinearLayout box;
        final GradientDrawable background;
        final TextView tvName;
        final TextView tvSize;

        BoxHolder(LanguageItem item, LinearLayout box, GradientDrawable background, TextView tvName, TextView tvSize) {
            this.item = item;
            this.box = box;
            this.background = background;
            this.tvName = tvName;
            this.tvSize = tvSize;
        }
    }

    public static final int INITIAL_VISIBLE_ROWS = 3;
    private static final List<LanguageItem> ALL_LANGUAGES = buildLanguageList();

    @StringRes
    private final int titleRes;
    @StringRes
    private final int subtitleRes;

    private boolean isExpanded = false;
    private Set<String> downloadedCodes = new HashSet<>();
    private OnValueChangedListener valueChangedListener;
    private Runnable onJumpToGlobalListener;
    private ViewStatus currentStatus = ViewStatus.NORMAL;
    private ThemePalette currentPalette;

    public void setOnJumpToGlobalListener(@Nullable Runnable listener) {
        this.onJumpToGlobalListener = listener;
    }

    public LanguagePackViewTemplate(@StringRes int titleRes, @StringRes int subtitleRes) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
    }

    public LanguagePackViewTemplate() {
        this(R.string.settings_lang_pack_title, R.string.settings_lang_pack_subtitle);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.LANGUAGE_PACK;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    public boolean isExpanded() {
        return isExpanded;
    }

    public void setExpanded(boolean expanded) {
        this.isExpanded = expanded;
    }

    public void setExpanded(View rootView, boolean expanded) {
        this.isExpanded = expanded;
        if (rootView != null) {
            LinearLayout gridContainer = rootView.findViewWithTag("grid_container");
            TextView tvToggle = rootView.findViewWithTag("tv_toggle_expand");
            ImageView ivArrow = rootView.findViewWithTag("iv_arrow_expand");
            updateGridExpansion(gridContainer, tvToggle, ivArrow, rootView);
        }
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        long t0 = android.os.SystemClock.elapsedRealtime();
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        root.setPadding(0, (int) (6 * density), 0, (int) (6 * density));

        // 1. 标题（无任何前置图标）
        TextView tvTitle = new TextView(context);
        if (titleRes != 0) tvTitle.setText(titleRes);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTag("title");
        root.addView(tvTitle);

        // 2. 副标题（不显示下划线）
        if (subtitleRes != 0) {
            TextView tvSub = new TextView(context);
            tvSub.setText(subtitleRes);
            tvSub.setTextSize(11f);
            tvSub.setTag("subtitle");
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            subParams.topMargin = (int) (3 * density);
            subParams.bottomMargin = (int) (10 * density);
            tvSub.setLayoutParams(subParams);
            root.addView(tvSub);
        }

        // 3. 语言包方格网格容器 (每行 3 个方格)
        LinearLayout gridContainer = new LinearLayout(context);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        gridContainer.setTag("grid_container");

        // 性能关键优化：首屏仅按需构建前 INITIAL_VISIBLE_ROWS (3行9项)，其余50项在展开时动态追加
        int initialRows = isExpanded ? (ALL_LANGUAGES.size() + 2) / 3 : INITIAL_VISIBLE_ROWS;
        populateGrid(context, gridContainer, root, 0, initialRows);
        long tAfterGrid = android.os.SystemClock.elapsedRealtime();
        root.addView(gridContainer);

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();

        // 4. 展开/收起切换按钮 (当语言数多于 3 行时显示)
        if (ALL_LANGUAGES.size() > INITIAL_VISIBLE_ROWS * 3) {
            LinearLayout btnToggle = new LinearLayout(context);
            btnToggle.setOrientation(LinearLayout.HORIZONTAL);
            btnToggle.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            toggleParams.topMargin = (int) (4 * density);
            toggleParams.bottomMargin = (int) (4 * density);
            btnToggle.setLayoutParams(toggleParams);
            btnToggle.setPadding(0, (int) (6 * density), 0, (int) (6 * density));
            btnToggle.setClickable(true);
            btnToggle.setFocusable(true);
            btnToggle.setBackgroundResource(android.R.drawable.list_selector_background);
            btnToggle.setTag("btn_toggle_expand");

            TextView tvToggle = new TextView(context);
            tvToggle.setText(isExpanded
                    ? context.getString(R.string.settings_lang_pack_collapse)
                    : context.getString(R.string.settings_lang_pack_expand_all, ALL_LANGUAGES.size()));
            tvToggle.setTextSize(11.5f);
            tvToggle.setTextColor(palette.textSecondary);
            tvToggle.setTag("tv_toggle_expand");
            btnToggle.addView(tvToggle);

            ImageView ivArrow = new ImageView(context);
            int arrowSize = (int) (14 * density);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(arrowSize, arrowSize);
            arrowParams.setMarginStart((int) (4 * density));
            ivArrow.setLayoutParams(arrowParams);
            ivArrow.setImageResource(R.drawable.ic_chevron_right);
            ivArrow.setRotation(isExpanded ? 270f : 90f);
            ivArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
            ivArrow.setTag("iv_arrow_expand");
            btnToggle.addView(ivArrow);

            btnToggle.setOnClickListener(v -> {
                isExpanded = !isExpanded;
                updateGridExpansion(gridContainer, tvToggle, ivArrow, root);
            });

            root.addView(btnToggle);
        }

        // 5. 非全局作用域引导提示容器 (ViewStatus.CUSTOM_1)
        LinearLayout guideContainer = createScopeGuideContainer(context, density);
        root.addView(guideContainer);

        // 初始化主题与状态（合并一次网格样式刷新，避免连续三次全量重绘）
        applyThemeChrome(root, palette);
        applyStatusVisibility(root, currentStatus);
        if (currentStatus != ViewStatus.CUSTOM_1 && currentStatus != ViewStatus.HIDDEN) {
            updateAllBoxes(root);
        }

        // 异步与 ML Kit 端侧已下载模型同步
        try {
            GoogleMlKitTranslationService.getInstance().syncDownloadedModels(() -> {
                root.post(() -> updateAllBoxes(root));
            });
        } catch (Throwable ignored) {}

        long tEnd = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "      [LangPackTemplate] createView took " + (tEnd - t0) + "ms (grid: " + (tAfterGrid - t0) + "ms)");
        return root;
    }

    private LinearLayout createScopeGuideContainer(Context context, float density) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.topMargin = (int) (8 * density);
        container.setLayoutParams(params);
        container.setPadding((int) (12 * density), (int) (12 * density), (int) (12 * density), (int) (12 * density));
        container.setTag("guide_container");
        container.setVisibility(View.GONE);

        LinearLayout noticeRow = new LinearLayout(context);
        noticeRow.setOrientation(LinearLayout.HORIZONTAL);
        noticeRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView ivInfo = new ImageView(context);
        int iconSize = (int) (18 * density);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd((int) (10 * density));
        ivInfo.setLayoutParams(iconParams);
        ivInfo.setImageResource(R.drawable.ic_info);
        ivInfo.setTag("guide_icon");
        noticeRow.addView(ivInfo);

        TextView tvGuide = new TextView(context);
        tvGuide.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        tvGuide.setText(R.string.settings_lang_pack_global_guide);
        tvGuide.setTextSize(12.5f);
        tvGuide.setLineSpacing(2.5f * density, 1.0f);
        tvGuide.setTag("guide_text");
        noticeRow.addView(tvGuide);
        container.addView(noticeRow);

        MaterialButton btnJump = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        btnParams.topMargin = (int) (10 * density);
        btnJump.setLayoutParams(btnParams);
        btnJump.setText(R.string.settings_lang_pack_jump_global);
        btnJump.setTextSize(13f);
        btnJump.setCornerRadius((int) (10 * density));
        btnJump.setTag("btn_jump_global");
        btnJump.setOnClickListener(v -> {
            if (onJumpToGlobalListener != null) {
                onJumpToGlobalListener.run();
            }
        });
        container.addView(btnJump);

        return container;
    }

    private void ensureAllRowsPopulated(Context context, LinearLayout gridContainer, View rootView) {
        if (gridContainer == null) return;
        int currentRows = gridContainer.getChildCount();
        int total = ALL_LANGUAGES.size();
        int totalRows = (total + 2) / 3;
        if (currentRows >= totalRows) return;

        populateGrid(context, gridContainer, rootView, currentRows, totalRows);
        updateAllBoxes(rootView);
    }

    private void updateGridExpansion(LinearLayout gridContainer, TextView tvToggle, ImageView ivArrow, View rootView) {
        if (gridContainer == null) return;
        if (isExpanded) {
            ensureAllRowsPopulated(gridContainer.getContext(), gridContainer, rootView);
        }
        int childCount = gridContainer.getChildCount();
        for (int i = INITIAL_VISIBLE_ROWS; i < childCount; i++) {
            View row = gridContainer.getChildAt(i);
            if (row != null) {
                row.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
            }
        }
        if (tvToggle != null) {
            Context ctx = tvToggle.getContext();
            tvToggle.setText(isExpanded
                    ? ctx.getString(R.string.settings_lang_pack_collapse)
                    : ctx.getString(R.string.settings_lang_pack_expand_all, ALL_LANGUAGES.size()));
        }
        if (ivArrow != null) {
            ivArrow.setRotation(isExpanded ? 270f : 90f);
        }
    }

    @SuppressWarnings("unchecked")
    private void populateGrid(Context context, LinearLayout gridContainer, View rootView, int startRow, int endRow) {
        float density = context.getResources().getDisplayMetrics().density;
        int total = ALL_LANGUAGES.size();
        Object existingTag = gridContainer.getTag(R.id.tag_grid_holders);
        List<BoxHolder> holders = (existingTag instanceof List<?>)
                ? (List<BoxHolder>) existingTag
                : new ArrayList<>();
        if (existingTag == null) {
            gridContainer.setTag(R.id.tag_grid_holders, holders);
        }

        for (int rowIndex = startRow; rowIndex < endRow; rowIndex++) {
            int i = rowIndex * 3;
            if (i >= total) break;

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rowParams.bottomMargin = (int) (8 * density);
            row.setLayoutParams(rowParams);
            row.setTag("grid_row_" + rowIndex);

            if (rowIndex >= INITIAL_VISIBLE_ROWS) {
                row.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
            }

            for (int col = 0; col < 3; col++) {
                int index = i + col;
                if (index < total) {
                    LanguageItem item = ALL_LANGUAGES.get(index);
                    BoxHolder holder = createLanguageBox(context, item, col, rootView);
                    holders.add(holder);
                    row.addView(holder.box);
                } else {
                    // 占位视图保持 3 等分
                    View dummy = new View(context);
                    LinearLayout.LayoutParams dummyParams = new LinearLayout.LayoutParams(0, 1, 1.0f);
                    if (col == 1) {
                        dummyParams.setMarginStart((int) (4 * density));
                        dummyParams.setMarginEnd((int) (4 * density));
                    } else if (col == 2) {
                        dummyParams.setMarginStart((int) (4 * density));
                    }
                    dummy.setLayoutParams(dummyParams);
                    dummy.setVisibility(View.INVISIBLE);
                    row.addView(dummy);
                }
            }
            gridContainer.addView(row);
        }
    }

    private BoxHolder createLanguageBox(Context context, LanguageItem item, int colIndex, View rootView) {
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setClickable(true);
        box.setFocusable(true);
        box.setPadding((int) (4 * density), (int) (9 * density), (int) (4 * density), (int) (9 * density));
        box.setTag("box_" + item.code);

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(8 * density);
        box.setBackground(background);

        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        if (colIndex == 0) {
            boxParams.setMarginEnd((int) (4 * density));
        } else if (colIndex == 1) {
            boxParams.setMarginStart((int) (4 * density));
            boxParams.setMarginEnd((int) (4 * density));
        } else {
            boxParams.setMarginStart((int) (4 * density));
        }
        box.setLayoutParams(boxParams);

        // 语言名称
        TextView tvName = new TextView(context);
        tvName.setText(item.nameRes);
        tvName.setTextSize(13f);
        tvName.setGravity(Gravity.CENTER);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tvName, 10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tvName.setTag("tv_name");
        box.addView(tvName);

        // 模型大小或勾选符号
        TextView tvSize = new TextView(context);
        tvSize.setText(item.sizeText);
        tvSize.setTextSize(10.5f);
        tvSize.setGravity(Gravity.CENTER);
        tvSize.setSingleLine(true);
        tvSize.setTag("tv_size");
        LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        sizeParams.topMargin = (int) (3 * density);
        tvSize.setLayoutParams(sizeParams);
        box.addView(tvSize);

        // 点击事件：已下载二次确认删除，未下载二次确认下载
        box.setOnClickListener(v -> onBoxClicked(context, item, rootView));

        return new BoxHolder(item, box, background, tvName, tvSize);
    }

    private void onBoxClicked(Context context, LanguageItem item, View rootView) {
        boolean isDownloaded = isLanguageDownloaded(item.code);
        String langName = context.getString(item.nameRes);

        if (isDownloaded) {
            // 已下载状态：弹出删除二次确认
            new ZReaderConfirmDialog.Builder(context)
                    .setTitle(R.string.settings_lang_pack_delete_title)
                    .setMessage(context.getString(R.string.settings_lang_pack_delete_msg, langName, item.sizeText))
                    .setDangerous(true)
                    .setPositiveButton(R.string.common_delete, dialog -> {
                        GoogleMlKitTranslationService.getInstance().deleteLanguageModel(item.code, (success, errorMsg) -> {
                            if (success) {
                                downloadedCodes.remove(item.code);
                                GoogleMlKitTranslationService.getInstance().markLanguageDownloaded(item.code, false);
                                if (valueChangedListener != null) {
                                    valueChangedListener.onValueChanged(new HashSet<>(downloadedCodes));
                                }
                                rootView.post(() -> {
                                    updateAllBoxes(rootView);
                                    Toast.makeText(context, context.getString(R.string.settings_lang_pack_delete_success, langName), Toast.LENGTH_SHORT).show();
                                });
                            } else {
                                rootView.post(() -> {
                                    String detail = errorMsg != null ? ": " + errorMsg : "";
                                    Toast.makeText(context, context.getString(R.string.settings_lang_pack_delete_failed, langName, detail), Toast.LENGTH_SHORT).show();
                                });
                            }
                        });
                    })
                    .show();
        } else {
            // 未下载状态：弹出下载二次确认
            new ZReaderConfirmDialog.Builder(context)
                    .setTitle(R.string.settings_lang_pack_download_title)
                    .setMessage(context.getString(R.string.settings_lang_pack_download_msg, langName, item.sizeText))
                    .setPositiveButton(R.string.settings_lang_pack_download_btn, dialog -> {
                        LanguageModelDownloadTask task = new LanguageModelDownloadTask(item.code, item.sizeText, () -> {
                            downloadedCodes.add(item.code);
                            GoogleMlKitTranslationService.getInstance().markLanguageDownloaded(item.code, true);
                            if (valueChangedListener != null) {
                                valueChangedListener.onValueChanged(new HashSet<>(downloadedCodes));
                            }
                            rootView.post(() -> updateAllBoxes(rootView));
                        });
                        task.start();
                    })
                    .show();
        }
    }

    private boolean isLanguageDownloaded(String code) {
        return downloadedCodes.contains(code) ||
                GoogleMlKitTranslationService.getInstance().isLanguageDownloaded(code);
    }

    @SuppressWarnings("unchecked")
    private void updateAllBoxes(View rootView) {
        if (rootView == null) return;
        long t0 = android.os.SystemClock.elapsedRealtime();
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = rootView.getContext().getResources().getDisplayMetrics().density;
        LinearLayout gridContainer = rootView.findViewWithTag("grid_container");
        Object holdersObj = (gridContainer != null) ? gridContainer.getTag(R.id.tag_grid_holders) : null;
        if (!(holdersObj instanceof List<?>)) return;
        List<BoxHolder> holders = (List<BoxHolder>) holdersObj;

        int contrastColor = ThemePalette.getContrastTextColor(palette.accent);
        int activeStroke = (int) (1.5f * density);
        int normalStroke = (int) (1 * density);

        for (BoxHolder holder : holders) {
            boolean isDownloaded = isLanguageDownloaded(holder.item.code);
            if (isDownloaded) {
                holder.background.setColor(palette.accent);
                holder.background.setStroke(activeStroke, palette.accent);

                holder.tvName.setTextColor(contrastColor);
                holder.tvName.setTypeface(null, Typeface.BOLD);

                holder.tvSize.setText("✓");
                holder.tvSize.setTextSize(12.5f);
                holder.tvSize.setTextColor(contrastColor);
                holder.tvSize.setTypeface(null, Typeface.BOLD);
            } else {
                holder.background.setColor(palette.surfaceBg);
                holder.background.setStroke(normalStroke, palette.divider);

                holder.tvName.setTextColor(palette.primaryText);
                holder.tvName.setTypeface(null, Typeface.NORMAL);

                holder.tvSize.setText(holder.item.sizeText);
                holder.tvSize.setTextSize(10.5f);
                holder.tvSize.setTextColor(palette.textSecondary);
                holder.tvSize.setTypeface(null, Typeface.NORMAL);
            }
        }
        long tEnd = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "      [LangPackTemplate] updateAllBoxes (" + holders.size() + " items) took " + (tEnd - t0) + "ms");
    }

    @Override
    @SuppressWarnings("unchecked")
    public void bindValue(View view, Object value) {
        if (value instanceof Collection<?>) {
            this.downloadedCodes = new HashSet<>();
            for (Object item : (Collection<?>) value) {
                if (item != null) {
                    String code = item.toString();
                    this.downloadedCodes.add(code);
                    GoogleMlKitTranslationService.getInstance().markLanguageDownloaded(code, true);
                }
            }
        }
        if (currentStatus != ViewStatus.CUSTOM_1 && currentStatus != ViewStatus.HIDDEN) {
            updateAllBoxes(view);
        }
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        this.valueChangedListener = listener;
    }

    @Override
    public void applyTo(View targetView) {
        updateAllBoxes(targetView);
    }

    @Override
    public void updateStatus(View view, ViewStatus status) {
        if (view == null) return;
        applyStatusVisibility(view, status);
        if (this.currentStatus != ViewStatus.CUSTOM_1 && this.currentStatus != ViewStatus.HIDDEN) {
            updateAllBoxes(view);
        }
    }

    private void applyStatusVisibility(View view, ViewStatus status) {
        if (status == null) status = ViewStatus.NORMAL;
        this.currentStatus = status;

        if (status == ViewStatus.HIDDEN) {
            view.setVisibility(View.GONE);
            return;
        }
        view.setVisibility(View.VISIBLE);

        View tvSub = view.findViewWithTag("subtitle");
        View gridContainer = view.findViewWithTag("grid_container");
        View btnToggle = view.findViewWithTag("btn_toggle_expand");
        View guideContainer = view.findViewWithTag("guide_container");

        boolean isRestricted = (status == ViewStatus.CUSTOM_1);
        if (tvSub != null) tvSub.setVisibility(isRestricted ? View.GONE : View.VISIBLE);
        if (gridContainer != null) gridContainer.setVisibility(isRestricted ? View.GONE : View.VISIBLE);
        if (btnToggle != null) btnToggle.setVisibility(isRestricted ? View.GONE : View.VISIBLE);
        if (guideContainer != null) guideContainer.setVisibility(isRestricted ? View.VISIBLE : View.GONE);

        updateAvailableState(view, status != ViewStatus.DISABLED);
    }

    @Override
    public void updateCustomizedState(View view, boolean isCustomized, SettingScope scope, Runnable onResetClicked) {
        // 离线语言包属于全局物理资源，不展示作用域覆盖高亮或重置按钮
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        applyThemeChrome(view, palette);
        if (view != null && palette != null && currentStatus != ViewStatus.CUSTOM_1 && currentStatus != ViewStatus.HIDDEN) {
            updateAllBoxes(view);
        }
    }

    private void applyThemeChrome(View view, ThemePalette palette) {
        this.currentPalette = palette;
        if (view == null || palette == null) return;
        view.setTag(R.id.tag_theme_palette, palette);

        TextView tvTitle = view.findViewWithTag("title");
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvSub = view.findViewWithTag("subtitle");
        if (tvSub != null) {
            tvSub.setTextColor(palette.textSecondary);
        }

        TextView tvToggle = view.findViewWithTag("tv_toggle_expand");
        if (tvToggle != null) {
            tvToggle.setTextColor(palette.textSecondary);
        }

        ImageView ivArrow = view.findViewWithTag("iv_arrow_expand");
        if (ivArrow != null) {
            ivArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }

        View guideContainer = view.findViewWithTag("guide_container");
        if (guideContainer != null) {
            float density = view.getContext().getResources().getDisplayMetrics().density;
            float bgRatio = palette.isDark ? 0.14f : 0.08f;
            float strokeRatio = palette.isDark ? 0.36f : 0.28f;
            GradientDrawable guideBg = new GradientDrawable();
            guideBg.setCornerRadius(10 * density);
            guideBg.setColor(ThemePalette.blendColors(palette.cardBg, palette.accent, bgRatio));
            guideBg.setStroke(Math.max(1, (int) (1 * density)), ThemePalette.blendColors(palette.cardBg, palette.accent, strokeRatio));
            guideContainer.setBackground(guideBg);

            ImageView ivGuide = guideContainer.findViewWithTag("guide_icon");
            if (ivGuide != null) {
                ivGuide.setImageTintList(ColorStateList.valueOf(palette.accent));
            }
            TextView tvGuide = guideContainer.findViewWithTag("guide_text");
            if (tvGuide != null) {
                tvGuide.setTextColor(palette.primaryText);
            }
            View btnJumpView = guideContainer.findViewWithTag("btn_jump_global");
            if (btnJumpView instanceof MaterialButton) {
                MaterialButton btnJump = (MaterialButton) btnJumpView;
                btnJump.setTextColor(palette.accent);
                btnJump.setStrokeColor(ColorStateList.valueOf(palette.accent));
            }
        }

        updateAllBoxes(view);
    }

    @Nullable
    public static LanguageItem getLanguageItem(@NonNull String code) {
        for (LanguageItem item : ALL_LANGUAGES) {
            if (item.code.equalsIgnoreCase(code)) {
                return item;
            }
        }
        return null;
    }

    @NonNull
    public static String getModelSizeText(@Nullable Context context, @NonNull String code) {
        LanguageItem item = getLanguageItem(code);
        if (item != null) return item.sizeText;
        return context != null ? context.getString(R.string.settings_lang_pack_approx_size) : "~30MB";
    }

    /**
     * 构建 Google ML Kit 翻译支持的完整 59 种语言模型列表
     */
    private static List<LanguageItem> buildLanguageList() {
        List<LanguageItem> list = new ArrayList<>();
        // 常用语言置顶
        list.add(new LanguageItem("zh", R.string.mlkit_lang_zh, "31.2MB"));
        list.add(new LanguageItem("en", R.string.mlkit_lang_en, "27.9MB"));
        list.add(new LanguageItem("ja", R.string.mlkit_lang_ja, "29.4MB"));
        list.add(new LanguageItem("ko", R.string.mlkit_lang_ko, "28.6MB"));
        list.add(new LanguageItem("fr", R.string.mlkit_lang_fr, "28.2MB"));
        list.add(new LanguageItem("es", R.string.mlkit_lang_es, "28.5MB"));
        list.add(new LanguageItem("de", R.string.mlkit_lang_de, "29.1MB"));
        list.add(new LanguageItem("ru", R.string.mlkit_lang_ru, "30.4MB"));
        list.add(new LanguageItem("it", R.string.mlkit_lang_it, "28.1MB"));
        list.add(new LanguageItem("pt", R.string.mlkit_lang_pt, "28.7MB"));
        list.add(new LanguageItem("vi", R.string.mlkit_lang_vi, "29.8MB"));
        list.add(new LanguageItem("th", R.string.mlkit_lang_th, "32.1MB"));
        list.add(new LanguageItem("ar", R.string.mlkit_lang_ar, "31.5MB"));
        list.add(new LanguageItem("id", R.string.mlkit_lang_id, "27.8MB"));
        list.add(new LanguageItem("nl", R.string.mlkit_lang_nl, "28.4MB"));
        list.add(new LanguageItem("pl", R.string.mlkit_lang_pl, "29.6MB"));
        list.add(new LanguageItem("tr", R.string.mlkit_lang_tr, "29.0MB"));
        list.add(new LanguageItem("uk", R.string.mlkit_lang_uk, "29.3MB"));
        list.add(new LanguageItem("hi", R.string.mlkit_lang_hi, "30.8MB"));
        list.add(new LanguageItem("el", R.string.mlkit_lang_el, "29.5MB"));
        list.add(new LanguageItem("sv", R.string.mlkit_lang_sv, "28.0MB"));
        list.add(new LanguageItem("cs", R.string.mlkit_lang_cs, "28.9MB"));
        list.add(new LanguageItem("da", R.string.mlkit_lang_da, "28.3MB"));
        list.add(new LanguageItem("fi", R.string.mlkit_lang_fi, "29.2MB"));
        list.add(new LanguageItem("he", R.string.mlkit_lang_he, "28.8MB"));
        list.add(new LanguageItem("hu", R.string.mlkit_lang_hu, "29.7MB"));
        list.add(new LanguageItem("no", R.string.mlkit_lang_no, "28.2MB"));
        list.add(new LanguageItem("ro", R.string.mlkit_lang_ro, "28.6MB"));
        list.add(new LanguageItem("sk", R.string.mlkit_lang_sk, "28.8MB"));
        list.add(new LanguageItem("bg", R.string.mlkit_lang_bg, "29.4MB"));
        list.add(new LanguageItem("hr", R.string.mlkit_lang_hr, "28.5MB"));
        list.add(new LanguageItem("lt", R.string.mlkit_lang_lt, "28.7MB"));
        list.add(new LanguageItem("lv", R.string.mlkit_lang_lv, "28.6MB"));
        list.add(new LanguageItem("sl", R.string.mlkit_lang_sl, "28.4MB"));
        list.add(new LanguageItem("et", R.string.mlkit_lang_et, "28.3MB"));
        list.add(new LanguageItem("fa", R.string.mlkit_lang_fa, "30.1MB"));
        list.add(new LanguageItem("ms", R.string.mlkit_lang_ms, "28.0MB"));
        list.add(new LanguageItem("tl", R.string.mlkit_lang_tl, "28.5MB"));
        list.add(new LanguageItem("ca", R.string.mlkit_lang_ca, "28.2MB"));
        list.add(new LanguageItem("af", R.string.mlkit_lang_af, "28.1MB"));
        list.add(new LanguageItem("bn", R.string.mlkit_lang_bn, "30.5MB"));
        list.add(new LanguageItem("be", R.string.mlkit_lang_be, "29.1MB"));
        list.add(new LanguageItem("eo", R.string.mlkit_lang_eo, "27.5MB"));
        list.add(new LanguageItem("gl", R.string.mlkit_lang_gl, "28.0MB"));
        list.add(new LanguageItem("ka", R.string.mlkit_lang_ka, "29.8MB"));
        list.add(new LanguageItem("gu", R.string.mlkit_lang_gu, "30.2MB"));
        list.add(new LanguageItem("ht", R.string.mlkit_lang_ht, "27.6MB"));
        list.add(new LanguageItem("is", R.string.mlkit_lang_is, "28.4MB"));
        list.add(new LanguageItem("ga", R.string.mlkit_lang_ga, "28.2MB"));
        list.add(new LanguageItem("kn", R.string.mlkit_lang_kn, "30.6MB"));
        list.add(new LanguageItem("mk", R.string.mlkit_lang_mk, "29.0MB"));
        list.add(new LanguageItem("mr", R.string.mlkit_lang_mr, "30.3MB"));
        list.add(new LanguageItem("mt", R.string.mlkit_lang_mt, "27.8MB"));
        list.add(new LanguageItem("sq", R.string.mlkit_lang_sq, "28.3MB"));
        list.add(new LanguageItem("sw", R.string.mlkit_lang_sw, "28.1MB"));
        list.add(new LanguageItem("ta", R.string.mlkit_lang_ta, "30.9MB"));
        list.add(new LanguageItem("te", R.string.mlkit_lang_te, "30.7MB"));
        list.add(new LanguageItem("ur", R.string.mlkit_lang_ur, "30.4MB"));
        list.add(new LanguageItem("cy", R.string.mlkit_lang_cy, "28.1MB"));

        return Collections.unmodifiableList(list);
    }
}
