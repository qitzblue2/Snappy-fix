package com.snappyfix;

import com.snappyfix.compat.Compat;
import com.snappyfix.diag.FrameStats;
import com.snappyfix.diag.GcMonitor;
import com.snappyfix.diag.Hitch;
import com.snappyfix.diag.HitchLog;
import com.snappyfix.diag.ModIndex;
import com.snappyfix.diag.StutterWatchdog;
import com.snappyfix.smooth.AdaptiveFrameCap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SnappyFixClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("Snappy Fix");

	private static final long ALERT_COOLDOWN_MS = 10 * 60_000L;

	private static final FrameStats FRAMES = new FrameStats();
	private static final GcMonitor GC = new GcMonitor();
	private static final HitchLog HITCHES = new HitchLog();
	private static final ModIndex MODS = new ModIndex();
	private static final StutterWatchdog WATCHDOG = new StutterWatchdog(MODS, GC, FRAMES, HITCHES);
	private static final AdaptiveFrameCap ADAPTIVE = new AdaptiveFrameCap(FRAMES);

	private final Map<String, Long> lastAlert = new HashMap<>();
	private int tickCounter;

	@Override
	public void onInitializeClient() {
		SnappyConfig.load();
		GC.install();
		MODS.buildAsync();
		WATCHDOG.start();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> SnappyCommands.register(dispatcher));
		ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
		LOGGER.info("Snappy Fix ready. Type /snappyfix in game.");
	}

	private void onTick(Minecraft mc) {
		if (++tickCounter % 200 != 0 || mc.player == null || !SnappyConfig.get().chatAlerts) {
			return;
		}
		List<Hitch> lastMinute = HITCHES.since(Hitch.Kind.FRAME, 60_000L);
		lastMinute.addAll(HITCHES.since(Hitch.Kind.SERVER_TICK, 60_000L));
		if (lastMinute.size() < 5) {
			return;
		}
		Map<String, Long> byCulprit = new HashMap<>();
		long total = 0;
		for (Hitch h : lastMinute) {
			for (Map.Entry<String, Long> e : h.shares().entrySet()) {
				byCulprit.merge(e.getKey(), e.getValue(), Long::sum);
				total += e.getValue();
			}
		}
		Map.Entry<String, Long> top = byCulprit.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
		if (top == null || top.getValue() * 100 < total * 40) {
			return;
		}
		String who = top.getKey();
		boolean isGc = who.equals(HitchLog.GC);
		if (!isGc && !isModCulprit(who)) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastAlert.getOrDefault(who, 0L) < ALERT_COOLDOWN_MS) {
			return;
		}
		lastAlert.put(who, now);
		String text = isGc
			? lastMinute.size() + " stutters in the last minute, mostly Java pausing to free memory. "
			: lastMinute.size() + " stutters in the last minute, mostly while " + who + " was running. ";
		Compat.chat(mc, Component.literal("[Snappy Fix] ").withStyle(ChatFormatting.AQUA)
			.append(Component.literal(text).withStyle(ChatFormatting.YELLOW))
			.append(Component.literal("Run /snappyfix check for advice.").withStyle(ChatFormatting.GRAY)));
	}

	/** True when a culprit name is a mod rather than Minecraft itself, the driver, Java or unknown. */
	public static boolean isModCulprit(String culprit) {
		return !(culprit.startsWith("Minecraft") || culprit.startsWith("Graphics driver")
			|| culprit.startsWith("Java") || culprit.startsWith("Unknown"));
	}

	public static FrameStats frames() {
		return FRAMES;
	}

	public static GcMonitor gc() {
		return GC;
	}

	public static HitchLog hitches() {
		return HITCHES;
	}

	public static ModIndex mods() {
		return MODS;
	}

	public static StutterWatchdog watchdog() {
		return WATCHDOG;
	}

	public static AdaptiveFrameCap adaptiveCap() {
		return ADAPTIVE;
	}
}
