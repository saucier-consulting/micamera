package com.saucierconsulting.micamera;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted, slow hash for the parent PIN. Pure Java (no Android imports) so it can be unit-tested on a plain JVM.
 * Stored form: "pbkdf2-sha256$<iterations>$<base64 salt>$<base64 hash>".
 */
final class PinHash {
    static final int MIN_LENGTH = 4;
    static final int MAX_LENGTH = 12;
    private static final int ITERATIONS = 20000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private PinHash() { }

    /** A PIN is 4-12 digits. */
    static boolean isValid(String pin) {
        return pin != null && pin.length() >= MIN_LENGTH && pin.length() <= MAX_LENGTH && pin.matches("[0-9]+");
    }

    static String hash(String pin) {
        if (!isValid(pin)) throw new IllegalArgumentException("PIN must be " + MIN_LENGTH + "-" + MAX_LENGTH + " digits");
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return "pbkdf2-sha256$" + ITERATIONS + "$" + b64(salt) + "$" + b64(derive(pin, salt, ITERATIONS));
    }

    static boolean verify(String pin, String stored) {
        if (pin == null || stored == null) return false;
        String[] p = stored.split("\\$");
        if (p.length != 4 || !"pbkdf2-sha256".equals(p[0])) return false;
        try {
            int iterations = Integer.parseInt(p[1]);
            byte[] salt = Base64.getDecoder().decode(p[2]);
            byte[] expected = Base64.getDecoder().decode(p[3]);
            return MessageDigest.isEqual(expected, derive(pin, salt, iterations));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        try {
            KeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        }
    }

    private static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
}
