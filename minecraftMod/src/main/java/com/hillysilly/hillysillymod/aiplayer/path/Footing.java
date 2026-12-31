package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Cell;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Kind;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Where a slip, or a push, would be the end of it: beside a drop into lava,
 * into the void, or too deep to live through.
 */
public final class Footing {
    /** Falling further than this kills, or as good as: 23 does at full health, and it seldom has that in a fight. */
    private static final int DEEP = 18;

    private final Terrain terrain;
    private final Long2BooleanOpenHashMap known = new Long2BooleanOpenHashMap();

    public Footing(Terrain terrain) {
        this.terrain = terrain;
    }

    /** Whether something let go of here would die. */
    public boolean deadly(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        if (this.known.containsKey(key)) {
            return this.known.get(key);
        }
        boolean deadly = true;
        for (int bottom = y; y - bottom < DEEP; bottom--) {
            Cell cell = this.terrain.at(x, bottom, z);
            if (cell.kind() == Kind.UNKNOWN && bottom == y) {
                deadly = false; // not loaded; below the world is another matter
                break;
            }
            if (cell.floor() || cell.kind() == Kind.WATER || cell.kind() == Kind.DANGER) {
                deadly = cell.kind() == Kind.DANGER;
                break;
            }
        }
        this.known.put(key, deadly);
        return deadly;
    }

    /** Whether there is such a drop within this many blocks to any side. */
    public boolean atEdge(int x, int y, int z, int within) {
        for (int dx = -within; dx <= within; dx++) {
            for (int dz = -within; dz <= within; dz++) {
                if (this.deadly(x + dx, y, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether being pushed off a pillar here costs no more than the pillar: nothing falls away by more than two blocks round it, and no lava. */
    public boolean isLevel(BlockPos feet, int within) {
        for (int dx = -within; dx <= within; dx++) {
            for (int dz = -within; dz <= within; dz++) {
                boolean found = false;
                for (int y = feet.getY(); y >= feet.getY() - 3 && !found; y--) {
                    Cell cell = this.terrain.at(feet.getX() + dx, y, feet.getZ() + dz);
                    if (cell.kind() == Kind.DANGER) {
                        return false;
                    }
                    found = cell.floor();
                }
                if (!found) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The nearest such place with so many blocks of air above it, or null. */
    public @Nullable BlockPos levelGround(BlockPos from, int range, int within, int air) {
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-range, -3, -range), from.offset(range, 3, range))) {
            if (best != null && pos.distSqr(from) >= best.distSqr(from)
                || !this.terrain.at(pos.getX(), pos.getY() - 1, pos.getZ()).floor()) {
                continue;
            }
            boolean open = true;
            for (int up = 0; up < air && open; up++) {
                open = this.terrain.at(pos.getX(), pos.getY() + up, pos.getZ()).kind() == Kind.OPEN;
            }
            if (open && this.isLevel(pos, within)) {
                best = pos.immutable();
            }
        }
        return best;
    }

    /** How many of the 49 places in a square of seven round here are at the same height, with this much air above. */
    public int flatness(BlockPos feet, int air) {
        int flat = 0;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                flat += this.flat(feet.getX() + dx, feet.getY(), feet.getZ() + dz, air) ? 1 : 0;
            }
        }
        return flat;
    }

    private boolean flat(int x, int y, int z, int air) {
        if (!this.terrain.at(x, y - 1, z).floor()) {
            return false;
        }
        for (int up = 0; up < air; up++) {
            if (this.terrain.at(x, y + up, z).kind() != Kind.OPEN) {
                return false;
            }
        }
        return true;
    }

    /** The nearest place that is as flat as that and suits otherwise, or null. */
    public @Nullable BlockPos flatGround(BlockPos from, int range, int updown, int air, int least, Predicate<BlockPos> suits) {
        int side = 2 * (range + 3) + 1;
        BlockPos best = null;
        for (int dy = -updown; dy <= updown; dy++) {
            int y = from.getY() + dy;
            // Added up once, or every place would be looked at 49 times.
            int[][] sums = new int[side + 1][side + 1];
            for (int i = 0; i < side; i++) {
                for (int k = 0; k < side; k++) {
                    boolean flat = this.flat(from.getX() + i - range - 3, y, from.getZ() + k - range - 3, air);
                    sums[i + 1][k + 1] = sums[i][k + 1] + sums[i + 1][k] - sums[i][k] + (flat ? 1 : 0);
                }
            }
            for (int dx = -range; dx <= range; dx++) {
                for (int dz = -range; dz <= range; dz++) {
                    int i = dx + range;
                    int k = dz + range;
                    BlockPos pos = from.offset(dx, dy, dz);
                    if (sums[i + 7][k + 7] - sums[i][k + 7] - sums[i + 7][k] + sums[i][k] >= least
                        && (best == null || pos.distSqr(from) < best.distSqr(from))
                        && this.flat(pos.getX(), y, pos.getZ(), air) && suits.test(pos)) {
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    /** The nearest place to stand well away from any such drop, rather away from this than toward it. */
    public @Nullable BlockPos firmGround(BlockPos from, BlockPos awayFrom, int range, int within) {
        BlockPos best = null;
        double least = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-range, -3, -range), from.offset(range, 3, range))) {
            double cost = Math.sqrt(pos.distSqr(from)) - 0.5 * Math.sqrt(pos.distSqr(awayFrom));
            if (cost < least && this.terrain.at(pos.getX(), pos.getY() - 1, pos.getZ()).floor()
                && this.terrain.at(pos.getX(), pos.getY(), pos.getZ()).kind() == Kind.OPEN
                && this.terrain.at(pos.getX(), pos.getY() + 1, pos.getZ()).kind() == Kind.OPEN
                && !this.atEdge(pos.getX(), pos.getY(), pos.getZ(), within)) {
                least = cost;
                best = pos.immutable();
            }
        }
        return best;
    }
}
