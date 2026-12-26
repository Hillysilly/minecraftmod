# The PvP brain

[agentinstructions](../README.md) / [fake-players](README.md) / pvp-brain

`/player NAME fight`: aim, spacing, hits, crits, shield, eating and weapon choice, at three difficulties.

**PvP fighting brain** (2026-11-01, "BUILD IT!"): `fakeplayer/FightBrain`.

```
/player NAME fight TARGET [easy|normal|hard]    one entity, until it dies (default normal)
/player NAME fight nearest [easy|normal|hard]   nearest survival/adventure player in 32, then the next
/player NAME fight stop                         (plain /player NAME stop also ends it)
```

The brain ticks before the `ActionPack` and only presses its keys: look,
move, strafe, sprint, jump, use and attack. So every hit, crit, block and bite
goes through the same server handlers as before. `ActionPack` gained `stop`,
`isRunning`, `crosshairEntity` and `forward`.

What it does:
- **Aim.** It turns at most so many degrees a tick toward where it saw the
  target, with a reaction delay; the target's position is that many ticks
  old. Its aim error wanders slowly rather than jittering. It swings only when
  the target is under its crosshair (easy also swings wildly sometimes).
- **Spacing.** It sprints in and holds a centre distance: 2.3 on easy, 2.7 on
  normal, 2.9 on hard. Normal and hard back off when closer than spacing −1.
  It strafes inside 6 blocks, switching every 8–28 ticks on hard, 20–50 on
  normal, and at once on hitting a wall. It hops 1-block obstacles and swims
  up in water or lava.
- **Hits.** It waits for its charge: 1.0 on hard, 0.9–1.0 on normal,
  0.55–1.0 on easy. A sprinting full-charge hit gets the extra knockback,
  followed by a w-tap (forward released 1–2 ticks on hard, 3 on normal).
- **Crits.** Inside reach, when the charge is ≤7 ticks from full, it may plan
  a crit: stop sprinting, jump, and hit while falling at ≥0.95 charge. These
  are vanilla's crit rules: fallDistance > 0, not on the ground, not
  sprinting. If it lands without a chance, it goes back to normal hits.
- **Jump reset.** Hard only: it jumps on the tick it is hit, 70% of the time.
- **Shield.** It needs a shield (`BLOCKS_ATTACKS`) in the off hand. It raises
  it when the target is within 4 blocks, facing it, charged (if a player) and
  not holding an axe, for longer than its reaction time, while its own charge
  is not near ready. It drops the shield to swing.
- **Eating.** It eats an (enchanted) golden apple at health ≤10 on hard, ≤8 on
  normal, ≤4 on easy, backing off while it eats, with a 60-tick cooldown. It
  eats other food at hunger ≤6 if the target is more than 6 blocks away.
- **Weapon.** The best damage × attack speed in the hotbar, re-checked every
  10 ticks; normal and hard switch to an axe against a raised shield. Food
  and shields never count as weapons.

*Tested headlessly.* The test ran from a copy of the project in the scratchpad
(its own build dir and world, flat, port 25599), because the user's dev client
was running. The copy had extra FIGHTLOG logging that is not in the real source.
- H1 hard vs E1 easy, bare swords: H won in 4 swings.
- H2 hard vs N2 normal: H won in 4 swings.
- H3 hard vs N3 normal, iron armour + shield + 2 golden apples: H won in 20
  swings (4 crits, 12 sprint hits, 17 shield raises). N3 ate at 3 HP and
  blocked one hit.
- N4 normal vs E4 easy: N won.
- H5 vs H6, both hard, full kit: H5 won after 26 swings (2 crits). Both ate,
  both blocked.
- `fight nearest hard` against two bots: it killed Prey2, retargeted and
  killed Prey1, then went idle ("fighting nobody yet").
- No missed swings were logged on hard. No errors.

*Not verified:* how it looks to a watching client, fighting a real player,
mobs as targets, and terrain other than flat ground (it has no pathfinding;
it walks straight at the target).
