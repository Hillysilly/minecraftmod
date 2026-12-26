# The boomerang

[agentinstructions](../../README.md) / [weapons](../README.md) / [weapon-classes](README.md) / boomerang

Thrown, piercing, and it comes home: the projectile, its 3D model, and why it flies in two straight legs.

## The throw

**The boomerang is thrown, and that is nearly all of it.** In the hand it is a
poor club — 1.0 damage, below a shovel — because a club that was also a fine
sword would make the throw a formality. Right click sends it out for sixteen
ticks, turns it, and steers it home. It **pierces**: it damages everything it
passes through and carries on, so a throw down a line of mobs hits all of them,
and each target is remembered for one flight so the return leg does not hit the
same animal twice. A block turns it round early.

`BoomerangProjectile` is a `ThrowableItemProjectile` for the reason the water
ball is — vanilla's thrown-item renderer draws whatever stack the entity is
carrying, so the painted sprite is the whole of its appearance — and it needed
exactly one thing more. A ball has no orientation to be wrong about and a
boomerang does: billboarded and still, it reads as a photograph of a boomerang
held up to face you. So `BoomerangRenderer` is that renderer with a rotation
about the camera's own axis. The spin comes off `tickCount`, which is already
replicated, so nothing had to be synced for it — the safe half of the rule three
mobs broke (see [what the client may know](../../engineering/client-and-server.md)).

Three details are load-bearing and none of them is obvious.

**Throwing takes the stack, not a copy of the item.** The whole ItemStack leaves
the inventory and becomes the projectile, exactly as a thrown trident does, so
enchantments, damage and a custom name ride along and come back. It also means
there is nothing to duplicate: while it is in the air there is one boomerang and
it is the entity. The slot it left is recorded at the only moment anything knows
it, so unlike the harpoon this does not have to infer the slot from the hole the
throw left — and the remembered slot is still only a *preference*, because a
player can fill it mid-flight and overwriting that would destroy what they put
there.

## The model

**It is a 3D model now, and the billboard was why that mattered.** The note
above - that a `ThrowableItemProjectile` needs no model because vanilla's
thrown-item renderer draws whatever stack the entity carries - is true and was
hiding something. `ThrownItemRenderer.submit` calls
`poseStack.mulPose(camera.orientation)` before it draws, so it turns whatever
it is given to face the viewer. A flat sprite has to be billboarded and a model
must not be, which means **giving the boomerang a model changes nothing until
the billboard goes**: it would have been turned into the screen plane and drawn
as a picture of itself, exactly as the sprite was.

So the renderer no longer billboards. The model lies in its own horizontal
plane and turns about y - the axis through its middle - so it foreshortens to a
bar from the side and opens to its full shape from above, which is what a
thrown boomerang does. A 20 degree tilt keeps it off dead flat, because a
two-unit-thick plate seen from the height it was thrown at is a line. The spin
is still a pure function of the tick count, so nothing had to be synced for it.

The model itself is three cuboids: **a model element may carry exactly one
rotation, about one axis, at one of five fixed angles**, so a smooth arc is not
available however it is written. Three boxes with the outer two turned 22.5
degrees is a 135 degree V, which is about what a boomerang is and as close to
the sprite's crescent as the format allows. The middle box takes the wood band,
so the bound grip the sprite argued for survives into the model.

It needed a texture of its own, and the reason is worth keeping. The staff
reuses its own 16x16 sprite, cutting a UV rect out of the left half for the
shaft and the right half for the gold. A boomerang's sprite cannot do that: it
is a thin crescent on a diagonal, so nearly every rectangle inside it is mostly
transparent and a face cut from one comes out full of holes. So
`<ore>_boomerang_sheet.png` is a *sheet* rather than a sprite - two horizontal
bands, metal over wood, each shaded down its own height so a face takes its
light from the texture. **Any rectangle inside a band is that material**, which
is the property a sprite does not have.

**The slot shows the model too, and the select that used to avoid that is
gone.** It began as a `display_context` select keeping the flat sprite for
`gui`, on the argument the trident makes (see [tridents](../tridents.md)): seven flat tools and one small
3D one is a hotbar that looks like a mistake. The difference is that a trident
in a sixteen-pixel slot is a grey smear and a boomerang is not - it is a
compact shape that survives being small - so the select was buying consistency
at the price of an inventory icon that did not match the thing being thrown.
One model now, with a `gui` transform that brings the flat face round to be
looked at: 75 degrees about x, because a plate lying flat presents two units of
edge to a slot and nothing else, and 30 of yaw so the thickness still reads.

## The flight: two straight legs

**The flight was then rebuilt as two straight legs, because the arc was the
problem rather than the tuning.** It used to fly out for a fixed sixteen ticks
and then blend a share of the bearing home into its heading each tick, which
is a prettier curve on paper and failed three ways at once in play.

*It orbited.* A heading that is always part-way towards the player is a heading
that circles him, and the catch radius could not save it: 1.5 blocks against a
speed of 1.05 is barely a tick of margin, so a boomerang coming back slightly
off-centre stepped from one side of the player to the other in a single tick
without ever being inside the radius, turned round, and did it again.
**A catch radius has to be wider than one tick of travel**, and it is now
derived from the speed rather than written down beside it.

*It climbed.* The blend ran against whatever the velocity happened to be, so
any vertical component it picked up - a graze off a block, the face-normal push
that used to be applied on one - was never washed out, only slowly turned. And
it homed on the owner's *eye*, so a throw aimed slightly down spent its whole
return leg rising to head height. It aims at chest height now, which is where a
hand is.

*It went too far.* Sixteen ticks at 1.05 is near seventeen blocks, by which
point the return leg is most of the throw and you have lost track of where the
thing went.

So: **the end of the outbound leg is worked out once, at the throw** - eye
position plus ten blocks of look direction - the outbound leg is a straight
line to it, and the return leg aims straight at the owner. Aiming straight has
none of the three failures: it converges by construction, it cannot inherit a
drift because the old heading is not an input to the new one, and it still
reads as a turn because the turn takes the two or three ticks the boomerang
needs to swing round. Hitting a block now does nothing to the velocity at all -
turning it round is enough, since the next tick aims at the owner, which is
away from the wall by definition.

The target is server-side only and needs no syncing, which falls out of the
same split as before: a straight leg is one the client flies correctly by
simply keeping the velocity it was handed, so the only thing it has to be told
is still the single bit saying the leg is over.

## Two earlier faults

**Two faults came before that, and the first was a clean example of [what the client may know](../../engineering/client-and-server.md).** The steering ran server-side only, so the client had nothing to curve
with: it dead-reckoned a straight line from the last velocity it had been told
about and was then dragged back by every position packet, which is a boomerang
that stutters and snaps rather than one that arcs. The steering runs on both
sides now. What the client cannot work out is *when* it turns - the outbound
count is the server's and a block hit turns it round early - so that one bit is
a synched flag and everything else is arithmetic over things the client already
has: its own velocity, and its owner, which `Projectile.recreateFromPacket`
sets from the spawn packet.

The second was a line that did nothing it looked like. Hitting a block scaled
the velocity by -0.5 to step off the face - but `tick` rebuilds the velocity
from `heading` at the top of the next tick and `heading` normalises whatever it
finds, so **the half was thrown away and only the reversal survived**, at full
speed, and pointing away from the owner if it was already coming home. That is
a boomerang that bounces off a wall and grinds along it. It is a push along the
face's own normal now, which is a direction rather than a scaling and so
survives the normalise.

## Speed, piercing and ending

**Speed is reset every tick rather than accumulated**, which quietly solves the
problem the water ball had to solve by hand. `applyInertia` is private and takes
a fifth of the speed off anything underwater, so a projectile that does not put
its own speed back stalls three blocks from the thrower. Setting the heading's
length each tick means neither air drag nor water drag can build up — and the
steering needs a fresh heading every tick anyway, so it costs nothing.

**Not discarding is the whole of piercing.** `ThrowableProjectile` leaves
discarding to its subclasses — a snowball does its own — so `onHitEntity` simply
damages and returns, and the velocity is never touched. Every way this entity
can *end* is in one method instead, because every one of them has to put the
stack somewhere: a boomerang that went out and never came back has eaten itself.
