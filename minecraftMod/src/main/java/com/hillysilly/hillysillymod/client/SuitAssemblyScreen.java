package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.blueprint.SuitAssemblyMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The Suit Assembly Station's screen, in the station's own titanium and
 * gold: a crafting table's layout, grid on the left, result on the right.
 */
final class SuitAssemblyScreen extends AbstractContainerScreen<SuitAssemblyMenu> {
    private static final int PANEL = 0xF0302F2B;
    private static final int TRIM = 0xFFBFA463;
    private static final int HIGHLIGHT = 0xFFB2E8A5;
    private static final int SLOT = 0xFF1F1F1B;
    private static final int TEXT = 0xFFFFF3C4;

    SuitAssemblyScreen(SuitAssemblyMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(extractor, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;
        extractor.fill(x, y, x + this.imageWidth, y + this.imageHeight, PANEL);
        extractor.outline(x, y, this.imageWidth, this.imageHeight, TRIM);
        extractor.fill(x + 1, y + 1, x + this.imageWidth - 1, y + 2, HIGHLIGHT);
        for (Slot slot : this.menu.slots) {
            extractor.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, SLOT);
            extractor.outline(x + slot.x - 1, y + slot.y - 1, 18, 18, 0xFF4A4A44);
        }
        extractor.outline(x + 28, y + 15, 58, 58, TRIM);        // the grid
        extractor.outline(x + 119, y + 30, 26, 26, TRIM);       // the result
        int ax = x + 92;                                         // the arrow
        int ay = y + 42;
        extractor.fill(ax, ay, ax + 18, ay + 2, TRIM);
        for (int i = 0; i < 5; i++) {
            extractor.fill(ax + 18 + i, ay - 4 + i, ax + 19 + i, ay + 6 - i, TRIM);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor extractor, int mouseX, int mouseY) {
        extractor.text(this.font, this.title, this.titleLabelX, this.titleLabelY, TEXT, false);
        extractor.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, TEXT, false);
    }
}
