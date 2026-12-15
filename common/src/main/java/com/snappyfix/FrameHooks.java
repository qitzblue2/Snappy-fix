package com.snappyfix;

import com.snappyfix.compat.Compat;
import com.snappyfix.diag.StutterWatchdog;
import net.minecraft.client.Minecraft;

/** Called from the mixins on the render thread at fixed points of every frame. */
public final class FrameHooks {
	private static long frameStartNs;
	private static long lastFrameEndNs;
	private static long limiterStartNs;
	private static long limiterNs;
	private static boolean inGame;

	private FrameHooks() {
	}

	public static void frameStart(Minecraft mc) {
		frameStartNs = System.nanoTime();
		limiterNs = 0;
		// Loading screens and the title screen are allowed to be slow; only watch real gameplay.
		inGame = mc.level != null && !Compat.loadingOverlayShown(mc);
		StutterWatchdog.Watch watch = SnappyFixClient.watchdog().render;
		if (inGame) {
			watch.begin();
		} else {
			watch.cancel();
		}
	}

	public static void limiterStart() {
		limiterStartNs = System.nanoTime();
		SnappyFixClient.watchdog().render.setWaiting(true);
	}

	public static void limiterEnd() {
		limiterNs += System.nanoTime() - limiterStartNs;
		SnappyFixClient.watchdog().render.setWaiting(false);
	}

	public static void frameEnd() {
		long now = System.nanoTime();
		long workNs = (now - frameStartNs) - limiterNs;
		if (lastFrameEndNs != 0 && inGame) {
			SnappyFixClient.frames().record(now - lastFrameEndNs, workNs);
		}
		lastFrameEndNs = now;
		StutterWatchdog.Watch watch = SnappyFixClient.watchdog().render;
		if (inGame) {
			watch.end(workNs);
		} else {
			watch.cancel();
		}
	}
}
