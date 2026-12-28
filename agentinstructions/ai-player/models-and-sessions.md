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
- ores and other useful blocks near by, and structures;
- further off, up to 128 blocks: ores, chests, portals and the like that have been in view (from up to 80 blocks), with coordinates;
- what is cooking, and where.

**It sees nothing through walls** (`Sight`). An ore, a chest or any other block is known once a line from its eyes has
reached one of its sides, and is remembered from then on (until the server restarts). The same goes for structures, from
the first bit in view, and for items lying further than 8 blocks away. In `view_blocks` the rest says `unseen`. The
pathfinder is the exception: it knows the ground it searches, but never tells.

## Sessions

Each role is one `claude` process that stays open: JSON lines in on stdin, JSON lines out on stdout
(`ClaudeSession`). That keeps an operator turn near a second, since nothing has to start up. A
session is renewed after some turns so the conversation stays small. Nothing is lost, because the
memory is in the mod.

`/aiplayer remove`, the server stopping, and `think false` all end the processes.

## Reading along

`TalkLog` writes what the two say as it happens, one file a day for each AI player:
`aiplayer-logs/NAME_DATE.md` in the game folder (`minecraftMod/run/`, or `minecraftMod/run-vanilla/` with `-Pvanilla`).
Git ignores both. `/aiplayer status NAME` ends with the path. In it are:

- what the strategist thinks: a summary, asked for with `--thinking-display summarized`, since Claude Code leaves
  thinking blank otherwise. An older Claude Code that does not know the option will not start; update it;
- the plan and goals it gives the operator, and what the operator asks it;
- every tool the two use, and why if it was refused;
- what else they say, except a plain "ok"; tasks finished and failed, messages, missions and deaths.

**In chat:** `/aiplayer chat NAME true` also shows everyone the instructions as they are given: the strategist's plans,
goals and scripts in gold, the operator's orders and questions in blue. Long ones are cut at 300 characters, with the
whole text in the tooltip. Thoughts, looking things up and notes are only in the file. It is off after a restart.

The operator is not asked for its thinking, to keep its turns quick.

## Talking with players

`goal` and `tell` are orders. Plain chat is not: there it is one player among others, and may agree, bargain, refuse, hold
a grudge or attack. Its owner (whoever last used `goal` or `tell`) is marked as such, but can be refused too.

- **It hears all chat** (`Conversation`). Each line is marked "to you" (its name is in it), "probably to you" (they were
  just talking, they stand within 16 blocks, or there is nobody else on) or "overheard". The first two wake the operator
  at once, which answers with `say`, mostly within two seconds. What is said to Jarvis never gets there.
- **It uses what it hears:** a place goes into the notes, good advice is followed, and what should change the plan goes to
  the strategist, which sees the chat too.
- **It has opinions.** `feel_about` keeps friend, neutral, wary or enemy with the reason, saved in `AiMemory`. An enemy it
  may attack, but only if somebody has said or done something in the last ten minutes. Making up ends the fight, and so
  does killing them.
- **With no goal, or all of them done,** it still answers, and does small things it agrees to. `think NAME false` makes it
  deaf. If its owner gave it a goal and it isn't thinking, it makes no new plans.

How it behaves is in `operator.md`, under "Other players".

## Security

- Claude gets no built-in tools (`--tools ""`), only this server's (`--strict-mcp-config`).
- `McpServer` listens on 127.0.0.1 only, on the first free port from 8790 to 8799.
- Each session has its own random token, which decides the player and the role. No tool takes a
  player's own name as an argument, so one AI player cannot give orders to another.
- Any request with an `Origin` header is refused, which keeps browser pages out.
- The token is in a file under `aiplayer-sessions/` in the server's directory. It is deleted when
  the session closes.
- Chat messages reach the model, in quotes and marked as talk rather than orders. Its tools can only do what a player without commands could.
