package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.nanotech.NanotechLaser;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.hillysilly.hillysillymod.nanotech.NanotechSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderAvatarEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Quaternionf;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The client's half of the nanotech suit: the drawing, and the jets.
 *
 * <p>Its abilities - deploy, the beams, the blade, the missiles - are on the
 * ability bar ({@link AbilityBar}). They only ask; the server decides, and the
 * answer comes back as a change to the worn stack like any other equipment
 * change, which is what lets every player nearby see the suit pour out too.
 *
 * <p>The suit is drawn by a layer on the player and mannequin renderers - the
 * tiles of {@link NanotechShell}, part by part, in each part's current pose -
 * and in first person on the arm, which vanilla draws without layers.
 */
public final class NanotechSuitClient {
    /** Set while this class draws vanilla's first-person arm itself. */
    private static boolean drawingArm;

    private NanotechSuitClient() {}

    static void register() {
        EntityRenderersEvent.RegisterRenderers.BUS.addListener(event -> {
            event.registerEntityRenderer(NanotechSuit.LASER.get(), NanotechLaserRenderer::new);
            event.registerEntityRenderer(NanotechSuit.MISSILE.get(), NanotechMissileRenderer::new);
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(NanotechSuitClient::onClientTick);
        EntityRenderersEvent.AddLayers.BUS.addListener(NanotechSuitClient::addLayers);
        RenderArmEvent.BUS.addListener((Predicate<RenderArmEvent>) NanotechSuitClient::onRenderArm);
        RenderAvatarEvent.Pre.BUS.addListener((Consumer<RenderAvatarEvent.Pre>) NanotechSuitClient::onRenderAvatar);
    }

    private static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = Minecraft.getInstance().level;
        if (player != null && level != null && !Minecraft.getInstance().isPaused()) {
            thrusters(level, player);
        }
    }

    /**
     * Where the jets are, in blocks from the wearer's feet at rest: sideways
     * (positive to their right) and up. The palms are the bottoms of the
     * hanging arms, the soles the bottoms of the legs.
     */
    private static final double[][] JETS = {
        {0.375, 0.75}, {-0.375, 0.75},     // palms
        {0.12, 0.0}, {-0.12, 0.0}};        // boot soles

    /**
     * Flames from the palms and boot soles of everyone flying in a deployed
     * suit. Every client spawns these for every player it can see, so all of
     * them see the same jets and nothing is sent for it.
     *
     * <p>Whether another player is flying is not something a client is told
     * - abilities are only ever sent to their owner - so for anyone else it is
     * read off what is: in the air, not in water, not riding. That also lights
     * the jets on a fall, which is what the suit would do anyway. The local
     * player's own flight is known exactly.
     *
     * <p>Each flame is placed somewhere along the tick's movement rather than
     * at its end, so fast flight leaves a trail rather than a dotted line.
     */
    private static void thrusters(ClientLevel level, LocalPlayer self) {
        for (Player player : level.players()) {
            if (player.isSpectator() || player.isInvisible() || !NanotechSuit.deployed(player)) {
                continue;
            }
            boolean flying = player == self ? player.getAbilities().flying
                : !player.onGround() && !player.isInWater() && !player.isPassenger();
            if (!flying) {
                continue;
            }
            RandomSource random = player.getRandom();
            double yaw = Math.toRadians(player.yBodyRot);
            // the wearer's right, flat on the ground
            double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
            float scale = player.getScale();
            for (double[] jet : JETS) {
                for (int i = 0; i < 2; i++) {
                    double t = random.nextDouble();
                    double x = Mth.lerp(t, player.xo, player.getX()) + rightX * jet[0] * scale;
                    double y = Mth.lerp(t, player.yo, player.getY()) + jet[1] * scale;
                    double z = Mth.lerp(t, player.zo, player.getZ()) + rightZ * jet[0] * scale;
                    level.addParticle(ParticleTypes.FLAME, x, y, z,
                        (random.nextDouble() - 0.5) * 0.02, -0.12 - random.nextDouble() * 0.1,
                        (random.nextDouble() - 0.5) * 0.02);
                }
                if (random.nextInt(4) == 0) {
                    level.addParticle(ParticleTypes.SMOKE,
                        player.getX() + rightX * jet[0] * scale, player.getY() + jet[1] * scale - 0.2,
                        player.getZ() + rightZ * jet[0] * scale, 0.0, -0.05, 0.0);
                }
            }
        }
    }

    /** How much of the suit is out this frame. */
    static float progress(ItemStack suit) {
        return progress(NanotechSuit.state(suit), NanotechSuit.DEPLOY_TICKS);
    }

    /** How far the arm blade is out this frame. */
    static float bladeProgress(ItemStack suit) {
        return progress(NanotechSuit.blade(suit), NanotechSuit.BLADE_TICKS);
    }

    private static float progress(NanotechSuit.State state, int ticks) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return state.deployed() ? 1.0F : 0.0F;
        }
        return state.progress(minecraft.level.getGameTime()
            + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false), ticks);
    }

    private static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerModelType type : event.getModelTypes()) {
            attach(event.getPlayerRenderer(type));
            attach(event.getMannequinRenderer(type));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void attach(EntityRenderer<?, ?> renderer) {
        if (renderer instanceof LivingEntityRenderer living
            && living.getModel() instanceof HumanoidModel<?>) {
            living.addLayer(new Layer(living));
        }
    }

    /**
     * Third person: the wearer's own overlay layer - hat, jacket, sleeves,
     * trousers - turned off on each part the fill has reached, before the
     * model is posed from these flags. It sits a quarter of a pixel out and
     * would cover the suit's base layer; the suit brings its own.
     */
    private static void onRenderAvatar(RenderAvatarEvent.Pre event) {
        AvatarRenderState state = event.getState();
        ItemStack suit = worn(state);
        if (state.isInvisible || !(suit.getItem() instanceof NanotechSuitItem)) {
            return;
        }
        float progress = progress(suit);
        NanotechShell shell = NanotechShell.get();
        state.showHat &= !shell.reached(NanotechShell.HEAD, progress);
        state.showJacket &= !shell.reached(NanotechShell.BODY, progress);
        state.showRightSleeve &= !shell.reached(NanotechShell.RIGHT_ARM, progress);
        state.showLeftSleeve &= !shell.reached(NanotechShell.LEFT_ARM, progress);
        state.showRightPants &= !shell.reached(NanotechShell.RIGHT_LEG, progress);
        state.showLeftPants &= !shell.reached(NanotechShell.LEFT_LEG, progress);
        aimFiringArms(state);
    }

    /** The pose of an arm firing its repulsor, made the first time it is asked for. */
    static final class Pose {
        static final HumanoidModel.ArmPose REPULSOR = HumanoidModel.ArmPose.create(
            "HILLYSILLYMOD_REPULSOR", false, false, NanotechSuitClient::aimArm);
    }

    /**
     * Raise each arm whose hand is firing. Every client can see which: a
     * hand's beam is an entity, owned by the wearer, kept at the palm - so it
     * is always within a couple of blocks of them. Setting the pose here, on
     * the render state, is what lets vanilla's own posing do the rest, since
     * the model is posed from the state after this event.
     */
    private static void aimFiringArms(AvatarRenderState state) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        AABB near = new AABB(state.x, state.y, state.z, state.x, state.y, state.z).inflate(3.0);
        for (NanotechLaser beam : level.getEntitiesOfClass(NanotechLaser.class, near,
            beam -> beam.ownerId() == state.id && beam.emitter().hand())) {
            if (beam.emitter() == NanotechLaser.Emitter.RIGHT_HAND) {
                state.rightArmPose = Pose.REPULSOR;
            } else {
                state.leftArmPose = Pose.REPULSOR;
            }
        }
    }

    /**
     * Straight out along the line of sight, palm first - vanilla's aim of a
     * drawn bow, one-handed. The head is posed before the arms, so its turn is
     * the look relative to the body.
     */
    private static void aimArm(HumanoidModel<? extends HumanoidRenderState> model,
                               HumanoidRenderState state, HumanoidArm arm) {
        ModelPart part = model.getArm(arm);
        part.xRot = model.head.xRot - (float) (Math.PI / 2);
        part.yRot = model.head.yRot + (arm == HumanoidArm.RIGHT ? -0.1F : 0.1F);
        part.zRot = 0.0F;
    }

    /**
     * First person: once the fill reaches the arm in view, vanilla's arm is
     * drawn again here without its sleeve, the suit over it, and vanilla's own
     * draw is cancelled. Before then it is left alone. Vanilla draws the arm
     * at its resting pivot, tipped out a little; so does this.
     */
    private static boolean onRenderArm(RenderArmEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (drawingArm || player == null || player.isInvisible()) {
            return false;
        }
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(chest.getItem() instanceof NanotechSuitItem)) {
            return false;
        }
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        int part = right ? NanotechShell.RIGHT_ARM : NanotechShell.LEFT_ARM;
        float progress = progress(chest);
        NanotechShell shell = NanotechShell.get();
        boolean covered = progress > 0.0F && shell.reached(part, progress);
        // The blade is on the main arm, which is the one drawn with an empty hand.
        float blade = event.getArm() == player.getMainArm() ? bladeProgress(chest) : 0.0F;
        if (!covered && blade <= 0.0F) {
            return false;
        }
        PoseStack poseStack = event.getPoseStack();
        if (covered) {
            AvatarRenderer<AbstractClientPlayer> renderer =
                Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);
            Identifier skin = player.getSkin().body().texturePath();
            // This fires the event again; the flag lets that one through.
            drawingArm = true;
            try {
                if (right) {
                    renderer.renderRightHand(poseStack, event.getNodeCollector(), event.getPackedLight(), skin, false);
                } else {
                    renderer.renderLeftHand(poseStack, event.getNodeCollector(), event.getPackedLight(), skin, false);
                }
            } finally {
                drawingArm = false;
            }
        }
        poseStack.pushPose();
        poseStack.translate((right ? -5.0F : 5.0F) / 16.0F, 2.0F / 16.0F, 0.0F);
        poseStack.mulPose(new Quaternionf().rotationZ(right ? 0.1F : -0.1F));
        if (covered) {
            shell.submit(part, poseStack, event.getNodeCollector(), progress, event.getPackedLight());
        }
        NanotechBlade.submit(poseStack, event.getNodeCollector(), blade, right, event.getPackedLight(),
            NanotechBlade.FIRST_PERSON);
        poseStack.popPose();
        // Vanilla's own arm is replaced only where the suit covers it; a blade
        // alone goes on top of it.
        return covered;
    }

    /**
     * What the entity has on its chest. Not {@code state.chestEquipment}:
     * vanilla only copies a chest item into the render state if it has an
     * armour asset to draw, and the suit deliberately has none, so that field
     * is always empty for it. The entity itself is asked instead.
     */
    private static ItemStack worn(HumanoidRenderState state) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && state instanceof AvatarRenderState avatar
            && level.getEntity(avatar.id) instanceof LivingEntity wearer) {
            return wearer.getItemBySlot(EquipmentSlot.CHEST);
        }
        return state.chestEquipment;
    }

    private static final class Layer<S extends HumanoidRenderState, M extends EntityModel<? super S>>
        extends RenderLayer<S, M> {

        Layer(LivingEntityRenderer<?, S, M> renderer) {
            super(renderer);
        }

        @Override
        public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                           S state, float yRot, float xRot) {
            if (state.isInvisible || state.isBaby
                || !(this.getParentModel() instanceof HumanoidModel<?> model)) {
                return;
            }
            ItemStack suit = worn(state);
            if (!(suit.getItem() instanceof NanotechSuitItem)) {
                return;
            }
            float progress = progress(suit);
            NanotechShell shell = NanotechShell.get();
            // in NanotechShell's part order
            ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm,
                model.rightLeg, model.leftLeg};
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].visible || !shell.reached(i, progress)) {
                    continue;
                }
                poseStack.pushPose();
                model.root().translateAndRotate(poseStack);
                parts[i].translateAndRotate(poseStack);
                shell.submit(i, poseStack, collector, progress, lightCoords);
                poseStack.popPose();
            }
            float blade = bladeProgress(suit);
            if (blade > 0.0F) {
                boolean right = state.mainArm == HumanoidArm.RIGHT;
                ModelPart arm = right ? model.rightArm : model.leftArm;
                poseStack.pushPose();
                model.root().translateAndRotate(poseStack);
                arm.translateAndRotate(poseStack);
                NanotechBlade.submit(poseStack, collector, blade, right, lightCoords, 1.0F);
                poseStack.popPose();
            }
        }
    }
}
