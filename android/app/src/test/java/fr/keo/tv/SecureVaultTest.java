package fr.keo.tv;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class SecureVaultTest {

    @Test
    public void base64RoundTripHandlesAllPaddingLengths() {
        int[] lengths = {0, 1, 2, 3, 16, 32, 65};
        Random rng = new Random(42L);
        for (int len : lengths) {
            byte[] raw = new byte[len];
            rng.nextBytes(raw);
            String encoded = SecureVault.encodeBase64NoWrap(raw);
            assertFalse(encoded.contains("\n"));
            byte[] decoded = SecureVault.decodeBase64NoWrap(encoded);
            assertArrayEquals("Mismatch for length " + len, raw, decoded);
        }
        assertEquals("S2VvVFY=", SecureVault.encodeBase64NoWrap("KeoTV".getBytes(StandardCharsets.UTF_8)));
        assertEquals("S2Vv", SecureVault.encodeBase64NoWrap("Keo".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void pinHashingUsesUniqueSaltsAndVerifiesCorrectly() {
        String h1 = SecureVault.hashPin("4829");
        String h2 = SecureVault.hashPin("4829");

        assertTrue(SecureVault.isHashedPin(h1));
        assertTrue(h1.startsWith("pin_v2_"));
        assertNotEquals("Salts must be random per hash", h1, h2);

        assertTrue(SecureVault.verifyPin("4829", h1));
        assertTrue(SecureVault.verifyPin("4829", h2));
        assertFalse(SecureVault.verifyPin("1234", h1));
        assertFalse(SecureVault.verifyPin("", h1));
        assertFalse(SecureVault.verifyPin(null, h1));
    }

    @Test
    public void verifyPinSupportsLegacyPlaintextDuringMigration() {
        assertFalse(SecureVault.isHashedPin("1357"));
        assertTrue(SecureVault.verifyPin("1357", "1357"));
        assertFalse(SecureVault.verifyPin("9999", "1357"));
        assertFalse(SecureVault.verifyPin("1357", ""));
        assertFalse(SecureVault.verifyPin("1357", null));
    }

    @Test
    public void isEncryptedDetectsVaultPrefix() {
        assertTrue(SecureVault.isEncrypted("enc_v1:abc123"));
        assertFalse(SecureVault.isEncrypted("plaintext_password"));
        assertFalse(SecureVault.isEncrypted(""));
        assertFalse(SecureVault.isEncrypted(null));
    }

    @Test
    public void encryptIsIdempotentForAlreadyEncryptedValues() {
        String alreadyEncrypted = "enc_v1:ZmFrZUFsc29JdlBheWxvYWQ=";
        assertEquals(alreadyEncrypted, SecureVault.encrypt(alreadyEncrypted));
        assertEquals("", SecureVault.encrypt(""));
        assertEquals("", SecureVault.encrypt(null));
    }

    @Test
    public void decryptCorruptedOrLostKeyPayloadNeverCrashes() {
        assertEquals("", SecureVault.decrypt("enc_v1:not_valid_base64_or_missing_keystore_key!!!"));
        assertEquals("", SecureVault.decrypt("enc_v1:AA=="));
        assertEquals("", SecureVault.decrypt(""));
        assertEquals("", SecureVault.decrypt(null));
    }
}
