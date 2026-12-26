# Building and running: known traps

[agentinstructions](../README.md) / [engineering](README.md) / build-and-run

Class output that disappears, headless server habits, and console commands that throw.

## VS Code wiped the classes; the game crashed on exit (2026-11-01)

- **Symptom:** `NoClassDefFoundError: com/hillysilly/hillysillymod/hub/HubNetworks`
  from `CombatDrone.stowAll` on server stop, the same as the 2026-10-31 crash.
  `build/sourceSets/main` held 0 classes, every class dir with mtime 21:11:52.
- **Cause:** VS Code's Java extension (JDT). ForgeGradle's eclipse model gives
  it `build/sourceSets/main` as its output folder, the folder the game runs
  from. Source edits set off a full JDT rebuild. That scrubs the folder, then
  dies in Forge's `eventbus-validator` annotation processor, which needs javac
  (`IllegalArgumentException` at `Trees.instance`; see the JDT `.log`,
  21:11:53). The game is left with no classes.
- **Fix:** `build.gradle` now remaps the eclipse source and default outputs to
  `bin/...` in an `afterEvaluate` `whenMerged`. Checked with
  `gradlew eclipseClasspath` in a copy: output is `bin/sourceSets/main`. Then
  a plain `gradlew classes` restored 388 classes / 684 data / 1455 assets.
- **Still to do:** VS Code needs "Java: Reload Projects" (or a clean of the
  language-server workspace) before it uses the new folder.

## A broken build mid-work (2026-10-31)

While these were half-written,
`Transformation` already named `TransformationContent.KI_BEAM`, which did not
exist yet. A build from IntelliJ's Gradle daemon failed on it and left
`build/sourceSets/main` with no classes at all (and data at 601 of 671), and
the running game hit `ClassNotFoundException: JarvisSuitScreen$FightSlider`
the first time that class was needed. Finishing the code and a plain
`gradlew classes` restored everything. Lesson: a multi-file change leaves the
source uncompilable in between, and the user may build at any moment.

## Console commands throw on the dedicated server (open)

Every command typed into the server console - `list`, `stop`, anything - fails
with `An unexpected error occurred while trying to execute that command`, and
the stack trace is swallowed because the log4j `DebugFile` appender throws
`AppenderLoggingException: Could not initialize class io.netty.channel.*.Native`
while trying to render it. The command sometimes half-runs first (`stop` saves
the world and then reports the error).

Not a Deep Sea problem, but it means no `/debug start`, no `/forceload` and no
`/locate` while chasing one. `jstack` on the running JVM turned out to be the
better tool anyway, and is what finally answered this.
