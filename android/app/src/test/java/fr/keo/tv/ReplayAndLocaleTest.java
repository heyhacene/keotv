package fr.keo.tv;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for Replay URL classification/prioritization and AppLocale normalization.
 */
public class ReplayAndLocaleTest {

    @Test
    public void replayUrlTypeHandlesHttpColonWithoutMisclassification() {
        assertEquals("timeshift_ts_dash", PlayerActivity.getReplayUrlType(
                "http://panel.example.com:8080/timeshift/user/pass/60/2026-12-09-10-00/12345.ts"));
        assertEquals("timeshift_ts", PlayerActivity.getReplayUrlType(
                "https://panel.example.com/timeshift/user/pass/60/2026-12-09:10-00/12345.ts"));
        assertEquals("timeshift_m3u8", PlayerActivity.getReplayUrlType(
                "http://panel.example.com/timeshift/user/pass/60/2026-12-09:10-00/12345.m3u8"));
        assertEquals("streaming_php", PlayerActivity.getReplayUrlType(
                "http://panel.example.com/streaming/timeshift.php?username=u&password=p&stream=123&start=2026-12-09:10-00&duration=60"));
        assertEquals("root_php", PlayerActivity.getReplayUrlType(
                "http://panel.example.com/timeshift.php?username=u&password=p&stream=123&start=2026-12-09:10-00&duration=60"));
        assertEquals("epoch_ts", PlayerActivity.getReplayUrlType(
                "http://panel.example.com/timeshift/user/pass/60/1796810400/12345.ts"));
        assertEquals("epoch_m3u8", PlayerActivity.getReplayUrlType(
                "http://panel.example.com/timeshift/user/pass/60/1796810400/12345.m3u8"));
        assertEquals("flussonic", PlayerActivity.getReplayUrlType(
                "https://panel.example.com/live/user/pass/12345.m3u8?utc=1796810400&lutc=1796814000"));
    }

    @Test
    public void buildCatchupCandidateUrlsDeduplicatesAndPrioritizesPreferredType() {
        long startMs = 1796810400_000L;
        long stopMs = startMs + 3600_000L;
        List<String> urls = EpgReplayDialogs.buildCatchupCandidateUrls(
                "panel.example.com:8080/",
                "alice",
                "secret",
                "9876",
                "2026-12-09 10:00:00",
                startMs,
                stopMs,
                "streaming_php");

        assertFalse(urls.isEmpty());
        assertTrue(urls.get(0).startsWith("http://panel.example.com:8080/streaming/timeshift.php"));
        assertEquals("streaming_php", PlayerActivity.getReplayUrlType(urls.get(0)));

        Set<String> unique = new HashSet<>(urls);
        assertEquals(urls.size(), unique.size());
    }

    @Test
    public void buildCatchupCandidateUrlsHandlesMissingInputSafely() {
        assertTrue(EpgReplayDialogs.buildCatchupCandidateUrls("", "u", "p", "123", null, 1000L, 2000L, null).isEmpty());
        assertTrue(EpgReplayDialogs.buildCatchupCandidateUrls("http://host", "u", "p", "", null, 1000L, 2000L, null).isEmpty());

        List<String> fallbackDuration = EpgReplayDialogs.buildCatchupCandidateUrls(
                "https://tv.example.com", "u", "p", "42", null, 1796810400_000L, 0L, null);
        assertFalse(fallbackDuration.isEmpty());
        assertTrue(fallbackDuration.get(0).contains("/60/"));
    }

    @Test
    public void appLocaleNormalizeLang() {
        assertEquals("fr", AppLocale.normalizeLang("fr"));
        assertEquals("fr", AppLocale.normalizeLang("FR"));
        assertEquals("fr", AppLocale.normalizeLang("fr-FR"));
        assertEquals("en", AppLocale.normalizeLang("en"));
        assertEquals("en", AppLocale.normalizeLang("en-US"));
        assertEquals("en", AppLocale.normalizeLang("en_GB"));
        assertEquals("auto", AppLocale.normalizeLang("auto"));
        assertEquals("auto", AppLocale.normalizeLang(""));
        assertEquals("auto", AppLocale.normalizeLang(null));
        assertEquals("auto", AppLocale.normalizeLang("es"));
    }
}
