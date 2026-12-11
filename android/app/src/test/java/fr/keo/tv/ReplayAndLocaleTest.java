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

        List<String> defaultOrder = EpgReplayDialogs.buildCatchupCandidateUrls(
                "panel.example.com:8080/",
                "alice",
                "secret",
                "9876",
                "2026-12-09 10:00:00",
                startMs,
                stopMs,
                null);
        assertEquals("flussonic", PlayerActivity.getReplayUrlType(defaultOrder.get(defaultOrder.size() - 1)));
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
        long nowMs = fixedAfternoonNowMs();
        long nowSec = nowMs / 1000L;

        XtreamClient.EpgProgram p1 = makeProgram("real_today_1", "Journal TV", nowSec - 7200L, nowSec - 3600L);
        XtreamClient.EpgProgram future = makeProgram("future_prog", "Emission future", nowSec + 3600L, nowSec + 7200L);

        List<XtreamClient.EpgProgram> out = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Arrays.asList(p1, future), 7, nowMs);

        assertFalse(out.isEmpty());
        Set<String> coveredDays = collectCoveredDaysAndAssertBounds(out, nowSec);
        long sevenDaysAgoSec = nowSec - (7 * 86400L);
        for (XtreamClient.EpgProgram prog : out) {
            assertTrue(prog.stopTimestamp >= sevenDaysAgoSec);
            assertTrue(prog.startTimestamp >= sevenDaysAgoSec);
        }
        assertTrue(containsProgramId(out, "real_today_1"));
        assertFalse(containsProgramId(out, "future_prog"));
        assertTrue(coveredDays.size() >= 7 && coveredDays.size() <= 8);
    }

    @Test
    public void ensureArchiveDaysCoverageRespectsOneDayOffer() {
        long nowMs = fixedAfternoonNowMs();
        long nowSec = nowMs / 1000L;
        long oneDayAgoSec = nowSec - 86400L;

        XtreamClient.EpgProgram recent = makeProgram("real_recent", "Edition midi", nowSec - 7200L, nowSec - 3600L);
        XtreamClient.EpgProgram tooOld = makeProgram("old_4d", "Emission J-4", nowSec - (4 * 86400L), nowSec - (4 * 86400L) + 3600L);

        List<XtreamClient.EpgProgram> out = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Arrays.asList(recent, tooOld), 1, nowMs);

        assertFalse(out.isEmpty());
        assertTrue(containsProgramId(out, "real_recent"));
        assertFalse(containsProgramId(out, "old_4d"));
        for (XtreamClient.EpgProgram prog : out) {
            assertTrue(prog.hasArchive);
            assertTrue(prog.stopTimestamp <= nowSec);
            assertTrue(prog.stopTimestamp >= oneDayAgoSec);
            assertTrue(prog.startTimestamp >= oneDayAgoSec - 3600L);
        }
    }

    @Test
    public void ensureArchiveDaysCoverageSupportsLongOffersBeyondFourteenDays() {
        long nowMs = fixedAfternoonNowMs();
        long nowSec = nowMs / 1000L;

        XtreamClient.EpgProgram old18d = makeProgram("real_18d", "Match J-18",
                nowSec - (18 * 86400L), nowSec - (18 * 86400L) + 5400L);

        List<XtreamClient.EpgProgram> out = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Collections.singletonList(old18d), 21, nowMs);

        Set<String> coveredDays = collectCoveredDaysAndAssertBounds(out, nowSec);
        assertTrue(containsProgramId(out, "real_18d"));
        assertTrue(coveredDays.size() >= 21);
    }

    @Test
    public void ensureArchiveDaysCoverageWhenDurationUnspecifiedUsesRealServerProgramsOr24hFallback() {
        long nowMs = fixedAfternoonNowMs();
        long nowSec = nowMs / 1000L;

        // With real programs from server and duration == 0: keep exact server programs without fabricating extra days
        XtreamClient.EpgProgram pToday = makeProgram("srv_today", "Live du jour", nowSec - 7200L, nowSec - 3600L);
        XtreamClient.EpgProgram p20d = makeProgram("srv_20d", "Archive J-20",
                nowSec - (20 * 86400L), nowSec - (20 * 86400L) + 3600L);

        List<XtreamClient.EpgProgram> realOnly = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Arrays.asList(pToday, p20d), 0, nowMs);
        assertEquals(2, realOnly.size());
        assertTrue(containsProgramId(realOnly, "srv_today"));
        assertTrue(containsProgramId(realOnly, "srv_20d"));

        // With empty server list and duration == 0: provide safe 24h fallback slots
        List<XtreamClient.EpgProgram> fallback24h = XtreamClient.ensureArchiveDaysCoverage(
                java.util.Collections.emptyList(), 0, nowMs);
        assertFalse(fallback24h.isEmpty());
        for (XtreamClient.EpgProgram prog : fallback24h) {
            assertTrue(prog.hasArchive);
            assertTrue(prog.stopTimestamp <= nowSec);
            assertTrue(prog.startTimestamp >= nowSec - 86400L);
        }
    }

    private static long fixedAfternoonNowMs() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 14);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static XtreamClient.EpgProgram makeProgram(String id, String title, long startSec, long stopSec) {
        XtreamClient.EpgProgram p = new XtreamClient.EpgProgram();
        p.id = id;
        p.title = title;
        p.startTimestamp = startSec;
        p.stopTimestamp = stopSec;
        p.startMs = startSec * 1000L;
        p.stopMs = stopSec * 1000L;
        return p;
    }

    private static boolean containsProgramId(List<XtreamClient.EpgProgram> list, String id) {
        for (XtreamClient.EpgProgram p : list) {
            if (id.equals(p.id)) return true;
        }
        return false;
    }

    private static Set<String> collectCoveredDaysAndAssertBounds(List<XtreamClient.EpgProgram> list, long nowSec) {
        java.text.SimpleDateFormat dayFmt = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        Set<String> coveredDays = new HashSet<>();
        for (XtreamClient.EpgProgram prog : list) {
            assertTrue(prog.hasArchive);
            assertTrue(prog.stopTimestamp <= nowSec);
            coveredDays.add(dayFmt.format(new java.util.Date(prog.startTimestamp * 1000L)));
        }
        return coveredDays;
    }
}
