#!/usr/bin/env python3
"""
script.py - Run a Python file with one random line removed.

Usage:
    python script.py <target.py> [args passed to target...]

The target file itself is never modified on disk. A copy with one
randomly-chosen line deleted is written to a temp file, which is then
executed with the same Python interpreter.
"""
import os
import random
import subprocess
import sys
import tempfile


def main():
    if len(sys.argv) < 2:
        print("Usage: python script.py <target.py> [args...]", file=sys.stderr)
        sys.exit(1)

    target_path = sys.argv[1]
    forwarded_args = sys.argv[2:]

    if not os.path.isfile(target_path):
        print(f"Error: {target_path!r} is not a file.", file=sys.stderr)
        sys.exit(1)

    with open(target_path, "r", encoding="utf-8") as f:
        lines = f.readlines()

    if not lines:
        print(f"Error: {target_path!r} is empty, nothing to remove.", file=sys.stderr)
        sys.exit(1)

    removed_index = random.randrange(len(lines))
    removed_line = lines.pop(removed_index)

    print(
        f"[script.py] Removing line {removed_index + 1}: {removed_line.rstrip()!r}",
        file=sys.stderr,
    )

    fd, tmp_path = tempfile.mkstemp(suffix=".py", prefix="mangled_")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as tmp_file:
            tmp_file.writelines(lines)

        result = subprocess.run([sys.executable, tmp_path, *forwarded_args])
        sys.exit(result.returncode)
    finally:
        os.remove(tmp_path)


if __name__ == "__main__":
    main()
