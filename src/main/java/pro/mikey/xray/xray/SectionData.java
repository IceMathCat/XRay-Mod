package pro.mikey.xray.xray;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

/**
 * Geometry for a single 16x16x16 section. Vertices live in section local
 * space, which means moving the camera never forces a rebuild; only a block
 * change inside this section does. Rendering one mesh per section also keeps
 * the upload after a block break tiny instead of touching every outline.
 */
final class SectionData implements AutoCloseable {
    private static final int SIZE = 16;
    private static final float OUTLINE = 1.0f;

    private final int sectionX;
    private final int sectionY;
    private final int sectionZ;

    private final Int2IntOpenHashMap blocks = new Int2IntOpenHashMap();

    private VertexBuffer buffer;
    private boolean dirty = true;

    SectionData(int sectionX, int sectionY, int sectionZ) {
        this.sectionX = sectionX;
        this.sectionY = sectionY;
        this.sectionZ = sectionZ;
    }

    int originX() {
        return sectionX << 4;
    }

    int originY() {
        return sectionY << 4;
    }

    int originZ() {
        return sectionZ << 4;
    }

    int size() {
        return blocks.size();
    }

    boolean isEmpty() {
        return blocks.isEmpty();
    }

    /** @return true when the stored colour changed */
    boolean put(int localIndex, int color) {
        boolean changed = !blocks.containsKey(localIndex) || blocks.get(localIndex) != color;
        if (changed) {
            blocks.put(localIndex, color);
            dirty = true;
        }
        return changed;
    }

    /** @return true when something was removed */
    boolean remove(int localIndex) {
        if (!blocks.containsKey(localIndex)) {
            return false;
        }
        blocks.remove(localIndex);
        dirty = true;
        return true;
    }

    void forEach(java.util.function.Consumer<Int2IntMap.Entry> consumer) {
        blocks.int2IntEntrySet().forEach(consumer);
    }

    boolean isDirty() {
        return dirty;
    }

    /** Uploads pending geometry. Must run on the render thread. */
    void flush() {
        if (!dirty) {
            return;
        }
        dirty = false;

        if (buffer != null) {
            buffer.close();
            buffer = null;
        }

        if (blocks.isEmpty()) {
            return;
        }

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.getBuilder();
        builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);

        blocks.int2IntEntrySet().forEach(entry -> {
            int index = entry.getIntKey();
            int color = entry.getIntValue();

            float x = index & 15;
            float z = (index >> 4) & 15;
            float y = (index >> 8) & 15;

            float red = (color >> 16 & 0xff) / 255f;
            float green = (color >> 8 & 0xff) / 255f;
            float blue = (color & 0xff) / 255f;
            float top = y + OUTLINE;
            float right = x + OUTLINE;
            float back = z + OUTLINE;

            // top and bottom rings
            line(builder, x, top, z, right, top, z, red, green, blue);
            line(builder, right, top, z, right, top, back, red, green, blue);
            line(builder, right, top, back, x, top, back, red, green, blue);
            line(builder, x, top, back, x, top, z, red, green, blue);

            line(builder, right, y, z, right, y, back, red, green, blue);
            line(builder, right, y, back, x, y, back, red, green, blue);
            line(builder, x, y, back, x, y, z, red, green, blue);
            line(builder, x, y, z, right, y, z, red, green, blue);

            // four vertical edges
            line(builder, right, y, back, right, top, back, red, green, blue);
            line(builder, right, y, z, right, top, z, red, green, blue);
            line(builder, x, y, back, x, top, back, red, green, blue);
            line(builder, x, y, z, x, top, z, red, green, blue);
        });

        VertexBuffer uploaded = new VertexBuffer(VertexBuffer.Usage.STATIC);
        uploaded.bind();
        uploaded.upload(builder.end());
        VertexBuffer.unbind();
        buffer = uploaded;
    }

    VertexBuffer buffer() {
        return buffer;
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
        blocks.clear();
    }

    static int localIndex(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    private static void line(BufferBuilder builder, float x1, float y1, float z1, float x2, float y2, float z2,
                             float red, float green, float blue) {
        builder.vertex(x1, y1, z1).color(red, green, blue, 1f).endVertex();
        builder.vertex(x2, y2, z2).color(red, green, blue, 1f).endVertex();
    }
}
