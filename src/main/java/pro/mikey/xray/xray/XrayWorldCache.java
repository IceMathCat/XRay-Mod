package pro.mikey.xray.xray;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Section based cache of the blocks that XRay should outline.
 *
 * <p>Scanning happens in small slices on the client thread, so a chunk border
 * crossing no longer walks millions of positions inside a background task.
 * Results are stored per 16^3 section together with a mesh that is only
 * rebuilt when that section actually changes. That keeps both the frame cost
 * (no full rebuild when the camera moves) and the reaction time after a block
 * break (one small section upload) low.</p>
 */
public final class XrayWorldCache {
    private static final XrayWorldCache INSTANCE = new XrayWorldCache();
    private static final Logger LOGGER = LoggerFactory.getLogger("XRay/Scan");

    /** Time budget for scanning per client tick, in nanoseconds. */
    private static final long SCAN_BUDGET_NANOS = 2_000_000L;
    private static final int MAX_SECTIONS_PER_TICK = 24;
    private static final int MAX_UPLOADS_PER_FRAME = 32;

    private final Long2ObjectMap<SectionData> sections = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
    private final LongArrayList validationOrder = new LongArrayList();
    private final IntArrayList stalePositions = new IntArrayList();
    private final Int2IntMap colourFixes = new Int2IntOpenHashMap();
    private final BlockRenderMapping mapping = new BlockRenderMapping();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    private ClientLevel level;
    private ChunkPos center;
    private boolean validationOrderDirty = true;
    private long mappingSignature = Long.MIN_VALUE;
    private int validationCursor;
    private long lastDiagLog;

    private XrayWorldCache() {
    }

    public static XrayWorldCache get() {
        return INSTANCE;
    }

    public boolean isEmpty() {
        return sections.isEmpty();
    }

    public int sectionCount() {
        return sections.size();
    }

    public int blockCount() {
        int total = 0;
        for (SectionData data : sections.values()) {
            total += data.size();
        }
        return total;
    }

    /** Drops every cached section and closes its GPU buffer. */
    public void clear() {
        for (SectionData data : sections.values()) {
            data.close();
        }
        sections.clear();
        pending.clear();
        queue.clear();
        validationOrder.clear();
        validationOrderDirty = true;
        validationCursor = 0;
        center = null;
    }

    /** Full rescan after the ore list or the visible area changed. */
    public void requestFullRescan() {
        clear();
        level = Minecraft.getInstance().level;
    }

    /**
     * Client tick hook: refreshes the colour table, enqueues new sections and
     * spends a bounded amount of time scanning plus a cheap consistency check.
     */
    public void tick() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            clear();
            level = current;
        }

        if (current == null || !Controller.isXRayActive()) {
            return;
        }

        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        long signature = mapping.rebuild(Controller.getBlockStore(), Controller.isLavaActive());
        if (signature != mappingSignature) {
            mappingSignature = signature;
            // The visible block list or its colours changed, so every cached
            // section has to be rebuilt rather than waiting for a block update.
            requestFullRescan();
            level = current;
            center = player.chunkPosition();
            enqueueAround(center, true);
            return;
        }

        ChunkPos playerChunk = player.chunkPosition();
        if (center == null || center.x != playerChunk.x || center.z != playerChunk.z) {
            center = playerChunk;
            enqueueAround(playerChunk, true);
        }

        scanPending();
        validateNextSection();

        long now = System.currentTimeMillis();
        if (now - lastDiagLog > 5_000L) {
            lastDiagLog = now;
            LOGGER.info("[XRay] scan: sections={} pending={} queued={} center={} halfRange={}",
                    sections.size(), pending.size(), queue.size(), center, Controller.getHalfRange());
        }
    }

    /** Incremental update for a single block change reported by the level. */
    public void blockChanged(BlockPos pos, BlockState state) {
        if (level == null || !Controller.isXRayActive()) {
            return;
        }

        if (!isInRange(pos.getX() >> 4, pos.getZ() >> 4)) {
            return;
        }

        long key = SectionPos.asLong(pos);
        int localIndex = SectionData.localIndex(pos.getX(), pos.getY(), pos.getZ());
        int colour = colourFor(state);
        SectionData data = sections.get(key);

        if (colour == BlockRenderMapping.MISS) {
            if (data != null && data.remove(localIndex) && data.isEmpty()) {
                sections.remove(key);
                data.close();
                validationOrderDirty = true;
            }
            return;
        }

        if (data == null) {
            data = new SectionData(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
            sections.put(key, data);
            validationOrderDirty = true;
        }
        data.put(localIndex, colour);
    }

    /** Chunk (re)load: queue the whole column so freshly streamed chunks show up. */
    public void chunkLoaded(ChunkAccess chunk) {
        if (level == null || !Controller.isXRayActive()) {
            return;
        }

        ChunkPos pos = chunk.getPos();
        dropChunk(pos);
        enqueueColumn(pos, true);
    }

    /** Chunk unload: drop its sections so nothing stale stays drawn. */
    public void chunkUnloaded(ChunkAccess chunk) {
        if (level == null) {
            return;
        }
        dropChunk(chunk.getPos());
    }

    private void dropChunk(ChunkPos chunkPos) {
        int minSection = level.getMinSection();
        int maxSection = level.getMaxSection();

        for (int sectionY = minSection; sectionY < maxSection; sectionY++) {
            long key = SectionPos.asLong(chunkPos.x, sectionY, chunkPos.z);
            SectionData data = sections.remove(key);
            if (data != null) {
                data.close();
                validationOrderDirty = true;
            }
            pending.remove(key);
        }
    }

    private void enqueueAround(ChunkPos chunkPos, boolean prune) {
        if (level == null) {
            return;
        }

        int range = Controller.getHalfRange();
        int minSection = level.getMinSection();
        int maxSection = level.getMaxSection();

        for (int chunkX = chunkPos.x - range; chunkX <= chunkPos.x + range; chunkX++) {
            for (int chunkZ = chunkPos.z - range; chunkZ <= chunkPos.z + range; chunkZ++) {
                if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                for (int sectionY = minSection; sectionY < maxSection; sectionY++) {
                    long key = SectionPos.asLong(chunkX, sectionY, chunkZ);
                    if (pending.add(key)) {
                        queue.enqueue(key);
                    }
                }
            }
        }

        if (prune) {
            pruneFarSections(chunkPos, range);
        }
    }

    private void enqueueColumn(ChunkPos chunkPos, boolean force) {
        if (level == null) {
            return;
        }

        if (!isInRange(chunkPos.x, chunkPos.z)) {
            return;
        }

        int minSection = level.getMinSection();
        int maxSection = level.getMaxSection();
        for (int sectionY = minSection; sectionY < maxSection; sectionY++) {
            long key = SectionPos.asLong(chunkPos.x, sectionY, chunkPos.z);
            if (force || !pending.contains(key)) {
                if (pending.add(key)) {
                    queue.enqueue(key);
                }
            }
        }
    }

    private void pruneFarSections(ChunkPos chunkPos, int range) {
        LongArrayList removed = null;
        for (Long2ObjectMap.Entry<SectionData> entry : sections.long2ObjectEntrySet()) {
            SectionData data = entry.getValue();
            int sectionX = SectionPos.x(entry.getLongKey());
            int sectionZ = SectionPos.z(entry.getLongKey());
            int chunkX = sectionX;
            int chunkZ = sectionZ;
            if (Math.abs(chunkX - chunkPos.x) > range || Math.abs(chunkZ - chunkPos.z) > range) {
                if (removed == null) {
                    removed = new LongArrayList();
                }
                removed.add(entry.getLongKey());
                data.close();
            }
        }

        if (removed != null) {
            removed.forEach((long key) -> sections.remove(key));
            validationOrderDirty = true;
        }
    }

    private boolean isInRange(int chunkX, int chunkZ) {
        if (center == null) {
            return false;
        }
        int range = Controller.getHalfRange();
        return Math.abs(chunkX - center.x) <= range && Math.abs(chunkZ - center.z) <= range;
    }

    private void scanPending() {
        long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
        int processed = 0;

        while (processed < MAX_SECTIONS_PER_TICK && !queue.isEmpty()) {
            long key = queue.dequeueLong();
            pending.remove(key);
            scanSection(key);
            processed++;

            if ((processed & 3) == 0 && System.nanoTime() > deadline) {
                break;
            }
        }
    }

    private void scanSection(long key) {
        if (level == null) {
            return;
        }

        int sectionX = SectionPos.x(key);
        int sectionY = SectionPos.y(key);
        int sectionZ = SectionPos.z(key);

        // Section keys carry the chunk coordinate in the x/z slots, since one
        // section column spans exactly one chunk; shifting again read chunk
        // (0, 0) and rejected everything once the player left its vicinity.
        if (!isInRange(sectionX, sectionZ)) {
            return;
        }

        // Never force a load here: an unloaded chunk is handled by the
        // ChunkEvent.Load hook instead.
        ChunkAccess loaded = level.getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
        if (!(loaded instanceof LevelChunk chunk) || chunk.isEmpty()) {
            return;
        }

        int index = sectionY - chunk.getMinSection();
        if (index < 0 || index >= level.getSectionsCount()) {
            return;
        }

        LevelChunkSection section = chunk.getSection(index);
        SectionData data = new SectionData(sectionX, sectionY, sectionZ);

        if (!section.hasOnlyAir()) {
            var states = section.getStates();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = states.get(x, y, z);
                        int colour = colourFor(state);
                        if (colour != BlockRenderMapping.MISS) {
                            data.put(SectionData.localIndex(x, y, z), colour);
                        }
                    }
                }
            }
        }

        SectionData previous = sections.put(key, data);
        if (previous != null) {
            previous.close();
        }
        validationOrderDirty = true;

        if (data.isEmpty()) {
            sections.remove(key);
            data.close();
        }
    }

    /**
     * Cheap safety net: re-checks one cached section per tick against the live
     * level. Any change the packet level missed is corrected within seconds.
     */
    private void validateNextSection() {
        if (sections.isEmpty() || level == null) {
            return;
        }

        if (validationOrderDirty) {
            validationOrder.clear();
            validationOrder.addAll(sections.keySet());
            validationCursor = 0;
            validationOrderDirty = false;
        }

        if (validationOrder.isEmpty()) {
            return;
        }

        if (validationCursor >= validationOrder.size()) {
            validationCursor = 0;
        }

        long key = validationOrder.getLong(validationCursor++);
        SectionData data = sections.get(key);
        if (data == null) {
            validationOrderDirty = true;
            return;
        }

        stalePositions.clear();
        colourFixes.clear();

        int originX = data.originX();
        int originY = data.originY();
        int originZ = data.originZ();

        data.forEach((Int2IntMap.Entry entry) -> {
            int local = entry.getIntKey();
            int stored = entry.getIntValue();

            int x = (local & 15) + originX;
            int y = ((local >> 8) & 15) + originY;
            int z = ((local >> 4) & 15) + originZ;

            int expected = colourFor(level.getBlockState(cursor.set(x, y, z)));
            if (expected == BlockRenderMapping.MISS) {
                stalePositions.add(local);
            } else if (expected != stored) {
                colourFixes.put(local, expected);
            }
        });

        if (stalePositions.isEmpty() && colourFixes.isEmpty()) {
            return;
        }

        for (int i = 0; i < stalePositions.size(); i++) {
            data.remove(stalePositions.getInt(i));
        }
        for (Int2IntMap.Entry entry : colourFixes.int2IntEntrySet()) {
            data.put(entry.getIntKey(), entry.getIntValue());
        }

        if (data.isEmpty()) {
            sections.remove(key);
            data.close();
            validationOrderDirty = true;
        }
    }

    /** Outline colour for a state, or {@link BlockRenderMapping#MISS}. */
    private int colourFor(BlockState state) {
        if (state.isAir()) {
            return BlockRenderMapping.MISS;
        }

        if (Controller.isLavaActive()) {
            FluidState fluid = state.getFluidState();
            if (fluid.getType() == Fluids.LAVA || fluid.getType() == Fluids.FLOWING_LAVA) {
                return 0xff0000;
            }
        }

        Block block = state.getBlock();
        if (Controller.blackList.contains(block)) {
            return BlockRenderMapping.MISS;
        }

        return mapping.color(block);
    }

    /** Draws every section that is still inside the scanned radius. */
    public void draw(PoseStack pose, Matrix4f projection, ShaderInstance shader, Vec3 camera) {
        if (sections.isEmpty()) {
            return;
        }

        int uploads = MAX_UPLOADS_PER_FRAME;
        double maxDistance = Controller.getHalfRange() * 16.0 + 32.0;
        double maxDistanceSq = maxDistance * maxDistance;

        for (SectionData data : sections.values()) {
            if (uploads > 0 && data.isDirty()) {
                data.flush();
                uploads--;
            }

            VertexBuffer buffer = data.buffer();
            if (buffer == null) {
                continue;
            }

            double centerX = data.originX() + 8.0 - camera.x;
            double centerY = data.originY() + 8.0 - camera.y;
            double centerZ = data.originZ() + 8.0 - camera.z;
            if (centerX * centerX + centerY * centerY + centerZ * centerZ > maxDistanceSq) {
                continue;
            }

            pose.pushPose();
            pose.translate(data.originX() - camera.x, data.originY() - camera.y, data.originZ() - camera.z);
            buffer.bind();
            buffer.drawWithShader(pose.last().pose(), projection, shader);
            VertexBuffer.unbind();
            pose.popPose();
        }
    }
}
