package com.hillysilly.hillysillymod;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/**
 * Makes armour past vanilla's ceiling actually reduce damage.
 * <p>
 * Minecraft has two separate armour limits, and the lower one does the real
 * damage. {@link net.minecraft.world.entity.ai.attributes.Attributes#ARMOR} caps
 * the attribute at 30 (lifted by {@link AttributeCaps}), but
 * {@link CombatRules#getDamageAfterAbsorb} then clamps the *effective* armour to
 * {@link CombatRules#MAX_ARMOR} — 20 — before dividing by 25. That is a hard
 * 80% ceiling on damage reduction, and it is a literal inside a method body, so
 * no access transformer can reach it: full diamond and 800 points of custom
 * armour absorb damage identically. A Warden's 30-damage melee lands for
 * {@code 30 * 0.2 = 6}, three hearts, no matter what you are wearing.
 * <p>
 * This listener runs after vanilla has finished its calculation and applies a
 * second reduction based on the armour vanilla threw away. The curve saturates
 * rather than accumulating linearly, so stacking armour always helps a little
 * and never reaches invulnerability:
 * <pre>
 *     excess  = armour - 20
 *     extra   = maxReduction * excess / (excess + scale)
 *     damage *= 1 - extra
 * </pre>
 * At {@code excess == scale} you get half of {@code maxReduction}; the limit as
 * armour grows is {@code maxReduction}, never past it.
 * <p>
 * Damage that vanilla says ignores armour — a Warden's sonic boom, the void,
 * starvation — is left alone unless the config says otherwise, because
 * {@code bypasses_armor} is a deliberate signal and overriding it wholesale
 * would also blunt things armour was never meant to stop.
 */
public final class ExtendedArmor {
    private ExtendedArmor() {}

    /**
     * Subscribe to damage events. Called once, from the mod constructor.
     * <p>
     * This hooks {@code LivingHurtEvent}, not {@code LivingDamageEvent}, and the
     * difference matters. {@code LivingEntity.actuallyHurt} runs in this order:
     * <pre>
     *     onLivingHurt          &lt;- LivingHurtEvent, here
     *     getDamageAfterArmorAbsorb
     *     getDamageAfterMagicAbsorb
     *     dmg -= absorptionAmount     &lt;- absorption hearts eaten
     *     onLivingDamage        &lt;- LivingDamageEvent, too late
     *     setHealth
     * </pre>
     * Absorption is consumed <em>before</em> {@code LivingDamageEvent} fires, so
     * a listener there can only soften damage already past the golden-apple
     * shield - the absorption hearts themselves take the full hit. Reducing at
     * {@code LivingHurtEvent} covers absorption, armour and health alike.
     */
    public static void register() {
        LivingHurtEvent.BUS.addListener(ExtendedArmor::onDamage);
    }

    private static void onDamage(LivingHurtEvent event) {
        if (!Config.extendedArmor) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_ARMOR) && !Config.extendedArmorIgnoresBypass) {
            return;
        }

        LivingEntity entity = event.getEntity();
        float excess = entity.getArmorValue() - CombatRules.MAX_ARMOR;
        if (excess <= 0.0F) {
            return;                  // nothing vanilla discarded; leave it be
        }

        event.setAmount(event.getAmount() * (1.0F - extraReduction(excess)));
    }

    /**
     * The share of the remaining damage that armour above vanilla's cap removes.
     *
     * @param excess armour points beyond {@link CombatRules#MAX_ARMOR}
     * @return a fraction in {@code [0, maxReduction)}
     */
    public static float extraReduction(float excess) {
        if (excess <= 0.0F) {
            return 0.0F;
        }
        float scale = (float) Math.max(0.0001D, Config.extendedArmorScale);
        float max = (float) Config.extendedArmorMaxReduction;
        return max * (excess / (excess + scale));
    }

    /**
     * What a hit of {@code rawDamage} would land for on this entity, counting
     * both vanilla's reduction and ours. Used by the survey staff so the numbers
     * can be checked in game rather than taken on trust.
     */
    public static float predictDamage(LivingEntity entity, float rawDamage) {
        float armor = entity.getArmorValue();
        float toughness = (float) entity.getAttributeValue(
            net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);

        // Our reduction lands first, matching the real order in actuallyHurt,
        // so vanilla's armour formula then works on the already-softened hit.
        float damage = rawDamage;
        if (Config.extendedArmor) {
            damage *= 1.0F - extraReduction(armor - CombatRules.MAX_ARMOR);
        }

        // vanilla's own formula, minus the enchantment step
        float divisor = 2.0F + toughness / 4.0F;
        float realArmor = Math.min(Math.max(armor - damage / divisor, armor * 0.2F),
                                   CombatRules.MAX_ARMOR);
        return damage * (1.0F - realArmor / CombatRules.ARMOR_PROTECTION_DIVIDER);
    }
}
