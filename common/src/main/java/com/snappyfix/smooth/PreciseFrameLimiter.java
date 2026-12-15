package com.snappyfix.smooth;

import com.snappyfix.SnappyFixClient;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongConsumer;

/**
 * A frame limiter that hits its target time precisely.
 *
 * <p>Sleeping is cheap but imprecise: the OS often wakes you up late, by a different amount each
 * frame, so frames come out uneven. This sleeps for the part of the wait it can trust, learns how
 * late the OS tends to wake it, and spins for the rest so the frame is released right on time.
 *
 * <p>How late "late" is depends on the system. Without a high-resolution timer, Windows can
 * oversleep by up to ~16 ms, longer than a whole frame at 120 FPS. The learned oversleep is
 * therefore not capped low: on such a system the limiter simply spins instead of sleeping. As a
 * safety net it checks its own accuracy and hands back to Minecraft's limiter if it keeps
 * releasing frames late.
 */
public final class PreciseFrameLimiter {
	private static final long SPIN_MARGIN_NS = 500_000L;
	private static final long YIELD_ABOVE_NS = 1_000_000L;
	private static final long MAX_LEARNED_OVERSHOOT_NS = 20_000_000L;
	private static final long IGNORE_OVERSHOOT_ABOVE_NS = 50_000_000L;
	/** Give up if frames are released this late on average... */
	private static final long UNHEALTHY_LATENESS_NS = 1_500_000L;
	/** ...after at least this many frames. */
	private static final int CHECK_AFTER_FRAMES = 240;

	private static long lastFrameNs = System.nanoTime();
	private static long learnedOvershootNs;
	private static double averageLatenessNs;
	private static int lastFps;
	private static long framesLimited;
	private static boolean unhealthy;
	/** How to sleep; replaceable so tests can simulate a coarse OS timer. */
	static LongConsumer sleeper = LockSupport::parkNanos;

	private PreciseFrameLimiter() {
	}

	/** False once the limiter found it can't keep time on this system. */
	public static boolean isHealthy() {
		return !unhealthy;
	}

	/** Waits until it's time for the next frame at the given frame rate. Render thread only. */
	public static void waitForNextFrame(int fps) {
		if (fps != lastFps) {
			lastFps = fps;
			averageLatenessNs = 0;
		}
		long targetNs = lastFrameNs + 1_000_000_000L / Math.max(1, fps);
		// A frame that is already late (slow to render) says nothing about the limiter's accuracy.
		boolean waited = targetNs - System.nanoTime() > 0;
		long remaining;
		while ((remaining = targetNs - System.nanoTime()) > 0) {
			if (remaining > learnedOvershootNs + SPIN_MARGIN_NS) {
				long sleepNs = remaining - learnedOvershootNs - SPIN_MARGIN_NS;
				long before = System.nanoTime();
				// An interrupt would make parkNanos return at once; clear it and try again.
				if (!Thread.interrupted()) {
					sleeper.accept(sleepNs);
					learn(System.nanoTime() - before - sleepNs);
				}
			} else if (remaining > YIELD_ABOVE_NS) {
				Thread.yield();
			} else {
				Thread.onSpinWait();
			}
		}
		long now = System.nanoTime();
		if (waited) {
			checkHealth(now - targetNs);
		}
		lastFrameNs = now;
		framesLimited++;
	}

	/** Rises quickly when the OS oversleeps more, and falls slowly when it gets better. */
	private static void learn(long overshootNs) {
		if (overshootNs <= 0 || overshootNs > IGNORE_OVERSHOOT_ABOVE_NS) {
			return;
		}
		double weight = overshootNs > learnedOvershootNs ? 0.5 : 0.05;
		learnedOvershootNs = Math.min(MAX_LEARNED_OVERSHOOT_NS,
			(long) ((1 - weight) * learnedOvershootNs + weight * overshootNs));
	}

	private static void checkHealth(long latenessNs) {
		averageLatenessNs = 0.98 * averageLatenessNs + 0.02 * Math.max(0, latenessNs);
		if (!unhealthy && framesLimited > CHECK_AFTER_FRAMES && averageLatenessNs > UNHEALTHY_LATENESS_NS) {
			unhealthy = true;
			SnappyFixClient.LOGGER.warn("Precise frame limiter releases frames {} ms late on average on this system;"
				+ " switching back to Minecraft's own limiter", String.format("%.1f", averageLatenessNs / 1e6));
		}
	}

	/** How many frames this limiter has paced so far. */
	public static long framesLimited() {
		return framesLimited;
	}

	/** How long the OS tends to oversleep, as learned so far. */
	public static double learnedOversleepMs() {
		return learnedOvershootNs / 1e6;
	}
}
