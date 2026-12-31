package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Risk;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks into the nearest portal and stands there until it is somewhere else.
 * Paths keep out of portals, or it would end up in one by accident, so going
 * through on purpose is an order of its own.
 */
public final class PortalTask extends Task {
    private static final int FAR = 48;
    /** Longest it takes from the doorstep: a Nether portal needs four seconds of standing in it. */
    private static final int LIMIT = 300;

    private static final int BLOCKS = 64;
    private static final int FOOD = 8;
    private static final int END_FOOD = 16;
    private static final int ARROWS = 32;

    private final boolean anyway;
    /** Where to look for the portal: about here, or if null about wherever it is by the time this order's turn comes. */
    private final @Nullable BlockPos where;

    private final List<BlockPos> portal = new ArrayList<>();
    /** These two from the first tick on: what is queued on the way to a portal is given long before it gets there. */
    private ServerLevel from;
    private @Nullable PathFollower path;
    private @Nullable BlockPos doorstep;
    private boolean there;
    private int ticks;

    public PortalTask(AiPlayer bot, boolean anyway) {
        this(bot, anyway, null);
    }

    /** @param where where it was told that the portal is, or null for round itself */
    PortalTask(AiPlayer bot, boolean anyway, @Nullable BlockPos where) {
        super(bot);
        this.anyway = anyway;
        this.where = where;
        this.from = bot.level();
    }

    private PathFollower look() {
        AiPlayer bot = this.bot;
        BlockPos here = this.where == null ? bot.blockPosition() : this.where;
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-FAR, -24, -FAR), here.offset(FAR, 24, FAR))) {
            if (isPortal(pos) && !isPortal(pos.below())) {
                this.portal.add(pos.immutable());
            }
        }
        BlockPos nearest = this.portal.stream()
            .min((a, b) -> Double.compare(a.distSqr(here), b.distSqr(here))).orElse(here);
        // Only the one it belongs to, or the way to it could lead past to another.
        this.portal.removeIf(pos -> pos.distSqr(nearest) > 16.0);
        Goal near = Goal.near(nearest, 1.0);
        return new PathFollower(bot, new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                for (BlockPos pos : PortalTask.this.portal) {
                    int up = y - pos.getY();
                    if (Math.abs(x - pos.getX()) + Math.abs(z - pos.getZ()) == 1 && up >= -1 && up <= 1
                        && !isPortal(new BlockPos(x, y, z)) && (up >= 0 || this.canJump(x, y, z))) {
                        return true;
                    }
                }
                return false;
            }

            private boolean canJump(int x, int y, int z) {
                BlockPos over = new BlockPos(x, y + 2, z);
                return bot.level().getBlockState(over).getCollisionShape(bot.level(), over).isEmpty();
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return near.heuristic(x, y, z);
            }
        }, PathOptions.ANYTHING);
    }

    /** What most often kills in the Nether is going in without these. */
    private List<String> missing() {
        List<String> missing = new ArrayList<>();
        if (!PiglinAi.isWearingSafeArmor(this.bot)
                && Kit.count(this.bot, stack -> stack.is(ItemTags.PIGLIN_SAFE_ARMOR)) == 0) {
            missing.add("it has no gold armour, so every piglin attacks (one piece is enough: 5 gold ingots make a helmet)");
        }
        int blocks = Kit.throwaways(this.bot);
        if (blocks < BLOCKS) {
            missing.add("only " + blocks + " cheap blocks to build with (" + BLOCKS + " is safe)");
        }
        int food = Kit.count(this.bot, stack -> stack.has(DataComponents.FOOD));
        if (food < FOOD) {
            missing.add("only " + food + " food (" + FOOD + " is safe)");
        }
        String unfit = Risk.against(this.bot, Risk.Place.NETHER);
        if (unfit != null) {
            missing.add(unfit);
        }
        return missing;
    }

    /** The End has no food, wood or iron, and no way out: what it takes has to be on it. */
    private List<String> missingForTheEnd() {
        List<String> missing = new ArrayList<>();
        if (!Kit.canHarvest(this.bot, Blocks.STONE.defaultBlockState())) {
            missing.add("no pickaxe (the platform there can lie inside the rock)");
        }
        int blocks = Kit.throwaways(this.bot);
        if (blocks < BLOCKS) {
            missing.add("only " + blocks + " cheap blocks to build with (" + BLOCKS + " is safe)");
        }
        int food = Risk.meals(this.bot);
        if (food < END_FOOD) {
            missing.add("only " + food + " food (" + END_FOOD + " cooked is safe)");
        }
        if (Kit.find(this.bot, stack -> stack.is(ItemTags.AXES)) < 0) {
            missing.add("no axe (one blow of it does nearly twice what a sword does, and the dragon perches only for moments)");
        }
        int arrows = Kit.count(this.bot, stack -> stack.is(ItemTags.ARROWS));
        if (Kit.find(this.bot, stack -> stack.is(Items.BOW)) < 0 || arrows < ARROWS) {
            missing.add("no bow with " + ARROWS + " arrows (for the crystals on the towers; not needed once those are gone)");
        }
        if (Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS) || stack.is(Items.WATER_BUCKET)) < 0) {
            missing.add("no boat or water bucket (to land in by reflex when the dragon knocks it off a tower)");
        }
        String unfit = Risk.against(this.bot, Risk.Place.END);
        if (unfit != null) {
            missing.add(unfit);
        }
        if (this.bot.getRespawnConfig() == null
            || !this.bot.getRespawnConfig().respawnData().pos().closerThan(this.bot.blockPosition(), 64.0)) {
            missing.add("no bed of yours near this portal to come back to (place_block a bed, out of the way of the lava)");
        }
        return missing;
    }

    /** Whether going there means going through: a portal is no place to stand. */
    static boolean leadsInto(AiPlayer bot, BlockPos to) {
        for (int up = -1; up <= 1; up++) {
            BlockState state = bot.level().isLoaded(to) ? bot.level().getBlockState(to.above(up))
                : Blocks.AIR.defaultBlockState();
            if (state.is(Blocks.END_PORTAL) || up == 0 && state.is(Blocks.NETHER_PORTAL)) {
                return true;
            }
        }
        return false;
    }

    private boolean isPortal(BlockPos pos) {
        return this.from.isLoaded(pos) && (this.from.getBlockState(pos).is(Blocks.NETHER_PORTAL)
            || this.from.getBlockState(pos).is(Blocks.END_PORTAL));
    }

    @Override
    public Status tick() {
        if (this.path == null) {
            this.from = this.bot.level();
            this.path = this.look();
        }
        if (this.bot.level() != this.from) {
            this.bot.actions.stopAll();
            if (this.bot.level().dimension() == Level.NETHER || this.from.dimension() == Level.NETHER) {
                // The way back, which is no use guessing at later.
                BlockPos here = this.bot.blockPosition();
                String place = this.bot.level().dimension().identifier().getPath();
                this.bot.agent().memory().note("portal " + place + " " + here.getX() + " " + here.getZ(),
                    "a lit portal at " + here.toShortString() + " in " + place + "; it leads to "
                        + this.from.dimension().identifier().getPath()
                        + (this.portal.isEmpty() ? "" : ", where its other end is at "
                        + this.portal.iterator().next().toShortString()));
            }
            return this.done("it is in " + this.bot.level().dimension().identifier().getPath() + " now, at "
                + this.bot.blockPosition().toShortString());
        }
        if (this.portal.isEmpty()) {
            return this.failed("there is no lit portal within " + FAR + " blocks");
        }
        if (!this.anyway && !this.there && this.from.dimension() == Level.OVERWORLD
                && this.from.getBlockState(this.portal.getFirst()).is(Blocks.NETHER_PORTAL)) {
            List<String> missing = this.missing();
            if (!missing.isEmpty()) {
                return this.failed("not going to the Nether yet: " + String.join(", ", missing)
                    + ". Those who went in like that mostly died within minutes, so get it first. "
                    + "Only if it can't be had anywhere, ask the strategist about going \"anyway\"");
            }
        }
        if (!this.anyway && !this.there && this.from.dimension() == Level.OVERWORLD
                && this.from.getBlockState(this.portal.getFirst()).is(Blocks.END_PORTAL)) {
            List<String> missing = this.missingForTheEnd();
            if (!missing.isEmpty()) {
                return this.failed("not going to the End yet: " + String.join("; ", missing)
                    + ". There is nothing to be had in there, and most who went without died of it. Get what can be got within "
                    + "reason; anyway true goes all the same");
            }
        }
        if (!this.anyway && !this.there && this.from.dimension() == Level.NETHER) {
            String cooking = Risk.meals(this.bot) < 6 ? this.bot.agent().furnaces().mealCooking(this.bot) : null;
            if (cooking != null) {
                return this.failed("not going yet: it carries little to eat and its food is still cooking: " + cooking
                    + ". It stops cooking when it leaves. Wait for it close by, or go with anyway true");
            }
            String night = Risk.nightOutside(this.bot);
            if (night != null) {
                return this.failed("not going out yet: " + night + ". Monsters are about, by water drowned with tridents. Eat and heal "
                    + "in here first (shelter), or wait for the morning; if it can't wait, anyway true goes all the same");
            }
        }
        if (isPortal(this.bot.blockPosition()) || this.there) {
            this.there = true;
            return this.stepIn();
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> this.failed("it can't get to the portal: " + this.path.problem());
            case ARRIVED -> {
                this.there = true;
                yield Status.RUNNING;
            }
        };
    }

    private boolean isOpen(BlockPos pos) {
        BlockPos above = pos.above();
        return isPortal(above) || this.from.getBlockState(above).getCollisionShape(this.from, above).isEmpty();
    }

    private Status stepIn() {
        if (++this.ticks > LIMIT) {
            return this.failed("nothing happened in the portal");
        }
        ActionPack actions = this.bot.actions;
        if (this.bot.isOnPortalCooldown()) {
            return this.stepOut();
        }
        if (isPortal(this.bot.blockPosition()) && this.bot.portalProcess != null) {
            actions.stopAll();
            return Status.RUNNING;
        }
        // Not one with something on top: that may be the very block it stands on.
        List<BlockPos> uncovered = this.portal.stream().filter(this::isOpen).toList();
        List<BlockPos> ways = uncovered.isEmpty() ? this.portal : uncovered;
        BlockPos in = ways.getFirst();
        for (BlockPos pos : ways) {
            if (pos.distToCenterSqr(this.bot.position()) < in.distToCenterSqr(this.bot.position())) {
                in = pos;
            }
        }
        actions.lookAt(Vec3.atCenterOf(in));
        actions.setForward(1.0F);
        BlockPos ahead = this.bot.blockPosition().relative(Direction.getApproximateNearest(
            in.getX() + 0.5 - this.bot.getX(), 0.0, in.getZ() + 0.5 - this.bot.getZ()));
        boolean step = !this.from.getBlockState(ahead).getCollisionShape(this.from, ahead).isEmpty();
        if (this.bot.onGround() && (step || this.bot.getY() < in.getY() - 0.5)) {
            actions.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
        return Status.RUNNING;
    }

    /** Just come through: a portal takes nobody back who hasn't been out of it for a moment. */
    private Status stepOut() {
        ActionPack actions = this.bot.actions;
        if (this.doorstep == null && isPortal(this.bot.blockPosition())) {
            this.doorstep = this.beside(this.bot.blockPosition());
        }
        if (this.doorstep == null || this.doorstep.distToCenterSqr(this.bot.getX(), this.doorstep.getY() + 0.5, this.bot.getZ()) < 0.04) {
            actions.stopAll();
            return Status.RUNNING;
        }
        actions.lookAt(Vec3.atCenterOf(this.doorstep).add(0.0, 1.0, 0.0));
        actions.setForward(1.0F);
        return Status.RUNNING;
    }

    /** Somewhere to stand next to the portal, level with it or one down. */
    private @Nullable BlockPos beside(BlockPos in) {
        for (int down = 0; down <= 1; down++) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos out = in.relative(side).below(down);
                BlockPos floor = out.below();
                if (this.isFree(in.relative(side).above()) && this.isFree(in.relative(side)) && this.isFree(out)
                    && this.from.getBlockState(floor).isFaceSturdy(this.from, floor, Direction.UP)) {
                    return out;
                }
            }
        }
        return null;
    }

    private boolean isFree(BlockPos pos) {
        return !isPortal(pos) && this.from.getFluidState(pos).isEmpty()
            && this.from.getBlockState(pos).getCollisionShape(this.from, pos).isEmpty();
    }

    @Override
    public void resume() {
        this.doorstep = null;
        this.there = false;
        this.ticks = 0;
        if (this.path != null) {
            this.path.replan();
        }
    }

    @Override
    public String describe() {
        return "going through the portal";
    }
}
