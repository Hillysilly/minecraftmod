# Jarvis

[agentinstructions](../README.md) / jarvis

A Claude for everyone who wears the arc reactor, run on this machine through a small Python bridge.

## Design

```
 player types "jarvis, ..."           minecraftMod/jarvis/
 or holds B and speaks                jarvis_bridge.py  (127.0.0.1:8765)
        │                                   │
        ▼                                   ▼
   Jarvis.java ── question, status, ──▶ claude -p  (the host's own login)
                  one-time token            │
        ▲                                   │ tool calls, with the token
        │                                   ▼
   answer, private to the player       JarvisMcp.java (127.0.0.1:8766-8775/mcp)
```

- **The mod never calls Claude.** The bridge runs Claude Code headless, one session per player.
  Without the bridge, Jarvis is "offline" and the rest of the mod works as usual.
- **The mod serves the tools** over MCP and enforces who may do what. A token stands for one player
  and one question, and no tool takes a player as an argument.
- **Powers are switched on by gamerule.** `creativejarvis` adds commands and building, `jarvismax`
  adds block maps, screenshots and build analysis.

## Running it

From `minecraftMod/jarvis/`: `python jarvis_bridge.py`. It needs Python 3 and Claude Code, logged
in. Restart it after changing its prompt or its list of tools. When testing beside a live one, use
`--port` and your own `--sessions` file.

## Rules

1. A tool finds its owner from the token, never from an argument.
2. Anything a tool acts on must be checked to belong to that owner.
3. The prompt goes in on stdin, not on the command line.
4. Servers bind `127.0.0.1` by name.
5. A new tool goes in two places: `JarvisMcp`, and `ALLOWED_TOOLS` in the bridge.

## Where the code is

`jarvis/`, `client/Jarvis*`, `client/FightAssistClient`, `hub/HubJarvis` for the
[drone and orbital tools](../network-hub/jarvis-strikes.md), and the bridge.

The [AI player](../ai-player/README.md) is separate: the mod starts Claude itself there, with no
bridge and no Python.

## Pages

| Page | What is in it |
| --- | --- |
| [bridge.md](bridge.md) | The chat line, the Python script that runs Claude, the ports, the status line, and what was tested. |
| [network-security.md](network-security.md) | Why nothing typed in chat can make a Jarvis act on someone else's things. |
| [commands-and-sight.md](commands-and-sight.md) | `run_command` under `creativejarvis`, and block maps and screenshots under `jarvismax`. |
| [fight-assist.md](fight-assist.md) | Locks the player's aim on a target and swings on cooldown for a few seconds. |
| [voice.md](voice.md) | The microphone clip, how it reaches the bridge, and which recogniser turns it into text. |
| [suit-screen-and-hud.md](suit-screen-and-hud.md) | Model, fight time, voice and light settings, kept on the player's machine, and the breathing blue light. |
| [building/](building/README.md) | How Jarvis designs and places structures: one checked build call, a way to measure the result, and a guide. |
