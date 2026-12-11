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

final class PlaylistDialogs {

    private final MainActivity host;

    PlaylistDialogs(MainActivity host) {
        this.host = host;
    }

    void showLoginDialog() {
        host.showPlaylistsManagerDialog(-1);
    }
    void showPlaylistsManagerDialog() {
        host.showPlaylistsManagerDialog(-1);
    }
    void showPlaylistsManagerDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        try {
            final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
            final boolean[] suppressRestore = new boolean[]{false};

            List<KeoDatabase.PlaylistItem> playlists = host.db.getAllPlaylists();
            Map<String, int[]> countsMap = host.db.getChannelCountsByPlaylist();

            LinearLayout root = new LinearLayout(host);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(host.dpToPx(20), host.dpToPx(18), host.dpToPx(20), host.dpToPx(16));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(host.dpToPx(16));
            rootBg.setStroke(host.dpToPx(1), 0xFF334155);
            root.setBackground(rootBg);

            // Header Row
            LinearLayout headerRow = new LinearLayout(host);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(host);
            tvTitle.setText(host.getString(R.string.pl_title, playlists.size()));
            tvTitle.setTextSize(16.5f);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setTextColor(Color.WHITE);
            headerRow.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            final AlertDialog dialog = new AlertDialog.Builder(host).setView(root).create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            Button btnSyncAll = createSmallActionButton(host.getString(R.string.pl_sync_all), 0xFF0284C7, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                host.triggerSync();
            });
            headerRow.addView(btnSyncAll);

            Button btnCloud = createSmallActionButton(host.getString(R.string.pl_cloud_btn), 0xFF1E293B, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                host.showCloudSyncDialog(returnToSettingsIndex);
            });
            LinearLayout.LayoutParams cloudLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cloudLp.setMarginStart(host.dpToPx(8));
            headerRow.addView(btnCloud, cloudLp);
            root.addView(headerRow);

            TextView tvSub = new TextView(host);
            tvSub.setText(host.getString(R.string.pl_sub));
            tvSub.setTextColor(0xFF94A3B8);
            tvSub.setTextSize(11.5f);
            tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
            root.addView(tvSub);

            ScrollView sv = new ScrollView(host);
            LinearLayout listLayout = new LinearLayout(host);
            listLayout.setOrientation(LinearLayout.VERTICAL);

            if (playlists.isEmpty()) {
                TextView emptyTv = new TextView(host);
                emptyTv.setText(host.getString(R.string.pl_empty));
                emptyTv.setTextColor(0xFFCBD5E1);
                emptyTv.setTextSize(12.5f);
                emptyTv.setPadding(host.dpToPx(12), host.dpToPx(18), host.dpToPx(12), host.dpToPx(18));
                listLayout.addView(emptyTv);
            } else {
                for (final KeoDatabase.PlaylistItem pl : playlists) {
                    int accent = PlaylistManager.parseColorSafe(pl.colorHex);
                    boolean isM3u = "m3u".equalsIgnoreCase(pl.type);
                    int[] c = countsMap.get(pl.id);

                    LinearLayout card = new LinearLayout(host);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(host.dpToPx(14), host.dpToPx(12), host.dpToPx(14), host.dpToPx(12));
                    GradientDrawable cardBg = new GradientDrawable();
                    cardBg.setColor(pl.enabled ? 0xFF162238 : 0xFF111827);
                    cardBg.setCornerRadius(host.dpToPx(12));
                    cardBg.setStroke(host.dpToPx(1), pl.enabled ? PlaylistManager.withAlpha(accent, 140) : 0xFF334155);
                    card.setBackground(cardBg);

                    // Top info row
                    LinearLayout topInfo = new LinearLayout(host);
                    topInfo.setOrientation(LinearLayout.HORIZONTAL);
                    topInfo.setGravity(Gravity.CENTER_VERTICAL);

                    View dot = new View(host);
                    GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    dotBg.setColor(accent);
                    dot.setBackground(dotBg);
                    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(host.dpToPx(10), host.dpToPx(10));
                    dotLp.setMarginEnd(host.dpToPx(8));
                    topInfo.addView(dot, dotLp);

                    TextView tvName = new TextView(host);
                    tvName.setText((pl.name != null && !pl.name.isEmpty()) ? pl.name : host.getString(R.string.pl_default_name));
                    tvName.setTextColor(pl.enabled ? Color.WHITE : 0xFF94A3B8);
                    tvName.setTextSize(14f);
                    tvName.setTypeface(Typeface.DEFAULT_BOLD);
                    topInfo.addView(tvName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                    TextView tvTypeBadge = new TextView(host);
                    tvTypeBadge.setText(isM3u ? "M3U" : "XTREAM");
                    tvTypeBadge.setTextColor(accent);
                    tvTypeBadge.setTextSize(10f);
                    tvTypeBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    tvTypeBadge.setPadding(host.dpToPx(6), host.dpToPx(2), host.dpToPx(6), host.dpToPx(2));
                    tvTypeBadge.setBackgroundColor(PlaylistManager.withAlpha(accent, 40));
                    topInfo.addView(tvTypeBadge);

                    TextView tvStateBadge = new TextView(host);
                    tvStateBadge.setText(host.getString(pl.enabled ? R.string.pl_state_active : R.string.pl_state_disabled));
                    tvStateBadge.setTextColor(pl.enabled ? 0xFF34D399 : 0xFF94A3B8);
                    tvStateBadge.setTextSize(10.5f);
                    tvStateBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    stLp.setMarginStart(host.dpToPx(8));
                    topInfo.addView(tvStateBadge, stLp);
                    card.addView(topInfo);

                    // Details line
                    String urlShown = isM3u ? (pl.m3uUrl != null && !pl.m3uUrl.isEmpty() ? pl.m3uUrl : pl.serverUrl) : pl.serverUrl;
                    StringBuilder sub = new StringBuilder();
                    sub.append(urlShown != null ? urlShown : "");
                    if (c != null) {
                        sub.append("  •  ").append(c[0]).append(" TV, ").append(c[1]).append(" films");
                        if (!isM3u) sub.append(", ").append(c[2]).append(" séries");
                    }
                    if (!isM3u && pl.expDate != null && !pl.expDate.isEmpty()) {
                        sub.append("  •  Exp: ").append(pl.expDate);
                    } else if (isM3u && pl.epgUrl != null && !pl.epgUrl.isEmpty()) {
                        sub.append("  •  EPG XMLTV configuré");
                    }
                    TextView tvMeta = new TextView(host);
                    tvMeta.setText(sub.toString());
                    tvMeta.setTextColor(0xFF94A3B8);
                    tvMeta.setTextSize(11f);
                    tvMeta.setMaxLines(2);
                    tvMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    tvMeta.setPadding(0, host.dpToPx(4), 0, host.dpToPx(8));
                    card.addView(tvMeta);

                    // Actions row
                    LinearLayout actRow = new LinearLayout(host);
                    actRow.setOrientation(LinearLayout.HORIZONTAL);
                    actRow.setGravity(Gravity.CENTER_VERTICAL);

                    Button btnSyncOne = createSmallActionButton(host.getString(R.string.pl_sync_one), 0xFF0369A1, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        if (!pl.enabled) {
                            host.db.setPlaylistEnabled(pl.id, true);
                        }
                        host.triggerSyncSingle(pl);
                    });
                    actRow.addView(btnSyncOne);

                    Button btnEdit = createSmallActionButton(host.getString(R.string.pl_edit), 0xFF1E293B, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        showAddOrEditPlaylistDialog(pl, returnToSettingsIndex);
                    });
                    LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    mLp.setMarginStart(host.dpToPx(6));
                    actRow.addView(btnEdit, mLp);

                    Button btnToggle = createSmallActionButton(host.getString(pl.enabled ? R.string.pl_disable : R.string.pl_enable), 0xFF1E293B, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        host.db.setPlaylistEnabled(pl.id, !pl.enabled);
                        host.refreshPlaylistCacheAndPills();
                        host.loadLocalData();
                        host.pushAccountsToCloud(false);
                        host.showPlaylistsManagerDialog(returnToSettingsIndex);
                    });
                    actRow.addView(btnToggle, new LinearLayout.LayoutParams(mLp));

                    Button btnDel = createSmallActionButton(host.getString(R.string.pl_delete), 0xFF7F1D1D, v -> {
                        new AlertDialog.Builder(host)
                                .setTitle(host.getString(R.string.pl_del_title, pl.name))
                                .setMessage(host.getString(R.string.pl_del_msg))
                                .setPositiveButton(host.getString(R.string.pl_delete).replace("🗑 ", ""), (d2, w2) -> {
                                    suppressRestore[0] = true;
                                    dialog.dismiss();
                                    host.db.deletePlaylist(pl.id);
                                    if (pl.id.equals(host.selectedPlaylistFilterId)) host.selectedPlaylistFilterId = null;
                                    host.refreshPlaylistCacheAndPills();
                                    host.loadLocalData();
                                    host.pushAccountsToCloud(false);
                                    host.showPlaylistsManagerDialog(returnToSettingsIndex);
                                })
                                .setNegativeButton(host.getString(R.string.btn_cancel), null)
                                .show();
                    });
                    actRow.addView(btnDel, new LinearLayout.LayoutParams(mLp));
                    card.addView(actRow);

                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cLp.bottomMargin = host.dpToPx(10);
                    listLayout.addView(card, cLp);
                }
            }

            sv.addView(listLayout);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
            root.addView(sv, svLp);

            // Bottom Footer Buttons
            LinearLayout footer = new LinearLayout(host);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.topMargin = host.dpToPx(10);

            Button btnAdd = createSmallActionButton(host.getString(R.string.pl_add_btn), 0xFF0284C7, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                showAddOrEditPlaylistDialog(null, returnToSettingsIndex);
            });
            footer.addView(btnAdd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            Button btnClose = createSmallActionButton(host.getString(R.string.btn_close), 0xFF1E293B, v -> dialog.dismiss());
            LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clLp.setMarginStart(host.dpToPx(10));
            footer.addView(btnClose, clLp);
            root.addView(footer, fLp);

            dialog.setOnDismissListener(d -> {
                if (suppressRestore[0]) return;
                if (returnToSettingsIndex >= 0) {
                    host.showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    host.restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setLayout(
                        Math.min(host.getResources().getDisplayMetrics().widthPixels - host.dpToPx(32), host.dpToPx(720)),
                        Math.min(host.getResources().getDisplayMetrics().heightPixels - host.dpToPx(32), host.dpToPx(560)));
            }
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show playlists manager dialog", t);
        }
    }

    private Button createSmallActionButton(String text, final int bgColor, View.OnClickListener listener) {
        final Button btn = new Button(host);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(11f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setAllCaps(false);
        btn.setMinHeight(host.dpToPx(34));
        btn.setMinimumHeight(host.dpToPx(34));
        btn.setPadding(host.dpToPx(10), host.dpToPx(4), host.dpToPx(10), host.dpToPx(4));
        btn.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(host.dpToPx(8));
        bg.setStroke(host.dpToPx(1), 0xFF334155);
        btn.setBackground(bg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) v.getBackground();
            d.setStroke(host.dpToPx(hasFocus ? 2 : 1), hasFocus ? Color.WHITE : 0xFF334155);
        });
        btn.setOnClickListener(listener);
        return btn;
    }
    void showAddOrEditPlaylistDialog(final KeoDatabase.PlaylistItem existing, final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;
        try {
            final boolean isEdit = (existing != null);
            final String[] selectedType = new String[]{(isEdit && "m3u".equalsIgnoreCase(existing.type)) ? "m3u" : "xtream"};
            final String[] selectedColor = new String[]{isEdit && existing.colorHex != null
                    ? existing.colorHex : PlaylistManager.pickNextColor(host.db.getAllPlaylists())};
            final boolean[] suppressReturn = new boolean[]{false};

            ScrollView sv = new ScrollView(host);
            LinearLayout layout = new LinearLayout(host);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(host.dpToPx(22), host.dpToPx(18), host.dpToPx(22), host.dpToPx(16));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(host.dpToPx(14));
            layout.setBackground(rootBg);
            sv.addView(layout);

            // Type toggle row: Xtream Codes vs Playlist M3U
            LinearLayout typeRow = new LinearLayout(host);
            typeRow.setOrientation(LinearLayout.HORIZONTAL);
            final Button btnTypeXtream = createSmallActionButton(host.getString(R.string.pl_xtream_btn), 0xFF0284C7, null);
            final Button btnTypeM3u = createSmallActionButton(host.getString(R.string.pl_m3u_btn), 0xFF1E293B, null);
            LinearLayout.LayoutParams tLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tLp1.setMarginEnd(host.dpToPx(6));
            LinearLayout.LayoutParams tLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            typeRow.addView(btnTypeXtream, tLp1);
            typeRow.addView(btnTypeM3u, tLp2);
            layout.addView(typeRow);

            final EditText etName = new EditText(host);
            etName.setHint(host.getString(R.string.pl_name_hint));
            etName.setText(isEdit && existing.name != null ? existing.name : "");
            etName.setTextColor(Color.WHITE);
            etName.setHintTextColor(0xFF94A3B8);
            etName.setTextSize(13f);
            layout.addView(etName);

            // Color swatch picker
            TextView tvColorLbl = new TextView(host);
            tvColorLbl.setText(host.getString(R.string.pl_color_lbl));
            tvColorLbl.setTextColor(0xFF94A3B8);
            tvColorLbl.setTextSize(11f);
            tvColorLbl.setPadding(0, host.dpToPx(8), 0, host.dpToPx(4));
            layout.addView(tvColorLbl);

            LinearLayout colorRow = new LinearLayout(host);
            colorRow.setOrientation(LinearLayout.HORIZONTAL);
            final List<View> swatchViews = new ArrayList<>();
            for (final String hex : PlaylistManager.PALETTE) {
                final View swatch = new View(host);
                swatch.setFocusable(true);
                swatch.setClickable(true);
                final int cInt = PlaylistManager.parseColorSafe(hex);
                GradientDrawable swBg = new GradientDrawable();
                swBg.setShape(GradientDrawable.OVAL);
                swBg.setColor(cInt);
                swBg.setStroke(host.dpToPx(hex.equalsIgnoreCase(selectedColor[0]) ? 3 : 1),
                        hex.equalsIgnoreCase(selectedColor[0]) ? Color.WHITE : 0xFF334155);
                swatch.setBackground(swBg);
                swatch.setTag(hex);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(host.dpToPx(26), host.dpToPx(26));
                sLp.setMarginEnd(host.dpToPx(10));
                swatch.setOnClickListener(v -> {
                    selectedColor[0] = hex;
                    for (View svItem : swatchViews) {
                        boolean sel = hex.equalsIgnoreCase((String) svItem.getTag());
                        GradientDrawable d = (GradientDrawable) svItem.getBackground();
                        d.setStroke(host.dpToPx(sel ? 3 : 1), sel ? Color.WHITE : 0xFF334155);
                    }
                });
                swatch.setOnFocusChangeListener((v, hasFocus) -> {
                    boolean sel = hex.equalsIgnoreCase(selectedColor[0]);
                    GradientDrawable d = (GradientDrawable) v.getBackground();
                    d.setStroke(host.dpToPx(hasFocus || sel ? 3 : 1), (hasFocus || sel) ? Color.WHITE : 0xFF334155);
                });
                swatchViews.add(swatch);
                colorRow.addView(swatch, sLp);
            }
            layout.addView(colorRow);

            // Xtream fields container
            final LinearLayout xtreamContainer = new LinearLayout(host);
            xtreamContainer.setOrientation(LinearLayout.VERTICAL);

            final EditText etUrl = new EditText(host);
            etUrl.setHint(host.getString(R.string.pl_url_hint));
            etUrl.setText(isEdit && existing.serverUrl != null && !"m3u".equalsIgnoreCase(existing.type) ? existing.serverUrl : "");
            etUrl.setTextColor(Color.WHITE);
            etUrl.setHintTextColor(0xFF94A3B8);
            etUrl.setTextSize(13f);
            xtreamContainer.addView(etUrl);

            final EditText etUser = new EditText(host);
            etUser.setHint(host.getString(R.string.pl_user_hint));
            etUser.setText(isEdit && existing.username != null ? existing.username : "");
            etUser.setTextColor(Color.WHITE);
            etUser.setHintTextColor(0xFF94A3B8);
            etUser.setTextSize(13f);
            xtreamContainer.addView(etUser);

            final EditText etPass = new EditText(host);
            etPass.setHint(host.getString(R.string.pl_pass_hint));
            etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etPass.setText(isEdit && existing.password != null ? existing.password : "");
            etPass.setTextColor(Color.WHITE);
            etPass.setHintTextColor(0xFF94A3B8);
            etPass.setTextSize(13f);
            xtreamContainer.addView(etPass);
            layout.addView(xtreamContainer);

            // M3U fields container
            final LinearLayout m3uContainer = new LinearLayout(host);
            m3uContainer.setOrientation(LinearLayout.VERTICAL);

            final EditText etM3uUrl = new EditText(host);
            etM3uUrl.setHint(host.getString(R.string.pl_m3u_hint));
            String preM3u = "";
            if (isEdit && "m3u".equalsIgnoreCase(existing.type)) {
                preM3u = (existing.m3uUrl != null && !existing.m3uUrl.isEmpty()) ? existing.m3uUrl : (existing.serverUrl != null ? existing.serverUrl : "");
            }
            etM3uUrl.setText(preM3u);
            etM3uUrl.setTextColor(Color.WHITE);
            etM3uUrl.setHintTextColor(0xFF94A3B8);
            etM3uUrl.setTextSize(13f);
            m3uContainer.addView(etM3uUrl);

            final EditText etEpgUrl = new EditText(host);
            etEpgUrl.setHint(host.getString(R.string.pl_epg_hint));
            etEpgUrl.setText(isEdit && existing.epgUrl != null ? existing.epgUrl : "");
            etEpgUrl.setTextColor(Color.WHITE);
            etEpgUrl.setHintTextColor(0xFF94A3B8);
            etEpgUrl.setTextSize(13f);
            m3uContainer.addView(etEpgUrl);
            layout.addView(m3uContainer);

            // HTTP Security warning
            final TextView tvHttpWarn = new TextView(host);
            tvHttpWarn.setText(host.getString(R.string.pl_http_warn));
            tvHttpWarn.setTextColor(0xFFFBBF24);
            tvHttpWarn.setTextSize(11f);
            tvHttpWarn.setPadding(0, host.dpToPx(6), 0, host.dpToPx(6));
            layout.addView(tvHttpWarn);

            final Runnable syncModeUi = () -> {
                boolean isM3uMode = "m3u".equals(selectedType[0]);
                xtreamContainer.setVisibility(isM3uMode ? View.GONE : View.VISIBLE);
                m3uContainer.setVisibility(isM3uMode ? View.VISIBLE : View.GONE);
                ((GradientDrawable) btnTypeXtream.getBackground()).setColor(isM3uMode ? 0xFF1E293B : 0xFF0284C7);
                ((GradientDrawable) btnTypeM3u.getBackground()).setColor(isM3uMode ? 0xFF0284C7 : 0xFF1E293B);
                String u = (isM3uMode ? etM3uUrl.getText() : etUrl.getText()).toString().trim().toLowerCase(Locale.ROOT);
                tvHttpWarn.setVisibility(!u.isEmpty() && !u.startsWith("https://") ? View.VISIBLE : View.GONE);
            };
            syncModeUi.run();

            btnTypeXtream.setOnClickListener(v -> {
                selectedType[0] = "xtream";
                syncModeUi.run();
            });
            btnTypeM3u.setOnClickListener(v -> {
                selectedType[0] = "m3u";
                syncModeUi.run();
            });
            TextWatcher httpWatcher = new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) { syncModeUi.run(); }
            };
            etUrl.addTextChangedListener(httpWatcher);
            etM3uUrl.addTextChangedListener(httpWatcher);

            AlertDialog dlg = new AlertDialog.Builder(host)
                    .setTitle(host.getString(isEdit ? R.string.pl_edit_title : R.string.pl_add_title))
                    .setView(sv)
                    .setPositiveButton(host.getString(R.string.pl_save_sync_btn), (d, w) -> {
                        boolean isM3uMode = "m3u".equals(selectedType[0]);
                        String name = etName.getText().toString().trim();
                        KeoDatabase.PlaylistItem item = new KeoDatabase.PlaylistItem();
                        item.id = isEdit ? existing.id : (host.db.getAllPlaylists().isEmpty() && !isM3uMode ? "active_xtream" : PlaylistManager.generatePlaylistId());
                        item.type = selectedType[0];
                        item.colorHex = selectedColor[0];
                        item.enabled = !isEdit || existing.enabled;
                        item.sortOrder = isEdit ? existing.sortOrder : host.db.getAllPlaylists().size();

                        if (isM3uMode) {
                            String m3u = etM3uUrl.getText().toString().trim();
                            if (m3u.isEmpty()) {
                                Toast.makeText(host, host.getString(R.string.pl_err_m3u_req), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            item.name = name.isEmpty() ? "Playlist M3U" : name;
                            item.serverUrl = m3u;
                            item.m3uUrl = m3u;
                            item.epgUrl = etEpgUrl.getText().toString().trim();
                            item.username = "";
                            item.password = "";
                        } else {
                            String url = etUrl.getText().toString().trim();
                            String user = etUser.getText().toString().trim();
                            String pass = etPass.getText().toString().trim();
                            if (url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                                Toast.makeText(host, host.getString(R.string.pl_err_xtream_req), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            item.name = name.isEmpty() ? host.getString(R.string.main_default_subscription) : name;
                            item.serverUrl = url;
                            item.username = user;
                            item.password = pass;
                        }

                        suppressReturn[0] = true;
                        host.db.savePlaylist(item);
                        host.refreshPlaylistCacheAndPills();
                        host.pushAccountsToCloud(false);
                        host.triggerSyncSingle(item);
                    })
                    .setNegativeButton(host.getString(R.string.btn_back), null)
                    .create();
            dlg.setOnDismissListener(d -> {
                if (!suppressReturn[0]) {
                    host.showPlaylistsManagerDialog(returnToSettingsIndex);
                }
            });
            dlg.show();
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show add/edit playlist dialog", t);
        }
    }
}
