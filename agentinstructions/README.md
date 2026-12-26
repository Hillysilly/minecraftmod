# Hillysilly Mod: design and working notes

What the mod is, how each feature is designed, what broke along the way, and what is still untested.

**Target:** Minecraft 26.2, Forge 65.1.0, Java 25. The generator is in `python_scripts/`, the mod
in `minecraftMod/`. Java paths in these pages are relative to
`minecraftMod/src/main/java/com/hillysilly/hillysillymod/`.

## Features

Each directory is one feature. Start with its `README.md`: the high-level design, where the code
is, and the rules not to break. The other pages hold the detail.

| Directory | Feature |
| --- | --- |
| [overview/](overview/README.md) | The idea, how the project is built, what is tested, the roadmap |
| [engineering/](engineering/README.md) | Client and server rules, building and running, tooling |
| [ore-templating/](ore-templating/README.md) | The generator: ores, smithing templates, abilities, terrain blocks, vanilla overrides |
| [weapons/](weapons/README.md) | Tridents, harpoons, the Jingu Bang, the eel rod, scythes, daggers, boomerangs |
| [armour/](armour/README.md) | Turtle armour and the nanotech suit |
| [mobs/](mobs/README.md) | The sea creatures, their trophies and meat |
| [deep-sea/](deep-sea/README.md) | The Deep Sea dimension: terrain, biomes, depth |
| [rings/](rings/README.md) | Progression by distance from 0,0 |
| [jarvis/](jarvis/README.md) | The Jarvis bridge: a Claude for every suit wearer, and how it builds |
| [network-hub/](network-hub/README.md) | The device network, combat drones, the orbital laser |
| [transformations/](transformations/README.md) | Super Saiyan to Ultra Instinct, and the ability bar |
| [fake-players/](fake-players/README.md) | `/player` and the PvP brain |
| [ai-player/](ai-player/README.md) | A player run by Claude: Sonnet plans, Haiku acts, the mod moves |

The JSON schema reference stays beside the generator, in
[`python_scripts/ORE_MOD.md`](../python_scripts/ORE_MOD.md).

## Before you change something

| If you touch | Read first |
| --- | --- |
| Deep Sea terrain or biomes | [the depth zones](deep-sea/terrain/depth-zones.md) |
| A worldgen feature | [the 16-block limit](deep-sea/terrain/cliff-shelves.md), [the flooding freeze](deep-sea/investigations/flooding-freeze.md) |
| A renderer or a model | [what the client may know](engineering/client-and-server.md) |
| Jarvis's tools | [how the network is enforced](jarvis/network-security.md) |
| The build, or many files at once | [known traps](engineering/build-and-run.md) |

## Keeping this up to date

- **One feature, one directory.** A new feature gets a directory with a `README.md` that gives the
  design; a detail gets a page in it. A subdirectory is worth it from about three pages on. Keep
  the tree under five levels.
- **Write down what is not verified.** Every page says what was measured, what was only reasoned
  out, and what nobody has seen in the game.
- **Put a fixed bug with its feature,** in its `bugs-fixed.md` or the page it concerns: how it
  showed, and what caused it.
- **Dates and "the user"** are kept from the original log. "The request" is a note from the user.
