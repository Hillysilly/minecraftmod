package com.hillysilly.hillysillymod.turtle;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * The two things a half-finished piece of turtle armour has to remember.
 *
 * <p>Both live on the {@link net.minecraft.world.item.ItemStack} and not on the
 * armour stand, and that is the load-bearing decision here. Forge's
 * {@code getPersistentData()} would have been the obvious home - it saves with
 * the entity and the stand is where the ritual happens - but it is <b>not
 * replicated</b>, so a client asking a stand how many shells are on it always
 * hears nothing. That is the trap three of this mod's mobs fell into with
 * {@code getTarget()}: the server would have advanced the ritual and no
 * player's screen would ever have shown it. An item component is synchronised
 * by the packet that already sends the stand its equipment, so the worn look
 * and the tooltip both follow for free.
 *
 * <p>It also means the progress belongs to the <i>piece</i> rather than to the
 * stand. Lift a two-shell chestplate off and it is still a two-shell
 * chestplate, in a chest, in the next world, wherever it ends up.
 */
public final class TurtleComponents {
    public static final DeferredRegister<DataComponentType<?>> TYPES =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, HillysillyMod.MODID);

    /**
     * How many turtle shells have been fitted to this piece, from 1 up.
     * <p>
     * Absent rather than zero on a piece nobody has started on, so an ordinary
     * drowned mithril chestplate is byte-identical to one from before this
     * feature existed and stacks with it.
     */
    public static final RegistryObject<DataComponentType<Integer>> SHELLS =
        TYPES.register("shells", () -> DataComponentType.<Integer>builder()
            .persistent(Codec.intRange(1, 64))
            .networkSynchronized(ByteBufCodecs.VAR_INT)
            .build());

    /**
     * The game time the glue finishes setting, once it has gone on.
     * <p>
     * An absolute deadline rather than a countdown, which is a design choice
     * and not just the easier code: a countdown can only be decremented while
     * the stand is loaded, so a player who walks out of render distance would
     * pause their own ritual and have no way of knowing it. Game time carries
     * on, so five minutes is five minutes wherever you spend them. It also
     * means the client can render the remaining time from this and its own
     * clock, with nothing further sent.
     */
    public static final RegistryObject<DataComponentType<Long>> BONDING_UNTIL =
        TYPES.register("bonding_until", () -> DataComponentType.<Long>builder()
            .persistent(Codec.LONG)
            .networkSynchronized(ByteBufCodecs.VAR_LONG)
            .build());

    private TurtleComponents() {}
}
