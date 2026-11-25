package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.jarvis.JarvisSettings;
import com.hillysilly.hillysillymod.jarvis.JarvisVoice;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * Push to talk for Jarvis: hold the key (B by default) while wearing the arc
 * reactor, speak, let go. The recording goes to the server
 * ({@code jarvis/JarvisVoice}), the bridge turns it into text, and Jarvis
 * answers it like a typed line.
 *
 * <p>The microphone is read through OpenAL's capture device, which the game
 * already ships for its sound, so nothing new is needed on the client. It is
 * opened when the key goes down and closed when it comes up, so the
 * microphone is only ever live while the key is held. Samples are drained
 * every tick into memory; the device keeps a second of buffer, far more than
 * one tick needs.
 */
final class JarvisVoiceClient {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final KeyMapping TALK = new KeyMapping("key." + HillysillyMod.MODID + ".jarvis_talk",
        InputConstants.KEY_B, KeyMapping.Category.GAMEPLAY);

    /** Shorter than this is a tap of the key, not something said. */
    private static final int MIN_BYTES = JarvisVoice.RATE * 2 * 3 / 10;
    private static final int MAX_BYTES = JarvisVoice.RATE * 2 * JarvisVoice.MAX_SECONDS;

    private static long device;
    private static ByteArrayOutputStream recording;
    /** Set after a recording ends while the key is still down, until it is let go. */
    private static boolean waitForRelease;

    private JarvisVoiceClient() {}

    static void register() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> event.register(TALK));
        TickEvent.ClientTickEvent.Post.BUS.addListener(JarvisVoiceClient::onTick);
    }

    /** Whether the microphone is live, for the HUD light. */
    static boolean recording() {
        return recording != null;
    }

    private static void onTick(TickEvent.ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        boolean held = TALK.isDown() && player != null && client.gui.screen() == null
            && NanotechSuit.wearing(player) && JarvisSettings.local().pushToTalk();
        if (!TALK.isDown()) {
            waitForRelease = false;
        }

        if (recording == null) {
            if (held && !waitForRelease) {
                start(player);
            }
            return;
        }
        drain();
        if (!held || recording.size() >= MAX_BYTES) {
            finish(player);
        }
    }

    private static void start(LocalPlayer player) {
        try {
            device = ALC11.alcCaptureOpenDevice((ByteBuffer) null, JarvisVoice.RATE,
                AL10.AL_FORMAT_MONO16, JarvisVoice.RATE);
        } catch (RuntimeException e) {
            LOGGER.warn("Could not open a microphone for Jarvis", e);
            device = 0L;
        }
        if (device == 0L) {
            waitForRelease = true;
            player.sendOverlayMessage(Component.literal("Jarvis can't hear you: no microphone found")
                .withStyle(ChatFormatting.RED));
            return;
        }
        ALC11.alcCaptureStart(device);
        recording = new ByteArrayOutputStream();
        player.sendOverlayMessage(Component.literal("Jarvis is listening... (let go of "
            + TALK.getTranslatedKeyMessage().getString() + " to send)")
            .withStyle(ChatFormatting.AQUA));
    }

    /** Everything the microphone has captured since the last tick. */
    private static void drain() {
        int samples = ALC10.alcGetInteger(device, ALC11.ALC_CAPTURE_SAMPLES);
        if (samples <= 0) {
            return;
        }
        ByteBuffer buffer = BufferUtils.createByteBuffer(samples * 2);
        ALC11.alcCaptureSamples(device, buffer, samples);
        byte[] bytes = new byte[samples * 2];
        buffer.get(bytes);
        recording.write(bytes, 0, Math.min(bytes.length, MAX_BYTES - recording.size()));
    }

    private static void finish(LocalPlayer player) {
        ALC11.alcCaptureStop(device);
        ALC11.alcCaptureCloseDevice(device);
        device = 0L;
        byte[] pcm = recording.toByteArray();
        recording = null;
        // a recording that hit the cap with the key still down must not restart at once
        waitForRelease = TALK.isDown();
        if (player == null) {
            return;
        }
        if (pcm.length < MIN_BYTES) {
            player.sendOverlayMessage(Component.literal("Hold the key while you speak")
                .withStyle(ChatFormatting.GRAY));
            return;
        }
        JarvisVoice.send(pcm);
        player.sendOverlayMessage(Component.literal("Sent to Jarvis")
            .withStyle(ChatFormatting.AQUA));
    }
}
