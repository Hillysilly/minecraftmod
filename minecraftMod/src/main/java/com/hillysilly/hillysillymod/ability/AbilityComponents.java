package com.hillysilly.hillysillymod.ability;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.UUID;

/**
 * The item components abilities keep their state in.
 *
 * <p>An ability that has to remember something between one interaction and the
 * next puts it on the stack rather than in a side table, so it survives a
 * relog, follows the item into a chest, and - because the component is
 * network-synchronised - lets the client's model react to it without being told
 * anything else. That last part is what makes
 * {@code "property": "minecraft:has_component"} in an item definition work.
 *
 * <p>An id here has to match the {@code item_swap.component} the ability
 * declares in {@code abilities.json}; startup checks that it does.
 */
public final class AbilityComponents {
    public static final DeferredRegister<DataComponentType<?>> TYPES =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, HillysillyMod.MODID);

    /**
     * The entity a harpoon is stuck in, on the trident that threw it.
     * <p>
     * A UUID rather than the entity's network id: the line is meant to survive
     * logging out, and network ids are handed out afresh each session, so a
     * saved one would come back pointing at whatever happened to inherit it.
     */
    public static final RegistryObject<DataComponentType<UUID>> HARPOONED =
        TYPES.register("harpooned", () -> DataComponentType.<UUID>builder()
            .persistent(UUIDUtil.CODEC)
            .networkSynchronized(UUIDUtil.STREAM_CODEC)
            .build());

    private AbilityComponents() {}
}
