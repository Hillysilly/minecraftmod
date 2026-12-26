# Powers

[agentinstructions](../README.md) / [transformations](README.md) / powers

Buffs and flight, the ki blast, Ultra Instinct's dodge, and what changes when a mob transforms.

## Buffs and flight

**The buffs** (`Transformation.buffs`). Each level of form, Super Saiyan
being 1 and Ultra Instinct 4, gives +10% walking speed (of base), +5 hearts
and +3 attack damage, and they stack:

| Form | Speed | Hearts | Damage | Flight |
|---|---|---|---|---|
| Super Saiyan | +10% | +5 | +3 | no |
| Super Saiyan 2 | +20% | +10 | +6 | no |
| Super Saiyan Blue | +30% | +15 | +9 | creative |
| Ultra Instinct | +40% | +20 | +12 | creative |

They are transient attribute modifiers, replaced on every form change, so they
are never saved and cannot outlive the form through a logout or crash. Hearts
gained start empty (powering down clamps health to the new maximum), so
toggling the form heals nothing. Flight speed is vanilla's.

Flight is shared with the nanotech suit, which also grants it, so both now
follow one rule: each sets its persistent-data mark on **every** tick it
wants flight (the suit used to set it only when it granted), and the one that
stops wanting it takes flight back only if the other does not want it. So
stowing the suit mid-air in Blue keeps you flying, ending Blue with the suit
out does too, and whichever stops last lands you. The marks are saved with
the player, so flight left over from logging out in Blue is taken back on the
first tick after logging in. Losing flight in the air (a potion running out)
drops you, as in vanilla. **Not verified in play:** all of it; a headless
server boots clean with it.

## Ki blast

**Ki blast** (`transform/KiBeam`, held on K while transformed). It is the
nanotech unibeam underneath. `NanotechLaser` now exposes what made it the
suit's beam as methods (`stillFiring`, `from`, `damagePerTick`, `reach`,
`coreRadius`, `glowRadius`, `color`, `damageType`) and
`NanotechLaserRenderer` is generic over any subclass; `KiBeam` overrides them
and nothing else. It leaves both palms held together in front of the chest,
in the colour of the form it was fired in, and both arms are raised in the
repulsor pose while it fires. It grows with the form, from 0.15/0.29 core and
glow and 30 damage a second at Super Saiyan to 0.24/0.46 and 120 at Ultra
Instinct, against the unibeam's 0.06/0.11 and 100. Its damage type
`ki_blast` is in `no_knockback`, emitted by the generator. **Not verified in
play.**

## Ultra Instinct's dodge

**Ultra Instinct's dodge** (`transform/UltraInstinct`), the first form power.
In Ultra Instinct, any hit with something behind it (a mob, a player, a
projectile, an explosion someone caused) is cancelled in `LivingAttackEvent`,
and the player sidesteps instead: pushed 0.9 across the line of the hit, to
whichever side has room (random when both do), 0.25 back and a little up,
with an end-rod-and-cloud afterimage and a whoosh. Damage with nothing behind
it (falling, fire, drowning, the void, starving) still lands, as does
anything that bypasses invulnerability. After a dodge the body needs 10 ticks
before the next, and a hit inside that window lands as usual: one attacker
can rarely touch you, but a crowd or rapid fire can. A cancelled projectile
hit bounces off as it does from any target that took no damage. **Not
verified in play:** all of it.

## Mobs transform too

Any living entity that has one of the effects (from
a splash or lingering potion, a tipped arrow, a command) transforms by itself
into the highest it holds, on its own tick (`LivingTickEvent`), with the aura,
the sound, the speed and damage, and Ultra Instinct's dodge, but not flight
or the ki blast. Its health is **multiplied** rather than raised: ×5, ×10,
×20, and ×20 for Ultra Instinct (`MOB_HEALTH`, an `ADD_MULTIPLIED_TOTAL`
modifier), keeping the same fraction of its maximum through each change, so
a full-health mob that transforms is at full health after. A mob's modifiers
are permanent, so they are saved with it; its record is dropped when it
leaves the level and rebuilt on its first tick back (server side only: in a
single-player game the client's copy shares its UUID). Its aura is drawn from
`RenderLivingEvent.Post`; a mob's render state carries no entity id, so it is
matched to the transformed entity of its type standing where it is drawn,
which only looks at transformed entities. The flame is sized from the body's
box (a player's 0.6 by 1.8 gives the same 2.0 by 3.2 as before).
**Verified** on a dedicated server: a zombie summoned with Super Saiyan had
100 max health within 3 s, `/effect give` did the same to a plain one, adding
Super Saiyan 2 or Ultra Instinct took it to 200 or 400 at full health, and
clearing its effects put it back to 20 with base damage. (A first run looked
broken: a persistent zombie left from the previous test was the one
`@e[limit=1]` picked. Kill leftovers before testing.)
