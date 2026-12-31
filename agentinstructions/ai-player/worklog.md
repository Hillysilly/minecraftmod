# Work log

[agentinstructions](../README.md) / [ai-player](README.md) / worklog

What was done, where it stands and how to go on, newest first. Results of every run are in [testing and roadmap](testing-and-roadmap.md).

## December 28 to 31, 2026

**Where it stands.** The goal: beat vanilla from nothing in under 8 hours (5 until December 30) with at most one death, tested in four parts.

| Part | Fair tries that made it |
| --- | --- |
| 1, first night | 2 of 2 |
| 2, to the Nether | 1 of 1, 8:30 over its hour |
| 3, 7 blaze rods and 14 pearls home | 1 of 11: with 6 rods and 12 pearls, enough for 12 eyes |
| 4, dragon dead | 1 of 2, in 88 minutes without a death |

Part 3 is the one that fails. With two potions of fire resistance *given*, Claude now gets 7 rods: in 5:12 from inside a fortress and in 7:57 from outside one, both new to it, no deaths.
Not yet shown in one go: bartering for the potions, the rods, the pearls and the way home.

**Built**

- *Senses:* the lie of the land in every direction (`View`), sounds (`Noises`), things left lying (`Drops`), ground seen so far (`Explored`), which parts of a fortress it has looked into (`Halls`), and how long an order has been running (`Clock`).
- *Experience:* `experience.md` is what earlier games taught it, under 500 words; `Experience` counts how the hard fights went, from one game to the next.
- *Prompts* cut down: they direct, and leave the planning to Sonnet.
- *Bartering:* trades with all piglins about (`BarterTask`), from the edge of a pit it digs for them (`PiglinPit`), with gold it mines itself.
- *Blazes:* fights from cover (`Cover`). A potion against fire goes by itself when it would burn to death or is badly hurt, and else is kept for the spawner.
- *Moving:* swims and comes up for air (`Swimmer`), goes back the way it came when stuck far above or below its goal (`Trail`), bridges with wood when out of rock.

**Last day's fixes, and how far they are tested**

| Fix | Tested |
| --- | --- |
| Potion refused far from the spawner; Haiku can't overrule it | refusal in game; without `anyway` only compiled |
| `goto` asks for a height in the Nether and goes back along its trail | backed off the roof by itself in 2 of 3 tries; none was seen to arrive before the time was up |
| Trail kept over a restart | yes |
| A saved script sent with an empty list of steps still runs | only compiled |
| Bridges of wood when out of rock | yes, on the ledge where it had been stuck |

**Next**

1. A fair try at part 3 in a new world: no gifts, 200 minutes, about $8 to $12 at API prices. Not started; it waits for a yes.
2. Then a whole game from nothing in a new world.
3. Open: Haiku breaks off or overrules Sonnet's plan; `goto` can end on a bridge right above its goal; it sets out short of blocks, food and spare pickaxes; before the stronghold it should pack arrows, food and a boat;
   a fight cut short by the end of a run is missing from the experience file.

**Rules for the tests**

- Two potions are enough; that is settled.
- Fortress tests start in or near a fortress with fire resistance, a different one each time, never beside the spawner.
- What the body does wrong is fixed in code; a bad decision gets better information, not a script that decides.
- Never build in `minecraftMod/` while a game runs from it: that crashes the game. Build in a copy.

**On another computer.** Git carries the mod and these notes. Not in it: the saved worlds, the test scripts named here (`fortw.sh` and so on) and `run-vanilla/`, with the experience file `run-vanilla/aiplayer-experience.jsonl`.
Without that file the AI player starts counting afresh. It needs Claude Code installed and logged in there.
