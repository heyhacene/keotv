package fr.keo.tv;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.PlayerView;

/**
 * Contrôleur UI gérant la construction de la hiérarchie OSD superposée au lecteur
 * ainsi que l'affichage, le masquage animé et la mise à jour des indicateurs.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerOsdViews {

    private final PlayerActivity activity;
    private final Handler osdHandler = new Handler(Looper.getMainLooper());
    private final Handler zapHandler = new Handler(Looper.getMainLooper());
    private boolean isUserSeeking = false;

    private final Runnable hideOsdRunnable = new Runnable() {
        @Override
        public void run() {
            // When paused or seeking, keep controls visible
            if (activity.player != null && !activity.player.isPlaying()) return;
            if (isUserSeeking) return;

            if (activity.osdContainer != null) {
                activity.osdContainer.animate()
                        .alpha(0f)
                        .setDuration(300)
                        .withEndAction(() -> {
                            if (activity.osdContainer != null) activity.osdContainer.setVisibility(View.GONE);
                        });
            }
            if (activity.centerControlsCard != null) {
                activity.centerControlsCard.animate()
                        .alpha(0f)
                        .scaleX(0.92f)
                        .scaleY(0.92f)
                        .setDuration(300)
                        .withEndAction(() -> {
                            if (activity.centerControlsCard != null) activity.centerControlsCard.setVisibility(View.GONE);
                        });
            }
            if (activity.bottomControlsContainer != null) {
                activity.bottomControlsContainer.animate()
                        .alpha(0f)
                        .setDuration(300)
                        .withEndAction(() -> {
                            if (activity.bottomControlsContainer != null) activity.bottomControlsContainer.setVisibility(View.GONE);
                        });
            }
            if (activity.epgOverlayCard != null) {
                float targetTranslationY = "top".equalsIgnoreCase(PlayerActivity.pendingEpgOverlayPosition) ? -dp(8) : dp(8);
                activity.epgOverlayCard.animate()
                        .alpha(0f)
                        .translationY(targetTranslationY)
                        .setDuration(250)
                        .withEndAction(() -> {
                            if (activity.epgOverlayCard != null) activity.epgOverlayCard.setVisibility(View.GONE);
                        });
            }
        }
    };

    private final Runnable hideZapRunnable = new Runnable() {
        @Override
        public void run() {
            if (activity.zapFeedbackCard != null) {
                activity.zapFeedbackCard.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(250)
                        .withEndAction(() -> {
                            if (activity.zapFeedbackCard != null) activity.zapFeedbackCard.setVisibility(View.GONE);
                        });
            }
        }
    };

    PlayerOsdViews(PlayerActivity activity) {
        this.activity = activity;
    }

    int dp(int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView createOsdButton(String text, View.OnClickListener listener) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(12f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setGravity(Gravity.CENTER);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#CC1E293B"));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        btn.setBackground(bg);

        btn.setOnClickListener(v -> {
            showOsd();
            listener.onClick(v);
        });

        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btn.getBackground();
            if (hasFocus) {
                d.setColor(Color.parseColor("#FF0284C7"));
                d.setStroke(dp(2), Color.WHITE);
                btn.setScaleX(1.05f);
                btn.setScaleY(1.05f);
            } else {
                d.setColor(Color.parseColor("#CC1E293B"));
                d.setStroke(dp(1), Color.parseColor("#334155"));
                btn.setScaleX(1.0f);
                btn.setScaleY(1.0f);
            }
        });

        return btn;
    }

    FrameLayout buildRootView(boolean isTv) {
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);

        activity.playerView = new PlayerView(activity);
        activity.playerView.setUseController(false);
        root.addView(activity.playerView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Modern On-Screen Display (OSD) top banner with gradient
        activity.osdContainer = new LinearLayout(activity);
        activity.osdContainer.setOrientation(LinearLayout.HORIZONTAL);
        activity.osdContainer.setGravity(Gravity.CENTER_VERTICAL);
        activity.osdContainer.setPadding(dp(24), dp(16), dp(24), dp(16));

        GradientDrawable osdBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#E6090D16"), Color.parseColor("#99090D16"), Color.TRANSPARENT}
        );
        activity.osdContainer.setBackground(osdBg);

        // Badge indicator
        activity.badgeView = new TextView(activity);
        activity.badgeView.setText(activity.getString(activity.isLive ? R.string.badge_live : (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty() ? R.string.badge_series : R.string.badge_vod)));
        activity.badgeView.setTextColor(Color.parseColor("#38BDF8"));
        activity.badgeView.setTextSize(11f);
        activity.badgeView.setTypeface(Typeface.DEFAULT_BOLD);
        activity.badgeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor("#2638BDF8"));
        badgeBg.setCornerRadius(dp(8));
        badgeBg.setStroke(dp(1), Color.parseColor("#4D38BDF8"));
        activity.badgeView.setBackground(badgeBg);
        activity.osdContainer.addView(activity.badgeView);

        // Title text
        activity.titleView = new TextView(activity);
        activity.titleView.setTextColor(Color.WHITE);
        activity.titleView.setTextSize(18f);
        activity.titleView.setTypeface(Typeface.DEFAULT_BOLD);
        activity.titleView.setShadowLayer(8f, 0f, 0f, Color.BLACK);
        activity.titleView.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        activity.osdContainer.addView(activity.titleView, titleParams);

        // Channel index counter
        activity.indexView = new TextView(activity);
        activity.indexView.setTextColor(Color.parseColor("#94A3B8"));
        activity.indexView.setTextSize(13f);
        activity.indexView.setTypeface(Typeface.MONOSPACE);
        activity.osdContainer.addView(activity.indexView);

        // Tactile Close Button (Back to TV Guide on mobile and TV)
        activity.btnExit = createOsdButton("✕  Fermer", v -> activity.finish());
        LinearLayout.LayoutParams exitParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exitParams.setMarginStart(dp(14));
        activity.btnExit.setLayoutParams(exitParams);
        activity.osdContainer.addView(activity.btnExit);

        root.addView(activity.osdContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Rich EPG info overlay card (semi-transparent glass, shows current & next program on TV/Mobile without interrupting stream)
        activity.epgOverlayCard = new LinearLayout(activity);
        activity.epgOverlayCard.setOrientation(LinearLayout.VERTICAL);
        activity.epgOverlayCard.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable epgCardBg = new GradientDrawable();
        epgCardBg.setColor(Color.parseColor("#73090E17")); // sleek translucent dark glass (45% opacity)
        epgCardBg.setCornerRadius(dp(14));
        epgCardBg.setStroke(dp(1), Color.parseColor("#3338BDF8"));
        activity.epgOverlayCard.setBackground(epgCardBg);
        activity.epgOverlayCard.setVisibility(View.GONE);

        // Header: Now Playing badge + Time
        LinearLayout epgHeaderRow = new LinearLayout(activity);
        epgHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        epgHeaderRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView epgNowBadge = new TextView(activity);
        epgNowBadge.setText("EN CE MOMENT");
        epgNowBadge.setTextColor(Color.parseColor("#38BDF8"));
        epgNowBadge.setTextSize(10f);
        epgNowBadge.setTypeface(Typeface.DEFAULT_BOLD);
        epgNowBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable nowBg = new GradientDrawable();
        nowBg.setColor(Color.parseColor("#2638BDF8"));
        nowBg.setCornerRadius(dp(6));
        epgNowBadge.setBackground(nowBg);
        epgHeaderRow.addView(epgNowBadge);

        activity.epgNowTime = new TextView(activity);
        activity.epgNowTime.setTextColor(Color.parseColor("#94A3B8"));
        activity.epgNowTime.setTextSize(11f);
        activity.epgNowTime.setTypeface(Typeface.MONOSPACE);
        activity.epgNowTime.setPadding(dp(10), 0, 0, 0);
        epgHeaderRow.addView(activity.epgNowTime);
        activity.epgOverlayCard.addView(epgHeaderRow);

        // Current program title
        activity.epgNowTitle = new TextView(activity);
        activity.epgNowTitle.setTextColor(Color.WHITE);
        activity.epgNowTitle.setTextSize(15f);
        activity.epgNowTitle.setTypeface(Typeface.DEFAULT_BOLD);
        activity.epgNowTitle.setPadding(0, dp(6), 0, dp(4));
        activity.epgNowTitle.setMaxLines(2);
        activity.epgNowTitle.setEllipsize(TextUtils.TruncateAt.END);
        activity.epgOverlayCard.addView(activity.epgNowTitle);

        // Current program description
        activity.epgNowDesc = new TextView(activity);
        activity.epgNowDesc.setTextColor(Color.parseColor("#CBD5E1"));
        activity.epgNowDesc.setTextSize(12f);
        activity.epgNowDesc.setMaxLines(2);
        activity.epgNowDesc.setEllipsize(TextUtils.TruncateAt.END);
        activity.epgNowDesc.setPadding(0, 0, 0, dp(6));
        activity.epgOverlayCard.addView(activity.epgNowDesc);

        // Next program summary row
        activity.epgNextTitle = new TextView(activity);
        activity.epgNextTitle.setTextColor(Color.parseColor("#94A3B8"));
        activity.epgNextTitle.setTextSize(11f);
        activity.epgNextTitle.setMaxLines(1);
        activity.epgNextTitle.setEllipsize(TextUtils.TruncateAt.END);
        activity.epgOverlayCard.addView(activity.epgNextTitle);

        boolean isTopOverlay = "top".equalsIgnoreCase(PlayerActivity.pendingEpgOverlayPosition);
        int screenWidthDp = activity.getResources().getConfiguration().screenWidthDp;
        int cardWidth = (screenWidthDp < 560) ? ViewGroup.LayoutParams.MATCH_PARENT : dp(480);

        FrameLayout.LayoutParams epgCardLp;
        if (isTopOverlay) {
            epgCardLp = new FrameLayout.LayoutParams(
                    cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            epgCardLp.setMargins(dp(16), dp(72), dp(16), 0);
        } else {
            epgCardLp = new FrameLayout.LayoutParams(
                    cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            epgCardLp.setMargins(dp(16), 0, dp(16), dp(84));
        }
        root.addView(activity.epgOverlayCard, epgCardLp);

        // Skip intro button (Strictly Series episodes only, bottom right, auto-hides after 7s)
        activity.skipIntroBtn = new TextView(activity);
        activity.skipIntroBtn.setText(activity.getString(R.string.player_skip_intro));
        activity.skipIntroBtn.setTextColor(Color.WHITE);
        activity.skipIntroBtn.setTextSize(14f);
        activity.skipIntroBtn.setTypeface(Typeface.DEFAULT_BOLD);
        activity.skipIntroBtn.setPadding(dp(20), dp(10), dp(20), dp(10));
        activity.skipIntroBtn.setFocusable(true);
        activity.skipIntroBtn.setFocusableInTouchMode(true);

        GradientDrawable skipIntroBg = new GradientDrawable();
        skipIntroBg.setColor(Color.parseColor("#E60F172A"));
        skipIntroBg.setCornerRadius(dp(16));
        skipIntroBg.setStroke(dp(2), Color.parseColor("#38BDF8"));
        activity.skipIntroBtn.setBackground(skipIntroBg);
        activity.skipIntroBtn.setVisibility(View.GONE);
        activity.skipIntroBtn.setOnClickListener(v -> activity.positionController.performSkipIntro());
        activity.skipIntroBtn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable bg = (GradientDrawable) activity.skipIntroBtn.getBackground();
            if (hasFocus) {
                bg.setColor(Color.parseColor("#FF0284C7"));
                bg.setStroke(dp(2), Color.WHITE);
                activity.skipIntroBtn.setScaleX(1.06f);
                activity.skipIntroBtn.setScaleY(1.06f);
            } else {
                bg.setColor(Color.parseColor("#E60F172A"));
                bg.setStroke(dp(2), Color.parseColor("#38BDF8"));
                activity.skipIntroBtn.setScaleX(1.0f);
                activity.skipIntroBtn.setScaleY(1.0f);
            }
        });

        FrameLayout.LayoutParams skipParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        skipParams.setMargins(0, 0, dp(32), dp(64));
        root.addView(activity.skipIntroBtn, skipParams);

        // Next Episode countdown card (bottom right)
        activity.nextEpisodeCard = new LinearLayout(activity);
        activity.nextEpisodeCard.setOrientation(LinearLayout.VERTICAL);
        activity.nextEpisodeCard.setPadding(dp(24), dp(18), dp(24), dp(18));
        activity.nextEpisodeCard.setVisibility(View.GONE);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#F20F172A"));
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(dp(2), Color.parseColor("#0284C7"));
        activity.nextEpisodeCard.setBackground(cardBg);

        // Header: Countdown
        activity.nextCountdownText = new TextView(activity);
        activity.nextCountdownText.setText("ÉPISODE SUIVANT DANS 10s...");
        activity.nextCountdownText.setTextColor(Color.parseColor("#38BDF8"));
        activity.nextCountdownText.setTextSize(12f);
        activity.nextCountdownText.setTypeface(Typeface.DEFAULT_BOLD);
        activity.nextEpisodeCard.addView(activity.nextCountdownText);

        // Next Episode Title
        activity.nextEpisodeTitleText = new TextView(activity);
        activity.nextEpisodeTitleText.setTextColor(Color.WHITE);
        activity.nextEpisodeTitleText.setTextSize(16f);
        activity.nextEpisodeTitleText.setTypeface(Typeface.DEFAULT_BOLD);
        activity.nextEpisodeTitleText.setMaxLines(2);
        activity.nextEpisodeTitleText.setEllipsize(TextUtils.TruncateAt.END);
        activity.nextEpisodeTitleText.setPadding(0, dp(6), 0, dp(14));
        activity.nextEpisodeCard.addView(activity.nextEpisodeTitleText);

        // Buttons row
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        activity.btnPlayNextNow = new TextView(activity);
        activity.btnPlayNextNow.setText("▶  Lancer maintenant");
        activity.btnPlayNextNow.setTextColor(Color.WHITE);
        activity.btnPlayNextNow.setTextSize(13f);
        activity.btnPlayNextNow.setTypeface(Typeface.DEFAULT_BOLD);
        activity.btnPlayNextNow.setPadding(dp(16), dp(10), dp(16), dp(10));
        activity.btnPlayNextNow.setFocusable(true);
        activity.btnPlayNextNow.setFocusableInTouchMode(true);
        GradientDrawable playBg = new GradientDrawable();
        playBg.setColor(Color.parseColor("#0284C7"));
        playBg.setCornerRadius(dp(10));
        activity.btnPlayNextNow.setBackground(playBg);
        activity.btnPlayNextNow.setOnClickListener(v -> activity.positionController.launchNextEpisode());
        activity.btnPlayNextNow.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable bg = (GradientDrawable) activity.btnPlayNextNow.getBackground();
            if (hasFocus) {
                bg.setStroke(dp(2), Color.WHITE);
                activity.btnPlayNextNow.setScaleX(1.05f);
                activity.btnPlayNextNow.setScaleY(1.05f);
            } else {
                bg.setStroke(0, Color.TRANSPARENT);
                activity.btnPlayNextNow.setScaleX(1.0f);
                activity.btnPlayNextNow.setScaleY(1.0f);
            }
        });
        btnRow.addView(activity.btnPlayNextNow);

        activity.btnCancelNext = new TextView(activity);
        activity.btnCancelNext.setText("✕  Rester ici");
        activity.btnCancelNext.setTextColor(Color.parseColor("#CBD5E1"));
        activity.btnCancelNext.setTextSize(13f);
        activity.btnCancelNext.setTypeface(Typeface.DEFAULT_BOLD);
        activity.btnCancelNext.setPadding(dp(16), dp(10), dp(16), dp(10));
        activity.btnCancelNext.setFocusable(true);
        activity.btnCancelNext.setFocusableInTouchMode(true);
        GradientDrawable cancelBg = new GradientDrawable();
        cancelBg.setColor(Color.parseColor("#334155"));
        cancelBg.setCornerRadius(dp(10));
        activity.btnCancelNext.setBackground(cancelBg);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelParams.setMarginStart(dp(14));
        activity.btnCancelNext.setLayoutParams(cancelParams);
        activity.btnCancelNext.setOnClickListener(v -> activity.positionController.dismissNextEpisodeCountdown());
        activity.btnCancelNext.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable bg = (GradientDrawable) activity.btnCancelNext.getBackground();
            if (hasFocus) {
                bg.setStroke(dp(2), Color.WHITE);
                activity.btnCancelNext.setScaleX(1.05f);
                activity.btnCancelNext.setScaleY(1.05f);
            } else {
                bg.setStroke(0, Color.TRANSPARENT);
                activity.btnCancelNext.setScaleX(1.0f);
                activity.btnCancelNext.setScaleY(1.0f);
            }
        });
        btnRow.addView(activity.btnCancelNext);

        activity.nextEpisodeCard.addView(btnRow);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        cardParams.setMargins(0, 0, dp(32), dp(80));
        root.addView(activity.nextEpisodeCard, cardParams);

        // --- 1. CENTER PLAYBACK CONTROLS (Rewind, Play/Pause, Forward in middle of screen) ---
        activity.centerControlsCard = new LinearLayout(activity);
        activity.centerControlsCard.setOrientation(LinearLayout.HORIZONTAL);
        activity.centerControlsCard.setGravity(Gravity.CENTER);
        activity.centerControlsCard.setPadding(dp(18), dp(12), dp(18), dp(12));
        activity.centerControlsCard.setVisibility(View.GONE);

        GradientDrawable centerBg = new GradientDrawable();
        centerBg.setColor(Color.parseColor("#26090D16"));
        centerBg.setCornerRadius(dp(38));
        centerBg.setStroke(dp(1), Color.parseColor("#2638BDF8"));
        activity.centerControlsCard.setBackground(centerBg);

        // Center Rewind button
        activity.btnCenterRew = new TextView(activity);
        activity.btnCenterRew.setText(activity.getString(activity.isLive ? R.string.player_prev_channel : R.string.player_rewind_10s));
        activity.btnCenterRew.setContentDescription(activity.getString(R.string.desc_btn_rewind));
        activity.btnCenterRew.setTextColor(Color.WHITE);
        activity.btnCenterRew.setTextSize(13f);
        activity.btnCenterRew.setTypeface(Typeface.DEFAULT_BOLD);
        activity.btnCenterRew.setGravity(Gravity.CENTER);
        activity.btnCenterRew.setPadding(dp(16), dp(12), dp(16), dp(12));
        activity.btnCenterRew.setFocusable(true);
        activity.btnCenterRew.setFocusableInTouchMode(true);
        GradientDrawable rewBg = new GradientDrawable();
        rewBg.setColor(Color.parseColor("#141E293B"));
        rewBg.setCornerRadius(dp(24));
        rewBg.setStroke(dp(1), Color.parseColor("#22334155"));
        activity.btnCenterRew.setBackground(rewBg);
        activity.btnCenterRew.setOnClickListener(v -> {
            showOsd();
            if (activity.isLive) {
                activity.zappingController.zapPreviousChannel();
            } else {
                activity.remoteController.seekRelative(-10000);
            }
        });
        activity.btnCenterRew.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) activity.btnCenterRew.getBackground();
            if (hasFocus) {
                d.setColor(Color.parseColor("#CC0284C7"));
                d.setStroke(dp(2), Color.WHITE);
                activity.btnCenterRew.setScaleX(1.08f);
                activity.btnCenterRew.setScaleY(1.08f);
            } else {
                d.setColor(Color.parseColor("#141E293B"));
                d.setStroke(dp(1), Color.parseColor("#22334155"));
                activity.btnCenterRew.setScaleX(1.0f);
                activity.btnCenterRew.setScaleY(1.0f);
            }
        });
        activity.centerControlsCard.addView(activity.btnCenterRew);

        // Center Play / Pause button (large prominent circle)
        activity.btnCenterPlayPause = new TextView(activity);
        activity.btnCenterPlayPause.setText(activity.player != null && activity.player.isPlaying() ? "⏸" : "▶");
        activity.btnCenterPlayPause.setContentDescription(activity.getString(R.string.desc_btn_play_pause));
        activity.btnCenterPlayPause.setTextColor(Color.WHITE);
        activity.btnCenterPlayPause.setTextSize(28f);
        activity.btnCenterPlayPause.setTypeface(Typeface.DEFAULT_BOLD);
        activity.btnCenterPlayPause.setGravity(Gravity.CENTER);
        activity.btnCenterPlayPause.setFocusable(true);
        activity.btnCenterPlayPause.setFocusableInTouchMode(true);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(dp(70), dp(70));
        playLp.setMarginStart(dp(16));
        playLp.setMarginEnd(dp(16));
        activity.btnCenterPlayPause.setLayoutParams(playLp);

        GradientDrawable centerPlayBg = new GradientDrawable();
        centerPlayBg.setColor(Color.parseColor("#660284C7"));
        centerPlayBg.setCornerRadius(dp(35));
        centerPlayBg.setStroke(dp(2), Color.parseColor("#38BDF8"));
        activity.btnCenterPlayPause.setBackground(centerPlayBg);
        activity.btnCenterPlayPause.setOnClickListener(v -> activity.remoteController.togglePlayPause());
        activity.btnCenterPlayPause.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) activity.btnCenterPlayPause.getBackground();
            if (hasFocus) {
                d.setColor(Color.parseColor("#CC0284C7"));
                d.setStroke(dp(3), Color.WHITE);
                activity.btnCenterPlayPause.setScaleX(1.12f);
                activity.btnCenterPlayPause.setScaleY(1.12f);
            } else {
                d.setColor(Color.parseColor("#660284C7"));
                d.setStroke(dp(2), Color.parseColor("#38BDF8"));
                activity.btnCenterPlayPause.setScaleX(1.0f);
                activity.btnCenterPlayPause.setScaleY(1.0f);
            }
        });
        activity.centerControlsCard.addView(activity.btnCenterPlayPause);

        // Center Forward button
        activity.btnCenterFwd = new TextView(activity);
        activity.btnCenterFwd.setText(activity.getString(activity.isLive ? R.string.player_next_channel : R.string.player_forward_10s));
        activity.btnCenterFwd.setContentDescription(activity.getString(R.string.desc_btn_forward));
        activity.btnCenterFwd.setTextColor(Color.WHITE);
        activity.btnCenterFwd.setTextSize(13f);
        activity.btnCenterFwd.setTypeface(Typeface.DEFAULT_BOLD);
        activity.btnCenterFwd.setGravity(Gravity.CENTER);
        activity.btnCenterFwd.setPadding(dp(16), dp(12), dp(16), dp(12));
        activity.btnCenterFwd.setFocusable(true);
        activity.btnCenterFwd.setFocusableInTouchMode(true);
        GradientDrawable fwdBg = new GradientDrawable();
        fwdBg.setColor(Color.parseColor("#141E293B"));
        fwdBg.setCornerRadius(dp(24));
        fwdBg.setStroke(dp(1), Color.parseColor("#22334155"));
        activity.btnCenterFwd.setBackground(fwdBg);
        activity.btnCenterFwd.setOnClickListener(v -> {
            showOsd();
            if (activity.isLive) {
                activity.zappingController.zapNextChannel();
            } else {
                activity.remoteController.seekRelative(10000);
            }
        });
        activity.btnCenterFwd.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) activity.btnCenterFwd.getBackground();
            if (hasFocus) {
                d.setColor(Color.parseColor("#CC0284C7"));
                d.setStroke(dp(2), Color.WHITE);
                activity.btnCenterFwd.setScaleX(1.08f);
                activity.btnCenterFwd.setScaleY(1.08f);
            } else {
                d.setColor(Color.parseColor("#141E293B"));
                d.setStroke(dp(1), Color.parseColor("#22334155"));
                activity.btnCenterFwd.setScaleX(1.0f);
                activity.btnCenterFwd.setScaleY(1.0f);
            }
        });
        activity.centerControlsCard.addView(activity.btnCenterFwd);

        activity.btnCenterPlayPause.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (activity.btnCenterRew != null) {
                        activity.btnCenterRew.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (activity.btnCenterFwd != null) {
                        activity.btnCenterFwd.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (!activity.isLive && activity.timeSeekBar != null) {
                        activity.timeSeekBar.requestFocus();
                        return true;
                    } else if (activity.btnAudioTrack != null) {
                        activity.btnAudioTrack.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (activity.btnExit != null) {
                        activity.btnExit.requestFocus();
                        return true;
                    }
                }
            }
            return false;
        });

        FrameLayout.LayoutParams centerParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        if (!activity.isLive) {
            // For VOD/Series/Replay: position playback controls lower down to leave center of film clear
            centerParams.topMargin = dp(115);
        }
        root.addView(activity.centerControlsCard, centerParams);

        // --- 2. BOTTOM CONTAINER (Timeline Scrubber + Options ONLY, no duplicate play/rewind buttons) ---
        activity.bottomControlsContainer = new LinearLayout(activity);
        activity.bottomControlsContainer.setOrientation(LinearLayout.VERTICAL);
        activity.bottomControlsContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        activity.bottomControlsContainer.setPadding(dp(24), dp(12), dp(24), dp(18));

        GradientDrawable bottomBg = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.parseColor("#80090D16"), Color.parseColor("#26090D16"), Color.TRANSPARENT}
        );
        activity.bottomControlsContainer.setBackground(bottomBg);

        // Row 1: Timecode Scrubber (strictly for VOD / Series / Replay)
        if (!activity.isLive) {
            activity.timeScrubberLayout = new LinearLayout(activity);
            activity.timeScrubberLayout.setOrientation(LinearLayout.HORIZONTAL);
            activity.timeScrubberLayout.setGravity(Gravity.CENTER_VERTICAL);
            activity.timeScrubberLayout.setPadding(dp(8), dp(4), dp(8), dp(6));

            activity.tvCurrentTime = new TextView(activity);
            activity.tvCurrentTime.setText("00:00:00");
            activity.tvCurrentTime.setTextColor(Color.parseColor("#38BDF8"));
            activity.tvCurrentTime.setTextSize(13f);
            activity.tvCurrentTime.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            activity.timeScrubberLayout.addView(activity.tvCurrentTime);

            activity.timeSeekBar = new SeekBar(activity);
            activity.timeSeekBar.setContentDescription(activity.getString(R.string.desc_seekbar));
            activity.timeSeekBar.setFocusable(true);
            activity.timeSeekBar.setFocusableInTouchMode(true);
            activity.timeSeekBar.setPadding(dp(14), 0, dp(14), 0);

            // Styling SeekBar: Cyan progress and slate background track
            GradientDrawable progressTrack = new GradientDrawable();
            progressTrack.setColor(Color.parseColor("#38BDF8"));
            progressTrack.setCornerRadius(dp(4));
            ClipDrawable clipProgress = new ClipDrawable(progressTrack, Gravity.START, ClipDrawable.HORIZONTAL);

            GradientDrawable bgTrack = new GradientDrawable();
            bgTrack.setColor(Color.parseColor("#334155"));
            bgTrack.setCornerRadius(dp(4));

            LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{bgTrack, clipProgress});
            layers.setId(0, android.R.id.background);
            layers.setId(1, android.R.id.progress);
            activity.timeSeekBar.setProgressDrawable(layers);

            GradientDrawable thumbNormal = new GradientDrawable();
            thumbNormal.setShape(GradientDrawable.OVAL);
            thumbNormal.setColor(Color.parseColor("#38BDF8"));
            thumbNormal.setStroke(dp(2), Color.WHITE);
            thumbNormal.setSize(dp(18), dp(18));
            activity.timeSeekBar.setThumb(thumbNormal);
            activity.timeSeekBar.setSplitTrack(false);

            activity.timeSeekBar.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable t = new GradientDrawable();
                t.setShape(GradientDrawable.OVAL);
                if (hasFocus) {
                    t.setColor(Color.parseColor("#0284C7"));
                    t.setStroke(dp(3), Color.WHITE);
                    t.setSize(dp(22), dp(22));
                } else {
                    t.setColor(Color.parseColor("#38BDF8"));
                    t.setStroke(dp(2), Color.WHITE);
                    t.setSize(dp(18), dp(18));
                }
                activity.timeSeekBar.setThumb(t);
            });

            activity.timeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        long targetMs = progress * 1000L;
                        if (activity.tvCurrentTime != null) {
                            activity.tvCurrentTime.setText(PlayerActivity.formatTimeMs(targetMs));
                        }
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    isUserSeeking = true;
                    osdHandler.removeCallbacks(hideOsdRunnable);
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    isUserSeeking = false;
                    if (activity.player != null) {
                        long target = seekBar.getProgress() * 1000L;
                        activity.player.seekTo(target);
                        if (activity.isReplayCascade) {
                            activity.errorRetryController.lastGoodReplayPos = target;
                        }
                    }
                    if (activity.player != null && activity.player.isPlaying() && PlayerActivity.pendingOsdTimeoutMs > 0) {
                        osdHandler.postDelayed(hideOsdRunnable, PlayerActivity.pendingOsdTimeoutMs);
                    }
                }
            });

            activity.timeSeekBar.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        activity.remoteController.seekRelative(-10000);
                        updateTimelineProgress();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        activity.remoteController.seekRelative(10000);
                        updateTimelineProgress();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (activity.btnCenterPlayPause != null) {
                            activity.btnCenterPlayPause.requestFocus();
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (activity.btnAudioTrack != null) {
                            activity.btnAudioTrack.requestFocus();
                            return true;
                        }
                    }
                }
                return false;
            });

            LinearLayout.LayoutParams seekParams = new LinearLayout.LayoutParams(0, dp(32), 1.0f);
            seekParams.setMarginStart(dp(10));
            seekParams.setMarginEnd(dp(10));
            activity.timeScrubberLayout.addView(activity.timeSeekBar, seekParams);

            activity.tvTotalTime = new TextView(activity);
            activity.tvTotalTime.setText("00:00:00");
            activity.tvTotalTime.setTextColor(Color.parseColor("#94A3B8"));
            activity.tvTotalTime.setTextSize(13f);
            activity.tvTotalTime.setTypeface(Typeface.MONOSPACE);
            activity.timeScrubberLayout.addView(activity.tvTotalTime);

            activity.bottomControlsContainer.addView(activity.timeScrubberLayout, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Row 2: Options ONLY (Audio, Subtitles, Aspect Ratio, Next Episode, Orientation)
        activity.bottomOptionsHsv = new HorizontalScrollView(activity);
        activity.bottomOptionsHsv.setHorizontalScrollBarEnabled(false);
        activity.bottomOptionsHsv.setFillViewport(true);

        activity.bottomOptions = new LinearLayout(activity);
        activity.bottomOptions.setOrientation(LinearLayout.HORIZONTAL);
        activity.bottomOptions.setGravity(Gravity.CENTER);
        activity.bottomOptions.setPadding(dp(8), dp(4), dp(8), dp(4));

        activity.btnAudioTrack = createOsdButton(activity.getString(R.string.player_btn_audio), v -> activity.trackController.showAudioTrackDialog());
        activity.btnAudioTrack.setContentDescription(activity.getString(R.string.desc_btn_audio));
        activity.btnAudioTrack.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (!activity.isLive && activity.timeSeekBar != null) {
                    activity.timeSeekBar.requestFocus();
                    return true;
                } else if (activity.btnCenterPlayPause != null) {
                    activity.btnCenterPlayPause.requestFocus();
                    return true;
                }
            }
            return false;
        });
        activity.bottomOptions.addView(activity.btnAudioTrack);

        activity.btnSubtitles = createOsdButton(activity.getString(R.string.player_btn_subtitles), v -> activity.trackController.showSubtitlesDialog());
        activity.btnSubtitles.setContentDescription(activity.getString(R.string.desc_btn_subtitles));
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.setMarginStart(dp(12));
        activity.btnSubtitles.setLayoutParams(subParams);
        activity.btnSubtitles.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (!activity.isLive && activity.timeSeekBar != null) {
                    activity.timeSeekBar.requestFocus();
                    return true;
                } else if (activity.btnCenterPlayPause != null) {
                    activity.btnCenterPlayPause.requestFocus();
                    return true;
                }
            }
            return false;
        });
        activity.bottomOptions.addView(activity.btnSubtitles);

        activity.btnAspectRatio = createOsdButton(activity.getString(R.string.player_btn_aspect), v -> activity.remoteController.toggleAspectRatio());
        activity.btnAspectRatio.setContentDescription(activity.getString(R.string.desc_btn_aspect));
        LinearLayout.LayoutParams aspParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aspParams.setMarginStart(dp(12));
        activity.btnAspectRatio.setLayoutParams(aspParams);
        activity.btnAspectRatio.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (!activity.isLive && activity.timeSeekBar != null) {
                    activity.timeSeekBar.requestFocus();
                    return true;
                } else if (activity.btnCenterPlayPause != null) {
                    activity.btnCenterPlayPause.requestFocus();
                    return true;
                }
            }
            return false;
        });
        activity.bottomOptions.addView(activity.btnAspectRatio);

        if (!activity.isLive && PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
            activity.btnNextEpisode = createOsdButton(activity.getString(R.string.player_btn_next_episode), v -> activity.positionController.launchNextEpisode());
            LinearLayout.LayoutParams neParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            neParams.setMarginStart(dp(12));
            activity.btnNextEpisode.setLayoutParams(neParams);
            activity.bottomOptions.addView(activity.btnNextEpisode);
        }

        if (!isTv) {
            activity.btnRotate = createOsdButton(activity.getString(R.string.player_btn_rotate), v -> activity.remoteController.toggleScreenOrientation());
            activity.btnRotate.setContentDescription(activity.getString(R.string.desc_btn_rotate));
            LinearLayout.LayoutParams rotParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rotParams.setMarginStart(dp(12));
            activity.btnRotate.setLayoutParams(rotParams);
            activity.bottomOptions.addView(activity.btnRotate);
        }

        activity.bottomOptionsHsv.addView(activity.bottomOptions);
        activity.bottomControlsContainer.addView(activity.bottomOptionsHsv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(activity.bottomControlsContainer, bottomParams);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            if (activity.osdContainer != null) {
                activity.osdContainer.setPadding(dp(24) + sys.left, dp(16) + sys.top, dp(24) + sys.right, dp(16));
            }
            if (activity.bottomControlsContainer != null) {
                activity.bottomControlsContainer.setPadding(dp(24) + sys.left, dp(12), dp(24) + sys.right, dp(18) + sys.bottom);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);

        // Center Zap Feedback Pill
        activity.zapFeedbackCard = new LinearLayout(activity);
        activity.zapFeedbackCard.setOrientation(LinearLayout.VERTICAL);
        activity.zapFeedbackCard.setGravity(Gravity.CENTER);
        activity.zapFeedbackCard.setPadding(dp(26), dp(16), dp(26), dp(16));
        activity.zapFeedbackCard.setVisibility(View.GONE);

        GradientDrawable zapBg = new GradientDrawable();
        zapBg.setColor(Color.parseColor("#E6090D16"));
        zapBg.setCornerRadius(dp(20));
        zapBg.setStroke(dp(2), Color.parseColor("#38BDF8"));
        activity.zapFeedbackCard.setBackground(zapBg);

        activity.zapFeedbackTitle = new TextView(activity);
        activity.zapFeedbackTitle.setTextColor(Color.parseColor("#38BDF8"));
        activity.zapFeedbackTitle.setTextSize(14f);
        activity.zapFeedbackTitle.setTypeface(Typeface.DEFAULT_BOLD);
        activity.zapFeedbackTitle.setGravity(Gravity.CENTER);
        activity.zapFeedbackCard.addView(activity.zapFeedbackTitle);

        activity.zapFeedbackSub = new TextView(activity);
        activity.zapFeedbackSub.setTextColor(Color.WHITE);
        activity.zapFeedbackSub.setTextSize(16f);
        activity.zapFeedbackSub.setTypeface(Typeface.DEFAULT_BOLD);
        activity.zapFeedbackSub.setGravity(Gravity.CENTER);
        activity.zapFeedbackSub.setPadding(0, dp(4), 0, 0);
        activity.zapFeedbackCard.addView(activity.zapFeedbackSub);

        FrameLayout.LayoutParams zapParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(activity.zapFeedbackCard, zapParams);

        // Error message overlay
        activity.errorView = new TextView(activity);
        activity.errorView.setTextColor(Color.parseColor("#FF8A80"));
        activity.errorView.setTextSize(15f);
        activity.errorView.setGravity(Gravity.CENTER);
        activity.errorView.setBackgroundColor(Color.parseColor("#D9000000"));
        activity.errorView.setPadding(dp(24), dp(16), dp(24), dp(16));
        activity.errorView.setVisibility(View.GONE);
        activity.errorView.setOnClickListener(v -> {
            activity.errorView.setVisibility(View.GONE);
            if (activity.player != null) {
                activity.player.seekToDefaultPosition();
                activity.player.prepare();
                activity.player.play();
            }
        });
        FrameLayout.LayoutParams errParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        errParams.setMargins(dp(24), 0, dp(24), 0);
        root.addView(activity.errorView, errParams);

        // Center Buffering Spinner (Cyan glow)
        activity.loadingProgressBar = new ProgressBar(activity);
        activity.loadingProgressBar.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            activity.loadingProgressBar.setIndeterminateTintList(ColorStateList.valueOf(0xFF38BDF8));
        }
        FrameLayout.LayoutParams pbParams = new FrameLayout.LayoutParams(
                dp(56), dp(56), Gravity.CENTER);
        root.addView(activity.loadingProgressBar, pbParams);

        return root;
    }

    void updateTimelineProgress() {
        if (activity.player == null || activity.isLive || isUserSeeking || activity.timeSeekBar == null) return;
        long pos = activity.player.getCurrentPosition();
        long dur = activity.player.getDuration();
        if (dur > 0 && dur != C.TIME_UNSET) {
            activity.timeSeekBar.setMax((int) (dur / 1000));
            activity.timeSeekBar.setProgress((int) (pos / 1000));
            if (activity.tvCurrentTime != null) activity.tvCurrentTime.setText(PlayerActivity.formatTimeMs(pos));
            if (activity.tvTotalTime != null) activity.tvTotalTime.setText(PlayerActivity.formatTimeMs(dur));
        }
    }

    void updateTitle() {
        if (activity.player == null) return;
        MediaItem current = activity.player.getCurrentMediaItem();
        CharSequence title = current != null ? current.mediaMetadata.title : null;
        activity.titleView.setText(title != null ? title : "");

        int currentIdx = activity.player.getCurrentMediaItemIndex() + 1;
        int total = activity.player.getMediaItemCount();
        if (total > 0) {
            activity.indexView.setText(currentIdx + " / " + total);
        } else {
            activity.indexView.setText("");
        }
    }

    void showOsd() {
        if (activity.osdContainer == null) return;
        osdHandler.removeCallbacks(hideOsdRunnable);
        activity.osdContainer.setVisibility(View.VISIBLE);
        activity.osdContainer.animate().cancel();
        activity.osdContainer.setAlpha(1f);

        if (activity.centerControlsCard != null) {
            activity.centerControlsCard.setVisibility(View.VISIBLE);
            activity.centerControlsCard.animate().cancel();
            activity.centerControlsCard.setAlpha(1f);
            activity.centerControlsCard.setScaleX(1f);
            activity.centerControlsCard.setScaleY(1f);
        }

        if (activity.bottomControlsContainer != null) {
            activity.bottomControlsContainer.setVisibility(View.VISIBLE);
            activity.bottomControlsContainer.animate().cancel();
            activity.bottomControlsContainer.setAlpha(1f);
        }

        updatePlayPauseButtonIcon();
        updateTimelineProgress();

        // Show rich semi-transparent EPG overlay for the currently active channel (Live TV mode)
        if (activity.isLive && activity.epgOverlayCard != null) {
            int currentIdx = (activity.player != null) ? activity.player.getCurrentMediaItemIndex() : PlayerActivity.pendingIndex;
            activity.epgOverlayController.updateEpgOverlayForIndex(currentIdx);
        }

        if (PlayerActivity.pendingOsdTimeoutMs > 0 && activity.player != null && activity.player.isPlaying()) {
            osdHandler.postDelayed(hideOsdRunnable, PlayerActivity.pendingOsdTimeoutMs);
        }
    }

    void hideOsdImmediately() {
        osdHandler.removeCallbacks(hideOsdRunnable);
        if (activity.osdContainer != null) {
            activity.osdContainer.animate().cancel();
            activity.osdContainer.setAlpha(0f);
            activity.osdContainer.setVisibility(View.GONE);
        }
        if (activity.centerControlsCard != null) {
            activity.centerControlsCard.animate().cancel();
            activity.centerControlsCard.setAlpha(0f);
            activity.centerControlsCard.setVisibility(View.GONE);
        }
        if (activity.bottomControlsContainer != null) {
            activity.bottomControlsContainer.animate().cancel();
            activity.bottomControlsContainer.setAlpha(0f);
            activity.bottomControlsContainer.setVisibility(View.GONE);
        }
        if (activity.epgOverlayCard != null) {
            activity.epgOverlayCard.animate().cancel();
            activity.epgOverlayCard.setAlpha(0f);
            activity.epgOverlayCard.setVisibility(View.GONE);
        }
    }

    boolean isOsdVisible() {
        return (activity.centerControlsCard != null && activity.centerControlsCard.getVisibility() == View.VISIBLE && activity.centerControlsCard.getAlpha() > 0.3f)
                || (activity.osdContainer != null && activity.osdContainer.getVisibility() == View.VISIBLE && activity.osdContainer.getAlpha() > 0.3f)
                || (activity.bottomControlsContainer != null && activity.bottomControlsContainer.getVisibility() == View.VISIBLE && activity.bottomControlsContainer.getAlpha() > 0.3f);
    }

    boolean isControllerVisible() {
        return isOsdVisible();
    }

    void toggleOsd() {
        if (isOsdVisible()) {
            hideOsdImmediately();
        } else {
            showOsd();
            if (activity.btnCenterPlayPause != null) {
                activity.btnCenterPlayPause.requestFocus();
            }
        }
    }

    void updatePlayPauseButtonIcon() {
        if (activity.btnCenterPlayPause != null) {
            boolean playing = activity.player != null && activity.player.isPlaying();
            activity.btnCenterPlayPause.setText(playing ? "⏸" : "▶");
        }
    }

    void showZapFeedback(String title, String subtitle) {
        if (activity.zapFeedbackCard == null) return;
        zapHandler.removeCallbacks(hideZapRunnable);
        activity.zapFeedbackTitle.setText(title);
        activity.zapFeedbackSub.setText(subtitle != null ? subtitle : "");
        activity.zapFeedbackCard.setVisibility(View.VISIBLE);
        activity.zapFeedbackCard.setAlpha(1f);
        activity.zapFeedbackCard.setScaleX(1f);
        activity.zapFeedbackCard.setScaleY(1f);
        zapHandler.postDelayed(hideZapRunnable, 1800);
    }

    void onIsPlayingChanged(boolean isPlaying) {
        updatePlayPauseButtonIcon();
        if (isPlaying) {
            if (PlayerActivity.pendingOsdTimeoutMs > 0) {
                osdHandler.removeCallbacks(hideOsdRunnable);
                osdHandler.postDelayed(hideOsdRunnable, PlayerActivity.pendingOsdTimeoutMs);
            }
        } else {
            osdHandler.removeCallbacks(hideOsdRunnable);
        }
    }

    void cancelTimers() {
        osdHandler.removeCallbacks(hideOsdRunnable);
        zapHandler.removeCallbacks(hideZapRunnable);
    }
}
