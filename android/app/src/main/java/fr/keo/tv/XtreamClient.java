package fr.keo.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;


public class XtreamClient {

    private static final String TAG = "XtreamClient";
    /** Préfixe d'une erreur de synchro causée par un certificat HTTPS invalide : "TLS_CERT::hôte::message". */
    public static final String TLS_ERROR_PREFIX = "TLS_CERT::";
    private static final int CATALOG_READ_TIMEOUT_MS = 90000; // gros catalogues (films, séries)
    private static final String USER_AGENT = "IPTVSmartersPro/3.1.5 (Linux; Android 12)";
    static final int MAX_REAL_ARCHIVE_DAYS = 90;
    static final int MAX_SYNTHETIC_ARCHIVE_DAYS = 30;
    private static final ExecutorService TIMELINE_EXECUTOR = Executors.newFixedThreadPool(2);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface SyncCallback {
        void onProgress(String message);
        void onSuccess(int liveCount, int vodCount, int seriesCount);
        void onWarning(String message);
        void onError(String error);
    }

    public interface SeriesInfoCallback {
        void onSuccess(JsonObject seriesDetails);
        void onError(String error);
    }

    public interface VodInfoCallback {
        void onSuccess(JsonObject info, JsonObject movieData);
        void onError(String error);
    }

    public void syncPlaylist(final String serverUrl, final String username, final String password,
                             final KeoDatabase db, final SyncCallback callback) {
        KeoDatabase.PlaylistItem item = new KeoDatabase.PlaylistItem();
        item.id = "active_xtream";
        item.name = "Abonnement Xtream";
        item.type = "xtream";
        item.serverUrl = serverUrl;
        item.username = username;
        item.password = password;
        item.colorHex = PlaylistManager.PALETTE[0];
        item.enabled = true;
        syncPlaylist(item, db, callback);
    }

    public void syncPlaylist(final KeoDatabase.PlaylistItem targetPl,
                             final KeoDatabase db, final SyncCallback callback) {
        final String serverUrl = targetPl != null ? targetPl.serverUrl : null;
        final String username = targetPl != null ? targetPl.username : null;
        final String password = targetPl != null ? targetPl.password : null;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    postProgress(callback, "Connexion au serveur Xtream...");

                    if (serverUrl == null || serverUrl.trim().isEmpty()) {
                        throw new Exception("L'adresse du serveur est vide");
                    }
                    if (username == null || username.trim().isEmpty() || password == null || password.trim().isEmpty()) {
                        throw new Exception("Identifiant ou mot de passe manquant");
                    }

                    String server = serverUrl.trim().replaceAll("/+$", "");
                    if (!server.startsWith("http://") && !server.startsWith("https://")) {
                        server = "http://" + server;
                    }

                    String cleanUser = username.trim();
                    String cleanPass = password.trim();
                    String encUser = URLEncoder.encode(cleanUser, "UTF-8");
                    String encPass = URLEncoder.encode(cleanPass, "UTF-8");

                    // 1. Authenticate & fetch user info
                    String authUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass;
                    String authJson = fetchUrl(authUrl);

                    JsonElement authElement = JsonParser.parseString(authJson.trim());
                    if (!authElement.isJsonObject()) {
                        throw new Exception("Réponse serveur invalide (Non-JSON)");
                    }

                    JsonObject authObj = authElement.getAsJsonObject();
                    JsonObject userInfo = authObj.has("user_info") && authObj.get("user_info").isJsonObject()
                            ? authObj.getAsJsonObject("user_info") : null;

                    if (userInfo != null) {
                        if (userInfo.has("auth")) {
                            int auth = getOptInt(userInfo, "auth", 1);
                            if (auth == 0) {
                                throw new Exception("Identifiant ou mot de passe refusé par le serveur.");
                            }
                        }
                        if (userInfo.has("status") && "Expired".equalsIgnoreCase(getOptString(userInfo, "status", ""))) {
                            throw new Exception("Abonnement IPTV expiré auprès du fournisseur.");
                        }
                    }

                    String expDate = "Illimité";
                    if (userInfo != null && userInfo.has("exp_date")) {
                        String exp = getOptString(userInfo, "exp_date", "");
                        if (!"null".equalsIgnoreCase(exp) && !"0".equals(exp) && !exp.isEmpty()) {
                            try {
                                long sec = Long.parseLong(exp);
                                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE);
                                expDate = sdf.format(new java.util.Date(sec * 1000));
                            } catch (Exception ignored) {
                                // ignoré volontairement : date d'expiration facultative non numérique
                            }
                        }
                    }

                    // Save verified playlist info while preserving multi-account identity
                    String playlistId = (targetPl != null && targetPl.id != null && !targetPl.id.isEmpty())
                            ? targetPl.id : "active_xtream";
                    String idPrefix = PlaylistManager.idPrefixFor(playlistId);

                    KeoDatabase.PlaylistItem pl = new KeoDatabase.PlaylistItem();
                    pl.id = playlistId;
                    pl.name = (targetPl != null && targetPl.name != null && !targetPl.name.isEmpty())
                            ? targetPl.name : "Abonnement Xtream";
                    pl.type = "xtream";
                    pl.serverUrl = server;
                    pl.username = cleanUser;
                    pl.password = cleanPass;
                    pl.expDate = expDate;
                    pl.lastSyncAt = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE).format(new java.util.Date());
                    pl.epgUrl = targetPl != null ? targetPl.epgUrl : "";
                    pl.colorHex = (targetPl != null && targetPl.colorHex != null && !targetPl.colorHex.isEmpty())
                            ? targetPl.colorHex : PlaylistManager.PALETTE[0];
                    pl.enabled = targetPl == null || targetPl.enabled;
                    pl.sortOrder = targetPl != null ? targetPl.sortOrder : 0;
                    db.savePlaylist(pl);

                    // 2. Fetch Live Categories
                    postProgress(callback, "Téléchargement des bouquets TV...");
                    String catUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_live_categories";
                    String catJson = fetchUrl(catUrl);

                    List<JsonObject> catObjects = parseJsonList(catJson);
                    List<KeoDatabase.CategoryItem> liveCategories = new ArrayList<>();
                    int order = 1;

                    for (JsonObject obj : catObjects) {
                        String catId = getOptString(obj, "category_id", null);
                        String catName = getOptString(obj, "category_name", "Bouquet");
                        if (catId == null || catId.isEmpty()) continue;

                        boolean isAdult = isAdultCategory(catName);
                        KeoDatabase.CategoryItem c = new KeoDatabase.CategoryItem(
                                idPrefix + "grp_live_" + catId,
                                catName,
                                "live",
                                0,
                                order++
                        );
                        c.isAdult = isAdult;
                        c.playlistId = playlistId;
                        liveCategories.add(c);
                    }
                    db.bulkInsertCategories(liveCategories, "live", playlistId);

                    // 3. Fetch Live Streams
                    postProgress(callback, "Téléchargement des chaînes TV en direct...");
                    String streamsUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_live_streams";
                    String streamsJson = fetchUrl(streamsUrl);

                    List<JsonObject> streamObjects = parseJsonList(streamsJson);
                    List<KeoDatabase.ChannelItem> liveChannels = new ArrayList<>();

                    for (JsonObject obj : streamObjects) {
                        String name = getOptString(obj, "name", "").trim();
                        String streamId = getOptString(obj, "stream_id", "");
                        String catId = getOptString(obj, "category_id", "");
                        int num = getOptInt(obj, "num", liveChannels.size() + 1);
                        String logo = getOptString(obj, "stream_icon", "");
                        if (logo.isEmpty()) logo = getOptString(obj, "logo", "");
                        int tvArchive = getOptInt(obj, "tv_archive", 0);
                        int tvArchiveDuration = getOptInt(obj, "tv_archive_duration", 0);
                        String epgChannelId = getOptString(obj, "epg_channel_id", "");

                        if (streamId.isEmpty() || isSeparatorChannel(name)) {
                            continue;
                        }

                        String streamUrlFinal = server + "/live/" + encUser + "/" + encPass + "/" + streamId + ".m3u8";

                        KeoDatabase.ChannelItem ch = new KeoDatabase.ChannelItem();
                        ch.id = idPrefix + "xtream_live_" + streamId;
                        ch.name = name;
                        ch.num = num;
                        ch.groupId = idPrefix + "grp_live_" + catId;
                        ch.groupName = "Bouquet " + catId;
                        ch.streamUrl = streamUrlFinal;
                        ch.streamType = "live";
                        ch.logo = logo;
                        ch.isFav = false;
                        ch.resolution = detectResolution(name);
                        ch.isSeparator = false;
                        ch.streamId = streamId;
                        ch.tvArchive = tvArchive;
                        ch.tvArchiveDuration = tvArchiveDuration;
                        ch.epgChannelId = epgChannelId;
                        ch.playlistId = playlistId;

                        liveChannels.add(ch);
                    }
                    db.bulkInsertChannels(liveChannels, "live", playlistId);

                    final StringBuilder syncWarnings = new StringBuilder();

                    // 4. Fetch VOD Categories & Streams (Films)
                    int vodCount = 0;
                    try {
                        postProgress(callback, "Téléchargement des catégories Films (VOD)...");
                        String vodCatUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_vod_categories";
                        String vodCatJson = fetchUrl(vodCatUrl);
                        List<JsonObject> vodCatObjects = parseJsonList(vodCatJson);
                        List<KeoDatabase.CategoryItem> vodCategories = new ArrayList<>();
                        int vodOrder = 1;
                        for (JsonObject obj : vodCatObjects) {
                            String catId = getOptString(obj, "category_id", null);
                            String catName = getOptString(obj, "category_name", "Films");
                            if (catId == null || catId.isEmpty()) continue;
                            KeoDatabase.CategoryItem c = new KeoDatabase.CategoryItem(
                                    idPrefix + "grp_vod_" + catId,
                                    catName,
                                    "vod",
                                    0,
                                    vodOrder++
                            );
                            c.isAdult = isAdultCategory(catName);
                            c.playlistId = playlistId;
                            vodCategories.add(c);
                        }
                        postProgress(callback, "Téléchargement du catalogue Films (VOD)...");
                        String vodStreamsUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_vod_streams";
                        String vodStreamsJson = fetchUrl(vodStreamsUrl, CATALOG_READ_TIMEOUT_MS);
                        List<JsonObject> vodStreamObjects = parseJsonList(vodStreamsJson);
                        List<KeoDatabase.ChannelItem> vodMovies = new ArrayList<>();

                        for (JsonObject obj : vodStreamObjects) {
                            String name = getOptString(obj, "name", "").trim();
                            String streamId = getOptString(obj, "stream_id", "");
                            String catId = getOptString(obj, "category_id", "");
                            int num = getOptInt(obj, "num", vodMovies.size() + 1);
                            String logo = getOptString(obj, "stream_icon", "");
                            if (logo.isEmpty()) logo = getOptString(obj, "cover", "");
                            if (logo.isEmpty()) logo = getOptString(obj, "movie_image", "");
                            String ext = getOptString(obj, "container_extension", "mp4");
                            if (ext.isEmpty()) ext = "mp4";

                            if (streamId.isEmpty() || isSeparatorChannel(name)) continue;

                            String streamUrlFinal = server + "/movie/" + encUser + "/" + encPass + "/" + streamId + "." + ext;

                            KeoDatabase.ChannelItem ch = new KeoDatabase.ChannelItem();
                            ch.id = idPrefix + "xtream_vod_" + streamId;
                            ch.name = name;
                            ch.num = num;
                            ch.groupId = idPrefix + "grp_vod_" + catId;
                            ch.groupName = "Films " + catId;
                            ch.streamUrl = streamUrlFinal;
                            ch.streamType = "vod";
                            ch.logo = logo;
                            ch.isFav = false;
                            ch.resolution = detectResolution(name);
                            ch.isSeparator = false;
                            ch.streamId = streamId;
                            ch.playlistId = playlistId;

                            String cast = getOptString(obj, "cast", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "actors", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "starring", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "stars", "");
                            if (cast.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                JsonObject info = obj.getAsJsonObject("info");
                                cast = getOptString(info, "cast", "");
                                if (cast.isEmpty()) cast = getOptString(info, "actors", "");
                                if (cast.isEmpty()) cast = getOptString(info, "starring", "");
                            }

                            String director = getOptString(obj, "director", "");
                            if (director.isEmpty()) director = getOptString(obj, "directors", "");
                            if (director.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                director = getOptString(obj.getAsJsonObject("info"), "director", "");
                            }

                            String plot = getOptString(obj, "plot", "");
                            if (plot.isEmpty()) plot = getOptString(obj, "description", "");
                            if (plot.isEmpty()) plot = getOptString(obj, "summary", "");
                            if (plot.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                JsonObject info = obj.getAsJsonObject("info");
                                plot = getOptString(info, "plot", "");
                                if (plot.isEmpty()) plot = getOptString(info, "description", "");
                            }

                            String genre = getOptString(obj, "genre", "");
                            if (genre.isEmpty()) genre = getOptString(obj, "genres", "");
                            String releaseDate = getOptString(obj, "release_date", "");
                            if (releaseDate.isEmpty()) releaseDate = getOptString(obj, "releasedate", "");
                            if (releaseDate.isEmpty()) releaseDate = getOptString(obj, "year", "");
                            String rating = getOptString(obj, "rating", "");
                            if (rating.isEmpty() && obj.has("rating_5based")) rating = getOptString(obj, "rating_5based", "");

                            ch.cast = cast;
                            ch.director = director;
                            ch.plot = plot;
                            ch.genre = genre;
                            ch.releaseDate = releaseDate;
                            ch.rating = rating;

                            vodMovies.add(ch);
                        }
                        if (vodMovies.isEmpty()) {
                            throw new Exception("le serveur n'a renvoyé aucun film");
                        }
                        db.bulkInsertCategories(vodCategories, "vod", playlistId);
                        db.bulkInsertChannels(vodMovies, "vod", playlistId);
                        vodCount = vodMovies.size();
                    } catch (Throwable t) {
                        LogSafe.e(TAG, "Erreur téléchargement VOD (Films)", t);
                        syncWarnings.append("Films non mis à jour : ").append(describeSyncError(t)).append("\n");
                    }

                    // 5. Fetch Series Categories & Series
                    int seriesCount = 0;
                    try {
                        postProgress(callback, "Téléchargement des Séries...");
                        String seriesCatUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_series_categories";
                        String seriesCatJson = fetchUrl(seriesCatUrl);
                        List<JsonObject> seriesCatObjects = parseJsonList(seriesCatJson);
                        List<KeoDatabase.CategoryItem> seriesCategories = new ArrayList<>();
                        int seriesOrder = 1;
                        for (JsonObject obj : seriesCatObjects) {
                            String catId = getOptString(obj, "category_id", null);
                            String catName = getOptString(obj, "category_name", "Séries");
                            if (catId == null || catId.isEmpty()) continue;
                            KeoDatabase.CategoryItem c = new KeoDatabase.CategoryItem(
                                    idPrefix + "grp_series_" + catId,
                                    catName,
                                    "series",
                                    0,
                                    seriesOrder++
                            );
                            c.isAdult = isAdultCategory(catName);
                            c.playlistId = playlistId;
                            seriesCategories.add(c);
                        }
                        String seriesStreamsUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_series";
                        String seriesStreamsJson = fetchUrl(seriesStreamsUrl, CATALOG_READ_TIMEOUT_MS);
                        List<JsonObject> seriesStreamObjects = parseJsonList(seriesStreamsJson);
                        List<KeoDatabase.ChannelItem> seriesList = new ArrayList<>();

                        for (JsonObject obj : seriesStreamObjects) {
                            String name = getOptString(obj, "name", "").trim();
                            String seriesId = getOptString(obj, "series_id", "");
                            String catId = getOptString(obj, "category_id", "");
                            int num = getOptInt(obj, "num", seriesList.size() + 1);
                            String logo = getOptString(obj, "cover", "");
                            if (logo.isEmpty()) logo = getOptString(obj, "stream_icon", "");
                            if (logo.isEmpty()) logo = getOptString(obj, "series_image", "");

                            if (seriesId.isEmpty() || isSeparatorChannel(name)) continue;

                            KeoDatabase.ChannelItem ch = new KeoDatabase.ChannelItem();
                            ch.id = idPrefix + "xtream_series_" + seriesId;
                            ch.name = name;
                            ch.num = num;
                            ch.groupId = idPrefix + "grp_series_" + catId;
                            ch.groupName = "Série " + catId;
                            ch.streamUrl = ""; // series episode resolver
                            ch.streamType = "series";
                            ch.logo = logo;
                            ch.isFav = false;
                            ch.resolution = "HD";
                            ch.isSeparator = false;
                            ch.streamId = seriesId;
                            ch.playlistId = playlistId;

                            String cast = getOptString(obj, "cast", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "actors", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "starring", "");
                            if (cast.isEmpty()) cast = getOptString(obj, "stars", "");
                            if (cast.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                JsonObject info = obj.getAsJsonObject("info");
                                cast = getOptString(info, "cast", "");
                                if (cast.isEmpty()) cast = getOptString(info, "actors", "");
                            }

                            String director = getOptString(obj, "director", "");
                            if (director.isEmpty()) director = getOptString(obj, "directors", "");
                            if (director.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                director = getOptString(obj.getAsJsonObject("info"), "director", "");
                            }

                            String plot = getOptString(obj, "plot", "");
                            if (plot.isEmpty()) plot = getOptString(obj, "description", "");
                            if (plot.isEmpty()) plot = getOptString(obj, "summary", "");
                            if (plot.isEmpty() && obj.has("info") && obj.get("info").isJsonObject()) {
                                JsonObject info = obj.getAsJsonObject("info");
                                plot = getOptString(info, "plot", "");
                                if (plot.isEmpty()) plot = getOptString(info, "description", "");
                            }

                            String genre = getOptString(obj, "genre", "");
                            if (genre.isEmpty()) genre = getOptString(obj, "genres", "");
                            String releaseDate = getOptString(obj, "releaseDate", "");
                            if (releaseDate.isEmpty()) releaseDate = getOptString(obj, "year", "");
                            String rating = getOptString(obj, "rating", "");
                            if (rating.isEmpty() && obj.has("rating_5based")) rating = getOptString(obj, "rating_5based", "");

                            ch.cast = cast;
                            ch.director = director;
                            ch.plot = plot;
                            ch.genre = genre;
                            ch.releaseDate = releaseDate;
                            ch.rating = rating;

                            seriesList.add(ch);
                        }
                        if (seriesList.isEmpty()) {
                            throw new Exception("le serveur n'a renvoyé aucune série");
                        }
                        db.bulkInsertCategories(seriesCategories, "series", playlistId);
                        db.bulkInsertChannels(seriesList, "series", playlistId);
                        seriesCount = seriesList.size();
                    } catch (Throwable t) {
                        LogSafe.e(TAG, "Erreur téléchargement Séries", t);
                        syncWarnings.append("Séries non mises à jour : ").append(describeSyncError(t)).append("\n");
                    }

                    db.updateCategoryCounts();

                    final int finalLiveCount = liveChannels.size();
                    final int finalVodCount = vodCount;
                    final int finalSeriesCount = seriesCount;
                    final String finalWarnings = syncWarnings.toString().trim();

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!finalWarnings.isEmpty()) callback.onWarning(finalWarnings);
                            callback.onSuccess(finalLiveCount, finalVodCount, finalSeriesCount);
                        }
                    });

                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            String rawErr = e.getMessage() != null ? e.getMessage() : e.toString();
                            String err = LogSafe.redact(rawErr);
                            if (TlsTrust.isCertificateProblem(e)) {
                                String certHost = TlsTrust.hostOf(serverUrl);
                                if (certHost != null) err = TLS_ERROR_PREFIX + certHost + "::" + err;
                            }
                            callback.onError(err);
                        }
                    });
                }
            }
        });
    }

    public void fetchSeriesInfo(final String serverUrl, final String username, final String password,
                                final String seriesId, final SeriesInfoCallback callback) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String server = serverUrl.trim().replaceAll("/+$", "");
                    if (!server.startsWith("http://") && !server.startsWith("https://")) {
                        server = "http://" + server;
                    }
                    String encUser = URLEncoder.encode(username.trim(), "UTF-8");
                    String encPass = URLEncoder.encode(password.trim(), "UTF-8");
                    String url = server + "/player_api.php?username=" + encUser + "&password=" + encPass
                            + "&action=get_series_info&series_id=" + seriesId;

                    String json = fetchUrl(url);
                    JsonElement el = JsonParser.parseString(json.trim());
                    if (!el.isJsonObject()) {
                        throw new Exception("Réponse serveur invalide");
                    }
                    final JsonObject root = el.getAsJsonObject();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(root);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError(e.getMessage() != null ? LogSafe.redact(e.getMessage()) : e.getClass().getSimpleName());
                        }
                    });
                }
            }
        });
    }

    public void fetchVodInfo(final String serverUrl, final String username, final String password,
                             final String vodId, final VodInfoCallback callback) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String server = serverUrl.trim().replaceAll("/+$", "");
                    if (!server.startsWith("http://") && !server.startsWith("https://")) {
                        server = "http://" + server;
                    }
                    String encUser = URLEncoder.encode(username.trim(), "UTF-8");
                    String encPass = URLEncoder.encode(password.trim(), "UTF-8");
                    String cleanId = vodId != null ? vodId.replaceFirst("^.*xtream_vod_", "") : "";
                    String url = server + "/player_api.php?username=" + encUser + "&password=" + encPass
                            + "&action=get_vod_info&vod_id=" + cleanId;

                    String json = fetchUrl(url);
                    JsonElement el = JsonParser.parseString(json.trim());
                    if (!el.isJsonObject()) {
                        throw new Exception("Réponse serveur invalide");
                    }
                    final JsonObject root = el.getAsJsonObject();
                    final JsonObject info = root.has("info") && root.get("info").isJsonObject()
                            ? root.getAsJsonObject("info") : new JsonObject();
                    final JsonObject movieData = root.has("movie_data") && root.get("movie_data").isJsonObject()
                            ? root.getAsJsonObject("movie_data") : new JsonObject();

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(info, movieData);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError(e.getMessage() != null ? LogSafe.redact(e.getMessage()) : e.getClass().getSimpleName());
                        }
                    });
                }
            }
        });
    }

    private static String describeSyncError(Throwable t) {
        if (t instanceof java.net.SocketTimeoutException) return "le serveur a mis trop de temps à répondre";
        if (t instanceof OutOfMemoryError) return "mémoire insuffisante sur cet appareil";
        String m = t.getMessage();
        return (m != null && !m.isEmpty()) ? LogSafe.redact(m) : t.getClass().getSimpleName();
    }

    private void postProgress(final SyncCallback callback, final String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onProgress(message);
            }
        });
    }

    public static List<JsonObject> parseJsonList(String jsonStr) {
        List<JsonObject> list = new ArrayList<>();
        if (jsonStr == null || jsonStr.trim().isEmpty()) return list;

        try {
            JsonElement el = JsonParser.parseString(jsonStr.trim());
            if (el.isJsonArray()) {
                for (JsonElement item : el.getAsJsonArray()) {
                    if (item.isJsonObject()) list.add(item.getAsJsonObject());
                }
            } else if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                    if (entry.getValue().isJsonObject()) {
                        list.add(entry.getValue().getAsJsonObject());
                    }
                }
            }
        } catch (Throwable t) {
            LogSafe.w(TAG, "Erreur parsing JSON list", t);
        }

        return list;
    }

    public static String fetchTmdbUrl(String urlStr) throws Exception {
        Exception lastEx = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                URL url = new URL(urlStr);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept-Encoding", "gzip");
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("Connection", "keep-alive");
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(4500);

                int code = conn.getResponseCode();
                if (code != 200) {
                    conn.disconnect();
                    throw new Exception("TMDB HTTP " + code);
                }

                InputStream in = conn.getInputStream();
                if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                    in = new GZIPInputStream(in);
                }

                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 16384);
                StringBuilder sb = new StringBuilder(32768);
                char[] buf = new char[8192];
                int read;
                while ((read = reader.read(buf, 0, buf.length)) != -1) {
                    sb.append(buf, 0, read);
                }
                reader.close();
                return sb.toString();
            } catch (Exception e) {
                lastEx = e;
            }
        }
        throw lastEx != null ? lastEx : new Exception("TMDB network error");
    }

    public static String fetchUrl(String urlStr) throws Exception {
        return fetchUrl(urlStr, 12000);
    }

    public static String fetchUrl(String urlStr, int readTimeoutMs) throws Exception {
        String currentUrl = urlStr;
        int redirects = 0;

        while (redirects < 6) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            TlsTrust.configureConnection(conn, currentUrl);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(readTimeoutMs);

            int code = conn.getResponseCode();

            if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null && !loc.isEmpty()) {
                    currentUrl = loc.startsWith("http") ? loc : new URL(url, loc).toString();
                    redirects++;
                    continue;
                }
            }

            if (code == 401 || code == 403) {
                conn.disconnect();
                throw new Exception("Accès refusé (HTTP " + code + ") : Identifiant ou mot de passe invalide");
            }

            if (code != 200) {
                conn.disconnect();
                throw new Exception("Erreur serveur HTTP " + code);
            }

            InputStream in = conn.getInputStream();
            if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                in = new GZIPInputStream(in);
            }

            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 16384);
            StringBuilder sb = new StringBuilder(65536);
            char[] buf = new char[8192];
            int read;
            while ((read = reader.read(buf, 0, buf.length)) != -1) {
                sb.append(buf, 0, read);
            }
            reader.close();
            conn.disconnect();
            return sb.toString();
        }

        throw new Exception("Trop de redirections réseau (" + redirects + ")");
    }

    public static String getOptString(JsonObject obj, String key, String defVal) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return defVal;
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return obj.get(key).toString().replace("\"", "");
        }
    }

    public static int getOptInt(JsonObject obj, String key, int defVal) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return defVal;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception e) {
            try {
                return Integer.parseInt(obj.get(key).getAsString());
            } catch (Exception ignored) {
                return defVal;
            }
        }
    }

    public static boolean isSeparatorChannel(String name) {
        if (name == null || name.trim().isEmpty()) return true;
        String trimmed = name.trim();
        if (trimmed.startsWith("---") || trimmed.startsWith("===") || trimmed.startsWith("***")) return true;
        if (trimmed.startsWith("▼") || trimmed.startsWith("▲") || trimmed.startsWith("▶") || trimmed.startsWith("◀")) return true;
        if (trimmed.endsWith("---") || trimmed.endsWith("===") || trimmed.endsWith("***")) return true;
        if (trimmed.endsWith("▼") || trimmed.endsWith("▲")) return true;
        return false;
    }

    public static String hashPassword(String str) {
        if (str == null) return "";
        int hash = 0;
        for (int i = 0; i < str.length(); i++) {
            int ch = str.charAt(i);
            hash = (hash << 5) - hash + ch;
        }
        long abs = Math.abs((long) hash);
        return "h_" + Long.toString(abs, 36) + "_" + str.length();
    }

    public static boolean isAdultCategory(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("xxx") || lower.contains("adult") || lower.contains("18+")
                || lower.contains("pour adulte") || lower.contains("charme") || lower.contains("for adult");
    }

    public static String detectResolution(String name) {
        if (name == null) return "HD";
        String upper = name.toUpperCase();
        if (upper.contains("4K") || upper.contains("UHD")) return "4K";
        if (upper.contains("FHD") || upper.contains("1080")) return "FHD";
        if (upper.contains("HD") || upper.contains("720")) return "HD";
        if (upper.contains("SD") || upper.contains("576")) return "SD";
        return "HD";
    }

    public static class EpgProgram {
        public String id;
        public String title;
        public String desc;
        public String start; // e.g. "2026-11-01 20:50:00"
        public String stop;  // e.g. "2026-11-01 22:45:00"
        public long startTimestamp;
        public long stopTimestamp;
        public long startMs;
        public long stopMs;
        public int durationMinutes;
        public boolean hasArchive = false;

        public String getFormattedTime() {
            try {
                if (start != null && start.length() >= 16) {
                    String timeStart = start.substring(11, 16);
                    if (stop != null && stop.length() >= 16) {
                        return timeStart + " - " + stop.substring(11, 16);
                    }
                    return timeStart;
                }
            } catch (Exception ignored) {
                // ignoré volontairement : format horaire EPG facultatif invalide
            }
            return "";
        }

        public String getFormattedDayLabel() {
            boolean isEn = Locale.getDefault().getLanguage().startsWith("en");
            try {
                long timeToCheck = startMs > 0 ? startMs : (startTimestamp > 0 ? startTimestamp * 1000L : 0);
                if (timeToCheck == 0 && start != null && start.length() >= 10) {
                    SimpleDateFormat pSdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    Date d = pSdf.parse(start.substring(0, 10));
                    if (d != null) timeToCheck = d.getTime();
                }
                if (timeToCheck > 0) {
                    Calendar calProg = Calendar.getInstance();
                    calProg.setTimeInMillis(timeToCheck);

                    Calendar calNow = Calendar.getInstance();

                    boolean sameYear = calProg.get(Calendar.YEAR) == calNow.get(Calendar.YEAR);
                    int dayDiff = calNow.get(Calendar.DAY_OF_YEAR) - calProg.get(Calendar.DAY_OF_YEAR);

                    if (sameYear && dayDiff == 0) {
                        return isEn ? "Today" : "Aujourd'hui";
                    } else if (sameYear && dayDiff == 1) {
                        return isEn ? "Yesterday" : "Hier";
                    } else {
                        SimpleDateFormat dayFmt = isEn
                                ? new SimpleDateFormat("EEE, MMM d", Locale.ENGLISH)
                                : new SimpleDateFormat("EEEE d MMM", Locale.FRENCH);
                        String s = dayFmt.format(new Date(timeToCheck));
                        if (s != null && !s.isEmpty()) {
                            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
                        }
                        return s;
                    }
                }
            } catch (Exception ignored) {
                // ignoré volontairement : libellé de jour EPG facultatif invalide
            }
            return isEn ? "Catchup" : "Replay";
        }

        public String getFormattedTimeWithDuration() {
            String time = getFormattedTime();
            int dur = durationMinutes;
            if (dur <= 0 && stopMs > startMs) {
                dur = (int) ((stopMs - startMs) / 60000L);
            }
            if (dur > 0) {
                int hours = dur / 60;
                int mins = dur % 60;
                String durStr = hours > 0 ? (hours + "h" + (mins > 0 ? (mins < 10 ? "0" + mins : "" + mins) : "")) : (mins + " min");
                if (time == null || time.isEmpty()) return durStr;
                return time + " (" + durStr + ")";
            }
            return time != null ? time : "";
        }
    }

    public interface EpgCallback {
        void onSuccess(List<EpgProgram> programs, EpgProgram current, EpgProgram next);
        void onError(String error);
    }

    public interface CatchupCallback {
        void onSuccess(List<EpgProgram> pastPrograms);
        void onError(String error);
    }

    public static String decodeBase64IfEncoded(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        String trimmed = text.trim();
        try {
            if (!trimmed.contains(" ") && trimmed.length() % 4 == 0) {
                byte[] decoded = Base64.decode(trimmed, Base64.DEFAULT);
                String utf8 = new String(decoded, StandardCharsets.UTF_8);
                if (utf8.length() > 0 && !utf8.contains("\uFFFD")) {
                    return utf8;
                }
            }
        } catch (Exception ignored) {
            // ignoré volontairement : texte non encodé en Base64, retour brut
        }
        return text;
    }

    private static List<EpgProgram> parseEpgListingsFromJson(String jsonStr, SimpleDateFormat sdf) {
        List<EpgProgram> list = new ArrayList<>();
        if (jsonStr == null || jsonStr.trim().isEmpty()) return list;
        try {
            JsonElement rootEl = JsonParser.parseString(jsonStr.trim());
            JsonArray arr = null;
            if (rootEl.isJsonObject()) {
                JsonObject rootObj = rootEl.getAsJsonObject();
                if (rootObj.has("epg_listings")) {
                    JsonElement epgEl = rootObj.get("epg_listings");
                    if (epgEl != null && epgEl.isJsonArray()) {
                        arr = epgEl.getAsJsonArray();
                    } else if (epgEl != null && epgEl.isJsonObject()) {
                        arr = new JsonArray();
                        for (Map.Entry<String, JsonElement> entry : epgEl.getAsJsonObject().entrySet()) {
                            if (entry.getValue() != null && entry.getValue().isJsonObject()) {
                                arr.add(entry.getValue());
                            }
                        }
                    }
                }
            } else if (rootEl.isJsonArray()) {
                arr = rootEl.getAsJsonArray();
            }

            if (arr != null) {
                for (JsonElement el : arr) {
                    if (el == null || !el.isJsonObject()) continue;
                    EpgProgram p = parseProgramFromJson(el.getAsJsonObject(), sdf);
                    if (p != null) {
                        list.add(p);
                    }
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/XtreamClient", "Échec du parsing JSON EPG", e);
        }
        return list;
    }

    public static void fetchFullChannelTimeline(final String serverUrl, final String username, final String password, final String streamId, final boolean hasArchive, final EpgCallback callback) {
        if (streamId == null || streamId.isEmpty() || serverUrl == null) {
            if (callback != null) callback.onError("Paramètres EPG manquants");
            return;
        }

        TIMELINE_EXECUTOR.execute(() -> {
            try {
                String encUser = URLEncoder.encode(username != null ? username : "", "UTF-8");
                String encPass = URLEncoder.encode(password != null ? password : "", "UTF-8");
                String server = serverUrl.replaceAll("/+$", "");
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                long nowMs = System.currentTimeMillis();
                long nowSec = nowMs / 1000L;

                Map<String, EpgProgram> merged = new java.util.LinkedHashMap<>();

                // 1. Fetch archives/past EPG table (all Xtream panels supporting catchup provide get_simple_data_table)
                try {
                    String catchupUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_simple_data_table&stream_id=" + streamId;
                    String jsonStr = fetchUrl(catchupUrl);
                    List<EpgProgram> pastList = parseEpgListingsFromJson(jsonStr, sdf);
                    for (EpgProgram p : pastList) {
                        p.hasArchive = true;
                        String key = p.startTimestamp > 0 ? String.valueOf(p.startTimestamp) : p.title + "_" + p.start;
                        merged.put(key, p);
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/XtreamClient", "Échec récupération EPG historique (get_simple_data_table)", e);
                }

                // 2. Fallback: If no past programs from get_simple_data_table, try full get_epg
                if (merged.isEmpty()) {
                    try {
                        String epgUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_epg&stream_id=" + streamId;
                        String jsonStr = fetchUrl(epgUrl);
                        List<EpgProgram> fullList = parseEpgListingsFromJson(jsonStr, sdf);
                        for (EpgProgram p : fullList) {
                            if (p.stopTimestamp > 0 && p.stopTimestamp < nowSec && hasArchive) {
                                p.hasArchive = true;
                            }
                            String key = p.startTimestamp > 0 ? String.valueOf(p.startTimestamp) : p.title + "_" + p.start;
                            merged.put(key, p);
                        }
                    } catch (Exception e) {
                        LogSafe.w("KeoTV/XtreamClient", "Échec récupération EPG complet (get_epg)", e);
                    }
                }

                // 3. Fetch short EPG for current and future listings
                try {
                    String shortUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_short_epg&stream_id=" + streamId + "&limit=20";
                    String jsonStr = fetchUrl(shortUrl);
                    List<EpgProgram> shortList = parseEpgListingsFromJson(jsonStr, sdf);
                    for (EpgProgram p : shortList) {
                        String key = p.startTimestamp > 0 ? String.valueOf(p.startTimestamp) : p.title + "_" + p.start;
                        if (!merged.containsKey(key)) {
                            merged.put(key, p);
                        }
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/XtreamClient", "Échec récupération EPG court (get_short_epg)", e);
                }

                // 4. If channel has catchup/archive enabled, ensure past programs exist even if provider EPG lacks descriptions
                if (hasArchive) {
                    boolean hasPast = false;
                    for (EpgProgram p : merged.values()) {
                        if (p.stopTimestamp > 0 && p.stopTimestamp < nowSec) {
                            hasPast = true;
                            p.hasArchive = true;
                        }
                    }
                    if (!hasPast) {
                        // Generate 8 hourly replay blocks for the last 8 hours so user can always rewind!
                        long curProgStart = nowSec - (nowSec % 3600);
                        SimpleDateFormat sdfSlot = new SimpleDateFormat("HH:mm", Locale.getDefault());
                        SimpleDateFormat sdfDay = new SimpleDateFormat("EEE dd/MM", Locale.FRENCH);
                        SimpleDateFormat sdfFull = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                        for (int h = 1; h <= 8; h++) {
                            long slotStart = curProgStart - (h * 3600L);
                            long slotEnd = slotStart + 3600L;
                            EpgProgram sp = new EpgProgram();
                            sp.id = "catchup_" + streamId + "_" + slotStart;
                            sp.startTimestamp = slotStart;
                            sp.stopTimestamp = slotEnd;
                            sp.startMs = slotStart * 1000L;
                            sp.stopMs = slotEnd * 1000L;
                            sp.durationMinutes = 60;
                            sp.hasArchive = true;
                            Date dStart = new Date(sp.startMs);
                            Date dEnd = new Date(sp.stopMs);
                            String timeStr = sdfSlot.format(dStart) + " - " + sdfSlot.format(dEnd);
                            String dayStr = sdfDay.format(dStart);
                            sp.title = "Replay (" + dayStr + " " + timeStr + ")";
                            sp.desc = "Session de rediffusion (" + timeStr + ")";
                            sp.start = sdfFull.format(dStart);
                            sp.stop = sdfFull.format(dEnd);
                            merged.put(String.valueOf(sp.startTimestamp), sp);
                        }
                    }
                }

                List<EpgProgram> list = new ArrayList<>(merged.values());
                java.util.Collections.sort(list, (a, b) -> Long.compare(a.startTimestamp, b.startTimestamp));

                EpgProgram current = null;
                EpgProgram next = null;
                long closestDiff = Long.MAX_VALUE;

                for (int i = 0; i < list.size(); i++) {
                    EpgProgram p = list.get(i);
                    if (nowSec >= p.startTimestamp && nowSec <= p.stopTimestamp) {
                        current = p;
                        if (i + 1 < list.size()) next = list.get(i + 1);
                        break;
                    }
                    long diff = Math.abs(nowSec - p.startTimestamp);
                    if (diff < closestDiff) {
                        closestDiff = diff;
                        current = p;
                        if (i + 1 < list.size()) next = list.get(i + 1);
                    }
                }

                final List<EpgProgram> finalList = list;
                final EpgProgram finalCurrent = current;
                final EpgProgram finalNext = next;

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(finalList, finalCurrent, finalNext);
                });
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onError(LogSafe.redact(e.getMessage()));
                });
            }
        });
    }

    private static EpgProgram parseProgramFromJson(JsonObject obj, SimpleDateFormat sdf) {
        try {
            EpgProgram p = new EpgProgram();
            p.id = getOptString(obj, "id", "");
            p.title = decodeBase64IfEncoded(getOptString(obj, "title", "Programme TV"));
            p.desc = decodeBase64IfEncoded(getOptString(obj, "description", ""));
            p.start = getOptString(obj, "start", "");
            p.stop = obj.has("end") ? getOptString(obj, "end", "") : getOptString(obj, "stop", "");

            if (obj.has("has_archive") && !obj.get("has_archive").isJsonNull()) {
                p.hasArchive = getOptInt(obj, "has_archive", 0) == 1;
            }

            if (obj.has("start_timestamp") && !obj.get("start_timestamp").isJsonNull()) {
                try {
                    String s = obj.get("start_timestamp").getAsString().trim();
                    if (!s.isEmpty()) p.startTimestamp = Long.parseLong(s);
                } catch (Exception ignored) {
                    // ignoré volontairement : timestamp de début facultatif invalide, repli sur la date texte
                }
            }
            if (p.startTimestamp == 0 && !p.start.isEmpty()) {
                try {
                    Date d = sdf.parse(p.start);
                    if (d != null) p.startTimestamp = d.getTime() / 1000L;
                } catch (Exception e) {
                    try {
                        SimpleDateFormat sdfShort = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
                        Date d = sdfShort.parse(p.start);
                        if (d != null) p.startTimestamp = d.getTime() / 1000L;
                    } catch (Exception e2) {
                        try {
                            SimpleDateFormat sdfIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
                            Date d = sdfIso.parse(p.start);
                            if (d != null) p.startTimestamp = d.getTime() / 1000L;
                        } catch (Exception ignored) {
                            // ignoré volontairement : format de date de début non reconnu
                        }
                    }
                }
            }

            if (obj.has("stop_timestamp") && !obj.get("stop_timestamp").isJsonNull()) {
                try {
                    String s = obj.get("stop_timestamp").getAsString().trim();
                    if (!s.isEmpty()) p.stopTimestamp = Long.parseLong(s);
                } catch (Exception ignored) {
                    // ignoré volontairement : timestamp de fin facultatif invalide, repli sur la date texte
                }
            }
            if (p.stopTimestamp == 0 && !p.stop.isEmpty()) {
                try {
                    Date d = sdf.parse(p.stop);
                    if (d != null) p.stopTimestamp = d.getTime() / 1000L;
                } catch (Exception e) {
                    try {
                        SimpleDateFormat sdfShort = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
                        Date d = sdfShort.parse(p.stop);
                        if (d != null) p.stopTimestamp = d.getTime() / 1000L;
                    } catch (Exception e2) {
                        try {
                            SimpleDateFormat sdfIso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
                            Date d = sdfIso.parse(p.stop);
                            if (d != null) p.stopTimestamp = d.getTime() / 1000L;
                        } catch (Exception ignored) {
                            // ignoré volontairement : format de date de fin non reconnu
                        }
                    }
                }
            }

            if (p.startTimestamp > 100000000000L) p.startTimestamp /= 1000L;
            if (p.stopTimestamp > 100000000000L) p.stopTimestamp /= 1000L;

            if (p.stopTimestamp > p.startTimestamp) {
                p.durationMinutes = (int) ((p.stopTimestamp - p.startTimestamp) / 60);
            }
            p.startMs = p.startTimestamp * 1000L;
            p.stopMs = p.stopTimestamp * 1000L;
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    public static void fetchShortEpg(String serverUrl, String username, String password, String streamId, int limit, EpgCallback callback) {
        fetchShortEpg(null, serverUrl, username, password, streamId, limit, callback);
    }

    public static void fetchCatchupPrograms(String serverUrl, String username, String password, String streamId, int archiveDays, CatchupCallback callback) {
        fetchCatchupPrograms(null, serverUrl, username, password, streamId, archiveDays, callback);
    }

    public static void fetchShortEpg(final Context context, final String serverUrl, final String username, final String password, final String streamId, final EpgCallback callback) {
        fetchShortEpg(context, serverUrl, username, password, streamId, 12, callback);
    }

    public static void fetchShortEpg(final Context context, final String serverUrl, final String username, final String password, final String streamId, final int limit, final EpgCallback callback) {
        if (streamId == null || streamId.isEmpty() || serverUrl == null) {
            if (callback != null) callback.onError("Paramètres EPG manquants");
            return;
        }

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String encUser = URLEncoder.encode(username != null ? username : "", "UTF-8");
                String encPass = URLEncoder.encode(password != null ? password : "", "UTF-8");
                String server = serverUrl.replaceAll("/+$", "");
                int safeLimit = limit > 0 ? limit : 12;
                String epgUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_short_epg&stream_id=" + streamId + "&limit=" + safeLimit;

                String jsonStr = fetchUrl(epgUrl);
                JsonObject root = JsonParser.parseString(jsonStr).getAsJsonObject();
                List<EpgProgram> list = new ArrayList<>();
                EpgProgram current = null;
                EpgProgram next = null;
                long nowSec = System.currentTimeMillis() / 1000L;

                if (root.has("epg_listings") && root.get("epg_listings").isJsonArray()) {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                    for (JsonElement el : root.getAsJsonArray("epg_listings")) {
                        if (!el.isJsonObject()) continue;
                        JsonObject obj = el.getAsJsonObject();
                        EpgProgram p = new EpgProgram();
                        p.id = getOptString(obj, "id", "");
                        p.title = decodeBase64IfEncoded(getOptString(obj, "title", "Programme TV"));
                        p.desc = decodeBase64IfEncoded(getOptString(obj, "description", ""));
                        p.start = getOptString(obj, "start", "");
                        p.stop = getOptString(obj, "end", "");

                        try {
                            if (obj.has("start_timestamp")) {
                                p.startTimestamp = obj.get("start_timestamp").getAsLong();
                            } else if (!p.start.isEmpty()) {
                                Date d = sdf.parse(p.start);
                                if (d != null) p.startTimestamp = d.getTime() / 1000L;
                            }
                            if (obj.has("stop_timestamp")) {
                                p.stopTimestamp = obj.get("stop_timestamp").getAsLong();
                            } else if (!p.stop.isEmpty()) {
                                Date d = sdf.parse(p.stop);
                                if (d != null) p.stopTimestamp = d.getTime() / 1000L;
                            }
                            if (p.stopTimestamp > p.startTimestamp) {
                                p.durationMinutes = (int) ((p.stopTimestamp - p.startTimestamp) / 60);
                            }
                            p.startMs = p.startTimestamp * 1000L;
                            p.stopMs = p.stopTimestamp * 1000L;
                        } catch (Exception ignored) {
                            // ignoré volontairement : horodatage EPG facultatif invalide
                        }

                        list.add(p);
                        if (nowSec >= p.startTimestamp && nowSec <= p.stopTimestamp) {
                            current = p;
                        } else if (nowSec < p.startTimestamp && next == null) {
                            next = p;
                        }
                    }
                }

                if (current == null && !list.isEmpty()) {
                    current = list.get(0);
                }
                if (next == null && list.size() > 1) {
                    next = list.get(1);
                }

                final List<EpgProgram> finalList = list;
                final EpgProgram finalCurrent = current;
                final EpgProgram finalNext = next;

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(finalList, finalCurrent, finalNext);
                });
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onError(LogSafe.redact(e.getMessage()));
                });
            }
        });
    }

    static List<EpgProgram> ensureArchiveDaysCoverage(List<EpgProgram> existing, int archiveDays, long nowMs) {
        int effectiveRealDays = archiveDays > 0
                ? Math.min(archiveDays, MAX_REAL_ARCHIVE_DAYS)
                : MAX_REAL_ARCHIVE_DAYS;
        long nowSec = nowMs / 1000L;
        long cutoffSec = nowSec - (effectiveRealDays * 86400L);

        Map<Long, EpgProgram> byStart = new LinkedHashMap<>();
        SimpleDateFormat dayKeyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Set<String> coveredDays = new HashSet<>();

        if (existing != null) {
            for (EpgProgram p : existing) {
                if (p == null || p.startTimestamp <= 0 || p.stopTimestamp <= 0) continue;
                if (p.stopTimestamp > nowSec || p.stopTimestamp < cutoffSec) continue;
                p.hasArchive = true;
                byStart.put(p.startTimestamp, p);
                coveredDays.add(dayKeyFmt.format(new Date(p.startTimestamp * 1000L)));
            }
        }

        int syntheticDays;
        if (archiveDays > 0) {
            syntheticDays = Math.min(archiveDays, MAX_SYNTHETIC_ARCHIVE_DAYS);
        } else if (byStart.isEmpty()) {
            syntheticDays = 1;
        } else {
            syntheticDays = 0;
        }

        if (syntheticDays > 0) {
            boolean isEn = Locale.getDefault().getLanguage().startsWith("en");
            SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            SimpleDateFormat fullFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            long syntheticCutoffMs = nowMs - (syntheticDays * 86400_000L);

            for (int d = 0; ; d++) {
                Calendar dayCal = Calendar.getInstance();
                dayCal.setTimeInMillis(nowMs);
                dayCal.add(Calendar.DAY_OF_YEAR, -d);
                dayCal.set(Calendar.HOUR_OF_DAY, 0);
                dayCal.set(Calendar.MINUTE, 0);
                dayCal.set(Calendar.SECOND, 0);
                dayCal.set(Calendar.MILLISECOND, 0);

                long dayStartMs = dayCal.getTimeInMillis();
                if (dayStartMs + 86400_000L <= syntheticCutoffMs) {
                    break;
                }

                String dayKey = dayKeyFmt.format(dayCal.getTime());
                if (coveredDays.contains(dayKey)) continue;

                for (int h = 0; h < 24; h++) {
                    long slotStartMs = dayStartMs + (h * 3600_000L);
                    long slotEndMs = slotStartMs + 3600_000L;
                    if (slotStartMs < syntheticCutoffMs) continue;
                    if (slotEndMs > nowMs) break;
                    long startSec = slotStartMs / 1000L;
                    if (byStart.containsKey(startSec)) continue;

                    EpgProgram sp = new EpgProgram();
                    sp.id = "catchup_slot_" + dayKey + "_" + h;
                    sp.startMs = slotStartMs;
                    sp.stopMs = slotEndMs;
                    sp.startTimestamp = startSec;
                    sp.stopTimestamp = slotEndMs / 1000L;
                    sp.durationMinutes = 60;
                    sp.hasArchive = true;
                    sp.title = (isEn ? "Catchup " : "Replay ") + timeFmt.format(new Date(slotStartMs)) + " - " + timeFmt.format(new Date(slotEndMs));
                    sp.desc = isEn ? "Past broadcast archive" : "Diffusion passée en rattrapage";
                    sp.start = fullFmt.format(new Date(slotStartMs));
                    sp.stop = fullFmt.format(new Date(slotEndMs));
                    byStart.put(startSec, sp);
                }
            }
        }

        List<EpgProgram> result = new ArrayList<>(byStart.values());
        java.util.Collections.sort(result, (a, b) -> Long.compare(b.startTimestamp, a.startTimestamp));
        return result;
    }

    public static void fetchCatchupPrograms(final Context context, final String serverUrl, final String username, final String password, final String streamId, final CatchupCallback callback) {
        fetchCatchupPrograms(context, serverUrl, username, password, streamId, 0, callback);
    }

    public static void fetchCatchupPrograms(final Context context, final String serverUrl, final String username, final String password, final String streamId, final int archiveDays, final CatchupCallback callback) {
        if (streamId == null || streamId.isEmpty() || serverUrl == null) {
            if (callback != null) callback.onError("Paramètres Replay manquants");
            return;
        }

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String encUser = URLEncoder.encode(username != null ? username : "", "UTF-8");
                String encPass = URLEncoder.encode(password != null ? password : "", "UTF-8");
                String server = serverUrl.replaceAll("/+$", "");
                int effectiveRealDays = archiveDays > 0
                        ? Math.min(archiveDays, MAX_REAL_ARCHIVE_DAYS)
                        : MAX_REAL_ARCHIVE_DAYS;
                long nowMs = System.currentTimeMillis();
                long nowSec = nowMs / 1000L;
                long cutoffSec = nowSec - (effectiveRealDays * 86400L);

                Map<Long, EpgProgram> merged = new LinkedHashMap<>();
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                SimpleDateFormat dayKeyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                boolean hasExplicitArchiveDistinction = false;

                try {
                    String catchupUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_simple_data_table&stream_id=" + streamId;
                    String jsonStr = fetchUrl(catchupUrl);
                    JsonObject root = JsonParser.parseString(jsonStr).getAsJsonObject();
                    if (root.has("epg_listings") && root.get("epg_listings").isJsonArray()) {
                        List<EpgProgram> archivedOnly = new ArrayList<>();
                        List<EpgProgram> allPast = new ArrayList<>();
                        for (JsonElement el : root.getAsJsonArray("epg_listings")) {
                            if (!el.isJsonObject()) continue;
                            JsonObject obj = el.getAsJsonObject();
                            int hasArchive = obj.has("has_archive") ? getOptInt(obj, "has_archive", 1) : 1;
                            EpgProgram p = parseProgramFromJson(obj, sdf);
                            if (p != null && p.startTimestamp > 0 && p.stopTimestamp > 0
                                    && p.stopTimestamp <= nowSec && p.stopTimestamp >= cutoffSec) {
                                p.hasArchive = true;
                                allPast.add(p);
                                if (hasArchive != 0) {
                                    archivedOnly.add(p);
                                }
                            }
                        }
                        if (!archivedOnly.isEmpty() && allPast.size() > archivedOnly.size()) {
                            hasExplicitArchiveDistinction = true;
                        }
                        List<EpgProgram> chosen = archivedOnly;
                        if (archivedOnly.isEmpty()) {
                            chosen = allPast;
                        } else if (archiveDays > 1 && allPast.size() > archivedOnly.size()) {
                            long oldestArchived = Long.MAX_VALUE;
                            for (EpgProgram p : archivedOnly) {
                                if (p.startTimestamp < oldestArchived) oldestArchived = p.startTimestamp;
                            }
                            long oldestPast = Long.MAX_VALUE;
                            for (EpgProgram p : allPast) {
                                if (p.startTimestamp < oldestPast) oldestPast = p.startTimestamp;
                            }
                            if ((nowSec - oldestArchived) < 86400L && (oldestArchived - oldestPast) > 43200L) {
                                chosen = allPast;
                            }
                        }
                        for (EpgProgram p : chosen) {
                            merged.put(p.startTimestamp, p);
                        }
                    }
                } catch (Exception e) {
                    LogSafe.w(TAG, "get_simple_data_table failed", e);
                }

                // Count distinct calendar days already covered
                Set<String> coveredDays = new HashSet<>();
                for (EpgProgram p : merged.values()) {
                    coveredDays.add(dayKeyFmt.format(new Date(p.startTimestamp * 1000L)));
                }

                // Fallback / enrichment: query full get_epg when empty, or multi-day channel with <2 days, or unknown duration without explicit has_archive distinction
                boolean shouldTryFullEpg = merged.isEmpty()
                        || (archiveDays > 1 && coveredDays.size() < 2)
                        || (archiveDays <= 0 && !hasExplicitArchiveDistinction && coveredDays.size() < 2);
                if (shouldTryFullEpg) {
                    try {
                        String epgUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_epg&stream_id=" + streamId;
                        String epgJson = fetchUrl(epgUrl);
                        for (EpgProgram p : parseEpgListingsFromJson(epgJson, sdf)) {
                            if (p.startTimestamp > 0 && p.stopTimestamp > 0
                                    && p.stopTimestamp <= nowSec && p.stopTimestamp >= cutoffSec
                                    && !merged.containsKey(p.startTimestamp)) {
                                p.hasArchive = true;
                                merged.put(p.startTimestamp, p);
                            }
                        }
                    } catch (Exception e) {
                        LogSafe.w(TAG, "get_epg catchup fallback failed", e);
                    }
                }

                // Last EPG attempt: short EPG if still completely empty
                if (merged.isEmpty()) {
                    try {
                        String shortUrl = server + "/player_api.php?username=" + encUser + "&password=" + encPass + "&action=get_short_epg&stream_id=" + streamId + "&limit=40";
                        String shortJson = fetchUrl(shortUrl);
                        for (EpgProgram p : parseEpgListingsFromJson(shortJson, sdf)) {
                            if (p.startTimestamp > 0 && p.stopTimestamp > 0
                                    && p.stopTimestamp <= nowSec && p.stopTimestamp >= cutoffSec
                                    && !merged.containsKey(p.startTimestamp)) {
                                p.hasArchive = true;
                                merged.put(p.startTimestamp, p);
                            }
                        }
                    } catch (Exception e) {
                        LogSafe.w(TAG, "get_short_epg catchup fallback failed", e);
                    }
                }

                final List<EpgProgram> finalList = ensureArchiveDaysCoverage(new ArrayList<>(merged.values()), archiveDays, nowMs);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(finalList);
                });
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onError(LogSafe.redact(e.getMessage()));
                });
            }
        });
    }
}
