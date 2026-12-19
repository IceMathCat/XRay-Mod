package pro.mikey.xray.search.suggest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.loading.FMLPaths;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.XRay;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local suggestion data: search words with counters, favorites, banned words and
 * "which block was opened after which search". Persisted as one json in the
 * config directory, written lazily from the tick hook.
 */
public final class SuggestionStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final SuggestionStore INSTANCE = new SuggestionStore();

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final LinkedHashSet<String> favorites = new LinkedHashSet<>();
    private final LinkedHashSet<String> banned = new LinkedHashSet<>();
    private final Map<String, Map<String, Integer>> picks = new LinkedHashMap<>();
    private final Map<String, String> blockNames = new LinkedHashMap<>();

    private boolean loaded;
    private boolean dirty;
    private int ticksSinceSave;

    private SuggestionStore() {
    }

    public static SuggestionStore get() {
        return INSTANCE;
    }

    public static final class Entry {
        public String word = "";
        public int count;
        public long lastUsed;
        public int emptyHits;

        public Entry() {
        }

        Entry(String word) {
            this.word = word;
        }
    }

    private static final class Data {
        Map<String, Entry> entries = new LinkedHashMap<>();
        List<String> favorites = new ArrayList<>();
        List<String> banned = new ArrayList<>();
        Map<String, Map<String, Integer>> picks = new LinkedHashMap<>();
        Map<String, String> blockNames = new LinkedHashMap<>();
        int version = 1;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("axray_suggest.json");
    }

    public synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;

        Path path = file();
        if (!Files.exists(path)) {
            return;
        }

        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Data data = GSON.fromJson(reader, Data.class);
            if (data == null) {
                return;
            }
            if (data.entries != null) {
                entries.putAll(data.entries);
            }
            if (data.favorites != null) {
                favorites.addAll(data.favorites);
            }
            if (data.banned != null) {
                banned.addAll(data.banned);
            }
            if (data.picks != null) {
                picks.putAll(data.picks);
            }
            if (data.blockNames != null) {
                blockNames.putAll(data.blockNames);
            }
        } catch (Exception exception) {
            XRay.logger.warn("Could not read suggestion history: {}", exception.toString());
        }
    }

    /** Called from the client tick; writes back at most every ten seconds. */
    public synchronized void tick() {
        load();
        if (!dirty || ++ticksSinceSave < 200) {
            return;
        }
        save();
    }

    public synchronized void save() {
        Data data = new Data();
        data.entries = new LinkedHashMap<>(entries);
        data.favorites = new ArrayList<>(favorites);
        data.banned = new ArrayList<>(banned);
        data.picks = new LinkedHashMap<>(picks);
        data.blockNames = new LinkedHashMap<>(blockNames);

        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(data, writer);
            }
            dirty = false;
            ticksSinceSave = 0;
        } catch (Exception exception) {
            XRay.logger.warn("Could not write suggestion history: {}", exception.toString());
        }
    }

    public synchronized void recordSearch(String word, boolean hadResults) {
        String key = clean(word);
        if (key == null) {
            return;
        }

        Entry entry = entries.computeIfAbsent(key, Entry::new);
        entry.word = key;
        entry.lastUsed = System.currentTimeMillis();
        if (hadResults) {
            entry.count++;
        } else {
            entry.emptyHits++;
        }
        dirty = true;
        trim();
    }

    public synchronized void recordPick(String query, String blockId, String blockName) {
        String key = clean(query);
        if (key == null || blockId == null || blockId.isBlank()) {
            return;
        }

        Map<String, Integer> map = picks.computeIfAbsent(key.toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>());
        map.merge(blockId, 1, Integer::sum);
        if (blockName != null && !blockName.isBlank()) {
            blockNames.put(blockId, blockName);
        }

        if (map.size() > 5) {
            List<Map.Entry<String, Integer>> list = new ArrayList<>(map.entrySet());
            list.sort((left, right) -> Integer.compare(right.getValue(), left.getValue()));
            map.clear();
            for (int i = 0; i < 5; i++) {
                map.put(list.get(i).getKey(), list.get(i).getValue());
            }
        }

        if (picks.size() > 120) {
            Iterator<String> iterator = picks.keySet().iterator();
            if (iterator.hasNext()) {
                iterator.next();
                iterator.remove();
            }
        }
        if (blockNames.size() > 400) {
            Iterator<String> iterator = blockNames.keySet().iterator();
            if (iterator.hasNext()) {
                iterator.next();
                iterator.remove();
            }
        }
        dirty = true;
    }

    public synchronized List<String> pickedNames(String query, int limit) {
        List<String> out = new ArrayList<>();
        String key = clean(query);
        if (key == null) {
            return out;
        }

        Map<String, Integer> map = picks.get(key.toLowerCase(Locale.ROOT));
        if (map == null || map.isEmpty()) {
            return out;
        }

        List<Map.Entry<String, Integer>> list = new ArrayList<>(map.entrySet());
        list.sort((left, right) -> Integer.compare(right.getValue(), left.getValue()));
        for (Map.Entry<String, Integer> entry : list) {
            if (out.size() >= limit) {
                break;
            }
            String name = blockNames.get(entry.getKey());
            if (name != null && !name.isBlank() && !out.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    /** Block ids ordered by how often they were opened, for recommendation mining. */
    public synchronized List<String> recentPickIds(int limit) {
        Map<String, Integer> aggregate = new LinkedHashMap<>();
        for (Map<String, Integer> map : picks.values()) {
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                aggregate.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }

        List<Map.Entry<String, Integer>> list = new ArrayList<>(aggregate.entrySet());
        list.sort((left, right) -> Integer.compare(right.getValue(), left.getValue()));

        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : list) {
            if (out.size() >= limit) {
                break;
            }
            out.add(entry.getKey());
        }
        return out;
    }

    public synchronized String blockName(String id) {
        return blockNames.get(id);
    }

    public synchronized boolean isFavorite(String word) {
        return favorites.contains(clean(word));
    }

    public synchronized void toggleFavorite(String word) {
        String key = clean(word);
        if (key == null) {
            return;
        }
        if (!favorites.remove(key)) {
            favorites.add(key);
        }
        dirty = true;
    }

    public synchronized List<String> favorites() {
        return new ArrayList<>(favorites);
    }

    public synchronized boolean isBanned(String word) {
        return banned.contains(clean(word));
    }

    public synchronized void ban(String word) {
        String key = clean(word);
        if (key != null) {
            banned.add(key);
            dirty = true;
        }
    }

    /** Removes shorter words that the newly recorded word was being typed into. */
    public synchronized void forgetPrefixes(String word) {
        String lower = word.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        entries.entrySet().removeIf(entry -> {
            String stored = entry.getValue().word;
            return stored != null
                    && stored.length() < word.length()
                    && lower.startsWith(stored.toLowerCase(Locale.ROOT))
                    && now - entry.getValue().lastUsed < 600_000L;
        });
        dirty = true;
    }

    public synchronized void forget(String word) {
        String key = clean(word);
        if (key != null && entries.remove(key) != null) {
            dirty = true;
        }
    }

    public synchronized List<Entry> history() {
        return new ArrayList<>(entries.values());
    }

    public synchronized List<String> recent(int limit) {
        List<Entry> list = new ArrayList<>(entries.values());
        list.removeIf(entry -> entry.count <= 0 || isBanned(entry.word));
        list.sort(Comparator.comparingLong((Entry entry) -> entry.lastUsed).reversed());
        return words(list, limit);
    }

    public synchronized List<String> frequent(int limit) {
        List<Entry> list = new ArrayList<>(entries.values());
        list.removeIf(entry -> entry.count <= 1 || isBanned(entry.word));
        list.sort(Comparator.comparingInt((Entry entry) -> entry.count).reversed());
        return words(list, limit);
    }

    private static List<String> words(List<Entry> list, int limit) {
        List<String> out = new ArrayList<>();
        for (Entry entry : list) {
            if (out.size() >= limit) {
                break;
            }
            out.add(entry.word);
        }
        return out;
    }

    private void trim() {
        int max = 200;
        try {
            max = Configuration.suggest.maxHistory.get();
        } catch (Throwable ignored) {
        }
        if (entries.size() <= max) {
            return;
        }

        List<Map.Entry<String, Entry>> list = new ArrayList<>(entries.entrySet());
        list.sort(Comparator.comparingLong(entry -> entry.getValue().lastUsed));
        while (entries.size() > max && !list.isEmpty()) {
            entries.remove(list.remove(0).getKey());
        }
    }

    private static String clean(String word) {
        if (word == null) {
            return null;
        }
        String trimmed = word.trim();
        return trimmed.isEmpty() || trimmed.length() > 64 ? null : trimmed;
    }
}
