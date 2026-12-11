package fr.keo.tv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LogSafeTest {

    @Test
    public void redactMasksXtreamQueryUrlsWithEncodedChars() {
        String url = "https://panel.example.com:8443/player_api.php?username=alice%40mail.com&password=Secr3t!%40%24Pass&action=get_live_streams";
        String out = LogSafe.redact("java.io.FileNotFoundException: " + url);
        assertFalse(out.contains("alice%40mail.com"));
        assertFalse(out.contains("Secr3t!%40%24Pass"));
        assertTrue(out.contains("username=***"));
        assertTrue(out.contains("password=***"));
        assertTrue(out.contains("action=get_live_streams"));
    }

    @Test
    public void redactMasksXtreamMediaAndTimeshiftPaths() {
        String live = LogSafe.redact("Open failed: http://tv.example.com:8080/live/monuser/monpass123/45678.m3u8");
        assertFalse(live.contains("monuser"));
        assertFalse(live.contains("monpass123"));
        assertTrue(live.contains("/live/***/***/45678.m3u8"));

        String timeshift = LogSafe.redact("Error at https://tv.example.com/timeshift/alice/secret99/60/2026-12-11:10-00/999.ts");
        assertFalse(timeshift.contains("alice"));
        assertFalse(timeshift.contains("secret99"));
        assertTrue(timeshift.contains("/timeshift/***/***/60/"));
    }

    @Test
    public void redactMasksM3uUserinfoTokensAndHeaders() {
        String m3u = LogSafe.redact("http://john_doe:s3cr3tPwd@cdn.example.net:8080/get.php?user=u1&pass=p1&pwd=p2&token=tok_abc&apikey=k_123&api_key=k_456&key=k_789&secret=shh&access_token=at1");
        assertFalse(m3u.contains("john_doe"));
        assertFalse(m3u.contains("s3cr3tPwd"));
        assertFalse(m3u.contains("u1"));
        assertFalse(m3u.contains("p1"));
        assertFalse(m3u.contains("p2"));
        assertFalse(m3u.contains("tok_abc"));
        assertFalse(m3u.contains("k_123"));
        assertFalse(m3u.contains("k_456"));
        assertFalse(m3u.contains("k_789"));
        assertFalse(m3u.contains("shh"));
        assertFalse(m3u.contains("at1"));
        assertTrue(m3u.contains("http://***:***@cdn.example.net:8080/get.php"));

        String jwt = LogSafe.redact("Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c");
        assertFalse(jwt.contains("eyJ"));
        assertTrue(jwt.contains("Authorization: Bearer ***"));

        String json = LogSafe.redact("{\"username\":\"alice\",\"password\":\"myPass\",\"other\":\"ok\"}");
        assertFalse(json.contains("alice"));
        assertFalse(json.contains("myPass"));
        assertTrue(json.contains("\"other\":\"ok\""));
    }

    @Test
    public void redactPreservesNormalProseAndHandlesNullOrEmpty() {
        assertEquals("", LogSafe.redact(null));
        assertEquals("", LogSafe.redact(""));

        String normal = "Erreur lecture Replay : Flux indisponible (HTTP 502) sur TF1 HD";
        assertEquals(normal, LogSafe.redact(normal));
    }

    @Test
    public void formatThrowableRedactsMessageCauseAndStackTrace() {
        RuntimeException root = new RuntimeException("Echec sur http://user1:pass1@host.invalid/player_api.php?password=hidden99");
        IllegalStateException top = new IllegalStateException("Timeout avec token=eyJhbGciOiJIUzI1NiJ9.payload123.sig456", root);

        String compact = LogSafe.formatThrowable(top, false);
        assertTrue(compact.contains("IllegalStateException"));
        assertTrue(compact.contains("cause: RuntimeException"));
        assertFalse(compact.contains("user1"));
        assertFalse(compact.contains("pass1"));
        assertFalse(compact.contains("hidden99"));
        assertFalse(compact.contains("eyJ"));

        String full = LogSafe.formatThrowable(top, true);
        assertTrue(full.contains("IllegalStateException"));
        assertTrue(full.contains("LogSafeTest"));
        assertFalse(full.contains("user1"));
        assertFalse(full.contains("pass1"));
        assertFalse(full.contains("hidden99"));
        assertFalse(full.contains("eyJ"));
        assertEquals("", LogSafe.formatThrowable(null, false));
    }
}
