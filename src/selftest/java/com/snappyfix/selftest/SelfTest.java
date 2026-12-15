package com.snappyfix.selftest;

import com.snappyfix.Report;
import com.snappyfix.SnappyFixClient;
import com.snappyfix.diag.HitchLog;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.spongepowered.asm.mixin.MixinEnvironment;

/**
 * Run with ./gradlew runSelftest. Creates a test world, makes this mod deliberately stall the
 * render thread and the server thread, then checks that Snappy Fix pinned the stutters on this
 * mod. Prints SELFTEST PASS or SELFTEST FAIL and closes the game.
 */
public final class SelfTest implements ClientModInitializer {
	private static final String NAME = "Snappy Fix Selftest";
	private int titleTicks;
	private int worldTicks;
	private int stallStartTick;
	private long stallMs;
	private boolean worldRequested;
	private volatile boolean stallServer;

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			if (stallServer) {
				stallServer = false;
				busyWait(250);
			}
		});
	}

	private void tick(Minecraft mc) {
		if (mc.player == null) {
			// Any menu will do (first launch shows an accessibility screen instead of the title screen).
			if (mc.gui.overlay() == null && mc.gui.screen() != null && !worldRequested && ++titleTicks > 40) {
				worldRequested = true;
				MixinEnvironment.getCurrentEnvironment().audit();
				log("All mixins applied (audit passed). Creating test world...");
				createWorld(mc);
			}
			return;
		}
		worldTicks++;
		// Pretend someone is playing, otherwise Minecraft's AFK limiter takes over the frame cap.
		mc.getFramerateLimitTracker().onInputReceived();
		if (stallStartTick == 0) {
			// Wait until Snappy Fix has learned what a normal frame looks like.
			if (SnappyFixClient.frames().count() >= 150) {
				stallStartTick = worldTicks;
				// Make the stalls clearly longer than a normal frame, even on a slow test machine.
				stallMs = Math.max(250, 4 * SnappyFixClient.frames().medianFrameNs() / 1_000_000L);
				log("Warm-up done (median frame " + SnappyFixClient.frames().medianFrameNs() / 1_000_000L
					+ " ms). Injecting 4 frame stalls of " + stallMs + " ms and 4 server stalls of 250 ms.");
				// Also exercise the adaptive frame cap: it only acts with VSync off.
				mc.options.enableVsync().set(false);
				mc.options.framerateLimit().set(260);
			}
			return;
		}
		int t = worldTicks - stallStartTick;
		if (t >= 20 && t <= 80 && t % 20 == 0) {
			busyWait(stallMs);
		}
		if (t >= 100 && t <= 160 && t % 20 == 0) {
			stallServer = true;
		}
		if (t == 300) {
			finish(mc);
		}
	}

	private static void busyWait(long ms) {
		long end = System.nanoTime() + ms * 1_000_000L;
		long x = 0;
		while (System.nanoTime() < end) {
			x += System.nanoTime() % 7;
		}
		if (x == 42) {
			System.out.print("");
		}
	}

	private void createWorld(Minecraft mc) {
		try {
			LevelSettings settings = new LevelSettings("snappyfix selftest", GameType.CREATIVE,
				LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
			String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "snappyfix selftest", "");
			mc.createWorldOpenFlows().createFreshLevel(folder, settings, SelectWorldScreen.TEST_OPTIONS,
				WorldPresets::createNormalWorldDimensions, new TitleScreen());
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private void finish(Minecraft mc) {
		log("---- status");
		Report.status(mc).forEach(l -> log(l.text()));
		log("---- check");
		Report.check(mc).forEach(l -> log(l.text()));
		log("---- blame");
		Report.blame(10).forEach(l -> log(l.text()));
		try {
			Path file = Report.writeFile(mc);
			log("Report written to " + file);
		} catch (IOException e) {
			log("Report failed: " + e);
		}
		HitchLog.Totals mine = SnappyFixClient.hitches().ranking().stream()
			.filter(t -> t.culprit.equals(NAME)).findFirst().orElse(null);
		boolean framesOk = mine != null && mine.frameHitches >= 3;
		boolean serverOk = mine != null && mine.serverHitches >= 3;
		log("Frame stalls blamed on this mod: " + (mine == null ? 0 : mine.frameHitches) + " of 4");
		log("Server stalls blamed on this mod: " + (mine == null ? 0 : mine.serverHitches) + " of 4");
		int cap = SnappyFixClient.adaptiveCap().currentCap();
		int effective = mc.getFramerateLimitTracker().getFramerateLimit();
		boolean capOk = cap < 260 && effective == cap;
		log("Adaptive cap chose " + cap + " FPS; the game's effective limit is " + effective);
		log(framesOk && serverOk && capOk ? "SELFTEST PASS" : "SELFTEST FAIL");
		mc.stop();
	}

	private static void log(String text) {
		SnappyFixClient.LOGGER.info("[selftest] {}", text);
	}
}
