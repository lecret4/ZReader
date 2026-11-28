package io.github.lecret4.zreader.settings.definition.template;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderDropdownMenu;
import io.github.lecret4.zreader.common.dialog.ZReaderInputDialog;
import io.github.lecret4.zreader.common.dialog.ZReaderSelectionDialog;
import io.github.lecret4.zreader.settings.model.SettingScope;
import io.github.lecret4.zreader.settings.definition.ViewStatus;
import io.github.lecret4.zreader.settings.definition.ViewTemplate;
import io.github.lecret4.zreader.settings.definition.ViewType;
import io.github.lecret4.zreader.settings.model.AiConfig;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.translation.model.AIProfile;
import io.github.lecret4.zreader.translation.model.AIProfileManager;
import io.github.lecret4.zreader.translation.service.OpenAITranslationService;
import io.github.lecret4.zreader.translation.service.TestResult;
import io.github.lecret4.zreader.translation.service.TranslationCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Future;

/**
 * AI 接口配置复合模板 (对应 ViewType.AI_CONFIG)
 * 聚合 AI 接口 Profile 多套配置管理、Endpoint/Key/Model 输入及测试按钮。
 * 输入字段变更立刻且无感地写回当前配置，下拉框支持动态切换与“+ 新建配置”。
 */
public class AiConfigViewTemplate extends ViewTemplate {

    @androidx.annotation.StringRes
    private final int titleRes;
    @androidx.annotation.StringRes
    private final int subtitleRes;

    private boolean isUpdatingUi = false;
    private String currentProfileId = "";
    private ViewStatus currentStatus = ViewStatus.NORMAL;
    private AiConfig pendingBoundConfig;
    private OnValueChangedListener valueChangedListener;
    private ZReaderDropdownMenu profileDropdownMenu;

    private Future<?> activeTaskFuture;
    private int activeTaskId = 0;

    public AiConfigViewTemplate(@androidx.annotation.StringRes int titleRes, @androidx.annotation.StringRes int subtitleRes) {
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
    }

    public AiConfigViewTemplate() {
        this(R.string.settings_trans_api_config_title, R.string.settings_trans_api_config_subtitle);
    }

    @Override
    public ViewType getViewType() {
        return ViewType.AI_CONFIG;
    }

    @androidx.annotation.StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @androidx.annotation.StringRes
    public int getSubtitleRes() {
        return subtitleRes;
    }

    public String getTitle(@Nullable Context context) {
        return context != null && titleRes != 0 ? context.getString(titleRes) : "";
    }

    public String getSubtitle(@Nullable Context context) {
        return context != null && subtitleRes != 0 ? context.getString(subtitleRes) : "";
    }

    @Override
    public View createView(Context context) {
        if (context == null) return null;
        long t0 = android.os.SystemClock.elapsedRealtime();

        View view = LayoutInflater.from(context).inflate(R.layout.layout_item_ai_config, null, false);
        initViewListeners(view);
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        applyTheme(view, palette);
        long tEnd = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SettingsPerf", "      [AiConfigTemplate] createView took " + (tEnd - t0) + "ms");
        return view;
    }

    private void initViewListeners(View view) {
        View layoutProfileSelector = view.findViewById(R.id.layout_trans_profile_selector);
        MaterialButton btnManageProfiles = view.findViewById(R.id.btn_trans_manage_profiles);

        TextInputEditText etEndpoint = view.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = view.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = view.findViewById(R.id.et_trans_model);

        MaterialButton btnFetchModels = view.findViewById(R.id.btn_trans_fetch_models);
        MaterialButton btnTestApi = view.findViewById(R.id.btn_trans_test_api);
        ImageView btnCancelLoading = view.findViewById(R.id.btn_trans_cancel_loading);

        // 1. Profile 下拉菜单交互
        AIProfileManager aiManager = AIProfileManager.getInstance(view.getContext());
        if (layoutProfileSelector != null) {
            layoutProfileSelector.setOnClickListener(v -> {
                if (currentStatus == ViewStatus.DISABLED) return;
                showProfileDropdownMenu(view);
            });
            if (aiManager.isLoaded()) {
                updateProfileDisplay(view);
            } else {
                TextView tvProfileName = view.findViewById(R.id.tv_trans_profile_name);
                if (tvProfileName != null) {
                    tvProfileName.setText(R.string.settings_trans_default_profile_name);
                }
                aiManager.warmUpAsync();
            }
        }

        // 2. Profile 管理按钮
        if (btnManageProfiles != null) {
            btnManageProfiles.setOnClickListener(v -> showManageProfilesDialog(view));
        }

        // 3. 字段输入监听器 (自动无感写回当前配置)
        setupFieldListeners(view, etEndpoint);
        setupFieldListeners(view, etApiKey);
        setupFieldListeners(view, etModel);

        // 4. 获取模型列表与测试连通性
        if (btnFetchModels != null) {
            btnFetchModels.setOnClickListener(v -> fetchRemoteModelList(view));
        }
        if (btnTestApi != null) {
            btnTestApi.setOnClickListener(v -> testApiAvailability(view));
        }

        // 5. 任务取消按钮
        if (btnCancelLoading != null) {
            btnCancelLoading.setOnClickListener(v -> cancelCurrentTask(view));
        }
    }

    private void setupFieldListeners(View rootView, TextInputEditText editText) {
        if (editText == null) return;
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (!isUpdatingUi) {
                    syncActiveProfileFromInputs(rootView);
                }
            }
        });

        editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && !isUpdatingUi) {
                syncActiveProfileFromInputs(rootView);
            }
        });

        editText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_NEXT) {
                if (!isUpdatingUi) {
                    syncActiveProfileFromInputs(rootView);
                }
            }
            return false;
        });
    }

    private void syncActiveProfileFromInputs(View rootView) {
        if (isUpdatingUi || currentStatus != ViewStatus.NORMAL) return;
        Context context = rootView.getContext();
        AIProfile profile = AIProfileManager.getInstance(context).getProfile(currentProfileId);
        if (profile == null) {
            AIProfile defProfile = AIProfileManager.getInstance(context).getProfile("");
            if (defProfile != null) {
                currentProfileId = defProfile.getId();
                profile = defProfile;
            }
        }
        if (profile == null) return;

        TextInputEditText etEndpoint = rootView.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = rootView.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = rootView.findViewById(R.id.et_trans_model);

        String ep = etEndpoint != null && etEndpoint.getText() != null ? etEndpoint.getText().toString().trim() : "";
        String key = etApiKey != null && etApiKey.getText() != null ? etApiKey.getText().toString().trim() : "";
        String mod = etModel != null && etModel.getText() != null ? etModel.getText().toString().trim() : "";

        boolean changed = !ep.equals(profile.getEndpoint())
                || !key.equals(profile.getApiKey())
                || !mod.equals(profile.getModel());

        if (changed) {
            AIProfileManager.getInstance(context).updateProfile(profile.getId(), profile.getName(), ep, key, mod);
        }

        boolean configMatchesBound = pendingBoundConfig != null
                && Objects.equals(currentProfileId, pendingBoundConfig.getProfileId())
                && ep.equals(pendingBoundConfig.getEndpoint())
                && key.equals(pendingBoundConfig.getApiKey())
                && mod.equals(pendingBoundConfig.getModel());

        if (changed || !configMatchesBound) {
            notifyAiConfigChanged(rootView);
        }
    }

    private void notifyAiConfigChanged(View rootView) {
        if (valueChangedListener == null || currentStatus != ViewStatus.NORMAL) return;
        TextInputEditText etEndpoint = rootView.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = rootView.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = rootView.findViewById(R.id.et_trans_model);

        String ep = etEndpoint != null && etEndpoint.getText() != null ? etEndpoint.getText().toString().trim() : "";
        String key = etApiKey != null && etApiKey.getText() != null ? etApiKey.getText().toString().trim() : "";
        String mod = etModel != null && etModel.getText() != null ? etModel.getText().toString().trim() : "";

        Context context = rootView.getContext();
        String pid = currentProfileId;
        if (pid == null || pid.isEmpty()) {
            AIProfile defProfile = AIProfileManager.getInstance(context).getProfile("");
            if (defProfile != null) {
                pid = defProfile.getId();
                currentProfileId = pid;
            }
        }

        AiConfig config = new AiConfig(pid, ep, key, mod);
        valueChangedListener.onValueChanged(config);
    }

    private void updateProfileDisplay(View rootView) {
        TextView tvProfileName = rootView.findViewById(R.id.tv_trans_profile_name);
        if (tvProfileName == null) return;
        Context context = rootView.getContext();
        AIProfile profile = AIProfileManager.getInstance(context).getProfile(currentProfileId);
        String displayName = (profile != null) ? profile.getName() : context.getString(R.string.settings_trans_custom_profile_name);
        tvProfileName.setText(displayName);
    }

    private void applySelectedProfile(View rootView, AIProfile profile) {
        if (profile == null) return;
        currentProfileId = profile.getId();

        updateProfileDisplay(rootView);

        isUpdatingUi = true;
        TextInputEditText etEndpoint = rootView.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = rootView.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = rootView.findViewById(R.id.et_trans_model);

        if (etEndpoint != null) etEndpoint.setText(profile.getEndpoint());
        if (etApiKey != null) etApiKey.setText(profile.getApiKey());
        if (etModel != null) etModel.setText(profile.getModel());
        isUpdatingUi = false;

        if (valueChangedListener != null) {
            AiConfig config = new AiConfig(profile.getId(), profile.getEndpoint(), profile.getApiKey(), profile.getModel());
            valueChangedListener.onValueChanged(config);
        }
    }

    private void showProfileDropdownMenu(View rootView) {
        Context context = rootView.getContext();
        if (context instanceof android.app.Activity && ((android.app.Activity) context).isFinishing()) {
            return;
        }

        View anchor = rootView.findViewById(R.id.layout_trans_profile_selector);
        if (anchor == null) return;

        if (profileDropdownMenu != null && profileDropdownMenu.isShowing()) {
            profileDropdownMenu.dismiss();
            return;
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();
        List<AIProfile> profiles = AIProfileManager.getInstance(context).getAllProfiles();

        ZReaderDropdownMenu.Builder builder = new ZReaderDropdownMenu.Builder(context, anchor)
                .setThemePalette(palette)
                .setMatchAnchorWidth(true)
                .setMinWidthDp(220);

        for (AIProfile profile : profiles) {
            boolean isSelected = profile.getId().equals(currentProfileId);
            builder.addItem(profile.getName(), isSelected, (menu, pos) -> {
                applySelectedProfile(rootView, profile);
            });
        }

        if (currentStatus != ViewStatus.CUSTOM_1) {
            builder.setBottomAction(R.drawable.ic_add, context.getString(R.string.settings_trans_btn_create_profile), v -> {
                showCreateProfileDialog(rootView);
            });
        }

        profileDropdownMenu = builder.show();
    }

    private void showCreateProfileDialog(View rootView) {
        Context context = rootView.getContext();
        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();

        new ZReaderInputDialog.Builder(context)
                .setTitle(R.string.dialog_create_profile_title)
                .setHint(R.string.dialog_create_profile_name_hint)
                .setThemePalette(palette)
                .setPositiveButton(R.string.dialog_create_profile_btn_confirm, (dialog, newName) -> {
                    if (!newName.isEmpty()) {
                        AIProfile created = AIProfileManager.getInstance(context).createProfile(newName, "", "", "");
                        Toast.makeText(context, context.getString(R.string.settings_trans_profile_created_toast, created.getName()), Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        applySelectedProfile(rootView, created);
                    }
                })
                .show();
    }

    private void showManageProfilesDialog(View rootView) {
        Context context = rootView.getContext();
        AIProfile profile = AIProfileManager.getInstance(context).getProfile(currentProfileId);
        if (profile == null) {
            Toast.makeText(context, R.string.settings_trans_profile_select_first_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        ThemePalette palette = ThemeManager.getInstance(context).resolveAppPalette();

        new ZReaderInputDialog.Builder(context)
                .setTitle(R.string.dialog_manage_profile_title)
                .setDescription(context.getString(R.string.settings_trans_profile_current_desc, profile.getName()))
                .setInitialText(profile.getName())
                .setThemePalette(palette)
                .setNeutralButton(R.string.dialog_manage_btn_delete, true, v -> {
                    new ZReaderConfirmDialog.Builder(context)
                            .setTitle(R.string.settings_trans_profile_delete_confirm_title)
                            .setMessage(context.getString(R.string.settings_trans_profile_delete_confirm_msg, profile.getName()))
                            .setDangerous(true)
                            .setPositiveButton(R.string.common_delete, d -> {
                                AIProfileManager.getInstance(context).deleteProfile(profile.getId());
                                Toast.makeText(context, R.string.settings_trans_profile_deleted_toast, Toast.LENGTH_SHORT).show();

                                List<AIProfile> remaining = AIProfileManager.getInstance(context).getAllProfiles();
                                if (!remaining.isEmpty()) {
                                    applySelectedProfile(rootView, remaining.get(0));
                                } else {
                                    AIProfile blank = AIProfileManager.getInstance(context).createBlankDefaultProfile();
                                    applySelectedProfile(rootView, blank);
                                }
                            })
                            .show();
                })
                .setPositiveButton(R.string.dialog_manage_btn_rename, (dialog, newName) -> {
                    if (!newName.isEmpty() && !newName.equals(profile.getName())) {
                        boolean ok = AIProfileManager.getInstance(context).updateProfile(profile.getId(), newName, profile.getEndpoint(), profile.getApiKey(), profile.getModel());
                        if (ok) {
                            Toast.makeText(context, context.getString(R.string.settings_trans_profile_renamed_toast, newName), Toast.LENGTH_SHORT).show();
                            dialog.dismiss();
                            updateProfileDisplay(rootView);
                        }
                    }
                })
                .show();
    }

    private AiConfig buildCurrentEditingAiConfig(View rootView) {
        TextInputEditText etEndpoint = rootView.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = rootView.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = rootView.findViewById(R.id.et_trans_model);

        String ep = etEndpoint != null && etEndpoint.getText() != null ? etEndpoint.getText().toString().trim() : "";
        String key = etApiKey != null && etApiKey.getText() != null ? etApiKey.getText().toString().trim() : "";
        String mod = etModel != null && etModel.getText() != null ? etModel.getText().toString().trim() : "";

        return new AiConfig(currentProfileId, ep, key, mod);
    }

    private void fetchRemoteModelList(View rootView) {
        Context context = rootView.getContext();
        AiConfig config = buildCurrentEditingAiConfig(rootView);
        String errorMsg = OpenAITranslationService.getInstance().validateBasicPrerequisites(config);
        if (errorMsg != null) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show();
            return;
        }

        View layoutLoading = rootView.findViewById(R.id.layout_trans_loading);
        TextView tvLoadingText = rootView.findViewById(R.id.tv_trans_loading_text);
        MaterialButton btnFetch = rootView.findViewById(R.id.btn_trans_fetch_models);
        MaterialButton btnTest = rootView.findViewById(R.id.btn_trans_test_api);
        View cardEcho = rootView.findViewById(R.id.card_trans_result_echo);

        if (layoutLoading != null) layoutLoading.setVisibility(View.VISIBLE);
        if (tvLoadingText != null) tvLoadingText.setText(R.string.settings_trans_fetching_models);
        if (btnFetch != null) btnFetch.setEnabled(false);
        if (btnTest != null) btnTest.setEnabled(false);
        if (cardEcho != null) cardEcho.setVisibility(View.GONE);

        Handler mainHandler = new Handler(Looper.getMainLooper());
        final int taskId = ++activeTaskId;
        activeTaskFuture = OpenAITranslationService.getInstance().fetchModels(config, new TranslationCallback<List<String>>() {
            @Override
            public void onSuccess(List<String> models) {
                mainHandler.post(() -> {
                    if (taskId != activeTaskId) return;
                    resetLoadingState(rootView);
                    showModelSelectionDialog(rootView, models);
                });
            }

            @Override
            public void onError(String message, Throwable error) {
                mainHandler.post(() -> {
                    if (taskId != activeTaskId) return;
                    resetLoadingState(rootView);
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showModelSelectionDialog(View rootView, List<String> models) {
        if (models == null || models.isEmpty()) return;
        Context context = rootView.getContext();

        List<String> cleanedList = new ArrayList<>();
        for (String m : models) {
            if (m == null) continue;
            String name = m.trim();
            if (name.toLowerCase(Locale.ROOT).startsWith("models/")) {
                name = name.substring("models/".length()).trim();
            }
            if (!name.isEmpty() && !cleanedList.contains(name)) {
                cleanedList.add(name);
            }
        }
        if (cleanedList.isEmpty()) return;

        String[] items = cleanedList.toArray(new String[0]);
        new ZReaderSelectionDialog.Builder(context)
                .setTitle(R.string.settings_trans_dialog_select_model)
                .setItems(items, -1, (dialog, which, selected) -> {
                    TextInputEditText etModel = rootView.findViewById(R.id.et_trans_model);
                    if (etModel != null) {
                        etModel.setText(selected);
                    }
                })
                .show();
    }

    private void testApiAvailability(View rootView) {
        Context context = rootView.getContext();
        AiConfig config = buildCurrentEditingAiConfig(rootView);
        String errorMsg = OpenAITranslationService.getInstance().validateBasicPrerequisites(config);
        if (errorMsg != null) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show();
            return;
        }

        View layoutLoading = rootView.findViewById(R.id.layout_trans_loading);
        TextView tvLoadingText = rootView.findViewById(R.id.tv_trans_loading_text);
        MaterialButton btnFetch = rootView.findViewById(R.id.btn_trans_fetch_models);
        MaterialButton btnTest = rootView.findViewById(R.id.btn_trans_test_api);
        View cardEcho = rootView.findViewById(R.id.card_trans_result_echo);

        if (layoutLoading != null) layoutLoading.setVisibility(View.VISIBLE);
        if (tvLoadingText != null) tvLoadingText.setText(R.string.settings_trans_testing);
        if (btnFetch != null) btnFetch.setEnabled(false);
        if (btnTest != null) btnTest.setEnabled(false);
        if (cardEcho != null) cardEcho.setVisibility(View.GONE);

        Handler mainHandler = new Handler(Looper.getMainLooper());
        final int taskId = ++activeTaskId;
        activeTaskFuture = OpenAITranslationService.getInstance().testAvailability(config, new TranslationCallback<TestResult>() {
            @Override
            public void onSuccess(TestResult result) {
                mainHandler.post(() -> {
                    if (taskId != activeTaskId) return;
                    resetLoadingState(rootView);
                    showTestResultEcho(rootView, true, result.getMessage());
                });
            }

            @Override
            public void onError(String message, Throwable error) {
                mainHandler.post(() -> {
                    if (taskId != activeTaskId) return;
                    resetLoadingState(rootView);
                    showTestResultEcho(rootView, false, message);
                });
            }
        });
    }

    private void cancelCurrentTask(View rootView) {
        activeTaskId++;
        if (activeTaskFuture != null) {
            activeTaskFuture.cancel(true);
            activeTaskFuture = null;
        }
        resetLoadingState(rootView);
        Toast.makeText(rootView.getContext(), R.string.settings_trans_task_canceled_toast, Toast.LENGTH_SHORT).show();
    }

    private void resetLoadingState(View rootView) {
        View layoutLoading = rootView.findViewById(R.id.layout_trans_loading);
        MaterialButton btnFetch = rootView.findViewById(R.id.btn_trans_fetch_models);
        MaterialButton btnTest = rootView.findViewById(R.id.btn_trans_test_api);

        if (layoutLoading != null) layoutLoading.setVisibility(View.GONE);
        if (btnFetch != null) btnFetch.setEnabled(true);
        if (btnTest != null) btnTest.setEnabled(true);
    }

    private void showTestResultEcho(View rootView, boolean success, String message) {
        MaterialCardView cardEcho = rootView.findViewById(R.id.card_trans_result_echo);
        ImageView ivIcon = rootView.findViewById(R.id.iv_trans_result_icon);
        TextView tvText = rootView.findViewById(R.id.tv_trans_result_text);

        if (cardEcho == null || ivIcon == null || tvText == null) return;
        cardEcho.setVisibility(View.VISIBLE);

        if (success) {
            cardEcho.setCardBackgroundColor(Color.parseColor("#F0FDF4"));
            cardEcho.setStrokeColor(Color.parseColor("#BBF7D0"));
            ivIcon.setImageResource(R.drawable.ic_check);
            ivIcon.setImageTintList(ColorStateList.valueOf(Color.parseColor("#16A34A")));
            tvText.setTextColor(Color.parseColor("#166534"));
        } else {
            cardEcho.setCardBackgroundColor(Color.parseColor("#FEF2F2"));
            cardEcho.setStrokeColor(Color.parseColor("#FECACA"));
            ivIcon.setImageResource(R.drawable.ic_close);
            ivIcon.setImageTintList(ColorStateList.valueOf(Color.parseColor("#DC2626")));
            tvText.setTextColor(Color.parseColor("#991B1B"));
        }
        tvText.setText(message);
    }

    @Override
    public void bindValue(View view, Object value) {
        if (view == null) return;

        AiConfig config;
        if (value instanceof AiConfig) {
            config = (AiConfig) value;
        } else if (value instanceof String) {
            config = AiConfig.fromJson((String) value);
        } else {
            config = new AiConfig();
        }
        this.pendingBoundConfig = config;

        Context context = view.getContext();
        AIProfileManager aiManager = AIProfileManager.getInstance(context);
        if (!aiManager.isLoaded()) {
            applyConfigFieldsToView(view, config.getProfileId(), config.getEndpoint(), config.getApiKey(), config.getModel(), null);
            aiManager.runWhenLoaded(() -> {
                if (view.getTag(R.id.tag_theme_palette) != null || view.isAttachedToWindow()) {
                    AiConfig latest = (this.pendingBoundConfig != null) ? this.pendingBoundConfig : config;
                    applyLoadedConfigToView(view, latest);
                }
            });
            return;
        }

        applyLoadedConfigToView(view, config);
    }

    private void applyLoadedConfigToView(View view, AiConfig config) {
        Context context = view.getContext();
        AIProfileManager aiManager = AIProfileManager.getInstance(context);

        String profileId = config.getProfileId();
        if (profileId == null || profileId.isEmpty()) {
            AIProfile defProfile = aiManager.getProfile("");
            if (defProfile != null) {
                profileId = defProfile.getId();
            }
        }

        AIProfile profile = aiManager.getProfile(profileId);
        String endpoint = (profile != null) ? profile.getEndpoint() : config.getEndpoint();
        String apiKey = (profile != null) ? profile.getApiKey() : config.getApiKey();
        String model = (profile != null) ? profile.getModel() : config.getModel();
        String displayName = (profile != null) ? profile.getName() : context.getString(R.string.settings_trans_custom_profile_name);

        applyConfigFieldsToView(view, profileId, endpoint, apiKey, model, displayName);
    }

    private void applyConfigFieldsToView(View view, String profileId, String endpoint, String apiKey, String model, @Nullable String displayName) {
        isUpdatingUi = true;
        this.currentProfileId = profileId != null ? profileId : "";
        String ep = endpoint != null ? endpoint : "";
        String key = apiKey != null ? apiKey : "";
        String mod = model != null ? model : "";

        TextInputEditText etEndpoint = view.findViewById(R.id.et_trans_endpoint);
        TextInputEditText etApiKey = view.findViewById(R.id.et_trans_api_key);
        TextInputEditText etModel = view.findViewById(R.id.et_trans_model);

        if (etEndpoint != null && !etEndpoint.hasFocus() && !ep.equals(etEndpoint.getText() != null ? etEndpoint.getText().toString() : "")) {
            etEndpoint.setText(ep);
        }
        if (etApiKey != null && !etApiKey.hasFocus() && !key.equals(etApiKey.getText() != null ? etApiKey.getText().toString() : "")) {
            etApiKey.setText(key);
        }
        if (etModel != null && !etModel.hasFocus() && !mod.equals(etModel.getText() != null ? etModel.getText().toString() : "")) {
            etModel.setText(mod);
        }

        TextView tvProfileName = view.findViewById(R.id.tv_trans_profile_name);
        if (tvProfileName != null && displayName != null) {
            tvProfileName.setText(displayName);
        }

        isUpdatingUi = false;
    }

    @Override
    public void setOnValueChangedListener(View view, OnValueChangedListener listener) {
        this.valueChangedListener = listener;
    }

    @Override
    public void applyTo(View targetView) {
        if (targetView == null) return;
        TextView titleView = targetView.findViewById(R.id.tv_ai_config_title);
        if (titleView != null && titleRes != 0) {
            titleView.setText(titleRes);
        }
        TextView subView = targetView.findViewById(R.id.tv_ai_config_subtitle);
        if (subView != null) {
            if (subtitleRes != 0) {
                subView.setText(subtitleRes);
            } else {
                subView.setText("");
            }
        }
    }

    @Override
    public void applyTheme(View view, ThemePalette palette) {
        if (view == null || palette == null) return;
        view.setTag(R.id.tag_theme_palette, palette);

        ImageView ivIcon = view.findViewById(R.id.iv_ai_config_icon);
        if (ivIcon != null) {
            ivIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }

        TextView tvTitle = view.findViewById(R.id.tv_ai_config_title);
        if (tvTitle != null) {
            tvTitle.setTextColor(palette.primaryText);
        }

        TextView tvSubtitle = view.findViewById(R.id.tv_ai_config_subtitle);
        if (tvSubtitle != null) {
            tvSubtitle.setTextColor(palette.textSecondary);
        }

        View divider = view.findViewById(R.id.divider_ai_config_top);
        if (divider != null) {
            divider.setBackgroundColor(palette.divider);
        }

        int[] titleIds = {
                R.id.tv_title_trans_profile,
                R.id.tv_title_trans_endpoint,
                R.id.tv_title_trans_api_key,
                R.id.tv_title_trans_model
        };
        for (int id : titleIds) {
            TextView tv = view.findViewById(id);
            if (tv != null) {
                tv.setTextColor(palette.primaryText);
            }
        }

        float density = view.getContext().getResources().getDisplayMetrics().density;

        View profileSelector = view.findViewById(R.id.layout_trans_profile_selector);
        if (profileSelector != null) {
            float cornerRadiusPx = 10 * density;
            int strokeWidthPx = Math.max(1, Math.round(1.5f * density));

            GradientDrawable content = new GradientDrawable();
            content.setShape(GradientDrawable.RECTANGLE);
            content.setCornerRadius(cornerRadiusPx);
            content.setColor(Color.TRANSPARENT);
            content.setStroke(strokeWidthPx, palette.divider);

            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.RECTANGLE);
            mask.setCornerRadius(cornerRadiusPx);
            mask.setColor(Color.WHITE);

            int baseColor = palette.isDark ? Color.WHITE : palette.primaryText;
            int[][] states = new int[][] {
                    new int[] { android.R.attr.state_pressed },
                    new int[] { android.R.attr.state_focused },
                    new int[] { android.R.attr.state_hovered },
                    new int[] {}
            };
            int[] colors = new int[] {
                    ColorUtils.setAlphaComponent(baseColor, palette.isDark ? 0x40 : 0x30),
                    ColorUtils.setAlphaComponent(baseColor, 0x24),
                    ColorUtils.setAlphaComponent(baseColor, 0x14),
                    ColorUtils.setAlphaComponent(baseColor, 0x20)
            };
            ColorStateList rippleColors = new ColorStateList(states, colors);

            RippleDrawable rippleDrawable = new RippleDrawable(rippleColors, content, mask);
            profileSelector.setBackground(rippleDrawable);
        }

        ImageView btnReset = view.findViewById(R.id.btn_reset_trans_profile);
        if (btnReset != null) {
            btnReset.setImageTintList(ColorStateList.valueOf(palette.accent));
            btnReset.setBackground(createIconRippleDrawable(view.getContext(), palette));
        }

        TextView tvProfileName = view.findViewById(R.id.tv_trans_profile_name);
        if (tvProfileName != null) {
            tvProfileName.setTextColor(palette.primaryText);
        }

        ImageView ivProfileArrow = view.findViewById(R.id.iv_trans_profile_arrow);
        if (ivProfileArrow != null) {
            ivProfileArrow.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }

        ImageView btnCancelLoading = view.findViewById(R.id.btn_trans_cancel_loading);
        if (btnCancelLoading != null) {
            btnCancelLoading.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }

        int[] etIds = {
                R.id.et_trans_endpoint,
                R.id.et_trans_api_key,
                R.id.et_trans_model
        };
        for (int id : etIds) {
            TextInputEditText et = view.findViewById(id);
            if (et != null) {
                et.setTextColor(palette.primaryText);
                et.setHintTextColor(palette.textMuted);
            }
        }

        ColorStateList boxStrokeColorStateList = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{}
                },
                new int[]{
                        palette.accent,
                        palette.divider
                }
        );
        int[] tilIds = {
                R.id.til_trans_endpoint,
                R.id.til_trans_api_key,
                R.id.til_trans_model
        };
        for (int id : tilIds) {
            TextInputLayout til = view.findViewById(id);
            if (til != null) {
                til.setBoxStrokeColorStateList(boxStrokeColorStateList);
                til.setBoxBackgroundColor(Color.TRANSPARENT);
                til.setEndIconTintList(ColorStateList.valueOf(palette.textSecondary));
            }
        }

        MaterialButton btnManage = view.findViewById(R.id.btn_trans_manage_profiles);
        if (btnManage != null) {
            btnManage.setTextColor(palette.accent);
            btnManage.setIconTint(ColorStateList.valueOf(palette.accent));
            btnManage.setStrokeColor(ColorStateList.valueOf(palette.divider));
        }

        MaterialButton btnFetch = view.findViewById(R.id.btn_trans_fetch_models);
        if (btnFetch != null) {
            btnFetch.setTextColor(palette.accent);
            btnFetch.setIconTint(ColorStateList.valueOf(palette.accent));
            btnFetch.setStrokeColor(ColorStateList.valueOf(palette.accent));
        }

        MaterialButton btnTest = view.findViewById(R.id.btn_trans_test_api);
        if (btnTest != null) {
            btnTest.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
        }

        if (currentStatus != ViewStatus.NORMAL) {
            updateStatus(view, currentStatus);
        }
    }

    @Override
    public void updateCustomizedState(View view, boolean isCustomized, SettingScope scope, Runnable onResetClicked) {
        if (view == null) return;
        TextView tvTitle = view.findViewById(R.id.tv_title_trans_profile);
        TextView tvHeaderTitle = view.findViewById(R.id.tv_ai_config_title);
        ImageView btnReset = view.findViewById(R.id.btn_reset_trans_profile);
        ThemePalette palette = ThemeManager.getInstance(view.getContext()).resolveAppPalette();

        if (scope == SettingScope.GLOBAL || scope == null || !isCustomized) {
            if (tvTitle != null) {
                tvTitle.setTextColor(palette.primaryText);
            }
            if (tvHeaderTitle != null) {
                tvHeaderTitle.setTextColor(palette.primaryText);
            }
            if (btnReset != null) {
                btnReset.setVisibility(View.GONE);
                btnReset.setClickable(false);
                btnReset.setOnClickListener(null);
            }
        } else {
            int highlightColor = resolveScopeHighlightColor(scope, palette);
            if (tvTitle != null) {
                tvTitle.setTextColor(highlightColor);
            }
            if (tvHeaderTitle != null) {
                tvHeaderTitle.setTextColor(highlightColor);
            }
            if (btnReset != null) {
                btnReset.setVisibility(View.VISIBLE);
                btnReset.setClickable(true);
                btnReset.setImageTintList(ColorStateList.valueOf(highlightColor));
                btnReset.setBackground(createIconRippleDrawable(view.getContext(), palette));
                btnReset.setOnClickListener(v -> {
                    clearFocusAndHideIme(view, true);
                    if (onResetClicked != null) {
                        onResetClicked.run();
                    }
                });
            }
        }
    }

    @Override
    public void updateStatus(View view, ViewStatus status) {
        if (view == null) return;
        if (status == null) status = ViewStatus.NORMAL;
        this.currentStatus = status;

        if (status == ViewStatus.HIDDEN) {
            view.setVisibility(View.GONE);
            return;
        }
        view.setVisibility(View.VISIBLE);

        if (status == ViewStatus.DISABLED) {
            applyDisabledState(view);
        } else if (status == ViewStatus.CUSTOM_1) {
            applyScopeRestrictedState(view);
        } else {
            applyNormalState(view);
        }
    }

    @Override
    protected void updateCustom1State(View view) {
        updateStatus(view, ViewStatus.CUSTOM_1);
    }

    @Override
    public void updateAvailableState(View view, boolean isAvailable) {
        updateStatus(view, isAvailable ? ViewStatus.NORMAL : ViewStatus.DISABLED);
    }

    private void applyDisabledState(View view) {
        view.setAlpha(0.38f);
        view.setClickable(false);
        view.setFocusable(false);

        TextView tvSubtitle = view.findViewById(R.id.tv_ai_config_subtitle);
        if (tvSubtitle != null) {
            tvSubtitle.setText(subtitleRes != 0 ? subtitleRes : R.string.settings_trans_api_config_subtitle);
        }

        setChildrenEnabled(view, false);
    }

    private void applyScopeRestrictedState(View view) {
        view.setAlpha(1.0f);
        view.setClickable(true);
        view.setFocusable(true);

        TextView tvSubtitle = view.findViewById(R.id.tv_ai_config_subtitle);
        if (tvSubtitle != null) {
            tvSubtitle.setText(subtitleRes != 0 ? subtitleRes : R.string.settings_trans_api_config_subtitle);
        }

        // Profile 选择器保持可用
        View profileSelector = view.findViewById(R.id.layout_trans_profile_selector);
        if (profileSelector != null) {
            profileSelector.setEnabled(true);
            profileSelector.setClickable(true);
            profileSelector.setFocusable(true);
            profileSelector.setAlpha(1.0f);
        }

        // 禁用且置灰 API 请求地址、API Key、模型名称、管理配置、获取模型列表、可用性测试
        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_manage_profiles), false, 0.38f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_endpoint), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_endpoint), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_endpoint), false, 0.38f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_api_key), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_api_key), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_api_key), false, 0.38f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_model), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_model), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_model), false, 0.38f);

        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_fetch_models), false, 0.38f);
        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_test_api), false, 0.38f);
    }

    private void applyNormalState(View view) {
        view.setAlpha(1.0f);
        view.setClickable(true);
        view.setFocusable(true);

        TextView tvSubtitle = view.findViewById(R.id.tv_ai_config_subtitle);
        if (tvSubtitle != null) {
            tvSubtitle.setText(subtitleRes != 0 ? subtitleRes : R.string.settings_trans_api_config_subtitle);
        }

        View profileSelector = view.findViewById(R.id.layout_trans_profile_selector);
        if (profileSelector != null) {
            profileSelector.setEnabled(true);
            profileSelector.setClickable(true);
            profileSelector.setFocusable(true);
            profileSelector.setAlpha(1.0f);
        }

        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_manage_profiles), true, 1.0f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_endpoint), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_endpoint), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_endpoint), true, 1.0f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_api_key), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_api_key), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_api_key), true, 1.0f);

        setViewEnabledAndAlpha(view.findViewById(R.id.tv_title_trans_model), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.til_trans_model), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.et_trans_model), true, 1.0f);

        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_fetch_models), true, 1.0f);
        setViewEnabledAndAlpha(view.findViewById(R.id.btn_trans_test_api), true, 1.0f);
    }

    private void setViewEnabledAndAlpha(View v, boolean enabled, float alpha) {
        if (v == null) return;
        v.setEnabled(enabled);
        v.setClickable(enabled);
        v.setAlpha(alpha);
        if (v instanceof TextInputEditText) {
            v.setFocusable(enabled);
            v.setFocusableInTouchMode(enabled);
        }
    }

    private void setChildrenEnabled(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                setChildrenEnabled(group.getChildAt(i), enabled);
            }
        }
    }

    /**
     * AI Profile 下拉菜单 RecyclerView 适配器
     */
    private static class AiProfileMenuAdapter extends RecyclerView.Adapter<AiProfileMenuAdapter.ProfileViewHolder> {

        interface OnProfileSelectListener {
            void onProfileSelected(AIProfile profile);
        }

        private final Context context;
        private final List<AIProfile> profiles;
        private final String selectedProfileId;
        private final ThemePalette palette;
        private OnProfileSelectListener listener;

        AiProfileMenuAdapter(Context context, List<AIProfile> profiles, String selectedProfileId, ThemePalette palette) {
            this.context = context;
            this.profiles = profiles != null ? profiles : new ArrayList<>();
            this.selectedProfileId = selectedProfileId;
            this.palette = palette;
        }

        void setOnProfileSelectListener(OnProfileSelectListener listener) {
            this.listener = listener;
        }

        @NonNull
        @Override
        public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(context).inflate(R.layout.item_ai_profile_dropdown, parent, false);
            return new ProfileViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
            AIProfile item = profiles.get(position);
            holder.tvName.setText(item.getName());

            boolean isSelected = item.getId().equals(selectedProfileId);
            if (isSelected) {
                holder.tvName.setTextColor(palette.accent);
                holder.tvName.setTypeface(null, Typeface.BOLD);
                holder.ivSelected.setVisibility(View.VISIBLE);
                holder.ivSelected.setImageTintList(ColorStateList.valueOf(palette.accent));
            } else {
                holder.tvName.setTextColor(palette.primaryText);
                holder.tvName.setTypeface(null, Typeface.NORMAL);
                holder.ivSelected.setVisibility(View.GONE);
            }

            holder.itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onProfileSelected(item);
                }
            });
        }

        @Override
        public int getItemCount() {
            return profiles.size();
        }

        static class ProfileViewHolder extends RecyclerView.ViewHolder {
            final TextView tvName;
            final ImageView ivSelected;

            ProfileViewHolder(@NonNull View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tv_profile_name);
                ivSelected = itemView.findViewById(R.id.iv_profile_selected);
            }
        }
    }
}
