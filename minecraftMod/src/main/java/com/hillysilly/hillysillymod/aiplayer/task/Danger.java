package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;

/**
 * How dangerous a monster is from how far away: roughly the health a few
 * seconds at that distance costs. Each kind has a curve of its own, because
 * distance means something else to each. A zombie is harmless until it is
 * nearly there; a skeleton is at its worst from well away, and easier once in
 * reach of a sword; a creeper is nothing at all, and then everything.
 */
public final class Danger {
    /** A creeper lets its fuse go out past this. */
    static final double CREEPER_GIVES_UP = 7.0;
    /** This much makes a monster worth dropping other things for. */
    public static final double SERIOUS = 0.8;

    private Danger() {
    }

    /** @param sees whether it has a clear line to where this is measured */
    public static double at(Mob mob, double distance, boolean sees) {
        if (mob instanceof Creeper creeper) {
            double size = creeper.isPowered() ? 1.7 : 1.0;
            return lit(creeper) ? 30.0 * falloff(distance, 3.0 * size, CREEPER_GIVES_UP * size)
                : 14.0 * falloff(distance, 3.0, CREEPER_GIVES_UP + 1.0);
        }
        if (mob instanceof Witch) {
            return sees ? 6.0 * falloff(distance, 10.0, 13.0) : 0.5; // potions fly ten blocks
        }
        if (FlyerFight.suits(mob)) {
            return sees ? 6.0 * falloff(distance, 24.0, 40.0) : 0.5;
        }
        if (shoots(mob)) {
            if (!sees) {
                return 0.5;
            }
            // Up close it can be cut down and knocked about; from further off it shoots undisturbed.
            return distance < 5.0 ? 2.0 + 0.4 * distance : 4.0 * falloff(distance, 15.0, 28.0);
        }
        double hit = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
            ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 3.0;
        double reach = 1.7 + mob.getBbWidth();
        // The faster it is, the sooner it counts.
        return Math.min(12.0, hit) * falloff(distance, reach, reach + 2.0
            + 14.0 * mob.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    /** Whether it fights from a distance: by what it holds, so a skeleton with a sword doesn't count. */
    public static boolean shoots(Mob mob) {
        return mob.getMainHandItem().getItem() instanceof ProjectileWeaponItem
            || mob.getMainHandItem().getItem() instanceof TridentItem;
    }

    /** Whether it does harm from over there, by what it holds or, like a blaze, by what it is. */
    public static boolean ranged(Mob mob) {
        return shoots(mob) || FlyerFight.suits(mob);
    }

    /** A drowned with a trident: it hits twice as hard as an arrow, and mostly from out in the water, where there is no getting at it. */
    public static boolean throwsTridents(Mob mob) {
        return mob.getMainHandItem().getItem() instanceof TridentItem;
    }

    public static boolean lit(Creeper creeper) {
        return creeper.getSwellDir() > 0 || creeper.isIgnited();
    }

    /** 1 up to {@code full}, 0 from {@code none}, and most of the fall right after {@code full}. */
    private static double falloff(double distance, double full, double none) {
        double left = Mth.clamp((none - distance) / (none - full), 0.0, 1.0);
        return left * left;
    }
}
