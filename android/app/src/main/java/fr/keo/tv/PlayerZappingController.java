package fr.keo.tv;

import android.text.TextUtils;
import android.view.View;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.extractor.ts.TsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Contrôleur gérant le zapping Live circulaire et le préchargement silencieux (prefetch)
 * via un second ExoPlayer en arrière-plan.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerZappingController {

    private static final long PREFETCH_MAX_AGE_MS = 20000L;

    private final PlayerActivity activity;

    private ExoPlayer prefetchPlayer;
    private int prefetchTargetIdx = -1;
    private long prefetchPreparedAtMs = 0L;
    private int lastZapDirection = 1;
    private final Runnable prefetchRunnable = this::startPrefetch;

    PlayerZappingController(PlayerActivity activity) {
        this.activity = activity;
    }

    void zapNextChannel() {
        zapChannel(1);
    }

    void zapPreviousChannel() {
        zapChannel(-1);
    }

    void zapChannel(int direction) {
        if (activity.player == null || !activity.isLive || activity.isReplayCascade) return;
        int total = activity.player.getMediaItemCount();
        if (total <= 1) {
            String chName = (activity.titleView != null && !TextUtils.isEmpty(activity.titleView.getText()))
                    ? activity.titleView.getText().toString() : "";
            activity.showZapFeedback("Chaîne unique", chName.isEmpty() ? "Aucune autre chaîne" : chName);
            activity.showOsd();
            return;
        }
        lastZapDirection = direction;
        int currentIdx = activity.player.getCurrentMediaItemIndex();
        int targetIdx = PlayerActivity.computeZapTargetIndex(currentIdx, direction, total);

        boolean swapped = trySwapToPrefetched(targetIdx);
        if (!swapped) {
            releasePrefetchPlayer();
            activity.player.seekToDefaultPosition(targetIdx);
            activity.player.prepare();
            activity.player.play();
        }
        activity.updateTitle();
        activity.showOsd();
        if (activity.isLive && activity.epgOverlayCard != null) {
            activity.epgOverlayController.updateEpgOverlayForIndex(targetIdx);
        }
        String channelName = (targetIdx < PlayerActivity.pendingTitles.size()) ? PlayerActivity.pendingTitles.get(targetIdx) : "";
        activity.showZapFeedback(direction > 0 ? "▲ Chaîne suivante" : "▼ Chaîne précédente", channelName);

        // Pre-buffer the next likely channel (same direction) once the new one is on screen
        scheduleZapPrefetch(swapped ? 400 : 1200);
    }

    // ---------------------------------------------------------------------------------------------
    // Zap prefetch (live only): hidden second ExoPlayer pre-buffers the adjacent channel
    // ---------------------------------------------------------------------------------------------
    void scheduleZapPrefetch(long delayMs) {
        if (!activity.isLive || activity.isReplayCascade || activity.singleStreamMode) return;
        activity.mainHandler.removeCallbacks(prefetchRunnable);
        activity.mainHandler.postDelayed(prefetchRunnable, delayMs);
    }

    void releasePrefetchPlayer() {
        activity.mainHandler.removeCallbacks(prefetchRunnable);
        if (prefetchPlayer != null) {
            try {
                prefetchPlayer.setVolume(0f);
                prefetchPlayer.stop();
                prefetchPlayer.clearMediaItems();
                prefetchPlayer.release();
            } catch (Exception ignored) {
                // ignoré volontairement : arrêt et libération du lecteur de préchargement
            }
            prefetchPlayer = null;
        }
        prefetchTargetIdx = -1;
    }

    void startPrefetch() {
        if (activity.player == null || !activity.isLive || activity.isReplayCascade || activity.isFinishing() || activity.singleStreamMode) return;
        int total = activity.player.getMediaItemCount();
        if (total <= 1) return;
        int targetIdx = PlayerActivity.computeZapTargetIndex(activity.player.getCurrentMediaItemIndex(), lastZapDirection, total);
        if (prefetchPlayer != null && prefetchTargetIdx == targetIdx) return; // already warm

        releasePrefetchPlayer();
        try {
            DataSource.Factory httpFactory = TlsTrust.createHttpDataSourceFactory(PlayerActivity.pendingUserAgent, 6000, 8000);
            // Small buffer: we only want the connection open + first segments, not a deep buffer
            DefaultLoadControl lc = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1500, 4000, 500, 1000)
                    .build();
            DefaultExtractorsFactory preExtractorsFactory = new DefaultExtractorsFactory()
                    .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                    .setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT);
            final ExoPlayer pre = new ExoPlayer.Builder(activity)
                    .setLoadControl(lc)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(httpFactory, preExtractorsFactory)
                            .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(1)))
                    .build();

            List<MediaItem> items = new ArrayList<>();
            for (int i = 0; i < PlayerActivity.pendingUrls.size(); i++) {
                String title = i < PlayerActivity.pendingTitles.size() ? PlayerActivity.pendingTitles.get(i) : "";
                items.add(activity.errorRetryController.buildItem(PlayerActivity.pendingUrls.get(i), title));
            }
            pre.setMediaItems(items, targetIdx, C.TIME_UNSET);
            // Explicitly disable AUDIO track decoding on prefetch so it NEVER outputs sound or holds audio sinks
            pre.setTrackSelectionParameters(
                    pre.getTrackSelectionParameters()
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                            .build()
            );
            pre.setVolume(0f);
            pre.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY && pre == prefetchPlayer) {
                        prefetchPreparedAtMs = android.os.SystemClock.elapsedRealtime();
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    // Broken stream: drop it silently, the normal zap path will handle (and report) it
                    if (pre == prefetchPlayer) {
                        releasePrefetchPlayer();
                    }
                }
            });
            pre.setPlayWhenReady(false); // buffer only, never plays audio
            pre.prepare();
            prefetchPlayer = pre;
            prefetchTargetIdx = targetIdx;
            prefetchPreparedAtMs = 0L;
        } catch (Exception e) {
            releasePrefetchPlayer();
        }
    }

    /** Swaps the visible player for the already-buffered prefetch player. Returns false if not usable. */
    private boolean trySwapToPrefetched(int targetIdx) {
        if (prefetchPlayer == null || prefetchTargetIdx != targetIdx || activity.playerListener == null) return false;
        if (prefetchPlayer.getPlaybackState() != Player.STATE_READY) return false;
        long age = android.os.SystemClock.elapsedRealtime() - prefetchPreparedAtMs;
        if (prefetchPreparedAtMs == 0L || age > PREFETCH_MAX_AGE_MS) return false; // stale live data

        final ExoPlayer old = activity.player;
        final ExoPlayer next = prefetchPlayer;
        prefetchPlayer = null;
        prefetchTargetIdx = -1;
        activity.mainHandler.removeCallbacks(prefetchRunnable);

        try {
            // Mute and stop old player immediately so its audio never overlaps
            if (old != null) {
                try {
                    old.removeListener(activity.playerListener);
                    old.setVolume(0f);
                    old.stop();
                } catch (Exception ignored) {
                    // ignoré volontairement : arrêt de l'ancien lecteur lors du basculement
                }
            }
            // Re-enable audio on the promoted player
            next.setTrackSelectionParameters(
                    next.getTrackSelectionParameters()
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .build()
            );
            next.setVolume(1f);
            next.addListener(activity.playerListener);
            activity.player = next;
            activity.playerView.setPlayer(next);
            next.setPlayWhenReady(true);
            if (activity.errorView != null) activity.errorView.setVisibility(View.GONE);
            activity.trackController.applyLanguagePreferences();
            // Release the previous player immediately
            if (old != null) {
                try {
                    old.clearMediaItems();
                    old.release();
                } catch (Exception ignored) {
                    // ignoré volontairement : libération de l'ancien lecteur après basculement
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
