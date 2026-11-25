package com.hillysilly.hillysillymod.armor;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.client.PlateArmorClient;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/**
 * A piece of Mechanical armour - tungsten-titanium plate. Everything that
 * makes it armour is the components {@code humanoidArmor} puts on it; this
 * class hands the client {@link PlateArmorClient}, which swaps vanilla's worn
 * model for one with the set's own shape, and lists the full-set bonus under
 * every piece. Forge calls {@link #initializeClient} only on a
 * client, so a server never loads it.
 */
public class PlateArmorItem extends Item {
    public PlateArmorItem(Properties properties) {
        super(properties);
    }

    /** Every piece says what the whole set gives. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                TooltipDisplay display, Consumer<Component> lines,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        MutableComponent effects = Component.empty();
        for (int i = 0; i < PlateArmorContent.SET_EFFECTS.size(); i++) {
            if (i > 0) {
                effects.append(", ");
            }
            effects.append(PlateArmorContent.SET_EFFECTS.get(i).value().getDisplayName());
        }
        lines.accept(Component.translatable(
                "item." + HillysillyMod.MODID + "." + PlateArmorContent.SET + ".set_bonus", effects)
            .withStyle(ChatFormatting.BLUE));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(PlateArmorClient.INSTANCE);
    }
}
