# Overview

[agentinstructions](../README.md) / overview

The idea behind the mod, the two ways content is built, and where the project stands.

## The idea

**Progression is tied to exploration.** The world is divided into rings around 0,0. Further out
means better structures and stronger mobs, so each ring should need what the one before it gave
you. A new ore, mob or structure is placed in a ring on purpose. The detail is in
[the ring progression](../rings/progression.md).

There is a second route, downwards: in the [Deep Sea](../deep-sea/README.md) the pressure decides how
deep your armour lets you go, and each tier just reaches the ore that makes the next.

## How it is built

**Whatever is simplest to build and to change.** There are two ways, and a new thing should take
whichever is easier:

| | Data | Java |
| --- | --- | --- |
| For | many variants that differ only in numbers and colours | behaviour, and one-offs |
| Examples | ores, tiers, special weapons, terrain blocks | mobs, terrain features, Jarvis, the suit |
| Where | JSON in `python_scripts/`, turned into resources by the generator | `minecraftMod/src/main/java/` |

The project began as "content is data; behaviour is code", with a JSON file and no Java for
anything new. That stopped being the rule on 2026-09-27: a schema, a generator module and a loader
for something with one or two instances costs more than it saves. The systems already built on the
generator keep working as they did. See [ore templating](../ore-templating/README.md).

## Pages

| Page | What is in it |
| --- | --- |
| [testing-status.md](testing-status.md) | What the automated checks reach, what only playing can answer, and what playing found the first time. |
| [roadmap.md](roadmap.md) | Work carried over and ideas not started that do not belong to one feature. |

## Size, as last counted

From the old log (November 2026 or earlier). Several numbers have grown since, blocks and mobs most.

| | |
| --- | --- |
| generator | ~7,740 lines of Python, no dependencies |
| mod | ~12,790 lines of Java across 104 files |
| generated resources | 1,478 files, tracked in `orekit-manifest.json` |
| content | 15 materials · 3 weapon classes · 6 abilities · 2 effects · 2 special weapons · 1 eel rod · 1 armour-stand ritual · 3 terrain blocks · 12 mobs · 12 trophies · 17 cuts of meat · 4 depth bands · 3 vanilla overrides |
| recipes in game | 1,861 (vanilla plus this mod's) |
