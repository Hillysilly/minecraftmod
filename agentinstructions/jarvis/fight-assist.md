# Fight assist

[agentinstructions](../README.md) / [jarvis](README.md) / fight-assist

Locks the player's aim on a target and swings on cooldown for a few seconds.

**Fight assist.** The `fightassist` tool is always offered, with no gamerule.
The server (`jarvis/JarvisCombat`) picks one target within 24 blocks and in
line of sight. Other players come first (not creative, not spectators, not
teammates); failing that, the nearest `Enemy` or any mob whose target is the
owner. Jarvis then says `Locked on: <name>.` and the target's entity id goes
to the owner's client on the `hillysillymod:jarvis_fight` channel. For 100
ticks (5 s) `client/FightAssistClient` does two things:

- Every frame (`RenderTickEvent.Pre`, after the mouse has turned the player)
  it sets the player's yaw and pitch, and the previous-frame copies, onto the
  middle of the target's body, so the aim tracks smoothly and the mouse
  cannot pull it off.
- Every tick it swings through `gameMode.attack`, the same call a click
  makes. It does so only when the crosshair's own ray is on the target, the
  target is within the player's interaction range (3 blocks in survival),
  the cooldown is full and no menu is open.

So every hit is a real, full-strength, in-reach hit, and the server checks
reach as for any other. It stops early if the target dies, leaves 32 blocks
or the player dies. It does not move the player, so "3-block hits" means
hits at reach whenever the player's own footwork brings the target into it.
The bridge prompt tells Claude to call it first, without checking anything.
Against a stand-in MCP server, both "analyze his fight pattern" and "lock onto
that zombie" made Claude call `fightassist` first, about 3.3 s after the
question on the default model and 2-2.6 s on Sonnet. As first built, players
won over mobs, so "that zombie" still locked on to a nearby player.

*Named targets*, added the same day: `fightassist` takes an optional
`target`. It can be a player's name, a mob's name tag, or a kind of mob,
matched ignoring case, spaces, underscores and plurals. Matches rank as an
exact player name, then a name tag, then the kind, then part of a kind or the
start of a player's name, with the nearest winning a tie. A named target
beats the players-first rule and may be a teammate or a passive mob, since
the owner asked. A name with nothing in sight locks on to **nothing**: falling
back to the usual choice could turn "that zombie" into the friend standing
beside them. Claude filled `target` in correctly every time against a
stand-in: none for "analyze his fight pattern", `Notch`, `zombie`,
`cave spider`, and `Bob` for "the creeper named Bob". **Not verified in
play:** the aiming and hitting, and the matching against real entities.
