# Weapons

[agentinstructions](../README.md) / weapons

Every weapon that is more than a tool with numbers, and which system each one belongs to.

## Design

There are three kinds, by where their numbers come from:

| Kind | Defined in | Examples |
| --- | --- | --- |
| Part of an ore's tool set | `tool` in `oredefs/*.json` | [tridents](tridents.md), [scythe, dagger, boomerang](weapon-classes/README.md) |
| Special weapons, no tier | `weapondefs/*.json` | [the Anchor](special-weapons.md), [the Jingu Bang](jingu-bang.md) |
| One-offs in Java | `weapon/` | [the electric eel rod](eel-rod.md) |

What a weapon does beyond damage is an [ability](../ore-templating/abilities.md) of its ore; the
[harpoons](harpoons.md) are two of those.

**Numbers live on the stack.** A weapon that changes (the staff's length, a tethered harpoon)
rewrites its attribute component once. The client already receives that and the tooltip already
reads it.

**Two swings a second is the ceiling.** A hit makes its target immune for ten ticks, so anything
faster looks quick on the tooltip and does less damage.

## Where the code is

`weapon/` has the items, `entity/Boomerang*` the projectile, `client/OreTrident*` the 3D trident
and `client/ElectricHearts` the yellow hearts.

In the code but not written up here yet: the combo swords (`weapon/ComboSwordItem`,
`client/SwordCombo`), whose swings run through a chain of moves and which can charge. Their class
comments explain them.

## Pages

| Page | What is in it |
| --- | --- |
| [tridents.md](tridents.md) | The sixth tool: smithing only, drawn in 3D in the ore's own colour, and what recolouring it taught. |
| [harpoons.md](harpoons.md) | Tridents that stay in what they hit, on a line: one reels the target in, the other puts you behind it. |
| [special-weapons.md](special-weapons.md) | One-off weapons that answer to no tier, and the Anchor, the first of them. |
| [jingu-bang.md](jingu-bang.md) | A staff that grows from 1 to 12 blocks, stands in the world as a pillar, and only lets the worthy take it. |
| [eel-rod.md](eel-rod.md) | A fishing rod that shocks what it hooks, the Electrocuted effect, and the yellow hearts. |
| [impaling.md](impaling.md) | All the mod's sea mobs take Impaling's extra damage, with no code. |
| [weapon-classes/](weapon-classes/README.md) | Three more tools for every ore: how they are defined, their numbers, enchantments, smithing and tags. |
| [bugs-fixed.md](bugs-fixed.md) | Tridents, the staff, the eel rod, the scythe and the boomerang: how each fault showed and what caused it. |
