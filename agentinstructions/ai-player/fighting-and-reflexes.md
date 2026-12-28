# Fighting and reflexes

[agentinstructions](../README.md) / [ai-player](README.md) / fighting-and-reflexes

Attack lists, the tactics Claude can change in a fight, and what the body does without being told.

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

**Three fights the brain can't do** have their own code, picked by target:

| Class | Against | How |
| --- | --- | --- |
| `DragonFight` | the Ender Dragon | arrows while it flies, sword to the head while it perches, out of its breath, and down from any pillar first |
| `FlyerFight` | blazes, ghasts | shield up while a shot is coming or about to, arrows in between, sword for whichever is in reach |

| `EndermanFight` | endermen | from a pillar four blocks high, where they can't reach it: it looks one in the eye to call it over, then hits its body from above |

The pillar only goes up while every angry enderman is at least 18 blocks off, and only when nothing else is after
it. If one arrives before it is up, it fights with sword and shield instead, and may climb again once that one has
teleported off. Three blocks high is not enough: hit, an enderman hops.

A blaze burns for 60 ticks before the first of its three shots, so the shield only goes up for the last dozen.
Holding it up all the time it burned, it never got to move with several blazes about.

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
- **Retreats** when health falls to `retreat_below`, if that is set. Also when it would be dead before what is after
  it (`outmatched`): with nothing but its fists, or with 8 health or less. With no way out it digs.
- **Lets go of a fight it can't get at.** After failing to reach something it doesn't hit back for 4 seconds, so
  that getting away, eating or an order gets its turn.
- **Eats** when food is at 14 or less, or sooner when hurt, since only a full stomach heals (at 17 or less with any
  scratch, if it has 8 food or more). Raw meat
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
- **Leaves harmful clouds**, such as dragon's breath (`LeaveCloudTask`). It never eats or rests in one.

- **Leaves a fight to code.** While a script [written as code](tools-and-scripts.md#code) is making moves, it doesn't
  hit back at what the code has asked about, retreat, rest, or eat if the code does that itself. Lava, fire, air and
  `retreat_below` still come first.

A new order doesn't cancel the breathing, fire and digging-out reflexes, nor hitting back, unless the order is to
retreat, to shelter or to attack that same creature. Haiku gives one every few seconds, and
digging out from under a ceiling takes longer than that.

## Shelter

`shelter` is an order (`ShelterTask`), and with a pickaxe [it mines meanwhile](tools-and-scripts.md#no-standing-around): it finds dry, solid ground within reach, digs three down, closes the hole
overhead and stays until morning, or by day until it is healed. Walled in already, it only waits.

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
