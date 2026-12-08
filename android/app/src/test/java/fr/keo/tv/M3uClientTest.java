package fr.keo.tv;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class M3uClientTest {

    @Test
    public void parseM3uContentSeparatesLiveAndVodAndPrefixesIds() {
        String sample = "#EXTM3U url-tvg=\"https://epg.example.com/guide.xml.gz\"\n"
                + "#EXTINF:-1 tvg-id=\"tf1.fr\" tvg-logo=\"https://img.example/tf1.png\" group-title=\"FR | Généraliste\",TF1 FHD\n"
                + "http://stream.example.com/live/tf1.m3u8\n"
                + "#EXTINF:-1 tvg-id=\"cplus.fr\" group-title=\"FR | Cinéma\",Canal+ UHD\n"
                + "https://stream.example.com/live/cplus.ts\n"
                + "#EXTINF:-1 group-title=\"Films Action\",Inception (2010)\n"
                + "https://vod.example.com/movie/inception.mkv\n"
                + "#EXTINF:-1 group-title=\"Separateurs\",--- SEPARATEUR ---\n"
                + "http://stream.example.com/sep.ts\n";

        M3uClient.ParseResult res = M3uClient.parseM3uContent(sample, "pl_m3u_1");
        assertEquals("https://epg.example.com/guide.xml.gz", res.detectedEpgUrl);
        assertEquals(2, res.liveChannels.size());
        assertEquals(2, res.liveCategories.size());
        assertEquals(1, res.vodChannels.size());
        assertEquals(1, res.vodCategories.size());

        KeoDatabase.ChannelItem tf1 = res.liveChannels.get(0);
        assertEquals("TF1 FHD", tf1.name);
        assertEquals("FHD", tf1.resolution);
        assertEquals("tf1.fr", tf1.epgChannelId);
        assertEquals("https://img.example/tf1.png", tf1.logo);
        assertEquals("live", tf1.streamType);
        assertEquals("pl_m3u_1", tf1.playlistId);
        assertTrue(tf1.id.startsWith("pl_pl_m3u_1_m3u_live_"));
        assertTrue(tf1.groupId.startsWith("pl_pl_m3u_1_m3u_grp_live_"));

        KeoDatabase.ChannelItem cplus = res.liveChannels.get(1);
        assertEquals("4K", cplus.resolution);

        KeoDatabase.ChannelItem vod = res.vodChannels.get(0);
        assertEquals("Inception (2010)", vod.name);
        assertEquals("vod", vod.streamType);
        assertTrue(vod.id.startsWith("pl_pl_m3u_1_m3u_vod_"));

        // Deterministic IDs across re-parses
        M3uClient.ParseResult res2 = M3uClient.parseM3uContent(sample, "pl_m3u_1");
        assertEquals(tf1.id, res2.liveChannels.get(0).id);
        assertEquals(tf1.groupId, res2.liveChannels.get(0).groupId);
    }

    @Test
    public void parseXmltvExtractsProgramsAndFiltersWindow() throws Exception {
        long nowSec = System.currentTimeMillis() / 1000L;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMddHHmmss +0000", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));

        String curStart = fmt.format(new Date((nowSec - 600L) * 1000L));
        String curStop = fmt.format(new Date((nowSec + 1800L) * 1000L));
        String nextStart = fmt.format(new Date((nowSec + 1800L) * 1000L));
        String nextStop = fmt.format(new Date((nowSec + 5400L) * 1000L));
        String staleStart = fmt.format(new Date((nowSec - 200000L) * 1000L));
        String staleStop = fmt.format(new Date((nowSec - 190000L) * 1000L));

        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"" + staleStart + "\" stop=\"" + staleStop + "\" channel=\"TF1.fr\">\n"
                + "    <title>Ancienne émission</title>\n"
                + "  </programme>\n"
                + "  <programme start=\"" + curStart + "\" stop=\"" + curStop + "\" channel=\"TF1.fr\">\n"
                + "    <title>Journal de 20h</title>\n"
                + "    <desc>Édition du soir</desc>\n"
                + "  </programme>\n"
                + "  <programme start=\"" + nextStart + "\" stop=\"" + nextStop + "\" channel=\"TF1.fr\">\n"
                + "    <title>Film du Soir</title>\n"
                + "  </programme>\n"
                + "</tv>";

        Map<String, List<XtreamClient.EpgProgram>> map = M3uClient.parseXmltvString(xml, nowSec - 3600L, nowSec + 7200L);
        List<XtreamClient.EpgProgram> tf1Progs = map.get("tf1.fr");
        assertNotNull(tf1Progs);
        assertEquals(2, tf1Progs.size());
        assertEquals("Journal de 20h", tf1Progs.get(0).title);
        assertEquals("Édition du soir", tf1Progs.get(0).desc);
        assertEquals(40, tf1Progs.get(0).durationMinutes);
        assertEquals("Film du Soir", tf1Progs.get(1).title);
        assertFalse(tf1Progs.get(0).start.isEmpty());
    }
}
