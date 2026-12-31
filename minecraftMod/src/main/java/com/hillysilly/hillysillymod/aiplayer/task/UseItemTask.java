package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.tags.ItemTags;
import net.minecraft.tags.BlockTags;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.world.level.levelgen.Heightmap;

import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;


/**
 * A right click with an item, wherever a player could make one: on a block,
 * into an empty space, on a creature, or at nothing in some direction. This
 * one order is how an AI player does everything that has no order of its own:
 * buckets, flint and steel, eyes of ender, beds, bows, doors, bartering.
 *
 * <p>So it knows nothing about any of those in particular. It walks to where
 * the click can be made, makes it, watches for a moment, and says what
 * changed: the block, the item in hand, where something thrown went, or what
 * the game would have written on the screen. Making sense of that is Claude's
 * part.
 */
public final class UseItemTask extends Task {
    /** How far from its eyes it will stand to click on something, if it can't get to within {@link #CLOSE}. */
    static final Flight BOW = new Flight(3.0, 0.05, 22);
    private static final double REACH = 3.8;
    private static final double CLOSE = 2.8;
    private static final double SHOOTING = 40.0;
    /** Ticks it looks on after a click. */
    private static final int WATCH = 8;
    /** Ticks it follows something thrown for. */
    private static final int FOLLOW = 100;
    /** An eye of ender is up for 80 ticks before it drops or breaks. */
    private static final int EYE_FLIES = 110;
    /** Ticks it may spend getting it back. */
    private static final int FETCH = 400;
    private static final int TRIES = 10;
    private static final int CENTRING = 20;
    private static final int SEARCH = 32;
    /** How many blocks of a kind it tries to get to. */
    private static final int CANDIDATES = 12;
    private static final int LONGEST = 1200;
    /** Shots at one target without effect before it tries another. */
    private static final int MOST_WASTED = 6;

    /** One way to make the click: a point on a side of a block. {@code face} is null when any side will do. */
    private record Aim(BlockPos block, @Nullable Direction face, Vec3 point, boolean fluid) {
    }

    /** What an item does when let go of: how fast it flies, how it falls, and how long to draw it. */
    record Flight(double speed, double gravity, int draw) {
    }

    private enum Stage {
        APPROACH, USE, HOLD, WATCH, FETCH
    }

    private final @Nullable ItemFilter item;
    /** Given, or the one of {@link #kind} it has settled on. */
    private @Nullable BlockPos pos;
    private final @Nullable BlockFilter kind;
    private @Nullable Deque<BlockPos> others;
    private final @Nullable Direction face;
    private final @Nullable Targets wanted;
    private final @Nullable Vec3 direction;
    private final int hold;
    private final int times;

    private Stage stage = Stage.APPROACH;
    private @Nullable PathFollower path;
    private @Nullable Entity target;
    private BlockPos aimed = BlockPos.ZERO;
    private double reach = CLOSE;
    private int ticks;
    private int tries;
    private int used;

    // What there was before the click, to tell what came of it.
    private @Nullable BlockState blockBefore;
    private ItemStack heldBefore = ItemStack.EMPTY;
    private float healthBefore;
    private int newestEntity;
    private @Nullable Entity thrown;
    /** Picking an eye of ender up again. */
    private @Nullable CollectTask fetching;
    private Vec3 thrownFrom = Vec3.ZERO;
    private Vec3 thrownAt = Vec3.ZERO;
    private double thrownHighest;
    private boolean slept;
    private final List<String> seen = new ArrayList<>();
    /** Targets given up on, and why the last one was. */
    private final Set<Integer> given = new HashSet<>();
    private String problem = "";
    private int wasted;
    /** Whether it may dig its way to a block of the kind, there being none it can walk to. */
    private boolean digging;
    /** Whether it has tried building itself a place to shoot this target from. */
    private boolean perched;

    /**
     * @param item      what to use; null for whatever is in hand
     * @param pos       the block to use it on, or the empty space to use it into
     * @param kind      instead of that: the nearest block of a kind
     * @param face      which side of that block; null for any
     * @param wanted    a creature (or any other entity) to use it on, or shoot at
     * @param direction where to look, if there is nothing to use it on
     * @param hold      ticks to hold the button; 0 lets the item decide
     */
    public UseItemTask(AiPlayer bot, @Nullable ItemFilter item, @Nullable BlockPos pos, @Nullable BlockFilter kind,
                       @Nullable Direction face, @Nullable Targets wanted, @Nullable Vec3 direction, int hold,
                       int times) {
        super(bot);
        this.kind = kind;
        this.item = item;
        this.pos = pos;
        this.face = face;
        this.wanted = wanted;
        this.direction = direction;
        this.hold = hold;
        this.times = times;
    }

    @Override
    public Status tick() {
        this.ticks++;
        return switch (this.stage) {
            case APPROACH -> this.approach();
            case USE -> this.use();
            case HOLD -> this.hold();
            case WATCH -> this.watch();
            case FETCH -> this.fetch();
        };
    }

    private void go(Stage stage) {
        this.stage = stage;
        this.ticks = 0;
    }

    // ---- getting there -------------------------------------------------------

    private Status approach() {
        if (this.item != null && !this.item.test(this.bot.getMainHandItem())
            && Kit.find(this.bot, this.item) < 0) {
            Item full = this.alreadyFull();
            if (full != null) {
                return this.done("it has a " + ItemFilter.id(full) + " already");
            }
            return this.used > 0 ? this.finish("it has no " + this.item + " left")
                : this.failed("it has no " + this.item);
        }
        if (this.wanted != null && !this.findTarget()) {
            return this.used > 0 ? this.finish("no " + this.wanted.name() + " left"
                    + (this.problem.isEmpty() ? "" : " that it can reach; " + this.problem))
                : this.failed(this.problem.isEmpty() ? "there is no " + this.wanted.name() + " within 64 blocks"
                    : this.problem);
        }
        if (this.kind != null && !this.settle()) {
            if (this.used == 0 && !this.digging) {
                this.digging = true;
                this.others = null;
                return Status.RUNNING;
            }
            return this.used > 0 ? this.finish("no more " + this.kind + " it can get to")
                : this.failed("there is no " + this.kind + " it can get to within " + SEARCH
                    + " blocks (of water and lava, only source blocks will do, not flowing)");

        }
        if (this.pos == null && this.target == null) {
            this.go(Stage.USE);
            return Status.RUNNING;
        }
        if (this.target != null && this.path != null
            && this.target.blockPosition().distSqr(this.aimed) > (this.flight() == null ? 2.0 : 64.0)) {
            this.path = null;
        }
        if (this.path == null) {
            this.path = new PathFollower(this.bot, this.pos != null ? this.clickable() : this.near(),
                this.digging ? PathOptions.ANYTHING : PathOptions.WALK_ONLY);
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> {
                if (this.pos != null && this.reach < REACH) {
                    this.reach = REACH; // not from close up, so from as far as its arm goes
                    this.path = null;
                    yield Status.RUNNING;
                }
                if (this.kind != null) {
                    this.pos = null;
                    yield Status.RUNNING;
                }
                if (this.pos != null && !this.perched) {
                    this.perched = true;
                    this.path = new PathFollower(this.bot, this.clickable(), PathOptions.CLIMB);
                    yield Status.RUNNING;
                }

                if (this.target != null && this.flight() != null && !this.perched) {
                    // Nowhere to stand with a view of it, so make somewhere.
                    this.perched = true;
                    BlockPos perch = this.perch();
                    if (perch != null) {
                        this.path = new PathFollower(this.bot, Goal.near(perch, 0.5), PathOptions.ANYTHING);
                        yield Status.RUNNING;
                    }
                }
                if (this.target != null) {
                    // Not this one, then; there may be others.
                    this.given.add(this.target.getId());
                    this.problem = "it can't get to where it could reach " + this.given.size() + " of them: "
                        + this.path.problem();
                    this.target = null;
                    this.path = null;
                    yield Status.RUNNING;
                }
                yield this.failed("it can't get to where it could: " + this.path.problem()
                    + ". Going there first with goto (which may dig) could help");
            }
            case ARRIVED -> {
                this.go(Stage.USE);
                yield Status.RUNNING;
            }
        };
    }

    /** What it was sent to fill a bucket with, if it carries a bucket of that. */
    private @Nullable Item alreadyFull() {
        if (this.used > 0 || this.kind == null || !this.item.items().contains(Items.BUCKET)) {
            return null;
        }
        Item full = this.kind.matches(Blocks.LAVA.defaultBlockState()) ? Items.LAVA_BUCKET
            : this.kind.matches(Blocks.WATER.defaultBlockState()) ? Items.WATER_BUCKET : null;
        return full != null && Kit.find(this.bot, stack -> stack.is(full)) >= 0 ? full : null;
    }

    /** Makes sure there is a block of the kind to go for: the nearest, then the next one if that can't be got to. */
    private boolean settle() {
        ServerLevel level = this.bot.level();
        if (this.pos != null && this.kind.matches(level.getBlockState(this.pos))) {
            return true;
        }
        if (this.others == null || this.pos != null) {
            this.others = new ArrayDeque<>(this.bot.agent().sight().find(this.bot, this.kind, SEARCH, SEARCH / 2, 64).stream()
                .filter(at -> !(level.getBlockState(at).getBlock() instanceof LiquidBlock)
                    || level.getBlockState(at.above()).isAir())
                .limit(CANDIDATES).toList());
        }
        this.pos = this.others.poll();
        this.reach = CLOSE;
        this.path = null;
        return this.pos != null;
    }

    private boolean findTarget() {
        if (this.target != null && this.target.isAlive() && this.target.level() == this.bot.level()) {
            return true;
        }
        this.path = null;
        this.perched = false;
        this.wasted = 0;
        this.target = null;
        for (Entity entity : this.bot.level().getEntities(this.bot, this.bot.getBoundingBox().inflate(64.0),
                entity -> this.wanted.matchesAny(this.bot, entity) && !this.given.contains(entity.getId()))) {
            if (this.target == null || this.bot.distanceToSqr(entity) < this.bot.distanceToSqr(this.target)) {
                this.target = entity;
            }
        }
        return this.target != null;
    }

    /** Anywhere one of the ways to click it can be made from. */
    private Goal clickable() {
        List<Aim> aims = this.aims();
        ServerLevel level = this.bot.level();
        BlockPos at = this.pos;
        Goal near = Goal.near(at, REACH);
        double reach = this.reach;
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                if (near.heuristic(x, y, z) > 3.0 * TICKS_PER_BLOCK
                    || x == at.getX() && z == at.getZ() && (y == at.getY() || y + 1 == at.getY())) {
                    return false;
                }
                Vec3 eyes = new Vec3(x + 0.5, y + 1.62, z + 0.5);
                return aims.stream().anyMatch(aim -> see(level, eyes, aim, reach) != null);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return near.heuristic(x, y, z);
            }
        };
    }

    /** Within arm's reach of the target; or, to shoot at it, anywhere in range with a clear view. */
    private Goal near() {
        this.aimed = this.target.blockPosition();
        if (this.flight() == null) {
            return Goal.near(this.aimed, 2.0);
        }
        ServerLevel level = this.bot.level();
        Vec3 point = this.target.getBoundingBox().getCenter();
        Goal range = Goal.near(this.aimed, SHOOTING);
        double least = blast(this.target);
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return range.reached(x, y, z) && point.distanceToSqr(x + 0.5, y + 1.0, z + 0.5) >= least * least
                    && clear(level, new Vec3(x + 0.5, y + 1.62, z + 0.5), point);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return range.heuristic(x, y, z);
            }
        };
    }

    /** How far off to be when this is hit: a crystal goes up with twice the force of a creeper. */
    static double blast(Entity target) {
        return target instanceof EndCrystal ? 13.0 : 0.0;
    }

    /**
     * The least bother of the places it could pillar up from to where it sees
     * the target: a crystal is hidden from below by the very tower it is on.
     * Null if it hasn't the blocks, or nothing would help.
     */
    private @Nullable BlockPos perch() {
        ServerLevel level = this.bot.level();
        Vec3 point = this.target.getBoundingBox().getCenter();
        int blocks = Kit.throwaways(this.bot);
        // From the ground, and no higher than the target: what can't be seen from there is in a cage. Measured from where it stands, one
        // pillar stood on the last, and it climbed 72 blocks up into the sky.
        int base = CrystalTask.ground(this.bot);
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (int turn = 0; turn < 24; turn++) {
            double angle = turn * Math.PI / 12.0;
            for (int out = 14; out <= SHOOTING; out += 4) {
                int x = Mth.floor(point.x + Math.cos(angle) * out);
                int z = Mth.floor(point.z + Math.sin(angle) * out);
                if (!level.isLoaded(new BlockPos(x, 0, z))) {
                    continue;
                }
                if (level.dimension() == Level.END && Math.hypot(x, z) < 26.0) {
                    continue; // the dragon comes down to the middle, and would knock it off
                }
                BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
                double walk = Math.hypot(x - this.bot.getX(), z - this.bot.getZ());
                boolean here = walk < 2.0 && Math.abs(ground.getY() - this.bot.getY()) < 2.0; // up one already, a little more may do
                if (ground.getY() <= level.getMinY() || Math.abs(ground.getY() - base) > 12 && !here) {
                    continue;
                }
                walk += Math.abs(ground.getY() - this.bot.getY());
                for (int up = 0; up <= Math.min(blocks, 48) && ground.getY() + up <= Math.max(point.y + 1.0, ground.getY()); up++) {
                    double bother = walk + 4.0 * up;
                    if (bother >= least) {
                        break;
                    }
                    if (clear(level, new Vec3(x + 0.5, ground.getY() + up + 1.62, z + 0.5), point)) {
                        best = ground.above(up == 0 ? 0 : up + 1); // one more, to see it from anywhere up there
                        least = bother;
                    }
                }
            }
        }
        return best;
    }

    private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
            CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    // ---- aiming ----------------------------------------------------------------

    /** Every point a click could be aimed at. */
    private List<Aim> aims() {
        ServerLevel level = this.bot.level();
        BlockState state = level.getBlockState(this.pos);
        List<Aim> aims = new ArrayList<>();
        if (state.getFluidState().isSource() && state.canBeReplaced()) {
            aims.add(new Aim(this.pos, null, Vec3.atCenterOf(this.pos).add(0.0, 0.3, 0.0), true));
            return aims;
        }
        if (state.canBeReplaced()) {
            // An empty space: click the side of something next to it, so what comes of it lands there.
            for (Direction side : Direction.values()) {
                BlockPos beside = this.pos.relative(side);
                if ((this.face == null || this.face == side.getOpposite())
                    && !level.getBlockState(beside).canBeReplaced()) {
                    aims.add(aim(beside, side.getOpposite()));
                }
            }
            return aims;
        }
        if (this.face != null) {
            aims.add(aim(this.pos, this.face));
            return aims;
        }
        aims.add(new Aim(this.pos, null, Station.middle(level, this.pos), false));
        for (Direction side : Direction.values()) {
            Aim aim = aim(this.pos, side);
            aims.add(new Aim(aim.block, null, aim.point, false));
        }
        return aims;
    }

    private static Aim aim(BlockPos block, Direction face) {
        return new Aim(block, face, Vec3.atCenterOf(block).add(face.getStepX() * 0.49, face.getStepY() * 0.49,
            face.getStepZ() * 0.49), false);
    }

    /** Where a click aimed so lands, seen from here; null if something is in the way or it is too far. */
    private static @Nullable BlockHitResult see(ServerLevel level, Vec3 eyes, Aim aim, double reach) {
        if (eyes.distanceToSqr(aim.point) > reach * reach) {
            return null;
        }
        // A little past the point, so that it is hit rather than just touched.
        Vec3 to = aim.point.add(aim.point.subtract(eyes).normalize().scale(0.1));
        BlockHitResult hit = level.clip(new ClipContext(eyes, to, ClipContext.Block.OUTLINE,
            aim.fluid ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(aim.block)
            && (aim.face == null || aim.face == hit.getDirection()) ? hit : null;
    }

    private @Nullable Flight flight() {
        Item item = this.item == null ? this.bot.getMainHandItem().getItem()
            : this.item.items().getFirst();
        if (item instanceof BowItem) {
            return BOW;
        }
        if (item instanceof CrossbowItem) {
            return new Flight(3.15, 0.05, 28);
        }
        if (item instanceof TridentItem) {
            return new Flight(2.5, 0.05, 14);
        }
        return item instanceof SnowballItem || item instanceof EggItem || item instanceof EnderpearlItem
            ? new Flight(1.5, 0.03, 0) : null;
    }

    /** Looks where it has to so that something let go of now comes down on the target. */
    static void aimShot(AiPlayer bot, Entity target, Flight flight) {
        Vec3 eyes = bot.getEyePosition();
        Vec3 at = target.getBoundingBox().getCenter();
        Vec3 moving = target instanceof LivingEntity ? target.position().subtract(target.oldPosition())
            : Vec3.ZERO;
        at = at.add(moving.scale(eyes.distanceTo(at) / flight.speed));
        double flat = Math.hypot(at.x - eyes.x, at.z - eyes.z);
        double rise = at.y - eyes.y;
        double low = Math.toDegrees(Math.atan2(rise, flat));
        double high = Math.min(80.0, low + 45.0);
        for (int i = 0; i < 20; i++) {
            double middle = (low + high) / 2.0;
            if (heightAt(flight, middle, flat) < rise) {
                low = middle;
            } else {
                high = middle;
            }
        }
        float yaw = (float) (Mth.atan2(at.z - eyes.z, at.x - eyes.x) * Mth.RAD_TO_DEG) - 90.0F;
        if (flight.draw > 10) {
            bot.actions.turnTo(yaw, (float) -high, ActionPack.Turn.STEADY); // there is time while it draws
        } else {
            bot.actions.look(yaw, (float) -high);
        }
    }

    /** How high something shot at this angle is by the time it has gone this far. */
    private static double heightAt(Flight flight, double angle, double distance) {
        double vx = Math.cos(Math.toRadians(angle)) * flight.speed;
        double vy = Math.sin(Math.toRadians(angle)) * flight.speed;
        double x = 0.0;
        double y = -0.1;
        for (int tick = 0; tick < 200; tick++) {
            if (x + vx >= distance) {
                return y + vy * (distance - x) / vx;
            }
            x += vx;
            y += vy;
            vx *= 0.99;
            vy = vy * 0.99 - flight.gravity;
        }
        return y;
    }

    // ---- the click ---------------------------------------------------------------

    private Status use() {
        ActionPack actions = this.bot.actions;
        actions.stopAll();
        if (this.item != null && !this.item.test(this.bot.getMainHandItem())) {
            Kit.hold(this.bot, Kit.find(this.bot, this.item));
        }
        if (this.ticks < 3) {
            return Status.RUNNING; // stand still first
        }
        this.remember();
        ItemStack held = this.bot.getMainHandItem();
        Flight flight = this.target == null ? null : this.flight();
        boolean did;
        if (flight != null) {
            if (!clear(this.bot.level(), this.bot.getEyePosition(), this.target.getBoundingBox().getCenter())) {
                this.path = null;
                this.go(Stage.APPROACH);
                this.perched = false;
                if (++this.tries > TRIES / 3) {
                    this.tries = 0;
                    this.given.add(this.target.getId());
                    this.problem = "it can't get a clear shot at " + this.given.size() + " of them";
                    this.target = null;
                }
                return Status.RUNNING;

            }
            aimShot(this.bot, this.target, flight);
            if (flight.draw > 0) {
                if (this.bot.getProjectile(held).isEmpty() && !(held.getItem() instanceof TridentItem)) {
                    return this.used > 0 ? this.finish("it has no arrows left") : this.failed("it has no arrows");
                }
                actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
                this.go(Stage.HOLD);
                return Status.RUNNING;
            }
            did = actions.useHeld();
        } else if (this.target != null) {
            did = actions.clickEntity(this.target);
            if (!did && this.bot.distanceTo(this.target) > 3.0F) {
                this.path = null;
                this.go(Stage.APPROACH);
                return ++this.tries > 5 * TRIES ? this.failed("it can't catch it") : Status.RUNNING;
            }
        } else if (this.pos != null) {
            BlockHitResult hit = null;
            for (Aim aim : this.aims()) {
                hit = see(this.bot.level(), this.bot.getEyePosition(), aim, REACH + 0.7);
                if (hit != null) {
                    break;
                }
            }
            if (hit == null) {
                if (this.ticks < CENTRING && this.bot.edgeToCentre()) {
                    return Status.RUNNING; // it was from the middle of the block that this looked possible
                }
                this.path = null;
                this.go(Stage.APPROACH);
                if (this.kind != null && this.tries >= TRIES / 3) {
                    this.tries = 0;
                    this.pos = null; // the next one, then
                    return Status.RUNNING;
                }
                return ++this.tries > TRIES ? this.failed("something is in the way of it, or there is nothing beside "
                    + "that space to click on") : Status.RUNNING;
            }
            if (held.is(Items.ENDER_EYE)) {
                // On a full frame the click does nothing, and beside one it throws the eye away.
                BlockState frame = this.bot.level().getBlockState(this.pos);
                if (frame.is(Blocks.END_PORTAL_FRAME) && (frame.getValue(EndPortalFrameBlock.HAS_EYE)
                    || !hit.getBlockPos().equals(this.pos))) {
                    return this.failed((frame.getValue(EndPortalFrameBlock.HAS_EYE) ? "that frame has an eye already"
                        : "something is in front of that frame") + "; " + emptyFrames(this.bot.level(), this.pos));
                }
            }
            did = actions.click(hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        } else {
            if (this.direction != null) {
                actions.lookAt(this.bot.getEyePosition().add(this.direction));
            }
            did = actions.useHeld();
        }
        // An eye of ender counts as being used too, for no time at all; holding on would throw another.
        if (this.bot.isUsingItem() && this.heldBefore.getUseDuration(this.bot) > 0 || this.hold > 0) {

            // Eating, drinking, drawing, blocking: that takes holding the button.
            actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
            this.go(Stage.HOLD);
            return Status.RUNNING;
        }
        if (!did) {
            if (this.pos != null && BlockFilter.flowing(this.bot.level().getBlockState(this.pos))) {
                this.seen.add("that is only flowing: a bucket fills at a source block");
            }
            this.seen.add("nothing came of the click");
        }
        this.go(Stage.WATCH);
        return Status.RUNNING;
    }

    private Status hold() {
        Flight flight = this.target == null ? null : this.flight();
        if (flight != null && this.target.isAlive()) {
            aimShot(this.bot, this.target, flight);
        }
        boolean food = this.heldBefore.has(DataComponents.CONSUMABLE);
        int wanted = this.hold > 0 ? this.hold : flight != null ? flight.draw : food ? 200
            : this.heldBefore.getItem() instanceof BowItem ? 22 : 2;
        boolean over = this.ticks >= wanted || food && this.hold == 0 && this.ticks > 3 && !this.bot.isUsingItem();
        if (!over) {
            return Status.RUNNING;
        }
        this.bot.actions.stop(ActionPack.Type.USE);
        if (this.heldBefore.getItem() instanceof CrossbowItem) {
            this.bot.actions.useHeld(); // drawn; this lets it go
        }
        this.go(Stage.WATCH);
        return Status.RUNNING;
    }

    private void remember() {
        this.blockBefore = this.pos == null ? null : this.bot.level().getBlockState(this.pos);
        this.heldBefore = this.bot.getMainHandItem().copy();
        this.healthBefore = this.target instanceof LivingEntity living ? living.getHealth() : 0.0F;
        this.newestEntity = 0;
        for (Entity entity : this.around()) {
            this.newestEntity = Math.max(this.newestEntity, entity.getId());
        }
        this.newestEntity = Math.max(this.newestEntity, this.bot.getId());
        this.thrown = null;
        this.seen.clear();
        this.bot.takeNotice();
    }

    private List<Entity> around() {
        return this.bot.level().getEntities(this.bot, this.bot.getBoundingBox().inflate(8.0));
    }

    // ---- what came of it ---------------------------------------------------------

    private Status watch() {
        if (this.bot.isSleeping()) {
            if (!this.slept) {
                this.slept = true;
                this.seen.add("fell asleep");
            }
            return this.ticks > LONGEST ? this.finish("it is still in bed") : Status.RUNNING;
        }
        if (this.thrown == null) {
            for (Entity entity : this.around()) {
                if (entity.getId() > this.newestEntity && entity.tickCount < 20 && !(entity instanceof LivingEntity)
                    && !(entity instanceof ItemEntity) && !(entity instanceof ExperienceOrb)) {
                    this.thrown = entity;
                    this.thrownFrom = this.bot.position();
                    this.thrownHighest = entity.getY();
                }
            }
        }
        boolean flying = this.thrown != null && this.thrown.isAlive() && this.ticks < FOLLOW
            && this.thrown.getDeltaMovement().lengthSqr() > 0.001;
        if (this.thrown != null && this.thrown.isAlive()) {
            this.thrownAt = this.thrown.position();
            this.thrownHighest = Math.max(this.thrownHighest, this.thrownAt.y);
        }
        boolean eye = this.thrown instanceof EyeOfEnder;
        if (eye && this.thrown.isAlive() && this.ticks < EYE_FLIES) {
            return Status.RUNNING; // to see where it drops
        }
        if (flying && this.target == null || this.ticks < WATCH
            || flying && this.target.isAlive() && this.unhurt() && this.ticks < 3 * WATCH) {
            return Status.RUNNING;
        }
        this.used++;
        this.observe();
        if (eye) {
            this.go(Stage.FETCH);
            return Status.RUNNING;
        }
        if (this.slept) {
            this.seen.add("and is up again");
            BlockState bed = this.pos == null ? null : this.bot.level().getBlockState(this.pos);
            if (bed != null && bed.is(BlockTags.BEDS)) {
                this.bot.agent().places().add(this.bot, this.pos, bed);
                String kind = BuiltInRegistries.BLOCK.getKey(bed.getBlock()).getPath();
                if (Kit.count(this.bot, stack -> stack.is(ItemTags.BEDS)) == 0) {
                    this.seen.add("THE BED STILL STANDS HERE and you carry no other: mine_blocks " + kind
                        + " takes it along, unless this is where you want to come back");
                }
            }
        }
        boolean dead = this.target != null && !this.target.isAlive();
        if (dead) {
            this.seen.add("the " + this.targetName() + " is gone");
        }
        boolean one = this.target != null && this.target instanceof LivingEntity && this.flight() != null;
        if (this.used >= this.times || dead && one) {
            return this.finish("");
        }
        if (this.target != null && this.flight() != null && !dead && this.unhurt() && ++this.wasted >= MOST_WASTED) {
            this.given.add(this.target.getId());
            this.problem = MOST_WASTED + " shots at one did nothing";
            this.target = null;
        }
        this.go(this.wanted != null ? Stage.APPROACH : Stage.USE);
        return Status.RUNNING;
    }

    /** Four eyes out of five drop to the ground whole, and there are none to spare. */
    private Status fetch() {
        if (this.fetching == null) {
            this.fetching = new CollectTask(this.bot, 20.0, PathOptions.WALK_ONLY);
        }
        if (this.ticks < 5 || this.ticks < FETCH && this.fetching.tick() == Status.RUNNING) {
            return Status.RUNNING;
        }
        this.fetching.stop();
        this.fetching = null;
        this.bot.actions.stopAll();
        int left = this.bot.getInventory().countItem(Items.ENDER_EYE);
        this.seen.add(left + " eyes of ender left");
        return this.finish("");
    }

    private boolean unhurt() {
        return !(this.target instanceof LivingEntity living) || living.getHealth() >= this.healthBefore;
    }

    private void observe() {
        if (this.blockBefore != null) {
            BlockState now = this.bot.level().getBlockState(this.pos);
            if (now != this.blockBefore) {
                this.seen.add("the block at " + this.pos.toShortString() + " went from " + describe(this.blockBefore)
                    + " to " + describe(now));
                if (now.is(Blocks.END_PORTAL_FRAME)) {
                    this.seen.add(emptyFrames(this.bot.level(), this.pos));
                }
            }
        }
        ItemStack now = this.bot.getMainHandItem();
        if (!ItemStack.isSameItem(now, this.heldBefore)) {
            this.seen.add("it now holds " + (now.isEmpty() ? "nothing" : ItemFilter.id(now.getItem())));
        } else if (now.getCount() != this.heldBefore.getCount()) {
            this.seen.add("used " + (this.heldBefore.getCount() - now.getCount()) + ", " + now.getCount()
                + " left in hand");
        }
        if (this.pos != null && this.blockBefore != null && this.blockBefore.is(Blocks.END_PORTAL_FRAME)
            && !BlockPos.betweenClosedStream(this.pos.offset(-4, 0, -4), this.pos.offset(4, 0, 4))
                .filter(pos -> this.bot.level().getBlockState(pos).is(Blocks.END_PORTAL)).toList().isEmpty()) {
            this.seen.add("the End portal is open; the order enter_portal goes through it");
        }
        if (this.target instanceof LivingEntity living && living.isAlive()
            && living.getHealth() != this.healthBefore) {
            this.seen.add(String.format(Locale.ROOT, "the %s went from %.0f to %.0f health", this.targetName(),
                this.healthBefore, living.getHealth()));
        }
        if (this.thrown != null && this.target == null) {
            this.seen.add(this.flightOf(this.thrown));
        }
        String notice = this.bot.takeNotice();
        if (!notice.isEmpty()) {
            this.seen.add("the game says: " + notice);
        }
        if (this.bot.containerMenu != this.bot.inventoryMenu) {
            this.seen.add("that opened a " + this.bot.containerMenu.getClass().getSimpleName()
                + ", now closed again; open_container, craft and smelt use menus");

            this.bot.closeContainer();
        }
    }

    /** Where something thrown went, in numbers a course can be worked out from. */
    private String flightOf(Entity thrown) {
        String name = BuiltInRegistries.ENTITY_TYPE.getKey(thrown.getType()).getPath();
        Vec3 went = this.thrownAt.subtract(this.thrownFrom);
        double flat = went.horizontalDistance();
        if (flat < 1.0) {
            return "a " + name + " is there now, or went straight " + (went.y > 0 ? "up" : "down");
        }
        String bearing = "";
        if (thrown instanceof EyeOfEnder) {
            boolean under = flat < 11.0 && this.thrownAt.y < this.thrownFrom.y;
            bearing = "; " + (under ? this.bot.bearings().below(this.thrownFrom) : this.bot.bearings().add(this.thrownFrom, went));
        }
        return String.format(Locale.ROOT, "a %s flew from x=%.1f z=%.1f %.1f blocks in direction dx=%.4f dz=%.4f "
                + "(500 blocks that way is x=%.0f z=%.0f) and %s", name, this.thrownFrom.x, this.thrownFrom.z, flat,
            went.x / flat, went.z / flat, this.thrownFrom.x + 500.0 * went.x / flat,
            this.thrownFrom.z + 500.0 * went.z / flat,
            this.thrownAt.y < this.thrownHighest - 1.5 || went.y < 0.0
                ? String.format(Locale.ROOT, "came down, to y=%.0f", this.thrownAt.y)
                : String.format(Locale.ROOT, "was still up at y=%.0f", this.thrownAt.y)) + bearing;
    }

    /** Which frames of the end portal round here still lack an eye, in words. */
    private static String emptyFrames(ServerLevel level, BlockPos near) {
        List<String> empty = new ArrayList<>();
        int all = 0;
        for (BlockPos pos : BlockPos.betweenClosed(near.offset(-5, 0, -5), near.offset(5, 0, 5))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.END_PORTAL_FRAME)) {
                all++;
                if (!state.getValue(EndPortalFrameBlock.HAS_EYE)) {
                    empty.add(pos.getX() + " " + pos.getY() + " " + pos.getZ());
                }
            }
        }
        return empty.isEmpty() ? "all " + all + " frames have their eye"
            : empty.size() + " of the " + all + " frames still have none: " + String.join(", ", empty);
    }

    private static String describe(BlockState state) {
        StringBuilder out = new StringBuilder(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
        List<String> values = new ArrayList<>();
        state.getProperties().forEach(property -> values.add(property.getName() + "="
            + state.getValue(property).toString().toLowerCase(Locale.ROOT)));
        return values.isEmpty() ? out.toString() : out.append(values).toString();
    }

    private String targetName() {
        return this.target == null ? "" : BuiltInRegistries.ENTITY_TYPE.getKey(this.target.getType()).getPath();
    }

    private Status finish(String why) {
        String report = "used " + Objects.requireNonNullElse(this.item == null ? null : this.item.toString(),
            "what it holds") + (this.used == 1 ? " once" : " " + this.used + " times")
            + (this.seen.isEmpty() ? "; nothing changed that it can see" : ": " + String.join("; ", this.seen))
            + (why.isEmpty() ? "" : "; stopped because " + why);
        return this.seen.contains("nothing came of the click") && this.used == 1 ? this.failed(report)
            : this.done(report);
    }

    @Override
    public void stop() {
        if (this.bot.containerMenu != this.bot.inventoryMenu) {
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void pause() {
        if (this.bot.isSleeping()) {
            this.bot.stopSleeping();
        }
        this.stop();
    }

    @Override
    public void resume() {
        this.path = null;
        this.go(Stage.APPROACH);
    }

    @Override
    public String describe() {
        return "using " + (this.item == null ? "what it holds" : this.item)
            + (this.pos != null ? " at " + this.pos.toShortString()
            : this.wanted != null ? " on " + this.wanted.name() : "")
            + (this.times > 1 ? ", " + this.used + " of " + this.times : "")
            + (this.bot.isSleeping() ? " (asleep)" : "");
    }
}
