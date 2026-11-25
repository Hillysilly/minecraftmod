package com.hillysilly.hillysillymod;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.slf4j.Logger;

/**
 * Lifts the ceilings Minecraft puts on armour and attack damage.
 * <p>
 * {@link Attributes#ARMOR} is a {@link RangedAttribute} with a maximum of 30,
 * {@link Attributes#ARMOR_TOUGHNESS} one of 20 and
 * {@link Attributes#ATTACK_DAMAGE} one of 2048. Every computed attribute value
 * passes through {@code RangedAttribute.sanitizeValue()}, which clamps to that
 * maximum, so a set of armour adding up to 200 protects exactly as well as one
 * adding up to 30 - the extra points are discarded without a word, and a sword
 * swinging for 5000 hits for 2048.
 * <p>
 * {@code maxValue} is private and final in vanilla; the access transformer in
 * {@code META-INF/accesstransformer.cfg} opens it so it can be raised here,
 * once, at mod construction - long before any entity's attributes are resolved.
 * <p>
 * <b>These are global changes.</b> They apply to every entity in the game, not
 * just to players wearing this mod's armour or holding its weapons, and they
 * affect other mods' gear too. That is inherent to raising a shared vanilla
 * limit; the numbers are in the config so the change can be tuned or
 * effectively reverted (set them back to 30, 20 and 2048) without editing code.
 */
public final class AttributeCaps {
    private static final Logger LOGGER = LogUtils.getLogger();

    private AttributeCaps() {}

    /**
     * Raise the armour, attack damage and max health ceilings to the
     * configured values. Max health is vanilla's 1024, which the exploration
     * rings' health multiplier goes far past.
     */
    public static void apply(double armorMax, double toughnessMax, double attackDamageMax,
                             double maxHealthMax) {
        raise(Attributes.ARMOR, "armor", armorMax);
        raise(Attributes.ARMOR_TOUGHNESS, "armor_toughness", toughnessMax);
        raise(Attributes.ATTACK_DAMAGE, "attack_damage", attackDamageMax);
        raise(Attributes.MAX_HEALTH, "max_health", maxHealthMax);
    }

    private static void raise(Holder<Attribute> holder, String name, double maximum) {
        Attribute attribute = holder.value();
        if (!(attribute instanceof RangedAttribute ranged)) {
            // nothing we can do, and nothing that needs doing
            LOGGER.warn("Attribute '{}' is not ranged; leaving its cap alone", name);
            return;
        }

        double current = ranged.getMaxValue();
        if (maximum == current) {
            return;
        }
        // Lowering is allowed too - setting the config back to 30 is how you
        // restore vanilla behaviour - so this is not strictly a "raise".
        ranged.maxValue = maximum;
        LOGGER.info("Set '{}' cap from {} to {}", name, current, maximum);
    }
}
