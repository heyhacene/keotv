package fr.keo.tv;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;

/**
 * Coffre-fort matériel local (AndroidKeyStore AES-256-GCM) pour les secrets stockés sur l'appareil
 * et hachage salé PBKDF2 pour le code PIN parental.
 */
public final class SecureVault {

    private static final String TAG = "SecureVault";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS = "keotv_vault_aes_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String ENC_PREFIX = "enc_v1:";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private static final String PIN_PREFIX_SHA256 = "pin_v2_sha256:";
    private static final String PIN_PREFIX_SHA1 = "pin_v2_sha1:";
    private static final int PIN_ITERATIONS = 100000;

    private static volatile boolean keystoreUnavailable = false;

    private SecureVault() {}

    public static boolean isKeystoreUnavailable() {
        return keystoreUnavailable;
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(ENC_PREFIX);
    }

    public static String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) return "";
        if (isEncrypted(plaintext)) return plaintext;
        try {
            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return ENC_PREFIX + encodeBase64NoWrap(combined);
        } catch (Exception e) {
            keystoreUnavailable = true;
            Log.e(TAG, "Erreur chiffrement Keystore: " + e.getMessage());
            return plaintext;
        }
    }

    public static String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!isEncrypted(stored)) return stored;
        try {
            String b64 = stored.substring(ENC_PREFIX.length());
            byte[] combined = decodeBase64NoWrap(b64);
            if (combined.length <= GCM_IV_BYTES) return "";
            byte[] iv = new byte[GCM_IV_BYTES];
            byte[] ciphertext = new byte[combined.length - GCM_IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_BYTES);
            System.arraycopy(combined, GCM_IV_BYTES, ciphertext, 0, ciphertext.length);

            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "Déchiffrement impossible: " + e.getMessage());
            return "";
        }
    }

    private static synchronized SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = ks.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }

    public static boolean isHashedPin(String stored) {
        return stored != null && stored.startsWith("pin_v2_");
    }

    public static String hashPin(String pin) {
        if (pin == null) return "";
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        try {
            byte[] derived = derivePbkdf2("PBKDF2WithHmacSHA256", pin, salt, 256);
            return PIN_PREFIX_SHA256
                    + encodeBase64NoWrap(salt) + ":"
                    + encodeBase64NoWrap(derived);
        } catch (NoSuchAlgorithmException e) {
            // Repli compatible Android 7.0 / 7.1 (API 24-25)
            try {
                byte[] derived = derivePbkdf2("PBKDF2WithHmacSHA1", pin, salt, 160);
                return PIN_PREFIX_SHA1
                        + encodeBase64NoWrap(salt) + ":"
                        + encodeBase64NoWrap(derived);
            } catch (Exception ex) {
                throw new IllegalStateException("PBKDF2 indisponible", ex);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Erreur hachage PIN", e);
        }
    }

    public static boolean verifyPin(String enteredPin, String storedValue) {
        if (enteredPin == null || storedValue == null || storedValue.isEmpty()) return false;
        try {
            if (storedValue.startsWith(PIN_PREFIX_SHA256)) {
                return verifyPbkdf2("PBKDF2WithHmacSHA256", enteredPin,
                        storedValue.substring(PIN_PREFIX_SHA256.length()), 256);
            }
            if (storedValue.startsWith(PIN_PREFIX_SHA1)) {
                return verifyPbkdf2("PBKDF2WithHmacSHA1", enteredPin,
                        storedValue.substring(PIN_PREFIX_SHA1.length()), 160);
            }
            // Compatibilité descendante avec un ancien PIN en clair
            return MessageDigest.isEqual(
                    enteredPin.getBytes(StandardCharsets.UTF_8),
                    storedValue.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean verifyPbkdf2(String algo, String enteredPin, String payload, int keyBits) throws Exception {
        String[] parts = payload.split(":", 2);
        if (parts.length != 2) return false;
        byte[] salt = decodeBase64NoWrap(parts[0]);
        byte[] expected = decodeBase64NoWrap(parts[1]);
        byte[] actual = derivePbkdf2(algo, enteredPin, salt, keyBits);
        return MessageDigest.isEqual(expected, actual);
    }

    private static final char[] B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    static String encodeBase64NoWrap(byte[] data) {
        if (data == null || data.length == 0) return "";
        String androidEncoded = Base64.encodeToString(data, Base64.NO_WRAP);
        if (androidEncoded != null) return androidEncoded;
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = (i + 1 < data.length) ? (data[i + 1] & 0xFF) : 0;
            int b2 = (i + 2 < data.length) ? (data[i + 2] & 0xFF) : 0;
            sb.append(B64_CHARS[b0 >>> 2]);
            sb.append(B64_CHARS[((b0 & 0x03) << 4) | (b1 >>> 4)]);
            sb.append(i + 1 < data.length ? B64_CHARS[((b1 & 0x0F) << 2) | (b2 >>> 6)] : '=');
            sb.append(i + 2 < data.length ? B64_CHARS[b2 & 0x3F] : '=');
        }
        return sb.toString();
    }

    static byte[] decodeBase64NoWrap(String b64) {
        if (b64 == null || b64.isEmpty()) return new byte[0];
        byte[] androidDecoded = Base64.decode(b64, Base64.NO_WRAP);
        if (androidDecoded != null) return androidDecoded;
        String clean = b64.replaceAll("\\s+", "");
        if (clean.isEmpty()) return new byte[0];
        int len = clean.length();
        int pad = clean.endsWith("==") ? 2 : (clean.endsWith("=") ? 1 : 0);
        byte[] out = new byte[(len * 3) / 4 - pad];
        int outIdx = 0;
        for (int i = 0; i < len; i += 4) {
            int c0 = b64Val(clean.charAt(i));
            int c1 = b64Val(clean.charAt(i + 1));
            int c2 = clean.charAt(i + 2) == '=' ? 0 : b64Val(clean.charAt(i + 2));
            int c3 = clean.charAt(i + 3) == '=' ? 0 : b64Val(clean.charAt(i + 3));
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) throw new IllegalArgumentException("Base64 invalide");
            int block = (c0 << 18) | (c1 << 12) | (c2 << 6) | c3;
            out[outIdx++] = (byte) ((block >> 16) & 0xFF);
            if (outIdx < out.length) out[outIdx++] = (byte) ((block >> 8) & 0xFF);
            if (outIdx < out.length) out[outIdx++] = (byte) (block & 0xFF);
        }
        return out;
    }

    private static int b64Val(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }

    private static byte[] derivePbkdf2(String algo, String pin, byte[] salt, int keyBits) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, keyBits);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance(algo);
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}
