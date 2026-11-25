package com.hillysilly.hillysillymod.entity;

import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;

/**
 * The large one. See {@link BoneSwimmer}.
 *
 * <p>Slow, which is the whole of the counter-play: a whale cannot catch a
 * player who starts swimming the moment they see it, and it hits hard enough
 * that anyone who does not is finished. Rare on purpose - one of these in a
 * graveyard is a landmark, and four would be a wall of bone with teeth.
 */
public class SkeletonWhale extends BoneSwimmer {
    // ---- the hitbox, in parts --------------------------------------------
    //
    // A hitbox is square from above, and this animal is eighteen blocks long
    // and four and a half wide, so no one box can be its shape. Like the ender
    // dragon, it carries a string of them: the entity's own box covers the
    // middle of the ribcage, and the parts below cover the rest. Every number
    // is read off BoneSwimmerModel as it draws the whale - forward of the
    // entity's centre along its heading, out to its right, and the height of
    // the part's middle above its feet, all in blocks - so a swing lands where
    // the bones are and nowhere else.

    /** forward, right, middle height, width, height */
    private static final float[][] LAYOUT = {
        {7.8F, 0.0F, 2.2F, 2.2F, 2.0F},     // the snout and jaw
        {5.7F, 0.0F, 2.25F, 2.4F, 2.2F},    // the braincase, frills and horns
        {3.4F, 0.0F, 2.5F, 4.2F, 3.9F},     // the front of the cage, tapering
        {-2.9F, 0.0F, 2.6F, 3.8F, 3.6F},    // the back of the cage, tapering
        {-4.8F, 0.0F, 3.9F, 1.4F, 1.2F},    // the tail, near the spine
        {-6.3F, 0.0F, 3.9F, 1.8F, 1.2F},    // the tail, where it swings widest
        {-8.0F, 0.0F, 3.1F, 1.8F, 2.4F},    // the fluke, hanging below it
        {1.4F, 2.5F, 0.5F, 1.2F, 1.0F},     // the fins, low on either flank
        {1.4F, -2.5F, 0.5F, 1.2F, 1.0F},
    };

    /**
     * Where the model tilts the whole skeleton when it swims up or down - the
     * joint behind the skull, on the line of the spine - and how much of the
     * entity's pitch it tilts by. The parts tilt with it.
     */
    private static final float PIVOT_FORWARD = 4.57F;
    private static final float PIVOT_HEIGHT = 3.89F;
    private static final float PITCH_SHARE = 0.5F;

    private final WhalePart[] parts;

    public SkeletonWhale(EntityType<? extends SkeletonWhale> type, Level level) {
        super(type, level);
        this.xpReward = 30;
        // Built here, right after the whale, so their ids follow its own: the
        // client numbers them the same way when the whale arrives - see
        // recreateFromPacket - and the two sides agree on which part was hit.
        this.parts = new WhalePart[LAYOUT.length];
        for (int i = 0; i < LAYOUT.length; i++) {
            this.parts[i] = new WhalePart(this, LAYOUT[i][3], LAYOUT[i][4]);
        }
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return this.parts;
    }

    @Override
    public void recreateFromPacket(final ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        for (int i = 0; i < this.parts.length; i++) {
            this.parts[i].setId(packet.getId() + i + 1);
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.placeParts();
    }

    /** Every part to where its bones are this tick, on both sides. */
    private void placeParts() {
        double yaw = Math.toRadians(this.yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // forward
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);  // to its right
        double tilt = Math.toRadians(this.getXRot() * PITCH_SHARE);
        double cos = Math.cos(tilt), sin = Math.sin(tilt);
        for (int i = 0; i < this.parts.length; i++) {
            float[] at = LAYOUT[i];
            // Nose down when it swims down: turn about the neck joint.
            double f = at[0] - PIVOT_FORWARD, h = at[2] - PIVOT_HEIGHT;
            double forward = PIVOT_FORWARD + f * cos + h * sin;
            double middle = PIVOT_HEIGHT + h * cos - f * sin;
            WhalePart part = this.parts[i];
            double x = this.getX() + fx * forward + rx * at[1];
            double y = this.getY() + middle - at[4] / 2.0;
            double z = this.getZ() + fz * forward + rz * at[1];
            // Where it was, too, so it is drawn and hit where it is rather
            // than dragged across the gap from last tick.
            part.xo = part.getX();
            part.yo = part.getY();
            part.zo = part.getZ();
            part.xOld = part.getX();
            part.yOld = part.getY();
            part.zOld = part.getZ();
            part.setPos(x, y, z);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return skeletonAttributes(120.0, 22.0, 0.95, 36.0);
    }
}
