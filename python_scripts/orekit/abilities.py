"""The catalog of abilities the mod implements, and how an ore names one.

An ability is behaviour - a set bonus, a weapon that burns what it hits - and
behaviour has to be written in Java. What can be data is *which* ability an ore
has and how it is tuned, and that is what this module validates.

`abilities.json` is the one declaration both sides read. An ore may only name an
id it lists, and may only set the parameters that id declares; the same file is
copied into the mod, which checks at startup that every id in it has an
implementation in `Abilities.java`. Adding an ability is therefore two edits and
no more - an entry in the catalog, an implementation with the same id - and a
mismatch in either direction is reported rather than passed over in silence.

As with the rest of the generator, entries come out fully specified: every
default is filled in here, so the Java side reads what it is given and never has
to duplicate a defaulting rule.
"""

import json
import os
import re

ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
NAMESPACED_PATTERN = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")

# What an ability hangs off: the gear that carries it, which decides both what
# the ore must have before it can take the ability and which of the hooks on
# Ability the mod will call. "trident" wants tool.trident specifically.
TRIGGERS = {
    "worn": "armor",
    "hurt": "armor",
    "melee_hit": "tool",
    "trident": "trident",
}

PARAM_TYPES = ("id", "int", "number", "bool", "choice")


class AbilityError(Exception):
    """A bad catalog, or an ore asking for something it cannot have."""


def _keys(obj, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(obj) - set(known) if not k.startswith("_"))
    if extra:
        raise AbilityError("%s: unknown key(s): %s (known: %s)"
                           % (where, ", ".join(extra), ", ".join(sorted(known))))


# ---------------------------------------------------------------------------
# reading one parameter
# ---------------------------------------------------------------------------

def _check_id(value, where):
    if not isinstance(value, str) or not NAMESPACED_PATTERN.match(value):
        raise AbilityError("%s: expected a namespaced id like "
                           '"minecraft:water_breathing", got %r' % (where, value))
    return value


def _check_number(value, schema, where, whole):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise AbilityError("%s: expected a number, got %r" % (where, value))
    if whole and int(value) != value:
        raise AbilityError("%s: expected a whole number, got %s" % (where, value))
    low, high = schema.get("min"), schema.get("max")
    if low is not None and value < low:
        raise AbilityError("%s: %s is below the minimum %s" % (where, value, low))
    if high is not None and value > high:
        raise AbilityError("%s: %s is above the maximum %s" % (where, value, high))
    return int(value) if whole else float(value)


def _check_param(value, schema, where):
    kind = schema["type"]
    if kind == "id":
        return _check_id(value, where)
    if kind == "int":
        return _check_number(value, schema, where, True)
    if kind == "number":
        return _check_number(value, schema, where, False)
    if kind == "bool":
        if not isinstance(value, bool):
            raise AbilityError("%s: expected true or false, got %r" % (where, value))
        return value
    # choice
    if value not in schema["values"]:
        raise AbilityError("%s: must be one of %s, got %r"
                           % (where, ", ".join(schema["values"]), value))
    return value


# ---------------------------------------------------------------------------
# the catalog
# ---------------------------------------------------------------------------

class Catalog(object):
    """Every ability the mod implements, keyed by id."""

    def __init__(self, abilities, source="<none>"):
        self.abilities = abilities
        self.source = source

    def __len__(self):
        return len(self.abilities)

    @property
    def names(self):
        return sorted(self.abilities)

    def entry(self, name):
        return self.abilities[name]

    def normalize(self, entry, where):
        """Validate one ability an ore asked for, filling in every default.

        Parameters are written flat in an ore definition - it reads better that
        way - and come back split from the id, so the mod can hand them to the
        implementation without knowing what any of them mean.
        """
        if isinstance(entry, str):
            entry = {"ability": entry}
        if not isinstance(entry, dict):
            raise AbilityError('%s: expected an ability id or {"ability": id, ...}'
                               % where)
        name = entry.get("ability")
        if not isinstance(name, str) or not ID_PATTERN.match(name):
            raise AbilityError('%s: "ability" must be an ability id, got %r'
                               % (where, name))
        if name not in self.abilities:
            raise AbilityError("%s: no ability called %r is implemented "
                               "(%s knows: %s)"
                               % (where, name, os.path.basename(self.source),
                                  ", ".join(self.names) or "nothing"))

        declared = self.abilities[name]["params"]
        _keys(entry, ["ability"] + list(declared), "%s (%s)" % (where, name))

        params = {}
        for key, schema in sorted(declared.items()):
            pw = "%s: %s.%s" % (where, name, key)
            if key in entry:
                params[key] = _check_param(entry[key], schema, pw)
            elif "default" in schema:
                params[key] = schema["default"]
            else:
                raise AbilityError('%s: %r needs "%s" (%s)'
                                   % (where, name, key,
                                      schema.get("doc", schema["type"])))

        return {
            "ability": name,
            # copied out of the catalog so the mod can dispatch an ability
            # without keeping a second table of ids to triggers
            "trigger": self.abilities[name]["trigger"],
            "params": params,
        }


def _check_catalog(raw, source):
    if not isinstance(raw, dict):
        raise AbilityError("%s: expected a JSON object" % source)
    _keys(raw, ("_comment", "abilities"), source)
    listed = raw.get("abilities", {})
    if not isinstance(listed, dict):
        raise AbilityError('%s: "abilities" must be an object of id -> ability'
                           % source)

    abilities = {}
    for name, entry in sorted(listed.items()):
        where = "%s: %s" % (source, name)
        if not ID_PATTERN.match(name):
            raise AbilityError("%s: ability ids are lowercase names like "
                               '"set_effect"' % where)
        if not isinstance(entry, dict):
            raise AbilityError("%s: expected an object" % where)
        _keys(entry, ("trigger", "summary", "tooltip", "tooltip_args",
                      "notes", "item_swap", "params"), where)
        for key in ("trigger", "summary", "tooltip"):
            if not isinstance(entry.get(key), str) or not entry[key]:
                raise AbilityError('%s: "%s" must be a non-empty string'
                                   % (where, key))
        if entry["trigger"] not in TRIGGERS:
            raise AbilityError('%s: "trigger" must be one of %s, got %r'
                               % (where, ", ".join(sorted(TRIGGERS)),
                                  entry["trigger"]))

        notes = entry.get("notes", {})
        if not isinstance(notes, dict):
            raise AbilityError('%s: "notes" must be an object of name -> line'
                               % where)
        for key, text in sorted(notes.items()):
            if not ID_PATTERN.match(key) or not isinstance(text, str) or not text:
                raise AbilityError('%s.notes: %r must be a lowercase name with a '
                                   "non-empty line" % (where, key))

        swap = entry.get("item_swap")
        if swap is not None:
            sw = "%s.item_swap" % where
            if not isinstance(swap, dict):
                raise AbilityError("%s: expected an object" % sw)
            _keys(swap, ("component", "texture", "suffix", "doc"), sw)
            _check_id(swap.get("component"), "%s.component" % sw)
            for key in ("texture", "suffix"):
                if not ID_PATTERN.match(str(swap.get(key, ""))):
                    raise AbilityError('%s: "%s" must be a lowercase name, got %r'
                                       % (sw, key, swap.get(key)))

        params = entry.get("params", {})
        if not isinstance(params, dict):
            raise AbilityError('%s: "params" must be an object' % where)
        for key, schema in sorted(params.items()):
            pw = "%s.%s" % (where, key)
            if not ID_PATTERN.match(key):
                raise AbilityError("%s: parameter names are lowercase names" % pw)
            if not isinstance(schema, dict):
                raise AbilityError("%s: expected an object" % pw)
            _keys(schema, ("type", "default", "min", "max", "values", "doc"), pw)
            if schema.get("type") not in PARAM_TYPES:
                raise AbilityError('%s: "type" must be one of %s, got %r'
                                   % (pw, ", ".join(PARAM_TYPES),
                                      schema.get("type")))
            if schema["type"] == "choice":
                values = schema.get("values")
                if not isinstance(values, list) or not values:
                    raise AbilityError('%s: a choice needs a non-empty "values" '
                                       "list" % pw)
            # a default has to survive the rules it is a default for
            if "default" in schema:
                _check_param(schema["default"], schema, "%s: default" % pw)

        abilities[name] = {
            "trigger": entry["trigger"],
            "summary": entry["summary"],
            "tooltip": entry["tooltip"],
            "notes": notes,
            "item_swap": swap,
            "params": params,
        }
    return abilities


def load(path):
    """Read the catalog. A missing file means no abilities, not an error."""
    if not os.path.isfile(path):
        return Catalog({}, path)
    with open(path, "r") as handle:
        try:
            raw = json.load(handle)
        except ValueError as exc:
            raise AbilityError("%s: invalid JSON (%s)" % (path, exc))
    return Catalog(_check_catalog(raw, path), path)
