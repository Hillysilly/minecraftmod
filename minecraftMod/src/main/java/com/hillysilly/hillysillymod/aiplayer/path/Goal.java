package com.hillysilly.hillysillymod.aiplayer.path;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;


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
