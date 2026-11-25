package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;

/**
 * A fishing rod made of eel, which is to say a fishing rod that bites back.
 *
 * <p>Everything about casting, reeling and catching fish is vanilla's and is
 * left alone - this extends {@link FishingRodItem}. What it adds happens on the
 * other end of the line: while the bobber has something alive on it, the line
 * carries current, and the thing on the end of it is
 * {@link HillysillyEffects#ELECTROCUTED} for as long as it stays hooked and a
 * few seconds after.
 *
 * <p>There are two of these, told apart by their {@link Charge}. The eel rod
 * itself only electrocutes. Its tungsten-titanium upgrade also jolts whatever
 * it has hooked for damage of its own, twice a second, and throws its bobber
 * twice as fast.
 *
 * <p>The shock is watched for on the player's tick rather than hooked into the
 * bobber, because the bobber is vanilla's own {@link FishingHook} - the rod
 * spawns the ordinary entity and there is nothing of ours inside it to ask.
 * {@code Player.fishing} is the line back to it, and it is public.
 *
 * <p>Each jolt costs a point of durability, so holding something in the
 * current is a real expense rather than a free lock.
 */
public class ElectricEelRod extends FishingRodItem {
    /**
     * How hard a rod's line bites.
     *
     * @param every     ticks between jolts while something is on the line
     * @param damage    what each jolt deals outright, on top of the effect; 0
     *                  for none
     * @param castSpeed how much faster than vanilla's the bobber is thrown
     */
    public record Charge(int every, float damage, double castSpeed) {
        /** The eel rod: a jolt of Electrocuted every 15 ticks, and nothing more. */
        public static final Charge EEL = new Charge(15, 0.0F, 1.0);
        /**
         * The upgrade: 10 every 10 ticks, which is 20 a second - ten hearts.
         * Ten ticks apart is exactly how long a hit keeps its target from
         * taking the same damage again, so every jolt lands in full.
         */
        public static final Charge TUNGSTEN_TITANIUM = new Charge(10, 10.0F, 2.0);
    }

    /**
     * How long one jolt's effect lasts. Longer than the gap between jolts, so
     * that a held catch stays lit rather than flickering, and long enough to
     * outlive the line being cut - letting go is not an escape.
     */
    private static final int SHOCK_TICKS = 70;
    /** What one jolt costs the rod. */
    private static final int SHOCK_WEAR = 1;

    private final Charge charge;

    public ElectricEelRod(Properties properties, Charge charge) {
        super(properties);
        this.charge = charge;
    }

    public static void register() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(ElectricEelRod::onPlayerTick);
    }

    /**
     * Vanilla's cast, then the bobber sped up. Vanilla spawns the hook inside
     * {@code use} with a fixed speed, and the hook points itself at its owner
     * as it is made, so by the time this returns the new bobber is on
     * {@code player.fishing} and can simply be pushed harder. The client learns
     * the speed from the spawn packet, which is not sent until the next tick.
     */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        boolean casting = player.fishing == null;
        InteractionResult result = super.use(level, player, hand);
        FishingHook hook = player.fishing;
        if (casting && hook != null && !level.isClientSide() && this.charge.castSpeed() != 1.0) {
            hook.setDeltaMovement(hook.getDeltaMovement().scale(this.charge.castSpeed()));
        }
        return result;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER) {
            return;
        }
        Player player = event.player();
        FishingHook hook = player.fishing;
        if (hook == null || !(hook.getHookedIn() instanceof LivingEntity caught)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)
            || !(player instanceof ServerPlayer angler)) {
            return;
        }
        // Whichever hand it is in. The hook does not remember which one cast
        // it, and an off-hand cast is a perfectly ordinary thing to do.
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof ElectricEelRod rod) {
                if (hook.tickCount % rod.charge.every() == 0) {
                    shock(level, angler, hook, caught, held, rod.charge);
                }
                return;
            }
        }
    }

    private static void shock(ServerLevel level, ServerPlayer angler, FishingHook hook,
                              LivingEntity caught, ItemStack rod, Charge charge) {
        caught.addEffect(new MobEffectInstance(
            HillysillyEffects.holderOf(HillysillyEffects.ELECTROCUTED),
            SHOCK_TICKS, 0, false, true, true), angler);
        if (charge.damage() > 0.0F) {
            // Lightning, because that is what it is, but thrown by the angler
            // down their line - so a kill is theirs, and says so.
            DamageSource jolt = new DamageSource(
                level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                    .getOrThrow(DamageTypes.LIGHTNING_BOLT),
                hook, angler);
            caught.hurtServer(level, jolt, charge.damage());
        }
        rod.hurtAndBreak(SHOCK_WEAR, level, angler, broken -> {});

        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
            caught.getX(), caught.getY() + caught.getBbHeight() * 0.6,
            caught.getZ(), 8, 0.25, 0.35, 0.25, 0.05);
        level.playSound(null, caught.getX(), caught.getY(), caught.getZ(),
            SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.35F, 1.7F);
    }
}
