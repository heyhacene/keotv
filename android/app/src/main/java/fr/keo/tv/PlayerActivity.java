package fr.keo.tv;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.session.MediaSession;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.extractor.ts.TsExtractor;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Full screen native player (ExoPlayer / Media3) optimized for Android TV remote controls.
 * - Live TV: Clean screen, no transport seekbars or pause buttons covering the stream.
 * - VOD / Series: Skip intro pill (+85s) and 10s auto-next episode countdown overlay with cancel option.
 * - Per-series audio & subtitle preference persistence.
 * - Up / Down / Channel +/- arrows zap seamlessly between channels or episodes.
 * - OK / Center button toggles the sleek channel info banner.
 * - Channel info banner automatically animates in and fades out after 3.5 seconds.
 * - Back button cleanly returns to the KeoTV TV guide.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends AppCompatActivity {
    public static boolean isPlayerActivityActive = false;

    public static List<String> pendingUrls = new ArrayList<>();
    public static List<String> pendingTitles = new ArrayList<>();
    public static int pendingIndex = 0;
    public static String pendingUserAgent = "IPTVSmartersPro/3.1.5 (Linux; Android 12)";
    public static boolean pendingIsLive = true;
    public static String pendingSeriesId = null;
    public static String pendingPlaylistId = null;
    public static String pendingPreferredAudio = null;
    public static String pendingPreferredSubtitle = null;
    public static long pendingStartPositionMs = 0L;
    public static boolean pendingForceRestart = false;
    public static boolean pendingSingleStreamMode = false;
    public static String pendingCurrentProgramTitle = null;
    public static String pendingCurrentProgramDesc = null;
    public static String pendingCurrentProgramTime = null;
    public static String pendingNextProgramTitle = null;
    public static List<String> pendingEpgTitles = new ArrayList<>();
    public static List<String> pendingEpgDescs = new ArrayList<>();
    public static List<String> pendingEpgTimes = new ArrayList<>();
    public static List<String> pendingEpgNextTitles = new ArrayList<>();
    public static int pendingOsdTimeoutMs = 5000;
    public static String pendingEpgOverlayPosition = "bottom";

    public static final String PREFS_POSITIONS = "keotv_playback_positions";
    public static final String KEY_POSITIONS_JSON = "positions_json";

    ExoPlayer player;
    private MediaSession mediaSession;
    boolean singleStreamMode = false;

    // Rich EPG info overlay views
    LinearLayout epgOverlayCard;
    TextView epgNowTitle;
    TextView epgNowTime;
    TextView epgNowDesc;
    TextView epgNextTitle;

    public static class EpgItem {
        public final String title;
        public final String time;
        public final String desc;
        public final String next;
        public EpgItem(String title, String time, String desc, String next) {
            this.title = title;
            this.time = time;
            this.desc = desc;
            this.next = next;
        }
    }

    final PlayerEpgOverlayController epgOverlayController = new PlayerEpgOverlayController(this);

    Player.Listener playerListener;
    PlayerView playerView;
    LinearLayout osdContainer;
    final PlayerPositionController positionController = new PlayerPositionController(this);
    final PlayerErrorRetryController errorRetryController = new PlayerErrorRetryController(this);
    final PlayerTrackController trackController = new PlayerTrackController(this);
    final PlayerZappingController zappingController = new PlayerZappingController(this);
    final PlayerRemoteController remoteController = new PlayerRemoteController(this);
    private final PlayerOsdViews osdViews = new PlayerOsdViews(this);
    TextView badgeView;
    TextView titleView;
    TextView indexView;
    TextView errorView;
    boolean isLive = true;
    boolean isReplayCascade = false;
    String currentPlaylistId = null;

    static final int REPLAY_ACTION_FAIL = 0;
    static final int REPLAY_ACTION_RECONNECT = 1;
    static final int REPLAY_ACTION_NEXT_CANDIDATE = 2;

    static int computeZapTargetIndex(int currentIdx, int direction, int total) {
        if (total <= 1) {
            return total <= 0 ? 0 : Math.max(0, Math.min(currentIdx, total - 1));
        }
        return ((currentIdx + direction) % total + total) % total;
    }

    static long computeSeekTargetMs(long currentPosMs, long deltaMs, long durationMs) {
        long target = Math.max(0L, currentPosMs + deltaMs);
        if (durationMs > 0 && target > durationMs) {
            target = durationMs;
        }
        return target;
    }

    static long resolveInitialStartPositionMs(boolean isLive, boolean isReplayCascade, boolean forceRestart,
                                              long pendingStartPosMs, long savedPosMs) {
        if (isLive || isReplayCascade) return C.TIME_UNSET;
        if (forceRestart) return 0L;
        if (pendingStartPosMs > 15000L) return pendingStartPosMs;
        if (savedPosMs > 15000L) return savedPosMs;
        return C.TIME_UNSET;
    }

    static long resolveResumePositionMs(long posMs, long durationMs, boolean completed) {
        if (completed || posMs <= 0L) return 0L;
        if (durationMs > 0L && (posMs >= durationMs - 45000L || ((double) posMs / durationMs) >= 0.94)) {
            return 0L;
        }
        return posMs;
    }

    static boolean shouldSavePlaybackPosition(long posMs, long durationMs, boolean forceCompleted) {
        if (durationMs <= 0L || durationMs == C.TIME_UNSET) return false;
        return forceCompleted || posMs >= 15000L;
    }

    static boolean isPlaybackCompleted(long posMs, long durationMs, boolean forceCompleted) {
        return forceCompleted || (durationMs > 60000L && (posMs >= durationMs - 45000L || ((double) posMs / durationMs) >= 0.94));
    }

    static String[] resolvePreferredAudioLanguages(String audioPref) {
        if (audioPref == null || audioPref.trim().isEmpty()) return null;
        String lower = audioPref.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("vo")) {
            return new String[]{"eng", "en", "original", "und"};
        }
        if (lower.contains("vf") || lower.contains("fr")) {
            return new String[]{"fra", "fre", "fr"};
        }
        if (lower.contains("en") || lower.contains("eng")) {
            return new String[]{"eng", "en", "original", "und"};
        }
        return new String[]{lower};
    }

    static boolean isSubtitleDisabledPref(String subPref) {
        if (subPref == null) return false;
        String lower = subPref.trim().toLowerCase(Locale.ROOT);
        return lower.equals("none") || lower.equals("sans") || lower.equals("off");
    }

    static String[] resolvePreferredSubtitleLanguages(String subPref) {
        if (subPref == null || subPref.trim().isEmpty() || isSubtitleDisabledPref(subPref)) return null;
        String lower = subPref.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("fr")) {
            return new String[]{"fra", "fre", "fr"};
        }
        if (lower.contains("en")) {
            return new String[]{"eng", "en"};
        }
        return new String[]{lower};
    }

    static boolean matchesAudioTrackPref(String audioPref, String trackLang, String trackLabel) {
        if (audioPref == null || audioPref.trim().isEmpty()) return false;
        String lower = audioPref.toLowerCase(Locale.ROOT);
        String lang = trackLang != null ? trackLang.toLowerCase(Locale.ROOT) : "";
        String label = trackLabel != null ? trackLabel.toLowerCase(Locale.ROOT) : "";
        if (lower.contains("vo")) {
            return lang.contains("en") || lang.contains("eng") || "und".equals(lang)
                    || label.contains("eng") || label.contains("english") || label.contains("original");
        }
        if (lower.contains("vf") || lower.contains("fr")) {
            return lang.contains("fr") || lang.contains("fre") || lang.contains("fra")
                    || label.contains("french") || label.contains("francais") || label.contains("français");
        }
        if (lower.contains("en")) {
            return lang.contains("en") || lang.contains("eng")
                    || label.contains("eng") || label.contains("english");
        }
        return (!lang.isEmpty() && (lang.contains(lower) || lower.contains(lang)))
                || (!label.isEmpty() && (label.contains(lower) || lower.contains(label)));
    }

    static boolean matchesSubtitleTrackPref(String subPref, String trackLang, String trackLabel) {
        if (subPref == null || subPref.trim().isEmpty() || isSubtitleDisabledPref(subPref)) return false;
        String lower = subPref.toLowerCase(Locale.ROOT);
        String lang = trackLang != null ? trackLang.toLowerCase(Locale.ROOT) : "";
        String label = trackLabel != null ? trackLabel.toLowerCase(Locale.ROOT) : "";
        boolean matches = (!lang.isEmpty() && (lang.contains(lower) || lower.contains(lang)))
                || (!label.isEmpty() && (label.contains(lower) || lower.contains(label)));
        if (lower.contains("fr")
                && (lang.contains("fr") || lang.contains("fra") || lang.contains("fre") || label.contains("french") || label.contains("francais"))) {
            matches = true;
        } else if (lower.contains("en")
                && (lang.contains("en") || lang.contains("eng") || label.contains("english"))) {
            matches = true;
        }
        return matches;
    }

    static String inferMimeType(String url, boolean isReplayCascade) {
        if (url == null) return null;
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (lower.contains(".mpd")) return MimeTypes.APPLICATION_MPD;
        if (!isReplayCascade && (lower.endsWith(".ts") || lower.contains(".ts?"))) {
            return MimeTypes.VIDEO_MP2T;
        }
        return null;
    }

    static String computeStreamExtensionFallbackUrl(String uri) {
        if (uri == null) return null;
        if (uri.endsWith(".m3u8")) {
            return uri.substring(0, uri.length() - 5) + ".ts";
        }
        if (uri.endsWith(".ts")) {
            return uri.substring(0, uri.length() - 3) + ".m3u8";
        }
        return null;
    }

    static long computeReplayReconnectPosMs(long posMs) {
        return Math.max(0L, posMs - 2000L);
    }

    static int decideReplayErrorAction(boolean playbackEstablished, long lastGoodPosMs, int midStreamRetries,
                                       int currentIndex, int mediaItemCount) {
        if (playbackEstablished && lastGoodPosMs > 3000L && midStreamRetries < 4) {
            return REPLAY_ACTION_RECONNECT;
        }
        if (currentIndex < mediaItemCount - 1) {
            return REPLAY_ACTION_NEXT_CANDIDATE;
        }
        return REPLAY_ACTION_FAIL;
    }

    static int decideReplayEndedAction(boolean playbackEstablished, long posMs, long durMs, int prematureEndRetries,
                                       int currentIndex, int mediaItemCount) {
        if ((!playbackEstablished || posMs < 3000L) && currentIndex < mediaItemCount - 1) {
            return REPLAY_ACTION_NEXT_CANDIDATE;
        }
        if (durMs > 60000L && posMs >= 3000L && posMs < (durMs - 45000L) && prematureEndRetries < 4) {
            return REPLAY_ACTION_RECONNECT;
        }
        return REPLAY_ACTION_FAIL;
    }

    static String formatHttpErrorDetails(int responseCode) {
        String details = "HTTP " + responseCode;
        if (responseCode == 401 || responseCode == 403) {
            details += " (accès refusé par le serveur : abonnement expiré ou nombre de connexions atteint)";
        } else if (responseCode == 404) {
            details += " (flux ou archive replay introuvable sur le serveur)";
        } else if (responseCode == 884 || responseCode == 509 || responseCode == 429) {
            details += " (trop de connexions simultanées)";
        }
        return details;
    }

    static long parseEpgTimestampSec(String rawTs, String dateStr) {
        try {
            if (rawTs != null && !rawTs.isEmpty()) {
                long val = Long.parseLong(rawTs.trim());
                return val > 10000000000L ? (val / 1000L) : val;
            }
            if (dateStr != null && !dateStr.isEmpty()) {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                Date d = sdf.parse(dateStr.trim());
                if (d != null) return d.getTime() / 1000L;
            }
        } catch (Exception ignored) {
            // ignoré volontairement : format d'horodatage EPG facultatif invalide
        }
        return 0L;
    }

    public static String getReplayUrlType(String url) {
        if (url == null) return "unknown";
        String pathOnly = url.replaceFirst("^https?://[^/]+", "");
        if (pathOnly.contains("/streaming/timeshift.php")) return "streaming_php";
        if (pathOnly.contains("/timeshift.php")) return "root_php";
        if (pathOnly.contains("?utc=") || pathOnly.contains("&utc=")) return "flussonic";
        if (pathOnly.matches(".*/timeshift/.*/\\d{9,11}/.*\\.m3u8.*")) return "epoch_m3u8";
        if (pathOnly.matches(".*/timeshift/.*/\\d{9,11}/.*\\.ts.*")) return "epoch_ts";
        if (pathOnly.contains(".m3u8")) return "timeshift_m3u8";
        if (pathOnly.matches(".*/timeshift/.*/\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{2}/.*")) return "timeshift_ts_dash";
        return "timeshift_ts";
    }

    static boolean isReplayHijackedByLiveStream(String url, boolean isMediaItemLive, boolean isMediaItemDynamic) {
        if (isMediaItemLive) {
            return true;
        }
        return "flussonic".equals(getReplayUrlType(url)) && isMediaItemDynamic;
    }

    static boolean shouldPersistWorkingReplayType(String replayType) {
        return replayType != null && !replayType.isEmpty() && !"flussonic".equals(replayType);
    }

    // Skip intro & Next episode overlays
    TextView skipIntroBtn;
    LinearLayout nextEpisodeCard;
    TextView nextCountdownText;
    TextView nextEpisodeTitleText;
    TextView btnPlayNextNow;
    TextView btnCancelNext;

    TextView btnExit;

    // Center Controls (Play/Pause, Rewind, Forward in middle of screen)
    LinearLayout centerControlsCard;
    TextView btnCenterRew;
    TextView btnCenterPlayPause;
    TextView btnCenterFwd;

    // Bottom Container: Timecode scrubber row + options row below it
    LinearLayout bottomControlsContainer;
    LinearLayout timeScrubberLayout;
    TextView tvCurrentTime;
    SeekBar timeSeekBar;
    TextView tvTotalTime;

    // Bottom Options Bar (Options ONLY: Audio, Subtitles, Format, etc. - no duplicate transport buttons)
    HorizontalScrollView bottomOptionsHsv;
    LinearLayout bottomOptions;
    TextView btnAudioTrack;
    TextView btnSubtitles;
    TextView btnAspectRatio;
    TextView btnNextEpisode;
    TextView btnRotate;

    // Center Feedback Toast Card for Zapping & Options
    LinearLayout zapFeedbackCard;
    TextView zapFeedbackTitle;
    TextView zapFeedbackSub;

    ProgressBar loadingProgressBar;

    final Handler mainHandler = new Handler(Looper.getMainLooper());

    void updateTimelineProgress() {
        osdViews.updateTimelineProgress();
    }

    int dp(int value) {
        return osdViews.dp(value);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TlsTrust.init(getApplicationContext());
        isPlayerActivityActive = true;
        try {
            // Durée d'affichage des informations (réglable dans Paramètres > Lecteur vidéo) ; 0 = toujours affichées
            String osdPref = getSharedPreferences("keotv_player_prefs", Context.MODE_PRIVATE).getString("osd_timeout_sec", "5000");
            pendingOsdTimeoutMs = Math.max(0, Integer.parseInt(osdPref.trim()));
        } catch (Exception e) {
            pendingOsdTimeoutMs = 5000;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();
        isLive = pendingIsLive;
        singleStreamMode = pendingSingleStreamMode;
        currentPlaylistId = pendingPlaylistId;

        // Auto orientation: Landscape on TV, Sensor-based on Mobile/Tablet
        UiModeManager uiModeManager = (UiModeManager) getSystemService(UI_MODE_SERVICE);
        boolean isTv = (uiModeManager != null && uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION);
        if (isTv) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        }

        setContentView(osdViews.buildRootView(isTv));

        remoteController.initGestureDetector();

        // Detect if this is a Replay / Catchup multi-format fallback cascade
        isReplayCascade = !isLive && (pendingSeriesId == null || pendingSeriesId.isEmpty())
                && !pendingTitles.isEmpty() && pendingTitles.get(0) != null
                && pendingTitles.get(0).startsWith("[Replay]");

        if (isReplayCascade) {
            errorRetryController.initForReplay();
        }

        DataSource.Factory httpFactory = TlsTrust.createHttpDataSourceFactory(
                pendingUserAgent,
                isReplayCascade ? 6000 : 8000,
                isReplayCascade ? 10000 : 10000);

        int minBufferMs = isReplayCascade ? 20000 : 2500;
        int maxBufferMs = isReplayCascade ? 60000 : 15000;
        int bufferForPlaybackMs = isReplayCascade ? 800 : 500;
        int bufferForPlaybackAfterRebufferMs = isReplayCascade ? 2500 : 1200;

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                        minBufferMs,
                        maxBufferMs,
                        bufferForPlaybackMs,
                        bufferForPlaybackAfterRebufferMs
                )
                .build();

        DefaultExtractorsFactory extractorsFactory = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                .setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT);

        DefaultMediaSourceFactory mediaSourceFactory = new DefaultMediaSourceFactory(httpFactory, extractorsFactory)
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(isReplayCascade ? 0 : 3));

        player = new ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(mediaSourceFactory)
                .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        playerView.setPlayer(player);
        if (mediaSession != null) {
            try { mediaSession.release(); } catch (Exception ignored) {
                // ignoré volontairement : libération de l'ancienne session média
            }
            mediaSession = null;
        }
        try {
            mediaSession = new MediaSession.Builder(this, player)
                    .setId("keotv_session_" + System.currentTimeMillis())
                    .build();
        } catch (Exception e) {
            LogSafe.w("KeoTV/PlayerActivity", "Échec création MediaSession", e);
        }

        List<MediaItem> items = new ArrayList<>();
        List<String> validUrls = new ArrayList<>();
        List<String> validTitles = new ArrayList<>();
        int mappedStart = 0;
        for (int i = 0; i < pendingUrls.size(); i++) {
            String u = pendingUrls.get(i);
            if (u == null || u.trim().isEmpty()) continue;
            String title = i < pendingTitles.size() && pendingTitles.get(i) != null ? pendingTitles.get(i) : "";
            if (i == pendingIndex) {
                mappedStart = items.size();
            }
            validUrls.add(u);
            validTitles.add(title);
            items.add(errorRetryController.buildItem(u, title));
        }
        pendingUrls = validUrls;
        pendingTitles = validTitles;
        if (items.isEmpty()) {
            android.widget.Toast.makeText(this, "Flux indisponible", android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        int start = Math.max(0, Math.min(mappedStart, items.size() - 1));
        pendingIndex = start;
        String startUrl = pendingUrls.get(start);

        // Determine start/resume position for VOD Movies and Series Episodes (never for Live TV or Replay)
        long savedPos = (!isLive && !isReplayCascade && !startUrl.isEmpty()
                && !pendingForceRestart && pendingStartPositionMs <= 15000L)
                ? positionController.getSavedPositionForUrl(startUrl) : 0L;
        if (!isLive && !isReplayCascade && !startUrl.isEmpty() && pendingForceRestart) {
            positionController.clearSavedPositionForUrl(startUrl);
        }
        long startPosMs = !startUrl.isEmpty()
                ? resolveInitialStartPositionMs(isLive, isReplayCascade, pendingForceRestart, pendingStartPositionMs, savedPos)
                : C.TIME_UNSET;
        // Reset static hand-over flags so subsequent transitions don't reuse them
        pendingStartPositionMs = 0L;
        pendingForceRestart = false;

        player.setMediaItems(items, start, startPosMs);
        if (startPosMs > 15000L && badgeView != null) {
            badgeView.setText(getString(R.string.player_resumed_at, formatTimeMs(startPosMs)));
        }

        playerListener = new Player.Listener() {
            @Override
            public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                errorRetryController.resetForMediaItemTransition();
                positionController.resetForMediaItemTransition();

                if (badgeView != null && !isLive && !isReplayCascade) {
                    badgeView.setText(getString(pendingSeriesId != null && !pendingSeriesId.isEmpty() ? R.string.badge_series : R.string.badge_vod));
                }

                // When auto-advancing or switching to another episode in a series, check if it has a saved resume position
                if (!isLive && !isReplayCascade && player != null && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    int idx = player.getCurrentMediaItemIndex();
                    if (idx >= 0 && idx < pendingUrls.size()) {
                        String epUrl = pendingUrls.get(idx);
                        long savedEpPos = positionController.getSavedPositionForUrl(epUrl);
                        if (savedEpPos > 15000L && player.getCurrentPosition() < 5000L) {
                            player.seekTo(savedEpPos);
                            if (badgeView != null) {
                                badgeView.setText(getString(R.string.player_resumed_at, formatTimeMs(savedEpPos)));
                            }
                        }
                    }
                }

                updateTitle();
                showOsd();
                errorView.setVisibility(View.GONE);
                trackController.applyLanguagePreferences();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                osdViews.onIsPlayingChanged(isPlaying);
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) {
                    if (loadingProgressBar != null) loadingProgressBar.setVisibility(View.VISIBLE);
                } else if (playbackState == Player.STATE_READY) {
                    if (loadingProgressBar != null) loadingProgressBar.setVisibility(View.GONE);
                    errorView.setVisibility(View.GONE);
                    errorRetryController.handleReplayReady();
                } else if (playbackState == Player.STATE_ENDED) {
                    if (loadingProgressBar != null) loadingProgressBar.setVisibility(View.GONE);
                    if (errorRetryController.handleReplayEnded()) {
                        return;
                    }
                    // Mark current item as completed (100%)
                    positionController.saveCurrentPlaybackPosition(true);
                    // Auto-advance to next episode strictly for Series
                    if (!isLive && !isReplayCascade && pendingSeriesId != null && !pendingSeriesId.isEmpty() && player != null && player.hasNextMediaItem() && !positionController.nextEpisodeDismissed) {
                        positionController.launchNextEpisode();
                    }
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (loadingProgressBar != null) loadingProgressBar.setVisibility(View.GONE);
                errorRetryController.handlePlayerError(error);
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                trackController.updateTrackButtonLabels(tracks);
                trackController.applyExactTrackOverridesIfSaved(tracks);
            }
        };
        player.addListener(playerListener);

        player.prepare();
        player.setPlayWhenReady(true);
        zappingController.scheduleZapPrefetch(1500);
        trackController.applyLanguagePreferences();
        updateTitle();
        showOsd();

        if (!isLive) {
            mainHandler.post(positionController.progressRunnable);
        }
    }

    static String formatTimeMs(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;
        if (hours > 0) {
            return String.format(Locale.US, "%dh %02dmin", hours, minutes);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    void updateTitle() {
        osdViews.updateTitle();
    }

    void showOsd() {
        osdViews.showOsd();
    }

    void hideOsdImmediately() {
        osdViews.hideOsdImmediately();
    }

    boolean isOsdVisible() {
        return osdViews.isOsdVisible();
    }

    boolean isControllerVisible() {
        return osdViews.isControllerVisible();
    }

    void toggleOsd() {
        osdViews.toggleOsd();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (remoteController.handleKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (remoteController.onTouchEvent(event)) {
            return true;
        }
        return super.onTouchEvent(event);
    }

    void updatePlayPauseButtonIcon() {
        osdViews.updatePlayPauseButtonIcon();
    }

    void showZapFeedback(String title, String subtitle) {
        osdViews.showZapFeedback(title, subtitle);
    }

    @Override
    protected void onStop() {
        positionController.saveCurrentPlaybackPosition(false);
        super.onStop();
        mainHandler.removeCallbacks(positionController.progressRunnable);
        positionController.stopCountdown();
        zappingController.releasePrefetchPlayer();
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        positionController.saveCurrentPlaybackPosition(false);
        isPlayerActivityActive = false;
        super.onDestroy();
        mainHandler.removeCallbacks(positionController.progressRunnable);
        positionController.stopCountdown();
        osdViews.cancelTimers();
        zappingController.releasePrefetchPlayer();
        epgOverlayController.shutdown();
        if (mediaSession != null) {
            try {
                mediaSession.release();
            } catch (Exception ignored) {
                // ignoré volontairement : libération MediaSession à la fermeture
            }
            mediaSession = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
