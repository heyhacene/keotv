package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Contrôleur chargé de la sélection, de l'application et de la persistance des pistes audio et sous-titres.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerTrackController {

    interface TrackSelectCallback {
        void onSelected(int index);
    }

    private final PlayerActivity activity;

    PlayerTrackController(PlayerActivity activity) {
        this.activity = activity;
    }

    void applyLanguagePreferences() {
        if (activity.player == null) return;
        SharedPreferences prefs = activity.getSharedPreferences("keotv_series_prefs", Context.MODE_PRIVATE);

        String audioPref = PlayerActivity.pendingPreferredAudio;
        String subPref = PlayerActivity.pendingPreferredSubtitle;

        // Series persistence: applies across ALL episodes of the series!
        if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
            if (audioPref != null && !audioPref.isEmpty()) {
                prefs.edit().putString("audio_" + PlayerActivity.pendingSeriesId, audioPref).apply();
            } else {
                audioPref = prefs.getString("audio_" + PlayerActivity.pendingSeriesId, prefs.getString("global_series_audio", null));
            }

            if (subPref != null && !subPref.isEmpty()) {
                prefs.edit().putString("sub_" + PlayerActivity.pendingSeriesId, subPref).apply();
            } else {
                subPref = prefs.getString("sub_" + PlayerActivity.pendingSeriesId, prefs.getString("global_series_sub", null));
            }
        } else if (!activity.isLive) {
            // VOD Movie persistence: saved per movie URL / stream
            String curUrl = activity.positionController.getCurrentPlayingUrl();
            if (audioPref != null && !audioPref.isEmpty()) {
                if (!curUrl.isEmpty()) prefs.edit().putString("vod_audio_" + curUrl, audioPref).apply();
            } else if (!curUrl.isEmpty()) {
                audioPref = prefs.getString("vod_audio_" + curUrl, prefs.getString("global_vod_audio", null));
            }

            if (subPref != null && !subPref.isEmpty()) {
                if (!curUrl.isEmpty()) prefs.edit().putString("vod_sub_" + curUrl, subPref).apply();
            } else if (!curUrl.isEmpty()) {
                subPref = prefs.getString("vod_sub_" + curUrl, prefs.getString("global_vod_sub", null));
            }
        }

        TrackSelectionParameters.Builder builder = activity.player.getTrackSelectionParameters().buildUpon();

        String[] audioLangs = PlayerActivity.resolvePreferredAudioLanguages(audioPref);
        if (audioLangs != null) {
            builder.setPreferredAudioLanguages(audioLangs);
        }

        if (subPref != null && !subPref.isEmpty()) {
            if (PlayerActivity.isSubtitleDisabledPref(subPref)) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
                builder.setPreferredTextLanguages();
            } else {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
                String[] subLangs = PlayerActivity.resolvePreferredSubtitleLanguages(subPref);
                if (subLangs != null) {
                    builder.setPreferredTextLanguages(subLangs);
                }
            }
        }

        activity.player.setTrackSelectionParameters(builder.build());
    }

    void applyExactTrackOverridesIfSaved(Tracks tracks) {
        if (activity.player == null || tracks == null || activity.isLive) return;
        SharedPreferences prefs = activity.getSharedPreferences("keotv_series_prefs", Context.MODE_PRIVATE);

        String audioPref = null;
        String subPref = null;

        if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
            audioPref = prefs.getString("audio_" + PlayerActivity.pendingSeriesId, prefs.getString("global_series_audio", null));
            subPref = prefs.getString("sub_" + PlayerActivity.pendingSeriesId, prefs.getString("global_series_sub", null));
        } else {
            String curUrl = activity.positionController.getCurrentPlayingUrl();
            if (!curUrl.isEmpty()) {
                audioPref = prefs.getString("vod_audio_" + curUrl, prefs.getString("global_vod_audio", null));
                subPref = prefs.getString("vod_sub_" + curUrl, prefs.getString("global_vod_sub", null));
            }
        }

        TrackSelectionParameters.Builder builder = activity.player.getTrackSelectionParameters().buildUpon();
        boolean changed = false;

        // Apply audio override if an exact matching track is found and not currently selected
        if (audioPref != null && !audioPref.isEmpty()) {
            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    for (int i = 0; i < group.length; i++) {
                        Format f = group.getTrackFormat(i);
                        boolean matches = PlayerActivity.matchesAudioTrackPref(audioPref, f.language, f.label);
                        if (matches && !group.isTrackSelected(i)) {
                            builder.setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), Collections.singletonList(i)));
                            changed = true;
                            break;
                        }
                    }
                }
            }
        }

        // Apply subtitles override
        if (subPref != null && !subPref.isEmpty()) {
            if (PlayerActivity.isSubtitleDisabledPref(subPref)) {
                if (!activity.player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
                    changed = true;
                }
            } else {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
                for (Tracks.Group group : tracks.getGroups()) {
                    if (group.getType() == C.TRACK_TYPE_TEXT) {
                        for (int i = 0; i < group.length; i++) {
                            Format f = group.getTrackFormat(i);
                            boolean matches = PlayerActivity.matchesSubtitleTrackPref(subPref, f.language, f.label);
                            if (matches && !group.isTrackSelected(i)) {
                                builder.setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), Collections.singletonList(i)));
                                changed = true;
                                break;
                            }
                        }
                    }
                }
            }
        }

        if (changed) {
            activity.player.setTrackSelectionParameters(builder.build());
        }
    }

    void updateTrackButtonLabels(Tracks tracks) {
        if (tracks == null) return;
        try {
            String activeAudio = null;
            String activeSub = null;
            boolean subDisabled = activity.player != null && activity.player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT);

            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSelected(i)) {
                            Format f = group.getTrackFormat(i);
                            activeAudio = f.language != null ? f.language.toUpperCase() : (f.label != null && !f.label.isEmpty() ? f.label : "Piste " + (i + 1));
                            break;
                        }
                    }
                } else if (group.getType() == C.TRACK_TYPE_TEXT && !subDisabled) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSelected(i)) {
                            Format f = group.getTrackFormat(i);
                            activeSub = f.language != null ? f.language.toUpperCase() : (f.label != null && !f.label.isEmpty() ? f.label : "ST " + (i + 1));
                            break;
                        }
                    }
                }
            }

            final String fAudio = activeAudio;
            final String fSub = activeSub;
            final boolean fDisabled = subDisabled;
            activity.runOnUiThread(() -> {
                if (activity.btnAudioTrack != null) {
                    activity.btnAudioTrack.setText(fAudio != null ? "🔊 Audio (" + fAudio + ")" : "🔊 Piste Audio");
                }
                if (activity.btnSubtitles != null) {
                    if (fDisabled || fSub == null) {
                        activity.btnSubtitles.setText("💬 ST (OFF)");
                    } else {
                        activity.btnSubtitles.setText("💬 ST (" + fSub + ")");
                    }
                }
            });
        } catch (Exception e) {
            LogSafe.w("KeoTV/PlayerActivity", "Échec mise à jour des libellés audio/sous-titres", e);
        }
    }

    private void showStyledTrackSelectionDialog(String title, String subtitle, List<String> items, int selectedIndex, TrackSelectCallback callback) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(activity.dp(20), activity.dp(16), activity.dp(20), activity.dp(16));
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#0F172A"));
        rootBg.setCornerRadius(activity.dp(16));
        rootBg.setStroke(activity.dp(1), Color.parseColor("#334155"));
        root.setBackground(rootBg);

        // Header Title
        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(activity);
            tvSub.setText(subtitle);
            tvSub.setTextSize(12f);
            tvSub.setTextColor(Color.parseColor("#94A3B8"));
            tvSub.setPadding(0, activity.dp(4), 0, activity.dp(12));
            root.addView(tvSub);
        }

        ScrollView sv = new ScrollView(activity);
        LinearLayout itemsContainer = new LinearLayout(activity);
        itemsContainer.setOrientation(LinearLayout.VERTICAL);
        itemsContainer.setPadding(0, activity.dp(4), 0, activity.dp(8));

        AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final boolean isSelected = (i == selectedIndex);

            LinearLayout itemRow = new LinearLayout(activity);
            itemRow.setOrientation(LinearLayout.HORIZONTAL);
            itemRow.setGravity(Gravity.CENTER_VERTICAL);
            itemRow.setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12));
            itemRow.setFocusable(true);

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, activity.dp(4), 0, activity.dp(4));
            itemRow.setLayoutParams(rowLp);

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setCornerRadius(activity.dp(10));
            if (isSelected) {
                rowBg.setColor(Color.parseColor("#330284C7"));
                rowBg.setStroke(activity.dp(2), Color.parseColor("#38BDF8"));
            } else {
                rowBg.setColor(Color.parseColor("#1E293B"));
                rowBg.setStroke(activity.dp(1), Color.parseColor("#334155"));
            }
            itemRow.setBackground(rowBg);

            TextView tvItemTitle = new TextView(activity);
            tvItemTitle.setText(items.get(i));
            tvItemTitle.setTextSize(14f);
            tvItemTitle.setTypeface(isSelected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tvItemTitle.setTextColor(isSelected ? Color.WHITE : Color.parseColor("#CBD5E1"));
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            itemRow.addView(tvItemTitle, titleLp);

            if (isSelected) {
                TextView tvBadge = new TextView(activity);
                tvBadge.setText("✓ ACTIF");
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
                tvBadge.setTextColor(Color.parseColor("#38BDF8"));
                tvBadge.setPadding(activity.dp(8), activity.dp(3), activity.dp(8), activity.dp(3));
                GradientDrawable badgeBg = new GradientDrawable();
                badgeBg.setColor(Color.parseColor("#0C4A6E"));
                badgeBg.setCornerRadius(activity.dp(12));
                badgeBg.setStroke(activity.dp(1), Color.parseColor("#0284C7"));
                tvBadge.setBackground(badgeBg);
                itemRow.addView(tvBadge);
            }

            itemRow.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = (GradientDrawable) itemRow.getBackground();
                if (hasFocus) {
                    d.setColor(Color.parseColor("#FF0284C7"));
                    d.setStroke(activity.dp(2), Color.WHITE);
                    itemRow.setScaleX(1.02f);
                    itemRow.setScaleY(1.02f);
                    tvItemTitle.setTextColor(Color.WHITE);
                } else {
                    if (isSelected) {
                        d.setColor(Color.parseColor("#330284C7"));
                        d.setStroke(activity.dp(2), Color.parseColor("#38BDF8"));
                        tvItemTitle.setTextColor(Color.WHITE);
                    } else {
                        d.setColor(Color.parseColor("#1E293B"));
                        d.setStroke(activity.dp(1), Color.parseColor("#334155"));
                        tvItemTitle.setTextColor(Color.parseColor("#CBD5E1"));
                    }
                    itemRow.setScaleX(1.0f);
                    itemRow.setScaleY(1.0f);
                }
            });

            itemRow.setOnClickListener(v -> {
                dialog.dismiss();
                callback.onSelected(idx);
            });

            itemRow.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                    itemRow.performClick();
                    return true;
                }
                return false;
            });

            itemsContainer.addView(itemRow);
        }

        sv.addView(itemsContainer);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        svLp.height = Math.min(items.size() * activity.dp(56) + activity.dp(20), activity.dp(320));
        root.addView(sv, svLp);

        TextView btnClose = new TextView(activity);
        btnClose.setText("Fermer");
        btnClose.setTextSize(13f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(Color.parseColor("#94A3B8"));
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(10));
        btnClose.setFocusable(true);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(Color.parseColor("#1E293B"));
        closeBg.setCornerRadius(activity.dp(8));
        btnClose.setBackground(closeBg);
        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnClose.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btnClose.getBackground();
            if (hasFocus) {
                d.setColor(Color.parseColor("#334155"));
                d.setStroke(activity.dp(2), Color.WHITE);
                btnClose.setTextColor(Color.WHITE);
            } else {
                d.setColor(Color.parseColor("#1E293B"));
                d.setStroke(0, Color.TRANSPARENT);
                btnClose.setTextColor(Color.parseColor("#94A3B8"));
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = activity.dp(8);
        root.addView(btnClose, closeLp);

        dialog.show();
        itemsContainer.post(() -> {
            if (selectedIndex >= 0 && selectedIndex < itemsContainer.getChildCount()) {
                itemsContainer.getChildAt(selectedIndex).requestFocus();
            } else if (itemsContainer.getChildCount() > 0) {
                itemsContainer.getChildAt(0).requestFocus();
            }
        });
    }

    void showAudioTrackDialog() {
        if (activity.player == null) return;
        Tracks tracks = activity.player.getCurrentTracks();
        List<String> trackNames = new ArrayList<>();
        List<Tracks.Group> audioGroups = new ArrayList<>();
        List<Integer> trackIndices = new ArrayList<>();
        int selectedIndex = -1;

        SharedPreferences p = activity.getSharedPreferences("keotv_series_prefs", Context.MODE_PRIVATE);
        String savedAudio = null;
        if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
            savedAudio = p.getString("audio_" + PlayerActivity.pendingSeriesId, p.getString("global_series_audio", null));
        } else if (!activity.isLive) {
            String curUrl = activity.positionController.getCurrentPlayingUrl();
            if (!curUrl.isEmpty()) savedAudio = p.getString("vod_audio_" + curUrl, p.getString("global_vod_audio", null));
        }

        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_AUDIO) {
                for (int i = 0; i < group.length; i++) {
                    Format format = group.getTrackFormat(i);
                    audioGroups.add(group);
                    trackIndices.add(i);

                    String lang = format.language != null ? format.language.toUpperCase() : "Inconnu";
                    String label = format.label != null && !format.label.isEmpty() ? format.label : "Piste " + (trackNames.size() + 1);
                    String channels = format.channelCount > 0 ? " (" + format.channelCount + " ch)" : "";
                    trackNames.add(label + " [" + lang + "]" + channels);

                    if (group.isTrackSelected(i)) {
                        selectedIndex = trackNames.size() - 1;
                    } else if (selectedIndex == -1 && savedAudio != null && !savedAudio.isEmpty()) {
                        String fLang = format.language != null ? format.language.toLowerCase() : "";
                        String fLabel = format.label != null ? format.label.toLowerCase() : "";
                        String sLower = savedAudio.toLowerCase();
                        if (fLang.equals(sLower) || fLabel.equals(sLower) || fLang.contains(sLower) || sLower.contains(fLang)) {
                            selectedIndex = trackNames.size() - 1;
                        }
                    }
                }
            }
        }

        if (savedAudio != null && !savedAudio.isEmpty()) {
            for (int k = 0; k < audioGroups.size(); k++) {
                Format format = audioGroups.get(k).getTrackFormat(trackIndices.get(k));
                String fLang = format.language != null ? format.language.toLowerCase() : "";
                String fLabel = format.label != null ? format.label.toLowerCase() : "";
                String sLower = savedAudio.toLowerCase();
                if (fLang.equals(sLower) || fLabel.equals(sLower) || (!fLang.isEmpty() && sLower.contains(fLang)) || (!fLabel.isEmpty() && sLower.contains(fLabel))) {
                    selectedIndex = k;
                    break;
                }
            }
        }

        if (trackNames.isEmpty()) {
            Toast.makeText(activity, "Aucune piste audio alternative", Toast.LENGTH_SHORT).show();
            return;
        }

        if (selectedIndex == -1 && !trackNames.isEmpty()) {
            selectedIndex = 0;
        }

        showStyledTrackSelectionDialog("🔊 Pistes Audio", "Sélectionnez votre langue audio :", trackNames, selectedIndex, which -> {
            Tracks.Group chosenGroup = audioGroups.get(which);
            int trackIdx = trackIndices.get(which);
            Format format = chosenGroup.getTrackFormat(trackIdx);
            String lang = format.language != null ? format.language : "";
            String label = format.label != null ? format.label : "";
            String saveVal = !lang.isEmpty() ? lang : label;

            activity.player.setTrackSelectionParameters(
                    activity.player.getTrackSelectionParameters()
                            .buildUpon()
                            .setOverrideForType(new TrackSelectionOverride(
                                    chosenGroup.getMediaTrackGroup(), Collections.singletonList(trackIdx)))
                            .build()
            );

            // Persist preference for this series or movie
            if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
                p.edit().putString("audio_" + PlayerActivity.pendingSeriesId, saveVal)
                        .putString("global_series_audio", saveVal)
                        .apply();
            } else if (!activity.isLive) {
                String curUrl = activity.positionController.getCurrentPlayingUrl();
                if (!curUrl.isEmpty()) {
                    p.edit().putString("vod_audio_" + curUrl, saveVal).apply();
                }
                p.edit().putString("global_vod_audio", saveVal).apply();
            }

            updateTrackButtonLabels(activity.player.getCurrentTracks());
            activity.showZapFeedback("🔊 Piste audio", trackNames.get(which));
        });
    }

    void showSubtitlesDialog() {
        if (activity.player == null) return;
        Tracks tracks = activity.player.getCurrentTracks();
        List<String> trackNames = new ArrayList<>();
        List<Tracks.Group> textGroups = new ArrayList<>();
        List<Integer> trackIndices = new ArrayList<>();

        trackNames.add("Désactivé (Aucun)");
        textGroups.add(null);
        trackIndices.add(-1);

        int selectedIndex = 0;
        boolean isDisabled = activity.player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT);

        SharedPreferences p = activity.getSharedPreferences("keotv_series_prefs", Context.MODE_PRIVATE);
        String savedSub = null;
        if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
            savedSub = p.getString("sub_" + PlayerActivity.pendingSeriesId, p.getString("global_series_sub", null));
        } else if (!activity.isLive) {
            String curUrl = activity.positionController.getCurrentPlayingUrl();
            if (!curUrl.isEmpty()) savedSub = p.getString("vod_sub_" + curUrl, p.getString("global_vod_sub", null));
        }

        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_TEXT) {
                for (int i = 0; i < group.length; i++) {
                    Format format = group.getTrackFormat(i);
                    textGroups.add(group);
                    trackIndices.add(i);

                    String lang = format.language != null ? format.language.toUpperCase() : "Inconnu";
                    String label = format.label != null && !format.label.isEmpty() ? format.label : "Sous-titre " + trackNames.size();
                    trackNames.add(label + " [" + lang + "]");

                    if (!isDisabled && group.isTrackSelected(i)) {
                        selectedIndex = trackNames.size() - 1;
                    }
                }
            }
        }

        if ("off".equalsIgnoreCase(savedSub) || "none".equalsIgnoreCase(savedSub)) {
            selectedIndex = 0;
        } else if (savedSub != null && !savedSub.isEmpty()) {
            for (int k = 1; k < textGroups.size(); k++) {
                if (textGroups.get(k) != null) {
                    Format format = textGroups.get(k).getTrackFormat(trackIndices.get(k));
                    String fLang = format.language != null ? format.language.toLowerCase() : "";
                    String fLabel = format.label != null ? format.label.toLowerCase() : "";
                    String sLower = savedSub.toLowerCase();
                    if (fLang.equals(sLower) || fLabel.equals(sLower) || (!fLang.isEmpty() && sLower.contains(fLang)) || (!fLabel.isEmpty() && sLower.contains(fLabel))) {
                        selectedIndex = k;
                        break;
                    }
                }
            }
        }

        showStyledTrackSelectionDialog("💬 Sous-titres", "Sélectionnez vos sous-titres :", trackNames, selectedIndex, which -> {
            String curUrl = activity.positionController.getCurrentPlayingUrl();

            if (which == 0) {
                activity.player.setTrackSelectionParameters(
                        activity.player.getTrackSelectionParameters()
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                );
                if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
                    p.edit().putString("sub_" + PlayerActivity.pendingSeriesId, "off")
                            .putString("global_series_sub", "off")
                            .apply();
                } else if (!activity.isLive) {
                    if (!curUrl.isEmpty()) {
                        p.edit().putString("vod_sub_" + curUrl, "off").apply();
                    }
                    p.edit().putString("global_vod_sub", "off").apply();
                }
                updateTrackButtonLabels(activity.player.getCurrentTracks());
                activity.showZapFeedback("💬 Sous-titres", "Désactivés");
            } else {
                Tracks.Group chosenGroup = textGroups.get(which);
                int trackIdx = trackIndices.get(which);
                Format format = chosenGroup.getTrackFormat(trackIdx);
                String lang = format.language != null ? format.language : "";
                String label = format.label != null ? format.label : "";
                String saveVal = !lang.isEmpty() ? lang : label;

                activity.player.setTrackSelectionParameters(
                        activity.player.getTrackSelectionParameters()
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new TrackSelectionOverride(
                                        chosenGroup.getMediaTrackGroup(), Collections.singletonList(trackIdx)))
                                .build()
                );
                if (PlayerActivity.pendingSeriesId != null && !PlayerActivity.pendingSeriesId.isEmpty()) {
                    p.edit().putString("sub_" + PlayerActivity.pendingSeriesId, saveVal)
                            .putString("global_series_sub", saveVal)
                            .apply();
                } else if (!activity.isLive) {
                    if (!curUrl.isEmpty()) {
                        p.edit().putString("vod_sub_" + curUrl, saveVal).apply();
                    }
                    p.edit().putString("global_vod_sub", saveVal).apply();
                }

                updateTrackButtonLabels(activity.player.getCurrentTracks());
                activity.showZapFeedback("💬 Sous-titres", trackNames.get(which));
            }
        });
    }
}
