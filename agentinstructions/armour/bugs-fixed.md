# Bugs fixed: armour

[agentinstructions](../README.md) / [armour](README.md) / bugs-fixed

Faults in the turtle ritual, each with how it showed and what caused it.

## A glued piece never finished on the stand

**Showed as:** it sat there past its deadline; breaking the stand gave back a piece that said the glue had set

**Cause and fix:** the stands with something setting were held in a set kept up to date by join/leave events, and a stand that left it without a matching join was gone from it for ever - `onTrackingEnd` fires in more cases than chunk unload. Replaced with a type-indexed sweep once a second. **Bookkeeping that can silently lose an entry is worse than the scan it was avoiding**

## Acid glue existed and could not be found

**Showed as:** registered, craftable, textured - and not in the creative tab

**Cause and fix:** the tab named its one-off items one at a time as well as registering them one at a time, so there were two lists of the same five items and only one got the new entry. **Two lists of the same thing is one list too many**: they register through a single call that adds to the tab now, so the omission cannot recur. Found by playing it, and unreachable by every check that had passed

## The third shelling stage read as holes in the armour

**Showed as:** two light-blue blobs on a green field

**Cause and fix:** the coverage mask was ranked on noise alone, and noise knows nothing about the armour it is masking - so the quarter left bare clumped onto the helmet's face and the centre of the chest, which are the brightest pixels Mojang drew. The leftover was the *highlights*, and it included the single brightest pixel in the layer. Ranked on brightness as well now, so the shell covers what stands out and the last mithril showing is in the shade. **A mask derived from noise alone does not know what it is masking**

## The last shelling stage looked exactly like the finished armour

**Showed as:** caught before shipping

**Cause and fix:** the stage masks ran to full coverage, so three shells and bonded armour were the same picture. That promises the ritual is over before the glue has gone on and makes the five-minute wait invisible. Coverage is a quarter, a half and three quarters now, and the glue closes the seams
