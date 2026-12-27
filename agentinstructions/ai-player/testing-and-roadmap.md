# Testing and roadmap

[agentinstructions](../README.md) / [ai-player](README.md) / testing-and-roadmap

What was tried and how it went, what nobody has tried, and what an AI player cannot do yet.

## Can it beat the game?

**Not yet.** In one five-hour try it got into the Nether twice, by itself and from nothing, and no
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
- **Scripts:** loops, arguments, `or_continue`, and `cast_portal` on a floor and over a pit, `shelter` with
  monsters about.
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
- Mentioning it by name in chat, and pausing while no real player is online.
- Fighting a real player, and `follow`.
- What happens when your Claude plan runs out of usage.
- The Deep Sea, a real fortress, and the way to a stronghold.

## Bugs found while testing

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
- **It picked its own rubbish up again.** What it throws out it now leaves alone for a minute.
- **Both models answered the same message.** The strategist is now told that the operator does the
  talking.
- **Tactics were lost on a respawn,** and it came back in mid-air or under water. Both are fixed.

## Roadmap

0. **Fights, next:** choke points to make a group come one at a time, then luring creepers into other monsters.
1. **Staying alive between steps.** This is what stands between it and the dragon. Ideas: going to
   shelter as a reflex at night without armour, not leaving on a long trip while hurt or without food,
   a bed and a chest of spares early on, and fetching its things after a death with a plan for it.
2. **Conditions in scripts.** A script can only stop or carry on when a step fails. Two steps would
   cover most of what is missing: `if` / `while` with a few fixed checks (has an item, health below,
   block is), and `ask`, which stops the script and puts a question to Haiku, with a time limit and an
   answer to fall back on. `ask` is slow and costs a turn, so it is for what the checks can't express.
3. **Saved scripts as tools.** Scripts are already the layer that lets Claude add abilities without a
   restart. Listing each one as an MCP tool would only make them easier to notice.
4. **Doors, ladders and boats** in the pathfinder.
5. **Coming back after a restart** by itself.
6. **A spawn egg.** It needs a texture and a name from the generator; spawning is by command for now.
7. **Several AI players sharing one plan.**
