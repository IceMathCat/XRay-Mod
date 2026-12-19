package pro.mikey.xray.search.suggest;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.ITagManager;
import pro.mikey.xray.XRay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Aliases that let a player type what they see instead of what the game expects:
 * mod display names ("机械动力") map to a namespace ("create"), and a block name
 * maps to the tags that actually contain it.
 *
 * <p>The mod name table is derived from creative tabs when possible, which is
 * what makes it work for any modpack and any language without a hand written
 * dictionary, plus the mod display name as a fallback.</p>
 */
public final class BlockAliasIndex {
    private static final BlockAliasIndex INSTANCE = new BlockAliasIndex();

    private final Map<String, String> namespaceByDisplay = new LinkedHashMap<>();
    private final Map<String, String> displayByNamespace = new LinkedHashMap<>();
    private final Map<String, String> nameById = new LinkedHashMap<>();
    private final Map<String, List<String>> idsByName = new LinkedHashMap<>();
    private final Map<String, List<String>> idsByNamespace = new LinkedHashMap<>();
    private final Map<String, Set<String>> tagsByBlock = new LinkedHashMap<>();
    private final Map<String, List<String>> blocksByTag = new LinkedHashMap<>();

    private boolean basicsBuilt;
    private boolean tagsBuilt;

    private BlockAliasIndex() {
    }

    public static BlockAliasIndex get() {
        return INSTANCE;
    }

    public static final class TagInfo {
        public final String id;
        public final int blocks;

        TagInfo(String id, int blocks) {
            this.id = id;
            this.blocks = blocks;
        }
    }

    /** Builds the alias tables once; safe to call from the client thread only. */
    public void ensureBuilt() {
        if (!basicsBuilt) {
            basicsBuilt = true;
            try {
                collectBlocks();
                collectMods();
                collectCreativeTabs();
            } catch (Exception exception) {
                XRay.logger.warn("Alias index build failed: {}", exception.toString());
            }
        }

        // Tags only exist once a world (not just a resource reload) has been joined,
        // so keep retrying until the registry actually yields members.
        if (!tagsBuilt) {
            try {
                blocksByTag.clear();
                tagsByBlock.clear();
                collectTags();
                tagsBuilt = !blocksByTag.isEmpty();
            } catch (Exception exception) {
                XRay.logger.debug("Tag alias scan skipped: {}", exception.toString());
            }
        }
    }

    private void collectBlocks() {
        for (Block block : ForgeRegistries.BLOCKS) {
            ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
            if (key == null) {
                continue;
            }

            String id = key.toString();
            String name = block.getName().getString();
            nameById.put(id, name);
            if (name != null && !name.isBlank()) {
                idsByName.computeIfAbsent(name.toLowerCase(Locale.ROOT), ignored -> new ArrayList<>()).add(id);
            }
            idsByNamespace.computeIfAbsent(key.getNamespace(), ignored -> new ArrayList<>()).add(id);
        }
    }

    private void collectMods() {
        for (IModInfo info : ModList.get().getMods()) {
            String id = info.getModId();
            String display = info.getDisplayName();

            if (display != null && !display.isBlank() && display.length() <= 32 && !display.equalsIgnoreCase(id)) {
                namespaceByDisplay.putIfAbsent(display.toLowerCase(Locale.ROOT), id);
                displayByNamespace.putIfAbsent(id, display);
            }

            for (String key : new String[] { "itemGroup." + id, "itemGroup." + id + ".name" }) {
                try {
                    String translated = I18n.get(key);
                    if (translated != null && !translated.equals(key) && translated.length() >= 2 && translated.length() <= 24) {
                        namespaceByDisplay.putIfAbsent(translated.toLowerCase(Locale.ROOT), id);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Creative tab name -> the single non vanilla namespace its items belong to.
     * This is how "机械动力" becomes "create" without shipping a dictionary.
     */
    private void collectCreativeTabs() {
        try {
            for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                String label = tab.getDisplayName().getString();
                if (label == null || label.isBlank() || label.length() > 32) {
                    continue;
                }

                Set<String> namespaces = new HashSet<>();
                for (ItemStack stack : tab.getDisplayItems()) {
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                    if (key != null && !"minecraft".equals(key.getNamespace())) {
                        namespaces.add(key.getNamespace());
                    }
                }

                if (namespaces.size() == 1) {
                    String namespace = namespaces.iterator().next();
                    namespaceByDisplay.putIfAbsent(label.toLowerCase(Locale.ROOT), namespace);
                    displayByNamespace.putIfAbsent(namespace, label);
                }
            }
        } catch (Throwable throwable) {
            XRay.logger.debug("Creative tab alias scan skipped: {}", throwable.toString());
        }
    }

    private void collectTags() {
        ITagManager<Block> manager = ForgeRegistries.BLOCKS.tags();
        if (manager == null) {
            return;
        }

        manager.getTagNames().forEach(tagKey -> {
            String tagId = tagKey.location().toString();
            List<String> ids = new ArrayList<>();

            for (Block block : manager.getTag(tagKey)) {
                ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
                if (key != null) {
                    ids.add(key.toString());
                }
            }

            if (ids.isEmpty()) {
                return;
            }

            blocksByTag.put(tagId, ids);
            for (String id : ids) {
                tagsByBlock.computeIfAbsent(id, ignored -> new LinkedHashSet<>()).add(tagId);
            }
        });
    }

    public String namespaceFor(String text) {
        if (text == null) {
            return null;
        }
        return namespaceByDisplay.get(text.toLowerCase(Locale.ROOT));
    }

    public String displayForNamespace(String namespace) {
        if (namespace == null) {
            return "";
        }
        String display = displayByNamespace.get(namespace);
        return display == null || display.isBlank() ? namespace : display;
    }

    public String name(String blockId) {
        String name = nameById.get(blockId);
        return name == null ? "" : name;
    }

    public List<String> idsForName(String name) {
        if (name == null) {
            return List.of();
        }
        return idsByName.getOrDefault(name.toLowerCase(Locale.ROOT), List.of());
    }

    public Set<String> tagsForBlock(String blockId) {
        return tagsByBlock.getOrDefault(blockId, Set.of());
    }

    public List<String> blocksForTag(String tagId) {
        return blocksByTag.getOrDefault(tagId, List.of());
    }

    public List<String> idsInNamespace(String namespace) {
        return idsByNamespace.getOrDefault(namespace, List.of());
    }

    public Collection<String> namespaces() {
        return displayByNamespace.keySet();
    }

    public Collection<String> displayNames() {
        return displayByNamespace.values();
    }

    public Collection<String> tagIds() {
        return blocksByTag.keySet();
    }

    /** Tags whose members include a block whose name contains {@code word}. */
    public List<TagInfo> matchingTags(String word, int limit) {
        if (word == null || word.isBlank()) {
            return List.of();
        }

        String needle = word.toLowerCase(Locale.ROOT);
        Map<String, Integer> counts = new LinkedHashMap<>();

        for (Map.Entry<String, List<String>> entry : idsByName.entrySet()) {
            if (!entry.getKey().contains(needle)) {
                continue;
            }
            for (String id : entry.getValue()) {
                for (String tag : tagsByBlock.getOrDefault(id, Set.of())) {
                    counts.merge(tag, 1, Integer::sum);
                }
            }
        }

        List<Map.Entry<String, Integer>> list = new ArrayList<>(counts.entrySet());
        list.sort((left, right) -> Integer.compare(right.getValue(), left.getValue()));

        List<TagInfo> out = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : list) {
            if (out.size() >= limit) {
                break;
            }
            out.add(new TagInfo(entry.getKey(), entry.getValue()));
        }
        return out;
    }
}
