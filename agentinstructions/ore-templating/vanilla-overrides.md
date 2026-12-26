# Vanilla overrides (`vanilladefs/`)

[agentinstructions](../README.md) / [ore-templating](README.md) / vanilla-overrides

Changing the stats and drops of things the base game already has, and what cannot be changed from data.

Changing things the base game already has. Each JSON names exactly one of `item`
or `block`, because the two reach the game by completely different roads.

- **Gear stats** are components, which no data pack can touch, so the mod applies
  them through `GatherComponentsEvent` as each item is built. Existing modifiers
  are **edited, not replaced** — a chestplate's armour and toughness share one
  component, so building a fresh one from only what the JSON mentions would
  silently delete the rest.
- **Block drops** *are* data: a loot table written into `data/minecraft/` at the
  path vanilla's own lives at, and the later file wins.

**Not possible from data:** block hardness and the XP an ore drops. Both live in
block code and need an AT or mixin. A definition naming a block without `drops`
is rejected with a message saying exactly that.

The mod reads the values back as the server starts and logs what it found, since
a listener registered too late does nothing at all while the item quietly keeps
its vanilla numbers — a failure with no symptom.
