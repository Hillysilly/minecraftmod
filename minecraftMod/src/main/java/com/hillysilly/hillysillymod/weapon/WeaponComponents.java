package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * The item components a special weapon keeps its state in.
 *
 * <p>Kept apart from {@code AbilityComponents} because the two answer to
 * different things: an ability's components belong to the ability catalog and
 * are checked against it at startup, while this one belongs to the weapon
 * schema. Putting them together would mean one of the two checks had to learn
 * about entries it does not own.
 */
public final class WeaponComponents {
    public static final DeferredRegister<DataComponentType<?>> TYPES =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, HillysillyMod.MODID);

    /**
     * How long a scaling weapon currently is, in blocks.
     *
     * <p>On the stack rather than in a side table, so it survives a relog and
     * follows the staff into a chest - and because it is network-synchronised,
     * the client can put the number in a tooltip without being told separately.
     */
    public static final RegistryObject<DataComponentType<Integer>> LENGTH =
        TYPES.register("length", () -> DataComponentType.<Integer>builder()
            .persistent(Codec.INT)
            .networkSynchronized(ByteBufCodecs.VAR_INT)
            .build());

    private WeaponComponents() {}
}
