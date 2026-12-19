package pro.mikey.xray.search;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import pro.mikey.xray.XRay;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Loads the embedded pinyin index once, on the client thread. */
public final class Pinyin {
    private static final ResourceLocation ASSET = new ResourceLocation(XRay.MOD_ID, "pinyin.txt");
    private static final PinyinTable TABLE = new PinyinTable();

    private static boolean loaded;

    private Pinyin() {
    }

    public static PinyinTable table() {
        ensureLoaded();
        return TABLE;
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;

        try {
            var resource = Minecraft.getInstance().getResourceManager().getResource(ASSET);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))) {
                TABLE.load(reader);
            }
            XRay.logger.debug("Loaded {} pinyin readings", TABLE.size());
        } catch (Exception exception) {
            XRay.logger.warn("Pinyin index unavailable, falling back to plain text search: {}", exception.toString());
        }
    }
}
