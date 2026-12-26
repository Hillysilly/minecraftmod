# Biome sizes and ratios

[agentinstructions](../../README.md) / [deep-sea](../README.md) / biomes / biome-ratios

How the shelf and the deep ocean are divided up, and why every cut is a measured percentile.

## The shallow shelf

Target was coral, mangrove, islands and plain shelf at about 22% each and
volcanic at about 10%. Measured over 210,000 samples of the shelf:

| biome | share |
|---|---|
| mangrove jungle | 24.0% |
| coral reef | 23.6% |
| island chain | 21.2% |
| shallow ocean | 21.2% |
| volcanic shallows | **10.1%** |

Erosion splits the shelf three ways - islands, volcanic, and everything else -
and temperature splits "everything else" into thirds. Every cut is a measured
percentile of the field, held in `emit.py` as `ISLAND_EROSION`,
`VOLCANIC_EROSION`, `SHELF_COLD` and `SHELF_WARM`.

**The humidity split is gone.** The old shelf used temperature *and* humidity
to separate mangrove from plain shelf, which made the ratio of those two
impossible to steer directly. Three temperature bands are controllable, and
they read as a gradient - cold shelf, mangrove, warm reef - rather than a
patchwork, which is the same argument the deep ocean's four biomes are built
on.

> **Two things move with `ISLAND_EROSION` and `VOLCANIC_EROSION`**:
> `island_height.json` and `volcano_height.json` are splined over the same
> erosion field and their ramps have to start and stop at the same numbers.
> Change a cut without moving them and islands get volcanic relief, or
> volcanoes get none. The old `-0.48` island cut turned out to be about the
> 8th percentile, which is why islands were scarce.

#### Measure over a big enough box

The first measurements used an 18km box and the shares swung by six points
between seeds - island chain read 22.5% once and 15.4% the next time with the
same cuts. These fields have wavelengths in the hundreds of blocks and a small
window has real regional bias. **80km, about 200,000 shelf samples**, is where
it settled down. A disagreement between two runs is not necessarily a bug in
the cuts.

## The deep ocean (20 Sep 2026)

Three reports after the cave change, measured with a throwaway `BiomeProbe`
class (added, run, removed) that samples the biome source and the chunk
generator directly - no chunks generated, 63,000 samples in about a second.

### Only ever seeing one deep-ocean biome

Not a bug in the split - all nine biomes generate. The problem was **size and
share**, and both were bad:

* **Bands were enormous.** A 12,000-block transect crossed 19 of them,
  averaging 630 blocks and running to **2,416** at the widest. At swimming
  speed that is eight minutes in one biome. `temperature.json` was on vanilla's
  `xz_scale: 0.25`, which is written for a world you cross on a horse or
  through a portal. It is **0.8** now.
* **The shares were lopsided.** The basin was cut at -0.35 / 0.15 / 0.55, which
  are round numbers against a field that is a bell centred on zero, so the
  graveyard was getting the cold tail and nothing else: **4.9%** of the
  dimension against the poison vents at 23.7%.

The cuts are the field's own quartiles now, measured over 42,000 samples of the
basin - **-0.249, 0.008, 0.265**. The result:

| | before | after |
|---|---|---|
| graveyard | 4.9% | 16.7% |
| deep_sea | 26.3% | 16.6% |
| poison_vents | 23.7% | 16.7% |
| hydrothermal_vents | 11.9% | 16.7% |

The shelf is cut on the same percentiles, because raising the frequency moved
those too and the coral reef had dropped to 3%. It is back to about a fifth of
the flat shelf, where it was.

**These numbers are tied to each other.** The quartiles come from
`temperature.json`'s `xz_scale`; change the frequency and they move. Re-measure
rather than guess.
