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

**The moves:** walk, diagonal, step up, drop, swim, dig through, dig down, bridge with a carried
block, pillar up.

**Long trips.** When the goal is too far for one search, or past the loaded chunks, it takes the
path to the most promising place found and searches again from there.

**When the world changes**, or it is pushed off the path, it searches again from where it is.

## Lava

- A path never goes next to lava, and never breaks a block that touches it.
- It will not break a block with contents, such as a chest, to get past.

## Water

- **Air is always straight up.** From dry land, or from open water, a path never goes under a ceiling, so
  swimming up always gets it out. Things lying in a covered pool are left there.
- A path stays under water for 10 moves at most (80 if it starts out down there). Flooded caves have a
  ceiling, and a breath lasts 15 seconds.
- Mining takes 5 times as long under water, and 25 times when it is also afloat. The search costs it
  so, and it stands on the bottom to dig when it can.
- From dry land it never digs into water. From inside the water it may: that is the way out.

## Moving like a person

On by default; `/aiplayer human NAME false` turns it off. `/player` bots never have it.

- **The camera** (`Camera`, behind `ActionPack.turnTo`) speeds up, slows down, goes a touch too far and drifts.
  Digging and shooting use a steady hand that ends exactly on the target.
- **The keys make up for the camera.** `ActionPack.walk` picks among the eight ways the keys allow from where it
  faces at that moment, so it goes the right way while its head is still turning.
- **Timing.** A few ticks pass before it starts a task, turns on a threat, or uses what it just took in hand.
- **Corners.** It heads for the furthest step it can walk straight to over good floor, up to ten ahead, and
  jumps along on long clear runs when well fed.
- **With nothing to do** it looks at people, animals and its surroundings (`Gaze`).

Within two blocks of a deadly drop it goes back to exact steps and an exact camera. Placing blocks, getting out
of lava and catching itself are always exact and instant, so those still look like a machine.

## Limits

- It does not open doors, climb ladders or use boats. A goal deep under water fails with "there is no
  way there".
- Bridging and pillaring need cheap blocks in its inventory.
- As in Baritone, a search does not account for the blocks its own path will change.

## Edges

A drop into lava or the void is not the same as any other: there is no second try. `Footing` finds them,
and three things use it. Walking beside one costs extra, bridging over one costs three times as much, and
a fight that starts within two blocks of one is first moved to firm ground.
