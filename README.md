# Snappy Fix

A client-side Fabric mod for Minecraft **1.21.11** and **26.4** that finds out *why* your game feels snappy or stuttery, and smooths it out.

Most "smoothness" mods speed up one part of the game. Then you add another mod, and the stutter comes back. Snappy Fix works the other way round: it **watches for stutters and tells you who caused them**. That might be a specific mod, Java's memory cleanup, your graphics card, or a setting. It also evens out frame pacing while you play.

## What it does

### 1. Stutter detective (`/snappyfix blame`)
A background watchdog notices when a frame, or a singleplayer world tick, takes much longer than normal. While the game is stuck, it repeatedly checks what code is running and works out which mod that code belongs to. Afterwards you get a ranking like:

```
Who was running during stutters (share of stutter time):
 58%  Some Minimap Mod  - main cause of 23 frame stutters
 21%  Java garbage collection (memory)
 11%  Minecraft: chunk building
  6%  Graphics driver / GPU (called from Minecraft)
```

* **Frame stutters** are hitches in what you see: the camera jumps or freezes for a moment.
* **World-tick lags** are when the singleplayer world falls behind. This is what makes mobs and items *snap* or rubber-band.
* Stutters caused by Java's garbage-collection pauses are recognised and blamed on memory, not on whatever mod happened to be running.
* If one mod keeps causing stutters, you get a short chat alert, at most once every 10 minutes per mod.

### 2. Checker (`/snappyfix check`)
This looks at your setup and tells you what to change:
* how much memory you gave the game: too little, or so much that your PC starts swapping
* which garbage collector Java uses (and suggests `-XX:+UseZGC`)
* known mod conflicts, such as OptiFine together with Sodium/Iris
* settings that cause hitches: a "Fully Blocking" chunk builder, high simulation distance, Fabulous graphics, unlimited FPS with no cap
* what was actually measured: uneven frame pacing, an overloaded world, and the mods behind recent stutters

### 3. Fixer (`/snappyfix fix`)
This applies the safe fixes automatically: Chunk Builder → Threaded, simulation distance → 8 (only if it's above 10), and it turns the adaptive frame cap on. It never changes anything you'd notice visually. Memory, Java flags and mods are only changed by you, so for those it tells you what to do.

### 4. Precise frame limiter (1.21.11)
On 1.21.11, Minecraft's own FPS limiter waits in a way the operating system often oversleeps by a millisecond or more, and by a different amount each frame. That makes capped frame rates uneven. Snappy Fix replaces it with a precise one: it sleeps for most of the wait, learns how late your system tends to wake up, and spins for the last fraction of a millisecond. Mojang switched to the same approach in 26.x, so on 26.4 there's nothing to replace.

On Windows, 1.21.11 runs without Windows' high-precision timer, so a short sleep can last up to ~16 ms. The limiter learns this and spins instead of sleeping for the part it can't trust. If it ever finds it can't keep time anyway, it hands back to Minecraft's own limiter by itself, and `/snappyfix` shows which one is in use. It works whenever there's an FPS cap: your own, or one the adaptive cap picks. Turn it off with `/snappyfix limiter off`.

### 5. Adaptive frame cap (smoother pacing)
Uneven frame times feel worse than a steady, slightly lower frame rate. An FPS that jumps between 90, 140, 70 and 160 looks jerky, while a flat 90 looks smooth. With VSync off, Snappy Fix measures how long your frames really take to work on. It then caps FPS just below what your PC can hold steadily. Where it's close enough, it uses an even fraction of your monitor's refresh rate (72 on a 144 Hz screen) so every frame stays on screen for the same time.

It never caps below 80% of what a typical frame on your PC allows. In a spiky modpack it trims a little rather than halving your FPS, and `/snappyfix` shows the numbers it's working from.

It only ever **lowers** your own FPS limit, never raises it. It stays out of the way when VSync is on, and it reacts quickly when things get heavier but slowly when they get lighter, so it doesn't see-saw.

## Commands

| Command | What it does |
| --- | --- |
| `/snappyfix` | Quick status: FPS, 1% lows, frame pacing, stutters, memory pauses, world tick time |
| `/snappyfix check` | Find problems and get advice |
| `/snappyfix fix` | Apply the safe fixes |
| `/snappyfix blame` | Which mods or parts of the game were running during stutters |
| `/snappyfix report` | Save everything to `snappyfix-report.txt` in your game folder (good for sharing when asking for help) |
| `/snappyfix adaptive on\|off` | Turn the adaptive frame cap on or off |
| `/snappyfix limiter on\|off` | Turn the precise frame limiter on or off (1.21.11) |
| `/snappyfix alerts on\|off` | Turn the chat alerts on or off |
| `/snappyfix detection on\|off` | Turn the stutter watchdog on or off |
| `/snappyfix reset` | Forget everything recorded so far |

Settings are stored in `config/snappyfix.json`.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for your Minecraft version, plus [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put the matching jar into your `mods` folder:
   * Minecraft 1.21.11 → `snappyfix-1.1.1+mc1.21.11.jar` (Java 21 or newer)
   * Minecraft 26.4 → `snappyfix-1.1.1+mc26.4.jar` (Java 25 or newer)
3. Play for a few minutes, then type `/snappyfix check`.

It's client-only, so it works on any server. Server-side lag can only be traced in singleplayer or a LAN world you host. On someone else's server, the server's own code isn't visible to your game.

## Build

You need Java 25 to run the build (it still produces a Java 21 jar for 1.21.11).

```bash
./gradlew build
```

The jars for every version end up in `build/libs/`.

### Project layout

* `common/` holds the code shared by all versions, which is almost everything.
* `versions/<minecraft version>/` holds that version's build settings, a small `Compat` class for the few calls that differ, and its frame-limiter mixin.
* `common/src/main/resources/snappyfix/areas.rules` decides which part of Minecraft a stack frame belongs to ("chunks", "entities" and so on). 1.21.11 runs with obfuscated class names, so the build applies these rules to the readable names once and ships only the resulting class → area table. The name mappings themselves are not included.

To add a version, copy a `versions/` folder, adjust its `gradle.properties` and `Compat`, and add it to the list in `settings.gradle`.

### Self-test

`src/selftest` (in `common/` and `versions/`) holds a small development-only mod. It is **not** part of the released jars. It starts the game, creates a world, deliberately stalls the render thread and the world thread from its own code, then checks:

* that Snappy Fix blamed those stutters on it
* that every mixin applied
* that the adaptive cap changed the game's frame limit
* that the precise limiter paced frames (on 1.21.11)
* that no obfuscated class names reached the report

It prints `SELFTEST PASS` or `SELFTEST FAIL` in the log.

```bash
./gradlew :mc-1.21.11:runSelftest
```

That runs it in the development setup.

```bash
./gradlew :mc-1.21.11:prodSelftest
```

That runs it against the real release jar in a launcher-like setup. Swap `1.21.11` for `26.4` to test the other version.

## Good to know

* Blame comes from sampling, so it shows who was running *during* the stutter. That's usually, but not always, the cause. If a mod shows up as "called by X", Minecraft code was doing the work at X's request.
* The watchdog costs almost nothing while frames are normal. It only takes samples while the game is actually stuck.
* It works alongside Sodium, Lithium, FerriteCore and other performance mods. It measures them; it doesn't replace them.
