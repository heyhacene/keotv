package fr.keo.tv;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.security.cert.CertificateException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class CloudAndUpdateTest {

    @Test
    public void tlsHostExtractionAndCertificateDetection() {
        assertEquals("iptv.example.com", TlsTrust.hostOf("http://iptv.example.com:8080/live"));
        assertEquals("secure.example.com", TlsTrust.hostOf("https://SECURE.EXAMPLE.COM"));
        assertEquals("bare.example.net", TlsTrust.hostOf("bare.example.net:8443"));
        assertNull(TlsTrust.hostOf(""));
        assertNull(TlsTrust.hostOf(null));

        Throwable nestedCert = new IOException("wrapper", new CertificateException("expired"));
        assertTrue(TlsTrust.isCertificateProblem(nestedCert));
        assertFalse(TlsTrust.isCertificateProblem(new SocketTimeoutException("timeout")));
        assertFalse(TlsTrust.isCertificateProblem(null));
    }

    @Test
    public void tlsInitDoesNotOverrideGlobalHttpsDefaults() {
        SSLSocketFactory beforeFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
        HostnameVerifier beforeVerifier = HttpsURLConnection.getDefaultHostnameVerifier();
        TlsTrust.clear(null);
        TlsTrust.init(null);
        assertFalse(TlsTrust.hasTrustedHosts());
        assertSame(beforeFactory, HttpsURLConnection.getDefaultSSLSocketFactory());
        assertSame(beforeVerifier, HttpsURLConnection.getDefaultHostnameVerifier());
    }

    @Test
    public void updateManagerExtractsBuildsAndParsesSha256() throws Exception {
        assertEquals(219, UpdateManager.extractBuildNumber("v1.4.219-build.219"));
        assertEquals(220, UpdateManager.extractBuildNumber("KeoTV (Build 220)"));
        assertEquals(-1, UpdateManager.extractBuildNumber("release-notes"));
        assertEquals(-1, UpdateManager.extractBuildNumber(null));

        String sampleHex = "0123456789abcdef0123456789ABCDEF0123456789abcdef0123456789abcdef";
        assertEquals(sampleHex.toLowerCase(), UpdateManager.parseSha256Hex(sampleHex + "  KeoTV.apk\n"));
        assertEquals(sampleHex.toLowerCase(), UpdateManager.parseSha256Hex(sampleHex));
    }

    @Test(expected = Exception.class)
    public void updateManagerRejectsInvalidSha256() throws Exception {
        UpdateManager.parseSha256Hex("not-a-valid-sha256-checksum");
    }

    @Test
    public void cloudListParsingAndNewDeviceUnionPreservesPending() {
        JsonObject profile = JsonParser.parseString(
                "{\"favorites\":[\"ch_1\",\"ch_2\",null,\"\"],\"hidden_groups\":{\"grp_1\":true,\"grp_2\":true}}"
        ).getAsJsonObject();

        List<String> favs = MainActivity.parseIdListFromJson(profile, "favorites");
        assertEquals(Arrays.asList("ch_1", "ch_2"), favs);

        List<String> hidden = MainActivity.parseIdListFromJson(profile, "hidden_groups");
        assertEquals(2, hidden.size());
        assertTrue(hidden.contains("grp_1"));
        assertTrue(hidden.contains("grp_2"));
        assertTrue(MainActivity.parseIdListFromJson(profile, "missing").isEmpty());

        Set<String> mergedOnNewDevice = CloudSyncManager.mergeCloudAndLocalIds(
                Collections.emptyList(),
                Collections.singletonList("ch_pending"),
                favs
        );
        assertEquals(3, mergedOnNewDevice.size());
        assertTrue(mergedOnNewDevice.contains("ch_1"));
        assertTrue(mergedOnNewDevice.contains("ch_2"));
        assertTrue(mergedOnNewDevice.contains("ch_pending"));
        assertEquals(mergedOnNewDevice, MainActivity.mergeCloudAndLocalIds(
                Collections.emptyList(), Collections.singletonList("ch_pending"), favs));
    }

    @Test
    public void cloudSyncManagerExtractsReadableErrors() {
        assertEquals("Invalid login credentials", CloudSyncManager.extractSupabaseError(
                "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid login credentials\"}", 400));
        assertEquals("User already registered", CloudSyncManager.extractSupabaseError(
                "{\"msg\":\"User already registered\"}", 422));
        assertEquals("Permission denied", CloudSyncManager.extractSupabaseError(
                "{\"message\":\"Permission denied\"}", 403));
        assertEquals("Erreur HTTP 500", CloudSyncManager.extractSupabaseError("", 500));
        assertEquals("raw error", CloudSyncManager.extractSupabaseError("raw error", 502));
    }

    @Test
    public void playlistManagerIdPrefixAndCloudRoundTrip() {
        assertEquals("", PlaylistManager.idPrefixFor(null));
        assertEquals("", PlaylistManager.idPrefixFor(""));
        assertEquals("", PlaylistManager.idPrefixFor("active_xtream"));
        assertEquals("pl_pl_2_", PlaylistManager.idPrefixFor("pl_2"));

        assertEquals(0xFF34D399, PlaylistManager.parseColorSafe("#34D399"));
        assertEquals(0xFF38BDF8, PlaylistManager.parseColorSafe("invalid"));

        KeoDatabase.PlaylistItem p1 = new KeoDatabase.PlaylistItem();
        p1.id = "active_xtream";
        p1.name = "Offre Maison";
        p1.type = "xtream";
        p1.serverUrl = "http://maison.iptv:8080";
        p1.username = "u1";
        p1.password = "p1";
        p1.colorHex = "#38BDF8";
        p1.enabled = true;
        p1.sortOrder = 0;

        KeoDatabase.PlaylistItem p2 = new KeoDatabase.PlaylistItem();
        p2.id = "pl_sport";
        p2.name = "Backup Sport";
        p2.type = "m3u";
        p2.serverUrl = "https://sport.iptv/list.m3u";
        p2.m3uUrl = "https://sport.iptv/list.m3u";
        p2.epgUrl = "https://sport.iptv/epg.xml.gz";
        p2.colorHex = "#34D399";
        p2.enabled = false;
        p2.sortOrder = 1;

        JsonArray arr = PlaylistManager.toJsonArray(Arrays.asList(p1, p2));
        assertEquals(2, arr.size());

        List<KeoDatabase.PlaylistItem> restored = PlaylistManager.fromJsonArray(arr);
        assertEquals(2, restored.size());
        assertEquals("active_xtream", restored.get(0).id);
        assertEquals("xtream", restored.get(0).type);
        assertTrue(restored.get(0).enabled);

        assertEquals("pl_sport", restored.get(1).id);
        assertEquals("m3u", restored.get(1).type);
        assertEquals("https://sport.iptv/list.m3u", restored.get(1).m3uUrl);
        assertEquals("https://sport.iptv/epg.xml.gz", restored.get(1).epgUrl);
        assertEquals("#34D399", restored.get(1).colorHex);
        assertFalse(restored.get(1).enabled);
    }
}
