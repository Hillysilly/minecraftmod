package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.task.Danger;
import com.hillysilly.hillysillymod.aiplayer.task.Targets;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Monsters an AI player pays no heed to: it doesn't turn on them by reflex,
 * run from them, go round them or stop for them. Seeing one is no reason to
 * drop everything when it is in another cave and can't get here.
 *
 * <p>There are two ways onto the list. The operator can put them there, and
 * then nothing but a blow from one, or a creeper about to go off, takes it off
 * again before the time is up. And it finds out for itself: a monster that is
 * after it and yet stays where it is can't come any nearer, and one it has
 * tried to get at in vain is out of reach both ways. Those count again as soon
 * as they are close.
 */
public final class Ignored {
    /** So long in one place, though it is after somebody, and it is held up by something. */
    private static final int HELD_TICKS = 100;
    private static final double HELD_ROOM = 2.0;
    private static final int HELD_FOR = 200;
    private static final int UNREACHABLE_FOR = 1200;
    /** What shoots does harm from over there, so it gets another look soon. */
    private static final int UNREACHABLE_ARCHER_FOR = 400;
    private static final double LOOK = 24.0;
    /** This near, it has found a way after all. */
    private static final double CLOSE = 3.5;
    private static final double CLOSE_CREEPER = 6.0;

    private record Entry(int until, boolean ordered) {
    }

    /** What the operator said to ignore, for those that turn up later too. */
    private record Order(List<Targets> kinds, int until) {
    }

    private record Anchor(Vec3 pos, int since) {
    }

    private final AiPlayer bot;
    private final Map<Integer, Entry> entries = new HashMap<>();
    private final Map<Integer, Anchor> anchors = new HashMap<>();
    /** Those that hit it although it was told to ignore them, and until when that counts. */
    private final Map<Integer, Integer> proven = new HashMap<>();
    private Order order = new Order(List.of(), 0);

    Ignored(AiPlayer bot) {
        this.bot = bot;
    }

    /** Every few ticks, before anything asks. */
    void tick() {
        int now = this.bot.tickCount;
        this.entries.values().removeIf(entry -> entry.until <= now);
        this.proven.values().removeIf(until -> until <= now);
        Map<Integer, Anchor> held = new HashMap<>();
        for (Mob mob : this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(LOOK),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot)) {
            // Archers stand still to shoot, blazes hang in the air to, and an enderman does when it is looked at.
            if (Danger.ranged(mob) || mob instanceof EnderMan || mob instanceof EnderDragon) {
                continue;
            }
            Anchor before = this.anchors.get(mob.getId());
            Anchor anchor = before != null && before.pos.distanceTo(mob.position()) < HELD_ROOM ? before
                : new Anchor(mob.position(), now);
            held.put(mob.getId(), anchor);
            if (now - anchor.since >= HELD_TICKS && !this.close(mob) && !this.entries.containsKey(mob.getId())) {
                this.entries.put(mob.getId(), new Entry(now + HELD_FOR, false));
            }
        }
        this.anchors.clear();
        this.anchors.putAll(held);
    }

    private boolean close(Entity mob) {
        return this.bot.distanceTo(mob) < (mob instanceof Creeper ? CLOSE_CREEPER : CLOSE);
    }

    /** Whether to act as if this one weren't there. */
    public boolean has(Entity entity) {
        if (!(entity instanceof LivingEntity living) || this.proven.containsKey(entity.getId())) {
            return false;
        }
        if (entity instanceof Creeper creeper && this.close(creeper) && Danger.lit(creeper)) {
            return false;
        }
        Entry entry = this.entries.get(entity.getId());
        if (entry != null && entry.until > this.bot.tickCount && (entry.ordered || !this.close(entity))) {
            return true;
        }
        return this.order.until > this.bot.tickCount && entity instanceof Enemy
            && this.order.kinds.stream().anyMatch(kind -> kind.matches(this.bot, living));
    }

    /** It could not be got at, so there is no sense in trying again at once. */
    public void unreachable(LivingEntity target) {
        if (!(target instanceof Enemy) || target instanceof EnderDragon) {
            return;
        }
        this.proven.remove(target.getId());
        this.entries.put(target.getId(), new Entry(this.bot.tickCount
            + (target instanceof Mob mob && Danger.ranged(mob) ? UNREACHABLE_ARCHER_FOR : UNREACHABLE_FOR), false));
    }

    /** What the operator wants; no ticks takes everything off the list. */
    void order(List<Targets> kinds, int ticks) {
        this.proven.clear();
        this.entries.clear();
        this.anchors.clear();
        this.order = new Order(ticks > 0 ? List.copyOf(kinds) : List.of(), this.bot.tickCount + ticks);
    }

    /** It is to be fought now, whatever was said before. */
    public void heed(Entity entity) {
        this.entries.remove(entity.getId());
        this.anchors.remove(entity.getId());
        if (this.has(entity)) {
            this.proven.put(entity.getId(), this.order.until);
        }
    }

    /** Whoever lands a blow is within reach. An arrow proves nothing. */
    void hitBy(LivingEntity attacker) {
        if (!(attacker instanceof Mob mob && Danger.ranged(mob) && !this.close(mob))) {
            this.entries.remove(attacker.getId());
            this.anchors.remove(attacker.getId());
            this.proven.put(attacker.getId(), this.bot.tickCount + UNREACHABLE_ARCHER_FOR);
        }
    }
}
