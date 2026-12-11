package fr.keo.tv;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Real SQLite tests for {@link KeoDatabase} running on Robolectric.
 * Covers multi-playlist CRUD, per-playlist bulk inserts, transverse favorites,
 * channel/category hiding, cloud pending state reapplication, and scoped search.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeoDatabaseTest {

    private KeoDatabase db;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = new KeoDatabase(context);
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    private static KeoDatabase.PlaylistItem makePlaylist(String id, String name, String type, boolean enabled) {
        KeoDatabase.PlaylistItem pl = new KeoDatabase.PlaylistItem();
        pl.id = id;
        pl.name = name;
        pl.type = type;
        pl.serverUrl = "xtream".equals(type) ? "https://example.invalid:8443" : "";
        pl.username = "xtream".equals(type) ? "user_" + id : "";
        pl.password = "xtream".equals(type) ? "pass_" + id : "";
        pl.m3uUrl = "m3u".equals(type) ? "https://example.invalid/list.m3u" : "";
        pl.colorHex = "#38BDF8";
        pl.enabled = enabled;
        pl.sortOrder = 1;
        return pl;
    }

    private static KeoDatabase.CategoryItem makeCategory(String id, String name, String type, String playlistId) {
        KeoDatabase.CategoryItem cat = new KeoDatabase.CategoryItem(id, name, type, 0, 0);
        cat.playlistId = playlistId;
        return cat;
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
        ch.streamUrl = "https://example.invalid/stream/" + id;
        ch.logo = "";
        ch.streamId = id;
        ch.playlistId = playlistId;
        return ch;
    }

    @Test
    public void playlistLifecycleCrud() {
        KeoDatabase.PlaylistItem pl1 = makePlaylist("pl_1", "Offre Xtream", "xtream", true);
        KeoDatabase.PlaylistItem pl2 = makePlaylist("pl_2", "Offre M3U", "m3u", true);
        db.savePlaylist(pl1);
        db.savePlaylist(pl2);

        List<KeoDatabase.PlaylistItem> all = db.getAllPlaylists();
        assertEquals(2, all.size());
        assertEquals(2, db.getEnabledPlaylists().size());

        db.setPlaylistEnabled("pl_2", false);
        List<KeoDatabase.PlaylistItem> enabled = db.getEnabledPlaylists();
        assertEquals(1, enabled.size());
        assertEquals("pl_1", enabled.get(0).id);

        db.deletePlaylist("pl_2");
        assertEquals(1, db.getAllPlaylists().size());
        assertNotNull(db.getPlaylistById("pl_1"));
    }

    @Test
    public void bulkInsertMultiPlaylistAndCounts() {
        db.savePlaylist(makePlaylist("pl_1", "Xtream A", "xtream", true));
        db.savePlaylist(makePlaylist("pl_2", "M3U B", "m3u", true));

        List<KeoDatabase.CategoryItem> cats1 = Arrays.asList(
                makeCategory("pl_1_cat_news", "Info", "live", "pl_1")
        );
        List<KeoDatabase.CategoryItem> cats2 = Arrays.asList(
                makeCategory("pl_2_cat_vod", "Cinéma", "vod", "pl_2")
        );
        db.bulkInsertCategories(cats1, "live", "pl_1");
        db.bulkInsertCategories(cats2, "vod", "pl_2");

        List<KeoDatabase.ChannelItem> ch1 = Arrays.asList(
                makeChannel("pl_1_live_1", "France Info HD", "pl_1_cat_news", "Info", "live", "pl_1"),
                makeChannel("pl_1_live_2", "BFM TV HD", "pl_1_cat_news", "Info", "live", "pl_1")
        );
        List<KeoDatabase.ChannelItem> ch2 = Collections.singletonList(
                makeChannel("pl_2_vod_1", "Dune Part Two", "pl_2_cat_vod", "Cinéma", "vod", "pl_2")
        );
        db.bulkInsertChannels(ch1, "live", "pl_1");
        db.bulkInsertChannels(ch2, "vod", "pl_2");
        db.updateCategoryCounts();

        Map<String, int[]> counts = db.getChannelCountsByPlaylist();
        assertNotNull(counts.get("pl_1"));
        assertNotNull(counts.get("pl_2"));
        assertEquals(2, counts.get("pl_1")[0]);
        assertEquals(1, counts.get("pl_2")[1]);

        List<KeoDatabase.CategoryItem> livePl1 = db.getCategories("live", false, "pl_1");
        assertEquals(1, livePl1.size());
        assertEquals(2, livePl1.get(0).count);
        assertEquals(0, db.getCategories("live", false, "pl_2").size());
    }

    @Test
    public void favoritesAndTransverseVisibility() {
        db.savePlaylist(makePlaylist("pl_1", "Xtream A", "xtream", true));
        db.savePlaylist(makePlaylist("pl_2", "M3U B", "m3u", true));

        db.bulkInsertCategories(Collections.singletonList(makeCategory("g1", "TV", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertCategories(Collections.singletonList(makeCategory("g2", "TV 2", "live", "pl_2")), "live", "pl_2");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("pl_1_ch_1", "TF1", "g1", "TV", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("pl_2_ch_2", "Arte", "g2", "TV 2", "live", "pl_2")), "live", "pl_2");

        db.toggleFavorite("pl_1_ch_1", true);
        db.toggleFavorite("pl_2_ch_2", true);

        assertEquals(2, db.getFavoriteChannels(null, null).size());
        assertEquals(1, db.getFavoriteChannels(null, "pl_1").size());

        // Disabling pl_2 hides its favorites without deleting the favorite flag
        db.setPlaylistEnabled("pl_2", false);
        assertEquals(1, db.getFavoriteChannels(null, null).size());

        db.setPlaylistEnabled("pl_2", true);
        assertEquals(2, db.getFavoriteChannels(null, null).size());
    }

    @Test
    public void hideAndUnhideChannels() {
        db.savePlaylist(makePlaylist("pl_1", "Xtream A", "xtream", true));
        db.bulkInsertCategories(Collections.singletonList(makeCategory("g1", "Sport", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertChannels(Arrays.asList(
                makeChannel("c1", "Sport 1", "g1", "Sport", "live", "pl_1"),
                makeChannel("c2", "Sport 2", "g1", "Sport", "live", "pl_1")
        ), "live", "pl_1");

        assertEquals(2, db.getChannelsByGroup("g1").size());
        db.hideChannel("c1", "g1");
        assertEquals(1, db.getChannelsByGroup("g1").size());
        assertEquals(1, db.getHiddenChannelCount());

        db.unhideChannel("c1");
        assertEquals(2, db.getChannelsByGroup("g1").size());
        assertEquals(0, db.getHiddenChannelCount());
    }

    @Test
    public void cloudRestorePendingAndReapplyAfterSync() {
        db.savePlaylist(makePlaylist("pl_1", "Xtream A", "xtream", true));
        db.bulkInsertCategories(Collections.singletonList(makeCategory("cat_present", "General", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("ch_present", "France 2", "cat_present", "General", "live", "pl_1")
        ), "live", "pl_1");

        db.restoreFavorites(Arrays.asList("ch_present", "ch_future"));
        db.restoreHiddenCategories(Arrays.asList("cat_present", "cat_future"));

        assertTrue(db.getFavoriteChannelIds().contains("ch_present"));
        assertTrue(db.getPendingFavoriteIds().contains("ch_future"));
        assertTrue(db.getHiddenCategoryIds().contains("cat_present"));
        assertTrue(db.getPendingHiddenCategoryIds().contains("cat_future"));

        // Subsequent sync imports the previously missing channel & category
        db.bulkInsertCategories(Arrays.asList(
                makeCategory("cat_present", "General", "live", "pl_1"),
                makeCategory("cat_future", "Adulte", "live", "pl_1")
        ), "live", "pl_1");
        db.bulkInsertChannels(Arrays.asList(
                makeChannel("ch_present", "France 2", "cat_present", "General", "live", "pl_1"),
                makeChannel("ch_future", "France 3", "cat_present", "General", "live", "pl_1")
        ), "live", "pl_1");
        db.applyPendingCloudState();

        assertTrue(db.getFavoriteChannelIds().contains("ch_future"));
        assertTrue(db.getHiddenCategoryIds().contains("cat_future"));
        assertFalse(db.getPendingFavoriteIds().contains("ch_future"));
        assertFalse(db.getPendingHiddenCategoryIds().contains("cat_future"));
    }

    @Test
    public void searchChannelsPrefixAndPlaylistFilter() {
        db.savePlaylist(makePlaylist("pl_1", "Xtream A", "xtream", true));
        db.savePlaylist(makePlaylist("pl_2", "M3U B", "m3u", true));

        db.bulkInsertCategories(Collections.singletonList(makeCategory("g1", "TV", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertCategories(Collections.singletonList(makeCategory("g2", "TV", "live", "pl_2")), "live", "pl_2");
        db.bulkInsertCategories(Collections.singletonList(makeCategory("g3", "Films", "vod", "pl_1")), "vod", "pl_1");

        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("ch1", "TF1 HD", "g1", "TV", "live", "pl_1")), "live", "pl_1");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("ch2", "TF1 Séries Films", "g2", "TV", "live", "pl_2")), "live", "pl_2");
        db.bulkInsertChannels(Collections.singletonList(
                makeChannel("vod1", "TF1 Le Film", "g3", "Films", "vod", "pl_1")), "vod", "pl_1");

        List<KeoDatabase.ChannelItem> allTf1 = new ArrayList<>(db.searchChannels("TF1", "all", null));
        assertEquals(3, allTf1.size());
        assertEquals(2, db.searchChannels("TF1", "all", "pl_1").size());
        assertEquals(1, db.searchChannels("TF1", "vod", null).size());
        assertEquals(2, db.searchChannels("TF1", "live", null).size());
    }

    @Test
    public void savePlaylistPreservesEncryptedPrefixAndSurvivesLostKeyGracefully() {
        KeoDatabase.PlaylistItem pl = makePlaylist("pl_enc", "Offre Chiffrée", "xtream", true);
        String sealed = "enc_v1:lostKeyOrCorruptedPayloadSample==";
        pl.password = sealed;
        db.savePlaylist(pl);

        // Verify stored value in SQLite retains enc_v1: without double encryption
        android.database.Cursor c = db.getReadableDatabase().rawQuery(
                "SELECT password FROM playlists WHERE id = ?", new String[]{"pl_enc"});
        try {
            assertTrue(c.moveToFirst());
            String storedRaw = c.getString(0);
            assertTrue(SecureVault.isEncrypted(storedRaw));
            assertEquals(sealed, storedRaw);
        } finally {
            c.close();
        }

        // Verify reading back when Keystore key is unavailable never throws and returns empty string
        List<KeoDatabase.PlaylistItem> all = db.getAllPlaylists();
        assertEquals(1, all.size());
        assertEquals("", all.get(0).password);
    }
}
