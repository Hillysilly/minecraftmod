package com.hillysilly.hillysillymod.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * One boulder, built a chunk at a time.
 *
 * <p>{@link #postProcess} is called once for every chunk the boulder's box
 * touches, as that chunk generates, and each call builds only the columns in
 * its own chunk. Nothing here may depend on the order those calls come in or
 * on any other chunk: the shape is fixed when the structure starts and saved
 * with it, and everything else is read off the column being built.
 *
 * <h2>What it is made of</h2>
 *
 * <p>The rock is copied from the ground under each column, the same way every
 * feature in this package does it, rather than chosen once for the whole
 * boulder. It has to be: the centre column may be in a chunk that has not
 * generated yet, and nothing else can be read. The consequence is that a
 * boulder straddling two biomes changes rock where the seabed under it does -
 * which, for something meant to have weathered out of that seabed, is the
 * honest answer. Soil gives way to {@link Terrain#builtStone}, as it does for
 * the spikes and undercuts.
 *
 * <p>Every write goes through {@link Terrain#lay}, so this, like the features,
 * only ever turns water and air into rock - the cavity is water that was never
 * filled.
 */
public class BoulderPiece extends StructurePiece {
    private final BlockPos centre;
    private final Undercut shape;

    BoulderPiece(final BlockPos centre, final Undercut shape, final int minY,
                 final int maxY) {
        super(WorldgenContent.BOULDER_PIECE.get(), 0, new BoundingBox(
            centre.getX() - shape.reachX(),
            Math.max(minY, centre.getY() - shape.reachDown()),
            centre.getZ() - shape.reachZ(),
            centre.getX() + shape.reachX(),
            Math.min(maxY, centre.getY() + shape.reachUp()),
            centre.getZ() + shape.reachZ()));
        this.centre = centre;
        this.shape = shape;
    }

    /**
     * Read back from a saved structure start.
     *
     * <p>Two formats. The first boulders (2026-09-26, radius fifty) saved the
     * centre's height as {@code cy} and had both ellipsoids centred on the
     * floor; the current shape saves its sunk cavity's offset under that same
     * key, so the centre moved to {@code cy_block}. A boulder that was
     * half explored under the old format finishes in the shape it started in,
     * rather than being rebuilt from a misread tag - or cut off at the edge of
     * where anyone had been.
     */
    public BoulderPiece(final CompoundTag tag) {
        super(WorldgenContent.BOULDER_PIECE.get(), tag);
        boolean legacy = !tag.contains("cy_block");
        this.centre = new BlockPos(tag.getIntOr("cx", 0),
            tag.getIntOr(legacy ? "cy" : "cy_block", 0), tag.getIntOr("cz", 0));
        this.shape = Undercut.load(tag, legacy);
    }

    @Override
    protected void addAdditionalSaveData(
            final StructurePieceSerializationContext context,
            final CompoundTag tag) {
        // "cy_block" rather than "cy": the shape saves its own cavity offset
        // under "cy" into the same tag.
        tag.putInt("cx", this.centre.getX());
        tag.putInt("cy_block", this.centre.getY());
        tag.putInt("cz", this.centre.getZ());
        this.shape.save(tag);
    }

    @Override
    public void postProcess(final WorldGenLevel level,
                            final StructureManager structureManager,
                            final ChunkGenerator generator,
                            final RandomSource random,
                            final BoundingBox chunkBB,
                            final ChunkPos chunkPos,
                            final BlockPos referencePos) {
        BoundingBox box = this.boundingBox;
        int minX = Math.max(box.minX(), chunkBB.minX());
        int maxX = Math.min(box.maxX(), chunkBB.maxX());
        int minZ = Math.max(box.minZ(), chunkBB.minZ());
        int maxZ = Math.min(box.maxZ(), chunkBB.maxZ());
        int minY = Math.max(box.minY(), chunkBB.minY());
        int maxY = Math.min(box.maxY(), chunkBB.maxY());
        if (minX > maxX || minZ > maxZ || minY > maxY) {
            return;
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // A column with nothing copyable under it - a carver opened it right
        // where the body rock is read - borrows its neighbour's rather than
        // being left out, which would stand a one-block shaft of water through
        // the boulder.
        BlockState last = Blocks.STONE.defaultBlockState();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                BlockState body = Terrain.bodyAt(level, x, top, z);
                if (body != null) {
                    last = body;
                }
                boolean soil = Terrain.isSoil(last);

                for (int y = minY; y <= maxY; y++) {
                    if (!this.shape.solid(x - this.centre.getX(),
                            y - this.centre.getY(), z - this.centre.getZ())) {
                        continue;
                    }
                    cursor.set(x, y, z);
                    Terrain.lay(level, cursor,
                        soil ? Terrain.builtStone(random) : last);
                }
            }
        }
    }
}
