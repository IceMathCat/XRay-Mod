package pro.mikey.xray.xray;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import pro.mikey.xray.search.suggest.SuggestionStore;

public class Events {
    /** Called whenever the client level reports a new state for a position. */
    public static void onBlockStateChanged(BlockPos pos, BlockState state) {
        XrayWorldCache.get().blockChanged(pos, state);
    }

    public static void tickEnd(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        SuggestionStore.get().tick();

        if (Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) {
            return;
        }

        XrayWorldCache.get().tick();
    }

    public static void onWorldRenderLast(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            return;
        }

        if (Controller.isXRayActive() && Minecraft.getInstance().player != null) {
            Render.renderBlocks(event);
        }
    }
}
