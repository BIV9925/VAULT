package com.vault.offline;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

public final class PasswordGenerator {
    private static final SecureRandom RNG = new SecureRandom();
    private PasswordGenerator() {}

    public static String generate(int length, boolean upper, boolean lower,
                                  boolean digits, boolean symbols, boolean avoidAmbiguous) {
        if (length < 8 || length > 128) throw new IllegalArgumentException("Length must be 8–128.");
        List<String> groups = new ArrayList<>();
        if (upper) groups.add(avoidAmbiguous ? "ABCDEFGHJKLMNPQRSTUVWXYZ" : "ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        if (lower) groups.add(avoidAmbiguous ? "abcdefghijkmnopqrstuvwxyz" : "abcdefghijklmnopqrstuvwxyz");
        if (digits) groups.add(avoidAmbiguous ? "23456789" : "0123456789");
        if (symbols) groups.add("!@#$%^&*()-_=+[]{};:,.?");
        if (groups.isEmpty()) throw new IllegalArgumentException("Select at least one character set.");
        StringBuilder all = new StringBuilder();
        for (String g : groups) all.append(g);
        char[] result = new char[length];
        for (int i = 0; i < groups.size() && i < length; i++)
            result[i] = groups.get(i).charAt(RNG.nextInt(groups.get(i).length()));
        for (int i = groups.size(); i < length; i++)
            result[i] = all.charAt(RNG.nextInt(all.length()));
        for (int i = result.length - 1; i > 0; i--) {
            int j = RNG.nextInt(i + 1);
            char t = result[i]; result[i] = result[j]; result[j] = t;
        }
        return new String(result);
    }

    public static String passphrase(int words) {
        if (words < 4 || words > 12) throw new IllegalArgumentException("Choose 4–12 words.");
        String[] bank = ("amber anchor apple april arch artist atlas autumn bamboo beacon berry birch " +
                "black blue breeze brick brook cactus candle canyon cedar cherry circle cloud cobalt " +
                "comet copper coral cosmic cricket crystal dawn delta desert diamond dolphin dragon " +
                "dream eagle earth echo ember engine falcon fern field flame forest fossil galaxy garden " +
                "garlic glacier gold granite harbor hazel honey horizon island ivory jade jazz jungle " +
                "kettle kiwi lantern lemon lilac linen lotus lunar maple marble meadow melody meteor mint " +
                "mirror mist monarch mountain museum nebula nickel night north ocean olive orbit orchid " +
                "otter paper peach pearl pepper phoenix piano pine planet plum pocket polar prism quartz " +
                "rabbit radar rainbow raven river rocket saffron sailor salmon satin shadow silver sky " +
                "slate solar spirit spring spruce star stone storm summit sunset swift temple tiger timber " +
                "topaz tulip velvet violet walnut water willow winter wolf wonder yellow zephyr").split(" ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < words; i++) {
            if (i > 0) out.append('-');
            out.append(bank[RNG.nextInt(bank.length)]);
        }
        out.append('-').append(10 + RNG.nextInt(90));
        return out.toString();
    }
}
