package com.vault.offline;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class VaultStore {
    private final File vaultFile;
    private JSONObject data;
    private byte[] activeKey;
    private byte[] salt;
    private static volatile JSONArray sessionEntries;
    // Auto-lock runs on the main looper, independent of the Activity lifecycle, so the
    // vault (and the autofill session) really locks even if the app stays in the background.
    private static final android.os.Handler LOCK_HANDLER =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoLockTask = new Runnable() {
        @Override public void run() { lock(); }
    };

    public VaultStore(Context context) {
        vaultFile = new File(context.getFilesDir(), "vault.vlt");
        File old = new File(context.getFilesDir(), "vault.vlt.old");
        if (!vaultFile.exists() && old.exists()) old.renameTo(vaultFile);
    }

    public boolean exists() { return vaultFile.exists(); }
    /** True when a vault file exists (also during an interrupted save, see the .old recovery file). */
    public static boolean vaultFileExists(Context context) {
        File dir = context.getFilesDir();
        return new File(dir, "vault.vlt").exists() || new File(dir, "vault.vlt.old").exists();
    }
    public boolean isUnlocked() { return data != null && activeKey != null; }

    /** Locks the vault after the given delay unless cancelAutoLock() is called first. */
    public void scheduleAutoLock(long delayMs) {
        LOCK_HANDLER.removeCallbacks(autoLockTask);
        LOCK_HANDLER.postDelayed(autoLockTask, Math.max(0L, delayMs));
    }
    public void cancelAutoLock() { LOCK_HANDLER.removeCallbacks(autoLockTask); }
    public JSONObject data() { return data; }
    public static JSONArray unlockedEntries() { return sessionEntries; }

    public void create(char[] password) throws Exception {
        if (password == null || password.length < 14) throw new IllegalArgumentException("Use at least 14 characters.");
        salt = VaultCrypto.randomBytes(VaultCrypto.SALT_LEN);
        activeKey = VaultCrypto.deriveKey(password, salt);
        data = new JSONObject();
        data.put("schema", 1);
        data.put("entries", new JSONArray());
        data.put("created", System.currentTimeMillis());
        save();
    }

    public void unlock(char[] password) throws Exception {
        JSONObject envelope = readEnvelope(vaultFile);
        validateEnvelope(envelope);
        byte[] fileSalt = VaultCrypto.unb64(envelope.getString("salt"));
        byte[] nonce = VaultCrypto.unb64(envelope.getString("nonce"));
        byte[] cipher = VaultCrypto.unb64(envelope.getString("ciphertext"));
        byte[] key = VaultCrypto.deriveKey(password, fileSalt);
        byte[] plain = null;
        try {
            plain = VaultCrypto.decrypt(cipher, key, nonce);
            data = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            salt = fileSalt;
            activeKey = key.clone();
            sessionEntries = data.optJSONArray("entries");
        } finally {
            Arrays.fill(key, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    public void save() throws Exception {
        if (data == null || activeKey == null || salt == null) throw new IllegalStateException("Vault is locked.");
        byte[] nonce = VaultCrypto.randomBytes(VaultCrypto.NONCE_LEN);
        byte[] key = activeKey.clone();
        byte[] plain = data.toString().getBytes(StandardCharsets.UTF_8);
        byte[] encrypted;
        try { encrypted = VaultCrypto.encrypt(plain, key, nonce); }
        finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(plain, (byte) 0);
        }
        JSONObject envelope = new JSONObject();
        envelope.put("format", "VAULT_BACKUP");
        envelope.put("version", 1);
        envelope.put("kdf", "Argon2id");
        envelope.put("kdf_memory_kib", VaultCrypto.MEMORY_KIB);
        envelope.put("kdf_iterations", VaultCrypto.ITERATIONS);
        envelope.put("kdf_parallelism", VaultCrypto.PARALLELISM);
        envelope.put("cipher", "AES-256-GCM");
        envelope.put("salt", VaultCrypto.b64(salt));
        envelope.put("nonce", VaultCrypto.b64(nonce));
        envelope.put("ciphertext", VaultCrypto.b64(encrypted));
        atomicWrite(vaultFile, envelope.toString().getBytes(StandardCharsets.UTF_8));
        sessionEntries = data.optJSONArray("entries");
    }

    /**
     * Re-encrypts the vault under a new master password (new random salt, new key).
     * The current password is verified first. On any failure the previous key and salt are restored.
     */
    public void changePassword(char[] current, char[] fresh) throws Exception {
        if (data == null || activeKey == null || salt == null) throw new IllegalStateException("Vault is locked.");
        if (fresh == null || fresh.length < 14) throw new IllegalArgumentException("Use at least 14 characters.");
        byte[] check = VaultCrypto.deriveKey(current, salt);
        boolean same;
        try { same = java.security.MessageDigest.isEqual(check, activeKey); }
        finally { Arrays.fill(check, (byte) 0); }
        if (!same) throw new SecurityException("Wrong current password.");

        byte[] oldSalt = salt, oldKey = activeKey;
        byte[] newSalt = VaultCrypto.randomBytes(VaultCrypto.SALT_LEN);
        byte[] newKey = VaultCrypto.deriveKey(fresh, newSalt);
        salt = newSalt;
        activeKey = newKey;
        try {
            save();
        } catch (Exception e) {
            salt = oldSalt;
            activeKey = oldKey;
            Arrays.fill(newKey, (byte) 0);
            throw e;
        }
        Arrays.fill(oldKey, (byte) 0);
    }

    public byte[] activeKeyCopy() {
        if (activeKey == null) throw new IllegalStateException("Vault is locked.");
        return activeKey.clone();
    }

    public void unlockWithKey(byte[] key) throws Exception {
        JSONObject envelope = readEnvelope(vaultFile);
        validateEnvelope(envelope);
        byte[] fileSalt = VaultCrypto.unb64(envelope.getString("salt"));
        byte[] nonce = VaultCrypto.unb64(envelope.getString("nonce"));
        byte[] cipher = VaultCrypto.unb64(envelope.getString("ciphertext"));
        byte[] plain = null;
        try {
            plain = VaultCrypto.decrypt(cipher, key, nonce);
            data = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            salt = fileSalt;
            activeKey = key.clone();
            sessionEntries = data.optJSONArray("entries");
        } finally {
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    public byte[] encryptedBackup() throws Exception {
        if (!exists()) throw new FileNotFoundException();
        return readAll(vaultFile);
    }

    public byte[] encryptedBackup(char[] backupPassword) throws Exception {
        if (!exists()) throw new FileNotFoundException();
        return VaultBackup.encrypt(readAll(vaultFile), backupPassword);
    }

    public void importBackup(byte[] bytes, char[] password) throws Exception {
        JSONObject env = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        validateEnvelope(env);
        byte[] fileSalt = VaultCrypto.unb64(env.getString("salt"));
        byte[] nonce = VaultCrypto.unb64(env.getString("nonce"));
        byte[] cipher = VaultCrypto.unb64(env.getString("ciphertext"));
        byte[] key = VaultCrypto.deriveKey(password, fileSalt);
        byte[] plain = null;
        try {
            plain = VaultCrypto.decrypt(cipher, key, nonce);
            JSONObject restored = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            if (!restored.has("entries") || !(restored.get("entries") instanceof JSONArray))
                throw new IllegalArgumentException("Invalid vault payload.");
            atomicWrite(vaultFile, bytes);
            data = restored;
            salt = fileSalt;
            activeKey = key.clone();
            sessionEntries = data.optJSONArray("entries");
        } finally {
            Arrays.fill(key, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    public void lock() {
        LOCK_HANDLER.removeCallbacks(autoLockTask);
        // Only clear the shared autofill session if it belongs to this instance, so a stale
        // instance (e.g. after the Activity was recreated) cannot lock a newer unlocked one.
        if (data != null && sessionEntries == data.optJSONArray("entries")) sessionEntries = null;
        data = null;
        salt = null;
        if (activeKey != null) Arrays.fill(activeKey, (byte) 0);
        activeKey = null;
    }

    private static void validateEnvelope(JSONObject e) throws Exception {
        if (!"VAULT_BACKUP".equals(e.optString("format")) || e.optInt("version") != 1
                || !"Argon2id".equals(e.optString("kdf"))
                || !"AES-256-GCM".equals(e.optString("cipher")))
            throw new IllegalArgumentException("Unsupported or invalid backup.");
        if (e.getInt("kdf_memory_kib") != VaultCrypto.MEMORY_KIB
                || e.getInt("kdf_iterations") != VaultCrypto.ITERATIONS
                || e.getInt("kdf_parallelism") != VaultCrypto.PARALLELISM)
            throw new IllegalArgumentException("Unsupported KDF parameters.");
    }

    private static JSONObject readEnvelope(File f) throws Exception {
        return new JSONObject(new String(readAll(f), StandardCharsets.UTF_8));
    }
    private static byte[] readAll(File f) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
    private static void atomicWrite(File target, byte[] bytes) throws Exception {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(bytes); out.getFD().sync();
        }
        File old = new File(target.getParentFile(), target.getName() + ".old");
        if (old.exists() && !old.delete()) throw new IOException("Cannot clear previous recovery file.");
        boolean hadTarget = target.exists();
        if (hadTarget && !target.renameTo(old)) throw new IOException("Cannot preserve previous vault.");
        if (!tmp.renameTo(target)) {
            if (hadTarget) old.renameTo(target);
            throw new IOException("Cannot commit vault file.");
        }
        if (old.exists()) old.delete();
    }
}
