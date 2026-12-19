package pro.mikey.xray.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed search box content. Tokens are AND-ed together, a leading '-'
 * excludes a token and explicit prefixes select one field:
 * <pre>
 *   @namespace / mod:namespace      registry namespace
 *   #tag     / tag:tag              block tag (namespace optional)
 *   $id      / id:id                full registry id
 *   name:text / lang:text           localized name only
 *   py:text                         pinyin / pinyin initials only
 *   anything else                   any of the fields above
 * </pre>
 */
public final class SearchQuery {
    public enum Field {
        ANY, MOD, TAG, ID, NAME, PINYIN
    }

    public record Token(Field field, String text, boolean negate) {
        public boolean matches(SearchEntry entry) {
            switch (field) {
                case MOD -> {
                    return entry.namespace().contains(text);
                }
                case TAG -> {
                    for (String tag : entry.tags()) {
                        if (tag.contains(text)) {
                            return true;
                        }
                    }
                    return false;
                }
                case ID -> {
                    return entry.id().contains(text);
                }
                case NAME -> {
                    return entry.name().contains(text);
                }
                case PINYIN -> {
                    return containsAny(entry.pinyin(), text) || containsAny(entry.initials(), text);
                }
                default -> {
                    return entry.name().contains(text)
                            || entry.id().contains(text)
                            || entry.pinyin() != null && containsAny(entry.pinyin(), text)
                            || entry.initials() != null && containsAny(entry.initials(), text)
                            || anyTagContains(entry, text);
                }
            }
        }

        /** Higher is a better match; only meaningful when matches() returned true. */
        public int score(SearchEntry entry) {
            int best = 0;
            switch (field) {
                case MOD -> {
                    best = rank(entry.namespace(), text, 70, 40);
                }
                case TAG -> {
                    for (String tag : entry.tags()) {
                        best = Math.max(best, rank(tag, text, 40, 20));
                    }
                }
                case ID -> {
                    best = rank(entry.id(), text, 90, 50);
                }
                case NAME -> {
                    best = rank(entry.name(), text, 100, 60);
                }
                case PINYIN -> {
                    best = Math.max(rankAny(entry.pinyin(), text, 40, 20), rankAny(entry.initials(), text, 60, 30));
                }
                default -> {
                    best = Math.max(best, rank(entry.name(), text, 100, 60));
                    best = Math.max(best, rank(entry.id(), text, 90, 50));
                    best = Math.max(best, rankAny(entry.pinyin(), text, 40, 20));
                    best = Math.max(best, rankAny(entry.initials(), text, 60, 30));
                    for (String tag : entry.tags()) {
                        best = Math.max(best, rank(tag, text, 40, 20));
                    }
                }
            }
            return best;
        }
    }

    public static final SearchQuery EMPTY = new SearchQuery(List.of());

    private final List<Token> tokens;

    private SearchQuery(List<Token> tokens) {
        this.tokens = tokens;
    }

    public static SearchQuery parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return EMPTY;
        }

        List<Token> tokens = new ArrayList<>();
        for (String part : raw.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }

            boolean negate = part.length() > 1 && part.charAt(0) == '-';
            if (negate) {
                part = part.substring(1);
            }

            Field field = Field.ANY;
            String text = part;

            if (part.length() > 1 && part.charAt(0) == '@') {
                field = Field.MOD;
                text = part.substring(1);
            } else if (part.length() > 1 && part.charAt(0) == '#') {
                field = Field.TAG;
                text = part.substring(1);
            } else if (part.length() > 1 && part.charAt(0) == '$') {
                field = Field.ID;
                text = part.substring(1);
            } else if (part.startsWith("id:")) {
                field = Field.ID;
                text = part.substring(3);
            } else if (part.startsWith("name:") || part.startsWith("lang:")) {
                field = Field.NAME;
                text = part.substring(part.indexOf(':') + 1);
            } else if (part.startsWith("tag:")) {
                field = Field.TAG;
                text = part.substring(4);
            } else if (part.startsWith("mod:")) {
                field = Field.MOD;
                text = part.substring(4);
            } else if (part.startsWith("py:")) {
                field = Field.PINYIN;
                text = part.substring(3);
            }

            text = text.trim();
            if (!text.isEmpty()) {
                tokens.add(new Token(field, text, negate));
            }
        }

        return tokens.isEmpty() ? EMPTY : new SearchQuery(List.copyOf(tokens));
    }

    public boolean isEmpty() {
        return tokens.isEmpty();
    }

    public List<Token> tokens() {
        return tokens;
    }

    public boolean matches(SearchEntry entry) {
        for (Token token : tokens) {
            if (token.matches(entry) == token.negate()) {
                return false;
            }
        }
        return true;
    }

    public int score(SearchEntry entry) {
        int score = 0;
        for (Token token : tokens) {
            if (!token.negate()) {
                score += token.score(entry);
            }
        }
        return score;
    }

    private static boolean containsAny(String[] values, String text) {
        for (String value : values) {
            if (value.contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static int rankAny(String[] values, String text, int equal, int prefix) {
        int best = 0;
        for (String value : values) {
            best = Math.max(best, rank(value, text, equal, prefix));
        }
        return best;
    }

    private static boolean anyTagContains(SearchEntry entry, String text) {
        for (String tag : entry.tags()) {
            if (tag.contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static int rank(String value, String text, int equal, int prefix) {
        if (value.equals(text)) {
            return equal;
        }
        if (value.startsWith(text)) {
            return prefix;
        }
        return value.contains(text) ? Math.max(1, prefix / 2) : 0;
    }
}
