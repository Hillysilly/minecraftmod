# Armour

[agentinstructions](../README.md) / armour

Armour that is more than a recoloured set: turtle armour made by a ritual, and the nanotech suit.

## Design

Ordinary armour comes from an ore's JSON: see [ore templating](../ore-templating/README.md). The two
features here each add behaviour, and share one idea: **the state lives on the item stack**. A
component on the stack is saved with it, follows it into a chest, and reaches every client in the
packet that already carries equipment. The turtle ritual keeps its shell count and deadline there,
the suit whether it is deployed and since when, and clients work the animation out from the clock.

| Feature | How you get it | What it is for |
| --- | --- | --- |
| [Turtle armour](turtle-ritual.md) | an armour stand, three scutes, glue, five minutes | the tough, slow step between drowned mithril and aquamarine |
| [Nanotech suit](nanotech/README.md) | the [Suit Assembly Station](nanotech/crafting.md) | flight, beams and missiles; it also carries [Jarvis](../jarvis/README.md) |

## Where the code is

`turtle/` for the ritual; `nanotech/`, `client/Nanotech*` and `blueprint/` for the suit;
`ExtendedArmor` and `AttributeCaps` for armour past vanilla's limits.

In the code but not written up here yet: tungsten-titanium plate (`armor/`, `client/PlateArmor*`,
`orekit/plate_armor.py`), the first armour with a shape of its own. Its class comments explain it.

## Pages

| Page | What is in it |
| --- | --- |
| [turtle-ritual.md](turtle-ritual.md) | Three scutes, acid glue and five minutes on an armour stand: the steps, the stats and how it works. |
| [bugs-fixed.md](bugs-fixed.md) | Faults in the turtle ritual, each with how it showed and what caused it. |
| [nanotech/](nanotech/README.md) | A suit that pours out of its arc reactor: stats, state, flight, and what is still untested. |
