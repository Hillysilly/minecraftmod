# Bugs fixed: weapons

[agentinstructions](../README.md) / [weapons](README.md) / bugs-fixed

Tridents, the staff, the eel rod, the scythe and the boomerang: how each fault showed and what caused it.

## Reeled trident came back blunt (avoided)

**Cause and fix:** `remove()` on a component the *item* defines records "has none" rather than reverting; must `set()` the prototype's value back

## Mod died in its own constructor

**Showed as:** `ExceptionInInitializerError` naming neither field

**Cause and fix:** `PLACED` was declared *below* `ENTRIES`, and `registerAll()` fills the first while building the second, so the list was still null on the first placed weapon. **Static fields initialise in source order**, and a `DeferredRegister` holder is nothing but static fields

## Block model six units out of bounds

**Showed as:** caught before shipping

**Cause and fix:** the staff's top cap landed at y 34 against a limit of 32, because the two ends' offsets were sign-flipped by hand. Now offset signed from the end and sorted into a box, so a mirrored shape cannot disagree with itself

## Both caps in one block passed through each other

**Showed as:** caught before shipping

**Cause and fix:** the inventory model reused the full-size flourish twice — fourteen units each into a sixteen-unit block. Scaled to 42%

## Ore trident was a bright head on a black stick

**Showed as:** only on the dark ores; drowned mithril looked fine

**Cause and fix:** two causes, and the second is the general one. The model sheet was normalised against its own 102-227 range rather than the sprite's 55-255, and more importantly **a palette's three colours are not evenly spaced in brightness** - abyssal aquamarine is shadow 5, base 29, highlight 215, so half its ramp is nearly black. Fine for a 16px sprite where the dark end is crevices; wrong for a handle, which sits mid-ramp by rights. `recolor_matched` places by luminance and bisects the ramp for it

## A recoloured sprite came out black

**Showed as:** the eel rod was a dark stick with one bright line

**Cause and fix:** `recolor_all` normalises against the source's own extremes, and five sixths of vanilla's rod sits in the bottom third of the luminance range. Same failure on the hearts, where two of three colours are twenty levels apart. `recolor_terrain` in both cases — **the choice of recolour is about the source's contrast, not about whether it is terrain**

## The eel rod did nothing until you put it away

**Showed as:** no damage at all while something was hooked, then damage once the rod was stowed

**Cause and fix:** the effect's damage used `duration % interval == 0`, and the rod refreshed the effect every 15 ticks with a 70-tick duration - so the remaining duration walked 70 to 56 forever and never hit a multiple. **A refreshed effect never ages**, so anything paced off its remaining duration stops happening exactly when the source is most active. Paced off the victim's `tickCount` instead

## Every boomerang recipe failed to load

**Showed as:** 12 recipes silently absent; the items existed and could not be made

**Cause and fix:** the shaped-recipe key was written once for all eight tool kinds and always declared `#` for the stick. A boomerang has no stick, and a key naming a symbol the pattern never uses is a **load error**, not a harmless extra. Keys are now derived from the pattern's own characters. Caught by `runGameTestServer`, which is exactly the class of thing it can still catch

## The scythe read as a walking cane

**Showed as:** caught before shipping

**Cause and fix:** the blade was swept at the same width as the snath it sits on, so the two read as one bent rod rather than a handle and a blade. **A silhouette needs a change of width to become two objects**, and nothing in the code says how wide a thing is next to what it is attached to

## The boomerang read as a checkmark, then as a triangle

**Showed as:** caught before shipping

**Cause and fix:** two straight arms meeting at a right angle is a chevron; thickening them to fix it closed the gap between them and made it a filled wedge. What works is bowing both arms *outwards* and mirroring them about the diagonal the sprite is held on, so neither arm can read as the other one's handle

## The bolt icon was a blob

**Showed as:** caught before shipping

**Cause and fix:** drawn as a distance field down a polyline, which rounds every corner; a bolt is nothing but corners. Hand-drawn as a pixel mask instead

## The scythe was a breaking wave

**Showed as:** looked right alone, wrong against a reference

**Cause and fix:** the blade arced back over the snath and down towards the grip, at nearly three pixels of radius. A blade goes *away* from the hand and hooks down on the far side, so the concave face is the one towards the handle - which is where a cutting edge is - and it is 1.5 falling to a point, an axe head's weight of line. **A sprite that survives being looked at on its own has still never been compared with one drawn by somebody who had done it before**

## The scythe's tail stepped in and out by a pixel

**Showed as:** a wobbling ribbon rather than a blade

**Cause and fix:** two causes. A `_sweep` narrows evenly along its length and a blade does not, so one sweep was a single pixel wide before it had finished turning; it is a hook and a point now. And a disc swept along a *drifting* centre line crosses pixel boundaries at its own pace - **held on a half pixel it covers exactly two columns and nothing else**, which is the whole fix and is invisible in the code either way

## The boomerang was a talon

**Showed as:** every fix made a different animal's claw

**Cause and fix:** it was two arms meeting at an elbow, so every attempt fixed the *corner*. The reference has no corner: one circular arc, 161 degrees, which cannot break at a join because there is none. But the curve was never what was wrong - rendered with and without, **what tells a crescent from a claw is the binding at the bend**, not its curvature. An even crescent of one colour has nothing in it to fix the eye

## Turning the boomerang onto the tool diagonal made it a corner bracket

**Showed as:** caught while placing it

**Cause and fix:** an arc of 161 degrees has an extreme on every side of itself, so at 45 degrees those land on the sprite's own axes and the shape hugs two edges. 25 is as far as it leans before the top arm flattens onto the top edge. The diagonal rule exists because a tool drawn the other way round becomes the player's forearm, and a shape symmetric about its own axis cannot be the wrong way round

## Half the ores' painted grips were the wrong brown

**Showed as:** an olive snath beside five maroon-handled tools

**Cause and fix:** `_handle_palette` read its colours once off an iron sword and cached them for the run. Five of the six tool templates do share that olive; **netherite alone is a dark maroon**, Mojang having redrawn the grip for it, and seven of fourteen ores are netherite-templated. Cached per template now. The mask still comes from the three materials that agree - that is how a handle is *found* - and only the colours come from the ore's own template. Invisible one sprite at a time and obvious in a row of one ore's whole set

## The ore trident wore the missing texture, always

**Showed as:** looked like the recolour being wrong

**Cause and fix:** a special model's `texture` is a **file path**, not a logical id - vanilla's own constant is `textures/entity/trident/trident.png`, prefix and extension and all. Every other texture field in this generator names something a loader expands, so the short form was written here too and resolved to nothing. **Two conventions that look identical and differ in what expands them**, and the vanilla constant settles it

## A 3D boomerang would have looked exactly like the sprite

**Showed as:** caught while building it

**Cause and fix:** `ThrownItemRenderer.submit` calls `mulPose(camera.orientation)` before drawing, so it turns whatever it is given to face the viewer. A flat sprite has to be billboarded and a model must not be, so the model and the billboard had to change together or neither was worth doing

## The boomerang's flight stuttered instead of arcing

**Showed as:** visible on every throw

**Cause and fix:** the steering ran server-side only, so the client dead-reckoned a straight line and was corrected by every position packet. This is [what the client may know](../engineering/client-and-server.md) again: it runs on both sides now, with the one thing the client cannot derive - *when* it turns - as a synched flag

## The boomerang orbited the player instead of being caught

**Showed as:** it came back, went past, turned, and did it again

**Cause and fix:** the catch radius was 1.5 against a speed of 1.05 - barely one tick of travel - so a boomerang slightly off-centre stepped from one side of the player to the other without ever being inside it. Compounded by a heading that blended towards the player each tick, which circles rather than converges. **A catch radius has to be wider than one tick of travel**; it is derived from the speed now

## The boomerang drifted upwards over a flight

**Showed as:** worse the longer the throw

**Cause and fix:** two causes feeding each other. The homeward blend ran against the current velocity, so any vertical component picked up from a block graze or the old face-normal push was turned rather than removed; and it homed on the owner's *eye*, so a throw aimed down spent its return leg climbing. Straight legs and a chest-height target, and nothing touches the velocity on a block hit

## Bouncing off a wall made the boomerang grind along it

**Cause and fix:** `onHitBlock` scaled the velocity by -0.5 to step off the face, and `tick` rebuilds the velocity from a normalised heading, so the half was discarded and only the reversal survived - at full speed, away from the owner if it was already homeward. A push along the face normal survives the normalise because it is a direction and not a scaling

## The scythe was a bent pipe

**Showed as:** fine square-on, obviously wrong in a hand

**Cause and fix:** the blade was drawn with `_sweep`, which puts the same width all the way along its spine - so it came out exactly as wide as the snath, nine rows of straight two-pixel bar off a small hook. **The first draft's fault, reintroduced**: fixed once in the curve and walked back into in the taper. `_sweep` cannot draw a blade at all; `_blade` fills the region between two arcs, so the width follows from the shape. Also the first sprite here checked in the pose `item/handheld` actually holds, which is the view that caught it

## All three painted grips were a shade light

**Showed as:** only visible beside the ore's own axe

**Cause and fix:** the rim light lifts anything with open air above it, and nearly every pixel of a two-wide stroke qualifies, so a narrow grip lands near the top of its ramp. The same cause as the trident's handle (see [tridents](tridents.md)), from the other side. Measured rather than argued: vanilla's own sword handle averages 0.43 of the ramp its palette is taken from, the painted ones 0.48-0.54, so `paint` drops a grip pixel by the difference - **grips only, since the metal has no vanilla version to disagree with**

## The electrocuted hearts never drew

**Showed as:** no yellow hearts, ever; the client log said `Expected layer hillysillymod:electrocuted_hearts was not found in stack minecraft:vanilla_root`

**Cause and fix:** `addAbove(HEALTH_BAR, LAYER, layer)` takes the *new* name first, so Forge went looking for our own layer to place the health bar against. The hearts also sit in the `hotbar` sub-stack, which the two-name overload never searches. Fixed 2026-10-03 with the four-argument form naming `HOTBAR_AND_DECOS`. **A HUD layer that fails to insert only logs a warning**, so after adding one, check `latest.log` for `Expected layer`
