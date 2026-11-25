package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.jarvis.JarvisSettings;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;

/**
 * The suit interface: Jarvis's settings, on a key (U by default) while the
 * arc reactor is worn. Every change is saved and sent at once (see
 * {@link JarvisSettings}), so there is nothing to confirm; Done just closes it.
 */
final class JarvisSuitScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key." + HillysillyMod.MODID + ".jarvis_suit",
        InputConstants.KEY_U, KeyMapping.Category.GAMEPLAY);

    private static final Identifier CORE =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hud/jarvis/core");

    private static final int PANEL_WIDTH = 240;
    private static final int PANEL_HEIGHT = 178;
    private static final int ROW_WIDTH = 200;
    private static final int PANEL_COLOUR = 0xD00A1622;
    private static final int EDGE_COLOUR = 0xFF4FC3F7;

    private JarvisSettings settings = JarvisSettings.local();

    private JarvisSuitScreen() {
        super(Component.literal("J.A.R.V.I.S."));
    }

    static void register() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> event.register(OPEN));
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> {
            Minecraft client = Minecraft.getInstance();
            while (OPEN.consumeClick()) {
                if (client.player == null || client.gui.screen() != null) {
                    continue;
                }
                if (NanotechSuit.wearing(client.player)) {
                    client.gui.setScreen(new JarvisSuitScreen());
                } else {
                    client.player.sendOverlayMessage(Component.literal(
                        "Put on the arc reactor to reach Jarvis").withStyle(ChatFormatting.GRAY));
                }
            }
        });
        // the server only knows a player's settings once their game says
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> JarvisSettings.sendToServer());
    }

    @Override
    protected void init() {
        int x = (this.width - ROW_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        addRenderableWidget(CycleButton.<String>builder(JarvisSuitScreen::modelName, settings.model())
            .withValues(JarvisSettings.MODELS)
            .create(x, top + 40, ROW_WIDTH, 20, Component.literal("Model"),
                (button, model) -> apply(settings.withModel(model))));

        addRenderableWidget(new FightSlider(x, top + 64, settings.fightSeconds()));

        addRenderableWidget(CycleButton.onOffBuilder(settings.pushToTalk())
            .create(x, top + 88, ROW_WIDTH, 20, Component.literal("Push to talk ("
                    + JarvisVoiceClient.TALK.getTranslatedKeyMessage().getString() + ")"),
                (button, on) -> apply(settings.withPushToTalk(on))));

        addRenderableWidget(CycleButton.onOffBuilder(settings.hudLight())
            .create(x, top + 112, ROW_WIDTH, 20, Component.literal("HUD light"),
                (button, on) -> apply(settings.withHudLight(on))));

        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(x, top + 146, ROW_WIDTH, 20)
            .build());
    }

    private void apply(JarvisSettings changed) {
        settings = changed;
        JarvisSettings.update(changed, this.minecraft != null && this.minecraft.player != null);
    }

    private static Component modelName(String model) {
        return Component.literal(switch (model) {
            case "opus" -> "Opus (sharpest, slowest)";
            case "sonnet" -> "Sonnet (balanced)";
            case "haiku" -> "Haiku (quickest)";
            default -> "Claude Code default";
        });
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(extractor, mouseX, mouseY, partialTick);
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        extractor.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, PANEL_COLOUR);
        extractor.outline(left, top, PANEL_WIDTH, PANEL_HEIGHT, EDGE_COLOUR);
        // a rule under the title, the way a visor readout is divided
        extractor.fill(left + 12, top + 33, left + PANEL_WIDTH - 12, top + 34, EDGE_COLOUR & 0x80FFFFFF);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(extractor, mouseX, mouseY, partialTick);
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        extractor.blitSprite(RenderPipelines.GUI_TEXTURED, CORE, left + 12, top + 9, 14, 14);
        extractor.text(this.font, Component.literal("J.A.R.V.I.S.").withStyle(ChatFormatting.AQUA,
            ChatFormatting.BOLD), left + 32, top + 9, 0xFFFFFFFF);
        extractor.text(this.font, Component.literal("Suit interface").withStyle(ChatFormatting.GRAY),
            left + 32, top + 20, 0xFFFFFFFF);
        extractor.text(this.font, Component.literal("Saved as you change it")
                .withStyle(ChatFormatting.DARK_GRAY),
            left + PANEL_WIDTH - 12 - this.font.width("Saved as you change it"), top + 20, 0xFFFFFFFF);
    }

    /** Fight assist time, a whole number of seconds. */
    private final class FightSlider extends AbstractSliderButton {
        private static final int SPAN = JarvisSettings.MAX_FIGHT_SECONDS - JarvisSettings.MIN_FIGHT_SECONDS;

        FightSlider(int x, int y, int seconds) {
            super(x, y, ROW_WIDTH, 20, Component.empty(),
                (seconds - JarvisSettings.MIN_FIGHT_SECONDS) / (double) SPAN);
            updateMessage();
        }

        private int seconds() {
            return JarvisSettings.MIN_FIGHT_SECONDS + (int) Math.round(this.value * SPAN);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("Fight assist: " + seconds() + " s"));
        }

        @Override
        protected void applyValue() {
            if (seconds() != settings.fightSeconds()) {
                apply(settings.withFightSeconds(seconds()));
            }
        }
    }
}
