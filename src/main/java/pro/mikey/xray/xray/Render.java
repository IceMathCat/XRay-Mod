package pro.mikey.xray.xray;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import pro.mikey.xray.Configuration;

public class Render {
    static void renderBlocks(RenderLevelStageEvent event) {
        XrayWorldCache cache = XrayWorldCache.get();
        if (cache.isEmpty()) {
            return;
        }

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) {
            return;
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(Configuration.general.outlineThickness.get().floatValue());

        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        cache.draw(pose, event.getProjectionMatrix(), shader, camera);

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        RenderSystem.disableBlend();
    }
}
