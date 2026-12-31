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

## The prompts, and where Sonnet thinks

`strategist.md` and `operator.md` direct an agent, they don't walk it through the game: who it is, how the two halves and the body work together, what
lasts, and how to judge. Together they are about 850 words (6,700 before December 29, most of them a tip added after some death). **Keep them that way.**
Both models know Minecraft. What they can't know belongs where it matters: in a tool's description, in the report of an order that failed, or in the update
(`Fit for`, `Running low`, what `enter_portal` finds missing). The one piece of strategy in there is the user's: barter for fire resistance before the blazes.

Its description asks for a planning page, never for what the model thinks: told to "think there", Sonnet had every message turned down on
December 30 as a request for its reasoning.

The strategist has a **scratchpad** (`write_scratchpad`, 6,000 characters, in `AiMemory`): where it stands, options, risks, what went wrong. Only it sees
that, and gets it back when its session is renewed; the operator gets the plan that comes out of it.

## What it learned before

`experience.md` is one page about this bot, not about Minecraft: what it does well, what it does badly, how its operator goes wrong, its best times. The
strategist gets it at the start of each session. **At most 500 words** (497 now), every line backed by [test results](testing-and-roadmap.md). After a run,
rewrite it rather than add to it. `/aiplayer record NAME` shows it, with the numbers below.

## The track record

`Experience` writes down every bout with blazes, endermen or the dragon: seconds, rods or pearls, health lost, how much of it under fire resistance, and
whether it died. The strategist gets the sum of it as **YOUR RECORD**, with the number of fire resistance potions to bring for seven rods, by its own pace
but never more than two: slow fights without a potion once pushed that number to 4, "8 to be sure".

- It is one line of JSON a bout in `aiplayer-experience.jsonl` in the game folder, outside the world, so it carries over from one game to the next. The
  environment variable `AIPLAYER_EXPERIENCE` names another file, for test copies that should share one.
- Bots without Claude leave no line, unless `AIPLAYER_PRACTICE` is set; those count as practice and are told apart.
- The first four lines were read off the log of the stage 3 tries of December 29. Health lost is -1 there: unknown.

## The world update

Each turn starts with a fresh text update (`WorldUpdate`), not a difference from the last one:

- position, health, food, time, dimension, and what it is doing now;
- what happened since the last update: tasks finished or failed and why, damage, messages;
- goals, plan, notes and script names;
- inventory and equipment;
- the lie of the land (`View`): for each of eight directions how far it is open, whether the ground rises or falls away, lava and water; and the ceiling;
- nearby mobs and players with an id (`#123`), distance and direction: up to 32 blocks one by one, from there to 64 by kind, with the nearest;
- arrows and fireballs in the air, whose they are, and whether the nearest is coming at it;
- what it has just heard from things it can't see (`Noises`): the sound packets the game sends to a player standing there, for 10 seconds, with
  the direction and no more than "near" or "far off";
- what is worth having and has been seen lying about (`Drops`), up to 32 blocks away, remembered with its place until it sees that it is gone or
  five minutes are over;
- ores and other useful blocks near by, and structures;
- further off, up to 128 blocks: ores, chests, portals and the like that have been in view (from up to 80 blocks), with coordinates;
- what is cooking, and where.

Neither model can feel time go by. Haiku has reported "many minutes" again and again for what took one: in the ninth try it had the pearl hunt called
off 65 seconds after the last pearl. So every update has a line **By the clock** (`Clock`): how long the order has run, and how long ago it last got
gear, valuables or food. A question to Sonnet comes with the advice to go by that.

The place where the lines of two ender eyes cross (`EyeBearings`) is in every update too, as **Stronghold**, with how far it is from here. Told only once, after
the throw, it got lost: Haiku took an eye that came down after its usual 12 blocks for one that dropped on the spot, and Sonnet
took that spot for the place. (It was lucky: the tunnel there came out by the portal room. The lines cross at the corner where the stronghold begins, and
the portal room can be dozens of blocks from it.)

After an `explore` that failed, both models get a **picture** with their next update: a map from above of all the ground seen so far (`Explored`), drawn
by the mod, 448 blocks across. It is kept until the server restarts.

**It sees nothing through walls** (`Sight`). An ore, a chest or any other block is known once a line from its eyes has
reached one of its sides, and is remembered from then on (until the server restarts). The same goes for structures, from
the first bit in view, wherever the structure starts (160 blocks, 112 in the Nether for its fog), and for items lying further than 8 blocks away. In `view_blocks` the rest says `unseen`. The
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
- **It holds a grudge.** Whoever hit or killed it is fair game for ten minutes, also after it has died and come back. How
  often each player attacked and killed it is kept with its opinion and shown to both models.
- **Fighting back is the operator's call.** The strategist is told not to plan it away. In a game on 2026-12-29 its plan
  said "No PVP", and the AI player walked off from somebody who had killed it.
- **With no goal, or all of them done,** it still answers, and does small things it agrees to. `think NAME false` makes it
  deaf. If its owner gave it a goal and it isn't thinking, it makes no new plans.

How it behaves is in the last part of `operator.md`.

## What is kept where

| kept | for | where |
|---|---|---|
| goals, plan, scratchpad, notes, saved scripts, opinions of players, bed, places, what it left behind | one AI player in one world | `aiplayer/NAME.json` in the world's folder |
| its record: fights with blazes, endermen and the dragon | all AI players, all worlds of this installation | `aiplayer-experience.jsonl` in the game folder |
| what it does well and badly | everybody | `experience.md`, in the mod |
| talk logs and lessons, which no AI player reads | people | `aiplayer-logs/`, `aiplayer-lessons/` in the game folder |

## Security

- Claude gets no built-in tools (`--tools ""`), only this server's (`--strict-mcp-config`).
- `McpServer` listens on 127.0.0.1 only, on the first free port from 8790 to 8799.
- Each session has its own random token, which decides the player and the role. No tool takes a
  player's own name as an argument, so one AI player cannot give orders to another.
- Any request with an `Origin` header is refused, which keeps browser pages out.
- The token is in a file under `aiplayer-sessions/` in the server's directory. It is deleted when
  the session closes.
- Chat messages reach the model, in quotes and marked as talk rather than orders. Its tools can only do what a player without commands could.
