# AI player

[agentinstructions](../README.md) / ai-player

A new character, played by Claude: Sonnet plans, Haiku gives orders every few seconds, the mod does the moving.

## The problem it solves

A model answers in seconds, and a player has to act twenty times a second. So Claude never sends
movement. It gives **orders** ("go there", "mine these", "fight those"), and Java carries them out.

## Design

```
 strategist (Sonnet)     goals, plan, scripts, notes        when something big changes, or every 120 s
        │  AiMemory (saved with the world)
        ▼
 operator (Haiku)        one or a few orders                about every 5 s
        │  tool calls over MCP
        ▼
 tasks (Java)            goto, mine, attack, script ...     every tick
        │
        ▼
 pathfinder, FightBrain ──▶ ActionPack ──▶ FakePlayer       every tick
```

| Layer | Decides | Speed |
| --- | --- | --- |
| Strategist | what to achieve, and in what order | seconds, rarely |
| Operator | which order comes next | 1 to 3 s, every 5 s |
| Tasks | how to carry an order out | every tick |
| Reflexes | hit back, retreat, eat, come up for air, get out of lava, fire and dragon breath | every tick, without Claude |

- **What it knows is in the mod, not in Claude.** Mission, goals, plan, notes and scripts are in
  `AiMemory`. Both models see the same memory, and a session can be thrown away at any time.
- **It is not the assassin.** Both are [fake players](../fake-players/README.md), but the assassin is
  run by the fight brain alone and is spawned by the rings. An AI player is spawned by command.
- **No bridge and no Python.** The mod starts Claude Code itself, with your login.

## Using it

You need Claude Code installed and logged in on the machine that runs the world, and permission
level 2 (cheats on).

```
/aiplayer spawn Scout
/aiplayer goal Scout get 20 cobblestone and 12 logs, then come back here
```

| Command | Does |
| --- | --- |
| `/aiplayer` | lists the AI players |
| `/aiplayer spawn NAME` | brings one in beside you, with its old inventory and memory if it has any |
| `/aiplayer goal NAME TEXT` | gives it a mission and starts it thinking |
| `/aiplayer tell NAME TEXT` | says something to it without changing the mission; it does as told |
| plain chat | talks with it: it answers, and [makes up its own mind](models-and-sessions.md#talking-with-players) |
| `/aiplayer status NAME` | its goals, plan, current task, what Claude has cost, and where its log is |
| `/aiplayer think NAME true\|false` | starts or stops Claude; the body stays |
| `/aiplayer pvp NAME provoked\|true\|false` | which real players it may attack: those who hit it and those it fell out with in chat (`provoked`, the default), anybody, or only those who hit it |
| `/aiplayer human NAME true\|false` | moves like a person (on by default) or exactly |
| `/aiplayer chat NAME true\|false` | shows in chat what the two models tell each other and order (off by default) |
| `/aiplayer lesson [NAME] TEXT` | writes down what you think of how it plays, with everything that was going on: [lessons](lessons.md) |
| `/aiplayer do NAME JSON` | gives it one order yourself, without Claude |
| `/aiplayer stop NAME` | drops its current task and the queue |
| `/aiplayer remove NAME` | takes it out of the world; it is saved |

After a server restart it does not come back by itself: `spawn` it again, then `think NAME true`.

## Settings

In the mod's common config:

| Key | Default | |
| --- | --- | --- |
| `aiStrategistModel` | `sonnet` | model for the plan |
| `aiOperatorModel` | `haiku` | model for the orders |
| `aiUpdateSeconds` | 5 | seconds between world updates |
| `aiStrategistSeconds` | 120 | longest time between two looks at the plan |
| `aiNeedsPlayer` | true | stop thinking while no real player is online |
| `aiClaudePath` | empty | where `claude` is, if it is not on the PATH or in `~/.local/bin` |

**It uses your Claude plan while it thinks.** At API list prices, a three-minute errand came to
about $0.10. It rests when every goal is done, and stops after three failures in a row.

## Rules

1. Claude never moves the body. Anything that must happen within a second is Java.
2. State belongs in `AiMemory`, never only in a conversation.
3. Everything the body does goes through `ActionPack` or a server packet handler.
4. A new order goes in `Steps` and `AiTools`: then it works as a tool, in scripts and in `do`.
5. Never mine a block that touches lava. Real players are off limits unless `pvp` is on or they
   attacked first, or it made an enemy of them over [what they said](models-and-sessions.md#talking-with-players).
6. It knows only what it has seen. Look blocks and structures up through `Sight`, never straight from the world.

## Where the code is

| Package | Holds |
| --- | --- |
| `aiplayer/` | the body (`AiPlayer`), the mind (`AiAgent`, `AiMemory`), tools, world update, commands |
| `aiplayer/claude/` | the Claude process and the MCP server |
| `aiplayer/path/` | the pathfinder |
| `aiplayer/task/` | orders, mining patterns, attack lists, scripts |
| `src/main/resources/hillysilly_aiplayer/` | the two system prompts, `strategist.md` and `operator.md`, the ready-made scripts, and `code.md`, the guide to scripts written as code |

## Pages

| Page | What is in it |
| --- | --- |
| [fighting-and-reflexes.md](fighting-and-reflexes.md) | Attack lists, the tactics Claude can change in a fight, and what the body does without being told. |
| [lessons.md](lessons.md) | How your remarks while playing, and its deaths, are written down for whoever improves the code. |
| [models-and-sessions.md](models-and-sessions.md) | When each model is asked, what it is sent, and how the mod runs and secures Claude. |
| [pathfinding.md](pathfinding.md) | A small Baritone: A* over a player's moves, with digging and bridging weighed against walking. |
| [testing-and-roadmap.md](testing-and-roadmap.md) | What was tried and how it went, what nobody has tried, and what an AI player cannot do yet. |
| [worklog.md](worklog.md) | What was done when, where it stands, and how to go on from another computer. |
| [tools-and-scripts.md](tools-and-scripts.md) | Every tool each model has, the mining patterns, and how Claude automates a job with a script, as steps or as code with `while` and `if`. |
| [vanilla-world.md](vanilla-world.md) | `-Pvanilla`: the ordinary game with only the AI players in it, to see how they do there. |
