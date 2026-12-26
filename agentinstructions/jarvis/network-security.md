# The network, and how it is enforced

[agentinstructions](../README.md) / [jarvis](README.md) / network-security

Why nothing typed in chat can make a Jarvis act on someone else's things.

**The network, and how it is enforced.** What a Jarvis can act on is its
owner's *network*. Today that is the owner's own suit, through two MCP tools:
`get_suit`, and `set_suit {deployed}`, which deploys or stows it. The mod
serves them itself (`jarvis/JarvisMcp`, the JDK's `HttpServer` on
`127.0.0.1:8766/mcp`), and the boundary is enforced in the mod, not asked of
Claude:

- Each question opens a session in `JarvisNetwork`: 32 random bytes bound to
  the asker's UUID. The token travels to the bridge, which puts it in that
  one Claude run's MCP config as `Authorization: Bearer ...`.
- The MCP server resolves the owner from the token alone. No tool takes a
  player argument, so nothing typed in chat (and chat *is* the prompt) can
  point a Jarvis at someone else's suit.
- The token closes when the answer returns, and has no time limit of its own
  (2026-10-03, at the user's request: Jarvis had a 150 s reply limit, the
  bridge a 140 s run limit, tokens 180 s and tool calls 30 s; all are gone).
  The only waits left are the 2-3 s connection checks that report an offline
  bridge or mod, and the screenshot's guard against a frame the graphics
  driver never returns. A shot whose player logs out fails at once instead
  of being waited on for ever. With no token, a
  dead one or a forged one the request gets 403. 403 rather than 401, because
  a 401 sends MCP clients looking for OAuth. Any request with an `Origin`
  header is refused too, which stops a browser page reaching the loopback
  port.
- Claude gets no built-in tools (`--tools ""`), only these
  (`--allowedTools mcp__minecraft__get_suit,mcp__minecraft__set_suit`,
  `--strict-mcp-config`).
- Anything added to a network later must be looked up from the owner the
  token gives, and must check it belongs to them.
