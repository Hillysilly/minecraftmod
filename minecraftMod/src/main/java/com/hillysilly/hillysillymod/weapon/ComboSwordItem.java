package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.client.ComboSwordClient;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * A weapon whose swings run through a combo - jab, slash left, slash up and
 * to the right, a blow from above - rather than vanilla's single chop, and
 * which can charge.
 *
 * <p>The combo only changes how a swing looks, not what it does. The moves
 * live on the client, in {@link ComboSwordClient} and {@code SwordCombo}.
 * Forge calls {@link #initializeClient} only on a client, so a server never
 * loads either.
 *
 * <p>The charge is a spear's charge with the legs taken out of it. Holding
 * use drives the wielder forward at {@link #CHARGE_SPEED}, up to
 * {@link #CHARGE_TICKS}. Vanilla's kinetic weapon component does the hitting,
 * exactly as it does for a spear: every tick of the charge the server looks
 * along the wielder's aim, and whatever is there takes damage from how much
 * faster than it the wielder was going. See {@link #charge}. A charge leaves
 * a wake of water behind it; see {@link #wake}.
 */
public class ComboSwordItem extends Item {
    /** How long one move lasts. Vanilla's chop is 6. */
    public static final int SWING_TICKS = 8;

    /** The longest a charge lasts: three seconds. */
    public static final int CHARGE_TICKS = 60;

    /**
     * How fast a charge goes, in blocks a tick. 0.5 is 10 blocks a second,
     * nearly twice a sprint, and the hit it lands is 1 + 10 x
     * {@link #CHARGE_DAMAGE_PER_SPEED}: 11, the sword's own damage.
     */
    public static final double CHARGE_SPEED = 0.5;

    /** Damage per block a second of closing speed. A diamond spear's is 1.075, netherite's 1.2. */
    private static final float CHARGE_DAMAGE_PER_SPEED = 1.0F;

    /** Ticks before the same target can be hit again in one charge. A spear's is 10. */
    private static final int CHARGE_CONTACT_COOLDOWN = 20;

    private final boolean charges;

    public ComboSwordItem(Properties properties, boolean charges) {
        super(properties);
        this.charges = charges;
    }

    /**
     * The components that make a charge: the kinetic weapon that does the
     * hitting, and use effects that don't slow the wielder down while they
     * hold use, which would fight the charge.
     *
     * <p>The kinetic weapon's three conditions all run the whole charge long.
     * A spear's run out one after another as it is held, because a spear is
     * only dangerous while its holder is still running; this charge keeps
     * running. Knocking back and hurting both need a closing speed of 4 blocks
     * a second, where a spear's damage needs 4.6. Unhorsing a rider needs 9, so
     * only a charge at nearly full speed does it.
     */
    public static void charge(Properties properties) {
        properties
            .component(DataComponents.KINETIC_WEAPON, new KineticWeapon(
                CHARGE_CONTACT_COOLDOWN,
                0,
                KineticWeapon.Condition.ofAttackerSpeed(CHARGE_TICKS, 9.0F),
                KineticWeapon.Condition.ofAttackerSpeed(CHARGE_TICKS, 4.0F),
                KineticWeapon.Condition.ofRelativeSpeed(CHARGE_TICKS, 4.0F),
                0.0F,
                CHARGE_DAMAGE_PER_SPEED,
                Optional.of(SoundEvents.SPEAR_USE),
                Optional.of(SoundEvents.SPEAR_HIT)))
            .component(DataComponents.USE_EFFECTS, new UseEffects(true, true, 1.0F));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return this.charges ? CHARGE_TICKS : super.getUseDuration(stack, user);
    }

    /**
     * None, rather than the spear's: that one would pose the arm and the item
     * for a spear, and this is a sword. {@link ComboSwordClient} poses the
     * charge itself.
     */
    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return this.charges ? ItemUseAnimation.NONE : super.getUseAnimation(stack);
    }

    /**
     * Drive the charge. The game only calls this on the client for a kinetic
     * weapon (the server's tick goes to the hitting instead), and a player's
     * movement is the client's to decide anyway. The server sees the speed
     * through the movement the client reports, and that speed is what the hit
     * is made from.
     *
     * <p>On land the charge runs level, whatever the pitch, so looking up
     * doesn't launch anyone and looking down doesn't stop them; gravity is left
     * alone. In water it goes wherever they look.
     */
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int ticksRemaining) {
        if (!this.charges || !level.isClientSide() || !(entity instanceof Player player)) {
            return;
        }
        // Every client runs this for every player charging in sight, so the
        // wake is seen by everyone; only the one charging does the driving.
        wake(level, player);
        if (!player.isLocalPlayer()) {
            return;
        }
        Vec3 look = player.getLookAngle();
        if (player.isInWater()) {
            player.setDeltaMovement(look.scale(CHARGE_SPEED));
            return;
        }
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            return;   // looking straight up or down: no way is forward
        }
        Vec3 drive = flat.normalize().scale(CHARGE_SPEED);
        player.setDeltaMovement(drive.x, player.getDeltaMovement().y, drive.z);
    }

    /** Particles a tick leaves behind a charge. */
    private static final int WAKE_PER_TICK = 5;

    /**
     * A wake of water thrown up behind the charge: spray that falls away on
     * land, bubbles streaming back underwater. Spawned just behind the
     * wielder, from the feet to the chest, and sent backwards, so it trails
     * off rather than keeping pace.
     */
    private static void wake(Level level, Player player) {
        Vec3 look = player.getLookAngle();
        Vec3 back = player.isInWater() ? look.reverse()
            : new Vec3(-look.x, 0.0, -look.z);
        if (back.lengthSqr() < 1.0E-4) {
            return;
        }
        back = back.normalize();
        // across the back, square to the way they are going
        Vec3 side = new Vec3(-back.z, 0.0, back.x);
        if (side.lengthSqr() < 1.0E-4) {
            side = new Vec3(1.0, 0.0, 0.0);
        }
        side = side.normalize();
        var random = player.getRandom();
        boolean underwater = player.isUnderWater();
        for (int i = 0; i < WAKE_PER_TICK; i++) {
            double across = (random.nextDouble() - 0.5) * player.getBbWidth() * 1.6;
            double up = random.nextDouble() * player.getBbHeight() * 0.8;
            double behind = 0.4 + random.nextDouble() * 0.5;
            double x = player.getX() + back.x * behind + side.x * across;
            double y = player.getY() + back.y * behind + up;
            double z = player.getZ() + back.z * behind + side.z * across;
            double speed = 0.08 + random.nextDouble() * 0.08;
            if (underwater) {
                level.addParticle(ParticleTypes.BUBBLE, x, y, z,
                    back.x * speed, back.y * speed + 0.02, back.z * speed);
            } else {
                // Splash droplets fly and fall; they only read at a spread.
                level.addParticle(i % 2 == 0 ? ParticleTypes.SPLASH : ParticleTypes.FALLING_WATER,
                    x, y, z, back.x * speed, 0.12 + random.nextDouble() * 0.08, back.z * speed);
            }
        }
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new ComboSwordClient());
    }
}
