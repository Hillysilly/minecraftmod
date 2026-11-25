package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.transform.KiBeam;
import com.hillysilly.hillysillymod.transform.Transformation;
import com.hillysilly.hillysillymod.transform.Transformation.Form;
import com.hillysilly.hillysillymod.transform.TransformationContent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderAvatarEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.function.Consumer;

/**
 * The client's half of the transformations: the aura, and the arms raised for
 * a ki blast. Transforming and the ki blast themselves are on the ability bar
 * ({@link AbilityBar}).
 *
 * <p>The aura is drawn by every client for every player or mob it has been
 * told is transformed, so nothing more is sent for it. It is two things:
 * <ul>
 *   <li>a flame around the body, the way vanilla draws a burning mob: flat
 *   sheets turned to face the camera, one behind and a fainter one in front,
 *   each cycling through the 8 frames of
 *   {@code textures/entity/transformation_aura.png} (painted by
 *   {@code python_scripts/paint_transformation_aura.py}), sized to the
 *   body. The sheet is white and drawn additively, so it takes the form's
 *   colour and glows in the dark.</li>
 *   <li>particles in the same colour around the body, with each form's own
 *   accent: flame for Super Saiyan, lightning for Super Saiyan 2, blue flame
 *   for Blue, a white glimmer for Ultra Instinct.</li>
 * </ul>
 */
public final class TransformationClient {
    /** The flame: 8 frames side by side, white on clear. */
    private static final Identifier FLAME = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/transformation_aura.png");
    private static final int FRAMES = 8;
    /** Game ticks each frame is shown for; the loop takes 12 ticks. */
    private static final float TICKS_PER_FRAME = 1.5F;

    /**
     * The charged creeper's pipeline - additive, full bright, both faces -
     * with no scroll, since the sheet animates by frames instead.
     */
    private static final RenderType GLOW = RenderTypes.energySwirl(FLAME, 0.0F, 0.0F);

    /**
     * The flame's size against the body's box: for a player, 0.6 wide and 1.8
     * tall, that is 2.0 by 3.2 blocks. The width is whichever is larger of
     * the two measures, so a wide mob gets a wide flame and a tall thin one
     * still gets enough to burn round it.
     */
    private static final float WIDTH_PER_WIDTH = 3.33F, WIDTH_PER_HEIGHT = 1.11F, HEIGHT_PER_HEIGHT = 1.78F;

    private TransformationClient() {}

    static void register() {
        // the ki blast is a nanotech beam underneath, and drawn by its renderer
        EntityRenderersEvent.RegisterRenderers.BUS.addListener(event ->
            event.registerEntityRenderer(TransformationContent.KI_BEAM.get(), NanotechLaserRenderer::new));
        RenderAvatarEvent.Pre.BUS.addListener((Consumer<RenderAvatarEvent.Pre>) TransformationClient::raiseArms);
        RenderAvatarEvent.Post.BUS.addListener(TransformationClient::onRenderAvatar);
        RenderLivingEvent.Post.BUS.addListener(TransformationClient::onRenderLiving);
        TickEvent.ClientTickEvent.Post.BUS.addListener(TransformationClient::onClientTick);
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> Transformation.clearShown());
    }

    private static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer self = minecraft.player;
        ClientLevel level = minecraft.level;
        if (self == null || level == null || minecraft.isPaused()) {
            return;
        }
        boolean firstPerson = minecraft.options.getCameraType() == CameraType.FIRST_PERSON;
        for (Map.Entry<Integer, Form> shown : Transformation.allShown()) {
            if (level.getEntity(shown.getKey()) instanceof LivingEntity entity
                && !entity.isSpectator() && !entity.isInvisible()) {
                particles(level, entity, shown.getValue(), entity == self && firstPerson);
            }
        }
    }

    /**
     * A tick's worth of particles around one body. In your own first-person
     * view they are thinned out and kept below the eyes, so they frame the
     * screen rather than filling it.
     */
    private static void particles(ClientLevel level, LivingEntity entity, Form form, boolean ownView) {
        RandomSource random = entity.getRandom();
        double height = entity.getBbHeight();
        double top = ownView ? height * 0.66 : height * 1.1;
        double radius = Math.max(0.45, entity.getBbWidth() * 0.75);
        int dust = ownView ? 1 : 2;
        for (int i = 0; i < dust; i++) {
            double[] at = around(entity, random, top, radius + random.nextDouble() * 0.3);
            int color = random.nextInt(3) == 0 ? form.spark : form.aura;
            level.addParticle(new DustParticleOptions(color, 0.8F + random.nextFloat() * 0.8F),
                at[0], at[1], at[2], 0.0, 0.0, 0.0);
        }
        if (!ownView || random.nextInt(3) == 0) {
            double[] at = around(entity, random, top, radius * 0.9);
            level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | form.aura),
                at[0], at[1], at[2], 0.0, 0.0, 0.0);
        }
        switch (form) {
            case SUPER_SAIYAN_2 -> {
                // the crackle of lightning around the body
                for (int i = 0; i < (ownView ? 1 : 2); i++) {
                    double[] at = around(entity, random, top, radius * (0.7 + random.nextDouble()));
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, at[0], at[1], at[2],
                        (random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3,
                        (random.nextDouble() - 0.5) * 0.3);
                }
            }
            case SUPER_SAIYAN_BLUE -> {
                if (random.nextInt(ownView ? 6 : 2) == 0) {
                    double[] at = around(entity, random, top, radius);
                    level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, at[0], at[1], at[2], 0.0, 0.04, 0.0);
                }
            }
            case ULTRA_INSTINCT -> {
                if (random.nextInt(ownView ? 8 : 3) == 0) {
                    double[] at = around(entity, random, top, radius * 1.3);
                    level.addParticle(ParticleTypes.END_ROD, at[0], at[1], at[2], 0.0, 0.02, 0.0);
                }
            }
            default -> {
                if (random.nextInt(ownView ? 8 : 3) == 0) {
                    double[] at = around(entity, random, top * 0.3, radius);
                    level.addParticle(ParticleTypes.FLAME, at[0], at[1], at[2], 0.0, 0.03, 0.0);
                }
            }
        }
    }

    /** A random point on a ring of this radius around the body, from the feet to {@code top}. */
    private static double[] around(Entity entity, RandomSource random, double top, double radius) {
        double angle = random.nextDouble() * Math.PI * 2.0;
        return new double[] {
            entity.getX() + Math.cos(angle) * radius,
            entity.getY() + random.nextDouble() * top,
            entity.getZ() + Math.sin(angle) * radius};
    }

    /**
     * Both arms straight out along the line of sight while the player fires a
     * ki blast - the suit's repulsor pose, on both arms. Every client can see
     * it: the beam is an entity kept at the player's hands.
     */
    private static void raiseArms(RenderAvatarEvent.Pre event) {
        AvatarRenderState state = event.getState();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Transformation.shown(state.id) == null) {
            return;
        }
        AABB near = new AABB(state.x, state.y, state.z, state.x, state.y, state.z).inflate(3.0);
        if (!level.getEntitiesOfClass(KiBeam.class, near, beam -> beam.ownerId() == state.id).isEmpty()) {
            state.rightArmPose = NanotechSuitClient.Pose.REPULSOR;
            state.leftArmPose = NanotechSuitClient.Pose.REPULSOR;
        }
    }

    /** A player's flame, after they are drawn. Their render state knows their id. */
    private static void onRenderAvatar(RenderAvatarEvent.Post event) {
        AvatarRenderState state = event.getState();
        Form form = Transformation.shown(state.id);
        if (form != null && !state.isInvisible) {
            flame(event.getPoseStack(), event.getNodeCollector(), event.getCameraState(), state, form);
        }
    }

    /**
     * A mob's flame. Players are left to {@link #onRenderAvatar}. A mob's
     * render state carries no id, so it is matched to the transformed entity
     * of its type standing where it is drawn: drawn at a point between where
     * the entity was last tick and where it is now. Only transformed entities
     * are looked at, so this costs nothing while none are about.
     */
    private static void onRenderLiving(RenderLivingEvent.Post<?, ?, ?> event) {
        LivingEntityRenderState state = event.getState();
        ClientLevel level = Minecraft.getInstance().level;
        if (state instanceof AvatarRenderState || state.isInvisible || level == null) {
            return;
        }
        Form best = null;
        double bestOff = Double.MAX_VALUE;
        for (Map.Entry<Integer, Form> shown : Transformation.allShown()) {
            Entity entity = level.getEntity(shown.getKey());
            if (entity == null || entity instanceof Player || entity.getType() != state.entityType) {
                continue;
            }
            double off = entity.position().distanceTo(new net.minecraft.world.phys.Vec3(state.x, state.y, state.z));
            double travel = entity.position().distanceTo(new net.minecraft.world.phys.Vec3(entity.xo, entity.yo, entity.zo));
            if (off <= travel + 1.0E-3 && off < bestOff) {
                best = shown.getValue();
                bestOff = off;
            }
        }
        if (best != null) {
            flame(event.getPoseStack(), event.getNodeCollector(), event.getCameraState(), state, best);
        }
    }

    /**
     * The flame around one body. The pose stack is at its feet; it is turned
     * only about the vertical so the sheets stay upright and face the camera,
     * and in that frame +Z is towards the camera.
     */
    private static void flame(PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
                              LivingEntityRenderState state, Form form) {
        poseStack.pushPose();
        poseStack.mulPose(Mth.rotationAroundAxis(Mth.Y_AXIS, camera.orientation, new Quaternionf()));
        float size = size(form);
        float width = Math.max(state.boundingBoxWidth * WIDTH_PER_WIDTH,
            state.boundingBoxHeight * WIDTH_PER_HEIGHT) * size;
        float height = state.boundingBoxHeight * HEIGHT_PER_HEIGHT * size;
        float depth = Math.max(0.3F, state.boundingBoxWidth * 0.5F) * size;
        int frame = (int) (state.ageInTicks / TICKS_PER_FRAME);
        // Behind at full strength; in front fainter, smaller, on another frame
        // and mirrored, so the two never flicker as one.
        sheet(poseStack, collector, -depth, width, height, frame, false, dim(form.aura, 1.0F));
        sheet(poseStack, collector, depth, width * 0.9F, height * 0.88F, frame + 3, true, dim(form.spark, 0.3F));
        poseStack.popPose();
    }

    /** The higher forms burn bigger. */
    private static float size(Form form) {
        return switch (form) {
            case SUPER_SAIYAN -> 1.0F;
            case SUPER_SAIYAN_2, SUPER_SAIYAN_BLUE -> 1.12F;
            case ULTRA_INSTINCT -> 1.05F;
        };
    }

    /** One upright sheet of flame, centred on the body and standing at its feet. */
    private static void sheet(PoseStack poseStack, SubmitNodeCollector collector, float z,
                              float width, float height, int frame, boolean mirrored, int color) {
        float u0 = Math.floorMod(frame, FRAMES) / (float) FRAMES;
        float u1 = u0 + 1.0F / FRAMES;
        float left = mirrored ? u1 : u0;
        float right = mirrored ? u0 : u1;
        float x = width / 2.0F;
        float bottom = -0.05F * height;
        float top = bottom + height;
        collector.submitCustomGeometry(poseStack, GLOW, (pose, buffer) -> {
            vertex(pose, buffer, -x, bottom, z, left, 1.0F, color);
            vertex(pose, buffer, x, bottom, z, right, 1.0F, color);
            vertex(pose, buffer, x, top, z, right, 0.0F, color);
            vertex(pose, buffer, -x, top, z, left, 0.0F, color);
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer,
                               float x, float y, float z, float u, float v, int color) {
        buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /**
     * The colour at this fraction of its brightness, fully opaque. The flame
     * is added to what is behind it, so its brightness is its strength.
     */
    private static int dim(int rgb, float strength) {
        int r = (int) (((rgb >> 16) & 0xFF) * strength);
        int g = (int) (((rgb >> 8) & 0xFF) * strength);
        int b = (int) ((rgb & 0xFF) * strength);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
