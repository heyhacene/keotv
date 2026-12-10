package fr.keo.tv;

import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Gestionnaire du multicompte IPTV (palette de couleurs, préfixage d'IDs par source,
 * sérialisation Cloud multi-offres et orchestration de synchronisation résiliente).
 */
public final class PlaylistManager {

    public static final String[] PALETTE = new String[]{
            "#38BDF8", // Bleu ciel
            "#34D399", // Émeraude
            "#F59E0B", // Ambre
            "#A78BFA", // Violet
            "#FB7185", // Rose corail
            "#22D3EE"  // Cyan
    };

    private static final AtomicInteger ID_SEQ = new AtomicInteger(1);

    private PlaylistManager() {}

    public static String generatePlaylistId() {
        return "pl_" + Long.toString(System.currentTimeMillis(), 36) + "_" + ID_SEQ.getAndIncrement();
    }

    /**
     * Retourne "" pour l'offre historique "active_xtream" afin de préserver à 100 % les favoris
     * et chaînes masquées existants. Retourne "pl_<id>_" pour toute nouvelle offre afin d'éviter
     * toute collision d'identifiants entre fournisseurs.
     */
    public static String idPrefixFor(String playlistId) {
        if (playlistId == null) return "";
        String trimmed = playlistId.trim();
        if (trimmed.isEmpty() || "active_xtream".equals(trimmed)) {
            return "";
        }
        String sanitized = trimmed.replaceAll("[^a-zA-Z0-9_-]", "");
        if (sanitized.isEmpty()) {
            return "";
        }
        return "pl_" + sanitized + "_";
    }

    public static String pickNextColor(List<KeoDatabase.PlaylistItem> existing) {
        if (existing == null || existing.isEmpty()) {
            return PALETTE[0];
        }
        Set<String> used = new HashSet<>();
        for (KeoDatabase.PlaylistItem p : existing) {
            if (p != null && p.colorHex != null) {
                used.add(p.colorHex.toUpperCase(Locale.ROOT));
            }
        }
        for (String c : PALETTE) {
            if (!used.contains(c.toUpperCase(Locale.ROOT))) {
                return c;
            }
        }
        return PALETTE[existing.size() % PALETTE.length];
    }

    /** Parse une couleur #RRGGBB sans dépendance Android Color (testable en JVM pure). */
    public static int parseColorSafe(String hex) {
        if (hex == null) return 0xFF38BDF8;
        String clean = hex.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        try {
            if (clean.length() == 6) {
                return (int) (0xFF000000L | Long.parseLong(clean, 16));
            }
            if (clean.length() == 8) {
                return (int) Long.parseLong(clean, 16);
            }
        } catch (Exception ignored) {
            // ignoré volontairement : couleur hexadécimale invalide, valeur par défaut utilisée
        }
        return 0xFF38BDF8;
    }

    public static int withAlpha(int argbColor, int alpha0To255) {
        int a = Math.max(0, Math.min(255, alpha0To255));
        return (a << 24) | (argbColor & 0x00FFFFFF);
    }

    public static JsonArray toJsonArray(List<KeoDatabase.PlaylistItem> playlists) {
        JsonArray arr = new JsonArray();
        if (playlists == null) return arr;
        int idx = 0;
        for (KeoDatabase.PlaylistItem pl : playlists) {
            if (pl == null) continue;
            String type = "m3u".equalsIgnoreCase(pl.type) ? "m3u" : "xtream";
            String url = "m3u".equals(type)
                    ? (pl.m3uUrl != null && !pl.m3uUrl.isEmpty() ? pl.m3uUrl : pl.serverUrl)
                    : pl.serverUrl;
            if (url == null || url.trim().isEmpty()) continue;

            JsonObject obj = new JsonObject();
            obj.addProperty("id", (pl.id != null && !pl.id.isEmpty()) ? pl.id : "active_xtream");
            obj.addProperty("name", (pl.name != null && !pl.name.isEmpty()) ? pl.name : ("m3u".equals(type) ? "Playlist M3U" : "Abonnement Xtream"));
            obj.addProperty("type", type);
            obj.addProperty("server_url", url.trim());
            obj.addProperty("m3u_url", "m3u".equals(type) ? url.trim() : (pl.m3uUrl != null ? pl.m3uUrl : ""));
            obj.addProperty("epg_url", pl.epgUrl != null ? pl.epgUrl.trim() : "");
            obj.addProperty("username", pl.username != null ? pl.username : "");
            obj.addProperty("password", pl.password != null ? pl.password : "");
            obj.addProperty("color_hex", (pl.colorHex != null && !pl.colorHex.isEmpty()) ? pl.colorHex : PALETTE[idx % PALETTE.length]);
            obj.addProperty("enabled", pl.enabled);
            obj.addProperty("status", pl.enabled ? "active" : "idle");
            obj.addProperty("sort_order", pl.sortOrder > 0 ? pl.sortOrder : idx);
            if (pl.expDate != null) obj.addProperty("exp_date", pl.expDate);
            if (pl.lastSyncAt != null) obj.addProperty("last_sync_at", pl.lastSyncAt);
            arr.add(obj);
            idx++;
        }
        return arr;
    }

    public static List<KeoDatabase.PlaylistItem> fromJsonArray(JsonArray arr) {
        List<KeoDatabase.PlaylistItem> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.size(); i++) {
            JsonElement el = arr.get(i);
            if (el == null || !el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();

            String type = optStr(obj, "type", "");
            String m3uUrl = optStr(obj, "m3u_url", "");
            String serverUrl = optStr(obj, "server_url", "");
            if (type.isEmpty()) {
                type = !m3uUrl.isEmpty() ? "m3u" : "xtream";
            }
            if ("m3u".equalsIgnoreCase(type)) {
                type = "m3u";
                if (m3uUrl.isEmpty()) m3uUrl = serverUrl;
                if (serverUrl.isEmpty()) serverUrl = m3uUrl;
            } else {
                type = "xtream";
            }
            String effectiveUrl = "m3u".equals(type) ? m3uUrl : serverUrl;
            if (effectiveUrl.trim().isEmpty()) continue;

            KeoDatabase.PlaylistItem pl = new KeoDatabase.PlaylistItem();
            pl.id = optStr(obj, "id", "");
            if (pl.id.isEmpty()) {
                pl.id = (i == 0 && "xtream".equals(type)) ? "active_xtream" : ("pl_cloud_" + i);
            }
            pl.name = optStr(obj, "name", "m3u".equals(type) ? "Playlist M3U" : "Abonnement Xtream");
            pl.type = type;
            pl.serverUrl = serverUrl.trim();
            pl.m3uUrl = m3uUrl.trim();
            pl.epgUrl = optStr(obj, "epg_url", "").trim();
            pl.username = optStr(obj, "username", "");
            pl.password = optStr(obj, "password", "");
            pl.expDate = optStr(obj, "exp_date", "");
            pl.lastSyncAt = optStr(obj, "last_sync_at", "");
            String color = optStr(obj, "color_hex", "");
            pl.colorHex = !color.isEmpty() ? color : PALETTE[list.size() % PALETTE.length];
            if (obj.has("enabled") && !obj.get("enabled").isJsonNull()) {
                pl.enabled = obj.get("enabled").getAsBoolean();
            } else {
                String st = optStr(obj, "status", "active");
                pl.enabled = !"disabled".equalsIgnoreCase(st) && !"inactive".equalsIgnoreCase(st);
            }
            pl.sortOrder = optInt(obj, "sort_order", list.size());
            list.add(pl);
        }
        return list;
    }

    private static String optStr(JsonObject obj, String key, String defVal) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return defVal;
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return defVal;
        }
    }

    private static int optInt(JsonObject obj, String key, int defVal) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return defVal;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception e) {
            return defVal;
        }
    }

    public interface MultiSyncCallback {
        void onProgress(String message);
        void onAllComplete(int totalLive, int totalVod, int totalSeries, int succeededCount, List<String> errors, String firstTlsError);
    }

    /**
     * Synchronise séquentiellement toutes les offres activées.
     * Si une offre échoue, les autres continuent d'être synchronisées.
     */
    public static void syncAllEnabled(final List<KeoDatabase.PlaylistItem> enabledPlaylists,
                                      final XtreamClient xtreamClient,
                                      final KeoDatabase db,
                                      final MultiSyncCallback callback) {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        if (enabledPlaylists == null || enabledPlaylists.isEmpty()) {
            mainHandler.post(() -> {
                if (callback != null) {
                    List<String> errs = new ArrayList<>();
                    errs.add("Aucune offre IPTV active à synchroniser.");
                    callback.onAllComplete(0, 0, 0, 0, errs, null);
                }
            });
            return;
        }

        final int total = enabledPlaylists.size();
        final int[] accLive = {0};
        final int[] accVod = {0};
        final int[] accSeries = {0};
        final int[] okCount = {0};
        final List<String> warningsOrErrors = new ArrayList<>();
        final String[] firstTls = {null};

        syncNextAt(0, total, enabledPlaylists, xtreamClient, db, mainHandler,
                accLive, accVod, accSeries, okCount, warningsOrErrors, firstTls, callback);
    }

    private static void syncNextAt(final int index,
                                   final int total,
                                   final List<KeoDatabase.PlaylistItem> list,
                                   final XtreamClient xtreamClient,
                                   final KeoDatabase db,
                                   final Handler mainHandler,
                                   final int[] accLive,
                                   final int[] accVod,
                                   final int[] accSeries,
                                   final int[] okCount,
                                   final List<String> errors,
                                   final String[] firstTls,
                                   final MultiSyncCallback callback) {
        if (index >= total) {
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onAllComplete(accLive[0], accVod[0], accSeries[0], okCount[0], errors, firstTls[0]);
                }
            });
            return;
        }

        final KeoDatabase.PlaylistItem pl = list.get(index);
        final String label = (pl.name != null && !pl.name.isEmpty()) ? pl.name : ("Offre " + (index + 1));
        final String prefixMsg = total > 1 ? ("[" + (index + 1) + "/" + total + " " + label + "] ") : "";

        XtreamClient.SyncCallback stepCb = new XtreamClient.SyncCallback() {
            @Override
            public void onProgress(String message) {
                if (callback != null) callback.onProgress(prefixMsg + message);
            }

            @Override
            public void onWarning(String message) {
                if (message != null && !message.trim().isEmpty()) {
                    errors.add(label + " : " + message.trim());
                }
            }

            @Override
            public void onSuccess(int liveCount, int vodCount, int seriesCount) {
                accLive[0] += liveCount;
                accVod[0] += vodCount;
                accSeries[0] += seriesCount;
                okCount[0]++;
                syncNextAt(index + 1, total, list, xtreamClient, db, mainHandler,
                        accLive, accVod, accSeries, okCount, errors, firstTls, callback);
            }

            @Override
            public void onError(String error) {
                if (error != null && error.startsWith(XtreamClient.TLS_ERROR_PREFIX)) {
                    if (firstTls[0] == null) firstTls[0] = error;
                    errors.add(label + " : certificat HTTPS non approuvé");
                } else {
                    errors.add(label + " : " + (error != null ? error : "Erreur inconnue"));
                }
                syncNextAt(index + 1, total, list, xtreamClient, db, mainHandler,
                        accLive, accVod, accSeries, okCount, errors, firstTls, callback);
            }
        };

        if ("m3u".equalsIgnoreCase(pl.type)) {
            M3uClient.syncPlaylist(pl, db, stepCb);
        } else {
            xtreamClient.syncPlaylist(pl, db, stepCb);
        }
    }
}
