package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.task.Danger;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The monsters about, as something to keep away from on the way somewhere.
 * Two things use it: the search, which finds places near them dearer
 * ({@link #cost}), and the legs, which are pushed aside by them every tick
 * ({@link #push}).
 *
 * <p>How dangerous each is at which distance comes from {@link Danger}, looked
 * up once for each monster, so that a search only measures distances.
 */
public final class Foes {
    public static final Foes NONE = new Foes(List.of());

    private static final double RANGE = 28.0;
    /** The nearest so many; past that the rest make no difference. */
    private static final int MOST = 8;
    /** Out of sight, only this near: it may be round the corner, but not on the far side of a hill. */
    private static final double UNSEEN = 8.0;
    /** Further up or down than this, something that has to touch it is not in the way. */
    private static final double LEVEL = 3.0;
    /** Ticks of detour each point of danger is worth, at every step. */
    private static final double COST = 10.0;
    /** The same for what shoots: there is no walking round fifteen blocks of range. */
    private static final double COST_SHOT = 2.0;
    /** Danger that pushes as hard as it wants to get on. */
    private static final double FULL_PUSH = 2.0;
    private static final double HARDEST = 1.6;
    /** Less than this isn't worth a step aside. */
    private static final double SLIGHT = 0.15;
    /** A path this near one goes through it, rather than past. */
    private static final double THROUGH = 1.8;

    /** @param danger by distance, in half blocks */
    private record Foe(Mob mob, Vec3 pos, boolean shoots, boolean seen, float[] danger) {
        double at(double distance) {
            int i = (int) (distance * 2.0);
            return i >= this.danger.length ? 0.0 : this.danger[i];
        }
    }

    private final List<Foe> foes;

    private Foes(List<Foe> foes) {
        this.foes = foes;
    }

    /** Whoever is after it, or will be once it is noticed. */
    public static Foes near(AiPlayer bot) {
        List<Mob> mobs = bot.level().getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(RANGE),
            mob -> mob instanceof Enemy && mob.isAlive() && !(mob instanceof EnderDragon) && !bot.ignored().has(mob)
                && (mob.getTarget() == bot || !(mob instanceof NeutralMob) && !peaceful(bot, mob)));
        if (mobs.isEmpty()) {
            return NONE;
        }
        mobs.sort(Comparator.comparingDouble(bot::distanceToSqr));
        List<Foe> foes = new ArrayList<>();
        for (Mob mob : mobs) {
            boolean seen = bot.hasLineOfSight(mob);
            if (!seen && bot.distanceTo(mob) > UNSEEN) {
                continue;
            }
            float[] danger = new float[(int) (RANGE * 2.0)];
            for (int i = 0; i < danger.length; i++) {
                danger[i] = (float) Danger.at(mob, i * 0.5, true);
            }
            foes.add(new Foe(mob, mob.position(), Danger.shoots(mob), seen, danger));
            if (foes.size() == MOST) {
                break;
            }
        }
        return foes.isEmpty() ? NONE : new Foes(foes);
    }

    /** A piglin leaves whoever wears gold alone, until one of them is hit: then they all come. */
    private static boolean peaceful(AiPlayer bot, Mob mob) {
        return mob instanceof Piglin && PiglinAi.isWearingSafeArmor(bot);
    }

    public boolean isEmpty() {
        return this.foes.isEmpty();
    }

    /** What standing here costs a path extra, in ticks. */
    double cost(int x, int y, int z) {
        double cost = 0.0;
        for (Foe foe : this.foes) {
            double dy = Math.abs(foe.pos.y - y);
            if (foe.shoots || dy <= LEVEL) {
                cost += foe.at(Math.sqrt(square(foe.pos.x - x - 0.5) + dy * dy + square(foe.pos.z - z - 0.5)))
                    * (foe.shoots ? COST_SHOT : COST);
            }
        }
        return cost;
    }

    /** Which of them, where it is this moment, a body standing here would run into. */
    @Nullable Mob inTheWay(BlockPos pos) {
        for (Foe foe : this.foes) {
            if (foe.mob.isAlive() && Math.abs(foe.mob.getY() - pos.getY()) < 2.0
                && foe.mob.position().distanceToSqr(pos.getX() + 0.5, foe.mob.getY(), pos.getZ() + 0.5)
                    < square(THROUGH + 0.5 * foe.mob.getBbWidth() - 0.3)) {
                return foe.mob;
            }
        }
        return null;
    }

    /** Whether going here now means getting hurt by something it could have gone round. */
    boolean threatens(BlockPos pos) {
        for (Foe foe : this.foes) {
            if (foe.mob.isAlive() && !foe.shoots && Math.abs(foe.mob.getY() - pos.getY()) <= LEVEL
                && foe.at(Math.sqrt(foe.mob.distanceToSqr(pos.getX() + 0.5, foe.mob.getY(), pos.getZ() + 0.5)))
                    >= Danger.SERIOUS) {
                return true;
            }
        }
        return false;
    }

    /** The nearest one it can see within so many blocks. */
    public @Nullable Mob nearest(AiPlayer bot, double range) {
        return this.foes.stream().filter(foe -> foe.seen && foe.mob.isAlive()).map(Foe::mob)
            .filter(mob -> bot.distanceTo(mob) <= range).min(Comparator.comparingDouble(bot::distanceToSqr)).orElse(null);
    }

    /**
     * Which way they push somebody who is going this way (a direction of
     * length 1). What is ahead pushes mostly sideways, on the side it is
     * passing anyway, because straight back would only cancel out with where it
     * wants to go. What shoots only pushes sideways: backing off leaves it in
     * range, and a moving target is harder to hit.
     *
     * @param turned true for the other way round
     */
    Vec3 push(AiPlayer bot, double dx, double dz, boolean turned) {
        double px = 0.0;
        double pz = 0.0;
        for (Foe foe : this.foes) {
            if (!foe.seen || !foe.mob.isAlive() || !foe.shoots && Math.abs(foe.mob.getY() - bot.getY()) > LEVEL) {
                continue;
            }
            double tx = foe.mob.getX() - bot.getX();
            double tz = foe.mob.getZ() - bot.getZ();
            double distance = Math.max(0.1, Math.sqrt(tx * tx + tz * tz));
            tx /= distance;
            tz /= distance;
            double danger = foe.at(distance);
            if (danger < SLIGHT) {
                continue;
            }
            double ahead = dx * tx + dz * tz;
            double left = dx * -tz + dz * tx; // on which side of it the way goes past
            double side = (Math.abs(left) > 0.05 ? Math.signum(left) : (foe.mob.getId() & 1) * 2 - 1) * (turned ? -1.0 : 1.0);
            double hard = Math.min(HARDEST, danger / FULL_PUSH);
            if (foe.shoots) {
                if (ahead > 0.3) {
                    px += -tz * side * hard * 0.4;
                    pz += tx * side * hard * 0.4;
                }
            } else if (ahead > 0.0) {
                px += (-tx * 0.5 - tz * side * 0.9) * hard;
                pz += (-tz * 0.5 + tx * side * 0.9) * hard;
            } else {
                px -= tx * hard * 0.5;
                pz -= tz * hard * 0.5;
            }
        }
        return new Vec3(px, 0.0, pz);
    }

    private static double square(double a) {
        return a * a;
    }
}
