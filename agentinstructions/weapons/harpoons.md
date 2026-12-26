# The harpoons

[agentinstructions](../README.md) / [weapons](README.md) / harpoons

Tridents that stay in what they hit, on a line: one reels the target in, the other puts you behind it.

Both share one mechanism in `Abilities.java` (`attach` / `release`); each supplies
only the part in between.

- Throw sticks in the target; the projectile leaves the world and the item comes
  back carrying the target's **UUID** (not network id — the line should survive
  a relog).
- The slot shows a **rope** (`harpoon`) or an **ender pearl** (`harpoon_teleport`)
  while the line is out. That is declared by the ability as an `item_swap`, not
  special-cased in the generator: the generator recolours the named vanilla
  sprite, writes it a model, and turns the item definition into a
  `minecraft:has_component` condition. Any ability can do the same.
- Right click reels the target to you, or warps you behind it, trident in hand.
- While tethered the stack carries **no attribute modifiers** — it swings for
  bare-handed damage, because it is a rope.
- The line returns to the slot it was thrown from, not the first free one.
- **Riptide disables both**, because vanilla never throws a trident that can
  riptide. The tooltip says so instead of leaving you to work it out.
