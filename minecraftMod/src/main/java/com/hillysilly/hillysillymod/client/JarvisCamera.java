package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.jarvis.JarvisVision;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Takes Jarvis's screenshots on the owner's own game (see
 * {@code jarvis/JarvisVision} for the server half).
 *
 * <p>There is no second camera to render from, so this borrows the real one
 * for about half a second: an invisible client-only {@link Marker} is put at
 * the spot, made the camera entity, first person, with the HUD hidden. A few
 * ticks are let pass so the chunk sections around the new viewpoint are
 * sorted and drawn, then the main render target is read back, and the view,
 * camera mode and HUD are put back as they were. The player sees their view
 * jump there and back.
 *
 * <p>Only what this client has loaded can be drawn, which is why the server
 * keeps shots near the player and this side checks the distance again.
 */
final class JarvisCamera {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Ticks at the new viewpoint before the frame is taken. */
    private static final int SETTLE_TICKS = 10;
    /**
     * A readback that has not come back after this has failed somewhere.
     * Not a limit on Jarvis: the copy takes a frame, so this only catches a
     * frame lost by the graphics driver, which would otherwise hang the shot.
     */
    private static final int CAPTURE_PATIENCE = 100;
    /** A little over the server's own limit, which is the real one. */
    private static final double MAX_DISTANCE = 72.0;
    /** Wider frames are scaled down: Claude sees no more detail, and it costs tokens. */
    private static final int MAX_WIDTH = 768;

    private static final Deque<JarvisVision.Shot> QUEUE = new ArrayDeque<>();

    private static JarvisVision.Shot current;
    private static int ticks;
    private static Marker camera;
    private static Entity previousCamera;
    private static CameraType previousType;
    private static boolean hidHud;
    private static boolean capturing;

    private JarvisCamera() {}

    static void register() {
        // Shots arrive on the main thread (consumerMainThread), as ticks run.
        JarvisVision.setClientHandler(QUEUE::add);
        TickEvent.ClientTickEvent.Post.BUS.addListener(JarvisCamera::onTick);
    }

    private static void onTick(TickEvent.ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (capturing) {
            if (++ticks > CAPTURE_PATIENCE) {
                restore(client);
                fail("the frame never came back from the graphics card");
            }
            return;
        }
        if (current == null) {
            current = QUEUE.poll();
            ticks = 0;
            if (current == null) {
                return;
            }
        }
        LocalPlayer player = client.player;
        ClientLevel level = client.level;
        if (player == null || level == null) {
            restore(client);
            fail("the player is not in a world");
            return;
        }

        if (camera == null) {
            Vec3 spot = new Vec3(current.x(), current.y(), current.z());
            if (player.position().distanceTo(spot) > MAX_DISTANCE) {
                fail("that spot is too far from the player to render");
                return;
            }
            if (client.gui.screen() != null) {
                return; // waits, however long, for the menu to close: it would be in the picture
            }
            camera = new Marker(EntityTypes.MARKER, level);
            camera.snapTo(current.x(), current.y(), current.z(), current.yaw(), current.pitch());
            camera.setOldPosAndRot();
            previousCamera = client.getCameraEntity();
            previousType = client.options.getCameraType();
            client.options.setCameraType(CameraType.FIRST_PERSON);
            client.setCameraEntity(camera);
            hidHud = !client.gui.hud.isHidden();
            if (hidHud) {
                client.gui.hud.toggle();
            }
            ticks = 0;
            return;
        }

        if (++ticks < SETTLE_TICKS) {
            return;
        }
        capturing = true;
        ticks = 0;
        int id = current.id();
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            if (current == null || current.id() != id) {
                image.close(); // came back after this shot was given up on
                return;
            }
            restore(client);
            deliver(id, image);
        });
    }

    /** The view, camera mode and HUD as they were, and the next shot free to start. */
    private static void restore(Minecraft client) {
        if (camera != null) {
            Entity back = previousCamera != null && !previousCamera.isRemoved()
                ? previousCamera : client.player;
            if (back != null) {
                client.setCameraEntity(back);
            }
            if (previousType != null) {
                client.options.setCameraType(previousType);
            }
            if (hidHud && client.gui.hud.isHidden()) {
                client.gui.hud.toggle();
            }
        }
        camera = null;
        previousCamera = null;
        previousType = null;
        hidHud = false;
        capturing = false;
    }

    private static void deliver(int id, NativeImage image) {
        current = null;
        try (image) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width > MAX_WIDTH) {
                height = Math.max(1, height * MAX_WIDTH / width);
                width = MAX_WIDTH;
            }
            try (NativeImage scaled = new NativeImage(width, height, false)) {
                image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), scaled);
                // NativeImage writes PNG only to a file
                Path file = Files.createTempFile("jarvis", ".png");
                try {
                    scaled.writeToFile(file);
                    JarvisVision.reply(id, Files.readAllBytes(file), null);
                } finally {
                    Files.deleteIfExists(file);
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Jarvis screenshot failed", e);
            JarvisVision.reply(id, null, "the screenshot could not be encoded");
        }
    }

    private static void fail(String reason) {
        if (current != null) {
            JarvisVision.reply(current.id(), null, reason);
        }
        current = null;
        ticks = 0;
    }
}
