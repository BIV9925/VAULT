package com.vault.offline;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tolerant CSV reader for password exports (Bitwarden, Chrome, Firefox, Edge, 1Password,
 * LastPass, KeePass and generic files). RFC 4180 quoting, auto-detected delimiter.
 * Pure Java: no Android APIs.
 */
final class CsvImport {
    private CsvImport() {}

    static final int MAX_ROWS = 20000;

    static final class Item {
        String type = "login";   // login | note
        String title = "";
        String username = "";
        String password = "";
        String url = "";
        String notes = "";
        String folder = "";
        String totp = "";
        boolean favorite = false;
    }

    static final class Result {
        final List<Item> items = new ArrayList<>();
        int skipped = 0;
        boolean recognised = true;
    }

    static Result parse(String text) {
        Result res = new Result();
        if (text == null) { res.recognised = false; return res; }
        if (text.startsWith("﻿")) text = text.substring(1);
        List<List<String>> rows = readRows(text, detectDelimiter(text));
        if (rows.isEmpty()) { res.recognised = false; return res; }

        List<String> header = rows.get(0);
        int title = col(header, "name", "title", "account name", "account", "site", "item name", "login name");
        int url = col(header, "login_uri", "url", "website", "web site", "login uri", "uri", "hostname", "address");
        int user = col(header, "login_username", "username", "user name", "login", "email", "login username", "user", "login_user");
        int pass = col(header, "login_password", "password", "login password", "pass");
        int notes = col(header, "notes", "note", "extra", "comments", "comment", "notesplain", "secure note");
        int folder = col(header, "folder", "grouping", "group", "category", "tags", "vault");
        int totp = col(header, "login_totp", "totp", "otpauth", "one-time password", "otp", "authenticator", "2fa");
        int fav = col(header, "favorite", "fav");
        int type = col(header, "type");

        if (pass < 0 && notes < 0 && url < 0) { res.recognised = false; return res; }

        for (int r = 1; r < rows.size(); r++) {
            if (res.items.size() >= MAX_ROWS) { res.skipped++; continue; }
            List<String> row = rows.get(r);
            if (row.size() == 1 && row.get(0).trim().isEmpty()) continue;
            Item it = new Item();
            it.title = get(row, title).trim();
            it.url = get(row, url).trim();
            it.username = get(row, user);
            it.password = get(row, pass);
            it.notes = get(row, notes);
            it.folder = get(row, folder).trim();
            it.totp = get(row, totp).trim();
            String f = get(row, fav).trim();
            it.favorite = f.equals("1") || f.equalsIgnoreCase("true");
            String t = get(row, type).trim().toLowerCase(Locale.ROOT);

            if (it.title.isEmpty()) it.title = hostOf(it.url);
            boolean noCredential = it.password.isEmpty() && it.username.isEmpty() && it.url.isEmpty() && it.totp.isEmpty();
            if (t.equals("note") || t.equals("securenote") || t.equals("secure note")
                    || (noCredential && !it.notes.isEmpty())) {
                it.type = "note";
            }
            if (it.title.isEmpty() && it.password.isEmpty() && it.notes.isEmpty() && it.username.isEmpty()) {
                res.skipped++;
                continue;
            }
            if (it.title.isEmpty()) it.title = it.username;
            if (it.type.equals("note") && it.notes.isEmpty() && it.password.isEmpty()) { res.skipped++; continue; }
            res.items.add(it);
        }
        return res;
    }

    private static String hostOf(String url) {
        if (url == null) return "";
        String u = url.trim();
        int s = u.indexOf("://");
        if (s >= 0) u = u.substring(s + 3);
        int e = u.length();
        for (char c : new char[]{'/', '?', '#', ':'}) {
            int i = u.indexOf(c);
            if (i >= 0 && i < e) e = i;
        }
        u = u.substring(0, e);
        if (u.startsWith("www.")) u = u.substring(4);
        return u;
    }

    private static String get(List<String> row, int i) {
        return i >= 0 && i < row.size() && row.get(i) != null ? row.get(i) : "";
    }

    private static int col(List<String> header, String... names) {
        for (String n : names) {
            for (int i = 0; i < header.size(); i++) {
                if (header.get(i).trim().toLowerCase(Locale.ROOT).equals(n)) return i;
            }
        }
        return -1;
    }

    private static char detectDelimiter(String text) {
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        int comma = 0, semi = 0, tab = 0;
        boolean inQ = false;
        for (int i = 0; i < first.length(); i++) {
            char c = first.charAt(i);
            if (c == '"') inQ = !inQ;
            else if (!inQ) {
                if (c == ',') comma++;
                else if (c == ';') semi++;
                else if (c == '\t') tab++;
            }
        }
        if (tab > comma && tab > semi) return '\t';
        if (semi > comma) return ';';
        return ',';
    }

    /** RFC 4180 reader: quoted fields may contain delimiters, quotes ("") and newlines. */
    static List<List<String>> readRows(String text, char delim) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false, any = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else inQuotes = false;
                } else field.append(c);
            } else if (c == '"' && field.length() == 0) {
                inQuotes = true; any = true;
            } else if (c == delim) {
                row.add(field.toString()); field.setLength(0); any = true;
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') i++;
                if (any || field.length() > 0 || !row.isEmpty()) {
                    row.add(field.toString());
                    rows.add(row);
                }
                row = new ArrayList<>(); field.setLength(0); any = false;
                if (rows.size() > MAX_ROWS + 1) return rows;
            } else {
                field.append(c); any = true;
            }
        }
        if (any || field.length() > 0 || !row.isEmpty()) { row.add(field.toString()); rows.add(row); }
        return rows;
    }
}
