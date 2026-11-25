package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * A weapon whose length the player changes in the hand, and whose numbers all
 * follow from it. The Ruyi Jingu Bang.
 *
 * <p>Right click to grow it a block, sneak and right click to shrink it. The
 * length lives on the stack as a component, and the three attributes are
 * <em>rewritten onto the stack</em> each time it changes rather than computed
 * when asked. That is the important decision here: attributes reach the game
 * through the {@code ATTRIBUTE_MODIFIERS} component, and a component is what
 * the client already syncs and the tooltip already reads. Recomputing them at
 * every query would mean overriding several things and keeping the display in
 * step by hand; rewriting them once per click means nothing else needs to know
 * this item is unusual at all.
 *
 * <p>The numbers come from {@link WeaponDefinition.Scaling}, which comes from
 * the JSON. Nothing about the curve is decided here.
 */
public class ScalingWeaponItem extends Item {
    /**
     * A player's own reach, which the modifier is measured against.
     *
     * <p>{@code ENTITY_INTERACTION_RANGE} is an attribute with a base of three,
     * so a staff meant to reach four blocks adds one, and one meant to reach a
     * single block subtracts two. Writing the reach the definition asks for
     * straight into the modifier would silently add three to all of it.
     */
    private static final double BASE_REACH = 3.0;

    private final WeaponDefinition definition;

    public ScalingWeaponItem(Properties properties, WeaponDefinition definition) {
        super(properties);
        this.definition = definition;
    }

    public WeaponDefinition definition() {
        return this.definition;
    }

    /** The length on a stack, or the definition's starting length if it has none. */
    public int lengthOf(ItemStack stack) {
        Integer stored = stack.get(WeaponComponents.LENGTH.get());
        WeaponDefinition.Scaling scaling = this.definition.scaling();
        if (stored == null) {
            return scaling.length();
        }
        return Math.clamp(stored, scaling.minLength(), scaling.maxLength());
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        WeaponDefinition.Scaling scaling = this.definition.scaling();
        int was = this.lengthOf(stack);
        // Sneaking shrinks it. The alternative - two keys, or a cycle that wraps
        // round from twelve back to one - either needs a keybind this mod does
        // not have or walks the whole range to go down by one.
        int now = player.isShiftKeyDown() ? was - 1 : was + 1;
        now = Math.clamp(now, scaling.minLength(), scaling.maxLength());
        if (now == was) {
            return InteractionResult.PASS;     // already at the stop
        }

        apply(stack, this.definition, now);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.PLAYERS,
            0.7F, now > was ? 0.7F + now * 0.05F : 1.5F - now * 0.05F);
        return InteractionResult.SUCCESS;
    }

    /** Write a length and the attributes that follow from it onto a stack. */
    public static void apply(ItemStack stack, WeaponDefinition definition, int length) {
        stack.set(WeaponComponents.LENGTH.get(), length);
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attributesFor(definition, length));
    }

    /**
     * The three numbers at a given length.
     *
     * <p>Damage and reach rise with it and speed falls, so damage per second is
     * roughly flat: growing the staff is a trade, not an upgrade. See
     * {@code _scaling} in {@code orekit/weapons.py} for the reasoning and the
     * one constant that would change it.
     */
    public static ItemAttributeModifiers attributesFor(WeaponDefinition definition,
                                                       int length) {
        WeaponDefinition.Scaling scaling = definition.scaling();
        double damage = scaling.damagePerBlock() * length;
        double reach = scaling.reachPerBlock() * length;
        double speed = Math.clamp(scaling.speedConstant() / length,
            scaling.minSpeed(), scaling.maxSpeed());

        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder()
            .add(Attributes.ATTACK_DAMAGE,
                new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage,
                    AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND)
            .add(Attributes.ATTACK_SPEED,
                new AttributeModifier(Item.BASE_ATTACK_SPEED_ID,
                    speed - WeaponContent.BASE_ATTACK_SPEED,
                    AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND)
            .add(Attributes.ENTITY_INTERACTION_RANGE,
                new AttributeModifier(
                    Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
                        "weapon/" + definition.name() + "/reach"),
                    reach - BASE_REACH, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);

        if (definition.knockback() > 0.0F) {
            builder.add(Attributes.ATTACK_KNOCKBACK,
                new AttributeModifier(
                    Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
                        "weapon/" + definition.name() + "/knockback"),
                    definition.knockback(), AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
        }
        return builder.build();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                TooltipDisplay display, Consumer<Component> lines,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        WeaponDefinition.Scaling scaling = this.definition.scaling();
        lines.accept(Component.translatable(
                "item." + HillysillyMod.MODID + "." + this.definition.name() + ".length",
                this.lengthOf(stack), scaling.minLength(), scaling.maxLength())
            .withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable(
                "item." + HillysillyMod.MODID + "." + this.definition.name() + ".hint")
            .withStyle(ChatFormatting.DARK_GRAY));
    }
}
