package com.hillysilly.hillysillymod.transform;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.nanotech.NanotechLaser;
import com.hillysilly.hillysillymod.transform.Transformation.Form;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A transformed player's beam of ki, held on its key: the nanotech unibeam
 * underneath ({@link NanotechLaser} does the aiming, burning and drawing),
 * with its own source, size, colour and strength.
 *
 * <p>It leaves from both palms held together in front of the chest and runs
 * to the crosshair, in the colour of the form it was fired in. Each level of
 * form makes it thicker and harder-hitting:
 *
 * <pre>
 * form               core   glow   damage
 * Super Saiyan       0.15   0.29   30 a second
 * Super Saiyan 2     0.18   0.34   60
 * Super Saiyan Blue  0.21   0.40   90
 * Ultra Instinct     0.24   0.46   120
 * </pre>
 *
 * against the unibeam's 0.06 / 0.11 and 100 a second. It stops when the key
 * is let go or the player powers down. Changing form mid-beam keeps the form
 * it was fired in until the next press.
 */
public class KiBeam extends NanotechLaser {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "ki_blast"));

    private static final float CORE_BASE = 0.12F, CORE_PER_LEVEL = 0.03F;
    private static final float GLOW_PER_CORE = 1.9F;
    private static final float DAMAGE_PER_LEVEL = 1.5F;     // a tick

    private static final EntityDataAccessor<Integer> FORM =
        SynchedEntityData.defineId(KiBeam.class, EntityDataSerializers.INT);

    public KiBeam(EntityType<? extends KiBeam> type, Level level) {
        super(type, level);
    }

    static KiBeam fire(ServerLevel level, Player owner, Form form) {
        KiBeam beam = new KiBeam(TransformationContent.KI_BEAM.get(), level);
        beam.setOwner(owner);
        beam.entityData.set(FORM, form.ordinal());
        beam.setPos(beam.from(owner, 1.0F));
        level.addFreshEntity(beam);
        return beam;
    }

    public Form form() {
        Form[] forms = Form.values();
        return forms[Mth.clamp(this.entityData.get(FORM), 0, forms.length - 1)];
    }

    @Override
    protected boolean stillFiring(Player owner) {
        return Transformation.firingKi(owner, this);
    }

    /** Both palms together, an arm's length in front of the chest, along the line of sight. */
    @Override
    public Vec3 from(Player owner, float partialTick) {
        float scale = owner.getScale();
        return owner.getEyePosition(partialTick).add(0.0, -0.35 * scale, 0.0)
            .add(owner.getViewVector(partialTick).scale(0.75 * scale));
    }

    @Override
    protected float damagePerTick() {
        return DAMAGE_PER_LEVEL * this.form().level();
    }

    @Override
    protected double reach() {
        return this.glowRadius() + 0.25;
    }

    @Override
    public float coreRadius() {
        return CORE_BASE + CORE_PER_LEVEL * this.form().level();
    }

    @Override
    public float glowRadius() {
        return this.coreRadius() * GLOW_PER_CORE;
    }

    @Override
    public int color() {
        return 0xFF000000 | this.form().aura;
    }

    @Override
    protected ResourceKey<DamageType> damageType() {
        return DAMAGE;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FORM, 0);
    }
}
