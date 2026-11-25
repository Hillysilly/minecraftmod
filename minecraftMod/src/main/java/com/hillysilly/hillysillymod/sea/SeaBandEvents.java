package com.hillysilly.hillysillymod.sea;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;

/**
 * The half of a depth band that is not rendering.
 *
 * <p>Fog is the client's business and lives in {@code client/SeaFog}. What is
 * left is the warden's darkness, which is a real mob effect and so has to be
 * applied by the server for anyone to see it.
 *
 * <p>The effect is re-granted every tick rather than applied once, which is the
 * same trick the set bonuses use: swimming up out of the abyss simply stops the
 * renewal and the darkness lapses on its own a moment later. Nothing has to
 * notice the player leaving.
 */
public final class SeaBandEvents {
    /**
     * How long each grant lasts. Long enough that the pulse does not stutter
     * between ticks, short enough that it is gone almost as soon as you climb
     * out of the band that caused it.
     */
    private static final int DARKNESS_TICKS = 40;

    private SeaBandEvents() {}

    public static void register() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(SeaBandEvents::onPlayerTick);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER) {
            return;
        }
        Player player = event.player();
        SeaView band = SeaBands.around(player);
        if (band == null || !band.darkness()) {
            return;
        }
        // Ambient, with no particles and no icon: this is a property of where
        // the player is, not something that was done to them, and an effect
        // icon counting down would say otherwise.
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS,
            DARKNESS_TICKS, 0, true, false, false));
    }
}
