package com.hillysilly.hillysillymod.aiplayer.path;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;


import java.util.ArrayList;
import java.util.List;

/**
 * Where a path should end. Positions are the block its feet are in.
 *
 * <p>{@link #heuristic} guesses the ticks still to go. It should not guess
 * high, or the search settles for worse paths than there are.
 */
public interface Goal {
    /** Ticks to sprint one block, the cheapest way to cover ground. */
    double TICKS_PER_BLOCK = 3.6;

    boolean reached(int x, int y, int z);

    double heuristic(int x, int y, int z);

    /** Within {@code range} blocks of a position; 0 is the block itself. */
    static Goal near(BlockPos to, double range) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                double dx = x - to.getX();
                double dy = y - to.getY();
                double dz = z - to.getZ();
                return dx * dx + dy * dy + dz * dz <= range * range;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, guess(x, y, z, to) - range * TICKS_PER_BLOCK);
            }
        };
    }

    /** A column, at whatever height the ground is. */
    static Goal column(int toX, int toZ, double range) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                double dx = x - toX;
                double dz = z - toZ;
                return dx * dx + dz * dz <= range * range;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, flat(x - toX, z - toZ) - range * TICKS_PER_BLOCK);
            }
        };
    }

    /** Where this block can be hit from: its middle within {@code reach} of the eyes. */
    static Goal reach(BlockPos block, double reach) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                double dx = x - block.getX();
                double dy = y + 1.62 - (block.getY() + 0.5);
                double dz = z - block.getZ();
                return dx * dx + dy * dy + dz * dz <= reach * reach;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, guess(x, y, z, block) - reach * TICKS_PER_BLOCK);
            }
        };
    }

    /** Where this block can be mined from without taking anything else out of the way first. */
    static Goal hits(ServerLevel level, BlockPos block, double reach) {
        Goal range = reach(block, reach);
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return range.reached(x, y, z) && bare(level, new Vec3(x + 0.5, y + 1.62, z + 0.5), block);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return range.heuristic(x, y, z);
            }
        };
    }

    /** Whether nothing but leaves and the like is between these eyes and some side of this block. */
    static boolean bare(ServerLevel level, Vec3 eyes, BlockPos block) {
        Vec3 middle = Vec3.atCenterOf(block);
        for (Direction side : Direction.values()) {
            Vec3 out = Vec3.atLowerCornerOf(side.getUnitVec3i());
            if (eyes.subtract(middle).dot(out) > 0.5 && !level.getBlockState(block.relative(side)).canOcclude()
                && clear(level, eyes, middle.add(out.scale(0.45)), block)) {
                return true;
            }
        }
        return false;
    }

    /** Whether nothing but leaves and the like is on the way to this point, which belongs to this block. */
    static boolean clear(ServerLevel level, Vec3 from, Vec3 to, BlockPos block) {
        Vec3 on = to.subtract(from).normalize().scale(0.05);
        for (int soft = 0; soft < 40; soft++) {
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(block)) {
                return true;
            }
            float strength = level.getBlockState(hit.getBlockPos()).getDestroySpeed(level, hit.getBlockPos());
            if (strength < 0.0F || strength > 0.3F) {
                return false;
            }
            from = hit.getLocation().add(on);
            if (from.distanceToSqr(to) < 0.01) {
                return true;
            }
        }
        return false;
    }

    /** The same, but standing in no water: it slows mining down up to 25 times, and streams push. */
    static Goal dry(ServerLevel level, Goal goal) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return goal.reached(x, y, z) && level.getFluidState(new BlockPos(x, y, z)).isEmpty()
                    && level.getFluidState(new BlockPos(x, y + 1, z)).isEmpty();
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return goal.heuristic(x, y, z);
            }
        };
    }

    /** The same, but only where there is something to stand on, under water too. */
    static Goal footing(ServerLevel level, Goal goal) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                BlockPos floor = new BlockPos(x, y - 1, z);
                return goal.reached(x, y, z) && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return goal.heuristic(x, y, z);
            }
        };
    }

    /**
     * Where a point can be seen from, no further than {@code reach} from the
     * eyes: what a click on it needs. {@code block} is what the point belongs
     * to, and doesn't count as being in the way, or as somewhere to stand.
     */
    static Goal sees(ServerLevel level, BlockPos block, Vec3 point, double reach) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                Vec3 eyes = new Vec3(x + 0.5, y + 1.62, z + 0.5);
                if (eyes.distanceToSqr(point) > reach * reach
                    || x == block.getX() && z == block.getZ() && (y == block.getY() || y + 1 == block.getY())) {
                    return false;
                }
                BlockHitResult hit = level.clip(new ClipContext(eyes, point, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
                return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(block);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, guess(x, y, z, block) - reach * TICKS_PER_BLOCK);
            }
        };
    }

    /** At least this far from every one of these points. */
    static Goal away(List<Vec3> from, double distance) {
        return new Goal() {
            private double nearest(int x, int y, int z) {
                double best = Double.MAX_VALUE;
                for (Vec3 point : from) {
                    best = Math.min(best, point.distanceTo(new Vec3(x + 0.5, y, z + 0.5)));
                }
                return best;
            }

            @Override
            public boolean reached(int x, int y, int z) {
                return this.nearest(x, y, z) >= distance;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, distance - this.nearest(x, y, z)) * TICKS_PER_BLOCK;
            }
        };
    }

    /** Where none of these eyes can see it, and not right beside them either. The nearest such place will do. */
    static Goal hidden(ServerLevel level, List<Vec3> eyes, double apart) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                Vec3 feet = new Vec3(x + 0.5, y + 0.3, z + 0.5);
                Vec3 head = feet.add(0.0, 1.4, 0.0);
                return eyes.stream().allMatch(eye -> eye.distanceToSqr(feet) >= apart * apart
                    && blocked(level, eye, feet) && blocked(level, eye, head));
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return 0.0;
            }
        };
    }

    /**
     * These eyes, and where each could be a moment from now. A corner of the blazes' own room is no cover: one of them drifts a step to
     * the side, and there it stands. Round the bend of a tunnel is.
     */
    static List<Vec3> drifting(ServerLevel level, List<Vec3> eyes) {
        List<Vec3> all = new ArrayList<>(eyes);
        for (Vec3 eye : eyes) {
            for (Vec3 step : DRIFT) {
                Vec3 to = eye.add(step);
                if (!blocked(level, eye, to)) {
                    all.add(to);
                }
            }
        }
        return all;
    }

    Vec3[] DRIFT = {new Vec3(3.0, 0.0, 0.0), new Vec3(-3.0, 0.0, 0.0), new Vec3(0.0, 0.0, 3.0), new Vec3(0.0, 0.0, -3.0),
        new Vec3(0.0, 2.0, 0.0)};

    private static boolean blocked(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
            CollisionContext.empty())).getType() != HitResult.Type.MISS;
    }

    private static double guess(int x, int y, int z, BlockPos to) {
        double dy = to.getY() - y;
        return flat(x - to.getX(), z - to.getZ()) + (dy > 0 ? dy * 2.0 : -dy);
    }

    /** Ticks to cover a flat distance in straight and diagonal steps. */
    private static double flat(int dx, int dz) {
        int a = Math.abs(dx);
        int b = Math.abs(dz);
        return (Math.max(a, b) + 0.4142 * Math.min(a, b)) * TICKS_PER_BLOCK;
    }
}
