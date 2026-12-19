package pro.mikey.xray.search;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.IReverseTag;
import net.minecraftforge.registries.tags.ITagManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Language aware search cache for block lists. Every entry is built once per
 * language and re-used for both the block list and the discovery screen.
 */
public final class BlockSearchIndex {
    private static final BlockSearchIndex INSTANCE = new BlockSearchIndex();

    private final Map<String, SearchEntry> entries = new HashMap<>();
    private List<SearchEntry> allEntries;
    private String language = "";

    private BlockSearchIndex() {
    }

    public static BlockSearchIndex get() {
        return INSTANCE;
    }

    /** Drops cached names, e.g. after the player changes language. */
    public void invalidate() {
        entries.clear();
        allEntries = null;
    }

    /**
     * Every registered block as a search entry, built once per language.
     * Used by the suggestion engine, which needs names, pinyin and tags together.
     */
    public List<SearchEntry> allEntries() {
        refreshLanguage();
        if (allEntries == null) {
            List<SearchEntry> list = new ArrayList<>();
            for (Block block : ForgeRegistries.BLOCKS) {
                ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
                if (key == null) {
                    continue;
                }
                SearchEntry entry = entry(key.toString());
                if (entry != null) {
                    list.add(entry);
                }
            }
            allEntries = list;
        }
        return allEntries;
    }

    /**
     * Filters and ranks {@code candidates} by the raw search box content.
     * Matches are ordered by score, ties keep the incoming order.
     */
    public <T> List<T> filter(Collection<T> candidates, Function<T, String> idOf, String query) {
        SearchQuery parsed = SearchQuery.parse(query);
        if (parsed.isEmpty()) {
            return new ArrayList<>(candidates);
        }

        refreshLanguage();

        List<Hit<T>> hits = new ArrayList<>();
        for (T candidate : candidates) {
            String id = idOf.apply(candidate);
            if (id == null) {
                continue;
            }

            SearchEntry entry = entry(id);
            if (entry != null && parsed.matches(entry)) {
                hits.add(new Hit<>(candidate, parsed.score(entry)));
            }
        }

        hits.sort((left, right) -> Integer.compare(right.score, left.score));

        List<T> result = new ArrayList<>(hits.size());
        for (Hit<T> hit : hits) {
            result.add(hit.value);
        }
        return result;
    }

    private SearchEntry entry(String id) {
        if (entries.containsKey(id)) {
            return entries.get(id);
        }

        SearchEntry entry = build(id);
        entries.put(id, entry);
        return entry;
    }

    private SearchEntry build(String id) {
        ResourceLocation location;
        try {
            location = new ResourceLocation(id);
        } catch (Exception exception) {
            return null;
        }

        Block block = ForgeRegistries.BLOCKS.getValue(location);
        if (block == null) {
            return null;
        }

        List<String> tags = new ArrayList<>();
        ITagManager<Block> tagManager = ForgeRegistries.BLOCKS.tags();
        if (tagManager != null) {
            IReverseTag<Block> reverse = tagManager.getReverseTag(block).orElse(null);
            if (reverse != null) {
                reverse.getTagKeys().forEach(key -> tags.add(key.location().toString()));
            }
        }

        return new SearchEntry(id, block.getName().getString(), tags, Pinyin.table());
    }

    private void refreshLanguage() {
        String current = Minecraft.getInstance().getLanguageManager().getSelected();
        if (!current.equals(language)) {
            language = current;
            entries.clear();
            allEntries = null;
        }
    }

    private record Hit<T>(T value, int score) {
    }
}
