package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.blueprint.BlueprintTableMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The blueprint table, drawn as a blueprint: a blue sheet with a faint grid,
 * white-lined slots, and an arrow from the item and paper to the print.
 */
final class BlueprintTableScreen extends AbstractContainerScreen<BlueprintTableMenu> {
    private static final int SHEET = 0xF01D3F7A;
    private static final int GRID = 0x30FFFFFF;
    private static final int LINE = 0xFFE8F1FF;
    private static final int LINE_DIM = 0x99E8F1FF;
    private static final int SLOT = 0xFF173563;

    BlueprintTableScreen(BlueprintTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(extractor, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;
        extractor.fill(x, y, x + this.imageWidth, y + this.imageHeight, SHEET);
        // the drafting grid, every eight pixels
        for (int gx = 8; gx < this.imageWidth; gx += 8) {
            extractor.fill(x + gx, y + 1, x + gx + 1, y + this.imageHeight - 1, GRID);
        }
        for (int gy = 8; gy < this.imageHeight; gy += 8) {
            extractor.fill(x + 1, y + gy, x + this.imageWidth - 1, y + gy + 1, GRID);
        }
        extractor.outline(x, y, this.imageWidth, this.imageHeight, LINE);
        extractor.outline(x + 2, y + 2, this.imageWidth - 4, this.imageHeight - 4, LINE_DIM);

        for (Slot slot : this.menu.slots) {
            extractor.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, SLOT);
            extractor.outline(x + slot.x - 1, y + slot.y - 1, 18, 18, slot.index == 0 && slot.y == 36 ? LINE
                : LINE_DIM);
        }
        // the result gets a heavier frame
        extractor.outline(x + 120, y + 31, 26, 26, LINE);

        // an arrow from the inputs to the print
        int ax = x + 62;
        int ay = y + 43;
        extractor.fill(ax, ay, ax + 44, ay + 2, LINE);
        for (int i = 0; i < 6; i++) {
            extractor.fill(ax + 44 + i, ay - 5 + i, ax + 45 + i, ay + 7 - i, LINE);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor extractor, int mouseX, int mouseY) {
        extractor.text(this.font, this.title, this.titleLabelX, this.titleLabelY, LINE, false);
        extractor.text(this.font, Component.literal("item"), 56, 28, LINE_DIM, false);
        extractor.text(this.font, Component.literal("paper"), 56, 52, LINE_DIM, false);
        extractor.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, LINE, false);
    }
}
