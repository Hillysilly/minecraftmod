package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.armor.PlateArmorContent;
import com.hillysilly.hillysillymod.armor.PlateArmorItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.EntityRenderersEvent;

import java.util.List;

/**
 * The lights in tungsten-titanium plate: the helmet's neon visor and the disc
 * in the chest.
 *
 * <p>Armour is drawn lit by the world like any other surface, so nothing on it
 * can glow by itself. This layer draws the helmet and the chestplate a second
 * time, over the first, with the glow sheet - the lit pixels alone, the rest
 * clear - through the render type an enderman's or a spider's eyes use, which
 * ignores the light around it. Same model, same pose, so the glow lands exactly
 * on the pixels it lights.
 *
 * <p>It goes on everything that can wear armour, which vanilla gives no one
 * list of: the players, then each humanoid mob by name.
 */
public final class PlateArmorGlow<S extends HumanoidRenderState, M extends EntityModel<? super S>>
    extends RenderLayer<S, M> {

    private static final Identifier GLOW = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/" + PlateArmorContent.SET + "_glow.png");

    /** Everything else that wears armour, beyond players and mannequins. */
    private static final List<EntityType<?>> WEARERS = List.of(
        EntityTypes.ARMOR_STAND,
        EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.DROWNED, EntityTypes.ZOMBIE_VILLAGER,
        EntityTypes.GIANT,
        EntityTypes.SKELETON, EntityTypes.STRAY, EntityTypes.WITHER_SKELETON,
        EntityTypes.BOGGED, EntityTypes.PARCHED,
        EntityTypes.PIGLIN, EntityTypes.PIGLIN_BRUTE, EntityTypes.ZOMBIFIED_PIGLIN);

    private PlateArmorGlow(LivingEntityRenderer<?, S, M> renderer) {
        super(renderer);
    }

    static void register() {
        EntityRenderersEvent.AddLayers.BUS.addListener(PlateArmorGlow::addLayers);
    }

    private static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerModelType type : event.getModelTypes()) {
            attach(event.getPlayerRenderer(type));
            attach(event.getMannequinRenderer(type));
        }
        for (EntityType<?> type : WEARERS) {
            attach(event.getEntityRenderer(cast(type)));
        }
        // this mod's own drowned
        attach(event.getEntityRenderer(cast(com.hillysilly.hillysillymod.entity.EntityContent.LOST_SOUL.get())));
    }

    @SuppressWarnings("unchecked")
    private static <T extends net.minecraft.world.entity.LivingEntity> EntityType<T> cast(EntityType<?> type) {
        return (EntityType<T>) type;
    }

    /** Add the layer if this is a renderer that draws a humanoid, and not otherwise. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void attach(EntityRenderer<?, ?> renderer) {
        if (renderer instanceof LivingEntityRenderer living
            && living.getModel() instanceof HumanoidModel<?>) {
            living.addLayer(new PlateArmorGlow(living));
        }
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                       S state, float yRot, float xRot) {
        if (state.isInvisible || state.isBaby) {
            return;
        }
        glow(poseStack, collector, state, state.headEquipment, EquipmentSlot.HEAD);
        glow(poseStack, collector, state, state.chestEquipment, EquipmentSlot.CHEST);
    }

    private void glow(PoseStack poseStack, SubmitNodeCollector collector, S state,
                      ItemStack worn, EquipmentSlot slot) {
        if (!(worn.getItem() instanceof PlateArmorItem)) {
            return;
        }
        HumanoidModel<HumanoidRenderState> model = PlateArmorClient.INSTANCE.model(slot);
        if (model != null) {
            collector.submitModel(model, state, poseStack, RenderTypes.eyes(GLOW),
                LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        }
    }
}
