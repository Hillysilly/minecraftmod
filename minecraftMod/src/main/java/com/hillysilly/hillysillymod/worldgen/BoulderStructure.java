package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * An undercut the size of a hill: an ellipsoid of rock tens of blocks across
 * with a second ellipsoid left out of it.
 *
 * <h2>Why this is a structure and the undercut is a feature</h2>
 *
 * <p>The shape is {@link Undercut}, the same one {@link UndercutFeature} lays
 * down; only the size differs, and the size is the whole reason. A feature may
 * write sixteen blocks either way of the chunk it runs in, and a boulder
 * reaches thirty. Written as a feature it would be cut off along the chunk lines
 * with the log full of "far chunk" warnings. A structure is placed once, as a
 * bounding box, and then every chunk that box touches builds its own slice of
 * it as that chunk generates - see {@link BoulderPiece} - which is how vanilla
 * gets an ocean monument out of the same sixteen-block rule.
 *
 * <p>The one hard limit that leaves is that a structure's box must stay within
 * eight chunks of the chunk it starts in, because that is as far as vanilla
 * looks when it asks which structures touch a chunk. {@link #MAX_AXIS} is well
 * inside that.
 *
 * <h2>Where</h2>
 *
 * <p>Spacing comes from the {@code structure_set}, which is what makes these
 * rare; which biomes, from the {@code has_structure/boulder} tag. Two further
 * gates here, because a boulder the size of a hill is not something to drop
 * just anywhere: none within {@code away_from_spawn} of the origin, which keeps
 * them off the spawn island, and none on ground that stands above the sea.
 *
 * <p>They were radius fifty at first (2026-09-26) and came down to thirty the
 * next day: at fifty they read as terrain rather than as something sitting on
 * it.
 */
public class BoulderStructure extends Structure {

    /**
     * The largest axis allowed. Sixty-four blocks plus the wobble is under five
     * chunks, and the structure's box may not reach past eight.
     */
    public static final int MAX_AXIS = 64;

    public static final MapCodec<BoulderStructure> CODEC = RecordCodecBuilder
        .<BoulderStructure>mapCodec(instance -> instance.group(
            settingsCodec(instance),
            IntProviders.codec(2, MAX_AXIS).fieldOf("outer")
                .forGetter(s -> s.outer),
            IntProviders.codec(1, MAX_AXIS).optionalFieldOf("inner")
                .forGetter(s -> s.inner),
            IntProviders.codec(1, MAX_AXIS).optionalFieldOf("shell")
                .forGetter(s -> s.shell),
            IntProviders.codec(0, MAX_AXIS).fieldOf("offset")
                .forGetter(s -> s.offset),
            Codec.doubleRange(0.0, 100000.0).optionalFieldOf("away_from_spawn", 0.0)
                .forGetter(s -> s.awayFromSpawn)
        ).apply(instance, BoulderStructure::new))
        .validate(BoulderStructure::oneCavity);

    private final IntProvider outer;
    private final Optional<IntProvider> inner;
    private final Optional<IntProvider> shell;
    private final IntProvider offset;
    private final double awayFromSpawn;

    public BoulderStructure(final Structure.StructureSettings settings,
                            final IntProvider outer,
                            final Optional<IntProvider> inner,
                            final Optional<IntProvider> shell,
                            final IntProvider offset,
                            final double awayFromSpawn) {
        super(settings);
        this.outer = outer;
        this.inner = inner;
        this.shell = shell;
        this.offset = offset;
        this.awayFromSpawn = awayFromSpawn;
    }

    /** The cavity is sized one way or the other; both, or neither, is a typo. */
    private static DataResult<BoulderStructure> oneCavity(
            final BoulderStructure structure) {
        if (structure.inner.isPresent() == structure.shell.isPresent()) {
            return DataResult.error(() -> "a boulder needs exactly one of "
                + "'inner' (the cavity's own axes) or 'shell' (the wall "
                + "thickness taken off the outer axes)");
        }
        return DataResult.success(structure);
    }

    @Override
    protected Optional<Structure.GenerationStub> findGenerationPoint(
            final Structure.GenerationContext context) {
        ChunkPos chunk = context.chunkPos();
        int x = chunk.getBlockX(8);
        int z = chunk.getBlockZ(8);
        if ((double) x * x + (double) z * z
                < this.awayFromSpawn * this.awayFromSpawn) {
            return Optional.empty();
        }

        int floor = context.chunkGenerator().getFirstOccupiedHeight(x, z,
            Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(),
            context.randomState());
        if (floor >= context.chunkGenerator().getSeaLevel()) {
            return Optional.empty();
        }

        Optional<Undercut> shape = Undercut.roll(context.random(), this.outer,
            this.inner, this.shell, this.offset);
        if (shape.isEmpty()) {
            return Optional.empty();
        }

        BlockPos centre = new BlockPos(x, floor, z);
        int minY = context.heightAccessor().getMinY();
        int maxY = context.heightAccessor().getMaxY();
        return Optional.of(new Structure.GenerationStub(centre,
            builder -> builder.addPiece(
                new BoulderPiece(centre, shape.get(), minY, maxY))));
    }

    @Override
    public StructureType<?> type() {
        return WorldgenContent.BOULDER.get();
    }
}
