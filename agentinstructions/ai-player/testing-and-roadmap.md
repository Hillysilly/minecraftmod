# Testing and roadmap

[agentinstructions](../README.md) / [ai-player](README.md) / testing-and-roadmap

What was tried and how it went, what nobody has tried, and what an AI player cannot do yet.

## Can it beat the game?

**Once, in vanilla, from nothing, with many hints and 22 deaths**, in [11 hours 37 minutes](#vanilla-december-28-2026). Not yet without
hints, and not in this mod. The goal is under 8 hours with at most one death (5 until December 30).

### Checkpoints

Whole games take too long to learn from, so the way is tested in four parts, each in a new world, with Claude playing and no hints. A part ends
early at the second death.

| Part | From, to | Starts with | Time |
| --- | --- | --- | --- |
| 1 | nothing, to the end of the first night | nothing | 20 min |
| 2 | first night, to the Nether | what part 1 ended with: iron pickaxe and sword, shield, helmet, bucket, 112 cobblestone, 2 cooked chicken, no bed | 60 min |
| 3 | Nether, to 7 blaze rods and 14 pearls brought home | the save part 2 ended with | 200 min (80, then 140, until December 30) |
| 4 | rods and pearls, to the dragon dead | the save part 3 ended with | 130 min |

| World | Part | Result | Notes |
| --- | --- | --- | --- |
| 4101 | 1 | done, no deaths | iron pickaxe at 11:36, shield 15:28, then sword, helmet, bucket. 3 minutes lost looking for iron on the surface instead of digging down; 6 cooked beef left behind in a furnace 214 blocks away |
| 4102 | 1 | done, no deaths, badly equipped | iron pickaxe at 14:58, a shield, nothing else of iron, 1 raw cod. 8 minutes of walking for animals with a full food bar, because its instructions said food comes before iron; they weigh the two now. Couldn't open its own furnace once the tunnel round it was walled off; it digs its way there now |
| 4201 | 2 | done in 68:30, 8:30 over the limit, no deaths | Full iron armour, shield, two buckets, flint and steel after 21 minutes. Then half an hour lost: down to the lava with no food, into a trial chamber, out again at 8 health, and refused to hunt a rabbit for being "too hurt" (fixed: harmless animals, rabbits and fish are always fair game). Lit a ruined portal with the diamond pickaxe it had made on the way: its own plan, not one it was given. Its pack kept filling up with copper (left in the walls now) |
| 4201 | 3 | **failed**: second death at 53:33, 11 of 14 pearls, no fortress found | First death at 17:56: an enderman knocked it three blocks into lava, and the fire did the rest. It had no bed, so it came back 400 blocks from the portal, and needed 23 minutes to have its gear again; nobody told it how. Second: its pillar against two endermen stood on a slope, a hit took it down ten blocks, and it ran from them, which is no use (walls against endermen were tried after this, and were worse). Haiku tried a furnace again and again for half a minute, reported it as "many minutes", and left its only food in there |
| 4201 | 3, again from the same save | stopped after a death at 2:51 | One enderman, a fight begun at 17 health with too little food to heal, resting and eating in between |
| 4201 | 3, again from the same save | stopped after a death at 27:01, 4 pearls, no fortress | 10 minutes in the Overworld for food. Then its sword, sweeping, scratched a zombified piglin beside the enderman, the pack came, and it stood building walls while they bit |
| 4201 | 3, again from the same save | stopped at 70 min, 1 death: 6 of 7 rods, 4 of 14 pearls | Fortress at 33:13, the first in four tries. At 38:41 it burned to death by the blaze spawner: it fought on in the flames, and pulled out with less health than the fire still had to take. It came back at the world's spawn: the bed by the portal had not counted, having been used while sneaking, as with 11 of 13 beds before |
| 4201 | 3, fifth try, same save | stopped at 29 min, 1 death: 3 of 7 rods, 2 of 14 pearls, all lost | Fortress at 21:19, twelve minutes sooner: it now sees what it has searched. Burned to death by the blazes at 27:34. It went in with 17 food, too little to heal, and porkchops in the pack; it broke off at 10 health and ran down a straight corridor with five of them shooting after it. |
| 4201 | 3, sixth try, same save | stopped at 30 min, no death: 0 rods, 1 pearl | It looked for the fortress through tunnels at y 4 to 16 and called every place it came by "still no fortress"; it went right under the real one. The search record counted by distance and agreed. Now it counts what lines of sight reach, and `explore` takes a place to go to. |
| 4201 | 3, seventh try, same save | stopped after a death at 3:06 | An enderman on a ledge, with no room for the boat: down to 3 health. Then out through the portal at night with 13 health, its food left cooking, to fish beside a drowned with a trident. It walled itself in with 1 health, and came out again after 8 seconds because it had nothing to eat, with the drowned 3 blocks off. All four are fixed |

| 4201 | 3, eighth try, same save | **failed**: second death at 120:34 (limit put up to 140 for it), 12 pearls, all 7 rods found and lost | 12 pearls by 32:25, and no trouble with endermen. Put them in a chest by the portal before going on, untold. Fortress at 78:40: 44 minutes of searching the wrong squares, in small hops. 7 rods at 85:35, and dead 11 seconds later beside the spawner, on fire and cornered, with two blazes 4 blocks off that it was told "can't get at you" (fixed: hanging in the air is not being held up). Then new gear in half an hour, and on the way to its things two piglins ran after it for 20 seconds, with no gold on it, and killed it in two blows and a bit. Turning on whatever keeps up with it was tried in an arena (`tail.sh`) and made no difference, 8 of 8 lived either way, so that is not in |

| 4201 | 3, ninth try, same save | home at 125:00 (limit put up from 80 to 140 for it), **no deaths**, 6 rods and 12 pearls, made into 12 eyes: enough at the most a portal can want, none to spare | Slow on pearls: 6 after 33 minutes, one enderman to an order, then called off for bringing nothing "for many minutes", 65 seconds after the last. Ruled out two squares for their bastions. 11 minutes and 13 minutes on two trips for food, 5 of those stuck in a flooded pocket. Fortress at 104:15, 6 rods by 115:48, and out of there alive, the first time. The fixes for all of that came after it began |

| 4201 | 3, tenth try, same save, told to have exactly 2 potions of fire resistance before the blazes | time up at 140, **no deaths**, 2 potions, 9 pearls, no rods | Both potions after 11 minutes, for about 22 ingots; then Haiku threw one out with the water bottle (`drop_items potion`, fixed). The next came at 132 minutes, so it left the fortress it had found at 38 and never fought a blaze. Body updated on the way, 62 seconds not counted. Saved as `saves/cp3-4201-2potions` |

| 5301 | 3, new world, full kit and a lit portal, told to have exactly 1 potion | time up at 140, **1 death**, 3 pearls, no powder left | Potion at 44 minutes after 35 to 40 ingots, fortress at 56. 4 rods in the 3 minutes the potion lasts, never hurt much; the last 2 took 33 more minutes, down to 4 health once, 6 rods left lying until they were gone. Home at 117 with powder for 12 eyes, the first time with a bartered potion. Then to a warped forest for pearls with the powder in its pack, not in a chest: killed there by an enderman at 131, and the powder was gone. An earlier start of this run fell 38 blocks at 6:30, a bug since fixed, and is not counted |

| 4201 | 4, first try, from `saves/cp3-4201` | **failed**: second death at 63:57 (5 minutes over 4 hours played), dragon still at 200, one crystal left | Stronghold found at 29:00 after six throws, portal open at 44:30 with 11 eyes, in the End at 45:48. 9 of 10 crystals with 13 arrows and by hand. First death: thrown off its own pillar, 25 blocks, no boat or water to land in. Got all its gear back. Second: went for the dragon with 13 health, two blows of 6.4 on its way out of the breath. Sonnet took one crystal for harmless; it healed the dragon all along |

| 4201 | 4, second try, same save | **done in 88:02, no deaths: dragon dead** | All 12 eyes at the stronghold, found at 40:21, 11 used. About eight minutes went on looking for the portal room, even after it had broken the spawner beside the portal. The End refused it for want of food, arrows and a boat, so it went back: sold coal to a weaponsmith, bought 32 arrows from a fletcher, and Sonnet sent it for a bucket of water. In the End at 73:02. A shot at a caged crystal pillared up to y 129; down again with an ender pearl. All ten crystals, then the dragon in seven minutes, never below 15 health |

What the body does wrong gets fixed in code. What was a bad decision gets better information or a better tool, not a script that decides.

**How many potions? Two** (the user's call, 2026-12-30); what is left to get right is how it uses them. A potion costs 11, 44 and 121 minutes, by luck, and is worth
about 4 rods, of the 6 that 12 eyes take. The blazes with two, from `cp3-4201-2potions` (the time for part 3 was used up already, so no try at
that): fortress after 10 minutes, but the body threw both potions at strays far from the spawner, 1 rod for 345 seconds of them. At 2 health
with no food it sat walled in for ten minutes, turning every order down, and was killed coming out. Its 11 pearls were gone before it was back.
Then Sonnet stood it still, since five hours could not be met any more; stopped there, at 80 minutes. Potions, walls and eating rotten flesh when
told to are fixed, and the start message now says to go on when the time is up. A second go from the same save, the same day: 12 pearls at 8 minutes, then killed by a small
magma cube on a ledge at 13:46, 140 blocks short of the fortress, both potions unused. Went back for its things with 60 blocks and no armour, ran out of blocks
over a gap, was shot at by ghasts, had most of its things again at 35 minutes, and was knocked into lava seconds later: dead with a potion against fire in
the pack, 0 rods. Both deaths were the body (walking off a ledge without hitting back, lava), fixed and tested on the very spots. The blazes with two
potions kept for the spawner are still to be seen. A third go, the same day: died at 13:33, before the fortress. A ghast's fireball threw it off its bridge 40 blocks down into a lava lake, and both potions sank in the lava out of reach. Stopped there, with everything lost. Hitting fireballs back and throwing potions so that they work are in since. Having `goto` dig up blocks before it crosses lava was tried and dropped: slower, and no safer (`trek.sh`). A fourth, straight after: fortress at 7:47, one potion gone on blazes in the corridors, 3 rods and 9 pearls at 14:32, never found the spawner; burned to death at 16:22 running away with the other potion in the pack. Rebuilt a shield, sword and food in 25 minutes, ran out of blocks 100 short of its things, and Haiku gave them up with 150 seconds left against the plan. Killed at 50:10 with no armour by magma cubes and a blaze, 1 rod to 2 in hand. In since: the potion goes whatever it is doing, and the update lists the parts of a fortress not looked into. A fifth (December 30, not a fair try: it began with two bartered potions, and the code was changed under it four times): fortress at 8:34, both potions gone far from the spawner; shot off its own bridge above the spawner at 107:58. Geared up again and bartered two more by 189 min, but was sent there by x and z only, dug up onto a roof above the cavern and lost both potions there. Home alive, time up at 272 min: 0 rods, 12 pearls. In since: `Trail.back`, bridges of wood, no `anyway` for the potion.


**In normal fortresses the body does this well.** On December 30 it was put into ten of them (`forts.sh` finds them, `fort.sh` runs five at once; no Claude), 30 to 60 blocks from
the spawner, in iron with a diamond sword and one potion against fire, for three minutes: 0 of 20 died, 4 to 5 rods each on average. So what loses rods is arriving without the potion, not the fight.
With Claude playing (`fortc.sh`), 58 blocks from the spawner in one of the ten, with stage 3's kit and two potions: 7 rods in 5:12, no death, both potions used within 10 blocks of the spawner.
Started outside (`fortw.sh`, another world, 63 blocks from a fortress it saw by itself): at the spawner in 3 minutes, both potions used there, 7 rods in 7:57.
The runs from `cp3-4201-2potions` all used one fortress whose spawner sits over a long drop. There, after blazes that hovered, it built a bridge twelve blocks above
the spawner, ran out of blocks and was shot off it. `FlyerFight` no longer builds out after them: with fire resistance it goes to the floor by a spawner it has seen, else says why
it can't. On that ledge (`hover.sh`) 2 of 3 fell before, 0 of 3 since; in the ten fortresses no difference. Not fixed: `goto` can still end on a bridge right above where it should be
(`walkin.sh`). Tried and taken out: no shield against blazes while fireproof, and no breaking off to hit back: 15 rods against 24 in the same five.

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
- **Food.** Where there are few animals it starves. It can farm and breed since December 28, but no run has shown yet whether it does.

### Vanilla, December 28, 2026

Both from nothing, normal difficulty and normal tick rate, four and a half hours. The code was changed and the server
restarted many times on the way, each time with both put back where they were.

| Player | Deaths | Iron armour | Diamonds | Nether | Got to |
| --- | --- | --- | --- | --- | --- |
| Ada | 4: creeper, creeper in a dark cave, piglins, cave without armour | yes | 3 h 02 min | 4 h 06 min | the Nether for five minutes, no fortress |
| Ben | 2: wither skeletons, blazes at a spawner | yes | 2 h 24 min | 2 h 43 min | a fortress at 3 h 16 min; 8 blaze rods and 5 pearls carried home at 4 h 24 min, then 5 eyes of ender |

Six deaths against 26 the day before, in less time: 4½ hours for two against 7. That was at double tick rate, which
leaves Claude half as long to think, so not all of the difference is the code.

They had help from outside: Ben was given 32 netherrack when it stood on a pillar over lava without a block (a bug,
since fixed), was teleported to the forest at the start, was told where its portal really was and that fortresses and
bastions lie on a grid (now in its prompt), that its things were not gone, and later to go home with the rods. Ada was
told that its first gear had rotted, where its obsidian was, and that `mine_blocks` walls lava off.

On the second day (Ben alone) it was told more: that its things were waiting after its third death (an enderman), to make 14 eyes,
to fetch its bed and use it in the stronghold, that the stronghold was right under the place its throws had given and how to dig there,
where to find string, and which three frames were empty. That last one was read with server commands; since then the
[update](fighting-and-reflexes.md#what-the-update-points-out) says it.

**The End (Ben, afternoon of the second day).** The portal opened at noon. All ten crystals are broken, the last two by hand,
one of those at the cost of its life. After about 9¾ hours of play it had 20 deaths, 13 of
them in the End, some of those on purpose, since there is no food there and a new life was the only healing. The dragon was at about 103 of 200 and can't heal. What cost it most:

- It went back in with empty hands after each death, and the platform there lies buried in the rock: without a pickaxe it is a pit.
- It broke its own bed beside the portal, to come back on the surface, and came back 2000 blocks away.
- Haiku broke off good orders because they looked wrong: a way that led away from the goal first, the dragon being in the air.

**The dragon died at 17:13 on December 28**, after 11 hours 37 minutes of play and 22 deaths, 13 of them in the End. The last life took
27 minutes: a stone axe and two stone pickaxes made at spawn, no armour, no bow, 2,080 blocks on foot, and three perches (92 to 89, to 53,
to 0 health). The owner gave that plan. The two deaths before it were on trips for iron and lost gear that the fight
didn't need. What changed during that life: the heaviest blow instead of the most damage a second (stone axe 9, stone sword 5), only ever at
the head, and waiting 9 to 14 blocks from the fountain, since the dragon lands on whoever stands beside it.

It was given hints all along, but no items and no teleports that day.

What it still lacked after the first day: 7 more pearls for 12 eyes, the stronghold, the End. Food runs out on long trips in the Nether, and after a death
Ada still goes back into the same cave without armour.

### Arenas, in vanilla

| Fight | Before | After |
| --- | --- | --- |
| 2 endermen, iron sword, no armour | 0 of 3 (pillar 3 high) | 8 of 8 (4 high) |
| 1 angry enderman 7 blocks off, iron armour, shield | died in the End | 2 of 2 without a scratch; 2 more had no clear end |
| 4 blazes, iron armour | not measured | 6 of 6 |
| Piglin brute, iron armour, shield, no boat | not measured | 3 of 3, down to 14, 6 and 12 health |
| The same with a [boat](fighting-and-reflexes.md#groups-of-monsters) | 3 deaths while the boat went down in front of it, or beside it without reckoning with its speed | 5 of 5, four without a scratch |
| 1 or 2 endermen, the same gear and a boat | not measured | 4 of 4, without a scratch |
| Falls of about 10 to 48 blocks onto stone with a water bucket or a boat | not measured, but for one of 12 blocks with neither, which hurt | 6 of 6 unhurt, bucket and boat taken along again |
| Out of a flooded shaft | 0 of 3 | 3 of 3 |
| `cast_portal` | 2 of 3 | 6 of 6 |

Two endermen against a bot in iron armour that starts at 8 health, on flat ground, December 29. Changes that sounded right and were
measured before they were kept:

| Idea | With it | Without it |
| --- | --- | --- |
| Walls itself in when they come | 11 of 16 lived | 16 of 16 |
| Never runs from one (a single enderman, 7 health) | 11 of 12 | 12 of 12, three of those rounds disturbed by another one |

Neither was kept, but this one was, on December 29, for one enderman on the ground in a crowd of 20 calm zombified piglins:

| Build | Fights in which the piglins were angered | Lowest health in any fight |
| --- | --- | --- |
| Before | 3 of 10 | 9.3 |
| Holds an axe or a pickaxe near them (8 fights, 12 piglins) | 0 of 8 | 2.5: too weak, dropped |
| Checks each swing: jumps, or waits, if the sweep would catch one | 0 of 10 | 15.8 |

And four angry zombified piglins against a bot at 13 health: 8 of 8 lived, never under 12 health, since it no longer starts on walls that
take longer than they do. Before, 7 of 8: in one fight it built walls, and that is the one it died in.

The one death in the first table's second row showed a real fault instead: resting to heal in the middle of an attack order, it
counted as fighting already, and nobody hit back. Now a rest or a bite gives way.

Blazes, December 29: iron armour, shield, iron sword, right beside a real spawner for 200 seconds of game time.

| Build | Lived | Lowest health, on average | Rods |
| --- | --- | --- | --- |
| Steps out of flames, and counts the fire still to burn | 6 of 6 | 11.8 | 10 to 17 |
| Before | 5 of 6 (one burned to death) | 9.4 | 10 to 14 |

With the spawner four times as fast 6 of 7 died either way. A fireball costs about 8 health, fire included, and the shield only covers
the front. Walls round it would not do: a blaze that sees its target stays where it is and shoots.

As in the fight that killed it in the fifth try: 17 food, 18 health, two porkchops, up to six blazes, a corridor with one side passage.
Told to go straight back in each time, for 200 seconds:

| Build | Lived | Rods of those that lived |
| --- | --- | --- |
| Hides from blazes, eats before a fight | 4 of 8 | 5, 9, 10, 10 |
| Runs 24 blocks away | 1 of 8 | 7 |

Three of the four that died hiding had got behind walls first, with nothing to eat: they came out as hurt as they went in. So an
`attack` on blazes now answers with how many meals it carries when that is fewer than 6, and what they usually cost.

The same with ten porkchops, sixteen bots at once, about 100 seconds (`blz16.sh`; one build, `flag.sh` puts in the switch):

| Build | Died | Rods, all together |
| --- | --- | --- |
| Before | 8 of 16 | 48 |
| Breaks off at 12 health and goes out of sight | 4 of 16 | 42 |
| The same, where they can't see it from 3 blocks to the side either | 2 of 16 | 72 |

With only two porkchops the first version was no help (`blz8.sh`): 1 of 8 died against 2 of 8, with 24 rods against 35. Cover without food is waiting.

**Fire resistance** (December 29, `blzf.sh`: the same sixteen rooms, ten porkchops, a minute and a half at double speed):

| | Died | Lowest health, on average | Rods, all together |
| --- | --- | --- | --- |
| Without | 0 of 16 | 10.6 | 105 |
| The effect from the start, 3 minutes | 0 of 16 | 19.1 | 160 |
| A potion in the pack, drunk by itself | 0 of 16 | 19.4 | 123 |

**Bartering** (`barter.sh`): `use_item` with gold on a piglin over and over, as Haiku had it in the game, trades 1 ingot of 9, since a piglin takes
6 seconds over each and refuses the rest. That run was told "35 tries, no pearls" after two trades, and dropped the idea. The order `barter` traded all
9 with one piglin and all 24 with four. An ingot brings fire resistance 1 time in 29, and 2 to 4 pearls 1 time in 47.

**The hole** (`pit.sh`, December 29, netherrack floor): gold at the bottom of a hole brought a piglin 4 blocks away in by itself in 4 of 4 rooms, within a
minute. `barter`, which digs the hole and baits it, got piglins into it in 7 of 9 rooms; in the other two none was seen in it, and trading went on
without. Digging the ground out from under one that looks at its gold is the second choice: it worked in 5 of 9 rooms. Told to mine nether gold with a
piglin 8 blocks off, the bot leaves all 6 blocks alone; with none about it takes all 6.

**Swimming** (`swim.sh`, December 29: six lanes of bedrock, two bots each, nothing to dig or build with):

| | Before | Now |
| --- | --- | --- |
| Open pool, 60 blocks | 2 of 2, about 28 s | 2 of 2, about 20 s with a stop for air |
| Flooded tunnel of 24 | no way | 2 of 2 |
| Two of 28 with an air pocket between | no way | 2 of 2, with a stop in the pocket |
| Shaft down 8, tunnel of 10, shaft up | no way | 2 of 2 |
| Tunnel with two bends | no way (a longer one) | 2 of 2 |
| Tunnel of 70, longer than a breath | no way | no way: right |

The least air any of them had left was 99 of 300, and none was hurt.

**Bastions** (`bastion.sh`, real ones, full iron, shield, bow, order `loot`): of 9 bots 6 got inside; brutes killed 3 of them within 25 seconds, 2 found
no way on, 1 was still looking after two minutes. Not one chest opened. No bastion chest holds a potion; they hold gold, and magma cream to brew one.
The four kinds are built from fixed pieces, turned and mixed, so a route for each kind is possible, but it needs an answer to the brutes first.

Three zombies among eleven calm piglins of both kinds (`pigcrit.sh`): a piglin got hit in 0 of 8 fights with every blow from a jump, 2 of 8 before.

Boats on the floor of a warped forest, covered in roots and sprouts, one enderman a round: 8 of 8 lived without losing any health, the boat
caught it in 6. Before, a boat only went down where bare floor was in sight, and in the Nether none ever caught anything. The old build
has not been through this scene, so there is no comparison yet.

A drowned with a trident, as in the seventh try at checkpoint 3: night, 13.4 health, 17 food and nothing to eat, told to fish, 100 seconds of
game time, no Claude. The order ends at once with the new build and nobody gives another, which makes it easier than a game:

| Build | Lived |
| --- | --- |
| Reckons with tridents, hides from them, stays walled in while one waits | 8 of 8, seven without a scratch |
| Before | 0 of 8 |

One enderman on the ledge at 11 93 51 above that portal, iron armour, shield, two boats, full health, about 27 seconds of game time a fight:

| Build | Lived | Lowest health in each fight | Killed in that time |
| --- | --- | --- | --- |
| Calls it over from flat ground | 8 of 8 | 11, 16, 17, 19, 19, 20, 20, 20 | 4 |
| Before | 7 of 8 | 2, 2, 11, 14, 16, 20, 20, and one death | 7 |

The boat caught no more of them than before (3 against 4), so it is the ground that helps, and it takes longer.

**Words or pictures?** Twelve places in world 4201 (`views.sh`, `ask.sh`, `score.pl`). Asked which of eight directions gets furthest on foot, against
what a search of the blocks says (`/aiplayer view NAME` writes all of it to `aiplayer-views/`). A picture is a strip of the whole horizon (`View`)
and a map from above of what has been seen (`Explored`), drawn by the mod along lines of sight. Share of the best distance, and good picks (80% of it):

| Told | Haiku | Sonnet | Tokens for the question |
| --- | --- | --- | --- |
| A blind guess | 56% | 56% | |
| The update as it was | 49%, 2 of 12 | 48%, 2 of 12 | 1,300 |
| With a line for each direction | 79%, 8 of 12 | 73%, 7 of 12 | 1,500 |
| With the two pictures | 68%, 4 of 12 | 78%, 6 of 12 | 2,100 |
| With both | 72%, 7 of 12 | 77%, 7 of 12 | 2,250 |

So the lines are in every update. The pictures are no better at this, as far as twelve places can tell, so the strip is not given to it. The map is, 448
blocks across, but only with the first update after an `explore` that failed: 256 tokens each time. A live bot got one and went on as usual
(`maplive.sh`). Whether it finds things sooner with it has not been measured; `-Dhillysillymod.aiMaps=false` turns it off for comparing.

What the update tells, looked at in an arena (`senses.sh`): a blaze rod 20 blocks off is listed, still listed with a wall in front, and forgotten once
the wall is gone and so is the rod; cows 45 blocks off are listed, and heard behind the wall; a fireball is "COMING AT YOU". The fortress of world 4201
is noticed from 3 of 4 spots 134 to 138 blocks from where it starts; with only starts within 7 chunks counting, as before, that was impossible.

Where to look next for a fortress, simulated (a square of 432, 400 searches, three guesses at how far it sees), walk until it is found on average:

| Rule | Sees far | Middling | Sees little |
| --- | --- | --- | --- |
| The unseen patch that has the most unseen ones round it for the walk there (now) | 552 blocks | 605 | 975 |
| The nearest unseen patch (before) | 713 | 902 | 1152 |

Fishing, four bots with an iron sword, each in a pool with ten salmon and told to get six, one minute: 23 of 24 when they swim straight at them, 0 of
24 before.

`explore` from the portal of world 4201 towards x -408 z 120: the fortress found in 3 of 3, after 2:40 to 4:50 of game time, never below y 51.

**Where this is (December 29, 16:00).** The ninth try at checkpoint 3 came home with 12 eyes and no deaths, over time. Its world is `saves/cp3-4201`, and
checkpoint 4 goes on from there, at about 3 h 10 min played. The first try got to the End in 46 minutes and died there twice. Since then: new armour
goes on over worn armour of the same kind, the stronghold's place and the healing crystal are in every update, paths stay under ground, it wants
health for two of the dragon's blows and stays clear of its head on the way out of the breath, and the End asks for a boat or water. With those the second try killed the dragon, without a death.

**All four parts have been done now, but not as one game.** The world of the last three began with what part 1 leaves one with, part 3 took nine tries
and part 4 two. Added up, the tries that worked come to 20 + 68:30 + 125 + 88 minutes, about five hours, with no deaths. Next: one game from nothing
to the dragon, in a new world, without going back to a save. The won world is `saves/cp4-4201-won`.
Chests count: the test script only counts what it carries, so look into the one by the portal before calling a try failed.

A bed put down by day with a shield on the arm: 4 of 4 count as home, against 2 of 13 in the logs before.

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
two fights each is few. In the mod, with its own health scaling, nobody has tried it. Sonnet has not written a script like this by itself in a game yet either.

On December 29, with a stone axe, no golden apples, 64 arrows and the clock at double speed, each fight in a new End:

| Script | Result |
| --- | --- |
| All of it as code, as above | 3 of 5. One gave up on the last crystal, which healed the dragon again; one died in the breath under its head |
| The crystals as code, then `DragonFight` | 2 of 4, both deaths by breath: it stepped out of the cloud and walked back in, or its reflex and the fight took turns at the edge |
| The same, with [paths round clouds](pathfinding.md#harmful-clouds) and the fight alone in charge of leaving them | **4 of 4**, with 20 health at the end each time |

With the sword alone, no bow, after `DragonFight` was rewritten (December 28; crystals taken away beforehand, or one left to climb for; iron
armour, shield, about 20 cooked food, no Claude):

| Fight | Result |
| --- | --- |
| Standing 2.2 blocks from the head | 200 to 74 in 8 minutes, down to 3 health twice |
| Standing as far off as the sword reaches, away at landing and takeoff | **dragon dead** in 11 minutes, one life; clouds took it to 2 health once |
| The same from the top of the last tower | died: it built a bridge at y 95 and was knocked off; now it climbs down first |
| One crystal by hand, then the dragon, dodging fireballs | 200 to 7.5 in one life, then the server was stopped; the next bot finished it |
| Running straight out of clouds | **dragon dead** in about 12 minutes, one life, one hit by breath |

The second death in the End on December 29, and two in tests after it: when the breath came, the bot ran out of it straight under the dragon's
head, for three blows of 6.4 within a second. Every way out was as good as the next, and it took the first on the list. Now no way out may
take it nearer to the head, the neck or the body. With the dragon sent down over and over, worn iron, no crystals (`drgperch.sh`), 200 seconds at
double speed each:

| | Sent down | Deaths | Blows while it sat |
| --- | --- | --- | --- |
| Before | 6 | 2 | 6 |
| Now | 5 | 0 | 0 |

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
- **It picked its own rubbish up again.** What it throws out it now leaves alone for five minutes.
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

From the run of December 28:

- **It shot a peaceful piglin that stood in its way, and all six came.** The path search took every piglin for a
  monster, gold helmet or not. It cost Ada its diamond sword. Now it walks past.
- **Lava at head height cost a path nothing.** Ben clipped it on a step up, twice in the same place.
- **A blaze above came before the wither skeleton in its face.** What is on foot, after it and near now comes first.
- **It took the word "gone" for "gone".** "Gone after another 300 s of you being near" was read as "it is gone", and
  Ben gave up five blaze rods. The line starts with STILL THERE now.
- **With a full pack it left its armour and picked up copper.** It makes room for what matters now.
- **It threw away its building blocks in the Nether** to make room, and was left on a pillar over lava.
- **It climbed a tower against an enderman far below it** and stood there for a minute.
- **Walking to a monster out of sight cancelled its own digging,** every tick.
- **A furnace it could not reach stopped it for minutes.** It tries another, or makes its own.
- **Lava beside obsidian or diamonds** stopped it from mining them. It puts blocks against the lava first.
- **Its record of what it had left behind was lost with a restart.**
- **A bot that died of its own order crashed the server.** The blast of a crystal it hit ended the order while the order was still
  running.
- **Too hurt to hunt.** The rule against going after monsters with little health held for pigs as well, so a hungry bot with half a heart
  could not get the food it needed to heal.
- **The cover before a crystal would not go down** when it stood a little off the middle of its block and was in the way itself.
- **"Need a better tool than it has"** was read as "digging stone by hand is refused". It says now that it is slow and goes on.
- **It could break its own bed by the End portal.** `mine_blocks` leaves that one alone now.
- **What it dropped falling off a tower was noted at the height it died at.** The note gives the ground below now.
- **A walk said only where it was going.** It tells how many steps and blocks are left, and when the way leads away from the goal first.
- **It looked for a "nether_fortress" and there is no such thing.** The game calls it `fortress`, so `explore` could walk past one in plain view: 30 orders
  in the logs, as many as with the right name. And `nether_bricks` only counted within 20 blocks. Both now end at the first sight of the fortress.
- **Every update promised food in an empty furnace.** What `open_container` took out stayed on the list as "9 cooked_salmon, ready", so both
  models kept going back for it, and in the end left the Nether for want of it. An emptied furnace is forgotten now, and opening it again says who took what, and when.
- **It could not catch fish.** It only struck from the ground, and in the water kept making new paths to where the fish had been. It swims straight at one
  now, and hits as soon as it can.

## Not tried since the last changes

`loot` in a bastion, a temple, a shipwreck or a real mineshaft. It has been through two villages (a chest, 35 hay bales) and has
emptied a chest minecart that was put there.

`build_portal`, throwing junk out by itself and walking past piglins have been run by hand, or for a few minutes at the
end of the long run.

## Roadmap

0. **Fights, next:** choke points to make a group come one at a time, then luring creepers into other monsters.
1. **The dragon from nothing, in under 8 hours, with fewer deaths each time**, down to none, and without coding the route. For that it has
   [a sense of what it is fit for](fighting-and-reflexes.md#is-it-fit-for-that), walls itself in to heal, stocks up on the way and sticks to its
   orders since December 28. To be measured in fresh worlds without hints: deaths, and the time to iron, the Nether, blaze rods, the
   portal and the dragon. Only what goes wrong in more than one world gets fixed.
2. **`ask` in scripts.** Conditions are there now, as [code](tools-and-scripts.md#code). What is missing is a
   way to stop and put a question to Haiku, with a time limit and an answer to fall back on. It is slow
   and costs a turn, so it is for what the checks can't express.
3. **Saved scripts as tools.** Scripts are already the layer that lets Claude add abilities without a
   restart. Listing each one as an MCP tool would only make them easier to notice.
4. **Ladders** in the pathfinder.
5. **Coming back after a restart** by itself.
6. **A spawn egg.** It needs a texture and a name from the generator; spawning is by command for now.
7. **Several AI players sharing one plan.**
8. **No knowing about lava it can't see**, once it has beaten the game: to be decided then. It would have to plug the hole or back off when it
   breaks through, and would likely die more often. How it is now: [Lava](pathfinding.md#lava).
