# Testing and roadmap

[agentinstructions](../README.md) / [ai-player](README.md) / testing-and-roadmap

What was tried and how it went, what nobody has tried, and what an AI player cannot do yet.

## Can it beat the game?

**Not yet from nothing**, in this mod or in vanilla. Given iron gear and eyes of ender, it found a stronghold and
killed the dragon in vanilla: see [below](#vanilla-december-27-2026).

### In this mod

In one five-hour try it got into the Nether twice, by itself and from nothing, and no
further. It died ten times: twice by drowning, twice in the Nether's lava, and six times to monsters in
the Overworld, often at night just after losing its gear. The code was changed and the server restarted
nine times during the try, and it was told in chat about `cast_portal` and that animals were back (a
test setting had kept them from spawning for the first hour and a half). It cost about $4 to $5 at API
list prices.

The first time round it took 2 h 14 min to reach the Nether. What came after each death shows what holds
it back: it plays each step well enough, but does not stay alive for long enough at a stretch. The trips
to a fortress and a stronghold are still untried.

| Stage | By itself, from nothing | By given orders, with given gear |
| --- | --- | --- |
| Wood, stone, food, iron armour, shield | yes | yes |
| Diamond pickaxe, obsidian, lit portal | yes: it wrote its own script for the frame | yes, also cast from lava |
| The Nether | twice | yes |
| Pearls from piglins | not reached | yes: 4 pearls for 6 gold |
| Blazes with 80 health (ring 1) | not reached | yes: two at once, in iron armour with a sword and shield, hardly hurt |
| A fortress, 2,500 blocks out | not reached | not tried |
| Finding a stronghold | not reached | only the direction of a thrown eye |
| Filling the End portal | not reached | yes |
| Ender Dragon | not reached | yes: all ten crystals, then the dragon in about 3½ minutes |

### Vanilla, December 27, 2026

With [`-Pvanilla`](vanilla-world.md), at double tick rate, so Claude had half the usual time to think. The code was
changed and the servers restarted many times on the way.

| Player | Start | Real time | Deaths | Got to |
| --- | --- | --- | --- | --- |
| Ada | nothing | about 4 hours | 10 | the Nether several times, a fortress, 9 blaze rods; lost those in lava |
| Ben | nothing | about 3 hours | 16 | the Nether, a fortress, 1 ender pearl |
| Cal | **given** iron armour, sword, shield, bow, 128 arrows, 16 eyes, food | 1 hour | 4 | found the stronghold, opened the portal, killed the dragon |

These were not clean runs. Ada's notes were edited by hand once, to tell it where its dropped things lay. Cal was
given back 7 eyes that a bug had used up, and after each death it was put back in the End with new gear.

Cal's five tries at the dragon, with what each one led to:

| Try | Ended | Fixed after it |
| --- | --- | --- |
| 1 | enderman, after 3 minutes | `attack` on a crystal shoots it; steps back from an edge |
| 2 | enderman, after 20 seconds, still building its pillar | climbs only with time to spare, else fights |
| 3 | endermen; all crystals gone, dragon at 145 of 200 | looks past endermen, eats to heal, orders don't break off a fight |
| 4 | dragon's breath, dragon at 1 | leaves breath at once, doesn't eat in it |
| 5 | **dragon dead** in 6 minutes (12 of game time) | |

For the fifth the dragon was put back to 200 health, but the crystals were already gone. A whole fight in one life,
crystals included, has not been done in vanilla.

What stops it from nothing:

- **Ordinary monsters**, mostly early in a life or underground. 15 of the 26 deaths of Ada and Ben were to skeletons, zombies,
  spiders, creepers and pillagers.
- **What a death costs.** Ada took about 40 minutes each time to be back in iron or in the Nether.
- **Food.** Where there are few animals it starves; it does not farm.

### Arenas, in vanilla

| Fight | Before | After |
| --- | --- | --- |
| 2 endermen, iron sword, no armour | 0 of 3 (pillar 3 high) | 8 of 8 (4 high) |
| 1 angry enderman 7 blocks off, iron armour, shield | died in the End | 2 of 2 without a scratch; 2 more had no clear end |
| 4 blazes, iron armour | not measured | 6 of 6 |
| Out of a flooded shaft | 0 of 3 | 3 of 3 |
| `cast_portal` | 2 of 3 | 6 of 6 |

### The dragon, fought by code

In vanilla, in a new End each time: iron armour, sword, shield, bow, arrows, food, golden apples and blocks, no Claude.
"By code" is the ready-made script `dragon`, "by hand" is `attack` with `DragonFight`.

| Script | By code | By hand |
| --- | --- | --- |
| First tries, a perch for every crystal | 0 of 3; 5 to 9 crystals gone, then knocked off a pillar | 0 of 2 |
| What it sees from the ground first; backs off below 13 health | 0 of 4 won; the last two were alive when time ran out, 3 crystals left | 0 of 2 |
| Then climbs for the rest, out of the blast | 0 of 3; all ten crystals gone each time, then knocked off the last pillar | 0 of 1 |
| No perch within 26 blocks of the middle, and a pickaxe to come down with | **2 of 2**, in 8 and 11 minutes, without a death | 0 of 2: one death, one still at it after 15 minutes |

The last two rows of fixes are in the shared code too (the blast, the perch), so the comparison in the last row is fair, but
two fights each is few. `DragonFight` stays until the code has won more often, and in the mod with its own health scaling, where
nobody has tried it. Sonnet has not written a script like this by itself in a game yet either.

### Monsters on the way

Eight small arenas, six AI players in each, no Claude. The time is in ticks until it arrived.

| Arena | Now | Before |
| --- | --- | --- |
| Open ground, 3 zombies, unarmed | 6 of 6, 145 to 170 | 6 of 6, 519 to 1,346 |
| 2 skeletons, unarmed | 6 of 6, 164 to 191 | 2 of 6 |
| Tunnel with a second way round | 6 of 6, about 147 | 6 of 6, about 325 |
| Tunnel, blocked, unarmed | 6 of 6, 387 to 484 | 6 of 6, 307 to 343 |
| Path 5 wide between lava, sword | 6 of 6, 191 to 336 | 5 of 6, one burned |
| Path 3 wide between lava, sword | 6 of 6, 332 to 386 | 6 of 6, two nearly burned |
| Zombie on the target, sword | 6 of 6, 203 to 240 | 6 of 6, 148 to 166 |
| 3 zombies on the target, unarmed | 6 of 6, 828 to 1,228 | 5 of 6, 701 to 1,600 |

All arrived with 19 or 20 health, though in an earlier round one came past the skeletons with 1.3. Unarmed and left
standing near the skeletons after arriving, four were shot. It costs no more than before: 0.08 ms a tick on average.

## Tested (December 2026)

On a dedicated server without a real player, in a copy of the project:

- **Paths:** flat ground, round and through a wall, bridging a five-wide lava trench, pillaring 8 up,
  coming down, swimming, 125 blocks across country, digging from y 64 down to y -19, and going round a
  lava lake instead of bridging it.
- **Mining:** tunnel, box beside lava (it left the 9 blocks that touched it), stairs, strip mine,
  exposed ore. Sealed ore is correctly not found.
- **Fighting:** attack lists by day and night, armour and shield put on, hitting back, retreating,
  eating, dying and coming back.
- **Using items:** buckets of water and lava, flint and steel, levers, beds, bows, eyes of ender,
  bartering. Crafting, smelting and chests.
- **Getting out:** of a sealed, flooded cave, of lava and of dragon breath.
- **Scripts:** loops, arguments, `or_continue`, and `cast_portal` on a floor and over a pit, going on from the step it stopped at.
- **`shelter`** with monsters about.
- **Without Claude installed:** three tries, then a red message in chat.
- **`/player NAME fight`** still works as before.

With the real models:

| Mission | Result |
| --- | --- |
| 12 logs and 20 cobblestone, come back, say "done" | done in 2 min 40 s; the plan took 8 s, an operator turn 0.7 to 3 s; $0.07 for Sonnet and $0.03 for Haiku at API list prices |
| Clear the hostiles, then dig and light a gallery | done; Sonnet wrote a script and Haiku ran it |
| Guard a spot, 160 operator turns | about $0.05; sessions were renewed without trouble |
| Beat Minecraft | [see above](#can-it-beat-the-game) |

## Random walks

Eight AI players at a time, no Claude and no monsters, sent to random places at `/tick rate 200` (the
server managed 85 to 100 ticks a second). "Hit" means knocked about by `/damage ... at` every second or so.

| Walks | Journeys | Lava | Long falls |
| --- | --- | --- | --- |
| Overworld | 154 | 0 | 0 |
| Nether | about 200 | 0 | 0 |
| Nether, hit, before it could catch itself | about 215 | 23 | 11 |
| Nether, hit, since | about 280 | 7 | 16 |

So a path does not lead into lava; being hit beside it does. Catching itself cut that from about 11% of
journeys to 3%, not to nothing: it needs something within a block to place against. Nobody drowned in any of
them. Long falls onto solid ground are still open: it only catches itself above lava or a drop of 40 or more.

## Fights with groups

A flat, walled pen with five pillars, at `/tick rate 100`, no Claude. Four fights with each group: 3 zombies,
3 skeletons, 2 creepers, a witch, 6 zombies, and a mix of 2 zombies, 2 skeletons, a creeper and a spider.

| Kit | Died, before `MobFight` | Died, with it |
| --- | --- | --- |
| Stone sword, no armour or shield | 5 of 24 (3 of 4 against the mix) | 0 of 24 |
| The same and a bow with 64 arrows | not measured | 0 of 24 |
| Iron armour, sword, shield, bow (3 fights each) | 1 of 18 | 0 of 18 |

Four fights of a kind are few. In 36 more against the mix alone, with the stone sword and nothing else, it died
8 times: 3 of 18 moving like a person, 5 of 18 not. The bow took 6 to 22 arrows a fight. Not tried: rough ground, caves, monsters of the outer rings.

## Moving like a person

Four trips round the pen, 150 blocks: 26 s with it and 31 s without, the biggest turn in one tick 50 degrees
instead of 180. It made no difference that shows to fights or to walks in the Nether. Nobody has looked at it in
a real client yet.

In the five-hour try, either model was thinking 25% of the time, and the body stood waiting for an order
16% of it. `set_tactics` was never used once.

## Not tested

- In a real client or a single-player world: how it looks, its skin, whether it moves smoothly.
- Chat and fights with a real person: the tests had stand-ins, who neither run nor hit back. Pausing while no real player
  is online. `follow`.
- What happens when your Claude plan runs out of usage.
- The Deep Sea, and in this mod's own world a fortress and the way to a stronghold.
- By themselves: resting, hitting while retreating, getting back from an edge, stopping when the floor ahead is gone.

## Bugs found while testing

- **It suffocated under gravel** at full strength, "resting until healed". Nothing noticed that its head was buried.
- **It stood over the open End portal and could not get in.** It took the covered portal block it stood on for the
  way in, and `goto` onto a portal meant standing on it.
- **It dug its own bridge away under its feet,** over lava, with 9 blaze rods on it.
- **It threw eyes of ender and left them lying,** always along the same line, so they never crossed.
- **It drowned, again and again.** Paths led through flooded caves, digging next to water was refused
  even from inside it, and a new order cancelled the way up. Air is now a reflex no order stops, and
  long dives are not planned.
- **It ran out of blocks over a lava sea,** was knocked off its bridge and lost everything. It now digs
  more when short of blocks in the Nether, and goes a long way round before it bridges over lava.
- **A piglin knocked it into lava.** It had gone in without gold armour, and fought where it stood, on
  an edge. `enter_portal` now checks what it has packed, paths keep off such edges, and a fight there is
  moved to firm ground first. These came late in the try, so it has not been back to the Nether since.
- **It walked and mined into lava.** Paths, mining, item pickup and digging now all keep off blocks
  that touch lava.
- **Haiku started a task over when it seemed stuck.** The update now says whether a task is getting
  anywhere, and the same order again is ignored.
- **Haiku used `wait` to "let the task run",** which replaced the task. `wait` is now only a step in
  scripts.
- **A bucket would not fill.** The lava was only flowing. It is now called `flowing_lava`.
- **It left behind what it had mined.** It only picked things up at the end of an order, within 10 blocks of where that
  was, and never dug for them. A new order in between, such as after a creeper, and they stayed where they lay. Two tries
  each, before and now: ore at the back of a hole 0 of 4 and 4 of 4 picked up; eight scattered ores with the order given
  again half way 4 and 8 of 8; two trees 11 and 12 of 12 logs.
- **It mined through rock to an ore it could have walked round to.** Four ores behind stones cost it 6 to 7 stone, now none.
- **It picked its own rubbish up again.** What it throws out it now leaves alone for a minute.
- **Both models answered the same message.** The strategist is now told that the operator does the
  talking.
- **Tactics were lost on a respawn,** and it came back in mid-air or under water. Both are fixed.

- **It fought a zombie that couldn't get up to it, for two minutes, and every order waited.** Seen in a real game. In a copy
  of that world the old code never got back to its ore; now it gives up after 14 seconds and mines on.
- **It saw through rock,** and dug straight to ore. It knows only what has been in view now, and looks for ore in caves.
- **It got stuck on a bed, and in running water.** Both are in [pathfinding](pathfinding.md). The jam from the game was not
  seen again: a bed in a passage two high stopped the old code, and the new one gets by. Climbing out of a shaft
  with water running down it works, but takes a minute and a half.
- **It stood by its furnace, and sat out the night.**
- **A game crashed because the mod was compiled while it ran.** Close the game before `./gradlew build`.

## Not tried since the last changes

`ignore_mobs`, cooking on the side and the cave search have been run by hand, not chosen by Haiku in a long game.

## Roadmap

0. **Fights, next:** choke points to make a group come one at a time, then luring creepers into other monsters.
1. **Staying alive between steps.** This is what stands between it and the dragon. Ideas: going to
   shelter as a reflex at night without armour (it is an order now, `shelter`), farming, not leaving on a long trip while hurt or without food,
   a bed and a chest of spares early on, and fetching its things after a death with a plan for it.
2. **`ask` in scripts.** Conditions are there now, as [code](tools-and-scripts.md#code). What is missing is a
   way to stop and put a question to Haiku, with a time limit and an answer to fall back on. It is slow
   and costs a turn, so it is for what the checks can't express.
3. **Saved scripts as tools.** Scripts are already the layer that lets Claude add abilities without a
   restart. Listing each one as an MCP tool would only make them easier to notice.
4. **Doors, ladders and boats** in the pathfinder.
5. **Coming back after a restart** by itself.
6. **A spawn egg.** It needs a texture and a name from the generator; spawning is by command for now.
7. **Several AI players sharing one plan.**
