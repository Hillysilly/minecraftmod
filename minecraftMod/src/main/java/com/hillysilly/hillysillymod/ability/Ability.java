package com.hillysilly.hillysillymod.ability;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import org.jspecify.annotations.Nullable;

/**
 * One thing an ore's gear does beyond being gear.
 *
 * <p>Every hook has a do-nothing default, so an implementation writes only the
 * one it cares about, and a new kind of ability means adding a default method
 * here and one dispatch site in {@link AbilityEvents} - never touching the
 * abilities that already exist.
 *
 * <p>Which hook an ability's {@code trigger} sends it to is decided by the
 * catalog, not by the class: {@code worn} calls {@link #onArmorTick},
 * {@code hurt} calls {@link #onWearerHurt}, {@code melee_hit} calls
 * {@link #onMeleeHit}. See {@link Abilities} for the implementations and
 * {@code python_scripts/abilities.json} for the declarations.
 */
public interface Ability {
    /**
     * Every tick, for every player, as long as this ore has a {@code worn}
     * ability at all - so {@code pieces} may be 0, and an ability that hands
     * something out while the set is on has to take it back here when it is not.
     *
     * @param player the player being ticked, server side only
     * @param pieces how many pieces of this ore's armour they are wearing, 0-4
     */
    default void onArmorTick(Player player, int pieces) {}

    /**
     * When a hit lands with this ore's weapon - swung, or thrown as a
     * boomerang, which is the one projectile that runs this rather than a
     * trigger of its own. An arrow or a thrown trident does not; the trident
     * has {@link #onTridentHit} for what it does instead.
     *
     * @param attacker who swung
     * @param target   what was hit
     * @param damage   the damage as it stands, after everything before this
     */
    default void onMeleeHit(LivingEntity attacker, LivingEntity target, float damage) {}

    /**
     * When something wearing this ore's armour takes damage. The event is live:
     * {@code setAmount} still changes what lands.
     *
     * @param wearer who was hit
     * @param event  the hurt event, before armour has been applied
     * @param pieces how many pieces of this ore's armour they are wearing, 1-4
     */
    default void onWearerHurt(LivingEntity wearer, LivingHurtEvent event, int pieces) {}

    /**
     * When this ore's thrown trident hits something living. The projectile is
     * handed over live: an ability may damage it, move it, or make it vanish.
     *
     * @param thrower who threw it
     * @param target  what it hit
     * @param trident the projectile, still in the world
     */
    default void onTridentHit(LivingEntity thrower, LivingEntity target, ThrownTrident trident) {}

    /**
     * When this ore's weapon is right clicked.
     *
     * <p>Fires on both sides. Returning true takes the click - the item's own
     * use, a trident's throw among them, does not happen - so an ability must
     * answer the same way on the client as on the server, or the two will
     * disagree about what just happened. Deciding from the stack alone is
     * enough for that, since components are synchronised.
     *
     * @return true if this ability used the click
     */
    default boolean onUsed(Player player, ItemStack stack, InteractionHand hand) {
        return false;
    }

    /**
     * The line this ability adds to the tooltip of the gear that carries it.
     * Built from the catalog's format string and this ability's own settings,
     * so the player can read a set bonus rather than discover it.
     *
     * <p>May return null, which puts no line on the tooltip at all. That is
     * for the one case where silence is the design rather than an oversight -
     * a curse the player is meant to find out about by breaking it. Anything
     * that helps the player should say so; see {@code warn} on {@code
     * oathbound} for the only ability that currently takes the option.
     *
     * @param stack the item the line is going on, for an ability that has more
     *              to say about some of them than others - an enchantment that
     *              turns it off, say
     */
    @Nullable Component describe(ItemStack stack);
}
