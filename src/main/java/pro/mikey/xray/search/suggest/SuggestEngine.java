package pro.mikey.xray.search.suggest;

import net.minecraft.client.resources.language.I18n;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.search.BlockSearchIndex;
import pro.mikey.xray.search.SearchEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Builds the candidate rows for the search box.
 *
 * <p>The important idea borrowed from address bar style search: the row the
 * player sees is not always the text that gets searched. A mod display name
 * resolves to {@code @namespace}, a block name resolves to an entry of the tag
 * table, and history rows are re-ranked by frequency, freshness and how well
 * they match what was typed.</p>
 */
public final class SuggestEngine {
    private static final int MAX_QUERY_LENGTH = 96;
    private static String lastSettled = "";

    private static List<String> recommendCache = List.of();
    private static long recommendBuiltAt = 0L;

    private SuggestEngine() {
    }

    public record Page(String label, List<Suggestion> items) {
    }

    public static List<Page> pages(String input) {
        String raw = input == null ? "" : input.trim();
        if (raw.isEmpty()) {
            return browsePages();
        }

        List<Suggestion> hits = filter(raw, 96);
        if (hits.isEmpty()) {
            return List.of(new Page(I18n.get("xray.suggest.page.none"), List.of()));
        }

        int rows = rowsPerPage();
        int total = (hits.size() + rows - 1) / rows;
        List<Page> pages = new ArrayList<>(total);
        for (int page = 0; page < total; page++) {
            int from = page * rows;
            int to = Math.min(hits.size(), from + rows);
            String label = total == 1 ? I18n.get("xray.suggest.page.match") : I18n.get("xray.suggest.page.match") + " " + (page + 1) + "/" + total;
            pages.add(new Page(label, new ArrayList<>(hits.subList(from, to))));
        }
        return pages;
    }

    public static List<Suggestion> filter(String input, int limit) {
        String raw = input == null ? "" : input.trim();
        if (raw.isEmpty() || raw.length() > MAX_QUERY_LENGTH) {
            return List.of();
        }

        String lower = raw.toLowerCase(Locale.ROOT);
        boolean asciiInput = isAscii(lower);
        SuggestionStore store = SuggestionStore.get();
        store.load();

        BlockAliasIndex aliases = BlockAliasIndex.get();
        aliases.ensureBuilt();

        long now = System.currentTimeMillis();
        Map<String, Suggestion> byQuery = new LinkedHashMap<>();

        for (SuggestionStore.Entry entry : store.history()) {
            if (entry.word == null || entry.word.isBlank() || store.isBanned(entry.word)) {
                continue;
            }
            double quality = SuggestScore.quality(lower, entry.word);
            if (quality <= 0) {
                continue;
            }
            Suggestion.Source source = store.isFavorite(entry.word)
                    ? Suggestion.Source.FAVORITE
                    : entry.count > 1 ? Suggestion.Source.FREQUENT : Suggestion.Source.RECENT;
            add(byQuery, new Suggestion(entry.word, resolve(entry.word), source, "",
                    SuggestScore.score(entry.count, entry.lastUsed, quality, entry.emptyHits, now)));
        }

        addSyntax(byQuery, lower, aliases, store);

        int budget = 16;
        for (SearchEntry entry : BlockSearchIndex.get().allEntries()) {
            if (budget <= 0) {
                break;
            }
            double quality = SuggestScore.quality(lower, entry.name());
            if (asciiInput && quality < 0.85) {
                double pinyin = Math.max(SuggestScore.qualityAny(lower, entry.pinyin()), SuggestScore.qualityAny(lower, entry.initials()));
                quality = Math.max(quality, pinyin * 0.85);
            }
            if (quality <= 0) {
                continue;
            }
            budget--;
            add(byQuery, new Suggestion(displayName(entry, aliases), entry.name(), Suggestion.Source.NAME, entry.id(), 0.6 * quality));
        }

        if (byQuery.size() < 2 && correctionsEnabled()) {
            String fix = SuggestCorrections.nearest(lower, correctionPool(aliases, store), 2);
            if (fix != null && !fix.equalsIgnoreCase(lower)) {
                add(byQuery, new Suggestion(fix, resolve(fix), Suggestion.Source.FIX, I18n.get("xray.suggest.didyoumean"), 0.30));
            }
        }

        List<Suggestion> out = new ArrayList<>(byQuery.values());
        out.sort(Comparator.comparingDouble((Suggestion suggestion) -> suggestion.score).reversed());
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    public static String inlineCompletion(String input, List<Suggestion> hits) {
        if (input == null || input.isBlank() || hits == null || hits.isEmpty() || !inlineCompletionEnabled()) {
            return "";
        }

        String suffix = hits.get(0).query;
        if (suffix.length() <= input.length() || suffix.length() > MAX_QUERY_LENGTH) {
            return "";
        }
        if (!suffix.toLowerCase(Locale.ROOT).startsWith(input.toLowerCase(Locale.ROOT))) {
            return "";
        }
        return suffix.substring(input.length());
    }

    /** The text that is actually searched for a row the player typed or saw. */
    public static String resolve(String word) {
        String text = word == null ? "" : word.trim();
        if (text.isEmpty()) {
            return text;
        }

        String lower = text.toLowerCase(Locale.ROOT);
        if (text.startsWith("@") || text.startsWith("#") || text.startsWith("$")) {
            return text;
        }
        for (String prefix : new String[] { "id:", "py:", "name:", "lang:", "tag:", "mod:" }) {
            if (lower.startsWith(prefix)) {
                return text;
            }
        }

        BlockAliasIndex aliases = BlockAliasIndex.get();
        aliases.ensureBuilt();

        if (!aliases.idsForName(lower).isEmpty()) {
            return text;
        }

        String namespace = aliases.namespaceFor(lower);
        return namespace == null ? text : "@" + namespace;
    }

    public static void noteSettled(String query, int resultCount) {
        String text = query == null ? "" : query.trim();
        if (text.length() < 2 || text.length() > 64 || text.equalsIgnoreCase(lastSettled)) {
            return;
        }
        lastSettled = text;

        SuggestionStore store = SuggestionStore.get();
        store.forgetPrefixes(text);
        store.recordSearch(text, resultCount > 0);
    }

    public static void notePicked(String query, String blockId) {
        if (blockId == null || blockId.isBlank()) {
            return;
        }
        SuggestionStore.get().recordPick(query, blockId, BlockAliasIndex.get().name(blockId));
    }

    // ---------------------------------------------------------------- browse

    private static List<Page> browsePages() {
        SuggestionStore store = SuggestionStore.get();
        store.load();

        BlockAliasIndex aliases = BlockAliasIndex.get();
        aliases.ensureBuilt();

        List<Page> pages = new ArrayList<>();
        List<Suggestion> mixed = new ArrayList<>();

        takeWords(mixed, store.favorites(), quota("favorites"), Suggestion.Source.FAVORITE);
        takeWords(mixed, store.recent(24), quota("recent"), Suggestion.Source.RECENT);
        takeWords(mixed, store.frequent(24), quota("frequent"), Suggestion.Source.FREQUENT);
        takeBlocks(mixed, store.recentPickIds(quota("lastPicks")), aliases, Suggestion.Source.LAST);
        List<String> recommended = recommend(quota("recommend"));
        takeWords(mixed, recommended, recommended.size(), Suggestion.Source.RECOMMEND);

        if (!mixed.isEmpty()) {
            pages.add(new Page(I18n.get("xray.suggest.page.mixed"), mixed));
        }

        addWordPage(pages, I18n.get("xray.suggest.page.favorite"), store.favorites(), Suggestion.Source.FAVORITE);
        addWordPage(pages, I18n.get("xray.suggest.page.recent"), store.recent(40), Suggestion.Source.RECENT);
        addWordPage(pages, I18n.get("xray.suggest.page.frequent"), store.frequent(40), Suggestion.Source.FREQUENT);

        List<Suggestion> mods = new ArrayList<>();
        for (String namespace : aliases.namespaces()) {
            mods.add(new Suggestion(aliases.displayForNamespace(namespace), "@" + namespace, Suggestion.Source.MOD, namespace, 0));
        }
        mods.sort(Comparator.comparing((Suggestion suggestion) -> suggestion.display.toLowerCase(Locale.ROOT)));
        addPage(pages, I18n.get("xray.suggest.page.mod"), mods);

        List<Suggestion> tags = new ArrayList<>();
        List<String> tagIds = new ArrayList<>(aliases.tagIds());
        tagIds.sort(Comparator.comparingInt((String id) -> -aliases.blocksForTag(id).size()));
        for (String tagId : tagIds) {
            if (tags.size() >= 80) {
                break;
            }
            tags.add(new Suggestion("#" + tagId, "#" + tagId, Suggestion.Source.TAG, I18n.get("xray.suggest.count", aliases.blocksForTag(tagId).size()), 0));
        }
        addPage(pages, I18n.get("xray.suggest.page.tag"), tags);

        addPage(pages, I18n.get("xray.suggest.page.example"), examples());
        return pages.isEmpty() ? List.of(new Page(I18n.get("xray.suggest.page.example"), examples())) : pages;
    }

    private static List<Suggestion> examples() {
        List<Suggestion> out = new ArrayList<>();
        out.add(new Suggestion("@minecraft", "@minecraft", Suggestion.Source.SYNTAX, I18n.get("xray.suggest.example.mod"), 0));
        out.add(new Suggestion("#forge:ores", "#forge:ores", Suggestion.Source.SYNTAX, I18n.get("xray.suggest.example.tag"), 0));
        out.add(new Suggestion("#minecraft:logs", "#minecraft:logs", Suggestion.Source.SYNTAX, I18n.get("xray.suggest.example.tag"), 0));
        out.add(new Suggestion("id:ore", "id:ore", Suggestion.Source.SYNTAX, I18n.get("xray.suggest.example.id"), 0));
        out.add(new Suggestion("py:kuang", "py:kuang", Suggestion.Source.SYNTAX, I18n.get("xray.suggest.example.pinyin"), 0));
        return out;
    }

    /** Words mined from what the player actually opened, plus a stable ore sample. */
    private static List<String> recommend(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (!recommendCache.isEmpty() && now - recommendBuiltAt < 600_000L) {
            return recommendCache.subList(0, Math.min(limit, recommendCache.size()));
        }

        BlockAliasIndex aliases = BlockAliasIndex.get();
        List<String> pool = new ArrayList<>();

        for (String tagId : new String[] { "forge:ores", "c:ores" }) {
            for (String id : aliases.blocksForTag(tagId)) {
                String name = aliases.name(id);
                if (!name.isBlank() && !pool.contains(name)) {
                    pool.add(name);
                }
            }
            if (!pool.isEmpty()) {
                break;
            }
        }

        if (pool.isEmpty()) {
            for (String id : SuggestionStore.get().recentPickIds(8)) {
                String name = aliases.name(id);
                if (!name.isBlank() && !pool.contains(name)) {
                    pool.add(name);
                }
            }
        }

        Collections.shuffle(pool, new Random(now / 86_400_000L));
        recommendCache = List.copyOf(pool);
        recommendBuiltAt = now;
        return recommendCache.subList(0, Math.min(limit, recommendCache.size()));
    }

    // ---------------------------------------------------------------- syntax

    private static void addSyntax(Map<String, Suggestion> out, String lower, BlockAliasIndex aliases, SuggestionStore store) {
        if (lower.startsWith("@") || lower.startsWith("mod:")) {
            String rest = lower.startsWith("@") ? lower.substring(1) : lower.substring(4);
            for (String namespace : aliases.namespaces()) {
                String display = aliases.displayForNamespace(namespace);
                if (matches(rest, namespace, display)) {
                    add(out, new Suggestion(display, "@" + namespace, Suggestion.Source.MOD, namespace, 1.2));
                }
            }
            return;
        }

        if (lower.startsWith("#") || lower.startsWith("tag:")) {
            String rest = lower.startsWith("#") ? lower.substring(1) : lower.substring(4);
            for (String tagId : aliases.tagIds()) {
                if (tagId.contains(rest)) {
                    add(out, new Suggestion("#" + tagId, "#" + tagId, Suggestion.Source.TAG,
                            aliases.blocksForTag(tagId).size() + " 个方块", 1.2));
                }
            }
            for (BlockAliasIndex.TagInfo tag : aliases.matchingTags(rest, 8)) {
                add(out, new Suggestion("#" + tag.id, "#" + tag.id, Suggestion.Source.TAG, I18n.get("xray.suggest.count", tag.blocks), 0.9));
            }
            return;
        }

        if (lower.startsWith("py:") || lower.startsWith("id:")) {
            boolean pinyinMode = lower.startsWith("py:");
            String rest = lower.substring(3);
            int budget = 8;
            for (SearchEntry entry : BlockSearchIndex.get().allEntries()) {
                if (budget <= 0) {
                    break;
                }
                boolean hit = pinyinMode
                        ? SuggestScore.qualityAny(rest, entry.pinyin()) > 0 || SuggestScore.qualityAny(rest, entry.initials()) > 0
                        : entry.id().contains(rest);
                if (!hit) {
                    continue;
                }
                budget--;
                add(out, new Suggestion(displayName(entry, aliases), (pinyinMode ? "py:" : "id:") + entry.id(),
                        Suggestion.Source.SYNTAX, entry.id(), 0.9));
            }
            return;
        }

        for (String namespace : aliases.namespaces()) {
            String display = aliases.displayForNamespace(namespace);
            if (display.toLowerCase(Locale.ROOT).startsWith(lower) || namespace.startsWith(lower)) {
                add(out, new Suggestion(display, "@" + namespace, Suggestion.Source.MOD, namespace, 0.75));
            }
        }
        for (BlockAliasIndex.TagInfo tag : aliases.matchingTags(lower, 4)) {
            if (!store.isBanned("#" + tag.id)) {
                add(out, new Suggestion("#" + tag.id, "#" + tag.id, Suggestion.Source.TAG, I18n.get("xray.suggest.count", tag.blocks), 0.55));
            }
        }
    }

    private static List<String> correctionPool(BlockAliasIndex aliases, SuggestionStore store) {
        List<String> pool = new ArrayList<>();
        for (SuggestionStore.Entry entry : store.history()) {
            if (entry.word != null && !entry.word.isBlank()) {
                pool.add(entry.word);
            }
        }
        for (String display : aliases.displayNames()) {
            pool.add(display);
        }
        for (String tagId : aliases.tagIds()) {
            pool.add("#" + tagId);
        }
        return pool;
    }

    // ---------------------------------------------------------------- helpers

    private static void addWordPage(List<Page> pages, String label, List<String> words, Suggestion.Source source) {
        List<Suggestion> rows = new ArrayList<>();
        takeWords(rows, words, Integer.MAX_VALUE, source);
        addPage(pages, label, rows);
    }

    private static void addPage(List<Page> pages, String label, List<Suggestion> rows) {
        int rowsPerPage = rowsPerPage();
        for (int from = 0; from < rows.size(); from += rowsPerPage) {
            int to = Math.min(rows.size(), from + rowsPerPage);
            String suffix = rows.size() > rowsPerPage ? " " + (from / rowsPerPage + 1) : "";
            pages.add(new Page(label + suffix, new ArrayList<>(rows.subList(from, to))));
        }
    }

    private static void takeWords(List<Suggestion> out, List<String> words, int limit, Suggestion.Source source) {
        SuggestionStore store = SuggestionStore.get();
        int taken = 0;
        for (String word : words) {
            if (taken >= limit || out.size() >= 64) {
                break;
            }
            if (word == null || word.isBlank() || store.isBanned(word)) {
                continue;
            }
            out.add(new Suggestion(word, resolve(word), source, "", 0));
            taken++;
        }
    }

    private static void takeBlocks(List<Suggestion> out, List<String> ids, BlockAliasIndex aliases, Suggestion.Source source) {
        int taken = 0;
        for (String id : ids) {
            if (taken >= quota("lastPicks")) {
                break;
            }
            String name = aliases.name(id);
            if (name.isBlank()) {
                continue;
            }
            out.add(new Suggestion(name, name, source, id, 0));
            taken++;
        }
    }

    private static void add(Map<String, Suggestion> out, Suggestion suggestion) {
        String key = suggestion.query.toLowerCase(Locale.ROOT);
        Suggestion previous = out.get(key);
        if (previous == null || suggestion.score > previous.score) {
            out.put(key, suggestion);
        }
    }

    private static boolean isAscii(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    private static boolean matches(String needle, String namespace, String display) {
        if (needle.isEmpty()) {
            return true;
        }
        return namespace.startsWith(needle) || display.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static String displayName(SearchEntry entry, BlockAliasIndex aliases) {
        String name = aliases.name(entry.id());
        return name.isBlank() ? entry.name() : name;
    }

    private static int rowsPerPage() {
        try {
            return Configuration.suggest.rowsPerPage.get();
        } catch (Throwable throwable) {
            return 8;
        }
    }

    private static int quota(String key) {
        try {
            return switch (key) {
                case "favorites" -> Configuration.suggest.favorites.get();
                case "recent" -> Configuration.suggest.recent.get();
                case "frequent" -> Configuration.suggest.frequent.get();
                case "lastPicks" -> Configuration.suggest.lastPicks.get();
                case "recommend" -> Configuration.suggest.recommend.get();
                default -> 0;
            };
        } catch (Throwable throwable) {
            return 0;
        }
    }

    private static boolean correctionsEnabled() {
        try {
            return Configuration.suggest.corrections.get();
        } catch (Throwable throwable) {
            return true;
        }
    }

    private static boolean inlineCompletionEnabled() {
        try {
            return Configuration.suggest.inlineCompletion.get();
        } catch (Throwable throwable) {
            return true;
        }
    }

    public static boolean panelEnabled() {
        try {
            return Configuration.suggest.enabled.get();
        } catch (Throwable throwable) {
            return true;
        }
    }

    public static Set<String> knownTags() {
        return Set.copyOf(BlockAliasIndex.get().tagIds());
    }
}
