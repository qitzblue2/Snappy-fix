package com.snappyfix;

import com.snappyfix.check.EnvironmentCheck;
import com.snappyfix.compat.Compat;
import com.snappyfix.check.Finding;
import com.snappyfix.diag.FrameStats;
import com.snappyfix.diag.GcMonitor;
import com.snappyfix.diag.Hitch;
import com.snappyfix.diag.HitchLog;
import com.snappyfix.smooth.AdaptiveFrameCap;
import com.snappyfix.smooth.PreciseFrameLimiter;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.server.IntegratedServer;

/** Builds the text shown in chat and written to snappyfix-report.txt. */
public final class Report {
	public record Line(ChatFormatting color, String text) {
	}

	private Report() {
	}

	public static List<Line> status(Minecraft mc) {
		List<Line> out = new ArrayList<>();
		FrameStats f = SnappyFixClient.frames();
		GcMonitor gc = SnappyFixClient.gc();
		HitchLog log = SnappyFixClient.hitches();
		if (f.count() < 60) {
			out.add(new Line(ChatFormatting.GRAY, "Not enough frames recorded yet - play for a few seconds."));
		} else {
			out.add(new Line(ChatFormatting.WHITE, String.format("FPS: %.0f average, %.0f at the 1%% low", f.averageFps(), f.onePercentLowFps())));
			double jitter = f.jitter();
			ChatFormatting jitterColor = jitter > 0.3 ? ChatFormatting.RED : jitter > 0.15 ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
			String feel = jitter > 0.3 ? "jerky" : jitter > 0.15 ? "slightly uneven" : "smooth";
			out.add(new Line(jitterColor, String.format("Frame pacing: %s (jitter %.0f%%)", feel, jitter * 100)));
		}
		int cap = SnappyFixClient.adaptiveCap().currentCap();
		if (!SnappyConfig.get().adaptiveFrameCap) {
			out.add(new Line(ChatFormatting.GRAY, "Adaptive frame cap: off"));
		} else if (mc.options.enableVsync().get()) {
			out.add(new Line(ChatFormatting.GRAY, "Adaptive frame cap: on standby (VSync is pacing frames)"));
		} else if (cap >= Options.UNLIMITED_FRAMERATE_CUTOFF) {
			out.add(new Line(ChatFormatting.GRAY, "Adaptive frame cap: on, not limiting (your PC keeps up)"));
		} else {
			float hz = SnappyFixClient.adaptiveCap().monitorRefreshRate();
			AdaptiveFrameCap adaptive = SnappyFixClient.adaptiveCap();
			out.add(new Line(ChatFormatting.AQUA, "Adaptive frame cap: holding " + cap + " FPS" + (hz > 0 ? String.format(" (monitor %.0f Hz)", hz) : "")));
			out.add(new Line(ChatFormatting.GRAY, String.format("    Your PC: about %.0f FPS on a typical frame, %.0f on the slowest 10%%. Turn off with /snappyfix adaptive off.",
				adaptive.typicalFps(), adaptive.steadyFps())));
		}
		if (Compat.REPLACES_FRAME_LIMITER) {
			String limiter = !SnappyConfig.get().preciseFrameLimiter ? "off"
				: !PreciseFrameLimiter.isHealthy() ? "paused (it couldn't keep time on this system, so Minecraft's own limiter is used)"
				: String.format("on (system oversleeps ~%.1f ms; spins for the rest)", PreciseFrameLimiter.learnedOversleepMs());
			out.add(new Line(ChatFormatting.GRAY, "Precise frame limiter: " + limiter
				+ (mc.getFramerateLimitTracker().getFramerateLimit() >= Options.UNLIMITED_FRAMERATE_CUTOFF
					? " (idle: it works once there's an FPS cap - yours, or one the adaptive cap picks)" : "")));
		}
		out.add(new Line(ChatFormatting.WHITE, "Stutters this session: " + log.frameHitches() + " frames, " + log.serverHitches() + " world ticks"));
		out.add(new Line(gc.longPauseCount() > 0 ? ChatFormatting.YELLOW : ChatFormatting.WHITE,
			"Memory pauses: " + gc.pauseCount() + " (" + gc.longPauseCount() + " over 50 ms, worst " + gc.worstPauseMs() + " ms)"));
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null) {
			double mspt = server.getAverageTickTimeNanos() / 1e6;
			out.add(new Line(mspt > 45 ? ChatFormatting.RED : ChatFormatting.WHITE,
				String.format("World tick time: %.1f ms (limit 50 - above that, mobs snap)", mspt)));
		}
		return out;
	}

	public static List<Line> check(Minecraft mc) {
		List<Line> out = new ArrayList<>();
		for (Finding finding : EnvironmentCheck.run(mc)) {
			ChatFormatting color = switch (finding.severity()) {
				case PROBLEM -> ChatFormatting.RED;
				case WARNING -> ChatFormatting.YELLOW;
				case TIP -> ChatFormatting.AQUA;
				case OK -> ChatFormatting.GREEN;
			};
			out.add(new Line(color, "[" + finding.severity().icon + "] " + finding.title() + (finding.autoFix() ? " (fixable)" : "")));
			out.add(new Line(ChatFormatting.GRAY, "    " + finding.advice()));
		}
		return out;
	}

	public static List<Line> blame(int max) {
		List<Line> out = new ArrayList<>();
		HitchLog log = SnappyFixClient.hitches();
		List<HitchLog.Totals> ranking = log.ranking();
		if (ranking.isEmpty()) {
			out.add(new Line(ChatFormatting.GREEN, "No stutters recorded yet."));
			if (!SnappyFixClient.mods().isReady()) {
				out.add(new Line(ChatFormatting.GRAY, "(Still indexing your mods.)"));
			}
			return out;
		}
		long total = ranking.stream().mapToLong(t -> t.ms).sum();
		out.add(new Line(ChatFormatting.WHITE, "Who was running during stutters (share of stutter time):"));
		for (HitchLog.Totals t : ranking.subList(0, Math.min(max, ranking.size()))) {
			int percent = (int) Math.round(100.0 * t.ms / Math.max(1, total));
			ChatFormatting color = SnappyFixClient.isModCulprit(t.culprit) ? ChatFormatting.GOLD : ChatFormatting.GRAY;
			StringBuilder line = new StringBuilder().append(String.format("%3d%%  %s", percent, t.culprit));
			if (t.hitches() > 0) {
				line.append("  - main cause of ");
				if (t.frameHitches > 0) {
					line.append(t.frameHitches).append(" frame stutter").append(t.frameHitches == 1 ? "" : "s");
				}
				if (t.serverHitches > 0) {
					line.append(t.frameHitches > 0 ? ", " : "").append(t.serverHitches).append(" world-tick lag").append(t.serverHitches == 1 ? "" : "s");
				}
			}
			out.add(new Line(color, line.toString()));
		}
		List<Hitch> recent = log.recent(5);
		if (!recent.isEmpty()) {
			out.add(new Line(ChatFormatting.WHITE, "Latest stutters:"));
			SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss");
			for (int i = recent.size() - 1; i >= 0; i--) {
				Hitch h = recent.get(i);
				out.add(new Line(ChatFormatting.GRAY, String.format("  %s  %d ms %s - %s%s", time.format(new Date(h.timeMs())),
					h.durationMs(), h.kind().label, h.culprit(), h.gcMs() > 0 && !h.culprit().equals(HitchLog.GC) ? " (+" + h.gcMs() + " ms GC)" : "")));
			}
		}
		return out;
	}

	/** Writes everything to snappyfix-report.txt in the game folder, to read or share. */
	public static Path writeFile(Minecraft mc) throws IOException {
		List<String> text = new ArrayList<>();
		text.add("Snappy Fix report - " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
		text.add("");
		text.add("== Status");
		status(mc).forEach(l -> text.add(l.text()));
		text.add("");
		text.add("== Check");
		check(mc).forEach(l -> text.add(l.text()));
		text.add("");
		text.add("== Stutter blame");
		blame(30).forEach(l -> text.add(l.text()));
		text.add("");
		text.add("== Recent stutters (newest last)");
		for (Hitch h : SnappyFixClient.hitches().recent(100)) {
			String shares = h.shares().entrySet().stream()
				.sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
				.map(e -> e.getKey() + " " + e.getValue() + "ms")
				.collect(Collectors.joining(", "));
			text.add(String.format("%tT  %4d ms  %-12s  %s", new Date(h.timeMs()), h.durationMs(), h.kind().label, shares));
		}
		text.add("");
		text.add("== Java");
		text.add("Java " + Runtime.version() + ", max memory " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB, CPU threads " + Runtime.getRuntime().availableProcessors());
		text.add("Garbage collectors: " + String.join(", ", SnappyFixClient.gc().collectorNames()));
		// Only memory/GC flags: other arguments can contain folder paths with your user name.
		text.add("JVM flags: " + ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
			.filter(a -> a.startsWith("-X") && !a.contains("/") && !a.contains("\\"))
			.collect(Collectors.joining(" ")));
		text.add("");
		text.add("== Mods");
		FabricLoader.getInstance().getAllMods().stream()
			.filter(m -> m.getContainingMod().isEmpty())
			.map(ModContainer::getMetadata)
			.sorted(Comparator.comparing(m -> m.getName().toLowerCase()))
			.forEach(m -> text.add(m.getName() + " (" + m.getId() + ") " + m.getVersion().getFriendlyString()));
		Path file = mc.gameDirectory.toPath().resolve("snappyfix-report.txt");
		Files.write(file, text);
		return file;
	}
}
