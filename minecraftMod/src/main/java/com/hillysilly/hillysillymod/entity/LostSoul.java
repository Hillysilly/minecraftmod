package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

/**
 * The sailors who did not make it back, still wearing what they went down in.
 *
 * <p>A {@link Drowned} subclass rather than a mob written from nothing, and
 * that is a deliberate choice rather than a shortcut. The plan asks for
 * something "similar to drowned", and everything that makes a drowned a
 * drowned - walking the seafloor, swimming when it has a reason to, not
 * converting, not drowning - is behaviour that already exists and would be
 * re-implemented verbatim. What is actually different is the kit, and the kit
 * is what this class is.
 *
 * <p>The kit is drowned mithril, rolled per piece, which makes a lost soul the
 * only mob in the mod that can be <em>worth</em> fighting rather than merely
 * survivable. A drowned drops a trident three per cent of the time; one of
 * these is wearing armour a player cannot smith yet, and the armour drops the
 * way any mob equipment does.
 *
 * <p>Two things are turned off. The nautilus jockey cannot fire because that
 * check wants a vanilla trident in the main hand and this never has one. The
 * sunlight burn is off outright: the Deep Sea has a sky, the graveyard floor
 * is a hundred blocks under it, and a mob that is safe only because the water
 * is deep is a mob with a bug waiting at the shelf edge.
 */
public class LostSoul extends Drowned {
    /** How likely each armour slot is to be filled, before difficulty. */
    private static final float ARMOR_CHANCE = 0.55F;

    /** How likely it is to be carrying anything at all. */
    private static final float WEAPON_CHANCE = 0.8F;

    /** What it carries when it is armed, in the order it is rolled. */
    private static final String[] WEAPONS = {
        "drowned_mithril_trident", "drowned_mithril_sword", "drowned_mithril_axe",
    };

    private static final String[] ARMOR = {
        "drowned_mithril_boots", "drowned_mithril_leggings",
        "drowned_mithril_chestplate", "drowned_mithril_helmet",
    };

    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD,
    };

    public LostSoul(EntityType<? extends LostSoul> type, Level level) {
        super(type, level);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Drowned.createAttributes()
            .add(Attributes.MAX_HEALTH, 30.0)
            // Before the armour, which is most of what makes one dangerous.
            .add(Attributes.ATTACK_DAMAGE, 6.0)
            .add(Attributes.MOVEMENT_SPEED, 0.26)
            .add(Attributes.FOLLOW_RANGE, 28.0);
    }

    /**
     * Drowned mithril, one slot at a time.
     *
     * <p>Rolled per piece rather than as a set, which is the difference
     * between "randomly armed", as the plan puts it, and "sometimes a boss".
     * A lost soul in boots and nothing else is the common case and is meant to
     * be; the full four is rare and is the one worth chasing.
     */
    @Override
    protected void populateDefaultEquipmentSlots(RandomSource random,
                                                 DifficultyInstance difficulty) {
        float difficultyScale = difficulty.getSpecialMultiplier();
        for (int i = 0; i < ARMOR.length; i++) {
            if (random.nextFloat() < ARMOR_CHANCE * difficultyScale) {
                this.setItemSlot(ARMOR_SLOTS[i], gear(ARMOR[i], ItemStack.EMPTY));
            }
        }
        if (random.nextFloat() < WEAPON_CHANCE) {
            String chosen = WEAPONS[random.nextInt(WEAPONS.length)];
            // A vanilla trident if the mithril one is not in this pack: an
            // unarmed sailor is a worse failure mode than a plain one.
            this.setItemSlot(EquipmentSlot.MAINHAND,
                gear(chosen, new ItemStack(Items.TRIDENT)));
        }
    }

    /** One piece of the mod's own gear, or the fallback if it is not registered. */
    private static ItemStack gear(String id, ItemStack fallback) {
        Item item = BuiltInRegistries.ITEM
            .getOptional(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, id))
            .orElse(null);
        return item == null ? fallback : new ItemStack(item);
    }

    /**
     * Never. See the class note: these live under a hundred blocks of water in
     * a dimension that has daylight, and burning them would be a rule nobody
     * can see the edge of.
     */
    @Override
    protected boolean isSunSensitive() {
        return false;
    }

    public static boolean checkSpawnRules(EntityType<LostSoul> type,
                                          ServerLevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }
}
