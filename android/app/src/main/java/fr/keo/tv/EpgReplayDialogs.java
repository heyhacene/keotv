package fr.keo.tv;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

final class EpgReplayDialogs {

    private final MainActivity host;

    EpgReplayDialogs(MainActivity host) {
        this.host = host;
    }

    void showProgramDetailDialog(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog) {
        if (host.isFinishing() || host.isDestroyed() || prog == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(host);

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F172A);
        int pad = host.dpToPx(20);
        root.setPadding(pad, pad, pad, pad);

        TextView tvCh = new TextView(host);
        tvCh.setText(ch != null ? "📺 " + ch.name : "Guide TV");
        tvCh.setTextColor(0xFF38BDF8);
        tvCh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvCh.setTypeface(null, Typeface.BOLD);
        root.addView(tvCh);

        TextView tvTitle = new TextView(host);
        tvTitle.setText(prog.title != null ? prog.title : "");
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setPadding(0, host.dpToPx(6), 0, 0);
        root.addView(tvTitle);

        TextView tvTime = new TextView(host);
        String timeStr = prog.getFormattedTime();
        if (prog.durationMinutes > 0) timeStr += " • " + prog.durationMinutes + " min";
        tvTime.setText("🕒 " + timeStr);
        tvTime.setTextColor(0xFF94A3B8);
        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvTime.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
        root.addView(tvTime);

        ScrollView sv = new ScrollView(host);
        TextView tvDesc = new TextView(host);
        tvDesc.setText(prog.desc != null && !prog.desc.isEmpty() ? prog.desc : "Aucune description détaillée disponible pour ce programme.");
        tvDesc.setTextColor(0xFFCBD5E1);
        tvDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvDesc.setLineSpacing(host.dpToPx(2), 1.1f);
        sv.addView(tvDesc);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        root.addView(sv, svLp);

        LinearLayout actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, host.dpToPx(14), 0, 0);

        Button btnClose = new Button(host);
        btnClose.setText("Fermer");
        btnClose.setTextColor(0xFFFFFFFF);
        btnClose.setBackgroundResource(R.drawable.bg_button_selector);
        btnClose.setFocusable(true);
        actions.addView(btnClose);

        root.addView(actions);

        final MainActivity.FocusSnapshot snap = host.captureCurrentFocusSnapshot();
        builder.setView(root);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> host.restoreFocusSnapshot(snap));
        dialog.show();
        btnClose.requestFocus();
    }
    void showCatchupDialog(final KeoDatabase.ChannelItem ch) {
        if (ch == null || host.isFinishing() || host.isDestroyed()) return;
        // Strict guard: Replay is strictly for Linear TV, never for VOD or Series
        if ("vod".equals(ch.streamType) || "series".equals(ch.streamType)) return;

        final MainActivity.FocusSnapshot snap = host.captureCurrentFocusSnapshot();
        final KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(ch);
        if (pl == null || !"xtream".equalsIgnoreCase(pl.type) || pl.serverUrl == null || pl.serverUrl.isEmpty()) {
            Toast.makeText(host, "Le Replay est disponible uniquement sur les offres Xtream compatibles.", Toast.LENGTH_SHORT).show();
            return;
        }

        final String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : ch.id.replaceFirst("^.*xtream_(live|replay)_", "");

        Toast.makeText(host, "Chargement des programmes en Replay...", Toast.LENGTH_SHORT).show();
        host.xtreamClient.fetchCatchupPrograms(pl.serverUrl, pl.username, pl.password, streamId, 3, new XtreamClient.CatchupCallback() {
            @Override
            public void onSuccess(final List<XtreamClient.EpgProgram> pastPrograms) {
                if (host.isFinishing() || host.isDestroyed()) return;
                if (pastPrograms.isEmpty()) {
                    Toast.makeText(host, "Aucun programme en Replay disponible pour cette chaîne.", Toast.LENGTH_LONG).show();
                    return;
                }

                // Default sort: newest programs first (descending by start time)
                Collections.sort(pastPrograms, (a, b) -> Long.compare(b.startMs, a.startMs));
                final boolean[] isDesc = new boolean[]{true};

                AlertDialog.Builder builder = new AlertDialog.Builder(host);
                LinearLayout root = new LinearLayout(host);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setPadding(host.dpToPx(20), host.dpToPx(16), host.dpToPx(20), host.dpToPx(16));
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(0xFF0F172A);
                rootBg.setCornerRadius(host.dpToPx(16));
                rootBg.setStroke(host.dpToPx(1), 0xFF334155);
                root.setBackground(rootBg);

                // Header Layout (Title + Count Badge + Sort Toggle Button)
                LinearLayout header = new LinearLayout(host);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(host);
                tvTitle.setText("🔄 Replay : " + (ch.name != null ? ch.name : "Chaîne TV"));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView tvBadge = new TextView(host);
                tvBadge.setText(pastPrograms.size() + " émissions");
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
                tvBadge.setTextColor(0xFF38BDF8);
                tvBadge.setPadding(host.dpToPx(8), host.dpToPx(3), host.dpToPx(8), host.dpToPx(3));
                GradientDrawable countBg = new GradientDrawable();
                countBg.setColor(0xFF0C4A6E);
                countBg.setCornerRadius(host.dpToPx(12));
                countBg.setStroke(host.dpToPx(1), 0xFF0284C7);
                tvBadge.setBackground(countBg);
                header.addView(tvBadge);

                // Sort toggle button (newest first <-> oldest first)
                final TextView tvSortToggle = new TextView(host);
                tvSortToggle.setText("⇅ Plus récents");
                tvSortToggle.setTextSize(11f);
                tvSortToggle.setTypeface(Typeface.DEFAULT_BOLD);
                tvSortToggle.setTextColor(0xFF38BDF8);
                tvSortToggle.setPadding(host.dpToPx(10), host.dpToPx(3), host.dpToPx(10), host.dpToPx(3));
                tvSortToggle.setFocusable(true);
                tvSortToggle.setFocusableInTouchMode(true);
                GradientDrawable sortBg = new GradientDrawable();
                sortBg.setColor(0xFF1E293B);
                sortBg.setCornerRadius(host.dpToPx(12));
                sortBg.setStroke(host.dpToPx(1), 0xFF0284C7);
                tvSortToggle.setBackground(sortBg);

                LinearLayout.LayoutParams sortLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sortLp.setMarginStart(host.dpToPx(8));
                tvSortToggle.setLayoutParams(sortLp);

                tvSortToggle.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) tvSortToggle.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF0284C7);
                        d.setStroke(host.dpToPx(2), Color.WHITE);
                        tvSortToggle.setTextColor(Color.WHITE);
                        tvSortToggle.setScaleX(1.05f);
                        tvSortToggle.setScaleY(1.05f);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(host.dpToPx(1), 0xFF0284C7);
                        tvSortToggle.setTextColor(0xFF38BDF8);
                        tvSortToggle.setScaleX(1.0f);
                        tvSortToggle.setScaleY(1.0f);
                    }
                });

                header.addView(tvSortToggle);
                root.addView(header);

                TextView tvSub = new TextView(host);
                tvSub.setText("Sélectionnez une émission passée pour lancer le replay :");
                tvSub.setTextSize(12f);
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
                root.addView(tvSub);

                ScrollView sv = new ScrollView(host);
                final LinearLayout listContainer = new LinearLayout(host);
                listContainer.setOrientation(LinearLayout.VERTICAL);

                final AlertDialog dialog = builder.setView(root).create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                // Populate programs list
                populateCatchupCards(listContainer, pastPrograms, dialog, ch, pl, snap);

                tvSortToggle.setOnClickListener(v -> {
                    isDesc[0] = !isDesc[0];
                    Collections.reverse(pastPrograms);
                    tvSortToggle.setText(isDesc[0] ? "⇅ Plus récents" : "⇅ Plus anciens");
                    populateCatchupCards(listContainer, pastPrograms, dialog, ch, pl, snap);
                });
                tvSortToggle.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                        tvSortToggle.performClick();
                        return true;
                    }
                    return false;
                });

                sv.addView(listContainer);
                LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
                svLp.height = Math.min(pastPrograms.size() * host.dpToPx(75) + host.dpToPx(20), host.dpToPx(380));
                root.addView(sv, svLp);

                TextView btnClose = new TextView(host);
                btnClose.setText("Fermer");
                btnClose.setTextSize(13f);
                btnClose.setTypeface(Typeface.DEFAULT_BOLD);
                btnClose.setTextColor(0xFF94A3B8);
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setPadding(host.dpToPx(16), host.dpToPx(10), host.dpToPx(16), host.dpToPx(10));
                btnClose.setFocusable(true);
                GradientDrawable closeBg = new GradientDrawable();
                closeBg.setColor(0xFF1E293B);
                closeBg.setCornerRadius(host.dpToPx(8));
                btnClose.setBackground(closeBg);
                btnClose.setOnClickListener(v -> dialog.dismiss());
                btnClose.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) btnClose.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF334155);
                        d.setStroke(host.dpToPx(2), Color.WHITE);
                        btnClose.setTextColor(Color.WHITE);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(0, Color.TRANSPARENT);
                        btnClose.setTextColor(0xFF94A3B8);
                    }
                });
                LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                closeLp.topMargin = host.dpToPx(8);
                root.addView(btnClose, closeLp);

                dialog.setOnDismissListener(d -> {
                    if (host.suppressNextDialogDismissRestore) {
                        host.suppressNextDialogDismissRestore = false;
                        return;
                    }
                    host.restoreFocusSnapshot(snap);
                });
                dialog.show();
                if (listContainer.getChildCount() > 0) {
                    listContainer.getChildAt(0).requestFocus();
                } else {
                    btnClose.requestFocus();
                }
            }

            @Override
            public void onError(String error) {
                if (host.isFinishing() || host.isDestroyed()) return;
                Toast.makeText(host, "Erreur Replay : " + error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void populateCatchupCards(LinearLayout listContainer, List<XtreamClient.EpgProgram> pastPrograms, AlertDialog dialog, KeoDatabase.ChannelItem ch, KeoDatabase.PlaylistItem pl, final MainActivity.FocusSnapshot snap) {
        listContainer.removeAllViews();
        for (int i = 0; i < pastPrograms.size(); i++) {
            final XtreamClient.EpgProgram prog = pastPrograms.get(i);

            LinearLayout card = new LinearLayout(host);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(host.dpToPx(14), host.dpToPx(12), host.dpToPx(14), host.dpToPx(12));
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, host.dpToPx(4), 0, host.dpToPx(4));
            card.setLayoutParams(cardLp);

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(0xFF1E293B);
            cardBg.setCornerRadius(host.dpToPx(10));
            cardBg.setStroke(host.dpToPx(1), 0xFF334155);
            card.setBackground(cardBg);

            // Row 1: Day Badge + Time & Duration + Play Pill
            LinearLayout metaRow = new LinearLayout(host);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvDay = new TextView(host);
            tvDay.setText(prog.getFormattedDayLabel());
            tvDay.setTextSize(11f);
            tvDay.setTypeface(Typeface.DEFAULT_BOLD);
            tvDay.setTextColor(0xFF38BDF8);
            tvDay.setPadding(host.dpToPx(6), host.dpToPx(2), host.dpToPx(6), host.dpToPx(2));
            GradientDrawable dayBg = new GradientDrawable();
            dayBg.setColor(0xFF0F2B48);
            dayBg.setCornerRadius(host.dpToPx(6));
            tvDay.setBackground(dayBg);
            metaRow.addView(tvDay);

            TextView tvTime = new TextView(host);
            tvTime.setText("  " + prog.getFormattedTimeWithDuration());
            tvTime.setTextSize(12f);
            tvTime.setTextColor(0xFF94A3B8);
            tvTime.setTypeface(Typeface.MONOSPACE);
            metaRow.addView(tvTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView tvPlay = new TextView(host);
            tvPlay.setText("▶ Voir");
            tvPlay.setTextSize(11f);
            tvPlay.setTypeface(Typeface.DEFAULT_BOLD);
            tvPlay.setTextColor(Color.WHITE);
            tvPlay.setPadding(host.dpToPx(10), host.dpToPx(4), host.dpToPx(10), host.dpToPx(4));
            GradientDrawable playBg = new GradientDrawable();
            playBg.setColor(0xFF0284C7);
            playBg.setCornerRadius(host.dpToPx(8));
            tvPlay.setBackground(playBg);
            metaRow.addView(tvPlay);

            card.addView(metaRow);

            // Row 2: Title
            TextView tvProgTitle = new TextView(host);
            tvProgTitle.setText(prog.title != null ? prog.title : "Émission");
            tvProgTitle.setTextSize(14f);
            tvProgTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvProgTitle.setTextColor(Color.WHITE);
            tvProgTitle.setPadding(0, host.dpToPx(6), 0, 0);
            card.addView(tvProgTitle);

            // Row 3: Description (if available)
            if (prog.desc != null && !prog.desc.trim().isEmpty()) {
                TextView tvProgDesc = new TextView(host);
                tvProgDesc.setText(prog.desc.trim());
                tvProgDesc.setTextSize(11f);
                tvProgDesc.setTextColor(0xFF64748B);
                tvProgDesc.setMaxLines(2);
                tvProgDesc.setEllipsize(TextUtils.TruncateAt.END);
                tvProgDesc.setPadding(0, host.dpToPx(2), 0, 0);
                card.addView(tvProgDesc);
            }

            // Focus and click handling
            card.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = (GradientDrawable) card.getBackground();
                if (hasFocus) {
                    d.setColor(0xFF0369A1);
                    d.setStroke(host.dpToPx(2), Color.WHITE);
                    card.setScaleX(1.02f);
                    card.setScaleY(1.02f);
                } else {
                    d.setColor(0xFF1E293B);
                    d.setStroke(host.dpToPx(1), 0xFF334155);
                    card.setScaleX(1.0f);
                    card.setScaleY(1.0f);
                }
            });

            card.setOnClickListener(v -> {
                host.prePlayerSnapshot = snap;
                host.suppressNextDialogDismissRestore = true;
                dialog.dismiss();
                host.playCatchupStream(ch, prog, pl);
            });

            card.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                    card.performClick();
                    return true;
                }
                return false;
            });

            listContainer.addView(card);
        }
    }
    void playCatchupStream(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, KeoDatabase.PlaylistItem pl) {
        try {
            if (host.prePlayerSnapshot == null) {
                host.prePlayerSnapshot = host.captureCurrentFocusSnapshot();
            }
            String server = pl.serverUrl.trim().replaceAll("/+$", "");
            if (!server.startsWith("http://") && !server.startsWith("https://")) server = "http://" + server;
            String user = pl.username.trim();
            String pass = pl.password.trim();

            // Extract clean numeric streamId
            String cleanId = ch.streamId != null && !ch.streamId.isEmpty() ? ch.streamId : "";
            if (cleanId.isEmpty() && ch.id != null) {
                cleanId = ch.id.replaceAll("^.*_", "");
            }
            if (cleanId.isEmpty() && ch.streamUrl != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)(?:\\.[a-zA-Z0-9]+)?(?:\\?|$)").matcher(ch.streamUrl);
                if (m.find()) cleanId = m.group(1);
            }

            // Duration in minutes
            long durationMins = (prog.stopMs - prog.startMs) / (60 * 1000);
            if (durationMins <= 0) durationMins = 60;
            long startSec = prog.startMs / 1000L;
            long stopSec = prog.stopMs / 1000L;

            // Formats for start date:
            // 1. Raw start from server EPG (exact server clock without timezone offset issues!)
            String rawStart = "";
            if (prog.start != null && prog.start.length() >= 16) {
                rawStart = prog.start.substring(0, 10) + ":" + prog.start.substring(11, 13) + "-" + prog.start.substring(14, 16);
            }

            // 2. Local device clock format
            SimpleDateFormat sdfLocal = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
            String localFormatted = sdfLocal.format(new Date(prog.startMs));

            // 3. UTC clock format
            SimpleDateFormat sdfUtc = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
            sdfUtc.setTimeZone(TimeZone.getTimeZone("UTC"));
            String utcFormatted = sdfUtc.format(new Date(prog.startMs));

            String encUser = URLEncoder.encode(user, "UTF-8");
            String encPass = URLEncoder.encode(pass, "UTF-8");

            List<String> urls = new ArrayList<>();
            List<String> titles = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();

            java.util.List<String> timeFormats = new ArrayList<>();
            if (!rawStart.isEmpty()) timeFormats.add(rawStart);
            if (!timeFormats.contains(localFormatted)) timeFormats.add(localFormatted);
            if (!timeFormats.contains(utcFormatted)) timeFormats.add(utcFormatted);

            for (String tf : timeFormats) {
                String tfDash = tf.replace(":", "-");
                // Standard TS format (Raw credentials)
                String u1 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tf + "/" + cleanId + ".ts";
                if (seen.add(u1)) urls.add(u1);

                // Standard HLS format
                String u2 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tf + "/" + cleanId + ".m3u8";
                if (seen.add(u2)) urls.add(u2);

                // Streaming PHP timeshift endpoint
                String u3 = server + "/streaming/timeshift.php?username=" + user + "&password=" + pass + "&stream=" + cleanId + "&start=" + tf + "&duration=" + durationMins;
                if (seen.add(u3)) urls.add(u3);

                // Encoded credentials variant
                String u4 = server + "/timeshift/" + encUser + "/" + encPass + "/" + durationMins + "/" + tf + "/" + cleanId + ".ts";
                if (seen.add(u4)) urls.add(u4);

                // Dash separator variant
                String u5 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tfDash + "/" + cleanId + ".ts";
                if (seen.add(u5)) urls.add(u5);
            }

            // Unix timestamp epoch formats (XUI.one, ZapX)
            String uEpochTs = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + startSec + "/" + cleanId + ".ts";
            if (seen.add(uEpochTs)) urls.add(uEpochTs);

            String uEpochM3u8 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + startSec + "/" + cleanId + ".m3u8";
            if (seen.add(uEpochM3u8)) urls.add(uEpochM3u8);

            // Flussonic / XC HLS catchup format (m3u8 with utc/lutc parameters)
            String uFlussonic = server + "/live/" + user + "/" + pass + "/" + cleanId + ".m3u8?utc=" + startSec + "&lutc=" + stopSec;
            if (seen.add(uFlussonic)) urls.add(uFlussonic);

            // Root timeshift.php fallback
            String uRootPhp = server + "/timeshift.php?username=" + user + "&password=" + pass + "&stream=" + cleanId + "&start=" + localFormatted + "&duration=" + durationMins;
            if (seen.add(uRootPhp)) urls.add(uRootPhp);

            // Re-order candidate URLs to prioritize previously successful replay format
            try {
                String preferredType = host.getSharedPreferences("keotv_player", Context.MODE_PRIVATE).getString("working_replay_type", "");
                if (preferredType != null && !preferredType.isEmpty()) {
                    List<String> prioritized = new ArrayList<>();
                    List<String> others = new ArrayList<>();
                    for (String u : urls) {
                        if (PlayerActivity.getReplayUrlType(u).equals(preferredType)) {
                            prioritized.add(u);
                        } else {
                            others.add(u);
                        }
                    }
                    if (!prioritized.isEmpty()) {
                        urls.clear();
                        urls.addAll(prioritized);
                        urls.addAll(others);
                    }
                }
            } catch (Exception ignored) { Log.w(MainActivity.TAG, "Non-fatal error caught", ignored); }

            for (int u = 0; u < urls.size(); u++) {
                titles.add("[Replay] " + ch.name + " - " + prog.title);
            }

            PlayerActivity.pendingUrls = urls;
            PlayerActivity.pendingTitles = titles;
            PlayerActivity.pendingIndex = 0;
            PlayerActivity.pendingIsLive = false;
            PlayerActivity.pendingSingleStreamMode = true;
            PlayerActivity.pendingCurrentProgramTitle = prog.title;
            PlayerActivity.pendingCurrentProgramDesc = prog.desc;
            PlayerActivity.pendingCurrentProgramTime = prog.getFormattedTime();

            Intent intent = new Intent(host, PlayerActivity.class);
            host.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(host, "Erreur lecture Replay : " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // --- FUTURE EPG GUIDE DIALOG ---
    void showFutureEpgDialog(final KeoDatabase.ChannelItem ch) {
        if (ch == null || host.isFinishing() || host.isDestroyed()) return;
        if ("vod".equals(ch.streamType) || "series".equals(ch.streamType)) return;

        final MainActivity.FocusSnapshot snap = host.captureCurrentFocusSnapshot();
        final KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(ch);
        if (pl == null) {
            Toast.makeText(host, "Compte non configuré", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean isM3u = "m3u".equalsIgnoreCase(pl.type);
        if (isM3u) {
            if (pl.epgUrl == null || pl.epgUrl.trim().isEmpty() || ch.epgChannelId == null || ch.epgChannelId.trim().isEmpty()) {
                Toast.makeText(host, "Aucun guide XMLTV configuré pour cette chaîne M3U.", Toast.LENGTH_SHORT).show();
                return;
            }
        } else if (pl.serverUrl == null || pl.serverUrl.isEmpty()) {
            Toast.makeText(host, "Compte non configuré", Toast.LENGTH_SHORT).show();
            return;
        }

        final String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : ch.id.replaceFirst("^.*xtream_(live|replay)_", "");

        Toast.makeText(host, "Chargement du guide TV...", Toast.LENGTH_SHORT).show();
        XtreamClient.EpgCallback futureEpgCb = new XtreamClient.EpgCallback() {
            @Override
            public void onSuccess(List<XtreamClient.EpgProgram> programs, XtreamClient.EpgProgram current, XtreamClient.EpgProgram next) {
                if (host.isFinishing() || host.isDestroyed()) return;

                long nowMs = System.currentTimeMillis();
                final List<XtreamClient.EpgProgram> futureList = new ArrayList<>();
                for (XtreamClient.EpgProgram p : programs) {
                    if (p.stopMs > nowMs) {
                        futureList.add(p);
                    }
                }

                if (futureList.isEmpty()) {
                    Toast.makeText(host, "Aucun programme futur disponible pour " + ch.name, Toast.LENGTH_SHORT).show();
                    return;
                }

                // Sort chronological
                Collections.sort(futureList, (a, b) -> Long.compare(a.startMs, b.startMs));

                AlertDialog.Builder builder = new AlertDialog.Builder(host);
                LinearLayout root = new LinearLayout(host);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setPadding(host.dpToPx(20), host.dpToPx(16), host.dpToPx(20), host.dpToPx(16));
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(0xFF0F172A);
                rootBg.setCornerRadius(host.dpToPx(16));
                rootBg.setStroke(host.dpToPx(1), 0xFF334155);
                root.setBackground(rootBg);

                // Header
                LinearLayout header = new LinearLayout(host);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(host);
                tvTitle.setText("📅 Guide TV : " + (ch.name != null ? ch.name : "Chaîne TV"));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView tvBadge = new TextView(host);
                tvBadge.setText(futureList.size() + " émissions à venir");
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
                tvBadge.setTextColor(0xFF38BDF8);
                tvBadge.setPadding(host.dpToPx(8), host.dpToPx(3), host.dpToPx(8), host.dpToPx(3));
                GradientDrawable countBg = new GradientDrawable();
                countBg.setColor(0xFF0C4A6E);
                countBg.setCornerRadius(host.dpToPx(12));
                countBg.setStroke(host.dpToPx(1), 0xFF0284C7);
                tvBadge.setBackground(countBg);
                header.addView(tvBadge);

                root.addView(header);

                TextView tvSub = new TextView(host);
                tvSub.setText("Programmes en cours et à suivre sur cette chaîne :");
                tvSub.setTextSize(12f);
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
                root.addView(tvSub);

                ScrollView sv = new ScrollView(host);
                LinearLayout listContainer = new LinearLayout(host);
                listContainer.setOrientation(LinearLayout.VERTICAL);

                final AlertDialog dialog = builder.setView(root).create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                for (int i = 0; i < futureList.size(); i++) {
                    final XtreamClient.EpgProgram prog = futureList.get(i);
                    final boolean isCurrentlyLive = prog.startMs <= nowMs && prog.stopMs > nowMs;

                    LinearLayout card = new LinearLayout(host);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(host.dpToPx(14), host.dpToPx(12), host.dpToPx(14), host.dpToPx(12));
                    card.setFocusable(true);
                    card.setFocusableInTouchMode(true);

                    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cardLp.setMargins(0, host.dpToPx(4), 0, host.dpToPx(4));
                    card.setLayoutParams(cardLp);

                    GradientDrawable cardBg = new GradientDrawable();
                    cardBg.setColor(isCurrentlyLive ? 0xFF0F2B48 : 0xFF1E293B);
                    cardBg.setCornerRadius(host.dpToPx(10));
                    cardBg.setStroke(host.dpToPx(1), isCurrentlyLive ? 0xFF0284C7 : 0xFF334155);
                    card.setBackground(cardBg);

                    // Row 1: Day badge + Time
                    LinearLayout metaRow = new LinearLayout(host);
                    metaRow.setOrientation(LinearLayout.HORIZONTAL);
                    metaRow.setGravity(Gravity.CENTER_VERTICAL);

                    TextView tvDay = new TextView(host);
                    tvDay.setText(isCurrentlyLive ? "🔴 EN DIRECT" : prog.getFormattedDayLabel());
                    tvDay.setTextSize(11f);
                    tvDay.setTypeface(Typeface.DEFAULT_BOLD);
                    tvDay.setTextColor(isCurrentlyLive ? 0xFFF43F5E : 0xFF38BDF8);
                    tvDay.setPadding(host.dpToPx(6), host.dpToPx(2), host.dpToPx(6), host.dpToPx(2));
                    GradientDrawable dayBg = new GradientDrawable();
                    dayBg.setColor(isCurrentlyLive ? 0xFF4C0519 : 0xFF0F2B48);
                    dayBg.setCornerRadius(host.dpToPx(6));
                    tvDay.setBackground(dayBg);
                    metaRow.addView(tvDay);

                    TextView tvTime = new TextView(host);
                    tvTime.setText("  " + prog.getFormattedTimeWithDuration());
                    tvTime.setTextSize(12f);
                    tvTime.setTextColor(0xFF94A3B8);
                    tvTime.setTypeface(Typeface.MONOSPACE);
                    metaRow.addView(tvTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                    if (isCurrentlyLive) {
                        TextView tvLiveBtn = new TextView(host);
                        tvLiveBtn.setText("▶ Regarder");
                        tvLiveBtn.setTextSize(11f);
                        tvLiveBtn.setTypeface(Typeface.DEFAULT_BOLD);
                        tvLiveBtn.setTextColor(Color.WHITE);
                        tvLiveBtn.setPadding(host.dpToPx(10), host.dpToPx(4), host.dpToPx(10), host.dpToPx(4));
                        GradientDrawable playBg = new GradientDrawable();
                        playBg.setColor(0xFF0284C7);
                        playBg.setCornerRadius(host.dpToPx(8));
                        tvLiveBtn.setBackground(playBg);
                        metaRow.addView(tvLiveBtn);
                    }

                    card.addView(metaRow);

                    // Row 2: Title
                    TextView tvProgTitle = new TextView(host);
                    tvProgTitle.setText(prog.title != null ? prog.title : "Émission");
                    tvProgTitle.setTextSize(14f);
                    tvProgTitle.setTypeface(Typeface.DEFAULT_BOLD);
                    tvProgTitle.setTextColor(Color.WHITE);
                    tvProgTitle.setPadding(0, host.dpToPx(6), 0, 0);
                    card.addView(tvProgTitle);

                    // Row 3: Description
                    if (prog.desc != null && !prog.desc.trim().isEmpty()) {
                        TextView tvProgDesc = new TextView(host);
                        tvProgDesc.setText(prog.desc.trim());
                        tvProgDesc.setTextSize(11f);
                        tvProgDesc.setTextColor(0xFF64748B);
                        tvProgDesc.setMaxLines(2);
                        tvProgDesc.setEllipsize(TextUtils.TruncateAt.END);
                        tvProgDesc.setPadding(0, host.dpToPx(2), 0, 0);
                        card.addView(tvProgDesc);
                    }

                    card.setOnFocusChangeListener((v, hasFocus) -> {
                        GradientDrawable d = (GradientDrawable) card.getBackground();
                        if (hasFocus) {
                            d.setColor(0xFF0369A1);
                            d.setStroke(host.dpToPx(2), Color.WHITE);
                            card.setScaleX(1.02f);
                            card.setScaleY(1.02f);
                        } else {
                            d.setColor(isCurrentlyLive ? 0xFF0F2B48 : 0xFF1E293B);
                            d.setStroke(host.dpToPx(1), isCurrentlyLive ? 0xFF0284C7 : 0xFF334155);
                            card.setScaleX(1.0f);
                            card.setScaleY(1.0f);
                        }
                    });

                    if (isCurrentlyLive) {
                        card.setOnClickListener(v -> {
                            host.prePlayerSnapshot = snap;
                            host.suppressNextDialogDismissRestore = true;
                            dialog.dismiss();
                            host.launchPlayerFullscreen();
                        });
                        card.setOnKeyListener((v, keyCode, event) -> {
                            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                                card.performClick();
                                return true;
                            }
                            return false;
                        });
                    }

                    listContainer.addView(card);
                }

                sv.addView(listContainer);
                LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
                svLp.height = Math.min(futureList.size() * host.dpToPx(75) + host.dpToPx(20), host.dpToPx(380));
                root.addView(sv, svLp);

                TextView btnClose = new TextView(host);
                btnClose.setText("Fermer");
                btnClose.setTextSize(13f);
                btnClose.setTypeface(Typeface.DEFAULT_BOLD);
                btnClose.setTextColor(0xFF94A3B8);
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setPadding(host.dpToPx(16), host.dpToPx(10), host.dpToPx(16), host.dpToPx(10));
                btnClose.setFocusable(true);
                GradientDrawable closeBg = new GradientDrawable();
                closeBg.setColor(0xFF1E293B);
                closeBg.setCornerRadius(host.dpToPx(8));
                btnClose.setBackground(closeBg);
                btnClose.setOnClickListener(v -> dialog.dismiss());
                btnClose.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) btnClose.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF334155);
                        d.setStroke(host.dpToPx(2), Color.WHITE);
                        btnClose.setTextColor(Color.WHITE);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(0, Color.TRANSPARENT);
                        btnClose.setTextColor(0xFF94A3B8);
                    }
                });
                LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                closeLp.topMargin = host.dpToPx(8);
                root.addView(btnClose, closeLp);

                dialog.setOnDismissListener(d -> {
                    if (host.suppressNextDialogDismissRestore) {
                        host.suppressNextDialogDismissRestore = false;
                        return;
                    }
                    host.restoreFocusSnapshot(snap);
                });
                dialog.show();
                if (listContainer.getChildCount() > 0) {
                    listContainer.getChildAt(0).requestFocus();
                } else {
                    btnClose.requestFocus();
                }
            }

            @Override
            public void onError(String error) {
                if (host.isFinishing() || host.isDestroyed()) return;
                Toast.makeText(host, "Erreur Guide TV : " + error, Toast.LENGTH_SHORT).show();
            }
        };
        if (isM3u) {
            M3uClient.fetchXmltvTimeline(pl.epgUrl, ch.epgChannelId, futureEpgCb);
        } else {
            host.xtreamClient.fetchShortEpg(pl.serverUrl, pl.username, pl.password, streamId, 15, futureEpgCb);
        }
    }
}
