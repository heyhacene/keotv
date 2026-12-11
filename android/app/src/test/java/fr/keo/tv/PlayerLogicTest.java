package fr.keo.tv;

import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Tests unitaires déterministes (JUnit 4 pur, sans réseau ni horloge réelle)
 * de la logique métier du lecteur et du Replay extraite de {@link PlayerActivity}.
 */
public class PlayerLogicTest {

    @Test
    public void zapTargetIndexWrapsForwardAndBackward() {
        assertEquals(1, PlayerActivity.computeZapTargetIndex(0, 1, 5));
        assertEquals(0, PlayerActivity.computeZapTargetIndex(4, 1, 5));
        assertEquals(4, PlayerActivity.computeZapTargetIndex(0, -1, 5));
        assertEquals(3, PlayerActivity.computeZapTargetIndex(4, -1, 5));
        assertEquals(0, PlayerActivity.computeZapTargetIndex(0, 1, 1));
        assertEquals(0, PlayerActivity.computeZapTargetIndex(0, -1, 1));
        assertEquals(0, PlayerActivity.computeZapTargetIndex(2, 1, 0));
    }

    @Test
    public void seekRelativeClampsAtZeroAndDuration() {
        assertEquals(0L, PlayerActivity.computeSeekTargetMs(4000L, -10000L, 120000L));
        assertEquals(35000L, PlayerActivity.computeSeekTargetMs(25000L, 10000L, 120000L));
        assertEquals(120000L, PlayerActivity.computeSeekTargetMs(115000L, 10000L, 120000L));
        // When live/unknown duration (durationMs <= 0), seeks forward without upper clamp
        assertEquals(35000L, PlayerActivity.computeSeekTargetMs(25000L, 10000L, 0L));
    }

    @Test
    public void formatTimeMsFormatsMinutesAndHoursDeterministically() {
        assertEquals("00:00", PlayerActivity.formatTimeMs(-5000L));
        assertEquals("00:45", PlayerActivity.formatTimeMs(45000L));
        assertEquals("12:09", PlayerActivity.formatTimeMs((12 * 60 + 9) * 1000L));
        assertEquals("1h 05min", PlayerActivity.formatTimeMs((3600 + 300) * 1000L));
        assertEquals("2h 00min", PlayerActivity.formatTimeMs(7200_000L));
    }

    @Test
    public void initialStartPositionHandlesVodResumeForceRestartLiveAndReplay() {
        assertEquals(C.TIME_UNSET, PlayerActivity.resolveInitialStartPositionMs(true, false, false, 120000L, 90000L));
        assertEquals(C.TIME_UNSET, PlayerActivity.resolveInitialStartPositionMs(false, true, false, 120000L, 90000L));
        assertEquals(0L, PlayerActivity.resolveInitialStartPositionMs(false, false, true, 120000L, 90000L));
        assertEquals(120000L, PlayerActivity.resolveInitialStartPositionMs(false, false, false, 120000L, 90000L));
        assertEquals(90000L, PlayerActivity.resolveInitialStartPositionMs(false, false, false, 10000L, 90000L));
        assertEquals(C.TIME_UNSET, PlayerActivity.resolveInitialStartPositionMs(false, false, false, 10000L, 15000L));
    }

    @Test
    public void resolveResumePositionIgnoresCompletedOrNearEndStreams() {
        assertEquals(0L, PlayerActivity.resolveResumePositionMs(120000L, 600000L, true));
        assertEquals(0L, PlayerActivity.resolveResumePositionMs(560000L, 600000L, false));
        assertEquals(0L, PlayerActivity.resolveResumePositionMs(95000L, 100000L, false));
        assertEquals(120000L, PlayerActivity.resolveResumePositionMs(120000L, 600000L, false));
        assertEquals(0L, PlayerActivity.resolveResumePositionMs(0L, 600000L, false));
    }

    @Test
    public void saveAndCompletionThresholdsMatchVodRules() {
        assertFalse(PlayerActivity.shouldSavePlaybackPosition(20000L, 0L, false));
        assertFalse(PlayerActivity.shouldSavePlaybackPosition(20000L, C.TIME_UNSET, false));
        assertFalse(PlayerActivity.shouldSavePlaybackPosition(14999L, 120000L, false));
        assertTrue(PlayerActivity.shouldSavePlaybackPosition(15000L, 120000L, false));
        assertTrue(PlayerActivity.shouldSavePlaybackPosition(2000L, 120000L, true));

        assertTrue(PlayerActivity.isPlaybackCompleted(1000L, 120000L, true));
        assertFalse(PlayerActivity.isPlaybackCompleted(50000L, 60000L, false));
        assertTrue(PlayerActivity.isPlaybackCompleted(560000L, 600000L, false));
        assertTrue(PlayerActivity.isPlaybackCompleted(95000L, 100000L, false));
        assertFalse(PlayerActivity.isPlaybackCompleted(300000L, 600000L, false));
    }

    @Test
    public void preferredAudioAndSubtitleLanguagesResolveAliases() {
        assertNull(PlayerActivity.resolvePreferredAudioLanguages(null));
        assertNull(PlayerActivity.resolvePreferredAudioLanguages("   "));
        assertArrayEquals(new String[]{"fra", "fre", "fr"}, PlayerActivity.resolvePreferredAudioLanguages("VF"));
        assertArrayEquals(new String[]{"eng", "en", "original", "und"}, PlayerActivity.resolvePreferredAudioLanguages("VO"));
        assertArrayEquals(new String[]{"deu"}, PlayerActivity.resolvePreferredAudioLanguages("DEU"));

        assertTrue(PlayerActivity.isSubtitleDisabledPref("off"));
        assertTrue(PlayerActivity.isSubtitleDisabledPref("None"));
        assertTrue(PlayerActivity.isSubtitleDisabledPref("sans"));
        assertFalse(PlayerActivity.isSubtitleDisabledPref("fr"));

        assertNull(PlayerActivity.resolvePreferredSubtitleLanguages("off"));
        assertArrayEquals(new String[]{"fra", "fre", "fr"}, PlayerActivity.resolvePreferredSubtitleLanguages("fr"));
        assertArrayEquals(new String[]{"eng", "en"}, PlayerActivity.resolvePreferredSubtitleLanguages("en"));
        assertArrayEquals(new String[]{"spa"}, PlayerActivity.resolvePreferredSubtitleLanguages("SPA"));
    }

    @Test
    public void preferredAudioLanguageVostfrSelectsOriginalNotFrench() {
        assertArrayEquals(new String[]{"eng", "en", "original", "und"}, PlayerActivity.resolvePreferredAudioLanguages("VOSTFR"));
        assertArrayEquals(new String[]{"fra", "fre", "fr"}, PlayerActivity.resolvePreferredAudioLanguages("French"));
        assertTrue(PlayerActivity.matchesAudioTrackPref("VOSTFR", "eng", ""));
        assertFalse(PlayerActivity.matchesAudioTrackPref("VOSTFR", "fra", "French"));
    }

    @Test
    public void trackMatchingFindsAudioAndSubtitleTracksByLangOrLabel() {
        assertTrue(PlayerActivity.matchesAudioTrackPref("VF", "fra", ""));
        assertTrue(PlayerActivity.matchesAudioTrackPref("fr", "", "French AC3"));
        assertTrue(PlayerActivity.matchesAudioTrackPref("VO", "eng", ""));
        assertTrue(PlayerActivity.matchesAudioTrackPref("en", "", "English"));
        assertFalse(PlayerActivity.matchesAudioTrackPref("VF", "eng", "English"));

        assertTrue(PlayerActivity.matchesSubtitleTrackPref("fr", "fre", ""));
        assertTrue(PlayerActivity.matchesSubtitleTrackPref("fr", "", "Francais Force"));
        assertTrue(PlayerActivity.matchesSubtitleTrackPref("en", "", "English SDH"));
        assertFalse(PlayerActivity.matchesSubtitleTrackPref("off", "fra", "French"));
    }

    @Test
    public void streamExtensionFallbackTogglesM3u8AndTs() {
        assertEquals("http://tv.example.invalid/live/u/p/123.ts",
                PlayerActivity.computeStreamExtensionFallbackUrl("http://tv.example.invalid/live/u/p/123.m3u8"));
        assertEquals("http://tv.example.invalid/live/u/p/123.m3u8",
                PlayerActivity.computeStreamExtensionFallbackUrl("http://tv.example.invalid/live/u/p/123.ts"));
        assertNull(PlayerActivity.computeStreamExtensionFallbackUrl("http://tv.example.invalid/live/u/p/123.mp4"));
        assertNull(PlayerActivity.computeStreamExtensionFallbackUrl(null));
    }

    @Test
    public void inferMimeTypeRespectsReplayCascadeAndExtensions() {
        assertEquals(MimeTypes.APPLICATION_M3U8,
                PlayerActivity.inferMimeType("https://cdn.example.invalid/live/stream.m3u8?token=abc", false));
        assertEquals(MimeTypes.APPLICATION_MPD,
                PlayerActivity.inferMimeType("https://cdn.example.invalid/dash/manifest.mpd", false));
        assertEquals(MimeTypes.VIDEO_MP2T,
                PlayerActivity.inferMimeType("http://cdn.example.invalid/live/123.ts?auth=1", false));
        // On Replay cascade, .ts must NOT force VIDEO_MP2T so ExoPlayer can sniff server format
        assertNull(PlayerActivity.inferMimeType("http://cdn.example.invalid/timeshift/u/p/60/123.ts", true));
        assertNull(PlayerActivity.inferMimeType("http://cdn.example.invalid/streaming/timeshift.php", true));
        assertNull(PlayerActivity.inferMimeType(null, false));
    }

    @Test
    public void replayErrorActionReconnectsMidStreamUpToFourTimesThenCascades() {
        assertEquals(PlayerActivity.REPLAY_ACTION_RECONNECT,
                PlayerActivity.decideReplayErrorAction(true, 45000L, 0, 0, 5));
        assertEquals(PlayerActivity.REPLAY_ACTION_RECONNECT,
                PlayerActivity.decideReplayErrorAction(true, 45000L, 3, 0, 5));
        assertEquals(PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE,
                PlayerActivity.decideReplayErrorAction(true, 45000L, 4, 0, 5));
        assertEquals(PlayerActivity.REPLAY_ACTION_FAIL,
                PlayerActivity.decideReplayErrorAction(true, 45000L, 4, 4, 5));
        assertEquals(43000L, PlayerActivity.computeReplayReconnectPosMs(45000L));
        assertEquals(0L, PlayerActivity.computeReplayReconnectPosMs(1200L));
    }

    @Test
    public void replayErrorActionCascadesImmediatelyWhenNotEstablished() {
        assertEquals(PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE,
                PlayerActivity.decideReplayErrorAction(false, 0L, 0, 0, 3));
        assertEquals(PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE,
                PlayerActivity.decideReplayErrorAction(true, 2000L, 0, 1, 3));
        assertEquals(PlayerActivity.REPLAY_ACTION_FAIL,
                PlayerActivity.decideReplayErrorAction(false, 0L, 0, 2, 3));
    }

    @Test
    public void replayEndedActionAdvancesOnEmptyResponseAndReconnectsPrematureEnd() {
        assertEquals(PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE,
                PlayerActivity.decideReplayEndedAction(false, 500L, 0L, 0, 0, 4));
        assertEquals(PlayerActivity.REPLAY_ACTION_NEXT_CANDIDATE,
                PlayerActivity.decideReplayEndedAction(true, 1500L, 3600_000L, 0, 1, 4));
        assertEquals(PlayerActivity.REPLAY_ACTION_RECONNECT,
                PlayerActivity.decideReplayEndedAction(true, 300_000L, 3600_000L, 2, 1, 4));
        assertEquals(PlayerActivity.REPLAY_ACTION_FAIL,
                PlayerActivity.decideReplayEndedAction(true, 3580_000L, 3600_000L, 0, 1, 4));
        assertEquals(PlayerActivity.REPLAY_ACTION_FAIL,
                PlayerActivity.decideReplayEndedAction(true, 300_000L, 3600_000L, 4, 1, 4));
    }

    @Test
    public void formatHttpErrorDetailsExplainsAuthNotFoundAndRateLimit() {
        assertTrue(PlayerActivity.formatHttpErrorDetails(401).contains("accès refusé"));
        assertTrue(PlayerActivity.formatHttpErrorDetails(403).contains("HTTP 403"));
        assertTrue(PlayerActivity.formatHttpErrorDetails(404).contains("introuvable"));
        assertTrue(PlayerActivity.formatHttpErrorDetails(429).contains("trop de connexions"));
        assertTrue(PlayerActivity.formatHttpErrorDetails(509).contains("trop de connexions"));
        assertTrue(PlayerActivity.formatHttpErrorDetails(884).contains("trop de connexions"));
        assertEquals("HTTP 502", PlayerActivity.formatHttpErrorDetails(502));
    }

    @Test
    public void replayUrlTypeAndCatchupCandidateUrlsCoverAllFormatsAndEdgeCases() {
        long startMs = 1796810400_000L;
        long stopMs = startMs + 5400_000L; // 90 min
        List<String> urls = EpgReplayDialogs.buildCatchupCandidateUrls(
                "http://panel.example.invalid:8080/",
                "user@test",
                "p$ss",
                "5512",
                "2026-12-09 10:00:00",
                startMs,
                stopMs,
                "flussonic");

        assertFalse(urls.isEmpty());
        assertEquals("flussonic", PlayerActivity.getReplayUrlType(urls.get(0)));
        assertTrue(urls.get(0).contains("utc=1796810400"));
        assertTrue(urls.get(0).contains("lutc=1796815800"));

        Set<String> types = new HashSet<>();
        for (String u : urls) {
            types.add(PlayerActivity.getReplayUrlType(u));
        }
        assertTrue(types.containsAll(Arrays.asList(
                "timeshift_ts", "timeshift_m3u8", "streaming_php", "timeshift_ts_dash", "epoch_ts", "epoch_m3u8", "flussonic", "root_php"
        )));
    }

    @Test
    public void parseEpgTimestampSecHandlesSecondsMillisecondsDatesAndInvalidInputs() throws Exception {
        assertEquals(1796810400L, PlayerActivity.parseEpgTimestampSec("1796810400", null));
        assertEquals(1796810400L, PlayerActivity.parseEpgTimestampSec("1796810400000", null));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        long expectedDateSec = sdf.parse("2026-12-09 10:00:00").getTime() / 1000L;
        assertEquals(expectedDateSec, PlayerActivity.parseEpgTimestampSec("", "2026-12-09 10:00:00"));

        assertEquals(0L, PlayerActivity.parseEpgTimestampSec("not_a_number", "not_a_date"));
        assertEquals(0L, PlayerActivity.parseEpgTimestampSec(null, null));
    }

    @Test
    public void replayLiveHijackDetectionAndPersistenceRejectFlussonicAndLiveStreams() {
        String tsArchive = "http://panel.example.com:8080/timeshift/u/p/90/2026-12-10:21-00/1234.ts";
        String flussonic = "http://panel.example.com:8080/live/u/p/1234.m3u8?utc=1796932800&lutc=1796938200";

        assertTrue(PlayerActivity.isReplayHijackedByLiveStream(tsArchive, true, true));
        assertTrue(PlayerActivity.isReplayHijackedByLiveStream(flussonic, false, true));
        assertFalse(PlayerActivity.isReplayHijackedByLiveStream(flussonic, false, false));
        assertFalse(PlayerActivity.isReplayHijackedByLiveStream(tsArchive, false, false));

        assertFalse(PlayerActivity.shouldPersistWorkingReplayType("flussonic"));
        assertFalse(PlayerActivity.shouldPersistWorkingReplayType(""));
        assertFalse(PlayerActivity.shouldPersistWorkingReplayType(null));
        assertTrue(PlayerActivity.shouldPersistWorkingReplayType("timeshift_ts"));
        assertTrue(PlayerActivity.shouldPersistWorkingReplayType("streaming_php"));
    }
}
