package pro.mikey.xray.xray;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import pro.mikey.xray.store.BlockStore;
import pro.mikey.xray.utils.BlockData;

/**
 * Flat block -> outline colour lookup. Scanning used to resolve every block
 * through its registry name string, which allocated a String per block; this
 * table is rebuilt once per tick and queried by identity instead.
 */
public final class BlockRenderMapping {
    public static final int MISS = -1;

    private final Object2IntMap<Block> colors = new Object2IntOpenHashMap<>();

    public BlockRenderMapping() {
        colors.defaultReturnValue(MISS);
    }

    /**
     * Rebuilds the table and returns a signature of its content so callers can
     * tell whether the cached sections are still valid.
     */
    public long rebuild(BlockStore store, boolean lavaActive) {
        colors.clear();

        long signature = lavaActive ? 0x9E3779B97F4A7C15L : 1L;

        for (BlockData data : store.getStore().values()) {
            if (data == null || !data.isDrawing()) {
                continue;
            }

            Block block = resolve(data.getBlockName());
            if (block == null) {
                continue;
            }

            colors.put(block, data.getColor());
            signature = signature * 31 + System.identityHashCode(block) * 31L + data.getColor();
        }

        return signature;
    }

    /** @return packed RGB outline colour, or {@link #MISS} when the block is not drawn */
    public int color(Block block) {
        return colors.getInt(block);
    }

    public boolean isEmpty() {
        return colors.isEmpty();
    }

    private static Block resolve(String blockName) {
        try {
            return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(blockName));
        } catch (Exception exception) {
            return null;
        }
    }
}
