# 16x16 ore texture generator

`generate_ores.py` turns JSON ore definitions into 16x16 RGBA PNG textures.
Pure stdlib — the PNGs are encoded with `zlib`, so there is nothing to install.

```
python generate_ores.py                              # ores/ -> out/
python generate_ores.py ores --scale 16 --sheet out/preview.png
python generate_ores.py ores/diamond_ore.json -o textures
python generate_ores.py ores/gold_ore.json --variants 4
python generate_ores.py --list-backgrounds
```

| flag | meaning |
| --- | --- |
| `-o, --out DIR` | output directory (default `out`) |
| `--scale N` | also write an `name@Nx.png` upscaled copy for viewing |
| `--variants N` | render N re-seeded variants as `name_v1.png` … |
| `--sheet PATH` | write a contact sheet of every texture rendered |
| `--list-backgrounds` | print the built-in rock presets |

Rendering is deterministic: the same JSON always produces byte-identical PNGs.

## JSON format

The heart of a definition is **three ore colors**. The rock behind them uses the
same three-color model, so a full ore is six colors plus a few shape knobs.

```json
{
  "name": "diamond_ore",
  "colors": {
    "highlight": "#9BF6EC",
    "base": "#4AE0D2",
    "shadow": "#2E9C96"
  },
  "background": "stone",
  "clusters": 3,
  "cluster_size": 5,
  "sparkle": true,
  "grain": 8,
  "seed": 1901
}
```

| key | required | default | meaning |
| --- | --- | --- | --- |
| `colors.highlight` | yes | — | lit top-left edge of each blob |
| `colors.base` | yes | — | body of the blob |
| `colors.shadow` | yes | — | shaded bottom-right edge |
| `name` | no | JSON filename | output filename stem |
| `background` | no | `"stone"` | preset name, or an inline object with the same three keys |
| `clusters` | no | `4` | number of ore blobs, 1–8 |
| `cluster_size` | no | `6` | target pixels per blob, 1–40 |
| `sparkle` | no | `false` | adds a bright glint pixel to each blob (gems) |
| `grain` | no | `8` | per-pixel brightness noise on the rock, 0–40 |
| `tileable` | no | `true` | wraps blobs *and* rock noise so the texture tiles seamlessly |
| `seed` | no | derived from `name` | integer seed for the layout |

Colors accept `#rgb`, `#rrggbb`, `#rrggbbaa`, or `[r, g, b]` / `[r, g, b, a]`.

Built-in `background` presets: `stone`, `deepslate`, `netherrack`, `end_stone`,
`blackstone`, `basalt`, `sandstone`, `tuff`. Anything else goes inline:

```json
"background": { "highlight": "#7A6A55", "base": "#63543F", "shadow": "#4A3D2C" }
```

One file may also hold several ores, as a bare list or under an `"ores"` key:

```json
{ "ores": [ { "name": "ruby_ore", "colors": { ... } },
            { "name": "sapphire_ore", "colors": { ... } } ] }
```

## How a texture is drawn

1. **Rock** — two octaves of value noise are thresholded into the background's
   three tones, then jittered per pixel by `grain`.
2. **Blobs** — `clusters` seed pixels are scattered at least 4px apart, and each
   grows to `cluster_size` pixels by repeatedly taking the neighbor that already
   touches the blob on the most sides, which keeps clumps round rather than wormy.
3. **Shading** — inside a blob, a pixel exposed on its top/left gets `highlight`,
   one exposed on its bottom/right gets `shadow`, everything else gets `base`.
   With `sparkle`, the blob's topmost pixel becomes a half-white glint.

## Example definitions

`ores/` ships with coal, iron, copper, gold, redstone, lapis, emerald, diamond,
deepslate diamond, nether quartz, and an end-stone amethyst — the last three show
off non-stone backgrounds.
