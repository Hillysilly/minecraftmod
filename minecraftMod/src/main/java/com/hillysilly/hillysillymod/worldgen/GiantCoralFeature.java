package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BaseCoralWallFanBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Vanilla's coral, three times the size and rounded off.
 *
 * <h2>Vanilla's shapes, drawn thicker</h2>
 *
 * <p>The three shapes are vanilla's own - {@code CoralTreeFeature},
 * {@code CoralClawFeature} and {@code CoralMushroomFeature} - with their dice
 * rolled exactly as vanilla rolls them. What changes is how the result is drawn.
 * Vanilla lays one block per step; this records the steps as a skeleton, scales
 * it by {@link Config#scale}, and draws every stretch of it as a round tube -
 * thickest at the trunk, tapering to the tips - so a branch is a limb rather
 * than a stack of cubes, and where two tubes meet the joint is rounded instead
 * of stepped. The mushroom, which vanilla builds as a hollow box with its edges
 * knocked off, is drawn as the shape that was approximating: a hollow dome, with
 * holes punched in it at vanilla's rate.
 *
 * <p>Scaling the skeleton rather than every block is what the smoother version
 * means. A true three-times voxel copy makes every limb exactly three blocks
 * square, which reads as a model of coral; this keeps the proportions and loses
 * the grid.
 *
 * <h2>Decorated at the ordinary size</h2>
 *
 * <p>Fans, coral plants and sea pickles go on the outside of the finished shape
 * at vanilla's own odds, one block at a time. Scaled up they would be walls of
 * fan; left small they are what makes the thing read as living coral.
 *
 * <h2>What it may touch</h2>
 *
 * <p>Only water, and coral that is already there - the same rule vanilla's coral
 * follows, and the reason a giant coral that reaches the surface stops at it
 * rather than standing a dry, dying trunk in the air. Rock is never replaced,
 * so a shape rolled into a slope is simply cut by it. The whole shape is
 * centred on where it grows and checked against the sixteen blocks a feature
 * may write; the rare one too big to fit is skipped rather than clipped.
 */
public class GiantCoralFeature extends Feature<GiantCoralFeature.Config> {

    /** Vanilla's decoration odds, per coral block with water beside it. */
    private static final float PLANT_ON_TOP = 0.25F;
    private static final float PICKLE_ON_TOP = 0.05F;
    private static final float FAN_ON_SIDE = 0.20F;

    /** How much thicker than a branch the trunk is, and how thin a tip gets. */
    private static final double TRUNK = 1.3;
    private static final double TIP = 0.75;

    /** The dome's wall, as a multiple of the tube radius. */
    private static final double SHELL = 1.4;

    /** Vanilla's mushroom leaves a tenth of its shell out. */
    private static final float MUSHROOM_HOLES = 0.1F;

    public record Config(double scale, double radius) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                Codec.doubleRange(1.0, 4.0).optionalFieldOf("scale", 3.0)
                    .forGetter(Config::scale),
                Codec.doubleRange(0.5, 3.0).optionalFieldOf("radius", 1.25)
                    .forGetter(Config::radius)
            ).apply(instance, Config::new));
    }

    /** One stretch of limb: a tube between two points, tapering from r0 to r1. */
    private record Tube(Vec3 from, Vec3 to, double r0, double r1) {}

    public GiantCoralFeature(final Codec<Config> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        Config config = context.config();
        BlockPos origin = context.origin();

        Optional<Block> coral = BuiltInRegistries.BLOCK
            .getRandomElementOf(BlockTags.CORAL_BLOCKS, random).map(Holder::value);
        if (coral.isEmpty()) {
            return false;
        }

        // Which of vanilla's three, at vanilla's odds - its warm-ocean
        // selector weighs them equally.
        Set<BlockPos> shape = switch (random.nextInt(3)) {
            case 0 -> this.drawTubes(tree(random), config);
            case 1 -> this.drawTubes(claw(random), config);
            default -> mushroom(random, config);
        };
        if (shape.isEmpty()) {
            return false;
        }

        // Centred on where it grows, so a claw that reaches one way does not
        // run off the edge of what a feature may write.
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : shape) {
            minX = Math.min(minX, p.getX());
            maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ());
            maxZ = Math.max(maxZ, p.getZ());
        }
        int shiftX = -(minX + maxX) / 2;
        int shiftZ = -(minZ + maxZ) / 2;
        int reach = Math.max((maxX - minX) / 2, (maxZ - minZ) / 2) + 2;
        Window window = Window.of(level);
        if (window.roomAround(origin.getX(), origin.getZ()) < reach) {
            return false;
        }

        BlockState block = coral.get().defaultBlockState();
        List<BlockPos> placed = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (BlockPos p : shape) {
            cursor.set(origin.getX() + p.getX() + shiftX, origin.getY() + p.getY(),
                origin.getZ() + p.getZ() + shiftZ);
            if (level.isOutsideBuildHeight(cursor.getY())) {
                continue;
            }
            BlockState here = level.getBlockState(cursor);
            if (here.is(Blocks.WATER) || here.is(BlockTags.CORALS)) {
                level.setBlock(cursor, block, 2);
                placed.add(cursor.immutable());
            }
        }
        for (BlockPos pos : placed) {
            this.decorate(level, random, pos);
        }
        return !placed.isEmpty();
    }

    // ---- vanilla's shapes, as skeletons ---------------------------------

    /** {@code CoralTreeFeature}: a short trunk and two to four climbing branches. */
    private static List<Tube> tree(final RandomSource random) {
        List<Tube> tubes = new ArrayList<>();
        int trunkHeight = random.nextInt(3) + 1;
        Vec3 base = new Vec3(0, 0, 0);
        Vec3 top = new Vec3(0, trunkHeight - 1, 0);
        tubes.add(new Tube(base, top, TRUNK, TRUNK * 0.9));

        int branches = random.nextInt(3) + 2;
        List<Direction> directions = Direction.Plane.HORIZONTAL.shuffledCopy(random);
        for (Direction dir : directions.subList(0, branches)) {
            // Vanilla starts each branch one step out from the block above the
            // trunk's last, then climbs, stepping outward now and then.
            List<Vec3> path = new ArrayList<>();
            path.add(top);
            int x = dir.getStepX(), y = trunkHeight, z = dir.getStepZ();
            int height = random.nextInt(5) + 2;
            int segment = 0;
            for (int j = 0; j < height; j++) {
                path.add(new Vec3(x, y, z));
                segment++;
                y++;
                if (j == 0 || segment >= 2 && random.nextFloat() < 0.25F) {
                    x += dir.getStepX();
                    z += dir.getStepZ();
                    segment = 0;
                }
            }
            addPath(tubes, path, 1.0, TIP);
        }
        return tubes;
    }

    /** {@code CoralClawFeature}: a knuckle and two or three hooked fingers. */
    private static List<Tube> claw(final RandomSource random) {
        List<Tube> tubes = new ArrayList<>();
        Direction claw = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        int branches = random.nextInt(2) + 2;
        List<Direction> possible = new ArrayList<>(
            List.of(claw, claw.getClockWise(), claw.getCounterClockWise()));
        for (int i = possible.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Direction t = possible.get(i);
            possible.set(i, possible.get(j));
            possible.set(j, t);
        }

        for (Direction branch : possible.subList(0, branches)) {
            List<Vec3> path = new ArrayList<>();
            path.add(Vec3.ZERO);
            int x = branch.getStepX(), y = 0, z = branch.getStepZ();
            int sideways = random.nextInt(2) + 1;
            int inward;
            Direction segment;
            if (branch == claw) {
                segment = claw;
                inward = random.nextInt(3) + 2;
            } else {
                y++;
                segment = random.nextBoolean() ? branch : Direction.UP;
                inward = random.nextInt(3) + 3;
            }
            for (int i = 0; i < sideways; i++) {
                path.add(new Vec3(x, y, z));
                x += segment.getStepX();
                y += segment.getStepY();
                z += segment.getStepZ();
            }
            x -= segment.getStepX();
            y -= segment.getStepY();
            z -= segment.getStepZ();
            y++;
            for (int i = 0; i < inward; i++) {
                x += claw.getStepX();
                z += claw.getStepZ();
                path.add(new Vec3(x, y, z));
                if (random.nextFloat() < 0.25F) {
                    y++;
                }
            }
            addPath(tubes, path, TRUNK * 0.9, TIP);
        }
        return tubes;
    }

    /** A path drawn as tubes, tapering evenly from its first point to its last. */
    private static void addPath(final List<Tube> tubes, final List<Vec3> path,
                                final double startRadius, final double endRadius) {
        int n = path.size() - 1;
        for (int i = 0; i < n; i++) {
            double r0 = startRadius + (endRadius - startRadius) * i / n;
            double r1 = startRadius + (endRadius - startRadius) * (i + 1) / n;
            tubes.add(new Tube(path.get(i), path.get(i + 1), r0, r1));
        }
    }

    private Set<BlockPos> drawTubes(final List<Tube> tubes, final Config config) {
        Set<BlockPos> out = new HashSet<>();
        double s = config.scale();
        for (Tube tube : tubes) {
            Vec3 a = tube.from().scale(s);
            Vec3 b = tube.to().scale(s);
            double r0 = tube.r0() * config.radius();
            double r1 = tube.r1() * config.radius();
            double rMax = Math.max(r0, r1);
            Vec3 ab = b.subtract(a);
            double len2 = ab.lengthSqr();
            int x0 = (int) Math.floor(Math.min(a.x, b.x) - rMax);
            int x1 = (int) Math.ceil(Math.max(a.x, b.x) + rMax);
            int y0 = (int) Math.floor(Math.min(a.y, b.y) - rMax);
            int y1 = (int) Math.ceil(Math.max(a.y, b.y) + rMax);
            int z0 = (int) Math.floor(Math.min(a.z, b.z) - rMax);
            int z1 = (int) Math.ceil(Math.max(a.z, b.z) + rMax);
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        Vec3 p = new Vec3(x, y, z);
                        double t = len2 == 0.0 ? 0.0
                            : Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / len2));
                        double r = r0 + (r1 - r0) * t;
                        if (p.distanceToSqr(a.add(ab.scale(t))) <= r * r) {
                            out.add(new BlockPos(x, y, z));
                        }
                    }
                }
            }
        }
        return out;
    }

    /**
     * {@code CoralMushroomFeature}'s hollow box, drawn as the dome it stands in
     * for: the same three rolled dimensions and the same sink into the floor,
     * a shell of {@link #SHELL} tube radii, and a tenth of it left open in
     * holes about the size one vanilla block becomes.
     */
    private static Set<BlockPos> mushroom(final RandomSource random, final Config config) {
        double s = config.scale();
        double ax = (random.nextInt(3) + 4) * s / 2.0;
        double ay = (random.nextInt(3) + 4) * s / 2.0;
        double az = (random.nextInt(3) + 4) * s / 2.0;
        double sink = (random.nextInt(3) + 1) * s;
        double cy = ay - sink;
        double wall = SHELL * config.radius();

        Set<BlockPos> shell = new HashSet<>();
        int rx = (int) Math.ceil(ax), ry = (int) Math.ceil(ay), rz = (int) Math.ceil(az);
        for (int x = -rx; x <= rx; x++) {
            for (int y = -ry; y <= ry; y++) {
                for (int z = -rz; z <= rz; z++) {
                    double outer = sq(x / ax) + sq(y / ay) + sq(z / az);
                    double inner = sq(x / (ax - wall)) + sq(y / (ay - wall))
                        + sq(z / (az - wall));
                    if (outer <= 1.0 && inner > 1.0) {
                        shell.add(new BlockPos(x, (int) Math.round(y + cy), z));
                    }
                }
            }
        }

        // The holes: centred on shell blocks picked at random, each clearing a
        // ball the size one of vanilla's missing blocks becomes, until about
        // a tenth of the shell is gone.
        List<BlockPos> blocks = new ArrayList<>(shell);
        int target = (int) (shell.size() * MUSHROOM_HOLES);
        double holeR = s / 2.0 + 0.5;
        int removed = 0;
        for (int guard = 0; removed < target && guard < 200 && !blocks.isEmpty(); guard++) {
            BlockPos c = blocks.get(random.nextInt(blocks.size()));
            int before = shell.size();
            shell.removeIf(p -> p.distSqr(c) <= holeR * holeR);
            removed += before - shell.size();
        }
        return shell;
    }

    private static double sq(final double v) {
        return v * v;
    }

    // ---- vanilla's decorations, at vanilla's size ------------------------

    /** {@code CoralFeature.placeCoralBlock}'s trimmings, for one placed block. */
    private void decorate(final WorldGenLevel level, final RandomSource random,
                          final BlockPos pos) {
        BlockPos above = pos.above();
        if (level.getBlockState(above).is(Blocks.WATER)) {
            if (random.nextFloat() < PLANT_ON_TOP) {
                BuiltInRegistries.BLOCK.getRandomElementOf(BlockTags.CORALS, random)
                    .map(Holder::value)
                    .ifPresent(b -> level.setBlock(above, b.defaultBlockState(), 2));
            } else if (random.nextFloat() < PICKLE_ON_TOP) {
                level.setBlock(above, Blocks.SEA_PICKLE.defaultBlockState()
                    .setValue(SeaPickleBlock.PICKLES, random.nextInt(4) + 1), 2);
            }
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (random.nextFloat() >= FAN_ON_SIDE) {
                continue;
            }
            BlockPos side = pos.relative(direction);
            if (!level.getBlockState(side).is(Blocks.WATER)) {
                continue;
            }
            BuiltInRegistries.BLOCK.getRandomElementOf(BlockTags.WALL_CORALS, random)
                .map(Holder::value).ifPresent(fan -> {
                    BlockState state = fan.defaultBlockState();
                    if (state.hasProperty(BaseCoralWallFanBlock.FACING)) {
                        state = state.setValue(BaseCoralWallFanBlock.FACING, direction);
                    }
                    level.setBlock(side, state, 2);
                });
        }
    }
}
