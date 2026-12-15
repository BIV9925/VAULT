package com.vault.offline;

import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class VaultBackup {
    private VaultBackup() {}

    public static byte[] encrypt(byte[] vaultFile, char[] backupPassword) throws Exception {
        if (backupPassword == null || backupPassword.length < 14)
            throw new IllegalArgumentException("Backup password must contain at least 14 characters.");
        byte[] salt = VaultCrypto.randomBytes(VaultCrypto.SALT_LEN);
        byte[] nonce = VaultCrypto.randomBytes(VaultCrypto.NONCE_LEN);
        byte[] key = VaultCrypto.deriveKey(backupPassword, salt);
        byte[] ciphertext;
        try { ciphertext = VaultCrypto.encrypt(vaultFile, key, nonce); }
        finally { Arrays.fill(key, (byte) 0); }
        JSONObject envelope = new JSONObject();
        envelope.put("format", "VAULT_ENCRYPTED_BACKUP");
        envelope.put("version", 1);
        envelope.put("kdf", "Argon2id");
        envelope.put("kdf_memory_kib", VaultCrypto.MEMORY_KIB);
        envelope.put("kdf_iterations", VaultCrypto.ITERATIONS);
        envelope.put("kdf_parallelism", VaultCrypto.PARALLELISM);
        envelope.put("cipher", "AES-256-GCM");
        envelope.put("salt", VaultCrypto.b64(salt));
        envelope.put("nonce", VaultCrypto.b64(nonce));
        envelope.put("ciphertext", VaultCrypto.b64(ciphertext));
        return envelope.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] decrypt(byte[] backup, char[] backupPassword) throws Exception {
        JSONObject envelope = new JSONObject(new String(backup, StandardCharsets.UTF_8));
        if (!"VAULT_ENCRYPTED_BACKUP".equals(envelope.optString("format"))
                || envelope.optInt("version") != 1
                || !"Argon2id".equals(envelope.optString("kdf"))
                || !"AES-256-GCM".equals(envelope.optString("cipher"))
                || envelope.optInt("kdf_memory_kib") != VaultCrypto.MEMORY_KIB
                || envelope.optInt("kdf_iterations") != VaultCrypto.ITERATIONS
                || envelope.optInt("kdf_parallelism") != VaultCrypto.PARALLELISM)
            throw new IllegalArgumentException("Unsupported or invalid backup.");
        byte[] salt = VaultCrypto.unb64(envelope.getString("salt"));
        byte[] nonce = VaultCrypto.unb64(envelope.getString("nonce"));
        byte[] ciphertext = VaultCrypto.unb64(envelope.getString("ciphertext"));
        byte[] key = VaultCrypto.deriveKey(backupPassword, salt);
        try { return VaultCrypto.decrypt(ciphertext, key, nonce); }
        finally { Arrays.fill(key, (byte) 0); }
    }
}
