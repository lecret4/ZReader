package io.github.lecret4.zreader.profile.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.card.MaterialCardView;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3LaterKudosManager;
import io.github.lecret4.zreader.ao3.network.Ao3SessionManager;
import io.github.lecret4.zreader.common.dialog.ZReaderDropdownMenu;
import io.github.lecret4.zreader.common.ui.TouchEffectHelper;
import io.github.lecret4.zreader.reader.data.ReadingProgress;
import io.github.lecret4.zreader.reader.data.ReadingProgressManager;
import io.github.lecret4.zreader.shelf.FootprintActionHelper;
import io.github.lecret4.zreader.shelf.FootprintManager;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.theme.Themable;
import io.github.lecret4.zreader.theme.ThemeManager;
import io.github.lecret4.zreader.theme.ThemePalette;
import io.github.lecret4.zreader.theme.ThemeScope;
import io.github.lecret4.zreader.translation.glossary.GlossaryManager;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * "我的" 页面控制器 (ProfilePageController)
 * 职责：
 * 1. 接入真实 AO3 登录会话状态 (Ao3SessionManager)，支持已登录账户与访客双态动态展示；
 * 2. 点击顶部身份卡片统一进入账户与凭据详情页 (Ao3AccountActivity)，在详情页内支持登录授权与 Cookie 管理；
 * 4. 实时同步最近阅读足迹摘要看板与跳转全部足迹页面。
 */
public class ProfilePageController implements Themable {

    private final Activity activity;
    private final View rootView;

    // 当前主题调色板缓存
    private ThemePalette currentPalette;

    // 顶部工具栏
    private View toolbarContainer;
    private TextView tvToolbarTitle;
    private ImageView ivProfileMore;
    private View dividerToolbar;

    // 1. 顶部身份卡片 (双态)
    private MaterialCardView cardProfileHero;
    private View heroLoggedIn;
    private MaterialCardView cardProfileAvatar;
    private TextView tvProfileAvatarText;
    private View dotProfileOnline;
    private TextView tvProfileName;
    private TextView tvProfileSubtext;

    private View heroGuest;
    private View layoutProfileAvatarGuest;
    private ImageView ivProfileGuestAvatar;
    private TextView tvProfileGuestName;
    private TextView tvProfileGuestSubtext;

    private ImageView ivProfileArrow;

    // 2. 中部足迹看板
    private MaterialCardView cardProfileFootprint;
    private ImageView ivFootprintHeaderIcon;
    private TextView tvFootprintHeaderTitle;
    private View btnFootprintAll;
    private TextView tvFootprintAllText;
    private ImageView ivFootprintAllArrow;
    private LinearLayout layoutFootprintEntry;
    private TextView tvFootprintWorkTitle;
    private TextView tvFootprintChapterInfo;
    private TextView tvFootprintProgressBadge;
    private ProgressBar pbFootprintProgress;
    private TextView tvFootprintLastRead;
    private TextView tvFootprintCtaText;
    private ImageView ivFootprintCtaArrow;
    private LinearLayout layoutFootprintEmpty;
    private TextView tvFootprintEmptyTitle;
    private TextView tvFootprintEmptySubtext;

    @Nullable
    private FootprintBook latestFootprint;
    @Nullable
    private String lastMetadataLoadUri;
    private final FootprintManager.OnFootprintChangeListener footprintListener = this::postRefreshLatestFootprint;
    private final ShelfManager.OnShelfChangeListener shelfListener = shelves -> postRefreshLatestFootprint();
    private final Ao3SessionManager.OnSessionChangeListener sessionListener = (loggedIn, username) -> postRefreshLoginState();
    private final Ao3LaterKudosManager.OnLaterKudosChangeListener laterKudosListener = this::postRefreshLaterKudosState;
    private final GlossaryManager.OnGlossaryChangeListener glossaryListener = event -> postRefreshGlossaryState();

    // 3. 快捷功能看板标题与 2x2 磁贴
    private TextView tvLabelTilesSection;
    private TextView tvHelperTilesSection;

    // 磁贴 1: 稍后再赞
    private MaterialCardView cardTileKudos;
    private View bubbleTileKudos;
    private ImageView ivTileKudos;
    private TextView tvTileKudosCount;
    private TextView tvTileKudosTitle;
    private TextView tvTileKudosSubtext;

    // 磁贴 2: 稍后再评
    private MaterialCardView cardTileComment;
    private View bubbleTileComment;
    private ImageView ivTileComment;
    private TextView tvTileCommentCount;
    private TextView tvTileCommentTitle;
    private TextView tvTileCommentSubtext;

    // 磁贴 3: 术语对照库
    private MaterialCardView cardTileTerms;
    private View bubbleTileTerms;
    private ImageView ivTileTerms;
    private TextView tvTileTermsCount;
    private TextView tvTileTermsTitle;
    private TextView tvTileTermsSubtext;

    // 磁贴 4: 扩展预留位 (虚线透明风格)
    private View layoutTileReserved;
    private View bubbleTileReserved;
    private ImageView ivTileReserved;
    private TextView tvTileReservedCount;
    private TextView tvTileReservedTitle;
    private TextView tvTileReservedSubtext;

    // 4. 早期开发版本告示板 (虚线灰底风格)
    private View layoutProfileNotice;
    private View boxNoticeIcon;
    private ImageView ivNoticeIcon;
    private TextView tvNoticeTitle;
    private TextView tvNoticeSubtext;

    public ProfilePageController(@NonNull Activity activity, @NonNull View rootView) {
        this.activity = activity;
        this.rootView = rootView;
        initViews();
        setupTouchEffectsAndListeners();
        FootprintManager.getInstance(activity).addListener(footprintListener);
        ShelfManager.getInstance(activity).addListener(shelfListener);
        Ao3SessionManager.getInstance(activity).addListener(sessionListener);
        Ao3LaterKudosManager.getInstance(activity).addListener(laterKudosListener);
        GlossaryManager.getInstance(activity).addListener(glossaryListener);
        refreshLoginState();
        refreshLatestFootprint();
        refreshLaterKudosState();
        refreshGlossaryState();
        ThemeManager.getInstance(activity).register(this);
    }

    private void initViews() {
        if (rootView == null) return;

        // 顶栏
        toolbarContainer = rootView.findViewById(R.id.toolbar_profile_container);
        tvToolbarTitle = rootView.findViewById(R.id.tv_toolbar_profile_title);
        ivProfileMore = rootView.findViewById(R.id.iv_profile_more);
        dividerToolbar = rootView.findViewById(R.id.divider_profile_toolbar);

        // 1. 身份卡片 (已登录 & 访客双态)
        cardProfileHero = rootView.findViewById(R.id.card_profile_hero);

        heroLoggedIn = rootView.findViewById(R.id.hero_logged_in);
        cardProfileAvatar = rootView.findViewById(R.id.card_profile_avatar);
        tvProfileAvatarText = rootView.findViewById(R.id.tv_profile_avatar_text);
        dotProfileOnline = rootView.findViewById(R.id.dot_profile_online);
        tvProfileName = rootView.findViewById(R.id.tv_profile_name);
        tvProfileSubtext = rootView.findViewById(R.id.tv_profile_subtext);

        heroGuest = rootView.findViewById(R.id.hero_guest);
        layoutProfileAvatarGuest = rootView.findViewById(R.id.layout_profile_avatar_guest);
        ivProfileGuestAvatar = rootView.findViewById(R.id.iv_profile_guest_avatar);
        tvProfileGuestName = rootView.findViewById(R.id.tv_profile_guest_name);
        tvProfileGuestSubtext = rootView.findViewById(R.id.tv_profile_guest_subtext);

        ivProfileArrow = rootView.findViewById(R.id.iv_profile_arrow);

        // 2. 足迹看板
        cardProfileFootprint = rootView.findViewById(R.id.card_profile_footprint);
        ivFootprintHeaderIcon = rootView.findViewById(R.id.iv_footprint_header_icon);
        tvFootprintHeaderTitle = rootView.findViewById(R.id.tv_footprint_header_title);
        btnFootprintAll = rootView.findViewById(R.id.btn_footprint_all);
        tvFootprintAllText = rootView.findViewById(R.id.tv_footprint_all_text);
        ivFootprintAllArrow = rootView.findViewById(R.id.iv_footprint_all_arrow);
        layoutFootprintEntry = rootView.findViewById(R.id.layout_footprint_entry);
        tvFootprintWorkTitle = rootView.findViewById(R.id.tv_footprint_work_title);
        tvFootprintChapterInfo = rootView.findViewById(R.id.tv_footprint_chapter_info);
        tvFootprintProgressBadge = rootView.findViewById(R.id.tv_footprint_progress_badge);
        pbFootprintProgress = rootView.findViewById(R.id.pb_footprint_progress);
        tvFootprintLastRead = rootView.findViewById(R.id.tv_footprint_last_read);
        tvFootprintCtaText = rootView.findViewById(R.id.tv_footprint_cta_text);
        ivFootprintCtaArrow = rootView.findViewById(R.id.iv_footprint_cta_arrow);
        layoutFootprintEmpty = rootView.findViewById(R.id.layout_footprint_empty);
        tvFootprintEmptyTitle = rootView.findViewById(R.id.tv_footprint_empty_title);
        tvFootprintEmptySubtext = rootView.findViewById(R.id.tv_footprint_empty_subtext);

        // 3. 快捷看板
        tvLabelTilesSection = rootView.findViewById(R.id.tv_label_tiles_section);
        tvHelperTilesSection = rootView.findViewById(R.id.tv_helper_tiles_section);

        cardTileKudos = rootView.findViewById(R.id.card_tile_kudos);
        bubbleTileKudos = rootView.findViewById(R.id.bubble_tile_kudos);
        ivTileKudos = rootView.findViewById(R.id.iv_tile_kudos);
        tvTileKudosCount = rootView.findViewById(R.id.tv_tile_kudos_count);
        tvTileKudosTitle = rootView.findViewById(R.id.tv_tile_kudos_title);
        tvTileKudosSubtext = rootView.findViewById(R.id.tv_tile_kudos_subtext);

        cardTileComment = rootView.findViewById(R.id.card_tile_comment);
        bubbleTileComment = rootView.findViewById(R.id.bubble_tile_comment);
        ivTileComment = rootView.findViewById(R.id.iv_tile_comment);
        tvTileCommentCount = rootView.findViewById(R.id.tv_tile_comment_count);
        tvTileCommentTitle = rootView.findViewById(R.id.tv_tile_comment_title);
        tvTileCommentSubtext = rootView.findViewById(R.id.tv_tile_comment_subtext);

        cardTileTerms = rootView.findViewById(R.id.card_tile_terms);
        bubbleTileTerms = rootView.findViewById(R.id.bubble_tile_terms);
        ivTileTerms = rootView.findViewById(R.id.iv_tile_terms);
        tvTileTermsCount = rootView.findViewById(R.id.tv_tile_terms_count);
        tvTileTermsTitle = rootView.findViewById(R.id.tv_tile_terms_title);
        tvTileTermsSubtext = rootView.findViewById(R.id.tv_tile_terms_subtext);

        layoutTileReserved = rootView.findViewById(R.id.layout_tile_reserved);
        bubbleTileReserved = rootView.findViewById(R.id.bubble_tile_reserved);
        ivTileReserved = rootView.findViewById(R.id.iv_tile_reserved);
        tvTileReservedCount = rootView.findViewById(R.id.tv_tile_reserved_count);
        tvTileReservedTitle = rootView.findViewById(R.id.tv_tile_reserved_title);
        tvTileReservedSubtext = rootView.findViewById(R.id.tv_tile_reserved_subtext);

        // 4. 早期开发告示板
        layoutProfileNotice = rootView.findViewById(R.id.layout_profile_notice);
        boxNoticeIcon = rootView.findViewById(R.id.box_notice_icon);
        ivNoticeIcon = rootView.findViewById(R.id.iv_notice_icon);
        tvNoticeTitle = rootView.findViewById(R.id.tv_notice_title);
        tvNoticeSubtext = rootView.findViewById(R.id.tv_notice_subtext);
    }

    private void setupTouchEffectsAndListeners() {
        // 顶栏更多操作按钮：按下时 0.88x 缩放 + 背景圆形加深高亮
        if (ivProfileMore != null) {
            TouchEffectHelper.attach(ivProfileMore, TouchEffectHelper.SCALE_BUTTON, 1.0f,
                    (v, isPressed) -> {
                        if (currentPalette == null) return;
                        if (isPressed) {
                            GradientDrawable circle = new GradientDrawable();
                            circle.setShape(GradientDrawable.OVAL);
                            circle.setColor(currentPalette.surfaceBg);
                            v.setBackground(circle);
                            ((ImageView) v).setImageTintList(ColorStateList.valueOf(currentPalette.primaryText));
                        } else {
                            v.setBackground(null);
                            ((ImageView) v).setImageTintList(ColorStateList.valueOf(currentPalette.textSecondary));
                        }
                    },
                    this::showMoreMenu);
        }

        // 1. 顶部身份卡片：大卡片 0.985x 缩放，按下时右侧箭头平移 + 高亮累加
        if (cardProfileHero != null) {
            TouchEffectHelper.attachCard(cardProfileHero,
                    (v, isPressed) -> {
                        if (currentPalette == null || ivProfileArrow == null) return;
                        ivProfileArrow.animate()
                                .translationX(isPressed ? dp2px(4) : 0f)
                                .setDuration(isPressed ? 110L : 180L)
                                .start();
                        ivProfileArrow.setImageTintList(ColorStateList.valueOf(
                                isPressed ? currentPalette.accent : currentPalette.textMuted
                        ));
                    },
                    v -> handleHeroClick());
        }

        // 2. 中部足迹看板：外层卡片为稳定展示容器 (不可点击，无缩放，保证阅读看板沉稳)
        if (cardProfileFootprint != null) {
            cardProfileFootprint.setClickable(false);
            cardProfileFootprint.setFocusable(false);
            TouchEffectHelper.clearDefaultRipple(cardProfileFootprint);
        }

        // 全部足迹轻量链接：按下时 0.94x 微缩放 + 背景浅色胶囊过渡
        if (btnFootprintAll != null) {
            TouchEffectHelper.attach(btnFootprintAll, 0.94f, 1.0f,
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
                    v -> activity.startActivity(new Intent(activity, FootprintActivity.class)));
        }

        // 核心足迹作品条目框：0.99x 弹性缩放 + 按下时点亮 1.2dp divider 描边！
        if (layoutFootprintEntry != null) {
            TouchEffectHelper.attachEntry(layoutFootprintEntry,
                    (v, isPressed) -> {
                        if (currentPalette == null) return;
                        GradientDrawable entryBg = new GradientDrawable();
                        entryBg.setCornerRadius(dp2px(12));
                        entryBg.setColor(currentPalette.surfaceBg);
                        if (isPressed) {
                            entryBg.setStroke((int) dp2px(1.2f), currentPalette.divider);
                        } else {
                            entryBg.setStroke((int) dp2px(1.2f), Color.TRANSPARENT);
                        }
                        v.setBackground(entryBg);
                    },
                    v -> {
                        if (latestFootprint != null) {
                            FootprintActionHelper.openFootprintBook(activity, latestFootprint);
                        }
                    });
        }

        // 3. 2x2 磁贴矩阵：标准磁贴 0.965x 弹性缩放 + 按下时卡片描边点亮为 accent 主色
        if (cardTileKudos != null) {
            attachTileWithStrokeHighlight(cardTileKudos,
                    v -> activity.startActivity(new Intent(activity, Ao3LaterKudosActivity.class)));
        }

        if (cardTileComment != null) {
            attachTileWithStrokeHighlight(cardTileComment,
                    v -> Toast.makeText(activity, R.string.profile_later_comments_wip_toast, Toast.LENGTH_SHORT).show());
        }

        if (cardTileTerms != null) {
            attachTileWithStrokeHighlight(cardTileTerms,
                    v -> activity.startActivity(new Intent(activity, GlossaryActivity.class)));
        }

        // 磁贴 4 (扩展预留位)：按下时 0.965x + 虚线描边由 divider 变深为 textSecondary，背景变灰底 surfaceBg
        if (layoutTileReserved != null) {
            TouchEffectHelper.attachTile(layoutTileReserved,
                    (v, isPressed) -> {
                        if (currentPalette == null) return;
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dp2px(16));
                        if (isPressed) {
                            bg.setColor(currentPalette.surfaceBg);
                            bg.setStroke((int) dp2px(1.5f), currentPalette.textSecondary, dp2px(4), dp2px(3));
                        } else {
                            bg.setColor(Color.TRANSPARENT);
                            bg.setStroke((int) dp2px(1.0f), currentPalette.divider, dp2px(4), dp2px(3));
                        }
                        v.setBackground(bg);
                    },
                    v -> Toast.makeText(activity, R.string.profile_reserved_slot_toast, Toast.LENGTH_SHORT).show());
        }

        // 4. 早期版本告示板显式不可点击，无任何缩放反馈与水波纹
        if (layoutProfileNotice != null) {
            layoutProfileNotice.setClickable(false);
            layoutProfileNotice.setFocusable(false);
            TouchEffectHelper.clearDefaultRipple(layoutProfileNotice);
        }
    }

    /**
     * 为 MaterialCardView 磁贴绑定带 accent 描边点亮的物理微缩放动效
     */
    private void attachTileWithStrokeHighlight(@NonNull MaterialCardView card,
                                               @NonNull View.OnClickListener listener) {
        TouchEffectHelper.attachTile(card,
                (v, isPressed) -> {
                    if (currentPalette == null) return;
                    MaterialCardView c = (MaterialCardView) v;
                    c.setStrokeColor(isPressed ? currentPalette.accent : currentPalette.divider);
                    c.setStrokeWidth((int) dp2px(isPressed ? 2.0f : 1.0f));
                    c.invalidate();
                },
                listener);
    }

    /**
     * 点击身份卡片交互：无论是否已登录，均进入账户与 Cookie 详情页 (Ao3AccountActivity)
     */
    private void handleHeroClick() {
        activity.startActivity(new Intent(activity, Ao3AccountActivity.class));
    }

    private void showMoreMenu(@NonNull View anchor) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        boolean loggedIn = Ao3SessionManager.getInstance(activity).isLoggedIn();
        ZReaderDropdownMenu.Builder builder = new ZReaderDropdownMenu.Builder(activity, anchor)
                .setThemePalette(currentPalette)
                .setMinWidthDp(180);
        builder.addItem(1, R.drawable.ic_person,
                activity.getString(loggedIn ? R.string.profile_menu_account_logged_in : R.string.profile_menu_account_guest),
                false, false,
                (m, pos) -> activity.startActivity(new Intent(activity, Ao3AccountActivity.class)));
        builder.addItem(2, R.drawable.ic_history,
                activity.getString(R.string.profile_menu_all_footprints),
                false, false,
                (m, pos) -> activity.startActivity(new Intent(activity, FootprintActivity.class)));
        builder.addItem(3, R.drawable.ic_warning,
                activity.getString(R.string.profile_menu_error_logs),
                false, false,
                (m, pos) -> activity.startActivity(new Intent(activity, ErrorLogActivity.class)));
        builder.show();
    }

    private void postRefreshLoginState() {
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(this::refreshLoginState);
        }
    }

    /**
     * 根据 Ao3SessionManager 同步真实的登录状态与账户显示
     */
    public void refreshLoginState() {
        Ao3SessionManager sessionManager = Ao3SessionManager.getInstance(activity);
        boolean loggedIn = sessionManager.isLoggedIn();
        String username = sessionManager.getCurrentUsername();
        boolean showLoggedIn = loggedIn && username != null && !username.trim().isEmpty();

        if (heroLoggedIn != null) {
            heroLoggedIn.setVisibility(showLoggedIn ? View.VISIBLE : View.GONE);
        }
        if (heroGuest != null) {
            heroGuest.setVisibility(showLoggedIn ? View.GONE : View.VISIBLE);
        }

        if (showLoggedIn) {
            String cleanName = username.trim();
            if (tvProfileName != null) {
                tvProfileName.setText(cleanName);
            }
            if (tvProfileAvatarText != null) {
                tvProfileAvatarText.setText(Ao3AccountActivity.extractAvatarInitial(cleanName));
            }
            if (tvProfileSubtext != null) {
                tvProfileSubtext.setText(R.string.profile_ao3_logged_in_desc);
            }
        } else {
            if (tvProfileName != null) {
                tvProfileName.setText("");
            }
            if (tvProfileAvatarText != null) {
                tvProfileAvatarText.setText("");
            }
        }

        if (currentPalette != null) {
            updateHeroTheme(currentPalette);
        }
    }

    public void onTabSelected() {
        refreshLoginState();
        refreshLatestFootprint();
        refreshLaterKudosState();
        refreshGlossaryState();
    }

    public void onResume() {
        refreshLoginState();
        refreshLatestFootprint();
        refreshLaterKudosState();
        refreshGlossaryState();
    }

    public void onDestroy() {
        FootprintManager.getInstance(activity).removeListener(footprintListener);
        ShelfManager.getInstance(activity).removeListener(shelfListener);
        Ao3SessionManager.getInstance(activity).removeListener(sessionListener);
        Ao3LaterKudosManager.getInstance(activity).removeListener(laterKudosListener);
        GlossaryManager.getInstance(activity).removeListener(glossaryListener);
        ThemeManager.getInstance(activity).unregister(this);
    }

    private void postRefreshGlossaryState() {
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(this::refreshGlossaryState);
        }
    }

    public void refreshGlossaryState() {
        GlossaryManager manager = GlossaryManager.getInstance(activity);
        int total = manager.getEntryCount();
        int enabledCount = manager.getEnabledCount();

        if (tvTileTermsCount != null) {
            tvTileTermsCount.setText(String.valueOf(total));
        }
        if (tvTileTermsSubtext != null) {
            if (total == 0) {
                tvTileTermsSubtext.setText(R.string.profile_tile_glossary_empty);
            } else if (enabledCount == total) {
                tvTileTermsSubtext.setText(activity.getString(R.string.profile_tile_glossary_all_enabled, enabledCount));
            } else {
                tvTileTermsSubtext.setText(activity.getString(R.string.profile_tile_glossary_partial_enabled, enabledCount, total));
            }
        }
        if (currentPalette != null) {
            applyTermsTileTheme(currentPalette, total, enabledCount);
        }
    }

    private void postRefreshLaterKudosState() {
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(this::refreshLaterKudosState);
        }
    }

    public void refreshLaterKudosState() {
        Ao3LaterKudosManager manager = Ao3LaterKudosManager.getInstance(activity);
        int count = manager.getCount();
        boolean batchRetrying = manager.isBatchRetrying();

        if (tvTileKudosCount != null) {
            tvTileKudosCount.setText(String.valueOf(count));
        }
        if (tvTileKudosSubtext != null) {
            if (batchRetrying) {
                tvTileKudosSubtext.setText(R.string.profile_tile_later_kudos_retrying);
            } else if (count > 0) {
                tvTileKudosSubtext.setText(R.string.profile_tile_later_kudos_pending);
            } else {
                tvTileKudosSubtext.setText(R.string.profile_tile_later_kudos_empty);
            }
        }
        if (currentPalette != null) {
            applyLaterKudosTileTheme(currentPalette, count, batchRetrying);
        }
    }

    private void postRefreshLatestFootprint() {
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(this::refreshLatestFootprint);
        }
    }

    public void refreshLatestFootprint() {
        FootprintBook latest = FootprintManager.getInstance(activity).getLatestFootprint();
        this.latestFootprint = latest;

        if (latest == null) {
            if (layoutFootprintEntry != null) {
                layoutFootprintEntry.setVisibility(View.GONE);
            }
            if (layoutFootprintEmpty != null) {
                layoutFootprintEmpty.setVisibility(View.VISIBLE);
            }
            return;
        }

        if (layoutFootprintEntry != null) {
            layoutFootprintEntry.setVisibility(View.VISIBLE);
        }
        if (layoutFootprintEmpty != null) {
            layoutFootprintEmpty.setVisibility(View.GONE);
        }

        ShelfManager shelfManager = ShelfManager.getInstance(activity);
        ShelfBook shelfBook = FootprintActionHelper.findShelfMatchFast(shelfManager, latest);

        String displayTitle = (shelfBook != null) ? shelfBook.getDisplayTitle() : latest.getDisplayTitle();
        if (tvFootprintWorkTitle != null) {
            tvFootprintWorkTitle.setText(displayTitle);
        }

        String progressKey = (shelfBook != null && shelfBook.getUri() != null)
                ? shelfBook.getUri()
                : latest.getUri();
        ReadingProgressManager rpm = ReadingProgressManager.getInstance(activity);
        ReadingProgress rp = (progressKey != null) ? rpm.getProgress(progressKey) : null;
        if (rp == null && progressKey != null) {
            String normKey = FootprintManager.normalizeUriKey(progressKey);
            if (!normKey.isEmpty() && !normKey.equals(progressKey)) {
                rp = rpm.getProgress(normKey);
            }
        }
        int progressPercent = (rp != null)
                ? rp.getProgressPercent()
                : (shelfBook != null
                        ? Math.max(shelfBook.getReadProgressPercent(), latest.getReadProgressPercent())
                        : latest.getReadProgressPercent());
        progressPercent = Math.max(0, Math.min(100, progressPercent));

        if (tvFootprintProgressBadge != null) {
            tvFootprintProgressBadge.setText(String.format(Locale.getDefault(), "%d%%", progressPercent));
        }
        if (pbFootprintProgress != null) {
            pbFootprintProgress.setProgress(progressPercent);
        }
        if (tvFootprintChapterInfo != null) {
            String chapterTitle = latest.getCurrentChapterTitle();
            String cleanChapter = chapterTitle != null ? chapterTitle.trim() : "";
            if (cleanChapter.isEmpty()) {
                tvFootprintChapterInfo.setText("");
                tvFootprintChapterInfo.setVisibility(View.GONE);
            } else {
                tvFootprintChapterInfo.setText(cleanChapter);
                tvFootprintChapterInfo.setVisibility(View.VISIBLE);
            }
        }
        if (tvFootprintLastRead != null) {
            tvFootprintLastRead.setText(activity.getString(
                    R.string.profile_footprint_last_read,
                    FootprintActionHelper.formatRelativeTimeText(latest.getLastAccessTime()).resolve(activity)));
        }

        if ((latest.isAo3WorkCachedOnly() || latest.isHtmlFormat()) && shelfBook == null
                && (latest.getAo3Title() == null || latest.getAo3Author() == null || latest.peekAo3WorkId() == null)) {
            final String targetUri = latest.getUri();
            if (targetUri != null && !targetUri.equals(lastMetadataLoadUri)) {
                lastMetadataLoadUri = targetUri;
                Ao3Utils.loadMetadataAsync(latest.resolveLocalFile(), metadata -> {
                    if (metadata != null && metadata.isValid()) {
                        latest.applyMetadata(metadata);
                        FootprintManager.getInstance(activity).saveToStorageAsync();
                        if (!activity.isFinishing() && !activity.isDestroyed()
                                && latestFootprint != null
                                && Objects.equals(latestFootprint.getUri(), targetUri)) {
                            refreshLatestFootprint();
                        }
                    }
                });
            }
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
        if (rootView == null) return;

        // 全局页面底色 (方案二: primaryBg)
        rootView.setBackgroundColor(palette.primaryBg);

        // 顶栏换色 (与书架、设置等各大页面保持全局一致，采用调色板 barBg 顶栏底色，与状态栏完美融为一体)
        if (toolbarContainer != null) {
            toolbarContainer.setBackgroundColor(palette.barBg);
        }
        if (tvToolbarTitle != null) {
            tvToolbarTitle.setTextColor(palette.primaryText);
        }
        if (ivProfileMore != null) {
            ivProfileMore.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (dividerToolbar != null) {
            dividerToolbar.setBackgroundColor(palette.divider);
        }

        // 1. 顶部身份卡片换色
        if (cardProfileHero != null) {
            cardProfileHero.setCardBackgroundColor(palette.cardBg);
            cardProfileHero.setStrokeColor(palette.divider);
        }
        updateHeroTheme(palette);

        if (ivProfileArrow != null) {
            ivProfileArrow.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }

        // 2. 中部足迹看板换色
        if (cardProfileFootprint != null) {
            cardProfileFootprint.setCardBackgroundColor(palette.cardBg);
            cardProfileFootprint.setStrokeColor(palette.divider);
        }
        if (ivFootprintHeaderIcon != null) {
            ivFootprintHeaderIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        }
        if (tvFootprintHeaderTitle != null) {
            tvFootprintHeaderTitle.setTextColor(palette.primaryText);
        }
        if (tvFootprintAllText != null) {
            tvFootprintAllText.setTextColor(palette.accent);
        }
        if (ivFootprintAllArrow != null) {
            ivFootprintAllArrow.setImageTintList(ColorStateList.valueOf(palette.accent));
        }

        // 足迹条目底色 (正常状态透明描边，按压态 Divider 描边)
        if (layoutFootprintEntry != null) {
            GradientDrawable entryBg = new GradientDrawable();
            entryBg.setCornerRadius(dp2px(12));
            entryBg.setColor(palette.surfaceBg);
            entryBg.setStroke((int) dp2px(1.2f), Color.TRANSPARENT);
            layoutFootprintEntry.setBackground(entryBg);
        }

        // 无足迹空状态卡片底色与文字配色
        if (layoutFootprintEmpty != null) {
            GradientDrawable emptyBg = new GradientDrawable();
            emptyBg.setCornerRadius(dp2px(12));
            emptyBg.setColor(palette.surfaceBg);
            layoutFootprintEmpty.setBackground(emptyBg);
        }
        if (tvFootprintEmptyTitle != null) {
            tvFootprintEmptyTitle.setTextColor(palette.textSecondary);
        }
        if (tvFootprintEmptySubtext != null) {
            tvFootprintEmptySubtext.setTextColor(palette.textMuted);
        }
        if (tvFootprintWorkTitle != null) {
            tvFootprintWorkTitle.setTextColor(palette.primaryText);
        }
        if (tvFootprintChapterInfo != null) {
            tvFootprintChapterInfo.setTextColor(palette.textSecondary);
        }

        // 足迹进度小徽标 (方案二: cardBg 底色 + 1px 细微描边 + accent 文字)
        if (tvFootprintProgressBadge != null) {
            tvFootprintProgressBadge.setTextColor(palette.accent);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dp2px(8));
            badgeBg.setColor(palette.cardBg);
            badgeBg.setStroke((int) dp2px(1), palette.divider);
            tvFootprintProgressBadge.setBackground(badgeBg);
        }

        // 进度条换色 (方案二: 轨道 cardBg, 进度 accent)
        if (pbFootprintProgress != null) {
            pbFootprintProgress.setProgressTintList(ColorStateList.valueOf(palette.accent));
            pbFootprintProgress.setProgressBackgroundTintList(ColorStateList.valueOf(palette.cardBg));
        }
        if (tvFootprintLastRead != null) {
            tvFootprintLastRead.setTextColor(palette.textMuted);
        }
        if (tvFootprintCtaText != null) {
            tvFootprintCtaText.setTextColor(palette.accent);
        }
        if (ivFootprintCtaArrow != null) {
            ivFootprintCtaArrow.setImageTintList(ColorStateList.valueOf(palette.accent));
        }

        // 快捷功能标题
        if (tvLabelTilesSection != null) {
            tvLabelTilesSection.setTextColor(palette.textSecondary);
        }
        if (tvHelperTilesSection != null) {
            tvHelperTilesSection.setTextColor(palette.textMuted);
        }

        // 磁贴 1: 稍后再赞（已接入真实队列与状态主题）
        Ao3LaterKudosManager laterKudosManager = Ao3LaterKudosManager.getInstance(activity);
        applyLaterKudosTileTheme(palette, laterKudosManager.getCount(), laterKudosManager.isBatchRetrying());

        // 磁贴 2 (暂未实现，采用轻量化待启用配色与占位标识)
        applyUnimplementedTileTheme(cardTileComment, bubbleTileComment, ivTileComment, tvTileCommentCount, tvTileCommentTitle, tvTileCommentSubtext, palette);
        // 磁贴 3: 术语对照库（已接入真实条目统计与状态主题）
        GlossaryManager glossaryManager = GlossaryManager.getInstance(activity);
        applyTermsTileTheme(palette, glossaryManager.getEntryCount(), glossaryManager.getEnabledCount());

        // 磁贴 4: 扩展预留位 (方案二: 1px dashed 虚线描边、透明底色、圆角 16dp)
        if (layoutTileReserved != null) {
            GradientDrawable reservedBg = new GradientDrawable();
            reservedBg.setColor(Color.TRANSPARENT);
            reservedBg.setCornerRadius(dp2px(16));
            reservedBg.setStroke((int) dp2px(1), palette.divider, dp2px(4), dp2px(3));
            layoutTileReserved.setBackground(reservedBg);
        }
        if (bubbleTileReserved != null) {
            GradientDrawable bubble = new GradientDrawable();
            bubble.setCornerRadius(dp2px(10));
            bubble.setColor(palette.surfaceBg);
            bubbleTileReserved.setBackground(bubble);
        }
        if (ivTileReserved != null) {
            ivTileReserved.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (tvTileReservedCount != null) {
            tvTileReservedCount.setTextColor(palette.textMuted);
        }
        if (tvTileReservedTitle != null) {
            tvTileReservedTitle.setTextColor(palette.textSecondary);
        }
        if (tvTileReservedSubtext != null) {
            tvTileReservedSubtext.setTextColor(palette.textMuted);
        }

        // 4. 早期开发告示板 (方案二: 1px dashed 虚线描边、surfaceBg 灰底、内部独立小白底框)
        if (layoutProfileNotice != null) {
            GradientDrawable noticeBg = new GradientDrawable();
            noticeBg.setColor(palette.surfaceBg);
            noticeBg.setCornerRadius(dp2px(14));
            noticeBg.setStroke((int) dp2px(1), palette.divider, dp2px(4), dp2px(3));
            layoutProfileNotice.setBackground(noticeBg);
        }
        if (boxNoticeIcon != null) {
            GradientDrawable boxBg = new GradientDrawable();
            boxBg.setColor(palette.cardBg);
            boxBg.setCornerRadius(dp2px(8));
            boxBg.setStroke((int) dp2px(1), palette.divider);
            boxNoticeIcon.setBackground(boxBg);
        }
        if (ivNoticeIcon != null) {
            ivNoticeIcon.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (tvNoticeTitle != null) {
            tvNoticeTitle.setTextColor(palette.primaryText);
        }
        if (tvNoticeSubtext != null) {
            tvNoticeSubtext.setTextColor(palette.textMuted);
        }
    }

    private void updateHeroTheme(@NonNull ThemePalette palette) {
        // 已登录态
        if (cardProfileAvatar != null) {
            cardProfileAvatar.setCardBackgroundColor(palette.surfaceBg);
            cardProfileAvatar.setStrokeColor(palette.accent);
        }
        if (tvProfileAvatarText != null) {
            tvProfileAvatarText.setTextColor(palette.accent);
        }
        if (dotProfileOnline != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(palette.accent);
            dot.setStroke((int) dp2px(2), palette.cardBg);
            dotProfileOnline.setBackground(dot);
        }
        if (tvProfileName != null) {
            tvProfileName.setTextColor(palette.primaryText);
        }
        if (tvProfileSubtext != null) {
            tvProfileSubtext.setTextColor(palette.textSecondary);
        }

        // 访客态
        if (layoutProfileAvatarGuest != null) {
            GradientDrawable guestAvatarBg = new GradientDrawable();
            guestAvatarBg.setShape(GradientDrawable.OVAL);
            guestAvatarBg.setColor(Color.TRANSPARENT);
            guestAvatarBg.setStroke((int) dp2px(2), palette.textMuted, dp2px(4), dp2px(3));
            layoutProfileAvatarGuest.setBackground(guestAvatarBg);
        }
        if (ivProfileGuestAvatar != null) {
            ivProfileGuestAvatar.setImageTintList(ColorStateList.valueOf(palette.textMuted));
        }
        if (tvProfileGuestName != null) {
            tvProfileGuestName.setTextColor(palette.primaryText);
        }
        if (tvProfileGuestSubtext != null) {
            tvProfileGuestSubtext.setTextColor(palette.textSecondary);
        }
    }

    private void applyLaterKudosTileTheme(@NonNull ThemePalette palette,
                                          int pendingCount,
                                          boolean batchRetrying) {
        boolean highlighted = pendingCount > 0 || batchRetrying;
        if (cardTileKudos != null) {
            cardTileKudos.setCardBackgroundColor(palette.cardBg);
            cardTileKudos.setStrokeColor(batchRetrying ? palette.accent : palette.divider);
        }
        if (bubbleTileKudos != null) {
            GradientDrawable bubbleBg = new GradientDrawable();
            bubbleBg.setCornerRadius(dp2px(10));
            bubbleBg.setColor(highlighted ? ((palette.accent & 0x00FFFFFF) | 0x1A000000) : palette.surfaceBg);
            bubbleTileKudos.setBackground(bubbleBg);
        }
        if (ivTileKudos != null) {
            ivTileKudos.setImageTintList(ColorStateList.valueOf(highlighted ? palette.accent : palette.textSecondary));
        }
        if (tvTileKudosCount != null) {
            tvTileKudosCount.setTextColor(highlighted ? palette.accent : palette.textMuted);
        }
        if (tvTileKudosTitle != null) {
            tvTileKudosTitle.setTextColor(palette.primaryText);
        }
        if (tvTileKudosSubtext != null) {
            tvTileKudosSubtext.setTextColor(batchRetrying
                    ? palette.accent
                    : (pendingCount > 0 ? palette.textSecondary : palette.textMuted));
        }
    }

    private void applyTermsTileTheme(@NonNull ThemePalette palette,
                                     int totalCount,
                                     int enabledCount) {
        boolean highlighted = enabledCount > 0;
        if (cardTileTerms != null) {
            cardTileTerms.setCardBackgroundColor(palette.cardBg);
            cardTileTerms.setStrokeColor(palette.divider);
        }
        if (bubbleTileTerms != null) {
            GradientDrawable bubbleBg = new GradientDrawable();
            bubbleBg.setCornerRadius(dp2px(10));
            bubbleBg.setColor(highlighted ? ((palette.accent & 0x00FFFFFF) | 0x1A000000) : palette.surfaceBg);
            bubbleTileTerms.setBackground(bubbleBg);
        }
        if (ivTileTerms != null) {
            ivTileTerms.setImageTintList(ColorStateList.valueOf(highlighted ? palette.accent : palette.textSecondary));
        }
        if (tvTileTermsCount != null) {
            tvTileTermsCount.setTextColor(highlighted ? palette.accent : palette.textMuted);
        }
        if (tvTileTermsTitle != null) {
            tvTileTermsTitle.setTextColor(palette.primaryText);
        }
        if (tvTileTermsSubtext != null) {
            tvTileTermsSubtext.setTextColor(totalCount > 0 ? palette.textSecondary : palette.textMuted);
        }
    }

    private void applyUnimplementedTileTheme(@Nullable MaterialCardView card,
                                             @Nullable View bubble,
                                             @Nullable ImageView icon,
                                             @Nullable TextView count,
                                             @Nullable TextView title,
                                             @Nullable TextView subtext,
                                             @NonNull ThemePalette palette) {
        if (card != null) {
            card.setCardBackgroundColor(palette.cardBg);
            card.setStrokeColor(palette.divider);
        }
        if (bubble != null) {
            GradientDrawable bubbleBg = new GradientDrawable();
            bubbleBg.setCornerRadius(dp2px(10));
            bubbleBg.setColor(palette.surfaceBg);
            bubble.setBackground(bubbleBg);
        }
        if (icon != null) {
            icon.setImageTintList(ColorStateList.valueOf(palette.textSecondary));
        }
        if (count != null) {
            count.setTextColor(palette.textMuted);
        }
        if (title != null) {
            title.setTextColor(palette.primaryText);
        }
        if (subtext != null) {
            subtext.setTextColor(palette.textMuted);
        }
    }

    private float dp2px(float dp) {
        if (activity == null || activity.getResources() == null) return dp * 2;
        return dp * activity.getResources().getDisplayMetrics().density;
    }
}
