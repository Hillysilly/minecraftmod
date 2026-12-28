package com.hillysilly.hillysillymod;

import com.hillysilly.hillysillymod.ability.Abilities;
import com.hillysilly.hillysillymod.ability.AbilityComponents;
import com.hillysilly.hillysillymod.ability.AbilityEvents;
import com.hillysilly.hillysillymod.block.BlockContent;
import com.hillysilly.hillysillymod.block.BlockDefinitions;
import com.hillysilly.hillysillymod.client.HillysillyClient;
import com.hillysilly.hillysillymod.deep.DeepContent;
import com.hillysilly.hillysillymod.entity.Crab;
import com.hillysilly.hillysillymod.entity.Jellyfish;
import com.hillysilly.hillysillymod.entity.HermitCrab;
import com.hillysilly.hillysillymod.entity.Coelacanth;
import com.hillysilly.hillysillymod.entity.Barracuda;
import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import com.hillysilly.hillysillymod.entity.Anglerfish;
import com.hillysilly.hillysillymod.entity.ElectricEel;
import com.hillysilly.hillysillymod.entity.EntityContent;
import com.hillysilly.hillysillymod.food.FoodContent;
import com.hillysilly.hillysillymod.entity.Merfolk;
import com.hillysilly.hillysillymod.entity.SeaDragon;
import com.hillysilly.hillysillymod.entity.Shark;
import com.hillysilly.hillysillymod.entity.Tortoise;
import com.hillysilly.hillysillymod.entity.TyphoonSpirit;
import com.hillysilly.hillysillymod.loot.LootContent;
import com.hillysilly.hillysillymod.ore.OreContent;
import com.hillysilly.hillysillymod.ore.OreDefinitions;
import com.hillysilly.hillysillymod.ore.OreEntry;
import com.hillysilly.hillysillymod.reef.ReefContent;
import com.hillysilly.hillysillymod.sea.SeaBandEvents;
import com.hillysilly.hillysillymod.sea.SeaBands;
import com.hillysilly.hillysillymod.trophy.TrophyContent;
import com.hillysilly.hillysillymod.turtle.ShellingTooltip;
import com.hillysilly.hillysillymod.turtle.TurtleComponents;
import com.hillysilly.hillysillymod.turtle.TurtleRitual;
import com.hillysilly.hillysillymod.vanilla.VanillaOverrides;
import com.hillysilly.hillysillymod.weapon.ElectricEelRod;
import com.hillysilly.hillysillymod.weapon.WeaponComponents;
import com.hillysilly.hillysillymod.weapon.WeaponContent;
import com.hillysilly.hillysillymod.worldgen.WorldgenContent;
import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

import java.util.List;

/**
 * Hillysilly Mod.
 * <p>
 * Part generated, part hand-written. Ores, tiers, special weapons, terrain
 * blocks, trophies and cuts of meat come from JSON under
 * {@code /hillysilly_*}, generated from {@code python_scripts/} by
 * {@code generate_ore_mod.py}, which also recolours the textures and writes the
 * models, loot, recipes, tags and worldgen that go with them - that is what the
 * five {@code entries()} calls below load. Everything else - the mobs, the Deep
 * Sea, its features and structures - is Java, registered alongside.
 */
@Mod(HillysillyMod.MODID)
public final class HillysillyMod {
    public static final String MODID = "hillysillymod";

    private static final Logger LOGGER = LogUtils.getLogger();

    public HillysillyMod(FMLJavaModLoadingContext context) {
        var modBusGroup = context.getModBusGroup();

        // Force the ore definitions to load and populate the deferred registers
        // before those registers are handed to the mod bus below.
        int ores = OreContent.entries().size();
        int weapons = WeaponContent.entries().size();
        int terrain = BlockContent.entries().size();
        int trophies = TrophyContent.entries().size();
        int cuts = FoodContent.entries().size();

        OreContent.BLOCKS.register(modBusGroup);
        OreContent.ITEMS.register(modBusGroup);
        OreContent.CREATIVE_MODE_TABS.register(modBusGroup);
        WeaponContent.ITEMS.register(modBusGroup);
        WeaponContent.BLOCKS.register(modBusGroup);
        HillysillyEffects.EFFECTS.register(modBusGroup);
        BlockContent.BLOCKS.register(modBusGroup);
        BlockContent.ITEMS.register(modBusGroup);
        TrophyContent.ITEMS.register(modBusGroup);
        FoodContent.ITEMS.register(modBusGroup);
        LootContent.SERIALIZERS.register(modBusGroup);
        AbilityComponents.TYPES.register(modBusGroup);
        WeaponComponents.TYPES.register(modBusGroup);
        TurtleComponents.TYPES.register(modBusGroup);
        EntityContent.register(modBusGroup);
        // the coral reef's two block-shaped animals
        ReefContent.register(modBusGroup);
        // the deep ocean's two blocks that do something
        DeepContent.register(modBusGroup);
        // tungsten-titanium plate, the armour with a shape of its own
        com.hillysilly.hillysillymod.armor.PlateArmorContent.register(modBusGroup);
        // ring 3's assassins (hidden fake players with the PvP brain), and
        // the cloak one drops, which keeps the rest away
        com.hillysilly.hillysillymod.assassin.AssassinContent.register(modBusGroup);
        // the arc reactor a whole suit pours out of, on a key
        com.hillysilly.hillysillymod.nanotech.NanotechSuit.register(modBusGroup);
        // the one piece of terrain that has to look around before it builds
        WorldgenContent.register(modBusGroup);
        // the dimension's one fluid, and the block that holds it
        com.hillysilly.hillysillymod.fluid.FluidContent.register(modBusGroup);
        // /gamerule creativejarvis, which lets Jarvis run commands
        com.hillysilly.hillysillymod.jarvis.JarvisRules.RULES.register(modBusGroup);
        // a player's own network: its hub, and the combat drones on it
        com.hillysilly.hillysillymod.hub.HubContent.register(modBusGroup);
        // the blueprint table, and the five prints it draws
        com.hillysilly.hillysillymod.blueprint.BlueprintContent.register(modBusGroup);
        // the transformation effects and the potions that give them
        com.hillysilly.hillysillymod.transform.TransformationContent.register(modBusGroup);

        // the mod's only client-side code: the sea dragon has to be drawn
        HillysillyClient.register(modBusGroup);

        FMLCommonSetupEvent.getBus(modBusGroup).addListener(this::commonSetup);

        // Everything that changes vanilla is left out when only the AI
        // players are wanted; see AiOnly.
        if (AiOnly.ON) {
            LOGGER.info("Vanilla world: only the AI players of this mod are in use");
            AiOnly.register();
        } else {
            // Armour past vanilla's 20-point ceiling only matters because of this
            ExtendedArmor.register();

            // Components are gathered lazily, but the first item can be built very
            // early, so this has to be listening before anything else happens.
            VanillaOverrides.register();

            // Exploration rings: mobs get (ring + 1)^2 times the health the
            // further from 0,0 they first appear.
            com.hillysilly.hillysillymod.ring.RingHealth.register();
            // ...and nights get longer.
            com.hillysilly.hillysillymod.ring.RingNight.register();
        }

        // Set bonuses and the rest hang off these; what they do is decided by
        // the ore definitions, which have already been read by now.
        AbilityEvents.register();

        // The current an eel rod's line carries, which is watched for on
        // the angler rather than inside vanilla's own bobber.
        ElectricEelRod.register();

        // The one part of a depth band that is not rendering: the warden's
        // darkness, down where being unable to see is the point.
        SeaBandEvents.register();

        // The sea itself, past the depth your armour is rated for, and the
        // line on the armour that says how deep that is.
        com.hillysilly.hillysillymod.sea.CrushingDepth.register();
        com.hillysilly.hillysillymod.sea.CrushTooltip.register();

        // The bubble column over scorching magma, three times vanilla's pull.
        com.hillysilly.hillysillymod.deep.ScorchingColumn.register();

        // Turning drowned mithril armour into turtle armour on an armour
        // stand. Both halves are here rather than in the client package: the
        // tooltip runs wherever tooltips are built, and the ritual's own
        // listeners check which side they are on.
        TurtleRitual.register();
        ShellingTooltip.register();

        // Chat that starts with "jarvis" goes to Claude, through a bridge
        // script that only runs on this machine; without it, Jarvis is offline.
        com.hillysilly.hillysillymod.jarvis.Jarvis.register();

        // Super Saiyan and the rest: which form each player is in, and
        // telling everyone who can see them.
        com.hillysilly.hillysillymod.transform.Transformation.register();

        // /player: Carpet's fake players - server-side players with no
        // client, driven by commands, that fight and build by the real rules.
        com.hillysilly.hillysillymod.fakeplayer.FakePlayers.register();

        // /aiplayer: players run by Claude Code, a big model for the plan and
        // a quick one for the next few seconds, on top of the same bodies.
        com.hillysilly.hillysillymod.aiplayer.AiPlayers.register();

        SpawnPlacementRegisterEvent.BUS.addListener(EntityContent::spawnPlacements);

        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        if (weapons > 0) {
            LOGGER.debug("{} special weapon(s) queued for registration", weapons);
        }
        if (terrain > 0) {
            LOGGER.debug("{} terrain block(s) queued for registration", terrain);
        }
        if (trophies > 0) {
            LOGGER.debug("{} mob trophy item(s) queued for registration", trophies);
        }
        if (cuts > 0) {
            LOGGER.debug("{} cut(s) of meat queued for registration", cuts);
        }

        if (ores == 0) {
            LOGGER.warn("No ore definitions were loaded - run generate_ore_mod.py "
                + "to populate /hillysilly_ores");
        }
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        // Config has loaded by now, and no entity has resolved its attributes
        // yet, so this is the moment to lift the vanilla armour ceilings.
        if (!AiOnly.ON) {
            AttributeCaps.apply(Config.armorCap, Config.armorToughnessCap,
                Config.attackDamageCap, Config.maxHealthCap);
        }

        // Both halves of the ability contract, checked while the game is still
        // starting: the catalog against what is implemented, and then which
        // items carry what, now that the item registry can answer.
        Abilities.checkCatalog(OreDefinitions.readAbilityCatalog());
        AbilityEvents.index(OreContent.entries(), WeaponContent.entries());

        // The same shape of contract for the shelling ritual: the generator
        // writes down which items it is made of, and only this side can say
        // whether those items were actually registered.
        TurtleRitual.index();

        // The other half of the same contract, for the terrain blocks: the
        // generator refuses a sound it does not list, but only this side knows
        // whether a listed one can become a real SoundType.
        BlockContent.checkVocabulary(BlockDefinitions.readVocabulary("sounds"),
            BlockDefinitions.readVocabulary("map_colors"));

        for (var tint : SeaBands.tints().values()) {
            LOGGER.info("Biome '{}' takes {}% of the water colour as #{}, "
                    + "up to y {} and fading over {}",
                tint.biome(), Math.round(tint.strength() * 100.0F),
                String.format("%06x", tint.fogColor()), tint.maxY(),
                Math.round(tint.fade()));
        }

        for (var band : SeaBands.all()) {
            LOGGER.info("Depth band '{}' (y {}..{}, sight {}-{}{}, draw {})",
                band.name(), band.minY(), band.maxY(),
                band.fogStart(), band.fogEnd(),
                band.nightVision() ? "" : ", fixed",
                band.renderDistance() > 0
                    ? band.renderDistance() + " chunks at most"
                    : "whatever the player asked for");
        }

        for (var block : BlockContent.entries()) {
            var definition = block.definition();
            LOGGER.info("Registered block '{}' ({} hardness, {}, drops {})",
                definition.name(), definition.hardness(),
                "none".equals(definition.tool())
                    ? "no tool" : definition.tool(),
                definition.requiresTool()
                    ? "only with the right tool" : "for anything");
        }

        for (var weapon : WeaponContent.entries()) {
            var scaling = weapon.definition().scaling();
            // Counted the way the ore line above counts them, and for the same
            // reason: an ability that failed to build is logged as an error and
            // then silently absent, so the only way to see it went missing is a
            // count that disagrees with the definition.
            int built = weapon.abilities().values().stream().mapToInt(List::size).sum();
            String abilities = built == 0 ? "" : ", " + built + " ability/abilities";
            if (scaling != null) {
                LOGGER.info("Registered weapon '{}' (length {}-{}, starting at {}{})",
                    weapon.definition().name(), scaling.minLength(),
                    scaling.maxLength(), scaling.length(), abilities);
            } else {
                LOGGER.info("Registered weapon '{}' ({} damage, {} per second{})",
                    weapon.definition().name(), weapon.definition().damage(),
                    weapon.definition().attackSpeed(), abilities);
            }
        }

        double dragonHealth =
            SeaDragon.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH);
        LOGGER.info("Registered mob '{}' ({}-{} health, size 1x-{}x, hostile)",
            EntityContent.SEA_DRAGON.get().getDescriptionId(),
            dragonHealth, dragonHealth * SeaDragon.MAX_SIZE, SeaDragon.MAX_SIZE);
        LOGGER.info("Registered mob '{}' ({} health, neutral)",
            EntityContent.MERFOLK.get().getDescriptionId(),
            Merfolk.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, belly only)",
            EntityContent.TORTOISE.get().getDescriptionId(),
            Tortoise.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, hunts the wounded)",
            EntityContent.SHARK.get().getDescriptionId(),
            Shark.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, sideways and in numbers)",
            EntityContent.CRAB.get().getDescriptionId(),
            Crab.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, arcs through water)",
            EntityContent.ELECTRIC_EEL.get().getDescriptionId(),
            ElectricEel.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, circles and throws)",
            EntityContent.TYPHOON_SPIRIT.get().getDescriptionId(),
            TyphoonSpirit.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, passive hazard, stings on contact)",
            EntityContent.JELLYFISH.get().getDescriptionId(),
            Jellyfish.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, waits and lunges)",
            EntityContent.ANGLERFISH.get().getDescriptionId(),
            Anglerfish.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile in threes, otherwise not)",
            EntityContent.BARRACUDA.get().getDescriptionId(),
            Barracuda.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, hostile, only hittable out of the shell)",
            EntityContent.HERMIT_CRAB.get().getDescriptionId(),
            HermitCrab.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));
        LOGGER.info("Registered mob '{}' ({} health, harmless)",
            EntityContent.COELACANTH.get().getDescriptionId(),
            Coelacanth.createAttributes().build().getBaseValue(Attributes.MAX_HEALTH));

        for (OreEntry entry : OreContent.entries()) {
            int abilities = entry.abilities().values().stream().mapToInt(List::size).sum();
            LOGGER.info("Registered ore '{}' ({} item(s), {} ability/abilities)",
                entry.definition().name(), entry.tabItems().size(), abilities);
        }
    }
}
