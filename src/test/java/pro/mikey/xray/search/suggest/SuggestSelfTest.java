package pro.mikey.xray.search.suggest;

import java.util.List;

/** Plain JVM self test for the ranking and typo logic; no Minecraft classes involved. */
public final class SuggestSelfTest {
    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        long now = 1_700_000_000_000L;
        long day = 86_400_000L;

        check("quality exact", 1.0, SuggestScore.quality("diamond", "diamond"));
        check("quality prefix", 0.8, SuggestScore.quality("dia", "diamond"));
        check("quality contains", 0.55, SuggestScore.quality("mond", "diamond"));
        check("quality none", 0.0, SuggestScore.quality("zzz", "diamond"));
        check("quality any best", 0.8, SuggestScore.qualityAny("dia", new String[] { "stone", "diamond" }));

        check("freshness now", 1.0, SuggestScore.freshness(now, now));
        check("freshness half life", 0.5, SuggestScore.freshness(now - 14 * day, now));
        check("freshness stale", 0.25, SuggestScore.freshness(now - 28 * day, now));

        checkTrue("recent beats stale", SuggestScore.score(5, now, 1.0, 0, now) > SuggestScore.score(5, now - 60 * day, 1.0, 0, now));
        checkTrue("frequent beats rare", SuggestScore.score(40, now, 1.0, 0, now) > SuggestScore.score(1, now, 1.0, 0, now));
        checkTrue("empty hits penalised", SuggestScore.score(5, now, 1.0, 3, now) < SuggestScore.score(5, now, 1.0, 0, now));
        checkTrue("exact beats contains", SuggestScore.score(5, now, 1.0, 0, now) > SuggestScore.score(5, now, 0.55, 0, now));

        check("distance transposition", 2, SuggestCorrections.distance("dimaond", "diamond", 3));
        check("distance identical", 0, SuggestCorrections.distance("diamond", "diamond", 2));
        check("distance bounded", 3, SuggestCorrections.distance("abcdef", "uvwxyz", 2));

        check("nearest finds typo", "diamond", SuggestCorrections.nearest("dimaond", List.of("stone", "diamond", "gold"), 2));
        check("nearest none", null, SuggestCorrections.nearest("zzzzzz", List.of("stone", "diamond"), 1));
        check("nearest skips exact", null, SuggestCorrections.nearest("diamond", List.of("diamond"), 2));

        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(String label, Object expected, Object actual) {
        boolean ok;
        if (expected instanceof Double left && actual instanceof Double right) {
            ok = Math.abs(left - right) < 1.0e-9;
        } else {
            ok = expected == null ? actual == null : expected.equals(actual);
        }
        report(label, ok, String.valueOf(expected), String.valueOf(actual));
    }

    private static void checkTrue(String label, boolean condition) {
        report(label, condition, "true", String.valueOf(condition));
    }

    private static void report(String label, boolean ok, String expected, String actual) {
        if (ok) {
            passed++;
            System.out.println("PASS " + label);
        } else {
            failed++;
            System.out.println("FAIL " + label + " expected=" + expected + " actual=" + actual);
        }
    }
}
