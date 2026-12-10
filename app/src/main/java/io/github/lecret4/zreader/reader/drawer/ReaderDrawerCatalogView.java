package io.github.lecret4.zreader.reader.drawer;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.reader.adapter.DrawerCatalogAdapter;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.theme.ReaderThemePalette;
import io.github.lecret4.zreader.reader.helper.ReaderTouchFeedbackHelper;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 目录抽屉视图组件 (ReaderDrawerCatalogView)
 * 职责：
 * 1. 管理目录抽屉 (sheetCatalog) 内章节列表与“更改章节规则”二级页面切换；
 * 2. 管理章节时间线列表 (RecyclerView & Adapter) 与微型指示滑动条；
 * 3. 展开时当前在读章节根据人体工程学算法自适应居中对齐；
 * 4. 提供 全局 / 书架 / 单本 三选一的章节正则修改与即时保存/恢复默认能力；
 * 5. 消费抽屉内空白区域点击，避免误收起；
 * 6. 随全局调色盘平滑应用各主题色。
 */
public class ReaderDrawerCatalogView {

    public static final int MODE_CATALOG_LIST = 0;
    public static final int MODE_CHANGE_RULES = 1;

    public interface OnCatalogActionListener {
        void onChapterSelected(int index, Chapter chapter);
        void onParseChaptersRequested();
        void onChangeParseRulesRequested();
        void onRuleUpdated();
    }

    private final Context context;
    private final View sheetCatalog;

    // 抽屉头部
    private final TextView tvCatalogMainTitle;
    private final TextView tvCatalogCountSubtitle;
    private final View btnReparse;
    private final ImageView ivDrawerReparse;
    private final TextView tvDrawerReparse;
    private final View btnChangeRules;
    private final ImageView ivDrawerRules;
    private final TextView tvDrawerRules;
    private final View catalogDivider;

    // 视图 1：章节列表
    private final View layoutCatalogList;
    private final RecyclerView rvChapters;
    private final FrameLayout catalogScrollbarTrack;
    private final View catalogScrollbarThumb;

    // 视图 2：更改章节规则
    private final View layoutChangeRules;
    private final View capsuleGroupRuleScope;
    private final TextView optScopeGlobal;
    private final TextView optScopeShelf;
    private final TextView optScopeSingle;
    private final TextView btnRuleResetDefault;
    private final EditText etChapterRuleRegex;
    private final TextView tvRuleStatusHint;
    private final TextView btnRuleSave;

    private DrawerCatalogAdapter catalogAdapter;
    private final OnCatalogActionListener listener;

    private int currentMode = MODE_CATALOG_LIST;
    private SettingScope currentScope = SettingScope.SINGLE_BOOK;
    private String lastLoadedRegex = "";

    private SettingManager settingsManager;
    @NonNull
    private SettingContext baseSettingCtx = SettingContext.global();

    private int currentChapterIndex = 0;
    private int totalChapters = 0;
    private boolean isAo3Work = false;
    private ReaderThemePalette currentPalette;

    public ReaderDrawerCatalogView(@NonNull View root, @NonNull OnCatalogActionListener listener) {
        this.context = root.getContext();
        this.listener = listener;

        this.sheetCatalog = root.findViewById(R.id.sheet_catalog);
        this.tvCatalogMainTitle = root.findViewById(R.id.tv_catalog_main_title);
        this.tvCatalogCountSubtitle = root.findViewById(R.id.tv_catalog_count_subtitle);
        this.btnReparse = root.findViewById(R.id.btn_drawer_reparse);
        this.ivDrawerReparse = root.findViewById(R.id.iv_drawer_reparse);
        this.tvDrawerReparse = root.findViewById(R.id.tv_drawer_reparse);
        this.btnChangeRules = root.findViewById(R.id.btn_drawer_change_rules);
        this.ivDrawerRules = root.findViewById(R.id.iv_drawer_rules);
        this.tvDrawerRules = root.findViewById(R.id.tv_drawer_rules);
        this.catalogDivider = root.findViewById(R.id.catalog_divider);

        // 视图 1
        this.layoutCatalogList = root.findViewById(R.id.layout_catalog_list);
        this.rvChapters = root.findViewById(R.id.rv_drawer_chapters);
        this.catalogScrollbarTrack = root.findViewById(R.id.catalog_scrollbar_track);
        this.catalogScrollbarThumb = root.findViewById(R.id.catalog_scrollbar_thumb);

        // 视图 2
        this.layoutChangeRules = root.findViewById(R.id.layout_change_rules);
        this.capsuleGroupRuleScope = root.findViewById(R.id.capsule_group_rule_scope);
        this.optScopeGlobal = root.findViewById(R.id.opt_scope_global);
        this.optScopeShelf = root.findViewById(R.id.opt_scope_shelf);
        this.optScopeSingle = root.findViewById(R.id.opt_scope_single);
        this.btnRuleResetDefault = root.findViewById(R.id.btn_rule_reset_default);
        this.etChapterRuleRegex = root.findViewById(R.id.et_chapter_rule_regex);
        this.tvRuleStatusHint = root.findViewById(R.id.tv_rule_status_hint);
        this.btnRuleSave = root.findViewById(R.id.btn_rule_save);

        // 消费抽屉内空白区域点击，阻止事件穿透到遮罩层收起抽屉
        if (sheetCatalog != null) {
            sheetCatalog.setClickable(true);
            sheetCatalog.setFocusable(false);
            sheetCatalog.setFocusableInTouchMode(false);
            sheetCatalog.setOnTouchListener((v, event) -> true);
            sheetCatalog.setOnClickListener(v -> {});
        }

        initRecyclerView();
        initListeners();
        updateActionButtonsVisibility();
    }

    public void setAo3Work(boolean isAo3Work) {
        this.isAo3Work = isAo3Work;
        if (isAo3Work && currentMode == MODE_CHANGE_RULES) {
            switchToCatalogListMode();
        } else {
            updateActionButtonsVisibility();
        }
    }

    private void updateActionButtonsVisibility() {
        boolean showReparse = !isAo3Work && currentMode == MODE_CATALOG_LIST;
        boolean showChangeRules = !isAo3Work;
        if (btnReparse != null) {
            btnReparse.setVisibility(showReparse ? View.VISIBLE : View.GONE);
        }
        if (btnChangeRules != null) {
            btnChangeRules.setVisibility(showChangeRules ? View.VISIBLE : View.GONE);
        }
    }

    public void setScopeContext(SettingManager settingsManager, @Nullable SettingContext settingCtx) {
        this.settingsManager = settingsManager;
        this.baseSettingCtx = settingCtx != null ? settingCtx : SettingContext.global();
        if (currentMode == MODE_CHANGE_RULES) {
            loadRuleForCurrentScope();
        }
    }

    @Nullable
    private SettingContext resolveScopeSettingContext() {
        if (currentScope == SettingScope.GLOBAL) {
            return SettingContext.global();
        }
        String shelfId = baseSettingCtx.getShelfId();
        String bookUri = baseSettingCtx.getBookUri();
        if (currentScope == SettingScope.SHELF) {
            return shelfId != null ? SettingContext.shelf(shelfId) : null;
        }
        if (currentScope == SettingScope.SINGLE_BOOK) {
            return bookUri != null ? SettingContext.forReader(shelfId, bookUri) : null;
        }
        return null;
    }

    private void initRecyclerView() {
        if (rvChapters != null) {
            rvChapters.setLayoutManager(new LinearLayoutManager(context));
            catalogAdapter = new DrawerCatalogAdapter(null, 0, (index, chapter) -> {
                currentChapterIndex = index;
                if (listener != null) {
                    listener.onChapterSelected(index, chapter);
                }
            });
            rvChapters.setAdapter(catalogAdapter);
            rvChapters.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    super.onScrolled(recyclerView, dx, dy);
                    updateScrollbar();
                }
            });
        }
    }

    private void initListeners() {
        // 作用域三选一按键监听
        if (optScopeGlobal != null) {
            optScopeGlobal.setOnClickListener(v -> selectScope(SettingScope.GLOBAL));
        }
        if (optScopeShelf != null) {
            optScopeShelf.setOnClickListener(v -> selectScope(SettingScope.SHELF));
        }
        if (optScopeSingle != null) {
            optScopeSingle.setOnClickListener(v -> selectScope(SettingScope.SINGLE_BOOK));
        }

        updateButtonTouchEffects();
    }

    private void updateButtonTouchEffects() {
        if (btnReparse != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnReparse, currentPalette, () -> {
                if (listener != null) listener.onParseChaptersRequested();
            });
        }
        if (btnChangeRules != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnChangeRules, currentPalette, () -> {
                if (currentMode == MODE_CATALOG_LIST) {
                    switchToChangeRulesMode();
                } else {
                    // 回到目录
                    if (hasUnsavedChanges()) {
                        if (!saveCurrentRule(false)) {
                            return; // 正则格式错误，暂不退出
                        }
                    }
                    switchToCatalogListMode();
                }
            });
        }
        if (btnRuleResetDefault != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnRuleResetDefault, currentPalette, this::resetToDefaultRule);
        }
        if (btnRuleSave != null) {
            ReaderTouchFeedbackHelper.attachCarvedTouchEffect(btnRuleSave, currentPalette, () -> saveCurrentRule(true));
        }
    }

    public boolean isInChangeRulesMode() {
        return currentMode == MODE_CHANGE_RULES;
    }

    public void switchToChangeRulesMode() {
        if (isAo3Work) {
            return;
        }
        currentMode = MODE_CHANGE_RULES;
        currentScope = SettingScope.SINGLE_BOOK;
        if (layoutCatalogList != null) layoutCatalogList.setVisibility(View.GONE);
        if (layoutChangeRules != null) layoutChangeRules.setVisibility(View.VISIBLE);

        if (tvCatalogMainTitle != null) tvCatalogMainTitle.setText(R.string.reader_catalog_change_rules_title);
        if (tvCatalogCountSubtitle != null) tvCatalogCountSubtitle.setVisibility(View.GONE);
        updateActionButtonsVisibility();

        if (tvDrawerRules != null) tvDrawerRules.setText(R.string.reader_catalog_back_to_list);
        if (ivDrawerRules != null) ivDrawerRules.setImageResource(R.drawable.ic_arrow_back);

        updateScopeCapsuleUi();
        loadRuleForCurrentScope();
        updateButtonTouchEffects();
    }

    public void switchToCatalogListMode() {
        currentMode = MODE_CATALOG_LIST;
        if (layoutCatalogList != null) layoutCatalogList.setVisibility(View.VISIBLE);
        if (layoutChangeRules != null) layoutChangeRules.setVisibility(View.GONE);

        if (tvCatalogMainTitle != null) tvCatalogMainTitle.setText(R.string.reader_catalog_title);
        if (tvCatalogCountSubtitle != null) tvCatalogCountSubtitle.setVisibility(View.VISIBLE);
        updateActionButtonsVisibility();

        if (tvDrawerRules != null) tvDrawerRules.setText(R.string.reader_catalog_change_rules);
        if (ivDrawerRules != null) ivDrawerRules.setImageResource(R.drawable.ic_tune);

        hideKeyboard();
        updateButtonTouchEffects();
    }

    public void resetToCatalogListMode() {
        currentScope = SettingScope.SINGLE_BOOK;
        if (currentMode == MODE_CHANGE_RULES) {
            switchToCatalogListMode();
        }
    }

    public boolean handleBackPress() {
        if (currentMode == MODE_CHANGE_RULES) {
            if (hasUnsavedChanges()) {
                if (!saveCurrentRule(false)) {
                    return true; // 正则格式错误，消费返回事件让用户修正
                }
            }
            switchToCatalogListMode();
            return true;
        }
        return false;
    }

    public void selectScope(SettingScope scope) {
        if (scope == null) return;
        if (currentScope != scope) {
            if (hasUnsavedChanges()) {
                saveCurrentRule(false);
            }
            currentScope = scope;
            updateScopeCapsuleUi();
            loadRuleForCurrentScope();
        }
    }

    private void loadRuleForCurrentScope() {
        if (settingsManager == null) return;
        SettingContext targetCtx = resolveScopeSettingContext();
        String regex = (targetCtx != null)
                ? settingsManager.get(SettingKey.CHAPTER_REGEX, String.class, targetCtx)
                : "";

        if (etChapterRuleRegex != null) {
            etChapterRuleRegex.setText(regex != null ? regex : "");
            lastLoadedRegex = etChapterRuleRegex.getText().toString();
        }
        if (tvRuleStatusHint != null) {
            tvRuleStatusHint.setText(R.string.reader_regex_hint_default_override);
        }
    }

    public boolean hasUnsavedChanges() {
        if (etChapterRuleRegex == null) return false;
        String cur = etChapterRuleRegex.getText() != null ? etChapterRuleRegex.getText().toString() : "";
        return !cur.equals(lastLoadedRegex);
    }

    public boolean saveCurrentRule(boolean showToast) {
        if (settingsManager == null || etChapterRuleRegex == null) return false;
        String newRegex = etChapterRuleRegex.getText() != null ? etChapterRuleRegex.getText().toString().trim() : "";
        if (!newRegex.isEmpty()) {
            try {
                Pattern.compile(newRegex);
            } catch (PatternSyntaxException e) {
                Toast.makeText(context, context.getString(R.string.reader_regex_syntax_error, e.getMessage()), Toast.LENGTH_LONG).show();
                return false;
            }
        }

        SettingContext targetCtx = resolveScopeSettingContext();
        if (targetCtx != null) {
            settingsManager.set(SettingKey.CHAPTER_REGEX, newRegex.isEmpty() ? null : newRegex, targetCtx);
        }

        lastLoadedRegex = etChapterRuleRegex.getText() != null ? etChapterRuleRegex.getText().toString() : "";
        if (listener != null) {
            listener.onRuleUpdated();
        }

        if (tvRuleStatusHint != null) {
            tvRuleStatusHint.setText(newRegex.isEmpty()
                    ? R.string.reader_regex_status_restored
                    : R.string.reader_regex_status_updated);
        }

        if (showToast) {
            Toast.makeText(context, newRegex.isEmpty()
                    ? R.string.reader_regex_toast_restored
                    : R.string.reader_regex_toast_updated, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void resetToDefaultRule() {
        if (etChapterRuleRegex != null) {
            etChapterRuleRegex.setText("");
        }
        saveCurrentRule(true);
    }

    private void hideKeyboard() {
        if (etChapterRuleRegex != null) {
            etChapterRuleRegex.clearFocus();
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(etChapterRuleRegex.getWindowToken(), 0);
            }
        }
    }

    public View getView() {
        return sheetCatalog;
    }

    public void setVisibility(int visibility) {
        if (sheetCatalog != null) {
            sheetCatalog.setVisibility(visibility);
        }
    }

    public void setChapters(List<Chapter> chapters, int currentIndex) {
        this.currentChapterIndex = currentIndex;
        this.totalChapters = (chapters != null) ? chapters.size() : 0;
        if (tvCatalogCountSubtitle != null) {
            tvCatalogCountSubtitle.setText(context.getResources().getQuantityString(R.plurals.reader_catalog_count, totalChapters, totalChapters));
        }
        if (catalogAdapter != null) {
            catalogAdapter.setChapters(chapters, currentIndex);
        }
        if (rvChapters != null) {
            rvChapters.post(this::updateScrollbar);
        }
    }

    public void updateChapter(int index, int totalChapters, String title) {
        this.currentChapterIndex = index;
        this.totalChapters = totalChapters;
        if (catalogAdapter != null) {
            catalogAdapter.setCurrentChapterIndex(index);
        }
        if (tvCatalogCountSubtitle != null) {
            tvCatalogCountSubtitle.setText(context.getResources().getQuantityString(R.plurals.reader_catalog_count, totalChapters, totalChapters));
        }
        if (rvChapters != null) {
            rvChapters.post(this::updateScrollbar);
        }
    }

    public void centerCurrentChapter() {
        if (rvChapters == null || catalogAdapter == null) return;
        final int total = catalogAdapter.getItemCount();
        if (total < 6) {
            return;
        }

        final int cur = Math.max(0, Math.min(currentChapterIndex, total - 1));

        Runnable scrollAction = () -> {
            LinearLayoutManager lm = (LinearLayoutManager) rvChapters.getLayoutManager();
            if (lm == null) return;

            int remainingAfterCur = total - 1 - cur;
            int targetTopPos;
            if (remainingAfterCur > 2) {
                targetTopPos = Math.max(0, cur - 2);
            } else {
                targetTopPos = Math.max(0, total - 5);
            }
            lm.scrollToPositionWithOffset(targetTopPos, 0);
            updateScrollbar();
        };

        rvChapters.post(scrollAction);
    }

    public void updateScrollbar() {
        if (rvChapters == null || catalogScrollbarTrack == null || catalogScrollbarThumb == null) {
            return;
        }
        int extent = rvChapters.computeVerticalScrollExtent();
        int range = rvChapters.computeVerticalScrollRange();
        int offset = rvChapters.computeVerticalScrollOffset();

        if (range <= extent || extent <= 0) {
            catalogScrollbarTrack.setVisibility(View.GONE);
            return;
        }

        catalogScrollbarTrack.setVisibility(View.VISIBLE);
        int trackHeight = catalogScrollbarTrack.getHeight();
        if (trackHeight <= 0) {
            catalogScrollbarTrack.post(this::updateScrollbar);
            return;
        }

        float visibleRatio = (float) extent / range;
        int minThumbH = (int) dpToPx(18);
        int thumbHeight = Math.max(minThumbH, (int) (trackHeight * visibleRatio));

        int scrollableDistance = range - extent;
        float scrollRatio = scrollableDistance > 0 ? (float) offset / scrollableDistance : 0f;
        scrollRatio = Math.max(0f, Math.min(1f, scrollRatio));

        int maxThumbTravel = trackHeight - thumbHeight;
        float thumbTop = scrollRatio * maxThumbTravel;

        ViewGroup.LayoutParams lp = catalogScrollbarThumb.getLayoutParams();
        if (lp != null && lp.height != thumbHeight) {
            lp.height = thumbHeight;
            catalogScrollbarThumb.setLayoutParams(lp);
        }
        catalogScrollbarThumb.setTranslationY(thumbTop);
    }

    private void updateScopeCapsuleUi() {
        if (currentScope == SettingScope.GLOBAL) {
            updateCapsuleSelection(optScopeGlobal, optScopeShelf, optScopeSingle);
        } else if (currentScope == SettingScope.SHELF) {
            updateCapsuleSelection(optScopeShelf, optScopeGlobal, optScopeSingle);
        } else {
            updateCapsuleSelection(optScopeSingle, optScopeGlobal, optScopeShelf);
        }
    }

    private void updateCapsuleSelection(TextView selected, TextView... unselected) {
        if (selected == null) return;
        selected.setBackgroundResource(R.drawable.bg_capsule_item_selected);
        if (currentPalette != null) {
            selected.setTextColor(currentPalette.accentPrimary);
            if (currentPalette.isDark) {
                GradientDrawable d = new GradientDrawable();
                d.setCornerRadius(dpToPx(999));
                d.setColor(0x28FFFFFF);
                d.setStroke((int) dpToPx(1), 0x40FFFFFF);
                selected.setBackground(d);
            }
        }
        for (TextView u : unselected) {
            if (u != null) {
                u.setBackgroundResource(android.R.color.transparent);
                if (currentPalette != null) {
                    u.setTextColor(currentPalette.textSub);
                }
            }
        }
    }

    public void applyTheme(ReaderThemePalette palette) {
        if (palette == null) return;
        this.currentPalette = palette;

        if (tvCatalogMainTitle != null) tvCatalogMainTitle.setTextColor(palette.textHeavy);
        if (tvCatalogCountSubtitle != null) tvCatalogCountSubtitle.setTextColor(palette.textSub);

        styleCarvedButton(btnReparse, palette);
        if (ivDrawerReparse != null) ivDrawerReparse.setColorFilter(palette.textSub);
        if (tvDrawerReparse != null) tvDrawerReparse.setTextColor(palette.textSub);

        styleCarvedButton(btnChangeRules, palette);
        if (ivDrawerRules != null) ivDrawerRules.setColorFilter(palette.textSub);
        if (tvDrawerRules != null) tvDrawerRules.setTextColor(palette.textSub);

        // 更改规则子页面主题样式
        updateScopeCapsuleUi();

        styleCarvedButton(btnRuleResetDefault, palette);
        if (btnRuleResetDefault != null) btnRuleResetDefault.setTextColor(palette.textSub);

        styleCarvedButton(btnRuleSave, palette);
        if (btnRuleSave != null) btnRuleSave.setTextColor(palette.textSub);

        if (tvRuleStatusHint != null) {
            tvRuleStatusHint.setTextColor(palette.textSub);
        }

        if (etChapterRuleRegex != null) {
            GradientDrawable etBg = new GradientDrawable();
            etBg.setCornerRadius(dpToPx(6));
            etBg.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
            etBg.setStroke((int) dpToPx(1), palette.carveBorder);
            etChapterRuleRegex.setBackground(etBg);
            etChapterRuleRegex.setTextColor(palette.textBody);
            etChapterRuleRegex.setHintTextColor((palette.textSub & 0x00FFFFFF) | (0x99 << 24));
        }

        updateButtonTouchEffects();

        if (catalogDivider != null) catalogDivider.setBackgroundColor(palette.carveDivider);

        if (catalogAdapter != null) {
            catalogAdapter.setPalette(palette.accentPrimary, palette.accentSubtle, palette.textBody, palette.textLight);
        }

        // 目录微型竖直滑动指示条主题配色
        if (catalogScrollbarTrack != null && catalogScrollbarThumb != null) {
            int trackColor = (palette.carveDivider & 0x00FFFFFF) | (0x24 << 24);
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setShape(GradientDrawable.RECTANGLE);
            trackBg.setCornerRadius(dpToPx(1.5f));
            trackBg.setColor(trackColor);
            catalogScrollbarTrack.setBackground(trackBg);

            int thumbColor = (palette.textSub & 0x00FFFFFF) | (0x55 << 24);
            GradientDrawable thumbBg = new GradientDrawable();
            thumbBg.setShape(GradientDrawable.RECTANGLE);
            thumbBg.setCornerRadius(dpToPx(1.5f));
            thumbBg.setColor(thumbColor);
            catalogScrollbarThumb.setBackground(thumbBg);
        }
    }

    private void styleCarvedButton(View btn, ReaderThemePalette palette) {
        if (btn == null || palette == null) return;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dpToPx(6));
        gd.setColor(palette.isDark ? 0x14FFFFFF : 0x0A000000);
        gd.setStroke((int) dpToPx(1), palette.carveBorder);
        btn.setBackground(gd);
    }

    private float dpToPx(float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }
}
