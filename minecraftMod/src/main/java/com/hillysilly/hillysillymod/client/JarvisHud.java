package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.jarvis.JarvisSettings;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayer;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import org.joml.Matrix3x2fStack;

/**
 * Jarvis's light: a blue circle in the top-left corner that breathes while
 * the arc reactor is worn, the same condition the server uses to decide
 * whether Jarvis is listening (see {@code jarvis/JarvisNetwork}). Full
 * brightness with the suit deployed, dimmed with it stowed.
 *
 * <p>Two hand-drawn sprites under {@code hud/jarvis/}, both 64 px so they stay
 * smooth at any GUI scale: a solid core that brightens a little, and a soft
 * glow behind it that swells and fades. The glow is scaled through the pose
 * rather than by blitting at a different size, because whole-pixel sizes
 * step visibly and make the centre wobble.
 */
final class JarvisHud implements ForgeLayer {
    private static final Identifier LAYER =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "jarvis");
    private static final Identifier CORE =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hud/jarvis/core");
    private static final Identifier GLOW =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hud/jarvis/glow");

    /** Gap from the screen corner to the core's edge, in GUI pixels. */
    private static final int MARGIN = 8;
    private static final int CORE_SIZE = 14;
    private static final int GLOW_SIZE = 28;
    /** How bright the light is while the suit is stowed, against deployed. */
    private static final float STOWED_STRENGTH = 0.45F;
    /** One breath, in milliseconds. */
    private static final float PERIOD = 2400.0F;
    /** One breath while push to talk is held: quick, so it reads as listening. */
    private static final float LISTENING_PERIOD = 500.0F;

    static void register() {
        AddGuiOverlayLayersEvent.BUS.addListener(JarvisHud::onAddLayers);
    }

    private static void onAddLayers(AddGuiOverlayLayersEvent event) {
        // Last in the pre-sleep stack: hidden with the rest of the HUD on F1,
        // and still under chat, which is where Jarvis's answers appear.
        event.getLayeredDraw().addAbove(ForgeLayeredDraw.PRE_SLEEP_STACK, LAYER,
            ForgeLayeredDraw.BOSS_OVERLAY, new JarvisHud());
    }

    @Override
    public void extract(GuiGraphicsExtractor extractor, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || !NanotechSuit.wearing(player) || !JarvisSettings.local().hudLight()
            || client.debugEntries.isOverlayVisible()) {
            // the debug screen's text starts in the same corner
            return;
        }
        // Jarvis listens whenever the reactor is worn; with the suit stowed
        // the light stays, dimmed, so it still says he can hear you.
        boolean listening = JarvisVoiceClient.recording();
        float strength = listening || NanotechSuit.deployed(player) ? 1.0F : STOWED_STRENGTH;
        float period = listening ? LISTENING_PERIOD : PERIOD;

        // 0 at the bottom of a breath, 1 at the top
        float breath = 0.5F - 0.5F * Mth.cos(Util.getMillis() % (long) period
            / period * Mth.TWO_PI);
        float centre = MARGIN + CORE_SIZE / 2.0F;

        Matrix3x2fStack pose = extractor.pose();
        pose.pushMatrix();
        pose.translate(centre, centre);
        pose.scale(0.85F + 0.35F * breath);
        extractor.blitSprite(RenderPipelines.GUI_TEXTURED, GLOW,
            -GLOW_SIZE / 2, -GLOW_SIZE / 2, GLOW_SIZE, GLOW_SIZE,
            argb(strength * (0.35F + 0.55F * breath)));
        pose.popMatrix();

        extractor.blitSprite(RenderPipelines.GUI_TEXTURED, CORE,
            MARGIN, MARGIN, CORE_SIZE, CORE_SIZE, argb(strength * (0.75F + 0.25F * breath)));
    }

    /** White, so the sprite keeps its own colour, at the given opacity. */
    private static int argb(float alpha) {
        return Mth.floor(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | 0xFFFFFF;
    }
}
