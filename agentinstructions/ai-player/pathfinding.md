# Pathfinding

[agentinstructions](../README.md) / [ai-player](README.md) / pathfinding

A small Baritone: A* over a player's moves, with digging and bridging weighed against walking.

## Design

The search (`Pathfinder`) costs every move in **ticks**. Walking round a wall, mining through it and
building over it are all just ticks, so it chooses between them by itself. The idea is Baritone's;
the code is written fresh.

| Class | Does |
| --- | --- |
| `Goal` | where to: near a position, or a column (`x`, `z`) |
| `PathOptions` | whether it may dig and place |
| `Terrain` | what a block is to a walker: floor, open, water, diggable, dangerous; and how long it takes to dig |
| `Pathfinder` | the search, spread over ticks |
| `Step` | one move |
| `PathFollower` | walks the path through `ActionPack`, and searches again when it must |

**The moves:** walk, diagonal, step up, drop, swim on the surface, dig through, dig down, bridge
with a carried block, pillar up.

**Long trips.** When the goal is too far for one search, or past the loaded chunks, it takes the
path to the most promising place found and searches again from there.

**When the world changes**, or it is pushed off the path, it searches again from where it is.

## Lava

- A path never goes next to lava, and never breaks a block that touches it.
- It will not break a block with contents, such as a chest, to get past.

## Limits

- It does not open doors, climb ladders or dive. A goal deep under water fails with "there is no
  way there".
- Bridging and pillaring need cheap blocks in its inventory.
- As in Baritone, a search does not account for the blocks its own path will change.
