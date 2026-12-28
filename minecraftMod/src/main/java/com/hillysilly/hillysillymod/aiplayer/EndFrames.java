package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Keeps count of the frames of the end portal it has seen: which have an eye,
 * which don't, and how many pearls that still takes. Claude gets that wrong
 * when it has to work it out from single blocks, and forgets it while away.
 * Kept in the memory file. Server thread only.
 */
final class EndFrames {
    private static final String FULL = "eye";
    private static final String EMPTY = "empty";
    /** A portal has this many. */
    private static final int ALL = 12;
    /** From further off it can't tell whether there is an eye in one. */
    private static final double TELLS = 32.0;
    /** A bed further from the portal than this is no use for a second try. */
    private static final double CLOSE = 100.0;

    private final AiMemory memory;

    EndFrames(AiMemory memory) {
        this.memory = memory;
    }

    /** Takes note of those it has seen, now that it is near enough to make out the eyes. */
    void tick(AiPlayer bot) {
        String dimension = Places.dimension(bot);
        for (BlockPos pos : bot.agent().sight().frames(bot, TELLS)) {
            BlockState state = bot.level().getBlockState(pos);
            this.memory.frame(new AiMemory.Place(dimension, pos, state.getValue(EndPortalFrameBlock.HAS_EYE) ? FULL : EMPTY));
        }
    }

    /** What there is to do about it, in words; empty if it knows of no frame, or is through already. */
    String describe(AiPlayer bot) {
        List<AiMemory.Place> frames = this.memory.frames();
        if (frames.isEmpty() || bot.level().dimension() == Level.END) {
            return "";
        }
        List<AiMemory.Place> empty = frames.stream().filter(frame -> frame.what.equals(EMPTY)).toList();
        int x = (int) Math.round(frames.stream().mapToInt(frame -> frame.x).average().orElse(0.0));
        int z = (int) Math.round(frames.stream().mapToInt(frame -> frame.z).average().orElse(0.0));
        BlockPos middle = new BlockPos(x, frames.get(0).y, z);
        StringBuilder out = new StringBuilder("at " + x + " " + middle.getY() + " " + z + ", ");
        if (frames.size() < ALL) {
            out.append("only ").append(frames.size()).append(" of its ").append(ALL)
                .append(" frames seen so far (walk round it to see the rest), ");
        }
        if (empty.isEmpty()) {
            return out.append(frames.size() < ALL ? "all of those have an eye" : "every frame has its eye: it is open, enter_portal goes through")
                .toString();
        }
        int eyes = Kit.count(bot, stack -> stack.is(Items.ENDER_EYE));
        int pearls = Kit.count(bot, stack -> stack.is(Items.ENDER_PEARL));
        int powder = Kit.count(bot, stack -> stack.is(Items.BLAZE_POWDER)) + 2 * Kit.count(bot, stack -> stack.is(Items.BLAZE_ROD));
        int lacking = Math.max(0, empty.size() - eyes);
        out.append(frames.size() - empty.size()).append(" have an eye, ").append(empty.size()).append(" are still empty: ")
            .append(empty.stream().map(frame -> frame.x + " " + frame.y + " " + frame.z).collect(Collectors.joining(", ")))
            .append(". You carry ").append(eyes).append(" ender_eye");
        if (lacking == 0) {
            out.append(", enough for all of them");
        } else {
            out.append(", so you need ").append(lacking).append(" more: that takes ").append(Math.max(0, lacking - pearls))
                .append(" more ender_pearl (you have ").append(pearls).append(") and ").append(Math.max(0, lacking - powder))
                .append(" more blaze_powder (you have enough for ").append(powder).append(")");
        }
        AiMemory.Home home = this.memory.home();
        if (home == null || !home.bed() || !home.dimension().equals(frames.get(0).dimension)
            || !middle.closerToCenterThan(new Vec3(home.x(), home.y(), home.z()), CLOSE)) {
            out.append(". You have used no bed near it: do that before the last eye goes in, or dying in the End puts you far away");
        }
        return out.toString();
    }
}
