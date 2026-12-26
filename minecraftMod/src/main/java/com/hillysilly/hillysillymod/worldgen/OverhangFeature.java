package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

/**
 * Shelves of rock growing out of the cliffs, so a wall is something to explore
 * rather than something to swim past.
 *
 * <p>The Deep Sea is built out of four flat floors and three very steep steps
 * between them - fifty to a hundred and fifty blocks of fall over five to
 * fifteen blocks of ground. Those risers are the most dramatic thing in the
 * dimension and, until now, the least interesting: a sheer face with nothing
 * on it. Density functions cannot fix that. A shelf has to know where the wall
 * is and which way it faces, and a density function only ever knows one column
 * at a time - the only way to make an overhang out of noise is to push the
 * shape into the global terrain, which the depth-zone rule in {@code
 * agentinstructions/deep-sea/terrain/depth-zones.md} forbids. So this is Java, and it is additive: it reads the
 * terrain, it never moves a floor off its level.
 *
 * <h2>How it finds a cliff</h2>
 *
 * <p>Placement drops it on the seabed at a random column. It sweeps the eight
 * compass directions at {@link #PROBE} blocks and takes the steepest fall; if
 * nothing falls {@link OverhangConfiguration#minDrop()} blocks it gives up,
 * which is what keeps the flats flat. Then it walks that direction to the
 * config's reach, recording the floor height at every step, and collects the
 * <em>rungs</em>: columns that still have ground dropping away in front of
 * them. One rung is chosen at random, and the shelf is anchored on top of it.
 *
 * <p>Choosing among rungs rather than off the rim is what puts shelves all the
 * way down a hundred-block riser instead of stacking them under the lip. On a
 * small local cliff only the rim qualifies, and that is the right answer
 * there.
 *
 * <h2>Why it matches the biome without being told</h2>
 *
 * <p>It copies the rock it grows out of: the top block of the anchor column
 * for the shelf's upper surface, and a block from below the surface rule's
 * skin depth for the body. So the same configured feature gives bone over
 * stone in the graveyard, scoria over basalt in the vent fields, sand over
 * sandstone on the reef, with no per-biome copies to keep in step. It runs at
 * {@code LOCAL_MODIFICATIONS}, before the ores, so anything solid it reads can
 * only have come from the noise or the surface rules.
 *
 * <h2>The chunk window</h2>
 *
 * <p>{@code FEATURES} may only touch the chunk being generated and the eight
 * around it, and a read past that line warns as loudly as a write. Everything
 * here - the compass sweep, the walk along the face, every block of the shelf
 * - is bounded by {@link Window}, which asks the region itself how far the
 * zone reaches rather than assuming. Where the shelf would cross the line it
 * is <em>shrunk</em>, and if shrinking takes it under {@link #MIN_RADIUS} it
 * is abandoned. Clipping it instead would leave a slab of rock ending in a
 * flat face along a chunk boundary, which is worse than no shelf at all.
 */
public class OverhangFeature extends Feature<OverhangConfiguration> {

    /**
     * How far out the compass sweep looks for a fall.
     *
     * <p>Tuned against {@link OverhangConfiguration#minDrop()}, not
     * independently: the two only mean anything together, as a slope. Five
     * blocks is short enough that the seabed's own +/-8 of relief cannot fake
     * a cliff and long enough to catch a riser from the plateau beside it.
     */
    private static final int PROBE = 5;

    /** Below this a shelf is a lump, so it is not placed at all. */
    private static final int MIN_RADIUS = 3;

    /** How far in front of a rung to look for the drop it hangs over. */
    private static final int LOOK_AHEAD = 3;

    /** How far the ground has to fall over {@link #LOOK_AHEAD} to be a rung. */
    private static final int MIN_LEDGE = 4;

    /** How far the rim wanders from a circle, as a fraction of the radius. */
    private static final double RIM = 0.18;

    private static final int[][] COMPASS = {
        {1, 0}, {1, 1}, {0, 1}, {-1, 1},
        {-1, 0}, {-1, -1}, {0, -1}, {1, -1},
    };

    public OverhangFeature(final Codec<OverhangConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<OverhangConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        OverhangConfiguration config = context.config();
        BlockPos origin = context.origin();
        Window window = Window.of(level);

        int originX = origin.getX();
        int originZ = origin.getZ();
        int rim = window.floorAt(level, originX, originZ);
        if (rim == Window.NO_COLUMN) {
            return false;
        }

        // Which way is down. Eight directions rather than four so a shelf on a
        // corner of a riser faces out of the corner instead of along it.
        int heading = -1;
        int steepest = config.minDrop() - 1;
        for (int i = 0; i < COMPASS.length; i++) {
            int floor = window.floorAt(level,
                originX + COMPASS[i][0] * PROBE, originZ + COMPASS[i][1] * PROBE);
            if (floor != Window.NO_COLUMN && rim - floor > steepest) {
                steepest = rim - floor;
                heading = i;
            }
        }
        if (heading < 0) {
            return false;
        }
        int stepX = COMPASS[heading][0];
        int stepZ = COMPASS[heading][1];

        // The profile of the face, out as far as the reach and the window allow.
        int steps = Math.min(config.reach(),
            window.room(originX, originZ, stepX, stepZ));
        if (steps <= LOOK_AHEAD) {
            return false;
        }
        int[] floors = new int[steps + 1];
        floors[0] = rim;
        for (int k = 1; k <= steps; k++) {
            floors[k] = window.floorAt(level,
                originX + stepX * k, originZ + stepZ * k);
        }

        // The rungs, and one of them at random. Steep faces offer more rungs
        // than gentle ones, so this spreads shelves in proportion to how much
        // wall there is.
        int[] rungs = new int[steps];
        int found = 0;
        for (int k = 0; k + LOOK_AHEAD <= steps; k++) {
            if (floors[k] - floors[k + LOOK_AHEAD] >= MIN_LEDGE) {
                rungs[found++] = k;
            }
        }
        if (found == 0) {
            return false;
        }
        int rung = rungs[random.nextInt(found)];

        int anchorX = originX + stepX * rung;
        int anchorZ = originZ + stepZ * rung;
        // The shelf's upper surface sits one block proud of the rung, so it
        // grows out of the ground rather than replacing it.
        int anchorY = floors[rung] + 1;

        BlockState body = Terrain.bodyAt(level, anchorX, floors[rung], anchorZ);
        if (body == null) {
            return false;
        }
        BlockState skin = Terrain.skinAt(level, anchorX, floors[rung],
            anchorZ, body);

        int radius = Math.min(config.radius().sample(random),
            window.roomAround(anchorX, anchorZ));
        if (radius < MIN_RADIUS) {
            return false;
        }
        return build(level, config, random, anchorX, anchorY, anchorZ,
            stepX, stepZ, radius, config.thickness().sample(random), skin, body);
    }

    /**
     * Lay the shelf.
     *
     * <p>The shape is a tongue rather than a disc: it reaches its full radius
     * outward over the drop, is narrower across, and barely goes back into the
     * wall, where it would be buried and cost nothing but time. The rim is
     * pushed in and out by a few lobes at a random phase, so two shelves side
     * by side are not the same stamp twice, and the thickness falls away near
     * the edge so it reads as a slab of rock and not a plinth.
     *
     * @return whether any block was actually laid
     */
    private boolean build(final WorldGenLevel level,
                          final OverhangConfiguration config,
                          final RandomSource random,
                          final int anchorX, final int anchorY, final int anchorZ,
                          final int stepX, final int stepZ,
                          final int radius, final int thickness,
                          final BlockState skin, final BlockState body) {
        double length = Math.sqrt(stepX * stepX + stepZ * stepZ);
        double outX = stepX / length;
        double outZ = stepZ / length;
        int lobes = 3 + random.nextInt(3);
        double phase = random.nextDouble() * Math.PI * 2.0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = level.getMinY();
        int placed = 0;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double out = dx * outX + dz * outZ;
                double across = dx * outZ - dz * outX;
                // Back into the wall the shelf is cut short hard; the 0.35 is
                // how much of the radius it is allowed to bury.
                double along = out >= 0.0 ? out / radius : out / (radius * 0.35);
                double side = across * config.stretch() / radius;
                double distance = Math.sqrt(along * along + side * side);
                double edge = 1.0
                    + RIM * Math.sin(Math.atan2(side, along) * lobes + phase);
                if (distance > edge) {
                    continue;
                }

                double fill = 1.0 - Math.pow(distance / edge, 3.0);
                int thick = Math.max(1, (int) Math.ceil(thickness * fill));
                int top = anchorY
                    - (int) Math.round(config.tilt() * Math.max(0.0, out));
                int x = anchorX + dx;
                int z = anchorZ + dz;

                for (int i = 0; i < thick; i++) {
                    int y = top - i;
                    if (y < minY) {
                        break;
                    }
                    cursor.set(x, y, z);
                    // The skin goes on the exposed top face only, and only
                    // where there is body under it - a one-block rim of sand
                    // with water beneath would just fall off.
                    if (Terrain.lay(level, cursor, i == 0 && thick > 1 ? skin : body)) {
                        placed++;
                    }
                }
            }
        }
        return placed > 0;
    }

}
