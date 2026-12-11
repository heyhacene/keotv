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
    private final KeoVodSearchDao vodSearchDao = new KeoVodSearchDao(this);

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

    public void invalidateVodCatalogCache() {
        vodSearchDao.invalidateVodCatalogCache();
    }

    public void warmUpSearchIndexAsync() {
        vodSearchDao.warmUpSearchIndexAsync();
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

    public List<ChannelItem> searchChannels(String query, String streamType) {
        return searchChannels(query, streamType, null);
    }

    public List<ChannelItem> searchChannels(String query, String streamType, String playlistFilterId) {
        return vodSearchDao.searchChannels(query, streamType, playlistFilterId);
    }

    public List<ChannelItem> searchChannelsByPersonName(String fullPersonName, String streamType) {
        return vodSearchDao.searchChannelsByPersonName(fullPersonName, streamType);
    }

    public static void registerTitleYear(Map<String, Set<Integer>> map, String rawTitle, int year) {
        KeoTitleNormalizer.registerTitleYear(map, rawTitle, year);
    }

    public List<ChannelItem> searchChannelsByTitles(List<String> titles, String streamType) {
        return searchChannelsByTitles(titles, null, streamType);
    }

    public List<ChannelItem> searchChannelsByTitles(List<String> titles, Map<String, Set<Integer>> normTitleYears, String streamType) {
        return vodSearchDao.searchChannelsByTitles(titles, normTitleYears, streamType);
    }

    public void indexPersonForChannels(List<ChannelItem> items, String personName, boolean asDirector, boolean asActor) {
        vodSearchDao.indexPersonForChannels(items, personName, asDirector, asActor);
    }

    public void saveActorsForChannel(SQLiteDatabase db, String channelId, String cast, String streamType) {
        vodSearchDao.saveActorsForChannel(db, channelId, cast, streamType);
    }

    public void updateChannelMetadataInMemoryOnly(String id, String cast, String director) {
        vodSearchDao.updateChannelMetadataInMemoryOnly(id, cast, director);
    }

    public void updateChannelMetadata(String id, String cast, String director, String plot, String genre, String releaseDate, String rating) {
        vodSearchDao.updateChannelMetadata(id, cast, director, plot, genre, releaseDate, rating);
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
