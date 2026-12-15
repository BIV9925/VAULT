package com.vault.offline;

import android.util.Base64;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Arrays;

public final class VaultCrypto {
    public static final int SALT_LEN = 16;
    public static final int NONCE_LEN = 12;
    public static final int KEY_LEN = 32;
    public static final int MEMORY_KIB = 65536;
    public static final int ITERATIONS = 3;
    public static final int PARALLELISM = 1;
    private static final SecureRandom RNG = new SecureRandom();

    private VaultCrypto() {}

    public static byte[] randomBytes(int count) {
        byte[] out = new byte[count];
        RNG.nextBytes(out);
        return out;
    }

    public static byte[] deriveKey(char[] password, byte[] salt) {
        if (password == null) throw new IllegalArgumentException("Password is required.");
        if (salt == null || salt.length != SALT_LEN) throw new IllegalArgumentException("Invalid salt.");
        java.nio.ByteBuffer encoded = null;
        byte[] pwd = null;
        byte[] key = new byte[KEY_LEN];
        boolean success = false;
        try {
            encoded = java.nio.charset.StandardCharsets.UTF_8.newEncoder()
                    .encode(java.nio.CharBuffer.wrap(password));
            pwd = new byte[encoded.remaining()];
            encoded.get(pwd);
            Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withIterations(ITERATIONS)
                    .withMemoryAsKB(MEMORY_KIB)
                    .withParallelism(PARALLELISM)
                    .withSalt(salt)
                    .build();
            Argon2BytesGenerator generator = new Argon2BytesGenerator();
            generator.init(params);
            generator.generateBytes(pwd, key);
            success = true;
            return key;
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IllegalArgumentException("Invalid master password characters.", e);
        } finally {
            if (pwd != null) Arrays.fill(pwd, (byte) 0);
            if (encoded != null && encoded.hasArray()) Arrays.fill(encoded.array(), (byte) 0);
            if (!success) Arrays.fill(key, (byte) 0);
        }
    }

    public static byte[] encrypt(byte[] plaintext, byte[] key, byte[] nonce) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(128, nonce));
        cipher.updateAAD("VAULT|1|AES-256-GCM|ARGON2ID".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return cipher.doFinal(plaintext);
    }

    public static byte[] decrypt(byte[] ciphertext, byte[] key, byte[] nonce) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(128, nonce));
        cipher.updateAAD("VAULT|1|AES-256-GCM|ARGON2ID".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return cipher.doFinal(ciphertext);
    }

    public static String b64(byte[] value) {
        return Base64.encodeToString(value, Base64.NO_WRAP);
    }

    public static byte[] unb64(String value) {
        return Base64.decode(value, Base64.NO_WRAP);
    }
}
