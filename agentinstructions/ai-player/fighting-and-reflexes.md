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

**Two fights the brain can't do** have their own code, picked by target:

| Class | Against | How |
| --- | --- | --- |
| `DragonFight` | the Ender Dragon | arrows while it flies, sword to the head while it perches, out of its breath, and down from any pillar first |
| `FlyerFight` | blazes, ghasts | shield up while a blaze burns or a shot is coming, arrows in between, sword up close |

After an ordered fight it picks up what was dropped.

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
- **Retreats** when health falls to `retreat_below`, if that is set.
- **Eats** when food is at 14 or less, or sooner when hurt, since only a full stomach heals. Raw meat
  is kept for cooking unless it is starving.
- **Comes up for air**, digging if there is a ceiling (`BreatheTask`).
- **Gets out of lava**, and puts itself out with a water bucket (`EscapeTask`).
- **Catches itself.** Knocked off an edge with lava or nothing below, it puts a cheap block under its feet
  against whatever is beside it. It needs such a block, and something within a block to place it on.
- **Leaves harmful clouds**, such as dragon's breath (`LeaveCloudTask`).

The breathing and fire reflexes can't be cancelled by a new order. Haiku gives one every few seconds, and
digging out from under a ceiling takes longer than that.

## Real players

They are off limits. An attack on one is refused unless `/aiplayer pvp NAME true` is set or that
player attacked first.

## Death

It drops its things like anyone, respawns by itself, keeps its memory and tactics, and the
strategist is told what killed it and where. It comes back where it last slept, or else where it first
appeared. If that place is under water or inside rock, it comes back at the world's spawn.
