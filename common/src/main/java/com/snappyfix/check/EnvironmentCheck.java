package com.snappyfix.check;

import com.snappyfix.SnappyConfig;
import com.snappyfix.SnappyFixClient;
import com.snappyfix.check.Finding.Severity;
import com.snappyfix.diag.FrameStats;
import com.snappyfix.diag.GcMonitor;
import com.snappyfix.diag.Hitch;
import com.snappyfix.diag.HitchLog;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.server.IntegratedServer;

/** Looks at your settings, Java setup, mod list and what the watchdog has measured. */
public final class EnvironmentCheck {
	private static final long GB = 1024L * 1024L * 1024L;

	private EnvironmentCheck() {
	}

	public static List<Finding> run(Minecraft mc) {
		List<Finding> out = new ArrayList<>();
		checkMods(out);
		checkMemory(out);
		checkGarbageCollector(out);
		checkSettings(mc, out);
		checkMeasurements(mc, out);
		if (out.stream().noneMatch(f -> f.severity() != Severity.TIP)) {
			out.add(0, new Finding(Severity.OK, "Nothing serious found", "Play for a while and run the check again to include stutter data.", false));
		}
		return out;
	}

	private static boolean loaded(String id) {
		return FabricLoader.getInstance().isModLoaded(id);
	}

	private static void checkMods(List<Finding> out) {
		if (loaded("optifabric")) {
			if (loaded("sodium") || loaded("iris")) {
				out.add(new Finding(Severity.PROBLEM, "OptiFine is installed together with Sodium/Iris",
					"These replace the same rendering code and fight each other. Remove OptiFine (OptiFabric); Sodium + Iris covers the same features.", false));
			} else {
				out.add(new Finding(Severity.TIP, "OptiFine is installed",
					"On Fabric, Sodium (plus Iris for shaders) is usually smoother and far more compatible with other mods.", false));
			}
		}
		Map<String, String> helpers = new HashMap<>();
		helpers.put("sodium", "Sodium (rendering, frame pacing)");
		helpers.put("lithium", "Lithium (game logic, server TPS)");
		helpers.put("ferritecore", "FerriteCore (memory use, fewer GC pauses)");
		helpers.put("modernfix", "ModernFix (general fixes)");
		List<String> missing = new ArrayList<>();
		helpers.forEach((id, label) -> {
			if (!loaded(id)) {
				missing.add(label);
			}
		});
		if (!missing.isEmpty()) {
			missing.sort(null);
			out.add(new Finding(Severity.TIP, "Optional performance mods not installed",
				"Consider: " + String.join(", ", missing) + ".", false));
		}
	}

	private static void checkMemory(List<Finding> out) {
		long max = Runtime.getRuntime().maxMemory();
		long physical = physicalMemory();
		int modCount = FabricLoader.getInstance().getAllMods().size();
		String maxText = String.format("%.1f GB", max / (double) GB);
		if (max < 3 * GB && modCount > 80) {
			out.add(new Finding(Severity.WARNING, "Only " + maxText + " of memory for " + modCount + " mods",
				"Too little memory makes Java clean up constantly, which causes freezes. Give the game 4-6 GB (-Xmx6G) in your launcher.", false));
		} else if (max < 2 * GB) {
			out.add(new Finding(Severity.WARNING, "Only " + maxText + " of memory",
				"Give the game at least 3-4 GB (-Xmx4G) in your launcher.", false));
		}
		if (physical > 0 && max > physical * 0.7) {
			out.add(new Finding(Severity.WARNING, "The game may use " + maxText + " of your " + String.format("%.0f GB", physical / (double) GB) + " of RAM",
				"Leave room for your system and graphics driver, or Windows will swap to disk and the game will hitch. Lower -Xmx.", false));
		} else if (max > 16 * GB) {
			out.add(new Finding(Severity.TIP, maxText + " of memory is more than Minecraft needs",
				"Very large amounts can make garbage-collection pauses longer. 6-10 GB is plenty for most modpacks.", false));
		}
	}

	private static long physicalMemory() {
		try {
			if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
				return os.getTotalMemorySize();
			}
		} catch (RuntimeException ignored) {
			// Not available on this JVM.
		}
		return -1;
	}

	private static void checkGarbageCollector(List<Finding> out) {
		GcMonitor gc = SnappyFixClient.gc();
		long longPauses = gc.longPauseCount();
		boolean lowPause = gc.usingZgc() || gc.usingShenandoah();
		if (!lowPause) {
			Severity severity = longPauses >= 3 ? Severity.WARNING : Severity.TIP;
			String measured = longPauses > 0 ? " Seen so far: " + longPauses + " pauses of 50 ms or more (worst " + gc.worstPauseMs() + " ms)." : "";
			out.add(new Finding(severity, "Java is using a garbage collector that can pause the game (" + String.join(", ", gc.collectorNames()) + ")",
				"Add -XX:+UseZGC to your launcher's JVM arguments. ZGC cleans up memory without freezing the game." + measured, false));
		} else if (longPauses >= 3) {
			out.add(new Finding(Severity.WARNING, longPauses + " long memory pauses even with a low-pause collector",
				"This usually means the game is running out of memory. Raise -Xmx a little, or install FerriteCore.", false));
		}
	}

	private static void checkSettings(Minecraft mc, List<Finding> out) {
		Options o = mc.options;
		boolean vsync = o.enableVsync().get();
		int fps = o.framerateLimit().get();
		if (!vsync && fps >= Options.UNLIMITED_FRAMERATE_CUTOFF && !SnappyConfig.get().adaptiveFrameCap) {
			out.add(new Finding(Severity.WARNING, "Unlimited FPS with no VSync and no cap",
				"Frame times jump around, which feels jerky even at high FPS. /snappyfix fix turns on the adaptive frame cap.", true));
		}
		if (o.prioritizeChunkUpdates().get() == PrioritizeChunkUpdates.NEARBY) {
			out.add(new Finding(Severity.WARNING, "Chunk Builder is set to \"Fully Blocking\"",
				"Every nearby block change makes the game wait for the chunk to rebuild, which causes hitches. /snappyfix fix sets it to \"Threaded\".", true));
		}
		if (o.simulationDistance().get() > 10) {
			out.add(new Finding(Severity.TIP, "Simulation distance is " + o.simulationDistance().get(),
				"In singleplayer, everything in this range is ticked every 50 ms. 8 is much lighter and you won't notice the difference. /snappyfix fix sets it to 8.", true));
		}
		if (o.renderDistance().get() > 16 && !loaded("sodium")) {
			out.add(new Finding(Severity.TIP, "Render distance " + o.renderDistance().get() + " without Sodium",
				"Vanilla struggles past 16 chunks. Lower it, or install Sodium.", false));
		}
		if (o.graphicsPreset().get() == GraphicsPreset.FABULOUS) {
			out.add(new Finding(Severity.TIP, "Graphics preset is Fabulous",
				"Fabulous adds a heavy extra rendering pass. Fancy looks nearly the same and is much lighter.", false));
		}
	}

	private static void checkMeasurements(Minecraft mc, List<Finding> out) {
		FrameStats frames = SnappyFixClient.frames();
		if (frames.count() >= 600) {
			double jitter = frames.jitter();
			if (jitter > 0.3 && !mc.options.enableVsync().get()) {
				out.add(new Finding(Severity.WARNING, String.format("Frame pacing is uneven (jitter %.0f%%)", jitter * 100),
					"Frame times vary a lot from one frame to the next. The adaptive frame cap or VSync evens this out.", !SnappyConfig.get().adaptiveFrameCap));
			}
		}
		HitchLog log = SnappyFixClient.hitches();
		List<Hitch> recent = log.since(Hitch.Kind.FRAME, 10 * 60_000L);
		recent.addAll(log.since(Hitch.Kind.SERVER_TICK, 10 * 60_000L));
		if (!recent.isEmpty()) {
			Map<String, Long> byCulprit = new HashMap<>();
			Map<String, Integer> countByCulprit = new HashMap<>();
			for (Hitch h : recent) {
				h.shares().forEach((who, ms) -> byCulprit.merge(who, ms, Long::sum));
				countByCulprit.merge(h.culprit(), 1, Integer::sum);
			}
			long totalMs = byCulprit.values().stream().mapToLong(Long::longValue).sum();
			byCulprit.entrySet().stream()
				.sorted(Map.Entry.<String, Long>comparingByValue().reversed())
				.limit(3)
				.filter(e -> e.getValue() * 5 >= totalMs) // at least 20% of the stutter time
				.forEach(e -> out.add(culpritFinding(e.getKey(), countByCulprit.getOrDefault(e.getKey(), 0), e.getValue(), totalMs)));
		}
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null && !server.isPaused()) {
			double mspt = server.getAverageTickTimeNanos() / 1e6;
			if (mspt > 45) {
				out.add(new Finding(Severity.WARNING, String.format("The world is lagging (%.0f ms per tick, limit is 50)", mspt),
					"When ticks run late, mobs and items snap or rubber-band. Lower simulation distance, add Lithium, and see /snappyfix blame for server ticks.", simulationIsHigh(mc)));
			}
		}
	}

	private static boolean simulationIsHigh(Minecraft mc) {
		return mc.options.simulationDistance().get() > 8;
	}

	private static Finding culpritFinding(String culprit, int hitchCount, long ms, long totalMs) {
		int percent = (int) (100 * ms / Math.max(1, totalMs));
		String title = culprit + " caused " + percent + "% of recent stutter time"
			+ (hitchCount > 0 ? " (main cause of " + hitchCount + " stutter" + (hitchCount == 1 ? "" : "s") + ")" : "");
		if (culprit.equals(HitchLog.GC)) {
			return new Finding(Severity.PROBLEM, title,
				"Java is pausing to free memory. Use -XX:+UseZGC, make sure -Xmx is 4-8 GB, and install FerriteCore.", false);
		}
		if (culprit.startsWith("Minecraft: chunk")) {
			return new Finding(Severity.WARNING, title,
				"Chunks are being built or generated on the main thread. Sodium (and C2ME for generation) help; a lower render distance does too.", false);
		}
		if (culprit.startsWith("Graphics driver") || culprit.startsWith("Minecraft: sending work to the GPU")) {
			return new Finding(Severity.WARNING, title,
				"Your graphics card is the bottleneck during these stutters. Update your graphics driver, lower render distance or graphics quality, and turn off shaders to test.", false);
		}
		if (culprit.startsWith("Minecraft") || culprit.startsWith("Java") || culprit.startsWith("Unknown")) {
			return new Finding(Severity.WARNING, title, "See /snappyfix blame for details.", false);
		}
		return new Finding(Severity.PROBLEM, title,
			"This mod is the most likely cause of your stutters. Update it, check its settings (heavy features like minimaps or lighting effects), or try the game without it.", false);
	}
}
