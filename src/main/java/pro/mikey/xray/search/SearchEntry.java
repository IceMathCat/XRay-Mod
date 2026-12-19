package pro.mikey.xray.search;

import java.util.Collection;
import java.util.Locale;

/**
 * Pre-computed, language aware view of one block used by the search box.
 * Holds the registry id, namespace, path, localized name, every tag the block
 * belongs to, plus lazily built pinyin spellings.
 */
public final class SearchEntry {
    private final String id;
    private final String namespace;
    private final String path;
    private final String name;
    private final String[] tags;
    private final PinyinTable pinyinTable;

    private String[] pinyin;
    private String[] initials;

    public SearchEntry(String id, String name, Collection<String> tags, PinyinTable pinyinTable) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.name = name == null ? "" : name.toLowerCase(Locale.ROOT);
        this.pinyinTable = pinyinTable;

        int colon = this.id.indexOf(':');
        this.namespace = colon < 0 ? "minecraft" : this.id.substring(0, colon);
        this.path = colon < 0 ? this.id : this.id.substring(colon + 1);

        this.tags = tags == null ? new String[0] : tags.stream()
                .map(tag -> tag.toLowerCase(Locale.ROOT))
                .toArray(String[]::new);
    }

    public String id() {
        return id;
    }

    public String namespace() {
        return namespace;
    }

    public String path() {
        return path;
    }

    public String name() {
        return name;
    }

    public String[] tags() {
        return tags;
    }

    public String[] pinyin() {
        ensurePinyin();
        return pinyin;
    }

    public String[] initials() {
        ensurePinyin();
        return initials;
    }

    private synchronized void ensurePinyin() {
        if (pinyin != null) {
            return;
        }

        pinyin = pinyinTable == null ? new String[0] : pinyinTable.variants(name, false);
        initials = pinyinTable == null ? new String[0] : pinyinTable.variants(name, true);
    }
}
