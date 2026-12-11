package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.HttpDataSource;

import java.util.HashSet;
import java.util.Set;

/**
 * Contrôleur gérant la construction des MediaItem, le repli .m3u8/.ts,
 * la cascade de sources Replay et les reprises après erreur réseau.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerErrorRetryController {

    private final PlayerActivity activity;

    final Set<Integer> triedTsFallback = new HashSet<>();
    boolean replayPlaybackEstablished = false;
    long lastGoodReplayPos = 0L;
    int replayMidStreamRetries = 0;
    int replayPrematureEndRetries = 0;

    PlayerErrorRetryController(PlayerActivity activity) {
        this.activity = activity;
    }

    void initForReplay() {
        replayPlaybackEstablished = false;
        lastGoodReplayPos = 0L;
        replayMidStreamRetries = 0;
        replayPrematureEndRetries = 0;
        if (activity.badgeView != null) {
            activity.badgeView.setText(activity.getString(R.string.badge_replay));
        }
    }

    void resetForMediaItemTransition() {
        if (activity.isReplayCascade) {
            replayPlaybackEstablished = false;
            lastGoodReplayPos = 0L;
            replayMidStreamRetries = 0;
        }
    }

    void handleReplayReady() {
        if (!activity.isReplayCascade || activity.player == null) return;
        int curIdx = activity.player.getCurrentMediaItemIndex();
        String winUrl = (curIdx >= 0 && curIdx < PlayerActivity.pendingUrls.size()) ? PlayerActivity.pendingUrls.get(curIdx) : "";
        boolean isLiveItem = activity.player.isCurrentMediaItemLive();
        boolean isDynamicItem = activity.player.isCurrentMediaItemDynamic();

        if (PlayerActivity.isReplayHijackedByLiveStream(winUrl, isLiveItem, isDynamicItem)) {
            LogSafe.w("KeoTV/PlayerErrorRetry", "Candidat Replay rejeté (flux direct renvoyé) : type=" + PlayerActivity.getReplayUrlType(winUrl));
            replayPlaybackEstablished = false;
            lastGoodReplayPos = 0L;
            replayMidStreamRetries = 0;
            int count = activity.player.getMediaItemCount();
            if (curIdx >= 0 && curIdx < count - 1) {
                activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_connecting, curIdx + 2, count));
                activity.player.seekToDefaultPosition(curIdx + 1);
                activity.player.prepare();
                activity.player.play();
            } else {
                activity.player.stop();
                if (activity.errorView != null) {
                    activity.errorView.setText(activity.getString(R.string.player_err_title) + "\n" + activity.getString(R.string.replay_live_fallback_error));
                    activity.errorView.setVisibility(View.VISIBLE);
                }
            }
            return;
        }

        replayPlaybackEstablished = true;
        replayMidStreamRetries = 0;
        replayPrematureEndRetries = 0;
        if (!winUrl.isEmpty()) {
            String winType = PlayerActivity.getReplayUrlType(winUrl);
            if (PlayerActivity.shouldPersistWorkingReplayType(winType)) {
                SharedPreferences.Editor re = activity.getSharedPreferences("keotv_player", Context.MODE_PRIVATE).edit();
                re.putString("working_replay_type", winType);
                if (activity.currentPlaylistId != null && !activity.currentPlaylistId.isEmpty()) {
                    re.putString("working_replay_type_" + activity.currentPlaylistId, winType);
                }
                re.apply();
            }
        }
    }

    boolean handleReplayEnded() {
        if (!activity.isReplayCascade) return false;
        long pos = activity.player != null ? activity.player.getCurrentPosition() : 0L;
        long dur = activity.player != null ? activity.player.getDuration() : 0L;
        int curIdx = activity.player != null ? activity.player.getCurrentMediaItemIndex() : 0;
        int endedAction = PlayerActivity.decideReplayEndedAction(
                replayPlaybackEstablished, pos, dur, replayPrematureEndRetries, curIdx, activity.player != null ? activity.player.getMediaItemCount() : 0);
        if (endedAction == PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE && activity.player != null) {
            replayPlaybackEstablished = false;
            lastGoodReplayPos = 0L;
            replayMidStreamRetries = 0;
            activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_connecting, curIdx + 2, activity.player.getMediaItemCount()));
            activity.player.seekToDefaultPosition(curIdx + 1);
            activity.player.prepare();
            activity.player.play();
            return true;
        }
        if (endedAction == PlayerActivity.REPLAY_ACTION_RECONNECT && activity.player != null) {
            replayPrematureEndRetries++;
            activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_reconnecting));
            long resumePos = PlayerActivity.computeReplayReconnectPosMs(pos);
            activity.player.seekTo(curIdx, resumePos);
            activity.player.prepare();
            activity.player.play();
            return true;
        }
        activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_ended));
        return true;
    }

    MediaItem buildItem(String url, String title) {
        MediaItem.Builder builder = new MediaItem.Builder()
                .setUri(url)
                .setMediaMetadata(new androidx.media3.common.MediaMetadata.Builder().setTitle(title).build());
        String mimeType = PlayerActivity.inferMimeType(url, activity.isReplayCascade);
        if (mimeType != null) {
            builder.setMimeType(mimeType);
        }
        return builder.build();
    }

    void handlePlayerError(PlaybackException error) {
        int index = activity.player.getCurrentMediaItemIndex();
        MediaItem current = activity.player.getCurrentMediaItem();

        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            activity.player.seekToDefaultPosition();
            activity.player.prepare();
            return;
        }

        // 1. If this is a Replay / Catchup stream (!isLive and multiple fallback URLs were provided)
        if (activity.isReplayCascade) {
            int replayAction = PlayerActivity.decideReplayErrorAction(
                    replayPlaybackEstablished, lastGoodReplayPos, replayMidStreamRetries, index, activity.player.getMediaItemCount());
            if (replayAction == PlayerActivity.REPLAY_ACTION_RECONNECT) {
                replayMidStreamRetries++;
                activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_reconnecting_retry, replayMidStreamRetries));
                long resumePos = PlayerActivity.computeReplayReconnectPosMs(lastGoodReplayPos);
                activity.player.seekTo(index, resumePos);
                activity.player.prepare();
                activity.player.play();
                return;
            }
            if (replayAction == PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE) {
                replayPlaybackEstablished = false;
                lastGoodReplayPos = 0L;
                replayMidStreamRetries = 0;
                activity.showZapFeedback(activity.getString(R.string.replay_short_label), activity.getString(R.string.replay_connecting, index + 2, activity.player.getMediaItemCount()));
                activity.player.seekToDefaultPosition(index + 1);
                activity.player.prepare();
                activity.player.play();
                return;
            }
        }

        // 2. Many Xtream panels only serve live streams as raw MPEG-TS: retry with .ts (or .m3u8)
        if (current != null && current.localConfiguration != null) {
            String uri = current.localConfiguration.uri.toString();
            String fallbackUri = PlayerActivity.computeStreamExtensionFallbackUrl(uri);
            if (fallbackUri != null && !triedTsFallback.contains(index)) {
                triedTsFallback.add(index);
                MediaItem replacement = new MediaItem.Builder()
                        .setUri(fallbackUri)
                        .setMediaMetadata(current.mediaMetadata)
                        .build();
                activity.player.replaceMediaItem(index, replacement);
                activity.player.prepare();
                activity.player.play();
                return;
            }
        }

        String details = error.getErrorCodeName();
        Throwable cause = error.getCause();
        if (cause instanceof HttpDataSource.InvalidResponseCodeException) {
            details = PlayerActivity.formatHttpErrorDetails(((HttpDataSource.InvalidResponseCodeException) cause).responseCode);
        } else if (cause != null && cause.getMessage() != null) {
            details += " - " + LogSafe.redact(cause.getMessage());
        }
        activity.errorView.setText(activity.getString(R.string.player_err_title) + "\n" + details + "\n\n" + activity.getString(R.string.player_err_retry_hint));
        activity.errorView.setVisibility(View.VISIBLE);
    }
}
