package io.github.lecret4.zreader.profile.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import io.github.lecret4.zreader.common.ui.BaseActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.network.Ao3CookieManager;
import io.github.lecret4.zreader.ao3.network.Ao3SessionManager;
import io.github.lecret4.zreader.common.dialog.ZReaderConfirmDialog;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.profile.dialog.Ao3LoginDialog;
import io.github.lecret4.zreader.settings.definition.template.ToggleGroupViewTemplate;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeBinder;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.util.AppServices;

import java.util.Arrays;
import java.util.Locale;

/**
 * AO3 账户详情与凭据管理页面 (Ao3AccountActivity)
 * 职责：
 * 1. 同时支持“已登录用户”与“未登录游客”进入展示当前身份与会话/穿盾凭据状态；
 * 2. 已登录用户支持通过二选一开关在「登录 / 游客」身份间快速切换，保留原登录信息并随时切回；
 * 3. 以只读密码掩码框 + 眼睛开关形式展示保存的完整 Cookie 文本块（未访问过 AO3 时为空）；
 * 4. 正常状态下展示安全与隐私说明及登录/清理操作按钮；临时切换为游客时隐藏安全说明与退出登录按钮，仅保留身份切换与 Cookie 凭据展示。
 */
public class Ao3AccountActivity extends BaseActivity implements Themable {

    private View rootView;
    private View toolbarContainer;
    private ImageButton btnBack;
    private TextView tvPageTitle;
    private View dividerToolbar;

    // 1. 账户概览卡片
    private MaterialCardView cardAccountInfo;
    private View layoutAvatarLoggedIn;
    private MaterialCardView cardAvatar;
    private TextView tvAvatarText;
    private View dotOnline;
    private View layoutAvatarGuest;
    private ImageView ivAvatarGuest;
    private TextView tvUsername;
    private TextView tvStatus;
    private FrameLayout layoutIdentityToggleContainer;
    private ToggleGroupViewTemplate identityToggleTemplate;
    private View identityToggleView;
    private boolean isSyncingIdentityToggle = false;
    private View dividerInfo;
    private TextView tvBadgeSession;
    private TextView tvBadgeClearance;

    // 2. Cookie 展示卡片
    private MaterialCardView cardCookie;
    private TextView tvCookieTitle;
    private View btnCopyCookie;
    private ImageView ivCopyCookieIcon;
    private TextView tvCopyCookieText;
    private TextInputLayout tilCookie;
    private TextInputEditText etCookie;

    // 3. 安全说明卡片
    private MaterialCardView cardSecurity;
    private View boxSecurityIcon;
    private ImageView ivSecurityIcon;
    private TextView tvSecurityTitle;
    private LinearLayout layoutSecurityBody;
    private TextView tvSecurityP1;
    private TextView tvSecurityP2;

    // 4. 操作按钮
    private View layoutAccountActions;
    private MaterialButton btnLogin;
    private MaterialButton btnLogout;

    private ThemePalette currentPalette;
    private boolean isCookieVisible = false;
    private String currentCookieHeader = "";

    private final Ao3SessionManager.OnSessionChangeListener sessionListener = (loggedIn, username) ->
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    bindAccountData();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppServices.init(this);
        setContentView(R.layout.activity_ao3_account);

        initViews();
        setupListeners();
        bindAccountData();

        Ao3SessionManager.getInstance(this).addListener(sessionListener);
        ThemeManager.getInstance(this).register(this);
    }

    private void initViews() {
        rootView = findViewById(R.id.page_account_root);
        toolbarContainer = findViewById(R.id.toolbar_account_container);
        btnBack = findViewById(R.id.btn_account_back);
        tvPageTitle = findViewById(R.id.tv_account_page_title);
        dividerToolbar = findViewById(R.id.divider_account_toolbar);

        cardAccountInfo = findViewById(R.id.card_account_info);
        layoutAvatarLoggedIn = findViewById(R.id.layout_account_avatar_logged_in);
        cardAvatar = findViewById(R.id.card_account_avatar);
        tvAvatarText = findViewById(R.id.tv_account_avatar_text);
        dotOnline = findViewById(R.id.dot_account_online);
        layoutAvatarGuest = findViewById(R.id.layout_account_avatar_guest);
        ivAvatarGuest = findViewById(R.id.iv_account_guest_avatar);
        tvUsername = findViewById(R.id.tv_account_username);
        tvStatus = findViewById(R.id.tv_account_status);
        layoutIdentityToggleContainer = findViewById(R.id.layout_identity_toggle_container);
        dividerInfo = findViewById(R.id.divider_account_info);
        tvBadgeSession = findViewById(R.id.tv_badge_session);
        tvBadgeClearance = findViewById(R.id.tv_badge_clearance);

        if (layoutIdentityToggleContainer != null) {
            identityToggleTemplate = ToggleGroupViewTemplate.forPresentation(Arrays.asList(
                    R.string.profile_identity_login,
                    R.string.profile_identity_guest
            ));
            identityToggleView = identityToggleTemplate.createView(this);
            if (identityToggleView != null) {
                layoutIdentityToggleContainer.removeAllViews();
                layoutIdentityToggleContainer.addView(identityToggleView);
            }
        }

        cardCookie = findViewById(R.id.card_account_cookie);
        tvCookieTitle = findViewById(R.id.tv_cookie_section_title);
        btnCopyCookie = findViewById(R.id.btn_copy_cookie);
        ivCopyCookieIcon = findViewById(R.id.iv_copy_cookie_icon);
        tvCopyCookieText = findViewById(R.id.tv_copy_cookie_text);
        tilCookie = findViewById(R.id.til_account_cookie);
        etCookie = findViewById(R.id.et_account_cookie);

        if (etCookie != null) {
            etCookie.setKeyListener(null);
            etCookie.setFocusable(false);
            etCookie.setFocusableInTouchMode(false);
            etCookie.setCursorVisible(false);
        }

        cardSecurity = findViewById(R.id.card_account_security);
        boxSecurityIcon = findViewById(R.id.box_security_icon);
        ivSecurityIcon = findViewById(R.id.iv_security_icon);
        tvSecurityTitle = findViewById(R.id.tv_security_title);
        layoutSecurityBody = findViewById(R.id.layout_security_body);
        tvSecurityP1 = findViewById(R.id.tv_security_p1);
        tvSecurityP2 = findViewById(R.id.tv_security_p2);

        layoutAccountActions = findViewById(R.id.layout_account_actions);
        btnLogin = findViewById(R.id.btn_account_login);
        btnLogout = findViewById(R.id.btn_account_logout);
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        if (identityToggleTemplate != null && identityToggleView != null) {
            identityToggleTemplate.setOnValueChangedListener(identityToggleView, newValue -> {
                if (isSyncingIdentityToggle) {
                    return;
                }
                if (newValue instanceof Integer) {
                    boolean targetGuestMode = ((Integer) newValue) == 1;
                    Ao3SessionManager sessionManager = Ao3SessionManager.getInstance(this);
                    if (sessionManager.hasAuthenticatedAccount()
                            && sessionManager.isTemporaryGuestMode() != targetGuestMode) {
                        isCookieVisible = false;
                        sessionManager.setTemporaryGuestMode(targetGuestMode);
                        bindAccountData();
                    }
                }
            });
        }

        if (tilCookie != null) {
            tilCookie.setEndIconOnClickListener(v -> {
                if (currentCookieHeader.isEmpty()) {
                    Toast.makeText(this, R.string.ao3_account_no_cookie_view_toast, Toast.LENGTH_SHORT).show();
                    return;
                }
                isCookieVisible = !isCookieVisible;
                applyCookieVisibilityState();
            });
        }

        if (btnCopyCookie != null) {
            TouchEffectHelper.attach(btnCopyCookie, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> {
                        if (currentPalette == null) return;
                        if (isPressed) {
                            GradientDrawable bg = new GradientDrawable();
                            bg.setCornerRadius(dp2px(6));
                            bg.setColor(currentPalette.accentSecondary);
                            v.setBackground(bg);
                        } else {
                            v.setBackground(null);
                        }
                    },
                    v -> copyCookieToClipboard());
        }

        if (btnLogin != null) {
            btnLogin.setOnClickListener(v -> openLoginDialog());
        }

        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> showLogoutConfirmDialog());
        }
    }

    private void openLoginDialog() {
        Ao3LoginDialog.show(this, new Ao3LoginDialog.LoginCallback() {
            @Override
            public void onSuccess(@NonNull String username) {
                bindAccountData();
                Toast.makeText(Ao3AccountActivity.this,
                        getString(R.string.ao3_account_logged_in_toast, username),
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onCancelled() {
                bindAccountData();
            }

            @Override
            public void onFailure(@NonNull String error) {
                Toast.makeText(Ao3AccountActivity.this, error, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void bindAccountData() {
        Ao3SessionManager sessionManager = Ao3SessionManager.getInstance(this);
        Ao3CookieManager cookieManager = Ao3CookieManager.getInstance(this);

        boolean hasAuthenticatedAccount = sessionManager.hasAuthenticatedAccount();
        boolean isTempGuest = sessionManager.isTemporaryGuestMode();
        boolean isLoggedIn = sessionManager.isLoggedIn();
        String authUsername = sessionManager.getAuthenticatedUsername();

        currentCookieHeader = cookieManager.getFormattedCookieHeader();
        boolean hasCookies = !currentCookieHeader.isEmpty();
        boolean hasSession = cookieManager.hasSessionCookie();
        boolean hasClearance = cookieManager.hasCfClearance();

        if (layoutIdentityToggleContainer != null) {
            layoutIdentityToggleContainer.setVisibility(hasAuthenticatedAccount ? View.VISIBLE : View.GONE);
        }
        if (hasAuthenticatedAccount && identityToggleTemplate != null && identityToggleView != null) {
            isSyncingIdentityToggle = true;
            try {
                identityToggleTemplate.bindValue(identityToggleView, isTempGuest ? 1 : 0);
            } finally {
                isSyncingIdentityToggle = false;
            }
        }

        if (layoutAvatarLoggedIn != null) {
            layoutAvatarLoggedIn.setVisibility(isLoggedIn ? View.VISIBLE : View.GONE);
        }
        if (layoutAvatarGuest != null) {
            layoutAvatarGuest.setVisibility(isLoggedIn ? View.GONE : View.VISIBLE);
        }

        if (isLoggedIn && authUsername != null) {
            String cleanName = authUsername.trim();
            if (tvUsername != null) {
                tvUsername.setText(cleanName);
            }
            if (tvAvatarText != null) {
                tvAvatarText.setText(extractAvatarInitial(cleanName));
            }
            if (tvStatus != null) {
                tvStatus.setText(R.string.ao3_account_auth_status_default);
            }
        } else if (isTempGuest) {
            if (tvUsername != null) {
                tvUsername.setText(R.string.ao3_account_guest_name);
            }
            if (tvAvatarText != null) {
                tvAvatarText.setText("");
            }
            if (tvStatus != null) {
                String safeName = authUsername != null ? authUsername.trim() : "";
                tvStatus.setText(safeName.isEmpty()
                        ? getString(R.string.ao3_account_temp_guest_status_no_name)
                        : getString(R.string.ao3_account_temp_guest_status_named, safeName));
            }
        } else {
            if (tvUsername != null) {
                tvUsername.setText(R.string.ao3_account_guest_name);
            }
            if (tvAvatarText != null) {
                tvAvatarText.setText("");
            }
            if (tvStatus != null) {
                tvStatus.setText(hasCookies
                        ? R.string.ao3_account_guest_status_with_cookies
                        : R.string.ao3_account_guest_status_no_cookies);
            }
        }

        if (tvBadgeSession != null) {
            if (isLoggedIn) {
                tvBadgeSession.setText(R.string.ao3_account_badge_session_auth);
            } else if (hasSession) {
                tvBadgeSession.setText(R.string.ao3_account_badge_session_guest);
            } else {
                tvBadgeSession.setText(R.string.ao3_account_badge_session_none);
            }
        }
        if (tvBadgeClearance != null) {
            tvBadgeClearance.setText(hasClearance
                    ? R.string.ao3_account_badge_cf_ready
                    : R.string.ao3_account_cf_uncached_badge);
        }

        if (!hasCookies) {
            isCookieVisible = false;
        }
        if (etCookie != null) {
            etCookie.setText(currentCookieHeader);
        }
        if (btnCopyCookie != null) {
            btnCopyCookie.setVisibility(hasCookies ? View.VISIBLE : View.GONE);
        }
        if (tilCookie != null) {
            tilCookie.setEndIconVisible(hasCookies);
        }
        applyCookieVisibilityState();

        if (cardSecurity != null) {
            cardSecurity.setVisibility(isTempGuest ? View.GONE : View.VISIBLE);
        }
        if (layoutAccountActions != null) {
            layoutAccountActions.setVisibility(isTempGuest ? View.GONE : View.VISIBLE);
        }

        if (btnLogin != null) {
            btnLogin.setVisibility(hasAuthenticatedAccount ? View.GONE : View.VISIBLE);
        }
        if (btnLogout != null) {
            if (isTempGuest) {
                btnLogout.setVisibility(View.GONE);
            } else if (isLoggedIn) {
                btnLogout.setVisibility(View.VISIBLE);
                btnLogout.setText(R.string.ao3_account_btn_logout_and_clear);
            } else if (hasCookies) {
                btnLogout.setVisibility(View.VISIBLE);
                btnLogout.setText(R.string.ao3_account_btn_clear_all_cookies);
            } else {
                btnLogout.setVisibility(View.GONE);
            }
            ViewGroup.LayoutParams lp = btnLogout.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                int topMargin = isLoggedIn ? 0 : Math.round(dp2px(12));
                LinearLayout.LayoutParams mlp = (LinearLayout.LayoutParams) lp;
                if (mlp.topMargin != topMargin) {
                    mlp.topMargin = topMargin;
                    btnLogout.setLayoutParams(mlp);
                }
            }
        }

        if (currentPalette != null) {
            updateBadgeStyles(currentPalette, isLoggedIn, hasSession, hasClearance);
        }
    }

    private void applyCookieVisibilityState() {
        if (etCookie != null) {
            if (isCookieVisible) {
                etCookie.setSingleLine(false);
                etCookie.setMaxLines(Integer.MAX_VALUE);
                etCookie.setTransformationMethod(null);
            } else {
                etCookie.setSingleLine(true);
                etCookie.setMaxLines(1);
                etCookie.setTransformationMethod(PasswordTransformationMethod.getInstance());
            }
        }
        if (tilCookie != null) {
            tilCookie.setEndIconDrawable(isCookieVisible ? R.drawable.ic_visibility_off : R.drawable.ic_visibility);
            if (currentPalette != null) {
                tilCookie.setEndIconTintList(ColorStateList.valueOf(currentPalette.textSecondary));
            }
        }
    }

    private void copyCookieToClipboard() {
        if (currentCookieHeader.isEmpty()) {
            Toast.makeText(this, R.string.ao3_account_no_cookie_copy_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("AO3 Cookie", currentCookieHeader));
            Toast.makeText(this, R.string.ao3_account_copied_cookie_toast, Toast.LENGTH_SHORT).show();
        }
    }

    private void showLogoutConfirmDialog() {
        boolean isAuthenticated = Ao3SessionManager.getInstance(this).isLoggedIn();
        String title = getString(isAuthenticated ? R.string.ao3_account_logout_dialog_title : R.string.ao3_account_btn_clear_all_cookies);
        String message = getString(isAuthenticated ? R.string.ao3_account_logout_dialog_msg : R.string.ao3_account_clear_guest_dialog_msg);
        String positiveText = getString(isAuthenticated ? R.string.ao3_account_logout_confirm : R.string.ao3_account_clear_confirm);
        String toastText = getString(isAuthenticated ? R.string.ao3_account_logged_out_toast : R.string.ao3_account_cleared_toast);

        new ZReaderConfirmDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setDangerous(true)
                .setNegativeButton(getString(R.string.common_cancel), null)
                .setPositiveButton(positiveText, dialog -> {
                    Ao3SessionManager.getInstance(this).logout();
                    Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show();
                    bindAccountData();
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindAccountData();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Ao3SessionManager.getInstance(this).removeListener(sessionListener);
        ThemeManager.getInstance(this).unregister(this);
    }

    @NonNull
    @Override
    public ThemeScope getThemeScope() {
        return ThemeScope.app();
    }

    @Override
    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        ThemeBinder.bindSystemBars(this, palette);

        if (rootView != null) {
            rootView.setBackgroundColor(palette.primaryBg);
        }
        if (toolbarContainer != null) {
            toolbarContainer.setBackgroundColor(palette.barBg);
        }
        if (btnBack != null) {
            btnBack.setImageTintList(ColorStateList.valueOf(palette.primaryText));
        }
        if (tvPageTitle != null) {
            tvPageTitle.setTextColor(palette.primaryText);
        }
        if (dividerToolbar != null) {
            dividerToolbar.setBackgroundColor(palette.divider);
        }

        // 1. 账户概览卡片
        ThemeBinder.bindCard(cardAccountInfo, palette.cardBg, palette.divider);
        if (cardAvatar != null) {
            cardAvatar.setCardBackgroundColor(palette.surfaceBg);
            cardAvatar.setStrokeColor(palette.accent);
        }
        if (tvAvatarText != null) {
            tvAvatarText.setTextColor(palette.accent);
        }
        if (dotOnline != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(palette.accent);
            dot.setStroke((int) dp2px(2), palette.cardBg);
            dotOnline.setBackground(dot);
        }
        if (layoutAvatarGuest != null) {
            GradientDrawable guestAvatarBg = new GradientDrawable();
            guestAvatarBg.setShape(GradientDrawable.OVAL);
            guestAvatarBg.setColor(Color.TRANSPARENT);
            guestAvatarBg.setStroke((int) dp2px(2), palette.textMuted, dp2px(4), dp2px(3));
            layoutAvatarGuest.setBackground(guestAvatarBg);
        }
        if (ivAvatarGuest != null) {
            ivAvatarGuest.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (tvUsername != null) {
            tvUsername.setTextColor(palette.primaryText);
        }
        if (tvStatus != null) {
            tvStatus.setTextColor(palette.textSecondary);
        }
        if (dividerInfo != null) {
            dividerInfo.setBackgroundColor(palette.divider);
        }
        if (identityToggleTemplate != null && identityToggleView != null) {
            identityToggleTemplate.applyTheme(identityToggleView, palette);
        }

        Ao3SessionManager sessionManager = Ao3SessionManager.getInstance(this);
        Ao3CookieManager cookieManager = Ao3CookieManager.getInstance(this);
        boolean isAuthenticated = sessionManager.isLoggedIn();
        updateBadgeStyles(palette, isAuthenticated, cookieManager.hasSessionCookie(), cookieManager.hasCfClearance());

        // 2. Cookie 凭据卡片
        ThemeBinder.bindCard(cardCookie, palette.cardBg, palette.divider);
        if (tvCookieTitle != null) {
            tvCookieTitle.setTextColor(palette.primaryText);
        }
        if (ivCopyCookieIcon != null) {
            ivCopyCookieIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvCopyCookieText != null) {
            tvCopyCookieText.setTextColor(palette.accent);
        }
        if (tilCookie != null) {
            ColorStateList strokeColors = new ColorStateList(
                    new int[][]{
                            new int[]{android.R.attr.state_focused},
                            new int[]{}
                    },
                    new int[]{
                            palette.accent,
                            palette.divider
                    }
            );
            tilCookie.setBoxStrokeColorStateList(strokeColors);
            tilCookie.setBoxBackgroundColor(palette.surfaceBg);
            tilCookie.setEndIconTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (etCookie != null) {
            etCookie.setTextColor(palette.primaryText);
            etCookie.setHintTextColor(palette.textMuted);
        }

        // 3. 安全说明卡片
        ThemeBinder.bindCard(cardSecurity, palette.cardBg, palette.divider);
        if (boxSecurityIcon != null) {
            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setCornerRadius(dp2px(8));
            iconBg.setColor(palette.accentSecondary);
            boxSecurityIcon.setBackground(iconBg);
        }
        if (ivSecurityIcon != null) {
            ivSecurityIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvSecurityTitle != null) {
            tvSecurityTitle.setTextColor(palette.primaryText);
        }
        if (layoutSecurityBody != null) {
            GradientDrawable bodyBg = new GradientDrawable();
            bodyBg.setCornerRadius(dp2px(12));
            bodyBg.setColor(palette.surfaceBg);
            layoutSecurityBody.setBackground(bodyBg);
        }
        TextView[] paragraphs = {tvSecurityP1, tvSecurityP2};
        for (TextView tv : paragraphs) {
            if (tv != null) {
                tv.setTextColor(palette.textSecondary);
            }
        }

        // 4. 操作按钮
        if (btnLogin != null) {
            int contrastText = ThemePalette.getContrastTextColor(palette.accent);
            btnLogin.setBackgroundTintList(ColorStateList.valueOf(palette.accent));
            btnLogin.setTextColor(contrastText);
            btnLogin.setIconTint(ColorStateList.valueOf(contrastText));
        }
        if (btnLogout != null) {
            btnLogout.setTextColor(palette.errorInfo);
            btnLogout.setIconTint(ColorStateList.valueOf(palette.errorInfo));
            btnLogout.setStrokeColor(ColorStateList.valueOf(palette.errorInfo));
        }
    }

    private void updateBadgeStyles(@NonNull ThemePalette palette,
                                   boolean isAuthenticated,
                                   boolean hasSession,
                                   boolean hasClearance) {
        if (isAuthenticated && hasSession) {
            styleBadge(tvBadgeSession, palette, true);
        } else if (hasSession) {
            styleSecondaryBadge(tvBadgeSession, palette);
        } else {
            styleBadge(tvBadgeSession, palette, false);
        }
        styleBadge(tvBadgeClearance, palette, hasClearance);
    }

    private void styleSecondaryBadge(@Nullable TextView badge, @NonNull ThemePalette palette) {
        if (badge == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp2px(8));
        bg.setColor(palette.surfaceBg);
        bg.setStroke((int) dp2px(1), palette.divider);
        badge.setBackground(bg);
        badge.setTextColor(palette.textSecondary);
    }

    private void styleBadge(@Nullable TextView badge, @NonNull ThemePalette palette, boolean active) {
        if (badge == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp2px(8));
        bg.setColor(active ? palette.accentSecondary : palette.surfaceBg);
        if (!active) {
            bg.setStroke((int) dp2px(1), palette.divider);
        }
        badge.setBackground(bg);
        badge.setTextColor(active ? palette.accent : palette.textMuted);
    }

    @NonNull
    public static String extractAvatarInitial(@NonNull String username) {
        String trimmed = username.trim();
        if (trimmed.isEmpty()) return "?";
        int codePoint = trimmed.codePointAt(0);
        return new String(Character.toChars(codePoint)).toUpperCase(Locale.ROOT);
    }

    private float dp2px(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
