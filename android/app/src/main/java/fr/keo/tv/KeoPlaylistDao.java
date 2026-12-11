package fr.keo.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gestion des offres IPTV (Xtream / M3U) dans {@link KeoDatabase} :
 * lecture/écriture chiffrée via {@link SecureVault}, activation, suppression et comptages par offre.
 */
final class KeoPlaylistDao {

    private final KeoDatabase db;

    KeoPlaylistDao(KeoDatabase db) {
        this.db = db;
    }

    private KeoDatabase.PlaylistItem cursorToPlaylist(Cursor c, SQLiteDatabase sqliteDb) {
        KeoDatabase.PlaylistItem item = new KeoDatabase.PlaylistItem();
        item.id = c.getString(0);
        item.name = c.getString(1);
        item.type = c.getString(2);
        item.serverUrl = c.getString(3);
        item.username = c.getString(4);
        String rawPass = c.getString(5);
        item.password = SecureVault.decrypt(rawPass);
        item.expDate = c.getString(6);
        item.lastSyncAt = c.getString(7);
        if (c.getColumnCount() > 8) {
            item.m3uUrl = c.getString(8);
            item.epgUrl = c.getString(9);
            String col = c.getString(10);
            item.colorHex = (col != null && !col.isEmpty()) ? col : "#38BDF8";
            item.enabled = c.isNull(11) || c.getInt(11) == 1;
            item.sortOrder = c.isNull(12) ? 0 : c.getInt(12);
        }
        if (rawPass != null && !rawPass.isEmpty() && !SecureVault.isEncrypted(rawPass) && sqliteDb != null) {
            try {
                String enc = SecureVault.encrypt(rawPass);
                if (SecureVault.isEncrypted(enc)) {
                    ContentValues cv = new ContentValues();
                    cv.put("password", enc);
                    db.getWritableDatabase().update("playlists", cv, "id = ?", new String[]{item.id});
                }
            } catch (Exception e) {
                LogSafe.w("KeoDatabase", "Migration chiffrement mot de passe ignorée", e);
            }
        }
        return item;
    }

    List<KeoDatabase.PlaylistItem> getAllPlaylists() {
        List<KeoDatabase.PlaylistItem> list = new ArrayList<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        db.ensureColumnsExist(sqlite);
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT id, name, type, server_url, username, password, exp_date, last_sync_at, m3u_url, epg_url, color_hex, is_enabled, sort_order FROM playlists ORDER BY sort_order ASC, rowid ASC", null);
            while (c != null && c.moveToNext()) {
                list.add(cursorToPlaylist(c, sqlite));
            }
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "getAllPlaylists fallback", e);
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
                c = null;
            }
            try {
                c = sqlite.rawQuery("SELECT id, name, type, server_url, username, password, exp_date, last_sync_at FROM playlists ORDER BY rowid ASC", null);
                while (c != null && c.moveToNext()) {
                    list.add(cursorToPlaylist(c, sqlite));
                }
            } catch (Exception fallbackEx) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec requête de repli getAllPlaylists", fallbackEx);
            }
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return list;
    }

    List<KeoDatabase.PlaylistItem> getEnabledPlaylists() {
        List<KeoDatabase.PlaylistItem> out = new ArrayList<>();
        for (KeoDatabase.PlaylistItem p : getAllPlaylists()) {
            if (p != null && p.enabled) out.add(p);
        }
        return out;
    }

    KeoDatabase.PlaylistItem getPlaylistById(String playlistId) {
        if (playlistId == null || playlistId.isEmpty()) return null;
        for (KeoDatabase.PlaylistItem p : getAllPlaylists()) {
            if (playlistId.equals(p.id)) return p;
        }
        return null;
    }

    KeoDatabase.PlaylistItem getPlaylistForChannel(KeoDatabase.ChannelItem ch) {
        if (ch != null && ch.playlistId != null && !ch.playlistId.isEmpty()) {
            KeoDatabase.PlaylistItem matched = getPlaylistById(ch.playlistId);
            if (matched != null) return matched;
        }
        return getActivePlaylist();
    }

    KeoDatabase.PlaylistItem getActivePlaylist() {
        List<KeoDatabase.PlaylistItem> all = getAllPlaylists();
        if (all.isEmpty()) return null;
        for (KeoDatabase.PlaylistItem p : all) {
            if (p.enabled) return p;
        }
        return all.get(0);
    }

    void savePlaylist(KeoDatabase.PlaylistItem pl) {
        if (pl == null) return;
        SQLiteDatabase sqlite = db.getWritableDatabase();
        db.ensureColumnsExist(sqlite);
        ContentValues cv = new ContentValues();
        cv.put("id", (pl.id != null && !pl.id.isEmpty()) ? pl.id : "active_xtream");
        cv.put("name", pl.name);
        cv.put("type", pl.type != null ? pl.type : "xtream");
        cv.put("server_url", pl.serverUrl);
        cv.put("username", pl.username);
        cv.put("password", SecureVault.encrypt(pl.password));
        cv.put("exp_date", pl.expDate);
        cv.put("last_sync_at", pl.lastSyncAt);
        cv.put("m3u_url", pl.m3uUrl);
        cv.put("epg_url", pl.epgUrl);
        cv.put("color_hex", (pl.colorHex != null && !pl.colorHex.isEmpty()) ? pl.colorHex : "#38BDF8");
        cv.put("is_enabled", pl.enabled ? 1 : 0);
        cv.put("sort_order", pl.sortOrder);
        sqlite.insertWithOnConflict("playlists", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    void setPlaylistEnabled(String playlistId, boolean enabled) {
        if (playlistId == null || playlistId.isEmpty()) return;
        SQLiteDatabase sqlite = db.getWritableDatabase();
        db.ensureColumnsExist(sqlite);
        ContentValues cv = new ContentValues();
        cv.put("is_enabled", enabled ? 1 : 0);
        sqlite.update("playlists", cv, "id = ?", new String[]{playlistId});
        db.invalidateVodCatalogCache();
    }

    void deletePlaylist(String playlistId) {
        if (playlistId == null || playlistId.isEmpty()) return;
        db.invalidateVodCatalogCache();
        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.beginTransaction();
        try {
            sqlite.execSQL("DELETE FROM playlists WHERE id = ?", new String[]{playlistId});
            sqlite.execSQL("DELETE FROM categories WHERE playlist_id = ?", new String[]{playlistId});
            sqlite.execSQL("DELETE FROM channels WHERE playlist_id = ?", new String[]{playlistId});
            try {
                sqlite.execSQL("DELETE FROM movie_actors WHERE playlist_id = ?", new String[]{playlistId});
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec nettoyage movie_actors lors suppression playlist", e);
            }
            sqlite.setTransactionSuccessful();
        } finally {
            sqlite.endTransaction();
        }
        db.invalidateVodCatalogCache();
    }

    Map<String, int[]> getChannelCountsByPlaylist() {
        Map<String, int[]> counts = new HashMap<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery(
                    "SELECT COALESCE(NULLIF(playlist_id, ''), 'active_xtream'), stream_type, COUNT(*) "
                            + "FROM channels WHERE is_separator = 0 GROUP BY COALESCE(NULLIF(playlist_id, ''), 'active_xtream'), stream_type",
                    null);
            while (c != null && c.moveToNext()) {
                String pid = c.getString(0);
                String st = c.getString(1);
                int cnt = c.getInt(2);
                int[] arr = counts.get(pid);
                if (arr == null) {
                    arr = new int[3];
                    counts.put(pid, arr);
                }
                if ("live".equals(st)) arr[0] = cnt;
                else if ("vod".equals(st)) arr[1] = cnt;
                else if ("series".equals(st)) arr[2] = cnt;
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec comptage des chaînes par offre", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return counts;
    }

    static void appendPlaylistFilter(StringBuilder sql, List<String> args, String colPrefix, String playlistFilterId) {
        String p = (colPrefix != null) ? colPrefix : "";
        if (playlistFilterId != null && !playlistFilterId.isEmpty()) {
            sql.append(" AND ").append(p).append("playlist_id = ?");
            args.add(playlistFilterId);
        } else {
            sql.append(" AND (").append(p).append("playlist_id IS NULL OR ").append(p).append("playlist_id = '' OR ")
                    .append(p).append("playlist_id NOT IN (SELECT id FROM playlists WHERE is_enabled = 0))");
        }
    }
}
