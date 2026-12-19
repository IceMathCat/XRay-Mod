package pro.mikey.xray.search.suggest;

/** Ranking shared by every candidate source: frequency x freshness x match quality. */
public final class SuggestScore {
    /** Ranking half life of the freshness factor, in days. */
    private static final double HALF_LIFE_DAYS = 14.0;
    private static final double MILLIS_PER_DAY = 86_400_000.0;

    private SuggestScore() {
    }

    public static double freshness(long lastUsedMillis, long nowMillis) {
        if (lastUsedMillis <= 0) {
            return 0.0;
        }
        double days = Math.max(0.0, (nowMillis - lastUsedMillis) / MILLIS_PER_DAY);
        return Math.pow(0.5, days / HALF_LIFE_DAYS);
    }

    public static double score(int count, long lastUsedMillis, double quality, int emptyHits, long nowMillis) {
        double base = 0.35 + Math.log1p(Math.max(0, count));
        double fresh = 0.25 + freshness(lastUsedMillis, nowMillis);
        double penalty = Math.min(0.75, Math.max(0, emptyHits) * 0.15);
        return base * fresh * Math.max(0.0, quality) - penalty;
    }

    /** 1.0 exact, 0.8 prefix, 0.55 contains, 0.45 pinyin/initials, 0 otherwise. */
    public static double quality(String needle, String haystack) {
        if (haystack == null || haystack.isEmpty() || needle == null || needle.isEmpty()) {
            return 0.0;
        }
        String n = needle.toLowerCase(java.util.Locale.ROOT);
        String h = haystack.toLowerCase(java.util.Locale.ROOT);
        if (h.equals(n)) {
            return 1.0;
        }
        if (h.startsWith(n)) {
            return 0.8;
        }
        if (h.contains(n)) {
            return 0.55;
        }
        return 0.0;
    }

    public static double qualityAny(String needle, String[] haystacks) {
        double best = 0.0;
        if (haystacks == null) {
            return best;
        }
        for (String haystack : haystacks) {
            best = Math.max(best, quality(needle, haystack));
            if (best >= 1.0) {
                return best;
            }
        }
        return best;
    }
}
