package fr.keo.tv;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class KeoDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "keotv_native.db";
    private static final int DB_VERSION = 7;
    private static KeoDatabase instance;

    public static synchronized KeoDatabase getInstance(Context context) {
        if (instance == null) {
            instance = new KeoDatabase(context.getApplicationContext());
        }
        return instance;
    }

    public KeoDatabase(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.enableWriteAheadLogging();
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS hidden_channels (channel_id TEXT PRIMARY KEY, hidden_at INTEGER)");
            } catch (Throwable t) {
                LogSafe.e("KeoDatabase", "hidden_channels creation failed", t);
            }
            ensureColumnsExist(db);
        }
    }

    private volatile boolean schemaVerified = false;

    public synchronized void ensureColumnsExist(SQLiteDatabase db) {
        if (db == null || db.isReadOnly() || schemaVerified) return;
        Set<String> chCols = getTableColumnsLower(db, "channels");
        ensureColIfMissing(db, chCols, "channels", "is_fav", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, chCols, "channels", "resolution", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "is_separator", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, chCols, "channels", "logo", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "stream_id", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "tv_archive", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, chCols, "channels", "tv_archive_duration", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, chCols, "channels", "epg_channel_id", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "movie_cast", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "director", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "plot", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "genre", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "release_date", "TEXT");
        ensureColIfMissing(db, chCols, "channels", "rating", "TEXT");

        Set<String> catCols = getTableColumnsLower(db, "categories");
        boolean addedCatPl = !catCols.contains("playlist_id");
        boolean addedChPl = !chCols.contains("playlist_id");
        ensureColIfMissing(db, catCols, "categories", "is_adult", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, catCols, "categories", "is_hidden", "INTEGER DEFAULT 0");
        ensureColIfMissing(db, catCols, "categories", "playlist_id", "TEXT DEFAULT 'active_xtream'");

        Set<String> plCols = getTableColumnsLower(db, "playlists");
        ensureColIfMissing(db, plCols, "playlists", "m3u_url", "TEXT");
        ensureColIfMissing(db, plCols, "playlists", "epg_url", "TEXT");
        ensureColIfMissing(db, plCols, "playlists", "color_hex", "TEXT DEFAULT '#38BDF8'");
        ensureColIfMissing(db, plCols, "playlists", "is_enabled", "INTEGER DEFAULT 1");
        ensureColIfMissing(db, plCols, "playlists", "sort_order", "INTEGER DEFAULT 0");

        ensureColIfMissing(db, chCols, "channels", "playlist_id", "TEXT DEFAULT 'active_xtream'");

        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS movie_actors ("
                    + "channel_id TEXT, "
                    + "actor_name TEXT, "
                    + "stream_type TEXT, "
                    + "playlist_id TEXT DEFAULT 'active_xtream', "
                    + "PRIMARY KEY (channel_id, actor_name))");
            Set<String> actorCols = getTableColumnsLower(db, "movie_actors");
            boolean addedActorPl = !actorCols.contains("playlist_id");
            ensureColIfMissing(db, actorCols, "movie_actors", "playlist_id", "TEXT DEFAULT 'active_xtream'");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_actor_name ON movie_actors(actor_name)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_actor_channel ON movie_actors(channel_id)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_cat_playlist ON categories(playlist_id)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_playlist ON channels(playlist_id)");
            db.execSQL("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)");
            // Backfill legacy single-playlist rows once
            Cursor sc = null;
            boolean alreadyCleaned = false;
            boolean alreadyBackfilledPl = false;
            try {
                sc = db.rawQuery("SELECT key FROM settings WHERE key IN ('clean_polluted_actors_v6', 'backfill_playlist_id_v7')", null);
                while (sc != null && sc.moveToNext()) {
                    String k = sc.getString(0);
                    if ("clean_polluted_actors_v6".equals(k)) alreadyCleaned = true;
                    if ("backfill_playlist_id_v7".equals(k)) alreadyBackfilledPl = true;
                }
            } finally {
                if (sc != null) try { sc.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
            if (!alreadyCleaned) {
                db.execSQL("DELETE FROM movie_actors WHERE channel_id IN (SELECT id FROM channels WHERE (plot IS NULL OR plot = '') AND movie_cast IS NOT NULL)");
                db.execSQL("UPDATE channels SET movie_cast = NULL, director = NULL WHERE (plot IS NULL OR plot = '') AND (movie_cast IS NOT NULL OR director IS NOT NULL)");
                db.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES ('clean_polluted_actors_v6', '1')");
                invalidateVodCatalogCache();
            }
            if (!alreadyBackfilledPl) {
                String fallbackPlId = "active_xtream";
                Cursor pc = null;
                try {
                    pc = db.rawQuery("SELECT id FROM playlists ORDER BY rowid ASC LIMIT 1", null);
                    if (pc != null && pc.moveToFirst() && pc.getString(0) != null && !pc.getString(0).isEmpty()) {
                        fallbackPlId = pc.getString(0);
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec recherche playlist par défaut", e);
                } finally {
                    if (pc != null) try { pc.close(); } catch (Exception ignored) {
                        // ignoré volontairement : fermeture du curseur SQLite
                    }
                }
                String catWhere = addedCatPl
                        ? "playlist_id IS NULL OR playlist_id = '' OR playlist_id = 'active_xtream'"
                        : "playlist_id IS NULL OR playlist_id = ''";
                String chWhere = addedChPl
                        ? "playlist_id IS NULL OR playlist_id = '' OR playlist_id = 'active_xtream'"
                        : "playlist_id IS NULL OR playlist_id = ''";
                String actorWhere = addedActorPl
                        ? "playlist_id IS NULL OR playlist_id = '' OR playlist_id = 'active_xtream'"
                        : "playlist_id IS NULL OR playlist_id = ''";
                db.execSQL("UPDATE categories SET playlist_id = ? WHERE " + catWhere, new Object[]{fallbackPlId});
                db.execSQL("UPDATE channels SET playlist_id = ? WHERE " + chWhere, new Object[]{fallbackPlId});
                db.execSQL("UPDATE movie_actors SET playlist_id = ? WHERE " + actorWhere, new Object[]{fallbackPlId});
                db.execSQL("UPDATE playlists SET color_hex = '#38BDF8' WHERE color_hex IS NULL OR color_hex = ''");
                db.execSQL("UPDATE playlists SET is_enabled = 1 WHERE is_enabled IS NULL");
                db.execSQL("UPDATE playlists SET sort_order = 0 WHERE sort_order IS NULL");
                db.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES ('backfill_playlist_id_v7', '1')");
            }
            schemaVerified = true;
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "ensureColumnsExist movie_actors failed", e);
        }
    }

    private Set<String> getTableColumnsLower(SQLiteDatabase db, String table) {
        Set<String> cols = new HashSet<>();
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + table + ")", null);
            if (c != null) {
                int nameIdx = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    if (nameIdx >= 0) {
                        String n = c.getString(nameIdx);
                        if (n != null) cols.add(n.toLowerCase(java.util.Locale.ROOT));
                    }
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture structure de table", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return cols;
    }

    private void ensureColIfMissing(SQLiteDatabase db, Set<String> existingLower, String table, String column, String typeDef) {
        if (existingLower != null && existingLower.contains(column.toLowerCase(java.util.Locale.ROOT))) {
            return;
        }
        try {
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN `" + column + "` " + typeDef);
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "ensureColIfMissing " + table + "." + column + " failed", e);
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS playlists ("
                + "id TEXT PRIMARY KEY, "
                + "name TEXT, "
                + "type TEXT, "
                + "server_url TEXT, "
                + "username TEXT, "
                + "password TEXT, "
                + "exp_date TEXT, "
                + "last_sync_at TEXT, "
                + "m3u_url TEXT, "
                + "epg_url TEXT, "
                + "color_hex TEXT DEFAULT '#38BDF8', "
                + "is_enabled INTEGER DEFAULT 1, "
                + "sort_order INTEGER DEFAULT 0)");

        db.execSQL("CREATE TABLE IF NOT EXISTS categories ("
                + "id TEXT PRIMARY KEY, "
                + "name TEXT, "
                + "type TEXT, "
                + "count INTEGER DEFAULT 0, "
                + "custom_order INTEGER DEFAULT 0, "
                + "icon TEXT, "
                + "is_hidden INTEGER DEFAULT 0, "
                + "is_adult INTEGER DEFAULT 0, "
                + "playlist_id TEXT DEFAULT 'active_xtream')");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cat_type ON categories(type)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cat_order ON categories(custom_order)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cat_playlist ON categories(playlist_id)");

        db.execSQL("CREATE TABLE IF NOT EXISTS channels ("
                + "id TEXT PRIMARY KEY, "
                + "name TEXT, "
                + "num INTEGER DEFAULT 0, "
                + "group_id TEXT, "
                + "group_name TEXT, "
                + "stream_url TEXT, "
                + "stream_type TEXT, "
                + "logo TEXT, "
                + "is_fav INTEGER DEFAULT 0, "
                + "resolution TEXT, "
                + "is_separator INTEGER DEFAULT 0, "
                + "stream_id TEXT, "
                + "tv_archive INTEGER DEFAULT 0, "
                + "tv_archive_duration INTEGER DEFAULT 0, "
                + "epg_channel_id TEXT, "
                + "movie_cast TEXT, "
                + "director TEXT, "
                + "plot TEXT, "
                + "genre TEXT, "
                + "release_date TEXT, "
                + "rating TEXT, "
                + "playlist_id TEXT DEFAULT 'active_xtream')");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_group ON channels(group_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_type ON channels(stream_type)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_fav ON channels(is_fav)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_name ON channels(name)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_playlist ON channels(playlist_id)");

        db.execSQL("CREATE TABLE IF NOT EXISTS movie_actors ("
                + "channel_id TEXT, "
                + "actor_name TEXT, "
                + "stream_type TEXT, "
                + "playlist_id TEXT DEFAULT 'active_xtream', "
                + "PRIMARY KEY (channel_id, actor_name))");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_actor_name ON movie_actors(actor_name)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_actor_channel ON movie_actors(channel_id)");

        db.execSQL("CREATE TABLE IF NOT EXISTS settings ("
                + "key TEXT PRIMARY KEY, "
                + "value TEXT)");
    }

    public void purgeCache(boolean keepPlaylist) {
        invalidateVodCatalogCache();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM categories");
            db.execSQL("DELETE FROM channels");
            db.execSQL("DELETE FROM movie_actors");
            if (!keepPlaylist) {
                db.execSQL("DELETE FROM playlists");
                db.execSQL("DELETE FROM settings");
                db.execSQL("DELETE FROM hidden_channels");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        ensureColumnsExist(db);
    }

    // Models
    public static class CategoryItem {
        public String id;
        public String name;
        public String type; // live, vod, series
        public int count;
        public int customOrder;
        public boolean isHidden;
        public boolean isAdult;
        public String playlistId;

        public CategoryItem(String id, String name, String type, int count, int customOrder) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.count = count;
            this.customOrder = customOrder;
        }
    }

    public static class ChannelItem {
        public String id;
        public String name;
        public int num;
        public String groupId;
        public String groupName;
        public String streamUrl;
        public String streamType; // live, vod, series
        public String logo;
        public boolean isFav;
        public String resolution;
        public boolean isSeparator;
        public String streamId;
        public int tvArchive;
        public int tvArchiveDuration;
        public String epgChannelId;
        public String cast;
        public String director;
        public String plot;
        public String genre;
        public String releaseDate;
        public String rating;
        public String playlistId;

        public ChannelItem() {}
    }

    // Exclut les chaînes masquées par l'utilisateur (table hidden_channels, conservée entre les synchronisations)
    private static final String NOT_HIDDEN = " AND id NOT IN (SELECT channel_id FROM hidden_channels)";

    public static final String CHANNEL_COLUMNS = "id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id, movie_cast, director, plot, genre, release_date, rating, playlist_id";

    public ChannelItem cursorToChannel(Cursor c) {
        ChannelItem item = new ChannelItem();
        item.id = c.getString(0);
        item.name = c.getString(1);
        item.num = c.getInt(2);
        item.groupId = c.getString(3);
        item.groupName = c.getString(4);
        item.streamUrl = c.getString(5);
        item.streamType = c.getString(6);
        item.logo = c.getString(7);
        item.isFav = c.getInt(8) == 1;
        item.resolution = c.getString(9);
        item.isSeparator = c.getInt(10) == 1;
        item.streamId = c.getString(11);
        item.tvArchive = c.getInt(12);
        item.tvArchiveDuration = c.getInt(13);
        item.epgChannelId = c.getString(14);
        if (c.getColumnCount() > 15) {
            item.cast = c.getString(15);
            item.director = c.getString(16);
            item.plot = c.getString(17);
            item.genre = c.getString(18);
            item.releaseDate = c.getString(19);
            item.rating = c.getString(20);
        }
        if (c.getColumnCount() > 21) {
            item.playlistId = c.getString(21);
        }
        return item;
    }

    public static class PlaylistItem {
        public String id;
        public String name;
        public String type;
        public String serverUrl;
        public String username;
        public String password;
        public String expDate;
        public String lastSyncAt;
        public String m3uUrl;
        public String epgUrl;
        public String colorHex = "#38BDF8";
        public boolean enabled = true;
        public int sortOrder = 0;
    }

    private PlaylistItem cursorToPlaylist(Cursor c, SQLiteDatabase db) {
        PlaylistItem item = new PlaylistItem();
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
        if (rawPass != null && !rawPass.isEmpty() && !SecureVault.isEncrypted(rawPass) && db != null) {
            try {
                String enc = SecureVault.encrypt(rawPass);
                if (SecureVault.isEncrypted(enc)) {
                    ContentValues cv = new ContentValues();
                    cv.put("password", enc);
                    getWritableDatabase().update("playlists", cv, "id = ?", new String[]{item.id});
                }
            } catch (Exception e) {
                LogSafe.w("KeoDatabase", "Migration chiffrement mot de passe ignorée", e);
            }
        }
        return item;
    }

    // Playlist queries
    public List<PlaylistItem> getAllPlaylists() {
        List<PlaylistItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        ensureColumnsExist(db);
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT id, name, type, server_url, username, password, exp_date, last_sync_at, m3u_url, epg_url, color_hex, is_enabled, sort_order FROM playlists ORDER BY sort_order ASC, rowid ASC", null);
            while (c != null && c.moveToNext()) {
                list.add(cursorToPlaylist(c, db));
            }
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "getAllPlaylists fallback", e);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                c = db.rawQuery("SELECT id, name, type, server_url, username, password, exp_date, last_sync_at FROM playlists ORDER BY rowid ASC", null);
                while (c != null && c.moveToNext()) {
                    list.add(cursorToPlaylist(c, db));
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

    public List<PlaylistItem> getEnabledPlaylists() {
        List<PlaylistItem> out = new ArrayList<>();
        for (PlaylistItem p : getAllPlaylists()) {
            if (p != null && p.enabled) out.add(p);
        }
        return out;
    }

    public PlaylistItem getPlaylistById(String playlistId) {
        if (playlistId == null || playlistId.isEmpty()) return null;
        for (PlaylistItem p : getAllPlaylists()) {
            if (playlistId.equals(p.id)) return p;
        }
        return null;
    }

    public PlaylistItem getPlaylistForChannel(ChannelItem ch) {
        if (ch != null && ch.playlistId != null && !ch.playlistId.isEmpty()) {
            PlaylistItem matched = getPlaylistById(ch.playlistId);
            if (matched != null) return matched;
        }
        return getActivePlaylist();
    }

    public PlaylistItem getActivePlaylist() {
        List<PlaylistItem> all = getAllPlaylists();
        if (all.isEmpty()) return null;
        for (PlaylistItem p : all) {
            if (p.enabled) return p;
        }
        return all.get(0);
    }

    public void savePlaylist(PlaylistItem pl) {
        if (pl == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureColumnsExist(db);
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
        db.insertWithOnConflict("playlists", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void setPlaylistEnabled(String playlistId, boolean enabled) {
        if (playlistId == null || playlistId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureColumnsExist(db);
        ContentValues cv = new ContentValues();
        cv.put("is_enabled", enabled ? 1 : 0);
        db.update("playlists", cv, "id = ?", new String[]{playlistId});
        invalidateVodCatalogCache();
    }

    public void deletePlaylist(String playlistId) {
        if (playlistId == null || playlistId.isEmpty()) return;
        invalidateVodCatalogCache();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM playlists WHERE id = ?", new String[]{playlistId});
            db.execSQL("DELETE FROM categories WHERE playlist_id = ?", new String[]{playlistId});
            db.execSQL("DELETE FROM channels WHERE playlist_id = ?", new String[]{playlistId});
            try {
                db.execSQL("DELETE FROM movie_actors WHERE playlist_id = ?", new String[]{playlistId});
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec nettoyage movie_actors lors suppression playlist", e);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        invalidateVodCatalogCache();
    }

    public Map<String, int[]> getChannelCountsByPlaylist() {
        Map<String, int[]> counts = new HashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery(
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

    private void appendPlaylistFilter(StringBuilder sql, List<String> args, String colPrefix, String playlistFilterId) {
        String p = (colPrefix != null) ? colPrefix : "";
        if (playlistFilterId != null && !playlistFilterId.isEmpty()) {
            sql.append(" AND ").append(p).append("playlist_id = ?");
            args.add(playlistFilterId);
        } else {
            sql.append(" AND (").append(p).append("playlist_id IS NULL OR ").append(p).append("playlist_id = '' OR ")
                    .append(p).append("playlist_id NOT IN (SELECT id FROM playlists WHERE is_enabled = 0))");
        }
    }

    // Categories queries
    public List<CategoryItem> getCategories(String type, boolean includeFavs) {
        return getCategories(type, includeFavs, null);
    }

    public List<CategoryItem> getCategories(String type, boolean includeFavs, String playlistFilterId) {
        List<CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();

        // Add virtual favorites bouquet for live channels if requested
        if (includeFavs && ("live".equals(type) || type == null)) {
            int favCount = getFavoriteCount(null, playlistFilterId);
            if (favCount > 0) {
                CategoryItem fav = new CategoryItem("grp_favs", "⭐ Favoris", "live", favCount, -100);
                list.add(fav);
            }
        }

        boolean isParentalLocked = "true".equals(getSetting("parental_locked", "false"));
        StringBuilder sql = new StringBuilder("SELECT id, name, type, count, custom_order, is_hidden, is_adult, playlist_id FROM categories WHERE is_hidden = 0");
        if (isParentalLocked) {
            sql.append(" AND is_adult = 0");
        }
        List<String> argList = new ArrayList<>();
        if (type != null && !type.isEmpty()) {
            sql.append(" AND type = ?");
            argList.add(type);
        }
        appendPlaylistFilter(sql, argList, "", playlistFilterId);
        sql.append(" ORDER BY custom_order ASC");

        String[] args = argList.isEmpty() ? null : argList.toArray(new String[0]);
        Cursor c = db.rawQuery(sql.toString(), args);
        while (c.moveToNext()) {
            CategoryItem item = new CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.isHidden = c.getInt(5) == 1;
            item.isAdult = c.getInt(6) == 1;
            item.playlistId = c.getColumnCount() > 7 ? c.getString(7) : null;
            list.add(item);
        }
        c.close();
        return list;
    }

    public List<CategoryItem> getCategories(String type) {
        return getCategories(type, true, null);
    }

    public List<CategoryItem> getAllCategoriesForManager(String type) {
        List<CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String sql = "SELECT id, name, type, count, custom_order, is_hidden, is_adult, playlist_id FROM categories";
        String[] args = null;
        if (type != null && !type.isEmpty()) {
            sql += " WHERE type = ?";
            args = new String[]{type};
        }
        sql += " ORDER BY custom_order ASC, name ASC";
        Cursor c = db.rawQuery(sql, args);
        while (c != null && c.moveToNext()) {
            CategoryItem item = new CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.isHidden = c.getInt(5) == 1;
            item.isAdult = c.getInt(6) == 1;
            item.playlistId = c.getColumnCount() > 7 ? c.getString(7) : null;
            list.add(item);
        }
        if (c != null) c.close();
        return list;
    }

    public void updateCategoryOrder(String catId, int order) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("custom_order", order);
        db.update("categories", cv, "id = ?", new String[]{catId});
    }

    public void swapCategoryOrder(String catId1, int order1, String catId2, int order2) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv1 = new ContentValues();
            cv1.put("custom_order", order2);
            db.update("categories", cv1, "id = ?", new String[]{catId1});

            ContentValues cv2 = new ContentValues();
            cv2.put("custom_order", order1);
            db.update("categories", cv2, "id = ?", new String[]{catId2});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void toggleCategoryHidden(String catId, boolean hidden) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_hidden", hidden ? 1 : 0);
        db.update("categories", cv, "id = ?", new String[]{catId});
    }

    public void resetCategoryOrder(String type) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE categories SET custom_order = (SELECT count(*) FROM categories c2 WHERE c2.type = categories.type AND c2.name < categories.name) WHERE type = ?", new String[]{type});
    }

    public void swapChannelOrder(String chId1, int num1, String chId2, int num2) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv1 = new ContentValues();
            cv1.put("num", num2);
            db.update("channels", cv1, "id = ?", new String[]{chId1});

            ContentValues cv2 = new ContentValues();
            cv2.put("num", num1);
            db.update("channels", cv2, "id = ?", new String[]{chId2});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public int getForYouVodCount() {
        return getForYouVodCount(null);
    }

    public int getForYouVodCount(String playlistFilterId) {
        return Math.min(50, getChannelCount("vod", playlistFilterId));
    }

    public int getForYouSeriesCount() {
        return getForYouSeriesCount(null);
    }

    public int getForYouSeriesCount(String playlistFilterId) {
        return Math.min(50, getChannelCount("series", playlistFilterId));
    }

    public List<ChannelItem> getForYouVod(Context context, int limit) {
        return getForYouVod(context, limit, null);
    }

    public List<ChannelItem> getForYouVod(Context context, int limit, String playlistFilterId) {
        List<ChannelItem> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. In-progress movies from KEY_POSITIONS_JSON (Continue Watching)
        try {
            if (context != null) {
                SharedPreferences prefs = context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject root = new org.json.JSONObject(jsonStr);
                java.util.Iterator<String> keys = root.keys();
                List<org.json.JSONObject> inProgress = new ArrayList<>();
                while (keys.hasNext()) {
                    String key = keys.next();
                    org.json.JSONObject obj = root.optJSONObject(key);
                    if (obj != null && !obj.optBoolean("completed", false)) {
                        long pos = obj.optLong("positionMs", 0L);
                        long dur = obj.optLong("durationMs", 0L);
                        if (pos > 15000L && (dur == 0 || pos < dur - 45000L)) {
                            inProgress.add(obj);
                        }
                    }
                }
                Collections.sort(inProgress, (a, b) -> Long.compare(b.optLong("updatedAt", 0L), a.optLong("updatedAt", 0L)));
                SQLiteDatabase db = getReadableDatabase();
                for (org.json.JSONObject obj : inProgress) {
                    String url = obj.optString("url", "");
                    String title = obj.optString("title", "");
                    StringBuilder q1 = new StringBuilder("SELECT ").append(CHANNEL_COLUMNS)
                            .append(" FROM channels WHERE stream_type = 'vod' AND (stream_url = ? OR name = ?)");
                    List<String> args1 = new ArrayList<>();
                    args1.add(url);
                    args1.add(title);
                    appendPlaylistFilter(q1, args1, "", playlistFilterId);
                    q1.append(" LIMIT 1");
                    Cursor c = db.rawQuery(q1.toString(), args1.toArray(new String[0]));
                    if (c != null && c.moveToNext()) {
                        ChannelItem item = cursorToChannel(c);
                        if (seenIds.add(item.id)) {
                            list.add(item);
                        }
                    }
                    if (c != null) c.close();
                    if (list.size() >= 15) break;
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture historique VOD Pour vous", e);
        }

        // 2. High-rated and recent movies from SQLite
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder q2 = new StringBuilder("SELECT ").append(CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE stream_type = 'vod' AND is_separator = 0");
            List<String> args2 = new ArrayList<>();
            appendPlaylistFilter(q2, args2, "", playlistFilterId);
            q2.append(" ORDER BY rating DESC, id DESC LIMIT ").append(limit * 2);
            Cursor c = db.rawQuery(q2.toString(), args2.isEmpty() ? null : args2.toArray(new String[0]));
            while (c != null && c.moveToNext() && list.size() < limit) {
                ChannelItem item = cursorToChannel(c);
                if (seenIds.add(item.id)) {
                    list.add(item);
                }
            }
            if (c != null) c.close();
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec requête films recommandés", e);
        }

        return list;
    }

    public List<ChannelItem> getForYouSeries(Context context, int limit) {
        return getForYouSeries(context, limit, null);
    }

    public List<ChannelItem> getForYouSeries(Context context, int limit, String playlistFilterId) {
        List<ChannelItem> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. In-progress series from KEY_POSITIONS_JSON
        try {
            if (context != null) {
                SharedPreferences prefs = context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject root = new org.json.JSONObject(jsonStr);
                java.util.Iterator<String> keys = root.keys();
                List<org.json.JSONObject> inProgress = new ArrayList<>();
                while (keys.hasNext()) {
                    String key = keys.next();
                    org.json.JSONObject obj = root.optJSONObject(key);
                    if (obj != null && !obj.optBoolean("completed", false)) {
                        String sId = obj.optString("seriesId", "");
                        if (!sId.isEmpty()) {
                            inProgress.add(obj);
                        }
                    }
                }
                Collections.sort(inProgress, (a, b) -> Long.compare(b.optLong("updatedAt", 0L), a.optLong("updatedAt", 0L)));
                SQLiteDatabase db = getReadableDatabase();
                for (org.json.JSONObject obj : inProgress) {
                    String sId = obj.optString("seriesId", "");
                    StringBuilder q1 = new StringBuilder("SELECT ").append(CHANNEL_COLUMNS)
                            .append(" FROM channels WHERE stream_type = 'series' AND (stream_id = ? OR id = ?)");
                    List<String> args1 = new ArrayList<>();
                    args1.add(sId);
                    args1.add("xtream_series_" + sId);
                    appendPlaylistFilter(q1, args1, "", playlistFilterId);
                    q1.append(" LIMIT 1");
                    Cursor c = db.rawQuery(q1.toString(), args1.toArray(new String[0]));
                    if (c != null && c.moveToNext()) {
                        ChannelItem item = cursorToChannel(c);
                        if (seenIds.add(item.id)) {
                            list.add(item);
                        }
                    }
                    if (c != null) c.close();
                    if (list.size() >= 15) break;
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture séries en cours Pour vous", e);
        }

        // 2. High-rated and popular series from SQLite
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder q2 = new StringBuilder("SELECT ").append(CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE stream_type = 'series' AND is_separator = 0");
            List<String> args2 = new ArrayList<>();
            appendPlaylistFilter(q2, args2, "", playlistFilterId);
            q2.append(" ORDER BY rating DESC, id DESC LIMIT ").append(limit * 2);
            Cursor c = db.rawQuery(q2.toString(), args2.isEmpty() ? null : args2.toArray(new String[0]));
            while (c != null && c.moveToNext() && list.size() < limit) {
                ChannelItem item = cursorToChannel(c);
                if (seenIds.add(item.id)) {
                    list.add(item);
                }
            }
            if (c != null) c.close();
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec requête séries recommandées", e);
        }

        return list;
    }

    public List<CategoryItem> getReplayCategories() {
        return getReplayCategories(null);
    }

    public List<CategoryItem> getReplayCategories(String playlistFilterId) {
        List<CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT c.id, c.name, c.type, count(ch.id) as cnt, c.custom_order, c.playlist_id "
                + "FROM categories c JOIN channels ch ON c.id = ch.group_id "
                + "WHERE ch.tv_archive = 1 AND ch.is_separator = 0");
        List<String> argList = new ArrayList<>();
        appendPlaylistFilter(sql, argList, "c.", playlistFilterId);
        sql.append(" GROUP BY c.id ORDER BY c.custom_order ASC, c.name ASC");
        Cursor c = db.rawQuery(sql.toString(), argList.isEmpty() ? null : argList.toArray(new String[0]));
        while (c.moveToNext()) {
            CategoryItem item = new CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.playlistId = c.getColumnCount() > 5 ? c.getString(5) : null;
            list.add(item);
        }
        c.close();
        // Fallback: if provider does not tag tv_archive=1, display all live bouquets for Replay
        if (list.isEmpty()) {
            return getCategories("live", true, playlistFilterId);
        }
        return list;
    }

    public List<ChannelItem> getReplayChannelsByGroup(String groupId) {
        List<ChannelItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT " + CHANNEL_COLUMNS
                    + " FROM channels WHERE group_id = ? AND tv_archive = 1 AND is_separator = 0" + NOT_HIDDEN + " ORDER BY num ASC, name ASC", new String[]{groupId});
            while (c != null && c.moveToNext()) {
                list.add(cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getReplayChannelsByGroup primary query failed", t);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                c = db.rawQuery("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE group_id = ? AND tv_archive = 1 AND is_separator = 0 ORDER BY num ASC, name ASC", new String[]{groupId});
                while (c != null && c.moveToNext()) {
                    list.add(cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getReplayChannelsByGroup fallback failed", t2);
            }
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }
        // Fallback: if provider does not tag tv_archive=1, display all bouquet channels for Replay
        if (list.isEmpty()) {
            return getChannelsByGroup(groupId);
        }
        return list;
    }

    // Channels queries
    public List<ChannelItem> getChannelsByGroup(String groupId) {
        return getChannelsByGroupInternal(groupId, false);
    }

    public List<ChannelItem> getChannelsByGroupIncludeHidden(String groupId) {
        return getChannelsByGroupInternal(groupId, true);
    }

    private List<ChannelItem> getChannelsByGroupInternal(String groupId, boolean includeHidden) {
        if ("grp_favs".equals(groupId)) {
            return getFavoriteChannels();
        }

        List<ChannelItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        String hiddenClause = includeHidden ? "" : NOT_HIDDEN;
        try {
            c = db.rawQuery("SELECT " + CHANNEL_COLUMNS
                    + " FROM channels WHERE group_id = ? AND is_separator = 0" + hiddenClause + " ORDER BY num ASC, name ASC", new String[]{groupId});
            while (c != null && c.moveToNext()) {
                list.add(cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getChannelsByGroup primary query failed", t);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                c = db.rawQuery("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE group_id = ? AND is_separator = 0 ORDER BY num ASC, name ASC", new String[]{groupId});
                while (c != null && c.moveToNext()) {
                    list.add(cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getChannelsByGroup fallback failed", t2);
            }
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }
        return list;
    }

    public List<ChannelItem> getFavoriteChannels() {
        return getFavoriteChannels(null, null);
    }

    public List<ChannelItem> getFavoriteChannels(String typeFilter) {
        return getFavoriteChannels(typeFilter, null);
    }

    public List<ChannelItem> getFavoriteChannels(String typeFilter, String playlistFilterId) {
        List<ChannelItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            StringBuilder sql = new StringBuilder("SELECT ").append(CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE is_fav = 1 AND is_separator = 0").append(NOT_HIDDEN);
            List<String> args = new ArrayList<>();
            if (typeFilter != null && !typeFilter.isEmpty()) {
                sql.append(" AND stream_type = ?");
                args.add(typeFilter);
            }
            appendPlaylistFilter(sql, args, "", playlistFilterId);
            sql.append(" ORDER BY name ASC");
            c = db.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
            while (c != null && c.moveToNext()) {
                list.add(cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getFavoriteChannels primary failed", t);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                String sql2 = "SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE is_fav = 1 AND is_separator = 0";
                String[] args2 = null;
                if (typeFilter != null && !typeFilter.isEmpty()) {
                    sql2 += " AND stream_type = ?";
                    args2 = new String[]{typeFilter};
                }
                sql2 += " ORDER BY name ASC";
                c = db.rawQuery(sql2, args2);
                while (c != null && c.moveToNext()) {
                    list.add(cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getFavoriteChannels fallback failed", t2);
            }
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }
        return list;
    }

    public int getFavoriteCount() {
        return getFavoriteCount(null, null);
    }

    public int getFavoriteCount(String typeFilter) {
        return getFavoriteCount(typeFilter, null);
    }

    public int getFavoriteCount(String typeFilter, String playlistFilterId) {
        SQLiteDatabase db = getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM channels WHERE is_fav = 1 AND is_separator = 0").append(NOT_HIDDEN);
        List<String> args = new ArrayList<>();
        if (typeFilter != null && !typeFilter.isEmpty()) {
            sql.append(" AND stream_type = ?");
            args.add(typeFilter);
        }
        appendPlaylistFilter(sql, args, "", playlistFilterId);
        Cursor c = db.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }

    public List<String> getFavoriteChannelIds() {
        List<String> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT id FROM channels WHERE is_fav = 1 AND is_separator = 0", null);
            while (c != null && c.moveToNext()) {
                list.add(c.getString(0));
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "getFavoriteChannelIds error", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return list;
    }

    public int restoreFavorites(List<String> favIds) {
        if (favIds == null || favIds.isEmpty()) return 0;
        // Persister pour réapplication après téléchargement si la table channels est encore vide
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String id : favIds) {
                if (id != null && !id.isEmpty()) arr.put(id);
            }
            setSetting("cloud_pending_favorites", arr.toString());
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec sauvegarde favoris Cloud en attente", e);
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        int count = 0;
        try {
            SQLiteStatement stmt = db.compileStatement("UPDATE channels SET is_fav = 1 WHERE id = ?");
            for (String id : favIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                count += stmt.executeUpdateDelete();
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreFavorites error", e);
        } finally {
            db.endTransaction();
        }
        return count;
    }

    public List<String> getPendingFavoriteIds() {
        List<String> list = new ArrayList<>();
        try {
            String raw = getSetting("cloud_pending_favorites", "");
            if (raw != null && !raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) list.add(id);
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture favoris Cloud en attente", e);
        }
        return list;
    }

    public List<String> getHiddenCategoryIds() {
        List<String> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT id FROM categories WHERE is_hidden = 1", null);
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                if (id != null && !id.isEmpty()) list.add(id);
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "getHiddenCategoryIds error", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return list;
    }

    public List<String> getPendingHiddenCategoryIds() {
        List<String> list = new ArrayList<>();
        try {
            String raw = getSetting("cloud_pending_hidden_groups", "");
            if (raw != null && !raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) list.add(id);
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture bouquets masqués Cloud en attente", e);
        }
        return list;
    }

    public void restoreHiddenCategories(List<String> catIds) {
        if (catIds == null || catIds.isEmpty()) return;
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String id : catIds) {
                if (id != null && !id.isEmpty()) arr.put(id);
            }
            setSetting("cloud_pending_hidden_groups", arr.toString());
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec sauvegarde bouquets masqués Cloud en attente", e);
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            SQLiteStatement stmt = db.compileStatement("UPDATE categories SET is_hidden = 1 WHERE id = ?");
            for (String id : catIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                stmt.executeUpdateDelete();
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreHiddenCategories error", e);
        } finally {
            db.endTransaction();
        }
    }

    public void restoreHiddenChannels(List<String> chIds) {
        if (chIds == null || chIds.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        long now = System.currentTimeMillis();
        try {
            SQLiteStatement stmt = db.compileStatement("INSERT OR IGNORE INTO hidden_channels (channel_id, hidden_at) VALUES (?, ?)");
            for (String id : chIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                stmt.bindLong(2, now);
                stmt.executeInsert();
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreHiddenChannels error", e);
        } finally {
            db.endTransaction();
        }
    }

    public void applyPendingCloudState() {
        try {
            String pendingFavRaw = getSetting("cloud_pending_favorites", "");
            if (pendingFavRaw != null && !pendingFavRaw.isEmpty() && getChannelCount(null) > 0) {
                List<String> favIds = getPendingFavoriteIds();
                if (!favIds.isEmpty()) {
                    SQLiteDatabase db = getWritableDatabase();
                    db.beginTransaction();
                    try {
                        SQLiteStatement stmt = db.compileStatement("UPDATE channels SET is_fav = 1 WHERE id = ?");
                        for (String id : favIds) {
                            if (id == null || id.isEmpty()) continue;
                            stmt.bindString(1, id);
                            stmt.executeUpdateDelete();
                        }
                        db.setTransactionSuccessful();
                    } finally {
                        db.endTransaction();
                    }
                }
                setSetting("cloud_pending_favorites", "");
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "applyPendingCloudState favs error", e);
        }

        try {
            String pendingCatRaw = getSetting("cloud_pending_hidden_groups", "");
            if (pendingCatRaw != null && !pendingCatRaw.isEmpty() && getCategoryCount(null) > 0) {
                List<String> catIds = getPendingHiddenCategoryIds();
                if (!catIds.isEmpty()) {
                    SQLiteDatabase db = getWritableDatabase();
                    db.beginTransaction();
                    try {
                        SQLiteStatement stmt = db.compileStatement("UPDATE categories SET is_hidden = 1 WHERE id = ?");
                        for (String id : catIds) {
                            if (id == null || id.isEmpty()) continue;
                            stmt.bindString(1, id);
                            stmt.executeUpdateDelete();
                        }
                        db.setTransactionSuccessful();
                    } finally {
                        db.endTransaction();
                    }
                }
                setSetting("cloud_pending_hidden_groups", "");
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "applyPendingCloudState cats error", e);
        }
    }

    public static final java.util.regex.Pattern PAT_SUBTITLE_SPLIT = KeoTitleNormalizer.PAT_SUBTITLE_SPLIT;

    public static int extractYear(String rawName, String releaseDate) {
        return KeoTitleNormalizer.extractYear(rawName, releaseDate);
    }

    public static String[] splitSubtitleFast(String cleanTitle) {
        return KeoTitleNormalizer.splitSubtitleFast(cleanTitle);
    }

    public static class VodCatalogEntry {
        public final String id;
        public final String playlistId;
        public final String streamType;
        public final String rawName;
        public final String cleanTitle;
        public final String normFull;
        public final String normNoArt;
        public final String normBase;
        public final String normBaseNoArt;
        public final String normSub;
        public String castNorm;
        public String directorNorm;
        public int year;
        public final int langPriority;

        public VodCatalogEntry(String id, String streamType, String rawName, String cast, String director, String releaseDate) {
            this(id, "active_xtream", streamType, rawName, cast, director, releaseDate);
        }

        public VodCatalogEntry(String id, String playlistId, String streamType, String rawName, String cast, String director, String releaseDate) {
            this.id = id != null ? id : "";
            this.playlistId = (playlistId != null && !playlistId.isEmpty()) ? playlistId : "active_xtream";
            this.streamType = streamType != null ? streamType : "vod";
            this.rawName = rawName != null ? rawName : "";
            this.cleanTitle = extractCleanTitle(this.rawName);
            this.normFull = normalizeCleanedTitle(this.cleanTitle);
            this.normNoArt = stripLeadingArticle(this.normFull);

            String b = "";
            String s = "";
            String[] parts = splitSubtitleFast(this.cleanTitle);
            if (parts != null) {
                b = normalizeCleanedTitle(parts[0]);
                s = normalizeCleanedTitle(parts[1]);
            }
            this.normBase = b;
            this.normBaseNoArt = b.isEmpty() ? "" : stripLeadingArticle(b);
            this.normSub = s;
            this.castNorm = (cast != null && !cast.isEmpty()) ? stripAccentsLowerFast(cast) : "";
            this.directorNorm = (director != null && !director.isEmpty()) ? stripAccentsLowerFast(director) : "";
            this.year = extractYear(this.rawName, releaseDate);
            this.langPriority = KeoTitleNormalizer.hasPreferredLangTagFast(this.rawName) ? 0 : 1;
        }
    }

    private final Object catalogCacheLock = new Object();
    private volatile List<VodCatalogEntry> vodCatalogCache = null;
    private volatile List<VodCatalogEntry> liveCatalogCache = null;
    private volatile Map<String, VodCatalogEntry> vodCatalogById = null;
    private volatile Map<String, List<VodCatalogEntry>> vodByNormTitle = null;
    private volatile Map<String, List<VodCatalogEntry>> vodByFirstWord = null;
    private volatile boolean warmUpStarted = false;

    public void invalidateVodCatalogCache() {
        synchronized (catalogCacheLock) {
            vodCatalogCache = null;
            liveCatalogCache = null;
            vodCatalogById = null;
            vodByNormTitle = null;
            vodByFirstWord = null;
            warmUpStarted = false;
        }
    }

    public void warmUpSearchIndexAsync() {
        if (vodCatalogCache != null || warmUpStarted) return;
        warmUpStarted = true;
        Thread t = new Thread(() -> {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                ensureVodCatalogIndex();
            } catch (Throwable ex) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec préchauffage index de recherche", ex);
            }
        }, "KeoSearchIndexWarmup");
        t.setDaemon(true);
        t.start();
    }

    private static void addEntryToMultiMap(Map<String, List<VodCatalogEntry>> map, String key, VodCatalogEntry entry) {
        if (key == null || key.isEmpty()) return;
        List<VodCatalogEntry> list = map.get(key);
        if (list == null) {
            list = new ArrayList<>(2);
            map.put(key, list);
        }
        list.add(entry);
    }

    private static String extractFirstWord(String norm) {
        if (norm == null || norm.isEmpty()) return "";
        int sp = norm.indexOf(' ');
        return sp > 0 ? norm.substring(0, sp) : norm;
    }

    private static void indexVodEntryInMaps(VodCatalogEntry entry,
                                            Map<String, List<VodCatalogEntry>> byNormTitle,
                                            Map<String, List<VodCatalogEntry>> byFirstWord) {
        addEntryToMultiMap(byNormTitle, entry.normFull, entry);
        if (!entry.normNoArt.isEmpty() && !entry.normNoArt.equals(entry.normFull)) {
            addEntryToMultiMap(byNormTitle, entry.normNoArt, entry);
        }
        if (entry.normBase.length() >= 4 && !entry.normBase.equals(entry.normFull)) {
            addEntryToMultiMap(byNormTitle, entry.normBase, entry);
        }
        if (entry.normBaseNoArt.length() >= 6 && !entry.normBaseNoArt.equals(entry.normBase) && !entry.normBaseNoArt.equals(entry.normNoArt)) {
            addEntryToMultiMap(byNormTitle, entry.normBaseNoArt, entry);
        }
        String fw1 = extractFirstWord(entry.normFull);
        if (fw1.length() >= 3) {
            addEntryToMultiMap(byFirstWord, fw1, entry);
        }
        String fw2 = extractFirstWord(entry.normNoArt);
        if (fw2.length() >= 3 && !fw2.equals(fw1)) {
            addEntryToMultiMap(byFirstWord, fw2, entry);
        }
    }

    private List<VodCatalogEntry> ensureVodCatalogIndex() {
        List<VodCatalogEntry> current = vodCatalogCache;
        if (current != null) return current;
        synchronized (catalogCacheLock) {
            if (vodCatalogCache != null) return vodCatalogCache;
            List<VodCatalogEntry> builtVod = new ArrayList<>(40000);
            List<VodCatalogEntry> builtLive = new ArrayList<>(15000);
            Map<String, VodCatalogEntry> byId = new HashMap<>(60000);
            Map<String, List<VodCatalogEntry>> byNormTitle = new HashMap<>(45000);
            Map<String, List<VodCatalogEntry>> byFirstWord = new HashMap<>(25000);
            SQLiteDatabase db = getReadableDatabase();
            Cursor c = null;
            try {
                c = db.rawQuery(
                        "SELECT id, stream_type, name, movie_cast, director, release_date, playlist_id FROM channels "
                                + "WHERE is_separator = 0 AND (playlist_id IS NULL OR playlist_id = '' OR playlist_id NOT IN (SELECT id FROM playlists WHERE is_enabled = 0))",
                        null
                );
                while (c != null && c.moveToNext()) {
                    String id = c.getString(0);
                    String st = c.getString(1);
                    String name = c.getString(2);
                    String cast = c.getString(3);
                    String dir = c.getString(4);
                    String rel = c.getString(5);
                    String plId = c.getColumnCount() > 6 ? c.getString(6) : "active_xtream";
                    if (id == null || name == null) continue;
                    VodCatalogEntry entry = new VodCatalogEntry(id, plId, st, name, cast, dir, rel);
                    if (!entry.normFull.isEmpty()) {
                        if ("live".equalsIgnoreCase(st)) {
                            builtLive.add(entry);
                        } else {
                            builtVod.add(entry);
                            byId.put(id, entry);
                            indexVodEntryInMaps(entry, byNormTitle, byFirstWord);
                        }
                    }
                }
            } catch (Throwable t) {
                LogSafe.w("KeoDatabase", "ensureVodCatalogIndex primary failed", t);
                if (c != null) { try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                } c = null; }
                try {
                    c = db.rawQuery(
                            "SELECT id, stream_type, name FROM channels WHERE is_separator = 0",
                            null
                    );
                    while (c != null && c.moveToNext()) {
                        String id = c.getString(0);
                        String st = c.getString(1);
                        String name = c.getString(2);
                        if (id == null || name == null) continue;
                        VodCatalogEntry entry = new VodCatalogEntry(id, st, name, "", "", "");
                        if (!entry.normFull.isEmpty()) {
                            if ("live".equalsIgnoreCase(st)) {
                                builtLive.add(entry);
                            } else {
                                builtVod.add(entry);
                                byId.put(id, entry);
                                indexVodEntryInMaps(entry, byNormTitle, byFirstWord);
                            }
                        }
                    }
                } catch (Throwable fallbackEx) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec repli indexation catalogue VOD", fallbackEx);
                }
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
            vodCatalogById = byId;
            vodByNormTitle = byNormTitle;
            vodByFirstWord = byFirstWord;
            liveCatalogCache = builtLive;
            vodCatalogCache = builtVod;
            return builtVod;
        }
    }

    public static String stripAccentsLowerFast(String s) {
        return KeoTitleNormalizer.stripAccentsLowerFast(s);
    }

    public static String stripAccents(String s) {
        return KeoTitleNormalizer.stripAccents(s);
    }

    public static String extractCleanTitle(String rawName) {
        return KeoTitleNormalizer.extractCleanTitle(rawName);
    }

    public static String normalizeCleanedTitle(String cleaned) {
        return KeoTitleNormalizer.normalizeCleanedTitle(cleaned);
    }

    public static String normalizeTitleForMatch(String raw) {
        return KeoTitleNormalizer.normalizeTitleForMatch(raw);
    }

    public static String stripLeadingArticle(String norm) {
        return KeoTitleNormalizer.stripLeadingArticle(norm);
    }

    private List<ChannelItem> fetchChannelsByIdsOrdered(List<String> orderedIds) {
        List<ChannelItem> result = new ArrayList<>(orderedIds.size());
        if (orderedIds.isEmpty()) return result;
        SQLiteDatabase db = getReadableDatabase();
        Map<String, ChannelItem> map = new HashMap<>(orderedIds.size() * 2);

        int batchSize = 350;
        for (int start = 0; start < orderedIds.size(); start += batchSize) {
            int end = Math.min(orderedIds.size(), start + batchSize);
            List<String> sub = orderedIds.subList(start, end);
            StringBuilder sb = new StringBuilder();
            sb.append("SELECT ").append(CHANNEL_COLUMNS).append(" FROM channels WHERE id IN (");
            for (int i = 0; i < sub.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('?');
            }
            sb.append(')');
            Cursor c = null;
            try {
                c = db.rawQuery(sb.toString(), sub.toArray(new String[0]));
                while (c != null && c.moveToNext()) {
                    ChannelItem item = cursorToChannel(c);
                    if (item != null && item.id != null) {
                        map.put(item.id, item);
                    }
                }
            } catch (Throwable t) {
                if (c != null) { try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                } c = null; }
                try {
                    StringBuilder sb2 = new StringBuilder();
                    sb2.append("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE id IN (");
                    for (int i = 0; i < sub.size(); i++) {
                        if (i > 0) sb2.append(',');
                        sb2.append('?');
                    }
                    sb2.append(')');
                    c = db.rawQuery(sb2.toString(), sub.toArray(new String[0]));
                    while (c != null && c.moveToNext()) {
                        ChannelItem item = cursorToChannel(c);
                        if (item != null && item.id != null) {
                            map.put(item.id, item);
                        }
                    }
                } catch (Throwable fallbackEx) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec repli chargement chaînes par ID", fallbackEx);
                }
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }

        for (String id : orderedIds) {
            ChannelItem item = map.get(id);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    public List<ChannelItem> searchChannels(String query, String streamType) {
        return searchChannels(query, streamType, null);
    }

    public List<ChannelItem> searchChannels(String query, String streamType, String playlistFilterId) {
        List<ChannelItem> res = searchChannelsRaw(query, streamType, playlistFilterId);
        try {
            Set<String> hidden = getHiddenChannelIds();
            if (res != null && !hidden.isEmpty()) {
                List<ChannelItem> filtered = new ArrayList<>(res.size());
                for (ChannelItem ch : res) {
                    if (ch == null || ch.id == null || !hidden.contains(ch.id)) filtered.add(ch);
                }
                return filtered;
            }
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec filtrage chaînes masquées en recherche", t);
        }
        return res;
    }

    private List<ChannelItem> searchChannelsRaw(String query, String streamType, String playlistFilterId) {
        List<ChannelItem> list = new ArrayList<>();
        if (query == null) return list;
        String trimmed = query.replace('\u00A0', ' ').trim();
        if (trimmed.length() < 2) return list;

        final String qNorm = normalizeTitleForMatch(trimmed);
        final String qNormPrefix = qNorm + " ";
        final String qUnaccLower = stripAccentsLowerFast(trimmed).trim();
        final String[] qWords = qNorm.isEmpty() ? qUnaccLower.split("\\s+") : qNorm.split("\\s+");
        final boolean includeVodSeries = (streamType == null || streamType.isEmpty() || "all".equalsIgnoreCase(streamType)
                || "vod".equalsIgnoreCase(streamType) || "series".equalsIgnoreCase(streamType));
        final boolean includeLive = (streamType == null || streamType.isEmpty() || "all".equalsIgnoreCase(streamType)
                || "live".equalsIgnoreCase(streamType));
        final boolean filterVodByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));

        final boolean filterByPlaylist = (playlistFilterId != null && !playlistFilterId.isEmpty());

        ensureVodCatalogIndex();

        // 1. Scan in-memory VOD & Series catalog (100% coverage, zero SQL LIMIT truncation)
        final Map<String, Integer> matchedVodTier = new HashMap<>();
        final List<VodCatalogEntry> matchedVodEntries = new ArrayList<>();

        if (includeVodSeries && !qNorm.isEmpty()) {
            List<VodCatalogEntry> catalog = vodCatalogCache;
            if (catalog != null) {
                for (VodCatalogEntry e : catalog) {
                    if (filterVodByType && !streamType.equalsIgnoreCase(e.streamType)) continue;
                    if (filterByPlaylist && !playlistFilterId.equals(e.playlistId)) continue;
                    int tier = 99;
                    if (e.normFull.equals(qNorm) || e.normNoArt.equals(qNorm)
                            || (!e.normBase.isEmpty() && (e.normBase.equals(qNorm) || e.normBaseNoArt.equals(qNorm)))) {
                        tier = 1; // Exact title or base title match
                    } else if (e.normFull.startsWith(qNormPrefix) || e.normNoArt.startsWith(qNormPrefix)) {
                        tier = 2; // Title starts with query (e.g. "Rambo 2", "Rocky 4")
                    } else if (e.normFull.contains(qNorm)) {
                        if (KeoTitleNormalizer.containsWholeWordOrPrefix(e.normFull, qNorm, qNorm.length() < 4)) {
                            tier = 3; // Whole word/phrase in title (e.g. "John Rambo")
                        } else if (qNorm.length() >= 4) {
                            tier = 5; // Substring in title
                        }
                    } else if (qWords.length > 1 && KeoTitleNormalizer.containsAllWordsInMetadata(e.normFull, qWords)) {
                        tier = 4; // All query words present in title
                    }

                    if (tier == 99 && qUnaccLower.length() >= 3) {
                        if ((!e.castNorm.isEmpty() && KeoTitleNormalizer.containsAllWordsInMetadata(e.castNorm, qWords))
                                || (!e.directorNorm.isEmpty() && KeoTitleNormalizer.containsAllWordsInMetadata(e.directorNorm, qWords))) {
                            tier = 6; // Actor / Director match
                        }
                    }

                    if (tier < 99) {
                        matchedVodTier.put(e.id, tier);
                        matchedVodEntries.add(e);
                    }
                }

                Collections.sort(matchedVodEntries, (a, b) -> {
                    int ta = matchedVodTier.get(a.id);
                    int tb = matchedVodTier.get(b.id);
                    if (ta != tb) return Integer.compare(ta, tb);
                    int cNorm = a.normFull.compareTo(b.normFull);
                    if (cNorm != 0) return cNorm;
                    if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
                    return a.rawName.compareToIgnoreCase(b.rawName);
                });

                List<String> orderedVodIds = new ArrayList<>(Math.min(matchedVodEntries.size(), 500));
                for (int i = 0; i < Math.min(matchedVodEntries.size(), 500); i++) {
                    orderedVodIds.add(matchedVodEntries.get(i).id);
                }
                list.addAll(fetchChannelsByIdsOrdered(orderedVodIds));
            }
        }

        // 2. Include Live channels from in-memory liveCatalogCache (zero disk scan!)
        if (includeLive && !qNorm.isEmpty()) {
            List<VodCatalogEntry> liveCat = liveCatalogCache;
            if (liveCat != null && !liveCat.isEmpty()) {
                List<VodCatalogEntry> matchedLive = new ArrayList<>();
                for (VodCatalogEntry e : liveCat) {
                    if (filterByPlaylist && !playlistFilterId.equals(e.playlistId)) continue;
                    if (e.normFull.contains(qNorm) || (qWords.length > 1 && KeoTitleNormalizer.containsAllWordsInMetadata(e.normFull, qWords))) {
                        matchedLive.add(e);
                    }
                }
                Collections.sort(matchedLive, (a, b) -> {
                    if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
                    return a.rawName.compareToIgnoreCase(b.rawName);
                });
                List<String> liveIds = new ArrayList<>(Math.min(matchedLive.size(), 150));
                for (int i = 0; i < Math.min(matchedLive.size(), 150); i++) {
                    liveIds.add(matchedLive.get(i).id);
                }
                list.addAll(fetchChannelsByIdsOrdered(liveIds));
            }
        }

        return list;
    }

    public List<ChannelItem> searchChannelsByPersonName(String fullPersonName, String streamType) {
        List<ChannelItem> list = new ArrayList<>();
        if (fullPersonName == null || fullPersonName.trim().isEmpty()) return list;
        String cleanPerson = stripAccentsLowerFast(fullPersonName).trim();
        String[] nameTokens = cleanPerson.split("\\s+");
        if (nameTokens.length == 0 || nameTokens[0].isEmpty()) return list;

        List<VodCatalogEntry> catalog = ensureVodCatalogIndex();
        List<VodCatalogEntry> matched = new ArrayList<>();
        boolean filterByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));
        String firstToken = nameTokens[0];

        for (VodCatalogEntry e : catalog) {
            if (filterByType && !streamType.equalsIgnoreCase(e.streamType)) continue;
            boolean isMatch = false;
            if (!e.castNorm.isEmpty() && e.castNorm.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.castNorm, nameTokens)) {
                isMatch = true;
            } else if (!e.directorNorm.isEmpty() && e.directorNorm.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.directorNorm, nameTokens)) {
                isMatch = true;
            } else if (e.normFull.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.normFull, nameTokens)) {
                isMatch = true;
            }
            if (isMatch) {
                matched.add(e);
            }
        }

        Collections.sort(matched, (a, b) -> {
            int cNorm = a.normFull.compareTo(b.normFull);
            if (cNorm != 0) return cNorm;
            if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
            return a.rawName.compareToIgnoreCase(b.rawName);
        });

        List<String> ids = new ArrayList<>(matched.size());
        for (VodCatalogEntry e : matched) ids.add(e.id);
        return fetchChannelsByIdsOrdered(ids);
    }

    public static void registerTitleYear(Map<String, Set<Integer>> map, String rawTitle, int year) {
        KeoTitleNormalizer.registerTitleYear(map, rawTitle, year);
    }

    private static boolean isEntryYearCompatible(VodCatalogEntry e, String matchedKey, Map<String, Set<Integer>> normTitleYears) {
        if (e == null || e.year <= 0 || normTitleYears == null || normTitleYears.isEmpty()) {
            return true;
        }
        Set<Integer> allowed = null;
        if (matchedKey != null) {
            allowed = normTitleYears.get(matchedKey);
        }
        if ((allowed == null || allowed.isEmpty()) && !e.normFull.isEmpty()) {
            allowed = normTitleYears.get(e.normFull);
        }
        if ((allowed == null || allowed.isEmpty()) && !e.normBase.isEmpty()) {
            allowed = normTitleYears.get(e.normBase);
        }
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        boolean isSeries = "series".equalsIgnoreCase(e.streamType);
        for (int y : allowed) {
            if (y <= 0) return true;
            if (isSeries) {
                if (e.year >= y - 1) return true;
            } else {
                if (Math.abs(e.year - y) <= 2) return true;
            }
        }
        return false;
    }

    public List<ChannelItem> searchChannelsByTitles(List<String> titles, String streamType) {
        return searchChannelsByTitles(titles, null, streamType);
    }

    public List<ChannelItem> searchChannelsByTitles(List<String> titles, Map<String, Set<Integer>> normTitleYears, String streamType) {
        List<ChannelItem> list = new ArrayList<>();
        if (titles == null || titles.isEmpty()) return list;

        Set<String> exactTargets = new HashSet<>(titles.size() * 3);
        Set<String> franchiseRoots = new HashSet<>();
        Map<String, Integer> rootCounts = new HashMap<>();

        for (String t : titles) {
            if (t == null) continue;
            String cleaned = extractCleanTitle(t);
            if (cleaned.length() < 2 || KeoTitleNormalizer.isAllDigits(cleaned)) continue;

            String normFull = normalizeCleanedTitle(cleaned);
            if (normFull.length() < 2 || KeoTitleNormalizer.isAllDigits(normFull)) continue;

            Set<String> seenRoots = new HashSet<>(4);
            exactTargets.add(normFull);
            exactTargets.add(normFull + " 1");

            String noArt = stripLeadingArticle(normFull);
            if (noArt.length() >= 6 && !noArt.equals(normFull)) {
                exactTargets.add(noArt);
                exactTargets.add(noArt + " 1");
            }

            KeoTitleNormalizer.incrementRootCount(rootCounts, normFull, seenRoots);
            if (noArt.length() >= 6 && !noArt.equals(normFull)) {
                KeoTitleNormalizer.incrementRootCount(rootCounts, noArt, seenRoots);
            }

            // Subtitle separated ONLY by ':' or whitespace-surrounded dash (' - ', ' – ', ' — ')
            String[] parts = splitSubtitleFast(cleaned);
            if (parts != null) {
                String normBase = normalizeCleanedTitle(parts[0]);
                String normSub = normalizeCleanedTitle(parts[1]);
                if (normBase.length() >= 4 && !KeoTitleNormalizer.isAllDigits(normBase)) {
                    exactTargets.add(normBase);
                    exactTargets.add(normBase + " 1");
                    String baseNoArt = stripLeadingArticle(normBase);
                    if (baseNoArt.length() >= 6 && !baseNoArt.equals(normBase)) {
                        exactTargets.add(baseNoArt);
                        exactTargets.add(baseNoArt + " 1");
                    }
                    KeoTitleNormalizer.incrementRootCount(rootCounts, normBase, seenRoots);
                    if (baseNoArt.length() >= 6 && !baseNoArt.equals(normBase)) {
                        KeoTitleNormalizer.incrementRootCount(rootCounts, baseNoArt, seenRoots);
                    }
                    if (normSub.length() >= 4) {
                        String baseRoot = KeoTitleNormalizer.stripTrailingSingleDigit(normBase);
                        if (baseRoot.length() >= 4) {
                            exactTargets.add(baseRoot + " " + normSub);
                        }
                    }
                }
            }
        }

        // Only promote a root to franchiseRoots if it appears in >= 3 variants of this person OR has explicit sequel 2/3
        for (Map.Entry<String, Integer> entry : rootCounts.entrySet()) {
            String root = entry.getKey();
            int count = entry.getValue();
            if (count >= 3 || exactTargets.contains(root + " 2") || exactTargets.contains(root + " 3")) {
                franchiseRoots.add(root);
                exactTargets.add(root);
                for (int n = 1; n <= 9; n++) {
                    exactTargets.add(root + " " + n);
                }
            }
        }

        if (exactTargets.isEmpty()) return list;

        // Ensure in-memory multi-index is built
        ensureVodCatalogIndex();
        Map<String, List<VodCatalogEntry>> byNormTitle = vodByNormTitle;
        Map<String, List<VodCatalogEntry>> byFirstWord = vodByFirstWord;
        if (byNormTitle == null) return list;

        // Collect candidate entries in O(1) via hash index instead of scanning 150,000 catalog items!
        Set<VodCatalogEntry> candidateEntries = new HashSet<>(256);
        for (String target : exactTargets) {
            List<VodCatalogEntry> hits = byNormTitle.get(target);
            if (hits != null) {
                candidateEntries.addAll(hits);
            }
        }
        if (!franchiseRoots.isEmpty() && byFirstWord != null) {
            for (String root : franchiseRoots) {
                String fw = extractFirstWord(root);
                List<VodCatalogEntry> wordHits = byFirstWord.get(fw);
                if (wordHits != null) {
                    candidateEntries.addAll(wordHits);
                }
            }
        }

        if (candidateEntries.isEmpty()) return list;

        List<VodCatalogEntry> matchedEntries = new ArrayList<>(candidateEntries.size());
        boolean filterByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));

        for (VodCatalogEntry e : candidateEntries) {
            if (filterByType && !streamType.equalsIgnoreCase(e.streamType)) continue;

            String matchedKey = null;
            if (exactTargets.contains(e.normFull)) {
                matchedKey = e.normFull;
            } else if (exactTargets.contains(e.normNoArt)) {
                matchedKey = e.normNoArt;
            }

            // Check base title before ':' or ' - ' (e.g. "|FR| Rambo 1 : First Blood", "|FR| Rambo 4 : John Rambo", "|FR| Rocky 6 : Rocky Balboa")
            if (matchedKey == null && e.normBase.length() >= 4) {
                if (exactTargets.contains(e.normBase) || exactTargets.contains(e.normBaseNoArt)) {
                    String baseRoot = KeoTitleNormalizer.stripTrailingSingleDigit(e.normBase);
                    String baseNoArtRoot = KeoTitleNormalizer.stripTrailingSingleDigit(e.normBaseNoArt);
                    if (franchiseRoots.contains(baseRoot)
                            || franchiseRoots.contains(baseNoArtRoot)
                            || (!e.normSub.isEmpty() && exactTargets.contains(e.normSub))) {
                        matchedKey = exactTargets.contains(e.normBase) ? e.normBase : e.normBaseNoArt;
                    }
                }
            }

            // Check franchise prefix + sequel number or known subtitle when IPTV title omits ':' / '-' (e.g. "|FR| Rambo 1 First Blood")
            if (matchedKey == null && e.normFull.length() >= 6 && !franchiseRoots.isEmpty()) {
                for (String root : franchiseRoots) {
                    int rLen = root.length();
                    String candidate = null;
                    if (e.normFull.length() > rLen + 1 && e.normFull.charAt(rLen) == ' ' && e.normFull.startsWith(root)) {
                        candidate = e.normFull.substring(rLen + 1).trim();
                    } else if (e.normNoArt.length() > rLen + 1 && e.normNoArt.charAt(rLen) == ' ' && e.normNoArt.startsWith(root)) {
                        candidate = e.normNoArt.substring(rLen + 1).trim();
                    }
                    if (candidate != null && !candidate.isEmpty()) {
                        char firstCh = candidate.charAt(0);
                        boolean startsWithSeqDigit = (firstCh >= '1' && firstCh <= '9')
                                && (candidate.length() == 1 || !Character.isLetterOrDigit(candidate.charAt(1)));
                        if (startsWithSeqDigit
                                || exactTargets.contains(candidate)
                                || exactTargets.contains(stripLeadingArticle(candidate))) {
                            matchedKey = root;
                            break;
                        }
                    }
                }
            }

            if (matchedKey != null && isEntryYearCompatible(e, matchedKey, normTitleYears)) {
                matchedEntries.add(e);
            }
        }

        Collections.sort(matchedEntries, (a, b) -> {
            int cNorm = a.normFull.compareTo(b.normFull);
            if (cNorm != 0) return cNorm;
            if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
            return a.rawName.compareToIgnoreCase(b.rawName);
        });

        List<String> orderedIds = new ArrayList<>(matchedEntries.size());
        for (VodCatalogEntry e : matchedEntries) {
            orderedIds.add(e.id);
        }
        return fetchChannelsByIdsOrdered(orderedIds);
    }

    public void indexPersonForChannels(List<ChannelItem> items, String personName, boolean asDirector, boolean asActor) {
        if (items == null || items.isEmpty() || personName == null || personName.trim().isEmpty()) return;
        String cleanPerson = personName.trim();
        String cleanPersonNorm = stripAccentsLowerFast(cleanPerson);
        Map<String, VodCatalogEntry> byId = vodCatalogById;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            SQLiteStatement insActor = db.compileStatement("INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type) VALUES (?, ?, ?)");
            for (ChannelItem item : items) {
                if (item == null || item.id == null || item.id.isEmpty()) continue;
                ContentValues cv = new ContentValues();
                VodCatalogEntry cachedEntry = (byId != null) ? byId.get(item.id) : null;
                if (asActor) {
                    boolean alreadyInCache = (cachedEntry != null && cachedEntry.castNorm != null && cachedEntry.castNorm.contains(cleanPersonNorm));
                    String existingCast = item.cast != null ? item.cast : "";
                    if (!alreadyInCache && !stripAccentsLowerFast(existingCast).contains(cleanPersonNorm)) {
                        String updatedCast = existingCast.isEmpty() ? cleanPerson : (existingCast + ", " + cleanPerson);
                        cv.put("movie_cast", updatedCast);
                        item.cast = updatedCast;
                        if (cachedEntry != null) {
                            cachedEntry.castNorm = stripAccentsLowerFast(updatedCast);
                        }
                        insActor.bindString(1, item.id);
                        insActor.bindString(2, cleanPerson);
                        insActor.bindString(3, item.streamType != null ? item.streamType : "vod");
                        insActor.executeInsert();
                    }
                }
                if (asDirector) {
                    boolean alreadyInCache = (cachedEntry != null && cachedEntry.directorNorm != null && cachedEntry.directorNorm.contains(cleanPersonNorm));
                    String existingDir = item.director != null ? item.director : "";
                    if (!alreadyInCache && !stripAccentsLowerFast(existingDir).contains(cleanPersonNorm)) {
                        String updatedDir = existingDir.isEmpty() ? cleanPerson : (existingDir + ", " + cleanPerson);
                        cv.put("director", updatedDir);
                        item.director = updatedDir;
                        if (cachedEntry != null) {
                            cachedEntry.directorNorm = cachedEntry.directorNorm.isEmpty() ? cleanPersonNorm : (cachedEntry.directorNorm + ", " + cleanPersonNorm);
                        }
                    }
                }
                if (cv.size() > 0) {
                    db.update("channels", cv, "id = ?", new String[]{item.id});
                }
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "indexPersonForChannels error", e);
        } finally {
            db.endTransaction();
        }
    }

    public void saveActorsForChannel(SQLiteDatabase db, String channelId, String cast, String streamType) {
        if (channelId == null || cast == null || cast.trim().isEmpty()) return;
        try {
            SQLiteStatement del = db.compileStatement("DELETE FROM movie_actors WHERE channel_id = ?");
            del.bindString(1, channelId);
            del.executeUpdateDelete();

            SQLiteStatement ins = db.compileStatement("INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type) VALUES (?, ?, ?)");
            String[] actors = cast.split("[,;/]");
            for (String a : actors) {
                String actorName = a.trim();
                if (actorName.length() > 1) {
                    ins.bindString(1, channelId);
                    ins.bindString(2, actorName);
                    ins.bindString(3, streamType != null ? streamType : "vod");
                    ins.executeInsert();
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "saveActorsForChannel error", e);
        }
    }

    public void updateChannelMetadataInMemoryOnly(String id, String cast, String director) {
        if (id == null || id.isEmpty()) return;
        Map<String, VodCatalogEntry> byId = vodCatalogById;
        if (byId == null) return;
        VodCatalogEntry mainEntry = byId.get(id);
        if (mainEntry == null) return;
        String castNormNew = (cast != null && !cast.isEmpty()) ? stripAccentsLowerFast(cast) : null;
        String dirNormNew = (director != null && !director.isEmpty()) ? stripAccentsLowerFast(director) : null;
        if (castNormNew != null) mainEntry.castNorm = castNormNew;
        if (dirNormNew != null) mainEntry.directorNorm = dirNormNew;
        Map<String, List<VodCatalogEntry>> byNormTitle = vodByNormTitle;
        if (byNormTitle != null && !mainEntry.normFull.isEmpty()) {
            List<VodCatalogEntry> siblings = byNormTitle.get(mainEntry.normFull);
            if (siblings != null) {
                for (VodCatalogEntry sib : siblings) {
                    if (sib == null || sib.id.equals(id)) continue;
                    if (!mainEntry.streamType.equalsIgnoreCase(sib.streamType)) continue;
                    if (!sib.normFull.equals(mainEntry.normFull)) continue;
                    if (mainEntry.year > 0 && sib.year > 0 && Math.abs(mainEntry.year - sib.year) > 1) continue;
                    if (castNormNew != null) sib.castNorm = castNormNew;
                    if (dirNormNew != null) sib.directorNorm = dirNormNew;
                }
            }
        }
    }

    public void updateChannelMetadata(String id, String cast, String director, String plot, String genre, String releaseDate, String rating) {
        if (id == null || id.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            if (cast != null) cv.put("movie_cast", cast);
            if (director != null) cv.put("director", director);
            if (plot != null) cv.put("plot", plot);
            if (genre != null) cv.put("genre", genre);
            if (releaseDate != null) cv.put("release_date", releaseDate);
            if (rating != null) cv.put("rating", rating);

            db.update("channels", cv, "id = ?", new String[]{id});

            Map<String, VodCatalogEntry> byId = vodCatalogById;
            VodCatalogEntry mainEntry = (byId != null) ? byId.get(id) : null;
            String castNormNew = (cast != null) ? stripAccentsLowerFast(cast) : null;
            String dirNormNew = (director != null) ? stripAccentsLowerFast(director) : null;
            if (mainEntry != null) {
                if (castNormNew != null) mainEntry.castNorm = castNormNew;
                if (dirNormNew != null) mainEntry.directorNorm = dirNormNew;
            }

            String st = (mainEntry != null) ? mainEntry.streamType : "vod";
            if (cast != null && !cast.trim().isEmpty()) {
                saveActorsForChannel(db, id, cast, st);
            }

            // O(1) in-memory sibling propagation via vodByNormTitle (zero SQLite full-table LIKE scan!)
            Map<String, List<VodCatalogEntry>> byNormTitle = vodByNormTitle;
            if (mainEntry != null && byNormTitle != null && !mainEntry.normFull.isEmpty()) {
                List<VodCatalogEntry> siblings = byNormTitle.get(mainEntry.normFull);
                if (siblings != null) {
                    for (VodCatalogEntry sib : siblings) {
                        if (sib == null || sib.id.equals(id)) continue;
                        if (!st.equalsIgnoreCase(sib.streamType)) continue;
                        if (!sib.normFull.equals(mainEntry.normFull)) continue;
                        if (mainEntry.year > 0 && sib.year > 0 && Math.abs(mainEntry.year - sib.year) > 1) continue;
                        db.update("channels", cv, "id = ?", new String[]{sib.id});
                        if (cast != null && !cast.trim().isEmpty()) {
                            saveActorsForChannel(db, sib.id, cast, st);
                        }
                        if (castNormNew != null) sib.castNorm = castNormNew;
                        if (dirNormNew != null) sib.directorNorm = dirNormNew;
                    }
                }
            }

            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "updateChannelMetadata failed", e);
        } finally {
            db.endTransaction();
        }
    }

    public void toggleFavorite(String channelId) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE channels SET is_fav = CASE WHEN is_fav = 1 THEN 0 ELSE 1 END WHERE id = ?", new String[]{channelId});
    }

    public void toggleFavorite(String channelId, boolean isFav) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_fav", isFav ? 1 : 0);
        db.update("channels", cv, "id = ?", new String[]{channelId});
    }

    // High performance bulk inserts in atomic transaction with auto-schema repair
    public void bulkInsertCategories(List<CategoryItem> categories, String typeToClear) {
        bulkInsertCategories(categories, typeToClear, "active_xtream");
    }

    public void bulkInsertCategories(List<CategoryItem> categories, String typeToClear, String playlistId) {
        String targetPlId = (playlistId != null && !playlistId.isEmpty()) ? playlistId : "active_xtream";
        SQLiteDatabase db = getWritableDatabase();
        ensureColumnsExist(db);
        try {
            doBulkInsertCategories(db, categories, typeToClear, targetPlId);
        } catch (android.database.sqlite.SQLiteException e) {
            LogSafe.e("KeoDatabase", "bulkInsertCategories failed, repairing schema", e);
            try {
                db.execSQL("DROP TABLE IF EXISTS categories");
                onCreate(db);
                doBulkInsertCategories(db, categories, typeToClear, targetPlId);
            } catch (Exception retryEx) {
                LogSafe.e("KeoDatabase", "Retry bulkInsertCategories failed", retryEx);
            }
        }
    }

    private void doBulkInsertCategories(SQLiteDatabase db, List<CategoryItem> categories, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            // Read existing user customization (custom_order & is_hidden) before clearing/replacing
            Map<String, int[]> customPrefs = new HashMap<>();
            Cursor c = null;
            try {
                c = db.rawQuery("SELECT id, custom_order, is_hidden FROM categories WHERE playlist_id = ?", new String[]{playlistId});
                while (c != null && c.moveToNext()) {
                    customPrefs.put(c.getString(0), new int[]{c.getInt(1), c.getInt(2)});
                }
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec lecture préférences de tri des bouquets", e);
            } finally {
                if (c != null) c.close();
            }

            if (typeToClear != null && !typeToClear.isEmpty()) {
                db.execSQL("DELETE FROM categories WHERE type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO categories (id, name, type, count, custom_order, icon, is_hidden, is_adult, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)");

            for (CategoryItem cat : categories) {
                int order = cat.customOrder;
                boolean hidden = cat.isHidden;
                if (customPrefs.containsKey(cat.id)) {
                    int[] p = customPrefs.get(cat.id);
                    if (p != null) {
                        order = p[0];
                        hidden = p[1] == 1;
                    }
                }
                String catPlId = (cat.playlistId != null && !cat.playlistId.isEmpty()) ? cat.playlistId : playlistId;
                stmt.bindString(1, cat.id);
                stmt.bindString(2, cat.name != null ? cat.name : "");
                stmt.bindString(3, cat.type != null ? cat.type : "live");
                stmt.bindLong(4, cat.count);
                stmt.bindLong(5, order);
                stmt.bindString(6, "Tv");
                stmt.bindLong(7, hidden ? 1 : 0);
                stmt.bindLong(8, cat.isAdult ? 1 : 0);
                stmt.bindString(9, catPlId);
                stmt.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void bulkInsertChannels(List<ChannelItem> channels, String typeToClear) {
        bulkInsertChannels(channels, typeToClear, "active_xtream");
    }

    public void bulkInsertChannels(List<ChannelItem> channels, String typeToClear, String playlistId) {
        String targetPlId = (playlistId != null && !playlistId.isEmpty()) ? playlistId : "active_xtream";
        invalidateVodCatalogCache();
        SQLiteDatabase db = getWritableDatabase();
        ensureColumnsExist(db);
        try {
            doBulkInsertChannels(db, channels, typeToClear, targetPlId);
        } catch (Throwable e) {
            LogSafe.e("KeoDatabase", "bulkInsertChannels failed", e);
            try {
                doBaseBulkInsertChannels(db, channels, typeToClear, targetPlId);
            } catch (Throwable retryEx) {
                LogSafe.e("KeoDatabase", "Fallback base bulkInsertChannels failed", retryEx);
            }
        }
        invalidateVodCatalogCache();
    }

    private void doBaseBulkInsertChannels(SQLiteDatabase db, List<ChannelItem> channels, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            java.util.Set<String> existingFavIds = new java.util.HashSet<>();
            if (typeToClear != null && !typeToClear.isEmpty()) {
                Cursor fc = null;
                try {
                    fc = db.rawQuery("SELECT id FROM channels WHERE is_fav = 1 AND stream_type = ? AND playlist_id = ?", new String[]{typeToClear, playlistId});
                    while (fc != null && fc.moveToNext()) {
                        existingFavIds.add(fc.getString(0));
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec préservation des favoris existants", e);
                } finally {
                    if (fc != null) try { fc.close(); } catch (Exception ignored) {
                        // ignoré volontairement : fermeture du curseur SQLite
                    }
                }
                db.execSQL("DELETE FROM channels WHERE stream_type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO channels (id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            for (ChannelItem ch : channels) {
                boolean isFav = ch.isFav || existingFavIds.contains(ch.id);
                String chPlId = (ch.playlistId != null && !ch.playlistId.isEmpty()) ? ch.playlistId : playlistId;
                stmt.bindString(1, ch.id != null ? ch.id : "");
                stmt.bindString(2, ch.name != null ? ch.name : "");
                stmt.bindLong(3, ch.num);
                stmt.bindString(4, ch.groupId != null ? ch.groupId : "");
                stmt.bindString(5, ch.groupName != null ? ch.groupName : "");
                stmt.bindString(6, ch.streamUrl != null ? ch.streamUrl : "");
                stmt.bindString(7, ch.streamType != null ? ch.streamType : "live");
                stmt.bindString(8, ch.logo != null ? ch.logo : "");
                stmt.bindLong(9, isFav ? 1 : 0);
                stmt.bindString(10, ch.resolution != null ? ch.resolution : "HD");
                stmt.bindLong(11, ch.isSeparator ? 1 : 0);
                stmt.bindString(12, ch.streamId != null ? ch.streamId : "");
                stmt.bindLong(13, ch.tvArchive);
                stmt.bindLong(14, ch.tvArchiveDuration);
                stmt.bindString(15, ch.epgChannelId != null ? ch.epgChannelId : "");
                stmt.bindString(16, chPlId);
                stmt.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void doBulkInsertChannels(SQLiteDatabase db, List<ChannelItem> channels, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            java.util.Map<String, String[]> cachedMeta = new java.util.HashMap<>();
            if (typeToClear != null && !typeToClear.isEmpty()) {
                Cursor mc = null;
                try {
                    mc = db.rawQuery("SELECT id, is_fav, movie_cast, director, plot, genre, release_date, rating FROM channels WHERE stream_type = ? AND playlist_id = ?", new String[]{typeToClear, playlistId});
                    while (mc != null && mc.moveToNext()) {
                        String id = mc.getString(0);
                        int isFav = mc.getInt(1);
                        String cast = mc.getString(2);
                        String director = mc.getString(3);
                        String plot = mc.getString(4);
                        String genre = mc.getString(5);
                        String releaseDate = mc.getString(6);
                        String rating = mc.getString(7);
                        if (isFav == 1 || (cast != null && !cast.isEmpty()) || (director != null && !director.isEmpty())) {
                            cachedMeta.put(id, new String[]{String.valueOf(isFav), cast, director, plot, genre, releaseDate, rating});
                        }
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec préservation métadonnées chaînes/VOD", e);
                } finally {
                    if (mc != null) try { mc.close(); } catch (Exception ignored) {
                        // ignoré volontairement : fermeture du curseur SQLite
                    }
                }

                db.execSQL("DELETE FROM channels WHERE stream_type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
                try {
                    db.execSQL("DELETE FROM movie_actors WHERE stream_type = ? AND playlist_id = ?",
                            new String[]{typeToClear, playlistId});
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec nettoyage table movie_actors", e);
                }
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO channels (id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id, movie_cast, director, plot, genre, release_date, rating, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            SQLiteStatement actorStmt = null;
            try {
                actorStmt = db.compileStatement(
                        "INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type, playlist_id) VALUES (?, ?, ?, ?)");
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec préparation insertion movie_actors", e);
            }

            for (ChannelItem ch : channels) {
                String[] cached = cachedMeta.get(ch.id);
                boolean isFav = ch.isFav || (cached != null && "1".equals(cached[0]));
                String cast = (ch.cast != null && !ch.cast.isEmpty()) ? ch.cast : (cached != null && cached[1] != null ? cached[1] : "");
                String director = (ch.director != null && !ch.director.isEmpty()) ? ch.director : (cached != null && cached[2] != null ? cached[2] : "");
                String plot = (ch.plot != null && !ch.plot.isEmpty()) ? ch.plot : (cached != null && cached[3] != null ? cached[3] : "");
                String genre = (ch.genre != null && !ch.genre.isEmpty()) ? ch.genre : (cached != null && cached[4] != null ? cached[4] : "");
                String releaseDate = (ch.releaseDate != null && !ch.releaseDate.isEmpty()) ? ch.releaseDate : (cached != null && cached[5] != null ? cached[5] : "");
                String rating = (ch.rating != null && !ch.rating.isEmpty()) ? ch.rating : (cached != null && cached[6] != null ? cached[6] : "");
                String chPlId = (ch.playlistId != null && !ch.playlistId.isEmpty()) ? ch.playlistId : playlistId;

                stmt.bindString(1, ch.id != null ? ch.id : "");
                stmt.bindString(2, ch.name != null ? ch.name : "");
                stmt.bindLong(3, ch.num);
                stmt.bindString(4, ch.groupId != null ? ch.groupId : "");
                stmt.bindString(5, ch.groupName != null ? ch.groupName : "");
                stmt.bindString(6, ch.streamUrl != null ? ch.streamUrl : "");
                stmt.bindString(7, ch.streamType != null ? ch.streamType : "live");
                stmt.bindString(8, ch.logo != null ? ch.logo : "");
                stmt.bindLong(9, isFav ? 1 : 0);
                stmt.bindString(10, ch.resolution != null ? ch.resolution : "HD");
                stmt.bindLong(11, ch.isSeparator ? 1 : 0);
                stmt.bindString(12, ch.streamId != null ? ch.streamId : "");
                stmt.bindLong(13, ch.tvArchive);
                stmt.bindLong(14, ch.tvArchiveDuration);
                stmt.bindString(15, ch.epgChannelId != null ? ch.epgChannelId : "");
                stmt.bindString(16, cast);
                stmt.bindString(17, director);
                stmt.bindString(18, plot);
                stmt.bindString(19, genre);
                stmt.bindString(20, releaseDate);
                stmt.bindString(21, rating);
                stmt.bindString(22, chPlId);
                stmt.executeInsert();

                if (actorStmt != null && !cast.trim().isEmpty()) {
                    try {
                        String[] actors = cast.split("[,;/]");
                        for (String a : actors) {
                            String actorName = a.trim();
                            if (actorName.length() > 1) {
                                actorStmt.bindString(1, ch.id != null ? ch.id : "");
                                actorStmt.bindString(2, actorName);
                                actorStmt.bindString(3, ch.streamType != null ? ch.streamType : "vod");
                                actorStmt.bindString(4, chPlId);
                                actorStmt.executeInsert();
                            }
                        }
                    } catch (Exception e) {
                        LogSafe.w("KeoTV/KeoDatabase", "Échec insertion acteurs VOD", e);
                    }
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // Category count update
    public void updateCategoryCounts() {
        SQLiteDatabase db = getWritableDatabase();
        try {
            db.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0 AND channels.id NOT IN (SELECT channel_id FROM hidden_channels))");
        } catch (Throwable t) {
            db.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0)");
        }
    }

    // ===== Chaînes masquées =====
    private void refreshCategoryCount(SQLiteDatabase db, String groupId) {
        if (groupId == null) return;
        db.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0 AND channels.id NOT IN (SELECT channel_id FROM hidden_channels)) WHERE id = ?", new Object[]{groupId});
    }

    public void hideChannel(String channelId, String groupId) {
        if (channelId == null) return;
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR REPLACE INTO hidden_channels (channel_id, hidden_at) VALUES (?, ?)", new Object[]{channelId, System.currentTimeMillis()});
        refreshCategoryCount(db, groupId);
    }

    public void unhideChannel(String channelId) {
        if (channelId == null) return;
        SQLiteDatabase db = getWritableDatabase();
        String groupId = null;
        Cursor gc = null;
        try {
            gc = db.rawQuery("SELECT group_id FROM channels WHERE id = ?", new String[]{channelId});
            if (gc.moveToFirst()) groupId = gc.getString(0);
        } finally {
            if (gc != null) gc.close();
        }
        db.execSQL("DELETE FROM hidden_channels WHERE channel_id = ?", new Object[]{channelId});
        refreshCategoryCount(db, groupId);
    }

    public void unhideAllChannels() {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("DELETE FROM hidden_channels");
        updateCategoryCounts();
    }

    public int getHiddenChannelCount() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT COUNT(*) FROM hidden_channels", null);
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Throwable t) {
            return 0;
        } finally {
            if (c != null) c.close();
        }
    }

    public Set<String> getHiddenChannelIds() {
        Set<String> ids = new HashSet<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT channel_id FROM hidden_channels", null);
            while (c.moveToNext()) ids.add(c.getString(0));
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture des identifiants de chaînes masquées", t);
        } finally {
            if (c != null) c.close();
        }
        return ids;
    }

    // Retourne {id, nom, bouquet} pour chaque chaîne masquée (nom/bouquet vides si la chaîne n'est plus dans la playlist)
    public List<String[]> getHiddenChannels() {
        List<String[]> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT h.channel_id, c.name, c.group_name FROM hidden_channels h LEFT JOIN channels c ON c.id = h.channel_id ORDER BY c.name COLLATE NOCASE ASC", null);
            while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture liste des chaînes masquées", t);
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    // Counts
    public int getChannelCount(String streamType) {
        return getChannelCount(streamType, null);
    }

    public int getChannelCount(String streamType, String playlistFilterId) {
        SQLiteDatabase db = getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM channels WHERE is_separator = 0");
        List<String> args = new ArrayList<>();
        if (streamType != null) {
            sql.append(" AND stream_type = ?");
            args.add(streamType);
        }
        appendPlaylistFilter(sql, args, "", playlistFilterId);
        Cursor c = db.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }

    public int getCategoryCount(String type) {
        SQLiteDatabase db = getReadableDatabase();
        String sql = "SELECT COUNT(*) FROM categories";
        String[] args = null;
        if (type != null) {
            sql += " WHERE type = ?";
            args = new String[]{type};
        }
        Cursor c = db.rawQuery(sql, args);
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }

    // Settings
    public String getSetting(String key, String defValue) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT value FROM settings WHERE key = ?", new String[]{key});
        String val = defValue;
        if (c.moveToFirst()) val = c.getString(0);
        c.close();
        return val;
    }

    public void setSetting(String key, String value) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("key", key);
        cv.put("value", value);
        db.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }
}
