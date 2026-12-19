package pro.mikey.xray.search.suggest;

import java.util.Collection;
import java.util.Locale;

/** Levenshtein based "did you mean" for words that produced no usable candidate. */
public final class SuggestCorrections {
    private static final int MAX_LENGTH = 40;
    private static final int MAX_CANDIDATES = 4000;

    private SuggestCorrections() {
    }

    public static String nearest(String input, Collection<String> pool, int maxDistance) {
        if (input == null || input.isBlank() || pool == null || pool.isEmpty()) {
            return null;
        }

        String needle = input.trim().toLowerCase(Locale.ROOT);
        if (needle.length() > MAX_LENGTH) {
            return null;
        }

        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        int seen = 0;

        for (String candidate : pool) {
            if (candidate == null || candidate.isEmpty() || candidate.length() > MAX_LENGTH) {
                continue;
            }
            if (++seen > MAX_CANDIDATES) {
                break;
            }

            String word = candidate.toLowerCase(Locale.ROOT);
            if (word.equals(needle) || Math.abs(word.length() - needle.length()) > maxDistance) {
                continue;
            }

            int distance = distance(needle, word, maxDistance);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
                if (distance == 1) {
                    break;
                }
            }
        }

        return bestDistance <= maxDistance ? best : null;
    }

    /** Bounded Levenshtein: returns maxDistance + 1 once the limit is exceeded. */
    static int distance(String left, String right, int limit) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];

        for (int j = 0; j <= right.length(); j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            int rowMin = current[0];

            char leftChar = left.charAt(i - 1);
            for (int j = 1; j <= right.length(); j++) {
                int substitution = previous[j - 1] + (leftChar == right.charAt(j - 1) ? 0 : 1);
                int deletion = previous[j] + 1;
                int insertion = current[j - 1] + 1;
                current[j] = Math.min(substitution, Math.min(deletion, insertion));
                rowMin = Math.min(rowMin, current[j]);
            }

            if (rowMin > limit) {
                return limit + 1;
            }

            int[] swap = previous;
            previous = current;
            current = swap;
        }

        return previous[right.length()];
    }
}
