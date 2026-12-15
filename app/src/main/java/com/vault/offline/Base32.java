package com.vault.offline;

import java.io.ByteArrayOutputStream;

/** RFC 4648 Base32 decoder (the format used for TOTP secrets). Pure Java, no Android APIs. */
final class Base32 {
    private Base32() {}

    /** Decodes a Base32 string. Spaces, dashes and '=' padding are ignored; case-insensitive. Returns null if invalid. */
    static byte[] decode(String input) {
        if (input == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0, bits = 0, count = 0;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == ' ' || c == '-' || c == '=' || c == '\t' || c == '\n' || c == '\r') continue;
            int v;
            if (c >= 'A' && c <= 'Z') v = c - 'A';
            else if (c >= 'a' && c <= 'z') v = c - 'a';
            else if (c >= '2' && c <= '7') v = c - '2' + 26;
            else return null;
            buffer = (buffer << 5) | v;
            bits += 5;
            count++;
            if (bits >= 8) {
                bits -= 8;
                out.write((buffer >> bits) & 0xFF);
                buffer &= (1 << bits) - 1;
            }
        }
        if (count == 0) return null;
        return out.toByteArray();
    }
}
