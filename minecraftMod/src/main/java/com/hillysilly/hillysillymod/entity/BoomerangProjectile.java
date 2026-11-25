package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A thrown boomerang: out in a line, round, and back to the hand it left.
 *
 * <p>It is a {@link ThrowableItemProjectile} for the same reason the water ball
 * is - the vanilla thrown-item renderer draws whatever stack the entity is
 * carrying, so the sprite the generator already painted is the whole of its
 * appearance and the mod needs no model. What it does need beyond that is a
 * spin, which is {@code BoomerangRenderer}'s business and nobody else's.
 *
 * <p><b>It carries the stack, not a copy of the item.</b> Throwing takes the
 * whole ItemStack out of the inventory and hands it to this entity;
 * enchantments, damage and a custom name all ride along and come back. That is
 * also why there is no duplication bug to worry about: while it is in the air
 * there is exactly one of it, and it is here.
 *
 * <p><b>Piercing is the point.</b> A hit does not end the flight - it damages
 * whatever was in the way and carries on, so a throw down a line of things hits
 * all of them. Each target is remembered for the length of one throw so that a
 * boomerang passing back through a crowd does not hit the same animal twice on
 * the way home. A block does stop it, and turns it round early.
 */
public class BoomerangProjectile extends ThrowableItemProjectile {
    /**
     * Blocks per tick. Faster than a snowball and slower than an arrow: you are
     * meant to be able to watch it go out and judge whether to move.
     */
    public static final float SPEED = 1.05F;

    /**
     * How far out it goes, in blocks.
     *
     * <p>A distance rather than a number of ticks, because the distance is the
     * thing being designed - how far you can reach with it - and the ticks are
     * a consequence of the speed. Measured from where it was thrown; see
     * {@link #origin}. Ten blocks is a little over a third of the
     * old flight, which was sixteen ticks at 1.05 and came out near seventeen
     * blocks: far enough away that the return leg was most of the throw and
     * you had lost track of where it was going.
     */
    private static final double RANGE = 10.0;

    /**
     * Near enough to the owner to be caught.
     *
     * <p><b>This has to be bigger than one tick of travel, and it was not.</b>
     * At 1.5 against a speed of 1.05 there is barely a tick's worth of margin,
     * so a boomerang that came back slightly off-centre would step from one
     * side of the player to the other in a single tick without ever being
     * inside the radius - and then turn round and do it again, which is the
     * orbiting. The guard below keeps it at least two ticks wide whatever the
     * speed is changed to.
     */
    private static final double CATCH_RANGE = Math.max(2.5, SPEED * 2.0);

    /**
     * A hard stop, in ticks. Nothing should reach it - the return leg steers
     * home and the flight is twenty-odd ticks each way - but an owner who has
     * changed dimension or gone offline mid-flight leaves this entity with
     * nowhere to fly to, and a projectile with no end condition is a leak.
     */
    private static final int MAX_TICKS = 200;

    /**
     * Everything hit on this throw, so the return leg does not hit it again.
     * <p>
     * By UUID rather than by entity, for the same reason the harpoon holds its
     * target that way: a network id is a handle on a copy and this is a claim
     * about the animal.
     */
    private final Set<UUID> struck = new HashSet<>();

    /**
     * Whether it has come about, published to the client.
     *
     * <p>It has to be synced, and that is the whole of why the flight looked
     * wrong. The steering below runs on <b>both</b> sides now - it has to,
     * because a client that does not curve the path itself dead-reckons a
     * straight line from the last velocity it heard about and is then dragged
     * back by every position packet, which is a boomerang that stutters and
     * snaps rather than one that arcs. But the client cannot work out *when* to
     * turn: the outbound count is the server's, and a block hit turns it round
     * early and is resolved server-side. So the one bit that cannot be derived
     * is the one bit that gets sent, and the rest is arithmetic over things the
     * client already has - its own velocity and its owner's position, which
     * {@code Projectile.recreateFromPacket} sets from the spawn packet.
     *
     * <p>This is §2.18's rule applied before it was broken rather than after.
     */
    private static final EntityDataAccessor<Boolean> DATA_RETURNING =
        SynchedEntityData.defineId(BoomerangProjectile.class,
            EntityDataSerializers.BOOLEAN);

    private int flightTicks;

    /**
     * Where the throw started, recorded once when it is thrown.
     *
     * <p>Server-side only, and it does not need to be anything else: the
     * outbound leg is a straight line, so the client gets it right by simply
     * keeping the velocity it was given, and the only thing it cannot work out
     * for itself is the moment the leg ends - which is what
     * {@link #DATA_RETURNING} is for.
     *
     * <p><b>The leg ends a distance from here, not at a point ahead.</b> It
     * used to be the point {@link #RANGE} blocks along the thrower's look
     * angle, and that point is only on the flight path if the boomerang
     * actually leaves along that angle - which it does not.
     * {@code Projectile.shootFromRotation} adds the thrower's own motion to
     * the shot: all of it horizontally, and the vertical part too when they
     * are off the ground. A player who was sprinting left the bearing about
     * fifteen degrees off, jumping more like twenty; the flight passed two or
     * three blocks wide of the point, and because coming about was a proximity
     * test it never happened at all. The boomerang flew straight until
     * {@link #MAX_TICKS} and dropped two hundred blocks away.
     *
     * <p>Thrown level that is nearly invisible - the first wall it grazes
     * turns it round, which is what {@link #onHitBlock} is for. Thrown
     * upwards there is no wall, which is how it was found. Measuring how far
     * it has come cannot miss: the distance from here grows every tick of a
     * straight leg whatever bearing that leg is on.
     */
    private Vec3 origin;

    /**
     * The inventory slot it was thrown from, so it goes back where it came
     * from rather than into the first free hole. -1 means the off hand.
     * <p>
     * The harpoon has to infer this from the gap the throw left, because a
     * thrown trident does not record which hand threw it. This does record it,
     * so it does not have to guess.
     */
    private int slot = -1;

    /** This ore's thrown damage. Set by the item, which is the only thing that
     *  knows which ore it belongs to. */
    private float damage = 4.0F;

    public BoomerangProjectile(EntityType<? extends BoomerangProjectile> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_RETURNING, false);
    }

    /** Whether it is on its way home. Answerable on either side. */
    public boolean isReturning() {
        return this.entityData.get(DATA_RETURNING);
    }

    private void comeAbout() {
        this.entityData.set(DATA_RETURNING, true);
    }

    public BoomerangProjectile(Level level, LivingEntity thrower, ItemStack stack,
                               float damage, int slot) {
        super(EntityContent.BOOMERANG.get(), thrower, level, stack);
        this.damage = damage;
        this.slot = slot;
        // Where the throw started. The position is already set by the super
        // constructor, which puts it at the thrower's eye. Deliberately not
        // read from the look angle or the velocity: the look angle is not the
        // bearing it leaves on, and the velocity is set by the caller
        // immediately after this and is not here to read yet.
        this.origin = this.position();
    }

    @Override
    protected Item getDefaultItem() {
        // Only ever reached by an entity restored without its stack, which
        // cannot normally happen - a boomerang is always thrown with one.
        return net.minecraft.world.item.Items.STICK;
    }

    @Override
    protected double getDefaultGravity() {
        // None at all. A boomerang that dropped would be a thrown rock.
        return 0.0;
    }

    /**
     * Steer, then let the base class move and collide.
     * <p>
     * The order matters: {@code ThrowableProjectile.tick} works out this tick's
     * hit result from the velocity it finds, so the velocity has to be right
     * before it is called rather than after.
     * <p>
     * Speed is restored to {@link #SPEED} every tick, which quietly solves the
     * problem the water ball had to solve by hand: {@code applyInertia} is
     * private and takes a fifth of the speed off anything underwater, so a
     * projectile that does not put its own speed back stalls out a few blocks
     * from the thrower. Setting the heading's length every tick rather than
     * accumulating it means neither air drag nor water drag can build up.
     */
    @Override
    public void tick() {
        if (this.level() instanceof ServerLevel) {
            this.flightTicks++;
            // Far enough out. A distance that only grows needs no tolerance
            // around it - the first tick at or past RANGE turns, and there is
            // no point to step over.
            if (!this.isReturning() && (this.origin == null
                    || this.position().distanceTo(this.origin) >= RANGE)) {
                this.comeAbout();
            }
        }
        // Both sides. The server decides *when* it turns; how it turns is
        // arithmetic the client can do for itself, and doing it there is what
        // stops the path being corrected out from under the eye every tick.
        this.setDeltaMovement(this.heading().scale(SPEED));
        super.tick();
        if (this.level() instanceof ServerLevel level && this.isAlive()) {
            this.tryLand(level);
        }
    }

    /**
     * Where it is going this tick: out in a straight line, or home in one.
     *
     * <p><b>Two straight legs, not a curve.</b> The first version blended a share
     * of the bearing home into the heading each tick, which is a prettier arc
     * on paper and was two separate problems in play. It never converged - a
     * heading that is always part-way towards the player is a heading that
     * circles him - and because the blend ran against whatever the velocity
     * happened to be, a graze off a block or the push that used to be applied
     * on one left a component that never washed out, so the thing wandered
     * upwards over a long flight.
     *
     * <p>Aiming straight at the owner has neither failure. It converges by
     * construction, it cannot inherit a drift because the old heading is not an
     * input, and it still looks like a turn because the turn happens over the
     * two or three ticks the boomerang takes to swing round.
     */
    private Vec3 heading() {
        Vec3 current = this.getDeltaMovement();
        Vec3 forward = current.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0)
                                                    : current.normalize();
        if (!this.isReturning()) {
            // The outbound leg is a straight line, which is why the client
            // needs nothing sent to fly it: keeping the velocity it was handed
            // is the whole of the answer.
            return forward;
        }
        Entity owner = this.getOwner();
        if (owner == null) {
            return forward;
        }
        Vec3 home = this.homeTarget(owner).subtract(this.position());
        return home.lengthSqr() < 1.0E-6 ? forward : home.normalize();
    }

    /**
     * The point on the owner it comes back to.
     *
     * <p>Not the eye: a boomerang thrown slightly downwards spends its return
     * leg climbing to head height, which is the other half of why it looked
     * like it was flying up. Chest height is where a hand is and is what the
     * catch radius is measured from anyway.
     */
    private Vec3 homeTarget(Entity owner) {
        return owner.position().add(0.0, owner.getBbHeight() * 0.6, 0.0);
    }

    /**
     * Catch it, or give up on it.
     *
     * <p>Every way this entity can end is here rather than spread through the
     * hit handlers, because every one of them has to put the stack somewhere:
     * an item that went out and never came back is a boomerang that ate itself.
     */
    private void tryLand(ServerLevel level) {
        Entity owner = this.getOwner();
        if (owner instanceof Player player && player.isAlive()
                && this.isReturning()
                && this.position().distanceTo(this.homeTarget(owner)) < CATCH_RANGE) {
            this.giveBack(player);
            this.playCatchSound();
            this.discard();
            return;
        }
        if (this.flightTicks >= MAX_TICKS || owner == null || !owner.isAlive()) {
            // Nowhere to fly home to. Drop it where it is rather than deleting
            // it - the stack may be an enchanted one.
            this.spawnAtLocation(level, this.getItem());
            this.discard();
        }
    }

    /**
     * Put the stack back in the slot it was thrown from.
     *
     * <p>The remembered slot is only a preference: a player can have filled it
     * while the boomerang was in the air, and overwriting whatever they put
     * there would destroy it. So an occupied slot falls through to anywhere
     * else, and a full inventory drops the stack at their feet.
     */
    private void giveBack(Player player) {
        ItemStack stack = this.getItem();
        if (stack.isEmpty()) {
            return;
        }
        if (this.slot == -1) {
            if (player.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
                player.setItemSlot(EquipmentSlot.OFFHAND, stack);
                return;
            }
        } else {
            Inventory inventory = player.getInventory();
            if (this.slot >= 0 && this.slot < Inventory.INVENTORY_SIZE
                    && inventory.getItem(this.slot).isEmpty()) {
                inventory.setItem(this.slot, stack);
                return;
            }
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private void playCatchSound() {
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
            SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.4F);
    }

    /**
     * Nothing it has already hit, and never the owner.
     * <p>
     * The owner exclusion is what lets it come home: without it the return leg
     * would register as a hit on the thrower and the catch would never happen.
     */
    @Override
    protected boolean canHitEntity(Entity entity) {
        if (entity == this.getOwner() || this.struck.contains(entity.getUUID())) {
            return false;
        }
        return super.canHitEntity(entity);
    }

    /**
     * Damage what it passed through, and carry on.
     * <p>
     * Deliberately does not discard and does not touch the velocity, which is
     * what makes this pierce rather than stop. {@code ThrowableProjectile}
     * leaves the discarding to its subclasses - a snowball does its own - so
     * simply not doing it here is enough.
     */
    @Override
    protected void onHitEntity(EntityHitResult hitResult) {
        super.onHitEntity(hitResult);
        Entity target = hitResult.getEntity();
        this.struck.add(target.getUUID());

        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Entity owner = this.getOwner();
        ItemStack stack = this.getItem();
        float dealt = EnchantmentHelper.modifyDamage(level, stack, target,
            this.damageSources().thrown(this, owner), this.damage);
        target.hurtServer(level, this.damageSources().thrown(this, owner), dealt);

        // One point per thing hit, so a throw that catches four mobs costs four
        // - the same bargain a sword makes. A boomerang that breaks in flight
        // still flies home; there is simply nothing to give back when it lands.
        stack.hurtAndBreak(1, level,
            owner instanceof ServerPlayer player ? player : null,
            broken -> this.setItem(ItemStack.EMPTY));

        level.playSound(null, this.getX(), this.getY(), this.getZ(),
            SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 1.2F);
    }

    /**
     * A wall turns it round early rather than ending it.
     *
     * <p>The old line here scaled the velocity by -0.5 to get off the face,
     * and it did none of what it looked like it did. {@link #tick} rebuilds
     * the velocity from {@link #heading} at the top of the next tick and
     * {@code heading} normalises whatever it finds, so the half was thrown
     * away and only the reversal survived - at full speed, and pointing away
     * from the owner if it was already on its way home. That is a boomerang
     * that bounces off a wall and grinds along it.
     *
     * <p>What it wants is a push along the face's own normal. That is a
     * direction rather than a scaling, so the next tick's normalise keeps it,
     * and it points out of the block whichever way the boomerang arrived.
     */
    @Override
    protected void onHitBlock(BlockHitResult hitResult) {
        super.onHitBlock(hitResult);
        if (!this.isReturning()) {
            if (this.level() instanceof ServerLevel) {
                this.comeAbout();
            }
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.PLAYERS, 0.6F, 0.8F);
        }
        // Nothing is done to the velocity at all. Turning it round is enough:
        // the next tick aims straight at the owner, which is away from the
        // wall by definition, so there is nothing to bounce off and nothing to
        // push with. The push that used to be here was the last thing feeding
        // an upward drift - hitting the floor pointed it at the sky.
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("FlightTicks", this.flightTicks);
        output.putBoolean("Returning", this.isReturning());
        output.putInt("Slot", this.slot);
        output.putBoolean("HasOrigin", this.origin != null);
        if (this.origin != null) {
            output.putDouble("OriginX", this.origin.x);
            output.putDouble("OriginY", this.origin.y);
            output.putDouble("OriginZ", this.origin.z);
        }
        output.putFloat("Damage", this.damage);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.flightTicks = input.getIntOr("FlightTicks", 0);
        if (input.getBooleanOr("Returning", false)) {
            this.comeAbout();
        }
        this.slot = input.getIntOr("Slot", -1);
        // A boomerang reloaded without one cannot tell how far it has come, and
        // a null origin makes it come about on its next tick rather than head
        // off for ever - which is what the tick's own null check is for.
        if (input.getBooleanOr("HasOrigin", false)) {
            this.origin = new Vec3(input.getDoubleOr("OriginX", 0.0),
                input.getDoubleOr("OriginY", 0.0),
                input.getDoubleOr("OriginZ", 0.0));
        }
        this.damage = input.getFloatOr("Damage", 4.0F);
        // `struck` is deliberately not saved. It is worth nothing after a
        // reload - the flight it belonged to is over in every way that matters
        // - and the cost of losing it is one animal taking one extra hit.
    }

    /** The id the entity type is registered under; see {@link EntityContent}. */
    public static String id() {
        return HillysillyMod.MODID + ":boomerang";
    }
}
