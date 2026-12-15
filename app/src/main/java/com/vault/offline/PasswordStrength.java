package com.vault.offline;

import java.util.Locale;
import java.util.HashSet;
import java.util.Set;

/** Offline, conservative password-strength estimator. This is a heuristic, not a breach check. */
public final class PasswordStrength {
    private PasswordStrength() {}

    public static final class Result {
        public final String label;
        public final int score; // 0..4
        public final double estimatedBits;
        public final boolean weak;
        Result(String label, int score, double bits, boolean weak) {
            this.label = label; this.score = score; this.estimatedBits = bits; this.weak = weak;
        }
    }

    private static final Set<String> COMMON = new HashSet<>();
    static {
        String[] words = ("password,password1,password123,passw0rd,admin,administrator, welcome,"
          + "letmein,qwerty,qwertyuiop,asdfgh,asdfghjkl,zxcvbn, iloveyou, monkey,dragon,football,"
          + " baseball, sunshine, princess,master, shadow,superman, trustno1,login,secret,"
          + "123456,1234567,12345678,123456789,1234567890,111111,000000,121212,654321,987654321,"
          + "abc123,abc12345,1q2w3e4r,1qaz2wsx,qazwsx,zaq12wsx, pass123, changeme, test123,"
          + "qwerty123, password!, password2024, password2025, password2026").split(",");
        for (String w : words) COMMON.add(w.trim());
    }

    public static Result evaluate(String raw) {
        if (raw == null || raw.length() == 0) return new Result("Very Weak", 0, 0, true);
        // Cap the analysed length: the regex checks below must stay fast while typing
        // very long input. Anything beyond 256 characters cannot lower the rating anyway.
        String p = raw.length() > 256 ? raw.substring(0, 256) : raw;
        String lower = p.toLowerCase(Locale.ROOT);
        String normalized = normalize(lower);
        int n = p.length();
        boolean common = COMMON.contains(lower) || COMMON.contains(normalized)
                || containsCommon(normalized);
        boolean sequence = hasSequence(lower);
        boolean keyboard = hasKeyboardWalk(lower);
        boolean repeated = hasRepetition(p);
        boolean datePattern = containsDateOrYear(lower);
        boolean nameDatePattern = hasNameLikeDateCombination(normalized);
        boolean personalPattern = hasPersonalWordPattern(normalized);
        boolean predictable = common || sequence || keyboard || repeated || datePattern || nameDatePattern || personalPattern;

        int pool = 0;
        boolean lo=false, up=false, digit=false, symbol=false;
        for (int i=0;i<n;i++) {
            char c=p.charAt(i);
            if (Character.isLowerCase(c)) lo=true;
            else if (Character.isUpperCase(c)) up=true;
            else if (Character.isDigit(c)) digit=true;
            else symbol=true;
        }
        if (lo) pool+=26; if (up) pool+=26; if (digit) pool+=10; if (symbol) pool+=33;
        double bits = pool <= 1 ? 0 : n * (Math.log(pool) / Math.log(2));

        // Reduce the naive charset estimate for recognizable human patterns.
        if (common) bits = Math.min(bits, 8);
        if (keyboard) bits -= Math.min(24, n * 2.2);
        if (sequence) bits -= Math.min(22, n * 1.8);
        if (repeated) bits -= Math.min(28, n * 2.5);
        if (datePattern) bits -= 22;
        if (nameDatePattern) bits = Math.min(bits - 18, 22);
        if (personalPattern) bits = Math.min(bits - 12, 30);
        if (hasWordAndSuffix(normalized)) bits -= 18;
        if (n < 8) bits = Math.min(bits, 18);
        else if (n < 10) bits = Math.min(bits, 28);
        else if (n < 12) bits = Math.min(bits, 38);
        bits = Math.max(0, bits);

        // Conservative categories: length alone can never make a predictable password strong.
        int score;
        if (common || (n < 8) || bits < 20 || nameDatePattern) score = 0;
        else if (bits < 30 || n < 10 || (predictable && n < 16) || (datePattern && n < 20)) score = 1;
        else if (bits < 45 || n < 14 || predictable || datePattern) score = 2;
        else if (bits < 70 || n < 18) score = 3;
        else score = 4;
        String[] labels = {"Very Weak", "Weak", "Fair", "Strong", "Very Strong"};
        return new Result(labels[score], score, bits, score <= 1);
    }

    private static String normalize(String s) {
        return s.replace('0','o').replace('1','i').replace('3','e').replace('4','a')
                .replace('@','a').replace('$','s').replace('5','s').replace('7','t');
    }
    private static boolean containsCommon(String s) {
        String[] roots = {"password","qwerty","welcome","admin","letmein","iloveyou","monkey","dragon","football","baseball","princess","sunshine","master","secret","login","abc123"};
        for (String root : roots) if (s.contains(root)) return true;
        return false;
    }
    private static boolean hasSequence(String s) {
        String x = s.replaceAll("[^a-z0-9]", "");
        int run=1;
        for (int i=1;i<x.length();i++) {
            char a=x.charAt(i-1), b=x.charAt(i);
            if (b-a==1 || a-b==1) { run++; if (run>=4) return true; }
            else run=1;
        }
        return x.contains("123") || x.contains("234") || x.contains("345") || x.contains("456")
                || x.contains("789") || x.contains("987") || x.contains("321") || x.contains("cba");
    }
    private static boolean hasKeyboardWalk(String s) {
        String[] rows = {"qwertyuiop","asdfghjkl","zxcvbnm","1234567890","!@#$%^&*()"};
        String x=s.toLowerCase(Locale.ROOT);
        for (String row : rows) {
            for (int i=0;i<=row.length()-4;i++) {
                String a=row.substring(i,i+4), b=new StringBuilder(a).reverse().toString();
                if (x.contains(a) || x.contains(b)) return true;
            }
        }
        return x.contains("qwer") || x.contains("asdf") || x.contains("zxcv");
    }
    private static boolean hasRepetition(String s) {
        if (s.matches("(?s).*(.)\\1{2,}.*")) return true;
        int n=s.length();
        for (int unit=1;unit<=Math.min(4,n/2);unit++) {
            if (n % unit == 0) {
                String part=s.substring(0,unit); boolean same=true;
                for (int i=unit;i<n;i+=unit) if (!s.regionMatches(i,part,0,unit)) { same=false; break; }
                if (same && n/unit>=3) return true;
            }
        }
        return false;
    }
    private static boolean containsDateOrYear(String s) {
        String x = s.toLowerCase(Locale.ROOT);
        if (x.matches(".*(19|20)\\d{2}.*")) return true;
        if (x.matches(".*\\d{1,2}[-./]\\d{1,2}[-./]\\d{2,4}.*")) return true;
        if (x.matches(".*\\d{6,8}.*")) return true; // compact date candidates
        return false;
    }
    private static boolean hasNameLikeDateCombination(String s) {
        // Any alphabetic token of 3+ chars adjacent to a recognizable calendar date,
        // including compact dates (DDMMYYYY / YYYYMMDD) and common separators.
        String x = s.replaceAll("[^a-z0-9]", "");
        boolean hasWord = x.matches(".*[a-z]{3,}.*");
        if (!hasWord) return false;
        return containsDateOrYear(x) || x.matches(".*[a-z]{3,}(0?[1-9]|[12][0-9]|3[01])(0?[1-9]|1[0-2])((19|20)?[0-9]{2}).*")
                || x.matches(".*((19|20)[0-9]{2})(0?[1-9]|1[0-2])(0?[1-9]|[12][0-9]|3[01])[a-z]*.*");
    }
    private static boolean hasPersonalWordPattern(String s) {
        // Conservative detection of a word followed/preceded by numeric or date-like suffixes.
        if (s.matches(".*[a-z]{3,}(19|20)?[0-9]{2,8}.*")) return true;
        if (s.matches(".*[0-9]{2,8}[a-z]{3,}.*")) return true;
        String[] months = {"january","february","march","april","may","june","july","august","september","october","november","december",
                "ianuarie","februarie","martie","aprilie","mai","iunie","iulie","august","septembrie","octombrie","noiembrie","decembrie"};
        for (String m : months) if (s.contains(m)) return true;
        return false;
    }
    private static boolean hasWordAndSuffix(String s) {
        return s.matches("[a-z]{3,}(19|20)?\\d{1,4}[!@#$%._-]*")
                || s.matches("[a-z]{3,}[!@#$%._-]+\\d{1,4}");
    }
}
