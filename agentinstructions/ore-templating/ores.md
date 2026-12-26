# Ores

[agentinstructions](../README.md) / [ore-templating](README.md) / ores

What one ore JSON produces, the ores shipped, and why a deliberately ordinary one was added.

## What one definition makes

One JSON per ore. Only a name and three colours are required; everything else
defaults. Each ore produces an ore block, a deepslate variant, a storage block, a
drop item, a raw item, eight tools and four armour pieces — plus models, loot
tables, recipes, mining-level tags, gear tags and worldgen.

Fourteen shipped: `abyssal_aquamarine`, `benium`, `bobium`, `chudite`,
`cindrium`, `drowned_mithril`, `emberglass`, `enderite`, `glimmerite`,
`hillysillium`, `starsteel`, `stevium`, `sunken_silver`, `voidsteel`.

## Sunken silver, the unremarkable one

`sunken_silver` is the first one aimed *below* iron rather than above it, and it
was worth adding for exactly that reason: it is the only test the schema has had
of a deliberately unremarkable material. Every earlier ore was an endgame metal,
so nothing had ever exercised the low end of the numbers — and the ore turned out
to need no new fields at all, which is the answer that was wanted.

| | sunken silver | vanilla iron |
| --- | --- | --- |
| tool durability | 225 | 250 |
| mining speed | 5.5 | 6.0 |
| attack bonus | +1.5 | +2.0 |
| tool enchantability | 12 | 14 |
| armour multiplier | 13 | 15 |
| armour defence (h/c/l/b) | 2 / 5 / 4 / 2 | 2 / 6 / 5 / 2 |
| armour enchantability | 8 | 9 |

**Mining level stays at iron.** Dropping it to stone would lock the tools out of
diamond, gold and redstone, which is not a *slight* downgrade - it would move the
material into a different tier entirely. The worse-ness is in what the numbers
say, not in what the tool is allowed to touch.

It is a plain ore on purpose: no smithing template, no trident, no abilities.
The name is thematic with the ocean line but it is not part of that progression,
which starts at diamond and runs to abyssal aquamarine.

## Supporting systems

Supporting systems from the same era: mining tiers past netherite (`tiers.json`,
no Java changes needed to add one), alloy recipes for materials with no ore,
dimension-aware ores (nether/end), the Deep Sea dimension and its key, the
Survey Staff, and extended armour that lifts vanilla's hard 80% damage-reduction
ceiling.
