package com.snappyfix.smooth;

import java.util.concurrent.locks.LockSupport;

/**
 * A frame limiter that hits its target time precisely.
 *
 * <p>Sleeping is cheap but imprecise: the OS often wakes you up a millisecond or more late,
 * and that error changes from frame to frame, so frames come out uneven. This sleeps for most
 * of the wait, learns how late the OS tends to wake it, and spins for the last fraction of a
 * millisecond so the frame is released right on time. Only used on Minecraft versions whose
 * own limiter doesn't already do this.
 */
public final class PreciseFrameLimiter {
	private static final long SPIN_MARGIN_NS = 500_000L;
	private static final long MAX_LEARNED_OVERSHOOT_NS = 2_000_000L;
	private static final long IGNORE_OVERSHOOT_ABOVE_NS = 25_000_000L;

	private static long lastFrameNs = System.nanoTime();
	private static long learnedOvershootNs;
	private static int lastFps;
	private static long framesLimited;

	private PreciseFrameLimiter() {
	}

	/** Waits until it's time for the next frame at the given frame rate. Render thread only. */
	public static void waitForNextFrame(int fps) {
		if (fps != lastFps) {
			learnedOvershootNs = 0;
			lastFps = fps;
		}
		long targetNs = lastFrameNs + 1_000_000_000L / Math.max(1, fps);
		long remaining;
		while ((remaining = targetNs - System.nanoTime()) > 0) {
			if (remaining > learnedOvershootNs + SPIN_MARGIN_NS) {
				long sleepNs = remaining - learnedOvershootNs - SPIN_MARGIN_NS;
				long before = System.nanoTime();
				// An interrupt would make parkNanos return at once; clear it and try again.
				if (!Thread.interrupted()) {
					LockSupport.parkNanos(sleepNs);
					long overshoot = System.nanoTime() - before - sleepNs;
					if (overshoot > 0 && overshoot < IGNORE_OVERSHOOT_ABOVE_NS) {
						learnedOvershootNs = Math.min(MAX_LEARNED_OVERSHOOT_NS, (long) (0.9 * learnedOvershootNs + 0.1 * overshoot));
					}
				}
			} else {
				Thread.onSpinWait();
			}
		}
		lastFrameNs = System.nanoTime();
		framesLimited++;
	}

	/** How many frames this limiter has paced so far. */
	public static long framesLimited() {
		return framesLimited;
	}
}
