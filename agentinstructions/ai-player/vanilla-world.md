# A vanilla world

[agentinstructions](../README.md) / [ai-player](README.md) / vanilla-world

How to try an AI player on the ordinary game, without this mod's ores, monsters and rings.

## Using it

```
cd minecraftMod
./gradlew runClient -Pvanilla
```

In IntelliJ, make a second Gradle run configuration with `runClient -Pvanilla` as the task. `runServer -Pvanilla`
works the same way. Without `-Pvanilla` everything is as before.

It has a game folder of its own, `minecraftMod/run-vanilla/`, so its worlds, settings and
[lessons](lessons.md) are apart from the modded ones. Don't open a modded world in it: the rings' health
stays on monsters that already have it, and ore already there stays.

## Design

`-Pvanilla` sets the system property `hillysillymod.aiOnly`, which `AiOnly.ON` reads.

| What the mod changes | How it is undone |
| --- | --- |
| Recipes, ores, spawns, loot, its own structures | a data pack on top of the mod's, `resources/hillysilly_ai_only/`, filters those files out |
| Where fortresses, strongholds and other structures are, diamond ore's drops | the same pack has vanilla's own files |
| Monster health, longer nights, assassins, altered swords and armour, the armour ceiling, Saiyan forms | `HillysillyMod` and two others don't register them |
| What Claude is told about the world | `world-vanilla.md` goes into the strategist's prompt instead of `world-modded.md` |

The mod's items and mobs are still registered, because registries and tags need them. So they are in the
creative menu and `/give` knows them, but nothing in survival leads to one. The Deep Sea dimension also still
exists, with no way in.

A new file under `data/minecraft` that replaces one of vanilla's needs vanilla's copy in the pack.
