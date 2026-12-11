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

final class CloudSyncController {

    private final MainActivity host;
    private long lastSilentSyncMs = 0L;

    CloudSyncController(MainActivity host) {
        this.host = host;
    }

    void showCloudSyncDialog() {
        host.showCloudSyncDialog(-1);
    }
    void showCloudSyncDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        try {
            final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
            final SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
            final String lastUser = prefs.getString("cloud_username", "");
            final boolean hasSession = CloudSyncManager.hasActiveSession(host);

            LinearLayout layout = new LinearLayout(host);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(36, 24, 36, 24);

            TextView tvInfo = new TextView(host);
            String infoText = hasSession
                    ? host.getString(R.string.cloud_session_active_fmt, lastUser)
                    : host.getString(R.string.cloud_session_intro);
            tvInfo.setText(infoText);
            tvInfo.setTextColor(0xFFCBD5E1);
            tvInfo.setTextSize(12);
            tvInfo.setPadding(0, 0, 0, 16);
            layout.addView(tvInfo);

            final EditText etUser = new EditText(host);
            etUser.setHint(host.getString(R.string.cloud_email_hint));
            etUser.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            etUser.setText(lastUser);
            etUser.setTextColor(0xFFFFFFFF);
            etUser.setHintTextColor(0xFF94A3B8);
            etUser.setTextSize(13);
            layout.addView(etUser);

            final EditText etPass = new EditText(host);
            etPass.setHint(host.getString(hasSession ? R.string.cloud_pass_optional_hint : R.string.cloud_pass_min_hint));
            etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etPass.setTextColor(0xFFFFFFFF);
            etPass.setHintTextColor(0xFF94A3B8);
            etPass.setTextSize(13);
            layout.addView(etPass);

            final Button btnSignUp = new Button(host);
            btnSignUp.setText(host.getString(R.string.cloud_signup_btn));
            btnSignUp.setTextColor(0xFFFFFFFF);
            btnSignUp.setBackgroundColor(0xFF1E293B);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btnLp.topMargin = host.dpToPx(12);
            btnSignUp.setLayoutParams(btnLp);
            layout.addView(btnSignUp);

            final AlertDialog dialog = new AlertDialog.Builder(host)
                    .setTitle(host.getString(R.string.cloud_title))
                    .setView(layout)
                    .setPositiveButton(host.getString(R.string.cloud_login_restore_btn), (d, which) -> {
                        String ident = etUser.getText().toString().trim();
                        String pass = etPass.getText().toString().trim();

                        if (!pass.isEmpty()) {
                            if (ident.isEmpty() || !ident.contains("@")) {
                                Toast.makeText(host, host.getString(R.string.cloud_err_email), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            host.pullAccountsFromCloud(ident, pass);
                        } else if (hasSession) {
                            host.pullAccountsFromCloud(lastUser, "");
                        } else {
                            Toast.makeText(host, host.getString(R.string.cloud_err_creds), Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNeutralButton(host.getString(R.string.cloud_backup_btn), (d, which) -> {
                        final String ident = etUser.getText().toString().trim();
                        final String pass = etPass.getText().toString().trim();
                        if (!pass.isEmpty()) {
                            if (ident.isEmpty() || !ident.contains("@")) {
                                Toast.makeText(host, host.getString(R.string.cloud_err_email), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            Toast.makeText(host, host.getString(R.string.cloud_connecting), Toast.LENGTH_SHORT).show();
                            CloudSyncManager.runAsync(() -> {
                                String[] authRes = CloudSyncManager.authenticate(host, ident, pass, false);
                                if (authRes[0] == null) {
                                    host.runOnUiThread(() -> Toast.makeText(host, host.getString(R.string.cloud_login_fail, authRes[2]), Toast.LENGTH_LONG).show());
                                    return;
                                }
                                host.pushAccountsToCloud(true);
                            });
                        } else if (hasSession) {
                            Toast.makeText(host, host.getString(R.string.cloud_pushing), Toast.LENGTH_SHORT).show();
                            host.pushAccountsToCloud(true);
                        } else {
                            Toast.makeText(host, host.getString(R.string.cloud_connect_first), Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton(host.getString(R.string.btn_cancel), null)
                    .create();

            btnSignUp.setOnClickListener(v -> {
                String ident = etUser.getText().toString().trim();
                String pass = etPass.getText().toString().trim();
                if (ident.isEmpty() || !ident.contains("@")) {
                    Toast.makeText(host, host.getString(R.string.cloud_err_email), Toast.LENGTH_SHORT).show();
                    return;
                }
                if (pass.length() < 6) {
                    Toast.makeText(host, host.getString(R.string.cloud_err_pass_len), Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                signUpAndSyncCloud(ident, pass);
            });

            dialog.setOnDismissListener(d -> {
                if (returnToSettingsIndex >= 0) {
                    host.showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    host.restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show cloud sync dialog", t);
        }
    }

    private void signUpAndSyncCloud(final String email, final String password) {
        if (host.tvStatusBadge != null) host.tvStatusBadge.setText(host.getString(R.string.cloud_creating_badge));
        Toast.makeText(host, host.getString(R.string.cloud_creating_toast, email), Toast.LENGTH_SHORT).show();
        CloudSyncManager.runAsync(() -> {
            String[] authRes = CloudSyncManager.authenticate(host, email, password, true);
            if ("CONFIRM_EMAIL".equals(authRes[2])) {
                host.runOnUiThread(() -> {
                    if (host.tvStatusBadge != null) host.tvStatusBadge.setText(host.getString(R.string.cloud_confirm_badge));
                    Toast.makeText(host, host.getString(R.string.cloud_confirm_toast), Toast.LENGTH_LONG).show();
                });
                return;
            }
            if (authRes[0] == null) {
                final String errMsg = authRes[2];
                host.runOnUiThread(() -> {
                    if (host.tvStatusBadge != null) host.tvStatusBadge.setText(host.getString(R.string.cloud_create_err_badge));
                    Toast.makeText(host, host.getString(R.string.cloud_create_fail, errMsg), Toast.LENGTH_LONG).show();
                });
                return;
            }
            host.runOnUiThread(() -> {
                if (host.tvHeaderSyncInfo != null) {
                    host.tvHeaderSyncInfo.setText("☁️ " + email.trim().toLowerCase());
                }
                Toast.makeText(host, host.getString(R.string.cloud_created_saving), Toast.LENGTH_SHORT).show();
            });
            host.pushAccountsToCloud(true);
        });
    }

    private void applyCloudSettingsJson(JsonObject setObj) {
        if (setObj == null) return;
        try {
            SharedPreferences.Editor pe = host.getSharedPreferences("keotv_player_prefs", Context.MODE_PRIVATE).edit();
            if (setObj.has("hw_accel") && !setObj.get("hw_accel").isJsonNull()) pe.putBoolean("hw_accel", setObj.get("hw_accel").getAsBoolean());
            if (setObj.has("buffer_sec") && !setObj.get("buffer_sec").isJsonNull()) pe.putString("buffer_sec", setObj.get("buffer_sec").getAsString());
            if (setObj.has("osd_timeout_sec") && !setObj.get("osd_timeout_sec").isJsonNull()) pe.putString("osd_timeout_sec", setObj.get("osd_timeout_sec").getAsString());
            if (setObj.has("epg_position") && !setObj.get("epg_position").isJsonNull()) pe.putString("epg_position", setObj.get("epg_position").getAsString());
            pe.apply();

            SharedPreferences.Editor ke = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE).edit();
            if (setObj.has("font_scale") && !setObj.get("font_scale").isJsonNull()) {
                float fs = setObj.get("font_scale").getAsFloat();
                if (fs >= 0.75f && fs <= 1.5f) {
                    ke.putFloat("pref_font_scale", fs);
                }
            }
            if (setObj.has("app_lang") && !setObj.get("app_lang").isJsonNull()) {
                ke.putString(AppLocale.PREF_APP_LANG, AppLocale.normalizeLang(setObj.get("app_lang").getAsString()));
            }
            if (setObj.has("show_favorites_category") && !setObj.get("show_favorites_category").isJsonNull()) {
                ke.putBoolean("pref_show_favorites_category", setObj.get("show_favorites_category").getAsBoolean());
            }
            if (setObj.has("show_for_you") && !setObj.get("show_for_you").isJsonNull()) {
                ke.putBoolean("pref_show_for_you", setObj.get("show_for_you").getAsBoolean());
            }
            ke.apply();
        } catch (Exception ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
    }
    JsonObject gatherLocalSettingsJson() {
        SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        SharedPreferences playerPrefs = host.getSharedPreferences("keotv_player_prefs", Context.MODE_PRIVATE);
        JsonObject settingsObj = new JsonObject();
        settingsObj.addProperty("hw_accel", playerPrefs.getBoolean("hw_accel", true));
        settingsObj.addProperty("buffer_sec", playerPrefs.getString("buffer_sec", "15"));
        settingsObj.addProperty("osd_timeout_sec", playerPrefs.getString("osd_timeout_sec", "5000"));
        settingsObj.addProperty("epg_position", playerPrefs.getString("epg_position", "bottom"));
        settingsObj.addProperty("font_scale", prefs.getFloat("pref_font_scale", 1.0f));
        settingsObj.addProperty("app_lang", AppLocale.getSavedLanguage(host));
        settingsObj.addProperty("show_favorites_category", prefs.getBoolean("pref_show_favorites_category", true));
        settingsObj.addProperty("show_for_you", prefs.getBoolean("pref_show_for_you", true));
        return settingsObj;
    }
    void pullAccountsFromCloud(final String ident, final String password) {
        if (host.tvStatusBadge != null) host.tvStatusBadge.setText("⏳ Connexion...");
        Toast.makeText(host, "Connexion sécurisée pour '" + (ident != null ? ident : "") + "'...", Toast.LENGTH_SHORT).show();

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session;
                if (password != null && !password.trim().isEmpty()) {
                    String[] authRes = CloudSyncManager.authenticate(host, ident, password, false);
                    if (authRes[0] == null) {
                        final String errMsg = authRes[2];
                        host.runOnUiThread(() -> {
                            if (host.tvStatusBadge != null) host.tvStatusBadge.setText("❌ Refusé");
                            Toast.makeText(host, "❌ Connexion échouée : " + errMsg, Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                    session = new String[]{authRes[0], authRes[1]};
                } else {
                    session = CloudSyncManager.ensureValidSession(host, false);
                    if (session == null) {
                        host.runOnUiThread(() -> {
                            if (host.tvStatusBadge != null) host.tvStatusBadge.setText("🔒 Requis");
                            Toast.makeText(host, "Session expirée, veuillez saisir votre mot de passe.", Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                }

                String cleanIdent = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE).getString("cloud_username", ident != null ? ident.trim().toLowerCase() : "");
                JsonArray arr = CloudSyncManager.fetchUserProfile(host, session);
                if (arr.size() == 0) {
                    final KeoDatabase.PlaylistItem localPl = host.db != null ? host.db.getActivePlaylist() : null;
                    host.runOnUiThread(() -> {
                        if (host.tvHeaderSyncInfo != null && !cleanIdent.isEmpty()) {
                            host.tvHeaderSyncInfo.setText("☁️ " + cleanIdent);
                        }
                        if (host.tvStatusBadge != null) host.tvStatusBadge.setText("⚠️ Vide");
                        if (localPl != null && localPl.serverUrl != null && !localPl.serverUrl.isEmpty()) {
                            Toast.makeText(host, "Compte vide dans le Cloud : envoi de votre sauvegarde locale...", Toast.LENGTH_LONG).show();
                            host.pushAccountsToCloud(true);
                        } else {
                            Toast.makeText(host, "Compte connecté, mais aucune sauvegarde n'existe encore dans le Cloud.", Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }

                JsonObject userObj = arr.get(0).getAsJsonObject();

                // 1. Restore All Playlists if present (multi-account support)
                boolean hasRestoredPlaylist = false;
                JsonArray playlists = userObj.has("playlists") && userObj.get("playlists").isJsonArray()
                        ? userObj.getAsJsonArray("playlists") : null;
                if (playlists != null && playlists.size() > 0) {
                    List<KeoDatabase.PlaylistItem> cloudPls = PlaylistManager.fromJsonArray(playlists);
                    if (!cloudPls.isEmpty()) {
                        Set<String> keepIds = new HashSet<>();
                        for (int i = 0; i < cloudPls.size(); i++) {
                            KeoDatabase.PlaylistItem cp = cloudPls.get(i);
                            cp.sortOrder = i;
                            host.db.savePlaylist(cp);
                            keepIds.add(cp.id);
                        }
                        for (KeoDatabase.PlaylistItem existingPl : host.db.getAllPlaylists()) {
                            if (existingPl != null && existingPl.id != null && !keepIds.contains(existingPl.id)) {
                                host.db.deletePlaylist(existingPl.id);
                            }
                        }
                        hasRestoredPlaylist = true;
                    }
                }

                // 2. Restore Favorites (persisted in cloud_pending_favorites if channels not yet downloaded)
                List<String> favList = MainActivity.parseIdListFromJson(userObj, "favorites");
                if (!favList.isEmpty()) {
                    host.db.restoreFavorites(favList);
                }

                // 3. Restore Hidden Bouquets & Hidden Channels
                List<String> hiddenGroups = MainActivity.parseIdListFromJson(userObj, "hidden_groups");
                if (!hiddenGroups.isEmpty()) {
                    host.db.restoreHiddenCategories(hiddenGroups);
                }
                List<String> hiddenChannels = MainActivity.parseIdListFromJson(userObj, "hidden_channels");
                if (!hiddenChannels.isEmpty()) {
                    host.db.restoreHiddenChannels(hiddenChannels);
                }

                // 4. Restore Watched Positions from Cloud (supports JsonObject and JsonArray)
                int restoredPosCount = 0;
                if (userObj.has("watched_positions") && !userObj.get("watched_positions").isJsonNull()) {
                    try {
                        JsonElement wpEl = userObj.get("watched_positions");
                        SharedPreferences posPrefs = host.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                        String localJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                        org.json.JSONObject root = new org.json.JSONObject(localJson);

                        if (wpEl.isJsonObject()) {
                            org.json.JSONObject cloudObj = new org.json.JSONObject(wpEl.toString());
                            java.util.Iterator<String> it = cloudObj.keys();
                            while (it.hasNext()) {
                                String key = it.next();
                                root.put(key, cloudObj.get(key));
                                restoredPosCount++;
                            }
                        } else if (wpEl.isJsonArray()) {
                            JsonArray wpArr = wpEl.getAsJsonArray();
                            for (int i = 0; i < wpArr.size(); i++) {
                                if (wpArr.get(i).isJsonObject()) {
                                    JsonObject item = wpArr.get(i).getAsJsonObject();
                                    String u = item.has("url") ? item.get("url").getAsString() : "";
                                    if (!u.isEmpty()) {
                                        root.put(u, new org.json.JSONObject(item.toString()));
                                        restoredPosCount++;
                                    }
                                }
                            }
                        }
                        posPrefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, root.toString()).apply();
                    } catch (Exception posEx) {
                        LogSafe.w(MainActivity.TAG, "Error restoring positions", posEx);
                    }
                }

                // 5. Restore settings from Cloud
                if (userObj.has("settings") && userObj.get("settings").isJsonObject()) {
                    applyCloudSettingsJson(userObj.getAsJsonObject("settings"));
                }

                final int fFavTotal = favList.size();
                final int fRestoredPos = restoredPosCount;
                final boolean fSyncPlaylist = hasRestoredPlaylist;

                host.runOnUiThread(() -> {
                    host.refreshPlaylistCacheAndPills();
                    if (host.tvHeaderSyncInfo != null && host.db.getEnabledPlaylists().size() < 2) {
                        host.tvHeaderSyncInfo.setText("☁️ " + cleanIdent + " (Synchronisé)");
                    }
                    if (host.tvStatusBadge != null) host.tvStatusBadge.setText("☁️ Connecté");
                    Toast.makeText(host,
                            "☁️ Cloud restauré (" + fFavTotal + " favoris & " + fRestoredPos + " positions)",
                            Toast.LENGTH_LONG).show();
                    if (fSyncPlaylist) {
                        host.triggerSync();
                    } else {
                        if (host.db != null) host.db.applyPendingCloudState();
                        host.loadLocalData();
                    }
                });

            } catch (Exception e) {
                final String err = e.getMessage() != null ? LogSafe.redact(e.getMessage()) : "Erreur inconnue";
                host.runOnUiThread(() -> {
                    if (host.tvStatusBadge != null) host.tvStatusBadge.setText("❌ Erreur");
                    Toast.makeText(host, "Erreur de rapatriement : " + err, Toast.LENGTH_LONG).show();
                });
            }
        });
    }
    void pushAccountsToCloud(final boolean showToast) {
        final SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        final String email = prefs.getString("cloud_username", "");
        if (email.isEmpty()) {
            if (showToast) {
                host.runOnUiThread(() -> Toast.makeText(host, "Connectez-vous d'abord à votre compte Cloud pour sauvegarder.", Toast.LENGTH_SHORT).show());
            }
            return;
        }

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session = CloudSyncManager.ensureValidSession(host, false);
                if (session == null) {
                    if (showToast) {
                        host.runOnUiThread(() -> Toast.makeText(host, "🔒 Session expirée : reconnectez-vous dans Synchronisation Cloud.", Toast.LENGTH_LONG).show());
                    }
                    return;
                }

                // 1. Gather ALL playlists (multi-account support)
                JsonArray plArr = PlaylistManager.toJsonArray(host.db.getAllPlaylists());

                // 2. Gather favorites (union with pending favorites so we never overwrite cloud before first sync ends)
                Set<String> favSet = new HashSet<>(host.db.getFavoriteChannelIds());
                favSet.addAll(host.db.getPendingFavoriteIds());
                JsonArray favArr = new JsonArray();
                for (String f : favSet) favArr.add(f);

                // 3. Gather hidden bouquets & hidden channels
                Set<String> hiddenGroupSet = new HashSet<>(host.db.getHiddenCategoryIds());
                hiddenGroupSet.addAll(host.db.getPendingHiddenCategoryIds());
                JsonArray hiddenGroupArr = new JsonArray();
                for (String g : hiddenGroupSet) hiddenGroupArr.add(g);

                JsonArray hiddenChanArr = new JsonArray();
                for (String chId : host.db.getHiddenChannelIds()) hiddenChanArr.add(chId);

                // 4. Gather watched positions
                SharedPreferences posPrefs = host.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String posJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                JsonObject watchedObj = JsonParser.parseString(posJson).isJsonObject()
                        ? JsonParser.parseString(posJson).getAsJsonObject() : new JsonObject();

                // 5. Gather settings
                JsonObject settingsObj = gatherLocalSettingsJson();

                // 6. Build PostgREST upsert payload (id matches auth.uid())
                String cleanEmail = email.trim().toLowerCase();
                String label = cleanEmail.contains("@") ? cleanEmail.substring(0, cleanEmail.indexOf('@')) : cleanEmail;

                JsonObject payload = new JsonObject();
                payload.addProperty("id", session[1]);
                payload.addProperty("email", cleanEmail);
                payload.addProperty("user_label", label);
                payload.add("playlists", plArr);
                payload.add("favorites", favArr);
                payload.add("hidden_groups", hiddenGroupArr);
                payload.add("hidden_channels", hiddenChanArr);
                payload.add("watched_positions", watchedObj);
                payload.add("settings", settingsObj);
                String isoNow = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
                payload.addProperty("updated_at", isoNow);

                CloudSyncManager.UpsertResult res = CloudSyncManager.upsertUserProfile(host, session, payload);
                if (res.ok) {
                    if (showToast) {
                        final int favCount = favSet.size();
                        final int hiddenGroupCount = hiddenGroupSet.size();
                        host.runOnUiThread(() -> Toast.makeText(host,
                                "☁️ Sauvegarde Cloud réussie (" + favCount + " favoris, " + hiddenGroupCount + " bouquets masqués & réglages)",
                                Toast.LENGTH_LONG).show());
                    }
                } else {
                    LogSafe.w(MainActivity.TAG, "Cloud push failed HTTP " + res.httpCode + ": " + res.error);
                    if (showToast) {
                        host.runOnUiThread(() -> Toast.makeText(host,
                                "❌ Erreur sauvegarde Cloud (HTTP " + res.httpCode + ") : " + LogSafe.redact(res.error),
                                Toast.LENGTH_LONG).show());
                    }
                }
            } catch (Exception e) {
                LogSafe.e(MainActivity.TAG, "Failed to push to cloud", e);
                if (showToast) {
                    final String err = e.getMessage() != null ? LogSafe.redact(e.getMessage()) : "Erreur réseau";
                    host.runOnUiThread(() -> Toast.makeText(host, "❌ Erreur sauvegarde Cloud : " + err, Toast.LENGTH_LONG).show());
                }
            }
        });
    }
    void syncCloudSilently() {
        host.syncCloudSilently(false);
    }
    void syncCloudSilently(final boolean force) {
        final SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        final String email = prefs.getString("cloud_username", "");
        if (email.isEmpty()) return;

        long now = System.currentTimeMillis();
        if (!force && (now - lastSilentSyncMs) < 30000L) {
            return;
        }
        lastSilentSyncMs = now;

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session = CloudSyncManager.ensureValidSession(host, false);
                if (session == null) return;

                String cleanIdent = email.trim().toLowerCase();
                JsonArray arr = CloudSyncManager.fetchUserProfile(host, session);
                if (arr.size() == 0) {
                    if (force) {
                        host.pushAccountsToCloud(true);
                    }
                    return;
                }

                JsonObject userObj = arr.get(0).getAsJsonObject();

                // 0. Import new Cloud playlists if added from /sync web portal
                boolean playlistsAddedFromCloud = false;
                if (userObj.has("playlists") && userObj.get("playlists").isJsonArray()) {
                    List<KeoDatabase.PlaylistItem> cloudPls = PlaylistManager.fromJsonArray(userObj.getAsJsonArray("playlists"));
                    List<KeoDatabase.PlaylistItem> localPls = host.db.getAllPlaylists();
                    Set<String> localIds = new HashSet<>();
                    for (KeoDatabase.PlaylistItem lp : localPls) {
                        if (lp != null && lp.id != null) localIds.add(lp.id);
                    }
                    for (KeoDatabase.PlaylistItem cp : cloudPls) {
                        if (cp != null && cp.id != null && !localIds.contains(cp.id)) {
                            host.db.savePlaylist(cp);
                            playlistsAddedFromCloud = true;
                        }
                    }
                }

                // 1. Merge Favorites (Union of Cloud & Local + pending)
                Set<String> localFavSet = MainActivity.mergeCloudAndLocalIds(host.db.getFavoriteChannelIds(), host.db.getPendingFavoriteIds(), null);
                List<String> cloudFavs = MainActivity.parseIdListFromJson(userObj, "favorites");
                Set<String> mergedFavs = MainActivity.mergeCloudAndLocalIds(localFavSet, null, cloudFavs);
                boolean favsChanged = mergedFavs.size() > localFavSet.size();
                if (favsChanged) {
                    host.db.restoreFavorites(new ArrayList<>(mergedFavs));
                }

                // 2. Merge Hidden Groups & Hidden Channels
                Set<String> localHiddenGroups = MainActivity.mergeCloudAndLocalIds(host.db.getHiddenCategoryIds(), host.db.getPendingHiddenCategoryIds(), null);
                Set<String> mergedHiddenGroups = MainActivity.mergeCloudAndLocalIds(localHiddenGroups, null, MainActivity.parseIdListFromJson(userObj, "hidden_groups"));
                boolean hiddenChanged = mergedHiddenGroups.size() > localHiddenGroups.size();
                if (hiddenChanged) {
                    host.db.restoreHiddenCategories(new ArrayList<>(mergedHiddenGroups));
                }

                Set<String> mergedHiddenChans = new HashSet<>(host.db.getHiddenChannelIds());
                boolean hiddenChChanged = false;
                for (String chId : MainActivity.parseIdListFromJson(userObj, "hidden_channels")) {
                    if (mergedHiddenChans.add(chId)) hiddenChChanged = true;
                }
                if (hiddenChChanged) {
                    host.db.restoreHiddenChannels(new ArrayList<>(mergedHiddenChans));
                }

                // 3. Merge Watched Positions (Take newest updatedAt per URL)
                boolean positionsChanged = false;
                SharedPreferences posPrefs = host.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String localPosJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject localRoot = new org.json.JSONObject(localPosJson);

                if (userObj.has("watched_positions") && !userObj.get("watched_positions").isJsonNull()) {
                    JsonElement wpEl = userObj.get("watched_positions");
                    if (wpEl.isJsonObject()) {
                        org.json.JSONObject cloudObj = new org.json.JSONObject(wpEl.toString());
                        java.util.Iterator<String> it = cloudObj.keys();
                        while (it.hasNext()) {
                            String urlKey = it.next();
                            org.json.JSONObject cloudEntry = cloudObj.optJSONObject(urlKey);
                            if (cloudEntry != null) {
                                org.json.JSONObject localEntry = localRoot.optJSONObject(urlKey);
                                long cloudTime = cloudEntry.optLong("updatedAt", 0L);
                                long localTime = localEntry != null ? localEntry.optLong("updatedAt", 0L) : 0L;
                                if (localEntry == null || cloudTime >= localTime) {
                                    localRoot.put(urlKey, cloudEntry);
                                    positionsChanged = true;
                                }
                            }
                        }
                    }
                }
                if (positionsChanged) {
                    posPrefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, localRoot.toString()).apply();
                }

                // 4. Restore settings from Cloud
                if (userObj.has("settings") && userObj.get("settings").isJsonObject()) {
                    applyCloudSettingsJson(userObj.getAsJsonObject("settings"));
                }

                final boolean fFavsChanged = favsChanged;
                final boolean fHiddenChanged = hiddenChanged;
                final boolean fPlaylistsAdded = playlistsAddedFromCloud;
                host.runOnUiThread(() -> {
                    if (fPlaylistsAdded) {
                        host.refreshPlaylistCacheAndPills();
                    }
                    if (host.tvHeaderSyncInfo != null && host.db.getEnabledPlaylists().size() < 2) {
                        host.tvHeaderSyncInfo.setText("☁️ " + cleanIdent + " (Synchronisé)");
                    }
                    if (fFavsChanged && host.channelsAdapter != null) {
                        for (KeoDatabase.ChannelItem item : host.channelsAdapter.items) {
                            item.isFav = mergedFavs.contains(item.id);
                        }
                    }
                    if (fPlaylistsAdded) {
                        host.triggerSync();
                    } else if (fHiddenChanged) {
                        host.loadLocalData();
                    }
                    if (force) {
                        Toast.makeText(host, "☁️ Synchronisation Cloud terminée", Toast.LENGTH_SHORT).show();
                    }
                });

                // 5. Push merged union back to Supabase only if local data could add to cloud
                boolean hasLocalAdditions = mergedFavs.size() > cloudFavs.size() || !localFavSet.isEmpty() || localRoot.length() > 0;
                if (force || hasLocalAdditions) {
                    host.pushAccountsToCloud(false);
                }

            } catch (Exception e) {
                LogSafe.w(MainActivity.TAG, "Silent cloud sync error", e);
            }
        });
    }
}
