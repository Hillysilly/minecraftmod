# The ability bar

[agentinstructions](../README.md) / [transformations](README.md) / ability-bar

One bar and five keys for every suit and form ability.

Added 2026-10-31 (`client/AbilityBar`), after the user saw the idea in
another mod. Every ability the player can use right now is listed top right,
five at a time, on five keys: **Ability Slot 1-5**, default R, G, H, J, K.
**Ctrl + scroll** moves along the list (the event is cancelled, so the hotbar
stays put), and holding Ctrl names each slot under the bar. A `<` or `>`
marks more to scroll to. The bar sits under vanilla's effect icons, which
are in the same corner: 25 pixels lower for a row of beneficial effects, 26
more for harmful.

Every ability that had its own key moved onto it, and those keys are gone:
the suit's deploy/stow (was V), unibeam (R), right and left repulsors (G, Z),
arm blade (H) and missile (J), and the transformation's transform (Y) and ki
blast (K). Jarvis kept his (B to talk, U for the suit screen), at the user's
request: he is talked to, not fired.

| Ability | On the bar while | Kind | Icon |
|---|---|---|---|
| Deploy/Stow Suit | wearing the suit | press | the suit |
| Unibeam | suit out | hold | beacon |
| Right / Left Repulsor | suit out | hold | blaze powder, marked R / L |
| Arm Blade | suit out | press | iron sword |
| Missile | suit out | press | firework rocket |
| Transform | holding a form's effect, or transformed | press | the potion of the form it goes to |
| Ki Blast | transformed | hold | fire charge |

A slot is outlined gold while its ability is on or firing (suit out, blade
out, transformed, beam held) and dimmed while it would not work (a repulsor
with something in that hand, the blade with the main hand full). A repulsor
is on the bar whenever the suit is out, not only with the hand empty, so
picking something up does not shuffle the slots. A held ability stops when
its key is let go, when its slot scrolls away from it, or when a screen
opens; only changes are sent, as the old keys did. The bar only asks: the
server still decides in `NanotechSuit` and `Transformation`. Adding an
ability is one entry in `ABILITIES`.

The suit's tooltip, which named the old keys, now points at the bar.
**Verified:** it compiles; the key and ability names are in the lang file.
**Not verified in play:** all of it. It is client-only, so a headless server
cannot load it. A first build failed on two 26.2 renames (`minecraft.screen`
is `minecraft.gui.screen()`; `options.hideGui` is gone, and F1 hides the
layer anyway) and, as ever, wiped the class output until the next good build.
