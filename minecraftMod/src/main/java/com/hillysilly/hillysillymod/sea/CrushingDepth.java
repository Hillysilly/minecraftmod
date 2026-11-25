package com.hillysilly.hillysillymod.sea;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;

/**
 * The water itself, past the depth your armour is rated for.
 *
 * <p>The only hazard in the mod that is not a mob. Below the line the sea
 * pushes back, and it pushes harder the further past it you are -
 * {@link CrushTable#blocksPerDamage} blocks deeper is one more damage a
 * second. With nothing on, the line is y=250, which is the shallow shelf: the
 * dimension is hostile from the moment you leave the top of it.
 *
 * <p>What moves the line is armour, and that is the whole progression. Sunken
 * silver reaches 175, which is where the drowned mithril is; drowned mithril
 * reaches 80, which is where the abyssal aquamarine is; aquamarine reaches -30,
 * which is the abyss. Each tier is dug out of the depth the tier before it
 * bought - the ladder is the route down, not a shopping list beside it.
 *
 * <p>The damage is dealt as its own {@link #CRUSHING_DEPTH} damage type rather
 * than as drowning or magic, for two reasons: it reads correctly in the death
 * message, and it can be told apart by anything that wants to - armour
 * enchantments, resistance, a future potion from the brewing stand the
 * progression table has in mind.
 */
public final class CrushingDepth {
    /** Matches {@code data/hillysillymod/damage_type/crushing_depth.json}. */
    public static final ResourceKey<DamageType> CRUSHING_DEPTH = ResourceKey.create(
        Registries.DAMAGE_TYPE,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "crushing_depth"));

    /** The armour slots, in the order they are read. */
    private static final EquipmentSlot[] ARMOR = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST,
        EquipmentSlot.LEGS, EquipmentSlot.FEET,
    };

    private CrushingDepth() {}

    public static void register() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(CrushingDepth::onPlayerTick);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER
                || !(event.player() instanceof ServerPlayer player)) {
            return;
        }
        CrushTable table = SeaBands.crush();
        if (table == null || !SeaBands.applies(player.level())) {
            return;
        }
        // Creative and spectator are how you go and look at the thing you are
        // building; being crushed while doing it helps nobody.
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        // Staggered by entity id so a party does not all take the toll on the
        // same tick.
        if ((player.tickCount + player.getId()) % table.intervalTicks() != 0) {
            return;
        }

        double safe = table.safeDepth(wornMaterials(player));
        double perSecond = table.damagePerSecond(player.getY(), safe);
        if (perSecond <= 0.0) {
            return;
        }
        float damage = (float) (perSecond * table.intervalTicks() / 20.0);
        player.hurt(source(player), damage);
    }

    /** The material in each armour slot, or null where there is not one of ours. */
    private static String[] wornMaterials(ServerPlayer player) {
        String[] worn = new String[ARMOR.length];
        for (int i = 0; i < ARMOR.length; i++) {
            worn[i] = CrushTable.materialOf(player.getItemBySlot(ARMOR[i]));
        }
        return worn;
    }

    private static DamageSource source(ServerPlayer player) {
        return new DamageSource(player.level().registryAccess()
            .lookupOrThrow(Registries.DAMAGE_TYPE)
            .getOrThrow(CRUSHING_DEPTH));
    }
}
