package com.vault.offline;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * RFC 6238 time-based one-time passwords. Accepts either a bare Base32 secret or an
 * otpauth://totp/... URI (digits, period and algorithm parameters are honoured).
 * Pure Java: no Android APIs, so it can be unit-tested on any JVM.
 */
final class Totp {
    final byte[] key;
    final int digits;
    final int period;
    final String algorithm; // SHA1, SHA256 or SHA512
    final String issuer;
    final String account;

    private Totp(byte[] key, int digits, int period, String algorithm, String issuer, String account) {
        this.key = key; this.digits = digits; this.period = period;
        this.algorithm = algorithm; this.issuer = issuer; this.account = account;
    }

    /** Builds a generator from raw key bytes (used by the RFC 6238 test vectors). */
    static Totp raw(byte[] key, int digits, int period, String algorithm) {
        return new Totp(key.clone(), digits, period, algorithm, "", "");
    }

    /** Returns null when the text is not a usable TOTP secret / URI. */
    static Totp parse(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty() || s.length() > 2048) return null;
        try {
            if (s.regionMatches(true, 0, "otpauth://", 0, 10)) return parseUri(s);
            byte[] k = Base32.decode(s);
            if (k == null || k.length < 10) return null;
            return new Totp(k, 6, 30, "SHA1", "", "");
        } catch (Exception e) {
            return null;
        }
    }

    private static Totp parseUri(String s) throws Exception {
        String rest = s.substring(10);
        int slash = rest.indexOf('/');
        if (slash < 0) return null;
        String type = rest.substring(0, slash);
        if (!"totp".equalsIgnoreCase(type)) return null;
        rest = rest.substring(slash + 1);
        String label = rest, query = "";
        int q = rest.indexOf('?');
        if (q >= 0) { label = rest.substring(0, q); query = rest.substring(q + 1); }
        label = urlDecode(label);
        String issuer = "", account = label;
        int colon = label.indexOf(':');
        if (colon >= 0) { issuer = label.substring(0, colon).trim(); account = label.substring(colon + 1).trim(); }

        String secret = null, algo = "SHA1";
        int digits = 6, period = 30;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String name = pair.substring(0, eq).toLowerCase(Locale.ROOT);
            String value = urlDecode(pair.substring(eq + 1));
            switch (name) {
                case "secret": secret = value; break;
                case "issuer": if (!value.isEmpty()) issuer = value; break;
                case "algorithm": algo = value.toUpperCase(Locale.ROOT).replace("-", ""); break;
                case "digits": digits = Integer.parseInt(value.trim()); break;
                case "period": period = Integer.parseInt(value.trim()); break;
                default: break;
            }
        }
        if (secret == null) return null;
        if (!algo.equals("SHA1") && !algo.equals("SHA256") && !algo.equals("SHA512")) return null;
        if (digits < 6 || digits > 8) return null;
        if (period < 5 || period > 300) return null;
        byte[] k = Base32.decode(secret);
        if (k == null || k.length < 10) return null;
        return new Totp(k, digits, period, algo, issuer, account);
    }

    private static String urlDecode(String v) throws Exception {
        return URLDecoder.decode(v.replace("+", "%2B"), "UTF-8");
    }

    /** Code for the given Unix time in milliseconds. */
    String code(long millis) {
        return codeForCounter(Math.floorDiv(millis / 1000L, (long) period));
    }

    String codeForCounter(long counter) {
        try {
            String macName = "Hmac" + algorithm;
            Mac mac = Mac.getInstance(macName);
            mac.init(new SecretKeySpec(key, macName));
            byte[] msg = new byte[8];
            for (int i = 7; i >= 0; i--) { msg[i] = (byte) (counter & 0xFF); counter >>>= 8; }
            byte[] h = mac.doFinal(msg);
            int off = h[h.length - 1] & 0x0F;
            int bin = ((h[off] & 0x7F) << 24) | ((h[off + 1] & 0xFF) << 16)
                    | ((h[off + 2] & 0xFF) << 8) | (h[off + 3] & 0xFF);
            long mod = 1;
            for (int i = 0; i < digits; i++) mod *= 10;
            String out = Long.toString(bin % mod);
            StringBuilder sb = new StringBuilder();
            for (int i = out.length(); i < digits; i++) sb.append('0');
            return sb.append(out).toString();
        } catch (Exception e) {
            return null;
        }
    }

    int secondsRemaining(long millis) {
        long into = (millis / 1000L) % period;
        return (int) (period - into);
    }

    /** 1.0 right after a new code starts, falling to 0.0 at the moment it changes. */
    float fraction(long millis) {
        long periodMs = period * 1000L;
        long into = millis % periodMs;
        return 1f - (float) into / (float) periodMs;
    }

    /** "123456" -> "123 456", "12345678" -> "1234 5678". */
    static String group(String code) {
        if (code == null) return "";
        int n = code.length();
        if (n == 6) return code.substring(0, 3) + " " + code.substring(3);
        if (n == 8) return code.substring(0, 4) + " " + code.substring(4);
        return code;
    }

    void wipe() { Arrays.fill(key, (byte) 0); }

    static byte[] ascii(String s) { return s.getBytes(StandardCharsets.US_ASCII); }
}
