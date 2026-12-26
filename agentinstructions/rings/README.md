# Exploration rings

[agentinstructions](../README.md) / rings

Progression by distance: eleven rings round 0,0 that decide health, ores, structures and nights.

## Design

`Rings.of(position)` is the only place that knows what a ring is: 2,500 blocks wide, ring 10 and
beyond the same. Everything else asks it, so no two features can disagree about where a ring starts.

| What | How it is hooked in | State |
| --- | --- | --- |
| [Mob health](mob-health.md) | a permanent modifier stamped when a hostile mob joins the world | built |
| [Ores](ores.md) | a placement filter, `hillysillymod:in_rings`, from `rings` in the ore's JSON | built, no ore uses it yet |
| [Vanilla structures](structures.md) | two placement types with a `min_ring` | built |
| [Longer nights](longer-nights.md) | a per-player clock, and a server-side time by position | built |
| Assassins | `assassin/`: one hunts each player from ring 3 on | built, not written up here yet |
| Anything else in vanilla | [what could be done, and how hard](bending-vanilla.md) | ideas |

## Rules

- Every dimension counts from its own 0,0. The Nether has no x8, on purpose.
- Only hostile mobs (`Enemy`) are scaled, and speed never is.
- A mob keeps the ring it first appeared in.
- World generation only follows the rings in new chunks.

## Where the code is

`ring/` (`Rings`, `RingHealth`, `RingTime`, `RingNight`), `worldgen/InRings` and
`worldgen/Ring*Placement`, `assassin/`, and overrides in
`src/main/resources/data/minecraft/worldgen/structure_set/`.

The assassin is a hidden [fake player](../fake-players/README.md) with the PvP brain on normal. It has
nothing to do with the [AI player](../ai-player/README.md).

## Pages

| Page | What is in it |
| --- | --- |
| [progression.md](progression.md) | The idea the whole mod is balanced around: eleven rings around 0,0, and what is gated by each so far. |
| [mob-health.md](mob-health.md) | Hostile mobs have (ring + 1) squared times the health, stamped once when they first appear. |
| [ores.md](ores.md) | A `rings` list in an ore's JSON keeps it to those rings. Built; no ore uses it yet. |
| [structures.md](structures.md) | Vanilla's structures moved outward with two placement types, and `/locate` still works. |
| [longer-nights.md](longer-nights.md) | The further out, the longer the night, without touching the world clock. |
| [bending-vanilla.md](bending-vanilla.md) | What else in vanilla could be gated by ring, how, and how hard each would be. |
