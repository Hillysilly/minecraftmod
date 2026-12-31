package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Where it has walked, so that it can go back into the ground the way it came
 * out. A search for a path heads for the spot right above a place down there,
 * and out at sea there is no way down from that, whatever tunnels it has dug.
 */
public final class Trail {
    private static final double STRIDE = 4.0;
    /** Further than this between two marks, and it didn't walk. */
    private static final double JUMPED = 12.0;
    /** Marks this close belong to one place, whenever it was there. */
    private static final double MEETS = 5.0;
    /** How near the trail has to come to a place to lead there. */
    private static final double LEADS = 8.0;
    /** Less far down than this it can just as well look for itself. */
    private static final int DEEP = 10;
    /** Marks from one leg of the way to the next. */
    private static final int LEG = 4;
    private static final int MOST = 3000;
    /** Further above or below a place than this, with no way there, and it is on the wrong floor of the Nether. */
    public static final int OFF = 16;
    /** As near its height as this it may come in from the side, if that is further off than it is high. */
    private static final int LEVEL = 24;
    /** Furthest it goes back, in marks. */
    private static final int BACK = 100;

    /** @param joined whether it walked here from the mark before */
    private record Mark(ResourceKey<Level> level, BlockPos at, boolean open, boolean joined) {
    }

    /** Marks that outlast a restart of the server, and how many new ones are worth writing the file for. */
    private static final int KEPT = 400;
    private static final int WRITE = 8;

    private final List<Mark> marks = new ArrayList<>();
    private final AiMemory memory;
    private int unwritten;

    Trail(AiMemory memory) {
        this.memory = memory;
        for (String line : memory.trail()) {
            String[] part = line.split(" ");
            this.marks.add(new Mark(ResourceKey.create(Registries.DIMENSION, Identifier.parse(part[0])),
                new BlockPos(Integer.parseInt(part[1]), Integer.parseInt(part[2]), Integer.parseInt(part[3])), part[4].equals("open"), part[5].equals("on")));
        }
    }

    private void write() {
        this.unwritten = 0;
        List<String> lines = new ArrayList<>();
        for (Mark mark : this.marks.subList(Math.max(0, this.marks.size() - KEPT), this.marks.size())) {
            lines.add(mark.level.identifier() + " " + mark.at.getX() + " " + mark.at.getY() + " " + mark.at.getZ()
                + (mark.open ? " open" : " under") + (mark.joined ? " on" : " new"));
        }
        this.memory.trail(lines);
    }

    /** Every tick: running and jumping it touches the ground too seldom for less, and a gap breaks the trail. */
    void tick(AiPlayer bot) {
        if (!bot.onGround()) {
            return;
        }
        BlockPos at = PathFollower.feet(bot);
        Mark last = this.marks.isEmpty() ? null : this.marks.getLast();
        boolean here = last != null && last.level == bot.level().dimension();
        if (here && last.at.closerThan(at, STRIDE)) {
            return;
        }
        if (this.marks.size() >= MOST) {
            this.marks.subList(0, MOST / 4).clear();
        }
        this.marks.add(new Mark(bot.level().dimension(), at, outside(bot.level(), at), here && last.at.closerThan(at, JUMPED)));
        if (++this.unwritten >= WRITE) {
            this.write();
        }
    }

    /** Nothing overhead but air, water, ice and leaves: a frozen sea is no roof. */
    private static boolean outside(Level level, BlockPos feet) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX(), feet.getZ());
        for (BlockPos.MutableBlockPos at = feet.above().mutable(); at.getY() < top; at.move(Direction.UP)) {
            BlockState state = level.getBlockState(at);
            if (!state.is(BlockTags.ICE) && !state.is(BlockTags.LEAVES) && !state.getCollisionShape(level, at).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * From out in the open, or the water, to a place deep under ground that it has been to: the places to go by, from the way
     * in to near there. Empty if it knows of no such way.
     */
    public List<BlockPos> into(AiPlayer bot, BlockPos to) {
        ResourceKey<Level> level = bot.level().dimension();
        BlockPos feet = PathFollower.feet(bot);
        if (to.getY() > feet.getY() - DEEP || !outside(bot.level(), feet)) {
            return List.of(); // not so deep, or in there already
        }
        int count = this.marks.size();
        int end = -1;
        for (int i = 0; i < count; i++) {
            Mark mark = this.marks.get(i);
            if (mark.level == level && !mark.open && mark.at.closerThan(to, LEADS)
                && (end < 0 || mark.at.distSqr(to) < this.marks.get(end).at.distSqr(to))) {
                end = i;
            }
        }
        if (end < 0) {
            return List.of();
        }
        double[] far = new double[count];
        int[] next = new int[count];
        Arrays.fill(far, Double.MAX_VALUE);
        Arrays.fill(next, -1);
        far[end] = 0.0;
        record Open(int mark, double far) {
        }
        PriorityQueue<Open> open = new PriorityQueue<>(Comparator.comparingDouble(Open::far));
        open.add(new Open(end, 0.0));
        while (!open.isEmpty()) {
            Open now = open.poll();
            if (now.far > far[now.mark]) {
                continue;
            }
            Mark mark = this.marks.get(now.mark);
            if (mark.open) {
                return this.legs(now.mark, next);
            }
            for (int i = 0; i < count; i++) {
                Mark other = this.marks.get(i);
                boolean walked = i == now.mark - 1 && mark.joined || i == now.mark + 1 && other.joined;
                if (other.level != level || !walked && !mark.at.closerThan(other.at, MEETS)) {
                    continue;
                }
                double total = now.far + Math.sqrt(mark.at.distSqr(other.at)) + (walked ? 0.0 : 1.0);
                if (total < far[i]) {
                    far[i] = total;
                    next[i] = now.mark;
                    open.add(new Open(i, total));
                }
            }
        }
        return List.of();
    }

    /**
     * Stuck far above or below a place: the way it came by, back to where it was near that height. It has walked it, so there is
     * a way, which a search from up there doesn't find. Empty if it came from no such place.
     */
    public List<BlockPos> back(AiPlayer bot, BlockPos to) {
        if (Math.abs(bot.getBlockY() - to.getY()) <= OFF) {
            return List.of();
        }
        List<BlockPos> legs = new ArrayList<>();
        int since = 0;
        for (int i = this.marks.size() - 1; i >= Math.max(0, this.marks.size() - BACK); i--) {
            Mark mark = this.marks.get(i);
            if (mark.level != bot.level().dimension()) {
                break;
            }
            int high = Math.abs(mark.at.getY() - to.getY());
            boolean there = high <= LEVEL && Math.hypot(mark.at.getX() - to.getX(), mark.at.getZ() - to.getZ()) >= high;
            if (there || ++since >= LEG) {
                legs.add(mark.at);
                since = 0;
            }
            if (there) {
                return legs;
            }
            if (!mark.joined) {
                break;
            }
        }
        return List.of();
    }

    private List<BlockPos> legs(int from, int[] next) {
        List<BlockPos> legs = new ArrayList<>();
        int since = LEG;
        for (int at = from; at >= 0; at = next[at]) {
            if (++since > LEG || next[at] < 0) {
                legs.add(this.marks.get(at).at);
                since = 1;
            }
        }
        return legs;
    }
}
