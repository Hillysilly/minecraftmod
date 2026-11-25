package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.sea.SeaBands;
import com.hillysilly.hillysillymod.sea.SeaView;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraftforge.event.TickEvent;

/**
 * Holds the render distance down while the player is in the Deep Sea.
 *
 * <p>The dimension is far more expensive to draw than anywhere else: a chunk
 * has 20 non-air sections out of 24 against an overworld chunk's eight or
 * nine, and water is transparent, so the client's occlusion walk never meets
 * anything that stops it and ends up building every section in the box. Almost
 * none of it can be seen - in the deep band the water closes at 54 blocks
 * while render distance 16 draws 256 - so each band carries a ceiling taken
 * from its own sight distance. See {@code seabands.json}.
 *
 * <h2>Why this writes the option instead of sending a packet</h2>
 *
 * <p>The first version of this sent {@code ClientboundSetChunkCacheRadiusPacket}
 * from the server, which looked much tidier: it touches no settings and needs
 * nothing given back. It was wrong, and badly. That packet resizes the
 * client's <em>chunk storage</em>, and the server went on sending at its own
 * view distance - so every chunk past the ceiling arrived, failed
 * {@code ClientChunkCache}'s range check, and was dropped with "Ignoring chunk
 * since it's not in the view range". The server then believed the client had
 * them and never sent them again. The symptom was holes in the world that
 * healed only by travelling far enough to be re-tracked; 2,577 chunks went
 * that way in one session.
 *
 * <p>Writing {@code Options.renderDistance} keeps the two in step instead.
 * The client's storage is sized from what the <em>server</em> says, and the
 * server only ever sends less:
 *
 * <ul>
 *   <li><b>Single-player.</b> {@code IntegratedServer.tickServer} copies the
 *       client's render distance onto the player list every tick, so the
 *       server follows the ceiling down and broadcasts the matching radius
 *       itself. Storage and sends agree.</li>
 *   <li><b>A real server.</b> The client simply asks for less than it is
 *       offered, which is the ordinary case for anyone playing at a lower
 *       render distance than the server runs. Storage stays sized to the
 *       server's radius and nothing is dropped.</li>
 * </ul>
 *
 * <p>Three rules keep it from being rude: it is a ceiling and never a floor,
 * it gives the setting back on the way out, and if the player moves the slider
 * while it is held that becomes the new ceiling to respect.
 */
final class SeaRenderDistance {
    /** What the player chose, while we are overriding it. -1 when we are not. */
    private static int saved = -1;

    /** The last value we set ourselves, to tell our change from theirs. */
    private static int applied = -1;

    /**
     * The graphics preset before we touched anything.
     *
     * <p>Setting the render distance flips the preset to Custom as a side
     * effect - {@code Options.setGraphicsPresetToCustom} is the option's
     * update hook - so it has to be put back or a visit to the Deep Sea
     * quietly costs the player their "Fancy".
     */
    private static GraphicsPreset savedPreset;

    /** A change we are waiting to be sure about, and how long we have waited. */
    private static int pending = -1;
    private static int pendingTicks;

    /**
     * How long a new ceiling has to keep asking before we believe it.
     *
     * <p>Band boundaries are horizontal planes and players swim across them
     * without meaning anything by it. Changing the radius throws away every
     * section the client is holding, so acting on the first tick of a crossing
     * would turn treading water on a boundary into a slideshow. Arriving and
     * leaving are both immediate; only band-to-band changes wait.
     */
    private static final int SETTLE_TICKS = 40;

    private SeaRenderDistance() {}

    static void register() {
        TickEvent.ClientTickEvent.Post.BUS.addListener(SeaRenderDistance::onTick);
    }

    private static void onTick(TickEvent.ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            // Covers quitting to the title and being disconnected, which is
            // where the setting has to come back before anything saves it.
            release(minecraft);
            return;
        }

        SeaView view = SeaBands.around(minecraft.player);
        if (view == null || view.renderDistance() <= 0) {
            release(minecraft);
            return;
        }
        hold(minecraft, view.renderDistance());
    }

    private static void hold(Minecraft minecraft, int ceiling) {
        OptionInstance<Integer> option = minecraft.options.renderDistance();
        int current = option.get();

        if (saved < 0) {
            saved = current;
            savedPreset = minecraft.options.graphicsPreset().get();
        } else if (current != applied) {
            // They moved the slider while we had it held. Theirs wins, and
            // becomes what we hand back.
            saved = current;
        }

        int target = Math.min(saved, ceiling);
        if (current == target) {
            applied = target;
            pending = -1;
            return;
        }
        if (applied < 0) {
            // Not holding yet: this is the arrival, and the arrival is the
            // moment the ceiling exists for.
            set(minecraft, option, target);
            return;
        }
        if (target != pending) {
            pending = target;
            pendingTicks = 0;
            return;
        }
        if (++pendingTicks >= SETTLE_TICKS) {
            set(minecraft, option, target);
        }
    }

    private static void release(Minecraft minecraft) {
        if (saved < 0) {
            return;
        }
        OptionInstance<Integer> option = minecraft.options.renderDistance();
        // Only undo our own change. If the value is not the one we set, the
        // player has since chosen something else and it is not ours to touch.
        if (option.get() == applied) {
            option.set(saved);
            minecraft.options.broadcastOptions();
            // After the distance, never before: applying a preset re-applies
            // every value in it, render distance included, so doing this first
            // would simply undo the line above.
            if (savedPreset != null && savedPreset != GraphicsPreset.CUSTOM) {
                minecraft.options.graphicsPreset().set(savedPreset);
            }
        }
        saved = -1;
        applied = -1;
        pending = -1;
        savedPreset = null;
    }

    /**
     * Set it, and tell the server.
     *
     * <p>{@code broadcastOptions} is what keeps the server in step - without
     * it the client would draw less while the server went on sending the same
     * columns, which is most of the cost and all of the bug described above.
     * Deliberately <em>not</em> followed by {@code options.save()}: the
     * ceiling is something that happens while you are down here, not a change
     * to what the player picked.
     */
    private static void set(Minecraft minecraft, OptionInstance<Integer> option,
                            int value) {
        option.set(value);
        applied = value;
        pending = -1;
        minecraft.options.broadcastOptions();
    }
}
