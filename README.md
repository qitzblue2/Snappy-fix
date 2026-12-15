# Snappy Fix

A client-side Fabric mod for Minecraft **26.4** that finds out *why* your game feels snappy or stuttery, and smooths it out.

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

### 4. Adaptive frame cap (smoother pacing)
Uneven frame times feel worse than a steady, slightly lower frame rate. An FPS that jumps between 90, 140, 70 and 160 looks jerky, while a flat 90 looks smooth. With VSync off, Snappy Fix measures how long your frames really take to work on. It then caps FPS just below what your PC can hold steadily. Where it's close enough, it uses an even fraction of your monitor's refresh rate (72 on a 144 Hz screen) so every frame stays on screen for the same time.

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
| `/snappyfix alerts on\|off` | Turn the chat alerts on or off |
| `/snappyfix detection on\|off` | Turn the stutter watchdog on or off |
| `/snappyfix reset` | Forget everything recorded so far |

Settings are stored in `config/snappyfix.json`.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.4, plus [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put `snappyfix-1.0.0.jar` into your `mods` folder.
3. Play for a few minutes, then type `/snappyfix check`.

It's client-only, so it works on any server. Server-side lag can only be traced in singleplayer or a LAN world you host. On someone else's server, the server's own code isn't visible to your game.

## Build

You need Java 25.

```bash
./gradlew build
```

The jar ends up in `build/libs/`.

### Self-test

`src/selftest` holds a small development-only mod. It is **not** part of the released jar.

```bash
./gradlew runSelftest
```

It starts the game, creates a world, deliberately stalls the render thread and the world thread from its own code, and checks three things: that Snappy Fix blames those stutters on it, that all mixins apply, and that the adaptive cap actually changes the game's frame limit. It prints `SELFTEST PASS` or `SELFTEST FAIL` in the log.

## Good to know

* Blame comes from sampling, so it shows who was running *during* the stutter. That's usually, but not always, the cause. If a mod shows up as "called by X", Minecraft code was doing the work at X's request.
* The watchdog costs almost nothing while frames are normal. It only takes samples while the game is actually stuck.
* It works alongside Sodium, Lithium, FerriteCore and other performance mods. It measures them; it doesn't replace them.
