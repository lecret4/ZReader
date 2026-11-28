package io.github.lecret4.zreader.ao3.ui;

import android.os.Handler;
import android.os.Looper;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.ao3.adapter.Ao3AutocompleteAdapter;
import io.github.lecret4.zreader.ao3.network.Ao3ApiService;
import io.github.lecret4.zreader.ao3.network.Ao3RealApiService;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3Rating;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;
import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AO3 全能筛选器抽屉 (Ao3FilterBottomSheetDialog)
 * 严格按照用户指定的 22 项官方顺序排版渲染，完全兼容多主题。
 */
public class Ao3FilterBottomSheetDialog extends BottomSheetDialog implements Themable {

    public interface OnFilterApplyListener {
        void onApply(Ao3FilterParams params);
    }

    public interface OnKeywordChangeListener {
        void onKeywordChanged(String keyword);
    }

    private final Ao3FilterParams params;
    private final Ao3ApiService apiService;
    private OnFilterApplyListener applyListener;
    private OnKeywordChangeListener keywordChangeListener;
    private boolean isSyncingKeyword = false;
    private ThemePalette currentPalette;

    // Header & Root Views
    private View drawerRoot;
    private View drawerHeaderContainer;
    private View drawerHandleBar;
    private TextView tvDrawerTitle;
    private TextView btnDrawerReset;
    private View dividerHeader;

    // 22 个筛选项 Views (严格按照指定顺序)
    // 1. any field
    private EditText etKeyword;
    // 2. title
    private EditText etTitle;
    // 3. creator
    private EditText etCreator;
    // 4. date
    private EditText etDate;
    // 5. completion status
    private LinearLayout gridCompletionContainer;
    // 6. crossovers
    private LinearLayout gridCrossoverContainer;
    // 7. single chapter
    private LinearLayout gridSingleChapterContainer;
    // 8. word count
    private LinearLayout gridWordsContainer;
    private LinearLayout layoutCustomWordBox;
    private TextView tvCustomWordHash;
    private EditText etCustomWordRule;
    // 9. language
    private LinearLayout gridLanguageContainer;
    private LinearLayout layoutCustomLanguageBox;
    private TextView tvCustomLanguageHash;
    private EditText etCustomLanguageCode;
    // 10. fandoms
    private TagFlowLayout flowFandomChips;
    private EditText etFandom;
    private RecyclerView rvFandomSuggest;
    // 11. rating
    private LinearLayout gridRatingContainer;
    // 12. warnings
    private LinearLayout gridWarningsContainer;
    // 13. categories
    private LinearLayout gridCategoryContainer;
    // 14. characters
    private TagFlowLayout flowCharacterChips;
    private EditText etCharacter;
    private RecyclerView rvCharSuggest;
    // 15. relationships
    private TagFlowLayout flowRelationshipChips;
    private EditText etRelationship;
    private RecyclerView rvRelSuggest;
    // 16. additional tags
    private TagFlowLayout flowAdditionalTagsChips;
    private EditText etAdditionalTags;
    private RecyclerView rvAdditionalSuggest;
    // 17. hits
    private EditText etHits;
    // 18. kudos
    private EditText etKudos;
    // 19. comments
    private EditText etComments;
    // 20. bookmarks
    private EditText etBookmarks;
    // 21. sort by
    private LinearLayout gridSortContainer;
    // 22. sort direction
    private LinearLayout gridSortDirectionContainer;

    // Footer
    private View drawerFooter;
    private TextView btnApplyFilter;

    // 联想 Adapters
    private Ao3AutocompleteAdapter fandomSuggestAdapter;
    private Ao3AutocompleteAdapter relSuggestAdapter;
    private Ao3AutocompleteAdapter charSuggestAdapter;
    private Ao3AutocompleteAdapter additionalSuggestAdapter;

    private final Handler filterDebounceHandler = new Handler(Looper.getMainLooper());
    private Runnable fandomDebounceRunnable;
    private Runnable relDebounceRunnable;
    private Runnable charDebounceRunnable;
    private Runnable additionalDebounceRunnable;
    private static final long DEBOUNCE_MS = 300L;

    // 临时编辑状态
    private final Set<String> selectedFandoms = new LinkedHashSet<>();
    private final Set<String> selectedCharacters = new LinkedHashSet<>();
    private final Set<String> selectedRelationships = new LinkedHashSet<>();
    private final Set<String> selectedAdditionalTags = new LinkedHashSet<>();
    private final Set<Ao3Rating> selectedRatings = new HashSet<>();
    private final Set<Ao3Warning> selectedWarnings = new HashSet<>();
    private final Set<String> selectedCategories = new HashSet<>();
    private Ao3FilterParams.CompletionFilter selectedCompletion = Ao3FilterParams.CompletionFilter.ALL;
    private Ao3FilterParams.CrossoverFilter selectedCrossover = Ao3FilterParams.CrossoverFilter.ALL;
    private Ao3FilterParams.SingleChapterFilter selectedSingleChapter = Ao3FilterParams.SingleChapterFilter.ALL;
    private Ao3FilterParams.WordFilterMode selectedWordMode = Ao3FilterParams.WordFilterMode.ALL;
    private Ao3FilterParams.LanguageFilterMode selectedLanguageMode = Ao3FilterParams.LanguageFilterMode.ALL;
    private Ao3FilterParams.SortOrder selectedSort = Ao3FilterParams.SortOrder.DATE_UPDATED;
    private Ao3FilterParams.SortDirection selectedSortDirection = Ao3FilterParams.SortDirection.DESC;

    public Ao3FilterBottomSheetDialog(@NonNull Context context, @NonNull Ao3FilterParams initialParams, ThemePalette palette) {
        super(context);
        this.params = initialParams.clone();
        this.currentPalette = palette;
        this.apiService = Ao3RealApiService.getInstance(context);

        this.selectedFandoms.addAll(params.getFandoms());
        this.selectedCharacters.addAll(params.getCharacters());
        this.selectedRelationships.addAll(params.getRelationships());
        this.selectedAdditionalTags.addAll(params.getAdditionalTagsSet());
        this.selectedRatings.addAll(params.getRatings());
        this.selectedWarnings.addAll(params.getWarnings());
        this.selectedCategories.addAll(params.getCategories());
        this.selectedCompletion = params.getCompletion();
        this.selectedCrossover = params.getCrossover();
        this.selectedSingleChapter = params.getSingleChapter();
        this.selectedWordMode = params.getWordMode();
        this.selectedLanguageMode = params.getLanguageMode();
        this.selectedSort = params.getSortOrder();
        this.selectedSortDirection = params.getSortDirection();
    }

    public void setOnFilterApplyListener(OnFilterApplyListener listener) {
        this.applyListener = listener;
    }

    public void setOnKeywordChangeListener(OnKeywordChangeListener listener) {
        this.keywordChangeListener = listener;
    }

    public void setKeyword(String keyword) {
        if (etKeyword == null) {
            params.setKeyword(keyword);
            return;
        }
        isSyncingKeyword = true;
        try {
            String current = etKeyword.getText().toString();
            if (!current.equals(keyword)) {
                etKeyword.setText(keyword);
                if (keyword != null) {
                    etKeyword.setSelection(keyword.length());
                }
            }
            params.setKeyword(keyword);
        } finally {
            isSyncingKeyword = false;
        }
    }

    public String getKeyword() {
        if (etKeyword != null) {
            return etKeyword.getText().toString();
        }
        return params.getKeyword();
    }

    public void setCharacter(String character) {
        selectedCharacters.clear();
        if (character != null && !character.trim().isEmpty()) {
            selectedCharacters.add(character.trim());
        }
        params.setCharacter(character);
        if (etCharacter != null) {
            etCharacter.setText("");
        }
        renderAllTagChips();
    }

    public void setRelationship(String relationship) {
        selectedRelationships.clear();
        if (relationship != null && !relationship.trim().isEmpty()) {
            selectedRelationships.add(relationship.trim());
        }
        params.setRelationship(relationship);
        if (etRelationship != null) {
            etRelationship.setText("");
        }
        renderAllTagChips();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_ao3_filter);

        initViews();
        setupInputWatchers();
        renderAllGrids();
        renderAllTagChips();
        updateCustomWordBoxVisibility();
        updateCustomLanguageBoxVisibility();
        applyTheme(resolveActivePalette());

        View bottomSheetInternal = (View) findViewById(R.id.drawer_root).getParent();
        if (bottomSheetInternal != null) {
            bottomSheetInternal.setBackgroundColor(Color.TRANSPARENT);
            BottomSheetBehavior<?> behavior = BottomSheetBehavior.from(bottomSheetInternal);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
            int screenHeight = getContext().getResources().getDisplayMetrics().heightPixels;
            int maxAllowedHeight = (int) (screenHeight * 0.90f);
            try {
                behavior.setMaxHeight(maxAllowedHeight);
            } catch (Throwable t) {
                ViewGroup.LayoutParams lp = bottomSheetInternal.getLayoutParams();
                if (lp != null) {
                    lp.height = maxAllowedHeight;
                    bottomSheetInternal.setLayoutParams(lp);
                }
            }
        }
    }

    @NonNull
    private ThemePalette resolveActivePalette() {
        if (currentPalette != null) return currentPalette;
        return ThemeManager.getInstance(getContext()).resolvePalette(getThemeScope());
    }

    private void applyDialogNavigationBar(@NonNull ThemePalette palette) {
        ThemeBinder.applyDialogSystemBars(getWindow(), palette.navBarBg);
    }

    @Override
    protected void onStart() {
        super.onStart();
        applyDialogNavigationBar(resolveActivePalette());
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyDialogNavigationBar(resolveActivePalette());
    }

    private void initViews() {
        drawerRoot = findViewById(R.id.drawer_root);
        drawerHeaderContainer = findViewById(R.id.drawer_header_container);
        drawerHandleBar = findViewById(R.id.drawer_handle_bar);
        tvDrawerTitle = findViewById(R.id.tv_drawer_title);
        btnDrawerReset = findViewById(R.id.btn_drawer_reset);
        dividerHeader = findViewById(R.id.divider_drawer_header);

        // 1. any field
        etKeyword = findViewById(R.id.et_filter_keyword);
        // 2. title
        etTitle = findViewById(R.id.et_filter_title);
        // 3. creator
        etCreator = findViewById(R.id.et_filter_creator);
        // 4. date
        etDate = findViewById(R.id.et_filter_date);
        // 5. completion status
        gridCompletionContainer = findViewById(R.id.grid_completion_container);
        // 6. crossovers
        gridCrossoverContainer = findViewById(R.id.grid_crossover_container);
        // 7. single chapter
        gridSingleChapterContainer = findViewById(R.id.grid_single_chapter_container);
        // 8. word count
        gridWordsContainer = findViewById(R.id.grid_words_container);
        layoutCustomWordBox = findViewById(R.id.layout_custom_word_box);
        tvCustomWordHash = findViewById(R.id.tv_custom_word_hash);
        etCustomWordRule = findViewById(R.id.et_custom_word_rule);
        // 9. language
        gridLanguageContainer = findViewById(R.id.grid_language_container);
        layoutCustomLanguageBox = findViewById(R.id.layout_custom_language_box);
        tvCustomLanguageHash = findViewById(R.id.tv_custom_language_hash);
        etCustomLanguageCode = findViewById(R.id.et_custom_language_code);
        // 10. fandoms
        flowFandomChips = findViewById(R.id.flow_fandom_chips);
        etFandom = findViewById(R.id.et_filter_fandom);
        rvFandomSuggest = findViewById(R.id.rv_fandom_suggest);
        // 11. rating
        gridRatingContainer = findViewById(R.id.grid_rating_container);
        // 12. warnings
        gridWarningsContainer = findViewById(R.id.grid_warnings_container);
        // 13. categories
        gridCategoryContainer = findViewById(R.id.grid_category_container);
        // 14. characters
        flowCharacterChips = findViewById(R.id.flow_character_chips);
        etCharacter = findViewById(R.id.et_filter_character);
        rvCharSuggest = findViewById(R.id.rv_char_suggest);
        // 15. relationships
        flowRelationshipChips = findViewById(R.id.flow_relationship_chips);
        etRelationship = findViewById(R.id.et_filter_relationship);
        rvRelSuggest = findViewById(R.id.rv_rel_suggest);
        // 16. additional tags
        flowAdditionalTagsChips = findViewById(R.id.flow_additional_tags_chips);
        etAdditionalTags = findViewById(R.id.et_filter_additional_tags);
        rvAdditionalSuggest = findViewById(R.id.rv_additional_suggest);
        // 17. hits
        etHits = findViewById(R.id.et_filter_hits);
        // 18. kudos
        etKudos = findViewById(R.id.et_filter_kudos);
        // 19. comments
        etComments = findViewById(R.id.et_filter_comments);
        // 20. bookmarks
        etBookmarks = findViewById(R.id.et_filter_bookmarks);
        // 21. sort by
        gridSortContainer = findViewById(R.id.grid_sort_container);
        // 22. sort direction
        gridSortDirectionContainer = findViewById(R.id.grid_sort_direction_container);

        drawerFooter = findViewById(R.id.drawer_footer);
        btnApplyFilter = findViewById(R.id.btn_apply_filter);

        // 绑定已有参数数据
        etKeyword.setText(params.getKeyword());
        etTitle.setText(params.getTitle());
        etCreator.setText(params.getCreator());
        etDate.setText(params.getDate());
        etCustomWordRule.setText(params.getCustomWordRule());
        etCustomLanguageCode.setText(params.getCustomLanguage());
        etFandom.setText("");
        etCharacter.setText("");
        etRelationship.setText("");
        etAdditionalTags.setText("");
        etHits.setText(params.getHits());
        etKudos.setText(params.getKudos());
        etComments.setText(params.getComments());
        etBookmarks.setText(params.getBookmarks());

        btnDrawerReset.setOnClickListener(v -> {
            params.reset();
            selectedRatings.clear();
            selectedWarnings.clear();
            selectedCategories.clear();
            selectedCompletion = Ao3FilterParams.CompletionFilter.ALL;
            selectedCrossover = Ao3FilterParams.CrossoverFilter.ALL;
            selectedSingleChapter = Ao3FilterParams.SingleChapterFilter.ALL;
            selectedWordMode = Ao3FilterParams.WordFilterMode.ALL;
            selectedLanguageMode = Ao3FilterParams.LanguageFilterMode.ALL;
            selectedSort = Ao3FilterParams.SortOrder.DATE_UPDATED;
            selectedSortDirection = Ao3FilterParams.SortDirection.DESC;
            selectedFandoms.clear();
            selectedCharacters.clear();
            selectedRelationships.clear();
            selectedAdditionalTags.clear();

            etKeyword.setText("");
            etTitle.setText("");
            etCreator.setText("");
            etDate.setText("");
            etCustomWordRule.setText("");
            etCustomLanguageCode.setText("");
            etFandom.setText("");
            etCharacter.setText("");
            etRelationship.setText("");
            etAdditionalTags.setText("");
            etHits.setText("");
            etKudos.setText("");
            etComments.setText("");
            etBookmarks.setText("");

            renderAllGrids();
            renderAllTagChips();
            updateCustomWordBoxVisibility();
            updateCustomLanguageBoxVisibility();
        });

        TouchEffectHelper.attach(btnApplyFilter, TouchEffectHelper.SCALE_TILE, 1.0f,
                (v, isPressed) -> {
                    ThemePalette p = currentPalette != null ? currentPalette : ThemePalette.getDefault();
                    float density = v.getResources().getDisplayMetrics().density;
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(p.accent);
                    bg.setCornerRadius(8 * density);
                    if (isPressed) {
                        bg.setStroke((int) (2.0f * density), p.surfaceBg);
                    } else {
                        bg.setStroke(0, Color.TRANSPARENT);
                    }
                    v.setBackground(bg);
                },
                v -> {
            // 如果输入框还留有内容，没有将其作为已确定筛选项放上去：等价于提交前帮用户按了一下回车
            String fandomLeft = etFandom.getText().toString().trim();
            if (!fandomLeft.isEmpty()) {
                addFandomTag(fandomLeft);
                etFandom.setText("");
            }
            String charLeft = etCharacter.getText().toString().trim();
            if (!charLeft.isEmpty()) {
                addCharacterTag(charLeft);
                etCharacter.setText("");
            }
            String relLeft = etRelationship.getText().toString().trim();
            if (!relLeft.isEmpty()) {
                addRelationshipTag(relLeft);
                etRelationship.setText("");
            }
            String addTagLeft = etAdditionalTags.getText().toString().trim();
            if (!addTagLeft.isEmpty()) {
                addAdditionalTag(addTagLeft);
                etAdditionalTags.setText("");
            }

            saveCurrentStateToParams();
            if (applyListener != null) {
                applyListener.onApply(params);
            }
            dismiss();
        });
    }

    private void addFandomTag(String text) {
        if (text == null) return;
        String trimmed = text.trim();
        if (!trimmed.isEmpty()) {
            selectedFandoms.add(trimmed);
            renderAllTagChips();
        }
    }

    private void addCharacterTag(String text) {
        if (text == null) return;
        String trimmed = text.trim();
        if (!trimmed.isEmpty()) {
            selectedCharacters.add(trimmed);
            renderAllTagChips();
        }
    }

    private void addRelationshipTag(String text) {
        if (text == null) return;
        String trimmed = text.trim();
        if (!trimmed.isEmpty()) {
            selectedRelationships.add(trimmed);
            renderAllTagChips();
        }
    }

    private void addAdditionalTag(String text) {
        if (text == null) return;
        String trimmed = text.trim();
        if (!trimmed.isEmpty()) {
            selectedAdditionalTags.add(trimmed);
            renderAllTagChips();
        }
    }

    private void renderAllTagChips() {
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        renderFieldChips(flowFandomChips, selectedFandoms, palette, this::renderAllTagChips);
        renderFieldChips(flowCharacterChips, selectedCharacters, palette, this::renderAllTagChips);
        renderFieldChips(flowRelationshipChips, selectedRelationships, palette, this::renderAllTagChips);
        renderFieldChips(flowAdditionalTagsChips, selectedAdditionalTags, palette, this::renderAllTagChips);
    }

    private void renderFieldChips(TagFlowLayout flowLayout, Set<String> tags, ThemePalette palette, Runnable onChange) {
        if (flowLayout == null) return;
        flowLayout.removeAllViews();
        if (tags == null || tags.isEmpty()) {
            flowLayout.setVisibility(View.GONE);
            return;
        }
        flowLayout.setVisibility(View.VISIBLE);
        float density = getContext().getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (4 * density);

        for (String tag : new ArrayList<>(tags)) {
            LinearLayout chip = new LinearLayout(getContext());
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(palette.surfaceBg);
            bg.setCornerRadius(12 * density);
            bg.setStroke((int) (1 * density), palette.divider);
            chip.setBackground(bg);

            TextView tvText = new TextView(getContext());
            tvText.setText(tag);
            tvText.setTextSize(11.5f);
            tvText.setTextColor(palette.primaryText);
            chip.addView(tvText);

            TextView tvClose = new TextView(getContext());
            tvClose.setText("  ×");
            tvClose.setTextSize(12f);
            tvClose.setTypeface(null, Typeface.BOLD);
            tvClose.setTextColor(palette.textSecondary);
            chip.addView(tvClose);

            chip.setOnClickListener(v -> {
                tags.remove(tag);
                onChange.run();
            });

            flowLayout.addView(chip);
        }
    }

    private void saveCurrentStateToParams() {
        params.setKeyword(etKeyword.getText().toString().trim());
        params.setTitle(etTitle.getText().toString().trim());
        params.setCreator(etCreator.getText().toString().trim());
        params.setDate(etDate.getText().toString().trim());
        params.setCompletion(selectedCompletion);
        params.setCrossover(selectedCrossover);
        params.setSingleChapter(selectedSingleChapter);
        params.setWordMode(selectedWordMode);
        params.setCustomWordRule(etCustomWordRule.getText().toString().trim());
        params.setLanguageMode(selectedLanguageMode);
        params.setCustomLanguage(etCustomLanguageCode.getText().toString().trim());
        params.setFandoms(selectedFandoms);
        params.setRatings(selectedRatings);
        params.setWarnings(selectedWarnings);
        params.setCategories(selectedCategories);
        params.setCharacters(selectedCharacters);
        params.setRelationships(selectedRelationships);
        params.setAdditionalTagsSet(selectedAdditionalTags);
        params.setHits(etHits.getText().toString().trim());
        params.setKudos(etKudos.getText().toString().trim());
        params.setComments(etComments.getText().toString().trim());
        params.setBookmarks(etBookmarks.getText().toString().trim());
        params.setSortOrder(selectedSort);
        params.setSortDirection(selectedSortDirection);
    }

    private void setupInputWatchers() {
        // 0. 全字段 / 关键词输入
        etKeyword.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!isSyncingKeyword) {
                    params.setKeyword(s.toString());
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // 1. 同人圈联想与确认
        fandomSuggestAdapter = new Ao3AutocompleteAdapter(getContext());
        rvFandomSuggest.setLayoutManager(new LinearLayoutManager(getContext()));
        rvFandomSuggest.setAdapter(fandomSuggestAdapter);
        fandomSuggestAdapter.setClickListener(s -> {
            addFandomTag(s.getText());
            etFandom.setText("");
            rvFandomSuggest.setVisibility(View.GONE);
        });
        etFandom.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                String val = etFandom.getText().toString().trim();
                if (!val.isEmpty()) {
                    addFandomTag(val);
                    etFandom.setText("");
                    rvFandomSuggest.setVisibility(View.GONE);
                    return true;
                }
            }
            return false;
        });
        etFandom.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String str = s.toString();
                if (fandomDebounceRunnable != null) {
                    filterDebounceHandler.removeCallbacks(fandomDebounceRunnable);
                }
                fandomDebounceRunnable = () -> querySuggest(str, "fandom", rvFandomSuggest, fandomSuggestAdapter);
                filterDebounceHandler.postDelayed(fandomDebounceRunnable, DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // 2. 角色联想与确认
        charSuggestAdapter = new Ao3AutocompleteAdapter(getContext());
        rvCharSuggest.setLayoutManager(new LinearLayoutManager(getContext()));
        rvCharSuggest.setAdapter(charSuggestAdapter);
        charSuggestAdapter.setClickListener(s -> {
            addCharacterTag(s.getText());
            etCharacter.setText("");
            rvCharSuggest.setVisibility(View.GONE);
        });
        etCharacter.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                String val = etCharacter.getText().toString().trim();
                if (!val.isEmpty()) {
                    addCharacterTag(val);
                    etCharacter.setText("");
                    rvCharSuggest.setVisibility(View.GONE);
                    return true;
                }
            }
            return false;
        });
        etCharacter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String str = s.toString();
                if (charDebounceRunnable != null) {
                    filterDebounceHandler.removeCallbacks(charDebounceRunnable);
                }
                charDebounceRunnable = () -> querySuggest(str, "character", rvCharSuggest, charSuggestAdapter);
                filterDebounceHandler.postDelayed(charDebounceRunnable, DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // 3. 配对联想与确认
        relSuggestAdapter = new Ao3AutocompleteAdapter(getContext());
        rvRelSuggest.setLayoutManager(new LinearLayoutManager(getContext()));
        rvRelSuggest.setAdapter(relSuggestAdapter);
        relSuggestAdapter.setClickListener(s -> {
            addRelationshipTag(s.getText());
            etRelationship.setText("");
            rvRelSuggest.setVisibility(View.GONE);
        });
        etRelationship.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                String val = etRelationship.getText().toString().trim();
                if (!val.isEmpty()) {
                    addRelationshipTag(val);
                    etRelationship.setText("");
                    rvRelSuggest.setVisibility(View.GONE);
                    return true;
                }
            }
            return false;
        });
        etRelationship.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String str = s.toString();
                if (relDebounceRunnable != null) {
                    filterDebounceHandler.removeCallbacks(relDebounceRunnable);
                }
                relDebounceRunnable = () -> querySuggest(str, "relationship", rvRelSuggest, relSuggestAdapter);
                filterDebounceHandler.postDelayed(relDebounceRunnable, DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // 4. 其他自由标签联想与确认
        additionalSuggestAdapter = new Ao3AutocompleteAdapter(getContext());
        rvAdditionalSuggest.setLayoutManager(new LinearLayoutManager(getContext()));
        rvAdditionalSuggest.setAdapter(additionalSuggestAdapter);
        additionalSuggestAdapter.setClickListener(s -> {
            addAdditionalTag(s.getText());
            etAdditionalTags.setText("");
            rvAdditionalSuggest.setVisibility(View.GONE);
        });
        etAdditionalTags.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                String val = etAdditionalTags.getText().toString().trim();
                if (!val.isEmpty()) {
                    addAdditionalTag(val);
                    etAdditionalTags.setText("");
                    rvAdditionalSuggest.setVisibility(View.GONE);
                    return true;
                }
            }
            return false;
        });
        etAdditionalTags.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String str = s.toString();
                if (additionalDebounceRunnable != null) {
                    filterDebounceHandler.removeCallbacks(additionalDebounceRunnable);
                }
                additionalDebounceRunnable = () -> querySuggest(str, "freeform", rvAdditionalSuggest, additionalSuggestAdapter);
                filterDebounceHandler.postDelayed(additionalDebounceRunnable, DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void querySuggest(String q, String category, RecyclerView rv, Ao3AutocompleteAdapter adapter) {
        if (q.trim().isEmpty()) {
            rv.setVisibility(View.GONE);
            return;
        }
        apiService.getSuggestions(q, category, new Ao3ApiService.Callback<List<Ao3Suggestion>>() {
            @Override
            public void onSuccess(List<Ao3Suggestion> result) {
                if (result == null || result.isEmpty()) {
                    rv.setVisibility(View.GONE);
                } else {
                    List<Ao3Suggestion> filtered = new ArrayList<>();
                    for (Ao3Suggestion s : result) {
                        if (!Ao3RealApiService.isUninformativeSuggestion(s.getText())) {
                            filtered.add(s);
                        }
                    }
                    if (filtered.isEmpty()) {
                        rv.setVisibility(View.GONE);
                    } else {
                        adapter.setSuggestions(filtered, q);
                        rv.setVisibility(View.VISIBLE);
                    }
                }
            }

            @Override
            public void onError(Throwable error) {
                rv.setVisibility(View.GONE);
            }
        });
    }

    private void renderAllGrids() {
        Context ctx = getContext();
        ThemePalette palette = currentPalette != null ? currentPalette : ThemePalette.getDefault();
        float density = ctx.getResources().getDisplayMetrics().density;

        // 5. 完结状态 (Completion: 3列网格)
        List<GridItem<Ao3FilterParams.CompletionFilter>> compItems = new ArrayList<>();
        compItems.add(new GridItem<>(Ao3FilterParams.CompletionFilter.COMPLETED_ONLY, ctx.getString(R.string.ao3_filter_completed_only), selectedCompletion == Ao3FilterParams.CompletionFilter.COMPLETED_ONLY));
        compItems.add(new GridItem<>(Ao3FilterParams.CompletionFilter.IN_PROGRESS, ctx.getString(R.string.ao3_filter_in_progress), selectedCompletion == Ao3FilterParams.CompletionFilter.IN_PROGRESS));
        populateGrid(gridCompletionContainer, compItems, 3, palette, density, (item) -> {
            if (selectedCompletion == item.key) {
                selectedCompletion = Ao3FilterParams.CompletionFilter.ALL;
            } else {
                selectedCompletion = item.key;
            }
            renderAllGrids();
        });

        // 6. 跨圈作品 (Crossovers: 3列网格)
        List<GridItem<Ao3FilterParams.CrossoverFilter>> crossItems = new ArrayList<>();
        crossItems.add(new GridItem<>(Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS, ctx.getString(R.string.ao3_filter_exclude_crossovers), selectedCrossover == Ao3FilterParams.CrossoverFilter.EXCLUDE_CROSSOVERS));
        crossItems.add(new GridItem<>(Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS, ctx.getString(R.string.ao3_filter_only_crossovers), selectedCrossover == Ao3FilterParams.CrossoverFilter.ONLY_CROSSOVERS));
        populateGrid(gridCrossoverContainer, crossItems, 3, palette, density, (item) -> {
            if (selectedCrossover == item.key) {
                selectedCrossover = Ao3FilterParams.CrossoverFilter.ALL;
            } else {
                selectedCrossover = item.key;
            }
            renderAllGrids();
        });

        // 7. 单章作品 (Single Chapter: 3列网格)
        List<GridItem<Ao3FilterParams.SingleChapterFilter>> singleItems = new ArrayList<>();
        singleItems.add(new GridItem<>(Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY, ctx.getString(R.string.ao3_filter_single_chapter_full), selectedSingleChapter == Ao3FilterParams.SingleChapterFilter.SINGLE_CHAPTER_ONLY));
        populateGrid(gridSingleChapterContainer, singleItems, 3, palette, density, (item) -> {
            if (selectedSingleChapter == item.key) {
                selectedSingleChapter = Ao3FilterParams.SingleChapterFilter.ALL;
            } else {
                selectedSingleChapter = item.key;
            }
            renderAllGrids();
        });

        // 8. 字数范围 (Words: 3列网格，6项)
        List<GridItem<Ao3FilterParams.WordFilterMode>> wordItems = new ArrayList<>();
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.GT_1000, "> 1,000", selectedWordMode == Ao3FilterParams.WordFilterMode.GT_1000));
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.GT_5000, "> 5,000", selectedWordMode == Ao3FilterParams.WordFilterMode.GT_5000));
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.GT_10000, "> 10,000", selectedWordMode == Ao3FilterParams.WordFilterMode.GT_10000));
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.GT_20000, "> 20,000", selectedWordMode == Ao3FilterParams.WordFilterMode.GT_20000));
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.GT_50000, "> 50,000", selectedWordMode == Ao3FilterParams.WordFilterMode.GT_50000));
        wordItems.add(new GridItem<>(Ao3FilterParams.WordFilterMode.CUSTOM, ctx.getString(R.string.ao3_filter_custom), selectedWordMode == Ao3FilterParams.WordFilterMode.CUSTOM));
        populateGrid(gridWordsContainer, wordItems, 3, palette, density, (item) -> {
            if (selectedWordMode == item.key) {
                selectedWordMode = Ao3FilterParams.WordFilterMode.ALL;
            } else {
                selectedWordMode = item.key;
            }
            renderAllGrids();
            updateCustomWordBoxVisibility();
        });

        // 9. 作品语言 (Language: 3列网格，3项)
        List<GridItem<Ao3FilterParams.LanguageFilterMode>> langItems = new ArrayList<>();
        langItems.add(new GridItem<>(Ao3FilterParams.LanguageFilterMode.ZH, ctx.getString(R.string.ao3_filter_lang_zh), selectedLanguageMode == Ao3FilterParams.LanguageFilterMode.ZH));
        langItems.add(new GridItem<>(Ao3FilterParams.LanguageFilterMode.EN, "English (en)", selectedLanguageMode == Ao3FilterParams.LanguageFilterMode.EN));
        langItems.add(new GridItem<>(Ao3FilterParams.LanguageFilterMode.CUSTOM, ctx.getString(R.string.ao3_filter_custom_code), selectedLanguageMode == Ao3FilterParams.LanguageFilterMode.CUSTOM));
        populateGrid(gridLanguageContainer, langItems, 3, palette, density, (item) -> {
            if (selectedLanguageMode == item.key) {
                selectedLanguageMode = Ao3FilterParams.LanguageFilterMode.ALL;
            } else {
                selectedLanguageMode = item.key;
            }
            renderAllGrids();
            updateCustomLanguageBoxVisibility();
        });

        // 11. 分级体系 (Rating: 3列网格，5项，多选)
        List<GridItem<Ao3Rating>> ratingItems = new ArrayList<>();
        ratingItems.add(new GridItem<>(Ao3Rating.GENERAL, ctx.getString(R.string.ao3_rating_general_label), selectedRatings.contains(Ao3Rating.GENERAL)));
        ratingItems.add(new GridItem<>(Ao3Rating.TEEN, ctx.getString(R.string.ao3_rating_teen_label), selectedRatings.contains(Ao3Rating.TEEN)));
        ratingItems.add(new GridItem<>(Ao3Rating.MATURE, ctx.getString(R.string.ao3_rating_mature_label), selectedRatings.contains(Ao3Rating.MATURE)));
        ratingItems.add(new GridItem<>(Ao3Rating.EXPLICIT, ctx.getString(R.string.ao3_rating_explicit_label), selectedRatings.contains(Ao3Rating.EXPLICIT)));
        ratingItems.add(new GridItem<>(Ao3Rating.NOT_RATED, ctx.getString(R.string.ao3_rating_not_rated_label), selectedRatings.contains(Ao3Rating.NOT_RATED)));
        populateGrid(gridRatingContainer, ratingItems, 3, palette, density, (item) -> {
            if (selectedRatings.contains(item.key)) {
                selectedRatings.remove(item.key);
            } else {
                selectedRatings.add(item.key);
            }
            renderAllGrids();
        });

        // 12. 警告体系 (Warnings: 3列网格，6项，多选)
        List<GridItem<Ao3Warning>> warningItems = new ArrayList<>();
        warningItems.add(new GridItem<>(Ao3Warning.CHOSE_NOT_TO_WARN, ctx.getString(R.string.ao3_filter_warning_chose_not_to_warn), selectedWarnings.contains(Ao3Warning.CHOSE_NOT_TO_WARN)));
        warningItems.add(new GridItem<>(Ao3Warning.NO_WARNINGS_APPLY, ctx.getString(R.string.ao3_filter_warning_no_warnings_apply), selectedWarnings.contains(Ao3Warning.NO_WARNINGS_APPLY)));
        warningItems.add(new GridItem<>(Ao3Warning.VIOLENCE, ctx.getString(R.string.ao3_filter_warning_violence), selectedWarnings.contains(Ao3Warning.VIOLENCE)));
        warningItems.add(new GridItem<>(Ao3Warning.MAJOR_DEATH, ctx.getString(R.string.ao3_filter_warning_major_death), selectedWarnings.contains(Ao3Warning.MAJOR_DEATH)));
        warningItems.add(new GridItem<>(Ao3Warning.RAPE_NON_CON, ctx.getString(R.string.ao3_filter_warning_rape_non_con), selectedWarnings.contains(Ao3Warning.RAPE_NON_CON)));
        warningItems.add(new GridItem<>(Ao3Warning.UNDERAGE, ctx.getString(R.string.ao3_filter_warning_underage), selectedWarnings.contains(Ao3Warning.UNDERAGE)));
        populateGrid(gridWarningsContainer, warningItems, 3, palette, density, (item) -> {
            if (selectedWarnings.contains(item.key)) {
                selectedWarnings.remove(item.key);
            } else {
                selectedWarnings.add(item.key);
            }
            renderAllGrids();
        });

        // 13. 取向分类 (Categories: 3列网格，6项，多选)
        List<GridItem<String>> catItems = new ArrayList<>();
        catItems.add(new GridItem<>("M/M", ctx.getString(R.string.ao3_filter_cat_mm), selectedCategories.contains("M/M")));
        catItems.add(new GridItem<>("F/M", ctx.getString(R.string.ao3_filter_cat_fm), selectedCategories.contains("F/M")));
        catItems.add(new GridItem<>("F/F", ctx.getString(R.string.ao3_filter_cat_ff), selectedCategories.contains("F/F")));
        catItems.add(new GridItem<>("Gen", ctx.getString(R.string.ao3_filter_cat_gen), selectedCategories.contains("Gen")));
        catItems.add(new GridItem<>("Multi", ctx.getString(R.string.ao3_filter_cat_multi), selectedCategories.contains("Multi")));
        catItems.add(new GridItem<>("Other", ctx.getString(R.string.ao3_filter_cat_other), selectedCategories.contains("Other")));
        populateGrid(gridCategoryContainer, catItems, 3, palette, density, (item) -> {
            if (selectedCategories.contains(item.key)) {
                selectedCategories.remove(item.key);
            } else {
                selectedCategories.add(item.key);
            }
            renderAllGrids();
        });

        // 21. 排序依据 (Sort By: 2列网格，10项)
        List<GridItem<Ao3FilterParams.SortOrder>> sortItems = new ArrayList<>();
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.DATE_UPDATED, ctx.getString(R.string.ao3_filter_sort_date_updated), selectedSort == Ao3FilterParams.SortOrder.DATE_UPDATED));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.BEST_MATCH, ctx.getString(R.string.ao3_filter_sort_best_match), selectedSort == Ao3FilterParams.SortOrder.BEST_MATCH));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.KUDOS, ctx.getString(R.string.ao3_filter_sort_kudos), selectedSort == Ao3FilterParams.SortOrder.KUDOS));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.WORDS, ctx.getString(R.string.ao3_filter_sort_words), selectedSort == Ao3FilterParams.SortOrder.WORDS));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.DATE_POSTED, ctx.getString(R.string.ao3_filter_sort_date_posted), selectedSort == Ao3FilterParams.SortOrder.DATE_POSTED));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.HITS, ctx.getString(R.string.ao3_filter_sort_hits), selectedSort == Ao3FilterParams.SortOrder.HITS));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.COMMENTS, ctx.getString(R.string.ao3_filter_sort_comments), selectedSort == Ao3FilterParams.SortOrder.COMMENTS));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.BOOKMARKS, ctx.getString(R.string.ao3_filter_sort_bookmarks), selectedSort == Ao3FilterParams.SortOrder.BOOKMARKS));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.AUTHOR, ctx.getString(R.string.ao3_filter_sort_author), selectedSort == Ao3FilterParams.SortOrder.AUTHOR));
        sortItems.add(new GridItem<>(Ao3FilterParams.SortOrder.TITLE, ctx.getString(R.string.ao3_filter_sort_title), selectedSort == Ao3FilterParams.SortOrder.TITLE));
        populateGrid(gridSortContainer, sortItems, 2, palette, density, (item) -> {
            selectedSort = item.key;
            renderAllGrids();
        });

        // 22. 排序方向 (Sort Direction: 2列网格，2项)
        List<GridItem<Ao3FilterParams.SortDirection>> dirItems = new ArrayList<>();
        dirItems.add(new GridItem<>(Ao3FilterParams.SortDirection.DESC, ctx.getString(R.string.ao3_filter_dir_desc), selectedSortDirection == Ao3FilterParams.SortDirection.DESC));
        dirItems.add(new GridItem<>(Ao3FilterParams.SortDirection.ASC, ctx.getString(R.string.ao3_filter_dir_asc), selectedSortDirection == Ao3FilterParams.SortDirection.ASC));
        populateGrid(gridSortDirectionContainer, dirItems, 2, palette, density, (item) -> {
            selectedSortDirection = item.key;
            renderAllGrids();
        });
    }

    private interface OnGridItemClickListener<T> {
        void onItemClick(GridItem<T> item);
    }

    private static class GridItem<T> {
        T key;
        String label;
        boolean selected;

        GridItem(T key, String label, boolean selected) {
            this.key = key;
            this.label = label;
            this.selected = selected;
        }
    }

    private <T> void populateGrid(LinearLayout container, List<GridItem<T>> items, int columns, ThemePalette palette, float density, OnGridItemClickListener<T> listener) {
        container.removeAllViews();
        int total = items.size();
        int rows = (int) Math.ceil((double) total / columns);
        int gapPx = (int) (6 * density);
        int heightPx = (int) (32 * density);
        int radiusPx = (int) (6 * density);

        for (int r = 0; r < rows; r++) {
            LinearLayout rowLayout = new LinearLayout(getContext());
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            if (r > 0) rowLp.topMargin = gapPx;
            rowLayout.setLayoutParams(rowLp);

            for (int c = 0; c < columns; c++) {
                int index = r * columns + c;
                if (index < total) {
                    GridItem<T> item = items.get(index);
                    TextView btn = new TextView(getContext());
                    btn.setText(item.label);
                    btn.setTextSize(11.5f);
                    btn.setGravity(Gravity.CENTER);
                    btn.setSingleLine(true);

                    LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(0, heightPx, 1f);
                    if (c > 0) btnLp.setMarginStart(gapPx);
                    btn.setLayoutParams(btnLp);

                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(radiusPx);
                    if (item.selected) {
                        btn.setTextColor(Color.WHITE);
                        btn.setTypeface(null, Typeface.BOLD);
                        bg.setColor(palette.accent);
                        bg.setStroke(0, 0);
                    } else {
                        btn.setTextColor(palette.textSecondary);
                        btn.setTypeface(null, Typeface.NORMAL);
                        bg.setColor(palette.surfaceBg);
                        bg.setStroke((int) (1 * density), palette.divider);
                    }
                    btn.setBackground(bg);
                    btn.setOnClickListener(v -> listener.onItemClick(item));
                    rowLayout.addView(btn);
                } else {
                    View placeholder = new View(getContext());
                    LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(0, heightPx, 1f);
                    if (c > 0) btnLp.setMarginStart(gapPx);
                    placeholder.setLayoutParams(btnLp);
                    placeholder.setVisibility(View.INVISIBLE);
                    rowLayout.addView(placeholder);
                }
            }
            container.addView(rowLayout);
        }
    }

    private void updateCustomWordBoxVisibility() {
        if (selectedWordMode == Ao3FilterParams.WordFilterMode.CUSTOM) {
            layoutCustomWordBox.setVisibility(View.VISIBLE);
            etCustomWordRule.requestFocus();
        } else {
            layoutCustomWordBox.setVisibility(View.GONE);
        }
    }

    private void updateCustomLanguageBoxVisibility() {
        if (selectedLanguageMode == Ao3FilterParams.LanguageFilterMode.CUSTOM) {
            layoutCustomLanguageBox.setVisibility(View.VISIBLE);
            etCustomLanguageCode.requestFocus();
        } else {
            layoutCustomLanguageBox.setVisibility(View.GONE);
        }
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        applyDialogNavigationBar(palette);
        if (drawerRoot == null) return;

        float density = getContext().getResources().getDisplayMetrics().density;

        // 抽屉整体背景 (顶部直角)
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(palette.primaryBg);
        drawerRoot.setBackground(rootBg);

        // 顶部固定头部与底部固定操作栏分别采用 App 主题顶栏底色 / 底栏底色
        if (drawerHeaderContainer != null) {
            drawerHeaderContainer.setBackgroundColor(palette.barBg);
        }
        if (drawerFooter != null) {
            drawerFooter.setBackgroundColor(palette.navBarBg);
        }

        // 手柄条
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(palette.divider);
        handleBg.setCornerRadius(2 * density);
        drawerHandleBar.setBackground(handleBg);

        // 标题与重置按钮
        tvDrawerTitle.setTextColor(palette.primaryText);
        btnDrawerReset.setTextColor(palette.accent);
        dividerHeader.setBackgroundColor(palette.divider);

        // 标签文字换色
        int[] labelIds = new int[]{
                R.id.label_any_field, R.id.label_title, R.id.label_creator, R.id.label_date,
                R.id.label_completion, R.id.label_crossover, R.id.label_single_chapter,
                R.id.label_words, R.id.label_language, R.id.label_fandom, R.id.label_rating,
                R.id.label_warnings, R.id.label_category, R.id.label_character, R.id.label_relationship,
                R.id.label_additional_tags, R.id.label_hits, R.id.label_kudos, R.id.label_comments,
                R.id.label_bookmarks, R.id.label_sort_by, R.id.label_sort_direction
        };
        for (int id : labelIds) {
            TextView tv = findViewById(id);
            if (tv != null) tv.setTextColor(palette.textSecondary);
        }

        int[] hintIds = new int[]{
                R.id.hint_words_rule, R.id.hint_language_rule, R.id.hint_rating_multiselect,
                R.id.hint_warnings_multiselect, R.id.hint_category_multiselect
        };
        for (int id : hintIds) {
            TextView tv = findViewById(id);
            if (tv != null) tv.setTextColor(palette.textMuted);
        }

        // 12 个自由输入框通用样式
        styleEditText(etKeyword, palette, density);
        styleEditText(etTitle, palette, density);
        styleEditText(etCreator, palette, density);
        styleEditText(etDate, palette, density);
        styleEditText(etFandom, palette, density);
        styleEditText(etCharacter, palette, density);
        styleEditText(etRelationship, palette, density);
        styleEditText(etAdditionalTags, palette, density);
        styleEditText(etHits, palette, density);
        styleEditText(etKudos, palette, density);
        styleEditText(etComments, palette, density);
        styleEditText(etBookmarks, palette, density);

        // 自定义字数输入框
        GradientDrawable customWordBoxBg = new GradientDrawable();
        customWordBoxBg.setColor(palette.surfaceBg);
        customWordBoxBg.setCornerRadius(8 * density);
        customWordBoxBg.setStroke((int) (1 * density), palette.accent, 4 * density, 3 * density);
        layoutCustomWordBox.setBackground(customWordBoxBg);
        tvCustomWordHash.setTextColor(palette.accent);
        etCustomWordRule.setTextColor(palette.primaryText);
        etCustomWordRule.setHintTextColor(palette.textMuted);

        // 自定义语言输入框
        GradientDrawable customLangBoxBg = new GradientDrawable();
        customLangBoxBg.setColor(palette.surfaceBg);
        customLangBoxBg.setCornerRadius(8 * density);
        customLangBoxBg.setStroke((int) (1 * density), palette.accent, 4 * density, 3 * density);
        layoutCustomLanguageBox.setBackground(customLangBoxBg);
        tvCustomLanguageHash.setTextColor(palette.accent);
        etCustomLanguageCode.setTextColor(palette.primaryText);
        etCustomLanguageCode.setHintTextColor(palette.textMuted);

        // 联想浮层换色
        if (fandomSuggestAdapter != null) fandomSuggestAdapter.applyTheme(palette);
        if (relSuggestAdapter != null) relSuggestAdapter.applyTheme(palette);
        if (charSuggestAdapter != null) charSuggestAdapter.applyTheme(palette);
        if (additionalSuggestAdapter != null) additionalSuggestAdapter.applyTheme(palette);

        // 应用按钮
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(palette.accent);
        btnBg.setCornerRadius(8 * density);
        btnApplyFilter.setBackground(btnBg);
        btnApplyFilter.setTextColor(Color.WHITE);

        renderAllGrids();
        renderAllTagChips();
    }

    private void styleEditText(EditText et, ThemePalette palette, float density) {
        if (et == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(palette.surfaceBg);
        bg.setCornerRadius(8 * density);
        bg.setStroke((int) (1 * density), palette.divider);
        et.setBackground(bg);
        et.setTextColor(palette.primaryText);
        et.setHintTextColor(palette.textMuted);
    }
}
