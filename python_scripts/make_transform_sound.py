"""Synthesize the transformation sound: a surge of energy, no voice.

Usage: python make_transform_sound.py [preview.png]

Writes minecraftMod/.../sounds/transform.ogg, played by transform/Transformation
on transforming. Mono, as Minecraft only places mono sounds in the world.
Needs numpy and soundfile (pip install numpy soundfile), unlike the rest of
the generator; it is run by hand, not by generate_ore_mod.py.

The shape, over about 2.6 seconds:
  0.0-1.5  a rumble and a hum swell together, the hum's pitch climbing, a
           thin whine rising over them and crackle getting denser
  1.5      the burst: a rush of noise and a drop into a deep boom
  1.5-2.6  the hum holds, crackling, and dies away
Each run is the same: the noise is seeded.

The preview, if asked for, is a spectrogram (time across, pitch up).
"""
import os
import sys

import numpy as np
import soundfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
OUT = os.path.join(HERE, "..", "minecraftMod", "src", "main", "resources", "assets",
                   "hillysillymod", "sounds", "transform.ogg")

RATE = 44100
LENGTH = 2.6
BURST = 1.5

rng = np.random.default_rng(7)
t = np.arange(int(RATE * LENGTH)) / RATE


def lowpass(x, cutoff):
    """One-pole low-pass, cutoff in Hz (scalar or per sample)."""
    a = np.exp(-2.0 * np.pi * np.broadcast_to(cutoff, x.shape) / RATE)
    y = np.empty_like(x)
    acc = 0.0
    for i in range(len(x)):
        acc = a[i] * acc + (1.0 - a[i]) * x[i]
        y[i] = acc
    return y


def phase(freq):
    """Phase of a tone whose frequency changes over time."""
    return 2.0 * np.pi * np.cumsum(freq) / RATE


def smooth(x, edge0, edge1):
    s = np.clip((x - edge0) / (edge1 - edge0), 0.0, 1.0)
    return s * s * (3 - 2 * s)


build = smooth(t, 0.0, BURST)                    # 0 -> 1 up to the burst
after = np.clip(t - BURST, 0.0, None)
tail = np.where(t < BURST, 1.0, np.exp(-after * 2.2))

# the rumble: low noise, opening up as it builds
rumble = lowpass(rng.standard_normal(len(t)), 60.0 + 260.0 * build)
rumble = rumble / np.max(np.abs(rumble))
rumble *= (0.15 + 0.85 * build) * tail

# the hum: a buzzing chord whose pitch climbs, with a slow waver
base = 48.0 + 52.0 * build + 3.0 * np.sin(2 * np.pi * 5.5 * t)
hum = np.zeros_like(t)
for k, amp in ((1, 1.0), (2, 0.55), (3, 0.35), (4, 0.22), (5, 0.15), (7, 0.08)):
    hum += amp * np.sin(k * phase(base))
hum += 0.5 * np.sin(phase(base * 1.498))         # a fifth above, for weight
hum = hum / np.max(np.abs(hum))
hum *= (0.1 + 0.9 * build) * np.where(t < BURST, 1.0, 0.35 + 0.65 * np.exp(-after * 1.6))

# the whine: thin and high, rising, gone at the burst
whine_f = 300.0 + 1300.0 * build ** 2
whine = np.sin(phase(whine_f)) * 0.5 + np.sin(phase(whine_f * 2.01)) * 0.2
whine *= build ** 2 * (t < BURST) * 0.35

# crackle: sparse sharp clicks, denser as it builds
density = 30.0 + 400.0 * build * tail
clicks = (rng.random(len(t)) < density / RATE).astype(float)
clicks *= rng.choice([-1.0, 1.0], len(t)) * (0.3 + 0.7 * rng.random(len(t)))
kernel = np.exp(-np.arange(int(RATE * 0.004)) / (RATE * 0.0008))
crackle = np.convolve(clicks, kernel)[:len(t)]
crackle = crackle - lowpass(crackle, 1500.0)     # keep it bright
crackle = crackle / np.max(np.abs(crackle)) * (0.2 + 0.5 * build) * tail

# the burst: a rush of bright noise and a falling boom
burst_env = np.exp(-after * 6.0) * (t >= BURST)
rush = rng.standard_normal(len(t))
rush = (rush - lowpass(rush, 800.0)) * burst_env
boom_f = 90.0 * np.exp(-after * 3.0) + 30.0
boom = np.sin(phase(boom_f)) * np.exp(-after * 3.5) * (t >= BURST)

mix = (0.55 * rumble + 0.45 * hum + 0.18 * whine + 0.25 * crackle
       + 0.35 * rush / max(1e-9, np.max(np.abs(rush))) + 0.7 * boom)
fade_in = smooth(t, 0.0, 0.05)
fade_out = 1.0 - smooth(t, LENGTH - 0.25, LENGTH)
mix *= fade_in * fade_out
mix = np.tanh(mix * 1.6)                          # a little grit, and no clipping
mix = mix / np.max(np.abs(mix)) * 0.9

os.makedirs(os.path.dirname(OUT), exist_ok=True)
soundfile.write(OUT, mix.astype(np.float32), RATE, format="OGG", subtype="VORBIS")
print("wrote", os.path.normpath(OUT), "%.2fs" % LENGTH)

if len(sys.argv) > 1:
    from orekit.png import encode_png
    window, hop, rows = 2048, 441, 128
    frames = range(0, len(mix) - window, hop)
    spec = np.array([np.abs(np.fft.rfft(mix[i:i + window] * np.hanning(window))) for i in frames]).T
    freqs = np.fft.rfftfreq(window, 1.0 / RATE)
    # log-spaced rows, 30 Hz to 8 kHz
    edges = np.geomspace(30.0, 8000.0, rows + 1)
    img = np.array([spec[(freqs >= lo) & (freqs < hi)].mean(axis=0) if np.any((freqs >= lo) & (freqs < hi))
                    else np.zeros(spec.shape[1]) for lo, hi in zip(edges[:-1], edges[1:])])
    img = 20 * np.log10(img + 1e-6)
    img = np.clip((img - (img.max() - 70)) / 70, 0, 1)[::-1]
    pixels = [[(int(255 * v), int(180 * v ** 2), int(255 * (1 - v) * v * 2), 255) for v in row]
              for row in np.repeat(img, 2, axis=0)]
    with open(sys.argv[1], "wb") as f:
        f.write(encode_png(pixels))
