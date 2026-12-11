package fr.keo.tv;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.AspectRatioFrameLayout;

/**
 * Contrôleur gérant les touches télécommande D-Pad, les gestes tactiles,
 * le format d'image et l'orientation écran.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerRemoteController {

    private static final int[] RESIZE_MODES = new int[]{
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    };
    private static final String[] RESIZE_MODE_NAMES = new String[]{
            "Ajusté (16:9)",
            "Plein écran (Étiré)",
            "Zoom (Sans bandes)"
    };

    private final PlayerActivity activity;
    private GestureDetector gestureDetector;
    private int currentResizeModeIndex = 0;

    PlayerRemoteController(PlayerActivity activity) {
        this.activity = activity;
    }

    void initGestureDetector() {
        // Gesture detector for single tap (toggle OSD) and swipe gestures (zapping channels / seek)
        gestureDetector = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                activity.toggleOsd();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float diffY = e2.getY() - e1.getY();
                float diffX = e2.getX() - e1.getX();

                // Swipe vertical: changement de chaîne STRICTEMENT en Live TV (jamais en Replay ni VOD)
                if (activity.isLive && !activity.isReplayCascade && Math.abs(diffY) > Math.abs(diffX) && Math.abs(diffY) > activity.dp(35)) {
                    if (diffY < 0) {
                        activity.zappingController.zapNextChannel();
                    } else {
                        activity.zappingController.zapPreviousChannel();
                    }
                    return true;
                }

                // Swipe horizontal pour VOD et Replay: avance/retour rapide 10s
                if (!activity.isLive && Math.abs(diffX) > Math.abs(diffY) && Math.abs(diffX) > activity.dp(45)) {
                    if (diffX > 0) {
                        seekRelative(10000);
                    } else {
                        seekRelative(-10000);
                    }
                    return true;
                }

                return false;
            }
        });

        activity.playerView.setOnTouchListener((v, event) -> {
            boolean handled = gestureDetector.onTouchEvent(event);
            if (!handled && event.getAction() == MotionEvent.ACTION_UP) {
                v.performClick();
            }
            return true;
        });
    }

    boolean handleKeyEvent(KeyEvent event) {
        if (activity.player != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int key = event.getKeyCode();

            // 0. If error screen is displayed, OK retries and Back exits
            if (activity.errorView != null && activity.errorView.getVisibility() == View.VISIBLE) {
                if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    activity.errorView.setVisibility(View.GONE);
                    activity.player.seekToDefaultPosition(0);
                    activity.player.prepare();
                    activity.player.play();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                    activity.finish();
                    return true;
                }
            }

            // 1. When Next Episode overlay is visible:
            if (activity.positionController.isCountdownActive && activity.nextEpisodeCard != null && activity.nextEpisodeCard.getVisibility() == View.VISIBLE) {
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                    activity.positionController.dismissNextEpisodeCountdown();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    if (activity.btnCancelNext != null && activity.btnCancelNext.isFocused()) {
                        activity.positionController.dismissNextEpisodeCountdown();
                    } else {
                        activity.positionController.launchNextEpisode();
                    }
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (activity.btnPlayNextNow != null && activity.btnPlayNextNow.isFocused() && activity.btnCancelNext != null) {
                        activity.btnCancelNext.requestFocus();
                        return true;
                    }
                }
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (activity.btnCancelNext != null && activity.btnCancelNext.isFocused() && activity.btnPlayNextNow != null) {
                        activity.btnPlayNextNow.requestFocus();
                        return true;
                    }
                }
            }

            // 2. When Skip Intro is visible:
            if (activity.skipIntroBtn != null && activity.skipIntroBtn.getVisibility() == View.VISIBLE) {
                if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_BUTTON_R1 || key == KeyEvent.KEYCODE_PROG_RED) {
                    activity.positionController.performSkipIntro();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                    activity.positionController.introAutoHiddenForCurrent = true;
                    activity.skipIntroBtn.setVisibility(View.GONE);
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_RIGHT && !activity.skipIntroBtn.isFocused() && !activity.isControllerVisible()) {
                    activity.skipIntroBtn.requestFocus();
                    return true;
                }
                if (activity.skipIntroBtn.isFocused() && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    activity.positionController.performSkipIntro();
                    return true;
                }
            }

            // 3. Back key handling: hides controls/OSD if visible, else saves position & closes player
            if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                if (activity.isOsdVisible()) {
                    activity.hideOsdImmediately();
                    return true;
                }
                activity.positionController.saveCurrentPlaybackPosition(false);
                activity.finish();
                return true;
            }

            // 4. OK / CENTER BUTTON (1st click = Pause & Show Controls; 2nd click = Resume Playback & Hide Controls)
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (!activity.isOsdVisible()) {
                    // Click 1: Pause video, display center controls + bottom scrubber + options, focus center Play button
                    if (activity.player.isPlaying()) {
                        activity.player.pause();
                    }
                    activity.showOsd();
                    if (activity.btnCenterPlayPause != null) {
                        activity.btnCenterPlayPause.requestFocus();
                    }
                    return true;
                } else {
                    // Controls are currently visible:
                    // Check if an options button is focused (Audio, Subtitles, Format, Next episode, Exit)
                    boolean isOptionFocused = (activity.btnAudioTrack != null && activity.btnAudioTrack.isFocused()) ||
                            (activity.btnSubtitles != null && activity.btnSubtitles.isFocused()) ||
                            (activity.btnAspectRatio != null && activity.btnAspectRatio.isFocused()) ||
                            (activity.btnNextEpisode != null && activity.btnNextEpisode.isFocused()) ||
                            (activity.btnRotate != null && activity.btnRotate.isFocused()) ||
                            (activity.btnExit != null && activity.btnExit.isFocused());
                    if (isOptionFocused) {
                        return false;
                    }

                    // If center Rewind or Forward is focused:
                    if (activity.btnCenterRew != null && activity.btnCenterRew.isFocused()) {
                        if (activity.isLive) activity.zappingController.zapPreviousChannel(); else seekRelative(-10000);
                        return true;
                    }
                    if (activity.btnCenterFwd != null && activity.btnCenterFwd.isFocused()) {
                        if (activity.isLive) activity.zappingController.zapNextChannel(); else seekRelative(10000);
                        return true;
                    }

                    // Click 2 (on Center Play button, SeekBar, or default): Resume playback & hide controls!
                    if (!activity.player.isPlaying()) {
                        activity.player.play();
                    }
                    activity.hideOsdImmediately();
                    return true;
                }
            }

            // 5. LIVE TV D-PAD NAVIGATION (Up/Down always zap channels seamlessly, STRICTLY when live)
            if (activity.isLive && !activity.isReplayCascade && !activity.singleStreamMode) {
                if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_CHANNEL_UP || key == KeyEvent.KEYCODE_PAGE_UP) {
                    activity.zappingController.zapNextChannel();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_CHANNEL_DOWN || key == KeyEvent.KEYCODE_PAGE_DOWN) {
                    activity.zappingController.zapPreviousChannel();
                    return true;
                }
            }

            // 6. VOD / SERIES / REPLAY NAVIGATION (Never zap channels!)
            if (!activity.isLive || activity.isReplayCascade || activity.singleStreamMode) {
                if (key == KeyEvent.KEYCODE_CHANNEL_UP || key == KeyEvent.KEYCODE_CHANNEL_DOWN ||
                        key == KeyEvent.KEYCODE_PAGE_UP || key == KeyEvent.KEYCODE_PAGE_DOWN) {
                    return true; // Strictly consume & ignore channel zapping keys
                }
                if (!activity.isOsdVisible()) {
                    if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        seekRelative(10000);
                        activity.showOsd();
                        return true;
                    }
                    if (key == KeyEvent.KEYCODE_MEDIA_REWIND || key == KeyEvent.KEYCODE_DPAD_LEFT) {
                        seekRelative(-10000);
                        activity.showOsd();
                        return true;
                    }
                    if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                        activity.showOsd();
                        if (activity.btnCenterPlayPause != null) activity.btnCenterPlayPause.requestFocus();
                        return true;
                    }
                }
            }

            // 8. Toggle Pause/Play on dedicated Media buttons
            if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_MEDIA_PLAY || key == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (activity.player.isPlaying()) {
                    activity.player.pause();
                } else {
                    activity.player.play();
                }
                activity.showOsd();
                return true;
            }
        }
        return false;
    }

    boolean onTouchEvent(MotionEvent event) {
        return gestureDetector != null && gestureDetector.onTouchEvent(event);
    }

    void toggleScreenOrientation() {
        int currentOrientation = activity.getResources().getConfiguration().orientation;
        if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            activity.showZapFeedback("📱 Mode Portrait", "Orientation verticale");
        } else {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            activity.showZapFeedback("📺 Mode Paysage", "Orientation plein écran");
        }
        activity.showOsd();
    }

    void togglePlayPause() {
        if (activity.player == null) return;
        if (activity.player.isPlaying()) {
            activity.player.pause();
            activity.updatePlayPauseButtonIcon();
            activity.showOsd();
            activity.showZapFeedback("⏸ Pause", "Lecture suspendue");
        } else {
            activity.player.play();
            activity.updatePlayPauseButtonIcon();
            activity.hideOsdImmediately();
            activity.showZapFeedback("▶ Lecture", "Reprise de la lecture");
        }
    }

    void seekRelative(long deltaMs) {
        if (activity.player == null) return;
        long pos = activity.player.getCurrentPosition();
        long dur = activity.player.getDuration();
        long target = PlayerActivity.computeSeekTargetMs(pos, deltaMs, dur);
        activity.player.seekTo(target);
        if (activity.isReplayCascade) {
            activity.errorRetryController.lastGoodReplayPos = target;
        }
        activity.showOsd();
        String label = deltaMs > 0 ? "⏩ +" + (deltaMs / 1000) + "s" : "⏪ " + (deltaMs / 1000) + "s";
        activity.showZapFeedback(label, "");
    }

    void toggleAspectRatio() {
        currentResizeModeIndex = (currentResizeModeIndex + 1) % RESIZE_MODES.length;
        int mode = RESIZE_MODES[currentResizeModeIndex];
        String name = RESIZE_MODE_NAMES[currentResizeModeIndex];
        if (activity.playerView != null) {
            activity.playerView.setResizeMode(mode);
        }
        activity.showZapFeedback("📐 Format d'image", name);
    }
}
