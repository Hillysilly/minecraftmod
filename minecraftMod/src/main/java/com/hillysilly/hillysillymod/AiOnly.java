package com.hillysilly.hillysillymod;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;

import java.nio.file.Path;
import java.util.Optional;

/**
 * A vanilla world with nothing of this mod in it but its players: AI players,
 * and the fake players under them. For seeing how an AI player does at the
 * ordinary game. Started with {@code gradlew runClient -Pvanilla}, which sets
 * the system property and uses a game folder of its own.
 *
 * <p>The mod's items and mobs are still registered, since registries and tags
 * can't do without them, but nothing leads to one: a data pack on top of the
 * mod's hides its recipes, ores, spawns, loot and structures, and puts back the
 * vanilla files it replaces. {@link HillysillyMod} leaves out the code that
 * changes vanilla: rings, longer nights, assassins, altered items and armour.
 *
 * <p>A new file under {@code data/minecraft} that replaces one of vanilla's
 * needs vanilla's copy in {@code hillysilly_ai_only}.
 */
public final class AiOnly {
    public static final boolean ON = Boolean.getBoolean("hillysillymod.aiOnly");

    private AiOnly() {
    }

    static void register() {
        AddPackFindersEvent.BUS.addListener(event -> {
            if (event.getPackType() != PackType.SERVER_DATA) {
                return;
            }
            Path root = ModList.getModFileById(HillysillyMod.MODID).getFile().findResource("hillysilly_ai_only");
            PackLocationInfo info = new PackLocationInfo("hillysillymod_ai_only",
                Component.literal("Vanilla world with AI players"), PackSource.BUILT_IN, Optional.empty());
            Pack pack = Pack.readMetaAndCreate(info, new PathPackResources.PathResourcesSupplier(root),
                PackType.SERVER_DATA, new PackSelectionConfig(true, Pack.Position.TOP, true));
            if (pack == null) {
                throw new IllegalStateException("The vanilla data pack is missing from the mod: " + root);
            }
            event.addRepositorySource(packs -> packs.accept(pack));
        });
    }
}
