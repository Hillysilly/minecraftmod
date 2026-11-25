"""The mining-tier ladder, including tiers past netherite.

Vanilla's ladder ends at netherite, and it only ships harvest-requirement tags
up to `needs_diamond_tool`. Everything above that has to be built:

    wood  stone  copper  iron  gold  diamond  netherite  | enderite  ...
    \_________________ vanilla tool tiers _____________/   \_ custom _/

Two block tags define each tier above diamond:

    needs_<tier>_tool          blocks that require at least this tier
    incorrect_for_<tier>_tool  blocks this tier's tools cannot harvest,
                               i.e. the `needs` tags of every tier above it

Vanilla tools read their own `incorrect_for_*_tool` tags, and those are
appendable, so adding a tier is a matter of listing its `needs` tag in every
weaker tier's `incorrect_for` tag. No Java changes are needed to add one - the
mod resolves an unrecognised tier name to `<modid>:incorrect_for_<tier>_tool`.

Custom tiers are declared in `tiers.json`, weakest first:

    { "tiers": ["enderite", "celestium"] }
"""

import json
import os
import re

NAME_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")

# Vanilla tool tiers, and the `incorrect_for_*_tool` tag each one reads. These
# are all below every custom tier, so each gains the full set of custom
# `needs_*` tags.
VANILLA_TOOL_TIERS = ("wood", "stone", "copper", "iron", "gold", "diamond", "netherite")

# The vanilla name for a tier's "incorrect for" tag differs from the tier name
# for wood, which vanilla spells "wooden".
VANILLA_TAG_NAMES = {
    "wood": "wooden",
    "stone": "stone",
    "copper": "copper",
    "iron": "iron",
    "gold": "gold",
    "diamond": "diamond",
    "netherite": "netherite",
}

# Harvest levels vanilla already has a `needs_*_tool` tag for.
VANILLA_HARVEST_LEVELS = ("stone", "iron", "diamond")

# Harvest levels the generator must create the tag for itself. Netherite is
# here because vanilla has tools for it but no harvest requirement.
BASE_CUSTOM_HARVEST_LEVELS = ("netherite",)


class TierError(Exception):
    """A malformed tier ladder."""


class Ladder(object):
    """The full ordered mining ladder: vanilla tiers, then custom ones."""

    def __init__(self, custom):
        self.custom = list(custom)

    @property
    def tool_levels(self):
        """Every name valid for an ore's `tool.mining_level`."""
        return list(VANILLA_TOOL_TIERS) + self.custom

    @property
    def harvest_levels(self):
        """Every name valid for a block's `harvest_level`."""
        return (["none"] + list(VANILLA_HARVEST_LEVELS)
                + list(BASE_CUSTOM_HARVEST_LEVELS) + self.custom)

    @property
    def modded_harvest_levels(self):
        """Harvest levels whose `needs_*_tool` tag this generator must write."""
        return list(BASE_CUSTOM_HARVEST_LEVELS) + self.custom

    def stronger_than(self, tier):
        """Custom tiers strictly above `tier`, which its tools cannot harvest."""
        if tier not in self.custom:
            raise TierError("not a custom tier: %s" % tier)
        return self.custom[self.custom.index(tier) + 1:]

    def above_vanilla(self, vanilla_tier):
        """Harvest levels a vanilla tool of `vanilla_tier` must fail to mine."""
        blocked = list(self.custom)
        if vanilla_tier != "netherite":
            # only netherite tools can harvest netherite-level blocks
            blocked = list(BASE_CUSTOM_HARVEST_LEVELS) + blocked
        return blocked


def load(path):
    """Read a tiers.json. A missing file simply means no custom tiers."""
    if not os.path.isfile(path):
        return Ladder([])

    with open(path, "r") as handle:
        try:
            raw = json.load(handle)
        except ValueError as exc:
            raise TierError("%s: invalid JSON (%s)" % (path, exc))

    if not isinstance(raw, dict) or "tiers" not in raw:
        raise TierError('%s: expected an object with a "tiers" list' % path)
    listed = raw["tiers"]
    if not isinstance(listed, list):
        raise TierError('%s: "tiers" must be a list, weakest tier first' % path)

    seen = set()
    custom = []
    for entry in listed:
        if not isinstance(entry, str) or not NAME_PATTERN.match(entry):
            raise TierError('%s: tier names must be lowercase identifiers, got %r'
                            % (path, entry))
        if entry in VANILLA_TOOL_TIERS:
            raise TierError('%s: %r is already a vanilla tier' % (path, entry))
        if entry in seen:
            raise TierError('%s: duplicate tier %r' % (path, entry))
        seen.add(entry)
        custom.append(entry)
    return Ladder(custom)
