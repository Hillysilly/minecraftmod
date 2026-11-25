"""Audit build/libs/hillysillymod-1.0.0.jar for completeness.

Worth running after every `gradlew build`. processResources under OneDrive
intermittently writes an incomplete resource tree, and an incomplete jar is
silent: no error at build time and none at load time either - the mod just
comes up with missing textures, or without a loot modifier, which looks
exactly like a bug in the thing you last changed.

Usage: python checkjar.py
"""
import hashlib
import io
import os
import sys
import zipfile

JAR = "build/libs/hillysillymod-1.0.0.jar"
SRC = "src/main/resources"

# What a complete build looked like on 2026-09-21. These only ever go up.
FLOOR = {
    "assets/hillysillymod/textures/": 469,
    "assets/hillysillymod/models/": 396,
    "data/hillysillymod/": 585,
    "com/hillysilly/": 204,
}

if not os.path.exists(JAR):
    sys.exit("no jar at %s - run ./gradlew build first" % JAR)

z = zipfile.ZipFile(JAR)
names = [n for n in z.namelist() if not n.endswith("/")]
bad = False

for prefix, floor in sorted(FLOOR.items()):
    n = sum(1 for e in names if e.startswith(prefix))
    short = n < floor
    bad = bad or short
    print("%-32s %5d %s" % (prefix, n, "<-- SHORT of %d" % floor if short else "ok"))

for meta in ("META-INF/mods.toml", "META-INF/MANIFEST.MF"):
    if meta not in names:
        print("MISSING %s" % meta)
        bad = True

# Every resource on disk should be in the jar, byte for byte. This is the
# check that actually catches a partial sync rather than inferring it.
missing = mismatched = 0
for root, _, files in os.walk(SRC):
    for f in files:
        path = os.path.join(root, f)
        entry = os.path.relpath(path, SRC).replace("\\", "/")
        try:
            jarred = z.read(entry)
        except KeyError:
            print("NOT IN JAR: %s" % entry)
            missing += 1
            continue
        if hashlib.sha256(jarred).digest() != hashlib.sha256(
                io.open(path, "rb").read()).digest():
            print("DIFFERS:    %s" % entry)
            mismatched += 1

if missing or mismatched:
    print("%d resource(s) missing, %d differing" % (missing, mismatched))
    bad = True

print("INCOMPLETE - delete build/ and rebuild" if bad
      else "jar is complete: every source resource present and identical")
sys.exit(1 if bad else 0)
