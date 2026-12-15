package com.vault.offline;

import java.util.List;

/** Plain-JVM tests for the pure logic (no Android needed). Run with tests/run.sh */
public class LogicTest {
    static int fails = 0, passes = 0;

    static void eq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (ok) passes++; else { fails++; System.out.println("FAIL " + name + ": want <" + want + "> got <" + got + ">"); }
    }

    public static void main(String[] a) {
        byte[] k1 = Totp.ascii("12345678901234567890");
        byte[] k256 = Totp.ascii("12345678901234567890123456789012");
        byte[] k512 = Totp.ascii("1234567890123456789012345678901234567890123456789012345678901234");
        Totp s1 = Totp.raw(k1, 8, 30, "SHA1");
        Totp s256 = Totp.raw(k256, 8, 30, "SHA256");
        Totp s512 = Totp.raw(k512, 8, 30, "SHA512");
        long[] t = {59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L};
        String[] w1 = {"94287082", "07081804", "14050471", "89005924", "69279037", "65353130"};
        String[] w256 = {"46119246", "68084774", "67062674", "91819424", "90698825", "77737706"};
        String[] w512 = {"90693936", "25091201", "99943326", "93441116", "38618901", "47863826"};
        for (int i = 0; i < t.length; i++) {
            eq("sha1@" + t[i], w1[i], s1.code(t[i] * 1000L));
            eq("sha256@" + t[i], w256[i], s256.code(t[i] * 1000L));
            eq("sha512@" + t[i], w512[i], s512.code(t[i] * 1000L));
        }

        // Base32 (RFC 4648 vectors)
        eq("b32 foobar", "foobar", new String(Base32.decode("MZXW6YTBOI======")));
        eq("b32 foob", "foob", new String(Base32.decode("MZXW6YQ=")));
        eq("b32 spaces+lower", "foobar", new String(Base32.decode("mzxw 6ytb-oi")));
        eq("b32 invalid", null, Base32.decode("MZXW1"));
        eq("b32 empty", null, Base32.decode("  "));

        // Bare secret: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ == "12345678901234567890"
        Totp bare = Totp.parse("GEZD GNBV GY3T QOJQ GEZD GNBV GY3T QOJQ");
        eq("bare parse", true, bare != null);
        eq("bare code", "287082", bare.code(59_000L));
        eq("bare 6 digits", 6, bare.digits);

        // otpauth URI
        Totp u = Totp.parse("otpauth://totp/GitHub:me%40example.com?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=GitHub&digits=8&period=30&algorithm=SHA1");
        eq("uri parse", true, u != null);
        eq("uri code", "94287082", u.code(59_000L));
        eq("uri issuer", "GitHub", u.issuer);
        eq("uri account", "me@example.com", u.account);
        Totp u2 = Totp.parse("otpauth://totp/x?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&period=60");
        eq("uri period", 60, u2.period);
        eq("hotp rejected", null, Totp.parse("otpauth://hotp/x?secret=GEZDGNBVGY3TQOJQ&counter=1"));
        eq("bad algo rejected", null, Totp.parse("otpauth://totp/x?secret=GEZDGNBVGY3TQOJQ&algorithm=MD5"));
        eq("bad digits rejected", null, Totp.parse("otpauth://totp/x?secret=GEZDGNBVGY3TQOJQ&digits=12"));
        eq("short secret rejected", null, Totp.parse("MZXW6"));
        eq("garbage rejected", null, Totp.parse("not a secret!"));
        eq("remaining at 59s", 1, s1.secondsRemaining(59_000L));
        eq("remaining at 60s", 30, s1.secondsRemaining(60_000L));
        eq("group6", "123 456", Totp.group("123456"));
        eq("group8", "1234 5678", Totp.group("12345678"));

        // CSV
        String bw = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n"
                + "Work,1,login,GitHub,\"line1\nline2\",,0,https://github.com,me,\"pa\"\"ss,word\",GEZDGNBVGY3TQOJQ\n"
                + ",,note,My note,secret text,,0,,,,\n";
        CsvImport.Result r = CsvImport.parse(bw);
        eq("bw recognised", true, r.recognised);
        eq("bw count", 2, r.items.size());
        CsvImport.Item i0 = r.items.get(0);
        eq("bw title", "GitHub", i0.title);
        eq("bw folder", "Work", i0.folder);
        eq("bw fav", true, i0.favorite);
        eq("bw notes multiline", "line1\nline2", i0.notes);
        eq("bw password quotes+comma", "pa\"ss,word", i0.password);
        eq("bw totp", "GEZDGNBVGY3TQOJQ", i0.totp);
        eq("bw note type", "note", r.items.get(1).type);
        eq("bw note body", "secret text", r.items.get(1).notes);

        String chrome = "name,url,username,password,note\r\nexample.com,https://example.com/login,bob,hunter2,\r\n,https://www.site.org/a,alice,pw,\r\n";
        CsvImport.Result c = CsvImport.parse(chrome);
        eq("chrome count", 2, c.items.size());
        eq("chrome title from host", "site.org", c.items.get(1).title);
        eq("chrome user", "bob", c.items.get(0).username);

        String semi = "Name;Url;Username;Password\nA;https://a.io;u;p\n";
        eq("semicolon delimiter", 1, CsvImport.parse(semi).items.size());
        eq("unknown csv", false, CsvImport.parse("foo,bar\n1,2\n").recognised);
        eq("empty csv", false, CsvImport.parse("").recognised);
        eq("bom", true, CsvImport.parse("﻿name,url,username,password\nx,y,z,w\n").recognised);

        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
