package com.hillysilly.hillysillymod.ring;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;

import java.util.function.Consumer;

/**
 * Hostile mobs get tougher the further out they spawn: max health times
 * {@code (ring + 1)^2}, in every dimension (see {@link Rings}).
 *
 * <h2>Stamped once, at the place it first appears</h2>
 *
 * <p>The multiplier is a permanent attribute modifier, so it is saved with
 * the mob. A mob is stamped the first time it joins a level and never again:
 * one that wanders from ring 2 into ring 3 keeps its ring-2 health, and one
 * that is unloaded and loaded again is not scaled twice. Ring 0 gets a
 * modifier of zero for the same reason: without the stamp, a ring-0 mob that
 * walked out and was reloaded would be scaled where it stood.
 *
 * <p>Mobs saved before this existed have no stamp, so they are scaled where
 * they are the first time they load, keeping the same fraction of their
 * health. New mobs start full.
 *
 * <h2>Stacking</h2>
 *
 * <p>{@code ADD_MULTIPLIED_TOTAL} modifiers multiply together, so this
 * compounds with the transformation health boost and with the sea dragon's
 * size (which sets the base value) rather than adding to them.
 *
 * <h2>Not scaled</h2>
 *
 * <p>Anything that is not an {@link Enemy}: passive animals, neutral mobs
 * (wolves, iron golems, bees, merfolk), combat drones and pets. Every hostile
 * mob in this mod extends {@code Monster}, which is an {@code Enemy}. Speed is
 * never scaled, only health.
 *
 * <p>The cap on max health is vanilla's 1024 unless raised; a zombie in ring
 * 10 has 2420, so {@code AttributeCaps} lifts it from the config
 * ({@code maxHealthCap}).
 */
public final class RingHealth {
    private static final Identifier ID =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "ring_health");

    private RingHealth() {}

    public static void register() {
        EntityJoinLevelEvent.BUS.addListener((Consumer<EntityJoinLevelEvent>) RingHealth::onJoin);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) {
            return;
        }
        if (!(mob instanceof Enemy)) {
            // Passive and neutral mobs keep vanilla health. One stamped by the
            // first version, which scaled every mob, is put back.
            if (health.hasModifier(ID)) {
                float fraction = mob.getHealth() / mob.getMaxHealth();
                health.removeModifier(ID);
                mob.setHealth(fraction * mob.getMaxHealth());
            }
            return;
        }
        if (health.hasModifier(ID)) {
            return;
        }
        float fraction = mob.getMaxHealth() > 0.0F ? mob.getHealth() / mob.getMaxHealth() : 1.0F;
        int ring = Rings.of(mob.getX(), mob.getZ());
        // ADD_MULTIPLIED_TOTAL adds that many times the total: x4 is +3
        health.addPermanentModifier(new AttributeModifier(ID,
            Rings.healthMultiplier(ring) - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        mob.setHealth(event.loadedFromDisk() ? fraction * mob.getMaxHealth() : mob.getMaxHealth());
    }
}
