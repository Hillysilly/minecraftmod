# Fake players

[agentinstructions](../README.md) / fake-players

Server-side players without a client: Carpet's `/player` rewritten for this version, and a brain that fights.

## Design

```
FightBrain  (decides)  ──▶  ActionPack  (presses keys)  ──▶  FakePlayer  (a ServerPlayer)
                                                                   │
                                              the server's own packet handlers
```

- **`FakePlayer` is a real `ServerPlayer`** with a connection that goes nowhere (`FakeConnection`).
  It does itself the three things a client would: it moves, confirms teleports and takes knockback.
- **`ActionPack` is its keyboard and mouse.** Every click goes through the same handlers a real
  client's would, so reach, cooldown, crits, shields and sprint hits follow the real rules.
- **`FightBrain` only presses those keys.** It cannot do anything a player could not.
  `FightTactics` holds the choices (stance, spacing, crits, when to eat) apart from the skill
  (reactions, aim, timing), and they can be changed in the middle of a fight.

Three things use this body:

| Who | Decides with | Page |
| --- | --- | --- |
| `/player NAME` | commands, or the PvP brain | [the command](player-command.md) |
| The ring-3 assassin (`assassin/`) | the PvP brain | not written up yet; see its class comments |
| The AI player | Claude, tasks and the PvP brain | [AI player](../ai-player/README.md) |

## Rules

- Act through `ActionPack` or a server packet handler, never by changing the world directly.
- The brain ticks before the `ActionPack`.
- Fake players must be removed a tick late, or a server shutdown skips every other one.

## Pages

| Page | What is in it |
| --- | --- |
| [player-command.md](player-command.md) | Every subcommand, how a fake player stands in for a real client, and what was tested. |
| [pvp-brain.md](pvp-brain.md) | `/player NAME fight`: aim, spacing, hits, crits, shield, eating and weapon choice, at three difficulties. |
