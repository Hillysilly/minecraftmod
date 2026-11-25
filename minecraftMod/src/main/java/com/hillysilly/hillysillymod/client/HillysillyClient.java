package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.entity.BoneSwimmerModel;
import com.hillysilly.hillysillymod.entity.BoneSwimmerRenderer;
import com.hillysilly.hillysillymod.entity.EntityContent;
import com.hillysilly.hillysillymod.entity.LostSoulRenderer;
import com.hillysilly.hillysillymod.entity.StoneGolemModel;
import com.hillysilly.hillysillymod.entity.StoneGolemRenderer;
import com.hillysilly.hillysillymod.entity.VentFeederModel;
import com.hillysilly.hillysillymod.entity.VentFeederRenderer;
import com.hillysilly.hillysillymod.entity.JellyfishModel;
import com.hillysilly.hillysillymod.entity.JellyfishRenderer;
import com.hillysilly.hillysillymod.entity.AnglerfishModel;
import com.hillysilly.hillysillymod.entity.AnglerfishRenderer;
import com.hillysilly.hillysillymod.entity.BarracudaModel;
import com.hillysilly.hillysillymod.entity.BarracudaRenderer;
import com.hillysilly.hillysillymod.entity.HermitCrabModel;
import com.hillysilly.hillysillymod.entity.HermitCrabRenderer;
import com.hillysilly.hillysillymod.entity.CoelacanthModel;
import com.hillysilly.hillysillymod.entity.CoelacanthRenderer;
import com.hillysilly.hillysillymod.entity.CrabModel;
import com.hillysilly.hillysillymod.entity.CrabRenderer;
import com.hillysilly.hillysillymod.entity.ElectricEelModel;
import com.hillysilly.hillysillymod.entity.ElectricEelRenderer;
import com.hillysilly.hillysillymod.entity.MerfolkModel;
import com.hillysilly.hillysillymod.entity.MerfolkRenderer;
import com.hillysilly.hillysillymod.entity.SeaDragonModel;
import com.hillysilly.hillysillymod.entity.SharkModel;
import com.hillysilly.hillysillymod.entity.SharkRenderer;
import com.hillysilly.hillysillymod.entity.TortoiseModel;
import com.hillysilly.hillysillymod.entity.TyphoonSpiritModel;
import com.hillysilly.hillysillymod.entity.TyphoonSpiritRenderer;
import com.hillysilly.hillysillymod.entity.TortoiseRenderer;
import com.hillysilly.hillysillymod.entity.SeaDragonRenderer;
import com.hillysilly.hillysillymod.reef.ClamModel;
import com.hillysilly.hillysillymod.reef.ClamRenderer;
import com.hillysilly.hillysillymod.reef.ReefContent;
import com.hillysilly.hillysillymod.reef.StarfishModel;
import com.hillysilly.hillysillymod.reef.StarfishRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * The only part of the mod that exists on the client alone.
 *
 * <p>Everything else here is data - textures and models the generator writes,
 * which the client picks up without being told. A mob is the exception: its
 * model geometry and its renderer are code, and code that touches rendering
 * cannot be loaded on a server at all. Hence this class, called from the mod
 * constructor behind a {@link FMLEnvironment#dist} check so the server
 * never so much as resolves it.
 */
public final class HillysillyClient {
    private HillysillyClient() {}

    /** Subscribe the client-only registrations. Safe to call on any side. */
    public static void register(net.minecraftforge.eventbus.api.bus.BusGroup modBusGroup) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        Registrations.register();
        // Menu screens are bound once the registries exist: the menu type is
        // not there yet while the mod is being constructed.
        net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent.getBus(modBusGroup).addListener(
            event -> event.enqueueWork(() -> {
                net.minecraft.client.gui.screens.MenuScreens.register(
                    com.hillysilly.hillysillymod.hub.HubContent.SUIT_DOCK.get(), SuitDockScreen::new);
                net.minecraft.client.gui.screens.MenuScreens.register(
                    com.hillysilly.hillysillymod.blueprint.BlueprintContent.TABLE_MENU.get(),
                    BlueprintTableScreen::new);
                net.minecraft.client.gui.screens.MenuScreens.register(
                    com.hillysilly.hillysillymod.blueprint.BlueprintContent.ASSEMBLY_MENU.get(),
                    SuitAssemblyScreen::new);
            }));
    }

    /**
     * Held apart in its own class so that the check above happens before the
     * JVM has any reason to load a class mentioning client-only types.
     * <p>
     * This is the <em>only</em> thing keeping the renderers off a server. They
     * carry no {@code @OnlyIn}: this Forge refuses to load a mod class that has
     * one - "no longer supported as it slowed down startup times" - and throws
     * as the annotated class is read, which on a client is during game init.
     * Reaching them solely from behind the dist check above is what replaces it.
     */
    private static final class Registrations {
        static void register() {
            SeaFog.register();
            // How far you can see is the fog's business; how far the client
            // bothers to draw is this one. See SeaRenderDistance.
            SeaRenderDistance.register();
            ElectricHearts.register();
            // Which move of the combo each player is on - see ComboSwordClient.
            SwordCombo.register();
            // The visor and chest disc of tungsten-titanium plate.
            PlateArmorGlow.register();
            // The nanotech suit's key, and the suit pouring out over the body.
            NanotechSuitClient.register();
            // Jarvis's light in the corner while the suit is out.
            JarvisHud.register();
            // Jarvis's screenshots, which only a client can take.
            JarvisCamera.register();
            // Jarvis's fight assist: aim held on the target, clean hits only.
            FightAssistClient.register();
            // Push to talk: hold the key, speak, let go.
            JarvisVoiceClient.register();
            // Jarvis's settings, on a key.
            JarvisSuitScreen.register();
            // The network hub's screen: allies, drones and their modes.
            HubScreen.register();
            // The aura around anyone transformed.
            TransformationClient.register();
            // Every ability on five keys, top right: the suit's and the forms'.
            AbilityBar.register();
            // Before the first resource load reads an item definition
            // naming hillysillymod:trident.
            OreTridentModel.register();
            // Without this abyssal lava draws as the missing texture: 26.2
            // bakes fluid models from a hard-coded map of the four vanilla
            // fluids. See AbyssalLavaModel.
            AbyssalLavaModel.register();
            EntityRenderersEvent.RegisterLayerDefinitions.BUS.addListener(Registrations::layers);
            EntityRenderersEvent.RegisterRenderers.BUS.addListener(Registrations::renderers);
        }

        static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
            event.registerLayerDefinition(SeaDragonRenderer.LAYER,
                SeaDragonModel::createBodyLayer);
            event.registerLayerDefinition(MerfolkRenderer.LAYER,
                MerfolkModel::createBodyLayer);
            event.registerLayerDefinition(TortoiseRenderer.LAYER,
                TortoiseModel::createBodyLayer);
            event.registerLayerDefinition(TyphoonSpiritRenderer.LAYER,
                TyphoonSpiritModel::createBodyLayer);
            event.registerLayerDefinition(ElectricEelRenderer.LAYER,
                ElectricEelModel::createBodyLayer);
            event.registerLayerDefinition(SharkRenderer.LAYER,
                SharkModel::createBodyLayer);
            event.registerLayerDefinition(CrabRenderer.LAYER,
                CrabModel::createBodyLayer);
            event.registerLayerDefinition(JellyfishRenderer.LAYER,
                JellyfishModel::createBodyLayer);
            event.registerLayerDefinition(com.hillysilly.hillysillymod.hub.CombatDroneRenderer.LAYER,
                com.hillysilly.hillysillymod.hub.CombatDroneModel::createBodyLayer);
            event.registerLayerDefinition(AnglerfishRenderer.LAYER,
                AnglerfishModel::createBodyLayer);
            event.registerLayerDefinition(BarracudaRenderer.LAYER,
                BarracudaModel::createBodyLayer);
            event.registerLayerDefinition(HermitCrabRenderer.LAYER,
                HermitCrabModel::createBodyLayer);
            event.registerLayerDefinition(CoelacanthRenderer.LAYER,
                CoelacanthModel::createBodyLayer);
            // the reef's two hiding animals
            event.registerLayerDefinition(StarfishRenderer.LAYER,
                StarfishModel::createBodyLayer);
            event.registerLayerDefinition(ClamRenderer.LAYER,
                ClamModel::createBodyLayer);

            // The deep ocean. Three of these are the same model class with
            // different rib counts and two are the same model class with
            // different postures - see BoneSwimmerModel and StoneGolemModel
            // for why those are parameters rather than five more classes.
            event.registerLayerDefinition(BoneSwimmerRenderer.FISH_LAYER,
                () -> BoneSwimmerModel.createBodyLayer(BoneSwimmerModel.FISH));
            event.registerLayerDefinition(BoneSwimmerRenderer.SHARK_LAYER,
                () -> BoneSwimmerModel.createBodyLayer(BoneSwimmerModel.SHARK));
            event.registerLayerDefinition(BoneSwimmerRenderer.WHALE_LAYER,
                () -> BoneSwimmerModel.createBodyLayer(BoneSwimmerModel.WHALE));
            event.registerLayerDefinition(VentFeederRenderer.LAYER,
                VentFeederModel::createBodyLayer);
            event.registerLayerDefinition(StoneGolemRenderer.ROCK_LAYER,
                StoneGolemModel::createBodyLayer);
            event.registerLayerDefinition(StoneGolemRenderer.LAVA_LAYER,
                StoneGolemModel::createBodyLayer);
        }

        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(EntityContent.SEA_DRAGON.get(),
                SeaDragonRenderer::new);
            event.registerEntityRenderer(EntityContent.MERFOLK.get(),
                MerfolkRenderer::new);
            event.registerEntityRenderer(EntityContent.TORTOISE.get(),
                TortoiseRenderer::new);
            event.registerEntityRenderer(EntityContent.TYPHOON_SPIRIT.get(),
                TyphoonSpiritRenderer::new);
            event.registerEntityRenderer(EntityContent.ELECTRIC_EEL.get(),
                ElectricEelRenderer::new);
            event.registerEntityRenderer(EntityContent.SHARK.get(),
                SharkRenderer::new);
            event.registerEntityRenderer(EntityContent.CRAB.get(),
                CrabRenderer::new);
            event.registerEntityRenderer(EntityContent.JELLYFISH.get(),
                JellyfishRenderer::new);
            event.registerEntityRenderer(com.hillysilly.hillysillymod.hub.HubContent.DRONE.get(),
                com.hillysilly.hillysillymod.hub.CombatDroneRenderer::new);
            event.registerEntityRenderer(com.hillysilly.hillysillymod.hub.HubContent.ORBITAL_BEAM.get(),
                com.hillysilly.hillysillymod.hub.OrbitalBeamRenderer::new);
            event.registerEntityRenderer(EntityContent.ANGLERFISH.get(),
                AnglerfishRenderer::new);
            event.registerEntityRenderer(EntityContent.BARRACUDA.get(),
                BarracudaRenderer::new);
            event.registerEntityRenderer(EntityContent.HERMIT_CRAB.get(),
                HermitCrabRenderer::new);
            event.registerEntityRenderer(EntityContent.COELACANTH.get(),
                CoelacanthRenderer::new);
            // vanilla's own, drawing whatever item the projectile carries
            event.registerEntityRenderer(ReefContent.STARFISH.get(),
                StarfishRenderer::new);
            event.registerEntityRenderer(ReefContent.CLAM.get(),
                ClamRenderer::new);

            // The deep ocean. One renderer draws all three skeletons and one
            // draws both golems; each is handed the layer, the skin and, for
            // the golems, the size.
            event.registerEntityRenderer(EntityContent.SKELETON_FISH.get(),
                context -> new BoneSwimmerRenderer(context,
                    BoneSwimmerRenderer.FISH_LAYER,
                    BoneSwimmerRenderer.FISH_TEXTURE, 0.3F));
            event.registerEntityRenderer(EntityContent.SKELETON_SHARK.get(),
                context -> new BoneSwimmerRenderer(context,
                    BoneSwimmerRenderer.SHARK_LAYER,
                    BoneSwimmerRenderer.SHARK_TEXTURE, 0.6F));
            event.registerEntityRenderer(EntityContent.SKELETON_WHALE.get(),
                context -> new BoneSwimmerRenderer(context,
                    BoneSwimmerRenderer.WHALE_LAYER,
                    BoneSwimmerRenderer.WHALE_TEXTURE, 1.1F));
            event.registerEntityRenderer(EntityContent.VENT_FEEDER.get(),
                VentFeederRenderer::new);
            event.registerEntityRenderer(EntityContent.ROCK_GOLEM.get(),
                context -> new StoneGolemRenderer(context,
                    StoneGolemRenderer.ROCK_LAYER, StoneGolemModel.ROCK,
                    StoneGolemRenderer.ROCK_TEXTURE, 1.0F, 1.0F));
            event.registerEntityRenderer(EntityContent.LAVA_GOLEM.get(),
                context -> new StoneGolemRenderer(context,
                    StoneGolemRenderer.LAVA_LAYER, StoneGolemModel.LAVA,
                    StoneGolemRenderer.LAVA_TEXTURE, 1.5F, 1.5F));
            // Vanilla's drowned renderer with one method replaced - see
            // LostSoulRenderer for why that is the whole of it.
            event.registerEntityRenderer(EntityContent.LOST_SOUL.get(),
                LostSoulRenderer::new);
            event.registerEntityRenderer(EntityContent.WATER_BALL.get(),
                context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context));
            // Not the vanilla thrown-item renderer: a boomerang has to turn
            // over, and that one draws a still sprite facing the camera.
            event.registerEntityRenderer(EntityContent.BOOMERANG.get(),
                com.hillysilly.hillysillymod.entity.BoomerangRenderer::new);
            // Vanilla's trident entity, replaced so a thrown ore trident is
            // its own colour in flight - see OreTridentRenderer for why this
            // cannot be done any more gently.
            event.registerEntityRenderer(net.minecraft.world.entity.EntityTypes.TRIDENT,
                OreTridentRenderer::new);
        }
    }
}
