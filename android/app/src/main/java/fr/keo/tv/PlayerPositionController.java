package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

/**
 * Contrôleur gérant la reprise de lecture VOD/Séries, le bouton « Passer l'intro »
 * et le compte à rebours automatique vers l'épisode suivant.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerPositionController {

    private final PlayerActivity activity;

    boolean introSkippedForCurrent = false;
    boolean introAutoHiddenForCurrent = false;
    long introShownAtMs = 0L;
    boolean nextEpisodeDismissed = false;
    int nextEpisodeCountdownSeconds = 10;
    boolean isCountdownActive = false;
    long lastSavedPositionAtMs = 0L;

    final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            if (activity.player != null && !activity.isLive) {
                if (activity.isReplayCascade) {
                    long p = activity.player.getCurrentPosition();
                    if (p > 0) {
                        activity.errorRetryController.lastGoodReplayPos = p;
                    }
                }
                checkPlaybackProgress();
                activity.updateTimelineProgress();
            }
            activity.mainHandler.postDelayed(this, 1000);
        }
    };

    private final Runnable countdownTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isCountdownActive || activity.player == null) return;
            nextEpisodeCountdownSeconds--;
            if (activity.nextCountdownText != null) {
                activity.nextCountdownText.setText("ÉPISODE SUIVANT DANS " + nextEpisodeCountdownSeconds + "s...");
            }
            if (nextEpisodeCountdownSeconds <= 0) {
                launchNextEpisode();
            } else {
                activity.mainHandler.postDelayed(this, 1000);
            }
        }
    };

    PlayerPositionController(PlayerActivity activity) {
        this.activity = activity;
    }

    void resetForMediaItemTransition() {
        introSkippedForCurrent = false;
        introAutoHiddenForCurrent = false;
        introShownAtMs = 0L;
        nextEpisodeDismissed = false;
        stopCountdown();
        if (activity.nextEpisodeCard != null) activity.nextEpisodeCard.setVisibility(View.GONE);
        if (activity.skipIntroBtn != null) activity.skipIntroBtn.setVisibility(View.GONE);
    }

    long getSavedPositionForUrl(String url) {
        if (url == null || url.isEmpty()) return 0L;
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            org.json.JSONObject item = root.optJSONObject(url);
            if (item != null) {
                long pos = item.optLong("positionMs", 0L);
                long dur = item.optLong("durationMs", 0L);
                boolean completed = item.optBoolean("completed", false);
                return PlayerActivity.resolveResumePositionMs(pos, dur, completed);
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/PlayerActivity", "Échec lecture position VOD enregistrée", e);
        }
        return 0L;
    }

    void clearSavedPositionForUrl(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            if (root.has(url)) {
                root.remove(url);
                prefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, root.toString()).apply();
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/PlayerActivity", "Échec suppression position VOD enregistrée", e);
        }
    }

    void saveCurrentPlaybackPosition(boolean forceCompleted) {
        if (activity.player == null || activity.isLive || activity.isReplayCascade) return;
        try {
            int idx = activity.player.getCurrentMediaItemIndex();
            if (idx < 0 || idx >= PlayerActivity.pendingUrls.size()) return;
            String url = PlayerActivity.pendingUrls.get(idx);
            if (url == null || url.isEmpty()) return;

            long pos = activity.player.getCurrentPosition();
            long dur = activity.player.getDuration();
            if (!PlayerActivity.shouldSavePlaybackPosition(pos, dur, forceCompleted)) return;

            boolean isCompleted = PlayerActivity.isPlaybackCompleted(pos, dur, forceCompleted);
            String title = (idx < PlayerActivity.pendingTitles.size()) ? PlayerActivity.pendingTitles.get(idx) : "";
            long now = System.currentTimeMillis();

            SharedPreferences prefs = activity.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);

            org.json.JSONObject entry = new org.json.JSONObject();
            entry.put("url", url);
            entry.put("title", title);
            entry.put("positionMs", isCompleted ? dur : pos);
            entry.put("durationMs", dur);
            entry.put("completed", isCompleted);
            entry.put("updatedAt", now);
            if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
                entry.put("seriesId", PlayerActivity.pendingSeriesId);
                entry.put("episodeIndex", idx);
            }
            root.put(url, entry);

            // Also store the last watched episode summary under "series_<seriesId>" for instant lookup in SeriesDetailModal
            if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
                org.json.JSONObject seriesEntry = new org.json.JSONObject();
                seriesEntry.put("seriesId", PlayerActivity.pendingSeriesId);
                seriesEntry.put("url", url);
                seriesEntry.put("title", title);
                seriesEntry.put("episodeIndex", idx);
                seriesEntry.put("positionMs", isCompleted ? dur : pos);
                seriesEntry.put("durationMs", dur);
                seriesEntry.put("completed", isCompleted);
                seriesEntry.put("updatedAt", now);
                root.put("series_" + PlayerActivity.pendingSeriesId, seriesEntry);
            }

            prefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, root.toString()).apply();
            lastSavedPositionAtMs = now;
        } catch (Exception e) {
            LogSafe.w("KeoTV/PlayerActivity", "Échec sauvegarde position VOD", e);
        }
    }

    String getCurrentPlayingUrl() {
        if (activity.player == null) return "";
        try {
            int idx = activity.player.getCurrentMediaItemIndex();
            if (idx >= 0 && idx < PlayerActivity.pendingUrls.size()) {
                return PlayerActivity.pendingUrls.get(idx);
            }
        } catch (Exception ignored) {
            // ignoré volontairement : lecture facultative de l'URL en cours hors limites
        }
        return "";
    }

    void checkPlaybackProgress() {
        if (activity.player == null || activity.isLive) return;
        long pos = activity.player.getCurrentPosition();
        long dur = activity.player.getDuration();
        long now = System.currentTimeMillis();

        // 0. Save playback position every 5 seconds for Movies and Series (never Replay)
        if (!activity.isReplayCascade && dur > 0 && now - lastSavedPositionAtMs >= 5000L) {
            saveCurrentPlaybackPosition(false);
        }

        // 1. Skip intro management:
        //    - STRICTLY for Series episodes (pendingSeriesId != null && !pendingSeriesId.isEmpty())
        //    - NEVER on VOD movies or Replay streams!
        //    - Appears at 5s into the episode and auto-hides after 7 seconds (7000ms) so it never annoys the viewer!
        boolean isSeriesEpisode = PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty() && !activity.isReplayCascade;
        if (isSeriesEpisode && !introSkippedForCurrent && !introAutoHiddenForCurrent && dur > 300000L && pos >= 5000L && pos <= 90000L) {
            if (activity.skipIntroBtn != null && activity.skipIntroBtn.getVisibility() != View.VISIBLE) {
                introShownAtMs = now;
                activity.skipIntroBtn.setVisibility(View.VISIBLE);
                activity.skipIntroBtn.setAlpha(0f);
                activity.skipIntroBtn.animate().alpha(1f).setDuration(300).start();
            } else if (activity.skipIntroBtn != null && activity.skipIntroBtn.getVisibility() == View.VISIBLE) {
                // Auto-hide after 7 seconds (Netflix / Prime Video standard)
                if (introShownAtMs > 0L && (now - introShownAtMs) >= 7000L) {
                    introAutoHiddenForCurrent = true;
                    activity.skipIntroBtn.animate().alpha(0f).setDuration(300).withEndAction(() -> {
                        if (activity.skipIntroBtn != null) activity.skipIntroBtn.setVisibility(View.GONE);
                    }).start();
                }
            }
        } else {
            if (activity.skipIntroBtn != null && activity.skipIntroBtn.getVisibility() == View.VISIBLE) {
                activity.skipIntroBtn.animate().alpha(0f).setDuration(250).withEndAction(() -> {
                    if (activity.skipIntroBtn != null) activity.skipIntroBtn.setVisibility(View.GONE);
                }).start();
            }
        }

        // 2. Next episode countdown (strictly for Series in the last 40 seconds or >95% progress)
        if (isSeriesEpisode && dur > 60000L && !nextEpisodeDismissed && activity.player.hasNextMediaItem()) {
            long remaining = dur - pos;
            if (remaining <= 40000L || ((double) pos / dur) > 0.95) {
                if (!isCountdownActive) {
                    startNextEpisodeCountdown();
                }
            }
        }
    }

    void performSkipIntro() {
        if (activity.player == null) return;
        introSkippedForCurrent = true;
        long current = activity.player.getCurrentPosition();
        long target = current + 85000;
        long dur = activity.player.getDuration();
        if (dur > 0 && target >= dur) {
            target = Math.max(0, dur - 5000);
        }
        activity.player.seekTo(target);
        if (activity.skipIntroBtn != null) {
            activity.skipIntroBtn.setVisibility(View.GONE);
        }
    }

    void startNextEpisodeCountdown() {
        if (isCountdownActive || activity.player == null || !activity.player.hasNextMediaItem()) return;
        isCountdownActive = true;
        nextEpisodeCountdownSeconds = 10;

        int nextIdx = activity.player.getCurrentMediaItemIndex() + 1;
        String nextTitle = (nextIdx < PlayerActivity.pendingTitles.size()) ? PlayerActivity.pendingTitles.get(nextIdx) : "Épisode suivant";
        if (activity.nextEpisodeTitleText != null) {
            activity.nextEpisodeTitleText.setText(nextTitle);
        }
        if (activity.nextCountdownText != null) {
            activity.nextCountdownText.setText("ÉPISODE SUIVANT DANS 10s...");
        }

        if (activity.nextEpisodeCard != null) {
            activity.nextEpisodeCard.setVisibility(View.VISIBLE);
            activity.nextEpisodeCard.setAlpha(0f);
            activity.nextEpisodeCard.setTranslationY(activity.dp(20));
            activity.nextEpisodeCard.animate().alpha(1f).translationY(0f).setDuration(350).start();
            if (activity.btnPlayNextNow != null) {
                activity.btnPlayNextNow.requestFocus();
            }
        }

        activity.mainHandler.removeCallbacks(countdownTickRunnable);
        activity.mainHandler.postDelayed(countdownTickRunnable, 1000);
    }

    void launchNextEpisode() {
        stopCountdown();
        if (activity.nextEpisodeCard != null) {
            activity.nextEpisodeCard.setVisibility(View.GONE);
        }
        // Mark current episode as 100% completed before advancing
        saveCurrentPlaybackPosition(true);
        if (activity.player != null && activity.player.hasNextMediaItem()) {
            activity.player.seekToNextMediaItem();
            activity.player.play();
        }
    }

    void dismissNextEpisodeCountdown() {
        nextEpisodeDismissed = true;
        stopCountdown();
        if (activity.nextEpisodeCard != null) {
            activity.nextEpisodeCard.animate().alpha(0f).translationY(activity.dp(20)).setDuration(250).withEndAction(() -> {
                if (activity.nextEpisodeCard != null) activity.nextEpisodeCard.setVisibility(View.GONE);
            }).start();
        }
    }

    void stopCountdown() {
        isCountdownActive = false;
        activity.mainHandler.removeCallbacks(countdownTickRunnable);
    }
}
