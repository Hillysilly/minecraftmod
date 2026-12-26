# The bridge

[agentinstructions](../README.md) / [jarvis](README.md) / bridge

The chat line, the Python script that runs Claude, the ports, the status line, and what was tested.

## From chat to Claude

Added 2026-10-03. A player wearing the nanotech suit's arc reactor (see [the nanotech suit](../armour/nanotech/README.md)),
with the suit deployed or stowed, can type `jarvis, ...` in chat and their own
Jarvis answers. The mod does not call Claude itself. `jarvis/Jarvis.java`
posts the line to `minecraftMod/jarvis/jarvis_bridge.py` on
`127.0.0.1:8765`, and that dependency-free Python script runs `claude -p`
headless. Going through Claude Code means the host's own login is used and
no API key is needed. It also means Jarvis only exists where the bridge runs:
elsewhere the connection is refused at once and the player sees "Jarvis is
offline". Without the reactor, "jarvis" is an ordinary chat word.

## One Jarvis per player

The conversation is private. The line addressed
to Jarvis is cancelled out of public chat and echoed to its speaker, and the
answer goes to them alone. The bridge keeps a Claude session per player UUID
in `jarvis_sessions.json`, resumed message to message and across restarts
(`--fresh` forgets them all). A player has one question in flight at a time,
because two `--resume` runs on one session would fork it. Different players
run at once. The request is asynchronous and the reply handed back to the
server thread, since a reply takes seconds.

## Ports

The MCP server takes the first free port from 8766 to 8775 and
sends its URL with each question. Two worlds on one machine (found when a
running client held 8766 and a test server could not bind) then each get
their own, and tokens never cross between them.

## Three things found while testing

Three things found while testing, each worth keeping:

- **The prompt goes in on stdin, not argv.** As an argument, chat text
  starting with `--` would be parsed as one of `claude`'s own flags, `--tools
  default` included. Tested: `--tools default what did you do to my suit?`
  arrives as text.
- **`InetAddress.getLoopbackAddress()` bound `::1`.** The game JVM runs with
  `-Djava.net.preferIPv6Addresses=system`, so the server listened where the
  bridge's `127.0.0.1` URL never arrives. It binds `127.0.0.1` by name now.
- **A Jarvis whose tools fail to connect misbehaves.** Claude still knows the
  tools exist. Haiku claimed it had deployed the suit, Sonnet wrote fake tool
  calls out as text, and Opus deliberated past the 140 s timeout. The bridge
  now sends `initialize` with the token first, and if the mod does not accept
  it, runs Claude without tools and tells it the link is down.

## Status with every message (2026-10-04)

**Status with every message** (2026-10-04). `jarvis/JarvisStatus` sends the
player's state with each question, typed or spoken. It covers health (and
absorption), food, armour points, level, the hotbar by slot (selected slot
marked), worn armour, the offhand, and the rest of the backpack totalled by
item, with durability %, enchanted status and custom names. The bridge puts
it in front of the message as a `[Status: ...]` line, and the system prompt
tells Jarvis to use it and not recite it. Tested through the bridge's real
HTTP path with a made-up status: asked about a warden at 6/20 health, Jarvis
said to eat the bread and golden apples first; asked "how many iron ingots",
he said twelve. It stays in the conversation, so each message costs a few
hundred more tokens.

The bridge now takes `--sessions <file>`. A test bridge started with
`--fresh` on the same folder deleted the user's live `jarvis_sessions.json`
(earlier test cleanups had too). It was rebuilt from Claude Code's saved
transcript and the world's player UUID, and tests now use their own file.

## Verified and not

**Verified:** the bridge resumes per-player sessions. Against the real mod
server, no token, a forged token and a browser `Origin` all get 403, and GET
gets 405. Through the bridge, with a stand-in MCP server that mirrors
`JarvisMcp`'s replies: a valid token makes Claude call `set_suit` with the
right argument, while a forged token gets a Jarvis that says the link is
down and that another player's suit answers to their own Jarvis. A forged
token against the real mod server gets the same. Replies take 5-9 s on the
default model. With a *valid* token, minted by a throwaway env-var hook
that has since been removed: `initialize` and the notification answer
correctly, `tools/list` gains `run_command` the moment the console sets
`/gamerule creativejarvis true`, and Claude, through the real bridge,
picked `run_command` for "make it daytime" and reported the server's actual
answer ("no longer online", since the token's owner was made up).
`/gamerule creativejarvis` and `/gamerule jarvismax` work as typed from the
console, and the server boots with the new channel and no errors. **Not
verified:** any tool acting on a real player (the suit turning, a command
running and its output captured, a block map of a real world, and above all
the screenshot: the camera swap, whether 10 ticks is enough for the chunk
sections to draw, the readback and the parts arriving), the private chat
echo, and the HUD light's look.
