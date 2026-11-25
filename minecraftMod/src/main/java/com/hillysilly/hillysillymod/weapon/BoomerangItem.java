package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.entity.BoomerangProjectile;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The one weapon in an ore's set that is not swung.
 *
 * <p>Right click throws it; it flies out, comes about, and returns to the slot
 * it left - see {@link BoomerangProjectile}. In the hand it is a poor club,
 * which is the trade: what it is for is hitting things that are not next to
 * you, and hitting several of them on one throw.
 *
 * <p><b>Throwing takes the whole stack.</b> The item leaves the inventory and
 * becomes the projectile, exactly as a thrown trident does, rather than being
 * copied into it. That is what makes the flight unambiguous - there is one
 * boomerang and it is in the air - and it is also why the slot has to be
 * remembered here, at the only moment anything knows which slot it was.
 */
public class BoomerangItem extends Item {
    /**
     * Ticks before it can be thrown again, counted from the throw rather than
     * from the catch.
     * <p>
     * It exists to stop a full inventory of boomerangs being thrown in one
     * second, not to pace a single one: a flight is longer than this, so a
     * player with one boomerang is limited by how long it takes to come back
     * and never notices the cooldown at all.
     */
    private static final int COOLDOWN = 20;

    private final float thrownDamage;

    public BoomerangItem(Properties properties, float thrownDamage) {
        super(properties);
        this.thrownDamage = thrownDamage;
    }

    /** What one hit in flight is worth, before enchantments. */
    public float thrownDamage() {
        return this.thrownDamage;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.PASS;
        }

        if (level instanceof net.minecraft.server.level.ServerLevel) {
            // -1 stands for the off hand, which has no inventory index. Read
            // before the stack is taken, because taking it is what makes the
            // slot look empty.
            int slot = hand == InteractionHand.OFF_HAND
                ? -1 : player.getInventory().getSelectedSlot();

            BoomerangProjectile thrown = new BoomerangProjectile(
                level, player, stack.copy(), this.thrownDamage, slot);
            thrown.shootFromRotation(player, player.getXRot(), player.getYRot(),
                0.0F, BoomerangProjectile.SPEED, 0.0F);
            level.addFreshEntity(thrown);

            // The stack is the projectile now. Emptying the hand rather than
            // shrinking the count is deliberate: these do not stack, and a
            // boomerang left behind in the slot would be a second one.
            player.setItemSlot(hand == InteractionHand.OFF_HAND
                ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6F, 0.7F);
        player.getCooldowns().addCooldown(stack, COOLDOWN);
        player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
        return InteractionResult.SUCCESS;
    }
}
