package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A hole two by two and two deep, with piglins in it: they can't get out, wander off or be led away, and one stands at the edge and
 * feeds them gold. Gold at the bottom brings them in by themselves. For one that won't come there is another way: given an ingot it stands and
 * looks at it for six seconds, and that is time enough to dig the ground out from under it.
 */
final class PiglinPit {
    private static final int DEEP = 2;
    /** Ticks the digging may take: a piglin stands still for 119. */
    private static final double QUICK = 70.0;
    /** The same with nobody waiting. */
    private static final double SLOW = 400.0;
    /** One further off than this from the hole there is gets one of its own. */
    private static final double NEAR = 6.0;

    private final AiPlayer bot;
    /** The columns dug out, each as its top block. */
    private final Set<BlockPos> columns = new HashSet<>();
    private final Deque<BlockPos> digging = new ArrayDeque<>();

    /** Why it could not dig under the last one. */
    private String problem = "";
    private boolean crowded;

    PiglinPit(AiPlayer bot) {
        this.bot = bot;
    }

    String problem() {
        return this.problem;
    }

    /** Whether it only has to stand further off. */
    boolean crowded() {
        return this.crowded;
    }

    boolean isDug() {
        return !this.columns.isEmpty();
    }

    boolean isDigging() {
        return !this.digging.isEmpty();
    }

    /** Whether it is down there. */
    boolean holds(Entity entity) {
        return this.columns.stream().anyMatch(top -> Mth.floor(entity.getX()) == top.getX() && Mth.floor(entity.getZ()) == top.getZ()
            && entity.getY() < top.getY() && entity.getY() > top.getY() - DEEP - 0.5);
    }

    /** Has it dig one beside itself. False if there is no good place within reach. */
    boolean beside() {
        BlockPos feet = PathFollower.feet(this.bot);
        ServerLevel level = this.bot.level();
        Set<BlockPos> mine = columns(this.bot.getBoundingBox().inflate(0.1, 0.0, 0.1), feet.getY() - 1);
        Set<BlockPos> best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos corner : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(2, -1, 2))) {
            BlockPos at = corner.immutable();
            Set<BlockPos> hole = Set.of(at, at.east(), at.south(), at.east().south());
            double far = Math.hypot(at.getX() + 1.0 - this.bot.getX(), at.getZ() + 1.0 - this.bot.getZ());
            boolean open = hole.stream().allMatch(top -> level.getBlockState(top.above()).getCollisionShape(level, top.above()).isEmpty()
                && level.getBlockState(top.above(2)).getCollisionShape(level, top.above(2)).isEmpty());
            if (open && far < nearest && hole.stream().noneMatch(mine::contains) && this.takes(hole) < SLOW) {
                nearest = far;
                best = hole;
            }
        }
        if (best == null) {
            return false;
        }
        for (int down = 0; down < DEEP; down++) {
            for (BlockPos top : best) {
                this.digging.add(top.below(down));
            }
        }
        this.columns.addAll(best);
        return true;
    }

    /** The middle of it, level with the ground round it. */
    Vec3 middle() {
        AABB all = this.columns.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        return new Vec3(all.getCenter().x, all.maxY, all.getCenter().z);
    }

    /** Has it dig the ground out from under this one, which has just been given gold. False if that won't do here. */
    boolean under(Entity piglin) {
        BlockPos ground = piglin.blockPosition().below();
        this.crowded = false;
        if (!piglin.onGround() || this.holds(piglin)) {
            this.problem = "it is not standing on the ground";
            return false;
        }
        this.problem = "the ground there won't do";
        Set<BlockPos> own = columns(piglin.getBoundingBox(), ground.getY());
        Set<BlockPos> mine = columns(this.bot.getBoundingBox().inflate(0.1, 0.0, 0.1), ground.getY());
        Set<BlockPos> best = null;
        double least = QUICK;
        for (Set<BlockPos> hole : this.shapes(own, ground)) {
            if (!hole.containsAll(own)) {
                continue;
            }
            double takes = this.takes(hole);
            if (takes < least && hole.stream().anyMatch(mine::contains)) {
                this.crowded = true;
            } else if (takes < least) {
                least = takes;
                best = hole;
            }
        }
        if (best == null) {
            if (this.crowded) {
                this.problem = "it stood too close";
            }
            return false;
        }
        this.crowded = false;
        // Its own ground first, so that it is down before it looks up.
        List<BlockPos> order = new ArrayList<>(own);
        best.stream().filter(top -> !own.contains(top)).forEach(order::add);
        for (int down = 0; down < DEEP; down++) {
            for (BlockPos top : order.subList(0, own.size())) {
                this.digging.add(top.below(down));
            }
        }
        for (BlockPos top : order.subList(own.size(), order.size())) {
            for (int down = 0; down < DEEP; down++) {
                this.digging.add(top.below(down));
            }
        }
        this.columns.addAll(best);
        return true;
    }

    private static Set<BlockPos> columns(AABB box, int y) {
        Set<BlockPos> under = new HashSet<>();
        for (int x = Mth.floor(box.minX + 0.01); x <= Mth.floor(box.maxX - 0.01); x++) {
            for (int z = Mth.floor(box.minZ + 0.01); z <= Mth.floor(box.maxZ - 0.01); z++) {
                under.add(new BlockPos(x, y, z));
            }
        }
        return under;
    }

    /** Two by two round it; or, beside a hole that is there already, only what it stands on. */
    private List<Set<BlockPos>> shapes(Set<BlockPos> own, BlockPos ground) {
        if (this.columns.stream().anyMatch(top -> top.getY() == ground.getY() && top.closerThan(ground, NEAR))) {
            return List.of(own);
        }
        List<Set<BlockPos>> shapes = new ArrayList<>();
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                BlockPos corner = ground.offset(dx, 0, dz);
                shapes.add(Set.of(corner, corner.east(), corner.south(), corner.east().south()));
            }
        }
        return shapes;
    }

    /** Ticks to dig it, or no end of them if it would not hold them, or lets lava in. */
    private double takes(Set<BlockPos> hole) {
        ServerLevel level = this.bot.level();
        double ticks = 0.0;
        for (BlockPos top : hole) {
            for (int down = 0; down < DEEP; down++) {
                BlockPos pos = top.below(down);
                BlockState state = level.getBlockState(pos);
                float hardness = state.getDestroySpeed(level, pos);
                if (hardness < 0.0F || state.hasBlockEntity() || state.is(BlockTags.GUARDED_BY_PIGLINS)
                    || !state.isCollisionShapeFullBlock(level, pos) || Terrain.touchesLava(level, pos) || !this.bot.inReach(pos)) {
                    return Double.MAX_VALUE;
                }
                ticks += Kit.breakTicks(this.bot, state, hardness) + 2.0;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos wall = pos.relative(side);
                    BlockPos over = wall.above(down);
                    if (!hole.contains(over) && !this.columns.contains(over)
                        && !level.getBlockState(wall).isCollisionShapeFullBlock(level, wall)) {
                        return Double.MAX_VALUE; // it would walk out there
                    }
                }
            }
            BlockPos floor = top.below(DEEP);
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
                return Double.MAX_VALUE;
            }
        }
        return ticks;
    }

    /** One tick of digging. */
    void dig() {
        while (!this.digging.isEmpty() && this.bot.level().getBlockState(this.digging.getFirst())
                .getCollisionShape(this.bot.level(), this.digging.getFirst()).isEmpty()) {
            this.digging.removeFirst();
        }
        if (this.digging.isEmpty()) {
            this.bot.actions.stopAll();
        } else if (!this.bot.dig(this.digging.getFirst())) {
            this.digging.removeFirst();
        }
    }

    /** Beside it, on the ground: {@code by} the one it wants to reach, or anywhere if that is null. */
    Goal edge(BlockPos by) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                BlockPos ground = new BlockPos(x, y - 1, z);
                return !PiglinPit.this.columns.contains(ground) && Math.max(Math.abs(x - by.getX()), Math.abs(z - by.getZ())) <= 2
                    && PiglinPit.this.columns.stream().anyMatch(top -> top.getY() == y - 1 && top.distManhattan(ground) == 1);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0.0, Math.max(Math.abs(x - by.getX()), Math.abs(z - by.getZ())) - 2) * TICKS_PER_BLOCK;
            }
        };
    }

    /** Whether it has fallen in there itself. */
    boolean traps() {
        BlockPos feet = PathFollower.feet(this.bot);
        return this.columns.stream().anyMatch(top -> top.getX() == feet.getX() && top.getZ() == feet.getZ() && feet.getY() <= top.getY());
    }
}
