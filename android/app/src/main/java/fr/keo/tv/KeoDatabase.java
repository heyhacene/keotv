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

    private final KeoSettingsDao settingsDao = new KeoSettingsDao(this);
    private final KeoPlaylistDao playlistDao = new KeoPlaylistDao(this);
    private final KeoUserStateDao userStateDao = new KeoUserStateDao(this);
    private final KeoCatalogDao catalogDao = new KeoCatalogDao(this);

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
    static final String NOT_HIDDEN = " AND id NOT IN (SELECT channel_id FROM hidden_channels)";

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

    // Playlist queries
    public List<PlaylistItem> getAllPlaylists() {
        return playlistDao.getAllPlaylists();
    }

    public List<PlaylistItem> getEnabledPlaylists() {
        return playlistDao.getEnabledPlaylists();
    }

    public PlaylistItem getPlaylistById(String playlistId) {
        return playlistDao.getPlaylistById(playlistId);
    }

    public PlaylistItem getPlaylistForChannel(ChannelItem ch) {
        return playlistDao.getPlaylistForChannel(ch);
    }

    public PlaylistItem getActivePlaylist() {
        return playlistDao.getActivePlaylist();
    }

    public void savePlaylist(PlaylistItem pl) {
        playlistDao.savePlaylist(pl);
    }

    public void setPlaylistEnabled(String playlistId, boolean enabled) {
        playlistDao.setPlaylistEnabled(playlistId, enabled);
    }

    public void deletePlaylist(String playlistId) {
        playlistDao.deletePlaylist(playlistId);
    }

    public Map<String, int[]> getChannelCountsByPlaylist() {
        return playlistDao.getChannelCountsByPlaylist();
    }

    void appendPlaylistFilter(StringBuilder sql, List<String> args, String colPrefix, String playlistFilterId) {
        KeoPlaylistDao.appendPlaylistFilter(sql, args, colPrefix, playlistFilterId);
    }

    // Categories queries
    public List<CategoryItem> getCategories(String type, boolean includeFavs) {
        return getCategories(type, includeFavs, null);
    }

    public List<CategoryItem> getCategories(String type, boolean includeFavs, String playlistFilterId) {
        return catalogDao.getCategories(type, includeFavs, playlistFilterId);
    }

    public List<CategoryItem> getCategories(String type) {
        return getCategories(type, true, null);
    }

    public List<CategoryItem> getAllCategoriesForManager(String type) {
        return catalogDao.getAllCategoriesForManager(type);
    }

    public void updateCategoryOrder(String catId, int order) {
        catalogDao.updateCategoryOrder(catId, order);
    }

    public void swapCategoryOrder(String catId1, int order1, String catId2, int order2) {
        catalogDao.swapCategoryOrder(catId1, order1, catId2, order2);
    }

    public void toggleCategoryHidden(String catId, boolean hidden) {
        catalogDao.toggleCategoryHidden(catId, hidden);
    }

    public void resetCategoryOrder(String type) {
        catalogDao.resetCategoryOrder(type);
    }

    public void swapChannelOrder(String chId1, int num1, String chId2, int num2) {
        catalogDao.swapChannelOrder(chId1, num1, chId2, num2);
    }

    public int getForYouVodCount() {
        return getForYouVodCount(null);
    }

    public int getForYouVodCount(String playlistFilterId) {
        return userStateDao.getForYouVodCount(playlistFilterId);
    }

    public int getForYouSeriesCount() {
        return getForYouSeriesCount(null);
    }

    public int getForYouSeriesCount(String playlistFilterId) {
        return userStateDao.getForYouSeriesCount(playlistFilterId);
    }

    public List<ChannelItem> getForYouVod(Context context, int limit) {
        return getForYouVod(context, limit, null);
    }

    public List<ChannelItem> getForYouVod(Context context, int limit, String playlistFilterId) {
        return userStateDao.getForYouVod(context, limit, playlistFilterId);
    }

    public List<ChannelItem> getForYouSeries(Context context, int limit) {
        return getForYouSeries(context, limit, null);
    }

    public List<ChannelItem> getForYouSeries(Context context, int limit, String playlistFilterId) {
        return userStateDao.getForYouSeries(context, limit, playlistFilterId);
    }

    public List<CategoryItem> getReplayCategories() {
        return getReplayCategories(null);
    }

    public List<CategoryItem> getReplayCategories(String playlistFilterId) {
        return catalogDao.getReplayCategories(playlistFilterId);
    }

    public List<ChannelItem> getReplayChannelsByGroup(String groupId) {
        return catalogDao.getReplayChannelsByGroup(groupId);
    }

    // Channels queries
    public List<ChannelItem> getChannelsByGroup(String groupId) {
        return catalogDao.getChannelsByGroup(groupId);
    }

    public List<ChannelItem> getChannelsByGroupIncludeHidden(String groupId) {
        return catalogDao.getChannelsByGroupIncludeHidden(groupId);
    }

    public List<ChannelItem> getFavoriteChannels() {
        return getFavoriteChannels(null, null);
    }

    public List<ChannelItem> getFavoriteChannels(String typeFilter) {
        return getFavoriteChannels(typeFilter, null);
    }

    public List<ChannelItem> getFavoriteChannels(String typeFilter, String playlistFilterId) {
        return userStateDao.getFavoriteChannels(typeFilter, playlistFilterId);
    }

    public int getFavoriteCount() {
        return getFavoriteCount(null, null);
    }

    public int getFavoriteCount(String typeFilter) {
        return getFavoriteCount(typeFilter, null);
    }

    public int getFavoriteCount(String typeFilter, String playlistFilterId) {
        return userStateDao.getFavoriteCount(typeFilter, playlistFilterId);
    }

    public List<String> getFavoriteChannelIds() {
        return userStateDao.getFavoriteChannelIds();
    }

    public int restoreFavorites(List<String> favIds) {
        return userStateDao.restoreFavorites(favIds);
    }

    public List<String> getPendingFavoriteIds() {
        return userStateDao.getPendingFavoriteIds();
    }

    public List<String> getHiddenCategoryIds() {
        return userStateDao.getHiddenCategoryIds();
    }

    public List<String> getPendingHiddenCategoryIds() {
        return userStateDao.getPendingHiddenCategoryIds();
    }

    public void restoreHiddenCategories(List<String> catIds) {
        userStateDao.restoreHiddenCategories(catIds);
    }

    public void restoreHiddenChannels(List<String> chIds) {
        userStateDao.restoreHiddenChannels(chIds);
    }

    public void applyPendingCloudState() {
        userStateDao.applyPendingCloudState();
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
        userStateDao.toggleFavorite(channelId);
    }

    public void toggleFavorite(String channelId, boolean isFav) {
        userStateDao.toggleFavorite(channelId, isFav);
    }

    // High performance bulk inserts in atomic transaction with auto-schema repair
    public void bulkInsertCategories(List<CategoryItem> categories, String typeToClear) {
        bulkInsertCategories(categories, typeToClear, "active_xtream");
    }

    public void bulkInsertCategories(List<CategoryItem> categories, String typeToClear, String playlistId) {
        catalogDao.bulkInsertCategories(categories, typeToClear, playlistId);
    }

    public void bulkInsertChannels(List<ChannelItem> channels, String typeToClear) {
        bulkInsertChannels(channels, typeToClear, "active_xtream");
    }

    public void bulkInsertChannels(List<ChannelItem> channels, String typeToClear, String playlistId) {
        catalogDao.bulkInsertChannels(channels, typeToClear, playlistId);
    }

    // Category count update
    public void updateCategoryCounts() {
        catalogDao.updateCategoryCounts();
    }

    // ===== Chaînes masquées =====
    public void hideChannel(String channelId, String groupId) {
        userStateDao.hideChannel(channelId, groupId);
    }

    public void unhideChannel(String channelId) {
        userStateDao.unhideChannel(channelId);
    }

    public void unhideAllChannels() {
        userStateDao.unhideAllChannels();
    }

    public int getHiddenChannelCount() {
        return userStateDao.getHiddenChannelCount();
    }

    public Set<String> getHiddenChannelIds() {
        return userStateDao.getHiddenChannelIds();
    }

    // Retourne {id, nom, bouquet} pour chaque chaîne masquée (nom/bouquet vides si la chaîne n'est plus dans la playlist)
    public List<String[]> getHiddenChannels() {
        return userStateDao.getHiddenChannels();
    }

    // Counts
    public int getChannelCount(String streamType) {
        return getChannelCount(streamType, null);
    }

    public int getChannelCount(String streamType, String playlistFilterId) {
        return catalogDao.getChannelCount(streamType, playlistFilterId);
    }

    public int getCategoryCount(String type) {
        return catalogDao.getCategoryCount(type);
    }

    // Settings
    public String getSetting(String key, String defValue) {
        return settingsDao.getSetting(key, defValue);
    }

    public void setSetting(String key, String value) {
        settingsDao.setSetting(key, value);
    }
}
