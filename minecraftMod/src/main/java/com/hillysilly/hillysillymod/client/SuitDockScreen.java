package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.hub.SuitDockMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The hub's suit dock: one cyan-edged slot for the nanotech suit above the
 * player's inventory, in the hub screen's colours. See {@link SuitDockMenu}.
 */
final class SuitDockScreen extends AbstractContainerScreen<SuitDockMenu> {
    private static final int PANEL_COLOUR = 0xE00A1622;
    private static final int EDGE_COLOUR = 0xFF4FC3F7;
    private static final int SLOT_COLOUR = 0xFF141E28;
    private static final int SLOT_EDGE = 0xFF3A4654;

    SuitDockScreen(SuitDockMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("Link"),
                button -> this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,
                    SuitDockMenu.LINK_BUTTON))
            .bounds(this.leftPos + 108, this.topPos + 25, 56, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Unlink"),
                button -> this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,
                    SuitDockMenu.UNLINK_BUTTON))
            .bounds(this.leftPos + 108, this.topPos + 45, 56, 16).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(extractor, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;
        extractor.fill(x, y, x + this.imageWidth, y + this.imageHeight, PANEL_COLOUR);
        extractor.outline(x, y, this.imageWidth, this.imageHeight, EDGE_COLOUR);
        for (Slot slot : this.menu.slots) {
            boolean dock = slot.index == 0 && slot.container != this.minecraft.player.getInventory();
            extractor.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, SLOT_COLOUR);
            extractor.outline(x + slot.x - 1, y + slot.y - 1, 18, 18, dock ? EDGE_COLOUR : SLOT_EDGE);
        }
    }

    /** Light labels on the dark panel, and a line saying what the slot is for. */
    @Override
    protected void extractLabels(GuiGraphicsExtractor extractor, int mouseX, int mouseY) {
        extractor.text(this.font, this.title.copy().withStyle(ChatFormatting.AQUA), this.titleLabelX,
            this.titleLabelY, 0xFFFFFFFF, false);
        extractor.text(this.font, Component.literal("Dock your suit, then Link")
            .withStyle(ChatFormatting.GRAY), 8, 18, 0xFFFFFFFF, false);
        extractor.text(this.font, this.playerInventoryTitle.copy().withStyle(ChatFormatting.GRAY),
            this.inventoryLabelX, this.inventoryLabelY, 0xFFFFFFFF, false);
    }
}
