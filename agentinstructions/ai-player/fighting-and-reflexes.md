# Fighting and reflexes

[agentinstructions](../README.md) / [ai-player](README.md) / fighting-and-reflexes

Attack lists, the tactics Claude can change in a fight, and what the body does without being told.

## Design

`AttackTask` picks the next target from the list and walks there with the pathfinder. Close up, the
[PvP brain](../fake-players/pvp-brain.md) takes over. Claude does not aim or time anything. It chooses
**whom** to fight and **how**.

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
| `build` | true, false | pillars and bridges to reach a target |
| `retreat_below` | health | breaks off and runs at or below this |
| `defend` | true, false | hits back when attacked |

Without `set_tactics` a fight is exactly what `/player NAME fight` at the same skill always was.

## Reflexes

These interrupt a task and give it back afterwards:

- **Hits back** at what attacks it (`defend`).
- **Retreats** when health falls to `retreat_below`.
- **Eats** when food is at 14 or less and it has something to eat.

## Real players

They are off limits. An attack on one is refused unless `/aiplayer pvp NAME true` is set or that
player attacked first.

## Death

It drops its things like anyone, respawns by itself, keeps its memory and tactics, and the
strategist is told what killed it and where.
