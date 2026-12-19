package pro.mikey.xray.search.suggest;

/** One row of the suggestion panel: what the player sees versus what is searched. */
public final class Suggestion {
    public enum Source {
        FAVORITE("F", 0xFFFFC94D),
        RECENT("R", 0xFFB07CFF),
        FREQUENT("C", 0xFF7FD1FF),
        LAST("L", 0xFF7FE0A8),
        RECOMMEND("S", 0xFFD7D7D7),
        MOD("M", 0xFF63C7FF),
        TAG("T", 0xFFFF9E64),
        NAME("N", 0xFFEDEDED),
        SYNTAX("X", 0xFF8FC6FF),
        FIX("?", 0xFFFF6B6B);

        public final String badge;
        public final int color;

        Source(String badge, int color) {
            this.badge = badge;
            this.color = color;
        }
    }

    public final String display;
    public final String query;
    public final Source source;
    public final String hint;
    public final double score;

    public Suggestion(String display, String query, Source source, String hint, double score) {
        this.display = display;
        this.query = query == null || query.isBlank() ? display : query;
        this.source = source == null ? Source.NAME : source;
        this.hint = hint == null ? "" : hint;
        this.score = score;
    }

    public static Suggestion of(String text, Source source) {
        return new Suggestion(text, text, source, "", 0);
    }

    /** True when the row shows a different string than the one it searches. */
    public boolean translates() {
        return !display.equalsIgnoreCase(query);
    }
}
