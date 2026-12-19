package pro.mikey.xray.xray;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.store.BlockStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

public class Controller {
    private static final int maxStepsToScan = 5;
    private static final Logger LOGGER = LoggerFactory.getLogger("XRay/Controller");

    // Block blacklist
    // Todo: move this to a configurable thing
    public static final Set<Block> blackList = Set.of(
            Blocks.AIR,
            Blocks.BEDROCK,
            Blocks.STONE,
            Blocks.GRASS,
            Blocks.DIRT
    );

    /**
     * Global blockStore used for:
     * [Rendering, GUI, Configuration Handling]
     */
    private static BlockStore blockStore = new BlockStore();

    // Draw states
    private static boolean xrayActive = false; // Off by default
    private static boolean lavaActive = Configuration.store.lavaActive.get();

    public static BlockStore getBlockStore() {
        return blockStore;
    }

    public static boolean isXRayActive() {
        return xrayActive && Minecraft.getInstance().level != null && Minecraft.getInstance().player != null;
    }

    public static void toggleXRay() {
        if (!xrayActive) {
            xrayActive = true;
            XrayWorldCache.get().requestFullRescan();

            LOGGER.info("[XRay] enabled: storeEntries={} radius={} halfRange={} sections={}",
                    blockStore.getStore().size(), getRadius(), getHalfRange(), XrayWorldCache.get().sectionCount());

            if (!Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("xray.toggle.activated"), false);
            }
        } else {
            if (!Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("xray.toggle.deactivated"), false);
            }

            xrayActive = false;
            XrayWorldCache.get().clear();
        }
    }

    public static boolean isLavaActive() {
        return lavaActive;
    }

    public static void toggleLava() {
        lavaActive = !lavaActive;
        Configuration.store.lavaActive.set(lavaActive);

        // Lava outlines are derived from fluid state during scanning, so the
        // cached sections have to be rebuilt.
        XrayWorldCache.get().requestFullRescan();
    }

    public static int getRadius() {
        return Mth.clamp(Configuration.store.radius.get(), 0, maxStepsToScan) * 3;
    }

    public static int getHalfRange() {
        return Math.max(0, getRadius() / 2);
    }

    public static int getVisualRadius() {
        return Math.max(1, getRadius());
    }

    public static void incrementCurrentDist() {
        if (Configuration.store.radius.get() < maxStepsToScan) {
            Configuration.store.radius.set(Configuration.store.radius.get() + 1);
        } else {
            Configuration.store.radius.set(0);
        }

        XrayWorldCache.get().requestFullRescan();
    }

    public static void decrementCurrentDist() {
        if (Configuration.store.radius.get() > 0) {
            Configuration.store.radius.set(Configuration.store.radius.get() - 1);
        } else {
            Configuration.store.radius.set(maxStepsToScan);
        }

        XrayWorldCache.get().requestFullRescan();
    }

    /**
     * Rebuilds the cached section list. {@code force} throws away the cache
     * first, otherwise the running scan simply continues on the next tick.
     */
    public static void requestBlockFinder(boolean force) {
        if (force) {
            XrayWorldCache.get().requestFullRescan();
            return;
        }

        XrayWorldCache.get().tick();
    }
}
