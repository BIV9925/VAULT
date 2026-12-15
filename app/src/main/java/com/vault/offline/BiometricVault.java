package com.vault.offline;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class BiometricVault {
    private static final String ALIAS = "vault_biometric_wrapping_key_v1";
    private static final String PREFS = "vault_biometric";
    private static final String WRAPPED = "wrapped_key";
    private static final String IV = "iv";

    public interface Result { void success(byte[] key); void failure(String message); }

    private BiometricVault() {}

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 28;
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true);
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            b.setUserAuthenticationValidityDurationSeconds(-1);
        }
        kg.init(b.build());
        return kg.generateKey();
    }

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(WRAPPED);
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Exception ignored) {}
    }

    public static void enable(Activity activity, byte[] vaultKey, Result result) {
        if (!supported()) { result.failure("Biometric unlock requires Android 9 or newer."); return; }
        try {
            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle("Enable Vault biometric unlock")
                    .setSubtitle("Protect your vault key with device biometrics")
                    .setDescription("Your master password remains the recovery method.")
                    .setNegativeButton("Cancel", activity.getMainExecutor(), (dialog, which) -> {
                        java.util.Arrays.fill(vaultKey, (byte) 0);
                        result.failure("Cancelled");
                    })
                    .build();
            prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(),
                    activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult auth) {
                            try {
                                byte[] encrypted = auth.getCryptoObject().getCipher().doFinal(vaultKey);
                                SharedPreferences p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                                p.edit().putString(WRAPPED, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                                        .putString(IV, Base64.encodeToString(auth.getCryptoObject().getCipher().getIV(), Base64.NO_WRAP))
                                        .commit();
                                result.success(null);
                            } catch (Exception e) { result.failure("Could not protect the vault key: " + e.getMessage()); }
                            finally { java.util.Arrays.fill(vaultKey, (byte) 0); }
                        }
                        @Override public void onAuthenticationError(int code, CharSequence err) {
                            java.util.Arrays.fill(vaultKey, (byte) 0);
                            result.failure(err.toString());
                        }
                        @Override public void onAuthenticationFailed() {}
                    });
        } catch (Exception e) {
            java.util.Arrays.fill(vaultKey, (byte) 0);
            result.failure("Biometric setup failed: " + e.getMessage());
        }
    }

    public static void unlock(Activity activity, Result result) {
        if (!supported()) { result.failure("Biometric unlock requires Android 9 or newer."); return; }
        try {
            SharedPreferences p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String wrapped = p.getString(WRAPPED, null);
            String ivText = p.getString(IV, null);
            if (wrapped == null || ivText == null) { result.failure("Biometric unlock is not configured."); return; }
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(ALIAS, null);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP)));
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle("Unlock Vault")
                    .setSubtitle("Authenticate to unlock your local vault")
                    .setNegativeButton("Use master password", activity.getMainExecutor(), (dialog, which) -> result.failure("Use master password"))
                    .build();
            prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(),
                    activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult auth) {
                            try {
                                byte[] clear = auth.getCryptoObject().getCipher().doFinal(Base64.decode(wrapped, Base64.NO_WRAP));
                                result.success(clear);
                            } catch (Exception e) { result.failure("Biometric key is unavailable. Unlock with master password."); }
                        }
                        @Override public void onAuthenticationError(int code, CharSequence err) {
                            result.failure(err.toString());
                        }
                        @Override public void onAuthenticationFailed() {}
                    });
        } catch (android.security.keystore.KeyPermanentlyInvalidatedException e) {
            // A new fingerprint/face was enrolled: Android permanently invalidated the key.
            clear(activity);
            result.failure("Biometrics changed on this device. Unlock with your password, then enable biometrics again.");
        } catch (Exception e) { result.failure("Biometric unlock unavailable. Use master password."); }
    }
}
