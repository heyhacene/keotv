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

    @Test
    public void ensureArchiveDaysCoverageFillsMissingDaysAndKeepsRealPrograms() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 14);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        long nowMs = cal.getTimeInMillis();
        long nowSec = nowMs / 1000L;

        XtreamClient.EpgProgram p1 = new XtreamClient.EpgProgram();
        p1.id = "real_today_1";
        p1.title = "Journal TV";
        p1.startTimestamp = nowSec - 7200L;
        p1.stopTimestamp = nowSec - 3600L;
        p1.startMs = p1.startTimestamp * 1000L;
        p1.stopMs = p1.stopTimestamp * 1000L;

        // Future program must be excluded by ensureArchiveDaysCoverage
        XtreamClient.EpgProgram future = new XtreamClient.EpgProgram();
        future.id = "future_prog";
        future.title = "Emission future";
        future.startTimestamp = nowSec + 3600L;
        future.stopTimestamp = nowSec + 7200L;
        future.startMs = future.startTimestamp * 1000L;
        future.stopMs = future.stopTimestamp * 1000L;

        List<XtreamClient.EpgProgram> out = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Arrays.asList(p1, future), 7, nowMs);

        assertFalse(out.isEmpty());
        java.text.SimpleDateFormat dayFmt = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        Set<String> coveredDays = new HashSet<>();
        boolean foundReal = false;
        boolean foundFuture = false;
        for (XtreamClient.EpgProgram prog : out) {
            assertTrue(prog.hasArchive);
            assertTrue(prog.stopTimestamp <= nowSec);
            coveredDays.add(dayFmt.format(new java.util.Date(prog.startTimestamp * 1000L)));
            if ("real_today_1".equals(prog.id)) foundReal = true;
            if ("future_prog".equals(prog.id)) foundFuture = true;
        }
        assertTrue(foundReal);
        assertFalse(foundFuture);
        assertEquals(7, coveredDays.size());
    }
}
