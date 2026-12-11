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
        tvCh.setText(ch != null ? "📺 " + ch.name : host.getString(R.string.epg_program_detail_title));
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
        tvDesc.setText(prog.desc != null && !prog.desc.isEmpty() ? prog.desc : host.getString(R.string.epg_no_desc));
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
        btnClose.setText(host.getString(R.string.btn_close));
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
            Toast.makeText(host, host.getString(R.string.replay_only_xtream), Toast.LENGTH_SHORT).show();
            return;
        }

        String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : (ch.id != null ? ch.id.replaceFirst("^.*xtream_(live|replay)_", "") : "");
        if ((streamId.isEmpty() || !streamId.matches("\\d+")) && ch.streamUrl != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)(?:\\.[a-zA-Z0-9]+)?(?:\\?|$)").matcher(ch.streamUrl);
            if (m.find()) streamId = m.group(1);
        }

        final int archiveDays = ch.tvArchiveDuration > 0 ? ch.tvArchiveDuration : 0;
        Toast.makeText(host, host.getString(R.string.replay_loading), Toast.LENGTH_SHORT).show();
        host.xtreamClient.fetchCatchupPrograms(pl.serverUrl, pl.username, pl.password, streamId, archiveDays, new XtreamClient.CatchupCallback() {
            @Override
            public void onSuccess(final List<XtreamClient.EpgProgram> pastPrograms) {
                if (host.isFinishing() || host.isDestroyed()) return;
                if (pastPrograms.isEmpty()) {
                    Toast.makeText(host, host.getString(R.string.replay_empty), Toast.LENGTH_LONG).show();
                    return;
                }

                // Group past programs by calendar day (most recent day first)
                Collections.sort(pastPrograms, (a, b) -> Long.compare(b.startMs, a.startMs));
                final SimpleDateFormat dayKeyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                final List<String> dayOrder = new ArrayList<>();
                final Map<String, String> dayLabels = new HashMap<>();
                final Map<String, List<XtreamClient.EpgProgram>> dayGroups = new HashMap<>();
                for (XtreamClient.EpgProgram prog : pastPrograms) {
                    long tsMs = prog.startMs > 0 ? prog.startMs : prog.startTimestamp * 1000L;
                    String key = dayKeyFmt.format(new Date(tsMs));
                    List<XtreamClient.EpgProgram> bucket = dayGroups.get(key);
                    if (bucket == null) {
                        bucket = new ArrayList<>();
                        dayGroups.put(key, bucket);
                        dayOrder.add(key);
                        dayLabels.put(key, prog.getFormattedDayLabel());
                    }
                    bucket.add(prog);
                }

                final boolean[] isDesc = new boolean[]{true};
                final int[] selectedDayIdx = new int[]{0};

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
                tvTitle.setText(host.getString(R.string.replay_dialog_title,
                        ch.name != null ? ch.name : host.getString(R.string.tv_channel_default)));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                final TextView tvBadge = new TextView(host);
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
                tvSortToggle.setText(host.getString(R.string.replay_sort_newest));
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
                tvSub.setText(host.getString(R.string.replay_select_prompt));
                tvSub.setTextSize(12f);
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(8));
                root.addView(tvSub);

                // Horizontal Day Selector Tabs (all available catchup days for this channel)
                HorizontalScrollView dayTabsScroll = new HorizontalScrollView(host);
                dayTabsScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout dayTabsRow = new LinearLayout(host);
                dayTabsRow.setOrientation(LinearLayout.HORIZONTAL);
                dayTabsRow.setPadding(0, 0, 0, host.dpToPx(8));
                dayTabsScroll.addView(dayTabsRow);
                root.addView(dayTabsScroll, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                final ScrollView sv = new ScrollView(host);
                final LinearLayout listContainer = new LinearLayout(host);
                listContainer.setOrientation(LinearLayout.VERTICAL);

                final AlertDialog dialog = builder.setView(root).create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                final List<TextView> dayTabViews = new ArrayList<>();
                final Runnable styleDayTabs = () -> {
                    for (int idx = 0; idx < dayTabViews.size(); idx++) {
                        TextView tab = dayTabViews.get(idx);
                        boolean active = (idx == selectedDayIdx[0]);
                        GradientDrawable d = (GradientDrawable) tab.getBackground();
                        d.setColor(active ? 0xFF0284C7 : 0xFF1E293B);
                        d.setStroke(host.dpToPx(tab.hasFocus() ? 2 : 1),
                                tab.hasFocus() ? Color.WHITE : (active ? 0xFF38BDF8 : 0xFF334155));
                        tab.setTextColor(active || tab.hasFocus() ? Color.WHITE : 0xFF94A3B8);
                    }
                };

                final Runnable refreshDayView = () -> {
                    String dayKey = dayOrder.get(selectedDayIdx[0]);
                    List<XtreamClient.EpgProgram> dayProgs = new ArrayList<>(dayGroups.get(dayKey));
                    Collections.sort(dayProgs, (a, b) -> isDesc[0]
                            ? Long.compare(b.startMs, a.startMs)
                            : Long.compare(a.startMs, b.startMs));
                    tvBadge.setText(host.getString(R.string.replay_episodes_count, dayProgs.size()));
                    styleDayTabs.run();
                    populateCatchupCards(listContainer, dayProgs, dialog, ch, pl, snap);
                    sv.scrollTo(0, 0);
                };

                for (int dIdx = 0; dIdx < dayOrder.size(); dIdx++) {
                    final int targetDay = dIdx;
                    String key = dayOrder.get(dIdx);
                    List<XtreamClient.EpgProgram> bucket = dayGroups.get(key);
                    String lbl = dayLabels.get(key) + " (" + (bucket != null ? bucket.size() : 0) + ")";

                    final TextView tab = new TextView(host);
                    tab.setText(lbl);
                    tab.setTextSize(11.5f);
                    tab.setTypeface(Typeface.DEFAULT_BOLD);
                    tab.setPadding(host.dpToPx(12), host.dpToPx(6), host.dpToPx(12), host.dpToPx(6));
                    tab.setFocusable(true);
                    tab.setFocusableInTouchMode(true);
                    tab.setClickable(true);
                    GradientDrawable tabBg = new GradientDrawable();
                    tabBg.setCornerRadius(host.dpToPx(14));
                    tab.setBackground(tabBg);
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tLp.setMarginEnd(host.dpToPx(6));
                    tab.setLayoutParams(tLp);

                    tab.setOnClickListener(v -> {
                        selectedDayIdx[0] = targetDay;
                        refreshDayView.run();
                    });
                    tab.setOnFocusChangeListener((v, hasFocus) -> styleDayTabs.run());
                    tab.setOnKeyListener((v, keyCode, event) -> {
                        if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                            tab.performClick();
                            return true;
                        }
                        return false;
                    });
                    dayTabViews.add(tab);
                    dayTabsRow.addView(tab);
                }

                refreshDayView.run();

                tvSortToggle.setOnClickListener(v -> {
                    isDesc[0] = !isDesc[0];
                    tvSortToggle.setText(host.getString(isDesc[0] ? R.string.replay_sort_newest : R.string.replay_sort_oldest));
                    refreshDayView.run();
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
                svLp.height = host.dpToPx(340);
                root.addView(sv, svLp);

                TextView btnClose = new TextView(host);
                btnClose.setText(host.getString(R.string.btn_close));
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
                Toast.makeText(host, host.getString(R.string.replay_error, error != null ? error : ""), Toast.LENGTH_LONG).show();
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
            tvPlay.setText(host.getString(R.string.replay_watch_btn));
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
            tvProgTitle.setText(prog.title != null ? prog.title : host.getString(R.string.replay_default_program));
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
    private static String urlEncodeUtf8(String value) {
        if (value == null) return "";
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    static List<String> buildCatchupCandidateUrls(String serverUrl, String user, String pass,
                                                  String cleanId, String progStart,
                                                  long startMs, long stopMs, String preferredType) {
        List<String> urls = new ArrayList<>();
        if (serverUrl == null || serverUrl.trim().isEmpty() || cleanId == null || cleanId.trim().isEmpty()) {
            return urls;
        }
        String server = serverUrl.trim().replaceAll("/+$", "");
        if (!server.startsWith("http://") && !server.startsWith("https://")) {
            server = "http://" + server;
        }
        String safeUser = user != null ? user.trim() : "";
        String safePass = pass != null ? pass.trim() : "";
        String safeId = cleanId.trim();

        long durationMins = (stopMs > startMs) ? Math.max(1L, (stopMs - startMs) / (60 * 1000L)) : 60L;
        long startSec = startMs / 1000L;
        long stopSec = (stopMs > startMs) ? (stopMs / 1000L) : (startSec + durationMins * 60L);

        String rawStart = "";
        if (progStart != null && progStart.length() >= 16) {
            rawStart = progStart.substring(0, 10) + ":" + progStart.substring(11, 13) + "-" + progStart.substring(14, 16);
        }

        SimpleDateFormat sdfLocal = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
        String localFormatted = sdfLocal.format(new Date(startMs));

        SimpleDateFormat sdfUtc = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
        sdfUtc.setTimeZone(TimeZone.getTimeZone("UTC"));
        String utcFormatted = sdfUtc.format(new Date(startMs));

        String encUser = urlEncodeUtf8(safeUser);
        String encPass = urlEncodeUtf8(safePass);

        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        List<String> timeFormats = new ArrayList<>();
        if (!rawStart.isEmpty()) timeFormats.add(rawStart);
        if (!timeFormats.contains(utcFormatted)) timeFormats.add(utcFormatted);
        if (!timeFormats.contains(localFormatted)) timeFormats.add(localFormatted);

        for (String tf : timeFormats) {
            String tfDash = tf.replace(":", "-");
            String encTf = urlEncodeUtf8(tf);
            seen.add(server + "/timeshift/" + safeUser + "/" + safePass + "/" + durationMins + "/" + tf + "/" + safeId + ".ts");
            seen.add(server + "/timeshift/" + safeUser + "/" + safePass + "/" + durationMins + "/" + tf + "/" + safeId + ".m3u8");
            seen.add(server + "/streaming/timeshift.php?username=" + encUser + "&password=" + encPass + "&stream=" + safeId + "&start=" + encTf + "&duration=" + durationMins);
            seen.add(server + "/streaming/timeshift.php?username=" + safeUser + "&password=" + safePass + "&stream=" + safeId + "&start=" + tf + "&duration=" + durationMins);
            seen.add(server + "/timeshift/" + safeUser + "/" + safePass + "/" + durationMins + "/" + tfDash + "/" + safeId + ".ts");
            seen.add(server + "/timeshift/" + encUser + "/" + encPass + "/" + durationMins + "/" + tf + "/" + safeId + ".ts");
        }

        seen.add(server + "/timeshift/" + safeUser + "/" + safePass + "/" + durationMins + "/" + startSec + "/" + safeId + ".ts");
        seen.add(server + "/timeshift/" + safeUser + "/" + safePass + "/" + durationMins + "/" + startSec + "/" + safeId + ".m3u8");
        seen.add(server + "/timeshift.php?username=" + encUser + "&password=" + encPass + "&stream=" + safeId + "&start=" + urlEncodeUtf8(utcFormatted) + "&duration=" + durationMins);
        seen.add(server + "/live/" + safeUser + "/" + safePass + "/" + safeId + ".m3u8?utc=" + startSec + "&lutc=" + stopSec);

        urls.addAll(seen);
        if (preferredType != null && !preferredType.isEmpty()) {
            List<String> prioritized = new ArrayList<>();
            List<String> others = new ArrayList<>();
            for (String u : urls) {
                if (preferredType.equals(PlayerActivity.getReplayUrlType(u))) {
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
        return urls;
    }

    void playCatchupStream(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, KeoDatabase.PlaylistItem pl) {
        try {
            if (host.prePlayerSnapshot == null) {
                host.prePlayerSnapshot = host.captureCurrentFocusSnapshot();
            }
            // Extract clean numeric streamId
            String cleanId = ch.streamId != null && !ch.streamId.isEmpty() ? ch.streamId : "";
            if (cleanId.isEmpty() && ch.id != null) {
                cleanId = ch.id.replaceFirst("^.*xtream_(live|replay)_", "");
            }
            if ((cleanId.isEmpty() || !cleanId.matches("\\d+")) && ch.streamUrl != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)(?:\\.[a-zA-Z0-9]+)?(?:\\?|$)").matcher(ch.streamUrl);
                if (m.find()) cleanId = m.group(1);
            }

            SharedPreferences playerPrefs = host.getSharedPreferences("keotv_player", Context.MODE_PRIVATE);
            String plKey = (pl.id != null && !pl.id.isEmpty()) ? ("working_replay_type_" + pl.id) : "working_replay_type";
            String preferredType = playerPrefs.getString(plKey, "");
            if (preferredType.isEmpty()) {
                preferredType = playerPrefs.getString("working_replay_type", "");
            }
            if (!PlayerActivity.shouldPersistWorkingReplayType(preferredType)) {
                if ("flussonic".equals(preferredType)) {
                    playerPrefs.edit().remove(plKey).remove("working_replay_type").apply();
                }
                preferredType = "";
            }

            List<String> urls = buildCatchupCandidateUrls(
                    pl.serverUrl, pl.username, pl.password, cleanId,
                    prog.start, prog.startMs, prog.stopMs, preferredType);
            if (urls.isEmpty()) {
                Toast.makeText(host, "Impossible de construire l'URL Replay pour cette chaîne.", Toast.LENGTH_SHORT).show();
                return;
            }

            List<String> titles = new ArrayList<>();
            for (int u = 0; u < urls.size(); u++) {
                titles.add("[Replay] " + ch.name + " - " + prog.title);
            }

            PlayerActivity.pendingUrls = urls;
            PlayerActivity.pendingTitles = titles;
            PlayerActivity.pendingIndex = 0;
            PlayerActivity.pendingIsLive = false;
            PlayerActivity.pendingSingleStreamMode = true;
            PlayerActivity.pendingSeriesId = null;
            PlayerActivity.pendingPlaylistId = pl.id;
            PlayerActivity.pendingCurrentProgramTitle = prog.title;
            PlayerActivity.pendingCurrentProgramDesc = prog.desc;
            PlayerActivity.pendingCurrentProgramTime = prog.getFormattedTime();

            Intent intent = new Intent(host, PlayerActivity.class);
            host.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(host, "Erreur lecture Replay : " + LogSafe.redact(e.getMessage()), Toast.LENGTH_LONG).show();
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

        String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : (ch.id != null ? ch.id.replaceFirst("^.*xtream_(live|replay)_", "") : "");
        if ((streamId.isEmpty() || !streamId.matches("\\d+")) && ch.streamUrl != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)(?:\\.[a-zA-Z0-9]+)?(?:\\?|$)").matcher(ch.streamUrl);
            if (m.find()) streamId = m.group(1);
        }

        Toast.makeText(host, host.getString(R.string.epg_future_loading), Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(host, host.getString(R.string.epg_future_empty, ch.name), Toast.LENGTH_SHORT).show();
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
                tvTitle.setText(host.getString(R.string.epg_future_title,
                        ch.name != null ? ch.name : host.getString(R.string.tv_channel_default)));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView tvBadge = new TextView(host);
                tvBadge.setText(host.getString(R.string.epg_future_count, futureList.size()));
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
                tvSub.setText(host.getString(R.string.epg_future_subtitle));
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
                    tvDay.setText(isCurrentlyLive ? host.getString(R.string.epg_badge_live_now) : prog.getFormattedDayLabel());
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
                    tvProgTitle.setText(prog.title != null ? prog.title : host.getString(R.string.replay_default_program));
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
                btnClose.setText(host.getString(R.string.btn_close));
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
