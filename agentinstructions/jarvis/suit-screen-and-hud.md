# The settings screen and the HUD light

[agentinstructions](../README.md) / [jarvis](README.md) / suit-screen-and-hud

Model, fight time, voice and light settings, kept on the player's machine, and the breathing blue light.

## The suit interface

**U** (`key.hillysillymod.jarvis_suit`), while
wearing the reactor, opens `client/JarvisSuitScreen`: a dark panel with a
cyan edge and the HUD core sprite by the title. It has four settings:

- model: Claude Code's default, Opus, Sonnet or Haiku;
- fight-assist time: 1-30 s, default 5;
- push to talk: on or off;
- HUD light: on or off.

Each change is saved at once, so Done only closes the screen.
`jarvis/JarvisSettings` is a record whose constructor clamps every value,
whoever sent it. Settings belong to the player, so they live on the
player's machine in `config/hillysillymod-jarvis.json` and follow them
between worlds. They go to the server on `ClientPlayerNetworkEvent.LoggingIn`
and on every change, over `hillysillymod:jarvis_settings`. The server keeps
them in memory while the player is online and uses two of them:

- the model, sent to the bridge as `model` with each question;
- the fight time, in `JarvisCombat.lockOn`.

The bridge passes the model on only if it is `opus`, `sonnet` or `haiku`.
A player's pick beats the bridge's own `--model`, which beats Claude Code's
default. That order was checked with a fake `claude`, and a model of
`--tools default` was ignored. Push to talk and the HUD light never leave
the client.

During this build a plain `./gradlew classes` re-ran `processResources` and
left assets at 335/1388. A second plain `classes` restored them (see the
build-output hazard: the counts must be checked after every build).
**Not verified in play:** the screen's look and its widgets.

## The HUD light

While the reactor is worn, `client/JarvisHud` draws a blue
circle in the top-left corner that breathes on a 2.4 s cycle: a core disc
(`hud/jarvis/core`) that brightens, with a soft glow (`hud/jarvis/glow`)
behind it that swells and fades. It is at full strength with the suit
deployed and dimmed to 45% with it stowed. The glow is scaled through the
pose, because whole-pixel blit sizes step and make the centre wobble. Both
sprites are 64 px and hand-made (outside the generator's manifest). The layer
is last in the pre-sleep stack, so F1 hides it and chat draws over it, and it
steps aside while F3 is open.
