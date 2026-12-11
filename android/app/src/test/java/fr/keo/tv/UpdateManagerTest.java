package fr.keo.tv;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests unitaires déterministes (sans réseau ni dépendance à {@code BuildConfig.ENABLE_SELF_UPDATE})
 * pour {@link UpdateManager} : comparaison de versions, parsing de release et rejet si SHA-256 invalide.
 */
public class UpdateManagerTest {

    @Rule
    public final TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void extractBuildNumberCoversTagFormatsAndRejectsNonNumeric() {
        assertEquals(241, UpdateManager.extractBuildNumber("v1.4.241-build.241"));
        assertEquals(185, UpdateManager.extractBuildNumber("KeoTV 1.4 (Build 185)"));
        assertEquals(99, UpdateManager.extractBuildNumber("build_99"));
        assertEquals(-1, UpdateManager.extractBuildNumber("v1.4.0-release"));
        assertEquals(-1, UpdateManager.extractBuildNumber("build-abc"));
        assertEquals(-1, UpdateManager.extractBuildNumber(null));
    }

    @Test
    public void isUpdateAvailableComparesVersionsAndRequiresApkUrl() {
        assertTrue(UpdateManager.isUpdateAvailable(147, 148, "https://example.invalid/KeoTV.apk"));
        assertFalse(UpdateManager.isUpdateAvailable(148, 148, "https://example.invalid/KeoTV.apk"));
        assertFalse(UpdateManager.isUpdateAvailable(150, 149, "https://example.invalid/KeoTV.apk"));
        assertFalse(UpdateManager.isUpdateAvailable(147, -1, "https://example.invalid/KeoTV.apk"));
        assertFalse(UpdateManager.isUpdateAvailable(147, 148, null));
        assertFalse(UpdateManager.isUpdateAvailable(147, 148, ""));
    }

    @Test
    public void parseReleaseJsonPrefersBuildApkAndExactMatchingSha256OverHttpsOnly() {
        String json = "{"
                + "\"tag_name\":\"v1.4.250-build.250\","
                + "\"name\":\"KeoTV 1.4.250\","
                + "\"assets\":["
                + "  {\"name\":\"KeoTV-insecure.apk\",\"browser_download_url\":\"http://insecure.invalid/KeoTV.apk\"},"
                + "  {\"name\":\"KeoTV.apk\",\"browser_download_url\":\"https://example.invalid/KeoTV.apk\"},"
                + "  {\"name\":\"KeoTV.apk.sha256\",\"browser_download_url\":\"https://example.invalid/KeoTV.apk.sha256\"},"
                + "  {\"name\":\"KeoTV-Build-250.apk\",\"browser_download_url\":\"https://example.invalid/KeoTV-Build-250.apk\"},"
                + "  {\"name\":\"KeoTV-Build-250.apk.sha256\",\"browser_download_url\":\"https://example.invalid/KeoTV-Build-250.apk.sha256\"}"
                + "]}";

        UpdateManager.ReleaseInfo info = UpdateManager.parseReleaseJson(json);
        assertEquals(250, info.remoteBuild);
        assertEquals("https://example.invalid/KeoTV-Build-250.apk", info.apkUrl);
        assertEquals("https://example.invalid/KeoTV-Build-250.apk.sha256", info.sha256Url);
    }

    @Test
    public void parseReleaseJsonFallsBackToReleaseNameAndGenericSha256() {
        String json = "{"
                + "\"tag_name\":\"latest\","
                + "\"name\":\"KeoTV Build 312\","
                + "\"assets\":["
                + "  {\"name\":\"KeoTV.apk\",\"browser_download_url\":\"https://example.invalid/KeoTV.apk\"},"
                + "  {\"name\":\"KeoTV.apk.sha256\",\"browser_download_url\":\"https://example.invalid/KeoTV.apk.sha256\"}"
                + "]}";

        UpdateManager.ReleaseInfo info = UpdateManager.parseReleaseJson(json);
        assertEquals(312, info.remoteBuild);
        assertEquals("https://example.invalid/KeoTV.apk", info.apkUrl);
        assertEquals("https://example.invalid/KeoTV.apk.sha256", info.sha256Url);

        UpdateManager.ReleaseInfo empty = UpdateManager.parseReleaseJson("");
        assertEquals(-1, empty.remoteBuild);
        assertNull(empty.apkUrl);
        assertNull(empty.sha256Url);
    }

    @Test
    public void parseSha256HexAcceptsStandardFormatsAndRejectsShortOrNonHex() throws Exception {
        String upper = "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD";
        assertEquals(upper.toLowerCase(), UpdateManager.parseSha256Hex(upper + "  KeoTV-Build-250.apk\n"));

        for (String invalid : new String[]{null, "", "abc123", "zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"}) {
            try {
                UpdateManager.parseSha256Hex(invalid);
                fail("Should reject invalid sha256: " + invalid);
            } catch (Exception expected) {
                assertTrue(expected.getMessage().contains("SHA-256"));
            }
        }
    }

    @Test
    public void computeFileSha256MatchesKnownVector() throws Exception {
        File file = tempFolder.newFile("sample.bin");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write("abc".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                UpdateManager.computeFileSha256(file));
    }

    @Test
    public void verifyApkSha256OrDeleteAcceptsMatchingHashAndKeepsFile() throws Exception {
        File apk = tempFolder.newFile("valid-update.apk");
        try (FileOutputStream out = new FileOutputStream(apk)) {
            out.write("abc".getBytes(StandardCharsets.UTF_8));
        }
        String actual = UpdateManager.computeFileSha256(apk);
        UpdateManager.verifyApkSha256OrDelete(apk, actual, actual.toUpperCase());
        assertTrue(apk.exists());
    }

    @Test
    public void verifyApkSha256OrDeleteRejectsMismatchAndDeletesTamperedFile() throws Exception {
        File tampered = tempFolder.newFile("tampered-update.apk");
        try (FileOutputStream out = new FileOutputStream(tampered)) {
            out.write("tampered-binary-content".getBytes(StandardCharsets.UTF_8));
        }
        String actual = UpdateManager.computeFileSha256(tampered);
        String wrongExpected = "0000000000000000000000000000000000000000000000000000000000000000";

        try {
            UpdateManager.verifyApkSha256OrDelete(tampered, actual, wrongExpected);
            fail("Expected SecurityException when SHA-256 does not match");
        } catch (SecurityException expected) {
            assertTrue(expected.getMessage().contains("SHA-256"));
        }
        assertFalse("Tampered APK must be deleted immediately", tampered.exists());

        File tinyApk = tempFolder.newFile("tiny.apk");
        try (FileOutputStream out = new FileOutputStream(tinyApk)) {
            out.write(new byte[1024]);
        }
        assertFalse(UpdateManager.isValidApkFile(tinyApk));
        assertFalse(UpdateManager.isValidApkFile(tampered));

        File fullApk = tempFolder.newFile("full.apk");
        try (FileOutputStream out = new FileOutputStream(fullApk)) {
            out.write(new byte[100_500]);
        }
        assertTrue(UpdateManager.isValidApkFile(fullApk));
    }
}
