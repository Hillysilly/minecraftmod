# Smithing templates

[agentinstructions](../README.md) / [ore-templating](README.md) / smithing-templates

Gear that is upgraded in a smithing table instead of crafted, as netherite is.

`smithing` in an ore definition gives it netherite's shape: weaker gear goes in a
smithing table with a template and this ore's drop and comes out upgraded,
keeping its enchantments. The crafting recipe goes away, exactly as vanilla has
none for a netherite pickaxe.

- `base`, `base_tool`, `base_armor` — what the upgrade starts from. Either a
  vanilla material (`diamond`) or **another ore in the pack** (`voidsteel`),
  which is how the pack chains its own materials. Resolved in a second pass over
  every definition, since only that pass has seen them all.
- `template.block` — the block in the middle of vanilla's duplication recipe.
- `template.craft` — a shapeless recipe for the *first* template, since
  duplication can only copy one you already have.
- `template.texture` — which of the 19 vanilla template frames to recolour.
- `replaces_crafting` — whether the crafting recipe is taken away.

The mod registers a real `SmithingTemplateItem` per template, with tooltip lines
generated into the language file.
