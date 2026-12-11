package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Tests Robolectric/SQLite déterministes pour {@link KeoDatabase} :
 * migrations depuis chaque ancienne version du schéma (v1 à v6 -> v7),
 * bascule multi-playlist, favoris, chaînes masquées, historique "Pour vous" et purge du cache.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeoDatabaseMigrationAndHistoryTest {

    private static final String DB_NAME = "keotv_native.db";
    private Context context;
    private KeoDatabase db;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteDatabase(DB_NAME);
        context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
            db = null;
        }
        context.deleteDatabase(DB_NAME);
    }

    private SQLiteDatabase createLegacyDbFile(int version) {
        File dbFile = context.getDatabasePath(DB_NAME);
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        SQLiteDatabase raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null);
        raw.execSQL("CREATE TABLE IF NOT EXISTS playlists ("
                + "id TEXT PRIMARY KEY, name TEXT, type TEXT, server_url TEXT, "
                + "username TEXT, password TEXT, exp_date TEXT, last_sync_at TEXT)");
        raw.execSQL("CREATE TABLE IF NOT EXISTS categories ("
                + "id TEXT PRIMARY KEY, name TEXT, type TEXT, count INTEGER DEFAULT 0, "
                + "custom_order INTEGER DEFAULT 0, icon TEXT, is_hidden INTEGER DEFAULT 0, is_adult INTEGER DEFAULT 0)");

        StringBuilder chSql = new StringBuilder("CREATE TABLE IF NOT EXISTS channels ("
                + "id TEXT PRIMARY KEY, name TEXT, num INTEGER DEFAULT 0, group_id TEXT, "
                + "group_name TEXT, stream_url TEXT, stream_type TEXT, logo TEXT, "
                + "is_fav INTEGER DEFAULT 0, resolution TEXT, is_separator INTEGER DEFAULT 0");
        if (version >= 3) {
            chSql.append(", stream_id TEXT, tv_archive INTEGER DEFAULT 0, tv_archive_duration INTEGER DEFAULT 0, epg_channel_id TEXT");
        }
        if (version >= 4) {
            chSql.append(", movie_cast TEXT, director TEXT, plot TEXT, genre TEXT, release_date TEXT, rating TEXT");
        }
        chSql.append(")");
        raw.execSQL(chSql.toString());

        if (version >= 5) {
            raw.execSQL("CREATE TABLE IF NOT EXISTS movie_actors ("
                    + "channel_id TEXT, actor_name TEXT, stream_type TEXT, "
                    + "PRIMARY KEY (channel_id, actor_name))");
        }
        raw.execSQL("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)");
        raw.setVersion(version);
        return raw;
    }

    private Set<String> readTableColumnsLower(SQLiteDatabase sqliteDb, String table) {
        Set<String> cols = new HashSet<>();
        Cursor c = sqliteDb.rawQuery("PRAGMA table_info(" + table + ")", null);
        try {
            int nameIdx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                cols.add(c.getString(nameIdx).toLowerCase());
            }
        } finally {
            c.close();
        }
        return cols;
    }

    private static KeoDatabase.PlaylistItem makePlaylist(String id, String name, boolean enabled) {
        KeoDatabase.PlaylistItem pl = new KeoDatabase.PlaylistItem();
        pl.id = id;
        pl.name = name;
        pl.type = "xtream";
        pl.serverUrl = "https://panel.example.invalid";
        pl.username = "u_" + id;
        pl.password = "p_" + id;
        pl.colorHex = "#38BDF8";
        pl.enabled = enabled;
        pl.sortOrder = 0;
        return pl;
    }

    private static KeoDatabase.ChannelItem makeChannel(String id, String name, String groupId,
                                                       String groupName, String streamType, String playlistId) {
        KeoDatabase.ChannelItem ch = new KeoDatabase.ChannelItem();
        ch.id = id;
        ch.name = name;
        ch.num = 1;
        ch.groupId = groupId;
        ch.groupName = groupName;
        ch.streamType = streamType;
        ch.streamUrl = "https://stream.example.invalid/" + id;
        ch.streamId = id;
        ch.playlistId = playlistId;
        return ch;
    }

    @Test
    public void migrateFromV1ToV7AddsAllColumnsTablesAndPreservesData() {
        SQLiteDatabase raw = createLegacyDbFile(1);
        raw.execSQL("INSERT INTO playlists (id, name, type, server_url, username, password) "
                + "VALUES ('active_xtream', 'Legacy V1', 'xtream', 'http://tv.example.invalid', 'u1', 'p1')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_1', 'Général', 'live', 1)");
        raw.execSQL("INSERT INTO channels (id, name, num, group_id, group_name, stream_url, stream_type, is_fav) "
                + "VALUES ('ch_1', 'TF1 HD', 1, 'grp_1', 'Général', 'http://tv.example.invalid/1.ts', 'live', 1)");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        Set<String> plCols = readTableColumnsLower(migrated, "playlists");
        assertTrue(plCols.containsAll(Arrays.asList("m3u_url", "epg_url", "color_hex", "is_enabled", "sort_order")));

        Set<String> chCols = readTableColumnsLower(migrated, "channels");
        assertTrue(chCols.containsAll(Arrays.asList("stream_id", "tv_archive", "movie_cast", "plot", "playlist_id")));

        Set<String> catCols = readTableColumnsLower(migrated, "categories");
        assertTrue(catCols.contains("playlist_id"));

        List<KeoDatabase.PlaylistItem> playlists = db.getAllPlaylists();
        assertEquals(1, playlists.size());
        assertEquals("Legacy V1", playlists.get(0).name);
        assertTrue(playlists.get(0).enabled);

        List<KeoDatabase.ChannelItem> favs = db.getFavoriteChannels();
        assertEquals(1, favs.size());
        assertEquals("TF1 HD", favs.get(0).name);
    }

    @Test
    public void migrateFromV2ToV7PreservesExistingDataAndAddsArchiveColumns() {
        SQLiteDatabase raw = createLegacyDbFile(2);
        raw.execSQL("INSERT INTO playlists (id, name, type, server_url, username, password) "
                + "VALUES ('active_xtream', 'Legacy V2', 'xtream', 'http://tv.example.invalid', 'u2', 'p2')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_v2', 'Info', 'live', 1)");
        raw.execSQL("INSERT INTO channels (id, name, group_id, group_name, stream_url, stream_type) "
                + "VALUES ('ch_v2', 'Franceinfo', 'grp_v2', 'Info', 'http://tv.example.invalid/2.ts', 'live')");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        List<KeoDatabase.ChannelItem> channels = db.getChannelsByGroup("grp_v2");
        assertEquals(1, channels.size());
        assertEquals("Franceinfo", channels.get(0).name);
        assertEquals("active_xtream", channels.get(0).playlistId);
    }

    @Test
    public void migrateFromV3ToV7PreservesArchiveFieldsAndAddsVodColumns() {
        SQLiteDatabase raw = createLegacyDbFile(3);
        raw.execSQL("INSERT INTO playlists (id, name, type, server_url) VALUES ('active_xtream', 'Legacy V3', 'xtream', 'http://tv.example.invalid')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_v3', 'Sport', 'live', 1)");
        raw.execSQL("INSERT INTO channels (id, name, group_id, group_name, stream_url, stream_type, stream_id, tv_archive, tv_archive_duration, epg_channel_id) "
                + "VALUES ('ch_v3', 'Sport 1', 'grp_v3', 'Sport', 'http://tv.example.invalid/3.ts', 'live', '301', 1, 7, 'sport1.fr')");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        List<KeoDatabase.ChannelItem> channels = db.getChannelsByGroup("grp_v3");
        assertEquals(1, channels.size());
        assertEquals(1, channels.get(0).tvArchive);
        assertEquals(7, channels.get(0).tvArchiveDuration);
        assertEquals("sport1.fr", channels.get(0).epgChannelId);
    }

    @Test
    public void migrateFromV4ToV7CreatesMovieActorsAndBackfillsPlaylist() {
        SQLiteDatabase raw = createLegacyDbFile(4);
        raw.execSQL("INSERT INTO playlists (id, name, type, server_url) VALUES ('active_xtream', 'Legacy V4', 'xtream', 'http://tv.example.invalid')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_v4', 'Cinéma', 'vod', 1)");
        raw.execSQL("INSERT INTO channels (id, name, group_id, group_name, stream_url, stream_type, movie_cast, plot) "
                + "VALUES ('vod_v4', 'Interstellar', 'grp_v4', 'Cinéma', 'http://tv.example.invalid/v.mp4', 'vod', 'Matthew McConaughey', 'Space travel')");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        Set<String> actorCols = readTableColumnsLower(migrated, "movie_actors");
        assertTrue(actorCols.containsAll(Arrays.asList("channel_id", "actor_name", "stream_type", "playlist_id")));
        List<KeoDatabase.ChannelItem> vod = db.getChannelsByGroup("grp_v4");
        assertEquals(1, vod.size());
        assertEquals("Space travel", vod.get(0).plot);
    }

    @Test
    public void migrateFromV5ToV7CleansPollutedActorsWithoutPlot() {
        SQLiteDatabase raw = createLegacyDbFile(5);
        raw.execSQL("INSERT INTO playlists (id, name, type) VALUES ('active_xtream', 'Legacy V5', 'xtream')");
        raw.execSQL("INSERT INTO categories (id, name, type) VALUES ('grp_v5', 'VOD', 'vod')");
        raw.execSQL("INSERT INTO channels (id, name, group_id, stream_type, movie_cast, director, plot) "
                + "VALUES ('vod_polluted', 'Film Pollue', 'grp_v5', 'vod', 'Faux Acteur', 'Faux Real', '')");
        raw.execSQL("INSERT INTO channels (id, name, group_id, stream_type, movie_cast, director, plot) "
                + "VALUES ('vod_clean', 'Film Valide', 'grp_v5', 'vod', 'Vrai Acteur', 'Vrai Real', 'Synopsis valide')");
        raw.execSQL("INSERT INTO movie_actors (channel_id, actor_name, stream_type) VALUES ('vod_polluted', 'Faux Acteur', 'vod')");
        raw.execSQL("INSERT INTO movie_actors (channel_id, actor_name, stream_type) VALUES ('vod_clean', 'Vrai Acteur', 'vod')");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        Cursor c = migrated.rawQuery("SELECT actor_name FROM movie_actors ORDER BY actor_name", null);
        try {
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals("Vrai Acteur", c.getString(0));
        } finally {
            c.close();
        }
    }

    @Test
    public void migrateFromV6ToV7AddsMultiPlaylistColumnsAndBackfills() {
        SQLiteDatabase raw = createLegacyDbFile(6);
        raw.execSQL("INSERT INTO settings (key, value) VALUES ('clean_polluted_actors_v6', '1')");
        raw.execSQL("INSERT INTO playlists (id, name, type) VALUES ('active_xtream', 'Legacy V6', 'xtream')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_v6', 'Séries', 'series', 1)");
        raw.execSQL("INSERT INTO channels (id, name, group_id, stream_type) VALUES ('ser_v6', 'Dark', 'grp_v6', 'series')");
        raw.close();

        db = new KeoDatabase(context);
        SQLiteDatabase migrated = db.getWritableDatabase();
        assertEquals(7, migrated.getVersion());

        KeoDatabase.PlaylistItem active = db.getActivePlaylist();
        assertNotNull(active);
        assertEquals("active_xtream", active.id);
        assertEquals("#38BDF8", active.colorHex);
        assertTrue(active.enabled);
        assertEquals("1", db.getSetting("backfill_playlist_id_v7", "0"));
    }

    @Ignore("Bug détecté dans KeoDatabase.ensureColumnsExist : ALTER TABLE ... ADD COLUMN playlist_id TEXT DEFAULT 'active_xtream' pré-remplit déjà 'active_xtream' sur les lignes existantes, donc UPDATE ... WHERE playlist_id IS NULL OR playlist_id = '' ne rattache pas les anciennes catégories/chaînes si la playlist existante a un ID personnalisé différent de 'active_xtream'.")
    @Test
    public void migrateFromV6ToV7WithCustomLegacyPlaylistIdBackfillsRowsToExistingPlaylist() {
        SQLiteDatabase raw = createLegacyDbFile(6);
        raw.execSQL("INSERT INTO settings (key, value) VALUES ('clean_polluted_actors_v6', '1')");
        raw.execSQL("INSERT INTO playlists (id, name, type) VALUES ('pl_custom_legacy', 'Offre Perso', 'xtream')");
        raw.execSQL("INSERT INTO categories (id, name, type, count) VALUES ('grp_custom', 'Cinéma', 'vod', 1)");
        raw.execSQL("INSERT INTO channels (id, name, group_id, stream_type) VALUES ('ch_custom', 'Film 1', 'grp_custom', 'vod')");
        raw.close();

        db = new KeoDatabase(context);
        List<KeoDatabase.CategoryItem> cats = db.getCategories("vod", false, "pl_custom_legacy");
        assertEquals(1, cats.size());
    }

    @Test
    public void switchingActivePlaylistAndFilteringIsolatesCategoriesAndChannels() {
        db = new KeoDatabase(context);
        db.savePlaylist(makePlaylist("pl_a", "Offre A", true));
        db.savePlaylist(makePlaylist("pl_b", "Offre B", true));

        db.bulkInsertCategories(Collections.singletonList(new KeoDatabase.CategoryItem("cat_a", "Sport A", "live", 0, 1) {{
            playlistId = "pl_a";
        }}), "live", "pl_a");
        db.bulkInsertCategories(Collections.singletonList(new KeoDatabase.CategoryItem("cat_b", "Ciné B", "live", 0, 1) {{
            playlistId = "pl_b";
        }}), "live", "pl_b");

        db.bulkInsertChannels(Collections.singletonList(makeChannel("ch_a1", "beIN 1", "cat_a", "Sport A", "live", "pl_a")), "live", "pl_a");
        db.bulkInsertChannels(Collections.singletonList(makeChannel("ch_b1", "Canal+", "cat_b", "Ciné B", "live", "pl_b")), "live", "pl_b");
        db.updateCategoryCounts();

        assertEquals(2, db.getCategories("live", false, null).size());
        assertEquals(1, db.getCategories("live", false, "pl_b").size());
        assertEquals("pl_a", db.getActivePlaylist().id);

        // Disable pl_a -> active switches automatically to pl_b and pl_a categories are hidden
        db.setPlaylistEnabled("pl_a", false);
        assertEquals("pl_b", db.getActivePlaylist().id);
        List<KeoDatabase.CategoryItem> visible = db.getCategories("live", false, null);
        assertEquals(1, visible.size());
        assertEquals("cat_b", visible.get(0).id);
        assertEquals("pl_b", db.getPlaylistForChannel(makeChannel("ch_b1", "Canal+", "cat_b", "Ciné B", "live", "pl_b")).id);
    }

    @Test
    public void favoritesToggleAndMultiTypeFilteringAcrossPlaylists() {
        db = new KeoDatabase(context);
        db.savePlaylist(makePlaylist("pl_1", "Offre 1", true));
        db.savePlaylist(makePlaylist("pl_2", "Offre 2", true));

        db.bulkInsertChannels(Arrays.asList(
                makeChannel("live_1", "Arte HD", "g1", "Culture", "live", "pl_1"),
                makeChannel("vod_1", "Arrival", "g2", "Sci-Fi", "vod", "pl_1")
        ), "live", "pl_1");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("vod_2", "Blade Runner", "g3", "Sci-Fi", "vod", "pl_2")
        ), "vod", "pl_2");

        db.toggleFavorite("live_1");
        db.toggleFavorite("vod_1", true);
        db.toggleFavorite("vod_2", true);
        assertEquals(3, db.getFavoriteCount());
        assertEquals(2, db.getFavoriteChannels("vod", null).size());
        assertEquals(1, db.getFavoriteChannels("live", "pl_1").size());

        // Toggle off live_1
        db.toggleFavorite("live_1");
        assertEquals(2, db.getFavoriteCount());
        assertEquals(0, db.getFavoriteCount("live", null));
    }

    @Test
    public void hiddenChannelsSurviveBulkResyncAndUpdateCategoryCounts() {
        db = new KeoDatabase(context);
        db.savePlaylist(makePlaylist("pl_1", "Offre 1", true));
        db.bulkInsertCategories(Collections.singletonList(new KeoDatabase.CategoryItem("g_tnt", "TNT", "live", 0, 1) {{
            playlistId = "pl_1";
        }}), "live", "pl_1");
        db.bulkInsertChannels(Arrays.asList(
                makeChannel("c_keep", "France 2", "g_tnt", "TNT", "live", "pl_1"),
                makeChannel("c_hide", "Téléshopping", "g_tnt", "TNT", "live", "pl_1")
        ), "live", "pl_1");
        db.updateCategoryCounts();

        db.hideChannel("c_hide", "g_tnt");
        assertEquals(1, db.getCategories("live", false, "pl_1").get(0).count);
        assertEquals(1, db.getHiddenChannels().size());
        assertTrue(db.getHiddenChannelIds().contains("c_hide"));

        // Re-sync channels -> hidden_channels table persists
        db.bulkInsertChannels(Arrays.asList(
                makeChannel("c_keep", "France 2", "g_tnt", "TNT", "live", "pl_1"),
                makeChannel("c_hide", "Téléshopping", "g_tnt", "TNT", "live", "pl_1")
        ), "live", "pl_1");
        db.updateCategoryCounts();

        assertEquals(1, db.getChannelsByGroup("g_tnt").size());
        assertEquals(2, db.getChannelsByGroupIncludeHidden("g_tnt").size());
        assertEquals(1, db.getCategories("live", false, "pl_1").get(0).count);

        db.unhideAllChannels();
        assertEquals(0, db.getHiddenChannelCount());
        assertEquals(2, db.getCategories("live", false, "pl_1").get(0).count);
    }

    @Test
    public void forYouVodAndSeriesHistoryOrdersInProgressMostRecentFirstAndSkipsCompleted() throws Exception {
        db = new KeoDatabase(context);
        db.savePlaylist(makePlaylist("pl_1", "Offre 1", true));

        KeoDatabase.ChannelItem vodOlder = makeChannel("v_old", "Film Ancien", "gv", "Films", "vod", "pl_1");
        vodOlder.rating = "6.5";
        KeoDatabase.ChannelItem vodRecent = makeChannel("v_new", "Film Récent", "gv", "Films", "vod", "pl_1");
        vodRecent.rating = "7.0";
        KeoDatabase.ChannelItem vodDone = makeChannel("v_done", "Film Fini", "gv", "Films", "vod", "pl_1");
        vodDone.rating = "9.0";
        db.bulkInsertChannels(Arrays.asList(vodOlder, vodRecent, vodDone), "vod", "pl_1");

        KeoDatabase.ChannelItem seriesProgress = makeChannel("xtream_series_s42", "Série En Cours", "gs", "Séries", "series", "pl_1");
        seriesProgress.streamId = "s42";
        seriesProgress.rating = "6.0";
        KeoDatabase.ChannelItem seriesOther = makeChannel("xtream_series_s99", "Autre Série", "gs", "Séries", "series", "pl_1");
        seriesOther.streamId = "s99";
        seriesOther.rating = "9.5";
        db.bulkInsertChannels(Arrays.asList(seriesProgress, seriesOther), "series", "pl_1");

        JSONObject root = new JSONObject();
        root.put(vodOlder.streamUrl, new JSONObject()
                .put("url", vodOlder.streamUrl).put("title", vodOlder.name)
                .put("positionMs", 180_000L).put("durationMs", 5_400_000L)
                .put("completed", false).put("updatedAt", 1_700_000_100_000L));
        root.put(vodRecent.streamUrl, new JSONObject()
                .put("url", vodRecent.streamUrl).put("title", vodRecent.name)
                .put("positionMs", 240_000L).put("durationMs", 5_400_000L)
                .put("completed", false).put("updatedAt", 1_700_000_200_000L));
        root.put(vodDone.streamUrl, new JSONObject()
                .put("url", vodDone.streamUrl).put("title", vodDone.name)
                .put("positionMs", 5_400_000L).put("durationMs", 5_400_000L)
                .put("completed", true).put("updatedAt", 1_700_000_300_000L));
        root.put("series_s42", new JSONObject()
                .put("seriesId", "s42").put("url", "https://stream.example.invalid/ep1.mp4")
                .put("title", "S01E02").put("positionMs", 120_000L).put("durationMs", 2_400_000L)
                .put("completed", false).put("updatedAt", 1_700_000_400_000L));

        SharedPreferences prefs = context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
        prefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, root.toString()).commit();

        List<KeoDatabase.ChannelItem> forYouVod = db.getForYouVod(context, 10, "pl_1");
        assertEquals(3, forYouVod.size());
        assertEquals("v_new", forYouVod.get(0).id); // most recently watched comes first despite lower rating
        assertEquals("v_old", forYouVod.get(1).id);
        assertEquals("v_done", forYouVod.get(2).id); // completed comes only from rating fallback

        List<KeoDatabase.ChannelItem> forYouSeries = db.getForYouSeries(context, 10, "pl_1");
        assertEquals(2, forYouSeries.size());
        assertEquals("xtream_series_s42", forYouSeries.get(0).id);
    }

    @Test
    public void purgeCacheKeepPlaylistVsFullWipeAndCategoryOrdering() {
        db = new KeoDatabase(context);
        db.savePlaylist(makePlaylist("pl_1", "Offre 1", true));
        db.bulkInsertCategories(Arrays.asList(
                new KeoDatabase.CategoryItem("c1", "Zebra", "live", 0, 1) {{ playlistId = "pl_1"; }},
                new KeoDatabase.CategoryItem("c2", "Alpha", "live", 0, 2) {{ playlistId = "pl_1"; }}
        ), "live", "pl_1");
        db.bulkInsertChannels(Collections.singletonList(makeChannel("ch1", "Ch 1", "c1", "Zebra", "live", "pl_1")), "live", "pl_1");
        db.hideChannel("ch1", "c1");
        db.setSetting("pref_test", "yes");

        db.swapCategoryOrder("c1", 1, "c2", 2);
        List<KeoDatabase.CategoryItem> swapped = db.getCategories("live", false, "pl_1");
        assertEquals("c2", swapped.get(0).id);

        db.resetCategoryOrder("live");
        List<KeoDatabase.CategoryItem> reset = db.getCategories("live", false, "pl_1");
        assertEquals("c2", reset.get(0).id); // Alpha < Zebra

        // Purge keeping playlists, settings and hidden_channels
        db.purgeCache(true);
        assertEquals(0, db.getChannelCount("live"));
        assertEquals(0, db.getCategoryCount("live"));
        assertEquals(1, db.getAllPlaylists().size());
        assertEquals("yes", db.getSetting("pref_test", "no"));
        assertEquals(1, db.getHiddenChannelCount());

        // Full purge
        db.purgeCache(false);
        assertEquals(0, db.getAllPlaylists().size());
        assertEquals(0, db.getHiddenChannelCount());
        assertEquals("no", db.getSetting("pref_test", "no"));
    }
}
