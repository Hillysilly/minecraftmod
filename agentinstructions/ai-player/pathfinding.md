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
- **It knows about lava behind rock, which no player could.** The planner reads the real blocks (`Terrain.lava`), seen or not. Fortresses and
  ore have to come into view first (`Sight`); lava to steer clear of does not. Left so on purpose until it has beaten the game, see the
  [roadmap](testing-and-roadmap.md#roadmap).
- If it is in lava all the same, `EscapeTask` swims for the nearest firm spot within 8 blocks at once. Water doesn't put it out in the Nether.

## Water

- **It swims flat out** (`Swimmer`), head first, straight at the furthest point within 6 blocks that is in the clear: about 4 blocks a second, twice that of
  treading water. Knee-deep, or with 6 food or less, it wades.
- **The search counts breath.** Every place under water knows for how long the head has been under on the way there. More than 240 of the 300 ticks is no
  way through. A place is looked at again if it can be reached with more air left, which is how a way with a stop in an air pocket is found. A column of
  rising bubbles counts as air.
- **Up for air.** At the surface it puts its head out at 100 ticks of air until it has it all back. Before it goes under it waits until it has what the
  stretch ahead takes, and three seconds more.
- A path may end under a ceiling only if half a breath gets it there. Half a path, to a place that isn't the goal, never does.
- While the next air on its path is within reach, the reflex for breathing (`BreatheTask`) leaves it alone (`airIn`). If it doesn't get on for 2 seconds, it
  goes for the nearest air instead; only then may a way take longer than the air it has.
- Mining takes 5 times as long under water, and 25 times when it is also afloat. The search costs it
  so, and it stands on the bottom to dig when it can: with a floor under it, it lets itself sink while digging.
- From dry land it never digs into water. From inside the water it may: that is the way out.
- Running water pushes. Digging in it, it swims against the stream, or it would drift off the path, and digs from dry
  ground instead when there is any.

## When a path fails

- A block that wouldn't break, and a spot where it got stuck, are left out of the next search, so that it doesn't try the
  very same thing again. After three failures, or 15 seconds without reaching anywhere new, the order fails.
- The second failure already [tells Haiku](tools-and-scripts.md#when-something-goes-wrong).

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

## Small things that got it stuck

- Beds and slabs are not full blocks. Standing on one it needs more headroom, and from the floor it can't jump onto one
  that lies on top of a block.
- Before pillaring it stands within 0.15 blocks of the middle. At 0.2 its shoulder is under the next block, and
  it can't jump.
- Standing in a mushroom or another plant that a block doesn't replace, it breaks the plant first.
- Swimming level under water it holds its depth, or it ends up against the ceiling above the way through.
- Bobbing in water counts as afloat for the time digging takes, or it gave up on blocks too soon.
- It goes up into a portal only from where there is room overhead to jump.
- `explore` for animals, trees or villages goes up to the open first, the nearest way, and not through the caves.

## Drops

Up to 3 blocks cost nothing extra. Drops of 4 to 6 are taken at a price, and only above 14 health. A fall of 18 or
more onto solid ground counts as deadly, like lava or the void.

## Limits

- It opens doors and gates that open by hand, and shuts them behind it; iron doors it leaves alone. It does not climb ladders.
- It needs two blocks of height under water, though a swimmer fits through one. Blocks and chests under water take
  [`dive`](tools-and-scripts.md#boats-horses-and-diving). Boats and horses have a search of their own.
- Mining that takes longer than 30 seconds a block, such as obsidian with an iron pickaxe, is no way through.
- Bridging and pillaring need cheap blocks in its inventory.
- As in Baritone, a search does not account for the blocks its own path will change.
- From one place under ground to another it stays under ground. A long way ends in half a path, to the spot nearest the goal, and that can be the surface
  right above it: at the bottom of its own stairs, it walked back up and out onto the ice over the stronghold, and found no way down. When half a path leads up
  10 blocks or more and the goal lies as far below its end, the search is done again with a lid on it (`lid`). From the bottom of the stairs to a place
  80 blocks off under the sea (`under.sh`): 3 of 3 there, 0 of 3 before.
- Back into the ground it goes the way it came out (`Trail`). It notes its place every 4 blocks it walks, and a `goto` from outside to a place 10 blocks or
  more down, within 8 of that trail, goes by the trail: to where it comes into the open, and down along it. Before, it went to the spot above, out at
  sea three times in one game, and found no way down (`trail.sh`). Its last 400 marks are in the memory file, so they outlast a restart.
- Out of a wrong floor of the Nether it goes the way it came in, too (`Trail.back`). Sent somewhere by x and z only, it dug up to a roof 46 blocks above the spawner and
  found no way down. A `goto` with a height that fails more than 16 blocks above or below it now goes back along the trail to where it was near that height, once, and tries again from there; if that
  fails too, the answer says how far off its height is. The order's text asks for a height in the Nether. Tests: `back.sh`, `back1.sh` (one bot to a world: several push each other off ledges).
  Tried and taken out: scoring the end of half a path worse for being steeply above the goal; it stopped at another place on the same roof (`roof.sh`).
- Out of rock away from the Overworld it builds with planks, logs, wool and other whole blocks, but never the crafting table (`Kit.toBuildWith`). With twelve warped stems in the pack it was told it had nothing, and stood 45 blocks from its portal (`ledge.sh`).
- Breath is counted in ticks, digging and sinking included, and only a head under water makes digging slower for being there. It sinks with the sneak key held, as
  a player does. Before, it counted moves and took a pocket of air for deep water: it lost five minutes in one under a river, sinking nine
  blocks to dig out from the bottom, and coming up for air every time. Eight copies of that pocket (`pocket8.sh`): 8 of 8 on the bank within
  20 seconds or so, 0 of 8 in 30 seconds before.

## Monsters on the way

It goes round monsters rather than stopping for each of them. Two things do that, for orders that are only about
getting somewhere (`goto`, `explore`, and those in a script); a fight walks straight up to its target.

- **The detour.** `Foes` is a snapshot of the eight nearest monsters, with the danger of each by distance from
  `Danger`. The search pays for walking near them, so a new path keeps clear by itself. When one comes to stand on
  the path that is being walked, a short search (4,000 positions at most) looks for a way round it and back.
- **The push.** Every tick, monsters close by bend the way it walks: back and to the side of one ahead, away from
  one behind. It works on any ground. It looks up to two blocks along the bent way first. If that would come within
  a block of lava or a deadly drop, it tries the other side, and otherwise there is no push at all.

**When there is no way round** (`AiPlayer.onTheWay`): the first time it backs off 16 blocks, since they may follow
and leave the way clear. After that it fights if it can win, and backs off again if it can't. After four times the
order fails and says who is in the way. Backing off never leads past the monster: with its back to the wall it fights.

**At the end of the way**, within 8 blocks, whatever is there gets killed, or backed away from if it can't win.
Hit on the way it fights back, except against archers far off: walking on is the best way out of their range.
Calm endermen are left alone, and so are piglins while it wears gold (hit one, and all of them come), and monsters that
[can't get here](fighting-and-reflexes.md#monsters-that-cant-get-here).

## Harmful clouds

`Clouds` knows where dragon's breath and lingering potions lie, and where a dragon's fireball in the air is about to
come down. A step inside costs as much as 120 ticks of detour, for every kind of order. A cloud that comes to lie on the path
being walked has the way worked out again; if there is none round it, the bot stands still in front of it for up to
15 seconds. Before this, it left the breath by reflex and then walked back in, over and over, and died of it with
most of its health left.

## Edges

A drop into lava or the void is not the same as any other: there is no second try. `Footing` finds them,
and three things use it. Walking beside one costs extra, bridging over one costs three times as much, and
a fight within three blocks of one is first moved to firm ground, with four clear blocks round it if there is such a place
(it was two, until an enderman knocked the bot three blocks into lava).

Lava level with its feet or head to any side costs four times as much as an edge: the body is 0.6 wide, and a jump
past a corner brushes it.

**The last word** (`AiPlayer.beforeMoving`). Fighting within two blocks of such a drop, every tick ends with a look at
where the keys and its momentum are taking it. If that is over the edge, it sneaks back to firm ground instead, and
it doesn't jump there. Without this the push was not what burned it: letting go of sneak between two blows was.

It never mines the block it stands on when only a deadly drop is below, and stops when the floor ahead of it is gone.
