# Testing and roadmap

[agentinstructions](../README.md) / [ai-player](README.md) / testing-and-roadmap

What was tried and how it went, what nobody has tried, and what an AI player cannot do yet.

## Tested (December 2026)

On a dedicated server without a real player, in a copy of the project:

- **Paths:** flat ground, round and through a wall, bridging a five-wide lava trench, pillaring 8 up,
  coming down, swimming, 125 blocks across country, and digging from y 64 down to y -19.
- **Mining:** tunnel, box beside lava (it left the 9 blocks that touched it), stairs, strip mine,
  exposed ore. Sealed ore is correctly not found.
- **Fighting:** attack lists by day and night, armour and shield put on, hitting back, retreating,
  eating, dying and coming back.
- **Scripts:** loops, arguments, `or_continue`.
- **Without Claude installed:** three tries, then a red message in chat.
- **`/player NAME fight`** still works as before.

With the real models:

| Mission | Result |
| --- | --- |
| 12 logs and 20 cobblestone, come back, say "done" | done in 2 min 40 s; the plan took 8 s, an operator turn 0.7 to 3 s; $0.07 for Sonnet and $0.03 for Haiku at API list prices |
| Clear the hostiles, then dig and light a gallery | done; Sonnet wrote a script and Haiku ran it |
| Guard a spot, 160 operator turns | about $0.05; sessions were renewed without trouble |

## Not tested

- In a real client or a single-player world: how it looks, its skin, whether it moves smoothly.
- Mentioning it by name in chat, and pausing while no real player is online.
- Fighting a real player, and `follow`.
- What happens when your Claude plan runs out of usage.
- The Nether, the End and the Deep Sea.

## Bugs found while testing

- **It walked and mined into lava.** Paths, mining, item pickup and digging now all keep off blocks
  that touch lava.
- **Haiku used `wait` to "let the task run",** which replaced the task. `wait` is now only a step in
  scripts.
- **Both models answered the same message.** The strategist is now told that the operator does the
  talking.
- **Tactics were lost on a respawn.** They are carried over now.

## Roadmap

1. **Crafting and smelting,** then chests. Without them it cannot get past the tools it is given.
2. **Doors, ladders, beds, diving and boats** in the pathfinder.
3. **Getting out of fire and lava** as a reflex.
4. **A spawn egg.** It needs a texture and a name from the generator; spawning is by command for now.
5. **Coming back after a restart** by itself.
6. **Several AI players sharing one plan.**
