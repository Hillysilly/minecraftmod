# Fighting and reflexes

[agentinstructions](../README.md) / [ai-player](README.md) / fighting-and-reflexes

Attack lists, the tactics Claude can change in a fight, and what the body does without being told.

## Against players

It hits back by reflex. It doesn't wall itself in or run from a player who is after it: they have a pickaxe and are as fast
as it is. It stops pillaring as soon as it is hit or they are in reach, since with blocks in its hand it can't strike.

## Design

`AttackTask` picks the next target from the list and walks there with the pathfinder. Against monsters
`MobFight` then takes on everything about at once; against players, animals and a single monster met with a
sword, the [PvP brain](../fake-players/pvp-brain.md) does. Claude does not aim or time anything. It chooses
**whom** to fight and **how**.

### Groups of monsters

**Where to stand.** Every three ticks `MobFight` scores the places up to six blocks off in 16 directions:
the danger from each monster there, the footing, and how well the place suits its way of fighting.
The less health it has, the more danger counts, so it grows careful instead of running away.

**Danger depends on the kind and the distance** (`Danger`), since distance means something else to each:

| Monster | Close | Middle | Far |
| --- | --- | --- | --- |
| Zombie and other melee | its full damage | falls off fast, later for fast ones | none |
| Anything holding a bow, crossbow or trident | half: it can be cut down | full, 5 to 15 blocks | fades out by 28 |
| Creeper | deadly within 3 | falls off fast | none past 8 |
| Creeper with its fuse lit | twice as deadly | falls off fast | none past 7, where the fuse goes out |
| Witch | full within 10 | gone by 13 | none |

What can't see the place can't shoot at it, so cover counts by itself.

**What its hands do**, most pressing first: let go of a nearly drawn arrow; shield up to a blast, a bow being
drawn or an arrow on its way, at any distance; hit what is in reach; eat; shoot; run.

**Archer by default.** With a bow and arrows it keeps what it shoots at 9 to 20 blocks off, creepers first.
Without, it fights with a sword. It holds the shield up to archers for 1.5 seconds at most before it shoots back.

**Four fights the brain can't do** have their own code, picked by target:

| Class | Against | How |
| --- | --- | --- |
| `DragonFight` | the Ender Dragon | arrows while it flies, the weapon with the heaviest blow (an axe rather than a sword) to the head and nothing but the head while it perches, and down from any pillar first. It waits 9 to 14 blocks from the fountain. It stands in front of the head, as far off as a blow still reaches (head and neck hurt whatever is within a block of them), leaves when the dragon has roared for 1½ seconds, before the breath comes, and keeps out of its way while it lands and takes off. Every hit it takes is in the debug log with the dragon's phase and distance |
| `FlyerFight` | blazes, ghasts | shield up while a shot is coming or about to, arrows in between, sword for whichever is in reach |
| `CrystalTask` | end crystals, without arrows | climbs up to three blocks beside one, puts a block in between and strikes over it. The blast comes from floor height, so that one block keeps all of it off |
| `EndermanFight` | endermen | from a pillar four blocks high, on level ground if there is any within 10 blocks, where they can't reach it: it looks one in the eye to call it over, then hits its body from above |

`CrystalTask` runs when `attack` names `end_crystal` and the arrows are used up. It digs the blocks for the climb first, opens cages, and gets
down between crystals, by its own pillar or with a leap and a boat to land in. In a test it broke all of 5, one of them caged, without a scratch.

With a bow, it builds itself a perch where the ground gives no view: from the ground up, never higher than the crystal. Measured from where it
stood, one pillar was built on another, up to y 133 for a crystal at y 81, and it was stuck up there in the game it won (`climb.sh`: y 89 to 93 now,
all ten crystals gone in 2 of 2). What can't be seen from that height is in a cage, and gets broken by hand.

A `goto` from a pillar or tower gets down first, unless the place is up there too: by digging, or with a leap into water, a boat or a slime block it
carries. Before, it built a bridge through the sky until its blocks ran out. Stranded 68 blocks up (`down.sh`): with a bucket and with a boat both
down unhurt, neither before. With nothing but blocks it still stays up there.

For the endermen, the pillar only goes up while every angry enderman is at least 18 blocks off, and only when nothing else is after
it. If one arrives before it is up, it fights with sword and shield instead, and may climb again once that one has
teleported off. Three blocks high is not enough: hit, an enderman hops. Higher than that, on a cliff say, neither can hit
the other, so it goes down to it. After 8 seconds without a hit it tries it on the ground.

**With a boat in the pack** `BoatTrap` comes before all that, against endermen, wither skeletons, piglin brutes and
vindicators. A boat takes aboard whatever stands right beside it, and a monster can't get out, nor teleport out. So it goes
down at the monster's side, a hand's breadth off, on top of roots and sprouts if there are any (on top the game doesn't allow it, and one that walks at a boat steps up
and over it). Then the bot stands 2.3 to 2.9 blocks off, past the monster's arms, and hits it, and afterwards breaks the
boat and takes it along. An `attack` order against endermen without a boat is answered with a note that one is missing, and in what order to
make it: told only that it is missing, Haiku queued the boat behind the hunt, where its turn never came. Not while anything else is within 6 blocks, since each try costs it the swing of its sword.

On a ledge or a slope there is hardly ever room for a boat beside one, and it is down to blows. An enderman comes to wherever it is called
from, so before it stares at a calm one the bot walks to flat ground, if there is any within 14 blocks with the enderman in view.

**Fish** it swims after, straight at them while they are in view within 16 blocks, instead of by a path.

**A drowned with a trident** hits twice as hard as an arrow, from water where there is no getting at it. `outmatched` counts the swim there as
time under fire, and the retreat looks for cover instead of distance, as from blazes. An order to hunt an animal ends when the bot is below 14 health and such a one is
after it, and says where it is.

**Badly hurt, it doesn't go after the next one.** In an attack that was ordered, below 45% health and with nothing after it
within 7 blocks, it eats, digs in and heals to 80% first. If it can't, the order fails and says why.

A blaze burns for 60 ticks before the first of its three shots, so the shield only goes up for the last dozen.
Holding it up all the time it burned, it never got to move with several blazes about.

**Its back to the tunnel** (`Cover`, the user's advice: blazes don't chase). It remembers where it came in from out of their sight, and doesn't go
more than 12 blocks from there after one without waiting five seconds first. At 12 health, less the fire still to burn, it breaks off, goes out of
sight, eats, heals to 17 and goes back. With nothing to eat the attack ends there and says so. Hidden means from where each blaze is and from 3
blocks to any side of that (`Goal.drifting`): a corner of their own room hid it for a second, and three of four died in one.

**Hit while walking off a ledge.** Beside a drop `AttackTask.findFooting` walks to firm ground for up to 5 seconds and does not fight meanwhile. An
enderman and then a magma cube with 4 health killed it that way, the second in the basalt deltas on December 30: eight hits, not one blow back. Now the
walk ends once it has cost 3 health (`TOLL`), and it fights where it stands for 10 seconds before it looks for firm ground again. On that very ledge
(`ledge3.sh`, 18 fights each): under 9 health in 7 and one death before, never under 12 since. With endermen on a ledge (`ledge2.sh`, 8 each) no
difference, no deaths. Turning round at the first or second hit had made none against vindicators (`slope.sh`, `ledgev.sh`, 24 each), which never got it stuck like that.

**In lava** (`EscapeTask`) it heads for the nearest shore, and uses a potion against fire at 12 health, after a second, or at once when the lava is
over its head. A splash potion reaches 2 blocks up and down, and lava doesn't break it: with no block within 3 it is thrown straight up and comes down on
its own head. Fireproof, it swims to a shore up to 40 blocks off and tries another when it gets no nearer. It counts as out only with no lava
under it. Falling into a deep lake (`deep.sh`) with two splash potions: 0 of 8 lived before, 8 of 8 since. In a shallow pool at 14 health (`lava.sh`): all with a potion live. Without one, both are deadly.

**Ghast fireballs** (`AiPlayer.batsAway`): whatever it is doing, it hits one back once it is within 3 blocks, as any player would. A shield stops the
burn but not the blast, which threw it off its bridges. A minute on a one-block bridge with a ghast about (`deep.sh`): 9 of 12 died before, none since.

**A potion of fire resistance** goes by itself (`AttackTask.worthPotion`) in sight of a blaze spawner within 24 blocks, or
at 10 health or less, one bottle at a time; the answer to an `attack` on blazes says so. It used to go at the first blaze in sight: two potions on strays
in a corridor brought one rod, one by the spawner four.
Whatever else it is doing, it goes at 10 health with a blaze after it, at 14 with two or more within 24 blocks, and when the fire alone would kill it (`AiPlayer.needsFireproof`): it
once burned to death running away with one in the pack. Told to run from two blazes at 9 health (`scorch.sh`): 9 of 18 live before, 18 of 18 since. In fire at 5 health
(`scorch2.sh burn`): 0 of 12 before, 12 of 12 since. Six different orders with three blazes about (`scorch2.sh blaze`): 11 of 12 before, 12 of 12 since.
Each update says what is working on it and for how long (`WorldUpdate.effects`), and `use_item` turns down a second one meanwhile: not told, Haiku took the empty
bottle for no protection, fled, and threw the other one 25 seconds later. It also turns one down with no spawner it has seen within 24 blocks and more than 14 health: on December 30 Haiku overruled that with `anyway` as the message offered, far from the spawner, so there is no `anyway` for it now.

**Tried and dropped: fetching rods under fire.** On December 30 six rods lay ten blocks off until they were gone, since the reflex turned on a blaze each
time the bot went for them. Fetching them first, above 12 or 16 health and with nothing near, cost 11 of 24 lives against 3 of 16 without
(`blg.sh`), for no more rods. Not tried: only while fire resistance lasts.

Whatever comes on foot is fought first: something that is after it, in sight and within 7 blocks goes before a blaze
or a ghast. In a fortress it once ran past two wither skeletons to get at a blaze, and they killed it.

Beside a drop into lava it first takes the fight to firm ground: 2 blocks from the edge is near enough to go,
5 against hoglins, ravagers and iron golems, which throw it through the air.

It picks up what each one dropped before it goes for the next, unless something is after it. That goes for reflex fights
too, for five seconds at most.

### Monsters that can't get here

Seeing a monster is no reason to drop everything: it may be in another cave, or below a ledge. `Ignored` lists those the
bot acts as if they weren't there: no hitting back, no detour, no push, no running. The update says so beside each one.

| How one gets on the list | For | Off again |
| --- | --- | --- |
| it is after the bot, but has stayed within 2 blocks for 5 s | 10 s, and again if it still does | within 3.5 blocks (creepers 6), or when it lands a blow |
| a fight came to nothing: no way there, or 8 s (25 s if ordered) without hurting it or getting nearer | 60 s, archers 20 s | the same |
| Haiku says so: `ignore_mobs` with `targets` and `seconds` | up to 10 minutes | when it lands a blow, or a creeper beside it is lit; `seconds` 0; an order to attack it |

Hitting back by reflex only walks. It doesn't dig or build its way to somebody who can't get here either. An order replaces
such a fight at once unless something is a threat at that moment; before, orders waited for it to end, and it never did.

## Tactics

`set_tactics` changes `FightTactics`, also in the middle of a fight. They survive a death.

| Tactic | Values | |
| --- | --- | --- |
| `skill` | easy, normal, hard | reactions, aim and timing |
| `stance` | press, kite, hold | push in, back off between hits, or stand its ground |
| `spacing` | blocks | the distance it tries to keep |
| `crit` | 0 to 1 | how often it tries for a jump crit |
| `strafe` | true, false | circles the target |
| `shield` | true, false | raises a shield from the off hand |
| `eat_below` | health | eats a golden apple at or below this |
| `ranged` | auto, never, always | the bow: auto keeps the last 8 arrows for creepers, witches and archers |
| `build` | true, false | pillars and bridges to reach a target |
| `retreat_below` | health | breaks off and runs at or below this; 0, never, by default |
| `defend` | true, false | hits back when attacked |

Without `set_tactics` a fight is exactly what `/player NAME fight` at the same skill always was.

## Reflexes

These interrupt a task and give it back afterwards:

- **Hits back** at what attacks it (`defend`), and at what is after it once it is dangerous from where it is, or
  within 14 blocks when it can shoot.
- **Retreats** when health falls to `retreat_below`, if that is set. Also when the fight would not end well (`outmatched`):
  it adds up what each monster after it does until it is that one's turn to be killed, less armour, and wants 5 health left at the end
  (with only its fists: to be alive). With no way out it digs. Health counts here as what will be left once the fire it is on has burnt
  out (`healthLeft`), since in the Nether nothing puts it out: at 7 health with 8 seconds to burn, running is too late.
  From blazes and ghasts, which shoot as far as they see, it doesn't run far but to the nearest spot none of them can see
  (`Goal.hidden`), and stays there until it has stopped burning and nothing has hit it for 5 seconds. With no such spot it runs as from the rest.
- **Spares bystanders** (`ActionPack.wouldScratch`): a sword at full swing also hits what stands beside its target, and one scratch on a
  zombified piglin brings the pack. When a swing would, it hits from a jump, which sweeps nothing, or waits a moment. With a calm piglin of either
  kind within 6 blocks every blow comes from a jump, on the way down: a crit.
- **Walls itself in** (`BunkerTask`) instead of running when that happens below 14 health and nothing is within reach yet: a block on each
  side of its legs and head and one on top, about ten in all. In there it eats and heals to 18, then digs out on the side away from
  them. Not in the End, nor against endermen: they are there before the walls are up. At 8 health
  against two of them, 16 of 16 bots lived by standing and fighting, 11 of 16 with walls. Against several that bite, only if they are far
  enough off for all the walls to go up, and once one of them hits it meanwhile it drops the walls and fights. Orders wait until it is out
  again, unless it is hurt with nothing to eat (`hopeless`): then it says so, and the next order takes it out. On December 30 it sat like
  that with 2 health for ten minutes in a fortress and turned every order down.
- **Takes an animal it comes past** (`ForageTask`) on a walk by day, when it carries fewer than 6 meals, or a sheep when it has no bed.
- **Lets go of a fight it can't get at.** After failing to reach something it doesn't hit back for 4 seconds, so
  that getting away, eating or an order gets its turn. A creeper within 7 blocks, or anything within 2.5, doesn't wait.
- **Eats** when food is at 14 or less, or sooner when hurt, since only a full stomach heals (at 17 or less with any
  scratch, if it has 8 food or more or is about to fight on an `attack` order, and below 17 health with 2 or more: it heals on nothing less than 18 food). Raw meat
  is kept for cooking unless it is starving; rotten flesh is for when it is hurt and has nothing else.
- **Rests** after a fight: below 10 health, on a full stomach and with nothing after it, it stands still until it is
  at 17 (`RestTask`).
- **Hits what is in reach while it retreats.**
- **Looks past endermen.** Its gaze never rests on the face of a calm one, not even when aiming a bow across the End.
- **Digs its head free** when gravel or sand comes down on it (`DigOutTask`).
- **Gets back onto the block** when a bridge it is building is broken off half way, before it does anything else.
- **Comes up for air**, digging if there is a ceiling (`BreatheTask`).
- **Gets out of lava**, and puts itself out with a water bucket (`EscapeTask`).
- **Catches itself.** Knocked off an edge with lava or nothing below, it puts a cheap block under its feet
  against whatever is beside it. It needs such a block, and something within a block to place it on.
- **Breaks its fall** (`Clutch`), when it would cost 4 health or more, or its life. At the last moment it uses the first of
  these that it carries (falling fast it puts no block under its own feet any more: that is only what it would hit): a bucket of water (not in the Nether, nor onto what soaks it up), a slime block, a boat to land
  in, a hay bale. Water and boat it takes along again.
- **Leaves harmful clouds**, such as dragon's breath (`LeaveCloudTask`). It never eats or rests in one.
  `DragonFight` does this itself, and [paths go round clouds](pathfinding.md#harmful-clouds).

- **Breaks spawners** (`SpawnerTask`) that it can see within 16 blocks, with a pickaxe in the pack: at once if silverfish come out of it, since
  those never stop, else when nothing is after it. Blaze spawners it leaves alone, for the rods.
- **Leaves a fight to code.** While a script [written as code](tools-and-scripts.md#code) is making moves, it doesn't
  hit back at what the code has asked about, retreat, rest, or eat if the code does that itself. Lava, fire, air and
  `retreat_below` still come first.

A new order doesn't cancel the breathing, fire and digging-out reflexes, nor hitting back, unless the order is to
retreat, to shelter or to attack that same creature. Haiku gives one every few seconds, and
digging out from under a ceiling takes longer than that.

## Is it fit for that?

`Risk` puts a number on how much it can take: health plus meals (at most 8), stretched by armour, by 1.3 for a shield and by up to 1.3 for a
weapon. Each kind of place has one for what it deals out: far outside at night 22, caves 22, below y=0 34, the Nether 60, the End 90. The
numbers are guesses, set by hand from the deaths so far. They are used in three ways, and none of them picks the plan:

- The update says `Fit for: ... NOT yet for: ...` and what would help, and `Running low:` for food, blocks, pickaxes, a sword and a bed.
- `mine_blocks` doesn't go looking through caves it is not fit for, `goto` and `explore` don't set out more than 48 blocks at night, and
  `enter_portal` and `loot` (of a bastion) check too. The answer says what is missing.
- For the End `enter_portal` wants a pickaxe, 64 blocks, 16 food, an axe, a bow with 32 arrows, a bed within 64 blocks of the portal, and to be
  fit for it.
- `anyway: true` overrules each of them. Scripts and `/aiplayer do` are not checked for the night.

## Shelter

`shelter` is an order (`ShelterTask`), and with a pickaxe [it mines meanwhile](tools-and-scripts.md#no-standing-around): it finds dry, solid ground within reach, digs three down, closes the hole
overhead and stays until morning, or by day until it is healed. Walled in already, it only waits.

Any whole block that stays where it is put makes the lid: rock, planks, logs, wool. With none at all it first digs up some dirt or sand. Sand
falls, so with nothing but sand it digs down to rock that holds, a niche to the side, and stacks the sand in the hole.

## What the update points out

Claude overlooks what it would have to work out from numbers, so `WorldUpdate` says some things outright:

| Line | When |
| --- | --- |
| `NO FOOD` | it carries nothing to eat and is below 18 food; health doesn't come back then |
| `UNDERGROUND`, and how high the surface is | 8 or more blocks down, in the Overworld |
| `Could craft now` | tools, armour, buckets and the like that it lacks and has the makings of |
| `STILL THERE, left where you died` | what lies there, and how long it lasts once it is near; an event says when it is gone, or when it has been there and nothing of value is left. It is in the memory file, so it outlives a restart |
| `END PORTAL` | once it has seen the frames, from anywhere but the End (`EndFrames`, in the memory file): how many have an eye, which are empty, the pearls and powder that still takes, and whether it has used a bed near by |
| `Yours, put down or used before` | crafting tables, furnaces, chests and beds it knows of, nearest first |
| `HAD NO ROOM for` | what `collect_items` left lying because the pack was full |

## Real players

They are off limits, except for a player who attacked first, or whom it made an enemy of over something said or done
([talking with players](models-and-sessions.md#talking-with-players)). Killing them settles the quarrel. `/aiplayer pvp
NAME false` leaves only the first of these, and `true` allows anybody.

## Death

It drops its things like anyone, respawns by itself, keeps its memory and tactics, and the
strategist is told what killed it and where. It comes back by the bed it last used, by day or night, for as
long as the bed stands, or else where it first appeared. If that place is under water or inside rock, or the bed
is gone, it comes back at the world's spawn.

**Its things wait for it.** Items only age near a player, so what lies more than about 130 blocks away is still
there hours later. When it carried something worth fetching, a note says what, where and in which dimension, and
the strategist is told whether there is a hurry. What fell into lava is not noted.
