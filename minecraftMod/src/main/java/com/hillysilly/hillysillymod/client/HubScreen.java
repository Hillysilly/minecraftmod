package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.hub.DroneMode;
import com.hillysilly.hillysillymod.hub.HubSync;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * A network block's screen, in one of two views (see {@link HubSync.View}):
 *
 * <ul>
 *   <li>The Network Controller's: the network's name and owner, its allies on
 *       the left, a summary of its drones on the right.</li>
 *   <li>A Network Drone Hub's: storage on the left (deposit, deploy, take,
 *       recall all), the drones on the right, each with its mode.</li>
 * </ul>
 *
 * <p>It shows a {@link HubSync.Snapshot} and sends an edit per button; the
 * server answers every edit with a fresh snapshot, which rebuilds the screen
 * in the view it already has. So what is on screen is always what the server
 * holds, and a button a player may not use (the owner's, for an ally) is
 * simply not drawn.
 */
final class HubScreen extends Screen {
    private static final int PANEL_WIDTH = 360;
    private static final int PANEL_HEIGHT = 210;
    private static final int ROWS = 4;
    private static final int PANEL_COLOUR = 0xD00A1622;
    private static final int EDGE_COLOUR = 0xFF4FC3F7;

    private final HubSync.View view;
    private HubSync.Snapshot snapshot;
    private EditBox renameBox;
    private EditBox allyBox;

    private HubScreen(HubSync.Snapshot snapshot) {
        super(Component.literal(snapshot.name()));
        this.snapshot = snapshot;
        this.view = snapshot.view();
    }

    static void register() {
        HubSync.setClientHandler(snapshot -> {
            Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() instanceof HubScreen open
                && open.snapshot.network().equals(snapshot.network())) {
                open.snapshot = snapshot; // a refresh: same view
                open.rebuildWidgets();
            } else if (client.gui.screen() == null) {
                client.gui.setScreen(new HubScreen(snapshot));
            }
        });
    }

    private int left() {
        return (this.width - PANEL_WIDTH) / 2;
    }

    private int top() {
        return (this.height - PANEL_HEIGHT) / 2;
    }

    /** The text baseline of row i in either column. */
    private int rowY(int i) {
        return top() + 76 + i * 20;
    }

    private void send(HubSync.Action action, UUID target, String text, DroneMode mode) {
        HubSync.edit(this.snapshot.network(), action, target, text, mode);
    }

    @Override
    protected void init() {
        if (this.view == HubSync.View.CONTROLLER) {
            initController();
        } else {
            initDrones();
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(left() + PANEL_WIDTH / 2 - 50, top() + PANEL_HEIGHT - 26, 100, 20).build());
    }

    private void initController() {
        int left = left();
        int top = top();
        boolean owner = this.snapshot.viewerIsOwner();
        if (!owner) {
            return;
        }
        this.renameBox = addRenderableWidget(new EditBox(this.font, left + 12, top + 30, 240, 18,
            Component.literal("Network name")));
        this.renameBox.setMaxLength(32);
        this.renameBox.setValue(this.snapshot.name());
        addRenderableWidget(Button.builder(Component.literal("Rename"),
                button -> send(HubSync.Action.RENAME, null, this.renameBox.getValue(), null))
            .bounds(left + 258, top + 29, 90, 20).build());

        List<HubSync.Member> allies = this.snapshot.allies();
        for (int i = 0; i < Math.min(ROWS, allies.size()); i++) {
            HubSync.Member ally = allies.get(i);
            addRenderableWidget(Button.builder(Component.literal("Remove"),
                    button -> send(HubSync.Action.REMOVE_ALLY, ally.id(), null, null))
                .bounds(left + 112, rowY(i) - 5, 52, 18).build());
        }
        this.allyBox = addRenderableWidget(new EditBox(this.font, left + 12, top + 160, 110, 18,
            Component.literal("Player name")));
        this.allyBox.setMaxLength(16);
        this.allyBox.setHint(Component.literal("player name").withStyle(ChatFormatting.DARK_GRAY));
        addRenderableWidget(Button.builder(Component.literal("Add"),
                button -> send(HubSync.Action.ADD_ALLY, null, this.allyBox.getValue(), null))
            .bounds(left + 126, top + 159, 38, 20).build());
    }

    private void initDrones() {
        int left = left();
        int top = top();

        // Storage, the left column: drones kept in the network, not flying.
        addRenderableWidget(Button.builder(Component.literal("Deposit drones"),
                button -> send(HubSync.Action.DEPOSIT, null, null, null))
            .bounds(left + 12, rowY(1) - 5, 152, 18).build());
        Button deploy = addRenderableWidget(Button.builder(Component.literal("Deploy one"),
                button -> send(HubSync.Action.DEPLOY, null, null, null))
            .bounds(left + 12, rowY(2) - 5, 74, 18).build());
        Button take = addRenderableWidget(Button.builder(Component.literal("Take one"),
                button -> send(HubSync.Action.WITHDRAW, null, null, null))
            .bounds(left + 90, rowY(2) - 5, 74, 18).build());
        deploy.active = take.active = this.snapshot.stored() > 0;
        Button recall = addRenderableWidget(Button.builder(Component.literal("Recall all to inventory"),
                button -> send(HubSync.Action.RECALL_ALL, null, null, null))
            .bounds(left + 12, rowY(3) - 5, 152, 18).build());
        recall.active = !this.snapshot.drones().isEmpty();

        // The drones, the right column: each with its mode and a way to forget it.
        List<HubSync.Drone> drones = this.snapshot.drones();
        for (int i = 0; i < Math.min(ROWS, drones.size()); i++) {
            HubSync.Drone drone = drones.get(i);
            addRenderableWidget(CycleButton.<DroneMode>builder(mode -> Component.literal(mode.label), drone.mode())
                .withValues(DroneMode.values())
                .displayOnlyValue()
                .create(left + 196, rowY(i) - 5, 100, 18, Component.literal("Mode"),
                    (button, mode) -> send(HubSync.Action.SET_MODE, drone.id(), null, mode)));
            addRenderableWidget(Button.builder(Component.literal("Forget"),
                    button -> send(HubSync.Action.FORGET_DRONE, drone.id(), null, null))
                .bounds(left + 300, rowY(i) - 5, 48, 18).build());
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(extractor, mouseX, mouseY, partialTick);
        int left = left();
        int top = top();
        extractor.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, PANEL_COLOUR);
        extractor.outline(left, top, PANEL_WIDTH, PANEL_HEIGHT, EDGE_COLOUR);
        // the rule between the columns
        extractor.fill(left + 176, top + 56, left + 177, top + PANEL_HEIGHT - 32, EDGE_COLOUR & 0x80FFFFFF);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(extractor, mouseX, mouseY, partialTick);
        int left = left();
        int top = top();
        HubSync.Snapshot s = this.snapshot;

        String heading = this.view == HubSync.View.CONTROLLER ? s.name() : "Drone Hub · " + s.name();
        extractor.text(this.font, Component.literal(heading).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
            left + 12, top + 9, 0xFFFFFFFF);
        extractor.text(this.font, Component.literal("Owner: " + s.ownerName() + "   ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal("Always active").withStyle(ChatFormatting.GREEN)), left + 12, top + 19,
            0xFFFFFFFF);

        if (this.view == HubSync.View.CONTROLLER) {
            renderController(extractor, s, left, top);
        } else {
            renderDrones(extractor, s, left, top, mouseX, mouseY);
        }
    }

    private void renderController(GuiGraphicsExtractor extractor, HubSync.Snapshot s, int left, int top) {
        extractor.text(this.font, Component.literal("Allies").withStyle(ChatFormatting.AQUA),
            left + 12, top + 60, 0xFFFFFFFF);
        if (s.allies().isEmpty()) {
            extractor.text(this.font, Component.literal("No allies yet").withStyle(ChatFormatting.DARK_GRAY),
                left + 12, rowY(0), 0xFFFFFFFF);
        }
        for (int i = 0; i < Math.min(ROWS, s.allies().size()); i++) {
            extractor.text(this.font, s.allies().get(i).name(), left + 12, rowY(i), 0xFFFFFFFF);
        }
        more(extractor, s.allies().size(), left + 52);
        if (!s.viewerIsOwner()) {
            extractor.text(this.font, Component.literal("Only the owner changes allies")
                .withStyle(ChatFormatting.DARK_GRAY), left + 12, top + 165, 0xFFFFFFFF);
        }

        extractor.text(this.font, Component.literal("Network").withStyle(ChatFormatting.AQUA),
            left + 188, top + 60, 0xFFFFFFFF);
        line(extractor, "Drones out", s.drones().size(), left + 188, rowY(0));
        line(extractor, "Drones stored", s.stored(), left + 188, rowY(1));
        line(extractor, "Controllers", s.hubs(), left + 188, rowY(2));
        extractor.text(this.font, Component.literal("Drones: a Network Drone Hub")
            .withStyle(ChatFormatting.DARK_GRAY), left + 188, top + 150, 0xFFFFFFFF);
        extractor.text(this.font, Component.literal("Jarvis: a Network Suit Station")
            .withStyle(ChatFormatting.DARK_GRAY), left + 188, top + 162, 0xFFFFFFFF);
    }

    private void renderDrones(GuiGraphicsExtractor extractor, HubSync.Snapshot s, int left, int top,
                              int mouseX, int mouseY) {
        extractor.text(this.font, Component.literal("Storage").withStyle(ChatFormatting.AQUA),
            left + 12, top + 60, 0xFFFFFFFF);
        line(extractor, "Stored", s.stored(), left + 12, rowY(0));
        extractor.text(this.font, Component.literal("Link a drone: right-click")
            .withStyle(ChatFormatting.DARK_GRAY), left + 12, top + 160, 0xFFFFFFFF);
        extractor.text(this.font, Component.literal("this hub with it").withStyle(ChatFormatting.DARK_GRAY),
            left + 12, top + 170, 0xFFFFFFFF);

        extractor.text(this.font, Component.literal("Drones out").withStyle(ChatFormatting.AQUA),
            left + 188, top + 60, 0xFFFFFFFF);
        if (s.drones().isEmpty()) {
            extractor.text(this.font, Component.literal("None flying").withStyle(ChatFormatting.DARK_GRAY),
                left + 188, rowY(0), 0xFFFFFFFF);
        }
        for (int i = 0; i < Math.min(ROWS, s.drones().size()); i++) {
            extractor.text(this.font, Component.literal("#" + (i + 1)).withStyle(ChatFormatting.WHITE),
                left + 182, rowY(i), 0xFFFFFFFF);
            if (isHoveringRow(mouseX, mouseY, i)) {
                // where that drone is, under the column
                extractor.text(this.font, Component.literal("Drone #" + (i + 1) + ": " + s.drones().get(i).where())
                    .withStyle(ChatFormatting.GRAY), left + 188, top + 160, 0xFFFFFFFF);
            }
        }
        more(extractor, s.drones().size(), left + 248);
    }

    private void line(GuiGraphicsExtractor extractor, String label, int value, int x, int y) {
        extractor.text(this.font, Component.literal(label + ": ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(String.valueOf(value)).withStyle(ChatFormatting.WHITE)), x, y, 0xFFFFFFFF);
    }

    private boolean isHoveringRow(int mouseX, int mouseY, int i) {
        int y = rowY(i) - 5;
        return mouseX >= left() + 180 && mouseX <= left() + PANEL_WIDTH - 8 && mouseY >= y && mouseY < y + 18;
    }

    /** Beside the column's heading, so it never collides with the rows. */
    private void more(GuiGraphicsExtractor extractor, int count, int x) {
        if (count > ROWS) {
            extractor.text(this.font, Component.literal("+" + (count - ROWS) + " more")
                .withStyle(ChatFormatting.DARK_GRAY), x, top() + 60, 0xFFFFFFFF);
        }
    }
}
