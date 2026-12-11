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

final class SettingsDialogs {

    private final MainActivity host;

    SettingsDialogs(MainActivity host) {
        this.host = host;
    }

    private void openWebUrl(String urlStr) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(urlStr));
            host.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(host, host.getString(R.string.link_open_error, LogSafe.redact(e.getMessage())), Toast.LENGTH_SHORT).show();
        }
    }

    private String getFontScaleLabel(float scale) {
        if (scale <= 0.90f) return host.getString(R.string.font_small_title);
        if (scale >= 1.25f) return host.getString(R.string.font_xlarge_title);
        if (scale >= 1.10f) return host.getString(R.string.font_large_title);
        return host.getString(R.string.font_normal_title);
    }

    private void showDeleteCloudAccountDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;
        new AlertDialog.Builder(host)
                .setTitle(host.getString(R.string.cloud_del_confirm_title))
                .setMessage(host.getString(R.string.cloud_del_confirm_msg))
                .setPositiveButton(host.getString(R.string.cloud_del_btn), (d, w) -> {
                    Toast.makeText(host, host.getString(R.string.cloud_del_progress), Toast.LENGTH_SHORT).show();
                    CloudSyncManager.runAsync(() -> {
                        CloudSyncManager.DeleteResult res = CloudSyncManager.deleteOwnAccount(host);
                        host.runOnUiThread(() -> {
                            if (res.ok) {
                                if (host.tvHeaderSyncInfo != null) host.tvHeaderSyncInfo.setText("");
                                Toast.makeText(host, host.getString(R.string.cloud_del_done), Toast.LENGTH_LONG).show();
                                host.showSettingsDialog(Math.max(0, returnToSettingsIndex - 3));
                            } else {
                                Toast.makeText(host, host.getString(R.string.cloud_del_error, res.error), Toast.LENGTH_LONG).show();
                                host.showSettingsDialog(returnToSettingsIndex);
                            }
                        });
                    });
                })
                .setNegativeButton(host.getString(R.string.btn_cancel), (d, w) -> host.showSettingsDialog(returnToSettingsIndex))
                .show();
    }
    void showSettingsDialog() {
        host.showSettingsDialog(0);
    }
    void showSettingsDialog(final int initialFocusIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        try {
            if (host.preSettingsSnapshot == null) {
                host.preSettingsSnapshot = host.captureCurrentFocusSnapshot();
            }
            final boolean[] openingSubDialog = new boolean[]{false};

            final SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
            final String cloudUser = prefs.getString("cloud_username", "");
            final boolean isCloudConnected = CloudSyncManager.hasActiveSession(host);

            AlertDialog.Builder builder = new AlertDialog.Builder(host);
            LinearLayout root = new LinearLayout(host);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(host.dpToPx(22), host.dpToPx(18), host.dpToPx(22), host.dpToPx(18));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(host.dpToPx(16));
            rootBg.setStroke(host.dpToPx(1), 0xFF334155);
            root.setBackground(rootBg);

            // Header Layout
            LinearLayout header = new LinearLayout(host);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(host);
            tvTitle.setText(host.getString(R.string.settings_title));
            tvTitle.setTextSize(17f);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setTextColor(Color.WHITE);
            header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView tvBuild = new TextView(host);
            tvBuild.setText(host.getString(R.string.settings_build_fmt, UpdateManager.getAppVersionCode(host)));
            tvBuild.setTextSize(11f);
            tvBuild.setTypeface(Typeface.DEFAULT_BOLD);
            tvBuild.setTextColor(0xFF38BDF8);
            tvBuild.setPadding(host.dpToPx(8), host.dpToPx(3), host.dpToPx(8), host.dpToPx(3));
            GradientDrawable bBg = new GradientDrawable();
            bBg.setColor(0xFF0C4A6E);
            bBg.setCornerRadius(host.dpToPx(12));
            bBg.setStroke(host.dpToPx(1), 0xFF0284C7);
            tvBuild.setBackground(bBg);
            header.addView(tvBuild);

            root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            root.addView(header);

            TextView tvSub = new TextView(host);
            tvSub.setText(host.getString(R.string.settings_subtitle));
            tvSub.setTextSize(12f);
            tvSub.setTextColor(0xFF94A3B8);
            tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
            root.addView(tvSub);

            final ScrollView sv = new ScrollView(host);
            sv.setFocusable(false);
            sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            final LinearLayout listContainer = new LinearLayout(host);
            listContainer.setOrientation(LinearLayout.VERTICAL);

            final AlertDialog dialog = builder.setView(root).create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            // 0. Mes Offres IPTV (Multicompte Xtream & M3U)
            final int idxPlaylists = listContainer.getChildCount();
            List<KeoDatabase.PlaylistItem> allPls = host.db.getAllPlaylists();
            int enCnt = host.db.getEnabledPlaylists().size();
            listContainer.addView(createSettingsCard("📡",
                    host.getString(R.string.settings_playlists_title, enCnt, allPls.size()),
                    host.getString(R.string.settings_playlists_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        host.showPlaylistsManagerDialog(idxPlaylists);
                    }));

            // 1. Organiser les bouquets & chaînes (Custom order & visibility)
            final int idxOrganize = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📁",
                    host.getString(R.string.settings_organize_title),
                    host.getString(R.string.settings_organize_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showCategoryManagerDialog(idxOrganize);
                    }));

            // 1. Taille des caractères (Font Scale)
            final int idxFontSize = listContainer.getChildCount();
            final float currentFontScale = prefs.getFloat("pref_font_scale", 1.0f);
            listContainer.addView(createSettingsCard("🔤",
                    host.getString(R.string.settings_font_title, getFontScaleLabel(currentFontScale)),
                    host.getString(R.string.settings_font_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showFontSizeDialog(idxFontSize);
                    }));

            // Langue de l'interface (FR / EN / Auto)
            final int idxLanguage = listContainer.getChildCount();
            final String curLang = AppLocale.getSavedLanguage(host);
            listContainer.addView(createSettingsCard("🌐",
                    host.getString(R.string.settings_lang_title) + " : " + getLanguageLabel(curLang),
                    host.getString(R.string.settings_lang_subtitle), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showLanguageDialog(idxLanguage);
                    }));

            // 2. Favoris en tête des bouquets
            final int idxFavs = listContainer.getChildCount();
            final boolean showFavs = prefs.getBoolean("pref_show_favorites_category", true);
            String favStateStr = host.getString(showFavs ? R.string.state_enabled : R.string.state_disabled);
            listContainer.addView(createSettingsCard("⭐",
                    host.getString(R.string.settings_fav_top_title, favStateStr),
                    host.getString(showFavs ? R.string.settings_fav_top_on_sub : R.string.settings_fav_top_off_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        prefs.edit().putBoolean("pref_show_favorites_category", !showFavs).apply();
                        host.pushAccountsToCloud(false);
                        host.loadLocalData();
                        Toast.makeText(host, host.getString(!showFavs ? R.string.settings_fav_top_on_toast : R.string.settings_fav_top_off_toast), Toast.LENGTH_SHORT).show();
                        host.showSettingsDialog(idxFavs);
                    }));

            // 3. Recommandations 'Pour vous' (VOD & Séries)
            final int idxForYou = listContainer.getChildCount();
            final boolean showForYou = prefs.getBoolean("pref_show_for_you", true);
            String fyStateStr = host.getString(showForYou ? R.string.state_enabled : R.string.state_disabled);
            listContainer.addView(createSettingsCard("✨",
                    host.getString(R.string.settings_foryou_title, fyStateStr),
                    host.getString(showForYou ? R.string.settings_foryou_on_sub : R.string.settings_foryou_off_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        prefs.edit().putBoolean("pref_show_for_you", !showForYou).apply();
                        host.pushAccountsToCloud(false);
                        host.loadLocalData();
                        Toast.makeText(host, host.getString(!showForYou ? R.string.settings_foryou_on_toast : R.string.settings_foryou_off_toast), Toast.LENGTH_SHORT).show();
                        host.showSettingsDialog(idxForYou);
                    }));

            // 4. Dons & Feedback
            final int idxDonations = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("💖",
                    host.getString(R.string.settings_support_title),
                    host.getString(R.string.settings_support_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showDonationsAndFeedbackDialog(idxDonations);
                    }));

            // 5. Contrôle Parental
            final int idxParental = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("🛡️",
                    host.getString(R.string.settings_parental_title),
                    host.getString(R.string.settings_parental_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showParentalControlDialog(idxParental);
                    }));

            // 6. Compte Cloud & Synchronisation
            if (isCloudConnected) {
                final int idxCloudAcc = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("☁️",
                        host.getString(R.string.settings_cloud_account_title, cloudUser),
                        host.getString(R.string.settings_cloud_account_sub), v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            host.showCloudSyncDialog(idxCloudAcc);
                        }));
                final int idxCloudSyncNow = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🔄",
                        host.getString(R.string.settings_cloud_sync_now_title),
                        host.getString(R.string.settings_cloud_sync_now_sub), v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            Toast.makeText(host, host.getString(R.string.settings_cloud_sync_now_toast), Toast.LENGTH_SHORT).show();
                            host.syncCloudSilently(true);
                            host.showSettingsDialog(idxCloudSyncNow);
                        }));
                final int idxCloudLogout = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🚪",
                        host.getString(R.string.settings_cloud_logout_title),
                        host.getString(R.string.settings_cloud_logout_sub), v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            CloudSyncManager.clearLocalSession(host);
                            if (host.tvHeaderSyncInfo != null) host.tvHeaderSyncInfo.setText("");
                            Toast.makeText(host, host.getString(R.string.settings_cloud_logout_toast), Toast.LENGTH_SHORT).show();
                            host.showSettingsDialog(Math.max(0, idxCloudLogout - 2));
                        }));
                final int idxCloudDelete = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🗑️",
                        host.getString(R.string.settings_cloud_delete_title),
                        host.getString(R.string.settings_cloud_delete_sub), v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            showDeleteCloudAccountDialog(idxCloudDelete);
                        }));
            } else {
                final int idxCloudConnect = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("☁️",
                        host.getString(R.string.settings_cloud_connect_title),
                        host.getString(R.string.settings_cloud_connect_sub), v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            host.showCloudSyncDialog(idxCloudConnect);
                        }));
            }

            // Politique de confidentialité
            listContainer.addView(createSettingsCard("📄",
                    host.getString(R.string.settings_privacy_title),
                    host.getString(R.string.settings_privacy_sub), v -> {
                        openWebUrl(CloudSyncManager.PRIVACY_POLICY_URL);
                    }));

            // 7. Lecteur Vidéo & Performances
            final int idxPlayerSettings = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📺",
                    host.getString(R.string.settings_player_title),
                    host.getString(R.string.settings_player_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showPlayerSettingsDialog(idxPlayerSettings);
                    }));

            // Chaînes masquées
            final int idxHidden = listContainer.getChildCount();
            int hiddenCount = 0;
            try { hiddenCount = host.db.getHiddenChannelCount(); } catch (Throwable ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
            listContainer.addView(createSettingsCard("🙈",
                    hiddenCount > 0
                            ? host.getString(R.string.settings_hidden_title_count, hiddenCount)
                            : host.getString(R.string.settings_hidden_title),
                    hiddenCount == 0
                            ? host.getString(R.string.settings_hidden_sub_zero)
                            : host.getString(R.string.settings_hidden_sub_count, hiddenCount), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showHiddenChannelsDialog(idxHidden);
                    }));

            // 8. Purge Cache
            listContainer.addView(createSettingsCard("🧹",
                    host.getString(R.string.settings_clear_cache_title),
                    host.getString(R.string.settings_clear_cache_sub), v -> {
                        dialog.dismiss();
                        Toast.makeText(host, host.getString(R.string.settings_clear_cache_toast), Toast.LENGTH_SHORT).show();
                        host.db.purgeCache(true);
                        host.refreshPlaylistCacheAndPills();
                        host.loadLocalData();
                        host.triggerSync();
                    }));

            // 9. Mise à Jour OTA
            listContainer.addView(createSettingsCard("🔄",
                    host.getString(R.string.settings_ota_title),
                    host.getString(R.string.settings_ota_sub), v -> {
                        dialog.dismiss();
                        UpdateManager.checkForUpdates(host, true);
                    }));

            // 10. Diagnostic Système
            final int idxDiag = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📊",
                    host.getString(R.string.settings_diag_title),
                    host.getString(R.string.settings_diag_sub), v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showDiagnosticDialog(idxDiag);
                    }));

            // 11. Réinitialisation Usine
            listContainer.addView(createSettingsCard("⚠️",
                    host.getString(R.string.settings_reset_title),
                    host.getString(R.string.settings_reset_sub), v -> {
                        dialog.dismiss();
                        performFactoryReset();
                    }));

            sv.addView(listContainer);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
            svLp.height = host.dpToPx(380);
            root.addView(sv, svLp);

            // Bottom Close button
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
            closeLp.topMargin = host.dpToPx(10);
            root.addView(btnClose, closeLp);

            dialog.setOnDismissListener(d -> {
                if (!openingSubDialog[0]) {
                    MainActivity.FocusSnapshot snap = host.preSettingsSnapshot;
                    host.preSettingsSnapshot = null;
                    if (snap != null) {
                        host.restoreFocusSnapshot(snap);
                    }
                }
            });

            dialog.setOnShowListener(d -> {
                listContainer.post(() -> {
                    int count = listContainer.getChildCount();
                    if (count > 0) {
                        int idx = Math.max(0, Math.min(initialFocusIndex, count - 1));
                        View target = listContainer.getChildAt(idx);
                        if (target != null) {
                            sv.smoothScrollTo(0, Math.max(0, target.getTop() - host.dpToPx(40)));
                            target.requestFocus();
                        }
                    }
                });
            });
            dialog.show();
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show settings dialog", t);
        }
    }

    private void showFontSizeDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        final SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        final float currentScale = prefs.getFloat("pref_font_scale", 1.0f);
        final float[] scales = new float[]{0.85f, 1.0f, 1.15f, 1.30f};
        final String[] titles = new String[]{
                host.getString(R.string.font_small_title),
                host.getString(R.string.font_normal_title),
                host.getString(R.string.font_large_title),
                host.getString(R.string.font_xlarge_title)
        };
        final String[] subtitles = new String[]{
                host.getString(R.string.font_small_sub),
                host.getString(R.string.font_normal_sub),
                host.getString(R.string.font_large_sub),
                host.getString(R.string.font_xlarge_sub)
        };

        final boolean[] applyingScale = new boolean[]{false};

        AlertDialog.Builder builder = new AlertDialog.Builder(host);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dpToPx(22), host.dpToPx(18), host.dpToPx(22), host.dpToPx(18));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(host.dpToPx(16));
        rootBg.setStroke(host.dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        TextView tvTitle = new TextView(host);
        tvTitle.setText(host.getString(R.string.font_dialog_title));
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        TextView tvSub = new TextView(host);
        tvSub.setText(host.getString(R.string.font_dialog_sub));
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF94A3B8);
        tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
        root.addView(tvSub);

        final LinearLayout listContainer = new LinearLayout(host);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        int activeIdx = 1;
        for (int i = 0; i < scales.length; i++) {
            if (Math.abs(currentScale - scales[i]) < 0.06f) {
                activeIdx = i;
                break;
            }
        }
        final int initialIdx = activeIdx;

        for (int i = 0; i < scales.length; i++) {
            final float targetScale = scales[i];
            final boolean isSelected = (i == initialIdx);
            String icon = isSelected ? "✅" : "🔤";
            View card = createSettingsCard(icon, titles[i], subtitles[i], v -> {
                if (Math.abs(currentScale - targetScale) < 0.02f) {
                    dialog.dismiss();
                    return;
                }
                applyingScale[0] = true;
                prefs.edit().putFloat("pref_font_scale", targetScale).apply();
                host.pushAccountsToCloud(false);
                Toast.makeText(host, host.getString(R.string.font_applied_toast, getFontScaleLabel(targetScale)), Toast.LENGTH_SHORT).show();
                if (host.preSettingsSnapshot != null) {
                    host.restoredCategoryId = host.preSettingsSnapshot.categoryId;
                    host.restoredChannelId = host.preSettingsSnapshot.channelId;
                    host.lastValidFocusZone = host.preSettingsSnapshot.focusZone;
                }
                host.preSettingsSnapshot = null;
                dialog.dismiss();
                host.recreate();
            });
            listContainer.addView(card);
        }

        root.addView(listContainer);

        TextView btnClose = new TextView(host);
        btnClose.setText(host.getString(R.string.btn_back_settings));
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
        closeLp.topMargin = host.dpToPx(10);
        root.addView(btnClose, closeLp);

        dialog.setOnDismissListener(d -> {
            if (!applyingScale[0] && returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            }
        });

        dialog.setOnShowListener(d -> {
            listContainer.post(() -> {
                if (initialIdx >= 0 && initialIdx < listContainer.getChildCount()) {
                    listContainer.getChildAt(initialIdx).requestFocus();
                }
            });
        });

        dialog.show();
    }

    private String getLanguageLabel(String lang) {
        String norm = AppLocale.normalizeLang(lang);
        if ("fr".equals(norm)) return host.getString(R.string.lang_fr);
        if ("en".equals(norm)) return host.getString(R.string.lang_en);
        return host.getString(R.string.lang_auto);
    }

    private void showLanguageDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        final SharedPreferences prefs = host.getSharedPreferences(AppLocale.PREFS_NAME, Context.MODE_PRIVATE);
        final String currentLang = AppLocale.getSavedLanguage(host);
        final String[] codes = new String[]{"auto", "fr", "en"};
        final String[] titles = new String[]{
                host.getString(R.string.lang_auto),
                host.getString(R.string.lang_fr),
                host.getString(R.string.lang_en)
        };
        final String[] subtitles = new String[]{
                "Suit la langue configurée sur votre appareil Android / Follow system language",
                "Interface complète en français",
                "Full English interface"
        };

        final boolean[] applyingLang = new boolean[]{false};

        AlertDialog.Builder builder = new AlertDialog.Builder(host);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dpToPx(22), host.dpToPx(18), host.dpToPx(22), host.dpToPx(18));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(host.dpToPx(16));
        rootBg.setStroke(host.dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        TextView tvTitle = new TextView(host);
        tvTitle.setText(host.getString(R.string.settings_lang_dialog_title));
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        TextView tvSub = new TextView(host);
        tvSub.setText(host.getString(R.string.settings_lang_subtitle));
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF94A3B8);
        tvSub.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
        root.addView(tvSub);

        LinearLayout listContainer = new LinearLayout(host);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        int focusIdx = 0;
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            final boolean isSelected = code.equals(currentLang);
            if (isSelected) focusIdx = i;
            String label = isSelected ? "✅ " + titles[i] : titles[i];
            View card = createSettingsCard("🌐", label, subtitles[i], v -> {
                if (code.equals(currentLang)) {
                    dialog.dismiss();
                    return;
                }
                applyingLang[0] = true;
                prefs.edit().putString(AppLocale.PREF_APP_LANG, code).apply();
                host.pushAccountsToCloud(false);
                Toast.makeText(host, host.getString(R.string.lang_applied_toast, getLanguageLabel(code)), Toast.LENGTH_SHORT).show();
                if (host.preSettingsSnapshot != null) {
                    host.restoredCategoryId = host.preSettingsSnapshot.categoryId;
                    host.restoredChannelId = host.preSettingsSnapshot.channelId;
                    host.lastValidFocusZone = host.preSettingsSnapshot.focusZone;
                }
                host.preSettingsSnapshot = null;
                dialog.dismiss();
                host.recreate();
            });
            listContainer.addView(card);
        }

        root.addView(listContainer);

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
        closeLp.topMargin = host.dpToPx(10);
        root.addView(btnClose, closeLp);

        dialog.setOnDismissListener(d -> {
            if (!applyingLang[0] && returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            }
        });

        final int initialFocusIdx = focusIdx;
        dialog.setOnShowListener(d -> {
            listContainer.post(() -> {
                if (initialFocusIdx >= 0 && initialFocusIdx < listContainer.getChildCount()) {
                    listContainer.getChildAt(initialFocusIdx).requestFocus();
                }
            });
        });

        dialog.show();
    }

    private View createSettingsCard(String icon, String title, String subtitle, View.OnClickListener onClick) {
        final LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(host.dpToPx(14), host.dpToPx(11), host.dpToPx(14), host.dpToPx(11));
        card.setFocusable(true);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, host.dpToPx(4), 0, host.dpToPx(4));
        card.setLayoutParams(cardLp);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF1E293B);
        cardBg.setCornerRadius(host.dpToPx(10));
        cardBg.setStroke(host.dpToPx(1), 0xFF334155);
        card.setBackground(cardBg);

        // Icon badge
        TextView tvIcon = new TextView(host);
        tvIcon.setText(icon);
        tvIcon.setTextSize(16f);
        tvIcon.setGravity(Gravity.CENTER);
        card.addView(tvIcon, new LinearLayout.LayoutParams(host.dpToPx(36), host.dpToPx(36)));

        // Texts
        LinearLayout textCol = new LinearLayout(host);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(host.dpToPx(10), 0, host.dpToPx(8), 0);

        final TextView tvTitle = new TextView(host);
        tvTitle.setText(title);
        tvTitle.setTextSize(13.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        textCol.addView(tvTitle);

        final TextView tvSub = new TextView(host);
        tvSub.setText(subtitle);
        tvSub.setTextSize(11f);
        tvSub.setTextColor(0xFF94A3B8);
        textCol.addView(tvSub);

        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Chevron
        final TextView tvChevron = new TextView(host);
        tvChevron.setText("›");
        tvChevron.setTextSize(18f);
        tvChevron.setTextColor(0xFF64748B);
        card.addView(tvChevron);

        card.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) card.getBackground();
            if (hasFocus) {
                d.setColor(0xFF0284C7);
                d.setStroke(host.dpToPx(2), Color.WHITE);
                card.setScaleX(1.02f);
                card.setScaleY(1.02f);
                tvTitle.setTextColor(Color.WHITE);
                tvSub.setTextColor(0xFFE0F2FE);
                tvChevron.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(host.dpToPx(1), 0xFF334155);
                card.setScaleX(1.0f);
                card.setScaleY(1.0f);
                tvTitle.setTextColor(Color.WHITE);
                tvSub.setTextColor(0xFF94A3B8);
                tvChevron.setTextColor(0xFF64748B);
            }
        });

        card.setOnClickListener(onClick);
        card.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                card.performClick();
                return true;
            }
            return false;
        });

        return card;
    }

    // =============================================================================================
    // CATEGORY & CHANNEL ORDER MANAGER
    // =============================================================================================
    private String activeManagerType = "live";

    private void showCategoryManagerDialog() {
        showCategoryManagerDialog(-1);
    }

    private void showCategoryManagerDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
        AlertDialog.Builder builder = new AlertDialog.Builder(host);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dpToPx(20), host.dpToPx(16), host.dpToPx(20), host.dpToPx(16));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(host.dpToPx(16));
        rootBg.setStroke(host.dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        // Header Title
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(host);
        tvTitle.setText(host.getString(R.string.org_title));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Reset button
        TextView btnReset = new TextView(host);
        btnReset.setText(host.getString(R.string.org_reset_order_btn));
        btnReset.setTextSize(12f);
        btnReset.setTypeface(Typeface.DEFAULT_BOLD);
        btnReset.setTextColor(0xFF38BDF8);
        btnReset.setPadding(host.dpToPx(10), host.dpToPx(6), host.dpToPx(10), host.dpToPx(6));
        btnReset.setFocusable(true);
        GradientDrawable rBg = new GradientDrawable();
        rBg.setColor(0xFF0C4A6E);
        rBg.setCornerRadius(host.dpToPx(8));
        rBg.setStroke(host.dpToPx(1), 0xFF0284C7);
        btnReset.setBackground(rBg);
        header.addView(btnReset);

        root.addView(header);

        // Tabs Row: Direct TV / Films VOD / Séries TV
        LinearLayout tabsRow = new LinearLayout(host);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setPadding(0, host.dpToPx(12), 0, host.dpToPx(12));

        final TextView tabLive = createManagerTab(host.getString(R.string.search_filter_live), "live".equals(activeManagerType));
        final TextView tabVod = createManagerTab(host.getString(R.string.search_filter_vod), "vod".equals(activeManagerType));
        final TextView tabSeries = createManagerTab(host.getString(R.string.search_filter_series), "series".equals(activeManagerType));

        tabsRow.addView(tabLive);
        tabsRow.addView(tabVod);
        tabsRow.addView(tabSeries);
        root.addView(tabsRow);

        // Scrollable List Container
        ScrollView sv = new ScrollView(host);
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, host.dpToPx(380));
        final LinearLayout listContainer = new LinearLayout(host);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listContainer);
        root.addView(sv, svLp);

        // Bottom Close button
        TextView btnClose = new TextView(host);
        btnClose.setText(host.getString(R.string.org_close_apply_btn));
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
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = host.dpToPx(10);
        root.addView(btnClose, closeLp);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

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

        dialog.setOnDismissListener(d -> {
            host.loadLocalData();
            if (returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                host.restoreFocusSnapshot(snap);
            }
        });

        // Refresh List logic
        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                updateManagerTabStyle(tabLive, "live".equals(activeManagerType));
                updateManagerTabStyle(tabVod, "vod".equals(activeManagerType));
                updateManagerTabStyle(tabSeries, "series".equals(activeManagerType));

                host.bgExecutor.execute(() -> {
                    final List<KeoDatabase.CategoryItem> categories = host.db.getAllCategoriesForManager(activeManagerType);
                    host.runOnUiThread(() -> {
                        listContainer.removeAllViews();
                        if (categories.isEmpty()) {
                            TextView emptyTv = new TextView(host);
                            emptyTv.setText(host.getString(R.string.org_no_groups));
                            emptyTv.setTextColor(0xFF94A3B8);
                            emptyTv.setPadding(host.dpToPx(16), host.dpToPx(20), host.dpToPx(16), host.dpToPx(20));
                            listContainer.addView(emptyTv);
                            return;
                        }

                        for (int i = 0; i < categories.size(); i++) {
                            final int index = i;
                            final KeoDatabase.CategoryItem cat = categories.get(i);
                            final KeoDatabase.CategoryItem prevCat = (i > 0) ? categories.get(i - 1) : null;
                            final KeoDatabase.CategoryItem nextCat = (i < categories.size() - 1) ? categories.get(i + 1) : null;

                            LinearLayout row = new LinearLayout(host);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(host.dpToPx(12), host.dpToPx(8), host.dpToPx(12), host.dpToPx(8));
                            row.setFocusable(false);

                            GradientDrawable rowBg = new GradientDrawable();
                            rowBg.setColor(cat.isHidden ? 0x221E293B : 0xFF1E293B);
                            rowBg.setCornerRadius(host.dpToPx(8));
                            rowBg.setStroke(host.dpToPx(1), cat.isHidden ? 0xFF1E293B : 0xFF334155);
                            row.setBackground(rowBg);

                            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            rowLp.setMargins(0, host.dpToPx(3), 0, host.dpToPx(3));
                            row.setLayoutParams(rowLp);

                            // Category Name + Count
                            TextView tvCatName = new TextView(host);
                            tvCatName.setText((index + 1) + ". " + cat.name + (cat.count > 0 ? " (" + cat.count + ")" : ""));
                            tvCatName.setTextSize(13f);
                            tvCatName.setTypeface(Typeface.DEFAULT_BOLD);
                            tvCatName.setTextColor(cat.isHidden ? 0xFF64748B : Color.WHITE);
                            row.addView(tvCatName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                            // Action: Move Up ▲
                            TextView btnUp = createManagerMiniBtn("▲", v -> {
                                if (prevCat != null) {
                                    host.db.swapCategoryOrder(cat.id, cat.customOrder, prevCat.id, prevCat.customOrder);
                                    run();
                                }
                            });
                            btnUp.setEnabled(prevCat != null);
                            btnUp.setAlpha(prevCat != null ? 1.0f : 0.3f);
                            row.addView(btnUp);

                            // Action: Move Down ▼
                            TextView btnDown = createManagerMiniBtn("▼", v -> {
                                if (nextCat != null) {
                                    host.db.swapCategoryOrder(cat.id, cat.customOrder, nextCat.id, nextCat.customOrder);
                                    run();
                                }
                            });
                            btnDown.setEnabled(nextCat != null);
                            btnDown.setAlpha(nextCat != null ? 1.0f : 0.3f);
                            row.addView(btnDown);

                            // Action: Hide / Show 👁️
                            TextView btnEye = createManagerMiniBtn(cat.isHidden ? "🙈" : "👁️", v -> {
                                host.db.toggleCategoryHidden(cat.id, !cat.isHidden);
                                host.pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnEye);

                            // Action: Channels 📋
                            TextView btnChannels = createManagerMiniBtn(host.getString(R.string.org_btn_channels), v -> {
                                showChannelManagerDialog(cat);
                            });
                            row.addView(btnChannels);

                            listContainer.addView(row);
                        }
                    });
                });
            }
        };

        tabLive.setOnClickListener(v -> { activeManagerType = "live"; refreshList.run(); });
        tabVod.setOnClickListener(v -> { activeManagerType = "vod"; refreshList.run(); });
        tabSeries.setOnClickListener(v -> { activeManagerType = "series"; refreshList.run(); });

        btnReset.setOnClickListener(v -> {
            new AlertDialog.Builder(host)
                    .setTitle(host.getString(R.string.org_reset_title))
                    .setMessage(host.getString(R.string.org_reset_msg))
                    .setPositiveButton(host.getString(R.string.org_reset_confirm), (d, w) -> {
                        host.db.resetCategoryOrder(activeManagerType);
                        Toast.makeText(host, host.getString(R.string.org_reset_done), Toast.LENGTH_SHORT).show();
                        refreshList.run();
                    })
                    .setNegativeButton(host.getString(R.string.btn_cancel), null)
                    .show();
        });

        dialog.show();
        refreshList.run();
        dialog.setOnShowListener(d -> {
            tabLive.post(() -> tabLive.requestFocus());
        });
    }

    private TextView createManagerTab(String title, boolean active) {
        TextView tab = new TextView(host);
        tab.setText(title);
        tab.setTextSize(13f);
        tab.setTypeface(Typeface.DEFAULT_BOLD);
        tab.setFocusable(true);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(host.dpToPx(14), host.dpToPx(8), host.dpToPx(14), host.dpToPx(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp.setMargins(host.dpToPx(4), 0, host.dpToPx(4), 0);
        tab.setLayoutParams(lp);
        updateManagerTabStyle(tab, active);
        tab.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                tab.setScaleX(1.05f);
                tab.setScaleY(1.05f);
            } else {
                tab.setScaleX(1.0f);
                tab.setScaleY(1.0f);
            }
        });
        return tab;
    }

    private void updateManagerTabStyle(TextView tab, boolean active) {
        GradientDrawable d = new GradientDrawable();
        if (active) {
            d.setColor(0xFF0284C7);
            d.setStroke(host.dpToPx(2), Color.WHITE);
            tab.setTextColor(Color.WHITE);
        } else {
            d.setColor(0xFF1E293B);
            d.setStroke(host.dpToPx(1), 0xFF334155);
            tab.setTextColor(0xFF94A3B8);
        }
        d.setCornerRadius(host.dpToPx(8));
        tab.setBackground(d);
    }

    private TextView createManagerMiniBtn(String text, View.OnClickListener onClick) {
        TextView btn = new TextView(host);
        btn.setText(text);
        btn.setTextSize(12f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(0xFFE2E8F0);
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setPadding(host.dpToPx(10), host.dpToPx(6), host.dpToPx(10), host.dpToPx(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF334155);
        bg.setCornerRadius(host.dpToPx(6));
        btn.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(host.dpToPx(3), 0, host.dpToPx(3), 0);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(onClick);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btn.getBackground();
            if (hasFocus) {
                d.setColor(0xFF0284C7);
                d.setStroke(host.dpToPx(2), Color.WHITE);
                btn.setTextColor(Color.WHITE);
                btn.setScaleX(1.1f);
                btn.setScaleY(1.1f);
            } else {
                d.setColor(0xFF334155);
                d.setStroke(0, Color.TRANSPARENT);
                btn.setTextColor(0xFFE2E8F0);
                btn.setScaleX(1.0f);
                btn.setScaleY(1.0f);
            }
        });
        btn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                btn.performClick();
                return true;
            }
            return false;
        });
        return btn;
    }

    private void showChannelManagerDialog(final KeoDatabase.CategoryItem cat) {
        if (cat == null || host.isFinishing() || host.isDestroyed()) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(host);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dpToPx(20), host.dpToPx(16), host.dpToPx(20), host.dpToPx(16));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(host.dpToPx(16));
        rootBg.setStroke(host.dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        TextView tvTitle = new TextView(host);
        tvTitle.setText(host.getString(R.string.org_channels_title, cat.name.toUpperCase()));
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setPadding(0, 0, 0, host.dpToPx(10));
        root.addView(tvTitle);

        ScrollView sv = new ScrollView(host);
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, host.dpToPx(380));
        final LinearLayout listContainer = new LinearLayout(host);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listContainer);
        root.addView(sv, svLp);

        TextView btnClose = new TextView(host);
        btnClose.setText(host.getString(R.string.org_back_groups));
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
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = host.dpToPx(10);
        root.addView(btnClose, closeLp);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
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

        final int[] pendingFocusIndex = new int[]{-1};
        final Runnable refreshChannels = new Runnable() {
            @Override
            public void run() {
                host.bgExecutor.execute(() -> {
                    final List<KeoDatabase.ChannelItem> channels = host.db.getChannelsByGroupIncludeHidden(cat.id);
                    final Set<String> hiddenIds = host.db.getHiddenChannelIds();
                    host.runOnUiThread(() -> {
                        listContainer.removeAllViews();
                        if (channels.isEmpty()) {
                            TextView emptyTv = new TextView(host);
                            emptyTv.setText(host.getString(R.string.org_no_channels));
                            emptyTv.setTextColor(0xFF94A3B8);
                            emptyTv.setPadding(host.dpToPx(16), host.dpToPx(20), host.dpToPx(16), host.dpToPx(20));
                            listContainer.addView(emptyTv);
                            return;
                        }

                        for (int i = 0; i < channels.size(); i++) {
                            final int index = i;
                            final KeoDatabase.ChannelItem ch = channels.get(i);
                            final KeoDatabase.ChannelItem prevCh = (i > 0) ? channels.get(i - 1) : null;
                            final KeoDatabase.ChannelItem nextCh = (i < channels.size() - 1) ? channels.get(i + 1) : null;
                            final boolean isHidden = hiddenIds.contains(ch.id);

                            LinearLayout row = new LinearLayout(host);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(host.dpToPx(12), host.dpToPx(8), host.dpToPx(12), host.dpToPx(8));
                            row.setFocusable(false);

                            GradientDrawable rowBg = new GradientDrawable();
                            rowBg.setColor(isHidden ? 0x221E293B : 0xFF1E293B);
                            rowBg.setCornerRadius(host.dpToPx(8));
                            rowBg.setStroke(host.dpToPx(1), isHidden ? 0xFF1E293B : 0xFF334155);
                            row.setBackground(rowBg);

                            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            rowLp.setMargins(0, host.dpToPx(3), 0, host.dpToPx(3));
                            row.setLayoutParams(rowLp);

                            TextView tvChName = new TextView(host);
                            tvChName.setText((index + 1) + ". " + ch.name + (isHidden ? host.getString(R.string.org_hidden_tag) : ""));
                            tvChName.setTextSize(13f);
                            tvChName.setTypeface(Typeface.DEFAULT_BOLD);
                            tvChName.setTextColor(isHidden ? 0xFF64748B : Color.WHITE);
                            row.addView(tvChName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                            // Action: Move Up ▲
                            TextView btnUp = createManagerMiniBtn("▲", v -> {
                                if (prevCh != null) {
                                    host.db.swapChannelOrder(ch.id, ch.num, prevCh.id, prevCh.num);
                                    run();
                                }
                            });
                            btnUp.setEnabled(prevCh != null);
                            btnUp.setAlpha(prevCh != null ? 1.0f : 0.3f);
                            row.addView(btnUp);

                            // Action: Move Down ▼
                            TextView btnDown = createManagerMiniBtn("▼", v -> {
                                if (nextCh != null) {
                                    host.db.swapChannelOrder(ch.id, ch.num, nextCh.id, nextCh.num);
                                    run();
                                }
                            });
                            btnDown.setEnabled(nextCh != null);
                            btnDown.setAlpha(nextCh != null ? 1.0f : 0.3f);
                            row.addView(btnDown);

                            // Action: Hide / Show 👁️
                            TextView btnEye = createManagerMiniBtn(isHidden ? "🙈" : "👁️", v -> {
                                if (isHidden) {
                                    host.db.unhideChannel(ch.id);
                                } else {
                                    host.db.hideChannel(ch.id, cat.id);
                                }
                                pendingFocusIndex[0] = index;
                                host.pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnEye);

                            // Action: Favorite Star
                            TextView btnStar = createManagerMiniBtn(ch.isFav ? "⭐" : "☆", v -> {
                                host.db.toggleFavorite(ch.id);
                                host.pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnStar);

                            if (pendingFocusIndex[0] == index) {
                                pendingFocusIndex[0] = -1;
                                btnEye.post(btnEye::requestFocus);
                            }

                            listContainer.addView(row);
                        }
                    });
                });
            }
        };

        dialog.setOnDismissListener(d -> host.loadLocalData());
        dialog.show();
        refreshChannels.run();
    }

    private void showDonationsAndFeedbackDialog() {
        showDonationsAndFeedbackDialog(-1);
    }

    private void showDonationsAndFeedbackDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
        AlertDialog.Builder builder = new AlertDialog.Builder(host);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dpToPx(22), host.dpToPx(18), host.dpToPx(22), host.dpToPx(18));
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(host.dpToPx(16));
        rootBg.setStroke(host.dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        // Header
        TextView tvTitle = new TextView(host);
        tvTitle.setText(host.getString(R.string.sup_title_full));
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        TextView tvSub = new TextView(host);
        tvSub.setText(host.getString(R.string.sup_sub_full));
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF94A3B8);
        tvSub.setPadding(0, host.dpToPx(6), 0, host.dpToPx(16));
        root.addView(tvSub);

        ScrollView sv = new ScrollView(host);
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);

        // Card 1: Soutenir / Dons
        LinearLayout cardDons = new LinearLayout(host);
        cardDons.setOrientation(LinearLayout.VERTICAL);
        cardDons.setPadding(host.dpToPx(16), host.dpToPx(14), host.dpToPx(16), host.dpToPx(14));
        GradientDrawable cardDonsBg = new GradientDrawable();
        cardDonsBg.setColor(0xFF1E293B);
        cardDonsBg.setCornerRadius(host.dpToPx(12));
        cardDonsBg.setStroke(host.dpToPx(1), 0xFFE11D48); // Rose border
        cardDons.setBackground(cardDonsBg);

        TextView tvDonsHead = new TextView(host);
        tvDonsHead.setText(host.getString(R.string.sup_dons_head));
        tvDonsHead.setTextSize(14f);
        tvDonsHead.setTypeface(Typeface.DEFAULT_BOLD);
        tvDonsHead.setTextColor(0xFFFB7185);
        cardDons.addView(tvDonsHead);

        TextView tvDonsDesc = new TextView(host);
        tvDonsDesc.setText(host.getString(R.string.sup_dons_desc));
        tvDonsDesc.setTextSize(11.5f);
        tvDonsDesc.setTextColor(0xFFCBD5E1);
        tvDonsDesc.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
        cardDons.addView(tvDonsDesc);

        LinearLayout donsButtonsRow = new LinearLayout(host);
        donsButtonsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnSponsors = createDialogActionButton("💖 GitHub Sponsors", 0xFFE11D48, v -> openWebUrl("https://github.com/sponsors/heyhacene"));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        spLp.setMarginEnd(host.dpToPx(8));
        donsButtonsRow.addView(btnSponsors, spLp);

        TextView btnPaypal = createDialogActionButton("☕ PayPal", 0xFF0284C7, v -> openWebUrl("https://paypal.me/hacenebouk"));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        donsButtonsRow.addView(btnPaypal, ppLp);

        cardDons.addView(donsButtonsRow);
        content.addView(cardDons);

        // Spacer
        View spacer = new View(host);
        content.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, host.dpToPx(14)));

        // Card 2: Feedback & Bugs
        LinearLayout cardFeedback = new LinearLayout(host);
        cardFeedback.setOrientation(LinearLayout.VERTICAL);
        cardFeedback.setPadding(host.dpToPx(16), host.dpToPx(14), host.dpToPx(16), host.dpToPx(14));
        GradientDrawable cardFbBg = new GradientDrawable();
        cardFbBg.setColor(0xFF1E293B);
        cardFbBg.setCornerRadius(host.dpToPx(12));
        cardFbBg.setStroke(host.dpToPx(1), 0xFF0284C7); // Cyan border
        cardFeedback.setBackground(cardFbBg);

        TextView tvFbHead = new TextView(host);
        tvFbHead.setText(host.getString(R.string.sup_fb_head));
        tvFbHead.setTextSize(14f);
        tvFbHead.setTypeface(Typeface.DEFAULT_BOLD);
        tvFbHead.setTextColor(0xFF38BDF8);
        cardFeedback.addView(tvFbHead);

        TextView tvFbDesc = new TextView(host);
        tvFbDesc.setText(host.getString(R.string.sup_fb_desc));
        tvFbDesc.setTextSize(11.5f);
        tvFbDesc.setTextColor(0xFFCBD5E1);
        tvFbDesc.setPadding(0, host.dpToPx(4), 0, host.dpToPx(12));
        cardFeedback.addView(tvFbDesc);

        LinearLayout fbButtonsRow = new LinearLayout(host);
        fbButtonsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnGithubIssues = createDialogActionButton(host.getString(R.string.sup_github_issues), 0xFF334155, v -> openWebUrl("https://github.com/heyhacene/keotv/issues"));
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        ghLp.setMarginEnd(host.dpToPx(8));
        fbButtonsRow.addView(btnGithubIssues, ghLp);

        TextView btnEmail = createDialogActionButton(host.getString(R.string.sup_email), 0xFF047857, v -> {
            try {
                Intent emailIntent = new Intent(Intent.ACTION_SENDTO);
                emailIntent.setData(Uri.parse("mailto:heyhacene@gmail.com"));
                emailIntent.putExtra(Intent.EXTRA_SUBJECT, "[KeoTV Android] Retour & Suggestions");
                host.startActivity(Intent.createChooser(emailIntent, "Envoyer un email"));
            } catch (Exception e) {
                openWebUrl("mailto:heyhacene@gmail.com");
            }
        });
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        fbButtonsRow.addView(btnEmail, emLp);

        cardFeedback.addView(fbButtonsRow);
        content.addView(cardFeedback);

        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        // Bottom Close button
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
        closeLp.topMargin = host.dpToPx(12);
        root.addView(btnClose, closeLp);

        dialog.setOnDismissListener(d -> {
            if (returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                host.restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private TextView createDialogActionButton(String label, int bgColor, View.OnClickListener onClick) {
        final TextView btn = new TextView(host);
        btn.setText(label);
        btn.setTextSize(11.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Color.WHITE);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(host.dpToPx(12), host.dpToPx(8), host.dpToPx(12), host.dpToPx(8));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(host.dpToPx(8));
        btn.setBackground(bg);
        btn.setOnClickListener(onClick);

        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btn.getBackground();
            if (hasFocus) {
                d.setStroke(host.dpToPx(2), Color.WHITE);
                btn.setScaleX(1.05f);
                btn.setScaleY(1.05f);
            } else {
                d.setStroke(0, Color.TRANSPARENT);
                btn.setScaleX(1.0f);
                btn.setScaleY(1.0f);
            }
        });
        btn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                btn.performClick();
                return true;
            }
            return false;
        });
        return btn;
    }

    private long getParentalLockoutRemainingSec() {
        SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        long until = prefs.getLong("parental_lockout_until", 0L);
        long diff = until - System.currentTimeMillis();
        return diff > 0 ? ((diff + 999L) / 1000L) : 0L;
    }

    private String recordParentalFailure() {
        SharedPreferences prefs = host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
        int fails = prefs.getInt("parental_failed_attempts", 0) + 1;
        SharedPreferences.Editor ed = prefs.edit().putInt("parental_failed_attempts", fails);
        if (fails >= 5) {
            int power = Math.min(fails - 5, 4);
            long lockSec = 30L * (1L << power); // 30s, 60s, 120s, 240s, max 480s
            ed.putLong("parental_lockout_until", System.currentTimeMillis() + (lockSec * 1000L));
            ed.apply();
            return host.getString(R.string.par_blocked_wait, lockSec);
        }
        ed.apply();
        int left = 5 - fails;
        return host.getString(R.string.par_wrong_pin_left, left);
    }

    private void resetParentalFailures() {
        host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE).edit()
                .putInt("parental_failed_attempts", 0)
                .putLong("parental_lockout_until", 0L)
                .apply();
    }

    private void showParentalControlDialog() {
        showParentalControlDialog(-1);
    }

    private void showParentalControlDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;
        final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
        final String savedPin = host.db.getSetting("parental_pin", "");
        final boolean isLocked = "true".equals(host.db.getSetting("parental_locked", "false"));
        final boolean[] openingPinDialog = new boolean[]{false};

        if (savedPin.isEmpty()) {
            // Première configuration : obliger à définir un PIN personnel (jamais 0000)
            LinearLayout setupLayout = new LinearLayout(host);
            setupLayout.setOrientation(LinearLayout.VERTICAL);
            setupLayout.setPadding(32, 24, 32, 24);

            TextView tvSetupInfo = new TextView(host);
            tvSetupInfo.setText(host.getString(R.string.par_setup_info));
            tvSetupInfo.setTextColor(0xFFCBD5E1);
            tvSetupInfo.setTextSize(12);
            tvSetupInfo.setPadding(0, 0, 0, 16);
            setupLayout.addView(tvSetupInfo);

            final EditText etPin1 = new EditText(host);
            etPin1.setHint(host.getString(R.string.par_new_pin));
            etPin1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            setupLayout.addView(etPin1);

            final EditText etPin2 = new EditText(host);
            etPin2.setHint(host.getString(R.string.par_confirm_pin));
            etPin2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            setupLayout.addView(etPin2);

            AlertDialog setupDialog = new AlertDialog.Builder(host)
                    .setTitle(host.getString(R.string.par_setup_title))
                    .setView(setupLayout)
                    .setPositiveButton(host.getString(R.string.par_setup_save_btn), (d, w) -> {
                        String p1 = etPin1.getText().toString().trim();
                        String p2 = etPin2.getText().toString().trim();
                        if (p1.length() < 4 || p1.length() > 8 || !p1.matches("\\d+")) {
                            Toast.makeText(host, host.getString(R.string.par_pin_len_err), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if ("0000".equals(p1)) {
                            Toast.makeText(host, host.getString(R.string.par_pin_0000_err), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!p1.equals(p2)) {
                            Toast.makeText(host, host.getString(R.string.par_pin_match_err), Toast.LENGTH_LONG).show();
                            return;
                        }
                        host.db.setSetting("parental_pin", SecureVault.hashPin(p1));
                        host.db.setSetting("parental_locked", "true");
                        resetParentalFailures();
                        Toast.makeText(host, host.getString(R.string.par_setup_saved_toast), Toast.LENGTH_SHORT).show();
                        host.loadLocalData();
                    })
                    .setNegativeButton(host.getString(R.string.btn_cancel), null)
                    .create();
            setupDialog.setOnDismissListener(d -> {
                if (returnToSettingsIndex >= 0) {
                    host.showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    host.restoreFocusSnapshot(snap);
                }
            });
            setupDialog.show();
            return;
        }

        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 24, 32, 24);

        TextView tvInfo = new TextView(host);
        String parStatusStr = host.getString(isLocked ? R.string.par_status_locked : R.string.par_status_unlocked);
        tvInfo.setText(host.getString(R.string.par_status_fmt, parStatusStr));
        tvInfo.setTextColor(0xFFCBD5E1);
        tvInfo.setTextSize(12);
        tvInfo.setPadding(0, 0, 0, 16);
        layout.addView(tvInfo);

        final EditText etPin = new EditText(host);
        etPin.setHint(host.getString(R.string.par_pin_hint));
        etPin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etPin);

        AlertDialog dialog = new AlertDialog.Builder(host)
                .setTitle(host.getString(R.string.par_title))
                .setView(layout)
                .setPositiveButton(host.getString(isLocked ? R.string.par_unlock_short : R.string.par_lock_short), (d, w) -> {
                    long remainSec = getParentalLockoutRemainingSec();
                    if (remainSec > 0) {
                        Toast.makeText(host, host.getString(R.string.par_blocked_wait, remainSec), Toast.LENGTH_LONG).show();
                        return;
                    }
                    String entered = etPin.getText().toString().trim();
                    if (SecureVault.verifyPin(entered, savedPin)) {
                        resetParentalFailures();
                        if (!SecureVault.isHashedPin(savedPin)) {
                            host.db.setSetting("parental_pin", SecureVault.hashPin(entered));
                        }
                        boolean newLocked = !isLocked;
                        host.db.setSetting("parental_locked", String.valueOf(newLocked));
                        Toast.makeText(host, host.getString(newLocked ? R.string.par_locked_toast : R.string.par_unlocked_toast), Toast.LENGTH_SHORT).show();
                        host.loadLocalData();
                    } else {
                        Toast.makeText(host, recordParentalFailure(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton(host.getString(R.string.par_change_short), (d, w) -> {
                    openingPinDialog[0] = true;
                    showChangePinDialog(returnToSettingsIndex);
                })
                .setNegativeButton(host.getString(R.string.btn_cancel), null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (openingPinDialog[0]) return;
            if (returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                host.restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private void showChangePinDialog() {
        showChangePinDialog(-1);
    }

    private void showChangePinDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;
        final String savedPin = host.db.getSetting("parental_pin", "");
        if (savedPin.isEmpty()) {
            showParentalControlDialog(returnToSettingsIndex);
            return;
        }

        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 24, 32, 24);

        final EditText etOld = new EditText(host);
        etOld.setHint(host.getString(R.string.par_old_pin));
        etOld.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etOld);

        final EditText etNew = new EditText(host);
        etNew.setHint(host.getString(R.string.par_new_pin));
        etNew.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etNew);

        final EditText etConfirm = new EditText(host);
        etConfirm.setHint(host.getString(R.string.par_confirm_pin));
        etConfirm.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etConfirm);

        AlertDialog dialog = new AlertDialog.Builder(host)
                .setTitle(host.getString(R.string.par_change_dialog_title))
                .setView(layout)
                .setPositiveButton(host.getString(R.string.par_save_short), (d, w) -> {
                    long remainSec = getParentalLockoutRemainingSec();
                    if (remainSec > 0) {
                        Toast.makeText(host, host.getString(R.string.par_blocked_wait, remainSec), Toast.LENGTH_LONG).show();
                        return;
                    }
                    String oldP = etOld.getText().toString().trim();
                    String newP = etNew.getText().toString().trim();
                    String confP = etConfirm.getText().toString().trim();
                    if (!SecureVault.verifyPin(oldP, savedPin)) {
                        Toast.makeText(host, recordParentalFailure(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (newP.length() < 4 || newP.length() > 8 || !newP.matches("\\d+")) {
                        Toast.makeText(host, host.getString(R.string.par_pin_len_err), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if ("0000".equals(newP)) {
                        Toast.makeText(host, host.getString(R.string.par_pin_0000_err), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!newP.equals(confP)) {
                        Toast.makeText(host, host.getString(R.string.par_pin_match_err), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    resetParentalFailures();
                    host.db.setSetting("parental_pin", SecureVault.hashPin(newP));
                    Toast.makeText(host, host.getString(R.string.par_pin_updated), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(host.getString(R.string.btn_cancel), null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (returnToSettingsIndex >= 0) {
                showParentalControlDialog(returnToSettingsIndex);
            }
        });
        dialog.show();
    }

    // Appui long sur OK (ou touche Menu) sur une chaîne : proposer de la masquer
    void showChannelOptionsDialog(final KeoDatabase.ChannelItem item) {
        if (item == null || item.id == null || host.isFinishing() || host.isDestroyed()) return;
        new AlertDialog.Builder(host)
                .setTitle(item.name != null ? item.name : host.getString(R.string.ch_opt_title_default))
                .setMessage(host.getString(R.string.ch_opt_msg))
                .setPositiveButton(host.getString(R.string.ch_opt_hide_btn), (d, w) -> {
                    final String hideId = item.id;
                    final String hideGroup = item.groupId;
                    final String hideName = item.name;
                    host.bgExecutor.execute(() -> {
                        try {
                            host.db.hideChannel(hideId, hideGroup);
                            host.pushAccountsToCloud(false);
                        } catch (Throwable t) {
                            LogSafe.e(MainActivity.TAG, "hideChannel failed", t);
                        }
                        host.runOnUiThread(() -> {
                            if (host.isFinishing() || host.isDestroyed()) return;
                            host.pendingPostLoadFocusZone = "channels";
                            Toast.makeText(host, host.getString(R.string.ch_hidden_toast, hideName != null ? hideName : ""), Toast.LENGTH_SHORT).show();
                            host.loadLocalData();
                        });
                    });
                })
                .setNegativeButton(host.getString(R.string.btn_cancel), null)
                .show();
    }

    // Paramètres > Chaînes masquées : liste des chaînes masquées, sélection = réafficher
    private void showHiddenChannelsDialog(final int returnToSettingsIndex) {
        final List<String[]> hidden = host.db.getHiddenChannels();
        if (hidden.isEmpty()) {
            Toast.makeText(host, host.getString(R.string.hidden_none), Toast.LENGTH_SHORT).show();
            host.showSettingsDialog(returnToSettingsIndex);
            return;
        }
        final String[] labels = new String[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) {
            String[] h = hidden.get(i);
            String name = (h[1] != null && !h[1].isEmpty()) ? h[1] : host.getString(R.string.hidden_missing_playlist);
            labels[i] = "👁 " + name + ((h[2] != null && !h[2].isEmpty()) ? "  —  " + h[2] : "");
        }
        final boolean[] keepOpen = new boolean[]{false};
        AlertDialog hDialog = new AlertDialog.Builder(host)
                .setTitle(host.getString(R.string.hidden_title_select, hidden.size()))
                .setItems(labels, (d, which) -> {
                    keepOpen[0] = true;
                    host.db.unhideChannel(hidden.get(which)[0]);
                    host.pushAccountsToCloud(false);
                    host.loadLocalData();
                    Toast.makeText(host, host.getString(R.string.hidden_unhid_toast), Toast.LENGTH_SHORT).show();
                    showHiddenChannelsDialog(returnToSettingsIndex);
                })
                .setNeutralButton(host.getString(R.string.hidden_unhide_all_btn), (d, w) -> {
                    keepOpen[0] = true;
                    host.db.unhideAllChannels();
                    host.pushAccountsToCloud(false);
                    host.loadLocalData();
                    Toast.makeText(host, host.getString(R.string.hidden_unhid_all_toast), Toast.LENGTH_SHORT).show();
                    host.showSettingsDialog(returnToSettingsIndex);
                })
                .setNegativeButton(host.getString(R.string.btn_back), null)
                .create();
        hDialog.setOnDismissListener(d -> {
            if (!keepOpen[0]) host.showSettingsDialog(returnToSettingsIndex);
        });
        hDialog.show();
    }

    private String osdTimeoutLabel(String ms) {
        if ("0".equals(ms)) return host.getString(R.string.ps_osd_always);
        try {
            int sec = Integer.parseInt(ms.trim()) / 1000;
            if (sec == 5) return host.getString(R.string.ps_osd_5);
            return host.getString(R.string.ps_osd_sec_fmt, sec);
        } catch (Exception e) {
            return host.getString(R.string.ps_osd_5);
        }
    }

    private void showPlayerSettingsDialog() {
        showPlayerSettingsDialog(-1);
    }

    private void showPlayerSettingsDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;
        final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
        final SharedPreferences prefs = host.getSharedPreferences("keotv_player_prefs", Context.MODE_PRIVATE);
        boolean hwAccel = prefs.getBoolean("hw_accel", true);
        String bufferSize = prefs.getString("buffer_sec", "15");
        final boolean[] openingBufferDialog = new boolean[]{false};
        final String osdMs = prefs.getString("osd_timeout_sec", "5000");

        String[] options = {
                host.getString(hwAccel ? R.string.ps_opt_hw_on : R.string.ps_opt_hw_off),
                host.getString(R.string.ps_opt_buf, bufferSize),
                host.getString(R.string.ps_opt_osd, osdTimeoutLabel(osdMs))
        };

        AlertDialog dialog = new AlertDialog.Builder(host)
                .setTitle(host.getString(R.string.ps_dialog_title))
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        prefs.edit().putBoolean("hw_accel", !hwAccel).apply();
                        host.pushAccountsToCloud(false);
                        Toast.makeText(host, host.getString(R.string.ps_hw_toast,
                                host.getString(!hwAccel ? R.string.ps_hw_word_on : R.string.ps_hw_word_off)), Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        openingBufferDialog[0] = true;
                        String[] buffers = {
                                host.getString(R.string.ps_buf_5),
                                host.getString(R.string.ps_buf_15),
                                host.getString(R.string.ps_buf_30)
                        };
                        AlertDialog bDialog = new AlertDialog.Builder(host)
                                .setTitle(host.getString(R.string.ps_buf_title))
                                .setItems(buffers, (bd, bw) -> {
                                    String val = bw == 0 ? "5" : (bw == 1 ? "15" : "30");
                                    prefs.edit().putString("buffer_sec", val).apply();
                                    host.pushAccountsToCloud(false);
                                    Toast.makeText(host, host.getString(R.string.ps_buf_toast, val), Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton(host.getString(R.string.btn_back), null)
                                .create();
                        bDialog.setOnDismissListener(bd -> showPlayerSettingsDialog(returnToSettingsIndex));
                        bDialog.show();
                    } else if (which == 2) {
                        openingBufferDialog[0] = true;
                        final String[] osdLabels = {
                                host.getString(R.string.ps_osd_3),
                                host.getString(R.string.ps_osd_5),
                                host.getString(R.string.ps_osd_10),
                                host.getString(R.string.ps_osd_15),
                                host.getString(R.string.ps_osd_30),
                                host.getString(R.string.ps_osd_always)
                        };
                        final String[] osdValues = {"3000", "5000", "10000", "15000", "30000", "0"};
                        AlertDialog oDialog = new AlertDialog.Builder(host)
                                .setTitle(host.getString(R.string.ps_osd_title))
                                .setItems(osdLabels, (od, ow) -> {
                                    prefs.edit().putString("osd_timeout_sec", osdValues[ow]).apply();
                                    host.pushAccountsToCloud(false);
                                    Toast.makeText(host, host.getString(R.string.ps_osd_toast, osdLabels[ow]), Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton(host.getString(R.string.btn_back), null)
                                .create();
                        oDialog.setOnDismissListener(od -> showPlayerSettingsDialog(returnToSettingsIndex));
                        oDialog.show();
                    }
                })
                .setNegativeButton(host.getString(R.string.btn_close), null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (openingBufferDialog[0]) return;
            if (returnToSettingsIndex >= 0) {
                host.showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                host.restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private void showDiagnosticDialog() {
        showDiagnosticDialog(-1);
    }

    private void showDiagnosticDialog(final int returnToSettingsIndex) {
        if (host.isFinishing() || host.isDestroyed()) return;

        try {
            final MainActivity.FocusSnapshot snap = returnToSettingsIndex < 0 ? host.captureCurrentFocusSnapshot() : null;
            int liveCount = host.db.getChannelCount("live");
            int vodCount = host.db.getChannelCount("vod");
            int seriesCount = host.db.getChannelCount("series");
            int favCount = host.db.getFavoriteCount();
            List<KeoDatabase.PlaylistItem> allPls = host.db.getAllPlaylists();
            Map<String, int[]> countsByPl = host.db.getChannelCountsByPlaylist();

            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
            long maxMb = rt.maxMemory() / (1024 * 1024);

            StringBuilder msg = new StringBuilder();
            msg.append(host.getString(R.string.diag_header)).append("\n\n");
            msg.append(host.getString(R.string.diag_version_fmt, UpdateManager.getAppVersionCode(host))).append("\n");
            msg.append(host.getString(R.string.diag_live_fmt, liveCount)).append("\n");
            msg.append(host.getString(R.string.diag_vod_fmt, vodCount)).append("\n");
            msg.append(host.getString(R.string.diag_series_fmt, seriesCount)).append("\n");
            msg.append(host.getString(R.string.diag_fav_fmt, favCount)).append("\n");
            msg.append(host.getString(R.string.diag_pls_fmt, allPls.size())).append("\n");
            for (KeoDatabase.PlaylistItem p : allPls) {
                int[] c = countsByPl.get(p.id);
                msg.append("   - ").append(p.name)
                        .append(" [").append("m3u".equalsIgnoreCase(p.type) ? "M3U" : "XTREAM").append("]")
                        .append(p.enabled ? " ✅" : " ⏸")
                        .append(c != null ? (" (" + c[0] + " / " + c[1] + " / " + c[2] + ")") : "")
                        .append("\n");
            }
            msg.append(host.getString(R.string.diag_ram_fmt, usedMb, maxMb)).append("\n");

            final boolean[] suppressRestore = new boolean[]{false};
            AlertDialog dialog = new AlertDialog.Builder(host)
                    .setTitle(host.getString(R.string.diag_title))
                    .setMessage(msg.toString())
                    .setPositiveButton(host.getString(R.string.btn_close), null)
                    .setNeutralButton(host.getString(R.string.diag_purge_btn), (d, which) -> {
                        suppressRestore[0] = true;
                        host.db.purgeCache(true);
                        host.loadLocalData();
                        host.triggerSync();
                    })
                    .setNegativeButton(host.getString(R.string.diag_reset_btn), (d, which) -> {
                        suppressRestore[0] = true;
                        performFactoryReset();
                    })
                    .create();
            dialog.setOnDismissListener(d -> {
                if (suppressRestore[0]) return;
                if (returnToSettingsIndex >= 0) {
                    host.showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    host.restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show diagnostic dialog", t);
        }
    }

    private void performFactoryReset() {
        if (host.isFinishing() || host.isDestroyed()) return;

        try {
            new AlertDialog.Builder(host)
                    .setTitle(host.getString(R.string.reset_title))
                    .setMessage(host.getString(R.string.reset_msg))
                    .setPositiveButton(host.getString(R.string.reset_confirm_btn), (dialog, which) -> {
                        try {
                            host.db.purgeCache(false);
                            host.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE).edit().clear().apply();
                            TlsTrust.clear(host);
                            host.selectedPlaylistFilterId = null;
                            host.activeChannel = null;
                            host.selectedCategory = null;
                            host.refreshPlaylistCacheAndPills();
                            host.loadLocalData();
                            if (host.tvHeaderSyncInfo != null) host.tvHeaderSyncInfo.setText(host.getString(R.string.main_no_account));
                            if (host.tvStatusBadge != null) {
                                host.tvStatusBadge.setText(host.getString(R.string.reset_badge));
                                host.tvStatusBadge.setBackgroundColor(0xFF1E293B);
                            }
                            Toast.makeText(host, host.getString(R.string.reset_done), Toast.LENGTH_LONG).show();
                            host.mainHandler.postDelayed(host::showCloudSyncDialog, 400);
                        } catch (Exception e) {
                            Toast.makeText(host, host.getString(R.string.reset_err, LogSafe.redact(e.getMessage())), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton(host.getString(R.string.btn_cancel), null)
                    .show();
        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show reset dialog", t);
        }
    }
}
