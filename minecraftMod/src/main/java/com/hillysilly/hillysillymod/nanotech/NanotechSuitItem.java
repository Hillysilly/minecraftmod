package com.hillysilly.hillysillymod.nanotech;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * The arc reactor the nanotech suit lives in. See {@link NanotechSuit}.
 */
public class NanotechSuitItem extends Item {
    public NanotechSuitItem(Properties properties) {
        super(properties);
    }

    /**
     * A suit that leaves the chest slot goes back into its reactor, so a
     * deployed one never sits in a chest or a hand looking deployed.
     *
     * <p>Also puts back the item's own attribute modifiers on a stack from
     * before the deployed stats moved onto the wearer: those stacks carry the
     * full suit's 30 armour on the item, which would now come on top of the
     * wearer's.
     */
    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        super.inventoryTick(stack, level, owner, slot);
        if (slot != EquipmentSlot.CHEST && NanotechSuit.state(stack).deployed()) {
            NanotechSuit.set(stack, NanotechSuit.State.STOWED);
        }
        if (slot != EquipmentSlot.CHEST && NanotechSuit.blade(stack).deployed()) {
            stack.set(NanotechSuit.BLADE.get(), NanotechSuit.State.STOWED);
        }
        ItemAttributeModifiers own = this.components().get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (!Objects.equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS), own)) {
            stack.set(DataComponents.ATTRIBUTE_MODIFIERS, own);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                TooltipDisplay display, Consumer<Component> lines,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        String prefix = "item." + HillysillyMod.MODID + "." + NanotechSuit.ID;
        lines.accept(Component.translatable(prefix + (NanotechSuit.state(stack).deployed()
                ? ".deployed" : ".stowed"))
            .withStyle(ChatFormatting.AQUA));
        // the abilities are on the ability bar (client/AbilityBar), not keys of their own
        lines.accept(Component.translatable(prefix + ".hint").withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable(prefix + ".abilities").withStyle(ChatFormatting.GRAY));
        // What the full suit adds, in vanilla's words for a modifier; these
        // are on the wearer, not the item, so vanilla's own lines omit them.
        lines.accept(Component.translatable(prefix + ".when_deployed").withStyle(ChatFormatting.GRAY));
        for (NanotechSuit.Bonus bonus : NanotechSuit.DEPLOYED) {
            double shown = bonus.operation() != AttributeModifier.Operation.ADD_VALUE ? bonus.amount() * 100.0
                : bonus.attribute().is(Attributes.KNOCKBACK_RESISTANCE) ? bonus.amount() * 10.0
                : bonus.amount();
            lines.accept(Component.translatable("attribute.modifier.plus." + bonus.operation().id(),
                    ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(shown),
                    Component.translatable(bonus.attribute().value().getDescriptionId()))
                .withStyle(ChatFormatting.BLUE));
        }
        lines.accept(Component.translatable(prefix + ".protection", NanotechSuit.PROTECTION * 4)
            .withStyle(ChatFormatting.BLUE));
    }
}
