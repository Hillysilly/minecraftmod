package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.weapon.ComboSwordItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Which move of the combo each player is on, and how far into it they are.
 *
 * <p>The game only knows that a player is swinging. This watches every
 * player's swing counter once a tick, and each time a swing starts with a
 * combo weapon in the swinging hand, moves that player on to the next move.
 * Swings that come quickly enough carry the chain on; a pause longer than
 * {@link #WINDOW} starts it again from the jab.
 *
 * <p>Nothing is sent over the network. Every client already sees every
 * player's swings (that is what the swing packet is for), so each one counts
 * the combo for itself and they all agree.
 *
 * <p>Each move is timed from this class's own clock rather than from the
 * game's swing progress. A new swing can restart one that is half done, and
 * the game's progress would then slide back from the middle to the start over
 * a frame. Timing it here lets a move start from wherever the last one had
 * got to (see {@link Swing#from}), so one move flows into the next.
 */
public final class SwordCombo {
    /**
     * The four moves, in the order they chain, each with how long it lasts
     * against the weapon's swing time. The blow from above is the finisher
     * and gets more time, so it reads as heavy rather than as a flick.
     */
    public enum Move {
        JAB(1.0F), SLASH_LEFT(1.0F), SLASH_UP_RIGHT(1.0F), OVERHEAD(1.75F);

        final float length;

        Move(float length) {
            this.length = length;
        }
    }

    private static final Move[] MOVES = Move.values();

    /** Ticks after a move finishes that the next swing still carries the chain on. */
    private static final int WINDOW = 20;

    /** How far into a move the strike lands - {@code STRIKE_END} in ComboSwordClient. */
    private static final float LANDS = 0.5F;

    /**
     * One player's move at one moment.
     *
     * @param move         the move under way
     * @param progress     how far into it, 0 to 1
     * @param hand         the hand swinging it
     * @param from         the move this one cut short, or null if it started
     *                     from rest
     * @param fromProgress how far into {@code from} it had got when cut short
     */
    public record Swing(Move move, float progress, InteractionHand hand,
                        @Nullable Move from, float fromProgress) {
        /** Whether this swing is being made with the given arm. */
        public boolean isIn(HumanoidArm arm, HumanoidArm mainArm) {
            return (this.hand == InteractionHand.MAIN_HAND) == (arm == mainArm);
        }
    }

    private static final class Track {
        boolean wasSwinging;
        int lastSwingTime;
        @Nullable Move move;
        float start;
        int duration = ComboSwordItem.SWING_TICKS;
        InteractionHand hand = InteractionHand.MAIN_HAND;
        @Nullable Move from;
        float fromProgress;
    }

    /** By entity id, because the render states that ask carry the id, not the entity. */
    private static final Map<Integer, Track> TRACKS = new HashMap<>();
    private static @Nullable ClientLevel trackedLevel;

    private SwordCombo() {}

    static void register() {
        TickEvent.ClientTickEvent.Post.BUS.addListener(SwordCombo::onTick);
    }

    /**
     * The move a player is in the middle of, or null when they are not
     * swinging a combo weapon.
     *
     * @param entityId the player's entity id
     * @param age      the player's age in ticks with the partial tick added,
     *                 the same clock a render state's {@code ageInTicks} reads
     */
    public static @Nullable Swing current(int entityId, float age) {
        Track track = TRACKS.get(entityId);
        if (track == null || track.move == null) {
            return null;
        }
        float progress = (age - track.start) / track.duration;
        if (progress >= 1.0F) {
            return null;
        }
        return new Swing(track.move, Math.max(0.0F, progress), track.hand,
            track.from, track.fromProgress);
    }

    private static void onTick(TickEvent.ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != trackedLevel) {
            // Entity ids start over with every level, so nothing carries across.
            TRACKS.clear();
            trackedLevel = level;
        }
        if (level == null) {
            return;
        }
        TRACKS.keySet().removeIf(id -> level.getEntity(id) == null);
        for (AbstractClientPlayer player : level.players()) {
            observe(player);
        }
    }

    private static void observe(Player player) {
        Track track = TRACKS.computeIfAbsent(player.getId(), id -> new Track());
        // A swing either starts from nothing, or restarts one already under
        // way, which winds the counter back to below what it read last tick.
        boolean started = player.swinging
            && (!track.wasSwinging || player.swingTime < track.lastSwingTime);
        track.wasSwinging = player.swinging;
        track.lastSwingTime = player.swingTime;
        if (!started) {
            return;
        }

        InteractionHand hand = player.swingingArm == null
            ? InteractionHand.MAIN_HAND : player.swingingArm;
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof ComboSwordItem)) {
            track.move = null;
            return;
        }

        // How far the last move had got when this one cut in, on the same
        // clock the renderers read.
        Move last = track.move;
        float since = last == null ? Float.MAX_VALUE
            : (player.tickCount - track.start) / track.duration;
        boolean chained = last != null && track.hand == hand
            && since < 1.0F + (float) WINDOW / track.duration;
        if (chained && last == Move.OVERHEAD && since < LANDS) {
            // The finisher outlasts the game's swing, so a quick click can
            // come while it is still in the air. Let it land; the click still
            // hits, it just doesn't start a move of its own.
            return;
        }
        if (chained && since < 1.0F) {
            track.from = last;
            track.fromProgress = Math.max(0.0F, since);
        } else {
            track.from = null;
        }
        Move next = chained ? MOVES[(last.ordinal() + 1) % MOVES.length] : Move.JAB;
        track.move = next;
        track.hand = hand;
        track.duration = Math.max(1, Math.round(held.getSwingAnimation().duration() * next.length));
        // The counter reads 0 on the tick a swing starts, or -1 if the swing
        // came after the player had already ticked, and then it starts a tick later.
        track.start = player.tickCount - player.swingTime;
    }
}
