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

final class VodDetailDialogs {

    private final MainActivity host;

    VodDetailDialogs(MainActivity host) {
        this.host = host;
    }

    private long getSavedPositionForUrl(String url) {
        if (url == null || url.isEmpty()) return 0L;
        try {
            SharedPreferences prefs = host.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            org.json.JSONObject item = root.optJSONObject(url);
            if (item != null) {
                return item.optLong("positionMs", 0L);
            }
        } catch (Exception ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
        return 0L;
    }

    private org.json.JSONObject getSavedSeriesProgress(String seriesId) {
        if (seriesId == null || seriesId.isEmpty()) return null;
        try {
            SharedPreferences prefs = host.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            return root.optJSONObject("series_" + seriesId);
        } catch (Exception ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
        return null;
    }

    private String formatPlaybackTime(long ms) {
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s);
        } else {
            return String.format(Locale.getDefault(), "%02d:%02d", m, s);
        }
    }

    private void launchMoviePlayer(String url, String title, boolean forceRestart) {
        if (host.prePlayerSnapshot == null) {
            host.prePlayerSnapshot = host.captureCurrentFocusSnapshot();
        }
        List<String> urls = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        urls.add(url);
        titles.add(title);
        PlayerActivity.pendingUrls = urls;
        PlayerActivity.pendingTitles = titles;
        PlayerActivity.pendingIndex = 0;
        PlayerActivity.pendingIsLive = false;
        PlayerActivity.pendingSeriesId = null;
        PlayerActivity.pendingForceRestart = forceRestart;
        if (forceRestart) {
            PlayerActivity.pendingStartPositionMs = 0L;
        }
        host.startActivity(new Intent(host, PlayerActivity.class));
    }

    // --- FICHE FILM (VOD MOVIE DETAIL DIALOG) ---
    private void populateActorChips(LinearLayout layoutActorsContainer, String castStr, AlertDialog dialog, KeoDatabase.ChannelItem movieItem, String[] firstActor) {
        populateActorChips(layoutActorsContainer, movieItem != null ? movieItem.director : "", castStr, dialog, movieItem, firstActor);
    }

    private void populateActorChips(LinearLayout layoutActorsContainer, String directorStr, String castStr, AlertDialog dialog, KeoDatabase.ChannelItem movieItem, String[] firstActor) {
        if (layoutActorsContainer == null) return;
        boolean hasDirector = (directorStr != null && !directorStr.trim().isEmpty());
        boolean hasCast = (castStr != null && !castStr.trim().isEmpty());
        if (!hasDirector && !hasCast) return;

        layoutActorsContainer.removeAllViews();

        // 1. Render clickable Director chip(s) first in distinct amber/gold badge style
        if (hasDirector) {
            String[] dirList = directorStr.split("[,;/]");
            int dirAdded = 0;
            for (String rawDir : dirList) {
                final String dirName = rawDir.trim();
                if (dirName.isEmpty()) continue;
                dirAdded++;

                Button dirChip = new Button(host);
                dirChip.setText("🎬 Réal. : " + dirName);
                dirChip.setTextColor(0xFFFDE68A);
                dirChip.setTextSize(11.5f);
                dirChip.setTypeface(Typeface.DEFAULT_BOLD);
                dirChip.setAllCaps(false);
                dirChip.setFocusable(true);
                dirChip.setPadding(host.dpToPx(12), host.dpToPx(5), host.dpToPx(12), host.dpToPx(5));

                GradientDrawable dirBg = new GradientDrawable();
                dirBg.setColor(0x33F59E0B);
                dirBg.setCornerRadius(host.dpToPx(14));
                dirBg.setStroke(host.dpToPx(1), 0xFFF59E0B);
                dirChip.setBackground(dirBg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, host.dpToPx(34));
                lp.setMarginEnd(host.dpToPx(8));
                dirChip.setLayoutParams(lp);

                dirChip.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable bg = (GradientDrawable) dirChip.getBackground();
                    if (hasFocus) {
                        bg.setColor(0xFFD97706);
                        bg.setStroke(host.dpToPx(2), Color.WHITE);
                        dirChip.setTextColor(Color.WHITE);
                        dirChip.setScaleX(1.05f);
                        dirChip.setScaleY(1.05f);
                    } else {
                        bg.setColor(0x33F59E0B);
                        bg.setStroke(host.dpToPx(1), 0xFFF59E0B);
                        dirChip.setTextColor(0xFFFDE68A);
                        dirChip.setScaleX(1.0f);
                        dirChip.setScaleY(1.0f);
                    }
                });

                dirChip.setOnClickListener(v -> {
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    host.switchToSearch(dirName, movieItem);
                });

                layoutActorsContainer.addView(dirChip);
                if (dirAdded >= 3) break;
            }
        }

        // 2. Render clickable Actor chips right after Director chip(s)
        if (hasCast) {
            String[] actorList = castStr.split("[,;/]");
            int addedCount = 0;
            for (String rawActor : actorList) {
                final String actorName = rawActor.trim();
                if (actorName.isEmpty()) continue;
                if (addedCount == 0 && firstActor != null && firstActor.length > 0) {
                    firstActor[0] = actorName;
                }
                addedCount++;

                Button actorChip = new Button(host);
                actorChip.setText("👤 " + actorName);
                actorChip.setTextColor(0xFFE2E8F0);
                actorChip.setTextSize(11.5f);
                actorChip.setTypeface(Typeface.DEFAULT_BOLD);
                actorChip.setAllCaps(false);
                actorChip.setFocusable(true);
                actorChip.setPadding(host.dpToPx(12), host.dpToPx(5), host.dpToPx(12), host.dpToPx(5));

                GradientDrawable chipBg = new GradientDrawable();
                chipBg.setColor(0x2B334155);
                chipBg.setCornerRadius(host.dpToPx(14));
                chipBg.setStroke(host.dpToPx(1), 0xFF475569);
                actorChip.setBackground(chipBg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, host.dpToPx(34));
                lp.setMarginEnd(host.dpToPx(8));
                actorChip.setLayoutParams(lp);

                actorChip.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable bg = (GradientDrawable) actorChip.getBackground();
                    if (hasFocus) {
                        bg.setColor(0xFF0284C7);
                        bg.setStroke(host.dpToPx(2), Color.WHITE);
                        actorChip.setScaleX(1.05f);
                        actorChip.setScaleY(1.05f);
                    } else {
                        bg.setColor(0x2B334155);
                        bg.setStroke(host.dpToPx(1), 0xFF475569);
                        actorChip.setScaleX(1.0f);
                        actorChip.setScaleY(1.0f);
                    }
                });

                actorChip.setOnClickListener(v -> {
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    host.switchToSearch(actorName, movieItem);
                });

                layoutActorsContainer.addView(actorChip);
                if (addedCount >= 16) break;
            }
        }
    }

    private void bindDirectorHeaderButton(Button btnDir, TextView tvDir, final String directorStr, final AlertDialog dialog, final KeoDatabase.ChannelItem item) {
        if (directorStr != null && !directorStr.trim().isEmpty()) {
            String[] dirs = directorStr.split("[,;/]");
            final String firstDir = dirs.length > 0 ? dirs[0].trim() : directorStr.trim();
            if (btnDir != null) {
                btnDir.setText("🎬 Réalisateur : " + directorStr.trim());
                btnDir.setVisibility(View.VISIBLE);
                btnDir.setOnClickListener(v -> {
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    host.switchToSearch(firstDir, item);
                });
                if (tvDir != null) tvDir.setVisibility(View.GONE);
            } else if (tvDir != null) {
                tvDir.setText("Réalisateur : " + directorStr.trim());
                tvDir.setVisibility(View.VISIBLE);
            }
        } else {
            if (btnDir != null) btnDir.setVisibility(View.GONE);
            if (tvDir != null) tvDir.setVisibility(View.GONE);
        }
    }

    private void enrichItemCreditsFromTmdb(final KeoDatabase.ChannelItem item, final AlertDialog dialog,
                                           final Button btnDir, final TextView tvDir,
                                           final LinearLayout layoutActorsContainer, final String[] firstActor) {
        if (item == null || item.name == null) return;
        boolean needDirector = (item.director == null || item.director.trim().isEmpty());
        boolean needCast = (item.cast == null || item.cast.trim().isEmpty());
        if (!needDirector && !needCast) return;

        host.bgExecutor.execute(() -> {
            try {
                String cleanTitle = KeoDatabase.extractCleanTitle(item.name);
                if (cleanTitle.length() < 2) return;
                int targetYear = KeoDatabase.extractYear(item.name, item.releaseDate);
                boolean isSeries = "series".equalsIgnoreCase(item.streamType);
                String encTitle = URLEncoder.encode(cleanTitle, "UTF-8");

                int tmdbId = -1;
                if (isSeries) {
                    String searchUrl = "https://api.themoviedb.org/3/search/tv?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR";
                    String json = XtreamClient.fetchTmdbUrl(searchUrl);
                    JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
                    JsonArray arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    if (arr != null && arr.size() > 0) {
                        tmdbId = pickBestTmdbMatchId(arr, cleanTitle, targetYear);
                    }
                } else {
                    String searchUrl = "https://api.themoviedb.org/3/search/movie?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR"
                            + (targetYear > 0 ? "&year=" + targetYear : "");
                    String json = XtreamClient.fetchTmdbUrl(searchUrl);
                    JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
                    JsonArray arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    if ((arr == null || arr.size() == 0) && targetYear > 0) {
                        String fallbackUrl = "https://api.themoviedb.org/3/search/movie?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR";
                        json = XtreamClient.fetchTmdbUrl(fallbackUrl);
                        obj = JsonParser.parseString(json).getAsJsonObject();
                        arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    }
                    if (arr != null && arr.size() > 0) {
                        tmdbId = pickBestTmdbMatchId(arr, cleanTitle, targetYear);
                    }
                }

                if (tmdbId <= 0) return;

                String foundDirector = "";
                String foundCast = "";

                if (isSeries) {
                    String detailUrl = "https://api.themoviedb.org/3/tv/" + tmdbId + "?api_key=f090bb54758cabf231fb605d3e3e0468&append_to_response=credits&language=fr-FR";
                    String detailJson = XtreamClient.fetchTmdbUrl(detailUrl);
                    JsonObject detailObj = JsonParser.parseString(detailJson).getAsJsonObject();
                    List<String> dirs = new ArrayList<>();
                    if (detailObj.has("created_by") && detailObj.get("created_by").isJsonArray()) {
                        JsonArray cb = detailObj.getAsJsonArray("created_by");
                        for (int i = 0; i < Math.min(2, cb.size()); i++) {
                            JsonObject p = cb.get(i).getAsJsonObject();
                            if (p.has("name") && !p.get("name").isJsonNull()) {
                                dirs.add(p.get("name").getAsString().trim());
                            }
                        }
                    }
                    if (detailObj.has("credits") && detailObj.get("credits").isJsonObject()) {
                        JsonObject cred = detailObj.getAsJsonObject("credits");
                        if (dirs.isEmpty() && cred.has("crew") && cred.get("crew").isJsonArray()) {
                            JsonArray crew = cred.getAsJsonArray("crew");
                            for (int i = 0; i < crew.size(); i++) {
                                JsonObject c = crew.get(i).getAsJsonObject();
                                String job = c.has("job") && !c.get("job").isJsonNull() ? c.get("job").getAsString() : "";
                                if ("Director".equalsIgnoreCase(job) || "Series Director".equalsIgnoreCase(job)) {
                                    String n = c.has("name") && !c.get("name").isJsonNull() ? c.get("name").getAsString().trim() : "";
                                    if (!n.isEmpty() && !dirs.contains(n)) dirs.add(n);
                                    if (dirs.size() >= 2) break;
                                }
                            }
                        }
                        if (cred.has("cast") && cred.get("cast").isJsonArray()) {
                            JsonArray castArr = cred.getAsJsonArray("cast");
                            List<String> actors = new ArrayList<>();
                            for (int i = 0; i < Math.min(12, castArr.size()); i++) {
                                JsonObject a = castArr.get(i).getAsJsonObject();
                                if (a.has("name") && !a.get("name").isJsonNull()) {
                                    actors.add(a.get("name").getAsString().trim());
                                }
                            }
                            foundCast = android.text.TextUtils.join(", ", actors);
                        }
                    }
                    foundDirector = android.text.TextUtils.join(", ", dirs);
                } else {
                    String credUrl = "https://api.themoviedb.org/3/movie/" + tmdbId + "/credits?api_key=f090bb54758cabf231fb605d3e3e0468&language=fr-FR";
                    String credJson = XtreamClient.fetchTmdbUrl(credUrl);
                    JsonObject credObj = JsonParser.parseString(credJson).getAsJsonObject();
                    if (credObj.has("crew") && credObj.get("crew").isJsonArray()) {
                        JsonArray crew = credObj.getAsJsonArray("crew");
                        List<String> dirs = new ArrayList<>();
                        for (int i = 0; i < crew.size(); i++) {
                            JsonObject c = crew.get(i).getAsJsonObject();
                            String job = c.has("job") && !c.get("job").isJsonNull() ? c.get("job").getAsString() : "";
                            if ("Director".equalsIgnoreCase(job)) {
                                String n = c.has("name") && !c.get("name").isJsonNull() ? c.get("name").getAsString().trim() : "";
                                if (!n.isEmpty() && !dirs.contains(n)) dirs.add(n);
                                if (dirs.size() >= 2) break;
                            }
                        }
                        foundDirector = android.text.TextUtils.join(", ", dirs);
                    }
                    if (credObj.has("cast") && credObj.get("cast").isJsonArray()) {
                        JsonArray castArr = credObj.getAsJsonArray("cast");
                        List<String> actors = new ArrayList<>();
                        for (int i = 0; i < Math.min(12, castArr.size()); i++) {
                            JsonObject a = castArr.get(i).getAsJsonObject();
                            if (a.has("name") && !a.get("name").isJsonNull()) {
                                actors.add(a.get("name").getAsString().trim());
                            }
                        }
                        foundCast = android.text.TextUtils.join(", ", actors);
                    }
                }

                boolean updated = false;
                if ((item.director == null || item.director.trim().isEmpty()) && !foundDirector.isEmpty()) {
                    item.director = foundDirector;
                    updated = true;
                }
                if ((item.cast == null || item.cast.trim().isEmpty()) && !foundCast.isEmpty()) {
                    item.cast = foundCast;
                    updated = true;
                }
                if (!updated) return;

                host.db.updateChannelMetadata(item.id, item.cast, item.director, item.plot, item.genre, item.releaseDate, item.rating);

                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed() || dialog == null || !dialog.isShowing()) return;
                    bindDirectorHeaderButton(btnDir, tvDir, item.director, dialog, item);
                    populateActorChips(layoutActorsContainer, item.director, item.cast, dialog, item, firstActor);
                });
            } catch (Exception ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
        });
    }

    private static int pickBestTmdbMatchId(JsonArray results, String cleanTitle, int targetYear) {
        String targetNorm = KeoDatabase.normalizeTitleForMatch(cleanTitle);
        int bestId = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < Math.min(8, results.size()); i++) {
            JsonObject r = results.get(i).getAsJsonObject();
            if (!r.has("id") || r.get("id").isJsonNull()) continue;
            int id = r.get("id").getAsInt();
            String t1 = r.has("title") && !r.get("title").isJsonNull() ? r.get("title").getAsString()
                    : (r.has("name") && !r.get("name").isJsonNull() ? r.get("name").getAsString() : "");
            String t2 = r.has("original_title") && !r.get("original_title").isJsonNull() ? r.get("original_title").getAsString()
                    : (r.has("original_name") && !r.get("original_name").isJsonNull() ? r.get("original_name").getAsString() : "");
            String n1 = KeoDatabase.normalizeTitleForMatch(t1);
            String n2 = KeoDatabase.normalizeTitleForMatch(t2);
            int y = TmdbSearchHelper.extractCreditYear(r);

            int score = 0;
            if (n1.equals(targetNorm) || n2.equals(targetNorm)) {
                score += 500;
            } else if (n1.startsWith(targetNorm) || n2.startsWith(targetNorm)) {
                score += 200;
            }
            if (targetYear > 0 && y > 0) {
                int diff = Math.abs(targetYear - y);
                if (diff == 0) score += 400;
                else if (diff <= 1) score += 250;
                else if (diff <= 2) score += 100;
                else score -= 300;
            }
            score -= (i * 15);
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
            }
        }
        return bestId;
    }
    void showMovieDetailDialog(final KeoDatabase.ChannelItem movieItem) {
        if (host.isFinishing() || host.isDestroyed() || movieItem == null) return;

        try {
            final MainActivity.FocusSnapshot snap = host.captureCurrentFocusSnapshot();
            final KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(movieItem);
            View view = LayoutInflater.from(host).inflate(R.layout.dialog_movie_detail, null);

            TextView tvTitle = view.findViewById(R.id.tv_movie_title);
            TextView tvRating = view.findViewById(R.id.tv_movie_rating);
            TextView tvYear = view.findViewById(R.id.tv_movie_year);
            TextView tvDuration = view.findViewById(R.id.tv_movie_duration);
            TextView tvGenre = view.findViewById(R.id.tv_movie_genre);
            ImageView ivPoster = view.findViewById(R.id.iv_movie_poster);
            TextView tvPlot = view.findViewById(R.id.tv_movie_plot);
            TextView tvDirector = view.findViewById(R.id.tv_movie_director);
            Button btnMovieDirector = view.findViewById(R.id.btn_movie_director);
            TextView tvCast = view.findViewById(R.id.tv_movie_cast);
            LinearLayout layoutActorsContainer = view.findViewById(R.id.layout_actors_container);
            Button btnSearchActor = view.findViewById(R.id.btn_search_actor);
            Button btnRestart = view.findViewById(R.id.btn_restart_movie);
            Button btnPlay = view.findViewById(R.id.btn_play_movie);
            Button btnFav = view.findViewById(R.id.btn_fav_movie);
            Button btnClose = view.findViewById(R.id.btn_close_movie);

            tvTitle.setText(movieItem.name);
            if (movieItem.logo != null && !movieItem.logo.isEmpty()) {
                ImageLoader.load(host, movieItem.logo, ivPoster);
            }

            final AlertDialog dialog = new AlertDialog.Builder(host)
                    .setView(view)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            final String[] firstActor = new String[]{""};
            final String[] streamUrlHolder = new String[]{movieItem.streamUrl};
            final long[] savedPosHolder = new long[]{getSavedPositionForUrl(movieItem.streamUrl)};

            // Immediate pre-population from cached database metadata
            if (movieItem.rating != null && !movieItem.rating.isEmpty()) {
                tvRating.setText("⭐ " + movieItem.rating);
            }
            if (movieItem.releaseDate != null && !movieItem.releaseDate.isEmpty()) {
                tvYear.setText(movieItem.releaseDate);
            }
            if (movieItem.genre != null && !movieItem.genre.isEmpty()) {
                tvGenre.setText(" • " + movieItem.genre);
            }
            if (movieItem.plot != null && !movieItem.plot.isEmpty()) {
                tvPlot.setText(movieItem.plot);
            }
            bindDirectorHeaderButton(btnMovieDirector, tvDirector, movieItem.director, dialog, movieItem);
            if ((movieItem.director != null && !movieItem.director.isEmpty()) || (movieItem.cast != null && !movieItem.cast.isEmpty())) {
                populateActorChips(layoutActorsContainer, movieItem.director, movieItem.cast, dialog, movieItem, firstActor);
            }
            enrichItemCreditsFromTmdb(movieItem, dialog, btnMovieDirector, tvDirector, layoutActorsContainer, firstActor);

            Runnable updatePlayButtons = () -> {
                long pos = savedPosHolder[0];
                if (pos > 15000L) {
                    btnPlay.setText(host.getString(R.string.vod_resume_fmt, formatPlaybackTime(pos)));
                    if (btnRestart != null) {
                        btnRestart.setVisibility(View.VISIBLE);
                        btnRestart.setText(host.getString(R.string.vod_restart_beginning));
                    }
                } else {
                    btnPlay.setText(host.getString(R.string.vod_watch_movie));
                    if (btnRestart != null) {
                        btnRestart.setVisibility(View.GONE);
                    }
                }
            };
            updatePlayButtons.run();

            if (pl != null && "xtream".equalsIgnoreCase(pl.type) && pl.serverUrl != null && !pl.serverUrl.isEmpty()) {
                final String vodLookupId = (movieItem.streamId != null && !movieItem.streamId.isEmpty()) ? movieItem.streamId : movieItem.id;
                host.xtreamClient.fetchVodInfo(pl.serverUrl, pl.username, pl.password, vodLookupId, new XtreamClient.VodInfoCallback() {
                    @Override
                    public void onSuccess(JsonObject info, JsonObject movieData) {
                        if (host.isFinishing() || host.isDestroyed()) return;

                        if (info.has("name") && !info.get("name").isJsonNull()) {
                            tvTitle.setText(info.get("name").getAsString());
                        }
                        if (info.has("rating") && !info.get("rating").isJsonNull()) {
                            tvRating.setText("⭐ " + info.get("rating").getAsString());
                        }
                        if (info.has("releasedate") && !info.get("releasedate").isJsonNull()) {
                            tvYear.setText(info.get("releasedate").getAsString());
                        } else if (info.has("year") && !info.get("year").isJsonNull()) {
                            tvYear.setText(info.get("year").getAsString());
                        }
                        if (info.has("duration_secs") && !info.get("duration_secs").isJsonNull()) {
                            try {
                                int secs = Integer.parseInt(info.get("duration_secs").getAsString());
                                int hours = secs / 3600;
                                int mins = (secs % 3600) / 60;
                                tvDuration.setText(" • " + (hours > 0 ? hours + "h " : "") + mins + "m");
                            } catch (Exception ignored) { LogSafe.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
                        }
                        if (info.has("genre") && !info.get("genre").isJsonNull()) {
                            tvGenre.setText(" • " + info.get("genre").getAsString());
                        }
                        if (info.has("plot") && !info.get("plot").isJsonNull()) {
                            tvPlot.setText(info.get("plot").getAsString());
                        }

                        // Extract full metadata
                        String cast = "";
                        if (info.has("cast") && !info.get("cast").isJsonNull()) {
                            cast = info.get("cast").getAsString().trim();
                        } else if (info.has("actors") && !info.get("actors").isJsonNull()) {
                            cast = info.get("actors").getAsString().trim();
                        }
                        String director = info.has("director") && !info.get("director").isJsonNull() ? info.get("director").getAsString().trim() : (movieItem.director != null ? movieItem.director : "");
                        String genre = info.has("genre") && !info.get("genre").isJsonNull() ? info.get("genre").getAsString().trim() : (movieItem.genre != null ? movieItem.genre : "");
                        String plot = info.has("plot") && !info.get("plot").isJsonNull() ? info.get("plot").getAsString().trim() : (movieItem.plot != null ? movieItem.plot : "");
                        String releaseDate = "";
                        if (info.has("releasedate") && !info.get("releasedate").isJsonNull()) {
                            releaseDate = info.get("releasedate").getAsString().trim();
                        } else if (info.has("year") && !info.get("year").isJsonNull()) {
                            releaseDate = info.get("year").getAsString().trim();
                        } else if (movieItem.releaseDate != null) {
                            releaseDate = movieItem.releaseDate;
                        }
                        String rating = info.has("rating") && !info.get("rating").isJsonNull() ? info.get("rating").getAsString().trim() : (movieItem.rating != null ? movieItem.rating : "");

                        if (!cast.isEmpty()) {
                            movieItem.cast = cast;
                        }
                        if (!director.isEmpty()) {
                            movieItem.director = director;
                        }
                        movieItem.genre = genre;
                        movieItem.plot = plot;
                        movieItem.releaseDate = releaseDate;
                        movieItem.rating = rating;

                        bindDirectorHeaderButton(btnMovieDirector, tvDirector, movieItem.director, dialog, movieItem);
                        if ((movieItem.director != null && !movieItem.director.isEmpty()) || (movieItem.cast != null && !movieItem.cast.isEmpty())) {
                            populateActorChips(layoutActorsContainer, movieItem.director, movieItem.cast, dialog, movieItem, firstActor);
                        }
                        enrichItemCreditsFromTmdb(movieItem, dialog, btnMovieDirector, tvDirector, layoutActorsContainer, firstActor);

                        // Persist metadata asynchronously in database
                        final String fCast = movieItem.cast;
                        final String fDirector = director;
                        final String fGenre = genre;
                        final String fPlot = plot;
                        final String fReleaseDate = releaseDate;
                        final String fRating = rating;
                        host.bgExecutor.execute(() -> host.db.updateChannelMetadata(movieItem.id, fCast, fDirector, fPlot, fGenre, fReleaseDate, fRating));

                        if (info.has("movie_image") && !info.get("movie_image").isJsonNull()) {
                            ImageLoader.load(host, info.get("movie_image").getAsString(), ivPoster);
                        }
                        if (movieData.has("container_extension") && !movieData.get("container_extension").isJsonNull()) {
                            String ext = movieData.get("container_extension").getAsString();
                            String rawId = movieItem.id.replace("xtream_vod_", "");
                            streamUrlHolder[0] = pl.serverUrl.replaceAll("/+$", "") + "/movie/" + pl.username + "/" + pl.password + "/" + rawId + "." + ext;

                            long constructedPos = getSavedPositionForUrl(streamUrlHolder[0]);
                            if (constructedPos > 15000L) {
                                savedPosHolder[0] = constructedPos;
                            }
                            host.runOnUiThread(updatePlayButtons);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        LogSafe.e(MainActivity.TAG, "Vod info error: " + error);
                    }
                });
            }

            btnPlay.setOnClickListener(v -> {
                host.prePlayerSnapshot = snap;
                host.suppressNextDialogDismissRestore = true;
                dialog.dismiss();
                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), false);
            });

            btnPlay.setOnLongClickListener(v -> {
                if (savedPosHolder[0] > 15000L) {
                    new AlertDialog.Builder(host)
                            .setTitle(tvTitle.getText().toString())
                            .setMessage(host.getString(R.string.vod_movie_play_opts))
                            .setPositiveButton(host.getString(R.string.vod_restart_beginning), (d, which) -> {
                                host.prePlayerSnapshot = snap;
                                host.suppressNextDialogDismissRestore = true;
                                dialog.dismiss();
                                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), true);
                            })
                            .setNegativeButton(host.getString(R.string.vod_resume_fmt, formatPlaybackTime(savedPosHolder[0])), (d, which) -> {
                                host.prePlayerSnapshot = snap;
                                host.suppressNextDialogDismissRestore = true;
                                dialog.dismiss();
                                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), false);
                            })
                            .setNeutralButton(host.getString(R.string.btn_cancel), null)
                            .show();
                    return true;
                }
                return false;
            });

            if (btnRestart != null) {
                btnRestart.setOnClickListener(v -> {
                    host.prePlayerSnapshot = snap;
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), true);
                });
            }

            btnFav.setText(host.getString(movieItem.isFav ? R.string.vod_btn_unfav : R.string.vod_btn_fav));
            btnFav.setOnClickListener(v -> {
                host.db.toggleFavorite(movieItem.id);
                movieItem.isFav = !movieItem.isFav;
                btnFav.setText(host.getString(movieItem.isFav ? R.string.vod_btn_unfav : R.string.vod_btn_fav));
                Toast.makeText(host, host.getString(movieItem.isFav ? R.string.vod_fav_added : R.string.vod_fav_removed), Toast.LENGTH_SHORT).show();
                host.pushAccountsToCloud(false);
            });

            if (btnSearchActor != null) {
                btnSearchActor.setOnClickListener(v -> {
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    if (!firstActor[0].isEmpty()) {
                        host.switchToSearch(firstActor[0], movieItem);
                    } else {
                        host.switchToSearch(tvTitle.getText().toString(), movieItem);
                    }
                });
            }

            btnClose.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                if (host.suppressNextDialogDismissRestore) {
                    host.suppressNextDialogDismissRestore = false;
                    return;
                }
                host.restoreFocusSnapshot(snap);
            });
            dialog.show();

            if (dialog.getWindow() != null) {
                DisplayMetrics dm = host.getResources().getDisplayMetrics();
                int w = (int) (dm.widthPixels * 0.94f);
                int h = (int) (dm.heightPixels * 0.92f);
                dialog.getWindow().setLayout(w, h);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }

            btnPlay.requestFocus();

        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show movie detail dialog", t);
        }
    }

    // --- FICHE SÉRIE (SERIES DETAIL DIALOG WITH SEASONS & EPISODES) ---
    void showSeriesDetailDialog(final KeoDatabase.ChannelItem seriesItem) {
        if (host.isFinishing() || host.isDestroyed() || seriesItem == null) return;

        try {
            final MainActivity.FocusSnapshot snap = host.captureCurrentFocusSnapshot();
            final KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(seriesItem);
            View view = LayoutInflater.from(host).inflate(R.layout.dialog_series_detail, null);

            TextView tvTitle = view.findViewById(R.id.tv_series_title);
            TextView tvRating = view.findViewById(R.id.tv_series_rating);
            TextView tvMeta = view.findViewById(R.id.tv_series_meta);
            TextView tvDirector = view.findViewById(R.id.tv_series_director);
            Button btnSeriesDirector = view.findViewById(R.id.btn_series_director);
            ImageView ivCover = view.findViewById(R.id.iv_series_cover);
            TextView tvPlot = view.findViewById(R.id.tv_series_plot);
            TextView tvCast = view.findViewById(R.id.tv_series_cast);
            LinearLayout layoutActorsContainer = view.findViewById(R.id.layout_series_actors_container);
            Button btnResume = view.findViewById(R.id.btn_resume_series);
            LinearLayout layoutSeasons = view.findViewById(R.id.layout_seasons);
            RecyclerView recyclerEpisodes = view.findViewById(R.id.recycler_episodes);
            Button btnSearchActor = view.findViewById(R.id.btn_search_series_actor);
            Button btnFav = view.findViewById(R.id.btn_fav_series);
            Button btnClose = view.findViewById(R.id.btn_close_series);

            recyclerEpisodes.setLayoutManager(new LinearLayoutManager(host));

            tvTitle.setText(seriesItem.name);
            if (seriesItem.logo != null && !seriesItem.logo.isEmpty()) {
                ImageLoader.load(host, seriesItem.logo, ivCover);
            }

            final AlertDialog dialog = new AlertDialog.Builder(host)
                    .setView(view)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            final String[] firstActor = new String[]{""};
            final String rawId = (seriesItem.streamId != null && !seriesItem.streamId.isEmpty())
                    ? seriesItem.streamId
                    : seriesItem.id.replaceFirst("^.*xtream_series_", "");

            // Pre-populate cached metadata
            if (seriesItem.rating != null && !seriesItem.rating.isEmpty()) {
                tvRating.setText("⭐ " + seriesItem.rating);
            }
            if (seriesItem.plot != null && !seriesItem.plot.isEmpty()) {
                tvPlot.setText(seriesItem.plot);
            }
            bindDirectorHeaderButton(btnSeriesDirector, tvDirector, seriesItem.director, dialog, seriesItem);
            if (seriesItem.genre != null && !seriesItem.genre.isEmpty() && tvMeta != null) {
                String meta = (seriesItem.releaseDate != null ? seriesItem.releaseDate + " • " : "") + seriesItem.genre;
                tvMeta.setText(meta);
            }
            if ((seriesItem.director != null && !seriesItem.director.isEmpty()) || (seriesItem.cast != null && !seriesItem.cast.isEmpty())) {
                populateActorChips(layoutActorsContainer, seriesItem.director, seriesItem.cast, dialog, seriesItem, firstActor);
            }
            enrichItemCreditsFromTmdb(seriesItem, dialog, btnSeriesDirector, tvDirector, layoutActorsContainer, firstActor);

            // Check saved series resume progress
            org.json.JSONObject savedProg = getSavedSeriesProgress(rawId);
            if (savedProg != null && btnResume != null) {
                final String savedUrl = savedProg.optString("url", "");
                final String savedTitle = savedProg.optString("title", "");
                final long savedPos = savedProg.optLong("positionMs", 0L);
                if (savedPos > 15000L && !savedUrl.isEmpty()) {
                    btnResume.setVisibility(View.VISIBLE);
                    String shortTitle = savedTitle.replace(seriesItem.name, "").replaceAll("^\\s*-\\s*", "").trim();
                    if (shortTitle.isEmpty()) shortTitle = savedTitle;
                    btnResume.setText(host.getString(R.string.vod_resume_series_fmt, shortTitle, formatPlaybackTime(savedPos)));
                    btnResume.setOnClickListener(v -> {
                        host.prePlayerSnapshot = snap;
                        host.suppressNextDialogDismissRestore = true;
                        dialog.dismiss();
                        List<String> urls = new ArrayList<>();
                        urls.add(savedUrl);
                        List<String> titles = new ArrayList<>();
                        titles.add(savedTitle.isEmpty() ? seriesItem.name : savedTitle);
                        PlayerActivity.pendingUrls = urls;
                        PlayerActivity.pendingTitles = titles;
                        PlayerActivity.pendingIndex = 0;
                        PlayerActivity.pendingIsLive = false;
                        PlayerActivity.pendingSeriesId = rawId;
                        Intent intent = new Intent(host, PlayerActivity.class);
                        host.startActivity(intent);
                    });
                    btnResume.setOnLongClickListener(v -> {
                        new AlertDialog.Builder(host)
                                .setTitle(seriesItem.name)
                                .setMessage(host.getString(R.string.vod_series_resume_opts))
                                .setPositiveButton(host.getString(R.string.vod_restart_episode), (d, which) -> {
                                    host.prePlayerSnapshot = snap;
                                    host.suppressNextDialogDismissRestore = true;
                                    dialog.dismiss();
                                    List<String> urls = new ArrayList<>();
                                    urls.add(savedUrl);
                                    List<String> titles = new ArrayList<>();
                                    titles.add(savedTitle.isEmpty() ? seriesItem.name : savedTitle);
                                    PlayerActivity.pendingUrls = urls;
                                    PlayerActivity.pendingTitles = titles;
                                    PlayerActivity.pendingIndex = 0;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = rawId;
                                    PlayerActivity.pendingForceRestart = true;
                                    Intent intent = new Intent(host, PlayerActivity.class);
                                    host.startActivity(intent);
                                })
                                .setNegativeButton(host.getString(R.string.vod_resume_fmt, formatPlaybackTime(savedPos)), (d, which) -> {
                                    btnResume.performClick();
                                })
                                .setNeutralButton(host.getString(R.string.btn_cancel), null)
                                .show();
                        return true;
                    });
                } else {
                    btnResume.setVisibility(View.GONE);
                }
            } else if (btnResume != null) {
                btnResume.setVisibility(View.GONE);
            }

            // Favorites button
            if (btnFav != null) {
                btnFav.setText(host.getString(seriesItem.isFav ? R.string.vod_btn_unfav : R.string.vod_btn_fav));
                btnFav.setOnClickListener(v -> {
                    host.db.toggleFavorite(seriesItem.id);
                    seriesItem.isFav = !seriesItem.isFav;
                    btnFav.setText(host.getString(seriesItem.isFav ? R.string.vod_btn_unfav : R.string.vod_btn_fav));
                    Toast.makeText(host, host.getString(seriesItem.isFav ? R.string.vod_fav_added : R.string.vod_fav_removed), Toast.LENGTH_SHORT).show();
                    host.pushAccountsToCloud(false);
                });
            }

            // Search actor / series button
            if (btnSearchActor != null) {
                btnSearchActor.setOnClickListener(v -> {
                    host.suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    if (firstActor[0] != null && !firstActor[0].isEmpty()) {
                        host.switchToSearch(firstActor[0], seriesItem);
                    } else {
                        host.switchToSearch(seriesItem.name, seriesItem);
                    }
                });
            }

            if (pl != null && "xtream".equalsIgnoreCase(pl.type) && pl.serverUrl != null && !pl.serverUrl.isEmpty()) {
                host.xtreamClient.fetchSeriesInfo(pl.serverUrl, pl.username, pl.password, rawId, new XtreamClient.SeriesInfoCallback() {
                    @Override
                    public void onSuccess(JsonObject seriesDetails) {
                        if (host.isFinishing() || host.isDestroyed()) return;

                        JsonObject info = seriesDetails.has("info") && seriesDetails.get("info").isJsonObject()
                                 ? seriesDetails.getAsJsonObject("info") : new JsonObject();

                        if (info.has("name") && !info.get("name").isJsonNull()) {
                            tvTitle.setText(info.get("name").getAsString());
                        }
                        if (info.has("rating") && !info.get("rating").isJsonNull()) {
                            tvRating.setText("⭐ " + info.get("rating").getAsString());
                        }
                        if (info.has("plot") && !info.get("plot").isJsonNull()) {
                            tvPlot.setText(info.get("plot").getAsString());
                        }
                        if (info.has("cover") && !info.get("cover").isJsonNull()) {
                            ImageLoader.load(host, info.get("cover").getAsString(), ivCover);
                        }

                        // Extract and cache metadata
                        String cast = info.has("cast") && !info.get("cast").isJsonNull() ? info.get("cast").getAsString().trim() : (seriesItem.cast != null ? seriesItem.cast : "");
                        if (cast.isEmpty() && info.has("actors") && !info.get("actors").isJsonNull()) {
                            cast = info.get("actors").getAsString().trim();
                        }
                        String director = info.has("director") && !info.get("director").isJsonNull() ? info.get("director").getAsString().trim() : (seriesItem.director != null ? seriesItem.director : "");
                        String genre = info.has("genre") && !info.get("genre").isJsonNull() ? info.get("genre").getAsString().trim() : (seriesItem.genre != null ? seriesItem.genre : "");
                        String plot = info.has("plot") && !info.get("plot").isJsonNull() ? info.get("plot").getAsString().trim() : (seriesItem.plot != null ? seriesItem.plot : "");
                        String releaseDate = info.has("releaseDate") && !info.get("releaseDate").isJsonNull() ? info.get("releaseDate").getAsString().trim() : (seriesItem.releaseDate != null ? seriesItem.releaseDate : "");
                        String rating = info.has("rating") && !info.get("rating").isJsonNull() ? info.get("rating").getAsString().trim() : (seriesItem.rating != null ? seriesItem.rating : "");

                        if (!cast.isEmpty()) {
                            seriesItem.cast = cast;
                        }
                        if (!director.isEmpty()) {
                            seriesItem.director = director;
                        }
                        seriesItem.genre = genre;
                        seriesItem.plot = plot;
                        seriesItem.releaseDate = releaseDate;
                        seriesItem.rating = rating;

                        bindDirectorHeaderButton(btnSeriesDirector, tvDirector, seriesItem.director, dialog, seriesItem);
                        if (tvMeta != null && (!genre.isEmpty() || !releaseDate.isEmpty())) {
                            tvMeta.setText((!releaseDate.isEmpty() ? releaseDate + " • " : "") + genre);
                        }
                        if ((seriesItem.director != null && !seriesItem.director.isEmpty()) || (seriesItem.cast != null && !seriesItem.cast.isEmpty())) {
                            populateActorChips(layoutActorsContainer, seriesItem.director, seriesItem.cast, dialog, seriesItem, firstActor);
                        }
                        enrichItemCreditsFromTmdb(seriesItem, dialog, btnSeriesDirector, tvDirector, layoutActorsContainer, firstActor);

                        final String fCast = cast;
                        final String fDirector = director;
                        final String fGenre = genre;
                        final String fPlot = plot;
                        final String fReleaseDate = releaseDate;
                        final String fRating = rating;
                        host.bgExecutor.execute(() -> host.db.updateChannelMetadata(seriesItem.id, fCast, fDirector, fPlot, fGenre, fReleaseDate, fRating));

                        JsonObject episodesObj = seriesDetails.has("episodes") && seriesDetails.get("episodes").isJsonObject()
                                ? seriesDetails.getAsJsonObject("episodes") : new JsonObject();

                        layoutSeasons.removeAllViews();
                        List<String> seasonKeys = new ArrayList<>(episodesObj.keySet());

                        if (seasonKeys.isEmpty()) {
                            tvPlot.setText(host.getString(R.string.vod_no_episodes));
                            return;
                        }

                        final Button[] seasonButtons = new Button[seasonKeys.size()];
                        for (int s = 0; s < seasonKeys.size(); s++) {
                            final int sIdx = s;
                            final String seasonKey = seasonKeys.get(s);
                            Button btnSeason = new Button(host);
                            btnSeason.setText(host.getString(R.string.vod_season_fmt)
                                    .replace("%1$d", seasonKey));
                            btnSeason.setTextSize(11);
                            btnSeason.setTextColor(0xFFFFFFFF);
                            btnSeason.setBackgroundResource(R.drawable.bg_tab_selector);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, host.dpToPx(34));
                            lp.setMarginEnd(host.dpToPx(8));
                            btnSeason.setLayoutParams(lp);
                            btnSeason.setFocusable(true);
                            seasonButtons[s] = btnSeason;

                            btnSeason.setOnClickListener(v -> {
                                for (Button b : seasonButtons) if (b != null) b.setSelected(false);
                                btnSeason.setSelected(true);
                                loadEpisodesForSeason(episodesObj.getAsJsonArray(seasonKey), recyclerEpisodes, dialog, seriesItem.name, pl, rawId, snap);
                            });

                            layoutSeasons.addView(btnSeason);
                        }

                        // Select first season by default
                        if (seasonButtons[0] != null) {
                            seasonButtons[0].setSelected(true);
                            loadEpisodesForSeason(episodesObj.getAsJsonArray(seasonKeys.get(0)), recyclerEpisodes, dialog, seriesItem.name, pl, rawId, snap);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        Toast.makeText(host, "Erreur épisodes : " + error, Toast.LENGTH_SHORT).show();
                    }
                });
            }

            btnClose.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                if (host.suppressNextDialogDismissRestore) {
                    host.suppressNextDialogDismissRestore = false;
                    return;
                }
                host.restoreFocusSnapshot(snap);
            });
            dialog.show();

            if (dialog.getWindow() != null) {
                DisplayMetrics dm = host.getResources().getDisplayMetrics();
                int w = (int) (dm.widthPixels * 0.94f);
                int h = (int) (dm.heightPixels * 0.92f);
                dialog.getWindow().setLayout(w, h);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }

            if (btnResume != null && btnResume.getVisibility() == View.VISIBLE) {
                btnResume.requestFocus();
            } else if (btnFav != null) {
                btnFav.requestFocus();
            }

        } catch (Throwable t) {
            LogSafe.e(MainActivity.TAG, "Failed to show series detail dialog", t);
        }
    }

    private void loadEpisodesForSeason(JsonArray episodes, RecyclerView recycler, AlertDialog dialog, String seriesName, KeoDatabase.PlaylistItem pl, String seriesId, final MainActivity.FocusSnapshot snap) {
        if (episodes == null || episodes.size() == 0) return;

        final List<EpisodeItem> list = new ArrayList<>();
        final List<String> streamUrls = new ArrayList<>();
        final List<String> displayTitles = new ArrayList<>();

        String server = pl.serverUrl.trim().replaceAll("/+$", "");
        if (!server.startsWith("http://") && !server.startsWith("https://")) server = "http://" + server;
        String user = pl.username.trim();
        String pass = pl.password.trim();

        for (int i = 0; i < episodes.size(); i++) {
            if (!episodes.get(i).isJsonObject()) continue;
            JsonObject ep = episodes.get(i).getAsJsonObject();
            String epId = XtreamClient.getOptString(ep, "id", "");
            int epNum = XtreamClient.getOptInt(ep, "episode_num", i + 1);
            String epTitle = XtreamClient.getOptString(ep, "title", "Épisode " + epNum);
            String ext = XtreamClient.getOptString(ep, "container_extension", "mkv");
            if (ext.isEmpty()) ext = "mkv";

            JsonObject info = ep.has("info") && ep.get("info").isJsonObject() ? ep.getAsJsonObject("info") : new JsonObject();
            String plot = XtreamClient.getOptString(info, "plot", "");
            String duration = XtreamClient.getOptString(info, "duration", "");

            String streamUrl = server + "/series/" + user + "/" + pass + "/" + epId + "." + ext;
            streamUrls.add(streamUrl);
            displayTitles.add(seriesName + " - E" + epNum + " - " + epTitle);

            EpisodeItem item = new EpisodeItem();
            item.num = epNum;
            item.title = epTitle;
            item.plot = plot;
            item.duration = duration;
            item.url = streamUrl;
            list.add(item);
        }

        recycler.setAdapter(new EpisodesAdapter(list, streamUrls, displayTitles, seriesId, dialog, snap, (clickedItem, index) -> {
            host.prePlayerSnapshot = snap;
            host.suppressNextDialogDismissRestore = true;
            dialog.dismiss();
            PlayerActivity.pendingUrls = streamUrls;
            PlayerActivity.pendingTitles = displayTitles;
            PlayerActivity.pendingIndex = index;
            PlayerActivity.pendingIsLive = false;
            PlayerActivity.pendingSeriesId = seriesId;

            Intent intent = new Intent(host, PlayerActivity.class);
            host.startActivity(intent);
        }));
    }

    private static class EpisodeItem {
        int num;
        String title;
        String plot;
        String duration;
        String url;
    }

    private interface OnEpisodeClickListener {
        void onEpisodeClick(EpisodeItem item, int index);
    }

    private class EpisodesAdapter extends RecyclerView.Adapter<EpisodesAdapter.ViewHolder> {
        private final List<EpisodeItem> episodes;
        private final List<String> streamUrls;
        private final List<String> displayTitles;
        private final String seriesId;
        private final AlertDialog parentDialog;
        private final MainActivity.FocusSnapshot parentSnap;
        private final OnEpisodeClickListener listener;

        EpisodesAdapter(List<EpisodeItem> episodes, List<String> streamUrls, List<String> displayTitles, String seriesId, AlertDialog parentDialog, MainActivity.FocusSnapshot parentSnap, OnEpisodeClickListener listener) {
            this.episodes = episodes;
            this.streamUrls = streamUrls;
            this.displayTitles = displayTitles;
            this.seriesId = seriesId;
            this.parentDialog = parentDialog;
            this.parentSnap = parentSnap;
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_series_episode, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            EpisodeItem item = episodes.get(position);
            holder.tvNum.setText("E" + item.num);
            holder.tvTitle.setText(item.title);
            holder.tvPlot.setText(item.plot != null && !item.plot.isEmpty() ? item.plot : "Épisode de la série.");

            long epSavedPos = getSavedPositionForUrl(item.url);
            if (epSavedPos > 15000L) {
                holder.tvDuration.setText((item.duration != null && !item.duration.isEmpty() ? item.duration + " • " : "") + "⏱ " + formatPlaybackTime(epSavedPos));
                holder.tvDuration.setTextColor(0xFF38BDF8);
            } else {
                holder.tvDuration.setText(item.duration != null && !item.duration.isEmpty() ? item.duration : "");
                holder.tvDuration.setTextColor(0xFF64748B);
            }

            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onEpisodeClick(item, pos);
                }
            });

            holder.itemView.setOnLongClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    long posMs = getSavedPositionForUrl(item.url);
                    if (posMs > 15000L) {
                        new AlertDialog.Builder(host)
                                .setTitle(item.title)
                                .setMessage("Options de lecture de l'épisode :")
                                .setPositiveButton("↺ Recommencer du début", (d, which) -> {
                                    host.prePlayerSnapshot = parentSnap;
                                    host.suppressNextDialogDismissRestore = true;
                                    if (parentDialog != null) parentDialog.dismiss();
                                    PlayerActivity.pendingUrls = streamUrls;
                                    PlayerActivity.pendingTitles = displayTitles;
                                    PlayerActivity.pendingIndex = pos;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = seriesId;
                                    PlayerActivity.pendingForceRestart = true;
                                    Intent intent = new Intent(host, PlayerActivity.class);
                                    host.startActivity(intent);
                                })
                                .setNegativeButton("▶ Reprendre (" + formatPlaybackTime(posMs) + ")", (d, which) -> {
                                    host.prePlayerSnapshot = parentSnap;
                                    host.suppressNextDialogDismissRestore = true;
                                    if (parentDialog != null) parentDialog.dismiss();
                                    PlayerActivity.pendingUrls = streamUrls;
                                    PlayerActivity.pendingTitles = displayTitles;
                                    PlayerActivity.pendingIndex = pos;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = seriesId;
                                    Intent intent = new Intent(host, PlayerActivity.class);
                                    host.startActivity(intent);
                                })
                                .setNeutralButton("Annuler", null)
                                .show();
                        return true;
                    }
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return episodes.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvNum, tvTitle, tvPlot, tvDuration;
            ViewHolder(View v) {
                super(v);
                tvNum = v.findViewById(R.id.tv_episode_num);
                tvTitle = v.findViewById(R.id.tv_episode_title);
                tvPlot = v.findViewById(R.id.tv_episode_plot);
                tvDuration = v.findViewById(R.id.tv_episode_duration);
            }
        }
    }
}
