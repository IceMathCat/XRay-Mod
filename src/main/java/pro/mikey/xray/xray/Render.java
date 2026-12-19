package pro.mikey.xray.xray;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pro.mikey.xray.Configuration;

public class Render {
    private static final Logger LOGGER = LoggerFactory.getLogger("XRay/Outline");

    private static boolean warnedNoShader;
    private static boolean warnedEmpty;
    private static long lastReport;

    static void renderBlocks(RenderLevelStageEvent event) {
        XrayWorldCache cache = XrayWorldCache.get();
        if (cache.isEmpty()) {
            long now = System.currentTimeMillis();
            if (!warnedEmpty || now - lastReport > 10_000L) {
                warnedEmpty = true;
                lastReport = now;
                LOGGER.info("[XRay] outline pass running but the scan is still empty (no section cached yet)");
            }
            return;
        }

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) {
            if (!warnedNoShader) {
                warnedNoShader = true;
                LOGGER.warn("[XRay] position_color shader is unavailable, outlines are skipped");
            }
            return;
        }

        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Go through RenderSystem so the GlStateManager cache stays in sync;
        // touching raw GL here used to leave Embeddium with a wrong depth state.
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.lineWidth(Math.max(1.0f, Configuration.general.outlineThickness.get().floatValue()));

        try {
            cache.draw(pose, event.getProjectionMatrix(), shader, camera);
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }

        long now = System.currentTimeMillis();
        if (now - lastReport > 10_000L) {
            lastReport = now;
            LOGGER.info("[XRay] drawing {} sections / {} outlines at stage {}",
                    cache.sectionCount(), cache.blockCount(), event.getStage());
        }
    }
}
