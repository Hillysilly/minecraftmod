package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What code can ask: the checks that go into {@code if} and {@code while}.
 * Each answers at once, and nothing here changes anything. What there is no
 * answer to (the health of a zombie that isn't there) is null, and a
 * comparison with that is false.
 */
final class Senses {
    private static final double FAR = 64.0;

    interface Answer {
        @Nullable Object of(Senses senses, List<@Nullable Object> args);
    }

    record Check(int least, int most, String usage, Answer answer) {
    }

    static final Map<String, Check> CHECKS = new HashMap<>();

    private static void check(String name, int least, int most, String usage, Answer answer) {
        CHECKS.put(name, new Check(least, most, usage, answer));
    }

    static {
        check("exists", 1, 2, "exists(target, radius)", (s, a) -> s.find(a.get(0), number(a, 1, FAR)) != null);
        check("count", 1, 2, "count(target, radius)", (s, a) -> (double) s.all(a.get(0), number(a, 1, FAR)).size());
        check("nearest", 1, 2, "nearest(target, radius)", (s, a) -> s.find(a.get(0), number(a, 1, FAR)));
        check("threat", 0, 0, "threat()", (s, a) -> s.bot.threat());
        check("attacker", 0, 0, "attacker()", (s, a) -> s.bot.attacker());
        check("distance", 1, 3, "distance(target) or distance(x, y, z)", (s, a) -> {
            if (a.size() == 3) {
                return s.bot.position().distanceTo(new Vec3(number(a, 0, 0.0) + 0.5, number(a, 1, 0.0),
                    number(a, 2, 0.0) + 0.5));
            }
            Entity entity = s.find(a.get(0), FAR);
            return entity == null ? null : (double) s.bot.distanceTo(entity);
        });
        check("health", 0, 1, "health() for your own, or health(target)", (s, a) ->
            s.who(a) instanceof LivingEntity living ? (double) living.getHealth() : null);
        check("max_health", 0, 1, "max_health() or max_health(target)", (s, a) ->
            s.who(a) instanceof LivingEntity living ? (double) living.getMaxHealth() : null);
        check("x", 0, 1, "x() or x(target)", (s, a) -> s.who(a) instanceof Entity e ? (double) e.getBlockX() : null);
        check("y", 0, 1, "y() or y(target)", (s, a) -> s.who(a) instanceof Entity e ? (double) e.getBlockY() : null);
        check("z", 0, 1, "z() or z(target)", (s, a) -> s.who(a) instanceof Entity e ? (double) e.getBlockZ() : null);
        check("name", 1, 1, "name(target)", (s, a) -> s.who(a) instanceof Entity e ? kind(e) : null);
        check("flying", 1, 1, "flying(target)", (s, a) -> s.who(a) instanceof Entity e ? flying(e) : null);
        check("landed", 1, 1, "landed(target)", (s, a) -> s.who(a) instanceof Entity e ? !flying(e) : null);
        check("can_see", 1, 1, "can_see(target)", (s, a) ->
            s.who(a) instanceof Entity e ? s.bot.hasLineOfSight(e) : null);
        check("aiming", 1, 1, "aiming(target)", (s, a) -> s.who(a) instanceof LivingEntity living
            ? living.isUsingItem() || living instanceof Ghast ghast && ghast.isCharging() : null);
        check("about_to_blow", 1, 1, "about_to_blow(target)", (s, a) ->
            s.who(a) instanceof Creeper creeper ? Danger.lit(creeper) : null);
        check("incoming", 0, 0, "incoming()", (s, a) -> incoming(s.bot));
        check("in_cloud", 0, 0, "in_cloud()", (s, a) -> LeaveCloudTask.needed(s.bot));
        check("on_fire", 0, 0, "on_fire()", (s, a) -> s.bot.isOnFire());
        check("in_water", 0, 0, "in_water()", (s, a) -> s.bot.isInWater());
        check("food", 0, 0, "food()", (s, a) -> (double) s.bot.getFoodData().getFoodLevel());
        check("armor", 0, 0, "armor()", (s, a) -> (double) s.bot.getArmorValue());
        check("has", 1, 1, "has(item)", (s, a) -> (double) Kit.count(s.bot, new ItemFilter(text(a.get(0)))));
        check("block_at", 3, 3, "block_at(x, y, z)", (s, a) -> {
            BlockPos at = BlockPos.containing(number(a, 0, 0.0), number(a, 1, 0.0), number(a, 2, 0.0));
            if (!s.bot.level().isLoaded(at)) {
                return null;
            }
            return plain(BuiltInRegistries.BLOCK.getKey(s.bot.level().getBlockState(at).getBlock()).toString());
        });
        check("time_of_day", 0, 0, "time_of_day()", (s, a) -> (double) (s.bot.level().getOverworldClockTime() % 24000L));
        check("dimension", 0, 0, "dimension()", (s, a) -> plain(s.bot.level().dimension().identifier().toString()));
        check("elapsed", 0, 0, "elapsed()", (s, a) -> s.elapsed / 20.0);
        check("worked", 0, 0, "worked()", (s, a) -> s.worked);
        check("why", 0, 0, "why()", (s, a) -> s.why);
        check("random", 0, 0, "random()", (s, a) -> s.bot.getRandom().nextDouble());
        check("min", 2, 2, "min(a, b)", (s, a) -> Math.min(number(a, 0, 0.0), number(a, 1, 0.0)));
        check("max", 2, 2, "max(a, b)", (s, a) -> Math.max(number(a, 0, 0.0), number(a, 1, 0.0)));
        check("abs", 1, 1, "abs(a)", (s, a) -> Math.abs(number(a, 0, 0.0)));
        check("round", 1, 1, "round(a)", (s, a) -> (double) Math.round(number(a, 0, 0.0)));
    }

    private final AiPlayer bot;
    /** What was looked for this tick already: several rules tend to ask for the same. */
    private final Map<String, List<Entity>> found = new HashMap<>();
    /** Everything the code has asked about, and when it last did. */
    private final Map<Integer, Integer> seen = new HashMap<>();
    int elapsed;
    /** How the last action went. */
    boolean worked = true;
    String why = "";

    Senses(AiPlayer bot) {
        this.bot = bot;
    }

    /** Whether the code has asked about this one lately. */
    boolean knows(Entity entity) {
        return this.elapsed - this.seen.getOrDefault(entity.getId(), -1000) < 200;
    }

    void nextTick() {
        this.elapsed++;
        this.found.clear();
    }

    /** Whom it means: itself, given nothing. */
    private @Nullable Object who(List<@Nullable Object> args) {
        return args.isEmpty() ? this.bot : this.find(args.get(0), FAR);
    }

    /** The nearest of these, of the first kind on a list that has any. */
    @Nullable Entity find(@Nullable Object target, double radius) {
        if (target instanceof List<?> kinds) {
            for (Object kind : kinds) {
                Entity found = this.find(kind, radius);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        return this.all(target, radius).stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
    }

    List<Entity> all(@Nullable Object target, double radius) {
        if (target == null) {
            return List.of();
        }
        if (target instanceof Entity entity) {
            return entity.isAlive() && !entity.isRemoved() && entity.level() == this.bot.level() ? List.of(entity)
                : List.of();
        }
        if (target instanceof List<?> kinds) {
            List<Entity> all = new ArrayList<>();
            for (Object kind : kinds) {
                all.addAll(this.all(kind, radius));
            }
            return all.stream().distinct().toList();
        }
        if (!(target instanceof String name)) {
            throw new BadStep("a target is a kind of creature like \"zombie\", a name, or what nearest() gave, not "
                + CodeTask.show(target));
        }
        double reach = Math.clamp(radius, 1.0, 96.0);
        return this.found.computeIfAbsent(name + "@" + reach, key -> {
            Targets wanted = Targets.parse(name);
            List<Entity> all = new ArrayList<>(this.bot.level().getEntities(this.bot,
                this.bot.getBoundingBox().inflate(reach), entity -> wanted.matchesAny(this.bot, entity)));
            // There is only the one, and it circles far out for most of the fight.
            for (EnderDragon dragon : this.bot.level().getDragons()) {
                if (dragon.isAlive() && wanted.matches(this.bot, dragon) && !all.contains(dragon)) {
                    all.add(dragon);
                }
            }
            all.forEach(entity -> this.seen.put(entity.getId(), this.elapsed));
            return all;
        });
    }

    // ---- the longer answers ----------------------------------------------------

    static boolean flying(Entity entity) {
        if (entity instanceof EnderDragon dragon) {
            return !dragon.getPhaseManager().getCurrentPhase().isSitting();
        }
        if (entity.onGround() || entity.isInWater() || !(entity instanceof LivingEntity)) {
            return false;
        }
        // A hop is no flight.
        return entity.level().noCollision(entity, entity.getBoundingBox().move(0.0, -1.5, 0.0));
    }

    /** The nearest thing flying at it, if any. */
    static @Nullable Projectile incoming(AiPlayer bot) {
        return bot.level().getEntitiesOfClass(Projectile.class, bot.getBoundingBox().inflate(16.0),
                shot -> shot.getOwner() != bot && shot.getDeltaMovement().lengthSqr() > 0.05
                    && shot.getDeltaMovement().normalize().dot(bot.getEyePosition().subtract(shot.position())
                        .normalize()) > 0.8)
            .stream().min(Comparator.comparingDouble(bot::distanceToSqr)).orElse(null);
    }

    static String kind(Entity entity) {
        return plain(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
    }

    private static String plain(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private static double number(List<@Nullable Object> args, int at, double otherwise) {
        if (at >= args.size()) {
            return otherwise;
        }
        if (args.get(at) instanceof Double number) {
            return number;
        }
        throw new BadStep("a number is needed there, not " + CodeTask.show(args.get(at)));
    }

    private static String text(@Nullable Object value) {
        if (value instanceof String text) {
            return text;
        }
        throw new BadStep("a text in quotes is needed there, not " + CodeTask.show(value));
    }
}
