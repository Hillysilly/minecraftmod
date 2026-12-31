package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The actions code has for a fight, besides the orders: one arrow, one blow,
 * one dash for cover. Each is short and ends by itself, so that the
 * conditions around it are looked at again soon. None is about any one
 * monster: what to do against which is for the code to say.
 */
final class Moves {
    /** Their arguments, in the order they may be given without a name. */
    static final Map<String, List<String>> PARAMETERS = Map.ofEntries(
        Map.entry("shoot", List.of("target", "climb")), Map.entry("hit", List.of("target")),
        Map.entry("fight", List.of("target")), Map.entry("block", List.of("target", "seconds")),
        Map.entry("keep_away", List.of("target", "distance")), Map.entry("go_near", List.of("target", "distance")),
        Map.entry("circle", List.of("target", "distance")), Map.entry("take_cover", List.of("target")),
        Map.entry("leave_cloud", List.of()), Map.entry("eat", List.of("item")), Map.entry("wait", List.of("seconds")));

    /** The same for the orders of {@link Steps}. */
    static final Map<String, List<String>> PLACES = Map.ofEntries(
        Map.entry("goto", List.of("x", "y", "z")), Map.entry("follow", List.of("target", "distance")),
        Map.entry("mine_blocks", List.of("blocks", "count", "radius")), Map.entry("mine_pattern", List.of("pattern")),
        Map.entry("collect_items", List.of("radius", "back")), Map.entry("attack", List.of("targets")),
        Map.entry("retreat", List.of("distance")), Map.entry("place_block", List.of("block", "x", "y", "z")),
        Map.entry("use_item", List.of("item")), Map.entry("craft", List.of("item", "count")),
        Map.entry("smelt", List.of("item", "count")), Map.entry("open_container", List.of("x", "y", "z")),
        Map.entry("explore", List.of("find", "direction", "distance", "x", "z")), Map.entry("drop_items", List.of("item", "keep", "anyway")),
        Map.entry("trade", List.of("buy", "count")), Map.entry("librarian", List.of("books")),
        Map.entry("enchant", List.of("item")), Map.entry("anvil", List.of("item", "with")),
        Map.entry("brew", List.of("potion", "count")), Map.entry("farm", List.of("crop", "size")),
        Map.entry("breed", List.of("animal", "pairs")), Map.entry("barter", List.of("count", "until", "until_count")), Map.entry("sail", List.of("x", "z")),
        Map.entry("ride", List.of("x", "z")), Map.entry("dive", List.of("x", "y", "z")), Map.entry("equip", List.of("item")), Map.entry("say", List.of("text")), Map.entry("run_script", List.of("name")));

    private Moves() {
    }

    /** Moves that say how to fight, and so take the place of the body's own ideas about it. */
    static boolean combat(String name) {
        return PARAMETERS.containsKey(name) && !name.equals("wait");
    }

    /** Throws {@link BadStep} if it can't be done at all as things are. */
    static Task start(AiPlayer bot, Senses senses, String name, Map<String, @Nullable Object> args) {
        switch (name) {
            case "wait" -> {
                return new Wait(bot, (int) (20.0 * number(args, "seconds", 0.05, 0.05, 600.0)));
            }
            case "eat" -> {
                return eat(bot, args.get("item"));
            }
            case "leave_cloud" -> {
                if (!LeaveCloudTask.needed(bot)) {
                    throw new BadStep("it is in no cloud");
                }
                return new LeaveCloudTask(bot);
            }
            default -> {
            }
        }
        Object wanted = args.get("target");
        Entity target = wanted == null && name.equals("block") ? bot.threat()
            : senses.find(wanted, name.equals("shoot") ? 96.0 : 64.0);
        if (target == null && !name.equals("block")) {
            throw new BadStep("there is no " + CodeTask.show(wanted) + " within 64 blocks");
        }
        if (name.equals("shoot") && !bot.hasLineOfSight(target)) {
            // Better one it can hit from where it stands than a nearer one it has to climb for.
            target = senses.all(wanted, 96.0).stream().filter(bot::hasLineOfSight)
                .min(Comparator.comparingDouble(bot::distanceToSqr)).orElse(target);
        }
        boolean harms = name.equals("shoot") || name.equals("hit") || name.equals("fight");
        if (harms && target instanceof LivingEntity living && !bot.agent().mayFight(living)) {
            throw new BadStep("it may not fight " + target.getDisplayName().getString());
        }
        return switch (name) {
            case "shoot" -> new Shoot(bot, target, !Boolean.FALSE.equals(args.get("climb")));
            case "hit" -> new Hit(bot, target);
            case "fight" -> {
                if (!(target instanceof LivingEntity living)) {
                    throw new BadStep(Senses.kind(target) + " can only be shot");
                }
                yield AttackTask.against(bot, living);
            }
            case "block" -> new Block(bot, target, (int) (20.0 * number(args, "seconds", 1.0, 0.2, 10.0)));
            case "keep_away" -> new KeepAway(bot, senses, wanted, number(args, "distance", 12.0, 2.0, 48.0));
            case "go_near" -> new GoNear(bot, target, number(args, "distance", 3.0, 1.0, 48.0));
            case "circle" -> new Circle(bot, target, number(args, "distance", 10.0, 2.0, 48.0));
            case "take_cover" -> new TakeCover(bot, target);
            default -> throw new BadStep("there is no move called " + name);
        };
    }

    private static Task eat(AiPlayer bot, @Nullable Object item) {
        if (item != null) {
            ItemFilter food = new ItemFilter(CodeTask.show(item));
            if (Kit.find(bot, food) < 0) {
                throw new BadStep("it has no " + food);
            }
            return new UseItemTask(bot, food, null, null, null, null, null, 0, 1);
        }
        if (!bot.getFoodData().needsFood()) {
            throw new BadStep("it is not hungry, so there is nothing it can eat but a golden_apple");
        }
        return new EatTask(bot).ordered();
    }

    private static double number(Map<String, @Nullable Object> args, String key, double otherwise, double least,
                                 double most) {
        Object value = args.get(key);
        if (value == null) {
            return otherwise;
        }
        if (value instanceof Double number) {
            return Math.clamp(number, least, most);
        }
        throw new BadStep(key + " has to be a number, not " + CodeTask.show(value));
    }

    // ---- what they share ---------------------------------------------------------

    private abstract static class Move extends Task {
        final @Nullable Entity target;
        int ticks;
        private @Nullable PathFollower path;
        private BlockPos aimed = BlockPos.ZERO;

        Move(AiPlayer bot, @Nullable Entity target) {
            super(bot);
            this.target = target;
        }

        boolean gone() {
            return this.target == null || !this.target.isAlive() || this.target.isRemoved()
                || this.target.level() != this.bot.level();
        }

        String whom() {
            return this.target == null ? "whatever comes" : this.target.getDisplayName().getString();
        }

        /** A tick toward a goal that belongs to a place; a new way there whenever that place has moved. */
        PathFollower.Status walk(Goal goal, BlockPos place, boolean bold) {
            if (this.path == null) {
                this.path = new PathFollower(this.bot, goal, PathOptions.WALK_ONLY);
                if (bold) {
                    this.path.bold();
                }
                this.aimed = place;
            } else if (place.distSqr(this.aimed) > 4.0) {
                this.path.redirect(goal);
                this.aimed = place;
            }
            return this.path.tick();
        }

        void stand() {
            if (this.path != null) {
                this.path.halt();
                this.path = null;
            }
            this.bot.actions.setForward(0.0F);
            this.bot.actions.setStrafing(0.0F);
        }

        String problem() {
            return this.path == null ? "" : this.path.problem();
        }

        @Override
        public void stop() {
            this.stand();
            this.bot.actions.stopAll();
            super.stop();
        }
    }

    /** The ground at or under something in the air. */
    private static BlockPos under(AiPlayer bot, Entity entity, BlockPos at) {
        if (!Senses.flying(entity) && !(entity instanceof EnderDragon)) {
            return at;
        }
        // The dragon sits in the middle of its portal, on no ground of its own.
        return at.atY(Math.min(bot.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()),
            bot.getBlockY() + 4));
    }

    private static boolean standable(Terrain terrain, Footing footing, int x, int y, int z) {
        return terrain.at(x, y - 1, z).floor() && terrain.at(x, y, z).kind() == Terrain.Kind.OPEN
            && terrain.at(x, y + 1, z).kind() == Terrain.Kind.OPEN && !footing.atEdge(x, y, z, 1);
    }

    // ---- the moves -----------------------------------------------------------------

    private static final class Wait extends Move {
        private final int length;

        Wait(AiPlayer bot, int length) {
            super(bot, null);
            this.length = length;
        }

        @Override
        public Status tick() {
            return ++this.ticks >= this.length ? this.done("waited") : Status.RUNNING;
        }

        @Override
        public String describe() {
            return "waiting";
        }
    }

    /** One arrow, drawn all the way. */
    private static final class Shoot extends Move {
        private static final int DRAWN = 22;
        private static final int LIMIT = 70;
        private static final double RANGE = 64.0;
        /** For what doesn't move. */
        private static final double FAR = 92.0;

        private @Nullable UseItemTask climb;
        private boolean drawing;
        private int unseen;

        Shoot(AiPlayer bot, Entity target, boolean climbs) {
            super(bot, target);
            if (Kit.find(bot, stack -> stack.is(Items.BOW)) < 0) {
                throw new BadStep("it has no bow");
            }
            if (MobFight.arrows(bot) == 0) {
                throw new BadStep("it has no arrows");
            }
            boolean close = bot.distanceTo(target) < UseItemTask.blast(target);
            if (close || !bot.hasLineOfSight(target)) {
                if (Senses.flying(target) || !climbs) {
                    throw new BadStep(close ? "it would be caught in the blast of " + this.whom() + " from here"
                        : "it can't see " + this.whom() + " from here");
                }
                // For what stays put, it goes and finds (or builds) somewhere with a view.
                this.climb = new UseItemTask(bot, new ItemFilter("bow"), null, null, null,
                    Targets.parse("#" + target.getId()), null, 0, 1);
            } else if (bot.distanceTo(target) > (target instanceof LivingEntity ? RANGE : FAR)) {
                throw new BadStep(this.whom() + " is too far off for an arrow");
            }
        }

        @Override
        public Status tick() {
            if (this.climb != null) {
                Status status = this.climb.tick();
                return status == Status.RUNNING ? status : status == Status.DONE ? this.done(this.climb.result())
                    : this.failed(this.climb.result());
            }
            if (this.gone()) {
                return this.done("it is gone");
            }
            this.unseen = this.bot.hasLineOfSight(this.target) ? 0 : this.unseen + 1;
            if (this.unseen > 8 || ++this.ticks > LIMIT) {
                return this.failed("it had no clear shot");
            }
            if (!this.drawing) {
                this.bot.actions.stopAll();
                Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.BOW)));
            }
            UseItemTask.aimShot(this.bot, this.target, UseItemTask.BOW);
            if (!this.drawing) {
                this.drawing = true;
                this.bot.actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
            } else if (this.bot.getTicksUsingItem() >= DRAWN && this.bot.actions.facing(2.0F) && this.unseen == 0) {
                this.bot.actions.stop(ActionPack.Type.USE);
                this.drawing = false;
                return this.done("shot at " + this.whom());
            }
            return Status.RUNNING;
        }

        @Override
        public void stop() {
            if (this.climb != null) {
                this.climb.stop();
            }
            if (this.drawing) {
                DragonFight.holdSword(this.bot); // so that the arrow isn't let go of half drawn
                this.drawing = false;
            }
            super.stop();
        }

        @Override
        public String describe() {
            return "shooting at " + this.whom();
        }
    }

    /** Up to it, and one blow with all there is behind it. */
    private static final class Hit extends Move {
        private static final int LIMIT = 80;

        Hit(AiPlayer bot, Entity target) {
            super(bot, target);
        }

        @Override
        public Status tick() {
            if (this.gone()) {
                return this.done("it is gone");
            }
            if (++this.ticks > LIMIT) {
                return this.failed("it could not get to " + this.whom());
            }
            DragonFight.holdSword(this.bot);
            double reach = this.bot.entityInteractionRange();
            Vec3 eyes = this.bot.getEyePosition();
            Entity part = this.target;
            Entity best = this.target;
            if (this.target instanceof EnderDragon dragon) {
                // Anything in reach will do, but the head takes four times as much.
                best = dragon.head;
                part = Arrays.stream(dragon.getSubEntities()).map(Entity.class::cast)
                    .min(Comparator.comparingDouble(any -> any.getBoundingBox().distanceToSqr(eyes))).orElseThrow();
                if (best.getBoundingBox().distanceToSqr(eyes) <= reach * reach) {
                    part = best;
                }
            }
            boolean near = part.getBoundingBox().distanceToSqr(eyes) <= reach * reach;
            if (near && this.bot.getAttackStrengthScale(0.5F) >= 0.95F
                && (part != this.target || this.bot.hasLineOfSight(this.target))) {
                this.bot.actions.lookAt(part.getBoundingBox().getCenter());
                this.bot.actions.hit(part);
                return this.done("hit " + this.whom());
            }
            if (near && part == best) {
                this.stand();
                this.bot.actions.turnTo(part.getBoundingBox().getCenter(), ActionPack.Turn.QUICK);
                return Status.RUNNING;
            }
            BlockPos place = under(this.bot, this.target, best.blockPosition());
            if (best.getY() > place.getY() + 6.0) {
                return this.failed(this.whom() + " is up in the air");
            }
            return switch (this.walk(Goal.near(place, 1.0), place, true)) {
                case MOVING -> Status.RUNNING;
                case FAILED -> this.failed("it can't get to " + this.whom() + ": " + this.problem());
                case ARRIVED -> {
                    // The block below it is as far as a path goes. The rest is a step, or a hop.
                    Vec3 to = best.getBoundingBox().getCenter().subtract(this.bot.position());
                    this.bot.actions.turnTo(best.getBoundingBox().getCenter(), ActionPack.Turn.QUICK);
                    this.bot.actions.walk(to.x, to.z, false);
                    if (to.horizontalDistance() < 1.5 && this.bot.onGround()) {
                        this.bot.actions.start(ActionPack.Type.JUMP, ActionPack.Action.once());
                    }
                    yield Status.RUNNING;
                }
            };
        }

        @Override
        public String describe() {
            return "hitting " + this.whom();
        }
    }

    /** Behind the shield for a moment, facing what is coming. */
    private static final class Block extends Move {
        private final int length;

        Block(AiPlayer bot, @Nullable Entity target, int length) {
            super(bot, target);
            this.length = length;
            if (!bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
                Kit.readyForFight(bot);
            }
            if (!bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
                throw new BadStep("it has no shield");
            }
        }

        @Override
        public Status tick() {
            if (++this.ticks > this.length) {
                return this.done("blocked");
            }
            if (this.bot.getCooldowns().isOnCooldown(this.bot.getOffhandItem())) {
                return this.failed("the shield was knocked aside");
            }
            this.stand();
            DragonFight.holdSword(this.bot); // a bow in hand would be drawn instead
            Entity shot = Senses.incoming(this.bot);
            Entity at = shot != null ? shot : this.gone() ? null : this.target;
            if (at != null) {
                this.bot.actions.turnTo(at.getBoundingBox().getCenter(), ActionPack.Turn.QUICK);
            }
            if (!this.bot.actions.isRunning(ActionPack.Type.USE)) {
                this.bot.actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
            }
            return Status.RUNNING;
        }

        @Override
        public String describe() {
            return "holding up the shield to " + this.whom();
        }
    }

    /** Off from all of a kind, until they are far enough. */
    private static final class KeepAway extends Move {
        private static final int LIMIT = 200;

        private final Senses senses;
        private final @Nullable Object wanted;
        private final double distance;

        KeepAway(AiPlayer bot, Senses senses, @Nullable Object wanted, double distance) {
            super(bot, null);
            this.senses = senses;
            this.wanted = wanted;
            this.distance = distance;
        }

        @Override
        public Status tick() {
            List<Vec3> from = this.senses.all(this.wanted, this.distance + 4.0).stream().map(Entity::position)
                .filter(at -> at.distanceTo(this.bot.position()) < this.distance + 4.0).toList();
            Vec3 here = this.bot.position();
            Vec3 nearest = from.stream().min(Comparator.comparingDouble(here::distanceToSqr)).orElse(null);
            if (nearest == null || nearest.distanceTo(here) >= this.distance) {
                return this.done("far enough away");
            }
            if (++this.ticks > LIMIT) {
                return this.failed("it could not get away");
            }
            // A little further than asked, or it would be back in reach the next moment.
            return this.walk(Goal.away(from, this.distance + 1.5), BlockPos.containing(nearest), false)
                == PathFollower.Status.FAILED ? this.failed("it can't get away: " + this.problem()) : Status.RUNNING;
        }

        @Override
        public String describe() {
            return "keeping away from " + CodeTask.show(this.wanted);
        }
    }

    private static final class GoNear extends Move {
        private static final int LIMIT = 400;

        private final double distance;

        GoNear(AiPlayer bot, Entity target, double distance) {
            super(bot, target);
            this.distance = distance;
        }

        @Override
        public Status tick() {
            if (this.gone()) {
                return this.failed("it is gone");
            }
            BlockPos place = under(this.bot, this.target, this.target.blockPosition());
            double off = Math.hypot(this.bot.getX() - this.target.getX(), this.bot.getZ() - this.target.getZ());
            if (off <= this.distance + 0.5 && Math.abs(this.bot.getY() - place.getY()) <= this.distance + 1.0) {
                return this.done("beside " + this.whom());
            }
            if (++this.ticks > LIMIT) {
                return this.failed("it could not catch up with " + this.whom());
            }
            return this.walk(Goal.near(place, Math.max(1.0, this.distance - 0.5)), place, true)
                == PathFollower.Status.FAILED ? this.failed("it can't get there: " + this.problem()) : Status.RUNNING;
        }

        @Override
        public String describe() {
            return "going up to " + this.whom();
        }
    }

    /** A stretch round something at this distance: harder to hit than standing still. */
    private static final class Circle extends Move {
        private static final int LENGTH = 40;
        private static final double STEP = Math.toRadians(50.0);

        private final double distance;
        private final BlockPos to;

        Circle(AiPlayer bot, Entity target, double distance) {
            super(bot, target);
            this.distance = distance;
            Terrain terrain = new Terrain(bot);
            Footing footing = new Footing(terrain);
            double x = bot.getX() - target.getX();
            double z = bot.getZ() - target.getZ();
            // On round the way it is going already, and back if there is nowhere to go on to.
            double step = x * bot.getDeltaMovement().z - z * bot.getDeltaMovement().x < 0.0 ? -STEP : STEP;
            BlockPos there = spot(bot, target, terrain, footing, Math.atan2(z, x) + step, distance);
            if (there == null) {
                there = spot(bot, target, terrain, footing, Math.atan2(z, x) - step, distance);
            }
            if (there == null) {
                throw new BadStep("there is no room to circle " + this.whom() + " at " + (int) distance + " blocks");
            }
            this.to = there;
        }

        private static @Nullable BlockPos spot(AiPlayer bot, Entity target, Terrain terrain, Footing footing,
                                               double angle, double distance) {
            int x = Mth.floor(target.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(target.getZ() + Math.sin(angle) * distance);
            for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
                if (standable(terrain, footing, x, bot.getBlockY() + dy, z)) {
                    return new BlockPos(x, bot.getBlockY() + dy, z);
                }
            }
            return null;
        }

        @Override
        public Status tick() {
            if (this.gone()) {
                return this.done("it is gone");
            }
            if (++this.ticks > LENGTH) {
                return this.done("circled");
            }
            return switch (this.walk(Goal.near(this.to, 1.0), this.to, false)) {
                case MOVING -> Status.RUNNING;
                case ARRIVED -> this.done("circled");
                case FAILED -> this.failed("it can't get round: " + this.problem());
            };
        }

        @Override
        public String describe() {
            return "circling " + this.whom() + " at " + (int) this.distance + " blocks";
        }
    }

    /** Behind something it can't see through. */
    private static final class TakeCover extends Move {
        private static final int LIMIT = 160;
        private static final int RANGE = 12;
        private static final int MOST_LOOKS = 400;

        private @Nullable BlockPos spot;
        private int searchAt;

        TakeCover(AiPlayer bot, Entity target) {
            super(bot, target);
        }

        private boolean hides(BlockPos at) {
            for (double height : new double[] {0.4, 1.6}) {
                if (this.bot.level().clip(new ClipContext(this.target.getEyePosition(), new Vec3(at.getX() + 0.5,
                        at.getY() + height, at.getZ() + 0.5), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                        this.bot)).getType() == HitResult.Type.MISS) {
                    return false;
                }
            }
            return true;
        }

        private @Nullable BlockPos search() {
            Terrain terrain = new Terrain(this.bot);
            Footing footing = new Footing(terrain);
            BlockPos feet = PathFollower.feet(this.bot);
            return BlockPos.betweenClosedStream(feet.offset(-RANGE, -4, -RANGE), feet.offset(RANGE, 4, RANGE))
                .map(BlockPos::immutable).sorted(Comparator.comparingDouble(at -> at.distSqr(feet)))
                .filter(at -> standable(terrain, footing, at.getX(), at.getY(), at.getZ()))
                .limit(MOST_LOOKS).filter(this::hides).findFirst().orElse(null);
        }

        @Override
        public Status tick() {
            if (this.gone()) {
                return this.done("it is gone");
            }
            if (this.hides(PathFollower.feet(this.bot))) {
                return this.done("behind cover");
            }
            if (++this.ticks > LIMIT) {
                return this.failed("it could not get out of sight");
            }
            if (this.spot == null || this.ticks >= this.searchAt && !this.hides(this.spot)) {
                this.searchAt = this.ticks + 20;
                this.spot = this.search();
                if (this.spot == null) {
                    return this.failed("there is no cover within " + RANGE + " blocks");
                }
            }
            return this.walk(Goal.near(this.spot, 0.5), this.spot, false) == PathFollower.Status.FAILED
                ? this.failed("it can't get to cover: " + this.problem()) : Status.RUNNING;
        }

        @Override
        public String describe() {
            return "taking cover from " + this.whom();
        }
    }
}
