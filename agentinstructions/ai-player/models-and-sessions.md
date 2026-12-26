# Models and sessions

[agentinstructions](../README.md) / [ai-player](README.md) / models-and-sessions

When each model is asked, what it is sent, and how the mod runs and secures Claude.

## Who is asked when

| | Strategist | Operator |
| --- | --- | --- |
| Model, effort | Sonnet, medium | Haiku, low |
| Asked on | a new mission, `ask_strategist`, a death, a goal marked, or every 120 s | every 5 s, or 1 s after something happened |
| Not asked | within 10 s of the last time | while it is still answering, or before there is a plan |
| Given up on after | 240 s | 60 s |
| Session renewed after | 20 turns | 60 turns |

When every goal is done, neither is asked again until something happens: a message, a new mission,
an attack. Three failures in a row (Claude missing, not logged in, out of usage) stop it thinking,
and it says so in red in the chat. `think NAME true` tries again.

## The world update

Each turn starts with a fresh text update (`WorldUpdate`), not a difference from the last one:

- position, health, food, time, dimension, and what it is doing now;
- what happened since the last update: tasks finished or failed and why, damage, messages;
- goals, plan, notes and script names;
- inventory and equipment;
- nearby mobs and players with an id (`#123`), distance and direction;
- exposed ores and other useful blocks, and structures.

It sees no hidden ore. Only blocks with a side showing are reported or searched for.

## Sessions

Each role is one `claude` process that stays open: JSON lines in on stdin, JSON lines out on stdout
(`ClaudeSession`). That keeps an operator turn near a second, since nothing has to start up. A
session is renewed after some turns so the conversation stays small. Nothing is lost, because the
memory is in the mod.

`/aiplayer remove`, the server stopping, and `think false` all end the processes.

## Security

- Claude gets no built-in tools (`--tools ""`), only this server's (`--strict-mcp-config`).
- `McpServer` listens on 127.0.0.1 only, on the first free port from 8790 to 8799.
- Each session has its own random token, which decides the player and the role. No tool takes a
  player's own name as an argument, so one AI player cannot give orders to another.
- Any request with an `Origin` header is refused, which keeps browser pages out.
- The token is in a file under `aiplayer-sessions/` in the server's directory. It is deleted when
  the session closes.
- Chat messages reach the model. Its tools can only do what a player without commands could.
