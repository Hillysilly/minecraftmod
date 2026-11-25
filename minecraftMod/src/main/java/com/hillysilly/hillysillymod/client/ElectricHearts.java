package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;

/**
 * Yellow hearts while you are being electrocuted.
 *
 * <p>Vanilla has exactly three of these - poisoned, withered, frozen - and no
 * way at all to add a fourth: {@code Hud.HeartType} is package private, the
 * method that picks one is private, and it reads a fixed list of effects. So
 * this does not replace the health bar, it draws over it: the same gold heart
 * blitted on top of each red one the moment the effect is on, which leaves
 * the ordinary HUD completely untouched the rest of the time.
 *
 * <p>The cost of drawing over rather than replacing is that the positions have
 * to be worked out twice, and the copy has to agree with vanilla's to the
 * pixel. Everything below mirrors {@code Hud.extractPlayerHealth} and
 * {@code extractHearts} deliberately and in the same order - including the
 * low-health jitter, which is why {@code tickCount} is access-transformed:
 * the jitter comes out of a random reseeded from it every frame, and a copy
 * that seeds differently would shake against the hearts underneath instead of
 * with them.
 */
final class ElectricHearts implements net.minecraftforge.client.gui.overlay.ForgeLayer {
    private static final Identifier LAYER =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "electrocuted_hearts");
    private static final Identifier FULL =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hud/heart/electrocuted_full");
    private static final Identifier HALF =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hud/heart/electrocuted_half");
    private static final Identifier HARDCORE_FULL = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "hud/heart/electrocuted_hardcore_full");
    private static final Identifier HARDCORE_HALF = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "hud/heart/electrocuted_hardcore_half");

    /** Vanilla's own layout constants; see the class note. */
    private static final int HALF_BAR = 91;
    private static final int BAR_BOTTOM = 39;
    private static final int HEART_PITCH = 8;
    private static final int HEART_SIZE = 9;
    private static final int PER_ROW = 10;
    /**
     * Deliberately an int. Vanilla multiplies its tick count by this as an
     * int and only widens the result to seed with, so the product wraps after
     * about six minutes of world time - and a long here would not wrap, which
     * would put the overlay's shake out of step with the hearts' for the rest
     * of the session.
     */
    private static final int JITTER_SEED = 312871;

    /** Its own, seeded exactly as the HUD seeds its own each frame. */
    private final RandomSource jitter = RandomSource.create();

    static void register() {
        AddGuiOverlayLayersEvent.BUS.addListener(ElectricHearts::onAddLayers);
    }

    private static void onAddLayers(AddGuiOverlayLayersEvent event) {
        // Directly above the hearts, so it covers them and nothing else -
        // armour, food and the hotbar all keep drawing over it. The stack has
        // to be named: the hearts live in the hotbar cluster, not the root,
        // and the new layer's name comes before the one it is placed against.
        // Until 2026-10-03 both were wrong, and Forge logged "Expected layer
        // hillysillymod:electrocuted_hearts was not found" and drew nothing.
        event.getLayeredDraw().addAbove(ForgeLayeredDraw.HOTBAR_AND_DECOS, LAYER,
            ForgeLayeredDraw.HEALTH_BAR, new ElectricHearts());
    }

    @Override
    public void extract(GuiGraphicsExtractor extractor, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || !HillysillyEffects.isElectrocuted(player)) {
            return;
        }
        // No check for a hidden GUI: this layer sits inside the same stack as
        // the health bar, so whatever hides that hides this with it.
        Hud hud = client.gui.hud;

        int health = Mth.ceil(player.getHealth());
        if (health <= 0) {
            return;
        }
        int absorption = Mth.ceil(player.getAbsorptionAmount());
        // Vanilla takes the larger of the attribute and its own smoothed
        // display health; health can never exceed the attribute, so the two
        // agree and the private field is not worth reaching for.
        float maxHealth = Math.max((float) player.getAttributeValue(Attributes.MAX_HEALTH),
            health);
        int rows = Mth.ceil((maxHealth + absorption) / 2.0F / PER_ROW);
        int rowHeight = Math.max(10 - (rows - 2), 3);

        int left = extractor.guiWidth() / 2 - HALF_BAR;
        int top = extractor.guiHeight() - BAR_BOTTOM;

        // The heart that lifts while Regeneration is running, and the shake
        // at two hearts or fewer. Both are vanilla's, reproduced rather than
        // approximated - an overlay that is one pixel out reads as a glitch.
        int lifted = player.hasEffect(MobEffects.REGENERATION)
            ? hud.tickCount % Mth.ceil(maxHealth + 5.0F) : -1;
        boolean shaking = health + absorption <= 4;
        this.jitter.setSeed(hud.tickCount * JITTER_SEED);

        boolean hardcore = player.level().getLevelData().isHardcore();
        int maxHalfHearts = Mth.ceil(maxHealth / 2.0);
        int absorptionHalfHearts = Mth.ceil(absorption / 2.0);

        // Downward, because vanilla draws downward and the jitter is drawn
        // from the same sequence in the same order.
        for (int i = maxHalfHearts + absorptionHalfHearts - 1; i >= 0; i--) {
            int x = left + (i % PER_ROW) * HEART_PITCH;
            int y = top - (i / PER_ROW) * rowHeight;
            if (shaking) {
                y += this.jitter.nextInt(2);
            }
            if (i < maxHalfHearts && i == lifted) {
                y -= 2;
            }
            // Absorption hearts are vanilla's own yellow already, and are not
            // this effect's to recolour.
            if (i >= maxHalfHearts) {
                continue;
            }
            int half = i * 2;
            if (half >= health) {
                continue;
            }
            boolean isHalf = half + 1 == health;
            extractor.blitSprite(RenderPipelines.GUI_TEXTURED,
                sprite(hardcore, isHalf), x, y, HEART_SIZE, HEART_SIZE);
        }
    }

    private static Identifier sprite(boolean hardcore, boolean half) {
        if (hardcore) {
            return half ? HARDCORE_HALF : HARDCORE_FULL;
        }
        return half ? HALF : FULL;
    }
}
