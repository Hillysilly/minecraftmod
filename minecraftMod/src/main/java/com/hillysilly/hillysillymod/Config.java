package com.hillysilly.hillysillymod;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

// An example config class. This is not required, but it's a good idea to have one to keep your config organized.
// Demonstrates how to use Forge's config APIs
@Mod.EventBusSubscriber(modid = HillysillyMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.BooleanValue LOG_DIRT_BLOCK = BUILDER
            .comment("Whether to log the dirt block on common setup")
            .define("logDirtBlock", true);

    private static final ForgeConfigSpec.IntValue MAGIC_NUMBER = BUILDER
            .comment("A magic number")
            .defineInRange("magicNumber", 42, 0, Integer.MAX_VALUE);

    public static final ForgeConfigSpec.ConfigValue<String> MAGIC_NUMBER_INTRODUCTION = BUILDER
            .comment("What you want the introduction message to be for the magic number")
            .define("magicNumberIntroduction", "The magic number is... ");

    // a list of strings that are treated as resource locations for items
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> ITEM_STRINGS = BUILDER
            .comment("A list of items to log on common setup.")
            .defineListAllowEmpty("items", List.of("minecraft:iron_ingot"), Config::validateItemName);

    private static final ForgeConfigSpec.DoubleValue ARMOR_CAP = BUILDER
            .comment("Maximum total armour points a wearer can benefit from.",
                     "Vanilla clamps this at 30, which silently wastes anything above it.",
                     "Set back to 30 to restore vanilla behaviour.")
            .defineInRange("armorCap", 1024.0D, 0.0D, 1_000_000.0D);

    private static final ForgeConfigSpec.DoubleValue ARMOR_TOUGHNESS_CAP = BUILDER
            .comment("Maximum total armour toughness a wearer can benefit from.",
                     "Vanilla clamps this at 20. Set back to 20 to restore vanilla behaviour.")
            .defineInRange("armorToughnessCap", 1024.0D, 0.0D, 1_000_000.0D);

    private static final ForgeConfigSpec.DoubleValue ATTACK_DAMAGE_CAP = BUILDER
            .comment("Maximum attack damage an attacker can deal from the attribute.",
                     "Vanilla clamps this at 2048, so a weapon swinging for more is silently",
                     "cut back. Set back to 2048 to restore vanilla behaviour.")
            .defineInRange("attackDamageCap", 1_000_000.0D, 0.0D, 1_000_000_000.0D);

    private static final ForgeConfigSpec.DoubleValue MAX_HEALTH_CAP = BUILDER
            .comment("Highest max health any entity can have.",
                     "Vanilla clamps this at 1024. The exploration rings multiply mob health",
                     "by up to 121, so a ring-10 zombie needs 2420 and a ring-10 warden 60500.",
                     "Set back to 1024 to restore vanilla behaviour.")
            .defineInRange("maxHealthCap", 1_000_000.0D, 1.0D, 1_000_000_000.0D);

    private static final ForgeConfigSpec.BooleanValue EXTENDED_ARMOR = BUILDER
            .comment("Make armour above 20 points keep reducing damage.",
                     "Vanilla clamps effective armour to 20 inside CombatRules, a hard 80% cap,",
                     "so without this every set past full diamond absorbs damage identically.")
            .define("extendedArmor", true);

    private static final ForgeConfigSpec.DoubleValue EXTENDED_ARMOR_MAX_REDUCTION = BUILDER
            .comment("Most of the remaining damage that excess armour may remove.",
                     "0.8 means a hit can be cut to a fifth of what vanilla left, at most.",
                     "Approached asymptotically, so full immunity is never reached.")
            .defineInRange("extendedArmorMaxReduction", 0.8D, 0.0D, 0.99D);

    private static final ForgeConfigSpec.DoubleValue EXTENDED_ARMOR_SCALE = BUILDER
            .comment("Armour points above 20 needed to reach half of the maximum reduction.",
                     "Lower is a steeper reward for stacking armour.")
            .defineInRange("extendedArmorScale", 40.0D, 0.1D, 10_000.0D);

    private static final ForgeConfigSpec.BooleanValue EXTENDED_ARMOR_IGNORES_BYPASS = BUILDER
            .comment("Also reduce damage that vanilla says ignores armour.",
                     "That includes a Warden's sonic boom, but also the void, starvation and",
                     "/kill, so this is off by default.")
            .define("extendedArmorIgnoresBypass", false);

    private static final ForgeConfigSpec.ConfigValue<String> AI_STRATEGIST_MODEL = BUILDER
            .comment("AI players (/aiplayer): the Claude model that sets goals and plans.",
                     "An alias like sonnet or opus, or a full model id.")
            .define("aiStrategistModel", "sonnet");

    private static final ForgeConfigSpec.ConfigValue<String> AI_OPERATOR_MODEL = BUILDER
            .comment("AI players: the Claude model that gets the world updates and gives the orders.")
            .define("aiOperatorModel", "haiku");

    private static final ForgeConfigSpec.IntValue AI_UPDATE_SECONDS = BUILDER
            .comment("AI players: seconds between world updates to the operator.")
            .defineInRange("aiUpdateSeconds", 5, 1, 600);

    private static final ForgeConfigSpec.IntValue AI_STRATEGIST_SECONDS = BUILDER
            .comment("AI players: seconds between the strategist's check-ups when nothing has happened.")
            .defineInRange("aiStrategistSeconds", 120, 10, 3600);

    private static final ForgeConfigSpec.BooleanValue AI_NEEDS_PLAYER = BUILDER
            .comment("AI players: only think while a real player is online, so an empty server",
                     "doesn't use up your Claude limits.")
            .define("aiNeedsPlayer", true);

    private static final ForgeConfigSpec.ConfigValue<String> AI_CLAUDE_PATH = BUILDER
            .comment("AI players: where Claude Code (claude or claude.exe) is. Empty looks for it.")
            .define("aiClaudePath", "");

    static final ForgeConfigSpec SPEC = BUILDER.build();

    public static boolean extendedArmor;
    public static double extendedArmorMaxReduction;
    public static double extendedArmorScale;
    public static boolean extendedArmorIgnoresBypass;
    public static double armorCap;
    public static double armorToughnessCap;
    public static double attackDamageCap;
    public static double maxHealthCap;
    public static boolean logDirtBlock;
    public static int magicNumber;
    public static String magicNumberIntroduction;
    public static Set<Item> items;
    public static String aiStrategistModel;
    public static String aiOperatorModel;
    public static int aiUpdateSeconds;
    public static int aiStrategistSeconds;
    public static boolean aiNeedsPlayer;
    public static String aiClaudePath;

    private static boolean validateItemName(final Object obj) {
        return obj instanceof final String itemName && ForgeRegistries.ITEMS.containsKey(Identifier.tryParse(itemName));
    }

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event) {
        extendedArmor = EXTENDED_ARMOR.get();
        extendedArmorMaxReduction = EXTENDED_ARMOR_MAX_REDUCTION.get();
        extendedArmorScale = EXTENDED_ARMOR_SCALE.get();
        extendedArmorIgnoresBypass = EXTENDED_ARMOR_IGNORES_BYPASS.get();
        armorCap = ARMOR_CAP.get();
        armorToughnessCap = ARMOR_TOUGHNESS_CAP.get();
        attackDamageCap = ATTACK_DAMAGE_CAP.get();
        maxHealthCap = MAX_HEALTH_CAP.get();
        logDirtBlock = LOG_DIRT_BLOCK.get();
        magicNumber = MAGIC_NUMBER.get();
        magicNumberIntroduction = MAGIC_NUMBER_INTRODUCTION.get();
        aiStrategistModel = AI_STRATEGIST_MODEL.get();
        aiOperatorModel = AI_OPERATOR_MODEL.get();
        aiUpdateSeconds = AI_UPDATE_SECONDS.get();
        aiStrategistSeconds = AI_STRATEGIST_SECONDS.get();
        aiNeedsPlayer = AI_NEEDS_PLAYER.get();
        aiClaudePath = AI_CLAUDE_PATH.get();

        // convert the list of strings into a set of items
        items = ITEM_STRINGS.get().stream()
                .map(itemName -> ForgeRegistries.ITEMS.getValue(Identifier.tryParse(itemName)))
                .collect(Collectors.toSet());
    }
}
